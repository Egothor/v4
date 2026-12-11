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

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.resident.ResidentTankerKernel;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;

/**
 * T10-owned access point for T11 document mutation services.
 *
 * <p>The access point owns no mutation semantics. It only coordinates the per-index
 * lifecycle/configuration lock, validates catalog/config consistency, and exposes the already-open
 * public resident kernel handle. Document validation, authorization, audit ordering, and public
 * kernel mutation invocation remain owned by T11.</p>
 */
public final class IndexMutationAccess {

    private final IndexLocalConfigStore store;
    private final IndexCatalogRegistry catalogRegistry;
    private final IndexHandleRegistry handles;
    private final Clock clock;

    IndexMutationAccess(
            final IndexLocalConfigStore store,
            final IndexCatalogRegistry catalogRegistry,
            final IndexHandleRegistry handles,
            final Clock clock) {
        this.store = Objects.requireNonNull(store, "store");
        this.catalogRegistry = Objects.requireNonNull(catalogRegistry, "catalogRegistry");
        this.handles = Objects.requireNonNull(handles, "handles");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Resolves only the catalog authorization summary for an index.
     *
     * <p>This method intentionally does not load index-local configuration, check catalog/config
     * consistency, or inspect runtime kernel handles. T13 uses it before delete-by-query governance
     * authorization so hidden or unauthorized callers do not learn index-local state.</p>
     *
     * @param indexId target index id
     * @return catalog authorization summary
     */
    public CatalogIndexRecord authorizationSummary(final String indexId) {
        return catalogRegistry.requireIndex(IndexValidation.validateIndexId(indexId));
    }

    /**
     * Returns whether index-local document-delete audit is enabled.
     *
     * <p>This helper is used only after a non-disclosing authorization decision has already been
     * made and the caller needs to emit a terminal denial audit. It does not expose the loaded
     * configuration to the caller.</p>
     *
     * @param indexId target index id
     * @return {@code true} if document-delete audit is enabled
     */
    public boolean documentDeleteAuditEnabled(final String indexId) {
        final String validated = IndexValidation.validateIndexId(indexId);
        try (IndexConfigLock lock = store.acquireLock(validated)) {
            Objects.requireNonNull(lock, "lock");
            return store.load(validated).payload().auditPolicy().auditDocumentDeletes();
        }
    }

    /**
     * Opens an unbound mutation lease for an unprotected index without opening the kernel on demand.
     * Protected targets require the overload accepting a live browser execution proof.
     *
     * @param indexId target index id
     * @return mutation lease; the caller must close it
     */
    public IndexMutationLease openMutation(final String indexId) {
        return openMutation(indexId, null, null);
    }

    /**
     * Opens a physical mutation lease only after checking a protected target's live browser proof.
     * The check occurs under the index lock before index-local configuration or a runtime handle is
     * accessed. The caller must still reauthorize against the returned lease before mutation.
     *
     * @param indexId physical index ID
     * @param session authenticated subject, or null for an unbound internal caller
     * @param permit live browser proof, or null for an unprotected target
     * @return owned mutation lease
     */
    @SuppressWarnings("PMD.UseTryWithResources")
    public IndexMutationLease openMutation(
            final String indexId,
            final SubjectSession session,
            final SearchConflictAuthority.PhysicalExecutionPermit permit) {
        final String validated = IndexValidation.validateIndexId(indexId);
        final IndexConfigLock lock = store.acquireLock(validated);
        boolean success = false;
        IndexRuntimeHandleLease handleLease = null;
        try {
            final CatalogIndexRecord beforeAccess = catalogRegistry.requireIndex(validated);
            if (permit != null && (session == null
                    || !permit.validFor(beforeAccess, session, clock.instant()))
                    || permit == null && beforeAccess.security().authorization().conflictPolicy().enabled()) {
                throw new PhysicalIndexAccessDeniedException();
            }
            final IndexLocalConfig config = store.load(validated);
            final CatalogIndexRecord catalogRecord = catalogRegistry.requireIndex(config.indexId());
            if (!catalogMatchesConfig(catalogRecord, config)) {
                throw new IndexLifecycleException("Catalog and index-local configuration differ.");
            }
            handleLease = handles.acquire(validated, clock.instant());
            final ResidentTankerKernel kernel = residentKernel(handleLease);
            final IndexMutationLease lease =
                    new IndexMutationLease(lock, handleLease, view(config), catalogRecord, kernel);
            success = true;
            return lease;
        } finally {
            if (!success) {
                if (handleLease != null) {
                    handleLease.close();
                }
                lock.close();
            }
        }
    }

    private ResidentTankerKernel residentKernel(final IndexRuntimeHandleLease handleLease) {
        if (handleLease == null) {
            return null;
        }
        final IndexRuntimeHandle handle = handleLease.handle();
        if (handle instanceof ResidentIndexRuntimeHandle resident) {
            return resident.kernel();
        }
        throw new IndexLifecycleException("Open index runtime handle is not a resident public kernel handle.");
    }

    private static IndexMutationConfigView view(final IndexLocalConfig config) {
        final IndexLocalConfigPayload payload = config.payload();
        return new IndexMutationConfigView(
                config.indexId(),
                payload.state(),
                payload.offlineReason(),
                payload.ownerSubjectId(),
                payload.documentKeyPolicy(),
                payload.documentKeyPolicyId(),
                payload.keyedMutationResolverSupported(),
                new IndexMutationKernelFeatureView(
                        payload.kernelFeatures().deleteByDocumentKeySupported(),
                        payload.kernelFeatures().deleteByQuerySupported()),
                new IndexMutationAuditPolicyView(
                        payload.auditPolicy().auditDocumentAdds(),
                        payload.auditPolicy().auditDocumentUpdates(),
                        payload.auditPolicy().auditDocumentDeletes(),
                        payload.auditPolicy().auditIndexingDetails()),
                fieldViews(payload.fields()));
    }

    private static List<IndexMutationFieldView> fieldViews(final List<IndexFieldDescriptor> fields) {
        final ArrayList<IndexMutationFieldView> result = new ArrayList<>(fields.size());
        for (final IndexFieldDescriptor field : fields) {
            result.add(new IndexMutationFieldView(
                    field.fieldName(),
                    field.fieldId(),
                    field.fieldType().name(),
                    field.multiValue(),
                    field.required()));
        }
        return List.copyOf(result);
    }

    private static boolean catalogMatchesConfig(
            final CatalogIndexRecord catalogRecord,
            final IndexLocalConfig config) {
        final IndexLocalConfigPayload payload = config.payload();
        return catalogRecord.configFingerprint().equals(payload.configFingerprint())
                && catalogRecord.state() == payload.state()
                && catalogRecord.ownerSubjectId().equals(payload.ownerSubjectId())
                && catalogRecord.offlineReason() == payload.offlineReason()
                && catalogRecord.termHashDerivation().derivationId().equals(payload.termHashBinding().functionId())
                && "DEFAULT_UNKEYED".equals(catalogRecord.termHashDerivation().derivationKind());
    }
}
