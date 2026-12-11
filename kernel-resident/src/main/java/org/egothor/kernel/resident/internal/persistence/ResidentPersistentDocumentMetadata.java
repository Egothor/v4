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

import java.nio.ByteBuffer;
import java.util.Objects;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentMetadataIndex;

/**
 * Binary codec for authoritative barrel-local document result metadata stored in `.gdbb`.
 */
final class ResidentPersistentDocumentMetadata {

    static final int MAGIC = 0x47444D54;
    static final int VERSION = 1;
    static final int HEADER_BYTES = 80;
    static final int ENTRY_BYTES = 16;
    static final long ABSENT_OFFSET = -1L;

    private static final int HEADER_MAGIC_OFFSET = 0;
    private static final int HEADER_VERSION_OFFSET = 4;
    private static final int HEADER_BYTE_ORDER_OFFSET = 8;
    private static final int HEADER_LENGTH_OFFSET = 12;
    private static final int HEADER_ENTRY_BYTES_OFFSET = 16;
    private static final int HEADER_MAX_DOC_OFFSET = 20;
    private static final int HEADER_METADATA_COUNT_OFFSET = 24;
    private static final int HEADER_RESERVED_OFFSET = 28;
    private static final int HEADER_DIRECTORY_OFFSET_OFFSET = 32;
    private static final int HEADER_DIRECTORY_LENGTH_OFFSET = 40;
    private static final int HEADER_ARENA_OFFSET_OFFSET = 48;
    private static final int HEADER_ARENA_LENGTH_OFFSET = 56;
    private static final int HEADER_MAX_BLOCK_LENGTH_OFFSET = 64;
    private static final int HEADER_RESERVED_TAIL_OFFSET = 68;

    private ResidentPersistentDocumentMetadata() {
    }

    static byte[] toBytes(
            final long barrelId,
            final long barrelGeneration,
            final ResidentDocumentMetadataIndex metadataIndex,
            final ResidentPersistentResourceBounds bounds) {
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
        Objects.requireNonNull(metadataIndex, "metadataIndex");
        Objects.requireNonNull(bounds, "bounds");
        final int maxDoc = metadataIndex.maxDoc();
        final long directoryLengthLong = Math.multiplyExact((long) maxDoc, (long) ENTRY_BYTES);
        bounds.validateDocumentMetadataDirectoryBytes(directoryLengthLong);
        final int directoryLength = Math.toIntExact(directoryLengthLong);
        final MetadataResourceShape shape = validateResourceBounds(metadataIndex, bounds);
        final int arenaLength = shape.arenaLength();
        final int maxBlockLength = shape.maxBlockLength();
        bounds.validateDocumentMetadataArenaBytes(arenaLength);
        final int totalLength = Math.addExact(Math.addExact(HEADER_BYTES, directoryLength), arenaLength);
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(totalLength);
        buffer.putInt(HEADER_MAGIC_OFFSET, MAGIC);
        buffer.putInt(HEADER_VERSION_OFFSET, VERSION);
        buffer.putInt(HEADER_BYTE_ORDER_OFFSET, ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        buffer.putInt(HEADER_LENGTH_OFFSET, HEADER_BYTES);
        buffer.putInt(HEADER_ENTRY_BYTES_OFFSET, ENTRY_BYTES);
        buffer.putInt(HEADER_MAX_DOC_OFFSET, maxDoc);
        buffer.putInt(HEADER_METADATA_COUNT_OFFSET, metadataIndex.metadataCount());
        buffer.putInt(HEADER_RESERVED_OFFSET, 0);
        buffer.putLong(HEADER_DIRECTORY_OFFSET_OFFSET, HEADER_BYTES);
        buffer.putLong(HEADER_DIRECTORY_LENGTH_OFFSET, directoryLength);
        buffer.putLong(HEADER_ARENA_OFFSET_OFFSET, HEADER_BYTES + (long) directoryLength);
        buffer.putLong(HEADER_ARENA_LENGTH_OFFSET, arenaLength);
        buffer.putInt(HEADER_MAX_BLOCK_LENGTH_OFFSET, maxBlockLength);
        buffer.putLong(HEADER_RESERVED_TAIL_OFFSET, 0L);
        buffer.putInt(HEADER_RESERVED_TAIL_OFFSET + Long.BYTES, 0);
        int arenaOffset = 0;
        int directoryPosition = HEADER_BYTES;
        int arenaPosition = Math.addExact(HEADER_BYTES, directoryLength);
        for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
            final DocumentMetadata metadata = metadataIndex.metadataOrNull(localDocId);
            if (metadata == null) {
                buffer.putLong(directoryPosition, ABSENT_OFFSET);
                buffer.putInt(directoryPosition + Long.BYTES, 0);
                buffer.putInt(directoryPosition + Long.BYTES + Integer.BYTES, 0);
            } else {
                final int payloadLength = metadata.payloadLength();
                final int recordLength = Math.addExact(1, payloadLength);
                final int blockLength = Math.addExact(Integer.BYTES, recordLength);
                buffer.putLong(directoryPosition, arenaOffset);
                buffer.putInt(directoryPosition + Long.BYTES, blockLength);
                buffer.putInt(directoryPosition + Long.BYTES + Integer.BYTES, 0);
                buffer.position(arenaPosition);
                buffer.putInt(recordLength);
                buffer.put((byte) metadata.formatId());
                final byte[] payload = metadata.payload();
                buffer.put(payload);
                arenaOffset = Math.addExact(arenaOffset, blockLength);
                arenaPosition = Math.addExact(arenaPosition, blockLength);
            }
            directoryPosition = Math.addExact(directoryPosition, ENTRY_BYTES);
        }
        return buffer.array();
    }

