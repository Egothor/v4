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

import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;

/**
 * Shared on-disk protocol constants and validators for persistent barrel, live-doc, and manifest files.
 * <p>
 * All serialization paths in this package use these helpers for version compatibility, fixed-width
 * metadata checks, and structural validation before accepting any persisted structure for search.
 * </p>
 */
final class ResidentPersistentFormat {

    static final String BARREL_EXTENSION = ".gdbb";
    static final String LIVE_DOCS_EXTENSION = ".gdbld";
    static final String MANIFEST_EXTENSION = ".gdbm";
    static final String DOCUMENT_KEY_INDEX_EXTENSION = ".gdbdk";
    static final String DOCUMENT_KEY_FILTER_EXTENSION = ".gdbkf";
    static final String LOCAL_LEXICON_EXTENSION = ".gdblx";
    static final String POSITIONS_EXTENSION = ".gdbpos";
    static final String SKIP_DIRECTORY_EXTENSION_PREFIX = ".gdbsk";
    static final String CURRENT_FILE_NAME = "CURRENT";

    static final int BARREL_MAGIC = 0x47444242;
    static final int LIVE_DOCS_MAGIC = 0x47444C44;
    static final int MANIFEST_MAGIC = 0x47444D4D;
    static final int DOCUMENT_KEY_INDEX_MAGIC = 0x4744444B;
    static final int DOCUMENT_KEY_FILTER_MAGIC = 0x47444B46;
    static final int LOCAL_LEXICON_MAGIC = 0x47444C58;
    static final int POSITIONS_MAGIC = 0x47445053;
    static final int SKIP_DIRECTORY_MAGIC = 0x4744534B;
    static final int CURRENT_MAGIC = 0x47444350;

    static final int MAJOR_VERSION = 0;
    static final int MINOR_VERSION = 5;
    static final int G5_ADAPTIVE_DOC_ID_CODECS_MINOR_VERSION = 4;
    static final int G5_POSITION_MIXED_MINOR_VERSION = 5;
    static final int MANIFEST_MAX_MINOR_VERSION = 7;
    static final int LITTLE_ENDIAN_MARKER = 0x4C453030;

    static final int BARREL_HEADER_LENGTH_BYTES = 128;
    static final int LIVE_DOCS_HEADER_LENGTH_BYTES = 96;
    static final int MANIFEST_HEADER_LENGTH_BYTES = 128;
    static final int CURRENT_HEADER_LENGTH_BYTES = 64;
    static final int FOOTER_LENGTH_BYTES = 32;

    static final int MINIMUM_PAGE_TARGET_BYTES = 16;
    static final int PACK7_V0_CODEC_FORMAT_ID = 1;
    static final int COMPACT_LOGICAL_PAGE_LAYOUT_FORMAT_ID = 1;
    static final int G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID = 2;
    static final int G5_DOCID_DELTA_PACK7_CODEC_ID = 1;
    static final int G5_DOCID_BITMAP_CODEC_ID = 2;
    static final int G5_DOCID_CONTIGUOUS_ALL_CODEC_ID = 3;
    static final int G5_OCCURRENCE_COUNT_PACK7_VALUE_CODEC_ID = 1;
    static final int G5_POSITION_NONE_MODE_ID = 0;
    static final int G5_POSITION_EXTERNAL_MODE_ID = 2;
    static final int G5_POSITION_MIXED_MODE_ID = 3;
    static final int LOCAL_LEXICON_OWNER_BOUND_FORMAT_ID = 1;
    static final int LOCAL_LEXICON_LAZY_OWNER_BOUND_FORMAT_ID = LOCAL_LEXICON_OWNER_BOUND_FORMAT_ID;
    static final int G5_POSITIONS_ARTIFACT_FORMAT_ID = 1;
    static final int G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID = 1;
    static final int G5_POSITIONS_VERSION = 1;
    static final int G5_SKIP_DIRECTORY_FORMAT_ID = 1;
    static final int G5_HIERARCHICAL_SKIP_DIRECTORY_LAYOUT_ID = 1;
    static final int G5_SKIP_DIRECTORY_VERSION = 1;
    static final String FIXED_WIDTH_METADATA_POLICY = "fixed-width-primitive-metadata-v0";

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPersistentFormat() {
    }

