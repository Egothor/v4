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

package org.egothor.kernel.resident.internal.persistence;

import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.ResidentLiveDocsRepresentationPolicy;

/**
 * Internal resource limits applied while reopening resident persistent state.
 *
 * <p>The resident M4 persistence path eagerly loads compact encoded posting payloads and liveDocs
 * bitsets into heap memory. This immutable limit set bounds that eager loading before public
 * persistent open options are introduced. The type is public only because the exported resident
 * facade package will translate future public options into this non-exported internal package.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 *
 * @param maxActiveBarrels maximum active barrels accepted in one manifest
 * @param maxBarrelTerms maximum term rows accepted in one barrel file
 * @param maxBarrelPhysicalPages maximum logical page rows accepted in one barrel file
 * @param maxBarrelSlices maximum slice rows accepted in one barrel file
 * @param maxManifestBytes maximum manifest file size in bytes
 * @param maxBarrelFileBytes maximum barrel file size in bytes
 * @param maxLiveDocsBytes maximum liveDocs file size in bytes
 * @param maxCompatibilityMetadataBytes maximum manifest compatibility metadata size in bytes
 * @param maxPayloadBytes maximum encoded posting payload bytes accepted in one barrel
 * @param maxLocalLexiconFileBytes maximum lazy local lexicon sidecar file size in bytes
 * @param maxLocalLexiconTerms maximum local lexicon term rows accepted in one sidecar
 * @param maxLocalLexiconArenaBytes maximum local lexicon canonical term byte arena size
 * @param maxLocalLexiconTermBytes maximum single canonical term byte length in a local lexicon
 * @param maxLocalLexiconEntryTableBytes maximum local lexicon fixed-width entry table size
 * @param maxLocalLexiconTempFileBytes maximum lazy local lexicon temporary file size in bytes
 * @param maxPositionsFileBytes maximum standalone {@code .gdbpos} artifact size in bytes
 * @param maxPositionRecordCount maximum sequential position records accepted in one artifact
 * @param maxPositionValueCount maximum decoded position values accepted in one artifact
 * @param maxPositionPayloadBytes maximum Pack7 position payload bytes accepted in one artifact
 * @param maxPositionsPerRecord maximum decoded positions accepted in one position record
 * @param maxPositionValue maximum accepted absolute analyzer position value
 * @param maxPositionDecodeBufferValues maximum caller-owned decode-buffer values accepted by a
 *        cursor
 * @param maxDocumentMetadataBlockBytes maximum encoded metadata block length for one document
 * @param maxDocumentMetadataArenaBytes maximum metadata arena bytes accepted in one barrel
 * @param maxDocumentMetadataDirectoryBytes maximum metadata directory bytes accepted in one barrel
 * @param maxDocumentMetadataMaterializationBytes maximum metadata payload bytes materialized for
 *        one public search result
 * @param maxTotalResidentBytes maximum total reopened resident file bytes
 * @param batchSize positive future query/decode batch size associated with the opened state
 * @param liveDocsRepresentationPolicy policy used to validate and select persistent liveDocs
 *        representations
 * @param compactG5PostingEvidence whether reopened G5 barrels retain only validated encoded
 *        posting evidence and decode selected pages on demand
 */
