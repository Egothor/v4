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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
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
 * Explicit resident persistent cleanup benchmarks for B5.
 *
 * <p>Each invocation rebuilds a deterministic persistent root because delete-mode cleanup mutates
 * the storage directory. The benchmark measures public cleanup classification, deletion, and
 * bounded result allocation costs. It is compile/smoke coverage for cleanup economics, not
 * production performance evidence.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPersistentCleanupBenchmark {

    /** Measures dry-run cleanup classification with obsolete and unknown files present. */
    @Benchmark
    public ResidentPersistentCleanupResult dryRunCleanupClassification(final CleanupState state) throws IOException {
        return state.kernel.cleanupPersistentStorage(state.dryRunOptions);
    }

    /** Measures delete-mode cleanup for obsolete files and stale known temporary artifacts. */
    @Benchmark
    public ResidentPersistentCleanupResult deleteModeCleanup(final CleanupState state) throws IOException {
        final ResidentPersistentCleanupResult result = state.kernel.cleanupPersistentStorage(state.deleteOptions);
        if (result.deletedFileCount() <= 0) {
            throw new IllegalStateException("Cleanup benchmark fixture produced no deleted files.");
        }
        return result;
    }

    /** Invocation-scoped cleanup fixture. */
    @State(Scope.Thread)
    public static class CleanupState {

        /** Number of active barrels before cleanup. */
        @Param({"4", "16"})
        public int activeBarrelCount;

        /** Number of extra unknown files created in the storage root. */
        @Param({"0", "16"})
        public int unknownFileCount;

        private Path root;
        private ResidentTankerKernel kernel;
        private ResidentPersistentCleanupOptions dryRunOptions;
        private ResidentPersistentCleanupOptions deleteOptions;

        /** Rebuilds a persistent root with obsolete liveDocs/manifests outside the measured call. */
        @Setup(Level.Invocation)
        public void setup() throws IOException {
            try {
                this.root = ResidentPersistentBenchmarkData.createRoot("cleanup");
                this.kernel = ResidentPersistentBenchmarkData.seededKernel(
                        this.root,
                        this.activeBarrelCount,
                        128,
                        "DENSE",
                        16);
                this.kernel.applyMutations(ResidentPersistentBenchmarkData.addMutations(
                        this.activeBarrelCount + 10_000,
                        1,
                        128));
                for (int index = 0; index < this.unknownFileCount; index++) {
                    Files.writeString(
                            this.root.resolve("unknown-" + index + ".txt"),
                            "unknown",
                            StandardCharsets.UTF_8);
                }
                Files.writeString(this.root.resolve("CURRENT.tmp"), "stale", StandardCharsets.UTF_8);
                this.dryRunOptions = new ResidentPersistentCleanupOptions(true, 0, Duration.ZERO, 16, true);
                this.deleteOptions = new ResidentPersistentCleanupOptions(false, 0, Duration.ZERO, 16, true);
            } catch (IOException failure) {
                cleanAfterFailedSetup(failure);
                throw failure;
            }
        }

        /** Closes the opened kernel and removes benchmark storage outside the measurement. */
        @TearDown(Level.Invocation)
        public void tearDown() throws IOException {
            if (this.kernel != null) {
                this.kernel.close();
            }
            ResidentPersistentBenchmarkData.deleteRecursively(this.root);
        }

        private void cleanAfterFailedSetup(final IOException failure) {
            try {
                tearDown();
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
        }
    }
}
