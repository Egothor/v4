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
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidence;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;

/**
 * Common binary format support for owner-bound {@code .gdblx} local lexicon sidecars.
 *
 * <p>The binary format has two modes. Lazy mode stores an owner-bound sidecar that may be
 * materialized from canonical term evidence after reopen. Mandatory mode stores a manifest-
 * referenced sidecar that must already exist and must match the committed barrel reference exactly.
 * In both cases, validation enforces owner identity, checksum integrity, compact entry layout, and
 * posting-dictionary consistency before a cursor or descriptor is exposed.</p>
 */
final class ResidentPersistentLocalLexicon {

    static final int VERSION = 2;
    static final int HEADER_BYTES = 128;
    static final int ENTRY_BYTES = 56;
    static final int FOOTER_MAGIC = 0x474C5846;
    static final int LAZY_OWNER_BOUND_MODE = 1;
    static final int MANDATORY_MANIFEST_REFERENCED_MODE = 2;

    private static final int COMPARE_BUFFER_BYTES = 4096;

    private ResidentPersistentLocalLexicon() {
    }

    static byte[] toBytes(
            final ResidentPersistentBarrelFileReference owner,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentCanonicalTermEvidence evidence,
            final ResidentPersistentResourceBounds bounds) {
        return toBytes(owner, postingIndex, evidence, bounds, LAZY_OWNER_BOUND_MODE);
    }

