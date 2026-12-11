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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentFieldTermFullHashSidecarTest {

    private static final int HEADER_BYTES = ResidentPersistentFieldTermFullHashSidecar.HEADER_BYTES;
    private static final int RECORD_BYTES = ResidentPersistentFieldTermFullHashSidecar.RECORD_BYTES;
    private static final int FOOTER_BYTES = ResidentPersistentFieldTermFullHashSidecar.FOOTER_BYTES;
    private static final int HEADER_MAJOR_VERSION_OFFSET = 4;
    private static final int HEADER_BYTE_ORDER_OFFSET = 12;
    private static final int HEADER_RECORD_BYTES_OFFSET = 20;
    private static final int HEADER_FOOTER_OFFSET_OFFSET = 32;
    private static final int HEADER_BUCKET_COUNT_OFFSET = 40;
    private static final int HEADER_OCCUPIED_COUNT_OFFSET = 44;
    private static final int HEADER_TERM_COUNT_OFFSET = 48;
    private static final int RECORD_KIND_OFFSET = 0;
    private static final int RECORD_FIELD_ID_OFFSET = 4;
    private static final int RECORD_HASH_HIGH_OFFSET = 8;
    private static final int RECORD_HASH_LOW_OFFSET = 16;
    private static final int RECORD_POSTING_COUNT_OFFSET = 24;
    private static final int RECORD_FIRST_SLICE_OFFSET = 28;
    private static final int RECORD_TERM_INDEX_OFFSET = 44;
    private static final int FOOTER_MAGIC_RELATIVE_OFFSET = 0;
    private static final int FOOTER_CHECKSUM_RELATIVE_OFFSET = 24;
    private static final long POLICY_FINGERPRINT = 44L;
    private static final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding OWNER =
            new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(17L, 23L, 4096L, 0x1234_5678L);

    @TempDir
    private Path tempDir;

    @Test
    void sidecarReferenceUsesDeterministicOwnerName() {
        final ResidentPersistentFieldTermLookupSidecarReference reference =
                ResidentPersistentFieldTermLookupSidecarReference.of(17L, 23L);

        assertEquals(17L, reference.barrelId());
        assertEquals(23L, reference.barrelGeneration());
        assertEquals("field-term-lookup-17-23.gdbftk", reference.fileName());
        assertEquals(reference.fileName(), ResidentPersistentFieldTermLookupSidecarReference.fileName(17L, 23L));
    }

    @Test
    void defaultSelectionPolicyDisablesPartialAndChoosesFullHashRange() {
        final ResidentPersistentFieldTermLookupSelectionPolicy policy =
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT;

        assertEquals(ResidentPersistentFieldTermLookupMode.NONE, policy.modeForTermCount(4_095));
        assertEquals(ResidentPersistentFieldTermLookupMode.NONE, policy.modeForTermCount(4_096));
        assertEquals(ResidentPersistentFieldTermLookupMode.NONE, policy.modeForTermCount(65_535));
        assertEquals(ResidentPersistentFieldTermLookupMode.FULL_HASH, policy.modeForTermCount(65_536));
        assertEquals(ResidentPersistentFieldTermLookupMode.FULL_HASH, policy.modeForTermCount(183_498));
        assertEquals(ResidentPersistentFieldTermLookupMode.FULL_HASH, policy.modeForTermCount(183_499));
        assertEquals(ResidentPersistentFieldTermLookupMode.FULL_HASH, policy.modeForTermCount(1_000_000_000));
    }

    @Test
    void fullHashPolicyCalculatesGeometryFromLoadFactor() {
        final ResidentPersistentFieldTermLookupSelectionPolicy policy =
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT;
        final int bucketCount = policy.fullHashBucketCountForTermCount(65_536);

        assertEquals(93_623, bucketCount);
        assertEquals(ResidentPersistentFieldTermFullHashSidecar.MAXIMUM_PROBE_COUNT,
                policy.fullHashMaximumProbeCount(bucketCount));
        assertEquals(5_992_032L, ResidentPersistentFieldTermFullHashSidecar.fileLengthForBucketCount(bucketCount));
    }

    @Test
    void bucketCountUsesLoadFactorWithoutPowerOfTwoRounding() {
        assertEquals(5, ResidentPersistentFieldTermFullHashSidecar.bucketCountForTermCount(3, 70));
        assertEquals(0, ResidentPersistentFieldTermFullHashSidecar.bucketCountForTermCount(0, 70));
        assertEquals(
                1_428_571_429,
                ResidentPersistentFieldTermFullHashSidecar.bucketCountForTermCount(1_000_000_000, 70));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.bucketCountForTermCount(3, 100));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.bucketCountForTermCount(3, 0));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.bucketCountForTermCount(-1, 70));
    }

    @Test
    void selectionPolicyRejectsOverlappingRanges() {
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentPersistentFieldTermLookupSelectionPolicy(8, 32, 16, 64));
    }

    @Test
    void writesReadsValidatesAndLooksUpSmallSidecar() throws IOException {
        final Path file = this.tempDir.resolve("field-term-lookup-17-23.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.LookupRecord[] records = records();

        ResidentPersistentFieldTermFullHashSidecar.write(file, OWNER, 16, 16, POLICY_FINGERPRINT, records);
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(file, OWNER, POLICY_FINGERPRINT);
                ResidentPersistentFieldTermFullHashSidecar.Descriptor optionalDescriptor =
                        ResidentPersistentFieldTermFullHashSidecar.readIfPresent(file, OWNER, POLICY_FINGERPRINT)) {
            final int alphaBucket = descriptor.lookupBucket(2, 100L, 200L);
            final int betaBucket = descriptor.lookupBucket(3, 101L, 201L);

            assertNotNull(optionalDescriptor);
            assertEquals(16, descriptor.header().bucketCount());
            assertEquals(2, descriptor.header().termCount());
            assertEquals(POLICY_FINGERPRINT, descriptor.header().policyFingerprint());
            assertEquals(2, descriptor.fieldIdAtBucket(alphaBucket));
            assertEquals(100L, descriptor.termHashHighAtBucket(alphaBucket));
            assertEquals(200L, descriptor.termHashLowAtBucket(alphaBucket));
            assertEquals(7, descriptor.postingCountAtBucket(alphaBucket));
            assertEquals(11, descriptor.firstSliceIndexAtBucket(alphaBucket));
            assertEquals(2, descriptor.sliceCountAtBucket(alphaBucket));
            assertEquals(0, descriptor.termIndexAtBucket(alphaBucket));
            assertEquals(1, descriptor.termIndexAtBucket(betaBucket));
            assertEquals(ResidentPersistentFieldTermFullHashSidecar.MISSING_BUCKET,
                    descriptor.lookupBucket(2, 100L, 201L));
        }
    }

    @Test
    void readIfPresentReturnsNullForMissingSidecar() throws IOException {
        assertNull(ResidentPersistentFieldTermFullHashSidecar.readIfPresent(
                this.tempDir.resolve("missing.gdbftk"),
                OWNER,
                POLICY_FINGERPRINT));
    }

    @Test
    void readIfPresentReturnsNullForNonRegularSidecarPath() throws IOException {
        final Path directory = this.tempDir.resolve("field-term-lookup-17-23.gdbftk");
        Files.createDirectory(directory);

        assertNull(ResidentPersistentFieldTermFullHashSidecar.readIfPresent(
                directory,
                OWNER,
                POLICY_FINGERPRINT));
    }

    @Test
    void readIfPresentReturnsNullForSymlinkSidecarPath() throws IOException {
        final Path target = this.tempDir.resolve("target.gdbftk");
        final Path link = this.tempDir.resolve("field-term-lookup-17-23.gdbftk");
        ResidentPersistentFieldTermFullHashSidecar.write(target, OWNER, 16, 16, POLICY_FINGERPRINT, records());
        createSymbolicLinkOrSkip(link, target.getFileName());

        assertNull(ResidentPersistentFieldTermFullHashSidecar.readIfPresent(
                link,
                OWNER,
                POLICY_FINGERPRINT));
    }

    @Test
    void strictReadDoesNotFollowSymlinkSidecarPath() throws IOException {
        final Path target = this.tempDir.resolve("target.gdbftk");
        final Path link = this.tempDir.resolve("field-term-lookup-17-23.gdbftk");
        ResidentPersistentFieldTermFullHashSidecar.write(target, OWNER, 16, 16, POLICY_FINGERPRINT, records());
        createSymbolicLinkOrSkip(link, target.getFileName());

        assertThrows(IOException.class, () -> ResidentPersistentFieldTermFullHashSidecar.read(
                link,
                OWNER,
                POLICY_FINGERPRINT));
    }

    @Test
    void readIfPresentReturnsNullForUnavailableOptionalSidecar() throws IOException {
        final Path file = this.tempDir.resolve("field-term-lookup-17-23.gdbftk");
        ResidentPersistentFieldTermFullHashSidecar.write(file, OWNER, 16, 16, POLICY_FINGERPRINT, records());

        assertNull(ResidentPersistentFieldTermFullHashSidecar.readIfPresent(file, OWNER, POLICY_FINGERPRINT + 1L));
    }

    @Test
    void normalReadIsShallowButDeepValidationRejectsRecordMismatch() throws IOException {
        final Path file = this.tempDir.resolve("shallow-record-mismatch.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(5, new int[] {0, 0, 1});
        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                5,
                5,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
        final byte[] bytes = Files.readAllBytes(file);
        final int bucket;
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.fromBytes(bytes, OWNER, POLICY_FINGERPRINT)) {
            bucket = descriptor.lookupBucket(
                    metadata.fieldId(0),
                    metadata.termHashHigh(0),
                    metadata.termHashLow(0));
        }
        littleEndian(bytes).putInt(HEADER_BYTES + bucket * RECORD_BYTES + RECORD_POSTING_COUNT_OFFSET, 99);
        recomputeFooterChecksum(bytes);
        Files.write(file, bytes);

        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor shallowDescriptor =
                ResidentPersistentFieldTermFullHashSidecar.readIfPresent(file, OWNER, POLICY_FINGERPRINT)) {
            assertNotNull(shallowDescriptor);
        }
        assertThrows(CorruptBarrelException.class, () -> assertValidates(file, metadata));
    }

    @Test
    void shallowReadRejectsTermCountLargerThanBaseBucketCount() throws IOException {
        final Path file = this.tempDir.resolve("invalid-term-count.gdbftk");
        final byte[] bytes = ResidentPersistentFieldTermFullHashSidecar.toBytes(
                OWNER,
                16,
                16,
                POLICY_FINGERPRINT,
                records());
        littleEndian(bytes).putInt(HEADER_OCCUPIED_COUNT_OFFSET, 17);
        littleEndian(bytes).putInt(HEADER_TERM_COUNT_OFFSET, 17);
        Files.write(file, bytes);

        assertNull(ResidentPersistentFieldTermFullHashSidecar.readIfPresent(file, OWNER, POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.read(
                file,
                OWNER,
                POLICY_FINGERPRINT));
    }

    @Test
    void readOpenedChannelClosesFileBackedChannelWhenValidationFails() throws IOException {
        final Path file = this.tempDir.resolve("field-term-lookup-17-23.gdbftk");
        ResidentPersistentFieldTermFullHashSidecar.write(file, OWNER, 16, 16, POLICY_FINGERPRINT, records());
        final CloseTrackingFileChannel channel =
                new CloseTrackingFileChannel(FileChannel.open(file, StandardOpenOption.READ));

        assertThrows(CorruptBarrelException.class, () ->
                ResidentPersistentFieldTermFullHashSidecar.readOpenedChannel(
                        channel,
                        OWNER,
                        POLICY_FINGERPRINT + 1L));

        assertEquals(1, channel.closeCount());
    }

    @Test
    void readOpenedChannelSuppressesCloseFailureOnValidationFailure() throws IOException {
        final Path file = this.tempDir.resolve("field-term-lookup-17-23.gdbftk");
        ResidentPersistentFieldTermFullHashSidecar.write(file, OWNER, 16, 16, POLICY_FINGERPRINT, records());
        final CloseTrackingFileChannel channel =
                new CloseTrackingFileChannel(FileChannel.open(file, StandardOpenOption.READ),
                        new IOException("tracked sidecar close failure"));

        final CorruptBarrelException failure = assertThrows(CorruptBarrelException.class, () ->
                ResidentPersistentFieldTermFullHashSidecar.readOpenedChannel(
                        channel,
                        OWNER,
                        POLICY_FINGERPRINT + 1L));

        assertEquals(1, channel.closeCount());
        assertEquals(1, failure.getSuppressed().length);
        assertEquals(channel.closeFailure(), failure.getSuppressed()[0]);
    }

    @Test
    void deterministicInputProducesDeterministicBytes() {
        final byte[] left = ResidentPersistentFieldTermFullHashSidecar.toBytes(
                OWNER,
                16,
                16,
                POLICY_FINGERPRINT,
                records());
        final byte[] right = ResidentPersistentFieldTermFullHashSidecar.toBytes(
                OWNER,
                16,
                16,
                POLICY_FINGERPRINT,
                records());

        assertArrayEquals(left, right);
    }

    @Test
    void writesSequentialNonPowerOfTwoSidecarDeterministically() throws IOException {
        final Path left = this.tempDir.resolve("left.gdbftk");
        final Path right = this.tempDir.resolve("right.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(5, new int[] {0, 0, 1, 4, 4});

        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                left,
                OWNER,
                5,
                5,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                2);
        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                right,
                OWNER,
                5,
                5,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                2);

        assertArrayEquals(Files.readAllBytes(left), Files.readAllBytes(right));
        assertValidates(left, metadata);
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(left, OWNER, POLICY_FINGERPRINT)) {
            assertEquals(5, descriptor.header().bucketCount());
            assertEquals(6, descriptor.bucketCount());
            for (int termIndex = 0; termIndex < metadata.termCount(); termIndex++) {
                final int bucket = descriptor.lookupBucket(
                        metadata.fieldId(termIndex),
                        metadata.termHashHigh(termIndex),
                        metadata.termHashLow(termIndex));
                assertEquals(termIndex, descriptor.termIndexAtBucket(bucket));
            }
        }
    }

    @Test
    void readUsesFileBackedDescriptorBeyondSmallHeapImageHelperLimit() throws IOException {
        final Path file = this.tempDir.resolve("file-backed-large-fixture.gdbftk");
        final int bucketCount = 20_000;
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(bucketCount, new int[] {19_999});

        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                bucketCount,
                ResidentPersistentFieldTermFullHashSidecar.MAXIMUM_PROBE_COUNT,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);

        assertTrue(Files.size(file) > (1L << 20));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFieldTermFullHashSidecar.toBytes(
                OWNER,
                bucketCount,
                ResidentPersistentFieldTermFullHashSidecar.MAXIMUM_PROBE_COUNT,
                POLICY_FINGERPRINT,
                new ResidentPersistentFieldTermFullHashSidecar.LookupRecord[] {
                        record(
                                metadata.fieldId(0),
                                metadata.termHashHigh(0),
                                metadata.termHashLow(0),
                                metadata.postingCount(0),
                                metadata.firstSliceIndex(0),
                                metadata.sliceCount(0),
                                0)
                }));
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(file, OWNER, POLICY_FINGERPRINT)) {
            final int bucket = descriptor.lookupBucket(
                    metadata.fieldId(0),
                    metadata.termHashHigh(0),
                    metadata.termHashLow(0));

            assertEquals(19_999, bucket);
            assertEquals(0, descriptor.termIndexAtBucket(bucket));
            assertEquals(ResidentPersistentFieldTermFullHashSidecar.MISSING_BUCKET,
                    descriptor.lookupBucket(
                            metadata.fieldId(0),
                            metadata.termHashHigh(0),
                            metadata.termHashLow(0) + 1L));
            assertEquals(0, descriptor.termIndexAtBucket(bucket));
            assertEquals(bucket, descriptor.lookupBucket(
                    metadata.fieldId(0),
                    metadata.termHashHigh(0),
                    metadata.termHashLow(0)));
            assertEquals(Files.size(file), descriptor.persistentBytes());
            assertTrue(descriptor.runtimeBytes() < Files.size(file));
        }
    }

    @Test
    void directHomeRecordHasPriorityOverOlderOverflow() throws IOException {
        final Path file = this.tempDir.resolve("priority.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(5, new int[] {0, 0, 1});

        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                5,
                5,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
        assertValidates(file, metadata);
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(file, OWNER, POLICY_FINGERPRINT)) {
            assertEquals(0, descriptor.termIndexAtBucket(descriptor.lookupBucket(
                    metadata.fieldId(0),
                    metadata.termHashHigh(0),
                    metadata.termHashLow(0))));
            assertEquals(2, descriptor.termIndexAtBucket(1));
            assertEquals(1, descriptor.termIndexAtBucket(2));
        }
    }

    @Test
    void directHomePriorityKeepsCurrentBucketForItsHomeRecord() throws IOException {
        final Path file = this.tempDir.resolve("priority-m10.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(10, new int[] {5, 5, 6});

        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                10,
                10,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
        assertValidates(file, metadata);
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(file, OWNER, POLICY_FINGERPRINT)) {
            assertEquals(0, descriptor.termIndexAtBucket(5));
            assertEquals(2, descriptor.termIndexAtBucket(6));
            assertEquals(1, descriptor.termIndexAtBucket(7));
            assertEquals(6, descriptor.lookupBucket(
                    metadata.fieldId(2),
                    metadata.termHashHigh(2),
                    metadata.termHashLow(2)));
        }
    }

    @Test
    void derivedTailOverflowAppendsTerminalClusterAfterBaseTable() throws IOException {
        final Path file = this.tempDir.resolve("tail.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(5, new int[] {0, 4, 4});

        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                5,
                5,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
        assertValidates(file, metadata);
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(file, OWNER, POLICY_FINGERPRINT)) {
            assertEquals(0, descriptor.termIndexAtBucket(0));
            assertEquals(1, descriptor.termIndexAtBucket(4));
            assertEquals(2, descriptor.termIndexAtBucket(5));
            assertEquals(5, descriptor.header().bucketCount());
            assertEquals(6, descriptor.bucketCount());
        }
    }

    @Test
    void derivedTailOverflowRecordRemainsReachableUntilEndOfBucketRegion() throws IOException {
        final Path file = this.tempDir.resolve("tail-m10.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(10, new int[] {8, 8, 8});

        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                10,
                10,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
        assertValidates(file, metadata);
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(file, OWNER, POLICY_FINGERPRINT)) {
            assertEquals(0, descriptor.termIndexAtBucket(8));
            assertEquals(1, descriptor.termIndexAtBucket(9));
            assertEquals(2, descriptor.termIndexAtBucket(10));
            assertEquals(10, descriptor.lookupBucket(
                    metadata.fieldId(2),
                    metadata.termHashHigh(2),
                    metadata.termHashLow(2)));
            assertEquals(ResidentPersistentFieldTermFullHashSidecar.MISSING_BUCKET,
                    descriptor.lookupBucket(99, 1999L, lowForBucket(99, 1999L, 8, 10)));
            assertEquals(ResidentPersistentFieldTermFullHashSidecar.MISSING_BUCKET,
                    descriptor.lookupBucket(98, 1998L, lowForBucket(98, 1998L, 1, 10)));
        }
    }

    @Test
    void derivedTailCountComesFromBucketRegionLength() throws IOException {
        final Path file = this.tempDir.resolve("tail-derived-count.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(10, new int[] {8, 8, 8});

        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                10,
                10,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
        final byte[] bytes = Files.readAllBytes(file);
        final int baseBucketCount = littleEndian(bytes).getInt(HEADER_BUCKET_COUNT_OFFSET);
        final int physicalBucketCount = (footerOffset(bytes) - HEADER_BYTES) / RECORD_BYTES;

        assertEquals(10, baseBucketCount);
        assertEquals(11, physicalBucketCount);
        assertEquals(1, physicalBucketCount - baseBucketCount);
    }

    @Test
    void arbitraryMiddleOverflowIsPlacedInBaseGapNotTail() throws IOException {
        final Path file = this.tempDir.resolve("middle-overflow.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(10, new int[] {2, 2, 4});

        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                10,
                10,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
        assertValidates(file, metadata);
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(file, OWNER, POLICY_FINGERPRINT)) {
            assertEquals(10, descriptor.bucketCount());
            assertEquals(0, descriptor.termIndexAtBucket(2));
            assertEquals(1, descriptor.termIndexAtBucket(3));
            assertEquals(2, descriptor.termIndexAtBucket(4));
        }
    }

    @Test
    void tailRecordWithEmptyBasePathIsRejected() throws IOException {
        final Path file = this.tempDir.resolve("tail-unreachable.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(10, new int[] {8, 8, 8});
        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                10,
                10,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
        final byte[] bytes = Files.readAllBytes(file);
        final int tailOffset = HEADER_BYTES + 10 * RECORD_BYTES;
        littleEndian(bytes).putInt(tailOffset + RECORD_FIELD_ID_OFFSET, 97);
        littleEndian(bytes).putLong(tailOffset + RECORD_HASH_HIGH_OFFSET, 1997L);
        littleEndian(bytes).putLong(tailOffset + RECORD_HASH_LOW_OFFSET, lowForBucket(97, 1997L, 1, 10));
        recomputeFooterChecksum(bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                bytes,
                OWNER,
                POLICY_FINGERPRINT));
    }

    @Test
    void tailEmptyRecordIsRejected() throws IOException {
        final Path file = this.tempDir.resolve("tail-empty.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(10, new int[] {8, 8, 8});
        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                10,
                10,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
        final byte[] bytes = Files.readAllBytes(file);
        final int tailOffset = HEADER_BYTES + 10 * RECORD_BYTES;
        for (int index = 0; index < RECORD_BYTES; index++) {
            bytes[tailOffset + index] = 0;
        }
        recomputeFooterChecksum(bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                bytes,
                OWNER,
                POLICY_FINGERPRINT));
    }

    @Test
    void tailRecordBeyondProbeBoundIsRejected() throws IOException {
        final Path file = this.tempDir.resolve("tail-probe-bound.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(10, new int[] {8, 8, 8});
        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                10,
                2,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);

        assertThrows(CorruptBarrelException.class, () -> assertValidates(file, metadata));
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(file, OWNER, POLICY_FINGERPRINT)) {
            assertNotNull(descriptor);
        }
    }

    @Test
    void duplicateFieldTermKeysAreRejected() {
        final ResidentPersistentFieldTermFullHashSidecar.LookupRecord alpha = record(
                2,
                100L,
                200L,
                7,
                11,
                2,
                0);
        final ResidentPersistentFieldTermFullHashSidecar.LookupRecord duplicate = record(
                2,
                100L,
                200L,
                9,
                15,
                1,
                1);

        assertThrows(IllegalStateException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.toBytes(
                        OWNER,
                        16,
                        16,
                        POLICY_FINGERPRINT,
                        new ResidentPersistentFieldTermFullHashSidecar.LookupRecord[] {alpha, duplicate}));
    }

    @Test
    void sequentialWriterRejectsDuplicateMetadataKeys() {
        final Path file = this.tempDir.resolve("duplicate-metadata.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                new ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata(
                        new int[] {2, 2},
                        new long[] {100L, 100L},
                        new long[] {200L, 200L},
                        new int[] {1, 1},
                        new int[] {0, 1},
                        new int[] {1, 1},
                        1,
                        2);

        assertThrows(IllegalArgumentException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                        file,
                        OWNER,
                        3,
                        3,
                        POLICY_FINGERPRINT,
                        metadata,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        2));
    }

    @Test
    void sequentialWriterRejectsInvalidMetadataRowsBeforeWriting() {
        final Path file = this.tempDir.resolve("invalid-metadata.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.FieldTermMetadataSource metadata =
                invalidMetadataSource();

        assertThrows(IllegalArgumentException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                        file,
                        OWNER,
                        3,
                        3,
                        POLICY_FINGERPRINT,
                        metadata,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        2));
    }

    @Test
    void invalidLookupRecordInputIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.toBytes(
                        OWNER,
                        16,
                        16,
                        POLICY_FINGERPRINT,
                        new ResidentPersistentFieldTermFullHashSidecar.LookupRecord[] {
                                record(2, 100L, 200L, 0, 11, 2, 0)
                        }));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.toBytes(
                        OWNER,
                        16,
                        16,
                        POLICY_FINGERPRINT,
                        new ResidentPersistentFieldTermFullHashSidecar.LookupRecord[] {
                                record(2, 100L, 200L, 7, Integer.MAX_VALUE, 2, 0)
                        }));
        assertThrows(IllegalStateException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.toBytes(
                        OWNER,
                        16,
                        16,
                        POLICY_FINGERPRINT,
                        new ResidentPersistentFieldTermFullHashSidecar.LookupRecord[] {
                                record(2, 100L, 200L, 7, 11, 2, 0),
                                record(3, 101L, 201L, 9, 13, 3, 0)
                        }));
    }

    @Test
    void wrongOwnerBindingIsRejected() {
        final byte[] bytes = ResidentPersistentFieldTermFullHashSidecar.toBytes(
                OWNER,
                16,
                16,
                POLICY_FINGERPRINT,
                records());

        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                        bytes,
                        new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(18L, 23L, 4096L, 0x1234_5678L),
                        POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                        bytes,
                        new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(17L, 24L, 4096L, 0x1234_5678L),
                        POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                        bytes,
                        new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(17L, 23L, 8192L, 0x1234_5678L),
                        POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                        bytes,
                        new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(17L, 23L, 4096L, 0x1234_5679L),
                        POLICY_FINGERPRINT));
    }

    @Test
    void malformedHeaderAndFooterAreRejected() {
        final byte[] bytes = ResidentPersistentFieldTermFullHashSidecar.toBytes(
                OWNER,
                16,
                16,
                POLICY_FINGERPRINT,
                records());

        assertThrows(CorruptBarrelException.class, () ->
                ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                        corruptInt(bytes, 0, 77, true),
                        OWNER,
                        POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                corruptInt(bytes, HEADER_MAJOR_VERSION_OFFSET, 99, true),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                corruptInt(bytes, HEADER_BYTE_ORDER_OFFSET, 99, true),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                corruptInt(bytes, HEADER_RECORD_BYTES_OFFSET, 32, true),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                corruptInt(bytes, HEADER_BUCKET_COUNT_OFFSET, 17, true),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                corruptInt(bytes, HEADER_BUCKET_COUNT_OFFSET, 1, true),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                corruptInt(bytes, HEADER_TERM_COUNT_OFFSET, 17, true),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                corruptInt(bytes, footerOffset(bytes) + FOOTER_MAGIC_RELATIVE_OFFSET, 77, false),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                flipByte(bytes, HEADER_BYTES + RECORD_FIELD_ID_OFFSET),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                bytes,
                OWNER,
                POLICY_FINGERPRINT + 1L));
    }

    @Test
    void truncatedFilesAreRejected() {
        final byte[] bytes = ResidentPersistentFieldTermFullHashSidecar.toBytes(
                OWNER,
                16,
                16,
                POLICY_FINGERPRINT,
                records());

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                Arrays.copyOf(bytes, HEADER_BYTES - 1),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                Arrays.copyOf(bytes, bytes.length - FOOTER_BYTES),
                OWNER,
                POLICY_FINGERPRINT));
    }

    @Test
    void malformedRecordsAreRejected() {
        final byte[] bytes = ResidentPersistentFieldTermFullHashSidecar.toBytes(
                OWNER,
                16,
                16,
                POLICY_FINGERPRINT,
                records());
        final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.fromBytes(bytes, OWNER, POLICY_FINGERPRINT);
        final int occupiedBucket = descriptor.lookupBucket(2, 100L, 200L);
        final int occupiedOffset = HEADER_BYTES + occupiedBucket * RECORD_BYTES;
        final int emptyOffset = firstEmptyRecordOffset(bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                corruptInt(bytes, occupiedOffset + RECORD_KIND_OFFSET, 2, true),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                corruptInt(bytes, emptyOffset + RECORD_FIELD_ID_OFFSET, 1, true),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                corruptInt(bytes, occupiedOffset + RECORD_POSTING_COUNT_OFFSET, 0, true),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                corruptInt(bytes, occupiedOffset + RECORD_FIRST_SLICE_OFFSET, Integer.MAX_VALUE, true),
                OWNER,
                POLICY_FINGERPRINT));
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                corruptInt(bytes, occupiedOffset + RECORD_TERM_INDEX_OFFSET, 2, true),
                OWNER,
                POLICY_FINGERPRINT));
    }

    @Test
    void allZeroBucketCellIsEmptyAndZeroedOccupiedRecordIsRejected() {
        final byte[] bytes = ResidentPersistentFieldTermFullHashSidecar.toBytes(
                OWNER,
                16,
                16,
                POLICY_FINGERPRINT,
                records());
        final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.fromBytes(bytes, OWNER, POLICY_FINGERPRINT);
        final int occupiedBucket = descriptor.lookupBucket(2, 100L, 200L);
        final int occupiedOffset = HEADER_BYTES + occupiedBucket * RECORD_BYTES;
        final int emptyOffset = firstEmptyRecordOffset(bytes);

        assertEquals(ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_EMPTY,
                littleEndian(bytes).getInt(emptyOffset + RECORD_KIND_OFFSET));
        for (int index = 0; index < RECORD_BYTES; index++) {
            assertEquals(0, bytes[emptyOffset + index]);
        }
        assertEquals(ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_OCCUPIED,
                littleEndian(bytes).getInt(occupiedOffset + RECORD_KIND_OFFSET));

        final byte[] zeroedOccupied = bytes.clone();
        for (int index = 0; index < RECORD_BYTES; index++) {
            zeroedOccupied[occupiedOffset + index] = 0;
        }
        recomputeFooterChecksum(zeroedOccupied);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                zeroedOccupied,
                OWNER,
                POLICY_FINGERPRINT));
    }

    @Test
    void forcedSpillSequentialValidationAcceptsEmptyGapsCollisionsAndWrapAround() throws IOException {
        final Path file = this.tempDir.resolve("spill-validation.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(11, new int[] {0, 0, 5, 10, 10});

        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                11,
                11,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);

        assertValidates(file, metadata);
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(file, OWNER, POLICY_FINGERPRINT)) {
            for (int termIndex = 0; termIndex < metadata.termCount(); termIndex++) {
                final int bucket = descriptor.lookupBucket(
                        metadata.fieldId(termIndex),
                        metadata.termHashHigh(termIndex),
                        metadata.termHashLow(termIndex));
                assertEquals(termIndex, descriptor.termIndexAtBucket(bucket));
            }
        }
    }

    @Test
    void forcedMultiPassSpillConstructionIsDeterministicAndCleansScratch() throws IOException {
        final Path left = this.tempDir.resolve("multi-pass-left.gdbftk");
        final Path right = this.tempDir.resolve("multi-pass-right.gdbftk");
        final int bucketCount = 64;
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(bucketCount, forcedMultiPassBuckets(bucketCount));

        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                left,
                OWNER,
                bucketCount,
                bucketCount,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                right,
                OWNER,
                bucketCount,
                bucketCount,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);

        assertArrayEquals(Files.readAllBytes(left), Files.readAllBytes(right));
        assertNoSidecarScratchDirectories();
        assertValidates(left, metadata);
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(left, OWNER, POLICY_FINGERPRINT)) {
            assertTrue(descriptor.bucketCount() > descriptor.header().bucketCount());
            for (int termIndex = 0; termIndex < metadata.termCount(); termIndex++) {
                final int bucket = descriptor.lookupBucket(
                        metadata.fieldId(termIndex),
                        metadata.termHashHigh(termIndex),
                        metadata.termHashLow(termIndex));
                assertEquals(termIndex, descriptor.termIndexAtBucket(bucket));
            }
        }
    }

    @Test
    void sequentialWriterCleansScratchDirectoryWhenFileOpenFails() throws IOException {
        final Path file = this.tempDir.resolve("open-failure.gdbftk");
        Files.createDirectory(file);
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(3, new int[] {0, 1});

        assertThrows(IOException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                        file,
                        OWNER,
                        3,
                        3,
                        POLICY_FINGERPRINT,
                        metadata,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        1));
        assertNoSidecarScratchDirectories();
    }

    @Test
    void sequentialValidationRejectsZeroedOccupiedRecordAsMissingMetadata() throws IOException {
        final Path file = this.tempDir.resolve("zeroed-validation.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(5, new int[] {0, 0, 1});
        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                5,
                5,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
        final byte[] bytes = Files.readAllBytes(file);
        final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.fromBytes(bytes, OWNER, POLICY_FINGERPRINT);
        final int bucket = descriptor.lookupBucket(
                metadata.fieldId(0),
                metadata.termHashHigh(0),
                metadata.termHashLow(0));
        final int offset = HEADER_BYTES + bucket * RECORD_BYTES;
        for (int index = 0; index < RECORD_BYTES; index++) {
            bytes[offset + index] = 0;
        }
        recomputeFooterChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> assertValidates(file, metadata));
    }

    @Test
    void sequentialValidationRejectsDuplicateTermIndexWithoutSeenBitSet() throws IOException {
        final Path file = this.tempDir.resolve("duplicate-term-index-validation.gdbftk");
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                metadataForBuckets(5, new int[] {0, 0, 1});
        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                file,
                OWNER,
                5,
                5,
                POLICY_FINGERPRINT,
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
        final byte[] bytes = Files.readAllBytes(file);
        final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.fromBytes(bytes, OWNER, POLICY_FINGERPRINT);
        final int bucket = descriptor.lookupBucket(
                metadata.fieldId(0),
                metadata.termHashHigh(0),
                metadata.termHashLow(0));
        littleEndian(bytes).putInt(HEADER_BYTES + bucket * RECORD_BYTES + RECORD_TERM_INDEX_OFFSET, 1);
        recomputeFooterChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> assertValidates(file, metadata));
    }

    @Test
    void probingInvariantViolationIsRejected() {
        final byte[] bytes = ResidentPersistentFieldTermFullHashSidecar.toBytes(
                OWNER,
                16,
                16,
                POLICY_FINGERPRINT,
                records());
        final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.fromBytes(bytes, OWNER, POLICY_FINGERPRINT);
        final int occupiedBucket = descriptor.lookupBucket(2, 100L, 200L);
        final int occupiedOffset = HEADER_BYTES + occupiedBucket * RECORD_BYTES;
        final int emptyOffset = firstEmptyRecordOffset(bytes);
        final byte[] moved = bytes.clone();
        System.arraycopy(moved, occupiedOffset, moved, emptyOffset, RECORD_BYTES);
        for (int index = 0; index < RECORD_BYTES; index++) {
            moved[occupiedOffset + index] = 0;
        }
        recomputeFooterChecksum(moved);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.fromBytes(
                moved,
                OWNER,
                POLICY_FINGERPRINT));
    }

    @Test
    void excessiveProbingDuringBuildIsRejected() {
        final ResidentPersistentFieldTermFullHashSidecar.LookupRecord first = record(2, 100L, 1L, 1, 1, 1, 0);
        final long collidingLow = lowForSameTwoBucketSlot(2, 100L, 1L);
        final ResidentPersistentFieldTermFullHashSidecar.LookupRecord second =
                record(2, 100L, collidingLow, 1, 2, 1, 1);

        assertThrows(IllegalStateException.class, () -> ResidentPersistentFieldTermFullHashSidecar.toBytes(
                OWNER,
                2,
                1,
                POLICY_FINGERPRINT,
                new ResidentPersistentFieldTermFullHashSidecar.LookupRecord[] {first, second}));
    }

    private static ResidentPersistentFieldTermFullHashSidecar.LookupRecord[] records() {
        return new ResidentPersistentFieldTermFullHashSidecar.LookupRecord[] {
                record(2, 100L, 200L, 7, 11, 2, 0),
                record(3, 101L, 201L, 9, 13, 3, 1)
        };
    }

    private static ResidentPersistentFieldTermFullHashSidecar.LookupRecord record(
            final int fieldId,
            final long hashHigh,
            final long hashLow,
            final int postingCount,
            final int firstSliceIndex,
            final int sliceCount,
            final int termIndex) {
        return new ResidentPersistentFieldTermFullHashSidecar.LookupRecord(
                fieldId,
                hashHigh,
                hashLow,
                postingCount,
                firstSliceIndex,
                sliceCount,
                1,
                2,
                termIndex,
                0,
                0);
    }

    private static int firstEmptyRecordOffset(final byte[] bytes) {
        final ByteBuffer buffer = littleEndian(bytes);
        final int bucketCount = buffer.getInt(HEADER_BUCKET_COUNT_OFFSET);
        for (int bucket = 0; bucket < bucketCount; bucket++) {
            final int offset = HEADER_BYTES + bucket * RECORD_BYTES;
            if (buffer.getInt(offset + RECORD_KIND_OFFSET) == ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_EMPTY) {
                return offset;
            }
        }
        throw new AssertionError("test sidecar has no empty bucket");
    }

    private static byte[] corruptInt(
            final byte[] bytes,
            final int offset,
            final int value,
            final boolean recomputeChecksum) {
        final byte[] copy = bytes.clone();
        littleEndian(copy).putInt(offset, value);
        if (recomputeChecksum) {
            recomputeFooterChecksum(copy);
        }
        return copy;
    }

    private static byte[] flipByte(final byte[] bytes, final int offset) {
        final byte[] copy = bytes.clone();
        copy[offset] = (byte) (copy[offset] ^ 0x01);
        return copy;
    }

    private static void recomputeFooterChecksum(final byte[] bytes) {
        final int footerOffset = footerOffset(bytes);
        final byte[] coverage = Arrays.copyOf(bytes, footerOffset);
        final long checksum = ResidentPersistentIo.crc32c(coverage);
        littleEndian(bytes).putLong(footerOffset + FOOTER_CHECKSUM_RELATIVE_OFFSET, checksum);
    }

    private static int footerOffset(final byte[] bytes) {
        return Math.toIntExact(littleEndian(bytes).getLong(HEADER_FOOTER_OFFSET_OFFSET));
    }

    private static int[] forcedMultiPassBuckets(final int bucketCount) {
        final int[] buckets = new int[40];
        for (int index = 0; index < buckets.length - 4; index++) {
            buckets[index] = (index * 7) % (bucketCount - 9);
        }
        for (int index = buckets.length - 4; index < buckets.length; index++) {
            buckets[index] = bucketCount - 1;
        }
        return buckets;
    }

    private static ByteBuffer littleEndian(final byte[] bytes) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    private void assertNoSidecarScratchDirectories() throws IOException {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(this.tempDir)) {
            for (final Path child : stream) {
                assertFalse(child.getFileName().toString().contains(".eta-"));
            }
        }
    }

    private static void assertValidates(
            final Path file,
            final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata)
            throws IOException {
        ResidentPersistentFieldTermFullHashSidecar.validateFileAgainstMetadata(
                file,
                OWNER,
                POLICY_FINGERPRINT,
                metadata);
    }

    private static void createSymbolicLinkOrSkip(final Path link, final Path target) throws IOException {
        try {
            Files.createSymbolicLink(link, target);
        } catch (final UnsupportedOperationException | IOException | SecurityException exception) {
            assumeTrue(false, "symbolic links are not available for this test filesystem");
        }
    }

    private static final class CloseTrackingFileChannel extends FileChannel {

        private final FileChannel delegate;
        private final IOException closeFailure;
        private final AtomicInteger closeCount;

        CloseTrackingFileChannel(final FileChannel delegate) {
            this(delegate, null);
        }

        CloseTrackingFileChannel(final FileChannel delegate, final IOException closeFailure) {
            this.delegate = delegate;
            this.closeFailure = closeFailure;
            this.closeCount = new AtomicInteger();
        }

        @Override
        public int read(final ByteBuffer destination) throws IOException {
            return this.delegate.read(destination);
        }

        @Override
        public long read(final ByteBuffer[] destinations, final int offset, final int length) throws IOException {
            return this.delegate.read(destinations, offset, length);
        }

        @Override
        public int write(final ByteBuffer source) throws IOException {
            return this.delegate.write(source);
        }

        @Override
        public long write(final ByteBuffer[] sources, final int offset, final int length) throws IOException {
            return this.delegate.write(sources, offset, length);
        }

        @Override
        public long position() throws IOException {
            return this.delegate.position();
        }

        @Override
        public FileChannel position(final long newPosition) throws IOException {
            this.delegate.position(newPosition);
            return this;
        }

        @Override
        public long size() throws IOException {
            return this.delegate.size();
        }

        @Override
        public FileChannel truncate(final long size) throws IOException {
            this.delegate.truncate(size);
            return this;
        }

        @Override
        public void force(final boolean metaData) throws IOException {
            this.delegate.force(metaData);
        }

        @Override
        public long transferTo(
                final long position,
                final long count,
                final java.nio.channels.WritableByteChannel target) throws IOException {
            return this.delegate.transferTo(position, count, target);
        }

        @Override
        public long transferFrom(
                final java.nio.channels.ReadableByteChannel source,
                final long position,
                final long count) throws IOException {
            return this.delegate.transferFrom(source, position, count);
        }

        @Override
        public int read(final ByteBuffer destination, final long position) throws IOException {
            return this.delegate.read(destination, position);
        }

        @Override
        public int write(final ByteBuffer source, final long position) throws IOException {
            return this.delegate.write(source, position);
        }

        @Override
        public MappedByteBuffer map(final MapMode mode, final long position, final long size) throws IOException {
            return this.delegate.map(mode, position, size);
        }

        @Override
        public FileLock lock(final long position, final long size, final boolean shared) throws IOException {
            return this.delegate.lock(position, size, shared);
        }

        @Override
        public FileLock tryLock(final long position, final long size, final boolean shared) throws IOException {
            return this.delegate.tryLock(position, size, shared);
        }

        @Override
        protected void implCloseChannel() throws IOException {
            this.closeCount.incrementAndGet();
            IOException failure = this.closeFailure;
            try {
                this.delegate.close();
            } catch (final IOException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
            if (failure != null) {
                throw failure;
            }
        }

        int closeCount() {
            return this.closeCount.get();
        }

        IOException closeFailure() {
            return this.closeFailure;
        }
    }

    private static long lowForSameTwoBucketSlot(final int fieldId, final long hashHigh, final long firstLow) {
        final int targetBucket = testBucketFor(fieldId, hashHigh, firstLow, 2);
        for (long low = firstLow + 1L; low < 512L; low++) {
            if (testBucketFor(fieldId, hashHigh, low, 2) == targetBucket) {
                return low;
            }
        }
        throw new AssertionError("test failed to find a colliding low hash value");
    }

    private static int testBucketFor(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int bucketCount) {
        long value = termHashLow ^ Long.rotateLeft(termHashHigh, 29) ^ ((long) fieldId * 0x9E37_79B9_7F4A_7C15L);
        value ^= value >>> 33;
        value *= 0xff51_afd7_ed55_8ccdL;
        value ^= value >>> 33;
        value *= 0xc4ce_b9fe_1a85_ec53L;
        value ^= value >>> 33;
        return (int) Long.remainderUnsigned(value, (long) bucketCount);
    }

    private static ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadataForBuckets(
            final int bucketCount,
            final int[] desiredBuckets) {
        final int termCount = desiredBuckets.length;
        final int[] fieldIds = new int[termCount];
        final long[] highs = new long[termCount];
        final long[] lows = new long[termCount];
        final int[] postingCounts = new int[termCount];
        final int[] firstSlices = new int[termCount];
        final int[] sliceCounts = new int[termCount];
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            fieldIds[termIndex] = termIndex;
            highs[termIndex] = 1000L + termIndex;
            lows[termIndex] = lowForBucket(fieldIds[termIndex], highs[termIndex], desiredBuckets[termIndex], bucketCount);
            postingCounts[termIndex] = 1 + termIndex;
            firstSlices[termIndex] = termIndex;
            sliceCounts[termIndex] = 1;
        }
        return new ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata(
                fieldIds,
                highs,
                lows,
                postingCounts,
                firstSlices,
                sliceCounts,
                1,
                2);
    }

    private static ResidentPersistentFieldTermFullHashSidecar.FieldTermMetadataSource invalidMetadataSource() {
        return new ResidentPersistentFieldTermFullHashSidecar.FieldTermMetadataSource() {

            @Override
            public int termCount() {
                return 1;
            }

            @Override
            public int fieldId(final int termIndex) {
                return 0;
            }

            @Override
            public long termHashHigh(final int termIndex) {
                return 1L;
            }

            @Override
            public long termHashLow(final int termIndex) {
                return 2L;
            }

            @Override
            public int postingCount(final int termIndex) {
                return 0;
            }

            @Override
            public int firstSliceIndex(final int termIndex) {
                return 0;
            }

            @Override
            public int sliceCount(final int termIndex) {
                return 1;
            }

            @Override
            public int layoutFlags() {
                return 1;
            }

            @Override
            public int codecFlags() {
                return 2;
            }
        };
    }

    private static long lowForBucket(
            final int fieldId,
            final long hashHigh,
            final int bucket,
            final int bucketCount) {
        for (long low = 0L; low < 100_000L; low++) {
            if (testBucketFor(fieldId, hashHigh, low, bucketCount) == bucket) {
                return low;
            }
        }
        throw new AssertionError("test failed to find a low hash value for bucket " + bucket);
    }
}
