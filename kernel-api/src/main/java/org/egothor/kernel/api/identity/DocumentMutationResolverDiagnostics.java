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

import java.util.List;
import java.util.Objects;

/**
 * Immutable diagnostics for one document-key resolver decision or resolver profile.
 *
 * <p>The diagnostics are control-plane data. They are intended for tests, explain output, and
 * operator visibility, and they must not be required by posting or scoring hot loops. Counts
 * describe work performed or avoided while producing a resolver result; they are not a persistent
 * format and do not expose a global document routing map.</p>
 *
 * <p>The candidate count is the number of materialized snapshot-bound physical candidates, not a
 * number of stable document ids. The active-barrel count is the number of active barrels inspected
 * or considered by the resolver path. The filtered-barrel count is a compatibility summary of
 * filter absent-skip work and is equal to the number of barrels skipped because a trusted
 * no-false-negative filter proved key absence for that barrel. These counts make exact-keyword
 * fallback and candidate-filter costs visible to callers. They may be used to identify profiles
 * that need a lower candidate bound, a stronger local index, or different collision verification,
 * but changing those settings is outside this diagnostics value.</p>
 *
 * <p>The unkeyed-barrel and missing-lookup-index counts distinguish two different resolver
 * outcomes. A skipped unkeyed barrel is a barrel whose authoritative identity metadata proves that
 * no document in that barrel carries a document key, so skipping it cannot hide a key hit. A keyed
 * barrel with a missing lookup index is still a possible source of key candidates; the selected
 * strategy must either materialize the derived lookup, use an explicitly configured fallback, or
 * report an unavailable strategy. A missing lookup accelerator must not be interpreted as proof
 * that the barrel contains no keys.</p>
 *
 * <p>Candidate-filter counters describe optional derived per-barrel accelerators. A trusted filter
 * may skip a barrel only after it has been validated as no-false-negative for that barrel's
 * authoritative identity metadata. False positives are allowed and are counted when a trusted
 * filter reports {@code maybe present} but the subsequent local lookup returns no candidates.
 * False negatives are not a supported runtime outcome; a filter that cannot provide the
 * no-false-negative contract must be counted as missing, unsupported, corrupt, or otherwise
 * unavailable and must not skip a barrel. Missing, corrupt, unsupported, stale, or untrusted
 * filters degrade to local lookup or to the configured fallback path.</p>
 *
 * <p>All counters are non-negative point-in-time observations for one resolver operation or for a
 * synthetic profile diagnostics value. They are not cumulative process metrics, are not updated
 * after construction, and are not synchronized with concurrent resolver operations. A resolver may
 * legitimately report zero for counters that do not apply to the selected strategy.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe. The strategy chain is
 * defensively copied, and the record owns no I/O resource, memory-mapped region, file handle, or
 * mutable filter state.</p>
 *
 * @param strategyUsed effective strategy that produced the result, or
 *        {@link DocumentMutationResolverStrategy#NONE}
 * @param strategyChain configured strategy chain evaluated by the resolver; the list is
 *        defensively copied
 * @param fallbackStrategy configured fallback strategy, or {@link DocumentMutationResolverStrategy#NONE}
 * @param candidateCount number of materialized snapshot-bound physical location candidates
 * @param activeBarrelCountScanned number of active barrels inspected or considered by the resolver
 *        path
 * @param filteredBarrelCount compatibility summary count of active barrels skipped by a trusted
 *        no-false-negative filter; for B4 filtered lookup this is the same semantic event as
 *        {@code filterAbsentSkipCount}
 * @param skippedUnkeyedBarrelCount number of active barrels skipped because authoritative
 *        barrel-owned identity metadata proves that they contain no document keys; this is a safe
 *        skip, not a candidate miss
 * @param keyedBarrelMissingLookupIndexCount number of active barrels known to contain document-key
 *        metadata whose derived lookup accelerator was unavailable to the selected strategy; this
 *        count indicates resolver work, fallback, or unsupported-strategy pressure rather than
 *        absence of matching keys
 * @param candidateFilterType configured candidate filter type for the resolver operation
 * @param candidateFilterPolicy configured candidate filter policy
 * @param candidateFilterDecision effective filter build/use decision for this resolver operation;
 *        {@link DocumentKeyCandidateFilterDecision#NONE} can mean hard-off configuration or an
 *        adaptive no-build decision depending on {@code candidateFilterPolicy}
 * @param filterAvailableBarrelCount keyed barrels with a trusted candidate filter available for
 *        probing
 * @param filterMissingBarrelCount keyed barrels without a usable candidate filter after any
 *        allowed lazy or adaptive materialization attempt
 * @param filterUnsupportedBarrelCount keyed barrels whose filter format, version, geometry, or
 *        feature set was unsupported and therefore could not be used to skip the barrel
 * @param filterCorruptBarrelCount keyed barrels whose filter was rejected as corrupt, stale,
 *        owner-mismatched, checksum-invalid, or otherwise unsafe
 * @param filterAbsentSkipCount keyed barrels skipped because a trusted filter proved key absence;
 *        this count excludes unkeyed barrels
 * @param filterMaybeCount trusted filter probes that reported {@code maybe present} and therefore
 *        required local lookup
 * @param localLookupCount number of barrel-local document-key index lookups performed
 * @param exactFallbackCount number of exact-keyword fallback lookups performed
 * @param observedFalsePositiveCount trusted filter {@code maybe present} outcomes whose subsequent
 *        local lookup returned no candidates
 * @param filterBuildCount number of candidate filters built during the resolver operation,
 *        including lazy or adaptive builds
 * @param lazyFilterBuildCount number of candidate filters built lazily during resolver access
 * @param adaptiveBuildDecisionCount number of adaptive build/no-build decisions made during
 *        resolver access
 * @param collisionPolicy configured collision policy
 * @param uniquenessPolicy configured uniqueness policy
 * @param fallbackReason fallback reason, or {@link DocumentMutationFallbackReason#NONE}
 * @param unsupportedReason stable unsupported or missing-index reason, or {@code "none"}
 */
