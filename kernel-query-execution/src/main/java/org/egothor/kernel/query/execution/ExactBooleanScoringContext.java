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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.function.Function;
import java.util.Objects;
import org.egothor.kernel.api.scoring.ScoringModel;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundExactTerm;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundPhraseProximity;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundPrefix;

final class ExactBooleanScoringContext {

    private IdentityHashMap<BoundExactBooleanQuery, Long> estimates;
    private int estimateBarrel = -1;

    private final ExecutionSnapshot snapshot;
    private final ScoringOptions options;
    private final ScalarScorerPreparationStatus status;
    private final ExactBooleanExecutionStatus executionStatus;
    private final IdentityHashMap<BoundExactBooleanQuery, Integer> operandSlots;
    private final PreparedTermScorer[] scorers;
    private final PreparedPrefixScorer[] prefixScorers;
    private final PreparedPhraseProximityScorer[] phraseProximityScorers;
    private final int failureBarrelIndex;
    private final int failureFieldId;
    private final long estimatedPrefixDocumentFrequencyCount;
    private final long estimatedPhraseProximityDocumentFrequencyCount;

    private ExactBooleanScoringContext(
            final ExecutionSnapshot snapshot,
            final ScoringOptions options,
            final ScalarScorerPreparationStatus status,
            final ExactBooleanExecutionStatus executionStatus,
            final IdentityHashMap<BoundExactBooleanQuery, Integer> operandSlots,
            final PreparedTermScorer[] scorers,
            final PreparedPrefixScorer[] prefixScorers,
            final PreparedPhraseProximityScorer[] phraseProximityScorers,
            final int failureBarrelIndex,
            final int failureFieldId,
            final long estimatedPrefixDocumentFrequencyCount,
            final long estimatedPhraseProximityDocumentFrequencyCount) {
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot");
        this.options = Objects.requireNonNull(options, "options");
        this.status = Objects.requireNonNull(status, "status");
        this.executionStatus = Objects.requireNonNull(executionStatus, "executionStatus");
        this.operandSlots = operandSlots;
        this.scorers = Objects.requireNonNull(scorers, "scorers");
        this.prefixScorers = Objects.requireNonNull(prefixScorers, "prefixScorers");
        this.phraseProximityScorers = Objects.requireNonNull(phraseProximityScorers, "phraseProximityScorers");
        this.failureBarrelIndex = failureBarrelIndex;
        this.failureFieldId = failureFieldId;
        if (estimatedPrefixDocumentFrequencyCount < 0L) {
            throw new IllegalArgumentException(
                    "estimatedPrefixDocumentFrequencyCount must be non-negative: "
                            + estimatedPrefixDocumentFrequencyCount);
        }
        this.estimatedPrefixDocumentFrequencyCount = estimatedPrefixDocumentFrequencyCount;
        if (estimatedPhraseProximityDocumentFrequencyCount < 0L) {
            throw new IllegalArgumentException(
                    "estimatedPhraseProximityDocumentFrequencyCount must be non-negative: "
                            + estimatedPhraseProximityDocumentFrequencyCount);
        }
        this.estimatedPhraseProximityDocumentFrequencyCount = estimatedPhraseProximityDocumentFrequencyCount;
    }

    static ExactBooleanScoringContext prepare(
            final ExecutionSnapshot snapshot,
            final BoundExactBooleanQuery query,
            final ScoringOptions options) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(options, "options");
        if (options.model() == ScoringModel.BOOLEAN_FILTER) {
            return failure(snapshot, options, ScalarScorerPreparationStatus.UNSUPPORTED_MODEL, -1, -1);
        }

