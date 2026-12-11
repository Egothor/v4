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
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.egothor.kernel.api.exception.CorruptBarrelException;

/**
 * Internal read-only resident persistent storage accounting for B9 evidence work.
 */
final class ResidentPersistentStorageAccounting {

    private static final String WRITE_LOCK_FILE_NAME = "WRITE.lock";
    private static final String TEMPORARY_EXTENSION = ".tmp";
    private static final String BARREL_STAGE_MARKER = ".gdbb.stage-";
    private static final long INVALID_ID = -1L;
    private static final long[] NO_TWO_PART_IDENTITY = new long[0];

    private ResidentPersistentStorageAccounting() {
    }

    /**
     * Builds a read-only storage accounting report for a resident persistent storage root.
     *
     * <p>The scan observes top-level directory entries and uses {@code CURRENT} plus manifest-only
     * retained generations as the authority for active and retained classification. The operation
     * does not delete, repair, publish, rename, materialize sidecars, or change logical visibility.</p>
     *
     * @param storageRoot resident persistent storage root
     * @return immutable storage accounting report
     * @throws IOException if the storage root or required generation-pointer metadata cannot be read
     * @throws NullPointerException if {@code storageRoot} is {@code null}
     */
    static ResidentPersistentStorageReport account(final Path storageRoot) throws IOException {
        return account(
                storageRoot,
                ResidentPersistentResourceBounds.unboundedInternal(),
                ResidentPersistentStorageReportOptions.defaults());
    }

    static ResidentPersistentStorageReport account(
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentStorageReportOptions options) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(options, "options");

