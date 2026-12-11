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

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyLookupIndex;

/**
 * Binary codec for derived `.gdbdk` document-key lookup files.
 */
final class ResidentPersistentDocumentKeyIndexCodec {

    static final int VERSION = 1;
    static final int HEADER_BYTES = 80;
    static final int ENTRY_BYTES = 56;
    static final int FOOTER_MAGIC = 0x474B4654;

    private ResidentPersistentDocumentKeyIndexCodec() {
    }

    static byte[] toBytes(final ResidentDocumentKeyLookupIndex index) {
        Objects.requireNonNull(index, "index");
        final ResidentDocumentKeyLookupIndex.Entry[] entries = index.entriesCopy();
        int arenaLength = 0;
        for (final ResidentDocumentKeyLookupIndex.Entry entry : entries) {
            arenaLength = Math.addExact(arenaLength, entry.keyPolicyId().getBytes(StandardCharsets.UTF_8).length);
            arenaLength = Math.addExact(arenaLength, entry.normalizedKeyBytesCopy().length);
        }
        final int entriesLength = Math.multiplyExact(entries.length, ENTRY_BYTES);
        final long footerOffset = Math.addExact(Math.addExact(HEADER_BYTES, entriesLength), arenaLength);
        final long fileLength = Math.addExact(footerOffset, ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        final ByteBuffer body = ResidentPersistentIo.littleEndianBuffer(Math.toIntExact(footerOffset));
        body.putInt(ResidentPersistentFormat.DOCUMENT_KEY_INDEX_MAGIC);
        body.putInt(VERSION);
        body.putInt(ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        body.putInt(HEADER_BYTES);
        body.putLong(fileLength);
        body.putLong(index.barrelId());
        body.putLong(index.barrelGeneration());
        body.putInt(index.maxDoc());
        body.putInt(entries.length);
        body.putInt(ENTRY_BYTES);
        body.putInt(arenaLength);
        body.position(HEADER_BYTES);
        int arenaOffset = 0;
        for (final ResidentDocumentKeyLookupIndex.Entry entry : entries) {
            final byte[] policy = entry.keyPolicyId().getBytes(StandardCharsets.UTF_8);
            final byte[] key = entry.normalizedKeyBytesCopy();
            body.putLong(entry.keyHashHigh());
            body.putLong(entry.keyHashLow());
            body.putInt(entry.localDocId());
            body.putInt(arenaOffset);
            body.putInt(policy.length);
            arenaOffset = Math.addExact(arenaOffset, policy.length);
            body.putInt(arenaOffset);
            body.putInt(key.length);
            arenaOffset = Math.addExact(arenaOffset, key.length);
            body.putLong(0L);
            body.putLong(0L);
            body.putInt(0);
        }
        for (final ResidentDocumentKeyLookupIndex.Entry entry : entries) {
            body.put(entry.keyPolicyId().getBytes(StandardCharsets.UTF_8));
            body.put(entry.normalizedKeyBytesCopy());
        }
        final long checksum = ResidentPersistentIo.crc32c(body.array());
        final ByteBuffer file = ResidentPersistentIo.littleEndianBuffer(Math.toIntExact(fileLength));
        file.put(body.array());
        file.putInt(FOOTER_MAGIC);
        file.putInt(ResidentPersistentChecksumKind.CRC32C.code());
        file.putLong(0L);
        file.putLong(footerOffset);
        file.putLong(checksum);
        return file.array();
    }

    static ResidentDocumentKeyLookupIndex fromBytes(
            final byte[] bytes,
            final long expectedBarrelId,
            final long expectedBarrelGeneration,
            final int expectedMaxDoc) {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length < HEADER_BYTES + ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
            throw corrupt("Persistent document-key index file is truncated.");
        }
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(bytes.length);
        buffer.put(bytes);
        buffer.flip();
        if (buffer.getInt(0) != ResidentPersistentFormat.DOCUMENT_KEY_INDEX_MAGIC) {
            throw corrupt("Persistent document-key index file has an invalid magic value.");
        }
        if (buffer.getInt(4) != VERSION) {
            throw corrupt("Persistent document-key index version is not supported.");
        }
        ResidentPersistentFormat.validateByteOrderMarker(buffer.getInt(8));
        if (buffer.getInt(12) != HEADER_BYTES) {
            throw corrupt("Persistent document-key index header length is invalid.");
        }
        final long fileLength = buffer.getLong(16);
        if (fileLength != bytes.length) {
            throw corrupt("Persistent document-key index file length does not match header.");
        }
        final long barrelId = buffer.getLong(24);
        final long barrelGeneration = buffer.getLong(32);
        if (barrelId != expectedBarrelId || barrelGeneration != expectedBarrelGeneration) {
            throw corrupt("Persistent document-key index owner does not match manifest reference.");
        }
        final int maxDoc = buffer.getInt(40);
        if (maxDoc != expectedMaxDoc) {
            throw corrupt("Persistent document-key index maxDoc does not match barrel.");
        }
        final int entryCount = validateNonNegative(buffer.getInt(44), "entryCount");
        if (buffer.getInt(48) != ENTRY_BYTES) {
            throw corrupt("Persistent document-key index entry width is not supported.");
        }
        final int arenaLength = validateNonNegative(buffer.getInt(52), "arenaLength");
        final int entriesLength = Math.multiplyExact(entryCount, ENTRY_BYTES);
        final int arenaStart = Math.addExact(HEADER_BYTES, entriesLength);
        final int footerOffset = Math.addExact(arenaStart, arenaLength);
        if (Math.addExact(footerOffset, ResidentPersistentFormat.FOOTER_LENGTH_BYTES) != bytes.length) {
            throw corrupt("Persistent document-key index length does not match header counts.");
        }
        validateFooter(buffer, footerOffset);
        final ResidentDocumentKeyLookupIndex.Entry[] entries =
                new ResidentDocumentKeyLookupIndex.Entry[entryCount];
        ResidentDocumentKeyLookupIndex.Entry previous = null;
        buffer.position(HEADER_BYTES);
        for (int index = 0; index < entryCount; index++) {
            final long high = buffer.getLong();
            final long low = buffer.getLong();
            final int localDocId = buffer.getInt();
            final int policyOffset = buffer.getInt();
            final int policyLength = buffer.getInt();
            final int keyOffset = buffer.getInt();
            final int keyLength = buffer.getInt();
            final long reservedA = buffer.getLong();
            final long reservedB = buffer.getLong();
            final int reservedC = buffer.getInt();
            if (reservedA != 0L || reservedB != 0L || reservedC != 0) {
                throw corrupt("Persistent document-key index entry has non-zero reserved bits.");
            }
            validateRange(policyOffset, policyLength, arenaLength, "policy");
            validateRange(keyOffset, keyLength, arenaLength, "key");
            entries[index] = readEntry(
                    bytes,
                    arenaStart,
                    localDocId,
                    policyOffset,
                    policyLength,
                    keyOffset,
                    keyLength,
                    high,
                    low);
            if (previous != null && compareEntries(previous, entries[index]) > 0) {
                throw corrupt("Persistent document-key index entries are not sorted.");
            }
            previous = entries[index];
        }
        return new ResidentDocumentKeyLookupIndex(barrelId, barrelGeneration, maxDoc, entries);
    }

    private static ResidentDocumentKeyLookupIndex.Entry readEntry(
            final byte[] bytes,
            final int arenaStart,
            final int localDocId,
            final int policyOffset,
            final int policyLength,
            final int keyOffset,
            final int keyLength,
            final long high,
            final long low) {
        final String policy = new String(bytes, arenaStart + policyOffset, policyLength, StandardCharsets.UTF_8);
        final byte[] key = new byte[keyLength];
        System.arraycopy(bytes, arenaStart + keyOffset, key, 0, keyLength);
        return new ResidentDocumentKeyLookupIndex.Entry(localDocId, policy, high, low, key);
    }

    private static int compareEntries(
            final ResidentDocumentKeyLookupIndex.Entry left,
            final ResidentDocumentKeyLookupIndex.Entry right) {
        if (left.keyHashHigh() != right.keyHashHigh()) {
            return Long.compare(left.keyHashHigh(), right.keyHashHigh());
        }
        if (left.keyHashLow() != right.keyHashLow()) {
            return Long.compare(left.keyHashLow(), right.keyHashLow());
        }
        final int policyComparison = left.keyPolicyId().compareTo(right.keyPolicyId());
        if (policyComparison != 0) {
            return policyComparison;
        }
        final byte[] leftBytes = left.normalizedKeyBytesCopy();
        final byte[] rightBytes = right.normalizedKeyBytesCopy();
        final int limit = Math.min(leftBytes.length, rightBytes.length);
        for (int index = 0; index < limit; index++) {
            final int byteComparison = Integer.compare(leftBytes[index] & 0xff, rightBytes[index] & 0xff);
            if (byteComparison != 0) {
                return byteComparison;
            }
        }
        final int lengthComparison = Integer.compare(leftBytes.length, rightBytes.length);
        if (lengthComparison != 0) {
            return lengthComparison;
        }
        return Integer.compare(left.localDocId(), right.localDocId());
    }

    private static void validateFooter(final ByteBuffer buffer, final int footerOffset) {
        if (buffer.getInt(footerOffset) != FOOTER_MAGIC) {
            throw corrupt("Persistent document-key index footer has an invalid magic value.");
        }
        ResidentPersistentFormat.validateChecksumKind(buffer.getInt(footerOffset + 4));
        if (buffer.getLong(footerOffset + 8) != 0L || buffer.getLong(footerOffset + 16) != footerOffset) {
            throw corrupt("Persistent document-key index checksum coverage is invalid.");
        }
        final long expected = ResidentPersistentFormat.validateCrc32c(
                "documentKeyIndexChecksumCrc32c",
                buffer.getLong(footerOffset + 24));
        final byte[] covered = new byte[footerOffset];
        buffer.position(0);
        buffer.get(covered);
        if (ResidentPersistentIo.crc32c(covered) != expected) {
            throw corrupt("Persistent document-key index CRC32C checksum does not match.");
        }
    }

    private static void validateRange(
            final int offset,
            final int length,
            final int arenaLength,
            final String name) {
        if (offset < 0 || length <= 0 || offset > arenaLength - length) {
            throw corrupt("Persistent document-key index " + name + " byte range is invalid.");
        }
    }

    private static int validateNonNegative(final int value, final String name) {
        if (value < 0) {
            throw corrupt("Persistent document-key index " + name + " is negative.");
        }
        return value;
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }
}
