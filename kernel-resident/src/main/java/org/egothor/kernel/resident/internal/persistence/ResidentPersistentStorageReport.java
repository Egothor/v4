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

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable internal report produced by resident persistent storage accounting.
 *
 * @param currentGeneration active manifest generation read from {@code CURRENT}
 * @param retainedManifestGenerations retained manifest generations used for classification
 * @param totalFileCount total observed storage-root entries
 * @param totalBytes total observed regular-file bytes
 * @param summariesByFamily summaries keyed by file family
 * @param summariesByClassification summaries keyed by lifecycle classification
 * @param activeBytes observed bytes for active manifest-referenced files
 * @param retainedBytes observed bytes for previous retained manifest-referenced files
 * @param obsoleteBytes observed bytes for obsolete known resident files
 * @param auxiliaryBytes observed bytes for owner-bound auxiliary files
 * @param temporaryOrStagingBytes observed bytes for temporary files and staging artifacts
 * @param unknownBytes observed bytes for ordinary unknown files
 * @param suspiciousUnknownBytes observed bytes for suspicious kernel-like unknown files
 * @param skippedUnreadableFileCount number of entries whose metadata could not be read
 * @param fileEntries bounded safe per-file diagnostic entries
 */
record ResidentPersistentStorageReport(
        long currentGeneration,
        List<Long> retainedManifestGenerations,
        int totalFileCount,
        long totalBytes,
        Map<ResidentPersistentFileFamily, ResidentPersistentStorageFamilySummary> summariesByFamily,
        Map<ResidentPersistentFileClassification, ResidentPersistentStorageFamilySummary> summariesByClassification,
        long activeBytes,
        long retainedBytes,
        long obsoleteBytes,
        long auxiliaryBytes,
        long temporaryOrStagingBytes,
        long unknownBytes,
        long suspiciousUnknownBytes,
        int skippedUnreadableFileCount,
        List<ResidentPersistentStorageFileEntry> fileEntries) {

    /**
     * Creates an immutable resident persistent storage accounting report.
     *
     * @throws NullPointerException if a collection or map argument is {@code null}
     * @throws IllegalArgumentException if a numeric count or byte total is negative
     */
    ResidentPersistentStorageReport {
        ResidentPersistentFormat.validateNonNegativeId("currentGeneration", currentGeneration);
        validateNonNegative("totalFileCount", totalFileCount);
        validateNonNegative("totalBytes", totalBytes);
        validateNonNegative("activeBytes", activeBytes);
        validateNonNegative("retainedBytes", retainedBytes);
        validateNonNegative("obsoleteBytes", obsoleteBytes);
        validateNonNegative("auxiliaryBytes", auxiliaryBytes);
        validateNonNegative("temporaryOrStagingBytes", temporaryOrStagingBytes);
        validateNonNegative("unknownBytes", unknownBytes);
        validateNonNegative("suspiciousUnknownBytes", suspiciousUnknownBytes);
        validateNonNegative("skippedUnreadableFileCount", skippedUnreadableFileCount);
        retainedManifestGenerations = List.copyOf(
                Objects.requireNonNull(retainedManifestGenerations, "retainedManifestGenerations"));
        summariesByFamily = Map.copyOf(Objects.requireNonNull(summariesByFamily, "summariesByFamily"));
        summariesByClassification = Map.copyOf(
                Objects.requireNonNull(summariesByClassification, "summariesByClassification"));
        fileEntries = List.copyOf(Objects.requireNonNull(fileEntries, "fileEntries"));
    }

    private static void validateNonNegative(final String name, final long value) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }
}
