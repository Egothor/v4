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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyLookupIndex;

/**
 * Reads and validates persistent manifests from canonical or temporary publication paths.
 * <p>
 * Validation includes header/footer checks, region table parsing, entry consistency and checksum checks
 * before returning immutable manifest descriptors for reopen or publication decisions.
 * </p>
 */
final class ResidentPersistentManifestReader {

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPersistentManifestReader() {
    }

    static ResidentPersistentManifestFile read(final Path file, final Path storageRoot) throws IOException {
        return read(file, storageRoot, ResidentPersistentResourceBounds.unboundedInternal());
    }

    static ResidentPersistentManifestFile read(
            final Path file,
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(bounds, "bounds");
        final ResidentPersistentManifestFileName fileName =
                ResidentPersistentFormat.parseManifestFileName(file.getFileName().toString());
        return readValidated(file, fileName.manifestGeneration(), storageRoot, true, bounds);
    }

    static ResidentPersistentManifestFile readTemporary(
            final Path file,
            final long expectedGeneration,
            final Path storageRoot) throws IOException {
        return readTemporary(
                file,
                expectedGeneration,
                storageRoot,
                ResidentPersistentResourceBounds.unboundedInternal());
    }

    static ResidentPersistentManifestFile readTemporary(
            final Path file,
            final long expectedGeneration,
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(bounds, "bounds");
        return readValidated(file, expectedGeneration, storageRoot, true, bounds);
    }

    static ResidentPersistentManifestFile readManifestOnly(
            final Path file,
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(bounds, "bounds");
        final ResidentPersistentManifestFileName fileName =
                ResidentPersistentFormat.parseManifestFileName(file.getFileName().toString());
        return readValidated(file, fileName.manifestGeneration(), storageRoot, false, bounds);
    }

