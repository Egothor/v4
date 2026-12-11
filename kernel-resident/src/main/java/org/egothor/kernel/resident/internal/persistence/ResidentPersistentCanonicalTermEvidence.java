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
import java.util.Objects;
import java.util.zip.CRC32C;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidence;

/**
 * Encoder and validator for the optional `.gdbb` canonical term evidence region.
 *
 * <p>The region is owner-bound to one published barrel generation. Encoding records the barrel
 * identity, term-hash evidence, and compact byte arena offsets so later reopening can validate the
 * owner and term ordering without materializing all canonical bytes eagerly. Validation rejects
 * malformed ownership metadata, non-compact arenas, and reserved-field corruption before the
 * descriptor is exposed to cursor consumers.</p>
 */
final class ResidentPersistentCanonicalTermEvidence {

    static final int MAGIC = 0x47444245;
    static final int VERSION = 2;
    static final int HEADER_BYTES = 64;
    static final int ENTRY_BYTES = 40;

    private static final int COMPARE_BUFFER_BYTES = 4096;

    private ResidentPersistentCanonicalTermEvidence() {
    }

    static byte[] toBytes(
            final long barrelId,
            final long barrelGeneration,
            final ResidentCanonicalTermEvidence evidence,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(evidence, "evidence");
        Objects.requireNonNull(bounds, "bounds");
        final int entryCount = evidence.count();
        if (entryCount == 0) {
            return new byte[0];
        }
        final int arenaLength = evidence.byteArenaLength();
        bounds.validateCanonicalTermEvidenceEntryCount(entryCount);
        bounds.validateCanonicalTermEvidenceBytes(arenaLength);
        final AnalyzerId[] analyzerTable = ResidentPersistentAnalyzerIdTable.uniqueFrom(evidence);
        final long analyzerTableLength = Math.multiplyExact((long) analyzerTable.length, (long) AnalyzerId.BYTE_LENGTH);
        final long entryTableOffset = Math.addExact((long) HEADER_BYTES, analyzerTableLength);
        final long entriesLength = Math.multiplyExact((long) entryCount, (long) ENTRY_BYTES);
        final long arenaOffset = Math.addExact(entryTableOffset, entriesLength);
        final long totalLength = Math.addExact(arenaOffset, (long) arenaLength);
        if (totalLength > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Canonical term evidence region is outside the supported heap range.");
        }
        final ByteBuffer buffer = ByteBuffer.allocate((int) totalLength).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(MAGIC);
        buffer.putInt(VERSION);
        buffer.putInt(ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        buffer.putInt(HEADER_BYTES);
        buffer.putLong(barrelId);
        buffer.putLong(barrelGeneration);
        buffer.putInt(entryCount);
        buffer.putInt(ENTRY_BYTES);
        buffer.putInt(arenaLength);
        buffer.putInt(analyzerTable.length);
        buffer.putLong(HEADER_BYTES);
        buffer.putLong(entryTableOffset);
        ResidentPersistentAnalyzerIdTable.writeTable(buffer, analyzerTable);
        int expectedOffset = 0;
        for (int index = 0; index < entryCount; index++) {
            final int offset = evidence.byteOffsetAt(index);
            final int length = evidence.byteLengthAt(index);
            if (offset != expectedOffset) {
                throw new IllegalArgumentException("Canonical term evidence byte arena must be compact in entry order.");
            }
            buffer.putInt(evidence.fieldIdAt(index));
            buffer.putInt(ResidentPersistentAnalyzerIdTable.ordinalOf(analyzerTable, evidence.analyzerIdAt(index)));
            buffer.putLong(evidence.hashHighAt(index));
            buffer.putLong(evidence.hashLowAt(index));
            buffer.putInt(offset);
            buffer.putInt(length);
            buffer.putInt(0);
            buffer.putInt(0);
            expectedOffset = Math.addExact(expectedOffset, length);
        }
        if (expectedOffset != arenaLength) {
            throw new IllegalArgumentException("Canonical term evidence byte arena length does not match entries.");
        }
        buffer.put(evidence.byteArenaCopy());
        return buffer.array();
    }

    static int encodedLength(final ResidentCanonicalTermEvidence evidence) {
        Objects.requireNonNull(evidence, "evidence");
        final int entryCount = evidence.count();
        if (entryCount == 0) {
            return 0;
        }
        final long analyzerTableLength = Math.multiplyExact(
                (long) ResidentPersistentAnalyzerIdTable.uniqueFrom(evidence).length,
                (long) AnalyzerId.BYTE_LENGTH);
        final long entriesLength = Math.multiplyExact((long) entryCount, (long) ENTRY_BYTES);
        final long totalLength = Math.addExact(Math.addExact(Math.addExact((long) HEADER_BYTES, analyzerTableLength), entriesLength),
                (long) evidence.byteArenaLength());
        if (totalLength > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Canonical term evidence region is outside the supported heap range.");
        }
        return (int) totalLength;
    }

    static ResidentPersistentCanonicalTermEvidenceDescriptor readAndValidate(
            final Path file,
            final FileChannel channel,
            final ResidentPersistentRegion region,
            final long barrelId,
            final long barrelGeneration,
            final long expectedFileLength,
            final long expectedFileChecksumCrc32c,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        if (region == null) {
            return ResidentPersistentCanonicalTermEvidenceDescriptor.absent();
        }
        final ByteBuffer header = littleEndianBuffer(HEADER_BYTES);
        readFully(channel, header, region.offset());
        if (header.getInt(0) != MAGIC) {
            throw corrupt("Persistent canonical term evidence region has an invalid magic value.");
        }
        final int version = header.getInt(4);
        if (version != VERSION) {
            throw corrupt("Unsupported canonical term evidence region version: " + version);
        }
        ResidentPersistentFormat.validateByteOrderMarker(header.getInt(8));
        if (header.getInt(12) != HEADER_BYTES) {
            throw corrupt("Persistent canonical term evidence header length is invalid.");
        }
        if (header.getLong(16) != barrelId || header.getLong(24) != barrelGeneration) {
            throw corrupt("Persistent canonical term evidence owner does not match the barrel.");
        }
        final int entryCount = validateNonNegative("canonical term evidence entry count", header.getInt(32));
        if (header.getInt(36) != ENTRY_BYTES) {
            throw corrupt("Persistent canonical term evidence entry width is not supported.");
        }
        final int arenaLength = validateNonNegative("canonical term evidence byte arena length", header.getInt(40));
        final int analyzerCount = validateNonNegative("canonical term evidence analyzer count", header.getInt(44));
        final long analyzerTableOffset = header.getLong(48);
        final long entryTableOffset = header.getLong(56);
        bounds.validateCanonicalTermEvidenceEntryCount(entryCount);
        bounds.validateCanonicalTermEvidenceBytes(arenaLength);
        final long analyzerTableLength = Math.multiplyExact((long) analyzerCount, (long) AnalyzerId.BYTE_LENGTH);
        final long entryTableLength = Math.multiplyExact((long) entryCount, (long) ENTRY_BYTES);
        if (analyzerTableOffset != HEADER_BYTES
                || entryTableOffset != Math.addExact(analyzerTableOffset, analyzerTableLength)) {
            throw corrupt("Persistent canonical term evidence analyzer table bounds are invalid.");
        }
        final long expectedRegionLength = Math.addExact(Math.addExact(entryTableOffset, entryTableLength),
                (long) arenaLength);
        if (region.length() != expectedRegionLength) {
            throw corrupt("Persistent canonical term evidence region length is invalid.");
        }
        if (entryCount == 0 && arenaLength != 0) {
            throw corrupt("Persistent canonical term evidence byte arena must be empty when entry count is zero.");
        }
        if (entryCount > 0 && arenaLength == 0) {
            throw corrupt("Persistent canonical term evidence byte arena is empty for non-empty evidence.");
        }
        if (entryCount > 0 && analyzerCount == 0) {
            throw corrupt("Persistent canonical term evidence analyzer table is empty for non-empty evidence.");
        }
        final ByteBuffer analyzerBuffer = littleEndianBuffer(
                checkedIntLength(analyzerTableLength, "canonical evidence analyzer table"));
        readFully(channel, analyzerBuffer, region.offset() + analyzerTableOffset);
        final AnalyzerId[] analyzerTable = ResidentPersistentAnalyzerIdTable.readTable(
                analyzerBuffer,
                analyzerCount,
                "canonical evidence");
        final int[] fieldIds = new int[entryCount];
        final int[] analyzerOrdinals = new int[entryCount];
        final long[] hashHighs = new long[entryCount];
        final long[] hashLows = new long[entryCount];
        final int[] byteOffsets = new int[entryCount];
        final int[] byteLengths = new int[entryCount];
        final ByteBuffer entries = littleEndianBuffer(checkedIntLength(entryTableLength, "canonical evidence entries"));
        readFully(channel, entries, region.offset() + entryTableOffset);
        final long arenaOffset = region.offset() + entryTableOffset + entryTableLength;
        int expectedOffset = 0;
        final ByteBuffer left = ByteBuffer.allocate(COMPARE_BUFFER_BYTES);
        final ByteBuffer right = ByteBuffer.allocate(COMPARE_BUFFER_BYTES);
        for (int index = 0; index < entryCount; index++) {
            fieldIds[index] = validateNonNegative("canonical term evidence field id", entries.getInt());
            final int analyzerOrdinal = validateNonNegative("canonical term evidence analyzer ordinal", entries.getInt());
            if (analyzerOrdinal >= analyzerTable.length) {
                throw corrupt("Persistent canonical term evidence analyzer ordinal is outside the analyzer table.");
            }
            analyzerOrdinals[index] = analyzerOrdinal;
            hashHighs[index] = entries.getLong();
            hashLows[index] = entries.getLong();
            byteOffsets[index] = validateNonNegative("canonical term evidence byte offset", entries.getInt());
            byteLengths[index] = entries.getInt();
            if (entries.getInt() != 0 || entries.getInt() != 0) {
                throw corrupt("Persistent canonical term evidence entry has non-zero reserved fields.");
            }
            if (byteLengths[index] <= 0) {
                throw corrupt("Persistent canonical term evidence byte length must be positive.");
            }
            if (byteOffsets[index] != expectedOffset) {
                throw corrupt("Persistent canonical term evidence byte ranges must be compact in entry order.");
            }
            if (byteOffsets[index] > arenaLength - byteLengths[index]) {
                throw corrupt("Persistent canonical term evidence byte range is outside the arena.");
            }
            if (index > 0 && compareEntries(
                    channel,
                    arenaOffset,
                    fieldIds,
                    analyzerTable,
                    analyzerOrdinals,
                    hashHighs,
                    hashLows,
                    byteOffsets,
                    byteLengths,
                    index - 1,
                    index,
                    left,
                    right) >= 0) {
                throw corrupt("Persistent canonical term evidence entries are unsorted or duplicate.");
            }
            expectedOffset = Math.addExact(expectedOffset, byteLengths[index]);
        }
        if (expectedOffset != arenaLength) {
            throw corrupt("Persistent canonical term evidence entries do not cover the byte arena.");
        }
        // Same-scope hash collisions must be checked against the canonical byte arena because
        // exact prefix planning relies on stable term identity, not on the scan order alone.
        ResidentPersistentTermHashCollisionValidator.rejectSameScopeHashWithDifferentBytes(
                channel,
                arenaOffset,
                fieldIds,
                analyzerOrdinals,
                hashHighs,
                hashLows,
                byteOffsets,
                byteLengths,
                "Persistent canonical term evidence contains distinct canonical terms with the same term hash.");
        return new ResidentPersistentCanonicalTermEvidenceDescriptor(
                file,
                barrelId,
                barrelGeneration,
                expectedFileLength,
                expectedFileChecksumCrc32c,
                region.offset(),
                region.length(),
                entryCount,
                region.offset() + entryTableOffset,
                arenaOffset,
                arenaLength,
                fieldIds,
                analyzerTable,
                analyzerOrdinals,
                hashHighs,
                hashLows,
                byteOffsets,
                byteLengths);
    }

    static ResidentCanonicalTermEvidence materialize(
            final ResidentPersistentCanonicalTermEvidenceDescriptor descriptor) throws IOException {
        Objects.requireNonNull(descriptor, "descriptor");
        if (!descriptor.present()) {
            return ResidentCanonicalTermEvidence.EMPTY;
        }
        final byte[] arena = new byte[descriptor.arenaLength()];
        try (FileChannel channel = descriptor.openValidatedChannel()) {
            final ByteBuffer buffer = ByteBuffer.wrap(arena);
            readFully(channel, buffer, descriptor.arenaOffset());
        }
        return new ResidentCanonicalTermEvidence(
                descriptor.fieldIds(),
                descriptor.analyzerIds(),
                descriptor.hashHighs(),
                descriptor.hashLows(),
                descriptor.byteOffsets(),
                descriptor.byteLengths(),
                arena);
    }

    private static int compareEntries(
            final FileChannel channel,
            final long arenaOffset,
            final int[] fieldIds,
            final AnalyzerId[] analyzerTable,
            final int[] analyzerOrdinals,
            final long[] hashHighs,
            final long[] hashLows,
            final int[] byteOffsets,
            final int[] byteLengths,
            final int leftIndex,
            final int rightIndex,
            final ByteBuffer left,
            final ByteBuffer right) throws IOException {
        if (fieldIds[leftIndex] != fieldIds[rightIndex]) {
            return Integer.compare(fieldIds[leftIndex], fieldIds[rightIndex]);
        }
        final AnalyzerId leftAnalyzerId = analyzerTable[analyzerOrdinals[leftIndex]];
        final AnalyzerId rightAnalyzerId = analyzerTable[analyzerOrdinals[rightIndex]];
        final int analyzerComparison = leftAnalyzerId.compareTo(rightAnalyzerId);
        if (analyzerComparison != 0) {
            return analyzerComparison;
        }
        final int bytes = compareArenaBytes(
                channel,
                arenaOffset + byteOffsets[leftIndex],
                byteLengths[leftIndex],
                arenaOffset + byteOffsets[rightIndex],
                byteLengths[rightIndex],
                left,
                right);
        if (bytes != 0) {
            return bytes;
        }
        if (hashHighs[leftIndex] != hashHighs[rightIndex]) {
            return Long.compare(hashHighs[leftIndex], hashHighs[rightIndex]);
        }
        return Long.compare(hashLows[leftIndex], hashLows[rightIndex]);
    }

    private static int compareArenaBytes(
            final FileChannel channel,
            final long leftOffset,
            final int leftLength,
            final long rightOffset,
            final int rightLength,
            final ByteBuffer left,
            final ByteBuffer right) throws IOException {
        final int shared = Math.min(leftLength, rightLength);
        int compared = 0;
        while (compared < shared) {
            final int chunk = Math.min(left.capacity(), shared - compared);
            left.clear();
            right.clear();
            left.limit(chunk);
            right.limit(chunk);
            readFully(channel, left, leftOffset + compared);
            readFully(channel, right, rightOffset + compared);
            for (int index = 0; index < chunk; index++) {
                final int leftByte = left.get(index) & 0xff;
                final int rightByte = right.get(index) & 0xff;
                if (leftByte != rightByte) {
                    return leftByte < rightByte ? -1 : 1;
                }
            }
            compared += chunk;
        }
        return Integer.compare(leftLength, rightLength);
    }

    private static ByteBuffer littleEndianBuffer(final int bytes) {
        return ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static void readFully(final FileChannel channel, final ByteBuffer buffer, final long position)
            throws IOException {
        int bytesRead = 0;
        while (buffer.hasRemaining()) {
            final int read = channel.read(buffer, position + bytesRead);
            if (read < 0) {
                throw corrupt("Persistent canonical term evidence region is truncated.");
            }
            bytesRead += read;
        }
        buffer.flip();
    }

    private static int checkedIntLength(final long length, final String regionName) {
        if (length < 0L || length > Integer.MAX_VALUE) {
            throw corrupt("Persistent " + regionName + " length is outside the supported heap range.");
        }
        return (int) length;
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
                throw corrupt("Persistent canonical term evidence file is truncated during checksum validation.");
            }
            buffer.flip();
            checksum.update(buffer);
            remaining -= read;
            readPosition += read;
        }
        return checksum.getValue();
    }

