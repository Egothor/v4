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

package org.egothor.kernel.analysis.internal;

import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable byte-slice stoplist lookup table.
 *
 * <p>The table is built at analyzer plan compilation time from canonical UTF-8 stopword entries.
 * Lookup uses caller-owned byte slices and performs no allocation, string materialization, regular
 * expression matching, or descriptor traversal.</p>
 */
public final class StoplistTable {

    private static final float LOAD_FACTOR = 0.60f;
    private static final long FNV64_BASIS = 0xcbf29ce484222325L;
    private static final long FNV64_PRIME = 0x00000100000001b3L;

    private final int[] table;
    private final int[] hashes;
    private final int[] offsets;
    private final int[] lengths;
    private final byte[] arena;

    /**
     * Creates a table from sorted unique UTF-8 stopword entries.
     *
     * @param entries sorted unique UTF-8 stopword entries
     */
    public StoplistTable(final byte[][] entries) {
        Objects.requireNonNull(entries, "entries");
        final int count = entries.length;
        int tableCapacity = 1;
        final int minimumTableCapacity = Math.max(4, (int) Math.ceil(Math.max(1, count) / LOAD_FACTOR));
        while (tableCapacity < minimumTableCapacity) {
            tableCapacity <<= 1;
        }
        this.table = new int[tableCapacity];
        Arrays.fill(this.table, -1);
        this.hashes = new int[count];
        this.offsets = new int[count];
        this.lengths = new int[count];
        this.arena = copyEntries(entries);
        for (int index = 0; index < count; index++) {
            this.hashes[index] = hash(this.arena, this.offsets[index], this.lengths[index]);
            insert(index);
        }
    }

    /**
     * Returns the number of unique stopwords.
     *
     * @return stopword count
     */
    public int size() {
        return this.lengths.length;
    }

    /**
     * Returns whether the supplied byte slice is a stopword.
     *
     * @param bytes byte array containing a candidate token
     * @param offset first candidate byte
     * @param length candidate byte length
     * @return {@code true} when the candidate is in this stoplist; otherwise {@code false}
     */
    public boolean contains(final byte[] bytes, final int offset, final int length) {
        Objects.requireNonNull(bytes, "bytes");
        if (offset < 0 || length <= 0 || offset > bytes.length - length) {
            throw new IndexOutOfBoundsException("Stoplist lookup byte slice is outside the supplied array or empty.");
        }
        if (this.lengths.length == 0) {
            return false;
        }
        final int hash = hash(bytes, offset, length);
        final int mask = this.table.length - 1;
        int slot = hash & mask;
        while (true) {
            final int index = this.table[slot];
            if (index < 0) {
                return false;
            }
            if (this.hashes[index] == hash
                    && this.lengths[index] == length
                    && bytesEqual(index, bytes, offset, length)) {
                return true;
            }
            slot = (slot + 1) & mask;
        }
    }

    private byte[] copyEntries(final byte[][] entries) {
        int totalLength = 0;
        for (int index = 0; index < entries.length; index++) {
            Objects.requireNonNull(entries[index], "entries[" + index + "]");
            if (entries[index].length == 0) {
                throw new IllegalArgumentException("Stoplist entries must not be empty.");
            }
            totalLength = Math.addExact(totalLength, entries[index].length);
        }
        final byte[] bytes = new byte[totalLength];
        int cursor = 0;
        for (int index = 0; index < entries.length; index++) {
            this.offsets[index] = cursor;
            this.lengths[index] = entries[index].length;
            System.arraycopy(entries[index], 0, bytes, cursor, entries[index].length);
            cursor += entries[index].length;
        }
        return bytes;
    }

    private void insert(final int index) {
        final int mask = this.table.length - 1;
        int slot = this.hashes[index] & mask;
        while (this.table[slot] >= 0) {
            slot = (slot + 1) & mask;
        }
        this.table[slot] = index;
    }

    private boolean bytesEqual(final int entryIndex, final byte[] bytes, final int offset, final int length) {
        final int entryOffset = this.offsets[entryIndex];
        for (int index = 0; index < length; index++) {
            if (this.arena[entryOffset + index] != bytes[offset + index]) {
                return false;
            }
        }
        return true;
    }

    static int hash(final byte[] bytes, final int offset, final int length) {
        long hash = FNV64_BASIS;
        final int end = offset + length;
        for (int index = offset; index < end; index++) {
            hash ^= bytes[index] & 0xffL;
            hash *= FNV64_PRIME;
        }
        return (int) (hash ^ (hash >>> Integer.SIZE));
    }
}
