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
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentB9WarmCacheEvidenceRunTest {

    private static final String REPOSITORY_COMMIT = "8ebd3e368bff11c168f7f8cbfce4fdbe3015e4fe";

    @TempDir
    private Path tempDir;

    @Test
    void selectedCommandBindsMediumPersistentWarmCacheExactSearch() {
        final String command = ResidentB9WarmCacheEvidenceRun.selectedCommandLine();

        assertTrue(command.contains("ResidentPersistentExactSearchBenchmark.publicMediumPersistentProfileWarmSearch"));
        assertTrue(command.contains("-p topK=10"));
        assertTrue(command.contains("-p batchSize=16"));
        assertTrue(command.contains("-prof gc"));
        assertTrue(command.contains("kernel-resident/build/b9-evidence/b9j/"
                + ResidentB9WarmCacheEvidenceRun.BUNDLE_ID));
        assertTrue(ResidentB9WarmCacheEvidenceRun.manualExecutionInstruction().contains(
                "not true cold-cache evidence"));
    }

    @Test
    void generatedManifestUsesB9iProductionCandidateWarmCacheContract() throws IOException {
        final Path evidenceRoot = this.tempDir.resolve("b9j");
        final Path raw = evidenceRoot.resolve(ResidentB9WarmCacheEvidenceRun.JMH_RESULT_FILE);
        Files.createDirectories(raw.getParent());
        Files.writeString(raw, "{\"benchmark\":\"b9j\"}\n", StandardCharsets.UTF_8);

        final ResidentB9WarmCacheEvidenceRun.GeneratedBundle bundle =
                ResidentB9WarmCacheEvidenceRun.writeManifestForArtifacts(
                        evidenceRoot,
                        repositoryState(),
                        runtimeEnvironment(),
                        List.of(new ResidentB9WarmCacheEvidenceRun.ArtifactSource(
                                raw,
                                ResidentB9ProductionEvidenceManifest.ArtifactKind.JMH_JSON,
                                "Selected B9j warm-cache JMH JSON")));

        final String text = bundle.manifestText();

        assertFalse(bundle.manifest().productionQualificationClaim());
        assertTrue(Files.isRegularFile(bundle.manifestPath()));
        assertTrue(Files.isRegularFile(bundle.reportPath()));
        assertTrue(Files.isRegularFile(bundle.commandLogPath()));
        assertTrue(text.contains("evidenceClass=PRODUCTION_CANDIDATE_EVIDENCE\n"));
        assertTrue(text.contains("evidenceStatus=READY_FOR_REVIEW\n"));
        assertTrue(text.contains("profileId=MEDIUM_PERSISTENT\n"));
        assertTrue(text.contains("profileVersion=1\n"));
        assertTrue(text.contains("benchmarkClass=org.egothor.kernel.resident.ResidentPersistentExactSearchBenchmark\n"));
        assertTrue(text.contains("benchmarkMethod=publicMediumPersistentProfileWarmSearch\n"));
        assertTrue(text.contains("cacheState=WARM_CACHE_ONLY\n"));
        assertTrue(text.contains("profiler=gc\n"));
        assertTrue(text.contains("parameterMatrix=profile=MEDIUM_PERSISTENT;documents=4096;"));
        assertTrue(text.contains("activeBarrels=32;docsPerBarrel=128;topK=10;batchSize=16;query=exact-common"));
        assertTrue(text.contains("artifact.0.path=logs/command.txt\n"));
        assertTrue(text.contains("artifact.1.path=reports/warm-cache-jmh.json\n"));
        assertTrue(text.contains("artifact.1.kind=JMH_JSON\n"));
        assertTrue(text.contains("artifact.1.sha256="));
        assertTrue(text.contains("excludedClaim.0=No B9 closure."));
        assertTrue(text.contains("excludedClaim.1=No true cold-cache proof."));
        assertTrue(text.contains("excludedClaim.2=No capacity-planning proof."));
        assertTrue(text.contains("excludedClaim.5=No final production qualification."));
        assertTrue(bundle.reportText().contains("no B9 closure"));
    }

    @Test
    void generatedManifestRejectsDirtyProductionCandidateRepositoryState() throws IOException {
        final Path evidenceRoot = this.tempDir.resolve("b9j");
        final Path raw = evidenceRoot.resolve(ResidentB9WarmCacheEvidenceRun.JMH_RESULT_FILE);
        Files.createDirectories(raw.getParent());
        Files.writeString(raw, "{\"benchmark\":\"b9j\"}\n", StandardCharsets.UTF_8);

        assertThrows(IllegalArgumentException.class, () -> ResidentB9WarmCacheEvidenceRun.writeManifestForArtifacts(
                evidenceRoot,
                new ResidentB9ProductionEvidenceManifest.RepositoryState(
                        REPOSITORY_COMMIT,
                        "HEAD",
                        ResidentB9ProductionEvidenceManifest.WorkingTreeState.DIRTY_UNTRACKED_RECORDED,
                        ResidentB9ProductionEvidenceManifest.DirtyTreePolicy.DIRTY_RECORDED_FOR_MILESTONE_ONLY,
                        "NO_TRACKED_CHANGES",
                        "UNTRACKED_LOCAL_TOOLING"),
                runtimeEnvironment(),
                List.of(new ResidentB9WarmCacheEvidenceRun.ArtifactSource(
                        raw,
                        ResidentB9ProductionEvidenceManifest.ArtifactKind.JMH_JSON,
                        "Selected B9j warm-cache JMH JSON"))));
        assertFalse(Files.exists(evidenceRoot.resolve(ResidentB9WarmCacheEvidenceRun.COMMAND_LOG_FILE)));
    }

    @Test
    void generatedManifestRejectsArtifactOutsideEvidenceRoot() throws IOException {
        final Path outside = this.tempDir.resolve("outside.json");
        Files.writeString(outside, "{}", StandardCharsets.UTF_8);

        assertThrows(IllegalArgumentException.class, () -> ResidentB9WarmCacheEvidenceRun.writeManifestForArtifacts(
                this.tempDir.resolve("b9j"),
                repositoryState(),
                runtimeEnvironment(),
                List.of(new ResidentB9WarmCacheEvidenceRun.ArtifactSource(
                        outside,
                        ResidentB9ProductionEvidenceManifest.ArtifactKind.JMH_JSON,
                        "outside artifact"))));
    }

    @Test
    void generatedManifestRequiresSelectedJmhJsonBeforeWritingCommandLog() {
        final Path evidenceRoot = this.tempDir.resolve("b9j");

        assertThrows(IllegalArgumentException.class, () -> ResidentB9WarmCacheEvidenceRun.writeManifestForArtifacts(
                evidenceRoot,
                repositoryState(),
                runtimeEnvironment(),
                List.of()));
        assertFalse(Files.exists(evidenceRoot.resolve(ResidentB9WarmCacheEvidenceRun.COMMAND_LOG_FILE)));
    }

    @Test
    void generatedManifestRejectsWrongSelectedArtifactKindBeforeWritingCommandLog() throws IOException {
        final Path evidenceRoot = this.tempDir.resolve("b9j");
        final Path raw = evidenceRoot.resolve(ResidentB9WarmCacheEvidenceRun.JMH_RESULT_FILE);
        Files.createDirectories(raw.getParent());
        Files.writeString(raw, "{\"benchmark\":\"b9j\"}\n", StandardCharsets.UTF_8);

        assertThrows(IllegalArgumentException.class, () -> ResidentB9WarmCacheEvidenceRun.writeManifestForArtifacts(
                evidenceRoot,
                repositoryState(),
                runtimeEnvironment(),
                List.of(new ResidentB9WarmCacheEvidenceRun.ArtifactSource(
                        raw,
                        ResidentB9ProductionEvidenceManifest.ArtifactKind.RAW_LOG,
                        "wrong artifact kind"))));
        assertFalse(Files.exists(evidenceRoot.resolve(ResidentB9WarmCacheEvidenceRun.COMMAND_LOG_FILE)));
    }

    @Test
    void generatedManifestRejectsSymlinkArtifact() throws IOException {
        final Path evidenceRoot = this.tempDir.resolve("b9j");
        final Path reports = evidenceRoot.resolve("reports");
        final Path outside = this.tempDir.resolve("outside.json");
        Files.createDirectories(reports);
        Files.writeString(outside, "{\"benchmark\":\"outside\"}\n", StandardCharsets.UTF_8);
        final Path link = evidenceRoot.resolve(ResidentB9WarmCacheEvidenceRun.JMH_RESULT_FILE);
        try {
            Files.createSymbolicLink(link, outside);
        } catch (IOException | UnsupportedOperationException unsupported) {
            return;
        }

        assertTrue(Files.isSymbolicLink(link));
        assertFalse(Files.isRegularFile(link, LinkOption.NOFOLLOW_LINKS));
        assertThrows(IllegalArgumentException.class, () -> ResidentB9WarmCacheEvidenceRun.writeManifestForArtifacts(
                evidenceRoot,
                repositoryState(),
                runtimeEnvironment(),
                List.of(new ResidentB9WarmCacheEvidenceRun.ArtifactSource(
                        link,
                        ResidentB9ProductionEvidenceManifest.ArtifactKind.JMH_JSON,
                        "symlink artifact"))));
    }

    @Test
    void defaultOutputRootUsesIgnoredBuildEvidencePath() {
        final String normalized = ResidentB9WarmCacheEvidenceRun.defaultOutputRoot().toString().replace('\\', '/');

        assertEquals(
                "kernel-resident/build/b9-evidence/b9j/" + ResidentB9WarmCacheEvidenceRun.BUNDLE_ID,
                normalized);
    }

    @Test
    void artifactSourceRequiresInputs() {
        assertThrows(NullPointerException.class, () -> new ResidentB9WarmCacheEvidenceRun.ArtifactSource(
                null,
                ResidentB9ProductionEvidenceManifest.ArtifactKind.JMH_JSON,
                "artifact"));
    }

    private static ResidentB9ProductionEvidenceManifest.RepositoryState repositoryState() {
        return new ResidentB9ProductionEvidenceManifest.RepositoryState(
                REPOSITORY_COMMIT,
                "HEAD",
                ResidentB9ProductionEvidenceManifest.WorkingTreeState.CLEAN,
                ResidentB9ProductionEvidenceManifest.DirtyTreePolicy.CLEAN_REQUIRED_FOR_PRODUCTION_CANDIDATE,
                "NO_TRACKED_CHANGES",
                "NO_RELEVANT_UNTRACKED_SOURCE_TEST_OR_DOC_FILES");
    }

    private static ResidentB9ProductionEvidenceManifest.RuntimeEnvironment runtimeEnvironment() {
        return new ResidentB9ProductionEvidenceManifest.RuntimeEnvironment(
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
                "UTC-or-explicit-zone");
    }
}
