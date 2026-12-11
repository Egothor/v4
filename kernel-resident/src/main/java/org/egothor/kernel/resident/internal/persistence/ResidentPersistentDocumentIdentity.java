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
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;

/**
 * Binary codec for authoritative barrel-local document identity metadata stored in `.gdbb`.
 */
final class ResidentPersistentDocumentIdentity {

    static final int MAGIC = 0x47444944;
    static final int VERSION = 1;
    static final int HEADER_BYTES = 64;
    static final int ENTRY_BYTES = 48;

    private static final int HEADER_MAGIC_OFFSET = 0;
    private static final int HEADER_VERSION_OFFSET = 4;
    private static final int HEADER_BYTE_ORDER_OFFSET = 8;
    private static final int HEADER_LENGTH_OFFSET = 12;
    private static final int HEADER_BARREL_ID_OFFSET = 16;
    private static final int HEADER_BARREL_GENERATION_OFFSET = 24;
    private static final int HEADER_MAX_DOC_OFFSET = 32;
    private static final int HEADER_KEY_COUNT_OFFSET = 36;
    private static final int HEADER_ENTRY_BYTES_OFFSET = 40;
    private static final int HEADER_BYTE_ARENA_LENGTH_OFFSET = 44;

    private ResidentPersistentDocumentIdentity() {
    }

