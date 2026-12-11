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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.zip.CRC32C;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentMetadataIndex;
import org.egothor.kernel.resident.internal.posting.ResidentDeltaPack7CodecV0;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentFieldLengthEvidence;

/**
 * Reads and validates persisted barrel files into immutable in-memory posting snapshots.
 * <p>
 * The reader enforces header/version integrity, validates region boundaries and counts against bounds,
 * computes payload checksums, and reconstructs encoded index structures without mutating the file.
 * </p>
 */
final class ResidentPersistentBarrelReader {

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPersistentBarrelReader() {
    }

    static ResidentPersistentEncodedBarrel read(final Path file) throws IOException {
        return read(file, ResidentPersistentResourceBounds.unboundedInternal());
    }

    static ResidentPersistentEncodedBarrel read(
            final Path file,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(bounds, "bounds");
        try {
            return readValidated(file, null, bounds, bounds.compactG5PostingEvidence());
        } catch (final IllegalArgumentException | ArithmeticException exception) {
            throw new CorruptBarrelException("Persistent barrel validation failed.", exception);
        }
    }

    static ResidentPersistentEncodedBarrel read(
            final Path file,
            final ResidentPersistentBarrelFileReference expectedReference,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(expectedReference, "expectedReference");
        Objects.requireNonNull(bounds, "bounds");
        try {
            return readValidated(file, expectedReference, bounds, bounds.compactG5PostingEvidence());
        } catch (final IllegalArgumentException | ArithmeticException exception) {
            throw new CorruptBarrelException("Persistent barrel validation failed.", exception);
        }
    }

    static ResidentPersistentEncodedBarrel readCompact(
            final Path file,
            final ResidentPersistentBarrelFileReference expectedReference,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(expectedReference, "expectedReference");
        Objects.requireNonNull(bounds, "bounds");
        try {
            return readValidated(file, expectedReference, bounds, true);
        } catch (final IllegalArgumentException | ArithmeticException exception) {
            throw new CorruptBarrelException("Persistent barrel validation failed.", exception);
        }
    }

