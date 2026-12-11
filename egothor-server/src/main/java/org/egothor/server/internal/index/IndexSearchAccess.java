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
import org.egothor.server.internal.catalog.IndexCatalogRegistry;

/**
 * T10-owned access point for T12 internal search services.
 *
 * <p>The access point owns no search semantics. It coordinates the per-index lifecycle/configuration
 * lock, validates catalog/config consistency, and exposes the already-open public resident kernel
 * handle without opening indexes on demand.</p>
 */
public final class IndexSearchAccess {

    private final IndexLocalConfigStore store;
    private final IndexCatalogRegistry catalogRegistry;
    private final IndexHandleRegistry handles;
    private final Clock clock;

    IndexSearchAccess(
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
     * consistency, or inspect runtime kernel handles. T12 uses it before authorization so hidden or
     * unauthorized callers do not learn index-local state.</p>
     *
     * @param indexId target index id
     * @return catalog authorization summary
     */
    public CatalogIndexRecord authorizationSummary(final String indexId) {
        return catalogRegistry.requireIndex(IndexValidation.validateIndexId(indexId));
    }

    /**
     * Returns whether the index-local query audit policy is enabled for best-effort terminal denial
     * and failure audit after authorization has already produced a non-disclosing decision.
     *
     * @param indexId target index id
     * @return {@code true} if query audit is enabled
     */
    public boolean queryAuditEnabled(final String indexId) {
        final String validated = IndexValidation.validateIndexId(indexId);
        try (IndexConfigLock lock = store.acquireSearchLock(validated)) {
            Objects.requireNonNull(lock, "lock");
            return store.load(validated).payload().auditPolicy().auditQueries();
        }
    }

    /**
     * Opens a search lease for an index without opening the kernel on demand.
     *
     * @param indexId target index id
     * @return search lease; the caller must close it
     */
    @SuppressWarnings("PMD.UseTryWithResources")
    public IndexSearchLease openSearch(final String indexId) {
        final String validated = IndexValidation.validateIndexId(indexId);
        final IndexConfigLock lock = store.acquireSearchLock(validated);
        boolean success = false;
        IndexRuntimeHandleLease handleLease = null;
        try {
            final IndexLocalConfig config = store.load(validated);
            final CatalogIndexRecord catalogRecord = catalogRegistry.requireIndex(config.indexId());
            if (!catalogMatchesConfig(catalogRecord, config)) {
                throw new IndexLifecycleException("Catalog and index-local configuration differ.");
            }
            handleLease = handles.acquire(validated, clock.instant());
            final ResidentTankerKernel kernel = residentKernel(handleLease);
            final IndexSearchLease lease = new IndexSearchLease(
                    lock,
                    handleLease,
                    view(config),
                    catalogRecord,
                    kernel);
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

    private static IndexSearchConfigView view(final IndexLocalConfig config) {
        final IndexLocalConfigPayload payload = config.payload();
        return new IndexSearchConfigView(
                config.indexId(),
                payload.state(),
                payload.offlineReason(),
                payload.ownerSubjectId(),
                payload.productProfile().name(),
                payload.retentionProfile().name(),
                payload.riskAccepted(),
                new IndexSearchKernelFeatureView(payload.kernelFeatures().prefixQuerySupported()),
                new IndexSearchAuditPolicyView(payload.auditPolicy().auditQueries()),
                fieldViews(payload.fields()));
    }

    private static List<IndexSearchFieldView> fieldViews(final List<IndexFieldDescriptor> fields) {
        final ArrayList<IndexSearchFieldView> result = new ArrayList<>(fields.size());
        for (final IndexFieldDescriptor field : fields) {
            result.add(new IndexSearchFieldView(
                    field.fieldName(),
                    field.fieldId(),
                    field.searchable(),
                    field.capabilities().contains(IndexCapability.EXACT_SEARCH),
                    field.capabilities().contains(IndexCapability.PREFIX_SEARCH)));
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
