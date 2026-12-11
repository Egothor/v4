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
import java.util.zip.CRC32C;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyCandidateFilter;

/**
 * Binary codec for derived `.gdbkf` document-key candidate filters.
 */
final class ResidentPersistentDocumentKeyFilterCodec {

    static final int VERSION = 1;
    static final int HEADER_BYTES = 96;

    private ResidentPersistentDocumentKeyFilterCodec() {
    }

    static byte[] toBytes(final ResidentDocumentKeyCandidateFilter filter) {
        Objects.requireNonNull(filter, "filter");
        final byte[] policyBytes = filter.keyPolicyId().getBytes(StandardCharsets.UTF_8);
        final long[] blocks = filter.blocksCopy();
        final int blockBytes = ResidentDocumentKeyCandidateFilter.BLOCK_BYTES;
        final int blocksLength = Math.multiplyExact(filter.blockCount(), blockBytes);
        final int checksumLength = Math.multiplyExact(filter.blockCount(), Integer.BYTES);
        final int policyOffset = HEADER_BYTES;
        final int blocksOffset = Math.addExact(policyOffset, policyBytes.length);
        final int checksumsOffset = Math.addExact(blocksOffset, blocksLength);
        final int fileLength = Math.addExact(checksumsOffset, checksumLength);
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(fileLength);
        buffer.putInt(ResidentPersistentFormat.DOCUMENT_KEY_FILTER_MAGIC);
        buffer.putInt(VERSION);
        buffer.putInt(ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        buffer.putInt(HEADER_BYTES);
        buffer.putLong(fileLength);
        buffer.putLong(filter.barrelId());
        buffer.putLong(filter.barrelGeneration());
        buffer.putInt(filter.maxDoc());
        buffer.putInt(filter.keyCount());
        buffer.putInt(ResidentDocumentKeyCandidateFilter.BLOCK_LONGS);
        buffer.putInt(filter.blockCount());
        buffer.putInt(blockBytes);
        buffer.putInt(policyBytes.length);
        buffer.putLong(policyOffset);
        buffer.putLong(blocksOffset);
        buffer.putLong(checksumsOffset);
        buffer.putInt(filter.blockCount());
        buffer.putInt(0);
        buffer.position(policyOffset);
        buffer.put(policyBytes);
        for (final long word : blocks) {
            buffer.putLong(word);
        }
        final byte[] bytes = buffer.array();
        buffer.position(checksumsOffset);
        for (int block = 0; block < filter.blockCount(); block++) {
            buffer.putInt((int) crc32c(bytes, blocksOffset + block * blockBytes, blockBytes));
        }
        return bytes;
    }

    static ResidentDocumentKeyCandidateFilter fromBytes(
            final byte[] bytes,
            final long expectedBarrelId,
            final long expectedBarrelGeneration,
            final ResidentDocumentIdentityIndex expectedIdentity,
            final String expectedKeyPolicyId) {
        Objects.requireNonNull(bytes, "bytes");
        Objects.requireNonNull(expectedIdentity, "expectedIdentity");
        Objects.requireNonNull(expectedKeyPolicyId, "expectedKeyPolicyId");
        if (bytes.length < HEADER_BYTES) {
            throw corrupt("Persistent document-key filter file is truncated.");
        }
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(bytes.length);
        buffer.put(bytes);
        buffer.flip();
        if (buffer.getInt(0) != ResidentPersistentFormat.DOCUMENT_KEY_FILTER_MAGIC) {
            throw corrupt("Persistent document-key filter file has an invalid magic value.");
        }
        if (buffer.getInt(4) != VERSION) {
            throw corrupt("Persistent document-key filter version is not supported.");
        }
        ResidentPersistentFormat.validateByteOrderMarker(buffer.getInt(8));
        if (buffer.getInt(12) != HEADER_BYTES) {
            throw corrupt("Persistent document-key filter header length is invalid.");
        }
        if (buffer.getLong(16) != bytes.length) {
            throw corrupt("Persistent document-key filter file length does not match header.");
        }
        final long barrelId = buffer.getLong(24);
        final long barrelGeneration = buffer.getLong(32);
        if (barrelId != expectedBarrelId || barrelGeneration != expectedBarrelGeneration) {
            throw corrupt("Persistent document-key filter owner does not match the barrel.");
        }
        final int maxDoc = validateNonNegative(buffer.getInt(40), "maxDoc");
        final int keyCount = validateNonNegative(buffer.getInt(44), "keyCount");
        if (maxDoc != expectedIdentity.maxDoc() || keyCount != expectedIdentity.keyCount()) {
            throw corrupt("Persistent document-key filter identity counts do not match the barrel.");
        }
        if (buffer.getInt(48) != ResidentDocumentKeyCandidateFilter.BLOCK_LONGS) {
            throw corrupt("Persistent document-key filter block width is not supported.");
        }
        final int blockCount = validatePositivePowerOfTwo(buffer.getInt(52), "blockCount");
        final int blockBytes = buffer.getInt(56);
        if (blockBytes != ResidentDocumentKeyCandidateFilter.BLOCK_BYTES) {
            throw corrupt("Persistent document-key filter block byte size is not supported.");
        }
        final int policyLength = validatePositive(buffer.getInt(60), "policyLength");
        final int policyOffset = checkedIntOffset(buffer.getLong(64), "policyOffset");
        final int blocksOffset = checkedIntOffset(buffer.getLong(72), "blocksOffset");
        final int checksumsOffset = checkedIntOffset(buffer.getLong(80), "checksumsOffset");
        final int checksumCount = validateNonNegative(buffer.getInt(88), "checksumCount");
        if (buffer.getInt(92) != 0) {
            throw corrupt("Persistent document-key filter reserved bits are not zero.");
        }
        final int blocksLength = Math.multiplyExact(blockCount, blockBytes);
        final int checksumLength = Math.multiplyExact(checksumCount, Integer.BYTES);
        if (policyOffset != HEADER_BYTES
                || blocksOffset != Math.addExact(policyOffset, policyLength)
                || checksumsOffset != Math.addExact(blocksOffset, blocksLength)
                || checksumCount != blockCount
                || Math.addExact(checksumsOffset, checksumLength) != bytes.length) {
            throw corrupt("Persistent document-key filter region bounds are invalid.");
        }
        final String keyPolicyId = new String(bytes, policyOffset, policyLength, StandardCharsets.UTF_8);
        if (!keyPolicyId.equals(expectedKeyPolicyId)) {
            throw corrupt("Persistent document-key filter key policy id does not match resolver profile.");
        }
        validateBlockChecksums(bytes, buffer, blockCount, blockBytes, blocksOffset, checksumsOffset);
        final long[] blocks = new long[Math.multiplyExact(blockCount, ResidentDocumentKeyCandidateFilter.BLOCK_LONGS)];
        buffer.position(blocksOffset);
        for (int index = 0; index < blocks.length; index++) {
            blocks[index] = buffer.getLong();
        }
        final ResidentDocumentKeyCandidateFilter filter = new ResidentDocumentKeyCandidateFilter(
                barrelId,
                barrelGeneration,
                maxDoc,
                keyCount,
                keyPolicyId,
                blockCount,
                blocks);
        if (!filter.validatesIdentity(expectedIdentity)) {
            throw corrupt("Persistent document-key filter does not cover authoritative barrel identity metadata.");
        }
        return filter;
    }

    private static void validateBlockChecksums(
            final byte[] bytes,
            final ByteBuffer buffer,
            final int blockCount,
            final int blockBytes,
            final int blocksOffset,
            final int checksumsOffset) {
        for (int block = 0; block < blockCount; block++) {
            final int expected = buffer.getInt(checksumsOffset + block * Integer.BYTES);
            final int actual = (int) crc32c(bytes, blocksOffset + block * blockBytes, blockBytes);
            if (actual != expected) {
                throw corrupt("Persistent document-key filter block checksum does not match.");
            }
        }
    }

    private static long crc32c(final byte[] bytes, final int offset, final int length) {
        final CRC32C crc = new CRC32C();
        crc.update(bytes, offset, length);
        return crc.getValue();
    }

    private static int checkedIntOffset(final long value, final String name) {
        if (value < 0L || value > Integer.MAX_VALUE) {
            throw corrupt("Persistent document-key filter " + name + " is outside supported range.");
        }
        return Math.toIntExact(value);
    }

    private static int validateNonNegative(final int value, final String name) {
        if (value < 0) {
            throw corrupt("Persistent document-key filter " + name + " is negative.");
        }
        return value;
    }

    private static int validatePositive(final int value, final String name) {
        if (value <= 0) {
            throw corrupt("Persistent document-key filter " + name + " must be positive.");
        }
        return value;
    }

    private static int validatePositivePowerOfTwo(final int value, final String name) {
        if (value <= 0 || Integer.bitCount(value) != 1) {
            throw corrupt("Persistent document-key filter " + name + " must be a positive power of two.");
        }
        return value;
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }
}
