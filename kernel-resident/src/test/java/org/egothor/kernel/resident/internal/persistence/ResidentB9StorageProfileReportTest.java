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

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

final class ResidentB9StorageProfileReportTest {

    private static final int G11_PROFILE_VERSION = 1;
    private static final String SOURCE_FIXTURE_ONLY = "SOURCE_FIXTURE_ONLY";
    private static final String STORAGE_PERSISTENCE = "STORAGE_PERSISTENCE";
    private static final String FIXTURE_CLASSIFICATION = "SOURCE_ONLY_PROFILE_BOUND_STORAGE_FIXTURE";

    @Test
    void profileBoundReportCarriesG11MetadataWithoutProductionClaim() {
        final ResidentPersistentStorageReport storageReport = report(Set.of(
                ResidentPersistentFileFamily.BARREL_GDBB,
                ResidentPersistentFileFamily.LIVEDOCS_GDBLD,
                ResidentPersistentFileFamily.MANIFEST,
                ResidentPersistentFileFamily.CURRENT_POINTER,
                ResidentPersistentFileFamily.TEMPORARY_PUBLICATION,
                ResidentPersistentFileFamily.STAGING_DIRECTORY_OR_ARTIFACT,
                ResidentPersistentFileFamily.UNKNOWN,
                ResidentPersistentFileFamily.SUSPICIOUS_UNKNOWN));

        final ResidentB9StorageProfileReport profileReport = bind(
                "CLEANUP_HEAVY_STORAGE",
                Set.of(
                        ResidentB9StorageArtifactFamily.BARREL,
                        ResidentB9StorageArtifactFamily.LIVE_DOCS,
                        ResidentB9StorageArtifactFamily.MANIFEST,
                        ResidentB9StorageArtifactFamily.CURRENT,
                        ResidentB9StorageArtifactFamily.TEMPORARY,
                        ResidentB9StorageArtifactFamily.STAGING_DIRECTORY_OR_ARTIFACT,
                        ResidentB9StorageArtifactFamily.UNKNOWN,
                        ResidentB9StorageArtifactFamily.SUSPICIOUS_UNKNOWN),
                storageReport);

        assertEquals("CLEANUP_HEAVY_STORAGE", profileReport.profileId());
        assertEquals(G11_PROFILE_VERSION, profileReport.profileVersion());
        assertEquals(SOURCE_FIXTURE_ONLY, profileReport.evidenceClassification());
        assertFalse(profileReport.productionEvidenceClaim());
        assertTrue(profileReport.missingExpectedFamilies().isEmpty());
        assertEquals(storageReport.totalBytes(), profileReport.observedTopLevelRegularFileBytes());
        assertEquals("OBSERVED_TOP_LEVEL_REGULAR_FILE_BYTES", profileReport.observedByteScope());
    }

    @Test
    void storageFamilyMappingIsExplicitForNonIsomorphicEnums() {
        assertEquals(
                Set.of(
                        ResidentPersistentFileFamily.BARREL_GDBB,
                        ResidentPersistentFileFamily.LIVEDOCS_GDBLD,
                        ResidentPersistentFileFamily.DOCUMENT_KEY_INDEX_GDBDK,
                        ResidentPersistentFileFamily.DOCUMENT_KEY_FILTER_GDBKF,
                        ResidentPersistentFileFamily.LOCAL_LEXICON_GDBLX,
                        ResidentPersistentFileFamily.POSITIONS_GDBPOS,
                        ResidentPersistentFileFamily.FIELD_TERM_LOOKUP_GDBFTK,
                        ResidentPersistentFileFamily.SKIP_DIRECTORY_GDBSK,
                        ResidentPersistentFileFamily.MANIFEST,
                        ResidentPersistentFileFamily.CURRENT_POINTER,
                        ResidentPersistentFileFamily.TEMPORARY_PUBLICATION,
                        ResidentPersistentFileFamily.STAGING_DIRECTORY_OR_ARTIFACT,
                        ResidentPersistentFileFamily.WRITE_LOCK,
                        ResidentPersistentFileFamily.UNKNOWN,
                        ResidentPersistentFileFamily.SUSPICIOUS_UNKNOWN),
                ResidentB9StorageProfileReport.accountingFamilies(Set.of(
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
                        ResidentB9StorageArtifactFamily.SUSPICIOUS_UNKNOWN)));
    }

