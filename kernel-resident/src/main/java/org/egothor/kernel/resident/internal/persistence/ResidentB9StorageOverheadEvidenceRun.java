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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Internal B9h4 selected storage-overhead milestone evidence runner.
 *
 * <p>The runner creates small deterministic resident-shaped storage roots, accounts them through
 * {@link ResidentPersistentStorageAccounting}, binds the reports to selected G11/B9 profile labels,
 * and writes deterministic UTF-8 text reports under a caller-supplied local artifact directory. The
 * generated reports are milestone evidence only and are not production qualification evidence.</p>
 */
final class ResidentB9StorageOverheadEvidenceRun {

    private static final int G11_PROFILE_VERSION = 1;
    private static final String PROFILE_FAMILY = "STORAGE_PERSISTENCE";
    private static final String SOURCE_FIXTURE_ONLY = "SOURCE_FIXTURE_ONLY";
    private static final String FIXTURE_CLASSIFICATION = "SOURCE_ONLY_PROFILE_BOUND_STORAGE_FIXTURE";
    private static final String RUN_LABEL = "b9h4-storage-overhead";
    private static final String CREATED_BY = "codex";
    private static final String NOT_APPLICABLE = "NOT_APPLICABLE";
    private static final String COMMAND_LABEL = "b9h4-storage-overhead-evidence-helper";
    private static final String OUTPUT_ROOT_LABEL = "kernel-resident-build-b9-evidence-b9h4";
    private static final String TIMESTAMP_POLICY = "NOT_USED_FOR_DETERMINISTIC_IDENTITY";
    private static final String DEFAULT_WORKTREE_CLEANLINESS = "WORKTREE_STATUS_NOT_CAPTURED";
    private static final int EVIDENCE_CLI_ARGUMENTS = 3;
    private static final List<SelectedProfile> SELECTED_PROFILES = List.of(
            new SelectedProfile(
                    "CLEANUP_HEAVY_STORAGE",
                    "profile-root:cleanup-heavy",
                    "cleanup-heavy source fixture with active retained obsolete temporary and unknown files",
                    "b9h4-cleanup-heavy-storage-storage-overhead.txt",
                    EnumSet.of(
                            ResidentB9StorageArtifactFamily.BARREL,
                            ResidentB9StorageArtifactFamily.LIVE_DOCS,
                            ResidentB9StorageArtifactFamily.DOCUMENT_KEY_INDEX,
                            ResidentB9StorageArtifactFamily.DOCUMENT_KEY_FILTER,
                            ResidentB9StorageArtifactFamily.LOCAL_LEXICON,
                            ResidentB9StorageArtifactFamily.POSITIONS,
                            ResidentB9StorageArtifactFamily.FIELD_TERM_LOOKUP,
                            ResidentB9StorageArtifactFamily.SKIP_DIRECTORY,
                            ResidentB9StorageArtifactFamily.MANIFEST,
                            ResidentB9StorageArtifactFamily.CURRENT,
                            ResidentB9StorageArtifactFamily.TEMPORARY,
                            ResidentB9StorageArtifactFamily.STAGING_DIRECTORY_OR_ARTIFACT,
                            ResidentB9StorageArtifactFamily.WRITE_LOCK,
                            ResidentB9StorageArtifactFamily.UNKNOWN,
                            ResidentB9StorageArtifactFamily.SUSPICIOUS_UNKNOWN)),
            new SelectedProfile(
                    "DOCUMENT_KEY_LOOKUP_SOURCE",
                    "persistent-fixture-root:document-key-lookup",
                    "document-key lookup source fixture for gdbdk and gdbkf accounting",
                    "b9h4-document-key-lookup-source-storage-overhead.txt",
                    EnumSet.of(
                            ResidentB9StorageArtifactFamily.BARREL,
                            ResidentB9StorageArtifactFamily.LIVE_DOCS,
                            ResidentB9StorageArtifactFamily.DOCUMENT_KEY_INDEX,
                            ResidentB9StorageArtifactFamily.DOCUMENT_KEY_FILTER,
                            ResidentB9StorageArtifactFamily.MANIFEST,
                            ResidentB9StorageArtifactFamily.CURRENT)));

