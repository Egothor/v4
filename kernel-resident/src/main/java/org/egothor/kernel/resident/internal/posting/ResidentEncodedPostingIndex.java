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

package org.egothor.kernel.resident.internal.posting;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.query.SkipUsagePolicy;
import org.egothor.kernel.api.posting.ImpactMetadata;
import org.egothor.kernel.api.posting.PageRef;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.posting.PostingDirectory;
import org.egothor.kernel.api.posting.PostingFrameDescriptor;
import org.egothor.kernel.api.posting.PostingListDescriptor;
import org.egothor.kernel.api.posting.PostingPageDescriptor;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldStatisticsProfileId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentMetadataIndex;
import org.egothor.kernel.query.execution.ExecutionFieldLengths;
import org.egothor.kernel.query.execution.ExecutionPostingCursor;

/**
 * Encoded resident posting index used by the resident facade and white-box benchmarks.
 *
 * <p>This type is public only because the exported resident facade package lives outside this
 * non-exported internal package. It is not exported from the module and is not a supported
 * downstream API.</p>
 */
public final class ResidentEncodedPostingIndex {

    private static final int[] EMPTY = {};
    private static final long LOW_MASK = 0xffff_ffffL;
    private static final int INLINE_POSITION_OFFSET_MARKER = -2;
    private static final long NO_TERM_BINDING = -1L;
    private static final int SORTED_METADATA_BINDING_BUCKET = -1;
    private static final String COMPACT_RESIDENT_STORAGE_INTERPRETATION = "compact-resident-logical-page";
    private static final String ALIGNED_STORAGE_INTERPRETATION = "unsupported/deferred for alpha";
    private static final int G5_PRIMARY_MINIMUM_PAGE_TARGET_BYTES =
            ResidentG5LogicalPagePlan.STRUCTURAL_METADATA_BYTES + 1;

    private final int pageTargetBytes;
    private final int maxDoc;
    private final int[] fieldIds;
    private final long[] termHashHighs;
    private final long[] termHashLows;
    private final int[] firstSliceIndexes;
    private final int[] sliceCounts;
    private final int[] postingCounts;
    private final int[] evidenceStarts;
    private final int[] evidenceLocalDocIds;
    private final int[] evidenceFrequencies;
    private final ResidentPositionMarkers evidencePositionRecordOffsets;
    private final ResidentPostingSliceDirectory slices;
    private final byte[] payload;
    private final int[] physicalPageStarts;
    private final int[] physicalPageUsedBytes;
    private final ResidentLayoutExplanation explanation;
    private final ResidentDocumentIdentityIndex identityIndex;
    private final ResidentDocumentMetadataIndex metadataIndex;
    private final ResidentCanonicalTermEvidence canonicalTermEvidence;
    private final ResidentFieldLengthEvidence fieldLengthEvidence;
    private final ResidentSealedPositionalEvidence positionalEvidence;
    private final G5DescriptorPages g5DescriptorPages;
    private final boolean g5PrimaryLayout;
    private final ResidentPostingSkipDirectory skipDirectory;
    private final ResidentFieldTermKeyFullHashLookup fieldTermKeyFullHashLookup;
    private final FullHashLookupResourceOwner fieldTermKeyFullHashLookupResourceOwner;
    private final boolean fieldTermKeyFullHashLookupRecordMetadataTrusted;
    private final AtomicBoolean fieldTermKeyFullHashLookupDisabled;
    private final ResidentFieldTermKeyLookupAccelerator fieldTermKeyLookupAccelerator;

    /**
     * Creates a validated encoded posting index representation.
     *
     * <p>All arrays and payload slices passed to this constructor are owned by this instance after
     * defensive copying or trusted publication; callers must treat the index as immutable.</p>
     *
     * @param pageTargetBytes logical page target used for frame packing
     * @param maxDoc local document count in the owner barrel
     * @param fieldIds sorted field identifiers by term order
     * @param termHashHighs high 64 bits of stable term hashes
     * @param termHashLows low 64 bits of stable term hashes
     * @param firstSliceIndexes first slice index per term
     * @param sliceCounts slice count per term
     * @param postingCounts posting count per term
     * @param evidenceStarts start offsets per term in concatenated primitive posting evidence
     * @param evidenceLocalDocIds validated primitive local document ids
     * @param evidenceFrequencies validated primitive occurrence counts
     * @param slices immutable slice directory
     * @param payload packed posting payload bytes
     * @param physicalPageStarts physical page start offsets
     * @param physicalPageUsedBytes used bytes per physical page
     * @param explanation immutable planner explanation for this index
     * @param identityIndex authoritative barrel-local identity metadata
     * @param metadataIndex authoritative barrel-local result metadata
     * @param canonicalTermEvidence canonical term evidence retained for future lazy lexicon rebuild
     * @param fieldLengthEvidence authoritative barrel-local field-length evidence
     * @param positionalEvidence grouped RAM positional evidence for positional-capable fields
     */
    private ResidentEncodedPostingIndex(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstSliceIndexes,
            final int[] sliceCounts,
            final int[] postingCounts,
            final int[] evidenceStarts,
            final int[] evidenceLocalDocIds,
            final int[] evidenceFrequencies,
            final ResidentPositionMarkers evidencePositionRecordOffsets,
            final ResidentPostingSliceDirectory slices,
            final byte[] payload,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final ResidentLayoutExplanation explanation,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentDocumentMetadataIndex metadataIndex,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentFieldLengthEvidence fieldLengthEvidence,
            final ResidentSealedPositionalEvidence positionalEvidence,
            final G5DescriptorPages g5DescriptorPages,
            final boolean g5PrimaryLayout,
            final ResidentPostingSkipDirectory skipDirectory) {
        this(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                firstSliceIndexes,
                sliceCounts,
                postingCounts,
                evidenceStarts,
                evidenceLocalDocIds,
                evidenceFrequencies,
                evidencePositionRecordOffsets,
                slices,
                payload,
                physicalPageStarts,
                physicalPageUsedBytes,
                explanation,
                identityIndex,
                metadataIndex,
                canonicalTermEvidence,
                fieldLengthEvidence,
                positionalEvidence,
                g5DescriptorPages,
                g5PrimaryLayout,
                skipDirectory,
                ResidentFieldTermKeyLookupPolicy.DEFAULT,
                null);
    }

    private ResidentEncodedPostingIndex(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstSliceIndexes,
            final int[] sliceCounts,
            final int[] postingCounts,
            final int[] evidenceStarts,
            final int[] evidenceLocalDocIds,
            final int[] evidenceFrequencies,
            final ResidentPositionMarkers evidencePositionRecordOffsets,
            final ResidentPostingSliceDirectory slices,
            final byte[] payload,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final ResidentLayoutExplanation explanation,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentDocumentMetadataIndex metadataIndex,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentFieldLengthEvidence fieldLengthEvidence,
            final ResidentSealedPositionalEvidence positionalEvidence,
            final G5DescriptorPages g5DescriptorPages,
            final boolean g5PrimaryLayout,
            final ResidentPostingSkipDirectory skipDirectory,
            final ResidentFieldTermKeyLookupPolicy fieldTermKeyLookupPolicy,
            final ResidentFieldTermKeyLookupAccelerator fieldTermKeyLookupAccelerator) {
        this(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                firstSliceIndexes,
                sliceCounts,
                postingCounts,
                evidenceStarts,
                evidenceLocalDocIds,
                evidenceFrequencies,
                evidencePositionRecordOffsets,
                slices,
                payload,
                physicalPageStarts,
                physicalPageUsedBytes,
                explanation,
                identityIndex,
                metadataIndex,
                canonicalTermEvidence,
                fieldLengthEvidence,
                positionalEvidence,
                g5DescriptorPages,
                g5PrimaryLayout,
                skipDirectory,
                fieldTermKeyLookupPolicy,
                fieldTermKeyLookupAccelerator,
                null);
    }

    private ResidentEncodedPostingIndex(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstSliceIndexes,
            final int[] sliceCounts,
            final int[] postingCounts,
            final int[] evidenceStarts,
            final int[] evidenceLocalDocIds,
            final int[] evidenceFrequencies,
            final ResidentPositionMarkers evidencePositionRecordOffsets,
            final ResidentPostingSliceDirectory slices,
            final byte[] payload,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final ResidentLayoutExplanation explanation,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentDocumentMetadataIndex metadataIndex,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentFieldLengthEvidence fieldLengthEvidence,
            final ResidentSealedPositionalEvidence positionalEvidence,
            final G5DescriptorPages g5DescriptorPages,
            final boolean g5PrimaryLayout,
            final ResidentPostingSkipDirectory skipDirectory,
            final ResidentFieldTermKeyLookupPolicy fieldTermKeyLookupPolicy,
            final ResidentFieldTermKeyLookupAccelerator fieldTermKeyLookupAccelerator,
            final ResidentFieldTermKeyFullHashLookup fieldTermKeyFullHashLookup) {
        this(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                firstSliceIndexes,
                sliceCounts,
                postingCounts,
                evidenceStarts,
                evidenceLocalDocIds,
                evidenceFrequencies,
                evidencePositionRecordOffsets,
                slices,
                payload,
                physicalPageStarts,
                physicalPageUsedBytes,
                explanation,
                identityIndex,
                metadataIndex,
                canonicalTermEvidence,
                fieldLengthEvidence,
                positionalEvidence,
                g5DescriptorPages,
                g5PrimaryLayout,
                skipDirectory,
                fieldTermKeyLookupPolicy,
                fieldTermKeyLookupAccelerator,
                fieldTermKeyFullHashLookup,
                fieldTermKeyFullHashLookup == null ? null : new FullHashLookupResourceOwner(fieldTermKeyFullHashLookup));
    }

    private ResidentEncodedPostingIndex(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstSliceIndexes,
            final int[] sliceCounts,
            final int[] postingCounts,
            final int[] evidenceStarts,
            final int[] evidenceLocalDocIds,
            final int[] evidenceFrequencies,
            final ResidentPositionMarkers evidencePositionRecordOffsets,
            final ResidentPostingSliceDirectory slices,
            final byte[] payload,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final ResidentLayoutExplanation explanation,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentDocumentMetadataIndex metadataIndex,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentFieldLengthEvidence fieldLengthEvidence,
            final ResidentSealedPositionalEvidence positionalEvidence,
            final G5DescriptorPages g5DescriptorPages,
            final boolean g5PrimaryLayout,
            final ResidentPostingSkipDirectory skipDirectory,
            final ResidentFieldTermKeyLookupPolicy fieldTermKeyLookupPolicy,
            final ResidentFieldTermKeyLookupAccelerator fieldTermKeyLookupAccelerator,
            final ResidentFieldTermKeyFullHashLookup fieldTermKeyFullHashLookup,
            final FullHashLookupResourceOwner fieldTermKeyFullHashLookupResourceOwner) {
        this(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                firstSliceIndexes,
                sliceCounts,
                postingCounts,
                evidenceStarts,
                evidenceLocalDocIds,
                evidenceFrequencies,
                evidencePositionRecordOffsets,
                slices,
                payload,
                physicalPageStarts,
                physicalPageUsedBytes,
                explanation,
                identityIndex,
                metadataIndex,
                canonicalTermEvidence,
                fieldLengthEvidence,
                positionalEvidence,
                g5DescriptorPages,
                g5PrimaryLayout,
                skipDirectory,
                fieldTermKeyLookupPolicy,
                fieldTermKeyLookupAccelerator,
                fieldTermKeyFullHashLookup,
                fieldTermKeyFullHashLookupResourceOwner,
                true,
                true);
    }

    private ResidentEncodedPostingIndex(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstSliceIndexes,
            final int[] sliceCounts,
            final int[] postingCounts,
            final int[] evidenceStarts,
            final int[] evidenceLocalDocIds,
            final int[] evidenceFrequencies,
            final ResidentPositionMarkers evidencePositionRecordOffsets,
            final ResidentPostingSliceDirectory slices,
            final byte[] payload,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final ResidentLayoutExplanation explanation,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentDocumentMetadataIndex metadataIndex,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentFieldLengthEvidence fieldLengthEvidence,
            final ResidentSealedPositionalEvidence positionalEvidence,
            final G5DescriptorPages g5DescriptorPages,
            final boolean g5PrimaryLayout,
            final ResidentPostingSkipDirectory skipDirectory,
            final ResidentFieldTermKeyLookupPolicy fieldTermKeyLookupPolicy,
            final ResidentFieldTermKeyLookupAccelerator fieldTermKeyLookupAccelerator,
            final ResidentFieldTermKeyFullHashLookup fieldTermKeyFullHashLookup,
            final FullHashLookupResourceOwner fieldTermKeyFullHashLookupResourceOwner,
            final boolean fieldTermKeyFullHashLookupRecordMetadataTrusted,
            final boolean validateFullHashLookup) {
        this.pageTargetBytes = pageTargetBytes;
        this.maxDoc = maxDoc;
        this.fieldIds = fieldIds;
        this.termHashHighs = termHashHighs;
        this.termHashLows = termHashLows;
        this.firstSliceIndexes = firstSliceIndexes;
        this.sliceCounts = sliceCounts;
        this.postingCounts = postingCounts;
        this.evidenceStarts = evidenceStarts;
        this.evidenceLocalDocIds = evidenceLocalDocIds;
        this.evidenceFrequencies = evidenceFrequencies;
        this.evidencePositionRecordOffsets = evidencePositionRecordOffsets;
        this.slices = slices;
        this.payload = payload;
        this.physicalPageStarts = physicalPageStarts;
        this.physicalPageUsedBytes = physicalPageUsedBytes;
        this.explanation = explanation;
        this.identityIndex = Objects.requireNonNull(identityIndex, "identityIndex");
        this.metadataIndex = Objects.requireNonNull(metadataIndex, "metadataIndex");
        this.canonicalTermEvidence = Objects.requireNonNull(canonicalTermEvidence, "canonicalTermEvidence");
        this.fieldLengthEvidence = Objects.requireNonNull(fieldLengthEvidence, "fieldLengthEvidence");
        this.positionalEvidence = Objects.requireNonNull(positionalEvidence, "positionalEvidence");
        this.g5DescriptorPages = g5DescriptorPages;
        this.g5PrimaryLayout = g5PrimaryLayout;
        this.skipDirectory = skipDirectory == null ? ResidentPostingSkipDirectory.DISABLED : skipDirectory;
        this.fieldTermKeyFullHashLookup = fieldTermKeyFullHashLookup;
        this.fieldTermKeyFullHashLookupResourceOwner = fieldTermKeyFullHashLookupResourceOwner;
        this.fieldTermKeyFullHashLookupRecordMetadataTrusted =
                fieldTermKeyFullHashLookup != null && fieldTermKeyFullHashLookupRecordMetadataTrusted;
        this.fieldTermKeyFullHashLookupDisabled = new AtomicBoolean();
        if (this.fieldTermKeyFullHashLookup == null && this.fieldTermKeyFullHashLookupResourceOwner != null) {
            throw new IllegalArgumentException("Full-hash lookup resource owner requires a lookup view.");
        }
        if (this.fieldTermKeyFullHashLookup != null && this.fieldTermKeyFullHashLookupResourceOwner == null) {
            throw new IllegalArgumentException("Full-hash lookup view requires a resource owner.");
        }
        if (this.fieldTermKeyFullHashLookup != null && validateFullHashLookup) {
            validateFullHashLookup(this.fieldTermKeyFullHashLookup);
        } else if (this.fieldTermKeyFullHashLookup != null) {
            validateTrustedFullHashLookupForReopen(this.fieldTermKeyFullHashLookup);
        }
        if (this.fieldTermKeyFullHashLookup != null) {
            this.fieldTermKeyLookupAccelerator = null;
        } else if (fieldTermKeyLookupPolicy == null) {
            this.fieldTermKeyLookupAccelerator = fieldTermKeyLookupAccelerator;
        } else {
            this.fieldTermKeyLookupAccelerator = ResidentFieldTermKeyLookupAccelerator.buildOrNull(
                    fieldTermKeyLookupPolicy,
                    this.fieldIds,
                    this.termHashHighs,
                    this.termHashLows);
        }
        if (this.identityIndex.maxDoc() != maxDoc) {
            throw new IllegalArgumentException("identityIndex maxDoc must match maxDoc.");
        }
        if (this.metadataIndex.maxDoc() != maxDoc) {
            throw new IllegalArgumentException("metadataIndex maxDoc must match maxDoc.");
        }
        if (this.positionalEvidence.maxDoc() != maxDoc) {
            throw new IllegalArgumentException("positionalEvidence maxDoc must match maxDoc.");
        }
        if (this.fieldLengthEvidence.maxDoc() != maxDoc) {
            throw new IllegalArgumentException("fieldLengthEvidence maxDoc must match maxDoc.");
        }
        validateCanonicalTermEvidence(this.canonicalTermEvidence);
        validatePositionalEvidence(this.positionalEvidence);
    }

    /**
     * Builds an encoded resident posting index using the default compact logical page target.
     *
     * @param barrel immutable resident barrel to encode
     * @return encoded resident posting index
     * @throws NullPointerException if {@code barrel} is {@code null}
     */
    public static ResidentEncodedPostingIndex build(final ResidentBarrel barrel) {
        return build(barrel, ResidentMinimalPostingLayoutPlanner.DEFAULT_PAGE_TARGET_BYTES);
    }

    /**
     * Builds an encoded resident posting index using schema-selected positional fields and the
     * default compact logical page target.
     *
     * <p>Only fields that explicitly declare {@code POSITIONAL_SEARCH} in {@code schemaSnapshot}
     * preserve RAM positional evidence. Fields that declare only exact, prefix, or non-positional
     * full-text capabilities follow the existing non-positional route.</p>
     *
     * @param barrel immutable resident barrel to encode
     * @param schemaSnapshot schema snapshot used to select positional-capable fields
     * @return encoded resident posting index
     * @throws NullPointerException if {@code barrel} or {@code schemaSnapshot} is {@code null}
     * @throws IllegalArgumentException if positional evidence is required but absent or inconsistent
     */
    public static ResidentEncodedPostingIndex build(final ResidentBarrel barrel, final SchemaSnapshot schemaSnapshot) {
        return build(
                barrel,
                ResidentMinimalPostingLayoutPlanner.DEFAULT_PAGE_TARGET_BYTES,
                ResidentPositionalFieldSet.fromSchema(schemaSnapshot),
                measuredDocumentFieldIds(schemaSnapshot),
                !schemaSnapshot.fields().isEmpty());
    }

    /**
     * Builds an encoded resident posting index using an explicit compact logical page target.
     *
     * @param barrel immutable resident barrel to encode
     * @param pageTargetBytes positive compact resident page target accepted by the resident layout
     *        planner
     * @return encoded resident posting index
     * @throws NullPointerException if {@code barrel} is {@code null}
     * @throws IllegalArgumentException if {@code pageTargetBytes} is outside the supported range
     */
    public static ResidentEncodedPostingIndex build(final ResidentBarrel barrel, final int pageTargetBytes) {
        return build(barrel, pageTargetBytes, ResidentPositionalFieldSet.EMPTY);
    }

    /**
     * Builds an encoded resident posting index using schema-selected positional fields and an
     * explicit compact logical page target.
     *
     * @param barrel immutable resident barrel to encode
     * @param pageTargetBytes positive compact resident page target accepted by the resident layout
     *        planner
     * @param schemaSnapshot schema snapshot used to select positional-capable fields
     * @return encoded resident posting index
     * @throws NullPointerException if {@code barrel} or {@code schemaSnapshot} is {@code null}
     * @throws IllegalArgumentException if {@code pageTargetBytes} is outside the supported range or
     *         positional evidence is required but absent or inconsistent
     */
    public static ResidentEncodedPostingIndex build(
            final ResidentBarrel barrel,
            final int pageTargetBytes,
            final SchemaSnapshot schemaSnapshot) {
        return build(
                barrel,
                pageTargetBytes,
                ResidentPositionalFieldSet.fromSchema(schemaSnapshot),
                measuredDocumentFieldIds(schemaSnapshot),
                !schemaSnapshot.fields().isEmpty());
    }

    static ResidentEncodedPostingIndex build(
            final ResidentBarrel barrel,
            final int pageTargetBytes,
            final ResidentPositionalFieldSet positionalFields) {
        Objects.requireNonNull(barrel, "barrel");
        Objects.requireNonNull(positionalFields, "positionalFields");
        return build(barrel, pageTargetBytes, positionalFields, new int[0], false);
    }

