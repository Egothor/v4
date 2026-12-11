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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Internal B9h3 evidence bundle/report contract metadata.
 *
 * <p>The contract is source-level metadata for later B9 evidence runs. It does not execute
 * commands, inspect the host environment, write artifacts, define a persistent format, expose a
 * public API, or claim production qualification.</p>
 */
record ResidentB9EvidenceBundleReport(
        Metadata metadata,
        CommandLog commandLog,
        EnvironmentMetadata environmentMetadata,
        ResidentB9StorageProfileReport storageProfileReport,
        List<Caveat> caveats) {

    private static final int MAX_TEXT_LENGTH = 2_048;
    private static final int MAX_LIST_ENTRIES = 32;
    private static final String LINE_SEPARATOR = "\n";
    private static final String NOT_PRODUCTION_QUALIFICATION = "NO_PRODUCTION_QUALIFICATION_CLAIM";
    private static final ResidentPersistentStorageFamilySummary ZERO_SUMMARY =
            new ResidentPersistentStorageFamilySummary(0, 0L);

    ResidentB9EvidenceBundleReport {
        metadata = Objects.requireNonNull(metadata, "metadata");
        commandLog = Objects.requireNonNull(commandLog, "commandLog");
        environmentMetadata = Objects.requireNonNull(environmentMetadata, "environmentMetadata");
        storageProfileReport = Objects.requireNonNull(storageProfileReport, "storageProfileReport");
        caveats = sortedCaveats(caveats, "caveats");
        if (!metadata.profileId().equals(storageProfileReport.profileId())
                || metadata.profileVersion() != storageProfileReport.profileVersion()) {
            throw new IllegalArgumentException("evidence metadata must match the storage profile binding.");
        }
        if (!metadata.profileId().equals(commandLog.profileId())
                || metadata.profileVersion() != commandLog.profileVersion()) {
            throw new IllegalArgumentException("command log must match the evidence profile binding.");
        }
        if (!metadata.repositoryCommit().equals(environmentMetadata.repositoryCommit())) {
            throw new IllegalArgumentException("environment metadata must use the evidence repository commit.");
        }
    }

    boolean productionQualificationClaim() {
        return false;
    }

    String productionQualificationStatus() {
        return NOT_PRODUCTION_QUALIFICATION;
    }

    String stableSummary() {
        final StringBuilder builder = new StringBuilder(768);
        appendLine(builder, "evidenceBundleId", this.metadata.evidenceBundleId());
        appendLine(builder, "evidenceKind", this.metadata.evidenceKind().name());
        appendLine(builder, "profileId", this.metadata.profileId());
        appendLine(builder, "profileVersion", Integer.toString(this.metadata.profileVersion()));
        appendLine(builder, "evidenceClassification", this.metadata.evidenceClassification().name());
        appendLine(builder, "productionQualificationStatus", productionQualificationStatus());
        appendLine(builder, "status", this.metadata.status().name());
        appendLine(builder, "sourceFixtureOrBenchmarkBinding", this.metadata.sourceFixtureOrBenchmarkBinding());
        appendLine(builder, "runLabel", this.metadata.runLabel());
        appendLine(builder, "createdBy", this.metadata.createdBy());
        appendLine(builder, "resultFileName", this.metadata.resultFileName());
        appendLine(builder, "repositoryCommit", this.metadata.repositoryCommit());
        appendLine(builder, "benchmarkClass", this.metadata.benchmarkClass());
        appendLine(builder, "benchmarkMethod", this.metadata.benchmarkMethod());
        appendLine(builder, "commandLine", this.commandLog.commandLine());
        appendLine(builder, "workingDirectoryPolicy", this.commandLog.workingDirectoryPolicy().name());
        appendLine(builder, "gradleTask", this.commandLog.gradleTask());
        appendJoined(builder, "jvmOrJmhParameters", this.commandLog.jvmOrJmhParameters());
        appendJoined(builder, "outputFileNames", this.commandLog.outputFileNames());
        appendLine(builder, "exitStatus", this.commandLog.exitStatus());
        appendLine(builder, "commandStartTimestampPolicy", this.commandLog.startTimestampPolicy());
        appendLine(builder, "commandEndTimestampPolicy", this.commandLog.endTimestampPolicy());
        appendLine(builder, "osName", this.environmentMetadata.osName());
        appendLine(builder, "osVersion", this.environmentMetadata.osVersion());
        appendLine(builder, "osArch", this.environmentMetadata.osArch());
        appendLine(builder, "processorSummary", this.environmentMetadata.processorSummary());
        appendLine(builder, "ramSummary", this.environmentMetadata.ramSummary());
        appendLine(builder, "filesystemStorageType", this.environmentMetadata.filesystemStorageType());
        appendLine(builder, "jdkVersion", this.environmentMetadata.jdkVersion());
        appendLine(builder, "jdkVendor", this.environmentMetadata.jdkVendor());
        appendLine(builder, "gcConfiguration", this.environmentMetadata.gcConfiguration());
        appendJoined(builder, "jvmFlags", this.environmentMetadata.jvmFlags());
        appendLine(builder, "gradleOrJmhCommandLine", this.environmentMetadata.gradleOrJmhCommandLine());
        appendLine(builder, "workingTreeCleanliness", this.environmentMetadata.workingTreeCleanliness());
        appendLine(builder, "environmentTimestampPolicy", this.environmentMetadata.timestampPolicy());
        appendLine(builder, "storageProfileFamily", this.storageProfileReport.profileFamily());
        appendLine(builder, "storageRootClassificationContext",
                this.storageProfileReport.storageRootClassificationContext());
        appendLine(builder, "generatedFixtureDescription", this.storageProfileReport.generatedFixtureDescription());
        appendLine(builder, "fixtureClassification", this.storageProfileReport.fixtureClassification());
        appendLine(builder, "storageObservedByteScope", this.storageProfileReport.observedByteScope());
        appendLine(builder, "storageTotalFileCount",
                Integer.toString(this.storageProfileReport.storageReport().totalFileCount()));
        appendLine(builder, "storageTotalBytes",
                Long.toString(this.storageProfileReport.observedTopLevelRegularFileBytes()));
        appendLine(builder, "storageActiveBytes",
                Long.toString(this.storageProfileReport.storageReport().activeBytes()));
        appendLine(builder, "storageRetainedBytes",
                Long.toString(this.storageProfileReport.storageReport().retainedBytes()));
        appendLine(builder, "storageObsoleteBytes",
                Long.toString(this.storageProfileReport.storageReport().obsoleteBytes()));
        appendLine(builder, "storageAuxiliaryBytes",
                Long.toString(this.storageProfileReport.storageReport().auxiliaryBytes()));
        appendLine(builder, "storageTemporaryOrStagingBytes",
                Long.toString(this.storageProfileReport.storageReport().temporaryOrStagingBytes()));
        appendLine(builder, "storageUnknownBytes",
                Long.toString(this.storageProfileReport.storageReport().unknownBytes()));
        appendLine(builder, "storageSuspiciousUnknownBytes",
                Long.toString(this.storageProfileReport.storageReport().suspiciousUnknownBytes()));
        appendLine(builder, "storageSkippedUnreadableFileCount",
                Integer.toString(this.storageProfileReport.storageReport().skippedUnreadableFileCount()));
        appendEnumNames(builder, "expectedStorageArtifactFamilies",
                sortedArtifactFamilies(this.storageProfileReport.expectedStorageArtifactFamilies()));
        appendEnumNames(builder, "missingStorageFileFamilies",
                sortedFileFamilies(this.storageProfileReport.missingExpectedFamilies()));
        appendFamilySummaries(builder, this.storageProfileReport.storageReport());
        appendClassificationSummaries(builder, this.storageProfileReport.storageReport());
        appendCaveats(builder, "commandCaveats", this.commandLog.caveats());
        appendCaveats(builder, "bundleCaveats", this.caveats);
        return builder.toString();
    }

    private static void appendLine(final StringBuilder builder, final String name, final String value) {
        builder.append(name).append('=').append(value).append(LINE_SEPARATOR);
    }

    private static void appendJoined(final StringBuilder builder, final String name, final List<String> values) {
        builder.append(name).append('=');
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append(values.get(index));
        }
        builder.append(LINE_SEPARATOR);
    }

    private static void appendEnumNames(final StringBuilder builder, final String name, final List<?> values) {
        builder.append(name).append('=');
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append(values.get(index));
        }
        builder.append(LINE_SEPARATOR);
    }

    private static void appendCaveats(
            final StringBuilder builder,
            final String name,
            final List<Caveat> values) {
        builder.append(name).append('=');
        for (int index = 0; index < values.size(); index++) {
            final Caveat caveat = values.get(index);
            if (index > 0) {
                builder.append(',');
            }
            builder.append(caveat.severity().name())
                    .append(':')
                    .append(caveat.code())
                    .append(':')
                    .append(caveat.blocksProductionQualification());
        }
        builder.append(LINE_SEPARATOR);
    }

    private static List<ResidentB9StorageArtifactFamily> sortedArtifactFamilies(
            final java.util.Set<ResidentB9StorageArtifactFamily> values) {
        final ArrayList<ResidentB9StorageArtifactFamily> sorted = new ArrayList<>(values);
        sorted.sort(Comparator.comparingInt(Enum::ordinal));
        return List.copyOf(sorted);
    }

    private static List<ResidentPersistentFileFamily> sortedFileFamilies(
            final java.util.Set<ResidentPersistentFileFamily> values) {
        final ArrayList<ResidentPersistentFileFamily> sorted = new ArrayList<>(values);
        sorted.sort(Comparator.comparingInt(Enum::ordinal));
        return List.copyOf(sorted);
    }

    private static void appendFamilySummaries(
            final StringBuilder builder,
            final ResidentPersistentStorageReport report) {
        for (ResidentPersistentFileFamily family : ResidentPersistentFileFamily.values()) {
            final ResidentPersistentStorageFamilySummary summary =
                    report.summariesByFamily().getOrDefault(family, ZERO_SUMMARY);
            appendLine(builder, "storageFamily." + family.name() + ".count", Integer.toString(summary.fileCount()));
            appendLine(builder, "storageFamily." + family.name() + ".bytes", Long.toString(summary.bytes()));
        }
    }

    private static void appendClassificationSummaries(
            final StringBuilder builder,
            final ResidentPersistentStorageReport report) {
        for (ResidentPersistentFileClassification classification : ResidentPersistentFileClassification.values()) {
            final ResidentPersistentStorageFamilySummary summary =
                    report.summariesByClassification().getOrDefault(classification, ZERO_SUMMARY);
            appendLine(builder, "storageClassification." + classification.name() + ".count",
                    Integer.toString(summary.fileCount()));
            appendLine(builder, "storageClassification." + classification.name() + ".bytes",
                    Long.toString(summary.bytes()));
        }
    }

    enum EvidenceKind {
        STORAGE_OVERHEAD_ACCOUNTING,
        WARM_CACHE_JMH,
        COLD_CACHE_OPERATOR_PROTOCOL,
        STRESS_SOAK,
        CLEANUP_STORAGE,
        REOPEN_STORAGE,
        ALLOCATION_GC_PROFILE,
        DIAGNOSTIC_RUN
    }

    enum EvidenceClassification {
        SOURCE_FIXTURE_ONLY,
        MILESTONE_EVIDENCE_CONTRACT,
        MILESTONE_EVIDENCE_REQUIRED_LATER,
        SELECTED_STORAGE_OVERHEAD_MILESTONE_EVIDENCE,
        DIAGNOSTIC_ONLY
    }

    enum EvidenceStatus {
        CONTRACT_ONLY,
        PLANNED_RUN,
        COMPLETED_MILESTONE_EVIDENCE,
        FAILED,
        CAVEATED
    }

    enum WorkingDirectoryPolicy {
        REPOSITORY_ROOT_RELATIVE,
        SANITIZED_RELATIVE,
        OPERATOR_RECORDED_NOT_COMMITTED
    }

    enum CaveatSeverity {
        INFO,
        WARNING,
        FAILURE,
        BLOCKS_PRODUCTION_QUALIFICATION
    }

    record Metadata(
            String evidenceBundleId,
            EvidenceKind evidenceKind,
            String profileId,
            int profileVersion,
            EvidenceClassification evidenceClassification,
            String sourceFixtureOrBenchmarkBinding,
            String runLabel,
            String createdBy,
            String repositoryCommit,
            String benchmarkClass,
            String benchmarkMethod,
            String resultFileName,
            EvidenceStatus status) {

        Metadata {
            evidenceBundleId = requireSafeLabel(evidenceBundleId, "evidenceBundleId");
            evidenceKind = Objects.requireNonNull(evidenceKind, "evidenceKind");
            profileId = requireSafeLabel(profileId, "profileId");
            profileVersion = requirePositive(profileVersion, "profileVersion");
            evidenceClassification = Objects.requireNonNull(evidenceClassification, "evidenceClassification");
            sourceFixtureOrBenchmarkBinding =
                    requireSafeText(sourceFixtureOrBenchmarkBinding, "sourceFixtureOrBenchmarkBinding");
            runLabel = requireSafeLabel(runLabel, "runLabel");
            createdBy = requireSafeLabel(createdBy, "createdBy");
            repositoryCommit = requireSafeLabel(repositoryCommit, "repositoryCommit");
            benchmarkClass = requireSafeText(benchmarkClass, "benchmarkClass");
            benchmarkMethod = requireSafeText(benchmarkMethod, "benchmarkMethod");
            resultFileName = requireSafeFileName(resultFileName, "resultFileName");
            status = Objects.requireNonNull(status, "status");
        }
    }

    record CommandLog(
            String commandLine,
            WorkingDirectoryPolicy workingDirectoryPolicy,
            String gradleTask,
            String profileId,
            int profileVersion,
            List<String> jvmOrJmhParameters,
            List<String> outputFileNames,
            String exitStatus,
            String startTimestampPolicy,
            String endTimestampPolicy,
            List<Caveat> caveats) {

        CommandLog {
            commandLine = requireSafeCommandText(commandLine, "commandLine");
            workingDirectoryPolicy = Objects.requireNonNull(workingDirectoryPolicy, "workingDirectoryPolicy");
            gradleTask = requireSafeText(gradleTask, "gradleTask");
            profileId = requireSafeLabel(profileId, "profileId");
            profileVersion = requirePositive(profileVersion, "profileVersion");
            jvmOrJmhParameters = safeTextList(jvmOrJmhParameters, "jvmOrJmhParameters", false);
            outputFileNames = safeTextList(outputFileNames, "outputFileNames", true);
            exitStatus = requireSafeLabel(exitStatus, "exitStatus");
            startTimestampPolicy = requireSafeText(startTimestampPolicy, "startTimestampPolicy");
            endTimestampPolicy = requireSafeText(endTimestampPolicy, "endTimestampPolicy");
            caveats = sortedCaveats(caveats, "caveats");
        }
    }

    record EnvironmentMetadata(
            String osName,
            String osVersion,
            String osArch,
            String processorSummary,
            String ramSummary,
            String filesystemStorageType,
            String jdkVersion,
            String jdkVendor,
            String gcConfiguration,
            List<String> jvmFlags,
            String gradleOrJmhCommandLine,
            String repositoryCommit,
            String workingTreeCleanliness,
            String timestampPolicy) {

        EnvironmentMetadata {
            osName = requireSafeText(osName, "osName");
            osVersion = requireSafeText(osVersion, "osVersion");
            osArch = requireSafeText(osArch, "osArch");
            processorSummary = requireSafeText(processorSummary, "processorSummary");
            ramSummary = requireSafeText(ramSummary, "ramSummary");
            filesystemStorageType = requireSafeText(filesystemStorageType, "filesystemStorageType");
            jdkVersion = requireSafeText(jdkVersion, "jdkVersion");
            jdkVendor = requireSafeText(jdkVendor, "jdkVendor");
            gcConfiguration = requireSafeText(gcConfiguration, "gcConfiguration");
            jvmFlags = safeTextList(jvmFlags, "jvmFlags", false);
            gradleOrJmhCommandLine = requireSafeCommandText(gradleOrJmhCommandLine, "gradleOrJmhCommandLine");
            repositoryCommit = requireSafeLabel(repositoryCommit, "repositoryCommit");
            workingTreeCleanliness = requireSafeText(workingTreeCleanliness, "workingTreeCleanliness");
            timestampPolicy = requireSafeText(timestampPolicy, "timestampPolicy");
        }
    }

    record Caveat(
            CaveatSeverity severity,
            String code,
            String message,
            boolean blocksProductionQualification) {

        Caveat {
            severity = Objects.requireNonNull(severity, "severity");
            code = requireSafeLabel(code, "code");
            message = requireSafeText(message, "message");
            if (severity == CaveatSeverity.BLOCKS_PRODUCTION_QUALIFICATION && !blocksProductionQualification) {
                throw new IllegalArgumentException("blocking production caveats must be marked as blocking.");
            }
        }
    }

    private static int requirePositive(final int value, final String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
        return value;
    }

    private static String requireSafeLabel(final String value, final String name) {
        final String checked = requireSafeText(value, name);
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

    private static String requireSafeFileName(final String value, final String name) {
        final String checked = requireSafeLabel(value, name);
        if (".".equals(checked) || "..".equals(checked)) {
            throw new IllegalArgumentException(name + " must not use relative traversal names.");
        }
        if (checked.indexOf(':') >= 0 || startsWithWindowsDrivePrefix(checked)) {
            throw new IllegalArgumentException(name + " must not use host-specific path syntax.");
        }
        return checked;
    }

    private static List<String> safeTextList(
            final List<String> values,
            final String name,
            final boolean fileNames) {
        Objects.requireNonNull(values, name);
        if (values.size() > MAX_LIST_ENTRIES) {
            throw new IllegalArgumentException(name + " must not contain more than " + MAX_LIST_ENTRIES + " entries.");
        }
        final ArrayList<String> checked = new ArrayList<>(values.size());
        for (String value : values) {
            if (fileNames) {
                checked.add(requireSafeFileName(value, name));
            } else {
                checked.add(requireSafeText(value, name));
            }
        }
        if (fileNames) {
            checked.sort(Comparator.naturalOrder());
        }
        return List.copyOf(checked);
    }

    private static List<Caveat> sortedCaveats(final List<Caveat> values, final String name) {
        Objects.requireNonNull(values, name);
        if (values.size() > MAX_LIST_ENTRIES) {
            throw new IllegalArgumentException(name + " must not contain more than " + MAX_LIST_ENTRIES + " entries.");
        }
        final ArrayList<Caveat> checked = new ArrayList<>(values);
        checked.sort(Comparator
                .comparing((final Caveat caveat) -> caveat.severity().ordinal())
                .thenComparing(Caveat::code)
                .thenComparing(Caveat::message));
        return List.copyOf(checked);
    }

    private static String requireSafeText(final String value, final String name) {
        final String checked = requireSafeBaseText(value, name);
        for (int index = 0; index < checked.length(); index++) {
            final char character = checked.charAt(index);
            if (character == '/' || character == '\\') {
                throw new IllegalArgumentException(name + " must not contain local path separators.");
            }
        }
        return checked;
    }

    private static String requireSafeCommandText(final String value, final String name) {
        final String checked = requireSafeBaseText(value, name);
        if (checked.indexOf('\\') >= 0) {
            throw new IllegalArgumentException(name + " must not contain host-specific path separators.");
        }
        if (checked.charAt(0) == '/' || checked.contains(" /") || checked.contains("=/")) {
            throw new IllegalArgumentException(name + " must not contain absolute local paths.");
        }
        if (containsWindowsDrivePath(checked)) {
            throw new IllegalArgumentException(name + " must not contain absolute local paths.");
        }
        return checked;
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

    private static boolean startsWithWindowsDrivePrefix(final String fileName) {
        return fileName.length() >= 2
                && fileName.charAt(1) == ':'
                && ((fileName.charAt(0) >= 'A' && fileName.charAt(0) <= 'Z')
                        || (fileName.charAt(0) >= 'a' && fileName.charAt(0) <= 'z'));
    }

    private static boolean containsWindowsDrivePath(final String text) {
        for (int index = 0; index + 2 < text.length(); index++) {
            final char first = text.charAt(index);
            if (((first >= 'A' && first <= 'Z') || (first >= 'a' && first <= 'z'))
                    && text.charAt(index + 1) == ':'
                    && text.charAt(index + 2) == '/') {
                return true;
            }
        }
        return false;
    }
}
