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
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Objects;
import org.egothor.kernel.api.query.PrefixScoringMode;
import org.egothor.kernel.api.term.FieldTermKey;

sealed interface BoundExactBooleanQuery
        permits BoundExactBooleanQuery.BoundExactTerm,
                BoundExactBooleanQuery.BoundPrefix,
                BoundExactBooleanQuery.BoundPhraseProximity,
                BoundExactBooleanQuery.PlannedOperator {

    long UNKNOWN_COST = Long.MAX_VALUE / 4L;

    final class TermBindingContext {

        private final ExecutionSnapshot snapshot;
        private ExecutionBarrel barrel;
        private final FieldTermSlots slots;
        private ExecutionTermEntry[] entries;
        private HashMap<Integer, FieldLengthSlot> lengths;
        private IdentityHashMap<BoundExactBooleanQuery, Long> estimates;

        TermBindingContext(final ExecutionBarrel barrel, final int initialCapacity) {
            this(null, barrel, initialCapacity);
        }

        TermBindingContext(final ExecutionSnapshot snapshot, final ExecutionBarrel barrel, final int initialCapacity) {
            this.snapshot = snapshot;
            this.barrel = Objects.requireNonNull(barrel, "barrel");
            final int capacity = Math.max(1, initialCapacity);
            this.slots = new FieldTermSlots(capacity);
            this.entries = new ExecutionTermEntry[capacity];
        }

        ExecutionBarrel barrel() {
            return this.barrel;
        }

        void reset(final ExecutionBarrel nextBarrel) {
            this.barrel = Objects.requireNonNull(nextBarrel, "nextBarrel");
            Arrays.fill(this.entries, 0, this.slots.size(), null);
            if (this.estimates != null) {
                this.estimates.clear();
            }
            if (this.lengths != null) {
                this.lengths.clear();
            }
        }

        long estimate(final BoundExactBooleanQuery query, final int barrelIndex) {
            if (this.estimates == null) {
                this.estimates = new IdentityHashMap<>();
            }
            final Long known = this.estimates.get(query);
            if (known != null) {
                return known;
            }
            final long value = query.computeCardinality(this, barrelIndex);
            this.estimates.put(query, value);
            return value;
        }

        FieldLengthSlot fieldLengths(final int fieldId) {
            if (this.lengths == null) {
                this.lengths = new HashMap<>();
            }
            FieldLengthSlot slot = this.lengths.get(fieldId);
            if (slot == null) {
                slot = new FieldLengthSlot(this.barrel, fieldId);
                this.lengths.put(fieldId, slot);
            }
            return slot;
        }

        ExecutionTermEntry bind(final BoundExactTerm term) {
            Objects.requireNonNull(term, "term");
            return bind(term.fieldId(), term.termHashHigh(), term.termHashLow());
        }

        ExecutionTermEntry bind(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow) {
            final int slot = this.slots.intern(fieldId, termHashHigh, termHashLow);
            if (slot == this.entries.length) {
                this.entries = Arrays.copyOf(this.entries, Math.multiplyExact(slot, 2));
            }
            if (this.entries[slot] == null) {
                this.entries[slot] = this.barrel.bindExactTerm(fieldId, termHashHigh, termHashLow);
            }
            return this.entries[slot];
        }
    }

    /** Barrel-local length evidence shared by siblings for the current candidate. */
    final class FieldLengthSlot {
        private final ExecutionFieldLengthView view = new ExecutionFieldLengthView();
        private final boolean available;
        private int lastDoc = -1;
        private int length;

        FieldLengthSlot(final ExecutionBarrel barrel, final int fieldId) {
            this.available = barrel.scoringStatistics().bindFieldLengthView(fieldId, this.view);
        }

        boolean bound() {
            return this.view.bound();
        }

        int lengthOrUnavailable(final int doc) {
            if (doc != this.lastDoc) {
                this.length = this.view.lengthOrUnavailable(doc);
                this.lastDoc = doc;
            }
            return this.length;
        }
    }

    default long workPerCandidate() {
        return 1L;
    }

    static long cappedSum(final long left, final long right, final long limit) {
        return right >= limit - left ? limit : left + right;
    }

    /** Properties of immutable operands, folded once during query binding. */
    record OperatorPlan(List<BoundExactBooleanQuery> operands, boolean positive, boolean degraded,
            boolean prefix, boolean scoring, boolean matching, int clauses, int maxSlots, long work) {
        static OperatorPlan build(final List<BoundExactBooleanQuery> source, final boolean and, final boolean negate) {
            final List<BoundExactBooleanQuery> children = List.copyOf(source);
            if (children.isEmpty()) {
                throw new IllegalArgumentException("operands must not be empty.");
            }
            boolean positive = !and;
            boolean degraded = false;
            boolean prefix = false;
            boolean scoring = true;
            boolean matching = true;
            int clauses = 0;
            int maxSlots = 0;
            long work = 0L;
            for (final BoundExactBooleanQuery child : children) {
                positive = and ? positive || child.hasPositiveAnchor() : positive && child.hasPositiveAnchor();
                degraded |= child.hasDegradedPrefixOmission();
                prefix |= child.hasPrefixClause();
                matching &= child.supportsG9Matching();
                scoring &= and && child instanceof BoundExactNot ? child.supportsG9Matching()
                        : child.supportsG9ExactScoring();
                clauses = Math.addExact(clauses, child.phraseProximityClauseCount());
                maxSlots = Math.max(maxSlots, child.maxPhraseProximityRetainedTermCount());
                work = cappedSum(work, child.workPerCandidate(), UNKNOWN_COST);
            }
            return new OperatorPlan(children, !negate && positive, degraded, prefix, scoring, matching,
                    clauses, maxSlots, negate ? 1L : work);
        }
    }

    sealed interface PlannedOperator extends BoundExactBooleanQuery permits BoundExactAnd, BoundExactOr, BoundExactNot {
        OperatorPlan plan();

        default List<BoundExactBooleanQuery> operands() {
            return plan().operands();
        }

        @Override
        default boolean hasPositiveAnchor() {
            return plan().positive();
        }

        @Override
        default boolean hasDegradedPrefixOmission() {
            return plan().degraded();
        }

        @Override
        default boolean hasPrefixClause() {
            return plan().prefix();
        }

        @Override
        default boolean supportsG9ExactScoring() {
            return plan().scoring();
        }

        @Override
        default boolean supportsG9Matching() {
            return plan().matching();
        }

        @Override
        default boolean hasPhraseProximityClause() {
            return plan().clauses() > 0;
        }

        @Override
        default int phraseProximityClauseCount() {
            return plan().clauses();
        }

        @Override
        default int maxPhraseProximityRetainedTermCount() {
            return plan().maxSlots();
        }

        @Override
        default long workPerCandidate() {
            return plan().work();
        }

    }

    boolean hasPositiveAnchor();

    boolean hasDegradedPrefixOmission();

    default boolean hasPrefixClause() {
        return false;
    }

    default boolean supportsG9ExactScoring() {
        return false;
    }

    default boolean supportsG9Matching() {
        return false;
    }

    default void collectPositiveExactTerms(final ArrayList<BoundExactTerm> terms) {
        // Non-exact or negative-only clauses do not contribute G9e1 scoring terms.
    }

    default void collectPositivePrefixes(final ArrayList<BoundPrefix> prefixes) {
        // Non-prefix or negative-only clauses do not contribute G9e2 prefix scorers.
    }

    default void collectPositivePhraseProximities(final ArrayList<BoundPhraseProximity> phraseProximities) {
        // Non-positional or negative-only clauses do not contribute G9e3 phrase/proximity scorers.
    }

    default long g9Cardinality(final ExactBooleanScoringContext context, final int barrelIndex) {
        return context.estimate(this, barrelIndex);
    }

    default long computeG9Cardinality(final ExactBooleanScoringContext context, final int barrelIndex) {
        return UNKNOWN_COST;
    }

    default void collectG9CandidateTerms(
            final ExactBooleanScoringContext context,
            final int barrelIndex,
            final ArrayList<ExecutionTermEntry> terms) {
        // Non-exact or negative-only clauses do not contribute G9e1 candidate anchors.
    }

    default boolean hasPhraseProximityClause() {
        return false;
    }

    default int phraseProximityClauseCount() {
        return 0;
    }

    default int maxPhraseProximityRetainedTermCount() {
        return 0;
    }

    default long cardinality(final TermBindingContext bindings, final int barrelIndex) {
        return bindings.estimate(this, barrelIndex);
    }

    long computeCardinality(TermBindingContext bindings, int barrelIndex);

    void collectCandidateTerms(TermBindingContext bindings, int barrelIndex, ArrayList<ExecutionTermEntry> terms);

    BarrelScorer scorer(TermBindingContext bindings, int barrelIndex);

    default BarrelScorer scorer(
            final TermBindingContext bindings,
            final int barrelIndex,
            final PhraseProximityExecutionContext phraseProximityContext) {
        return scorer(bindings, barrelIndex);
    }

    static G9BarrelScorer g9Scorer(
            final BoundExactBooleanQuery query,
            final ExactBooleanScoringContext context,
            final TermBindingContext bindings,
            final int barrelIndex,
            final PhraseProximityExecutionContext phraseProximityContext) {
        if (query instanceof BoundExactTerm term) {
            return term.g9Scorer(context, bindings, barrelIndex);
        }
        if (query instanceof BoundPrefix prefix) {
            return prefix.g9Scorer(context, bindings, barrelIndex);
        }
        if (query instanceof BoundPhraseProximity phraseProximity) {
            return phraseProximity.g9Scorer(context, bindings, barrelIndex, phraseProximityContext);
        }
        if (query instanceof BoundExactAnd and) {
            return and.g9Scorer(context, bindings, barrelIndex, phraseProximityContext);
        }
        if (query instanceof BoundExactOr or) {
            return or.g9Scorer(context, bindings, barrelIndex, phraseProximityContext);
        }
        if (query instanceof BoundExactNot not) {
            return new G9NotScorer(g9Matcher(not.operand(), bindings, barrelIndex, phraseProximityContext));
        }
        throw new IllegalArgumentException("Query shape is not supported by G9e1 exact scoring.");
    }

    static G9BarrelScorer g9Matcher(
            final BoundExactBooleanQuery query,
            final TermBindingContext bindings,
            final int barrelIndex,
            final PhraseProximityExecutionContext phraseProximityContext) {
        if (query instanceof BoundExactTerm term) {
            return new G9TermMatcher(bindings.bind(term));
        }
        if (query instanceof BoundPrefix prefix) {
            return prefix.g9Matcher(bindings, barrelIndex);
        }
        if (query instanceof BoundPhraseProximity phraseProximity) {
            return phraseProximity.g9Matcher(bindings, barrelIndex, phraseProximityContext);
        }
        if (query instanceof BoundExactAnd and) {
            return composite(and.operands(), true, null, bindings, barrelIndex, phraseProximityContext);
        }
        if (query instanceof BoundExactOr or) {
            return composite(or.operands(), false, null, bindings, barrelIndex, phraseProximityContext);
        }
        if (query instanceof BoundExactNot not) {
            return new G9NotScorer(g9Matcher(not.operand(), bindings, barrelIndex, phraseProximityContext));
        }
        throw new IllegalArgumentException("Query shape is not supported by G9e1 exact matching.");
    }

    /** Tests required dictionary entries before more expensive compound cardinalities. */
    private static boolean emptyConjunction(final List<BoundExactBooleanQuery> operands,
            final TermBindingContext bindings, final ExactBooleanScoringContext context, final int barrel) {
        for (int pass = 0; pass < 2; pass++) {
            for (final BoundExactBooleanQuery operand : operands) {
                if (operand instanceof BoundExactNot || (operand instanceof BoundExactTerm) != (pass == 0)) {
                    continue;
                }
                final long df = context == null ? operand.cardinality(bindings, barrel)
                        : operand.g9Cardinality(context, barrel);
                if (df == 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static G9BarrelScorer composite(final List<BoundExactBooleanQuery> logical, final boolean conjunction,
            final ExactBooleanScoringContext context, final TermBindingContext bindings, final int barrel,
            final PhraseProximityExecutionContext positions) {
        if (conjunction && emptyConjunction(logical, bindings, context, barrel)) {
            return G9EmptyScorer.INSTANCE;
        }
        final SiblingTermLayout repeats = SiblingTermLayout.repeatedTerms(logical);
        final List<BoundExactBooleanQuery> physical = repeats == null ? logical : repeats.operands();
        final G9BarrelScorer[] children = new G9BarrelScorer[physical.size()];
        final boolean[] prohibited = conjunction ? new boolean[children.length] : null;
        for (int i = 0; i < children.length; i++) {
            final BoundExactBooleanQuery child = physical.get(i);
            if (conjunction && child instanceof BoundExactNot not) {
                prohibited[i] = true;
                children[i] = g9Matcher(not.operand(), bindings, barrel, positions);
            } else {
                children[i] = context == null ? g9Matcher(child, bindings, barrel, positions)
                        : g9Scorer(child, context, bindings, barrel, positions);
            }
        }
        return conjunction ? new G9AndScorer(children, prohibited, physical, context, bindings, barrel, repeats)
                : new G9OrScorer(children, context == null, repeats);
    }

    record BoundExactTerm(int fieldId, long termHashHigh, long termHashLow, int sourceOrder)
            implements BoundExactBooleanQuery {

        public BoundExactTerm {
            if (fieldId < 0) {
                throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
            }
            if (sourceOrder < 0) {
                throw new IllegalArgumentException("sourceOrder must be non-negative: " + sourceOrder);
            }
        }

        BoundExactTerm(final FieldTermKey key, final int sourceOrder) {
            this(
                    Objects.requireNonNull(key, "key").fieldId(),
                    key.termHashHigh(),
                    key.termHashLow(),
                    sourceOrder);
        }

        FieldTermKey key() {
            return new FieldTermKey(this.fieldId, this.termHashHigh, this.termHashLow);
        }

        @Override
        public boolean hasPositiveAnchor() {
            return true;
        }

        @Override
        public boolean hasDegradedPrefixOmission() {
            return false;
        }

        @Override
        public boolean supportsG9ExactScoring() {
            return true;
        }

        @Override
        public boolean supportsG9Matching() {
            return true;
        }

        @Override
        public void collectPositiveExactTerms(final ArrayList<BoundExactTerm> terms) {
            terms.add(this);
        }

        @Override
        public long computeG9Cardinality(final ExactBooleanScoringContext context, final int barrelIndex) {
            final PreparedTermScorer scorer = context.scorer(this);
            if (scorer == null) {
                return 0L;
            }
            final long estimate = scorer.termEntry(barrelIndex).termDocumentFrequency();
            if (estimate == ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN) {
                return UNKNOWN_COST;
            }
            return estimate;
        }

        @Override
        public void collectG9CandidateTerms(
                final ExactBooleanScoringContext context,
                final int barrelIndex,
                final ArrayList<ExecutionTermEntry> terms) {
            final PreparedTermScorer scorer = context.scorer(this);
            if (scorer == null) {
                return;
            }
            final ExecutionTermEntry entry = scorer.termEntry(barrelIndex);
            if (entry.termDocumentFrequency() != 0L) {
                terms.add(entry);
            }
        }

        @Override
        public long computeCardinality(final TermBindingContext bindings, final int barrelIndex) {
            final long estimate = bindings.bind(this).termDocumentFrequency();
            if (estimate == ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN) {
                return UNKNOWN_COST;
            }
            return estimate;
        }

        @Override
        public void collectCandidateTerms(
                final TermBindingContext bindings,
                final int barrelIndex,
                final ArrayList<ExecutionTermEntry> terms) {
            final ExecutionTermEntry entry = bindings.bind(this);
            if (entry.termDocumentFrequency() != 0L) {
                terms.add(entry);
            }
        }

        @Override
        public BarrelScorer scorer(final TermBindingContext bindings, final int barrelIndex) {
            return new TermScorer(bindings, this);
        }

        G9BarrelScorer g9Scorer(final ExactBooleanScoringContext context, final TermBindingContext bindings, final int barrelIndex) {
            return new G9TermScorer(context, bindings, this, barrelIndex);
        }
    }

    final class BoundPrefix implements BoundExactBooleanQuery {

        private final int fieldId;
        private final PrefixExpansionResult expansion;

        BoundPrefix(
                final int fieldId,
                final PrefixExpansionResult expansion,
                final int sourceOrderStart) {
            if (fieldId < 0) {
                throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
            }
            if (sourceOrderStart < 0) {
                throw new IllegalArgumentException("sourceOrderStart must be non-negative: " + sourceOrderStart);
            }
            this.fieldId = fieldId;
            this.expansion = Objects.requireNonNull(expansion, "expansion");
            if (this.expansion.fieldId() != fieldId) {
                throw new IllegalArgumentException("expansion field id must match fieldId.");
            }
        }

        @Override
        public long workPerCandidate() {
            return this.expansion.acceptedTermCount();
        }

        @Override
        public boolean hasPositiveAnchor() {
            return true;
        }

        @Override
        public boolean hasDegradedPrefixOmission() {
            return this.expansion.hasDegradedOmission();
        }

        @Override
        public boolean hasPrefixClause() {
            return true;
        }

        @Override
        public boolean supportsG9ExactScoring() {
            return true;
        }

        @Override
        public boolean supportsG9Matching() {
            return true;
        }

        @Override
        public void collectPositivePrefixes(final ArrayList<BoundPrefix> prefixes) {
            prefixes.add(this);
        }

        @Override
        public long computeG9Cardinality(final ExactBooleanScoringContext context, final int barrelIndex) {
            final PreparedPrefixScorer scorer = context.prefixScorer(this);
            if (scorer == null) {
                return 0L;
            }
            return Math.min(context.barrel(barrelIndex).maxDoc(), scorer.candidateCost(barrelIndex));
        }

        @Override
        public void collectG9CandidateTerms(
                final ExactBooleanScoringContext context,
                final int barrelIndex,
                final ArrayList<ExecutionTermEntry> terms) {
            final PreparedPrefixScorer scorer = context.prefixScorer(this);
            if (scorer == null || !scorer.barrelParticipates(barrelIndex)) {
                return;
            }
            for (int termIndex = 0; termIndex < scorer.localCount(barrelIndex); termIndex++) {
                final ExecutionTermEntry entry = scorer.localEntry(barrelIndex, termIndex);
                if (entry.termDocumentFrequency() != 0L) {
                    terms.add(entry);
                }
            }
        }

        @Override
        public long computeCardinality(final TermBindingContext bindings, final int barrelIndex) {
            if (!barrelParticipates(bindings, barrelIndex) || this.expansion.acceptedTermCount() == 0) {
                return 0L;
            }
            final long limit = bindings.barrel().maxDoc();
            long cost = 0L;
            final PrefixTermCoverage coverage = this.expansion.coverage(bindings.snapshot);
            final int count = coverage == null ? this.expansion.acceptedTermCount() : coverage.localCount(barrelIndex);
            for (int local = 0; local < count; local++) {
                final int termIndex = coverage == null ? local : coverage.localTerm(barrelIndex, local);
                final long estimate = bindings.bind(
                        this.fieldId,
                        this.expansion.termHashHigh(termIndex),
                        this.expansion.termHashLow(termIndex)).termDocumentFrequency();
                if (estimate == ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN) {
                    return limit;
                }
                cost = cappedSum(cost, estimate, limit);
            }
            return cost;
        }

        @Override
        public void collectCandidateTerms(
                final TermBindingContext bindings,
                final int barrelIndex,
                final ArrayList<ExecutionTermEntry> terms) {
            if (!barrelParticipates(bindings, barrelIndex)) {
                return;
            }
            final PrefixTermCoverage coverage = this.expansion.coverage(bindings.snapshot);
            final int count = coverage == null ? this.expansion.acceptedTermCount() : coverage.localCount(barrelIndex);
            for (int local = 0; local < count; local++) {
                final int termIndex = coverage == null ? local : coverage.localTerm(barrelIndex, local);
                final ExecutionTermEntry entry = bindings.bind(
                        this.fieldId,
                        this.expansion.termHashHigh(termIndex),
                        this.expansion.termHashLow(termIndex));
                if (entry.termDocumentFrequency() != 0L) {
                    terms.add(entry);
                }
            }
        }

        @Override
        public BarrelScorer scorer(final TermBindingContext bindings, final int barrelIndex) {
            if (!barrelParticipates(bindings, barrelIndex)) {
                return EmptyScorer.INSTANCE;
            }
            return new PrefixScorer(bindings, this.fieldId, this.expansion, barrelIndex);
        }

        private boolean barrelParticipates(final TermBindingContext bindings, final int barrelIndex) {
            return this.expansion.participates(barrelIndex, this.expansion.coverage(bindings.snapshot));
        }

        int fieldId() {
            return this.fieldId;
        }

        PrefixExpansionResult expansion() {
            return this.expansion;
        }

        G9BarrelScorer g9Scorer(
                final ExactBooleanScoringContext context,
                final TermBindingContext bindings,
                final int barrelIndex) {
            final PreparedPrefixScorer scorer = context.prefixScorer(this);
            if (scorer == null || !scorer.barrelParticipates(barrelIndex)) {
                return G9EmptyScorer.INSTANCE;
            }
            return new G9PrefixScorer(bindings, scorer, barrelIndex);
        }

        G9BarrelScorer g9Matcher(final TermBindingContext bindings, final int barrelIndex) {
            if (!barrelParticipates(bindings, barrelIndex)) {
                return G9EmptyScorer.INSTANCE;
            }
            return new G9PrefixMatcher(bindings, this.fieldId, this.expansion, barrelIndex);
        }
    }

    final class BoundPhraseProximity implements BoundExactBooleanQuery {

        private final BoundPhraseProximityClause clause;
        private final BoundExactTerm[] componentTerms;
        private final int[] documentSlots;
        private final int[] firstOccurrence;
        private final int uniqueCount;

        BoundPhraseProximity(final BoundPhraseProximityClause clause) {
            this.clause = Objects.requireNonNull(clause, "clause");
            this.componentTerms = new BoundExactTerm[this.clause.retainedTermCount()];
            this.documentSlots = new int[this.componentTerms.length];
            this.firstOccurrence = new int[this.componentTerms.length];
            final FieldTermSlots slots = new FieldTermSlots(this.componentTerms.length);
            for (int index = 0; index < this.componentTerms.length; index++) {
                final int size = slots.size();
                final int slot = slots.intern(this.clause.fieldId(), this.clause.termHashHigh(index),
                        this.clause.termHashLow(index));
                this.documentSlots[index] = slot;
                if (size == slot) {
                    this.firstOccurrence[slot] = index;
                }
                this.componentTerms[index] = new BoundExactTerm(
                        this.clause.fieldId(),
                        this.clause.termHashHigh(index),
                        this.clause.termHashLow(index),
                        this.clause.sourceOrder() + index);
            }
            this.uniqueCount = slots.size();
        }

        BoundPhraseProximityClause clause() {
            return this.clause;
        }

        int retainedTermCount() {
            return this.componentTerms.length;
        }

        BoundExactTerm componentTerm(final int index) {
            Objects.checkIndex(index, this.componentTerms.length);
            return this.componentTerms[index];
        }

        @Override
        public long workPerCandidate() {
            return 2L * this.componentTerms.length;
        }

        @Override
        public boolean hasPositiveAnchor() {
            return true;
        }

        @Override
        public boolean hasDegradedPrefixOmission() {
            return false;
        }

        @Override
        public boolean hasPhraseProximityClause() {
            return true;
        }

        @Override
        public boolean supportsG9Matching() {
            return true;
        }

        @Override
        public boolean supportsG9ExactScoring() {
            return true;
        }

        @Override
        public void collectPositivePhraseProximities(final ArrayList<BoundPhraseProximity> phraseProximities) {
            phraseProximities.add(this);
        }

        @Override
        public int phraseProximityClauseCount() {
            return 1;
        }

        @Override
        public int maxPhraseProximityRetainedTermCount() {
            return this.componentTerms.length;
        }

        @Override
        public long computeCardinality(final TermBindingContext bindings, final int barrelIndex) {
            long bestCost = UNKNOWN_COST;
            for (final BoundExactTerm term : this.componentTerms) {
                final long estimate = bindings.bind(term).termDocumentFrequency();
                if (estimate == 0L) {
                    return 0L;
                }
                final long cost = estimate == ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN ? UNKNOWN_COST : estimate;
                if (cost < bestCost) {
                    bestCost = cost;
                }
            }
            return bestCost;
        }

        @Override
        public long computeG9Cardinality(final ExactBooleanScoringContext context, final int barrelIndex) {
            final PreparedPhraseProximityScorer scorer = context.phraseProximityScorer(this);
            return scorer == null ? 0L : scorer.candidateCost(barrelIndex);
        }

        @Override
        public void collectCandidateTerms(
                final TermBindingContext bindings,
                final int barrelIndex,
                final ArrayList<ExecutionTermEntry> terms) {
            ExecutionTermEntry bestTerm = null;
            long bestCost = UNKNOWN_COST;
            for (final BoundExactTerm term : this.componentTerms) {
                final ExecutionTermEntry entry = bindings.bind(term);
                final long estimate = entry.termDocumentFrequency();
                if (estimate == 0L) {
                    return;
                }
                final long cost = estimate == ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN ? UNKNOWN_COST : estimate;
                if (bestTerm == null || cost < bestCost) {
                    bestTerm = entry;
                    bestCost = cost;
                }
            }
            if (bestTerm != null) {
                terms.add(bestTerm);
            }
        }

        @Override
        public void collectG9CandidateTerms(
                final ExactBooleanScoringContext context,
                final int barrelIndex,
                final ArrayList<ExecutionTermEntry> terms) {
            final PreparedPhraseProximityScorer scorer = context.phraseProximityScorer(this);
            if (scorer != null) {
                scorer.collectCandidateTerms(barrelIndex, terms);
            }
        }

        @Override
        public BarrelScorer scorer(final TermBindingContext bindings, final int barrelIndex) {
            return new PhraseProximityScorer(bindings, this, null, barrelIndex);
        }

        @Override
        public BarrelScorer scorer(
                final TermBindingContext bindings,
                final int barrelIndex,
                final PhraseProximityExecutionContext phraseProximityContext) {
            return new PhraseProximityScorer(bindings, this, phraseProximityContext, barrelIndex);
        }

        G9BarrelScorer g9Matcher(
                final TermBindingContext bindings,
                final int barrelIndex,
                final PhraseProximityExecutionContext phraseProximityContext) {
            return new G9PhraseProximityMatcher(bindings, this, phraseProximityContext, barrelIndex);
        }

        G9BarrelScorer g9Scorer(
                final ExactBooleanScoringContext context,
                final TermBindingContext bindings,
                final int barrelIndex,
                final PhraseProximityExecutionContext phraseProximityContext) {
            final PreparedPhraseProximityScorer scorer = context.phraseProximityScorer(this);
            if (scorer == null || !scorer.hasScoringEvidence()) {
                return G9EmptyScorer.INSTANCE;
            }
            return new G9PhraseProximityScorer(bindings, scorer, this, phraseProximityContext, barrelIndex);
        }
    }

    record BoundExactAnd(OperatorPlan plan) implements PlannedOperator {

        BoundExactAnd(final List<BoundExactBooleanQuery> operands) {
            this(OperatorPlan.build(operands, true, false));
        }

        @Override
        public long computeCardinality(final TermBindingContext bindings, final int barrelIndex) {
            long bestCost = UNKNOWN_COST;
            for (final BoundExactBooleanQuery operand : operands()) {
                if (!(operand instanceof BoundExactNot) && operand.hasPositiveAnchor()) {
                    final long cost = operand.cardinality(bindings, barrelIndex);
                    if (cost < bestCost) {
                        bestCost = cost;
                    }
                }
            }
            return bestCost;
        }

        @Override
        public void collectCandidateTerms(
                final TermBindingContext bindings,
                final int barrelIndex,
                final ArrayList<ExecutionTermEntry> terms) {
            BoundExactBooleanQuery best = null;
            long bestCost = UNKNOWN_COST;
            for (final BoundExactBooleanQuery operand : operands()) {
                if (!(operand instanceof BoundExactNot) && operand.hasPositiveAnchor()) {
                    final long cost = operand.cardinality(bindings, barrelIndex);
                    if (best == null || cost < bestCost
                            || (cost == bestCost && operand.workPerCandidate() < best.workPerCandidate())) {
                        best = operand;
                        bestCost = cost;
                    }
                }
            }
            if (best != null) {
                best.collectCandidateTerms(bindings, barrelIndex, terms);
            }
        }

        @Override
        public long computeG9Cardinality(final ExactBooleanScoringContext context, final int barrelIndex) {
            long bestCost = UNKNOWN_COST;
            for (final BoundExactBooleanQuery operand : operands()) {
                if (!(operand instanceof BoundExactNot) && operand.hasPositiveAnchor()) {
                    final long cost = operand.g9Cardinality(context, barrelIndex);
                    if (cost < bestCost) {
                        bestCost = cost;
                    }
                }
            }
            return bestCost;
        }

        @Override
        public void collectG9CandidateTerms(
                final ExactBooleanScoringContext context,
                final int barrelIndex,
                final ArrayList<ExecutionTermEntry> terms) {
            BoundExactBooleanQuery best = null;
            long bestCost = UNKNOWN_COST;
            for (final BoundExactBooleanQuery operand : operands()) {
                if (!(operand instanceof BoundExactNot) && operand.hasPositiveAnchor()) {
                    final long cost = operand.g9Cardinality(context, barrelIndex);
                    if (best == null || cost < bestCost
                            || (cost == bestCost && operand.workPerCandidate() < best.workPerCandidate())) {
                        best = operand;
                        bestCost = cost;
                    }
                }
            }
            if (best != null) {
                best.collectG9CandidateTerms(context, barrelIndex, terms);
            }
        }

        @Override
        public BarrelScorer scorer(final TermBindingContext bindings, final int barrelIndex) {
            return scorer(bindings, barrelIndex, null);
        }

        @Override
        public BarrelScorer scorer(
                final TermBindingContext bindings,
                final int barrelIndex,
                final PhraseProximityExecutionContext phraseProximityContext) {
            if (emptyConjunction(operands(), bindings, null, barrelIndex)) {
                return EmptyScorer.INSTANCE;
            }
            final BarrelScorer[] scorers = new BarrelScorer[operands().size()];
            final boolean[] prohibited = new boolean[operands().size()];
            for (int index = 0; index < operands().size(); index++) {
                final BoundExactBooleanQuery operand = operands().get(index);
                prohibited[index] = operand instanceof BoundExactNot;
                scorers[index] = prohibited[index]
                        ? ((BoundExactNot) operand).operand().scorer(bindings, barrelIndex, phraseProximityContext)
                        : operand.scorer(bindings, barrelIndex, phraseProximityContext);
            }
            return new AndScorer(scorers, prohibited);
        }

        @Override
        public void collectPositiveExactTerms(final ArrayList<BoundExactTerm> terms) {
            for (final BoundExactBooleanQuery operand : operands()) {
                if (!(operand instanceof BoundExactNot)) {
                    operand.collectPositiveExactTerms(terms);
                }
            }
        }

        @Override
        public void collectPositivePrefixes(final ArrayList<BoundPrefix> prefixes) {
            for (final BoundExactBooleanQuery operand : operands()) {
                if (!(operand instanceof BoundExactNot)) {
                    operand.collectPositivePrefixes(prefixes);
                }
            }
        }

        @Override
        public void collectPositivePhraseProximities(final ArrayList<BoundPhraseProximity> phraseProximities) {
            for (final BoundExactBooleanQuery operand : operands()) {
                if (!(operand instanceof BoundExactNot)) {
                    operand.collectPositivePhraseProximities(phraseProximities);
                }
            }
        }

        G9BarrelScorer g9Scorer(
                final ExactBooleanScoringContext context,
                final TermBindingContext bindings,
                final int barrelIndex,
                final PhraseProximityExecutionContext phraseProximityContext) {
            return composite(operands(), true, context, bindings, barrelIndex, phraseProximityContext);
        }
    }

    record BoundExactOr(OperatorPlan plan) implements PlannedOperator {

        BoundExactOr(final List<BoundExactBooleanQuery> operands) {
            this(OperatorPlan.build(operands, false, false));
        }

        @Override
        public long computeCardinality(final TermBindingContext bindings, final int barrelIndex) {
            final long limit = bindings.barrel().maxDoc();
            long cost = 0L;
            for (final BoundExactBooleanQuery operand : operands()) {
                cost = cappedSum(cost, operand.cardinality(bindings, barrelIndex), limit);
                if (cost == limit) {
                    break;
                }
            }
            return cost;
        }

        @Override
        public void collectCandidateTerms(
                final TermBindingContext bindings,
                final int barrelIndex,
                final ArrayList<ExecutionTermEntry> terms) {
            for (final BoundExactBooleanQuery operand : operands()) {
                operand.collectCandidateTerms(bindings, barrelIndex, terms);
            }
        }

        @Override
        public long computeG9Cardinality(final ExactBooleanScoringContext context, final int barrelIndex) {
            final long limit = context.barrel(barrelIndex).maxDoc();
            long cost = 0L;
            for (final BoundExactBooleanQuery operand : operands()) {
                cost = cappedSum(cost, operand.g9Cardinality(context, barrelIndex), limit);
                if (cost == limit) {
                    break;
                }
            }
            return cost;
        }

        @Override
        public void collectG9CandidateTerms(
                final ExactBooleanScoringContext context,
                final int barrelIndex,
                final ArrayList<ExecutionTermEntry> terms) {
            for (final BoundExactBooleanQuery operand : operands()) {
                operand.collectG9CandidateTerms(context, barrelIndex, terms);
            }
        }

        @Override
        public BarrelScorer scorer(final TermBindingContext bindings, final int barrelIndex) {
            return scorer(bindings, barrelIndex, null);
        }

        @Override
        public BarrelScorer scorer(
                final TermBindingContext bindings,
                final int barrelIndex,
                final PhraseProximityExecutionContext phraseProximityContext) {
            final BarrelScorer[] scorers = new BarrelScorer[operands().size()];
            for (int index = 0; index < operands().size(); index++) {
                scorers[index] = operands().get(index).scorer(bindings, barrelIndex, phraseProximityContext);
            }
            return new OrScorer(scorers);
        }

        @Override
        public void collectPositiveExactTerms(final ArrayList<BoundExactTerm> terms) {
            for (final BoundExactBooleanQuery operand : operands()) {
                operand.collectPositiveExactTerms(terms);
            }
        }

        @Override
        public void collectPositivePrefixes(final ArrayList<BoundPrefix> prefixes) {
            for (final BoundExactBooleanQuery operand : operands()) {
                operand.collectPositivePrefixes(prefixes);
            }
        }

        @Override
        public void collectPositivePhraseProximities(final ArrayList<BoundPhraseProximity> phraseProximities) {
            for (final BoundExactBooleanQuery operand : operands()) {
                operand.collectPositivePhraseProximities(phraseProximities);
            }
        }

        G9BarrelScorer g9Scorer(
                final ExactBooleanScoringContext context,
                final TermBindingContext bindings,
                final int barrelIndex,
                final PhraseProximityExecutionContext phraseProximityContext) {
            return composite(operands(), false, context, bindings, barrelIndex, phraseProximityContext);
        }
    }

    record BoundExactNot(OperatorPlan plan) implements PlannedOperator {

        BoundExactNot(final BoundExactBooleanQuery operand) {
            this(OperatorPlan.build(List.of(operand), false, true));
        }

        BoundExactBooleanQuery operand() {
            return operands().getFirst();
        }

        @Override
        public long computeCardinality(final TermBindingContext bindings, final int barrelIndex) {
            return UNKNOWN_COST;
        }

        @Override
        public void collectCandidateTerms(
                final TermBindingContext bindings,
                final int barrelIndex,
                final ArrayList<ExecutionTermEntry> terms) {
            // Negative clauses are membership filters over an outer positive candidate stream.
        }

        @Override
        public BarrelScorer scorer(final TermBindingContext bindings, final int barrelIndex) {
            return scorer(bindings, barrelIndex, null);
        }

        @Override
        public BarrelScorer scorer(
                final TermBindingContext bindings,
                final int barrelIndex,
                final PhraseProximityExecutionContext phraseProximityContext) {
            return new NotScorer(operand().scorer(bindings, barrelIndex, phraseProximityContext));
        }
    }

    final class EmptyScorer implements BarrelScorer {

        static final EmptyScorer INSTANCE = new EmptyScorer();

        private EmptyScorer() {
            // Singleton scorer for empty logical clauses.
        }

        @Override
        public boolean matches(final int localDocId) {
            return false;
        }

        @Override
        public double score(final int localDocId) {
            return 0.0D;
        }

        @Override
        public boolean fieldLengthUnavailable() {
            return false;
        }

        @Override
        public int failureFieldId() {
            return -1;
        }
    }

    interface BarrelScorer {

        boolean matches(int localDocId);

        double score(int localDocId);

        boolean fieldLengthUnavailable();

        default ExactBooleanExecutionStatus failureStatus() {
            return fieldLengthUnavailable()
                    ? ExactBooleanExecutionStatus.FIELD_LENGTH_UNAVAILABLE
                    : ExactBooleanExecutionStatus.SUCCESS;
        }

        int failureFieldId();
    }

    private static int alignPhrase(final ExecutionPostingCursor[] cursors, final int leadSlot, final int target) {
        if (cursors.length == 0 || cursors[leadSlot] == null) {
            return ExecutionPostingCursor.NO_MORE_DOCS;
        }
        final ExecutionPostingCursor lead = cursors[leadSlot];
        int candidate = lead.advanceTo(target);
        boolean aligned = false;
        while (candidate >= 0 && !aligned) {
            aligned = true;
            for (int slot = 0; slot < cursors.length; slot++) {
                if (slot != leadSlot) {
                    final ExecutionPostingCursor cursor = cursors[slot];
                    final int doc = cursor == null ? ExecutionPostingCursor.NO_MORE_DOCS : cursor.advanceTo(candidate);
                    if (doc < 0) {
                        return doc;
                    }
                    if (doc > candidate) {
                        candidate = lead.advanceTo(doc);
                        aligned = false;
                        break;
                    }
                }
            }
        }
        return candidate;
    }

    private static int positionalCost(final ExecutionPostingCursor[] cursors, final int doc) {
        int minimum = Integer.MAX_VALUE;
        for (final ExecutionPostingCursor cursor : cursors) {
            if (cursor != null && cursor.localDocId() == doc) {
                minimum = Math.min(minimum, cursor.frequency());
            }
        }
        return minimum;
    }

    enum DocumentMembership {
        PRESENT, ABSENT, REQUIRES_POSITIONS
    }

    interface G9BarrelScorer {

        /** Positions the document approximation without reading positions or scoring evidence. */
        int advanceCandidate(int target);

        default DocumentMembership cheapMembership(final int doc) {
            return advanceCandidate(doc) == doc ? DocumentMembership.PRESENT : DocumentMembership.ABSENT;
        }

        /** Estimated per-document positional verification cost once approximations are aligned. */
        default int verificationCost(final int doc) {
            return Integer.MAX_VALUE;
        }

        boolean matches(int localDocId);

        double score(int localDocId);

        default ExactBooleanExecutionStatus failureStatus() {
            return ExactBooleanExecutionStatus.SUCCESS;
        }

        default int failureFieldId() {
            return -1;
        }
    }

    /** One three-valued membership result per physical node in the active barrel. */
    abstract class MembershipScorer implements G9BarrelScorer {
        private int membershipDoc = -1;
        private DocumentMembership membership;

        @Override
        public final DocumentMembership cheapMembership(final int doc) {
            if (doc != this.membershipDoc) {
                this.membership = computeMembership(doc);
                this.membershipDoc = doc;
            }
            return this.membership;
        }

        abstract DocumentMembership computeMembership(int doc);
    }

    final class G9EmptyScorer implements G9BarrelScorer {

        static final G9EmptyScorer INSTANCE = new G9EmptyScorer();

        private G9EmptyScorer() {
            // Singleton scorer for empty G9 clauses.
        }

        @Override
        public int advanceCandidate(final int target) {
            return ExecutionPostingCursor.NO_MORE_DOCS;
        }

        @Override
        public boolean matches(final int localDocId) {
            return false;
        }

        @Override
        public double score(final int localDocId) {
            return 0.0D;
        }
    }

    final class G9TermScorer implements G9BarrelScorer {

        private final BoundExactTerm term;
        private final PreparedTermScorer scorer;
        private final ExecutionPostingCursor cursor;
        private final FieldLengthSlot fieldLengths;
        private final boolean lengthRequired;
        private ExactBooleanExecutionStatus failureStatus = ExactBooleanExecutionStatus.SUCCESS;
        private int failureFieldId = -1;

        G9TermScorer(
                final ExactBooleanScoringContext context,
                final TermBindingContext bindings,
                final BoundExactTerm term,
                final int barrelIndex) {
            this.term = Objects.requireNonNull(term, "term");
            this.scorer = context.scorer(term);
            this.lengthRequired = context.lengthRequired();
            if (this.scorer == null) {
                this.cursor = null;
                this.fieldLengths = null;
                return;
            }
            final ExecutionTermEntry entry = this.scorer.termEntry(barrelIndex);
            if (entry.termDocumentFrequency() == 0L) {
                this.cursor = null;
                this.fieldLengths = null;
                return;
            }
            this.cursor = entry.openCursor();
            if (this.lengthRequired) {
                this.fieldLengths = bindings.fieldLengths(this.term.fieldId());
                if (!this.fieldLengths.available) {
                    this.failureStatus = ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
                    this.failureFieldId = this.term.fieldId();
                }
            } else {
                this.fieldLengths = null;
            }
        }

        @Override
        public int advanceCandidate(final int target) {
            return this.cursor == null ? ExecutionPostingCursor.NO_MORE_DOCS : this.cursor.advanceTo(target);
        }

        @Override
        public boolean matches(final int localDocId) {
            return this.cursor != null && (this.cursor.localDocId() == localDocId || advanceCandidate(localDocId) == localDocId);
        }

        @Override
        public double score(final int localDocId) {
            if (!matches(localDocId)) {
                return 0.0D;
            }
            final int fieldLength;
            if (this.lengthRequired) {
                if (this.fieldLengths == null || !this.fieldLengths.bound()) {
                    this.failureStatus = ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
                    this.failureFieldId = this.term.fieldId();
                    return 0.0D;
                }
                fieldLength = this.fieldLengths.lengthOrUnavailable(localDocId);
                if (fieldLength <= 0 || fieldLength == ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE) {
                    this.failureStatus = ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
                    this.failureFieldId = this.term.fieldId();
                    return 0.0D;
                }
            } else {
                fieldLength = 0;
            }
            try {
                final double score = this.scorer.score(this.cursor.frequency(), fieldLength);
                return score;
            } catch (final ArithmeticException exception) {
                this.failureStatus = ExactBooleanExecutionStatus.SCORING_RESULT_NON_FINITE;
                this.failureFieldId = this.term.fieldId();
                return 0.0D;
            } catch (final IllegalArgumentException exception) {
                this.failureStatus = ExactBooleanExecutionStatus.SCORING_STATISTICS_INVALID;
                this.failureFieldId = this.term.fieldId();
                return 0.0D;
            }
        }

        @Override
        public ExactBooleanExecutionStatus failureStatus() {
            return this.failureStatus;
        }

        @Override
        public int failureFieldId() {
            return this.failureFieldId;
        }
    }

    final class G9TermMatcher implements G9BarrelScorer {

        private final ExecutionPostingCursor cursor;

        G9TermMatcher(final ExecutionTermEntry entry) {
            Objects.requireNonNull(entry, "entry");
            if (entry.termDocumentFrequency() == 0L) {
                this.cursor = null;
            } else {
                this.cursor = entry.openCursor();
            }
        }

        @Override
        public int advanceCandidate(final int target) {
            return this.cursor == null ? ExecutionPostingCursor.NO_MORE_DOCS : this.cursor.advanceTo(target);
        }

        @Override
        public boolean matches(final int localDocId) {
            return this.cursor != null && (this.cursor.localDocId() == localDocId || advanceCandidate(localDocId) == localDocId);
        }

        @Override
        public double score(final int localDocId) {
            return 0.0D;
        }
    }

    final class G9PrefixScorer implements G9BarrelScorer {

        private final PreparedPrefixScorer scorer;
        private final int barrelIndex;
        private final ExecutionPostingCursor[] cursors;
        private final BooleanDisjunction union;
        private final FieldLengthSlot fieldLengths;
        private final boolean lengthRequired;
        private int lastLocalDocId = -1;
        private double lastScore;
        private ExactBooleanExecutionStatus failureStatus = ExactBooleanExecutionStatus.SUCCESS;
        private int failureFieldId = -1;

        G9PrefixScorer(
                final TermBindingContext bindings,
                final PreparedPrefixScorer scorer,
                final int barrelIndex) {
            this.barrelIndex = barrelIndex;
            this.scorer = Objects.requireNonNull(scorer, "scorer");
            this.lengthRequired = scorer.lengthRequired();
            this.cursors = new ExecutionPostingCursor[scorer.localCount(barrelIndex)];
            this.union = BooleanDisjunction.postings(this.cursors);
            boolean populated = false;
            if (scorer.acceptedTermCount() == 0 || !scorer.barrelParticipates(barrelIndex)) {
                this.fieldLengths = null;
                return;
            }
            for (int termIndex = 0; termIndex < scorer.localCount(barrelIndex); termIndex++) {
                final ExecutionTermEntry entry = scorer.localEntry(barrelIndex, termIndex);
                if (entry.termDocumentFrequency() == 0L) {
                    continue;
                }
                final ExecutionPostingCursor cursor = entry.openCursor();
                final int localDocId = cursor.next();
                if (localDocId != ExecutionPostingCursor.NO_MORE_DOCS) {
                    this.cursors[termIndex] = cursor;
                    populated = true;
                }
            }
            if (this.lengthRequired && populated) {
                this.fieldLengths = bindings.fieldLengths(scorer.fieldId());
                if (!this.fieldLengths.available) {
                    this.failureStatus = ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
                    this.failureFieldId = scorer.fieldId();
                }
            } else {
                this.fieldLengths = null;
            }
        }

        @Override
        public int advanceCandidate(final int target) {
            return this.union.advance(target);
        }

        @Override
        public boolean matches(final int localDocId) {
            return this.failureStatus == ExactBooleanExecutionStatus.SUCCESS && advanceCandidate(localDocId) == localDocId;
        }

        @Override
        public double score(final int localDocId) {
            if (!matches(localDocId)) {
                return 0.0D;
            }
            if (this.lastLocalDocId == localDocId) {
                return this.lastScore;
            }
            this.lastLocalDocId = localDocId;
            int mergedFrequency = 0;
            if (this.scorer.scoringMode() == PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES) {
                try {
                    for (int i = 0; i < this.union.count(); i++) {
                        mergedFrequency = Math.addExact(mergedFrequency, this.cursors[this.union.contributor(i)].frequency());
                    }
                } catch (final ArithmeticException exception) {
                    this.failureStatus = ExactBooleanExecutionStatus.SCORING_STATISTICS_INVALID;
                    this.failureFieldId = this.scorer.fieldId();
                    return 0.0D;
                }
            }
            final int documentFieldLength = documentFieldLength(localDocId);
            if (this.failureStatus != ExactBooleanExecutionStatus.SUCCESS) {
                return 0.0D;
            }
            try {
                this.lastScore = this.scorer.scoringMode() == PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES
                        ? this.scorer.scoreMerged(mergedFrequency, documentFieldLength)
                        : scoreIndependent(documentFieldLength);
            } catch (final ArithmeticException exception) {
                this.failureStatus = ExactBooleanExecutionStatus.SCORING_RESULT_NON_FINITE;
                this.failureFieldId = this.scorer.fieldId();
                return 0.0D;
            } catch (final IllegalArgumentException exception) {
                this.failureStatus = ExactBooleanExecutionStatus.SCORING_STATISTICS_INVALID;
                this.failureFieldId = this.scorer.fieldId();
                return 0.0D;
            }
            return this.lastScore;
        }

        @Override
        public ExactBooleanExecutionStatus failureStatus() {
            return this.failureStatus;
        }

        @Override
        public int failureFieldId() {
            return this.failureFieldId;
        }

        private int documentFieldLength(final int localDocId) {
            if (!this.lengthRequired) {
                return 0;
            }
            if (this.fieldLengths == null || !this.fieldLengths.bound()) {
                this.failureStatus = ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
                this.failureFieldId = this.scorer.fieldId();
                return 0;
            }
            final int fieldLength = this.fieldLengths.lengthOrUnavailable(localDocId);
            if (fieldLength <= 0 || fieldLength == ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE) {
                this.failureStatus = ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
                this.failureFieldId = this.scorer.fieldId();
                return 0;
            }
            return fieldLength;
        }

        private double scoreIndependent(final int documentFieldLength) {
            double score = 0.0D;
            for (int i = 0; i < this.union.count(); i++) {
                final int slot = this.union.contributor(i);
                score += this.scorer.scoreIndependent(this.scorer.localTerm(this.barrelIndex, slot), this.cursors[slot].frequency(), documentFieldLength);
            }
            return score;
        }
    }

    private static ExecutionPostingCursor[] prefixCursors(final TermBindingContext bindings,
            final PrefixExpansionResult expansion, final int barrel) {
        final PrefixTermCoverage coverage = expansion.coverage(bindings.snapshot);
        final ExecutionPostingCursor[] cursors = new ExecutionPostingCursor[coverage == null ? expansion.acceptedTermCount() : coverage.localCount(barrel)];
        for (int slot = 0; slot < cursors.length; slot++) {
            final int term = coverage == null ? slot : coverage.localTerm(barrel, slot);
            final ExecutionTermEntry entry = bindings.bind(expansion.fieldId(), expansion.termHashHigh(term),
                    expansion.termHashLow(term));
            if (entry.termDocumentFrequency() != 0L) {
                cursors[slot] = entry.openCursor();
            }
        }
        return cursors;
    }

    final class G9PrefixMatcher implements G9BarrelScorer {

        private final BooleanDisjunction union;

        G9PrefixMatcher(
                final TermBindingContext bindings,
                final int fieldId,
                final PrefixExpansionResult expansion, final int barrel) {
            Objects.requireNonNull(bindings, "bindings");
            final PrefixExpansionResult acceptedTerms = Objects.requireNonNull(expansion, "expansion");
            if (fieldId < 0) {
                throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
            }
            if (acceptedTerms.fieldId() != fieldId) {
                throw new IllegalArgumentException("expansion field id must match fieldId.");
            }
            this.union = BooleanDisjunction.postings(prefixCursors(bindings, acceptedTerms, barrel));
        }

        @Override
        public int advanceCandidate(final int target) {
            return this.union.advance(target);
        }

        @Override
        public boolean matches(final int localDocId) {
            return this.union.advance(localDocId) == localDocId;
        }

        @Override
        public double score(final int localDocId) {
            return 0.0D;
        }
    }

    final class G9PhraseProximityScorer extends MembershipScorer {
        private int candidateDoc = -2;

        private final PreparedPhraseProximityScorer scorer;
        private final BoundPhraseProximity boundClause;
        private final ExecutionPostingCursor[] componentCursors;
        private int leadSlot;
        private final PhraseProximityExecutionContext phraseProximityContext;
        private final int barrelIndex;
        private final FieldLengthSlot fieldLengths;
        private final boolean lengthRequired;
        private PhraseProximityVerifier verifier;
        private int lastLocalDocId = -1;
        private boolean lastMatched;
        private double lastScore;
        private int scoredDoc = -1;
        private ExactBooleanExecutionStatus failureStatus = ExactBooleanExecutionStatus.SUCCESS;
        private int failureFieldId = -1;

        G9PhraseProximityScorer(
                final TermBindingContext bindings,
                final PreparedPhraseProximityScorer scorer,
                final BoundPhraseProximity boundClause,
                final PhraseProximityExecutionContext phraseProximityContext,
                final int barrelIndex) {
            this.scorer = Objects.requireNonNull(scorer, "scorer");
            this.boundClause = Objects.requireNonNull(boundClause, "boundClause");
            this.phraseProximityContext = phraseProximityContext;
            this.barrelIndex = barrelIndex;
            this.lengthRequired = scorer.lengthRequired();
            this.componentCursors = new ExecutionPostingCursor[scorer.hasScoringEvidence() ? boundClause.uniqueCount : 0];
            boolean participates = scorer.hasScoringEvidence();
            long shortest = Long.MAX_VALUE;
            for (int index = 0; index < this.componentCursors.length; index++) {
                final ExecutionTermEntry entry = scorer.termEntry(boundClause.firstOccurrence[index], barrelIndex);
                final long df = entry.termDocumentFrequency();
                if (df >= 0 && df < shortest) {
                    shortest = df;
                    this.leadSlot = index;
                }
                if (entry.termDocumentFrequency() == 0L) {
                    participates = false;
                    break;
                }
                this.componentCursors[index] = entry.openCursor();
            }
            if (this.lengthRequired && participates) {
                this.fieldLengths = bindings.fieldLengths(scorer.fieldId());
                if (!this.fieldLengths.available) {
                    this.failureStatus = ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
                    this.failureFieldId = scorer.fieldId();
                }
            } else {
                this.fieldLengths = null;
            }
        }

        @Override
        public int verificationCost(final int doc) {
            return positionalCost(this.componentCursors, doc);
        }

        @Override
        DocumentMembership computeMembership(final int doc) {
            return advanceCandidate(doc) == doc ? DocumentMembership.REQUIRES_POSITIONS : DocumentMembership.ABSENT;
        }

        @Override
        public int advanceCandidate(final int target) {
            if (this.candidateDoc != ExecutionPostingCursor.NO_MORE_DOCS && this.candidateDoc < target) {
                this.candidateDoc = alignPhrase(this.componentCursors, this.leadSlot, target);
            }
            return this.candidateDoc;
        }

        @Override
        public boolean matches(final int localDocId) {
            if (this.lastLocalDocId == localDocId) {
                return this.lastMatched;
            }
            this.lastLocalDocId = localDocId;
            this.lastMatched = false;
            this.lastScore = 0.0D;
            if (this.failureStatus != ExactBooleanExecutionStatus.SUCCESS) {
                return false;
            }
            if (advanceCandidate(localDocId) != localDocId) {
                return false;
            }
            final PhraseProximityVerifier candidateVerifier = verifier();
            if (candidateVerifier == null) {
                this.failureStatus = ExactBooleanExecutionStatus.PHRASE_PROXIMITY_VERIFICATION_FAILED;
                this.failureFieldId = this.scorer.fieldId();
                return false;
            }
            final PhraseProximityVerificationStatus status = candidateVerifier.verifyForScoring(this.boundClause.clause(), localDocId);
            if (status == PhraseProximityVerificationStatus.MATCH) {
                this.lastMatched = true;
                return true;
            }
            if (PhraseProximityVerificationClassifier.isCandidateFalse(status)) {
                return false;
            }
            this.failureStatus = PhraseProximityVerificationClassifier.toExecutionStatus(status);
            if (this.failureStatus == ExactBooleanExecutionStatus.SUCCESS) {
                this.failureStatus = ExactBooleanExecutionStatus.PHRASE_PROXIMITY_VERIFICATION_FAILED;
            }
            this.failureFieldId = this.scorer.fieldId();
            return false;
        }

        @Override
        public double score(final int localDocId) {
            if (!matches(localDocId)) {
                return 0.0D;
            }
            if (this.scoredDoc == localDocId) {
                return this.lastScore;
            }
            this.scoredDoc = localDocId;
            final PhraseProximityVerifier candidateVerifier = verifier();
            final PhraseProximityVerificationStatus status = candidateVerifier.countForScoring(this.boundClause.clause(), localDocId);
            if (status != PhraseProximityVerificationStatus.MATCH) {
                this.failureStatus = PhraseProximityVerificationClassifier.toExecutionStatus(status);
                this.failureFieldId = this.scorer.fieldId();
                return 0.0D;
            }
            final int matchCount = candidateVerifier.matchCount(this.boundClause.clause().clauseId());
            if (matchCount <= 0) {
                this.failureStatus = ExactBooleanExecutionStatus.PHRASE_PROXIMITY_VERIFICATION_FAILED;
                this.failureFieldId = this.scorer.fieldId();
                return 0.0D;
            }
            final int documentFieldLength = documentFieldLength(localDocId);
            if (this.failureStatus != ExactBooleanExecutionStatus.SUCCESS) {
                return 0.0D;
            }
            try {
                this.lastScore = this.scorer.score(matchCount, documentFieldLength);
            } catch (final ArithmeticException exception) {
                this.failureStatus = ExactBooleanExecutionStatus.SCORING_RESULT_NON_FINITE;
                this.failureFieldId = this.scorer.fieldId();
                return 0.0D;
            } catch (final IllegalArgumentException exception) {
                this.failureStatus = ExactBooleanExecutionStatus.SCORING_STATISTICS_INVALID;
                this.failureFieldId = this.scorer.fieldId();
                return 0.0D;
            }
            return this.lastScore;
        }

        @Override
        public ExactBooleanExecutionStatus failureStatus() {
            return this.failureStatus;
        }

        @Override
        public int failureFieldId() {
            if (this.failureFieldId >= 0) {
                return this.failureFieldId;
            }
            return this.scorer.fieldId();
        }

        private int documentFieldLength(final int localDocId) {
            if (!this.lengthRequired) {
                return 0;
            }
            if (this.fieldLengths == null || !this.fieldLengths.bound()) {
                this.failureStatus = ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
                this.failureFieldId = this.scorer.fieldId();
                return 0;
            }
            final int fieldLength = this.fieldLengths.lengthOrUnavailable(localDocId);
            if (fieldLength <= 0 || fieldLength == ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE) {
                this.failureStatus = ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
                this.failureFieldId = this.scorer.fieldId();
                return 0;
            }
            return fieldLength;
        }

        private PhraseProximityVerifier verifier() {
            if (this.verifier == null && this.phraseProximityContext != null) {
                this.verifier = this.phraseProximityContext.verifier(this.barrelIndex);
            }
            return this.verifier;
        }
    }

    final class G9PhraseProximityMatcher extends MembershipScorer {
        private int candidateDoc = -2;

        private final BoundPhraseProximity boundClause;
        private final ExecutionPostingCursor[] componentCursors;
        private int leadSlot;
        private final PhraseProximityExecutionContext phraseProximityContext;
        private final int barrelIndex;
        private PhraseProximityVerifier verifier;
        private int lastLocalDocId = -1;
        private boolean lastMatched;
        private int lastMatchCount;
        private ExactBooleanExecutionStatus failureStatus = ExactBooleanExecutionStatus.SUCCESS;
        private int failureFieldId = -1;

        G9PhraseProximityMatcher(
                final TermBindingContext bindings,
                final BoundPhraseProximity boundClause,
                final PhraseProximityExecutionContext phraseProximityContext,
                final int barrelIndex) {
            Objects.requireNonNull(bindings, "bindings");
            this.boundClause = Objects.requireNonNull(boundClause, "boundClause");
            this.phraseProximityContext = phraseProximityContext;
            this.barrelIndex = barrelIndex;
            this.componentCursors = new ExecutionPostingCursor[this.boundClause.uniqueCount];
            long shortest = Long.MAX_VALUE;
            for (int index = 0; index < this.componentCursors.length; index++) {
                final BoundExactTerm term = this.boundClause.componentTerm(this.boundClause.firstOccurrence[index]);
                final ExecutionTermEntry entry = bindings.bind(term);
                final long df = entry.termDocumentFrequency();
                if (df >= 0 && df < shortest) {
                    shortest = df;
                    this.leadSlot = index;
                }
                if (entry.termDocumentFrequency() != 0L) {
                    this.componentCursors[index] = entry.openCursor();
                }
            }
        }

        @Override
        public int verificationCost(final int doc) {
            return positionalCost(this.componentCursors, doc);
        }

        @Override
        DocumentMembership computeMembership(final int doc) {
            return advanceCandidate(doc) == doc ? DocumentMembership.REQUIRES_POSITIONS : DocumentMembership.ABSENT;
        }

        @Override
        public int advanceCandidate(final int target) {
            if (this.candidateDoc != ExecutionPostingCursor.NO_MORE_DOCS && this.candidateDoc < target) {
                this.candidateDoc = alignPhrase(this.componentCursors, this.leadSlot, target);
            }
            return this.candidateDoc;
        }

        @Override
        public boolean matches(final int localDocId) {
            if (this.lastLocalDocId == localDocId) {
                return this.lastMatched;
            }
            this.lastLocalDocId = localDocId;
            this.lastMatched = false;
            this.lastMatchCount = 0;
            if (this.failureStatus != ExactBooleanExecutionStatus.SUCCESS) {
                return false;
            }
            if (advanceCandidate(localDocId) != localDocId) {
                return false;
            }
            final PhraseProximityVerifier candidateVerifier = verifier();
            if (candidateVerifier == null) {
                this.failureStatus = ExactBooleanExecutionStatus.PHRASE_PROXIMITY_VERIFICATION_FAILED;
                this.failureFieldId = this.boundClause.clause().fieldId();
                return false;
            }
            final PhraseProximityVerificationStatus status = candidateVerifier.verify(
                    this.boundClause.clause(),
                    localDocId);
            if (status == PhraseProximityVerificationStatus.MATCH) {
                this.lastMatched = true;
                this.lastMatchCount = candidateVerifier.matchCount(this.boundClause.clause().clauseId());
                return true;
            }
            if (PhraseProximityVerificationClassifier.isCandidateFalse(status)) {
                return false;
            }
            this.failureStatus = PhraseProximityVerificationClassifier.toExecutionStatus(status);
            if (this.failureStatus == ExactBooleanExecutionStatus.SUCCESS) {
                this.failureStatus = ExactBooleanExecutionStatus.PHRASE_PROXIMITY_VERIFICATION_FAILED;
            }
            this.failureFieldId = this.boundClause.clause().fieldId();
            return false;
        }

        @Override
        public double score(final int localDocId) {
            return 0.0D;
        }

        @Override
        public ExactBooleanExecutionStatus failureStatus() {
            return this.failureStatus;
        }

        @Override
        public int failureFieldId() {
            if (this.failureFieldId >= 0) {
                return this.failureFieldId;
            }
            return this.boundClause.clause().fieldId();
        }

        int lastMatchCount() {
            return this.lastMatchCount;
        }

        private PhraseProximityVerifier verifier() {
            if (this.verifier == null && this.phraseProximityContext != null) {
                this.verifier = this.phraseProximityContext.verifier(this.barrelIndex);
            }
            return this.verifier;
        }
    }

    final class G9AndScorer extends MembershipScorer {

        private final G9BarrelScorer[] scorers;
        private final SiblingTermLayout repeats;
        private final boolean[] prohibited;
        private ExactBooleanExecutionStatus failureStatus = ExactBooleanExecutionStatus.SUCCESS;
        private int failureFieldId = -1;

        private final int[] positiveOrder;
        private final boolean[] positional;
        private final long[] verificationOrder;
        private final boolean hasPositions;
        private int confirmed = -1;
        private int candidateDoc = -2;
        private boolean matched;

        G9AndScorer(final G9BarrelScorer[] scorers, final boolean[] prohibited,
                final List<BoundExactBooleanQuery> operands, final ExactBooleanScoringContext context,
                final TermBindingContext bindings, final int barrel, final SiblingTermLayout repeats) {
            this.repeats = repeats;
            this.scorers = Objects.requireNonNull(scorers, "scorers");
            this.prohibited = Objects.requireNonNull(prohibited, "prohibited");
            this.positional = new boolean[scorers.length];
            int positions = 0;
            int positives = 0;
            for (int i = 0; i < operands.size(); i++) {
                this.positional[i] = operands.get(i).hasPhraseProximityClause();
                if (this.positional[i]) {
                    positions++;
                }
                if (!prohibited[i]) {
                    positives++;
                }
            }
            this.positiveOrder = new int[positives];
            final OperandPriority[] priorities = new OperandPriority[positives];
            int next = 0;
            for (int i = 0; i < operands.size(); i++) {
                if (!prohibited[i]) {
                    final BoundExactBooleanQuery operand = operands.get(i);
                    final long df = context == null ? operand.cardinality(bindings, barrel)
                            : operand.g9Cardinality(context, barrel);
                    priorities[next] = new OperandPriority(df, operand.workPerCandidate(), i);
                    next++;
                }
            }
            Arrays.sort(priorities);
            for (int i = 0; i < positives; i++) {
                this.positiveOrder[i] = priorities[i].ordinal();
            }
            this.hasPositions = positions > 0;
            this.verificationOrder = positions > 1 ? new long[positions] : null;
        }

        /** Only the primitive permutation survives barrel planning. */
        private record OperandPriority(long cardinality, long work, int ordinal) implements Comparable<OperandPriority> {
            @Override
            public int compareTo(final OperandPriority other) {
                final int byCardinality = Long.compare(this.cardinality, other.cardinality);
                if (byCardinality != 0) {
                    return byCardinality;
                }
                final int byWork = Long.compare(this.work, other.work);
                return byWork == 0 ? Integer.compare(this.ordinal, other.ordinal) : byWork;
            }
        }

        @Override
        DocumentMembership computeMembership(final int doc) {
            if (advanceCandidate(doc) != doc) {
                return DocumentMembership.ABSENT;
            }
            boolean needsPositions = false;
            for (int i = 0; i < this.scorers.length; i++) {
                final DocumentMembership membership = this.scorers[i].cheapMembership(doc);
                if (membership == DocumentMembership.REQUIRES_POSITIONS) {
                    needsPositions = true;
                } else if ((membership == DocumentMembership.PRESENT) == this.prohibited[i]) {
                    return DocumentMembership.ABSENT;
                }
            }
            return needsPositions ? DocumentMembership.REQUIRES_POSITIONS : DocumentMembership.PRESENT;
        }

        @Override
        public int advanceCandidate(final int target) {
            if (this.candidateDoc == ExecutionPostingCursor.NO_MORE_DOCS || this.candidateDoc >= target) {
                return this.candidateDoc;
            }
            this.candidateDoc = synchronize(target);
            return this.candidateDoc;
        }

        private int synchronize(final int target) {
            if (this.positiveOrder.length == 0) {
                return ExecutionPostingCursor.NO_MORE_DOCS;
            }
            final G9BarrelScorer lead = this.scorers[this.positiveOrder[0]];
            int candidate = lead.advanceCandidate(target);
            boolean aligned = false;
            while (candidate >= 0 && !aligned) {
                aligned = true;
                for (int i = 1; i < this.positiveOrder.length; i++) {
                    final int doc = this.scorers[this.positiveOrder[i]].advanceCandidate(candidate);
                    if (doc < 0) {
                        return doc;
                    }
                    if (doc > candidate) {
                        candidate = lead.advanceCandidate(doc);
                        aligned = false;
                        break;
                    }
                }
            }
            return candidate;
        }

        @Override
        public boolean matches(final int localDocId) {
            if (this.confirmed != localDocId) {
                this.confirmed = localDocId;
                this.matched = (!this.hasPositions || cheapMembership(localDocId) != DocumentMembership.ABSENT)
                        && confirm(localDocId, false) && confirm(localDocId, true);
            }
            return this.matched;
        }

        private boolean confirm(final int doc, final boolean positionalPhase) {
            if (positionalPhase && this.verificationOrder != null) {
                int count = 0;
                for (int i = 0; i < this.scorers.length; i++) {
                    if (this.positional[i]) {
                        this.verificationOrder[count] = ((long) this.scorers[i].verificationCost(doc) << 32) | i;
                        count++;
                    }
                }
                Arrays.sort(this.verificationOrder);
                for (final long key : this.verificationOrder) {
                    if (!confirmOperand((int) key, doc)) {
                        return false;
                    }
                }
            } else {
                for (int i = 0; i < this.scorers.length; i++) {
                    if (this.positional[i] == positionalPhase && !confirmOperand(i, doc)) {
                        return false;
                    }
                }
            }
            return true;
        }

        private boolean confirmOperand(final int index, final int doc) {
            final G9BarrelScorer scorer = this.scorers[index];
            final boolean present = scorer.advanceCandidate(doc) == doc && scorer.matches(doc);
            return !propagateFailure(scorer) && present != this.prohibited[index];
        }

        @Override
        public double score(final int localDocId) {
            if (!matches(localDocId)) {
                return 0.0D;
            }
            double score = 0.0D;
            if (this.repeats != null) {
                this.repeats.resetScores();
            }
            for (int index = 0; index < this.scorers.length; index++) {
                if (!this.prohibited[index]) {
                    final double contribution = this.scorers[index].score(localDocId);
                    if (this.repeats == null) {
                        score += contribution;
                    } else {
                        this.repeats.recordScore(index, contribution);
                    }
                    if (propagateFailure(this.scorers[index])) {
                        return 0.0D;
                    }
                }
            }
            return this.repeats == null ? score : this.repeats.sum();
        }

        @Override
        public ExactBooleanExecutionStatus failureStatus() {
            return this.failureStatus;
        }

        @Override
        public int failureFieldId() {
            return this.failureFieldId;
        }

        private boolean propagateFailure(final G9BarrelScorer scorer) {
            final ExactBooleanExecutionStatus status = scorer.failureStatus();
            if (status == ExactBooleanExecutionStatus.SUCCESS) {
                return false;
            }
            this.failureStatus = status;
            this.failureFieldId = scorer.failureFieldId();
            return true;
        }
    }

    final class G9OrScorer extends MembershipScorer {

        private final BooleanDisjunction union;
        private final G9BarrelScorer[] scorers;
        private final SiblingTermLayout repeats;
        private final boolean membershipOnly;
        private final int[] accepted;
        private int count;
        private int confirmed = -1;
        private ExactBooleanExecutionStatus failureStatus = ExactBooleanExecutionStatus.SUCCESS;
        private int failureFieldId = -1;

        G9OrScorer(final G9BarrelScorer[] scorers, final boolean membershipOnly, final SiblingTermLayout repeats) {
            this.repeats = repeats;
            this.scorers = Objects.requireNonNull(scorers, "scorers");
            this.union = new BooleanDisjunction(scorers.length, (slot, target) -> scorers[slot].advanceCandidate(target));
            this.membershipOnly = membershipOnly;
            this.accepted = new int[scorers.length];
        }

        @Override
        DocumentMembership computeMembership(final int doc) {
            if (advanceCandidate(doc) != doc) {
                return DocumentMembership.ABSENT;
            }
            boolean needsPositions = false;
            for (int i = 0; i < this.union.count(); i++) {
                final DocumentMembership membership = this.scorers[this.union.contributor(i)].cheapMembership(doc);
                if (membership == DocumentMembership.PRESENT) {
                    return membership;
                }
                needsPositions |= membership == DocumentMembership.REQUIRES_POSITIONS;
            }
            return needsPositions ? DocumentMembership.REQUIRES_POSITIONS : DocumentMembership.ABSENT;
        }

        @Override
        public int advanceCandidate(final int target) {
            return this.union.advance(target);
        }

        @Override
        public boolean matches(final int localDocId) {
            if (this.confirmed != localDocId) {
                this.confirmed = localDocId;
                this.count = 0;
                if (this.membershipOnly && cheapMembership(localDocId) == DocumentMembership.PRESENT) {
                    this.count = 1;
                    return true;
                }
                if (advanceCandidate(localDocId) == localDocId) {
                    for (int i = 0; i < this.union.count(); i++) {
                        final G9BarrelScorer scorer = this.scorers[this.union.contributor(i)];
                        final boolean matched = scorer.matches(localDocId);
                        if (propagateFailure(scorer)) {
                            return false;
                        }
                        if (matched) {
                            this.accepted[this.count] = i;
                            this.count++;
                            if (this.membershipOnly) {
                                break;
                            }
                        }
                    }
                }
            }
            return this.count != 0;
        }

        @Override
        public double score(final int localDocId) {
            double score = 0.0D;
            if (this.repeats != null) {
                this.repeats.resetScores();
            }
            if (matches(localDocId) && !this.membershipOnly) {
                for (int i = 0; i < this.count; i++) {
                    final G9BarrelScorer scorer = this.scorers[this.union.contributor(this.accepted[i])];
                    final double contribution = scorer.score(localDocId);
                    if (this.repeats == null) {
                        score += contribution;
                    } else {
                        this.repeats.recordScore(this.union.contributor(this.accepted[i]), contribution);
                    }
                    if (propagateFailure(scorer)) {
                        return 0.0D;
                    }
                }
            }
            return this.repeats == null ? score : this.repeats.sum();
        }

        @Override
        public ExactBooleanExecutionStatus failureStatus() {
            return this.failureStatus;
        }

        @Override
        public int failureFieldId() {
            return this.failureFieldId;
        }

        private boolean propagateFailure(final G9BarrelScorer scorer) {
            final ExactBooleanExecutionStatus status = scorer.failureStatus();
            if (status == ExactBooleanExecutionStatus.SUCCESS) {
                return false;
            }
            this.failureStatus = status;
            this.failureFieldId = scorer.failureFieldId();
            return true;
        }
    }

    final class G9NotScorer extends MembershipScorer {

        private final G9BarrelScorer operand;

        G9NotScorer(final G9BarrelScorer operand) {
            this.operand = Objects.requireNonNull(operand, "operand");
        }

        @Override
        DocumentMembership computeMembership(final int doc) {
            return this.operand.cheapMembership(doc);
        }

        @Override
        public int advanceCandidate(final int target) {
            return this.operand.advanceCandidate(target);
        }

        @Override
        public boolean matches(final int localDocId) {
            return this.operand.matches(localDocId);
        }

        @Override
        public double score(final int localDocId) {
            return 0.0D;
        }

        @Override
        public ExactBooleanExecutionStatus failureStatus() {
            return this.operand.failureStatus();
        }

        @Override
        public int failureFieldId() {
            return this.operand.failureFieldId();
        }
    }

    final class TermScorer implements BarrelScorer {

        private final int fieldId;
        private final ExecutionPostingCursor cursor;
        private final FieldLengthSlot fieldLengths;
        private boolean fieldLengthUnavailable;
        private int failureFieldId = -1;

        TermScorer(final TermBindingContext bindings, final BoundExactTerm term) {
            this.fieldId = term.fieldId();
            final ExecutionTermEntry entry = bindings.bind(term);
            if (entry.termDocumentFrequency() == 0L) {
                this.cursor = null;
                this.fieldLengths = null;
            } else {
                this.cursor = entry.openCursor();
                this.fieldLengths = bindings.fieldLengths(this.fieldId);
            }
        }

        @Override
        public boolean matches(final int localDocId) {
            if (this.cursor == null) {
                return false;
            }
            return this.cursor.advanceTo(localDocId) == localDocId;
        }

        @Override
        public double score(final int localDocId) {
            if (!matches(localDocId)) {
                return 0.0D;
            }
            if (this.fieldLengths == null || !this.fieldLengths.bound()) {
                this.fieldLengthUnavailable = true;
                this.failureFieldId = this.fieldId;
                return 0.0D;
            }
            final int fieldLength = this.fieldLengths.lengthOrUnavailable(localDocId);
            if (fieldLength == ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE) {
                this.fieldLengthUnavailable = true;
                this.failureFieldId = this.fieldId;
                return 0.0D;
            }
            return ExactTermExecutor.baselineScore(this.cursor.frequency(), fieldLength);
        }

        @Override
        public boolean fieldLengthUnavailable() {
            return this.fieldLengthUnavailable;
        }

        @Override
        public int failureFieldId() {
            return this.failureFieldId;
        }
    }

    final class AndScorer implements BarrelScorer {

        private final BarrelScorer[] scorers;
        private final boolean[] prohibited;
        private ExactBooleanExecutionStatus failureStatus = ExactBooleanExecutionStatus.SUCCESS;
        private int failureFieldId = -1;

        AndScorer(final BarrelScorer[] scorers, final boolean[] prohibited) {
            this.scorers = Objects.requireNonNull(scorers, "scorers");
            this.prohibited = Objects.requireNonNull(prohibited, "prohibited");
        }

        @Override
        public boolean matches(final int localDocId) {
            for (int index = 0; index < this.scorers.length; index++) {
                if (!this.prohibited[index] && !this.scorers[index].matches(localDocId)) {
                    propagateFailure(this.scorers[index]);
                    return false;
                }
                if (propagateFailure(this.scorers[index])) {
                    return false;
                }
            }
            for (int index = 0; index < this.scorers.length; index++) {
                if (this.prohibited[index] && this.scorers[index].matches(localDocId)) {
                    return false;
                }
                if (propagateFailure(this.scorers[index])) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public double score(final int localDocId) {
            if (!matches(localDocId)) {
                return 0.0D;
            }
            if (this.failureStatus != ExactBooleanExecutionStatus.SUCCESS) {
                return 0.0D;
            }
            double score = 0.0D;
            for (int index = 0; index < this.scorers.length; index++) {
                if (!this.prohibited[index]) {
                    final double contribution = this.scorers[index].score(localDocId);
                    if (propagateFailure(this.scorers[index])) {
                        return 0.0D;
                    }
                    score += contribution;
                }
            }
            return score;
        }

        @Override
        public boolean fieldLengthUnavailable() {
            return this.failureStatus == ExactBooleanExecutionStatus.FIELD_LENGTH_UNAVAILABLE;
        }

        @Override
        public ExactBooleanExecutionStatus failureStatus() {
            return this.failureStatus;
        }

        @Override
        public int failureFieldId() {
            return this.failureFieldId;
        }

        private boolean propagateFailure(final BarrelScorer scorer) {
            final ExactBooleanExecutionStatus status = scorer.failureStatus();
            if (status == ExactBooleanExecutionStatus.SUCCESS) {
                return false;
            }
            this.failureStatus = status;
            this.failureFieldId = scorer.failureFieldId();
            return true;
        }
    }

    final class PrefixScorer implements BarrelScorer {

        private final int fieldId;
        private final PrefixScoringMode scoringMode;
        private final ExecutionPostingCursor[] cursors;
        private final BooleanDisjunction union;
        private final FieldLengthSlot fieldLengths;
        private boolean fieldLengthUnavailable;
        private int failureFieldId = -1;
        private int lastLocalDocId = -1;
        private int lastFrequency;
        private boolean lastMatched;

        PrefixScorer(
                final TermBindingContext bindings,
                final int fieldId,
                final PrefixExpansionResult expansion, final int barrel) {
            this.fieldId = fieldId;
            final PrefixExpansionResult acceptedTerms = Objects.requireNonNull(expansion, "expansion");
            if (acceptedTerms.fieldId() != fieldId) {
                throw new IllegalArgumentException("expansion field id must match fieldId.");
            }
            this.scoringMode = acceptedTerms.scoringMode();
            this.cursors = prefixCursors(bindings, acceptedTerms, barrel);
            this.union = BooleanDisjunction.postings(this.cursors);
            if (this.union.advance(0) == ExecutionPostingCursor.NO_MORE_DOCS) {
                this.fieldLengths = null;
            } else {
                this.fieldLengths = bindings.fieldLengths(fieldId);
            }
        }

        @Override
        public boolean matches(final int localDocId) {
            if (this.lastLocalDocId == localDocId) {
                return this.lastMatched;
            }
            this.lastLocalDocId = localDocId;
            this.lastFrequency = 0;
            if (this.union.advance(localDocId) == localDocId) {
                for (int i = 0; i < this.union.count(); i++) {
                    this.lastFrequency += this.cursors[this.union.contributor(i)].frequency();
                }
            }
            this.lastMatched = this.lastFrequency > 0;
            return this.lastMatched;
        }

        @Override
        public double score(final int localDocId) {
            if (!matches(localDocId)) {
                return 0.0D;
            }
            if (this.fieldLengths == null || !this.fieldLengths.bound()) {
                this.fieldLengthUnavailable = true;
                this.failureFieldId = this.fieldId;
                return 0.0D;
            }
            final int fieldLength = this.fieldLengths.lengthOrUnavailable(localDocId);
            if (fieldLength == ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE) {
                this.fieldLengthUnavailable = true;
                this.failureFieldId = this.fieldId;
                return 0.0D;
            }
            return switch (this.scoringMode) {
                case EXPANDED_TERMS_SCORE_INDEPENDENTLY, MERGE_EXPANDED_TERM_FREQUENCIES ->
                        ExactTermExecutor.baselineScore(this.lastFrequency, fieldLength);
            };
        }

        @Override
        public boolean fieldLengthUnavailable() {
            return this.fieldLengthUnavailable;
        }

        @Override
        public int failureFieldId() {
            return this.failureFieldId;
        }
    }

    final class OrScorer implements BarrelScorer {

        private final BarrelScorer[] scorers;
        private ExactBooleanExecutionStatus failureStatus = ExactBooleanExecutionStatus.SUCCESS;
        private int failureFieldId = -1;

        OrScorer(final BarrelScorer[] scorers) {
            this.scorers = Objects.requireNonNull(scorers, "scorers");
        }

        @Override
        public boolean matches(final int localDocId) {
            for (final BarrelScorer scorer : this.scorers) {
                if (scorer.matches(localDocId)) {
                    return true;
                }
                if (propagateFailure(scorer)) {
                    return false;
                }
            }
            return false;
        }

        @Override
        public double score(final int localDocId) {
            double score = 0.0D;
            boolean matched = false;
            for (final BarrelScorer scorer : this.scorers) {
                if (scorer.matches(localDocId)) {
                    final double contribution = scorer.score(localDocId);
                    if (propagateFailure(scorer)) {
                        return 0.0D;
                    }
                    score += contribution;
                    matched = true;
                } else if (propagateFailure(scorer)) {
                    return 0.0D;
                }
            }
            return matched ? score : 0.0D;
        }

        @Override
        public boolean fieldLengthUnavailable() {
            return this.failureStatus == ExactBooleanExecutionStatus.FIELD_LENGTH_UNAVAILABLE;
        }

        @Override
        public ExactBooleanExecutionStatus failureStatus() {
            return this.failureStatus;
        }

        @Override
        public int failureFieldId() {
            return this.failureFieldId;
        }

        private boolean propagateFailure(final BarrelScorer scorer) {
            final ExactBooleanExecutionStatus status = scorer.failureStatus();
            if (status == ExactBooleanExecutionStatus.SUCCESS) {
                return false;
            }
            this.failureStatus = status;
            this.failureFieldId = scorer.failureFieldId();
            return true;
        }
    }

    final class PhraseProximityScorer implements BarrelScorer {

        private final BoundPhraseProximity boundClause;
        private final ExecutionPostingCursor[] componentCursors;
        private final PhraseProximityExecutionContext phraseProximityContext;
        private final FieldLengthSlot fieldLengths;
        private PhraseProximityVerifier verifier;
        private final int barrelIndex;
        private int lastLocalDocId = -1;
        private boolean lastMatched;
        private ExactBooleanExecutionStatus failureStatus = ExactBooleanExecutionStatus.SUCCESS;
        private int failureFieldId = -1;

        PhraseProximityScorer(
                final TermBindingContext bindings,
                final BoundPhraseProximity boundClause,
                final PhraseProximityExecutionContext phraseProximityContext,
                final int barrelIndex) {
            this.boundClause = Objects.requireNonNull(boundClause, "boundClause");
            this.phraseProximityContext = phraseProximityContext;
            this.barrelIndex = barrelIndex;
            this.componentCursors = new ExecutionPostingCursor[this.boundClause.uniqueCount];
            this.fieldLengths = bindings.fieldLengths(this.boundClause.clause().fieldId());
            for (int index = 0; index < this.componentCursors.length; index++) {
                final BoundExactTerm term = this.boundClause.componentTerm(this.boundClause.firstOccurrence[index]);
                final ExecutionTermEntry entry = bindings.bind(term);
                if (entry.termDocumentFrequency() != 0L) {
                    this.componentCursors[index] = entry.openCursor();
                }
            }
        }

        @Override
        public boolean matches(final int localDocId) {
            if (this.lastLocalDocId == localDocId) {
                return this.lastMatched;
            }
            this.lastLocalDocId = localDocId;
            this.lastMatched = false;
            if (this.failureStatus != ExactBooleanExecutionStatus.SUCCESS) {
                return false;
            }
            if (!allComponentsMatch(localDocId)) {
                return false;
            }
            final PhraseProximityVerifier candidateVerifier = verifier();
            if (candidateVerifier == null) {
                this.failureStatus = ExactBooleanExecutionStatus.PHRASE_PROXIMITY_VERIFICATION_FAILED;
                return false;
            }
            final PhraseProximityVerificationStatus status = candidateVerifier.verify(
                    this.boundClause.clause(),
                    localDocId);
            if (status == PhraseProximityVerificationStatus.MATCH) {
                this.lastMatched = true;
                return true;
            }
            if (PhraseProximityVerificationClassifier.isCandidateFalse(status)) {
                return false;
            }
            this.failureStatus = PhraseProximityVerificationClassifier.toExecutionStatus(status);
            if (this.failureStatus == ExactBooleanExecutionStatus.SUCCESS) {
                this.failureStatus = ExactBooleanExecutionStatus.PHRASE_PROXIMITY_VERIFICATION_FAILED;
            }
            return false;
        }

        @Override
        public double score(final int localDocId) {
            if (!matches(localDocId)) {
                return 0.0D;
            }
            if (!this.fieldLengths.bound()) {
                this.failureStatus = ExactBooleanExecutionStatus.FIELD_LENGTH_UNAVAILABLE;
                this.failureFieldId = this.boundClause.clause().fieldId();
                return 0.0D;
            }
            final int fieldLength = this.fieldLengths.lengthOrUnavailable(localDocId);
            if (fieldLength == ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE) {
                this.failureStatus = ExactBooleanExecutionStatus.FIELD_LENGTH_UNAVAILABLE;
                this.failureFieldId = this.boundClause.clause().fieldId();
                return 0.0D;
            }
            double score = 0.0D;
            for (final int slot : this.boundClause.documentSlots) {
                score += ExactTermExecutor.baselineScore(this.componentCursors[slot].frequency(), fieldLength);
            }
            return score;
        }

        @Override
        public boolean fieldLengthUnavailable() {
            return false;
        }

        @Override
        public ExactBooleanExecutionStatus failureStatus() {
            return this.failureStatus;
        }

        @Override
        public int failureFieldId() {
            if (this.failureFieldId >= 0) {
                return this.failureFieldId;
            }
            return this.boundClause.clause().fieldId();
        }

        private boolean allComponentsMatch(final int localDocId) {
            for (final ExecutionPostingCursor cursor : this.componentCursors) {
                if (cursor == null || cursor.advanceTo(localDocId) != localDocId) {
                    return false;
                }
            }
            return true;
        }

        private PhraseProximityVerifier verifier() {
            if (this.verifier == null && this.phraseProximityContext != null) {
                this.verifier = this.phraseProximityContext.verifier(this.barrelIndex);
            }
            return this.verifier;
        }
    }

    final class NotScorer implements BarrelScorer {

        private final BarrelScorer operand;

        NotScorer(final BarrelScorer operand) {
            this.operand = Objects.requireNonNull(operand, "operand");
        }

        @Override
        public boolean matches(final int localDocId) {
            return this.operand.matches(localDocId);
        }

        @Override
        public double score(final int localDocId) {
            return 0.0D;
        }

        @Override
        public boolean fieldLengthUnavailable() {
            return false;
        }

        @Override
        public ExactBooleanExecutionStatus failureStatus() {
            return this.operand.failureStatus();
        }

        @Override
        public int failureFieldId() {
            return this.operand.failureFieldId();
        }
    }
}