        final ResidentPersistentCurrentPointer current = ResidentPersistentCurrentPointerReader.read(storageRoot);
        final List<FileInfo> files = scan(storageRoot, options.followSymbolicLinks());
        final Retention retention = buildRetention(storageRoot, bounds, current, files, options);
        final ReportBuilder builder = new ReportBuilder(current.manifestGeneration(), retention.retainedGenerations,
                options);
        for (final FileInfo file : files) {
            classify(file, retention, builder);
        }
        return builder.toReport();
    }

    private static List<FileInfo> scan(final Path storageRoot, final boolean followSymbolicLinks) throws IOException {
        final ArrayList<FileInfo> files = new ArrayList<>();
        final LinkOption[] linkOptions = followSymbolicLinks ? new LinkOption[0]
                : new LinkOption[] {LinkOption.NOFOLLOW_LINKS};
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(storageRoot)) {
            for (final Path path : stream) {
                final String fileName = path.getFileName().toString();
                try {
                    final BasicFileAttributes attributes =
                            Files.readAttributes(path, BasicFileAttributes.class, linkOptions);
                    final boolean regular = attributes.isRegularFile();
                    final boolean directory = attributes.isDirectory();
                    final long size = regular ? attributes.size() : 0L;
                    files.add(new FileInfo(path, fileName, regular, directory, size, false));
                } catch (final IOException | SecurityException exception) {
                    files.add(new FileInfo(path, fileName, false, false, 0L, true));
                }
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
            final ResidentPersistentStorageReportOptions options) throws IOException {
        final ArrayList<ManifestInfo> manifestsByGeneration = new ArrayList<>();
        for (final FileInfo file : files) {
            if (file.regular) {
                final long generation = parseManifestGeneration(file.fileName);
                if (generation != INVALID_ID) {
                    manifestsByGeneration.add(new ManifestInfo(generation, file));
                }
            }
        }

        final HashSet<String> activeFileNames = new HashSet<>();
        final HashSet<String> retainedFileNames = new HashSet<>();
        final HashSet<Owner> activeOwners = new HashSet<>();
        final HashSet<Owner> retainedOwners = new HashSet<>();
        final ArrayList<Long> retainedGenerations = new ArrayList<>();
        activeFileNames.add(ResidentPersistentFormat.CURRENT_FILE_NAME);
        activeFileNames.add(current.manifestFileName());

        final long minimumRetainedGeneration = Math.max(
                0L,
                current.manifestGeneration() - options.retainPreviousManifestGenerations());
        for (long generation = minimumRetainedGeneration; generation <= current.manifestGeneration(); generation++) {
            final FileInfo manifestInfo = findManifestInfo(manifestsByGeneration, generation);
            if (manifestInfo == null) {
                continue;
            }
            final ResidentPersistentManifestFile manifestFile;
            try {
                manifestFile = ResidentPersistentManifestReader.readManifestOnly(
                        manifestInfo.path,
                        storageRoot,
                        bounds);
            } catch (final IOException | CorruptBarrelException | IllegalArgumentException | ArithmeticException
                    exception) {
                throw new CorruptBarrelException(
                        "Retained manifest generation cannot be read for storage accounting.",
                        exception);
            }
            retainedGenerations.add(Long.valueOf(generation));
            final boolean active = generation == current.manifestGeneration();
            addManifestReferences(manifestInfo.fileName, manifestFile.manifest(), active, activeFileNames,
                    retainedFileNames, activeOwners, retainedOwners);
        }
        if (!retainedGenerations.contains(Long.valueOf(current.manifestGeneration()))) {
            throw new CorruptBarrelException("Storage accounting could not retain the current manifest generation.");
        }
        return new Retention(
                List.copyOf(retainedGenerations),
                Set.copyOf(activeFileNames),
                Set.copyOf(retainedFileNames),
                Set.copyOf(activeOwners),
                Set.copyOf(retainedOwners));
    }

    private static FileInfo findManifestInfo(final List<ManifestInfo> manifestsByGeneration, final long generation) {
        for (final ManifestInfo manifestInfo : manifestsByGeneration) {
            if (manifestInfo.generation == generation) {
                return manifestInfo.fileInfo;
            }
        }
        return null;
    }

    private static void addManifestReferences(
            final String manifestFileName,
            final ResidentPersistentManifest manifest,
            final boolean active,
            final Set<String> activeFileNames,
            final Set<String> retainedFileNames,
            final Set<Owner> activeOwners,
            final Set<Owner> retainedOwners) {
        final Set<String> fileNames = active ? activeFileNames : retainedFileNames;
        final Set<Owner> owners = active ? activeOwners : retainedOwners;
        fileNames.add(manifestFileName);
        for (final ResidentPersistentManifestEntry entry : manifest.entries()) {
            fileNames.add(entry.barrelFileName());
            fileNames.add(entry.liveDocsFileName());
            if (entry.hasDocumentKeyIndexFileReference()) {
                fileNames.add(entry.documentKeyIndexFileReference().fileName());
            }
            if (entry.hasMandatoryLocalLexiconFileReference()) {
                fileNames.add(entry.mandatoryLocalLexiconFileReference().fileName());
            }
            if (entry.hasPositionsFileReference()) {
                fileNames.add(entry.positionsFileReference().fileName());
            }
            for (final ResidentPersistentSkipDirectoryFileReference reference :
                    entry.skipDirectoryFileReferencesCopy()) {
                fileNames.add(reference.fileName());
            }
            owners.add(new Owner(entry.barrelId(), entry.barrelGeneration()));
        }
    }

    private static void classify(
            final FileInfo file,
            final Retention retention,
            final ReportBuilder builder) {
        if (file.unreadable) {
            final ResidentPersistentFileFamily family = kernelLikeFamily(file.fileName, file.directory);
            builder.add(file, family, ResidentPersistentFileClassification.UNREADABLE, "metadata-unreadable");
            return;
        }
        if (retention.activeFileNames.contains(file.fileName)) {
            builder.add(file, knownFamily(file.fileName, file.directory),
                    ResidentPersistentFileClassification.ACTIVE_MANIFEST_REFERENCED, "active-reference");
            return;
        }
        if (retention.retainedFileNames.contains(file.fileName)) {
            builder.add(file, knownFamily(file.fileName, file.directory),
                    ResidentPersistentFileClassification.RETAINED_MANIFEST_REFERENCED, "retained-reference");
            return;
        }
        if (WRITE_LOCK_FILE_NAME.equals(file.fileName)) {
            builder.add(file, ResidentPersistentFileFamily.WRITE_LOCK,
                    ResidentPersistentFileClassification.CONTROL, "writer-lock-control");
            return;
        }
        final Classification canonical = classifyCanonicalKernelFile(file, retention);
        if (canonical != null) {
            builder.add(file, canonical.family, canonical.classification, canonical.diagnosticCode);
            return;
        }
        if (isKnownTemporaryFile(file.fileName) && file.regular) {
            builder.add(file, ResidentPersistentFileFamily.TEMPORARY_PUBLICATION,
                    ResidentPersistentFileClassification.TEMPORARY_PUBLICATION, "known-temporary");
            return;
        }
        if (isKnownStagingDirectory(file.fileName) && file.directory) {
            builder.add(file, ResidentPersistentFileFamily.STAGING_DIRECTORY_OR_ARTIFACT,
                    ResidentPersistentFileClassification.STAGING_ARTIFACT, "known-staging");
            return;
        }
        if (looksKernelLike(file.fileName)) {
            builder.add(file, ResidentPersistentFileFamily.SUSPICIOUS_UNKNOWN,
                    ResidentPersistentFileClassification.SUSPICIOUS_UNKNOWN, "kernel-like-unknown");
            return;
        }
        builder.add(file, ResidentPersistentFileFamily.UNKNOWN,
                ResidentPersistentFileClassification.UNKNOWN, "ordinary-unknown");
    }

    private static Classification classifyCanonicalKernelFile(final FileInfo file, final Retention retention) {
        if (!file.regular) {
            return null;
        }
        if (parseManifestGeneration(file.fileName) != INVALID_ID) {
            return obsolete(ResidentPersistentFileFamily.MANIFEST, "obsolete-manifest");
        }
        if (parseTwoPart(file.fileName, "barrel-", ResidentPersistentFormat.BARREL_EXTENSION).length != 0) {
            return obsolete(ResidentPersistentFileFamily.BARREL_GDBB, "obsolete-barrel");
        }
        if (parseTwoPart(file.fileName, "live-", ResidentPersistentFormat.LIVE_DOCS_EXTENSION).length != 0) {
            return obsolete(ResidentPersistentFileFamily.LIVEDOCS_GDBLD, "obsolete-livedocs");
        }
        if (parseTwoPart(file.fileName, "doc-key-", ResidentPersistentFormat.DOCUMENT_KEY_INDEX_EXTENSION).length != 0) {
            return obsolete(ResidentPersistentFileFamily.DOCUMENT_KEY_INDEX_GDBDK, "obsolete-document-key-index");
        }
        final long[] candidateFilter =
                parseTwoPart(file.fileName, "key-filter-", ResidentPersistentFormat.DOCUMENT_KEY_FILTER_EXTENSION);
        if (candidateFilter.length != 0) {
            return ownerBoundClassification(
                    ResidentPersistentFileFamily.DOCUMENT_KEY_FILTER_GDBKF,
                    new Owner(candidateFilter[0], candidateFilter[1]),
                    retention,
                    "candidate-filter");
        }
        final long[] localLexicon =
                parseTwoPart(file.fileName, "local-lexicon-", ResidentPersistentFormat.LOCAL_LEXICON_EXTENSION);
        if (localLexicon.length != 0) {
            return ownerBoundClassification(
                    ResidentPersistentFileFamily.LOCAL_LEXICON_GDBLX,
                    new Owner(localLexicon[0], localLexicon[1]),
                    retention,
                    "owner-bound-local-lexicon");
        }
        final long[] fieldTermLookup = parseTwoPart(
                file.fileName,
                ResidentPersistentFieldTermLookupSidecarReference.FILE_PREFIX,
                ResidentPersistentFieldTermLookupSidecarReference.FILE_EXTENSION);
        if (fieldTermLookup.length != 0) {
            return ownerBoundClassification(
                    ResidentPersistentFileFamily.FIELD_TERM_LOOKUP_GDBFTK,
                    new Owner(fieldTermLookup[0], fieldTermLookup[1]),
                    retention,
                    "field-term-lookup");
        }
        if (parseTwoPart(file.fileName, "positions-", ResidentPersistentFormat.POSITIONS_EXTENSION).length != 0) {
            return obsolete(ResidentPersistentFileFamily.POSITIONS_GDBPOS, "obsolete-positions");
        }
        if (isSkipDirectoryFileName(file.fileName)) {
            return obsolete(ResidentPersistentFileFamily.SKIP_DIRECTORY_GDBSK, "obsolete-skip-directory");
        }
        return null;
    }

    private static Classification ownerBoundClassification(
            final ResidentPersistentFileFamily family,
            final Owner owner,
            final Retention retention,
            final String diagnosticPrefix) {
        if (retention.activeOwners.contains(owner)) {
            return new Classification(
                    family,
                    ResidentPersistentFileClassification.AUXILIARY_ACTIVE_OWNER,
                    diagnosticPrefix + ".active-owner");
        }
        if (retention.retainedOwners.contains(owner)) {
            return new Classification(
                    family,
                    ResidentPersistentFileClassification.AUXILIARY_RETAINED_OWNER,
                    diagnosticPrefix + ".retained-owner");
        }
        return obsolete(family, diagnosticPrefix + ".obsolete-owner");
    }

    private static Classification obsolete(final ResidentPersistentFileFamily family, final String diagnosticCode) {
        return new Classification(family, ResidentPersistentFileClassification.OBSOLETE_KNOWN, diagnosticCode);
    }

    private static ResidentPersistentFileFamily knownFamily(final String fileName, final boolean directory) {
        if (ResidentPersistentFormat.CURRENT_FILE_NAME.equals(fileName)) {
            return ResidentPersistentFileFamily.CURRENT_POINTER;
        }
        final ResidentPersistentFileFamily family = canonicalFamily(fileName);
        if (family != null) {
            return family;
        }
        return kernelLikeFamily(fileName, directory);
    }

    private static ResidentPersistentFileFamily kernelLikeFamily(final String fileName, final boolean directory) {
        final ResidentPersistentFileFamily family = canonicalFamily(fileName);
        if (family != null) {
            return family;
        }
        if (isKnownTemporaryFile(fileName)) {
            return ResidentPersistentFileFamily.TEMPORARY_PUBLICATION;
        }
        if (directory && isKnownStagingDirectory(fileName)) {
            return ResidentPersistentFileFamily.STAGING_DIRECTORY_OR_ARTIFACT;
        }
        if (looksKernelLike(fileName)) {
            return ResidentPersistentFileFamily.SUSPICIOUS_UNKNOWN;
        }
        return ResidentPersistentFileFamily.UNKNOWN;
    }

    private static ResidentPersistentFileFamily canonicalFamily(final String fileName) {
        if (parseManifestGeneration(fileName) != INVALID_ID) {
            return ResidentPersistentFileFamily.MANIFEST;
        }
        if (parseTwoPart(fileName, "barrel-", ResidentPersistentFormat.BARREL_EXTENSION).length != 0) {
            return ResidentPersistentFileFamily.BARREL_GDBB;
        }
        if (parseTwoPart(fileName, "live-", ResidentPersistentFormat.LIVE_DOCS_EXTENSION).length != 0) {
            return ResidentPersistentFileFamily.LIVEDOCS_GDBLD;
        }
        if (parseTwoPart(fileName, "doc-key-", ResidentPersistentFormat.DOCUMENT_KEY_INDEX_EXTENSION).length != 0) {
            return ResidentPersistentFileFamily.DOCUMENT_KEY_INDEX_GDBDK;
        }
        if (parseTwoPart(fileName, "key-filter-", ResidentPersistentFormat.DOCUMENT_KEY_FILTER_EXTENSION).length != 0) {
            return ResidentPersistentFileFamily.DOCUMENT_KEY_FILTER_GDBKF;
        }
        if (parseTwoPart(fileName, "local-lexicon-", ResidentPersistentFormat.LOCAL_LEXICON_EXTENSION).length != 0) {
            return ResidentPersistentFileFamily.LOCAL_LEXICON_GDBLX;
        }
        if (parseTwoPart(
                fileName,
                ResidentPersistentFieldTermLookupSidecarReference.FILE_PREFIX,
                ResidentPersistentFieldTermLookupSidecarReference.FILE_EXTENSION).length != 0) {
            return ResidentPersistentFileFamily.FIELD_TERM_LOOKUP_GDBFTK;
        }
        if (parseTwoPart(fileName, "positions-", ResidentPersistentFormat.POSITIONS_EXTENSION).length != 0) {
            return ResidentPersistentFileFamily.POSITIONS_GDBPOS;
        }
        if (isSkipDirectoryFileName(fileName)) {
            return ResidentPersistentFileFamily.SKIP_DIRECTORY_GDBSK;
        }
        return null;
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
                || hasCanonicalArtifactPrefix(fileName, "positions-", ResidentPersistentFormat.POSITIONS_EXTENSION)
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
        try {
            return ResidentPersistentFormat.parseManifestFileName(fileName).manifestGeneration();
        } catch (final IllegalArgumentException exception) {
            return INVALID_ID;
        }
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

    private record FileInfo(
            Path path,
            String fileName,
            boolean regular,
            boolean directory,
            long size,
            boolean unreadable) {

        private FileInfo {
            path = Objects.requireNonNull(path, "path");
            fileName = Objects.requireNonNull(fileName, "fileName");
            if (size < 0L) {
                throw new IllegalArgumentException("size must be non-negative: " + size);
            }
        }
    }

    private record Owner(long barrelId, long barrelGeneration) {
    }

    private record ManifestInfo(long generation, FileInfo fileInfo) {
    }

    private record Classification(
            ResidentPersistentFileFamily family,
            ResidentPersistentFileClassification classification,
            String diagnosticCode) {
    }

    private record Retention(
            List<Long> retainedGenerations,
            Set<String> activeFileNames,
            Set<String> retainedFileNames,
            Set<Owner> activeOwners,
            Set<Owner> retainedOwners) {
    }

    private static final class ReportBuilder {

        private final long currentGeneration;
        private final List<Long> retainedManifestGenerations;
        private final ResidentPersistentStorageReportOptions options;
        private final EnumMap<ResidentPersistentFileFamily, MutableSummary> summariesByFamily;
        private final EnumMap<ResidentPersistentFileClassification, MutableSummary> summariesByClassification;
        private final ArrayList<ResidentPersistentStorageFileEntry> fileEntries;
        private int totalFileCount;
        private long totalBytes;
        private long activeBytes;
        private long retainedBytes;
        private long obsoleteBytes;
        private long auxiliaryBytes;
        private long temporaryOrStagingBytes;
        private long unknownBytes;
        private long suspiciousUnknownBytes;
        private int skippedUnreadableFileCount;

        private ReportBuilder(
                final long currentGeneration,
                final List<Long> retainedManifestGenerations,
                final ResidentPersistentStorageReportOptions options) {
            this.currentGeneration = currentGeneration;
            this.retainedManifestGenerations = List.copyOf(retainedManifestGenerations);
            this.options = options;
            this.summariesByFamily = new EnumMap<>(ResidentPersistentFileFamily.class);
            this.summariesByClassification = new EnumMap<>(ResidentPersistentFileClassification.class);
            this.fileEntries = new ArrayList<>(Math.min(16, options.maxReportedFileEntries()));
        }

        private void add(
                final FileInfo file,
                final ResidentPersistentFileFamily family,
                final ResidentPersistentFileClassification classification,
                final String diagnosticCode) {
            this.totalFileCount++;
            this.totalBytes = Math.addExact(this.totalBytes, file.size);
            increment(this.summariesByFamily, family, file.size);
            increment(this.summariesByClassification, classification, file.size);
            switch (classification) {
                case ACTIVE_MANIFEST_REFERENCED -> this.activeBytes = Math.addExact(this.activeBytes, file.size);
                case RETAINED_MANIFEST_REFERENCED -> this.retainedBytes = Math.addExact(this.retainedBytes, file.size);
                case AUXILIARY_ACTIVE_OWNER, AUXILIARY_RETAINED_OWNER ->
                        this.auxiliaryBytes = Math.addExact(this.auxiliaryBytes, file.size);
                case OBSOLETE_KNOWN -> this.obsoleteBytes = Math.addExact(this.obsoleteBytes, file.size);
                case TEMPORARY_PUBLICATION, STAGING_ARTIFACT ->
                        this.temporaryOrStagingBytes = Math.addExact(this.temporaryOrStagingBytes, file.size);
                case UNKNOWN -> this.unknownBytes = Math.addExact(this.unknownBytes, file.size);
                case SUSPICIOUS_UNKNOWN ->
                        this.suspiciousUnknownBytes = Math.addExact(this.suspiciousUnknownBytes, file.size);
                case UNREADABLE -> this.skippedUnreadableFileCount++;
                case CONTROL -> {
                    // Control files are counted by family and total bytes only.
                }
            }
            if (this.options.includeFileEntries()
                    && this.fileEntries.size() < this.options.maxReportedFileEntries()) {
                this.fileEntries.add(new ResidentPersistentStorageFileEntry(
                        file.fileName,
                        family,
                        classification,
                        file.size,
                        diagnosticCode));
            }
        }

        private ResidentPersistentStorageReport toReport() {
            return new ResidentPersistentStorageReport(
                    this.currentGeneration,
                    this.retainedManifestGenerations,
                    this.totalFileCount,
                    this.totalBytes,
                    immutableSummaries(this.summariesByFamily),
                    immutableSummaries(this.summariesByClassification),
                    this.activeBytes,
                    this.retainedBytes,
                    this.obsoleteBytes,
                    this.auxiliaryBytes,
                    this.temporaryOrStagingBytes,
                    this.unknownBytes,
                    this.suspiciousUnknownBytes,
                    this.skippedUnreadableFileCount,
                    this.fileEntries);
        }

        private static <E extends Enum<E>> void increment(
                final EnumMap<E, MutableSummary> target,
                final E key,
                final long bytes) {
            MutableSummary summary = target.get(key);
            if (summary == null) {
                summary = new MutableSummary();
                target.put(key, summary);
            }
            summary.fileCount++;
            summary.bytes = Math.addExact(summary.bytes, bytes);
        }

        private static <E extends Enum<E>> Map<E, ResidentPersistentStorageFamilySummary> immutableSummaries(
                final EnumMap<E, MutableSummary> source) {
            final HashMap<E, ResidentPersistentStorageFamilySummary> result = new HashMap<>(source.size());
            for (final Map.Entry<E, MutableSummary> entry : source.entrySet()) {
                result.put(entry.getKey(), entry.getValue().toImmutable());
            }
            return Map.copyOf(result);
        }
    }

    private static final class MutableSummary {

        private int fileCount;
        private long bytes;

        private ResidentPersistentStorageFamilySummary toImmutable() {
            return new ResidentPersistentStorageFamilySummary(this.fileCount, this.bytes);
        }
    }
}