    private static ResidentPersistentManifestFile readValidated(
            final Path file,
            final long expectedGeneration,
            final Path storageRoot,
            final boolean validateReferences,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        try {
            final long actualFileLength = Files.size(file);
            bounds.validateManifestBytes(actualFileLength);
            try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
                final Header header = readHeader(channel, actualFileLength, bounds);
                if (header.manifestGeneration != expectedGeneration) {
                    throw corrupt("Manifest file name does not match header generation.");
                }
                validateFooterAndChecksum(channel, header.fileLength, header.footerOffset());
                final List<ResidentPersistentManifestEntry> entries = readEntries(channel, header);
                final ResidentPersistentManifestCompatibility compatibility = readCompatibility(channel, header, bounds);
                final ResidentPersistentManifest manifest = new ResidentPersistentManifest(
                        header.manifestGeneration,
                        header.baseGeneration,
                        header.nextBarrelId,
                        entries,
                        compatibility);
                if (validateReferences) {
                    validateReferencedFiles(storageRoot, manifest, bounds);
                }
                return new ResidentPersistentManifestFile(manifest, actualFileLength, ResidentPersistentIo.crc32c(file));
            }
        } catch (final IllegalArgumentException | ArithmeticException exception) {
            throw new CorruptBarrelException("Persistent manifest validation failed.", exception);
        }
    }

    private static Header readHeader(
            final FileChannel channel,
            final long actualFileLength,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        if (actualFileLength < ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES
                + ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
            throw corrupt("Persistent manifest file is truncated before the required header and footer.");
        }
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(
                ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES);
        ResidentPersistentIo.readFully(channel, buffer, 0L);
        if (buffer.getInt(0) != ResidentPersistentFormat.MANIFEST_MAGIC) {
            throw corrupt("Persistent manifest file has an invalid magic value.");
        }
        final int minorVersion = buffer.getInt(8);
        ResidentPersistentFormat.validateManifestVersion(buffer.getInt(4), minorVersion);
        ResidentPersistentFormat.validateByteOrderMarker(buffer.getInt(12));
        if (buffer.getInt(16) != ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES) {
            throw corrupt("Persistent manifest header length is invalid.");
        }
        if (buffer.getInt(20) != ResidentPersistentManifestWriter.MANIFEST_FLAGS) {
            throw corrupt("Persistent manifest flags are not supported.");
        }
        ResidentPersistentFormat.validateChecksumKind(buffer.getInt(24));
        final ResidentPersistentLayoutMode layoutMode = ResidentPersistentFormat.validateLayoutMode(buffer.getInt(28));
        if (layoutMode != ResidentPersistentLayoutMode.G5_PRIMARY_PAGE_LANE) {
            throw corrupt("Persistent manifest layout mode is not supported by the current G5 format.");
        }
        final long fileLength = buffer.getLong(32);
        if (fileLength != actualFileLength) {
            throw corrupt("Persistent manifest file length does not match the header.");
        }
        final long manifestGeneration = ResidentPersistentFormat.validateNonNegativeId(
                "manifestGeneration",
                buffer.getLong(40));
        final long baseGeneration = buffer.getLong(48);
        if (baseGeneration < ResidentPersistentManifest.NO_BASE_GENERATION
                || (baseGeneration != ResidentPersistentManifest.NO_BASE_GENERATION
                && baseGeneration >= manifestGeneration)) {
            throw corrupt("Persistent manifest base generation is invalid.");
        }
        final long nextBarrelId = ResidentPersistentFormat.validateNonNegativeId("nextBarrelId", buffer.getLong(56));
        final int entryCount = validateNonNegativeInt("entryCount", buffer.getInt(64));
        final int entryRecordBytes = buffer.getInt(68);
        if (entryRecordBytes != ResidentPersistentManifestWriter.MANIFEST_ENTRY_RECORD_BYTES
                && entryRecordBytes != ResidentPersistentManifestWriter.MANIFEST_DOCUMENT_KEY_ENTRY_RECORD_BYTES
                && entryRecordBytes != ResidentPersistentManifestWriter.MANIFEST_V2_ENTRY_RECORD_BYTES
                && entryRecordBytes != ResidentPersistentManifestWriter.MANIFEST_POSITIONS_ENTRY_RECORD_BYTES
                && entryRecordBytes != ResidentPersistentManifestWriter.MANIFEST_SKIP_DIRECTORY_ENTRY_RECORD_BYTES
                && entryRecordBytes != ResidentPersistentManifestWriter.MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES) {
            throw corrupt("Persistent manifest entry record width is not supported.");
        }
        if (entryRecordBytes == ResidentPersistentManifestWriter.MANIFEST_ENTRY_RECORD_BYTES
                && minorVersion < ResidentPersistentManifestWriter.MANIFEST_MANDATORY_LOCAL_LEXICON_MINOR_VERSION) {
            throw corrupt("Persistent manifest entry record width requires mandatory local lexicon manifest version.");
        }
        if (entryRecordBytes == ResidentPersistentManifestWriter.MANIFEST_POSITIONS_ENTRY_RECORD_BYTES
                && minorVersion < ResidentPersistentManifestWriter.MANIFEST_POSITIONS_MINOR_VERSION) {
            throw corrupt("Persistent manifest entry record width requires positions artifact manifest version.");
        }
        if (entryRecordBytes == ResidentPersistentManifestWriter.MANIFEST_SKIP_DIRECTORY_ENTRY_RECORD_BYTES
                && minorVersion < ResidentPersistentManifestWriter.MANIFEST_SKIP_DIRECTORY_MINOR_VERSION) {
            throw corrupt("Persistent manifest entry record width requires skip-directory manifest version.");
        }
        if (entryRecordBytes == ResidentPersistentManifestWriter.MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES
                && minorVersion < ResidentPersistentManifestWriter.MANIFEST_STATIC_ATTRIBUTES_MINOR_VERSION) {
            throw corrupt("Persistent manifest entry record width requires static-attributes manifest version.");
        }
        bounds.validateActiveBarrelCount(entryCount);
        if (buffer.getInt(72) != ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID) {
            throw corrupt("Persistent manifest codec format id is not supported.");
        }
        if (buffer.getInt(76) != ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID) {
            throw corrupt("Persistent manifest layout format id is not supported.");
        }
        final long entriesOffset = ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES;
        final long entriesLength = Math.multiplyExact(
                (long) entryCount,
                (long) entryRecordBytes);
        final long compatibilityOffset;
        final int compatibilityLength;
        if (minorVersion >= ResidentPersistentManifestWriter.MANIFEST_COMPATIBILITY_MINOR_VERSION) {
            final long encodedCompatibilityOffset = buffer.getLong(80);
            final int encodedCompatibilityLength = validateNonNegativeInt("compatibilityLength", buffer.getInt(88));
            final int compatibilityRecordBytes = buffer.getInt(92);
            final int compatibilityVersion = buffer.getInt(96);
            final int compatibilityFlags = buffer.getInt(100);
            if (encodedCompatibilityLength == 0) {
                if (encodedCompatibilityOffset != 0L
                        || compatibilityRecordBytes != 0
                        || compatibilityVersion != 0
                        || compatibilityFlags != 0) {
                    throw corrupt("Persistent manifest absent compatibility metadata header is invalid.");
                }
                compatibilityOffset = Math.addExact(entriesOffset, entriesLength);
                compatibilityLength = 0;
            } else {
                compatibilityOffset = encodedCompatibilityOffset;
                compatibilityLength = encodedCompatibilityLength;
                if (compatibilityLength != ResidentPersistentManifestCompatibility.RECORD_BYTES
                        || compatibilityRecordBytes != ResidentPersistentManifestCompatibility.RECORD_BYTES
                        || compatibilityVersion != ResidentPersistentManifestCompatibility.VERSION
                        || compatibilityFlags != ResidentPersistentManifestCompatibility.FLAGS) {
                    throw corrupt("Persistent manifest compatibility metadata header is not supported.");
                }
                if (compatibilityOffset != Math.addExact(entriesOffset, entriesLength)) {
                    throw corrupt("Persistent manifest compatibility metadata offset is invalid.");
                }
            }
            validateReservedZero(buffer, 104, ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES);
        } else {
            compatibilityOffset = Math.addExact(entriesOffset, entriesLength);
            compatibilityLength = 0;
            validateReservedZero(buffer, 80, ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES);
        }
        bounds.validateCompatibilityMetadataBytes(compatibilityLength);
        return new Header(
                fileLength,
                manifestGeneration,
                baseGeneration,
                nextBarrelId,
                entryCount,
                entryRecordBytes,
                minorVersion,
                compatibilityOffset,
                compatibilityLength);
    }

    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    private static List<ResidentPersistentManifestEntry> readEntries(
            final FileChannel channel,
            final Header header) throws IOException {
        final long entriesLength = Math.multiplyExact(
                (long) header.entryCount,
                (long) header.entryRecordBytes);
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(checkedIntLength(entriesLength));
        ResidentPersistentIo.readFully(channel, buffer, ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES);
        final ArrayList<ResidentPersistentManifestEntry> entries = new ArrayList<>(header.entryCount);
        final boolean includeDocumentKeyIndex =
                header.entryRecordBytes == ResidentPersistentManifestWriter.MANIFEST_ENTRY_RECORD_BYTES
                        || header.entryRecordBytes
                        == ResidentPersistentManifestWriter.MANIFEST_DOCUMENT_KEY_ENTRY_RECORD_BYTES
                        || header.entryRecordBytes
                        == ResidentPersistentManifestWriter.MANIFEST_POSITIONS_ENTRY_RECORD_BYTES
                        || header.entryRecordBytes
                        == ResidentPersistentManifestWriter.MANIFEST_SKIP_DIRECTORY_ENTRY_RECORD_BYTES
                        || header.entryRecordBytes
                        == ResidentPersistentManifestWriter.MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES;
        final boolean includeLocalLexicon =
                header.entryRecordBytes == ResidentPersistentManifestWriter.MANIFEST_ENTRY_RECORD_BYTES
                        || header.entryRecordBytes
                        == ResidentPersistentManifestWriter.MANIFEST_POSITIONS_ENTRY_RECORD_BYTES
                        || header.entryRecordBytes
                        == ResidentPersistentManifestWriter.MANIFEST_SKIP_DIRECTORY_ENTRY_RECORD_BYTES
                        || header.entryRecordBytes
                        == ResidentPersistentManifestWriter.MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES;
        final boolean includePositions =
                header.entryRecordBytes == ResidentPersistentManifestWriter.MANIFEST_POSITIONS_ENTRY_RECORD_BYTES
                        || header.entryRecordBytes
                        == ResidentPersistentManifestWriter.MANIFEST_SKIP_DIRECTORY_ENTRY_RECORD_BYTES
                        || header.entryRecordBytes
                        == ResidentPersistentManifestWriter.MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES;
        final boolean includeSkipDirectories =
                header.entryRecordBytes == ResidentPersistentManifestWriter.MANIFEST_SKIP_DIRECTORY_ENTRY_RECORD_BYTES
                        || header.entryRecordBytes
                        == ResidentPersistentManifestWriter.MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES;
        final boolean includeStaticAttributes =
                header.entryRecordBytes == ResidentPersistentManifestWriter.MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES;
        for (int index = 0; index < header.entryCount; index++) {
            final long barrelId = buffer.getLong();
            final long barrelGeneration = buffer.getLong();
            final int maxDoc = buffer.getInt();
            final int liveCount = buffer.getInt();
            final int deletedCount = buffer.getInt();
            final int reserved = buffer.getInt();
            if (reserved != 0) {
                throw corrupt("Persistent manifest entry has non-zero reserved bits.");
            }
            final long barrelFileLength = buffer.getLong();
            final long barrelChecksum = buffer.getLong();
            final long liveDocsFileLength = buffer.getLong();
            final long liveDocsChecksum = buffer.getLong();
            final long documentKeyIndexFileLength;
            final long documentKeyIndexChecksum;
            if (includeDocumentKeyIndex) {
                documentKeyIndexFileLength = buffer.getLong();
                documentKeyIndexChecksum = buffer.getLong();
            } else {
                documentKeyIndexFileLength = 0L;
                documentKeyIndexChecksum = 0L;
            }
            final long localLexiconFileLength;
            final long localLexiconChecksum;
            final int localLexiconFormatId;
            final int localLexiconMode;
            final int localLexiconVersion;
            if (includeLocalLexicon) {
                localLexiconFileLength = buffer.getLong();
                localLexiconChecksum = buffer.getLong();
                localLexiconFormatId = buffer.getInt();
                localLexiconMode = buffer.getInt();
                localLexiconVersion = buffer.getInt();
                final int localLexiconReserved = buffer.getInt();
                if (localLexiconReserved != 0) {
                    throw corrupt("Persistent manifest local lexicon metadata has non-zero reserved bits.");
                }
            } else {
                localLexiconFileLength = 0L;
                localLexiconChecksum = 0L;
                localLexiconFormatId = 0;
                localLexiconMode = 0;
                localLexiconVersion = 0;
            }
            final long positionsFileLength;
            final long positionsChecksum;
            final int positionsFormatId;
            final int positionsLayoutId;
            final int positionsVersion;
            if (includePositions) {
                positionsFileLength = buffer.getLong();
                positionsChecksum = buffer.getLong();
                positionsFormatId = buffer.getInt();
                positionsLayoutId = buffer.getInt();
                positionsVersion = buffer.getInt();
                final int positionsReserved = buffer.getInt();
                if (positionsReserved != 0) {
                    throw corrupt("Persistent manifest positions metadata has non-zero reserved bits.");
                }
            } else {
                positionsFileLength = 0L;
                positionsChecksum = 0L;
                positionsFormatId = 0;
                positionsLayoutId = 0;
                positionsVersion = 0;
            }
            final SkipManifestMetadata skipManifestMetadata = includeSkipDirectories
                    ? readSkipManifestMetadata(buffer)
                    : SkipManifestMetadata.EMPTY;
            final ResidentBarrelStaticAttributes staticAttributes;
            if (includeStaticAttributes) {
                final int staticAttributesVersion = buffer.getInt();
                final int staticAttributesFlags = buffer.getInt();
                final long positionalTruncatedRecordCount = buffer.getLong();
                final long positionalTruncatedPositionValueCount = buffer.getLong();
                final long staticAttributesReserved = buffer.getLong();
                if (staticAttributesReserved != 0L) {
                    throw corrupt("Persistent manifest static attributes have non-zero reserved bits.");
                }
                staticAttributes = new ResidentBarrelStaticAttributes(
                        staticAttributesVersion,
                        staticAttributesFlags,
                        positionalTruncatedRecordCount,
                        positionalTruncatedPositionValueCount);
            } else {
                staticAttributes = ResidentBarrelStaticAttributes.absent();
            }
            final String barrelFileName = ResidentPersistentIo.getFixedFileName(buffer);
            final String liveDocsFileName = ResidentPersistentIo.getFixedFileName(buffer);
            final String documentKeyIndexFileName = includeDocumentKeyIndex
                    ? ResidentPersistentIo.getOptionalFixedFileName(buffer)
                    : null;
            final String localLexiconFileName = includeLocalLexicon
                    ? ResidentPersistentIo.getOptionalFixedFileName(buffer)
                    : null;
            final String positionsFileName = includePositions
                    ? ResidentPersistentIo.getOptionalFixedFileName(buffer)
                    : null;
            final ResidentPersistentSkipDirectoryFileReference[] skipDirectoryReferences = includeSkipDirectories
                    ? readSkipDirectoryReferences(
                            buffer,
                            barrelId,
                            barrelGeneration,
                            skipManifestMetadata)
                    : new ResidentPersistentSkipDirectoryFileReference[0];
            entries.add(new ResidentPersistentManifestEntry(
                    barrelId,
                    barrelGeneration,
                    maxDoc,
                    liveCount,
                    deletedCount,
                    barrelFileName,
                    liveDocsFileName,
                    barrelFileLength,
                    barrelChecksum,
                    liveDocsFileLength,
                    liveDocsChecksum,
                    documentKeyIndexFileName,
                    documentKeyIndexFileLength,
                    documentKeyIndexChecksum,
                    localLexiconFileName,
                    localLexiconFileLength,
                    localLexiconChecksum,
                    localLexiconFormatId,
                    localLexiconMode,
                    localLexiconVersion,
                    positionsFileName,
                    positionsFileLength,
                    positionsChecksum,
                    positionsFormatId,
                    positionsLayoutId,
                    positionsVersion,
                    skipDirectoryReferences,
                    staticAttributes));
        }
        return List.copyOf(entries);
    }

    private static SkipManifestMetadata readSkipManifestMetadata(final ByteBuffer buffer) {
        final long[] fileLengths = new long[org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT];
        final long[] checksums = new long[org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT];
        final long[] ownerLengths = new long[org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT];
        final long[] ownerChecksums =
                new long[org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT];
        final int[] formatIds = new int[org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT];
        final int[] layoutIds = new int[org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT];
        final int[] versions = new int[org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT];
        final int[] levelIndexes = new int[org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT];
        final int[] strides = new int[org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT];
        for (int index = 0; index < org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT; index++) {
            fileLengths[index] = buffer.getLong();
            checksums[index] = buffer.getLong();
            ownerLengths[index] = buffer.getLong();
            ownerChecksums[index] = buffer.getLong();
            formatIds[index] = buffer.getInt();
            layoutIds[index] = buffer.getInt();
            versions[index] = buffer.getInt();
            levelIndexes[index] = buffer.getInt();
            strides[index] = buffer.getInt();
            final int reserved = buffer.getInt();
            if (reserved != 0) {
                throw corrupt("Persistent manifest skip-directory metadata has non-zero reserved bits.");
            }
        }
        return new SkipManifestMetadata(
                fileLengths,
                checksums,
                ownerLengths,
                ownerChecksums,
                formatIds,
                layoutIds,
                versions,
                levelIndexes,
                strides);
    }

    private static ResidentPersistentSkipDirectoryFileReference[] readSkipDirectoryReferences(
            final ByteBuffer buffer,
            final long barrelId,
            final long barrelGeneration,
            final SkipManifestMetadata metadata) {
        final ArrayList<ResidentPersistentSkipDirectoryFileReference> references =
                new ArrayList<>(org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT);
        boolean seenAbsent = false;
        for (int index = 0; index < org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT; index++) {
            final String fileName = ResidentPersistentIo.getOptionalFixedFileName(buffer);
            if (fileName == null) {
                validateAbsentSkipMetadata(metadata, index);
                seenAbsent = true;
            } else {
                if (seenAbsent) {
                    throw corrupt("Persistent manifest skip-directory references must be contiguous from level zero.");
                }
                references.add(new ResidentPersistentSkipDirectoryFileReference(
                        fileName,
                        barrelId,
                        barrelGeneration,
                        metadata.levelIndexes[index],
                        metadata.strides[index],
                        metadata.fileLengths[index],
                        metadata.checksums[index],
                        metadata.formatIds[index],
                        metadata.layoutIds[index],
                        metadata.versions[index],
                        metadata.ownerLengths[index],
                        metadata.ownerChecksums[index]));
            }
        }
        return references.toArray(new ResidentPersistentSkipDirectoryFileReference[0]);
    }

    private static void validateAbsentSkipMetadata(final SkipManifestMetadata metadata, final int index) {
        if (metadata.fileLengths[index] != 0L
                || metadata.checksums[index] != 0L
                || metadata.ownerLengths[index] != 0L
                || metadata.ownerChecksums[index] != 0L
                || metadata.formatIds[index] != 0
                || metadata.layoutIds[index] != 0
                || metadata.versions[index] != 0
                || metadata.levelIndexes[index] != 0
                || metadata.strides[index] != 0) {
            throw corrupt("Persistent manifest absent skip-directory metadata is invalid.");
        }
    }

    private static ResidentPersistentManifestCompatibility readCompatibility(
            final FileChannel channel,
            final Header header,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        if (header.compatibilityLength == 0) {
            return ResidentPersistentManifestCompatibility.absent();
        }
        bounds.validateCompatibilityMetadataBytes(header.compatibilityLength);
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(header.compatibilityLength);
        ResidentPersistentIo.readFully(channel, buffer, header.compatibilityOffset);
        return ResidentPersistentManifestCompatibility.fromRecordBytes(buffer);
    }

    static void validateReferencedFiles(final Path storageRoot, final ResidentPersistentManifest manifest)
            throws IOException {
        validateReferencedFiles(storageRoot, manifest, ResidentPersistentResourceBounds.unboundedInternal());
    }

    static void validateReferencedFiles(
            final Path storageRoot,
            final ResidentPersistentManifest manifest,
            final ResidentPersistentResourceBounds bounds)
            throws IOException {
        bounds.validateActiveBarrelCount(manifest.entries().size());
        long totalResidentBytes = 0L;
        for (final ResidentPersistentManifestEntry entry : manifest.entries()) {
            final ResidentPersistentBarrelFileReference barrelReference = entry.barrelFileReference();
            final ResidentPersistentLiveDocsFileReference liveDocsReference =
                    entry.liveDocsFileReference(manifest.manifestGeneration());
            final Path barrelFile = storageRoot.resolve(barrelReference.fileName());
            final Path liveDocsFile = storageRoot.resolve(liveDocsReference.fileName());
            final Path documentKeyIndexFile = entry.hasDocumentKeyIndexFileReference()
                    ? storageRoot.resolve(entry.documentKeyIndexFileReference().fileName())
                    : null;
            final Path localLexiconFile = entry.hasMandatoryLocalLexiconFileReference()
                    ? storageRoot.resolve(entry.mandatoryLocalLexiconFileReference().fileName())
                    : null;
            final Path positionsFile = entry.hasPositionsFileReference()
                    ? storageRoot.resolve(entry.positionsFileReference().fileName())
                    : null;
            final ResidentPersistentSkipDirectoryFileReference[] skipReferences =
                    entry.skipDirectoryFileReferencesCopy();
            if (!Files.isRegularFile(barrelFile)) {
                throw corrupt("Persistent manifest references a missing barrel file.");
            }
            if (!Files.isRegularFile(liveDocsFile)) {
                throw corrupt("Persistent manifest references a missing liveDocs file.");
            }
            final long barrelFileLength = Files.size(barrelFile);
            final long liveDocsFileLength = Files.size(liveDocsFile);
            bounds.validateBarrelFileBytes(barrelFileLength);
            bounds.validateLiveDocsBytes(liveDocsFileLength);
            totalResidentBytes = Math.addExact(totalResidentBytes, barrelFileLength);
            totalResidentBytes = Math.addExact(totalResidentBytes, liveDocsFileLength);
            if (documentKeyIndexFile != null) {
                if (!Files.isRegularFile(documentKeyIndexFile)) {
                    throw corrupt("Persistent manifest references a missing document-key index file.");
                }
                final long documentKeyIndexFileLength = Files.size(documentKeyIndexFile);
                bounds.validateBarrelFileBytes(documentKeyIndexFileLength);
                totalResidentBytes = Math.addExact(totalResidentBytes, documentKeyIndexFileLength);
                if (documentKeyIndexFileLength != entry.documentKeyIndexFileLength()) {
                    throw corrupt("Persistent manifest document-key index file length does not match.");
                }
                if (ResidentPersistentIo.crc32c(documentKeyIndexFile) != entry.documentKeyIndexChecksumCrc32c()) {
                    throw corrupt("Persistent manifest document-key index checksum does not match.");
                }
            }
            if (positionsFile != null) {
                if (!Files.isRegularFile(positionsFile)) {
                    throw corrupt("Persistent manifest references a missing positions artifact file.");
                }
                final long positionsFileLength = Files.size(positionsFile);
                bounds.validatePositionsFileBytes(positionsFileLength);
                totalResidentBytes = Math.addExact(totalResidentBytes, positionsFileLength);
                if (positionsFileLength != entry.positionsFileLength()) {
                    throw corrupt("Persistent manifest positions artifact file length does not match.");
                }
            }
            if (localLexiconFile != null) {
                if (!Files.isRegularFile(localLexiconFile)) {
                    throw corrupt("Persistent manifest references a missing mandatory local lexicon file.");
                }
                final long localLexiconFileLength = Files.size(localLexiconFile);
                bounds.validateLocalLexiconFileBytes(localLexiconFileLength);
                totalResidentBytes = Math.addExact(totalResidentBytes, localLexiconFileLength);
                if (localLexiconFileLength != entry.localLexiconFileLength()) {
                    throw corrupt("Persistent manifest mandatory local lexicon file length does not match.");
                }
            }
            for (final ResidentPersistentSkipDirectoryFileReference reference : skipReferences) {
                final Path skipFile = storageRoot.resolve(reference.fileName());
                if (!Files.isRegularFile(skipFile)) {
                    throw corrupt("Persistent manifest references a missing skip-directory file.");
                }
                final long skipFileLength = Files.size(skipFile);
                bounds.validateBarrelFileBytes(skipFileLength);
                totalResidentBytes = Math.addExact(totalResidentBytes, skipFileLength);
                if (skipFileLength != reference.fileLength()) {
                    throw corrupt("Persistent manifest skip-directory file length does not match.");
                }
            }
            bounds.validateTotalResidentBytes(totalResidentBytes);
            if (barrelFileLength != barrelReference.fileLength()) {
                throw corrupt("Persistent manifest barrel file length does not match the referenced file.");
            }
            if (liveDocsFileLength != liveDocsReference.fileLength()) {
                throw corrupt("Persistent manifest liveDocs file length does not match the referenced file.");
            }
            if (ResidentPersistentIo.crc32c(barrelFile) != barrelReference.checksumCrc32c()) {
                throw corrupt("Persistent manifest barrel checksum does not match the referenced file.");
            }
            if (ResidentPersistentIo.crc32c(liveDocsFile) != liveDocsReference.checksumCrc32c()) {
                throw corrupt("Persistent manifest liveDocs checksum does not match the referenced file.");
            }
            final ResidentPersistentEncodedBarrel barrel =
                    ResidentPersistentBarrelReader.read(barrelFile, barrelReference, bounds);
            if (barrel.externalPositionsPresent() != entry.hasPositionsFileReference()) {
                throw corrupt("Persistent manifest positions artifact reference does not match the barrel layout.");
            }
            if (positionsFile != null) {
                ResidentPersistentPositionsArtifact.readStructuralReferenced(
                        positionsFile,
                        entry.positionsFileReference(),
                        barrel.fileReference(),
                        bounds);
            }
            ResidentPersistentSkipDirectoryArtifact.readStrictSet(
                    storageRoot,
                    skipReferences,
                    barrel.fileReference(),
                    barrel.postingIndex().termCount(),
                    bounds);
            final ResidentPersistentLiveDocsFile liveDocs =
                    ResidentPersistentLiveDocsReader.read(liveDocsFile, liveDocsReference, bounds);
            if (documentKeyIndexFile != null) {
                ResidentPersistentDocumentKeyIndexReader.read(
                        documentKeyIndexFile,
                        entry.documentKeyIndexFileReference(),
                        ResidentDocumentKeyLookupIndex.fromIdentity(
                                barrelReference.barrelId(),
                                barrelReference.barrelGeneration(),
                                barrel.postingIndex().identityIndex()),
                        bounds);
            }
            if (localLexiconFile != null) {
                ResidentPersistentLocalLexicon.readMandatory(
                        localLexiconFile,
                        entry.mandatoryLocalLexiconFileReference(),
                        barrelReference,
                        barrel.postingIndex(),
                        bounds);
            }
            if (barrel.barrelId() != entry.barrelId() || barrel.barrelGeneration() != entry.barrelGeneration()) {
                throw corrupt("Persistent manifest barrel identity does not match the referenced file.");
            }
            if (barrel.postingIndex().maxDoc() != entry.maxDoc()) {
                throw corrupt("Persistent manifest maxDoc does not match the referenced barrel.");
            }
            if (liveDocs.manifestGeneration() != manifest.manifestGeneration()
                    || liveDocs.barrelId() != entry.barrelId()) {
                throw corrupt("Persistent manifest liveDocs identity does not match the referenced file.");
            }
            if (liveDocs.liveDocs().maxDoc() != entry.maxDoc()
                    || liveDocs.liveDocs().liveCount() != entry.liveCount()
                    || liveDocs.liveDocs().deletedCount() != entry.deletedCount()) {
                throw corrupt("Persistent manifest liveDocs metadata does not match the referenced file.");
            }
        }
    }

    private static void validateFooterAndChecksum(
            final FileChannel channel,
            final long fileLength,
            final long footerOffset) throws IOException {
        final ByteBuffer footer = ResidentPersistentIo.littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        ResidentPersistentIo.readFully(channel, footer, footerOffset);
        if (footer.getInt(0) != ResidentPersistentManifestWriter.MANIFEST_FOOTER_MAGIC) {
            throw corrupt("Persistent manifest footer has an invalid magic value.");
        }
        ResidentPersistentFormat.validateChecksumKind(footer.getInt(4));
        final long coverageStart = footer.getLong(8);
        final long coverageLength = footer.getLong(16);
        final long expectedChecksum = ResidentPersistentFormat.validateCrc32c("manifestChecksumCrc32c",
                footer.getLong(24));
        if (coverageStart != 0L || coverageLength != footerOffset
                || footerOffset != fileLength - ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
            throw corrupt("Persistent manifest footer checksum coverage is invalid.");
        }
        final long actualChecksum = ResidentPersistentIo.crc32c(channel, coverageStart, coverageLength);
        if (actualChecksum != expectedChecksum) {
            throw corrupt("Persistent manifest CRC32C checksum does not match.");
        }
    }

    private static int validateNonNegativeInt(final String name, final int value) {
        if (value < 0) {
            throw corrupt(name + " must be non-negative: " + value);
        }
        return value;
    }

    private static int checkedIntLength(final long length) {
        if (length < 0L || length > Integer.MAX_VALUE) {
            throw corrupt("Persistent manifest entry region length is outside the supported heap range.");
        }
        return (int) length;
    }

    private static void validateReservedZero(final ByteBuffer buffer, final int start, final int end) {
        for (int index = start; index < end; index++) {
            if (buffer.get(index) != 0) {
                throw corrupt("Persistent manifest header has non-zero reserved bytes.");
            }
        }
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }

    /**
     * Parsed manifest header used to validate and validate offsets for reopen.
     *
     * @param fileLength total manifest file length
     * @param manifestGeneration manifest generation value
     * @param baseGeneration generation of immediate predecessor
     * @param nextBarrelId next barrel id to allocate
     * @param entryCount manifest entry count
     * @param minorVersion compatibility minor version
     * @param compatibilityOffset offset of compatibility block
     * @param compatibilityLength compatibility block byte length
     */
    private record Header(
            long fileLength,
            long manifestGeneration,
            long baseGeneration,
            long nextBarrelId,
            int entryCount,
            int entryRecordBytes,
            int minorVersion,
            long compatibilityOffset,
            int compatibilityLength) {

        long footerOffset() {
            return Math.addExact(
                    this.compatibilityOffset,
                    this.compatibilityLength);
        }
    }

    private record SkipManifestMetadata(
            long[] fileLengths,
            long[] checksums,
            long[] ownerLengths,
            long[] ownerChecksums,
            int[] formatIds,
            int[] layoutIds,
            int[] versions,
            int[] levelIndexes,
            int[] strides) {

        private static final SkipManifestMetadata EMPTY = new SkipManifestMetadata(
                new long[0],
                new long[0],
                new long[0],
                new long[0],
                new int[0],
                new int[0],
                new int[0],
                new int[0],
                new int[0]);
    }
}
