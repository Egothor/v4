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
import java.util.Set;
import org.junit.jupiter.api.Test;

final class ResidentB9EvidenceBundleReportTest {

    private static final int PROFILE_VERSION = 1;
    private static final String PROFILE_ID = "CLEANUP_HEAVY_STORAGE";
    private static final String REPOSITORY_COMMIT = "b1e80e03021549dc91d4f3110f7b3dbd406badc7";

    @Test
    void evidenceBundleRequiresProfileKindAndVersion() {
        assertThrows(NullPointerException.class, () -> new ResidentB9EvidenceBundleReport.Metadata(
                "bundle",
                null,
                PROFILE_ID,
                PROFILE_VERSION,
                ResidentB9EvidenceBundleReport.EvidenceClassification.MILESTONE_EVIDENCE_CONTRACT,
                "ResidentB9StorageProfileReport",
                "storage-overhead",
                "codex",
                REPOSITORY_COMMIT,
                "ResidentStorageOverheadBenchmark",
                "storageOverhead",
                "b9h4-storage-overhead.txt",
                ResidentB9EvidenceBundleReport.EvidenceStatus.CONTRACT_ONLY));
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9EvidenceBundleReport.Metadata(
                "bundle",
                ResidentB9EvidenceBundleReport.EvidenceKind.STORAGE_OVERHEAD_ACCOUNTING,
                PROFILE_ID,
                0,
                ResidentB9EvidenceBundleReport.EvidenceClassification.MILESTONE_EVIDENCE_CONTRACT,
                "ResidentB9StorageProfileReport",
                "storage-overhead",
                "codex",
                REPOSITORY_COMMIT,
                "ResidentStorageOverheadBenchmark",
                "storageOverhead",
                "b9h4-storage-overhead.txt",
                ResidentB9EvidenceBundleReport.EvidenceStatus.CONTRACT_ONLY));
    }

    @Test
    void evidenceReportFailsClosedForProductionQualificationClaims() {
        final ResidentB9EvidenceBundleReport report = evidenceReport(List.of(), List.of());

        assertFalse(report.productionQualificationClaim());
        assertEquals("NO_PRODUCTION_QUALIFICATION_CLAIM", report.productionQualificationStatus());
        assertTrue(report.stableSummary().contains("evidenceClassification=MILESTONE_EVIDENCE_CONTRACT\n"));
        assertTrue(report.stableSummary().contains("productionQualificationStatus=NO_PRODUCTION_QUALIFICATION_CLAIM\n"));
    }

    @Test
    void commandLogRejectsUnsafeMetadata() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9EvidenceBundleReport.CommandLog(
                "gradlew --password=secret",
                ResidentB9EvidenceBundleReport.WorkingDirectoryPolicy.REPOSITORY_ROOT_RELATIVE,
                ":kernel-resident:jmh",
                PROFILE_ID,
                PROFILE_VERSION,
                List.of("-prof gc"),
                List.of("result.txt"),
                "EXIT_0",
                "NOT_CAPTURED_FOR_CONTRACT",
                "NOT_CAPTURED_FOR_CONTRACT",
                List.of()));
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9EvidenceBundleReport.CommandLog(
                "gradlew test",
                ResidentB9EvidenceBundleReport.WorkingDirectoryPolicy.REPOSITORY_ROOT_RELATIVE,
                ":kernel-resident:jmh",
                PROFILE_ID,
                PROFILE_VERSION,
                List.of("-prof gc"),
                List.of("/tmp/result.txt"),
                "EXIT_0",
                "NOT_CAPTURED_FOR_CONTRACT",
                "NOT_CAPTURED_FOR_CONTRACT",
                List.of()));
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9EvidenceBundleReport.CommandLog(
                "gradlew jmh --out=C:/Users/operator/result.txt",
                ResidentB9EvidenceBundleReport.WorkingDirectoryPolicy.REPOSITORY_ROOT_RELATIVE,
                ":kernel-resident:jmh",
                PROFILE_ID,
                PROFILE_VERSION,
                List.of("-prof gc"),
                List.of("result.txt"),
                "EXIT_0",
                "NOT_CAPTURED_FOR_CONTRACT",
                "NOT_CAPTURED_FOR_CONTRACT",
                List.of()));
    }

    @Test
    void environmentMetadataRejectsSecretLikeFields() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9EvidenceBundleReport.EnvironmentMetadata(
                "Linux",
                "6.0",
                "amd64",
                "manual-cpu-summary",
                "manual-ram-summary",
                "manual-storage-summary",
                "25",
                "OpenJDK",
                "G1",
                List.of("-Dapi_key=redacted"),
                "gradlew benchmark",
                REPOSITORY_COMMIT,
                "DIRTY_ALLOWED_FOR_CONTRACT",
                "NOT_USED_FOR_DETERMINISTIC_IDENTITY"));
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9EvidenceBundleReport.EnvironmentMetadata(
                "Windows",
                "11",
                "amd64",
                "manual-cpu-summary",
                "manual-ram-summary",
                "manual-storage-summary",
                "25",
                "OpenJDK",
                "G1",
                List.of("-Xmx2g"),
                "gradlew jmh --out=C:/Users/operator/result.txt",
                REPOSITORY_COMMIT,
                "DIRTY_ALLOWED_FOR_CONTRACT",
                "NOT_USED_FOR_DETERMINISTIC_IDENTITY"));
    }

    @Test
    void storageProfileReportIsBoundToEvidenceMetadata() {
        final ResidentB9EvidenceBundleReport report = evidenceReport(List.of(), List.of());

        assertEquals(PROFILE_ID, report.metadata().profileId());
        assertEquals(PROFILE_ID, report.storageProfileReport().profileId());
        assertEquals(PROFILE_VERSION, report.metadata().profileVersion());
        assertEquals(ResidentB9EvidenceBundleReport.EvidenceKind.STORAGE_OVERHEAD_ACCOUNTING,
                report.metadata().evidenceKind());
        assertEquals(46L, report.storageProfileReport().observedTopLevelRegularFileBytes());
    }

    @Test
    void stableSummaryUsesCanonicalOrdering() {
        final ResidentB9EvidenceBundleReport.Caveat caveatB = caveat(
                ResidentB9EvidenceBundleReport.CaveatSeverity.WARNING,
                "B_WARNING");
        final ResidentB9EvidenceBundleReport.Caveat caveatA = caveat(
                ResidentB9EvidenceBundleReport.CaveatSeverity.INFO,
                "A_INFO");

        final ResidentB9EvidenceBundleReport first = evidenceReport(
                List.of("z-result.txt", "a-result.txt"),
                List.of(caveatB, caveatA));
        final ResidentB9EvidenceBundleReport second = evidenceReport(
                List.of("a-result.txt", "z-result.txt"),
                List.of(caveatA, caveatB));

        assertEquals(first.stableSummary(), second.stableSummary());
        assertTrue(first.stableSummary().contains("outputFileNames=a-result.txt,z-result.txt\n"));
        assertTrue(first.stableSummary().contains("bundleCaveats=INFO:A_INFO:false,WARNING:B_WARNING:false\n"));
        assertTrue(first.stableSummary().contains(
                "sourceFixtureOrBenchmarkBinding=ResidentB9StorageProfileReport\n"));
        assertTrue(first.stableSummary().contains("createdBy=codex\n"));
        assertTrue(first.stableSummary().contains("commandStartTimestampPolicy=NOT_CAPTURED_FOR_CONTRACT\n"));
        assertTrue(first.stableSummary().contains("processorSummary=manual-cpu-summary\n"));
        assertTrue(first.stableSummary().contains("storageRootClassificationContext=profile-root:"
                + PROFILE_ID + "\n"));
        assertTrue(first.stableSummary().contains("fixtureClassification=SOURCE_ONLY_PROFILE_BOUND_STORAGE_FIXTURE\n"));
    }

    @Test
    void evidenceMetadataRejectsAbsoluteResultPaths() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9EvidenceBundleReport.Metadata(
                "bundle",
                ResidentB9EvidenceBundleReport.EvidenceKind.STORAGE_OVERHEAD_ACCOUNTING,
                PROFILE_ID,
                PROFILE_VERSION,
                ResidentB9EvidenceBundleReport.EvidenceClassification.MILESTONE_EVIDENCE_CONTRACT,
                "ResidentB9StorageProfileReport",
                "storage-overhead",
                "codex",
                REPOSITORY_COMMIT,
                "ResidentStorageOverheadBenchmark",
                "storageOverhead",
                "C:\\temp\\result.txt",
                ResidentB9EvidenceBundleReport.EvidenceStatus.CONTRACT_ONLY));
    }

    @Test
    void bundleRejectsMismatchedProfileBinding() {
        final ResidentB9EvidenceBundleReport.Metadata metadata = new ResidentB9EvidenceBundleReport.Metadata(
                "bundle",
                ResidentB9EvidenceBundleReport.EvidenceKind.STORAGE_OVERHEAD_ACCOUNTING,
                "MEDIUM_PERSISTENT",
                PROFILE_VERSION,
                ResidentB9EvidenceBundleReport.EvidenceClassification.MILESTONE_EVIDENCE_CONTRACT,
                "ResidentB9StorageProfileReport",
                "storage-overhead",
                "codex",
                REPOSITORY_COMMIT,
                "ResidentStorageOverheadBenchmark",
                "storageOverhead",
                "b9h4-storage-overhead.txt",
                ResidentB9EvidenceBundleReport.EvidenceStatus.CONTRACT_ONLY);

        assertThrows(IllegalArgumentException.class, () -> new ResidentB9EvidenceBundleReport(
                metadata,
                commandLog(List.of("result.txt"), List.of()),
                environmentMetadata(),
                storageProfileReport(),
                List.of()));
    }

    private static ResidentB9EvidenceBundleReport evidenceReport(
            final List<String> outputFileNames,
            final List<ResidentB9EvidenceBundleReport.Caveat> caveats) {
        return new ResidentB9EvidenceBundleReport(
                metadata(),
                commandLog(outputFileNames, caveats),
                environmentMetadata(),
                storageProfileReport(),
                caveats);
    }

    private static ResidentB9EvidenceBundleReport.Metadata metadata() {
        return new ResidentB9EvidenceBundleReport.Metadata(
                "b9h3-cleanup-heavy-storage",
                ResidentB9EvidenceBundleReport.EvidenceKind.STORAGE_OVERHEAD_ACCOUNTING,
                PROFILE_ID,
                PROFILE_VERSION,
                ResidentB9EvidenceBundleReport.EvidenceClassification.MILESTONE_EVIDENCE_CONTRACT,
                "ResidentB9StorageProfileReport",
                "storage-overhead",
                "codex",
                REPOSITORY_COMMIT,
                "ResidentStorageOverheadBenchmark",
                "storageOverhead",
                "b9h4-storage-overhead.txt",
                ResidentB9EvidenceBundleReport.EvidenceStatus.CONTRACT_ONLY);
    }

    private static ResidentB9EvidenceBundleReport.CommandLog commandLog(
            final List<String> outputFileNames,
            final List<ResidentB9EvidenceBundleReport.Caveat> caveats) {
        return new ResidentB9EvidenceBundleReport.CommandLog(
                "./gradlew --no-daemon kernel-resident-storage-overhead",
                ResidentB9EvidenceBundleReport.WorkingDirectoryPolicy.REPOSITORY_ROOT_RELATIVE,
                ":kernel-resident:jmh",
                PROFILE_ID,
                PROFILE_VERSION,
                List.of("-prof", "gc"),
                outputFileNames,
                "EXIT_0",
                "NOT_CAPTURED_FOR_CONTRACT",
                "NOT_CAPTURED_FOR_CONTRACT",
                caveats);
    }

    private static ResidentB9EvidenceBundleReport.EnvironmentMetadata environmentMetadata() {
        return new ResidentB9EvidenceBundleReport.EnvironmentMetadata(
                "Linux",
                "6.0",
                "amd64",
                "manual-cpu-summary",
                "manual-ram-summary",
                "manual-storage-summary",
                "25",
                "OpenJDK",
                "G1",
                List.of("-Xmx2g"),
                "./gradlew --no-daemon kernel-resident-storage-overhead",
                REPOSITORY_COMMIT,
                "DIRTY_ALLOWED_FOR_CONTRACT",
                "NOT_USED_FOR_DETERMINISTIC_IDENTITY");
    }

    private static ResidentB9EvidenceBundleReport.Caveat caveat(
            final ResidentB9EvidenceBundleReport.CaveatSeverity severity,
            final String code) {
        return new ResidentB9EvidenceBundleReport.Caveat(
                severity,
                code,
                "deterministic test caveat",
                false);
    }

    private static ResidentB9StorageProfileReport storageProfileReport() {
        return ResidentB9StorageProfileReport.bind(
                PROFILE_ID,
                PROFILE_VERSION,
                "STORAGE_PERSISTENCE",
                "SOURCE_FIXTURE_ONLY",
                "profile-root:" + PROFILE_ID,
                "deterministic B9h3 source fixture",
                Set.of(
                        ResidentB9StorageArtifactFamily.BARREL,
                        ResidentB9StorageArtifactFamily.LIVE_DOCS,
                        ResidentB9StorageArtifactFamily.MANIFEST,
                        ResidentB9StorageArtifactFamily.CURRENT),
                "SOURCE_ONLY_PROFILE_BOUND_STORAGE_FIXTURE",
                false,
                storageReport());
    }

    private static ResidentPersistentStorageReport storageReport() {
        final EnumMap<ResidentPersistentFileFamily, ResidentPersistentStorageFamilySummary> summariesByFamily =
                new EnumMap<>(ResidentPersistentFileFamily.class);
        summariesByFamily.put(ResidentPersistentFileFamily.BARREL_GDBB,
                new ResidentPersistentStorageFamilySummary(1, 11L));
        summariesByFamily.put(ResidentPersistentFileFamily.LIVEDOCS_GDBLD,
                new ResidentPersistentStorageFamilySummary(1, 13L));
        summariesByFamily.put(ResidentPersistentFileFamily.MANIFEST,
                new ResidentPersistentStorageFamilySummary(1, 17L));
        summariesByFamily.put(ResidentPersistentFileFamily.CURRENT_POINTER,
                new ResidentPersistentStorageFamilySummary(1, 5L));

        final EnumMap<ResidentPersistentFileClassification, ResidentPersistentStorageFamilySummary>
                summariesByClassification = new EnumMap<>(ResidentPersistentFileClassification.class);
        summariesByClassification.put(
                ResidentPersistentFileClassification.ACTIVE_MANIFEST_REFERENCED,
                new ResidentPersistentStorageFamilySummary(3, 41L));
        summariesByClassification.put(
                ResidentPersistentFileClassification.CONTROL,
                new ResidentPersistentStorageFamilySummary(1, 5L));

        return new ResidentPersistentStorageReport(
                1L,
                List.of(1L),
                4,
                46L,
                summariesByFamily,
                summariesByClassification,
                24L,
                17L,
                0L,
                0L,
                0L,
                0L,
                0L,
                0,
                List.of(
                        fileEntry("active.gdbb", ResidentPersistentFileFamily.BARREL_GDBB, 11L),
                        fileEntry("active.gdbld", ResidentPersistentFileFamily.LIVEDOCS_GDBLD, 13L),
                        fileEntry("manifest-1.gdbm", ResidentPersistentFileFamily.MANIFEST, 17L),
                        fileEntry("CURRENT", ResidentPersistentFileFamily.CURRENT_POINTER, 5L)));
    }

    private static ResidentPersistentStorageFileEntry fileEntry(
            final String fileName,
            final ResidentPersistentFileFamily family,
            final long bytes) {
        return new ResidentPersistentStorageFileEntry(
                fileName,
                family,
                family == ResidentPersistentFileFamily.CURRENT_POINTER
                        ? ResidentPersistentFileClassification.CONTROL
                        : ResidentPersistentFileClassification.ACTIVE_MANIFEST_REFERENCED,
                bytes,
                "fixture");
    }
}
