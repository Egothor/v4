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

package org.egothor.kernel.resident.internal.persistence;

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
 * Attribution benchmarks for generation-owned liveDocs rewrite cost.
 *
 * <p>M4 rewrites liveDocs into new generation-owned `.gdbld` files. These benchmarks do not model
 * prior-generation `.gdbld` reuse, clone/reflink optimization, or cleanup of obsolete files.
 * Invocation-scoped directories make {@code -prof gc} allocation results fixture-sensitive; do not
 * cite allocation values as clean liveDocs-writer allocation without a separate isolated protocol.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPersistentLiveDocsRewriteBenchmark {

    /** Measures rewriting all-live liveDocs files for a fixed active barrel set. */
    @Benchmark
    public Path rewriteAllLiveDocsForActiveBarrels(final FixedAllLiveRewriteState state) throws IOException {
        return state.rewrite();
    }

    /** Measures rewriting bitset liveDocs files for a fixed active barrel set. */
    @Benchmark
    public Path rewriteBitsetLiveDocsForActiveBarrels(final FixedBitsetRewriteState state) throws IOException {
        return state.rewrite();
    }

    /** Measures liveDocs rewrite scaling by active barrel count. */
    @Benchmark
    public Path liveDocsRewriteActiveBarrelScaling(final ActiveBarrelScalingState state) throws IOException {
        return state.rewrite();
    }

    /** Measures liveDocs rewrite scaling by delete density. */
    @Benchmark
    public Path liveDocsRewriteDeleteDensityScaling(final DeleteDensityScalingState state) throws IOException {
        return state.rewrite();
    }

    /** Fixed all-live rewrite state. */
    @State(Scope.Thread)
    public static class FixedAllLiveRewriteState extends RewriteState {

        /** Configures fixed all-live parameters. */
        @Setup(Level.Trial)
        public void setupParameters() {
            this.activeBarrelCount = 8;
            this.maxDoc = 1024;
            this.liveDocsDensity = ResidentPersistentInternalBenchmarkData.LIVE_ALL;
        }
    }

    /** Fixed bitset rewrite state. */
    @State(Scope.Thread)
    public static class FixedBitsetRewriteState extends RewriteState {

        /** Configures fixed bitset parameters. */
        @Setup(Level.Trial)
        public void setupParameters() {
            this.activeBarrelCount = 8;
            this.maxDoc = 1024;
            this.liveDocsDensity = ResidentPersistentInternalBenchmarkData.LIVE_HALF;
        }
    }

    /** Active-barrel scaling rewrite state. */
    @State(Scope.Thread)
    public static class ActiveBarrelScalingState extends RewriteState {

        /** Number of active barrels whose liveDocs files are rewritten. */
        @Param({"1", "16", "64"})
        public int activeBarrels;

        /** Configures fixed maxDoc and density for active-barrel scaling. */
        @Setup(Level.Trial)
        public void setupParameters() {
            this.activeBarrelCount = this.activeBarrels;
            this.maxDoc = 256;
            this.liveDocsDensity = ResidentPersistentInternalBenchmarkData.LIVE_SPARSE;
        }
    }

    /** Delete-density scaling rewrite state. */
    @State(Scope.Thread)
    public static class DeleteDensityScalingState extends RewriteState {

        /** LiveDocs representation and delete density. */
        @Param({"ALL_LIVE", "PACK7_SPARSE_DELETED", "SPARSE_DELETED", "HALF_DELETED"})
        public String density;

        /** Configures fixed active-barrel count and maxDoc for density scaling. */
        @Setup(Level.Trial)
        public void setupParameters() {
            this.activeBarrelCount = 8;
            this.maxDoc = 1024;
            this.liveDocsDensity = this.density;
        }
    }

    /** Invocation-scoped liveDocs rewrite state. */
    @State(Scope.Thread)
    public static class RewriteState {

        int activeBarrelCount;
        int maxDoc;
        String liveDocsDensity;
        private Path invocationRoot;
        private ResidentPersistentLiveDocs liveDocs;

        /** Prepares one fresh destination directory per measured rewrite. */
        @Setup(Level.Invocation)
        public void setupInvocation() throws IOException {
            this.invocationRoot = ResidentPersistentInternalBenchmarkData.createRoot("livedocs-rewrite");
            this.liveDocs = ResidentPersistentInternalBenchmarkData.liveDocs(this.maxDoc, this.liveDocsDensity);
        }

        /** Removes invocation artifacts after the measured rewrite. */
        @TearDown(Level.Invocation)
        public void tearDownInvocation() throws IOException {
            ResidentPersistentInternalBenchmarkData.deleteRecursively(this.invocationRoot);
        }

        Path rewrite() throws IOException {
            Path lastPath = this.invocationRoot;
            for (int barrelIndex = 0; barrelIndex < this.activeBarrelCount; barrelIndex++) {
                lastPath = ResidentPersistentLiveDocsWriter.write(
                        this.invocationRoot,
                        1L,
                        barrelIndex,
                        this.liveDocs,
                        ResidentPersistentInternalBenchmarkData.POLICY);
            }
            return lastPath;
        }
    }
}
