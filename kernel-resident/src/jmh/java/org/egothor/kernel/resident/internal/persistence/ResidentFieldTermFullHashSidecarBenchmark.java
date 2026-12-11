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
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.query.execution.ExecutionPostingCursor;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentMetadataIndex;
import org.egothor.kernel.resident.internal.posting.ResidentBoundTermEntry;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidence;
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
import org.openjdk.jmh.annotations.Threads;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;
import org.openjdk.jmh.infra.ThreadParams;

/**
 * Eta benchmark-source coverage for the current {@code .gdbftk} full-hash path.
 *
 * <p>This benchmark exercises the implemented persistent full-hash sidecar descriptor attached to
 * {@link ResidentEncodedPostingIndex}, plus the default binary-search fallback path. The source is
 * milestone evidence only. It is not a production performance
 * qualification, a B9 gate, a release-readiness claim, or a replacement for later retained-heap,
 * cold-cache, mmap, and storage-profile qualification.</p>
 *
 * <p>Lookup and reusable-cursor-reset methods keep file I/O, sidecar construction, and validation
 * out of measured steady-state loops so they remain suitable for JMH GC profiling. Construction,
 * write, read, and activation methods measure those setup costs separately.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentFieldTermFullHashSidecarBenchmark {

    private static final int PAGE_TARGET_BYTES = 256;
    private static final int MAX_DOC = 1;
    private static final long OWNER_BARREL_ID = 41L;
    private static final long OWNER_GENERATION = 17L;
    private static final long OWNER_GDBB_LENGTH = 12_345_678L;
    private static final long OWNER_GDBB_CRC32C = 0x1357_9bdfL;
    private static final int RECORD_KIND_OFFSET = 0;
    private static final int RECORD_FIELD_ID_OFFSET = 4;
    private static final int RECORD_HASH_HIGH_OFFSET = 8;
    private static final int RECORD_HASH_LOW_OFFSET = 16;
    private static final int RECORD_POSTING_COUNT_OFFSET = 24;
    private static final int RECORD_FIRST_SLICE_OFFSET = 28;
    private static final int RECORD_SLICE_COUNT_OFFSET = 32;
    private static final int RECORD_TERM_INDEX_OFFSET = 44;
    private static final int MISSING_BUCKET =
            ResidentPersistentFieldTermFullHashSidecar.MISSING_BUCKET;

    /**
     * Measures the default binary-search fallback posting-count route for a large term table.
     *
     * @param state deterministic full-hash-sized fixture
     * @return checksum over posting-count lookup results
     */
    @Benchmark
    public long binaryPostingCountLookup(final FullHashLookupState state) {
        return postingCountChecksum(state.binaryIndex, state.schedule);
    }

    /**
     * Measures the production full-hash sidecar posting-count route.
     *
     * @param state deterministic full-hash-sized fixture
     * @return checksum over posting-count lookup results
     */
    @Benchmark
    public long fullHashPostingCountLookup(final FullHashLookupState state) {
        return postingCountChecksum(state.fullHashIndex, state.schedule);
    }

    /**
     * Measures the normal-reopen full-hash locator path where sorted metadata remains
     * authoritative after the shallow descriptor lookup succeeds.
     *
     * @param state deterministic full-hash-sized fixture
     * @return checksum over posting-count lookup results
     */
    @Benchmark
    public long shallowReopenPostingCountLookup(final FullHashLookupState state) {
        return postingCountChecksum(state.shallowReopenIndex, state.schedule);
    }

    /**
     * Measures the default sorted-metadata posting-count route for an intermediate term table.
     *
     * @param state deterministic intermediate sorted-metadata fixture
     * @return checksum over posting-count lookup results
     */
    @Benchmark
    public long intermediateSortedPostingCountLookup(final IntermediateSortedLookupState state) {
        return postingCountChecksum(state.sortedIndex, state.schedule);
    }

    /**
     * Measures the persistent full-hash descriptor bucket probe directly, without the posting-index
     * binding layer.
     *
     * @param state deterministic full-hash-sized fixture
     * @return checksum over bucket lookup and record data
     */
    @Benchmark
    public long fullHashLookupBucketOnly(final FullHashLookupState state) {
        long checksum = 0L;
        final LookupSchedule schedule = state.schedule;
        final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor = state.fullHashDescriptor;
        for (int index = 0; index < schedule.lookupCount(); index++) {
            final int bucket = descriptor.lookupBucket(
                    schedule.fieldId(index),
                    schedule.hashHigh(index),
                    schedule.hashLow(index));
            if (bucket >= 0) {
                checksum += descriptor.postingCountAtBucket(bucket);
                checksum += descriptor.firstSliceIndexAtBucket(bucket);
                checksum += descriptor.sliceCountAtBucket(bucket);
            } else {
                checksum--;
            }
        }
        return checksum;
    }

    /**
     * Measures binary-search fallback binding plus reusable cursor reset.
     *
     * @param state deterministic full-hash-sized fixture
     * @return number of successful cursor resets
     */
    @Benchmark
    public int binaryCursorReset(final FullHashLookupState state) {
        return cursorResetCount(state.binaryIndex, state.binaryCursor, state.schedule);
    }

    /**
     * Measures full-hash sidecar binding plus reusable cursor reset.
     *
     * @param state deterministic full-hash-sized fixture
     * @return number of successful cursor resets
     */
    @Benchmark
    public int fullHashCursorReset(final FullHashLookupState state) {
        return cursorResetCount(state.fullHashIndex, state.fullHashCursor, state.schedule);
    }

    /**
     * Measures normal-reopen full-hash locator binding plus reusable cursor reset.
     *
     * @param state deterministic full-hash-sized fixture
     * @return number of successful cursor resets
     */
    @Benchmark
    public int shallowReopenCursorReset(final FullHashLookupState state) {
        return cursorResetCount(state.shallowReopenIndex, state.shallowReopenCursor, state.schedule);
    }

    /**
     * Measures sorted-metadata binding plus reusable cursor reset for an intermediate term table.
     *
     * @param state deterministic intermediate sorted-metadata fixture
     * @return number of successful cursor resets
     */
    @Benchmark
    public int intermediateSortedCursorReset(final IntermediateSortedLookupState state) {
        return cursorResetCount(state.sortedIndex, state.sortedCursor, state.schedule);
    }

    /**
     * Measures binary-search fallback term binding plus cursor opening. This method intentionally
     * attributes the allocation behavior of cursor opening separately from reusable reset.
     *
     * @param state deterministic full-hash-sized fixture
     * @param blackhole JMH blackhole for the opened cursor
     * @return checksum over opened cursor state
     */
    @Benchmark
    public long binaryBindAndOpenCursor(final FullHashLookupState state, final Blackhole blackhole) {
        return bindAndOpenCursorChecksum(state.binaryIndex, state.schedule, blackhole);
    }

    /**
     * Measures full-hash term binding plus cursor opening. This method intentionally attributes
     * the allocation behavior of cursor opening separately from reusable reset.
     *
     * @param state deterministic full-hash-sized fixture
     * @param blackhole JMH blackhole for the opened cursor
     * @return checksum over opened cursor state
     */
    @Benchmark
    public long fullHashBindAndOpenCursor(final FullHashLookupState state, final Blackhole blackhole) {
        return bindAndOpenCursorChecksum(state.fullHashIndex, state.schedule, blackhole);
    }

    /**
     * Measures normal-reopen full-hash locator binding plus cursor opening. This keeps cursor
     * allocation separate from reusable reset while exercising the shallow activation lookup path.
     *
     * @param state deterministic full-hash-sized fixture
     * @param blackhole JMH blackhole for the opened cursor
     * @return checksum over opened cursor state
     */
    @Benchmark
    public long shallowReopenBindAndOpenCursor(final FullHashLookupState state, final Blackhole blackhole) {
        return bindAndOpenCursorChecksum(state.shallowReopenIndex, state.schedule, blackhole);
    }

    /**
     * Measures sorted-metadata term binding plus cursor opening for an intermediate term table.
     * This method intentionally attributes the allocation behavior of cursor opening separately from
     * reusable reset.
     *
     * @param state deterministic intermediate sorted-metadata fixture
     * @param blackhole JMH blackhole for the opened cursor
     * @return checksum over opened cursor state
     */
    @Benchmark
    public long intermediateSortedBindAndOpenCursor(
            final IntermediateSortedLookupState state,
            final Blackhole blackhole) {
        return bindAndOpenCursorChecksum(state.sortedIndex, state.schedule, blackhole);
    }

    /**
     * Measures current sequential sidecar construction with all sort records retained in memory.
     *
     * @param state deterministic sidecar I/O fixture
     * @return written file length
     * @throws IOException if the benchmark-owned file cannot be written
     */
    @Benchmark
    public long writeFullHashSidecarInMemorySort(final FullHashSidecarIoState state) throws IOException {
        return state.writeSidecarWithSortLimit(state.termCount);
    }

    /**
     * Measures current sequential sidecar construction with configured small sort runs, forcing
     * spill-to-disk run generation and bounded fan-in merge.
     *
     * @param state deterministic sidecar I/O fixture
     * @return written file length
     * @throws IOException if the benchmark-owned file cannot be written
     */
    @Benchmark
    public long writeFullHashSidecarSpillSort(final FullHashSidecarIoState state) throws IOException {
        return state.writeSidecarWithSortLimit(state.maxSortRecordsInMemory);
    }

    /**
     * Measures dense sidecar file write and validation-ready fsync behavior through the production
     * sidecar writer.
     *
     * @param state deterministic sidecar I/O fixture
     * @return written file length
     * @throws IOException if the benchmark-owned file cannot be written
     */
    @Benchmark
    public long writeFullHashSidecar(final FullHashSidecarIoState state) throws IOException {
        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                state.sidecarPath,
                state.ownerBinding,
                state.bucketCount,
                state.maximumProbeCount,
                state.policyFingerprint,
                state.metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        return Files.size(state.sidecarPath);
    }

    /**
     * Measures production sidecar read and validation from an existing benchmark-owned
     * {@code .gdbftk} file.
     *
     * @param state deterministic sidecar I/O fixture
     * @return validated descriptor term count
     * @throws IOException if the benchmark-owned file cannot be read
     */
    @Benchmark
    public int readFullHashSidecar(
            final FullHashSidecarIoState state) throws IOException {
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(
                state.sidecarPath,
                state.ownerBinding,
                state.policyFingerprint)) {
            return descriptor.termCount();
        }
    }

    /**
     * Measures activation validation by attaching a validated production full-hash descriptor to an
     * immutable resident posting index.
     *
     * @param state deterministic full-hash-sized fixture
     * @return posting index with the full-hash lookup attached
     */
    @Benchmark
    public ResidentEncodedPostingIndex activateFullHashLookup(final FullHashLookupState state) {
        return state.binaryIndex.withFieldTermFullHashLookup(state.fullHashDescriptor);
    }

    /**
     * Measures single-thread descriptor lookup for selected hit, miss, and probe-chain shapes.
     *
     * @param state benchmark-wide descriptor hot-path fixture
     * @return checksum over resolved or missed bindings
     */
    @Benchmark
    @Threads(1)
    public long descriptorHotPathSingleThread(final DescriptorHotPathState state, final ThreadParams threadParams) {
        return state.lookupChecksum(threadParams);
    }

    /**
     * Measures multi-thread descriptor lookup over the same descriptor set. The
     * {@code CURRENT_SYNCHRONIZED_FILE} mode measures the production synchronized descriptor, while
     * {@code BENCHMARK_THREAD_BUFFER_FILE} measures a benchmark-only shared-channel candidate with a
     * worker-local record buffer. This source is comparative benchmark coverage only; it does not
     * change production descriptor semantics.
     *
     * @param state benchmark-wide descriptor hot-path fixture
     * @return checksum over resolved or missed bindings
     */
    @Benchmark
    @Threads(8)
    public long descriptorHotPathEightThreads(final DescriptorHotPathState state, final ThreadParams threadParams) {
        return state.lookupChecksum(threadParams);
    }

    private static long postingCountChecksum(
            final ResidentEncodedPostingIndex index,
            final LookupSchedule schedule) {
        long checksum = 0L;
        for (int lookupIndex = 0; lookupIndex < schedule.lookupCount(); lookupIndex++) {
            checksum += index.postingCountForFieldTermKey(
                    schedule.fieldId(lookupIndex),
                    schedule.hashHigh(lookupIndex),
                    schedule.hashLow(lookupIndex));
        }
        return checksum;
    }

    private static int cursorResetCount(
            final ResidentEncodedPostingIndex index,
            final PostingCursor cursor,
            final LookupSchedule schedule) {
        int presentCount = 0;
        for (int lookupIndex = 0; lookupIndex < schedule.lookupCount(); lookupIndex++) {
            if (index.resetCursor(
                    cursor,
                    schedule.fieldId(lookupIndex),
                    schedule.hashHigh(lookupIndex),
                    schedule.hashLow(lookupIndex))) {
                presentCount++;
            }
        }
        return presentCount;
    }

    private static long bindAndOpenCursorChecksum(
            final ResidentEncodedPostingIndex index,
            final LookupSchedule schedule,
            final Blackhole blackhole) {
        long checksum = 0L;
        for (int lookupIndex = 0; lookupIndex < schedule.lookupCount(); lookupIndex++) {
            final ResidentBoundTermEntry entry = index.bindTermEntry(
                    schedule.fieldId(lookupIndex),
                    schedule.hashHigh(lookupIndex),
                    schedule.hashLow(lookupIndex));
            final ExecutionPostingCursor cursor = entry.openCursor();
            checksum += entry.termDocumentFrequency();
            checksum += cursor.exhausted() ? 0L : 1L;
            blackhole.consume(cursor);
        }
        return checksum;
    }

    /**
     * State for full-hash and large binary-fallback lookup methods.
     */
    @State(Scope.Thread)
    public static class FullHashLookupState {

        /** Number of sorted term rows. Default full-hash policy starts at this boundary. */
        @Param({"65536"})
        public int termCount;

        /** Number of primitive lookup keys probed by each invocation. */
        @Param({"4096"})
        public int lookupCount;

        /** Percentage of lookup keys that resolve to present terms. */
        @Param({"90", "0"})
        public int hitRatio;

        /** Number of distinct field identifiers represented in the term table. */
        @Param({"8"})
        public int fieldCount;

        /** Deterministic fixture seed. */
        @Param({"1393753992385309935"})
        public long seed;

        private SyntheticTermTable table;
        private LookupSchedule schedule;
        private ResidentEncodedPostingIndex binaryIndex;
        private ResidentEncodedPostingIndex fullHashIndex;
        private ResidentEncodedPostingIndex shallowReopenIndex;
        private ResidentPersistentFieldTermFullHashSidecar.Descriptor fullHashDescriptor;
        private PostingCursor binaryCursor;
        private PostingCursor fullHashCursor;
        private PostingCursor shallowReopenCursor;
        private Path descriptorDirectory;
        private Path descriptorSidecar;

        /**
         * Builds the deterministic large table, binary fallback index, and accepted full-hash
         * descriptor used by steady-state lookup methods.
         *
         * @throws IOException if the benchmark-owned setup sidecar cannot be written or read
         */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.table = SyntheticTermTable.createDescriptorHotPath(this.termCount, this.fieldCount, this.seed);
            this.schedule = LookupSchedule.create(
                    this.table,
                    this.lookupCount,
                    this.hitRatio,
                    this.seed ^ 0x38d4_1f3a_e71c_29b5L);
            this.binaryIndex = this.table.toPostingIndex();
            if (this.binaryIndex.fieldTermKeyPartialLookupAcceleratedForTesting()) {
                throw new IllegalStateException("Large binary-fallback fixture must not build the partial hash.");
            }
            this.descriptorDirectory = Files.createTempDirectory("egothor-full-hash-descriptor-jmh-");
            this.descriptorSidecar = this.descriptorDirectory.resolve("field-term-lookup.gdbftk");
            this.fullHashDescriptor = createDescriptor(this.table, this.descriptorSidecar);
            this.fullHashIndex = this.binaryIndex.withFieldTermFullHashLookup(this.fullHashDescriptor);
            this.shallowReopenIndex =
                    this.binaryIndex.withTrustedFieldTermFullHashLookupForReopen(this.fullHashDescriptor);
            if (!this.fullHashIndex.fieldTermKeyFullHashLookupAcceleratedForTesting()) {
                throw new IllegalStateException("Full-hash fixture did not attach the sidecar descriptor.");
            }
            if (!this.shallowReopenIndex.fieldTermKeyFullHashLookupAcceleratedForTesting()) {
                throw new IllegalStateException("Shallow-reopen fixture did not attach the sidecar descriptor.");
            }
            if (this.fullHashIndex.fieldTermKeyPartialLookupAcceleratedForTesting()) {
                throw new IllegalStateException("Full-hash fixture must not retain the partial hash.");
            }
            this.binaryCursor = this.binaryIndex.reusableCursor();
            this.fullHashCursor = this.fullHashIndex.reusableCursor();
            this.shallowReopenCursor = this.shallowReopenIndex.reusableCursor();
            validateEquivalentPostingCounts(this.binaryIndex, this.fullHashIndex, this.schedule);
            validateEquivalentPostingCounts(this.binaryIndex, this.shallowReopenIndex, this.schedule);
        }

        /**
         * Closes the file-backed full-hash descriptor and removes benchmark-owned files.
         *
         * @throws IOException if descriptor or temporary file cleanup fails
         */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            if (this.fullHashDescriptor != null) {
                this.fullHashDescriptor.close();
            }
            if (this.descriptorSidecar != null) {
                Files.deleteIfExists(this.descriptorSidecar);
            }
            if (this.descriptorDirectory != null) {
                Files.deleteIfExists(this.descriptorDirectory);
            }
        }
    }

    /**
     * State for intermediate sorted-metadata lookup methods under the default policy.
     */
    @State(Scope.Thread)
    public static class IntermediateSortedLookupState {

        /** Number of sorted term rows below the default full-hash range. */
        @Param({"16384"})
        public int termCount;

        /** Number of primitive lookup keys probed by each invocation. */
        @Param({"4096"})
        public int lookupCount;

        /** Percentage of lookup keys that resolve to present terms. */
        @Param({"90", "0"})
        public int hitRatio;

        /** Number of distinct field identifiers represented in the term table. */
        @Param({"8"})
        public int fieldCount;

        /** Deterministic fixture seed. */
        @Param({"1393753992385309935"})
        public long seed;

        private SyntheticTermTable table;
        private LookupSchedule schedule;
        private ResidentEncodedPostingIndex sortedIndex;
        private PostingCursor sortedCursor;

        /**
         * Builds the deterministic intermediate table and verifies that the default policy uses the
         * sorted metadata fallback.
         */
        @Setup(Level.Trial)
        public void setup() {
            this.table = SyntheticTermTable.create(this.termCount, this.fieldCount, this.seed);
            this.schedule = LookupSchedule.create(
                    this.table,
                    this.lookupCount,
                    this.hitRatio,
                    this.seed ^ 0x27bb_2ee6_87b0_b0fdL);
            this.sortedIndex = this.table.toPostingIndex();
            if (this.sortedIndex.fieldTermKeyPartialLookupAcceleratedForTesting()) {
                throw new IllegalStateException("Default intermediate fixture must not build the partial hash.");
            }
            this.sortedCursor = this.sortedIndex.reusableCursor();
        }
    }

    /**
     * State for full-hash sidecar construction, write, read, and activation measurements.
     */
    @State(Scope.Thread)
    public static class FullHashSidecarIoState {

        /** Number of sorted term rows. */
        @Param({"65536"})
        public int termCount;

        /** Number of distinct field identifiers represented in the term table. */
        @Param({"8"})
        public int fieldCount;

        /** Deterministic fixture seed. */
        @Param({"1393753992385309935"})
        public long seed;

        /** Maximum sort records retained in memory by forced-spill construction measurements. */
        @Param({"512", "1"})
        public int maxSortRecordsInMemory;

        /** Synthetic construction shape used for sidecar build measurements. */
        @Param({"UNIFORM", "TAIL_HEAVY"})
        public String constructionShape;

        private SyntheticTermTable table;
        private ResidentEncodedPostingIndex binaryIndex;
        private ResidentPersistentFieldTermFullHashSidecar.OwnerBinding ownerBinding;
        private ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata;
        private int bucketCount;
        private int maximumProbeCount;
        private long policyFingerprint;
        private Path directory;
        private Path sidecarPath;

        /**
         * Builds deterministic metadata and one benchmark-owned sidecar file used by read
         * measurements.
         *
         * @throws IOException if the temporary benchmark directory cannot be prepared
         */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.table = SyntheticTermTable.createConstructionProfile(
                    this.termCount,
                    this.fieldCount,
                    this.seed,
                    ConstructionShape.valueOf(this.constructionShape));
            this.binaryIndex = this.table.toPostingIndex();
            this.ownerBinding = ownerBinding();
            this.metadata = this.table.toSidecarMetadata();
            final ResidentPersistentFieldTermLookupSelectionPolicy policy =
                    ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT;
            this.bucketCount = policy.fullHashBucketCountForTermCount(this.table.termCount());
            this.maximumProbeCount = policy.fullHashMaximumProbeCount(this.bucketCount);
            this.policyFingerprint = policy.policyFingerprint();
            this.directory = Files.createTempDirectory("gdbs-z2-full-hash-jmh-");
            this.sidecarPath = this.directory.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                    OWNER_BARREL_ID,
                    OWNER_GENERATION));
            ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                    this.sidecarPath,
                    this.ownerBinding,
                    this.bucketCount,
                    this.maximumProbeCount,
                    this.policyFingerprint,
                    this.metadata,
                    ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        }

        /**
         * Deletes benchmark-owned files.
         *
         * @throws IOException if the temporary benchmark directory cannot be removed
         */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            if (this.sidecarPath != null) {
                Files.deleteIfExists(this.sidecarPath);
            }
            if (this.directory != null) {
                Files.deleteIfExists(this.directory);
            }
        }

        long writeSidecarWithSortLimit(final int maxSortRecordsInMemory) throws IOException {
            ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                    this.sidecarPath,
                    this.ownerBinding,
                    this.bucketCount,
                    this.maximumProbeCount,
                    this.policyFingerprint,
                    this.metadata,
                    ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                    maxSortRecordsInMemory);
            return Files.size(this.sidecarPath);
        }
    }

    /**
     * Benchmark-wide descriptor hot-path state shared by JMH worker threads.
     */
    @State(Scope.Benchmark)
    public static class DescriptorHotPathState {

        /** Number of sorted term rows used to build the sidecar. */
        @Param({"65536"})
        public int termCount;

        /** Number of active-barrel-style descriptor lookups per query shape. */
        @Param({"1", "5", "20", "50"})
        public int activeBarrels;

        /** Number of query terms fanned out to each active descriptor. */
        @Param({"1", "3", "10", "30"})
        public int queryTermCount;

        /** Descriptor implementation mode selected for the benchmark method. */
        @Param({"CURRENT_SYNCHRONIZED_FILE", "BENCHMARK_THREAD_BUFFER_FILE"})
        public String descriptorMode;

        /** Lookup shape selected for the benchmark method. */
        @Param({"BASE_HIT", "TAIL_HIT", "MISS_EMPTY", "MISS_END_OF_TAIL", "MISMATCH_PROBE_CHAIN"})
        public String lookupCase;

        /** Number of distinct field identifiers represented in the term table. */
        @Param({"8"})
        public int fieldCount;

        /** Deterministic fixture seed. */
        @Param({"1393753992385309935"})
        public long seed;

        private SyntheticTermTable table;
        private Path directory;
        private Path sidecarPath;
        private BenchmarkDescriptorLookup[] lookups;
        private LookupBuffer[] workerBuffers;
        private LookupSchedule schedule;

        /**
         * Builds one benchmark-owned sidecar file and opens active-barrel-style descriptor views.
         *
         * @throws IOException if the sidecar cannot be prepared
         */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            try {
                validateDescriptorHotPathParameters(this.termCount, this.activeBarrels, this.queryTermCount);
                this.table = SyntheticTermTable.createDescriptorHotPath(this.termCount, this.fieldCount, this.seed);
                this.directory = Files.createTempDirectory("egothor-full-hash-hot-path-jmh-");
                this.sidecarPath = this.directory.resolve("field-term-lookup.gdbftk");
                final ResidentPersistentFieldTermLookupSelectionPolicy policy =
                        ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT;
                final int bucketCount = policy.fullHashBucketCountForTermCount(this.table.termCount());
                final int maximumProbeCount = policy.fullHashMaximumProbeCount(bucketCount);
                final long policyFingerprint = policy.policyFingerprint();
                ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                        this.sidecarPath,
                        ownerBinding(),
                        bucketCount,
                        maximumProbeCount,
                        policyFingerprint,
                        this.table.toSidecarMetadata(),
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
                final ResidentPersistentFieldTermFullHashSidecar.Descriptor classifier =
                        ResidentPersistentFieldTermFullHashSidecar.read(
                                this.sidecarPath,
                                ownerBinding(),
                                policyFingerprint);
                try (classifier) {
                    this.schedule = createScenarioSchedule(
                            this.table,
                            classifier,
                            this.sidecarPath,
                            LookupCase.valueOf(this.lookupCase),
                            this.queryTermCount,
                            this.seed ^ 0x43fd_7c5a_91eb_6d27L);
                }
                this.workerBuffers = new LookupBuffer[64];
                for (int index = 0; index < this.workerBuffers.length; index++) {
                    this.workerBuffers[index] = new LookupBuffer();
                }
                this.lookups = new BenchmarkDescriptorLookup[this.activeBarrels];
                final DescriptorMode mode = DescriptorMode.valueOf(this.descriptorMode);
                for (int index = 0; index < this.lookups.length; index++) {
                    this.lookups[index] = openBenchmarkLookup(mode, this.sidecarPath, policyFingerprint);
                }
            } catch (final IOException
                    | ArithmeticException
                    | CorruptBarrelException
                    | IllegalArgumentException
                    | IllegalStateException
                    | UncheckedIOException exception) {
                cleanupAfterSetupFailure(exception);
                throw exception;
            }
        }

        /**
         * Closes descriptor views and removes benchmark-owned files.
         *
         * @throws IOException if cleanup fails
         */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            cleanupResources();
        }

        long lookupChecksum(final ThreadParams threadParams) {
            long checksum = 0L;
            final LookupBuffer workerBuffer = workerBuffer(threadParams);
            for (final BenchmarkDescriptorLookup lookup : this.lookups) {
                for (int termIndex = 0; termIndex < this.schedule.lookupCount(); termIndex++) {
                    checksum += lookup.lookupChecksum(
                            this.schedule.fieldId(termIndex),
                            this.schedule.hashHigh(termIndex),
                            this.schedule.hashLow(termIndex),
                            workerBuffer);
                }
            }
            return checksum;
        }

        private LookupBuffer workerBuffer(final ThreadParams threadParams) {
            final int threadIndex = threadParams.getThreadIndex();
            if (threadIndex < 0 || threadIndex >= this.workerBuffers.length) {
                throw new IllegalStateException("Benchmark worker thread index exceeds configured buffer slots.");
            }
            return this.workerBuffers[threadIndex];
        }

        private void cleanupAfterSetupFailure(final Exception primary) {
            try {
                cleanupResources();
            } catch (final IOException exception) {
                primary.addSuppressed(exception);
            }
        }

        private void cleanupResources() throws IOException {
            IOException failure = null;
            if (this.lookups != null) {
                for (final BenchmarkDescriptorLookup lookup : this.lookups) {
                    if (lookup == null) {
                        continue;
                    }
                    try {
                        lookup.close();
                    } catch (final IOException exception) {
                        if (failure == null) {
                            failure = exception;
                        } else {
                            failure.addSuppressed(exception);
                        }
                    }
                }
            }
            if (this.sidecarPath != null) {
                Files.deleteIfExists(this.sidecarPath);
            }
            if (this.directory != null) {
                Files.deleteIfExists(this.directory);
            }
            if (failure != null) {
                throw failure;
            }
        }
    }

    private static ResidentPersistentFieldTermFullHashSidecar.Descriptor createDescriptor(
            final SyntheticTermTable table,
            final Path sidecar) throws IOException {
        final ResidentPersistentFieldTermLookupSelectionPolicy policy =
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT;
        final int bucketCount = policy.fullHashBucketCountForTermCount(table.termCount());
        final int maximumProbeCount = policy.fullHashMaximumProbeCount(bucketCount);
        final long policyFingerprint = policy.policyFingerprint();
        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                sidecar,
                ownerBinding(),
                bucketCount,
                maximumProbeCount,
                policyFingerprint,
                table.toSidecarMetadata(),
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        return ResidentPersistentFieldTermFullHashSidecar.read(sidecar, ownerBinding(), policyFingerprint);
    }

    private static BenchmarkDescriptorLookup openBenchmarkLookup(
            final DescriptorMode mode,
            final Path sidecarPath,
            final long policyFingerprint) throws IOException {
        return switch (mode) {
            case CURRENT_SYNCHRONIZED_FILE -> new CurrentSynchronizedFileLookup(
                    ResidentPersistentFieldTermFullHashSidecar.read(sidecarPath, ownerBinding(), policyFingerprint));
            case BENCHMARK_THREAD_BUFFER_FILE -> BenchmarkThreadBufferFileLookup.open(
                    sidecarPath,
                    policyFingerprint);
        };
    }

    private static ResidentPersistentFieldTermFullHashSidecar.OwnerBinding ownerBinding() {
        return new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                OWNER_BARREL_ID,
                OWNER_GENERATION,
                OWNER_GDBB_LENGTH,
                OWNER_GDBB_CRC32C);
    }

    private static void validateEquivalentPostingCounts(
            final ResidentEncodedPostingIndex left,
            final ResidentEncodedPostingIndex right,
            final LookupSchedule schedule) {
        for (int lookupIndex = 0; lookupIndex < schedule.lookupCount(); lookupIndex++) {
            final int leftCount = left.postingCountForFieldTermKey(
                    schedule.fieldId(lookupIndex),
                    schedule.hashHigh(lookupIndex),
                    schedule.hashLow(lookupIndex));
            final int rightCount = right.postingCountForFieldTermKey(
                    schedule.fieldId(lookupIndex),
                    schedule.hashHigh(lookupIndex),
                    schedule.hashLow(lookupIndex));
            if (leftCount != rightCount) {
                throw new IllegalStateException("Full-hash and binary fallback lookup results differ.");
            }
        }
    }

    private static void validateDescriptorHotPathParameters(
            final int termCount,
            final int activeBarrels,
            final int queryTermCount) {
        if (termCount <= 0) {
            throw new IllegalArgumentException("termCount must be positive: " + termCount);
        }
        if (activeBarrels <= 0 || activeBarrels > 50) {
            throw new IllegalArgumentException("activeBarrels must be in the range 1..50: " + activeBarrels);
        }
        if (queryTermCount <= 0 || queryTermCount > 30) {
            throw new IllegalArgumentException("queryTermCount must be in the range 1..30: " + queryTermCount);
        }
    }

    private static LookupSchedule createScenarioSchedule(
            final SyntheticTermTable table,
            final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor,
            final Path sidecarPath,
            final LookupCase lookupCase,
            final int queryTermCount,
            final long seed) throws IOException {
        final int[] fields = new int[queryTermCount];
        final long[] highs = new long[queryTermCount];
        final long[] lows = new long[queryTermCount];
        try (RecordKindReader records = RecordKindReader.open(sidecarPath)) {
            for (int index = 0; index < queryTermCount; index++) {
                final FieldTermKey key = switch (lookupCase) {
                    case BASE_HIT -> findHit(table, descriptor, false, seed, index);
                    case TAIL_HIT -> findHit(table, descriptor, true, seed, index);
                    case MISS_EMPTY -> findEmptyMiss(table, descriptor.header(), records, seed, index);
                    case MISS_END_OF_TAIL -> findEndOfTailMiss(table, descriptor.header(), records, seed, index);
                    case MISMATCH_PROBE_CHAIN -> findProbeChainMiss(table, descriptor.header(), records, seed, index);
                };
                fields[index] = key.fieldId();
                highs[index] = key.hashHigh();
                lows[index] = key.hashLow();
            }
        }
        return new LookupSchedule(fields, highs, lows);
    }

    private static FieldTermKey findHit(
            final SyntheticTermTable table,
            final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor,
            final boolean tail,
            final long seed,
            final int scheduleIndex) {
        for (int attempt = 0; attempt < table.termCount(); attempt++) {
            final int termIndex = deterministicIndex(seed, scheduleIndex + attempt, table.termCount());
            final int bucket = descriptor.lookupBucket(
                    table.fieldIdAt(termIndex),
                    table.hashHighAt(termIndex),
                    table.hashLowAt(termIndex));
            if ((bucket >= descriptor.header().bucketCount()) == tail) {
                return new FieldTermKey(
                        table.fieldIdAt(termIndex),
                        table.hashHighAt(termIndex),
                        table.hashLowAt(termIndex));
            }
        }
        throw new IllegalStateException("Synthetic full-hash sidecar did not contain the requested hit shape.");
    }

    private static FieldTermKey findEmptyMiss(
            final SyntheticTermTable table,
            final ResidentPersistentFieldTermFullHashSidecar.Header header,
            final RecordKindReader records,
            final long seed,
            final int scheduleIndex) throws IOException {
        for (int bucket = 0; bucket < header.bucketCount(); bucket++) {
            final int homeBucket = Math.floorMod(bucket + scheduleIndex, header.bucketCount());
            if (records.recordKind(homeBucket) == ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_EMPTY) {
                return findMissingKeyForHomeBucket(table, header.bucketCount(), homeBucket, seed, scheduleIndex);
            }
        }
        throw new IllegalStateException("Synthetic full-hash sidecar did not contain an empty base bucket.");
    }

    private static FieldTermKey findEndOfTailMiss(
            final SyntheticTermTable table,
            final ResidentPersistentFieldTermFullHashSidecar.Header header,
            final RecordKindReader records,
            final long seed,
            final int scheduleIndex) throws IOException {
        for (int homeBucket = header.bucketCount() - 1; homeBucket >= 0; homeBucket--) {
            boolean terminalCluster = true;
            for (int bucket = homeBucket; bucket < header.physicalBucketCount(); bucket++) {
                if (records.recordKind(bucket) == ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_EMPTY) {
                    terminalCluster = false;
                    break;
                }
            }
            if (terminalCluster) {
                return findMissingKeyForHomeBucket(table, header.bucketCount(), homeBucket, seed, scheduleIndex);
            }
        }
        throw new IllegalStateException("Synthetic full-hash sidecar did not contain a terminal cluster.");
    }

    private static FieldTermKey findProbeChainMiss(
            final SyntheticTermTable table,
            final ResidentPersistentFieldTermFullHashSidecar.Header header,
            final RecordKindReader records,
            final long seed,
            final int scheduleIndex) throws IOException {
        for (int bucket = 0; bucket < header.bucketCount() - 1; bucket++) {
            if (records.recordKind(bucket) == ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_OCCUPIED
                    && records.recordKind(bucket + 1) == ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_EMPTY) {
                return findMissingKeyForHomeBucket(table, header.bucketCount(), bucket, seed, scheduleIndex);
            }
        }
        throw new IllegalStateException("Synthetic full-hash sidecar did not contain a short probe-chain miss.");
    }

    private static FieldTermKey findMissingKeyForHomeBucket(
            final SyntheticTermTable table,
            final int bucketCount,
            final int homeBucket,
            final long seed,
            final int scheduleIndex) {
        final int fieldId = Math.floorMod(scheduleIndex, Math.max(1, table.fieldCount()));
        long hashHigh = mix64(seed ^ (long) homeBucket);
        long hashLow = mix64(seed + scheduleIndex * 0x9e37_79b9_7f4a_7c15L);
        for (int attempt = 0; attempt < Math.multiplyExact(bucketCount, 4); attempt++) {
            if (bucketFor(fieldId, hashHigh, hashLow, bucketCount) == homeBucket
                    && !table.containsKey(fieldId, hashHigh, hashLow)) {
                return new FieldTermKey(fieldId, hashHigh, hashLow);
            }
            hashLow = mix64(hashLow + 0x9e37_79b9_7f4a_7c15L + attempt);
            if ((attempt & 0x0fff) == 0x0fff) {
                hashHigh = mix64(hashHigh + attempt);
            }
        }
        throw new IllegalStateException("Unable to construct a deterministic miss for requested home bucket.");
    }

    private static int bucketFor(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int bucketCount) {
        long value = termHashLow ^ Long.rotateLeft(termHashHigh, 29) ^ ((long) fieldId * 0x9e37_79b9_7f4a_7c15L);
        value ^= value >>> 33;
        value *= 0xff51_afd7_ed55_8ccdL;
        value ^= value >>> 33;
        value *= 0xc4ce_b9fe_1a85_ec53L;
        value ^= value >>> 33;
        return (int) Long.remainderUnsigned(value, (long) bucketCount);
    }

    private static int deterministicIndex(final long seed, final int index, final int bound) {
        return Math.floorMod(mix32(seed + index * 0x9e37_79b9_7f4a_7c15L), bound);
    }

    private static int mix32(final long value) {
        long mixed = value;
        mixed = (mixed ^ (mixed >>> 30)) * 0xbf58_476d_1ce4_e5b9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94d0_49bb_1331_11ebL;
        mixed ^= mixed >>> 31;
        return (int) mixed;
    }

    private static long mix64(final long value) {
        long mixed = value;
        mixed = (mixed ^ (mixed >>> 30)) * 0xbf58_476d_1ce4_e5b9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94d0_49bb_1331_11ebL;
        return mixed ^ (mixed >>> 31);
    }

    private enum DescriptorMode {
        CURRENT_SYNCHRONIZED_FILE,
        BENCHMARK_THREAD_BUFFER_FILE
    }

    private enum LookupCase {
        BASE_HIT,
        TAIL_HIT,
        MISS_EMPTY,
        MISS_END_OF_TAIL,
        MISMATCH_PROBE_CHAIN
    }

    private enum ConstructionShape {
        UNIFORM,
        TAIL_HEAVY
    }

    private record FieldTermKey(int fieldId, long hashHigh, long hashLow) {
    }

    private interface BenchmarkDescriptorLookup extends AutoCloseable {

        long lookupChecksum(int fieldId, long termHashHigh, long termHashLow, LookupBuffer lookupBuffer);

        @Override
        void close() throws IOException;
    }

    private static final class CurrentSynchronizedFileLookup implements BenchmarkDescriptorLookup {

        private final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor;

        private CurrentSynchronizedFileLookup(
                final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor) {
            this.descriptor = descriptor;
        }

        @Override
        public long lookupChecksum(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final LookupBuffer lookupBuffer) {
            final int bucket = this.descriptor.lookupBucket(fieldId, termHashHigh, termHashLow);
            if (bucket == MISSING_BUCKET) {
                return -1L;
            }
            long checksum = bucket;
            checksum += this.descriptor.postingCountAtBucket(bucket);
            checksum += this.descriptor.firstSliceIndexAtBucket(bucket);
            checksum += this.descriptor.sliceCountAtBucket(bucket);
            checksum += this.descriptor.termIndexAtBucket(bucket);
            return checksum;
        }

        @Override
        public void close() throws IOException {
            this.descriptor.close();
        }
    }

    private static final class BenchmarkThreadBufferFileLookup implements BenchmarkDescriptorLookup {

        private final FileChannel channel;
        private final ResidentPersistentFieldTermFullHashSidecar.Header header;

        private BenchmarkThreadBufferFileLookup(
                final FileChannel channel,
                final ResidentPersistentFieldTermFullHashSidecar.Header header) {
            this.channel = channel;
            this.header = header;
        }

        static BenchmarkThreadBufferFileLookup open(
                final Path sidecarPath,
                final long policyFingerprint) throws IOException {
            final ResidentPersistentFieldTermFullHashSidecar.Header header;
            try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                    ResidentPersistentFieldTermFullHashSidecar.read(
                            sidecarPath,
                            ownerBinding(),
                            policyFingerprint)) {
                header = descriptor.header();
            }
            final FileChannel reopened =
                    FileChannel.open(sidecarPath, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
            return new BenchmarkThreadBufferFileLookup(reopened, header);
        }

        @Override
        public long lookupChecksum(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final LookupBuffer lookupBuffer) {
            if (fieldId < 0) {
                return -1L;
            }
            int bucket = bucketFor(fieldId, termHashHigh, termHashLow, this.header.bucketCount());
            for (int probe = 0; probe < this.header.maximumProbeCount()
                    && bucket < this.header.physicalBucketCount(); probe++) {
                readRecord(bucket, lookupBuffer.record);
                final int kind = lookupBuffer.record.getInt(RECORD_KIND_OFFSET);
                if (kind == ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_EMPTY) {
                    return -1L;
                }
                if (kind == ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_OCCUPIED
                        && lookupBuffer.record.getInt(RECORD_FIELD_ID_OFFSET) == fieldId
                        && lookupBuffer.record.getLong(RECORD_HASH_HIGH_OFFSET) == termHashHigh
                        && lookupBuffer.record.getLong(RECORD_HASH_LOW_OFFSET) == termHashLow) {
                    long checksum = bucket;
                    checksum += lookupBuffer.record.getInt(RECORD_POSTING_COUNT_OFFSET);
                    checksum += lookupBuffer.record.getInt(RECORD_FIRST_SLICE_OFFSET);
                    checksum += lookupBuffer.record.getInt(RECORD_SLICE_COUNT_OFFSET);
                    checksum += lookupBuffer.record.getInt(RECORD_TERM_INDEX_OFFSET);
                    return checksum;
                }
                bucket++;
            }
            return -1L;
        }

        @Override
        public void close() throws IOException {
            this.channel.close();
        }

        private void readRecord(final int bucket, final ByteBuffer record) {
            record.clear();
            try {
                ResidentPersistentIo.readFully(this.channel, record, recordOffset(bucket));
            } catch (final IOException exception) {
                throw new UncheckedIOException("Benchmark full-hash sidecar bucket read failed.", exception);
            }
        }
    }

    private static final class LookupBuffer {

        private final ByteBuffer record;

        private LookupBuffer() {
            this.record = ResidentPersistentIo.littleEndianBuffer(
                    ResidentPersistentFieldTermFullHashSidecar.RECORD_BYTES);
        }
    }

    private static final class RecordKindReader implements AutoCloseable {

        private final FileChannel channel;
        private final ByteBuffer record;

        private RecordKindReader(final FileChannel channel) {
            this.channel = channel;
            this.record = ResidentPersistentIo.littleEndianBuffer(
                    ResidentPersistentFieldTermFullHashSidecar.RECORD_BYTES);
        }

        static RecordKindReader open(final Path sidecarPath) throws IOException {
            return new RecordKindReader(
                    FileChannel.open(sidecarPath, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS));
        }

        int recordKind(final int bucket) throws IOException {
            this.record.clear();
            ResidentPersistentIo.readFully(this.channel, this.record, recordOffset(bucket));
            return this.record.getInt(RECORD_KIND_OFFSET);
        }

        @Override
        public void close() throws IOException {
            this.channel.close();
        }
    }

    private static long recordOffset(final int bucket) {
        return Math.addExact(
                (long) ResidentPersistentFieldTermFullHashSidecar.HEADER_BYTES,
                Math.multiplyExact((long) bucket, (long) ResidentPersistentFieldTermFullHashSidecar.RECORD_BYTES));
    }

    /**
     * Deterministic primitive lookup schedule.
     */
    private static final class LookupSchedule {

        private final int[] fieldIds;
        private final long[] highs;
        private final long[] lows;

        private LookupSchedule(final int[] fieldIds, final long[] highs, final long[] lows) {
            this.fieldIds = fieldIds;
            this.highs = highs;
            this.lows = lows;
        }

        static LookupSchedule create(
                final SyntheticTermTable table,
                final int lookupCount,
                final int hitRatio,
                final long seed) {
            if (lookupCount <= 0) {
                throw new IllegalArgumentException("lookupCount must be positive: " + lookupCount);
            }
            if (hitRatio < 0 || hitRatio > 100) {
                throw new IllegalArgumentException("hitRatio must be in the range [0, 100]: " + hitRatio);
            }
            final int[] fields = new int[lookupCount];
            final long[] highs = new long[lookupCount];
            final long[] lows = new long[lookupCount];
            for (int index = 0; index < lookupCount; index++) {
                if ((index % 100) < hitRatio) {
                    final int termIndex = deterministicIndex(seed, index, table.termCount());
                    fields[index] = table.fieldIdAt(termIndex);
                    highs[index] = table.hashHighAt(termIndex);
                    lows[index] = table.hashLowAt(termIndex);
                } else {
                    fillMiss(table, seed, index, fields, highs, lows);
                }
            }
            return new LookupSchedule(fields, highs, lows);
        }

        int lookupCount() {
            return this.fieldIds.length;
        }

        int fieldId(final int index) {
            return this.fieldIds[index];
        }

        long hashHigh(final int index) {
            return this.highs[index];
        }

        long hashLow(final int index) {
            return this.lows[index];
        }

        private static void fillMiss(
                final SyntheticTermTable table,
                final long seed,
                final int index,
                final int[] fields,
                final long[] highs,
                final long[] lows) {
            final int sampledTermIndex = deterministicIndex(seed ^ 0x1729_d4f3_a24b_93c1L, index, table.termCount());
            final int fieldId = table.fieldIdAt(sampledTermIndex);
            long candidateHigh = table.hashHighAt(sampledTermIndex);
            long candidateLow = table.hashLowAt(sampledTermIndex) ^ 0x51ed_2f52_4d5a_9e3bL;
            while (table.lookupSorted(fieldId, candidateHigh, candidateLow) >= 0) {
                candidateLow = mix64(candidateLow + 0x9e37_79b9_7f4a_7c15L);
            }
            fields[index] = fieldId;
            highs[index] = candidateHigh;
            lows[index] = candidateLow;
        }
    }

    /**
     * Immutable benchmark-local sorted term metadata used to build production resident structures.
     */
    private static final class SyntheticTermTable {

        private final int[] fieldIds;
        private final long[] hashHighs;
        private final long[] hashLows;
        private final int[] firstSliceIndexes;
        private final int[] sliceCounts;
        private final int[] postingCounts;

        private SyntheticTermTable(
                final int[] fieldIds,
                final long[] hashHighs,
                final long[] hashLows,
                final int[] firstSliceIndexes,
                final int[] sliceCounts,
                final int[] postingCounts) {
            this.fieldIds = fieldIds;
            this.hashHighs = hashHighs;
            this.hashLows = hashLows;
            this.firstSliceIndexes = firstSliceIndexes;
            this.sliceCounts = sliceCounts;
            this.postingCounts = postingCounts;
        }

        static SyntheticTermTable create(final int termCount, final int fieldCount, final long seed) {
            if (termCount <= 0) {
                throw new IllegalArgumentException("termCount must be positive: " + termCount);
            }
            if (fieldCount <= 0 || fieldCount > termCount) {
                throw new IllegalArgumentException(
                        "fieldCount must be positive and no greater than termCount: " + fieldCount);
            }
            final int[] fieldIds = new int[termCount];
            final long[] hashHighs = new long[termCount];
            final long[] hashLows = new long[termCount];
            final int[] firstSliceIndexes = new int[termCount];
            final int[] sliceCounts = new int[termCount];
            final int[] postingCounts = new int[termCount];
            int outputIndex = 0;
            for (int fieldOrdinal = 0; fieldOrdinal < fieldCount; fieldOrdinal++) {
                final int start = outputIndex;
                final int end = ((fieldOrdinal + 1) * termCount) / fieldCount;
                final int termsInField = end - start;
                final long spacing = Long.MAX_VALUE / Math.max(1, termsInField);
                for (int localIndex = 0; localIndex < termsInField; localIndex++) {
                    fieldIds[outputIndex] = fieldOrdinal;
                    hashHighs[outputIndex] = Long.MIN_VALUE + localIndex * spacing;
                    hashLows[outputIndex] = mix64(seed + fieldOrdinal * 0x9e37_79b9L + localIndex);
                    firstSliceIndexes[outputIndex] = outputIndex;
                    sliceCounts[outputIndex] = 1;
                    postingCounts[outputIndex] = 1;
                    outputIndex++;
                }
            }
            return new SyntheticTermTable(
                    fieldIds,
                    hashHighs,
                    hashLows,
                    firstSliceIndexes,
                    sliceCounts,
                    postingCounts);
        }

        static SyntheticTermTable createDescriptorHotPath(
                final int termCount,
                final int fieldCount,
                final long seed) {
            final int bucketCount = ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT
                    .fullHashBucketCountForTermCount(termCount);
            return createTailHeavy(termCount, fieldCount, seed, bucketCount);
        }

        static SyntheticTermTable createConstructionProfile(
                final int termCount,
                final int fieldCount,
                final long seed,
                final ConstructionShape constructionShape) {
            return switch (constructionShape) {
                case UNIFORM -> create(termCount, fieldCount, seed);
                case TAIL_HEAVY -> createDescriptorHotPath(termCount, fieldCount, seed);
            };
        }

        private static SyntheticTermTable createTailHeavy(
                final int termCount,
                final int fieldCount,
                final long seed,
                final int bucketCount) {
            final SyntheticTermTable table = create(termCount, fieldCount, seed);
            final int[] fieldIds = Arrays.copyOf(table.fieldIds, termCount);
            final long[] hashHighs = Arrays.copyOf(table.hashHighs, termCount);
            final long[] hashLows = Arrays.copyOf(table.hashLows, termCount);
            final int[] firstSliceIndexes = Arrays.copyOf(table.firstSliceIndexes, termCount);
            final int[] sliceCounts = Arrays.copyOf(table.sliceCounts, termCount);
            final int[] postingCounts = Arrays.copyOf(table.postingCounts, termCount);
            final int forcedTerminalClusterCount = Math.min(8, termCount);
            for (int offset = 0; offset < forcedTerminalClusterCount; offset++) {
                final FieldTermKey key = findUnusedTerminalSortedKeyForBucket(
                        fieldIds,
                        hashHighs,
                        hashLows,
                        Math.max(1, fieldCount),
                        bucketCount - 1,
                        bucketCount,
                        forcedTerminalClusterCount,
                        seed,
                        offset);
                final int termIndex = termCount - forcedTerminalClusterCount + offset;
                fieldIds[termIndex] = key.fieldId();
                hashHighs[termIndex] = key.hashHigh();
                hashLows[termIndex] = key.hashLow();
                firstSliceIndexes[termIndex] = termIndex;
                sliceCounts[termIndex] = 1;
                postingCounts[termIndex] = 1;
            }
            return new SyntheticTermTable(
                    fieldIds,
                    hashHighs,
                    hashLows,
                    firstSliceIndexes,
                    sliceCounts,
                    postingCounts);
        }

        int termCount() {
            return this.fieldIds.length;
        }

        int fieldCount() {
            int maxFieldId = 0;
            for (final int fieldId : this.fieldIds) {
                maxFieldId = Math.max(maxFieldId, fieldId);
            }
            return maxFieldId + 1;
        }

        int fieldIdAt(final int termIndex) {
            return this.fieldIds[termIndex];
        }

        long hashHighAt(final int termIndex) {
            return this.hashHighs[termIndex];
        }

        long hashLowAt(final int termIndex) {
            return this.hashLows[termIndex];
        }

        int lookupSorted(final int fieldId, final long hashHigh, final long hashLow) {
            int low = 0;
            int high = this.fieldIds.length - 1;
            while (low <= high) {
                final int middle = (low + high) >>> 1;
                final int comparison = compareKey(
                        this.fieldIds[middle],
                        this.hashHighs[middle],
                        this.hashLows[middle],
                        fieldId,
                        hashHigh,
                        hashLow);
                if (comparison < 0) {
                    low = middle + 1;
                } else if (comparison > 0) {
                    high = middle - 1;
                } else {
                    return middle;
                }
            }
            return -1;
        }

        boolean containsKey(final int fieldId, final long hashHigh, final long hashLow) {
            for (int index = 0; index < this.fieldIds.length; index++) {
                if (this.fieldIds[index] == fieldId
                        && this.hashHighs[index] == hashHigh
                        && this.hashLows[index] == hashLow) {
                    return true;
                }
            }
            return false;
        }

        ResidentEncodedPostingIndex toPostingIndex() {
            final int termCount = termCount();
            final int[] pagePayloadOffsets = new int[termCount];
            final int[] pagePayloadLengths = filled(termCount, 1);
            final int[] pagePostingCounts = filled(termCount, 1);
            final int[] pageFirstLocalDocIds = new int[termCount];
            final int[] pageLastLocalDocIds = new int[termCount];
            final int[] physicalPageStarts = new int[termCount];
            final int[] physicalPageUsedBytes = filled(termCount, 1);
            final int[] evidenceStarts = new int[termCount + 1];
            final int[] evidenceLocalDocIds = new int[termCount];
            final int[] evidenceFrequencies = filled(termCount, 1);
            final int[] evidencePositionRecordOffsets = filled(termCount, -1);
            for (int termIndex = 0; termIndex < termCount; termIndex++) {
                pagePayloadOffsets[termIndex] = termIndex;
                physicalPageStarts[termIndex] = termIndex;
                evidenceStarts[termIndex] = termIndex;
            }
            evidenceStarts[termCount] = termCount;
            return ResidentEncodedPostingIndex.fromG5PersistentEvidence(
                    PAGE_TARGET_BYTES,
                    MAX_DOC,
                    Arrays.copyOf(this.fieldIds, termCount),
                    Arrays.copyOf(this.hashHighs, termCount),
                    Arrays.copyOf(this.hashLows, termCount),
                    Arrays.copyOf(this.firstSliceIndexes, termCount),
                    Arrays.copyOf(this.sliceCounts, termCount),
                    Arrays.copyOf(this.postingCounts, termCount),
                    pagePayloadOffsets,
                    pagePayloadLengths,
                    pagePostingCounts,
                    pageFirstLocalDocIds,
                    pageLastLocalDocIds,
                    physicalPageStarts,
                    physicalPageUsedBytes,
                    new byte[termCount],
                    evidenceStarts,
                    evidenceLocalDocIds,
                    evidenceFrequencies,
                    evidencePositionRecordOffsets,
                    ResidentDocumentIdentityIndex.empty(MAX_DOC),
                    ResidentDocumentMetadataIndex.empty(MAX_DOC),
                    ResidentCanonicalTermEvidence.EMPTY);
        }

        ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata toSidecarMetadata() {
            return new ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata(
                    this.fieldIds,
                    this.hashHighs,
                    this.hashLows,
                    this.postingCounts,
                    this.firstSliceIndexes,
                    this.sliceCounts,
                    0,
                    0);
        }

        private static int[] filled(final int count, final int value) {
            final int[] values = new int[count];
            Arrays.fill(values, value);
            return values;
        }

        private static int compareKey(
                final int leftFieldId,
                final long leftHigh,
                final long leftLow,
                final int rightFieldId,
                final long rightHigh,
                final long rightLow) {
            if (leftFieldId != rightFieldId) {
                return Integer.compare(leftFieldId, rightFieldId);
            }
            if (leftHigh != rightHigh) {
                return Long.compare(leftHigh, rightHigh);
            }
            return Long.compare(leftLow, rightLow);
        }

        private static FieldTermKey findUnusedTerminalSortedKeyForBucket(
                final int[] fieldIds,
                final long[] hashHighs,
                final long[] hashLows,
                final int fieldCount,
                final int homeBucket,
                final int bucketCount,
                final int forcedTerminalClusterCount,
                final long seed,
                final int ordinal) {
            final int fieldId = fieldCount - 1;
            final long hashHigh = Long.MAX_VALUE - forcedTerminalClusterCount + ordinal;
            long hashLow = mix64(seed + ordinal * 0x9e37_79b9_7f4a_7c15L);
            for (int attempt = 0; attempt < Math.multiplyExact(bucketCount, 4); attempt++) {
                if (bucketFor(fieldId, hashHigh, hashLow, bucketCount) == homeBucket
                        && !containsKey(fieldIds, hashHighs, hashLows, fieldId, hashHigh, hashLow)) {
                    return new FieldTermKey(fieldId, hashHigh, hashLow);
                }
                hashLow = mix64(hashLow + 0x9e37_79b9_7f4a_7c15L + attempt);
            }
            throw new IllegalStateException("Unable to construct deterministic terminal-cluster key.");
        }

        private static boolean containsKey(
                final int[] fieldIds,
                final long[] hashHighs,
                final long[] hashLows,
                final int fieldId,
                final long hashHigh,
                final long hashLow) {
            for (int index = 0; index < fieldIds.length; index++) {
                if (fieldIds[index] == fieldId
                        && hashHighs[index] == hashHigh
                        && hashLows[index] == hashLow) {
                    return true;
                }
            }
            return false;
        }
    }
}