    private static ResidentEncodedPostingIndex build(
            final ResidentBarrel barrel,
            final int pageTargetBytes,
            final ResidentPositionalFieldSet positionalFields,
            final int[] fieldLengthIds,
            final boolean schemaFieldLengths) {
        Objects.requireNonNull(barrel, "barrel");
        Objects.requireNonNull(positionalFields, "positionalFields");
        Objects.requireNonNull(fieldLengthIds, "fieldLengthIds");
        final int validatedPageTargetBytes = ResidentMinimalPostingLayoutPlanner.validatePageTargetBytes(pageTargetBytes);
        final int termCount = barrel.uniqueTermCount();
        final int maxDoc = barrel.localDocumentCount();
        final int[] sortedOldOrdinals = sortedTermOrdinals(barrel);
        final int[] oldToSortedOrdinals = oldToSortedOrdinals(sortedOldOrdinals);
        final int[] fieldIds = new int[termCount];
        final long[] highs = new long[termCount];
        final long[] lows = new long[termCount];
        for (int sortedIndex = 0; sortedIndex < termCount; sortedIndex++) {
            final int oldOrdinal = sortedOldOrdinals[sortedIndex];
            fieldIds[sortedIndex] = barrel.termFieldIdAt(oldOrdinal);
            highs[sortedIndex] = barrel.termHashHighAt(oldOrdinal);
            lows[sortedIndex] = barrel.termHashLowAt(oldOrdinal);
        }
        final AggregatedPostings rawAggregated = aggregatePostings(barrel, oldToSortedOrdinals, termCount);
        final ResidentSealedPositionalEvidence positionalEvidence = ResidentMutablePositionalEvidence.fromBarrel(
                barrel,
                positionalFields);
        final AggregatedPostings aggregated = positionalFields.isEmpty()
                ? rawAggregated
                : positionalEvidence.applyPositionCounts(rawAggregated, fieldIds, highs, lows, positionalFields);
        final EncodedLayout encodedLayout = encodeLayout(
                validatedPageTargetBytes,
                maxDoc,
                aggregated.starts,
                aggregated.localDocIds,
                aggregated.frequencies);
        final ResidentPostingLayoutPlan plan = ResidentMinimalPostingLayoutPlanner.plan(
                validatedPageTargetBytes,
                termCount,
                encodedLayout.slices.sliceCount(),
                encodedLayout.physicalPageStarts.length,
                encodedLayout.payload.length);
        return new ResidentEncodedPostingIndex(
                validatedPageTargetBytes,
                maxDoc,
                fieldIds,
                highs,
                lows,
                encodedLayout.firstSliceIndexes,
                encodedLayout.sliceCounts,
                aggregated.postingCounts,
                aggregated.starts,
                EMPTY,
                EMPTY,
                ResidentPositionMarkers.NONE,
                encodedLayout.slices,
                encodedLayout.payload,
                encodedLayout.physicalPageStarts,
                encodedLayout.physicalPageUsedBytes,
                plan.explanation(),
                ResidentDocumentIdentityIndex.fromBarrel(barrel),
                ResidentDocumentMetadataIndex.fromBarrel(barrel),
                ResidentCanonicalTermEvidence.fromBarrel(barrel),
                schemaFieldLengths
                        ? ResidentFieldLengthEvidence.fromBarrelFields(barrel, fieldLengthIds)
                        : ResidentFieldLengthEvidence.fromBarrel(barrel),
                positionalEvidence,
                null,
                false,
                ResidentPostingSkipDirectory.DISABLED);
    }

    private static int[] measuredDocumentFieldIds(final SchemaSnapshot schemaSnapshot) {
        Objects.requireNonNull(schemaSnapshot, "schemaSnapshot");
        int measuredCount = 0;
        for (final FieldDefinition field : schemaSnapshot.fields()) {
            if (field.statisticsProfile().profileId() == FieldStatisticsProfileId.MEASURED_INT32_FIELD_LENGTH) {
                measuredCount++;
            }
        }
        final int[] fieldIds = new int[measuredCount];
        int outputIndex = 0;
        for (int index = 0; index < schemaSnapshot.fields().size(); index++) {
            final FieldDefinition field = schemaSnapshot.fields().get(index);
            if (field.statisticsProfile().profileId() == FieldStatisticsProfileId.MEASURED_INT32_FIELD_LENGTH) {
                fieldIds[outputIndex] = field.fieldId().value();
                outputIndex++;
            }
        }
        return fieldIds;
    }

    /**
     * Opens a cursor over the encoded posting list for the supplied key.
     *
     * @param key structural field-term key to look up
     * @return posting cursor, or an empty cursor when the key is absent
     * @throws NullPointerException if {@code key} is {@code null}
     */
    public PostingCursor cursor(final FieldTermKey key) {
        Objects.requireNonNull(key, "key");
        final long binding = lookupTermBinding(key.fieldId(), key.termHashHigh(), key.termHashLow());
        if (binding == NO_TERM_BINDING || postingCountForBinding(binding) == 0) {
            return PostingCursor.empty();
        }
        final int termIndex = termIndexFromBinding(binding);
        if (this.g5PrimaryLayout) {
            if (compactG5Evidence()) {
                return newG5Cursor(termIndex, firstSliceIndexForBinding(binding),
                        sliceCountForBinding(binding), SkipUsagePolicy.ENABLED_AUTO);
            }
            return new ResidentArrayPostingCursor(
                    this.evidenceLocalDocIds,
                    this.evidenceFrequencies,
                    this.evidenceStarts[termIndex],
                    postingCountForBinding(binding));
        }
        return new ResidentEncodedPostingCursor(
                this.payload,
                this.slices,
                firstSliceIndexForBinding(binding),
                sliceCountForBinding(binding));
    }

    /**
     * Opens a cursor over the encoded posting list for a primitive structural field-term key.
     *
     * <p>This method is public only for sibling packages inside the non-exported resident module.
     * It uses the same numeric dictionary lookup as {@link #cursor(FieldTermKey)} without
     * allocating a {@link FieldTermKey} value for each expanded prefix term.</p>
     *
     * @param fieldId non-negative schema field identifier
     * @param termHashHigh high 64 bits of the deterministic term hash
     * @param termHashLow low 64 bits of the deterministic term hash
     * @return posting cursor, or an empty cursor when the key is absent
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public PostingCursor cursor(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        final long binding = lookupTermBinding(fieldId, termHashHigh, termHashLow);
        if (binding == NO_TERM_BINDING || postingCountForBinding(binding) == 0) {
            return PostingCursor.empty();
        }
        final int termIndex = termIndexFromBinding(binding);
        if (this.g5PrimaryLayout) {
            if (compactG5Evidence()) {
                return newG5Cursor(termIndex, firstSliceIndexForBinding(binding),
                        sliceCountForBinding(binding), SkipUsagePolicy.ENABLED_AUTO);
            }
            return new ResidentArrayPostingCursor(
                    this.evidenceLocalDocIds,
                    this.evidenceFrequencies,
                    this.evidenceStarts[termIndex],
                    postingCountForBinding(binding));
        }
        return new ResidentEncodedPostingCursor(
                this.payload,
                this.slices,
                firstSliceIndexForBinding(binding),
                sliceCountForBinding(binding));
    }

    /**
     * Opens a primitive execution cursor over an exact posting list.
     *
     * <p>This method supports the provisional Gamma G7 query-execution port without allocating a
     * structural key object or exposing resident implementation state. The containing package is not
     * exported as a supported public API.</p>
     *
     * @param fieldId non-negative schema field identifier
     * @param termHashHigh high 64 bits of the deterministic term hash
     * @param termHashLow low 64 bits of the deterministic term hash
     * @return execution cursor, or an exhausted cursor when the key is absent
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public ExecutionPostingCursor executionCursor(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        final long binding = lookupTermBinding(fieldId, termHashHigh, termHashLow);
        if (binding == NO_TERM_BINDING || postingCountForBinding(binding) == 0) {
            return ResidentExecutionPostingCursor.empty();
        }
        final int termIndex = termIndexFromBinding(binding);
        if (this.g5PrimaryLayout) {
            if (compactG5Evidence()) {
                return executionCursorForBoundTerm(
                        termIndex,
                        postingCountForBinding(binding),
                        firstSliceIndexForBinding(binding),
                        sliceCountForBinding(binding),
                        SkipUsagePolicy.ENABLED_AUTO);
            }
            return ResidentExecutionPostingCursor.overArrays(
                    this.evidenceLocalDocIds,
                    this.evidenceFrequencies,
                    this.evidenceStarts[termIndex],
                    postingCountForBinding(binding));
        }
        return ResidentExecutionPostingCursor.overEncodedSlices(
                this.payload,
                this.slices,
                firstSliceIndexForBinding(binding),
                sliceCountForBinding(binding));
    }

    /**
     * Binds a primitive field-term key to one resident term-table entry.
     *
     * @param fieldId non-negative schema field identifier
     * @param termHashHigh high 64 bits of the deterministic term hash
     * @param termHashLow low 64 bits of the deterministic term hash
     * @return resident bound term entry
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public ResidentBoundTermEntry bindTermEntry(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        return bindTermEntry(fieldId, termHashHigh, termHashLow, SkipUsagePolicy.ENABLED_AUTO);
    }

    /**
     * Binds a primitive field-term key with a query-time skip traversal policy.
     *
     * @param fieldId non-negative schema field identifier
     * @param termHashHigh high 64 bits of the deterministic term hash
     * @param termHashLow low 64 bits of the deterministic term hash
     * @param skipUsagePolicy query-time skip traversal policy
     * @return resident bound term entry
     */
    public ResidentBoundTermEntry bindTermEntry(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final SkipUsagePolicy skipUsagePolicy) {
        Objects.requireNonNull(skipUsagePolicy, "skipUsagePolicy");
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        final long binding = lookupTermBinding(fieldId, termHashHigh, termHashLow);
        if (binding == NO_TERM_BINDING || postingCountForBinding(binding) == 0) {
            return ResidentBoundTermEntry.absent(this, fieldId, termHashHigh, termHashLow, skipUsagePolicy);
        }
        return new ResidentBoundTermEntry(
                this,
                fieldId,
                termHashHigh,
                termHashLow,
                termIndexFromBinding(binding),
                postingCountForBinding(binding),
                firstSliceIndexForBinding(binding),
                sliceCountForBinding(binding),
                bucketFromBinding(binding) >= 0,
                skipUsagePolicy);
    }

    /**
     * Creates a reusable resident posting cursor bound to this index's immutable payload storage.
     *
     * <p>This method is public only for sibling packages inside the non-exported resident module.
     * Prefix execution uses one reusable cursor per searched barrel to avoid allocating a cursor
     * object for each expanded term.</p>
     *
     * @return reusable cursor initially positioned at exhaustion
     */
    public PostingCursor reusableCursor() {
        if (this.g5PrimaryLayout) {
            if (compactG5Evidence()) {
                return newG5Cursor(0, 0, 0, SkipUsagePolicy.ENABLED_AUTO);
            }
            return new ResidentArrayPostingCursor(this.evidenceLocalDocIds, this.evidenceFrequencies);
        }
        return new ResidentEncodedPostingCursor(this.payload, this.slices);
    }

    /**
     * Resets a reusable cursor to the encoded posting list for a primitive field-term key.
     *
     * @param cursor reusable cursor created by {@link #reusableCursor()}
     * @param fieldId non-negative schema field identifier
     * @param termHashHigh high 64 bits of the deterministic term hash
     * @param termHashLow low 64 bits of the deterministic term hash
     * @return {@code true} when the key has a non-empty posting list; {@code false} for misses
     * @throws NullPointerException if {@code cursor} is {@code null}
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public boolean resetCursor(
            final PostingCursor cursor,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        Objects.requireNonNull(cursor, "cursor");
        if (!(cursor instanceof ResidentReusablePostingCursor reusableCursor)) {
            throw new IllegalArgumentException("Reusable cursor was not created by this resident posting package.");
        }
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        final long binding = lookupTermBinding(fieldId, termHashHigh, termHashLow);
        if (binding == NO_TERM_BINDING || postingCountForBinding(binding) == 0) {
            resetReusableCursorToExhausted(reusableCursor);
            return false;
        }
        resetReusableCursor(reusableCursor, binding);
        return true;
    }

    ExecutionPostingCursor executionCursorAtTermIndex(final int termIndex) {
        return executionCursorAtTermIndex(termIndex, SkipUsagePolicy.ENABLED_AUTO);
    }

    ExecutionPostingCursor executionCursorAtTermIndex(final int termIndex, final SkipUsagePolicy skipUsagePolicy) {
        checkTermIndex(termIndex);
        return executionCursorForBoundTerm(
                termIndex,
                this.postingCounts[termIndex],
                this.firstSliceIndexes[termIndex],
                this.sliceCounts[termIndex],
                skipUsagePolicy);
    }

    ExecutionPostingCursor executionCursorForBoundTerm(
            final int termIndex,
            final int postingCount,
            final int firstSliceIndex,
            final int sliceCount,
            final SkipUsagePolicy skipUsagePolicy) {
        Objects.requireNonNull(skipUsagePolicy, "skipUsagePolicy");
        checkTermIndex(termIndex);
        if (postingCount < 0) {
            throw new IllegalArgumentException("postingCount must be non-negative: " + postingCount);
        }
        if (postingCount == 0) {
            return ResidentExecutionPostingCursor.empty();
        }
        checkBoundPostingSpan(firstSliceIndex, sliceCount);
        if (this.g5PrimaryLayout
                && (compactG5Evidence()
                        || (skipUsagePolicy == SkipUsagePolicy.ENABLED_AUTO && this.skipDirectory.enabled()))
                && this.g5DescriptorPages.docLaneOffsets.length == this.g5DescriptorPages.payloadOffsets.length) {
            return newG5Cursor(termIndex, firstSliceIndex, sliceCount, skipUsagePolicy);
        } else if (this.g5PrimaryLayout) {
            return ResidentExecutionPostingCursor.overArrays(
                    this.evidenceLocalDocIds,
                    this.evidenceFrequencies,
                    this.evidenceStarts[termIndex],
                    postingCount);
        }
        return ResidentExecutionPostingCursor.overEncodedSlices(
                this.payload,
                this.slices,
                firstSliceIndex,
                sliceCount);
    }

    boolean compactG5Evidence() {
        return this.g5PrimaryLayout
                && this.evidenceLocalDocIds.length == 0
                && this.evidenceStarts[this.evidenceStarts.length - 1] > 0;
    }

    ResidentG5SkipExecutionPostingCursor compactPositionCursor() {
        if (!compactG5Evidence()) {
            throw new IllegalStateException("Index does not use compact G5 posting evidence.");
        }
        return newG5Cursor(0, 0, 0, SkipUsagePolicy.DISABLED, true);
    }

    boolean positionCompactCursor(
            final ResidentG5SkipExecutionPostingCursor cursor,
            final int termIndex,
            final int localDocId) {
        if (termIndex < 0 || this.postingCounts[termIndex] == 0) {
            return false;
        }
        return cursor.positionForEvidence(termIndex, this.firstSliceIndexes[termIndex], this.sliceCounts[termIndex], localDocId);
    }

    int inlinePositionOffsetFromMarker(final int marker) {
        if (marker >= -1) {
            return -1;
        }
        return Math.subtractExact(INLINE_POSITION_OFFSET_MARKER, marker);
    }

    private ResidentG5SkipExecutionPostingCursor newG5Cursor(
            final int termIndex,
            final int firstPageIndex,
            final int pageCount,
            final SkipUsagePolicy skipUsagePolicy) {
        return newG5Cursor(termIndex, firstPageIndex, pageCount, skipUsagePolicy, false);
    }

    private ResidentG5SkipExecutionPostingCursor newG5Cursor(
            final int termIndex,
            final int firstPageIndex,
            final int pageCount,
            final SkipUsagePolicy skipUsagePolicy,
            final boolean decodePositions) {
        final int normalizedFirstPageIndex = pageCount == 0 ? 0 : firstPageIndex;
        return new ResidentG5SkipExecutionPostingCursor(
                this.payload,
                this.g5DescriptorPages.payloadOffsets,
                this.g5DescriptorPages.postingCounts,
                this.g5DescriptorPages.firstLocalDocIds,
                this.g5DescriptorPages.lastLocalDocIds,
                this.g5DescriptorPages.docIdCodecIds,
                this.g5DescriptorPages.docLaneOffsets,
                this.g5DescriptorPages.docLaneLengths,
                this.g5DescriptorPages.valueLaneOffsets,
                this.g5DescriptorPages.valueLaneLengths,
                this.g5DescriptorPages.positionModes,
                this.g5DescriptorPages.positionLaneOffsets,
                this.g5DescriptorPages.positionLaneLengths,
                this.g5DescriptorPages.evidenceStarts,
                skipUsagePolicy == SkipUsagePolicy.ENABLED_AUTO
                        ? this.skipDirectory : ResidentPostingSkipDirectory.DISABLED,
                termIndex,
                normalizedFirstPageIndex,
                pageCount,
                decodePositions);
    }

    private int[] copyCompactPositionMarkers() {
        final int[] copy = new int[this.evidenceStarts[this.evidenceStarts.length - 1]];
        final ResidentG5SkipExecutionPostingCursor cursor = newG5Cursor(0, 0, 0, SkipUsagePolicy.DISABLED, true);
        for (int termIndex = 0; termIndex < this.fieldIds.length; termIndex++) {
            cursor.reset(termIndex,
                    this.sliceCounts[termIndex] == 0 ? 0 : this.firstSliceIndexes[termIndex],
                    this.sliceCounts[termIndex]);
            while (cursor.next() != ResidentG5SkipExecutionPostingCursor.NO_MORE_DOCS) {
                final int index = cursor.evidenceIndex();
                copy[index] = cursor.positionMarker();
            }
        }
        return copy;
    }

    private ResidentG5SkipExecutionPostingCursor compactCursorAtEvidenceIndex(final int evidenceIndex) {
        int low = 0;
        int high = this.g5DescriptorPages.postingCounts.length;
        while (low < high) {
            final int middle = low + ((high - low) >>> 1);
            if (this.g5DescriptorPages.evidenceStarts[middle + 1] <= evidenceIndex) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        final int pageIndex = low;
        final ResidentG5SkipExecutionPostingCursor cursor = newG5Cursor(
                0, pageIndex, 1, SkipUsagePolicy.DISABLED, true);
        final int ordinal = evidenceIndex - this.g5DescriptorPages.evidenceStarts[pageIndex];
        for (int postingIndex = 0; postingIndex <= ordinal; postingIndex++) {
            if (cursor.next() == ResidentG5SkipExecutionPostingCursor.NO_MORE_DOCS) {
                throw new IllegalStateException("Validated G5 page ended before its posting count.");
            }
        }
        return cursor;
    }

    private boolean hasCompactPositionReferenceForTerm(
            final int termIndex,
            final ResidentLocalDocIdRemapping remapping,
            final boolean externalOnly) {
        final ResidentG5SkipExecutionPostingCursor cursor = newG5Cursor(
                termIndex, this.firstSliceIndexes[termIndex], this.sliceCounts[termIndex],
                SkipUsagePolicy.DISABLED, true);
        while (true) {
            final int localDocId = cursor.next();
            if (localDocId == ResidentG5SkipExecutionPostingCursor.NO_MORE_DOCS) {
                break;
            }
            final int marker = cursor.positionMarker();
            if ((externalOnly ? marker >= 0 : marker != -1)
                    && (remapping == null
                            || remapping.mappedLocalDocId(localDocId) != ResidentLocalDocIdRemapping.DELETED)) {
                return true;
            }
        }
        return false;
    }

    ExecutionPostingCursor emptyExecutionCursor() {
        return ResidentExecutionPostingCursor.empty();
    }

    void resetCursorToTermIndex(final PostingCursor cursor, final int termIndex) {
        Objects.requireNonNull(cursor, "cursor");
        if (!(cursor instanceof ResidentReusablePostingCursor reusableCursor)) {
            throw new IllegalArgumentException("Reusable cursor was not created by this resident posting package.");
        }
        checkTermIndex(termIndex);
        resetReusableCursor(reusableCursor, termIndex);
    }

    void resetCursorToBoundTerm(
            final PostingCursor cursor,
            final int termIndex,
            final int postingCount,
            final int firstSliceIndex,
            final int sliceCount) {
        Objects.requireNonNull(cursor, "cursor");
        if (!(cursor instanceof ResidentReusablePostingCursor reusableCursor)) {
            throw new IllegalArgumentException("Reusable cursor was not created by this resident posting package.");
        }
        checkTermIndex(termIndex);
        if (postingCount < 0) {
            throw new IllegalArgumentException("postingCount must be non-negative: " + postingCount);
        }
        if (postingCount == 0) {
            resetReusableCursorToExhausted(reusableCursor);
            return;
        }
        checkBoundPostingSpan(firstSliceIndex, sliceCount);
        resetReusableCursor(reusableCursor, termIndex, postingCount, firstSliceIndex, sliceCount);
    }

    void resetReusableCursorToExhausted(final PostingCursor cursor) {
        Objects.requireNonNull(cursor, "cursor");
        if (!(cursor instanceof ResidentReusablePostingCursor reusableCursor)) {
            throw new IllegalArgumentException("Reusable cursor was not created by this resident posting package.");
        }
        resetReusableCursorToExhausted(reusableCursor);
    }

    ResidentEncodedPostingEvidenceCursor evidenceCursor() {
        if (!this.g5PrimaryLayout) {
            return new ResidentEncodedPostingEvidenceCursor(this.fieldIds, this.termHashHighs, this.termHashLows,
                    this.postingCounts, this.payload, this.slices, this.firstSliceIndexes, this.sliceCounts);
        }
        if (compactG5Evidence()) {
            return new ResidentEncodedPostingEvidenceCursor(
                    this.fieldIds,
                    this.termHashHighs,
                    this.termHashLows,
                    this.postingCounts,
                    this.firstSliceIndexes,
                    this.sliceCounts,
                    newG5Cursor(0, 0, 0, SkipUsagePolicy.DISABLED, true));
        }
        return new ResidentEncodedPostingEvidenceCursor(
                this.fieldIds,
                this.termHashHighs,
                this.termHashLows,
                this.postingCounts,
                this.evidenceStarts,
                this.evidenceLocalDocIds,
                this.evidenceFrequencies,
                this.evidencePositionRecordOffsets);
    }

    ResidentSealedPositionalEvidence positionalEvidence() {
        return this.positionalEvidence;
    }

    /**
     * Returns whether this resident index owns sealed RAM positional evidence.
     *
     * <p>This method is exposed only for resident-internal adapters across package boundaries. The
     * containing package is not exported as a supported public API.</p>
     *
     * @return {@code true} when at least one RAM positional posting group is present
     */
    public boolean hasPositionalEvidence() {
        return this.positionalEvidence.hasPositions();
    }

    /**
     * Returns whether this index contains G5 {@code POSITION_EXTERNAL} references decoded from the
     * primary posting layout.
     *
     * @return {@code true} when at least one posting has an external position-record offset
     */
    public boolean hasExternalPositionReferences() {
        if (compactG5Evidence()) {
            for (int termIndex = 0; termIndex < this.fieldIds.length; termIndex++) {
                if (hasCompactPositionReferenceForTerm(termIndex, null, true)) {
                    return true;
                }
            }
            return false;
        }
        return this.evidencePositionRecordOffsets.any(0, evidenceCount(), true, null, this.evidenceLocalDocIds);
    }

    /**
     * Creates a posting directory view over this encoded index.
     *
     * @return posting directory backed by this encoded index
     */
    public PostingDirectory postingDirectory() {
        return new ResidentPostingDirectory(this);
    }

