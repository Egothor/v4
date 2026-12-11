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
import java.util.Objects;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.posting.ResidentFieldLengthEvidence;

/**
 * Binary codec for the generic G9b1 scoring statistics region stored in {@code .gdbb}.
 *
 * <p>The first concrete positive-width profile is measured {@code int32} field length. The codec is
 * nevertheless profile- and record-size aware: directory rows contain the semantic profile id,
 * record width, and payload bounds, and payload bytes are opaque to the copy/remap machinery.</p>
 */
final class ResidentPersistentFieldLengthEvidence {

    static final int MAGIC = 0x47535453;
    static final int VERSION = 1;
    static final int HEADER_BYTES = 96;
    static final int FIELD_RECORD_BYTES = 32;

    private static final int FLAG_UNAVAILABLE = 1;
    private static final int HEADER_MAGIC_OFFSET = 0;
    private static final int HEADER_VERSION_OFFSET = 4;
    private static final int HEADER_BYTE_ORDER_OFFSET = 8;
    private static final int HEADER_LENGTH_OFFSET = 12;
    private static final int HEADER_FLAGS_OFFSET = 16;
    private static final int HEADER_MAX_DOC_OFFSET = 20;
    private static final int HEADER_FIELD_COUNT_OFFSET = 24;
    private static final int HEADER_FIELD_RECORD_BYTES_OFFSET = 28;
    private static final int HEADER_DIRECTORY_OFFSET_OFFSET = 32;
    private static final int HEADER_DIRECTORY_LENGTH_OFFSET = 40;
    private static final int HEADER_PAYLOAD_OFFSET_OFFSET = 48;
    private static final int HEADER_PAYLOAD_LENGTH_OFFSET = 56;
    private static final int HEADER_BARREL_ID_OFFSET = 64;
    private static final int HEADER_BARREL_GENERATION_OFFSET = 72;
    private static final int HEADER_LAYOUT_ID_OFFSET = 80;
    private static final int HEADER_RESERVED_OFFSET = 84;

    private ResidentPersistentFieldLengthEvidence() {
    }

    static int encodedLength(final ResidentFieldLengthEvidence evidence) {
        Objects.requireNonNull(evidence, "evidence");
        final long directoryLength = Math.multiplyExact((long) evidence.fieldCount(), (long) FIELD_RECORD_BYTES);
        final long payloadLength = evidence.recordBytes();
        return Math.toIntExact(Math.addExact(Math.addExact((long) HEADER_BYTES, directoryLength), payloadLength));
    }

