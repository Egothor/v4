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
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Objects;
import java.util.zip.CRC32C;
import org.egothor.kernel.api.exception.ManifestCommitException;
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5PositionMixedStorageMode;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentPositionalRecordSource;

/**
 * Encodes a resident barrel into persistent layout and coordinates safe on-disk publication.
 * <p>
 * The writer builds header/region tables/payload deterministically, computes checksums, emits
 * temporary artifacts, and only then allows durable publication by policy. For G5 positional
 * artifacts, ordinary publication uses writer-derived construction metadata; explicit full
 * validation remains a separate diagnostic path.
 * </p>
 */
final class ResidentPersistentBarrelWriter {

    static final int REGION_RECORD_BYTES = 24;
    static final int TERM_RECORD_BYTES = 40;
    static final int PAGE_RECORD_BYTES = 16;
    static final int SLICE_RECORD_BYTES = 48;
    static final int FRAME_RECORD_BYTES = 24;
    static final int BARREL_V0_REGION_COUNT = 6;
    static final int BARREL_REGION_COUNT = 7;
    static final int BARREL_WITH_CANONICAL_TERM_EVIDENCE_REGION_COUNT = 8;
    static final int BARREL_WITH_DOCUMENT_METADATA_REGION_COUNT = 8;
    static final int BARREL_WITH_DOCUMENT_METADATA_AND_CANONICAL_TERM_EVIDENCE_REGION_COUNT = 9;
    static final int BARREL_WITH_DOCUMENT_METADATA_AND_SCORING_STATISTICS_REGION_COUNT = 9;
    static final int BARREL_WITH_DOCUMENT_METADATA_SCORING_STATISTICS_AND_CANONICAL_TERM_EVIDENCE_REGION_COUNT = 10;
    static final int BARREL_FLAGS = 0;
    static final int BARREL_FOOTER_MAGIC = 0x47424654;
    static final int FIELD_TERM_LOOKUP_LAYOUT_FLAGS = ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID;
    static final int FIELD_TERM_LOOKUP_CODEC_FLAGS = ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID;

    private static final int HEADER_MAGIC_OFFSET = 0;
    private static final int HEADER_MAJOR_VERSION_OFFSET = 4;
    private static final int HEADER_MINOR_VERSION_OFFSET = 8;
    private static final int HEADER_BYTE_ORDER_OFFSET = 12;
    private static final int HEADER_LENGTH_OFFSET = 16;
    private static final int HEADER_FLAGS_OFFSET = 20;
    private static final int HEADER_CHECKSUM_KIND_OFFSET = 24;
    private static final int HEADER_LAYOUT_MODE_OFFSET = 28;
    private static final int HEADER_FILE_LENGTH_OFFSET = 32;
    private static final int HEADER_BARREL_ID_OFFSET = 40;
    private static final int HEADER_BARREL_GENERATION_OFFSET = 48;
    private static final int HEADER_MAX_DOC_OFFSET = 56;
    private static final int HEADER_PAGE_TARGET_OFFSET = 60;
    private static final int HEADER_REGION_TABLE_OFFSET = 64;
    private static final int HEADER_REGION_COUNT_OFFSET = 72;
    private static final int HEADER_TERM_COUNT_OFFSET = 76;
    private static final int HEADER_PAGE_COUNT_OFFSET = 80;
    private static final int HEADER_SLICE_COUNT_OFFSET = 84;
    private static final int HEADER_PAYLOAD_LENGTH_OFFSET = 88;
    private static final int HEADER_CODEC_FORMAT_OFFSET = 92;
    private static final int HEADER_LAYOUT_FORMAT_OFFSET = 96;

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPersistentBarrelWriter() {
    }

    static Path write(
            final Path directory,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex) throws IOException {
        return write(directory, barrelId, barrelGeneration, postingIndex, ResidentG5DocIdCodecProfile.defaults());
    }

    static Path write(
            final Path directory,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile) throws IOException {
        return write(
                directory,
                barrelId,
                barrelGeneration,
                postingIndex,
                g5DocIdCodecProfile,
                ResidentG5PositionProfile.defaults());
    }

    static Path write(
            final Path directory,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentG5PositionProfile g5PositionProfile) throws IOException {
        final ResidentPersistentEncodedBarrel written = writeAndRead(
                directory,
                barrelId,
                barrelGeneration,
                postingIndex,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                ResidentPersistentResourceBounds.unboundedInternal(),
                g5DocIdCodecProfile,
                g5PositionProfile);
        return directory.resolve(written.fileReference().fileName());
    }

    static ResidentPersistentEncodedBarrel writeAndRead(
            final Path directory,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return writeAndRead(
                directory,
                barrelId,
                barrelGeneration,
                postingIndex,
                policy,
                bounds,
                ResidentG5DocIdCodecProfile.defaults());
    }

    static ResidentPersistentEncodedBarrel writeAndRead(
            final Path directory,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile) throws IOException {
        return writeAndRead(
                directory,
                barrelId,
                barrelGeneration,
                postingIndex,
                policy,
                bounds,
                g5DocIdCodecProfile,
                ResidentG5PositionProfile.defaults());
    }

    static ResidentPersistentEncodedBarrel writeAndRead(
            final Path directory,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentG5PositionProfile g5PositionProfile) throws IOException {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
        Files.createDirectories(directory);
        final Path target = directory.resolve(ResidentPersistentFormat.barrelFileName(barrelId, barrelGeneration));
        if (Files.exists(target)) {
            throw new ManifestCommitException("Persistent barrel file already exists for the assigned barrel id.");
        }
        final Path temporary = Files.createTempFile(directory, target.getFileName().toString(), ".tmp");
        boolean moved = false;
        try {
            writeToFile(
                    temporary,
                    barrelId,
                    barrelGeneration,
                    postingIndex,
                    policy,
                    bounds,
                    g5DocIdCodecProfile,
                    g5PositionProfile);
            ResidentPersistentIo.atomicMove(temporary, target, policy);
            moved = true;
            ResidentPersistentIo.forceDirectory(directory, policy);
        } finally {
            if (!moved) {
                Files.deleteIfExists(temporary);
            }
        }
        return ResidentPersistentBarrelReader.read(target, bounds);
    }