public record ResidentPersistentResourceBounds(
        int maxActiveBarrels,
        int maxBarrelTerms,
        int maxBarrelPhysicalPages,
        int maxBarrelSlices,
        long maxManifestBytes,
        long maxBarrelFileBytes,
        long maxLiveDocsBytes,
        long maxCompatibilityMetadataBytes,
        long maxPayloadBytes,
        long maxLocalLexiconFileBytes,
        int maxLocalLexiconTerms,
        long maxLocalLexiconArenaBytes,
        int maxLocalLexiconTermBytes,
        long maxLocalLexiconEntryTableBytes,
        long maxLocalLexiconTempFileBytes,
        long maxPositionsFileBytes,
        int maxPositionRecordCount,
        long maxPositionValueCount,
        long maxPositionPayloadBytes,
        int maxPositionsPerRecord,
        int maxPositionValue,
        int maxPositionDecodeBufferValues,
        int maxDocumentMetadataBlockBytes,
        long maxDocumentMetadataArenaBytes,
        long maxDocumentMetadataDirectoryBytes,
        long maxDocumentMetadataMaterializationBytes,
        long maxTotalResidentBytes,
        int batchSize,
        ResidentLiveDocsRepresentationPolicy liveDocsRepresentationPolicy,
        boolean compactG5PostingEvidence) {

    private static final long DEFAULT_MAX_LOCAL_LEXICON_FILE_BYTES = 256L * 1024L * 1024L;
    private static final int DEFAULT_MAX_LOCAL_LEXICON_TERMS = 4_000_000;
    private static final long DEFAULT_MAX_LOCAL_LEXICON_ARENA_BYTES = 128L * 1024L * 1024L;
    private static final int DEFAULT_MAX_LOCAL_LEXICON_TERM_BYTES = 1 * 1024 * 1024;
    private static final long DEFAULT_MAX_LOCAL_LEXICON_ENTRY_TABLE_BYTES = 128L * 1024L * 1024L;
    private static final long DEFAULT_MAX_LOCAL_LEXICON_TEMP_FILE_BYTES = 256L * 1024L * 1024L;
    private static final long DEFAULT_MAX_POSITIONS_FILE_BYTES = 1L * 1024L * 1024L * 1024L;
    private static final int DEFAULT_MAX_POSITION_RECORD_COUNT = 32_000_000;
    private static final long DEFAULT_MAX_POSITION_VALUE_COUNT = 256_000_000L;
    private static final long DEFAULT_MAX_POSITION_PAYLOAD_BYTES = 1L * 1024L * 1024L * 1024L;
    private static final int DEFAULT_MAX_POSITIONS_PER_RECORD = 1_048_576;
    private static final int DEFAULT_MAX_POSITION_VALUE = Integer.MAX_VALUE;
    private static final int DEFAULT_MAX_POSITION_DECODE_BUFFER_VALUES = 1_048_576;
    private static final int DEFAULT_MAX_DOCUMENT_METADATA_BLOCK_BYTES = 1 * 1024 * 1024;
    private static final long DEFAULT_MAX_DOCUMENT_METADATA_ARENA_BYTES = 96L * 1024L * 1024L;
    private static final long DEFAULT_MAX_DOCUMENT_METADATA_DIRECTORY_BYTES = 64L * 1024L * 1024L;
    private static final long DEFAULT_MAX_DOCUMENT_METADATA_MATERIALIZATION_BYTES = 16L * 1024L * 1024L;

    private static final ResidentPersistentResourceBounds DEFAULTS = new ResidentPersistentResourceBounds(
            1_000_000,
            16_000_000,
            16_000_000,
            32_000_000,
            64L * 1024L * 1024L,
            1L * 1024L * 1024L * 1024L,
            64L * 1024L * 1024L,
            16L * 1024L,
            1L * 1024L * 1024L * 1024L,
            DEFAULT_MAX_LOCAL_LEXICON_FILE_BYTES,
            DEFAULT_MAX_LOCAL_LEXICON_TERMS,
            DEFAULT_MAX_LOCAL_LEXICON_ARENA_BYTES,
            DEFAULT_MAX_LOCAL_LEXICON_TERM_BYTES,
            DEFAULT_MAX_LOCAL_LEXICON_ENTRY_TABLE_BYTES,
            DEFAULT_MAX_LOCAL_LEXICON_TEMP_FILE_BYTES,
            DEFAULT_MAX_POSITIONS_FILE_BYTES,
            DEFAULT_MAX_POSITION_RECORD_COUNT,
            DEFAULT_MAX_POSITION_VALUE_COUNT,
            DEFAULT_MAX_POSITION_PAYLOAD_BYTES,
            DEFAULT_MAX_POSITIONS_PER_RECORD,
            DEFAULT_MAX_POSITION_VALUE,
            DEFAULT_MAX_POSITION_DECODE_BUFFER_VALUES,
            DEFAULT_MAX_DOCUMENT_METADATA_BLOCK_BYTES,
            DEFAULT_MAX_DOCUMENT_METADATA_ARENA_BYTES,
            DEFAULT_MAX_DOCUMENT_METADATA_DIRECTORY_BYTES,
            DEFAULT_MAX_DOCUMENT_METADATA_MATERIALIZATION_BYTES,
            2L * 1024L * 1024L * 1024L,
            256,
            ResidentLiveDocsRepresentationPolicy.defaults(),
            false);

    private static final ResidentPersistentResourceBounds UNBOUNDED_INTERNAL = new ResidentPersistentResourceBounds(
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Long.MAX_VALUE,
            Long.MAX_VALUE,
            Long.MAX_VALUE,
            Long.MAX_VALUE,
            Integer.MAX_VALUE,
            Long.MAX_VALUE,
            Integer.MAX_VALUE,
            Long.MAX_VALUE,
            Integer.MAX_VALUE,
            Long.MAX_VALUE,
            Long.MAX_VALUE,
            Long.MAX_VALUE,
            Integer.MAX_VALUE,
            Long.MAX_VALUE,
            Long.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Long.MAX_VALUE,
            Long.MAX_VALUE,
            Long.MAX_VALUE,
            Long.MAX_VALUE,
            Integer.MAX_VALUE,
            new ResidentLiveDocsRepresentationPolicy(
                    true,
                    Integer.MAX_VALUE,
                    Long.MAX_VALUE,
                    Long.MAX_VALUE,
                    100),
            false);

    /**
     * Creates internal resource bounds with the default liveDocs representation policy.
     *
     * @param maxActiveBarrels maximum active barrels accepted in one manifest
     * @param maxBarrelTerms maximum term rows accepted in one barrel file
     * @param maxBarrelPhysicalPages maximum logical page rows accepted in one barrel file
     * @param maxBarrelSlices maximum slice rows accepted in one barrel file
     * @param maxManifestBytes maximum manifest file size in bytes
     * @param maxBarrelFileBytes maximum barrel file size in bytes
     * @param maxLiveDocsBytes maximum liveDocs file size and live-bitset runtime footprint in bytes
     * @param maxCompatibilityMetadataBytes maximum manifest compatibility metadata size in bytes
     * @param maxPayloadBytes maximum encoded posting payload bytes accepted in one barrel
     * @param maxTotalResidentBytes maximum total reopened resident file bytes
     * @param batchSize positive future query/decode batch size associated with the opened state
     */
    public ResidentPersistentResourceBounds(
            final int maxActiveBarrels,
            final int maxBarrelTerms,
            final int maxBarrelPhysicalPages,
            final int maxBarrelSlices,
            final long maxManifestBytes,
            final long maxBarrelFileBytes,
            final long maxLiveDocsBytes,
            final long maxCompatibilityMetadataBytes,
            final long maxPayloadBytes,
            final long maxTotalResidentBytes,
            final int batchSize) {
        this(
                maxActiveBarrels,
                maxBarrelTerms,
                maxBarrelPhysicalPages,
                maxBarrelSlices,
                maxManifestBytes,
                maxBarrelFileBytes,
                maxLiveDocsBytes,
                maxCompatibilityMetadataBytes,
                maxPayloadBytes,
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_LOCAL_LEXICON_FILE_BYTES),
                Math.min(maxBarrelTerms, DEFAULT_MAX_LOCAL_LEXICON_TERMS),
                Math.min(maxPayloadBytes, DEFAULT_MAX_LOCAL_LEXICON_ARENA_BYTES),
                DEFAULT_MAX_LOCAL_LEXICON_TERM_BYTES,
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_LOCAL_LEXICON_ENTRY_TABLE_BYTES),
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_LOCAL_LEXICON_TEMP_FILE_BYTES),
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_POSITIONS_FILE_BYTES),
                DEFAULT_MAX_POSITION_RECORD_COUNT,
                DEFAULT_MAX_POSITION_VALUE_COUNT,
                Math.min(maxPayloadBytes, DEFAULT_MAX_POSITION_PAYLOAD_BYTES),
                DEFAULT_MAX_POSITIONS_PER_RECORD,
                DEFAULT_MAX_POSITION_VALUE,
                DEFAULT_MAX_POSITION_DECODE_BUFFER_VALUES,
                DEFAULT_MAX_DOCUMENT_METADATA_BLOCK_BYTES,
                Math.min(maxPayloadBytes, DEFAULT_MAX_DOCUMENT_METADATA_ARENA_BYTES),
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_DOCUMENT_METADATA_DIRECTORY_BYTES),
                DEFAULT_MAX_DOCUMENT_METADATA_MATERIALIZATION_BYTES,
                maxTotalResidentBytes,
                batchSize,
                ResidentLiveDocsRepresentationPolicy.defaults(),
                false);
    }

    /**
     * Creates internal resource bounds with explicit liveDocs policy and derived local-lexicon
     * limits.
     *
     * @param maxActiveBarrels maximum active barrels accepted in one manifest
     * @param maxBarrelTerms maximum term rows accepted in one barrel file
     * @param maxBarrelPhysicalPages maximum logical page rows accepted in one barrel file
     * @param maxBarrelSlices maximum slice rows accepted in one barrel file
     * @param maxManifestBytes maximum manifest file size in bytes
     * @param maxBarrelFileBytes maximum barrel file size in bytes
     * @param maxLiveDocsBytes maximum liveDocs file size and live-bitset runtime footprint in bytes
     * @param maxCompatibilityMetadataBytes maximum manifest compatibility metadata size in bytes
     * @param maxPayloadBytes maximum encoded posting payload bytes accepted in one barrel
     * @param maxTotalResidentBytes maximum total reopened resident file bytes
     * @param batchSize positive future query/decode batch size associated with the opened state
     * @param liveDocsRepresentationPolicy policy used to validate persistent liveDocs
     */
    public ResidentPersistentResourceBounds(
            final int maxActiveBarrels,
            final int maxBarrelTerms,
            final int maxBarrelPhysicalPages,
            final int maxBarrelSlices,
            final long maxManifestBytes,
            final long maxBarrelFileBytes,
            final long maxLiveDocsBytes,
            final long maxCompatibilityMetadataBytes,
            final long maxPayloadBytes,
            final long maxTotalResidentBytes,
            final int batchSize,
            final ResidentLiveDocsRepresentationPolicy liveDocsRepresentationPolicy) {
        this(
                maxActiveBarrels,
                maxBarrelTerms,
                maxBarrelPhysicalPages,
                maxBarrelSlices,
                maxManifestBytes,
                maxBarrelFileBytes,
                maxLiveDocsBytes,
                maxCompatibilityMetadataBytes,
                maxPayloadBytes,
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_LOCAL_LEXICON_FILE_BYTES),
                Math.min(maxBarrelTerms, DEFAULT_MAX_LOCAL_LEXICON_TERMS),
                Math.min(maxPayloadBytes, DEFAULT_MAX_LOCAL_LEXICON_ARENA_BYTES),
                DEFAULT_MAX_LOCAL_LEXICON_TERM_BYTES,
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_LOCAL_LEXICON_ENTRY_TABLE_BYTES),
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_LOCAL_LEXICON_TEMP_FILE_BYTES),
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_POSITIONS_FILE_BYTES),
                DEFAULT_MAX_POSITION_RECORD_COUNT,
                DEFAULT_MAX_POSITION_VALUE_COUNT,
                Math.min(maxPayloadBytes, DEFAULT_MAX_POSITION_PAYLOAD_BYTES),
                DEFAULT_MAX_POSITIONS_PER_RECORD,
                DEFAULT_MAX_POSITION_VALUE,
                DEFAULT_MAX_POSITION_DECODE_BUFFER_VALUES,
                DEFAULT_MAX_DOCUMENT_METADATA_BLOCK_BYTES,
                Math.min(maxPayloadBytes, DEFAULT_MAX_DOCUMENT_METADATA_ARENA_BYTES),
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_DOCUMENT_METADATA_DIRECTORY_BYTES),
                DEFAULT_MAX_DOCUMENT_METADATA_MATERIALIZATION_BYTES,
                maxTotalResidentBytes,
                batchSize,
                liveDocsRepresentationPolicy,
                false);
    }

    /**
     * Creates internal resource bounds with explicit liveDocs policy and explicit document metadata
     * limits while deriving local-lexicon limits.
     *
     * @param maxActiveBarrels maximum active barrels accepted in one manifest
     * @param maxBarrelTerms maximum term rows accepted in one barrel file
     * @param maxBarrelPhysicalPages maximum logical page rows accepted in one barrel file
     * @param maxBarrelSlices maximum slice rows accepted in one barrel file
     * @param maxManifestBytes maximum manifest file size in bytes
     * @param maxBarrelFileBytes maximum barrel file size in bytes
     * @param maxLiveDocsBytes maximum liveDocs file size and live-bitset runtime footprint in bytes
     * @param maxCompatibilityMetadataBytes maximum manifest compatibility metadata size in bytes
     * @param maxPayloadBytes maximum encoded posting payload bytes accepted in one barrel
     * @param maxDocumentMetadataBlockBytes maximum metadata block bytes per document
     * @param maxDocumentMetadataArenaBytes maximum metadata arena bytes per barrel
     * @param maxDocumentMetadataDirectoryBytes maximum metadata directory bytes per barrel
     * @param maxDocumentMetadataMaterializationBytes maximum metadata bytes per search result
     * @param maxTotalResidentBytes maximum total reopened resident file bytes
     * @param batchSize positive future query/decode batch size associated with the opened state
     * @param liveDocsRepresentationPolicy policy used to validate persistent liveDocs
     */
    public ResidentPersistentResourceBounds(
            final int maxActiveBarrels,
            final int maxBarrelTerms,
            final int maxBarrelPhysicalPages,
            final int maxBarrelSlices,
            final long maxManifestBytes,
            final long maxBarrelFileBytes,
            final long maxLiveDocsBytes,
            final long maxCompatibilityMetadataBytes,
            final long maxPayloadBytes,
            final int maxDocumentMetadataBlockBytes,
            final long maxDocumentMetadataArenaBytes,
            final long maxDocumentMetadataDirectoryBytes,
            final long maxDocumentMetadataMaterializationBytes,
            final long maxTotalResidentBytes,
            final int batchSize,
            final ResidentLiveDocsRepresentationPolicy liveDocsRepresentationPolicy) {
        this(
                maxActiveBarrels,
                maxBarrelTerms,
                maxBarrelPhysicalPages,
                maxBarrelSlices,
                maxManifestBytes,
                maxBarrelFileBytes,
                maxLiveDocsBytes,
                maxCompatibilityMetadataBytes,
                maxPayloadBytes,
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_LOCAL_LEXICON_FILE_BYTES),
                Math.min(maxBarrelTerms, DEFAULT_MAX_LOCAL_LEXICON_TERMS),
                Math.min(maxPayloadBytes, DEFAULT_MAX_LOCAL_LEXICON_ARENA_BYTES),
                DEFAULT_MAX_LOCAL_LEXICON_TERM_BYTES,
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_LOCAL_LEXICON_ENTRY_TABLE_BYTES),
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_LOCAL_LEXICON_TEMP_FILE_BYTES),
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_POSITIONS_FILE_BYTES),
                DEFAULT_MAX_POSITION_RECORD_COUNT,
                DEFAULT_MAX_POSITION_VALUE_COUNT,
                Math.min(maxPayloadBytes, DEFAULT_MAX_POSITION_PAYLOAD_BYTES),
                DEFAULT_MAX_POSITIONS_PER_RECORD,
                DEFAULT_MAX_POSITION_VALUE,
                DEFAULT_MAX_POSITION_DECODE_BUFFER_VALUES,
                maxDocumentMetadataBlockBytes,
                maxDocumentMetadataArenaBytes,
                maxDocumentMetadataDirectoryBytes,
                maxDocumentMetadataMaterializationBytes,
                maxTotalResidentBytes,
                batchSize,
                liveDocsRepresentationPolicy,
                false);
    }

    /**
     * Creates a validated resource-bound set.
     *
     * @throws IllegalArgumentException if any bound is zero or negative
     */
    public ResidentPersistentResourceBounds {
        requirePositive("maxActiveBarrels", maxActiveBarrels);
        requirePositive("maxBarrelTerms", maxBarrelTerms);
        requirePositive("maxBarrelPhysicalPages", maxBarrelPhysicalPages);
        requirePositive("maxBarrelSlices", maxBarrelSlices);
        requirePositive("maxManifestBytes", maxManifestBytes);
        requirePositive("maxBarrelFileBytes", maxBarrelFileBytes);
        requirePositive("maxLiveDocsBytes", maxLiveDocsBytes);
        requirePositive("maxCompatibilityMetadataBytes", maxCompatibilityMetadataBytes);
        requirePositive("maxPayloadBytes", maxPayloadBytes);
        requirePositive("maxLocalLexiconFileBytes", maxLocalLexiconFileBytes);
        requirePositive("maxLocalLexiconTerms", maxLocalLexiconTerms);
        requirePositive("maxLocalLexiconArenaBytes", maxLocalLexiconArenaBytes);
        requirePositive("maxLocalLexiconTermBytes", maxLocalLexiconTermBytes);
        requirePositive("maxLocalLexiconEntryTableBytes", maxLocalLexiconEntryTableBytes);
        requirePositive("maxLocalLexiconTempFileBytes", maxLocalLexiconTempFileBytes);
        requirePositive("maxPositionsFileBytes", maxPositionsFileBytes);
        requirePositive("maxPositionRecordCount", maxPositionRecordCount);
        requirePositive("maxPositionValueCount", maxPositionValueCount);
        requirePositive("maxPositionPayloadBytes", maxPositionPayloadBytes);
        requirePositive("maxPositionsPerRecord", maxPositionsPerRecord);
        requirePositive("maxPositionDecodeBufferValues", maxPositionDecodeBufferValues);
        if (maxPositionValue < 0) {
            throw new IllegalArgumentException("maxPositionValue must be non-negative: " + maxPositionValue);
        }
        requirePositive("maxDocumentMetadataBlockBytes", maxDocumentMetadataBlockBytes);
        requirePositive("maxDocumentMetadataArenaBytes", maxDocumentMetadataArenaBytes);
        requirePositive("maxDocumentMetadataDirectoryBytes", maxDocumentMetadataDirectoryBytes);
        requirePositive("maxDocumentMetadataMaterializationBytes", maxDocumentMetadataMaterializationBytes);
        requirePositive("maxTotalResidentBytes", maxTotalResidentBytes);
        requirePositive("batchSize", batchSize);
        liveDocsRepresentationPolicy = java.util.Objects.requireNonNull(
                liveDocsRepresentationPolicy,
                "liveDocsRepresentationPolicy");
    }

    /**
     * Returns conservative default bounds for the internal resident persistent facade bridge.
     *
     * @return default internal resource limits
     */
    public static ResidentPersistentResourceBounds defaults() {
        return DEFAULTS;
    }

    /**
     * Returns bounds with the requested validated G5 posting retention policy.
     *
     * <p>The policy is runtime-only and does not alter persistent file limits, bytes, or format.
     * It applies to every barrel opened under these bounds, including publication reopen.</p>
     *
     * @param compact whether to retain validated G5 posting payloads without full decoded arrays
     * @return immutable bounds with the requested policy
     */
    public ResidentPersistentResourceBounds withCompactG5PostingEvidence(final boolean compact) {
        return new ResidentPersistentResourceBounds(
                this.maxActiveBarrels,
                this.maxBarrelTerms,
                this.maxBarrelPhysicalPages,
                this.maxBarrelSlices,
                this.maxManifestBytes,
                this.maxBarrelFileBytes,
                this.maxLiveDocsBytes,
                this.maxCompatibilityMetadataBytes,
                this.maxPayloadBytes,
                this.maxLocalLexiconFileBytes,
                this.maxLocalLexiconTerms,
                this.maxLocalLexiconArenaBytes,
                this.maxLocalLexiconTermBytes,
                this.maxLocalLexiconEntryTableBytes,
                this.maxLocalLexiconTempFileBytes,
                this.maxPositionsFileBytes,
                this.maxPositionRecordCount,
                this.maxPositionValueCount,
                this.maxPositionPayloadBytes,
                this.maxPositionsPerRecord,
                this.maxPositionValue,
                this.maxPositionDecodeBufferValues,
                this.maxDocumentMetadataBlockBytes,
                this.maxDocumentMetadataArenaBytes,
                this.maxDocumentMetadataDirectoryBytes,
                this.maxDocumentMetadataMaterializationBytes,
                this.maxTotalResidentBytes,
                this.batchSize,
                this.liveDocsRepresentationPolicy,
                compact);
    }

    static ResidentPersistentResourceBounds unboundedInternal() {
        return UNBOUNDED_INTERNAL;
    }

    void validateActiveBarrelCount(final int count) {
        validateNonNegativeCount("active barrel count", count);
        if (count > this.maxActiveBarrels) {
            throw corrupt("Persistent manifest active barrel count exceeds the configured resource limit.");
        }
    }

    void validateBarrelTermCount(final int count) {
        validateNonNegativeCount("barrel term count", count);
        if (count > this.maxBarrelTerms) {
            throw corrupt("Persistent barrel term count exceeds the configured resource limit.");
        }
    }

    void validateBarrelPhysicalPageCount(final int count) {
        validateNonNegativeCount("barrel physical page count", count);
        if (count > this.maxBarrelPhysicalPages) {
            throw corrupt("Persistent barrel logical page count exceeds the configured resource limit.");
        }
    }

    void validateBarrelSliceCount(final int count) {
        validateNonNegativeCount("barrel slice count", count);
        if (count > this.maxBarrelSlices) {
            throw corrupt("Persistent barrel slice count exceeds the configured resource limit.");
        }
    }

    void validateManifestBytes(final long bytes) {
        validateNonNegativeBytes("manifest bytes", bytes);
        if (bytes > this.maxManifestBytes) {
            throw corrupt("Persistent manifest file exceeds the configured byte limit.");
        }
    }

    void validateBarrelFileBytes(final long bytes) {
        validateNonNegativeBytes("barrel file bytes", bytes);
        if (bytes > this.maxBarrelFileBytes) {
            throw corrupt("Persistent barrel file exceeds the configured byte limit.");
        }
    }

    void validateLiveDocsBytes(final long bytes) {
        validateNonNegativeBytes("liveDocs file bytes", bytes);
        if (bytes > this.maxLiveDocsBytes) {
            throw corrupt("Persistent liveDocs file exceeds the configured byte limit.");
        }
    }

    void validateCompatibilityMetadataBytes(final long bytes) {
        validateNonNegativeBytes("compatibility metadata bytes", bytes);
        if (bytes > this.maxCompatibilityMetadataBytes) {
            throw corrupt("Persistent compatibility metadata exceeds the configured byte limit.");
        }
    }

    void validateLiveDocsRuntimeBytes(final int maxDoc) {
        validateLiveDocsBitsetRuntimeBytes(maxDoc);
    }

    /**
     * Validates the heap footprint of a materialized live-bitset view for the supplied
     * {@code maxDoc}.
     *
     * @param maxDoc local document count represented by the bitset
     * @throws CorruptBarrelException if the materialized bitset would exceed the configured
     *         liveDocs byte limit
     */
    public void validateLiveDocsBitsetRuntimeBytes(final int maxDoc) {
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        final long wordCount = ((long) maxDoc + 63L) >>> 6;
        final long runtimeBytes = Math.multiplyExact(wordCount, (long) Long.BYTES);
        if (runtimeBytes > this.maxLiveDocsBytes) {
            throw corrupt("Persistent liveDocs logical bitset footprint exceeds the configured byte limit.");
        }
    }

    /**
     * Validates both the heap footprint and persistent file length of a live-bitset representation
     * for the supplied {@code maxDoc}.
     *
     * @param maxDoc local document count represented by the bitset
     * @throws CorruptBarrelException if the materialized bitset or final liveDocs file would
     *         exceed configured limits
     */
    public void validateLiveDocsBitsetPublicationBytes(final int maxDoc) {
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        final long wordCount = ((long) maxDoc + 63L) >>> 6;
        final long payloadBytes = Math.multiplyExact(wordCount, (long) Long.BYTES);
        validateLiveDocsBytes(Math.addExact(
                Math.addExact((long) ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES, payloadBytes),
                (long) ResidentPersistentFormat.FOOTER_LENGTH_BYTES));
        validateLiveDocsBitsetRuntimeBytes(maxDoc);
    }

    /**
     * Validates the heap footprint of a dense source-to-target local document remap.
     *
     * <p>The remap is an operation-scoped merge workspace, not persistent state. It is bounded by
     * the liveDocs runtime byte budget because the workspace is derived from liveDocs and is
     * allocated only when a representation-specific sparse remap cannot be used.</p>
     *
     * @param maxDoc source local document count represented by the dense remap
     * @throws CorruptBarrelException if the dense remap would exceed the configured runtime byte
     *         limit
     */
    public void validateLocalDocIdRemapRuntimeBytes(final int maxDoc) {
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        final long runtimeBytes = Math.multiplyExact((long) maxDoc, (long) Integer.BYTES);
        if (runtimeBytes > this.maxLiveDocsBytes) {
            throw corrupt("Persistent replacement localDocId remap footprint exceeds the configured byte limit.");
        }
    }

    void validateLiveDocsDecodedListRuntimeBytes(final int deletedCount) {
        ResidentPersistentFormat.validateDocumentCount("deletedCount", deletedCount);
        if (!this.liveDocsRepresentationPolicy.allowsDecodedDeletedList(deletedCount)) {
            throw corrupt("Persistent liveDocs deleted-list runtime footprint exceeds the configured limit.");
        }
    }

    void validateLiveDocsScratchBytes(final long bytes) {
        validateNonNegativeBytes("liveDocs scratch bytes", bytes);
        if (bytes > this.liveDocsRepresentationPolicy.maxScratchBytes()) {
            throw corrupt("Persistent liveDocs scratch footprint exceeds the configured limit.");
        }
    }

    void validatePayloadBytes(final long bytes) {
        validateNonNegativeBytes("posting payload bytes", bytes);
        if (bytes > this.maxPayloadBytes) {
            throw corrupt("Persistent posting payload exceeds the configured byte limit.");
        }
    }

    void validatePostingEvidenceRuntimeBytes(final long bytes) {
        validateNonNegativeBytes("decoded posting evidence bytes", bytes);
        if (bytes > this.maxTotalResidentBytes) {
            throw corrupt("Persistent decoded posting evidence footprint exceeds the configured byte limit.");
        }
    }

    void validateCanonicalTermEvidenceEntryCount(final int count) {
        validateNonNegativeCount("canonical term evidence entry count", count);
        if (count > this.maxBarrelTerms) {
            throw corrupt("Persistent canonical term evidence entry count exceeds the configured resource limit.");
        }
    }

    void validateCanonicalTermEvidenceBytes(final long bytes) {
        validateNonNegativeBytes("canonical term evidence bytes", bytes);
        if (bytes > this.maxPayloadBytes) {
            throw corrupt("Persistent canonical term evidence byte arena exceeds the configured byte limit.");
        }
    }

    void validateFieldLengthFieldCount(final int count) {
        validateNonNegativeCount("scoring statistics field count", count);
        if (count > this.maxBarrelTerms) {
            throw corrupt("Persistent scoring statistics field count exceeds the configured resource limit.");
        }
    }

    void validateFieldLengthBytes(final long bytes) {
        validateNonNegativeBytes("scoring statistics bytes", bytes);
        if (bytes > this.maxBarrelFileBytes || bytes > this.maxTotalResidentBytes) {
            throw corrupt("Persistent scoring statistics exceeds the configured byte limit.");
        }
    }

    void validateLocalLexiconFileBytes(final long bytes) {
        validateNonNegativeBytes("local lexicon file bytes", bytes);
        if (bytes > this.maxLocalLexiconFileBytes) {
            throw corrupt("Persistent local lexicon file exceeds the configured byte limit.");
        }
    }

    void validatePositionsFileBytes(final long bytes) {
        validateNonNegativeBytes("positions artifact file bytes", bytes);
        if (bytes > this.maxPositionsFileBytes) {
            throw corrupt("Persistent positions artifact file exceeds the configured byte limit.");
        }
    }

    void validatePositionRecordCount(final long count) {
        validateNonNegativeLongCount("position record count", count);
        if (count > this.maxPositionRecordCount) {
            throw corrupt("Persistent positions artifact record count exceeds the configured resource limit.");
        }
    }

    void validatePositionValueCount(final long count) {
        validateNonNegativeLongCount("position value count", count);
        if (count > this.maxPositionValueCount) {
            throw corrupt("Persistent positions artifact value count exceeds the configured resource limit.");
        }
    }

    void validatePositionPayloadBytes(final long bytes) {
        validateNonNegativeBytes("positions payload bytes", bytes);
        if (bytes > this.maxPositionPayloadBytes) {
            throw corrupt("Persistent positions artifact payload exceeds the configured byte limit.");
        }
    }

    void validatePositionsPerRecord(final int count) {
        validateNonNegativeCount("positions per record", count);
        if (count == 0 || count > this.maxPositionsPerRecord) {
            throw corrupt("Persistent positions artifact record exceeds the configured position-count limit.");
        }
    }

    void validatePositionValue(final int position) {
        validateNonNegativeCount("position value", position);
        if (position > this.maxPositionValue) {
            throw corrupt("Persistent positions artifact position value exceeds the configured limit.");
        }
    }

    void validatePositionDecodeBufferValues(final int values) {
        validateNonNegativeCount("position decode buffer values", values);
        if (values > this.maxPositionDecodeBufferValues) {
            throw corrupt("Persistent positions cursor decode buffer exceeds the configured resource limit.");
        }
    }

    void validateLocalLexiconTempFileBytes(final long bytes) {
        validateNonNegativeBytes("local lexicon temporary file bytes", bytes);
        if (bytes > this.maxLocalLexiconTempFileBytes) {
            throw corrupt("Persistent local lexicon temporary file exceeds the configured byte limit.");
        }
    }

    void validateLocalLexiconTermCount(final int count) {
        validateNonNegativeCount("local lexicon term count", count);
        if (count > this.maxLocalLexiconTerms) {
            throw corrupt("Persistent local lexicon term count exceeds the configured resource limit.");
        }
    }

    void validateLocalLexiconArenaBytes(final long bytes) {
        validateNonNegativeBytes("local lexicon byte arena bytes", bytes);
        if (bytes > this.maxLocalLexiconArenaBytes) {
            throw corrupt("Persistent local lexicon byte arena exceeds the configured byte limit.");
        }
    }

    void validateLocalLexiconTermBytes(final int bytes) {
        validateNonNegativeCount("local lexicon term byte length", bytes);
        if (bytes == 0 || bytes > this.maxLocalLexiconTermBytes) {
            throw corrupt("Persistent local lexicon term byte length exceeds the configured limit.");
        }
    }

    void validateLocalLexiconEntryTableBytes(final long bytes) {
        validateNonNegativeBytes("local lexicon entry table bytes", bytes);
        if (bytes > this.maxLocalLexiconEntryTableBytes) {
            throw corrupt("Persistent local lexicon entry table exceeds the configured byte limit.");
        }
    }

    void validateDocumentMetadataBlockBytes(final int bytes) {
        validateNonNegativeCount("document metadata block byte length", bytes);
        if (bytes == 0 || bytes > this.maxDocumentMetadataBlockBytes) {
            throw corrupt("Persistent document metadata block length exceeds the configured byte limit.");
        }
    }

    void validateDocumentMetadataArenaBytes(final long bytes) {
        validateNonNegativeBytes("document metadata arena bytes", bytes);
        if (bytes > this.maxDocumentMetadataArenaBytes) {
            throw corrupt("Persistent document metadata arena exceeds the configured byte limit.");
        }
    }

    void validateDocumentMetadataDirectoryBytes(final long bytes) {
        validateNonNegativeBytes("document metadata directory bytes", bytes);
        if (bytes > this.maxDocumentMetadataDirectoryBytes) {
            throw corrupt("Persistent document metadata directory exceeds the configured byte limit.");
        }
    }

    void validateDocumentMetadataMaterializationBytes(final long bytes) {
        validateNonNegativeBytes("document metadata materialization bytes", bytes);
        if (bytes > this.maxDocumentMetadataMaterializationBytes) {
            throw corrupt("Search result metadata materialization exceeds the configured byte limit.");
        }
    }

    void validateTotalResidentBytes(final long bytes) {
        validateNonNegativeBytes("total resident bytes", bytes);
        if (bytes > this.maxTotalResidentBytes) {
            throw corrupt("Persistent resident file set exceeds the configured byte limit.");
        }
    }

    private static void requirePositive(final String name, final int value) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }

    private static void requirePositive(final String name, final long value) {
        if (value <= 0L) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }

    private static void validateNonNegativeCount(final String name, final int count) {
        if (count < 0) {
            throw corrupt("Persistent " + name + " is negative.");
        }
    }

    private static void validateNonNegativeLongCount(final String name, final long count) {
        if (count < 0L) {
            throw corrupt("Persistent " + name + " is negative.");
        }
    }

    private static void validateNonNegativeBytes(final String name, final long bytes) {
        if (bytes < 0L) {
            throw corrupt("Persistent " + name + " is negative.");
        }
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }
}
