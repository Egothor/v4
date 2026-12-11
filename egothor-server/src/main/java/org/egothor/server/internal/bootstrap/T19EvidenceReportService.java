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

package org.egothor.server.internal.bootstrap;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Writes a bounded local T19 evidence/provenance report under the module build directory.
 *
 * <p>The report is local smoke evidence only. It is not replay data, backup, migration material,
 * disaster-recovery material, production qualification, compliance evidence, FIPS validation,
 * certification, accreditation, or audit attestation.</p>
 */
public final class T19EvidenceReportService {

    private static final String REPORT_DIRECTORY = "egothor-server/build/theta-evidence/t19";
    private static final String REPORT_FILE = "t19-local-evidence.json";
    private static final int MAX_ACCOUNTED_FILES_PER_CATEGORY = 256;
    private static final int STORAGE_ACCOUNTING_DEPTH = 4;

    /**
     * Creates an evidence report writer.
     */
    public T19EvidenceReportService() {
        // Stateless writer.
    }

    /**
     * Writes a local T19 report.
     *
     * @param repositoryRoot repository root
     * @param commit commit or scenario identifier
     * @param scenarioId bounded scenario id
     * @param bootstrapSummary safe bootstrap summary
     * @param autoStartSummary safe auto-start summary
     * @return generated report path
     */
    public Path write(
            final Path repositoryRoot,
            final String commit,
            final String scenarioId,
            final ServerStateBootstrapResult bootstrapSummary,
            final String autoStartSummary) {
        final Path root = Objects.requireNonNull(repositoryRoot, "repositoryRoot").toAbsolutePath().normalize();
        final Path directory = root.resolve(REPORT_DIRECTORY).normalize();
        final Path report = directory.resolve(REPORT_FILE).normalize();
        final LatencyAllocationSmoke latencySmoke = collectLatencyAllocationSmoke();
        StorageAccountingSmoke storageAccounting = storageAccounting(root, report, 0L, 0L);
        String content = content(commit, scenarioId, bootstrapSummary, autoStartSummary, latencySmoke, storageAccounting);
        byte[] reportBytes = content.getBytes(StandardCharsets.UTF_8);
        String checksum = sha256(reportBytes);
        long checksumSidecarBytes = checksumLineBytes(checksum);
        for (int pass = 0; pass < 4; pass++) {
            storageAccounting = storageAccounting(root, report, reportBytes.length, checksumSidecarBytes);
            content = content(commit, scenarioId, bootstrapSummary, autoStartSummary, latencySmoke, storageAccounting);
            reportBytes = content.getBytes(StandardCharsets.UTF_8);
            checksum = sha256(reportBytes);
            checksumSidecarBytes = checksumLineBytes(checksum);
        }
        try {
            Files.createDirectories(directory);
            Files.writeString(report, content, StandardCharsets.UTF_8);
            Files.writeString(report.resolveSibling(REPORT_FILE + ".sha256"), checksum + "  " + REPORT_FILE + "\n",
                    StandardCharsets.UTF_8);
            return report;
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to write local T19 evidence report.", exception);
        }
    }

    private static String content(
            final String commit,
            final String scenarioId,
            final ServerStateBootstrapResult bootstrapSummary,
            final String autoStartSummary,
            final LatencyAllocationSmoke latencySmoke,
            final StorageAccountingSmoke storageAccounting) {
        return "{\n"
                + "  \"evidenceClass\": \"T19_LOCAL_SMOKE\",\n"
                + "  \"commit\": \"" + safe(commit) + "\",\n"
                + "  \"scenarioId\": \"" + safe(scenarioId) + "\",\n"
                + "  \"bootstrap\": {\n"
                + "    \"subjectId\": \"" + bootstrapSummary.subjectId() + "\",\n"
                + "    \"roleId\": \"" + bootstrapSummary.roleId() + "\",\n"
                + "    \"credentialId\": \"" + bootstrapSummary.credentialId() + "\",\n"
                + "    \"secretMaterial\": \"redacted\"\n"
                + "  },\n"
                + "  \"autoStart\": \"" + safe(autoStartSummary) + "\",\n"
                + latencySmokeJson(latencySmoke)
                + storageAccountingJson(storageAccounting)
                + "  \"redaction\": \"no passwords, API keys, TOTP seeds, recovery secrets, raw documents, raw metadata, paths, stack traces, or key material\",\n"
                + "  \"claimBoundary\": \"bounded local smoke/provenance only; not backup, migration, replay, production qualification, release readiness, compliance, FIPS validation, certification, accreditation, audit attestation, broad soak, true cold-cache proof, capacity planning, or p95/p99 threshold evidence\"\n"
                + "}\n";
    }

