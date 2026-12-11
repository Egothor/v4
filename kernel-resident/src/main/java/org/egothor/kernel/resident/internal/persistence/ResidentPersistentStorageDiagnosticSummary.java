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

import java.util.Objects;

/**
 * Closed-code interpretation summary for resident persistent storage accounting.
 *
 * <p>The summary is derived from an existing storage accounting report. It does not read files,
 * validate payloads, run fsck, execute cleanup, repair storage, or infer active state from a
 * directory scan.</p>
 */
record ResidentPersistentStorageDiagnosticSummary(
        DiagnosticCode activeStateSource,
        DiagnosticCode directoryScanRole,
        DiagnosticCode manifestReferencedRole,
        DiagnosticCode authoritativeBarrelRole,
        DiagnosticCode storageByteScope,
        DiagnosticCode runtimeAccountingScope,
        DiagnosticCode normalReopenValidationDepth,
        DiagnosticCode storageAccountingValidationDepth,
        DiagnosticCode explicitFsckValidationDepth,
        DiagnosticCode deepValidationState,
        DiagnosticCode fieldTermLookupSidecarRole,
        DiagnosticCode fieldTermLookupByteScope,
        DiagnosticCode unknownHandling,
        DiagnosticCode suspiciousHandling,
        DiagnosticCode temporaryHandling,
        int activeManifestReferencedFileCount,
        long activeManifestReferencedBytes,
        int retainedManifestReferencedFileCount,
        long retainedManifestReferencedBytes,
        int authoritativeBarrelFileCount,
        long authoritativeBarrelBytes,
        int fieldTermLookupSidecarFileCount,
        long fieldTermLookupSidecarBytes,
        int temporaryOrStagingFileCount,
        long temporaryOrStagingBytes,
        int unknownFileCount,
        long unknownBytes,
        int suspiciousFileCount,
        long suspiciousBytes,
        boolean fileEntryRowsTruncated) {

    ResidentPersistentStorageDiagnosticSummary {
        activeStateSource = requireCode(activeStateSource, "activeStateSource");
        directoryScanRole = requireCode(directoryScanRole, "directoryScanRole");
        manifestReferencedRole = requireCode(manifestReferencedRole, "manifestReferencedRole");
        authoritativeBarrelRole = requireCode(authoritativeBarrelRole, "authoritativeBarrelRole");
        storageByteScope = requireCode(storageByteScope, "storageByteScope");
        runtimeAccountingScope = requireCode(runtimeAccountingScope, "runtimeAccountingScope");
        normalReopenValidationDepth = requireCode(normalReopenValidationDepth, "normalReopenValidationDepth");
        storageAccountingValidationDepth = requireCode(
                storageAccountingValidationDepth,
                "storageAccountingValidationDepth");
        explicitFsckValidationDepth = requireCode(explicitFsckValidationDepth, "explicitFsckValidationDepth");
        deepValidationState = requireCode(deepValidationState, "deepValidationState");
        fieldTermLookupSidecarRole = requireCode(fieldTermLookupSidecarRole, "fieldTermLookupSidecarRole");
        fieldTermLookupByteScope = requireCode(fieldTermLookupByteScope, "fieldTermLookupByteScope");
        unknownHandling = requireCode(unknownHandling, "unknownHandling");
        suspiciousHandling = requireCode(suspiciousHandling, "suspiciousHandling");
        temporaryHandling = requireCode(temporaryHandling, "temporaryHandling");
        validateNonNegative("activeManifestReferencedFileCount", activeManifestReferencedFileCount);
        validateNonNegative("activeManifestReferencedBytes", activeManifestReferencedBytes);
        validateNonNegative("retainedManifestReferencedFileCount", retainedManifestReferencedFileCount);
        validateNonNegative("retainedManifestReferencedBytes", retainedManifestReferencedBytes);
        validateNonNegative("authoritativeBarrelFileCount", authoritativeBarrelFileCount);
        validateNonNegative("authoritativeBarrelBytes", authoritativeBarrelBytes);
        validateNonNegative("fieldTermLookupSidecarFileCount", fieldTermLookupSidecarFileCount);
        validateNonNegative("fieldTermLookupSidecarBytes", fieldTermLookupSidecarBytes);
        validateNonNegative("temporaryOrStagingFileCount", temporaryOrStagingFileCount);
        validateNonNegative("temporaryOrStagingBytes", temporaryOrStagingBytes);
        validateNonNegative("unknownFileCount", unknownFileCount);
        validateNonNegative("unknownBytes", unknownBytes);
        validateNonNegative("suspiciousFileCount", suspiciousFileCount);
        validateNonNegative("suspiciousBytes", suspiciousBytes);
    }

    static ResidentPersistentStorageDiagnosticSummary from(final ResidentPersistentStorageReport report) {
        Objects.requireNonNull(report, "report");
        final ResidentPersistentStorageFamilySummary activeManifestReferenced = classificationSummary(
                report,
                ResidentPersistentFileClassification.ACTIVE_MANIFEST_REFERENCED);
        final ResidentPersistentStorageFamilySummary retainedManifestReferenced = classificationSummary(
                report,
                ResidentPersistentFileClassification.RETAINED_MANIFEST_REFERENCED);
        final ResidentPersistentStorageFamilySummary authoritativeBarrels = familySummary(
                report,
                ResidentPersistentFileFamily.BARREL_GDBB);
        final ResidentPersistentStorageFamilySummary fieldTermLookupSidecars = familySummary(
                report,
                ResidentPersistentFileFamily.FIELD_TERM_LOOKUP_GDBFTK);
        final ResidentPersistentStorageFamilySummary temporaryPublication = classificationSummary(
                report,
                ResidentPersistentFileClassification.TEMPORARY_PUBLICATION);
        final ResidentPersistentStorageFamilySummary stagingArtifacts = classificationSummary(
                report,
                ResidentPersistentFileClassification.STAGING_ARTIFACT);
        final ResidentPersistentStorageFamilySummary unknown = classificationSummary(
                report,
                ResidentPersistentFileClassification.UNKNOWN);
        final ResidentPersistentStorageFamilySummary suspicious = classificationSummary(
                report,
                ResidentPersistentFileClassification.SUSPICIOUS_UNKNOWN);
        final int temporaryCount = Math.addExact(
                temporaryPublication.fileCount(),
                stagingArtifacts.fileCount());
        final long temporaryBytes = Math.addExact(
                temporaryPublication.bytes(),
                stagingArtifacts.bytes());
        return new ResidentPersistentStorageDiagnosticSummary(
                DiagnosticCode.ACTIVE_STATE_FROM_CURRENT_MANIFEST,
                DiagnosticCode.DIRECTORY_SCAN_ACCOUNTING_ONLY,
                activeManifestReferenced.fileCount() > 0
                        ? DiagnosticCode.AUTHORITATIVE_MANIFEST_REFERENCED
                        : DiagnosticCode.NOT_APPLICABLE,
                authoritativeBarrels.fileCount() > 0
                        ? DiagnosticCode.AUTHORITATIVE_BARREL_BOUND
                        : DiagnosticCode.NOT_APPLICABLE,
                DiagnosticCode.STORAGE_BYTES_ONLY,
                DiagnosticCode.RETAINED_RUNTIME_ACCOUNTING_SEPARATE,
                DiagnosticCode.SHALLOW_REOPEN_VALIDATION,
                DiagnosticCode.STORAGE_ACCOUNTING_METADATA_VALIDATION,
                DiagnosticCode.EXPLICIT_FSCK_VALIDATION_AVAILABLE,
                DiagnosticCode.DEEP_VALIDATION_NOT_RUN,
                fieldTermLookupSidecars.fileCount() > 0
                        ? DiagnosticCode.OPTIONAL_DERIVED_OWNER_BOUND
                        : DiagnosticCode.NOT_APPLICABLE,
                fieldTermLookupSidecars.fileCount() > 0
                        ? DiagnosticCode.STORAGE_BYTES_ONLY
                        : DiagnosticCode.NOT_APPLICABLE,
                unknown.fileCount() > 0 ? DiagnosticCode.UNKNOWN_PRESERVED : DiagnosticCode.NOT_APPLICABLE,
                suspicious.fileCount() > 0
                        ? DiagnosticCode.SUSPICIOUS_PRESERVED
                        : DiagnosticCode.NOT_APPLICABLE,
                temporaryCount > 0 ? DiagnosticCode.TEMPORARY_OR_STAGING : DiagnosticCode.NOT_APPLICABLE,
                activeManifestReferenced.fileCount(),
                activeManifestReferenced.bytes(),
                retainedManifestReferenced.fileCount(),
                retainedManifestReferenced.bytes(),
                authoritativeBarrels.fileCount(),
                authoritativeBarrels.bytes(),
                fieldTermLookupSidecars.fileCount(),
                fieldTermLookupSidecars.bytes(),
                temporaryCount,
                temporaryBytes,
                unknown.fileCount(),
                unknown.bytes(),
                suspicious.fileCount(),
                suspicious.bytes(),
                report.fileEntries().size() < report.totalFileCount());
    }

    enum DiagnosticCode {
        ACTIVE_STATE_FROM_CURRENT_MANIFEST,
        DIRECTORY_SCAN_ACCOUNTING_ONLY,
        AUTHORITATIVE_MANIFEST_REFERENCED,
        AUTHORITATIVE_BARREL_BOUND,
        OPTIONAL_DERIVED_OWNER_BOUND,
        STORAGE_BYTES_ONLY,
        RETAINED_RUNTIME_ACCOUNTING_SEPARATE,
        SHALLOW_REOPEN_VALIDATION,
        STORAGE_ACCOUNTING_METADATA_VALIDATION,
        EXPLICIT_FSCK_VALIDATION_AVAILABLE,
        DEEP_VALIDATION_NOT_RUN,
        UNKNOWN_PRESERVED,
        SUSPICIOUS_PRESERVED,
        TEMPORARY_OR_STAGING,
        NOT_APPLICABLE
    }

    private static ResidentPersistentStorageFamilySummary familySummary(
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

    private static DiagnosticCode requireCode(final DiagnosticCode code, final String name) {
        return Objects.requireNonNull(code, name);
    }

    private static void validateNonNegative(final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }

    private static void validateNonNegative(final String name, final long value) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }
}
