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
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/**
 * Internal B9j warm-cache evidence bundle support.
 *
 * <p>This class records the selected profile-bound warm-cache evidence source and renders B9i
 * manifest metadata for already generated local artifacts. It does not execute JMH, run shell
 * commands, mutate resident storage, publish manifests, perform cleanup, inspect active state, or
 * claim B9 production qualification.</p>
 */
final class ResidentB9WarmCacheEvidenceRun {

    static final String EVIDENCE_BUNDLE_VERSION = "1";
    static final String BUNDLE_ID = "b9j-medium-persistent-warm-exact-search";
    static final String PROFILE_ID = "MEDIUM_PERSISTENT";
    static final int PROFILE_VERSION = 1;
    static final String BENCHMARK_CLASS = "org.egothor.kernel.resident.ResidentPersistentExactSearchBenchmark";
    static final String BENCHMARK_METHOD = "publicMediumPersistentProfileWarmSearch";
    static final String JMH_RESULT_FILE = "reports/warm-cache-jmh.json";
    static final String COMMAND_LOG_FILE = "logs/command.txt";
    static final String MANIFEST_FILE = "manifest/evidence-manifest.properties";
    static final String REPORT_FILE = "reports/evidence-report.txt";

    private static final String COMMAND_LINE =
            "java -Djmh.ignoreLock=true "
                    + "-jar kernel-resident/build/libs/kernel-resident-0.1.0-SNAPSHOT-jmh.jar "
                    + "'org.egothor.kernel.resident.ResidentPersistentExactSearchBenchmark"
                    + ".publicMediumPersistentProfileWarmSearch' "
                    + "-p topK=10 "
                    + "-p batchSize=16 "
                    + "-bm avgt "
                    + "-tu us "
                    + "-wi 3 "
                    + "-i 5 "
                    + "-f 1 "
                    + "-t 1 "
                    + "-prof gc "
                    + "-foe true "
                    + "-rf json "
                    + "-rff kernel-resident/build/b9-evidence/b9j/" + BUNDLE_ID + "/" + JMH_RESULT_FILE;

    private ResidentB9WarmCacheEvidenceRun() {
    }

    static Path defaultOutputRoot() {
        return Path.of("kernel-resident", "build", "b9-evidence", "b9j", BUNDLE_ID);
    }

    static String selectedCommandLine() {
        return COMMAND_LINE;
    }

    static String manualExecutionInstruction() {
        return "Run the selected B9j warm-cache command from a clean tree, keep outputs under "
                + "kernel-resident/build/b9-evidence/b9j/" + BUNDLE_ID
                + ", then render the B9i manifest from those local artifacts. "
                + "The output is production-candidate warm-cache evidence only; it is not true cold-cache evidence, "
                + "not capacity-planning proof, not release readiness, not final production qualification, and not B9 "
                + "closure.\n"
                + COMMAND_LINE;
    }

    static GeneratedBundle writeManifestForArtifacts(
            final Path evidenceRoot,
            final ResidentB9ProductionEvidenceManifest.RepositoryState repositoryState,
            final ResidentB9ProductionEvidenceManifest.RuntimeEnvironment runtimeEnvironment,
            final List<ArtifactSource> artifactSources) throws IOException {
        Objects.requireNonNull(evidenceRoot, "evidenceRoot");
        final Path normalizedRoot = evidenceRoot.toAbsolutePath().normalize();
        Files.createDirectories(normalizedRoot);
        final Path realRoot = normalizedRoot.toRealPath(LinkOption.NOFOLLOW_LINKS);
        final ArrayList<ResidentB9ProductionEvidenceManifest.Artifact> suppliedArtifacts =
                validatedSuppliedArtifacts(realRoot, artifactSources);
        final byte[] commandBytes = commandLogBytes();
        final ResidentB9ProductionEvidenceManifest.Artifact commandLogArtifact =
                commandLogArtifact(commandBytes);
        final ArrayList<ResidentB9ProductionEvidenceManifest.Artifact> artifacts =
                new ArrayList<>(suppliedArtifacts.size() + 1);
        artifacts.add(commandLogArtifact);
        artifacts.addAll(suppliedArtifacts);
        final ResidentB9ProductionEvidenceManifest manifest =
                manifest(repositoryState, runtimeEnvironment, List.copyOf(artifacts));
        final String manifestText = manifest.stableManifestText();

        final Path commandLog = normalizedRoot.resolve(COMMAND_LOG_FILE).normalize();
        final Path commandParent = commandLog.getParent();
        if (commandParent != null) {
            Files.createDirectories(commandParent);
        }
        Files.write(commandLog, commandBytes);

        final Path manifestPath = normalizedRoot.resolve(MANIFEST_FILE).normalize();
        final Path manifestParent = manifestPath.getParent();
        if (manifestParent != null) {
            Files.createDirectories(manifestParent);
        }
        Files.writeString(manifestPath, manifestText, StandardCharsets.UTF_8);

        final String reportText = reportText(manifestText);
        final Path reportPath = normalizedRoot.resolve(REPORT_FILE).normalize();
        final Path reportParent = reportPath.getParent();
        if (reportParent != null) {
            Files.createDirectories(reportParent);
        }
        Files.writeString(reportPath, reportText, StandardCharsets.UTF_8);
        return new GeneratedBundle(manifest, manifestPath, reportPath, commandLog, manifestText, reportText);
    }

