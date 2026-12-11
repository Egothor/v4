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
import org.egothor.kernel.resident.internal.posting.ResidentDeltaPack7CodecV0;

/**
 * Encodes and publishes live-doc snapshots for a generation/barrel pair.
 * <p>
 * The writer supports all-live, deleted-list, and bitset representations, computes checksums and
 * trailers, and performs safe publication through temporary files and validation.
 * </p>
 */
final class ResidentPersistentLiveDocsWriter {

    static final int LIVE_DOCS_FLAGS = 0;
    static final int LIVE_DOCS_FOOTER_MAGIC = 0x474C4654;
    static final int LIVE_DOCS_MAJOR_VERSION = 2;
    static final int LIVE_DOCS_MINOR_VERSION = 0;
    static final int LIVE_DOCS_MAX_MINOR_VERSION = 0;
    static final int REPRESENTATION_ALL_LIVE = ResidentPersistentLiveDocsRepresentation.ALL_LIVE.code();
    static final int REPRESENTATION_DELETED_DOCID_LIST_PACK7 =
            ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7.code();
    static final int REPRESENTATION_BITSET = ResidentPersistentLiveDocsRepresentation.LIVE_BITSET.code();

    private static final int HEADER_MAGIC_OFFSET = 0;
    private static final int HEADER_MAJOR_VERSION_OFFSET = 4;
    private static final int HEADER_MINOR_VERSION_OFFSET = 8;
    private static final int HEADER_BYTE_ORDER_OFFSET = 12;
    private static final int HEADER_LENGTH_OFFSET = 16;
    private static final int HEADER_FLAGS_OFFSET = 20;
    private static final int HEADER_CHECKSUM_KIND_OFFSET = 24;
    private static final int HEADER_REPRESENTATION_OFFSET = 28;
    private static final int HEADER_FILE_LENGTH_OFFSET = 32;
    private static final int HEADER_MANIFEST_GENERATION_OFFSET = 40;
    private static final int HEADER_BARREL_ID_OFFSET = 48;
    private static final int HEADER_MAX_DOC_OFFSET = 56;
    private static final int HEADER_LIVE_COUNT_OFFSET = 60;
    private static final int HEADER_DELETED_COUNT_OFFSET = 64;
    private static final int HEADER_PAYLOAD_LENGTH_OFFSET = 68;

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPersistentLiveDocsWriter() {
    }

    static Path write(
            final Path directory,
            final long manifestGeneration,
            final long barrelId,
            final ResidentPersistentLiveDocs liveDocs,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        return write(
                directory,
                manifestGeneration,
                barrelId,
                liveDocs,
                policy,
                ResidentPersistentPublicationFaultHook.NO_OP,
                ResidentPersistentResourceBounds.unboundedInternal());
    }

    static Path write(
            final Path directory,
            final long manifestGeneration,
            final long barrelId,
            final ResidentPersistentLiveDocs liveDocs,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        return write(
                directory,
                manifestGeneration,
                barrelId,
                liveDocs,
                policy,
                faultHook,
                ResidentPersistentResourceBounds.unboundedInternal());
    }

