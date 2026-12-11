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
import org.egothor.kernel.resident.internal.posting.ResidentDeltaPack7CodecV0;

/**
 * Reads and validates persistent live-doc files for reopen and publication checks.
 * <p>
 * Header, footer, and payload checks validate structure, bounds, and checksums before returning an
 * immutable live-doc file descriptor and representation-specific payload.
 * </p>
 */
final class ResidentPersistentLiveDocsReader {

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPersistentLiveDocsReader() {
    }

    static ResidentPersistentLiveDocsFile read(final Path file) throws IOException {
        return read(file, ResidentPersistentResourceBounds.unboundedInternal());
    }

    static ResidentPersistentLiveDocsFile read(
            final Path file,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final ResidentPersistentLiveDocsFileName fileName =
                ResidentPersistentFormat.parseLiveDocsFileName(file.getFileName().toString());
        return readValidated(file, fileName.manifestGeneration(), fileName.barrelId(), null, bounds);
    }

    static ResidentPersistentLiveDocsFile read(
            final Path file,
            final ResidentPersistentLiveDocsFileReference expectedReference,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final ResidentPersistentLiveDocsFileName fileName =
                ResidentPersistentFormat.parseLiveDocsFileName(file.getFileName().toString());
        if (!fileName.fileName().equals(expectedReference.fileName())) {
            throw new CorruptBarrelException("LiveDocs file path does not match manifest reference.");
        }
        return readValidated(
                file,
                expectedReference.manifestGeneration(),
                expectedReference.barrelId(),
                expectedReference,
                bounds);
    }

    static ResidentPersistentLiveDocsFile readTemporary(
            final Path file,
            final long expectedManifestGeneration,
            final long expectedBarrelId) throws IOException {
        return readTemporary(
                file,
                expectedManifestGeneration,
                expectedBarrelId,
                ResidentPersistentResourceBounds.unboundedInternal());
    }

    static ResidentPersistentLiveDocsFile readTemporary(
            final Path file,
            final long expectedManifestGeneration,
            final long expectedBarrelId,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return readValidated(file, expectedManifestGeneration, expectedBarrelId, null, bounds);
    }

