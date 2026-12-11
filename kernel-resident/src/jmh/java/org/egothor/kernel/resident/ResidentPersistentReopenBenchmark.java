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

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Public persistent reopen benchmarks for M4-JMH-a.
 *
 * <p>Trial setup creates deterministic persistent roots through public APIs. The measured methods
 * call {@link ResidentTankerKernel#openPersistent(Path, ResidentPersistentOpenOptions)} against
 * existing storage and then close the opened instance. Repeated reopen measurements are warm
 * operating-system page-cache evidence unless an external cold-cache protocol is supplied. The
 * compact G5 parameter compares an unchanged persistent root under the two resident posting
 * representations; small one-document barrels do not establish whole-index heap savings.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPersistentReopenBenchmark {

    /** Measures reopening an existing empty generation-zero persistent root.
     * @param state trial fixture containing the persistent root
     * @return generation and active-barrel checksum
     * @throws IOException if the root cannot be opened
     */
    @Benchmark
    public long openPersistentEmptyGeneration(final ReopenState state) throws IOException {
        return reopenGeneration(state.emptyRoot, state.batchSize, state.termCardinality,
                state.compactG5PostingEvidence, 0, 0L);
    }

    /** Measures reopening a persistent root with one active encoded barrel.
     * @param state trial fixture containing the persistent root
     * @return generation and active-barrel checksum
     * @throws IOException if the root cannot be opened
     */
    @Benchmark
    public long openPersistentSingleBarrel(final ReopenState state) throws IOException {
        return reopenGeneration(state.singleBarrelRoot, state.batchSize, state.termCardinality,
                state.compactG5PostingEvidence, 1, 1L);
    }

    /** Measures reopening a persistent root across the configured active-barrel scaling point.
     * @param state trial fixture containing the persistent root
     * @return generation and active-barrel checksum
     * @throws IOException if the root cannot be opened
     */
    @Benchmark
    public long openPersistentManyBarrels(final ReopenState state) throws IOException {
        return reopenGeneration(
                state.manyBarrelRoot,
                state.batchSize,
                state.termCardinality,
                state.compactG5PostingEvidence,
                state.activeBarrelCount,
                1L);
    }

    /** Measures reopening after liveDocs-only delete publication.
     * @param state trial fixture containing the persistent root
     * @return generation and active-barrel checksum
     * @throws IOException if the root cannot be opened
     */
    @Benchmark
    public long openPersistentAfterDelete(final ReopenState state) throws IOException {
        return reopenGeneration(
                state.deletedRoot,
                state.batchSize,
                state.termCardinality,
                state.compactG5PostingEvidence,
                state.activeBarrelCount,
                2L);
    }

    /** Measures reopening after ordered mixed add/delete/update publication.
     * @param state trial fixture containing the persistent root
     * @return generation and active-barrel checksum
     * @throws IOException if the root cannot be opened
     */
    @Benchmark
    public long openPersistentAfterMixedMutation(final ReopenState state) throws IOException {
        return reopenAtLeastGeneration(
                state.mixedRoot,
                state.batchSize,
                state.termCardinality,
                state.compactG5PostingEvidence,
                state.activeBarrelCount,
                2L);
    }

    /** Trial-scoped persistent root fixture for public reopen measurements. */
    @State(Scope.Thread)
    public static class ReopenState {

        /** Active barrels used by many-barrel, delete, and mixed reopen states. */
        @Param({"1", "16"})
        public int activeBarrelCount;

        /** Background deterministic term cardinality used by generated benchmark documents. */
        @Param({"128"})
        public int termCardinality;

        /** Search and delete decode batch size used by the public persistent kernel. */
        @Param({"16"})
        public int batchSize;

        /** Selects eager or compact G5 posting representation for the measured reopen. */
        @Param({"false", "true"})
        public boolean compactG5PostingEvidence;

        private Path emptyRoot;
        private Path singleBarrelRoot;
        private Path manyBarrelRoot;
        private Path deletedRoot;
        private Path mixedRoot;

        /** Builds representative persistent roots outside measured reopen calls.
         * @throws IOException if fixture creation fails
         */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            try {
                this.emptyRoot = ResidentPersistentBenchmarkData.createRoot("reopen-empty");
                try (ResidentTankerKernel ignored = ResidentPersistentBenchmarkData.openPersistent(
                        this.emptyRoot,
                        this.batchSize,
                        this.termCardinality)) {
                    ignored.commit();
                }
                this.singleBarrelRoot = ResidentPersistentBenchmarkData.createRoot("reopen-single");
                ResidentPersistentBenchmarkData.prepareSeededRoot(
                        this.singleBarrelRoot,
                        1,
                        this.termCardinality,
                        "DENSE",
                        this.batchSize);
                this.manyBarrelRoot = ResidentPersistentBenchmarkData.createRoot("reopen-many");
                ResidentPersistentBenchmarkData.prepareSeededRoot(
                        this.manyBarrelRoot,
                        this.activeBarrelCount,
                        this.termCardinality,
                        "DENSE",
                        this.batchSize);
                this.deletedRoot = ResidentPersistentBenchmarkData.createRoot("reopen-deleted");
                ResidentPersistentBenchmarkData.prepareDeletedRoot(
                        this.deletedRoot,
                        this.activeBarrelCount,
                        this.termCardinality,
                        this.batchSize);
                this.mixedRoot = ResidentPersistentBenchmarkData.createRoot("reopen-mixed");
                ResidentPersistentBenchmarkData.prepareMixedRoot(
                        this.mixedRoot,
                        this.activeBarrelCount,
                        this.termCardinality,
                        this.batchSize);
            } catch (IOException failure) {
                cleanAfterFailedSetup(failure);
                throw failure;
            }
        }

        /** Removes all trial roots after the benchmark parameter set completes.
         * @throws IOException if fixture cleanup fails
         */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            ResidentPersistentBenchmarkData.deleteRecursively(this.emptyRoot);
            ResidentPersistentBenchmarkData.deleteRecursively(this.singleBarrelRoot);
            ResidentPersistentBenchmarkData.deleteRecursively(this.manyBarrelRoot);
            ResidentPersistentBenchmarkData.deleteRecursively(this.deletedRoot);
            ResidentPersistentBenchmarkData.deleteRecursively(this.mixedRoot);
        }

        private void cleanAfterFailedSetup(final IOException failure) {
            try {
                tearDown();
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
        }
    }

    private static long reopenGeneration(
            final Path root,
            final int batchSize,
            final int termCardinality,
            final boolean compactG5PostingEvidence,
            final int expectedActiveBarrels,
            final long expectedGeneration) throws IOException {
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(root,
                ResidentPersistentBenchmarkData.options(batchSize, termCardinality)
                        .withCompactG5PostingEvidence(compactG5PostingEvidence))) {
            final long generation = kernel.commit();
            if (generation != expectedGeneration) {
                throw new IllegalStateException("Unexpected reopened generation: " + generation);
            }
            final int activeBarrels = kernel.activeManifest().activeBarrels().size();
            if (activeBarrels != expectedActiveBarrels) {
                throw new IllegalStateException("Unexpected reopened active barrel count: " + activeBarrels);
            }
            return generation + activeBarrels;
        }
    }

    private static long reopenAtLeastGeneration(
            final Path root,
            final int batchSize,
            final int termCardinality,
            final boolean compactG5PostingEvidence,
            final int minimumActiveBarrels,
            final long expectedGeneration) throws IOException {
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(root,
                ResidentPersistentBenchmarkData.options(batchSize, termCardinality)
                        .withCompactG5PostingEvidence(compactG5PostingEvidence))) {
            final long generation = kernel.commit();
            if (generation != expectedGeneration) {
                throw new IllegalStateException("Unexpected reopened generation: " + generation);
            }
            final int activeBarrels = kernel.activeManifest().activeBarrels().size();
            if (activeBarrels < minimumActiveBarrels) {
                throw new IllegalStateException("Unexpected reopened active barrel count: " + activeBarrels);
            }
            return generation + activeBarrels;
        }
    }
}
