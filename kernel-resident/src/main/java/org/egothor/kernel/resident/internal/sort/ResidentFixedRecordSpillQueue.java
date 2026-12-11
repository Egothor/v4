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
import java.util.Objects;

/**
 * Bounded FIFO queue for fixed-width records with sequential spill-to-disk overflow.
 *
 * <p>The queue keeps the earliest records in a bounded ring buffer. Once the ring fills, later
 * records are appended to a spill file and read back sequentially after the ring has drained.
 * Instances are not thread-safe.</p>
 */
public final class ResidentFixedRecordSpillQueue implements Closeable {

    private final int recordBytes;
    private final byte[] ring;
    private final ByteBuffer writerBuffer;
    private final ByteBuffer readerBuffer;
    private final int capacity;
    private final Path spillFile;
    private int head;
    private int memoryCount;
    private long totalCount;
    private FileChannel writer;
    private FileChannel reader;
    private long readOffset;
    private boolean closed;

    /**
     * Creates a FIFO queue for fixed-width records.
     *
     * @param recordBytes fixed record width in bytes
     * @param maxInMemoryRecords maximum records retained in the in-memory ring before spilling
     * @param temporaryDirectory directory that owns the spill file, or {@code null} for
     *        in-memory-only use
     * @param fileName deterministic spill file name inside {@code temporaryDirectory}
     * @throws IllegalArgumentException if {@code recordBytes} or {@code maxInMemoryRecords} is not
     *         positive
     * @throws NullPointerException if {@code fileName} is {@code null}
     */
    public ResidentFixedRecordSpillQueue(
            final int recordBytes,
            final int maxInMemoryRecords,
            final Path temporaryDirectory,
            final String fileName) {
        if (recordBytes <= 0) {
            throw new IllegalArgumentException("recordBytes must be positive: " + recordBytes);
        }
        if (maxInMemoryRecords <= 0) {
            throw new IllegalArgumentException("maxInMemoryRecords must be positive: " + maxInMemoryRecords);
        }
        this.recordBytes = recordBytes;
        this.capacity = maxInMemoryRecords;
        this.ring = new byte[Math.multiplyExact(recordBytes, maxInMemoryRecords)];
        this.writerBuffer = ByteBuffer.allocate(recordBytes).order(ByteOrder.LITTLE_ENDIAN);
        this.readerBuffer = ByteBuffer.allocate(recordBytes).order(ByteOrder.LITTLE_ENDIAN);
        final Path directory = temporaryDirectory;
        final String spillFileName = Objects.requireNonNull(fileName, "fileName");
        this.spillFile = directory == null ? null : directory.resolve(spillFileName);
    }

    /**
     * Appends one record to the tail of the queue.
     *
     * @param source source byte array
     * @param sourceOffset source byte offset
     * @throws IOException if a spill write fails
     * @throws IllegalArgumentException if the source range cannot hold one complete record
     */
    public void push(final byte[] source, final int sourceOffset) throws IOException {
        ensureOpen();
        Objects.requireNonNull(source, "source");
        if (sourceOffset < 0 || source.length - sourceOffset < this.recordBytes) {
            throw new IllegalArgumentException("source does not contain one complete record.");
        }
        if (this.writer == null && this.memoryCount < this.capacity) {
            final int tail = (this.head + this.memoryCount) % this.capacity;
            System.arraycopy(source, sourceOffset, this.ring, Math.multiplyExact(tail, this.recordBytes), this.recordBytes);
        } else {
            ensureWriter();
            this.writerBuffer.clear();
            this.writerBuffer.put(source, sourceOffset, this.recordBytes);
            this.writerBuffer.flip();
            while (this.writerBuffer.hasRemaining()) {
                this.writer.write(this.writerBuffer);
            }
        }
        this.memoryCount += this.writer == null ? 1 : 0;
        this.totalCount++;
    }

    /**
     * Returns whether the queue is empty.
     *
     * @return {@code true} when no records are queued
     */
    public boolean isEmpty() {
        return this.totalCount == 0L;
    }

    /**
     * Removes the oldest record and copies it into {@code target}.
     *
     * @param target destination byte array
     * @param targetOffset destination byte offset
     * @throws IOException if a spill read fails
     * @throws IllegalStateException if the queue is empty
     * @throws IllegalArgumentException if the target range cannot hold one complete record
     */
    public void pop(final byte[] target, final int targetOffset) throws IOException {
        ensureOpen();
        Objects.requireNonNull(target, "target");
        if (targetOffset < 0 || target.length - targetOffset < this.recordBytes) {
            throw new IllegalArgumentException("target does not contain one complete record slot.");
        }
        if (this.totalCount == 0L) {
            throw new IllegalStateException("Fixed-record spill queue is empty.");
        }
        if (this.memoryCount > 0) {
            System.arraycopy(this.ring, Math.multiplyExact(this.head, this.recordBytes), target, targetOffset,
                    this.recordBytes);
            this.head = (this.head + 1) % this.capacity;
            this.memoryCount--;
        } else {
            ensureReader();
            this.readerBuffer.clear();
            while (this.readerBuffer.hasRemaining()) {
                final int read = this.reader.read(this.readerBuffer, this.readOffset);
                if (read < 0) {
                    throw new IllegalArgumentException("Fixed-record spill queue file is truncated.");
                }
                this.readOffset += read;
            }
            this.readerBuffer.flip();
            this.readerBuffer.get(target, targetOffset, this.recordBytes);
        }
        this.totalCount--;
    }

    @Override
    public void close() throws IOException {
        if (this.closed) {
            return;
        }
        this.closed = true;
        IOException failure = null;
        failure = closeChannel(this.writer, failure);
        failure = closeChannel(this.reader, failure);
        if (this.spillFile != null) {
            try {
                Files.deleteIfExists(this.spillFile);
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

    private void ensureOpen() {
        if (this.closed) {
            throw new IllegalStateException("Fixed-record spill queue is closed.");
        }
    }

    private void ensureWriter() throws IOException {
        if (this.writer == null) {
            if (this.spillFile == null) {
                throw new IllegalStateException("temporaryDirectory is required when fixed-record queue spills.");
            }
            this.writer = FileChannel.open(
                    this.spillFile,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE,
                    LinkOption.NOFOLLOW_LINKS);
        }
    }

    private void ensureReader() throws IOException {
        if (this.reader == null) {
            if (this.spillFile == null) {
                throw new IllegalStateException("temporaryDirectory is required when fixed-record queue reads spills.");
            }
            if (this.writer != null) {
                this.writer.force(false);
            }
            this.reader = FileChannel.open(this.spillFile, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
        }
    }

    private static IOException closeChannel(final FileChannel channel, final IOException previous) {
        if (channel == null) {
            return previous;
        }
        try {
            channel.close();
            return previous;
        } catch (final IOException exception) {
            if (previous == null) {
                return exception;
            }
            previous.addSuppressed(exception);
            return previous;
        }
    }
}
