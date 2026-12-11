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
import java.util.List;

/**
 * Encodes and writes validated manifest payloads to durable storage.
 * <p>
 * Writers emit fixed-width headers, region tables, entry payloads, and trailing checksums. Companion
 * readers validate the generated structure before it is ever promoted into active state.
 * </p>
 */
final class ResidentPersistentManifestWriter {

    static final int MANIFEST_FLAGS = 0;
    static final int MANIFEST_FOOTER_MAGIC = 0x474D4654;
    static final int MANIFEST_V2_ENTRY_RECORD_BYTES = 192;
    static final int MANIFEST_DOCUMENT_KEY_ENTRY_RECORD_BYTES = 272;
    static final int MANIFEST_ENTRY_RECORD_BYTES = 368;
    static final int MANIFEST_POSITIONS_ENTRY_RECORD_BYTES = 464;
    static final int MANIFEST_SKIP_DIRECTORY_ENTRY_RECORD_BYTES = 824;
    static final int MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES = 856;
    static final int MANIFEST_COMPATIBILITY_MINOR_VERSION = 2;
    static final int MANIFEST_DOCUMENT_KEY_INDEX_MINOR_VERSION = 3;
    static final int MANIFEST_MANDATORY_LOCAL_LEXICON_MINOR_VERSION = 4;
    static final int MANIFEST_POSITIONS_MINOR_VERSION = 5;
    static final int MANIFEST_SKIP_DIRECTORY_MINOR_VERSION = 6;
    static final int MANIFEST_STATIC_ATTRIBUTES_MINOR_VERSION = 7;

    private static final int HEADER_MAGIC_OFFSET = 0;
    private static final int HEADER_MAJOR_VERSION_OFFSET = 4;
    private static final int HEADER_MINOR_VERSION_OFFSET = 8;
    private static final int HEADER_BYTE_ORDER_OFFSET = 12;
    private static final int HEADER_LENGTH_OFFSET = 16;
    private static final int HEADER_FLAGS_OFFSET = 20;
    private static final int HEADER_CHECKSUM_KIND_OFFSET = 24;
    private static final int HEADER_LAYOUT_MODE_OFFSET = 28;
    private static final int HEADER_FILE_LENGTH_OFFSET = 32;
    private static final int HEADER_MANIFEST_GENERATION_OFFSET = 40;
    private static final int HEADER_BASE_GENERATION_OFFSET = 48;
    private static final int HEADER_NEXT_BARREL_ID_OFFSET = 56;
    private static final int HEADER_ENTRY_COUNT_OFFSET = 64;
    private static final int HEADER_ENTRY_BYTES_OFFSET = 68;
    private static final int HEADER_CODEC_FORMAT_OFFSET = 72;
    private static final int HEADER_LAYOUT_FORMAT_OFFSET = 76;
    private static final int HEADER_COMPATIBILITY_OFFSET_OFFSET = 80;
    private static final int HEADER_COMPATIBILITY_LENGTH_OFFSET = 88;
    private static final int HEADER_COMPATIBILITY_RECORD_BYTES_OFFSET = 92;
    private static final int HEADER_COMPATIBILITY_VERSION_OFFSET = 96;
    private static final int HEADER_COMPATIBILITY_FLAGS_OFFSET = 100;

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPersistentManifestWriter() {
    }

    static Path write(
            final Path directory,
            final ResidentPersistentManifest manifest,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        return write(directory, manifest, policy, ResidentPersistentPublicationFaultHook.NO_OP);
    }