    static int encodedLength(final ResidentDocumentMetadataIndex metadataIndex) {
        Objects.requireNonNull(metadataIndex, "metadataIndex");
        int arenaLength = 0;
        for (int localDocId = 0; localDocId < metadataIndex.maxDoc(); localDocId++) {
            final DocumentMetadata metadata = metadataIndex.metadataOrNull(localDocId);
            if (metadata != null) {
                final int recordLength = Math.addExact(1, metadata.payloadLength());
                arenaLength = Math.addExact(arenaLength, Math.addExact(Integer.BYTES, recordLength));
            }
        }
        final int directoryLength = Math.toIntExact(Math.multiplyExact(
                (long) metadataIndex.maxDoc(),
                (long) ENTRY_BYTES));
        return Math.addExact(Math.addExact(HEADER_BYTES, directoryLength), arenaLength);
    }

    static MetadataResourceShape validateResourceBounds(
            final ResidentDocumentMetadataIndex metadataIndex,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(metadataIndex, "metadataIndex");
        Objects.requireNonNull(bounds, "bounds");
        int arenaLength = 0;
        int maxBlockLength = 0;
        for (int localDocId = 0; localDocId < metadataIndex.maxDoc(); localDocId++) {
            final DocumentMetadata metadata = metadataIndex.metadataOrNull(localDocId);
            if (metadata != null) {
                bounds.validateDocumentMetadataMaterializationBytes(metadata.payloadLength());
                final int recordLength = Math.addExact(1, metadata.payloadLength());
                final int blockLength = Math.addExact(Integer.BYTES, recordLength);
                bounds.validateDocumentMetadataBlockBytes(blockLength);
                arenaLength = Math.addExact(arenaLength, blockLength);
                maxBlockLength = Math.max(maxBlockLength, blockLength);
            }
        }
        bounds.validateDocumentMetadataArenaBytes(arenaLength);
        return new MetadataResourceShape(arenaLength, maxBlockLength);
    }