    private static LatencyAllocationSmoke collectLatencyAllocationSmoke() {
        final Runtime runtime = Runtime.getRuntime();
        final long usedBefore = usedMemory(runtime);
        final long started = System.nanoTime();
        int accumulator = 0;
        for (int operation = 0; operation < 64; operation++) {
            accumulator = (accumulator * 31) ^ operation;
        }
        final long elapsed = Math.max(0L, System.nanoTime() - started);
        final long usedAfter = usedMemory(runtime) + (accumulator == Integer.MIN_VALUE ? 1L : 0L);
        return new LatencyAllocationSmoke(
                "t19-local-evidence-report",
                64,
                elapsed,
                usedBefore,
                usedAfter,
                runtime.totalMemory(),
                runtime.maxMemory());
    }

    private static StorageAccountingSmoke storageAccounting(
            final Path root,
            final Path report,
            final long evidenceReportBytes,
            final long checksumSidecarBytes) {
        final Path checksumPath = report.resolveSibling(REPORT_FILE + ".sha256");
        final ArrayList<String> paths = new ArrayList<>(2);
        paths.add(safeRelativePath(root, report));
        paths.add(safeRelativePath(root, checksumPath));
        return new StorageAccountingSmoke(
                directoryBytes(root.resolve("catalog")),
                directoryBytes(root.resolve("indexes")),
                directoryBytes(root.resolve("audit")),
                evidenceReportBytes,
                checksumSidecarBytes,
                2,
                List.copyOf(paths));
    }

    private static long directoryBytes(final Path directory) {
        if (!Files.isDirectory(directory)) {
            return 0L;
        }
        long bytes = 0L;
        int counted = 0;
        try (Stream<Path> stream = Files.walk(directory, STORAGE_ACCOUNTING_DEPTH)) {
            final java.util.Iterator<Path> iterator = stream
                    .filter(path -> Files.isRegularFile(path))
                    .sorted()
                    .iterator();
            while (iterator.hasNext() && counted < MAX_ACCOUNTED_FILES_PER_CATEGORY) {
                bytes = Math.addExact(bytes, Files.size(iterator.next()));
                counted++;
            }
            return bytes;
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to collect local T19 storage accounting.", exception);
        }
    }

    private static String latencySmokeJson(final LatencyAllocationSmoke smoke) {
        return "  \"latencyAllocationSmoke\": {\n"
                + "    \"commandFamily\": \"" + smoke.commandFamily() + "\",\n"
                + "    \"operationCount\": " + smoke.operationCount() + ",\n"
                + "    \"elapsedNanos\": " + smoke.elapsedNanos() + ",\n"
                + "    \"memoryBeforeBytes\": " + smoke.memoryBeforeBytes() + ",\n"
                + "    \"memoryAfterBytes\": " + smoke.memoryAfterBytes() + ",\n"
                + "    \"totalMemoryBytes\": " + smoke.totalMemoryBytes() + ",\n"
                + "    \"maxMemoryBytes\": " + smoke.maxMemoryBytes() + ",\n"
                + "    \"interpretation\": \"local smoke diagnostics only; no thresholds, p95/p99, true cold-cache, capacity-planning, release-readiness, or production-qualification claim\"\n"
                + "  },\n";
    }

