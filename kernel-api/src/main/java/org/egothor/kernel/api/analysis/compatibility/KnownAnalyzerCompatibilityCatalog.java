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

package org.egothor.kernel.api.analysis.compatibility;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerCompatibilityPolicy;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;

/**
 * Authoritative compatibility catalog for GDBS-known analyzer descriptors.
 *
 * <p>The catalog is descriptor-only and control-plane oriented. It accepts exact descriptor
 * identity for every descriptor and accepts compatible-different mappings only when the catalog can
 * derive GDBS-known emitted-term and position semantics from the two descriptors. It performs no
 * analyzer execution, I/O, runtime model loading, SPI lookup, registry lookup, reflection, or
 * posting/scoring work. Instances are immutable, thread-safe, and resource-free.</p>
 */
public final class KnownAnalyzerCompatibilityCatalog implements AnalyzerCompatibilityCatalog {

    /**
     * Shared catalog instance for the EGOTHOR v4 known analyzer surface.
     */
    public static final KnownAnalyzerCompatibilityCatalog EGOTHOR_V4 = new KnownAnalyzerCompatibilityCatalog();

    private KnownAnalyzerCompatibilityCatalog() {
    }

    @Override
    public AnalyzerQueryCompatibilityDecision check(
            final AnalyzerProfileDescriptor targetIndexAnalyzer,
            final AnalyzerProfileDescriptor queryAnalyzer,
            final AnalyzerQueryCapability capability) {
        final AnalyzerProfileDescriptor target = Objects.requireNonNull(targetIndexAnalyzer, "targetIndexAnalyzer");
        final AnalyzerProfileDescriptor query = Objects.requireNonNull(queryAnalyzer, "queryAnalyzer");
        final AnalyzerQueryCapability queryCapability = Objects.requireNonNull(capability, "capability");
        if (AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.accepts(target, query)) {
            return AnalyzerQueryCompatibilityDecision.accepted(
                    AnalyzerCompatibilityReason.EXACT_DESCRIPTOR_IDENTITY,
                    queryCapability,
                    target,
                    query);
        }
        final AnalyzerCompatibilitySignature targetSignature =
                AnalyzerCompatibilitySignature.fromDescriptor(target);
        final AnalyzerCompatibilitySignature querySignature =
                AnalyzerCompatibilitySignature.fromDescriptor(query);
        if (!targetSignature.known() || !querySignature.known()) {
            return AnalyzerQueryCompatibilityDecision.rejected(
                    AnalyzerCompatibilityReason.OPAQUE_OR_UNKNOWN_DESCRIPTOR,
                    queryCapability,
                    target,
                    query,
                    "descriptor",
                    "Rich compatibility requires GDBS-known analyzer descriptors; opaque descriptors are exact-only.");
        }
        final AnalyzerCompatibilityReason rejection = rejectionReason(
                targetSignature,
                querySignature,
                queryCapability);
        if (rejection != null) {
            return AnalyzerQueryCompatibilityDecision.rejected(
                    rejection,
                    queryCapability,
                    target,
                    query,
                    component(rejection),
                    message(rejection));
        }
        return AnalyzerQueryCompatibilityDecision.accepted(
                AnalyzerCompatibilityReason.CATALOG_APPROVED_MAPPING,
                queryCapability,
                target,
                query);
    }

    @Override
    public List<AnalyzerQueryPipelineRecommendation> recommendations(
            final AnalyzerProfileDescriptor targetIndexAnalyzer,
            final AnalyzerQueryCapability capability) {
        final AnalyzerProfileDescriptor target = Objects.requireNonNull(targetIndexAnalyzer, "targetIndexAnalyzer");
        final AnalyzerQueryCapability queryCapability = Objects.requireNonNull(capability, "capability");
        final ArrayList<AnalyzerQueryPipelineRecommendation> recommendations = new ArrayList<>(2);
        recommendations.add(new AnalyzerQueryPipelineRecommendation(
                target,
                queryCapability,
                AnalyzerCompatibilityReason.EXACT_DESCRIPTOR_IDENTITY,
                List.of("Use the indexed analyzer descriptor exactly.")));
        final AnalyzerCompatibilitySignature targetSignature =
                AnalyzerCompatibilitySignature.fromDescriptor(target);
        if (targetSignature.known()
                && targetSignature.hasStemmer()
                && targetSignature.originalTermRetained()
                && targetSignature.samePositionAlternatives()) {
            final AnalyzerProfileDescriptor originalOnly = originalOnlyDescriptor(target);
            if (!AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.accepts(target, originalOnly)) {
                final AnalyzerQueryCompatibilityDecision decision = check(target, originalOnly, queryCapability);
                if (decision.accepted()) {
                    recommendations.add(new AnalyzerQueryPipelineRecommendation(
                            originalOnly,
                            queryCapability,
                            AnalyzerCompatibilityReason.CATALOG_APPROVED_MAPPING,
                            List.of("The target stemmer retains original canonical terms.")));
                }
            }
        }
        return List.copyOf(recommendations);
    }

