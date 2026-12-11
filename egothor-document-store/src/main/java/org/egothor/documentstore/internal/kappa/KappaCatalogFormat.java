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
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Binary format codec for internal Kappa catalog generations and current pointers.
 */
final class KappaCatalogFormat {

    static final int GENERATION_HEADER_LENGTH = 224;
    static final int SEGMENT_ENTRY_LENGTH = 192;
    static final int ITEM_ENTRY_LENGTH = 256;
    static final int ITEM_VERSION_ENTRY_LENGTH = 256;
    static final int FILE_VERSION_ENTRY_LENGTH = 576;
    static final int SOURCE_KEY_ENTRY_LENGTH = 8;
    static final int STORED_SECURITY_LABEL_ENTRY_LENGTH = 8;
    static final int MAX_SEGMENT_COUNT = 32;
    static final int MAX_ITEM_COUNT = 16;
    static final int MAX_ITEM_VERSION_COUNT = 16;
    static final int MAX_FILE_VERSION_COUNT = 64;
    static final int MAX_FILES_PER_ITEM_VERSION = 16;
    static final int GENERATION_MAX_LENGTH = GENERATION_HEADER_LENGTH
            + (MAX_SEGMENT_COUNT * SEGMENT_ENTRY_LENGTH)
            + (MAX_ITEM_COUNT * ITEM_ENTRY_LENGTH)
            + (MAX_ITEM_VERSION_COUNT * ITEM_VERSION_ENTRY_LENGTH)
            + (MAX_FILE_VERSION_COUNT * FILE_VERSION_ENTRY_LENGTH);
    static final int CURRENT_HEADER_LENGTH = 128;
    static final int CURRENT_MAX_LENGTH = 256;

    static final int GENERATION_VERSION_OFFSET = 4;
    static final int CURRENT_VERSION_OFFSET = 4;
    static final int GENERATION_SEGMENT_COUNT_OFFSET = 96;
    static final int GENERATION_SEGMENT_DIRECTORY_OFFSET_OFFSET = 100;
    static final int GENERATION_SEGMENT_DIRECTORY_LENGTH_OFFSET = 104;
    static final int GENERATION_SEGMENT_ENTRY_LENGTH_OFFSET = 108;
    static final int GENERATION_ITEM_COUNT_OFFSET = 112;
    static final int GENERATION_ITEM_DIRECTORY_OFFSET_OFFSET = 116;
    static final int GENERATION_ITEM_DIRECTORY_LENGTH_OFFSET = 120;
    static final int GENERATION_ITEM_ENTRY_LENGTH_OFFSET = 124;
    static final int GENERATION_ITEM_VERSION_COUNT_OFFSET = 128;
    static final int GENERATION_ITEM_VERSION_DIRECTORY_OFFSET_OFFSET = 132;
    static final int GENERATION_ITEM_VERSION_DIRECTORY_LENGTH_OFFSET = 136;
    static final int GENERATION_ITEM_VERSION_ENTRY_LENGTH_OFFSET = 140;
    static final int GENERATION_FILE_VERSION_COUNT_OFFSET = 144;
    static final int GENERATION_FILE_VERSION_DIRECTORY_OFFSET_OFFSET = 148;
    static final int GENERATION_FILE_VERSION_DIRECTORY_LENGTH_OFFSET = 152;
    static final int GENERATION_FILE_VERSION_ENTRY_LENGTH_OFFSET = 156;
    static final int FIRST_SEGMENT_ENTRY_OFFSET = GENERATION_HEADER_LENGTH;
    static final int ENTRY_CATALOG_GENERATION_SEQUENCE_OFFSET = 8;
    static final int ENTRY_SEGMENT_OWNER_GENERATION_SEQUENCE_OFFSET = 16;
    static final int ENTRY_ARTIFACT_LENGTH_OFFSET = 24;
    static final int ENTRY_RECORD_COUNT_OFFSET = 32;
    static final int ENTRY_FORMAT_VERSION_OFFSET = 36;
    static final int ENTRY_FILE_NAME_LENGTH_OFFSET = 40;
    static final int ENTRY_RESERVED_INT_OFFSET = 44;
    static final int ENTRY_SEGMENT_FINGERPRINT_OFFSET = 48;
    static final int ENTRY_DOMAIN_BINDING_OFFSET = 80;
    static final int ENTRY_FILE_NAME_OFFSET = 112;
    static final int ENTRY_FILE_NAME_BYTES = 64;
    static final int ENTRY_RESERVED_LONGS_OFFSET = 176;
    static final int GENERATION_FINGERPRINT_OFFSET = 192;
    static final int CURRENT_FINGERPRINT_OFFSET = 96;

    static final int FILE_ENTRY_RECORD_ORDINAL_OFFSET = 4;
    static final int FILE_ENTRY_STORAGE_KIND_OFFSET = 8;
    static final int FILE_ENTRY_COMPRESSION_KIND_OFFSET = 12;
    static final int FILE_ENTRY_SEGMENT_OWNER_GENERATION_OFFSET = 32;
    static final int FILE_ENTRY_SEGMENT_ID_OFFSET = 40;
    static final int FILE_ENTRY_PAYLOAD_OFFSET = 48;
    static final int FILE_ENTRY_STORED_LENGTH_OFFSET = 56;
    static final int FILE_ENTRY_ORIGINAL_LENGTH_OFFSET = 64;
    static final int FILE_ENTRY_SOURCE_FINGERPRINT_OFFSET = 72;
    static final int FILE_ENTRY_STORED_FINGERPRINT_OFFSET = 104;