    private ResidentB9StorageOverheadEvidenceRun() {
    }

    public static void main(final String[] args) throws IOException {
        Objects.requireNonNull(args, "args");
        if (args.length != EVIDENCE_CLI_ARGUMENTS) {
            throw new IllegalArgumentException("Expected arguments: <outputRoot> <repositoryCommit> "
                    + "<workingTreeCleanliness>");
        }
        writeSelectedEvidence(Path.of(args[0]), args[1], args[2]);
    }

    static Path defaultOutputRoot() {
        final Path rootRelative = Path.of("kernel-resident", "build", "b9-evidence", "b9h4");
        if (Files.isDirectory(Path.of("kernel-resident"))) {
            return rootRelative;
        }
        return Path.of("build", "b9-evidence", "b9h4");
    }

    static List<GeneratedArtifact> writeSelectedEvidence(
            final Path outputRoot,
            final String repositoryCommit) throws IOException {
        return writeSelectedEvidence(outputRoot, repositoryCommit, DEFAULT_WORKTREE_CLEANLINESS);
    }

    static List<GeneratedArtifact> writeSelectedEvidence(
            final Path outputRoot,
            final String repositoryCommit,
            final String workingTreeCleanliness) throws IOException {
        Objects.requireNonNull(outputRoot, "outputRoot");
        final String checkedCommit = requireSafeLabel(repositoryCommit, "repositoryCommit");
        final String checkedWorkingTreeCleanliness =
                requireSafeLabel(workingTreeCleanliness, "workingTreeCleanliness");
        final Path normalizedOutputRoot = outputRoot.normalize();
        final Path reportsRoot = normalizedOutputRoot.resolve("reports").normalize();
        final Path fixturesRoot = normalizedOutputRoot.resolve("fixtures").normalize();
        Files.createDirectories(reportsRoot);
        Files.createDirectories(fixturesRoot);

        final ArrayList<GeneratedArtifact> artifacts = new ArrayList<>(SELECTED_PROFILES.size());
        for (SelectedProfile profile : SELECTED_PROFILES) {
            final Path fixtureRoot = Files.createTempDirectory(fixturesRoot, profile.safeDirectoryPrefix());
            final ResidentPersistentStorageReport storageReport = switch (profile.profileId()) {
                case "CLEANUP_HEAVY_STORAGE" -> cleanupHeavyStorageReport(fixtureRoot);
                case "DOCUMENT_KEY_LOOKUP_SOURCE" -> documentKeyLookupReport(fixtureRoot);
                default -> throw new IllegalStateException("Unsupported B9h4 selected profile: "
                        + profile.profileId());
            };
            final ResidentB9StorageProfileReport profileReport = ResidentB9StorageProfileReport.bind(
                    profile.profileId(),
                    G11_PROFILE_VERSION,
                    PROFILE_FAMILY,
                    SOURCE_FIXTURE_ONLY,
                    profile.storageRootClassificationContext(),
                    profile.generatedFixtureDescription(),
                    Set.copyOf(profile.expectedStorageArtifactFamilies()),
                    FIXTURE_CLASSIFICATION,
                    false,
                    storageReport);
            final ResidentB9EvidenceBundleReport evidenceReport = evidenceReport(
                    profile,
                    checkedCommit,
                    checkedWorkingTreeCleanliness,
                    profileReport);
            final Path artifactPath = reportsRoot.resolve(evidenceReport.metadata().resultFileName()).normalize();
            if (!artifactPath.startsWith(reportsRoot)) {
                throw new IllegalArgumentException("Evidence result file must remain under the reports root.");
            }
            Files.writeString(
                    artifactPath,
                    evidenceReport.stableSummary(),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
            artifacts.add(new GeneratedArtifact(profile.profileId(), artifactPath, evidenceReport));
        }
        return List.copyOf(artifacts);
    }

    static List<String> selectedProfileIds() {
        final ArrayList<String> ids = new ArrayList<>(SELECTED_PROFILES.size());
        for (SelectedProfile profile : SELECTED_PROFILES) {
            ids.add(profile.profileId());
        }
        return List.copyOf(ids);
    }

    private static ResidentPersistentStorageReport cleanupHeavyStorageReport(final Path fixtureRoot)
            throws IOException {
        final ResidentPersistentManifestEntry retained =
                coreEntry(fixtureRoot, 3L, 0L, 2L, 17L, 12L);
        writeManifest(fixtureRoot, 2L, retained);
        final ResidentPersistentManifestEntry first =
                entryWithDocumentKeyIndex(fixtureRoot, 1L, 0L, 3L, 11L, 7L, 5L);
        final ResidentPersistentManifestEntry second =
                entryWithLexiconPositionsAndSkip(fixtureRoot, 2L, 0L, 3L, 13L, 9L, 6L, 8L, 12L);
        writeManifestCurrent(fixtureRoot, 3L, first, second);
        writeFile(fixtureRoot, ResidentPersistentFormat.documentKeyFilterFileName(1L, 0L), 4);
        writeFile(fixtureRoot, ResidentPersistentFormat.localLexiconFileName(1L, 0L), 10);
        writeFile(fixtureRoot, ResidentPersistentFieldTermLookupSidecarReference.fileName(1L, 0L), 12);
        writeFile(fixtureRoot, "WRITE.lock", 2);
        writeFile(fixtureRoot, ResidentPersistentFormat.CURRENT_FILE_NAME + ".tmp", 3);
        Files.createDirectory(fixtureRoot.resolve("barrel-7-0.gdbb.stage-abandoned"));
        writeFile(fixtureRoot, "ordinary-note.txt", 4);
        writeFile(fixtureRoot, ResidentPersistentFormat.barrelFileName(99L, 0L), 6);
        writeFile(fixtureRoot, "barrel-future.gdbb", 5);
        return ResidentPersistentStorageAccounting.account(fixtureRoot);
    }

    private static ResidentPersistentStorageReport documentKeyLookupReport(final Path fixtureRoot)
            throws IOException {
        final ResidentPersistentManifestEntry entry =
                entryWithDocumentKeyIndex(fixtureRoot, 1L, 0L, 1L, 11L, 7L, 5L);
        writeManifestCurrent(fixtureRoot, 1L, entry);
        writeFile(fixtureRoot, ResidentPersistentFormat.documentKeyFilterFileName(1L, 0L), 4);
        return ResidentPersistentStorageAccounting.account(fixtureRoot);
    }

    private static ResidentB9EvidenceBundleReport evidenceReport(
            final SelectedProfile profile,
            final String repositoryCommit,
            final String workingTreeCleanliness,
            final ResidentB9StorageProfileReport profileReport) {
        final ResidentB9EvidenceBundleReport.Metadata metadata =
                new ResidentB9EvidenceBundleReport.Metadata(
                        "b9h4-" + profile.profileId().toLowerCase(java.util.Locale.ROOT).replace('_', '-'),
                        ResidentB9EvidenceBundleReport.EvidenceKind.STORAGE_OVERHEAD_ACCOUNTING,
                        profile.profileId(),
                        G11_PROFILE_VERSION,
                        ResidentB9EvidenceBundleReport.EvidenceClassification
                                .SELECTED_STORAGE_OVERHEAD_MILESTONE_EVIDENCE,
                        "ResidentPersistentStorageAccounting",
                        RUN_LABEL,
                        CREATED_BY,
                        repositoryCommit,
                        NOT_APPLICABLE,
                        NOT_APPLICABLE,
                        profile.resultFileName(),
                        ResidentB9EvidenceBundleReport.EvidenceStatus.COMPLETED_MILESTONE_EVIDENCE);
        final ResidentB9EvidenceBundleReport.CommandLog commandLog =
                new ResidentB9EvidenceBundleReport.CommandLog(
                        COMMAND_LABEL,
                        ResidentB9EvidenceBundleReport.WorkingDirectoryPolicy.REPOSITORY_ROOT_RELATIVE,
                        NOT_APPLICABLE,
                        profile.profileId(),
                        G11_PROFILE_VERSION,
                        List.of("NO_JMH_PARAMETERS"),
                        List.of(profile.resultFileName()),
                        "EXIT_0",
                        TIMESTAMP_POLICY,
                        TIMESTAMP_POLICY,
                        List.of(caveat("COMMAND_METADATA_SUPPLIED", "Command metadata is source supplied")));
        final ResidentB9EvidenceBundleReport.EnvironmentMetadata environmentMetadata =
                new ResidentB9EvidenceBundleReport.EnvironmentMetadata(
                        "SUPPLIED_NOT_CAPTURED",
                        "SUPPLIED_NOT_CAPTURED",
                        "SUPPLIED_NOT_CAPTURED",
                        "SUPPLIED_NOT_CAPTURED",
                        "SUPPLIED_NOT_CAPTURED",
                        OUTPUT_ROOT_LABEL,
                        "SUPPLIED_NOT_CAPTURED",
                        "SUPPLIED_NOT_CAPTURED",
                        "SUPPLIED_NOT_CAPTURED",
                        List.of("NO_JVM_FLAGS_CAPTURED"),
                        COMMAND_LABEL,
                        repositoryCommit,
                        workingTreeCleanliness,
                        TIMESTAMP_POLICY);
        return new ResidentB9EvidenceBundleReport(
                metadata,
                commandLog,
                environmentMetadata,
                profileReport,
                List.of(
                        caveat("MILESTONE_ONLY", "Selected storage overhead milestone evidence only"),
                        caveat("NO_B9_CLOSURE", "B9h storage reports do not close B9"),
                        caveat("NO_PRODUCTION_QUALIFICATION", "B9h evidence is not production qualification"),
                        caveat("NO_CAPACITY_PLANNING_PROOF", "B9h evidence is not capacity-planning proof"),
                        caveat("SYNTHETIC_FILE_FAMILY_FIXTURE", "Deterministic source fixture file family coverage only"),
                        caveat("OBSERVED_TOP_LEVEL_BYTES", "Observed top level regular file bytes only")));
    }

    private static ResidentB9EvidenceBundleReport.Caveat caveat(final String code, final String message) {
        return new ResidentB9EvidenceBundleReport.Caveat(
                ResidentB9EvidenceBundleReport.CaveatSeverity.WARNING,
                code,
                message,
                false);
    }

    private static ResidentPersistentManifestFile writeManifestCurrent(
            final Path root,
            final long manifestGeneration,
            final ResidentPersistentManifestEntry... entries) throws IOException {
        final ResidentPersistentManifestFile manifest = writeManifest(root, manifestGeneration, entries);
        ResidentPersistentCurrentPointerWriter.write(root, new ResidentPersistentCurrentPointer(
                manifestGeneration,
                ResidentPersistentFormat.manifestFileName(manifestGeneration),
                manifest.fileLength(),
                manifest.fileChecksumCrc32c()), ResidentManifestPublicationPolicy.HOBBY_SINGLE_WRITER);
        return manifest;
    }

    private static ResidentPersistentManifestFile writeManifest(
            final Path root,
            final long manifestGeneration,
            final ResidentPersistentManifestEntry... entries) throws IOException {
        final ResidentPersistentManifest manifest = new ResidentPersistentManifest(
                manifestGeneration,
                manifestGeneration == 0L ? ResidentPersistentManifest.NO_BASE_GENERATION : manifestGeneration - 1L,
                nextBarrelId(entries),
                List.of(entries));
        final Path manifestPath = root.resolve(ResidentPersistentFormat.manifestFileName(manifestGeneration));
        ResidentPersistentManifestWriter.writeToFile(
                manifestPath,
                manifest,
                ResidentManifestPublicationPolicy.HOBBY_SINGLE_WRITER);
        return ResidentPersistentManifestReader.readManifestOnly(
                manifestPath,
                root,
                ResidentPersistentResourceBounds.unboundedInternal());
    }

    private static ResidentPersistentManifestEntry coreEntry(
            final Path root,
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration,
            final long barrelBytes,
            final long liveDocsBytes) throws IOException {
        final String barrelFileName = ResidentPersistentFormat.barrelFileName(barrelId, barrelGeneration);
        final String liveDocsFileName = ResidentPersistentFormat.liveDocsFileName(manifestGeneration, barrelId);
        writeFile(root, barrelFileName, barrelBytes);
        writeFile(root, liveDocsFileName, liveDocsBytes);
        return new ResidentPersistentManifestEntry(
                barrelId,
                barrelGeneration,
                1,
                1,
                0,
                barrelFileName,
                liveDocsFileName,
                barrelBytes,
                0L,
                liveDocsBytes,
                0L);
    }

    private static ResidentPersistentManifestEntry entryWithDocumentKeyIndex(
            final Path root,
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration,
            final long barrelBytes,
            final long liveDocsBytes,
            final long documentKeyIndexBytes) throws IOException {
        final ResidentPersistentManifestEntry core = coreEntry(
                root,
                barrelId,
                barrelGeneration,
                manifestGeneration,
                barrelBytes,
                liveDocsBytes);
        final String documentKeyIndexFileName =
                ResidentPersistentFormat.documentKeyIndexFileName(barrelId, barrelGeneration);
        writeFile(root, documentKeyIndexFileName, documentKeyIndexBytes);
        return new ResidentPersistentManifestEntry(
                core.barrelId(),
                core.barrelGeneration(),
                core.maxDoc(),
                core.liveCount(),
                core.deletedCount(),
                core.barrelFileName(),
                core.liveDocsFileName(),
                core.barrelFileLength(),
                core.barrelChecksumCrc32c(),
                core.liveDocsFileLength(),
                core.liveDocsChecksumCrc32c(),
                documentKeyIndexFileName,
                documentKeyIndexBytes,
                0L);
    }

    private static ResidentPersistentManifestEntry entryWithLexiconAndPositions(
            final Path root,
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration,
            final long barrelBytes,
            final long liveDocsBytes,
            final long localLexiconBytes,
            final long positionsBytes) throws IOException {
        final ResidentPersistentManifestEntry core = coreEntry(
                root,
                barrelId,
                barrelGeneration,
                manifestGeneration,
                barrelBytes,
                liveDocsBytes);
        final String localLexiconFileName = ResidentPersistentFormat.localLexiconFileName(barrelId, barrelGeneration);
        final String positionsFileName = ResidentPersistentFormat.positionsFileName(barrelId, barrelGeneration);
        writeFile(root, localLexiconFileName, localLexiconBytes);
        writeFile(root, positionsFileName, positionsBytes);
        return new ResidentPersistentManifestEntry(
                core.barrelId(),
                core.barrelGeneration(),
                core.maxDoc(),
                core.liveCount(),
                core.deletedCount(),
                core.barrelFileName(),
                core.liveDocsFileName(),
                core.barrelFileLength(),
                core.barrelChecksumCrc32c(),
                core.liveDocsFileLength(),
                core.liveDocsChecksumCrc32c(),
                null,
                0L,
                0L,
                localLexiconFileName,
                localLexiconBytes,
                0L,
                ResidentPersistentFormat.LOCAL_LEXICON_OWNER_BOUND_FORMAT_ID,
                ResidentPersistentLocalLexicon.MANDATORY_MANIFEST_REFERENCED_MODE,
                ResidentPersistentLocalLexicon.VERSION,
                positionsFileName,
                positionsBytes,
                0L,
                ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID,
                ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID,
                ResidentPersistentFormat.G5_POSITIONS_VERSION);
    }

    private static ResidentPersistentManifestEntry entryWithLexiconPositionsAndSkip(
            final Path root,
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration,
            final long barrelBytes,
            final long liveDocsBytes,
            final long localLexiconBytes,
            final long positionsBytes,
            final long skipBytes) throws IOException {
        final ResidentPersistentManifestEntry core = entryWithLexiconAndPositions(
                root,
                barrelId,
                barrelGeneration,
                manifestGeneration,
                barrelBytes,
                liveDocsBytes,
                localLexiconBytes,
                positionsBytes);
        final String skipFileName = ResidentPersistentFormat.skipDirectoryFileName(barrelId, barrelGeneration, 0);
        writeFile(root, skipFileName, skipBytes);
        final ResidentPersistentSkipDirectoryFileReference skipReference =
                new ResidentPersistentSkipDirectoryFileReference(
                        skipFileName,
                        barrelId,
                        barrelGeneration,
                        0,
                        4,
                        skipBytes,
                        ResidentPersistentIo.crc32c(root.resolve(skipFileName)),
                        ResidentPersistentFormat.G5_SKIP_DIRECTORY_FORMAT_ID,
                        ResidentPersistentFormat.G5_HIERARCHICAL_SKIP_DIRECTORY_LAYOUT_ID,
                        ResidentPersistentFormat.G5_SKIP_DIRECTORY_VERSION,
                        core.barrelFileLength(),
                        core.barrelChecksumCrc32c());
        return new ResidentPersistentManifestEntry(
                core.barrelId(),
                core.barrelGeneration(),
                core.maxDoc(),
                core.liveCount(),
                core.deletedCount(),
                core.barrelFileName(),
                core.liveDocsFileName(),
                core.barrelFileLength(),
                core.barrelChecksumCrc32c(),
                core.liveDocsFileLength(),
                core.liveDocsChecksumCrc32c(),
                null,
                0L,
                0L,
                core.localLexiconFileName(),
                core.localLexiconFileLength(),
                core.localLexiconChecksumCrc32c(),
                core.localLexiconFormatId(),
                core.localLexiconMode(),
                core.localLexiconVersion(),
                core.positionsFileName(),
                core.positionsFileLength(),
                core.positionsChecksumCrc32c(),
                core.positionsFormatId(),
                core.positionsLayoutId(),
                core.positionsVersion(),
                new ResidentPersistentSkipDirectoryFileReference[] {skipReference});
    }

    private static void writeFile(final Path root, final String fileName, final long bytes) throws IOException {
        final byte[] payload = new byte[Math.toIntExact(bytes)];
        for (int index = 0; index < payload.length; index++) {
            payload[index] = (byte) ('a' + (index % 26));
        }
        Files.write(root.resolve(fileName), payload);
    }

    private static long nextBarrelId(final ResidentPersistentManifestEntry[] entries) {
        long next = 0L;
        for (ResidentPersistentManifestEntry entry : entries) {
            next = Math.max(next, entry.barrelId() + 1L);
        }
        return next;
    }

    private static String requireSafeLabel(final String value, final String name) {
        final String checked = Objects.requireNonNull(value, name);
        if (checked.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        for (int index = 0; index < checked.length(); index++) {
            final char character = checked.charAt(index);
            final boolean alphaNumeric = (character >= 'A' && character <= 'Z')
                    || (character >= 'a' && character <= 'z')
                    || (character >= '0' && character <= '9');
            if (!alphaNumeric && character != '_' && character != '-' && character != '.') {
                throw new IllegalArgumentException(name + " must use a portable label alphabet.");
            }
        }
        return checked;
    }

    record GeneratedArtifact(
            String profileId,
            Path path,
            ResidentB9EvidenceBundleReport report) {

        GeneratedArtifact {
            profileId = requireSafeLabel(profileId, "profileId");
            path = Objects.requireNonNull(path, "path");
            report = Objects.requireNonNull(report, "report");
        }
    }

    private record SelectedProfile(
            String profileId,
            String storageRootClassificationContext,
            String generatedFixtureDescription,
            String resultFileName,
            Set<ResidentB9StorageArtifactFamily> expectedStorageArtifactFamilies) {

        private SelectedProfile {
            profileId = requireSafeLabel(profileId, "profileId");
            storageRootClassificationContext =
                    Objects.requireNonNull(storageRootClassificationContext, "storageRootClassificationContext");
            generatedFixtureDescription =
                    Objects.requireNonNull(generatedFixtureDescription, "generatedFixtureDescription");
            resultFileName = requireSafeLabel(resultFileName, "resultFileName");
            expectedStorageArtifactFamilies = Set.copyOf(expectedStorageArtifactFamilies);
        }

        private String safeDirectoryPrefix() {
            return this.profileId.toLowerCase(java.util.Locale.ROOT).replace('_', '-') + '-';
        }
    }
}
