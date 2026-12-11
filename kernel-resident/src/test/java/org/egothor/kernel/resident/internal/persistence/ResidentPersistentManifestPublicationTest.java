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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.zip.CRC32C;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.exception.ManifestCommitException;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.posting.PostingListDescriptor;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.CanonicalTermEvidenceMode;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.FieldProjectionPlan;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.ResidentPersistentCompatibilityMetadata;
import org.egothor.kernel.resident.ResidentPersistentCleanupOptions;
import org.egothor.kernel.resident.ResidentPersistentCleanupResult;
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.ResidentLiveDocsRepresentationPolicy;
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.egothor.kernel.resident.internal.posting.ResidentBoundTermEntry;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentFieldTermKeyLookupRuntimeAccounting;
import org.egothor.kernel.resident.internal.posting.ResidentPositionalRecordSource;
import org.egothor.kernel.query.execution.ExecutionPostingCursor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentManifestPublicationTest {

    private static final String TITLE_FIELD = "title";
    private static final String BODY_FIELD = "body";
    private static final int TITLE_FIELD_ID = 1;
    private static final int BODY_FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);

    @TempDir
    private Path tempDir;

    private int corruptionCase;

    @Test
    void defaultPolicyIsRobustGenerationPointer() {
        final ResidentManifestPublicationPolicy policy = ResidentManifestPublicationPolicy.DEFAULT_ROBUST;

        assertEquals("DEFAULT_ROBUST", policy.profileName());
        assertEquals(ResidentManifestPublicationStrategy.GENERATION_POINTER, policy.strategy());
        assertTrue(policy.requireAtomicMove());
        assertEquals(ResidentFileForceMode.REQUIRED, policy.fileForceMode());
        assertEquals(ResidentDirectorySyncMode.BEST_EFFORT, policy.directorySyncMode());
        assertEquals(ResidentWriterLockMode.REQUIRED, policy.writerLockMode());
        policy.validateImplemented();
    }

    @Test
    void strictPolicyPresetsValidate() {
        ResidentManifestPublicationPolicy.UNIX_LOCAL_STRICT.validateImplemented();
        ResidentManifestPublicationPolicy.WINDOWS_LOCAL_STRICT.validateImplemented();
        ResidentManifestPublicationPolicy.NETWORK_CONSERVATIVE.validateImplemented();

        assertEquals(ResidentDirectorySyncMode.REQUIRED,
                ResidentManifestPublicationPolicy.UNIX_LOCAL_STRICT.directorySyncMode());
        assertEquals(ResidentDirectorySyncMode.BEST_EFFORT,
                ResidentManifestPublicationPolicy.WINDOWS_LOCAL_STRICT.directorySyncMode());
    }

    @Test
    void futurePublicationStrategiesFailValidationClearly() {
        final ResidentManifestPublicationPolicy singleManifest = new ResidentManifestPublicationPolicy(
                "future",
                ResidentManifestPublicationStrategy.SINGLE_MANIFEST_ATOMIC_REPLACE,
                true,
                ResidentFileForceMode.REQUIRED,
                ResidentDirectorySyncMode.BEST_EFFORT,
                ResidentWriterLockMode.REQUIRED);

        assertThrows(UnsupportedOperationException.class, singleManifest::validateImplemented);
    }

    @Test
    void inPlaceManifestPublicationIsNotRepresentable() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentManifestPublicationPolicy(
                "unsafe",
                ResidentManifestPublicationStrategy.GENERATION_POINTER,
                false,
                ResidentFileForceMode.REQUIRED,
                ResidentDirectorySyncMode.BEST_EFFORT,
                ResidentWriterLockMode.REQUIRED));
    }

    @Test
    void moduleInfoStillExportsOnlyResidentFacade() throws IOException {
        final String moduleInfo = Files.readString(moduleInfoPath(), StandardCharsets.UTF_8);

        assertTrue(moduleInfo.contains("exports org.egothor.kernel.resident;"));
        assertFalse(moduleInfo.contains("exports org.egothor.kernel.resident.internal.persistence"));
        assertFalse(moduleInfo.contains("exports org.egothor.kernel.resident.internal.posting"));
    }

    @Test
    void invalidResourceBoundsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentResourceBounds(
                0,
                1,
                1,
                1,
                1L,
                1L,
                1L,
                1L,
                1L,
                1L,
                1));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentResourceBounds(
                1,
                1,
                1,
                1,
                1L,
                1L,
                1L,
                1L,
                1L,
                1L,
                0));
    }

    @Test
    void resourceBoundsRejectOversizedManifestBarrelLiveDocsAndTotalFootprint() throws IOException {
        final ResidentPersistentManifestFile manifestFile = writeManifest(1L, entry(1L, 0L, 1L, 2));
        final Path barrelFile = this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(1L, 0L));
        final Path liveDocsFile = this.tempDir.resolve(ResidentPersistentFormat.liveDocsFileName(1L, 1L));

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestReader.read(
                this.tempDir.resolve(ResidentPersistentFormat.manifestFileName(1L)),
                this.tempDir,
                bounds(Files.size(this.tempDir.resolve(ResidentPersistentFormat.manifestFileName(1L))) - 1L,
                        Long.MAX_VALUE,
                        Long.MAX_VALUE,
                        Long.MAX_VALUE,
                        Long.MAX_VALUE)));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(
                barrelFile,
                bounds(Long.MAX_VALUE, Files.size(barrelFile) - 1L, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE)));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocsReader.read(
                liveDocsFile,
                bounds(Long.MAX_VALUE, Long.MAX_VALUE, Files.size(liveDocsFile) - 1L, Long.MAX_VALUE,
                        Long.MAX_VALUE)));

        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(manifestFile), policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(
                this.tempDir,
                bounds(Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, 1L)));
    }

    @Test
    void resourceBoundsRejectEmptyManifestTotalFootprint() throws IOException {
        final Path manifestPath = ResidentPersistentManifestWriter.write(
                this.tempDir,
                manifest(1L, 1L),
                policy());
        final ResidentPersistentManifestFile manifestFile =
                ResidentPersistentManifestReader.read(manifestPath, this.tempDir);
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(manifestFile), policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(
                this.tempDir,
                bounds(Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE,
                        manifestFile.fileLength() - 1L)));
    }

    @Test
    void resourceBoundsRejectHugeGenericLiveDocsBeforeAllocation() {
        final ResidentPersistentResourceBounds tinyBounds = bounds(
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                128L,
                Long.MAX_VALUE,
                Long.MAX_VALUE);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocs.fromLiveDocs(
                new HugeDeletedLiveDocs(),
                tinyBounds,
                Integer.MAX_VALUE));
    }

    @Test
    void writesAndReadsAllLiveLiveDocs() throws IOException {
        final Path file = ResidentPersistentLiveDocsWriter.write(
                this.tempDir,
                1L,
                7L,
                ResidentPersistentLiveDocs.allLive(3),
                policy());

        final ResidentPersistentLiveDocsFile read = ResidentPersistentLiveDocsReader.read(file);

        assertEquals(1L, read.manifestGeneration());
        assertEquals(7L, read.barrelId());
        assertEquals(3, read.liveDocs().maxDoc());
        assertEquals(3, read.liveDocs().liveCount());
        assertTrue(read.liveDocs().allLive());
        assertEquals(file.getFileName().toString(), read.fileReference().fileName());
        assertEquals(read.fileLength(), read.fileReference().fileLength());
        assertEquals(read.fileChecksumCrc32c(), read.fileReference().checksumCrc32c());
    }

    @Test
    void writesAndReadsBitsetLiveDocsWithDeletions() throws IOException {
        final ResidentPersistentLiveDocs liveDocs = ResidentPersistentLiveDocs.bitSet(5, new long[] {0b10101L});
        final Path file = ResidentPersistentLiveDocsWriter.write(this.tempDir, 2L, 8L, liveDocs, policy());

        final ResidentPersistentLiveDocsFile read = ResidentPersistentLiveDocsReader.read(file);

        assertEquals(3, read.liveDocs().liveCount());
        assertEquals(2, read.liveDocs().deletedCount());
        assertTrue(read.liveDocs().isLive(0));
        assertFalse(read.liveDocs().isLive(1));
        assertTrue(read.liveDocs().isLive(4));
        assertEquals(file.getFileName().toString(), read.fileReference().fileName());
        assertEquals(read.fileLength(), read.fileReference().fileLength());
        assertEquals(read.fileChecksumCrc32c(), read.fileReference().checksumCrc32c());
    }

    @Test
    void writesAndReadsPack7DeletedListLiveDocsWithDeletions() throws IOException {
        final ResidentPersistentLiveDocs liveDocs =
                ResidentPersistentLiveDocs.deletedDocIdList(10, new int[] {1, 4, 7});
        final Path file = ResidentPersistentLiveDocsWriter.write(this.tempDir, 2L, 9L, liveDocs, policy());

        final ResidentPersistentLiveDocsFile read = ResidentPersistentLiveDocsReader.read(file);

        assertEquals(ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7,
                read.liveDocs().representation());
        assertEquals(7, read.liveDocs().liveCount());
        assertEquals(3, read.liveDocs().deletedCount());
        assertTrue(read.liveDocs().isLive(0));
        assertFalse(read.liveDocs().isLive(1));
        assertFalse(read.liveDocs().isLive(4));
        assertTrue(read.liveDocs().isLive(9));
        assertEquals(file.getFileName().toString(), read.fileReference().fileName());
        assertEquals(read.fileLength(), read.fileReference().fileLength());
        assertEquals(read.fileChecksumCrc32c(), read.fileReference().checksumCrc32c());
    }

    @Test
    void liveDocsSelectionPolicyChoosesAllLivePack7AndBitsetRepresentations() {
        final ResidentPersistentResourceBounds defaultBounds = bounds();

        final ResidentPersistentLiveDocs allLive = ResidentPersistentLiveDocs.fromLiveDocs(
                testLiveDocs(8),
                defaultBounds,
                8);
        final ResidentPersistentLiveDocs sparseDeleted = ResidentPersistentLiveDocs.fromLiveDocs(
                testLiveDocs(100, 2),
                defaultBounds,
                100);
        final ResidentPersistentLiveDocs denseDeleted = ResidentPersistentLiveDocs.fromLiveDocs(
                testLiveDocs(64, 0, 1, 2, 3, 4, 5, 6, 7),
                boundsWithLiveDocsPolicy(ResidentLiveDocsRepresentationPolicy.bitsetOnly()),
                64);

        assertEquals(ResidentPersistentLiveDocsRepresentation.ALL_LIVE, allLive.representation());
        assertEquals(ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7,
                sparseDeleted.representation());
        assertEquals(ResidentPersistentLiveDocsRepresentation.LIVE_BITSET, denseDeleted.representation());
    }

    @Test
    void decodedDeletedListLimitForcesBitsetBeforeAllocation() {
        final ResidentLiveDocsRepresentationPolicy limitedPolicy = new ResidentLiveDocsRepresentationPolicy(
                true,
                1,
                Integer.BYTES,
                1024L,
                100);

        final ResidentPersistentLiveDocs liveDocs = ResidentPersistentLiveDocs.fromLiveDocs(
                testLiveDocs(16, 3, 9),
                boundsWithLiveDocsPolicy(limitedPolicy),
                16);

        assertEquals(ResidentPersistentLiveDocsRepresentation.LIVE_BITSET, liveDocs.representation());
        assertFalse(liveDocs.isLive(3));
        assertFalse(liveDocs.isLive(9));
    }

    @Test
    void pack7ScratchFallbackValidatesBitsetLimitBeforeAllocation() {
        final ResidentLiveDocsRepresentationPolicy limitedPolicy = new ResidentLiveDocsRepresentationPolicy(
                true,
                2,
                2L * Integer.BYTES,
                1L,
                100);
        final ResidentPersistentResourceBounds limitedBounds = new ResidentPersistentResourceBounds(
                16,
                1024,
                1024,
                1024,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                200L,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                16,
                limitedPolicy);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocs.fromLiveDocs(
                testLiveDocs(1024, 1, 4),
                limitedBounds,
                1024));
    }

    @Test
    void liveDocsWriterTemporaryValidationUsesCallerRepresentationBounds() throws IOException {
        final int[] deletedDocIds = stridedDeletedDocIds(140_000, 2);
        final ResidentLiveDocsRepresentationPolicy largePack7Policy = new ResidentLiveDocsRepresentationPolicy(
                true,
                deletedDocIds.length,
                deletedDocIds.length * (long) Integer.BYTES,
                2L * 1024L * 1024L,
                100);
        final ResidentPersistentResourceBounds bounds = boundsWithLiveDocsPolicy(largePack7Policy);
        final ResidentPersistentLiveDocs liveDocs =
                ResidentPersistentLiveDocs.deletedDocIdList(140_000, deletedDocIds);

        final Path file = ResidentPersistentLiveDocsWriter.write(
                this.tempDir,
                3L,
                11L,
                liveDocs,
                policy(),
                ResidentPersistentPublicationFaultHook.NO_OP,
                bounds);
        final ResidentPersistentLiveDocsFile reopened = ResidentPersistentLiveDocsReader.read(file, bounds);

        assertEquals(ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7,
                reopened.liveDocs().representation());
        assertEquals(deletedDocIds.length, reopened.liveDocs().deletedCount());
    }

    @Test
    void rejectsUnsupportedLiveDocsSpecificVersion() throws IOException {
        final Path file = writeLiveDocs(1L, 7L, ResidentPersistentLiveDocs.allLive(2));
        final byte[] bytes = Files.readAllBytes(file);
        putInt(bytes, 4L, ResidentPersistentLiveDocsWriter.LIVE_DOCS_MAJOR_VERSION + 1);
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocsReader.read(file));
    }

    @Test
    void g7b0BumpsSharedPersistentFormatVersionForFieldLengths() {
        assertEquals(0, ResidentPersistentFormat.MAJOR_VERSION);
        assertEquals(5, ResidentPersistentFormat.MINOR_VERSION);
        assertEquals(2, ResidentPersistentLiveDocsWriter.LIVE_DOCS_MAJOR_VERSION);
        assertEquals(0, ResidentPersistentLiveDocsWriter.LIVE_DOCS_MINOR_VERSION);
    }

    @Test
    void rejectsMalformedPack7DeletedListPayload() throws IOException {
        final Path file = writeLiveDocs(1L, 7L, ResidentPersistentLiveDocs.deletedDocIdList(4, new int[] {1}));
        final byte[] bytes = Files.readAllBytes(file);
        bytes[ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES] = 0;
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocsReader.read(file));
    }

    @Test
    void rejectsUnsupportedLiveDocsRepresentationKindDirectly() throws IOException {
        final Path positiveKind = writeRawLiveDocs(
                1L,
                7L,
                99,
                1,
                1,
                0,
                new byte[0]);
        assertLiveDocsCorruption(positiveKind);

        final Path negativeKind = writeRawLiveDocs(
                1L,
                7L,
                -1,
                1,
                1,
                0,
                new byte[0]);
        assertLiveDocsCorruption(negativeKind);
    }

    @Test
    void rejectsInvalidAllLiveCountCombinationsDirectly() throws IOException {
        final Path file = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_ALL_LIVE,
                2,
                1,
                1,
                new byte[0]);

        assertLiveDocsCorruption(file);
    }

    @Test
    void rejectsInvalidPack7DeletedListCountCombinationsDirectly() throws IOException {
        final Path zeroDeleted = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_DELETED_DOCID_LIST_PACK7,
                2,
                2,
                0,
                new byte[0]);
        assertLiveDocsCorruption(zeroDeleted);

        final Path invalidSum = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_DELETED_DOCID_LIST_PACK7,
                4,
                2,
                1,
                new byte[] {1});
        assertLiveDocsCorruption(invalidSum);
    }

    @Test
    void rejectsInvalidBitsetCountCombinationsDirectly() throws IOException {
        final byte[] payload = bitsetPayload(0b10101L);
        final Path file = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_BITSET,
                5,
                4,
                1,
                payload);

        assertLiveDocsCorruption(file);
    }

    @Test
    void rejectsPack7OverflowAndNonCanonicalDeletedListValuesDirectly() throws IOException {
        final Path overflow = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_DELETED_DOCID_LIST_PACK7,
                2,
                1,
                1,
                new byte[] {(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, 0x08});
        assertLiveDocsCorruption(overflow);

        final Path nonCanonical = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_DELETED_DOCID_LIST_PACK7,
                2,
                1,
                1,
                new byte[] {(byte) 0x81, 0});
        assertLiveDocsCorruption(nonCanonical);
    }

    @Test
    void rejectsTruncatedPack7DeletedListValuesDirectly() throws IOException {
        final Path truncatedValue = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_DELETED_DOCID_LIST_PACK7,
                2,
                1,
                1,
                new byte[] {(byte) 0x80});
        assertLiveDocsCorruption(truncatedValue);

        final Path fewerDecodedValues = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_DELETED_DOCID_LIST_PACK7,
                3,
                1,
                2,
                new byte[] {1});
        assertLiveDocsCorruption(fewerDecodedValues);
    }

    @Test
    void rejectsPack7DeletedListDecodedCountMismatchAndTrailingBytesDirectly() throws IOException {
        final Path extraDecodedValue = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_DELETED_DOCID_LIST_PACK7,
                3,
                1,
                2,
                new byte[] {1, 1, 1});

        assertLiveDocsCorruption(extraDecodedValue);
    }

    @Test
    void rejectsPack7DeletedListNonIncreasingAndOutOfBoundsIdsDirectly() throws IOException {
        final Path duplicateDeletedDocId = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_DELETED_DOCID_LIST_PACK7,
                4,
                2,
                2,
                new byte[] {2, 0});
        assertLiveDocsCorruption(duplicateDeletedDocId);

        final Path outOfBoundsDeletedDocId = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_DELETED_DOCID_LIST_PACK7,
                3,
                2,
                1,
                new byte[] {4});
        assertLiveDocsCorruption(outOfBoundsDeletedDocId);
    }

    @Test
    void rejectsRepresentationSpecificPayloadLengthInconsistenciesDirectly() throws IOException {
        final Path allLiveWithPayload = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_ALL_LIVE,
                1,
                1,
                0,
                new byte[] {0});
        assertLiveDocsCorruption(allLiveWithPayload);

        final Path bitsetWrongLength = writeRawLiveDocs(
                1L,
                7L,
                ResidentPersistentLiveDocsWriter.REPRESENTATION_BITSET,
                65,
                64,
                1,
                bitsetPayload(-1L));
        assertLiveDocsCorruption(bitsetWrongLength);
    }

    @Test
    void deletedListBatchFilterSkipsDeletedLocalDocIds() {
        final ResidentPersistentLiveDocs liveDocs =
                ResidentPersistentLiveDocs.deletedDocIdList(8, new int[] {2, 5});
        final int[] acceptedLocalDocIds = new int[8];
        final int[] acceptedFrequencies = new int[8];
        final CountingHitSink sink = new CountingHitSink(acceptedLocalDocIds, acceptedFrequencies);

        final long liveHits = liveDocs.offerLiveBatch(
                11L,
                new int[] {0, 1, 2, 3, 4, 5, 6},
                new int[] {7, 6, 5, 4, 3, 2, 1},
                7,
                sink);

        assertEquals(5L, liveHits);
        assertEquals(5, sink.count());
        assertArrayEquals(new int[] {0, 1, 3, 4, 6}, Arrays.copyOf(acceptedLocalDocIds, sink.count()));
        assertArrayEquals(new int[] {7, 6, 4, 3, 1}, Arrays.copyOf(acceptedFrequencies, sink.count()));
    }

    @Test
    void typedBarrelMetadataIsCreatedFromValidatedBarrelFile() throws IOException {
        final Path file = writeBarrel(12L, 4L, "alpha beta", 2);

        final ResidentPersistentEncodedBarrel barrel = ResidentPersistentBarrelReader.read(file);
        final ResidentPersistentBarrelFileReference reference = barrel.fileReference();

        assertEquals(file.getFileName().toString(), reference.fileName());
        assertEquals(12L, reference.barrelId());
        assertEquals(4L, reference.barrelGeneration());
        assertEquals(2, reference.maxDoc());
        assertEquals(Files.size(file), reference.fileLength());
        assertEquals(ResidentPersistentIo.crc32c(file), reference.checksumCrc32c());
        assertEquals(ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID, reference.codecFormatId());
        assertEquals(ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID, reference.layoutFormatId());
    }

    @Test
    void persistentBarrelWritesG5PrimaryHeaderAndPositionNoneLaneMetadata() throws IOException {
        final Path file = writeBarrel(13L, 0L, "alpha", 1);
        final byte[] bytes = Files.readAllBytes(file);
        final ByteBuffer header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final long logicalPageDirectoryOffset = regionOffset(bytes, ResidentPersistentRegionKind.SLICE_DIRECTORY);

        assertEquals(ResidentPersistentLayoutMode.G5_PRIMARY_PAGE_LANE.code(), header.getInt(28));
        assertEquals(ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID, header.getInt(96));
        assertEquals(ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID,
                getInt(bytes, logicalPageDirectoryOffset + 28L));
        assertEquals(ResidentPersistentFormat.G5_OCCURRENCE_COUNT_PACK7_VALUE_CODEC_ID,
                getInt(bytes, logicalPageDirectoryOffset + 32L));
        assertEquals(ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID, getInt(bytes, logicalPageDirectoryOffset + 36L));
        assertEquals(1, getInt(bytes, logicalPageDirectoryOffset + 44L));
        assertEquals(0, getInt(bytes, logicalPageDirectoryOffset + 48L));
        assertEquals(0, getInt(bytes, logicalPageDirectoryOffset + 52L));
        assertEquals(0, getInt(bytes, logicalPageDirectoryOffset + 56L));
        assertEquals(0, getInt(bytes, logicalPageDirectoryOffset + 68L));
        assertTrue(getInt(bytes, logicalPageDirectoryOffset + 76L) > 0);
        assertEquals(0, getInt(bytes, logicalPageDirectoryOffset + 84L));
        final ResidentEncodedPostingIndex postingIndex = ResidentPersistentBarrelReader.read(file).postingIndex();
        assertTrue(postingIndex.g5PrimaryLayout());
        final PostingListDescriptor descriptor = postingIndex.postingDirectory().descriptor(bodyKey("alpha"));
        assertEquals(1, descriptor.postingCount());
        assertEquals(1, descriptor.pages().size());
        assertEquals(1, descriptor.frames().size());
        assertEquals(0, descriptor.pages().get(0).firstLocalDocId());
        assertEquals(0, descriptor.pages().get(0).lastLocalDocId());
        assertFalse(directoryContainsSuffix(ResidentPersistentFormat.POSITIONS_EXTENSION));
    }

    @Test
    void additionPublicationWritesG5PositionsOnlyForExplicitPositionalSchema() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentReopenResult nonPositional = ResidentPersistentManifestPublication.publishAdditions(
                this.tempDir,
                currentGeneration(),
                List.of(document("doc-non-positional", "", "alpha beta")),
                projectionPlan(),
                new FixedTermHashFunction(),
                IngestProfile.defaultProfile(),
                barrelConfig(),
                emptySchema(),
                compatibility(),
                policy(),
                bounds(),
                ResidentPersistentPublicationFaultHook.NO_OP,
                false,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.externalOnly());

        assertFalse(nonPositional.manifestFile().manifest().entries().getFirst().hasPositionsFileReference());
        assertFalse(nonPositional.barrels().getFirst().barrel().externalPositionsPresent());
        assertFalse(directoryContainsSuffix(ResidentPersistentFormat.POSITIONS_EXTENSION));

        final ResidentPersistentReopenResult positional = ResidentPersistentManifestPublication.publishAdditions(
                this.tempDir,
                nonPositional.manifestFile().manifest().manifestGeneration(),
                List.of(document("doc-positional", "", "alpha beta alpha")),
                projectionPlan(),
                new FixedTermHashFunction(),
                IngestProfile.defaultProfile(),
                barrelConfig(),
                positionalBodySchema(),
                compatibility(),
                policy(),
                bounds(),
                ResidentPersistentPublicationFaultHook.NO_OP,
                false,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.externalOnly());
        final ResidentPersistentManifestEntry entry =
                positional.manifestFile().manifest().entries().get(1);
        final ResidentPersistentReopenedBarrel reopened = positional.barrels().get(1);

        assertTrue(entry.hasPositionsFileReference());
        assertTrue(Files.exists(this.tempDir.resolve(entry.positionsFileReference().fileName())));
        assertTrue(reopened.barrel().externalPositionsPresent());
        assertNotNull(reopened.positionsFileReference());
        assertNotNull(reopened.positionsDescriptor());
        assertEquals(entry.positionsFileReference().fileName(), reopened.positionsFileReference().fileName());
    }

    @Test
    void structuralReopenRejectsMissingOrWrongOwnerG5PositionsArtifact() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentReopenResult positional = ResidentPersistentManifestPublication.publishAdditions(
                this.tempDir,
                currentGeneration(),
                List.of(document("doc-positional", "", "alpha beta alpha")),
                projectionPlan(),
                new FixedTermHashFunction(),
                IngestProfile.defaultProfile(),
                barrelConfig(),
                positionalBodySchema(),
                compatibility(),
                policy(),
                bounds(),
                ResidentPersistentPublicationFaultHook.NO_OP,
                false,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.externalOnly());
        final ResidentPersistentManifestEntry entry = positional.manifestFile().manifest().entries().getFirst();
        final Path positionsFile = this.tempDir.resolve(entry.positionsFileReference().fileName());
        final byte[] validPositions = Files.readAllBytes(positionsFile);

        Files.delete(positionsFile);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));

        Files.write(positionsFile, validPositions);
        putLongInFileAndRefreshChecksum(positionsFile, 48L, entry.barrelId() + 1L);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    @Test
    void reopenRequiresManifestPositionsReferenceOnlyForPositionExternalBarrels() throws IOException {
        final ResidentPersistentManifestEntry positionalEntry =
                positionsEntry(1L, 0L, 1L, 2, "positional without reference");
        final ResidentPersistentManifestEntry missingReference = withoutPositionsReference(positionalEntry);
        final Path missingReferenceManifest = writeUncheckedManifest(1L, missingReference);
        ResidentPersistentCurrentPointerWriter.write(
                this.tempDir,
                pointer(1L, missingReferenceManifest),
                policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));

        final ResidentPersistentManifestEntry nonPositionalEntry = entry(2L, 0L, 2L, 2);
        final ResidentPersistentPositionsArtifact.WriteResult positions = ResidentPersistentPositionsArtifact.writeStandalone(
                this.tempDir,
                nonPositionalEntry.barrelFileReference(),
                new TestPositionRecordSource(new int[][] {new int[] {1}}),
                policy(),
                bounds());
        final ResidentPersistentManifestEntry unexpectedReference = withPositionsReference(
                nonPositionalEntry,
                positions.reference());
        final Path unexpectedReferenceManifest = writeUncheckedManifest(2L, unexpectedReference);
        ResidentPersistentCurrentPointerWriter.write(
                this.tempDir,
                pointer(2L, unexpectedReferenceManifest),
                policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    @Test
    void structuralReopenRejectsG5PositionsGenerationAndOwnerBindingMismatch() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentReopenResult positional = ResidentPersistentManifestPublication.publishAdditions(
                this.tempDir,
                currentGeneration(),
                List.of(document("doc-positional", "", "alpha beta alpha")),
                projectionPlan(),
                new FixedTermHashFunction(),
                IngestProfile.defaultProfile(),
                barrelConfig(),
                positionalBodySchema(),
                compatibility(),
                policy(),
                bounds(),
                ResidentPersistentPublicationFaultHook.NO_OP,
                false,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.externalOnly());
        final ResidentPersistentManifestEntry entry = positional.manifestFile().manifest().entries().getFirst();
        final Path positionsFile = this.tempDir.resolve(entry.positionsFileReference().fileName());
        final byte[] validPositions = Files.readAllBytes(positionsFile);

        putLongInFileAndRefreshChecksum(positionsFile, 56L, entry.barrelGeneration() + 1L);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));

        Files.write(positionsFile, validPositions);
        putLongInFileAndRefreshChecksum(positionsFile, 64L, entry.barrelFileLength() + 1L);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));

        Files.write(positionsFile, validPositions);
        putLongInFileAndRefreshChecksum(positionsFile, 72L, entry.barrelChecksumCrc32c() + 1L);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    @Test
    void persistentBarrelStoresG5DocDeltasAfterFixedPageBase() throws IOException {
        final Path file = writeDeltaOnlyBarrel(14L, 0L, "alpha", 2);
        final byte[] bytes = Files.readAllBytes(file);
        final long logicalPageDirectoryOffset = regionOffset(bytes, ResidentPersistentRegionKind.SLICE_DIRECTORY);

        assertEquals(2, getInt(bytes, logicalPageDirectoryOffset + 44L));
        assertEquals(0, getInt(bytes, logicalPageDirectoryOffset + 48L));
        assertEquals(0, getInt(bytes, logicalPageDirectoryOffset + 52L));
        assertEquals(1, getInt(bytes, logicalPageDirectoryOffset + 56L));
        assertTrue(getInt(bytes, logicalPageDirectoryOffset + 68L) > 0);
        assertDecoded(ResidentPersistentBarrelReader.read(file).postingIndex().cursor(bodyKey("alpha")), new int[] {0, 1});
    }

    @Test
    void persistentG5LogicalPageUnsupportedCodecModeAndLaneBoundsFailClosed() throws IOException {
        assertG5PageCorruptionRejected(28L, 99);
        assertG5PageCorruptionRejected(32L, 99);
        assertG5PageCorruptionRejected(36L, ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID + 1);
        assertG5PageCorruptionRejected(68L, 999);
    }

    @Test
    void persistentG5HeaderRejectsPageTargetTooSmallForLogicalPageMetadata() throws IOException {
        final Path file = writeBarrel(15L, 0L, "alpha", 1);
        final byte[] bytes = Files.readAllBytes(file);
        putInt(bytes, 60L, ResidentPersistentFormat.MINIMUM_PAGE_TARGET_BYTES);
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    @Test
    void persistentG5TermPostingCountIsValidatedBeforeEvidenceAllocation() throws IOException {
        final Path file = writeBarrel(16L, 0L, "alpha", 1);
        final byte[] bytes = Files.readAllBytes(file);
        final long termTableOffset = regionOffset(bytes, ResidentPersistentRegionKind.TERM_TABLE);
        putInt(bytes, termTableOffset + 32L, Integer.MAX_VALUE);
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    @Test
    void persistentG5DecodedEvidenceFootprintIsResourceBoundedBeforeAllocation() throws IOException {
        final Path file = writeBarrel(19L, 0L, "alpha", 1);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(
                file,
                bounds(Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, 16L)));
    }

    @Test
    void persistentG5DecodedEvidenceFootprintAccountingIsOverflowSafe() {
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.checkedG5ReopenRuntimeBytes(
                1,
                1,
                1,
                Long.MAX_VALUE,
                1));
    }

    @Test
    void persistentG5LogicalPagesMustPackWithoutPhysicalPageGaps() throws IOException {
        final Path file = writeBarrel(17L, 0L, "alpha", 1);
        final byte[] bytes = Files.readAllBytes(file);
        final int pageTargetBytes = getInt(bytes, 60L);
        final long physicalPageDirectoryOffset = regionOffset(bytes, ResidentPersistentRegionKind.PAGE_DIRECTORY);
        final long logicalPageDirectoryOffset = regionOffset(bytes, ResidentPersistentRegionKind.SLICE_DIRECTORY);
        final int usedBytes = getInt(bytes, physicalPageDirectoryOffset + 4L);
        putInt(bytes, physicalPageDirectoryOffset + 4L, usedBytes + 1);
        putInt(bytes, physicalPageDirectoryOffset + 8L, pageTargetBytes - usedBytes - 1);
        putInt(bytes, logicalPageDirectoryOffset + 12L, 1);
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    @Test
    void persistentG5LogicalPageLocalDocIdsMustStayInsideMaxDoc() throws IOException {
        final Path file = writeBarrel(18L, 0L, "alpha", 1);
        final byte[] bytes = Files.readAllBytes(file);
        final long logicalPageDirectoryOffset = regionOffset(bytes, ResidentPersistentRegionKind.SLICE_DIRECTORY);
        putInt(bytes, logicalPageDirectoryOffset + 48L, 1);
        putInt(bytes, logicalPageDirectoryOffset + 52L, 1);
        putInt(bytes, logicalPageDirectoryOffset + 56L, 1);
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    @Test
    void typedDurableMetadataRejectsInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentBarrelFileReference(
                ResidentPersistentFormat.barrelFileName(1L, 0L),
                2L,
                0L,
                1,
                128L,
                0L,
                ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID,
                ResidentPersistentFormat.COMPACT_LOGICAL_PAGE_LAYOUT_FORMAT_ID));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentBarrelFileReference(
                ResidentPersistentFormat.barrelFileName(1L, 0L),
                1L,
                0L,
                1,
                -1L,
                0L,
                ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID,
                ResidentPersistentFormat.COMPACT_LOGICAL_PAGE_LAYOUT_FORMAT_ID));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentLiveDocsFileReference(
                ResidentPersistentFormat.liveDocsFileName(1L, 3L),
                2L,
                3L,
                1,
                1,
                0,
                64L,
                0L));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentLiveDocsFileReference(
                ResidentPersistentFormat.liveDocsFileName(1L, 3L),
                1L,
                3L,
                1,
                0,
                0,
                64L,
                0L));
    }

    @Test
    void rejectsLiveDocsChecksumMismatch() throws IOException {
        final Path file = writeLiveDocs(1L, 7L, ResidentPersistentLiveDocs.allLive(2));
        final byte[] bytes = Files.readAllBytes(file);
        bytes[ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES - 1] ^= 0x01;
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocsReader.read(file));
    }

    @Test
    void rejectsTruncatedLiveDocsFile() throws IOException {
        final Path file = writeLiveDocs(1L, 7L, ResidentPersistentLiveDocs.allLive(2));
        final byte[] bytes = Files.readAllBytes(file);
        Files.write(file, Arrays.copyOf(bytes, bytes.length - 1));

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocsReader.read(file));
    }

    @Test
    void rejectsInconsistentLiveDocsCounts() throws IOException {
        final Path file = writeLiveDocs(1L, 7L, ResidentPersistentLiveDocs.allLive(2));
        final byte[] bytes = Files.readAllBytes(file);
        putInt(bytes, 60L, 1);
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocsReader.read(file));
    }

    @Test
    void rejectsLiveDocsBitsetLengthAndCardinalityMismatch() throws IOException {
        final Path lengthFile = writeLiveDocs(1L, 7L, ResidentPersistentLiveDocs.bitSet(5, new long[] {0b10101L}));
        final byte[] lengthBytes = Files.readAllBytes(lengthFile);
        putInt(lengthBytes, 68L, 0);
        refreshFooterChecksum(lengthBytes);
        Files.write(lengthFile, lengthBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocsReader.read(lengthFile));

        final Path countFile = writeLiveDocs(1L, 8L, ResidentPersistentLiveDocs.bitSet(5, new long[] {0b10101L}));
        final byte[] countBytes = Files.readAllBytes(countFile);
        putInt(countBytes, 60L, 4);
        putInt(countBytes, 64L, 1);
        refreshFooterChecksum(countBytes);
        Files.write(countFile, countBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocsReader.read(countFile));
    }

    @Test
    void rejectsLiveDocsNonZeroTailBits() throws IOException {
        final Path file = writeLiveDocs(1L, 7L, ResidentPersistentLiveDocs.bitSet(5, new long[] {0b10101L}));
        final byte[] bytes = Files.readAllBytes(file);
        putLong(bytes, ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES, 0b1_00000L);
        putInt(bytes, 60L, 1);
        putInt(bytes, 64L, 4);
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocsReader.read(file));
    }

    @Test
    void rejectsLiveDocsFilenameIdentityMismatch() throws IOException {
        final Path file = writeLiveDocs(1L, 7L, ResidentPersistentLiveDocs.allLive(2));
        final Path renamed = this.tempDir.resolve(ResidentPersistentFormat.liveDocsFileName(2L, 7L));
        Files.move(file, renamed);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocsReader.read(renamed));
    }

    @Test
    void writesAndReadsManifestWithOneActiveBarrel() throws IOException {
        final ResidentPersistentManifest manifest = manifest(1L, 2L, entry(1L, 0L, 1L, 2));
        final Path file = ResidentPersistentManifestWriter.write(this.tempDir, manifest, policy());

        final ResidentPersistentManifestFile read = ResidentPersistentManifestReader.read(file, this.tempDir);

        assertEquals(1L, read.manifest().manifestGeneration());
        assertEquals(1, read.manifest().entries().size());
        assertEquals(1L, read.manifest().entries().getFirst().barrelId());
        assertFalse(read.manifest().compatibility().present());
    }

    @Test
    void manifestRoundTripPreservesG5PositionsArtifactReference() throws IOException {
        final ResidentPersistentManifestEntry entry = positionsEntry(1L, 0L, 1L, 2, "g5 positions contract");
        final ResidentPersistentManifest manifest = manifest(1L, 2L, entry);
        final Path file = ResidentPersistentManifestWriter.write(this.tempDir, manifest, policy());

        final ResidentPersistentManifestFile read = ResidentPersistentManifestReader.read(file, this.tempDir);
        final ResidentPersistentPositionsFileReference reference =
                read.manifest().entries().getFirst().positionsFileReference();

        assertEquals(ResidentPersistentFormat.positionsFileName(1L, 0L), reference.fileName());
        assertEquals(1L, reference.barrelId());
        assertEquals(0L, reference.barrelGeneration());
        assertEquals(ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID, reference.formatId());
        assertEquals(ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID, reference.layoutId());
        assertEquals(ResidentPersistentFormat.G5_POSITIONS_VERSION, reference.version());
        assertEquals(entry.barrelFileLength(), reference.boundBarrelFileLength());
        assertEquals(entry.barrelChecksumCrc32c(), reference.boundBarrelChecksumCrc32c());
    }

    @Test
    void manifestReferencedMissingG5PositionsArtifactFailsClosed() throws IOException {
        final ResidentPersistentManifestEntry entry = positionsEntry(1L, 0L, 1L, 2, "missing positions");
        final Path file = writeUncheckedManifest(1L, entry);
        Files.delete(this.tempDir.resolve(entry.positionsFileReference().fileName()));

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestReader.read(file, this.tempDir));
    }

    @Test
    void manifestReferencedG5PositionsArtifactMalformedStructureFailsClosed() throws IOException {
        final ResidentPersistentManifestEntry entry = positionsEntry(1L, 0L, 1L, 2, "original positions");
        final Path file = writeUncheckedManifest(1L, entry);
        Files.writeString(
                this.tempDir.resolve(entry.positionsFileReference().fileName()),
                "changed positions",
                StandardCharsets.UTF_8);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestReader.read(file, this.tempDir));
    }

    @Test
    void manifestReferencedG5PositionsArtifactLengthMismatchFailsClosed() throws IOException {
        final ResidentPersistentManifestEntry entry = positionsEntry(1L, 0L, 1L, 2, "original positions");
        final Path file = writeUncheckedManifest(1L, entry);
        Files.writeString(
                this.tempDir.resolve(entry.positionsFileReference().fileName()),
                "x",
                StandardCharsets.UTF_8);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestReader.read(file, this.tempDir));
    }

    @Test
    void rejectsMalformedG5PositionsManifestMetadata() throws IOException {
        final ResidentPersistentManifestEntry entry = positionsEntry(1L, 0L, 1L, 2, "positions metadata");

        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentManifestEntry(
                entry.barrelId(),
                entry.barrelGeneration(),
                entry.maxDoc(),
                entry.liveCount(),
                entry.deletedCount(),
                entry.barrelFileName(),
                entry.liveDocsFileName(),
                entry.barrelFileLength(),
                entry.barrelChecksumCrc32c(),
                entry.liveDocsFileLength(),
                entry.liveDocsChecksumCrc32c(),
                null,
                0L,
                0L,
                null,
                0L,
                0L,
                0,
                0,
                0,
                null,
                entry.positionsFileLength(),
                entry.positionsChecksumCrc32c(),
                ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID,
                ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID,
                ResidentPersistentFormat.G5_POSITIONS_VERSION));
        assertThrows(IllegalArgumentException.class, () -> positionsEntryWithFormatIds(
                entry,
                99,
                ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID,
                ResidentPersistentFormat.G5_POSITIONS_VERSION));
        assertThrows(IllegalArgumentException.class, () -> positionsEntryWithFormatIds(
                entry,
                ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID,
                99,
                ResidentPersistentFormat.G5_POSITIONS_VERSION));
        assertThrows(IllegalArgumentException.class, () -> positionsEntryWithFormatIds(
                entry,
                ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID,
                ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID,
                99));
    }

    @Test
    void rejectsMalformedG5PositionsManifestRowHeaderAndReservedBits() throws IOException {
        final ResidentPersistentManifestEntry entry = positionsEntry(1L, 0L, 1L, 2, "positions row");
        final ResidentPersistentManifest manifest = manifest(1L, 2L, entry);
        final Path minorMismatchFile = ResidentPersistentManifestWriter.write(this.tempDir, manifest, policy());
        final byte[] minorMismatchBytes = Files.readAllBytes(minorMismatchFile);
        ByteBuffer.wrap(minorMismatchBytes)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(8, ResidentPersistentManifestWriter.MANIFEST_MANDATORY_LOCAL_LEXICON_MINOR_VERSION);
        rewriteManifestChecksum(minorMismatchBytes);
        Files.write(minorMismatchFile, minorMismatchBytes);

        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentManifestReader.read(minorMismatchFile, this.tempDir));

        final Path reservedBitsFile = ResidentPersistentManifestWriter.write(this.tempDir, manifest, policy());
        final byte[] reservedBitsBytes = Files.readAllBytes(reservedBitsFile);
        final int positionsReservedOffset = ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES
                + (Long.BYTES * 12)
                + (Integer.BYTES * 11);
        ByteBuffer.wrap(reservedBitsBytes)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(positionsReservedOffset, 1);
        rewriteManifestChecksum(reservedBitsBytes);
        Files.write(reservedBitsFile, reservedBitsBytes);

        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentManifestReader.read(reservedBitsFile, this.tempDir));
    }

    @Test
    void unreferencedG5PositionsArtifactDoesNotAffectReopen() throws IOException {
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        Files.writeString(
                this.tempDir.resolve(ResidentPersistentFormat.positionsFileName(99L, 0L)),
                "unreferenced",
                StandardCharsets.UTF_8);

        final ResidentPersistentReopenResult reopened = ResidentPersistentManifestPublication.reopen(this.tempDir);

        assertEquals(1L, reopened.current().manifestGeneration());
        assertFalse(reopened.manifestFile().manifest().entries().getFirst().hasPositionsFileReference());
    }

    @Test
    void unreferencedSameOwnerG5PositionsArtifactIsNotDiscoveredDuringReopen() throws IOException {
        final ResidentPersistentManifestEntry entry = entry(1L, 0L, 1L, 2);
        final ResidentPersistentManifestFile active = writeManifest(1L, entry);
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        Files.writeString(
                this.tempDir.resolve(ResidentPersistentFormat.positionsFileName(entry.barrelId(), entry.barrelGeneration())),
                "same-owner stale positions",
                StandardCharsets.UTF_8);

        final ResidentPersistentReopenResult reopened = ResidentPersistentManifestPublication.reopen(this.tempDir);

        assertEquals(1L, reopened.current().manifestGeneration());
        assertFalse(reopened.manifestFile().manifest().entries().getFirst().hasPositionsFileReference());
        assertFalse(reopened.barrels().getFirst().barrel().externalPositionsPresent());
    }

    @Test
    void mixedManifestPreservesPositionsOnlyForPositionalRows() throws IOException {
        final ResidentPersistentManifestEntry positionalEntry =
                positionsEntry(1L, 0L, 1L, 2, "mixed positional row");
        final ResidentPersistentManifestEntry nonPositionalEntry = entry(2L, 0L, 1L, 1);
        final ResidentPersistentManifest manifest = new ResidentPersistentManifest(
                1L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                3L,
                List.of(positionalEntry, nonPositionalEntry),
                ResidentPersistentManifestCompatibility.absent());
        final Path manifestFile = ResidentPersistentManifestWriter.write(this.tempDir, manifest, policy());
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(1L, manifestFile), policy());

        final ResidentPersistentReopenResult reopened = ResidentPersistentManifestPublication.reopen(this.tempDir);

        assertTrue(reopened.manifestFile().manifest().entries().getFirst().hasPositionsFileReference());
        assertFalse(reopened.manifestFile().manifest().entries().get(1).hasPositionsFileReference());
        assertTrue(reopened.barrels().getFirst().barrel().externalPositionsPresent());
        assertFalse(reopened.barrels().get(1).barrel().externalPositionsPresent());
        assertNotNull(reopened.barrels().getFirst().positionsFileReference());
        assertNull(reopened.barrels().get(1).positionsFileReference());
    }

    @Test
    void referencedG5PositionsArtifactResourceBoundsFailDuringStructuralReopen() throws IOException {
        final ResidentPersistentManifestEntry entry = positionsEntry(1L, 0L, 1L, 2, "resource bounds");
        final ResidentPersistentManifestFile active = writeManifest(1L, entry);
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final long maxPositionsBytes = entry.positionsFileLength() - 1L;

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(
                this.tempDir,
                boundsWithPositionsLimit(maxPositionsBytes)));
    }

    @Test
    void manifestRoundTripPreservesCompatibilityMetadata() throws IOException {
        final ResidentPersistentManifest manifest = new ResidentPersistentManifest(
                1L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                1L,
                List.of(),
                ResidentPersistentManifestCompatibility.fromPublic(compatibility()));
        final Path file = ResidentPersistentManifestWriter.write(this.tempDir, manifest, policy());

        final ResidentPersistentManifestFile read = ResidentPersistentManifestReader.read(file, this.tempDir);

        assertTrue(read.manifest().compatibility().present());
        read.manifest().compatibility().validateMatches(compatibility());
        assertThrows(CorruptBarrelException.class,
                () -> read.manifest().compatibility().validateMatches(schemaMismatchCompatibility()));
    }

    @Test
    void manifestCompatibilityMetadataIsChecksumCovered() throws IOException {
        final Path manifestFile = writeCompatibilityManifest();
        final byte[] bytes = Files.readAllBytes(manifestFile);
        bytes[ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES] ^= 0x01;
        Files.write(manifestFile, bytes);

        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentManifestReader.read(manifestFile, this.tempDir));
    }

    @Test
    void rejectsUnsupportedCompatibilityMetadataVersion() throws IOException {
        final Path manifestFile = writeCompatibilityManifest();
        final byte[] bytes = Files.readAllBytes(manifestFile);
        final int versionOffset = ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES + Integer.BYTES;
        bytes[versionOffset] = (byte) 0x7f;
        rewriteManifestChecksum(bytes);
        Files.write(manifestFile, bytes);

        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentManifestReader.read(manifestFile, this.tempDir));
    }

    @Test
    void rejectsManifestOnlyMinorVersionForNonManifestFiles() throws IOException {
        final Path barrelFile = writeBarrel(1L, 0L, "alpha");
        writeMinorVersion(barrelFile, ResidentPersistentManifestWriter.MANIFEST_SKIP_DIRECTORY_MINOR_VERSION);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(barrelFile));

        final Path liveDocsFile = writeLiveDocs(1L, 2L, ResidentPersistentLiveDocs.allLive(1));
        writeMinorVersion(liveDocsFile, ResidentPersistentManifestWriter.MANIFEST_SKIP_DIRECTORY_MINOR_VERSION);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocsReader.read(liveDocsFile));

        final ResidentPersistentManifestFile manifestFile = writeManifest(2L, entry(3L, 0L, 2L, 1));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(manifestFile), policy());
        final Path currentFile = this.tempDir.resolve(ResidentPersistentFormat.CURRENT_FILE_NAME);
        writeMinorVersion(currentFile, ResidentPersistentManifestWriter.MANIFEST_SKIP_DIRECTORY_MINOR_VERSION);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentCurrentPointerReader.read(this.tempDir));
    }

    @Test
    void resourceBoundsRejectOversizedCompatibilityMetadataBeforeAllocation() throws IOException {
        final Path manifestFile = writeCompatibilityManifest();

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestReader.read(
                manifestFile,
                this.tempDir,
                bounds(Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE,
                        ResidentPersistentManifestCompatibility.RECORD_BYTES - 1L,
                        Long.MAX_VALUE,
                        Long.MAX_VALUE)));
    }

    @Test
    void writesAndReadsManifestWithMultipleSortedBarrels() throws IOException {
        final ResidentPersistentManifest manifest = manifest(
                1L,
                3L,
                entry(1L, 0L, 1L, 2),
                entry(2L, 0L, 1L, 2));

        final ResidentPersistentManifestFile read = ResidentPersistentManifestReader.read(
                ResidentPersistentManifestWriter.write(this.tempDir, manifest, policy()),
                this.tempDir);

        assertEquals(2, read.manifest().entries().size());
        assertEquals(2L, read.manifest().entries().get(1).barrelId());
    }

    @Test
    void rejectsDuplicateAndUnsortedManifestBarrelIds() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> manifest(
                1L,
                3L,
                fakeEntry(1L, 0L, 1L, 2),
                fakeEntry(1L, 1L, 1L, 2)));
        assertThrows(IllegalArgumentException.class, () -> manifest(
                1L,
                3L,
                fakeEntry(2L, 0L, 1L, 2),
                fakeEntry(1L, 0L, 1L, 2)));
    }

    @Test
    void rejectsInvalidManifestNextBarrelIdAndEntryPaths() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> manifest(1L, 1L, entry(1L, 0L, 1L, 2)));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentManifestEntry(
                1L,
                0L,
                1,
                1,
                0,
                "../barrel-1-0.gdbb",
                ResidentPersistentFormat.liveDocsFileName(1L, 1L),
                1L,
                0L,
                1L,
                0L));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentManifestEntry(
                1L,
                0L,
                1,
                1,
                0,
                "/tmp/barrel-1-0.gdbb",
                ResidentPersistentFormat.liveDocsFileName(1L, 1L),
                1L,
                0L,
                1L,
                0L));
    }

    @Test
    void rejectsManifestMissingReferencedFiles() throws IOException {
        final ResidentPersistentManifest manifest = new ResidentPersistentManifest(
                1L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentManifestEntry(
                        1L,
                        0L,
                        1,
                        1,
                        0,
                        ResidentPersistentFormat.barrelFileName(1L, 0L),
                        ResidentPersistentFormat.liveDocsFileName(1L, 1L),
                        1L,
                        0L,
                        1L,
                        0L)));
        final Path file = this.tempDir.resolve(ResidentPersistentFormat.manifestFileName(1L));
        ResidentPersistentManifestWriter.writeToFile(file, manifest, policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestReader.read(file, this.tempDir));
    }

    @Test
    void rejectsManifestReferencedFileLengthAndChecksumMismatch() throws IOException {
        final ResidentPersistentManifest manifest = manifest(1L, 2L, entry(1L, 0L, 1L, 2));
        final Path manifestFile = ResidentPersistentManifestWriter.write(this.tempDir, manifest, policy());
        final Path barrelFile = this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(1L, 0L));
        final byte[] barrelBytes = Files.readAllBytes(barrelFile);
        barrelBytes[barrelBytes.length - 1] ^= 0x01;
        Files.write(barrelFile, barrelBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestReader.read(manifestFile,
                this.tempDir));

        final ResidentPersistentManifest fresh = manifest(2L, 3L, entry(2L, 0L, 2L, 2));
        final Path freshManifest = ResidentPersistentManifestWriter.write(this.tempDir, fresh, policy());
        final Path secondBarrelFile = this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(2L, 0L));
        Files.write(secondBarrelFile, Arrays.copyOf(Files.readAllBytes(secondBarrelFile),
                (int) Files.size(secondBarrelFile) - 1));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestReader.read(freshManifest,
                this.tempDir));
    }

    @Test
    void reopenRejectsReferencedBarrelLengthAndChecksumMismatch() throws IOException {
        final ResidentPersistentManifestFile manifestFile = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(manifestFile), policy());
        final Path barrelFile = this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(1L, 0L));
        Files.write(barrelFile, Arrays.copyOf(Files.readAllBytes(barrelFile), (int) Files.size(barrelFile) - 1));

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));

        final ResidentPersistentManifestFile secondManifestFile = writeManifest(2L, entry(2L, 0L, 2L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(secondManifestFile), policy());
        final Path secondBarrelFile = this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(2L, 0L));
        final byte[] bytes = Files.readAllBytes(secondBarrelFile);
        bytes[ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES - 1] ^= 0x01;
        Files.write(secondBarrelFile, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    @Test
    void reopenRejectsReferencedLiveDocsLengthAndChecksumMismatch() throws IOException {
        final ResidentPersistentManifestFile manifestFile = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(manifestFile), policy());
        final Path liveDocsFile = this.tempDir.resolve(ResidentPersistentFormat.liveDocsFileName(1L, 1L));
        Files.write(liveDocsFile, Arrays.copyOf(Files.readAllBytes(liveDocsFile),
                (int) Files.size(liveDocsFile) - 1));

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));

        final ResidentPersistentManifestFile secondManifestFile = writeManifest(2L, entry(2L, 0L, 2L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(secondManifestFile), policy());
        final Path secondLiveDocsFile = this.tempDir.resolve(ResidentPersistentFormat.liveDocsFileName(2L, 2L));
        final byte[] bytes = Files.readAllBytes(secondLiveDocsFile);
        bytes[ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES - 1] ^= 0x01;
        Files.write(secondLiveDocsFile, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    @Test
    void reopenRejectsTypedBarrelAndLiveDocsIdentityMismatch() throws IOException {
        final Path wrongBarrel = writeBarrel(2L, 0L, "alpha", 1);
        final Path expectedBarrel = this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(1L, 0L));
        Files.write(expectedBarrel, Files.readAllBytes(wrongBarrel));
        final Path liveDocsFile = writeLiveDocs(1L, 1L, ResidentPersistentLiveDocs.allLive(1));
        final ResidentPersistentManifestEntry barrelMismatch = new ResidentPersistentManifestEntry(
                1L,
                0L,
                1,
                1,
                0,
                expectedBarrel.getFileName().toString(),
                liveDocsFile.getFileName().toString(),
                Files.size(expectedBarrel),
                ResidentPersistentIo.crc32c(expectedBarrel),
                Files.size(liveDocsFile),
                ResidentPersistentIo.crc32c(liveDocsFile));
        final Path barrelMismatchManifest = writeUncheckedManifest(1L, barrelMismatch);
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(1L, barrelMismatchManifest), policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));

        final Path barrelFile = writeBarrel(3L, 0L, "alpha", 1);
        final Path wrongLiveDocs = writeLiveDocs(3L, 3L, ResidentPersistentLiveDocs.allLive(1));
        final Path expectedLiveDocs = this.tempDir.resolve(ResidentPersistentFormat.liveDocsFileName(2L, 3L));
        Files.write(expectedLiveDocs, Files.readAllBytes(wrongLiveDocs));
        final ResidentPersistentManifestEntry liveDocsMismatch = new ResidentPersistentManifestEntry(
                3L,
                0L,
                1,
                1,
                0,
                barrelFile.getFileName().toString(),
                expectedLiveDocs.getFileName().toString(),
                Files.size(barrelFile),
                ResidentPersistentIo.crc32c(barrelFile),
                Files.size(expectedLiveDocs),
                ResidentPersistentIo.crc32c(expectedLiveDocs));
        final Path liveDocsMismatchManifest = writeUncheckedManifest(2L, liveDocsMismatch);
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(2L, liveDocsMismatchManifest), policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    @Test
    void reopenRejectsMaxDocMismatchBetweenBarrelAndLiveDocs() throws IOException {
        final Path barrelFile = writeBarrel(1L, 0L, "alpha", 1);
        final Path liveDocsFile = writeLiveDocs(1L, 1L, ResidentPersistentLiveDocs.allLive(2));
        final ResidentPersistentManifestEntry entry = new ResidentPersistentManifestEntry(
                1L,
                0L,
                1,
                1,
                0,
                barrelFile.getFileName().toString(),
                liveDocsFile.getFileName().toString(),
                Files.size(barrelFile),
                ResidentPersistentIo.crc32c(barrelFile),
                Files.size(liveDocsFile),
                ResidentPersistentIo.crc32c(liveDocsFile));
        final Path manifestFile = writeUncheckedManifest(1L, entry);
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(1L, manifestFile), policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    @Test
    void rejectsManifestLiveDocsMetadataInconsistentWithBarrel() throws IOException {
        final ResidentPersistentManifestEntry valid = entry(1L, 0L, 1L, 2);
        final ResidentPersistentManifest invalid = new ResidentPersistentManifest(
                1L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentManifestEntry(
                        valid.barrelId(),
                        valid.barrelGeneration(),
                        valid.maxDoc() + 1,
                        valid.liveCount() + 1,
                        valid.deletedCount(),
                        valid.barrelFileName(),
                        valid.liveDocsFileName(),
                        valid.barrelFileLength(),
                        valid.barrelChecksumCrc32c(),
                        valid.liveDocsFileLength(),
                        valid.liveDocsChecksumCrc32c())));
        final Path file = this.tempDir.resolve(ResidentPersistentFormat.manifestFileName(1L));
        ResidentPersistentManifestWriter.writeToFile(file, invalid, policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestReader.read(file, this.tempDir));
    }

    @Test
    void writesAndReadsCurrentPointer() throws IOException {
        final ResidentPersistentManifest manifest = manifest(1L, 2L, entry(1L, 0L, 1L, 2));
        final ResidentPersistentManifestFile manifestFile = ResidentPersistentManifestReader.read(
                ResidentPersistentManifestWriter.write(this.tempDir, manifest, policy()),
                this.tempDir);
        final ResidentPersistentCurrentPointer pointer = pointer(manifestFile);

        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer, policy());

        final ResidentPersistentCurrentPointer read = ResidentPersistentCurrentPointerReader.read(this.tempDir);
        assertEquals(1L, read.manifestGeneration());
        assertEquals(ResidentPersistentFormat.manifestFileName(1L), read.manifestFileName());
    }

    @Test
    void rejectsCorruptCurrentPointer() throws IOException {
        final ResidentPersistentManifestFile manifestFile = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(manifestFile), policy());
        final Path current = this.tempDir.resolve(ResidentPersistentFormat.CURRENT_FILE_NAME);
        final byte[] bytes = Files.readAllBytes(current);
        bytes[0] ^= 0x01;
        Files.write(current, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentCurrentPointerReader.read(this.tempDir));
    }

    @Test
    void rejectsCurrentHeaderChecksumAndTruncationMatrix() throws IOException {
        assertCurrentCorruptionRejected(file -> putIntInFile(file, 4L, ResidentPersistentFormat.MAJOR_VERSION + 1));
        assertCurrentCorruptionRejected(file -> putIntInFile(file, 12L, 0x42453030));
        assertCurrentCorruptionRejected(file -> corruptByte(file, ResidentPersistentFormat.CURRENT_HEADER_LENGTH_BYTES));
        assertCurrentCorruptionRejected(file -> truncate(file, 1));
    }

    @Test
    void rejectsCurrentManifestTargetLengthAndChecksumMismatch() throws IOException {
        final ResidentPersistentManifestFile manifestFile = writeManifest(1L, entry(1L, 0L, 1L, 2));
        final ResidentPersistentCurrentPointer wrongLength = new ResidentPersistentCurrentPointer(
                manifestFile.manifest().manifestGeneration(),
                ResidentPersistentFormat.manifestFileName(manifestFile.manifest().manifestGeneration()),
                manifestFile.fileLength() + 1L,
                manifestFile.fileChecksumCrc32c());
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, wrongLength, policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));

        final ResidentPersistentCurrentPointer wrongChecksum = new ResidentPersistentCurrentPointer(
                manifestFile.manifest().manifestGeneration(),
                ResidentPersistentFormat.manifestFileName(manifestFile.manifest().manifestGeneration()),
                manifestFile.fileLength(),
                manifestFile.fileChecksumCrc32c() ^ 0x01L);
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, wrongChecksum, policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    @Test
    void rejectsCurrentPointingToMissingOrCorruptManifest() throws IOException {
        final ResidentPersistentCurrentPointer missing = new ResidentPersistentCurrentPointer(
                9L,
                ResidentPersistentFormat.manifestFileName(9L),
                10L,
                0L);
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, missing, policy());
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));

        final ResidentPersistentManifestFile manifestFile = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(manifestFile), policy());
        final Path manifestPath = this.tempDir.resolve(ResidentPersistentFormat.manifestFileName(1L));
        final byte[] manifestBytes = Files.readAllBytes(manifestPath);
        manifestBytes[0] ^= 0x01;
        Files.write(manifestPath, manifestBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    @Test
    void rejectsManifestHeaderFooterAndCompatibilityCorruptionMatrix() throws IOException {
        assertManifestCorruptionRejected(file -> putIntInFile(file, 0L, 0x12345678));
        assertManifestCorruptionRejected(file -> putIntInFile(file, 4L, ResidentPersistentFormat.MAJOR_VERSION + 1));
        assertManifestCorruptionRejected(file -> putIntInFile(file, 8L,
                ResidentPersistentFormat.MANIFEST_MAX_MINOR_VERSION + 1));
        assertManifestCorruptionRejected(file -> putIntInFile(file, 12L, 0x42453030));
        assertManifestCorruptionRejected(file -> corruptByte(file, ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES));
        assertManifestCorruptionRejected(file -> truncate(file, 1));
        assertManifestCorruptionRejected(file -> {
            final byte[] bytes = Files.readAllBytes(file);
            putLong(bytes, 32L, bytes.length + 1L);
            refreshFooterChecksum(bytes);
            Files.write(file, bytes);
        });
        assertManifestCorruptionRejected(file -> {
            final byte[] bytes = Files.readAllBytes(file);
            putInt(bytes, ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES + Integer.BYTES, 0x7f);
            rewriteManifestChecksum(bytes);
            Files.write(file, bytes);
        });
    }

    @Test
    void ignoresUnreferencedTempFilesAndNewerUnpointedManifest() throws IOException {
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        Files.writeString(this.tempDir.resolve("manifest-99.gdbm.tmp"), "ignored", StandardCharsets.UTF_8);
        writeManifest(2L, entry(1L, 0L, 2L, 2));

        final ResidentPersistentReopenResult result = ResidentPersistentManifestPublication.reopen(this.tempDir);

        assertEquals(1L, result.current().manifestGeneration());
    }

    @Test
    void ignoresUnreferencedNewerBarrelLiveDocsAndTempFiles() throws IOException {
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        Files.writeString(this.tempDir.resolve("barrel-99-99.gdbb"), "ignored", StandardCharsets.UTF_8);
        Files.writeString(this.tempDir.resolve("live-99-99.gdbld"), "ignored", StandardCharsets.UTF_8);
        Files.writeString(this.tempDir.resolve("manifest-2.gdbm.tmp"), "ignored", StandardCharsets.UTF_8);

        final ResidentPersistentReopenResult result = ResidentPersistentManifestPublication.reopen(this.tempDir);

        assertEquals(1L, result.current().manifestGeneration());
        assertEquals(1, result.barrels().size());
    }

    @Test
    void doesNotFallBackToOlderManifestWhenCurrentIsInvalid() throws IOException {
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final Path current = this.tempDir.resolve(ResidentPersistentFormat.CURRENT_FILE_NAME);
        Files.write(current, new byte[] {1, 2, 3});

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    @Test
    void reopenRejectsReferencedBarrelHeaderCorruptionMatrix() throws IOException {
        assertReopenRejectsReferencedBarrel(file -> putIntInFileAndRefreshChecksum(file, 4L,
                ResidentPersistentFormat.MAJOR_VERSION + 1));
        assertReopenRejectsReferencedBarrel(file -> putIntInFileAndRefreshChecksum(file, 12L, 0x42453030));
        assertReopenRejectsReferencedBarrel(file -> putLongInFileAndRefreshChecksum(file, 40L, 2L));
        assertReopenRejectsReferencedBarrel(file -> putLongInFileAndRefreshChecksum(file, 48L, 2L));
        assertReopenRejectsReferencedBarrel(file -> putIntInFileAndRefreshChecksum(file, 56L, 2));
        assertReopenRejectsReferencedBarrel(file -> putIntInFileAndRefreshChecksum(file, 92L, 99));
        assertReopenRejectsReferencedBarrel(file -> putIntInFileAndRefreshChecksum(file, 96L, 99));
        assertReopenRejectsReferencedBarrel(file -> truncate(file, 1));
    }

    @Test
    void reopenRejectsReferencedLiveDocsHeaderCorruptionMatrix() throws IOException {
        assertReopenRejectsReferencedLiveDocs(file -> putIntInFileAndRefreshChecksum(file, 4L,
                ResidentPersistentFormat.MAJOR_VERSION + 1));
        assertReopenRejectsReferencedLiveDocs(file -> putIntInFileAndRefreshChecksum(file, 12L, 0x42453030));
        assertReopenRejectsReferencedLiveDocs(file -> putLongInFileAndRefreshChecksum(file, 40L, 2L));
        assertReopenRejectsReferencedLiveDocs(file -> putLongInFileAndRefreshChecksum(file, 48L, 2L));
        assertReopenRejectsReferencedLiveDocs(file -> putIntInFileAndRefreshChecksum(file, 56L, 2));
        assertReopenRejectsReferencedLiveDocs(file -> putIntInFileAndRefreshChecksum(file, 60L, 0));
        assertReopenRejectsReferencedLiveDocs(file -> putIntInFileAndRefreshChecksum(file, 68L, 8));
        assertReopenRejectsReferencedLiveDocs(file -> truncate(file, 1));
    }

    @Test
    void publishesManifestAndReopensThroughCurrent() throws IOException {
        final Path barrelFile = writeBarrel(1L, 0L, "alpha beta");
        final ResidentPersistentReopenResult result = ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentPublicationEntry(
                        1L,
                        0L,
                        barrelFile,
                        ResidentPersistentLiveDocs.allLive(1))),
                policy());

        assertEquals(0L, result.current().manifestGeneration());
        assertEquals(1, result.barrels().size());
        assertDecoded(result.barrels().getFirst().barrel().postingIndex().cursor(bodyKey("alpha")), new int[] {0});
    }

    @Test
    void publishesManifestReferencedMandatoryLocalLexiconAndExactQueryStillWorks() throws IOException {
        final Path barrelFile = writeEvidenceBarrel(1L, 0L, "alpha beta");
        final ResidentPersistentReopenResult result = ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentPublicationEntry(
                        1L,
                        0L,
                        barrelFile,
                        ResidentPersistentLiveDocs.allLive(1),
                        true,
                        true)),
                policy());

        final ResidentPersistentManifestEntry entry = result.manifestFile().manifest().entries().getFirst();

        assertTrue(entry.hasMandatoryLocalLexiconFileReference());
        assertNotNull(result.barrels().getFirst().mandatoryLocalLexiconReference());
        assertNotNull(result.barrels().getFirst().mandatoryLocalLexiconSource());
        assertEquals(
                ResidentPersistentManifestWriter.MANIFEST_MANDATORY_LOCAL_LEXICON_MINOR_VERSION,
                manifestMinorVersion(
                        this.tempDir,
                        result.manifestFile().manifest().manifestGeneration()));
        assertDecoded(result.barrels().getFirst().barrel().postingIndex().cursor(bodyKey("alpha")), new int[] {0});
        assertDecoded(result.barrels().getFirst().barrel().postingIndex().cursor(bodyKey("beta")), new int[] {0});
    }

    @Test
    void exactOnlyCurrentFormatBarrelRemainsValidWithoutMandatoryLocalLexicon() throws IOException {
        final Path barrelFile = writeBarrel(1L, 0L, "alpha beta");
        final ResidentPersistentReopenResult result = ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentPublicationEntry(
                        1L,
                        0L,
                        barrelFile,
                        ResidentPersistentLiveDocs.allLive(1))),
                policy());

        assertFalse(result.manifestFile().manifest().entries().getFirst().hasMandatoryLocalLexiconFileReference());
        assertNull(result.barrels().getFirst().mandatoryLocalLexiconReference());
        assertNull(result.barrels().getFirst().mandatoryLocalLexiconSource());
        assertDecoded(result.barrels().getFirst().barrel().postingIndex().cursor(bodyKey("alpha")), new int[] {0});
    }

    @Test
    void manifestEstimateUsesMandatoryRecordWidthOnlyWhenMandatoryLexiconIsPresent() {
        final ResidentPersistentManifestCompatibility compatibility =
                ResidentPersistentManifestCompatibility.fromPublic(compatibility());
        final long exactOnlyLength = ResidentPersistentManifestWriter.estimatedFileLength(
                1,
                compatibility,
                false);
        final long mandatoryLength = ResidentPersistentManifestWriter.estimatedFileLength(
                1,
                compatibility,
                true);

        assertEquals(
                (long) ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES
                        + ResidentPersistentManifestWriter.MANIFEST_DOCUMENT_KEY_ENTRY_RECORD_BYTES
                        + ResidentPersistentManifestCompatibility.RECORD_BYTES
                        + ResidentPersistentFormat.FOOTER_LENGTH_BYTES,
                exactOnlyLength);
        assertEquals(
                exactOnlyLength
                        + ResidentPersistentManifestWriter.MANIFEST_ENTRY_RECORD_BYTES
                        - ResidentPersistentManifestWriter.MANIFEST_DOCUMENT_KEY_ENTRY_RECORD_BYTES,
                mandatoryLength);
    }

    @Test
    void liveDocsOnlyPublicationPreservesMandatoryLocalLexiconReference() throws IOException {
        final ResidentPersistentReopenResult published = publishMandatoryLocalLexiconBarrelWithCompatibility(
                1L,
                0L,
                "alpha beta");
        final ResidentPersistentLocalLexiconFileReference originalReference = published
                .manifestFile()
                .manifest()
                .entries()
                .getFirst()
                .mandatoryLocalLexiconFileReference();

        final ResidentPersistentReopenResult updated = ResidentPersistentManifestPublication.publishLiveDocsOnly(
                this.tempDir,
                published.manifestFile().manifest().manifestGeneration(),
                List.of(new ResidentPersistentLiveDocsPublicationEntry(
                        1L,
                        0L,
                        ResidentPersistentLiveDocs.allLive(1))),
                compatibility(),
                policy(),
                bounds());

        assertEquals(
                originalReference.fileName(),
                updated.manifestFile().manifest().entries().getFirst().mandatoryLocalLexiconFileReference().fileName());
        assertEquals(
                originalReference.fileName(),
                updated.barrels().getFirst().mandatoryLocalLexiconReference().fileName());
    }

    @Test
    void additionPublicationPreservesExistingMandatoryLocalLexiconReference() throws IOException {
        final ResidentPersistentReopenResult published = publishMandatoryLocalLexiconBarrelWithCompatibility(
                1L,
                0L,
                "alpha beta");
        final ResidentPersistentLocalLexiconFileReference originalReference = published
                .manifestFile()
                .manifest()
                .entries()
                .getFirst()
                .mandatoryLocalLexiconFileReference();

        final ResidentPersistentReopenResult updated = publishAdd(
                "beta",
                ResidentPersistentPublicationFaultHook.NO_OP);

        assertEquals(2, updated.manifestFile().manifest().entries().size());
        assertEquals(
                originalReference.fileName(),
                updated.manifestFile().manifest().entries().getFirst().mandatoryLocalLexiconFileReference().fileName());
        assertEquals(
                originalReference.fileName(),
                updated.barrels().getFirst().mandatoryLocalLexiconReference().fileName());
    }

    @Test
    void mandatoryLocalLexiconMissingOrCorruptFailsReopen() throws IOException {
        final ResidentPersistentReopenResult published = publishMandatoryLocalLexiconBarrel(1L, 0L, "alpha beta");
        final Path localLexicon = this.tempDir.resolve(
                published.manifestFile().manifest().entries().getFirst().mandatoryLocalLexiconFileReference().fileName());
        final byte[] validBytes = Files.readAllBytes(localLexicon);

        Files.delete(localLexicon);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));

        Files.write(localLexicon, validBytes);
        corruptByte(localLexicon, ResidentPersistentLocalLexicon.HEADER_BYTES);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    @Test
    void mandatoryLocalLexiconRejectsHeaderBoundsOrderingReservedAndBindingFailures() throws IOException {
        assertMandatoryLocalLexiconReopenRejected(file -> putIntInFile(file, 0L, 0x1234_5678));
        assertMandatoryLocalLexiconReopenRejected(file -> putIntInFile(file, 4L,
                ResidentPersistentLocalLexicon.VERSION + 1));
        assertMandatoryLocalLexiconReopenRejected(file -> putIntInFile(file, 8L, 0x4245_3030));
        assertMandatoryLocalLexiconReopenRejected(file -> putLongInFileAndRefreshChecksum(file, 24L, 9_999L));
        assertMandatoryLocalLexiconReopenRejected(file -> putIntInFileAndRefreshChecksum(file, 60L,
                ResidentPersistentLocalLexicon.LAZY_OWNER_BOUND_MODE));
        assertMandatoryLocalLexiconReopenRejected(file -> putIntInFileAndRefreshChecksum(file, 120L, 0));
        assertMandatoryLocalLexiconReopenRejected(file -> putFirstLocalLexiconEntryIntInFileAndRefreshChecksum(
                file,
                36L,
                1));
        assertMandatoryLocalLexiconReopenRejected(file -> mutateFirstArenaByteAndRefreshChecksum(file, (byte) 'z'));
        assertMandatoryLocalLexiconReopenRejected(file -> truncate(file, 1));
    }

    @Test
    void mandatoryLocalLexiconRejectsPostingDictionaryMismatchWherePractical() throws IOException {
        final ResidentPersistentReopenResult published = publishMandatoryLocalLexiconBarrel(1L, 0L, "alpha beta");
        final ResidentPersistentManifestEntry entry = published.manifestFile().manifest().entries().getFirst();
        final Path localLexicon = this.tempDir.resolve(entry.mandatoryLocalLexiconFileReference().fileName());
        final byte[] bytes = Files.readAllBytes(localLexicon);
        putInt(bytes, localLexiconEntryOffset(bytes, 0) + 32L, 99);
        refreshFooterChecksum(bytes);
        Files.write(localLexicon, bytes);
        final ResidentPersistentLocalLexiconFileReference mutatedReference =
                new ResidentPersistentLocalLexiconFileReference(
                        entry.mandatoryLocalLexiconFileReference().fileName(),
                        entry.barrelId(),
                        entry.barrelGeneration(),
                        Files.size(localLexicon),
                        localLexiconFooterChecksum(localLexicon),
                        ResidentPersistentFormat.LOCAL_LEXICON_OWNER_BOUND_FORMAT_ID,
                        ResidentPersistentLocalLexicon.MANDATORY_MANIFEST_REFERENCED_MODE,
                        ResidentPersistentLocalLexicon.VERSION);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLocalLexicon.readMandatory(
                localLexicon,
                mutatedReference,
                published.barrels().getFirst().barrel().fileReference(),
                published.barrels().getFirst().barrel().postingIndex(),
                bounds()));
    }

    @Test
    void normalPublicationRequiresCurrentBaseGeneration() throws IOException {
        final Path firstBarrel = writeBarrel(1L, 0L, "alpha");
        ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentPublicationEntry(
                        1L,
                        0L,
                        firstBarrel,
                        ResidentPersistentLiveDocs.allLive(1))),
                policy());
        final Path secondBarrel = writeBarrel(2L, 0L, "beta");

        assertThrows(ManifestCommitException.class, () -> ResidentPersistentManifestPublication.publish(
                this.tempDir,
                1L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                3L,
                List.of(new ResidentPersistentPublicationEntry(
                        2L,
                        0L,
                        secondBarrel,
                        ResidentPersistentLiveDocs.allLive(1))),
                policy()));
    }

    @Test
    void normalPublicationRequiresNextGeneration() throws IOException {
        final Path firstBarrel = writeBarrel(1L, 0L, "alpha");
        ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentPublicationEntry(
                        1L,
                        0L,
                        firstBarrel,
                        ResidentPersistentLiveDocs.allLive(1))),
                policy());
        final Path secondBarrel = writeBarrel(2L, 0L, "beta");

        assertThrows(ManifestCommitException.class, () -> ResidentPersistentManifestPublication.publish(
                this.tempDir,
                2L,
                0L,
                3L,
                List.of(new ResidentPersistentPublicationEntry(
                        2L,
                        0L,
                        secondBarrel,
                        ResidentPersistentLiveDocs.allLive(1))),
                policy()));
    }

    @Test
    void emptyInitializationRequiresNoCurrentAndGenerationZero() throws IOException {
        final Path firstBarrel = writeBarrel(1L, 0L, "alpha");
        assertThrows(ManifestCommitException.class, () -> ResidentPersistentManifestPublication.publish(
                this.tempDir,
                1L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentPublicationEntry(
                        1L,
                        0L,
                        firstBarrel,
                        ResidentPersistentLiveDocs.allLive(1))),
                policy()));

        ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentPublicationEntry(
                        1L,
                        0L,
                        firstBarrel,
                        ResidentPersistentLiveDocs.allLive(1))),
                policy());

        assertThrows(ManifestCommitException.class, () -> ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentPublicationEntry(
                        1L,
                        0L,
                        firstBarrel,
                        ResidentPersistentLiveDocs.allLive(1))),
                policy()));
    }

    @Test
    void publicationReopenValidatesReferencedBarrelAndLiveDocs() throws IOException {
        final Path barrelFile = writeBarrel(1L, 0L, "alpha");
        ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentPublicationEntry(
                        1L,
                        0L,
                        barrelFile,
                        ResidentPersistentLiveDocs.allLive(1))),
                policy());
        Files.delete(this.tempDir.resolve(ResidentPersistentFormat.liveDocsFileName(0L, 1L)));

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    @Test
    void generationPointerPublicationIgnoresNewerUnpointedManifest() throws IOException {
        final Path barrelFile = writeBarrel(1L, 0L, "alpha");
        ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentPublicationEntry(
                        1L,
                        0L,
                        barrelFile,
                        ResidentPersistentLiveDocs.allLive(1))),
                policy());
        writeManifest(2L, entry(1L, 0L, 2L, 1));

        final ResidentPersistentReopenResult result = ResidentPersistentManifestPublication.reopen(this.tempDir);

        assertEquals(0L, result.current().manifestGeneration());
    }

    @Test
    void staleTempFilesDoNotBecomeActive() throws IOException {
        final Path barrelFile = writeBarrel(1L, 0L, "alpha");
        ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                2L,
                List.of(new ResidentPersistentPublicationEntry(
                        1L,
                        0L,
                        barrelFile,
                        ResidentPersistentLiveDocs.allLive(1))),
                policy());
        Files.writeString(this.tempDir.resolve("CURRENT.tmp"), "ignored", StandardCharsets.UTF_8);

        assertEquals(0L, ResidentPersistentManifestPublication.reopen(this.tempDir).current().manifestGeneration());
    }

    @Test
    void cleanupReportsFailedDeleteAsRetryCandidateWithoutChangingCurrent() throws IOException {
        final ResidentPersistentManifestFile obsolete = writeManifest(0L, entry(1L, 0L, 0L, 2));
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final Path obsoleteManifest = this.tempDir.resolve(
                ResidentPersistentFormat.manifestFileName(obsolete.manifest().manifestGeneration()));

        final ResidentPersistentCleanupResult result = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                bounds(),
                new ResidentPersistentCleanupOptions(false, 0, Duration.ZERO, 64, true),
                Logger.getAnonymousLogger(),
                Instant.parse("2026-05-12T00:00:00Z"),
                path -> {
                    if (path.getFileName().equals(obsoleteManifest.getFileName())) {
                        throw new IOException("simulated delete failure");
                    }
                    return Files.deleteIfExists(path);
                });

        assertEquals(1L, currentGeneration());
        assertEquals(1, result.failedDeleteCount());
        assertEquals(1, result.retryCandidateCount());
        assertTrue(result.retryCandidateFileNames().contains(obsoleteManifest.getFileName().toString()));
        assertTrue(Files.exists(obsoleteManifest));
        assertEquals(1L, ResidentPersistentManifestPublication.reopen(this.tempDir).current().manifestGeneration());
    }

    @Test
    void cleanupRemovesOnlyStaleKnownStagingDirectories() throws IOException {
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final Path staleStage = this.tempDir.resolve("barrel-7-0.gdbb.stage-abandoned");
        final Path recentStage = this.tempDir.resolve("barrel-8-0.gdbb.stage-recent");
        final Path malformedStage = this.tempDir.resolve("barrel-future.gdbb.stage-preserved");
        Files.createDirectory(staleStage);
        Files.createDirectory(recentStage);
        Files.createDirectory(malformedStage);
        Files.writeString(staleStage.resolve("barrel-7-0.gdbb"), "stale", StandardCharsets.UTF_8);
        Files.writeString(
                staleStage.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(7L, 0L)),
                "stale-field-term",
                StandardCharsets.UTF_8);
        Files.writeString(recentStage.resolve("barrel-8-0.gdbb"), "recent", StandardCharsets.UTF_8);
        Files.writeString(malformedStage.resolve("barrel-future.gdbb"), "future", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(staleStage, FileTime.from(Instant.EPOCH));
        Files.setLastModifiedTime(recentStage, FileTime.from(Instant.parse("2999-01-01T00:00:00Z")));
        Files.setLastModifiedTime(malformedStage, FileTime.from(Instant.EPOCH));

        final ResidentPersistentCleanupResult result = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                bounds(),
                new ResidentPersistentCleanupOptions(false, 0, Duration.ofMinutes(1L), 64, true),
                Logger.getAnonymousLogger());

        assertEquals(1, result.abandonedArtifactDeletedCount());
        assertFalse(Files.exists(staleStage));
        assertTrue(Files.exists(recentStage));
        assertTrue(Files.exists(recentStage.resolve("barrel-8-0.gdbb")));
        assertTrue(Files.exists(malformedStage));
        assertEquals(1, result.suspiciousUnknownFileCount());
    }

    @Test
    void cleanupReportsTemporaryMetadataFailureWithoutDeletingOrGuessing() throws IOException {
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final Path temporaryFile = this.tempDir.resolve("CURRENT.tmp");
        Files.writeString(temporaryFile, "temporary", StandardCharsets.UTF_8);

        final ResidentPersistentCleanupResult result = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                bounds(),
                new ResidentPersistentCleanupOptions(false, 0, Duration.ZERO, 64, true),
                Logger.getAnonymousLogger(),
                Instant.parse("2026-05-12T00:00:00Z"),
                Files::deleteIfExists,
                path -> {
                    if (path.getFileName().equals(temporaryFile.getFileName())) {
                        throw new IOException("simulated metadata failure");
                    }
                    return Files.getLastModifiedTime(path);
                });

        assertEquals(1, result.metadataFailureCount());
        assertEquals(1, result.skippedFileCategories().get("metadataUnavailable.temporary"));
        assertEquals(0, result.deletedFileCount());
        assertTrue(Files.exists(temporaryFile));
        assertEquals(1L, ResidentPersistentManifestPublication.reopen(this.tempDir).current().manifestGeneration());
    }

    @Test
    void cleanupHandlesLazyLocalLexiconOwnerBoundSidecarsAndTemps() throws IOException {
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final Path retained = this.tempDir.resolve(ResidentPersistentFormat.localLexiconFileName(1L, 0L));
        final Path orphan = this.tempDir.resolve(ResidentPersistentFormat.localLexiconFileName(99L, 0L));
        final Path staleTemporary = this.tempDir.resolve(ResidentPersistentFormat.localLexiconFileName(77L, 0L)
                + ".tmp");
        final Path recentTemporary = this.tempDir.resolve(ResidentPersistentFormat.localLexiconFileName(78L, 0L)
                + ".tmp");
        final Path suspicious = this.tempDir.resolve("local-lexicon-future.gdblx");
        Files.writeString(retained, "retained", StandardCharsets.UTF_8);
        Files.writeString(orphan, "orphan", StandardCharsets.UTF_8);
        Files.writeString(staleTemporary, "stale", StandardCharsets.UTF_8);
        Files.writeString(recentTemporary, "recent", StandardCharsets.UTF_8);
        Files.writeString(suspicious, "suspicious", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(staleTemporary, FileTime.from(Instant.EPOCH));
        Files.setLastModifiedTime(recentTemporary, FileTime.from(Instant.parse("2999-01-01T00:00:00Z")));

        final ResidentPersistentCleanupResult result = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                bounds(),
                new ResidentPersistentCleanupOptions(false, 0, Duration.ofMinutes(1L), 64, true),
                Logger.getAnonymousLogger());

        assertTrue(Files.exists(retained));
        assertFalse(Files.exists(orphan));
        assertFalse(Files.exists(staleTemporary));
        assertTrue(Files.exists(recentTemporary));
        assertTrue(Files.exists(suspicious));
        assertEquals(1, result.deletedFileCategories().get("localLexicon"));
        assertEquals(1, result.staleTempDeletedCount());
        assertEquals(1, result.suspiciousUnknownFileCount());
    }

    @Test
    void cleanupDryRunReportsLazyLocalLexiconCandidatesWithoutDeleting() throws IOException {
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final Path orphan = this.tempDir.resolve(ResidentPersistentFormat.localLexiconFileName(99L, 0L));
        Files.writeString(orphan, "orphan", StandardCharsets.UTF_8);

        final ResidentPersistentCleanupResult result = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                bounds(),
                new ResidentPersistentCleanupOptions(true, 0, Duration.ZERO, 64, true),
                Logger.getAnonymousLogger());

        assertTrue(result.dryRun());
        assertTrue(Files.exists(orphan));
        assertEquals(1, result.skippedFileCategories().get("dryRun.localLexicon"));
        assertEquals(0, result.deletedFileCount());
    }

    @Test
    void cleanupHandlesOwnerBoundFieldTermLookupSidecars() throws IOException {
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final Path retained = this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(1L, 0L));
        final Path orphan = this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(99L, 0L));
        final Path staleTemporary = this.tempDir.resolve(
                ResidentPersistentFieldTermLookupSidecarReference.fileName(77L, 0L) + ".tmp");
        final Path suspicious = this.tempDir.resolve("field-term-lookup-future.gdbftk");
        Files.writeString(retained, "retained", StandardCharsets.UTF_8);
        Files.writeString(orphan, "orphan", StandardCharsets.UTF_8);
        Files.writeString(staleTemporary, "stale", StandardCharsets.UTF_8);
        Files.writeString(suspicious, "suspicious", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(staleTemporary, FileTime.from(Instant.EPOCH));

        final ResidentPersistentCleanupResult result = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                bounds(),
                new ResidentPersistentCleanupOptions(false, 0, Duration.ofMinutes(1L), 64, true),
                Logger.getAnonymousLogger());

        assertTrue(Files.exists(retained));
        assertFalse(Files.exists(orphan));
        assertFalse(Files.exists(staleTemporary));
        assertTrue(Files.exists(suspicious));
        assertEquals(1, result.deletedFileCategories().get("fieldTermLookup"));
        assertTrue(result.bytesRetained() >= active.fileLength()
                + Files.size(this.tempDir.resolve(ResidentPersistentFormat.CURRENT_FILE_NAME))
                + Files.size(retained));
        assertEquals(1, result.staleTempDeletedCount());
        assertEquals(1, result.suspiciousUnknownFileCount());
    }

    @Test
    void cleanupDryRunReportsFieldTermLookupCandidatesWithoutDeleting() throws IOException {
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final Path orphan = this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(99L, 0L));
        Files.writeString(orphan, "orphan", StandardCharsets.UTF_8);

        final ResidentPersistentCleanupResult result = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                bounds(),
                new ResidentPersistentCleanupOptions(true, 0, Duration.ZERO, 64, true),
                Logger.getAnonymousLogger());

        assertTrue(result.dryRun());
        assertTrue(Files.exists(orphan));
        assertEquals(1, result.skippedFileCategories().get("dryRun.fieldTermLookup"));
        assertEquals(0, result.deletedFileCount());
    }

    @Test
    void cleanupRetainsMandatoryLocalLexiconReferencedByRetainedManifest() throws IOException {
        final ResidentPersistentManifestFile active = writeMandatoryManifestCurrent(1L, 1L, 0L, "alpha beta");
        final Path mandatoryLocalLexicon = this.tempDir.resolve(
                active.manifest().entries().getFirst().mandatoryLocalLexiconFileReference().fileName());

        final ResidentPersistentCleanupResult result = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                bounds(),
                new ResidentPersistentCleanupOptions(false, 0, Duration.ZERO, 64, true),
                Logger.getAnonymousLogger());

        assertTrue(Files.exists(mandatoryLocalLexicon));
        assertEquals(0, result.deletedFileCount());
    }

    @Test
    void cleanupDeletesObsoleteMandatoryLocalLexiconWhenNoRetainedManifestReferencesIt() throws IOException {
        final ResidentPersistentManifestFile obsolete = writeManifest(
                0L,
                mandatoryLocalLexiconEntry(1L, 0L, 0L, "alpha beta"));
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(2L, 0L, 1L, 1));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final Path obsoleteLocalLexicon = this.tempDir.resolve(
                obsolete.manifest().entries().getFirst().mandatoryLocalLexiconFileReference().fileName());

        final ResidentPersistentCleanupResult result = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                bounds(),
                new ResidentPersistentCleanupOptions(false, 0, Duration.ZERO, 64, true),
                Logger.getAnonymousLogger());

        assertFalse(Files.exists(obsoleteLocalLexicon));
        assertEquals(1, result.deletedFileCategories().get("localLexicon"));
    }

    @Test
    void cleanupDryRunReportsObsoleteMandatoryLocalLexiconWithoutDeleting() throws IOException {
        final ResidentPersistentManifestFile obsolete = writeManifest(
                0L,
                mandatoryLocalLexiconEntry(1L, 0L, 0L, "alpha beta"));
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(2L, 0L, 1L, 1));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final Path obsoleteLocalLexicon = this.tempDir.resolve(
                obsolete.manifest().entries().getFirst().mandatoryLocalLexiconFileReference().fileName());

        final ResidentPersistentCleanupResult result = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                bounds(),
                new ResidentPersistentCleanupOptions(true, 0, Duration.ZERO, 64, true),
                Logger.getAnonymousLogger());

        assertTrue(result.dryRun());
        assertTrue(Files.exists(obsoleteLocalLexicon));
        assertEquals(1, result.skippedFileCategories().get("dryRun.localLexicon"));
    }

    @Test
    void cleanupRetainsG5PositionsArtifactReferencedByRetainedManifest() throws IOException {
        final ResidentPersistentManifestFile active = writeManifest(
                1L,
                positionsEntry(1L, 0L, 1L, 2, "retained positions"));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final Path positionsFile = this.tempDir.resolve(
                active.manifest().entries().getFirst().positionsFileReference().fileName());

        final ResidentPersistentCleanupResult result = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                bounds(),
                new ResidentPersistentCleanupOptions(false, 0, Duration.ZERO, 64, true),
                Logger.getAnonymousLogger());

        assertTrue(Files.exists(positionsFile));
        assertEquals(0, result.deletedFileCount());
    }

    @Test
    void cleanupDeletesUnreferencedG5PositionsArtifactsWithoutActivatingThem() throws IOException {
        final ResidentPersistentManifestFile active = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(active), policy());
        final Path orphan = this.tempDir.resolve(ResidentPersistentFormat.positionsFileName(99L, 0L));
        final Path staleTemporary = this.tempDir.resolve(ResidentPersistentFormat.positionsFileName(77L, 0L)
                + ".tmp");
        final Path suspicious = this.tempDir.resolve("positions-future.gdbpos");
        Files.writeString(orphan, "orphan positions", StandardCharsets.UTF_8);
        Files.writeString(staleTemporary, "temporary positions", StandardCharsets.UTF_8);
        Files.writeString(suspicious, "suspicious positions", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(staleTemporary, FileTime.from(Instant.EPOCH));

        final ResidentPersistentCleanupResult result = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                bounds(),
                new ResidentPersistentCleanupOptions(false, 0, Duration.ofMinutes(1L), 64, true),
                Logger.getAnonymousLogger());

        assertFalse(Files.exists(orphan));
        assertFalse(Files.exists(staleTemporary));
        assertTrue(Files.exists(suspicious));
        assertEquals(1, result.deletedFileCategories().get("positions"));
        assertEquals(1, result.staleTempDeletedCount());
        assertEquals(1, result.suspiciousUnknownFileCount());
        assertEquals(1L, ResidentPersistentManifestPublication.reopen(this.tempDir).current().manifestGeneration());
    }

    @Test
    void requiredWriterLockPreventsCooperatingConcurrentPublishers() throws IOException {
        final Path barrelFile = writeBarrel(1L, 0L, "alpha");
        try (FileChannel channel = FileChannel.open(
                this.tempDir.resolve("WRITE.lock"),
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE);
                FileLock writerLock = channel.lock()) {
            assertTrue(writerLock.isValid());
            assertThrows(ManifestCommitException.class, () -> ResidentPersistentManifestPublication.publish(
                    this.tempDir,
                    0L,
                    ResidentPersistentManifest.NO_BASE_GENERATION,
                    2L,
                    List.of(new ResidentPersistentPublicationEntry(
                            1L,
                            0L,
                            barrelFile,
                            ResidentPersistentLiveDocs.allLive(1))),
                    ResidentManifestPublicationPolicy.DEFAULT_ROBUST));
        }
    }

    @Test
    void addFailureAfterFinalBarrelMoveBeforeCurrentKeepsCurrentAndRetrySucceeds() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentPublicationFaultHook hook =
                new FailingFaultHook(ResidentPersistentPublicationFaultPoint.BEFORE_FINAL_LIVE_DOCS_MOVE);

        assertThrows(IOException.class, () -> publishAdd("alpha", hook));

        assertEquals(0L, currentGeneration());
        assertTrue(Files.exists(this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(0L, 0L))));

        final ResidentPersistentReopenResult retried = publishAdd("alpha", ResidentPersistentPublicationFaultHook.NO_OP);

        assertEquals(1L, retried.current().manifestGeneration());
        assertDecoded(retried.barrels().getFirst().barrel().postingIndex().cursor(bodyKey("alpha")), new int[] {0});
    }

    @Test
    void addRetryRemovesOrphanFullHashSidecarForAssignedBarrel() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentFieldTermLookupSelectionPolicy fullHashPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, 64, 64, 64);
        final ResidentEncodedPostingIndex orphanIndex = ResidentEncodedPostingIndex.build(
                barrel(document("orphan", "", "beta")),
                512);
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel orphan =
                ResidentPersistentBarrelWriter.stageAndReadReference(
                        this.tempDir,
                        0L,
                        0L,
                        orphanIndex,
                        policy(),
                        bounds(),
                        ResidentG5DocIdCodecProfile.defaults(),
                        ResidentSkipDirectoryProfile.disabled(),
                        ResidentG5PositionProfile.defaults(),
                        ResidentPersistentPublicationFaultHook.NO_OP,
                        fullHashPolicy);
        orphan.publish(policy());
        assertTrue(Files.exists(this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(0L, 0L))));
        final Path sidecarPath = this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(0L, 0L));
        assertTrue(Files.exists(sidecarPath));
        final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding orphanOwner =
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        orphan.fileReference().barrelId(),
                        orphan.fileReference().barrelGeneration(),
                        orphan.fileReference().fileLength(),
                        orphan.fileReference().checksumCrc32c());

        final ResidentPersistentReopenResult retried = publishAdd(
                "alpha",
                ResidentPersistentPublicationFaultHook.NO_OP,
                fullHashPolicy);
        final ResidentPersistentBarrelFileReference retriedReference =
                retried.barrels().getFirst().barrel().fileReference();
        final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding retriedOwner =
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        retriedReference.barrelId(),
                        retriedReference.barrelGeneration(),
                        retriedReference.fileLength(),
                        retriedReference.checksumCrc32c());

        assertEquals(1L, retried.current().manifestGeneration());
        assertTrue(Files.exists(sidecarPath));
        assertNotNull(ResidentPersistentFieldTermFullHashSidecar.read(
                sidecarPath,
                retriedOwner,
                fullHashPolicy.policyFingerprint()));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.read(
                sidecarPath,
                orphanOwner,
                fullHashPolicy.policyFingerprint()));
        assertDecoded(retried.barrels().getFirst().barrel().postingIndex().cursor(bodyKey("alpha")), new int[] {0});
        assertDecoded(retried.barrels().getFirst().barrel().postingIndex().cursor(bodyKey("beta")), new int[] {});
    }

    @Test
    void reopenAcceptsFullHashSidecarAndSkipsPartialHashLookup() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentFieldTermLookupSelectionPolicy fullHashPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, 64, 64, 64);
        publishAdd("alpha beta", ResidentPersistentPublicationFaultHook.NO_OP, fullHashPolicy);

        final ResidentPersistentReopenResult reopened =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentEncodedPostingIndex postingIndex = reopened.barrels().getFirst().barrel().postingIndex();
        final ResidentFieldTermKeyLookupRuntimeAccounting accounting =
                postingIndex.fieldTermKeyLookupRuntimeAccounting();

        assertTrue(postingIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertTrue(postingIndex.fieldTermKeyFullHashLookupRuntimeBytesForTesting() > 0);
        assertFalse(postingIndex.fieldTermKeyPartialLookupAcceleratedForTesting());
        assertTrue(accounting.fullHashLookupActive());
        assertFalse(accounting.fullHashLookupDisabled());
        assertFalse(accounting.partialHashLookupActive());
        assertTrue(accounting.fullHashPersistentBytes() > accounting.fullHashRuntimeBytes());
        assertEquals(accounting.fullHashRuntimeBytes(), accounting.retainedRuntimeBytes());
        assertEquals(0, accounting.partialHashRuntimeBytes());
        assertDecoded(postingIndex.cursor(bodyKey("alpha")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("beta")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("missing")), new int[] {});
        final ResidentBoundTermEntry alpha = postingIndex.bindTermEntry(
                BODY_FIELD_ID,
                bodyKey("alpha").termHashHigh(),
                bodyKey("alpha").termHashLow());
        assertTrue(alpha.present());
        assertEquals(1L, alpha.termDocumentFrequency());
        assertExecutionDecoded(alpha.openCursor(), new int[] {0});
        final PostingCursor reusable = postingIndex.reusableCursor();
        assertTrue(alpha.resetCursor(reusable));
        assertDecoded(reusable, new int[] {0});
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarIsMissing() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentFieldTermLookupSelectionPolicy fullHashPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, 64, 64, 64);
        publishAdd("alpha beta", ResidentPersistentPublicationFaultHook.NO_OP, fullHashPolicy);
        final ResidentPersistentBarrelFileReference reference =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy)
                        .barrels()
                        .getFirst()
                        .barrel()
                        .fileReference();
        Files.delete(this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                reference.barrelId(),
                reference.barrelGeneration())));

        final ResidentPersistentReopenResult reopened =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentEncodedPostingIndex postingIndex = reopened.barrels().getFirst().barrel().postingIndex();

        assertFalse(postingIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertDecoded(postingIndex.cursor(bodyKey("alpha")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("beta")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("missing")), new int[] {});
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarOwnerBindingDoesNotMatch() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentFieldTermLookupSelectionPolicy fullHashPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, 64, 64, 64);
        publishAdd("alpha beta", ResidentPersistentPublicationFaultHook.NO_OP, fullHashPolicy);
        final ResidentPersistentReopenResult validReopen =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentPersistentBarrelFileReference reference =
                validReopen.barrels().getFirst().barrel().fileReference();
        final Path sidecarPath = this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                reference.barrelId(),
                reference.barrelGeneration()));

        putLongInFileAndRefreshChecksum(sidecarPath, 72L, reference.barrelId() + 1L);

        final ResidentPersistentReopenResult reopened =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentEncodedPostingIndex postingIndex = reopened.barrels().getFirst().barrel().postingIndex();

        assertFalse(postingIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertDecoded(postingIndex.cursor(bodyKey("alpha")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("beta")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("missing")), new int[] {});
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarPolicyFingerprintDoesNotMatch() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentFieldTermLookupSelectionPolicy fullHashPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, 64, 64, 64);
        publishAdd("alpha beta", ResidentPersistentPublicationFaultHook.NO_OP, fullHashPolicy);
        final ResidentPersistentReopenResult validReopen =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentPersistentBarrelFileReference reference =
                validReopen.barrels().getFirst().barrel().fileReference();
        final Path sidecarPath = this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                reference.barrelId(),
                reference.barrelGeneration()));

        putLongInFileAndRefreshChecksum(sidecarPath, 104L, fullHashPolicy.policyFingerprint() + 1L);

        final ResidentPersistentReopenResult reopened =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentEncodedPostingIndex postingIndex = reopened.barrels().getFirst().barrel().postingIndex();

        assertFalse(postingIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertDecoded(postingIndex.cursor(bodyKey("alpha")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("beta")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("missing")), new int[] {});
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarOwnerGenerationDoesNotMatch() throws IOException {
        assertReopenFallsBackAfterFullHashSidecarCorruption(
                file -> putLongInFileAndRefreshChecksum(file, 80L, 9_999L));
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarGdbbLengthBindingDoesNotMatch() throws IOException {
        assertReopenFallsBackAfterFullHashSidecarCorruption(
                file -> putLongInFileAndRefreshChecksum(file, 88L, 9_999L));
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarGdbbChecksumBindingDoesNotMatch() throws IOException {
        assertReopenFallsBackAfterFullHashSidecarCorruption(
                file -> putLongInFileAndRefreshChecksum(file, 96L, 9_999L));
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarVersionIsUnsupported() throws IOException {
        assertReopenFallsBackAfterFullHashSidecarCorruption(
                file -> putIntInFileAndRefreshChecksum(file, 4L, 9_999));
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarGeometryIsUnsupported() throws IOException {
        assertReopenFallsBackAfterFullHashSidecarCorruption(
                file -> putIntInFileAndRefreshChecksum(file, 52L, 9_999));
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarHashPolicyIsUnsupported() throws IOException {
        assertReopenFallsBackAfterFullHashSidecarCorruption(
                file -> putIntInFileAndRefreshChecksum(file, 56L, 9_999));
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarProbePolicyIsUnsupported() throws IOException {
        assertReopenFallsBackAfterFullHashSidecarCorruption(
                file -> putIntInFileAndRefreshChecksum(file, 60L, 9_999));
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarBucketRegionBoundsAreInvalid() throws IOException {
        assertReopenFallsBackAfterFullHashSidecarCorruption(
                file -> putIntInFileAndRefreshChecksum(file, 40L, Integer.MAX_VALUE));
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarFooterStructureIsInvalid() throws IOException {
        assertReopenFallsBackAfterFullHashSidecarCorruption(
                file -> putIntInFile(file, Files.size(file) - ResidentPersistentFormat.FOOTER_LENGTH_BYTES, 9_999));
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarFileIsMalformed() throws IOException {
        assertReopenFallsBackAfterFullHashSidecarCorruption(
                file -> Files.write(file, new byte[] {1, 2, 3}));
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarHasInvalidMagic() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentFieldTermLookupSelectionPolicy fullHashPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, 64, 64, 64);
        publishAdd("alpha beta", ResidentPersistentPublicationFaultHook.NO_OP, fullHashPolicy);
        final ResidentPersistentReopenResult validReopen =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentPersistentBarrelFileReference reference =
                validReopen.barrels().getFirst().barrel().fileReference();
        final Path sidecarPath = this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                reference.barrelId(),
                reference.barrelGeneration()));
        final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding owner =
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        reference.barrelId(),
                        reference.barrelGeneration(),
                        reference.fileLength(),
                        reference.checksumCrc32c());

        putIntInFileAndRefreshChecksum(sidecarPath, 0L, 0x1234_5678);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.read(
                sidecarPath,
                owner,
                fullHashPolicy.policyFingerprint()));
        assertNull(ResidentPersistentFieldTermFullHashSidecar.readIfPresent(
                sidecarPath,
                owner,
                fullHashPolicy.policyFingerprint()));
        final ResidentPersistentReopenResult reopened =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentEncodedPostingIndex postingIndex = reopened.barrels().getFirst().barrel().postingIndex();

        assertFalse(postingIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertDecoded(postingIndex.cursor(bodyKey("alpha")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("beta")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("missing")), new int[] {});
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarWouldExceedResidentBudget() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentFieldTermLookupSelectionPolicy fullHashPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, 64, 64, 64);
        final ResidentPersistentReopenResult published =
                publishAdd("alpha beta", ResidentPersistentPublicationFaultHook.NO_OP, fullHashPolicy);
        final ResidentPersistentManifestEntry entry =
                published.manifestFile().manifest().entries().getFirst();
        long residentBytesWithoutOptionalFullHash = published.manifestFile().fileLength();
        residentBytesWithoutOptionalFullHash = Math.addExact(residentBytesWithoutOptionalFullHash, entry.barrelFileLength());
        residentBytesWithoutOptionalFullHash =
                Math.addExact(residentBytesWithoutOptionalFullHash, entry.liveDocsFileLength());
        if (entry.hasDocumentKeyIndexFileReference()) {
            residentBytesWithoutOptionalFullHash =
                    Math.addExact(residentBytesWithoutOptionalFullHash, entry.documentKeyIndexFileLength());
        }
        assertTrue(Files.exists(this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                entry.barrelId(),
                entry.barrelGeneration()))));
        final ResidentPersistentResourceBounds tightBounds = bounds(
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                residentBytesWithoutOptionalFullHash);

        final ResidentPersistentReopenResult reopened =
                ResidentPersistentManifestPublication.reopen(this.tempDir, tightBounds, compatibility(), fullHashPolicy);
        final ResidentEncodedPostingIndex postingIndex = reopened.barrels().getFirst().barrel().postingIndex();

        assertFalse(postingIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertDecoded(postingIndex.cursor(bodyKey("alpha")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("beta")), new int[] {0});
    }

    @Test
    void reopenFallsBackWhenFullHashSidecarIsTruncated() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentFieldTermLookupSelectionPolicy fullHashPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, 64, 64, 64);
        publishAdd("alpha beta", ResidentPersistentPublicationFaultHook.NO_OP, fullHashPolicy);
        final ResidentPersistentBarrelFileReference reference =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy)
                        .barrels()
                        .getFirst()
                        .barrel()
                        .fileReference();
        try (FileChannel channel = FileChannel.open(
                this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                        reference.barrelId(),
                        reference.barrelGeneration())),
                StandardOpenOption.WRITE)) {
            channel.truncate(ResidentPersistentFieldTermFullHashSidecar.HEADER_BYTES - 1L);
        }

        final ResidentPersistentReopenResult reopened =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentEncodedPostingIndex postingIndex = reopened.barrels().getFirst().barrel().postingIndex();

        assertFalse(postingIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertDecoded(postingIndex.cursor(bodyKey("alpha")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("beta")), new int[] {0});
    }

    @Test
    void normalReopenDoesNotDeepValidateFullHashSidecarRecordMetadata() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentFieldTermLookupSelectionPolicy fullHashPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, 64, 64, 64);
        publishAdd("alpha beta", ResidentPersistentPublicationFaultHook.NO_OP, fullHashPolicy);
        final ResidentPersistentReopenResult validReopen =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentPersistentBarrelFileReference reference =
                validReopen.barrels().getFirst().barrel().fileReference();
        final ResidentEncodedPostingIndex postingIndex =
                validReopen.barrels().getFirst().barrel().postingIndex();
        final Path sidecarPath = this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                reference.barrelId(),
                reference.barrelGeneration()));
        final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding owner =
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        reference.barrelId(),
                        reference.barrelGeneration(),
                        reference.fileLength(),
                        reference.checksumCrc32c());
        final int[] fieldIds = postingIndex.fieldIdsCopy();
        final long[] highs = postingIndex.termHashHighsCopy();
        final long[] lows = postingIndex.termHashLowsCopy();
        final int[] postingCounts = postingIndex.postingCountsCopy();
        final ResidentPersistentFieldTermFullHashSidecar.LookupRecord[] records =
                new ResidentPersistentFieldTermFullHashSidecar.LookupRecord[fieldIds.length];
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata;
        final int bucketCount;
        final int maximumProbeCount;
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(
                        sidecarPath,
                        owner,
                        fullHashPolicy.policyFingerprint())) {
            metadata = fullHashMetadata(postingIndex, descriptor);
            bucketCount = descriptor.header().bucketCount();
            maximumProbeCount = descriptor.header().maximumProbeCount();
            for (int termIndex = 0; termIndex < fieldIds.length; termIndex++) {
                final int bucket = descriptor.lookupBucket(fieldIds[termIndex], highs[termIndex], lows[termIndex]);
                records[termIndex] = new ResidentPersistentFieldTermFullHashSidecar.LookupRecord(
                        fieldIds[termIndex],
                        highs[termIndex],
                        lows[termIndex],
                        termIndex == 0 ? postingCounts[termIndex] + 1 : postingCounts[termIndex],
                        descriptor.firstSliceIndexAtBucket(bucket),
                        descriptor.sliceCountAtBucket(bucket),
                        descriptor.layoutFlagsAtBucket(bucket),
                        descriptor.codecFlagsAtBucket(bucket),
                        termIndex,
                        0,
                        0);
            }
        }
        ResidentPersistentFieldTermFullHashSidecar.write(
                sidecarPath,
                owner,
                bucketCount,
                maximumProbeCount,
                fullHashPolicy.policyFingerprint(),
                records,
                policy());

        final ResidentPersistentReopenResult reopened =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentEncodedPostingIndex acceleratedIndex = reopened.barrels().getFirst().barrel().postingIndex();

        assertTrue(acceleratedIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.validateFileAgainstMetadata(
                sidecarPath,
                owner,
                fullHashPolicy.policyFingerprint(),
                metadata));
    }

    @Test
    void shallowFullHashRecordBodyCorruptionFallsBackDuringLookup() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentFieldTermLookupSelectionPolicy fullHashPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, 64, 64, 64);
        publishAdd("alpha beta", ResidentPersistentPublicationFaultHook.NO_OP, fullHashPolicy);
        final ResidentPersistentReopenResult validReopen =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentPersistentBarrelFileReference reference =
                validReopen.barrels().getFirst().barrel().fileReference();
        final ResidentEncodedPostingIndex postingIndex =
                validReopen.barrels().getFirst().barrel().postingIndex();
        final Path sidecarPath = this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                reference.barrelId(),
                reference.barrelGeneration()));
        final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding owner =
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        reference.barrelId(),
                        reference.barrelGeneration(),
                        reference.fileLength(),
                        reference.checksumCrc32c());
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata;
        final int alphaBucket;
        final FieldTermKey alphaKey = bodyKey("alpha");
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(
                        sidecarPath,
                        owner,
                        fullHashPolicy.policyFingerprint())) {
            metadata = fullHashMetadata(postingIndex, descriptor);
            alphaBucket = descriptor.lookupBucket(
                    alphaKey.fieldId(),
                    alphaKey.termHashHigh(),
                    alphaKey.termHashLow());
        }

        putIntInFile(
                sidecarPath,
                ResidentPersistentFieldTermFullHashSidecar.HEADER_BYTES
                        + (long) alphaBucket * (long) ResidentPersistentFieldTermFullHashSidecar.RECORD_BYTES,
                9);

        final ResidentPersistentReopenResult reopened =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentEncodedPostingIndex acceleratedIndex = reopened.barrels().getFirst().barrel().postingIndex();

        assertTrue(acceleratedIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertFalse(acceleratedIndex.fieldTermKeyFullHashLookupDisabledForTesting());
        assertDecoded(acceleratedIndex.cursor(alphaKey), new int[] {0});
        assertTrue(acceleratedIndex.fieldTermKeyFullHashLookupDisabledForTesting());
        assertDecoded(acceleratedIndex.cursor(bodyKey("beta")), new int[] {0});
        assertDecoded(acceleratedIndex.cursor(bodyKey("missing")), new int[] {});
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.validateFileAgainstMetadata(
                sidecarPath,
                owner,
                fullHashPolicy.policyFingerprint(),
                metadata));
    }

    private void assertReopenFallsBackAfterFullHashSidecarCorruption(final FileCorruption corruption)
            throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentFieldTermLookupSelectionPolicy fullHashPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, 64, 64, 64);
        publishAdd("alpha beta", ResidentPersistentPublicationFaultHook.NO_OP, fullHashPolicy);
        final ResidentPersistentReopenResult validReopen =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentPersistentBarrelFileReference reference =
                validReopen.barrels().getFirst().barrel().fileReference();
        final Path sidecarPath = this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                reference.barrelId(),
                reference.barrelGeneration()));

        corruption.corrupt(sidecarPath);
        final byte[] corruptedBytes = Files.readAllBytes(sidecarPath);

        final ResidentPersistentReopenResult reopened =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility(), fullHashPolicy);
        final ResidentEncodedPostingIndex postingIndex = reopened.barrels().getFirst().barrel().postingIndex();

        assertArrayEquals(corruptedBytes, Files.readAllBytes(sidecarPath));
        assertFalse(postingIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertDecoded(postingIndex.cursor(bodyKey("alpha")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("beta")), new int[] {0});
        assertDecoded(postingIndex.cursor(bodyKey("missing")), new int[] {});
    }

    @Test
    void deleteFailureBeforeCurrentKeepsCurrentAndRetrySucceeds() throws IOException {
        initializeEmptyMetadataBearingStorage();
        publishAdd("alpha", ResidentPersistentPublicationFaultHook.NO_OP);
        final ResidentPersistentPublicationFaultHook hook =
                new FailingFaultHook(
                        ResidentPersistentPublicationFaultPoint.AFTER_LIVE_DOCS_PREPARED_BEFORE_MANIFEST_TEMP_WRITE);

        assertThrows(IOException.class, () -> publishDeleteAll(1L, hook));

        assertEquals(1L, currentGeneration());
        assertEquals(1, ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility())
                .barrels()
                .getFirst()
                .liveDocs()
                .liveDocs()
                .liveCount());

        final ResidentPersistentReopenResult retried = publishDeleteAll(
                1L,
                ResidentPersistentPublicationFaultHook.NO_OP);

        assertEquals(2L, retried.current().manifestGeneration());
        assertEquals(0, retried.barrels().getFirst().liveDocs().liveDocs().liveCount());
    }

    @Test
    void orderedMutationFailureBeforeCurrentKeepsCurrentAndRetrySucceeds() throws IOException {
        initializeEmptyMetadataBearingStorage();
        publishAdd("alpha", ResidentPersistentPublicationFaultHook.NO_OP);
        final ResidentPersistentPublicationFaultHook hook =
                new FailingFaultHook(ResidentPersistentPublicationFaultPoint.AFTER_MANIFEST_TEMP_WRITE_BEFORE_FINAL_MOVE);

        assertThrows(IOException.class, () -> publishUpdateToBeta(1L, hook));

        assertEquals(1L, currentGeneration());
        assertFalse(Files.exists(this.tempDir.resolve(ResidentPersistentFormat.manifestFileName(2L))));

        final ResidentPersistentReopenResult retried = publishUpdateToBeta(
                1L,
                ResidentPersistentPublicationFaultHook.NO_OP);

        assertEquals(2L, retried.current().manifestGeneration());
        assertDecoded(retried.barrels().get(1).barrel().postingIndex().cursor(bodyKey("beta")), new int[] {0});
    }

    @Test
    void manifestFinalButCurrentOldReopensOldGeneration() throws IOException {
        initializeEmptyMetadataBearingStorage();
        publishAdd("alpha", ResidentPersistentPublicationFaultHook.NO_OP);
        final ResidentPersistentPublicationFaultHook hook =
                new FailingFaultHook(
                        ResidentPersistentPublicationFaultPoint.AFTER_MANIFEST_FINAL_MOVE_BEFORE_CURRENT_TEMP_WRITE);

        assertThrows(IOException.class, () -> publishDeleteAll(1L, hook));

        assertTrue(Files.exists(this.tempDir.resolve(ResidentPersistentFormat.manifestFileName(2L))));
        final ResidentPersistentReopenResult reopened = ResidentPersistentManifestPublication.reopen(
                this.tempDir,
                bounds(),
                compatibility());
        assertEquals(1L, reopened.current().manifestGeneration());
        assertEquals(1, reopened.barrels().getFirst().liveDocs().liveDocs().liveCount());
    }

    @Test
    void currentTempFailureKeepsOldCurrentActive() throws IOException {
        initializeEmptyMetadataBearingStorage();
        publishAdd("alpha", ResidentPersistentPublicationFaultHook.NO_OP);
        final ResidentPersistentPublicationFaultHook hook =
                new FailingFaultHook(ResidentPersistentPublicationFaultPoint.AFTER_CURRENT_TEMP_WRITE_BEFORE_FINAL_MOVE);

        assertThrows(IOException.class, () -> publishDeleteAll(1L, hook));

        assertEquals(1L, currentGeneration());
        assertFalse(Files.exists(this.tempDir.resolve(ResidentPersistentFormat.CURRENT_FILE_NAME + ".tmp")));
        assertEquals(1L, ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility())
                .current()
                .manifestGeneration());
    }

    @Test
    void postCurrentValidationFailureMarksFailureAsAmbiguousAndReopenFollowsCurrent() throws IOException {
        initializeEmptyMetadataBearingStorage();
        publishAdd("alpha", ResidentPersistentPublicationFaultHook.NO_OP);
        final ResidentPersistentPublicationFaultHook hook = new FailingFaultHook(
                ResidentPersistentPublicationFaultPoint.BEFORE_POST_CURRENT_REOPEN_VALIDATION);

        final IOException failure = assertThrows(IOException.class, () -> publishDeleteAll(1L, hook));

        assertTrue(ResidentPersistentPostCurrentPublicationException.currentMayHaveAdvanced(failure));
        assertEquals(2L, currentGeneration());
        assertEquals(2L, ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility())
                .current()
                .manifestGeneration());
    }

    @Test
    void postCurrentCorruptionFailureDoesNotFallbackToOlderManifest() throws IOException {
        initializeEmptyMetadataBearingStorage();
        publishAdd("alpha", ResidentPersistentPublicationFaultHook.NO_OP);
        final ResidentPersistentPublicationFaultHook hook = new CorruptingFaultHook(
                ResidentPersistentPublicationFaultPoint.BEFORE_POST_CURRENT_REOPEN_VALIDATION,
                ResidentPersistentFormat.liveDocsFileName(2L, 0L));

        final IOException failure = assertThrows(IOException.class, () -> publishDeleteAll(1L, hook));

        assertTrue(ResidentPersistentPostCurrentPublicationException.currentMayHaveAdvanced(failure));
        assertEquals(2L, currentGeneration());
        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility()));
    }

    @Test
    void postCurrentFailureKeepsAmbiguousMarkerWhenStagedCleanupFails() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentPublicationFaultHook hook = new FailingFaultHook(
                ResidentPersistentPublicationFaultPoint.BEFORE_POST_CURRENT_REOPEN_VALIDATION,
                ResidentPersistentPublicationFaultPoint.BEFORE_STAGED_BARREL_DISCARD);

        final IOException failure = assertThrows(IOException.class, () -> publishAdd("alpha", hook));

        assertTrue(ResidentPersistentPostCurrentPublicationException.currentMayHaveAdvanced(failure));
        assertEquals(1, failure.getSuppressed().length);
        assertEquals(1L, currentGeneration());
    }

    @Test
    void postCurrentFailureKeepsAmbiguousMarkerWhenLockCloseFails() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentPublicationFaultHook hook = new FailingFaultHook(
                ResidentPersistentPublicationFaultPoint.BEFORE_POST_CURRENT_REOPEN_VALIDATION,
                ResidentPersistentPublicationFaultPoint.BEFORE_PUBLICATION_LOCK_CLOSE);

        final IOException failure = assertThrows(IOException.class, () -> publishAdd("alpha", hook));

        assertTrue(ResidentPersistentPostCurrentPublicationException.currentMayHaveAdvanced(failure));
        assertEquals(1, failure.getSuppressed().length);
        assertEquals(1L, currentGeneration());
    }

    @Test
    void stagedCleanupFailureAfterSuccessfulPublicationDoesNotFailLogicalCommit() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentPublicationFaultHook hook =
                new FailingFaultHook(ResidentPersistentPublicationFaultPoint.BEFORE_STAGED_BARREL_DISCARD);

        final ResidentPersistentReopenResult result = publishAdd("alpha", hook);

        assertEquals(1L, result.current().manifestGeneration());
        assertEquals(1L, currentGeneration());
        assertDecoded(result.barrels().getFirst().barrel().postingIndex().cursor(bodyKey("alpha")), new int[] {0});
    }

    @Test
    void lockCloseFailureAfterSuccessfulPublicationDoesNotFailLogicalCommit() throws IOException {
        initializeEmptyMetadataBearingStorage();
        final ResidentPersistentPublicationFaultHook hook =
                new FailingFaultHook(ResidentPersistentPublicationFaultPoint.BEFORE_PUBLICATION_LOCK_CLOSE);

        final ResidentPersistentReopenResult result = publishAdd("alpha", hook);

        assertEquals(1L, result.current().manifestGeneration());
        assertEquals(1L, currentGeneration());
        assertDecoded(result.barrels().getFirst().barrel().postingIndex().cursor(bodyKey("alpha")), new int[] {0});
    }

    private void assertCurrentCorruptionRejected(final FileCorruption corruption) throws IOException {
        final ResidentPersistentManifestFile manifestFile = writeManifest(1L, entry(1L, 0L, 1L, 2));
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(manifestFile), policy());
        corruption.corrupt(this.tempDir.resolve(ResidentPersistentFormat.CURRENT_FILE_NAME));

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    private void assertManifestCorruptionRejected(final FileCorruption corruption) throws IOException {
        final Path manifestFile = writeCompatibilityManifest();
        corruption.corrupt(manifestFile);

        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentManifestReader.read(manifestFile, this.tempDir));
    }

    private void assertReopenRejectsReferencedBarrel(final FileCorruption corruption) throws IOException {
        final long barrelId = 100L + this.corruptionCase;
        final long manifestGeneration = 100L + this.corruptionCase;
        this.corruptionCase++;
        final Path barrelFile = writeBarrel(barrelId, 0L, "alpha", 1);
        final Path liveDocsFile = writeLiveDocs(manifestGeneration, barrelId, ResidentPersistentLiveDocs.allLive(1));
        corruption.corrupt(barrelFile);
        final ResidentPersistentManifestEntry entry = new ResidentPersistentManifestEntry(
                barrelId,
                0L,
                1,
                1,
                0,
                barrelFile.getFileName().toString(),
                liveDocsFile.getFileName().toString(),
                Files.size(barrelFile),
                ResidentPersistentIo.crc32c(barrelFile),
                Files.size(liveDocsFile),
                ResidentPersistentIo.crc32c(liveDocsFile));
        final Path manifestFile = writeUncheckedManifest(manifestGeneration, entry);
        ResidentPersistentCurrentPointerWriter.write(
                this.tempDir,
                pointer(manifestGeneration, manifestFile),
                policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    private void assertG5PageCorruptionRejected(final long relativePageOffset, final int value) throws IOException {
        final long barrelId = 400L + this.corruptionCase;
        this.corruptionCase++;
        final Path barrelFile = writeBarrel(barrelId, 0L, "alpha", 1);
        final byte[] bytes = Files.readAllBytes(barrelFile);
        final long logicalPageDirectoryOffset = regionOffset(bytes, ResidentPersistentRegionKind.SLICE_DIRECTORY);
        putInt(bytes, logicalPageDirectoryOffset + relativePageOffset, value);
        refreshFooterChecksum(bytes);
        Files.write(barrelFile, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(barrelFile));
    }

    private void assertReopenRejectsReferencedLiveDocs(final FileCorruption corruption) throws IOException {
        final long barrelId = 200L + this.corruptionCase;
        final long manifestGeneration = 200L + this.corruptionCase;
        this.corruptionCase++;
        final Path barrelFile = writeBarrel(barrelId, 0L, "alpha", 1);
        final Path liveDocsFile = writeLiveDocs(manifestGeneration, barrelId, ResidentPersistentLiveDocs.allLive(1));
        corruption.corrupt(liveDocsFile);
        final ResidentPersistentManifestEntry entry = new ResidentPersistentManifestEntry(
                barrelId,
                0L,
                1,
                1,
                0,
                barrelFile.getFileName().toString(),
                liveDocsFile.getFileName().toString(),
                Files.size(barrelFile),
                ResidentPersistentIo.crc32c(barrelFile),
                Files.size(liveDocsFile),
                ResidentPersistentIo.crc32c(liveDocsFile));
        final Path manifestFile = writeUncheckedManifest(manifestGeneration, entry);
        ResidentPersistentCurrentPointerWriter.write(
                this.tempDir,
                pointer(manifestGeneration, manifestFile),
                policy());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    private void assertMandatoryLocalLexiconReopenRejected(final FileCorruption corruption) throws IOException {
        final long barrelId = 300L + this.corruptionCase;
        final long manifestGeneration = 300L + this.corruptionCase;
        this.corruptionCase++;
        final ResidentPersistentManifestFile manifestFile = writeMandatoryManifestCurrent(
                manifestGeneration,
                barrelId,
                0L,
                "alpha beta");
        final Path localLexicon = this.tempDir.resolve(
                manifestFile.manifest().entries().getFirst().mandatoryLocalLexiconFileReference().fileName());
        corruption.corrupt(localLexicon);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentManifestPublication.reopen(this.tempDir));
    }

    private void initializeEmptyMetadataBearingStorage() throws IOException {
        ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                0L,
                List.of(),
                policy(),
                compatibility(),
                bounds());
    }

    private ResidentPersistentReopenResult publishAdd(
            final String body,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        return publishAdd(body, faultHook, ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT);
    }

    private ResidentPersistentReopenResult publishAdd(
            final String body,
            final ResidentPersistentPublicationFaultHook faultHook,
            final ResidentPersistentFieldTermLookupSelectionPolicy fieldTermLookupPolicy) throws IOException {
        return ResidentPersistentManifestPublication.publishAdditions(
                this.tempDir,
                currentGeneration(),
                List.of(document("doc-" + body, "", body)),
                projectionPlan(),
                new FixedTermHashFunction(),
                IngestProfile.defaultProfile(),
                barrelConfig(),
                emptySchema(),
                compatibility(),
                policy(),
                bounds(),
                faultHook,
                true,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                fieldTermLookupPolicy);
    }

    private static SchemaSnapshot emptySchema() {
        return new SchemaSnapshot(0L, List.of(), List.of(), List.of());
    }

    private static SchemaSnapshot positionalBodySchema() {
        final AnalyzerProfileDescriptor analyzer = new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("identity-config-v1", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(BODY_FIELD_ID),
                        BODY_FIELD,
                        analyzer.analyzerId(),
                        List.of(
                                FieldCapability.EXACT_TERM_SEARCH,
                                FieldCapability.FULL_TEXT_SEARCH,
                                FieldCapability.POSITIONAL_SEARCH))),
                List.of(),
                List.of(analyzer));
    }

    private ResidentPersistentReopenResult publishDeleteAll(
            final long baseGeneration,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        final ResidentPersistentReopenResult base =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility());
        final ResidentPersistentReopenedBarrel barrel = base.barrels().getFirst();
        return ResidentPersistentManifestPublication.publishLiveDocsOnly(
                this.tempDir,
                baseGeneration,
                List.of(new ResidentPersistentLiveDocsPublicationEntry(
                        barrel.barrel().fileReference().barrelId(),
                        barrel.barrel().fileReference().barrelGeneration(),
                        ResidentPersistentLiveDocs.bitSet(barrel.barrel().fileReference().maxDoc(), new long[] {0L}))),
                compatibility(),
                policy(),
                bounds(),
                faultHook);
    }

    private ResidentPersistentReopenResult publishUpdateToBeta(
            final long baseGeneration,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        final ResidentPersistentReopenResult base =
                ResidentPersistentManifestPublication.reopen(this.tempDir, bounds(), compatibility());
        final ResidentPersistentReopenedBarrel barrel = base.barrels().getFirst();
        final ResidentEncodedPostingIndex beta = ResidentEncodedPostingIndex.build(
                barrel(document("doc-beta", "", "beta")));
        return ResidentPersistentManifestPublication.publishOrderedMutation(
                this.tempDir,
                baseGeneration,
                2L,
                List.of(new ResidentPersistentLiveDocsPublicationEntry(
                        barrel.barrel().fileReference().barrelId(),
                        barrel.barrel().fileReference().barrelGeneration(),
                        ResidentPersistentLiveDocs.bitSet(barrel.barrel().fileReference().maxDoc(), new long[] {0L}))),
                List.of(new ResidentPersistentNewBarrelPublicationEntry(
                        1L,
                        1L,
                        beta,
                        ResidentPersistentLiveDocs.allLive(beta.maxDoc()))),
                compatibility(),
                policy(),
                bounds(),
                faultHook);
    }

    private long currentGeneration() throws IOException {
        return ResidentPersistentCurrentPointerReader.read(this.tempDir).manifestGeneration();
    }

    private ResidentPersistentManifestFile writeManifest(
            final long manifestGeneration,
            final ResidentPersistentManifestEntry entry) throws IOException {
        final ResidentPersistentManifest manifest = manifest(manifestGeneration, entry.barrelId() + 1L, entry);
        final Path file = ResidentPersistentManifestWriter.write(this.tempDir, manifest, policy());
        return ResidentPersistentManifestReader.read(file, this.tempDir);
    }

    private Path writeUncheckedManifest(
            final long manifestGeneration,
            final ResidentPersistentManifestEntry entry) throws IOException {
        final Path file = this.tempDir.resolve(ResidentPersistentFormat.manifestFileName(manifestGeneration));
        ResidentPersistentManifestWriter.writeToFile(
                file,
                manifest(manifestGeneration, entry.barrelId() + 1L, entry),
                policy());
        return file;
    }

    private Path writeCompatibilityManifest() throws IOException {
        final ResidentPersistentManifest manifest = new ResidentPersistentManifest(
                1L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                1L,
                List.of(),
                ResidentPersistentManifestCompatibility.fromPublic(compatibility()));
        return ResidentPersistentManifestWriter.write(this.tempDir, manifest, policy());
    }

    private static void writeMinorVersion(final Path file, final int minorVersion) throws IOException {
        final byte[] bytes = Files.readAllBytes(file);
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(8, minorVersion);
        Files.write(file, bytes);
    }

    private static void rewriteManifestChecksum(final byte[] bytes) {
        final ByteBuffer footer = ByteBuffer.wrap(bytes, bytes.length - ResidentPersistentFormat.FOOTER_LENGTH_BYTES,
                ResidentPersistentFormat.FOOTER_LENGTH_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        final long footerOffset = footer.getLong(16);
        final CRC32C crc32c = new CRC32C();
        crc32c.update(bytes, 0, Math.toIntExact(footerOffset));
        footer.putLong(24, crc32c.getValue());
    }

    private ResidentPersistentCurrentPointer pointer(final ResidentPersistentManifestFile manifestFile) {
        return new ResidentPersistentCurrentPointer(
                manifestFile.manifest().manifestGeneration(),
                ResidentPersistentFormat.manifestFileName(manifestFile.manifest().manifestGeneration()),
                manifestFile.fileLength(),
                manifestFile.fileChecksumCrc32c());
    }

    private ResidentPersistentCurrentPointer pointer(
            final long manifestGeneration,
            final Path manifestFile) throws IOException {
        return new ResidentPersistentCurrentPointer(
                manifestGeneration,
                ResidentPersistentFormat.manifestFileName(manifestGeneration),
                Files.size(manifestFile),
                ResidentPersistentIo.crc32c(manifestFile));
    }

    private ResidentPersistentManifest manifest(
            final long generation,
            final long nextBarrelId,
            final ResidentPersistentManifestEntry... entries) {
        return new ResidentPersistentManifest(
                generation,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                nextBarrelId,
                List.of(entries));
    }

    private ResidentPersistentManifestEntry entry(
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration,
            final int maxDoc) throws IOException {
        final Path barrelFile = writeBarrel(barrelId, barrelGeneration, "alpha", maxDoc);
        final Path liveDocsFile = writeLiveDocs(manifestGeneration, barrelId, ResidentPersistentLiveDocs.allLive(maxDoc));
        return new ResidentPersistentManifestEntry(
                barrelId,
                barrelGeneration,
                maxDoc,
                maxDoc,
                0,
                barrelFile.getFileName().toString(),
                liveDocsFile.getFileName().toString(),
                Files.size(barrelFile),
                ResidentPersistentIo.crc32c(barrelFile),
                Files.size(liveDocsFile),
                ResidentPersistentIo.crc32c(liveDocsFile));
    }

    private ResidentPersistentManifestEntry positionsEntry(
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration,
            final int maxDoc,
            final String positionsPayload) throws IOException {
        final DocumentInput[] documents = new DocumentInput[maxDoc];
        for (int index = 0; index < maxDoc; index++) {
            documents[index] = document("positions-doc-" + index + '-' + positionsPayload.length(), "", "alpha beta");
        }
        final ResidentEncodedPostingIndex postingIndex =
                ResidentEncodedPostingIndex.build(barrel(documents), positionalBodySchema());
        final ResidentPersistentEncodedBarrel barrel = ResidentPersistentBarrelWriter.writeAndRead(
                this.tempDir,
                barrelId,
                barrelGeneration,
                postingIndex,
                policy(),
                bounds(),
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentG5PositionProfile.externalOnly());
        final ResidentPersistentPositionsArtifact.WriteResult positions =
                ResidentPersistentPositionsArtifact.writeStandalone(
                        this.tempDir,
                        barrel.fileReference(),
                        postingIndex.positionalRecordSource(),
                        policy(),
                        bounds());
        final Path liveDocsFile = writeLiveDocs(
                manifestGeneration,
                barrelId,
                ResidentPersistentLiveDocs.allLive(maxDoc));
        final ResidentPersistentPositionsFileReference reference = positions.reference();
        return new ResidentPersistentManifestEntry(
                barrel.barrelId(),
                barrel.barrelGeneration(),
                barrel.postingIndex().maxDoc(),
                maxDoc,
                0,
                barrel.fileReference().fileName(),
                liveDocsFile.getFileName().toString(),
                barrel.fileReference().fileLength(),
                barrel.fileReference().checksumCrc32c(),
                Files.size(liveDocsFile),
                ResidentPersistentIo.crc32c(liveDocsFile),
                null,
                0L,
                0L,
                null,
                0L,
                0L,
                0,
                0,
                0,
                reference.fileName(),
                reference.fileLength(),
                reference.checksumCrc32c(),
                reference.formatId(),
                reference.layoutId(),
                reference.version());
    }

    private static ResidentPersistentManifestEntry positionsEntryWithFormatIds(
            final ResidentPersistentManifestEntry entry,
            final int positionsFormatId,
            final int positionsLayoutId,
            final int positionsVersion) {
        return new ResidentPersistentManifestEntry(
                entry.barrelId(),
                entry.barrelGeneration(),
                entry.maxDoc(),
                entry.liveCount(),
                entry.deletedCount(),
                entry.barrelFileName(),
                entry.liveDocsFileName(),
                entry.barrelFileLength(),
                entry.barrelChecksumCrc32c(),
                entry.liveDocsFileLength(),
                entry.liveDocsChecksumCrc32c(),
                null,
                0L,
                0L,
                null,
                0L,
                0L,
                0,
                0,
                0,
                entry.positionsFileName(),
                entry.positionsFileLength(),
                entry.positionsChecksumCrc32c(),
                positionsFormatId,
                positionsLayoutId,
                positionsVersion);
    }

    private static ResidentPersistentManifestEntry withoutPositionsReference(
            final ResidentPersistentManifestEntry entry) {
        return new ResidentPersistentManifestEntry(
                entry.barrelId(),
                entry.barrelGeneration(),
                entry.maxDoc(),
                entry.liveCount(),
                entry.deletedCount(),
                entry.barrelFileName(),
                entry.liveDocsFileName(),
                entry.barrelFileLength(),
                entry.barrelChecksumCrc32c(),
                entry.liveDocsFileLength(),
                entry.liveDocsChecksumCrc32c(),
                entry.documentKeyIndexFileName(),
                entry.documentKeyIndexFileLength(),
                entry.documentKeyIndexChecksumCrc32c(),
                entry.localLexiconFileName(),
                entry.localLexiconFileLength(),
                entry.localLexiconChecksumCrc32c(),
                entry.localLexiconFormatId(),
                entry.localLexiconMode(),
                entry.localLexiconVersion(),
                null,
                0L,
                0L,
                0,
                0,
                0);
    }

    private static ResidentPersistentManifestEntry withPositionsReference(
            final ResidentPersistentManifestEntry entry,
            final ResidentPersistentPositionsFileReference positionsReference) {
        return new ResidentPersistentManifestEntry(
                entry.barrelId(),
                entry.barrelGeneration(),
                entry.maxDoc(),
                entry.liveCount(),
                entry.deletedCount(),
                entry.barrelFileName(),
                entry.liveDocsFileName(),
                entry.barrelFileLength(),
                entry.barrelChecksumCrc32c(),
                entry.liveDocsFileLength(),
                entry.liveDocsChecksumCrc32c(),
                entry.documentKeyIndexFileName(),
                entry.documentKeyIndexFileLength(),
                entry.documentKeyIndexChecksumCrc32c(),
                entry.localLexiconFileName(),
                entry.localLexiconFileLength(),
                entry.localLexiconChecksumCrc32c(),
                entry.localLexiconFormatId(),
                entry.localLexiconMode(),
                entry.localLexiconVersion(),
                positionsReference.fileName(),
                positionsReference.fileLength(),
                positionsReference.checksumCrc32c(),
                positionsReference.formatId(),
                positionsReference.layoutId(),
                positionsReference.version());
    }

    private static ResidentPersistentResourceBounds boundsWithPositionsLimit(final long maxPositionsFileBytes) {
        return new ResidentPersistentResourceBounds(
                16,
                1024,
                1024,
                1024,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Integer.MAX_VALUE,
                Long.MAX_VALUE,
                Integer.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                maxPositionsFileBytes,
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
                16,
                ResidentLiveDocsRepresentationPolicy.defaults(),
                false);
    }

    private ResidentPersistentManifestFile writeMandatoryManifestCurrent(
            final long manifestGeneration,
            final long barrelId,
            final long barrelGeneration,
            final String body) throws IOException {
        final ResidentPersistentManifestEntry entry = mandatoryLocalLexiconEntry(
                barrelId,
                barrelGeneration,
                manifestGeneration,
                body);
        final ResidentPersistentManifestFile manifestFile = writeManifest(manifestGeneration, entry);
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, pointer(manifestFile), policy());
        return manifestFile;
    }

    private ResidentPersistentManifestEntry mandatoryLocalLexiconEntry(
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration,
            final String body) throws IOException {
        final Path barrelFile = writeEvidenceBarrel(barrelId, barrelGeneration, body);
        final ResidentPersistentEncodedBarrel barrel = ResidentPersistentBarrelReader.read(barrelFile);
        final ResidentPersistentLocalLexiconFileReference localLexiconReference =
                ResidentPersistentLocalLexiconWriter.writeMandatory(
                        this.tempDir,
                        barrel,
                        policy(),
                        bounds());
        final Path liveDocsFile = writeLiveDocs(
                manifestGeneration,
                barrelId,
                ResidentPersistentLiveDocs.allLive(barrel.fileReference().maxDoc()));
        return new ResidentPersistentManifestEntry(
                barrelId,
                barrelGeneration,
                barrel.fileReference().maxDoc(),
                barrel.fileReference().maxDoc(),
                0,
                barrelFile.getFileName().toString(),
                liveDocsFile.getFileName().toString(),
                Files.size(barrelFile),
                ResidentPersistentIo.crc32c(barrelFile),
                Files.size(liveDocsFile),
                ResidentPersistentIo.crc32c(liveDocsFile),
                null,
                0L,
                0L,
                localLexiconReference.fileName(),
                localLexiconReference.fileLength(),
                localLexiconReference.checksumCrc32c(),
                localLexiconReference.formatId(),
                localLexiconReference.mode(),
                localLexiconReference.version());
    }

    private ResidentPersistentManifestEntry fakeEntry(
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration,
            final int maxDoc) {
        return new ResidentPersistentManifestEntry(
                barrelId,
                barrelGeneration,
                maxDoc,
                maxDoc,
                0,
                ResidentPersistentFormat.barrelFileName(barrelId, barrelGeneration),
                ResidentPersistentFormat.liveDocsFileName(manifestGeneration, barrelId),
                128L,
                0L,
                64L,
                0L);
    }

    private Path writeLiveDocs(
            final long manifestGeneration,
            final long barrelId,
            final ResidentPersistentLiveDocs liveDocs) throws IOException {
        return ResidentPersistentLiveDocsWriter.write(this.tempDir, manifestGeneration, barrelId, liveDocs, policy());
    }

    private Path writeBarrel(final long barrelId, final long barrelGeneration, final String body) throws IOException {
        return writeBarrel(barrelId, barrelGeneration, body, 1);
    }

    private Path writeBarrel(
            final long barrelId,
            final long barrelGeneration,
            final String body,
            final int documentCount) throws IOException {
        final Path target = this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(barrelId, barrelGeneration));
        if (Files.exists(target)) {
            return target;
        }
        final DocumentInput[] documents = new DocumentInput[documentCount];
        for (int index = 0; index < documentCount; index++) {
            documents[index] = document("doc-" + index, "", body);
        }
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel(documents));
        return ResidentPersistentBarrelWriter.write(this.tempDir, barrelId, barrelGeneration, index);
    }

    private Path writeDeltaOnlyBarrel(
            final long barrelId,
            final long barrelGeneration,
            final String body,
            final int documentCount) throws IOException {
        final DocumentInput[] documents = new DocumentInput[documentCount];
        for (int index = 0; index < documentCount; index++) {
            documents[index] = document("doc-" + index, "", body);
        }
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel(documents));
        return ResidentPersistentBarrelWriter.write(
                this.tempDir,
                barrelId,
                barrelGeneration,
                index,
                ResidentG5DocIdCodecProfile.deltaOnly());
    }

    private Path writeEvidenceBarrel(
            final long barrelId,
            final long barrelGeneration,
            final String body) throws IOException {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                evidenceBarrel(document("doc-0", "", body)));
        return ResidentPersistentBarrelWriter.write(this.tempDir, barrelId, barrelGeneration, index);
    }

    private ResidentPersistentReopenResult publishMandatoryLocalLexiconBarrel(
            final long barrelId,
            final long barrelGeneration,
            final String body) throws IOException {
        return publishMandatoryLocalLexiconBarrel(barrelId, barrelGeneration, body, false);
    }

    private ResidentPersistentReopenResult publishMandatoryLocalLexiconBarrelWithCompatibility(
            final long barrelId,
            final long barrelGeneration,
            final String body) throws IOException {
        return publishMandatoryLocalLexiconBarrel(barrelId, barrelGeneration, body, true);
    }

    private ResidentPersistentReopenResult publishMandatoryLocalLexiconBarrel(
            final long barrelId,
            final long barrelGeneration,
            final String body,
            final boolean includeCompatibility) throws IOException {
        final Path barrelFile = writeEvidenceBarrel(barrelId, barrelGeneration, body);
        final List<ResidentPersistentPublicationEntry> entries = List.of(new ResidentPersistentPublicationEntry(
                barrelId,
                barrelGeneration,
                barrelFile,
                ResidentPersistentLiveDocs.allLive(1),
                true,
                true));
        if (includeCompatibility) {
            return ResidentPersistentManifestPublication.publish(
                    this.tempDir,
                    0L,
                    ResidentPersistentManifest.NO_BASE_GENERATION,
                    barrelId + 1L,
                    entries,
                    policy(),
                    compatibility(),
                    bounds());
        }
        return ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                barrelId + 1L,
                entries,
                policy());
    }

    private static int manifestMinorVersion(final Path storageRoot, final long manifestGeneration) throws IOException {
        final byte[] bytes = Files.readAllBytes(storageRoot.resolve(
                ResidentPersistentFormat.manifestFileName(manifestGeneration)));
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(8);
    }

    private static void mutateFirstArenaByteAndRefreshChecksum(
            final Path file,
            final byte value) throws IOException {
        final byte[] bytes = Files.readAllBytes(file);
        final int arenaOffset = Math.toIntExact(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getLong(88));
        bytes[arenaOffset] = value;
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);
    }

    private static long localLexiconFooterChecksum(final Path file) throws IOException {
        final byte[] bytes = Files.readAllBytes(file);
        return ByteBuffer.wrap(
                bytes,
                bytes.length - ResidentPersistentFormat.FOOTER_LENGTH_BYTES,
                ResidentPersistentFormat.FOOTER_LENGTH_BYTES).order(ByteOrder.LITTLE_ENDIAN).getLong(24);
    }

    private static long localLexiconEntryOffset(final byte[] bytes, final int entryIndex) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getLong(80)
                + (long) entryIndex * ResidentPersistentLocalLexicon.ENTRY_BYTES;
    }

    private static ResidentManifestPublicationPolicy policy() {
        return ResidentManifestPublicationPolicy.HOBBY_SINGLE_WRITER;
    }

    private static ResidentPersistentResourceBounds bounds() {
        return bounds(Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE);
    }

    private static ResidentPersistentResourceBounds bounds(
            final long maxManifestBytes,
            final long maxBarrelFileBytes,
            final long maxLiveDocsBytes,
            final long maxPayloadBytes,
            final long maxTotalResidentBytes) {
        return bounds(
                maxManifestBytes,
                maxBarrelFileBytes,
                maxLiveDocsBytes,
                Long.MAX_VALUE,
                maxPayloadBytes,
                maxTotalResidentBytes);
    }

    private static ResidentPersistentResourceBounds bounds(
            final long maxManifestBytes,
            final long maxBarrelFileBytes,
            final long maxLiveDocsBytes,
            final long maxCompatibilityMetadataBytes,
            final long maxPayloadBytes,
            final long maxTotalResidentBytes) {
        return new ResidentPersistentResourceBounds(
                16,
                1024,
                1024,
                1024,
                maxManifestBytes,
                maxBarrelFileBytes,
                maxLiveDocsBytes,
                maxCompatibilityMetadataBytes,
                maxPayloadBytes,
                maxTotalResidentBytes,
                16);
    }

    private static ResidentPersistentResourceBounds boundsWithLiveDocsPolicy(
            final ResidentLiveDocsRepresentationPolicy liveDocsRepresentationPolicy) {
        return new ResidentPersistentResourceBounds(
                16,
                1024,
                1024,
                1024,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                16,
                liveDocsRepresentationPolicy);
    }

    private static LiveDocsView testLiveDocs(final int maxDoc, final int... deletedDocIds) {
        final int[] sortedDeletedDocIds = deletedDocIds.clone();
        Arrays.sort(sortedDeletedDocIds);
        return new LiveDocsView() {
            @Override
            public boolean isLive(final int localDocId) {
                return Arrays.binarySearch(sortedDeletedDocIds, localDocId) < 0;
            }

            @Override
            public int maxDoc() {
                return maxDoc;
            }

            @Override
            public int liveCount() {
                return maxDoc - sortedDeletedDocIds.length;
            }
        };
    }

    private static int[] stridedDeletedDocIds(final int maxDoc, final int stride) {
        final int[] deletedDocIds = new int[(maxDoc + stride - 1) / stride];
        int index = 0;
        for (int localDocId = 0; localDocId < maxDoc; localDocId += stride) {
            deletedDocIds[index] = localDocId;
            index++;
        }
        return deletedDocIds;
    }

    private static ResidentPersistentCompatibilityMetadata compatibility() {
        return ResidentPersistentCompatibilityMetadata.of(
                "schema-empty-v1",
                "analyzer-baseline-v1",
                "fnv1a-128",
                0,
                "fnv1a-default",
                "projection-body-field-2-analyzer-3-v1",
                "ingest-default-v1",
                "barrel-16-128-64");
    }

    private static ResidentPersistentCompatibilityMetadata schemaMismatchCompatibility() {
        return ResidentPersistentCompatibilityMetadata.of(
                "schema-other-v1",
                "analyzer-baseline-v1",
                "fnv1a-128",
                0,
                "fnv1a-default",
                "projection-body-field-2-analyzer-3-v1",
                "ingest-default-v1",
                "barrel-16-128-64");
    }

    private static StaticFieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(
                new FieldProjection(
                        TITLE_FIELD,
                        TITLE_FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE),
                new FieldProjection(
                        BODY_FIELD,
                        BODY_FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE)));
    }

    private static ResidentBarrelConfig barrelConfig() {
        return new ResidentBarrelConfig(64, 512, 128);
    }

    private static void assertDecoded(final PostingCursor cursor, final int[] expectedLocalDocIds) {
        final int[] localDocIds = new int[4];
        final int[] frequencies = new int[4];
        final int decoded = cursor.decodeNext(localDocIds, frequencies);
        assertArrayEquals(expectedLocalDocIds, Arrays.copyOf(localDocIds, decoded));
    }

    private static void assertExecutionDecoded(
            final ExecutionPostingCursor cursor,
            final int[] expectedLocalDocIds) {
        for (final int localDocId : expectedLocalDocIds) {
            assertEquals(localDocId, cursor.next());
            assertEquals(1, cursor.frequency());
        }
        assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, cursor.next());
    }

    private boolean directoryContainsSuffix(final String suffix) throws IOException {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(this.tempDir)) {
            for (final Path path : stream) {
                if (path.getFileName().toString().endsWith(suffix)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static long regionOffset(final byte[] bytes, final ResidentPersistentRegionKind kind) {
        final ByteBuffer header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final long regionTableOffset = header.getLong(64);
        final int regionCount = header.getInt(72);
        final ByteBuffer table = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        for (int index = 0; index < regionCount; index++) {
            final int recordOffset = Math.toIntExact(regionTableOffset
                    + (long) index * ResidentPersistentBarrelWriter.REGION_RECORD_BYTES);
            if (table.getInt(recordOffset) == kind.code()) {
                return table.getLong(recordOffset + 8);
            }
        }
        throw new AssertionError("Region not found: " + kind);
    }

    private static int getInt(final byte[] bytes, final long offset) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(Math.toIntExact(offset));
    }

    private static FieldTermKey bodyKey(final String term) {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        return new FieldTermKey(BODY_FIELD_ID, hash.high(term), hash.low(term));
    }

    private static ResidentBarrel barrel(final DocumentInput... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(64, 512, 128));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(
                        new FieldProjection(
                                TITLE_FIELD,
                                TITLE_FIELD_ID,
                                ANALYZER_ID,
                                0,
                                AcceptAllTokenAdmissionPolicy.INSTANCE,
                                IdentityVariantProducer.INSTANCE),
                        new FieldProjection(
                                BODY_FIELD,
                                BODY_FIELD_ID,
                                ANALYZER_ID,
                                0,
                                AcceptAllTokenAdmissionPolicy.INSTANCE,
                                IdentityVariantProducer.INSTANCE))),
                new FixedTermHashFunction(),
                IngestProfile.defaultProfile());
        for (final DocumentInput document : documents) {
            assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(document)).status());
        }
        return assembler.seal();
    }

    private static ResidentBarrel evidenceBarrel(final DocumentInput... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(64, 512, 128));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new EvidenceProjectionPlan(),
                new FixedTermHashFunction(),
                IngestProfile.defaultProfile());
        for (final DocumentInput document : documents) {
            assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(document)).status());
        }
        return assembler.seal();
    }

    private static DocumentInput document(final String id, final String title, final String body) {
        return DocumentInput.withDocumentMetadata(id, List.of(
                new DocumentField(TITLE_FIELD, title.getBytes(StandardCharsets.UTF_8)),
                new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static final class EvidenceProjectionPlan implements FieldProjectionPlan {

        private final StaticFieldProjectionPlan delegate = projectionPlan();

        @Override
        public int routeCount(final String sourceFieldName) {
            return this.delegate.routeCount(sourceFieldName);
        }

        @Override
        public FieldProjection route(final String sourceFieldName, final int routeOrdinal) {
            return this.delegate.route(sourceFieldName, routeOrdinal);
        }

        @Override
        public CanonicalTermEvidenceMode canonicalTermEvidenceMode(final int targetFieldId, final AnalyzerId analyzerId) {
            return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
        }
    }

    private Path writeRawLiveDocs(
            final long manifestGeneration,
            final long barrelId,
            final int representation,
            final int maxDoc,
            final int liveCount,
            final int deletedCount,
            final byte[] payload) throws IOException {
        final Path file = this.tempDir.resolve(ResidentPersistentFormat.liveDocsFileName(
                manifestGeneration,
                barrelId));
        Files.write(file, rawLiveDocsBytes(
                manifestGeneration,
                barrelId,
                representation,
                maxDoc,
                liveCount,
                deletedCount,
                payload));
        return file;
    }

    private static byte[] rawLiveDocsBytes(
            final long manifestGeneration,
            final long barrelId,
            final int representation,
            final int maxDoc,
            final int liveCount,
            final int deletedCount,
            final byte[] payload) {
        final int footerOffset = ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES + payload.length;
        final int fileLength = footerOffset + ResidentPersistentFormat.FOOTER_LENGTH_BYTES;
        final byte[] bytes = new byte[fileLength];
        final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(0, ResidentPersistentFormat.LIVE_DOCS_MAGIC);
        buffer.putInt(4, ResidentPersistentLiveDocsWriter.LIVE_DOCS_MAJOR_VERSION);
        buffer.putInt(8, ResidentPersistentLiveDocsWriter.LIVE_DOCS_MINOR_VERSION);
        buffer.putInt(12, ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        buffer.putInt(16, ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES);
        buffer.putInt(20, ResidentPersistentLiveDocsWriter.LIVE_DOCS_FLAGS);
        buffer.putInt(24, ResidentPersistentChecksumKind.CRC32C.code());
        buffer.putInt(28, representation);
        buffer.putLong(32, fileLength);
        buffer.putLong(40, manifestGeneration);
        buffer.putLong(48, barrelId);
        buffer.putInt(56, maxDoc);
        buffer.putInt(60, liveCount);
        buffer.putInt(64, deletedCount);
        buffer.putInt(68, payload.length);
        System.arraycopy(payload, 0, bytes, ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES, payload.length);
        final CRC32C checksum = new CRC32C();
        checksum.update(bytes, 0, footerOffset);
        buffer.putInt(footerOffset, ResidentPersistentLiveDocsWriter.LIVE_DOCS_FOOTER_MAGIC);
        buffer.putInt(footerOffset + 4, ResidentPersistentChecksumKind.CRC32C.code());
        buffer.putLong(footerOffset + 8, 0L);
        buffer.putLong(footerOffset + 16, footerOffset);
        buffer.putLong(footerOffset + 24, checksum.getValue());
        return bytes;
    }

    private static byte[] bitsetPayload(final long... words) {
        final ByteBuffer buffer = ByteBuffer.allocate(words.length * Long.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final long word : words) {
            buffer.putLong(word);
        }
        return buffer.array();
    }

    private static void assertLiveDocsCorruption(final Path file) {
        final CorruptBarrelException exception =
                assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLiveDocsReader.read(file));
        assertTrue(exception.getMessage().toLowerCase(java.util.Locale.ROOT).contains("livedocs"));
    }

    private static ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata fullHashMetadata(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor) {
        final int termCount = postingIndex.termCount();
        final int[] fieldIds = postingIndex.fieldIdsCopy();
        final long[] highs = postingIndex.termHashHighsCopy();
        final long[] lows = postingIndex.termHashLowsCopy();
        final int[] postingCounts = postingIndex.postingCountsCopy();
        final int[] firstSliceIndexes = new int[termCount];
        final int[] sliceCounts = new int[termCount];
        int layoutFlags = 0;
        int codecFlags = 0;
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            final int bucket = descriptor.lookupBucket(fieldIds[termIndex], highs[termIndex], lows[termIndex]);
            firstSliceIndexes[termIndex] = descriptor.firstSliceIndexAtBucket(bucket);
            sliceCounts[termIndex] = descriptor.sliceCountAtBucket(bucket);
            layoutFlags = descriptor.layoutFlagsAtBucket(bucket);
            codecFlags = descriptor.codecFlagsAtBucket(bucket);
        }
        return new ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata(
                fieldIds,
                highs,
                lows,
                postingCounts,
                firstSliceIndexes,
                sliceCounts,
                layoutFlags,
                codecFlags);
    }

    private static void refreshFooterChecksum(final byte[] bytes) {
        final int footerOffset = bytes.length - ResidentPersistentFormat.FOOTER_LENGTH_BYTES;
        final CRC32C checksum = new CRC32C();
        checksum.update(bytes, 0, footerOffset);
        putLong(bytes, footerOffset + 24L, checksum.getValue());
    }

    private static void putIntInFile(final Path file, final long offset, final int value) throws IOException {
        final byte[] bytes = Files.readAllBytes(file);
        putInt(bytes, offset, value);
        Files.write(file, bytes);
    }

    private static void putIntInFileAndRefreshChecksum(
            final Path file,
            final long offset,
            final int value) throws IOException {
        final byte[] bytes = Files.readAllBytes(file);
        putInt(bytes, offset, value);
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);
    }

    private static void putFirstLocalLexiconEntryIntInFileAndRefreshChecksum(
            final Path file,
            final long relativeOffset,
            final int value) throws IOException {
        final byte[] bytes = Files.readAllBytes(file);
        putInt(bytes, localLexiconEntryOffset(bytes, 0) + relativeOffset, value);
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);
    }

    private static void putLongInFileAndRefreshChecksum(
            final Path file,
            final long offset,
            final long value) throws IOException {
        final byte[] bytes = Files.readAllBytes(file);
        putLong(bytes, offset, value);
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);
    }

    private static void corruptByte(final Path file, final int offset) throws IOException {
        final byte[] bytes = Files.readAllBytes(file);
        bytes[offset] ^= 0x01;
        Files.write(file, bytes);
    }

    private static void truncate(final Path file, final int removedBytes) throws IOException {
        final byte[] bytes = Files.readAllBytes(file);
        Files.write(file, Arrays.copyOf(bytes, bytes.length - removedBytes));
    }

    private static void putInt(final byte[] bytes, final long offset, final int value) {
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt((int) offset, value);
    }

    private static void putLong(final byte[] bytes, final long offset, final long value) {
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putLong((int) offset, value);
    }

    private static Path moduleInfoPath() {
        final Path projectRelativePath = Path.of("src/main/java/module-info.java");
        if (Files.exists(projectRelativePath)) {
            return projectRelativePath;
        }
        return Path.of("kernel-resident/src/main/java/module-info.java");
    }

    @FunctionalInterface
    private interface FileCorruption {

        void corrupt(Path file) throws IOException;
    }

    private static final class FailingFaultHook extends ResidentPersistentPublicationFaultHook {

        private final ResidentPersistentPublicationFaultPoint[] faultPoints;

        private FailingFaultHook(final ResidentPersistentPublicationFaultPoint... faultPoints) {
            this.faultPoints = faultPoints.clone();
        }

        @Override
        void onFaultPoint(
                final ResidentPersistentPublicationFaultPoint point,
                final Path firstPath,
                final Path secondPath,
                final long manifestGeneration) throws IOException {
            for (final ResidentPersistentPublicationFaultPoint faultPoint : this.faultPoints) {
                if (point == faultPoint) {
                    throw new IOException("Injected persistent publication fault at " + point.name());
                }
            }
        }
    }

    private static final class CorruptingFaultHook extends ResidentPersistentPublicationFaultHook {

        private final ResidentPersistentPublicationFaultPoint faultPoint;
        private final String fileName;

        private CorruptingFaultHook(
                final ResidentPersistentPublicationFaultPoint faultPoint,
                final String fileName) {
            this.faultPoint = faultPoint;
            this.fileName = fileName;
        }

        @Override
        void onFaultPoint(
                final ResidentPersistentPublicationFaultPoint point,
                final Path firstPath,
                final Path secondPath,
                final long manifestGeneration) throws IOException {
            if (point == this.faultPoint) {
                corruptByte(firstPath.resolve(this.fileName), 0);
            }
        }
    }

    private static final class FixedTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            if (!analyzerId.equals(ANALYZER_ID)) {
                throw new IllegalArgumentException("Unexpected analyzer id: " + analyzerId);
            }
            final String term = new String(normalizedTermBytes, offset, length, StandardCharsets.UTF_8);
            return new TermHash(high(term), low(term));
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            final TermHash hash = hash(analyzerId, normalizedTermBytes, offset, length);
            destination[0] = hash.high();
            destination[1] = hash.low();
        }

        long high(final String term) {
            return switch (term) {
                case "alpha", "missing" -> 10L;
                case "beta" -> 10L;
                default -> throw new IllegalArgumentException("Unexpected test term.");
            };
        }

        long low(final String term) {
            return switch (term) {
                case "alpha" -> 10L;
                case "beta" -> 20L;
                case "missing" -> 40L;
                default -> throw new IllegalArgumentException("Unexpected test term.");
            };
        }
    }

    private record TestPositionRecordSource(int[][] records) implements ResidentPositionalRecordSource {

        @Override
        public boolean hasPositions() {
            return this.records.length > 0;
        }

        @Override
        public int positionRecordCount() {
            return this.records.length;
        }

        @Override
        public int positionValueCount() {
            int count = 0;
            for (final int[] record : this.records) {
                count += record.length;
            }
            return count;
        }

        @Override
        public int positionCountAt(final int recordIndex) {
            return this.records[recordIndex].length;
        }

        @Override
        public int positionAt(final int recordIndex, final int positionIndex) {
            return this.records[recordIndex][positionIndex];
        }
    }

    private static final class HugeDeletedLiveDocs implements LiveDocsView {

        @Override
        public boolean isLive(final int localDocId) {
            return false;
        }

        @Override
        public int maxDoc() {
            return Integer.MAX_VALUE;
        }

        @Override
        public int liveCount() {
            return 0;
        }
    }

    private static final class CountingHitSink implements ResidentLiveDocsHitSink {

        private final int[] localDocIds;
        private final int[] frequencies;
        private int count;

        private CountingHitSink(final int[] localDocIds, final int[] frequencies) {
            this.localDocIds = localDocIds;
            this.frequencies = frequencies;
        }

        @Override
        public void acceptLiveHit(final long barrelId, final int localDocId, final int frequency) {
            assertEquals(11L, barrelId);
            this.localDocIds[this.count] = localDocId;
            this.frequencies[this.count] = frequency;
            this.count++;
        }

        private int count() {
            return this.count;
        }
    }
}
