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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.manifest.ReaderSnapshot;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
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
 * JMH benchmarks for resident reader snapshot pinning and search over pinned generations.
 *
 * <p>Snapshot acquire/release and current-snapshot search methods provide public API allocation
 * evidence. Explicit old-snapshot search uses package-visible resident snapshot search and is
 * labeled as package/internal evidence. The commit churn method intentionally includes public add
 * mutation construction and generation publication while snapshots are retained, so it is
 * setup-sensitive lifecycle evidence rather than a pure pin-count hot-path measurement.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentSnapshotPinningBenchmark {

    /** Measures public snapshot acquisition, pin increment, close, and pin release. */
    @Benchmark
    public long acquireAndReleaseSnapshot(final SnapshotState state) {
        try (ReaderSnapshot snapshot = state.kernel.acquireReaderSnapshot()) {
            return snapshot.manifestSnapshot().generation().value();
        }
    }

    /** Measures package-visible search of an old generation retained by an explicit pinned snapshot. */
    @Benchmark
    public SearchResult packageSearchOldPinnedSnapshot(final SnapshotState state) {
        return state.kernel.search(state.request, state.oldPinnedSnapshot);
    }

    /** Measures public search through the current generation after deterministic commit churn. */
    @Benchmark
    public SearchResult searchCurrentSnapshotAfterCommitChurn(final SnapshotState state) {
        return state.kernel.search(state.request);
    }

    /** Measures commit churn while old generations are pinned by retained reader snapshots. */
    @Benchmark
    public long retainGenerationsUnderCommitChurn(final ChurnState state) {
        long checksum = 0L;
        for (int churn = 0; churn < state.commitChurnCount; churn++) {
            final List<DocumentMutation> mutations = ResidentLifecycleBenchmarkData.addMutations(
                    state.nextDocumentId + churn,
                    1,
                    256,
                    "DENSE");
            state.kernel.applyMutations(mutations);
            checksum += ResidentLifecycleBenchmarkData.generation(state.kernel);
        }
        return checksum + state.retainedSnapshots.size();
    }

    /** Trial-scoped deterministic state for snapshot acquire and search benchmarks. */
    @State(Scope.Thread)
    public static class SnapshotState {

        /** Initial M2 resident barrels created through the one-document-per-barrel public add path. */
        @Param({"4", "16"})
        public int initialOneDocumentBarrelCount;

        /** Number of retained current-generation snapshots. */
        @Param({"1", "8"})
        public int retainedSnapshotCount;

        /** Number of commits applied after acquiring the old pinned snapshot. */
        @Param({"1", "8"})
        public int commitChurnCount;

        /** Number of retained search hits. */
        @Param({"10", "100"})
        public int topK;

        ResidentTankerKernel kernel;
        ResidentReaderSnapshot oldPinnedSnapshot;
        List<ResidentReaderSnapshot> retainedSnapshots;
        SearchRequest request;

        /** Builds deterministic resident generations and retained snapshots. */
        @Setup(Level.Trial)
        public void setup() {
            this.kernel = ResidentLifecycleBenchmarkData.populatedM2Kernel(
                    this.initialOneDocumentBarrelCount,
                    256,
                    "DENSE",
                    ResidentExactSearcher.DEFAULT_BATCH_SIZE);
            this.request = ResidentLifecycleBenchmarkData.hitRequest(this.topK);
            this.oldPinnedSnapshot = (ResidentReaderSnapshot) this.kernel.acquireReaderSnapshot();
            this.retainedSnapshots = acquireSnapshots(this.kernel, this.retainedSnapshotCount);
            final int baseDocumentCount = this.initialOneDocumentBarrelCount;
            for (int churn = 0; churn < this.commitChurnCount; churn++) {
                this.kernel.applyMutations(ResidentLifecycleBenchmarkData.addMutations(
                        baseDocumentCount + churn,
                        1,
                        256,
                        "DENSE"));
            }
        }

        /** Releases all snapshots retained by this state. */
        @TearDown(Level.Trial)
        public void tearDown() {
            closeSnapshots(this.retainedSnapshots);
            if (this.oldPinnedSnapshot != null) {
                this.oldPinnedSnapshot.close();
            }
        }
    }

    /** Invocation-scoped state for destructive commit-churn benchmark. */
    @State(Scope.Thread)
    public static class ChurnState extends SnapshotState {

        private int nextDocumentId;

        /** Rebuilds churn state so each measured invocation starts from the same generation. */
        @Override
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentLifecycleBenchmarkData.populatedM2Kernel(
                    this.initialOneDocumentBarrelCount,
                    256,
                    "DENSE",
                    ResidentExactSearcher.DEFAULT_BATCH_SIZE);
            this.request = ResidentLifecycleBenchmarkData.hitRequest(this.topK);
            this.oldPinnedSnapshot = (ResidentReaderSnapshot) this.kernel.acquireReaderSnapshot();
            this.retainedSnapshots = acquireSnapshots(this.kernel, this.retainedSnapshotCount);
            this.nextDocumentId = this.initialOneDocumentBarrelCount;
        }

        /** Releases invocation-retained snapshots after destructive churn. */
        @Override
        @TearDown(Level.Invocation)
        public void tearDown() {
            closeSnapshots(this.retainedSnapshots);
            if (this.oldPinnedSnapshot != null) {
                this.oldPinnedSnapshot.close();
            }
        }
    }

    private static List<ResidentReaderSnapshot> acquireSnapshots(
            final ResidentTankerKernel kernel,
            final int retainedSnapshotCount) {
        final ArrayList<ResidentReaderSnapshot> snapshots = new ArrayList<>(retainedSnapshotCount);
        for (int index = 0; index < retainedSnapshotCount; index++) {
            snapshots.add((ResidentReaderSnapshot) kernel.acquireReaderSnapshot());
        }
        return snapshots;
    }

    private static void closeSnapshots(final List<ResidentReaderSnapshot> snapshots) {
        if (snapshots != null) {
            for (ResidentReaderSnapshot snapshot : snapshots) {
                snapshot.close();
            }
        }
    }
}