    private static ResidentPersistentEncodedBarrel readValidated(
            final Path file,
            final ResidentPersistentBarrelFileReference expectedReference,
            final ResidentPersistentResourceBounds bounds,
            final boolean compactEvidence) throws IOException {
        final ResidentPersistentBarrelFileName fileName =
                ResidentPersistentFormat.parseBarrelFileName(file.getFileName().toString());
        if (expectedReference != null && !fileName.fileName().equals(expectedReference.fileName())) {
            throw corrupt("Barrel file path does not match manifest reference.");
        }
        if (!Files.isRegularFile(file)) {
            throw corrupt("Persistent barrel reference points to a missing barrel file.");
        }
        final long actualFileLength = Files.size(file);
        bounds.validateBarrelFileBytes(actualFileLength);
        if (expectedReference != null && actualFileLength != expectedReference.fileLength()) {
            throw corrupt("Persistent barrel file length does not match manifest reference.");
        }
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            final long fileChecksum = crc32c(channel, 0L, actualFileLength);
            if (expectedReference != null && fileChecksum != expectedReference.checksumCrc32c()) {
                throw corrupt("Persistent barrel file checksum does not match manifest reference.");
            }
            final Header header = readHeader(channel, actualFileLength, bounds);
            if (header.barrelId != fileName.barrelId() || header.barrelGeneration != fileName.barrelGeneration()) {
                throw corrupt("Barrel file name does not match header identity.");
            }
            final ResidentPersistentBarrelFileReference actualReference =
                    new ResidentPersistentBarrelFileReference(
                            fileName.fileName(),
                            header.barrelId,
                            header.barrelGeneration,
                            header.maxDoc,
                            actualFileLength,
                            fileChecksum,
                            ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID,
                            ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID);
            if (expectedReference != null && !actualReference.equals(expectedReference)) {
                throw corrupt("Persistent barrel header metadata does not match manifest reference.");
            }
            bounds.validatePostingEvidenceRuntimeBytes(checkedG5DirectoryRuntimeBytes(
                    header.termCount,
                    header.physicalPageCount,
                    header.sliceCount,
                    header.payloadLength));
            final Map<ResidentPersistentRegionKind, ResidentPersistentRegion> regions =
                    readAndValidateRegions(channel, header, bounds);
            validateFooterAndChecksum(channel, regions.get(ResidentPersistentRegionKind.FOOTER));
            final TermTable termTable = readTermTable(channel, regions.get(ResidentPersistentRegionKind.TERM_TABLE),
                    header.termCount);
            final PageDirectory pageDirectory = readG5PageDirectory(
                    channel,
                    regions.get(ResidentPersistentRegionKind.PAGE_DIRECTORY),
                    header.physicalPageCount,
                    header.pageTargetBytes);
            final G5LogicalPageDirectory pageDirectoryG5 = readG5LogicalPageDirectory(
                    channel,
                    regions.get(ResidentPersistentRegionKind.SLICE_DIRECTORY),
                    header.sliceCount,
                    header.minorVersion);
            validateEmptyFrameDirectory(regions.get(ResidentPersistentRegionKind.FRAME_DIRECTORY));
            final byte[] payload = readPayload(
                    channel,
                    regions.get(ResidentPersistentRegionKind.PAYLOAD),
                    header.payloadLength);
            final ResidentDocumentIdentityIndex identityIndex = readDocumentIdentity(
                    channel,
                    regions.get(ResidentPersistentRegionKind.DOCUMENT_IDENTITY),
                    header);
            final ResidentDocumentMetadataIndex metadataIndex = readDocumentMetadata(
                    channel,
                    regions.get(ResidentPersistentRegionKind.DOCUMENT_METADATA),
                    header,
                    identityIndex,
                    bounds);
            final ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor
                    canonicalTermEvidence = ResidentPersistentCanonicalTermEvidence.readAndValidate(
                            file,
                            channel,
                            regions.get(ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE),
                            header.barrelId,
                            header.barrelGeneration,
                            actualFileLength,
                            fileChecksum,
                            bounds);
            final ResidentFieldLengthEvidence fieldLengthEvidence = ResidentPersistentFieldLengthEvidence.readAndValidate(
                    channel,
                    regions.get(ResidentPersistentRegionKind.SCORING_STATISTICS),
                    header.barrelId,
                    header.barrelGeneration,
                    header.maxDoc,
                    bounds);
            validateCanonicalTermEvidenceBelongsToTerms(canonicalTermEvidence, termTable);
            final G5DecodedEvidence decodedEvidence = decodeG5Evidence(
                    termTable,
                    pageDirectory,
                    pageDirectoryG5,
                    payload,
                    header,
                    bounds,
                    compactEvidence);
            final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.fromOwnedG5PersistentEvidence(
                    header.pageTargetBytes,
                    header.maxDoc,
                    termTable.fieldIds,
                    termTable.termHashHighs,
                    termTable.termHashLows,
                    termTable.firstSliceIndexes,
                    termTable.sliceCounts,
                    termTable.postingCounts,
                    pageDirectoryG5.payloadOffsets,
                    pageDirectoryG5.payloadLengths,
                    pageDirectoryG5.postingCounts,
                    pageDirectoryG5.firstLocalDocIds,
                    pageDirectoryG5.lastLocalDocIds,
                    pageDirectoryG5.docIdCodecIds,
                    pageDirectoryG5.docLaneOffsets,
                    pageDirectoryG5.docLaneLengths,
                    pageDirectoryG5.valueLaneOffsets,
                    pageDirectoryG5.valueLaneLengths,
                    pageDirectoryG5.positionModes,
                    pageDirectoryG5.positionReferenceLaneOffsets,
                    pageDirectoryG5.positionReferenceLaneLengths,
                    pageDirectory.starts,
                    pageDirectory.usedBytes,
                    payload,
                    decodedEvidence.starts,
                    decodedEvidence.localDocIds,
                    decodedEvidence.frequencies,
                    decodedEvidence.positionRecordOffsets,
                    identityIndex,
                    metadataIndex,
                    ResidentPersistentCanonicalTermEvidence.materialize(canonicalTermEvidence),
                    fieldLengthEvidence,
                    org.egothor.kernel.resident.internal.posting.ResidentPostingSkipDirectory.DISABLED);
            return new ResidentPersistentEncodedBarrel(
                    header.barrelId,
                    header.barrelGeneration,
                    index,
                    actualReference,
                    canonicalTermEvidence,
                    decodedEvidence.hasExternalPositionReferences);
        }
    }

    private static Header readHeader(
            final FileChannel channel,
            final long actualFileLength,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        if (actualFileLength < ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES
                + ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
            throw corrupt("Persistent barrel file is truncated before the required header and footer.");
        }
        final ByteBuffer buffer = littleEndianBuffer(ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES);
        readFully(channel, buffer, 0L);
        final int magic = buffer.getInt(0);
        if (magic != ResidentPersistentFormat.BARREL_MAGIC) {
            throw corrupt("Persistent barrel file has an invalid magic value.");
        }
        final int majorVersion = buffer.getInt(4);
        final int minorVersion = buffer.getInt(8);
        ResidentPersistentFormat.validateVersion(majorVersion, minorVersion);
        ResidentPersistentFormat.validateByteOrderMarker(buffer.getInt(12));
        final int headerLength = buffer.getInt(16);
        if (headerLength != ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES) {
            throw corrupt("Persistent barrel header length is invalid.");
        }
        final int flags = buffer.getInt(20);
        if (flags != ResidentPersistentBarrelWriter.BARREL_FLAGS) {
            throw corrupt("Persistent barrel flags are not supported.");
        }
        ResidentPersistentFormat.validateChecksumKind(buffer.getInt(24));
        final ResidentPersistentLayoutMode layoutMode = ResidentPersistentFormat.validateLayoutMode(buffer.getInt(28));
        if (layoutMode != ResidentPersistentLayoutMode.G5_PRIMARY_PAGE_LANE) {
            throw corrupt("Persistent barrel layout mode is not supported by the current G5 format.");
        }
        final long fileLength = buffer.getLong(32);
        if (fileLength != actualFileLength) {
            throw corrupt("Persistent barrel file length does not match the header.");
        }
        final long barrelId = ResidentPersistentFormat.validateNonNegativeId("barrelId", buffer.getLong(40));
        final long barrelGeneration = ResidentPersistentFormat.validateNonNegativeId(
                "barrelGeneration",
                buffer.getLong(48));
        final int maxDoc = ResidentPersistentFormat.validateDocumentCount("maxDoc", buffer.getInt(56));
        final int pageTargetBytes = ResidentPersistentFormat.validatePageTargetBytes(buffer.getInt(60));
        if (pageTargetBytes < ResidentPersistentG5PrimaryLayout.MINIMUM_PAGE_TARGET_BYTES) {
            throw corrupt("Persistent G5 page target cannot fit structural metadata and one value lane byte.");
        }
        final long regionTableOffset = buffer.getLong(64);
        final int regionCount = buffer.getInt(72);
        if (regionCount != ResidentPersistentBarrelWriter.BARREL_V0_REGION_COUNT
                && regionCount != ResidentPersistentBarrelWriter.BARREL_REGION_COUNT
                && regionCount != ResidentPersistentBarrelWriter.BARREL_WITH_CANONICAL_TERM_EVIDENCE_REGION_COUNT
                && regionCount
                != ResidentPersistentBarrelWriter.BARREL_WITH_DOCUMENT_METADATA_AND_SCORING_STATISTICS_REGION_COUNT
                && regionCount
                != ResidentPersistentBarrelWriter.BARREL_WITH_DOCUMENT_METADATA_AND_CANONICAL_TERM_EVIDENCE_REGION_COUNT
                && regionCount
                != ResidentPersistentBarrelWriter
                        .BARREL_WITH_DOCUMENT_METADATA_SCORING_STATISTICS_AND_CANONICAL_TERM_EVIDENCE_REGION_COUNT) {
            throw corrupt("Persistent barrel region count is not supported.");
        }
        final int termCount = validateNonNegativeInt("termCount", buffer.getInt(76));
        final int physicalPageCount = validateNonNegativeInt("physicalPageCount", buffer.getInt(80));
        final int sliceCount = validateNonNegativeInt("sliceCount", buffer.getInt(84));
        final int payloadLength = validateNonNegativeInt("payloadLength", buffer.getInt(88));
        bounds.validateBarrelTermCount(termCount);
        bounds.validateBarrelPhysicalPageCount(physicalPageCount);
        bounds.validateBarrelSliceCount(sliceCount);
        bounds.validatePayloadBytes(payloadLength);
        if (buffer.getInt(92) != ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID) {
            throw corrupt("Persistent barrel codec format id is not supported.");
        }
        final int layoutFormatId = buffer.getInt(96);
        if (layoutFormatId != ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID) {
            throw corrupt("Persistent barrel layout format id is not supported.");
        }
        validateReservedZero(buffer, 100, ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES);
        return new Header(
                minorVersion,
                fileLength,
                barrelId,
                barrelGeneration,
                maxDoc,
                pageTargetBytes,
                regionTableOffset,
                regionCount,
                termCount,
                physicalPageCount,
                sliceCount,
                payloadLength,
                layoutFormatId);
    }

    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    private static Map<ResidentPersistentRegionKind, ResidentPersistentRegion> readAndValidateRegions(
            final FileChannel channel,
            final Header header,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final long regionTableLength = (long) header.regionCount * ResidentPersistentBarrelWriter.REGION_RECORD_BYTES;
        final ResidentPersistentRegion regionTableRegion = new ResidentPersistentRegion(
                ResidentPersistentRegionKind.REGION_TABLE,
                header.regionTableOffset,
                regionTableLength);
        final ByteBuffer buffer = littleEndianBuffer(checkedIntLength(regionTableLength, "region table"));
        readFully(channel, buffer, header.regionTableOffset);
        final ResidentPersistentRegionKind[] expectedKinds = expectedKinds(buffer, header.regionCount);
        buffer.position(0);
        final EnumMap<ResidentPersistentRegionKind, ResidentPersistentRegion> regions =
                new EnumMap<>(ResidentPersistentRegionKind.class);
        final ArrayList<ResidentPersistentRegion> validationRegions = new ArrayList<>(expectedKinds.length + 2);
        validationRegions.add(new ResidentPersistentRegion(
                ResidentPersistentRegionKind.HEADER,
                0L,
                ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES));
        validationRegions.add(regionTableRegion);
        for (final ResidentPersistentRegionKind expectedKind : expectedKinds) {
            final int kindCode = buffer.getInt();
            final int reserved = buffer.getInt();
            if (reserved != 0) {
                throw corrupt("Persistent barrel region record has non-zero reserved bits.");
            }
            final ResidentPersistentRegionKind kind = ResidentPersistentRegionKind.fromCode(kindCode);
            if (kind != expectedKind) {
                throw corrupt("Persistent barrel regions are not in the v0 order.");
            }
            final ResidentPersistentRegion region = new ResidentPersistentRegion(kind, buffer.getLong(), buffer.getLong());
            regions.put(kind, region);
            validationRegions.add(region);
        }
        ResidentPersistentFormat.validateRegionTable(header.fileLength, validationRegions);
        validateBarrelRegionLengths(header, regions, bounds);
        validateNoGaps(validationRegions, header.fileLength);
        return regions;
    }

    private static ResidentPersistentRegionKind[] expectedKinds(final ByteBuffer buffer, final int regionCount) {
        if (regionCount == ResidentPersistentBarrelWriter.BARREL_V0_REGION_COUNT) {
            return new ResidentPersistentRegionKind[] {
                    ResidentPersistentRegionKind.TERM_TABLE,
                    ResidentPersistentRegionKind.PAGE_DIRECTORY,
                    ResidentPersistentRegionKind.SLICE_DIRECTORY,
                    ResidentPersistentRegionKind.FRAME_DIRECTORY,
                    ResidentPersistentRegionKind.PAYLOAD,
                    ResidentPersistentRegionKind.FOOTER
            };
        }
        if (regionCount == ResidentPersistentBarrelWriter.BARREL_REGION_COUNT) {
            return new ResidentPersistentRegionKind[] {
                    ResidentPersistentRegionKind.TERM_TABLE,
                    ResidentPersistentRegionKind.PAGE_DIRECTORY,
                    ResidentPersistentRegionKind.SLICE_DIRECTORY,
                    ResidentPersistentRegionKind.FRAME_DIRECTORY,
                    ResidentPersistentRegionKind.PAYLOAD,
                    ResidentPersistentRegionKind.DOCUMENT_IDENTITY,
                    ResidentPersistentRegionKind.FOOTER
            };
        }
        if (regionCount == ResidentPersistentBarrelWriter.BARREL_WITH_CANONICAL_TERM_EVIDENCE_REGION_COUNT) {
            final ResidentPersistentRegionKind seventhKind = ResidentPersistentRegionKind.fromCode(
                    buffer.getInt(6 * ResidentPersistentBarrelWriter.REGION_RECORD_BYTES));
            if (seventhKind == ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE) {
                return new ResidentPersistentRegionKind[] {
                        ResidentPersistentRegionKind.TERM_TABLE,
                        ResidentPersistentRegionKind.PAGE_DIRECTORY,
                        ResidentPersistentRegionKind.SLICE_DIRECTORY,
                        ResidentPersistentRegionKind.FRAME_DIRECTORY,
                        ResidentPersistentRegionKind.PAYLOAD,
                        ResidentPersistentRegionKind.DOCUMENT_IDENTITY,
                        ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE,
                        ResidentPersistentRegionKind.FOOTER
                };
            }
            return new ResidentPersistentRegionKind[] {
                    ResidentPersistentRegionKind.TERM_TABLE,
                    ResidentPersistentRegionKind.PAGE_DIRECTORY,
                    ResidentPersistentRegionKind.SLICE_DIRECTORY,
                    ResidentPersistentRegionKind.FRAME_DIRECTORY,
                    ResidentPersistentRegionKind.PAYLOAD,
                    ResidentPersistentRegionKind.DOCUMENT_IDENTITY,
                    ResidentPersistentRegionKind.DOCUMENT_METADATA,
                    ResidentPersistentRegionKind.FOOTER
            };
        }
        if (regionCount == ResidentPersistentBarrelWriter.BARREL_WITH_DOCUMENT_METADATA_AND_CANONICAL_TERM_EVIDENCE_REGION_COUNT) {
            final ResidentPersistentRegionKind eighthKind = ResidentPersistentRegionKind.fromCode(
                    buffer.getInt(7 * ResidentPersistentBarrelWriter.REGION_RECORD_BYTES));
            if (eighthKind == ResidentPersistentRegionKind.SCORING_STATISTICS) {
                return new ResidentPersistentRegionKind[] {
                        ResidentPersistentRegionKind.TERM_TABLE,
                        ResidentPersistentRegionKind.PAGE_DIRECTORY,
                        ResidentPersistentRegionKind.SLICE_DIRECTORY,
                        ResidentPersistentRegionKind.FRAME_DIRECTORY,
                        ResidentPersistentRegionKind.PAYLOAD,
                        ResidentPersistentRegionKind.DOCUMENT_IDENTITY,
                        ResidentPersistentRegionKind.DOCUMENT_METADATA,
                        ResidentPersistentRegionKind.SCORING_STATISTICS,
                        ResidentPersistentRegionKind.FOOTER
                };
            }
            return new ResidentPersistentRegionKind[] {
                    ResidentPersistentRegionKind.TERM_TABLE,
                    ResidentPersistentRegionKind.PAGE_DIRECTORY,
                    ResidentPersistentRegionKind.SLICE_DIRECTORY,
                    ResidentPersistentRegionKind.FRAME_DIRECTORY,
                    ResidentPersistentRegionKind.PAYLOAD,
                    ResidentPersistentRegionKind.DOCUMENT_IDENTITY,
                    ResidentPersistentRegionKind.DOCUMENT_METADATA,
                    ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE,
                    ResidentPersistentRegionKind.FOOTER
            };
        }
        return new ResidentPersistentRegionKind[] {
                ResidentPersistentRegionKind.TERM_TABLE,
                ResidentPersistentRegionKind.PAGE_DIRECTORY,
                ResidentPersistentRegionKind.SLICE_DIRECTORY,
                ResidentPersistentRegionKind.FRAME_DIRECTORY,
                ResidentPersistentRegionKind.PAYLOAD,
                ResidentPersistentRegionKind.DOCUMENT_IDENTITY,
                ResidentPersistentRegionKind.DOCUMENT_METADATA,
                ResidentPersistentRegionKind.SCORING_STATISTICS,
                ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE,
                ResidentPersistentRegionKind.FOOTER
        };
    }

    private static void validateBarrelRegionLengths(
            final Header header,
            final Map<ResidentPersistentRegionKind, ResidentPersistentRegion> regions,
            final ResidentPersistentResourceBounds bounds) {
        requireRegionLength(regions, ResidentPersistentRegionKind.TERM_TABLE, header.termCount,
                ResidentPersistentBarrelWriter.TERM_RECORD_BYTES);
        requireRegionLength(regions, ResidentPersistentRegionKind.PAGE_DIRECTORY, header.physicalPageCount,
                ResidentPersistentBarrelWriter.PAGE_RECORD_BYTES);
        if (header.layoutFormatId == ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID) {
            requireRegionLength(regions, ResidentPersistentRegionKind.SLICE_DIRECTORY, header.sliceCount,
                    ResidentPersistentG5PrimaryLayout.LOGICAL_PAGE_RECORD_BYTES);
            requireRegionLength(regions, ResidentPersistentRegionKind.FRAME_DIRECTORY, 0, 1);
        } else {
            requireRegionLength(regions, ResidentPersistentRegionKind.SLICE_DIRECTORY, header.sliceCount,
                    ResidentPersistentBarrelWriter.SLICE_RECORD_BYTES);
            requireRegionLength(regions, ResidentPersistentRegionKind.FRAME_DIRECTORY, header.sliceCount,
                    ResidentPersistentBarrelWriter.FRAME_RECORD_BYTES);
        }
        final ResidentPersistentRegion payload = regions.get(ResidentPersistentRegionKind.PAYLOAD);
        if (payload.length() != header.payloadLength) {
            throw corrupt("Persistent barrel payload region length does not match the header.");
        }
        final ResidentPersistentRegion identity = regions.get(ResidentPersistentRegionKind.DOCUMENT_IDENTITY);
        if (identity != null && identity.length() < ResidentPersistentDocumentIdentity.HEADER_BYTES) {
            throw corrupt("Persistent barrel document identity region is truncated.");
        }
        final ResidentPersistentRegion metadata = regions.get(ResidentPersistentRegionKind.DOCUMENT_METADATA);
        if (metadata != null) {
            if (metadata.length() < ResidentPersistentDocumentMetadata.HEADER_BYTES) {
                throw corrupt("Persistent barrel document metadata region is truncated.");
            }
            validateMetadataRegionAllocationBound(metadata, bounds);
        }
        final ResidentPersistentRegion scoringStatistics = regions.get(ResidentPersistentRegionKind.SCORING_STATISTICS);
        if (scoringStatistics != null) {
            if (scoringStatistics.length() < ResidentPersistentFieldLengthEvidence.HEADER_BYTES) {
                throw corrupt("Persistent barrel scoring statistics region is truncated.");
            }
            bounds.validateFieldLengthBytes(scoringStatistics.length());
        }
        final ResidentPersistentRegion canonicalEvidence =
                regions.get(ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE);
        if (canonicalEvidence != null
                && canonicalEvidence.length() < ResidentPersistentCanonicalTermEvidence.HEADER_BYTES) {
            throw corrupt("Persistent barrel canonical term evidence region is truncated.");
        }
        final ResidentPersistentRegion footer = regions.get(ResidentPersistentRegionKind.FOOTER);
        if (footer.length() != ResidentPersistentFormat.FOOTER_LENGTH_BYTES
                || footer.offset() != header.fileLength - ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
            throw corrupt("Persistent barrel footer region is not at the end of the file.");
        }
    }

    private static void validateMetadataRegionAllocationBound(
            final ResidentPersistentRegion metadata,
            final ResidentPersistentResourceBounds bounds) {
        final long maximumRegionLength = saturatingLongAdd(
                ResidentPersistentDocumentMetadata.HEADER_BYTES,
                saturatingLongAdd(
                        bounds.maxDocumentMetadataDirectoryBytes(),
                        bounds.maxDocumentMetadataArenaBytes()));
        if (metadata.length() > maximumRegionLength) {
            throw corrupt("Persistent barrel document metadata region exceeds configured resource limits.");
        }
    }

    private static void requireRegionLength(
            final Map<ResidentPersistentRegionKind, ResidentPersistentRegion> regions,
            final ResidentPersistentRegionKind kind,
            final int count,
            final int recordBytes) {
        final ResidentPersistentRegion region = regions.get(kind);
        if (region == null) {
            throw corrupt("Persistent barrel is missing required region: " + kind);
        }
        final long expectedLength = Math.multiplyExact((long) count, (long) recordBytes);
        if (region.length() != expectedLength) {
            throw corrupt("Persistent barrel region has an invalid length: " + kind);
        }
    }

    private static void validateNoGaps(final List<ResidentPersistentRegion> regions, final long fileLength) {
        long expectedOffset = 0L;
        final List<ResidentPersistentRegion> sorted = ResidentPersistentFormat.validateRegionTable(fileLength, regions);
        for (final ResidentPersistentRegion region : sorted) {
            if (region.offset() != expectedOffset) {
                throw corrupt("Persistent barrel regions must be contiguous without gaps.");
            }
            expectedOffset = region.endExclusive();
        }
        if (expectedOffset != fileLength) {
            throw corrupt("Persistent barrel regions do not cover the file exactly.");
        }
    }

    private static void validateFooterAndChecksum(
            final FileChannel channel,
            final ResidentPersistentRegion footerRegion) throws IOException {
        final ByteBuffer footer = littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        readFully(channel, footer, footerRegion.offset());
        if (footer.getInt(0) != ResidentPersistentBarrelWriter.BARREL_FOOTER_MAGIC) {
            throw corrupt("Persistent barrel footer has an invalid magic value.");
        }
        ResidentPersistentFormat.validateChecksumKind(footer.getInt(4));
        final long coverageStart = footer.getLong(8);
        final long coverageLength = footer.getLong(16);
        final long expectedChecksum = ResidentPersistentFormat.validateCrc32c("barrelChecksumCrc32c", footer.getLong(24));
        if (coverageStart != 0L || coverageLength != footerRegion.offset()) {
            throw corrupt("Persistent barrel footer checksum coverage is invalid.");
        }
        final long actualChecksum = crc32c(channel, coverageStart, coverageLength);
        if (actualChecksum != expectedChecksum) {
            throw corrupt("Persistent barrel CRC32C checksum does not match.");
        }
    }

    private static TermTable readTermTable(
            final FileChannel channel,
            final ResidentPersistentRegion region,
            final int termCount) throws IOException {
        final ByteBuffer buffer = readRegion(channel, region);
        final int[] fieldIds = new int[termCount];
        final long[] highs = new long[termCount];
        final long[] lows = new long[termCount];
        final int[] firstSlices = new int[termCount];
        final int[] sliceCounts = new int[termCount];
        final int[] postingCounts = new int[termCount];
        int previousFieldId = Integer.MIN_VALUE;
        long previousHigh = Long.MIN_VALUE;
        long previousLow = Long.MIN_VALUE;
        for (int index = 0; index < termCount; index++) {
            fieldIds[index] = buffer.getInt();
            final int reserved = buffer.getInt();
            if (reserved != 0) {
                throw corrupt("Persistent term record has non-zero reserved bits.");
            }
            highs[index] = buffer.getLong();
            lows[index] = buffer.getLong();
            firstSlices[index] = buffer.getInt();
            sliceCounts[index] = buffer.getInt();
            postingCounts[index] = buffer.getInt();
            final int trailingReserved = buffer.getInt();
            if (trailingReserved != 0) {
                throw corrupt("Persistent term record has non-zero trailing reserved bits.");
            }
            if (index > 0 && compareKey(previousFieldId, previousHigh, previousLow, fieldIds[index], highs[index],
                    lows[index]) >= 0) {
                throw corrupt("Persistent term table is unsorted or contains duplicate FieldTermKey entries.");
            }
            previousFieldId = fieldIds[index];
            previousHigh = highs[index];
            previousLow = lows[index];
        }
        return new TermTable(fieldIds, highs, lows, firstSlices, sliceCounts, postingCounts);
    }

    private static PageDirectory readG5PageDirectory(
            final FileChannel channel,
            final ResidentPersistentRegion region,
            final int pageCount,
            final int pageTargetBytes) throws IOException {
        final ByteBuffer buffer = readRegion(channel, region);
        final int[] starts = new int[pageCount];
        final int[] usedBytes = new int[pageCount];
        int expectedStart = 0;
        for (int index = 0; index < pageCount; index++) {
            starts[index] = buffer.getInt();
            usedBytes[index] = buffer.getInt();
            final int freeBytes = buffer.getInt();
            final int paddingBytes = buffer.getInt();
            if (starts[index] != expectedStart) {
                throw corrupt("Persistent G5 physical page starts are not contiguous.");
            }
            if (usedBytes[index] < 0 || usedBytes[index] > pageTargetBytes) {
                throw corrupt("Persistent G5 physical page used byte count is outside the page target.");
            }
            if (freeBytes != pageTargetBytes - usedBytes[index]) {
                throw corrupt("Persistent G5 physical page free byte count is invalid.");
            }
            if (paddingBytes != 0) {
                throw corrupt("Persistent G5 physical page padding must be zero.");
            }
            expectedStart = checkedAddInt(expectedStart, usedBytes[index],
                    "Persistent G5 physical page starts overflow.");
        }
        return new PageDirectory(starts, usedBytes);
    }

    private static G5LogicalPageDirectory readG5LogicalPageDirectory(
            final FileChannel channel,
            final ResidentPersistentRegion region,
            final int pageCount,
            final int minorVersion) throws IOException {
        final ByteBuffer buffer = readRegion(channel, region);
        final int[] termIndexes = new int[pageCount];
        final int[] physicalPageIndexes = new int[pageCount];
        final int[] payloadOffsets = new int[pageCount];
        final int[] pageOffsets = new int[pageCount];
        final int[] logicalLengths = new int[pageCount];
        final int[] payloadLengths = new int[pageCount];
        final int[] postingCounts = new int[pageCount];
        final int[] baseLocalDocIds = new int[pageCount];
        final int[] firstLocalDocIds = new int[pageCount];
        final int[] lastLocalDocIds = new int[pageCount];
        final int[] nextFirstLocalDocIds = new int[pageCount];
        final int[] docIdCodecIds = new int[pageCount];
        final int[] docLaneOffsets = new int[pageCount];
        final int[] docLaneLengths = new int[pageCount];
        final int[] valueLaneOffsets = new int[pageCount];
        final int[] valueLaneLengths = new int[pageCount];
        final int[] positionModes = new int[pageCount];
        final int[] positionReferenceLaneOffsets = new int[pageCount];
        final int[] positionReferenceLaneLengths = new int[pageCount];
        for (int index = 0; index < pageCount; index++) {
            termIndexes[index] = buffer.getInt();
            physicalPageIndexes[index] = buffer.getInt();
            payloadOffsets[index] = buffer.getInt();
            pageOffsets[index] = buffer.getInt();
            logicalLengths[index] = buffer.getInt();
            payloadLengths[index] = buffer.getInt();
            final int structuralBytes = buffer.getInt();
            docIdCodecIds[index] = buffer.getInt();
            final int valueCodecId = buffer.getInt();
            positionModes[index] = buffer.getInt();
            final int flags = buffer.getInt();
            postingCounts[index] = buffer.getInt();
            baseLocalDocIds[index] = buffer.getInt();
            firstLocalDocIds[index] = buffer.getInt();
            lastLocalDocIds[index] = buffer.getInt();
            nextFirstLocalDocIds[index] = buffer.getInt();
            docLaneOffsets[index] = buffer.getInt();
            docLaneLengths[index] = buffer.getInt();
            valueLaneOffsets[index] = buffer.getInt();
            valueLaneLengths[index] = buffer.getInt();
            positionReferenceLaneOffsets[index] = buffer.getInt();
            positionReferenceLaneLengths[index] = buffer.getInt();
            final int reserved0 = buffer.getInt();
            final int reserved1 = buffer.getInt();
            final long externalPositionStreamOffset = buffer.getLong();
            final long externalPositionStreamLength = buffer.getLong();
            if (structuralBytes != ResidentPersistentG5PrimaryLayout.LOGICAL_PAGE_RECORD_BYTES
                    || !supportedG5DocIdCodecId(docIdCodecIds[index], minorVersion)
                    || valueCodecId != ResidentPersistentFormat.G5_OCCURRENCE_COUNT_PACK7_VALUE_CODEC_ID
                    || flags != 0) {
                throw corrupt("Persistent G5 logical page uses an unsupported representation.");
            }
            final boolean positionNone = positionModes[index] == ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID;
            final boolean positionExternal =
                    positionModes[index] == ResidentPersistentFormat.G5_POSITION_EXTERNAL_MODE_ID;
            final boolean positionMixed =
                    positionModes[index] == ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID
                            && minorVersion >= ResidentPersistentFormat.G5_POSITION_MIXED_MINOR_VERSION;
            if (!positionNone && !positionExternal && !positionMixed) {
                throw corrupt("Persistent G5 logical page uses an unsupported position mode.");
            }
            if (positionReferenceLaneOffsets[index] != valueLaneOffsets[index] + valueLaneLengths[index]
                    || reserved0 != 0
                    || reserved1 != 0
                    || externalPositionStreamOffset != 0L
                    || externalPositionStreamLength != 0L) {
                throw corrupt("Persistent G5 logical page has invalid positional metadata.");
            }
            if (positionNone && positionReferenceLaneLengths[index] != 0) {
                throw corrupt("Persistent G5 POSITION_NONE page has a position-reference lane.");
            }
            if (positionExternal && positionReferenceLaneLengths[index] <= 0) {
                throw corrupt("Persistent G5 POSITION_EXTERNAL page is missing its position-reference lane.");
            }
            if (positionMixed && positionReferenceLaneLengths[index] < ((postingCounts[index] + 7) >>> 3)) {
                throw corrupt("Persistent G5 POSITION_MIXED page is missing its selector lane.");
            }
        }
        return new G5LogicalPageDirectory(
                termIndexes,
                physicalPageIndexes,
                payloadOffsets,
                pageOffsets,
                logicalLengths,
                payloadLengths,
                postingCounts,
                baseLocalDocIds,
                firstLocalDocIds,
                lastLocalDocIds,
                nextFirstLocalDocIds,
                docIdCodecIds,
                docLaneOffsets,
                docLaneLengths,
                valueLaneOffsets,
                valueLaneLengths,
                positionModes,
                positionReferenceLaneOffsets,
                positionReferenceLaneLengths);
    }

    private static void validateEmptyFrameDirectory(final ResidentPersistentRegion region) {
        if (region.length() != 0L) {
            throw corrupt("Persistent G5 frame directory must be absent as a zero-length region.");
        }
    }

    private static boolean supportedG5DocIdCodecId(final int codecId, final int minorVersion) {
        if (codecId == ResidentPersistentFormat.G5_DOCID_DELTA_PACK7_CODEC_ID) {
            return true;
        }
        if (minorVersion < ResidentPersistentFormat.G5_ADAPTIVE_DOC_ID_CODECS_MINOR_VERSION) {
            return false;
        }
        return codecId == ResidentPersistentFormat.G5_DOCID_BITMAP_CODEC_ID
                || codecId == ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID;
    }

    private static G5DecodedEvidence decodeG5Evidence(
            final TermTable termTable,
            final PageDirectory physicalPages,
            final G5LogicalPageDirectory pages,
            final byte[] payload,
            final Header header,
            final ResidentPersistentResourceBounds bounds,
            final boolean compactEvidence) {
        final int termCount = termTable.fieldIds.length;
        final G5EvidenceShape shape = validateG5EvidenceShape(
                termTable, physicalPages, pages, payload.length, header, bounds, compactEvidence);
        final int[] starts = shape.starts;
        final int[] localDocIds = new int[compactEvidence ? 0 : shape.postingTotal];
        final int[] frequencies = new int[compactEvidence ? 0 : shape.postingTotal];
        int markerCount = 0;
        if (!compactEvidence) {
            for (int page = 0; page < pages.positionModes.length; page++) {
                if (pages.positionModes[page] != ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID) {
                    markerCount = Math.addExact(markerCount, pages.postingCounts[page]);
                }
            }
        }
        final int[] positionRecordOffsets = new int[markerCount];
        int markerStart = 0;
        boolean hasExternalPositionReferences = false;
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            final int firstPage = termTable.firstSliceIndexes[termIndex];
            final int pageCount = termTable.sliceCounts[termIndex];
            if (pageCount == 0) {
                continue;
            }
            int decodedForTerm = 0;
            for (int pageOffset = 0; pageOffset < pageCount; pageOffset++) {
                final int pageIndex = firstPage + pageOffset;
                final int destination = starts[termIndex] + decodedForTerm;
                hasExternalPositionReferences |= decodeG5PagePayload(
                        pageIndex, pages, payload, localDocIds, frequencies, positionRecordOffsets,
                        destination, markerStart, !compactEvidence);
                if (!compactEvidence && pages.positionModes[pageIndex] != ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID) {
                    markerStart += pages.postingCounts[pageIndex];
                }
                decodedForTerm = checkedAddInt(decodedForTerm, pages.postingCounts[pageIndex],
                        "Persistent G5 decoded posting count overflows.");
            }
        }
        return new G5DecodedEvidence(
                starts, localDocIds, frequencies, positionRecordOffsets, hasExternalPositionReferences);
    }

    private static G5EvidenceShape validateG5EvidenceShape(
            final TermTable termTable,
            final PageDirectory physicalPages,
            final G5LogicalPageDirectory pages,
            final int payloadLength,
            final Header header,
            final ResidentPersistentResourceBounds bounds,
            final boolean compactEvidence) {
        final int termCount = termTable.fieldIds.length;
        final int[] starts = new int[termCount + 1];
        final int[] expectedPhysicalOffsets = new int[physicalPages.starts.length];
        long postingTotal = 0L;
        int expectedPageIndex = 0;
        int expectedPayloadOffset = 0;
        int previousPhysicalPageIndex = -1;
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            starts[termIndex] = checkedLongToInt(postingTotal, "Persistent G5 posting total exceeds resource bounds.");
            final int termPostingCount = termTable.postingCounts[termIndex];
            final int firstPage = termTable.firstSliceIndexes[termIndex];
            final int pageCount = termTable.sliceCounts[termIndex];
            if (termPostingCount < 0 || termPostingCount > header.maxDoc) {
                throw corrupt("Persistent G5 term posting count is outside barrel document bounds.");
            }
            postingTotal += termPostingCount;
            if (postingTotal > Integer.MAX_VALUE) {
                throw corrupt("Persistent G5 posting total exceeds resource bounds.");
            }
            if (pageCount < 0) {
                throw corrupt("Persistent G5 term page count is negative.");
            }
            if (pageCount == 0) {
                if (firstPage != -1 || termPostingCount != 0) {
                    throw corrupt("Persistent G5 empty term row references logical pages.");
                }
                continue;
            }
            if (termPostingCount == 0 || firstPage != expectedPageIndex
                    || firstPage < 0
                    || pageCount > pages.termIndexes.length - firstPage) {
                throw corrupt("Persistent G5 term page ranges do not cover logical pages exactly.");
            }
            int decodedForTerm = 0;
            for (int pageOffset = 0; pageOffset < pageCount; pageOffset++) {
                final int pageIndex = firstPage + pageOffset;
                validateG5PageEnvelope(termIndex, pageIndex, pages, physicalPages, payloadLength, header);
                final int physicalPageIndex = pages.physicalPageIndexes[pageIndex];
                if (physicalPageIndex < previousPhysicalPageIndex) {
                    throw corrupt("Persistent G5 logical pages are not ordered by physical page.");
                }
                previousPhysicalPageIndex = physicalPageIndex;
                if (pages.pageOffsets[pageIndex] != expectedPhysicalOffsets[physicalPageIndex]) {
                    throw corrupt("Persistent G5 logical pages leave a gap or overlap inside a physical page.");
                }
                expectedPhysicalOffsets[physicalPageIndex] = checkedAddInt(
                        expectedPhysicalOffsets[physicalPageIndex],
                        pages.logicalLengths[pageIndex],
                        "Persistent G5 physical page logical byte count overflows.");
                if (expectedPhysicalOffsets[physicalPageIndex] > physicalPages.usedBytes[physicalPageIndex]) {
                    throw corrupt("Persistent G5 logical pages exceed their physical page used bytes.");
                }
                if (pages.payloadOffsets[pageIndex] != expectedPayloadOffset) {
                    throw corrupt("Persistent G5 logical page payload offsets are not contiguous.");
                }
                expectedPayloadOffset = checkedAddInt(
                        expectedPayloadOffset,
                        pages.payloadLengths[pageIndex],
                        "Persistent G5 logical page payload offsets overflow.");
                decodedForTerm = checkedAddInt(decodedForTerm, pages.postingCounts[pageIndex],
                        "Persistent G5 term posting count overflows.");
                if (pageOffset + 1 < pageCount
                        && pages.nextFirstLocalDocIds[pageIndex] != pages.firstLocalDocIds[pageIndex + 1]) {
                    throw corrupt("Persistent G5 next-page localDocId hint does not match the next page.");
                }
                if (pageOffset + 1 == pageCount
                        && pages.nextFirstLocalDocIds[pageIndex]
                        != ResidentPersistentG5PrimaryLayout.NO_NEXT_PAGE_FIRST_LOCAL_DOC_ID) {
                    throw corrupt("Persistent G5 last page uses a non-sentinel next-page hint.");
                }
            }
            if (decodedForTerm != termPostingCount) {
                throw corrupt("Persistent G5 term posting count does not match owned logical pages.");
            }
            expectedPageIndex = checkedAddInt(expectedPageIndex, pageCount,
                    "Persistent G5 logical page count overflows.");
        }
        starts[termCount] = checkedLongToInt(postingTotal, "Persistent G5 posting total exceeds resource bounds.");
        bounds.validatePostingEvidenceRuntimeBytes(checkedG5ReopenRuntimeBytes(
                termCount,
                physicalPages.starts.length,
                pages.termIndexes.length,
                postingTotal,
                payloadLength,
                compactEvidence));
        if (expectedPageIndex != pages.termIndexes.length || expectedPayloadOffset != payloadLength) {
            throw corrupt("Persistent G5 logical page directory leaves orphan payload or page records.");
        }
        for (int physicalPageIndex = 0; physicalPageIndex < physicalPages.usedBytes.length; physicalPageIndex++) {
            if (expectedPhysicalOffsets[physicalPageIndex] != physicalPages.usedBytes[physicalPageIndex]) {
                throw corrupt("Persistent G5 physical page used bytes do not match owned logical pages.");
            }
        }
        return new G5EvidenceShape(starts, checkedLongToInt(postingTotal,
                "Persistent G5 posting total exceeds resource bounds."));
    }

    private static void validateG5PageEnvelope(
            final int termIndex,
            final int pageIndex,
            final G5LogicalPageDirectory pages,
            final PageDirectory physicalPages,
            final int payloadLength,
            final Header header) {
        if (pages.termIndexes[pageIndex] != termIndex) {
            throw corrupt("Persistent G5 logical page owner does not match its term row.");
        }
        final int physicalPageIndex = pages.physicalPageIndexes[pageIndex];
        if (physicalPageIndex < 0 || physicalPageIndex >= physicalPages.starts.length) {
            throw corrupt("Persistent G5 logical page references an invalid physical page.");
        }
        if (pages.pageOffsets[pageIndex] < 0
                || pages.logicalLengths[pageIndex] < ResidentPersistentG5PrimaryLayout.LOGICAL_PAGE_RECORD_BYTES
                || pages.pageOffsets[pageIndex] > physicalPages.usedBytes[physicalPageIndex]
                        - pages.logicalLengths[pageIndex]
                || pages.pageOffsets[pageIndex] + pages.logicalLengths[pageIndex] > header.pageTargetBytes) {
            throw corrupt("Persistent G5 logical page physical bounds are invalid.");
        }
        final int expectedPayloadLength = checkedAddInt(
                checkedAddInt(
                        pages.docLaneLengths[pageIndex],
                        pages.valueLaneLengths[pageIndex],
                        "Persistent G5 lane lengths overflow."),
                pages.positionReferenceLaneLengths[pageIndex],
                "Persistent G5 lane lengths overflow.");
        if (pages.payloadLengths[pageIndex] != expectedPayloadLength
                || pages.logicalLengths[pageIndex]
                != ResidentPersistentG5PrimaryLayout.LOGICAL_PAGE_RECORD_BYTES + pages.payloadLengths[pageIndex]) {
            throw corrupt("Persistent G5 logical page length metadata is inconsistent.");
        }
        validateLaneBounds(pages.docLaneOffsets[pageIndex], pages.docLaneLengths[pageIndex],
                pages.payloadLengths[pageIndex]);
        validateLaneBounds(pages.valueLaneOffsets[pageIndex], pages.valueLaneLengths[pageIndex],
                pages.payloadLengths[pageIndex]);
        validateLaneBounds(
                pages.positionReferenceLaneOffsets[pageIndex],
                pages.positionReferenceLaneLengths[pageIndex],
                pages.payloadLengths[pageIndex]);
        if (pages.docLaneOffsets[pageIndex] != 0
                || pages.valueLaneOffsets[pageIndex] != pages.docLaneLengths[pageIndex]
                || pages.positionReferenceLaneOffsets[pageIndex]
                != pages.docLaneLengths[pageIndex] + pages.valueLaneLengths[pageIndex]) {
            throw corrupt("Persistent G5 lane offsets are invalid.");
        }
        if (pages.payloadOffsets[pageIndex] < 0
                || pages.payloadLengths[pageIndex] < 0
                || pages.payloadOffsets[pageIndex] > payloadLength - pages.payloadLengths[pageIndex]) {
            throw corrupt("Persistent G5 logical page payload bounds are invalid.");
        }
        if (pages.postingCounts[pageIndex] <= 0
                || pages.baseLocalDocIds[pageIndex] != pages.firstLocalDocIds[pageIndex]
                || pages.firstLocalDocIds[pageIndex] < 0
                || pages.lastLocalDocIds[pageIndex] < pages.firstLocalDocIds[pageIndex]
                || pages.lastLocalDocIds[pageIndex] >= header.maxDoc) {
            throw corrupt("Persistent G5 logical page doc-id metadata is invalid.");
        }
        if (pages.valueLaneLengths[pageIndex] < pages.postingCounts[pageIndex]) {
            throw corrupt("Persistent G5 lane lengths cannot encode the declared posting count.");
        }
        validateG5DocIdLaneMetadata(pageIndex, pages);
        if (pages.positionModes[pageIndex] == ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID
                && pages.positionReferenceLaneLengths[pageIndex] != 0) {
            throw corrupt("Persistent G5 POSITION_NONE page has a position-reference lane.");
        }
        if (pages.positionModes[pageIndex] == ResidentPersistentFormat.G5_POSITION_EXTERNAL_MODE_ID
                && pages.positionReferenceLaneLengths[pageIndex] < pages.postingCounts[pageIndex]) {
            throw corrupt("Persistent G5 position-reference lane cannot encode the declared posting count.");
        }
        if (pages.positionModes[pageIndex] == ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID
                && pages.positionReferenceLaneLengths[pageIndex] < ((pages.postingCounts[pageIndex] + 7) >>> 3)) {
            throw corrupt("Persistent G5 mixed position lane cannot encode the declared selector.");
        }
        if (pages.nextFirstLocalDocIds[pageIndex] != ResidentPersistentG5PrimaryLayout.NO_NEXT_PAGE_FIRST_LOCAL_DOC_ID
                && pages.nextFirstLocalDocIds[pageIndex] <= pages.lastLocalDocIds[pageIndex]) {
            throw corrupt("Persistent G5 next-page localDocId hint is not greater than the page maximum.");
        }
    }

    private static void validateG5DocIdLaneMetadata(
            final int pageIndex,
            final G5LogicalPageDirectory pages) {
        final int codecId = pages.docIdCodecIds[pageIndex];
        final int postingCount = pages.postingCounts[pageIndex];
        final int docLaneLength = pages.docLaneLengths[pageIndex];
        if (codecId == ResidentPersistentFormat.G5_DOCID_DELTA_PACK7_CODEC_ID) {
            if (postingCount == 1 && docLaneLength != 0) {
                throw corrupt("Persistent G5 singleton delta page must have an empty doc-id lane.");
            }
            if (postingCount > 1 && docLaneLength < postingCount - 1) {
                throw corrupt("Persistent G5 delta doc-id lane cannot encode the declared posting count.");
            }
            return;
        }
        if (codecId == ResidentPersistentFormat.G5_DOCID_BITMAP_CODEC_ID) {
            final int expectedLength = bitmapLaneLength(
                    pages.firstLocalDocIds[pageIndex],
                    pages.lastLocalDocIds[pageIndex]);
            if (docLaneLength != expectedLength) {
                throw corrupt("Persistent G5 bitmap doc-id lane length does not match the declared range.");
            }
            return;
        }
        if (codecId == ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID) {
            if (docLaneLength != 0) {
                throw corrupt("Persistent G5 contiguous doc-id lane must be empty.");
            }
            final int expectedLast = checkedAddInt(
                    pages.firstLocalDocIds[pageIndex],
                    postingCount - 1,
                    "Persistent G5 contiguous doc-id page overflows.");
            if (expectedLast != pages.lastLocalDocIds[pageIndex]) {
                throw corrupt("Persistent G5 contiguous doc-id metadata does not match posting count.");
            }
            return;
        }
        throw corrupt("Persistent G5 logical page uses an unsupported doc-id codec.");
    }

    private static int bitmapLaneLength(final int firstLocalDocId, final int lastLocalDocId) {
        final long range = (long) lastLocalDocId - (long) firstLocalDocId + 1L;
        if (range <= 0L) {
            throw corrupt("Persistent G5 bitmap doc-id range is invalid.");
        }
        final long wordCount = (range + Long.SIZE - 1L) >>> 6;
        final long byteCount = Math.multiplyExact(wordCount, Long.BYTES);
        if (byteCount > Integer.MAX_VALUE) {
            throw corrupt("Persistent G5 bitmap doc-id lane is too large.");
        }
        return (int) byteCount;
    }

    private static void validateLaneBounds(final int offset, final int length, final int payloadLength) {
        if (offset < 0 || length < 0 || offset > payloadLength - length) {
            throw corrupt("Persistent G5 lane bounds are invalid.");
        }
    }

    private static boolean decodeG5PagePayload(
            final int pageIndex,
            final G5LogicalPageDirectory pages,
            final byte[] payload,
            final int[] localDocIds,
            final int[] frequencies,
            final int[] positionRecordOffsets,
            final int destinationStart,
            final int markerStart,
            final boolean materialize) {
        final int pagePayloadOffset = pages.payloadOffsets[pageIndex];
        int docPosition = pagePayloadOffset + pages.docLaneOffsets[pageIndex];
        final int docLimit = docPosition + pages.docLaneLengths[pageIndex];
        int valuePosition = pagePayloadOffset + pages.valueLaneOffsets[pageIndex];
        final int valueLimit = valuePosition + pages.valueLaneLengths[pageIndex];
        int referencePosition = pagePayloadOffset + pages.positionReferenceLaneOffsets[pageIndex];
        final int referenceLimit = referencePosition + pages.positionReferenceLaneLengths[pageIndex];
        if (pages.positionModes[pageIndex] == ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID) {
            referencePosition = checkedAddInt(
                    referencePosition,
                    (pages.postingCounts[pageIndex] + 7) >>> 3,
                    "Persistent G5 mixed selector offset overflows.");
        }
        int previousLocalDocId = -1;
        int previousPositionRecordOffset = -1;
        int bitmapWordPosition = docPosition;
        int bitmapWordIndex = 0;
        long bitmapWord = 0L;
        boolean hasExternalPositionReferences = false;
        for (int postingIndex = 0; postingIndex < pages.postingCounts[pageIndex]; postingIndex++) {
            final int destination = destinationStart + postingIndex;
            final int decodedLocalDocId;
            if (pages.docIdCodecIds[pageIndex] == ResidentPersistentFormat.G5_DOCID_DELTA_PACK7_CODEC_ID) {
                if (postingIndex == 0) {
                    decodedLocalDocId = pages.baseLocalDocIds[pageIndex];
                } else {
                    final long decodedDelta = ResidentDeltaPack7CodecV0.readUnsignedInt(payload, docPosition, docLimit);
                    final int delta = ResidentDeltaPack7CodecV0.decodedValue(decodedDelta);
                    if (delta <= 0) {
                        throw corrupt("Persistent G5 doc-id delta must be positive after the fixed page base.");
                    }
                    decodedLocalDocId = checkedAddInt(previousLocalDocId, delta,
                            "Persistent G5 doc-id delta overflows localDocId.");
                    docPosition = ResidentDeltaPack7CodecV0.nextOffset(decodedDelta);
                }
            } else if (pages.docIdCodecIds[pageIndex] == ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID) {
                decodedLocalDocId = checkedAddInt(
                        pages.firstLocalDocIds[pageIndex],
                        postingIndex,
                        "Persistent G5 contiguous doc-id overflows localDocId.");
            } else if (pages.docIdCodecIds[pageIndex] == ResidentPersistentFormat.G5_DOCID_BITMAP_CODEC_ID) {
                while (bitmapWord == 0L) {
                    if (bitmapWordPosition >= docLimit) {
                        throw corrupt("Persistent G5 bitmap doc-id lane ended before posting count was decoded.");
                    }
                    bitmapWord = littleEndianLong(payload, bitmapWordPosition);
                    bitmapWordPosition = checkedAddInt(
                            bitmapWordPosition,
                            Long.BYTES,
                            "Persistent G5 bitmap doc-id lane offset overflows.");
                    bitmapWordIndex++;
                }
                final int bit = Long.numberOfTrailingZeros(bitmapWord);
                bitmapWord &= bitmapWord - 1L;
                decodedLocalDocId = checkedAddInt(
                        pages.firstLocalDocIds[pageIndex],
                        ((bitmapWordIndex - 1) << 6) + bit,
                        "Persistent G5 bitmap doc-id overflows localDocId.");
                docPosition = bitmapWordPosition;
            } else {
                throw corrupt("Persistent G5 page uses an unsupported doc-id codec.");
            }
            if (decodedLocalDocId < pages.firstLocalDocIds[pageIndex]
                    || decodedLocalDocId > pages.lastLocalDocIds[pageIndex]
                    || (postingIndex > 0 && decodedLocalDocId <= previousLocalDocId)) {
                throw corrupt("Persistent G5 decoded localDocId is outside page bounds or not increasing.");
            }
            if (materialize) {
                localDocIds[destination] = decodedLocalDocId;
            }
            previousLocalDocId = decodedLocalDocId;
            final long decodedFrequency = ResidentDeltaPack7CodecV0.readUnsignedInt(payload, valuePosition, valueLimit);
            final int frequency = ResidentDeltaPack7CodecV0.decodedValue(decodedFrequency);
            if (frequency <= 0) {
                throw corrupt("Persistent G5 occurrence count must be positive.");
            }
            if (materialize) {
                frequencies[destination] = frequency;
            }
            valuePosition = ResidentDeltaPack7CodecV0.nextOffset(decodedFrequency);
            if (pages.positionModes[pageIndex] == ResidentPersistentFormat.G5_POSITION_EXTERNAL_MODE_ID) {
                final long decodedReference = ResidentDeltaPack7CodecV0.readUnsignedInt(
                        payload,
                        referencePosition,
                        referenceLimit);
                final int referenceValue = ResidentDeltaPack7CodecV0.decodedValue(decodedReference);
                referencePosition = ResidentDeltaPack7CodecV0.nextOffset(decodedReference);
                final int positionRecordOffset;
                if (postingIndex == 0) {
                    positionRecordOffset = referenceValue;
                } else {
                    if (referenceValue <= 0) {
                        throw corrupt("Persistent G5 position-reference delta must be positive.");
                    }
                    positionRecordOffset = checkedAddInt(
                            previousPositionRecordOffset,
                            referenceValue,
                            "Persistent G5 position-reference offset overflows.");
                }
                if (positionRecordOffset < 0
                        || (postingIndex > 0 && positionRecordOffset <= previousPositionRecordOffset)) {
                    throw corrupt("Persistent G5 position-reference offsets must be strictly increasing.");
                }
                if (materialize) {
                    positionRecordOffsets[markerStart + postingIndex] = positionRecordOffset;
                }
                hasExternalPositionReferences = true;
                previousPositionRecordOffset = positionRecordOffset;
            } else if (pages.positionModes[pageIndex] == ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID) {
                final int selectorStart = pagePayloadOffset + pages.positionReferenceLaneOffsets[pageIndex];
                final int selectorLength = (pages.postingCounts[pageIndex] + 7) >>> 3;
                final int selectorByte = payload[selectorStart + (postingIndex >>> 3)] & 0xff;
                final boolean inline = (selectorByte & (1 << (postingIndex & 7))) != 0;
                if (inline) {
                    if (materialize) {
                        positionRecordOffsets[markerStart + postingIndex] =
                                ResidentEncodedPostingIndex.inlinePositionOffsetMarker(referencePosition);
                    }
                    referencePosition = skipInlinePositionRecord(payload, referencePosition, referenceLimit, frequency);
                } else {
                    if (referencePosition > referenceLimit - Integer.BYTES) {
                        throw corrupt("Persistent G5 mixed external position reference is truncated.");
                    }
                    final int positionRecordOffset =
                            (payload[referencePosition] & 0xff)
                                    | ((payload[referencePosition + 1] & 0xff) << 8)
                                    | ((payload[referencePosition + 2] & 0xff) << 16)
                                    | ((payload[referencePosition + 3] & 0xff) << 24);
                    if (positionRecordOffset < 0) {
                        throw corrupt("Persistent G5 mixed external position reference must be non-negative.");
                    }
                    if (materialize) {
                        positionRecordOffsets[markerStart + postingIndex] = positionRecordOffset;
                    }
                    hasExternalPositionReferences = true;
                    referencePosition = checkedAddInt(
                            referencePosition,
                            Integer.BYTES,
                            "Persistent G5 mixed reference offset overflows.");
                }
                if (postingIndex == pages.postingCounts[pageIndex] - 1) {
                    validateSelectorTailBits(payload[selectorStart + selectorLength - 1], pages.postingCounts[pageIndex]);
                }
            }
        }
        if (pages.docIdCodecIds[pageIndex] == ResidentPersistentFormat.G5_DOCID_BITMAP_CODEC_ID) {
            validateBitmapTailBits(pageIndex, pages, payload, pagePayloadOffset + pages.docLaneOffsets[pageIndex]);
        }
        if (docPosition != docLimit || valuePosition != valueLimit || referencePosition != referenceLimit
                || previousLocalDocId != pages.lastLocalDocIds[pageIndex]) {
            throw corrupt("Persistent G5 page payload was not consumed exactly.");
        }
        return hasExternalPositionReferences;
    }

    private static int skipInlinePositionRecord(
            final byte[] payload,
            final int offset,
            final int limit,
            final int expectedFrequency) {
        final long decodedCount = ResidentDeltaPack7CodecV0.readUnsignedInt(payload, offset, limit);
        final int positionCount = ResidentDeltaPack7CodecV0.decodedValue(decodedCount);
        if (positionCount != expectedFrequency) {
            throw corrupt("Persistent G5 inline position count does not match occurrence count.");
        }
        int cursor = ResidentDeltaPack7CodecV0.nextOffset(decodedCount);
        int previousPosition = -1;
        for (int index = 0; index < positionCount; index++) {
            final long decodedPosition = ResidentDeltaPack7CodecV0.readUnsignedInt(payload, cursor, limit);
            final int value = ResidentDeltaPack7CodecV0.decodedValue(decodedPosition);
            final int position = index == 0 ? value : checkedAddInt(
                    previousPosition,
                    value,
                    "Persistent G5 inline position delta overflows.");
            if (index > 0 && value <= 0) {
                throw corrupt("Persistent G5 inline position delta must be positive.");
            }
            if (position <= previousPosition) {
                throw corrupt("Persistent G5 inline positions must be strictly increasing.");
            }
            previousPosition = position;
            cursor = ResidentDeltaPack7CodecV0.nextOffset(decodedPosition);
        }
        return cursor;
    }

    private static void validateSelectorTailBits(final byte selectorByte, final int postingCount) {
        final int tailBits = postingCount & 7;
        if (tailBits == 0) {
            return;
        }
        final int unusedMask = 0xff << tailBits;
        if (((int) selectorByte & unusedMask) != 0) {
            throw corrupt("Persistent G5 mixed selector lane has nonzero tail bits.");
        }
    }

    private static void validateBitmapTailBits(
            final int pageIndex,
            final G5LogicalPageDirectory pages,
            final byte[] payload,
            final int docLaneStart) {
        final long rangeBits = (long) pages.lastLocalDocIds[pageIndex]
                - (long) pages.firstLocalDocIds[pageIndex]
                + 1L;
        final int tailBits = (int) (rangeBits & (Long.SIZE - 1));
        if (tailBits == 0) {
            return;
        }
        final int lastWordOffset = docLaneStart + pages.docLaneLengths[pageIndex] - Long.BYTES;
        final long lastWord = littleEndianLong(payload, lastWordOffset);
        final long unusedMask = -1L << tailBits;
        if ((lastWord & unusedMask) != 0L) {
            throw corrupt("Persistent G5 bitmap doc-id lane has nonzero tail bits.");
        }
    }

    private static long littleEndianLong(final byte[] bytes, final int offset) {
        return ((long) bytes[offset] & 0xffL)
                | (((long) bytes[offset + 1] & 0xffL) << 8)
                | (((long) bytes[offset + 2] & 0xffL) << 16)
                | (((long) bytes[offset + 3] & 0xffL) << 24)
                | (((long) bytes[offset + 4] & 0xffL) << 32)
                | (((long) bytes[offset + 5] & 0xffL) << 40)
                | (((long) bytes[offset + 6] & 0xffL) << 48)
                | (((long) bytes[offset + 7] & 0xffL) << 56);
    }

    private static byte[] readPayload(
            final FileChannel channel,
            final ResidentPersistentRegion region,
            final int payloadLength) throws IOException {
        if (region.length() != payloadLength) {
            throw corrupt("Persistent payload region length does not match the header.");
        }
        final ByteBuffer buffer = ByteBuffer.allocate(payloadLength);
        readFully(channel, buffer, region.offset());
        return buffer.array();
    }

    private static ResidentDocumentIdentityIndex readDocumentIdentity(
            final FileChannel channel,
            final ResidentPersistentRegion region,
            final Header header) throws IOException {
        if (region == null) {
            return ResidentDocumentIdentityIndex.empty(header.maxDoc);
        }
        final ByteBuffer buffer = readRegion(channel, region);
        return ResidentPersistentDocumentIdentity.fromBytes(
                buffer.array(),
                header.barrelId,
                header.barrelGeneration,
                header.maxDoc);
    }

    private static ResidentDocumentMetadataIndex readDocumentMetadata(
            final FileChannel channel,
            final ResidentPersistentRegion region,
            final Header header,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        if (region == null) {
            for (int localDocId = 0; localDocId < header.maxDoc; localDocId++) {
                if (!identityIndex.hasKey(localDocId)) {
                    throw corrupt("Persistent searchable document has neither document key nor metadata.");
                }
            }
            return ResidentDocumentMetadataIndex.empty(header.maxDoc);
        }
        final ByteBuffer buffer = readRegion(channel, region);
        return ResidentPersistentDocumentMetadata.fromBytes(
                buffer.array(),
                header.barrelId,
                header.barrelGeneration,
                header.maxDoc,
                identityIndex,
                bounds);
    }

    private static void validateCanonicalTermEvidenceBelongsToTerms(
            final ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor evidence,
            final TermTable termTable) {
        if (!evidence.present()) {
            return;
        }
        for (int index = 0; index < evidence.entryCount(); index++) {
            if (!containsTerm(
                    termTable,
                    evidence.fieldIdAt(index),
                    evidence.hashHighAt(index),
                    evidence.hashLowAt(index))) {
                throw corrupt("Persistent canonical term evidence references a term absent from the posting dictionary.");
            }
        }
    }

    private static boolean containsTerm(
            final TermTable termTable,
            final int fieldId,
            final long hashHigh,
            final long hashLow) {
        int low = 0;
        int high = termTable.fieldIds.length - 1;
        while (low <= high) {
            final int middle = (low + high) >>> 1;
            final int comparison = compareKey(
                    termTable.fieldIds[middle],
                    termTable.termHashHighs[middle],
                    termTable.termHashLows[middle],
                    fieldId,
                    hashHigh,
                    hashLow);
            if (comparison < 0) {
                low = middle + 1;
            } else if (comparison > 0) {
                high = middle - 1;
            } else {
                return true;
            }
        }
        return false;
    }

    private static ByteBuffer readRegion(final FileChannel channel, final ResidentPersistentRegion region)
            throws IOException {
        final ByteBuffer buffer = littleEndianBuffer(checkedIntLength(region.length(), region.kind().name()));
        readFully(channel, buffer, region.offset());
        return buffer;
    }

    private static void readFully(final FileChannel channel, final ByteBuffer buffer, final long position)
            throws IOException {
        int bytesRead = 0;
        while (buffer.hasRemaining()) {
            final int read = channel.read(buffer, position + bytesRead);
            if (read < 0) {
                throw corrupt("Persistent barrel file is truncated.");
            }
            bytesRead += read;
        }
        buffer.flip();
    }

    private static ByteBuffer littleEndianBuffer(final int bytes) {
        return ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static int checkedIntLength(final long length, final String regionName) {
        if (length < 0L || length > Integer.MAX_VALUE) {
            throw corrupt("Persistent " + regionName + " length is outside the supported heap range.");
        }
        return (int) length;
    }

    private static long saturatingLongAdd(final long left, final long right) {
        try {
            return Math.addExact(left, right);
        } catch (final ArithmeticException exception) {
            return Long.MAX_VALUE;
        }
    }

    private static long crc32c(final FileChannel channel, final long position, final long length) throws IOException {
        final CRC32C checksum = new CRC32C();
        final ByteBuffer buffer = ByteBuffer.allocate(8192);
        long remaining = length;
        long readPosition = position;
        while (remaining > 0L) {
            buffer.clear();
            if (remaining < buffer.capacity()) {
                buffer.limit((int) remaining);
            }
            final int read = channel.read(buffer, readPosition);
            if (read < 0) {
                throw corrupt("Persistent barrel file is truncated during checksum validation.");
            }
            buffer.flip();
            checksum.update(buffer);
            remaining -= read;
            readPosition += read;
        }
        return checksum.getValue();
    }

    private static int validateNonNegativeInt(final String name, final int value) {
        if (value < 0) {
            throw corrupt(name + " must be non-negative: " + value);
        }
        return value;
    }

    private static int checkedAddInt(final int left, final int right, final String message) {
        try {
            return Math.addExact(left, right);
        } catch (final ArithmeticException exception) {
            throw corrupt(message, exception);
        }
    }

    private static int checkedLongToInt(final long value, final String message) {
        if (value < 0L || value > Integer.MAX_VALUE) {
            throw corrupt(message);
        }
        return (int) value;
    }

    static long checkedG5ReopenRuntimeBytes(
            final int termCount,
            final int physicalPageCount,
            final int logicalPageCount,
            final long postingCount,
            final int payloadLength) {
        return checkedG5ReopenRuntimeBytes(
                termCount, physicalPageCount, logicalPageCount, postingCount, payloadLength, false);
    }

    static long checkedG5ReopenRuntimeBytes(
            final int termCount,
            final int physicalPageCount,
            final int logicalPageCount,
            final long postingCount,
            final int payloadLength,
            final boolean compactEvidence) {
        try {
            long bytes = checkedG5DirectoryRuntimeBytes(termCount, physicalPageCount, logicalPageCount, payloadLength);
            bytes = Math.addExact(bytes, checkedArrayBytes(physicalPageCount, Integer.BYTES, 1));
            bytes = Math.addExact(bytes, checkedArrayBytes((long) termCount + 1L, Integer.BYTES, 2));
            bytes = Math.addExact(bytes, checkedArrayBytes(logicalPageCount, Integer.BYTES,
                    compactEvidence ? 6 : 5));
            if (!compactEvidence) {
                bytes = Math.addExact(bytes, checkedArrayBytes(postingCount, Integer.BYTES, 4));
                bytes = Math.addExact(bytes, checkedArrayBytes(payloadLength, Byte.BYTES, 1));
            }
            return bytes;
        } catch (final ArithmeticException exception) {
            throw corrupt("Persistent G5 decoded posting evidence footprint overflows.", exception);
        }
    }

    static long checkedG5DirectoryRuntimeBytes(
            final int termCount,
            final int physicalPageCount,
            final int logicalPageCount,
            final int payloadLength) {
        try {
            long bytes = 0L;
            bytes = Math.addExact(bytes, checkedArrayBytes(termCount, ResidentPersistentBarrelWriter.TERM_RECORD_BYTES, 1));
            bytes = Math.addExact(bytes, checkedArrayBytes(
                    physicalPageCount,
                    ResidentPersistentBarrelWriter.PAGE_RECORD_BYTES,
                    1));
            bytes = Math.addExact(bytes, checkedArrayBytes(
                    logicalPageCount,
                    ResidentPersistentG5PrimaryLayout.LOGICAL_PAGE_RECORD_BYTES,
                    1));
            bytes = Math.addExact(bytes, checkedArrayBytes(termCount, Integer.BYTES, 8));
            bytes = Math.addExact(bytes, checkedArrayBytes(termCount, Long.BYTES, 4));
            bytes = Math.addExact(bytes, checkedArrayBytes(physicalPageCount, Integer.BYTES, 2));
            bytes = Math.addExact(bytes, checkedArrayBytes(logicalPageCount, Integer.BYTES, 19));
            bytes = Math.addExact(bytes, checkedArrayBytes(payloadLength, Byte.BYTES, 1));
            return bytes;
        } catch (final ArithmeticException exception) {
            throw corrupt("Persistent G5 decoded posting evidence footprint overflows.", exception);
        }
    }

    private static long checkedArrayBytes(
            final long elementCount,
            final int elementBytes,
            final int arrayCopies) {
        if (elementCount < 0L || elementBytes <= 0 || arrayCopies <= 0) {
            throw corrupt("Persistent G5 decoded posting evidence footprint is invalid.");
        }
        final long singleArrayBytes = Math.multiplyExact(elementCount, (long) elementBytes);
        return Math.multiplyExact(singleArrayBytes, (long) arrayCopies);
    }

    private static void validateReservedZero(final ByteBuffer buffer, final int start, final int end) {
        for (int index = start; index < end; index++) {
            if (buffer.get(index) != 0) {
                throw corrupt("Persistent barrel header has non-zero reserved bytes.");
            }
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

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }

    private static CorruptBarrelException corrupt(final String message, final Throwable cause) {
        return new CorruptBarrelException(message, cause);
    }

    /**
     * Header extracted from the on-disk barrel format and validated during reopen.
     *
     * @param fileLength full barrel file length in bytes
     * @param barrelId barrel identifier
     * @param barrelGeneration barrel generation
     * @param maxDoc logical document count for the barrel
     * @param pageTargetBytes posting page target used for payload page partitioning
     * @param regionTableOffset region table start offset
     * @param regionCount number of contiguous regions in the barrel footer
     * @param termCount number of indexed terms
     * @param physicalPageCount physical posting page count
     * @param sliceCount posting slice count
     * @param payloadLength total payload byte length
     * @param layoutFormatId persistent posting layout id
     */
    private record Header(
            int minorVersion,
            long fileLength,
            long barrelId,
            long barrelGeneration,
            int maxDoc,
            int pageTargetBytes,
            long regionTableOffset,
            int regionCount,
            int termCount,
            int physicalPageCount,
            int sliceCount,
            int payloadLength,
            int layoutFormatId) {
    }

    /**
     * Parsed term table columns backing key lookup and slice ownership.
     *
     * @param fieldIds term field identifiers
     * @param termHashHighs high 64 bits of term hashes
     * @param termHashLows low 64 bits of term hashes
     * @param firstSliceIndexes start position in slice-directory per term
     * @param sliceCounts owned slice counts per term
     * @param postingCounts posting count aggregated by term
     */
    private record TermTable(
            int[] fieldIds,
            long[] termHashHighs,
            long[] termHashLows,
            int[] firstSliceIndexes,
            int[] sliceCounts,
            int[] postingCounts) {
    }

    /**
     * Parsed physical page directory entries for diagnostics and validation.
     *
     * @param starts byte offsets of each page
     * @param usedBytes used bytes per page
     */
    private record PageDirectory(int[] starts, int[] usedBytes) {
    }

    /**
     * Parsed G5 logical page directory entries.
     */
    private record G5LogicalPageDirectory(
            int[] termIndexes,
            int[] physicalPageIndexes,
            int[] payloadOffsets,
            int[] pageOffsets,
            int[] logicalLengths,
            int[] payloadLengths,
            int[] postingCounts,
            int[] baseLocalDocIds,
            int[] firstLocalDocIds,
            int[] lastLocalDocIds,
            int[] nextFirstLocalDocIds,
            int[] docIdCodecIds,
            int[] docLaneOffsets,
            int[] docLaneLengths,
            int[] valueLaneOffsets,
            int[] valueLaneLengths,
            int[] positionModes,
            int[] positionReferenceLaneOffsets,
            int[] positionReferenceLaneLengths) {

    }

    /**
     * Decoded primitive evidence reconstructed from validated G5 payload lanes.
     */
    private record G5DecodedEvidence(
            int[] starts,
            int[] localDocIds,
            int[] frequencies,
            int[] positionRecordOffsets,
            boolean hasExternalPositionReferences) {
    }

    private record G5EvidenceShape(int[] starts, int postingTotal) {
    }
}
