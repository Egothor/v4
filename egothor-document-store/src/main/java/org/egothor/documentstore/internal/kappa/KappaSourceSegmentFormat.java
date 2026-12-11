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

package org.egothor.documentstore.internal.kappa;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Binary format codec for sealed Kappa source payload segment artifacts.
 */
final class KappaSourceSegmentFormat {

    static final int HEADER_LENGTH = 160;
    static final int DIRECTORY_ENTRY_LENGTH = 128;
    static final int MAX_RECORD_COUNT = 1024;
    static final int MAX_SEGMENT_LENGTH = 64 * 1024 * 1024;

    static final int VERSION_OFFSET = 4;
    static final int GENERATION_SEQUENCE_OFFSET = 52;
    static final int SEGMENT_SEQUENCE_OFFSET = 60;
    static final int FIRST_ENTRY_OFFSET = HEADER_LENGTH;
    static final int ENTRY_PAYLOAD_OFFSET = 8;
    static final int ENTRY_STORED_LENGTH_OFFSET = 16;
    static final int ENTRY_STORAGE_KIND_OFFSET = 32;
    static final int ENTRY_COMPRESSION_KIND_OFFSET = 36;

    private static final ByteOrder BYTE_ORDER = ByteOrder.BIG_ENDIAN;
    private static final int BYTE_ORDER_MARK = 0x01020304;
    private static final int MAGIC = 0x4b505347;
    static final short FORMAT_VERSION = 1;
    private static final int FULL_PAYLOAD_CODE = 1;
    private static final int NONE_COMPRESSION_CODE = 0;
    static final int SEGMENT_FINGERPRINT_OFFSET = 96;
    private static final int HEADER_RESERVED_LONGS = 4;
    private static final int ENTRY_RESERVED_LONGS = 3;

    private KappaSourceSegmentFormat() {
        throw new AssertionError("No instances of KappaSourceSegmentFormat are allowed.");
    }

    static byte[] encode(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSourceSegmentId segmentId,
            final List<byte[]> payloads) {
        return encode(domainId, generationId, segmentId, payloads, PayloadAlignmentPolicy.none());
    }

