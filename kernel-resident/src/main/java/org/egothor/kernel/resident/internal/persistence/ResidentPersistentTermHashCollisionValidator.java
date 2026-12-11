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
import java.nio.channels.FileChannel;
import java.util.Arrays;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.exception.CorruptBarrelException;

/**
 * Primitive validation for persistent term-byte carriers that are ordered by canonical bytes.
 *
 * <p>The validator detects the collision shape that matters to exact lookup and B8 prefix planning:
 * two canonical byte sequences attached to the same physical {@code FieldTermKey} share the same
 * field id and term hash but not the same analyzer identity or canonical bytes. That case must fail
 * closed because exact lookup is keyed by {@code (fieldId, termHash)} and cannot safely distinguish
 * the colliding terms later in the query path.</p>
 */
final class ResidentPersistentTermHashCollisionValidator {

    private static final int EMPTY_SLOT = -1;
    private static final int COMPARE_BUFFER_BYTES = 4096;
    private static final int MAX_TABLE_CAPACITY = 1 << 30;

    private ResidentPersistentTermHashCollisionValidator() {
    }

    static void rejectSameScopeHashWithDifferentBytes(
            final FileChannel channel,
            final long arenaOffset,
            final int[] fieldIds,
            final AnalyzerId[] analyzerIds,
            final long[] hashHighs,
            final long[] hashLows,
            final int[] byteOffsets,
            final int[] byteLengths,
            final String message) throws IOException {
        final int[] analyzerScopes = new int[analyzerIds.length];
        for (int index = 0; index < analyzerIds.length; index++) {
            analyzerScopes[index] = analyzerScope(analyzerIds[index], analyzerIds, index);
        }
        rejectSameScopeHashWithDifferentBytes(
                channel,
                arenaOffset,
                fieldIds,
                analyzerScopes,
                hashHighs,
                hashLows,
                byteOffsets,
                byteLengths,
                message);
    }

    static void rejectSameScopeHashWithDifferentBytes(
            final FileChannel channel,
            final long arenaOffset,
            final int[] fieldIds,
            final int[] analyzerOrdinals,
            final long[] hashHighs,
            final long[] hashLows,
            final int[] byteOffsets,
            final int[] byteLengths,
            final String message) throws IOException {
        if (fieldIds.length < 2) {
            return;
        }
        final int[] slots = new int[tableCapacity(fieldIds.length)];
        Arrays.fill(slots, EMPTY_SLOT);
        final ByteBuffer left = ByteBuffer.allocate(COMPARE_BUFFER_BYTES);
        final ByteBuffer right = ByteBuffer.allocate(COMPARE_BUFFER_BYTES);
        final int mask = slots.length - 1;
        for (int index = 0; index < fieldIds.length; index++) {
            int slot = mix(fieldIds[index], hashHighs[index], hashLows[index]) & mask;
            while (true) {
                final int existingIndex = slots[slot];
                if (existingIndex == EMPTY_SLOT) {
                    slots[slot] = index;
                    break;
                }
                if (samePhysicalKey(fieldIds, hashHighs, hashLows, existingIndex, index)) {
                    if (analyzerOrdinals[existingIndex] != analyzerOrdinals[index]) {
                        throw new CorruptBarrelException(message);
                    }
                    final int bytes = compareArenaBytes(
                            channel,
                            arenaOffset + byteOffsets[existingIndex],
                            byteLengths[existingIndex],
                            arenaOffset + byteOffsets[index],
                            byteLengths[index],
                            left,
                            right);
                    if (bytes != 0) {
                        throw new CorruptBarrelException(message);
                    }
                    break;
                }
                slot = (slot + 1) & mask;
            }
        }
    }

    private static int analyzerScope(
            final AnalyzerId analyzerId,
            final AnalyzerId[] analyzerIds,
            final int limit) {
        for (int index = 0; index < limit; index++) {
            if (analyzerIds[index].equals(analyzerId)) {
                return index;
            }
        }
        return limit;
    }

    private static int tableCapacity(final int entryCount) {
        final int target = Math.multiplyExact(entryCount, 2);
        int capacity = 1;
        while (capacity < target) {
            capacity <<= 1;
            if (capacity <= 0 || capacity > MAX_TABLE_CAPACITY) {
                throw new CorruptBarrelException(
                        "Persistent term hash collision validation table exceeds supported bounds.");
            }
        }
        return capacity;
    }

    private static boolean samePhysicalKey(
            final int[] fieldIds,
            final long[] hashHighs,
            final long[] hashLows,
            final int leftIndex,
            final int rightIndex) {
        return fieldIds[leftIndex] == fieldIds[rightIndex]
                && hashHighs[leftIndex] == hashHighs[rightIndex]
                && hashLows[leftIndex] == hashLows[rightIndex];
    }

    private static int mix(final int fieldId, final long hashHigh, final long hashLow) {
        long value = hashHigh ^ Long.rotateLeft(hashLow, 31);
        value ^= (long) fieldId * 0x9E37_79B9_7F4A_7C15L;
        value ^= value >>> 33;
        value *= 0xFF51_AFD7_ED55_8CCDL;
        value ^= value >>> 33;
        return (int) value;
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

    private static void readFully(final FileChannel channel, final ByteBuffer buffer, final long position)
            throws IOException {
        int bytesRead = 0;
        while (buffer.hasRemaining()) {
            final int read = channel.read(buffer, position + bytesRead);
            if (read < 0) {
                throw new CorruptBarrelException("Persistent term byte arena is truncated.");
            }
            bytesRead += read;
        }
        buffer.flip();
    }
}
