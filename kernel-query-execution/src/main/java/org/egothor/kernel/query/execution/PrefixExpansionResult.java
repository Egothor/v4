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
import org.egothor.kernel.api.query.PrefixExpansionFailureReason;
import org.egothor.kernel.api.query.PrefixScoringMode;
import org.egothor.kernel.api.query.SearchDiagnostics;

/**
 * Immutable result of provisional G7 prefix expansion.
 *
 * <p>The result is shaped for a later query-execution-owned logical prefix clause. It exposes the
 * accepted expanded exact term identities as primitive hash words and exposes snapshot-order barrel
 * participation so later Boolean execution can distinguish participating barrels from barrels that
 * had no matching prefix terms or were omitted by an explicit degraded B8 policy. The result does
 * not expose resident classes, lexicon cursors, posting cursors, public hits, stored fields, raw
 * document text, or mutable buffers.</p>
 *
 * <p>Instances are immutable, thread-safe, and resource-free. Construction defensively copies all
 * primitive arrays. Accessors return scalar values by index rather than exposing mutable arrays.
 * Creating an instance is {@code O(t + b)}, where {@code t} is the accepted term count and
 * {@code b} is the active barrel count. No per-posting or per-hit allocation is involved because
 * this type is created before posting execution.</p>
 */
public final class PrefixExpansionResult {

    private static final long[] EMPTY_HASHES = new long[0];
    private static final boolean[] EMPTY_BARRELS = new boolean[0];

    private final PrefixTermCoverage coverage;
    private final PrefixExpansionStatus status;
    private final int fieldId;
    private final PrefixScoringMode scoringMode;
    private final int acceptedTermCount;
    private final long[] termHashHighs;
    private final long[] termHashLows;
    private final boolean[] participatingBarrels;
    private final SearchDiagnostics diagnostics;
    private final PrefixExpansionFailureReason failureReason;

    private PrefixExpansionResult(
            final PrefixExpansionStatus status,
            final int fieldId,
            final PrefixScoringMode scoringMode,
            final int acceptedTermCount,
            final long[] termHashHighs,
            final long[] termHashLows,
            final boolean[] participatingBarrels,
            final SearchDiagnostics diagnostics,
            final PrefixExpansionFailureReason failureReason) {
        this(status, fieldId, scoringMode, acceptedTermCount, termHashHighs, termHashLows, participatingBarrels,
                diagnostics, failureReason, null);
    }

    private PrefixExpansionResult(
            final PrefixExpansionStatus status,
            final int fieldId,
            final PrefixScoringMode scoringMode,
            final int acceptedTermCount,
            final long[] termHashHighs,
            final long[] termHashLows,
            final boolean[] participatingBarrels,
            final SearchDiagnostics diagnostics,
            final PrefixExpansionFailureReason failureReason, final PrefixTermCoverage coverage) {
        this.coverage = coverage;
        this.status = Objects.requireNonNull(status, "status");
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        this.fieldId = fieldId;
        this.scoringMode = Objects.requireNonNull(scoringMode, "scoringMode");
        if (acceptedTermCount < 0) {
            throw new IllegalArgumentException("acceptedTermCount must be non-negative: " + acceptedTermCount);
        }
        Objects.requireNonNull(termHashHighs, "termHashHighs");
        Objects.requireNonNull(termHashLows, "termHashLows");
        Objects.requireNonNull(participatingBarrels, "participatingBarrels");
        if (acceptedTermCount > termHashHighs.length || acceptedTermCount > termHashLows.length) {
            throw new IllegalArgumentException("acceptedTermCount exceeds supplied term hash arrays.");
        }
        this.acceptedTermCount = acceptedTermCount;
        this.termHashHighs = Arrays.copyOf(termHashHighs, acceptedTermCount);
        this.termHashLows = Arrays.copyOf(termHashLows, acceptedTermCount);
        this.participatingBarrels = Arrays.copyOf(participatingBarrels, participatingBarrels.length);
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.failureReason = Objects.requireNonNull(failureReason, "failureReason");
        if (status == PrefixExpansionStatus.SUCCESS && failureReason != PrefixExpansionFailureReason.NONE) {
            throw new IllegalArgumentException("Successful prefix expansion must not carry a failure reason.");
        }
        if (status == PrefixExpansionStatus.FAILED && acceptedTermCount != 0) {
            throw new IllegalArgumentException("Failed prefix expansion must not carry accepted terms.");
        }
    }