    static byte[] encode(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSourceSegmentId segmentId,
            final List<byte[]> payloads,
            final PayloadAlignmentPolicy alignmentPolicy) {
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(generationId, "generationId");
        Objects.requireNonNull(segmentId, "segmentId");
        Objects.requireNonNull(payloads, "payloads");
        Objects.requireNonNull(alignmentPolicy, "alignmentPolicy");
        if (payloads.isEmpty() || payloads.size() > MAX_RECORD_COUNT) {
            throw new IllegalArgumentException("Source segment record count is outside the supported bound.");
        }
        final int directoryLength = Math.multiplyExact(payloads.size(), DIRECTORY_ENTRY_LENGTH);
        final long payloadRegionOffset = Math.addExact(HEADER_LENGTH, directoryLength);
        final byte[][] payloadCopies = new byte[payloads.size()][];
        final long[] payloadOffsets = new long[payloads.size()];
        long payloadLength = 0L;
        for (int index = 0; index < payloads.size(); index++) {
            final byte[] payload = Objects.requireNonNull(payloads.get(index), "payload").clone();
            payloadCopies[index] = payload;
            final long absolutePayloadOffset = Math.addExact(payloadRegionOffset, payloadLength);
            final long alignedAbsolutePayloadOffset = alignmentPolicy.align(absolutePayloadOffset);
            payloadLength = Math.subtractExact(alignedAbsolutePayloadOffset, payloadRegionOffset);
            payloadOffsets[index] = payloadLength;
            payloadLength = Math.addExact(payloadLength, payload.length);
        }
        final long totalLength = Math.addExact(payloadRegionOffset, payloadLength);
        if (totalLength > MAX_SEGMENT_LENGTH) {
            throw new IllegalArgumentException("Source segment length exceeds the supported first-slice bound.");
        }
        final ByteBuffer buffer = ByteBuffer.allocate(Math.toIntExact(totalLength)).order(BYTE_ORDER);
        buffer.putInt(MAGIC);
        buffer.putShort(FORMAT_VERSION);
        buffer.putShort((short) HEADER_LENGTH);
        buffer.putInt(BYTE_ORDER_MARK);
        buffer.putLong(totalLength);
        buffer.put(KappaCatalogFormat.domainBindingBytes(domainId));
        buffer.putLong(generationId.sequence());
        buffer.putLong(segmentId.sequence());
        buffer.putInt(payloads.size());
        buffer.putInt(HEADER_LENGTH);
        buffer.putInt(directoryLength);
        buffer.putLong(payloadRegionOffset);
        buffer.putLong(payloadLength);
        buffer.put(new byte[KappaSha256Fingerprint.BYTE_LENGTH]);
        for (int index = 0; index < HEADER_RESERVED_LONGS; index++) {
            buffer.putLong(0L);
        }
        for (int index = 0; index < payloadCopies.length; index++) {
            final byte[] payload = payloadCopies[index];
            final KappaSha256Fingerprint fingerprint = KappaSha256Fingerprint.digest(payload);
            buffer.putInt(index);
            buffer.putInt(0);
            buffer.putLong(payloadOffsets[index]);
            buffer.putLong(payload.length);
            buffer.putLong(payload.length);
            buffer.putInt(FULL_PAYLOAD_CODE);
            buffer.putInt(NONE_COMPRESSION_CODE);
            buffer.put(fingerprint.bytes());
            buffer.put(fingerprint.bytes());
            for (int reservedIndex = 0; reservedIndex < ENTRY_RESERVED_LONGS; reservedIndex++) {
                buffer.putLong(0L);
            }
        }
        for (int index = 0; index < payloadCopies.length; index++) {
            final int targetOffset = Math.toIntExact(Math.addExact(payloadRegionOffset, payloadOffsets[index]));
            fillZero(buffer, targetOffset - buffer.position());
            buffer.put(payloadCopies[index]);
        }
        final byte[] bytes = buffer.array();
        final KappaSha256Fingerprint segmentFingerprint = fingerprintWithZeroedSegmentFingerprint(bytes);
        System.arraycopy(
                segmentFingerprint.bytes(),
                0,
                bytes,
                SEGMENT_FINGERPRINT_OFFSET,
                KappaSha256Fingerprint.BYTE_LENGTH);
        return bytes;
    }

    static KappaSourceSegmentDescriptor decode(
            final byte[] bytes,
            final DocumentStoreDomainId expectedDomainId,
            final KappaCatalogGenerationId expectedGenerationId,
            final KappaSourceSegmentId expectedSegmentId) {
        Objects.requireNonNull(bytes, "bytes");
        final KappaSourceSegmentDescriptor descriptor = decodeStructural(
                bytes,
                bytes.length,
                expectedDomainId,
                expectedGenerationId,
                expectedSegmentId,
                true);
        validateSegmentFingerprint(bytes, descriptor.segmentFingerprint().bytes());
        validatePayloadFingerprints(bytes, Math.toIntExact(descriptor.payloadRegionOffset()), descriptor.records());
        return descriptor;
    }

