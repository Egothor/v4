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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.ResidentPersistentCleanupOptions;
import org.egothor.kernel.resident.ResidentPersistentCleanupResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentStorageAccountingTest {

    @TempDir
    private Path tempDir;

    @Test
    void accountsActiveManifestReferencedCoreFiles() throws IOException {
        final ResidentPersistentManifestEntry entry = coreEntry(1L, 0L, 1L, 11L, 7L);
        final ResidentPersistentManifestFile manifest = writeManifestCurrent(1L, entry);

        final ResidentPersistentStorageReport report = ResidentPersistentStorageAccounting.account(this.tempDir);

        assertEquals(1L, report.currentGeneration());
        assertEquals(List.of(1L), report.retainedManifestGenerations());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.BARREL_GDBB).fileCount());
        assertEquals(11L, summary(report, ResidentPersistentFileFamily.BARREL_GDBB).bytes());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.LIVEDOCS_GDBLD).fileCount());
        assertEquals(7L, summary(report, ResidentPersistentFileFamily.LIVEDOCS_GDBLD).bytes());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.MANIFEST).fileCount());
        assertEquals(manifest.fileLength(), summary(report, ResidentPersistentFileFamily.MANIFEST).bytes());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.CURRENT_POINTER).fileCount());
        assertEquals(
                11L + 7L + manifest.fileLength() + Files.size(this.tempDir.resolve(
                        ResidentPersistentFormat.CURRENT_FILE_NAME)),
                report.activeBytes());
        assertEquals(0, report.obsoleteBytes());
        assertStorageNamesUnchanged(Set.of(
                entry.barrelFileName(),
                entry.liveDocsFileName(),
                manifest.manifest().manifestGeneration() == 1L
                        ? ResidentPersistentFormat.manifestFileName(1L)
                        : "unexpected",
                ResidentPersistentFormat.CURRENT_FILE_NAME));
    }

    @Test
    void classifiesAllResidentFamiliesAndUnknownBuckets() throws IOException {
        final ResidentPersistentManifestEntry first = entryWithDocumentKeyIndex(1L, 0L, 3L, 11L, 7L, 5L);
        final ResidentPersistentManifestEntry second = entryWithLexiconAndPositions(2L, 0L, 3L, 13L, 9L, 6L, 8L);
        writeManifestCurrent(3L, first, second);
        writeFile(ResidentPersistentFormat.documentKeyFilterFileName(1L, 0L), 4);
        writeFile(ResidentPersistentFormat.localLexiconFileName(1L, 0L), 10);
        writeFile(ResidentPersistentFieldTermLookupSidecarReference.fileName(1L, 0L), 12);
        writeFile("WRITE.lock", 2);
        writeFile(ResidentPersistentFormat.CURRENT_FILE_NAME + ".tmp", 3);
        Files.createDirectory(this.tempDir.resolve("barrel-7-0.gdbb.stage-abandoned"));
        writeFile("ordinary-note.txt", 4);
        writeFile("barrel-future.gdbb", 5);

        final ResidentPersistentStorageReport report = ResidentPersistentStorageAccounting.account(this.tempDir);

        assertEquals(2, summary(report, ResidentPersistentFileFamily.BARREL_GDBB).fileCount());
        assertEquals(2, summary(report, ResidentPersistentFileFamily.LIVEDOCS_GDBLD).fileCount());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.DOCUMENT_KEY_INDEX_GDBDK).fileCount());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.DOCUMENT_KEY_FILTER_GDBKF).fileCount());
        assertEquals(2, summary(report, ResidentPersistentFileFamily.LOCAL_LEXICON_GDBLX).fileCount());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.FIELD_TERM_LOOKUP_GDBFTK).fileCount());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.POSITIONS_GDBPOS).fileCount());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.WRITE_LOCK).fileCount());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.TEMPORARY_PUBLICATION).fileCount());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.STAGING_DIRECTORY_OR_ARTIFACT).fileCount());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.UNKNOWN).fileCount());
        assertEquals(1, summary(report, ResidentPersistentFileFamily.SUSPICIOUS_UNKNOWN).fileCount());
        assertEquals(26L, report.auxiliaryBytes());
        assertEquals(3L, report.temporaryOrStagingBytes());
        assertEquals(4L, report.unknownBytes());
        assertEquals(5L, report.suspiciousUnknownBytes());
        assertEquals(3, classificationSummary(
                report,
                ResidentPersistentFileClassification.AUXILIARY_ACTIVE_OWNER).fileCount());
        assertEquals(1, classificationSummary(
                report,
                ResidentPersistentFileClassification.CONTROL).fileCount());
        assertTrue(report.fileEntries().stream().anyMatch(entry ->
                "barrel-future.gdbb".equals(entry.fileName())
                        && entry.classification() == ResidentPersistentFileClassification.SUSPICIOUS_UNKNOWN));
    }

    @Test
    void diagnosticSummaryExplainsStorageAndValidationDepthBoundaries() throws IOException {
        final ResidentPersistentManifestEntry entry = coreEntry(1L, 0L, 3L, 11L, 7L);
        writeManifestCurrent(3L, entry);
        writeFile(ResidentPersistentFieldTermLookupSidecarReference.fileName(1L, 0L), 12);
        writeFile(ResidentPersistentFormat.CURRENT_FILE_NAME + ".tmp", 3);
        writeFile("operator-note.txt", 4);
        writeFile("barrel-future.gdbb", 5);

        final ResidentPersistentStorageReport report = ResidentPersistentStorageAccounting.account(this.tempDir);
        final ResidentPersistentStorageDiagnosticSummary summary =
                ResidentPersistentStorageDiagnosticSummary.from(report);

        assertEquals(
                ResidentPersistentStorageDiagnosticSummary.DiagnosticCode.ACTIVE_STATE_FROM_CURRENT_MANIFEST,
                summary.activeStateSource());
        assertEquals(
                ResidentPersistentStorageDiagnosticSummary.DiagnosticCode.DIRECTORY_SCAN_ACCOUNTING_ONLY,
                summary.directoryScanRole());
        assertEquals(
                ResidentPersistentStorageDiagnosticSummary.DiagnosticCode.STORAGE_BYTES_ONLY,
                summary.storageByteScope());
        assertEquals(
                ResidentPersistentStorageDiagnosticSummary.DiagnosticCode.RETAINED_RUNTIME_ACCOUNTING_SEPARATE,
                summary.runtimeAccountingScope());
        assertEquals(
                ResidentPersistentStorageDiagnosticSummary.DiagnosticCode.SHALLOW_REOPEN_VALIDATION,
                summary.normalReopenValidationDepth());
        assertEquals(
                ResidentPersistentStorageDiagnosticSummary.DiagnosticCode.STORAGE_ACCOUNTING_METADATA_VALIDATION,
                summary.storageAccountingValidationDepth());
        assertEquals(
                ResidentPersistentStorageDiagnosticSummary.DiagnosticCode.EXPLICIT_FSCK_VALIDATION_AVAILABLE,
                summary.explicitFsckValidationDepth());
        assertEquals(
                ResidentPersistentStorageDiagnosticSummary.DiagnosticCode.DEEP_VALIDATION_NOT_RUN,
                summary.deepValidationState());
        assertEquals(
                ResidentPersistentStorageDiagnosticSummary.DiagnosticCode.OPTIONAL_DERIVED_OWNER_BOUND,
                summary.fieldTermLookupSidecarRole());
        assertEquals(
                ResidentPersistentStorageDiagnosticSummary.DiagnosticCode.STORAGE_BYTES_ONLY,
                summary.fieldTermLookupByteScope());
        assertEquals(1, summary.fieldTermLookupSidecarFileCount());
        assertEquals(12L, summary.fieldTermLookupSidecarBytes());
        assertEquals(1, summary.temporaryOrStagingFileCount());
        assertEquals(3L, summary.temporaryOrStagingBytes());
        assertEquals(1, summary.unknownFileCount());
        assertEquals(4L, summary.unknownBytes());
        assertEquals(1, summary.suspiciousFileCount());
        assertEquals(5L, summary.suspiciousBytes());
        assertFalse(summary.fileEntryRowsTruncated());
        assertStorageNamesUnchanged(Set.of(
                entry.barrelFileName(),
                entry.liveDocsFileName(),
                ResidentPersistentFormat.manifestFileName(3L),
                ResidentPersistentFormat.CURRENT_FILE_NAME,
                ResidentPersistentFieldTermLookupSidecarReference.fileName(1L, 0L),
                ResidentPersistentFormat.CURRENT_FILE_NAME + ".tmp",
                "operator-note.txt",
                "barrel-future.gdbb"));
    }

    @Test
    void diagnosticSummaryReportsAccountingRowTruncationWithoutChangingTotals() throws IOException {
        final ResidentPersistentManifestEntry entry = coreEntry(1L, 0L, 1L, 11L, 7L);
        writeManifestCurrent(1L, entry);
        writeFile("operator-note.txt", 4);

        final ResidentPersistentStorageReport report = ResidentPersistentStorageAccounting.account(
                this.tempDir,
                ResidentPersistentResourceBounds.unboundedInternal(),
                ResidentPersistentStorageReportOptions.defaults().withoutFileEntries());
        final ResidentPersistentStorageDiagnosticSummary summary =
                ResidentPersistentStorageDiagnosticSummary.from(report);

        assertTrue(summary.fileEntryRowsTruncated());
        assertEquals(report.totalFileCount(), summary.activeManifestReferencedFileCount()
                + summary.unknownFileCount());
        assertEquals(report.activeBytes(), summary.activeManifestReferencedBytes());
        assertEquals(report.unknownBytes(), summary.unknownBytes());
    }

    @Test
    void distinguishesActiveRetainedObsoleteAndRetainedAuxiliaryFiles() throws IOException {
        final ResidentPersistentManifestEntry retained = coreEntry(1L, 0L, 0L, 11L, 7L);
        final ResidentPersistentManifestEntry active = coreEntry(2L, 0L, 1L, 13L, 9L);
        writeManifest(0L, retained);
        writeManifestCurrent(1L, active);
        writeFile(ResidentPersistentFormat.documentKeyFilterFileName(1L, 0L), 4);
        writeFile(ResidentPersistentFormat.barrelFileName(99L, 0L), 6);

        final ResidentPersistentStorageReport report = ResidentPersistentStorageAccounting.account(
                this.tempDir,
                ResidentPersistentResourceBounds.unboundedInternal(),
                ResidentPersistentStorageReportOptions.defaults().withRetainPreviousManifestGenerations(1));

        assertEquals(List.of(0L, 1L), report.retainedManifestGenerations());
        assertEquals(3, summary(report, ResidentPersistentFileFamily.BARREL_GDBB).fileCount());
        assertTrue(classificationSummary(
                report,
                ResidentPersistentFileClassification.ACTIVE_MANIFEST_REFERENCED).fileCount() > 0);
        assertTrue(report.retainedBytes() > 0L);
        assertEquals(6L, report.obsoleteBytes());
        assertEquals(4L, report.auxiliaryBytes());
        assertEquals(1, classificationSummary(
                report,
                ResidentPersistentFileClassification.AUXILIARY_RETAINED_OWNER).fileCount());
    }

    @Test
    void reportDoesNotDeleteRepairPublishOrChangeCurrent() throws IOException {
        final ResidentPersistentManifestEntry entry = coreEntry(1L, 0L, 1L, 11L, 7L);
        writeManifestCurrent(1L, entry);
        writeFile(ResidentPersistentFormat.barrelFileName(99L, 0L), 6);
        final Set<String> before = fileNames();

        final ResidentPersistentStorageReport report = ResidentPersistentStorageAccounting.account(this.tempDir);

        assertEquals(before, fileNames());
        assertEquals(1L, ResidentPersistentCurrentPointerReader.read(this.tempDir).manifestGeneration());
        assertEquals(6L, report.obsoleteBytes());
        assertTrue(Files.exists(this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(99L, 0L))));
    }

    @Test
    void accountingMatchesCleanupClassificationForSharedObsoleteCases() throws IOException {
        final ResidentPersistentManifestEntry active = coreEntry(1L, 0L, 1L, 11L, 7L);
        writeManifestCurrent(1L, active);
        writeFile(ResidentPersistentFormat.localLexiconFileName(99L, 0L), 6);
        writeFile(ResidentPersistentFieldTermLookupSidecarReference.fileName(98L, 0L), 5);
        writeFile(ResidentPersistentFormat.positionsFileName(100L, 0L), 8);

        final ResidentPersistentStorageReport report = ResidentPersistentStorageAccounting.account(this.tempDir);
        final ResidentPersistentCleanupResult cleanup = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                ResidentPersistentResourceBounds.unboundedInternal(),
                new ResidentPersistentCleanupOptions(true, 0, java.time.Duration.ZERO, 64, true),
                java.util.logging.Logger.getAnonymousLogger());

        assertEquals(19L, report.obsoleteBytes());
        assertEquals(1, cleanup.skippedFileCategories().get("dryRun.localLexicon"));
        assertEquals(1, cleanup.skippedFileCategories().get("dryRun.fieldTermLookup"));
        assertEquals(1, cleanup.skippedFileCategories().get("dryRun.positions"));
        assertTrue(Files.exists(this.tempDir.resolve(ResidentPersistentFormat.localLexiconFileName(99L, 0L))));
        assertTrue(Files.exists(this.tempDir.resolve(
                ResidentPersistentFieldTermLookupSidecarReference.fileName(98L, 0L))));
        assertTrue(Files.exists(this.tempDir.resolve(ResidentPersistentFormat.positionsFileName(100L, 0L))));
    }

    @Test
    void accountingAndCleanupClassifySkipDirectorySidecars() throws IOException {
        final ResidentPersistentManifestEntry active = entryWithSkipDirectory(1L, 0L, 1L, 11L, 7L, 12L);
        final String obsoleteSkip = ResidentPersistentFormat.skipDirectoryFileName(99L, 0L, 0);
        writeManifestCurrent(1L, active);
        writeFile(obsoleteSkip, 6);

        final ResidentPersistentStorageReport report = ResidentPersistentStorageAccounting.account(this.tempDir);
        final ResidentPersistentCleanupResult cleanup = ResidentPersistentCleanup.cleanup(
                this.tempDir,
                ResidentPersistentResourceBounds.unboundedInternal(),
                new ResidentPersistentCleanupOptions(true, 0, java.time.Duration.ZERO, 64, true),
                java.util.logging.Logger.getAnonymousLogger());

        assertEquals(2, summary(report, ResidentPersistentFileFamily.SKIP_DIRECTORY_GDBSK).fileCount());
        assertEquals(6L, report.obsoleteBytes());
        assertEquals(1, cleanup.skippedFileCategories().get("dryRun.skipDirectory"));
        assertTrue(Files.exists(this.tempDir.resolve(active.skipDirectoryFileReferencesCopy()[0].fileName())));
        assertTrue(Files.exists(this.tempDir.resolve(obsoleteSkip)));
    }

    @Test
    void corruptCurrentFailsClosedWithoutDirectoryGuessing() throws IOException {
        final ResidentPersistentManifestEntry entry = coreEntry(1L, 0L, 1L, 11L, 7L);
        writeManifestCurrent(1L, entry);
        Files.write(this.tempDir.resolve(ResidentPersistentFormat.CURRENT_FILE_NAME), new byte[] {1, 2, 3});
        writeFile(ResidentPersistentFormat.manifestFileName(99L), 12);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentStorageAccounting.account(this.tempDir));
    }

    @Test
    void boundedEntriesRemainDeterministicIndependentOfFilesystemOrder() throws IOException {
        final ResidentPersistentManifestEntry entry = coreEntry(1L, 0L, 1L, 11L, 7L);
        writeManifestCurrent(1L, entry);
        writeFile("z-ordinary.txt", 1);
        writeFile("a-ordinary.txt", 1);

        final ResidentPersistentStorageReport report = ResidentPersistentStorageAccounting.account(
                this.tempDir,
                ResidentPersistentResourceBounds.unboundedInternal(),
                ResidentPersistentStorageReportOptions.defaults());

        String previous = "";
        for (final ResidentPersistentStorageFileEntry fileEntry : report.fileEntries()) {
            assertTrue(previous.compareTo(fileEntry.fileName()) <= 0);
            previous = fileEntry.fileName();
        }
    }

    private ResidentPersistentManifestFile writeManifestCurrent(
            final long manifestGeneration,
            final ResidentPersistentManifestEntry... entries) throws IOException {
        final ResidentPersistentManifestFile manifest = writeManifest(manifestGeneration, entries);
        ResidentPersistentCurrentPointerWriter.write(this.tempDir, new ResidentPersistentCurrentPointer(
                manifestGeneration,
                ResidentPersistentFormat.manifestFileName(manifestGeneration),
                manifest.fileLength(),
                manifest.fileChecksumCrc32c()), policy());
        return manifest;
    }

    private ResidentPersistentManifestFile writeManifest(
            final long manifestGeneration,
            final ResidentPersistentManifestEntry... entries) throws IOException {
        final ResidentPersistentManifest manifest = new ResidentPersistentManifest(
                manifestGeneration,
                manifestGeneration == 0L ? ResidentPersistentManifest.NO_BASE_GENERATION : manifestGeneration - 1L,
                nextBarrelId(entries),
                List.of(entries));
        final Path manifestPath = this.tempDir.resolve(ResidentPersistentFormat.manifestFileName(manifestGeneration));
        ResidentPersistentManifestWriter.writeToFile(manifestPath, manifest, policy());
        return ResidentPersistentManifestReader.readManifestOnly(
                manifestPath,
                this.tempDir,
                ResidentPersistentResourceBounds.unboundedInternal());
    }

    private ResidentPersistentManifestEntry coreEntry(
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration,
            final long barrelBytes,
            final long liveDocsBytes) throws IOException {
        final String barrelFileName = ResidentPersistentFormat.barrelFileName(barrelId, barrelGeneration);
        final String liveDocsFileName = ResidentPersistentFormat.liveDocsFileName(manifestGeneration, barrelId);
        writeFile(barrelFileName, barrelBytes);
        writeFile(liveDocsFileName, liveDocsBytes);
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

    private ResidentPersistentManifestEntry entryWithDocumentKeyIndex(
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration,
            final long barrelBytes,
            final long liveDocsBytes,
            final long documentKeyIndexBytes) throws IOException {
        final ResidentPersistentManifestEntry core = coreEntry(
                barrelId,
                barrelGeneration,
                manifestGeneration,
                barrelBytes,
                liveDocsBytes);
        final String documentKeyIndexFileName =
                ResidentPersistentFormat.documentKeyIndexFileName(barrelId, barrelGeneration);
        writeFile(documentKeyIndexFileName, documentKeyIndexBytes);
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

    private ResidentPersistentManifestEntry entryWithLexiconAndPositions(
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration,
            final long barrelBytes,
            final long liveDocsBytes,
            final long localLexiconBytes,
            final long positionsBytes) throws IOException {
        final ResidentPersistentManifestEntry core = coreEntry(
                barrelId,
                barrelGeneration,
                manifestGeneration,
                barrelBytes,
                liveDocsBytes);
        final String localLexiconFileName = ResidentPersistentFormat.localLexiconFileName(barrelId, barrelGeneration);
        final String positionsFileName = ResidentPersistentFormat.positionsFileName(barrelId, barrelGeneration);
        writeFile(localLexiconFileName, localLexiconBytes);
        writeFile(positionsFileName, positionsBytes);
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

    private ResidentPersistentManifestEntry entryWithSkipDirectory(
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration,
            final long barrelBytes,
            final long liveDocsBytes,
            final long skipBytes) throws IOException {
        final ResidentPersistentManifestEntry core = coreEntry(
                barrelId,
                barrelGeneration,
                manifestGeneration,
                barrelBytes,
                liveDocsBytes);
        final String skipFileName = ResidentPersistentFormat.skipDirectoryFileName(barrelId, barrelGeneration, 0);
        writeFile(skipFileName, skipBytes);
        final ResidentPersistentSkipDirectoryFileReference skipReference =
                new ResidentPersistentSkipDirectoryFileReference(
                        skipFileName,
                        barrelId,
                        barrelGeneration,
                        0,
                        4,
                        skipBytes,
                        ResidentPersistentIo.crc32c(this.tempDir.resolve(skipFileName)),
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
                null,
                0L,
                0L,
                0,
                0,
                0,
                null,
                0L,
                0L,
                0,
                0,
                0,
                new ResidentPersistentSkipDirectoryFileReference[] {skipReference});
    }

    private void writeFile(final String fileName, final long bytes) throws IOException {
        final byte[] payload = new byte[Math.toIntExact(bytes)];
        for (int index = 0; index < payload.length; index++) {
            payload[index] = (byte) ('a' + (index % 26));
        }
        Files.write(this.tempDir.resolve(fileName), payload);
    }

    private Set<String> fileNames() throws IOException {
        final java.util.HashSet<String> names = new java.util.HashSet<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(this.tempDir)) {
            for (final Path path : stream) {
                names.add(path.getFileName().toString());
            }
        }
        return Set.copyOf(names);
    }

    private void assertStorageNamesUnchanged(final Set<String> expectedNames) throws IOException {
        assertEquals(expectedNames, fileNames());
    }

    private static ResidentPersistentStorageFamilySummary summary(
            final ResidentPersistentStorageReport report,
            final ResidentPersistentFileFamily family) {
        return report.summariesByFamily().getOrDefault(family, new ResidentPersistentStorageFamilySummary(0, 0L));
    }

    private static ResidentPersistentStorageFamilySummary classificationSummary(
            final ResidentPersistentStorageReport report,
            final ResidentPersistentFileClassification classification) {
        return report.summariesByClassification().getOrDefault(
                classification,
                new ResidentPersistentStorageFamilySummary(0, 0L));
    }

    private static long nextBarrelId(final ResidentPersistentManifestEntry[] entries) {
        long next = 0L;
        for (final ResidentPersistentManifestEntry entry : entries) {
            next = Math.max(next, entry.barrelId() + 1L);
        }
        return next;
    }

    private static ResidentManifestPublicationPolicy policy() {
        return ResidentManifestPublicationPolicy.HOBBY_SINGLE_WRITER;
    }
}
