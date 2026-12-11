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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentFixedRecordExternalSorterTest {

    private static final int RECORD_BYTES = 12;

    @TempDir
    private Path tempDir;

    @Test
    void sortsEmptyInput() throws IOException {
        try (ResidentFixedRecordExternalSorter sorter = sorter(4);
                ResidentFixedRecordExternalSorter.SortedRecordCursor cursor = sorter.finish()) {
            assertFalse(cursor.next());
        }
        assertDirectoryEmpty();
    }

    @Test
    void sortsOneRecord() throws IOException {
        try (ResidentFixedRecordExternalSorter sorter = sorter(4)) {
            sorter.append(record(7, 3, 100));
            try (ResidentFixedRecordExternalSorter.SortedRecordCursor cursor = sorter.finish()) {
                assertTrue(cursor.next());
                assertRecord(currentRecord(cursor), 7, 3, 100);
                assertFalse(cursor.next());
            }
        }
        assertDirectoryEmpty();
    }

    @Test
    void sortsInMemoryOnlyRecords() throws IOException {
        assertSorted(sorter(8), new int[][] {{3, 2, 30}, {1, 9, 10}, {2, 1, 20}},
                new int[][] {{1, 9, 10}, {2, 1, 20}, {3, 2, 30}});
        assertDirectoryEmpty();
    }

    @Test
    void spillsAndMergesMultipleRuns() throws IOException {
        assertSorted(sorter(2), new int[][] {{4, 0, 40}, {1, 0, 10}, {3, 0, 30}, {2, 0, 20}, {0, 0, 0}},
                new int[][] {{0, 0, 0}, {1, 0, 10}, {2, 0, 20}, {3, 0, 30}, {4, 0, 40}});
        assertDirectoryEmpty();
    }

    @Test
    void spillsAndMergesWithBoundedFanInAcrossMultiplePasses() throws IOException {
        assertSorted(
                sorter(1, 2),
                new int[][] {
                    {8, 0, 80}, {1, 0, 10}, {7, 0, 70}, {2, 0, 20}, {6, 0, 60},
                    {3, 0, 30}, {5, 0, 50}, {4, 0, 40}, {0, 0, 0}
                },
                new int[][] {
                    {0, 0, 0}, {1, 0, 10}, {2, 0, 20}, {3, 0, 30}, {4, 0, 40},
                    {5, 0, 50}, {6, 0, 60}, {7, 0, 70}, {8, 0, 80}
                });
        assertDirectoryEmpty();
    }

    @Test
    void duplicateKeysUseDeterministicTieBreak() throws IOException {
        assertSorted(sorter(2), new int[][] {{5, 2, 52}, {5, 0, 50}, {5, 1, 51}},
                new int[][] {{5, 0, 50}, {5, 1, 51}, {5, 2, 52}});
        assertDirectoryEmpty();
    }

    @Test
    void duplicateKeysUseDeterministicTieBreakAcrossBoundedMergePasses() throws IOException {
        assertSorted(
                sorter(1, 2),
                new int[][] {{5, 5, 55}, {5, 1, 51}, {5, 4, 54}, {5, 0, 50}, {5, 3, 53}, {5, 2, 52}},
                new int[][] {{5, 0, 50}, {5, 1, 51}, {5, 2, 52}, {5, 3, 53}, {5, 4, 54}, {5, 5, 55}});
        assertDirectoryEmpty();
    }

    @Test
    void mergeFanInBoundsAreExplicitlyEnforced() {
        assertEquals(32, ResidentFixedRecordExternalSorter.DEFAULT_MAX_MERGE_FAN_IN);
        assertThrows(IllegalArgumentException.class, () -> sorter(1, 1));
        assertThrows(IllegalArgumentException.class, () -> sorter(1, 65));
    }

    @Test
    void thresholdBoundaryStaysInMemoryUntilLimitIsExceeded() throws IOException {
        try (ResidentFixedRecordExternalSorter sorter = sorter(2)) {
            sorter.append(record(2, 0, 20));
            sorter.append(record(1, 0, 10));
            assertEquals(1, sorter.runCount());
            sorter.append(record(0, 0, 0));
            assertEquals(2, sorter.runCount());
        }
        assertDirectoryEmpty();
    }

    @Test
    void closeCleansUnfinishedSpillRuns() throws IOException {
        try (ResidentFixedRecordExternalSorter sorter = sorter(1)) {
            sorter.append(record(2, 0, 20));
            sorter.append(record(1, 0, 10));
        }
        assertDirectoryEmpty();
    }

    @Test
    void spillRunWriteFailureDeletesUnregisteredRunFile() throws IOException {
        final IOException injected = new IOException("injected spill write failure");
        try (ResidentFixedRecordExternalSorter sorter = new ResidentFixedRecordExternalSorter(
                RECORD_BYTES,
                1,
                2,
                this.tempDir,
                "sort-spill-write-failure",
                ResidentFixedRecordExternalSorterTest::compare,
                (runFile, buffer) -> {
                    Files.write(runFile, new byte[] {1, 2, 3});
                    throw injected;
                })) {
            sorter.append(record(2, 0, 20));
            final IOException failure = assertThrows(IOException.class, () -> sorter.append(record(1, 0, 10)));
            assertEquals(injected, failure);
        }
        assertDirectoryEmpty();
    }

    @Test
    void failureDuringMergeStillCleansSpillRunsOnClose() throws IOException {
        try (ResidentFixedRecordExternalSorter sorter = failingMergeSorter()) {
            sorter.append(record(2, 0, 20));
            sorter.append(record(1, 0, 10));
            assertThrows(IllegalStateException.class, sorter::finish);
        }
        assertDirectoryEmpty();
    }

    @Test
    void failureDuringIntermediateMergeStillCleansAllRunsOnClose() throws IOException {
        try (ResidentFixedRecordExternalSorter sorter = failingIntermediateMergeSorter()) {
            sorter.append(record(4, 0, 40));
            sorter.append(record(3, 0, 30));
            sorter.append(record(2, 0, 20));
            sorter.append(record(1, 0, 10));
            sorter.append(record(0, 0, 0));

            assertThrows(IllegalStateException.class, sorter::finish);
        }
        assertDirectoryEmpty();
    }

    @Test
    void spillQueuePreservesFifoAcrossMemoryAndDisk() throws IOException {
        final byte[] output = new byte[Integer.BYTES];
        try (ResidentFixedRecordSpillQueue queue = new ResidentFixedRecordSpillQueue(
                Integer.BYTES,
                2,
                this.tempDir,
                "queue.tmp")) {
            queue.push(intRecord(1), 0);
            queue.push(intRecord(2), 0);
            queue.push(intRecord(3), 0);
            queue.pop(output, 0);
            assertEquals(1, intAt(output, 0));
            queue.pop(output, 0);
            assertEquals(2, intAt(output, 0));
            queue.pop(output, 0);
            assertEquals(3, intAt(output, 0));
            assertTrue(queue.isEmpty());
        }
        assertDirectoryEmpty();
    }

    @Test
    void spillQueuePreservesFifoAfterReaderIsOpenedAndMoreRecordsArePushed() throws IOException {
        final byte[] output = new byte[Integer.BYTES];
        try (ResidentFixedRecordSpillQueue queue = new ResidentFixedRecordSpillQueue(
                Integer.BYTES,
                2,
                this.tempDir,
                "queue-interleaved.tmp")) {
            queue.push(intRecord(1), 0);
            queue.push(intRecord(2), 0);
            queue.push(intRecord(3), 0);
            queue.pop(output, 0);
            assertEquals(1, intAt(output, 0));
            queue.pop(output, 0);
            assertEquals(2, intAt(output, 0));
            queue.pop(output, 0);
            assertEquals(3, intAt(output, 0));

            queue.push(intRecord(4), 0);
            queue.pop(output, 0);
            assertEquals(4, intAt(output, 0));
            assertTrue(queue.isEmpty());
        }
        assertDirectoryEmpty();
    }

    @Test
    void spillQueueCloseDeletesSpillFileWithQueuedRecords() throws IOException {
        try (ResidentFixedRecordSpillQueue queue = new ResidentFixedRecordSpillQueue(
                Integer.BYTES,
                1,
                this.tempDir,
                "queue-close.tmp")) {
            queue.push(intRecord(1), 0);
            queue.push(intRecord(2), 0);
        }
        assertDirectoryEmpty();
    }

    @Test
    void spillQueueOperationFailureStillDeletesSpillFileOnClose() throws IOException {
        final byte[] tooSmall = new byte[Integer.BYTES - 1];
        try (ResidentFixedRecordSpillQueue queue = new ResidentFixedRecordSpillQueue(
                Integer.BYTES,
                1,
                this.tempDir,
                "queue-failure.tmp")) {
            queue.push(intRecord(1), 0);
            queue.push(intRecord(2), 0);
            assertThrows(IllegalArgumentException.class, () -> queue.pop(tooSmall, 0));
        }
        assertDirectoryEmpty();
    }

    private ResidentFixedRecordExternalSorter sorter(final int maxRecords) {
        return new ResidentFixedRecordExternalSorter(
                RECORD_BYTES,
                maxRecords,
                this.tempDir,
                "sort",
                ResidentFixedRecordExternalSorterTest::compare);
    }

    private ResidentFixedRecordExternalSorter sorter(final int maxRecords, final int maxMergeFanIn) {
        return new ResidentFixedRecordExternalSorter(
                RECORD_BYTES,
                maxRecords,
                maxMergeFanIn,
                this.tempDir,
                "sort",
                ResidentFixedRecordExternalSorterTest::compare);
    }

    private ResidentFixedRecordExternalSorter failingMergeSorter() {
        return new ResidentFixedRecordExternalSorter(
                RECORD_BYTES,
                1,
                this.tempDir,
                "sort-failure",
                ResidentFixedRecordExternalSorterTest::throwingCompare);
    }

    private ResidentFixedRecordExternalSorter failingIntermediateMergeSorter() {
        return new ResidentFixedRecordExternalSorter(
                RECORD_BYTES,
                1,
                2,
                this.tempDir,
                "sort-intermediate-failure",
                ResidentFixedRecordExternalSorterTest::throwingCompare);
    }

    private static void assertSorted(
            final ResidentFixedRecordExternalSorter sorter,
            final int[][] input,
            final int[][] expected) throws IOException {
        try (sorter) {
            for (final int[] values : input) {
                sorter.append(record(values[0], values[1], values[2]));
            }
            try (ResidentFixedRecordExternalSorter.SortedRecordCursor cursor = sorter.finish()) {
                for (final int[] values : expected) {
                    assertTrue(cursor.next());
                    assertRecord(currentRecord(cursor), values[0], values[1], values[2]);
                }
                assertFalse(cursor.next());
            }
        }
    }

    private static int compare(final byte[] left, final int leftOffset, final byte[] right, final int rightOffset) {
        final int leftKey = intAt(left, leftOffset);
        final int rightKey = intAt(right, rightOffset);
        if (leftKey != rightKey) {
            return Integer.compare(leftKey, rightKey);
        }
        return Integer.compare(intAt(left, leftOffset + Integer.BYTES), intAt(right, rightOffset + Integer.BYTES));
    }

    private static int throwingCompare(
            final byte[] left,
            final int leftOffset,
            final byte[] right,
            final int rightOffset) {
        compare(left, leftOffset, right, rightOffset);
        throw new IllegalStateException("Deliberate sorter merge failure.");
    }

    private static ByteBuffer record(final int key, final int tieBreak, final int value) {
        final ByteBuffer buffer = ByteBuffer.allocate(RECORD_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(key);
        buffer.putInt(tieBreak);
        buffer.putInt(value);
        buffer.flip();
        return buffer;
    }

    private static byte[] intRecord(final int value) {
        final byte[] bytes = new byte[Integer.BYTES];
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(value);
        return bytes;
    }

    private static void assertRecord(final byte[] record, final int key, final int tieBreak, final int value) {
        final ByteBuffer expected = record(key, tieBreak, value);
        final byte[] expectedBytes = new byte[RECORD_BYTES];
        expected.get(expectedBytes);
        assertArrayEquals(expectedBytes, record);
    }

    private static byte[] currentRecord(final ResidentFixedRecordExternalSorter.SortedRecordCursor cursor) {
        final byte[] record = new byte[RECORD_BYTES];
        cursor.copyRecordTo(record, 0);
        return record;
    }

    private static int intAt(final byte[] bytes, final int offset) {
        return ByteBuffer.wrap(bytes, offset, Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    private void assertDirectoryEmpty() throws IOException {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(this.tempDir)) {
            assertFalse(stream.iterator().hasNext());
        }
    }
}
