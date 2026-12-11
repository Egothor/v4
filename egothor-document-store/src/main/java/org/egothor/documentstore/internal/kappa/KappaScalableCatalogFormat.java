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
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Binary codec for scalable Kappa catalog roots, pages, and current pointers.
 */
final class KappaScalableCatalogFormat {

    static final int BUCKET_COUNT = 16;
    static final int SLOT_COUNT = 256;
    static final int MAX_LEAF_PAGE_ENTRIES = 64;
    static final int PAGE_DESCRIPTOR_ENTRY_LENGTH = 160;
    static final int SOURCE_KEY_SLOT_COUNT = 1;
    static final int SOURCE_KEY_RECORD_HEADER_LENGTH = 52;
    static final int STORED_LABEL_SLOT_COUNT = 1;
    static final int STORED_LABEL_RECORD_HEADER_LENGTH = 84;
    static final int STORED_LABEL_MAX_REFERENCE_SET_VALUES = 16;
    static final int ROOT_DIRECTORY_DESCRIPTOR_COUNT = KappaCatalogPageKind.values().length * BUCKET_COUNT;
    static final int ROOT_HEADER_LENGTH = 256;
    static final int ROOT_MAX_LENGTH = ROOT_HEADER_LENGTH
            + (ROOT_DIRECTORY_DESCRIPTOR_COUNT * PAGE_DESCRIPTOR_ENTRY_LENGTH);
    static final int PAGE_HEADER_LENGTH = 320;
    static final int DIRECTORY_PAGE_ENTRY_COUNT = SLOT_COUNT;
    static final int DIRECTORY_PAGE_LENGTH = PAGE_HEADER_LENGTH
            + (DIRECTORY_PAGE_ENTRY_COUNT * PAGE_DESCRIPTOR_ENTRY_LENGTH);
    static final int MAX_LEAF_ENTRY_LENGTH = Math.max(
            KappaCatalogFormat.FILE_VERSION_ENTRY_LENGTH,
            KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH);
    static final int FIXED_LEAF_PAGE_MAX_LENGTH = PAGE_HEADER_LENGTH
            + (MAX_LEAF_PAGE_ENTRIES * MAX_LEAF_ENTRY_LENGTH);
    static final int SOURCE_KEY_PAGE_MAX_LENGTH = PAGE_HEADER_LENGTH
            + (SOURCE_KEY_SLOT_COUNT * KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH)
            + (MAX_LEAF_PAGE_ENTRIES * (SOURCE_KEY_RECORD_HEADER_LENGTH
            + KappaValidation.MAX_IDENTIFIER_LENGTH
            + DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES));
    static final int STORED_LABEL_RECORD_MAX_LENGTH = STORED_LABEL_RECORD_HEADER_LENGTH
            + (4 * KappaValidation.MAX_IDENTIFIER_LENGTH)
            + (7 * KappaValidation.MAX_REFERENCE_LENGTH)
            + (2 * STORED_LABEL_MAX_REFERENCE_SET_VALUES * (Short.BYTES + KappaValidation.MAX_REFERENCE_LENGTH));
    static final int STORED_LABEL_PAGE_MAX_LENGTH = PAGE_HEADER_LENGTH
            + (STORED_LABEL_SLOT_COUNT * KappaCatalogFormat.STORED_SECURITY_LABEL_ENTRY_LENGTH)
            + (MAX_LEAF_PAGE_ENTRIES * STORED_LABEL_RECORD_MAX_LENGTH);
    static final int CATALOG_PAGE_MAX_LENGTH = Math.max(
            DIRECTORY_PAGE_LENGTH,
            Math.max(FIXED_LEAF_PAGE_MAX_LENGTH, Math.max(SOURCE_KEY_PAGE_MAX_LENGTH, STORED_LABEL_PAGE_MAX_LENGTH)));
    static final int CURRENT_HEADER_LENGTH = 128;
    static final int CURRENT_MAX_LENGTH = 256;
    static final int ROOT_VERSION_OFFSET = 4;
    static final int PAGE_VERSION_OFFSET = 4;
    static final int CURRENT_VERSION_OFFSET = 4;
    static final int ROOT_FINGERPRINT_OFFSET = 192;
    static final int PAGE_FINGERPRINT_OFFSET = 96;
    static final int CURRENT_FINGERPRINT_OFFSET = 96;
    private static final int PAGE_ENTRY_COUNT_OFFSET = 36;
    private static final int PAGE_ENTRY_LENGTH_OFFSET = 40;

    private static final ByteOrder BYTE_ORDER = ByteOrder.BIG_ENDIAN;
    private static final int BYTE_ORDER_MARK = 0x01020304;
    private static final int ROOT_MAGIC = 0x4b534352;
    private static final int PAGE_MAGIC = 0x4b534350;
    private static final int CURRENT_MAGIC = 0x4b534355;
    private static final short FORMAT_VERSION = 4;
    private static final short SOURCE_KEY_RECORD_VERSION = 1;
    private static final short STORED_LABEL_RECORD_VERSION = 1;
    private static final int BASIC_STANDARD_PROFILE = 1;
    private static final int FILE_NAME_BYTES = 64;
    private static final int ID_FIELD_BYTES = KappaValidation.MAX_IDENTIFIER_LENGTH;
    private static final int SOURCE_KEY_EVIDENCE_MAX_BYTES = DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES;
    private static final int FULL_PAYLOAD_CODE = 1;
    private static final int NONE_COMPRESSION_CODE = 0;
    private static final int LABEL_PART_ITEM_ID = 0;
    private static final int LABEL_PART_ITEM_VERSION_ID = 1;
    private static final int LABEL_PART_FILE_ENTRY_ID = 2;
    private static final int LABEL_PART_FILE_VERSION_ID = 3;
    private static final int LABEL_PART_SECURITY_DOMAIN_ID = 4;
    private static final int LABEL_PART_CONFLICT_DOMAIN = 5;
    private static final int LABEL_PART_KEY_REALM = 6;
    private static final int LABEL_PART_ERASURE_BOUNDARY = 7;
    private static final int LABEL_PART_SECURITY_PROFILE = 8;
    private static final int LABEL_PART_RETENTION_HISTORY_PROFILE = 9;
    private static final int LABEL_PART_AUTHORITY_PROFILE = 10;

    private KappaScalableCatalogFormat() {
        throw new AssertionError("No instances of KappaScalableCatalogFormat are allowed.");
    }

    static int bucketForItem(final StoredItemId itemId) {
        Objects.requireNonNull(itemId, "itemId");
        return (int) (stableHash(itemId.value()) & (BUCKET_COUNT - 1));
    }

    static int bucketForSourceKeyHash(final DocumentSourceKeyHash sourceKeyHash) {
        Objects.requireNonNull(sourceKeyHash, "sourceKeyHash");
        return sourceKeyHash.bucket();
    }

    static int slotForItem(final StoredItemId itemId) {
        Objects.requireNonNull(itemId, "itemId");
        return (int) ((stableHash(itemId.value()) >>> 4) & (SLOT_COUNT - 1));
    }

    static int slotForSourceKeyHash(final DocumentSourceKeyHash sourceKeyHash) {
        Objects.requireNonNull(sourceKeyHash, "sourceKeyHash");
        return sourceKeyHash.slot();
    }

    static int bucketForSegment(
            final KappaCatalogGenerationId ownerGenerationId,
            final KappaSourceSegmentId segmentId) {
        return (int) (stableHash(ownerGenerationId.sequence(), segmentId.sequence()) & (BUCKET_COUNT - 1));
    }

    static int slotForSegment(
            final KappaCatalogGenerationId ownerGenerationId,
            final KappaSourceSegmentId segmentId) {
        return (int) ((stableHash(ownerGenerationId.sequence(), segmentId.sequence()) >>> 4) & (SLOT_COUNT - 1));
    }

    static int rootLength(final int descriptorCount) {
        if (descriptorCount < 0 || descriptorCount > ROOT_DIRECTORY_DESCRIPTOR_COUNT) {
            throw new IllegalArgumentException("Kappa scalable catalog root descriptor count is outside the supported bound.");
        }
        return Math.addExact(ROOT_HEADER_LENGTH, Math.multiplyExact(descriptorCount, PAGE_DESCRIPTOR_ENTRY_LENGTH));
    }

    static byte[] encodeRoot(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSha256Fingerprint policyFingerprint,
            final KappaCatalogAccounting accounting,
            final List<KappaCatalogPageDescriptor> directoryPageDescriptors) {
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(generationId, "generationId");
        Objects.requireNonNull(policyFingerprint, "policyFingerprint");
        Objects.requireNonNull(accounting, "accounting");
        final List<KappaCatalogPageDescriptor> descriptors = validateDirectoryDescriptors(
                domainId,
                generationId,
                directoryPageDescriptors);
        final int totalLength = rootLength(descriptors.size());
        final ByteBuffer buffer = ByteBuffer.allocate(totalLength).order(BYTE_ORDER);
        buffer.putInt(ROOT_MAGIC);
        buffer.putShort(FORMAT_VERSION);
        buffer.putShort((short) ROOT_HEADER_LENGTH);
        buffer.putInt(BYTE_ORDER_MARK);
        buffer.putInt(totalLength);
        buffer.putLong(generationId.sequence());
        buffer.putInt(BASIC_STANDARD_PROFILE);
        buffer.putInt(descriptors.size());
        buffer.putInt(PAGE_DESCRIPTOR_ENTRY_LENGTH);
        buffer.putInt(ROOT_HEADER_LENGTH);
        buffer.put(domainBindingBytes(domainId));
        buffer.put(policyFingerprint.bytes());
        putAccounting(buffer, accounting);
        fillZero(buffer, ROOT_FINGERPRINT_OFFSET - buffer.position());
        buffer.put(new byte[KappaSha256Fingerprint.BYTE_LENGTH]);
        fillZero(buffer, ROOT_HEADER_LENGTH - buffer.position());
        for (final KappaCatalogPageDescriptor descriptor : descriptors) {
            encodePageDescriptor(buffer, descriptor);
        }
        final byte[] bytes = buffer.array();
        final KappaSha256Fingerprint fingerprint = fingerprintWithZeroedRange(bytes, ROOT_FINGERPRINT_OFFSET);
        System.arraycopy(fingerprint.bytes(), 0, bytes, ROOT_FINGERPRINT_OFFSET,
                KappaSha256Fingerprint.BYTE_LENGTH);
        return bytes;
    }

