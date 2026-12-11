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
 * Static or barrel-owned statistics consumed by read-only G10b planning.
 */
record ResidentStaticBarrelStatistics(
        long barrelId,
        long barrelGeneration,
        int manifestOrder,
        int maxDoc,
        long primaryBytes,
        long positionBytes,
        long metadataBytes,
        long scoringStatisticsBytes,
        long lexiconBytes,
        long documentKeyBytes,
        long totalOwnedBytes,
        int termCount,
        int fieldCount,
        boolean hasMetadata,
        boolean hasPositions,
        boolean hasLocalLexicon,
        boolean hasScoringStatistics,
        boolean hasDocumentKeyEvidence,
        boolean hasCanonicalTermEvidence,
        int pageTargetBytes,
        boolean g5PrimaryLayout,
        String persistentLayoutId,
        String scoringCompatibilityIdentity,
        long schemaVersion) {

    static final long UNAVAILABLE_LONG = -1L;
    static final int UNAVAILABLE_INT = -1;

    ResidentStaticBarrelStatistics {
        if (barrelId < 0L || barrelGeneration < 0L || manifestOrder < 0 || maxDoc < 0) {
            throw new IllegalArgumentException("Static barrel identity and counts must be non-negative.");
        }
        validateOptionalLong(primaryBytes, "primaryBytes");
        validateOptionalLong(positionBytes, "positionBytes");
        validateOptionalLong(metadataBytes, "metadataBytes");
        validateOptionalLong(scoringStatisticsBytes, "scoringStatisticsBytes");
        validateOptionalLong(lexiconBytes, "lexiconBytes");
        validateOptionalLong(documentKeyBytes, "documentKeyBytes");
        validateOptionalLong(totalOwnedBytes, "totalOwnedBytes");
        validateOptionalInt(termCount, "termCount");
        validateOptionalInt(fieldCount, "fieldCount");
        if (pageTargetBytes <= 0) {
            throw new IllegalArgumentException("pageTargetBytes must be positive: " + pageTargetBytes);
        }
        persistentLayoutId = requireNonBlank(persistentLayoutId, "persistentLayoutId");
        scoringCompatibilityIdentity = Objects.requireNonNull(scoringCompatibilityIdentity, "scoringCompatibilityIdentity");
        if (schemaVersion < 0L) {
            throw new IllegalArgumentException("schemaVersion must be non-negative: " + schemaVersion);
        }
    }

    private static void validateOptionalLong(final long value, final String name) {
        if (value < 0L && value != UNAVAILABLE_LONG) {
            throw new IllegalArgumentException(name + " must be non-negative or unavailable.");
        }
    }

    private static void validateOptionalInt(final int value, final String name) {
        if (value < 0 && value != UNAVAILABLE_INT) {
            throw new IllegalArgumentException(name + " must be non-negative or unavailable.");
        }
    }

    private static String requireNonBlank(final String value, final String name) {
        final String required = Objects.requireNonNull(value, name);
        if (required.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        return required;
    }
}