    static long estimatedFileLength(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(bounds, "bounds");
        final ResidentPersistentG5PrimaryLayout g5Layout = g5PrimaryLayout(postingIndex, bounds);
        final BarrelLayout layout = BarrelLayout.fromG5(postingIndex, g5Layout,
                ResidentPersistentDocumentMetadata.encodedLength(postingIndex.metadataIndex()),
                ResidentPersistentFieldLengthEvidence.encodedLength(postingIndex.fieldLengthEvidence()),
                ResidentPersistentCanonicalTermEvidence.encodedLength(postingIndex.canonicalTermEvidence()));
        validateBounds(postingIndex, g5Layout, layout, bounds);
        return layout.fileLength;
    }

    static long estimatedPositionsFileLength(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(bounds, "bounds");
        return ResidentPersistentPositionsArtifact.estimatedFileLength(postingIndex.positionalRecordSource(), bounds);
    }

    static long estimatedFieldTermLookupSidecarFileLength(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentFieldTermLookupSelectionPolicy selectionPolicy) {
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(selectionPolicy, "selectionPolicy");
        if (selectionPolicy.modeForTermCount(postingIndex.termCount())
                != ResidentPersistentFieldTermLookupMode.FULL_HASH) {
            return 0L;
        }
        final int termCount = postingIndex.termCount();
        final int bucketCount = selectionPolicy.fullHashBucketCountForTermCount(termCount);
        final int maximumPhysicalBucketCount =
                ResidentPersistentFieldTermFullHashSidecar.maximumPhysicalBucketCountForTermCount(bucketCount, termCount);
        return ResidentPersistentFieldTermFullHashSidecar.fileLengthForBucketCount(maximumPhysicalBucketCount);
    }

    static StagedPersistentEncodedBarrel stageAndReadReference(
            final Path directory,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return stageAndReadReference(
                directory,
                barrelId,
                barrelGeneration,
                postingIndex,
                policy,
                bounds,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                ResidentPersistentPublicationFaultHook.NO_OP);
    }

    static StagedPersistentEncodedBarrel stageAndReadReference(
            final Path directory,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentSkipDirectoryProfile skipDirectoryProfile) throws IOException {
        return stageAndReadReference(
                directory,
                barrelId,
                barrelGeneration,
                postingIndex,
                policy,
                bounds,
                ResidentG5DocIdCodecProfile.defaults(),
                skipDirectoryProfile,
                ResidentG5PositionProfile.defaults(),
                ResidentPersistentPublicationFaultHook.NO_OP);
    }

    static StagedPersistentEncodedBarrel stageAndReadReference(
            final Path directory,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        return stageAndReadReference(
                directory,
                barrelId,
                barrelGeneration,
                postingIndex,
                policy,
                bounds,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                faultHook);
    }

    static StagedPersistentEncodedBarrel stageAndReadReference(
            final Path directory,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        return stageAndReadReference(
                directory,
                barrelId,
                barrelGeneration,
                postingIndex,
                policy,
                bounds,
                g5DocIdCodecProfile,
                skipDirectoryProfile,
                ResidentG5PositionProfile.defaults(),
                faultHook);
    }

    static StagedPersistentEncodedBarrel stageAndReadReference(
            final Path directory,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentG5PositionProfile g5PositionProfile,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        return stageAndReadReference(
                directory,
                barrelId,
                barrelGeneration,
                postingIndex,
                policy,
                bounds,
                g5DocIdCodecProfile,
                skipDirectoryProfile,
                g5PositionProfile,
                faultHook,
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT);
    }

