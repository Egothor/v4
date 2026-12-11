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
 * Conservative compatibility classifier used by G10b read-only planning.
 */
record ResidentCompatibilityGroupKey(
        long schemaVersion,
        int fieldCount,
        int analyzerCount,
        int pageTargetBytes,
        boolean g5PrimaryLayout,
        boolean hasPositions,
        boolean hasMetadata,
        boolean hasLocalLexicon,
        boolean hasScoringStatistics,
        boolean hasDocumentKeyEvidence,
        boolean hasCanonicalTermEvidence,
        String persistentLayoutId,
        String scoringCompatibilityIdentity,
        long conservativeUnknownFingerprint) implements Comparable<ResidentCompatibilityGroupKey> {

    ResidentCompatibilityGroupKey {
        if (schemaVersion < 0L || fieldCount < 0 || analyzerCount < 0 || pageTargetBytes <= 0) {
            throw new IllegalArgumentException("Compatibility identity values are outside valid ranges.");
        }
        persistentLayoutId = requireNonBlank(persistentLayoutId, "persistentLayoutId");
        scoringCompatibilityIdentity = Objects.requireNonNull(scoringCompatibilityIdentity, "scoringCompatibilityIdentity");
        if (conservativeUnknownFingerprint < 0L) {
            throw new IllegalArgumentException("conservativeUnknownFingerprint must be non-negative.");
        }
    }

    static ResidentCompatibilityGroupKey from(
            final ResidentStaticBarrelStatistics statistics,
            final int schemaFieldCount,
            final int schemaAnalyzerCount) {
        return new ResidentCompatibilityGroupKey(
                statistics.schemaVersion(),
                schemaFieldCount,
                schemaAnalyzerCount,
                statistics.pageTargetBytes(),
                statistics.g5PrimaryLayout(),
                statistics.hasPositions(),
                statistics.hasMetadata(),
                statistics.hasLocalLexicon(),
                statistics.hasScoringStatistics(),
                statistics.hasDocumentKeyEvidence(),
                statistics.hasCanonicalTermEvidence(),
                statistics.persistentLayoutId(),
                statistics.scoringCompatibilityIdentity(),
                0L);
    }

    static ResidentCompatibilityGroupKey conservativeUnknownForBarrel(final long barrelId) {
        if (barrelId < 0L) {
            throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
        }
        return new ResidentCompatibilityGroupKey(
                0L,
                0,
                0,
                1,
                false,
                false,
                false,
                false,
                false,
                false,
                false,
                "unknown",
                "",
                barrelId + 1L);
    }

    @Override
    public int compareTo(final ResidentCompatibilityGroupKey other) {
        Objects.requireNonNull(other, "other");
        int comparison = Long.compare(this.schemaVersion, other.schemaVersion);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Integer.compare(this.fieldCount, other.fieldCount);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Integer.compare(this.analyzerCount, other.analyzerCount);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Integer.compare(this.pageTargetBytes, other.pageTargetBytes);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Boolean.compare(this.g5PrimaryLayout, other.g5PrimaryLayout);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Boolean.compare(this.hasPositions, other.hasPositions);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Boolean.compare(this.hasMetadata, other.hasMetadata);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Boolean.compare(this.hasLocalLexicon, other.hasLocalLexicon);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Boolean.compare(this.hasScoringStatistics, other.hasScoringStatistics);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Boolean.compare(this.hasDocumentKeyEvidence, other.hasDocumentKeyEvidence);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Boolean.compare(this.hasCanonicalTermEvidence, other.hasCanonicalTermEvidence);
        if (comparison != 0) {
            return comparison;
        }
        comparison = this.persistentLayoutId.compareTo(other.persistentLayoutId);
        if (comparison != 0) {
            return comparison;
        }
        comparison = this.scoringCompatibilityIdentity.compareTo(other.scoringCompatibilityIdentity);
        if (comparison != 0) {
            return comparison;
        }
        return Long.compare(this.conservativeUnknownFingerprint, other.conservativeUnknownFingerprint);
    }

    private static String requireNonBlank(final String value, final String name) {
        final String required = Objects.requireNonNull(value, name);
        if (required.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        return required;
    }
}