    /**
     * Creates a defensive primitive snapshot for internal persistent barrel serialization.
     *
     * <p>This method is public only for sibling packages inside this non-exported module. It is
     * not part of the supported downstream API.</p>
     *
     * @return immutable encoded posting index snapshot
     */
    public ResidentEncodedPostingIndexSnapshot persistentSnapshot() {
        if (this.g5PrimaryLayout) {
            throw new IllegalStateException("G5 primary page/lane indexes do not expose compact persistent snapshots.");
        }
        final int sliceCount = this.slices.sliceCount();
        final int[] sliceTermIndexes = new int[sliceCount];
        final int[] slicePhysicalPageIndexes = new int[sliceCount];
        final int[] slicePayloadOffsets = new int[sliceCount];
        final int[] slicePageOffsets = new int[sliceCount];
        final int[] slicePayloadLengths = new int[sliceCount];
        final int[] sliceDocPayloadLengths = new int[sliceCount];
        final int[] sliceFirstLocalDocIds = new int[sliceCount];
        final int[] sliceLastLocalDocIds = new int[sliceCount];
        final int[] slicePostingCounts = new int[sliceCount];
        final int[] sliceCodecKinds = new int[sliceCount];
        final int[] sliceFlags = new int[sliceCount];
        for (int sliceIndex = 0; sliceIndex < sliceCount; sliceIndex++) {
            sliceTermIndexes[sliceIndex] = this.slices.termIndex(sliceIndex);
            slicePhysicalPageIndexes[sliceIndex] = this.slices.physicalPageIndex(sliceIndex);
            slicePayloadOffsets[sliceIndex] = this.slices.payloadOffset(sliceIndex);
            slicePageOffsets[sliceIndex] = this.slices.pageOffset(sliceIndex);
            slicePayloadLengths[sliceIndex] = this.slices.payloadLength(sliceIndex);
            sliceDocPayloadLengths[sliceIndex] = this.slices.docPayloadLength(sliceIndex);
            sliceFirstLocalDocIds[sliceIndex] = this.slices.firstLocalDocId(sliceIndex);
            sliceLastLocalDocIds[sliceIndex] = this.slices.lastLocalDocId(sliceIndex);
            slicePostingCounts[sliceIndex] = this.slices.postingCount(sliceIndex);
            sliceCodecKinds[sliceIndex] = this.slices.codecKind(sliceIndex);
            sliceFlags[sliceIndex] = this.slices.flags(sliceIndex);
        }
        return new ResidentEncodedPostingIndexSnapshot(
                this.pageTargetBytes,
                this.maxDoc,
                this.fieldIds,
                this.termHashHighs,
                this.termHashLows,
                this.firstSliceIndexes,
                this.sliceCounts,
                this.postingCounts,
                this.physicalPageStarts,
                this.physicalPageUsedBytes,
                sliceTermIndexes,
                slicePhysicalPageIndexes,
                slicePayloadOffsets,
                slicePageOffsets,
                slicePayloadLengths,
                sliceDocPayloadLengths,
                sliceFirstLocalDocIds,
                sliceLastLocalDocIds,
                slicePostingCounts,
                sliceCodecKinds,
                sliceFlags,
                this.payload,
                this.identityIndex,
                this.metadataIndex,
                this.canonicalTermEvidence,
                this.fieldLengthEvidence);
    }

    /**
     * Estimates the persistent G5 primary page/lane layout shape from this index's owned primitive
     * evidence without copying the evidence arrays.
     *
     * <p>This method is public only for sibling packages inside the non-exported resident module.
     * It is used by persistent publication preflight to validate file-length bounds without
     * materializing the full G5 payload layout twice.</p>
     *
     * @return G5 primary layout metrics needed for persistent file-length accounting
     */
    public G5PrimaryLayoutMetrics g5PrimaryLayoutMetrics() {
        if (this.pageTargetBytes < G5_PRIMARY_MINIMUM_PAGE_TARGET_BYTES) {
            throw new IllegalArgumentException("G5 page target cannot fit structural metadata and one value lane byte.");
        }
        if (compactG5Evidence()) {
            return new G5PrimaryLayoutMetrics(
                    this.physicalPageStarts.length,
                    this.g5DescriptorPages.postingCounts.length,
                    this.payload.length);
        }
        int physicalPageCount = 1;
        int usedInPhysicalPage = 0;
        int logicalPageCount = 0;
        int payloadLength = 0;
        for (int termIndex = 0; termIndex < this.fieldIds.length; termIndex++) {
            final ExecutionPostingCursor cursor = executionCursorAtTermIndex(termIndex, SkipUsagePolicy.DISABLED);
            int doc = cursor.next();
            while (doc != ExecutionPostingCursor.NO_MORE_DOCS) {
                final int header = ResidentG5LogicalPagePlan.STRUCTURAL_METADATA_BYTES;
                final int firstLength = ResidentDeltaPack7CodecV0.encodedLength(cursor.frequency());
                if (header + firstLength > this.pageTargetBytes) {
                    throw new IllegalArgumentException("G5 posting record exceeds the configured page target.");
                }
                if (header + firstLength > this.pageTargetBytes - usedInPhysicalPage) {
                    physicalPageCount = Math.addExact(physicalPageCount, 1);
                    usedInPhysicalPage = 0;
                }
                final int budget = this.pageTargetBytes - usedInPhysicalPage - header;
                int length = firstLength;
                int previous = doc;
                doc = cursor.next();
                while (doc != ExecutionPostingCursor.NO_MORE_DOCS) {
                    final int bytes = ResidentDeltaPack7CodecV0.encodedLength(doc - previous)
                            + ResidentDeltaPack7CodecV0.encodedLength(cursor.frequency());
                    if (bytes > budget - length) {
                        break;
                    }
                    length += bytes;
                    previous = doc;
                    doc = cursor.next();
                }
                usedInPhysicalPage += header + length;
                payloadLength = Math.addExact(payloadLength, length);
                logicalPageCount = Math.addExact(logicalPageCount, 1);
            }
        }
        return new G5PrimaryLayoutMetrics(physicalPageCount, logicalPageCount, payloadLength);
    }

    /**
     * Returns authoritative barrel-local identity metadata.
     *
     * @return document identity index
     */
    public ResidentDocumentIdentityIndex identityIndex() {
        return this.identityIndex;
    }

    /**
     * Returns authoritative barrel-local result metadata.
     *
     * @return document metadata index
     */
    public ResidentDocumentMetadataIndex metadataIndex() {
        return this.metadataIndex;
    }

    /**
     * Validates that every local document has a public materialization payload.
     *
     * <p>Some internal replacement builders attach posting evidence before remapped identity and
     * metadata are applied. Publication and reader construction call this method after all
     * authoritative document materialization state has been attached.</p>
     *
     * @throws IllegalArgumentException if any local document has neither key nor metadata
     */
    public void validateDocumentMaterialization() {
        validateDocumentMaterialization(this.identityIndex, this.metadataIndex);
    }

    /**
     * Returns canonical term evidence retained by the build path for persistence.
     *
     * <p>The returned object is immutable and exists only for resident-internal persistence and
     * future lazy local-lexicon rebuild. Exact lookup continues to use numeric
     * {@code FieldTermKey} metadata and does not consult canonical evidence.</p>
     *
     * @return canonical term evidence, or an empty evidence snapshot
     */
    public ResidentCanonicalTermEvidence canonicalTermEvidence() {
        return this.canonicalTermEvidence;
    }

    /**
     * Returns immutable field-length evidence retained for resident query execution.
     *
     * <p>This method is public only for sibling packages inside this non-exported module. The
     * returned object does not expose mutable arrays and reports unavailable evidence explicitly for
     * older barrels.</p>
     *
     * @return barrel-local field-length evidence
     */
    public ResidentFieldLengthEvidence fieldLengthEvidence() {
        return this.fieldLengthEvidence;
    }

    /**
     * Returns a field length from this index's resident evidence.
     *
     * @param localDocId local document identifier
     * @param fieldId non-negative field identifier
     * @return non-negative field length, or {@link ResidentFieldLengthEvidence#UNAVAILABLE}
     */
    public int fieldLengthOrUnavailable(final int localDocId, final int fieldId) {
        return this.fieldLengthEvidence.fieldLengthOrUnavailable(localDocId, fieldId);
    }

    /**
     * Binds field-length evidence for one field.
     *
     * @param fieldId non-negative field identifier
     * @return bound field-length reader
     */
    public ExecutionFieldLengths fieldLengths(final int fieldId) {
        return this.fieldLengthEvidence.fieldLengths(fieldId);
    }

    /**
     * Returns a defensive copy of primitive per-term evidence starts.
     *
     * @return start offsets per term plus terminal offset
     */
    public int[] evidenceStartsCopy() {
        return Arrays.copyOf(this.evidenceStarts, this.evidenceStarts.length);
    }

    /**
     * Returns a defensive copy of primitive local document id evidence.
     *
     * @return concatenated local document ids in term order
     */
    public int[] evidenceLocalDocIdsCopy() {
        final int[] ids = new int[evidenceCount()];
        copyEvidence(ids, null);
        return ids;
    }

    /**
     * Returns a defensive copy of primitive occurrence-count evidence.
     *
     * @return concatenated positive occurrence counts in term order
     */
    public int[] evidenceFrequenciesCopy() {
        final int[] frequencies = new int[evidenceCount()];
        copyEvidence(null, frequencies);
        return frequencies;
    }

    /**
     * Copies selected posting lanes in term order, decoding each selected posting once.
     * Each non-null destination must hold the total posting count. Scratch space is bounded
     * independently of the barrel size. The caller retains ownership of both destinations.
     *
     * @param docs destination for document IDs, or null to omit that lane
     * @param frequencies destination for occurrence counts, or null to omit that lane
     * @throws IllegalArgumentException if the destination shape is invalid
     */
    // Aliased output lanes would overwrite each other even if their contents differ.
    @SuppressWarnings("PMD.CompareObjectsWithEquals")
    public void copyEvidence(final int[] docs, final int[] frequencies) {
        final int count = evidenceCount();
        if ((docs == null && frequencies == null) || (docs != null && docs.length != count)
                || (frequencies != null && frequencies.length != count) || (docs != null && docs == frequencies)) {
            throw new IllegalArgumentException("Posting destinations must be distinct and match the posting count.");
        }
        if (this.g5PrimaryLayout && !compactG5Evidence()) {
            if (docs != null) {
                System.arraycopy(this.evidenceLocalDocIds, 0, docs, 0, count);
            }
            if (frequencies != null) {
                System.arraycopy(this.evidenceFrequencies, 0, frequencies, 0, count);
            }
            return;
        }
        final ResidentEncodedPostingEvidenceCursor cursor = evidenceCursor();
        final int[] idBatch = new int[Math.min(count, 256)];
        final int[] tfBatch = new int[idBatch.length];
        int destination = 0;
        while (cursor.nextTerm()) {
            int read = cursor.decodeNext(idBatch, tfBatch);
            while (read > 0) {
                if (docs != null) {
                    System.arraycopy(idBatch, 0, docs, destination, read);
                }
                if (frequencies != null) {
                    System.arraycopy(tfBatch, 0, frequencies, destination, read);
                }
                destination += read;
                read = cursor.decodeNext(idBatch, tfBatch);
            }
        }
    }

    /**
     * Returns a defensive copy of persistent position-record markers aligned with primitive posting
     * evidence.
     *
     * @return one file-absolute {@code .gdbpos} record offset, inline-record marker, or {@code -1}
     *         for each posting
     */
    public int[] externalPositionRecordOffsetsCopy() {
        if (compactG5Evidence()) {
            return copyCompactPositionMarkers();
        }
        final int[] copy = new int[evidenceCount()];
        this.evidencePositionRecordOffsets.copy(0, copy, copy.length);
        return copy;
    }

    /**
     * Scans external position-reference evidence without copying posting-side arrays.
     *
     * <p>This method is public only for sibling packages inside the non-exported resident module.
     * Replacement validation uses it to verify primary G5 position references against the
     * manifest-referenced {@code .gdbpos} artifact using bounded caller-owned state.</p>
     *
     * @param consumer receiver for each present external position reference
     * @throws NullPointerException if {@code consumer} is {@code null}
     */
    public void forEachExternalPositionReference(final ResidentExternalPositionReferenceConsumer consumer) {
        visitPositionMarkers(consumer, true);
    }

    /**
     * Visits each inline or external marker in physical posting order for mirrored validation.
     * The visitor receives the signed marker and its positive occurrence count. Traversal
     * needs bounded scratch space and reads each visited compact page at most once.
     *
     * @param visitor receiver of signed markers and occurrence counts
     * @throws NullPointerException if the visitor is null
     */
    public void forEachPersistentPositionMarker(final ResidentExternalPositionReferenceConsumer visitor) {
        Objects.requireNonNull(visitor, "visitor");
        visitPositionMarkers(visitor, false);
    }

    private void visitPositionMarkers(final ResidentExternalPositionReferenceConsumer consumer, final boolean externalOnly) {
        Objects.requireNonNull(consumer, "consumer");
        if (compactG5Evidence()) {
            for (int termIndex = 0; termIndex < this.fieldIds.length; termIndex++) {
                final ResidentG5SkipExecutionPostingCursor cursor = newG5Cursor(
                        termIndex, this.firstSliceIndexes[termIndex], this.sliceCounts[termIndex],
                        SkipUsagePolicy.DISABLED, true);
                while (cursor.next() != ResidentG5SkipExecutionPostingCursor.NO_MORE_DOCS) {
                    if (externalOnly ? cursor.positionMarker() >= 0 : cursor.positionMarker() != -1) {
                        consumer.accept(cursor.positionMarker(), cursor.frequency());
                    }
                }
            }
            return;
        }
        this.evidencePositionRecordOffsets.visit(this.evidenceFrequencies, consumer, externalOnly);
    }

    /**
     * Returns whether this index contains any persistent positional evidence marker decoded from the
     * primary G5 posting layout.
     *
     * <p>The marker may be an inline position record in {@code .gdbb} or an external reference into
     * {@code .gdbpos}. The method is public only for sibling packages inside this non-exported
     * resident module.</p>
     *
     * @return {@code true} when at least one posting has persistent positional evidence
     */
    public boolean hasPersistentPositionReferences() {
        if (compactG5Evidence()) {
            for (int termIndex = 0; termIndex < this.fieldIds.length; termIndex++) {
                if (hasCompactPositionReferenceForTerm(termIndex, null, false)) {
                    return true;
                }
            }
            return false;
        }
        return !this.evidencePositionRecordOffsets.isEmpty();
    }

    /**
     * Returns a defensive copy of sorted term field identifiers.
     *
     * @return sorted field ids by term row
     */
    public int[] fieldIdsCopy() {
        return Arrays.copyOf(this.fieldIds, this.fieldIds.length);
    }

    /**
     * Returns a defensive copy of sorted high term-hash words.
     *
     * @return high 64-bit hash words by term row
     */
    public long[] termHashHighsCopy() {
        return Arrays.copyOf(this.termHashHighs, this.termHashHighs.length);
    }

    /**
     * Returns a defensive copy of sorted low term-hash words.
     *
     * @return low 64-bit hash words by term row
     */
    public long[] termHashLowsCopy() {
        return Arrays.copyOf(this.termHashLows, this.termHashLows.length);
    }

    /**
     * Returns a defensive copy of posting counts by term row.
     *
     * @return posting counts by term row
     */
    public int[] postingCountsCopy() {
        return Arrays.copyOf(this.postingCounts, this.postingCounts.length);
    }

    /**
     * Reports whether this index was reconstructed from the G5 primary page/lane layout.
     *
     * @return {@code true} for G5 primary page/lane indexes
     */
    public boolean g5PrimaryLayout() {
        return this.g5PrimaryLayout;
    }

    /**
     * Returns the physical posting count for a structural field-term key.
     *
     * <p>This method is public only for sibling packages inside the non-exported resident module.
     * It uses the same centralized primitive lookup path as exact query execution: an accepted
     * full-hash sidecar when present, otherwise the runtime partial-hash accelerator when present,
     * otherwise authoritative sorted metadata binary search. It does not allocate a
     * {@link FieldTermKey} object or decode posting payloads.</p>
     *
     * @param fieldId non-negative field identifier
     * @param termHashHigh high 64 bits of the term hash
     * @param termHashLow low 64 bits of the term hash
     * @return non-negative posting count, or {@code -1} when the key is absent
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public int postingCountForFieldTermKey(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        final long binding = lookupTermBinding(fieldId, termHashHigh, termHashLow);
        if (binding == NO_TERM_BINDING) {
            return -1;
        }
        return postingCountForBinding(binding);
    }

    /**
     * Returns the number of physical documents that have at least one posting in a field.
     *
     * <p>This is a FIELD-scope producer statistic used by zero-byte document-field profiles. It is
     * computed from finalized term metadata and primitive posting evidence, not from a dense
     * document-field artifact and not from {@code maxDoc}. The method is intended for barrel build,
     * reopen, and replacement preparation, not for per-query posting traversal.</p>
     *
     * @param fieldId non-negative field identifier
     * @return non-negative count of documents with one or more postings in the field
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public long documentCountWithPostingsInField(final int fieldId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        if (this.maxDoc == 0) {
            return 0L;
        }
        final boolean[] seen = new boolean[this.maxDoc];
        long count = 0L;
        for (int term = 0; term < this.fieldIds.length; term++) {
            if (this.fieldIds[term] == fieldId) {
                final ExecutionPostingCursor cursor = executionCursorAtTermIndex(term, SkipUsagePolicy.DISABLED);
                for (int doc = cursor.next(); doc != ExecutionPostingCursor.NO_MORE_DOCS; doc = cursor.next()) {
                    if (!seen[doc]) {
                        seen[doc] = true;
                        count++;
                    }
                }
            }
        }
        return count;
    }

    int evidenceStart(final int termIndex) {
        return this.evidenceStarts[termIndex];
    }

    int eagerDocumentAt(final int ordinal) {
        return this.evidenceLocalDocIds[ordinal];
    }

    int evidenceFrequencyAt(final int evidenceIndex) {
        checkEvidenceIndex(evidenceIndex);
        if (compactG5Evidence()) {
            return compactCursorAtEvidenceIndex(evidenceIndex).frequency();
        }
        return this.evidenceFrequencies[evidenceIndex];
    }

    private int eagerMarkerAt(final int evidenceIndex) {
        return this.evidencePositionRecordOffsets.at(evidenceIndex);
    }

    int externalPositionRecordOffsetAt(final int evidenceIndex) {
        checkEvidenceIndex(evidenceIndex);
        final int value = compactG5Evidence()
                ? compactCursorAtEvidenceIndex(evidenceIndex).positionMarker()
                : eagerMarkerAt(evidenceIndex);
        return value >= 0 ? value : -1;
    }

    boolean hasInlinePositionRecordAt(final int evidenceIndex) {
        checkEvidenceIndex(evidenceIndex);
        if (compactG5Evidence()) {
            return compactCursorAtEvidenceIndex(evidenceIndex).positionMarker() < -1;
        }
        return eagerMarkerAt(evidenceIndex) < -1;
    }

    int inlinePositionRecordOffsetAt(final int evidenceIndex) {
        checkEvidenceIndex(evidenceIndex);
        final int value = compactG5Evidence()
                ? compactCursorAtEvidenceIndex(evidenceIndex).positionMarker()
                : eagerMarkerAt(evidenceIndex);
        if (value >= -1) {
            return -1;
        }
        return Math.subtractExact(INLINE_POSITION_OFFSET_MARKER, value);
    }

    int copyInlinePositionRecord(
            final int evidenceIndex,
            final int expectedPositionCount,
            final int[] destination) {
        checkEvidenceIndex(evidenceIndex);
        Objects.requireNonNull(destination, "destination");
        if (expectedPositionCount < 0 || expectedPositionCount > destination.length) {
            throw new IllegalArgumentException(
                    "expectedPositionCount is outside the destination capacity: " + expectedPositionCount);
        }
        final int offset = inlinePositionRecordOffsetAt(evidenceIndex);
        if (offset < 0) {
            throw new IllegalArgumentException("Posting evidence does not carry inline positional evidence.");
        }
        return copyInlinePositionRecordFromOffset(offset, expectedPositionCount, destination);
    }

    /**
     * Decodes an inline position record marker into a caller-owned primitive buffer.
     *
     * <p>This method is public only for sibling packages inside this non-exported resident module.
     * Replacement, merge, and persistence tests use it to preserve inline positional evidence without
     * allocating per-position objects or reading {@code .gdbpos}.</p>
     *
     * @param marker inline marker from the persistent position-reference evidence array
     * @param expectedPositionCount expected occurrence count for the posting
     * @param destination caller-owned destination buffer
     * @return decoded position count
     * @throws NullPointerException if {@code destination} is {@code null}
     * @throws IllegalArgumentException if {@code marker} is not an inline marker or the destination is
     *         too small
     * @throws IllegalStateException if the inline record is inconsistent with the occurrence count
     */
    public int copyInlinePositionRecordFromMarker(
            final int marker,
            final int expectedPositionCount,
            final int[] destination) {
        if (marker >= -1) {
            throw new IllegalArgumentException("Posting evidence marker does not encode inline positional evidence.");
        }
        return copyInlinePositionRecordFromOffset(
                Math.subtractExact(INLINE_POSITION_OFFSET_MARKER, marker),
                expectedPositionCount,
                destination);
    }

