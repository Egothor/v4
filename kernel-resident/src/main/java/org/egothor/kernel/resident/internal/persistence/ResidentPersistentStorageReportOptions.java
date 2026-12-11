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
 * Internal options for resident persistent storage accounting.
 *
 * @param retainPreviousManifestGenerations previous manifest generations retained in addition to the current generation
 * @param followSymbolicLinks whether directory entry metadata should follow symbolic links
 * @param includeFileEntries whether bounded per-file diagnostic entries are included in the report
 * @param maxReportedFileEntries maximum number of per-file diagnostic entries retained
 */
record ResidentPersistentStorageReportOptions(
        int retainPreviousManifestGenerations,
        boolean followSymbolicLinks,
        boolean includeFileEntries,
        int maxReportedFileEntries) {

    private static final int DEFAULT_RETAIN_PREVIOUS_MANIFEST_GENERATIONS = 2;
    private static final int DEFAULT_MAX_REPORTED_FILE_ENTRIES = 256;

    ResidentPersistentStorageReportOptions {
        if (retainPreviousManifestGenerations < 0) {
            throw new IllegalArgumentException(
                    "retainPreviousManifestGenerations must be non-negative: "
                            + retainPreviousManifestGenerations);
        }
        if (maxReportedFileEntries < 0) {
            throw new IllegalArgumentException("maxReportedFileEntries must be non-negative: "
                    + maxReportedFileEntries);
        }
    }

    static ResidentPersistentStorageReportOptions defaults() {
        return new ResidentPersistentStorageReportOptions(
                DEFAULT_RETAIN_PREVIOUS_MANIFEST_GENERATIONS,
                false,
                true,
                DEFAULT_MAX_REPORTED_FILE_ENTRIES);
    }

    ResidentPersistentStorageReportOptions withRetainPreviousManifestGenerations(final int retainedGenerations) {
        return new ResidentPersistentStorageReportOptions(
                retainedGenerations,
                this.followSymbolicLinks,
                this.includeFileEntries,
                this.maxReportedFileEntries);
    }

    ResidentPersistentStorageReportOptions withoutFileEntries() {
        return new ResidentPersistentStorageReportOptions(
                this.retainPreviousManifestGenerations,
                this.followSymbolicLinks,
                false,
                this.maxReportedFileEntries);
    }

    @Override
    public String toString() {
        return Objects.toString(this.getClass().getSimpleName())
                + "[retainPreviousManifestGenerations=" + this.retainPreviousManifestGenerations
                + ", followSymbolicLinks=" + this.followSymbolicLinks
                + ", includeFileEntries=" + this.includeFileEntries
                + ", maxReportedFileEntries=" + this.maxReportedFileEntries + ']';
    }
}