    static Path write(
            final Path directory,
            final long manifestGeneration,
            final long barrelId,
            final ResidentPersistentLiveDocs liveDocs,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentPublicationFaultHook faultHook,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Files.createDirectories(directory);
        final Path target = directory.resolve(ResidentPersistentFormat.liveDocsFileName(manifestGeneration, barrelId));
        final Path temporary = Files.createTempFile(directory, target.getFileName().toString(), ".tmp");
        boolean moved = false;
        try {
            writeToFile(temporary, manifestGeneration, barrelId, liveDocs, policy);
            ResidentPersistentLiveDocsReader.readTemporary(temporary, manifestGeneration, barrelId, bounds);
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.BEFORE_FINAL_LIVE_DOCS_MOVE,
                    temporary,
                    target,
                    manifestGeneration);
            ResidentPersistentIo.atomicMove(temporary, target, policy);
            moved = true;
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.AFTER_FINAL_LIVE_DOCS_MOVE,
                    target,
                    null,
                    manifestGeneration);
            ResidentPersistentIo.forceDirectory(directory, policy);
        } finally {
            if (!moved) {
                Files.deleteIfExists(temporary);
            }
        }
        return target;
    }

    static void writeToFile(
            final Path target,
            final long manifestGeneration,
            final long barrelId,
            final ResidentPersistentLiveDocs liveDocs,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        final byte[] payload = payloadBytes(liveDocs);
        final long footerOffset = Math.addExact(ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES, payload.length);
        final long fileLength = Math.addExact(footerOffset, ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        final byte[] header = headerBytes(manifestGeneration, barrelId, liveDocs, payload.length, fileLength);
        final long checksum = ResidentPersistentIo.crc32c(header, payload);
        final byte[] footer = footerBytes(footerOffset, checksum);
        try (FileChannel channel = FileChannel.open(
                target,
                StandardOpenOption.WRITE,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ResidentPersistentIo.writeFully(channel, header);
            ResidentPersistentIo.writeFully(channel, payload);
            ResidentPersistentIo.writeFully(channel, footer);
            ResidentPersistentIo.forceFile(channel, policy);
        }
    }

    private static byte[] headerBytes(
            final long manifestGeneration,
            final long barrelId,
            final ResidentPersistentLiveDocs liveDocs,
            final int payloadLength,
            final long fileLength) {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(
                ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES);
        buffer.putInt(HEADER_MAGIC_OFFSET, ResidentPersistentFormat.LIVE_DOCS_MAGIC);
        buffer.putInt(HEADER_MAJOR_VERSION_OFFSET, LIVE_DOCS_MAJOR_VERSION);
        buffer.putInt(HEADER_MINOR_VERSION_OFFSET, LIVE_DOCS_MINOR_VERSION);
        buffer.putInt(HEADER_BYTE_ORDER_OFFSET, ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        buffer.putInt(HEADER_LENGTH_OFFSET, ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES);
        buffer.putInt(HEADER_FLAGS_OFFSET, LIVE_DOCS_FLAGS);
        buffer.putInt(HEADER_CHECKSUM_KIND_OFFSET, ResidentPersistentChecksumKind.CRC32C.code());
        buffer.putInt(HEADER_REPRESENTATION_OFFSET, representation(liveDocs));
        buffer.putLong(HEADER_FILE_LENGTH_OFFSET, fileLength);
        buffer.putLong(HEADER_MANIFEST_GENERATION_OFFSET, manifestGeneration);
        buffer.putLong(HEADER_BARREL_ID_OFFSET, barrelId);
        buffer.putInt(HEADER_MAX_DOC_OFFSET, liveDocs.maxDoc());
        buffer.putInt(HEADER_LIVE_COUNT_OFFSET, liveDocs.liveCount());
        buffer.putInt(HEADER_DELETED_COUNT_OFFSET, liveDocs.deletedCount());
        buffer.putInt(HEADER_PAYLOAD_LENGTH_OFFSET, payloadLength);
        return buffer.array();
    }

    private static byte[] payloadBytes(final ResidentPersistentLiveDocs liveDocs) {
        if (liveDocs.representation() == ResidentPersistentLiveDocsRepresentation.ALL_LIVE) {
            return new byte[0];
        }
        if (liveDocs.representation() == ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7) {
            return deletedDocIdListPayload(liveDocs.deletedDocIdsCopy());
        }
        return bitSetPayload(liveDocs.wordsCopy());
    }

    private static int representation(final ResidentPersistentLiveDocs liveDocs) {
        return liveDocs.representation().code();
    }

    private static byte[] deletedDocIdListPayload(final int[] deletedDocIds) {
        final byte[] payload = new byte[ResidentPersistentLiveDocs.encodedDeletedDocIdListLength(deletedDocIds)];
        int previous = -1;
        int position = 0;
        for (final int deletedDocId : deletedDocIds) {
            final int delta = Math.subtractExact(deletedDocId, previous);
            position = ResidentDeltaPack7CodecV0.writeUnsignedInt(delta, payload, position, payload.length);
            previous = deletedDocId;
        }
        return payload;
    }

    private static byte[] bitSetPayload(final long[] words) {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(words.length * Long.BYTES);
        for (final long word : words) {
            buffer.putLong(word);
        }
        return buffer.array();
    }

    private static byte[] footerBytes(final long footerOffset, final long checksum) {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        buffer.putInt(LIVE_DOCS_FOOTER_MAGIC);
        buffer.putInt(ResidentPersistentChecksumKind.CRC32C.code());
        buffer.putLong(0L);
        buffer.putLong(footerOffset);
        buffer.putLong(checksum);
        return buffer.array();
    }
}