    @Test
    void missingExpectedCoverageIsReportedWithoutChangingStorageTotals() {
        final ResidentPersistentStorageReport storageReport = report(Set.of(
                ResidentPersistentFileFamily.BARREL_GDBB,
                ResidentPersistentFileFamily.DOCUMENT_KEY_INDEX_GDBDK));

        final ResidentB9StorageProfileReport profileReport = bind(
                "DOCUMENT_KEY_LOOKUP_SOURCE",
                Set.of(
                        ResidentB9StorageArtifactFamily.BARREL,
                        ResidentB9StorageArtifactFamily.DOCUMENT_KEY_INDEX,
                        ResidentB9StorageArtifactFamily.DOCUMENT_KEY_FILTER),
                storageReport);

        assertEquals(Set.of(ResidentPersistentFileFamily.DOCUMENT_KEY_FILTER_GDBKF),
                profileReport.missingExpectedFamilies());
        assertEquals(storageReport.totalBytes(), profileReport.storageReport().totalBytes());
    }

    @Test
    void profileBoundReportRejectsProductionEvidenceClassification() {
        assertThrows(IllegalArgumentException.class, () ->
                ResidentB9StorageProfileReport.bind(
                        "bad-production-claim",
                        G11_PROFILE_VERSION,
                        STORAGE_PERSISTENCE,
                        "B9_PRODUCTION_EVIDENCE_REQUIRED_LATER",
                        "profile-root:bad",
                        "invalid production evidence claim",
                        Set.of(ResidentB9StorageArtifactFamily.BARREL),
                        FIXTURE_CLASSIFICATION,
                        false,
                        report(Set.of(ResidentPersistentFileFamily.BARREL_GDBB))));
        assertThrows(IllegalArgumentException.class, () ->
                ResidentB9StorageProfileReport.bind(
                        "bad-production-claim",
                        G11_PROFILE_VERSION,
                        STORAGE_PERSISTENCE,
                        SOURCE_FIXTURE_ONLY,
                        "profile-root:bad",
                        "invalid production evidence claim",
                        Set.of(ResidentB9StorageArtifactFamily.BARREL),
                        FIXTURE_CLASSIFICATION,
                        true,
                        report(Set.of(ResidentPersistentFileFamily.BARREL_GDBB))));
    }

    @Test
    void profileBoundReportRejectsUnsafeFileEntries() {
        assertUnsafeFileName("/tmp/absolute-local-path");
        assertUnsafeFileName("C:\\tmp\\absolute-local-path");
        assertUnsafeFileName("\\\\server\\share\\absolute-local-path");
        assertUnsafeFileName("nested/path");
        assertUnsafeFileName("nested\\path");
        assertUnsafeFileName(".");
        assertUnsafeFileName("..");
        assertUnsafeFileName(" ");
        assertUnsafeFileName("contains\u0000control");
    }

    private static void assertUnsafeFileName(final String fileName) {
        assertThrows(IllegalArgumentException.class, () ->
                bind(
                        "MEDIUM_PERSISTENT",
                        Set.of(ResidentB9StorageArtifactFamily.UNKNOWN),
                        reportWithFileEntry(fileName)));
    }

