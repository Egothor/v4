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
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentB9StorageOverheadEvidenceRunTest {

    private static final String TEST_REPOSITORY_COMMIT = "test-b9h4-explicit-commit";
    private static final String TEST_WORKTREE_CLEANLINESS = "TEST_WORKTREE_STATUS";
    private static final String PREVIOUS_B9H3_COMMIT_PREFIX = "88d5b19";

    @TempDir
    private Path tempDir;

    @Test
    void selectedProfileIdsAreMinimalAndStable() {
        assertEquals(
                List.of("CLEANUP_HEAVY_STORAGE", "DOCUMENT_KEY_LOOKUP_SOURCE"),
                ResidentB9StorageOverheadEvidenceRun.selectedProfileIds());
    }

    @Test
    void writesSelectedStorageOverheadEvidenceReports() throws IOException {
        final List<ResidentB9StorageOverheadEvidenceRun.GeneratedArtifact> artifacts =
                ResidentB9StorageOverheadEvidenceRun.writeSelectedEvidence(
                        this.tempDir,
                        TEST_REPOSITORY_COMMIT,
                        TEST_WORKTREE_CLEANLINESS);

        assertEquals(2, artifacts.size());
        assertEvidenceArtifact(
                artifacts.get(0),
                "CLEANUP_HEAVY_STORAGE",
                "b9h4-cleanup-heavy-storage-storage-overhead.txt");
        assertEvidenceArtifact(
                artifacts.get(1),
                "DOCUMENT_KEY_LOOKUP_SOURCE",
                "b9h4-document-key-lookup-source-storage-overhead.txt");
    }

    @Test
    void evidenceOutputIsDeterministicAcrossRuns() throws IOException {
        final Path firstRoot = this.tempDir.resolve("first");
        final Path secondRoot = this.tempDir.resolve("second");

        final List<ResidentB9StorageOverheadEvidenceRun.GeneratedArtifact> first =
                ResidentB9StorageOverheadEvidenceRun.writeSelectedEvidence(
                        firstRoot,
                        TEST_REPOSITORY_COMMIT,
                        TEST_WORKTREE_CLEANLINESS);
        final List<ResidentB9StorageOverheadEvidenceRun.GeneratedArtifact> second =
                ResidentB9StorageOverheadEvidenceRun.writeSelectedEvidence(
                        secondRoot,
                        TEST_REPOSITORY_COMMIT,
                        TEST_WORKTREE_CLEANLINESS);

        assertEquals(read(first.get(0).path()), read(second.get(0).path()));
        assertEquals(read(first.get(1).path()), read(second.get(1).path()));
    }

    @Test
    void defaultOutputRootUsesLocalIgnoredBuildDirectory() {
        final Path outputRoot = ResidentB9StorageOverheadEvidenceRun.defaultOutputRoot();

        assertTrue(outputRoot.normalize().toString().contains("build"));
        assertTrue(outputRoot.normalize().toString().contains("b9-evidence"));
        assertTrue(outputRoot.normalize().toString().contains("b9h4"));
    }

    @Test
    void rejectsUnsafeRepositoryCommitLabels() {
        assertThrows(IllegalArgumentException.class, () ->
                ResidentB9StorageOverheadEvidenceRun.writeSelectedEvidence(this.tempDir, "bad/commit"));
    }

    @Test
    void rejectsUnsafeWorkingTreeCleanlinessLabels() {
        assertThrows(IllegalArgumentException.class, () ->
                ResidentB9StorageOverheadEvidenceRun.writeSelectedEvidence(
                        this.tempDir,
                        TEST_REPOSITORY_COMMIT,
                        "bad/status"));
    }

    private void assertEvidenceArtifact(
            final ResidentB9StorageOverheadEvidenceRun.GeneratedArtifact artifact,
            final String profileId,
            final String resultFileName) throws IOException {
        assertEquals(profileId, artifact.profileId());
        assertEquals(profileId, artifact.report().metadata().profileId());
        assertEquals(ResidentB9EvidenceBundleReport.EvidenceKind.STORAGE_OVERHEAD_ACCOUNTING,
                artifact.report().metadata().evidenceKind());
        assertEquals(ResidentB9EvidenceBundleReport.EvidenceClassification
                        .SELECTED_STORAGE_OVERHEAD_MILESTONE_EVIDENCE,
                artifact.report().metadata().evidenceClassification());
        assertFalse(artifact.report().productionQualificationClaim());
        assertEquals(resultFileName, artifact.path().getFileName().toString());
        assertTrue(Files.exists(artifact.path()));

        final String content = read(artifact.path());
        assertTrue(content.contains("profileId=" + profileId + "\n"));
        assertTrue(content.contains("repositoryCommit=" + TEST_REPOSITORY_COMMIT + "\n"));
        assertTrue(content.contains("workingTreeCleanliness=" + TEST_WORKTREE_CLEANLINESS + "\n"));
        assertTrue(content.contains("benchmarkClass=NOT_APPLICABLE\n"));
        assertTrue(content.contains("benchmarkMethod=NOT_APPLICABLE\n"));
        assertTrue(content.contains("commandLine=b9h4-storage-overhead-evidence-helper\n"));
        assertTrue(content.contains("evidenceKind=STORAGE_OVERHEAD_ACCOUNTING\n"));
        assertTrue(content.contains("evidenceClassification=SELECTED_STORAGE_OVERHEAD_MILESTONE_EVIDENCE\n"));
        assertTrue(content.contains("productionQualificationStatus=NO_PRODUCTION_QUALIFICATION_CLAIM\n"));
        assertTrue(content.contains("WARNING:NO_B9_CLOSURE:false"));
        assertTrue(content.contains("WARNING:NO_PRODUCTION_QUALIFICATION:false"));
        assertTrue(content.contains("WARNING:NO_CAPACITY_PLANNING_PROOF:false"));
        assertTrue(content.contains("storageFamily.BARREL_GDBB.count="));
        assertTrue(content.contains("storageFamily.LIVEDOCS_GDBLD.bytes="));
        assertTrue(content.contains("storageClassification.ACTIVE_MANIFEST_REFERENCED.count="));
        if ("CLEANUP_HEAVY_STORAGE".equals(profileId)) {
            assertTrue(value(content, "storageRetainedBytes") > 0L);
            assertEquals(6L, value(content, "storageObsoleteBytes"));
            assertTrue(content.contains("storageFamily.FIELD_TERM_LOOKUP_GDBFTK.count=1"));
            assertTrue(content.contains("storageFamily.SKIP_DIRECTORY_GDBSK.count=1"));
            assertTrue(content.contains("storageFamily.WRITE_LOCK.count=1"));
            assertTrue(content.contains("storageClassification.RETAINED_MANIFEST_REFERENCED.count=3"));
            assertTrue(content.contains("storageClassification.OBSOLETE_KNOWN.count=1"));
        }
        assertFalse(content.contains(PREVIOUS_B9H3_COMMIT_PREFIX));
        assertFalse(content.contains(this.tempDir.toAbsolutePath().toString()));
        assertFalse(content.toLowerCase(Locale.ROOT).contains("password"));
        assertFalse(content.toLowerCase(Locale.ROOT).contains("api_key"));
        assertFalse(content.toLowerCase(Locale.ROOT).contains("private_key"));
    }

    private static String read(final Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static long value(final String content, final String key) {
        final String prefix = key + '=';
        int start = 0;
        while (start < content.length()) {
            int end = content.indexOf('\n', start);
            if (end < 0) {
                end = content.length();
            }
            final String line = content.substring(start, end);
            if (line.startsWith(prefix)) {
                return Long.parseLong(line.substring(prefix.length()));
            }
            start = end + 1;
        }
        throw new AssertionError("Missing report key: " + key);
    }
}
