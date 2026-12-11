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
import org.egothor.kernel.api.exception.CorruptBarrelException;

/**
 * Reads and validates CURRENT pointers used during manifest publication and reopen.
 * <p>
 * The reader verifies header, footer, fixed-width target region, and checksum coverage before returning
 * a {@link ResidentPersistentCurrentPointer}. Any protocol or CRC failures are converted to
 * {@link org.egothor.kernel.api.exception.CorruptBarrelException}.
 * </p>
 */
final class ResidentPersistentCurrentPointerReader {

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPersistentCurrentPointerReader() {
    }

    static ResidentPersistentCurrentPointer read(final Path directory) throws IOException {
        return readFile(directory.resolve(ResidentPersistentFormat.CURRENT_FILE_NAME));
    }

    static ResidentPersistentCurrentPointer readTemporary(final Path file) throws IOException {
        return readFile(file);
    }

    private static ResidentPersistentCurrentPointer readFile(final Path file) throws IOException {
        try {
            final long actualFileLength = Files.size(file);
            try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
                final Header header = readHeader(channel, actualFileLength);
                final String manifestFileName = readManifestFileName(channel);
                validateFooterAndChecksum(channel, header.fileLength, header.footerOffset());
                return new ResidentPersistentCurrentPointer(
                        header.manifestGeneration,
                        manifestFileName,
                        header.manifestFileLength,
                        header.manifestChecksumCrc32c);
            }
        } catch (final IllegalArgumentException | ArithmeticException exception) {
            throw new CorruptBarrelException("Persistent CURRENT validation failed.", exception);
        }
    }

    private static Header readHeader(final FileChannel channel, final long actualFileLength) throws IOException {
        if (actualFileLength < ResidentPersistentFormat.CURRENT_HEADER_LENGTH_BYTES
                + ResidentPersistentCurrentPointerWriter.CURRENT_NAME_REGION_BYTES
                + ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
            throw corrupt("Persistent CURRENT file is truncated before the required header, target, and footer.");
        }
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(
                ResidentPersistentFormat.CURRENT_HEADER_LENGTH_BYTES);
        ResidentPersistentIo.readFully(channel, buffer, 0L);
        if (buffer.getInt(0) != ResidentPersistentFormat.CURRENT_MAGIC) {
            throw corrupt("Persistent CURRENT file has an invalid magic value.");
        }
        ResidentPersistentFormat.validateVersion(buffer.getInt(4), buffer.getInt(8));
        ResidentPersistentFormat.validateByteOrderMarker(buffer.getInt(12));
        if (buffer.getInt(16) != ResidentPersistentFormat.CURRENT_HEADER_LENGTH_BYTES) {
            throw corrupt("Persistent CURRENT header length is invalid.");
        }
        if (buffer.getInt(20) != ResidentPersistentCurrentPointerWriter.CURRENT_FLAGS) {
            throw corrupt("Persistent CURRENT flags are not supported.");
        }
        ResidentPersistentFormat.validateChecksumKind(buffer.getInt(24));
        if (buffer.getInt(28) != ResidentPersistentCurrentPointerWriter.CURRENT_NAME_REGION_BYTES) {
            throw corrupt("Persistent CURRENT target name region length is invalid.");
        }
        final long fileLength = buffer.getLong(32);
        if (fileLength != actualFileLength) {
            throw corrupt("Persistent CURRENT file length does not match the header.");
        }
        final long manifestGeneration = ResidentPersistentFormat.validateNonNegativeId(
                "manifestGeneration",
                buffer.getLong(40));
        final long manifestFileLength = buffer.getLong(48);
        if (manifestFileLength < 0L) {
            throw corrupt("Persistent CURRENT manifest file length is negative.");
        }
        final long manifestChecksum = ResidentPersistentFormat.validateCrc32c("manifestChecksumCrc32c",
                buffer.getLong(56));
        return new Header(fileLength, manifestGeneration, manifestFileLength, manifestChecksum);
    }

    private static String readManifestFileName(final FileChannel channel) throws IOException {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(
                ResidentPersistentCurrentPointerWriter.CURRENT_NAME_REGION_BYTES);
        ResidentPersistentIo.readFully(channel, buffer, ResidentPersistentFormat.CURRENT_HEADER_LENGTH_BYTES);
        return ResidentPersistentIo.getFixedFileName(buffer);
    }

    private static void validateFooterAndChecksum(
            final FileChannel channel,
            final long fileLength,
            final long footerOffset) throws IOException {
        final ByteBuffer footer = ResidentPersistentIo.littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        ResidentPersistentIo.readFully(channel, footer, footerOffset);
        if (footer.getInt(0) != ResidentPersistentCurrentPointerWriter.CURRENT_FOOTER_MAGIC) {
            throw corrupt("Persistent CURRENT footer has an invalid magic value.");
        }
        ResidentPersistentFormat.validateChecksumKind(footer.getInt(4));
        final long coverageStart = footer.getLong(8);
        final long coverageLength = footer.getLong(16);
        final long expectedChecksum = ResidentPersistentFormat.validateCrc32c("currentChecksumCrc32c",
                footer.getLong(24));
        if (coverageStart != 0L || coverageLength != footerOffset
                || footerOffset != fileLength - ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
            throw corrupt("Persistent CURRENT footer checksum coverage is invalid.");
        }
        final long actualChecksum = ResidentPersistentIo.crc32c(channel, coverageStart, coverageLength);
        if (actualChecksum != expectedChecksum) {
            throw corrupt("Persistent CURRENT CRC32C checksum does not match.");
        }
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }

    /**
     * Parsed CURRENT pointer header used to locate the active manifest generation.
     *
     * @param fileLength total CURRENT file length
     * @param manifestGeneration active manifest generation
     * @param manifestFileLength manifest payload length
     * @param manifestChecksumCrc32c manifest CRC32C checksum
     */
    private record Header(
            long fileLength,
            long manifestGeneration,
            long manifestFileLength,
            long manifestChecksumCrc32c) {

        long footerOffset() {
            return Math.addExact(
                    ResidentPersistentFormat.CURRENT_HEADER_LENGTH_BYTES,
                    (long) ResidentPersistentCurrentPointerWriter.CURRENT_NAME_REGION_BYTES);
        }
    }
}
