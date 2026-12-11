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

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;

/**
 * Internal external sorter for fixed-width binary records.
 *
 * <p>The sorter owns all temporary run files it creates. Records are copied into a bounded
 * in-memory run buffer, sorted in place, spilled when the configured record limit is reached, and
 * finally exposed through a cursor that merges sorted runs through sequential reads. When spill runs
 * exceed the configured fan-in, the sorter performs bounded multi-pass merges through intermediate
 * run files. Instances are not thread-safe.</p>
 */
public final class ResidentFixedRecordExternalSorter implements Closeable {

    private static final int COPY_BUFFER_RECORDS = 256;
    static final int DEFAULT_MAX_MERGE_FAN_IN = 32;
    private static final int MINIMUM_MERGE_FAN_IN = 2;
    private static final int ABSOLUTE_MAX_MERGE_FAN_IN = 64;

    private final int recordBytes;
    private final int maxInMemoryRecords;
    private final int maxMergeFanIn;
    private final Path temporaryDirectory;
    private final String filePrefix;
    private final RecordComparator comparator;
    private final RunFileWriter runFileWriter;
    private final byte[] records;
    private final byte[] pivotRecord;
    private final ArrayList<Path> runFiles;
    private int recordCount;
    private int runSequence;
    private boolean finished;
    private boolean closed;

    /**
     * Creates a sorter for one fixed-width record stream.
     *
     * <p>The instance keeps at most {@code maxInMemoryRecords} records in heap before spilling a
     * sorted run into {@code temporaryDirectory}. The directory is required only when spilling can
     * occur; callers that configure the sorter so the complete input fits in memory may pass
     * {@code null}.</p>
     *
     * @param recordBytes fixed record width in bytes
     * @param maxInMemoryRecords maximum records retained before spilling a sorted run
     * @param temporaryDirectory directory that owns temporary run files, or {@code null} for
     *        in-memory-only use
     * @param filePrefix deterministic prefix for temporary run file names
     * @param comparator fixed-record comparator
     * @throws IllegalArgumentException if {@code recordBytes} or {@code maxInMemoryRecords} is not
     *         positive
     * @throws NullPointerException if {@code filePrefix} or {@code comparator} is {@code null}
     */
    public ResidentFixedRecordExternalSorter(
            final int recordBytes,
            final int maxInMemoryRecords,
            final Path temporaryDirectory,
            final String filePrefix,
            final RecordComparator comparator) {
        this(
                recordBytes,
                maxInMemoryRecords,
                DEFAULT_MAX_MERGE_FAN_IN,
                temporaryDirectory,
                filePrefix,
                comparator,
                ResidentFixedRecordExternalSorter::writeRunFile);
    }

    ResidentFixedRecordExternalSorter(
            final int recordBytes,
            final int maxInMemoryRecords,
            final int maxMergeFanIn,
            final Path temporaryDirectory,
            final String filePrefix,
            final RecordComparator comparator) {
        this(
                recordBytes,
                maxInMemoryRecords,
                maxMergeFanIn,
                temporaryDirectory,
                filePrefix,
                comparator,
                ResidentFixedRecordExternalSorter::writeRunFile);
    }