    /**
     * Returns approved mappings currently exposed by this catalog for the target descriptor and
     * capability.
     *
     * @param targetIndexAnalyzer target indexed analyzer descriptor
     * @param capability requested query capability
     * @return immutable approved mappings
     * @throws NullPointerException if a parameter is {@code null}
     */
    public List<AnalyzerCompatibilityMapping> approvedMappings(
            final AnalyzerProfileDescriptor targetIndexAnalyzer,
            final AnalyzerQueryCapability capability) {
        final AnalyzerProfileDescriptor target = Objects.requireNonNull(targetIndexAnalyzer, "targetIndexAnalyzer");
        final AnalyzerQueryCapability queryCapability = Objects.requireNonNull(capability, "capability");
        final List<AnalyzerQueryPipelineRecommendation> queryRecommendations = recommendations(target, queryCapability);
        final ArrayList<AnalyzerCompatibilityMapping> mappings = new ArrayList<>(queryRecommendations.size());
        for (final AnalyzerQueryPipelineRecommendation recommendation : queryRecommendations) {
            mappings.add(new AnalyzerCompatibilityMapping(
                    target,
                    recommendation.queryAnalyzer(),
                    queryCapability,
                    recommendation.reason()));
        }
        return List.copyOf(mappings);
    }

    private static AnalyzerCompatibilityReason rejectionReason(
            final AnalyzerCompatibilitySignature target,
            final AnalyzerCompatibilitySignature query,
            final AnalyzerQueryCapability capability) {
        if (!target.sameBaseCanonicalization(query)) {
            return AnalyzerCompatibilityReason.CANONICALIZATION_MISMATCH;
        }
        if (!target.hasStemmer() && query.hasStemmer()) {
            return AnalyzerCompatibilityReason.NOT_CATALOG_APPROVED;
        }
        if (!target.hasStemmer()) {
            return AnalyzerCompatibilityReason.NOT_CATALOG_APPROVED;
        }
        if (query.hasStemmer()) {
            if (!target.sameStemmerModelAndPolicy(query)) {
                return AnalyzerCompatibilityReason.STEMMER_MODEL_OR_POLICY_MISMATCH;
            }
            return null;
        }
        if (capability == AnalyzerQueryCapability.PREFIX_TERM && !target.originalTermRetained()) {
            return AnalyzerCompatibilityReason.PREFIX_VISIBILITY_UNAVAILABLE;
        }
        if (!target.originalTermRetained()) {
            return AnalyzerCompatibilityReason.STEMMER_REQUIRED;
        }
        if (capability == AnalyzerQueryCapability.PHRASE_PROXIMITY
                && (!target.samePositionAlternatives()
                || target.stopwordGapsPreserved() != query.stopwordGapsPreserved()
                || !target.positionLengthOne()
                || !query.positionLengthOne())) {
            return AnalyzerCompatibilityReason.POSITION_SEMANTICS_MISMATCH;
        }
        return null;
    }

    private static String component(final AnalyzerCompatibilityReason reason) {
        return switch (reason) {
            case CANONICALIZATION_MISMATCH -> "canonicalization";
            case STEMMER_REQUIRED, STEMMER_MODEL_OR_POLICY_MISMATCH -> "stemmer";
            case POSITION_SEMANTICS_MISMATCH -> "position";
            case PREFIX_VISIBILITY_UNAVAILABLE -> "prefix";
            case UNSUPPORTED_CAPABILITY -> "capability";
            case OPAQUE_OR_UNKNOWN_DESCRIPTOR -> "descriptor";
            default -> "catalog";
        };
    }

    private static String message(final AnalyzerCompatibilityReason reason) {
        return switch (reason) {
            case CANONICALIZATION_MISMATCH ->
                    "Query and index analyzers do not share the same base canonicalization signature.";
            case STEMMER_REQUIRED ->
                    "The target index stemmer does not retain original canonical terms for this query pipeline.";
            case STEMMER_MODEL_OR_POLICY_MISMATCH ->
                    "Stemmer model, fingerprint, version, or emission policy does not match the catalog entry.";
            case POSITION_SEMANTICS_MISMATCH ->
                    "Phrase/proximity compatibility requires matching stopword gaps and same-position alternatives.";
            case PREFIX_VISIBILITY_UNAVAILABLE ->
                    "Prefix compatibility requires visible retained original canonical terms.";
            case UNSUPPORTED_CAPABILITY -> "The requested query capability is not approved by the catalog.";
            case OPAQUE_OR_UNKNOWN_DESCRIPTOR ->
                    "Rich compatibility requires GDBS-known descriptors; opaque descriptors are exact-only.";
            default -> "No authoritative catalog entry approves this analyzer mapping.";
        };
    }

    private static AnalyzerProfileDescriptor originalOnlyDescriptor(final AnalyzerProfileDescriptor target) {
        final List<org.egothor.kernel.api.analysis.TokenFilterDescriptor> filters = target.filters();
        final ArrayList<org.egothor.kernel.api.analysis.TokenFilterDescriptor> queryFilters =
                new ArrayList<>(filters.size());
        for (final org.egothor.kernel.api.analysis.TokenFilterDescriptor filter : filters) {
            if (filter.kind() != org.egothor.kernel.api.analysis.TokenFilterKind.RADIXOR_STEM) {
                queryFilters.add(filter);
            }
        }
        return new AnalyzerProfileDescriptor(
                target.name(),
                target.tokenizer(),
                queryFilters,
                target.unicodePolicy(),
                target.weightPolicy());
    }
}