    static int structuralLength(
            final byte[] headerBytes,
            final long totalLength,
            final DocumentStoreDomainId expectedDomainId,
            final KappaCatalogGenerationId expectedGenerationId,
            final KappaSourceSegmentId expectedSegmentId) {
        Objects.requireNonNull(headerBytes, "headerBytes");
        Objects.requireNonNull(expectedDomainId, "expectedDomainId");
        Objects.requireNonNull(expectedGenerationId, "expectedGenerationId");
        Objects.requireNonNull(expectedSegmentId, "expectedSegmentId");
        if (headerBytes.length != HEADER_LENGTH) {
            throw new IllegalArgumentException("Source segment header length is invalid.");
        }
        if (totalLength < HEADER_LENGTH || totalLength > MAX_SEGMENT_LENGTH) {
            throw new IllegalArgumentException("Source segment length is outside the supported bound.");
        }
        final ByteBuffer buffer = ByteBuffer.wrap(headerBytes).order(BYTE_ORDER);
        validateHeaderPrefix(buffer, totalLength);
        validateDomain(buffer, expectedDomainId);
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(buffer.getLong());
        final KappaSourceSegmentId segmentId = new KappaSourceSegmentId(buffer.getLong());
        if (!generationId.equals(expectedGenerationId)) {
            throw new IllegalArgumentException("Source segment generation binding is inconsistent.");
        }
        if (!segmentId.equals(expectedSegmentId)) {
            throw new IllegalArgumentException("Source segment id binding is inconsistent.");
        }
        final int recordCount = buffer.getInt();
        if (recordCount <= 0 || recordCount > MAX_RECORD_COUNT) {
            throw new IllegalArgumentException("Source segment record count is outside the supported bound.");
        }
        final int directoryOffset = buffer.getInt();
        final int directoryLength = buffer.getInt();
        if (directoryOffset != HEADER_LENGTH
                || directoryLength != Math.multiplyExact(recordCount, DIRECTORY_ENTRY_LENGTH)) {
            throw new IllegalArgumentException("Source segment directory bounds are invalid.");
        }
        final long payloadRegionOffset = buffer.getLong();
        final long payloadRegionLength = buffer.getLong();
        final long expectedPayloadOffset = Math.addExact(directoryOffset, directoryLength);
        if (payloadRegionOffset != expectedPayloadOffset
                || payloadRegionLength < 0L
                || payloadRegionOffset > totalLength
                || payloadRegionLength != totalLength - payloadRegionOffset) {
            throw new IllegalArgumentException("Source segment payload region bounds are invalid.");
        }
        buffer.position(SEGMENT_FINGERPRINT_OFFSET + KappaSha256Fingerprint.BYTE_LENGTH);
        validateReservedLongs(buffer, HEADER_RESERVED_LONGS, "Source segment header reserved fields must be zero.");
        return Math.addExact(directoryOffset, directoryLength);
    }

    static KappaSourceSegmentDescriptor decodeShallow(
            final byte[] structuralBytes,
            final long totalLength,
            final DocumentStoreDomainId expectedDomainId,
            final KappaCatalogGenerationId expectedGenerationId,
            final KappaSourceSegmentId expectedSegmentId) {
        return decodeStructural(
                structuralBytes,
                totalLength,
                expectedDomainId,
                expectedGenerationId,
                expectedSegmentId,
                false);
    }

