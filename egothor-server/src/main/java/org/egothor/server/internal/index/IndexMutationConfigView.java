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
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogOfflineReason;

/**
 * Narrow T10-owned index-local configuration view for internal document mutation services.
 *
 * @param indexId stable index id
 * @param state catalog/config lifecycle state
 * @param offlineReason optional offline reason
 * @param ownerSubjectId assigned owner subject id
 * @param documentKeyPolicy index-local document-key policy
 * @param documentKeyPolicyId index-local document-key policy identifier
 * @param keyedMutationResolverSupported whether the T10-open public kernel handle has keyed mutation resolver support
 * @param kernelFeatures public kernel feature summary
 * @param auditPolicy mutation audit policy
 * @param fields schema fields accepted by document mutation validation
 */
public record IndexMutationConfigView(
        String indexId,
        CatalogIndexState state,
        CatalogOfflineReason offlineReason,
        String ownerSubjectId,
        IndexDocumentKeyPolicy documentKeyPolicy,
        String documentKeyPolicyId,
        boolean keyedMutationResolverSupported,
        IndexMutationKernelFeatureView kernelFeatures,
        IndexMutationAuditPolicyView auditPolicy,
        List<IndexMutationFieldView> fields) {

    /**
     * Creates a validated mutation configuration view.
     */
    public IndexMutationConfigView {
        indexId = IndexValidation.validateIndexId(indexId);
        state = Objects.requireNonNull(state, "state");
        ownerSubjectId = IndexValidation.validateReference(ownerSubjectId, "ownerSubjectId");
        documentKeyPolicy = Objects.requireNonNull(documentKeyPolicy, "documentKeyPolicy");
        documentKeyPolicyId = IndexValidation.validateReference(documentKeyPolicyId, "documentKeyPolicyId");
        kernelFeatures = Objects.requireNonNull(kernelFeatures, "kernelFeatures");
        auditPolicy = Objects.requireNonNull(auditPolicy, "auditPolicy");
        fields = List.copyOf(Objects.requireNonNull(fields, "fields"));
    }
}
