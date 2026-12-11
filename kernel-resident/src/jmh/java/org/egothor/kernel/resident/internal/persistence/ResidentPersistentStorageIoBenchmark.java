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
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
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
 * Attribution benchmarks for persistent file I/O adjacent to publication.
 *
 * <p>These methods use the real M4 persistent readers and writers against temporary directories.
 * Write benchmarks include temp/final file creation and the configured file force behavior. They
 * measure writer primitives and validation adjacent to publication, not the complete writer-lock,
 * {@code CURRENT} swap, and post-{@code CURRENT} reopen lifecycle. Invocation-scoped fixtures make
 * {@code -prof gc} allocation results fixture-sensitive; timing smoke evidence remains useful, but
 * allocation numbers must not be cited as clean measured-operation allocation.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPersistentStorageIoBenchmark {

    /** Measures `.gdbb` write, validation, force, and final durable move into a fresh directory. */
    @Benchmark
    public ResidentPersistentEncodedBarrel writeEncodedBarrelFile(final EncodedBarrelWriteState state)
            throws IOException {
        return ResidentPersistentBarrelWriter.writeAndRead(
                state.invocationRoot,
                0L,
                0L,
                state.postingIndex,
                ResidentPersistentInternalBenchmarkData.POLICY,
                ResidentPersistentInternalBenchmarkData.BOUNDS);
    }

    /** Measures validated `.gdbb` read from a prepared file. */
    @Benchmark
    public ResidentPersistentEncodedBarrel readEncodedBarrelFile(final EncodedBarrelReadState state)
            throws IOException {
        return ResidentPersistentBarrelReader.read(
                state.barrelFile,
                state.barrelReference,
                ResidentPersistentInternalBenchmarkData.BOUNDS);
    }

    /** Measures generation-owned all-live `.gdbld` write and durable final move. */
    @Benchmark
    public Path writeLiveDocsFileAllLive(final LiveDocsWriteState state) throws IOException {
        return ResidentPersistentLiveDocsWriter.write(
                state.invocationRoot,
                0L,
                0L,
                state.allLiveDocs,
                ResidentPersistentInternalBenchmarkData.POLICY);
    }

    /** Measures generation-owned bitset `.gdbld` write and durable final move. */
    @Benchmark
    public Path writeLiveDocsFileBitset(final LiveDocsWriteState state) throws IOException {
        return ResidentPersistentLiveDocsWriter.write(
                state.invocationRoot,
                0L,
                0L,
                state.bitsetLiveDocs,
                ResidentPersistentInternalBenchmarkData.POLICY);
    }

    /** Measures generation-owned Pack7 deleted-list `.gdbld` write and durable final move. */
    @Benchmark
    public Path writeLiveDocsFilePack7DeletedList(final LiveDocsWriteState state) throws IOException {
        return ResidentPersistentLiveDocsWriter.write(
                state.invocationRoot,
                0L,
                0L,
                state.pack7LiveDocs,
                ResidentPersistentInternalBenchmarkData.POLICY);
    }

    /**
     * Measures manifest writer cost, including temp write, referenced-file validation, final move,
     * and force for prepared references.
     */
    @Benchmark
    public Path writeManifestFile(final ManifestWriteState state) throws IOException {
        final ResidentPersistentManifest manifest = new ResidentPersistentManifest(
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                state.entryCount,
                state.preparedEntries.entries(),
                ResidentPersistentInternalBenchmarkData.compatibility());
        return ResidentPersistentManifestWriter.write(
                state.invocationRoot,
                manifest,
                ResidentPersistentInternalBenchmarkData.POLICY);
    }

    /** Measures `CURRENT` temp write, validation, final move, and force for a known manifest target. */
    @Benchmark
    public Path writeCurrentPointer(final CurrentPointerWriteState state) throws IOException {
        return ResidentPersistentCurrentPointerWriter.write(
                state.invocationRoot,
                state.pointer,
                ResidentPersistentInternalBenchmarkData.POLICY);
    }

    /** Measures reopening `CURRENT -> manifest -> .gdbb/.gdbld` for a prepared persistent root. */
    @Benchmark
    public ResidentPersistentReopenResult reopenReferencedPersistentFiles(final ReopenState state)
            throws IOException {
        return ResidentPersistentManifestPublication.reopen(
                state.persistentRoot.root(),
                ResidentPersistentInternalBenchmarkData.BOUNDS);
    }

    /** Invocation-scoped state for encoded barrel writes. */
    @State(Scope.Thread)
    public static class EncodedBarrelWriteState extends InvocationDirectoryState {

        /** Number of unique terms encoded in the benchmark barrel. */
        @Param({"16", "64"})
        public int termCount;

        /** Maximum local document count encoded in the benchmark barrel. */
        @Param({"16"})
        public int maxDoc;

        ResidentEncodedPostingIndex postingIndex;

        /** Builds the reusable encoded posting index outside measured write time. */
        @Setup(Level.Trial)
        public void setupPostingIndex() {
            this.postingIndex = ResidentPersistentInternalBenchmarkData.encodedIndex(
                    this.termCount,
                    this.maxDoc,
                    1);
        }
    }

    /** Trial-scoped state for encoded barrel read validation. */
    @State(Scope.Thread)
    public static class EncodedBarrelReadState {

        /** Number of unique terms encoded in the benchmark barrel. */
        @Param({"16", "64"})
        public int termCount;

        private ResidentPersistentInternalBenchmarkData.PersistentRoot root;
        Path barrelFile;
        ResidentPersistentBarrelFileReference barrelReference;

        /** Prepares one persistent barrel once per parameter set. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.root = ResidentPersistentInternalBenchmarkData.persistentRoot(
                    "read-barrel",
                    1,
                    this.termCount,
                    16,
                    ResidentPersistentInternalBenchmarkData.LIVE_ALL);
            final ResidentPersistentManifestEntry entry =
                    this.root.manifestFile().manifest().entries().getFirst();
            this.barrelReference = entry.barrelFileReference();
            this.barrelFile = this.root.root().resolve(this.barrelReference.fileName());
        }

        /** Removes the prepared root after the trial. */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            if (this.root != null) {
                this.root.close();
            }
        }
    }

    /** Invocation-scoped state for liveDocs file writes. */
    @State(Scope.Thread)
    public static class LiveDocsWriteState extends InvocationDirectoryState {

        /** Maximum local document count represented by the liveDocs file. */
        @Param({"64", "4096"})
        public int maxDoc;

        ResidentPersistentLiveDocs allLiveDocs;
        ResidentPersistentLiveDocs pack7LiveDocs;
        ResidentPersistentLiveDocs bitsetLiveDocs;

        /** Precomputes liveDocs fixtures outside measured write time. */
        @Setup(Level.Trial)
        public void setupLiveDocs() {
            this.allLiveDocs = ResidentPersistentLiveDocs.allLive(this.maxDoc);
            this.pack7LiveDocs = ResidentPersistentInternalBenchmarkData.liveDocs(
                    this.maxDoc,
                    ResidentPersistentInternalBenchmarkData.LIVE_PACK7_SPARSE);
            this.bitsetLiveDocs = ResidentPersistentInternalBenchmarkData.liveDocs(
                    this.maxDoc,
                    ResidentPersistentInternalBenchmarkData.LIVE_HALF);
        }
    }

    /** Invocation-scoped state for manifest writes. */
    @State(Scope.Thread)
    public static class ManifestWriteState extends InvocationDirectoryState {

        /** Number of active manifest entries referenced by the generated manifest. */
        @Param({"1", "16"})
        public int entryCount;

        ResidentPersistentInternalBenchmarkData.PreparedEntries preparedEntries;

        /** Prepares referenced barrel and liveDocs files outside measured manifest write time. */
        @Override
        @Setup(Level.Invocation)
        public void setupInvocationDirectory() throws IOException {
            super.setupInvocationDirectory();
            boolean completed = false;
            try {
                this.preparedEntries = ResidentPersistentInternalBenchmarkData.prepareReferencedFiles(
                        this.invocationRoot,
                        this.entryCount,
                        16,
                        16,
                        ResidentPersistentInternalBenchmarkData.LIVE_ALL,
                        0L);
                completed = true;
            } finally {
                if (!completed) {
                    ResidentPersistentInternalBenchmarkData.deleteRecursively(this.invocationRoot);
                }
            }
        }
    }

    /** Invocation-scoped state for `CURRENT` pointer publication. */
    @State(Scope.Thread)
    public static class CurrentPointerWriteState extends InvocationDirectoryState {

        ResidentPersistentCurrentPointer pointer;

        /** Prepares a manifest target outside measured `CURRENT` write time. */
        @Override
        @Setup(Level.Invocation)
        public void setupInvocationDirectory() throws IOException {
            super.setupInvocationDirectory();
            boolean completed = false;
            try {
                final ResidentPersistentInternalBenchmarkData.PreparedEntries preparedEntries =
                        ResidentPersistentInternalBenchmarkData.prepareReferencedFiles(
                                this.invocationRoot,
                                1,
                                16,
                                16,
                                ResidentPersistentInternalBenchmarkData.LIVE_ALL,
                                0L);
                final ResidentPersistentManifest manifest = new ResidentPersistentManifest(
                        0L,
                        ResidentPersistentManifest.NO_BASE_GENERATION,
                        1L,
                        preparedEntries.entries(),
                        ResidentPersistentInternalBenchmarkData.compatibility());
                final Path manifestPath = ResidentPersistentManifestWriter.write(
                        this.invocationRoot,
                        manifest,
                        ResidentPersistentInternalBenchmarkData.POLICY);
                final ResidentPersistentManifestFile manifestFile =
                        ResidentPersistentManifestReader.read(manifestPath, this.invocationRoot);
                this.pointer = new ResidentPersistentCurrentPointer(
                        0L,
                        manifestPath.getFileName().toString(),
                        manifestFile.fileLength(),
                        manifestFile.fileChecksumCrc32c());
                completed = true;
            } finally {
                if (!completed) {
                    ResidentPersistentInternalBenchmarkData.deleteRecursively(this.invocationRoot);
                }
            }
        }
    }

    /** Trial-scoped state for full persistent reopen validation. */
    @State(Scope.Thread)
    public static class ReopenState {

        /** Number of active barrels referenced by the benchmark manifest. */
        @Param({"1", "16"})
        public int activeBarrelCount;

        ResidentPersistentInternalBenchmarkData.PersistentRoot persistentRoot;

        /** Prepares a complete persistent root once per parameter set. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.persistentRoot = ResidentPersistentInternalBenchmarkData.persistentRoot(
                    "reopen",
                    this.activeBarrelCount,
                    16,
                    16,
                    ResidentPersistentInternalBenchmarkData.LIVE_SPARSE);
        }

        /** Removes the prepared root after the trial. */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            if (this.persistentRoot != null) {
                this.persistentRoot.close();
            }
        }
    }

    /** Base state that provides one fresh temporary directory per measured invocation. */
    @State(Scope.Thread)
    public static class InvocationDirectoryState {

        Path invocationRoot;

        /** Creates the invocation directory outside measured operation time. */
        @Setup(Level.Invocation)
        public void setupInvocationDirectory() throws IOException {
            this.invocationRoot = ResidentPersistentInternalBenchmarkData.createRoot("storage-io");
        }

        /** Removes invocation artifacts after the measured operation. */
        @TearDown(Level.Invocation)
        public void tearDownInvocationDirectory() throws IOException {
            ResidentPersistentInternalBenchmarkData.deleteRecursively(this.invocationRoot);
        }
    }
}
