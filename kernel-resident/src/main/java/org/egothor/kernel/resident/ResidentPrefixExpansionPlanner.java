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

package org.egothor.kernel.resident;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.query.PrefixQuery;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.resident.internal.lexicon.ResidentLocalLexiconCursor;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentLocalLexiconBinding;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentLocalLexiconPlanResult;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentLocalLexiconSource;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidence;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidenceCursor;

/**
 * Internal B8d1 prefix expansion planner.
 *
 * <p>The planner validates prefix capability from the active schema, binds each active barrel to a
 * barrel-local lexicon source, and counts matching local terms. It deliberately stops before
 * posting execution, global unique-term expansion, pruning, scoring, public diagnostics, or query
 * syntax sugar.</p>
 */
final class ResidentPrefixExpansionPlanner {

    private ResidentPrefixExpansionPlanner() {
    }

    static ResidentPrefixExpansionPlan plan(
            final PrefixQuery query,
            final ResidentManifestState state,
            final long hardLocalTermScanLimit) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(state, "state");
        if (hardLocalTermScanLimit < 0L) {
            throw new IllegalArgumentException("hardLocalTermScanLimit must be non-negative: "
                    + hardLocalTermScanLimit);
        }
        final byte[] normalizedPrefix = query.normalizedPrefix();
        final SchemaResolution schemaResolution = resolveSchema(state.schemaSnapshot(), query.fieldId());
        if (schemaResolution.status != ResidentPrefixExpansionStatus.SUCCESS) {
            return failure(
                    schemaResolution.status,
                    query.fieldId(),
                    schemaResolution.analyzerId,
                    normalizedPrefix,
                    state.barrels().size(),
                    schemaResolution.status.name());
        }
        final Counters counters = new Counters(
                query.fieldId(),
                schemaResolution.analyzerId,
                normalizedPrefix,
                state.barrels().size());
        for (final ResidentPublishedBarrel barrel : state.barrels()) {
            final ResidentIndexedBarrel indexedBarrel = barrel.indexedBarrel();
            final ResidentPrefixExpansionStatus status = planBarrel(indexedBarrel, counters, hardLocalTermScanLimit);
            if (status != ResidentPrefixExpansionStatus.SUCCESS) {
                counters.status = status;
                counters.failureReason = status.name();
                return counters.toPlan();
            }
        }
        return counters.toPlan();
    }

    private static ResidentPrefixExpansionStatus planBarrel(
            final ResidentIndexedBarrel indexedBarrel,
            final Counters counters,
            final long hardLocalTermScanLimit) {
        final ResidentPersistentLocalLexiconBinding binding = indexedBarrel.persistentLocalLexiconBinding();
        if (binding != null) {
            return planPersistentBarrel(binding, counters, hardLocalTermScanLimit);
        }
        final ResidentCanonicalTermEvidence evidence = indexedBarrel.postingIndex().canonicalTermEvidence();
        if (evidence.count() <= 0) {
            counters.missingLexiconBarrelCount++;
            return ResidentPrefixExpansionStatus.LEXICON_SOURCE_MISSING;
        }
        counters.residentHeapLexiconBarrelCount++;
        try (ResidentCanonicalTermEvidenceCursor cursor =
                ResidentCanonicalTermEvidenceCursor.open(indexedBarrel.postingIndex())) {
            counters.usableLexiconBarrelCount++;
            return countCursor(cursor, counters, hardLocalTermScanLimit);
        } catch (final IOException exception) {
            counters.corruptLexiconBarrelCount++;
            counters.failureReason = "Heap canonical evidence cursor failed.";
            return ResidentPrefixExpansionStatus.LEXICON_IO_FAILURE;
        } catch (final IllegalArgumentException | IllegalStateException | ArithmeticException exception) {
            counters.corruptLexiconBarrelCount++;
            counters.failureReason = "Heap canonical evidence is not usable for prefix planning.";
            return ResidentPrefixExpansionStatus.LEXICON_SOURCE_CORRUPT;
        }
    }

    private static ResidentPrefixExpansionStatus planPersistentBarrel(
            final ResidentPersistentLocalLexiconBinding binding,
            final Counters counters,
            final long hardLocalTermScanLimit) {
        final ResidentPersistentLocalLexiconSource mandatorySource = binding.mandatorySource();
        if (mandatorySource != null) {
            counters.mandatoryLexiconBarrelCount++;
            return planPersistentSource(mandatorySource, counters, hardLocalTermScanLimit);
        }
        final ResidentPersistentLocalLexiconPlanResult result = binding.ensureLazySource();
        recordLazyStatus(result.status(), counters);
        if (!result.available()) {
            return mapUnavailablePersistentStatus(result.status(), counters);
        }
        counters.lazyLexiconBarrelCount++;
        return planPersistentSource(result.source(), counters, hardLocalTermScanLimit);
    }

    private static ResidentPrefixExpansionStatus planPersistentSource(
            final ResidentPersistentLocalLexiconSource source,
            final Counters counters,
            final long hardLocalTermScanLimit) {
        try (ResidentLocalLexiconCursor cursor = source.openCursor()) {
            counters.usableLexiconBarrelCount++;
            return countCursor(cursor, counters, hardLocalTermScanLimit);
        } catch (final IOException exception) {
            counters.corruptLexiconBarrelCount++;
            counters.failureReason = "Persistent local lexicon source could not be opened or read.";
            return ResidentPrefixExpansionStatus.LEXICON_IO_FAILURE;
        } catch (final IllegalArgumentException | IllegalStateException | ArithmeticException exception) {
            counters.corruptLexiconBarrelCount++;
            counters.failureReason = "Persistent local lexicon source is not usable for prefix planning.";
            return ResidentPrefixExpansionStatus.LEXICON_SOURCE_CORRUPT;
        }
    }

    private static ResidentPrefixExpansionStatus countCursor(
            final ResidentLocalLexiconCursor cursor,
            final Counters counters,
            final long hardLocalTermScanLimit) throws IOException {
        if (!cursor.seekCeiling(counters.fieldId, counters.analyzerId, counters.normalizedPrefix,
                0, counters.normalizedPrefix.length)) {
            return ResidentPrefixExpansionStatus.SUCCESS;
        }
        while (cursor.isValid()
                && cursor.currentTermHasPrefix(counters.normalizedPrefix, 0, counters.normalizedPrefix.length)) {
            counters.matchedTermCount = Math.addExact(counters.matchedTermCount, 1L);
            if (counters.matchedTermCount > hardLocalTermScanLimit) {
                counters.hardLimitExceeded = true;
                return ResidentPrefixExpansionStatus.HARD_LIMIT_EXCEEDED;
            }
            if (!cursor.next()) {
                return ResidentPrefixExpansionStatus.SUCCESS;
            }
        }
        return ResidentPrefixExpansionStatus.SUCCESS;
    }

    private static void recordLazyStatus(
            final ResidentPersistentLocalLexiconPlanResult.Status status,
            final Counters counters) {
        switch (status) {
            case LAZY_EXISTING_REUSED -> counters.lazyExistingReusedCount++;
            case LAZY_BUILT_AND_PUBLISHED -> counters.lazyBuiltAndPublishedCount++;
            case LAZY_CONCURRENT_WINNER_REUSED -> counters.lazyConcurrentWinnerReusedCount++;
            case LAZY_CACHED_REUSED -> counters.lazyCachedReusedCount++;
            default -> {
            }
        }
    }

    private static ResidentPrefixExpansionStatus mapUnavailablePersistentStatus(
            final ResidentPersistentLocalLexiconPlanResult.Status status,
            final Counters counters) {
        return switch (status) {
            case UNAVAILABLE_NO_AUTHORITATIVE_EVIDENCE -> {
                counters.missingLexiconBarrelCount++;
                yield ResidentPrefixExpansionStatus.LEXICON_SOURCE_MISSING;
            }
            case UNAVAILABLE_CORRUPT_REBUILD_NOT_POSSIBLE, FAILED_MALFORMED_SOURCE_EVIDENCE -> {
                counters.corruptLexiconBarrelCount++;
                yield ResidentPrefixExpansionStatus.LEXICON_SOURCE_CORRUPT;
            }
            case UNAVAILABLE_MANDATORY_MANIFEST_REFERENCED -> {
                counters.unsupportedLexiconBarrelCount++;
                yield ResidentPrefixExpansionStatus.LEXICON_SOURCE_UNSUPPORTED;
            }
            case FAILED_IO_OR_PUBLICATION -> {
                counters.corruptLexiconBarrelCount++;
                yield ResidentPrefixExpansionStatus.LEXICON_IO_FAILURE;
            }
            default -> {
                counters.unsupportedLexiconBarrelCount++;
                yield ResidentPrefixExpansionStatus.LEXICON_SOURCE_UNAVAILABLE;
            }
        };
    }

    private static SchemaResolution resolveSchema(final SchemaSnapshot schemaSnapshot, final int fieldId) {
        final List<FieldDefinition> fields = schemaSnapshot.fields();
        FieldDefinition matchedField = null;
        int matches = 0;
        for (final FieldDefinition field : fields) {
            if (field.fieldId().value() == fieldId) {
                matchedField = field;
                matches++;
            }
        }
        if (matches == 0) {
            return new SchemaResolution(ResidentPrefixExpansionStatus.FIELD_NOT_FOUND, null);
        }
        if (matches > 1) {
            return new SchemaResolution(ResidentPrefixExpansionStatus.DUPLICATE_FIELD_ID, null);
        }
        final AnalyzerId analyzerId = matchedField.analyzerId();
        final List<AnalyzerProfileDescriptor> analyzers = schemaSnapshot.analyzers();
        int analyzerMatches = 0;
        for (final AnalyzerProfileDescriptor analyzer : analyzers) {
            if (analyzer.analyzerId().equals(analyzerId)) {
                analyzerMatches++;
            }
        }
        if (analyzerMatches == 0) {
            return new SchemaResolution(ResidentPrefixExpansionStatus.ANALYZER_NOT_FOUND, analyzerId);
        }
        if (analyzerMatches > 1) {
            return new SchemaResolution(ResidentPrefixExpansionStatus.DUPLICATE_ANALYZER_ID, analyzerId);
        }
        if (!hasPrefixCapability(matchedField.capabilities())) {
            return new SchemaResolution(ResidentPrefixExpansionStatus.PREFIX_CAPABILITY_DISABLED, analyzerId);
        }
        return new SchemaResolution(ResidentPrefixExpansionStatus.SUCCESS, analyzerId);
    }

    private static boolean hasPrefixCapability(final List<FieldCapability> capabilities) {
        for (final FieldCapability capability : capabilities) {
            if (capability == FieldCapability.PREFIX_SEARCH) {
                return true;
            }
        }
        return false;
    }

    private static ResidentPrefixExpansionPlan failure(
            final ResidentPrefixExpansionStatus status,
            final int fieldId,
            final AnalyzerId analyzerId,
            final byte[] normalizedPrefix,
            final int involvedBarrelCount,
            final String failureReason) {
        return new ResidentPrefixExpansionPlan(
                status,
                fieldId,
                analyzerId,
                normalizedPrefix,
                involvedBarrelCount,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0L,
                false,
                0,
                0,
                0,
                0,
                failureReason);
    }

    private record SchemaResolution(ResidentPrefixExpansionStatus status, AnalyzerId analyzerId) {
    }

    private static final class Counters {

        private ResidentPrefixExpansionStatus status;
        private final int fieldId;
        private final AnalyzerId analyzerId;
        private final byte[] normalizedPrefix;
        private final int involvedBarrelCount;
        private int usableLexiconBarrelCount;
        private int residentHeapLexiconBarrelCount;
        private int mandatoryLexiconBarrelCount;
        private int lazyLexiconBarrelCount;
        private int missingLexiconBarrelCount;
        private int corruptLexiconBarrelCount;
        private int unsupportedLexiconBarrelCount;
        private long matchedTermCount;
        private boolean hardLimitExceeded;
        private int lazyExistingReusedCount;
        private int lazyBuiltAndPublishedCount;
        private int lazyConcurrentWinnerReusedCount;
        private int lazyCachedReusedCount;
        private String failureReason;

        private Counters(
                final int fieldId,
                final AnalyzerId analyzerId,
                final byte[] normalizedPrefix,
                final int involvedBarrelCount) {
            this.status = ResidentPrefixExpansionStatus.SUCCESS;
            this.fieldId = fieldId;
            this.analyzerId = analyzerId;
            this.normalizedPrefix = normalizedPrefix;
            this.involvedBarrelCount = involvedBarrelCount;
            this.failureReason = "";
        }

        private ResidentPrefixExpansionPlan toPlan() {
            return new ResidentPrefixExpansionPlan(
                    this.status,
                    this.fieldId,
                    this.analyzerId,
                    this.normalizedPrefix,
                    this.involvedBarrelCount,
                    this.usableLexiconBarrelCount,
                    this.residentHeapLexiconBarrelCount,
                    this.mandatoryLexiconBarrelCount,
                    this.lazyLexiconBarrelCount,
                    this.missingLexiconBarrelCount,
                    this.corruptLexiconBarrelCount,
                    this.unsupportedLexiconBarrelCount,
                    this.matchedTermCount,
                    this.hardLimitExceeded,
                    this.lazyExistingReusedCount,
                    this.lazyBuiltAndPublishedCount,
                    this.lazyConcurrentWinnerReusedCount,
                    this.lazyCachedReusedCount,
                    this.failureReason);
        }
    }
}