    private static KappaSourceSegmentDescriptor decodeStructural(
            final byte[] bytes,
            final long totalLength,
            final DocumentStoreDomainId expectedDomainId,
            final KappaCatalogGenerationId expectedGenerationId,
            final KappaSourceSegmentId expectedSegmentId,
            final boolean allowPayloadBytes) {
        Objects.requireNonNull(bytes, "bytes");
        Objects.requireNonNull(expectedDomainId, "expectedDomainId");
        Objects.requireNonNull(expectedGenerationId, "expectedGenerationId");
        Objects.requireNonNull(expectedSegmentId, "expectedSegmentId");
        if (totalLength < HEADER_LENGTH || totalLength > MAX_SEGMENT_LENGTH) {
            throw new IllegalArgumentException("Source segment length is outside the supported bound.");
        }
        if (bytes.length < HEADER_LENGTH || bytes.length > MAX_SEGMENT_LENGTH) {
            throw new IllegalArgumentException("Source segment structural length is outside the supported bound.");
        }
        final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(BYTE_ORDER);
        validateHeaderPrefix(buffer, totalLength);
        validateDomain(buffer, expectedDomainId);
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(buffer.getLong());
        final KappaSourceSegmentId segmentId = new KappaSourceSegmentId(buffer.getLong());
        if (!generationId.equals(expectedGenerationId)) {
            throw new IllegalArgumentException("Source segment generation binding is inconsistent.");
        }
        if (!segmentId.equals(expectedSegmentId)) {
            throw new IllegalArgumentException("Source segment id binding is inconsistent.");
        }
        final int recordCount = buffer.getInt();
        if (recordCount <= 0 || recordCount > MAX_RECORD_COUNT) {
            throw new IllegalArgumentException("Source segment record count is outside the supported bound.");
        }
        final int directoryOffset = buffer.getInt();
        final int directoryLength = buffer.getInt();
        if (directoryOffset != HEADER_LENGTH
                || directoryLength != Math.multiplyExact(recordCount, DIRECTORY_ENTRY_LENGTH)) {
            throw new IllegalArgumentException("Source segment directory bounds are invalid.");
        }
        final int structuralLength = Math.addExact(directoryOffset, directoryLength);
        if (bytes.length < structuralLength || (!allowPayloadBytes && bytes.length != structuralLength)) {
            throw new IllegalArgumentException("Source segment structural metadata is truncated or overlong.");
        }
        if (allowPayloadBytes && bytes.length != Math.toIntExact(totalLength)) {
            throw new IllegalArgumentException("Source segment payload bytes are truncated or overlong.");
        }
        final long payloadRegionOffset = buffer.getLong();
        final long payloadRegionLength = buffer.getLong();
        final long expectedPayloadOffset = Math.addExact(directoryOffset, directoryLength);
        if (payloadRegionOffset != expectedPayloadOffset
                || payloadRegionLength < 0L
                || payloadRegionOffset > totalLength
                || payloadRegionLength != totalLength - payloadRegionOffset) {
            throw new IllegalArgumentException("Source segment payload region bounds are invalid.");
        }
        final byte[] segmentFingerprintBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(segmentFingerprintBytes);
        validateReservedLongs(buffer, HEADER_RESERVED_LONGS, "Source segment header reserved fields must be zero.");
        final ArrayList<KappaSourcePayloadRecord> records = new ArrayList<>(recordCount);
        long nextAllowedOffset = 0L;
        for (int index = 0; index < recordCount; index++) {
            final KappaSourcePayloadRecord record = decodeRecord(
                    buffer,
                    expectedDomainId,
                    generationId,
                    segmentId,
                    index,
                    payloadRegionLength);
            if (record.payloadOffset() < nextAllowedOffset) {
                throw new IllegalArgumentException("Source segment payload records must not overlap.");
            }
            nextAllowedOffset = Math.addExact(record.payloadOffset(), record.storedLength());
            records.add(record);
        }
        return new KappaSourceSegmentDescriptor(
                expectedDomainId,
                generationId,
                segmentId,
                segmentId.fileName(generationId),
                totalLength,
                payloadRegionOffset,
                payloadRegionLength,
                KappaSha256Fingerprint.fromBytes(segmentFingerprintBytes),
                records);
    }

    private static void validateHeaderPrefix(final ByteBuffer buffer, final long totalLength) {
        if (buffer.getInt() != MAGIC) {
            throw new IllegalArgumentException("Source segment magic is invalid.");
        }
        if (buffer.getShort() != FORMAT_VERSION) {
            throw new IllegalArgumentException("Source segment format version is unsupported.");
        }
        if (Short.toUnsignedInt(buffer.getShort()) != HEADER_LENGTH) {
            throw new IllegalArgumentException("Source segment header length is invalid.");
        }
        if (buffer.getInt() != BYTE_ORDER_MARK) {
            throw new IllegalArgumentException("Source segment byte order marker is invalid.");
        }
        if (buffer.getLong() != totalLength) {
            throw new IllegalArgumentException("Source segment total length is invalid.");
        }
    }

    private static void validateDomain(final ByteBuffer buffer, final DocumentStoreDomainId expectedDomainId) {
        final byte[] bindingBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(bindingBytes);
        final KappaSha256Fingerprint actual = KappaSha256Fingerprint.fromBytes(bindingBytes);
        final KappaSha256Fingerprint expected = KappaSha256Fingerprint.fromBytes(
                KappaCatalogFormat.domainBindingBytes(expectedDomainId));
        if (!actual.equals(expected)) {
            throw new IllegalArgumentException("Source segment domain binding is inconsistent.");
        }
    }

