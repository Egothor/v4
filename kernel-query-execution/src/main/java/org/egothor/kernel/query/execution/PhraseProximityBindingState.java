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
import java.util.Objects;

final class PhraseProximityBindingState {

    private static final int INITIAL_CLAUSE_CAPACITY = 2;

    private BoundPhraseProximityClause[] verifierInputs = new BoundPhraseProximityClause[INITIAL_CLAUSE_CAPACITY];
    private int verifierInputCount;
    private int nextClauseId;
    private int exactFallbackCount;
    private int noExecutableCount;
    private int failClosedCount;

    int nextClauseId() {
        final int clauseId = this.nextClauseId;
        this.nextClauseId++;
        return clauseId;
    }

    void recordVerifierInput(final BoundPhraseProximityClause clause) {
        Objects.requireNonNull(clause, "clause");
        ensureCapacity(this.verifierInputCount + 1);
        this.verifierInputs[this.verifierInputCount] = clause;
        this.verifierInputCount++;
    }

    void recordExactFallback() {
        this.exactFallbackCount++;
    }

    void recordNoExecutable() {
        this.noExecutableCount++;
    }

    void recordFailClosed() {
        this.failClosedCount++;
    }

    int verifierInputCount() {
        return this.verifierInputCount;
    }

    BoundPhraseProximityClause verifierInput(final int index) {
        Objects.checkIndex(index, this.verifierInputCount);
        return this.verifierInputs[index];
    }

    int exactFallbackCount() {
        return this.exactFallbackCount;
    }

    int noExecutableCount() {
        return this.noExecutableCount;
    }

    int failClosedCount() {
        return this.failClosedCount;
    }

    BoundPhraseProximityClause[] snapshotVerifierInputs() {
        return Arrays.copyOf(this.verifierInputs, this.verifierInputCount);
    }

    private void ensureCapacity(final int required) {
        if (required <= this.verifierInputs.length) {
            return;
        }
        int capacity = this.verifierInputs.length;
        while (capacity < required) {
            capacity <<= 1;
        }
        this.verifierInputs = Arrays.copyOf(this.verifierInputs, capacity);
    }
}
