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

package org.egothor.kernel.resident;

import java.util.Objects;

/**
 * Bounded aggregate result returned by the resident persistent fsck facade.
 *
 * <p>The result is safe for product-layer operational orchestration. It contains only aggregate
 * counts and checked-object counters. It never contains filesystem paths, manifest names, barrel
 * identifiers, artifact names, document identifiers, terms, query text, or persistent-layout
 * internals.</p>
 *
 * @param status aggregate fsck status
 * @param okCount number of successful checks
 * @param infoCount number of informational checks
 * @param warningCount number of warning checks
 * @param errorCount number of error checks
 * @param findingCount number of retained finding rows inside the resident collector
 * @param truncatedFindingCount number of findings omitted by the resident limit
 * @param checkedManifestCount number of manifest-level checks performed
 * @param checkedBarrelCount number of barrel-level checks performed
 * @param checkedArtifactCount number of auxiliary-artifact checks performed
 */
public record ResidentPersistentFsckResult(
        ResidentPersistentFsckStatus status,
        int okCount,
        int infoCount,
        int warningCount,
        int errorCount,
        int findingCount,
        int truncatedFindingCount,
        int checkedManifestCount,
        int checkedBarrelCount,
        int checkedArtifactCount) {

    /**
     * Creates a resident persistent fsck aggregate result.
     *
     * @throws NullPointerException if {@code status} is {@code null}
     * @throws IllegalArgumentException if any count is negative
     */
    public ResidentPersistentFsckResult {
        Objects.requireNonNull(status, "status");
        requireNonNegative(okCount, "okCount");
        requireNonNegative(infoCount, "infoCount");
        requireNonNegative(warningCount, "warningCount");
        requireNonNegative(errorCount, "errorCount");
        requireNonNegative(findingCount, "findingCount");
        requireNonNegative(truncatedFindingCount, "truncatedFindingCount");
        requireNonNegative(checkedManifestCount, "checkedManifestCount");
        requireNonNegative(checkedBarrelCount, "checkedBarrelCount");
        requireNonNegative(checkedArtifactCount, "checkedArtifactCount");
    }

    private static void requireNonNegative(final int value, final String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must not be negative.");
        }
    }
}
