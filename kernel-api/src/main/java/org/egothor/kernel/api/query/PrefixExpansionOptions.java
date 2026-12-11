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

package org.egothor.kernel.api.query;

import java.util.Objects;

/**
 * Immutable prefix expansion policy attached to a {@link SearchRequest}.
 *
 * <p>The default policy requests complete expansion, fail-closed execution, public aggregate
 * diagnostics, and no accepted-term disclosure. The policy is evaluated only by query shapes that
 * require local term enumeration, namely direct {@link PrefixQuery} instances, supported
 * trailing-prefix {@link WildcardQuery} shapes, and query-string prefix atoms. Exact queries remain
 * numeric dictionary lookups and do not consult local lexicons.</p>
 *
 * <p>Fail-closed execution is the default safety contract. Missing prefix capability, required
 * local lexicon absence, required lexicon corruption, hard-limit overflow, unsupported wildcard
 * syntax, and strict collision ambiguity are reported as controlled failures rather than silently
 * producing partial results. Incomplete recall is permitted only when
 * {@link PrefixExpansionDegradedExecutionPolicy#ALLOW_OMIT_UNAVAILABLE_BARRELS} is selected
 * explicitly, and such results must be marked in safe public diagnostics even when ordinary
 * successful-query diagnostics are disabled.</p>
 *
 * <p>Accepted expanded terms are vocabulary evidence. Exposing normalized term bytes may disclose
 * indexed terms even though the bytes are not raw stored fields. The default disclosure policy
 * hides them; {@link PrefixAcceptedTermDisclosurePolicy#HASH_ONLY} requests aggregate diagnostics
 * without normalized term bytes unless a future API explicitly adds per-term hash disclosure.</p>
 *
 * <p>The scoring mode controls how accepted expanded terms contribute to a document score after
 * expansion. Gamma G9 prefix scoring preserves the distinction between
 * {@link PrefixScoringMode#EXPANDED_TERMS_SCORE_INDEPENDENTLY} and
 * {@link PrefixScoringMode#MERGE_EXPANDED_TERM_FREQUENCIES}; the modes are not generally
 * equivalent under BM25 or TF-IDF because those scorers use document-frequency inputs and, for
 * BM25, non-linear term-frequency normalization.</p>
 *
 * <p>G9 phrase/proximity scoring integration supports selected mixed exact, prefix, phrase, and
 * proximity query-string plans, so such plans do not fail closed merely because a phrase/proximity
 * context is present. Unsupported future syntax, including prefix or wildcard expressions inside a
 * phrase or proximity clause, remains outside this prefix expansion contract and must fail
 * closed.</p>
 *
 * <p>Instances are immutable, thread-safe, and resource-free. They hold only policy values, allocate
 * no execution workspaces, open no local lexicons, and perform no I/O.</p>
 *
 * @param strategy expansion strategy used for prefix-capable query clauses; must not be
 *        {@code null}
 * @param requestedExpansionLimit requested globally unique accepted-term limit, or {@code 0} when
 *        no caller limit applies
 * @param diagnosticsEnabled whether prefix expansion diagnostics should be returned in
 *        {@link SearchResult}
 * @param acceptedTermDisclosurePolicy accepted-term disclosure policy; must not be {@code null}
 * @param degradedExecutionPolicy degraded execution policy; must not be {@code null}
 * @param scoringMode scoring mode for accepted expanded terms; must not be {@code null}
 */