    private static final ByteOrder BYTE_ORDER = ByteOrder.BIG_ENDIAN;
    private static final int BYTE_ORDER_MARK = 0x01020304;
    private static final int GENERATION_MAGIC = 0x4b444347;
    private static final int CURRENT_MAGIC = 0x4b435552;
    private static final short FORMAT_VERSION = 3;
    private static final int BASIC_STANDARD_PROFILE = 1;
    private static final int ENTRY_RESERVED_LONGS = 2;
    private static final int HEADER_RESERVED_INTS = 8;
    private static final int ITEM_KIND_STORED_ITEM_CODE = 1;
    private static final int FULL_PAYLOAD_CODE = 1;
    private static final int NONE_COMPRESSION_CODE = 0;
    private static final int CURRENT_ITEM_VERSION_MARKER = 1;
    private static final int ID_FIELD_BYTES = KappaValidation.MAX_IDENTIFIER_LENGTH;

    private KappaCatalogFormat() {
        throw new AssertionError("No instances of KappaCatalogFormat are allowed.");
    }

    static byte[] encodeEmptyGeneration(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSha256Fingerprint policyFingerprint) {
        return encodeGeneration(domainId, generationId, policyFingerprint, List.of());
    }

    static byte[] encodeGeneration(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSha256Fingerprint policyFingerprint,
            final List<KappaCatalogSegmentEntry> segmentEntries) {
        return encodeGeneration(
                domainId,
                generationId,
                policyFingerprint,
                segmentEntries,
                List.of(),
                List.of(),
                List.of());
    }

    static byte[] encodeGeneration(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSha256Fingerprint policyFingerprint,
            final List<KappaCatalogSegmentEntry> segmentEntries,
            final List<KappaCatalogItemEntry> itemEntries,
            final List<KappaCatalogItemVersionEntry> itemVersionEntries,
            final List<KappaCatalogFileVersionEntry> fileVersionEntries) {
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(generationId, "generationId");
        Objects.requireNonNull(policyFingerprint, "policyFingerprint");
        final List<KappaCatalogSegmentEntry> segments = validateSegmentEntries(
                domainId,
                generationId,
                segmentEntries);
        final LogicalEntries logicalEntries = validateLogicalEntries(
                domainId,
                generationId,
                itemEntries,
                itemVersionEntries,
                fileVersionEntries);
        final int segmentDirectoryLength = Math.multiplyExact(segments.size(), SEGMENT_ENTRY_LENGTH);
        final int itemDirectoryOffset = Math.addExact(GENERATION_HEADER_LENGTH, segmentDirectoryLength);
        final int itemDirectoryLength = Math.multiplyExact(logicalEntries.itemEntries().size(), ITEM_ENTRY_LENGTH);
        final int itemVersionDirectoryOffset = Math.addExact(itemDirectoryOffset, itemDirectoryLength);
        final int itemVersionDirectoryLength = Math.multiplyExact(
                logicalEntries.itemVersionEntries().size(),
                ITEM_VERSION_ENTRY_LENGTH);
        final int fileVersionDirectoryOffset = Math.addExact(itemVersionDirectoryOffset, itemVersionDirectoryLength);
        final int fileVersionDirectoryLength = Math.multiplyExact(
                logicalEntries.fileVersionEntries().size(),
                FILE_VERSION_ENTRY_LENGTH);
        final int totalLength = Math.addExact(fileVersionDirectoryOffset, fileVersionDirectoryLength);
        final ByteBuffer buffer = ByteBuffer.allocate(totalLength).order(BYTE_ORDER);
        buffer.putInt(GENERATION_MAGIC);
        buffer.putShort(FORMAT_VERSION);
        buffer.putShort((short) GENERATION_HEADER_LENGTH);
        buffer.putInt(BYTE_ORDER_MARK);
        buffer.putInt(totalLength);
        buffer.putLong(generationId.sequence());
        buffer.putInt(BASIC_STANDARD_PROFILE);
        buffer.putInt(0);
        buffer.put(domainBindingBytes(domainId));
        buffer.put(policyFingerprint.bytes());
        buffer.putInt(segments.size());
        buffer.putInt(GENERATION_HEADER_LENGTH);
        buffer.putInt(segmentDirectoryLength);
        buffer.putInt(SEGMENT_ENTRY_LENGTH);
        buffer.putInt(logicalEntries.itemEntries().size());
        buffer.putInt(itemDirectoryOffset);
        buffer.putInt(itemDirectoryLength);
        buffer.putInt(ITEM_ENTRY_LENGTH);
        buffer.putInt(logicalEntries.itemVersionEntries().size());
        buffer.putInt(itemVersionDirectoryOffset);
        buffer.putInt(itemVersionDirectoryLength);
        buffer.putInt(ITEM_VERSION_ENTRY_LENGTH);
        buffer.putInt(logicalEntries.fileVersionEntries().size());
        buffer.putInt(fileVersionDirectoryOffset);
        buffer.putInt(fileVersionDirectoryLength);
        buffer.putInt(FILE_VERSION_ENTRY_LENGTH);
        for (int index = 0; index < HEADER_RESERVED_INTS; index++) {
            buffer.putInt(0);
        }
        buffer.put(new byte[KappaSha256Fingerprint.BYTE_LENGTH]);
        for (final KappaCatalogSegmentEntry entry : segments) {
            encodeSegmentEntry(buffer, entry);
        }
        for (final KappaCatalogItemEntry entry : logicalEntries.itemEntries()) {
            encodeItemEntry(buffer, entry);
        }
        for (final KappaCatalogItemVersionEntry entry : logicalEntries.itemVersionEntries()) {
            encodeItemVersionEntry(buffer, entry);
        }
        for (final KappaCatalogFileVersionEntry entry : logicalEntries.fileVersionEntries()) {
            encodeFileVersionEntry(buffer, entry);
        }
        final byte[] bytes = buffer.array();
        final KappaSha256Fingerprint fingerprint = fingerprintWithZeroedRange(bytes, GENERATION_FINGERPRINT_OFFSET);
        System.arraycopy(fingerprint.bytes(), 0, bytes, GENERATION_FINGERPRINT_OFFSET,
                KappaSha256Fingerprint.BYTE_LENGTH);
        return bytes;
    }