    private static int validateNonNegative(final String name, final int value) {
        if (value < 0) {
            throw corrupt("Persistent " + name + " is negative.");
        }
        return value;
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }

    /**
     * Reopened canonical term evidence descriptor.
     */
    record ResidentPersistentCanonicalTermEvidenceDescriptor(
            Path file,
            long barrelId,
            long barrelGeneration,
            long expectedFileLength,
            long expectedFileChecksumCrc32c,
            long regionOffset,
            long regionLength,
            int entryCount,
            long entryTableOffset,
            long arenaOffset,
            int arenaLength,
            int[] fieldIds,
            AnalyzerId[] analyzerTable,
            int[] analyzerOrdinals,
            long[] hashHighs,
            long[] hashLows,
            int[] byteOffsets,
            int[] byteLengths) {

        private static final ResidentPersistentCanonicalTermEvidenceDescriptor ABSENT =
                new ResidentPersistentCanonicalTermEvidenceDescriptor(
                        null,
                        -1L,
                        -1L,
                        0L,
                        0L,
                        -1L,
                        0L,
                        0,
                        -1L,
                        -1L,
                        0,
                        new int[0],
                        new AnalyzerId[0],
                        new int[0],
                        new long[0],
                        new long[0],
                        new int[0],
                        new int[0]);

        ResidentPersistentCanonicalTermEvidenceDescriptor {
            if (entryCount < 0 || arenaLength < 0 || regionLength < 0L) {
                throw new IllegalArgumentException("Canonical term evidence descriptor contains a negative size.");
            }
            if (expectedFileLength < 0L) {
                throw new IllegalArgumentException("expectedFileLength must be non-negative: " + expectedFileLength);
            }
            ResidentPersistentFormat.validateCrc32c("expectedFileChecksumCrc32c", expectedFileChecksumCrc32c);
            fieldIds = Objects.requireNonNull(fieldIds, "fieldIds").clone();
            analyzerTable = Objects.requireNonNull(analyzerTable, "analyzerTable").clone();
            analyzerOrdinals = Objects.requireNonNull(analyzerOrdinals, "analyzerOrdinals").clone();
            hashHighs = Objects.requireNonNull(hashHighs, "hashHighs").clone();
            hashLows = Objects.requireNonNull(hashLows, "hashLows").clone();
            byteOffsets = Objects.requireNonNull(byteOffsets, "byteOffsets").clone();
            byteLengths = Objects.requireNonNull(byteLengths, "byteLengths").clone();
            if (fieldIds.length != entryCount || analyzerOrdinals.length != entryCount
                    || hashHighs.length != entryCount || hashLows.length != entryCount
                    || byteOffsets.length != entryCount || byteLengths.length != entryCount) {
                throw new IllegalArgumentException("Canonical term evidence descriptor array lengths do not match.");
            }
            validateAnalyzerTable(analyzerTable, entryCount);
            validateAnalyzerOrdinals(analyzerOrdinals, analyzerTable.length);
            if (entryCount > 0) {
                ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
                ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
                file = Objects.requireNonNull(file, "file");
                if (expectedFileLength == 0L) {
                    throw new IllegalArgumentException("Canonical term evidence descriptor requires a file length.");
                }
            }
        }

        static ResidentPersistentCanonicalTermEvidenceDescriptor absent() {
            return ABSENT;
        }

        boolean present() {
            return this.entryCount > 0;
        }

        int fieldIdAt(final int index) {
            checkIndex(index);
            return this.fieldIds[index];
        }

        AnalyzerId analyzerIdAt(final int index) {
            checkIndex(index);
            return this.analyzerTable[this.analyzerOrdinals[index]];
        }

        int analyzerOrdinalAt(final int index) {
            checkIndex(index);
            return this.analyzerOrdinals[index];
        }

        int analyzerOrdinalOf(final AnalyzerId analyzerId) {
            Objects.requireNonNull(analyzerId, "analyzerId");
            for (int index = 0; index < this.analyzerTable.length; index++) {
                if (this.analyzerTable[index].equals(analyzerId)) {
                    return index;
                }
            }
            return -1;
        }

        long hashHighAt(final int index) {
            checkIndex(index);
            return this.hashHighs[index];
        }

        long hashLowAt(final int index) {
            checkIndex(index);
            return this.hashLows[index];
        }

        int byteOffsetAt(final int index) {
            checkIndex(index);
            return this.byteOffsets[index];
        }

        int byteLengthAt(final int index) {
            checkIndex(index);
            return this.byteLengths[index];
        }

        @SuppressWarnings("PMD.UseTryWithResources")
        FileChannel openValidatedChannel() throws IOException {
            if (!present()) {
                throw new IllegalStateException("Canonical term evidence descriptor is absent.");
            }
            // The cursor must retain the exact channel that was checksum-validated.
            final FileChannel channel = FileChannel.open(this.file, StandardOpenOption.READ);
            boolean validated = false;
            try {
                if (channel.size() != this.expectedFileLength) {
                    throw corrupt("Persistent canonical term evidence file length changed after validation.");
                }
                if (crc32c(channel, 0L, this.expectedFileLength) != this.expectedFileChecksumCrc32c) {
                    throw corrupt("Persistent canonical term evidence file checksum changed after validation.");
                }
                validated = true;
                return channel;
            } finally {
                if (!validated) {
                    channel.close();
                }
            }
        }

        int copyBytes(final int index, final byte[] destination, final int offset) throws IOException {
            checkIndex(index);
            Objects.requireNonNull(destination, "destination");
            if (offset < 0 || offset > destination.length) {
                throw new IndexOutOfBoundsException("offset is outside the destination byte array.");
            }
            final int length = this.byteLengths[index];
            if (length > destination.length - offset) {
                throw new IndexOutOfBoundsException("Destination byte array does not have enough remaining capacity.");
            }
            if (Files.size(this.file) != this.expectedFileLength) {
                throw corrupt("Persistent canonical term evidence file length changed after validation.");
            }
            try (FileChannel channel = FileChannel.open(this.file, StandardOpenOption.READ)) {
                if (crc32c(channel, 0L, this.expectedFileLength) != this.expectedFileChecksumCrc32c) {
                    throw corrupt("Persistent canonical term evidence file checksum changed after validation.");
                }
                final ByteBuffer buffer = ByteBuffer.wrap(destination, offset, length);
                readFully(channel, buffer, this.arenaOffset + this.byteOffsets[index]);
            }
            return length;
        }

        public int[] fieldIds() {
            return this.fieldIds.clone();
        }

        public AnalyzerId[] analyzerIds() {
            final AnalyzerId[] values = new AnalyzerId[this.entryCount];
            for (int index = 0; index < values.length; index++) {
                values[index] = this.analyzerTable[this.analyzerOrdinals[index]];
            }
            return values;
        }

        public AnalyzerId[] analyzerTable() {
            return this.analyzerTable.clone();
        }

        public int[] analyzerOrdinals() {
            return this.analyzerOrdinals.clone();
        }

        public long[] hashHighs() {
            return this.hashHighs.clone();
        }

        public long[] hashLows() {
            return this.hashLows.clone();
        }

        public int[] byteOffsets() {
            return this.byteOffsets.clone();
        }

        public int[] byteLengths() {
            return this.byteLengths.clone();
        }

        private void checkIndex(final int index) {
            if (index < 0 || index >= this.entryCount) {
                throw new IndexOutOfBoundsException(
                        "Canonical term evidence index is outside the descriptor range: " + index);
            }
        }

        private static void validateAnalyzerTable(final AnalyzerId[] analyzerTable, final int entryCount) {
            if (entryCount > 0 && analyzerTable.length == 0) {
                throw new IllegalArgumentException("Canonical term evidence descriptor requires an analyzer table.");
            }
            for (int index = 0; index < analyzerTable.length; index++) {
                Objects.requireNonNull(analyzerTable[index], "analyzerTable[" + index + "]");
                for (int previous = 0; previous < index; previous++) {
                    if (analyzerTable[previous].equals(analyzerTable[index])) {
                        throw new IllegalArgumentException(
                                "Canonical term evidence descriptor analyzer table contains duplicates.");
                    }
                }
            }
        }

        private static void validateAnalyzerOrdinals(final int[] analyzerOrdinals, final int analyzerCount) {
            for (final int analyzerOrdinal : analyzerOrdinals) {
                if (analyzerOrdinal < 0 || analyzerOrdinal >= analyzerCount) {
                    throw new IllegalArgumentException(
                            "Canonical term evidence descriptor analyzer ordinal is outside the analyzer table.");
                }
            }
        }

    }
}
