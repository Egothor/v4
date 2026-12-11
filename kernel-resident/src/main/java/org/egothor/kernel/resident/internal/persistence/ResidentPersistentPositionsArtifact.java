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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.zip.CRC32C;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.posting.ResidentDeltaPack7CodecV0;
import org.egothor.kernel.resident.internal.posting.ResidentExternalPositionRecordReader;
import org.egothor.kernel.resident.internal.posting.ResidentPositionWindow;
import org.egothor.kernel.resident.internal.posting.ResidentPositionWindowCursor;
import org.egothor.kernel.resident.internal.posting.ResidentPositionalRecordSource;
import org.egothor.kernel.resident.internal.posting.ResidentTrustedPositionReference;

/**
 * Standalone binary support for authoritative G5 {@code .gdbpos} position artifacts.
 *
 * <p>The artifact stores only sequential position records. Term ownership, local-document
 * ownership, lookup directories, and primary posting references remain outside this file and are
 * supplied by the owning {@code .gdbb} layout in later G5 slices.</p>
 */
final class ResidentPersistentPositionsArtifact {

    static final int HEADER_BYTES = 128;
    static final int FOOTER_MAGIC = 0x47505346;

    private static final int PAYLOAD_BUFFER_BYTES = 8192;
    private static final int PACK7_PAYLOAD_BITS = 7;
    private static final int PACK7_PAYLOAD_MASK = 0x7f;
    private static final int PACK7_CONTINUATION_BIT = 0x80;
    private static final int PACK7_MAX_BYTES = 5;
    private static final int PACK7_FIFTH_BYTE_MAX_PAYLOAD = 0x07;

    private ResidentPersistentPositionsArtifact() {
    }

    static WriteResult writeStandalone(
            final Path directory,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPositionalRecordSource source,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(bounds, "bounds");
        final Path target = directory.resolve(ResidentPersistentFormat.positionsFileName(
                owner.barrelId(),
                owner.barrelGeneration()));
        if (!source.hasPositions() || source.positionRecordCount() == 0) {
            return WriteResult.notRequired(target);
        }
        Files.createDirectories(directory);
        final Preflight preflight = preflight(source, bounds);
        final Path temporary = directory.resolve(target.getFileName().toString() + ".standalone.tmp");
        boolean moved = false;
        try {
            final WrittenArtifact written = writeTemporary(temporary, owner, source, preflight, policy, bounds);
            validateWrittenFileLength(temporary, preflight.fileLength);
            ResidentPersistentIo.atomicMove(temporary, target, policy);
            moved = true;
            ResidentPersistentIo.forceDirectory(directory, policy);
            validateWrittenFileLength(target, preflight.fileLength);
            final Descriptor descriptor = descriptorFromWriter(target, owner, preflight, written);
            final ResidentPersistentPositionsFileReference reference =
                    new ResidentPersistentPositionsFileReference(
                            target.getFileName().toString(),
                            owner.barrelId(),
                            owner.barrelGeneration(),
                            descriptor.fileLength(),
                            descriptor.checksumCrc32c(),
                            ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID,
                            ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID,
                            ResidentPersistentFormat.G5_POSITIONS_VERSION,
                            owner.fileLength(),
                            owner.checksumCrc32c());
            return WriteResult.written(target, descriptor, reference, preflight.positionReferences);
        } finally {
            if (!moved) {
                Files.deleteIfExists(temporary);
            }
        }
    }

    static long estimatedFileLength(
            final ResidentPositionalRecordSource source,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(bounds, "bounds");
        if (!source.hasPositions() || source.positionRecordCount() == 0) {
            return 0L;
        }
        return preflight(source, bounds).fileLength;
    }

    static ResidentPersistentG5PositionReferenceSource positionReferences(
            final ResidentPositionalRecordSource source,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(bounds, "bounds");
        if (!source.hasPositions() || source.positionRecordCount() == 0) {
            return ResidentPersistentG5PositionReferenceSource.EMPTY;
        }
        return preflight(source, bounds).positionReferences;
    }

    static Descriptor read(
            final Path file,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return readValidated(file, owner, bounds, true);
    }

    static Descriptor readReferenced(
            final Path file,
            final ResidentPersistentPositionsFileReference reference,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(reference, "reference");
        if (!file.getFileName().toString().equals(reference.fileName())) {
            throw corrupt("Persistent positions artifact file name does not match the reference.");
        }
        final Descriptor descriptor = read(file, owner, bounds);
        if (descriptor.fileLength() != reference.fileLength()) {
            throw corrupt("Persistent positions artifact length does not match the reference.");
        }
        if (descriptor.checksumCrc32c() != reference.checksumCrc32c()) {
            throw corrupt("Persistent positions artifact checksum does not match the reference.");
        }
        if (reference.boundBarrelFileLength() != owner.fileLength()
                || reference.boundBarrelChecksumCrc32c() != owner.checksumCrc32c()) {
            throw corrupt("Persistent positions artifact owner-barrel binding is stale.");
        }
        return descriptor;
    }

