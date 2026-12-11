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

package org.egothor.kernel.ingest;

import java.util.Arrays;

/** Primitive open-addressed table mapping structural field-term keys to local term ordinals. */
final class PrimitiveTermTable {

    private static final float LOAD = 0.60f;
    private static final long HASH_FIELD_MULTIPLIER = 0x9e3779b97f4a7c15L;
    private static final long HASH_MIX_MULTIPLIER = 0xff51afd7ed558ccdL;

    private int[] table;
    private int[] fields;
    private long[] highs;
    private long[] lows;
    private int size;

    PrimitiveTermTable(final int expected) {
        int capacity = 1;
        final int minimum = Math.max(4, (int) Math.ceil(expected / LOAD));
        while (capacity < minimum) {
            capacity <<= 1;
        }
        this.table = new int[capacity];
        Arrays.fill(this.table, -1);
        this.fields = new int[Math.max(4, expected)];
        this.highs = new long[this.fields.length];
        this.lows = new long[this.fields.length];
    }

    int findOrAdd(final int field, final long high, final long low, final int max) {
        int ordinal = find(field, high, low);
        if (ordinal >= 0) {
            return ordinal;
        }
        if (this.size >= max) {
            return -1;
        }
        if (this.size + 1 > (int) (this.table.length * LOAD)) {
            rehash(this.table.length << 1);
        }
        ensure(this.size + 1);
        ordinal = this.size;
        this.size++;
        this.fields[ordinal] = field;
        this.highs[ordinal] = high;
        this.lows[ordinal] = low;
        insert(ordinal);
        return ordinal;
    }

    int find(final int field, final long high, final long low) {
        final int mask = this.table.length - 1;
        int slot = spread(field, high, low) & mask;
        while (true) {
            final int ordinal = this.table[slot];
            if (ordinal < 0) {
                return -1;
            }
            if (this.fields[ordinal] == field && this.highs[ordinal] == high && this.lows[ordinal] == low) {
                return ordinal;
            }
            slot = (slot + 1) & mask;
        }
    }

    void clear() {
        if (this.size == 0) {
            return;
        }
        Arrays.fill(this.table, -1);
        this.size = 0;
    }

    int size() {
        return this.size;
    }

    int[] copyFields() {
        return Arrays.copyOf(this.fields, this.size);
    }

    long[] copyHighs() {
        return Arrays.copyOf(this.highs, this.size);
    }

    long[] copyLows() {
        return Arrays.copyOf(this.lows, this.size);
    }

    private void insert(final int ordinal) {
        final int mask = this.table.length - 1;
        int slot = spread(this.fields[ordinal], this.highs[ordinal], this.lows[ordinal]) & mask;
        while (this.table[slot] >= 0) {
            slot = (slot + 1) & mask;
        }
        this.table[slot] = ordinal;
    }

    private void rehash(final int capacity) {
        this.table = new int[capacity];
        Arrays.fill(this.table, -1);
        for (int index = 0; index < this.size; index++) {
            insert(index);
        }
    }

    private void ensure(final int required) {
        if (required <= this.fields.length) {
            return;
        }
        int capacity = this.fields.length;
        while (capacity < required) {
            capacity = IngestWorkspace.grow(capacity);
        }
        this.fields = Arrays.copyOf(this.fields, capacity);
        this.highs = Arrays.copyOf(this.highs, capacity);
        this.lows = Arrays.copyOf(this.lows, capacity);
    }

    private static int spread(final int field, final long high, final long low) {
        long value = high ^ Long.rotateLeft(low, 17) ^ ((long) field * HASH_FIELD_MULTIPLIER);
        value ^= value >>> 33;
        value *= HASH_MIX_MULTIPLIER;
        value ^= value >>> 33;
        return (int) value;
    }
}