    private static KappaSourcePayloadRecord decodeRecord(
            final ByteBuffer buffer,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSourceSegmentId segmentId,
            final int expectedOrdinal,
            final long payloadRegionLength) {
        final int ordinal = buffer.getInt();
        if (ordinal != expectedOrdinal) {
            throw new IllegalArgumentException("Source segment record ordinal is not sequential.");
        }
        if (buffer.getInt() != 0) {
            throw new IllegalArgumentException("Source segment record reserved field must be zero.");
        }
        final long payloadOffset = buffer.getLong();
        final long storedLength = buffer.getLong();
        final long originalLength = buffer.getLong();
        final int storageKind = buffer.getInt();
        final int compressionKind = buffer.getInt();
        if (storageKind != FULL_PAYLOAD_CODE) {
            throw new IllegalArgumentException("Source segment record storage kind is unsupported.");
        }
        if (compressionKind != NONE_COMPRESSION_CODE) {
            throw new IllegalArgumentException("Source segment record compression kind is unsupported.");
        }
        final byte[] sourceFingerprintBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(sourceFingerprintBytes);
        final byte[] storedFingerprintBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(storedFingerprintBytes);
        validateReservedLongs(buffer, ENTRY_RESERVED_LONGS, "Source segment record reserved fields must be zero.");
        final KappaSourcePayloadRecord record = new KappaSourcePayloadRecord(
                domainId,
                generationId,
                segmentId,
                ordinal,
                payloadOffset,
                storedLength,
                originalLength,
                KappaVersionStorageKind.FULL_PAYLOAD,
                KappaCompressionKind.NONE,
                KappaSha256Fingerprint.fromBytes(sourceFingerprintBytes),
                KappaSha256Fingerprint.fromBytes(storedFingerprintBytes));
        if (record.payloadOffset() + record.storedLength() > payloadRegionLength) {
            throw new IllegalArgumentException("Source segment record payload range exceeds the payload region.");
        }
        return record;
    }

    private static void validateReservedLongs(final ByteBuffer buffer, final int count, final String message) {
        for (int index = 0; index < count; index++) {
            if (buffer.getLong() != 0L) {
                throw new IllegalArgumentException(message);
            }
        }
    }

    private static void validateSegmentFingerprint(final byte[] bytes, final byte[] expectedFingerprintBytes) {
        final KappaSha256Fingerprint expected = KappaSha256Fingerprint.fromBytes(expectedFingerprintBytes);
        final KappaSha256Fingerprint actual = fingerprintWithZeroedSegmentFingerprint(bytes);
        if (!expected.equals(actual)) {
            throw new IllegalArgumentException("Source segment fingerprint mismatch.");
        }
    }

    private static KappaSha256Fingerprint fingerprintWithZeroedSegmentFingerprint(final byte[] bytes) {
        final byte[] copy = bytes.clone();
        Arrays.fill(copy, SEGMENT_FINGERPRINT_OFFSET, SEGMENT_FINGERPRINT_OFFSET + KappaSha256Fingerprint.BYTE_LENGTH,
                (byte) 0);
        return KappaSha256Fingerprint.digest(copy);
    }

    private static void validatePayloadFingerprints(
            final byte[] bytes,
            final int payloadRegionOffset,
            final List<KappaSourcePayloadRecord> records) {
        for (final KappaSourcePayloadRecord record : records) {
            final int start = Math.addExact(payloadRegionOffset, Math.toIntExact(record.payloadOffset()));
            final int end = Math.addExact(start, Math.toIntExact(record.storedLength()));
            final KappaSha256Fingerprint fingerprint = KappaSha256Fingerprint.digest(Arrays.copyOfRange(bytes, start, end));
            if (!fingerprint.equals(record.sourceContentFingerprint())
                    || !fingerprint.equals(record.storedPayloadFingerprint())) {
                throw new IllegalArgumentException("Source segment payload fingerprint mismatch.");
            }
        }
    }

    private static void fillZero(final ByteBuffer buffer, final int count) {
        if (count < 0) {
            throw new IllegalArgumentException("Source segment padding would move backwards.");
        }
        for (int index = 0; index < count; index++) {
            buffer.put((byte) 0);
        }
    }
}
