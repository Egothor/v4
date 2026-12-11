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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.query.PhraseProximityOptions;
import org.egothor.kernel.query.execution.PhraseProximityVerificationStatus;
import org.egothor.kernel.query.execution.ExecutionPositionWindow;
import org.egothor.kernel.query.execution.ExecutionPositionStatus;
import org.egothor.kernel.query.execution.ExecutionPositionCursor;
import org.egothor.kernel.query.execution.PhraseProximityVerifier;
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.ResidentLiveDocsRepresentationPolicy;
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentExecutionPositionAccess;
import org.egothor.kernel.resident.internal.posting.ResidentDeltaPack7CodecV0;
import org.egothor.kernel.resident.internal.posting.ResidentExternalPositionRecordReader;
import org.egothor.kernel.resident.internal.posting.ResidentPositionWindow;
import org.egothor.kernel.resident.internal.posting.ResidentPositionWindowCursor;
import org.egothor.kernel.resident.internal.posting.ResidentPositionalRecordSource;
import org.egothor.kernel.resident.internal.posting.ResidentTrustedPositionReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentPositionsArtifactTest {

    private static final long BARREL_ID = 7L;
    private static final long BARREL_GENERATION = 3L;
    private static final long OWNER_LENGTH = 4096L;
    private static final long OWNER_CHECKSUM = 0x1234_5678L;

    private static final int MAGIC_OFFSET = 0;
    private static final int MAJOR_VERSION_OFFSET = 4;
    private static final int BYTE_ORDER_OFFSET = 12;
    private static final int HEADER_LENGTH_OFFSET = 16;
    private static final int ARTIFACT_ID_OFFSET = 20;
    private static final int LAYOUT_ID_OFFSET = 24;
    private static final int POSITIONS_VERSION_OFFSET = 28;
    private static final int HEADER_CHECKSUM_KIND_OFFSET = 32;
    private static final int HEADER_RESERVED_INT_OFFSET = 36;
    private static final int FILE_LENGTH_OFFSET = 40;
    private static final int OWNER_ID_OFFSET = 48;
    private static final int OWNER_GENERATION_OFFSET = 56;
    private static final int OWNER_LENGTH_OFFSET = 64;
    private static final int OWNER_CHECKSUM_OFFSET = 72;
    private static final int RECORD_COUNT_OFFSET = 80;
    private static final int POSITION_VALUE_COUNT_OFFSET = 88;
    private static final int PAYLOAD_OFFSET_OFFSET = 96;
    private static final int PAYLOAD_LENGTH_OFFSET = 104;
    private static final int FOOTER_OFFSET_OFFSET = 112;
    private static final int RESERVED_OFFSET = 120;
    private static final int FOOTER_MAGIC_OFFSET = 0;
    private static final int FOOTER_CHECKSUM_KIND_OFFSET = 4;
    private static final int FOOTER_COVERAGE_START_OFFSET = 8;
    private static final int FOOTER_COVERAGE_LENGTH_OFFSET = 16;
    private static final int FOOTER_CHECKSUM_OFFSET = 24;

    @TempDir
    private Path tempDir;

    @Test
    void perfP13SeeksBudgetedRamPositions() throws IOException {
        final int positions = 100_000;
        final ResidentEncodedPostingIndex index = ResidentPersistentG5PrimaryPositionReferenceTest.positionalIndex(
                2L * positions + 2,
                ResidentPersistentG5PrimaryPositionReferenceTest.document("near", "alpha beta " + "alpha ".repeat(positions - 1)),
                ResidentPersistentG5PrimaryPositionReferenceTest.document("far", "alpha ".repeat(positions) + "beta"));
        final long[] highs = {10, 10};
        final long[] lows = {10, 20};
        try (ResidentExecutionPositionAccess access = new ResidentExecutionPositionAccess(0, index, null)) {
            for (int doc = 0; doc < 2; doc++) {
                final PhraseProximityVerifier oracle = new PhraseProximityVerifier(access, seekOptions(positions + 1), 1);
                assertEquals(PhraseProximityVerificationStatus.MATCH, oracle.countPhraseMatches(0, 1, highs, lows, 2, doc));
                assertEquals(1, oracle.matchCount(0));
                final int reads = oracle.decodedPositions();
                System.out.println("doc=" + doc + " inspected=" + reads);
                assertTrue(reads <= 2 * Integer.SIZE);
                for (int budget = reads - 1; budget <= reads; budget++) {
                    final PhraseProximityVerifier bounded = new PhraseProximityVerifier(access, seekOptions(budget), 1);
                    assertEquals(budget == reads ? PhraseProximityVerificationStatus.MATCH
                                    : PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED,
                            bounded.countPhraseMatches(0, 1, highs, lows, 2, doc));
                    assertEquals(budget, bounded.decodedPositions());
                }
            }
            final ExecutionPositionCursor cursor = access.openCursor();
            assertEquals(ExecutionPositionStatus.SUCCESS, cursor.reset(0, 1, 10, 10, 1, -3, positions));
            final ExecutionPositionWindow window = new ExecutionPositionWindow(new int[7]);
            int ordinal = 0;
            int reads = 0;
            while (ordinal < positions) {
                final int target = Math.min(positions - 1, ordinal + (ordinal % 257));
                final int size = cursor.advanceWithinBudget(target - 3, window, positions - reads);
                assertEquals(Math.min(7, positions - target), size);
                for (int j = 0; j < size; j++) {
                    assertEquals(target + j, window.positions()[j]);
                }
                assertTrue(window.decodedPositionCount() >= reads);
                reads = window.decodedPositionCount();
                ordinal = target + size;
            }
            assertTrue(window.exhausted());
            assertEquals(0, cursor.fillNext(window));
        }
        final ResidentEncodedPostingIndex small = ResidentPersistentG5PrimaryPositionReferenceTest.positionalIndex(
                ResidentPersistentG5PrimaryPositionReferenceTest.document("small", "alpha alpha alpha alpha beta"));
        final ResidentPersistentResourceBounds bounds = ResidentPersistentResourceBounds.defaults();
        for (final ResidentG5PositionProfile profile : java.util.List.of(ResidentG5PositionProfile.defaults(),
                ResidentG5PositionProfile.externalOnly())) {
            final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                    ResidentPersistentBarrelWriter.stageAndReadReference(this.tempDir, BARREL_ID, BARREL_GENERATION, small,
                            ResidentManifestPublicationPolicy.DEFAULT_ROBUST, bounds, ResidentG5DocIdCodecProfile.defaults(),
                            ResidentSkipDirectoryProfile.disabled(), profile, ResidentPersistentPublicationFaultHook.NO_OP);
            try {
                final ResidentEncodedPostingIndex reopened = ResidentPersistentBarrelReader.read(
                        staged.stagedFile(), bounds).postingIndex();
                final ResidentPersistentPositionRecordReaderFactory factory = staged.stagedPositionsFile() == null ? null
                        : new ResidentPersistentPositionRecordReaderFactory(ResidentPersistentPositionsArtifact.read(
                                staged.stagedPositionsFile(), staged.fileReference(), bounds), bounds);
                try (ResidentExecutionPositionAccess access = new ResidentExecutionPositionAccess(0, reopened, factory)) {
                    final ExecutionPositionCursor cursor = access.openCursor();
                    assertEquals(ExecutionPositionStatus.SUCCESS, cursor.reset(0, 1, 10, 10, 0, 0, 4));
                    assertFalse(cursor.supportsBudgetedSeek());
                    final ExecutionPositionWindow window = new ExecutionPositionWindow(new int[1]);
                    assertEquals(1, cursor.advanceTo(3, window));
                    assertEquals(3, window.positions()[0]);
                    assertEquals(4, window.decodedPositionCount());
                }
            } finally {
                staged.discard();
            }
        }
    }

    private static PhraseProximityOptions seekOptions(final int budget) {
        return new PhraseProximityOptions(16, 64, 16, budget, 8, 256, 64, 1);
    }

    @Test
    void perfP11KeepsClauseLocalEvidence() throws IOException {
        final org.egothor.kernel.api.indexing.DocumentInput[] docs =
                new org.egothor.kernel.api.indexing.DocumentInput[4096];
        Arrays.setAll(docs, i -> ResidentPersistentG5PrimaryPositionReferenceTest.document("doc-" + i,
                "beta alpha alpha"));
        final ResidentEncodedPostingIndex index = ResidentPersistentG5PrimaryPositionReferenceTest.positionalIndex(docs);
        final ResidentPersistentResourceBounds bounds = ResidentPersistentResourceBounds.defaults();
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                ResidentPersistentBarrelWriter.stageAndReadReference(this.tempDir, BARREL_ID, BARREL_GENERATION, index,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST, bounds, ResidentG5DocIdCodecProfile.defaults(),
                        ResidentSkipDirectoryProfile.disabled(), ResidentG5PositionProfile.externalOnly(),
                        ResidentPersistentPublicationFaultHook.NO_OP);
        try {
            final ResidentPersistentPositionRecordReaderFactory factory = new ResidentPersistentPositionRecordReaderFactory(
                    ResidentPersistentPositionsArtifact.read(staged.stagedPositionsFile(), staged.fileReference(), bounds),
                    bounds);
            final ResidentEncodedPostingIndex reopened = ResidentPersistentBarrelReader.readCompact(
                    staged.stagedFile(), staged.fileReference(), bounds).postingIndex();
            final long[] highs = {10, 10};
            final long[][] lows = {{10, 10}, {20, 10}};
            for (final int count : new int[] {16, 128}) {
                for (final int mask : new int[] {1, 2, 3}) {
                    try (ResidentExecutionPositionAccess access = new ResidentExecutionPositionAccess(0, reopened, factory)) {
                        final PhraseProximityVerifier verifier = new PhraseProximityVerifier(access,
                                PhraseProximityOptions.defaults().withPositionWindowSize(8), 2);
                        for (int doc = 0; doc < count; doc++) {
                            for (int clause = 0; clause < 2; clause++) {
                                if ((mask & (1 << clause)) != 0) {
                                    assertEquals(PhraseProximityVerificationStatus.MATCH,
                                            verifier.countPhraseMatches(clause, 1, highs, lows[clause], 2, doc));
                                    assertEquals(1, verifier.matchCount(clause));
                                }
                            }
                        }
                        assertEquals(count, verifier.verifiedCandidates());
                    }
                }
            }
        } finally {
            staged.discard();
        }
    }

    @Test
    void perfP26ReusesExternalWindowStorage() throws IOException {
        final org.egothor.kernel.api.indexing.DocumentInput[] docs =
                new org.egothor.kernel.api.indexing.DocumentInput[256];
        Arrays.setAll(docs, i -> ResidentPersistentG5PrimaryPositionReferenceTest.document("doc-" + i,
                "alpha pad alpha pad beta"));
        final ResidentEncodedPostingIndex index = ResidentPersistentG5PrimaryPositionReferenceTest.positionalIndex(docs);
        final ResidentPersistentResourceBounds bounds = positionsBounds(100_000, 1024, 4096, 100_000, 16, 100, 8);
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                ResidentPersistentBarrelWriter.stageAndReadReference(this.tempDir, BARREL_ID, BARREL_GENERATION, index,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST, bounds, ResidentG5DocIdCodecProfile.defaults(),
                        ResidentSkipDirectoryProfile.disabled(), ResidentG5PositionProfile.externalOnly(),
                        ResidentPersistentPublicationFaultHook.NO_OP);
        try {
            final ResidentPersistentPositionRecordReaderFactory factory = new ResidentPersistentPositionRecordReaderFactory(
                    ResidentPersistentPositionsArtifact.read(staged.stagedPositionsFile(), staged.fileReference(), bounds),
                    bounds);
            final ResidentEncodedPostingIndex reopened = ResidentPersistentBarrelReader.read(
                    staged.stagedFile(), bounds).postingIndex();
            for (final int count : new int[] {1, 32, 256}) {
                try (ResidentExecutionPositionAccess access = new ResidentExecutionPositionAccess(0, reopened, factory)) {
                    final PhraseProximityVerifier verifier = new PhraseProximityVerifier(access,
                            PhraseProximityOptions.defaults().withPositionWindowSize(8), 1);
                    final long[] highs = {10, 10};
                    final long[] lows = {10, 20};
                    for (int doc = 0; doc < count; doc++) {
                        assertEquals(PhraseProximityVerificationStatus.NO_MATCH,
                                verifier.verifyPhrase(0, 1, highs, lows, 2, doc));
                    }
                    assertEquals(count, verifier.verifiedCandidates());
                    final ExecutionPositionCursor cursor = access.openCursor();
                    cursor.reset(0, 1, 10, 10, 0, 0, 2);
                    final int[] first = {-1};
                    final int[] next = {-1, -1};
                    assertEquals(1, cursor.fillNext(new ExecutionPositionWindow(first)));
                    first[0] = 123;
                    assertEquals(1, cursor.fillNext(new ExecutionPositionWindow(next)));
                    assertArrayEquals(new int[] {2, -1}, next);
                    assertEquals(123, first[0]);
                    final ExecutionPositionWindow oversized = new ExecutionPositionWindow(new int[9]);
                    cursor.reset(0, 1, 10, 20, 1, 0, 1);
                    assertEquals(0, cursor.fillNext(oversized));
                    assertEquals(0, oversized.decodedPositionCount());
                    assertEquals(ExecutionPositionStatus.MALFORMED_ACCESSED_RECORD, cursor.status());
                    cursor.reset(0, 1, 10, 10, 1, 0, 2);
                    assertEquals(1, cursor.fillNext(new ExecutionPositionWindow(first)));
                    assertEquals(0, cursor.fillNext(oversized));
                    assertEquals(1, oversized.decodedPositionCount());
                    cursor.reset(0, 1, 10, 10, 2, 0, 2);
                    assertEquals(2, cursor.fillNext(new ExecutionPositionWindow(next)));
                    assertArrayEquals(new int[] {0, 2}, next);
                }
            }
        } finally {
            staged.discard();
        }
    }

    @Test
    void reviewF0015AdjacentAndDistantPositionRecordsRetainBoundaries() throws IOException {
        final int[][] records = new int[5000][1];
        for (int index = 0; index < records.length; index++) {
            records[index][0] = index;
        }
        final ResidentPersistentPositionsArtifact.WriteResult artifact = write(new RecordSource(records));
        try (ResidentExternalPositionRecordReader reader = artifact.descriptor().openRandomAccessReader(
                ResidentPersistentResourceBounds.defaults())) {
            final ResidentPositionWindowCursor cursor = reader.openWindowCursor();
            final ResidentPositionWindow window = new ResidentPositionWindow(new int[1]);
            for (final int record : new int[] {0, 1, 2, 4999, 1}) {
                cursor.reset(new ResidentTrustedPositionReference().resetFromPrimary(
                        artifact.positionReferences().recordOffsetAt(record), 1), 0);
                assertEquals(1, cursor.fillNext(window));
                assertEquals(record, window.rawPositionAt(0));
                assertEquals(0, cursor.fillNext(window));
            }
            assertThrows(CorruptBarrelException.class, () -> cursor.reset(
                    new ResidentTrustedPositionReference().resetFromPrimary(
                            artifact.positionReferences().recordOffsetAt(4999), 2), 0));
            try (java.nio.channels.FileChannel truncated = java.nio.channels.FileChannel.open(
                    positionsPath(), java.nio.file.StandardOpenOption.WRITE)) {
                truncated.truncate(0L);
            }
            final int far = artifact.positionReferences().recordOffsetAt(4500);
            final ResidentTrustedPositionReference reference = new ResidentTrustedPositionReference();
            assertThrows(CorruptBarrelException.class, () -> cursor.reset(reference.resetFromPrimary(far, 1), 0));
            assertThrows(CorruptBarrelException.class, () -> cursor.reset(reference.resetFromPrimary(far - 3, 1), 0));
        }
    }

    @Test
    void reviewF0016FailedRefillPublishesOnlyActualDecodedCount() throws IOException {
        final byte[] bytes = rawPayload(packValues(3, 10, 0, 1), 1L, 3);
        final ResidentPersistentPositionsArtifact.Descriptor descriptor = structuralDescriptor(bytes);
        final ResidentPositionWindow window = new ResidentPositionWindow(new int[8]);
        window.replaceState(8, 0, 8, 8, true);
        try (ResidentExternalPositionRecordReader reader =
                descriptor.openRandomAccessReader(ResidentPersistentResourceBounds.defaults())) {
            final ResidentPositionWindowCursor cursor = reader.openWindowCursor();
            cursor.reset(new ResidentTrustedPositionReference().resetFromPrimary(
                    ResidentPersistentPositionsArtifact.HEADER_BYTES, 3), 0);
            assertThrows(CorruptBarrelException.class, () -> cursor.fillNext(window));
            assertEquals(0, window.count());
            assertEquals(1, window.decodedPositionCount());
        }
    }

    @Test
    void reviewF0016ChargesRamAndReopenedExternalPositionsAtDecodeTime() throws IOException {
        final ResidentEncodedPostingIndex index = ResidentPersistentG5PrimaryPositionReferenceTest.positionalIndex(
                ResidentPersistentG5PrimaryPositionReferenceTest.document("doc",
                        "pad ".repeat(10) + "alpha beta ".repeat(8)));
        final ResidentPersistentResourceBounds bounds = ResidentPersistentResourceBounds.defaults();
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                ResidentPersistentBarrelWriter.stageAndReadReference(this.tempDir, BARREL_ID, BARREL_GENERATION, index,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST, bounds, ResidentG5DocIdCodecProfile.defaults(),
                        ResidentSkipDirectoryProfile.disabled(), ResidentG5PositionProfile.externalOnly(),
                        ResidentPersistentPublicationFaultHook.NO_OP);
        try {
            final ResidentPersistentPositionRecordReaderFactory factory = new ResidentPersistentPositionRecordReaderFactory(
                    ResidentPersistentPositionsArtifact.read(staged.stagedPositionsFile(), staged.fileReference(), bounds),
                    bounds);
            final ResidentEncodedPostingIndex reopened = ResidentPersistentBarrelReader.read(
                    staged.stagedFile(), bounds).postingIndex();
            for (final boolean persistent : new boolean[] {false, true}) {
                try (ResidentExecutionPositionAccess access = new ResidentExecutionPositionAccess(0,
                        persistent ? reopened : index, persistent ? factory : null)) {
                    final PhraseProximityOptions options = new PhraseProximityOptions(16, 64, 16, 4, 8, 256, 64, 1);
                    final long[] highs = {10, 10};
                    final long[] lows = {10, 20};
                    final PhraseProximityVerifier exists = new PhraseProximityVerifier(access, options, 1);
                    assertEquals(PhraseProximityVerificationStatus.MATCH, exists.verifyPhrase(0, 1, highs, lows, 2, 0));
                    assertEquals(2, exists.decodedPositions());
                    final PhraseProximityVerifier count = new PhraseProximityVerifier(access, options, 1);
                    assertEquals(PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED,
                            count.countPhraseMatches(0, 1, highs, lows, 2, 0));
                    assertEquals(4, count.decodedPositions());
                }
            }
        } finally {
            staged.discard();
        }
    }

    @Test
    void roundTripSingleMultiMultipleAndPack7BoundaryRecords() throws IOException {
        final RecordSource source = new RecordSource(new int[][] {
                new int[] {4},
                new int[] {4, 9, 10},
                new int[] {0, 127, 128, 16_384}
        });

        final ResidentPersistentPositionsArtifact.WriteResult result = write(source);

        assertTrue(result.required());
        assertNotNull(result.reference());
        assertEquals(3L, result.descriptor().recordCount());
        assertEquals(8L, result.descriptor().positionValueCount());
        assertEquals(Files.size(result.path()), result.reference().fileLength());
        assertEquals(ResidentPersistentIo.crc32c(result.path()), result.reference().checksumCrc32c());
        assertFalse(result.descriptor().verifyChecksumOnCursorOpen());
        assertDecodedRecords(result.descriptor(), source.records);
        final ResidentPersistentPositionsArtifact.Descriptor read =
                ResidentPersistentPositionsArtifact.readReferenced(
                        result.path(),
                        result.reference(),
                        owner(),
                        ResidentPersistentResourceBounds.defaults());
        assertEquals(result.descriptor().checksumCrc32c(), read.checksumCrc32c());
        assertTrue(read.verifyChecksumOnCursorOpen());
    }

    @Test
    void emptyEvidenceDoesNotCreateRequiredPositionsArtifact() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[0][]));

        assertFalse(result.required());
        assertFalse(Files.exists(result.path()));
    }

    @Test
    void structuralDescriptorDoesNotScanPayloadOrRequireFreshChecksum() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {1},
                new int[] {3, 8}
        }));
        final byte[] bytes = Files.readAllBytes(result.path());
        bytes[ResidentPersistentPositionsArtifact.HEADER_BYTES] ^= 0x01;
        Files.write(result.path(), bytes);

        final ResidentPersistentPositionsArtifact.Descriptor structural =
                ResidentPersistentPositionsArtifact.readStructuralReferenced(
                        result.path(),
                        result.reference(),
                        owner(),
                        ResidentPersistentResourceBounds.defaults());

        assertEquals(result.descriptor().recordCount(), structural.recordCount());
        final int[] scratch = new int[4];
        try (ResidentPersistentPositionsArtifact.ResidentPersistentPositionsCursor cursor =
                structural.openCursor(ResidentPersistentResourceBounds.defaults())) {
            assertThrows(CorruptBarrelException.class, () -> cursor.next(scratch));
        }
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentPositionsArtifact.readReferenced(
                result.path(),
                result.reference(),
                owner(),
                ResidentPersistentResourceBounds.defaults()));
    }

    @Test
    void structuralDescriptorRejectsHeaderFooterOwnerAndBoundsMatrix() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {1, 3}
        }));
        final byte[] valid = Files.readAllBytes(result.path());

        assertStructuralRejected(mutated(valid, MAGIC_OFFSET, 0x1111_2222, false), result.reference());
        assertStructuralRejected(mutated(valid, MAJOR_VERSION_OFFSET, ResidentPersistentFormat.MAJOR_VERSION + 1,
                false), result.reference());
        assertStructuralRejected(mutated(valid, BYTE_ORDER_OFFSET, 0x4245_3030, false), result.reference());
        assertStructuralRejected(mutated(valid, HEADER_LENGTH_OFFSET, ResidentPersistentPositionsArtifact.HEADER_BYTES
                + 1, false), result.reference());
        assertStructuralRejected(mutated(valid, ARTIFACT_ID_OFFSET,
                ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID + 1, false), result.reference());
        assertStructuralRejected(mutated(valid, LAYOUT_ID_OFFSET,
                ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID + 1, false), result.reference());
        assertStructuralRejected(mutated(valid, POSITIONS_VERSION_OFFSET,
                ResidentPersistentFormat.G5_POSITIONS_VERSION + 1, false), result.reference());
        assertStructuralRejected(mutated(valid, HEADER_CHECKSUM_KIND_OFFSET, 99, false), result.reference());
        assertStructuralRejected(mutated(valid, HEADER_RESERVED_INT_OFFSET, 1, false), result.reference());
        assertStructuralRejected(mutated(valid, FILE_LENGTH_OFFSET, valid.length + 1L, false), result.reference());
        assertStructuralRejected(mutated(valid, OWNER_ID_OFFSET, BARREL_ID + 1L, false), result.reference());
        assertStructuralRejected(mutated(valid, OWNER_GENERATION_OFFSET, BARREL_GENERATION + 1L, false),
                result.reference());
        assertStructuralRejected(mutated(valid, OWNER_LENGTH_OFFSET, OWNER_LENGTH + 1L, false), result.reference());
        assertStructuralRejected(mutated(valid, OWNER_CHECKSUM_OFFSET, OWNER_CHECKSUM + 1L, false),
                result.reference());
        assertStructuralRejected(mutated(valid, RECORD_COUNT_OFFSET, 0L, false), result.reference());
        assertStructuralRejected(mutated(valid, POSITION_VALUE_COUNT_OFFSET, 0L, false), result.reference());
        assertStructuralRejected(mutated(valid, PAYLOAD_OFFSET_OFFSET,
                ResidentPersistentPositionsArtifact.HEADER_BYTES - 1L, false), result.reference());
        assertStructuralRejected(mutated(valid, PAYLOAD_LENGTH_OFFSET, valid.length, false), result.reference());
        assertStructuralRejected(mutated(valid, FOOTER_OFFSET_OFFSET,
                ResidentPersistentPositionsArtifact.HEADER_BYTES - 1L, false), result.reference());
        assertStructuralRejected(mutated(valid, RESERVED_OFFSET, 1L, false), result.reference());

        assertStructuralRejected(mutatedAt(valid, footerOffset(valid) + FOOTER_MAGIC_OFFSET, 0x1111_2222),
                result.reference());
        assertStructuralRejected(mutatedAt(valid, footerOffset(valid) + FOOTER_CHECKSUM_KIND_OFFSET, 99),
                result.reference());
        assertStructuralRejected(mutatedAt(valid, footerOffset(valid) + FOOTER_COVERAGE_START_OFFSET, 1L),
                result.reference());
        assertStructuralRejected(mutatedAt(valid, footerOffset(valid) + FOOTER_COVERAGE_LENGTH_OFFSET, 1L),
                result.reference());
        assertStructuralRejected(mutatedAt(valid, footerOffset(valid) + FOOTER_CHECKSUM_OFFSET, -1L),
                result.reference());

        Files.write(result.path(), valid);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentPositionsArtifact.readStructuralReferenced(
                result.path(),
                result.reference(),
                owner(BARREL_ID + 1L, BARREL_GENERATION, OWNER_LENGTH, OWNER_CHECKSUM),
                ResidentPersistentResourceBounds.defaults()));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentPositionsArtifact.readStructuralReferenced(
                result.path(),
                reference(valid.length + 1L, ResidentPersistentIo.crc32c(valid)),
                owner(),
                ResidentPersistentResourceBounds.defaults()));
    }

    @Test
    void structuralDescriptorRejectsDeclaredCountsAndBytesAboveResourceBounds() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {1, 3}
        }));
        final ResidentPersistentResourceBounds tight = positionsBounds(1024L, 1, 1L, 4L, 16, 32, 16);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentPositionsArtifact.readStructuralReferenced(
                result.path(),
                result.reference(),
                owner(),
                tight));
    }

    @Test
    void onDemandAccessDecodesValidRecordsAndRejectsInvalidArguments() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {4},
                new int[] {7, 9, 12}
        }));
        final int[] scratch = new int[4];

        try (ResidentExternalPositionRecordReader reader =
                result.descriptor().openRandomAccessReader(ResidentPersistentResourceBounds.defaults())) {
            assertEquals(1, reader.readPositions(result.positionReferences().recordOffsetAt(0), 1, scratch));
            assertArrayEquals(new int[] {4}, Arrays.copyOf(scratch, 1));
            assertEquals(3, reader.readPositions(result.positionReferences().recordOffsetAt(1), 3, scratch));
            assertArrayEquals(new int[] {7, 9, 12}, Arrays.copyOf(scratch, 3));
            assertThrows(CorruptBarrelException.class, () -> reader.readPositions(
                    ResidentPersistentPositionsArtifact.HEADER_BYTES - 1,
                    1,
                    scratch));
            assertThrows(CorruptBarrelException.class, () -> reader.readPositions(
                    Math.toIntExact(result.descriptor().payloadOffset() + result.descriptor().payloadLength()),
                    1,
                    scratch));
            assertThrows(CorruptBarrelException.class,
                    () -> reader.readPositions(result.positionReferences().recordOffsetAt(1), 2, scratch));
            assertThrows(IllegalArgumentException.class,
                    () -> reader.readPositions(result.positionReferences().recordOffsetAt(1), 3, new int[2]));
        }
    }

    @Test
    void positionWindowReadsSmallRecord() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {2, 5, 9}
        }));
        final ResidentTrustedPositionReference reference = new ResidentTrustedPositionReference()
                .resetFromPrimary(result.positionReferences().recordOffsetAt(0), 3);
        final ResidentPositionWindow window = new ResidentPositionWindow(new int[4]);

        try (ResidentExternalPositionRecordReader reader =
                result.descriptor().openRandomAccessReader(ResidentPersistentResourceBounds.defaults())) {
            final ResidentPositionWindowCursor cursor = reader.openWindowCursor();
            cursor.reset(reference, 0);

            assertEquals(3, cursor.fillNext(window));
            assertArrayEquals(new int[] {2, 5, 9}, Arrays.copyOf(window.positions(), window.count()));
            assertEquals(3, window.totalPositionCount());
            assertEquals(3, window.decodedPositionCount());
            assertTrue(window.exhausted());
            assertEquals(0, cursor.fillNext(window));
        }
    }

    @Test
    void positionWindowReadsLongRecordThroughBoundedReusableWindows() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {1, 3, 6, 10, 15, 21, 28, 36}
        }));
        final ResidentTrustedPositionReference reference = new ResidentTrustedPositionReference()
                .resetFromPrimary(result.positionReferences().recordOffsetAt(0), 8);
        final ResidentPositionWindow window = new ResidentPositionWindow(new int[3]);

        try (ResidentExternalPositionRecordReader reader =
                result.descriptor().openRandomAccessReader(ResidentPersistentResourceBounds.defaults())) {
            final ResidentPositionWindowCursor cursor = reader.openWindowCursor();
            cursor.reset(reference, 0);

            assertEquals(3, cursor.fillNext(window));
            assertArrayEquals(new int[] {1, 3, 6}, Arrays.copyOf(window.positions(), window.count()));
            assertFalse(window.exhausted());
            assertEquals(3, cursor.fillNext(window));
            assertArrayEquals(new int[] {10, 15, 21}, Arrays.copyOf(window.positions(), window.count()));
            assertFalse(window.exhausted());
            assertEquals(2, cursor.fillNext(window));
            assertArrayEquals(new int[] {28, 36}, Arrays.copyOf(window.positions(), window.count()));
            assertTrue(window.exhausted());
        }
    }

    @Test
    void positionWindowAdvanceAndShiftExposeSortedTransformedValues() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {2, 6, 10, 14, 18}
        }));
        final ResidentTrustedPositionReference reference = new ResidentTrustedPositionReference()
                .resetFromPrimary(result.positionReferences().recordOffsetAt(0), 5);
        final ResidentPositionWindow window = new ResidentPositionWindow(new int[3]);

        try (ResidentExternalPositionRecordReader reader =
                result.descriptor().openRandomAccessReader(ResidentPersistentResourceBounds.defaults())) {
            final ResidentPositionWindowCursor cursor = reader.openWindowCursor();
            cursor.reset(reference, -1);

            assertEquals(3, cursor.advanceTo(9, window));
            assertEquals(10, window.rawPositionAt(0));
            assertEquals(9, window.transformedPositionAt(0));
            assertEquals(13, window.transformedPositionAt(1));
            assertEquals(17, window.transformedPositionAt(2));
            assertTrue(window.exhausted());
        }
    }

    @Test
    void positionWindowAdvanceRefillsLongRecordThroughBoundedBuffer() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {1, 3, 5, 7, 9, 11, 13, 15, 17}
        }));
        final ResidentTrustedPositionReference reference = new ResidentTrustedPositionReference()
                .resetFromPrimary(result.positionReferences().recordOffsetAt(0), 9);
        final ResidentPositionWindow window = new ResidentPositionWindow(new int[2]);

        try (ResidentExternalPositionRecordReader reader =
                result.descriptor().openRandomAccessReader(ResidentPersistentResourceBounds.defaults())) {
            final ResidentPositionWindowCursor cursor = reader.openWindowCursor();
            cursor.reset(reference, -1);

            assertEquals(2, cursor.advanceTo(6, window));
            assertArrayEquals(new int[] {7, 9}, Arrays.copyOf(window.positions(), window.count()));
            assertEquals(6, window.transformedPositionAt(0));
            assertFalse(window.exhausted());

            assertEquals(2, cursor.advanceTo(12, window));
            assertArrayEquals(new int[] {13, 15}, Arrays.copyOf(window.positions(), window.count()));
            assertEquals(12, window.transformedPositionAt(0));
            assertFalse(window.exhausted());

            assertEquals(1, cursor.advanceTo(16, window));
            assertArrayEquals(new int[] {17}, Arrays.copyOf(window.positions(), window.count()));
            assertEquals(16, window.transformedPositionAt(0));
            assertTrue(window.exhausted());
        }
    }

    @Test
    void positionWindowAdvanceUsesWideShiftComparisonWithoutCorruption() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {1, 2}
        }));
        final ResidentTrustedPositionReference reference = new ResidentTrustedPositionReference()
                .resetFromPrimary(result.positionReferences().recordOffsetAt(0), 2);
        final ResidentPositionWindow window = new ResidentPositionWindow(new int[2]);

        try (ResidentExternalPositionRecordReader reader =
                result.descriptor().openRandomAccessReader(ResidentPersistentResourceBounds.defaults())) {
            final ResidentPositionWindowCursor cursor = reader.openWindowCursor();
            cursor.reset(reference, Integer.MAX_VALUE);

            assertEquals(2, cursor.advanceTo(Integer.MAX_VALUE, window));
            assertEquals(1, window.rawPositionAt(0));
            assertThrows(IllegalStateException.class, () -> window.transformedPositionAt(0));
        }
    }

    @Test
    void independentPositionWindowsOverSameRecordAdvanceSeparately() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {1, 4, 7, 10, 13}
        }));
        final ResidentTrustedPositionReference reference = new ResidentTrustedPositionReference()
                .resetFromPrimary(result.positionReferences().recordOffsetAt(0), 5);
        final ResidentPositionWindow firstSlot = new ResidentPositionWindow(new int[2]);
        final ResidentPositionWindow repeatedSlot = new ResidentPositionWindow(new int[2]);

        try (ResidentExternalPositionRecordReader reader =
                result.descriptor().openRandomAccessReader(ResidentPersistentResourceBounds.defaults())) {
            final ResidentPositionWindowCursor firstCursor = reader.openWindowCursor();
            final ResidentPositionWindowCursor repeatedCursor = reader.openWindowCursor();
            firstCursor.reset(reference, 0);
            repeatedCursor.reset(reference, -2);

            assertEquals(2, firstCursor.fillNext(firstSlot));
            assertArrayEquals(new int[] {1, 4}, Arrays.copyOf(firstSlot.positions(), firstSlot.count()));
            assertEquals(2, repeatedCursor.advanceTo(8, repeatedSlot));
            assertEquals(10, repeatedSlot.rawPositionAt(0));
            assertEquals(8, repeatedSlot.transformedPositionAt(0));
            assertEquals(2, firstCursor.advanceTo(7, firstSlot));
            assertArrayEquals(new int[] {7, 10}, Arrays.copyOf(firstSlot.positions(), firstSlot.count()));
        }
    }

    @Test
    void positionWindowCursorLifetimeIsBoundedByParentReader() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {3}
        }));
        final ResidentTrustedPositionReference reference = new ResidentTrustedPositionReference()
                .resetFromPrimary(result.positionReferences().recordOffsetAt(0), 1);
        final ResidentPositionWindow window = new ResidentPositionWindow(new int[1]);
        final ResidentExternalPositionRecordReader reader =
                result.descriptor().openRandomAccessReader(ResidentPersistentResourceBounds.defaults());
        final ResidentPositionWindowCursor cursor = reader.openWindowCursor();

        reader.close();

        assertThrows(CorruptBarrelException.class, () -> {
            cursor.reset(reference, 0);
            cursor.fillNext(window);
        });
    }

    @Test
    void onDemandAccessRejectsMalformedRequestedRecords() throws IOException {
        assertOnDemandRejected(new byte[] {(byte) 0x80}, 1);
        assertOnDemandRejected(new byte[] {
                (byte) 0x80,
                (byte) 0x80,
                (byte) 0x80,
                (byte) 0x80,
                (byte) 0x08
        }, 1);
        assertOnDemandRejected(new byte[] {(byte) 0x81, 0x00}, 1);
        assertOnDemandRejected(packValues(0), 1);
        assertOnDemandRejected(packValues(1), 1);
        assertOnDemandRejected(packValues(2, 4), 2);
        assertOnDemandRejected(packValues(3, 4, 5), 3);
        assertOnDemandRejected(packValues(2, 4, 0), 2);
        assertOnDemandRejected(packValues(2, Integer.MAX_VALUE, 1), 2);
    }

    @Test
    void positionWindowRejectsMalformedRequestedRecords() throws IOException {
        assertWindowAccessRejected(new byte[] {(byte) 0x80}, 1);
        assertWindowAccessRejected(new byte[] {
                (byte) 0x80,
                (byte) 0x80,
                (byte) 0x80,
                (byte) 0x80,
                (byte) 0x08
        }, 1);
        assertWindowAccessRejected(new byte[] {(byte) 0x81, 0x00}, 1);
        assertWindowAccessRejected(packValues(0), 1);
        assertWindowAccessRejected(packValues(1), 1);
        assertWindowAccessRejected(packValues(2, 4), 2);
        assertWindowAccessRejected(packValues(3, 4, 5), 3);
        assertWindowAccessRejected(packValues(2, 4, 0), 2);
        assertWindowAccessRejected(packValues(2, Integer.MAX_VALUE, 1), 2);
    }

    @Test
    void positionWindowRejectsBoundaryCountAndResourceFailures() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {1, 2}
        }));
        final ResidentTrustedPositionReference boundaryReference = new ResidentTrustedPositionReference()
                .resetFromPrimary(ResidentPersistentPositionsArtifact.HEADER_BYTES - 1, 2);
        final ResidentTrustedPositionReference countMismatch = new ResidentTrustedPositionReference()
                .resetFromPrimary(result.positionReferences().recordOffsetAt(0), 1);
        final ResidentPositionWindow window = new ResidentPositionWindow(new int[2]);

        try (ResidentExternalPositionRecordReader reader =
                result.descriptor().openRandomAccessReader(ResidentPersistentResourceBounds.defaults())) {
            final ResidentPositionWindowCursor cursor = reader.openWindowCursor();
            assertThrows(CorruptBarrelException.class, () -> cursor.reset(boundaryReference, 0));
            assertThrows(CorruptBarrelException.class, () -> cursor.reset(countMismatch, 0));
        }

        final ResidentPersistentResourceBounds tightDecodeBuffer =
                positionsBounds(1024L, 8, 8L, 1024L, 16, 32, 1);
        try (ResidentExternalPositionRecordReader reader =
                result.descriptor().openRandomAccessReader(tightDecodeBuffer)) {
            final ResidentPositionWindowCursor cursor = reader.openWindowCursor();
            cursor.reset(new ResidentTrustedPositionReference()
                    .resetFromPrimary(result.positionReferences().recordOffsetAt(0), 2), 0);
            assertThrows(CorruptBarrelException.class, () -> cursor.fillNext(window));
        }
    }

    @Test
    void onDemandAccessRejectsPositionResourceLimitsWithoutTruncation() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {1, 2}
        }));
        final ResidentPersistentResourceBounds tightDecodeBuffer =
                positionsBounds(1024L, 8, 8L, 1024L, 16, 32, 1);
        final int[] scratch = new int[2];

        try (ResidentExternalPositionRecordReader reader = result.descriptor().openRandomAccessReader(
                tightDecodeBuffer)) {
            assertThrows(CorruptBarrelException.class,
                    () -> reader.readPositions(result.positionReferences().recordOffsetAt(0), 2, scratch));
        }
    }

    @Test
    void corruptedUnusedRecordDoesNotBreakStructuralReopenOrFirstRecordAccess() throws IOException {
        final byte[] bytes = rawPayload(concat(packValues(1, 4), packValues(2, 8, 0)), 2L, 3L);
        final ResidentPersistentPositionsArtifact.Descriptor structural = structuralDescriptor(bytes);
        final int[] scratch = new int[2];

        try (ResidentExternalPositionRecordReader reader =
                structural.openRandomAccessReader(ResidentPersistentResourceBounds.defaults())) {
            assertEquals(1, reader.readPositions(ResidentPersistentPositionsArtifact.HEADER_BYTES, 1, scratch));
            assertArrayEquals(new int[] {4}, Arrays.copyOf(scratch, 1));
        }
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentPositionsArtifact.readReferenced(
                positionsPath(),
                reference(bytes.length, ResidentPersistentIo.crc32c(bytes)),
                owner(),
                ResidentPersistentResourceBounds.defaults()));
    }

    @Test
    void rejectsWrongOwnerAndBarrelBinding() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {1}
        }));
        final ResidentPersistentBarrelFileReference wrongId = owner(8L, BARREL_GENERATION, OWNER_LENGTH,
                OWNER_CHECKSUM);
        final ResidentPersistentBarrelFileReference wrongGeneration = owner(BARREL_ID, 4L, OWNER_LENGTH,
                OWNER_CHECKSUM);
        final ResidentPersistentBarrelFileReference wrongLength = owner(BARREL_ID, BARREL_GENERATION, OWNER_LENGTH + 1L,
                OWNER_CHECKSUM);
        final ResidentPersistentBarrelFileReference wrongChecksum = owner(BARREL_ID, BARREL_GENERATION, OWNER_LENGTH,
                OWNER_CHECKSUM + 1L);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentPositionsArtifact.read(
                result.path(), wrongId, ResidentPersistentResourceBounds.defaults()));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentPositionsArtifact.read(
                result.path(), wrongGeneration, ResidentPersistentResourceBounds.defaults()));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentPositionsArtifact.read(
                result.path(), wrongLength, ResidentPersistentResourceBounds.defaults()));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentPositionsArtifact.read(
                result.path(), wrongChecksum, ResidentPersistentResourceBounds.defaults()));
    }

    @Test
    void rejectsHeaderFooterChecksumAndReservedCorruption() throws IOException {
        final byte[] valid = validBytes(new int[][] {new int[] {4, 9}});

        assertRejected(mutated(valid, MAGIC_OFFSET, 0x1111_2222, false));
        assertRejected(mutated(valid, MAJOR_VERSION_OFFSET, ResidentPersistentFormat.MAJOR_VERSION + 1, false));
        assertRejected(mutated(valid, BYTE_ORDER_OFFSET, 0x4245_3030, false));
        assertRejected(Arrays.copyOf(valid, ResidentPersistentPositionsArtifact.HEADER_BYTES - 1));
        assertRejected(Arrays.copyOf(valid, valid.length - 1));
        assertRejected(mutated(valid, PAYLOAD_OFFSET_OFFSET, 1L, false));
        assertRejected(mutated(valid, PAYLOAD_LENGTH_OFFSET, 1L, false));
        assertRejected(mutated(valid, RESERVED_OFFSET, 1L, false));
        final byte[] badChecksum = Arrays.copyOf(valid, valid.length);
        badChecksum[ResidentPersistentPositionsArtifact.HEADER_BYTES + 1] ^= 0x01;
        assertRejected(badChecksum);
    }

    @Test
    void rejectsPack7RecordFailures() throws IOException {
        final byte[] countZero = rawPayload(new byte[] {0}, 1L, 0L);
        assertRejectedWithFreshChecksum(countZero);

        final byte[] missingDelta = rawPayload(packValues(3, 4, 5), 1L, 3L);
        assertRejectedWithFreshChecksum(missingDelta);

        final byte[] deltaZero = rawPayload(packValues(2, 4, 0), 1L, 2L);
        assertRejectedWithFreshChecksum(deltaZero);

        final byte[] pack7Overflow = rawPayload(new byte[] {
                (byte) 0x80,
                (byte) 0x80,
                (byte) 0x80,
                (byte) 0x80,
                (byte) 0x08
        }, 1L, 1L);
        assertRejectedWithFreshChecksum(pack7Overflow);

        final byte[] positionOverflow = rawPayload(packValues(2, Integer.MAX_VALUE, 1), 1L, 2L);
        assertRejectedWithFreshChecksum(positionOverflow);

        final byte[] trailing = rawPayload(packValues(1, 4, 0), 1L, 1L);
        assertRejectedWithFreshChecksum(trailing);
    }

    @Test
    void rejectsResourceLimitsBeforeCursorAllocation() throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(new int[][] {
                new int[] {1, 2, 3}
        }));
        final ResidentPersistentResourceBounds tight = new ResidentPersistentResourceBounds(
                1,
                1,
                1,
                1,
                1024L,
                64L,
                1024L,
                1024L,
                1024L,
                1024L,
                1,
                ResidentLiveDocsRepresentationPolicy.defaults());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentPositionsArtifact.read(
                result.path(), owner(), tight));
    }

    private ResidentPersistentPositionsArtifact.WriteResult write(final RecordSource source) throws IOException {
        return ResidentPersistentPositionsArtifact.writeStandalone(
                this.tempDir,
                owner(),
                source,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                ResidentPersistentResourceBounds.defaults());
    }

    private void assertDecodedRecords(
            final ResidentPersistentPositionsArtifact.Descriptor descriptor,
            final int[][] expected) throws IOException {
        final int[] scratch = new int[16];
        try (ResidentPersistentPositionsArtifact.ResidentPersistentPositionsCursor cursor =
                descriptor.openCursor(ResidentPersistentResourceBounds.defaults())) {
            for (final int[] expectedRecord : expected) {
                final int count = cursor.next(scratch);
                assertEquals(expectedRecord.length, count);
                assertArrayEquals(expectedRecord, Arrays.copyOf(scratch, count));
            }
            assertEquals(-1, cursor.next(scratch));
        }
    }

    private void assertRejectedWithFreshChecksum(final byte[] bytes) throws IOException {
        refreshBodyChecksum(bytes);
        assertRejected(bytes);
    }

    private void assertRejected(final byte[] bytes) throws IOException {
        final Path file = positionsPath();
        Files.write(file, bytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentPositionsArtifact.read(
                file,
                owner(),
                ResidentPersistentResourceBounds.defaults()));
    }

    private byte[] validBytes(final int[][] records) throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result = write(new RecordSource(records));
        return Files.readAllBytes(result.path());
    }

    private void assertStructuralRejected(
            final byte[] bytes,
            final ResidentPersistentPositionsFileReference reference) throws IOException {
        Files.write(positionsPath(), bytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentPositionsArtifact.readStructuralReferenced(
                positionsPath(),
                reference,
                owner(),
                ResidentPersistentResourceBounds.defaults()));
    }

    private void assertOnDemandRejected(final byte[] payload, final int expectedPositionCount) throws IOException {
        final byte[] bytes = rawPayload(payload, 1L, expectedPositionCount);
        final ResidentPersistentPositionsArtifact.Descriptor descriptor = structuralDescriptor(bytes);
        final int[] scratch = new int[Math.max(expectedPositionCount, 1)];
        try (ResidentExternalPositionRecordReader reader =
                descriptor.openRandomAccessReader(ResidentPersistentResourceBounds.defaults())) {
            assertThrows(CorruptBarrelException.class, () -> reader.readPositions(
                    ResidentPersistentPositionsArtifact.HEADER_BYTES,
                    expectedPositionCount,
                    scratch));
        }
    }

    private void assertWindowAccessRejected(final byte[] payload, final int expectedPositionCount) throws IOException {
        final byte[] bytes = rawPayload(payload, 1L, expectedPositionCount);
        final ResidentPersistentPositionsArtifact.Descriptor descriptor = structuralDescriptor(bytes);
        final ResidentTrustedPositionReference reference = new ResidentTrustedPositionReference()
                .resetFromPrimary(ResidentPersistentPositionsArtifact.HEADER_BYTES, expectedPositionCount);
        final ResidentPositionWindow window = new ResidentPositionWindow(new int[Math.max(expectedPositionCount, 1)]);
        try (ResidentExternalPositionRecordReader reader =
                descriptor.openRandomAccessReader(ResidentPersistentResourceBounds.defaults())) {
            final ResidentPositionWindowCursor cursor = reader.openWindowCursor();
            assertThrows(CorruptBarrelException.class, () -> {
                cursor.reset(reference, 0);
                cursor.fillNext(window);
            });
        }
    }

    private ResidentPersistentPositionsArtifact.Descriptor structuralDescriptor(final byte[] bytes)
            throws IOException {
        Files.write(positionsPath(), bytes);
        return ResidentPersistentPositionsArtifact.readStructuralReferenced(
                positionsPath(),
                reference(bytes.length, ResidentPersistentIo.crc32c(bytes)),
                owner(),
                ResidentPersistentResourceBounds.defaults());
    }

    private Path positionsPath() {
        return this.tempDir.resolve(ResidentPersistentFormat.positionsFileName(BARREL_ID, BARREL_GENERATION));
    }

    private static byte[] mutated(final byte[] source, final int offset, final int value, final boolean refresh) {
        final byte[] copy = Arrays.copyOf(source, source.length);
        ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN).putInt(offset, value);
        if (refresh) {
            refreshBodyChecksum(copy);
        }
        return copy;
    }

    private static byte[] mutated(final byte[] source, final int offset, final long value, final boolean refresh) {
        final byte[] copy = Arrays.copyOf(source, source.length);
        ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN).putLong(offset, value);
        if (refresh) {
            refreshBodyChecksum(copy);
        }
        return copy;
    }

    private static byte[] mutatedAt(final byte[] source, final long offset, final int value) {
        final byte[] copy = Arrays.copyOf(source, source.length);
        ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN).putInt(Math.toIntExact(offset), value);
        return copy;
    }

    private static byte[] mutatedAt(final byte[] source, final long offset, final long value) {
        final byte[] copy = Arrays.copyOf(source, source.length);
        ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN).putLong(Math.toIntExact(offset), value);
        return copy;
    }

    private static byte[] rawPayload(final byte[] payload, final long recordCount, final long positionValueCount) {
        final long footerOffset = ResidentPersistentPositionsArtifact.HEADER_BYTES + (long) payload.length;
        final long fileLength = footerOffset + ResidentPersistentFormat.FOOTER_LENGTH_BYTES;
        final ByteBuffer body = ByteBuffer
                .allocate(Math.toIntExact(footerOffset))
                .order(ByteOrder.LITTLE_ENDIAN);
        body.putInt(ResidentPersistentFormat.POSITIONS_MAGIC);
        body.putInt(ResidentPersistentFormat.MAJOR_VERSION);
        body.putInt(ResidentPersistentFormat.MINOR_VERSION);
        body.putInt(ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        body.putInt(ResidentPersistentPositionsArtifact.HEADER_BYTES);
        body.putInt(ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID);
        body.putInt(ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID);
        body.putInt(ResidentPersistentFormat.G5_POSITIONS_VERSION);
        body.putInt(ResidentPersistentChecksumKind.CRC32C.code());
        body.putInt(0);
        body.putLong(fileLength);
        body.putLong(BARREL_ID);
        body.putLong(BARREL_GENERATION);
        body.putLong(OWNER_LENGTH);
        body.putLong(OWNER_CHECKSUM);
        body.putLong(recordCount);
        body.putLong(positionValueCount);
        body.putLong(ResidentPersistentPositionsArtifact.HEADER_BYTES);
        body.putLong(payload.length);
        body.putLong(footerOffset);
        body.putLong(0L);
        body.put(payload);
        final long checksum = ResidentPersistentIo.crc32c(body.array());
        final ByteBuffer file = ByteBuffer
                .allocate(Math.toIntExact(fileLength))
                .order(ByteOrder.LITTLE_ENDIAN);
        file.put(body.array());
        file.putInt(ResidentPersistentPositionsArtifact.FOOTER_MAGIC);
        file.putInt(ResidentPersistentChecksumKind.CRC32C.code());
        file.putLong(0L);
        file.putLong(footerOffset);
        file.putLong(checksum);
        return file.array();
    }

    private static byte[] packValues(final int... values) {
        int length = 0;
        for (final int value : values) {
            length += ResidentDeltaPack7CodecV0.encodedLength(value);
        }
        final byte[] payload = new byte[length];
        int offset = 0;
        for (final int value : values) {
            offset = ResidentDeltaPack7CodecV0.writeUnsignedInt(value, payload, offset, payload.length);
        }
        return payload;
    }

    private static byte[] concat(final byte[] first, final byte[] second) {
        final byte[] result = Arrays.copyOf(first, Math.addExact(first.length, second.length));
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }

    private static long footerOffset(final byte[] bytes) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getLong(FOOTER_OFFSET_OFFSET);
    }

    private static void refreshBodyChecksum(final byte[] bytes) {
        final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final long footerOffset = buffer.getLong(FOOTER_OFFSET_OFFSET);
        final byte[] body = Arrays.copyOf(bytes, Math.toIntExact(footerOffset));
        final long checksum = ResidentPersistentIo.crc32c(body);
        buffer.putLong(Math.toIntExact(footerOffset) + FOOTER_CHECKSUM_OFFSET, checksum);
    }

    private static ResidentPersistentPositionsFileReference reference(final long fileLength, final long checksum) {
        return new ResidentPersistentPositionsFileReference(
                ResidentPersistentFormat.positionsFileName(BARREL_ID, BARREL_GENERATION),
                BARREL_ID,
                BARREL_GENERATION,
                fileLength,
                checksum,
                ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID,
                ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID,
                ResidentPersistentFormat.G5_POSITIONS_VERSION,
                OWNER_LENGTH,
                OWNER_CHECKSUM);
    }

    private static ResidentPersistentBarrelFileReference owner() {
        return owner(BARREL_ID, BARREL_GENERATION, OWNER_LENGTH, OWNER_CHECKSUM);
    }

    private static ResidentPersistentBarrelFileReference owner(
            final long barrelId,
            final long barrelGeneration,
            final long fileLength,
            final long checksum) {
        return new ResidentPersistentBarrelFileReference(
                ResidentPersistentFormat.barrelFileName(barrelId, barrelGeneration),
                barrelId,
                barrelGeneration,
                2,
                fileLength,
                checksum,
                ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID,
                ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID);
    }

    private static ResidentPersistentResourceBounds positionsBounds(
            final long maxPositionsFileBytes,
            final int maxPositionRecordCount,
            final long maxPositionValueCount,
            final long maxPositionPayloadBytes,
            final int maxPositionsPerRecord,
            final int maxPositionValue,
            final int maxPositionDecodeBufferValues) {
        return new ResidentPersistentResourceBounds(
                1_000,
                1_000,
                1_000,
                1_000,
                1024L * 1024L,
                1024L * 1024L,
                1024L * 1024L,
                1024L,
                1024L * 1024L,
                1024L * 1024L,
                1_000,
                1024L * 1024L,
                1024,
                1024L * 1024L,
                1024L * 1024L,
                maxPositionsFileBytes,
                maxPositionRecordCount,
                maxPositionValueCount,
                maxPositionPayloadBytes,
                maxPositionsPerRecord,
                maxPositionValue,
                maxPositionDecodeBufferValues,
                1024,
                1024L * 1024L,
                1024L * 1024L,
                1024L * 1024L,
                1024L * 1024L,
                256,
                ResidentLiveDocsRepresentationPolicy.defaults(),
                false);
    }

    private record RecordSource(int[][] records) implements ResidentPositionalRecordSource {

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
                count = Math.addExact(count, record.length);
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

}
