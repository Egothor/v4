/* *****************************************************************************
 * BSD 4-Clause License
 *
 * Copyright (c) 2026, Leo Galambos <leo.galambos@gmail.com>
 * LinkedIn: https://www.linkedin.com/in/leo-galambos/
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. All advertising materials mentioning features or use of this software must
 *    display the following acknowledgement:
 *    This product includes software developed by Leo Galambos.
 *
 * 4. Neither the name of the copyright holder nor the names of contributors may
 *    be used to endorse or promote products derived from this software without
 *    specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDER AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *****************************************************************************/

package org.egothor.kernel.query.execution;

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.query.PhraseProximityOptions;

/**
 * Scalar verifier for already-bound Gamma G8 phrase and ordered proximity clauses.
 *
 * <p>The verifier is a provisional execution component. It consumes retained term identities from
 * binding and reads positions only through an explicit {@link ExecutionPositionAccess} opened for
 * one execution barrel. It does not parse query text, bind AST nodes, perform Boolean execution,
 * score matches, or materialize complement lists. Callers provide already-known candidate
 * {@code localDocId} values.</p>
 *
 * <p>Instances are mutable, not thread-safe, and intended for one query worker and one
 * operation-scoped position access object. Each visited clause retains one cursor per term occurrence within the query slot limit.
 * Synchronous checks share primitive output windows. A ranked clause that proves existence
 * retains its own windows until occurrence counting resumes or the barrel is released. The
 * query term and window limits bound this storage. Verification
 * methods do not retain caller-owned term hash arrays and do not allocate per position or per
 * candidate. The supplied access object remains owned by the caller and must outlive this
 * verifier.</p>
 */
public final class PhraseProximityVerifier {

    private final ExecutionPositionAccess positionAccess;
    private final PhraseProximityVerificationBudget budget;
    private final PhraseProximityCandidateMatchState matchState;
    private final int maxRetainedTermsPerPhrase;
    private final int maxProximityDistance;
    private final ExecutionPositionCursor[][] clauseCursors;
    private final int retainedCursorLimit;
    private int retainedCursors;
    private ExecutionPositionCursor[] cursors;
    private ExecutionPositionCursor[] overflowCursors;
    private final int windowSize;
    private WindowState active;
    private final WindowState[] continuations;
    private CandidateIds visitedDocuments;
    private int lastAdmittedDoc = -1;
    private int pendingMatchCount;

    /**
     * Creates a verifier for one position-access object.
     *
     * @param positionAccess operation-scoped position access for one execution barrel
     * @param options immutable phrase/proximity resource options
     * @param clauseCount number of phrase/proximity clauses tracked in candidate match state
     * @throws NullPointerException if {@code positionAccess} or {@code options} is {@code null}
     * @throws IllegalArgumentException if {@code clauseCount} is negative
     */
    public PhraseProximityVerifier(
            final ExecutionPositionAccess positionAccess,
            final PhraseProximityOptions options,
            final int clauseCount) {
        this(positionAccess, options, clauseCount, new PhraseProximityVerificationBudget(options));
        // Standalone callers may revisit documents in arbitrary order.
        this.visitedDocuments = new CandidateIds();
    }

    PhraseProximityVerifier(
            final ExecutionPositionAccess positionAccess,
            final PhraseProximityOptions options,
            final int clauseCount,
            final PhraseProximityVerificationBudget sharedBudget) {
        this(
                positionAccess,
                options,
                clauseCount,
                sharedBudget,
                Objects.requireNonNull(options, "options").maxRetainedTermsPerPhrase());
    }

    PhraseProximityVerifier(
            final ExecutionPositionAccess positionAccess,
            final PhraseProximityOptions options,
            final int clauseCount,
            final PhraseProximityVerificationBudget sharedBudget,
            final int retainedTermSlotCount) {
        this.positionAccess = Objects.requireNonNull(positionAccess, "positionAccess");
        final PhraseProximityOptions checkedOptions = Objects.requireNonNull(options, "options");
        this.budget = Objects.requireNonNull(sharedBudget, "sharedBudget");
        if (clauseCount < 0) {
            throw new IllegalArgumentException("clauseCount must be non-negative: " + clauseCount);
        }
        if (retainedTermSlotCount < 0) {
            throw new IllegalArgumentException("retainedTermSlotCount must be non-negative: " + retainedTermSlotCount);
        }
        if (retainedTermSlotCount > checkedOptions.maxRetainedTermsPerPhrase()) {
            throw new IllegalArgumentException("retainedTermSlotCount exceeds options maximum: "
                    + retainedTermSlotCount);
        }
        this.maxRetainedTermsPerPhrase = retainedTermSlotCount;
        final int slotCount = Math.max(2, retainedTermSlotCount);
        this.windowSize = checkedOptions.positionWindowSize();
        this.maxProximityDistance = checkedOptions.maxProximityDistance();
        this.matchState = new PhraseProximityCandidateMatchState(clauseCount);
        this.clauseCursors = new ExecutionPositionCursor[clauseCount][];
        this.retainedCursorLimit = checkedOptions.maxRetainedPhraseProximityTermsPerQuery();
        this.active = new WindowState(slotCount, this.windowSize);
        this.continuations = new WindowState[clauseCount];

    }

