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

package org.egothor.server.internal.index;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogOfflineReason;

/**
 * Detailed index-local payload stored under {@code indexes/<indexId>/index-config.json}.
 *
 * @param state current product lifecycle state
 * @param offlineReason optional offline reason
 * @param ownerSubjectId owner subject id or {@code owner-unassigned}
 * @param productProfile product profile
 * @param retentionProfile retention profile
 * @param dynamizationProfile dynamization profile
 * @param termHashBinding term-hash compatibility binding
 * @param kernelFeatures public kernel feature summary used during validation
 * @param auditPolicy audit flags
 * @param capabilities index-level capabilities
 * @param pipelineSnapshots local pipeline snapshots
 * @param fields field descriptors
 * @param createOffline whether creation explicitly allowed offline metadata
 * @param riskAccepted whether leakage-increasing choices were explicitly accepted
 * @param idleOpenHandleHardTimeoutMillis per-index hard idle-open timeout, or {@code 0} for global default
 * @param autoStart whether startup may attempt to open this index automatically
 * @param configFingerprint canonical configuration fingerprint
 */
record IndexLocalConfigPayload(
        CatalogIndexState state,
        CatalogOfflineReason offlineReason,
        String ownerSubjectId,
        IndexProductProfile productProfile,
        IndexRetentionProfile retentionProfile,
        IndexDynamizationProfile dynamizationProfile,
        IndexTermHashBinding termHashBinding,
        IndexKernelFeatureSummary kernelFeatures,
        IndexAuditPolicy auditPolicy,
        Set<IndexCapability> capabilities,
        List<IndexPipelineSnapshotRecord> pipelineSnapshots,
        List<IndexFieldDescriptor> fields,
        boolean createOffline,
        boolean riskAccepted,
        long idleOpenHandleHardTimeoutMillis,
        boolean autoStart,
        String configFingerprint) {

    static final String CONFIG_FINGERPRINT_PLACEHOLDER = "sha256:" + "0".repeat(64);
    static final String DEFAULT_DOCUMENT_KEY_POLICY_ID = "default-document-key";

    IndexLocalConfigPayload {
        state = Objects.requireNonNull(state, "state");
        if (state == CatalogIndexState.OFFLINE && offlineReason == null) {
            throw new IndexLifecycleException("offlineReason is required for OFFLINE index config.");
        }
        if (state != CatalogIndexState.OFFLINE && offlineReason != null) {
            throw new IndexLifecycleException("offlineReason must be absent unless the index is OFFLINE.");
        }
        ownerSubjectId = IndexValidation.validateReference(ownerSubjectId, "ownerSubjectId");
        productProfile = Objects.requireNonNull(productProfile, "productProfile");
        retentionProfile = Objects.requireNonNull(retentionProfile, "retentionProfile");
        dynamizationProfile = Objects.requireNonNull(dynamizationProfile, "dynamizationProfile");
        termHashBinding = Objects.requireNonNull(termHashBinding, "termHashBinding");
        kernelFeatures = Objects.requireNonNull(kernelFeatures, "kernelFeatures");
        auditPolicy = Objects.requireNonNull(auditPolicy, "auditPolicy");
        capabilities = IndexValidation.validateCapabilities(capabilities);
        pipelineSnapshots = sortedSnapshots(pipelineSnapshots);
        fields = sortedFields(fields);
        validateFieldSnapshotRefs(fields, pipelineSnapshots);
        idleOpenHandleHardTimeoutMillis = IndexRuntimeIdlePolicy.validatePerIndexHardTimeoutMillis(
                idleOpenHandleHardTimeoutMillis);
        configFingerprint = IndexValidation.validateReference(configFingerprint, "configFingerprint");
    }

    IndexLocalConfigPayload withState(
            final CatalogIndexState nextState,
            final CatalogOfflineReason nextOfflineReason) {
        return new IndexLocalConfigPayload(
                nextState,
                nextOfflineReason,
                ownerSubjectId,
                productProfile,
                retentionProfile,
                dynamizationProfile,
                termHashBinding,
                kernelFeatures,
                auditPolicy,
                capabilities,
                pipelineSnapshots,
                fields,
                createOffline,
                riskAccepted,
                idleOpenHandleHardTimeoutMillis,
                autoStart,
                configFingerprint);
    }

    IndexLocalConfigPayload withOwner(final String nextOwnerSubjectId, final CatalogIndexState nextState) {
        return withOwner(nextOwnerSubjectId, nextState, nextState == CatalogIndexState.OFFLINE ? offlineReason : null);
    }

    IndexLocalConfigPayload withOwner(
            final String nextOwnerSubjectId,
            final CatalogIndexState nextState,
            final CatalogOfflineReason nextOfflineReason) {
        return new IndexLocalConfigPayload(
                nextState,
                nextOfflineReason,
                nextOwnerSubjectId,
                productProfile,
                retentionProfile,
                dynamizationProfile,
                termHashBinding,
                kernelFeatures,
                auditPolicy,
                capabilities,
                pipelineSnapshots,
                fields,
                createOffline,
                riskAccepted,
                idleOpenHandleHardTimeoutMillis,
                autoStart,
                configFingerprint);
    }

    IndexLocalConfigPayload withConfigFingerprint(final String nextConfigFingerprint) {
        return new IndexLocalConfigPayload(
                state,
                offlineReason,
                ownerSubjectId,
                productProfile,
                retentionProfile,
                dynamizationProfile,
                termHashBinding,
                kernelFeatures,
                auditPolicy,
                capabilities,
                pipelineSnapshots,
                fields,
                createOffline,
                riskAccepted,
                idleOpenHandleHardTimeoutMillis,
                autoStart,
                nextConfigFingerprint);
    }

    IndexLocalConfigPayload withIdleOpenHandleHardTimeoutMillis(final long timeoutMillis) {
        return new IndexLocalConfigPayload(
                state,
                offlineReason,
                ownerSubjectId,
                productProfile,
                retentionProfile,
                dynamizationProfile,
                termHashBinding,
                kernelFeatures,
                auditPolicy,
                capabilities,
                pipelineSnapshots,
                fields,
                createOffline,
                riskAccepted,
                timeoutMillis,
                autoStart,
                configFingerprint);
    }

    IndexLocalConfigPayload withAutoStart(final boolean nextAutoStart) {
        return new IndexLocalConfigPayload(
                state,
                offlineReason,
                ownerSubjectId,
                productProfile,
                retentionProfile,
                dynamizationProfile,
                termHashBinding,
                kernelFeatures,
                auditPolicy,
                capabilities,
                pipelineSnapshots,
                fields,
                createOffline,
                riskAccepted,
                idleOpenHandleHardTimeoutMillis,
                nextAutoStart,
                configFingerprint);
    }

    IndexDocumentKeyPolicy documentKeyPolicy() {
        return capabilities.contains(IndexCapability.DOCUMENT_KEY_REQUIRED)
                ? IndexDocumentKeyPolicy.REQUIRED
                : IndexDocumentKeyPolicy.OPTIONAL;
    }

    String documentKeyPolicyId() {
        return DEFAULT_DOCUMENT_KEY_POLICY_ID;
    }

    boolean keyedMutationResolverSupported() {
        return capabilities.contains(IndexCapability.DELETE_BY_KEY)
                || capabilities.contains(IndexCapability.DOCUMENT_KEY_REQUIRED);
    }

    private static List<IndexPipelineSnapshotRecord> sortedSnapshots(
            final List<IndexPipelineSnapshotRecord> snapshots) {
        Objects.requireNonNull(snapshots, "pipelineSnapshots");
        if (snapshots.isEmpty() || snapshots.size() > IndexValidation.MAX_PIPELINE_SNAPSHOT_COUNT) {
            throw new IndexLifecycleException("pipelineSnapshots count is outside supported bounds.");
        }
        final ArrayList<IndexPipelineSnapshotRecord> copy = new ArrayList<>(snapshots);
        copy.sort(Comparator.comparing(IndexPipelineSnapshotRecord::snapshotId));
        for (int index = 1; index < copy.size(); index++) {
            if (copy.get(index - 1).snapshotId().equals(copy.get(index).snapshotId())) {
                throw new IndexLifecycleException("Duplicate pipeline snapshot id is not allowed.");
            }
        }
        return List.copyOf(copy);
    }

    private static List<IndexFieldDescriptor> sortedFields(final List<IndexFieldDescriptor> fields) {
        Objects.requireNonNull(fields, "fields");
        if (fields.isEmpty() || fields.size() > IndexValidation.MAX_FIELD_COUNT) {
            throw new IndexLifecycleException("fields count is outside supported bounds.");
        }
        final ArrayList<IndexFieldDescriptor> copy = new ArrayList<>(fields);
        copy.sort(Comparator.comparingInt(IndexFieldDescriptor::fieldId));
        IndexValidation.rejectDuplicateFieldNames(copy);
        for (int index = 1; index < copy.size(); index++) {
            if (copy.get(index - 1).fieldId() == copy.get(index).fieldId()) {
                throw new IndexLifecycleException("Duplicate fieldId values are not allowed.");
            }
        }
        return List.copyOf(copy);
    }

    private static void validateFieldSnapshotRefs(
            final List<IndexFieldDescriptor> fields,
            final List<IndexPipelineSnapshotRecord> snapshots) {
        final TreeSet<String> ids = new TreeSet<>();
        for (final IndexPipelineSnapshotRecord snapshot : snapshots) {
            ids.add(snapshot.snapshotId());
        }
        for (final IndexFieldDescriptor field : fields) {
            if (!ids.contains(field.pipelineSnapshotRef())) {
                throw new IndexLifecycleException("Field references a missing pipeline snapshot.");
            }
        }
    }
}