public record PrefixExpansionOptions(
        PrefixExpansionStrategy strategy,
        int requestedExpansionLimit,
        boolean diagnosticsEnabled,
        PrefixAcceptedTermDisclosurePolicy acceptedTermDisclosurePolicy,
        PrefixExpansionDegradedExecutionPolicy degradedExecutionPolicy,
        PrefixScoringMode scoringMode) {

    /**
     * Creates validated immutable prefix expansion options with the default prefix scoring mode.
     *
     * <p>This constructor is retained for source compatibility with callers that configured B8d
     * expansion, diagnostics, disclosure, and degraded execution before B8e made scoring mode an
     * explicit public contract. It delegates to the canonical constructor with
     * {@link PrefixScoringMode#MERGE_EXPANDED_TERM_FREQUENCIES}, which models the prefix clause as
     * one logical scoring token.</p>
     *
     * @param strategy expansion strategy used for prefix-capable query clauses; must not be
     *        {@code null}
     * @param requestedExpansionLimit requested globally unique accepted-term limit, or {@code 0}
     *        for {@link PrefixExpansionStrategy#COMPLETE}
     * @param diagnosticsEnabled whether prefix expansion diagnostics should be returned
     * @param acceptedTermDisclosurePolicy accepted-term disclosure policy; must not be {@code null}
     * @param degradedExecutionPolicy degraded execution policy; must not be {@code null}
     * @throws NullPointerException if an enum component is {@code null}
     * @throws IllegalArgumentException if {@code requestedExpansionLimit} is inconsistent with
     *         {@code strategy}
     */
    public PrefixExpansionOptions(
            final PrefixExpansionStrategy strategy,
            final int requestedExpansionLimit,
            final boolean diagnosticsEnabled,
            final PrefixAcceptedTermDisclosurePolicy acceptedTermDisclosurePolicy,
            final PrefixExpansionDegradedExecutionPolicy degradedExecutionPolicy) {
        this(
                strategy,
                requestedExpansionLimit,
                diagnosticsEnabled,
                acceptedTermDisclosurePolicy,
                degradedExecutionPolicy,
                PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES);
    }

    /**
     * Creates validated immutable prefix expansion options.
     *
     * <p>{@link PrefixExpansionStrategy#COMPLETE} uses {@code 0} to mean that no caller-supplied
     * accepted-term limit applies. Bounded strategies require a positive limit. The limit is counted
     * over globally unique accepted expanded terms, not over per-barrel term occurrences or posting
     * hits.</p>
     *
     * @param strategy expansion strategy used for prefix-capable query clauses; must not be
     *        {@code null}
     * @param requestedExpansionLimit requested globally unique accepted-term limit, or {@code 0}
     *        for {@link PrefixExpansionStrategy#COMPLETE}
     * @param diagnosticsEnabled whether prefix expansion diagnostics should be returned
     * @param acceptedTermDisclosurePolicy accepted-term disclosure policy; must not be {@code null}
     * @param degradedExecutionPolicy degraded execution policy; must not be {@code null}
     * @param scoringMode scoring mode for accepted expanded terms; must not be {@code null}
     * @throws NullPointerException if an enum component is {@code null}
     * @throws IllegalArgumentException if {@code requestedExpansionLimit} is negative, if
     *         {@link PrefixExpansionStrategy#COMPLETE} is used with a non-zero limit, or if a
     *         bounded strategy is used without a positive limit
     */
    public PrefixExpansionOptions {
        strategy = Objects.requireNonNull(strategy, "strategy");
        acceptedTermDisclosurePolicy = Objects.requireNonNull(
                acceptedTermDisclosurePolicy,
                "acceptedTermDisclosurePolicy");
        degradedExecutionPolicy = Objects.requireNonNull(degradedExecutionPolicy, "degradedExecutionPolicy");
        scoringMode = Objects.requireNonNull(scoringMode, "scoringMode");
        if (requestedExpansionLimit < 0) {
            throw new IllegalArgumentException(
                    "requestedExpansionLimit must be zero or positive: " + requestedExpansionLimit);
        }
        if (strategy == PrefixExpansionStrategy.COMPLETE && requestedExpansionLimit != 0) {
            throw new IllegalArgumentException("COMPLETE prefix expansion does not accept a requested limit.");
        }
        if (strategy != PrefixExpansionStrategy.COMPLETE && requestedExpansionLimit <= 0) {
            throw new IllegalArgumentException("Bounded prefix expansion requires a positive requested limit.");
        }
    }

    /**
     * Returns the default fail-closed prefix expansion policy.
     *
     * <p>The default requests complete expansion subject to the implementation hard maximum,
     * enables diagnostics, hides accepted terms, and fails closed on unavailable required
     * capability or lexicon evidence.</p>
     *
     * @return default immutable prefix expansion options
     */
    public static PrefixExpansionOptions defaults() {
        return new PrefixExpansionOptions(
                PrefixExpansionStrategy.COMPLETE,
                0,
                true,
                PrefixAcceptedTermDisclosurePolicy.HIDE_ACCEPTED_TERMS,
                PrefixExpansionDegradedExecutionPolicy.FAIL_CLOSED,
                PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES);
    }

    /**
     * Returns options for deterministic first-N prefix expansion.
     *
     * <p>The returned policy keeps at most {@code requestedExpansionLimit} globally unique accepted
     * terms in deterministic lexicographic order. Terms beyond the limit are intentionally pruned;
     * therefore recall can be lower than complete expansion even when every barrel is available.
     * Execution still remains fail-closed for unavailable required lexicons unless the caller later
     * changes the degraded execution policy. Implementations may continue scanning matching lexicon
     * terms after the accepted-term limit to validate that pruned same-hash terms cannot be pulled in
     * by exact posting lookup.</p>
     *
     * @param requestedExpansionLimit positive globally unique accepted-term limit
     * @return immutable first-N options
     * @throws IllegalArgumentException if {@code requestedExpansionLimit} is zero or negative
     */
    public static PrefixExpansionOptions firstN(final int requestedExpansionLimit) {
        return new PrefixExpansionOptions(
                PrefixExpansionStrategy.FIRST_N,
                requestedExpansionLimit,
                true,
                PrefixAcceptedTermDisclosurePolicy.HIDE_ACCEPTED_TERMS,
                PrefixExpansionDegradedExecutionPolicy.FAIL_CLOSED,
                PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES);
    }

    /**
     * Returns options for global IDF-like top-N prefix expansion.
     *
     * <p>The returned policy keeps at most {@code requestedExpansionLimit} globally unique accepted
     * terms according to the implementation's documented snapshot statistic. This is a bounded
     * expansion mode: candidates outside the retained top-N set are pruned before posting
     * execution, so recall can be lower than complete expansion. Accepted terms must still execute
     * through exact numeric posting lookup with mandatory {@code liveDocs} filtering. Implementations
     * may rescan matching lexicon terms after selection to validate that pruned same-hash terms
     * cannot be pulled in by exact posting lookup.</p>
     *
     * @param requestedExpansionLimit positive globally unique accepted-term limit
     * @return immutable global IDF-like top-N options
     * @throws IllegalArgumentException if {@code requestedExpansionLimit} is zero or negative
     */
    public static PrefixExpansionOptions globalIdfTopN(final int requestedExpansionLimit) {
        return new PrefixExpansionOptions(
                PrefixExpansionStrategy.GLOBAL_IDF_TOP_N,
                requestedExpansionLimit,
                true,
                PrefixAcceptedTermDisclosurePolicy.HIDE_ACCEPTED_TERMS,
                PrefixExpansionDegradedExecutionPolicy.FAIL_CLOSED,
                PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES);
    }

    /**
     * Returns a copy with the supplied diagnostics setting.
     *
     * <p>Disabling diagnostics suppresses public prefix expansion diagnostics in successful
     * complete-recall results. It does not weaken fail-closed execution, does not authorize
     * accepted-term disclosure, and does not suppress the safe aggregate diagnostic that reports
     * incomplete recall when explicit degraded execution omits unavailable barrels.</p>
     *
     * @param enabled {@code true} to return prefix expansion diagnostics
     * @return immutable options with the requested diagnostics setting
     */
    public PrefixExpansionOptions withDiagnosticsEnabled(final boolean enabled) {
        return new PrefixExpansionOptions(
                this.strategy,
                this.requestedExpansionLimit,
                enabled,
                this.acceptedTermDisclosurePolicy,
                this.degradedExecutionPolicy,
                this.scoringMode);
    }

    /**
     * Returns a copy with the supplied accepted-term disclosure policy.
     *
     * <p>The receiver is not modified. Requesting disclosure does not guarantee exposure: an
     * implementation may return a hidden or unavailable disclosure status when canonical term bytes
     * are absent, when hash-only execution is active, or when exposure would be unsafe.</p>
     *
     * @param policy disclosure policy; must not be {@code null}
     * @return immutable options with the requested disclosure policy
     * @throws NullPointerException if {@code policy} is {@code null}
     */
    public PrefixExpansionOptions withAcceptedTermDisclosurePolicy(
            final PrefixAcceptedTermDisclosurePolicy policy) {
        return new PrefixExpansionOptions(
                this.strategy,
                this.requestedExpansionLimit,
                this.diagnosticsEnabled,
                policy,
                this.degradedExecutionPolicy,
                this.scoringMode);
    }

    /**
     * Returns a copy with the supplied degraded execution policy.
     *
     * <p>The receiver is not modified. Selecting degraded execution may allow incomplete recall
     * only for query-time unavailable local lexicon barrels as defined by the selected policy; it
     * does not permit manifest validation failures to be ignored.</p>
     *
     * @param policy degraded execution policy; must not be {@code null}
     * @return immutable options with the requested degraded execution policy
     * @throws NullPointerException if {@code policy} is {@code null}
     */
    public PrefixExpansionOptions withDegradedExecutionPolicy(
            final PrefixExpansionDegradedExecutionPolicy policy) {
        return new PrefixExpansionOptions(
                this.strategy,
                this.requestedExpansionLimit,
                this.diagnosticsEnabled,
                this.acceptedTermDisclosurePolicy,
                policy,
                this.scoringMode);
    }

    /**
     * Returns a copy with the supplied prefix scoring mode.
     *
     * <p>The receiver is not modified. Changing the scoring mode must not change the set of
     * expanded terms, accepted-term diagnostics, degraded execution behavior, or {@code liveDocs}
     * enforcement. Under G9 BM25 and TF-IDF scoring, the two modes may produce different scores and
     * result ordering.</p>
     *
     * @param mode scoring mode for accepted expanded terms; must not be {@code null}
     * @return immutable options with the requested scoring mode
     * @throws NullPointerException if {@code mode} is {@code null}
     */
    public PrefixExpansionOptions withScoringMode(final PrefixScoringMode mode) {
        return new PrefixExpansionOptions(
                this.strategy,
                this.requestedExpansionLimit,
                this.diagnosticsEnabled,
                this.acceptedTermDisclosurePolicy,
                this.degradedExecutionPolicy,
                mode);
    }
}