    /**
     * Verifies one phrase candidate using caller-owned primitive term hash arrays.
     *
     * @param clauseIndex zero-based clause index in this verifier's match state
     * @param fieldId non-negative schema field identifier
     * @param termHashHighs high term-hash words in retained phrase order
     * @param termHashLows low term-hash words in retained phrase order
     * @param retainedTermCount number of retained phrase terms; must be at least two
     * @param localDocId non-negative candidate document identifier within this barrel
     * @return verification status
     * @throws NullPointerException if a term hash array is {@code null}
     * @throws IllegalArgumentException if primitive arguments are outside their valid ranges
     * @throws IndexOutOfBoundsException if {@code clauseIndex} is outside this verifier's clause
     *         state
     */
    public PhraseProximityVerificationStatus verifyPhrase(
            final int clauseIndex,
            final int fieldId,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int retainedTermCount,
            final int localDocId) {
        validateFieldAndDocument(fieldId, localDocId);
        validatePhraseInputs(termHashHighs, termHashLows, retainedTermCount);
        prepareCandidate(localDocId);
        if (this.matchState.hasStatus(clauseIndex)) {
            return this.matchState.status(clauseIndex);
        }
        final PhraseProximityVerificationStatus status;
        if (!admitCandidate(localDocId)) {
            status = this.budget.status();
        } else {
            selectCursors(clauseIndex, retainedTermCount);
            status = verifyPhraseInternal(fieldId, termHashHighs, termHashLows, retainedTermCount, localDocId);
        }
        this.matchState.recordStatus(clauseIndex, status);
        return status;
    }

    /**
     * Counts every verified phrase occurrence for one candidate document.
     *
     * <p>A phrase occurrence is counted once for each base position where every retained phrase
     * term is present at its shifted phrase-relative position. The method uses the same positional
     * evidence, resource budget, and fail-closed status contract as {@link #verifyPhrase(int, int,
     * long[], long[], int, int)}, but it does not stop at the first match. The resulting count is
     * available through {@link #matchCount(int)} when the returned status is {@link
     * PhraseProximityVerificationStatus#MATCH}.</p>
     *
     * @param clauseIndex zero-based clause index in this verifier's match state
     * @param fieldId non-negative schema field identifier
     * @param termHashHighs high term-hash words in retained phrase order
     * @param termHashLows low term-hash words in retained phrase order
     * @param retainedTermCount number of retained phrase terms; must be at least two
     * @param localDocId non-negative candidate document identifier within this barrel
     * @return verification status, with {@code MATCH} indicating a positive count
     * @throws NullPointerException if a term hash array is {@code null}
     * @throws IllegalArgumentException if primitive arguments are outside their valid ranges
     * @throws IndexOutOfBoundsException if {@code clauseIndex} is outside this verifier's clause
     *         state
     */
    public PhraseProximityVerificationStatus countPhraseMatches(
            final int clauseIndex,
            final int fieldId,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int retainedTermCount,
            final int localDocId) {
        validateFieldAndDocument(fieldId, localDocId);
        validatePhraseInputs(termHashHighs, termHashLows, retainedTermCount);
        prepareCandidate(localDocId);
        if (this.matchState.hasCompleteCount(clauseIndex)) {
            return this.matchState.status(clauseIndex);
        }
        final PhraseProximityVerificationStatus status;
        final int count;
        if (!admitCandidate(localDocId)) {
            status = this.budget.status();
            count = 0;
        } else {
            selectCursors(clauseIndex, retainedTermCount);
            status = countPhraseInternal(fieldId, termHashHighs, termHashLows, retainedTermCount, localDocId);
            count = status == PhraseProximityVerificationStatus.MATCH ? this.pendingMatchCount : 0;
        }
        this.pendingMatchCount = 0;
        this.matchState.recordCount(clauseIndex, status, count);
        return status;
    }