    static KappaDomainCatalogSnapshot decodeEmptyGeneration(
            final byte[] bytes,
            final DocumentStoreDomainId expectedDomainId) {
        return decodeGeneration(bytes, expectedDomainId);
    }

    static KappaDomainCatalogSnapshot decodeGeneration(
            final byte[] bytes,
            final DocumentStoreDomainId expectedDomainId) {
        Objects.requireNonNull(bytes, "bytes");
        Objects.requireNonNull(expectedDomainId, "expectedDomainId");
        if (bytes.length < GENERATION_HEADER_LENGTH || bytes.length > GENERATION_MAX_LENGTH) {
            throw new IllegalArgumentException("Kappa domain generation length is unsupported or truncated.");
        }
        validateFingerprint(bytes, GENERATION_FINGERPRINT_OFFSET, "Kappa domain generation fingerprint mismatch.");
        final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(BYTE_ORDER);
        validateCommonHeader(buffer, GENERATION_MAGIC, GENERATION_HEADER_LENGTH, bytes.length,
                "Kappa domain generation");
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(buffer.getLong());
        final int profileMarker = buffer.getInt();
        if (profileMarker != BASIC_STANDARD_PROFILE) {
            throw new IllegalArgumentException("Kappa domain generation profile marker is unsupported.");
        }
        if (buffer.getInt() != 0) {
            throw new IllegalArgumentException("Kappa domain generation reserved field must be zero.");
        }
        validateFingerprintField(buffer, domainBinding(expectedDomainId), "Kappa domain generation owner mismatch.");
        final byte[] policyBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(policyBytes);
        final KappaSha256Fingerprint policyFingerprint = KappaSha256Fingerprint.fromBytes(policyBytes);
        final SectionInfo segmentSection = readSectionInfo(buffer, MAX_SEGMENT_COUNT, SEGMENT_ENTRY_LENGTH,
                "segment");
        final SectionInfo itemSection = readSectionInfo(buffer, MAX_ITEM_COUNT, ITEM_ENTRY_LENGTH, "item");
        final SectionInfo itemVersionSection = readSectionInfo(
                buffer,
                MAX_ITEM_VERSION_COUNT,
                ITEM_VERSION_ENTRY_LENGTH,
                "item version");
        final SectionInfo fileVersionSection = readSectionInfo(
                buffer,
                MAX_FILE_VERSION_COUNT,
                FILE_VERSION_ENTRY_LENGTH,
                "file version");
        validateHeaderReservedInts(buffer);
        final byte[] generationFingerprintBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(generationFingerprintBytes);
        validateSectionLayout(bytes.length, segmentSection, itemSection, itemVersionSection, fileVersionSection);
        final ArrayList<KappaCatalogSegmentEntry> segmentEntries = new ArrayList<>(segmentSection.count());
        buffer.position(segmentSection.offset());
        for (int index = 0; index < segmentSection.count(); index++) {
            segmentEntries.add(decodeSegmentEntry(buffer, expectedDomainId, generationId));
        }
        final ArrayList<KappaCatalogItemEntry> itemEntries = new ArrayList<>(itemSection.count());
        buffer.position(itemSection.offset());
        for (int index = 0; index < itemSection.count(); index++) {
            itemEntries.add(decodeItemEntry(buffer, expectedDomainId));
        }
        final ArrayList<KappaCatalogItemVersionEntry> itemVersionEntries =
                new ArrayList<>(itemVersionSection.count());
        buffer.position(itemVersionSection.offset());
        for (int index = 0; index < itemVersionSection.count(); index++) {
            itemVersionEntries.add(decodeItemVersionEntry(buffer, expectedDomainId, generationId));
        }
        final ArrayList<KappaCatalogFileVersionEntry> fileVersionEntries =
                new ArrayList<>(fileVersionSection.count());
        buffer.position(fileVersionSection.offset());
        for (int index = 0; index < fileVersionSection.count(); index++) {
            fileVersionEntries.add(decodeFileVersionEntry(buffer, expectedDomainId));
        }
        final List<KappaCatalogSegmentEntry> validatedSegments = validateSegmentEntries(
                expectedDomainId,
                generationId,
                segmentEntries);
        final LogicalEntries logicalEntries = validateLogicalEntries(
                expectedDomainId,
                generationId,
                itemEntries,
                itemVersionEntries,
                fileVersionEntries);
        return new KappaDomainCatalogSnapshot(
                expectedDomainId,
                generationId,
                policyFingerprint,
                KappaSha256Fingerprint.fromBytes(generationFingerprintBytes),
                validatedSegments,
                logicalEntries.itemEntries(),
                logicalEntries.itemVersionEntries(),
                logicalEntries.fileVersionEntries());
    }

