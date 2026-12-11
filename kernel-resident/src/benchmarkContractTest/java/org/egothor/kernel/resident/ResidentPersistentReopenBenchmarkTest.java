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

package org.egothor.kernel.resident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Verifies that JMH reopen fixtures and benchmark entry points preserve their contracts. */
final class ResidentPersistentReopenBenchmarkTest {

    @Test
    void benchmarkMethodsOpenBothRepresentationsAndKeepExpectedGenerations() throws IOException {
        final ResidentPersistentReopenBenchmark.ReopenState state = new ResidentPersistentReopenBenchmark.ReopenState();
        state.activeBarrelCount = 1;
        state.batchSize = 16;
        state.termCardinality = 16;
        state.setup();
        try {
            final ResidentPersistentReopenBenchmark benchmark = new ResidentPersistentReopenBenchmark();
            for (final boolean compact : new boolean[] {false, true}) {
                state.compactG5PostingEvidence = compact;
                assertEquals(0L, benchmark.openPersistentEmptyGeneration(state));
                assertEquals(2L, benchmark.openPersistentSingleBarrel(state));
                assertEquals(2L, benchmark.openPersistentManyBarrels(state));
                assertEquals(3L, benchmark.openPersistentAfterDelete(state));
                assertTrue(benchmark.openPersistentAfterMixedMutation(state) >= 3L);
            }
            state.batchSize = 0;
            assertThrows(IllegalArgumentException.class,
                    () -> benchmark.openPersistentSingleBarrel(state));
        } finally {
            state.tearDown();
        }
    }
}