    static KappaScalableDomainSnapshot decodeRoot(
            final byte[] bytes,
            final DocumentStoreDomainId expectedDomainId) {
        Objects.requireNonNull(bytes, "bytes");
        Objects.requireNonNull(expectedDomainId, "expectedDomainId");
        if (bytes.length < ROOT_HEADER_LENGTH || bytes.length > ROOT_MAX_LENGTH) {
            throw new IllegalArgumentException("Kappa scalable catalog root length is unsupported or truncated.");
        }
        validateFingerprint(bytes, ROOT_FINGERPRINT_OFFSET, "Kappa scalable catalog root fingerprint mismatch.");
        final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(BYTE_ORDER);
        validateCommonHeader(buffer, ROOT_MAGIC, ROOT_HEADER_LENGTH, bytes.length, "Kappa scalable catalog root");
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(buffer.getLong());
        if (buffer.getInt() != BASIC_STANDARD_PROFILE) {
            throw new IllegalArgumentException("Kappa scalable catalog root profile is unsupported.");
        }
        final int descriptorCount = buffer.getInt();
        if (descriptorCount < 0 || descriptorCount > ROOT_DIRECTORY_DESCRIPTOR_COUNT) {
            throw new IllegalArgumentException("Kappa scalable catalog root descriptor count is outside the supported bound.");
        }
        if (buffer.getInt() != PAGE_DESCRIPTOR_ENTRY_LENGTH) {
            throw new IllegalArgumentException("Kappa scalable catalog root descriptor length is unsupported.");
        }
        if (buffer.getInt() != ROOT_HEADER_LENGTH) {
            throw new IllegalArgumentException("Kappa scalable catalog root descriptor offset is invalid.");
        }
        validateFingerprintField(
                buffer,
                KappaSha256Fingerprint.fromBytes(KappaCatalogFormat.domainBindingBytes(expectedDomainId)),
                "Kappa scalable catalog root domain binding is inconsistent.");
        final byte[] policyBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(policyBytes);
        final KappaSha256Fingerprint policyFingerprint = KappaSha256Fingerprint.fromBytes(policyBytes);
        final KappaCatalogAccounting accounting = readAccounting(buffer);
        buffer.position(ROOT_FINGERPRINT_OFFSET);
        final byte[] rootFingerprintBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(rootFingerprintBytes);
        validateZeroPadding(buffer, ROOT_HEADER_LENGTH, "Kappa scalable catalog root reserved fields must be zero.");
        final ArrayList<KappaCatalogPageDescriptor> descriptors = new ArrayList<>(descriptorCount);
        for (int index = 0; index < descriptorCount; index++) {
            descriptors.add(decodePageDescriptor(buffer, expectedDomainId, generationId, true));
        }
        if (buffer.hasRemaining()) {
            throw new IllegalArgumentException("Kappa scalable catalog root contains trailing bytes.");
        }
        return new KappaScalableDomainSnapshot(
                expectedDomainId,
                generationId,
                policyFingerprint,
                KappaSha256Fingerprint.fromBytes(rootFingerprintBytes),
                accounting,
                descriptors);
    }

    static byte[] encodeCurrentPointer(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSha256Fingerprint rootFingerprint) {
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(generationId, "generationId");
        Objects.requireNonNull(rootFingerprint, "rootFingerprint");
        final byte[] generationFileBytes = generationId.fileName().getBytes(StandardCharsets.UTF_8);
        final int totalLength = Math.addExact(CURRENT_HEADER_LENGTH, generationFileBytes.length);
        if (totalLength > CURRENT_MAX_LENGTH) {
            throw new IllegalArgumentException("Kappa scalable current pointer length is outside the supported bound.");
        }
        final ByteBuffer buffer = ByteBuffer.allocate(totalLength).order(BYTE_ORDER);
        buffer.putInt(CURRENT_MAGIC);
        buffer.putShort(FORMAT_VERSION);
        buffer.putShort((short) CURRENT_HEADER_LENGTH);
        buffer.putInt(BYTE_ORDER_MARK);
        buffer.putInt(totalLength);
        buffer.putLong(generationId.sequence());
        buffer.putInt(generationFileBytes.length);
        buffer.putInt(0);
        buffer.put(domainBindingBytes(domainId));
        fillZero(buffer, CURRENT_FINGERPRINT_OFFSET - buffer.position());
        buffer.put(rootFingerprint.bytes());
        buffer.put(generationFileBytes);
        return buffer.array();
    }

    static CurrentPointer decodeCurrentPointer(
            final byte[] bytes,
            final DocumentStoreDomainId expectedDomainId) {
        Objects.requireNonNull(bytes, "bytes");
        Objects.requireNonNull(expectedDomainId, "expectedDomainId");
        if (bytes.length < CURRENT_HEADER_LENGTH || bytes.length > CURRENT_MAX_LENGTH) {
            throw new IllegalArgumentException("Kappa scalable current pointer length is unsupported or truncated.");
        }
        final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(BYTE_ORDER);
        validateCommonHeader(buffer, CURRENT_MAGIC, CURRENT_HEADER_LENGTH, bytes.length, "Kappa scalable current pointer");
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(buffer.getLong());
        final int generationFileNameLength = buffer.getInt();
        if (buffer.getInt() != 0) {
            throw new IllegalArgumentException("Kappa scalable current pointer reserved fields must be zero.");
        }
        validateFingerprintField(
                buffer,
                KappaSha256Fingerprint.fromBytes(KappaCatalogFormat.domainBindingBytes(expectedDomainId)),
                "Kappa scalable current pointer domain binding is inconsistent.");
        buffer.position(CURRENT_FINGERPRINT_OFFSET);
        final byte[] rootFingerprintBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(rootFingerprintBytes);
        final int expectedLength = Math.addExact(CURRENT_HEADER_LENGTH, generationFileNameLength);
        if (expectedLength != bytes.length) {
            throw new IllegalArgumentException("Kappa scalable current pointer generation file name length is invalid.");
        }
        final byte[] fileNameBytes = new byte[generationFileNameLength];
        buffer.get(fileNameBytes);
        final String generationFileName = new String(fileNameBytes, StandardCharsets.UTF_8);
        if (!KappaCatalogGenerationId.parseFileName(generationFileName).equals(generationId)) {
            throw new IllegalArgumentException("Kappa scalable current pointer generation file name is inconsistent.");
        }
        return new CurrentPointer(
                generationId,
                generationFileName,
                KappaSha256Fingerprint.fromBytes(rootFingerprintBytes));
    }

    static byte[] encodeDirectoryPage(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId ownerGenerationId,
            final KappaCatalogPageKind kind,
            final int bucket,
            final List<KappaCatalogPageDescriptor> leafDescriptors) {
        final KappaCatalogPageDescriptor[] slots = new KappaCatalogPageDescriptor[SLOT_COUNT];
        for (final KappaCatalogPageDescriptor descriptor : leafDescriptors) {
            if (descriptor.kind() != kind || descriptor.bucket() != bucket || descriptor.slot() < 0) {
                throw new IllegalArgumentException("Kappa catalog directory page leaf descriptor is inconsistent.");
            }
            slots[descriptor.slot()] = descriptor;
        }
        final ByteBuffer buffer = pageHeader(
                domainId,
                ownerGenerationId,
                kind,
                bucket,
                KappaCatalogPageDescriptor.DIRECTORY_SLOT,
                DIRECTORY_PAGE_ENTRY_COUNT,
                PAGE_DESCRIPTOR_ENTRY_LENGTH,
                DIRECTORY_PAGE_LENGTH,
                null);
        for (int index = 0; index < SLOT_COUNT; index++) {
            if (slots[index] == null) {
                encodeEmptyPageDescriptor(buffer);
            } else {
                encodePageDescriptor(buffer, slots[index]);
            }
        }
        return finishPage(buffer.array());
    }

    static List<KappaCatalogPageDescriptor> decodeDirectoryPage(
            final byte[] bytes,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) {
        final ByteBuffer buffer = pagePayload(bytes, domainId, descriptor, DIRECTORY_PAGE_ENTRY_COUNT,
                PAGE_DESCRIPTOR_ENTRY_LENGTH);
        final ArrayList<KappaCatalogPageDescriptor> descriptors = new ArrayList<>();
        for (int index = 0; index < SLOT_COUNT; index++) {
        final KappaCatalogPageDescriptor leaf = decodePageDescriptor(
                    buffer,
                    domainId,
                    descriptor.selectingGenerationId(),
                    false);
            if (leaf != null) {
                if (leaf.kind() != descriptor.kind() || leaf.bucket() != descriptor.bucket() || leaf.slot() != index) {
                    throw new IllegalArgumentException("Kappa catalog directory page leaf descriptor is inconsistent.");
                }
                descriptors.add(leaf.reselectedBy(descriptor.selectingGenerationId()));
            }
        }
        return List.copyOf(descriptors);
    }

    static byte[] encodeSegmentPage(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId ownerGenerationId,
            final int bucket,
            final int slot,
            final List<KappaCatalogSegmentEntry> entries,
            final KappaCatalogPageDescriptor nextPageDescriptor) {
        final ByteBuffer buffer = pageHeader(
                domainId,
                ownerGenerationId,
                KappaCatalogPageKind.SEGMENTS,
                bucket,
                slot,
                entries.size(),
                KappaCatalogFormat.SEGMENT_ENTRY_LENGTH,
                PAGE_HEADER_LENGTH + Math.multiplyExact(entries.size(), KappaCatalogFormat.SEGMENT_ENTRY_LENGTH),
                nextPageDescriptor);
        for (final KappaCatalogSegmentEntry entry : entries) {
            encodeSegmentEntry(buffer, entry);
        }
        return finishPage(buffer.array());
    }

    static List<KappaCatalogSegmentEntry> decodeSegmentPage(
            final byte[] bytes,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) {
        final ByteBuffer buffer = pagePayload(bytes, domainId, descriptor, descriptor.entryCount(),
                KappaCatalogFormat.SEGMENT_ENTRY_LENGTH);
        final ArrayList<KappaCatalogSegmentEntry> entries = new ArrayList<>(descriptor.entryCount());
        for (int index = 0; index < descriptor.entryCount(); index++) {
            entries.add(decodeSegmentEntry(buffer, domainId, descriptor.selectingGenerationId()));
        }
        return List.copyOf(entries);
    }

    static byte[] encodeItemPage(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId ownerGenerationId,
            final int bucket,
            final int slot,
            final List<KappaCatalogItemEntry> entries,
            final KappaCatalogPageDescriptor nextPageDescriptor) {
        final ByteBuffer buffer = pageHeader(
                domainId,
                ownerGenerationId,
                KappaCatalogPageKind.CURRENT_ITEMS,
                bucket,
                slot,
                entries.size(),
                KappaCatalogFormat.ITEM_ENTRY_LENGTH,
                PAGE_HEADER_LENGTH + Math.multiplyExact(entries.size(), KappaCatalogFormat.ITEM_ENTRY_LENGTH),
                nextPageDescriptor);
        for (final KappaCatalogItemEntry entry : entries) {
            encodeItemEntry(buffer, entry);
        }
        return finishPage(buffer.array());
    }

    static List<KappaCatalogItemEntry> decodeItemPage(
            final byte[] bytes,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) {
        final ByteBuffer buffer = pagePayload(bytes, domainId, descriptor, descriptor.entryCount(),
                KappaCatalogFormat.ITEM_ENTRY_LENGTH);
        final ArrayList<KappaCatalogItemEntry> entries = new ArrayList<>(descriptor.entryCount());
        for (int index = 0; index < descriptor.entryCount(); index++) {
            entries.add(decodeItemEntry(buffer, domainId));
        }
        return List.copyOf(entries);
    }

    static byte[] encodeItemVersionPage(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId ownerGenerationId,
            final int bucket,
            final int slot,
            final List<KappaCatalogItemVersionEntry> entries,
            final KappaCatalogPageDescriptor nextPageDescriptor) {
        final ByteBuffer buffer = pageHeader(
                domainId,
                ownerGenerationId,
                KappaCatalogPageKind.ITEM_VERSIONS,
                bucket,
                slot,
                entries.size(),
                KappaCatalogFormat.ITEM_VERSION_ENTRY_LENGTH,
                PAGE_HEADER_LENGTH + Math.multiplyExact(entries.size(), KappaCatalogFormat.ITEM_VERSION_ENTRY_LENGTH),
                nextPageDescriptor);
        for (final KappaCatalogItemVersionEntry entry : entries) {
            encodeItemVersionEntry(buffer, entry);
        }
        return finishPage(buffer.array());
    }