        final ArrayList<BoundExactTerm> collectedTerms = new ArrayList<>(4);
        query.collectPositiveExactTerms(collectedTerms);
        final IdentityHashMap<BoundExactBooleanQuery, Integer> operandSlots = new IdentityHashMap<>(collectedTerms.size());
        final BoundExactTerm[] terms = uniqueTerms(collectedTerms, operandSlots);
        final PreparedTermScorer[] scorers = new PreparedTermScorer[terms.length];
        final ArrayList<BoundPrefix> collectedPrefixes = new ArrayList<>(2);
        query.collectPositivePrefixes(collectedPrefixes);
        final int[] prefixCounts = new int[collectedPrefixes.size()];
        final BoundPrefix[] prefixes = uniqueOperands(collectedPrefixes.toArray(BoundPrefix[]::new), operandSlots,
                prefix -> new PrefixKey(prefix.expansion()), Function.identity(), prefixCounts);
        final PreparedPrefixScorer[] prefixScorers = new PreparedPrefixScorer[prefixes.length];
        final ArrayList<BoundPhraseProximity> collectedPhraseProximities = new ArrayList<>(2);
        query.collectPositivePhraseProximities(collectedPhraseProximities);
        final int[] phraseCounts = new int[collectedPhraseProximities.size()];
        final BoundPhraseProximity[] phraseProximities = uniqueOperands(
                collectedPhraseProximities.toArray(BoundPhraseProximity[]::new), operandSlots,
                phrase -> new PhraseKey(phrase.clause()), BoundPhraseProximity::clause, phraseCounts);
        final PreparedPhraseProximityScorer[] phraseProximityScorers =
                new PreparedPhraseProximityScorer[phraseProximities.length];
        final ExecutionBarrel[] barrelOrder = new ExecutionBarrel[snapshot.barrelCount()];
        final HashMap<Integer, ScoringSnapshotContext> fields = new HashMap<>();
        final PreparedTermScorerCache preparedTerms = new PreparedTermScorerCache(
                positiveTermCapacity(terms, prefixes, phraseProximities));
        for (int index = 0; index < terms.length; index++) {
            final BoundExactTerm term = terms[index];
            final int fieldId = term.fieldId();
            ScoringSnapshotContext fieldContext = fields.get(fieldId);
            if (fieldContext == null) {
                fieldContext = ScoringSnapshotContext.prepare(snapshot, fieldId, options, barrelOrder);
                if (fieldContext.status() == ScalarScorerPreparationStatus.FIELD_STATISTICS_ABSENT) {
                    fields.put(fieldId, fieldContext);
                    continue;
                }
                if (!fieldContext.prepared()) {
                    return failure(
                            snapshot,
                            options,
                            fieldContext.status(),
                            fieldContext.failureBarrelIndex(),
                            fieldId);
                }
                fields.put(fieldId, fieldContext);
            } else if (fieldContext.status() == ScalarScorerPreparationStatus.FIELD_STATISTICS_ABSENT) {
                continue;
            }
            final PreparedTermScorer scorer = preparedTerms.scorer(
                    fieldContext,
                    fieldId,
                    term.termHashHigh(),
                    term.termHashLow());
            if (scorer.status() == ScalarScorerPreparationStatus.TERM_STATISTICS_ABSENT) {
                continue;
            }
            if (!scorer.prepared()) {
                return failure(snapshot, options, scorer.status(), scorer.failureBarrelIndex(), fieldId);
            }
            scorers[index] = scorer;
        }
        long estimatedPrefixDocumentFrequencyCount = 0L;
        for (int index = 0; index < prefixes.length; index++) {
            final BoundPrefix prefix = prefixes[index];
            final int fieldId = prefix.fieldId();
            ScoringSnapshotContext fieldContext = fields.get(fieldId);
            if (fieldContext == null) {
                fieldContext = ScoringSnapshotContext.prepare(snapshot, fieldId, options, barrelOrder);
                if (fieldContext.status() == ScalarScorerPreparationStatus.FIELD_STATISTICS_ABSENT) {
                    fields.put(fieldId, fieldContext);
                    continue;
                }
                if (!fieldContext.prepared()) {
                    return failure(
                            snapshot,
                            options,
                            fieldContext.status(),
                            executionStatus(fieldContext.status()),
                            fieldContext.failureBarrelIndex(),
                            fieldId);
                }
                fields.put(fieldId, fieldContext);
            } else if (fieldContext.status() == ScalarScorerPreparationStatus.FIELD_STATISTICS_ABSENT) {
                continue;
            }
            final PreparedPrefixScorer prefixScorer = PreparedPrefixScorer.prepare(
                    fieldContext,
                    prefix.expansion(), prefix.expansion().coverage(snapshot),
                    preparedTerms);
            if (!prefixScorer.prepared()) {
                return failure(
                        snapshot,
                        options,
                        prefixScorer.status(),
                        prefixScorer.executionStatus(),
                        prefixScorer.failureBarrelIndex(),
                        prefixScorer.failureFieldId());
            }
            prefixScorers[index] = prefixScorer;
            if (prefixScorer.estimatedDocumentFrequency()) {
                estimatedPrefixDocumentFrequencyCount = Math.addExact(estimatedPrefixDocumentFrequencyCount, prefixCounts[index]);
            }
        }
        long estimatedPhraseProximityDocumentFrequencyCount = 0L;
        for (int index = 0; index < phraseProximities.length; index++) {
            final BoundPhraseProximity phraseProximity = phraseProximities[index];
            final int fieldId = phraseProximity.clause().fieldId();
            ScoringSnapshotContext fieldContext = fields.get(fieldId);
            if (fieldContext == null) {
                fieldContext = ScoringSnapshotContext.prepare(snapshot, fieldId, options, barrelOrder);
                if (fieldContext.status() == ScalarScorerPreparationStatus.FIELD_STATISTICS_ABSENT) {
                    fields.put(fieldId, fieldContext);
                    continue;
                }
                if (!fieldContext.prepared()) {
                    return failure(
                            snapshot,
                            options,
                            fieldContext.status(),
                            executionStatus(fieldContext.status()),
                            fieldContext.failureBarrelIndex(),
                            fieldId);
                }
                fields.put(fieldId, fieldContext);
            } else if (fieldContext.status() == ScalarScorerPreparationStatus.FIELD_STATISTICS_ABSENT) {
                continue;
            }
            final PreparedPhraseProximityScorer phraseProximityScorer =
                    PreparedPhraseProximityScorer.prepare(fieldContext, phraseProximity, preparedTerms);
            if (!phraseProximityScorer.prepared()) {
                return failure(
                        snapshot,
                        options,
                        phraseProximityScorer.status(),
                        phraseProximityScorer.executionStatus(),
                        phraseProximityScorer.failureBarrelIndex(),
                        phraseProximityScorer.failureFieldId());
            }
            phraseProximityScorers[index] = phraseProximityScorer;
            if (phraseProximityScorer.hasScoringEvidence()) {
                estimatedPhraseProximityDocumentFrequencyCount =
                        Math.addExact(estimatedPhraseProximityDocumentFrequencyCount, phraseCounts[index]);
            }
        }
        return new ExactBooleanScoringContext(
                snapshot,
                options,
                ScalarScorerPreparationStatus.SUCCESS,
                ExactBooleanExecutionStatus.SUCCESS,
                operandSlots,
                scorers,
                prefixScorers,
                phraseProximityScorers,
                -1,
                -1,
                estimatedPrefixDocumentFrequencyCount,
                estimatedPhraseProximityDocumentFrequencyCount);
    }

    private static BoundExactTerm[] uniqueTerms(
            final ArrayList<BoundExactTerm> collectedTerms,
            final IdentityHashMap<BoundExactBooleanQuery, Integer> operandSlots) {
        final FieldTermSlots slots = new FieldTermSlots(collectedTerms.size());
        final BoundExactTerm[] unique = new BoundExactTerm[collectedTerms.size()];
        for (final BoundExactTerm term : collectedTerms) {
            final int slot = slots.intern(term.fieldId(), term.termHashHigh(), term.termHashLow());
            if (unique[slot] == null) {
                unique[slot] = term;
            }
            operandSlots.put(term, slot);
        }
        return Arrays.copyOf(unique, slots.size());
    }

    private static int positiveTermCapacity(
            final BoundExactTerm[] terms,
            final BoundPrefix[] prefixes,
            final BoundPhraseProximity[] phraseProximities) {
        int capacity = terms.length;
        for (final BoundPrefix prefix : prefixes) {
            capacity = Math.addExact(capacity, prefix.expansion().acceptedTermCount());
        }
        for (final BoundPhraseProximity phraseProximity : phraseProximities) {
            capacity = Math.addExact(capacity, phraseProximity.retainedTermCount());
        }
        return Math.max(1, capacity);
    }

    private static <T extends BoundExactBooleanQuery, K> T[] uniqueOperands(
            final T[] operands,
            final IdentityHashMap<BoundExactBooleanQuery, Integer> occurrences,
            final Function<T, K> scoringKey,
            final Function<T, ?> diagnosticKey,
            final int[] diagnosticCounts) {
        final HashMap<K, Integer> structural = new HashMap<>();
        final HashSet<Object> counted = new HashSet<>();
        int count = 0;
        for (final T operand : operands) {
            final Integer prior = structural.putIfAbsent(scoringKey.apply(operand), count);
            final int slot = prior == null ? count : prior;
            if (prior == null) {
                operands[count] = operand;
                count++;
            }
            occurrences.put(operand, slot);
            if (counted.add(diagnosticKey.apply(operand))) {
                diagnosticCounts[slot]++;
            }
        }
        return count == operands.length ? operands : Arrays.copyOf(operands, count);
    }

    private record PrefixKey(PrefixExpansionResult expansion) {
        @Override
        public int hashCode() {
            return this.expansion.scoringHash();
        }

        @Override
        public boolean equals(final Object other) {
            return other instanceof PrefixKey key && this.expansion.sameScoringInputs(key.expansion);
        }
    }

    private record PhraseKey(BoundPhraseProximityClause clause) {
        private int offset(final int slot) {
            if (this.clause instanceof BoundPhraseProximityClause.BoundPhrase phrase) {
                return phrase.relativePosition(slot);
            }
            return ((BoundPhraseProximityClause.BoundOrderedProximity) this.clause).distance();
        }

        @Override
        public int hashCode() {
            int hash = 31 * this.clause.fieldId() + this.clause.getClass().hashCode();
            for (int i = 0; i < this.clause.retainedTermCount(); i++) {
                hash = 31 * hash + Long.hashCode(this.clause.termHashHigh(i));
                hash = 31 * hash + Long.hashCode(this.clause.termHashLow(i));
                hash = 31 * hash + offset(i);
            }
            return hash;
        }

        @Override
        public boolean equals(final Object other) {
            if (!(other instanceof PhraseKey key) || this.clause.getClass() != key.clause.getClass()
                    || this.clause.fieldId() != key.clause.fieldId()
                    || this.clause.retainedTermCount() != key.clause.retainedTermCount()) {
                return false;
            }
            for (int i = 0; i < this.clause.retainedTermCount(); i++) {
                if (offset(i) != key.offset(i) || this.clause.termHashHigh(i) != key.clause.termHashHigh(i)
                        || this.clause.termHashLow(i) != key.clause.termHashLow(i)) {
                    return false;
                }
            }
            return true;
        }
    }

    private static ExactBooleanScoringContext failure(
            final ExecutionSnapshot snapshot,
            final ScoringOptions options,
            final ScalarScorerPreparationStatus status,
            final int failureBarrelIndex,
            final int failureFieldId) {
        return failure(snapshot, options, status, executionStatus(status), failureBarrelIndex, failureFieldId);
    }

    private static ExactBooleanScoringContext failure(
            final ExecutionSnapshot snapshot,
            final ScoringOptions options,
            final ScalarScorerPreparationStatus status,
            final ExactBooleanExecutionStatus executionStatus,
            final int failureBarrelIndex,
            final int failureFieldId) {
        return new ExactBooleanScoringContext(
                snapshot,
                options,
                status,
                executionStatus,
                new IdentityHashMap<>(),
                new PreparedTermScorer[0],
                new PreparedPrefixScorer[0],
                new PreparedPhraseProximityScorer[0],
                failureBarrelIndex,
                failureFieldId,
                0L,
                0L);
    }

    boolean prepared() {
        return this.status == ScalarScorerPreparationStatus.SUCCESS;
    }

    ScalarScorerPreparationStatus status() {
        return this.status;
    }

    boolean lengthRequired() {
        return this.options.model() == ScoringModel.BM25;
    }

    long estimate(final BoundExactBooleanQuery query, final int barrelIndex) {
        if (this.estimates == null) {
            this.estimates = new IdentityHashMap<>();
        } else if (barrelIndex != this.estimateBarrel) {
            this.estimates.clear();
        }
        this.estimateBarrel = barrelIndex;
        final Long known = this.estimates.get(query);
        if (known != null) {
            return known;
        }
        final long value = query.computeG9Cardinality(this, barrelIndex);
        this.estimates.put(query, value);
        return value;
    }

    ExecutionBarrel barrel(final int barrelIndex) {
        return this.snapshot.barrel(barrelIndex);
    }

    PreparedTermScorer scorer(final BoundExactTerm term) {
        final Integer slot = this.operandSlots.get(term);
        return slot == null ? null : this.scorers[slot];
    }

    int uniqueTermCount() {
        return this.scorers.length;
    }

    PreparedPrefixScorer prefixScorer(final BoundPrefix prefix) {
        final Integer slot = this.operandSlots.get(prefix);
        return slot == null ? null : this.prefixScorers[slot];
    }

    PreparedPhraseProximityScorer phraseProximityScorer(final BoundPhraseProximity phraseProximity) {
        final Integer slot = this.operandSlots.get(phraseProximity);
        return slot == null ? null : this.phraseProximityScorers[slot];
    }

    long estimatedPrefixDocumentFrequencyCount() {
        return this.estimatedPrefixDocumentFrequencyCount;
    }

    long estimatedPhraseProximityDocumentFrequencyCount() {
        return this.estimatedPhraseProximityDocumentFrequencyCount;
    }

    ExactBooleanExecutionResult failureResult() {
        if (this.failureBarrelIndex >= 0 && this.failureBarrelIndex < this.snapshot.barrelCount()) {
            final ExecutionBarrel barrel = this.snapshot.barrel(this.failureBarrelIndex);
            return ExactBooleanExecutionResult.scoringFailure(
                    this.executionStatus,
                    barrel.barrelId(),
                    barrel.barrelGeneration(),
                    -1,
                    this.failureFieldId);
        }
        return ExactBooleanExecutionResult.scoringFailure(this.executionStatus, -1L, -1L, -1, this.failureFieldId);
    }

    static ExactBooleanExecutionStatus executionStatus(final ScalarScorerPreparationStatus status) {
        return switch (status) {
            case FIELD_STATISTICS_ABSENT, FIELD_STATISTICS_UNAVAILABLE ->
                    ExactBooleanExecutionStatus.SCORING_FIELD_STATISTICS_UNAVAILABLE;
            case TERM_STATISTICS_ABSENT, TERM_STATISTICS_UNAVAILABLE ->
                    ExactBooleanExecutionStatus.SCORING_TERM_STATISTICS_UNAVAILABLE;
            case FIELD_LENGTH_VIEW_UNSUPPORTED ->
                    ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
            case INVALID_STATISTICS -> ExactBooleanExecutionStatus.SCORING_STATISTICS_INVALID;
            case UNSUPPORTED_MODEL -> ExactBooleanExecutionStatus.SCORING_MODEL_UNSUPPORTED;
            case SUCCESS -> throw new IllegalArgumentException("Successful scorer preparation has no failure status.");
        };
    }

    static final class PreparedTermScorerCache {

        private final FieldTermSlots slots;
        private final PreparedTermScorer[] scorers;

        PreparedTermScorerCache(final int maximumSize) {
            if (maximumSize <= 0) {
                throw new IllegalArgumentException("maximumSize must be positive: " + maximumSize);
            }
            this.slots = new FieldTermSlots(maximumSize);
            this.scorers = new PreparedTermScorer[maximumSize];
        }

        PreparedTermScorer scorer(
                final ScoringSnapshotContext fieldContext,
                final int fieldId,
                final long termHashHigh,
                final long termHashLow) {
            return scorer(fieldContext, fieldId, termHashHigh, termHashLow, null, -1);
        }

        PreparedTermScorer scorer(final ScoringSnapshotContext fieldContext, final int fieldId, final long termHashHigh,
                final long termHashLow, final PrefixTermCoverage coverage, final int term) {
            Objects.requireNonNull(fieldContext, "fieldContext");
            final int slot = this.slots.intern(fieldId, termHashHigh, termHashLow);
            PreparedTermScorer scorer = this.scorers[slot];
            if (scorer == null) {
                scorer = PreparedTermScorer.prepareExactTerm(fieldContext, termHashHigh, termHashLow, coverage, term);
                this.scorers[slot] = scorer;
            }
            return scorer;
        }
    }
}