    static byte[] encodeCurrentPointer(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSha256Fingerprint generationFingerprint) {
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(generationId, "generationId");
        Objects.requireNonNull(generationFingerprint, "generationFingerprint");
        final byte[] fileNameBytes = generationId.fileName().getBytes(StandardCharsets.UTF_8);
        final int totalLength = Math.addExact(CURRENT_HEADER_LENGTH, fileNameBytes.length);
        if (totalLength > CURRENT_MAX_LENGTH) {
            throw new IllegalArgumentException("Kappa current pointer file name exceeds the supported bound.");
        }
        final ByteBuffer buffer = ByteBuffer.allocate(totalLength).order(BYTE_ORDER);
        buffer.putInt(CURRENT_MAGIC);
        buffer.putShort(FORMAT_VERSION);
        buffer.putShort((short) CURRENT_HEADER_LENGTH);
        buffer.putInt(BYTE_ORDER_MARK);
        buffer.putInt(totalLength);
        buffer.putLong(generationId.sequence());
        buffer.putInt(fileNameBytes.length);
        buffer.putInt(0);
        buffer.put(domainBindingBytes(domainId));
        buffer.put(generationFingerprint.bytes());
        buffer.put(new byte[KappaSha256Fingerprint.BYTE_LENGTH]);
        buffer.put(fileNameBytes);
        final byte[] bytes = buffer.array();
        final KappaSha256Fingerprint currentFingerprint = fingerprintWithZeroedRange(bytes, CURRENT_FINGERPRINT_OFFSET);
        System.arraycopy(currentFingerprint.bytes(), 0, bytes, CURRENT_FINGERPRINT_OFFSET,
                KappaSha256Fingerprint.BYTE_LENGTH);
        return bytes;
    }

    static CurrentPointer decodeCurrentPointer(final byte[] bytes, final DocumentStoreDomainId expectedDomainId) {
        Objects.requireNonNull(bytes, "bytes");
        Objects.requireNonNull(expectedDomainId, "expectedDomainId");
        if (bytes.length < CURRENT_HEADER_LENGTH || bytes.length > CURRENT_MAX_LENGTH) {
            throw new IllegalArgumentException("Kappa current pointer length is unsupported or truncated.");
        }
        validateFingerprint(bytes, CURRENT_FINGERPRINT_OFFSET, "Kappa current pointer fingerprint mismatch.");
        final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(BYTE_ORDER);
        validateCommonHeader(buffer, CURRENT_MAGIC, CURRENT_HEADER_LENGTH, bytes.length, "Kappa current pointer");
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(buffer.getLong());
        final int fileNameLength = buffer.getInt();
        if (fileNameLength <= 0 || fileNameLength != bytes.length - CURRENT_HEADER_LENGTH) {
            throw new IllegalArgumentException("Kappa current pointer generation file name length is invalid.");
        }
        if (buffer.getInt() != 0) {
            throw new IllegalArgumentException("Kappa current pointer reserved field must be zero.");
        }
        validateFingerprintField(buffer, domainBinding(expectedDomainId), "Kappa current pointer owner mismatch.");
        final byte[] generationFingerprintBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(generationFingerprintBytes);
        buffer.position(CURRENT_HEADER_LENGTH);
        final byte[] fileNameBytes = new byte[fileNameLength];
        buffer.get(fileNameBytes);
        final String fileName = decodeUtf8(fileNameBytes, "Kappa current pointer generation file name is not UTF-8.");
        final KappaCatalogGenerationId fileGenerationId = KappaCatalogGenerationId.parseFileName(fileName);
        if (!fileGenerationId.equals(generationId)) {
            throw new IllegalArgumentException("Kappa current pointer generation file name does not match sequence.");
        }
        return new CurrentPointer(
                generationId,
                fileName,
                KappaSha256Fingerprint.fromBytes(generationFingerprintBytes));
    }

    static byte[] domainBindingBytes(final DocumentStoreDomainId domainId) {
        return domainBinding(domainId).bytes();
    }

    static LogicalEntries validateLogicalEntries(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final List<KappaCatalogItemEntry> itemEntries,
            final List<KappaCatalogItemVersionEntry> itemVersionEntries,
            final List<KappaCatalogFileVersionEntry> fileVersionEntries) {
        Objects.requireNonNull(itemEntries, "itemEntries");
        Objects.requireNonNull(itemVersionEntries, "itemVersionEntries");
        Objects.requireNonNull(fileVersionEntries, "fileVersionEntries");
        validateCount(itemEntries.size(), MAX_ITEM_COUNT, "Kappa domain generation item count");
        validateCount(itemVersionEntries.size(), MAX_ITEM_VERSION_COUNT,
                "Kappa domain generation item version count");
        validateCount(fileVersionEntries.size(), MAX_FILE_VERSION_COUNT,
                "Kappa domain generation file version count");
        if (itemEntries.isEmpty()) {
            if (!itemVersionEntries.isEmpty() || !fileVersionEntries.isEmpty()) {
                throw new IllegalArgumentException("Logical catalog directories must be empty when no items are active.");
            }
            return new LogicalEntries(List.of(), List.of(), List.of());
        }
        if (itemEntries.size() != itemVersionEntries.size()) {
            throw new IllegalArgumentException("Each active catalog item must have exactly one current item version.");
        }
        final ArrayList<KappaCatalogItemEntry> items = new ArrayList<>(itemEntries.size());
        for (final KappaCatalogItemEntry entry : itemEntries) {
            final KappaCatalogItemEntry checked = Objects.requireNonNull(entry, "itemEntries entry");
            if (!checked.domainId().equals(domainId)) {
                throw new IllegalArgumentException("Catalog item entry domain is inconsistent.");
            }
            for (final KappaCatalogItemEntry previous : items) {
                if (previous.itemId().equals(checked.itemId())) {
                    throw new IllegalArgumentException("Catalog item directory contains a duplicate item id.");
                }
            }
            items.add(checked);
        }
        final ArrayList<KappaCatalogItemVersionEntry> versions = new ArrayList<>(itemVersionEntries.size());
        int nextFileIndex = 0;
        for (final KappaCatalogItemVersionEntry entry : itemVersionEntries) {
            final KappaCatalogItemVersionEntry checked = Objects.requireNonNull(entry, "itemVersionEntries entry");
            validateItemVersionEntry(domainId, generationId, checked);
            final KappaCatalogItemEntry owningItem = findItem(items, checked.itemId());
            if (!owningItem.currentItemVersionId().equals(checked.itemVersionId())
                    || owningItem.currentFileCount() != checked.fileEntryCount()) {
                throw new IllegalArgumentException("Catalog item current version binding is inconsistent.");
            }
            for (final KappaCatalogItemVersionEntry previous : versions) {
                if (previous.itemId().equals(checked.itemId())) {
                    throw new IllegalArgumentException("Catalog item version directory contains a duplicate item id.");
                }
                if (previous.itemVersionId().equals(checked.itemVersionId())) {
                    throw new IllegalArgumentException(
                            "Catalog item version directory contains a duplicate version id.");
                }
            }
            if (checked.firstFileVersionIndex() != nextFileIndex) {
                throw new IllegalArgumentException("Catalog item version file range is not deterministic.");
            }
            nextFileIndex = Math.addExact(nextFileIndex, checked.fileEntryCount());
            versions.add(checked);
        }
        if (nextFileIndex != fileVersionEntries.size()) {
            throw new IllegalArgumentException("Catalog file-version directory is not fully owned by item versions.");
        }
        final ArrayList<KappaCatalogFileVersionEntry> files = new ArrayList<>(fileVersionEntries.size());
        for (final KappaCatalogItemVersionEntry version : versions) {
            final int first = version.firstFileVersionIndex();
            final int end = Math.addExact(first, version.fileEntryCount());
            for (int index = first; index < end; index++) {
                final KappaCatalogFileVersionEntry file = Objects.requireNonNull(
                        fileVersionEntries.get(index),
                        "fileVersionEntries entry");
                validateFileVersionEntry(version, file, index - first, files);
                files.add(file);
            }
        }
        return new LogicalEntries(List.copyOf(items), List.copyOf(versions), List.copyOf(files));
    }

