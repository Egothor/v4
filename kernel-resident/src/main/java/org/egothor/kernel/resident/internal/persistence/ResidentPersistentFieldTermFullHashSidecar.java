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
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import java.util.zip.CRC32C;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.posting.ResidentFieldTermKeyFullHashLookup;
import org.egothor.kernel.resident.internal.sort.ResidentFixedRecordExternalSorter;
import org.egothor.kernel.resident.internal.sort.ResidentFixedRecordSpillQueue;

/**
 * Internal fixed-width full-hash field-term lookup sidecar codec.
 *
 * <p>This current pre-release codec is an owner-bound auxiliary substrate for optional reopened
 * runtime lookup. The sidecar is not manifest-required and remains safe to ignore when missing,
 * stale, malformed, unsupported, or over budget.</p>
 */
final class ResidentPersistentFieldTermFullHashSidecar {

    static final int MAGIC = 0x47444654;
    static final int FOOTER_MAGIC = 0x47444646;
    static final int MAJOR_VERSION = 2;
    static final int MINOR_VERSION = 0;
    static final int HEADER_BYTES = 128;
    static final int RECORD_BYTES = 64;
    static final int FOOTER_BYTES = ResidentPersistentFormat.FOOTER_LENGTH_BYTES;
    static final int GEOMETRY_DERIVED_TAIL_OPEN_ADDRESSING = 2;
    static final int HASH_POLICY_MIX64_MODULO = 2;
    static final int PROBE_POLICY_LINEAR_TAIL = 3;
    static final int CHECKSUM_CRC32C = 1;
    static final int RECORD_KIND_EMPTY = 0;
    static final int RECORD_KIND_OCCUPIED = 1;
    static final int MAXIMUM_PROBE_COUNT = 512;
    static final int MISSING_BUCKET = -1;
    static final int DEFAULT_SORT_MEMORY_RECORDS = 4096;
    static final int TEMPORARY_RECORD_BYTES = Integer.BYTES + Integer.BYTES + RECORD_BYTES;
    private static final int MAX_SMALL_HEAP_IMAGE_BYTES = 1 << 20;

    private static final int HEADER_MAGIC_OFFSET = 0;
    private static final int HEADER_MAJOR_VERSION_OFFSET = 4;
    private static final int HEADER_MINOR_VERSION_OFFSET = 8;
    private static final int HEADER_BYTE_ORDER_OFFSET = 12;
    private static final int HEADER_LENGTH_OFFSET = 16;
    private static final int HEADER_RECORD_BYTES_OFFSET = 20;
    private static final int HEADER_TOTAL_LENGTH_OFFSET = 24;
    private static final int HEADER_FOOTER_OFFSET_OFFSET = 32;
    private static final int HEADER_BUCKET_COUNT_OFFSET = 40;
    private static final int HEADER_OCCUPIED_COUNT_OFFSET = 44;
    private static final int HEADER_TERM_COUNT_OFFSET = 48;
    private static final int HEADER_GEOMETRY_KIND_OFFSET = 52;
    private static final int HEADER_HASH_POLICY_OFFSET = 56;
    private static final int HEADER_PROBE_POLICY_OFFSET = 60;
    private static final int HEADER_MAX_PROBE_OFFSET = 64;
    private static final int HEADER_CHECKSUM_KIND_OFFSET = 68;
    private static final int HEADER_OWNER_BARREL_ID_OFFSET = 72;
    private static final int HEADER_OWNER_GENERATION_OFFSET = 80;
    private static final int HEADER_OWNER_GDBB_LENGTH_OFFSET = 88;
    private static final int HEADER_OWNER_GDBB_CHECKSUM_OFFSET = 96;
    private static final int HEADER_POLICY_FINGERPRINT_OFFSET = 104;
    private static final int HEADER_RECORDS_OFFSET_OFFSET = 112;
    private static final int HEADER_RESERVED_A_OFFSET = 120;
    private static final int HEADER_RESERVED_B_OFFSET = 124;

    private static final int RECORD_KIND_OFFSET = 0;
    private static final int RECORD_FIELD_ID_OFFSET = 4;
    private static final int RECORD_HASH_HIGH_OFFSET = 8;
    private static final int RECORD_HASH_LOW_OFFSET = 16;
    private static final int RECORD_POSTING_COUNT_OFFSET = 24;
    private static final int RECORD_FIRST_SLICE_OFFSET = 28;
    private static final int RECORD_SLICE_COUNT_OFFSET = 32;
    private static final int RECORD_LAYOUT_FLAGS_OFFSET = 36;
    private static final int RECORD_CODEC_FLAGS_OFFSET = 40;
    private static final int RECORD_TERM_INDEX_OFFSET = 44;
    private static final int RECORD_SKIP_BINDING_OFFSET_OFFSET = 48;
    private static final int RECORD_SKIP_BINDING_COUNT_OFFSET = 52;
    private static final int RECORD_RESERVED_A_OFFSET = 56;
    private static final int RECORD_RESERVED_B_OFFSET = 60;
    private static final int TEMP_BUCKET_OFFSET = 0;
    private static final int TEMP_TERM_ORDINAL_OFFSET = 4;
    private static final int TEMP_RECORD_OFFSET = 8;

    private ResidentPersistentFieldTermFullHashSidecar() {
    }

    static void write(
            final Path file,
            final OwnerBinding owner,
            final int bucketCount,
            final int maximumProbeCount,
            final long policyFingerprint,
            final LookupRecord[] records) throws IOException {
        write(
                file,
                owner,
                bucketCount,
                maximumProbeCount,
                policyFingerprint,
                records,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
    }

    static void write(
            final Path file,
            final OwnerBinding owner,
            final int bucketCount,
            final int maximumProbeCount,
            final long policyFingerprint,
            final LookupRecord[] records,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        final byte[] bytes = toBytes(owner, bucketCount, maximumProbeCount, policyFingerprint, records);
        try (FileChannel channel = FileChannel.open(
                file,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS)) {
            ResidentPersistentIo.writeFully(channel, bytes);
            ResidentPersistentIo.forceFile(channel, policy);
        }
    }

    static void writeFromSortedTermMetadata(
            final Path file,
            final OwnerBinding owner,
            final int bucketCount,
            final int maximumProbeCount,
            final long policyFingerprint,
            final ResidentPersistentFieldTermMetadata metadata,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(metadata, "metadata");
        writeSequentially(
                file,
                owner,
                bucketCount,
                maximumProbeCount,
                policyFingerprint,
                metadata,
                policy,
                DEFAULT_SORT_MEMORY_RECORDS);
    }

    static void writeFromSortedTermMetadata(
            final Path file,
            final OwnerBinding owner,
            final int bucketCount,
            final int maximumProbeCount,
            final long policyFingerprint,
            final FieldTermMetadataSource metadata,
            final ResidentManifestPublicationPolicy policy,
            final int maxSortRecordsInMemory) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(metadata, "metadata");
        writeSequentially(
                file,
                owner,
                bucketCount,
                maximumProbeCount,
                policyFingerprint,
                metadata,
                policy,
                maxSortRecordsInMemory);
    }

    private static void writeSequentially(
            final Path file,
            final OwnerBinding owner,
            final int bucketCount,
            final int maximumProbeCount,
            final long policyFingerprint,
            final FieldTermMetadataSource metadata,
            final ResidentManifestPublicationPolicy policy,
            final int maxSortRecordsInMemory) throws IOException {
        Objects.requireNonNull(owner, "owner");
        validateBuildParameters(bucketCount, maximumProbeCount, metadata.termCount());
        validateMetadataSource(metadata);
        final Path parent = file.getParent();
        if (parent == null) {
            throw new IllegalArgumentException("Field-term sidecar file must have a parent directory.");
        }
        try (ScratchDirectory scratchDirectory = ScratchDirectory.create(parent, file.getFileName().toString() + ".eta-");
                FileChannel channel = FileChannel.open(
                file,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS)) {
            writeSequentialFile(
                    channel,
                    scratchDirectory.path(),
                    owner,
                    bucketCount,
                    maximumProbeCount,
                    policyFingerprint,
                    metadata,
                    maxSortRecordsInMemory);
            ResidentPersistentIo.forceFile(channel, policy);
        }
    }

