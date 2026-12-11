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

/** Verifies that public persistent JMH search fixtures execute their selected queries. */
final class ResidentPersistentExactSearchBenchmarkTest {

    @Test
    void searchFixtureCoversHitAndMissQueries() throws IOException {
        assertSearchFixtureResult("HIT", 1L);
        assertSearchFixtureResult("MISS", 0L);
        final ResidentPersistentExactSearchBenchmark.SearchState invalid =
                new ResidentPersistentExactSearchBenchmark.SearchState();
        invalid.queryMode = "UNKNOWN";
        assertThrows(IllegalArgumentException.class, invalid::setup);
    }

    private static void assertSearchFixtureResult(final String mode, final long expected) throws IOException {
        final ResidentPersistentExactSearchBenchmark benchmark = new ResidentPersistentExactSearchBenchmark();
        final ResidentPersistentExactSearchBenchmark.SearchState state =
                new ResidentPersistentExactSearchBenchmark.SearchState();
        state.activeBarrelCount = 1;
        state.liveDocsDensity = "ALL";
        state.queryMode = mode;
        state.topK = 1;
        state.batchSize = 16;
        state.termCardinality = 16;
        state.setup();
        try {
            assertEquals(expected, benchmark.publicPersistentSearchCurrentSnapshot(state).totalHits());
        } finally {
            state.tearDown();
        }
    }

    @Test
    void scalingFixtureExecutesItsBenchmarkAndRejectsInvalidTopK() throws IOException {
        final ResidentPersistentExactSearchBenchmark.ScalingSearchState state =
                new ResidentPersistentExactSearchBenchmark.ScalingSearchState();
        state.activeBarrelCount = 1;
        state.topK = 1;
        state.batchSize = 16;
        state.termCardinality = 16;
        state.setup();
        try {
            final ResidentPersistentExactSearchBenchmark benchmark = new ResidentPersistentExactSearchBenchmark();
            assertEquals(1L, benchmark.activeBarrelScalingPersistentSearch(state).totalHits());
        } finally {
            state.tearDown();
        }
        final ResidentPersistentExactSearchBenchmark.ScalingSearchState invalid =
                new ResidentPersistentExactSearchBenchmark.ScalingSearchState();
        invalid.topK = -1;
        assertThrows(IllegalArgumentException.class, invalid::setup);
    }

    @Test
    void mediumProfileFixtureProducesSearchableReopenedState() throws IOException {
        final ResidentPersistentExactSearchBenchmark.MediumPersistentProfileSearchState state =
                new ResidentPersistentExactSearchBenchmark.MediumPersistentProfileSearchState();
        state.topK = 1;
        state.batchSize = 16;
        state.setup();
        try {
            final ResidentPersistentExactSearchBenchmark benchmark = new ResidentPersistentExactSearchBenchmark();
            assertTrue(benchmark.publicMediumPersistentProfileWarmSearch(state).totalHits() > 0L);
        } finally {
            state.tearDown();
        }
    }
}