    private static byte[] commandLogBytes() {
        return (selectedCommandLine() + "\n").getBytes(StandardCharsets.UTF_8);
    }

    private static ResidentB9ProductionEvidenceManifest.Artifact commandLogArtifact(final byte[] commandBytes) {
        return new ResidentB9ProductionEvidenceManifest.Artifact(
                COMMAND_LOG_FILE,
                ResidentB9ProductionEvidenceManifest.ArtifactKind.RAW_LOG,
                commandBytes.length,
                sha256(commandBytes),
                ResidentB9ProductionEvidenceManifest.RetentionDecision.LOCAL_IGNORED_ONLY,
                "B9j selected warm-cache command log");
    }

    private static String sha256(final byte[] bytes) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is required by the Java platform.", exception);
        }
    }

    private static ResidentB9ProductionEvidenceManifest manifest(
            final ResidentB9ProductionEvidenceManifest.RepositoryState repositoryState,
            final ResidentB9ProductionEvidenceManifest.RuntimeEnvironment runtimeEnvironment,
            final List<ResidentB9ProductionEvidenceManifest.Artifact> artifacts) {
        return new ResidentB9ProductionEvidenceManifest(
                EVIDENCE_BUNDLE_VERSION,
                BUNDLE_ID,
                ResidentB9ProductionEvidenceManifest.EvidenceClass.PRODUCTION_CANDIDATE_EVIDENCE,
                ResidentB9ProductionEvidenceManifest.EvidenceStatus.READY_FOR_REVIEW,
                repositoryState,
                runtimeEnvironment,
                new ResidentB9ProductionEvidenceManifest.ProfileBinding(
                        PROFILE_ID,
                        PROFILE_VERSION,
                        "G11_PROFILE_BOUND_WARM_CACHE_EXACT_SEARCH",
                        "ResidentB9WorkloadProfiles",
                        "profile=MEDIUM_PERSISTENT;documents=4096;activeBarrels=32;docsPerBarrel=128;"
                                + "topK=10;batchSize=16;query=exact-common"),
                new ResidentB9ProductionEvidenceManifest.CommandContract(
                        selectedCommandLine(),
                        BENCHMARK_CLASS,
                        BENCHMARK_METHOD,
                        ResidentB9ProductionEvidenceManifest.JmhMode.AVERAGE_TIME,
                        3,
                        new ResidentB9ProductionEvidenceManifest.EvidenceDuration(
                                1,
                                ResidentB9ProductionEvidenceManifest.EvidenceDurationUnit.SECONDS),
                        5,
                        new ResidentB9ProductionEvidenceManifest.EvidenceDuration(
                                1,
                                ResidentB9ProductionEvidenceManifest.EvidenceDurationUnit.SECONDS),
                        1,
                        1,
                        ResidentB9ProductionEvidenceManifest.EvidenceTimeUnit.MICROSECONDS,
                        "gc",
                        new ResidentB9ProductionEvidenceManifest.EvidenceDuration(
                                20,
                                ResidentB9ProductionEvidenceManifest.EvidenceDurationUnit.MINUTES),
                        ResidentB9ProductionEvidenceManifest.CacheState.WARM_CACHE_ONLY,
                        "./gradlew --no-daemon :kernel-resident:test "
                                + "--tests org.egothor.kernel.resident.ResidentPersistentOpenTest"),
                new ResidentB9ProductionEvidenceManifest.RetentionContract(
                        ResidentB9ProductionEvidenceManifest.RetentionDecision.LOCAL_IGNORED_ONLY,
                        "kernel-resident/build/b9-evidence/b9j/b9j-medium-persistent-warm-exact-search",
                        "docs/evidence/b9",
                        "NOT_SELECTED",
                        "raw-JMH-and-GC-artifacts-remain-local",
                        "dirty-tree-or-stale-artifacts-must-be-regenerated"),
                artifacts,
                List.of(
                        "B9j is profile-bound warm-cache production-candidate evidence only.",
                        "Warm-cache evidence uses already warmed operating-system page cache and reopened heap readers.",
                        "B9j does not define p95 or p99 thresholds."),
                List.of(
                        "No B9 closure.",
                        "No true cold-cache proof.",
                        "No capacity-planning proof.",
                        "No broad-soak claim.",
                        "No release-readiness claim.",
                        "No final production qualification."),
                List.of(
                        "A B9j bundle is reviewable only with clean repository metadata and artifact checksums.",
                        "Numerical results are not compared with production thresholds until a later B9 threshold slice."));
    }

    private static ResidentB9ProductionEvidenceManifest.Artifact artifact(
            final Path realRoot,
            final Path artifactPath,
            final ResidentB9ProductionEvidenceManifest.ArtifactKind kind,
            final String description) throws IOException {
        Objects.requireNonNull(artifactPath, "artifactPath");
        final Path normalizedArtifact = artifactPath.toAbsolutePath().normalize();
        if (Files.isSymbolicLink(normalizedArtifact)) {
            throw new IllegalArgumentException("B9j artifacts must not be symbolic links.");
        }
        if (!Files.isRegularFile(normalizedArtifact, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("B9j artifact must be a regular file under the evidence root.");
        }
        final Path realArtifact = normalizedArtifact.toRealPath(LinkOption.NOFOLLOW_LINKS);
        if (!realArtifact.startsWith(realRoot)) {
            throw new IllegalArgumentException("B9j artifacts must be under the selected evidence root.");
        }
        final String relativePath = realRoot.relativize(realArtifact).toString().replace('\\', '/');
        return new ResidentB9ProductionEvidenceManifest.Artifact(
                relativePath,
                kind,
                Files.size(realArtifact),
                ResidentB9ProductionEvidenceManifest.sha256(realArtifact),
                ResidentB9ProductionEvidenceManifest.RetentionDecision.LOCAL_IGNORED_ONLY,
                description);
    }

    private static ArrayList<ResidentB9ProductionEvidenceManifest.Artifact> validatedSuppliedArtifacts(
            final Path realRoot,
            final List<ArtifactSource> artifactSources) throws IOException {
        Objects.requireNonNull(artifactSources, "artifactSources");
        final ArrayList<ResidentB9ProductionEvidenceManifest.Artifact> artifacts =
                new ArrayList<>(artifactSources.size());
        boolean foundSelectedJmhJson = false;
        for (ArtifactSource source : artifactSources) {
            final ResidentB9ProductionEvidenceManifest.Artifact artifact =
                    artifact(realRoot, source.path(), source.kind(), source.description());
            if (JMH_RESULT_FILE.equals(artifact.relativePath())
                    && artifact.kind() == ResidentB9ProductionEvidenceManifest.ArtifactKind.JMH_JSON) {
                foundSelectedJmhJson = true;
            }
            artifacts.add(artifact);
        }
        if (!foundSelectedJmhJson) {
            throw new IllegalArgumentException("B9j ready-for-review evidence requires the selected JMH JSON artifact.");
        }
        return artifacts;
    }

    private static String reportText(final String manifestText) {
        return "B9j Profile-Bound Warm-Cache Production-Candidate Evidence\n"
                + "Scope: warm-cache exact-search evidence only.\n"
                + "Claim boundary: no B9 closure, no true cold-cache proof, no capacity-planning proof, "
                + "no release-readiness claim, and no final production qualification.\n"
                + "\n"
                + manifestText;
    }

    record ArtifactSource(
            Path path,
            ResidentB9ProductionEvidenceManifest.ArtifactKind kind,
            String description) {

        ArtifactSource {
            path = Objects.requireNonNull(path, "path");
            kind = Objects.requireNonNull(kind, "kind");
            description = Objects.requireNonNull(description, "description");
        }
    }

    record GeneratedBundle(
            ResidentB9ProductionEvidenceManifest manifest,
            Path manifestPath,
            Path reportPath,
            Path commandLogPath,
            String manifestText,
            String reportText) {

        GeneratedBundle {
            manifest = Objects.requireNonNull(manifest, "manifest");
            manifestPath = Objects.requireNonNull(manifestPath, "manifestPath");
            reportPath = Objects.requireNonNull(reportPath, "reportPath");
            commandLogPath = Objects.requireNonNull(commandLogPath, "commandLogPath");
            manifestText = Objects.requireNonNull(manifestText, "manifestText");
            reportText = Objects.requireNonNull(reportText, "reportText");
        }
    }
}