public record DocumentMutationResolverDiagnostics(
        DocumentMutationResolverStrategy strategyUsed,
        List<DocumentMutationResolverStrategy> strategyChain,
        DocumentMutationResolverStrategy fallbackStrategy,
        int candidateCount,
        int activeBarrelCountScanned,
        int filteredBarrelCount,
        int skippedUnkeyedBarrelCount,
        int keyedBarrelMissingLookupIndexCount,
        DocumentKeyCandidateFilterType candidateFilterType,
        DocumentKeyCandidateFilterPolicy candidateFilterPolicy,
        DocumentKeyCandidateFilterDecision candidateFilterDecision,
        int filterAvailableBarrelCount,
        int filterMissingBarrelCount,
        int filterUnsupportedBarrelCount,
        int filterCorruptBarrelCount,
        int filterAbsentSkipCount,
        int filterMaybeCount,
        int localLookupCount,
        int exactFallbackCount,
        int observedFalsePositiveCount,
        int filterBuildCount,
        int lazyFilterBuildCount,
        int adaptiveBuildDecisionCount,
        DocumentKeyCollisionPolicy collisionPolicy,
        DocumentKeyUniquenessPolicy uniquenessPolicy,
        DocumentMutationFallbackReason fallbackReason,
        String unsupportedReason) {

    /**
     * Creates diagnostics without candidate-filter counters.
     *
     * <p>This constructor preserves the B1/B3 diagnostics shape for callers that do not configure
     * B4 candidate filtering. All filter counters are initialized to zero and the filter policy is
     * reported as hard-off. It performs no filter probing, loading, validation, building, or
     * sidecar I/O.</p>
     *
     * @param strategyUsed effective strategy that produced the result
     * @param strategyChain configured strategy chain; the list is defensively copied
     * @param fallbackStrategy configured fallback strategy
     * @param candidateCount materialized snapshot-bound physical candidate count
     * @param activeBarrelCountScanned active barrel count scanned or considered
     * @param filteredBarrelCount barrel count skipped by trusted no-false-negative filters
     * @param skippedUnkeyedBarrelCount barrel count skipped because authoritative identity proves
     *        no keys
     * @param keyedBarrelMissingLookupIndexCount keyed barrel count missing lookup indexes
     * @param collisionPolicy collision policy
     * @param uniquenessPolicy uniqueness policy
     * @param fallbackReason fallback reason
     * @param unsupportedReason unsupported reason, or {@code "none"}
     */
    public DocumentMutationResolverDiagnostics(
            final DocumentMutationResolverStrategy strategyUsed,
            final List<DocumentMutationResolverStrategy> strategyChain,
            final DocumentMutationResolverStrategy fallbackStrategy,
            final int candidateCount,
            final int activeBarrelCountScanned,
            final int filteredBarrelCount,
            final int skippedUnkeyedBarrelCount,
            final int keyedBarrelMissingLookupIndexCount,
            final DocumentKeyCollisionPolicy collisionPolicy,
            final DocumentKeyUniquenessPolicy uniquenessPolicy,
            final DocumentMutationFallbackReason fallbackReason,
            final String unsupportedReason) {
        this(
                strategyUsed,
                strategyChain,
                fallbackStrategy,
                candidateCount,
                activeBarrelCountScanned,
                filteredBarrelCount,
                skippedUnkeyedBarrelCount,
                keyedBarrelMissingLookupIndexCount,
                DocumentKeyCandidateFilterType.NONE,
                DocumentKeyCandidateFilterPolicy.STATIC_NONE,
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
                collisionPolicy,
                uniquenessPolicy,
                fallbackReason,
                unsupportedReason);
    }

    /**
     * Creates validated resolver diagnostics.
     *
     * <p>The supplied strategy chain is copied. Later caller changes to the original list are not
     * reflected in this diagnostics value. All counts are non-negative point-in-time observations
     * from the resolver path that produced this diagnostics object; they are not persistent
     * counters and they do not establish a public batch-mutation contract. The constructor performs
     * validation and copying only; it performs no resolver I/O, no filter probing, and no filter
     * materialization.</p>
     *
     * <p>Counter consistency is intentionally not over-constrained by this value type because
     * different resolver strategies expose different subsets of work. For example, exact-keyword
     * fallback may report zero filter counters, while filtered lookup may report missing filters
     * without reporting corruption when the implementation never opened a sidecar file for that
     * barrel.</p>
     *
     * @throws NullPointerException if a required component is {@code null}
     * @throws IllegalArgumentException if a count is negative, a strategy chain contains
     *         {@code null}, or {@code unsupportedReason} is blank
     */
    public DocumentMutationResolverDiagnostics {
        strategyUsed = Objects.requireNonNull(strategyUsed, "strategyUsed");
        Objects.requireNonNull(strategyChain, "strategyChain");
        for (int index = 0; index < strategyChain.size(); index++) {
            Objects.requireNonNull(strategyChain.get(index), "strategyChain[" + index + "]");
        }
        strategyChain = List.copyOf(strategyChain);
        fallbackStrategy = Objects.requireNonNull(fallbackStrategy, "fallbackStrategy");
        requireNonNegative("candidateCount", candidateCount);
        requireNonNegative("activeBarrelCountScanned", activeBarrelCountScanned);
        requireNonNegative("filteredBarrelCount", filteredBarrelCount);
        requireNonNegative("skippedUnkeyedBarrelCount", skippedUnkeyedBarrelCount);
        requireNonNegative("keyedBarrelMissingLookupIndexCount", keyedBarrelMissingLookupIndexCount);
        candidateFilterType = Objects.requireNonNull(candidateFilterType, "candidateFilterType");
        candidateFilterPolicy = Objects.requireNonNull(candidateFilterPolicy, "candidateFilterPolicy");
        candidateFilterDecision = Objects.requireNonNull(candidateFilterDecision, "candidateFilterDecision");
        requireNonNegative("filterAvailableBarrelCount", filterAvailableBarrelCount);
        requireNonNegative("filterMissingBarrelCount", filterMissingBarrelCount);
        requireNonNegative("filterUnsupportedBarrelCount", filterUnsupportedBarrelCount);
        requireNonNegative("filterCorruptBarrelCount", filterCorruptBarrelCount);
        requireNonNegative("filterAbsentSkipCount", filterAbsentSkipCount);
        requireNonNegative("filterMaybeCount", filterMaybeCount);
        requireNonNegative("localLookupCount", localLookupCount);
        requireNonNegative("exactFallbackCount", exactFallbackCount);
        requireNonNegative("observedFalsePositiveCount", observedFalsePositiveCount);
        requireNonNegative("filterBuildCount", filterBuildCount);
        requireNonNegative("lazyFilterBuildCount", lazyFilterBuildCount);
        requireNonNegative("adaptiveBuildDecisionCount", adaptiveBuildDecisionCount);
        collisionPolicy = Objects.requireNonNull(collisionPolicy, "collisionPolicy");
        uniquenessPolicy = Objects.requireNonNull(uniquenessPolicy, "uniquenessPolicy");
        fallbackReason = Objects.requireNonNull(fallbackReason, "fallbackReason");
        unsupportedReason = Objects.requireNonNull(unsupportedReason, "unsupportedReason");
        if (unsupportedReason.isBlank()) {
            throw new IllegalArgumentException("unsupportedReason must not be blank.");
        }
    }

    private static void requireNonNegative(final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }
}
