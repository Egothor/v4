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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentB9ProductionEvidenceManifestTest {

    private static final String REPOSITORY_COMMIT = "929abec7353a45b0fa2ef815cb27daa0618436e5";
    private static final String ABC_SHA256 =
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    @TempDir
    private Path tempDir;

    @Test
    void stableManifestContainsRequiredFieldsAndClaimBoundary() {
        final ResidentB9ProductionEvidenceManifest manifest = manifest(
                ResidentB9ProductionEvidenceManifest.EvidenceClass.PRODUCTION_CANDIDATE_EVIDENCE,
                ResidentB9ProductionEvidenceManifest.WorkingTreeState.CLEAN,
                ResidentB9ProductionEvidenceManifest.DirtyTreePolicy.CLEAN_REQUIRED_FOR_PRODUCTION_CANDIDATE,
                List.of(artifact("reports/warm.json"), artifact("logs/command.log")));

        final String text = manifest.stableManifestText();

        assertFalse(manifest.productionQualificationClaim());
        assertTrue(text.contains("evidenceBundleVersion=1\n"));
        assertTrue(text.contains("evidenceClass=PRODUCTION_CANDIDATE_EVIDENCE\n"));
        assertTrue(text.contains("repositoryCommit=" + REPOSITORY_COMMIT + "\n"));
        assertTrue(text.contains("workingTreeState=CLEAN\n"));
        assertTrue(text.contains("dirtyTreePolicy=CLEAN_REQUIRED_FOR_PRODUCTION_CANDIDATE\n"));
        assertTrue(text.contains("profileId=MEDIUM_PERSISTENT\n"));
        assertTrue(text.contains("jmhMode=THROUGHPUT\n"));
        assertTrue(text.contains("warmupIterations=3\n"));
        assertTrue(text.contains("warmupTime=10s\n"));
        assertTrue(text.contains("measurementIterations=5\n"));
        assertTrue(text.contains("measurementTime=10s\n"));
        assertTrue(text.contains("forks=1\n"));
        assertTrue(text.contains("timeout=20m\n"));
        assertTrue(text.contains("profiler=gc\n"));
        assertTrue(text.contains("cacheState=WARM_CACHE_ONLY\n"));
        assertTrue(text.contains("retentionDecision=LOCAL_IGNORED_ONLY\n"));
        assertTrue(text.contains("productionQualificationClaim=false\n"));
        assertTrue(text.contains(
                "claimBoundaryStatement=B9 evidence bundles do not close B9 without final B9 production "
                        + "qualification review.\n"));
        assertTrue(text.contains("excludedClaim.0=No B9 closure."));
        assertTrue(text.contains("excludedClaim.1=No capacity-planning proof."));
    }

    @Test
    void productionCandidateRequiresCleanWorkingTree() {
        assertThrows(IllegalArgumentException.class, () -> manifest(
                ResidentB9ProductionEvidenceManifest.EvidenceClass.PRODUCTION_CANDIDATE_EVIDENCE,
                ResidentB9ProductionEvidenceManifest.WorkingTreeState.DIRTY_TRACKED_RECORDED,
                ResidentB9ProductionEvidenceManifest.DirtyTreePolicy.DIRTY_RECORDED_FOR_MILESTONE_ONLY,
                List.of(artifact("reports/warm.json"))));
    }

    @Test
    void productionCandidateRejectsContractOnlyStatus() {
        assertThrows(IllegalArgumentException.class, () -> manifestWithStatus(
                ResidentB9ProductionEvidenceManifest.EvidenceClass.PRODUCTION_CANDIDATE_EVIDENCE,
                ResidentB9ProductionEvidenceManifest.EvidenceStatus.CONTRACT_ONLY,
                ResidentB9ProductionEvidenceManifest.WorkingTreeState.CLEAN,
                ResidentB9ProductionEvidenceManifest.DirtyTreePolicy.CLEAN_REQUIRED_FOR_PRODUCTION_CANDIDATE,
                List.of(artifact("reports/warm.json"))));
    }

    @Test
    void milestoneEvidenceCanRecordDirtyTreeWithoutProductionClaim() {
        final ResidentB9ProductionEvidenceManifest manifest = manifest(
                ResidentB9ProductionEvidenceManifest.EvidenceClass.MILESTONE_EVIDENCE,
                ResidentB9ProductionEvidenceManifest.WorkingTreeState.DIRTY_UNTRACKED_RECORDED,
                ResidentB9ProductionEvidenceManifest.DirtyTreePolicy.DIRTY_RECORDED_FOR_MILESTONE_ONLY,
                List.of(artifact("reports/storage.txt")));

        assertFalse(manifest.productionQualificationClaim());
        assertTrue(manifest.stableManifestText().contains("evidenceClass=MILESTONE_EVIDENCE\n"));
        assertTrue(manifest.stableManifestText().contains("workingTreeState=DIRTY_UNTRACKED_RECORDED\n"));
    }

    @Test
    void artifactPathsMustBeRelativeAndRedacted() {
        assertThrows(IllegalArgumentException.class, () -> artifact("/tmp/result.json"));
        assertThrows(IllegalArgumentException.class, () -> artifact("../result.json"));
        assertThrows(IllegalArgumentException.class, () -> artifact("reports/../result.json"));
        assertThrows(IllegalArgumentException.class, () -> artifact("C:/Users/operator/result.json"));
    }

    @Test
    void artifactSha256UsesJdkDigestForSmallArtifact() throws IOException {
        final Path artifact = this.tempDir.resolve("artifact.txt");
        Files.writeString(artifact, "abc", StandardCharsets.UTF_8);

        assertEquals(ABC_SHA256, ResidentB9ProductionEvidenceManifest.sha256(artifact));
    }

    @Test
    void artifactOrderingIsStable() {
        final ResidentB9ProductionEvidenceManifest first = manifest(
                ResidentB9ProductionEvidenceManifest.EvidenceClass.MILESTONE_EVIDENCE,
                ResidentB9ProductionEvidenceManifest.WorkingTreeState.CLEAN,
                ResidentB9ProductionEvidenceManifest.DirtyTreePolicy.DIRTY_RECORDED_FOR_MILESTONE_ONLY,
                List.of(artifact("z/report.txt"), artifact("a/report.txt")));
        final ResidentB9ProductionEvidenceManifest second = manifest(
                ResidentB9ProductionEvidenceManifest.EvidenceClass.MILESTONE_EVIDENCE,
                ResidentB9ProductionEvidenceManifest.WorkingTreeState.CLEAN,
                ResidentB9ProductionEvidenceManifest.DirtyTreePolicy.DIRTY_RECORDED_FOR_MILESTONE_ONLY,
                List.of(artifact("a/report.txt"), artifact("z/report.txt")));

        assertEquals(first.stableManifestText(), second.stableManifestText());
        assertTrue(first.stableManifestText().indexOf("artifact.0.path=a/report.txt")
                < first.stableManifestText().indexOf("artifact.1.path=z/report.txt"));
    }

    @Test
    void retentionRootsMustBeRelative() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9ProductionEvidenceManifest.RetentionContract(
                ResidentB9ProductionEvidenceManifest.RetentionDecision.LOCAL_IGNORED_ONLY,
                "/tmp/b9-evidence",
                "docs/evidence/b9",
                "NOT_SELECTED",
                "raw-heavy-artifacts-remain-local",
                "stale-artifacts-must-be-regenerated"));
    }

    @Test
    void repositoryCommitMustBeFullLowercaseSha1() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9ProductionEvidenceManifest.RepositoryState(
                "929abec",
                "main",
                ResidentB9ProductionEvidenceManifest.WorkingTreeState.CLEAN,
                ResidentB9ProductionEvidenceManifest.DirtyTreePolicy.CLEAN_REQUIRED_FOR_PRODUCTION_CANDIDATE,
                "NO_TRACKED_CHANGES",
                "NO_UNTRACKED_CHANGES"));
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9ProductionEvidenceManifest.RepositoryState(
                "929abec7353a45b0fa2ef815cb27daa0618436eZ",
                "main",
                ResidentB9ProductionEvidenceManifest.WorkingTreeState.CLEAN,
                ResidentB9ProductionEvidenceManifest.DirtyTreePolicy.CLEAN_REQUIRED_FOR_PRODUCTION_CANDIDATE,
                "NO_TRACKED_CHANGES",
                "NO_UNTRACKED_CHANGES"));
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9ProductionEvidenceManifest.RepositoryState(
                "929ABEC7353A45B0FA2EF815CB27DAA0618436E5",
                "main",
                ResidentB9ProductionEvidenceManifest.WorkingTreeState.CLEAN,
                ResidentB9ProductionEvidenceManifest.DirtyTreePolicy.CLEAN_REQUIRED_FOR_PRODUCTION_CANDIDATE,
                "NO_TRACKED_CHANGES",
                "NO_UNTRACKED_CHANGES"));
    }

    @Test
    void safeTextRejectsLeadingAbsolutePaths() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9ProductionEvidenceManifest.RuntimeEnvironment(
                "25",
                "OpenJDK",
                "Linux",
                "6",
                "amd64",
                8,
                "/usr/bin/lscpu",
                "operator-recorded-memory-summary",
                "G1",
                "-Xmx4g",
                "-Xmx4g -XX:+UseG1GC",
                "operator-recorded-filesystem-summary",
                "ISO-8601-with-offset",
                "UTC-or-explicit-zone"));
    }

    @Test
    void commandContractRejectsNonPositiveRunShape() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentB9ProductionEvidenceManifest.CommandContract(
                "./gradlew --no-daemon :kernel-resident:jmh",
                "ResidentPersistentExactSearchBenchmark",
                "searchWarm",
                ResidentB9ProductionEvidenceManifest.JmhMode.THROUGHPUT,
                0,
                duration(10, ResidentB9ProductionEvidenceManifest.EvidenceDurationUnit.SECONDS),
                5,
                duration(10, ResidentB9ProductionEvidenceManifest.EvidenceDurationUnit.SECONDS),
                1,
                1,
                ResidentB9ProductionEvidenceManifest.EvidenceTimeUnit.SECONDS,
                "gc",
                duration(20, ResidentB9ProductionEvidenceManifest.EvidenceDurationUnit.MINUTES),
                ResidentB9ProductionEvidenceManifest.CacheState.WARM_CACHE_ONLY,
                "./gradlew --no-daemon :kernel-resident:test"));
        assertThrows(IllegalArgumentException.class,
                () -> duration(0, ResidentB9ProductionEvidenceManifest.EvidenceDurationUnit.SECONDS));
    }

    private static ResidentB9ProductionEvidenceManifest manifest(
            final ResidentB9ProductionEvidenceManifest.EvidenceClass evidenceClass,
            final ResidentB9ProductionEvidenceManifest.WorkingTreeState workingTreeState,
            final ResidentB9ProductionEvidenceManifest.DirtyTreePolicy dirtyTreePolicy,
            final List<ResidentB9ProductionEvidenceManifest.Artifact> artifacts) {
        return manifestWithStatus(
                evidenceClass,
                evidenceClass == ResidentB9ProductionEvidenceManifest.EvidenceClass.PRODUCTION_CANDIDATE_EVIDENCE
                        ? ResidentB9ProductionEvidenceManifest.EvidenceStatus.READY_FOR_REVIEW
                        : ResidentB9ProductionEvidenceManifest.EvidenceStatus.CONTRACT_ONLY,
                workingTreeState,
                dirtyTreePolicy,
                artifacts);
    }

    private static ResidentB9ProductionEvidenceManifest manifestWithStatus(
            final ResidentB9ProductionEvidenceManifest.EvidenceClass evidenceClass,
            final ResidentB9ProductionEvidenceManifest.EvidenceStatus evidenceStatus,
            final ResidentB9ProductionEvidenceManifest.WorkingTreeState workingTreeState,
            final ResidentB9ProductionEvidenceManifest.DirtyTreePolicy dirtyTreePolicy,
            final List<ResidentB9ProductionEvidenceManifest.Artifact> artifacts) {
        return new ResidentB9ProductionEvidenceManifest(
                "1",
                "b9i-medium-persistent-warm",
                evidenceClass,
                evidenceStatus,
                new ResidentB9ProductionEvidenceManifest.RepositoryState(
                        REPOSITORY_COMMIT,
                        "main",
                        workingTreeState,
                        dirtyTreePolicy,
                        "NO_TRACKED_CHANGES",
                        "NO_RELEVANT_UNTRACKED_SOURCE_TEST_OR_DOC_FILES"),
                new ResidentB9ProductionEvidenceManifest.RuntimeEnvironment(
                        "25",
                        "OpenJDK",
                        "Linux",
                        "6",
                        "amd64",
                        8,
                        "operator-recorded-cpu-summary",
                        "operator-recorded-memory-summary",
                        "G1",
                        "-Xmx4g",
                        "-Xmx4g -XX:+UseG1GC",
                        "operator-recorded-filesystem-summary",
                        "ISO-8601-with-offset",
                        "UTC-or-explicit-zone"),
                new ResidentB9ProductionEvidenceManifest.ProfileBinding(
                        "MEDIUM_PERSISTENT",
                        1,
                        "G11_PROFILE_BOUND_WORKLOAD",
                        "ResidentB9WorkloadProfiles",
                        "profile=MEDIUM_PERSISTENT;forks=1"),
                new ResidentB9ProductionEvidenceManifest.CommandContract(
                        "./gradlew --no-daemon :kernel-resident:jmh",
                        "ResidentPersistentExactSearchBenchmark",
                        "searchWarm",
                        ResidentB9ProductionEvidenceManifest.JmhMode.THROUGHPUT,
                        3,
                        duration(10, ResidentB9ProductionEvidenceManifest.EvidenceDurationUnit.SECONDS),
                        5,
                        duration(10, ResidentB9ProductionEvidenceManifest.EvidenceDurationUnit.SECONDS),
                        1,
                        1,
                        ResidentB9ProductionEvidenceManifest.EvidenceTimeUnit.SECONDS,
                        "gc",
                        duration(20, ResidentB9ProductionEvidenceManifest.EvidenceDurationUnit.MINUTES),
                        ResidentB9ProductionEvidenceManifest.CacheState.WARM_CACHE_ONLY,
                        "./gradlew --no-daemon :kernel-resident:test"),
                new ResidentB9ProductionEvidenceManifest.RetentionContract(
                        ResidentB9ProductionEvidenceManifest.RetentionDecision.LOCAL_IGNORED_ONLY,
                        "kernel-resident/build/b9-evidence",
                        "docs/evidence/b9",
                        "NOT_SELECTED",
                        "raw-heavy-artifacts-remain-local",
                        "stale-artifacts-must-be-regenerated"),
                artifacts,
                List.of("B9i contract alone is not evidence."),
                List.of(
                        "No B9 closure.",
                        "No capacity-planning proof.",
                        "No true cold-cache proof.",
                        "No broad-soak claim."),
                List.of("Future production-candidate bundles require explicit final B9 review."));
    }

    private static ResidentB9ProductionEvidenceManifest.Artifact artifact(final String relativePath) {
        return new ResidentB9ProductionEvidenceManifest.Artifact(
                relativePath,
                ResidentB9ProductionEvidenceManifest.ArtifactKind.REPORT,
                3L,
                ABC_SHA256,
                ResidentB9ProductionEvidenceManifest.RetentionDecision.LOCAL_IGNORED_ONLY,
                "deterministic-test-artifact");
    }

    private static ResidentB9ProductionEvidenceManifest.EvidenceDuration duration(
            final int amount,
            final ResidentB9ProductionEvidenceManifest.EvidenceDurationUnit unit) {
        return new ResidentB9ProductionEvidenceManifest.EvidenceDuration(amount, unit);
    }
}