    private static ResidentPersistentLiveDocsFile readValidated(
            final Path file,
            final long expectedManifestGeneration,
            final long expectedBarrelId,
            final ResidentPersistentLiveDocsFileReference expectedReference,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        try {
            if (!Files.isRegularFile(file)) {
                throw corrupt("Persistent liveDocs reference points to a missing liveDocs file.");
            }
            final long actualFileLength = Files.size(file);
            bounds.validateLiveDocsBytes(actualFileLength);
            if (expectedReference != null && actualFileLength != expectedReference.fileLength()) {
                throw corrupt("Persistent liveDocs file length does not match manifest reference.");
            }
            try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
                final long fileChecksum = ResidentPersistentIo.crc32c(channel, 0L, actualFileLength);
                if (expectedReference != null && fileChecksum != expectedReference.checksumCrc32c()) {
                    throw corrupt("Persistent liveDocs file checksum does not match manifest reference.");
                }
                final Header header = readHeader(channel, actualFileLength, bounds);
                if (header.manifestGeneration != expectedManifestGeneration || header.barrelId != expectedBarrelId) {
                    throw corrupt("LiveDocs file name does not match header identity.");
                }
                validateFooterAndChecksum(channel, header.fileLength, header.footerOffset());
                final ResidentPersistentLiveDocs liveDocs = readLiveDocs(channel, header, bounds);
                final String referenceFileName;
                if (expectedReference == null) {
                    referenceFileName = ResidentPersistentFormat.liveDocsFileName(
                            header.manifestGeneration,
                            header.barrelId);
                } else {
                    referenceFileName = expectedReference.fileName();
                }
                final ResidentPersistentLiveDocsFileReference actualReference =
                        new ResidentPersistentLiveDocsFileReference(
                                referenceFileName,
                                header.manifestGeneration,
                                header.barrelId,
                                liveDocs.maxDoc(),
                                liveDocs.liveCount(),
                                liveDocs.deletedCount(),
                                actualFileLength,
                                fileChecksum);
                if (expectedReference != null && !actualReference.equals(expectedReference)) {
                    throw corrupt("Persistent liveDocs header metadata does not match manifest reference.");
                }
                return new ResidentPersistentLiveDocsFile(
                        header.manifestGeneration,
                        header.barrelId,
                        liveDocs,
                        actualFileLength,
                        fileChecksum,
                        actualReference);
            }
        } catch (final IllegalArgumentException | ArithmeticException exception) {
            throw new CorruptBarrelException("Persistent liveDocs validation failed.", exception);
        }
    }

    private static Header readHeader(
            final FileChannel channel,
            final long actualFileLength,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        if (actualFileLength < ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES
                + ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
            throw corrupt("Persistent liveDocs file is truncated before the required header and footer.");
        }
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(
                ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES);
        ResidentPersistentIo.readFully(channel, buffer, 0L);
        if (buffer.getInt(0) != ResidentPersistentFormat.LIVE_DOCS_MAGIC) {
            throw corrupt("Persistent liveDocs file has an invalid magic value.");
        }
        validateLiveDocsVersion(buffer.getInt(4), buffer.getInt(8));
        ResidentPersistentFormat.validateByteOrderMarker(buffer.getInt(12));
        if (buffer.getInt(16) != ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES) {
            throw corrupt("Persistent liveDocs header length is invalid.");
        }
        if (buffer.getInt(20) != ResidentPersistentLiveDocsWriter.LIVE_DOCS_FLAGS) {
            throw corrupt("Persistent liveDocs flags are not supported.");
        }
        ResidentPersistentFormat.validateChecksumKind(buffer.getInt(24));
        final ResidentPersistentLiveDocsRepresentation representation =
                ResidentPersistentLiveDocsRepresentation.fromCode(buffer.getInt(28));
        final long fileLength = buffer.getLong(32);
        if (fileLength != actualFileLength) {
            throw corrupt("Persistent liveDocs file length does not match the header.");
        }
        final long manifestGeneration = ResidentPersistentFormat.validateNonNegativeId(
                "manifestGeneration",
                buffer.getLong(40));
        final long barrelId = ResidentPersistentFormat.validateNonNegativeId("barrelId", buffer.getLong(48));
        final int maxDoc = ResidentPersistentFormat.validateDocumentCount("maxDoc", buffer.getInt(56));
        final int liveCount = ResidentPersistentFormat.validateDocumentCount("liveCount", buffer.getInt(60));
        final int deletedCount = ResidentPersistentFormat.validateDocumentCount("deletedCount", buffer.getInt(64));
        if (liveCount + deletedCount != maxDoc) {
            throw corrupt("Persistent liveDocs liveCount and deletedCount do not sum to maxDoc.");
        }
        final int payloadLength = validateNonNegativeInt("payloadLength", buffer.getInt(68));
        bounds.validateLiveDocsBytes(Math.addExact(
                Math.addExact((long) ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES, (long) payloadLength),
                (long) ResidentPersistentFormat.FOOTER_LENGTH_BYTES));
        validateReservedZero(buffer, 72, ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES);
        return new Header(
                fileLength,
                manifestGeneration,
                barrelId,
                maxDoc,
                liveCount,
                deletedCount,
                representation,
                payloadLength);
    }

    private static ResidentPersistentLiveDocs readLiveDocs(
            final FileChannel channel,
            final Header header,
            final ResidentPersistentResourceBounds bounds)
            throws IOException {
        if (header.representation == ResidentPersistentLiveDocsRepresentation.ALL_LIVE) {
            if (header.payloadLength != 0 || header.liveCount != header.maxDoc || header.deletedCount != 0) {
                throw corrupt("Persistent all-live liveDocs metadata is inconsistent.");
            }
            return ResidentPersistentLiveDocs.allLive(header.maxDoc);
        }
        if (header.representation == ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7) {
            return readDeletedDocIdListPack7(channel, header, bounds);
        }
        return readBitset(channel, header, bounds);
    }

    private static ResidentPersistentLiveDocs readDeletedDocIdListPack7(
            final FileChannel channel,
            final Header header,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        if (header.deletedCount <= 0 || header.liveCount + header.deletedCount != header.maxDoc) {
            throw corrupt("Persistent deleted-list liveDocs metadata is inconsistent.");
        }
        bounds.validateLiveDocsDecodedListRuntimeBytes(header.deletedCount);
        bounds.validateLiveDocsScratchBytes(header.payloadLength);
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(header.payloadLength);
        ResidentPersistentIo.readFully(channel, buffer, ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES);
        final byte[] payload = buffer.array();
        final int[] deletedDocIds = new int[header.deletedCount];
        int position = 0;
        int previous = -1;
        for (int index = 0; index < deletedDocIds.length; index++) {
            final long decoded = ResidentDeltaPack7CodecV0.readUnsignedInt(payload, position, payload.length);
            final int delta = ResidentDeltaPack7CodecV0.decodedValue(decoded);
            if (delta <= 0) {
                throw corrupt("Persistent deleted-list liveDocs delta must be positive.");
            }
            final int deletedDocId = Math.addExact(previous, delta);
            if (deletedDocId < 0 || deletedDocId >= header.maxDoc || deletedDocId <= previous) {
                throw corrupt("Persistent deleted-list liveDocs localDocId is invalid.");
            }
            deletedDocIds[index] = deletedDocId;
            previous = deletedDocId;
            position = ResidentDeltaPack7CodecV0.nextOffset(decoded);
        }
        if (position != payload.length) {
            throw corrupt("Persistent deleted-list liveDocs payload contains trailing bytes.");
        }
        final ResidentPersistentLiveDocs liveDocs =
                ResidentPersistentLiveDocs.deletedDocIdList(header.maxDoc, deletedDocIds);
        if (liveDocs.liveCount() != header.liveCount || liveDocs.deletedCount() != header.deletedCount) {
            throw corrupt("Persistent deleted-list liveDocs count metadata does not match payload cardinality.");
        }
        return liveDocs;
    }

    private static ResidentPersistentLiveDocs readBitset(
            final FileChannel channel,
            final Header header,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final long expectedBitsetLength = Math.multiplyExact(
                (long) ResidentPersistentLiveDocs.wordCount(header.maxDoc),
                (long) Long.BYTES);
        if (header.payloadLength != expectedBitsetLength) {
            throw corrupt("Persistent bitset liveDocs payload length does not match maxDoc.");
        }
        bounds.validateLiveDocsBitsetRuntimeBytes(header.maxDoc);
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(header.payloadLength);
        ResidentPersistentIo.readFully(channel, buffer, ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES);
        final long[] words = new long[header.payloadLength / Long.BYTES];
        for (int index = 0; index < words.length; index++) {
            words[index] = buffer.getLong();
        }
        final ResidentPersistentLiveDocs liveDocs = ResidentPersistentLiveDocs.bitSet(header.maxDoc, words);
        if (liveDocs.liveCount() != header.liveCount || liveDocs.deletedCount() != header.deletedCount) {
            throw corrupt("Persistent bitset liveDocs count metadata does not match bitset cardinality.");
        }
        return liveDocs;
    }

    private static void validateLiveDocsVersion(final int majorVersion, final int minorVersion) {
        if (majorVersion != ResidentPersistentLiveDocsWriter.LIVE_DOCS_MAJOR_VERSION
                || minorVersion < 0
                || minorVersion > ResidentPersistentLiveDocsWriter.LIVE_DOCS_MAX_MINOR_VERSION) {
            throw corrupt("Persistent liveDocs format version is not supported: "
                    + majorVersion
                    + "."
                    + minorVersion);
        }
    }

    private static void validateFooterAndChecksum(
            final FileChannel channel,
            final long fileLength,
            final long footerOffset) throws IOException {
        final ByteBuffer footer = ResidentPersistentIo.littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        ResidentPersistentIo.readFully(channel, footer, footerOffset);
        if (footer.getInt(0) != ResidentPersistentLiveDocsWriter.LIVE_DOCS_FOOTER_MAGIC) {
            throw corrupt("Persistent liveDocs footer has an invalid magic value.");
        }
        ResidentPersistentFormat.validateChecksumKind(footer.getInt(4));
        final long coverageStart = footer.getLong(8);
        final long coverageLength = footer.getLong(16);
        final long expectedChecksum = ResidentPersistentFormat.validateCrc32c("liveDocsChecksumCrc32c",
                footer.getLong(24));
        if (coverageStart != 0L || coverageLength != footerOffset
                || footerOffset != fileLength - ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
            throw corrupt("Persistent liveDocs footer checksum coverage is invalid.");
        }
        final long actualChecksum = ResidentPersistentIo.crc32c(channel, coverageStart, coverageLength);
        if (actualChecksum != expectedChecksum) {
            throw corrupt("Persistent liveDocs CRC32C checksum does not match.");
        }
    }

    private static int validateNonNegativeInt(final String name, final int value) {
        if (value < 0) {
            throw corrupt(name + " must be non-negative: " + value);
        }
        return value;
    }

    private static void validateReservedZero(final ByteBuffer buffer, final int start, final int end) {
        for (int index = start; index < end; index++) {
            if (buffer.get(index) != 0) {
                throw corrupt("Persistent liveDocs header has non-zero reserved bytes.");
            }
        }
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }

    /**
     * Parsed live-doc header persisted on disk and validated when reopening.
     *
     * @param fileLength full live-doc file length in bytes
     * @param manifestGeneration generation of owning manifest
     * @param barrelId source barrel identifier
     * @param maxDoc live-doc maxDoc
     * @param liveCount number of live documents
     * @param deletedCount number of deleted documents
     * @param representation on-disk representation tag
     * @param payloadLength bytes in live-doc payload section
     */
    private record Header(
            long fileLength,
            long manifestGeneration,
            long barrelId,
            int maxDoc,
            int liveCount,
            int deletedCount,
            ResidentPersistentLiveDocsRepresentation representation,
            int payloadLength) {

        long footerOffset() {
            return Math.addExact(ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES, (long) this.payloadLength);
        }
    }
}