    ResidentFixedRecordExternalSorter(
            final int recordBytes,
            final int maxInMemoryRecords,
            final int maxMergeFanIn,
            final Path temporaryDirectory,
            final String filePrefix,
            final RecordComparator comparator,
            final RunFileWriter runFileWriter) {
        if (recordBytes <= 0) {
            throw new IllegalArgumentException("recordBytes must be positive: " + recordBytes);
        }
        if (maxInMemoryRecords <= 0) {
            throw new IllegalArgumentException("maxInMemoryRecords must be positive: " + maxInMemoryRecords);
        }
        if (maxMergeFanIn < MINIMUM_MERGE_FAN_IN || maxMergeFanIn > ABSOLUTE_MAX_MERGE_FAN_IN) {
            throw new IllegalArgumentException("maxMergeFanIn must be between 2 and 64: " + maxMergeFanIn);
        }
        this.recordBytes = recordBytes;
        this.maxInMemoryRecords = maxInMemoryRecords;
        this.maxMergeFanIn = maxMergeFanIn;
        this.temporaryDirectory = temporaryDirectory;
        this.filePrefix = Objects.requireNonNull(filePrefix, "filePrefix");
        this.comparator = Objects.requireNonNull(comparator, "comparator");
        this.runFileWriter = Objects.requireNonNull(runFileWriter, "runFileWriter");
        this.records = new byte[Math.multiplyExact(recordBytes, maxInMemoryRecords)];
        this.pivotRecord = new byte[recordBytes];
        this.runFiles = new ArrayList<>();
    }

    /**
     * Appends one fixed-width record.
     *
     * @param source buffer containing exactly one record
     * @throws IOException if spilling a sorted run fails
     * @throws IllegalArgumentException if {@code source} does not contain exactly one record
     * @throws IllegalStateException if the sorter is closed or already finished
     */
    public void append(final ByteBuffer source) throws IOException {
        ensureOpenForAppend();
        if (source.remaining() != this.recordBytes) {
            throw new IllegalArgumentException("source must contain exactly one fixed-width record.");
        }
        if (this.recordCount == this.maxInMemoryRecords) {
            spillCurrentRun();
        }
        source.get(this.records, Math.multiplyExact(this.recordCount, this.recordBytes), this.recordBytes);
        this.recordCount++;
    }

    /**
     * Finishes input and returns a sorted cursor.
     *
     * @return sorted cursor over all appended records
     * @throws IOException if spilling or opening sorted runs fails
     * @throws IllegalStateException if the sorter is closed or already finished
     */
    public SortedRecordCursor finish() throws IOException {
        ensureOpen();
        if (this.finished) {
            throw new IllegalStateException("Sorter has already been finished.");
        }
        this.finished = true;
        if (this.runFiles.isEmpty()) {
            sortCurrentRun();
            return new MemoryCursor(
                    this.records,
                    this.recordCount,
                    this.recordBytes);
        }
        if (this.recordCount > 0) {
            spillCurrentRun();
        }
        final Path[] finalRuns = mergeRunFilesToBoundedFanIn();
        return new MergeCursor(finalRuns, this.recordBytes, this.comparator);
    }

    /**
     * Returns the current number of in-memory or spilled runs.
     *
     * @return non-negative run count
     */
    public int runCount() {
        return this.runFiles.size() + (this.recordCount > 0 ? 1 : 0);
    }

