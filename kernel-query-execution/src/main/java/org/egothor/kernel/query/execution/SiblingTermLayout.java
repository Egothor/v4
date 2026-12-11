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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundExactTerm;

/** Physical operands of one synchronous Boolean operator and its logical score order. */
final class SiblingTermLayout {
    private final List<BoundExactBooleanQuery> operands;
    private final int[] physicalSlots;
    private final int[] heads;
    private final int[] next;
    private final double[] scores;
    private final int[] selected;
    private int count;

    // Each store links to the previous head for that physical slot, so a bulk array copy cannot construct these chains.
    @SuppressWarnings("PMD.AvoidArrayLoops")
    private SiblingTermLayout(final List<BoundExactBooleanQuery> operands, final int[] physicalSlots) {
        this.operands = operands;
        this.physicalSlots = physicalSlots;
        this.heads = new int[operands.size()];
        this.next = new int[physicalSlots.length];
        this.scores = new double[operands.size()];
        this.selected = new int[physicalSlots.length];
        Arrays.fill(this.heads, -1);
        for (int i = physicalSlots.length - 1; i >= 0; i--) {
            final int slot = physicalSlots[i];
            this.next[i] = this.heads[slot];
            this.heads[slot] = i;
        }
    }

    static SiblingTermLayout repeatedTerms(final List<BoundExactBooleanQuery> logical) {
        if (logical.size() < 2) {
            return null;
        }
        if (logical.size() == 2) {
            if (!(logical.getFirst() instanceof BoundExactTerm left) || !(logical.getLast() instanceof BoundExactTerm right)
                    || left.fieldId() != right.fieldId() || left.termHashHigh() != right.termHashHigh()
                    || left.termHashLow() != right.termHashLow()) {
                return null;
            }
            return new SiblingTermLayout(List.of(left), new int[] {0, 0});
        }
        final FieldTermSlots terms = new FieldTermSlots(logical.size());
        final int[] first = new int[logical.size()];
        final int[] slots = new int[logical.size()];
        final ArrayList<BoundExactBooleanQuery> physical = new ArrayList<>(logical.size());
        for (int i = 0; i < logical.size(); i++) {
            final BoundExactBooleanQuery operand = logical.get(i);
            if (operand instanceof BoundExactTerm term) {
                final int known = terms.size();
                final int key = terms.intern(term.fieldId(), term.termHashHigh(), term.termHashLow());
                if (key < known) {
                    slots[i] = first[key];
                    continue;
                }
                first[key] = physical.size();
            }
            slots[i] = physical.size();
            physical.add(operand);
        }
        return physical.size() == logical.size() ? null : new SiblingTermLayout(physical, slots);
    }

    List<BoundExactBooleanQuery> operands() {
        return this.operands;
    }

    void resetScores() {
        this.count = 0;
    }

    void recordScore(final int slot, final double score) {
        this.scores[slot] = score;
        for (int i = this.heads[slot]; i >= 0; i = this.next[i]) {
            this.selected[this.count] = i;
            this.count++;
        }
    }

    double sum() {
        double score = 0;
        if (this.count == this.physicalSlots.length) {
            for (final int slot : this.physicalSlots) {
                score += this.scores[slot];
            }
        } else {
            Arrays.sort(this.selected, 0, this.count);
            for (int i = 0; i < this.count; i++) {
                score += this.scores[this.physicalSlots[this.selected[i]]];
            }
        }
        return score;
    }
}