    /**
     * Attaches membership established by a complete enumeration for this expansion's field and
     * analyzer. The publisher keeps the capability private to its execution snapshot. Consumers
     * use these associations only after the snapshot authenticates the result. A null row requests ordinary numeric lookup for that barrel. Other rows contain
     * distinct accepted-term ordinals. Construction takes linear time and memory in the numbers
     * of barrels, terms and associations. No caller-owned array is retained.
     *
     * @param capability identity owned by the enumerating snapshot
     * @param localTerms local accepted-term ordinals per barrel in snapshot order
     * @return an immutable copy carrying the verified associations
     * @throws IllegalStateException if the expansion failed
     * @throws NullPointerException if a required argument is null
     * @throws IndexOutOfBoundsException if a term ordinal is outside this expansion
     * @throws IllegalArgumentException if the rows have invalid ownership or duplicate associations
     */
    public PrefixExpansionResult withBarrelCoverage(final Object capability, final int[][] localTerms) {
        if (this.status != PrefixExpansionStatus.SUCCESS) {
            throw new IllegalStateException("Only a successful prefix enumeration can declare coverage.");
        }
        return new PrefixExpansionResult(this.status, this.fieldId, this.scoringMode, this.acceptedTermCount,
                this.termHashHighs, this.termHashLows, this.participatingBarrels, this.diagnostics, this.failureReason,
                new PrefixTermCoverage(capability, this.acceptedTermCount, localTerms, this.participatingBarrels));
    }

    /**
     * Checks the identity of the snapshot capability used for this enumeration.
     *
     * @param capability privately held identity supplied by the executing snapshot
     * @return true if that snapshot issued the barrel coverage information
     */
    public boolean hasCoverageFrom(final Object capability) {
        return this.coverage != null && this.coverage.issuedBy(capability);
    }

    PrefixTermCoverage coverage(final ExecutionSnapshot snapshot) {
        return this.coverage != null && snapshot != null && snapshot.acceptsPrefixCoverage(this) ? this.coverage : null;
    }

    boolean participates(final int barrel, final PrefixTermCoverage authenticated) {
        if (this.coverage != null && authenticated == null) {
            // A foreign snapshot cannot reuse the original barrel ordinals, even for empty rows.
            if (hasDegradedOmission()) {
                throw new IllegalArgumentException("A degraded prefix expansion requires its issuing snapshot.");
            }
            return true;
        }
        return barrel >= 0 && barrel < barrelCount() && barrelParticipates(barrel);
    }

    int scoringHash() {
        int hash = 31 * this.fieldId + this.scoringMode.hashCode();
        hash = 31 * hash + Arrays.hashCode(this.termHashHighs);
        hash = 31 * hash + Arrays.hashCode(this.termHashLows);
        return 31 * (31 * hash + Arrays.hashCode(this.participatingBarrels)) + (this.coverage == null ? 0 : this.coverage.scoringHash());
    }

    boolean sameScoringInputs(final PrefixExpansionResult other) {
        return this.fieldId == other.fieldId && this.scoringMode == other.scoringMode
                && Arrays.equals(this.termHashHighs, other.termHashHighs)
                && Arrays.equals(this.termHashLows, other.termHashLows)
                && Arrays.equals(this.participatingBarrels, other.participatingBarrels)
                && (this.coverage == null ? other.coverage == null : this.coverage.sameAssociations(other.coverage));
    }

    /**
     * Creates a successful prefix expansion result.
     *
     * @param fieldId non-negative target field id
     * @param scoringMode prefix scoring mode selected by the caller
     * @param acceptedTermCount number of accepted term identities to expose
     * @param termHashHighs high 64-bit term hash words
     * @param termHashLows low 64-bit term hash words
     * @param participatingBarrels snapshot-order barrel participation flags
     * @param diagnostics safe public expansion diagnostics
     * @return immutable successful result
     * @throws NullPointerException if a reference argument is {@code null}
     * @throws IllegalArgumentException if counts or array lengths are inconsistent
     */
    public static PrefixExpansionResult success(
            final int fieldId,
            final PrefixScoringMode scoringMode,
            final int acceptedTermCount,
            final long[] termHashHighs,
            final long[] termHashLows,
            final boolean[] participatingBarrels,
            final SearchDiagnostics diagnostics) {
        return new PrefixExpansionResult(
                PrefixExpansionStatus.SUCCESS,
                fieldId,
                scoringMode,
                acceptedTermCount,
                termHashHighs,
                termHashLows,
                participatingBarrels,
                diagnostics,
                PrefixExpansionFailureReason.NONE);
    }

    /**
     * Creates a fail-closed prefix expansion result.
     *
     * @param fieldId non-negative target field id
     * @param scoringMode prefix scoring mode selected by the caller
     * @param barrelCount active snapshot barrel count used to size participation flags
     * @param diagnostics safe public failure diagnostics
     * @param failureReason safe public failure reason
     * @return immutable failed result with no accepted terms
     * @throws NullPointerException if a reference argument is {@code null}
     * @throws IllegalArgumentException if {@code barrelCount} is negative or the failure reason is
     *         {@link PrefixExpansionFailureReason#NONE}
     */
    public static PrefixExpansionResult failure(
            final int fieldId,
            final PrefixScoringMode scoringMode,
            final int barrelCount,
            final SearchDiagnostics diagnostics,
            final PrefixExpansionFailureReason failureReason) {
        if (barrelCount < 0) {
            throw new IllegalArgumentException("barrelCount must be non-negative: " + barrelCount);
        }
        if (failureReason == PrefixExpansionFailureReason.NONE) {
            throw new IllegalArgumentException("Failed prefix expansion requires a failure reason.");
        }
        final boolean[] participatingBarrels = barrelCount == 0 ? EMPTY_BARRELS : new boolean[barrelCount];
        return new PrefixExpansionResult(
                PrefixExpansionStatus.FAILED,
                fieldId,
                scoringMode,
                0,
                EMPTY_HASHES,
                EMPTY_HASHES,
                participatingBarrels,
                diagnostics,
                failureReason);
    }