    static Descriptor read(
            final Path file,
            final OwnerBinding expectedOwner,
            final long expectedPolicyFingerprint) throws IOException {
        Objects.requireNonNull(file, "file");
        final FileChannel channel = FileChannel.open(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
        return readOpenedChannel(channel, expectedOwner, expectedPolicyFingerprint);
    }

    static Descriptor readOpenedChannel(
            final FileChannel channel,
            final OwnerBinding expectedOwner,
            final long expectedPolicyFingerprint) throws IOException {
        Objects.requireNonNull(channel, "channel");
        try (DescriptorChannelLease lease = new DescriptorChannelLease(channel)) {
            final Header header = readShallowHeaderAndFooter(channel, expectedOwner, expectedPolicyFingerprint);
            final Descriptor descriptor = new Descriptor(channel, header);
            lease.transferOwnership();
            return descriptor;
        }
    }

    static Descriptor readIfPresent(
            final Path file,
            final OwnerBinding expectedOwner,
            final long expectedPolicyFingerprint) throws IOException {
        Objects.requireNonNull(file, "file");
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        try {
            return read(file, expectedOwner, expectedPolicyFingerprint);
        } catch (final ArithmeticException
                | CorruptBarrelException
                | IllegalArgumentException
                | NoSuchFileException
                | NotDirectoryException exception) {
            return null;
        }
    }

    private static Header readShallowHeaderAndFooter(
            final FileChannel channel,
            final OwnerBinding expectedOwner,
            final long expectedPolicyFingerprint) throws IOException {
        final long size = channel.size();
        if (size < Math.addExact((long) HEADER_BYTES, (long) FOOTER_BYTES)) {
            throw corrupt("Persistent field-term full-hash sidecar is truncated.");
        }
        final ByteBuffer headerBuffer = ResidentPersistentIo.littleEndianBuffer(HEADER_BYTES);
        ResidentPersistentIo.readFully(channel, headerBuffer, 0L);
        final Header header = readHeader(
                headerBuffer,
                size,
                expectedOwner,
                expectedPolicyFingerprint);
        validateFooterStructure(channel, header);
        return header;
    }

    static void validateFileAgainstMetadata(
            final Path file,
            final OwnerBinding expectedOwner,
            final long expectedPolicyFingerprint,
            final FieldTermMetadataSource metadata) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(metadata, "metadata");
        validateMetadataSource(metadata);
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            final long size = channel.size();
            if (size < Math.addExact((long) HEADER_BYTES, (long) FOOTER_BYTES)) {
                throw corrupt("Persistent field-term full-hash sidecar is truncated.");
            }
            final ByteBuffer headerBuffer = ResidentPersistentIo.littleEndianBuffer(HEADER_BYTES);
            ResidentPersistentIo.readFully(channel, headerBuffer, 0L);
            final Header header = readHeader(
                    headerBuffer,
                    size,
                    expectedOwner,
                    expectedPolicyFingerprint);
            validateFooterChecksum(channel, header);
            validateRecordsAgainstMetadata(channel, header, metadata);
        }
    }

    static byte[] toBytes(
            final OwnerBinding owner,
            final int bucketCount,
            final int maximumProbeCount,
            final long policyFingerprint,
            final LookupRecord[] records) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(records, "records");
        final int termCount = records.length;
        validateBuildParameters(bucketCount, maximumProbeCount, termCount);
        final long recordBytes = Math.multiplyExact((long) bucketCount, (long) RECORD_BYTES);
        final long footerOffset = Math.addExact((long) HEADER_BYTES, recordBytes);
        final long totalLength = Math.addExact(footerOffset, (long) FOOTER_BYTES);
        if (totalLength > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Field-term full-hash sidecar exceeds heap byte-image addressability.");
        }
        if (totalLength > MAX_SMALL_HEAP_IMAGE_BYTES) {
            throw new IllegalArgumentException(
                    "Field-term full-hash heap-image helper is limited to small deterministic fixtures.");
        }
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(Math.toIntExact(totalLength));
        writeHeader(buffer, owner, bucketCount, termCount, maximumProbeCount, policyFingerprint, footerOffset, totalLength);
        for (int index = 0; index < records.length; index++) {
            insertRecord(buffer, bucketCount, maximumProbeCount, records[index], index, termCount);
        }
        final byte[] staged = buffer.array();
        writeFooter(buffer, footerOffset, totalLength, crc32c(staged, 0, Math.toIntExact(footerOffset)));
        return staged;
    }

    static Descriptor fromBytes(
            final byte[] bytes,
            final OwnerBinding expectedOwner,
            final long expectedPolicyFingerprint) {
        Objects.requireNonNull(bytes, "bytes");
        Objects.requireNonNull(expectedOwner, "expectedOwner");
        if (bytes.length < Math.addExact(HEADER_BYTES, FOOTER_BYTES)) {
            throw corrupt("Persistent field-term full-hash sidecar is truncated.");
        }
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(bytes.length);
        buffer.put(bytes);
        buffer.flip();
        final Header header = readHeader(buffer, bytes.length, expectedOwner, expectedPolicyFingerprint);
        validateFooter(bytes, buffer, header.footerOffset, header.totalLength);
        validateRecords(buffer, header);
        return new Descriptor(bytes, header);
    }

    private static void writeHeader(
            final ByteBuffer buffer,
            final OwnerBinding owner,
            final int bucketCount,
            final int termCount,
            final int maximumProbeCount,
            final long policyFingerprint,
            final long footerOffset,
            final long totalLength) {
        buffer.putInt(HEADER_MAGIC_OFFSET, MAGIC);
        buffer.putInt(HEADER_MAJOR_VERSION_OFFSET, MAJOR_VERSION);
        buffer.putInt(HEADER_MINOR_VERSION_OFFSET, MINOR_VERSION);
        buffer.putInt(HEADER_BYTE_ORDER_OFFSET, ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        buffer.putInt(HEADER_LENGTH_OFFSET, HEADER_BYTES);
        buffer.putInt(HEADER_RECORD_BYTES_OFFSET, RECORD_BYTES);
        buffer.putLong(HEADER_TOTAL_LENGTH_OFFSET, totalLength);
        buffer.putLong(HEADER_FOOTER_OFFSET_OFFSET, footerOffset);
        buffer.putInt(HEADER_BUCKET_COUNT_OFFSET, bucketCount);
        buffer.putInt(HEADER_OCCUPIED_COUNT_OFFSET, termCount);
        buffer.putInt(HEADER_TERM_COUNT_OFFSET, termCount);
        buffer.putInt(HEADER_GEOMETRY_KIND_OFFSET, GEOMETRY_DERIVED_TAIL_OPEN_ADDRESSING);
        buffer.putInt(HEADER_HASH_POLICY_OFFSET, HASH_POLICY_MIX64_MODULO);
        buffer.putInt(HEADER_PROBE_POLICY_OFFSET, PROBE_POLICY_LINEAR_TAIL);
        buffer.putInt(HEADER_MAX_PROBE_OFFSET, maximumProbeCount);
        buffer.putInt(HEADER_CHECKSUM_KIND_OFFSET, CHECKSUM_CRC32C);
        buffer.putLong(HEADER_OWNER_BARREL_ID_OFFSET, owner.barrelId());
        buffer.putLong(HEADER_OWNER_GENERATION_OFFSET, owner.barrelGeneration());
        buffer.putLong(HEADER_OWNER_GDBB_LENGTH_OFFSET, owner.gdbbLength());
        buffer.putLong(HEADER_OWNER_GDBB_CHECKSUM_OFFSET, owner.gdbbCrc32c());
        buffer.putLong(HEADER_POLICY_FINGERPRINT_OFFSET, policyFingerprint);
        buffer.putLong(HEADER_RECORDS_OFFSET_OFFSET, HEADER_BYTES);
        buffer.putInt(HEADER_RESERVED_A_OFFSET, 0);
        buffer.putInt(HEADER_RESERVED_B_OFFSET, 0);
    }

    private static void writeFooter(
            final ByteBuffer buffer,
            final long footerOffset,
            final long totalLength,
            final long checksum) {
        final int footer = Math.toIntExact(footerOffset);
        buffer.putInt(footer, FOOTER_MAGIC);
        buffer.putInt(footer + 4, CHECKSUM_CRC32C);
        buffer.putLong(footer + 8, 0L);
        buffer.putLong(footer + 16, footerOffset);
        buffer.putLong(footer + 24, checksum);
        if (Math.addExact(footerOffset, (long) FOOTER_BYTES) != totalLength) {
            throw new IllegalStateException("Field-term full-hash footer length is inconsistent.");
        }
    }

    private static void writeSequentialFile(
            final FileChannel channel,
            final Path scratchDirectory,
            final OwnerBinding owner,
            final int bucketCount,
            final int maximumProbeCount,
            final long policyFingerprint,
            final FieldTermMetadataSource metadata,
            final int maxSortRecordsInMemory) throws IOException {
        final int termCount = metadata.termCount();
        try (ResidentFixedRecordExternalSorter homeSorter = new ResidentFixedRecordExternalSorter(
                TEMPORARY_RECORD_BYTES,
                maxSortRecordsInMemory,
                scratchDirectory,
                "field-term-home",
                ResidentPersistentFieldTermFullHashSidecar::compareTemporaryRecordsByBucketAndOrdinal);
                ResidentFixedRecordSpillQueue basePlacementQueue = new ResidentFixedRecordSpillQueue(
                        TEMPORARY_RECORD_BYTES,
                        maxSortRecordsInMemory,
                        scratchDirectory,
                        "field-term-base-placement.queue");
                ResidentFixedRecordSpillQueue overflowQueue = new ResidentFixedRecordSpillQueue(
                        RECORD_BYTES,
                        maxSortRecordsInMemory,
                        scratchDirectory,
                        "field-term-overflow.queue")) {
            final ByteBuffer temporaryRecord = ResidentPersistentIo.littleEndianBuffer(TEMPORARY_RECORD_BYTES);
            for (int termIndex = 0; termIndex < termCount; termIndex++) {
                temporaryRecord.clear();
                temporaryRecord.putInt(TEMP_BUCKET_OFFSET, bucketFor(
                        metadata.fieldId(termIndex),
                        metadata.termHashHigh(termIndex),
                        metadata.termHashLow(termIndex),
                        bucketCount));
                temporaryRecord.putInt(TEMP_TERM_ORDINAL_OFFSET, termIndex);
                writeRecord(
                        temporaryRecord,
                        TEMP_RECORD_OFFSET,
                        metadata.fieldId(termIndex),
                        metadata.termHashHigh(termIndex),
                        metadata.termHashLow(termIndex),
                        metadata.postingCount(termIndex),
                        metadata.firstSliceIndex(termIndex),
                        metadata.sliceCount(termIndex),
                        metadata.layoutFlags(),
                        metadata.codecFlags(),
                        termIndex,
                        0,
                        0);
                temporaryRecord.position(0);
                temporaryRecord.limit(TEMPORARY_RECORD_BYTES);
                homeSorter.append(temporaryRecord);
            }
            final PlacementCounts placementCounts =
                    resolveBasePlacements(homeSorter, basePlacementQueue, overflowQueue, bucketCount);
        final int physicalBucketCount = physicalBucketCount(bucketCount, placementCounts.tailRecordCount());
            final long recordBytes = Math.multiplyExact((long) physicalBucketCount, (long) RECORD_BYTES);
            final long footerOffset = Math.addExact((long) HEADER_BYTES, recordBytes);
            final long totalLength = Math.addExact(footerOffset, (long) FOOTER_BYTES);
            final ByteBuffer header = ResidentPersistentIo.littleEndianBuffer(HEADER_BYTES);
            writeHeader(
                    header,
                    owner,
                    bucketCount,
                    termCount,
                    maximumProbeCount,
                    policyFingerprint,
                    footerOffset,
                    totalLength);
            header.position(0);
            final CRC32C checksum = new CRC32C();
            writeFullyUpdatingChecksum(channel, header, checksum);
            streamBucketRecords(
                    channel,
                    basePlacementQueue,
                    overflowQueue,
                    checksum,
                    bucketCount,
                    placementCounts,
                    termCount);
            final ByteBuffer footer = ResidentPersistentIo.littleEndianBuffer(FOOTER_BYTES);
            writeFooter(footer, 0L, FOOTER_BYTES, checksum.getValue());
            footer.putLong(16, footerOffset);
            footer.position(0);
            while (footer.hasRemaining()) {
                channel.write(footer);
            }
        }
    }

    private static PlacementCounts resolveBasePlacements(
            final ResidentFixedRecordExternalSorter homeSorter,
            final ResidentFixedRecordSpillQueue basePlacementQueue,
            final ResidentFixedRecordSpillQueue overflowQueue,
            final int bucketCount) throws IOException {
        try (ResidentFixedRecordExternalSorter.SortedRecordCursor cursor = homeSorter.finish()) {
            final byte[] currentRecord = new byte[TEMPORARY_RECORD_BYTES];
            boolean hasRecord = advanceCursor(cursor, currentRecord);
            final ByteBuffer placementRecord = ResidentPersistentIo.littleEndianBuffer(TEMPORARY_RECORD_BYTES);
            final byte[] overflowRecord = new byte[RECORD_BYTES];
            int baseOccupiedCount = 0;
            int overflowCount = 0;
            for (int bucket = 0; bucket < bucketCount; bucket++) {
                if (hasRecord && intAt(currentRecord, TEMP_BUCKET_OFFSET) == bucket) {
                    emitBasePlacement(basePlacementQueue, placementRecord, currentRecord, bucket);
                    baseOccupiedCount++;
                    hasRecord = advanceCursor(cursor, currentRecord);
                    while (hasRecord && intAt(currentRecord, TEMP_BUCKET_OFFSET) == bucket) {
                        overflowQueue.push(currentRecord, TEMP_RECORD_OFFSET);
                        overflowCount++;
                        hasRecord = advanceCursor(cursor, currentRecord);
                    }
                } else if (!overflowQueue.isEmpty()) {
                    overflowQueue.pop(overflowRecord, 0);
                    overflowCount--;
                    emitBasePlacement(basePlacementQueue, placementRecord, overflowRecord, 0, bucket);
                    baseOccupiedCount++;
                }
            }
            if (hasRecord) {
                throw new IllegalStateException("Sorted full-hash placement cursor contains an out-of-range bucket.");
            }
            return new PlacementCounts(baseOccupiedCount, overflowCount);
        }
    }

    private static void emitBasePlacement(
            final ResidentFixedRecordSpillQueue basePlacementQueue,
            final ByteBuffer placementRecord,
            final byte[] source,
            final int finalBucket) throws IOException {
        emitBasePlacement(basePlacementQueue, placementRecord, source, TEMP_RECORD_OFFSET, finalBucket);
    }

    private static void emitBasePlacement(
            final ResidentFixedRecordSpillQueue basePlacementQueue,
            final ByteBuffer placementRecord,
            final byte[] source,
            final int sourceOffset,
            final int finalBucket) throws IOException {
        placementRecord.clear();
        placementRecord.putInt(TEMP_BUCKET_OFFSET, finalBucket);
        placementRecord.putInt(TEMP_TERM_ORDINAL_OFFSET, intAt(source, sourceOffset + RECORD_TERM_INDEX_OFFSET));
        placementRecord.position(TEMP_RECORD_OFFSET);
        placementRecord.put(source, sourceOffset, RECORD_BYTES);
        placementRecord.position(0);
        placementRecord.limit(TEMPORARY_RECORD_BYTES);
        basePlacementQueue.push(placementRecord.array(), 0);
    }

    private static void streamBucketRecords(
            final FileChannel channel,
            final ResidentFixedRecordSpillQueue basePlacementQueue,
            final ResidentFixedRecordSpillQueue overflowQueue,
            final CRC32C checksum,
            final int bucketCount,
            final PlacementCounts placementCounts,
            final int termCount) throws IOException {
        final byte[] currentRecord = new byte[TEMPORARY_RECORD_BYTES];
        final byte[] overflowRecord = new byte[RECORD_BYTES];
        boolean hasRecord = !basePlacementQueue.isEmpty();
        if (hasRecord) {
            basePlacementQueue.pop(currentRecord, 0);
        }
        final ByteBuffer emptyRecord = ResidentPersistentIo.littleEndianBuffer(RECORD_BYTES);
        final ByteBuffer occupiedRecord = ResidentPersistentIo.littleEndianBuffer(RECORD_BYTES);
        int occupiedCount = 0;
        if (Math.addExact(placementCounts.baseOccupiedCount(), placementCounts.tailRecordCount()) != termCount) {
            throw new IllegalStateException("Full-hash derived-tail placement count is inconsistent.");
        }
        for (int bucket = 0; bucket < bucketCount; bucket++) {
            if (hasRecord && intAt(currentRecord, TEMP_BUCKET_OFFSET) < bucket) {
                throw new IllegalStateException("Full-hash base placement queue produced duplicate target buckets.");
            }
            if (hasRecord && intAt(currentRecord, TEMP_BUCKET_OFFSET) == bucket) {
                occupiedRecord.clear();
                occupiedRecord.put(currentRecord, TEMP_RECORD_OFFSET, RECORD_BYTES);
                occupiedRecord.flip();
                writeFullyUpdatingChecksum(channel, occupiedRecord, checksum);
                occupiedCount++;
                hasRecord = !basePlacementQueue.isEmpty();
                if (hasRecord) {
                    basePlacementQueue.pop(currentRecord, 0);
                }
            } else {
                emptyRecord.clear();
                emptyRecord.limit(RECORD_BYTES);
                writeFullyUpdatingChecksum(channel, emptyRecord, checksum);
            }
        }
        if (hasRecord) {
            throw new IllegalStateException("Full-hash base placement queue produced an out-of-range bucket.");
        }
        for (int tailIndex = 0; tailIndex < placementCounts.tailRecordCount(); tailIndex++) {
            if (overflowQueue.isEmpty()) {
                throw new IllegalStateException("Full-hash tail overflow queue ended before the derived tail count.");
            }
            overflowQueue.pop(overflowRecord, 0);
            occupiedRecord.clear();
            occupiedRecord.put(overflowRecord, 0, RECORD_BYTES);
            occupiedRecord.flip();
            writeFullyUpdatingChecksum(channel, occupiedRecord, checksum);
            occupiedCount++;
        }
        if (!overflowQueue.isEmpty()) {
            throw new IllegalStateException("Full-hash tail overflow queue exceeds the derived tail count.");
        }
        if (occupiedCount != termCount) {
            throw new IllegalStateException("Full-hash sidecar construction emitted an invalid occupied count.");
        }
    }

    private static boolean advanceCursor(
            final ResidentFixedRecordExternalSorter.SortedRecordCursor cursor,
            final byte[] target) throws IOException {
        if (!cursor.next()) {
            return false;
        }
        cursor.copyRecordTo(target, 0);
        return true;
    }

    private static void writeFullyUpdatingChecksum(
            final FileChannel channel,
            final ByteBuffer buffer,
            final CRC32C checksum) throws IOException {
        final ByteBuffer checksumView = buffer.asReadOnlyBuffer();
        checksum.update(checksumView);
        while (buffer.hasRemaining()) {
            channel.write(buffer);
        }
    }

    private static void insertRecord(
            final ByteBuffer buffer,
            final int bucketCount,
            final int maximumProbeCount,
            final LookupRecord record,
            final int inputIndex,
            final int termCount) {
        Objects.requireNonNull(record, "record");
        record.validate(termCount);
        insertRecord(
                buffer,
                bucketCount,
                maximumProbeCount,
                record.fieldId(),
                record.termHashHigh(),
                record.termHashLow(),
                record.postingCount(),
                record.firstSliceIndex(),
                record.sliceCount(),
                record.layoutFlags(),
                record.codecFlags(),
                record.termIndex(),
                record.skipBindingOffset(),
                record.skipBindingCount(),
                inputIndex,
                termCount);
    }

    private static void insertRecord(
            final ByteBuffer buffer,
            final int bucketCount,
            final int maximumProbeCount,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int postingCount,
            final int firstSliceIndex,
            final int sliceCount,
            final int layoutFlags,
            final int codecFlags,
            final int termIndex,
            final int skipBindingOffset,
            final int skipBindingCount,
            final int inputIndex,
            final int termCount) {
        validateRecordFields(
                fieldId,
                postingCount,
                firstSliceIndex,
                sliceCount,
                layoutFlags,
                codecFlags,
                termIndex,
                skipBindingOffset,
                skipBindingCount,
                termCount);
        if (termIndex != inputIndex) {
            throw new IllegalStateException("Full-hash sidecar input termIndex must match input index " + inputIndex
                    + '.');
        }
        int bucket = bucketFor(fieldId, termHashHigh, termHashLow, bucketCount);
        for (int probe = 0; probe < maximumProbeCount; probe++) {
            final int offset = recordBufferOffset(bucket);
            final int kind = buffer.getInt(offset + RECORD_KIND_OFFSET);
            if (kind == RECORD_KIND_EMPTY) {
                writeRecord(
                        buffer,
                        offset,
                        fieldId,
                        termHashHigh,
                        termHashLow,
                        postingCount,
                        firstSliceIndex,
                        sliceCount,
                        layoutFlags,
                        codecFlags,
                        termIndex,
                        skipBindingOffset,
                        skipBindingCount);
                return;
            }
            if (sameKey(buffer, offset, fieldId, termHashHigh, termHashLow)) {
                throw new IllegalStateException("Duplicate FieldTermKey in full-hash sidecar input at index "
                        + inputIndex + '.');
            }
            bucket++;
            if (bucket == bucketCount) {
                break;
            }
        }
        throw new IllegalStateException("Full-hash sidecar construction exceeded the configured probe limit.");
    }

    private static int compareTemporaryRecordsByBucketAndOrdinal(
            final byte[] left,
            final int leftOffset,
            final byte[] right,
            final int rightOffset) {
        final int leftBucket = intAt(left, leftOffset + TEMP_BUCKET_OFFSET);
        final int rightBucket = intAt(right, rightOffset + TEMP_BUCKET_OFFSET);
        if (leftBucket != rightBucket) {
            return Integer.compare(leftBucket, rightBucket);
        }
        return Integer.compare(
                intAt(left, leftOffset + TEMP_TERM_ORDINAL_OFFSET),
                intAt(right, rightOffset + TEMP_TERM_ORDINAL_OFFSET));
    }

    private static int intAt(final byte[] bytes, final int offset) {
        return (bytes[offset] & 0xff)
                | ((bytes[offset + 1] & 0xff) << 8)
                | ((bytes[offset + 2] & 0xff) << 16)
                | (bytes[offset + 3] << 24);
    }

    private static void writeRecord(
            final ByteBuffer buffer,
            final int offset,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int postingCount,
            final int firstSliceIndex,
            final int sliceCount,
            final int layoutFlags,
            final int codecFlags,
            final int termIndex,
            final int skipBindingOffset,
            final int skipBindingCount) {
        buffer.putInt(offset + RECORD_KIND_OFFSET, RECORD_KIND_OCCUPIED);
        buffer.putInt(offset + RECORD_FIELD_ID_OFFSET, fieldId);
        buffer.putLong(offset + RECORD_HASH_HIGH_OFFSET, termHashHigh);
        buffer.putLong(offset + RECORD_HASH_LOW_OFFSET, termHashLow);
        buffer.putInt(offset + RECORD_POSTING_COUNT_OFFSET, postingCount);
        buffer.putInt(offset + RECORD_FIRST_SLICE_OFFSET, firstSliceIndex);
        buffer.putInt(offset + RECORD_SLICE_COUNT_OFFSET, sliceCount);
        buffer.putInt(offset + RECORD_LAYOUT_FLAGS_OFFSET, layoutFlags);
        buffer.putInt(offset + RECORD_CODEC_FLAGS_OFFSET, codecFlags);
        buffer.putInt(offset + RECORD_TERM_INDEX_OFFSET, termIndex);
        buffer.putInt(offset + RECORD_SKIP_BINDING_OFFSET_OFFSET, skipBindingOffset);
        buffer.putInt(offset + RECORD_SKIP_BINDING_COUNT_OFFSET, skipBindingCount);
        buffer.putInt(offset + RECORD_RESERVED_A_OFFSET, 0);
        buffer.putInt(offset + RECORD_RESERVED_B_OFFSET, 0);
    }

    private static Header readHeader(
            final ByteBuffer buffer,
            final long actualLength,
            final OwnerBinding expectedOwner,
            final long expectedPolicyFingerprint) {
        if (buffer.getInt(HEADER_MAGIC_OFFSET) != MAGIC) {
            throw corrupt("Persistent field-term full-hash sidecar has an invalid magic value.");
        }
        if (buffer.getInt(HEADER_MAJOR_VERSION_OFFSET) != MAJOR_VERSION
                || buffer.getInt(HEADER_MINOR_VERSION_OFFSET) != MINOR_VERSION) {
            throw corrupt("Persistent field-term full-hash sidecar version is not supported.");
        }
        ResidentPersistentFormat.validateByteOrderMarker(buffer.getInt(HEADER_BYTE_ORDER_OFFSET));
        if (buffer.getInt(HEADER_LENGTH_OFFSET) != HEADER_BYTES) {
            throw corrupt("Persistent field-term full-hash sidecar header length is invalid.");
        }
        if (buffer.getInt(HEADER_RECORD_BYTES_OFFSET) != RECORD_BYTES) {
            throw corrupt("Persistent field-term full-hash sidecar record size is invalid.");
        }
        final long totalLength = buffer.getLong(HEADER_TOTAL_LENGTH_OFFSET);
        if (totalLength != actualLength) {
            throw corrupt("Persistent field-term full-hash sidecar length does not match header.");
        }
        final long footerOffset = buffer.getLong(HEADER_FOOTER_OFFSET_OFFSET);
        final int bucketCount = buffer.getInt(HEADER_BUCKET_COUNT_OFFSET);
        validateBucketCountForRead(bucketCount);
        final int occupiedCount = validateNonNegative(buffer.getInt(HEADER_OCCUPIED_COUNT_OFFSET), "occupied count");
        final int termCount = validateNonNegative(buffer.getInt(HEADER_TERM_COUNT_OFFSET), "term count");
        if (occupiedCount != termCount) {
            throw corrupt("Persistent field-term full-hash sidecar occupied count must match term count.");
        }
        validateFixedCode(
                buffer.getInt(HEADER_GEOMETRY_KIND_OFFSET),
                GEOMETRY_DERIVED_TAIL_OPEN_ADDRESSING,
                "geometry kind");
        validateFixedCode(buffer.getInt(HEADER_HASH_POLICY_OFFSET), HASH_POLICY_MIX64_MODULO, "hash policy");
        validateFixedCode(buffer.getInt(HEADER_PROBE_POLICY_OFFSET), PROBE_POLICY_LINEAR_TAIL, "probe policy");
        final int maximumProbeCount = validatePositive(buffer.getInt(HEADER_MAX_PROBE_OFFSET), "maximum probe count");
        if (maximumProbeCount > bucketCount || maximumProbeCount > MAXIMUM_PROBE_COUNT) {
            throw corrupt("Persistent field-term full-hash sidecar maximum probe count exceeds supported bounds.");
        }
        validateFixedCode(buffer.getInt(HEADER_CHECKSUM_KIND_OFFSET), CHECKSUM_CRC32C, "checksum kind");
        final OwnerBinding owner = new OwnerBinding(
                buffer.getLong(HEADER_OWNER_BARREL_ID_OFFSET),
                buffer.getLong(HEADER_OWNER_GENERATION_OFFSET),
                buffer.getLong(HEADER_OWNER_GDBB_LENGTH_OFFSET),
                buffer.getLong(HEADER_OWNER_GDBB_CHECKSUM_OFFSET));
        if (!owner.equals(expectedOwner)) {
            throw corrupt("Persistent field-term full-hash sidecar owner binding does not match.");
        }
        final long policyFingerprint = buffer.getLong(HEADER_POLICY_FINGERPRINT_OFFSET);
        if (policyFingerprint != expectedPolicyFingerprint) {
            throw corrupt("Persistent field-term full-hash sidecar policy fingerprint does not match.");
        }
        final long recordsOffset = buffer.getLong(HEADER_RECORDS_OFFSET_OFFSET);
        if (buffer.getInt(HEADER_RESERVED_A_OFFSET) != 0 || buffer.getInt(HEADER_RESERVED_B_OFFSET) != 0) {
            throw corrupt("Persistent field-term full-hash sidecar header has non-zero reserved fields.");
        }
        if (recordsOffset != HEADER_BYTES
                || footerOffset < recordsOffset
                || Math.addExact(footerOffset, (long) FOOTER_BYTES) != totalLength) {
            throw corrupt("Persistent field-term full-hash sidecar region bounds are invalid.");
        }
        final long bucketRegionLength = footerOffset - recordsOffset;
        if (bucketRegionLength % (long) RECORD_BYTES != 0L) {
            throw corrupt("Persistent field-term full-hash sidecar bucket region is not record-aligned.");
        }
        final long physicalBucketCountLong = bucketRegionLength / (long) RECORD_BYTES;
        if (physicalBucketCountLong < (long) bucketCount || physicalBucketCountLong > (long) Integer.MAX_VALUE) {
            throw corrupt("Persistent field-term full-hash sidecar physical bucket count is invalid.");
        }
        final int physicalBucketCount = Math.toIntExact(physicalBucketCountLong);
        if (termCount == 0 || termCount > bucketCount || termCount > physicalBucketCount) {
            throw corrupt("Persistent field-term full-hash sidecar term count is invalid.");
        }
        return new Header(
                totalLength,
                footerOffset,
                bucketCount,
                physicalBucketCount,
                termCount,
                maximumProbeCount,
                policyFingerprint);
    }

    private static void validateFooter(
            final byte[] bytes,
            final ByteBuffer buffer,
            final long footerOffset,
            final long totalLength) {
        final int footer = Math.toIntExact(footerOffset);
        if (buffer.getInt(footer) != FOOTER_MAGIC) {
            throw corrupt("Persistent field-term full-hash sidecar footer has an invalid magic value.");
        }
        validateFixedCode(buffer.getInt(footer + 4), CHECKSUM_CRC32C, "footer checksum kind");
        final long coverageStart = buffer.getLong(footer + 8);
        final long coverageLength = buffer.getLong(footer + 16);
        final long expectedChecksum = ResidentPersistentFormat.validateCrc32c(
                "fieldTermFullHashChecksumCrc32c",
                buffer.getLong(footer + 24));
        if (coverageStart != 0L || coverageLength != footerOffset
                || Math.addExact(footerOffset, (long) FOOTER_BYTES) != totalLength) {
            throw corrupt("Persistent field-term full-hash sidecar checksum coverage is invalid.");
        }
        final long actualChecksum = crc32c(bytes, 0, Math.toIntExact(coverageLength));
        if (actualChecksum != expectedChecksum) {
            throw corrupt("Persistent field-term full-hash sidecar CRC32C checksum does not match.");
        }
    }

    private static long validateFooterStructure(final FileChannel channel, final Header header) throws IOException {
        final ByteBuffer footer = ResidentPersistentIo.littleEndianBuffer(FOOTER_BYTES);
        ResidentPersistentIo.readFully(channel, footer, header.footerOffset);
        if (footer.getInt(0) != FOOTER_MAGIC) {
            throw corrupt("Persistent field-term full-hash sidecar footer has an invalid magic value.");
        }
        validateFixedCode(footer.getInt(4), CHECKSUM_CRC32C, "footer checksum kind");
        final long coverageStart = footer.getLong(8);
        final long coverageLength = footer.getLong(16);
        final long expectedChecksum = ResidentPersistentFormat.validateCrc32c(
                "fieldTermFullHashChecksumCrc32c",
                footer.getLong(24));
        if (coverageStart != 0L || coverageLength != header.footerOffset
                || Math.addExact(header.footerOffset, (long) FOOTER_BYTES) != header.totalLength) {
            throw corrupt("Persistent field-term full-hash sidecar checksum coverage is invalid.");
        }
        return expectedChecksum;
    }

    private static void validateFooterChecksum(final FileChannel channel, final Header header) throws IOException {
        final long expectedChecksum = validateFooterStructure(channel, header);
        final long actualChecksum = ResidentPersistentIo.crc32c(channel, 0L, header.footerOffset);
        if (actualChecksum != expectedChecksum) {
            throw corrupt("Persistent field-term full-hash sidecar CRC32C checksum does not match.");
        }
    }

    private static void validateRecordsAgainstMetadata(
            final FileChannel channel,
            final Header header,
            final FieldTermMetadataSource metadata) throws IOException {
        if (metadata.termCount() != header.termCount) {
            throw corrupt("Persistent field-term full-hash sidecar term count does not match source metadata.");
        }
        final ByteBuffer record = ResidentPersistentIo.littleEndianBuffer(RECORD_BYTES);
        int occupiedCount = 0;
        for (int bucket = 0; bucket < header.physicalBucketCount; bucket++) {
            readRecord(channel, record, bucket);
            final int kind = record.getInt(RECORD_KIND_OFFSET);
            if (kind == RECORD_KIND_EMPTY) {
                if (bucket >= header.bucketCount) {
                    throw corrupt("Persistent field-term full-hash sidecar tail record is empty.");
                }
                validateEmptyRecord(record, 0);
            } else if (kind == RECORD_KIND_OCCUPIED) {
                validateOccupiedRecord(record, 0, header);
                final int termIndex = record.getInt(RECORD_TERM_INDEX_OFFSET);
                if (record.getInt(RECORD_FIELD_ID_OFFSET) != metadata.fieldId(termIndex)
                        || record.getLong(RECORD_HASH_HIGH_OFFSET) != metadata.termHashHigh(termIndex)
                        || record.getLong(RECORD_HASH_LOW_OFFSET) != metadata.termHashLow(termIndex)
                        || record.getInt(RECORD_POSTING_COUNT_OFFSET) != metadata.postingCount(termIndex)
                        || record.getInt(RECORD_FIRST_SLICE_OFFSET) != metadata.firstSliceIndex(termIndex)
                        || record.getInt(RECORD_SLICE_COUNT_OFFSET) != metadata.sliceCount(termIndex)
                        || record.getInt(RECORD_LAYOUT_FLAGS_OFFSET) != metadata.layoutFlags()
                        || record.getInt(RECORD_CODEC_FLAGS_OFFSET) != metadata.codecFlags()) {
                    throw corrupt("Persistent field-term full-hash sidecar record does not match source metadata.");
                }
                final int resolvedBucket = lookupBucket(
                        channel,
                        record,
                        header,
                        metadata.fieldId(termIndex),
                        metadata.termHashHigh(termIndex),
                        metadata.termHashLow(termIndex));
                if (resolvedBucket != bucket) {
                    throw corrupt("Persistent field-term full-hash sidecar probing invariant is invalid.");
                }
                occupiedCount++;
            } else {
                throw corrupt("Persistent field-term full-hash sidecar record kind is invalid.");
            }
        }
        if (occupiedCount != header.termCount) {
            throw corrupt("Persistent field-term full-hash sidecar occupied record count is invalid.");
        }
        validateMetadataCoverage(channel, header, metadata, record);
    }

    private static void validateMetadataCoverage(
            final FileChannel channel,
            final Header header,
            final FieldTermMetadataSource metadata,
            final ByteBuffer record) throws IOException {
        for (int termIndex = 0; termIndex < header.termCount; termIndex++) {
            final int bucket = lookupBucket(
                    channel,
                    record,
                    header,
                    metadata.fieldId(termIndex),
                    metadata.termHashHigh(termIndex),
                    metadata.termHashLow(termIndex));
            if (bucket == MISSING_BUCKET) {
                throw corrupt("Persistent field-term full-hash sidecar is missing source metadata.");
            }
            readRecord(channel, record, bucket);
            if (record.getInt(RECORD_TERM_INDEX_OFFSET) != termIndex
                    || record.getInt(RECORD_FIELD_ID_OFFSET) != metadata.fieldId(termIndex)
                    || record.getLong(RECORD_HASH_HIGH_OFFSET) != metadata.termHashHigh(termIndex)
                    || record.getLong(RECORD_HASH_LOW_OFFSET) != metadata.termHashLow(termIndex)
                    || record.getInt(RECORD_POSTING_COUNT_OFFSET) != metadata.postingCount(termIndex)
                    || record.getInt(RECORD_FIRST_SLICE_OFFSET) != metadata.firstSliceIndex(termIndex)
                    || record.getInt(RECORD_SLICE_COUNT_OFFSET) != metadata.sliceCount(termIndex)
                    || record.getInt(RECORD_LAYOUT_FLAGS_OFFSET) != metadata.layoutFlags()
                    || record.getInt(RECORD_CODEC_FLAGS_OFFSET) != metadata.codecFlags()) {
                throw corrupt("Persistent field-term full-hash sidecar metadata coverage is invalid.");
            }
        }
    }

    private static int lookupBucket(
            final FileChannel channel,
            final ByteBuffer record,
            final Header header,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) throws IOException {
        int bucket = bucketFor(fieldId, termHashHigh, termHashLow, header.bucketCount);
        for (int probe = 0; probe < header.maximumProbeCount && bucket < header.physicalBucketCount; probe++) {
            readRecord(channel, record, bucket);
            final int kind = record.getInt(RECORD_KIND_OFFSET);
            if (kind == RECORD_KIND_EMPTY) {
                validateEmptyRecord(record, 0);
                return MISSING_BUCKET;
            }
            if (kind == RECORD_KIND_OCCUPIED) {
                validateOccupiedRecord(record, 0, header);
                if (sameKey(record, 0, fieldId, termHashHigh, termHashLow)) {
                    return bucket;
                }
            } else {
                throw corrupt("Persistent field-term full-hash sidecar record kind is invalid.");
            }
            bucket++;
        }
        return MISSING_BUCKET;
    }

    private static void readRecord(
            final FileChannel channel,
            final ByteBuffer record,
            final int bucket) throws IOException {
        record.clear();
        ResidentPersistentIo.readFully(channel, record, recordOffset(bucket));
    }

    private static void validateRecords(final ByteBuffer buffer, final Header header) {
        int occupied = 0;
        for (int bucket = 0; bucket < header.physicalBucketCount; bucket++) {
            final int offset = recordBufferOffset(bucket);
            final int kind = buffer.getInt(offset + RECORD_KIND_OFFSET);
            if (kind == RECORD_KIND_EMPTY) {
                if (bucket >= header.bucketCount) {
                    throw corrupt("Persistent field-term full-hash sidecar tail record is empty.");
                }
                validateEmptyRecord(buffer, offset);
            } else if (kind == RECORD_KIND_OCCUPIED) {
                validateOccupiedRecord(buffer, offset, header);
                final int resolved = lookupBucket(buffer, header, fieldIdAt(buffer, offset), hashHighAt(buffer, offset),
                        hashLowAt(buffer, offset));
                if (resolved != bucket) {
                    throw corrupt("Persistent field-term full-hash sidecar probing invariant is invalid.");
                }
                occupied++;
            } else {
                throw corrupt("Persistent field-term full-hash sidecar record kind is invalid.");
            }
        }
        if (occupied != header.termCount) {
            throw corrupt("Persistent field-term full-hash sidecar occupied record count is invalid.");
        }
    }

    private static void validateEmptyRecord(final ByteBuffer buffer, final int offset) {
        for (int byteOffset = Integer.BYTES; byteOffset < RECORD_BYTES; byteOffset += Integer.BYTES) {
            if (buffer.getInt(offset + byteOffset) != 0) {
                throw corrupt("Persistent field-term full-hash sidecar empty record has non-zero data.");
            }
        }
    }

    private static void validateOccupiedRecord(
            final ByteBuffer buffer,
            final int offset,
            final Header header) {
        validateNonNegative(buffer.getInt(offset + RECORD_FIELD_ID_OFFSET), "field id");
        validatePositive(buffer.getInt(offset + RECORD_POSTING_COUNT_OFFSET), "posting count");
        final int firstSliceIndex = buffer.getInt(offset + RECORD_FIRST_SLICE_OFFSET);
        final int sliceCount = buffer.getInt(offset + RECORD_SLICE_COUNT_OFFSET);
        if (sliceCount <= 0 || firstSliceIndex < 0) {
            throw corrupt("Persistent field-term full-hash sidecar slice binding is invalid.");
        }
        try {
            Math.addExact(firstSliceIndex, sliceCount);
        } catch (final ArithmeticException exception) {
            throw corrupt("Persistent field-term full-hash sidecar slice binding overflows.", exception);
        }
        validateNonNegative(buffer.getInt(offset + RECORD_LAYOUT_FLAGS_OFFSET), "layout flags");
        validateNonNegative(buffer.getInt(offset + RECORD_CODEC_FLAGS_OFFSET), "codec flags");
        final int termIndex = validateNonNegative(buffer.getInt(offset + RECORD_TERM_INDEX_OFFSET), "term index");
        if (termIndex >= header.termCount) {
            throw corrupt("Persistent field-term full-hash sidecar term index is outside term count.");
        }
        if (buffer.getInt(offset + RECORD_SKIP_BINDING_OFFSET_OFFSET) != 0
                || buffer.getInt(offset + RECORD_SKIP_BINDING_COUNT_OFFSET) != 0) {
            throw corrupt("Persistent field-term full-hash sidecar skip binding fields must be zero.");
        }
        if (buffer.getInt(offset + RECORD_RESERVED_A_OFFSET) != 0
                || buffer.getInt(offset + RECORD_RESERVED_B_OFFSET) != 0) {
            throw corrupt("Persistent field-term full-hash sidecar occupied record has non-zero reserved fields.");
        }
    }

    private static int lookupBucket(
            final ByteBuffer buffer,
            final Header header,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        int bucket = bucketFor(fieldId, termHashHigh, termHashLow, header.bucketCount);
        for (int probe = 0; probe < header.maximumProbeCount && bucket < header.physicalBucketCount; probe++) {
            final int offset = recordBufferOffset(bucket);
            final int kind = buffer.getInt(offset + RECORD_KIND_OFFSET);
            if (kind == RECORD_KIND_EMPTY) {
                return MISSING_BUCKET;
            }
            if (kind == RECORD_KIND_OCCUPIED && sameKey(buffer, offset, fieldId, termHashHigh, termHashLow)) {
                return bucket;
            }
            bucket++;
        }
        return MISSING_BUCKET;
    }

    private static int bucketFor(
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

    private static boolean sameKey(
            final ByteBuffer buffer,
            final int offset,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        return fieldIdAt(buffer, offset) == fieldId
                && hashHighAt(buffer, offset) == termHashHigh
                && hashLowAt(buffer, offset) == termHashLow;
    }

    private static int fieldIdAt(final ByteBuffer buffer, final int offset) {
        return buffer.getInt(offset + RECORD_FIELD_ID_OFFSET);
    }

    private static long hashHighAt(final ByteBuffer buffer, final int offset) {
        return buffer.getLong(offset + RECORD_HASH_HIGH_OFFSET);
    }

    private static long hashLowAt(final ByteBuffer buffer, final int offset) {
        return buffer.getLong(offset + RECORD_HASH_LOW_OFFSET);
    }

    private static long recordOffset(final int bucket) {
        return Math.addExact((long) HEADER_BYTES, Math.multiplyExact((long) bucket, (long) RECORD_BYTES));
    }

    private static int recordBufferOffset(final int bucket) {
        return Math.toIntExact(recordOffset(bucket));
    }

    private static void validateBucketCount(final int bucketCount) {
        if (bucketCount <= 0) {
            throw new IllegalArgumentException("bucketCount must be positive: " + bucketCount);
        }
        fileLengthForBucketCount(bucketCount);
    }

    private static void validateBucketCountForRead(final int bucketCount) {
        if (bucketCount <= 0) {
            throw corrupt("Persistent field-term full-hash sidecar bucket count must be positive.");
        }
    }

    private static void validateFixedCode(final int actual, final int expected, final String name) {
        if (actual != expected) {
            throw corrupt("Persistent field-term full-hash sidecar " + name + " is not supported.");
        }
    }

    private static int validatePositive(final int value, final String name) {
        if (value <= 0) {
            throw corrupt("Persistent field-term full-hash sidecar " + name + " must be positive.");
        }
        return value;
    }

    private static int validateNonNegative(final int value, final String name) {
        if (value < 0) {
            throw corrupt("Persistent field-term full-hash sidecar " + name + " is negative.");
        }
        return value;
    }

    private static long crc32c(final byte[] bytes, final int offset, final int length) {
        final CRC32C checksum = new CRC32C();
        checksum.update(bytes, offset, length);
        return checksum.getValue();
    }

    static int bucketCountForTermCount(final int termCount, final int loadFactorPercent) {
        if (termCount < 0) {
            throw new IllegalArgumentException("termCount must be non-negative: " + termCount);
        }
        validateLoadFactorPercent(loadFactorPercent);
        if (termCount == 0) {
            return 0;
        }
        final long requiredBuckets = Math.divideExact(
                Math.addExact(Math.multiplyExact((long) termCount, 100L), (long) loadFactorPercent - 1L),
                (long) loadFactorPercent);
        if (requiredBuckets > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("termCount requires too many full-hash buckets.");
        }
        return Math.toIntExact(requiredBuckets);
    }

    static long fileLengthForBucketCount(final int bucketCount) {
        if (bucketCount <= 0) {
            throw new IllegalArgumentException("bucketCount must be positive: " + bucketCount);
        }
        final long recordBytes = Math.multiplyExact((long) bucketCount, (long) RECORD_BYTES);
        return Math.addExact(Math.addExact((long) HEADER_BYTES, recordBytes), (long) FOOTER_BYTES);
    }

    static int maximumPhysicalBucketCountForTermCount(final int baseBucketCount, final int termCount) {
        validateBucketCount(baseBucketCount);
        if (termCount <= 0) {
            throw new IllegalArgumentException("termCount must be positive: " + termCount);
        }
        return physicalBucketCount(baseBucketCount, termCount);
    }

    private static int physicalBucketCount(final int baseBucketCount, final int tailRecordCount) {
        try {
            return Math.addExact(baseBucketCount, tailRecordCount);
        } catch (final ArithmeticException exception) {
            throw new IllegalArgumentException("Full-hash physical bucket count exceeds supported bounds.", exception);
        }
    }

    static int maximumTermCountForFileBytes(final int loadFactorPercent, final long maximumFileBytes) {
        validateLoadFactorPercent(loadFactorPercent);
        if (maximumFileBytes < Math.addExact((long) HEADER_BYTES, Math.addExact((long) RECORD_BYTES, (long) FOOTER_BYTES))) {
            return 0;
        }
        final long availableRecordBytes = maximumFileBytes - (long) HEADER_BYTES - (long) FOOTER_BYTES;
        final long bucketCount = availableRecordBytes / (long) RECORD_BYTES;
        return Math.toIntExact((bucketCount * (long) loadFactorPercent) / 100L);
    }

    private static void validateLoadFactorPercent(final int loadFactorPercent) {
        if (loadFactorPercent <= 0 || loadFactorPercent >= 100) {
            throw new IllegalArgumentException("loadFactorPercent must be in the range 1..99: " + loadFactorPercent);
        }
    }

    private static void validateBuildParameters(
            final int bucketCount,
            final int maximumProbeCount,
            final int termCount) {
        validateBucketCount(bucketCount);
        if (termCount <= 0) {
            throw new IllegalArgumentException("A full-hash field-term sidecar must contain at least one record.");
        }
        if (termCount > bucketCount) {
            throw new IllegalArgumentException("termCount must not exceed bucketCount.");
        }
        if (maximumProbeCount <= 0 || maximumProbeCount > bucketCount || maximumProbeCount > MAXIMUM_PROBE_COUNT) {
            throw new IllegalArgumentException(
                    "maximumProbeCount must be in the range 1..min(bucketCount, maximum supported probe count).");
        }
    }

    private static void deleteDirectoryContentsAndDirectory(final Path directory) throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        IOException failure = null;
        try (java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            for (final Path child : stream) {
                try {
                    Files.deleteIfExists(child);
                } catch (final IOException exception) {
                    if (failure == null) {
                        failure = exception;
                    } else {
                        failure.addSuppressed(exception);
                    }
                }
            }
        }
        try {
            Files.deleteIfExists(directory);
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

    private record ScratchDirectory(Path path) implements AutoCloseable {

        static ScratchDirectory create(final Path parent, final String prefix) throws IOException {
            return new ScratchDirectory(Files.createTempDirectory(parent, prefix));
        }

        @Override
        public void close() throws IOException {
            deleteDirectoryContentsAndDirectory(this.path);
        }
    }

    private record PlacementCounts(int baseOccupiedCount, int tailRecordCount) {

        PlacementCounts {
            if (baseOccupiedCount < 0 || tailRecordCount < 0) {
                throw new IllegalStateException("Full-hash placement counts must be non-negative.");
            }
        }
    }

    private static void validateRecordFields(
            final int fieldId,
            final int postingCount,
            final int firstSliceIndex,
            final int sliceCount,
            final int layoutFlags,
            final int codecFlags,
            final int termIndex,
            final int skipBindingOffset,
            final int skipBindingCount,
            final int termCount) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        if (postingCount <= 0) {
            throw new IllegalArgumentException("postingCount must be positive: " + postingCount);
        }
        if (firstSliceIndex < 0) {
            throw new IllegalArgumentException("firstSliceIndex must be non-negative: " + firstSliceIndex);
        }
        if (sliceCount <= 0) {
            throw new IllegalArgumentException("sliceCount must be positive: " + sliceCount);
        }
        try {
            Math.addExact(firstSliceIndex, sliceCount);
        } catch (final ArithmeticException exception) {
            throw new IllegalArgumentException("firstSliceIndex plus sliceCount must not overflow.", exception);
        }
        if (layoutFlags < 0 || codecFlags < 0) {
            throw new IllegalArgumentException("layoutFlags and codecFlags must be non-negative.");
        }
        if (termIndex < 0 || termIndex >= termCount) {
            throw new IllegalArgumentException("termIndex must be within the sidecar term count: " + termIndex);
        }
        if (skipBindingOffset != 0 || skipBindingCount != 0) {
            throw new IllegalArgumentException("Full-hash sidecar current format requires zero skip binding fields.");
        }
    }

    private static void validateMetadataSource(final FieldTermMetadataSource metadata) {
        final int termCount = metadata.termCount();
        if (termCount < 0) {
            throw new IllegalArgumentException("Field-term sidecar metadata term count must be non-negative.");
        }
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            validateRecordFields(
                    metadata.fieldId(termIndex),
                    metadata.postingCount(termIndex),
                    metadata.firstSliceIndex(termIndex),
                    metadata.sliceCount(termIndex),
                    metadata.layoutFlags(),
                    metadata.codecFlags(),
                    termIndex,
                    0,
                    0,
                    termCount);
        }
        if (termCount <= 1) {
            return;
        }
        int previousFieldId = metadata.fieldId(0);
        long previousHashHigh = metadata.termHashHigh(0);
        long previousHashLow = metadata.termHashLow(0);
        for (int termIndex = 1; termIndex < termCount; termIndex++) {
            final int fieldId = metadata.fieldId(termIndex);
            final long hashHigh = metadata.termHashHigh(termIndex);
            final long hashLow = metadata.termHashLow(termIndex);
            final int comparison = compareFieldTermKey(
                    previousFieldId,
                    previousHashHigh,
                    previousHashLow,
                    fieldId,
                    hashHigh,
                    hashLow);
            if (comparison == 0) {
                throw new IllegalArgumentException("Field-term sidecar metadata contains duplicate FieldTermKey entries.");
            }
            if (comparison > 0) {
                throw new IllegalArgumentException("Field-term sidecar metadata must be sorted by FieldTermKey.");
            }
            previousFieldId = fieldId;
            previousHashHigh = hashHigh;
            previousHashLow = hashLow;
        }
    }

    private static int compareFieldTermKey(
            final int leftFieldId,
            final long leftHashHigh,
            final long leftHashLow,
            final int rightFieldId,
            final long rightHashHigh,
            final long rightHashLow) {
        int comparison = Integer.compare(leftFieldId, rightFieldId);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Long.compare(leftHashHigh, rightHashHigh);
        if (comparison != 0) {
            return comparison;
        }
        return Long.compare(leftHashLow, rightHashLow);
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }

    private static CorruptBarrelException corrupt(final String message, final Throwable cause) {
        return new CorruptBarrelException(message, cause);
    }

    record OwnerBinding(long barrelId, long barrelGeneration, long gdbbLength, long gdbbCrc32c) {

        OwnerBinding {
            ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
            ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
            if (gdbbLength < 0L) {
                throw new IllegalArgumentException("gdbbLength must be non-negative: " + gdbbLength);
            }
            ResidentPersistentFormat.validateCrc32c("gdbbCrc32c", gdbbCrc32c);
        }
    }

    record LookupRecord(
            int fieldId,
            long termHashHigh,
            long termHashLow,
            int postingCount,
            int firstSliceIndex,
            int sliceCount,
            int layoutFlags,
            int codecFlags,
            int termIndex,
            int skipBindingOffset,
            int skipBindingCount) {

        void validate(final int termCount) {
            validateRecordFields(
                    this.fieldId,
                    this.postingCount,
                    this.firstSliceIndex,
                    this.sliceCount,
                    this.layoutFlags,
                    this.codecFlags,
                    this.termIndex,
                    this.skipBindingOffset,
                    this.skipBindingCount,
                    termCount);
        }
    }

    interface FieldTermMetadataSource {

        int termCount();

        int fieldId(int termIndex);

        long termHashHigh(int termIndex);

        long termHashLow(int termIndex);

        int postingCount(int termIndex);

        int firstSliceIndex(int termIndex);

        int sliceCount(int termIndex);

        int layoutFlags();

        int codecFlags();
    }

    record ResidentPersistentFieldTermMetadata(
            int[] fieldIds,
            long[] termHashHighs,
            long[] termHashLows,
            int[] postingCounts,
            int[] firstSliceIndexes,
            int[] sliceCounts,
            int layoutFlags,
            int codecFlags) implements FieldTermMetadataSource {

        ResidentPersistentFieldTermMetadata {
            fieldIds = Objects.requireNonNull(fieldIds, "fieldIds").clone();
            termHashHighs = Objects.requireNonNull(termHashHighs, "termHashHighs").clone();
            termHashLows = Objects.requireNonNull(termHashLows, "termHashLows").clone();
            postingCounts = Objects.requireNonNull(postingCounts, "postingCounts").clone();
            firstSliceIndexes = Objects.requireNonNull(firstSliceIndexes, "firstSliceIndexes").clone();
            sliceCounts = Objects.requireNonNull(sliceCounts, "sliceCounts").clone();
            final int termCount = fieldIds.length;
            if (termCount != termHashHighs.length
                    || termCount != termHashLows.length
                    || termCount != postingCounts.length
                    || termCount != firstSliceIndexes.length
                    || termCount != sliceCounts.length) {
                throw new IllegalArgumentException("Field-term sidecar metadata arrays must have equal lengths.");
            }
            if (layoutFlags < 0 || codecFlags < 0) {
                throw new IllegalArgumentException("layoutFlags and codecFlags must be non-negative.");
            }
            for (int termIndex = 0; termIndex < termCount; termIndex++) {
                validateRecordFields(
                        fieldIds[termIndex],
                        postingCounts[termIndex],
                        firstSliceIndexes[termIndex],
                        sliceCounts[termIndex],
                        layoutFlags,
                        codecFlags,
                        termIndex,
                        0,
                        0,
                        termCount);
            }
        }

        @Override
        public int termCount() {
            return this.fieldIds.length;
        }

        @Override
        public int fieldId(final int termIndex) {
            return this.fieldIds[termIndex];
        }

        @Override
        public long termHashHigh(final int termIndex) {
            return this.termHashHighs[termIndex];
        }

        @Override
        public long termHashLow(final int termIndex) {
            return this.termHashLows[termIndex];
        }

        @Override
        public int postingCount(final int termIndex) {
            return this.postingCounts[termIndex];
        }

        @Override
        public int firstSliceIndex(final int termIndex) {
            return this.firstSliceIndexes[termIndex];
        }

        @Override
        public int sliceCount(final int termIndex) {
            return this.sliceCounts[termIndex];
        }

        @Override
        public int layoutFlags() {
            return this.layoutFlags;
        }

        @Override
        public int codecFlags() {
            return this.codecFlags;
        }
    }

    private static final class DescriptorChannelLease implements AutoCloseable {

        private final FileChannel channel;
        private boolean transferred;

        DescriptorChannelLease(final FileChannel channel) {
            this.channel = Objects.requireNonNull(channel, "channel");
        }

        void transferOwnership() {
            this.transferred = true;
        }

        @Override
        public void close() throws IOException {
            if (!this.transferred) {
                this.channel.close();
            }
        }
    }

    static final class Descriptor implements ResidentFieldTermKeyFullHashLookup {

        private final byte[] bytes;
        private final ByteBuffer buffer;
        private final FileChannel channel;
        private final ByteBuffer recordBuffer;
        private final Header header;
        private final ReentrantLock lock;
        private int cachedBucket;
        private boolean closed;

        Descriptor(final byte[] bytes, final Header header) {
            this.bytes = bytes.clone();
            this.buffer = ByteBuffer.wrap(this.bytes).order(ByteOrder.LITTLE_ENDIAN);
            this.channel = null;
            this.recordBuffer = null;
            this.header = Objects.requireNonNull(header, "header");
            this.lock = new ReentrantLock();
            this.cachedBucket = MISSING_BUCKET;
        }

        Descriptor(final FileChannel channel, final Header header) {
            this.bytes = null;
            this.buffer = null;
            this.channel = Objects.requireNonNull(channel, "channel");
            this.recordBuffer = ResidentPersistentIo.littleEndianBuffer(RECORD_BYTES);
            this.header = Objects.requireNonNull(header, "header");
            this.lock = new ReentrantLock();
            this.cachedBucket = MISSING_BUCKET;
        }

        @Override
        public int lookupBucket(final int fieldId, final long termHashHigh, final long termHashLow) {
            if (fieldId < 0) {
                return ResidentFieldTermKeyFullHashLookup.MISSING_BUCKET;
            }
            this.lock.lock();
            try {
                if (this.channel == null) {
                    return ResidentPersistentFieldTermFullHashSidecar.lookupBucket(
                            this.buffer,
                            this.header,
                            fieldId,
                            termHashHigh,
                            termHashLow);
                }
                ensureOpen();
                try {
                    final int bucket = ResidentPersistentFieldTermFullHashSidecar.lookupBucket(
                            this.channel,
                            this.recordBuffer,
                            this.header,
                            fieldId,
                            termHashHigh,
                            termHashLow);
                    this.cachedBucket = bucket;
                    return bucket;
                } catch (final IOException exception) {
                    throw new UncheckedIOException("Persistent field-term full-hash sidecar lookup failed.", exception);
                }
            } finally {
                this.lock.unlock();
            }
        }

        @Override
        public int termCount() {
            return this.header.termCount();
        }

        @Override
        public int bucketCount() {
            return this.header.physicalBucketCount();
        }

        @Override
        public int fieldIdAtBucket(final int bucket) {
            return intAtBucket(bucket, RECORD_FIELD_ID_OFFSET);
        }

        @Override
        public long termHashHighAtBucket(final int bucket) {
            return longAtBucket(bucket, RECORD_HASH_HIGH_OFFSET);
        }

        @Override
        public long termHashLowAtBucket(final int bucket) {
            return longAtBucket(bucket, RECORD_HASH_LOW_OFFSET);
        }

        @Override
        public int postingCountAtBucket(final int bucket) {
            return intAtBucket(bucket, RECORD_POSTING_COUNT_OFFSET);
        }

        @Override
        public int firstSliceIndexAtBucket(final int bucket) {
            return intAtBucket(bucket, RECORD_FIRST_SLICE_OFFSET);
        }

        @Override
        public int sliceCountAtBucket(final int bucket) {
            return intAtBucket(bucket, RECORD_SLICE_COUNT_OFFSET);
        }

        int layoutFlagsAtBucket(final int bucket) {
            return intAtBucket(bucket, RECORD_LAYOUT_FLAGS_OFFSET);
        }

        int codecFlagsAtBucket(final int bucket) {
            return intAtBucket(bucket, RECORD_CODEC_FLAGS_OFFSET);
        }

        @Override
        public int termIndexAtBucket(final int bucket) {
            return intAtBucket(bucket, RECORD_TERM_INDEX_OFFSET);
        }

        @Override
        public int runtimeBytes() {
            if (this.bytes != null) {
                return this.bytes.length;
            }
            return HEADER_BYTES + FOOTER_BYTES + RECORD_BYTES;
        }

        @Override
        public long persistentBytes() {
            return this.channel == null ? 0L : this.header.totalLength();
        }

        byte[] bytesCopy() {
            if (this.bytes == null) {
                throw new IllegalStateException("File-backed full-hash descriptor does not expose a heap byte image.");
            }
            return this.bytes.clone();
        }

        Header header() {
            return this.header;
        }

        @Override
        public void close() throws IOException {
            this.lock.lock();
            try {
                this.closed = true;
                if (this.channel != null) {
                    this.channel.close();
                }
            } finally {
                this.lock.unlock();
            }
        }

        private int intAtBucket(final int bucket, final int relativeOffset) {
            this.lock.lock();
            try {
                validateBucket(bucket);
                if (this.channel != null) {
                    loadRecord(bucket);
                    return this.recordBuffer.getInt(relativeOffset);
                }
                return this.buffer.getInt(recordBufferOffset(bucket) + relativeOffset);
            } finally {
                this.lock.unlock();
            }
        }

        private long longAtBucket(final int bucket, final int relativeOffset) {
            this.lock.lock();
            try {
                validateBucket(bucket);
                if (this.channel != null) {
                    loadRecord(bucket);
                    return this.recordBuffer.getLong(relativeOffset);
                }
                return this.buffer.getLong(recordBufferOffset(bucket) + relativeOffset);
            } finally {
                this.lock.unlock();
            }
        }

        private void validateBucket(final int bucket) {
            ensureOpen();
            if (bucket < 0 || bucket >= this.header.physicalBucketCount()) {
                throw new IllegalArgumentException("bucket is outside the sidecar bucket table: " + bucket);
            }
        }

        private void loadRecord(final int bucket) {
            if (this.cachedBucket == bucket) {
                return;
            }
            try {
                readRecord(this.channel, this.recordBuffer, bucket);
                this.cachedBucket = bucket;
            } catch (final IOException exception) {
                throw new UncheckedIOException("Persistent field-term full-hash sidecar bucket read failed.", exception);
            }
        }

        private void ensureOpen() {
            if (this.closed) {
                throw new IllegalStateException("Persistent field-term full-hash sidecar descriptor is closed.");
            }
        }
    }

    record Header(
            long totalLength,
            long footerOffset,
            int bucketCount,
            int physicalBucketCount,
            int termCount,
            int maximumProbeCount,
            long policyFingerprint) {
    }
}
