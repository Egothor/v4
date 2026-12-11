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

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Internal B9 production-evidence manifest and retention contract metadata.
 *
 * <p>The manifest is control-plane evidence metadata for future B9 production-candidate,
 * milestone, smoke, protocol, and diagnostic runs. It does not execute benchmarks, inspect storage
 * roots, mutate kernel state, define a persistent kernel format, expose public API, or close B9.</p>
 */
record ResidentB9ProductionEvidenceManifest(
        String evidenceBundleVersion,
        String evidenceBundleId,
        EvidenceClass evidenceClass,
        EvidenceStatus evidenceStatus,
        RepositoryState repositoryState,
        RuntimeEnvironment runtimeEnvironment,
        ProfileBinding profileBinding,
        CommandContract commandContract,
        RetentionContract retentionContract,
        List<Artifact> artifacts,
        List<String> caveats,
        List<String> excludedClaims,
        List<String> passFailRules) {

    private static final int CHECKSUM_BUFFER_BYTES = 16 * 1024;
    private static final int MAX_LIST_ENTRIES = 64;
    private static final int MAX_TEXT_LENGTH = 2_048;
    private static final String CLAIM_BOUNDARY =
            "B9 evidence bundles do not close B9 without final B9 production qualification review.";
    private static final String LINE_SEPARATOR = "\n";
    private static final HexFormat HEX = HexFormat.of();

    ResidentB9ProductionEvidenceManifest {
        evidenceBundleVersion = requireSafeLabel(evidenceBundleVersion, "evidenceBundleVersion");
        evidenceBundleId = requireSafeLabel(evidenceBundleId, "evidenceBundleId");
        evidenceClass = Objects.requireNonNull(evidenceClass, "evidenceClass");
        evidenceStatus = Objects.requireNonNull(evidenceStatus, "evidenceStatus");
        repositoryState = Objects.requireNonNull(repositoryState, "repositoryState");
        runtimeEnvironment = Objects.requireNonNull(runtimeEnvironment, "runtimeEnvironment");
        profileBinding = Objects.requireNonNull(profileBinding, "profileBinding");
        commandContract = Objects.requireNonNull(commandContract, "commandContract");
        retentionContract = Objects.requireNonNull(retentionContract, "retentionContract");
        artifacts = sortedArtifacts(artifacts);
        caveats = safeTextList(caveats, "caveats", false);
        excludedClaims = safeTextList(excludedClaims, "excludedClaims", false);
        passFailRules = safeTextList(passFailRules, "passFailRules", false);
        if (evidenceClass == EvidenceClass.PRODUCTION_CANDIDATE_EVIDENCE
                && repositoryState.workingTreeState() != WorkingTreeState.CLEAN) {
            throw new IllegalArgumentException("production-candidate evidence requires a clean working tree.");
        }
        if (evidenceClass == EvidenceClass.PRODUCTION_CANDIDATE_EVIDENCE
                && repositoryState.dirtyTreePolicy() != DirtyTreePolicy.CLEAN_REQUIRED_FOR_PRODUCTION_CANDIDATE) {
            throw new IllegalArgumentException("production-candidate evidence must use the clean-tree policy.");
        }
        if (evidenceClass == EvidenceClass.PRODUCTION_CANDIDATE_EVIDENCE
                && evidenceStatus == EvidenceStatus.CONTRACT_ONLY) {
            throw new IllegalArgumentException("production-candidate evidence must not use contract-only status.");
        }
    }

    boolean productionQualificationClaim() {
        return false;
    }

    String claimBoundaryStatement() {
        return CLAIM_BOUNDARY;
    }

    String stableManifestText() {
        final StringBuilder builder = new StringBuilder(2_048);
        appendLine(builder, "evidenceBundleVersion", this.evidenceBundleVersion);
        appendLine(builder, "evidenceBundleId", this.evidenceBundleId);
        appendLine(builder, "evidenceClass", this.evidenceClass.name());
        appendLine(builder, "evidenceStatus", this.evidenceStatus.name());
        appendLine(builder, "productionQualificationClaim", Boolean.toString(productionQualificationClaim()));
        appendLine(builder, "claimBoundaryStatement", claimBoundaryStatement());
        this.repositoryState.appendTo(builder);
        this.runtimeEnvironment.appendTo(builder);
        this.profileBinding.appendTo(builder);
        this.commandContract.appendTo(builder);
        this.retentionContract.appendTo(builder);
        appendList(builder, "caveat", this.caveats);
        appendList(builder, "excludedClaim", this.excludedClaims);
        appendList(builder, "passFailRule", this.passFailRules);
        for (int index = 0; index < this.artifacts.size(); index++) {
            this.artifacts.get(index).appendTo(builder, "artifact." + index + ".");
        }
        return builder.toString();
    }

    static String sha256(final Path artifact) throws IOException {
        Objects.requireNonNull(artifact, "artifact");
        final MessageDigest digest = newSha256Digest();
        final byte[] buffer = new byte[CHECKSUM_BUFFER_BYTES];
        try (InputStream input = new BufferedInputStream(Files.newInputStream(artifact))) {
            int read = input.read(buffer);
            while (read >= 0) {
                if (read > 0) {
                    digest.update(buffer, 0, read);
                }
                read = input.read(buffer);
            }
        }
        return HEX.formatHex(digest.digest());
    }

    private static MessageDigest newSha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is required by the Java platform.", exception);
        }
    }

    private static List<Artifact> sortedArtifacts(final List<Artifact> values) {
        Objects.requireNonNull(values, "artifacts");
        if (values.size() > MAX_LIST_ENTRIES) {
            throw new IllegalArgumentException("artifacts must not contain more than " + MAX_LIST_ENTRIES
                    + " entries.");
        }
        final ArrayList<Artifact> checked = new ArrayList<>(values);
        checked.sort(Comparator
                .comparing(Artifact::relativePath)
                .thenComparing(Artifact::kind)
                .thenComparing(Artifact::sha256));
        return List.copyOf(checked);
    }

    private static List<String> safeTextList(
            final List<String> values,
            final String name,
            final boolean sort) {
        Objects.requireNonNull(values, name);
        if (values.size() > MAX_LIST_ENTRIES) {
            throw new IllegalArgumentException(name + " must not contain more than " + MAX_LIST_ENTRIES + " entries.");
        }
        final ArrayList<String> checked = new ArrayList<>(values.size());
        for (String value : values) {
            checked.add(requireSafeText(value, name));
        }
        if (sort) {
            checked.sort(Comparator.naturalOrder());
        }
        return List.copyOf(checked);
    }

    private static void appendList(final StringBuilder builder, final String prefix, final List<String> values) {
        for (int index = 0; index < values.size(); index++) {
            appendLine(builder, prefix + "." + index, values.get(index));
        }
    }

    private static void appendLine(final StringBuilder builder, final String name, final String value) {
        builder.append(name).append('=').append(value).append(LINE_SEPARATOR);
    }

    private static void appendLine(final StringBuilder builder, final String name, final long value) {
        builder.append(name).append('=').append(value).append(LINE_SEPARATOR);
    }

    private static String requireSafeLabel(final String value, final String name) {
        final String checked = requireSafeBaseText(value, name);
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

    private static String requireSafeText(final String value, final String name) {
        final String checked = requireSafeBaseText(value, name);
        if (checked.charAt(0) == '/' || checked.indexOf('\\') >= 0 || checked.contains(" /")
                || checked.contains("=/")) {
            throw new IllegalArgumentException(name + " must not contain absolute local paths.");
        }
        if (containsWindowsDrivePath(checked)) {
            throw new IllegalArgumentException(name + " must not contain absolute local paths.");
        }
        return checked;
    }

    private static String requireGitSha1(final String value, final String name) {
        final String checked = Objects.requireNonNull(value, name);
        if (checked.length() != 40) {
            throw new IllegalArgumentException(name + " must be a 40-character lowercase hexadecimal Git SHA-1.");
        }
        for (int index = 0; index < checked.length(); index++) {
            final char character = checked.charAt(index);
            final boolean digit = character >= '0' && character <= '9';
            final boolean lowerHex = character >= 'a' && character <= 'f';
            if (!digit && !lowerHex) {
                throw new IllegalArgumentException(name + " must be a 40-character lowercase hexadecimal Git SHA-1.");
            }
        }
        return checked;
    }

    private static String requireSafeRelativePath(final String value, final String name) {
        final String checked = requireSafeBaseText(value, name);
        if (checked.charAt(0) == '/' || checked.indexOf('\\') >= 0 || containsWindowsDrivePath(checked)) {
            throw new IllegalArgumentException(name + " must be a safe relative path.");
        }
        if (".".equals(checked) || "..".equals(checked) || checked.contains("/../")
                || checked.startsWith("../") || checked.endsWith("/..") || checked.contains("//")) {
            throw new IllegalArgumentException(name + " must not contain relative traversal.");
        }
        return checked;
    }

    private static String requireSha256(final String value, final String name) {
        final String checked = Objects.requireNonNull(value, name);
        if (checked.length() != 64) {
            throw new IllegalArgumentException(name + " must be a SHA-256 lowercase hexadecimal digest.");
        }
        for (int index = 0; index < checked.length(); index++) {
            final char character = checked.charAt(index);
            final boolean digit = character >= '0' && character <= '9';
            final boolean lowerHex = character >= 'a' && character <= 'f';
            if (!digit && !lowerHex) {
                throw new IllegalArgumentException(name + " must be a SHA-256 lowercase hexadecimal digest.");
            }
        }
        return checked;
    }

    private static long requireNonNegative(final long value, final String name) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
        return value;
    }

    private static int requirePositive(final int value, final String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
        return value;
    }

    private static String requireSafeBaseText(final String value, final String name) {
        final String checked = Objects.requireNonNull(value, name);
        if (checked.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        if (checked.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException(name + " must not exceed " + MAX_TEXT_LENGTH + " characters.");
        }
        for (int index = 0; index < checked.length(); index++) {
            final char character = checked.charAt(index);
            if (character < ' ' || character == 127) {
                throw new IllegalArgumentException(name + " must not contain control characters.");
            }
        }
        rejectSensitiveText(checked, name);
        return checked;
    }

    private static void rejectSensitiveText(final String value, final String name) {
        final String normalized = value.toLowerCase(Locale.ROOT);
        if (normalized.contains("password")
                || normalized.contains("passwd")
                || normalized.contains("secret")
                || normalized.contains("credential")
                || normalized.contains("token")
                || normalized.contains("api_key")
                || normalized.contains("apikey")
                || normalized.contains("private_key")
                || normalized.contains("privatekey")) {
            throw new IllegalArgumentException(name + " must not contain secret-like text.");
        }
    }

    private static boolean containsWindowsDrivePath(final String text) {
        for (int index = 0; index + 2 < text.length(); index++) {
            final char first = text.charAt(index);
            if (((first >= 'A' && first <= 'Z') || (first >= 'a' && first <= 'z'))
                    && text.charAt(index + 1) == ':'
                    && (text.charAt(index + 2) == '/' || text.charAt(index + 2) == '\\')) {
                return true;
            }
        }
        return false;
    }

    enum EvidenceClass {
        PRODUCTION_CANDIDATE_EVIDENCE,
        MILESTONE_EVIDENCE,
        SMOKE_EVIDENCE,
        PROTOCOL_EVIDENCE,
        DIAGNOSTIC_EVIDENCE
    }

    enum EvidenceStatus {
        CONTRACT_ONLY,
        READY_FOR_REVIEW,
        FAILED,
        DISCARDED,
        RETAINED_CANDIDATE
    }

    enum WorkingTreeState {
        CLEAN,
        DIRTY_TRACKED_RECORDED,
        DIRTY_UNTRACKED_RECORDED,
        DIRTY_TRACKED_AND_UNTRACKED_RECORDED
    }

    enum DirtyTreePolicy {
        CLEAN_REQUIRED_FOR_PRODUCTION_CANDIDATE,
        DIRTY_RECORDED_FOR_MILESTONE_ONLY,
        DIRTY_REJECTED
    }

    enum RetentionDecision {
        LOCAL_IGNORED_ONLY,
        CURATED_SUMMARY_SELECTED,
        EXTERNAL_ARCHIVE_SELECTED,
        NOT_RETAINED_STALE_OR_DISCARDED
    }

    enum ArtifactKind {
        MANIFEST,
        REPORT,
        RAW_LOG,
        JMH_JSON,
        GC_PROFILE,
        STORAGE_REPORT,
        VALIDATION_LOG,
        CHECKSUMS,
        DIAGNOSTIC_OUTPUT
    }

    enum JmhMode {
        THROUGHPUT,
        AVERAGE_TIME,
        SAMPLE_TIME,
        SINGLE_SHOT_TIME
    }

    enum EvidenceTimeUnit {
        NANOSECONDS,
        MICROSECONDS,
        MILLISECONDS,
        SECONDS
    }

    enum EvidenceDurationUnit {
        MILLISECONDS("ms"),
        SECONDS("s"),
        MINUTES("m"),
        HOURS("h");

        private final String suffix;

        EvidenceDurationUnit(final String suffix) {
            this.suffix = suffix;
        }

        String suffix() {
            return this.suffix;
        }
    }

    enum CacheState {
        WARM_CACHE_ONLY,
        TRUE_COLD_CACHE_OPERATOR_PROTOCOL,
        BEST_EFFORT_COLD_CACHE,
        STORAGE_ACCOUNTING_ONLY,
        NOT_APPLICABLE
    }

    record RepositoryState(
            String repositoryCommit,
            String branchOrTag,
            WorkingTreeState workingTreeState,
            DirtyTreePolicy dirtyTreePolicy,
            String trackedStatusSummary,
            String untrackedStatusSummary) {

        RepositoryState {
            repositoryCommit = requireGitSha1(repositoryCommit, "repositoryCommit");
            branchOrTag = requireSafeLabel(branchOrTag, "branchOrTag");
            workingTreeState = Objects.requireNonNull(workingTreeState, "workingTreeState");
            dirtyTreePolicy = Objects.requireNonNull(dirtyTreePolicy, "dirtyTreePolicy");
            trackedStatusSummary = requireSafeText(trackedStatusSummary, "trackedStatusSummary");
            untrackedStatusSummary = requireSafeText(untrackedStatusSummary, "untrackedStatusSummary");
        }

        void appendTo(final StringBuilder builder) {
            appendLine(builder, "repositoryCommit", this.repositoryCommit);
            appendLine(builder, "repositoryBranchOrTag", this.branchOrTag);
            appendLine(builder, "workingTreeState", this.workingTreeState.name());
            appendLine(builder, "dirtyTreePolicy", this.dirtyTreePolicy.name());
            appendLine(builder, "trackedStatusSummary", this.trackedStatusSummary);
            appendLine(builder, "untrackedStatusSummary", this.untrackedStatusSummary);
        }
    }

    record RuntimeEnvironment(
            String javaRuntimeVersion,
            String javaVendor,
            String osName,
            String osVersion,
            String osArch,
            int availableProcessors,
            String cpuSummary,
            String memorySummary,
            String gcName,
            String heapSettings,
            String jvmFlags,
            String filesystemStorageType,
            String timestampPolicy,
            String timezonePolicy) {

        RuntimeEnvironment {
            javaRuntimeVersion = requireSafeText(javaRuntimeVersion, "javaRuntimeVersion");
            javaVendor = requireSafeText(javaVendor, "javaVendor");
            osName = requireSafeText(osName, "osName");
            osVersion = requireSafeText(osVersion, "osVersion");
            osArch = requireSafeText(osArch, "osArch");
            availableProcessors = requirePositive(availableProcessors, "availableProcessors");
            cpuSummary = requireSafeText(cpuSummary, "cpuSummary");
            memorySummary = requireSafeText(memorySummary, "memorySummary");
            gcName = requireSafeText(gcName, "gcName");
            heapSettings = requireSafeText(heapSettings, "heapSettings");
            jvmFlags = requireSafeText(jvmFlags, "jvmFlags");
            filesystemStorageType = requireSafeText(filesystemStorageType, "filesystemStorageType");
            timestampPolicy = requireSafeText(timestampPolicy, "timestampPolicy");
            timezonePolicy = requireSafeText(timezonePolicy, "timezonePolicy");
        }

        void appendTo(final StringBuilder builder) {
            appendLine(builder, "javaRuntimeVersion", this.javaRuntimeVersion);
            appendLine(builder, "javaVendor", this.javaVendor);
            appendLine(builder, "osName", this.osName);
            appendLine(builder, "osVersion", this.osVersion);
            appendLine(builder, "osArch", this.osArch);
            appendLine(builder, "availableProcessors", this.availableProcessors);
            appendLine(builder, "cpuSummary", this.cpuSummary);
            appendLine(builder, "memorySummary", this.memorySummary);
            appendLine(builder, "gcName", this.gcName);
            appendLine(builder, "heapSettings", this.heapSettings);
            appendLine(builder, "jvmFlags", this.jvmFlags);
            appendLine(builder, "filesystemStorageType", this.filesystemStorageType);
            appendLine(builder, "timestampPolicy", this.timestampPolicy);
            appendLine(builder, "timezonePolicy", this.timezonePolicy);
        }
    }

    record ProfileBinding(
            String profileId,
            int profileVersion,
            String workloadClass,
            String profileSource,
            String parameterMatrix) {

        ProfileBinding {
            profileId = requireSafeLabel(profileId, "profileId");
            profileVersion = requirePositive(profileVersion, "profileVersion");
            workloadClass = requireSafeText(workloadClass, "workloadClass");
            profileSource = requireSafeText(profileSource, "profileSource");
            parameterMatrix = requireSafeText(parameterMatrix, "parameterMatrix");
        }

        void appendTo(final StringBuilder builder) {
            appendLine(builder, "profileId", this.profileId);
            appendLine(builder, "profileVersion", this.profileVersion);
            appendLine(builder, "workloadClass", this.workloadClass);
            appendLine(builder, "profileSource", this.profileSource);
            appendLine(builder, "parameterMatrix", this.parameterMatrix);
        }
    }

    record CommandContract(
            String commandLine,
            String benchmarkClass,
            String benchmarkMethod,
            JmhMode jmhMode,
            int warmupIterations,
            EvidenceDuration warmupTime,
            int measurementIterations,
            EvidenceDuration measurementTime,
            int forks,
            int threads,
            EvidenceTimeUnit timeUnit,
            String profiler,
            EvidenceDuration timeout,
            CacheState cacheState,
            String validationCommand) {

        CommandContract {
            commandLine = requireSafeText(commandLine, "commandLine");
            benchmarkClass = requireSafeText(benchmarkClass, "benchmarkClass");
            benchmarkMethod = requireSafeText(benchmarkMethod, "benchmarkMethod");
            jmhMode = Objects.requireNonNull(jmhMode, "jmhMode");
            warmupIterations = requirePositive(warmupIterations, "warmupIterations");
            warmupTime = Objects.requireNonNull(warmupTime, "warmupTime");
            measurementIterations = requirePositive(measurementIterations, "measurementIterations");
            measurementTime = Objects.requireNonNull(measurementTime, "measurementTime");
            forks = requirePositive(forks, "forks");
            threads = requirePositive(threads, "threads");
            timeUnit = Objects.requireNonNull(timeUnit, "timeUnit");
            profiler = requireSafeText(profiler, "profiler");
            timeout = Objects.requireNonNull(timeout, "timeout");
            cacheState = Objects.requireNonNull(cacheState, "cacheState");
            validationCommand = requireSafeText(validationCommand, "validationCommand");
        }

        void appendTo(final StringBuilder builder) {
            appendLine(builder, "commandLine", this.commandLine);
            appendLine(builder, "benchmarkClass", this.benchmarkClass);
            appendLine(builder, "benchmarkMethod", this.benchmarkMethod);
            appendLine(builder, "jmhMode", this.jmhMode.name());
            appendLine(builder, "warmupIterations", this.warmupIterations);
            appendLine(builder, "warmupTime", this.warmupTime.stableText());
            appendLine(builder, "measurementIterations", this.measurementIterations);
            appendLine(builder, "measurementTime", this.measurementTime.stableText());
            appendLine(builder, "forks", this.forks);
            appendLine(builder, "threads", this.threads);
            appendLine(builder, "timeUnit", this.timeUnit.name());
            appendLine(builder, "profiler", this.profiler);
            appendLine(builder, "timeout", this.timeout.stableText());
            appendLine(builder, "cacheState", this.cacheState.name());
            appendLine(builder, "validationCommand", this.validationCommand);
        }
    }

    record EvidenceDuration(int amount, EvidenceDurationUnit unit) {

        EvidenceDuration {
            amount = requirePositive(amount, "amount");
            unit = Objects.requireNonNull(unit, "unit");
        }

        String stableText() {
            return Integer.toString(this.amount) + this.unit.suffix();
        }
    }

    record RetentionContract(
            RetentionDecision retentionDecision,
            String localEvidenceRoot,
            String curatedEvidenceRoot,
            String externalArchiveReference,
            String heavyRawArtifactPolicy,
            String staleArtifactPolicy) {

        RetentionContract {
            retentionDecision = Objects.requireNonNull(retentionDecision, "retentionDecision");
            localEvidenceRoot = requireSafeRelativePath(localEvidenceRoot, "localEvidenceRoot");
            curatedEvidenceRoot = requireSafeRelativePath(curatedEvidenceRoot, "curatedEvidenceRoot");
            externalArchiveReference = requireSafeText(externalArchiveReference, "externalArchiveReference");
            heavyRawArtifactPolicy = requireSafeText(heavyRawArtifactPolicy, "heavyRawArtifactPolicy");
            staleArtifactPolicy = requireSafeText(staleArtifactPolicy, "staleArtifactPolicy");
        }

        void appendTo(final StringBuilder builder) {
            appendLine(builder, "retentionDecision", this.retentionDecision.name());
            appendLine(builder, "localEvidenceRoot", this.localEvidenceRoot);
            appendLine(builder, "curatedEvidenceRoot", this.curatedEvidenceRoot);
            appendLine(builder, "externalArchiveReference", this.externalArchiveReference);
            appendLine(builder, "heavyRawArtifactPolicy", this.heavyRawArtifactPolicy);
            appendLine(builder, "staleArtifactPolicy", this.staleArtifactPolicy);
        }
    }

    record Artifact(
            String relativePath,
            ArtifactKind kind,
            long bytes,
            String sha256,
            RetentionDecision retentionDecision,
            String description) {

        Artifact {
            relativePath = requireSafeRelativePath(relativePath, "relativePath");
            kind = Objects.requireNonNull(kind, "kind");
            bytes = requireNonNegative(bytes, "bytes");
            sha256 = requireSha256(sha256, "sha256");
            retentionDecision = Objects.requireNonNull(retentionDecision, "retentionDecision");
            description = requireSafeText(description, "description");
        }

        void appendTo(final StringBuilder builder, final String prefix) {
            appendLine(builder, prefix + "path", this.relativePath);
            appendLine(builder, prefix + "kind", this.kind.name());
            appendLine(builder, prefix + "bytes", this.bytes);
            appendLine(builder, prefix + "sha256", this.sha256);
            appendLine(builder, prefix + "retentionDecision", this.retentionDecision.name());
            appendLine(builder, prefix + "description", this.description);
        }
    }
}
