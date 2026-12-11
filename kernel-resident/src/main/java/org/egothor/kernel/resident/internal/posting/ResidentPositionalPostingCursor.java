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

import java.util.Objects;

/**
 * Internal cursor over sealed RAM positional posting evidence.
 *
 * <p>The cursor is package-private and exists only for resident build, validation, and future merge
 * code. It is not a public query cursor and it does not allocate while advancing through postings.</p>
 */
final class ResidentPositionalPostingCursor {

    private final int[] localDocIds;
    private final int[] positionStarts;
    private final int[] positionCounts;
    private final int[] positions;
    private final int startGroup;
    private final int endGroup;
    private int nextGroup;
    private int currentGroup;

    ResidentPositionalPostingCursor(
            final int[] localDocIds,
            final int[] positionStarts,
            final int[] positionCounts,
            final int[] positions,
            final int startGroup,
            final int endGroup) {
        this.localDocIds = Objects.requireNonNull(localDocIds, "localDocIds");
        this.positionStarts = Objects.requireNonNull(positionStarts, "positionStarts");
        this.positionCounts = Objects.requireNonNull(positionCounts, "positionCounts");
        this.positions = Objects.requireNonNull(positions, "positions");
        this.startGroup = startGroup;
        this.endGroup = endGroup;
        this.nextGroup = startGroup;
        this.currentGroup = -1;
    }

    boolean nextPosting() {
        if (this.nextGroup >= this.endGroup) {
            this.currentGroup = -1;
            return false;
        }
        this.currentGroup = this.nextGroup;
        this.nextGroup++;
        return true;
    }

    int localDocId() {
        ensurePositioned();
        return this.localDocIds[this.currentGroup];
    }

    int positionCount() {
        ensurePositioned();
        return this.positionCounts[this.currentGroup];
    }

    int positionAt(final int index) {
        ensurePositioned();
        final int count = this.positionCounts[this.currentGroup];
        if (index < 0 || index >= count) {
            throw new IndexOutOfBoundsException("position index is outside the current posting range: " + index);
        }
        return this.positions[this.positionStarts[this.currentGroup] + index];
    }

    void copyPositions(final int[] destination, final int offset) {
        ensurePositioned();
        Objects.requireNonNull(destination, "destination");
        final int count = this.positionCounts[this.currentGroup];
        if (offset < 0 || offset > destination.length - count) {
            throw new IndexOutOfBoundsException("destination does not have enough remaining position capacity.");
        }
        System.arraycopy(this.positions, this.positionStarts[this.currentGroup], destination, offset, count);
    }

    private void ensurePositioned() {
        if (this.currentGroup < this.startGroup || this.currentGroup >= this.endGroup) {
            throw new IllegalStateException("Positional posting cursor is not positioned on a posting.");
        }
    }
}
