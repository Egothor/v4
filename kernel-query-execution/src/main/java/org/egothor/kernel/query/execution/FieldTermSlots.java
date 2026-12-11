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

package org.egothor.kernel.query.execution;

import java.util.Arrays;

/** Assigns dense slots in insertion order to the structural term keys of one prepared query. */
final class FieldTermSlots {

    private int[] buckets;
    private int[] fields;
    private long[] highs;
    private long[] lows;
    private int size;

    FieldTermSlots(final int capacity) {
        this.buckets = new int[bucketCount(capacity)];
        this.fields = new int[capacity];
        this.highs = new long[capacity];
        this.lows = new long[capacity];
    }

    int size() {
        return this.size;
    }

    boolean contains(final int field, final long high, final long low) {
        return this.buckets[bucket(field, high, low)] != 0;
    }

    int intern(final int field, final long high, final long low) {
        int bucket = bucket(field, high, low);
        if (this.buckets[bucket] != 0) {
            return this.buckets[bucket] - 1;
        }
        if (this.size == this.fields.length) {
            grow();
            bucket = bucket(field, high, low);
        }
        final int slot = this.size;
        this.fields[slot] = field;
        this.highs[slot] = high;
        this.lows[slot] = low;
        this.buckets[bucket] = slot + 1;
        this.size++;
        return slot;
    }

    private static int bucketCount(final int capacity) {
        final int power = Integer.highestOneBit(Math.max(1, capacity - 1));
        return Math.multiplyExact(power, 4);
    }

    private void grow() {
        final int capacity = Math.multiplyExact(Math.max(1, this.size), 2);
        this.fields = Arrays.copyOf(this.fields, capacity);
        this.highs = Arrays.copyOf(this.highs, capacity);
        this.lows = Arrays.copyOf(this.lows, capacity);
        this.buckets = new int[bucketCount(capacity)];
        for (int slot = 0; slot < this.size; slot++) {
            this.buckets[bucket(this.fields[slot], this.highs[slot], this.lows[slot])] = slot + 1;
        }
    }

    private int bucket(final int field, final long high, final long low) {
        final int mask = this.buckets.length - 1;
        long hash = (high ^ Long.rotateLeft(low, 29) ^ field) * 0x9e3779b97f4a7c15L;
        hash ^= hash >>> 33;
        hash *= 0xff51afd7ed558ccdL;
        int bucket = (int) (hash ^ (hash >>> 32)) & mask;
        while (this.buckets[bucket] != 0) {
            final int slot = this.buckets[bucket] - 1;
            if (this.fields[slot] == field && this.highs[slot] == high && this.lows[slot] == low) {
                return bucket;
            }
            bucket = (bucket + 1) & mask;
        }
        return bucket;
    }
}