    static List<KappaCatalogItemVersionEntry> decodeItemVersionPage(
            final byte[] bytes,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) {
        final ByteBuffer buffer = pagePayload(bytes, domainId, descriptor, descriptor.entryCount(),
                KappaCatalogFormat.ITEM_VERSION_ENTRY_LENGTH);
        final ArrayList<KappaCatalogItemVersionEntry> entries = new ArrayList<>(descriptor.entryCount());
        for (int index = 0; index < descriptor.entryCount(); index++) {
            entries.add(decodeItemVersionEntry(buffer, domainId, descriptor.selectingGenerationId()));
        }
        return List.copyOf(entries);
    }

    static byte[] encodeFileVersionPage(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId ownerGenerationId,
            final int bucket,
            final int slot,
            final List<KappaCatalogFileVersionEntry> entries,
            final KappaCatalogPageDescriptor nextPageDescriptor) {
        final ByteBuffer buffer = pageHeader(
                domainId,
                ownerGenerationId,
                KappaCatalogPageKind.FILE_VERSIONS,
                bucket,
                slot,
                entries.size(),
                KappaCatalogFormat.FILE_VERSION_ENTRY_LENGTH,
                PAGE_HEADER_LENGTH + Math.multiplyExact(entries.size(), KappaCatalogFormat.FILE_VERSION_ENTRY_LENGTH),
                nextPageDescriptor);
        for (final KappaCatalogFileVersionEntry entry : entries) {
            encodeFileVersionEntry(buffer, entry);
        }
        return finishPage(buffer.array());
    }

    static List<KappaCatalogFileVersionEntry> decodeFileVersionPage(
            final byte[] bytes,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) {
        final ByteBuffer buffer = pagePayload(bytes, domainId, descriptor, descriptor.entryCount(),
                KappaCatalogFormat.FILE_VERSION_ENTRY_LENGTH);
        final ArrayList<KappaCatalogFileVersionEntry> entries = new ArrayList<>(descriptor.entryCount());
        for (int index = 0; index < descriptor.entryCount(); index++) {
            entries.add(decodeFileVersionEntry(buffer, domainId));
        }
        return List.copyOf(entries);
    }

    static byte[] encodeSourceKeyPage(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId ownerGenerationId,
            final int bucket,
            final int slot,
            final List<KappaSourceKeyCatalogEntry> entries,
            final KappaCatalogPageDescriptor nextPageDescriptor) {
        Objects.requireNonNull(entries, "entries");
        final byte[][] canonicalBytes = new byte[entries.size()][];
        final byte[][] itemIdBytes = new byte[entries.size()][];
        final int[] recordOffsets = new int[entries.size()];
        final int[] recordLengths = new int[entries.size()];
        int recordsLength = 0;
        for (int index = 0; index < entries.size(); index++) {
            canonicalBytes[index] = entries.get(index).sourceKey().canonicalBytes();
            itemIdBytes[index] = entries.get(index).itemId().value().getBytes(StandardCharsets.UTF_8);
            if (itemIdBytes[index].length <= 0 || itemIdBytes[index].length > ID_FIELD_BYTES) {
                throw new IllegalArgumentException("Catalog source-key item id length is outside the supported bound.");
            }
            recordOffsets[index] = recordsLength;
            recordLengths[index] = Math.addExact(
                    SOURCE_KEY_RECORD_HEADER_LENGTH,
                    Math.addExact(itemIdBytes[index].length, canonicalBytes[index].length));
            recordsLength = Math.addExact(recordsLength, recordLengths[index]);
        }
        final int slotTableLength = Math.multiplyExact(
                SOURCE_KEY_SLOT_COUNT,
                KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH);
        final int totalLength = Math.addExact(
                Math.addExact(PAGE_HEADER_LENGTH, slotTableLength),
                recordsLength);
        final ByteBuffer buffer = pageHeader(
                domainId,
                ownerGenerationId,
                KappaCatalogPageKind.SOURCE_KEYS,
                bucket,
                slot,
                SOURCE_KEY_SLOT_COUNT,
                KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH,
                totalLength,
                nextPageDescriptor);
        buffer.putLong(entries.isEmpty() ? 0L : 1L);
        for (int index = 0; index < entries.size(); index++) {
            final int nextRecordOffsetPlusOne = index + 1 == entries.size() ? 0 : recordOffsets[index + 1] + 1;
            encodeSourceKeyRecord(
                    buffer,
                    entries.get(index),
                    canonicalBytes[index],
                    itemIdBytes[index],
                    recordLengths[index],
                    nextRecordOffsetPlusOne);
        }
        return finishPage(buffer.array());
    }

    static List<KappaSourceKeyCatalogEntry> decodeSourceKeyPage(
            final byte[] bytes,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) {
        final ByteBuffer buffer = pagePayload(bytes, domainId, descriptor, SOURCE_KEY_SLOT_COUNT,
                KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH);
        final long firstRecordOffsetPlusOne = buffer.getLong();
        final int recordAreaStart = Math.addExact(
                PAGE_HEADER_LENGTH,
                Math.multiplyExact(SOURCE_KEY_SLOT_COUNT, KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH));
        final int recordAreaLength = bytes.length - recordAreaStart;
        if (recordAreaLength < 0) {
            throw new IllegalArgumentException("Kappa catalog source-key record area is truncated.");
        }
        if (firstRecordOffsetPlusOne == 0L) {
            if (recordAreaLength != 0) {
                throw new IllegalArgumentException("Kappa catalog source-key page contains unreachable records.");
            }
            return List.of();
        }
        if (firstRecordOffsetPlusOne < 0L || firstRecordOffsetPlusOne > recordAreaLength) {
            throw new IllegalArgumentException("Kappa catalog source-key slot offset is outside the supported bound.");
        }
        final ArrayList<KappaSourceKeyCatalogEntry> entries = new ArrayList<>();
        final boolean[] occupied = new boolean[recordAreaLength];
        int recordOffset = Math.toIntExact(firstRecordOffsetPlusOne - 1L);
        int visited = 0;
        while (recordOffset >= 0) {
            if (visited >= MAX_LEAF_PAGE_ENTRIES) {
                throw new IllegalArgumentException("Kappa catalog source-key record chain is outside the supported bound.");
            }
            final SourceKeyDecodedRecord decodedRecord = decodeSourceKeyRecord(
                    bytes,
                    domainId,
                    recordAreaStart,
                    recordAreaLength,
                    recordOffset,
                    occupied);
            entries.add(decodedRecord.entry());
            if (decodedRecord.nextRecordOffsetPlusOne() == 0) {
                recordOffset = -1;
            } else {
                if (decodedRecord.nextRecordOffsetPlusOne() < 0
                        || decodedRecord.nextRecordOffsetPlusOne() > recordAreaLength) {
                    throw new IllegalArgumentException(
                            "Kappa catalog source-key next-record offset is outside the supported bound.");
                }
                recordOffset = decodedRecord.nextRecordOffsetPlusOne() - 1;
            }
            visited++;
        }
        validateAllSourceKeyRecordBytesReachable(occupied);
        return List.copyOf(entries);
    }

    static byte[] encodeStoredSecurityLabelPage(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId ownerGenerationId,
            final int bucket,
            final int slot,
            final List<KappaStoredSecurityLabelEntry> entries,
            final KappaCatalogPageDescriptor nextPageDescriptor) {
        Objects.requireNonNull(entries, "entries");
        final byte[][][] recordParts = new byte[entries.size()][][];
        final int[] recordOffsets = new int[entries.size()];
        final int[] recordLengths = new int[entries.size()];
        int recordsLength = 0;
        for (int index = 0; index < entries.size(); index++) {
            recordParts[index] = storedLabelRecordParts(entries.get(index));
            recordOffsets[index] = recordsLength;
            recordLengths[index] = storedLabelRecordLength(entries.get(index), recordParts[index]);
            recordsLength = Math.addExact(recordsLength, recordLengths[index]);
        }
        final int slotTableLength = Math.multiplyExact(
                STORED_LABEL_SLOT_COUNT,
                KappaCatalogFormat.STORED_SECURITY_LABEL_ENTRY_LENGTH);
        final int totalLength = Math.addExact(Math.addExact(PAGE_HEADER_LENGTH, slotTableLength), recordsLength);
        final ByteBuffer buffer = pageHeader(
                domainId,
                ownerGenerationId,
                KappaCatalogPageKind.STORED_LABELS,
                bucket,
                slot,
                STORED_LABEL_SLOT_COUNT,
                KappaCatalogFormat.STORED_SECURITY_LABEL_ENTRY_LENGTH,
                totalLength,
                nextPageDescriptor);
        buffer.putLong(entries.isEmpty() ? 0L : 1L);
        for (int index = 0; index < entries.size(); index++) {
            final int nextRecordOffsetPlusOne = index + 1 == entries.size() ? 0 : recordOffsets[index + 1] + 1;
            encodeStoredSecurityLabelRecord(
                    buffer,
                    entries.get(index),
                    recordParts[index],
                    recordLengths[index],
                    nextRecordOffsetPlusOne);
        }
        return finishPage(buffer.array());
    }

    static List<KappaStoredSecurityLabelEntry> decodeStoredSecurityLabelPage(
            final byte[] bytes,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) {
        final ByteBuffer buffer = pagePayload(bytes, domainId, descriptor, STORED_LABEL_SLOT_COUNT,
                KappaCatalogFormat.STORED_SECURITY_LABEL_ENTRY_LENGTH);
        final long firstRecordOffsetPlusOne = buffer.getLong();
        final int recordAreaStart = Math.addExact(
                PAGE_HEADER_LENGTH,
                Math.multiplyExact(STORED_LABEL_SLOT_COUNT, KappaCatalogFormat.STORED_SECURITY_LABEL_ENTRY_LENGTH));
        final int recordAreaLength = bytes.length - recordAreaStart;
        if (recordAreaLength < 0) {
            throw new IllegalArgumentException("Kappa stored-label record area is truncated.");
        }
        if (firstRecordOffsetPlusOne == 0L) {
            if (recordAreaLength != 0) {
                throw new IllegalArgumentException("Kappa stored-label page contains unreachable records.");
            }
            return List.of();
        }
        if (firstRecordOffsetPlusOne < 0L || firstRecordOffsetPlusOne > recordAreaLength) {
            throw new IllegalArgumentException("Kappa stored-label slot offset is outside the supported bound.");
        }
        final ArrayList<KappaStoredSecurityLabelEntry> entries = new ArrayList<>();
        final boolean[] occupied = new boolean[recordAreaLength];
        int recordOffset = Math.toIntExact(firstRecordOffsetPlusOne - 1L);
        int visited = 0;
        while (recordOffset >= 0) {
            if (visited >= MAX_LEAF_PAGE_ENTRIES) {
                throw new IllegalArgumentException("Kappa stored-label record chain is outside the supported bound.");
            }
            final StoredLabelDecodedRecord decodedRecord = decodeStoredSecurityLabelRecord(
                    bytes,
                    domainId,
                    recordAreaStart,
                    recordAreaLength,
                    recordOffset,
                    occupied);
            entries.add(decodedRecord.entry());
            if (decodedRecord.nextRecordOffsetPlusOne() == 0) {
                recordOffset = -1;
            } else {
                if (decodedRecord.nextRecordOffsetPlusOne() < 0
                        || decodedRecord.nextRecordOffsetPlusOne() > recordAreaLength) {
                    throw new IllegalArgumentException(
                            "Kappa stored-label next-record offset is outside the supported bound.");
                }
                recordOffset = decodedRecord.nextRecordOffsetPlusOne() - 1;
            }
            visited++;
        }
        validateAllStoredLabelRecordBytesReachable(occupied);
        validateUniqueStoredLabelBindings(entries);
        return List.copyOf(entries);
    }

