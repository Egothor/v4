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
 * K9 package-internal visible, retained, or held version lineage.
 *
 * @param lineageId lineage identity
 * @param label security-domain label that guards this lineage
 * @param currentVersionId current version id for visible reads
 * @param versions retained version records
 * @param visible whether the lineage is visible through its normal identity
 * @param compartmentedRetentionHold whether this lineage is held under its original stronger boundary
 * @param holdId optional Compartmented Retention Hold identity
 * @param tombstoned whether this lineage is logically removed while evidence remains retained
 */
record VersionLineage(
        String lineageId,
        SecurityDomainLabel label,
        StoredItemVersionId currentVersionId,
        List<VersionRecord> versions,
        boolean visible,
        boolean compartmentedRetentionHold,
        String holdId,
        boolean tombstoned) {

    VersionLineage {
        lineageId = KappaValidation.validateReference(lineageId, "lineageId");
        label = Objects.requireNonNull(label, "label");
        currentVersionId = Objects.requireNonNull(currentVersionId, "currentVersionId");
        versions = List.copyOf(Objects.requireNonNull(versions, "versions"));
        if (versions.isEmpty()) {
            throw new IllegalArgumentException("Version lineage must retain at least one version.");
        }
        boolean currentFound = false;
        for (final VersionRecord version : versions) {
            Objects.requireNonNull(version, "versions entry");
            if (version.versionId().equals(currentVersionId)) {
                currentFound = true;
            }
        }
        if (!currentFound) {
            throw new IllegalArgumentException("Version lineage current version must be retained.");
        }
        if (holdId != null) {
            holdId = KappaValidation.validateReference(holdId, "holdId");
        }
        if (compartmentedRetentionHold && holdId == null) {
            throw new IllegalArgumentException("Compartmented Retention Hold lineages require a hold id.");
        }
    }

    VersionRecord current() {
        return version(currentVersionId);
    }

    VersionRecord version(final StoredItemVersionId versionId) {
        for (final VersionRecord version : versions) {
            if (version.versionId().equals(versionId)) {
                return version;
            }
        }
        throw new IllegalArgumentException("K9 lineage does not contain the requested version.");
    }

    boolean hasDeltaBasedOn(final StoredItemVersionId versionId) {
        for (final VersionRecord version : versions) {
            if (version.textDelta() != null && version.textDelta().baseVersionId().equals(versionId)) {
                return true;
            }
        }
        return false;
    }

    VersionLineage withLabel(final SecurityDomainLabel targetLabel) {
        return new VersionLineage(
                lineageId,
                targetLabel,
                currentVersionId,
                versions,
                visible,
                compartmentedRetentionHold,
                holdId,
                tombstoned);
    }

    VersionLineage withVersions(final StoredItemVersionId nextCurrentVersionId, final List<VersionRecord> nextVersions) {
        return new VersionLineage(
                lineageId,
                label,
                nextCurrentVersionId,
                nextVersions,
                visible,
                compartmentedRetentionHold,
                holdId,
                tombstoned);
    }

    VersionLineage held(final String nextHoldId) {
        return new VersionLineage(lineageId, label, currentVersionId, versions, false, true, nextHoldId, tombstoned);
    }

    VersionLineage asTombstoned() {
        return new VersionLineage(lineageId, label, currentVersionId, versions, false,
                compartmentedRetentionHold, holdId, true);
    }

    VersionLineage visibleCopy(
            final String nextLineageId,
            final SecurityDomainLabel targetLabel,
            final StoredItemVersionId versionId,
            final long commitSequence,
            final byte[] payload) {
        final ArrayList<VersionRecord> nextVersions = new ArrayList<>(1);
        nextVersions.add(VersionRecord.full(versionId, commitSequence, payload, HistoryStorageTier.HOT));
        return new VersionLineage(nextLineageId, targetLabel, versionId, nextVersions, true, false, null, false);
    }
}