    static void validateVersion(final int majorVersion, final int minorVersion) {
        if (majorVersion != MAJOR_VERSION) {
            throw new IllegalArgumentException("Unsupported persistent format major version: "
                    + majorVersion + ", expected " + MAJOR_VERSION);
        }
        if (minorVersion < 0 || minorVersion > MINOR_VERSION) {
            throw new IllegalArgumentException("Unsupported persistent format minor version: "
                    + minorVersion + ", supported range is 0.." + MINOR_VERSION);
        }
    }

    static void validateManifestVersion(final int majorVersion, final int minorVersion) {
        if (majorVersion != MAJOR_VERSION) {
            throw new IllegalArgumentException("Unsupported persistent manifest major version: "
                    + majorVersion + ", expected " + MAJOR_VERSION);
        }
        if (minorVersion < 0 || minorVersion > MANIFEST_MAX_MINOR_VERSION) {
            throw new IllegalArgumentException("Unsupported persistent manifest minor version: "
                    + minorVersion + ", supported range is 0.." + MANIFEST_MAX_MINOR_VERSION);
        }
    }

    static ByteOrder validateByteOrderMarker(final int byteOrderMarker) {
        if (byteOrderMarker != LITTLE_ENDIAN_MARKER) {
            throw new IllegalArgumentException("Unsupported persistent byte order marker: "
                    + byteOrderMarker + ", expected " + LITTLE_ENDIAN_MARKER);
        }
        return ByteOrder.LITTLE_ENDIAN;
    }

    static ResidentPersistentLayoutMode validateLayoutMode(final int layoutModeCode) {
        return ResidentPersistentLayoutMode.fromCode(layoutModeCode);
    }

    static ResidentPersistentChecksumKind validateChecksumKind(final int checksumKindCode) {
        return ResidentPersistentChecksumKind.fromCode(checksumKindCode);
    }

    static int validatePageTargetBytes(final int pageTargetBytes) {
        if (pageTargetBytes < MINIMUM_PAGE_TARGET_BYTES) {
            throw new IllegalArgumentException("pageTargetBytes must be at least "
                    + MINIMUM_PAGE_TARGET_BYTES + ": " + pageTargetBytes);
        }
        return pageTargetBytes;
    }

