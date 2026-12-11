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
 * Package-internal K9 version-history, reclassification, retention, and purge mutation service.
 */
final class VersionHistoryService {

    VersionHistoryMutationResult commitVersion(
            final VersionHistoryState state,
            final VersionHistoryPolicy policy,
            final VersionCommitRequest request) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(request, "request");
        validatePayload(request.payload(), policy);
        final VersionHistoryMutationResult result;
        if (state.containsLineage(request.lineageId())) {
            result = commitExistingLineage(state, policy, request);
        } else {
            result = commitNewLineage(state, request);
        }
        return result;
    }

    byte[] readCurrentPayload(final VersionHistoryState state, final String lineageId, final VersionHistoryPolicy policy) {
        final VersionLineage lineage = state.lineage(lineageId);
        return readVersionPayload(state, lineageId, lineage.currentVersionId(), policy);
    }

    byte[] readVersionPayload(
            final VersionHistoryState state,
            final String lineageId,
            final StoredItemVersionId versionId,
            final VersionHistoryPolicy policy) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(policy, "policy");
        final VersionLineage lineage = state.lineage(lineageId);
        final VersionRecord record = lineage.version(versionId);
        return readRecord(lineage, record, policy, 0);
    }

    VersionHistoryMutationResult reclassify(
            final VersionHistoryState state,
            final ReclassificationMutationRequest request) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(request, "request");
        final VersionLineage lineage = state.lineage(request.lineageId());
        final SecurityDomainCompatibilityService compatibilityService = new SecurityDomainCompatibilityService();
        final ReclassificationPlan plan = compatibilityService.planReclassification(new ReclassificationRequest(
                lineage.label(),
                request.targetLabel(),
                request.retainedEvidence(),
                request.disposition()));
        if (plan.status() == ReclassificationStatus.ORDINARY_RECLASSIFICATION_ALLOWED) {
            if (!request.retainedEvidenceCompatible()) {
                return result(
                        VersionHistoryMutationStatus.REJECTED,
                        VersionHistoryMutationDurability.REJECTED_FAIL_CLOSED,
                        state,
                        List.of(VersionHistoryMutationReason.RETAINED_EVIDENCE_INCOMPATIBLE),
                        "retained-evidence-incompatible");
            }
            return result(
                    VersionHistoryMutationStatus.MODEL_RECLASSIFIED,
                    VersionHistoryMutationDurability.MODEL_ONLY,
                    state.replaceLineage(lineage.withLabel(request.targetLabel())),
                    List.of(VersionHistoryMutationReason.EQUAL_OR_STRICTER_RECLASSIFICATION),
                    "k9-reclassified");
        }
        if (request.disposition() == ReclassificationDisposition.SPLIT_LINEAGE) {
            return splitLineage(state, lineage, request);
        }
        if (request.disposition() == ReclassificationDisposition.COMPARTMENTED_RETENTION_HOLD) {
            return holdLineage(state, lineage, request);
        }
        return result(
                VersionHistoryMutationStatus.REJECTED,
                VersionHistoryMutationDurability.REJECTED_FAIL_CLOSED,
                state,
                List.of(VersionHistoryMutationReason.DOWNGRADE_REQUIRES_GOVERNED_DISPOSITION),
                "governed-downgrade-required");
    }

    VersionHistoryMutationResult applyRetention(
            final VersionHistoryState state,
            final VersionHistoryPolicy policy,
            final RetentionMutationRequest request) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(request, "request");
        final VersionLineage lineage = state.lineage(request.lineageId());
        if (request.action() == RetentionAction.PHYSICAL_PURGE) {
            if (!policy.physicalPurgeAllowed()) {
                return result(
                        VersionHistoryMutationStatus.REJECTED,
                        VersionHistoryMutationDurability.REJECTED_FAIL_CLOSED,
                        state,
                        List.of(VersionHistoryMutationReason.PHYSICAL_PURGE_FORBIDDEN),
                        "physical-purge-forbidden");
            }
            return result(
                    VersionHistoryMutationStatus.MODEL_REACHABLE_HISTORY_REMOVED,
                    VersionHistoryMutationDurability.MODEL_ONLY,
                    state.removeLineage(lineage.lineageId()),
                    List.of(VersionHistoryMutationReason.PHYSICAL_PURGE_REMOVED_REACHABLE_HISTORY),
                    "physical-purge-removed-reachable-history");
        }
        if (request.action() == RetentionAction.LOGICAL_TOMBSTONE) {
            if (!policy.logicalTombstoneAllowed()) {
                return result(
                        VersionHistoryMutationStatus.REJECTED,
                        VersionHistoryMutationDurability.REJECTED_FAIL_CLOSED,
                        state,
                        List.of(VersionHistoryMutationReason.LOGICAL_TOMBSTONE_FORBIDDEN),
                        "logical-tombstone-forbidden");
            }
            final VersionHistoryState next = state.replaceLineage(lineage.asTombstoned())
                    .addTombstone(new TombstoneRecord(lineage.lineageId(), "logical-removal"));
            return result(
                    VersionHistoryMutationStatus.MODEL_TOMBSTONE_RECORDED,
                    VersionHistoryMutationDurability.MODEL_ONLY,
                    next,
                    List.of(VersionHistoryMutationReason.LOGICAL_TOMBSTONE_RETAINS_EVIDENCE),
                    "logical-tombstone-retains-evidence");
        }
        if (!policy.zeroEchoEncryptedPayloads()) {
            return result(
                    VersionHistoryMutationStatus.CRYPTOGRAPHIC_ERASURE_UNAVAILABLE,
                    VersionHistoryMutationDurability.REJECTED_FAIL_CLOSED,
                    state,
                    List.of(VersionHistoryMutationReason.CRYPTOGRAPHIC_ERASURE_REQUIRES_ZEROECHO_ENCRYPTED_PAYLOADS),
                    "zeroecho-encrypted-payloads-required");
        }
        return result(
                VersionHistoryMutationStatus.REQUIRES_PERSISTENT_CATALOG_MUTATION,
                VersionHistoryMutationDurability.REQUIRES_PERSISTENT_CATALOG_MUTATION,
                state,
                List.of(VersionHistoryMutationReason.PERSISTENT_CATALOG_REWRITE_DEFERRED),
                "crypto-erasure-persistent-catalog-mutation-required");
    }

    boolean weakerLineageCanReachStrongerHistory(final VersionHistoryState state, final String weakerLineageId) {
        final VersionLineage lineage = state.lineage(weakerLineageId);
        return lineage.versions().size() > 1 || lineage.compartmentedRetentionHold();
    }

    private VersionHistoryMutationResult commitNewLineage(
            final VersionHistoryState state,
            final VersionCommitRequest request) {
        final VersionLineage lineage = new VersionLineage(
                request.lineageId(),
                request.label(),
                request.versionId(),
                List.of(VersionRecord.full(
                        request.versionId(),
                        state.nextCommitSequence(),
                        request.payload(),
                        HistoryStorageTier.HOT)),
                true,
                false,
                null,
                false);
        return result(
                VersionHistoryMutationStatus.MODEL_VERSION_COMMITTED,
                VersionHistoryMutationDurability.MODEL_ONLY,
                state.withNextCommitSequence(Math.addExact(state.nextCommitSequence(), 1L)).replaceLineage(lineage),
                List.of(VersionHistoryMutationReason.CURRENT_DIRECT_FULL_PAYLOAD),
                "current-direct-full-payload");
    }

    private VersionHistoryMutationResult commitExistingLineage(
            final VersionHistoryState state,
            final VersionHistoryPolicy policy,
            final VersionCommitRequest request) {
        final VersionLineage lineage = state.lineage(request.lineageId());
        final ArrayList<VersionRecord> nextVersions = new ArrayList<>(lineage.versions().size() + 1);
        final VersionRecord previousCurrent = lineage.current();
        final byte[] previousPayload = readRecord(lineage, previousCurrent, policy, 0);
        for (final VersionRecord version : lineage.versions()) {
            if (!version.versionId().equals(previousCurrent.versionId())) {
                nextVersions.add(version);
            }
        }
        final VersionRecord retainedPrevious = retainedPreviousRecord(lineage, previousCurrent, previousPayload,
                request, policy);
        if (policy.historyMode() == VersionHistoryMode.FULL_HISTORY) {
            nextVersions.add(retainedPrevious);
        }
        nextVersions.add(VersionRecord.full(
                request.versionId(),
                state.nextCommitSequence(),
                request.payload(),
                HistoryStorageTier.HOT));
        final VersionLineage nextLineage = lineage.withVersions(request.versionId(), nextVersions);
        return result(
                VersionHistoryMutationStatus.MODEL_VERSION_COMMITTED,
                VersionHistoryMutationDurability.MODEL_ONLY,
                state.withNextCommitSequence(Math.addExact(state.nextCommitSequence(), 1L)).replaceLineage(nextLineage),
                commitReasons(retainedPrevious),
                "k9-version-committed");
    }

    private VersionRecord retainedPreviousRecord(
            final VersionLineage lineage,
            final VersionRecord previousCurrent,
            final byte[] previousPayload,
            final VersionCommitRequest request,
            final VersionHistoryPolicy policy) {
        if (policy.historyMode() == VersionHistoryMode.CURRENT_ONLY) {
            return previousCurrent;
        }
        if (lineage.hasDeltaBasedOn(previousCurrent.versionId())
                || lineage.versions().size() % policy.checkpointInterval() == 0) {
            return VersionRecord.checkpoint(
                    previousCurrent.versionId(),
                    previousCurrent.commitSequence(),
                    previousPayload,
                    HistoryStorageTier.COLD);
        }
        if (!policy.textDeltasEnabled()
                || request.contentClass() != PayloadContentClass.UTF8_TEXT
                || previousPayload.length > policy.maxPayloadBytes()) {
            return VersionRecord.full(
                    previousCurrent.versionId(),
                    previousCurrent.commitSequence(),
                    previousPayload,
                    HistoryStorageTier.COLD);
        }
        final TextDeltaRecord delta = TextDeltaRecord.create(
                request.versionId(),
                previousPayload,
                request.payload(),
                policy);
        if (delta == null) {
            return VersionRecord.full(
                    previousCurrent.versionId(),
                    previousCurrent.commitSequence(),
                    previousPayload,
                    HistoryStorageTier.COLD);
        }
        return VersionRecord.delta(previousCurrent.versionId(), previousCurrent.commitSequence(), delta, 1);
    }

    private List<VersionHistoryMutationReason> commitReasons(final VersionRecord retainedPrevious) {
        if (retainedPrevious.storageKind() == KappaVersionStorageKind.REVERSE_DELTA) {
            return List.of(
                    VersionHistoryMutationReason.CURRENT_DIRECT_FULL_PAYLOAD,
                    VersionHistoryMutationReason.HISTORICAL_TEXT_DELTA_SELECTED);
        }
        if (retainedPrevious.storageKind() == KappaVersionStorageKind.CHECKPOINT) {
            return List.of(
                    VersionHistoryMutationReason.CURRENT_DIRECT_FULL_PAYLOAD,
                    VersionHistoryMutationReason.CHECKPOINT_SELECTED);
        }
        return List.of(
                VersionHistoryMutationReason.CURRENT_DIRECT_FULL_PAYLOAD,
                VersionHistoryMutationReason.HISTORICAL_FULL_PAYLOAD_SELECTED);
    }

    private byte[] readRecord(
            final VersionLineage lineage,
            final VersionRecord record,
            final VersionHistoryPolicy policy,
            final int depth) {
        if (depth > policy.maxDeltaChainDepth()) {
            throw new IllegalArgumentException("K9 version reconstruction exceeds the configured delta depth.");
        }
        if (record.directlyReadable()) {
            return record.fullPayload();
        }
        final TextDeltaRecord delta = Objects.requireNonNull(record.textDelta(), "textDelta");
        final VersionRecord base = lineage.version(delta.baseVersionId());
        final byte[] basePayload = readRecord(lineage, base, policy, depth + 1);
        return delta.reconstruct(basePayload, policy.maxReconstructionBytes());
    }

    private VersionHistoryMutationResult splitLineage(
            final VersionHistoryState state,
            final VersionLineage lineage,
            final ReclassificationMutationRequest request) {
        if (request.targetLineageId() == null) {
            return result(
                    VersionHistoryMutationStatus.REJECTED,
                    VersionHistoryMutationDurability.REJECTED_FAIL_CLOSED,
                    state,
                    List.of(VersionHistoryMutationReason.DOWNGRADE_REQUIRES_GOVERNED_DISPOSITION),
                    "target-lineage-required");
        }
        final byte[] currentPayload = readRecord(
                lineage,
                lineage.current(),
                VersionHistoryPolicy.fullHistoryTextDeltas(),
                0);
        final VersionLineage weaker = lineage.visibleCopy(
                request.targetLineageId(),
                request.targetLabel(),
                lineage.currentVersionId(),
                lineage.current().commitSequence(),
                currentPayload);
        return result(
                VersionHistoryMutationStatus.MODEL_LINEAGE_SPLIT_PREPARED,
                VersionHistoryMutationDurability.MODEL_ONLY,
                state.replaceLineage(weaker),
                List.of(VersionHistoryMutationReason.WEAKER_VISIBLE_LINEAGE_SPLIT),
                "weaker-visible-lineage-split");
    }

    private VersionHistoryMutationResult holdLineage(
            final VersionHistoryState state,
            final VersionLineage lineage,
            final ReclassificationMutationRequest request) {
        if (request.targetLineageId() == null || request.holdId() == null) {
            return result(
                    VersionHistoryMutationStatus.REJECTED,
                    VersionHistoryMutationDurability.REJECTED_FAIL_CLOSED,
                    state,
                    List.of(VersionHistoryMutationReason.DOWNGRADE_REQUIRES_GOVERNED_DISPOSITION),
                    "target-lineage-and-hold-required");
        }
        final byte[] currentPayload = readRecord(
                lineage,
                lineage.current(),
                VersionHistoryPolicy.fullHistoryTextDeltas(),
                0);
        final VersionLineage held = lineage.held(request.holdId());
        final VersionLineage weaker = lineage.visibleCopy(
                request.targetLineageId(),
                request.targetLabel(),
                lineage.currentVersionId(),
                lineage.current().commitSequence(),
                currentPayload);
        return result(
                VersionHistoryMutationStatus.MODEL_CRH_STATE_PREPARED,
                VersionHistoryMutationDurability.MODEL_ONLY,
                state.replaceLineage(held).replaceLineage(weaker),
                List.of(VersionHistoryMutationReason.COMPARTMENTED_RETENTION_HOLD_PRESERVES_ORIGINAL_BOUNDARY),
                "compartmented-retention-hold-created");
    }

    private static void validatePayload(final byte[] payload, final VersionHistoryPolicy policy) {
        if (payload.length > policy.maxPayloadBytes()) {
            throw new IllegalArgumentException("K9 payload length exceeds the configured history bound.");
        }
    }

    private static VersionHistoryMutationResult result(
            final VersionHistoryMutationStatus status,
            final VersionHistoryMutationDurability durability,
            final VersionHistoryState state,
            final List<VersionHistoryMutationReason> reasons,
            final String detail) {
        return new VersionHistoryMutationResult(
                status,
                durability,
                state,
                reasons,
                List.of(new SecurityDomainCompatibilityDiagnostic(
                        SecurityDomainCompatibilityDiagnosticCode.SAFE_INFORMATION,
                        detail)));
    }
}