    private static void encodeSegmentEntry(final ByteBuffer buffer, final KappaCatalogSegmentEntry entry) {
        final byte[] fileNameBytes = entry.fileName().getBytes(StandardCharsets.UTF_8);
        if (fileNameBytes.length > ENTRY_FILE_NAME_BYTES) {
            throw new IllegalArgumentException("Catalog segment entry file name exceeds the fixed entry field.");
        }
        buffer.putLong(entry.segmentId().sequence());
        buffer.putLong(entry.catalogGenerationId().sequence());
        buffer.putLong(entry.segmentOwnerGenerationId().sequence());
        buffer.putLong(entry.artifactLength());
        buffer.putInt(entry.recordCount());
        buffer.putInt(entry.segmentFormatVersion());
        buffer.putInt(fileNameBytes.length);
        buffer.putInt(0);
        buffer.put(entry.segmentFingerprint().bytes());
        buffer.put(entry.domainBindingFingerprint().bytes());
        buffer.put(fileNameBytes);
        buffer.put(new byte[ENTRY_FILE_NAME_BYTES - fileNameBytes.length]);
        for (int index = 0; index < ENTRY_RESERVED_LONGS; index++) {
            buffer.putLong(0L);
        }
    }

    private static KappaCatalogSegmentEntry decodeSegmentEntry(
            final ByteBuffer buffer,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId) {
        final KappaSourceSegmentId segmentId = new KappaSourceSegmentId(buffer.getLong());
        final KappaCatalogGenerationId entryGenerationId = new KappaCatalogGenerationId(buffer.getLong());
        if (!entryGenerationId.equals(generationId)) {
            throw new IllegalArgumentException("Catalog segment entry generation binding is inconsistent.");
        }
        final KappaCatalogGenerationId segmentOwnerGenerationId = new KappaCatalogGenerationId(buffer.getLong());
        final long artifactLength = buffer.getLong();
        final int recordCount = buffer.getInt();
        final int segmentFormatVersion = buffer.getInt();
        final int fileNameLength = buffer.getInt();
        if (buffer.getInt() != 0) {
            throw new IllegalArgumentException("Catalog segment entry reserved field must be zero.");
        }
        final byte[] segmentFingerprintBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(segmentFingerprintBytes);
        final byte[] domainBindingBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(domainBindingBytes);
        final String fileName = readFixedUtf8(
                buffer,
                fileNameLength,
                ENTRY_FILE_NAME_BYTES,
                "Catalog segment entry file name");
        validateReservedLongs(buffer, ENTRY_RESERVED_LONGS, "Catalog segment entry reserved fields must be zero.");
        return new KappaCatalogSegmentEntry(
                domainId,
                generationId,
                segmentOwnerGenerationId,
                segmentId,
                fileName,
                artifactLength,
                recordCount,
                segmentFormatVersion,
                KappaSha256Fingerprint.fromBytes(segmentFingerprintBytes),
                KappaSha256Fingerprint.fromBytes(domainBindingBytes));
    }

    private static void encodeItemEntry(final ByteBuffer buffer, final KappaCatalogItemEntry entry) {
        final int start = buffer.position();
        buffer.putInt(ITEM_KIND_STORED_ITEM_CODE);
        buffer.putInt(entry.currentFileCount());
        buffer.putInt(utf8Length(entry.itemId().value(), ID_FIELD_BYTES, "Catalog item id"));
        buffer.putInt(utf8Length(entry.currentItemVersionId().value(), ID_FIELD_BYTES, "Catalog item version id"));
        buffer.putInt(0);
        buffer.putInt(0);
        buffer.putLong(0L);
        putFixedUtf8(buffer, entry.itemId().value(), ID_FIELD_BYTES, "Catalog item id");
        putFixedUtf8(buffer, entry.currentItemVersionId().value(), ID_FIELD_BYTES, "Catalog item version id");
        fillZero(buffer, start + ITEM_ENTRY_LENGTH - buffer.position());
    }

