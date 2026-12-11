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

package org.egothor.kernel.resident.internal.sort;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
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
 * Benchmark-source coverage for fixed-record sorter construction profiles used by persistent
 * FieldTermKey full-hash sidecar building.
 *
 * <p>The benchmark intentionally measures complete sorter runs, including spill-file generation,
 * bounded fan-in merge passes, cursor consumption, and temporary file cleanup. It is milestone
 * source coverage only. It is not production performance evidence, a B9 gate, or a
 * release-readiness claim.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentFixedRecordExternalSorterBenchmark {

    private static final int RECORD_BYTES = 24;

    /**
     * Measures one deterministic fixed-record sort using the configured spill and merge profile.
     *
     * @param state deterministic benchmark-owned sorter fixture
     * @return checksum over sorted records
     * @throws IOException if benchmark-owned temporary files cannot be written or removed
     */
    @Benchmark
    public long sortFixedRecords(final SorterConstructionState state) throws IOException {
        return state.sortOnce();
    }

    /**
     * State for construction-side sorter benchmark profiles.
     */
    @State(Scope.Thread)
    public static class SorterConstructionState {

        /** Number of fixed records submitted to the sorter. */
        @Param({"1024", "65536"})
        public int recordCount;

        /** Maximum fixed records retained in memory before a sorted run is spilled. */
        @Param({"1024", "64", "1"})
        public int maxRecordsInMemory;

        /** Maximum number of spilled runs merged in one pass. */
        @Param({"2", "32", "64"})
        public int maxMergeFanIn;

        /** Input key distribution used for deterministic construction profiles. */
        @Param({"UNIQUE_REVERSE", "DUPLICATE_KEYS"})
        public String keyShape;

        private byte[] records;
        private Path directory;
        private int invocation;

        /**
         * Builds deterministic record bytes and a benchmark-owned temporary directory.
         *
         * @throws IOException if the temporary directory cannot be created
         */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            validateParameters();
            this.records = new byte[Math.multiplyExact(this.recordCount, RECORD_BYTES)];
            fillRecords();
            this.directory = Files.createTempDirectory("egothor-sorter-construction-jmh-");
        }

        /**
         * Removes benchmark-owned temporary files left by interrupted or failed benchmark trials.
         *
         * @throws IOException if temporary cleanup fails
         */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            if (this.directory != null) {
                deleteDirectoryContents(this.directory);
                Files.deleteIfExists(this.directory);
            }
        }

        long sortOnce() throws IOException {
            final String prefix = "sorter-" + this.invocation + '-';
            this.invocation++;
            long checksum = 0L;
            long previousKey = Long.MIN_VALUE;
            long previousTie = Long.MIN_VALUE;
            int sortedCount = 0;
            final byte[] current = new byte[RECORD_BYTES];
            final ByteBuffer input = ByteBuffer.wrap(this.records);
            try (ResidentFixedRecordExternalSorter sorter = new ResidentFixedRecordExternalSorter(
                    RECORD_BYTES,
                    this.maxRecordsInMemory,
                    this.maxMergeFanIn,
                    this.directory,
                    prefix,
                    ResidentFixedRecordExternalSorterBenchmark::compareRecords)) {
                for (int recordIndex = 0; recordIndex < this.recordCount; recordIndex++) {
                    final int offset = Math.multiplyExact(recordIndex, RECORD_BYTES);
                    input.limit(offset + RECORD_BYTES);
                    input.position(offset);
                    sorter.append(input);
                }
                try (ResidentFixedRecordExternalSorter.SortedRecordCursor cursor = sorter.finish()) {
                    while (cursor.next()) {
                        cursor.copyRecordTo(current, 0);
                        final long key = littleEndianLong(current, 0);
                        final long tie = littleEndianLong(current, Long.BYTES);
                        if (key < previousKey || (key == previousKey && tie < previousTie)) {
                            throw new IllegalStateException("Sorter benchmark observed non-deterministic ordering.");
                        }
                        previousKey = key;
                        previousTie = tie;
                        checksum += key;
                        checksum += tie;
                        checksum += littleEndianLong(current, 2 * Long.BYTES);
                        sortedCount++;
                    }
                }
            }
            if (sortedCount != this.recordCount) {
                throw new IllegalStateException("Sorter benchmark lost records during construction.");
            }
            return checksum;
        }

        private void validateParameters() {
            if (this.recordCount <= 0) {
                throw new IllegalArgumentException("recordCount must be positive: " + this.recordCount);
            }
            if (this.maxRecordsInMemory <= 0) {
                throw new IllegalArgumentException(
                        "maxRecordsInMemory must be positive: " + this.maxRecordsInMemory);
            }
        }

        private void fillRecords() {
            final KeyShape shape = KeyShape.valueOf(this.keyShape);
            for (int index = 0; index < this.recordCount; index++) {
                final long key = switch (shape) {
                    case UNIQUE_REVERSE -> this.recordCount - index;
                    case DUPLICATE_KEYS -> index % 16;
                };
                final long tie = switch (shape) {
                    case UNIQUE_REVERSE -> index;
                    case DUPLICATE_KEYS -> this.recordCount - index;
                };
                final int offset = Math.multiplyExact(index, RECORD_BYTES);
                putLittleEndianLong(this.records, offset, key);
                putLittleEndianLong(this.records, offset + Long.BYTES, tie);
                putLittleEndianLong(this.records, offset + 2 * Long.BYTES, mix64(index));
            }
        }
    }

    private enum KeyShape {
        UNIQUE_REVERSE,
        DUPLICATE_KEYS
    }

    private static int compareRecords(
            final byte[] left,
            final int leftOffset,
            final byte[] right,
            final int rightOffset) {
        final long leftKey = littleEndianLong(left, leftOffset);
        final long rightKey = littleEndianLong(right, rightOffset);
        if (leftKey != rightKey) {
            return Long.compare(leftKey, rightKey);
        }
        final long leftTie = littleEndianLong(left, leftOffset + Long.BYTES);
        final long rightTie = littleEndianLong(right, rightOffset + Long.BYTES);
        return Long.compare(leftTie, rightTie);
    }

    private static void deleteDirectoryContents(final Path directory) throws IOException {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            for (final Path child : stream) {
                Files.deleteIfExists(child);
            }
        }
    }

    private static long mix64(final long value) {
        long mixed = value;
        mixed = (mixed ^ (mixed >>> 30)) * 0xbf58_476d_1ce4_e5b9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94d0_49bb_1331_11ebL;
        return mixed ^ (mixed >>> 31);
    }

    private static long littleEndianLong(final byte[] bytes, final int offset) {
        return ((long) bytes[offset] & 0xffL)
                | (((long) bytes[offset + 1] & 0xffL) << 8)
                | (((long) bytes[offset + 2] & 0xffL) << 16)
                | (((long) bytes[offset + 3] & 0xffL) << 24)
                | (((long) bytes[offset + 4] & 0xffL) << 32)
                | (((long) bytes[offset + 5] & 0xffL) << 40)
                | (((long) bytes[offset + 6] & 0xffL) << 48)
                | (((long) bytes[offset + 7] & 0xffL) << 56);
    }

    private static void putLittleEndianLong(final byte[] bytes, final int offset, final long value) {
        bytes[offset] = (byte) value;
        bytes[offset + 1] = (byte) (value >>> 8);
        bytes[offset + 2] = (byte) (value >>> 16);
        bytes[offset + 3] = (byte) (value >>> 24);
        bytes[offset + 4] = (byte) (value >>> 32);
        bytes[offset + 5] = (byte) (value >>> 40);
        bytes[offset + 6] = (byte) (value >>> 48);
        bytes[offset + 7] = (byte) (value >>> 56);
    }
}