    static KappaSha256Fingerprint fingerprint(final byte[] bytes, final int fingerprintOffset) {
        return fingerprintWithZeroedRange(bytes, fingerprintOffset);
    }

    static int encodedPageEntryCount(final byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length < PAGE_HEADER_LENGTH) {
            throw new IllegalArgumentException("Kappa catalog page is truncated.");
        }
        return ByteBuffer.wrap(bytes).order(BYTE_ORDER).getInt(PAGE_ENTRY_COUNT_OFFSET);
    }

    static int encodedPageEntryLength(final byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length < PAGE_HEADER_LENGTH) {
            throw new IllegalArgumentException("Kappa catalog page is truncated.");
        }
        return ByteBuffer.wrap(bytes).order(BYTE_ORDER).getInt(PAGE_ENTRY_LENGTH_OFFSET);
    }

    private static ByteBuffer pageHeader(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId ownerGenerationId,
            final KappaCatalogPageKind kind,
            final int bucket,
            final int slot,
            final int entryCount,
            final int entryLength,
            final int totalLength,
            final KappaCatalogPageDescriptor nextPageDescriptor) {
        if (entryCount < 0 || entryCount > (slot == KappaCatalogPageDescriptor.DIRECTORY_SLOT
                ? DIRECTORY_PAGE_ENTRY_COUNT : MAX_LEAF_PAGE_ENTRIES)) {
            throw new IllegalArgumentException("Kappa catalog page entry count is outside the supported bound.");
        }
        if (totalLength < PAGE_HEADER_LENGTH || totalLength > CATALOG_PAGE_MAX_LENGTH) {
            throw new IllegalArgumentException("Kappa catalog page length is outside the supported bound.");
        }
        final ByteBuffer buffer = ByteBuffer.allocate(totalLength).order(BYTE_ORDER);
        buffer.putInt(PAGE_MAGIC);
        buffer.putShort(FORMAT_VERSION);
        buffer.putShort((short) PAGE_HEADER_LENGTH);
        buffer.putInt(BYTE_ORDER_MARK);
        buffer.putInt(totalLength);
        buffer.putLong(ownerGenerationId.sequence());
        buffer.putInt(kind.code());
        buffer.putInt(bucket);
        buffer.putInt(slot);
        buffer.putInt(entryCount);
        buffer.putInt(entryLength);
        buffer.putInt(PAGE_HEADER_LENGTH);
        buffer.put(domainBindingBytes(domainId));
        fillZero(buffer, PAGE_FINGERPRINT_OFFSET - buffer.position());
        buffer.put(new byte[KappaSha256Fingerprint.BYTE_LENGTH]);
        if (nextPageDescriptor == null) {
            encodeEmptyPageDescriptor(buffer);
        } else {
            if (slot == KappaCatalogPageDescriptor.DIRECTORY_SLOT
                    || nextPageDescriptor.kind() != kind
                    || nextPageDescriptor.bucket() != bucket
                    || nextPageDescriptor.slot() != slot) {
                throw new IllegalArgumentException("Kappa catalog overflow page descriptor is inconsistent.");
            }
            encodePageDescriptor(buffer, nextPageDescriptor);
        }
        fillZero(buffer, PAGE_HEADER_LENGTH - buffer.position());
        return buffer;
    }

    private static ByteBuffer pagePayload(
            final byte[] bytes,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor,
            final int expectedEntryCount,
            final int expectedEntryLength) {
        Objects.requireNonNull(bytes, "bytes");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(descriptor, "descriptor");
        if (bytes.length < PAGE_HEADER_LENGTH || bytes.length > CATALOG_PAGE_MAX_LENGTH) {
            throw new IllegalArgumentException("Kappa catalog page length is unsupported or truncated.");
        }
        validateFingerprint(bytes, PAGE_FINGERPRINT_OFFSET, "Kappa catalog page fingerprint mismatch.");
        if (!KappaSha256Fingerprint.digest(bytes).equals(descriptor.pageFingerprint())) {
            throw new IllegalArgumentException("Kappa catalog page descriptor fingerprint is inconsistent.");
        }
        if (bytes.length != descriptor.artifactLength()) {
            throw new IllegalArgumentException("Kappa catalog page descriptor length is inconsistent.");
        }
        if (bytes.length != descriptor.artifactLength()) {
            throw new IllegalArgumentException("Kappa catalog page descriptor length is inconsistent.");
        }
        final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(BYTE_ORDER);
        validateCommonHeader(buffer, PAGE_MAGIC, PAGE_HEADER_LENGTH, bytes.length, "Kappa catalog page");
        final KappaCatalogGenerationId ownerGenerationId = new KappaCatalogGenerationId(buffer.getLong());
        final KappaCatalogPageKind kind = KappaCatalogPageKind.fromCode(buffer.getInt());
        final int bucket = buffer.getInt();
        final int slot = buffer.getInt();
        final int entryCount = buffer.getInt();
        final int entryLength = buffer.getInt();
        if (buffer.getInt() != PAGE_HEADER_LENGTH) {
            throw new IllegalArgumentException("Kappa catalog page entry offset is invalid.");
        }
        validateFingerprintField(
                buffer,
                KappaSha256Fingerprint.fromBytes(KappaCatalogFormat.domainBindingBytes(domainId)),
                "Kappa catalog page domain binding is inconsistent.");
        if (!ownerGenerationId.equals(descriptor.ownerGenerationId())
                || kind != descriptor.kind()
                || bucket != descriptor.bucket()
                || slot != descriptor.slot()
                || entryCount != expectedEntryCount
                || entryCount != descriptor.entryCount()
                || entryLength != expectedEntryLength
                || entryLength != descriptor.entryLength()) {
            throw new IllegalArgumentException("Kappa catalog page descriptor binding is inconsistent.");
        }
        buffer.position(PAGE_FINGERPRINT_OFFSET + KappaSha256Fingerprint.BYTE_LENGTH);
        final KappaCatalogPageDescriptor nextPageDescriptor = decodePageDescriptor(
                buffer,
                domainId,
                descriptor.selectingGenerationId(),
                false);
        if (nextPageDescriptor != null
                && (slot == KappaCatalogPageDescriptor.DIRECTORY_SLOT
                || nextPageDescriptor.kind() != kind
                || nextPageDescriptor.bucket() != bucket
                || nextPageDescriptor.slot() != slot)) {
            throw new IllegalArgumentException("Kappa catalog page overflow descriptor is inconsistent.");
        }
        validateZeroPadding(buffer, PAGE_HEADER_LENGTH, "Kappa catalog page reserved fields must be zero.");
        return buffer;
    }

    static KappaCatalogPageDescriptor decodeNextPageDescriptor(
            final byte[] bytes,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) {
        Objects.requireNonNull(bytes, "bytes");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(descriptor, "descriptor");
        if (bytes.length < PAGE_HEADER_LENGTH || bytes.length > CATALOG_PAGE_MAX_LENGTH) {
            throw new IllegalArgumentException("Kappa catalog page length is unsupported or truncated.");
        }
        validateFingerprint(bytes, PAGE_FINGERPRINT_OFFSET, "Kappa catalog page fingerprint mismatch.");
        if (!KappaSha256Fingerprint.digest(bytes).equals(descriptor.pageFingerprint())) {
            throw new IllegalArgumentException("Kappa catalog page descriptor fingerprint is inconsistent.");
        }
        final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(BYTE_ORDER);
        validateCommonHeader(buffer, PAGE_MAGIC, PAGE_HEADER_LENGTH, bytes.length, "Kappa catalog page");
        final KappaCatalogGenerationId ownerGenerationId = new KappaCatalogGenerationId(buffer.getLong());
        final KappaCatalogPageKind kind = KappaCatalogPageKind.fromCode(buffer.getInt());
        final int bucket = buffer.getInt();
        final int slot = buffer.getInt();
        final int entryCount = buffer.getInt();
        final int entryLength = buffer.getInt();
        if (buffer.getInt() != PAGE_HEADER_LENGTH) {
            throw new IllegalArgumentException("Kappa catalog page entry offset is invalid.");
        }
        validateFingerprintField(
                buffer,
                KappaSha256Fingerprint.fromBytes(KappaCatalogFormat.domainBindingBytes(domainId)),
                "Kappa catalog page domain binding is inconsistent.");
        if (!ownerGenerationId.equals(descriptor.ownerGenerationId())
                || kind != descriptor.kind()
                || bucket != descriptor.bucket()
                || slot != descriptor.slot()
                || entryCount != descriptor.entryCount()
                || entryLength != descriptor.entryLength()) {
            throw new IllegalArgumentException("Kappa catalog page descriptor binding is inconsistent.");
        }
        buffer.position(PAGE_FINGERPRINT_OFFSET + KappaSha256Fingerprint.BYTE_LENGTH);
        final KappaCatalogPageDescriptor nextPage = decodePageDescriptor(
                buffer,
                domainId,
                descriptor.selectingGenerationId(),
                false);
        validateZeroPadding(buffer, PAGE_HEADER_LENGTH, "Kappa catalog page reserved fields must be zero.");
        return nextPage;
    }

    private static byte[] finishPage(final byte[] bytes) {
        final KappaSha256Fingerprint fingerprint = fingerprintWithZeroedRange(bytes, PAGE_FINGERPRINT_OFFSET);
        System.arraycopy(fingerprint.bytes(), 0, bytes, PAGE_FINGERPRINT_OFFSET,
                KappaSha256Fingerprint.BYTE_LENGTH);
        return bytes;
    }

    private static void putAccounting(final ByteBuffer buffer, final KappaCatalogAccounting accounting) {
        buffer.putLong(accounting.currentItemCount());
        buffer.putLong(accounting.retainedItemVersionCount());
        buffer.putLong(accounting.retainedFileVersionCount());
        buffer.putLong(accounting.sourceSegmentArtifactCount());
        buffer.putLong(accounting.currentPayloadBytes());
        buffer.putLong(accounting.retainedPayloadBytes());
        buffer.putLong(accounting.catalogArtifactBytes());
        buffer.putLong(accounting.currentFileCount());
        buffer.putLong(accounting.sourcePayloadRecordCount());
    }

    private static KappaCatalogAccounting readAccounting(final ByteBuffer buffer) {
        return new KappaCatalogAccounting(
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong());
    }

    private static List<KappaCatalogPageDescriptor> validateDirectoryDescriptors(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final List<KappaCatalogPageDescriptor> descriptors) {
        Objects.requireNonNull(descriptors, "descriptors");
        final ArrayList<KappaCatalogPageDescriptor> copy = new ArrayList<>(descriptors.size());
        for (final KappaCatalogPageDescriptor descriptor : descriptors) {
            final KappaCatalogPageDescriptor checked = Objects.requireNonNull(descriptor, "descriptors entry");
            if (!checked.domainId().equals(domainId)
                    || !checked.selectingGenerationId().equals(generationId)
                    || checked.slot() != KappaCatalogPageDescriptor.DIRECTORY_SLOT) {
                throw new IllegalArgumentException("Kappa catalog root directory descriptor is inconsistent.");
            }
            for (final KappaCatalogPageDescriptor previous : copy) {
                if (previous.kind() == checked.kind() && previous.bucket() == checked.bucket()) {
                    throw new IllegalArgumentException("Kappa catalog root contains a duplicate directory descriptor.");
                }
            }
            copy.add(checked);
        }
        return List.copyOf(copy);
    }

    private static void encodePageDescriptor(final ByteBuffer buffer, final KappaCatalogPageDescriptor descriptor) {
        final int start = buffer.position();
        buffer.putInt(descriptor.kind().code());
        buffer.putInt(descriptor.bucket());
        buffer.putInt(descriptor.slot());
        buffer.putInt(descriptor.entryCount());
        buffer.putInt(descriptor.entryLength());
        buffer.putLong(descriptor.selectingGenerationId().sequence());
        buffer.putLong(descriptor.ownerGenerationId().sequence());
        buffer.putLong(descriptor.artifactLength());
        buffer.putInt(utf8Length(descriptor.fileName(), FILE_NAME_BYTES, "Kappa catalog page file name"));
        buffer.putInt(0);
        buffer.put(descriptor.pageFingerprint().bytes());
        putFixedUtf8(buffer, descriptor.fileName(), FILE_NAME_BYTES, "Kappa catalog page file name");
        fillZero(buffer, start + PAGE_DESCRIPTOR_ENTRY_LENGTH - buffer.position());
    }

    private static void encodeEmptyPageDescriptor(final ByteBuffer buffer) {
        fillZero(buffer, PAGE_DESCRIPTOR_ENTRY_LENGTH);
    }

    private static KappaCatalogPageDescriptor decodePageDescriptor(
            final ByteBuffer buffer,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId selectingGenerationId,
            final boolean required) {
        final int start = buffer.position();
        boolean empty = true;
        for (int index = 0; index < PAGE_DESCRIPTOR_ENTRY_LENGTH; index++) {
            if (buffer.get(start + index) != 0) {
                empty = false;
                break;
            }
        }
        if (empty) {
            buffer.position(start + PAGE_DESCRIPTOR_ENTRY_LENGTH);
            if (required) {
                throw new IllegalArgumentException("Kappa catalog root contains an empty required descriptor.");
            }
            return null;
        }
        final KappaCatalogPageKind kind = KappaCatalogPageKind.fromCode(buffer.getInt());
        final int bucket = buffer.getInt();
        final int slot = buffer.getInt();
        final int entryCount = buffer.getInt();
        final int entryLength = buffer.getInt();
        final KappaCatalogGenerationId actualSelectingGeneration = new KappaCatalogGenerationId(buffer.getLong());
        final KappaCatalogGenerationId ownerGeneration = new KappaCatalogGenerationId(buffer.getLong());
        final long artifactLength = buffer.getLong();
        final int fileNameLength = buffer.getInt();
        if (buffer.getInt() != 0) {
            throw new IllegalArgumentException("Kappa catalog page descriptor reserved fields must be zero.");
        }
        final byte[] fingerprintBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(fingerprintBytes);
        final String fileName = readFixedUtf8(buffer, fileNameLength, FILE_NAME_BYTES, "Kappa catalog page file name");
        validateZeroPadding(
                buffer,
                start + PAGE_DESCRIPTOR_ENTRY_LENGTH,
                "Kappa catalog page descriptor reserved fields must be zero.");
        if (required && !actualSelectingGeneration.equals(selectingGenerationId)) {
            throw new IllegalArgumentException("Kappa catalog page descriptor selecting generation is inconsistent.");
        }
        return new KappaCatalogPageDescriptor(
                domainId,
                selectingGenerationId,
                ownerGeneration,
                kind,
                bucket,
                slot,
                entryCount,
                entryLength,
                artifactLength,
                fileName,
                KappaSha256Fingerprint.fromBytes(fingerprintBytes));
    }

    private static void encodeSegmentEntry(final ByteBuffer buffer, final KappaCatalogSegmentEntry entry) {
        final int start = buffer.position();
        buffer.putLong(entry.segmentId().sequence());
        buffer.putLong(entry.catalogGenerationId().sequence());
        buffer.putLong(entry.segmentOwnerGenerationId().sequence());
        buffer.putLong(entry.artifactLength());
        buffer.putInt(entry.recordCount());
        buffer.putShort((short) entry.segmentFormatVersion());
        buffer.putShort((short) utf8Length(entry.fileName(), 64, "Catalog segment file name"));
        buffer.putInt(0);
        buffer.put(entry.segmentFingerprint().bytes());
        buffer.put(entry.domainBindingFingerprint().bytes());
        putFixedUtf8(buffer, entry.fileName(), 64, "Catalog segment file name");
        fillZero(buffer, start + KappaCatalogFormat.SEGMENT_ENTRY_LENGTH - buffer.position());
    }

    private static KappaCatalogSegmentEntry decodeSegmentEntry(
            final ByteBuffer buffer,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId selectingGenerationId) {
        final int start = buffer.position();
        final KappaSourceSegmentId segmentId = new KappaSourceSegmentId(buffer.getLong());
        buffer.getLong();
        final KappaCatalogGenerationId ownerGenerationId = new KappaCatalogGenerationId(buffer.getLong());
        final long artifactLength = buffer.getLong();
        final int recordCount = buffer.getInt();
        final short segmentFormatVersion = buffer.getShort();
        final int fileNameLength = Short.toUnsignedInt(buffer.getShort());
        if (buffer.getInt() != 0) {
            throw new IllegalArgumentException("Catalog segment entry reserved fields must be zero.");
        }
        final byte[] segmentFingerprint = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(segmentFingerprint);
        final byte[] domainBinding = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(domainBinding);
        final String fileName = readFixedUtf8(buffer, fileNameLength, 64, "Catalog segment file name");
        validateZeroPadding(
                buffer,
                start + KappaCatalogFormat.SEGMENT_ENTRY_LENGTH,
                "Catalog segment entry reserved fields must be zero.");
        return new KappaCatalogSegmentEntry(
                domainId,
                selectingGenerationId,
                ownerGenerationId,
                segmentId,
                fileName,
                artifactLength,
                recordCount,
                segmentFormatVersion,
                KappaSha256Fingerprint.fromBytes(segmentFingerprint),
                KappaSha256Fingerprint.fromBytes(domainBinding));
    }

    private static void encodeItemEntry(final ByteBuffer buffer, final KappaCatalogItemEntry entry) {
        final int start = buffer.position();
        buffer.putInt(utf8Length(entry.itemId().value(), ID_FIELD_BYTES, "Catalog item id"));
        buffer.putInt(utf8Length(entry.currentItemVersionId().value(), ID_FIELD_BYTES, "Catalog item version id"));
        buffer.putInt(1);
        buffer.putInt(entry.currentFileCount());
        putFixedUtf8(buffer, entry.itemId().value(), ID_FIELD_BYTES, "Catalog item id");
        putFixedUtf8(buffer, entry.currentItemVersionId().value(), ID_FIELD_BYTES, "Catalog item version id");
        fillZero(buffer, start + KappaCatalogFormat.ITEM_ENTRY_LENGTH - buffer.position());
    }

    private static KappaCatalogItemEntry decodeItemEntry(
            final ByteBuffer buffer,
            final DocumentStoreDomainId domainId) {
        final int start = buffer.position();
        final int itemIdLength = buffer.getInt();
        final int versionIdLength = buffer.getInt();
        if (buffer.getInt() != 1) {
            throw new IllegalArgumentException("Catalog item kind is unsupported.");
        }
        final int currentFileCount = buffer.getInt();
        final StoredItemId itemId = new StoredItemId(readFixedUtf8(buffer, itemIdLength, ID_FIELD_BYTES,
                "Catalog item id"));
        final StoredItemVersionId versionId = new StoredItemVersionId(readFixedUtf8(buffer, versionIdLength,
                ID_FIELD_BYTES, "Catalog item version id"));
        validateZeroPadding(buffer, start + KappaCatalogFormat.ITEM_ENTRY_LENGTH,
                "Catalog item entry reserved fields must be zero.");
        return new KappaCatalogItemEntry(domainId, itemId, versionId, KappaStoredItemKind.STORED_ITEM,
                currentFileCount);
    }

    private static void encodeItemVersionEntry(final ByteBuffer buffer, final KappaCatalogItemVersionEntry entry) {
        final int start = buffer.position();
        buffer.putInt(utf8Length(entry.itemId().value(), ID_FIELD_BYTES, "Catalog item version item id"));
        buffer.putInt(utf8Length(entry.itemVersionId().value(), ID_FIELD_BYTES, "Catalog item version id"));
        buffer.putLong(entry.catalogGenerationId().sequence());
        buffer.putInt(entry.fileEntryCount());
        buffer.putInt(entry.firstFileVersionIndex());
        buffer.putInt(1);
        buffer.putInt(1);
        putFixedUtf8(buffer, entry.itemId().value(), ID_FIELD_BYTES, "Catalog item version item id");
        putFixedUtf8(buffer, entry.itemVersionId().value(), ID_FIELD_BYTES, "Catalog item version id");
        fillZero(buffer, start + KappaCatalogFormat.ITEM_VERSION_ENTRY_LENGTH - buffer.position());
    }

    private static KappaCatalogItemVersionEntry decodeItemVersionEntry(
            final ByteBuffer buffer,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId) {
        final int start = buffer.position();
        final int itemIdLength = buffer.getInt();
        final int versionIdLength = buffer.getInt();
        buffer.getLong();
        final int fileEntryCount = buffer.getInt();
        final int firstFileVersionIndex = buffer.getInt();
        if (buffer.getInt() != 1 || buffer.getInt() != 1) {
            throw new IllegalArgumentException("Catalog item version markers are unsupported.");
        }
        final StoredItemId itemId = new StoredItemId(readFixedUtf8(buffer, itemIdLength, ID_FIELD_BYTES,
                "Catalog item version item id"));
        final StoredItemVersionId versionId = new StoredItemVersionId(readFixedUtf8(buffer, versionIdLength,
                ID_FIELD_BYTES, "Catalog item version id"));
        validateZeroPadding(buffer, start + KappaCatalogFormat.ITEM_VERSION_ENTRY_LENGTH,
                "Catalog item version entry reserved fields must be zero.");
        return new KappaCatalogItemVersionEntry(domainId, itemId, versionId, generationId,
                firstFileVersionIndex, fileEntryCount, KappaVersionStorageKind.FULL_PAYLOAD);
    }

    private static void encodeFileVersionEntry(final ByteBuffer buffer, final KappaCatalogFileVersionEntry entry) {
        final int start = buffer.position();
        final KappaCatalogPayloadReference reference = entry.payloadReference();
        buffer.putInt(entry.fileOrdinal());
        buffer.putInt(reference.recordOrdinal());
        buffer.putInt(FULL_PAYLOAD_CODE);
        buffer.putInt(NONE_COMPRESSION_CODE);
        buffer.putInt(utf8Length(entry.itemId().value(), ID_FIELD_BYTES, "Catalog file version item id"));
        buffer.putInt(utf8Length(entry.itemVersionId().value(), ID_FIELD_BYTES, "Catalog file version item version id"));
        buffer.putInt(utf8Length(entry.fileEntryId().value(), ID_FIELD_BYTES, "Catalog file entry id"));
        buffer.putInt(utf8Length(entry.fileVersionId().value(), ID_FIELD_BYTES, "Catalog file version id"));
        buffer.putLong(reference.segmentOwnerGenerationId().sequence());
        buffer.putLong(reference.segmentId().sequence());
        buffer.putLong(reference.payloadOffset());
        buffer.putLong(reference.storedLength());
        buffer.putLong(reference.originalLength());
        buffer.put(reference.sourceContentFingerprint().bytes());
        buffer.put(reference.storedPayloadFingerprint().bytes());
        putFixedUtf8(buffer, entry.itemId().value(), ID_FIELD_BYTES, "Catalog file version item id");
        putFixedUtf8(buffer, entry.itemVersionId().value(), ID_FIELD_BYTES, "Catalog file version item version id");
        putFixedUtf8(buffer, entry.fileEntryId().value(), ID_FIELD_BYTES, "Catalog file entry id");
        putFixedUtf8(buffer, entry.fileVersionId().value(), ID_FIELD_BYTES, "Catalog file version id");
        fillZero(buffer, start + KappaCatalogFormat.FILE_VERSION_ENTRY_LENGTH - buffer.position());
    }

    private static KappaCatalogFileVersionEntry decodeFileVersionEntry(
            final ByteBuffer buffer,
            final DocumentStoreDomainId domainId) {
        final int start = buffer.position();
        final int fileOrdinal = buffer.getInt();
        final int recordOrdinal = buffer.getInt();
        if (buffer.getInt() != FULL_PAYLOAD_CODE || buffer.getInt() != NONE_COMPRESSION_CODE) {
            throw new IllegalArgumentException("Catalog file version storage or compression kind is unsupported.");
        }
        final int itemIdLength = buffer.getInt();
        final int itemVersionIdLength = buffer.getInt();
        final int fileEntryIdLength = buffer.getInt();
        final int fileVersionIdLength = buffer.getInt();
        final KappaCatalogGenerationId segmentOwnerGenerationId = new KappaCatalogGenerationId(buffer.getLong());
        final KappaSourceSegmentId segmentId = new KappaSourceSegmentId(buffer.getLong());
        final long payloadOffset = buffer.getLong();
        final long storedLength = buffer.getLong();
        final long originalLength = buffer.getLong();
        final byte[] sourceFingerprint = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(sourceFingerprint);
        final byte[] storedFingerprint = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(storedFingerprint);
        final StoredItemId itemId = new StoredItemId(readFixedUtf8(buffer, itemIdLength, ID_FIELD_BYTES,
                "Catalog file version item id"));
        final StoredItemVersionId itemVersionId = new StoredItemVersionId(readFixedUtf8(buffer, itemVersionIdLength,
                ID_FIELD_BYTES, "Catalog file version item version id"));
        final StoredFileEntryId fileEntryId = new StoredFileEntryId(readFixedUtf8(buffer, fileEntryIdLength,
                ID_FIELD_BYTES, "Catalog file entry id"));
        final StoredFileVersionId fileVersionId = new StoredFileVersionId(readFixedUtf8(buffer, fileVersionIdLength,
                ID_FIELD_BYTES, "Catalog file version id"));
        validateZeroPadding(buffer, start + KappaCatalogFormat.FILE_VERSION_ENTRY_LENGTH,
                "Catalog file version entry reserved fields must be zero.");
        final KappaCatalogPayloadReference reference = new KappaCatalogPayloadReference(
                domainId,
                segmentOwnerGenerationId,
                segmentId,
                recordOrdinal,
                payloadOffset,
                storedLength,
                originalLength,
                KappaVersionStorageKind.FULL_PAYLOAD,
                KappaCompressionKind.NONE,
                KappaSha256Fingerprint.fromBytes(sourceFingerprint),
                KappaSha256Fingerprint.fromBytes(storedFingerprint));
        return new KappaCatalogFileVersionEntry(domainId, itemId, itemVersionId, fileEntryId, fileVersionId,
                fileOrdinal, reference);
    }

    private static byte[][] storedLabelRecordParts(final KappaStoredSecurityLabelEntry entry) {
        final byte[][] parts = new byte[11][];
        parts[LABEL_PART_ITEM_ID] = utf8Bytes(entry.itemId().value(), ID_FIELD_BYTES, "Stored label item id");
        parts[LABEL_PART_ITEM_VERSION_ID] = optionalIdentifierBytes(
                entry.itemVersionId() == null ? null : entry.itemVersionId().value(),
                "Stored label item version id");
        parts[LABEL_PART_FILE_ENTRY_ID] = optionalIdentifierBytes(
                entry.fileEntryId() == null ? null : entry.fileEntryId().value(),
                "Stored label file entry id");
        parts[LABEL_PART_FILE_VERSION_ID] = optionalIdentifierBytes(
                entry.fileVersionId() == null ? null : entry.fileVersionId().value(),
                "Stored label file version id");
        final SecurityDomainLabel label = entry.label();
        parts[LABEL_PART_SECURITY_DOMAIN_ID] = utf8Bytes(
                label.securityDomainId(),
                KappaValidation.MAX_REFERENCE_LENGTH,
                "Stored label security-domain id");
        parts[LABEL_PART_CONFLICT_DOMAIN] = utf8Bytes(
                label.conflictDomain().value(),
                KappaValidation.MAX_REFERENCE_LENGTH,
                "Stored label conflict domain");
        parts[LABEL_PART_KEY_REALM] = utf8Bytes(
                label.keyRealm().keyRealmId(),
                KappaValidation.MAX_REFERENCE_LENGTH,
                "Stored label key realm");
        parts[LABEL_PART_ERASURE_BOUNDARY] = utf8Bytes(
                label.keyRealm().erasureBoundaryId(),
                KappaValidation.MAX_REFERENCE_LENGTH,
                "Stored label erasure boundary");
        parts[LABEL_PART_SECURITY_PROFILE] = utf8Bytes(
                label.securityProfileId(),
                KappaValidation.MAX_REFERENCE_LENGTH,
                "Stored label security profile");
        parts[LABEL_PART_RETENTION_HISTORY_PROFILE] = utf8Bytes(
                label.retentionHistoryProfileId(),
                KappaValidation.MAX_REFERENCE_LENGTH,
                "Stored label retention-history profile");
        parts[LABEL_PART_AUTHORITY_PROFILE] = utf8Bytes(
                label.authorityProfileId(),
                KappaValidation.MAX_REFERENCE_LENGTH,
                "Stored label authority profile");
        validateStoredLabelReferenceSet(label.compartments(), "Stored label compartments");
        validateStoredLabelReferenceSet(label.handlingCaveats(), "Stored label handling caveats");
        return parts;
    }

    private static int storedLabelRecordLength(
            final KappaStoredSecurityLabelEntry entry,
            final byte[][] recordParts) {
        int length = STORED_LABEL_RECORD_HEADER_LENGTH;
        for (final byte[] part : recordParts) {
            length = Math.addExact(length, part.length);
        }
        length = addReferenceSetActualLength(length, entry.label().compartments());
        length = addReferenceSetActualLength(length, entry.label().handlingCaveats());
        return length;
    }

    private static int addReferenceSetActualLength(final int initialLength, final CompartmentSet set) {
        int length = initialLength;
        for (final String value : set.values()) {
            final byte[] bytes = utf8Bytes(
                    value,
                    KappaValidation.MAX_REFERENCE_LENGTH,
                    "Stored label reference set");
            length = Math.addExact(length, Math.addExact(Short.BYTES, bytes.length));
        }
        return length;
    }

    private static void encodeStoredSecurityLabelRecord(
            final ByteBuffer buffer,
            final KappaStoredSecurityLabelEntry entry,
            final byte[][] recordParts,
            final int recordLength,
            final int nextRecordOffsetPlusOne) {
        final int start = buffer.position();
        final SecurityDomainLabel label = entry.label();
        buffer.putInt(recordLength);
        buffer.putInt(nextRecordOffsetPlusOne);
        buffer.putShort(STORED_LABEL_RECORD_VERSION);
        buffer.putShort((short) 0);
        buffer.putShort((short) entry.scope().code());
        buffer.putShort((short) label.classificationLevel().code());
        buffer.putShort((short) label.integrityLevel().code());
        putShortLength(buffer, recordParts[LABEL_PART_ITEM_ID].length);
        putShortLength(buffer, recordParts[LABEL_PART_ITEM_VERSION_ID].length);
        putShortLength(buffer, recordParts[LABEL_PART_FILE_ENTRY_ID].length);
        putShortLength(buffer, recordParts[LABEL_PART_FILE_VERSION_ID].length);
        putShortLength(buffer, recordParts[LABEL_PART_SECURITY_DOMAIN_ID].length);
        putShortLength(buffer, recordParts[LABEL_PART_CONFLICT_DOMAIN].length);
        putShortLength(buffer, recordParts[LABEL_PART_KEY_REALM].length);
        putShortLength(buffer, recordParts[LABEL_PART_ERASURE_BOUNDARY].length);
        putShortLength(buffer, recordParts[LABEL_PART_SECURITY_PROFILE].length);
        putShortLength(buffer, recordParts[LABEL_PART_RETENTION_HISTORY_PROFILE].length);
        putShortLength(buffer, recordParts[LABEL_PART_AUTHORITY_PROFILE].length);
        putShortLength(buffer, label.compartments().values().size());
        putShortLength(buffer, label.handlingCaveats().values().size());
        buffer.putLong(label.policyVersion());
        buffer.put(label.effectivePolicyFingerprint().bytes());
        for (final byte[] part : recordParts) {
            buffer.put(part);
        }
        putReferenceSet(buffer, label.compartments());
        putReferenceSet(buffer, label.handlingCaveats());
        if (buffer.position() != Math.addExact(start, recordLength)) {
            throw new IllegalStateException("Kappa stored-label record encoder produced an invalid length.");
        }
    }

    private static StoredLabelDecodedRecord decodeStoredSecurityLabelRecord(
            final byte[] pageBytes,
            final DocumentStoreDomainId domainId,
            final int recordAreaStart,
            final int recordAreaLength,
            final int recordOffset,
            final boolean[] occupied) {
        if (recordOffset < 0 || recordOffset >= recordAreaLength) {
            throw new IllegalArgumentException("Kappa stored-label record offset is outside the supported bound.");
        }
        final int absoluteRecordOffset = Math.addExact(recordAreaStart, recordOffset);
        final int remaining = recordAreaLength - recordOffset;
        if (remaining < STORED_LABEL_RECORD_HEADER_LENGTH) {
            throw new IllegalArgumentException("Kappa stored-label record is truncated.");
        }
        final ByteBuffer buffer = ByteBuffer.wrap(pageBytes).order(BYTE_ORDER);
        buffer.position(absoluteRecordOffset);
        final int recordLength = buffer.getInt();
        final int nextRecordOffsetPlusOne = buffer.getInt();
        final int recordVersion = Short.toUnsignedInt(buffer.getShort());
        final int flags = Short.toUnsignedInt(buffer.getShort());
        final int scopeCode = Short.toUnsignedInt(buffer.getShort());
        final int classificationCode = Short.toUnsignedInt(buffer.getShort());
        final int integrityCode = Short.toUnsignedInt(buffer.getShort());
        final int itemIdLength = Short.toUnsignedInt(buffer.getShort());
        final int itemVersionIdLength = Short.toUnsignedInt(buffer.getShort());
        final int fileEntryIdLength = Short.toUnsignedInt(buffer.getShort());
        final int fileVersionIdLength = Short.toUnsignedInt(buffer.getShort());
        final int securityDomainIdLength = Short.toUnsignedInt(buffer.getShort());
        final int conflictDomainLength = Short.toUnsignedInt(buffer.getShort());
        final int keyRealmLength = Short.toUnsignedInt(buffer.getShort());
        final int erasureBoundaryLength = Short.toUnsignedInt(buffer.getShort());
        final int securityProfileLength = Short.toUnsignedInt(buffer.getShort());
        final int retentionHistoryProfileLength = Short.toUnsignedInt(buffer.getShort());
        final int authorityProfileLength = Short.toUnsignedInt(buffer.getShort());
        final int compartmentCount = Short.toUnsignedInt(buffer.getShort());
        final int handlingCaveatCount = Short.toUnsignedInt(buffer.getShort());
        final long policyVersion = buffer.getLong();
        final byte[] policyFingerprintBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(policyFingerprintBytes);
        if (recordVersion != STORED_LABEL_RECORD_VERSION) {
            throw new IllegalArgumentException("Kappa stored-label record version is unsupported.");
        }
        if (flags != 0) {
            throw new IllegalArgumentException("Kappa stored-label record flags are unsupported.");
        }
        final KappaStoredSecurityLabelScope scope = KappaStoredSecurityLabelScope.fromCode(scopeCode);
        validateStoredLabelIdentifierLengths(scope, itemIdLength, itemVersionIdLength, fileEntryIdLength,
                fileVersionIdLength);
        validateReferenceLength(securityDomainIdLength, "Stored label security-domain id");
        validateReferenceLength(conflictDomainLength, "Stored label conflict domain");
        validateReferenceLength(keyRealmLength, "Stored label key realm");
        validateReferenceLength(erasureBoundaryLength, "Stored label erasure boundary");
        validateReferenceLength(securityProfileLength, "Stored label security profile");
        validateReferenceLength(retentionHistoryProfileLength, "Stored label retention-history profile");
        validateReferenceLength(authorityProfileLength, "Stored label authority profile");
        validateReferenceSetCount(compartmentCount, "Stored label compartment count");
        validateReferenceSetCount(handlingCaveatCount, "Stored label handling-caveat count");
        int expectedRecordLength = STORED_LABEL_RECORD_HEADER_LENGTH;
        expectedRecordLength = Math.addExact(expectedRecordLength, itemIdLength);
        expectedRecordLength = Math.addExact(expectedRecordLength, itemVersionIdLength);
        expectedRecordLength = Math.addExact(expectedRecordLength, fileEntryIdLength);
        expectedRecordLength = Math.addExact(expectedRecordLength, fileVersionIdLength);
        expectedRecordLength = Math.addExact(expectedRecordLength, securityDomainIdLength);
        expectedRecordLength = Math.addExact(expectedRecordLength, conflictDomainLength);
        expectedRecordLength = Math.addExact(expectedRecordLength, keyRealmLength);
        expectedRecordLength = Math.addExact(expectedRecordLength, erasureBoundaryLength);
        expectedRecordLength = Math.addExact(expectedRecordLength, securityProfileLength);
        expectedRecordLength = Math.addExact(expectedRecordLength, retentionHistoryProfileLength);
        expectedRecordLength = Math.addExact(expectedRecordLength, authorityProfileLength);
        expectedRecordLength = addReferenceSetLengthPrefixContribution(expectedRecordLength, compartmentCount);
        expectedRecordLength = addReferenceSetLengthPrefixContribution(expectedRecordLength, handlingCaveatCount);
        if (recordLength < expectedRecordLength || recordLength > remaining) {
            throw new IllegalArgumentException("Kappa stored-label record length is invalid.");
        }
        markStoredLabelRecordBytes(occupied, recordOffset, recordLength);
        final int recordEnd = Math.addExact(absoluteRecordOffset, recordLength);
        final StoredItemId itemId = new StoredItemId(readVariableUtf8(
                buffer,
                itemIdLength,
                recordEnd,
                "Stored label item id"));
        final StoredItemVersionId itemVersionId = itemVersionIdLength == 0 ? null : new StoredItemVersionId(
                readVariableUtf8(buffer, itemVersionIdLength, recordEnd, "Stored label item version id"));
        final StoredFileEntryId fileEntryId = fileEntryIdLength == 0 ? null : new StoredFileEntryId(
                readVariableUtf8(buffer, fileEntryIdLength, recordEnd, "Stored label file entry id"));
        final StoredFileVersionId fileVersionId = fileVersionIdLength == 0 ? null : new StoredFileVersionId(
                readVariableUtf8(buffer, fileVersionIdLength, recordEnd, "Stored label file version id"));
        final String securityDomainId = readVariableUtf8(
                buffer,
                securityDomainIdLength,
                recordEnd,
                "Stored label security-domain id");
        final String conflictDomain = readVariableUtf8(
                buffer,
                conflictDomainLength,
                recordEnd,
                "Stored label conflict domain");
        final String keyRealm = readVariableUtf8(buffer, keyRealmLength, recordEnd, "Stored label key realm");
        final String erasureBoundary = readVariableUtf8(
                buffer,
                erasureBoundaryLength,
                recordEnd,
                "Stored label erasure boundary");
        final String securityProfile = readVariableUtf8(
                buffer,
                securityProfileLength,
                recordEnd,
                "Stored label security profile");
        final String retentionProfile = readVariableUtf8(
                buffer,
                retentionHistoryProfileLength,
                recordEnd,
                "Stored label retention-history profile");
        final String authorityProfile = readVariableUtf8(
                buffer,
                authorityProfileLength,
                recordEnd,
                "Stored label authority profile");
        final CompartmentSet compartments = new CompartmentSet(readReferenceSet(
                buffer,
                compartmentCount,
                recordEnd,
                "Stored label compartments"));
        final CompartmentSet handlingCaveats = new CompartmentSet(readReferenceSet(
                buffer,
                handlingCaveatCount,
                recordEnd,
                "Stored label handling caveats"));
        if (buffer.position() != recordEnd) {
            throw new IllegalArgumentException("Kappa stored-label record length is invalid.");
        }
        final SecurityDomainLabel label = new SecurityDomainLabel(
                domainId,
                securityDomainId,
                ClassificationLevel.fromCode(classificationCode),
                compartments,
                IntegrityLevel.fromCode(integrityCode),
                new ConflictDomain(conflictDomain),
                new KeyRealmReference(keyRealm, erasureBoundary),
                handlingCaveats,
                securityProfile,
                retentionProfile,
                authorityProfile,
                policyVersion,
                KappaSha256Fingerprint.fromBytes(policyFingerprintBytes));
        return new StoredLabelDecodedRecord(
                new KappaStoredSecurityLabelEntry(
                        domainId,
                        scope,
                        itemId,
                        itemVersionId,
                        fileEntryId,
                        fileVersionId,
                        label),
                nextRecordOffsetPlusOne);
    }

    private static void validateStoredLabelIdentifierLengths(
            final KappaStoredSecurityLabelScope scope,
            final int itemIdLength,
            final int itemVersionIdLength,
            final int fileEntryIdLength,
            final int fileVersionIdLength) {
        validateRequiredIdentifierLength(itemIdLength, "Stored label item id");
        if (scope == KappaStoredSecurityLabelScope.ITEM) {
            validateAbsentIdentifierLength(itemVersionIdLength, "Stored label item version id");
            validateAbsentIdentifierLength(fileEntryIdLength, "Stored label file entry id");
            validateAbsentIdentifierLength(fileVersionIdLength, "Stored label file version id");
        } else if (scope == KappaStoredSecurityLabelScope.ITEM_VERSION) {
            validateRequiredIdentifierLength(itemVersionIdLength, "Stored label item version id");
            validateAbsentIdentifierLength(fileEntryIdLength, "Stored label file entry id");
            validateAbsentIdentifierLength(fileVersionIdLength, "Stored label file version id");
        } else if (scope == KappaStoredSecurityLabelScope.FILE_VERSION) {
            validateRequiredIdentifierLength(itemVersionIdLength, "Stored label item version id");
            validateRequiredIdentifierLength(fileEntryIdLength, "Stored label file entry id");
            validateRequiredIdentifierLength(fileVersionIdLength, "Stored label file version id");
        } else {
            throw new IllegalArgumentException("Stored security label scope is unsupported.");
        }
    }

    private static void validateRequiredIdentifierLength(final int length, final String label) {
        if (length <= 0 || length > ID_FIELD_BYTES) {
            throw new IllegalArgumentException(label + " length is outside the supported bound.");
        }
    }

    private static void validateAbsentIdentifierLength(final int length, final String label) {
        if (length != 0) {
            throw new IllegalArgumentException(label + " must be absent for this stored-label scope.");
        }
    }

    private static void validateReferenceLength(final int length, final String label) {
        if (length <= 0 || length > KappaValidation.MAX_REFERENCE_LENGTH) {
            throw new IllegalArgumentException(label + " length is outside the supported bound.");
        }
    }

    private static void validateReferenceSetCount(final int count, final String label) {
        if (count < 0 || count > STORED_LABEL_MAX_REFERENCE_SET_VALUES) {
            throw new IllegalArgumentException(label + " is outside the supported bound.");
        }
    }

    private static int addReferenceSetLengthPrefixContribution(final int initialLength, final int count) {
        return Math.addExact(initialLength, Math.multiplyExact(count, Short.BYTES));
    }

    private static void markStoredLabelRecordBytes(final boolean[] occupied, final int offset, final int length) {
        final int end = Math.addExact(offset, length);
        if (end > occupied.length) {
            throw new IllegalArgumentException("Kappa stored-label record extends outside the page.");
        }
        for (int index = offset; index < end; index++) {
            if (occupied[index]) {
                throw new IllegalArgumentException("Kappa stored-label records overlap or cycle.");
            }
            occupied[index] = true;
        }
    }

    private static void validateAllStoredLabelRecordBytesReachable(final boolean[] occupied) {
        for (final boolean current : occupied) {
            if (!current) {
                throw new IllegalArgumentException("Kappa stored-label page contains unreachable record bytes.");
            }
        }
    }

    private static void validateUniqueStoredLabelBindings(final List<KappaStoredSecurityLabelEntry> entries) {
        for (int index = 0; index < entries.size(); index++) {
            final KappaStoredSecurityLabelEntry entry = entries.get(index);
            for (int previousIndex = 0; previousIndex < index; previousIndex++) {
                if (entry.sameBinding(entries.get(previousIndex))) {
                    throw new IllegalArgumentException("Kappa stored-label page contains duplicate label bindings.");
                }
            }
        }
    }

    private static byte[] optionalIdentifierBytes(final String value, final String label) {
        if (value == null) {
            return new byte[0];
        }
        return utf8Bytes(value, ID_FIELD_BYTES, label);
    }

    private static byte[] utf8Bytes(final String value, final int maxLength, final String label) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= 0 || bytes.length > maxLength) {
            throw new IllegalArgumentException(label + " length is outside the supported bound.");
        }
        return bytes;
    }

    private static void validateStoredLabelReferenceSet(final CompartmentSet set, final String label) {
        validateReferenceSetCount(set.values().size(), label);
        for (final String value : set.values()) {
            utf8Bytes(value, KappaValidation.MAX_REFERENCE_LENGTH, label);
        }
    }

    private static void putShortLength(final ByteBuffer buffer, final int length) {
        if (length < 0 || length > 0xffff) {
            throw new IllegalArgumentException("Stored label length is outside the supported bound.");
        }
        buffer.putShort((short) length);
    }

    private static void putReferenceSet(final ByteBuffer buffer, final CompartmentSet set) {
        for (final String value : set.values()) {
            final byte[] bytes = utf8Bytes(value, KappaValidation.MAX_REFERENCE_LENGTH, "Stored label reference set");
            putShortLength(buffer, bytes.length);
            buffer.put(bytes);
        }
    }

    private static List<String> readReferenceSet(
            final ByteBuffer buffer,
            final int count,
            final int recordEnd,
            final String label) {
        final ArrayList<String> values = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            if (buffer.position() > recordEnd - Short.BYTES) {
                throw new IllegalArgumentException(label + " length prefix is truncated.");
            }
            final int length = Short.toUnsignedInt(buffer.getShort());
            validateReferenceLength(length, label);
            values.add(readVariableUtf8(buffer, length, recordEnd, label));
        }
        return List.copyOf(values);
    }

    private static String readVariableUtf8(
            final ByteBuffer buffer,
            final int length,
            final int recordEnd,
            final String label) {
        if (length < 0 || buffer.position() > recordEnd - length) {
            throw new IllegalArgumentException(label + " bytes are truncated.");
        }
        final byte[] bytes = new byte[length];
        buffer.get(bytes);
        return decodeUtf8(bytes, label + " is not UTF-8.");
    }

    private static String decodeUtf8(final byte[] bytes, final String message) {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (final CharacterCodingException exception) {
            throw new IllegalArgumentException(message, exception);
        }
    }

    private static void encodeSourceKeyRecord(
            final ByteBuffer buffer,
            final KappaSourceKeyCatalogEntry entry,
            final byte[] canonicalBytes,
            final byte[] itemIdBytes,
            final int recordLength,
            final int nextRecordOffsetPlusOne) {
        final int start = buffer.position();
        buffer.putInt(recordLength);
        buffer.putInt(nextRecordOffsetPlusOne);
        buffer.putShort(SOURCE_KEY_RECORD_VERSION);
        buffer.putShort((short) 0);
        buffer.put(entry.sourceKeyHash().bytes());
        buffer.putShort((short) entry.sourceKey().kind().code());
        buffer.putShort((short) entry.sourceKey().canonicalizationVersion().code());
        buffer.putShort((short) itemIdBytes.length);
        buffer.putShort((short) canonicalBytes.length);
        buffer.put(itemIdBytes);
        buffer.put(canonicalBytes);
        if (buffer.position() != Math.addExact(start, recordLength)) {
            throw new IllegalStateException("Kappa catalog source-key record encoder produced an invalid length.");
        }
    }

    private static SourceKeyDecodedRecord decodeSourceKeyRecord(
            final byte[] pageBytes,
            final DocumentStoreDomainId domainId,
            final int recordAreaStart,
            final int recordAreaLength,
            final int recordOffset,
            final boolean[] occupied) {
        if (recordOffset < 0 || recordOffset >= recordAreaLength) {
            throw new IllegalArgumentException("Kappa catalog source-key record offset is outside the supported bound.");
        }
        final int absoluteRecordOffset = Math.addExact(recordAreaStart, recordOffset);
        final int remaining = recordAreaLength - recordOffset;
        if (remaining < SOURCE_KEY_RECORD_HEADER_LENGTH) {
            throw new IllegalArgumentException("Kappa catalog source-key record is truncated.");
        }
        final ByteBuffer buffer = ByteBuffer.wrap(pageBytes).order(BYTE_ORDER);
        buffer.position(absoluteRecordOffset);
        final int recordLength = buffer.getInt();
        final int nextRecordOffsetPlusOne = buffer.getInt();
        final int recordVersion = Short.toUnsignedInt(buffer.getShort());
        final int flags = Short.toUnsignedInt(buffer.getShort());
        final byte[] hashBytes = new byte[DocumentSourceKeyHash.BYTE_LENGTH];
        buffer.get(hashBytes);
        final int kindCode = Short.toUnsignedInt(buffer.getShort());
        final int canonicalizationVersionCode = Short.toUnsignedInt(buffer.getShort());
        final int itemIdLength = Short.toUnsignedInt(buffer.getShort());
        final int canonicalByteLength = Short.toUnsignedInt(buffer.getShort());
        if (recordVersion != SOURCE_KEY_RECORD_VERSION) {
            throw new IllegalArgumentException("Kappa catalog source-key record version is unsupported.");
        }
        if (flags != 0) {
            throw new IllegalArgumentException("Kappa catalog source-key record flags are unsupported.");
        }
        if (itemIdLength <= 0 || itemIdLength > ID_FIELD_BYTES) {
            throw new IllegalArgumentException("Catalog source-key item id length is outside the supported bound.");
        }
        if (canonicalByteLength <= 0 || canonicalByteLength > SOURCE_KEY_EVIDENCE_MAX_BYTES) {
            throw new IllegalArgumentException(
                    "Catalog source-key canonical evidence length must be between 1 and 8,192 canonical UTF-8 bytes.");
        }
        final int expectedRecordLength = Math.addExact(
                SOURCE_KEY_RECORD_HEADER_LENGTH,
                Math.addExact(itemIdLength, canonicalByteLength));
        if (recordLength != expectedRecordLength || recordLength > remaining) {
            throw new IllegalArgumentException("Kappa catalog source-key record length is invalid.");
        }
        markSourceKeyRecordBytes(occupied, recordOffset, recordLength);
        final byte[] itemIdBytes = new byte[itemIdLength];
        buffer.get(itemIdBytes);
        final String itemIdValue = new String(itemIdBytes, StandardCharsets.UTF_8);
        final StoredItemId itemId = new StoredItemId(itemIdValue);
        final byte[] canonicalBytes = new byte[canonicalByteLength];
        System.arraycopy(
                pageBytes,
                Math.addExact(absoluteRecordOffset, SOURCE_KEY_RECORD_HEADER_LENGTH + itemIdLength),
                canonicalBytes,
                0,
                canonicalBytes.length);
        final KappaSourceKeyCatalogEntry entry = new KappaSourceKeyCatalogEntry(
                    domainId,
                    new DocumentSourceKeyHash(hashBytes),
                    DocumentSourceKey.fromCanonicalBytes(
                            DocumentSourceKeyKind.fromCode(kindCode),
                            DocumentSourceKeyCanonicalizationVersion.fromCode(canonicalizationVersionCode),
                            canonicalBytes),
                    itemId);
        return new SourceKeyDecodedRecord(entry, nextRecordOffsetPlusOne);
    }

    private static void markSourceKeyRecordBytes(final boolean[] occupied, final int offset, final int length) {
        final int end = Math.addExact(offset, length);
        if (end > occupied.length) {
            throw new IllegalArgumentException("Kappa catalog source-key record extends outside the page.");
        }
        for (int index = offset; index < end; index++) {
            if (occupied[index]) {
                throw new IllegalArgumentException("Kappa catalog source-key records overlap or cycle.");
            }
            occupied[index] = true;
        }
    }

    private static void validateAllSourceKeyRecordBytesReachable(final boolean[] occupied) {
        for (final boolean current : occupied) {
            if (!current) {
                throw new IllegalArgumentException("Kappa catalog source-key page contains unreachable record bytes.");
            }
        }
    }

    private record SourceKeyDecodedRecord(
            KappaSourceKeyCatalogEntry entry,
            int nextRecordOffsetPlusOne) {
    }

    private record StoredLabelDecodedRecord(
            KappaStoredSecurityLabelEntry entry,
            int nextRecordOffsetPlusOne) {
    }

    private static long stableHash(final String value) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        long hash = 0xcbf29ce484222325L;
        for (final byte current : bytes) {
            hash ^= Byte.toUnsignedLong(current);
            hash *= 0x100000001b3L;
        }
        return hash;
    }

    private static long stableHash(final long first, final long second) {
        long hash = 0xcbf29ce484222325L;
        hash = mixLong(hash, first);
        return mixLong(hash, second);
    }

    private static long mixLong(final long initialHash, final long value) {
        long hash = initialHash;
        for (int shift = 0; shift < Long.SIZE; shift += Byte.SIZE) {
            hash ^= (value >>> shift) & 0xffL;
            hash *= 0x100000001b3L;
        }
        return hash;
    }

    private static int utf8Length(final String value, final int maxBytes, final String label) {
        final int length = value.getBytes(StandardCharsets.UTF_8).length;
        if (length <= 0 || length > maxBytes) {
            throw new IllegalArgumentException(label + " length is outside the supported bound.");
        }
        return length;
    }

    private static void putFixedUtf8(
            final ByteBuffer buffer,
            final String value,
            final int fieldBytes,
            final String label) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= 0 || bytes.length > fieldBytes) {
            throw new IllegalArgumentException(label + " length is outside the supported bound.");
        }
        buffer.put(bytes);
        fillZero(buffer, fieldBytes - bytes.length);
    }

    private static String readFixedUtf8(
            final ByteBuffer buffer,
            final int length,
            final int fieldBytes,
            final String label) {
        if (length <= 0 || length > fieldBytes) {
            throw new IllegalArgumentException(label + " length is outside the supported bound.");
        }
        final byte[] bytes = new byte[fieldBytes];
        buffer.get(bytes);
        for (int index = length; index < fieldBytes; index++) {
            if (bytes[index] != 0) {
                throw new IllegalArgumentException(label + " padding must be zero.");
            }
        }
        return new String(bytes, 0, length, StandardCharsets.UTF_8);
    }

    private static byte[] domainBindingBytes(final DocumentStoreDomainId domainId) {
        return KappaCatalogFormat.domainBindingBytes(domainId);
    }

    private static KappaSha256Fingerprint fingerprintWithZeroedRange(final byte[] bytes, final int offset) {
        final byte[] copy = bytes.clone();
        for (int index = 0; index < KappaSha256Fingerprint.BYTE_LENGTH; index++) {
            copy[offset + index] = 0;
        }
        return KappaSha256Fingerprint.digest(copy);
    }

    private static void validateFingerprint(final byte[] bytes, final int offset, final String message) {
        final KappaSha256Fingerprint expected = fingerprintWithZeroedRange(bytes, offset);
        final byte[] actual = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        System.arraycopy(bytes, offset, actual, 0, actual.length);
        if (!KappaSha256Fingerprint.fromBytes(actual).equals(expected)) {
            throw new IllegalArgumentException(message);
        }
    }

    private static void validateFingerprintField(
            final ByteBuffer buffer,
            final KappaSha256Fingerprint expected,
            final String message) {
        final byte[] bytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(bytes);
        if (!KappaSha256Fingerprint.fromBytes(bytes).equals(expected)) {
            throw new IllegalArgumentException(message);
        }
    }

    private static void validateCommonHeader(
            final ByteBuffer buffer,
            final int expectedMagic,
            final int expectedHeaderLength,
            final int expectedTotalLength,
            final String label) {
        if (buffer.getInt() != expectedMagic) {
            throw new IllegalArgumentException(label + " magic is invalid.");
        }
        if (buffer.getShort() != FORMAT_VERSION) {
            throw new IllegalArgumentException(label + " format version is unsupported.");
        }
        if (Short.toUnsignedInt(buffer.getShort()) != expectedHeaderLength) {
            throw new IllegalArgumentException(label + " header length is invalid.");
        }
        if (buffer.getInt() != BYTE_ORDER_MARK) {
            throw new IllegalArgumentException(label + " byte order marker is invalid.");
        }
        if (buffer.getInt() != expectedTotalLength) {
            throw new IllegalArgumentException(label + " total length is invalid.");
        }
    }

    private static void fillZero(final ByteBuffer buffer, final int count) {
        if (count < 0) {
            throw new IllegalArgumentException("Kappa catalog binary padding count is invalid.");
        }
        for (int index = 0; index < count; index++) {
            buffer.put((byte) 0);
        }
    }

    private static void validateZeroPadding(final ByteBuffer buffer, final int endOffset, final String message) {
        while (buffer.position() < endOffset) {
            if (buffer.get() != 0) {
                throw new IllegalArgumentException(message);
            }
        }
    }

    record CurrentPointer(
            KappaCatalogGenerationId generationId,
            String generationFileName,
            KappaSha256Fingerprint rootFingerprint) {

        CurrentPointer {
            generationId = Objects.requireNonNull(generationId, "generationId");
            generationFileName = Objects.requireNonNull(generationFileName, "generationFileName");
            rootFingerprint = Objects.requireNonNull(rootFingerprint, "rootFingerprint");
        }
    }
}
