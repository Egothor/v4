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

/** Mutable primitive target-field position and length state for one document. */
final class FieldState {

    private int[] ids;
    private int[] positions;
    private int[] lengths;
    private boolean[] seen;
    private int count;

    FieldState(final int capacity) {
        this.ids = new int[capacity];
        this.positions = new int[capacity];
        this.lengths = new int[capacity];
        this.seen = new boolean[capacity];
    }

    void clear() {
        this.count = 0;
    }

    void begin(final int fieldId, final int gap) {
        final int index = indexOfOrAdd(fieldId);
        if (this.seen[index] && gap > 0) {
            this.positions[index] = add(this.positions[index], gap);
        }
        this.seen[index] = true;
    }

    int position(final int fieldId) {
        return this.positions[indexOfOrAdd(fieldId)];
    }

    void accepted(final int fieldId, final FieldLengthPolicy policy, final int variants) {
        final int index = indexOfOrAdd(fieldId);
        this.positions[index] = add(this.positions[index], 1);
        if (policy == FieldLengthPolicy.ACCEPTED_POSITIONS_ONLY
                || policy == FieldLengthPolicy.ACCEPTED_AND_DROPPED_POSITIONS
                || policy == FieldLengthPolicy.PRIMARY_TERMS_ONLY) {
            this.lengths[index] = add(this.lengths[index], 1);
        } else if (policy == FieldLengthPolicy.ALL_EMITTED_TERMS) {
            this.lengths[index] = add(this.lengths[index], variants);
        }
    }

    void dropped(final int fieldId, final DroppedTokenPolicy dropPolicy, final FieldLengthPolicy lengthPolicy) {
        if (dropPolicy == DroppedTokenPolicy.PRESERVE_POSITION) {
            final int index = indexOfOrAdd(fieldId);
            this.positions[index] = add(this.positions[index], 1);
            if (lengthPolicy == FieldLengthPolicy.ACCEPTED_AND_DROPPED_POSITIONS) {
                this.lengths[index] = add(this.lengths[index], 1);
            }
        }
    }

    void analyzed(
            final int fieldId,
            final FieldLengthPolicy policy,
            final int consumedPositions,
            final int acceptedPositions,
            final int emittedTerms) {
        if (consumedPositions < 0 || acceptedPositions < 0 || emittedTerms < 0) {
            throw new IllegalArgumentException("Analyzed field counters must be non-negative.");
        }
        final int index = indexOfOrAdd(fieldId);
        this.positions[index] = add(this.positions[index], consumedPositions);
        if (policy == FieldLengthPolicy.ACCEPTED_POSITIONS_ONLY
                || policy == FieldLengthPolicy.PRIMARY_TERMS_ONLY) {
            this.lengths[index] = add(this.lengths[index], acceptedPositions);
        } else if (policy == FieldLengthPolicy.ACCEPTED_AND_DROPPED_POSITIONS) {
            this.lengths[index] = add(this.lengths[index], consumedPositions);
        } else if (policy == FieldLengthPolicy.ALL_EMITTED_TERMS) {
            this.lengths[index] = add(this.lengths[index], emittedTerms);
        }
    }

    int count() {
        return this.count;
    }

    int idAt(final int index) {
        return this.ids[index];
    }

    int lengthAt(final int index) {
        return this.lengths[index];
    }

    private int indexOfOrAdd(final int id) {
        for (int index = 0; index < this.count; index++) {
            if (this.ids[index] == id) {
                return index;
            }
        }
        ensure(this.count + 1);
        final int index = this.count;
        this.count++;
        this.ids[index] = id;
        this.positions[index] = 0;
        this.lengths[index] = 0;
        this.seen[index] = false;
        return index;
    }

    private void ensure(final int required) {
        if (required <= this.ids.length) {
            return;
        }
        int capacity = this.ids.length;
        while (capacity < required) {
            capacity = IngestWorkspace.grow(capacity);
        }
        this.ids = Arrays.copyOf(this.ids, capacity);
        this.positions = Arrays.copyOf(this.positions, capacity);
        this.lengths = Arrays.copyOf(this.lengths, capacity);
        this.seen = Arrays.copyOf(this.seen, capacity);
    }

    private static int add(final int left, final int right) {
        final long value = (long) left + (long) right;
        if (value > Integer.MAX_VALUE) {
            throw new IllegalStateException("Field position or length exceeds the supported integer range.");
        }
        return (int) value;
    }
}