    static byte[] toBytes(
            final long barrelId,
            final long barrelGeneration,
            final ResidentFieldLengthEvidence evidence,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(evidence, "evidence");
        Objects.requireNonNull(bounds, "bounds");
        bounds.validateFieldLengthFieldCount(evidence.fieldCount());
        final int encodedLength = encodedLength(evidence);
        bounds.validateFieldLengthBytes(encodedLength);
        final int[] fieldIds = evidence.fieldIdsCopy();
        final int[] profileIds = evidence.profileIdsCopy();
        final int[] recordSizeBytes = evidence.recordSizeBytesCopy();
        final byte[] records = evidence.recordsCopy();
        final int directoryLength = Math.multiplyExact(fieldIds.length, FIELD_RECORD_BYTES);
        final int payloadOffset = Math.addExact(HEADER_BYTES, directoryLength);
        final int payloadLength = records.length;
        final ByteBuffer buffer = ByteBuffer.allocate(encodedLength).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(HEADER_MAGIC_OFFSET, MAGIC);
        buffer.putInt(HEADER_VERSION_OFFSET, VERSION);
        buffer.putInt(HEADER_BYTE_ORDER_OFFSET, ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        buffer.putInt(HEADER_LENGTH_OFFSET, HEADER_BYTES);
        buffer.putInt(HEADER_FLAGS_OFFSET, evidence.available() ? 0 : FLAG_UNAVAILABLE);
        buffer.putInt(HEADER_MAX_DOC_OFFSET, evidence.maxDoc());
        buffer.putInt(HEADER_FIELD_COUNT_OFFSET, fieldIds.length);
        buffer.putInt(HEADER_FIELD_RECORD_BYTES_OFFSET, FIELD_RECORD_BYTES);
        buffer.putLong(HEADER_DIRECTORY_OFFSET_OFFSET, HEADER_BYTES);
        buffer.putLong(HEADER_DIRECTORY_LENGTH_OFFSET, directoryLength);
        buffer.putLong(HEADER_PAYLOAD_OFFSET_OFFSET, payloadOffset);
        buffer.putLong(HEADER_PAYLOAD_LENGTH_OFFSET, payloadLength);
        buffer.putLong(HEADER_BARREL_ID_OFFSET, barrelId);
        buffer.putLong(HEADER_BARREL_GENERATION_OFFSET, barrelGeneration);
        buffer.putInt(HEADER_LAYOUT_ID_OFFSET, VERSION);
        buffer.putInt(HEADER_RESERVED_OFFSET, 0);
        buffer.putLong(88, 0L);
        buffer.position(HEADER_BYTES);
        int fieldPayloadOffset = 0;
        for (int fieldIndex = 0; fieldIndex < fieldIds.length; fieldIndex++) {
            final int fieldPayloadLength = Math.multiplyExact(recordSizeBytes[fieldIndex], evidence.maxDoc());
            buffer.putInt(fieldIds[fieldIndex]);
            buffer.putInt(profileIds[fieldIndex]);
            buffer.putInt(recordSizeBytes[fieldIndex]);
            buffer.putInt(evidence.maxDoc());
            buffer.putInt(fieldPayloadOffset);
            buffer.putInt(fieldPayloadLength);
            buffer.putInt(0);
            buffer.putInt(0);
            fieldPayloadOffset = Math.addExact(fieldPayloadOffset, fieldPayloadLength);
        }
        buffer.position(payloadOffset);
        buffer.put(records);
        return buffer.array();
    }

    static ResidentFieldLengthEvidence readAndValidate(
            final FileChannel channel,
            final ResidentPersistentRegion region,
            final long barrelId,
            final long barrelGeneration,
            final int maxDoc,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(bounds, "bounds");
        if (region == null) {
            return ResidentFieldLengthEvidence.unavailable(maxDoc);
        }
        if (region.length() < HEADER_BYTES) {
            throw corrupt("Persistent scoring statistics region is truncated.");
        }
        bounds.validateFieldLengthBytes(region.length());
        final ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        readFully(channel, header, region.offset());
        if (header.getInt(HEADER_MAGIC_OFFSET) != MAGIC) {
            throw corrupt("Persistent scoring statistics magic is invalid.");
        }
        if (header.getInt(HEADER_VERSION_OFFSET) != VERSION) {
            throw corrupt("Persistent scoring statistics version is not supported.");
        }
        ResidentPersistentFormat.validateByteOrderMarker(header.getInt(HEADER_BYTE_ORDER_OFFSET));
        if (header.getInt(HEADER_LENGTH_OFFSET) != HEADER_BYTES) {
            throw corrupt("Persistent scoring statistics header length is invalid.");
        }
        final int flags = header.getInt(HEADER_FLAGS_OFFSET);
        if ((flags & ~FLAG_UNAVAILABLE) != 0) {
            throw corrupt("Persistent scoring statistics flags are not supported.");
        }
        if (header.getInt(HEADER_MAX_DOC_OFFSET) != maxDoc) {
            throw corrupt("Persistent scoring statistics maxDoc does not match the barrel.");
        }
        final int fieldCount = validateNonNegative("fieldCount", header.getInt(HEADER_FIELD_COUNT_OFFSET));
        bounds.validateFieldLengthFieldCount(fieldCount);
        if (header.getInt(HEADER_FIELD_RECORD_BYTES_OFFSET) != FIELD_RECORD_BYTES) {
            throw corrupt("Persistent scoring statistics field record width is not supported.");
        }
        if (header.getLong(HEADER_BARREL_ID_OFFSET) != barrelId
                || header.getLong(HEADER_BARREL_GENERATION_OFFSET) != barrelGeneration) {
            throw corrupt("Persistent scoring statistics owner metadata does not match the barrel.");
        }
        if (header.getInt(HEADER_LAYOUT_ID_OFFSET) != VERSION) {
            throw corrupt("Persistent scoring statistics layout is not supported.");
        }
        validateReservedZero(header, HEADER_RESERVED_OFFSET, HEADER_BYTES);
        final long directoryOffset = header.getLong(HEADER_DIRECTORY_OFFSET_OFFSET);
        final long directoryLength = header.getLong(HEADER_DIRECTORY_LENGTH_OFFSET);
        final long payloadOffset = header.getLong(HEADER_PAYLOAD_OFFSET_OFFSET);
        final long payloadLength = header.getLong(HEADER_PAYLOAD_LENGTH_OFFSET);
        final long expectedDirectoryLength = Math.multiplyExact((long) fieldCount, (long) FIELD_RECORD_BYTES);
        if (directoryOffset != HEADER_BYTES || directoryLength != expectedDirectoryLength) {
            throw corrupt("Persistent scoring statistics directory bounds are invalid.");
        }
        if (payloadOffset != Math.addExact((long) HEADER_BYTES, directoryLength) || payloadLength < 0L) {
            throw corrupt("Persistent scoring statistics payload bounds are invalid.");
        }
        if (region.length() != Math.addExact(payloadOffset, payloadLength)) {
            throw corrupt("Persistent scoring statistics region length does not match header bounds.");
        }
        if ((flags & FLAG_UNAVAILABLE) != 0) {
            if (fieldCount != 0 || payloadLength != 0L) {
                throw corrupt("Unavailable persistent scoring statistics must not contain fixed records.");
            }
            return ResidentFieldLengthEvidence.unavailable(maxDoc);
        }
        final int[] fieldIds = new int[fieldCount];
        final int[] profileIds = new int[fieldCount];
        final int[] recordSizeBytes = new int[fieldCount];
        final ByteBuffer directory = ByteBuffer.allocate(Math.toIntExact(directoryLength)).order(ByteOrder.LITTLE_ENDIAN);
        readFully(channel, directory, region.offset() + directoryOffset);
        int previousFieldId = -1;
        int expectedFieldPayloadOffset = 0;
        for (int fieldIndex = 0; fieldIndex < fieldCount; fieldIndex++) {
            final int fieldId = directory.getInt();
            final int profileId = directory.getInt();
            final int recordSize = directory.getInt();
            final int valueCount = directory.getInt();
            final int fieldPayloadOffset = directory.getInt();
            final int fieldPayloadLength = directory.getInt();
            final int reserved = directory.getInt();
            final int reserved2 = directory.getInt();
            if (fieldId < 0 || fieldId <= previousFieldId) {
                throw corrupt("Persistent scoring statistics field ids are not strictly increasing.");
            }
            if (profileId <= 0 || recordSize <= 0 || valueCount != maxDoc || reserved != 0 || reserved2 != 0) {
                throw corrupt("Persistent scoring statistics field directory entry is invalid.");
            }
            if (fieldPayloadOffset != expectedFieldPayloadOffset
                    || fieldPayloadLength != Math.multiplyExact(recordSize, maxDoc)) {
                throw corrupt("Persistent scoring statistics field payload bounds are invalid.");
            }
            expectedFieldPayloadOffset = Math.addExact(expectedFieldPayloadOffset, fieldPayloadLength);
            fieldIds[fieldIndex] = fieldId;
            profileIds[fieldIndex] = profileId;
            recordSizeBytes[fieldIndex] = recordSize;
            previousFieldId = fieldId;
        }
        if (expectedFieldPayloadOffset != payloadLength) {
            throw corrupt("Persistent scoring statistics payload length does not match field directory.");
        }
        final ByteBuffer payload = ByteBuffer.allocate(Math.toIntExact(payloadLength)).order(ByteOrder.LITTLE_ENDIAN);
        readFully(channel, payload, region.offset() + payloadOffset);
        final byte[] records = payload.array();
        validateMeasuredRecords(fieldIds, profileIds, recordSizeBytes, records, maxDoc);
        return ResidentFieldLengthEvidence.fromOwnedRecords(maxDoc, fieldIds, profileIds, recordSizeBytes, records);
    }

    private static void validateMeasuredRecords(
            final int[] fieldIds,
            final int[] profileIds,
            final int[] recordSizeBytes,
            final byte[] records,
            final int maxDoc) {
        int offset = 0;
        for (int fieldIndex = 0; fieldIndex < fieldIds.length; fieldIndex++) {
            if (profileIds[fieldIndex] == ResidentFieldLengthEvidence.PROFILE_MEASURED_INT32_FIELD_LENGTH) {
                if (recordSizeBytes[fieldIndex] != Integer.BYTES) {
                    throw corrupt("Persistent measured field-length statistics have invalid record size.");
                }
                for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
                    final int valueOffset = offset + Math.multiplyExact(localDocId, Integer.BYTES);
                    final int value = (records[valueOffset] & 0xff)
                            | ((records[valueOffset + 1] & 0xff) << 8)
                            | ((records[valueOffset + 2] & 0xff) << 16)
                            | ((records[valueOffset + 3] & 0xff) << 24);
                    if (value < 0) {
                        throw corrupt("Persistent measured field-length statistics contain a negative value.");
                    }
                }
            }
            offset = Math.addExact(offset, Math.multiplyExact(recordSizeBytes[fieldIndex], maxDoc));
        }
    }

    private static int validateNonNegative(final String name, final int value) {
        if (value < 0) {
            throw corrupt("Persistent scoring statistics " + name + " is negative.");
        }
        return value;
    }

    private static void validateReservedZero(final ByteBuffer buffer, final int start, final int end) {
        for (int offset = start; offset < end; offset++) {
            if (buffer.get(offset) != 0) {
                throw corrupt("Persistent scoring statistics header has non-zero reserved bits.");
            }
        }
    }

    private static void readFully(
            final FileChannel channel,
            final ByteBuffer buffer,
            final long position) throws IOException {
        buffer.clear();
        long offset = position;
        while (buffer.hasRemaining()) {
            final int read = channel.read(buffer, offset);
            if (read < 0) {
                throw corrupt("Persistent scoring statistics region is truncated.");
            }
            offset += read;
        }
        buffer.flip();
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }
}