    private static String storageAccountingJson(final StorageAccountingSmoke accounting) {
        return "  \"storageAccounting\": {\n"
                + "    \"catalogConfigBytes\": " + accounting.catalogConfigBytes() + ",\n"
                + "    \"indexLocalConfigBytes\": " + accounting.indexLocalConfigBytes() + ",\n"
                + "    \"auditSegmentBytes\": " + accounting.auditSegmentBytes() + ",\n"
                + "    \"evidenceReportBytes\": " + accounting.evidenceReportBytes() + ",\n"
                + "    \"evidenceChecksumSidecarBytes\": " + accounting.evidenceChecksumSidecarBytes() + ",\n"
                + "    \"generatedArtifactCount\": " + accounting.generatedArtifactCount() + ",\n"
                + "    \"safeRelativePaths\": " + stringArray(accounting.safeRelativePaths()) + ",\n"
                + "    \"interpretation\": \"bounded local byte accounting only; zero means unavailable or absent and is not capacity-planning evidence\"\n"
                + "  },\n";
    }

    private static String stringArray(final List<String> values) {
        final StringBuilder builder = new StringBuilder(values.size() * 48 + 2);
        builder.append('[');
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append('"').append(values.get(index)).append('"');
        }
        builder.append(']');
        return builder.toString();
    }

    private static String safeRelativePath(final Path root, final Path path) {
        final Path normalized = path.toAbsolutePath().normalize();
        if (!normalized.startsWith(root)) {
            return "unavailable";
        }
        return safe(root.relativize(normalized).toString().replace('\\', '/'));
    }

    private static String safe(final String value) {
        final String text = value == null || value.isBlank() ? "unspecified" : value;
        final StringBuilder builder = new StringBuilder(text.length());
        for (int index = 0; index < text.length() && index < 256; index++) {
            final char character = text.charAt(index);
            if ((character >= 'a' && character <= 'z')
                    || (character >= 'A' && character <= 'Z')
                    || (character >= '0' && character <= '9')
                    || character == '-'
                    || character == '_'
                    || character == '.'
                    || character == ':'
                    || character == '/') {
                builder.append(character);
            } else {
                builder.append('_');
            }
        }
        return builder.toString();
    }

    private static String sha256(final byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable.", exception);
        }
    }

    private static long checksumLineBytes(final String checksum) {
        return (checksum + "  " + REPORT_FILE + "\n").getBytes(StandardCharsets.UTF_8).length;
    }

    private static long usedMemory(final Runtime runtime) {
        return Math.max(0L, runtime.totalMemory() - runtime.freeMemory());
    }

    /**
     * Bounded local latency and allocation-adjacent smoke observations.
     *
     * @param commandFamily command or test family identifier
     * @param operationCount bounded operation count
     * @param elapsedNanos elapsed nanoseconds for the local smoke sequence
     * @param memoryBeforeBytes used heap observation before the smoke sequence
     * @param memoryAfterBytes used heap observation after the smoke sequence
     * @param totalMemoryBytes runtime total heap observation
     * @param maxMemoryBytes runtime maximum heap observation
     */
    private record LatencyAllocationSmoke(
            String commandFamily,
            int operationCount,
            long elapsedNanos,
            long memoryBeforeBytes,
            long memoryAfterBytes,
            long totalMemoryBytes,
            long maxMemoryBytes) {
    }

    /**
     * Bounded local byte-accounting smoke observations for T19 evidence artifacts and state roots.
     *
     * @param catalogConfigBytes catalog/config bytes observed under the selected root
     * @param indexLocalConfigBytes index-local config bytes observed under the selected root
     * @param auditSegmentBytes audit segment bytes observed under the selected root
     * @param evidenceReportBytes generated evidence report bytes
     * @param evidenceChecksumSidecarBytes generated checksum sidecar bytes
     * @param generatedArtifactCount generated local evidence artifact count
     * @param safeRelativePaths safe relative artifact paths
     */
    private record StorageAccountingSmoke(
            long catalogConfigBytes,
            long indexLocalConfigBytes,
            long auditSegmentBytes,
            long evidenceReportBytes,
            long evidenceChecksumSidecarBytes,
            int generatedArtifactCount,
            List<String> safeRelativePaths) {

        private StorageAccountingSmoke {
            safeRelativePaths = List.copyOf(safeRelativePaths);
        }
    }
}