    private static KappaCatalogItemEntry decodeItemEntry(
            final ByteBuffer buffer,
            final DocumentStoreDomainId domainId) {
        final int start = buffer.position();
        final int kindCode = buffer.getInt();
        if (kindCode != ITEM_KIND_STORED_ITEM_CODE) {
            throw new IllegalArgumentException("Catalog item kind is unsupported.");
        }
        final int fileCount = buffer.getInt();
        final int itemIdLength = buffer.getInt();
        final int currentVersionIdLength = buffer.getInt();
        validateZeroInt(buffer.getInt(), "Catalog item entry reserved fields must be zero.");
        validateZeroInt(buffer.getInt(), "Catalog item entry reserved fields must be zero.");
        validateZeroLong(buffer.getLong(), "Catalog item entry reserved fields must be zero.");
        final StoredItemId itemId = new StoredItemId(readFixedUtf8(
                buffer,
                itemIdLength,
                ID_FIELD_BYTES,
                "Catalog item id"));
        final StoredItemVersionId currentVersionId = new StoredItemVersionId(readFixedUtf8(
                buffer,
                currentVersionIdLength,
                ID_FIELD_BYTES,
                "Catalog item current version id"));
        validateZeroPadding(buffer, start + ITEM_ENTRY_LENGTH, "Catalog item entry reserved fields must be zero.");
        return new KappaCatalogItemEntry(
                domainId,
                itemId,
                currentVersionId,
                KappaStoredItemKind.STORED_ITEM,
                fileCount);
    }

    private static void encodeItemVersionEntry(
            final ByteBuffer buffer,
            final KappaCatalogItemVersionEntry entry) {
        final int start = buffer.position();
        buffer.putInt(entry.fileEntryCount());
        buffer.putInt(entry.firstFileVersionIndex());
        buffer.putInt(CURRENT_ITEM_VERSION_MARKER);
        buffer.putInt(FULL_PAYLOAD_CODE);
        buffer.putInt(utf8Length(entry.itemId().value(), ID_FIELD_BYTES, "Catalog item id"));
        buffer.putInt(utf8Length(entry.itemVersionId().value(), ID_FIELD_BYTES, "Catalog item version id"));
        buffer.putLong(entry.catalogGenerationId().sequence());
        putFixedUtf8(buffer, entry.itemId().value(), ID_FIELD_BYTES, "Catalog item id");
        putFixedUtf8(buffer, entry.itemVersionId().value(), ID_FIELD_BYTES, "Catalog item version id");
        fillZero(buffer, start + ITEM_VERSION_ENTRY_LENGTH - buffer.position());
    }

    private static KappaCatalogItemVersionEntry decodeItemVersionEntry(
            final ByteBuffer buffer,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId) {
        final int start = buffer.position();
        final int fileCount = buffer.getInt();
        final int firstFileIndex = buffer.getInt();
        if (buffer.getInt() != CURRENT_ITEM_VERSION_MARKER) {
            throw new IllegalArgumentException("Catalog item version current marker is unsupported.");
        }
        if (buffer.getInt() != FULL_PAYLOAD_CODE) {
            throw new IllegalArgumentException("Catalog item version storage kind is unsupported.");
        }
        final int itemIdLength = buffer.getInt();
        final int itemVersionIdLength = buffer.getInt();
        final KappaCatalogGenerationId entryGenerationId = new KappaCatalogGenerationId(buffer.getLong());
        if (!entryGenerationId.equals(generationId)) {
            throw new IllegalArgumentException("Catalog item version generation binding is inconsistent.");
        }
        final StoredItemId itemId = new StoredItemId(readFixedUtf8(
                buffer,
                itemIdLength,
                ID_FIELD_BYTES,
                "Catalog item version item id"));
        final StoredItemVersionId itemVersionId = new StoredItemVersionId(readFixedUtf8(
                buffer,
                itemVersionIdLength,
                ID_FIELD_BYTES,
                "Catalog item version id"));
        validateZeroPadding(
                buffer,
                start + ITEM_VERSION_ENTRY_LENGTH,
                "Catalog item version entry reserved fields must be zero.");
        return new KappaCatalogItemVersionEntry(
                domainId,
                itemId,
                itemVersionId,
                generationId,
                firstFileIndex,
                fileCount,
                KappaVersionStorageKind.FULL_PAYLOAD);
    }

    private static void encodeFileVersionEntry(
            final ByteBuffer buffer,
            final KappaCatalogFileVersionEntry entry) {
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
        fillZero(buffer, start + FILE_VERSION_ENTRY_LENGTH - buffer.position());
    }