    static Path write(
            final Path directory,
            final ResidentPersistentManifest manifest,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        Files.createDirectories(directory);
        final Path target = directory.resolve(ResidentPersistentFormat.manifestFileName(manifest.manifestGeneration()));
        final Path temporary = directory.resolve(target.getFileName().toString() + ".tmp");
        boolean moved = false;
        try {
            writeToFile(temporary, manifest, policy);
            ResidentPersistentManifestReader.readTemporary(temporary, manifest.manifestGeneration(), directory);
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.AFTER_MANIFEST_TEMP_WRITE_BEFORE_FINAL_MOVE,
                    temporary,
                    target,
                    manifest.manifestGeneration());
            ResidentPersistentIo.atomicMove(temporary, target, policy);
            moved = true;
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.AFTER_MANIFEST_FINAL_MOVE_BEFORE_CURRENT_TEMP_WRITE,
                    target,
                    null,
                    manifest.manifestGeneration());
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
            final ResidentPersistentManifest manifest,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        final byte[] entries = entryBytes(manifest.entries());
        final byte[] compatibility = manifest.compatibility().toRecordBytes();
        final long compatibilityOffset = Math.addExact(
                ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES,
                entries.length);
        final long footerOffset = Math.addExact(compatibilityOffset, compatibility.length);
        final long fileLength = Math.addExact(footerOffset, ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        final byte[] header = headerBytes(
                manifest,
                fileLength,
                compatibilityOffset,
                compatibility.length,
                manifestEntryRecordBytes(manifest.entries()));
        final long checksum = ResidentPersistentIo.crc32c(header, entries, compatibility);
        final byte[] footer = footerBytes(footerOffset, checksum);
        try (FileChannel channel = FileChannel.open(
                target,
                StandardOpenOption.WRITE,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ResidentPersistentIo.writeFully(channel, header);
            ResidentPersistentIo.writeFully(channel, entries);
            ResidentPersistentIo.writeFully(channel, compatibility);
            ResidentPersistentIo.writeFully(channel, footer);
            ResidentPersistentIo.forceFile(channel, policy);
        }
    }

    static long estimatedFileLength(
            final int entryCount,
            final ResidentPersistentManifestCompatibility compatibility) {
        return estimatedFileLength(entryCount, compatibility, true);
    }

    static long estimatedFileLength(
            final int entryCount,
            final ResidentPersistentManifestCompatibility compatibility,
            final boolean hasMandatoryLocalLexicon) {
        return estimatedFileLength(entryCount, compatibility, hasMandatoryLocalLexicon, false);
    }

    static long estimatedFileLength(
            final int entryCount,
            final ResidentPersistentManifestCompatibility compatibility,
            final boolean hasMandatoryLocalLexicon,
            final boolean hasPositionsArtifactReference) {
        return estimatedFileLength(
                entryCount,
                compatibility,
                hasMandatoryLocalLexicon,
                hasPositionsArtifactReference,
                false);
    }

    static long estimatedFileLength(
            final int entryCount,
            final ResidentPersistentManifestCompatibility compatibility,
            final boolean hasMandatoryLocalLexicon,
            final boolean hasPositionsArtifactReference,
            final boolean hasSkipDirectoryReference) {
        return estimatedFileLength(
                entryCount,
                compatibility,
                hasMandatoryLocalLexicon,
                hasPositionsArtifactReference,
                hasSkipDirectoryReference,
                false);
    }

    static long estimatedFileLength(
            final int entryCount,
            final ResidentPersistentManifestCompatibility compatibility,
            final boolean hasMandatoryLocalLexicon,
            final boolean hasPositionsArtifactReference,
            final boolean hasSkipDirectoryReference,
            final boolean hasStaticAttributes) {
        if (entryCount < 0) {
            throw new IllegalArgumentException("entryCount must be non-negative: " + entryCount);
        }
        final int entryRecordBytes = hasStaticAttributes
                ? MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES
                : hasSkipDirectoryReference
                ? MANIFEST_SKIP_DIRECTORY_ENTRY_RECORD_BYTES
                : hasPositionsArtifactReference
                ? MANIFEST_POSITIONS_ENTRY_RECORD_BYTES
                : hasMandatoryLocalLexicon
                ? MANIFEST_ENTRY_RECORD_BYTES
                : MANIFEST_DOCUMENT_KEY_ENTRY_RECORD_BYTES;
        final long entriesLength = Math.multiplyExact((long) entryRecordBytes, (long) entryCount);
        final long compatibilityLength = compatibility.present()
                ? (long) ResidentPersistentManifestCompatibility.RECORD_BYTES
                : 0L;
        return Math.addExact(
                Math.addExact(
                        Math.addExact(
                                (long) ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES,
                                entriesLength),
                        compatibilityLength),
                (long) ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
    }

    private static byte[] headerBytes(
            final ResidentPersistentManifest manifest,
            final long fileLength,
            final long compatibilityOffset,
            final int compatibilityLength,
            final int entryRecordBytes) {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(
                ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES);
        final int minorVersion = manifestHasStaticAttributes(manifest.entries())
                ? MANIFEST_STATIC_ATTRIBUTES_MINOR_VERSION
                : manifestHasSkipDirectoryReference(manifest.entries())
                ? MANIFEST_SKIP_DIRECTORY_MINOR_VERSION
                : manifestHasPositionsArtifactReference(manifest.entries())
                ? MANIFEST_POSITIONS_MINOR_VERSION
                : manifestHasMandatoryLocalLexicon(manifest.entries())
                ? MANIFEST_MANDATORY_LOCAL_LEXICON_MINOR_VERSION
                : manifest.compatibility().present()
                        ? MANIFEST_DOCUMENT_KEY_INDEX_MINOR_VERSION
                        : 1;
        buffer.putInt(HEADER_MAGIC_OFFSET, ResidentPersistentFormat.MANIFEST_MAGIC);
        buffer.putInt(HEADER_MAJOR_VERSION_OFFSET, ResidentPersistentFormat.MAJOR_VERSION);
        buffer.putInt(HEADER_MINOR_VERSION_OFFSET, minorVersion);
        buffer.putInt(HEADER_BYTE_ORDER_OFFSET, ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        buffer.putInt(HEADER_LENGTH_OFFSET, ResidentPersistentFormat.MANIFEST_HEADER_LENGTH_BYTES);
        buffer.putInt(HEADER_FLAGS_OFFSET, MANIFEST_FLAGS);
        buffer.putInt(HEADER_CHECKSUM_KIND_OFFSET, ResidentPersistentChecksumKind.CRC32C.code());
        buffer.putInt(HEADER_LAYOUT_MODE_OFFSET, ResidentPersistentLayoutMode.G5_PRIMARY_PAGE_LANE.code());
        buffer.putLong(HEADER_FILE_LENGTH_OFFSET, fileLength);
        buffer.putLong(HEADER_MANIFEST_GENERATION_OFFSET, manifest.manifestGeneration());
        buffer.putLong(HEADER_BASE_GENERATION_OFFSET, manifest.baseGeneration());
        buffer.putLong(HEADER_NEXT_BARREL_ID_OFFSET, manifest.nextBarrelId());
        buffer.putInt(HEADER_ENTRY_COUNT_OFFSET, manifest.entries().size());
        buffer.putInt(HEADER_ENTRY_BYTES_OFFSET, entryRecordBytes);
        buffer.putInt(HEADER_CODEC_FORMAT_OFFSET, ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID);
        buffer.putInt(HEADER_LAYOUT_FORMAT_OFFSET, ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID);
        if (manifest.compatibility().present()) {
            buffer.putLong(HEADER_COMPATIBILITY_OFFSET_OFFSET, compatibilityOffset);
            buffer.putInt(HEADER_COMPATIBILITY_LENGTH_OFFSET, compatibilityLength);
            buffer.putInt(HEADER_COMPATIBILITY_RECORD_BYTES_OFFSET,
                    ResidentPersistentManifestCompatibility.RECORD_BYTES);
            buffer.putInt(HEADER_COMPATIBILITY_VERSION_OFFSET, ResidentPersistentManifestCompatibility.VERSION);
            buffer.putInt(HEADER_COMPATIBILITY_FLAGS_OFFSET, ResidentPersistentManifestCompatibility.FLAGS);
        }
        return buffer.array();
    }

    private static byte[] entryBytes(final List<ResidentPersistentManifestEntry> entries) {
        final int entryRecordBytes = manifestEntryRecordBytes(entries);
        final boolean includeLocalLexicon = entryRecordBytes == MANIFEST_ENTRY_RECORD_BYTES
                || entryRecordBytes == MANIFEST_POSITIONS_ENTRY_RECORD_BYTES
                || entryRecordBytes == MANIFEST_SKIP_DIRECTORY_ENTRY_RECORD_BYTES
                || entryRecordBytes == MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES;
        final boolean includeSkipDirectories = entryRecordBytes == MANIFEST_SKIP_DIRECTORY_ENTRY_RECORD_BYTES
                || entryRecordBytes == MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES;
        final boolean includeStaticAttributes = entryRecordBytes == MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES;
        final boolean includePositions = entryRecordBytes == MANIFEST_POSITIONS_ENTRY_RECORD_BYTES
                || includeSkipDirectories;
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(entryRecordBytes * entries.size());
        for (final ResidentPersistentManifestEntry entry : entries) {
            buffer.putLong(entry.barrelId());
            buffer.putLong(entry.barrelGeneration());
            buffer.putInt(entry.maxDoc());
            buffer.putInt(entry.liveCount());
            buffer.putInt(entry.deletedCount());
            buffer.putInt(0);
            buffer.putLong(entry.barrelFileLength());
            buffer.putLong(entry.barrelChecksumCrc32c());
            buffer.putLong(entry.liveDocsFileLength());
            buffer.putLong(entry.liveDocsChecksumCrc32c());
            buffer.putLong(entry.documentKeyIndexFileLength());
            buffer.putLong(entry.documentKeyIndexChecksumCrc32c());
            if (includeLocalLexicon) {
                buffer.putLong(entry.localLexiconFileLength());
                buffer.putLong(entry.localLexiconChecksumCrc32c());
                buffer.putInt(entry.localLexiconFormatId());
                buffer.putInt(entry.localLexiconMode());
                buffer.putInt(entry.localLexiconVersion());
                buffer.putInt(0);
            }
            if (includePositions) {
                buffer.putLong(entry.positionsFileLength());
                buffer.putLong(entry.positionsChecksumCrc32c());
                buffer.putInt(entry.positionsFormatId());
                buffer.putInt(entry.positionsLayoutId());
                buffer.putInt(entry.positionsVersion());
                buffer.putInt(0);
            }
            if (includeSkipDirectories) {
                putSkipDirectoryMetadata(buffer, entry);
            }
            if (includeStaticAttributes) {
                final ResidentBarrelStaticAttributes attributes = entry.staticAttributes();
                buffer.putInt(attributes.version());
                buffer.putInt(attributes.flags());
                buffer.putLong(attributes.positionalTruncatedRecordCount());
                buffer.putLong(attributes.positionalTruncatedPositionValueCount());
                buffer.putLong(0L);
            }
            ResidentPersistentIo.putFixedFileName(buffer, entry.barrelFileName());
            ResidentPersistentIo.putFixedFileName(buffer, entry.liveDocsFileName());
            ResidentPersistentIo.putOptionalFixedFileName(buffer, entry.documentKeyIndexFileName());
            if (includeLocalLexicon) {
                ResidentPersistentIo.putOptionalFixedFileName(buffer, entry.localLexiconFileName());
            }
            if (includePositions) {
                ResidentPersistentIo.putOptionalFixedFileName(buffer, entry.positionsFileName());
            }
            if (includeSkipDirectories) {
                putSkipDirectoryFileNames(buffer, entry);
            }
        }
        return buffer.array();
    }

    private static int manifestEntryRecordBytes(final List<ResidentPersistentManifestEntry> entries) {
        return manifestHasStaticAttributes(entries)
                ? MANIFEST_STATIC_ATTRIBUTES_ENTRY_RECORD_BYTES
                : manifestHasSkipDirectoryReference(entries)
                ? MANIFEST_SKIP_DIRECTORY_ENTRY_RECORD_BYTES
                : manifestHasPositionsArtifactReference(entries)
                ? MANIFEST_POSITIONS_ENTRY_RECORD_BYTES
                : manifestHasMandatoryLocalLexicon(entries)
                ? MANIFEST_ENTRY_RECORD_BYTES
                : MANIFEST_DOCUMENT_KEY_ENTRY_RECORD_BYTES;
    }

    private static void putSkipDirectoryMetadata(
            final ByteBuffer buffer,
            final ResidentPersistentManifestEntry entry) {
        final ResidentPersistentSkipDirectoryFileReference[] references = entry.skipDirectoryFileReferencesCopy();
        for (int index = 0; index < org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT; index++) {
            final ResidentPersistentSkipDirectoryFileReference reference =
                    index < references.length ? references[index] : null;
            if (reference == null) {
                buffer.putLong(0L);
                buffer.putLong(0L);
                buffer.putLong(0L);
                buffer.putLong(0L);
                buffer.putInt(0);
                buffer.putInt(0);
                buffer.putInt(0);
                buffer.putInt(0);
                buffer.putInt(0);
                buffer.putInt(0);
            } else {
                buffer.putLong(reference.fileLength());
                buffer.putLong(reference.checksumCrc32c());
                buffer.putLong(reference.ownerBarrelFileLength());
                buffer.putLong(reference.ownerBarrelChecksumCrc32c());
                buffer.putInt(reference.formatId());
                buffer.putInt(reference.layoutId());
                buffer.putInt(reference.version());
                buffer.putInt(reference.levelIndex());
                buffer.putInt(reference.relativeStride());
                buffer.putInt(0);
            }
        }
    }

    private static void putSkipDirectoryFileNames(
            final ByteBuffer buffer,
            final ResidentPersistentManifestEntry entry) {
        final ResidentPersistentSkipDirectoryFileReference[] references = entry.skipDirectoryFileReferencesCopy();
        for (int index = 0; index < org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT; index++) {
            ResidentPersistentIo.putOptionalFixedFileName(
                    buffer,
                    index < references.length ? references[index].fileName() : null);
        }
    }

    private static boolean manifestHasSkipDirectoryReference(final List<ResidentPersistentManifestEntry> entries) {
        for (final ResidentPersistentManifestEntry entry : entries) {
            if (entry.hasSkipDirectoryFileReferences()) {
                return true;
            }
        }
        return false;
    }

    private static boolean manifestHasStaticAttributes(final List<ResidentPersistentManifestEntry> entries) {
        for (final ResidentPersistentManifestEntry entry : entries) {
            if (entry.staticAttributes().hasAttributes()) {
                return true;
            }
        }
        return false;
    }

    private static boolean manifestHasPositionsArtifactReference(final List<ResidentPersistentManifestEntry> entries) {
        for (final ResidentPersistentManifestEntry entry : entries) {
            if (entry.hasPositionsFileReference()) {
                return true;
            }
        }
        return false;
    }

    private static boolean manifestHasMandatoryLocalLexicon(final List<ResidentPersistentManifestEntry> entries) {
        for (final ResidentPersistentManifestEntry entry : entries) {
            if (entry.hasMandatoryLocalLexiconFileReference()) {
                return true;
            }
        }
        return false;
    }

    private static byte[] footerBytes(final long footerOffset, final long checksum) {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        buffer.putInt(MANIFEST_FOOTER_MAGIC);
        buffer.putInt(ResidentPersistentChecksumKind.CRC32C.code());
        buffer.putLong(0L);
        buffer.putLong(footerOffset);
        buffer.putLong(checksum);
        return buffer.array();
    }
}
