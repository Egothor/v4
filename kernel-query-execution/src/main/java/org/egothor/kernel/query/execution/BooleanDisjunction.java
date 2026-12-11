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

import java.util.Objects;
import java.util.function.IntBinaryOperator;

/** Barrel-local union. Matching children remain parked until the consumer requests a later document. */
final class BooleanDisjunction {
    private final IntBinaryOperator navigator;
    private final long[] heap;
    private final int[] contributors;
    private final int denseThreshold;
    private int size;
    private int count;
    private boolean started;
    private int document = ExecutionPostingCursor.NO_MORE_DOCS;

    BooleanDisjunction(final int count, final IntBinaryOperator navigator) {
        this.navigator = Objects.requireNonNull(navigator, "navigator");
        this.heap = new long[count];
        this.contributors = new int[count];
        this.denseThreshold = Math.max(4, (count >>> 1) + (count & 1));
    }

    static BooleanDisjunction postings(final ExecutionPostingCursor[] cursors) {
        return new BooleanDisjunction(cursors.length, (slot, target) -> {
            final ExecutionPostingCursor cursor = cursors[slot];
            return cursor == null ? ExecutionPostingCursor.NO_MORE_DOCS : cursor.advanceTo(target);
        });
    }

    int advance(final int target) {
        if (this.started && (this.document == ExecutionPostingCursor.NO_MORE_DOCS || this.document >= target)) {
            return this.document;
        }
        if (this.count >= this.denseThreshold) {
            return advanceDense(target);
        }
        if (!this.started) {
            for (int child = 0; child < this.heap.length; child++) {
                final int doc = this.navigator.applyAsInt(child, target);
                if (doc >= 0) {
                    this.heap[this.size] = key(doc, child);
                    this.size++;
                }
            }
            for (int parent = this.size / 2 - 1; parent >= 0; parent--) {
                siftDown(parent, this.heap[parent]);
            }
            this.started = true;
        } else {
            for (int i = 0; i < this.count; i++) {
                advanceChild(this.contributors[i], target);
            }
            while (this.size > 0 && doc(this.heap[0]) < target) {
                advanceChild(pop(), target);
            }
        }
        this.count = 0;
        this.document = this.size == 0 ? ExecutionPostingCursor.NO_MORE_DOCS : doc(this.heap[0]);
        while (this.size > 0 && doc(this.heap[0]) == this.document) {
            this.contributors[this.count] = pop();
            this.count++;
        }
        return this.document;
    }

    private int advanceDense(final int target) {
        this.size = 0;
        this.count = 0;
        int minimum = ExecutionPostingCursor.NO_MORE_DOCS;
        for (int child = 0; child < this.heap.length; child++) {
            final int doc = this.navigator.applyAsInt(child, target);
            if (doc >= 0) {
                this.heap[this.size] = key(doc, child);
                this.size++;
                if (minimum < 0 || doc < minimum) {
                    minimum = doc;
                }
            }
        }
        // Heads were visited in source order. Keep the contributing group in that same order.
        final int heads = this.size;
        this.size = 0;
        for (int i = 0; i < heads; i++) {
            final long head = this.heap[i];
            if (doc(head) == minimum) {
                this.contributors[this.count] = (int) head;
                this.count++;
            } else {
                this.heap[this.size] = head;
                this.size++;
            }
        }
        for (int parent = this.size / 2 - 1; parent >= 0; parent--) {
            siftDown(parent, this.heap[parent]);
        }
        this.document = minimum;
        return minimum;
    }

    int count() {
        return this.count;
    }

    int contributor(final int index) {
        return this.contributors[index];
    }

    private void advanceChild(final int child, final int target) {
        final int doc = this.navigator.applyAsInt(child, target);
        if (doc < 0) {
            return;
        }
        final long value = key(doc, child);
        int slot = this.size;
        this.size++;
        while (slot > 0) {
            final int parent = (slot - 1) >>> 1;
            if (this.heap[parent] <= value) {
                break;
            }
            this.heap[slot] = this.heap[parent];
            slot = parent;
        }
        this.heap[slot] = value;
    }

    private int pop() {
        final int child = (int) this.heap[0];
        this.size--;
        if (this.size > 0) {
            siftDown(0, this.heap[this.size]);
        }
        return child;
    }

    private void siftDown(final int from, final long value) {
        int slot = from;
        while (slot < this.size / 2) {
            int child = 2 * slot + 1;
            if (child + 1 < this.size && this.heap[child + 1] < this.heap[child]) {
                child++;
            }
            if (value <= this.heap[child]) {
                break;
            }
            this.heap[slot] = this.heap[child];
            slot = child;
        }
        this.heap[slot] = value;
    }

    private static long key(final int doc, final int child) {
        return ((long) doc << Integer.SIZE) | child;
    }

    private static int doc(final long key) {
        return (int) (key >>> Integer.SIZE);
    }
}
