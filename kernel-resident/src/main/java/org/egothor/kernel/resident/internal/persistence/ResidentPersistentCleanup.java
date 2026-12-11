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

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.ResidentPersistentCleanupOptions;
import org.egothor.kernel.resident.ResidentPersistentCleanupResult;

/**
 * Explicit maintenance cleanup for resident persistent storage.
 */
final class ResidentPersistentCleanup {

    private static final String WRITE_LOCK_FILE_NAME = "WRITE.lock";
    private static final String TEMPORARY_EXTENSION = ".tmp";
    private static final String BARREL_STAGE_MARKER = ".gdbb.stage-";
    private static final long INVALID_ID = -1L;
    private static final long[] NO_TWO_PART_IDENTITY = new long[0];
    private static final Staleness STALE = new Staleness(true, false);
    private static final Staleness RECENT = new Staleness(false, false);
    private static final Staleness METADATA_FAILED = new Staleness(false, true);

    private ResidentPersistentCleanup() {
    }

    static ResidentPersistentCleanupResult cleanup(
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCleanupOptions options,
            final Logger logger) throws IOException {
        return cleanup(
                storageRoot,
                bounds,
                options,
                logger,
                Instant.now(),
                Files::deleteIfExists,
                path -> Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS));
    }

    static ResidentPersistentCleanupResult cleanup(
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCleanupOptions options,
            final Logger logger,
            final Instant now,
            final Deleter deleter) throws IOException {
        return cleanup(
                storageRoot,
                bounds,
                options,
                logger,
                now,
                deleter,
                path -> Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS));
    }

    static ResidentPersistentCleanupResult cleanup(
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCleanupOptions options,
            final Logger logger,
            final Instant now,
            final Deleter deleter,
            final StalenessProbe stalenessProbe) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(options, "options");
        Objects.requireNonNull(logger, "logger");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(deleter, "deleter");
        Objects.requireNonNull(stalenessProbe, "stalenessProbe");

        try (Closeable maintenanceLock = ResidentPersistentManifestPublication.acquireMaintenanceLock(storageRoot)) {
            Objects.requireNonNull(maintenanceLock, "maintenanceLock");
            final ResidentPersistentCurrentPointer current = ResidentPersistentCurrentPointerReader.read(storageRoot);
            final List<FileInfo> files = scan(storageRoot);
            final Retention retention = buildRetention(storageRoot, bounds, current, files, options);
            final ResultBuilder result = new ResultBuilder(
                    current.manifestGeneration(),
                    retention.retainedGenerations,
                    options);
            for (final FileInfo file : files) {
                classifyAndApply(file, retention, options, now, deleter, stalenessProbe, logger, result);
            }
            result.computeRetainedBytes(files, retention);
            return result.toResult();
        }
    }

    private static List<FileInfo> scan(final Path storageRoot) throws IOException {
        final ArrayList<FileInfo> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(storageRoot)) {
            for (final Path path : stream) {
                final String fileName = path.getFileName().toString();
                final boolean regular = Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
                final boolean directory = Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS);
                final long size = regular ? Files.size(path) : 0L;
                files.add(new FileInfo(path, fileName, regular, directory, size));
            }
        }
        files.sort(Comparator.comparing(FileInfo::fileName));
        return List.copyOf(files);
    }

    private static Retention buildRetention(
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCurrentPointer current,
            final List<FileInfo> files,
            final ResidentPersistentCleanupOptions options) throws IOException {
        final HashMap<Long, FileInfo> manifestsByGeneration = new HashMap<>();
        for (final FileInfo file : files) {
            final long generation = parseManifestGeneration(file.fileName);
            if (generation != INVALID_ID && file.regular) {
                manifestsByGeneration.put(Long.valueOf(generation), file);
            }
        }
        final long minimumRetainedGeneration = Math.max(
                0L,
                current.manifestGeneration() - options.retainPreviousManifestGenerations());
        final ArrayList<Long> retainedGenerations = new ArrayList<>();
        final HashSet<String> retainedFileNames = new HashSet<>();
        final HashSet<Owner> retainedOwners = new HashSet<>();
        retainedFileNames.add(ResidentPersistentFormat.CURRENT_FILE_NAME);
        retainedFileNames.add(WRITE_LOCK_FILE_NAME);
        for (long generation = minimumRetainedGeneration; generation <= current.manifestGeneration(); generation++) {
            final FileInfo manifestInfo = manifestsByGeneration.get(generation);
            if (manifestInfo == null) {
                continue;
            }
            final ResidentPersistentManifestFile manifestFile;
            try {
                manifestFile = ResidentPersistentManifestReader.readManifestOnly(
                        manifestInfo.path,
                        storageRoot,
                        bounds);
            } catch (final IOException | CorruptBarrelException | IllegalArgumentException | ArithmeticException exception) {
                throw new CorruptBarrelException(
                        "Retained manifest generation cannot be read for cleanup retention.",
                        exception);
            }
            retainedGenerations.add(generation);
            retainedFileNames.add(manifestInfo.fileName);
            for (final ResidentPersistentManifestEntry entry : manifestFile.manifest().entries()) {
                retainedFileNames.add(entry.barrelFileName());
                retainedFileNames.add(entry.liveDocsFileName());
                if (entry.hasDocumentKeyIndexFileReference()) {
                    retainedFileNames.add(entry.documentKeyIndexFileReference().fileName());
                }
                if (entry.hasMandatoryLocalLexiconFileReference()) {
                    retainedFileNames.add(entry.mandatoryLocalLexiconFileReference().fileName());
                }
                if (entry.hasPositionsFileReference()) {
                    retainedFileNames.add(entry.positionsFileReference().fileName());
                }
                for (final ResidentPersistentSkipDirectoryFileReference reference :
                        entry.skipDirectoryFileReferencesCopy()) {
                    retainedFileNames.add(reference.fileName());
                }
                retainedOwners.add(new Owner(entry.barrelId(), entry.barrelGeneration()));
            }
        }
        if (!retainedGenerations.contains(current.manifestGeneration())) {
            throw new CorruptBarrelException("Cleanup could not retain the current manifest generation.");
        }
        return new Retention(List.copyOf(retainedGenerations), retainedFileNames, retainedOwners);
    }

    private static void classifyAndApply(
            final FileInfo file,
            final Retention retention,
            final ResidentPersistentCleanupOptions options,
            final Instant now,
            final Deleter deleter,
            final StalenessProbe stalenessProbe,
            final Logger logger,
            final ResultBuilder result) {
        if (retention.retainedFileNames.contains(file.fileName)) {
            result.retainedFileCount++;
            return;
        }
        if (ResidentPersistentFormat.CURRENT_FILE_NAME.equals(file.fileName)
                || WRITE_LOCK_FILE_NAME.equals(file.fileName)) {
            result.skip("control");
            return;
        }
        if (classifyCanonicalKernelFile(file, retention, options, deleter, result)) {
            return;
        }
        if (classifyTemporaryOrStaging(file, options, now, deleter, stalenessProbe, result)) {
            return;
        }
        if (looksKernelLike(file.fileName)) {
            result.suspiciousUnknown(file.fileName, logger);
            return;
        }
        result.ordinaryUnknown(file.fileName, logger);
    }

    private static boolean classifyCanonicalKernelFile(
            final FileInfo file,
            final Retention retention,
            final ResidentPersistentCleanupOptions options,
            final Deleter deleter,
            final ResultBuilder result) {
        final long manifestGeneration = parseManifestGeneration(file.fileName);
        if (manifestGeneration != INVALID_ID && file.regular) {
            result.deleteCandidate(file, "manifest", options, deleter);
            return true;
        }
        final long[] barrel = parseTwoPart(
                file.fileName,
                "barrel-",
                ResidentPersistentFormat.BARREL_EXTENSION);
        if (barrel.length != 0 && file.regular) {
            result.deleteCandidate(file, "barrel", options, deleter);
            return true;
        }
        final long[] liveDocs = parseTwoPart(
                file.fileName,
                "live-",
                ResidentPersistentFormat.LIVE_DOCS_EXTENSION);
        if (liveDocs.length != 0 && file.regular) {
            result.deleteCandidate(file, "liveDocs", options, deleter);
            return true;
        }
        final long[] documentKeyIndex = parseTwoPart(
                file.fileName,
                "doc-key-",
                ResidentPersistentFormat.DOCUMENT_KEY_INDEX_EXTENSION);
        if (documentKeyIndex.length != 0 && file.regular) {
            result.deleteCandidate(file, "documentKeyIndex", options, deleter);
            return true;
        }
        final long[] candidateFilter = parseTwoPart(
                file.fileName,
                "key-filter-",
                ResidentPersistentFormat.DOCUMENT_KEY_FILTER_EXTENSION);
        if (candidateFilter.length != 0 && file.regular) {
            final Owner owner = new Owner(candidateFilter[0], candidateFilter[1]);
            if (options.retainAuxiliaryCandidateFilters() && retention.retainedOwners.contains(owner)) {
                result.retainedFileCount++;
                return true;
            }
            result.deleteCandidate(file, "candidateFilter", options, deleter);
            return true;
        }
        final long[] localLexicon = parseTwoPart(
                file.fileName,
                "local-lexicon-",
                ResidentPersistentFormat.LOCAL_LEXICON_EXTENSION);
        if (localLexicon.length != 0 && file.regular) {
            final Owner owner = new Owner(localLexicon[0], localLexicon[1]);
            if (retention.retainedOwners.contains(owner)) {
                result.retainedFileCount++;
                return true;
            }
            result.deleteCandidate(file, "localLexicon", options, deleter);
            return true;
        }
        final long[] fieldTermLookup = parseTwoPart(
                file.fileName,
                ResidentPersistentFieldTermLookupSidecarReference.FILE_PREFIX,
                ResidentPersistentFieldTermLookupSidecarReference.FILE_EXTENSION);
        if (fieldTermLookup.length != 0 && file.regular) {
            final Owner owner = new Owner(fieldTermLookup[0], fieldTermLookup[1]);
            if (retention.retainedOwners.contains(owner)) {
                result.retainedFileCount++;
                return true;
            }
            result.deleteCandidate(file, "fieldTermLookup", options, deleter);
            return true;
        }
        final long[] positions = parseTwoPart(
                file.fileName,
                "positions-",
                ResidentPersistentFormat.POSITIONS_EXTENSION);
        if (positions.length != 0 && file.regular) {
            result.deleteCandidate(file, "positions", options, deleter);
            return true;
        }
        if (isSkipDirectoryFileName(file.fileName) && file.regular) {
            result.deleteCandidate(file, "skipDirectory", options, deleter);
            return true;
        }
        return false;
    }

    private static boolean classifyTemporaryOrStaging(
            final FileInfo file,
            final ResidentPersistentCleanupOptions options,
            final Instant now,
            final Deleter deleter,
            final StalenessProbe stalenessProbe,
            final ResultBuilder result) {
        if (isKnownTemporaryFile(file.fileName) && file.regular) {
            final Staleness staleness = staleness(file.path, options, now, stalenessProbe);
            if (staleness.metadataFailed()) {
                result.metadataFailure(file.fileName, "temporary");
            } else if (staleness.stale()) {
                result.deleteTemporary(file, options, deleter);
            } else {
                result.skip("recentTemporary");
            }
            return true;
        }
        if (isKnownStagingDirectory(file.fileName) && file.directory) {
            final Staleness staleness = staleness(file.path, options, now, stalenessProbe);
            if (staleness.metadataFailed()) {
                result.metadataFailure(file.fileName, "staging");
            } else if (staleness.stale()) {
                result.deleteStagingDirectory(file, options, deleter);
            } else {
                result.skip("recentStaging");
            }
            return true;
        }
        return false;
    }

    private static boolean isKnownTemporaryFile(final String fileName) {
        if (ResidentPersistentFormat.CURRENT_FILE_NAME.concat(TEMPORARY_EXTENSION).equals(fileName)) {
            return true;
        }
        if (!fileName.endsWith(TEMPORARY_EXTENSION)) {
            return false;
        }
        final String targetName = fileName.substring(0, fileName.length() - TEMPORARY_EXTENSION.length());
        return isCanonicalTemporaryTargetName(targetName);
    }

    private static boolean isKnownStagingDirectory(final String fileName) {
        final int markerIndex = fileName.indexOf(BARREL_STAGE_MARKER);
        if (markerIndex <= 0) {
            return false;
        }
        final String targetName = fileName.substring(0, markerIndex + ResidentPersistentFormat.BARREL_EXTENSION.length());
        if (!fileName.startsWith(".stage-", targetName.length())) {
            return false;
        }
        return parseTwoPart(targetName, "barrel-", ResidentPersistentFormat.BARREL_EXTENSION).length != 0;
    }

    private static boolean isCanonicalTemporaryTargetName(final String fileName) {
        return parseManifestGeneration(fileName) != INVALID_ID
                || hasCanonicalArtifactPrefix(fileName, "barrel-", ResidentPersistentFormat.BARREL_EXTENSION)
                || hasCanonicalArtifactPrefix(fileName, "live-", ResidentPersistentFormat.LIVE_DOCS_EXTENSION)
                || hasCanonicalArtifactPrefix(
                        fileName,
                        "doc-key-",
                        ResidentPersistentFormat.DOCUMENT_KEY_INDEX_EXTENSION)
                || hasCanonicalArtifactPrefix(
                        fileName,
                        "key-filter-",
                        ResidentPersistentFormat.DOCUMENT_KEY_FILTER_EXTENSION)
                || hasCanonicalArtifactPrefix(
                        fileName,
                        "local-lexicon-",
                        ResidentPersistentFormat.LOCAL_LEXICON_EXTENSION)
                || hasCanonicalArtifactPrefix(
                        fileName,
                        ResidentPersistentFieldTermLookupSidecarReference.FILE_PREFIX,
                        ResidentPersistentFieldTermLookupSidecarReference.FILE_EXTENSION)
                || hasCanonicalArtifactPrefix(
                        fileName,
                        "positions-",
                        ResidentPersistentFormat.POSITIONS_EXTENSION)
                || isSkipDirectoryFileName(fileName);
    }

    private static boolean hasCanonicalArtifactPrefix(
            final String fileName,
            final String prefix,
            final String suffix) {
        final int suffixIndex = fileName.indexOf(suffix);
        if (suffixIndex < 0) {
            return false;
        }
        final String targetName = fileName.substring(0, suffixIndex + suffix.length());
        return parseTwoPart(targetName, prefix, suffix).length != 0;
    }

    private static Staleness staleness(
            final Path path,
            final ResidentPersistentCleanupOptions options,
            final Instant now,
            final StalenessProbe stalenessProbe) {
        try {
            final FileTime lastModifiedTime = stalenessProbe.lastModifiedTime(path);
            final Instant threshold = now.minus(options.staleTemporaryFileAge());
            if (!lastModifiedTime.toInstant().isAfter(threshold)) {
                return STALE;
            }
            return RECENT;
        } catch (final IOException exception) {
            return METADATA_FAILED;
        }
    }

    private static boolean looksKernelLike(final String fileName) {
        return fileName.startsWith("manifest-")
                || fileName.startsWith("barrel-")
                || fileName.startsWith("live-")
                || fileName.startsWith("doc-key-")
                || fileName.startsWith("key-filter-")
                || fileName.startsWith("local-lexicon-")
                || fileName.startsWith(ResidentPersistentFieldTermLookupSidecarReference.FILE_PREFIX)
                || fileName.startsWith("positions-")
                || fileName.startsWith("skip-")
                || fileName.startsWith("CURRENT")
                || fileName.endsWith(ResidentPersistentFormat.MANIFEST_EXTENSION)
                || fileName.endsWith(ResidentPersistentFormat.BARREL_EXTENSION)
                || fileName.endsWith(ResidentPersistentFormat.LIVE_DOCS_EXTENSION)
                || fileName.endsWith(ResidentPersistentFormat.DOCUMENT_KEY_INDEX_EXTENSION)
                || fileName.endsWith(ResidentPersistentFormat.DOCUMENT_KEY_FILTER_EXTENSION)
                || fileName.endsWith(ResidentPersistentFormat.LOCAL_LEXICON_EXTENSION)
                || fileName.endsWith(ResidentPersistentFieldTermLookupSidecarReference.FILE_EXTENSION)
                || fileName.endsWith(ResidentPersistentFormat.POSITIONS_EXTENSION)
                || fileName.contains(ResidentPersistentFormat.SKIP_DIRECTORY_EXTENSION_PREFIX)
                || fileName.contains(".gdb");
    }

    private static long parseManifestGeneration(final String fileName) {
        if (!fileName.startsWith("manifest-") || !fileName.endsWith(ResidentPersistentFormat.MANIFEST_EXTENSION)) {
            return INVALID_ID;
        }
        final String number = fileName.substring(
                "manifest-".length(),
                fileName.length() - ResidentPersistentFormat.MANIFEST_EXTENSION.length());
        return parseCanonicalNonNegativeLong(number);
    }

    private static long[] parseTwoPart(
            final String fileName,
            final String prefix,
            final String suffix) {
        if (!fileName.startsWith(prefix) || !fileName.endsWith(suffix)) {
            return NO_TWO_PART_IDENTITY;
        }
        final String body = fileName.substring(prefix.length(), fileName.length() - suffix.length());
        final int separator = body.indexOf('-');
        if (separator <= 0 || separator == body.length() - 1 || body.indexOf('-', separator + 1) >= 0) {
            return NO_TWO_PART_IDENTITY;
        }
        final long first = parseCanonicalNonNegativeLong(body.substring(0, separator));
        final long second = parseCanonicalNonNegativeLong(body.substring(separator + 1));
        if (first == INVALID_ID || second == INVALID_ID) {
            return NO_TWO_PART_IDENTITY;
        }
        return new long[] {first, second};
    }

    private static long parseCanonicalNonNegativeLong(final String text) {
        if (text.isEmpty()) {
            return INVALID_ID;
        }
        if (text.length() > 1 && text.charAt(0) == '0') {
            return INVALID_ID;
        }
        for (int index = 0; index < text.length(); index++) {
            final char ch = text.charAt(index);
            if (ch < '0' || ch > '9') {
                return INVALID_ID;
            }
        }
        try {
            return Long.parseLong(text);
        } catch (final NumberFormatException exception) {
            return INVALID_ID;
        }
    }

    private static boolean isSkipDirectoryFileName(final String fileName) {
        try {
            ResidentPersistentFormat.parseSkipDirectoryFileName(fileName);
            return true;
        } catch (final IllegalArgumentException exception) {
            return false;
        }
    }

    interface Deleter {

        boolean deleteIfExists(Path path) throws IOException;
    }

    interface StalenessProbe {

        FileTime lastModifiedTime(Path path) throws IOException;
    }

    private record FileInfo(Path path, String fileName, boolean regular, boolean directory, long size) {

        private FileInfo {
            path = Objects.requireNonNull(path, "path");
            fileName = Objects.requireNonNull(fileName, "fileName");
        }
    }

    private record Owner(long barrelId, long barrelGeneration) {
    }

    private record Staleness(boolean stale, boolean metadataFailed) {
    }

    private record Retention(
            List<Long> retainedGenerations,
            Set<String> retainedFileNames,
            Set<Owner> retainedOwners) {
    }

    private static final class ResultBuilder {

        private final long currentGeneration;
        private final List<Long> retainedManifestGenerations;
        private final ResidentPersistentCleanupOptions options;
        private final HashMap<String, Integer> deletedCategories;
        private final HashMap<String, Integer> skippedCategories;
        private final ArrayList<String> deletedNames;
        private final ArrayList<String> failedNames;
        private final ArrayList<String> retryNames;
        private final ArrayList<String> unknownNames;
        private int retainedFileCount;
        private int obsoleteCandidateCount;
        private int deletedFileCount;
        private int skippedFileCount;
        private int failedDeleteCount;
        private int retryCandidateCount;
        private int unknownFileCount;
        private int suspiciousUnknownFileCount;
        private int staleTempDeletedCount;
        private int abandonedArtifactDeletedCount;
        private int metadataFailureCount;
        private long bytesDeleted;
        private long bytesRetained;
        private int warningCount;
        private int infoLogCount;
        private int warningLogCount;

        private ResultBuilder(
                final long currentGeneration,
                final List<Long> retainedManifestGenerations,
                final ResidentPersistentCleanupOptions options) {
            this.currentGeneration = currentGeneration;
            this.retainedManifestGenerations = retainedManifestGenerations;
            this.options = options;
            this.deletedCategories = new HashMap<>();
            this.skippedCategories = new HashMap<>();
            this.deletedNames = new ArrayList<>();
            this.failedNames = new ArrayList<>();
            this.retryNames = new ArrayList<>();
            this.unknownNames = new ArrayList<>();
        }

        private void computeRetainedBytes(final List<FileInfo> files, final Retention retention) {
            for (final FileInfo file : files) {
                if (file.regular && retention.retainedFileNames.contains(file.fileName)) {
                    this.bytesRetained = Math.addExact(this.bytesRetained, file.size);
                } else if (file.regular && retainedOwnerBoundAuxiliary(file, retention)) {
                    this.bytesRetained = Math.addExact(this.bytesRetained, file.size);
                }
            }
        }

        private boolean retainedOwnerBoundAuxiliary(final FileInfo file, final Retention retention) {
            final long[] candidateFilter = parseTwoPart(
                    file.fileName,
                    "key-filter-",
                    ResidentPersistentFormat.DOCUMENT_KEY_FILTER_EXTENSION);
            if (candidateFilter.length != 0) {
                return this.options.retainAuxiliaryCandidateFilters()
                        && retention.retainedOwners.contains(new Owner(candidateFilter[0], candidateFilter[1]));
            }
            final long[] localLexicon = parseTwoPart(
                    file.fileName,
                    "local-lexicon-",
                    ResidentPersistentFormat.LOCAL_LEXICON_EXTENSION);
            if (localLexicon.length != 0) {
                return retention.retainedOwners.contains(new Owner(localLexicon[0], localLexicon[1]));
            }
            final long[] fieldTermLookup = parseTwoPart(
                    file.fileName,
                    ResidentPersistentFieldTermLookupSidecarReference.FILE_PREFIX,
                    ResidentPersistentFieldTermLookupSidecarReference.FILE_EXTENSION);
            return fieldTermLookup.length != 0
                    && retention.retainedOwners.contains(new Owner(fieldTermLookup[0], fieldTermLookup[1]));
        }

        private void deleteCandidate(
                final FileInfo file,
                final String category,
                final ResidentPersistentCleanupOptions cleanupOptions,
                final Deleter deleter) {
            this.obsoleteCandidateCount++;
            if (cleanupOptions.dryRun()) {
                skip("dryRun." + category);
                return;
            }
            try {
                final boolean deleted = deleter.deleteIfExists(file.path);
                if (deleted) {
                    this.deletedFileCount++;
                    this.bytesDeleted = Math.addExact(this.bytesDeleted, file.size);
                    increment(this.deletedCategories, category);
                    addBounded(this.deletedNames, file.fileName);
                } else {
                    skip("missing." + category);
                }
            } catch (final IOException | SecurityException exception) {
                this.failedDeleteCount++;
                this.retryCandidateCount++;
                addBounded(this.failedNames, file.fileName);
                addBounded(this.retryNames, file.fileName);
            }
        }

        private void deleteTemporary(
                final FileInfo file,
                final ResidentPersistentCleanupOptions cleanupOptions,
                final Deleter deleter) {
            final int beforeDeleted = this.deletedFileCount;
            deleteCandidate(file, "temporary", cleanupOptions, deleter);
            if (!cleanupOptions.dryRun() && this.deletedFileCount > beforeDeleted) {
                this.staleTempDeletedCount++;
            }
        }

        private void deleteStagingDirectory(
                final FileInfo file,
                final ResidentPersistentCleanupOptions cleanupOptions,
                final Deleter deleter) {
            this.obsoleteCandidateCount++;
            if (cleanupOptions.dryRun()) {
                skip("dryRun.staging");
                return;
            }
            try {
                final boolean deleted = deleteKnownStagingDirectory(file.path, deleter);
                if (deleted) {
                    this.deletedFileCount++;
                    this.abandonedArtifactDeletedCount++;
                    increment(this.deletedCategories, "staging");
                    addBounded(this.deletedNames, file.fileName);
                } else {
                    skip("missing.staging");
                }
            } catch (final IOException | SecurityException exception) {
                this.failedDeleteCount++;
                this.retryCandidateCount++;
                addBounded(this.failedNames, file.fileName);
                addBounded(this.retryNames, file.fileName);
            }
        }

        private static boolean deleteKnownStagingDirectory(
                final Path directory,
                final Deleter deleter) throws IOException {
            final String directoryName = directory.getFileName().toString();
            final String expectedChildName = directoryName.substring(0, directoryName.indexOf(".stage-"));
            final ResidentPersistentBarrelFileName owner =
                    ResidentPersistentFormat.parseBarrelFileName(expectedChildName);
            boolean deletedAny = false;
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
                for (final Path child : stream) {
                    if (!isExpectedStagingChild(expectedChildName, owner, child.getFileName().toString())) {
                        throw new IOException("Resident staging directory contains an unexpected child.");
                    }
                    deletedAny |= deleter.deleteIfExists(child);
                }
            }
            deletedAny |= deleter.deleteIfExists(directory);
            return deletedAny;
        }

        private static boolean isExpectedStagingChild(
                final String expectedBarrelFileName,
                final ResidentPersistentBarrelFileName owner,
                final String childFileName) {
            if (expectedBarrelFileName.equals(childFileName)) {
                return true;
            }
            if (ResidentPersistentFormat.positionsFileName(owner.barrelId(), owner.barrelGeneration())
                    .equals(childFileName)) {
                return true;
            }
            if (ResidentPersistentFieldTermLookupSidecarReference.fileName(
                    owner.barrelId(),
                    owner.barrelGeneration()).equals(childFileName)) {
                return true;
            }
            try {
                final ResidentPersistentSkipDirectoryFileName skip =
                        ResidentPersistentFormat.parseSkipDirectoryFileName(childFileName);
                return skip.barrelId() == owner.barrelId() && skip.barrelGeneration() == owner.barrelGeneration();
            } catch (final IllegalArgumentException exception) {
                return false;
            }
        }

        private void skip(final String category) {
            this.skippedFileCount++;
            increment(this.skippedCategories, category);
        }

        private void metadataFailure(final String fileName, final String category) {
            this.metadataFailureCount++;
            this.skippedFileCount++;
            increment(this.skippedCategories, "metadataUnavailable." + category);
            addBounded(this.unknownNames, fileName);
        }

        private void ordinaryUnknown(final String fileName, final Logger logger) {
            this.unknownFileCount++;
            this.skippedFileCount++;
            addBounded(this.unknownNames, fileName);
            if (logger.isLoggable(Level.INFO) && this.infoLogCount < this.options.maxReportedFileNames()) {
                this.infoLogCount++;
                logger.log(Level.INFO, "Unknown file preserved during resident cleanup: {0}", fileName);
            }
        }

        private void suspiciousUnknown(final String fileName, final Logger logger) {
            this.suspiciousUnknownFileCount++;
            this.skippedFileCount++;
            this.warningCount++;
            addBounded(this.unknownNames, fileName);
            if (logger.isLoggable(Level.WARNING) && this.warningLogCount < this.options.maxReportedFileNames()) {
                this.warningLogCount++;
                logger.log(Level.WARNING, "Suspicious kernel-like file preserved during resident cleanup: {0}", fileName);
            }
        }

        private ResidentPersistentCleanupResult toResult() {
            return new ResidentPersistentCleanupResult(
                    this.currentGeneration,
                    this.retainedManifestGenerations,
                    this.retainedManifestGenerations.size(),
                    this.retainedFileCount,
                    this.obsoleteCandidateCount,
                    this.deletedFileCount,
                    this.skippedFileCount,
                    this.failedDeleteCount,
                    this.retryCandidateCount,
                    this.unknownFileCount,
                    this.suspiciousUnknownFileCount,
                    this.staleTempDeletedCount,
                    this.abandonedArtifactDeletedCount,
                    this.metadataFailureCount,
                    this.bytesDeleted,
                    this.bytesRetained,
                    this.warningCount,
                    this.options.dryRun(),
                    this.deletedCategories,
                    this.skippedCategories,
                    this.deletedNames,
                    this.failedNames,
                    this.retryNames,
                    this.unknownNames);
        }

        private void addBounded(final ArrayList<String> target, final String fileName) {
            if (target.size() < this.options.maxReportedFileNames()) {
                target.add(fileName);
            }
        }

        private static void increment(final HashMap<String, Integer> counts, final String category) {
            counts.merge(category, 1, Integer::sum);
        }
    }
}