    /**
     * Verifies one ordered two-term proximity candidate.
     *
     * @param clauseIndex zero-based clause index in this verifier's match state
     * @param fieldId non-negative schema field identifier
     * @param leftTermHashHigh high 64 bits of the left retained term hash
     * @param leftTermHashLow low 64 bits of the left retained term hash
     * @param rightTermHashHigh high 64 bits of the right retained term hash
     * @param rightTermHashLow low 64 bits of the right retained term hash
     * @param distance non-negative number of allowed intervening positions
     * @param localDocId non-negative candidate document identifier within this barrel
     * @return verification status
     * @throws IllegalArgumentException if primitive arguments are outside their valid ranges
     * @throws IndexOutOfBoundsException if {@code clauseIndex} is outside this verifier's clause
     *         state
     */
    public PhraseProximityVerificationStatus verifyOrderedProximity(
            final int clauseIndex,
            final int fieldId,
            final long leftTermHashHigh,
            final long leftTermHashLow,
            final long rightTermHashHigh,
            final long rightTermHashLow,
            final int distance,
            final int localDocId) {
        validateFieldAndDocument(fieldId, localDocId);
        if (distance < 0) {
            throw new IllegalArgumentException("distance must be non-negative: " + distance);
        }
        if (distance > this.maxProximityDistance) {
            throw new IllegalArgumentException("distance exceeds verifier options maximum: " + distance);
        }
        prepareCandidate(localDocId);
        if (this.matchState.hasStatus(clauseIndex)) {
            return this.matchState.status(clauseIndex);
        }
        final PhraseProximityVerificationStatus status;
        if (!admitCandidate(localDocId)) {
            status = this.budget.status();
        } else {
            selectCursors(clauseIndex, 2);
            status = verifyProximityInternal(
                    fieldId,
                    leftTermHashHigh,
                    leftTermHashLow,
                    rightTermHashHigh,
                    rightTermHashLow,
                    distance,
                    localDocId);
        }
        this.matchState.recordStatus(clauseIndex, status);
        return status;
    }

    /**
     * Counts ordered proximity occurrences for one candidate document.
     *
     * <p>An ordered proximity occurrence is counted once for each left-term position that has at
     * least one right-term position after it and within the configured distance. This left-anchor
     * count preserves the existing ordered proximity semantics while keeping count mode linear in
     * the number of decoded positions. The resulting count is available through {@link
     * #matchCount(int)} when the returned status is {@link PhraseProximityVerificationStatus#MATCH}.
     * </p>
     *
     * @param clauseIndex zero-based clause index in this verifier's match state
     * @param fieldId non-negative schema field identifier
     * @param leftTermHashHigh high 64 bits of the left retained term hash
     * @param leftTermHashLow low 64 bits of the left retained term hash
     * @param rightTermHashHigh high 64 bits of the right retained term hash
     * @param rightTermHashLow low 64 bits of the right retained term hash
     * @param distance non-negative number of allowed intervening positions
     * @param localDocId non-negative candidate document identifier within this barrel
     * @return verification status, with {@code MATCH} indicating a positive count
     * @throws IllegalArgumentException if primitive arguments are outside their valid ranges
     * @throws IndexOutOfBoundsException if {@code clauseIndex} is outside this verifier's clause
     *         state
     */
    public PhraseProximityVerificationStatus countOrderedProximityMatches(
            final int clauseIndex,
            final int fieldId,
            final long leftTermHashHigh,
            final long leftTermHashLow,
            final long rightTermHashHigh,
            final long rightTermHashLow,
            final int distance,
            final int localDocId) {
        validateFieldAndDocument(fieldId, localDocId);
        if (distance < 0) {
            throw new IllegalArgumentException("distance must be non-negative: " + distance);
        }
        if (distance > this.maxProximityDistance) {
            throw new IllegalArgumentException("distance exceeds verifier options maximum: " + distance);
        }
        prepareCandidate(localDocId);
        if (this.matchState.hasCompleteCount(clauseIndex)) {
            return this.matchState.status(clauseIndex);
        }
        final PhraseProximityVerificationStatus status;
        final int count;
        if (!admitCandidate(localDocId)) {
            status = this.budget.status();
            count = 0;
        } else {
            selectCursors(clauseIndex, 2);
            status = countProximityInternal(
                    fieldId,
                    leftTermHashHigh,
                    leftTermHashLow,
                    rightTermHashHigh,
                    rightTermHashLow,
                    distance,
                    localDocId);
            count = status == PhraseProximityVerificationStatus.MATCH ? this.pendingMatchCount : 0;
        }
        this.pendingMatchCount = 0;
        this.matchState.recordCount(clauseIndex, status, count);
        return status;
    }

    /**
     * Returns the number of verified candidates consumed by this query-local verifier.
     *
     * @return non-negative verified-candidate count
     */
    public int verifiedCandidates() {
        return this.budget.verifiedCandidates();
    }

    /**
     * Returns the number of decoded positions charged to this query-local verifier.
     *
     * @return non-negative decoded-position count
     */
    public int decodedPositions() {
        return this.budget.decodedPositions();
    }

    PhraseProximityVerificationStatus verify(
            final BoundPhraseProximityClause clause,
            final int localDocId) {
        Objects.requireNonNull(clause, "clause");
        return switch (clause) {
            case BoundPhraseProximityClause.BoundPhrase phrase -> verifyPhrase(
                    phrase,
                    localDocId);
            case BoundPhraseProximityClause.BoundOrderedProximity proximity -> verifyOrderedProximity(
                    proximity.clauseId(),
                    proximity.fieldId(),
                    proximity.leftTermHashHigh(),
                    proximity.leftTermHashLow(),
                    proximity.rightTermHashHigh(),
                    proximity.rightTermHashLow(),
                    proximity.distance(),
                    localDocId);
        };
    }

