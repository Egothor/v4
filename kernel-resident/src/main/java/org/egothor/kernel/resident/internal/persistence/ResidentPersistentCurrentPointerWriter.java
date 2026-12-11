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
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Writes durable CURRENT files that reference the active manifest generation.
 * <p>
 * Files are written to a temporary location, validated, optionally fault-injected, then atomically moved
 * into {@code CURRENT}. Write routines are intentionally fail-fast and propagate publication-level
 * exceptions with generation-scoped context.
 * </p>
 */
final class ResidentPersistentCurrentPointerWriter {

    static final int CURRENT_FLAGS = 0;
    static final int CURRENT_FOOTER_MAGIC = 0x47434654;
    static final int CURRENT_NAME_REGION_BYTES = ResidentPersistentIo.FIXED_FILE_NAME_BYTES;

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPersistentCurrentPointerWriter() {
    }

    static Path write(
            final Path directory,
            final ResidentPersistentCurrentPointer pointer,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        return write(directory, pointer, policy, ResidentPersistentPublicationFaultHook.NO_OP);
    }

    static Path write(
            final Path directory,
            final ResidentPersistentCurrentPointer pointer,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        Files.createDirectories(directory);
        final Path target = directory.resolve(ResidentPersistentFormat.CURRENT_FILE_NAME);
        final Path temporary = directory.resolve(ResidentPersistentFormat.CURRENT_FILE_NAME + ".tmp");
        boolean moved = false;
        try {
            writeToFile(temporary, pointer, policy);
            ResidentPersistentCurrentPointerReader.readTemporary(temporary);
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.AFTER_CURRENT_TEMP_WRITE_BEFORE_FINAL_MOVE,
                    temporary,
                    target,
                    pointer.manifestGeneration());
            ResidentPersistentIo.atomicMove(temporary, target, policy);
            moved = true;
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.AFTER_CURRENT_FINAL_MOVE_BEFORE_REOPEN,
                    target,
                    null,
                    pointer.manifestGeneration());
            ResidentPersistentIo.forceDirectory(directory, policy);
        } catch (final IOException exception) {
            if (moved) {
                throw new ResidentPersistentPostCurrentPublicationException(
                        "Persistent CURRENT publication failed after CURRENT was replaced.",
                        exception);
            }
            throw exception;
        } finally {
            if (!moved) {
                Files.deleteIfExists(temporary);
            }
        }
        return target;
    }

    static void writeToFile(
            final Path target,
            final ResidentPersistentCurrentPointer pointer,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        final byte[] nameRegion = nameRegionBytes(pointer.manifestFileName());
        final long footerOffset = Math.addExact(ResidentPersistentFormat.CURRENT_HEADER_LENGTH_BYTES, nameRegion.length);
        final long fileLength = Math.addExact(footerOffset, ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        final byte[] header = headerBytes(pointer, fileLength);
        final long checksum = ResidentPersistentIo.crc32c(header, nameRegion);
        final byte[] footer = footerBytes(footerOffset, checksum);
        try (FileChannel channel = FileChannel.open(
                target,
                StandardOpenOption.WRITE,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ResidentPersistentIo.writeFully(channel, header);
            ResidentPersistentIo.writeFully(channel, nameRegion);
            ResidentPersistentIo.writeFully(channel, footer);
            ResidentPersistentIo.forceFile(channel, policy);
        }
    }

    private static byte[] headerBytes(final ResidentPersistentCurrentPointer pointer, final long fileLength) {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(
                ResidentPersistentFormat.CURRENT_HEADER_LENGTH_BYTES);
        buffer.putInt(0, ResidentPersistentFormat.CURRENT_MAGIC);
        buffer.putInt(4, ResidentPersistentFormat.MAJOR_VERSION);
        buffer.putInt(8, ResidentPersistentFormat.MINOR_VERSION);
        buffer.putInt(12, ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        buffer.putInt(16, ResidentPersistentFormat.CURRENT_HEADER_LENGTH_BYTES);
        buffer.putInt(20, CURRENT_FLAGS);
        buffer.putInt(24, ResidentPersistentChecksumKind.CRC32C.code());
        buffer.putInt(28, CURRENT_NAME_REGION_BYTES);
        buffer.putLong(32, fileLength);
        buffer.putLong(40, pointer.manifestGeneration());
        buffer.putLong(48, pointer.manifestFileLength());
        buffer.putLong(56, pointer.manifestChecksumCrc32c());
        return buffer.array();
    }

    private static byte[] nameRegionBytes(final String fileName) {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(CURRENT_NAME_REGION_BYTES);
        ResidentPersistentIo.putFixedFileName(buffer, fileName);
        return buffer.array();
    }

    private static byte[] footerBytes(final long footerOffset, final long checksum) {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        buffer.putInt(CURRENT_FOOTER_MAGIC);
        buffer.putInt(ResidentPersistentChecksumKind.CRC32C.code());
        buffer.putLong(0L);
        buffer.putLong(footerOffset);
        buffer.putLong(checksum);
        return buffer.array();
    }
}