    private int copyInlinePositionRecordFromOffset(
            final int offset,
            final int expectedPositionCount,
            final int[] destination) {
        Objects.requireNonNull(destination, "destination");
        if (expectedPositionCount < 0 || expectedPositionCount > destination.length) {
            throw new IllegalArgumentException(
                    "expectedPositionCount is outside the destination capacity: " + expectedPositionCount);
        }
        final long decodedCount = ResidentDeltaPack7CodecV0.readUnsignedInt(
                this.payload,
                offset,
                this.payload.length);
        final int positionCount = ResidentDeltaPack7CodecV0.decodedValue(decodedCount);
        if (positionCount != expectedPositionCount) {
            throw new IllegalStateException("Inline position count does not match posting occurrence count.");
        }
        int cursor = ResidentDeltaPack7CodecV0.nextOffset(decodedCount);
        int previousPosition = -1;
        for (int index = 0; index < positionCount; index++) {
            final long decodedPosition = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    this.payload,
                    cursor,
                    this.payload.length);
            final int value = ResidentDeltaPack7CodecV0.decodedValue(decodedPosition);
            if (index > 0 && value <= 0) {
                throw new IllegalStateException("Inline position deltas must be positive.");
            }
            final int position = index == 0 ? value : Math.addExact(previousPosition, value);
            if (position < 0 || position <= previousPosition) {
                throw new IllegalStateException("Inline positions must be strictly increasing.");
            }
            destination[index] = position;
            previousPosition = position;
            cursor = ResidentDeltaPack7CodecV0.nextOffset(decodedPosition);
        }
        return positionCount;
    }

    @SuppressWarnings("PMD.MethodReturnsInternalArray")
    byte[] payloadUnsafe() {
        return this.payload;
    }

    /**
     * Encodes an inline position-record payload offset into the negative marker domain used by
     * internal persistent posting indexes.
     *
     * <p>The marker is consumed only by resident position-access code that already owns the
     * immutable decoded posting index. It is not a persistent format value and is not part of the
     * public query API.</p>
     *
     * @param payloadOffset non-negative primary page payload offset of the inline position record
     * @return negative internal marker representing the inline payload offset
     * @throws IllegalArgumentException if {@code payloadOffset} is negative
     * @throws ArithmeticException if the offset cannot be represented in the marker domain
     */
    public static int inlinePositionOffsetMarker(final int payloadOffset) {
        if (payloadOffset < 0) {
            throw new IllegalArgumentException("payloadOffset must be non-negative: " + payloadOffset);
        }
        return Math.subtractExact(INLINE_POSITION_OFFSET_MARKER, payloadOffset);
    }

    /**
     * Returns a copy of this posting index with replacement identity metadata.
     *
     * @param identityIndex identity metadata with matching maxDoc
     * @return encoded posting index sharing immutable posting arrays and carrying the supplied
     *         identity metadata
     */
    public ResidentEncodedPostingIndex withIdentityIndex(final ResidentDocumentIdentityIndex identityIndex) {
        return new ResidentEncodedPostingIndex(
                this.pageTargetBytes,
                this.maxDoc,
                this.fieldIds,
                this.termHashHighs,
                this.termHashLows,
                this.firstSliceIndexes,
                this.sliceCounts,
                this.postingCounts,
                this.evidenceStarts,
                this.evidenceLocalDocIds,
                this.evidenceFrequencies,
                this.evidencePositionRecordOffsets,
                this.slices,
                this.payload,
                this.physicalPageStarts,
                this.physicalPageUsedBytes,
                this.explanation,
                identityIndex,
                this.metadataIndex,
                this.canonicalTermEvidence,
                this.fieldLengthEvidence,
                this.positionalEvidence,
                this.g5DescriptorPages,
                this.g5PrimaryLayout,
                this.skipDirectory,
                null,
                this.fieldTermKeyLookupAccelerator,
                this.fieldTermKeyFullHashLookup,
                this.fieldTermKeyFullHashLookupResourceOwner,
                this.fieldTermKeyFullHashLookupRecordMetadataTrusted,
                false);
    }

    /**
     * Returns a copy of this posting index with replacement result metadata.
     *
     * @param metadataIndex metadata with matching maxDoc
     * @return encoded posting index sharing immutable posting arrays and carrying the supplied
     *         metadata
     */
    public ResidentEncodedPostingIndex withMetadataIndex(final ResidentDocumentMetadataIndex metadataIndex) {
        return new ResidentEncodedPostingIndex(
                this.pageTargetBytes,
                this.maxDoc,
                this.fieldIds,
                this.termHashHighs,
                this.termHashLows,
                this.firstSliceIndexes,
                this.sliceCounts,
                this.postingCounts,
                this.evidenceStarts,
                this.evidenceLocalDocIds,
                this.evidenceFrequencies,
                this.evidencePositionRecordOffsets,
                this.slices,
                this.payload,
                this.physicalPageStarts,
                this.physicalPageUsedBytes,
                this.explanation,
                this.identityIndex,
                metadataIndex,
                this.canonicalTermEvidence,
                this.fieldLengthEvidence,
                this.positionalEvidence,
                this.g5DescriptorPages,
                this.g5PrimaryLayout,
                this.skipDirectory,
                null,
                this.fieldTermKeyLookupAccelerator,
                this.fieldTermKeyFullHashLookup,
                this.fieldTermKeyFullHashLookupResourceOwner,
                this.fieldTermKeyFullHashLookupRecordMetadataTrusted,
                false);
    }

    /**
     * Returns a copy of this posting index with replacement canonical term evidence.
     *
     * <p>The supplied evidence is validated against this index's numeric posting dictionary before
     * the copy is created. Exact lookup remains a numeric {@code FieldTermKey} lookup and does not
     * consult canonical term evidence.</p>
     *
     * @param canonicalTermEvidence canonical term evidence to attach to this index
     * @return encoded posting index sharing immutable posting arrays and carrying the supplied
     *         canonical term evidence
     * @throws NullPointerException if {@code canonicalTermEvidence} is {@code null}
     * @throws IllegalArgumentException if any evidence entry references a term absent from the
     *         posting dictionary
     */
    public ResidentEncodedPostingIndex withCanonicalTermEvidence(
            final ResidentCanonicalTermEvidence canonicalTermEvidence) {
        validateCanonicalTermEvidence(canonicalTermEvidence);
        return new ResidentEncodedPostingIndex(
                this.pageTargetBytes,
                this.maxDoc,
                this.fieldIds,
                this.termHashHighs,
                this.termHashLows,
                this.firstSliceIndexes,
                this.sliceCounts,
                this.postingCounts,
                this.evidenceStarts,
                this.evidenceLocalDocIds,
                this.evidenceFrequencies,
                this.evidencePositionRecordOffsets,
                this.slices,
                this.payload,
                this.physicalPageStarts,
                this.physicalPageUsedBytes,
                this.explanation,
                this.identityIndex,
                this.metadataIndex,
                canonicalTermEvidence,
                this.fieldLengthEvidence,
                this.positionalEvidence,
                this.g5DescriptorPages,
                this.g5PrimaryLayout,
                this.skipDirectory,
                null,
                this.fieldTermKeyLookupAccelerator,
                this.fieldTermKeyFullHashLookup,
                this.fieldTermKeyFullHashLookupResourceOwner,
                this.fieldTermKeyFullHashLookupRecordMetadataTrusted,
                false);
    }

    /**
     * Returns a copy of this posting index with replacement field-length evidence.
     *
     * @param fieldLengthEvidence field-length evidence with matching maxDoc
     * @return encoded posting index sharing immutable posting arrays and carrying the supplied
     *         field-length evidence
     */
    public ResidentEncodedPostingIndex withFieldLengthEvidence(
            final ResidentFieldLengthEvidence fieldLengthEvidence) {
        return new ResidentEncodedPostingIndex(
                this.pageTargetBytes,
                this.maxDoc,
                this.fieldIds,
                this.termHashHighs,
                this.termHashLows,
                this.firstSliceIndexes,
                this.sliceCounts,
                this.postingCounts,
                this.evidenceStarts,
                this.evidenceLocalDocIds,
                this.evidenceFrequencies,
                this.evidencePositionRecordOffsets,
                this.slices,
                this.payload,
                this.physicalPageStarts,
                this.physicalPageUsedBytes,
                this.explanation,
                this.identityIndex,
                this.metadataIndex,
                this.canonicalTermEvidence,
                fieldLengthEvidence,
                this.positionalEvidence,
                this.g5DescriptorPages,
                this.g5PrimaryLayout,
                this.skipDirectory,
                null,
                this.fieldTermKeyLookupAccelerator,
                this.fieldTermKeyFullHashLookup,
                this.fieldTermKeyFullHashLookupResourceOwner,
                this.fieldTermKeyFullHashLookupRecordMetadataTrusted,
                false);
    }

    /**
     * Returns a copy of this posting index with trusted skip-directory metadata.
     *
     * @param skipDirectory skip directory to attach
     * @return encoded posting index sharing immutable posting arrays
     */
    public ResidentEncodedPostingIndex withSkipDirectory(final ResidentPostingSkipDirectory skipDirectory) {
        final ResidentPostingSkipDirectory trustedSkipDirectory = validateTrustedSkipDirectory(skipDirectory);
        return new ResidentEncodedPostingIndex(
                this.pageTargetBytes,
                this.maxDoc,
                this.fieldIds,
                this.termHashHighs,
                this.termHashLows,
                this.firstSliceIndexes,
                this.sliceCounts,
                this.postingCounts,
                this.evidenceStarts,
                this.evidenceLocalDocIds,
                this.evidenceFrequencies,
                this.evidencePositionRecordOffsets,
                this.slices,
                this.payload,
                this.physicalPageStarts,
                this.physicalPageUsedBytes,
                this.explanation,
                this.identityIndex,
                this.metadataIndex,
                this.canonicalTermEvidence,
                this.fieldLengthEvidence,
                this.positionalEvidence,
                this.g5DescriptorPages,
                this.g5PrimaryLayout,
                trustedSkipDirectory,
                null,
                this.fieldTermKeyLookupAccelerator,
                this.fieldTermKeyFullHashLookup,
                this.fieldTermKeyFullHashLookupResourceOwner,
                this.fieldTermKeyFullHashLookupRecordMetadataTrusted,
                false);
    }

    /**
     * Returns a copy of this index with a validated full-hash field-term lookup view attached.
     *
     * <p>The full-hash view is a derived accelerator. This method validates every occupied record
     * against the authoritative sorted term metadata owned by this index before the view can be used
     * by lookup paths. When a full-hash view is attached, the intermediate partial-hash accelerator
     * is intentionally not retained for this barrel.</p>
     *
     * @param fullHashLookup immutable full-hash lookup view to attach
     * @return encoded posting index sharing immutable posting arrays and using full-hash lookup
     * @throws NullPointerException if {@code fullHashLookup} is {@code null}
     * @throws IllegalArgumentException if the lookup view does not match this index
     */
    public ResidentEncodedPostingIndex withFieldTermFullHashLookup(
            final ResidentFieldTermKeyFullHashLookup fullHashLookup) {
        Objects.requireNonNull(fullHashLookup, "fullHashLookup");
        return new ResidentEncodedPostingIndex(
                this.pageTargetBytes,
                this.maxDoc,
                this.fieldIds,
                this.termHashHighs,
                this.termHashLows,
                this.firstSliceIndexes,
                this.sliceCounts,
                this.postingCounts,
                this.evidenceStarts,
                this.evidenceLocalDocIds,
                this.evidenceFrequencies,
                this.evidencePositionRecordOffsets,
                this.slices,
                this.payload,
                this.physicalPageStarts,
                this.physicalPageUsedBytes,
                this.explanation,
                this.identityIndex,
                this.metadataIndex,
                this.canonicalTermEvidence,
                this.fieldLengthEvidence,
                this.positionalEvidence,
                this.g5DescriptorPages,
                this.g5PrimaryLayout,
                this.skipDirectory,
                null,
                null,
                fullHashLookup);
    }

    /**
     * Returns a copy of this index with a trusted full-hash field-term lookup view attached for
     * normal persistent reopen.
     *
     * <p>This resident-internal path is used only after the persistent sidecar reader has accepted
     * owner binding, format geometry, region bounds, and policy fingerprint through shallow
     * activation checks. It intentionally avoids the full sorted-metadata coverage scan performed by
     * {@link #withFieldTermFullHashLookup(ResidentFieldTermKeyFullHashLookup)} so normal reopen of a
     * large optional sidecar remains bounded by header/footer activation work. Publication and deep
     * validation paths must continue to use full metadata validation before producing trusted
     * sidecars. During normal reopen the attached sidecar is a locator; sorted term metadata remains
     * authoritative for term presence, posting counts, and posting slice spans.</p>
     *
     * @param fullHashLookup trusted immutable full-hash lookup view to attach
     * @return encoded posting index sharing immutable posting arrays and using the trusted full-hash
     *         lookup
     * @throws NullPointerException if {@code fullHashLookup} is {@code null}
     * @throws IllegalArgumentException if cheap descriptor cardinality checks fail
     */
    public ResidentEncodedPostingIndex withTrustedFieldTermFullHashLookupForReopen(
            final ResidentFieldTermKeyFullHashLookup fullHashLookup) {
        Objects.requireNonNull(fullHashLookup, "fullHashLookup");
        return new ResidentEncodedPostingIndex(
                this.pageTargetBytes,
                this.maxDoc,
                this.fieldIds,
                this.termHashHighs,
                this.termHashLows,
                this.firstSliceIndexes,
                this.sliceCounts,
                this.postingCounts,
                this.evidenceStarts,
                this.evidenceLocalDocIds,
                this.evidenceFrequencies,
                this.evidencePositionRecordOffsets,
                this.slices,
                this.payload,
                this.physicalPageStarts,
                this.physicalPageUsedBytes,
                this.explanation,
                this.identityIndex,
                this.metadataIndex,
                this.canonicalTermEvidence,
                this.fieldLengthEvidence,
                this.positionalEvidence,
                this.g5DescriptorPages,
                this.g5PrimaryLayout,
                this.skipDirectory,
                null,
                null,
                fullHashLookup,
                new FullHashLookupResourceOwner(fullHashLookup),
                false,
                false);
    }

    /**
     * Returns internal runtime accounting for optional {@code FieldTermKey} lookup accelerators.
     *
     * <p>This method is exposed only for resident-internal diagnostics and tests across
     * non-exported packages. It distinguishes persistent optional {@code .gdbftk} sidecar bytes
     * from retained runtime descriptor or partial-hash bucket bytes. Construction scratch and
     * temporary publication staging are outside this retained-runtime report.</p>
     *
     * @return validated lookup accelerator accounting summary
     */
    public ResidentFieldTermKeyLookupRuntimeAccounting fieldTermKeyLookupRuntimeAccounting() {
        final boolean fullHashActive = this.fieldTermKeyFullHashLookup != null;
        final boolean partialHashActive = this.fieldTermKeyLookupAccelerator != null;
        return new ResidentFieldTermKeyLookupRuntimeAccounting(
                fullHashActive,
                fullHashActive && this.fieldTermKeyFullHashLookupDisabled.get(),
                fullHashActive ? this.fieldTermKeyFullHashLookup.persistentBytes() : 0L,
                fullHashActive ? this.fieldTermKeyFullHashLookup.runtimeBytes() : 0,
                partialHashActive,
                partialHashActive ? this.fieldTermKeyLookupAccelerator.bucketPayloadBytes() : 0);
    }

    /**
     * Retains closeable resources owned by optional file-backed lookup accelerators for a manifest
     * state.
     *
     * <p>This method is exposed only to resident-internal manifest lifecycle owners. Each successful
     * retain must be paired with a later {@link #closeOwnedResources()} call when the owning
     * manifest state retires.</p>
     *
     * @throws IllegalStateException if a closed lookup accelerator is retained
     */
    public void retainOwnedResources() {
        if (this.fieldTermKeyFullHashLookupResourceOwner != null) {
            this.fieldTermKeyFullHashLookupResourceOwner.retain();
        }
    }

    /**
     * Releases resources owned by optional file-backed lookup accelerators.
     *
     * <p>This method is exposed only to resident-internal manifest lifecycle owners. Heap-only
     * posting indexes do not own closeable resources. Multiple manifest states may share an
     * immutable posting index, so the underlying lookup resource is closed only after the final
     * retained owner releases it.</p>
     *
     * @throws IllegalStateException if a closeable lookup accelerator cannot be closed
     */
    public void closeOwnedResources() {
        if (this.fieldTermKeyFullHashLookupResourceOwner != null) {
            this.fieldTermKeyFullHashLookupResourceOwner.release();
        }
    }

    private static final class FullHashLookupResourceOwner {

        private final ResidentFieldTermKeyFullHashLookup lookup;
        private final AtomicInteger references;
        private final AtomicBoolean closed;

        FullHashLookupResourceOwner(final ResidentFieldTermKeyFullHashLookup lookup) {
            this.lookup = Objects.requireNonNull(lookup, "lookup");
            this.references = new AtomicInteger();
            this.closed = new AtomicBoolean();
        }

        void retain() {
            while (true) {
                if (this.closed.get()) {
                    throw new IllegalStateException("Full-hash lookup resource is already closed.");
                }
                final int count = this.references.get();
                if (count == Integer.MAX_VALUE) {
                    throw new IllegalStateException("Full-hash lookup resource reference count overflow.");
                }
                if (this.references.compareAndSet(count, count + 1)) {
                    if (this.closed.get()) {
                        release();
                        throw new IllegalStateException("Full-hash lookup resource closed during retain.");
                    }
                    return;
                }
            }
        }

        void release() {
            while (true) {
                final int count = this.references.get();
                if (count == 0) {
                    closeOnce();
                    return;
                }
                if (this.references.compareAndSet(count, count - 1)) {
                    if (count == 1) {
                        closeOnce();
                    }
                    return;
                }
            }
        }

        private void closeOnce() {
            if (!this.closed.compareAndSet(false, true)) {
                return;
            }
            try {
                this.lookup.close();
            } catch (final IOException exception) {
                throw new IllegalStateException("Full-hash lookup resource closure failed.", exception);
            }
        }
    }

    /**
     * Reconstructs an encoded posting index from a validated internal persistence snapshot.
     *
     * <p>This factory is public only for the sibling non-exported persistence package. It validates
     * the same payload, page, slice, and codec invariants used by the resident encoded layout.</p>
     *
     * @param snapshot immutable snapshot read from a persistent barrel file
     * @return reconstructed encoded posting index
     * @throws NullPointerException if {@code snapshot} is {@code null}
     * @throws IllegalArgumentException if any snapshot invariant is invalid
     */
    public static ResidentEncodedPostingIndex fromPersistentSnapshot(
            final ResidentEncodedPostingIndexSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        final int pageTargetBytes = ResidentMinimalPostingLayoutPlanner.validatePageTargetBytes(
                snapshot.pageTargetBytes());
        final int maxDoc = snapshot.maxDoc();
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        final int[] fieldIds = snapshot.fieldIdsCopy();
        final long[] termHashHighs = snapshot.termHashHighsCopy();
        final long[] termHashLows = snapshot.termHashLowsCopy();
        final int[] firstSliceIndexes = snapshot.firstSliceIndexesCopy();
        final int[] sliceCounts = snapshot.termSliceCountsCopy();
        final int[] postingCounts = snapshot.termPostingCountsCopy();
        final int[] physicalPageStarts = snapshot.physicalPageStartsCopy();
        final int[] physicalPageUsedBytes = snapshot.physicalPageUsedBytesCopy();
        final byte[] payload = snapshot.payloadCopy();
        validatePersistentTerms(fieldIds, termHashHighs, termHashLows, firstSliceIndexes, sliceCounts, postingCounts);
        final ResidentPostingSliceDirectory slices = buildPersistentSliceDirectory(snapshot);
        slices.validateAgainstPayload(payload, physicalPageStarts, physicalPageUsedBytes, pageTargetBytes, maxDoc);
        validatePersistentTermSlices(firstSliceIndexes, sliceCounts, postingCounts, slices);
        final ResidentLayoutExplanation explanation = new ResidentLayoutExplanation(
                "compact-resident-logical-page",
                pageTargetBytes,
                fieldIds.length,
                slices.sliceCount(),
                physicalPageStarts.length,
                payload.length,
                ResidentMinimalPostingLayoutPlanner.SIGNED_TERM_ORDERING,
                ResidentMinimalPostingLayoutPlanner.CODEC_DESCRIPTION);
        return new ResidentEncodedPostingIndex(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                firstSliceIndexes,
                sliceCounts,
                postingCounts,
                postingStartsByPage(postingCounts),
                EMPTY,
                EMPTY,
                ResidentPositionMarkers.NONE,
                slices,
                payload,
                physicalPageStarts,
                physicalPageUsedBytes,
                explanation,
                snapshot.identityIndex(),
                snapshot.metadataIndex(),
                snapshot.canonicalTermEvidence(),
                snapshot.fieldLengthEvidence(),
                ResidentSealedPositionalEvidence.empty(maxDoc),
                null,
                false,
                ResidentPostingSkipDirectory.DISABLED);
    }

    /**
     * Reconstructs a resident posting index from validated G5 primary page/lane persistence.
     *
     * <p>The returned index is backed by primitive posting evidence decoded from the G5 persistent
     * payload. It does not reinterpret compact resident slice metadata.</p>
     *
     * @param pageTargetBytes G5 logical page target in bytes
     * @param maxDoc maximum local document count
     * @param fieldIds sorted field identifiers
     * @param termHashHighs high term hash words
     * @param termHashLows low term hash words
     * @param firstPageIndexes first logical page index per term
     * @param pageCounts logical page count per term
     * @param postingCounts posting count per term
     * @param pagePayloadOffsets payload region offset per logical page
     * @param pagePayloadLengths payload byte length per logical page
     * @param pagePostingCounts posting count per logical page
     * @param pageFirstLocalDocIds first local document id per logical page
     * @param pageLastLocalDocIds last local document id per logical page
     * @param physicalPageStarts diagnostic physical page starts
     * @param physicalPageUsedBytes diagnostic physical page used bytes
     * @param payload validated G5 payload-lane bytes
     * @param evidenceStarts start offsets per term in decoded evidence arrays
     * @param evidenceLocalDocIds decoded local document ids
     * @param evidenceFrequencies decoded occurrence counts
     * @param evidencePositionRecordOffsets decoded file-absolute {@code .gdbpos} record offsets,
     *        or {@code -1} for non-positional postings
     * @param identityIndex document identity metadata
     * @param metadataIndex document result metadata
     * @param canonicalTermEvidence canonical term evidence descriptor
     * @param fieldLengthEvidence authoritative field-length evidence
     * @return immutable G5-backed resident posting index
     */
    public static ResidentEncodedPostingIndex fromG5PersistentEvidence(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstPageIndexes,
            final int[] pageCounts,
            final int[] postingCounts,
            final int[] pagePayloadOffsets,
            final int[] pagePayloadLengths,
            final int[] pagePostingCounts,
            final int[] pageFirstLocalDocIds,
            final int[] pageLastLocalDocIds,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final byte[] payload,
            final int[] evidenceStarts,
            final int[] evidenceLocalDocIds,
            final int[] evidenceFrequencies,
            final int[] evidencePositionRecordOffsets,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentDocumentMetadataIndex metadataIndex,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentFieldLengthEvidence fieldLengthEvidence) {
        final int validatedPageTargetBytes = ResidentMinimalPostingLayoutPlanner.validatePageTargetBytes(pageTargetBytes);
        if (validatedPageTargetBytes < G5_PRIMARY_MINIMUM_PAGE_TARGET_BYTES) {
            throw new IllegalArgumentException("G5 page target cannot fit structural metadata and one value lane byte.");
        }
        validatePrimitiveEvidence(maxDoc, fieldIds, termHashHighs, termHashLows, evidenceStarts,
                evidenceLocalDocIds, evidenceFrequencies, postingCounts);
        validatePositionRecordOffsets(evidencePositionRecordOffsets, evidenceLocalDocIds.length);
        final int logicalPageCount = sum(pageCounts);
        final int[] deltaDocIdCodecIds = filledDocIdCodecIds(
                logicalPageCount,
                ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId());
        final int codecMask = validateG5DescriptorPages(
                logicalPageCount,
                pagePayloadOffsets,
                pagePayloadLengths,
                pagePostingCounts,
                pageFirstLocalDocIds,
                pageLastLocalDocIds,
                deltaDocIdCodecIds);
        final G5DescriptorPages descriptorPages = new G5DescriptorPages(
                Arrays.copyOf(pagePayloadOffsets, pagePayloadOffsets.length),
                Arrays.copyOf(pagePayloadLengths, pagePayloadLengths.length),
                Arrays.copyOf(pagePostingCounts, pagePostingCounts.length),
                Arrays.copyOf(pageFirstLocalDocIds, pageFirstLocalDocIds.length),
                Arrays.copyOf(pageLastLocalDocIds, pageLastLocalDocIds.length),
                deltaDocIdCodecIds,
                new int[logicalPageCount],
                new int[logicalPageCount],
                new int[logicalPageCount],
                new int[logicalPageCount],
                new int[logicalPageCount],
                new int[logicalPageCount],
                new int[logicalPageCount],
                postingStartsByPage(pagePostingCounts));
        final ResidentLayoutExplanation explanation = new ResidentLayoutExplanation(
                "g5-primary-page-lane",
                validatedPageTargetBytes,
                fieldIds.length,
                logicalPageCount,
                physicalPageStarts.length,
                payload.length,
                ResidentMinimalPostingLayoutPlanner.SIGNED_TERM_ORDERING,
                g5CodecDescription(codecMask));
        return new ResidentEncodedPostingIndex(
                validatedPageTargetBytes,
                maxDoc,
                Arrays.copyOf(fieldIds, fieldIds.length),
                Arrays.copyOf(termHashHighs, termHashHighs.length),
                Arrays.copyOf(termHashLows, termHashLows.length),
                Arrays.copyOf(firstPageIndexes, firstPageIndexes.length),
                Arrays.copyOf(pageCounts, pageCounts.length),
                Arrays.copyOf(postingCounts, postingCounts.length),
                Arrays.copyOf(evidenceStarts, evidenceStarts.length),
                Arrays.copyOf(evidenceLocalDocIds, evidenceLocalDocIds.length),
                Arrays.copyOf(evidenceFrequencies, evidenceFrequencies.length),
                ResidentPositionMarkers.fromDense(evidencePositionRecordOffsets),
                null,
                Arrays.copyOf(payload, payload.length),
                Arrays.copyOf(physicalPageStarts, physicalPageStarts.length),
                Arrays.copyOf(physicalPageUsedBytes, physicalPageUsedBytes.length),
                explanation,
                identityIndex,
                metadataIndex,
                canonicalTermEvidence,
                fieldLengthEvidence,
                ResidentSealedPositionalEvidence.empty(maxDoc),
                descriptorPages,
                true,
                ResidentPostingSkipDirectory.DISABLED);
    }

    /**
     * Reconstructs a G5 resident posting index by taking ownership of validated reader buffers.
     *
     * <p>The caller must create these arrays and the payload exclusively for this invocation and
     * must not read or mutate them after the method returns. The index retains them without copying.
     * This method is for the persistent reader inside the non-exported resident module; callers
     * holding mutable references must use a defensive-copy factory instead. The skip directory is
     * a performance helper only.</p>
     *
     * @param pageTargetBytes G5 logical page target in bytes
     * @param maxDoc maximum local document count
     * @param fieldIds sorted field identifiers
     * @param termHashHighs high term hash words
     * @param termHashLows low term hash words
     * @param firstPageIndexes first logical page index per term
     * @param pageCounts logical page count per term
     * @param postingCounts posting count per term
     * @param pagePayloadOffsets payload region offset per logical page
     * @param pagePayloadLengths payload byte length per logical page
     * @param pagePostingCounts posting count per logical page
     * @param pageFirstLocalDocIds first local document id per logical page
     * @param pageLastLocalDocIds last local document id per logical page
     * @param pageDocIdCodecIds document-id codec id per logical page
     * @param pageDocLaneOffsets document-id lane offsets per logical page
     * @param pageDocLaneLengths document-id lane lengths per logical page
     * @param pageValueLaneOffsets occurrence-count lane offsets per logical page
     * @param pageValueLaneLengths occurrence-count lane lengths per logical page
     * @param pagePositionModes position mode per logical page
     * @param pagePositionLaneOffsets position-reference lane offset per logical page
     * @param pagePositionLaneLengths position-reference lane length per logical page
     * @param physicalPageStarts diagnostic physical page starts
     * @param physicalPageUsedBytes diagnostic physical page used bytes
     * @param payload validated G5 payload-lane bytes
     * @param evidenceStarts start offsets per term in decoded evidence arrays
     * @param evidenceLocalDocIds decoded local document ids
     * @param evidenceFrequencies decoded occurrence counts
     * @param evidencePositionRecordOffsets owned posting markers in term and page order. Eager
     *        input may supply one entry per posting (with {@code -1} for absence), or only the
     *        entries of positional pages. Nonnegative entries address external records and
     *        values below {@code -1} identify inline records. Compact input supplies an empty
     *        array and retains markers in the encoded pages. The caller must relinquish every
     *        transferred array on return.
     * @param identityIndex document identity metadata
     * @param metadataIndex document result metadata
     * @param canonicalTermEvidence canonical term evidence descriptor
     * @param fieldLengthEvidence authoritative field-length evidence
     * @param skipDirectory trusted skip-directory metadata, or disabled
     * @return immutable G5-backed resident posting index
     */
    public static ResidentEncodedPostingIndex fromOwnedG5PersistentEvidence(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstPageIndexes,
            final int[] pageCounts,
            final int[] postingCounts,
            final int[] pagePayloadOffsets,
            final int[] pagePayloadLengths,
            final int[] pagePostingCounts,
            final int[] pageFirstLocalDocIds,
            final int[] pageLastLocalDocIds,
            final int[] pageDocIdCodecIds,
            final int[] pageDocLaneOffsets,
            final int[] pageDocLaneLengths,
            final int[] pageValueLaneOffsets,
            final int[] pageValueLaneLengths,
            final int[] pagePositionModes,
            final int[] pagePositionLaneOffsets,
            final int[] pagePositionLaneLengths,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final byte[] payload,
            final int[] evidenceStarts,
            final int[] evidenceLocalDocIds,
            final int[] evidenceFrequencies,
            final int[] evidencePositionRecordOffsets,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentDocumentMetadataIndex metadataIndex,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentFieldLengthEvidence fieldLengthEvidence,
            final ResidentPostingSkipDirectory skipDirectory) {
        final int validatedPageTargetBytes = ResidentMinimalPostingLayoutPlanner.validatePageTargetBytes(pageTargetBytes);
        if (validatedPageTargetBytes < G5_PRIMARY_MINIMUM_PAGE_TARGET_BYTES) {
            throw new IllegalArgumentException("G5 page target cannot fit structural metadata and one value lane byte.");
        }
        final int logicalPageCount = sum(pageCounts);
        final int codecMask = validateG5DescriptorPages(
                logicalPageCount,
                pagePayloadOffsets,
                pagePayloadLengths,
                pagePostingCounts,
                pageFirstLocalDocIds,
                pageLastLocalDocIds,
                pageDocIdCodecIds);
        validateG5LaneDescriptorPages(
                logicalPageCount,
                pagePayloadLengths,
                pageDocIdCodecIds,
                pageDocLaneOffsets,
                pageDocLaneLengths,
                pageValueLaneOffsets,
                pageValueLaneLengths);
        final G5DescriptorPages descriptorPages = new G5DescriptorPages(
                pagePayloadOffsets,
                pagePayloadLengths,
                pagePostingCounts,
                pageFirstLocalDocIds,
                pageLastLocalDocIds,
                pageDocIdCodecIds,
                pageDocLaneOffsets,
                pageDocLaneLengths,
                pageValueLaneOffsets,
                pageValueLaneLengths,
                pagePositionModes,
                pagePositionLaneOffsets,
                pagePositionLaneLengths,
                postingStartsByPage(pagePostingCounts));
        final ResidentLayoutExplanation explanation = new ResidentLayoutExplanation(
                "g5-primary-page-lane",
                validatedPageTargetBytes,
                fieldIds.length,
                logicalPageCount,
                physicalPageStarts.length,
                payload.length,
                ResidentMinimalPostingLayoutPlanner.SIGNED_TERM_ORDERING,
                g5CodecDescription(codecMask));
        return new ResidentEncodedPostingIndex(
                validatedPageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                firstPageIndexes,
                pageCounts,
                postingCounts,
                evidenceStarts,
                evidenceLocalDocIds,
                evidenceFrequencies,
                ResidentPositionMarkers.fromPages(evidencePositionRecordOffsets, pagePostingCounts, pagePositionModes, evidenceLocalDocIds.length),
                null,
                payload,
                physicalPageStarts,
                physicalPageUsedBytes,
                explanation,
                identityIndex,
                metadataIndex,
                canonicalTermEvidence,
                fieldLengthEvidence,
                ResidentSealedPositionalEvidence.empty(maxDoc),
                descriptorPages,
                true,
                skipDirectory);
    }

    /**
     * Reconstructs a G5 resident posting index without field-length evidence.
     *
     * <p>This compatibility overload is retained for white-box tests and benchmarks that construct
     * posting-only G5 evidence. Reopened G7b0 persistent barrels use the overload that supplies
     * field-length evidence.</p>
     *
     * @param pageTargetBytes G5 logical page target in bytes
     * @param maxDoc maximum local document count
     * @param fieldIds sorted field identifiers
     * @param termHashHighs high term hash words
     * @param termHashLows low term hash words
     * @param firstPageIndexes first logical page index per term
     * @param pageCounts logical page count per term
     * @param postingCounts posting count per term
     * @param pagePayloadOffsets payload region offset per logical page
     * @param pagePayloadLengths payload byte length per logical page
     * @param pagePostingCounts posting count per logical page
     * @param pageFirstLocalDocIds first local document id per logical page
     * @param pageLastLocalDocIds last local document id per logical page
     * @param physicalPageStarts diagnostic physical page starts
     * @param physicalPageUsedBytes diagnostic physical page used bytes
     * @param payload validated G5 payload-lane bytes
     * @param evidenceStarts start offsets per term in decoded evidence arrays
     * @param evidenceLocalDocIds decoded local document ids
     * @param evidenceFrequencies decoded occurrence counts
     * @param evidencePositionRecordOffsets decoded file-absolute {@code .gdbpos} record offsets,
     *        or {@code -1} for non-positional postings
     * @param identityIndex document identity metadata
     * @param metadataIndex document result metadata
     * @param canonicalTermEvidence canonical term evidence descriptor
     * @return immutable G5-backed resident posting index with unavailable field-length evidence
     */
    public static ResidentEncodedPostingIndex fromG5PersistentEvidence(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstPageIndexes,
            final int[] pageCounts,
            final int[] postingCounts,
            final int[] pagePayloadOffsets,
            final int[] pagePayloadLengths,
            final int[] pagePostingCounts,
            final int[] pageFirstLocalDocIds,
            final int[] pageLastLocalDocIds,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final byte[] payload,
            final int[] evidenceStarts,
            final int[] evidenceLocalDocIds,
            final int[] evidenceFrequencies,
            final int[] evidencePositionRecordOffsets,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentDocumentMetadataIndex metadataIndex,
            final ResidentCanonicalTermEvidence canonicalTermEvidence) {
        return fromG5PersistentEvidence(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                firstPageIndexes,
                pageCounts,
                postingCounts,
                pagePayloadOffsets,
                pagePayloadLengths,
                pagePostingCounts,
                pageFirstLocalDocIds,
                pageLastLocalDocIds,
                physicalPageStarts,
                physicalPageUsedBytes,
                payload,
                evidenceStarts,
                evidenceLocalDocIds,
                evidenceFrequencies,
                evidencePositionRecordOffsets,
                identityIndex,
                metadataIndex,
                canonicalTermEvidence,
                ResidentFieldLengthEvidence.unavailable(maxDoc));
    }

    static ResidentEncodedPostingIndex fromSortedEvidence(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] starts,
            final int[] localDocIds,
            final int[] frequencies) {
        return fromSortedEvidence(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                starts,
                localDocIds,
                frequencies,
                ResidentCanonicalTermEvidence.EMPTY,
                ResidentSealedPositionalEvidence.empty(maxDoc));
    }

    static ResidentEncodedPostingIndex fromSortedEvidence(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] starts,
            final int[] localDocIds,
            final int[] frequencies,
            final ResidentFieldTermKeyLookupPolicy fieldTermKeyLookupPolicy) {
        return fromSortedEvidence(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                starts,
                localDocIds,
                frequencies,
                ResidentCanonicalTermEvidence.EMPTY,
                ResidentSealedPositionalEvidence.empty(maxDoc),
                ResidentPositionalFieldSet.EMPTY,
                fieldTermKeyLookupPolicy);
    }

    static ResidentEncodedPostingIndex fromSortedEvidence(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] starts,
            final int[] localDocIds,
            final int[] frequencies,
            final ResidentCanonicalTermEvidence canonicalTermEvidence) {
        return fromSortedEvidence(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                starts,
                localDocIds,
                frequencies,
                canonicalTermEvidence,
                ResidentSealedPositionalEvidence.empty(maxDoc));
    }

    static ResidentEncodedPostingIndex fromSortedEvidence(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] starts,
            final int[] localDocIds,
            final int[] frequencies,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentSealedPositionalEvidence positionalEvidence) {
        return fromSortedEvidence(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                starts,
                localDocIds,
                frequencies,
                canonicalTermEvidence,
                positionalEvidence,
                ResidentPositionalFieldSet.fromEvidence(positionalEvidence));
    }

    static ResidentEncodedPostingIndex fromSortedEvidence(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] starts,
            final int[] localDocIds,
            final int[] frequencies,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentSealedPositionalEvidence positionalEvidence,
            final ResidentPositionalFieldSet positionalFields) {
        return fromSortedEvidence(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                starts,
                localDocIds,
                frequencies,
                canonicalTermEvidence,
                positionalEvidence,
                positionalFields,
                ResidentFieldTermKeyLookupPolicy.DEFAULT);
    }

    static ResidentEncodedPostingIndex fromSortedEvidence(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] starts,
            final int[] localDocIds,
            final int[] frequencies,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentSealedPositionalEvidence positionalEvidence,
            final ResidentPositionalFieldSet positionalFields,
            final ResidentFieldTermKeyLookupPolicy fieldTermKeyLookupPolicy) {
        final int validatedPageTargetBytes = ResidentMinimalPostingLayoutPlanner.validatePageTargetBytes(pageTargetBytes);
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        Objects.requireNonNull(fieldIds, "fieldIds");
        Objects.requireNonNull(termHashHighs, "termHashHighs");
        Objects.requireNonNull(termHashLows, "termHashLows");
        Objects.requireNonNull(starts, "starts");
        Objects.requireNonNull(localDocIds, "localDocIds");
        Objects.requireNonNull(frequencies, "frequencies");
        Objects.requireNonNull(canonicalTermEvidence, "canonicalTermEvidence");
        Objects.requireNonNull(positionalEvidence, "positionalEvidence");
        Objects.requireNonNull(positionalFields, "positionalFields");
        Objects.requireNonNull(fieldTermKeyLookupPolicy, "fieldTermKeyLookupPolicy");
        if (positionalEvidence.maxDoc() != maxDoc) {
            throw new IllegalArgumentException("positionalEvidence maxDoc must match maxDoc.");
        }
        final int termCount = fieldIds.length;
        if (termHashHighs.length != termCount || termHashLows.length != termCount || starts.length != termCount + 1) {
            throw new IllegalArgumentException("Sorted evidence term arrays must have matching lengths.");
        }
        if (localDocIds.length != frequencies.length) {
            throw new IllegalArgumentException("Sorted evidence posting arrays must have matching lengths.");
        }
        if (starts[0] != 0 || starts[termCount] != localDocIds.length) {
            throw new IllegalArgumentException("Sorted evidence starts must cover the posting arrays exactly.");
        }
        final int[] postingCounts = new int[termCount];
        int previousFieldId = Integer.MIN_VALUE;
        long previousHigh = Long.MIN_VALUE;
        long previousLow = Long.MIN_VALUE;
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            if (fieldIds[termIndex] < 0) {
                throw new IllegalArgumentException("Sorted evidence fieldId must be non-negative.");
            }
            if (termIndex > 0 && compareKey(
                    previousFieldId,
                    previousHigh,
                    previousLow,
                    fieldIds[termIndex],
                    termHashHighs[termIndex],
                    termHashLows[termIndex]) >= 0) {
                throw new IllegalArgumentException("Sorted evidence terms must be strictly ordered by FieldTermKey.");
            }
            final int start = starts[termIndex];
            final int end = starts[termIndex + 1];
            if (start < 0 || end <= start || end > localDocIds.length) {
                throw new IllegalArgumentException("Sorted evidence term ranges must be non-empty and contiguous.");
            }
            int previousLocalDocId = -1;
            for (int index = start; index < end; index++) {
                final int localDocId = localDocIds[index];
                if (localDocId < 0 || localDocId >= maxDoc) {
                    throw new IllegalArgumentException("Sorted evidence localDocId is outside the target doc range.");
                }
                if (localDocId <= previousLocalDocId) {
                    throw new IllegalArgumentException("Sorted evidence localDocIds must be strictly increasing.");
                }
                if (frequencies[index] <= 0) {
                    throw new IllegalArgumentException("Sorted evidence frequency must be positive.");
                }
                previousLocalDocId = localDocId;
            }
            postingCounts[termIndex] = end - start;
            previousFieldId = fieldIds[termIndex];
            previousHigh = termHashHighs[termIndex];
            previousLow = termHashLows[termIndex];
        }
        validateSelectedPositionalFieldCoverage(
                positionalEvidence,
                positionalFields,
                fieldIds,
                termHashHighs,
                termHashLows,
                starts);
        final EncodedLayout encodedLayout = encodeLayout(
                validatedPageTargetBytes,
                maxDoc,
                starts,
                localDocIds,
                frequencies);
        final ResidentPostingLayoutPlan plan = ResidentMinimalPostingLayoutPlanner.plan(
                validatedPageTargetBytes,
                termCount,
                encodedLayout.slices.sliceCount(),
                encodedLayout.physicalPageStarts.length,
                encodedLayout.payload.length);
        final int[] ownedFieldIds = Arrays.copyOf(fieldIds, termCount);
        final long[] ownedTermHashHighs = Arrays.copyOf(termHashHighs, termCount);
        final long[] ownedTermHashLows = Arrays.copyOf(termHashLows, termCount);
        return new ResidentEncodedPostingIndex(
                validatedPageTargetBytes,
                maxDoc,
                ownedFieldIds,
                ownedTermHashHighs,
                ownedTermHashLows,
                encodedLayout.firstSliceIndexes,
                encodedLayout.sliceCounts,
                postingCounts,
                Arrays.copyOf(starts, starts.length),
                EMPTY,
                EMPTY,
                ResidentPositionMarkers.NONE,
                encodedLayout.slices,
                encodedLayout.payload,
                encodedLayout.physicalPageStarts,
                encodedLayout.physicalPageUsedBytes,
                plan.explanation(),
                ResidentDocumentIdentityIndex.empty(maxDoc),
                ResidentDocumentMetadataIndex.empty(maxDoc),
                canonicalTermEvidence,
                ResidentFieldLengthEvidence.unavailable(maxDoc),
                positionalEvidence,
                null,
                false,
                ResidentPostingSkipDirectory.DISABLED,
                fieldTermKeyLookupPolicy,
                null);
    }

    boolean contains(final FieldTermKey key) {
        final int termIndex = lookupTermIndex(key);
        return termIndex >= 0 && this.postingCounts[termIndex] > 0;
    }

    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    PostingListDescriptor descriptor(final FieldTermKey key) {
        final int termIndex = lookupTermIndex(key);
        if (termIndex < 0 || this.postingCounts[termIndex] == 0) {
            throw new NoSuchElementException("No encoded resident posting list exists for the supplied field-term key.");
        }
        if (this.g5PrimaryLayout) {
            return g5Descriptor(key, termIndex);
        }
        final int sliceCount = this.sliceCounts[termIndex];
        final ArrayList<PostingPageDescriptor> pages = new ArrayList<>(sliceCount);
        final ArrayList<PostingFrameDescriptor> frames = new ArrayList<>(sliceCount);
        final int firstSlice = this.firstSliceIndexes[termIndex];
        for (int localIndex = 0; localIndex < sliceCount; localIndex++) {
            final int sliceIndex = firstSlice + localIndex;
            // Public directory materialization intentionally allocates immutable descriptor records;
            // posting decode and scoring hot paths use primitive arrays and cursors instead.
            final PageRef payloadRef = new PageRef(
                    this.slices.payloadOffset(sliceIndex),
                    this.slices.payloadLength(sliceIndex));
            pages.add(new PostingPageDescriptor(
                    localIndex,
                    this.slices.firstLocalDocId(sliceIndex),
                    this.slices.lastLocalDocId(sliceIndex),
                    this.slices.postingCount(sliceIndex),
                    payloadRef,
                    this.slices.flags(sliceIndex),
                    ImpactMetadata.none()));
            frames.add(new PostingFrameDescriptor(
                    localIndex,
                    0,
                    ResidentSliceDocuments.family(this.slices.codecKind(sliceIndex)),
                    this.slices.firstLocalDocId(sliceIndex),
                    this.slices.lastLocalDocId(sliceIndex),
                    this.slices.postingCount(sliceIndex),
                    payloadRef,
                    PageRef.none(),
                    this.slices.flags(sliceIndex),
                    ImpactMetadata.none()));
        }
        return new PostingListDescriptor(key, this.postingCounts[termIndex], pages, frames);
    }

    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    private PostingListDescriptor g5Descriptor(final FieldTermKey key, final int termIndex) {
        if (this.g5DescriptorPages == null) {
            throw new IllegalStateException("G5 descriptor metadata is unavailable.");
        }
        final int pageCount = this.sliceCounts[termIndex];
        final int firstPage = this.firstSliceIndexes[termIndex];
        final ArrayList<PostingPageDescriptor> pages = new ArrayList<>(pageCount);
        final ArrayList<PostingFrameDescriptor> frames = new ArrayList<>(pageCount);
        for (int localIndex = 0; localIndex < pageCount; localIndex++) {
            final int pageIndex = firstPage + localIndex;
            final PageRef payloadRef = new PageRef(
                    this.g5DescriptorPages.payloadOffsets[pageIndex],
                    this.g5DescriptorPages.payloadLengths[pageIndex]);
            pages.add(new PostingPageDescriptor(
                    localIndex,
                    this.g5DescriptorPages.firstLocalDocIds[pageIndex],
                    this.g5DescriptorPages.lastLocalDocIds[pageIndex],
                    this.g5DescriptorPages.postingCounts[pageIndex],
                    payloadRef,
                    0,
                    ImpactMetadata.none()));
            frames.add(new PostingFrameDescriptor(
                    localIndex,
                    0,
                    ResidentG5DocIdCodecId.fromPersistentId(this.g5DescriptorPages.docIdCodecIds[pageIndex]).family(),
                    this.g5DescriptorPages.firstLocalDocIds[pageIndex],
                    this.g5DescriptorPages.lastLocalDocIds[pageIndex],
                    this.g5DescriptorPages.postingCounts[pageIndex],
                    payloadRef,
                    PageRef.none(),
                    0,
                    ImpactMetadata.none()));
        }
        return new PostingListDescriptor(key, this.postingCounts[termIndex], pages, frames);
    }

    /**
     * Returns the number of encoded field-term rows.
     *
     * <p>This method is public only for sibling packages inside this non-exported module. It is a
     * cheap metadata accessor used by persistence preflight checks; unlike
     * {@link #persistentSnapshot()}, it does not copy primitive index arrays.</p>
     *
     * @return non-negative encoded term count
     */
    public int termCount() {
        return this.fieldIds.length;
    }

    /**
     * Returns the number of semantically trusted skip-directory levels attached to this index.
     *
     * <p>This method is public only for sibling packages inside the non-exported resident module.
     * Persistent reopen uses it to retain manifest references only for skip levels that survived
     * both sidecar structural validation and posting-index semantic validation.</p>
     *
     * @return non-negative trusted skip-directory level count
     */
    public int skipDirectoryTrustedLevelCount() {
        return this.skipDirectory.levelCount();
    }

    private ResidentPostingSkipDirectory validateTrustedSkipDirectory(
            final ResidentPostingSkipDirectory candidateDirectory) {
        if (candidateDirectory == null || !candidateDirectory.enabled()) {
            return ResidentPostingSkipDirectory.DISABLED;
        }
        if (!this.g5PrimaryLayout || this.g5DescriptorPages == null) {
            return ResidentPostingSkipDirectory.DISABLED;
        }
        try {
            validateSkipDirectoryLevels(candidateDirectory);
            return candidateDirectory;
        } catch (final IllegalArgumentException exception) {
            return ResidentPostingSkipDirectory.DISABLED;
        }
    }

    private void validateSkipDirectoryLevels(final ResidentPostingSkipDirectory directory) {
        final int termCount = this.fieldIds.length;
        for (int levelIndex = 0; levelIndex < directory.levelCount(); levelIndex++) {
            final ResidentPostingSkipDirectory.Level level = directory.level(levelIndex);
            if (level.termCount() != termCount) {
                throw new IllegalArgumentException("Skip-directory term count does not match the posting index.");
            }
            for (int termIndex = 0; termIndex < termCount; termIndex++) {
                validateSkipDirectoryTerm(levelIndex, level, directory, termIndex);
            }
        }
    }

    private void validateSkipDirectoryTerm(
            final int levelIndex,
            final ResidentPostingSkipDirectory.Level level,
            final ResidentPostingSkipDirectory directory,
            final int termIndex) {
        final int start = level.entryStart(termIndex);
        final int count = level.entryCount(termIndex);
        int previousFirst = -1;
        for (int localIndex = 0; localIndex < count; localIndex++) {
            final int entryIndex = start + localIndex;
            final int first = level.firstLocalDocId(entryIndex);
            if (first <= previousFirst) {
                throw new IllegalArgumentException("Skip-directory entries are not monotonic within a term.");
            }
            if (levelIndex == 0) {
                validateLevelZeroSkipTarget(termIndex, first, level.target(entryIndex));
            } else {
                validateHigherLevelSkipTarget(directory, levelIndex, termIndex, localIndex, first, level.target(entryIndex));
            }
            previousFirst = first;
        }
    }

    private void validateLevelZeroSkipTarget(
            final int termIndex,
            final int firstLocalDocId,
            final int targetPageIndex) {
        final int firstPageIndex = this.firstSliceIndexes[termIndex];
        final int endPageIndex = Math.addExact(firstPageIndex, this.sliceCounts[termIndex]);
        if (targetPageIndex < firstPageIndex || targetPageIndex >= endPageIndex) {
            throw new IllegalArgumentException("Level-zero skip target is outside the owning term page range.");
        }
        if (this.g5DescriptorPages.firstLocalDocIds[targetPageIndex] != firstLocalDocId) {
            throw new IllegalArgumentException("Level-zero skip first localDocId does not match the target page.");
        }
    }

    private static void validateHigherLevelSkipTarget(
            final ResidentPostingSkipDirectory directory,
            final int levelIndex,
            final int termIndex,
            final int localIndex,
            final int firstLocalDocId,
            final int lowerLevelAdvanceCount) {
        final ResidentPostingSkipDirectory.Level level = directory.level(levelIndex);
        final ResidentPostingSkipDirectory.Level lower = directory.level(levelIndex - 1);
        if (lowerLevelAdvanceCount <= 0 || lowerLevelAdvanceCount > level.relativeStride()) {
            throw new IllegalArgumentException("Higher-level skip advance count is outside the configured stride.");
        }
        final int lowerLocalIndex = Math.addExact(
                Math.multiplyExact(localIndex, level.relativeStride()),
                lowerLevelAdvanceCount - 1);
        if (lowerLocalIndex < 0 || lowerLocalIndex >= lower.entryCount(termIndex)) {
            throw new IllegalArgumentException("Higher-level skip target is outside the lower-level term range.");
        }
        final int lowerEntryIndex = lower.entryStart(termIndex) + lowerLocalIndex;
        if (lower.firstLocalDocId(lowerEntryIndex) != firstLocalDocId) {
            throw new IllegalArgumentException("Higher-level skip first localDocId does not match the lower entry.");
        }
    }

    /**
     * Returns whether each posting term has authoritative sealed RAM positional evidence.
     *
     * <p>This method is public only for sibling packages inside the non-exported resident module.
     * The returned array is a defensive copy suitable for persistent G5 writer planning. It does
     * not expose term identity or mutable internal positional arrays.</p>
     *
     * @return one boolean per posting term in dictionary order
     */
    public boolean[] positionalTermSelectionCopy() {
        final boolean[] positionalTerms = new boolean[this.fieldIds.length];
        if (!this.positionalEvidence.hasPositions()) {
            return positionalTerms;
        }
        for (int positionalTermIndex = 0; positionalTermIndex < this.positionalEvidence.termCount();
                positionalTermIndex++) {
            final int postingTermIndex = lookupTermIndex(
                    this.positionalEvidence.termFieldId(positionalTermIndex),
                    this.positionalEvidence.termHashHigh(positionalTermIndex),
                    this.positionalEvidence.termHashLow(positionalTermIndex));
            if (postingTermIndex < 0) {
                throw new IllegalStateException("Sealed positional evidence references an absent posting term.");
            }
            positionalTerms[postingTermIndex] = true;
        }
        return positionalTerms;
    }

    /**
     * Returns the sealed positional record source used by persistent G5 publication.
     *
     * <p>The returned source is immutable and exposes only sequential position records, not
     * {@code FieldTermKey}, {@code localDocId}, or routing metadata. Non-positional indexes return
     * an empty source.</p>
     *
     * @return immutable positional record source
     */
    public ResidentPositionalRecordSource positionalRecordSource() {
        return this.positionalEvidence;
    }

    /**
     * Returns the compact logical page target in bytes.
     *
     * <p>This method is public only for sibling packages inside this non-exported module. It is
     * used by resident diagnostics and does not expose mutable layout storage.</p>
     *
     * @return positive compact logical page target in bytes
     */
    public int pageTargetBytes() {
        return this.pageTargetBytes;
    }

    /**
     * Returns the maximum barrel-local document id count carried by this encoded index.
     *
     * <p>This method is public only for sibling packages inside this non-exported module. It is a
     * cheap metadata accessor used by persistence and facade bridge code; unlike
     * {@link #persistentSnapshot()}, it does not copy primitive index arrays.</p>
     *
     * @return non-negative maximum local document count
     */
    public int maxDoc() {
        return this.maxDoc;
    }

    /**
     * Returns the field identifier for a sorted term row.
     *
     * <p>This method is public only for sibling packages inside this non-exported module. It is a
     * cheap metadata accessor used by persistent sidecar writers and does not copy primitive
     * arrays.</p>
     *
     * @param termIndex sorted term row
     * @return non-negative field identifier
     * @throws IllegalArgumentException if {@code termIndex} is outside the term table
     */
    public int termFieldId(final int termIndex) {
        checkTermIndex(termIndex);
        return this.fieldIds[termIndex];
    }

    /**
     * Returns the high term-hash word for a sorted term row.
     *
     * @param termIndex sorted term row
     * @return high 64 bits of the deterministic term hash
     * @throws IllegalArgumentException if {@code termIndex} is outside the term table
     */
    public long termHashHigh(final int termIndex) {
        checkTermIndex(termIndex);
        return this.termHashHighs[termIndex];
    }

    /**
     * Returns the low term-hash word for a sorted term row.
     *
     * @param termIndex sorted term row
     * @return low 64 bits of the deterministic term hash
     * @throws IllegalArgumentException if {@code termIndex} is outside the term table
     */
    public long termHashLow(final int termIndex) {
        checkTermIndex(termIndex);
        return this.termHashLows[termIndex];
    }

    /**
     * Returns the posting count for a sorted term row.
     *
     * @param termIndex sorted term row
     * @return positive posting count
     * @throws IllegalArgumentException if {@code termIndex} is outside the term table
     */
    public int termPostingCount(final int termIndex) {
        checkTermIndex(termIndex);
        return this.postingCounts[termIndex];
    }

    /**
     * Returns the number of encoded posting slices.
     *
     * <p>This method is public only for sibling packages inside this non-exported module. It is a
     * cheap metadata accessor used by persistence preflight checks.</p>
     *
     * @return non-negative posting slice count
     */
    public int sliceCount() {
        if (this.g5PrimaryLayout) {
            return sum(this.sliceCounts);
        }
        return this.slices.sliceCount();
    }

    /**
     * Returns the number of compact logical payload pages.
     *
     * <p>This method is public only for sibling packages inside this non-exported module. It is a
     * cheap metadata accessor used by persistence preflight checks.</p>
     *
     * @return non-negative physical page count
     */
    public int physicalPageCount() {
        return this.physicalPageStarts.length;
    }

    /**
     * Returns used bytes for one compact logical payload page.
     *
     * <p>This method is public only for sibling packages inside this non-exported module. It is
     * used by resident diagnostics to report page utilization without copying payload bytes.</p>
     *
     * @param physicalPageIndex zero-based compact logical page index
     * @return non-negative used byte count
     * @throws IndexOutOfBoundsException if {@code physicalPageIndex} is outside the page range
     */
    public int physicalPageUsedBytes(final int physicalPageIndex) {
        if (physicalPageIndex < 0 || physicalPageIndex >= this.physicalPageUsedBytes.length) {
            throw new IndexOutOfBoundsException("physicalPageIndex is outside the encoded page range.");
        }
        return this.physicalPageUsedBytes[physicalPageIndex];
    }

    /**
     * Returns free bytes for one compact logical payload page.
     *
     * <p>The alpha resident layout uses compact logical pages, not aligned storage pages. Free bytes
     * are therefore diagnostic page-fill slack, not persistent alignment padding.</p>
     *
     * @param physicalPageIndex zero-based compact logical page index
     * @return non-negative free byte count
     * @throws IndexOutOfBoundsException if {@code physicalPageIndex} is outside the page range
     */
    public int physicalPageFreeBytes(final int physicalPageIndex) {
        return this.pageTargetBytes - physicalPageUsedBytes(physicalPageIndex);
    }

    /**
     * Returns explicit padding bytes for one compact logical payload page.
     *
     * <p>The compact resident alpha layout does not emit persistent alignment padding, so this value
     * is currently zero after validating the page index.</p>
     *
     * @param physicalPageIndex zero-based compact logical page index
     * @return explicit padding bytes, currently zero
     * @throws IndexOutOfBoundsException if {@code physicalPageIndex} is outside the page range
     */
    public int physicalPagePaddingBytes(final int physicalPageIndex) {
        physicalPageUsedBytes(physicalPageIndex);
        return 0;
    }

    /**
     * Returns used-byte utilization for one compact logical payload page.
     *
     * @param physicalPageIndex zero-based compact logical page index
     * @return ratio in the range {@code 0.0..1.0}
     * @throws IndexOutOfBoundsException if {@code physicalPageIndex} is outside the page range
     */
    public double physicalPageUtilizationRatio(final int physicalPageIndex) {
        return (double) physicalPageUsedBytes(physicalPageIndex) / (double) this.pageTargetBytes;
    }

    /**
     * Returns the encoded posting payload byte count.
     *
     * <p>This method is public only for sibling packages inside this non-exported module. It is a
     * cheap metadata accessor used by persistence resource-bound preflight checks.</p>
     *
     * @return non-negative payload byte count
     */
    public int payloadBytes() {
        return this.payload.length;
    }

    /**
     * Returns total explicit padding bytes in the compact resident payload.
     *
     * <p>The alpha compact layout does not add alignment padding, so this value is currently zero.
     * Aligned storage remains a deferred storage policy and is not reported as implemented.</p>
     *
     * @return total explicit padding bytes, currently zero
     */
    public int paddingBytes() {
        return 0;
    }

    int slicesPerPhysicalPage(final int physicalPageIndex) {
        physicalPageUsedBytes(physicalPageIndex);
        if (this.g5PrimaryLayout) {
            return 0;
        }
        int count = 0;
        for (int sliceIndex = 0; sliceIndex < this.slices.sliceCount(); sliceIndex++) {
            if (this.slices.physicalPageIndex(sliceIndex) == physicalPageIndex) {
                count++;
            }
        }
        return count;
    }

    /**
     * Returns the symbolic compact storage interpretation used by diagnostics.
     *
     * @return compact storage interpretation
     */
    public String compactStorageInterpretation() {
        return COMPACT_RESIDENT_STORAGE_INTERPRETATION;
    }

    /**
     * Returns the symbolic aligned storage interpretation used by diagnostics.
     *
     * <p>Aligned storage is intentionally deferred for the alpha resident slice.</p>
     *
     * @return aligned storage interpretation
     */
    public String alignedStorageInterpretation() {
        return ALIGNED_STORAGE_INTERPRETATION;
    }

    int sliceTermIndex(final int sliceIndex) {
        return this.slices.termIndex(sliceIndex);
    }

    int slicePhysicalPageIndex(final int sliceIndex) {
        return this.slices.physicalPageIndex(sliceIndex);
    }

    int slicePageOffset(final int sliceIndex) {
        return this.slices.pageOffset(sliceIndex);
    }

    int slicePayloadOffset(final int sliceIndex) {
        return this.slices.payloadOffset(sliceIndex);
    }

    int slicePayloadLength(final int sliceIndex) {
        return this.slices.payloadLength(sliceIndex);
    }

    int sliceDocPayloadLength(final int sliceIndex) {
        return this.slices.docPayloadLength(sliceIndex);
    }

    int slicePostingCount(final int sliceIndex) {
        return this.slices.postingCount(sliceIndex);
    }

    int sliceCodecKind(final int sliceIndex) {
        return this.slices.codecKind(sliceIndex);
    }

    ResidentFrameDirectoryEntry frameEntry(final int sliceIndex) {
        return this.slices.frameEntry(sliceIndex);
    }

    ResidentLayoutExplanation explanation() {
        return this.explanation;
    }

    int lookupTermIndex(final FieldTermKey key) {
        Objects.requireNonNull(key, "key");
        return lookupTermIndex(key.fieldId(), key.termHashHigh(), key.termHashLow());
    }

    int lookupTermIndex(final int fieldId, final long termHashHigh, final long termHashLow) {
        final long binding = lookupTermBinding(fieldId, termHashHigh, termHashLow);
        if (binding == NO_TERM_BINDING) {
            return -1;
        }
        return termIndexFromBinding(binding);
    }

    private long lookupTermBinding(final int fieldId, final long termHashHigh, final long termHashLow) {
        if (this.fieldTermKeyFullHashLookup != null && !this.fieldTermKeyFullHashLookupDisabled.get()) {
            try {
                final int bucket = this.fieldTermKeyFullHashLookup.lookupBucket(fieldId, termHashHigh, termHashLow);
                if (bucket == ResidentFieldTermKeyFullHashLookup.MISSING_BUCKET) {
                    if (this.fieldTermKeyFullHashLookupRecordMetadataTrusted) {
                        return NO_TERM_BINDING;
                    }
                    final long fallbackBinding =
                            fallbackAcceleratorOrSortedMetadataBinding(fieldId, termHashHigh, termHashLow);
                    if (fallbackBinding != NO_TERM_BINDING) {
                        this.fieldTermKeyFullHashLookupDisabled.compareAndSet(false, true);
                    }
                    return fallbackBinding;
                }
                if (this.fieldTermKeyFullHashLookup.fieldIdAtBucket(bucket) != fieldId
                        || this.fieldTermKeyFullHashLookup.termHashHighAtBucket(bucket) != termHashHigh
                        || this.fieldTermKeyFullHashLookup.termHashLowAtBucket(bucket) != termHashLow) {
                    return fallbackAfterFullHashLocatorFailure(
                            new CorruptBarrelException(
                                    "Full-hash field-term locator returned a mismatched bucket record."),
                            fieldId,
                            termHashHigh,
                            termHashLow);
                }
                final int termIndex = this.fieldTermKeyFullHashLookup.termIndexAtBucket(bucket);
                if (termIndex < 0 || termIndex >= this.fieldIds.length) {
                    return fallbackAfterFullHashLocatorFailure(
                            new CorruptBarrelException(
                                    "Full-hash field-term locator returned an invalid term index."),
                            fieldId,
                            termHashHigh,
                            termHashLow);
                }
                if (this.fieldIds[termIndex] != fieldId
                        || this.termHashHighs[termIndex] != termHashHigh
                        || this.termHashLows[termIndex] != termHashLow) {
                    return fallbackAfterFullHashLocatorFailure(
                            new CorruptBarrelException(
                                    "Full-hash field-term locator term index does not match sorted metadata."),
                            fieldId,
                            termHashHigh,
                            termHashLow);
                }
                if (this.fieldTermKeyFullHashLookupRecordMetadataTrusted) {
                    return termBinding(bucket, termIndex);
                }
                return termBinding(SORTED_METADATA_BINDING_BUCKET, termIndex);
            } catch (final CorruptBarrelException | IllegalArgumentException | IllegalStateException
                    | UncheckedIOException exception) {
                return fallbackAfterFullHashLocatorFailure(exception, fieldId, termHashHigh, termHashLow);
            }
        }
        return fallbackAcceleratorOrSortedMetadataBinding(fieldId, termHashHigh, termHashLow);
    }

    private long fallbackAcceleratorOrSortedMetadataBinding(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        if (this.fieldTermKeyLookupAccelerator != null) {
            final int termIndex = this.fieldTermKeyLookupAccelerator.lookup(
                    fieldId,
                    termHashHigh,
                    termHashLow,
                    this.fieldIds,
                    this.termHashHighs,
                    this.termHashLows);
            return termIndex < 0 ? NO_TERM_BINDING : termBinding(SORTED_METADATA_BINDING_BUCKET, termIndex);
        }
        final int termIndex = binarySearchTermIndex(fieldId, termHashHigh, termHashLow);
        return termIndex < 0 ? NO_TERM_BINDING : termBinding(SORTED_METADATA_BINDING_BUCKET, termIndex);
    }

    private long fallbackAfterFullHashLocatorFailure(
            final RuntimeException exception,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        if (this.fieldTermKeyFullHashLookupRecordMetadataTrusted) {
            throw exception;
        }
        this.fieldTermKeyFullHashLookupDisabled.compareAndSet(false, true);
        return fallbackAcceleratorOrSortedMetadataBinding(fieldId, termHashHigh, termHashLow);
    }

    private static long termBinding(final int bucket, final int termIndex) {
        return ((long) bucket << Integer.SIZE) | ((long) termIndex & LOW_MASK);
    }

    private static int bucketFromBinding(final long binding) {
        return (int) (binding >> Integer.SIZE);
    }

    private static int termIndexFromBinding(final long binding) {
        return (int) binding;
    }

    private int postingCountForBinding(final long binding) {
        final int bucket = bucketFromBinding(binding);
        if (bucket >= 0) {
            return this.fieldTermKeyFullHashLookup.postingCountAtBucket(bucket);
        }
        return this.postingCounts[termIndexFromBinding(binding)];
    }

    private int firstSliceIndexForBinding(final long binding) {
        final int bucket = bucketFromBinding(binding);
        if (bucket >= 0) {
            return this.fieldTermKeyFullHashLookup.firstSliceIndexAtBucket(bucket);
        }
        return this.firstSliceIndexes[termIndexFromBinding(binding)];
    }

    private int sliceCountForBinding(final long binding) {
        final int bucket = bucketFromBinding(binding);
        if (bucket >= 0) {
            return this.fieldTermKeyFullHashLookup.sliceCountAtBucket(bucket);
        }
        return this.sliceCounts[termIndexFromBinding(binding)];
    }

    private int binarySearchTermIndex(final int fieldId, final long termHashHigh, final long termHashLow) {
        int low = 0;
        int high = this.fieldIds.length - 1;
        while (low <= high) {
            final int middle = (low + high) >>> 1;
            final int comparison = compareKey(
                    this.fieldIds[middle],
                    this.termHashHighs[middle],
                    this.termHashLows[middle],
                    fieldId,
                    termHashHigh,
                    termHashLow);
            if (comparison < 0) {
                low = middle + 1;
            } else if (comparison > 0) {
                high = middle - 1;
            } else {
                return middle;
            }
        }
        return -1;
    }

    boolean fieldTermKeyLookupAcceleratedForTesting() {
        return this.fieldTermKeyLookupAccelerator != null;
    }

    /**
     * Reports whether this internal index has the intermediate partial-hash field-term lookup
     * accelerator.
     *
     * <p>This method is exposed only for resident-internal verification across non-exported
     * packages. It is not part of the supported public API.</p>
     *
     * @return {@code true} when partial-hash lookup is active
     */
    public boolean fieldTermKeyPartialLookupAcceleratedForTesting() {
        return this.fieldTermKeyLookupAccelerator != null;
    }

    int fieldTermKeyLookupBucketPayloadBytesForTesting() {
        if (this.fieldTermKeyLookupAccelerator == null) {
            return 0;
        }
        return this.fieldTermKeyLookupAccelerator.bucketPayloadBytes();
    }

    /**
     * Reports whether this internal index has an accepted full-hash field-term lookup view.
     *
     * <p>This method is exposed only for resident-internal verification across non-exported
     * packages. It is not part of the supported public API.</p>
     *
     * @return {@code true} when full-hash lookup is active
     */
    public boolean fieldTermKeyFullHashLookupAcceleratedForTesting() {
        return this.fieldTermKeyFullHashLookup != null;
    }

    /**
     * Reports whether the accepted full-hash lookup view was disabled after a shallow locator
     * failure.
     *
     * <p>This method is exposed only for resident-internal verification across non-exported
     * packages. It is not part of the supported public API.</p>
     *
     * @return {@code true} when a shallow full-hash locator failure disabled lookup use
     */
    public boolean fieldTermKeyFullHashLookupDisabledForTesting() {
        return this.fieldTermKeyFullHashLookupDisabled.get();
    }

    /**
     * Returns the runtime byte footprint of the accepted full-hash field-term lookup view.
     *
     * <p>This method is exposed only for resident-internal verification and resource accounting
     * checks across non-exported packages.</p>
     *
     * @return non-negative runtime bytes for the active full-hash lookup view
     */
    public int fieldTermKeyFullHashLookupRuntimeBytesForTesting() {
        if (this.fieldTermKeyFullHashLookup == null) {
            return 0;
        }
        return this.fieldTermKeyFullHashLookup.runtimeBytes();
    }

    private void validateFullHashLookup(final ResidentFieldTermKeyFullHashLookup lookup) {
        Objects.requireNonNull(lookup, "lookup");
        final int termCount = this.fieldIds.length;
        if (lookup.termCount() != termCount) {
            throw new IllegalArgumentException("Full-hash lookup term count must match sorted metadata.");
        }
        final int spanLimit = postingSpanLimit();
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            final int bucket = lookup.lookupBucket(
                    this.fieldIds[termIndex],
                    this.termHashHighs[termIndex],
                    this.termHashLows[termIndex]);
            if (bucket == ResidentFieldTermKeyFullHashLookup.MISSING_BUCKET) {
                throw new IllegalArgumentException("Full-hash lookup is missing an authoritative term.");
            }
            if (bucket < 0 || bucket >= lookup.bucketCount()) {
                throw new IllegalArgumentException("Full-hash lookup returned a bucket outside its table.");
            }
            final int recordedTermIndex = lookup.termIndexAtBucket(bucket);
            if (recordedTermIndex < 0 || recordedTermIndex >= termCount) {
                throw new IllegalArgumentException("Full-hash lookup term index is outside sorted metadata.");
            }
            if (recordedTermIndex != termIndex) {
                throw new IllegalArgumentException("Full-hash lookup term index does not match sorted metadata.");
            }
            if (lookup.fieldIdAtBucket(bucket) != this.fieldIds[termIndex]
                    || lookup.termHashHighAtBucket(bucket) != this.termHashHighs[termIndex]
                    || lookup.termHashLowAtBucket(bucket) != this.termHashLows[termIndex]
                    || lookup.postingCountAtBucket(bucket) != this.postingCounts[termIndex]
                    || lookup.firstSliceIndexAtBucket(bucket) != this.firstSliceIndexes[termIndex]
                    || lookup.sliceCountAtBucket(bucket) != this.sliceCounts[termIndex]) {
                throw new IllegalArgumentException("Full-hash lookup record does not match sorted metadata.");
            }
            final int firstSliceIndex = lookup.firstSliceIndexAtBucket(bucket);
            final int sliceCount = lookup.sliceCountAtBucket(bucket);
            if (firstSliceIndex < 0 || sliceCount <= 0 || Math.addExact(firstSliceIndex, sliceCount) > spanLimit) {
                throw new IllegalArgumentException("Full-hash lookup posting span is outside the owner index.");
            }
        }
    }

    private void validateTrustedFullHashLookupForReopen(final ResidentFieldTermKeyFullHashLookup lookup) {
        Objects.requireNonNull(lookup, "lookup");
        final int termCount = this.fieldIds.length;
        if (lookup.termCount() != termCount) {
            throw new IllegalArgumentException("Trusted full-hash lookup term count must match sorted metadata.");
        }
        if (lookup.bucketCount() < termCount) {
            throw new IllegalArgumentException("Trusted full-hash lookup bucket count must cover all terms.");
        }
    }

    private int postingSpanLimit() {
        if (this.g5PrimaryLayout) {
            return this.g5DescriptorPages.payloadOffsets.length;
        }
        return this.slices.sliceCount();
    }

    private void validateCanonicalTermEvidence(final ResidentCanonicalTermEvidence evidence) {
        Objects.requireNonNull(evidence, "evidence");
        for (int index = 0; index < evidence.count(); index++) {
            if (postingCountForFieldTermKey(
                    evidence.fieldIdAt(index),
                    evidence.hashHighAt(index),
                    evidence.hashLowAt(index)) < 0) {
                throw new IllegalArgumentException(
                        "Canonical term evidence references a term absent from the posting dictionary.");
            }
        }
    }

    private void validatePositionalEvidence(final ResidentSealedPositionalEvidence evidence) {
        Objects.requireNonNull(evidence, "evidence");
        if (!evidence.hasPositions()) {
            return;
        }
        for (int termIndex = 0; termIndex < evidence.termCount(); termIndex++) {
            final int index = lookupTermIndex(
                    evidence.termFieldId(termIndex),
                    evidence.termHashHigh(termIndex),
                    evidence.termHashLow(termIndex));
            if (index < 0) {
                throw new IllegalArgumentException(
                        "Positional evidence references a term absent from the posting dictionary.");
            }
            validatePositionalPostingGroups(evidence, termIndex, index);
        }
    }

    private static void validateSelectedPositionalFieldCoverage(
            final ResidentSealedPositionalEvidence evidence,
            final ResidentPositionalFieldSet positionalFields,
            final int[] sourceFieldIds,
            final long[] sourceTermHashHighs,
            final long[] sourceTermHashLows,
            final int[] sourceStarts) {
        if (positionalFields.isEmpty()) {
            if (evidence.hasPositions()) {
                throw new IllegalArgumentException(
                        "Positional evidence requires an explicit positional field selection.");
            }
            return;
        }
        for (int termIndex = 0; termIndex < evidence.termCount(); termIndex++) {
            if (!positionalFields.contains(evidence.termFieldId(termIndex))) {
                throw new IllegalArgumentException(
                        "Positional evidence references a field that was not selected as positional.");
            }
        }
        for (int termIndex = 0; termIndex < sourceFieldIds.length; termIndex++) {
            if (!positionalFields.contains(sourceFieldIds[termIndex])) {
                continue;
            }
            if (sourceStarts[termIndex] == sourceStarts[termIndex + 1]) {
                continue;
            }
            if (evidence.lookupTermIndex(
                    sourceFieldIds[termIndex],
                    sourceTermHashHighs[termIndex],
                    sourceTermHashLows[termIndex]) < 0) {
                throw new IllegalArgumentException(
                        "Positional field posting evidence is missing a sealed positional term group.");
            }
        }
    }

    private void validatePositionalPostingGroups(
            final ResidentSealedPositionalEvidence evidence,
            final int positionalTermIndex,
            final int postingTermIndex) {
        final ExecutionPostingCursor cursor = executionCursorAtTermIndex(postingTermIndex, SkipUsagePolicy.DISABLED);
        final int end = evidence.postingGroupEnd(positionalTermIndex);
        for (int group = evidence.postingGroupStart(positionalTermIndex); group < end; group++) {
            if (cursor.next() != evidence.postingLocalDocId(group)) {
                throw new IllegalArgumentException("Positional evidence must cover every localDocId in the posting evidence.");
            }
            if (cursor.frequency() != evidence.postingPositionCount(group)) {
                throw new IllegalArgumentException("Posting occurrence count must match sealed unique positional count.");
            }
        }
        if (cursor.next() != ExecutionPostingCursor.NO_MORE_DOCS) {
            throw new IllegalArgumentException(
                    "Positional evidence must cover every localDocId in the posting evidence.");
        }
    }

    boolean hasLiveExternalPositionsForTerm(
            final int termIndex,
            final ResidentLocalDocIdRemapping remapping) {
        checkTermIndex(termIndex);
        Objects.requireNonNull(remapping, "remapping");
        if (compactG5Evidence()) {
            return hasCompactPositionReferenceForTerm(termIndex, remapping, true);
        }
        return this.evidencePositionRecordOffsets.any(this.evidenceStarts[termIndex], this.evidenceStarts[termIndex + 1],
                true, remapping, this.evidenceLocalDocIds);
    }

    boolean hasLivePersistentPositionsForTerm(
            final int termIndex,
            final ResidentLocalDocIdRemapping remapping) {
        checkTermIndex(termIndex);
        Objects.requireNonNull(remapping, "remapping");
        if (compactG5Evidence()) {
            return hasCompactPositionReferenceForTerm(termIndex, remapping, false);
        }
        return this.evidencePositionRecordOffsets.any(this.evidenceStarts[termIndex], this.evidenceStarts[termIndex + 1],
                false, remapping, this.evidenceLocalDocIds);
    }

    boolean hasExternalPositionsForTerm(final int termIndex) {
        checkTermIndex(termIndex);
        if (compactG5Evidence()) {
            return hasCompactPositionReferenceForTerm(termIndex, null, true);
        }
        return this.evidencePositionRecordOffsets.any(this.evidenceStarts[termIndex], this.evidenceStarts[termIndex + 1],
                true, null, this.evidenceLocalDocIds);
    }

    boolean hasPersistentPositionsForTerm(final int termIndex) {
        checkTermIndex(termIndex);
        if (compactG5Evidence()) {
            return hasCompactPositionReferenceForTerm(termIndex, null, false);
        }
        return this.evidencePositionRecordOffsets.any(this.evidenceStarts[termIndex], this.evidenceStarts[termIndex + 1],
                false, null, this.evidenceLocalDocIds);
    }

    private static void validateDocumentMaterialization(
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentDocumentMetadataIndex metadataIndex) {
        for (int localDocId = 0; localDocId < identityIndex.maxDoc(); localDocId++) {
            if (!identityIndex.hasKey(localDocId) && !metadataIndex.hasMetadata(localDocId)) {
                throw new IllegalArgumentException(
                        "Encoded document must carry a document key, document metadata, or both.");
            }
        }
    }

    private void checkTermIndex(final int termIndex) {
        if (termIndex < 0 || termIndex >= this.fieldIds.length) {
            throw new IndexOutOfBoundsException("termIndex is outside the encoded term range: " + termIndex);
        }
    }

    int firstSliceIndexAtTermIndex(final int termIndex) {
        checkTermIndex(termIndex);
        return this.firstSliceIndexes[termIndex];
    }

    int sliceCountAtTermIndex(final int termIndex) {
        checkTermIndex(termIndex);
        return this.sliceCounts[termIndex];
    }

    private void checkBoundPostingSpan(final int firstSliceIndex, final int sliceCount) {
        final int spanLimit = postingSpanLimit();
        if (firstSliceIndex < 0 || sliceCount <= 0 || firstSliceIndex > spanLimit - sliceCount) {
            throw new IllegalArgumentException("Bound posting span is outside the owner index.");
        }
    }

    private void resetReusableCursor(final ResidentReusablePostingCursor cursor, final int termIndex) {
        resetReusableCursor(
                cursor,
                termIndex,
                this.postingCounts[termIndex],
                this.firstSliceIndexes[termIndex],
                this.sliceCounts[termIndex]);
    }

    private void resetReusableCursor(final ResidentReusablePostingCursor cursor, final long binding) {
        resetReusableCursor(
                cursor,
                termIndexFromBinding(binding),
                postingCountForBinding(binding),
                firstSliceIndexForBinding(binding),
                sliceCountForBinding(binding));
    }

    private void resetReusableCursor(
            final ResidentReusablePostingCursor cursor,
            final int termIndex,
            final int postingCount,
            final int firstSliceIndex,
            final int sliceCount) {
        if (this.g5PrimaryLayout) {
            if (compactG5Evidence()) {
                if (!(cursor instanceof ResidentG5SkipExecutionPostingCursor g5Cursor)) {
                    throw new IllegalArgumentException("Reusable cursor was created by a different posting layout.");
                }
                g5Cursor.reset(termIndex, firstSliceIndex, sliceCount);
                return;
            }
            if (!(cursor instanceof ResidentArrayPostingCursor arrayCursor)) {
                throw new IllegalArgumentException("Reusable cursor was created by a different posting layout.");
            }
            arrayCursor.reset(this.evidenceStarts[termIndex], postingCount);
            return;
        }
        if (!(cursor instanceof ResidentEncodedPostingCursor encodedCursor)) {
            throw new IllegalArgumentException("Reusable cursor was created by a different posting layout.");
        }
        encodedCursor.reset(firstSliceIndex, sliceCount);
    }

    private void resetReusableCursorToExhausted(final ResidentReusablePostingCursor cursor) {
        if (cursor instanceof ResidentG5SkipExecutionPostingCursor g5Cursor) {
            g5Cursor.resetExhausted();
            return;
        }
        if (cursor instanceof ResidentArrayPostingCursor arrayCursor) {
            arrayCursor.resetExhausted();
            return;
        }
        if (cursor instanceof ResidentEncodedPostingCursor encodedCursor) {
            encodedCursor.resetExhausted();
            return;
        }
        throw new IllegalArgumentException("Reusable cursor was not created by this resident posting package.");
    }

    private static EncodedLayout encodeLayout(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] starts,
            final int[] localDocIds,
            final int[] frequencies) {
        final int termCount = starts.length - 1;
        final int[] firstSlices = new int[termCount];
        final int[] sliceCounts = new int[termCount];
        Arrays.fill(firstSlices, -1);
        final ResidentPayloadArena arena = new ResidentPayloadArena(pageTargetBytes);
        final ResidentPostingSliceDirectory.Builder sliceBuilder = new ResidentPostingSliceDirectory.Builder();
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            final int start = starts[termIndex];
            final int end = starts[termIndex + 1];
            if (start == end) {
                continue;
            }
            firstSlices[termIndex] = sliceBuilder.count();
            encodeTermSlices(termIndex, start, end, pageTargetBytes, localDocIds, frequencies, arena, sliceBuilder);
            sliceCounts[termIndex] = sliceBuilder.count() - firstSlices[termIndex];
        }
        final byte[] payload = arena.payloadCopy();
        final ResidentPostingSliceDirectory slices = sliceBuilder.build();
        final int[] physicalPageStarts = arena.pageStartsCopy();
        final int[] physicalPageUsedBytes = arena.pageUsedBytesCopy();
        slices.validateAgainstPayload(payload, physicalPageStarts, physicalPageUsedBytes, pageTargetBytes, maxDoc);
        return new EncodedLayout(
                firstSlices,
                sliceCounts,
                slices,
                payload,
                physicalPageStarts,
                physicalPageUsedBytes);
    }

    private static void encodeTermSlices(
            final int termIndex,
            final int start,
            final int end,
            final int pageTargetBytes,
            final int[] localDocIds,
            final int[] frequencies,
            final ResidentPayloadArena arena,
            final ResidentPostingSliceDirectory.Builder sliceBuilder) {
        int sliceStart = start;
        int index = start;
        int docBytes = 0;
        int frequencyBytes = 0;
        int postingsInSlice = 0;
        int sliceCapacityBytes = arena.remainingBytesForNextSlice();
        while (index < end) {
            final int docValue = postingsInSlice == 0
                    ? localDocIds[index]
                    : Math.subtractExact(localDocIds[index], localDocIds[index - 1]);
            final int nextDocBytes = ResidentDeltaPack7CodecV0.encodedLength(docValue);
            final int nextFrequencyBytes = ResidentDeltaPack7CodecV0.encodedLength(frequencies[index]);
            final int recordBytes = nextFrequencyBytes;
            if (recordBytes > pageTargetBytes) {
                throw new IllegalArgumentException("Encoded Pack7 posting record exceeds the resident page target.");
            }
            if (postingsInSlice == 0) {
                sliceCapacityBytes = arena.remainingBytesForNextSlice();
                if (recordBytes > sliceCapacityBytes) {
                    arena.startPageForNextSlice();
                    sliceCapacityBytes = arena.remainingBytesForNextSlice();
                }
            }
            final long candidateBytes = (long) frequencyBytes + nextFrequencyBytes + ResidentSliceDocuments.laneBytes(
                    localDocIds[sliceStart], localDocIds[index], postingsInSlice + 1, Math.addExact(docBytes, nextDocBytes));
            if (postingsInSlice > 0 && candidateBytes > sliceCapacityBytes) {
                appendEncodedSlice(
                        termIndex,
                        sliceStart,
                        index,
                        docBytes,
                        frequencyBytes,
                        localDocIds,
                        frequencies,
                        arena,
                        sliceBuilder);
                sliceStart = index;
                docBytes = 0;
                frequencyBytes = 0;
                postingsInSlice = 0;
                continue;
            }
            docBytes += nextDocBytes;
            frequencyBytes += nextFrequencyBytes;
            postingsInSlice++;
            index++;
        }
        appendEncodedSlice(
                termIndex,
                sliceStart,
                end,
                docBytes,
                frequencyBytes,
                localDocIds,
                frequencies,
                arena,
                sliceBuilder);
    }

    private static void appendEncodedSlice(
            final int termIndex,
            final int start,
            final int end,
            final int deltaBytes,
            final int frequencyBytes,
            final int[] localDocIds,
            final int[] frequencies,
            final ResidentPayloadArena arena,
            final ResidentPostingSliceDirectory.Builder sliceBuilder) {
        final int docBytes = ResidentSliceDocuments.laneBytes(localDocIds[start], localDocIds[end - 1],
                end - start, deltaBytes);
        final int kind = docBytes == 0 ? ResidentSliceDocuments.RANGE
                : docBytes < deltaBytes ? ResidentSliceDocuments.BITMAP : ResidentSliceDocuments.DELTA;
        final int sliceLength = Math.addExact(docBytes, frequencyBytes);
        final int payloadOffset = arena.reserveSlicePayload(sliceLength);
        final int docLimit = Math.addExact(payloadOffset, docBytes);
        final int sliceLimit = Math.addExact(payloadOffset, sliceLength);
        int docPosition = payloadOffset;
        int frequencyPosition = docLimit;
        for (int index = start; index < end; index++) {
            if (kind == ResidentSliceDocuments.DELTA) {
                final int docValue = index == start
                    ? localDocIds[index]
                    : Math.subtractExact(localDocIds[index], localDocIds[index - 1]);
                docPosition = arena.writeUnsignedInt(docValue, docPosition, docLimit);
            } else if (kind == ResidentSliceDocuments.BITMAP) {
                arena.setDocumentBit(payloadOffset, localDocIds[index] - localDocIds[start]);
            }
            frequencyPosition = arena.writeUnsignedInt(frequencies[index], frequencyPosition, sliceLimit);
        }
        if ((kind == ResidentSliceDocuments.DELTA && docPosition != docLimit) || frequencyPosition != sliceLimit) {
            throw new IllegalStateException("Encoded Pack7 slice length accounting failed.");
        }
        final int pageIndex = arena.pageCount() - 1;
        final int pageOffset = arena.pageUsedBytes(pageIndex) - sliceLength;
        sliceBuilder.add(
                termIndex,
                pageIndex,
                payloadOffset,
                pageOffset,
                sliceLength,
                docBytes,
                localDocIds[start],
                localDocIds[end - 1],
                end - start,
                kind,
                0);
    }

    static AggregatedPostings aggregatePostings(
            final ResidentBarrel barrel,
            final int[] oldToSortedOrdinals,
            final int termCount) {
        final int occurrenceCount = barrel.occurrenceCount();
        final int[] starts = new int[termCount + 1];
        if (occurrenceCount == 0) {
            return new AggregatedPostings(starts, new int[0], new int[0], new int[termCount]);
        }
        final long[] termDocPairs = new long[occurrenceCount];
        for (int index = 0; index < occurrenceCount; index++) {
            final int oldTermOrdinal = barrel.occurrenceTermOrdinalAt(index);
            if (oldTermOrdinal < 0 || oldTermOrdinal >= oldToSortedOrdinals.length) {
                throw new IllegalArgumentException("Resident occurrence references an invalid term ordinal.");
            }
            final int localDocId = barrel.occurrenceLocalDocIdAt(index);
            if (localDocId < 0 || localDocId >= barrel.localDocumentCount()) {
                throw new IllegalArgumentException("Resident occurrence references an invalid local document id.");
            }
            termDocPairs[index] = pack(oldToSortedOrdinals[oldTermOrdinal], localDocId);
        }
        Arrays.sort(termDocPairs);
        final int[] postingCounts = new int[termCount];
        int uniquePostingCount = 0;
        int index = 0;
        while (index < occurrenceCount) {
            final long pair = termDocPairs[index];
            postingCounts[term(pair)]++;
            uniquePostingCount++;
            index++;
            while (index < occurrenceCount && termDocPairs[index] == pair) {
                index++;
            }
        }
        int running = 0;
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            starts[termIndex] = running;
            running += postingCounts[termIndex];
        }
        starts[termCount] = running;
        final int[] localDocIds = new int[uniquePostingCount];
        final int[] frequencies = new int[uniquePostingCount];
        final int[] next = Arrays.copyOf(starts, starts.length);
        index = 0;
        while (index < occurrenceCount) {
            final long pair = termDocPairs[index];
            final int termIndex = term(pair);
            final int destination = next[termIndex];
            next[termIndex] = destination + 1;
            localDocIds[destination] = localDoc(pair);
            int frequency = 1;
            index++;
            while (index < occurrenceCount && termDocPairs[index] == pair) {
                frequency++;
                index++;
            }
            frequencies[destination] = frequency;
        }
        return new AggregatedPostings(starts, localDocIds, frequencies, postingCounts);
    }

    static int[] sortedTermOrdinals(final ResidentBarrel barrel) {
        final int termCount = barrel.uniqueTermCount();
        final int[] ordinals = new int[termCount];
        for (int index = 0; index < termCount; index++) {
            ordinals[index] = index;
        }
        heapSortTermOrdinals(barrel, ordinals);
        return ordinals;
    }

    static int[] oldToSortedOrdinals(final int[] sortedOldOrdinals) {
        final int[] oldToSorted = new int[sortedOldOrdinals.length];
        for (int sortedIndex = 0; sortedIndex < sortedOldOrdinals.length; sortedIndex++) {
            oldToSorted[sortedOldOrdinals[sortedIndex]] = sortedIndex;
        }
        return oldToSorted;
    }

    private static void heapSortTermOrdinals(final ResidentBarrel barrel, final int[] ordinals) {
        final int count = ordinals.length;
        for (int start = (count >>> 1) - 1; start >= 0; start--) {
            siftDownTermOrdinals(barrel, ordinals, start, count);
        }
        for (int end = count - 1; end > 0; end--) {
            swap(ordinals, 0, end);
            siftDownTermOrdinals(barrel, ordinals, 0, end);
        }
    }

    private static void siftDownTermOrdinals(
            final ResidentBarrel barrel,
            final int[] ordinals,
            final int start,
            final int end) {
        int root = start;
        while (true) {
            final int leftChild = (root << 1) + 1;
            if (leftChild >= end) {
                return;
            }
            int larger = root;
            if (lessTermOrdinal(barrel, ordinals[larger], ordinals[leftChild])) {
                larger = leftChild;
            }
            final int rightChild = leftChild + 1;
            if (rightChild < end && lessTermOrdinal(barrel, ordinals[larger], ordinals[rightChild])) {
                larger = rightChild;
            }
            if (larger == root) {
                return;
            }
            swap(ordinals, root, larger);
            root = larger;
        }
    }

    private static boolean lessTermOrdinal(final ResidentBarrel barrel, final int leftOrdinal, final int rightOrdinal) {
        return compareKey(
                barrel.termFieldIdAt(leftOrdinal),
                barrel.termHashHighAt(leftOrdinal),
                barrel.termHashLowAt(leftOrdinal),
                barrel.termFieldIdAt(rightOrdinal),
                barrel.termHashHighAt(rightOrdinal),
                barrel.termHashLowAt(rightOrdinal)) < 0;
    }

    private static ResidentPostingSliceDirectory buildPersistentSliceDirectory(
            final ResidentEncodedPostingIndexSnapshot snapshot) {
        final int[] sliceTermIndexes = snapshot.sliceTermIndexesCopy();
        final int[] slicePhysicalPageIndexes = snapshot.slicePhysicalPageIndexesCopy();
        final int[] slicePayloadOffsets = snapshot.slicePayloadOffsetsCopy();
        final int[] slicePageOffsets = snapshot.slicePageOffsetsCopy();
        final int[] slicePayloadLengths = snapshot.slicePayloadLengthsCopy();
        final int[] sliceDocPayloadLengths = snapshot.sliceDocPayloadLengthsCopy();
        final int[] sliceFirstLocalDocIds = snapshot.sliceFirstLocalDocIdsCopy();
        final int[] sliceLastLocalDocIds = snapshot.sliceLastLocalDocIdsCopy();
        final int[] slicePostingCounts = snapshot.slicePostingCountsCopy();
        final int[] sliceCodecKinds = snapshot.sliceCodecKindsCopy();
        final int[] sliceFlags = snapshot.sliceFlagsCopy();
        final ResidentPostingSliceDirectory.Builder builder = new ResidentPostingSliceDirectory.Builder();
        for (int sliceIndex = 0; sliceIndex < sliceTermIndexes.length; sliceIndex++) {
            builder.add(
                    sliceTermIndexes[sliceIndex],
                    slicePhysicalPageIndexes[sliceIndex],
                    slicePayloadOffsets[sliceIndex],
                    slicePageOffsets[sliceIndex],
                    slicePayloadLengths[sliceIndex],
                    sliceDocPayloadLengths[sliceIndex],
                    sliceFirstLocalDocIds[sliceIndex],
                    sliceLastLocalDocIds[sliceIndex],
                    slicePostingCounts[sliceIndex],
                    sliceCodecKinds[sliceIndex],
                    sliceFlags[sliceIndex]);
        }
        return builder.build();
    }

    private static void validatePrimitiveEvidence(
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] starts,
            final int[] localDocIds,
            final int[] frequencies,
            final int[] postingCounts) {
        Objects.requireNonNull(fieldIds, "fieldIds");
        Objects.requireNonNull(termHashHighs, "termHashHighs");
        Objects.requireNonNull(termHashLows, "termHashLows");
        Objects.requireNonNull(starts, "starts");
        Objects.requireNonNull(localDocIds, "localDocIds");
        Objects.requireNonNull(frequencies, "frequencies");
        Objects.requireNonNull(postingCounts, "postingCounts");
        final int termCount = fieldIds.length;
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        if (termHashHighs.length != termCount || termHashLows.length != termCount
                || starts.length != termCount + 1 || postingCounts.length != termCount) {
            throw new IllegalArgumentException("Primitive posting evidence term arrays must have matching lengths.");
        }
        if (localDocIds.length != frequencies.length || starts[0] != 0 || starts[termCount] != localDocIds.length) {
            throw new IllegalArgumentException("Primitive posting evidence starts must cover posting arrays exactly.");
        }
        int previousFieldId = Integer.MIN_VALUE;
        long previousHigh = Long.MIN_VALUE;
        long previousLow = Long.MIN_VALUE;
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            if (fieldIds[termIndex] < 0) {
                throw new IllegalArgumentException("Primitive posting evidence fieldId must be non-negative.");
            }
            if (termIndex > 0 && compareKey(
                    previousFieldId,
                    previousHigh,
                    previousLow,
                    fieldIds[termIndex],
                    termHashHighs[termIndex],
                    termHashLows[termIndex]) >= 0) {
                throw new IllegalArgumentException("Primitive posting evidence terms must be strictly ordered.");
            }
            final int start = starts[termIndex];
            final int end = starts[termIndex + 1];
            if (start < 0 || end < start || end > localDocIds.length || postingCounts[termIndex] != end - start) {
                throw new IllegalArgumentException("Primitive posting evidence term ranges are invalid.");
            }
            int previousLocalDocId = -1;
            for (int index = start; index < end; index++) {
                final int localDocId = localDocIds[index];
                if (localDocId < 0 || localDocId >= maxDoc || localDocId <= previousLocalDocId) {
                    throw new IllegalArgumentException("Primitive posting evidence localDocIds are invalid.");
                }
                if (frequencies[index] <= 0) {
                    throw new IllegalArgumentException("Primitive posting evidence frequency must be positive.");
                }
                previousLocalDocId = localDocId;
            }
            previousFieldId = fieldIds[termIndex];
            previousHigh = termHashHighs[termIndex];
            previousLow = termHashLows[termIndex];
        }
    }

    private static void validatePositionRecordOffsets(final int[] offsets, final int postingCount) {
        Objects.requireNonNull(offsets, "evidencePositionRecordOffsets");
        if (offsets.length != postingCount) {
            throw new IllegalArgumentException("Position-reference offsets must align with posting evidence.");
        }
        // Values below -1 encode inline primary-payload position record offsets.
    }

    private static int validateG5DescriptorPages(
            final int logicalPageCount,
            final int[] pagePayloadOffsets,
            final int[] pagePayloadLengths,
            final int[] pagePostingCounts,
            final int[] pageFirstLocalDocIds,
            final int[] pageLastLocalDocIds,
            final int[] pageDocIdCodecIds) {
        Objects.requireNonNull(pagePayloadOffsets, "pagePayloadOffsets");
        Objects.requireNonNull(pagePayloadLengths, "pagePayloadLengths");
        Objects.requireNonNull(pagePostingCounts, "pagePostingCounts");
        Objects.requireNonNull(pageFirstLocalDocIds, "pageFirstLocalDocIds");
        Objects.requireNonNull(pageLastLocalDocIds, "pageLastLocalDocIds");
        Objects.requireNonNull(pageDocIdCodecIds, "pageDocIdCodecIds");
        if (pagePayloadOffsets.length != logicalPageCount
                || pagePayloadLengths.length != logicalPageCount
                || pagePostingCounts.length != logicalPageCount
                || pageFirstLocalDocIds.length != logicalPageCount
                || pageLastLocalDocIds.length != logicalPageCount
                || pageDocIdCodecIds.length != logicalPageCount) {
            throw new IllegalArgumentException("G5 descriptor page arrays must match the logical page count.");
        }
        int codecMask = 0;
        for (int pageIndex = 0; pageIndex < logicalPageCount; pageIndex++) {
            if (pagePayloadOffsets[pageIndex] < 0
                    || pagePayloadLengths[pageIndex] < 0
                    || pagePostingCounts[pageIndex] <= 0
                    || pageFirstLocalDocIds[pageIndex] < 0
                    || pageLastLocalDocIds[pageIndex] < pageFirstLocalDocIds[pageIndex]
                    || !supportedG5DocIdCodecId(pageDocIdCodecIds[pageIndex])) {
                throw new IllegalArgumentException("G5 descriptor page metadata is invalid.");
            }
            codecMask |= 1 << pageDocIdCodecIds[pageIndex];
        }
        return codecMask;
    }

    private static String g5CodecDescription(final int codecMask) {
        final java.util.StringJoiner codecs = new java.util.StringJoiner(", ", "G5 [", "] with occurrence-count lane");
        for (final ResidentG5DocIdCodecId codec : ResidentG5DocIdCodecId.values()) {
            if ((codecMask & (1 << codec.persistentId())) != 0) {
                codecs.add(codec.name());
            }
        }
        return codecs.toString();
    }

    private static void validateG5LaneDescriptorPages(
            final int logicalPageCount,
            final int[] pagePayloadLengths,
            final int[] pageDocIdCodecIds,
            final int[] pageDocLaneOffsets,
            final int[] pageDocLaneLengths,
            final int[] pageValueLaneOffsets,
            final int[] pageValueLaneLengths) {
        if (pageDocIdCodecIds.length != logicalPageCount
                || pageDocLaneOffsets.length != logicalPageCount
                || pageDocLaneLengths.length != logicalPageCount
                || pageValueLaneOffsets.length != logicalPageCount
                || pageValueLaneLengths.length != logicalPageCount) {
            throw new IllegalArgumentException("G5 lane descriptor arrays must match logicalPageCount.");
        }
        for (int index = 0; index < logicalPageCount; index++) {
            final int payloadLength = pagePayloadLengths[index];
            if (pageDocLaneOffsets[index] < 0
                    || pageDocLaneLengths[index] < 0
                    || pageValueLaneOffsets[index] < 0
                    || pageValueLaneLengths[index] < 0
                    || !supportedG5DocIdCodecId(pageDocIdCodecIds[index])
                    || pageDocLaneOffsets[index] > payloadLength - pageDocLaneLengths[index]
                    || pageValueLaneOffsets[index] > payloadLength - pageValueLaneLengths[index]) {
                throw new IllegalArgumentException("G5 lane descriptor range is outside its logical page payload.");
            }
        }
    }

    private static int[] filledDocIdCodecIds(final int count, final int codecId) {
        final int[] codecIds = new int[count];
        Arrays.fill(codecIds, codecId);
        return codecIds;
    }

    private static boolean supportedG5DocIdCodecId(final int codecId) {
        return codecId == ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId()
                || codecId == ResidentG5DocIdCodecId.DOCID_BITMAP.persistentId()
                || codecId == ResidentG5DocIdCodecId.DOCID_CONTIGUOUS_ALL.persistentId();
    }

    private static int sum(final int[] values) {
        int result = 0;
        for (final int value : values) {
            if (value < 0) {
                throw new IllegalArgumentException("Count value must be non-negative: " + value);
            }
            result = Math.addExact(result, value);
        }
        return result;
    }

    private static void validatePersistentTerms(
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstSliceIndexes,
            final int[] sliceCounts,
            final int[] postingCounts) {
        int previousFieldId = Integer.MIN_VALUE;
        long previousHigh = Long.MIN_VALUE;
        long previousLow = Long.MIN_VALUE;
        for (int termIndex = 0; termIndex < fieldIds.length; termIndex++) {
            if (fieldIds[termIndex] < 0) {
                throw new IllegalArgumentException("Persistent term fieldId must be non-negative.");
            }
            if (termIndex > 0) {
                final int comparison = compareKey(
                        previousFieldId,
                        previousHigh,
                        previousLow,
                        fieldIds[termIndex],
                        termHashHighs[termIndex],
                        termHashLows[termIndex]);
                if (comparison >= 0) {
                    throw new IllegalArgumentException("Persistent term table must be sorted by unique FieldTermKey.");
                }
            }
            if (sliceCounts[termIndex] < 0) {
                throw new IllegalArgumentException("Persistent term slice count must be non-negative.");
            }
            if (postingCounts[termIndex] < 0) {
                throw new IllegalArgumentException("Persistent term posting count must be non-negative.");
            }
            if (sliceCounts[termIndex] == 0) {
                if (firstSliceIndexes[termIndex] != -1 || postingCounts[termIndex] != 0) {
                    throw new IllegalArgumentException("Empty persistent term rows must not reference slices.");
                }
            } else if (firstSliceIndexes[termIndex] < 0 || postingCounts[termIndex] <= 0) {
                throw new IllegalArgumentException("Non-empty persistent term rows must reference slices and postings.");
            }
            previousFieldId = fieldIds[termIndex];
            previousHigh = termHashHighs[termIndex];
            previousLow = termHashLows[termIndex];
        }
    }

    private static void validatePersistentTermSlices(
            final int[] firstSliceIndexes,
            final int[] sliceCounts,
            final int[] postingCounts,
            final ResidentPostingSliceDirectory slices) {
        final int sliceCount = slices.sliceCount();
        int expectedFirstSliceIndex = 0;
        for (int termIndex = 0; termIndex < firstSliceIndexes.length; termIndex++) {
            final int firstSliceIndex = firstSliceIndexes[termIndex];
            final int termSliceCount = sliceCounts[termIndex];
            if (termSliceCount == 0) {
                continue;
            }
            if (firstSliceIndex != expectedFirstSliceIndex) {
                throw new IllegalArgumentException("Persistent term slice ranges must cover the slice directory exactly.");
            }
            final int endExclusive = Math.addExact(firstSliceIndex, termSliceCount);
            if (endExclusive > sliceCount) {
                throw new IllegalArgumentException("Persistent term slice range exceeds the slice directory.");
            }
            int summedPostingCount = 0;
            for (int sliceIndex = firstSliceIndex; sliceIndex < endExclusive; sliceIndex++) {
                if (slices.termIndex(sliceIndex) != termIndex) {
                    throw new IllegalArgumentException("Persistent slice owner does not match its term row.");
                }
                if (sliceIndex > firstSliceIndex && slices.firstLocalDocId(sliceIndex) <= slices.lastLocalDocId(sliceIndex - 1)) {
                    throw new IllegalArgumentException("Persistent term slices must have strictly ordered document ranges.");
                }
                summedPostingCount = Math.addExact(summedPostingCount, slices.postingCount(sliceIndex));
            }
            if (summedPostingCount != postingCounts[termIndex]) {
                throw new IllegalArgumentException("Persistent term posting count does not match owned slices.");
            }
            expectedFirstSliceIndex = endExclusive;
        }
        if (expectedFirstSliceIndex != sliceCount) {
            throw new IllegalArgumentException("Persistent term slice ranges leave orphan slices.");
        }
    }

    private static int compareKey(
            final int leftFieldId,
            final long leftHigh,
            final long leftLow,
            final int rightFieldId,
            final long rightHigh,
            final long rightLow) {
        if (leftFieldId != rightFieldId) {
            return Integer.compare(leftFieldId, rightFieldId);
        }
        if (leftHigh != rightHigh) {
            return Long.compare(leftHigh, rightHigh);
        }
        return Long.compare(leftLow, rightLow);
    }

    private static void swap(final int[] values, final int left, final int right) {
        final int value = values[left];
        values[left] = values[right];
        values[right] = value;
    }

    private static long pack(final int termIndex, final int localDocId) {
        return ((long) termIndex << Integer.SIZE) | ((long) localDocId & LOW_MASK);
    }

    private static int term(final long pair) {
        return (int) (pair >>> Integer.SIZE);
    }

    private static int localDoc(final long pair) {
        return (int) (pair & LOW_MASK);
    }

    private int evidenceCount() {
        return this.evidenceStarts[this.evidenceStarts.length - 1];
    }

    private void checkEvidenceIndex(final int evidenceIndex) {
        final int evidenceCount = evidenceCount();
        if (evidenceIndex < 0 || evidenceIndex >= evidenceCount) {
            throw new IndexOutOfBoundsException("evidenceIndex is outside the posting evidence range: " + evidenceIndex);
        }
    }



    /**
     * Copy-free G5 primary layout metrics used by persistent publication preflight.
     *
     * @param physicalPageCount number of physical pages that the G5 primary layout will use
     * @param logicalPageCount number of logical pages that the G5 primary layout will use
     * @param payloadLength byte length of the G5 doc/value lane payload region
     */
    public record G5PrimaryLayoutMetrics(int physicalPageCount, int logicalPageCount, int payloadLength) {
    }

    /**
     * Intermediate aggregate arrays produced before final packing selection.
     *
     * @param starts start offsets per term in concatenated posting streams
     * @param localDocIds local-document ids across all aggregated postings
     * @param frequencies per-occurrence frequencies
     * @param postingCounts term-level posting counts
     */
    record AggregatedPostings(int[] starts, int[] localDocIds, int[] frequencies, int[] postingCounts) {
    }

    /**
     * Encoded posting layout snapshot returned by a planner/executor pair.
     *
     * <p>Captures ownership boundaries and physical layout metadata used to rebuild reader state.</p>
     *
     * @param firstSliceIndexes first slice index per term
     * @param sliceCounts slice counts per term
     * @param slices slice directory for frame ownership
     * @param payload packed payload bytes
     * @param physicalPageStarts byte start per physical page
     * @param physicalPageUsedBytes page occupancy after placement
     */
    private record EncodedLayout(
            int[] firstSliceIndexes,
            int[] sliceCounts,
            ResidentPostingSliceDirectory slices,
            byte[] payload,
            int[] physicalPageStarts,
            int[] physicalPageUsedBytes) {
    }



    private record G5DescriptorPages(
            int[] payloadOffsets,
            int[] payloadLengths,
            int[] postingCounts,
            int[] firstLocalDocIds,
            int[] lastLocalDocIds,
            int[] docIdCodecIds,
            int[] docLaneOffsets,
            int[] docLaneLengths,
            int[] valueLaneOffsets,
            int[] valueLaneLengths,
            int[] positionModes,
            int[] positionLaneOffsets,
            int[] positionLaneLengths,
            int[] evidenceStarts) {
    }

    private static int[] postingStartsByPage(final int[] pagePostingCounts) {
        final int[] starts = new int[pagePostingCounts.length + 1];
        for (int pageIndex = 0; pageIndex < pagePostingCounts.length; pageIndex++) {
            starts[pageIndex + 1] = Math.addExact(starts[pageIndex], pagePostingCounts[pageIndex]);
        }
        return starts;
    }
}