    static byte[] toBytes(
            final ResidentPersistentBarrelFileReference owner,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentCanonicalTermEvidence evidence,
            final ResidentPersistentResourceBounds bounds,
            final int mode) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(evidence, "evidence");
        Objects.requireNonNull(bounds, "bounds");
        validateMode(mode);
        final int termCount = evidence.count();
        final int arenaLength = evidence.byteArenaLength();
        if (termCount == 0) {
            throw new IllegalArgumentException("Local lexicon sidecar requires canonical term evidence.");
        }
        bounds.validateLocalLexiconTermCount(termCount);
        bounds.validateLocalLexiconArenaBytes(arenaLength);
        final AnalyzerId[] analyzerTable = ResidentPersistentAnalyzerIdTable.uniqueFrom(evidence);
        final long analyzerTableLength = Math.multiplyExact((long) analyzerTable.length, (long) AnalyzerId.BYTE_LENGTH);
        final long entryTableOffset = Math.addExact((long) HEADER_BYTES, analyzerTableLength);
        final long entryTableLength = Math.multiplyExact((long) termCount, (long) ENTRY_BYTES);
        bounds.validateLocalLexiconEntryTableBytes(entryTableLength);
        final long arenaOffset = Math.addExact(entryTableOffset, entryTableLength);
        final long footerOffset = Math.addExact(arenaOffset, (long) arenaLength);
        final long fileLength = Math.addExact(footerOffset, (long) ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        bounds.validateLocalLexiconFileBytes(fileLength);
        bounds.validateLocalLexiconTempFileBytes(fileLength);
        if (fileLength > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Local lexicon sidecar is outside the supported heap build range.");
        }
        final ByteBuffer body = littleEndianBuffer(Math.toIntExact(footerOffset));
        final int maxTermByteLength = maxTermByteLength(evidence, bounds);
        body.putInt(ResidentPersistentFormat.LOCAL_LEXICON_MAGIC);
        body.putInt(VERSION);
        body.putInt(ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        body.putInt(HEADER_BYTES);
        body.putLong(fileLength);
        body.putLong(owner.barrelId());
        body.putLong(owner.barrelGeneration());
        body.putLong(owner.fileLength());
        body.putLong(owner.checksumCrc32c());
        body.putInt(ResidentPersistentFormat.LOCAL_LEXICON_OWNER_BOUND_FORMAT_ID);
        body.putInt(mode);
        body.putInt(termCount);
        body.putInt(ENTRY_BYTES);
        body.putInt(arenaLength);
        body.putInt(maxTermByteLength);
        body.putLong(entryTableOffset);
        body.putLong(arenaOffset);
        body.putLong(footerOffset);
        body.putLong(HEADER_BYTES);
        body.putLong(0L);
        body.putInt(analyzerTable.length);
        body.putInt(0);
        ResidentPersistentAnalyzerIdTable.writeTable(body, analyzerTable);
        int expectedOffset = 0;
        for (int index = 0; index < termCount; index++) {
            final int fieldId = evidence.fieldIdAt(index);
            final AnalyzerId analyzerId = evidence.analyzerIdAt(index);
            final int offset = evidence.byteOffsetAt(index);
            final int length = evidence.byteLengthAt(index);
            if (offset != expectedOffset) {
                throw new IllegalArgumentException("Local lexicon byte arena must be compact in entry order.");
            }
            // The posting count is recorded as a cross-check that the lexicon entry belongs to the
            // owning posting dictionary; the local lexicon is not allowed to invent terms.
            final int postingCount = postingIndex.postingCountForFieldTermKey(
                    fieldId,
                    evidence.hashHighAt(index),
                    evidence.hashLowAt(index));
            if (postingCount <= 0) {
                throw new IllegalArgumentException("Local lexicon evidence term is absent from the posting dictionary.");
            }
            body.putInt(fieldId);
            body.putInt(ResidentPersistentAnalyzerIdTable.ordinalOf(analyzerTable, analyzerId));
            body.putLong(evidence.hashHighAt(index));
            body.putLong(evidence.hashLowAt(index));
            body.putInt(offset);
            body.putInt(length);
            body.putInt(postingCount);
            body.putInt(0);
            body.putLong(0L);
            body.putLong(0L);
            expectedOffset = Math.addExact(expectedOffset, length);
        }
        if (expectedOffset != arenaLength) {
            throw new IllegalArgumentException("Local lexicon byte arena length does not match entries.");
        }
        body.put(evidence.byteArenaCopy());
        final long checksum = ResidentPersistentIo.crc32c(body.array());
        final ByteBuffer file = littleEndianBuffer(Math.toIntExact(fileLength));
        file.put(body.array());
        file.putInt(FOOTER_MAGIC);
        file.putInt(ResidentPersistentChecksumKind.CRC32C.code());
        file.putLong(0L);
        file.putLong(footerOffset);
        file.putLong(checksum);
        return file.array();
    }

    static long estimatedFileLength(
            final ResidentCanonicalTermEvidence evidence,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(evidence, "evidence");
        Objects.requireNonNull(bounds, "bounds");
        final int termCount = evidence.count();
        final int arenaLength = evidence.byteArenaLength();
        if (termCount == 0) {
            throw new IllegalArgumentException("Local lexicon estimate requires canonical term evidence.");
        }
        bounds.validateLocalLexiconTermCount(termCount);
        bounds.validateLocalLexiconArenaBytes(arenaLength);
        final long analyzerTableLength = Math.multiplyExact(
                (long) ResidentPersistentAnalyzerIdTable.uniqueFrom(evidence).length,
                (long) AnalyzerId.BYTE_LENGTH);
        final long entryTableLength = Math.multiplyExact((long) termCount, (long) ENTRY_BYTES);
        bounds.validateLocalLexiconEntryTableBytes(entryTableLength);
        final long arenaOffset = Math.addExact(Math.addExact((long) HEADER_BYTES, analyzerTableLength), entryTableLength);
        final long footerOffset = Math.addExact(arenaOffset, (long) arenaLength);
        final long fileLength = Math.addExact(footerOffset, (long) ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        bounds.validateLocalLexiconFileBytes(fileLength);
        return fileLength;
    }

    static ReadResult readIfPresent(
            final Path directory,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(bounds, "bounds");
        final Path file = directory.resolve(ResidentPersistentFormat.localLexiconFileName(
                owner.barrelId(),
                owner.barrelGeneration()));
        if (!Files.isRegularFile(file)) {
            return ReadResult.missing(file);
        }
        try {
            return ReadResult.available(read(file, owner, bounds));
        } catch (final CorruptBarrelException | IllegalArgumentException | ArithmeticException exception) {
            return ReadResult.unavailable(file, exception.getMessage(), exception);
        }
    }

    static Descriptor read(
            final Path file,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(bounds, "bounds");
        try {
            return readValidated(file, owner, bounds, true, LAZY_OWNER_BOUND_MODE);
        } catch (final IllegalArgumentException | ArithmeticException exception) {
            throw corrupt("Persistent local lexicon validation failed.", exception);
        }
    }

    static Descriptor readTemporary(
            final Path file,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return readValidated(file, owner, bounds, false, LAZY_OWNER_BOUND_MODE);
    }

    static Descriptor readMandatoryTemporary(
            final Path file,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return readValidated(file, owner, bounds, false, MANDATORY_MANIFEST_REFERENCED_MODE);
    }

    static ResidentPersistentLocalLexiconFileReference readMandatory(
            final Path file,
            final ResidentPersistentLocalLexiconFileReference reference,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final Descriptor descriptor = readMandatoryDescriptor(file, reference, owner, postingIndex, bounds);
        return new ResidentPersistentLocalLexiconFileReference(
                reference.fileName(),
                reference.barrelId(),
                reference.barrelGeneration(),
                descriptor.fileLength(),
                descriptor.checksumCrc32c(),
                reference.formatId(),
                reference.mode(),
                reference.version());
    }

    static Descriptor readMandatoryDescriptor(
            final Path file,
            final ResidentPersistentLocalLexiconFileReference reference,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(postingIndex, "postingIndex");
        try {
            final Descriptor descriptor = readValidated(file, owner, bounds, true, MANDATORY_MANIFEST_REFERENCED_MODE);
            if (descriptor.fileLength() != reference.fileLength()) {
                throw corrupt("Persistent mandatory local lexicon length does not match the manifest reference.");
            }
            if (descriptor.checksumCrc32c() != reference.checksumCrc32c()) {
                throw corrupt("Persistent mandatory local lexicon checksum does not match the manifest reference.");
            }
            if (reference.formatId() != ResidentPersistentFormat.LOCAL_LEXICON_OWNER_BOUND_FORMAT_ID
                    || reference.mode() != MANDATORY_MANIFEST_REFERENCED_MODE
                    || reference.version() != VERSION) {
                throw corrupt("Persistent mandatory local lexicon manifest binding is not supported.");
            }
            validatePostingDictionary(descriptor, postingIndex);
            return descriptor;
        } catch (final IllegalArgumentException | ArithmeticException exception) {
            throw corrupt("Persistent mandatory local lexicon validation failed.", exception);
        }
    }

    private static Descriptor readValidated(
            final Path file,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentResourceBounds bounds,
            final boolean validateCanonicalFileName,
            final int expectedMode) throws IOException {
        validateMode(expectedMode);
        if (validateCanonicalFileName) {
            final ResidentPersistentLocalLexiconFileName fileName =
                    ResidentPersistentFormat.parseLocalLexiconFileName(file.getFileName().toString());
            if (fileName.barrelId() != owner.barrelId() || fileName.barrelGeneration() != owner.barrelGeneration()) {
                throw corrupt("Persistent local lexicon file name does not match the expected owner barrel.");
            }
        }
        if (!Files.isRegularFile(file)) {
            throw corrupt("Persistent local lexicon sidecar is missing.");
        }
        final long actualFileLength = Files.size(file);
        bounds.validateLocalLexiconFileBytes(actualFileLength);
        if (actualFileLength < HEADER_BYTES + ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
            throw corrupt("Persistent local lexicon sidecar is truncated.");
        }
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            Header header = readHeader(channel, actualFileLength, owner, bounds, expectedMode);
            final long entryTableLength = Math.multiplyExact((long) header.termCount, (long) ENTRY_BYTES);
            header = header.withFooterChecksum(validateFooterAndChecksum(channel, header.footerOffset));
            final AnalyzerId[] analyzerTable = readAnalyzerTable(channel, header);
            final EntryTable entries = readEntries(channel, header, entryTableLength, bounds, analyzerTable);
            return new Descriptor(
                    file,
                    owner.barrelId(),
                    owner.barrelGeneration(),
                    owner.fileLength(),
                    owner.checksumCrc32c(),
                    actualFileLength,
                    header.footerChecksumCrc32c,
                    header.termCount,
                    header.entryTableOffset,
                    header.arenaOffset,
                    header.arenaLength,
                    entries.fieldIds,
                    entries.analyzerTable,
                    entries.analyzerOrdinals,
                    entries.hashHighs,
                    entries.hashLows,
                    entries.byteOffsets,
                    entries.byteLengths,
                    entries.postingCounts);
        }
    }

    private static Header readHeader(
            final FileChannel channel,
            final long actualFileLength,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentResourceBounds bounds,
            final int expectedMode) throws IOException {
        final ByteBuffer header = littleEndianBuffer(HEADER_BYTES);
        readFully(channel, header, 0L, "Persistent local lexicon header is truncated.");
        if (header.getInt(0) != ResidentPersistentFormat.LOCAL_LEXICON_MAGIC) {
            throw corrupt("Persistent local lexicon sidecar has an invalid magic value.");
        }
        final int version = header.getInt(4);
        if (version != VERSION) {
            throw corrupt("Unsupported persistent local lexicon sidecar version: " + version);
        }
        ResidentPersistentFormat.validateByteOrderMarker(header.getInt(8));
        if (header.getInt(12) != HEADER_BYTES) {
            throw corrupt("Persistent local lexicon header length is invalid.");
        }
        final long fileLength = header.getLong(16);
        if (fileLength != actualFileLength) {
            throw corrupt("Persistent local lexicon file length does not match the header.");
        }
        if (header.getLong(24) != owner.barrelId() || header.getLong(32) != owner.barrelGeneration()) {
            throw corrupt("Persistent local lexicon owner does not match the expected barrel.");
        }
        if (header.getLong(40) != owner.fileLength()
                || header.getLong(48) != owner.checksumCrc32c()) {
            throw corrupt("Persistent local lexicon owner barrel metadata is stale.");
        }
        if (header.getInt(56) != ResidentPersistentFormat.LOCAL_LEXICON_OWNER_BOUND_FORMAT_ID) {
            throw corrupt("Persistent local lexicon compatibility format is not supported.");
        }
        if (header.getInt(60) != expectedMode) {
            throw corrupt("Persistent local lexicon mode is not supported.");
        }
        final int termCount = validateNonNegative("local lexicon term count", header.getInt(64));
        if (header.getInt(68) != ENTRY_BYTES) {
            throw corrupt("Persistent local lexicon entry width is not supported.");
        }
        final int arenaLength = validateNonNegative("local lexicon byte arena length", header.getInt(72));
        final int maxTermByteLength = validateNonNegative("local lexicon max term byte length", header.getInt(76));
        final long entryTableOffset = header.getLong(80);
        final long arenaOffset = header.getLong(88);
        final long footerOffset = header.getLong(96);
        final long analyzerTableOffset = header.getLong(104);
        if (header.getLong(112) != 0L || header.getInt(124) != 0) {
            throw corrupt("Persistent local lexicon header has non-zero reserved fields.");
        }
        final int analyzerCount = validateNonNegative("local lexicon analyzer count", header.getInt(120));
        bounds.validateLocalLexiconTermCount(termCount);
        bounds.validateLocalLexiconArenaBytes(arenaLength);
        if (maxTermByteLength == 0 && termCount > 0) {
            throw corrupt("Persistent local lexicon max term byte length is invalid.");
        }
        if (maxTermByteLength > 0) {
            bounds.validateLocalLexiconTermBytes(maxTermByteLength);
        }
        final long entryTableLength = Math.multiplyExact((long) termCount, (long) ENTRY_BYTES);
        bounds.validateLocalLexiconEntryTableBytes(entryTableLength);
        final long analyzerTableLength = Math.multiplyExact((long) analyzerCount, (long) AnalyzerId.BYTE_LENGTH);
        if (analyzerTableOffset != HEADER_BYTES
                || entryTableOffset != Math.addExact(analyzerTableOffset, analyzerTableLength)
                || arenaOffset != Math.addExact(entryTableOffset, entryTableLength)
                || footerOffset != Math.addExact(arenaOffset, (long) arenaLength)
                || Math.addExact(footerOffset, (long) ResidentPersistentFormat.FOOTER_LENGTH_BYTES) != actualFileLength) {
            throw corrupt("Persistent local lexicon region bounds are invalid.");
        }
        if (termCount == 0 || arenaLength == 0) {
            throw corrupt("Persistent local lexicon sidecar must contain at least one term.");
        }
        if (analyzerCount == 0) {
            throw corrupt("Persistent local lexicon analyzer table is empty.");
        }
        return new Header(termCount, arenaLength, analyzerCount, analyzerTableOffset, entryTableOffset, arenaOffset,
                footerOffset, 0L);
    }

    private static void validateMode(final int mode) {
        if (mode != LAZY_OWNER_BOUND_MODE && mode != MANDATORY_MANIFEST_REFERENCED_MODE) {
            throw new IllegalArgumentException("Local lexicon mode is not supported: " + mode);
        }
    }

    private static void validatePostingDictionary(
            final Descriptor descriptor,
            final ResidentEncodedPostingIndex postingIndex) {
        for (int index = 0; index < descriptor.termCount(); index++) {
            final int postingCount = postingIndex.postingCountForFieldTermKey(
                    descriptor.fieldIdAt(index),
                    descriptor.hashHighAt(index),
                    descriptor.hashLowAt(index));
            if (postingCount != descriptor.postingCountAt(index)) {
                throw corrupt("Persistent mandatory local lexicon posting dictionary binding does not match.");
            }
        }
    }

    private static long validateFooterAndChecksum(final FileChannel channel, final long footerOffset)
            throws IOException {
        final ByteBuffer footer = littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        readFully(channel, footer, footerOffset, "Persistent local lexicon footer is truncated.");
        if (footer.getInt(0) != FOOTER_MAGIC) {
            throw corrupt("Persistent local lexicon footer has an invalid magic value.");
        }
        ResidentPersistentFormat.validateChecksumKind(footer.getInt(4));
        final long coverageStart = footer.getLong(8);
        final long coverageLength = footer.getLong(16);
        final long expectedChecksum = ResidentPersistentFormat.validateCrc32c(
                "localLexiconChecksumCrc32c",
                footer.getLong(24));
        if (coverageStart != 0L || coverageLength != footerOffset) {
            throw corrupt("Persistent local lexicon checksum coverage is invalid.");
        }
        final long actualChecksum = ResidentPersistentIo.crc32c(channel, coverageStart, coverageLength);
        if (actualChecksum != expectedChecksum) {
            throw corrupt("Persistent local lexicon CRC32C checksum does not match.");
        }
        return expectedChecksum;
    }

    private static EntryTable readEntries(
            final FileChannel channel,
            final Header header,
            final long entryTableLength,
            final ResidentPersistentResourceBounds bounds,
            final AnalyzerId[] analyzerTable) throws IOException {
        final int entryTableBytes = checkedIntLength(entryTableLength, "local lexicon entry table");
        final ByteBuffer buffer = littleEndianBuffer(entryTableBytes);
        readFully(channel, buffer, header.entryTableOffset, "Persistent local lexicon entry table is truncated.");
        final int[] fieldIds = new int[header.termCount];
        final int[] analyzerOrdinals = new int[header.termCount];
        final long[] hashHighs = new long[header.termCount];
        final long[] hashLows = new long[header.termCount];
        final int[] byteOffsets = new int[header.termCount];
        final int[] byteLengths = new int[header.termCount];
        final int[] postingCounts = new int[header.termCount];
        int expectedOffset = 0;
        final ByteBuffer left = ByteBuffer.allocate(COMPARE_BUFFER_BYTES);
        final ByteBuffer right = ByteBuffer.allocate(COMPARE_BUFFER_BYTES);
        for (int index = 0; index < header.termCount; index++) {
            fieldIds[index] = validateNonNegative("local lexicon field id", buffer.getInt());
            final int analyzerOrdinal = validateNonNegative("local lexicon analyzer ordinal", buffer.getInt());
            if (analyzerOrdinal >= analyzerTable.length) {
                throw corrupt("Persistent local lexicon analyzer ordinal is outside the analyzer table.");
            }
            analyzerOrdinals[index] = analyzerOrdinal;
            hashHighs[index] = buffer.getLong();
            hashLows[index] = buffer.getLong();
            byteOffsets[index] = validateNonNegative("local lexicon term byte offset", buffer.getInt());
            byteLengths[index] = buffer.getInt();
            postingCounts[index] = buffer.getInt();
            final int reserved = buffer.getInt();
            final long reservedA = buffer.getLong();
            final long reservedB = buffer.getLong();
            if (reserved != 0 || reservedA != 0L || reservedB != 0L) {
                throw corrupt("Persistent local lexicon entry has non-zero reserved fields.");
            }
            bounds.validateLocalLexiconTermBytes(byteLengths[index]);
            if (postingCounts[index] <= 0) {
                throw corrupt("Persistent local lexicon posting count must be positive.");
            }
            if (byteOffsets[index] != expectedOffset) {
                throw corrupt("Persistent local lexicon byte ranges must be compact in entry order.");
            }
            if (byteOffsets[index] > header.arenaLength - byteLengths[index]) {
                throw corrupt("Persistent local lexicon byte range is outside the arena.");
            }
            if (index > 0 && compareEntries(
                    channel,
                    header.arenaOffset,
                    fieldIds,
                    analyzerTable,
                    analyzerOrdinals,
                    hashHighs,
                    hashLows,
                    byteOffsets,
                    byteLengths,
                    index - 1,
                    index,
                    left,
                    right) >= 0) {
                throw corrupt("Persistent local lexicon entries are unsorted or duplicate.");
            }
            expectedOffset = Math.addExact(expectedOffset, byteLengths[index]);
        }
        if (expectedOffset != header.arenaLength) {
            throw corrupt("Persistent local lexicon entries do not cover the byte arena.");
        }
        ResidentPersistentTermHashCollisionValidator.rejectSameScopeHashWithDifferentBytes(
                channel,
                header.arenaOffset,
                fieldIds,
                analyzerOrdinals,
                hashHighs,
                hashLows,
                byteOffsets,
                byteLengths,
                "Persistent local lexicon contains distinct canonical terms with the same term hash.");
        return new EntryTable(
                fieldIds,
                analyzerTable,
                analyzerOrdinals,
                hashHighs,
                hashLows,
                byteOffsets,
                byteLengths,
                postingCounts);
    }

    private static AnalyzerId[] readAnalyzerTable(
            final FileChannel channel,
            final Header header) throws IOException {
        final long tableLength = Math.multiplyExact((long) header.analyzerCount, (long) AnalyzerId.BYTE_LENGTH);
        final ByteBuffer buffer = littleEndianBuffer(checkedIntLength(tableLength, "local lexicon analyzer table"));
        readFully(channel, buffer, header.analyzerTableOffset, "Persistent local lexicon analyzer table is truncated.");
        return ResidentPersistentAnalyzerIdTable.readTable(buffer, header.analyzerCount, "local lexicon");
    }

    private static int maxTermByteLength(
            final ResidentCanonicalTermEvidence evidence,
            final ResidentPersistentResourceBounds bounds) {
        int max = 0;
        for (int index = 0; index < evidence.count(); index++) {
            final int length = evidence.byteLengthAt(index);
            bounds.validateLocalLexiconTermBytes(length);
            max = Math.max(max, length);
        }
        return max;
    }

    private static int compareEntries(
            final FileChannel channel,
            final long arenaOffset,
            final int[] fieldIds,
            final AnalyzerId[] analyzerTable,
            final int[] analyzerOrdinals,
            final long[] hashHighs,
            final long[] hashLows,
            final int[] byteOffsets,
            final int[] byteLengths,
            final int leftIndex,
            final int rightIndex,
            final ByteBuffer left,
            final ByteBuffer right) throws IOException {
        if (fieldIds[leftIndex] != fieldIds[rightIndex]) {
            return Integer.compare(fieldIds[leftIndex], fieldIds[rightIndex]);
        }
        final AnalyzerId leftAnalyzerId = analyzerTable[analyzerOrdinals[leftIndex]];
        final AnalyzerId rightAnalyzerId = analyzerTable[analyzerOrdinals[rightIndex]];
        final int analyzerComparison = leftAnalyzerId.compareTo(rightAnalyzerId);
        if (analyzerComparison != 0) {
            return analyzerComparison;
        }
        final int bytes = compareArenaBytes(
                channel,
                arenaOffset + byteOffsets[leftIndex],
                byteLengths[leftIndex],
                arenaOffset + byteOffsets[rightIndex],
                byteLengths[rightIndex],
                left,
                right);
        if (bytes != 0) {
            return bytes;
        }
        if (hashHighs[leftIndex] != hashHighs[rightIndex]) {
            return Long.compare(hashHighs[leftIndex], hashHighs[rightIndex]);
        }
        return Long.compare(hashLows[leftIndex], hashLows[rightIndex]);
    }

    static int compareArenaBytes(
            final FileChannel channel,
            final long leftOffset,
            final int leftLength,
            final long rightOffset,
            final int rightLength,
            final ByteBuffer left,
            final ByteBuffer right) throws IOException {
        final int shared = Math.min(leftLength, rightLength);
        int compared = 0;
        while (compared < shared) {
            final int chunk = Math.min(left.capacity(), shared - compared);
            left.clear();
            right.clear();
            left.limit(chunk);
            right.limit(chunk);
            readFully(channel, left, leftOffset + compared, "Persistent local lexicon arena is truncated.");
            readFully(channel, right, rightOffset + compared, "Persistent local lexicon arena is truncated.");
            for (int index = 0; index < chunk; index++) {
                final int leftByte = left.get(index) & 0xff;
                final int rightByte = right.get(index) & 0xff;
                if (leftByte != rightByte) {
                    return leftByte < rightByte ? -1 : 1;
                }
            }
            compared += chunk;
        }
        return Integer.compare(leftLength, rightLength);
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

    private static ByteBuffer littleEndianBuffer(final int bytes) {
        return ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static int checkedIntLength(final long length, final String name) {
        if (length < 0L || length > Integer.MAX_VALUE) {
            throw corrupt("Persistent " + name + " length is outside the supported heap range.");
        }
        return Math.toIntExact(length);
    }

    private static int validateNonNegative(final String name, final int value) {
        if (value < 0) {
            throw corrupt("Persistent " + name + " is negative.");
        }
        return value;
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }

    private static CorruptBarrelException corrupt(final String message, final Throwable cause) {
        return new CorruptBarrelException(message, cause);
    }

    private record Header(
            int termCount,
            int arenaLength,
            int analyzerCount,
            long analyzerTableOffset,
            long entryTableOffset,
            long arenaOffset,
            long footerOffset,
            long footerChecksumCrc32c) {

        Header withFooterChecksum(final long checksumCrc32c) {
            return new Header(
                    this.termCount,
                    this.arenaLength,
                    this.analyzerCount,
                    this.analyzerTableOffset,
                    this.entryTableOffset,
                    this.arenaOffset,
                    this.footerOffset,
                    checksumCrc32c);
        }
    }

    private record EntryTable(
            int[] fieldIds,
            AnalyzerId[] analyzerTable,
            int[] analyzerOrdinals,
            long[] hashHighs,
            long[] hashLows,
            int[] byteOffsets,
            int[] byteLengths,
            int[] postingCounts) {
    }

    /**
     * Non-throwing availability result for optional lazy lexicon sidecars.
     */
    record ReadResult(Path file, boolean present, boolean available, Descriptor descriptor, String reason, Throwable cause) {

        static ReadResult missing(final Path file) {
            return new ReadResult(file, false, false, null, "missing", null);
        }

        static ReadResult available(final Descriptor descriptor) {
            return new ReadResult(descriptor.file(), true, true, descriptor, null, null);
        }

        static ReadResult unavailable(final Path file, final String reason, final Throwable cause) {
            return new ReadResult(file, true, false, null, reason, cause);
        }

        ReadResult {
            file = Objects.requireNonNull(file, "file");
            if (available) {
                descriptor = Objects.requireNonNull(descriptor, "descriptor");
            }
        }
    }

    /**
     * Trusted descriptor for one fully validated local lexicon sidecar.
     *
     * <p>Descriptor-bound cursor reuse assumes the owning published sidecar file is immutable after
     * validation, as with other manifest-referenced or owner-bound resident artifacts. Cursor open
     * therefore rechecks file length, but does not recompute the full file checksum on every
     * planning pass.</p>
     */
    record Descriptor(
            Path file,
            long barrelId,
            long barrelGeneration,
            long ownerBarrelFileLength,
            long ownerBarrelChecksumCrc32c,
            long fileLength,
            long checksumCrc32c,
            int termCount,
            long entryTableOffset,
            long arenaOffset,
            int arenaLength,
            int[] fieldIds,
            AnalyzerId[] analyzerTable,
            int[] analyzerOrdinals,
            long[] hashHighs,
            long[] hashLows,
            int[] byteOffsets,
            int[] byteLengths,
            int[] postingCounts) {

        Descriptor {
            file = Objects.requireNonNull(file, "file");
            ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
            ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
            if (ownerBarrelFileLength <= 0L || fileLength <= 0L || termCount <= 0 || arenaLength <= 0) {
                throw new IllegalArgumentException("Local lexicon descriptor contains invalid sizes.");
            }
            ResidentPersistentFormat.validateCrc32c("ownerBarrelChecksumCrc32c", ownerBarrelChecksumCrc32c);
            ResidentPersistentFormat.validateCrc32c("checksumCrc32c", checksumCrc32c);
            fieldIds = Objects.requireNonNull(fieldIds, "fieldIds").clone();
            analyzerTable = Objects.requireNonNull(analyzerTable, "analyzerTable").clone();
            analyzerOrdinals = Objects.requireNonNull(analyzerOrdinals, "analyzerOrdinals").clone();
            hashHighs = Objects.requireNonNull(hashHighs, "hashHighs").clone();
            hashLows = Objects.requireNonNull(hashLows, "hashLows").clone();
            byteOffsets = Objects.requireNonNull(byteOffsets, "byteOffsets").clone();
            byteLengths = Objects.requireNonNull(byteLengths, "byteLengths").clone();
            postingCounts = Objects.requireNonNull(postingCounts, "postingCounts").clone();
            if (fieldIds.length != termCount || analyzerOrdinals.length != termCount
                    || hashHighs.length != termCount || hashLows.length != termCount
                    || byteOffsets.length != termCount || byteLengths.length != termCount
                    || postingCounts.length != termCount) {
                throw new IllegalArgumentException("Local lexicon descriptor array lengths do not match.");
            }
            validateAnalyzerTable(analyzerTable, termCount);
            validateAnalyzerOrdinals(analyzerOrdinals, analyzerTable.length);
        }

        int fieldIdAt(final int index) {
            checkIndex(index);
            return this.fieldIds[index];
        }

        AnalyzerId analyzerIdAt(final int index) {
            checkIndex(index);
            return this.analyzerTable[this.analyzerOrdinals[index]];
        }

        int analyzerOrdinalAt(final int index) {
            checkIndex(index);
            return this.analyzerOrdinals[index];
        }

        int analyzerOrdinalOf(final AnalyzerId analyzerId) {
            Objects.requireNonNull(analyzerId, "analyzerId");
            for (int index = 0; index < this.analyzerTable.length; index++) {
                if (this.analyzerTable[index].equals(analyzerId)) {
                    return index;
                }
            }
            return -1;
        }

        long hashHighAt(final int index) {
            checkIndex(index);
            return this.hashHighs[index];
        }

        long hashLowAt(final int index) {
            checkIndex(index);
            return this.hashLows[index];
        }

        int byteOffsetAt(final int index) {
            checkIndex(index);
            return this.byteOffsets[index];
        }

        int byteLengthAt(final int index) {
            checkIndex(index);
            return this.byteLengths[index];
        }

        int postingCountAt(final int index) {
            checkIndex(index);
            return this.postingCounts[index];
        }

        @SuppressWarnings("PMD.UseTryWithResources")
        FileChannel openValidatedChannel() throws IOException {
            final FileChannel channel = FileChannel.open(this.file, StandardOpenOption.READ);
            boolean validated = false;
            try {
                if (channel.size() != this.fileLength) {
                    throw corrupt("Persistent local lexicon file length changed after validation.");
                }
                if (validateFooterAndChecksum(channel, this.fileLength - ResidentPersistentFormat.FOOTER_LENGTH_BYTES)
                        != this.checksumCrc32c) {
                    throw corrupt("Persistent local lexicon checksum changed after validation.");
                }
                validated = true;
                return channel;
            } finally {
                if (!validated) {
                    channel.close();
                }
            }
        }

        private void checkIndex(final int index) {
            if (index < 0 || index >= this.termCount) {
                throw new IndexOutOfBoundsException("Local lexicon term index is outside the descriptor range: " + index);
            }
        }

        public AnalyzerId[] analyzerTable() {
            return this.analyzerTable.clone();
        }

        public int[] analyzerOrdinals() {
            return this.analyzerOrdinals.clone();
        }

        private static void validateAnalyzerTable(final AnalyzerId[] analyzerTable, final int termCount) {
            if (termCount > 0 && analyzerTable.length == 0) {
                throw new IllegalArgumentException("Local lexicon descriptor requires an analyzer table.");
            }
            for (int index = 0; index < analyzerTable.length; index++) {
                Objects.requireNonNull(analyzerTable[index], "analyzerTable[" + index + "]");
                for (int previous = 0; previous < index; previous++) {
                    if (analyzerTable[previous].equals(analyzerTable[index])) {
                        throw new IllegalArgumentException(
                                "Local lexicon descriptor analyzer table contains duplicates.");
                    }
                }
            }
        }

        private static void validateAnalyzerOrdinals(final int[] analyzerOrdinals, final int analyzerCount) {
            for (final int analyzerOrdinal : analyzerOrdinals) {
                if (analyzerOrdinal < 0 || analyzerOrdinal >= analyzerCount) {
                    throw new IllegalArgumentException(
                            "Local lexicon descriptor analyzer ordinal is outside the analyzer table.");
                }
            }
        }
    }

}