    static long validateNonNegativeId(final String name, final long value) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
        return value;
    }

    static int validateDocumentCount(final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
        return value;
    }

    static long validateCrc32c(final String name, final long value) {
        if (value < 0L || value > 0xffff_ffffL) {
            throw new IllegalArgumentException(name + " must be an unsigned 32-bit CRC32C value: " + value);
        }
        return value;
    }

    static String barrelFileName(final long barrelId, final long barrelGeneration) {
        validateNonNegativeId("barrelId", barrelId);
        validateNonNegativeId("barrelGeneration", barrelGeneration);
        return "barrel-" + barrelId + '-' + barrelGeneration + BARREL_EXTENSION;
    }

    static String liveDocsFileName(final long manifestGeneration, final long barrelId) {
        validateNonNegativeId("manifestGeneration", manifestGeneration);
        validateNonNegativeId("barrelId", barrelId);
        return "live-" + manifestGeneration + '-' + barrelId + LIVE_DOCS_EXTENSION;
    }

    static String manifestFileName(final long manifestGeneration) {
        validateNonNegativeId("manifestGeneration", manifestGeneration);
        return "manifest-" + manifestGeneration + MANIFEST_EXTENSION;
    }

    static String documentKeyIndexFileName(final long barrelId, final long barrelGeneration) {
        validateNonNegativeId("barrelId", barrelId);
        validateNonNegativeId("barrelGeneration", barrelGeneration);
        return "doc-key-" + barrelId + '-' + barrelGeneration + DOCUMENT_KEY_INDEX_EXTENSION;
    }

    static String documentKeyFilterFileName(final long barrelId, final long barrelGeneration) {
        validateNonNegativeId("barrelId", barrelId);
        validateNonNegativeId("barrelGeneration", barrelGeneration);
        return "key-filter-" + barrelId + '-' + barrelGeneration + DOCUMENT_KEY_FILTER_EXTENSION;
    }

    static String localLexiconFileName(final long barrelId, final long barrelGeneration) {
        validateNonNegativeId("barrelId", barrelId);
        validateNonNegativeId("barrelGeneration", barrelGeneration);
        return "local-lexicon-" + barrelId + '-' + barrelGeneration + LOCAL_LEXICON_EXTENSION;
    }

    static String positionsFileName(final long barrelId, final long barrelGeneration) {
        validateNonNegativeId("barrelId", barrelId);
        validateNonNegativeId("barrelGeneration", barrelGeneration);
        return "positions-" + barrelId + '-' + barrelGeneration + POSITIONS_EXTENSION;
    }

    static String skipDirectoryFileName(
            final long barrelId,
            final long barrelGeneration,
            final int levelIndex) {
        validateNonNegativeId("barrelId", barrelId);
        validateNonNegativeId("barrelGeneration", barrelGeneration);
        if (levelIndex < 0) {
            throw new IllegalArgumentException("levelIndex must be non-negative: " + levelIndex);
        }
        return "skip-" + barrelId + '-' + barrelGeneration + '-' + levelIndex
                + SKIP_DIRECTORY_EXTENSION_PREFIX + levelIndex;
    }

    static ResidentPersistentBarrelFileName parseBarrelFileName(final String fileName) {
        final String validatedFileName = validateSimpleManifestFileName(fileName, BARREL_EXTENSION);
        final String body = stripPrefixAndSuffix(validatedFileName, "barrel-", BARREL_EXTENSION);
        final int separatorIndex = body.indexOf('-');
        if (separatorIndex <= 0 || separatorIndex == body.length() - 1 || body.indexOf('-', separatorIndex + 1) >= 0) {
            throw new IllegalArgumentException("Barrel file name must be barrel-<barrelId>-<barrelGeneration>.gdbb: "
                    + validatedFileName);
        }
        final long barrelId = parseCanonicalNonNegativeLong("barrelId", body, 0, separatorIndex);
        final long barrelGeneration = parseCanonicalNonNegativeLong(
                "barrelGeneration", body, separatorIndex + 1, body.length());
        final String canonicalName = barrelFileName(barrelId, barrelGeneration);
        if (!canonicalName.equals(validatedFileName)) {
            throw new IllegalArgumentException("Barrel file name is not canonical: " + validatedFileName);
        }
        return new ResidentPersistentBarrelFileName(barrelId, barrelGeneration, canonicalName);
    }

    static ResidentPersistentLiveDocsFileName parseLiveDocsFileName(final String fileName) {
        final String validatedFileName = validateSimpleManifestFileName(fileName, LIVE_DOCS_EXTENSION);
        final String body = stripPrefixAndSuffix(validatedFileName, "live-", LIVE_DOCS_EXTENSION);
        final int separatorIndex = body.indexOf('-');
        if (separatorIndex <= 0 || separatorIndex == body.length() - 1 || body.indexOf('-', separatorIndex + 1) >= 0) {
            throw new IllegalArgumentException("LiveDocs file name must be live-<manifestGeneration>-<barrelId>.gdbld: "
                    + validatedFileName);
        }
        final long manifestGeneration = parseCanonicalNonNegativeLong("manifestGeneration", body, 0, separatorIndex);
        final long barrelId = parseCanonicalNonNegativeLong("barrelId", body, separatorIndex + 1, body.length());
        final String canonicalName = liveDocsFileName(manifestGeneration, barrelId);
        if (!canonicalName.equals(validatedFileName)) {
            throw new IllegalArgumentException("LiveDocs file name is not canonical: " + validatedFileName);
        }
        return new ResidentPersistentLiveDocsFileName(manifestGeneration, barrelId, canonicalName);
    }

    static ResidentPersistentManifestFileName parseManifestFileName(final String fileName) {
        final String validatedFileName = validateSimpleManifestFileName(fileName, MANIFEST_EXTENSION);
        final String body = stripPrefixAndSuffix(validatedFileName, "manifest-", MANIFEST_EXTENSION);
        final long manifestGeneration = parseCanonicalNonNegativeLong("manifestGeneration", body, 0, body.length());
        final String canonicalName = manifestFileName(manifestGeneration);
        if (!canonicalName.equals(validatedFileName)) {
            throw new IllegalArgumentException("Manifest file name is not canonical: " + validatedFileName);
        }
        return new ResidentPersistentManifestFileName(manifestGeneration, canonicalName);
    }

    static ResidentPersistentLocalLexiconFileName parseLocalLexiconFileName(final String fileName) {
        final String validatedFileName = validateSimpleManifestFileName(fileName, LOCAL_LEXICON_EXTENSION);
        final String body = stripPrefixAndSuffix(validatedFileName, "local-lexicon-", LOCAL_LEXICON_EXTENSION);
        final int separatorIndex = body.indexOf('-');
        if (separatorIndex <= 0 || separatorIndex == body.length() - 1 || body.indexOf('-', separatorIndex + 1) >= 0) {
            throw new IllegalArgumentException(
                    "Local lexicon file name must be local-lexicon-<barrelId>-<barrelGeneration>.gdblx: "
                            + validatedFileName);
        }
        final long barrelId = parseCanonicalNonNegativeLong("barrelId", body, 0, separatorIndex);
        final long barrelGeneration = parseCanonicalNonNegativeLong(
                "barrelGeneration", body, separatorIndex + 1, body.length());
        final String canonicalName = localLexiconFileName(barrelId, barrelGeneration);
        if (!canonicalName.equals(validatedFileName)) {
            throw new IllegalArgumentException("Local lexicon file name is not canonical: " + validatedFileName);
        }
        return new ResidentPersistentLocalLexiconFileName(barrelId, barrelGeneration, canonicalName);
    }

    static ResidentPersistentSkipDirectoryFileName parseSkipDirectoryFileName(final String fileName) {
        final String validatedFileName = validateSimpleManifestFileName(
                fileName,
                SKIP_DIRECTORY_EXTENSION_PREFIX);
        if (!validatedFileName.startsWith("skip-")) {
            throw new IllegalArgumentException(
                    "Skip-directory file name must be skip-<barrelId>-<barrelGeneration>-<level>.gdbsk<level>: "
                            + validatedFileName);
        }
        final String bodyWithExtension = validatedFileName.substring("skip-".length());
        final int extensionIndex = bodyWithExtension.indexOf(SKIP_DIRECTORY_EXTENSION_PREFIX);
        if (extensionIndex <= 0
                || extensionIndex == bodyWithExtension.length() - SKIP_DIRECTORY_EXTENSION_PREFIX.length()) {
            throw new IllegalArgumentException(
                    "Skip-directory file name must be skip-<barrelId>-<barrelGeneration>-<level>.gdbsk<level>: "
                            + validatedFileName);
        }
        final String body = bodyWithExtension.substring(0, extensionIndex);
        final int firstSeparator = body.indexOf('-');
        final int secondSeparator = body.indexOf('-', firstSeparator + 1);
        if (firstSeparator <= 0
                || secondSeparator <= firstSeparator + 1
                || secondSeparator == body.length() - 1
                || body.indexOf('-', secondSeparator + 1) >= 0) {
            throw new IllegalArgumentException(
                    "Skip-directory file name must be skip-<barrelId>-<barrelGeneration>-<level>.gdbsk<level>: "
                            + validatedFileName);
        }
        final long barrelId = parseCanonicalNonNegativeLong("barrelId", body, 0, firstSeparator);
        final long barrelGeneration = parseCanonicalNonNegativeLong(
                "barrelGeneration", body, firstSeparator + 1, secondSeparator);
        final int levelIndex = parseCanonicalNonNegativeInt("levelIndex", body, secondSeparator + 1, body.length());
        final String extensionLevel = bodyWithExtension.substring(
                extensionIndex + SKIP_DIRECTORY_EXTENSION_PREFIX.length());
        final int extensionLevelIndex = parseCanonicalNonNegativeInt("extensionLevel", extensionLevel, 0,
                extensionLevel.length());
        if (levelIndex != extensionLevelIndex) {
            throw new IllegalArgumentException("Skip-directory file name level does not match its extension.");
        }
        final String canonicalName = skipDirectoryFileName(barrelId, barrelGeneration, levelIndex);
        if (!canonicalName.equals(validatedFileName)) {
            throw new IllegalArgumentException("Skip-directory file name is not canonical: " + validatedFileName);
        }
        return new ResidentPersistentSkipDirectoryFileName(barrelId, barrelGeneration, levelIndex, canonicalName);
    }

    static ResidentPersistentPositionsFileName parsePositionsFileName(final String fileName) {
        final String validatedFileName = validateSimpleManifestFileName(fileName, POSITIONS_EXTENSION);
        final String body = stripPrefixAndSuffix(validatedFileName, "positions-", POSITIONS_EXTENSION);
        final int separatorIndex = body.indexOf('-');
        if (separatorIndex <= 0 || separatorIndex == body.length() - 1 || body.indexOf('-', separatorIndex + 1) >= 0) {
            throw new IllegalArgumentException(
                    "Positions file name must be positions-<barrelId>-<barrelGeneration>.gdbpos: "
                            + validatedFileName);
        }
        final long barrelId = parseCanonicalNonNegativeLong("barrelId", body, 0, separatorIndex);
        final long barrelGeneration = parseCanonicalNonNegativeLong(
                "barrelGeneration", body, separatorIndex + 1, body.length());
        final String canonicalName = positionsFileName(barrelId, barrelGeneration);
        if (!canonicalName.equals(validatedFileName)) {
            throw new IllegalArgumentException("Positions file name is not canonical: " + validatedFileName);
        }
        return new ResidentPersistentPositionsFileName(barrelId, barrelGeneration, canonicalName);
    }

    static ResidentPersistentManifestFileName validateCurrentManifestTarget(final String fileName) {
        return parseManifestFileName(fileName);
    }

    static String validateManifestRelativeFileName(final Path path, final String expectedExtension) {
        Objects.requireNonNull(path, "path");
        final String pathText = path.toString();
        validateSimpleManifestFileName(pathText, expectedExtension);
        if (path.isAbsolute()) {
            throw new IllegalArgumentException("Manifest file names must be relative: " + pathText);
        }
        if (path.getNameCount() != 1) {
            throw new IllegalArgumentException("Manifest file names must not contain path segments: " + pathText);
        }
        return pathText;
    }

    static List<ResidentPersistentRegion> validateRegionTable(
            final long fileLength,
            final List<ResidentPersistentRegion> regions) {
        if (fileLength < 0L) {
            throw new IllegalArgumentException("fileLength must be non-negative: " + fileLength);
        }
        Objects.requireNonNull(regions, "regions");
        final ArrayList<ResidentPersistentRegion> sortedRegions = new ArrayList<>(regions);
        sortedRegions.sort(Comparator.comparingLong(ResidentPersistentRegion::offset)
                .thenComparingLong(ResidentPersistentRegion::length)
                .thenComparing(ResidentPersistentRegion::kind));
        final EnumSet<ResidentPersistentRegionKind> seenKinds = EnumSet.noneOf(ResidentPersistentRegionKind.class);
        long previousEnd = 0L;
        for (final ResidentPersistentRegion region : sortedRegions) {
            if (!seenKinds.add(region.kind())) {
                throw new IllegalArgumentException("Duplicate persistent region kind: " + region.kind());
            }
            final long end = region.endExclusive();
            if (end > fileLength) {
                throw new IllegalArgumentException("Persistent region exceeds file length: kind="
                        + region.kind() + ", end=" + end + ", fileLength=" + fileLength);
            }
            if (region.offset() < previousEnd) {
                throw new IllegalArgumentException("Persistent regions overlap at kind: " + region.kind());
            }
            previousEnd = end;
        }
        return List.copyOf(sortedRegions);
    }

    static void validateManifestEntries(
            final long manifestGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentManifestEntry> entries) {
        validateNonNegativeId("manifestGeneration", manifestGeneration);
        validateNonNegativeId("nextBarrelId", nextBarrelId);
        Objects.requireNonNull(entries, "entries");
        long previousBarrelId = -1L;
        for (final ResidentPersistentManifestEntry entry : entries) {
            if (entry.barrelId() <= previousBarrelId) {
                throw new IllegalArgumentException("Manifest active barrel entries must be sorted by unique barrel id");
            }
            if (entry.barrelId() >= nextBarrelId) {
                throw new IllegalArgumentException("nextBarrelId must be greater than active barrel ids: nextBarrelId="
                        + nextBarrelId + ", barrelId=" + entry.barrelId());
            }
            final ResidentPersistentLiveDocsFileName liveDocsName = parseLiveDocsFileName(entry.liveDocsFileName());
            if (liveDocsName.manifestGeneration() != manifestGeneration) {
                throw new IllegalArgumentException("LiveDocs file generation does not match manifest generation: "
                        + liveDocsName.manifestGeneration() + " != " + manifestGeneration);
            }
            previousBarrelId = entry.barrelId();
        }
    }

    private static String validateSimpleManifestFileName(final String fileName, final String expectedExtension) {
        Objects.requireNonNull(fileName, "fileName");
        Objects.requireNonNull(expectedExtension, "expectedExtension");
        if (fileName.isEmpty()) {
            throw new IllegalArgumentException("Manifest file name must not be empty");
        }
        if (fileName.indexOf('/') >= 0 || fileName.indexOf('\\') >= 0 || fileName.indexOf(':') >= 0) {
            throw new IllegalArgumentException("Manifest file name must not contain path separators or drive prefixes: "
                    + fileName);
        }
        if (".".equals(fileName) || "..".equals(fileName) || fileName.contains("..")) {
            throw new IllegalArgumentException("Manifest file name must not contain traversal segments: " + fileName);
        }
        if (expectedExtension.endsWith(".gdbsk")) {
            if (!fileName.contains(expectedExtension)) {
                throw new IllegalArgumentException(
                        "Manifest file name must contain " + expectedExtension + ": " + fileName);
            }
            return fileName;
        }
        if (!fileName.endsWith(expectedExtension)) {
            throw new IllegalArgumentException("Manifest file name must end with " + expectedExtension + ": " + fileName);
        }
        return fileName;
    }

    private static String stripPrefixAndSuffix(
            final String fileName,
            final String prefix,
            final String suffix) {
        if (!fileName.startsWith(prefix)) {
            throw new IllegalArgumentException("Persistent file name has unexpected prefix: " + fileName);
        }
        return fileName.substring(prefix.length(), fileName.length() - suffix.length());
    }

    private static long parseCanonicalNonNegativeLong(
            final String fieldName,
            final String text,
            final int startInclusive,
            final int endExclusive) {
        if (startInclusive >= endExclusive) {
            throw new IllegalArgumentException(fieldName + " segment must not be empty");
        }
        for (int index = startInclusive; index < endExclusive; index++) {
            final char ch = text.charAt(index);
            if (ch < '0' || ch > '9') {
                throw new IllegalArgumentException(fieldName + " segment must contain decimal digits only");
            }
        }
        if (endExclusive - startInclusive > 1 && text.charAt(startInclusive) == '0') {
            throw new IllegalArgumentException(fieldName + " segment must be canonical without leading zeros");
        }
        try {
            return Long.parseLong(text.substring(startInclusive, endExclusive));
        } catch (final NumberFormatException exception) {
            throw new IllegalArgumentException(fieldName + " segment is outside the supported long range", exception);
        }
    }

    private static int parseCanonicalNonNegativeInt(
            final String fieldName,
            final String text,
            final int startInclusive,
            final int endExclusive) {
        final long value = parseCanonicalNonNegativeLong(fieldName, text, startInclusive, endExclusive);
        if (value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(fieldName + " segment is outside the supported int range");
        }
        return (int) value;
    }
}