    static StagedPersistentEncodedBarrel stageAndReadReference(
            final Path directory,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentG5PositionProfile g5PositionProfile,
            final ResidentPersistentPublicationFaultHook faultHook,
            final ResidentPersistentFieldTermLookupSelectionPolicy fieldTermLookupSelectionPolicy) throws IOException {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        Objects.requireNonNull(skipDirectoryProfile, "skipDirectoryProfile");
        Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        Objects.requireNonNull(faultHook, "faultHook");
        Objects.requireNonNull(fieldTermLookupSelectionPolicy, "fieldTermLookupSelectionPolicy");
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
        Files.createDirectories(directory);
        final Path target = directory.resolve(ResidentPersistentFormat.barrelFileName(barrelId, barrelGeneration));
        if (Files.exists(target)) {
            throw new ManifestCommitException("Persistent barrel file already exists for the assigned barrel id.");
        }
        final Path stagingDirectory = Files.createTempDirectory(directory, target.getFileName().toString() + ".stage-");
        final Path stagedFile = stagingDirectory.resolve(target.getFileName());
        boolean staged = false;
        try {
            Files.createFile(stagedFile);
            final ResidentPersistentPositionEvidencePlan positionEvidencePlan = positionEvidencePlan(
                    postingIndex, g5PositionProfile);
            final ResidentPersistentG5PrimaryLayout g5Layout = postingIndex.hasPositionalEvidence()
                    ? positionalLayout(postingIndex, bounds, g5DocIdCodecProfile, g5PositionProfile, positionEvidencePlan)
                    : ResidentPersistentG5PrimaryLayout.fromPostingIndex(postingIndex, g5DocIdCodecProfile);
            writeToFile(stagedFile, barrelId, barrelGeneration, postingIndex, g5Layout, policy, bounds);
            final ResidentPersistentEncodedBarrel validated = ResidentPersistentBarrelReader.read(stagedFile, bounds);
            final ResidentPersistentPositionsArtifact.WriteResult positionsWriteResult =
                    writePositionsIfRequired(
                            stagingDirectory,
                            validated.fileReference(),
                            g5Layout,
                            positionEvidencePlan,
                            policy,
                            bounds,
                            g5PositionProfile);
            final ResidentPersistentSkipDirectoryArtifact.WriteResult skipWriteResult =
                    ResidentPersistentSkipDirectoryArtifact.writeStandalone(
                            stagingDirectory,
                            validated.fileReference(),
                            g5Layout,
                            skipDirectoryProfile,
                            policy);
            final FieldTermLookupSidecarWriteResult fieldTermLookupWriteResult =
                    writeFieldTermLookupSidecarIfSelected(
                            stagingDirectory,
                            directory,
                            validated.fileReference(),
                            postingIndex,
                            g5Layout,
                            fieldTermLookupSelectionPolicy,
                            policy);
            final ResidentBarrelStaticAttributes staticAttributes =
                    staticAttributes(positionEvidencePlan, g5Layout, g5PositionProfile);
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.AFTER_STAGED_BARREL_WRITE_BEFORE_FINAL_MOVE,
                    stagedFile,
                    target,
                    barrelGeneration);
            staged = true;
            return new StagedPersistentEncodedBarrel(
                    stagingDirectory,
                    stagedFile,
                    target,
                    validated.fileReference(),
                    positionsWriteResult.required() ? positionsWriteResult.path() : null,
                    positionsWriteResult.required()
                            ? directory.resolve(positionsWriteResult.path().getFileName())
                            : null,
                    positionsWriteResult.reference(),
                    skipWriteResult.stagedFiles(),
                    skipWriteResult.targetFiles(),
                    skipWriteResult.references(),
                    fieldTermLookupWriteResult.mode(),
                    fieldTermLookupWriteResult.stagedFile(),
                    fieldTermLookupWriteResult.targetFile(),
                    fieldTermLookupWriteResult.reference(),
                    fieldTermLookupWriteResult.policyFingerprint(),
                    staticAttributes);
        } finally {
            if (!staged) {
                deleteStagingDirectoryContentsIfPresent(stagingDirectory);
            }
        }
    }

    private static void writeToFile(
            final Path target,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentG5PositionProfile g5PositionProfile) throws IOException {
        final ResidentPersistentG5PrimaryLayout g5Layout = g5PrimaryLayout(
                postingIndex,
                bounds,
                g5DocIdCodecProfile,
                g5PositionProfile);
        writeToFile(target, barrelId, barrelGeneration, postingIndex, g5Layout, policy, bounds);
    }

    private static void writeToFile(
            final Path target,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentG5PrimaryLayout g5Layout,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final byte[] evidence = ResidentPersistentCanonicalTermEvidence.toBytes(
                barrelId,
                barrelGeneration,
                postingIndex.canonicalTermEvidence(),
                bounds);
        final byte[] metadata = ResidentPersistentDocumentMetadata.toBytes(
                barrelId,
                barrelGeneration,
                postingIndex.metadataIndex(),
                bounds);
        final byte[] fieldLengths = ResidentPersistentFieldLengthEvidence.toBytes(
                barrelId,
                barrelGeneration,
                postingIndex.fieldLengthEvidence(),
                bounds);
        final BarrelLayout layout = BarrelLayout.fromG5(
                postingIndex,
                g5Layout,
                metadata.length,
                fieldLengths.length,
                evidence.length);
        validateBounds(postingIndex, g5Layout, layout, bounds);
        final byte[] identity = ResidentPersistentDocumentIdentity.toBytes(barrelId, barrelGeneration,
                postingIndex.identityIndex());
        final byte[] header = headerBytes(barrelId, barrelGeneration, postingIndex, g5Layout, layout);
        final byte[] regionTable = regionTableBytes(layout.regions);
        final byte[] termTable = termTableBytes(postingIndex, g5Layout);
        final byte[] pageDirectory = pageDirectoryBytes(postingIndex, g5Layout);
        final byte[] sliceDirectory = g5Layout.logicalPageDirectoryBytes().array();
        final byte[] frameDirectory = new byte[0];
        final byte[] payload = g5Layout.payload;
        final long checksum = crc32c(
                header,
                regionTable,
                termTable,
                pageDirectory,
                sliceDirectory,
                frameDirectory,
                payload,
                identity,
                metadata,
                fieldLengths,
                evidence);
        final byte[] footer = footerBytes(layout.footerOffset, checksum);
        try (FileChannel channel = FileChannel.open(
                target,
                StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            writeFully(channel, header);
            writeFully(channel, regionTable);
            writeFully(channel, termTable);
            writeFully(channel, pageDirectory);
            writeFully(channel, sliceDirectory);
            writeFully(channel, frameDirectory);
            writeFully(channel, payload);
            writeFully(channel, identity);
            writeFully(channel, metadata);
            writeFully(channel, fieldLengths);
            writeFully(channel, evidence);
            writeFully(channel, footer);
            ResidentPersistentIo.forceFile(channel, policy);
        }
    }

    private static ResidentPersistentG5PrimaryLayout g5PrimaryLayout(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentResourceBounds bounds) {
        return g5PrimaryLayout(
                postingIndex,
                bounds,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentG5PositionProfile.defaults());
    }

    private static ResidentPersistentG5PrimaryLayout g5PrimaryLayout(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentResourceBounds bounds,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentG5PositionProfile g5PositionProfile) {
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        if (!postingIndex.hasPositionalEvidence()) {
            return ResidentPersistentG5PrimaryLayout.fromPostingIndex(postingIndex, g5DocIdCodecProfile);
        }
        return positionalLayout(postingIndex, bounds, g5DocIdCodecProfile, g5PositionProfile,
                positionEvidencePlan(postingIndex, g5PositionProfile));
    }

    private static ResidentPersistentG5PrimaryLayout positionalLayout(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentResourceBounds bounds,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentG5PositionProfile g5PositionProfile,
            final ResidentPersistentPositionEvidencePlan positionEvidencePlan) {
        final ResidentPersistentG5PositionReferenceSource positionReferences =
                ResidentPersistentPositionsArtifact.positionReferences(positionEvidencePlan, bounds);
        final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                postingIndex,
                postingIndex.positionalTermSelectionCopy(),
                positionReferences,
                g5DocIdCodecProfile,
                g5PositionProfile);
        if (g5PositionProfile.mixedStorageMode() == ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED
                && layout.hasMixedPositionPages()) {
            final ResidentPersistentG5PositionReferenceSource optimizedPositionReferences =
                    ResidentPersistentPositionsArtifact.positionReferences(
                            positionEvidencePlan.externalOnlySource(layout.externalPositionRecordsCopy()),
                            bounds);
            layout.patchMixedExternalReferences(
                    optimizedPositionReferences,
                    ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED);
        } else {
            layout.patchMixedExternalReferences(
                    positionReferences,
                    ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED);
        }
        return layout;
    }

    private static ResidentPersistentPositionEvidencePlan positionEvidencePlan(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentG5PositionProfile g5PositionProfile) {
        return ResidentPersistentPositionEvidencePlan.from(postingIndex.positionalRecordSource(), g5PositionProfile);
    }

    private static ResidentPersistentPositionsArtifact.WriteResult writePositionsIfRequired(
            final Path stagingDirectory,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentG5PrimaryLayout g5Layout,
            final ResidentPersistentPositionEvidencePlan positionEvidencePlan,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentG5PositionProfile g5PositionProfile) throws IOException {
        ResidentPositionalRecordSource source = positionEvidencePlan;
        ResidentG5PositionMixedStorageMode validationMode = ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED;
        if (g5PositionProfile.mixedStorageMode() == ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED
                && g5Layout.hasMixedPositionPages()) {
            source = positionEvidencePlan.externalOnlySource(g5Layout.externalPositionRecordsCopy());
            validationMode = ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED;
        }
        if (!source.hasPositions() || source.positionRecordCount() == 0
                || !hasExternalPositionRecords(g5Layout.externalPositionRecordsCopy())) {
            return ResidentPersistentPositionsArtifact.WriteResult.notRequired(
                    stagingDirectory.resolve(ResidentPersistentFormat.positionsFileName(
                            owner.barrelId(),
                            owner.barrelGeneration())));
        }
        final ResidentPersistentPositionsArtifact.WriteResult writeResult =
                ResidentPersistentPositionsArtifact.writeStandalone(stagingDirectory, owner, source, policy, bounds);
        g5Layout.validatePositionReferences(writeResult.positionReferences(), validationMode);
        return writeResult;
    }

    private static boolean hasExternalPositionRecords(final boolean[] externalPositionRecords) {
        for (final boolean external : externalPositionRecords) {
            if (external) {
                return true;
            }
        }
        return false;
    }

    private static FieldTermLookupSidecarWriteResult writeFieldTermLookupSidecarIfSelected(
            final Path stagingDirectory,
            final Path targetDirectory,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentG5PrimaryLayout g5Layout,
            final ResidentPersistentFieldTermLookupSelectionPolicy selectionPolicy,
            final ResidentManifestPublicationPolicy publicationPolicy) throws IOException {
        final ResidentPersistentFieldTermLookupMode mode = selectionPolicy.modeForTermCount(postingIndex.termCount());
        if (mode != ResidentPersistentFieldTermLookupMode.FULL_HASH) {
            return FieldTermLookupSidecarWriteResult.notRequired(mode);
        }
        final ResidentPersistentFieldTermLookupSidecarReference reference =
                ResidentPersistentFieldTermLookupSidecarReference.of(owner.barrelId(), owner.barrelGeneration());
        final Path stagedFile = stagingDirectory.resolve(reference.fileName());
        final Path targetFile = targetDirectory.resolve(reference.fileName());
        if (Files.exists(targetFile)) {
            throw new ManifestCommitException(
                    "Persistent field-term lookup sidecar already exists for the assigned barrel id.");
        }
        final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding binding =
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        owner.barrelId(),
                        owner.barrelGeneration(),
                        owner.fileLength(),
                        owner.checksumCrc32c());
        final ResidentPersistentFieldTermFullHashSidecar.FieldTermMetadataSource metadata =
                fieldTermLookupMetadata(postingIndex, g5Layout);
        final int bucketCount = selectionPolicy.fullHashBucketCountForTermCount(metadata.termCount());
        final int maximumProbeCount = selectionPolicy.fullHashMaximumProbeCount(bucketCount);
        final long policyFingerprint = selectionPolicy.policyFingerprint();
        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                stagedFile,
                binding,
                bucketCount,
                maximumProbeCount,
                policyFingerprint,
                metadata,
                publicationPolicy,
                ResidentPersistentFieldTermFullHashSidecar.DEFAULT_SORT_MEMORY_RECORDS);
        ResidentPersistentFieldTermFullHashSidecar.validateFileAgainstMetadata(
                stagedFile,
                binding,
                policyFingerprint,
                metadata);
        return new FieldTermLookupSidecarWriteResult(
                mode,
                stagedFile,
                targetFile,
                reference,
                policyFingerprint);
    }

    private static ResidentPersistentFieldTermFullHashSidecar.FieldTermMetadataSource
            fieldTermLookupMetadata(
                    final ResidentEncodedPostingIndex postingIndex,
                    final ResidentPersistentG5PrimaryLayout g5Layout) {
        return new PostingIndexFieldTermMetadataSource(
                postingIndex,
                g5Layout.firstPageIndexes,
                g5Layout.pageCounts,
                FIELD_TERM_LOOKUP_LAYOUT_FLAGS,
                FIELD_TERM_LOOKUP_CODEC_FLAGS);
    }

    private record PostingIndexFieldTermMetadataSource(
            ResidentEncodedPostingIndex postingIndex,
            int[] firstPageIndexes,
            int[] pageCounts,
            int layoutFlags,
            int codecFlags) implements ResidentPersistentFieldTermFullHashSidecar.FieldTermMetadataSource {

        private PostingIndexFieldTermMetadataSource {
            postingIndex = Objects.requireNonNull(postingIndex, "postingIndex");
            firstPageIndexes = Objects.requireNonNull(firstPageIndexes, "firstPageIndexes");
            pageCounts = Objects.requireNonNull(pageCounts, "pageCounts");
            final int termCount = postingIndex.termCount();
            if (firstPageIndexes.length != termCount || pageCounts.length != termCount) {
                throw new IllegalArgumentException("Field-term sidecar page metadata must match term count.");
            }
            if (layoutFlags < 0 || codecFlags < 0) {
                throw new IllegalArgumentException("Field-term sidecar flags must be non-negative.");
            }
        }

        @Override
        public int termCount() {
            return this.postingIndex.termCount();
        }

        @Override
        public int fieldId(final int termIndex) {
            return this.postingIndex.termFieldId(termIndex);
        }

        @Override
        public long termHashHigh(final int termIndex) {
            return this.postingIndex.termHashHigh(termIndex);
        }

        @Override
        public long termHashLow(final int termIndex) {
            return this.postingIndex.termHashLow(termIndex);
        }

        @Override
        public int postingCount(final int termIndex) {
            return this.postingIndex.termPostingCount(termIndex);
        }

        @Override
        public int firstSliceIndex(final int termIndex) {
            return this.firstPageIndexes[termIndex];
        }

        @Override
        public int sliceCount(final int termIndex) {
            return this.pageCounts[termIndex];
        }
    }

    private static ResidentBarrelStaticAttributes staticAttributes(
            final ResidentPersistentPositionEvidencePlan positionEvidencePlan,
            final ResidentPersistentG5PrimaryLayout g5Layout,
            final ResidentG5PositionProfile g5PositionProfile) {
        if (!positionEvidencePlan.hasPositions()) {
            return ResidentBarrelStaticAttributes.absent();
        }
        if (!positionEvidencePlan.lossy() && !g5Layout.hasMixedPositionPages()) {
            return ResidentBarrelStaticAttributes.absent();
        }
        return ResidentBarrelStaticAttributes.of(
                g5Layout.hasMixedPositionPages(),
                g5PositionProfile.mixedStorageMode(),
                positionEvidencePlan.truncatedRecordCount(),
                positionEvidencePlan.truncatedPositionValueCount());
    }

    private static void validateBounds(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentG5PrimaryLayout g5Layout,
            final BarrelLayout layout,
            final ResidentPersistentResourceBounds bounds) {
        bounds.validateBarrelTermCount(postingIndex.termCount());
        bounds.validateBarrelPhysicalPageCount(g5Layout.physicalPageStarts.length);
        bounds.validateBarrelSliceCount(g5Layout.logicalPageCount());
        bounds.validatePayloadBytes(g5Layout.payload.length);
        postingIndex.validateDocumentMaterialization();
        ResidentPersistentDocumentMetadata.validateResourceBounds(postingIndex.metadataIndex(), bounds);
        bounds.validateCanonicalTermEvidenceEntryCount(postingIndex.canonicalTermEvidence().count());
        bounds.validateCanonicalTermEvidenceBytes(postingIndex.canonicalTermEvidence().byteArenaLength());
        bounds.validateFieldLengthFieldCount(postingIndex.fieldLengthEvidence().fieldCount());
        bounds.validateFieldLengthBytes(ResidentPersistentFieldLengthEvidence.encodedLength(
                postingIndex.fieldLengthEvidence()));
        bounds.validateBarrelFileBytes(layout.fileLength);
    }

    private static byte[] headerBytes(
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentG5PrimaryLayout g5Layout,
            final BarrelLayout layout) {
        final ByteBuffer buffer = littleEndianBuffer(ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES);
        buffer.putInt(HEADER_MAGIC_OFFSET, ResidentPersistentFormat.BARREL_MAGIC);
        buffer.putInt(HEADER_MAJOR_VERSION_OFFSET, ResidentPersistentFormat.MAJOR_VERSION);
        buffer.putInt(HEADER_MINOR_VERSION_OFFSET, ResidentPersistentFormat.MINOR_VERSION);
        buffer.putInt(HEADER_BYTE_ORDER_OFFSET, ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        buffer.putInt(HEADER_LENGTH_OFFSET, ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES);
        buffer.putInt(HEADER_FLAGS_OFFSET, BARREL_FLAGS);
        buffer.putInt(HEADER_CHECKSUM_KIND_OFFSET, ResidentPersistentChecksumKind.CRC32C.code());
        buffer.putInt(HEADER_LAYOUT_MODE_OFFSET, ResidentPersistentLayoutMode.G5_PRIMARY_PAGE_LANE.code());
        buffer.putLong(HEADER_FILE_LENGTH_OFFSET, layout.fileLength);
        buffer.putLong(HEADER_BARREL_ID_OFFSET, barrelId);
        buffer.putLong(HEADER_BARREL_GENERATION_OFFSET, barrelGeneration);
        buffer.putInt(HEADER_MAX_DOC_OFFSET, postingIndex.maxDoc());
        buffer.putInt(HEADER_PAGE_TARGET_OFFSET, postingIndex.pageTargetBytes());
        buffer.putLong(HEADER_REGION_TABLE_OFFSET, layout.regionTableOffset);
        buffer.putInt(HEADER_REGION_COUNT_OFFSET, layout.regions.size());
        buffer.putInt(HEADER_TERM_COUNT_OFFSET, postingIndex.termCount());
        buffer.putInt(HEADER_PAGE_COUNT_OFFSET, g5Layout.physicalPageStarts.length);
        buffer.putInt(HEADER_SLICE_COUNT_OFFSET, g5Layout.logicalPageCount());
        buffer.putInt(HEADER_PAYLOAD_LENGTH_OFFSET, g5Layout.payload.length);
        buffer.putInt(HEADER_CODEC_FORMAT_OFFSET, ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID);
        buffer.putInt(HEADER_LAYOUT_FORMAT_OFFSET, ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID);
        return buffer.array();
    }

    private static byte[] regionTableBytes(final List<ResidentPersistentRegion> regions) {
        final ByteBuffer buffer = littleEndianBuffer(REGION_RECORD_BYTES * regions.size());
        for (final ResidentPersistentRegion region : regions) {
            buffer.putInt(region.kind().code());
            buffer.putInt(0);
            buffer.putLong(region.offset());
            buffer.putLong(region.length());
        }
        return buffer.array();
    }

    private static byte[] termTableBytes(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentG5PrimaryLayout g5Layout) {
        final int[] fieldIds = postingIndex.fieldIdsCopy();
        final long[] highs = postingIndex.termHashHighsCopy();
        final long[] lows = postingIndex.termHashLowsCopy();
        final int[] postingCounts = postingIndex.postingCountsCopy();
        final ByteBuffer buffer = littleEndianBuffer(TERM_RECORD_BYTES * fieldIds.length);
        for (int index = 0; index < fieldIds.length; index++) {
            buffer.putInt(fieldIds[index]);
            buffer.putInt(0);
            buffer.putLong(highs[index]);
            buffer.putLong(lows[index]);
            buffer.putInt(g5Layout.firstPageIndexes[index]);
            buffer.putInt(g5Layout.pageCounts[index]);
            buffer.putInt(postingCounts[index]);
            buffer.putInt(0);
        }
        return buffer.array();
    }

    private static byte[] pageDirectoryBytes(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentG5PrimaryLayout g5Layout) {
        final ByteBuffer buffer = littleEndianBuffer(PAGE_RECORD_BYTES * g5Layout.physicalPageStarts.length);
        for (int index = 0; index < g5Layout.physicalPageStarts.length; index++) {
            buffer.putInt(g5Layout.physicalPageStarts[index]);
            buffer.putInt(g5Layout.physicalPageUsedBytes[index]);
            buffer.putInt(postingIndex.pageTargetBytes() - g5Layout.physicalPageUsedBytes[index]);
            buffer.putInt(0);
        }
        return buffer.array();
    }

    private static byte[] footerBytes(final long footerOffset, final long checksum) {
        final ByteBuffer buffer = littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        buffer.putInt(BARREL_FOOTER_MAGIC);
        buffer.putInt(ResidentPersistentChecksumKind.CRC32C.code());
        buffer.putLong(0L);
        buffer.putLong(footerOffset);
        buffer.putLong(checksum);
        return buffer.array();
    }

    private static ByteBuffer littleEndianBuffer(final int bytes) {
        return ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static long crc32c(final byte[]... blocks) {
        final CRC32C checksum = new CRC32C();
        for (final byte[] block : blocks) {
            checksum.update(block, 0, block.length);
        }
        return checksum.getValue();
    }

    private static void writeFully(final FileChannel channel, final byte[] bytes) throws IOException {
        final ByteBuffer buffer = ByteBuffer.wrap(bytes);
        while (buffer.hasRemaining()) {
            channel.write(buffer);
        }
    }

    private static void deleteStagingDirectoryContentsIfPresent(final Path stagingDirectory) throws IOException {
        if (!Files.isDirectory(stagingDirectory)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(stagingDirectory)) {
            for (final Path path : stream) {
                Files.deleteIfExists(path);
            }
        }
        Files.deleteIfExists(stagingDirectory);
    }

    /**
     * Computed barrel-region layout derived from posting index shape and payload size.
     *
     * <p>Offsets and derived regions are normalized to barrel format order and emitted with a footer.</p>
     *
     * @param fileLength total file length in bytes
     * @param regionTableOffset byte offset of the region table
     * @param footerOffset footer start offset
     * @param regions ordered regions written to disk
     */
    private record BarrelLayout(
            long fileLength,
            long regionTableOffset,
            long footerOffset,
            List<ResidentPersistentRegion> regions) {

        static BarrelLayout fromG5(
                final ResidentEncodedPostingIndex index,
                final ResidentPersistentG5PrimaryLayout g5Layout,
                final int metadataBytes,
                final int fieldLengthBytes,
                final int evidenceBytes) {
            return fromG5Counts(
                    index.termCount(),
                    g5Layout.physicalPageStarts.length,
                    g5Layout.logicalPageCount(),
                    g5Layout.payload.length,
                    ResidentPersistentDocumentIdentity.toBytes(0L, 0L, index.identityIndex()).length,
                    metadataBytes,
                    fieldLengthBytes,
                    evidenceBytes);
        }

        static BarrelLayout fromG5Metrics(
                final ResidentEncodedPostingIndex index,
                final ResidentEncodedPostingIndex.G5PrimaryLayoutMetrics metrics,
                final int metadataBytes,
                final int fieldLengthBytes,
                final int evidenceBytes) {
            return fromG5Counts(
                    index.termCount(),
                    metrics.physicalPageCount(),
                    metrics.logicalPageCount(),
                    metrics.payloadLength(),
                    ResidentPersistentDocumentIdentity.toBytes(0L, 0L, index.identityIndex()).length,
                    metadataBytes,
                    fieldLengthBytes,
                    evidenceBytes);
        }

        private static BarrelLayout fromG5Counts(
                final int termCount,
                final int physicalPageCount,
                final int logicalPageCount,
                final int payloadBytes,
                final int identityBytes,
                final int metadataBytes,
                final int fieldLengthBytes,
                final int evidenceBytes) {
            if (metadataBytes < ResidentPersistentDocumentMetadata.HEADER_BYTES) {
                throw new IllegalArgumentException("document metadata bytes must include the metadata header.");
            }
            if (fieldLengthBytes < ResidentPersistentFieldLengthEvidence.HEADER_BYTES) {
                throw new IllegalArgumentException(
                        "scoring statistics bytes must include the scoring statistics header.");
            }
            if (evidenceBytes < 0) {
                throw new IllegalArgumentException("canonical term evidence bytes must be non-negative: " + evidenceBytes);
            }
            final int regionCount = evidenceBytes == 0
                    ? BARREL_WITH_DOCUMENT_METADATA_AND_SCORING_STATISTICS_REGION_COUNT
                    : BARREL_WITH_DOCUMENT_METADATA_SCORING_STATISTICS_AND_CANONICAL_TERM_EVIDENCE_REGION_COUNT;
            final long regionTableOffset = ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES;
            final long termTableOffset = Math.addExact(regionTableOffset, (long) regionCount * REGION_RECORD_BYTES);
            final long termTableLength = checkedLength(termCount, TERM_RECORD_BYTES, "term table");
            final long pageDirectoryOffset = Math.addExact(termTableOffset, termTableLength);
            final long pageDirectoryLength = checkedLength(physicalPageCount, PAGE_RECORD_BYTES, "page directory");
            final long logicalPageDirectoryOffset = Math.addExact(pageDirectoryOffset, pageDirectoryLength);
            final long logicalPageDirectoryLength = checkedLength(
                    logicalPageCount,
                    ResidentPersistentG5PrimaryLayout.LOGICAL_PAGE_RECORD_BYTES,
                    "G5 logical page directory");
            final long frameDirectoryOffset = Math.addExact(logicalPageDirectoryOffset, logicalPageDirectoryLength);
            final long frameDirectoryLength = 0L;
            final long payloadOffset = Math.addExact(frameDirectoryOffset, frameDirectoryLength);
            final long payloadLength = payloadBytes;
            final long identityOffset = Math.addExact(payloadOffset, payloadLength);
            final long identityLength = identityBytes;
            final long metadataOffset = Math.addExact(identityOffset, identityLength);
            final long metadataLength = metadataBytes;
            final long fieldLengthOffset = Math.addExact(metadataOffset, metadataLength);
            final long fieldLengthLength = fieldLengthBytes;
            final long evidenceOffset = Math.addExact(fieldLengthOffset, fieldLengthLength);
            final long evidenceLength = evidenceBytes;
            final long footerOffset = Math.addExact(evidenceOffset, evidenceLength);
            final long fileLength = Math.addExact(footerOffset, ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
            final List<ResidentPersistentRegion> regions = evidenceBytes == 0
                    ? List.of(
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.TERM_TABLE,
                                    termTableOffset,
                                    termTableLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.PAGE_DIRECTORY,
                                    pageDirectoryOffset,
                                    pageDirectoryLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.SLICE_DIRECTORY,
                                    logicalPageDirectoryOffset,
                                    logicalPageDirectoryLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.FRAME_DIRECTORY,
                                    frameDirectoryOffset,
                                    frameDirectoryLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.PAYLOAD,
                                    payloadOffset,
                                    payloadLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.DOCUMENT_IDENTITY,
                                    identityOffset,
                                    identityLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.DOCUMENT_METADATA,
                                    metadataOffset,
                                    metadataLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.SCORING_STATISTICS,
                                    fieldLengthOffset,
                                    fieldLengthLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.FOOTER,
                                    footerOffset,
                                    ResidentPersistentFormat.FOOTER_LENGTH_BYTES))
                    : List.of(
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.TERM_TABLE,
                                    termTableOffset,
                                    termTableLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.PAGE_DIRECTORY,
                                    pageDirectoryOffset,
                                    pageDirectoryLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.SLICE_DIRECTORY,
                                    logicalPageDirectoryOffset,
                                    logicalPageDirectoryLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.FRAME_DIRECTORY,
                                    frameDirectoryOffset,
                                    frameDirectoryLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.PAYLOAD,
                                    payloadOffset,
                                    payloadLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.DOCUMENT_IDENTITY,
                                    identityOffset,
                                    identityLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.DOCUMENT_METADATA,
                                    metadataOffset,
                                    metadataLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.SCORING_STATISTICS,
                                    fieldLengthOffset,
                                    fieldLengthLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE,
                                    evidenceOffset,
                                    evidenceLength),
                            new ResidentPersistentRegion(
                                    ResidentPersistentRegionKind.FOOTER,
                                    footerOffset,
                                    ResidentPersistentFormat.FOOTER_LENGTH_BYTES));
            return new BarrelLayout(fileLength, regionTableOffset, footerOffset, regions);
        }

        private static long checkedLength(final int count, final int recordBytes, final String regionName) {
            if (count < 0) {
                throw new IllegalArgumentException(regionName + " count must be non-negative: " + count);
            }
            return Math.multiplyExact((long) count, (long) recordBytes);
        }
    }

    /**
     * Mutable publication staging tuple used when atomically materializing a persistent barrel.
     *
     * @param stagingDirectory temporary staging directory
     * @param stagedFile temporary staged payload
     * @param targetFile target publication path
     * @param fileReference published barrel descriptor
     */
    record StagedPersistentEncodedBarrel(
            Path stagingDirectory,
            Path stagedFile,
            Path targetFile,
            ResidentPersistentBarrelFileReference fileReference,
            Path stagedPositionsFile,
            Path targetPositionsFile,
            ResidentPersistentPositionsFileReference positionsFileReference,
            Path[] stagedSkipFiles,
            Path[] targetSkipFiles,
            ResidentPersistentSkipDirectoryFileReference[] skipDirectoryFileReferences,
            ResidentPersistentFieldTermLookupMode fieldTermLookupMode,
            Path stagedFieldTermLookupFile,
            Path targetFieldTermLookupFile,
            ResidentPersistentFieldTermLookupSidecarReference fieldTermLookupSidecarReference,
            long fieldTermLookupPolicyFingerprint,
            ResidentBarrelStaticAttributes staticAttributes) {

        /**
         * Creates an invariant-checked staged barrel publication holder.
         *
         * @param stagingDirectory working directory
         * @param stagedFile staged barrel file
         * @param targetFile final barrel file
         * @param fileReference publication metadata
         */
        StagedPersistentEncodedBarrel {
            stagingDirectory = Objects.requireNonNull(stagingDirectory, "stagingDirectory");
            stagedFile = Objects.requireNonNull(stagedFile, "stagedFile");
            targetFile = Objects.requireNonNull(targetFile, "targetFile");
            fileReference = Objects.requireNonNull(fileReference, "fileReference");
            if ((stagedPositionsFile == null) != (targetPositionsFile == null)
                    || (stagedPositionsFile == null) != (positionsFileReference == null)) {
                throw new IllegalArgumentException("Positions staging paths and reference must be all present or absent.");
            }
            stagedSkipFiles = stagedSkipFiles == null ? new Path[0] : stagedSkipFiles.clone();
            targetSkipFiles = targetSkipFiles == null ? new Path[0] : targetSkipFiles.clone();
            skipDirectoryFileReferences = skipDirectoryFileReferences == null
                    ? new ResidentPersistentSkipDirectoryFileReference[0]
                    : skipDirectoryFileReferences.clone();
            if (fieldTermLookupMode == null) {
                fieldTermLookupMode = ResidentPersistentFieldTermLookupMode.NONE;
            }
            if ((stagedFieldTermLookupFile == null) != (targetFieldTermLookupFile == null)
                    || (stagedFieldTermLookupFile == null) != (fieldTermLookupSidecarReference == null)) {
                throw new IllegalArgumentException(
                        "Field-term lookup sidecar staging paths and reference must be all present or absent.");
            }
            if (fieldTermLookupMode != ResidentPersistentFieldTermLookupMode.FULL_HASH
                    && stagedFieldTermLookupFile != null) {
                throw new IllegalArgumentException("Field-term lookup sidecar path requires FULL_HASH mode.");
            }
            if (fieldTermLookupMode == ResidentPersistentFieldTermLookupMode.FULL_HASH
                    && stagedFieldTermLookupFile == null) {
                throw new IllegalArgumentException("FULL_HASH mode requires a field-term lookup sidecar path.");
            }
            if (staticAttributes == null) {
                staticAttributes = ResidentBarrelStaticAttributes.absent();
            }
            if (stagedSkipFiles.length != targetSkipFiles.length
                    || stagedSkipFiles.length != skipDirectoryFileReferences.length) {
                throw new IllegalArgumentException(
                        "Skip-directory staging paths and references must have matching lengths.");
            }
        }

        void publish(final ResidentManifestPublicationPolicy policy) throws IOException {
            publish(policy, ResidentPersistentPublicationFaultHook.NO_OP);
        }

        void publish(
                final ResidentManifestPublicationPolicy policy,
                final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.BEFORE_FINAL_BARREL_MOVE,
                    this.stagedFile,
                    this.targetFile,
                    this.fileReference.barrelGeneration());
            ResidentPersistentIo.atomicMove(this.stagedFile, this.targetFile, policy);
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.AFTER_FINAL_BARREL_MOVE,
                    this.targetFile,
                    null,
                    this.fileReference.barrelGeneration());
            ResidentPersistentIo.forceDirectory(this.targetFile.getParent(), policy);
            if (this.stagedPositionsFile != null) {
                ResidentPersistentIo.atomicMove(this.stagedPositionsFile, this.targetPositionsFile, policy);
                ResidentPersistentIo.forceDirectory(this.targetPositionsFile.getParent(), policy);
            }
            for (int index = 0; index < this.stagedSkipFiles.length; index++) {
                ResidentPersistentIo.atomicMove(this.stagedSkipFiles[index], this.targetSkipFiles[index], policy);
                ResidentPersistentIo.forceDirectory(this.targetSkipFiles[index].getParent(), policy);
            }
            if (this.stagedFieldTermLookupFile != null) {
                ResidentPersistentIo.atomicMove(this.stagedFieldTermLookupFile, this.targetFieldTermLookupFile, policy);
                ResidentPersistentIo.forceDirectory(this.targetFieldTermLookupFile.getParent(), policy);
            }
            Files.deleteIfExists(this.stagingDirectory);
        }

        void discard() throws IOException {
            discard(ResidentPersistentPublicationFaultHook.NO_OP);
        }

        void discard(final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.BEFORE_STAGED_BARREL_DISCARD,
                    this.stagedFile,
                    this.stagingDirectory,
                    this.fileReference.barrelGeneration());
            Files.deleteIfExists(this.stagedFile);
            if (this.stagedPositionsFile != null) {
                Files.deleteIfExists(this.stagedPositionsFile);
            }
            for (final Path stagedSkipFile : this.stagedSkipFiles) {
                Files.deleteIfExists(stagedSkipFile);
            }
            if (this.stagedFieldTermLookupFile != null) {
                Files.deleteIfExists(this.stagedFieldTermLookupFile);
            }
            Files.deleteIfExists(this.stagingDirectory);
        }
    }

    private record FieldTermLookupSidecarWriteResult(
            ResidentPersistentFieldTermLookupMode mode,
            Path stagedFile,
            Path targetFile,
            ResidentPersistentFieldTermLookupSidecarReference reference,
            long policyFingerprint) {

        static FieldTermLookupSidecarWriteResult notRequired(final ResidentPersistentFieldTermLookupMode mode) {
            return new FieldTermLookupSidecarWriteResult(mode, null, null, null, 0L);
        }
    }
}
