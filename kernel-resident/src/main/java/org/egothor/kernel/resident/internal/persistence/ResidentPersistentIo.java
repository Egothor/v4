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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.zip.CRC32C;
import org.egothor.kernel.api.exception.ManifestCommitException;

/**
 * Low-level IO helpers for endian-aware persistence access.
 * <p>
 * This class centralizes buffer creation, exact reads/writes, CRC32C computation, and publication-safe
 * directory/file force behavior for all resident persistence artifacts.
 * </p>
 */
final class ResidentPersistentIo {

    static final int FIXED_FILE_NAME_BYTES = 64;
    private static final int CHECKSUM_BUFFER_BYTES = 8192;

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPersistentIo() {
    }

    static ByteBuffer littleEndianBuffer(final int bytes) {
        return ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    static void writeFully(final FileChannel channel, final byte[] bytes) throws IOException {
        final ByteBuffer buffer = ByteBuffer.wrap(bytes);
        while (buffer.hasRemaining()) {
            channel.write(buffer);
        }
    }

    static void readFully(final FileChannel channel, final ByteBuffer buffer, final long position) throws IOException {
        int bytesRead = 0;
        while (buffer.hasRemaining()) {
            final int read = channel.read(buffer, position + bytesRead);
            if (read < 0) {
                throw new IllegalArgumentException("Persistent file is truncated.");
            }
            bytesRead += read;
        }
        buffer.flip();
    }

    static long crc32c(final byte[]... blocks) {
        final CRC32C checksum = new CRC32C();
        for (final byte[] block : blocks) {
            checksum.update(block, 0, block.length);
        }
        return checksum.getValue();
    }

    static long crc32c(final FileChannel channel, final long position, final long length) throws IOException {
        final CRC32C checksum = new CRC32C();
        final ByteBuffer buffer = ByteBuffer.allocate(CHECKSUM_BUFFER_BYTES);
        long remaining = length;
        long readPosition = position;
        while (remaining > 0L) {
            buffer.clear();
            if (remaining < buffer.capacity()) {
                buffer.limit((int) remaining);
            }
            final int read = channel.read(buffer, readPosition);
            if (read < 0) {
                throw new IllegalArgumentException("Persistent file is truncated during checksum validation.");
            }
            buffer.flip();
            checksum.update(buffer);
            remaining -= read;
            readPosition += read;
        }
        return checksum.getValue();
    }

    static long crc32c(final Path file) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            return crc32c(channel, 0L, Files.size(file));
        }
    }

    static void forceFile(final FileChannel channel, final ResidentManifestPublicationPolicy policy)
            throws IOException {
        if (policy.fileForceMode() == ResidentFileForceMode.REQUIRED) {
            channel.force(true);
        }
    }

    static void forceDirectory(final Path directory, final ResidentManifestPublicationPolicy policy) throws IOException {
        if (policy.directorySyncMode() == ResidentDirectorySyncMode.DISABLED) {
            return;
        }
        try (FileChannel channel = FileChannel.open(directory, StandardOpenOption.READ)) {
            channel.force(true);
        } catch (final IOException exception) {
            if (policy.directorySyncMode() == ResidentDirectorySyncMode.REQUIRED) {
                throw exception;
            }
        }
    }

    static void atomicMove(final Path source, final Path target, final ResidentManifestPublicationPolicy policy)
            throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (final AtomicMoveNotSupportedException exception) {
            if (policy.requireAtomicMove()) {
                throw new ManifestCommitException("Required atomic move is not supported for persistent publication.",
                        exception);
            }
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static void putFixedFileName(final ByteBuffer buffer, final String fileName) {
        final byte[] encoded = fileName.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (encoded.length > FIXED_FILE_NAME_BYTES) {
            throw new IllegalArgumentException("Persistent file name exceeds fixed field length: " + fileName);
        }
        buffer.put(encoded);
        for (int index = encoded.length; index < FIXED_FILE_NAME_BYTES; index++) {
            buffer.put((byte) 0);
        }
    }

    static void putOptionalFixedFileName(final ByteBuffer buffer, final String fileName) {
        if (fileName == null) {
            for (int index = 0; index < FIXED_FILE_NAME_BYTES; index++) {
                buffer.put((byte) 0);
            }
            return;
        }
        putFixedFileName(buffer, fileName);
    }

    static String getFixedFileName(final ByteBuffer buffer) {
        final byte[] bytes = new byte[FIXED_FILE_NAME_BYTES];
        buffer.get(bytes);
        int length = 0;
        while (length < bytes.length && bytes[length] != 0) {
            length++;
        }
        for (int index = length; index < bytes.length; index++) {
            if (bytes[index] != 0) {
                throw new IllegalArgumentException("Persistent file name field has non-zero bytes after terminator.");
            }
        }
        if (length == 0) {
            throw new IllegalArgumentException("Persistent file name field must not be empty.");
        }
        return new String(bytes, 0, length, java.nio.charset.StandardCharsets.UTF_8);
    }

    static String getOptionalFixedFileName(final ByteBuffer buffer) {
        final byte[] bytes = new byte[FIXED_FILE_NAME_BYTES];
        buffer.get(bytes);
        int length = 0;
        while (length < bytes.length && bytes[length] != 0) {
            length++;
        }
        for (int index = length; index < bytes.length; index++) {
            if (bytes[index] != 0) {
                throw new IllegalArgumentException("Persistent file name field has non-zero bytes after terminator.");
            }
        }
        if (length == 0) {
            return null;
        }
        return new String(bytes, 0, length, java.nio.charset.StandardCharsets.UTF_8);
    }
}