    PhraseProximityVerificationStatus countMatches(
            final BoundPhraseProximityClause clause,
            final int localDocId) {
        Objects.requireNonNull(clause, "clause");
        return switch (clause) {
            case BoundPhraseProximityClause.BoundPhrase phrase -> countPhraseMatches(
                    phrase,
                    localDocId);
            case BoundPhraseProximityClause.BoundOrderedProximity proximity -> countOrderedProximityMatches(
                    proximity.clauseId(),
                    proximity.fieldId(),
                    proximity.leftTermHashHigh(),
                    proximity.leftTermHashLow(),
                    proximity.rightTermHashHigh(),
                    proximity.rightTermHashLow(),
                    proximity.distance(),
                    localDocId);
        };
    }

    /**
     * Returns the verified occurrence count for a clause in the current candidate document.
     *
     * <p>The returned value is meaningful after a call to {@link #countPhraseMatches(int, int,
     * long[], long[], int, int)} or {@link #countOrderedProximityMatches(int, int, long, long, long,
     * long, int, int)} for the same {@code clauseIndex} and candidate document. A positive value is
     * available only when the corresponding count method returned {@link
     * PhraseProximityVerificationStatus#MATCH}. A value of {@code 0} indicates no verified
     * occurrences or a fail-closed status for the current candidate. Boolean verification methods
     * may store only membership evidence and are not required to compute a complete count.</p>
     *
     * @param clauseIndex zero-based clause index in this verifier's match state
     * @return non-negative verified occurrence count for the current candidate
     * @throws IndexOutOfBoundsException if {@code clauseIndex} is outside this verifier's clause
     *         state
     */
    public int matchCount(final int clauseIndex) {
        return this.matchState.matchCount(clauseIndex);
    }

    private PhraseProximityVerificationStatus verifyPhrase(
            final BoundPhraseProximityClause.BoundPhrase phrase,
            final int localDocId) {
        final int retainedTermCount = phrase.retainedTermCount();
        validateFieldAndDocument(phrase.fieldId(), localDocId);
        if (retainedTermCount > this.maxRetainedTermsPerPhrase) {
            throw new IllegalArgumentException("retainedTermCount exceeds verifier slot capacity: "
                    + retainedTermCount);
        }
        prepareCandidate(localDocId);
        if (this.matchState.hasStatus(phrase.clauseId())) {
            return this.matchState.status(phrase.clauseId());
        }
        final PhraseProximityVerificationStatus status;
        if (!admitCandidate(localDocId)) {
            status = this.budget.status();
        } else {
            selectCursors(phrase.clauseId(), retainedTermCount);
            status = verifyPhraseInternal(phrase, localDocId);
        }
        this.matchState.recordStatus(phrase.clauseId(), status);
        return status;
    }

    private PhraseProximityVerificationStatus countPhraseMatches(
            final BoundPhraseProximityClause.BoundPhrase phrase,
            final int localDocId) {
        final int retainedTermCount = phrase.retainedTermCount();
        validateFieldAndDocument(phrase.fieldId(), localDocId);
        if (retainedTermCount > this.maxRetainedTermsPerPhrase) {
            throw new IllegalArgumentException("retainedTermCount exceeds verifier slot capacity: "
                    + retainedTermCount);
        }
        prepareCandidate(localDocId);
        if (this.matchState.hasCompleteCount(phrase.clauseId())) {
            return this.matchState.status(phrase.clauseId());
        }
        final PhraseProximityVerificationStatus status;
        final int count;
        if (!admitCandidate(localDocId)) {
            status = this.budget.status();
            count = 0;
        } else {
            selectCursors(phrase.clauseId(), retainedTermCount);
            status = countPhraseInternal(phrase, localDocId);
            count = status == PhraseProximityVerificationStatus.MATCH ? this.pendingMatchCount : 0;
        }
        this.pendingMatchCount = 0;
        this.matchState.recordCount(phrase.clauseId(), status, count);
        return status;
    }

    /** Suspends the sorted position windows at the first proof so ranking can finish the same traversal. */
    PhraseProximityVerificationStatus verifyForScoring(final BoundPhraseProximityClause clause, final int doc) {
        final int id = clause.clauseId();
        WindowState state = this.continuations[id];
        if (state == null) {
            state = new WindowState(clause.retainedTermCount(), this.windowSize);
            this.continuations[id] = state;
        }
        final WindowState previous = this.active;
        this.active = state;
        try {
            final boolean cached = this.matchState.localDocId() == doc && this.matchState.hasStatus(id);
            final PhraseProximityVerificationStatus result = verify(clause, doc);
            if (!cached && result == PhraseProximityVerificationStatus.MATCH && this.clauseCursors[id] != null && this.clauseCursors[id].length >= clause.retainedTermCount()) {
                state.document = doc;
            }
            return result;
        } finally {
            this.active = previous;
        }
    }