    static byte[] toBytes(
            final long barrelId,
            final long barrelGeneration,
            final ResidentDocumentIdentityIndex identityIndex) {
        Objects.requireNonNull(identityIndex, "identityIndex");
        final ResidentDocumentIdentityIndex.Entry[] entries = identityIndex.entriesByLocalDocId();
        int byteArenaLength = 0;
        for (final ResidentDocumentIdentityIndex.Entry entry : entries) {
            byteArenaLength = Math.addExact(byteArenaLength, entry.keyPolicyUtf8Length());
            byteArenaLength = Math.addExact(byteArenaLength, entry.normalizedKeyBytesCopy().length);
        }
        final int entriesLength = Math.multiplyExact(entries.length, ENTRY_BYTES);
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(
                Math.addExact(Math.addExact(HEADER_BYTES, entriesLength), byteArenaLength));
        buffer.putInt(HEADER_MAGIC_OFFSET, MAGIC);
        buffer.putInt(HEADER_VERSION_OFFSET, VERSION);
        buffer.putInt(HEADER_BYTE_ORDER_OFFSET, ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        buffer.putInt(HEADER_LENGTH_OFFSET, HEADER_BYTES);
        buffer.putLong(HEADER_BARREL_ID_OFFSET, barrelId);
        buffer.putLong(HEADER_BARREL_GENERATION_OFFSET, barrelGeneration);
        buffer.putInt(HEADER_MAX_DOC_OFFSET, identityIndex.maxDoc());
        buffer.putInt(HEADER_KEY_COUNT_OFFSET, entries.length);
        buffer.putInt(HEADER_ENTRY_BYTES_OFFSET, ENTRY_BYTES);
        buffer.putInt(HEADER_BYTE_ARENA_LENGTH_OFFSET, byteArenaLength);
        int arenaOffset = 0;
        buffer.position(HEADER_BYTES);
        for (final ResidentDocumentIdentityIndex.Entry entry : entries) {
            final byte[] policyBytes = entry.keyPolicyId().getBytes(StandardCharsets.UTF_8);
            final byte[] keyBytes = entry.normalizedKeyBytesCopy();
            buffer.putInt(entry.localDocId());
            buffer.putInt(arenaOffset);
            buffer.putInt(policyBytes.length);
            arenaOffset = Math.addExact(arenaOffset, policyBytes.length);
            buffer.putInt(arenaOffset);
            buffer.putInt(keyBytes.length);
            arenaOffset = Math.addExact(arenaOffset, keyBytes.length);
            buffer.putInt(0);
            buffer.putLong(entry.keyHashHigh());
            buffer.putLong(entry.keyHashLow());
            buffer.putLong(0L);
        }
        for (final ResidentDocumentIdentityIndex.Entry entry : entries) {
            buffer.put(entry.keyPolicyId().getBytes(StandardCharsets.UTF_8));
            buffer.put(entry.normalizedKeyBytesCopy());
        }
        return buffer.array();
    }

    static ResidentDocumentIdentityIndex fromBytes(
            final byte[] bytes,
            final long expectedBarrelId,
            final long expectedBarrelGeneration,
            final int expectedMaxDoc) {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length < HEADER_BYTES) {
            throw corrupt("Persistent document identity region is truncated.");
        }
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(bytes.length);
        buffer.put(bytes);
        buffer.flip();
        if (buffer.getInt(HEADER_MAGIC_OFFSET) != MAGIC) {
            throw corrupt("Persistent document identity region has an invalid magic value.");
        }
        if (buffer.getInt(HEADER_VERSION_OFFSET) != VERSION) {
            throw corrupt("Persistent document identity version is not supported.");
        }
        ResidentPersistentFormat.validateByteOrderMarker(buffer.getInt(HEADER_BYTE_ORDER_OFFSET));
        if (buffer.getInt(HEADER_LENGTH_OFFSET) != HEADER_BYTES) {
            throw corrupt("Persistent document identity header length is invalid.");
        }
        if (buffer.getLong(HEADER_BARREL_ID_OFFSET) != expectedBarrelId
                || buffer.getLong(HEADER_BARREL_GENERATION_OFFSET) != expectedBarrelGeneration) {
            throw corrupt("Persistent document identity owner does not match the barrel.");
        }
        final int maxDoc = buffer.getInt(HEADER_MAX_DOC_OFFSET);
        if (maxDoc != expectedMaxDoc) {
            throw corrupt("Persistent document identity maxDoc does not match the barrel.");
        }
        final int keyCount = validateNonNegative("keyCount", buffer.getInt(HEADER_KEY_COUNT_OFFSET));
        if (buffer.getInt(HEADER_ENTRY_BYTES_OFFSET) != ENTRY_BYTES) {
            throw corrupt("Persistent document identity entry width is not supported.");
        }
        final int arenaLength = validateNonNegative("byteArenaLength", buffer.getInt(HEADER_BYTE_ARENA_LENGTH_OFFSET));
        final int entriesLength = Math.multiplyExact(keyCount, ENTRY_BYTES);
        final int arenaStart = Math.addExact(HEADER_BYTES, entriesLength);
        if (Math.addExact(arenaStart, arenaLength) != bytes.length) {
            throw corrupt("Persistent document identity length does not match header counts.");
        }
        final ResidentDocumentIdentityIndex.Entry[] entries = new ResidentDocumentIdentityIndex.Entry[keyCount];
        buffer.position(HEADER_BYTES);
        int previousLocalDocId = -1;
        for (int index = 0; index < keyCount; index++) {
            final int localDocId = buffer.getInt();
            final int policyOffset = buffer.getInt();
            final int policyLength = buffer.getInt();
            final int keyOffset = buffer.getInt();
            final int keyLength = buffer.getInt();
            final int reserved = buffer.getInt();
            final long high = buffer.getLong();
            final long low = buffer.getLong();
            final long trailingReserved = buffer.getLong();
            if (reserved != 0 || trailingReserved != 0L) {
                throw corrupt("Persistent document identity entry has non-zero reserved bits.");
            }
            if (localDocId <= previousLocalDocId || localDocId >= maxDoc) {
                throw corrupt("Persistent document identity localDocId ordering is invalid.");
            }
            previousLocalDocId = localDocId;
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
        }
        return ResidentDocumentIdentityIndex.fromEntries(maxDoc, entries);
    }

    private static ResidentDocumentIdentityIndex.Entry readEntry(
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
        final byte[] keyBytes = new byte[keyLength];
        System.arraycopy(bytes, arenaStart + keyOffset, keyBytes, 0, keyLength);
        return new ResidentDocumentIdentityIndex.Entry(localDocId, policy, high, low, keyBytes);
    }

    private static void validateRange(
            final int offset,
            final int length,
            final int arenaLength,
            final String name) {
        if (offset < 0 || length <= 0 || offset > arenaLength - length) {
            throw corrupt("Persistent document identity " + name + " byte range is invalid.");
        }
    }

    private static int validateNonNegative(final String name, final int value) {
        if (value < 0) {
            throw corrupt("Persistent document identity " + name + " is negative.");
        }
        return value;
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }
}