    private static ResidentB9StorageProfileReport bind(
            final String profileId,
            final Set<ResidentB9StorageArtifactFamily> families,
            final ResidentPersistentStorageReport storageReport) {
        return ResidentB9StorageProfileReport.bind(
                profileId,
                G11_PROFILE_VERSION,
                STORAGE_PERSISTENCE,
                SOURCE_FIXTURE_ONLY,
                "profile-root:" + profileId,
                "deterministic B9h2 source fixture for " + profileId,
                families,
                FIXTURE_CLASSIFICATION,
                false,
                storageReport);
    }

    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    private static ResidentPersistentStorageReport report(final Set<ResidentPersistentFileFamily> families) {
        final EnumMap<ResidentPersistentFileFamily, ResidentPersistentStorageFamilySummary> summariesByFamily =
                new EnumMap<>(ResidentPersistentFileFamily.class);
        final EnumMap<ResidentPersistentFileClassification, ResidentPersistentStorageFamilySummary>
                summariesByClassification = new EnumMap<>(ResidentPersistentFileClassification.class);
        final java.util.ArrayList<ResidentPersistentStorageFileEntry> entries = new java.util.ArrayList<>();
        int fileCount = 0;
        long totalBytes = 0L;
        for (ResidentPersistentFileFamily family : families) {
            final long bytes = 10L + family.ordinal();
            final ResidentPersistentFileClassification classification = classification(family);
            summariesByFamily.put(family, new ResidentPersistentStorageFamilySummary(1, bytes));
            summariesByClassification.put(classification, new ResidentPersistentStorageFamilySummary(1, bytes));
            entries.add(new ResidentPersistentStorageFileEntry(
                    "fixture-" + family.name().toLowerCase(java.util.Locale.ROOT),
                    family,
                    classification,
                    bytes,
                    "fixture"));
            fileCount++;
            totalBytes += bytes;
        }
        return new ResidentPersistentStorageReport(
                1L,
                List.of(1L),
                fileCount,
                totalBytes,
                summariesByFamily,
                summariesByClassification,
                byteCount(summariesByFamily, ResidentPersistentFileFamily.BARREL_GDBB)
                        + byteCount(summariesByFamily, ResidentPersistentFileFamily.LIVEDOCS_GDBLD),
                byteCount(summariesByFamily, ResidentPersistentFileFamily.MANIFEST),
                0L,
                byteCount(summariesByFamily, ResidentPersistentFileFamily.DOCUMENT_KEY_FILTER_GDBKF),
                byteCount(summariesByFamily, ResidentPersistentFileFamily.TEMPORARY_PUBLICATION)
                        + byteCount(summariesByFamily, ResidentPersistentFileFamily.STAGING_DIRECTORY_OR_ARTIFACT),
                byteCount(summariesByFamily, ResidentPersistentFileFamily.UNKNOWN),
                byteCount(summariesByFamily, ResidentPersistentFileFamily.SUSPICIOUS_UNKNOWN),
                0,
                entries);
    }

    private static ResidentPersistentStorageReport reportWithFileEntry(final String fileName) {
        return new ResidentPersistentStorageReport(
                1L,
                List.of(1L),
                1,
                1L,
                Map.of(
                        ResidentPersistentFileFamily.UNKNOWN,
                        new ResidentPersistentStorageFamilySummary(1, 1L)),
                Map.of(
                        ResidentPersistentFileClassification.UNKNOWN,
                        new ResidentPersistentStorageFamilySummary(1, 1L)),
                0L,
                0L,
                0L,
                0L,
                0L,
                1L,
                0L,
                0,
                List.of(new ResidentPersistentStorageFileEntry(
                        fileName,
                        ResidentPersistentFileFamily.UNKNOWN,
                        ResidentPersistentFileClassification.UNKNOWN,
                        1L,
                        "ordinary-unknown")));
    }

    private static ResidentPersistentFileClassification classification(final ResidentPersistentFileFamily family) {
        return switch (family) {
            case TEMPORARY_PUBLICATION -> ResidentPersistentFileClassification.TEMPORARY_PUBLICATION;
            case STAGING_DIRECTORY_OR_ARTIFACT -> ResidentPersistentFileClassification.STAGING_ARTIFACT;
            case UNKNOWN -> ResidentPersistentFileClassification.UNKNOWN;
            case SUSPICIOUS_UNKNOWN -> ResidentPersistentFileClassification.SUSPICIOUS_UNKNOWN;
            case DOCUMENT_KEY_FILTER_GDBKF, LOCAL_LEXICON_GDBLX ->
                    ResidentPersistentFileClassification.AUXILIARY_ACTIVE_OWNER;
            default -> ResidentPersistentFileClassification.ACTIVE_MANIFEST_REFERENCED;
        };
    }

    private static long byteCount(
            final Map<ResidentPersistentFileFamily, ResidentPersistentStorageFamilySummary> summaries,
            final ResidentPersistentFileFamily family) {
        final ResidentPersistentStorageFamilySummary summary = summaries.get(family);
        if (summary == null) {
            return 0L;
        }
        return summary.bytes();
    }
}