    private static KappaCatalogFileVersionEntry decodeFileVersionEntry(
            final ByteBuffer buffer,
            final DocumentStoreDomainId domainId) {
        final int start = buffer.position();
        final int fileOrdinal = buffer.getInt();
        final int recordOrdinal = buffer.getInt();
        if (buffer.getInt() != FULL_PAYLOAD_CODE) {
            throw new IllegalArgumentException("Catalog file version storage kind is unsupported.");
        }
        if (buffer.getInt() != NONE_COMPRESSION_CODE) {
            throw new IllegalArgumentException("Catalog file version compression kind is unsupported.");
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
        final byte[] sourceFingerprintBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(sourceFingerprintBytes);
        final byte[] storedFingerprintBytes = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(storedFingerprintBytes);
        final StoredItemId itemId = new StoredItemId(readFixedUtf8(
                buffer,
                itemIdLength,
                ID_FIELD_BYTES,
                "Catalog file version item id"));
        final StoredItemVersionId itemVersionId = new StoredItemVersionId(readFixedUtf8(
                buffer,
                itemVersionIdLength,
                ID_FIELD_BYTES,
                "Catalog file version item version id"));
        final StoredFileEntryId fileEntryId = new StoredFileEntryId(readFixedUtf8(
                buffer,
                fileEntryIdLength,
                ID_FIELD_BYTES,
                "Catalog file entry id"));
        final StoredFileVersionId fileVersionId = new StoredFileVersionId(readFixedUtf8(
                buffer,
                fileVersionIdLength,
                ID_FIELD_BYTES,
                "Catalog file version id"));
        validateZeroPadding(
                buffer,
                start + FILE_VERSION_ENTRY_LENGTH,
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
                KappaSha256Fingerprint.fromBytes(sourceFingerprintBytes),
                KappaSha256Fingerprint.fromBytes(storedFingerprintBytes));
        return new KappaCatalogFileVersionEntry(
                domainId,
                itemId,
                itemVersionId,
                fileEntryId,
                fileVersionId,
                fileOrdinal,
                reference);
    }

    private static void validateItemVersionEntry(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaCatalogItemVersionEntry entry) {
        if (!entry.domainId().equals(domainId) || !entry.catalogGenerationId().equals(generationId)) {
            throw new IllegalArgumentException("Catalog item version entry binding is inconsistent.");
        }
    }

    private static void validateFileVersionEntry(
            final KappaCatalogItemVersionEntry version,
            final KappaCatalogFileVersionEntry file,
            final int expectedOrdinal,
            final List<KappaCatalogFileVersionEntry> previousFiles) {
        if (!file.domainId().equals(version.domainId())
                || !file.itemId().equals(version.itemId())
                || !file.itemVersionId().equals(version.itemVersionId())) {
            throw new IllegalArgumentException("Catalog file version owner binding is inconsistent.");
        }
        if (file.fileOrdinal() != expectedOrdinal) {
            throw new IllegalArgumentException("Catalog file versions must use deterministic file ordinals.");
        }
        for (final KappaCatalogFileVersionEntry previous : previousFiles) {
            if (previous.fileVersionId().equals(file.fileVersionId())) {
                throw new IllegalArgumentException("Catalog file-version directory contains a duplicate version id.");
            }
            if (previous.itemId().equals(file.itemId())
                    && previous.itemVersionId().equals(file.itemVersionId())
                    && previous.fileEntryId().equals(file.fileEntryId())) {
                throw new IllegalArgumentException("Catalog item version contains a duplicate file entry id.");
            }
        }
    }

    private static KappaCatalogItemEntry findItem(
            final List<KappaCatalogItemEntry> entries,
            final StoredItemId itemId) {
        for (final KappaCatalogItemEntry entry : entries) {
            if (entry.itemId().equals(itemId)) {
                return entry;
            }
        }
        throw new IllegalArgumentException("Catalog item version references a missing item.");
    }

    private static List<KappaCatalogSegmentEntry> validateSegmentEntries(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final List<KappaCatalogSegmentEntry> segmentEntries) {
        Objects.requireNonNull(segmentEntries, "segmentEntries");
        validateCount(segmentEntries.size(), MAX_SEGMENT_COUNT, "Kappa domain generation segment count");
        final ArrayList<KappaCatalogSegmentEntry> entries = new ArrayList<>(segmentEntries.size());
        for (final KappaCatalogSegmentEntry entry : segmentEntries) {
            final KappaCatalogSegmentEntry checked = Objects.requireNonNull(entry, "segmentEntries entry");
            if (!checked.domainId().equals(domainId) || !checked.catalogGenerationId().equals(generationId)) {
                throw new IllegalArgumentException("Catalog segment entry binding is inconsistent.");
            }
            for (final KappaCatalogSegmentEntry previous : entries) {
                if (previous.segmentId().equals(checked.segmentId())) {
                    throw new IllegalArgumentException("Catalog segment directory contains a duplicate segment id.");
                }
                if (previous.fileName().equals(checked.fileName())) {
                    throw new IllegalArgumentException("Catalog segment directory contains a duplicate file name.");
                }
            }
            entries.add(checked);
        }
        return List.copyOf(entries);
    }

    private static SectionInfo readSectionInfo(
            final ByteBuffer buffer,
            final int maxCount,
            final int expectedEntryLength,
            final String label) {
        final int count = buffer.getInt();
        final int offset = buffer.getInt();
        final int length = buffer.getInt();
        final int entryLength = buffer.getInt();
        validateCount(count, maxCount, "Kappa domain generation " + label + " count");
        if (entryLength != expectedEntryLength) {
            throw new IllegalArgumentException("Kappa domain generation " + label + " entry length is unsupported.");
        }
        final int expectedLength = Math.multiplyExact(count, expectedEntryLength);
        if (length != expectedLength) {
            throw new IllegalArgumentException("Kappa domain generation " + label + " directory length is invalid.");
        }
        return new SectionInfo(count, offset, length, entryLength, label);
    }

    private static void validateSectionLayout(
            final int totalLength,
            final SectionInfo segmentSection,
            final SectionInfo itemSection,
            final SectionInfo itemVersionSection,
            final SectionInfo fileVersionSection) {
        validateSectionAt(segmentSection, GENERATION_HEADER_LENGTH);
        validateSectionAt(itemSection, Math.addExact(segmentSection.offset(), segmentSection.length()));
        validateSectionAt(itemVersionSection, Math.addExact(itemSection.offset(), itemSection.length()));
        validateSectionAt(fileVersionSection, Math.addExact(itemVersionSection.offset(), itemVersionSection.length()));
        if (totalLength != Math.addExact(fileVersionSection.offset(), fileVersionSection.length())) {
            throw new IllegalArgumentException("Kappa domain generation directory bounds are invalid.");
        }
    }

    private static void validateSectionAt(final SectionInfo section, final int expectedOffset) {
        if (section.offset() != expectedOffset) {
            throw new IllegalArgumentException("Kappa domain generation " + section.label()
                    + " directory offset is invalid.");
        }
    }

    private static void validateCount(final int count, final int maxCount, final String label) {
        if (count < 0 || count > maxCount) {
            throw new IllegalArgumentException(label + " is outside the supported bound.");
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

    private static void validateReservedLongs(final ByteBuffer buffer, final int count, final String message) {
        for (int index = 0; index < count; index++) {
            if (buffer.getLong() != 0L) {
                throw new IllegalArgumentException(message);
            }
        }
    }

    private static void validateHeaderReservedInts(final ByteBuffer buffer) {
        for (int index = 0; index < HEADER_RESERVED_INTS; index++) {
            if (buffer.getInt() != 0) {
                throw new IllegalArgumentException("Kappa domain generation reserved fields must be zero.");
            }
        }
    }

    private static void validateZeroInt(final int value, final String message) {
        if (value != 0) {
            throw new IllegalArgumentException(message);
        }
    }

    private static void validateZeroLong(final long value, final String message) {
        if (value != 0L) {
            throw new IllegalArgumentException(message);
        }
    }

    private static void validateZeroPadding(final ByteBuffer buffer, final int endOffset, final String message) {
        while (buffer.position() < endOffset) {
            if (buffer.get() != 0) {
                throw new IllegalArgumentException(message);
            }
        }
    }

    private static void validateFingerprint(final byte[] bytes, final int offset, final String message) {
        final KappaSha256Fingerprint expected = KappaSha256Fingerprint.fromBytes(
                Arrays.copyOfRange(bytes, offset, offset + KappaSha256Fingerprint.BYTE_LENGTH));
        final KappaSha256Fingerprint actual = fingerprintWithZeroedRange(bytes, offset);
        if (!expected.equals(actual)) {
            throw new IllegalArgumentException(message);
        }
    }

    private static KappaSha256Fingerprint fingerprintWithZeroedRange(final byte[] bytes, final int offset) {
        final byte[] copy = bytes.clone();
        Arrays.fill(copy, offset, offset + KappaSha256Fingerprint.BYTE_LENGTH, (byte) 0);
        return KappaSha256Fingerprint.digest(copy);
    }

    private static KappaSha256Fingerprint domainBinding(final DocumentStoreDomainId domainId) {
        Objects.requireNonNull(domainId, "domainId");
        return KappaSha256Fingerprint.digestUtf8("kappa-domain-binding-v1:" + domainId.value());
    }

    private static int utf8Length(final String text, final int maxLength, final String label) {
        final byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= 0 || bytes.length > maxLength) {
            throw new IllegalArgumentException(label + " exceeds the fixed catalog field bound.");
        }
        return bytes.length;
    }

    private static void putFixedUtf8(
            final ByteBuffer buffer,
            final String text,
            final int fieldLength,
            final String label) {
        final byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= 0 || bytes.length > fieldLength) {
            throw new IllegalArgumentException(label + " exceeds the fixed catalog field bound.");
        }
        buffer.put(bytes);
        fillZero(buffer, fieldLength - bytes.length);
    }

    private static String readFixedUtf8(
            final ByteBuffer buffer,
            final int textLength,
            final int fieldLength,
            final String label) {
        if (textLength <= 0 || textLength > fieldLength) {
            throw new IllegalArgumentException(label + " length is invalid.");
        }
        final byte[] bytes = new byte[fieldLength];
        buffer.get(bytes);
        for (int index = textLength; index < bytes.length; index++) {
            if (bytes[index] != 0) {
                throw new IllegalArgumentException(label + " padding must be zero.");
            }
        }
        return decodeUtf8(Arrays.copyOf(bytes, textLength), label + " is not UTF-8.");
    }

    private static void fillZero(final ByteBuffer buffer, final int count) {
        if (count < 0) {
            throw new IllegalArgumentException("Catalog entry writer exceeded the fixed entry length.");
        }
        for (int index = 0; index < count; index++) {
            buffer.put((byte) 0);
        }
    }

    private static String decodeUtf8(final byte[] bytes, final String message) {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (final CharacterCodingException exception) {
            throw new IllegalArgumentException(message, exception);
        }
    }

    record CurrentPointer(
            KappaCatalogGenerationId generationId,
            String generationFileName,
            KappaSha256Fingerprint generationFingerprint) {

        CurrentPointer {
            generationId = Objects.requireNonNull(generationId, "generationId");
            generationFileName = Objects.requireNonNull(generationFileName, "generationFileName");
            generationFingerprint = Objects.requireNonNull(generationFingerprint, "generationFingerprint");
        }
    }

    record LogicalEntries(
            List<KappaCatalogItemEntry> itemEntries,
            List<KappaCatalogItemVersionEntry> itemVersionEntries,
            List<KappaCatalogFileVersionEntry> fileVersionEntries) {

        LogicalEntries {
            itemEntries = List.copyOf(Objects.requireNonNull(itemEntries, "itemEntries"));
            itemVersionEntries = List.copyOf(Objects.requireNonNull(itemVersionEntries, "itemVersionEntries"));
            fileVersionEntries = List.copyOf(Objects.requireNonNull(fileVersionEntries, "fileVersionEntries"));
        }
    }

    private record SectionInfo(int count, int offset, int length, int entryLength, String label) {

        SectionInfo {
            if (count < 0 || offset < 0 || length < 0 || entryLength <= 0) {
                throw new IllegalArgumentException("Kappa domain generation section bounds are invalid.");
            }
            label = Objects.requireNonNull(label, "label");
        }
    }
}