    PhraseProximityVerificationStatus countForScoring(final BoundPhraseProximityClause clause, final int doc) {
        final int id = clause.clauseId();
        if (this.matchState.hasCompleteCount(id)) {
            return this.matchState.status(id);
        }
        final WindowState state = this.continuations[id];
        if (state == null || state.document != doc) {
            return countMatches(clause, doc);
        }
        final WindowState previous = this.active;
        this.active = state;
        this.cursors = this.clauseCursors[id];
        try {
            final PhraseProximityVerificationStatus status = switch (clause) {
                case BoundPhraseProximityClause.BoundPhrase phrase -> matchShiftedPhraseSlots(phrase.retainedTermCount(), true);
                case BoundPhraseProximityClause.BoundOrderedProximity proximity -> countProximityFromCurrent(proximity.distance());
            };
            this.matchState.recordCount(id, status, this.pendingMatchCount);
            this.pendingMatchCount = 0;
            return status;
        } finally {
            this.active = previous;
        }
    }

    private static final class WindowState {
        private final ExecutionPositionWindow[] windows;
        private final ExecutionPositionWindow[] fullWindows;
        private final ExecutionPositionWindow[] singleWindows;
        private final int[] windowIndexes;
        private final int[] decodedWatermarks;
        private int document = -1;

        WindowState(final int slots, final int size) {
            this.fullWindows = new ExecutionPositionWindow[slots];
            this.singleWindows = new ExecutionPositionWindow[slots];
            this.windowIndexes = new int[slots];
            this.decodedWatermarks = new int[slots];
            for (int i = 0; i < slots; i++) {
                this.fullWindows[i] = new ExecutionPositionWindow(new int[size]);
                this.singleWindows[i] = new ExecutionPositionWindow(new int[1]);
            }
            this.windows = this.fullWindows.clone();
        }
    }

    private void selectCursors(final int clause, final int slots) {
        final ExecutionPositionCursor[] retained = this.clauseCursors[clause];
        final int previous = retained == null ? 0 : retained.length;
        if (previous >= slots) {
            this.cursors = retained;
        } else if (slots - previous <= this.retainedCursorLimit - this.retainedCursors) {
            this.cursors = openSlots(retained, slots);
            this.clauseCursors[clause] = this.cursors;
            this.retainedCursors += slots - previous;
        } else {
            // Standalone callers can supply clause shapes outside the aggregate binder limit.
            // Keep a single reusable workspace for these calls.
            if (this.overflowCursors == null || this.overflowCursors.length < slots) {
                this.overflowCursors = openSlots(this.overflowCursors, slots);
            }
            this.cursors = this.overflowCursors;
        }
    }

    private ExecutionPositionCursor[] openSlots(final ExecutionPositionCursor[] prior, final int count) {
        final ExecutionPositionCursor[] result = prior == null
                ? new ExecutionPositionCursor[count] : Arrays.copyOf(prior, count);
        for (int i = prior == null ? 0 : prior.length; i < count; i++) {
            result[i] = this.positionAccess.openCursor();
        }
        return result;
    }

    PhraseProximityVerificationStatus cachedStatus(final int clauseIndex) {
        return this.matchState.status(clauseIndex);
    }