    @Override
    public void close() throws IOException {
        if (this.closed) {
            return;
        }
        this.closed = true;
        IOException failure = null;
        for (final Path runFile : this.runFiles) {
            try {
                Files.deleteIfExists(runFile);
            } catch (final IOException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
        }
        this.runFiles.clear();
        if (failure != null) {
            throw failure;
        }
    }

    private void ensureOpenForAppend() {
        ensureOpen();
        if (this.finished) {
            throw new IllegalStateException("Sorter is already finished.");
        }
    }

    private void ensureOpen() {
        if (this.closed) {
            throw new IllegalStateException("Sorter is closed.");
        }
    }

    private void spillCurrentRun() throws IOException {
        if (this.temporaryDirectory == null) {
            throw new IllegalStateException("temporaryDirectory is required when fixed-record sorting spills.");
        }
        sortCurrentRun();
        final Path runFile = nextRunFile();
        this.runFiles.add(runFile);
        try {
            this.runFileWriter.write(
                    runFile,
                    ByteBuffer.wrap(this.records, 0, Math.multiplyExact(this.recordCount, this.recordBytes)));
            this.recordCount = 0;
        } catch (final IOException exception) {
            if (deleteRunSuppressing(runFile, exception)) {
                this.runFiles.remove(runFile);
            }
            throw exception;
        }
    }

    private static void writeRunFile(final Path runFile, final ByteBuffer buffer) throws IOException {
        try (FileChannel channel = FileChannel.open(
                runFile,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS)) {
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
        }
    }

    private Path nextRunFile() {
        final Path runFile = this.temporaryDirectory.resolve(this.filePrefix + '-' + this.runSequence + ".run");
        this.runSequence++;
        return runFile;
    }

    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    private Path[] mergeRunFilesToBoundedFanIn() throws IOException {
        ArrayList<Path> currentRuns = new ArrayList<>(this.runFiles);
        while (currentRuns.size() > 1) {
            // Per-pass run lists are bounded by spill-run count and are not per-record allocations.
            final ArrayList<Path> nextRuns = new ArrayList<>(
                    (currentRuns.size() + this.maxMergeFanIn - 1) / this.maxMergeFanIn);
            for (int start = 0; start < currentRuns.size(); start += this.maxMergeFanIn) {
                final int end = Math.min(start + this.maxMergeFanIn, currentRuns.size());
                if (end - start == 1) {
                    nextRuns.add(currentRuns.get(start));
                } else {
                    final Path mergedRun = nextRunFile();
                    mergeRunGroup(currentRuns, start, end, mergedRun);
                    nextRuns.add(mergedRun);
                }
            }
            currentRuns = nextRuns;
        }
        return currentRuns.toArray(Path[]::new);
    }

    private void mergeRunGroup(
            final ArrayList<Path> sourceRuns,
            final int start,
            final int end,
            final Path mergedRun) throws IOException {
        final Path[] group = new Path[end - start];
        for (int index = start; index < end; index++) {
            group[index - start] = sourceRuns.get(index);
        }
        try {
            writeMergedRun(group, mergedRun);
            this.runFiles.add(mergedRun);
            deleteMergedSourceRuns(group);
        } catch (final IOException | IllegalArgumentException | IllegalStateException | ArithmeticException exception) {
            deleteRunSuppressing(mergedRun, exception);
            throw exception;
        }
    }

    private void writeMergedRun(final Path[] sourceRuns, final Path mergedRun) throws IOException {
        final byte[] record = new byte[this.recordBytes];
        final ByteBuffer output = ByteBuffer.wrap(record);
        try (MergeCursor cursor = new MergeCursor(sourceRuns, this.recordBytes, this.comparator);
                FileChannel channel = FileChannel.open(
                        mergedRun,
                        StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE,
                        LinkOption.NOFOLLOW_LINKS)) {
            while (cursor.next()) {
                cursor.copyRecordTo(record, 0);
                output.clear();
                while (output.hasRemaining()) {
                    channel.write(output);
                }
            }
        }
    }

    private void deleteMergedSourceRuns(final Path[] sourceRuns) throws IOException {
        IOException failure = null;
        for (final Path sourceRun : sourceRuns) {
            try {
                Files.deleteIfExists(sourceRun);
                this.runFiles.remove(sourceRun);
            } catch (final IOException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    private static boolean deleteRunSuppressing(final Path runFile, final Exception primaryFailure) {
        try {
            return Files.deleteIfExists(runFile);
        } catch (final IOException exception) {
            primaryFailure.addSuppressed(exception);
            return false;
        }
    }

    private void sortCurrentRun() {
        if (this.recordCount > 1) {
            quickSort(0, this.recordCount - 1);
        }
    }

    private void quickSort(final int low, final int high) {
        int left = low;
        int right = high;
        final int pivot = low + ((high - low) >>> 1);
        System.arraycopy(this.records, Math.multiplyExact(pivot, this.recordBytes),
                this.pivotRecord, 0, this.recordBytes);
        while (left <= right) {
            while (compareRecordToPivot(left) < 0) {
                left++;
            }
            while (compareRecordToPivot(right) > 0) {
                right--;
            }
            if (left <= right) {
                swapRecords(left, right);
                left++;
                right--;
            }
        }
        if (low < right) {
            quickSort(low, right);
        }
        if (left < high) {
            quickSort(left, high);
        }
    }

    private int compareRecordToPivot(final int leftRecord) {
        return this.comparator.compare(
                this.records,
                Math.multiplyExact(leftRecord, this.recordBytes),
                this.pivotRecord,
                0);
    }

    private void swapRecords(final int leftRecord, final int rightRecord) {
        if (leftRecord == rightRecord) {
            return;
        }
        int left = Math.multiplyExact(leftRecord, this.recordBytes);
        int right = Math.multiplyExact(rightRecord, this.recordBytes);
        for (int byteIndex = 0; byteIndex < this.recordBytes; byteIndex++) {
            final byte value = this.records[left + byteIndex];
            this.records[left + byteIndex] = this.records[right + byteIndex];
            this.records[right + byteIndex] = value;
        }
    }

    /**
     * Compares two fixed-width binary records.
     */
    public interface RecordComparator {

        /**
         * Compares records located in caller-owned byte arrays.
         *
         * @param left left record storage
         * @param leftOffset byte offset of the left record
         * @param right right record storage
         * @param rightOffset byte offset of the right record
         * @return a negative value, zero, or a positive value according to sort order
         */
        int compare(byte[] left, int leftOffset, byte[] right, int rightOffset);
    }

    @FunctionalInterface
    interface RunFileWriter {

        void write(Path runFile, ByteBuffer buffer) throws IOException;
    }

    /**
     * Cursor over sorted fixed-width records.
     */
    public interface SortedRecordCursor extends Closeable {

        /**
         * Advances to the next sorted record.
         *
         * @return {@code true} when a record is available
         * @throws IOException if reading a spilled run fails
         */
        boolean next() throws IOException;

        /**
         * Copies the current record into {@code target}.
         *
         * @param target destination byte array
         * @param targetOffset destination byte offset
         * @throws IllegalArgumentException if the target range cannot hold one complete record
         */
        void copyRecordTo(byte[] target, int targetOffset);
    }

    private static final class MemoryCursor implements SortedRecordCursor {

        private final byte[] records;
        private final int recordCount;
        private final int recordBytes;
        private final byte[] current;
        private int index;

        MemoryCursor(final byte[] records, final int recordCount, final int recordBytes) {
            this.records = Arrays.copyOf(records, Math.multiplyExact(recordCount, recordBytes));
            this.recordCount = recordCount;
            this.recordBytes = recordBytes;
            this.current = new byte[recordBytes];
        }

        @Override
        public boolean next() {
            if (this.index >= this.recordCount) {
                return false;
            }
            System.arraycopy(this.records, Math.multiplyExact(this.index, this.recordBytes),
                    this.current, 0, this.recordBytes);
            this.index++;
            return true;
        }

        @Override
        public void copyRecordTo(final byte[] target, final int targetOffset) {
            Objects.requireNonNull(target, "target");
            if (targetOffset < 0 || target.length - targetOffset < this.recordBytes) {
                throw new IllegalArgumentException("target does not contain one complete record slot.");
            }
            System.arraycopy(this.current, 0, target, targetOffset, this.recordBytes);
        }

        @Override
        public void close() {
        }
    }

    private static final class MergeCursor implements SortedRecordCursor {

        private final RunCursor[] cursors;
        private final RecordComparator comparator;
        private final byte[] current;
        private boolean closed;

        MergeCursor(
                final Path[] runFiles,
                final int recordBytes,
                final RecordComparator comparator) throws IOException {
            this.cursors = new RunCursor[runFiles.length];
            this.comparator = comparator;
            this.current = new byte[recordBytes];
            try {
                for (int index = 0; index < runFiles.length; index++) {
                    this.cursors[index] = new RunCursor(runFiles[index], recordBytes);
                    this.cursors[index].advance();
                }
            } catch (final IOException | IllegalArgumentException | IllegalStateException exception) {
                closeSuppressing(exception);
                throw exception;
            }
        }

        @Override
        public boolean next() throws IOException {
            int selected = -1;
            for (int index = 0; index < this.cursors.length; index++) {
                final RunCursor cursor = this.cursors[index];
                if (!cursor.hasRecord()) {
                    continue;
                }
                if (selected < 0 || cursor.compareCurrentTo(this.cursors[selected], this.comparator) < 0) {
                    selected = index;
                }
            }
            if (selected < 0) {
                return false;
            }
            this.cursors[selected].copyCurrentTo(this.current, 0);
            this.cursors[selected].advance();
            return true;
        }

        @Override
        public void copyRecordTo(final byte[] target, final int targetOffset) {
            Objects.requireNonNull(target, "target");
            if (targetOffset < 0 || target.length - targetOffset < this.current.length) {
                throw new IllegalArgumentException("target does not contain one complete record slot.");
            }
            System.arraycopy(this.current, 0, target, targetOffset, this.current.length);
        }

        @Override
        public void close() throws IOException {
            if (this.closed) {
                return;
            }
            this.closed = true;
            IOException failure = null;
            for (final RunCursor cursor : this.cursors) {
                try {
                    cursor.close();
                } catch (final IOException exception) {
                    if (failure == null) {
                        failure = exception;
                    } else {
                        failure.addSuppressed(exception);
                    }
                }
            }
            if (failure != null) {
                throw failure;
            }
        }

        private void closeSuppressing(final Exception primaryFailure) {
            for (final RunCursor cursor : this.cursors) {
                if (cursor != null) {
                    try {
                        cursor.close();
                    } catch (final IOException exception) {
                        primaryFailure.addSuppressed(exception);
                    }
                }
            }
        }
    }

    private static final class RunCursor implements Closeable {

        private final FileChannel channel;
        private final ByteBuffer buffer;
        private final byte[] current;
        private boolean hasRecord;

        RunCursor(final Path runFile, final int recordBytes) throws IOException {
            this.channel = FileChannel.open(runFile, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
            this.buffer = ByteBuffer.allocate(Math.multiplyExact(recordBytes, COPY_BUFFER_RECORDS))
                    .order(ByteOrder.LITTLE_ENDIAN);
            this.buffer.limit(0);
            this.current = new byte[recordBytes];
        }

        boolean hasRecord() {
            return this.hasRecord;
        }

        int compareCurrentTo(final RunCursor right, final RecordComparator comparator) {
            return comparator.compare(this.current, 0, right.current, 0);
        }

        void copyCurrentTo(final byte[] target, final int targetOffset) {
            System.arraycopy(this.current, 0, target, targetOffset, this.current.length);
        }

        void advance() throws IOException {
            if (this.buffer.remaining() < this.current.length) {
                compactAndRefill();
            }
            if (this.buffer.remaining() == 0) {
                this.hasRecord = false;
                return;
            }
            if (this.buffer.remaining() < this.current.length) {
                throw new IllegalArgumentException("Fixed-record sorter run is truncated.");
            }
            this.buffer.get(this.current);
            this.hasRecord = true;
        }

        private void compactAndRefill() throws IOException {
            this.buffer.compact();
            int read = 0;
            while (this.buffer.position() < this.current.length) {
                read = this.channel.read(this.buffer);
                if (read <= 0) {
                    break;
                }
            }
            this.buffer.flip();
            if (read < 0 && this.buffer.remaining() > 0 && this.buffer.remaining() < this.current.length) {
                throw new IllegalArgumentException("Fixed-record sorter run is truncated.");
            }
        }

        @Override
        public void close() throws IOException {
            this.channel.close();
        }
    }
}
