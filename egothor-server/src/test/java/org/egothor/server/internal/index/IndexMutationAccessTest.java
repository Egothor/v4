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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogProfileRefs;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.CatalogTermHashDerivationRef;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;
import org.egothor.server.internal.pipeline.PipelineDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotOrigin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class IndexMutationAccessTest {

    private static final String INDEX_ID = "idx-mutation-access";
    private static final String OWNER_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2030-01-01T00:00:00Z"), ZoneOffset.UTC);

    @TempDir
    private Path directory;

    @Test
    void authorizationSummaryDoesNotRequireLocalConfigOrKernel() {
        final IndexLocalConfigStore store = new IndexLocalConfigStore(directory);
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord published = catalog.upsert(indexRecord(store.create(config())));
        try (IndexHandleRegistry handles = new IndexHandleRegistry()) {
            final IndexMutationAccess access = new IndexMutationAccess(store, catalog, handles, CLOCK);
            assertEquals(published, access.authorizationSummary(INDEX_ID));
            assertThrows(IndexLifecycleException.class, () -> access.authorizationSummary("../escape"));
            assertThrows(ServerCatalogFormatException.class, () -> access.authorizationSummary("idx-unknown"));
        }
    }

    @Test
    void documentDeleteAuditReadsLocalConfigAndRejectsMissingTarget() {
        final IndexLocalConfigStore store = new IndexLocalConfigStore(directory);
        store.create(config());
        try (IndexHandleRegistry handles = new IndexHandleRegistry()) {
            final IndexMutationAccess access = new IndexMutationAccess(
                    store, new IndexCatalogRegistry(directory), handles, CLOCK);
            assertFalse(access.documentDeleteAuditEnabled(INDEX_ID));
            assertThrows(IndexLifecycleException.class, () -> access.documentDeleteAuditEnabled("idx-unknown"));
            assertThrows(IndexLifecycleException.class, () -> access.documentDeleteAuditEnabled("../escape"));
        }
    }

    @Test
    void openMutationChecksCatalogAndReleasesIndexLockOnFailure() {
        final IndexLocalConfigStore store = new IndexLocalConfigStore(directory);
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(directory);
        final IndexLocalConfig stored = store.create(config());
        catalog.upsert(indexRecord(stored));
        try (IndexHandleRegistry handles = new IndexHandleRegistry()) {
            final IndexMutationAccess access = new IndexMutationAccess(store, catalog, handles, CLOCK);
            try (IndexMutationLease lease = access.openMutation(INDEX_ID)) {
                assertEquals(INDEX_ID, lease.catalogRecord().indexId());
                assertNull(lease.kernel());
                assertThrows(IndexLifecycleException.class, () -> store.acquireLock(INDEX_ID));
            }
            try (IndexMutationLease lease = access.openMutation(INDEX_ID, null, null)) {
                assertEquals(INDEX_ID, lease.config().indexId());
            }
            assertThrows(ServerCatalogFormatException.class, () -> access.openMutation("idx-unknown"));
            try (IndexConfigLock released = store.acquireLock("idx-unknown")) {
                assertNotNull(released);
            }
            assertThrows(IndexLifecycleException.class, () -> access.openMutation("../escape"));
        }
    }

    private static IndexLocalConfig config() {
        final PipelineDescriptor descriptor = PipelineDescriptor.create(
                "Plain text", "plain-text", List.of(), List.of(), List.of(),
                "und", "NONE", "NONE", "", "", "", Map.of());
        final PipelineSnapshotDescriptor snapshot = new PipelineSnapshotDescriptor(
                descriptor, descriptor.fingerprint(),
                new PipelineSnapshotOrigin(
                        "plain-text-default", 1, descriptor.fingerprint(), descriptor.fingerprint(),
                        CLOCK.instant(), false));
        final IndexLocalConfigPayload payload = new IndexLocalConfigPayload(
                CatalogIndexState.CLOSED, null, OWNER_ID,
                IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                IndexDynamizationProfile.STANDARD,
                IndexTermHashBinding.from(Fnv1aTermHashFunction.compatibilityDescriptor()),
                new IndexKernelFeatureSummary(true, true, true, true, true, false, false),
                new IndexAuditPolicy(false, false, false, false, false, false),
                EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH),
                List.of(IndexPipelineSnapshotRecord.from("pipe-1", snapshot)),
                List.of(new IndexFieldDescriptor(
                        "body", 0, IndexFieldType.TEXT, true, false, false, false,
                        "pipe-1", EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH))),
                false, false, 0L, false,
                IndexLocalConfigPayload.CONFIG_FINGERPRINT_PLACEHOLDER);
        return new IndexLocalConfig(INDEX_ID, 0L, payload);
    }

    private static CatalogIndexRecord indexRecord(final IndexLocalConfig config) {
        return new CatalogIndexRecord(
                config.indexId(), "Mutation access", "indexes/" + config.indexId(), OWNER_ID,
                CatalogIndexState.CLOSED, null, config.payload().configFingerprint(),
                new CatalogSecurityDescriptor(
                        new CatalogConfidentialityDescriptor("PUBLIC", 0, List.of()),
                        new CatalogIntegrityDescriptor("ORDINARY", 0, false, List.of()),
                        new CatalogConflictDescriptor("none", "none"),
                        IndexAuthorizationDescriptor.denyByDefault()),
                new CatalogTermHashDerivationRef(
                        config.payload().termHashBinding().functionId(), "DEFAULT_UNKEYED", 1, "INDEX", null, true),
                new CatalogProfileRefs("AUDIT_DISABLED", "STANDARD", "DEFAULT"), List.of());
    }
}