    private PhraseProximityVerificationStatus verifyPhraseInternal(
            final int fieldId,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int retainedTermCount,
            final int localDocId) {
        for (int slot = 0; slot < retainedTermCount; slot++) {
            final PhraseProximityVerificationStatus status = resetAndFillSlot(
                    slot,
                    fieldId,
                    termHashHighs[slot],
                    termHashLows[slot],
                    localDocId,
                    -slot, true);
            if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
                return status;
            }
        }
        return matchShiftedPhraseSlots(retainedTermCount, false);
    }

    private PhraseProximityVerificationStatus verifyPhraseInternal(
            final BoundPhraseProximityClause.BoundPhrase phrase,
            final int localDocId) {
        final int retainedTermCount = phrase.retainedTermCount();
        for (int slot = 0; slot < retainedTermCount; slot++) {
            final PhraseProximityVerificationStatus status = resetAndFillSlot(
                    slot,
                    phrase.fieldId(),
                    phrase.termHashHigh(slot),
                    phrase.termHashLow(slot),
                    localDocId,
                    -phrase.relativePosition(slot), true);
            if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
                return status;
            }
        }
        return matchShiftedPhraseSlots(retainedTermCount, false);
    }

    private PhraseProximityVerificationStatus countPhraseInternal(
            final int fieldId,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int retainedTermCount,
            final int localDocId) {
        for (int slot = 0; slot < retainedTermCount; slot++) {
            final PhraseProximityVerificationStatus status = resetAndFillSlot(
                    slot,
                    fieldId,
                    termHashHighs[slot],
                    termHashLows[slot],
                    localDocId,
                    -slot, true);
            if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
                return countTerminalStatus(0, status);
            }
        }
        return matchShiftedPhraseSlots(retainedTermCount, true);
    }

    private PhraseProximityVerificationStatus countPhraseInternal(
            final BoundPhraseProximityClause.BoundPhrase phrase,
            final int localDocId) {
        final int retainedTermCount = phrase.retainedTermCount();
        for (int slot = 0; slot < retainedTermCount; slot++) {
            final PhraseProximityVerificationStatus status = resetAndFillSlot(
                    slot,
                    phrase.fieldId(),
                    phrase.termHashHigh(slot),
                    phrase.termHashLow(slot),
                    localDocId,
                    -phrase.relativePosition(slot), true);
            if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
                return countTerminalStatus(0, status);
            }
        }
        return matchShiftedPhraseSlots(retainedTermCount, true);
    }

    private PhraseProximityVerificationStatus matchShiftedPhraseSlots(final int slots, final boolean countAll) {
        int lead = 0;
        for (int slot = 1; slot < slots; slot++) {
            if (this.active.windows[slot].totalPositionCount() < this.active.windows[lead].totalPositionCount()) {
                lead = slot;
            }
        }
        int count = 0;
        while (true) {
            final int candidate = currentTransformed(lead);
            int nextTarget = candidate;
            for (int slot = 0; slot < slots; slot++) {
                if (slot != lead && currentTransformed(slot) < candidate) {
                    final PhraseProximityVerificationStatus status = advanceSlotTo(slot, candidate);
                    if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
                        return countTerminalStatus(count, status);
                    }
                }
                nextTarget = Math.max(nextTarget, currentTransformed(slot));
                if (nextTarget > candidate) {
                    break;
                }
            }
            if (nextTarget == candidate) {
                if (!countAll) {
                    return PhraseProximityVerificationStatus.MATCH;
                }
                count = incrementMatchCount(count);
                if (count < 0) {
                    return PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED;
                }
                if (candidate == Integer.MAX_VALUE) {
                    return countTerminalStatus(count, PhraseProximityVerificationStatus.NO_MATCH);
                }
                nextTarget++;
            }
            final PhraseProximityVerificationStatus status = advanceSlotTo(lead, nextTarget);
            if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
                return countTerminalStatus(count, status);
            }
        }
    }

    private PhraseProximityVerificationStatus verifyProximityInternal(
            final int fieldId,
            final long leftTermHashHigh,
            final long leftTermHashLow,
            final long rightTermHashHigh,
            final long rightTermHashLow,
            final int distance,
            final int localDocId) {
        PhraseProximityVerificationStatus status = resetAndFillSlot(
                0,
                fieldId,
                leftTermHashHigh,
                leftTermHashLow,
                localDocId,
                0, true);
        if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
            return status;
        }
        status = resetAndFillSlot(
                1,
                fieldId,
                rightTermHashHigh,
                rightTermHashLow,
                localDocId,
                0, true);
        if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
            return status;
        }
        final long maximumGap = (long) distance + 1L;
        while (true) {
            final int left = currentRaw(0);
            final int right = currentRaw(1);
            final long gap = (long) right - (long) left;
            if (gap > 0L && gap <= maximumGap) {
                return PhraseProximityVerificationStatus.MATCH;
            }
            if (gap <= 0L) {
                status = advanceSlotTo(1, saturatingInt((long) left + 1L));
            } else {
                status = advanceSlotTo(0, saturatingInt((long) right - maximumGap));
            }
            if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
                return status;
            }
        }
    }

    private PhraseProximityVerificationStatus countProximityInternal(
            final int fieldId,
            final long leftTermHashHigh,
            final long leftTermHashLow,
            final long rightTermHashHigh,
            final long rightTermHashLow,
            final int distance,
            final int localDocId) {
        PhraseProximityVerificationStatus status = resetAndFillSlot(
                0,
                fieldId,
                leftTermHashHigh,
                leftTermHashLow,
                localDocId,
                0, false);
        if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
            return countTerminalStatus(0, status);
        }
        status = resetAndFillSlot(
                1,
                fieldId,
                rightTermHashHigh,
                rightTermHashLow,
                localDocId,
                0, false);
        if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
            return countTerminalStatus(0, status);
        }
        return countProximityFromCurrent(distance);
    }

    private PhraseProximityVerificationStatus countProximityFromCurrent(final int distance) {
        PhraseProximityVerificationStatus status;
        final long maximumGap = (long) distance + 1L;
        int count = 0;
        while (true) {
            final int left = currentRaw(0);
            final int right = currentRaw(1);
            final long gap = (long) right - (long) left;
            if (gap > 0L && gap <= maximumGap) {
                count = incrementMatchCount(count);
                if (count < 0) {
                    return PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED;
                }
                if (left == Integer.MAX_VALUE) {
                    return countTerminalStatus(count, PhraseProximityVerificationStatus.NO_MATCH);
                }
                status = advanceSlotTo(0, left + 1);
            } else if (gap <= 0L) {
                if (left == Integer.MAX_VALUE) {
                    return countTerminalStatus(count, PhraseProximityVerificationStatus.NO_MATCH);
                }
                status = advanceSlotTo(1, left + 1);
            } else {
                status = advanceSlotTo(0, saturatingInt((long) right - maximumGap));
            }
            if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
                return countTerminalStatus(count, status);
            }
        }
    }

    private PhraseProximityVerificationStatus resetAndFillSlot(
            final int slot,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int localDocId,
            final int positionShift, final boolean firstOnly) {
        this.active.windowIndexes[slot] = 0;
        this.active.decodedWatermarks[slot] = 0;
        final ExecutionPositionStatus resetStatus = this.cursors[slot].reset(
                this.positionAccess.barrelOrdinal(),
                fieldId,
                termHashHigh,
                termHashLow,
                localDocId,
                positionShift,
                Integer.MAX_VALUE);
        if (resetStatus != ExecutionPositionStatus.SUCCESS) {
            if (resetStatus == ExecutionPositionStatus.RESOURCE_LIMIT_EXCEEDED) {
                this.budget.markDecodedPositionLimitExceeded();
            }
            return mapResetStatus(resetStatus);
        }
        return refill(slot, false, 0, firstOnly);
    }

    private PhraseProximityVerificationStatus advanceSlotTo(final int slot, final int transformedTarget) {
        while (true) {
            final ExecutionPositionWindow window = this.active.windows[slot];
            while (this.active.windowIndexes[slot] + 1 < window.count()) {
                this.active.windowIndexes[slot]++;
                if (currentTransformed(slot) >= transformedTarget) {
                    return PhraseProximityVerificationStatus.UNVERIFIED;
                }
            }
            if (window.exhausted()) {
                return PhraseProximityVerificationStatus.NO_MATCH;
            }
            // A seek may decode all intervening values even when it returns a single position.
            final boolean seek = this.cursors[slot].supportsBudgetedSeek() || window.totalPositionCount() - window.decodedPositionCount()
                    <= this.budget.remainingDecodedPositions();
            final PhraseProximityVerificationStatus status = refill(slot, seek, transformedTarget, false);
            if (status != PhraseProximityVerificationStatus.UNVERIFIED || currentTransformed(slot) >= transformedTarget) {
                return status;
            }
        }
    }

    private PhraseProximityVerificationStatus refill(final int slot, final boolean seek, final int target,
            final boolean firstOnly) {
        final int remaining = this.budget.remainingDecodedPositions();
        if (remaining == 0 && !(seek && this.cursors[slot].supportsBudgetedSeek())) {
            this.budget.markDecodedPositionLimitExceeded();
            return this.budget.status();
        }
        final ExecutionPositionWindow full = this.active.fullWindows[slot];
        final ExecutionPositionWindow window = !firstOnly && full.positions().length <= remaining ? full : this.active.singleWindows[slot];
        this.active.windows[slot] = window;
        final ExecutionPositionCursor cursor = this.cursors[slot];
        final int filled;
        if (seek && cursor.supportsBudgetedSeek()) {
            filled = cursor.advanceWithinBudget(target, window, remaining);
        } else {
            filled = seek ? cursor.advanceTo(target, window) : cursor.fillNext(window);
        }
        final PhraseProximityVerificationStatus status = consumeDecodedDelta(slot);
        if (status != PhraseProximityVerificationStatus.UNVERIFIED) {
            return status;
        }
        if (filled == 0 && cursor.status() == ExecutionPositionStatus.RESOURCE_LIMIT_EXCEEDED) {
            this.budget.markDecodedPositionLimitExceeded();
            return this.budget.status();
        }
        this.active.windowIndexes[slot] = 0;
        return filled > 0 ? PhraseProximityVerificationStatus.UNVERIFIED : mapEmptyFillStatus(this.cursors[slot].status());
    }

    private PhraseProximityVerificationStatus consumeDecodedDelta(final int slot) {
        final int currentDecoded = this.active.windows[slot].decodedPositionCount();
        if (currentDecoded <= this.active.decodedWatermarks[slot]) {
            return PhraseProximityVerificationStatus.UNVERIFIED;
        }
        if (!this.budget.tryConsumeDecodedPositionDelta(this.active.decodedWatermarks[slot], currentDecoded)) {
            return this.budget.status();
        }
        this.active.decodedWatermarks[slot] = currentDecoded;
        return PhraseProximityVerificationStatus.UNVERIFIED;
    }

    private PhraseProximityVerificationStatus countTerminalStatus(
            final int matchCount,
            final PhraseProximityVerificationStatus terminalStatus) {
        if (terminalStatus == PhraseProximityVerificationStatus.NO_MATCH && matchCount > 0) {
            this.pendingMatchCount = matchCount;
            return PhraseProximityVerificationStatus.MATCH;
        }
        if (terminalStatus == PhraseProximityVerificationStatus.NO_MATCH
                || terminalStatus == PhraseProximityVerificationStatus.CANDIDATE_DOES_NOT_HAVE_TERM) {
            this.pendingMatchCount = 0;
            return terminalStatus;
        }
        this.pendingMatchCount = 0;
        return terminalStatus;
    }

    private static int incrementMatchCount(final int currentCount) {
        if (currentCount == Integer.MAX_VALUE) {
            return -1;
        }
        return currentCount + 1;
    }

    private int currentTransformed(final int slot) {
        final ExecutionPositionWindow window = this.active.windows[slot];
        return window.positions()[this.active.windowIndexes[slot]] + window.shift();
    }

    private int currentRaw(final int slot) {
        return this.active.windows[slot].positions()[this.active.windowIndexes[slot]];
    }

    private boolean admitCandidate(final int localDocId) {
        if (this.budget.status() != PhraseProximityVerificationStatus.UNVERIFIED) {
            return false;
        }
        // Snapshot execution owns one verifier per barrel and visits documents monotonically.
        if (this.lastAdmittedDoc == localDocId) {
            return true;
        }
        final boolean admitted = this.visitedDocuments == null
                ? this.budget.tryConsumeVerifiedCandidate() : this.visitedDocuments.admit(localDocId, this.budget);
        if (!admitted) {
            return false;
        }
        this.lastAdmittedDoc = localDocId;
        return true;
    }

    /** Sparse record of previously charged document IDs for a standalone verifier. */
    private static final class CandidateIds {
        private int[] ids = new int[8];
        private int size;

        boolean admit(final int doc, final PhraseProximityVerificationBudget budget) {
            // Every non-negative doc has a negative complement; zero denotes an empty bucket.
            final int encoded = ~doc;
            int slot = slot(encoded);
            if (this.ids[slot] == encoded) {
                return true;
            }
            if (!budget.tryConsumeVerifiedCandidate()) {
                return false;
            }
            if (this.size == this.ids.length / 2) {
                final int[] previous = this.ids;
                this.ids = new int[previous.length * 2];
                for (final int value : previous) {
                    if (value != 0) {
                        this.ids[slot(value)] = value;
                    }
                }
                slot = slot(encoded);
            }
            this.ids[slot] = encoded;
            this.size++;
            return true;
        }

        private int slot(final int encoded) {
            final int mask = this.ids.length - 1;
            final int hash = encoded * 0x9e3779b9;
            int bucket = (hash ^ (hash >>> 16)) & mask;
            while (this.ids[bucket] != 0 && this.ids[bucket] != encoded) {
                bucket = (bucket + 1) & mask;
            }
            return bucket;
        }
    }

    private void prepareCandidate(final int localDocId) {
        this.matchState.prepareCandidate(this.positionAccess.barrelOrdinal(), localDocId);
    }

    private static PhraseProximityVerificationStatus mapResetStatus(final ExecutionPositionStatus status) {
        return switch (status) {
            case SUCCESS -> PhraseProximityVerificationStatus.UNVERIFIED;
            case FIELD_NOT_POSITIONAL -> PhraseProximityVerificationStatus.FIELD_NOT_POSITIONAL;
            case NO_POSITION_EVIDENCE -> PhraseProximityVerificationStatus.NO_POSITION_EVIDENCE;
            case CANDIDATE_DOES_NOT_HAVE_TERM -> PhraseProximityVerificationStatus.CANDIDATE_DOES_NOT_HAVE_TERM;
            case MISSING_OR_CORRUPT_POSITIONAL_EVIDENCE ->
                    PhraseProximityVerificationStatus.MISSING_OR_CORRUPT_POSITIONAL_EVIDENCE;
            case RESOURCE_LIMIT_EXCEEDED -> PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED;
            case MALFORMED_ACCESSED_RECORD -> PhraseProximityVerificationStatus.MALFORMED_ACCESSED_RECORD;
            case IO_ACCESS_FAILURE -> PhraseProximityVerificationStatus.IO_ACCESS_FAILURE;
            case EXHAUSTED, SNAPSHOT_MISMATCH -> PhraseProximityVerificationStatus.UNSUPPORTED_POSITION_STATUS;
        };
    }

    private static PhraseProximityVerificationStatus mapEmptyFillStatus(final ExecutionPositionStatus status) {
        return switch (status) {
            case EXHAUSTED -> PhraseProximityVerificationStatus.NO_MATCH;
            case SUCCESS -> PhraseProximityVerificationStatus.UNSUPPORTED_POSITION_STATUS;
            default -> mapResetStatus(status);
        };
    }

    private void validatePhraseInputs(
            final long[] termHashHighs,
            final long[] termHashLows,
            final int retainedTermCount) {
        Objects.requireNonNull(termHashHighs, "termHashHighs");
        Objects.requireNonNull(termHashLows, "termHashLows");
        if (retainedTermCount < 2) {
            throw new IllegalArgumentException("retainedTermCount must be at least two: " + retainedTermCount);
        }
        if (retainedTermCount > this.maxRetainedTermsPerPhrase) {
            throw new IllegalArgumentException("retainedTermCount exceeds verifier slot capacity: "
                    + retainedTermCount);
        }
        if (termHashHighs.length < retainedTermCount || termHashLows.length < retainedTermCount) {
            throw new IllegalArgumentException("term hash arrays must contain retainedTermCount entries.");
        }
    }

    private static void validateFieldAndDocument(final int fieldId, final int localDocId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        if (localDocId < 0) {
            throw new IllegalArgumentException("localDocId must be non-negative: " + localDocId);
        }
    }

    private static int saturatingInt(final long value) {
        if (value < Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        if (value > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) value;
    }
}
