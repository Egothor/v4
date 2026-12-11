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

package org.egothor.kernel.resident.internal.posting;

import java.util.Arrays;

/** Immutable posting ordinal ranges with inline or external position markers. */
final class ResidentPositionMarkers {
    private static final int[] EMPTY = {};
    static final ResidentPositionMarkers NONE = new ResidentPositionMarkers(EMPTY, EMPTY, EMPTY);

    private final int[] values;
    private final int[] starts;
    private final int[] offsets;

    private ResidentPositionMarkers(final int[] values, final int[] starts, final int[] offsets) {
        this.values = values;
        this.starts = starts;
        this.offsets = offsets;
    }

    static ResidentPositionMarkers fromDense(final int[] source) {
        int count = 0;
        int runs = 0;
        for (int i = 0; i < source.length; i++) {
            if (source[i] != -1) {
                count++;
                if (i == 0 || source[i - 1] == -1) {
                    runs++;
                }
            }
        }
        if (count == 0) {
            return NONE;
        }
        final int[] values = new int[count];
        final int[] starts = new int[runs];
        final int[] offsets = new int[runs + 1];
        int out = 0;
        int run = 0;
        for (int i = 0; i < source.length; i++) {
            if (source[i] != -1) {
                if (i == 0 || source[i - 1] == -1) {
                    starts[run] = i;
                    offsets[run] = out;
                    run++;
                }
                values[out] = source[i];
                out++;
            }
        }
        offsets[runs] = out;
        return new ResidentPositionMarkers(values, starts, offsets);
    }

    static ResidentPositionMarkers fromPages(final int[] markers, final int[] counts,
            final int[] modes, final int eagerCount) {
        if (eagerCount == 0 || markers.length == eagerCount) {
            if (markers.length != eagerCount) {
                throw new IllegalArgumentException("Markers require aligned eager posting evidence.");
            }
            return fromDense(markers);
        }
        int runs = 0;
        int expected = 0;
        for (int i = 0; i < modes.length; i++) {
            if (modes[i] != ResidentG5PositionMode.POSITION_NONE.persistentId()) {
                expected = Math.addExact(expected, counts[i]);
                if (i == 0 || modes[i - 1] == ResidentG5PositionMode.POSITION_NONE.persistentId()) {
                    runs++;
                }
            }
        }
        if (expected != markers.length) {
            throw new IllegalArgumentException("Eager positional pages require aligned posting markers.");
        }
        if (runs == 0) {
            return NONE;
        }
        final int[] starts = new int[runs];
        final int[] offsets = new int[runs + 1];
        int run = 0;
        int ordinal = 0;
        int out = 0;
        for (int i = 0; i < modes.length; i++) {
            if (modes[i] != ResidentG5PositionMode.POSITION_NONE.persistentId()) {
                if (i == 0 || modes[i - 1] == ResidentG5PositionMode.POSITION_NONE.persistentId()) {
                    starts[run] = ordinal;
                    offsets[run] = out;
                    run++;
                }
                out += counts[i];
            }
            ordinal = Math.addExact(ordinal, counts[i]);
        }
        offsets[runs] = out;
        return new ResidentPositionMarkers(markers, starts, offsets);
    }

    boolean isEmpty() {
        return this.values.length == 0;
    }

    int at(final int ordinal) {
        int run = Arrays.binarySearch(this.starts, ordinal);
        if (run < 0) {
            run = -run - 2;
        }
        if (run < 0 || ordinal - this.starts[run] >= this.offsets[run + 1] - this.offsets[run]) {
            return -1;
        }
        return this.values[this.offsets[run] + (ordinal - this.starts[run])];
    }

    void copy(final int start, final int[] destination, final int count) {
        Arrays.fill(destination, 0, count, -1);
        int run = Arrays.binarySearch(this.starts, start);
        if (run < 0) {
            run = Math.max(0, -run - 2);
        }
        final int limit = Math.addExact(start, count);
        while (run < this.starts.length && this.starts[run] < limit) {
            final int first = Math.max(start, this.starts[run]);
            final int end = Math.min(limit, this.starts[run] + (this.offsets[run + 1] - this.offsets[run]));
            if (first < end) {
                System.arraycopy(this.values, this.offsets[run] + (first - this.starts[run]),
                        destination, first - start, end - first);
            }
            run++;
        }
    }

    boolean any(final int start, final int end, final boolean externalOnly,
            final ResidentLocalDocIdRemapping remapping, final int[] docs) {
        if (this.values.length == 0) {
            return false;
        }
        int run = Arrays.binarySearch(this.starts, start);
        if (run < 0) {
            run = Math.max(0, -run - 2);
        }
        while (run < this.starts.length && this.starts[run] < end) {
            final int stop = Math.min(end, this.starts[run] + (this.offsets[run + 1] - this.offsets[run]));
            for (int i = Math.max(start, this.starts[run]); i < stop; i++) {
                if ((!externalOnly || this.values[this.offsets[run] + (i - this.starts[run])] >= 0)
                        && (remapping == null || remapping.mappedLocalDocId(docs[i]) != ResidentLocalDocIdRemapping.DELETED)) {
                    return true;
                }
            }
            run++;
        }
        return false;
    }

    void visit(final int[] frequencies, final ResidentExternalPositionReferenceConsumer consumer, final boolean externalOnly) {
        for (int run = 0; run < this.starts.length; run++) {
            for (int i = this.offsets[run]; i < this.offsets[run + 1]; i++) {
                final int marker = this.values[i];
                if (!externalOnly || marker >= 0) {
                    consumer.accept(marker, frequencies[this.starts[run] + (i - this.offsets[run])]);
                }
            }
        }
    }
}
