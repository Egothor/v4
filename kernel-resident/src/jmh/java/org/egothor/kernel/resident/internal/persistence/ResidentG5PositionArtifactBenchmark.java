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
import org.egothor.kernel.resident.internal.posting.ResidentExternalPositionRecordReader;
import org.egothor.kernel.resident.internal.posting.ResidentPositionWindow;
import org.egothor.kernel.resident.internal.posting.ResidentPositionWindowCursor;
import org.egothor.kernel.resident.internal.posting.ResidentPositionalRecordSource;
import org.egothor.kernel.resident.internal.posting.ResidentTrustedPositionReference;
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
 * JMH source coverage for completed Gamma G5 {@code .gdbpos} artifact and position-window access
 * surfaces.
 *
 * <p>The benchmarks are deterministic source coverage only. They separate fixture construction into
 * JMH setup where practical and do not claim production benchmark evidence.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentG5PositionArtifactBenchmark {

    /**
     * Measures bounded random access decode of one externally stored position record.
     *
     * @param state deterministic position artifact fixture
     * @return decoded position checksum
     */
    @Benchmark
    public long readWholePositionRecord(final AccessState state) {
        final int count = state.reader.readPositions(state.reference, state.scratch);
        return checksum(state.scratch, count);
    }

    /**
     * Measures sequential bounded-window refill over one position record.
     *
     * @param state deterministic position artifact fixture
     * @return decoded position checksum
     */
    @Benchmark
    public long fillSequentialWindows(final AccessState state) {
        state.cursor.reset(state.reference, 0);
        return fillAll(state.cursor, state.window, false);
    }

    /**
     * Measures advance-to-target refills over one position record.
     *
     * @param state deterministic position artifact fixture
     * @return decoded position checksum
     */
    @Benchmark
    public long advanceToTargets(final AccessState state) {
        state.cursor.reset(state.reference, 0);
        long checksum = 0L;
        for (final int target : state.targets) {
            final int filled = state.cursor.advanceTo(target, state.window);
            if (filled == 0) {
                break;
            }
            checksum = accumulateWindow(checksum, state.window, true);
        }
        return checksum;
    }

    /**
     * Measures shifted window access for future phrase/proximity slot comparisons.
     *
     * @param state deterministic position artifact fixture
     * @return transformed position checksum
     */
    @Benchmark
    public long fillShiftedWindows(final AccessState state) {
        state.cursor.reset(state.reference, state.shift);
        return fillAll(state.cursor, state.window, true);
    }

    /**
     * Measures two independent windows over the same position record.
     *
     * @param state deterministic position artifact fixture
     * @return decoded position checksum
     */
    @Benchmark
    public long fillIndependentRepeatedWindows(final AccessState state) {
        state.cursor.reset(state.reference, 0);
        state.repeatedCursor.reset(state.reference, state.shift);
        final long first = fillAll(state.cursor, state.window, false);
        final long repeated = fillAll(state.repeatedCursor, state.repeatedWindow, true);
        return (first * 31L) + repeated;
    }

    /**
     * Measures the fast structural descriptor-open path.
     *
     * @param state deterministic position artifact fixture
     * @return descriptor metadata checksum
     * @throws IOException if descriptor open fails
     */
    @Benchmark
    public long openStructuralDescriptor(final AccessState state) throws IOException {
        final ResidentPersistentPositionsArtifact.Descriptor descriptor =
                ResidentPersistentPositionsArtifact.readStructuralReferenced(
                        state.result.path(),
                        state.result.reference(),
                        ownerReference(),
                        ResidentPersistentInternalBenchmarkData.BOUNDS);
        return descriptor.fileLength()
                + descriptor.payloadOffset()
                + descriptor.payloadLength()
                + descriptor.recordCount();
    }

    /**
     * Measures writer-side {@code .gdbpos} artifact publication from deterministic position groups.
     *
     * @param state invocation-scoped write fixture
     * @return writer-derived metadata checksum
     * @throws IOException if publication fails
     */
    @Benchmark
    public long writePositionArtifact(final WriteState state) throws IOException {
        final ResidentPersistentPositionsArtifact.WriteResult result =
                ResidentPersistentPositionsArtifact.writeStandalone(
                        state.root,
                        ownerReference(),
                        state.source,
                        ResidentPersistentInternalBenchmarkData.POLICY,
                        ResidentPersistentInternalBenchmarkData.BOUNDS);
        return result.descriptor().fileLength()
                + result.descriptor().payloadLength()
                + result.positionReferences().recordCount();
    }

    private static long fillAll(
            final ResidentPositionWindowCursor cursor,
            final ResidentPositionWindow window,
            final boolean transformed) {
        long checksum = 0L;
        int filled = cursor.fillNext(window);
        while (filled > 0) {
            checksum = accumulateWindow(checksum, window, transformed);
            filled = cursor.fillNext(window);
        }
        return checksum;
    }

    private static long accumulateWindow(
            final long initialChecksum,
            final ResidentPositionWindow window,
            final boolean transformed) {
        long checksum = initialChecksum;
        for (int index = 0; index < window.count(); index++) {
            checksum = (checksum * 31L)
                    + (transformed ? window.transformedPositionAt(index) : window.rawPositionAt(index));
        }
        checksum = (checksum * 17L) + window.totalPositionCount();
        checksum = (checksum * 17L) + window.decodedPositionCount();
        return checksum;
    }

    private static long checksum(final int[] values, final int count) {
        long checksum = count;
        for (int index = 0; index < count; index++) {
            checksum = (checksum * 31L) + values[index];
        }
        return checksum;
    }

    private static ResidentPersistentBarrelFileReference ownerReference() {
        return new ResidentPersistentBarrelFileReference(
                ResidentPersistentFormat.barrelFileName(17L, 3L),
                17L,
                3L,
                128,
                4096L,
                0x5a5a5a5aL,
                ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID,
                ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID);
    }

    /**
     * Shared fixture for {@code .gdbpos} read and window access benchmarks.
     */
    @State(Scope.Thread)
    public static class AccessState {

        /** Number of positions stored in the benchmark record. */
        @Param({"8", "128", "2048"})
        public int positionsPerRecord;

        /** Caller-owned window capacity. */
        @Param({"8", "64"})
        public int windowCapacity;

        /** Shift applied to the shifted and repeated-slot windows. */
        @Param({"-1", "-3"})
        public int shift;

        private Path root;
        private ResidentPersistentPositionsArtifact.WriteResult result;
        private ResidentExternalPositionRecordReader reader;
        private ResidentTrustedPositionReference reference;
        private ResidentPositionWindowCursor cursor;
        private ResidentPositionWindowCursor repeatedCursor;
        private ResidentPositionWindow window;
        private ResidentPositionWindow repeatedWindow;
        private int[] scratch;
        private int[] targets;

        /**
         * Builds one deterministic position artifact and reusable read buffers.
         *
         * @throws IOException if fixture publication fails
         */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.root = ResidentPersistentInternalBenchmarkData.createRoot("g5-position-artifact");
            this.result = ResidentPersistentPositionsArtifact.writeStandalone(
                    this.root,
                    ownerReference(),
                    new GeneratedPositionSource(1, this.positionsPerRecord, 2),
                    ResidentPersistentInternalBenchmarkData.POLICY,
                    ResidentPersistentInternalBenchmarkData.BOUNDS);
            this.reader = this.result.descriptor().openRandomAccessReader(
                    ResidentPersistentInternalBenchmarkData.BOUNDS);
            this.reference = new ResidentTrustedPositionReference()
                    .resetFromPrimary(this.result.positionReferences().recordOffsetAt(0), this.positionsPerRecord);
            this.cursor = this.reader.openWindowCursor();
            this.repeatedCursor = this.reader.openWindowCursor();
            this.window = new ResidentPositionWindow(new int[this.windowCapacity]);
            this.repeatedWindow = new ResidentPositionWindow(new int[this.windowCapacity]);
            this.scratch = new int[this.positionsPerRecord];
            this.targets = targets(this.positionsPerRecord);
        }

        /**
         * Releases the position reader and temporary artifact.
         *
         * @throws IOException if temporary cleanup fails
         */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            try {
                if (this.reader != null) {
                    this.reader.close();
                }
            } finally {
                ResidentPersistentInternalBenchmarkData.deleteRecursively(this.root);
            }
        }

        private static int[] targets(final int positionsPerRecord) {
            final int count = Math.min(16, Math.max(1, positionsPerRecord / 4));
            final int[] generated = new int[count];
            final int stride = Math.max(1, positionsPerRecord / count);
            for (int index = 0; index < generated.length; index++) {
                generated[index] = index * stride * 2;
            }
            return generated;
        }
    }

    /**
     * Invocation fixture for writer-side artifact publication.
     */
    @State(Scope.Thread)
    public static class WriteState {

        /** Number of records written to each artifact. */
        @Param({"16", "256"})
        public int recordCount;

        /** Number of positions in each written record. */
        @Param({"4", "64"})
        public int positionsPerRecord;

        private Path root;
        private GeneratedPositionSource source;

        /**
         * Prepares a fresh temporary root for one measured write.
         *
         * @throws IOException if temporary directory creation fails
         */
        @Setup(Level.Invocation)
        public void setupInvocation() throws IOException {
            this.root = ResidentPersistentInternalBenchmarkData.createRoot("g5-position-write");
            this.source = new GeneratedPositionSource(this.recordCount, this.positionsPerRecord, 3);
        }

        /**
         * Deletes the temporary root for one measured write.
         *
         * @throws IOException if temporary cleanup fails
         */
        @TearDown(Level.Invocation)
        public void tearDownInvocation() throws IOException {
            ResidentPersistentInternalBenchmarkData.deleteRecursively(this.root);
        }
    }

    private static final class GeneratedPositionSource implements ResidentPositionalRecordSource {

        private final int recordCount;
        private final int positionsPerRecord;
        private final int gap;

        private GeneratedPositionSource(final int recordCount, final int positionsPerRecord, final int gap) {
            this.recordCount = requirePositive("recordCount", recordCount);
            this.positionsPerRecord = requirePositive("positionsPerRecord", positionsPerRecord);
            this.gap = requirePositive("gap", gap);
        }

        @Override
        public boolean hasPositions() {
            return this.recordCount > 0;
        }

        @Override
        public int positionRecordCount() {
            return this.recordCount;
        }

        @Override
        public int positionValueCount() {
            return Math.multiplyExact(this.recordCount, this.positionsPerRecord);
        }

        @Override
        public int positionCountAt(final int recordIndex) {
            checkRecord(recordIndex);
            return this.positionsPerRecord;
        }

        @Override
        public int positionAt(final int recordIndex, final int positionIndex) {
            checkRecord(recordIndex);
            if (positionIndex < 0 || positionIndex >= this.positionsPerRecord) {
                throw new IndexOutOfBoundsException("Position index is outside the generated record.");
            }
            return Math.addExact(recordIndex, Math.multiplyExact(positionIndex, this.gap));
        }

        private void checkRecord(final int recordIndex) {
            if (recordIndex < 0 || recordIndex >= this.recordCount) {
                throw new IndexOutOfBoundsException("Record index is outside the generated source.");
            }
        }

        private static int requirePositive(final String name, final int value) {
            if (value <= 0) {
                throw new IllegalArgumentException(name + " must be positive: " + value);
            }
            return value;
        }
    }
}