    /**
     * Returns the terminal expansion status.
     *
     * @return terminal status
     */
    public PrefixExpansionStatus status() {
        return this.status;
    }

    /**
     * Returns whether expansion completed successfully.
     *
     * @return {@code true} when {@link #status()} is {@link PrefixExpansionStatus#SUCCESS}
     */
    public boolean isSuccess() {
        return this.status == PrefixExpansionStatus.SUCCESS;
    }

    /**
     * Returns the resolved target field id.
     *
     * @return non-negative field id
     */
    public int fieldId() {
        return this.fieldId;
    }

    /**
     * Returns the selected prefix scoring mode.
     *
     * @return selected scoring mode
     */
    public PrefixScoringMode scoringMode() {
        return this.scoringMode;
    }

    /**
     * Returns the number of accepted expanded exact term identities.
     *
     * @return non-negative accepted term count
     */
    public int acceptedTermCount() {
        return this.acceptedTermCount;
    }

    /**
     * Returns the high 64 bits of one accepted expanded term hash.
     *
     * @param index accepted term index
     * @return high 64-bit term hash word
     * @throws IndexOutOfBoundsException if {@code index} is outside
     *         {@code [0, acceptedTermCount())}
     */
    public long termHashHigh(final int index) {
        validateTermIndex(index);
        return this.termHashHighs[index];
    }

    /**
     * Returns the low 64 bits of one accepted expanded term hash.
     *
     * @param index accepted term index
     * @return low 64-bit term hash word
     * @throws IndexOutOfBoundsException if {@code index} is outside
     *         {@code [0, acceptedTermCount())}
     */
    public long termHashLow(final int index) {
        validateTermIndex(index);
        return this.termHashLows[index];
    }

    /**
     * Returns the number of active snapshot barrels represented by this result.
     *
     * @return non-negative barrel count
     */
    public int barrelCount() {
        return this.participatingBarrels.length;
    }

    /**
     * Returns whether a snapshot-order barrel participated in prefix expansion.
     *
     * <p>A {@code false} value means the later logical prefix clause must not use accepted prefix
     * terms as evidence in that barrel. The barrel may still participate in a wider Boolean query
     * through unrelated exact or prefix clauses.</p>
     *
     * @param barrelIndex zero-based snapshot barrel index
     * @return {@code true} when the prefix clause may use accepted terms in that barrel
     * @throws IndexOutOfBoundsException if {@code barrelIndex} is outside
     *         {@code [0, barrelCount())}
     */
    public boolean barrelParticipates(final int barrelIndex) {
        if (barrelIndex < 0 || barrelIndex >= this.participatingBarrels.length) {
            throw new IndexOutOfBoundsException("barrelIndex is outside the expansion result range: " + barrelIndex);
        }
        return this.participatingBarrels[barrelIndex];
    }

    /**
     * Returns safe public diagnostics produced during expansion.
     *
     * @return immutable diagnostics object
     */
    public SearchDiagnostics diagnostics() {
        return this.diagnostics;
    }

    /**
     * Returns the safe public failure reason.
     *
     * @return {@link PrefixExpansionFailureReason#NONE} for successful expansion, otherwise the
     *         fail-closed reason
     */
    public PrefixExpansionFailureReason failureReason() {
        return this.failureReason;
    }

    /**
     * Returns whether expansion diagnostics report degraded barrel omission.
     *
     * <p>This method is intentionally based on B8 diagnostics rather than barrel participation
     * flags. A non-participating barrel may simply have no matching prefix terms. A degraded
     * omission means one or more unavailable barrels were explicitly omitted under a degraded
     * policy and therefore recall is incomplete. Later Boolean execution must fail closed when
     * this condition occurs for a prohibited prefix clause because the omitted barrels could
     * contain documents that should be rejected.</p>
     *
     * @return {@code true} when at least one prefix diagnostic reports incomplete recall or an
     *         ignored degraded barrel count
     */
    public boolean hasDegradedOmission() {
        for (int index = 0; index < this.diagnostics.prefixExpansions().size(); index++) {
            if (this.diagnostics.prefixExpansions().get(index).incompleteRecall()
                    || this.diagnostics.prefixExpansions().get(index).ignoredDegradedBarrelCount() > 0) {
                return true;
            }
        }
        return false;
    }

    private void validateTermIndex(final int index) {
        if (index < 0 || index >= this.acceptedTermCount) {
            throw new IndexOutOfBoundsException("term index is outside the expansion result range: " + index);
        }
    }
}