    static ResidentDocumentMetadataIndex fromBytes(
            final byte[] bytes,
            final long expectedBarrelId,
            final long expectedBarrelGeneration,
            final int expectedMaxDoc,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(bytes, "bytes");
        ResidentPersistentFormat.validateNonNegativeId("expectedBarrelId", expectedBarrelId);
        ResidentPersistentFormat.validateNonNegativeId("expectedBarrelGeneration", expectedBarrelGeneration);
        Objects.requireNonNull(identityIndex, "identityIndex");
        Objects.requireNonNull(bounds, "bounds");
        if (bytes.length < HEADER_BYTES) {
            throw corrupt("Persistent document metadata region is truncated.");
        }
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(bytes.length);
        buffer.put(bytes);
        buffer.flip();
        if (buffer.getInt(HEADER_MAGIC_OFFSET) != MAGIC) {
            throw corrupt("Persistent document metadata region has an invalid magic value.");
        }
        if (buffer.getInt(HEADER_VERSION_OFFSET) != VERSION) {
            throw corrupt("Persistent document metadata version is not supported.");
        }
        ResidentPersistentFormat.validateByteOrderMarker(buffer.getInt(HEADER_BYTE_ORDER_OFFSET));
        if (buffer.getInt(HEADER_LENGTH_OFFSET) != HEADER_BYTES) {
            throw corrupt("Persistent document metadata header length is invalid.");
        }
        if (buffer.getInt(HEADER_ENTRY_BYTES_OFFSET) != ENTRY_BYTES) {
            throw corrupt("Persistent document metadata entry width is not supported.");
        }
        final int maxDoc = validateNonNegative("maxDoc", buffer.getInt(HEADER_MAX_DOC_OFFSET));
        if (maxDoc != expectedMaxDoc || identityIndex.maxDoc() != expectedMaxDoc) {
            throw corrupt("Persistent document metadata maxDoc does not match the barrel.");
        }
        final int metadataCount = validateNonNegative(
                "metadataCount",
                buffer.getInt(HEADER_METADATA_COUNT_OFFSET));
        if (metadataCount > maxDoc) {
            throw corrupt("Persistent document metadata count exceeds maxDoc.");
        }
        if (buffer.getInt(HEADER_RESERVED_OFFSET) != 0
                || buffer.getLong(HEADER_RESERVED_TAIL_OFFSET) != 0L
                || buffer.getInt(HEADER_RESERVED_TAIL_OFFSET + Long.BYTES) != 0) {
            throw corrupt("Persistent document metadata header has non-zero reserved bits.");
        }
        final long directoryOffset = buffer.getLong(HEADER_DIRECTORY_OFFSET_OFFSET);
        final long directoryLength = buffer.getLong(HEADER_DIRECTORY_LENGTH_OFFSET);
        final long arenaOffset = buffer.getLong(HEADER_ARENA_OFFSET_OFFSET);
        final long arenaLength = buffer.getLong(HEADER_ARENA_LENGTH_OFFSET);
        final int maxBlockLength = validateNonNegative("maxBlockLength", buffer.getInt(HEADER_MAX_BLOCK_LENGTH_OFFSET));
        bounds.validateDocumentMetadataDirectoryBytes(directoryLength);
        bounds.validateDocumentMetadataArenaBytes(arenaLength);
        if (directoryOffset != HEADER_BYTES) {
            throw corrupt("Persistent document metadata directory offset is invalid.");
        }
        final long expectedDirectoryLength = Math.multiplyExact((long) maxDoc, (long) ENTRY_BYTES);
        if (directoryLength != expectedDirectoryLength) {
            throw corrupt("Persistent document metadata directory length does not match maxDoc.");
        }
        if (arenaOffset != Math.addExact(directoryOffset, directoryLength)) {
            throw corrupt("Persistent document metadata arena offset is invalid.");
        }
        if (Math.addExact(arenaOffset, arenaLength) != bytes.length) {
            throw corrupt("Persistent document metadata region length does not match header bounds.");
        }
        final int directoryStart = Math.toIntExact(directoryOffset);
        final int arenaStart = Math.toIntExact(arenaOffset);
        final int arenaLengthInt = Math.toIntExact(arenaLength);
        final DocumentMetadata[] metadata = new DocumentMetadata[maxDoc];
        int observedMetadataCount = 0;
        int expectedNextOffset = 0;
        for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
            final int entryOffset = Math.addExact(directoryStart, Math.multiplyExact(localDocId, ENTRY_BYTES));
            final long metadataOffset = buffer.getLong(entryOffset);
            final int blockLength = buffer.getInt(entryOffset + Long.BYTES);
            final int reserved = buffer.getInt(entryOffset + Long.BYTES + Integer.BYTES);
            if (reserved != 0) {
                throw corrupt("Persistent document metadata directory entry has non-zero reserved bits.");
            }
            if (metadataOffset == ABSENT_OFFSET) {
                if (blockLength != 0) {
                    throw corrupt("Absent persistent document metadata entry has a non-zero block length.");
                }
                if (!identityIndex.hasKey(localDocId)) {
                    throw corrupt("Persistent searchable document has neither document key nor metadata.");
                }
                continue;
            }
            if (metadataOffset < 0L || metadataOffset > Integer.MAX_VALUE) {
                throw corrupt("Persistent document metadata offset is outside the supported arena range.");
            }
            final int metadataOffsetInt = (int) metadataOffset;
            if (metadataOffsetInt != expectedNextOffset) {
                throw corrupt("Persistent document metadata arena blocks are not contiguous.");
            }
            if (blockLength < Integer.BYTES + 1) {
                throw corrupt("Persistent document metadata block length is too small.");
            }
            bounds.validateDocumentMetadataBlockBytes(blockLength);
            if (blockLength > maxBlockLength) {
                throw corrupt("Persistent document metadata block length exceeds the header maximum.");
            }
            if (metadataOffsetInt > arenaLengthInt - blockLength) {
                throw corrupt("Persistent document metadata block range exceeds the arena.");
            }
            final int blockStart = Math.addExact(arenaStart, metadataOffsetInt);
            final int recordLength = buffer.getInt(blockStart);
            if (recordLength < 1) {
                throw corrupt("Persistent document metadata record length is invalid.");
            }
            if (blockLength != checkedIntAdd(Integer.BYTES, recordLength)) {
                throw corrupt("Persistent document metadata block length does not match record length.");
            }
            metadata[localDocId] = readMetadataBlock(bytes, blockStart, recordLength, bounds);
            observedMetadataCount++;
            expectedNextOffset = Math.addExact(expectedNextOffset, blockLength);
        }
        if (observedMetadataCount != metadataCount) {
            throw corrupt("Persistent document metadata count does not match directory entries.");
        }
        if (expectedNextOffset != arenaLengthInt) {
            throw corrupt("Persistent document metadata arena contains trailing bytes.");
        }
        return ResidentDocumentMetadataIndex.fromLocalDocTable(maxDoc, metadata);
    }

    private static int validateNonNegative(final String name, final int value) {
        if (value < 0) {
            throw corrupt("Persistent document metadata " + name + " is negative.");
        }
        return value;
    }

    private static int checkedIntAdd(final int left, final int right) {
        try {
            return Math.addExact(left, right);
        } catch (final ArithmeticException exception) {
            throw corrupt("Persistent document metadata length arithmetic overflow.", exception);
        }
    }

    private static DocumentMetadata readMetadataBlock(
            final byte[] bytes,
            final int blockStart,
            final int recordLength,
            final ResidentPersistentResourceBounds bounds) {
        final int formatId = bytes[Math.addExact(blockStart, Integer.BYTES)] & 0xff;
        final int payloadLength = recordLength - 1;
        bounds.validateDocumentMetadataMaterializationBytes(payloadLength);
        final byte[] payload = new byte[payloadLength];
        System.arraycopy(bytes, Math.addExact(blockStart, Integer.BYTES + 1), payload, 0, payloadLength);
        try {
            return DocumentMetadata.of(formatId, payload);
        } catch (final IllegalArgumentException exception) {
            throw corrupt("Persistent document metadata payload is invalid for its format.", exception);
        }
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }

    private static CorruptBarrelException corrupt(final String message, final Throwable cause) {
        return new CorruptBarrelException(message, cause);
    }

    record MetadataResourceShape(int arenaLength, int maxBlockLength) {
    }
}
