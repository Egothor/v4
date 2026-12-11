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

package org.egothor.kernel.api.identity;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable configuration profile for document-key mutation resolution.
 *
 * <p>The profile describes strategy selection, fallback behavior, identity policy, collision
 * verification, duplicate handling, and bounded candidate materialization. It does not create a
 * resolver, open persistent files, or publish document mutations. Unknown strategy values are not
 * representable because strategies are declared by {@link DocumentMutationResolverStrategy}; invalid
 * combinations fail during construction.</p>
 *
 * <p>Candidate-filter settings configure only optional derived per-barrel accelerators. Filters
 * can reduce work before barrel-local document-key lookup, but they are never authoritative and
 * never replace validation against barrel-owned identity metadata. A trusted filter may produce a
 * {@code definitely absent} decision for its owning barrel. It may also produce false positives,
 * which continue to local lookup. False negatives are not accepted for a filter that is used to
 * skip a barrel. Missing, corrupt, unsupported, stale, or untrusted filters must degrade to the
 * local lookup path or to an explicitly configured fallback, according to the selected strategy
 * chain.</p>
 *
 * <p>B1 intentionally does not make exact-keyword fallback the beta default. Callers that want the
 * compatibility fallback must configure it explicitly with
 * {@link #exactKeyword(DocumentIdentityPolicy, DocumentMutationExactKeywordFallback, int)} or a
 * strategy chain that names {@link DocumentMutationResolverStrategy#EXACT_KEYWORD_QUERY}.</p>
 *
 * <p>The candidate bound is part of the public performance contract. It limits how many
 * snapshot-bound physical locations a resolver may materialize for one key, including duplicate
 * and diagnostic candidates. Higher bounds can increase heap allocation, exact-keyword fan-out
 * work, and publication-time validation cost. A resolver that would exceed the bound should report
 * {@link DocumentMutationResolutionStatus#TOO_MANY_CANDIDATES} rather than returning an
 * unbounded list.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe. The strategy chain is
 * defensively copied, returned as an immutable list, and safe to share between resolver
 * components. The profile owns no I/O resources and does not retain caller-owned mutable
 * collections.</p>
 */
public final class DocumentMutationResolverProfile {

    /**
     * Minimum positive candidate bound.
     */
    public static final int MIN_MAX_CANDIDATE_COUNT = 1;

    /**
     * Conservative default candidate bound for explicit compatibility profiles.
     */
    public static final int DEFAULT_MAX_CANDIDATE_COUNT = 1024;

    private final DocumentIdentityPolicy identityPolicy;
    private final List<DocumentMutationResolverStrategy> strategyChain;
    private final DocumentMutationResolverStrategy fallbackStrategy;
    private final boolean fallbackAllowed;
    private final DocumentMutationExactKeywordFallback exactKeywordFallback;
    private final int maxCandidateCount;
    private final DocumentKeyCandidateFilterType candidateFilterType;
    private final DocumentKeyCandidateFilterPolicy candidateFilterPolicy;

    /**
     * Creates a validated resolver profile.
     *
     * <p>The strategy chain is defensively copied and must not contain
     * {@link DocumentMutationResolverStrategy#NONE}. The constructor validates that exact-keyword
     * fallback is configured only when the exact-keyword strategy is present and that strict
     * collision checking is not paired with hash-only exact fallback.</p>
     *
     * <p>This constructor configures candidate filtering as
     * {@link DocumentKeyCandidateFilterPolicy#STATIC_NONE} and
     * {@link DocumentKeyCandidateFilterType#NONE}. Use the overload with explicit filter
     * arguments when configuring {@link DocumentMutationResolverStrategy#BARREL_KEY_FILTERED_LOOKUP}.
     * The constructor performs no I/O and allocates only the immutable copied strategy chain.</p>
     *
     * @param identityPolicy document identity policy used for collision and uniqueness decisions
     * @param strategyChain ordered resolver strategy chain; must not contain
     *        {@link DocumentMutationResolverStrategy#NONE}
     * @param fallbackStrategy fallback strategy, or {@link DocumentMutationResolverStrategy#NONE}
     * @param fallbackAllowed whether fallback from a preferred strategy is allowed
     * @param exactKeywordFallback exact-keyword fallback settings, or {@code null} when the exact
     *        fallback strategy is not configured
     * @param maxCandidateCount positive bound on materialized candidates
     * @throws NullPointerException if a required component is {@code null}
     * @throws IllegalArgumentException if a strategy combination is invalid
     */
    public DocumentMutationResolverProfile(
            final DocumentIdentityPolicy identityPolicy,
            final List<DocumentMutationResolverStrategy> strategyChain,
            final DocumentMutationResolverStrategy fallbackStrategy,
            final boolean fallbackAllowed,
            final DocumentMutationExactKeywordFallback exactKeywordFallback,
            final int maxCandidateCount) {
        this(
                identityPolicy,
                strategyChain,
                fallbackStrategy,
                fallbackAllowed,
                exactKeywordFallback,
                maxCandidateCount,
                DocumentKeyCandidateFilterType.NONE,
                DocumentKeyCandidateFilterPolicy.STATIC_NONE);
    }

    /**
     * Creates a validated resolver profile with explicit candidate-filter configuration.
     *
     * <p>Candidate filters are performance accelerators only. They may skip a barrel only after
     * validation proves that the filter has no false negatives for the owning barrel identity
     * metadata. A hard-off {@link DocumentKeyCandidateFilterPolicy#STATIC_NONE} policy means no
     * filter may be built or used, even when the strategy chain contains
     * {@link DocumentMutationResolverStrategy#BARREL_KEY_FILTERED_LOOKUP}. An adaptive effective
     * {@link DocumentKeyCandidateFilterDecision#NONE} decision is different: it is a runtime
     * performance decision that may change after bounded local statistics justify building a
     * filter.</p>
     *
     * <p>Candidate-filter configuration is valid only when the strategy chain or fallback contains
     * {@link DocumentMutationResolverStrategy#BARREL_KEY_FILTERED_LOOKUP}. A concrete filter policy
     * requires a concrete filter type. {@link DocumentKeyCandidateFilterPolicy#STATIC_NONE} with
     * {@link DocumentKeyCandidateFilterType#NONE} is the hard-off configuration. An adaptive
     * runtime {@link DocumentKeyCandidateFilterDecision#NONE} is different: it means the profile
     * still permits filtering, but the resolver did not build or select a filter for that
     * operation.</p>
     *
     * <p>The constructor does not load, build, or validate any actual filter. Those lifecycle and
     * resource decisions belong to the resolver implementation. Implementations must treat
     * missing, corrupt, unsupported, stale, or untrusted filter state as accelerator unavailability,
     * not as evidence that a key is absent.</p>
     *
     * @param identityPolicy document identity policy used for collision and uniqueness decisions
     * @param strategyChain ordered resolver strategy chain; must not contain
     *        {@link DocumentMutationResolverStrategy#NONE}
     * @param fallbackStrategy fallback strategy, or {@link DocumentMutationResolverStrategy#NONE}
     * @param fallbackAllowed whether fallback from a preferred strategy is allowed
     * @param exactKeywordFallback exact-keyword fallback settings, or {@code null} when the exact
     *        fallback strategy is not configured
     * @param maxCandidateCount positive bound on materialized candidates
     * @param candidateFilterType candidate filter type; {@link DocumentKeyCandidateFilterType#NONE}
     *        is allowed only with {@link DocumentKeyCandidateFilterPolicy#STATIC_NONE}
     * @param candidateFilterPolicy candidate filter build/use policy
     * @throws NullPointerException if a required component is {@code null}
     * @throws IllegalArgumentException if a strategy or filter combination is invalid
     */
    public DocumentMutationResolverProfile(
            final DocumentIdentityPolicy identityPolicy,
            final List<DocumentMutationResolverStrategy> strategyChain,
            final DocumentMutationResolverStrategy fallbackStrategy,
            final boolean fallbackAllowed,
            final DocumentMutationExactKeywordFallback exactKeywordFallback,
            final int maxCandidateCount,
            final DocumentKeyCandidateFilterType candidateFilterType,
            final DocumentKeyCandidateFilterPolicy candidateFilterPolicy) {
        this.identityPolicy = Objects.requireNonNull(identityPolicy, "identityPolicy");
        this.strategyChain = copyStrategyChain(strategyChain);
        this.fallbackStrategy = Objects.requireNonNull(fallbackStrategy, "fallbackStrategy");
        this.fallbackAllowed = fallbackAllowed;
        this.exactKeywordFallback = exactKeywordFallback;
        if (maxCandidateCount < MIN_MAX_CANDIDATE_COUNT) {
            throw new IllegalArgumentException("maxCandidateCount must be positive: " + maxCandidateCount);
        }
        this.maxCandidateCount = maxCandidateCount;
        this.candidateFilterType = Objects.requireNonNull(candidateFilterType, "candidateFilterType");
        this.candidateFilterPolicy = Objects.requireNonNull(candidateFilterPolicy, "candidateFilterPolicy");
        validate();
    }

    /**
     * Creates a profile with document-key resolution disabled.
     *
     * <p>The returned profile performs no candidate lookup and is suitable for preserving
     * delete/update-by-query behavior where document-key mutation resolution is not enabled.</p>
     *
     * <p>The returned profile uses {@link DocumentKeyCandidateFilterPolicy#STATIC_NONE}; it does
     * not build or consult candidate filters and performs no I/O.</p>
     *
     * @param identityPolicy document identity policy retained for diagnostics and compatibility
     * @return disabled resolver profile
     * @throws NullPointerException if {@code identityPolicy} is {@code null}
     */
    public static DocumentMutationResolverProfile disabled(final DocumentIdentityPolicy identityPolicy) {
        return new DocumentMutationResolverProfile(
                identityPolicy,
                List.of(),
                DocumentMutationResolverStrategy.NONE,
                false,
                null,
                DEFAULT_MAX_CANDIDATE_COUNT);
    }

    /**
     * Creates an explicit exact-keyword compatibility profile.
     *
     * <p>The returned profile resolves document keys only by executing exact-keyword lookup over
     * active barrels. The caller remains responsible for having indexed compatible exact-keyword
     * evidence and, when strict collision checking is selected, for configuring an independent
     * canonical key verification source.</p>
     *
     * <pre>{@code
     * DocumentMutationResolverProfile profile =
     *         DocumentMutationResolverProfile.exactKeyword(policy, fallback, 1024);
     * }</pre>
     *
     * <p>The returned profile uses {@link DocumentKeyCandidateFilterPolicy#STATIC_NONE}. Exact
     * keyword fallback is query-style fan-out over active barrels and does not require or use
     * candidate filters.</p>
     *
     * @param identityPolicy document identity policy
     * @param exactKeywordFallback exact-keyword fallback settings
     * @param maxCandidateCount positive bound on materialized candidates
     * @return validated exact-keyword resolver profile
     * @throws NullPointerException if a required argument is {@code null}
     * @throws IllegalArgumentException if the combination is invalid
     */
    public static DocumentMutationResolverProfile exactKeyword(
            final DocumentIdentityPolicy identityPolicy,
            final DocumentMutationExactKeywordFallback exactKeywordFallback,
            final int maxCandidateCount) {
        return new DocumentMutationResolverProfile(
                identityPolicy,
                List.of(DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY),
                DocumentMutationResolverStrategy.NONE,
                false,
                exactKeywordFallback,
                maxCandidateCount);
    }

    /**
     * Creates a profile that tries the future barrel-local document-key index and then falls back
     * to exact-keyword lookup when the index is unsupported or missing.
     *
     * <p>This profile does not require the tanker to maintain a central routing map. The preferred
     * strategy is barrel-local, and the fallback is an explicit query-style fan-out over active
     * barrels. Implementations must report which strategy was used in
     * {@link DocumentMutationResolverDiagnostics}.</p>
     *
     * <p>The returned profile uses {@link DocumentKeyCandidateFilterPolicy#STATIC_NONE}. It is the
     * unfiltered barrel-local path and therefore does not pay candidate-filter memory or build
     * cost.</p>
     *
     * @param identityPolicy document identity policy
     * @param exactKeywordFallback exact-keyword fallback settings
     * @param maxCandidateCount positive bound on materialized candidates
     * @return validated fallback-chain profile
     * @throws NullPointerException if a required argument is {@code null}
     * @throws IllegalArgumentException if the combination is invalid
     */
    public static DocumentMutationResolverProfile barrelLocalIndexWithExactKeywordFallback(
            final DocumentIdentityPolicy identityPolicy,
            final DocumentMutationExactKeywordFallback exactKeywordFallback,
            final int maxCandidateCount) {
        return new DocumentMutationResolverProfile(
                identityPolicy,
                List.of(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX),
                DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY,
                true,
                exactKeywordFallback,
                maxCandidateCount);
    }

    /**
     * Creates a profile that uses filtered barrel-local lookup with explicit exact-keyword
     * fallback.
     *
     * <p>The filtered strategy remains barrel-local. Filters can only skip barrels and never
     * produce public physical document identity. Missing, corrupt, unsupported, stale, or untrusted
     * filters degrade to local document-key lookup, and exact-keyword fallback is used only when
     * the local lookup path is unavailable and fallback is explicitly allowed.</p>
     *
     * <p>Use {@link DocumentKeyCandidateFilterPolicy#STATIC_NONE} only when a hard-off profile is
     * intended. Use {@link DocumentKeyCandidateFilterPolicy#ADAPTIVE} when the implementation may
     * leave individual operations effectively unfiltered through
     * {@link DocumentKeyCandidateFilterDecision#NONE} while preserving the option to build filters
     * later. The returned profile owns no filter resources; resolver implementations own filter
     * lifecycle and any sidecar I/O.</p>
     *
     * @param identityPolicy document identity policy
     * @param exactKeywordFallback exact-keyword fallback settings
     * @param maxCandidateCount positive bound on materialized candidates
     * @param candidateFilterType candidate filter type
     * @param candidateFilterPolicy candidate filter policy
     * @return validated filtered resolver profile
     * @throws NullPointerException if a required argument is {@code null}
     * @throws IllegalArgumentException if the combination is invalid
     */
    public static DocumentMutationResolverProfile filteredLookupWithExactKeywordFallback(
            final DocumentIdentityPolicy identityPolicy,
            final DocumentMutationExactKeywordFallback exactKeywordFallback,
            final int maxCandidateCount,
            final DocumentKeyCandidateFilterType candidateFilterType,
            final DocumentKeyCandidateFilterPolicy candidateFilterPolicy) {
        return new DocumentMutationResolverProfile(
                identityPolicy,
                List.of(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP),
                DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY,
                true,
                exactKeywordFallback,
                maxCandidateCount,
                candidateFilterType,
                candidateFilterPolicy);
    }

    /**
     * Returns the document identity policy.
     *
     * @return identity policy used for uniqueness and collision decisions
     */
    public DocumentIdentityPolicy identityPolicy() {
        return this.identityPolicy;
    }

    /**
     * Returns the immutable ordered strategy chain.
     *
     * <p>The returned list is owned by this profile and cannot be modified by the caller. Strategy
     * order is significant: implementations evaluate preferred strategies before considering the
     * configured fallback.</p>
     *
     * @return configured resolver strategies, never containing
     *         {@link DocumentMutationResolverStrategy#NONE}
     */
    public List<DocumentMutationResolverStrategy> strategyChain() {
        return this.strategyChain;
    }

    /**
     * Returns the fallback strategy.
     *
     * <p>The fallback strategy is used only when {@link #fallbackAllowed()} is {@code true} and the
     * resolver reports a condition that permits fallback, such as an unsupported preferred
     * accelerator. A configured fallback does not make optional candidate filters authoritative.</p>
     *
     * @return fallback strategy, or {@link DocumentMutationResolverStrategy#NONE} when no fallback
     *         is configured
     */
    public DocumentMutationResolverStrategy fallbackStrategy() {
        return this.fallbackStrategy;
    }

    /**
     * Returns whether fallback is allowed after a preferred strategy misses or is unsupported.
     *
     * <p>This method reports configuration only. The actual fallback reason for a resolver result
     * is reported by {@link DocumentMutationResolverDiagnostics#fallbackReason()}.</p>
     *
     * @return {@code true} when fallback is allowed by this profile
     */
    public boolean fallbackAllowed() {
        return this.fallbackAllowed;
    }

    /**
     * Returns whether an exact-keyword fallback configuration is present.
     *
     * @return {@code true} when exact-keyword fallback settings are present
     */
    public boolean hasExactKeywordFallback() {
        return this.exactKeywordFallback != null;
    }

    /**
     * Returns the exact-keyword fallback settings.
     *
     * <p>Presence of these settings means the profile explicitly selected
     * {@link DocumentMutationResolverStrategy#EXACT_KEYWORD_QUERY} as either a primary strategy or
     * fallback. It does not mean that compatible exact-keyword evidence exists in every barrel.</p>
     *
     * @return exact-keyword fallback settings
     * @throws IllegalStateException if exact-keyword fallback is not configured
     */
    public DocumentMutationExactKeywordFallback exactKeywordFallback() {
        if (this.exactKeywordFallback == null) {
            throw new IllegalStateException("Exact-keyword fallback is not configured.");
        }
        return this.exactKeywordFallback;
    }

    /**
     * Returns the positive bound on materialized candidates.
     *
     * <p>The bound applies to resolver-produced physical candidates for one document key, including
     * duplicate and diagnostic candidates. It does not bound optional filter memory, sidecar file
     * size, or the number of active barrels inspected before producing those candidates.</p>
     *
     * @return positive candidate count bound
     */
    public int maxCandidateCount() {
        return this.maxCandidateCount;
    }

    /**
     * Returns the candidate filter type.
     *
     * <p>The value is configuration metadata only. It does not imply that every active keyed barrel
     * currently has a trusted filter; availability for a resolver operation is reported through
     * {@link DocumentMutationResolverDiagnostics#filterAvailableBarrelCount()} and related
     * counters.</p>
     *
     * @return configured candidate filter type
     */
    public DocumentKeyCandidateFilterType candidateFilterType() {
        return this.candidateFilterType;
    }

    /**
     * Returns the candidate filter policy.
     *
     * <p>{@link DocumentKeyCandidateFilterPolicy#STATIC_NONE} is a hard-off policy. Under
     * {@link DocumentKeyCandidateFilterPolicy#ADAPTIVE}, a resolver operation may still report
     * {@link DocumentKeyCandidateFilterDecision#NONE} when no build was selected for that
     * operation.</p>
     *
     * @return configured candidate filter policy
     */
    public DocumentKeyCandidateFilterPolicy candidateFilterPolicy() {
        return this.candidateFilterPolicy;
    }

    /**
     * Returns whether document-key resolution is configured.
     *
     * @return {@code true} when at least one resolver strategy is configured
     */
    public boolean resolutionEnabled() {
        return !this.strategyChain.isEmpty();
    }

    /**
     * Creates diagnostics for this profile before any candidate lookup has occurred.
     *
     * <p>The returned diagnostics are useful for disabled profiles, unsupported preferred
     * strategies, or missing index structures. Candidate counts in the returned value are zero
     * because no candidate lookup is performed by this method. Candidate-filter availability,
     * skip, maybe, false-positive, build, and adaptive-decision counters are also zero; this method
     * does not probe, build, load, validate, or persist filters.</p>
     *
     * @param activeBarrelCountScanned active barrel count that a B1 exact fallback would scan
     * @param fallbackReason fallback reason to report
     * @param unsupportedReason stable unsupported reason, or {@code "none"} when no unsupported
     *        condition is being reported
     * @return immutable resolver diagnostics; {@code strategyUsed} is the effective fallback
     *         strategy when fallback is configured and {@code fallbackReason} is not
     *         {@link DocumentMutationFallbackReason#NONE}
     * @throws NullPointerException if {@code fallbackReason} or {@code unsupportedReason} is
     *         {@code null}
     * @throws IllegalArgumentException if {@code activeBarrelCountScanned} is negative
     */
    public DocumentMutationResolverDiagnostics diagnostics(
            final int activeBarrelCountScanned,
            final DocumentMutationFallbackReason fallbackReason,
            final String unsupportedReason) {
        final DocumentMutationResolverStrategy used = this.strategyChain.isEmpty()
                ? DocumentMutationResolverStrategy.NONE
                : effectiveStrategy(fallbackReason);
        return new DocumentMutationResolverDiagnostics(
                used,
                this.strategyChain,
                this.fallbackStrategy,
                0,
                activeBarrelCountScanned,
                0,
                0,
                0,
                this.candidateFilterType,
                this.candidateFilterPolicy,
                DocumentKeyCandidateFilterDecision.NONE,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                this.identityPolicy.collisionPolicy(),
                this.identityPolicy.uniquenessPolicy(),
                fallbackReason,
                unsupportedReason);
    }

    private DocumentMutationResolverStrategy effectiveStrategy(final DocumentMutationFallbackReason fallbackReason) {
        Objects.requireNonNull(fallbackReason, "fallbackReason");
        if (fallbackReason != DocumentMutationFallbackReason.NONE
                && this.fallbackStrategy != DocumentMutationResolverStrategy.NONE) {
            return this.fallbackStrategy;
        }
        return this.strategyChain.get(0);
    }

    /**
     * Returns whether the profile contains the supplied strategy in its chain or fallback.
     *
     * @param strategy strategy to test
     * @return {@code true} when the strategy is configured
     * @throws NullPointerException if {@code strategy} is {@code null}
     */
    public boolean containsStrategy(final DocumentMutationResolverStrategy strategy) {
        Objects.requireNonNull(strategy, "strategy");
        return this.strategyChain.contains(strategy) || this.fallbackStrategy == strategy;
    }

    private static List<DocumentMutationResolverStrategy> copyStrategyChain(
            final List<DocumentMutationResolverStrategy> strategyChain) {
        Objects.requireNonNull(strategyChain, "strategyChain");
        final ArrayList<DocumentMutationResolverStrategy> copy = new ArrayList<>(strategyChain.size());
        for (int index = 0; index < strategyChain.size(); index++) {
            final DocumentMutationResolverStrategy strategy =
                    Objects.requireNonNull(strategyChain.get(index), "strategyChain[" + index + "]");
            if (strategy == DocumentMutationResolverStrategy.NONE) {
                throw new IllegalArgumentException("strategyChain must not contain NONE.");
            }
            copy.add(strategy);
        }
        return List.copyOf(copy);
    }

    private void validate() {
        if (this.strategyChain.isEmpty()) {
            if (this.fallbackStrategy != DocumentMutationResolverStrategy.NONE || this.fallbackAllowed) {
                throw new IllegalArgumentException(
                        "Disabled document-key resolution must not configure a fallback strategy.");
            }
            if (this.exactKeywordFallback != null) {
                throw new IllegalArgumentException(
                        "Disabled document-key resolution must not configure exact-keyword fallback.");
            }
            return;
        }
        if (this.fallbackAllowed && this.fallbackStrategy == DocumentMutationResolverStrategy.NONE) {
            throw new IllegalArgumentException("fallbackAllowed requires a concrete fallbackStrategy.");
        }
        if (!this.fallbackAllowed && this.fallbackStrategy != DocumentMutationResolverStrategy.NONE) {
            throw new IllegalArgumentException("fallbackStrategy requires fallbackAllowed.");
        }
        if (containsExactKeyword() && this.exactKeywordFallback == null) {
            throw new IllegalArgumentException("EXACT_KEYWORD_QUERY requires exact-keyword fallback settings.");
        }
        if (!containsExactKeyword() && this.exactKeywordFallback != null) {
            throw new IllegalArgumentException(
                    "exactKeywordFallback is allowed only when EXACT_KEYWORD_QUERY is configured.");
        }
        if (this.identityPolicy.collisionPolicy() == DocumentKeyCollisionPolicy.STRICT_COLLISION_CHECK
                && containsExactKeyword()
                && !this.exactKeywordFallback.canonicalKeyVerificationAvailable()) {
            throw new IllegalArgumentException(
                    "STRICT_COLLISION_CHECK with EXACT_KEYWORD_QUERY requires canonical key verification.");
        }
        if (containsStrategy(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP)
                && this.candidateFilterPolicy != DocumentKeyCandidateFilterPolicy.STATIC_NONE
                && this.candidateFilterType == DocumentKeyCandidateFilterType.NONE) {
            throw new IllegalArgumentException(
                    "Filtered document-key lookup requires a concrete candidateFilterType.");
        }
        if (!containsStrategy(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP)
                && this.candidateFilterPolicy != DocumentKeyCandidateFilterPolicy.STATIC_NONE) {
            throw new IllegalArgumentException(
                    "candidateFilterPolicy requires BARREL_KEY_FILTERED_LOOKUP.");
        }
        if (this.candidateFilterType != DocumentKeyCandidateFilterType.NONE
                && !containsStrategy(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP)) {
            throw new IllegalArgumentException(
                    "candidateFilterType requires BARREL_KEY_FILTERED_LOOKUP.");
        }
        if (this.candidateFilterType == DocumentKeyCandidateFilterType.NONE
                && this.candidateFilterPolicy != DocumentKeyCandidateFilterPolicy.STATIC_NONE) {
            throw new IllegalArgumentException("candidateFilterType NONE requires STATIC_NONE policy.");
        }
    }

    private boolean containsExactKeyword() {
        return containsStrategy(DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY);
    }

    /**
     * Returns a diagnostic string for this profile.
     *
     * <p>The string contains strategy and bound metadata, but it does not expose canonical
     * document-key bytes or any physical candidate location.</p>
     *
     * @return diagnostic string for this profile
     */
    @Override
    public String toString() {
        return "DocumentMutationResolverProfile[keyPolicyId="
                + this.identityPolicy.keyPolicyId()
                + ", strategyChain="
                + this.strategyChain
                + ", fallbackStrategy="
                + this.fallbackStrategy
                + ", fallbackAllowed="
                + this.fallbackAllowed
                + ", maxCandidateCount="
                + this.maxCandidateCount
                + ", candidateFilterType="
                + this.candidateFilterType
                + ", candidateFilterPolicy="
                + this.candidateFilterPolicy
                + ']';
    }
}
