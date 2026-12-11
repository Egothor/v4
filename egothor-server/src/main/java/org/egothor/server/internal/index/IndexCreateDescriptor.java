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

import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotDescriptor;

/**
 * Descriptor for creating one product-layer index.
 *
 * @param indexId stable index id
 * @param displayName bounded human-readable display name
 * @param ownerSubjectId owner subject id, or {@code null} for owner-unassigned offline creation
 * @param securityDescriptor complete T7/T10 security descriptor
 * @param productProfile product profile
 * @param retentionProfile retention profile
 * @param dynamizationProfile dynamization profile
 * @param capabilities index capabilities
 * @param pipelineSnapshots materialized T9 pipeline snapshots
 * @param fields index-local field descriptors
 * @param auditPolicy audit policy flags
 * @param createOffline whether explicit offline creation is allowed
 * @param riskAccepted whether explicit leakage-increasing risk is accepted
 */
record IndexCreateDescriptor(
        String indexId,
        String displayName,
        String ownerSubjectId,
        CatalogSecurityDescriptor securityDescriptor,
        IndexProductProfile productProfile,
        IndexRetentionProfile retentionProfile,
        IndexDynamizationProfile dynamizationProfile,
        Set<IndexCapability> capabilities,
        List<PipelineSnapshotDescriptor> pipelineSnapshots,
        List<IndexFieldDescriptor> fields,
        IndexAuditPolicy auditPolicy,
        boolean createOffline,
        boolean riskAccepted) {

    static final String OWNER_UNASSIGNED = "owner-unassigned";

    IndexCreateDescriptor {
        indexId = IndexValidation.validateIndexId(indexId);
        displayName = IndexValidation.validateText(displayName, "displayName", 256, false);
        ownerSubjectId = ownerSubjectId == null || ownerSubjectId.isBlank()
                ? OWNER_UNASSIGNED
                : IndexValidation.validateReference(ownerSubjectId, "ownerSubjectId");
        securityDescriptor = Objects.requireNonNull(securityDescriptor, "securityDescriptor");
        productProfile = Objects.requireNonNull(productProfile, "productProfile");
        retentionProfile = Objects.requireNonNull(retentionProfile, "retentionProfile");
        dynamizationProfile = Objects.requireNonNull(dynamizationProfile, "dynamizationProfile");
        capabilities = IndexValidation.validateCapabilities(capabilities);
        pipelineSnapshots = List.copyOf(Objects.requireNonNull(pipelineSnapshots, "pipelineSnapshots"));
        if (pipelineSnapshots.isEmpty()
                || pipelineSnapshots.size() > IndexValidation.MAX_PIPELINE_SNAPSHOT_COUNT) {
            throw new IndexLifecycleException("pipelineSnapshots count is outside supported bounds.");
        }
        fields = List.copyOf(Objects.requireNonNull(fields, "fields"));
        auditPolicy = Objects.requireNonNull(auditPolicy, "auditPolicy");
    }

    boolean ownerUnassigned() {
        return OWNER_UNASSIGNED.equals(ownerSubjectId);
    }
}