    static Descriptor readStructuralReferenced(
            final Path file,
            final ResidentPersistentPositionsFileReference reference,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(bounds, "bounds");
        if (!file.getFileName().toString().equals(reference.fileName())) {
            throw corrupt("Persistent positions artifact file name does not match the reference.");
        }
        final ResidentPersistentPositionsFileName fileName =
                ResidentPersistentFormat.parsePositionsFileName(file.getFileName().toString());
        if (fileName.barrelId() != owner.barrelId() || fileName.barrelGeneration() != owner.barrelGeneration()) {
            throw corrupt("Persistent positions artifact file name does not match the expected owner barrel.");
        }
        if (!Files.isRegularFile(file)) {
            throw corrupt("Persistent positions artifact is missing.");
        }
        final long actualFileLength = Files.size(file);
        bounds.validatePositionsFileBytes(actualFileLength);
        if (actualFileLength != reference.fileLength()) {
            throw corrupt("Persistent positions artifact length does not match the reference.");
        }
        if (reference.boundBarrelFileLength() != owner.fileLength()
                || reference.boundBarrelChecksumCrc32c() != owner.checksumCrc32c()) {
            throw corrupt("Persistent positions artifact owner-barrel binding is stale.");
        }
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            final Header header = readHeader(channel, actualFileLength, owner, bounds);
            final long bodyChecksum = readFooterStructural(channel, header.footerOffset);
            return new Descriptor(
                    file,
                    owner.barrelId(),
                    owner.barrelGeneration(),
                    owner.fileLength(),
                    owner.checksumCrc32c(),
                    actualFileLength,
                    reference.checksumCrc32c(),
                    bodyChecksum,
                    header.recordCount,
                    header.positionValueCount,
                    header.payloadOffset,
                    header.payloadLength,
                    false);
        } catch (final IllegalArgumentException | ArithmeticException exception) {
            throw corrupt("Persistent positions artifact structural validation failed.", exception);
        }
    }

    static Descriptor readTemporary(
            final Path file,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return readValidated(file, owner, bounds, false);
    }

    private static Preflight preflight(
            final ResidentPositionalRecordSource source,
            final ResidentPersistentResourceBounds bounds) {
        final int recordCount = source.positionRecordCount();
        bounds.validatePositionRecordCount(recordCount);
        long payloadLength = 0L;
        long positionValueCount = 0L;
        final int[] recordOffsets = new int[recordCount];
        final int[] positionCounts = new int[recordCount];
        final int[] positionEncodedBytes = new int[recordCount];
        for (int recordIndex = 0; recordIndex < recordCount; recordIndex++) {
            recordOffsets[recordIndex] = Math.toIntExact(Math.addExact((long) HEADER_BYTES, payloadLength));
            final long recordStart = payloadLength;
            final int positionCount = source.positionCountAt(recordIndex);
            bounds.validatePositionsPerRecord(positionCount);
            positionCounts[recordIndex] = positionCount;
            payloadLength = Math.addExact(payloadLength, ResidentDeltaPack7CodecV0.encodedLength(positionCount));
            int previousPosition = -1;
            for (int positionIndex = 0; positionIndex < positionCount; positionIndex++) {
                final int position = source.positionAt(recordIndex, positionIndex);
                bounds.validatePositionValue(position);
                if (position <= previousPosition) {
                    throw new IllegalArgumentException("Persistent positions source records must be strictly ordered.");
                }
                final int encodedValue = positionIndex == 0 ? position : Math.subtractExact(position, previousPosition);
                payloadLength = Math.addExact(payloadLength, ResidentDeltaPack7CodecV0.encodedLength(encodedValue));
                previousPosition = position;
            }
            positionEncodedBytes[recordIndex] = Math.toIntExact(payloadLength - recordStart);
            positionValueCount = Math.addExact(positionValueCount, (long) positionCount);
            bounds.validatePositionValueCount(positionValueCount);
        }
        if (recordCount == 0 || positionValueCount == 0L || payloadLength == 0L) {
            throw new IllegalArgumentException("Persistent positions artifact requires at least one position record.");
        }
        bounds.validatePositionPayloadBytes(payloadLength);
        final long footerOffset = Math.addExact((long) HEADER_BYTES, payloadLength);
        final long fileLength = Math.addExact(footerOffset, (long) ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        bounds.validatePositionsFileBytes(fileLength);
        if (fileLength > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "Persistent positions artifact must fit Java int Pack7 offsets for G5 primary references.");
        }
        return new Preflight(
                recordCount,
                positionValueCount,
                payloadLength,
                footerOffset,
                fileLength,
                ResidentPersistentG5PositionReferenceSource.fromRecordStarts(
                        recordOffsets,
                        positionCounts,
                        positionEncodedBytes,
                        source));
    }

    private static WrittenArtifact writeTemporary(
            final Path temporary,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPositionalRecordSource source,
            final Preflight preflight,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final byte[] header = headerBytes(owner, preflight);
        final CRC32C bodyChecksum = new CRC32C();
        bodyChecksum.update(header, 0, header.length);
        final CRC32C fileChecksum = new CRC32C();
        fileChecksum.update(header, 0, header.length);
        try (FileChannel channel = FileChannel.open(
                temporary,
                StandardOpenOption.WRITE,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ResidentPersistentIo.writeFully(channel, header);
            final PayloadWriter writer = new PayloadWriter(channel, bodyChecksum, fileChecksum);
            for (int recordIndex = 0; recordIndex < preflight.recordCount; recordIndex++) {
                final int positionCount = source.positionCountAt(recordIndex);
                bounds.validatePositionsPerRecord(positionCount);
                writer.writeUnsignedInt(positionCount);
                int previousPosition = -1;
                for (int positionIndex = 0; positionIndex < positionCount; positionIndex++) {
                    final int position = source.positionAt(recordIndex, positionIndex);
                    bounds.validatePositionValue(position);
                    final int encodedValue = positionIndex == 0
                            ? position
                            : Math.subtractExact(position, previousPosition);
                    if (positionIndex > 0 && encodedValue <= 0) {
                        throw new IllegalArgumentException(
                                "Persistent positions source records must be strictly ordered.");
                    }
                    writer.writeUnsignedInt(encodedValue);
                    previousPosition = position;
                }
            }
            writer.flush();
            final long bodyChecksumValue = bodyChecksum.getValue();
            final byte[] footer = footerBytes(preflight.footerOffset, bodyChecksumValue);
            fileChecksum.update(footer, 0, footer.length);
            ResidentPersistentIo.writeFully(channel, footer);
            ResidentPersistentIo.forceFile(channel, policy);
            return new WrittenArtifact(fileChecksum.getValue(), bodyChecksumValue);
        }
    }

    private static void validateWrittenFileLength(final Path file, final long expectedLength) throws IOException {
        if (Files.size(file) != expectedLength) {
            throw corrupt("Persistent positions artifact writer produced an unexpected file length.");
        }
    }

    private static Descriptor descriptorFromWriter(
            final Path target,
            final ResidentPersistentBarrelFileReference owner,
            final Preflight preflight,
            final WrittenArtifact written) {
        return new Descriptor(
                target,
                owner.barrelId(),
                owner.barrelGeneration(),
                owner.fileLength(),
                owner.checksumCrc32c(),
                preflight.fileLength,
                written.fileChecksumCrc32c,
                written.bodyChecksumCrc32c,
                preflight.recordCount,
                preflight.positionValueCount,
                HEADER_BYTES,
                preflight.payloadLength,
                false);
    }

    private static byte[] headerBytes(final ResidentPersistentBarrelFileReference owner, final Preflight preflight) {
        final ByteBuffer header = littleEndianBuffer(HEADER_BYTES);
        header.putInt(ResidentPersistentFormat.POSITIONS_MAGIC);
        header.putInt(ResidentPersistentFormat.MAJOR_VERSION);
        header.putInt(ResidentPersistentFormat.MINOR_VERSION);
        header.putInt(ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        header.putInt(HEADER_BYTES);
        header.putInt(ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID);
        header.putInt(ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID);
        header.putInt(ResidentPersistentFormat.G5_POSITIONS_VERSION);
        header.putInt(ResidentPersistentChecksumKind.CRC32C.code());
        header.putInt(0);
        header.putLong(preflight.fileLength);
        header.putLong(owner.barrelId());
        header.putLong(owner.barrelGeneration());
        header.putLong(owner.fileLength());
        header.putLong(owner.checksumCrc32c());
        header.putLong(preflight.recordCount);
        header.putLong(preflight.positionValueCount);
        header.putLong(HEADER_BYTES);
        header.putLong(preflight.payloadLength);
        header.putLong(preflight.footerOffset);
        header.putLong(0L);
        return header.array();
    }

    private static byte[] footerBytes(final long footerOffset, final long checksum) {
        final ByteBuffer footer = littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        footer.putInt(FOOTER_MAGIC);
        footer.putInt(ResidentPersistentChecksumKind.CRC32C.code());
        footer.putLong(0L);
        footer.putLong(footerOffset);
        footer.putLong(checksum);
        return footer.array();
    }

    private static Descriptor readValidated(
            final Path file,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentResourceBounds bounds,
            final boolean validateCanonicalFileName) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(bounds, "bounds");
        if (validateCanonicalFileName) {
            final ResidentPersistentPositionsFileName fileName =
                    ResidentPersistentFormat.parsePositionsFileName(file.getFileName().toString());
            if (fileName.barrelId() != owner.barrelId() || fileName.barrelGeneration() != owner.barrelGeneration()) {
                throw corrupt("Persistent positions artifact file name does not match the expected owner barrel.");
            }
        }
        if (!Files.isRegularFile(file)) {
            throw corrupt("Persistent positions artifact is missing.");
        }
        final long actualFileLength = Files.size(file);
        bounds.validatePositionsFileBytes(actualFileLength);
        if (actualFileLength < HEADER_BYTES + ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
            throw corrupt("Persistent positions artifact is truncated.");
        }
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            final Header header = readHeader(channel, actualFileLength, owner, bounds);
            final long footerChecksum = validateFooterAndChecksum(channel, header.footerOffset);
            validatePayload(channel, header, bounds);
            final long fileChecksum = ResidentPersistentIo.crc32c(channel, 0L, actualFileLength);
            return new Descriptor(
                    file,
                    owner.barrelId(),
                    owner.barrelGeneration(),
                    owner.fileLength(),
                    owner.checksumCrc32c(),
                    actualFileLength,
                    fileChecksum,
                    footerChecksum,
                    header.recordCount,
                    header.positionValueCount,
                    header.payloadOffset,
                    header.payloadLength,
                    true);
        } catch (final IllegalArgumentException | ArithmeticException exception) {
            throw corrupt("Persistent positions artifact validation failed.", exception);
        }
    }

    private static Header readHeader(
            final FileChannel channel,
            final long actualFileLength,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final ByteBuffer header = littleEndianBuffer(HEADER_BYTES);
        readFully(channel, header, 0L, "Persistent positions artifact header is truncated.");
        if (header.getInt(0) != ResidentPersistentFormat.POSITIONS_MAGIC) {
            throw corrupt("Persistent positions artifact has an invalid magic value.");
        }
        ResidentPersistentFormat.validateVersion(header.getInt(4), header.getInt(8));
        ResidentPersistentFormat.validateByteOrderMarker(header.getInt(12));
        if (header.getInt(16) != HEADER_BYTES) {
            throw corrupt("Persistent positions artifact header length is invalid.");
        }
        if (header.getInt(20) != ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID) {
            throw corrupt("Persistent positions artifact format id is not supported.");
        }
        if (header.getInt(24) != ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID) {
            throw corrupt("Persistent positions artifact layout id is not supported.");
        }
        if (header.getInt(28) != ResidentPersistentFormat.G5_POSITIONS_VERSION) {
            throw corrupt("Persistent positions artifact version is not supported.");
        }
        ResidentPersistentFormat.validateChecksumKind(header.getInt(32));
        if (header.getInt(36) != 0) {
            throw corrupt("Persistent positions artifact header has non-zero reserved fields.");
        }
        final long fileLength = header.getLong(40);
        if (fileLength != actualFileLength) {
            throw corrupt("Persistent positions artifact file length does not match the header.");
        }
        if (header.getLong(48) != owner.barrelId() || header.getLong(56) != owner.barrelGeneration()) {
            throw corrupt("Persistent positions artifact owner does not match the expected barrel.");
        }
        if (header.getLong(64) != owner.fileLength()
                || header.getLong(72) != owner.checksumCrc32c()) {
            throw corrupt("Persistent positions artifact owner barrel metadata is stale.");
        }
        final long recordCount = header.getLong(80);
        final long positionValueCount = header.getLong(88);
        final long payloadOffset = header.getLong(96);
        final long payloadLength = header.getLong(104);
        final long footerOffset = header.getLong(112);
        if (header.getLong(120) != 0L) {
            throw corrupt("Persistent positions artifact header has non-zero reserved fields.");
        }
        bounds.validatePositionRecordCount(recordCount);
        bounds.validatePositionValueCount(positionValueCount);
        bounds.validatePositionPayloadBytes(payloadLength);
        if (recordCount == 0L || positionValueCount == 0L || payloadLength == 0L) {
            throw corrupt("Persistent positions artifact must contain at least one position record.");
        }
        if (payloadOffset != HEADER_BYTES
                || footerOffset != Math.addExact(payloadOffset, payloadLength)
                || Math.addExact(footerOffset, (long) ResidentPersistentFormat.FOOTER_LENGTH_BYTES)
                        != actualFileLength) {
            throw corrupt("Persistent positions artifact region bounds are invalid.");
        }
        return new Header(recordCount, positionValueCount, payloadOffset, payloadLength, footerOffset);
    }

    private static long validateFooterAndChecksum(final FileChannel channel, final long footerOffset)
            throws IOException {
        final ByteBuffer footer = littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        readFully(channel, footer, footerOffset, "Persistent positions artifact footer is truncated.");
        if (footer.getInt(0) != FOOTER_MAGIC) {
            throw corrupt("Persistent positions artifact footer has an invalid magic value.");
        }
        ResidentPersistentFormat.validateChecksumKind(footer.getInt(4));
        final long coverageStart = footer.getLong(8);
        final long coverageLength = footer.getLong(16);
        final long expectedChecksum = ResidentPersistentFormat.validateCrc32c(
                "positionsBodyChecksumCrc32c",
                footer.getLong(24));
        if (coverageStart != 0L || coverageLength != footerOffset) {
            throw corrupt("Persistent positions artifact checksum coverage is invalid.");
        }
        final long actualChecksum = ResidentPersistentIo.crc32c(channel, coverageStart, coverageLength);
        if (actualChecksum != expectedChecksum) {
            throw corrupt("Persistent positions artifact CRC32C checksum does not match.");
        }
        return expectedChecksum;
    }

    private static long readFooterStructural(final FileChannel channel, final long footerOffset)
            throws IOException {
        final ByteBuffer footer = littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        readFully(channel, footer, footerOffset, "Persistent positions artifact footer is truncated.");
        if (footer.getInt(0) != FOOTER_MAGIC) {
            throw corrupt("Persistent positions artifact footer has an invalid magic value.");
        }
        ResidentPersistentFormat.validateChecksumKind(footer.getInt(4));
        final long coverageStart = footer.getLong(8);
        final long coverageLength = footer.getLong(16);
        final long expectedChecksum = ResidentPersistentFormat.validateCrc32c(
                "positionsBodyChecksumCrc32c",
                footer.getLong(24));
        if (coverageStart != 0L || coverageLength != footerOffset) {
            throw corrupt("Persistent positions artifact checksum coverage is invalid.");
        }
        return expectedChecksum;
    }

    private static void validatePayload(
            final FileChannel channel,
            final Header header,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final PayloadReader reader = new PayloadReader(channel, header.payloadOffset, header.payloadLength);
        long decodedPositionValues = 0L;
        for (long recordIndex = 0L; recordIndex < header.recordCount; recordIndex++) {
            final int positionCount = reader.readUnsignedInt();
            bounds.validatePositionsPerRecord(positionCount);
            decodedPositionValues = Math.addExact(decodedPositionValues, (long) positionCount);
            bounds.validatePositionValueCount(decodedPositionValues);
            int previousPosition = reader.readUnsignedInt();
            bounds.validatePositionValue(previousPosition);
            for (int positionIndex = 1; positionIndex < positionCount; positionIndex++) {
                final int delta = reader.readUnsignedInt();
                if (delta <= 0) {
                    throw corrupt("Persistent positions artifact delta must be positive.");
                }
                final int position = Math.addExact(previousPosition, delta);
                bounds.validatePositionValue(position);
                previousPosition = position;
            }
        }
        if (decodedPositionValues != header.positionValueCount) {
            throw corrupt("Persistent positions artifact decoded value count does not match the header.");
        }
        if (reader.currentOffset() != header.footerOffset) {
            throw corrupt("Persistent positions artifact has trailing payload bytes.");
        }
    }

    static ByteBuffer littleEndianBuffer(final int bytes) {
        return ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    static void readFully(
            final FileChannel channel,
            final ByteBuffer buffer,
            final long position,
            final String truncatedMessage) throws IOException {
        int bytesRead = 0;
        while (buffer.hasRemaining()) {
            final int read = channel.read(buffer, position + bytesRead);
            if (read < 0) {
                throw corrupt(truncatedMessage);
            }
            bytesRead += read;
        }
        buffer.flip();
    }

    private static void writeFully(final FileChannel channel, final ByteBuffer buffer) throws IOException {
        while (buffer.hasRemaining()) {
            channel.write(buffer);
        }
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }

    private static CorruptBarrelException corrupt(final String message, final Throwable cause) {
        return new CorruptBarrelException(message, cause);
    }

    record WriteResult(
            boolean required,
            Path path,
            Descriptor descriptor,
            ResidentPersistentPositionsFileReference reference,
            ResidentPersistentG5PositionReferenceSource positionReferences) {

        static WriteResult notRequired(final Path path) {
            return new WriteResult(false, path, null, null, ResidentPersistentG5PositionReferenceSource.EMPTY);
        }

        static WriteResult written(
                final Path path,
                final Descriptor descriptor,
                final ResidentPersistentPositionsFileReference reference,
                final ResidentPersistentG5PositionReferenceSource positionReferences) {
            return new WriteResult(
                    true,
                    path,
                    descriptor,
                    reference,
                    Objects.requireNonNull(positionReferences, "positionReferences"));
        }
    }

    record Descriptor(
            Path file,
            long ownerBarrelId,
            long ownerBarrelGeneration,
            long boundBarrelFileLength,
            long boundBarrelChecksumCrc32c,
            long fileLength,
            long checksumCrc32c,
            long bodyChecksumCrc32c,
            long recordCount,
            long positionValueCount,
            long payloadOffset,
            long payloadLength,
            boolean verifyChecksumOnCursorOpen) {

        @SuppressWarnings("PMD.UseTryWithResources")
        ResidentPersistentPositionsCursor openCursor(final ResidentPersistentResourceBounds bounds)
                throws IOException {
            Objects.requireNonNull(bounds, "bounds");
            final FileChannel channel = FileChannel.open(this.file, StandardOpenOption.READ);
            boolean success = false;
            try {
                final long currentLength = Files.size(this.file);
                if (currentLength != this.fileLength) {
                    throw corrupt("Persistent positions artifact length changed after validation.");
                }
                if (this.verifyChecksumOnCursorOpen) {
                    final long currentChecksum = ResidentPersistentIo.crc32c(channel, 0L, currentLength);
                    if (currentChecksum != this.checksumCrc32c) {
                        throw corrupt("Persistent positions artifact checksum changed after validation.");
                    }
                }
                final ResidentPersistentPositionsCursor cursor =
                        new ResidentPersistentPositionsCursor(this, channel, bounds);
                success = true;
                return cursor;
            } finally {
                if (!success) {
                    channel.close();
                }
            }
        }

        ResidentPersistentPositionRecordCursor openRecordCursor(final ResidentPersistentResourceBounds bounds)
                throws IOException {
            return openRecordCursor(bounds, false);
        }

        ResidentPersistentPositionRecordCursor openChecksumVerifiedRecordCursor(
                final ResidentPersistentResourceBounds bounds) throws IOException {
            return openRecordCursor(bounds, true);
        }

        @SuppressWarnings("PMD.UseTryWithResources")
        private ResidentPersistentPositionRecordCursor openRecordCursor(
                final ResidentPersistentResourceBounds bounds,
                final boolean forceChecksum) throws IOException {
            Objects.requireNonNull(bounds, "bounds");
            final FileChannel channel = FileChannel.open(this.file, StandardOpenOption.READ);
            boolean success = false;
            try {
                verifyCurrentFileState(channel, forceChecksum);
                final ResidentPersistentPositionRecordCursor cursor =
                        new ResidentPersistentPositionRecordCursor(this, channel, bounds);
                success = true;
                return cursor;
            } finally {
                if (!success) {
                    channel.close();
                }
            }
        }

        ResidentExternalPositionRecordReader openRandomAccessReader(final ResidentPersistentResourceBounds bounds)
                throws IOException {
            return openRandomAccessReader(bounds, false);
        }

        ResidentExternalPositionRecordReader openChecksumVerifiedRandomAccessReader(
                final ResidentPersistentResourceBounds bounds) throws IOException {
            return openRandomAccessReader(bounds, true);
        }

        @SuppressWarnings("PMD.UseTryWithResources")
        private ResidentExternalPositionRecordReader openRandomAccessReader(
                final ResidentPersistentResourceBounds bounds,
                final boolean forceChecksum) throws IOException {
            Objects.requireNonNull(bounds, "bounds");
            final FileChannel channel = FileChannel.open(this.file, StandardOpenOption.READ);
            boolean success = false;
            try {
                verifyCurrentFileState(channel, forceChecksum);
                final RandomAccessPositionRecordReader reader =
                        new RandomAccessPositionRecordReader(this, channel, bounds);
                success = true;
                return reader;
            } finally {
                if (!success) {
                    channel.close();
                }
            }
        }

        private void verifyCurrentFileState(final FileChannel channel, final boolean forceChecksum)
                throws IOException {
            final long currentLength = Files.size(this.file);
            if (currentLength != this.fileLength) {
                throw corrupt("Persistent positions artifact length changed after validation.");
            }
            if (forceChecksum || this.verifyChecksumOnCursorOpen) {
                final long currentChecksum = ResidentPersistentIo.crc32c(channel, 0L, currentLength);
                if (currentChecksum != this.checksumCrc32c) {
                    throw corrupt("Persistent positions artifact checksum changed after validation.");
                }
            }
        }
    }

    static final class ResidentPersistentPositionsCursor implements AutoCloseable {

        private final Descriptor descriptor;
        private final FileChannel channel;
        private final ResidentPersistentResourceBounds bounds;
        private final PayloadReader reader;
        private long nextRecordIndex;

        private ResidentPersistentPositionsCursor(
                final Descriptor descriptor,
                final FileChannel channel,
                final ResidentPersistentResourceBounds bounds) {
            this.descriptor = descriptor;
            this.channel = channel;
            this.bounds = bounds;
            this.reader = new PayloadReader(channel, descriptor.payloadOffset(), descriptor.payloadLength());
        }

        int next(final int[] destination) throws IOException {
            Objects.requireNonNull(destination, "destination");
            this.bounds.validatePositionDecodeBufferValues(destination.length);
            if (this.nextRecordIndex >= this.descriptor.recordCount()) {
                return -1;
            }
            final int positionCount = this.reader.readUnsignedInt();
            this.bounds.validatePositionsPerRecord(positionCount);
            if (destination.length < positionCount) {
                throw new IllegalArgumentException("Position decode destination is too small for the next record.");
            }
            int previousPosition = this.reader.readUnsignedInt();
            this.bounds.validatePositionValue(previousPosition);
            destination[0] = previousPosition;
            for (int positionIndex = 1; positionIndex < positionCount; positionIndex++) {
                final int delta = this.reader.readUnsignedInt();
                if (delta <= 0) {
                    throw corrupt("Persistent positions artifact delta must be positive.");
                }
                final int position = Math.addExact(previousPosition, delta);
                this.bounds.validatePositionValue(position);
                destination[positionIndex] = position;
                previousPosition = position;
            }
            this.nextRecordIndex++;
            return positionCount;
        }

        long nextRecordIndex() {
            return this.nextRecordIndex;
        }

        @Override
        public void close() throws IOException {
            this.channel.close();
        }
    }

    static final class ResidentPersistentPositionRecordCursor implements AutoCloseable {

        private final Descriptor descriptor;
        private final FileChannel channel;
        private final ResidentPersistentResourceBounds bounds;
        private final PayloadReader reader;
        private long nextRecordIndex;
        private long currentRecordStartOffset = -1L;
        private int currentPositionCount = -1;

        private ResidentPersistentPositionRecordCursor(
                final Descriptor descriptor,
                final FileChannel channel,
                final ResidentPersistentResourceBounds bounds) {
            this.descriptor = descriptor;
            this.channel = channel;
            this.bounds = bounds;
            this.reader = new PayloadReader(channel, descriptor.payloadOffset(), descriptor.payloadLength());
        }

        boolean next() throws IOException {
            if (this.nextRecordIndex >= this.descriptor.recordCount()) {
                this.currentRecordStartOffset = -1L;
                this.currentPositionCount = -1;
                return false;
            }
            this.currentRecordStartOffset = this.reader.currentOffset();
            final int positionCount = this.reader.readUnsignedInt();
            this.bounds.validatePositionsPerRecord(positionCount);
            int previousPosition = this.reader.readUnsignedInt();
            this.bounds.validatePositionValue(previousPosition);
            for (int positionIndex = 1; positionIndex < positionCount; positionIndex++) {
                final int delta = this.reader.readUnsignedInt();
                if (delta <= 0) {
                    throw corrupt("Persistent positions artifact delta must be positive.");
                }
                final int position = Math.addExact(previousPosition, delta);
                this.bounds.validatePositionValue(position);
                previousPosition = position;
            }
            this.currentPositionCount = positionCount;
            this.nextRecordIndex++;
            return true;
        }

        long currentRecordStartOffset() {
            return this.currentRecordStartOffset;
        }

        int currentPositionCount() {
            return this.currentPositionCount;
        }

        long nextRecordIndex() {
            return this.nextRecordIndex;
        }

        @Override
        public void close() throws IOException {
            this.channel.close();
        }
    }

    private static final class RandomAccessPositionRecordReader implements ResidentExternalPositionRecordReader {

        private final Descriptor descriptor;
        private final FileChannel channel;
        private final ResidentPersistentResourceBounds bounds;
        private final RandomPayloadReader reader;

        private RandomAccessPositionRecordReader(
                final Descriptor descriptor,
                final FileChannel channel,
                final ResidentPersistentResourceBounds bounds) {
            this.descriptor = descriptor;
            this.channel = channel;
            this.bounds = bounds;
            this.reader = new RandomPayloadReader(channel);
        }

        @Override
        public ResidentPositionWindowCursor openWindowCursor() {
            return new RandomAccessPositionWindowCursor(this.descriptor, this.channel, this.bounds);
        }

        @Override
        public int readPositions(
                final int positionRecordOffset,
                final int expectedPositionCount,
                final int[] destination) {
            return readPositionsInternal(positionRecordOffset, expectedPositionCount, destination);
        }

        @Override
        public int readPositions(
                final ResidentTrustedPositionReference reference,
                final int[] destination) {
            Objects.requireNonNull(reference, "reference");
            return readPositionsInternal(
                    reference.positionRecordOffset(),
                    reference.expectedPositionCount(),
                    destination);
        }

        private int readPositionsInternal(
                final int positionRecordOffset,
                final int expectedPositionCount,
                final int[] destination) {
            Objects.requireNonNull(destination, "destination");
            this.bounds.validatePositionDecodeBufferValues(destination.length);
            this.bounds.validatePositionsPerRecord(expectedPositionCount);
            final long payloadEnd = Math.addExact(this.descriptor.payloadOffset(), this.descriptor.payloadLength());
            if ((long) positionRecordOffset < this.descriptor.payloadOffset()
                    || (long) positionRecordOffset >= payloadEnd) {
                throw corrupt("Persistent positions artifact record offset is outside the payload.");
            }
            try {
                this.reader.reset(positionRecordOffset, payloadEnd);
                final int positionCount = this.reader.readUnsignedInt();
                this.bounds.validatePositionsPerRecord(positionCount);
                if (positionCount != expectedPositionCount) {
                    throw corrupt("Persistent positions artifact record count does not match the posting value.");
                }
                if (destination.length < positionCount) {
                    throw new IllegalArgumentException("Position decode destination is too small for the record.");
                }
                int previousPosition = this.reader.readUnsignedInt();
                this.bounds.validatePositionValue(previousPosition);
                destination[0] = previousPosition;
                for (int positionIndex = 1; positionIndex < positionCount; positionIndex++) {
                    final int delta = this.reader.readUnsignedInt();
                    if (delta <= 0) {
                        throw corrupt("Persistent positions artifact delta must be positive.");
                    }
                    final int position = Math.addExact(previousPosition, delta);
                    this.bounds.validatePositionValue(position);
                    destination[positionIndex] = position;
                    previousPosition = position;
                }
                return positionCount;
            } catch (final IOException | ArithmeticException exception) {
                throw corrupt("Persistent positions artifact record access failed.", exception);
            }
        }

        @Override
        public void close() {
            try {
                this.channel.close();
            } catch (final IOException exception) {
                throw corrupt("Persistent positions artifact reader close failed.", exception);
            }
        }
    }

    private static final class RandomAccessPositionWindowCursor implements ResidentPositionWindowCursor {

        private final Descriptor descriptor;
        private final ResidentPersistentResourceBounds bounds;
        private final RandomPayloadReader reader;
        private int shift;
        private int totalPositionCount;
        private int remainingPositionCount;
        private int decodedPositionCount;
        private int previousPosition;
        private boolean reset;

        private RandomAccessPositionWindowCursor(
                final Descriptor descriptor,
                final FileChannel channel,
                final ResidentPersistentResourceBounds bounds) {
            this.descriptor = descriptor;
            this.bounds = bounds;
            this.reader = new RandomPayloadReader(channel);
        }

        @Override
        public void reset(final ResidentTrustedPositionReference reference, final int positionShift) {
            Objects.requireNonNull(reference, "reference");
            final int positionRecordOffset = reference.positionRecordOffset();
            final int expectedPositionCount = reference.expectedPositionCount();
            this.bounds.validatePositionsPerRecord(expectedPositionCount);
            final long payloadEnd = Math.addExact(this.descriptor.payloadOffset(), this.descriptor.payloadLength());
            if ((long) positionRecordOffset < this.descriptor.payloadOffset()
                    || (long) positionRecordOffset >= payloadEnd) {
                throw corrupt("Persistent positions artifact record offset is outside the payload.");
            }
            try {
                this.reader.reset(positionRecordOffset, payloadEnd);
                final int positionCount = this.reader.readUnsignedInt();
                this.bounds.validatePositionsPerRecord(positionCount);
                if (positionCount != expectedPositionCount) {
                    throw corrupt("Persistent positions artifact record count does not match the posting value.");
                }
                this.shift = positionShift;
                this.totalPositionCount = positionCount;
                this.remainingPositionCount = positionCount;
                this.decodedPositionCount = 0;
                this.previousPosition = -1;
                this.reset = true;
            } catch (final IOException | ArithmeticException exception) {
                throw corrupt("Persistent positions artifact window reset failed.", exception);
            }
        }

        @Override
        public int fillNext(final ResidentPositionWindow window) {
            Objects.requireNonNull(window, "window");
            ensureReset();
            return fillWindow(window, false, 0);
        }

        @Override
        public int advanceTo(final int transformedTarget, final ResidentPositionWindow window) {
            Objects.requireNonNull(window, "window");
            ensureReset();
            return fillWindow(window, true, transformedTarget);
        }

        private int fillWindow(
                final ResidentPositionWindow window,
                final boolean advance,
                final int transformedTarget) {
            validateWindow(window);
            if (this.remainingPositionCount == 0) {
                window.replaceState(0, this.shift, this.totalPositionCount, this.decodedPositionCount, true);
                return 0;
            }
            try {
                final int[] positions = window.positions();
                int filled = 0;
                if (advance) {
                    while (this.remainingPositionCount > 0) {
                        final int candidate = readNextPosition();
                        final long transformed = (long) candidate + (long) this.shift;
                        if (transformed >= (long) transformedTarget) {
                            positions[filled] = candidate;
                            filled++;
                            break;
                        }
                    }
                }
                while (filled < positions.length && this.remainingPositionCount > 0) {
                    positions[filled] = readNextPosition();
                    filled++;
                }
                window.replaceState(
                        filled,
                        this.shift,
                        this.totalPositionCount,
                        this.decodedPositionCount,
                        this.remainingPositionCount == 0);
                return filled;
            } catch (final CorruptBarrelException exception) {
                window.replaceState(0, this.shift, this.totalPositionCount, this.decodedPositionCount, true);
                throw exception;
            } catch (final IOException | ArithmeticException exception) {
                window.replaceState(0, this.shift, this.totalPositionCount, this.decodedPositionCount, true);
                throw corrupt("Persistent positions artifact window access failed.", exception);
            }
        }

        private int readNextPosition() throws IOException {
            if (this.remainingPositionCount <= 0) {
                throw corrupt("Persistent positions artifact record has no remaining positions.");
            }
            final int position;
            if (this.decodedPositionCount == 0) {
                position = this.reader.readUnsignedInt();
            } else {
                final int delta = this.reader.readUnsignedInt();
                if (delta <= 0) {
                    throw corrupt("Persistent positions artifact delta must be positive.");
                }
                position = Math.addExact(this.previousPosition, delta);
            }
            this.bounds.validatePositionValue(position);
            this.previousPosition = position;
            this.remainingPositionCount--;
            this.decodedPositionCount++;
            return position;
        }

        private void validateWindow(final ResidentPositionWindow window) {
            final int capacity = window.positions().length;
            if (capacity <= 0) {
                throw new IllegalArgumentException("Position window buffer must have positive length.");
            }
            this.bounds.validatePositionDecodeBufferValues(capacity);
        }

        private void ensureReset() {
            if (!this.reset) {
                throw new IllegalStateException("Position window cursor has not been reset.");
            }
        }
    }

    private record Header(
            long recordCount,
            long positionValueCount,
            long payloadOffset,
            long payloadLength,
            long footerOffset) {
    }

    private record Preflight(
            int recordCount,
            long positionValueCount,
            long payloadLength,
            long footerOffset,
            long fileLength,
            ResidentPersistentG5PositionReferenceSource positionReferences) {
    }

    private record WrittenArtifact(
            long fileChecksumCrc32c,
            long bodyChecksumCrc32c) {
    }

    private static final class PayloadWriter {

        private final FileChannel channel;
        private final CRC32C bodyChecksum;
        private final CRC32C fileChecksum;
        private final ByteBuffer buffer;

        private PayloadWriter(
                final FileChannel channel,
                final CRC32C bodyChecksum,
                final CRC32C fileChecksum) {
            this.channel = channel;
            this.bodyChecksum = bodyChecksum;
            this.fileChecksum = fileChecksum;
            this.buffer = ByteBuffer.allocate(PAYLOAD_BUFFER_BYTES);
        }

        void writeUnsignedInt(final int value) throws IOException {
            if (value < 0) {
                throw new IllegalArgumentException("Pack7 value must be non-negative: " + value);
            }
            int remaining = value;
            while ((remaining & ~PACK7_PAYLOAD_MASK) != 0) {
                writeByte((remaining & PACK7_PAYLOAD_MASK) | PACK7_CONTINUATION_BIT);
                remaining >>>= PACK7_PAYLOAD_BITS;
            }
            writeByte(remaining);
        }

        void flush() throws IOException {
            this.buffer.flip();
            this.bodyChecksum.update(this.buffer.asReadOnlyBuffer());
            this.fileChecksum.update(this.buffer.asReadOnlyBuffer());
            writeFully(this.channel, this.buffer);
            this.buffer.clear();
        }

        private void writeByte(final int value) throws IOException {
            if (!this.buffer.hasRemaining()) {
                flush();
            }
            this.buffer.put((byte) value);
        }
    }

    private static final class PayloadReader {

        private final FileChannel channel;
        private final long endOffset;
        private final ByteBuffer buffer;
        private long nextChannelOffset;

        private PayloadReader(final FileChannel channel, final long payloadOffset, final long payloadLength) {
            this.channel = channel;
            this.endOffset = Math.addExact(payloadOffset, payloadLength);
            this.buffer = ByteBuffer.allocate(PAYLOAD_BUFFER_BYTES);
            this.buffer.limit(0);
            this.nextChannelOffset = payloadOffset;
        }

        int readUnsignedInt() throws IOException {
            int shift = 0;
            int value = 0;
            int bytesRead = 0;
            while (true) {
                final int current = readByte();
                final int payload = current & PACK7_PAYLOAD_MASK;
                if (bytesRead == PACK7_MAX_BYTES - 1) {
                    if ((current & PACK7_CONTINUATION_BIT) != 0) {
                        throw corrupt("Pack7 value exceeds the Java int range.");
                    }
                    if (payload > PACK7_FIFTH_BYTE_MAX_PAYLOAD) {
                        throw corrupt("Pack7 value exceeds Integer.MAX_VALUE.");
                    }
                }
                value |= payload << shift;
                bytesRead++;
                if ((current & PACK7_CONTINUATION_BIT) == 0) {
                    if (bytesRead != ResidentDeltaPack7CodecV0.encodedLength(value)) {
                        throw corrupt("Pack7 value is not encoded in canonical shortest form.");
                    }
                    return value;
                }
                if (bytesRead == PACK7_MAX_BYTES) {
                    throw corrupt("Pack7 value exceeds the Java int range.");
                }
                shift += PACK7_PAYLOAD_BITS;
            }
        }

        long currentOffset() {
            return this.nextChannelOffset - (long) this.buffer.remaining();
        }

        private int readByte() throws IOException {
            if (!this.buffer.hasRemaining()) {
                fill();
            }
            return this.buffer.get() & 0xff;
        }

        private void fill() throws IOException {
            if (this.nextChannelOffset >= this.endOffset) {
                throw corrupt("Pack7 value is truncated or unterminated.");
            }
            this.buffer.clear();
            final long remaining = this.endOffset - this.nextChannelOffset;
            if (remaining < this.buffer.capacity()) {
                this.buffer.limit((int) remaining);
            }
            final int read = this.channel.read(this.buffer, this.nextChannelOffset);
            if (read < 0) {
                throw corrupt("Persistent positions artifact payload is truncated.");
            }
            if (read == 0) {
                throw corrupt("Persistent positions artifact payload could not be read.");
            }
            this.nextChannelOffset += read;
            this.buffer.flip();
        }
    }

    private static final class RandomPayloadReader {

        private final FileChannel channel;
        private final ByteBuffer buffer;
        private long endOffset;
        private long nextChannelOffset;

        private RandomPayloadReader(final FileChannel channel) {
            this.channel = channel;
            this.buffer = ByteBuffer.allocate(PAYLOAD_BUFFER_BYTES);
            this.buffer.limit(0);
        }

        private void reset(final long payloadOffset, final long payloadEnd) {
            if (payloadOffset < 0L || payloadEnd < payloadOffset) {
                throw corrupt("Persistent positions artifact random payload bounds are invalid.");
            }
            final long bufferStart = this.nextChannelOffset - this.buffer.limit();
            if (this.endOffset == payloadEnd && payloadOffset >= bufferStart && payloadOffset < this.nextChannelOffset) {
                this.buffer.position(Math.toIntExact(payloadOffset - bufferStart));
                return;
            }
            this.endOffset = payloadEnd;
            this.nextChannelOffset = payloadOffset;
            this.buffer.clear();
            this.buffer.limit(0);
        }

        private int readUnsignedInt() throws IOException {
            int shift = 0;
            int value = 0;
            int bytesRead = 0;
            while (true) {
                final int current = readByte();
                final int payload = current & PACK7_PAYLOAD_MASK;
                if (bytesRead == PACK7_MAX_BYTES - 1) {
                    if ((current & PACK7_CONTINUATION_BIT) != 0) {
                        throw corrupt("Pack7 value exceeds the Java int range.");
                    }
                    if (payload > PACK7_FIFTH_BYTE_MAX_PAYLOAD) {
                        throw corrupt("Pack7 value exceeds Integer.MAX_VALUE.");
                    }
                }
                value |= payload << shift;
                bytesRead++;
                if ((current & PACK7_CONTINUATION_BIT) == 0) {
                    if (bytesRead != ResidentDeltaPack7CodecV0.encodedLength(value)) {
                        throw corrupt("Pack7 value is not encoded in canonical shortest form.");
                    }
                    return value;
                }
                if (bytesRead == PACK7_MAX_BYTES) {
                    throw corrupt("Pack7 value exceeds the Java int range.");
                }
                shift += PACK7_PAYLOAD_BITS;
            }
        }

        private int readByte() throws IOException {
            if (!this.buffer.hasRemaining()) {
                fill();
            }
            return this.buffer.get() & 0xff;
        }

        private void fill() throws IOException {
            if (this.nextChannelOffset >= this.endOffset) {
                throw corrupt("Pack7 value is truncated or unterminated.");
            }
            this.buffer.clear();
            final long remaining = this.endOffset - this.nextChannelOffset;
            if (remaining < this.buffer.capacity()) {
                this.buffer.limit((int) remaining);
            }
            int read = 0;
            try {
                read = this.channel.read(this.buffer, this.nextChannelOffset);
            } finally {
                this.buffer.flip().limit(Math.max(0, read));
            }
            if (read < 0) {
                throw corrupt("Persistent positions artifact payload is truncated.");
            }
            if (read == 0) {
                throw corrupt("Persistent positions artifact payload could not be read.");
            }
            this.nextChannelOffset += read;
        }
    }
}
