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
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Attribution benchmarks for persistent writer-lock and pointer publication coordination.
 *
 * <p>The production publication lock acquisition method is private inside manifest publication.
 * These benchmarks measure the same deterministic NIO lock primitive without adding production
 * benchmark hooks, public APIs, or module exports. The failed-lock benchmark covers same-JVM
 * overlapping-lock failure, not cross-process operating-system lock contention. The current-pointer
 * coordination benchmark uses invocation-scoped file fixtures, so {@code -prof gc} allocation
 * numbers for that method are fixture-sensitive.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPersistentWriterLockBenchmark {

    /** Measures open, uncontended try-lock, release, and close for the writer lock file. */
    @Benchmark
    public int acquireReleaseWriterLock(final LockFileState state) throws IOException {
        try (FileChannel channel = FileChannel.open(
                state.lockPath,
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE)) {
            try (FileLock lock = channel.tryLock()) {
                if (lock == null) {
                    throw new IllegalStateException("Uncontended benchmark writer lock was unavailable.");
                }
                return 1;
            }
        }
    }

    /** Measures deterministic same-JVM overlapping-lock failure using an already-held lock. */
    @Benchmark
    public int failedRequiredWriterLockContention(final HeldLockState state) throws IOException {
        try (FileChannel channel = FileChannel.open(
                state.lockPath,
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE)) {
            try {
                final FileLock lock = channel.tryLock();
                if (lock == null) {
                    return 1;
                }
                lock.release();
                throw new IllegalStateException("Contended benchmark writer lock was unexpectedly acquired.");
            } catch (final OverlappingFileLockException exception) {
                return 1;
            }
        }
    }

    /** Measures the lock/release scope on an already-open writer-lock channel. */
    @Benchmark
    public int publicationLockScopeNoOp(final OpenChannelLockState state) throws IOException {
        try (FileLock lock = state.channel.tryLock()) {
            if (lock == null) {
                throw new IllegalStateException("Uncontended open-channel benchmark writer lock was unavailable.");
            }
            return 1;
        }
    }

    /** Measures current-pointer write coordination in isolation from full manifest publication. */
    @Benchmark
    public Path currentPointerPublicationCoordinationCost(final CurrentPointerState state) throws IOException {
        return ResidentPersistentCurrentPointerWriter.write(
                state.invocationRoot,
                state.pointer,
                ResidentPersistentInternalBenchmarkData.POLICY);
    }

    /** Trial-scoped state for writer-lock file path benchmarks. */
    @State(Scope.Thread)
    public static class LockFileState {

        Path root;
        Path lockPath;

        /** Prepares the lock file path. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.root = ResidentPersistentInternalBenchmarkData.createRoot("writer-lock");
            this.lockPath = this.root.resolve("WRITE.lock");
        }

        /** Removes lock files after the trial. */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            ResidentPersistentInternalBenchmarkData.deleteRecursively(this.root);
        }
    }

    /** Trial-scoped state with a deterministic held writer lock. */
    @State(Scope.Thread)
    public static class HeldLockState extends LockFileState {

        private FileChannel heldChannel;
        private FileLock heldLock;

        /** Acquires a held writer lock before contention measurement. */
        @Override
        @Setup(Level.Trial)
        public void setup() throws IOException {
            super.setup();
            boolean completed = false;
            try {
                this.heldChannel = FileChannel.open(
                        this.lockPath,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE);
                this.heldLock = this.heldChannel.tryLock();
                if (this.heldLock == null) {
                    throw new IllegalStateException("Benchmark could not acquire the held writer lock.");
                }
                completed = true;
            } finally {
                if (!completed) {
                    tearDown();
                }
            }
        }

        /** Releases the held writer lock. */
        @Override
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            IOException failure = null;
            try {
                if (this.heldLock != null && this.heldLock.isValid()) {
                    this.heldLock.release();
                }
            } catch (final IOException exception) {
                failure = exception;
            }
            try {
                if (this.heldChannel != null && this.heldChannel.isOpen()) {
                    this.heldChannel.close();
                }
            } catch (final IOException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
            try {
                super.tearDown();
            } catch (final IOException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
            if (failure != null) {
                throw failure;
            }
        }
    }

    /** Trial-scoped state with an already-open writer-lock channel. */
    @State(Scope.Thread)
    public static class OpenChannelLockState extends LockFileState {

        FileChannel channel;

        /** Opens the writer-lock channel once per trial. */
        @Override
        @Setup(Level.Trial)
        public void setup() throws IOException {
            super.setup();
            boolean completed = false;
            try {
                this.channel = FileChannel.open(
                        this.lockPath,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE);
                completed = true;
            } finally {
                if (!completed) {
                    tearDown();
                }
            }
        }

        /** Closes the writer-lock channel after the trial. */
        @Override
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            IOException failure = null;
            try {
                if (this.channel != null) {
                    this.channel.close();
                }
            } catch (final IOException exception) {
                failure = exception;
            }
            try {
                super.tearDown();
            } catch (final IOException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
            if (failure != null) {
                throw failure;
            }
        }
    }

    /** Invocation-scoped state for isolated `CURRENT` pointer publication coordination. */
    @State(Scope.Thread)
    public static class CurrentPointerState {

        Path invocationRoot;
        ResidentPersistentCurrentPointer pointer;

        /** Prepares a valid manifest target outside measured `CURRENT` pointer write time. */
        @Setup(Level.Invocation)
        public void setup() throws IOException {
            this.invocationRoot = ResidentPersistentInternalBenchmarkData.createRoot("current-pointer");
            boolean completed = false;
            try {
                final ResidentPersistentInternalBenchmarkData.PreparedEntries preparedEntries =
                        ResidentPersistentInternalBenchmarkData.prepareReferencedFiles(
                                this.invocationRoot,
                                1,
                                8,
                                8,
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

        /** Removes invocation artifacts after the measured pointer write. */
        @TearDown(Level.Invocation)
        public void tearDown() throws IOException {
            ResidentPersistentInternalBenchmarkData.deleteRecursively(this.invocationRoot);
        }
    }
}
