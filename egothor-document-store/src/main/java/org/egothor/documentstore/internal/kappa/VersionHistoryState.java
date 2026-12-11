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

package org.egothor.documentstore.internal.kappa;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable K9 package-internal version-history state used by mutation services.
 *
 * @param lineages retained lineages
 * @param tombstones logical removal evidence
 * @param nextCommitSequence next Kappa-owned model commit sequence
 */
record VersionHistoryState(
        List<VersionLineage> lineages,
        List<TombstoneRecord> tombstones,
        long nextCommitSequence) {

    VersionHistoryState {
        lineages = List.copyOf(Objects.requireNonNull(lineages, "lineages"));
        tombstones = List.copyOf(Objects.requireNonNull(tombstones, "tombstones"));
        if (nextCommitSequence <= 0L) {
            throw new IllegalArgumentException("Next commit sequence must be positive.");
        }
        long highestCommitSequence = 0L;
        for (final VersionLineage lineage : lineages) {
            Objects.requireNonNull(lineage, "lineages entry");
            for (final VersionRecord version : lineage.versions()) {
                highestCommitSequence = Math.max(highestCommitSequence, version.commitSequence());
            }
        }
        for (final TombstoneRecord tombstone : tombstones) {
            Objects.requireNonNull(tombstone, "tombstones entry");
        }
        if (highestCommitSequence >= nextCommitSequence) {
            throw new IllegalArgumentException("Next commit sequence must exceed retained version sequences.");
        }
    }

    static VersionHistoryState empty() {
        return new VersionHistoryState(List.of(), List.of(), 1L);
    }

    VersionLineage lineage(final String lineageId) {
        final String safeLineageId = KappaValidation.validateReference(lineageId, "lineageId");
        for (final VersionLineage lineage : lineages) {
            if (lineage.lineageId().equals(safeLineageId)) {
                return lineage;
            }
        }
        throw new IllegalArgumentException("K9 version history does not contain the requested lineage.");
    }

    boolean containsLineage(final String lineageId) {
        final String safeLineageId = KappaValidation.validateReference(lineageId, "lineageId");
        for (final VersionLineage lineage : lineages) {
            if (lineage.lineageId().equals(safeLineageId)) {
                return true;
            }
        }
        return false;
    }

    VersionHistoryState replaceLineage(final VersionLineage replacement) {
        final ArrayList<VersionLineage> nextLineages = new ArrayList<>(lineages.size());
        boolean replaced = false;
        for (final VersionLineage lineage : lineages) {
            if (lineage.lineageId().equals(replacement.lineageId())) {
                nextLineages.add(replacement);
                replaced = true;
            } else {
                nextLineages.add(lineage);
            }
        }
        if (!replaced) {
            nextLineages.add(replacement);
        }
        return new VersionHistoryState(nextLineages, tombstones, nextCommitSequence);
    }

    VersionHistoryState removeLineage(final String lineageId) {
        final String safeLineageId = KappaValidation.validateReference(lineageId, "lineageId");
        final ArrayList<VersionLineage> nextLineages = new ArrayList<>(lineages.size());
        for (final VersionLineage lineage : lineages) {
            if (!lineage.lineageId().equals(safeLineageId)) {
                nextLineages.add(lineage);
            }
        }
        return new VersionHistoryState(nextLineages, tombstones, nextCommitSequence);
    }

    VersionHistoryState addTombstone(final TombstoneRecord tombstone) {
        final ArrayList<TombstoneRecord> nextTombstones = new ArrayList<>(tombstones.size() + 1);
        nextTombstones.addAll(tombstones);
        nextTombstones.add(tombstone);
        return new VersionHistoryState(lineages, nextTombstones, nextCommitSequence);
    }

    VersionHistoryState withNextCommitSequence(final long nextSequence) {
        return new VersionHistoryState(lineages, tombstones, nextSequence);
    }
}
