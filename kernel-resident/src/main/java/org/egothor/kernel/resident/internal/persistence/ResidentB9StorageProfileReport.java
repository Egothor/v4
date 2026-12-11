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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Internal B9h2 binding between G11 profile labels and persistent storage accounting reports.
 *
 * <p>The type is source fixture metadata only. It does not define a persistent format, evidence
 * bundle format, public API, benchmark result, or production qualification claim.</p>
 */
record ResidentB9StorageProfileReport(
        String profileId,
        int profileVersion,
        String profileFamily,
        String evidenceClassification,
        String storageRootClassificationContext,
        String generatedFixtureDescription,
        Set<ResidentB9StorageArtifactFamily> expectedStorageArtifactFamilies,
        String fixtureClassification,
        boolean productionEvidenceClaim,
        ResidentPersistentStorageReport storageReport,
        Set<ResidentPersistentFileFamily> expectedFileFamilyCoverage,
        String observedByteScope) {

    private static final String PRODUCTION_EVIDENCE_CLASSIFICATION = "B9_PRODUCTION_EVIDENCE_REQUIRED_LATER";
    private static final String TOP_LEVEL_REGULAR_FILE_SCOPE = "OBSERVED_TOP_LEVEL_REGULAR_FILE_BYTES";

    ResidentB9StorageProfileReport {
        profileId = requireNonBlank(profileId, "profileId");
        if (profileVersion <= 0) {
            throw new IllegalArgumentException("profileVersion must be positive: " + profileVersion);
        }
        profileFamily = requireNonBlank(profileFamily, "profileFamily");
        evidenceClassification = requireNonBlank(evidenceClassification, "evidenceClassification");
        storageRootClassificationContext =
                requireNonBlank(storageRootClassificationContext, "storageRootClassificationContext");
        generatedFixtureDescription = requireNonBlank(generatedFixtureDescription, "generatedFixtureDescription");
        expectedStorageArtifactFamilies = Set.copyOf(expectedStorageArtifactFamilies);
        if (expectedStorageArtifactFamilies.isEmpty()) {
            throw new IllegalArgumentException("expectedStorageArtifactFamilies must not be empty.");
        }
        fixtureClassification = requireNonBlank(fixtureClassification, "fixtureClassification");
        storageReport = Objects.requireNonNull(storageReport, "storageReport");
        expectedFileFamilyCoverage = Set.copyOf(expectedFileFamilyCoverage);
        if (expectedFileFamilyCoverage.isEmpty()) {
            throw new IllegalArgumentException("expectedFileFamilyCoverage must not be empty.");
        }
        observedByteScope = requireNonBlank(observedByteScope, "observedByteScope");
        if (productionEvidenceClaim || PRODUCTION_EVIDENCE_CLASSIFICATION.equals(evidenceClassification)) {
            throw new IllegalArgumentException("Profile-bound storage reports must not claim production evidence.");
        }
        validateRelativeFileNames(storageReport);
    }

    static ResidentB9StorageProfileReport bind(
            final String profileId,
            final int profileVersion,
            final String profileFamily,
            final String evidenceClassification,
            final String storageRootClassificationContext,
            final String generatedFixtureDescription,
            final Set<ResidentB9StorageArtifactFamily> expectedStorageArtifactFamilies,
            final String fixtureClassification,
            final boolean productionEvidenceClaim,
            final ResidentPersistentStorageReport storageReport) {
        final Set<ResidentPersistentFileFamily> expectedFileFamilies =
                accountingFamilies(expectedStorageArtifactFamilies);
        return new ResidentB9StorageProfileReport(
                profileId,
                profileVersion,
                profileFamily,
                evidenceClassification,
                storageRootClassificationContext,
                generatedFixtureDescription,
                expectedStorageArtifactFamilies,
                fixtureClassification,
                productionEvidenceClaim,
                storageReport,
                expectedFileFamilies,
                TOP_LEVEL_REGULAR_FILE_SCOPE);
    }

    Set<ResidentPersistentFileFamily> missingExpectedFamilies() {
        final EnumSet<ResidentPersistentFileFamily> missing = EnumSet.noneOf(ResidentPersistentFileFamily.class);
        for (ResidentPersistentFileFamily family : this.expectedFileFamilyCoverage) {
            if (!this.storageReport.summariesByFamily().containsKey(family)
                    || this.storageReport.summariesByFamily().get(family).fileCount() == 0) {
                missing.add(family);
            }
        }
        return Set.copyOf(missing);
    }

    long observedTopLevelRegularFileBytes() {
        return this.storageReport.totalBytes();
    }

    static Set<ResidentPersistentFileFamily> accountingFamilies(
            final Set<ResidentB9StorageArtifactFamily> artifactFamilies) {
        Objects.requireNonNull(artifactFamilies, "artifactFamilies");
        final EnumSet<ResidentPersistentFileFamily> families = EnumSet.noneOf(ResidentPersistentFileFamily.class);
        for (ResidentB9StorageArtifactFamily artifactFamily : artifactFamilies) {
            families.add(accountingFamily(artifactFamily));
        }
        return Set.copyOf(families);
    }

    private static ResidentPersistentFileFamily accountingFamily(final ResidentB9StorageArtifactFamily artifactFamily) {
        Objects.requireNonNull(artifactFamily, "artifactFamily");
        return switch (artifactFamily) {
            case BARREL -> ResidentPersistentFileFamily.BARREL_GDBB;
            case LIVE_DOCS -> ResidentPersistentFileFamily.LIVEDOCS_GDBLD;
            case DOCUMENT_KEY_INDEX -> ResidentPersistentFileFamily.DOCUMENT_KEY_INDEX_GDBDK;
            case DOCUMENT_KEY_FILTER -> ResidentPersistentFileFamily.DOCUMENT_KEY_FILTER_GDBKF;
            case LOCAL_LEXICON -> ResidentPersistentFileFamily.LOCAL_LEXICON_GDBLX;
            case POSITIONS -> ResidentPersistentFileFamily.POSITIONS_GDBPOS;
            case FIELD_TERM_LOOKUP -> ResidentPersistentFileFamily.FIELD_TERM_LOOKUP_GDBFTK;
            case SKIP_DIRECTORY -> ResidentPersistentFileFamily.SKIP_DIRECTORY_GDBSK;
            case MANIFEST -> ResidentPersistentFileFamily.MANIFEST;
            case CURRENT -> ResidentPersistentFileFamily.CURRENT_POINTER;
            case TEMPORARY -> ResidentPersistentFileFamily.TEMPORARY_PUBLICATION;
            case STAGING_DIRECTORY_OR_ARTIFACT -> ResidentPersistentFileFamily.STAGING_DIRECTORY_OR_ARTIFACT;
            case WRITE_LOCK -> ResidentPersistentFileFamily.WRITE_LOCK;
            case UNKNOWN -> ResidentPersistentFileFamily.UNKNOWN;
            case SUSPICIOUS_UNKNOWN -> ResidentPersistentFileFamily.SUSPICIOUS_UNKNOWN;
        };
    }

    private static void validateRelativeFileNames(final ResidentPersistentStorageReport storageReport) {
        for (ResidentPersistentStorageFileEntry fileEntry : storageReport.fileEntries()) {
            validateSafeTopLevelFileName(fileEntry.fileName());
        }
    }

    private static void validateSafeTopLevelFileName(final String fileName) {
        final String checked = requireNonBlank(fileName, "fileName");
        if (".".equals(checked) || "..".equals(checked)) {
            throw new IllegalArgumentException("storage report file entries must not use relative traversal names.");
        }
        if (checked.indexOf('/') >= 0 || checked.indexOf('\\') >= 0) {
            throw new IllegalArgumentException("storage report file entries must use top-level file names.");
        }
        if (checked.indexOf(':') >= 0 || startsWithWindowsDrivePrefix(checked)) {
            throw new IllegalArgumentException("storage report file entries must not use host-specific path syntax.");
        }
        for (int index = 0; index < checked.length(); index++) {
            if (checked.charAt(index) < ' ') {
                throw new IllegalArgumentException("storage report file entries must not contain control characters.");
            }
        }
        try {
            if (Path.of(checked).isAbsolute()) {
                throw new IllegalArgumentException("storage report file entries must use relative file names.");
            }
        } catch (final InvalidPathException exception) {
            throw new IllegalArgumentException("storage report file entries must be valid file names.", exception);
        }
    }

    private static boolean startsWithWindowsDrivePrefix(final String fileName) {
        return fileName.length() >= 2
                && fileName.charAt(1) == ':'
                && ((fileName.charAt(0) >= 'A' && fileName.charAt(0) <= 'Z')
                        || (fileName.charAt(0) >= 'a' && fileName.charAt(0) <= 'z'));
    }

    private static String requireNonBlank(final String value, final String name) {
        final String checked = Objects.requireNonNull(value, name);
        if (checked.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        return checked;
    }
}
