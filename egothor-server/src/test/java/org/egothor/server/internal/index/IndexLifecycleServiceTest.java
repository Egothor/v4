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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.logging.Logger;
import org.egothor.server.configuration.EgothorIndexQuotaConfiguration;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.CompartmentRule;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConfidentialityReadRule;
import org.egothor.server.internal.authorization.ConfidentialityWriteRule;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.audit.IndexLifecycleAuditBridge;
import org.egothor.server.internal.audit.SecurityAdministrationAuditBridge;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogMetaIndexMember;
import org.egothor.server.internal.catalog.CatalogMetaIndexRecord;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogOfflineReason;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.FileIdentityRepository;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.secrets.SecretProviderRegistry;
import org.egothor.server.internal.pipeline.PipelineDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotOrigin;
import org.egothor.server.internal.pipeline.PipelineTemplateRef;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.security.SecurityAdministrationResult;
import org.egothor.server.internal.security.SecurityAdministrationService;
import org.egothor.server.internal.security.SecurityAdministrationStatus;
import org.egothor.server.lifecycle.EgothorServerLifecycleState;
import org.egothor.server.lifecycle.EgothorServerReadinessSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class IndexLifecycleServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-05T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String OWNER_ID = "sub-22222222-2222-2222-2222-222222222222";
    private static final String NEXT_OWNER_ID = "sub-33333333-3333-3333-3333-333333333333";

    @TempDir
    private Path temporaryDirectory;

    @Test
    void protectedPhysicalOpenAndMutationRequireCurrentBrowserPermit() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE, IdentityPermission.INDEX_WRITE);
        final String indexId = "idx-protected-permit";
        runtime.service.createIndex(descriptor(indexId, OWNER_ID, protectedSecurity(),
                IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false), runtime.session);
        assertThrows(PhysicalIndexAccessDeniedException.class,
                () -> runtime.service.openIndex(indexId, runtime.context));
        final SearchConflictAuthority authority = new SearchConflictAuthority(2);
        final SearchBrowserBinding binding = new SearchBrowserBinding("browser-protected-open",
                runtime.session.subjectId(), NOW.plusSeconds(60));
        assertEquals(List.of(indexId), authority.selectAndReserve(binding,
                List.of(new SearchConflictAuthority.Candidate(indexId, "industry", "Alfa")),
                NOW, (candidate, at) -> true).targetIds());
        final CatalogIndexRecord record = new IndexCatalogRegistry(temporaryDirectory).requireIndex(indexId);
        final SearchConflictAuthority.PhysicalExecutionPermit permit = authority.physicalExecutionPermit(
                binding, record, runtime.session, NOW, (candidate, at) -> true,
                (subject, at) -> true);
        final IndexOperationContext protectedContext = new IndexOperationContext(runtime.session,
                runtime.context.identitySnapshot(), runtime.context.authenticationContext(),
                new ConflictContext(Map.of("industry", "Alfa")), NOW, permit);
        assertEquals(CatalogIndexState.OPEN, runtime.service.openIndex(indexId, protectedContext).payload().state());
        try (IndexMutationLease lease = runtime.service.documentMutationAccess().openMutation(
                indexId, runtime.session, permit)) {
            assertEquals(indexId, lease.catalogRecord().indexId());
        }
        authority.invalidate(binding);
        assertThrows(PhysicalIndexAccessDeniedException.class,
                () -> runtime.service.documentMutationAccess().openMutation(indexId, runtime.session, permit));
    }

    @Test
    void createStandardIndexCreatesLocalConfigAndEmptyKernelThroughPublicApi() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        final IndexLocalConfig created = runtime.service.createIndex(
                descriptor("idx-standard", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);

        assertEquals(CatalogIndexState.CLOSED, created.payload().state());
        assertEquals("fnv1a-128", created.payload().termHashBinding().functionId());
        assertTrue(Files.isDirectory(temporaryDirectory.resolve("indexes").resolve("idx-standard").resolve("kernel")));
        assertTrue(runtime.events.stream().anyMatch(event -> event.operation() == IndexLifecycleOperation.CREATE));
        assertTrue(runtime.events.stream().anyMatch(event -> event.operation() == IndexLifecycleOperation.CREATE_VALIDATE));
    }

    @Test
    void createPersistsCatalogSummaryWithConfigFingerprint() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        final IndexLocalConfig created = runtime.service.createIndex(
                descriptor("idx-catalog", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);

        final CatalogIndexRecord catalogRecord = new IndexCatalogRegistry(temporaryDirectory).requireIndex("idx-catalog");

        assertEquals(created.payload().configFingerprint(), catalogRecord.configFingerprint());
        assertEquals(CatalogIndexState.CLOSED, catalogRecord.state());
        assertEquals(OWNER_ID, catalogRecord.ownerSubjectId());
        assertEquals("indexes/idx-catalog", catalogRecord.relativeStoragePath());
    }

    @Test
    void protectedMetadataCannotUseUnboundLifecycleInventory() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE, IdentityPermission.INDEX_READ);
        runtime.service.createIndex(descriptor(
                "idx-protected-metadata", OWNER_ID, protectedSecurity(), IndexProductProfile.STANDARD,
                IndexRetentionProfile.STANDARD, false), runtime.session);
        assertThrows(IndexLifecycleException.class,
                () -> runtime.service.getIndex("idx-protected-metadata", runtime.context));
        assertTrue(runtime.service.listIndexes(runtime.context).stream()
                .noneMatch(item -> "idx-protected-metadata".equals(item.config().indexId())));
    }

    @Test
    void freshServiceCanLoadAndOpenExistingIndexAfterRestart() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-restart", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.close();

        final TestRuntime restarted = runtime(
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE,
                IdentityPermission.INDEX_READ);
        final IndexLocalConfig loaded = restarted.service.getIndex("idx-restart", restarted.context);
        final IndexLocalConfig opened = restarted.service.openIndex("idx-restart", restarted.context);

        assertEquals(OWNER_ID, loaded.payload().ownerSubjectId());
        assertEquals("plain-text-default", loaded.payload().pipelineSnapshots().get(0).sourceTemplateId());
        assertEquals(CatalogIndexState.OPEN, opened.payload().state());
        assertTrue(restarted.service.isOpen("idx-restart"));
    }

    @Test
    void manualOpenRestoresPersistedOpenIndexWithoutRepublishing() throws IOException {
        final TestRuntime initial = runtime(IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN, IdentityPermission.INDEX_MANAGE);
        initial.service.createIndex(descriptor("idx-persisted-open", OWNER_ID,
                IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false), initial.session);
        final IndexLocalConfig opened = initial.service.openIndex("idx-persisted-open", initial.context);
        final Path current = temporaryDirectory.resolve("indexes/idx-persisted-open/kernel/CURRENT");
        final byte[] published = Files.readAllBytes(current);
        initial.service.close();

        final TestRuntime restarted = runtime(IdentityPermission.INDEX_MANAGE, IdentityPermission.INDEX_READ);
        assertFalse(restarted.service.isOpen("idx-persisted-open"));
        final IndexLifecycleService.IndexVisibilitySummary beforeOpen =
                restarted.service.listIndexes(restarted.context).getFirst();
        assertEquals(CatalogIndexState.OPEN, beforeOpen.config().payload().state());
        assertFalse(beforeOpen.maySearch());
        final IndexLocalConfig restored = restarted.service.openIndex("idx-persisted-open", restarted.context);
        assertTrue(restarted.service.isOpen("idx-persisted-open"));
        assertTrue(restarted.service.listIndexes(restarted.context).getFirst().maySearch());
        assertEquals(CatalogIndexState.OPEN, restored.payload().state());
        assertEquals(opened.sequence(), restored.sequence());
        assertEquals(opened.payload().configFingerprint(), restored.payload().configFingerprint());
        assertArrayEquals(published, Files.readAllBytes(current));
    }

    @Test
    void persistedOpenCannotInitializeEmptyKernelWhenCurrentIsMissing() throws IOException {
        final TestRuntime initial = runtime(IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN, IdentityPermission.INDEX_MANAGE);
        initial.service.createIndex(descriptor("idx-missing-current", OWNER_ID,
                IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false), initial.session);
        initial.service.openIndex("idx-missing-current", initial.context);
        final Path current = temporaryDirectory.resolve("indexes/idx-missing-current/kernel/CURRENT");
        initial.service.close();
        Files.delete(current);

        final TestRuntime restarted = runtime(IdentityPermission.INDEX_MANAGE, IdentityPermission.INDEX_READ);
        assertThrows(IndexLifecycleException.class,
                () -> restarted.service.openIndex("idx-missing-current", restarted.context));
        assertFalse(restarted.service.isOpen("idx-missing-current"));
        assertFalse(Files.exists(current));
    }

    @Test
    void autoStartCannotInitializeEmptyKernelForPersistedOpenIndex() throws IOException {
        final TestRuntime initial = runtime(IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN, IdentityPermission.INDEX_MANAGE,
                IdentityPermission.INDEX_CONFIGURE_AUTOSTART);
        initial.service.createIndex(descriptor("idx-missing-kernel", OWNER_ID,
                IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false), initial.session);
        initial.service.configureAutoStart("idx-missing-kernel", true,
                initial.context, IndexAutoStartQuotaPolicy.DEFAULT);
        initial.service.openIndex("idx-missing-kernel", initial.context);
        final Path kernel = temporaryDirectory.resolve("indexes/idx-missing-kernel/kernel");
        initial.service.close();
        Files.move(kernel, temporaryDirectory.resolve("kernel-held"));

        final TestRuntime restarted = runtime(IdentityPermission.INDEX_MANAGE, IdentityPermission.INDEX_READ);
        final IndexAutoStartReport report = restarted.service.autoStartConfiguredIndexes(
                restarted.context, IndexAutoStartQuotaPolicy.DEFAULT);
        assertEquals(1, report.failedOpen());
        assertFalse(restarted.service.isOpen("idx-missing-kernel"));
        assertFalse(Files.exists(kernel));
    }

    @Test
    void getAndListRequireMetadataAuthorization() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-read-meta", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        final TestRuntime authorized = runtime(IdentityPermission.INDEX_READ);
        final TestRuntime denied = runtime(IdentityPermission.INDEX_WRITE);

        assertEquals("idx-read-meta", authorized.service.getIndex("idx-read-meta", authorized.context).indexId());
        assertEquals(1, authorized.service.listIndexes(authorized.context).size());
        assertThrows(IndexLifecycleException.class, () -> denied.service.getIndex("idx-read-meta", denied.context));
        assertEquals(0, denied.service.listIndexes(denied.context).size());
    }

    @Test
    void listIndexesFiltersUnauthorizedEntries() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-list-visible", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.createIndex(
                descriptor(
                        "idx-list-hidden",
                        OWNER_ID,
                        restrictedSecurity(),
                        IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        final TestRuntime reader = runtime(IdentityPermission.INDEX_READ);

        final List<IndexLifecycleService.IndexVisibilitySummary> listed = reader.service.listIndexes(reader.context);

        assertEquals(1, listed.size());
        assertEquals("idx-list-visible", listed.get(0).config().indexId());
        assertTrue(reader.events.stream().anyMatch(event -> "AUTHORIZATION_DENIED".equals(event.reasonCode())));
    }

    @Test
    void listIndexesSkipsHiddenBrokenEntriesBeforeLoadingIndexLocalConfig() throws IOException {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-list-healthy", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.createIndex(
                descriptor(
                        "idx-list-broken-hidden",
                        OWNER_ID,
                        restrictedSecurity(),
                        IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        Files.delete(store.configFile("idx-list-broken-hidden"));
        final TestRuntime reader = runtime(IdentityPermission.INDEX_READ);

        final List<IndexLifecycleService.IndexVisibilitySummary> listed = reader.service.listIndexes(reader.context);

        assertEquals(1, listed.size());
        assertEquals("idx-list-healthy", listed.get(0).config().indexId());
        assertTrue(reader.events.stream().anyMatch(event -> "AUTHORIZATION_DENIED".equals(event.reasonCode())));
    }

    @Test
    void listIndexesFailsControlledForAuthorizedBrokenEntry() throws IOException {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-list-broken-visible", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session);
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        Files.delete(store.configFile("idx-list-broken-visible"));
        final TestRuntime reader = runtime(IdentityPermission.INDEX_READ);

        final IndexLifecycleException exception = assertThrows(
                IndexLifecycleException.class,
                () -> reader.service.listIndexes(reader.context));

        assertEquals("Authorized index metadata is unavailable.", exception.getMessage());
        assertFalse(exception.getMessage().contains(temporaryDirectory.toString()));
        assertTrue(reader.events.stream().anyMatch(event -> "INDEX_METADATA_UNAVAILABLE".equals(event.reasonCode())));
    }

    @Test
    void freshServicePreservesSecurityDescriptorAfterRestart() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-security-restart", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session);

        final TestRuntime unauthorized = runtime(IdentityPermission.INDEX_READ);

        assertThrows(IndexLifecycleException.class, () -> unauthorized.service.openIndex(
                "idx-security-restart",
                unauthorized.context));
        assertTrue(unauthorized.events.stream().anyMatch(event -> "AUTHORIZATION_DENIED".equals(event.reasonCode())));
    }

    @Test
    void ownerlessIndexIsOfflineAndCannotOpenUntilOwnerAssigned() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        final IndexLocalConfig ownerless = runtime.service.createIndex(
                descriptor("idx-ownerless", null, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false),
                runtime.session);

        assertEquals(CatalogIndexState.OFFLINE, ownerless.payload().state());
        assertEquals(CatalogOfflineReason.OWNER_UNASSIGNED, ownerless.payload().offlineReason());
        assertThrows(IndexLifecycleException.class, () -> runtime.service.openIndex("idx-ownerless", runtime.context));

        final IndexLocalConfig assigned = runtime.service.assignOwner("idx-ownerless", OWNER_ID, runtime.context);
        assertEquals(CatalogIndexState.CLOSED, assigned.payload().state());
        assertEquals(OWNER_ID, assigned.payload().ownerSubjectId());
    }

    @Test
    void lifecycleOperationsAreT7AuthorizedAndDeterministic() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-life", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false),
                runtime.session);

        assertEquals(CatalogIndexState.OPEN, runtime.service.openIndex("idx-life", runtime.context).payload().state());
        assertTrue(runtime.service.isOpen("idx-life"));
        assertEquals(CatalogIndexState.CLOSED, runtime.service.closeIndex("idx-life", runtime.context).payload().state());
        assertFalse(runtime.service.isOpen("idx-life"));
        runtime.service.openIndex("idx-life", runtime.context);
        assertEquals(CatalogIndexState.ARCHIVED, runtime.service.archiveIndex("idx-life", runtime.context).payload().state());
        assertEquals(CatalogIndexState.CLOSED, runtime.service.restoreIndex("idx-life", runtime.context).payload().state());
    }

    @Test
    void configureAutoStartRequiresDedicatedAuthorizationAndPersistsIndexLocalFlag() {
        final TestRuntime creator = runtime(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.INDEX_CONFIGURE_AUTOSTART);
        creator.service.createIndex(
                descriptor("idx-autostart", SUBJECT_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                creator.session);

        final IndexLocalConfig enabled = creator.service.configureAutoStart(
                "idx-autostart",
                true,
                creator.context,
                IndexAutoStartQuotaPolicy.DEFAULT);
        final TestRuntime ownerOnly = runtime(IdentityPermission.INDEX_CREATE);

        assertTrue(enabled.payload().autoStart());
        assertTrue(new IndexLocalConfigStore(temporaryDirectory).load("idx-autostart").payload().autoStart());
        assertThrows(IndexLifecycleException.class, () -> ownerOnly.service.configureAutoStart(
                "idx-autostart",
                false,
                ownerOnly.context,
                IndexAutoStartQuotaPolicy.DEFAULT));
        assertTrue(ownerOnly.events.stream().anyMatch(event -> "AUTHORIZATION_DENIED".equals(event.reasonCode())));
    }

    @Test
    void indexOwnershipAndAutoStartQuotasAreEnforcedDeterministically() {
        final TestRuntime runtime = runtime(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.INDEX_CONFIGURE_AUTOSTART);
        final IndexAutoStartQuotaPolicy oneOwnedIndex = new IndexAutoStartQuotaPolicy(10, 1, 10);
        runtime.service.createIndex(
                descriptor("idx-quota-owned", SUBJECT_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session,
                oneOwnedIndex);

        assertThrows(IndexLifecycleException.class, () -> runtime.service.createIndex(
                descriptor("idx-quota-owned-second", SUBJECT_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session,
                oneOwnedIndex));
        final IndexAutoStartQuotaPolicy oneAutoStartedPerOwner = new IndexAutoStartQuotaPolicy(10, 10, 1);
        runtime.service.configureAutoStart(
                "idx-quota-owned",
                true,
                runtime.context,
                oneAutoStartedPerOwner);
        runtime.service.createIndex(
                descriptor("idx-quota-auto-second", SUBJECT_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session,
                oneAutoStartedPerOwner);

        assertThrows(IndexLifecycleException.class, () -> runtime.service.configureAutoStart(
                "idx-quota-auto-second",
                true,
                runtime.context,
                oneAutoStartedPerOwner));
    }

    @Test
    void ownerAssignmentAndReplacementUseConfiguredOwnedIndexQuota() {
        final TestRuntime runtime = runtime(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        final IndexAutoStartQuotaPolicy oneOwnedIndex = new IndexAutoStartQuotaPolicy(10, 1, 10);
        final IndexAutoStartQuotaPolicy twoOwnedIndexes = new IndexAutoStartQuotaPolicy(10, 2, 10);
        runtime.service.createIndex(
                descriptor("idx-owned-existing", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session,
                oneOwnedIndex);
        runtime.service.createIndex(
                descriptor("idx-ownerless-configured", null, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, true),
                runtime.session,
                oneOwnedIndex);
        runtime.service.createIndex(
                descriptor("idx-transfer-configured", SUBJECT_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session,
                twoOwnedIndexes);

        assertThrows(IndexLifecycleException.class, () -> runtime.service.assignOwner(
                "idx-ownerless-configured",
                OWNER_ID,
                runtime.context,
                oneOwnedIndex));
        assertEquals(NEXT_OWNER_ID, runtime.service.assignOwner(
                "idx-ownerless-configured",
                NEXT_OWNER_ID,
                runtime.context,
                twoOwnedIndexes).payload().ownerSubjectId());
        assertThrows(IndexLifecycleException.class, () -> runtime.service.replaceOwner(
                "idx-transfer-configured",
                OWNER_ID,
                runtime.context,
                false,
                oneOwnedIndex));
        assertEquals(NEXT_OWNER_ID, runtime.service.replaceOwner(
                "idx-transfer-configured",
                NEXT_OWNER_ID,
                runtime.context,
                false,
                twoOwnedIndexes).payload().ownerSubjectId());
    }

    @Test
    void startupAutoStartOpensConfiguredIndexesAndReportsSkipsAndFailures() throws IOException {
        final TestRuntime runtime = runtime(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.INDEX_CONFIGURE_AUTOSTART,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-startup-open", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.createIndex(
                descriptor("idx-startup-disabled", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session);
        runtime.service.createIndex(
                descriptor("idx-startup-offline", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.createIndex(
                descriptor("idx-startup-broken", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.configureAutoStart("idx-startup-open", true, runtime.context, IndexAutoStartQuotaPolicy.DEFAULT);
        runtime.service.configureAutoStart(
                "idx-startup-offline",
                true,
                runtime.context,
                IndexAutoStartQuotaPolicy.DEFAULT);
        runtime.service.configureAutoStart(
                "idx-startup-broken",
                true,
                runtime.context,
                IndexAutoStartQuotaPolicy.DEFAULT);
        forceStateWithCatalog("idx-startup-offline", CatalogIndexState.OFFLINE, CatalogOfflineReason.OWNER_UNASSIGNED);
        Files.delete(new IndexLocalConfigStore(temporaryDirectory).configFile("idx-startup-broken"));

        final IndexAutoStartReport report = runtime.service.autoStartConfiguredIndexes(
                runtime.context,
                IndexAutoStartQuotaPolicy.DEFAULT);

        assertEquals(1, report.attempted());
        assertEquals(1, report.opened());
        assertEquals(1, report.skippedDisabled());
        assertEquals(1, report.skippedOffline());
        assertEquals(1, report.failedConfig());
        assertTrue(runtime.service.isOpen("idx-startup-open"));
        assertFalse(runtime.service.isOpen("idx-startup-offline"));
        assertFalse(runtime.service.isOpen("idx-startup-broken"));
        assertTrue(report.decisions().stream().anyMatch(decision -> decision.status() == IndexAutoStartStatus.OPENED));
        assertTrue(report.decisions().stream().anyMatch(
                decision -> decision.status() == IndexAutoStartStatus.SKIPPED_OFFLINE));
        assertTrue(report.decisions().stream().anyMatch(
                decision -> decision.status() == IndexAutoStartStatus.SKIPPED_DISABLED));
        assertTrue(report.decisions().stream().anyMatch(
                decision -> decision.status() == IndexAutoStartStatus.FAILED_CONFIG));
    }

    @Test
    void wholeIndexDeletionRemovesCatalogConfigKernelRootAndRuntimeHandle() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-delete", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false),
                runtime.session);
        runtime.service.openIndex("idx-delete", runtime.context);
        assertTrue(runtime.service.isOpen("idx-delete"));
        final Path kernelRoot = temporaryDirectory.resolve("indexes").resolve("idx-delete").resolve("kernel");
        final ArrayList<OperationalAuditEvent> operationalEvents = new ArrayList<>();
        final OperationalService operations = operations(runtime.service, operationalEvents);

        final OperationalResult result = operations.deleteIndex(
                runtime.session,
                runtime.context.identitySnapshot(),
                "idx-delete");

        assertEquals(OperationalStatus.SUCCESS, result.status());
        assertEquals(OperationalReason.INDEX_DELETED, result.reason());
        assertFalse(new IndexCatalogRegistry(temporaryDirectory).containsIndex("idx-delete"));
        assertFalse(new IndexLocalConfigStore(temporaryDirectory).exists("idx-delete"));
        assertFalse(Files.exists(kernelRoot));
        assertFalse(runtime.service.isOpen("idx-delete"));
        assertThrows(ServerCatalogFormatException.class, () -> runtime.service.getIndex("idx-delete", runtime.context));
        assertTrue(runtime.events.stream().anyMatch(event -> event.operation() == IndexLifecycleOperation.LOGICAL_DELETE
                && IndexDeletionReason.DELETED.name().equals(event.reasonCode())));
        assertTrue(operationalEvents.stream().anyMatch(event -> event.action() == OperationalAction.INDEX_DELETE
                && event.status() == OperationalStatus.SUCCESS));
        assertFalse(result.toString().contains(temporaryDirectory.toString()));
    }

    @Test
    void referencedIndexCannotBeDestroyedAndGroupIdCannotOpenKernel() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-linked", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false), runtime.session);
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        final CatalogIndexRecord physical = registry.requireIndex("idx-linked");
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-linked", "inc-proposed", OWNER_ID, "Linked", "", 0L, 1,
                List.of(new CatalogMetaIndexMember(
                        physical.indexId(), physical.incarnationId(), BigDecimal.ONE))));
        final Path kernelRoot = temporaryDirectory.resolve("indexes").resolve("idx-linked").resolve("kernel");
        assertTrue(Files.exists(kernelRoot));
        final IndexDeletionResult denied = runtime.service.deleteIndex("idx-linked", runtime.context);
        assertEquals(IndexDeletionStatus.FAILED, denied.status());
        assertEquals(IndexDeletionReason.OFFLINE_TRANSITION_FAILED, denied.reason());
        assertTrue(Files.exists(kernelRoot));
        assertEquals(physical.state(), registry.requireIndex("idx-linked").state());
        registry.removeMetaIndex("meta-linked", 0L);
        assertEquals(IndexDeletionStatus.SUCCESS,
                runtime.service.deleteIndex("idx-linked", runtime.context).status());

        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "idx-group", "inc-proposed", OWNER_ID, "Group", "", 0L, 1, List.of()));
        assertThrows(IndexLifecycleException.class, () -> runtime.service.createIndex(
                descriptor("idx-group", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false), runtime.session));
        assertThrows(IndexLifecycleException.class,
                () -> runtime.service.openIndex("idx-group", runtime.context));
        assertEquals(0, runtime.service.openHandleCount());
        assertFalse(Files.exists(temporaryDirectory.resolve("indexes").resolve("idx-group")));
    }

    @Test
    // The test deliberately races two bounded operations and closes its executor before returning.
    @SuppressWarnings("PMD.DoNotUseThreads")
    void concurrentLinkAndDeleteCannotDestroyAReferencedIndex() throws Exception {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-link-race", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false), runtime.session);
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        final CatalogIndexRecord physical = registry.requireIndex("idx-link-race");
        final CyclicBarrier start = new CyclicBarrier(2);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            final Future<Boolean> linked = pool.submit(() -> {
                start.await();
                try {
                    registry.createMetaIndex(new CatalogMetaIndexRecord(
                            "meta-race", "inc-proposed", OWNER_ID, "Race", "", 0L, 1,
                            List.of(new CatalogMetaIndexMember(
                                    physical.indexId(), physical.incarnationId(), BigDecimal.ONE))));
                    return true;
                } catch (final ServerCatalogFormatException exception) {
                    return false;
                }
            });
            final Future<IndexDeletionResult> deleted = pool.submit(() -> {
                start.await();
                return runtime.service.deleteIndex("idx-link-race", runtime.context);
            });
            final boolean groupCreated = linked.get();
            final IndexDeletionResult deletion = deleted.get();
            final Path kernelRoot = temporaryDirectory.resolve("indexes").resolve("idx-link-race")
                    .resolve("kernel");
            if (groupCreated) {
                assertEquals(IndexDeletionStatus.FAILED, deletion.status());
                assertTrue(Files.exists(kernelRoot));
                assertTrue(registry.containsIndex("idx-link-race"));
                assertTrue(registry.containsMetaIndex("meta-race"));
            } else {
                assertEquals(IndexDeletionStatus.SUCCESS, deletion.status());
                assertFalse(Files.exists(kernelRoot));
                assertFalse(registry.containsMetaIndex("meta-race"));
            }
        }
    }

    @Test
    // The test deliberately races two bounded operations and closes its executor before returning.
    @SuppressWarnings("PMD.DoNotUseThreads")
    void concurrentGroupAndPhysicalCreateHaveOneNamespaceWinner() throws Exception {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        final CyclicBarrier start = new CyclicBarrier(2);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            final Future<Boolean> groupCreated = pool.submit(() -> {
                start.await();
                try {
                    registry.createMetaIndex(new CatalogMetaIndexRecord(
                            "idx-shared", "inc-proposed", OWNER_ID, "Shared", "", 0L, 1, List.of()));
                    return true;
                } catch (final ServerCatalogFormatException exception) {
                    return false;
                }
            });
            final Future<Boolean> physicalCreated = pool.submit(() -> {
                start.await();
                try {
                    runtime.service.createIndex(
                            descriptor("idx-shared", OWNER_ID, IndexProductProfile.STANDARD,
                                    IndexRetentionProfile.STANDARD, false), runtime.session);
                    return true;
                } catch (final IndexLifecycleException exception) {
                    return false;
                }
            });
            final boolean groupWinner = groupCreated.get();
            final boolean physicalWinner = physicalCreated.get();
            assertNotEquals(groupWinner, physicalWinner);
            assertEquals(groupWinner, registry.containsMetaIndex("idx-shared"));
            assertEquals(physicalWinner, registry.containsIndex("idx-shared"));
            assertEquals(physicalWinner,
                    Files.exists(temporaryDirectory.resolve("indexes").resolve("idx-shared").resolve("kernel")));
        }
    }

    @Test
    void unauthorizedWholeIndexDeletionIsNonDisclosingAndDoesNotMutate() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-delete-denied", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        final TestRuntime denied = runtime(IdentityPermission.INDEX_READ);
        final ArrayList<OperationalAuditEvent> operationalEvents = new ArrayList<>();
        final OperationalService operations = operations(runtime.service, operationalEvents);

        final OperationalResult result = operations.deleteIndex(
                denied.session,
                denied.context.identitySnapshot(),
                "idx-delete-denied");

        assertEquals(OperationalStatus.DENIED, result.status());
        assertEquals("hidden", result.targetId());
        assertTrue(new IndexCatalogRegistry(temporaryDirectory).containsIndex("idx-delete-denied"));
        assertTrue(new IndexLocalConfigStore(temporaryDirectory).exists("idx-delete-denied"));
        assertTrue(operationalEvents.stream().allMatch(event -> !temporaryDirectory.toString().contains(event.targetId())));
        assertTrue(operationalEvents.stream().anyMatch(event -> "hidden".equals(event.targetId())));
    }

    @Test
    void storageDestroyFailureLeavesIndexOfflineAndClosed() {
        final ArrayList<IndexAuditEvent> events = new ArrayList<>();
        final SubjectSession session = session(Set.of(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE));
        final IdentityRepositorySnapshot snapshot = identitySnapshot(Set.of(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE));
        final IndexLifecycleService service = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                events::add,
                IndexLifecycleServiceTest::materialize,
                root -> {
                    throw new IOException("destroy unavailable");
                },
                CLOCK);
        final IndexOperationContext context = new IndexOperationContext(
                session,
                snapshot,
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                NOW);
        service.createIndex(
                descriptor("idx-delete-storage-fail", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                session);
        service.openIndex("idx-delete-storage-fail", context);

        final IndexDeletionResult result = service.deleteIndex("idx-delete-storage-fail", context);

        assertEquals(IndexDeletionStatus.FAILED, result.status());
        assertEquals(IndexDeletionReason.TANKER_DESTROY_FAILED, result.reason());
        assertFalse(service.isOpen("idx-delete-storage-fail"));
        assertEquals(CatalogIndexState.OFFLINE, new IndexLocalConfigStore(temporaryDirectory)
                .load("idx-delete-storage-fail")
                .payload()
                .state());
        assertEquals(CatalogOfflineReason.DELETE_FAILED, new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-delete-storage-fail")
                .offlineReason());
    }

    @Test
    void wholeIndexDeletionPrecommitOperationalAuditFailurePreventsMutation() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-delete-audit-fail", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session);
        runtime.service.openIndex("idx-delete-audit-fail", runtime.context);
        final Path kernelRoot = temporaryDirectory.resolve("indexes").resolve("idx-delete-audit-fail").resolve("kernel");
        final OperationalService operations = operations(runtime.service, new DeleteFailingOperationalAuditSink());

        final OperationalResult result = operations.deleteIndex(
                runtime.session,
                runtime.context.identitySnapshot(),
                "idx-delete-audit-fail");

        assertEquals(OperationalStatus.FAILED, result.status());
        assertEquals(OperationalReason.AUDIT_UNAVAILABLE, result.reason());
        assertEquals("hidden", result.targetId());
        assertTrue(new IndexCatalogRegistry(temporaryDirectory).containsIndex("idx-delete-audit-fail"));
        assertTrue(new IndexLocalConfigStore(temporaryDirectory).exists("idx-delete-audit-fail"));
        assertTrue(Files.exists(kernelRoot));
        assertTrue(runtime.service.isOpen("idx-delete-audit-fail"));
        assertFalse(result.toString().contains(temporaryDirectory.toString()));
    }

    @Test
    void fsckSuccessClosesServingHandleAndRestoresOpenEligibility() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE, IdentityPermission.DIAGNOSTICS_READ);
        runtime.service.createIndex(
                descriptor("idx-fsck-pass", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session);
        runtime.service.openIndex("idx-fsck-pass", runtime.context);
        final ArrayList<OperationalAuditEvent> operationalEvents = new ArrayList<>();
        final OperationalService operations = operations(runtime.service, operationalEvents);

        final OperationalResult result = operations.fsck(runtime.session, "idx-fsck-pass");

        assertEquals(OperationalStatus.SUCCESS, result.status());
        assertEquals(OperationalReason.FSCK_PASSED, result.reason());
        assertFalse(runtime.service.isOpen("idx-fsck-pass"));
        assertEquals(CatalogIndexState.CLOSED, new IndexLocalConfigStore(temporaryDirectory)
                .load("idx-fsck-pass")
                .payload()
                .state());
        assertEquals(CatalogIndexState.CLOSED, new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-fsck-pass")
                .state());
        runtime.service.openIndex("idx-fsck-pass", runtime.context);
        assertTrue(runtime.service.isOpen("idx-fsck-pass"));
        assertTrue(runtime.events.stream().anyMatch(event -> event.operation() == IndexLifecycleOperation.FSCK
                && "FSCK_PASSED".equals(event.reasonCode())));
        assertTrue(operationalEvents.stream().anyMatch(event -> event.action() == OperationalAction.FSCK_REQUEST
                && event.reason() == OperationalReason.FSCK_PASSED));
        assertFalse(result.toString().contains(temporaryDirectory.toString()));
    }

    @Test
    void fsckFailureLeavesIndexOfflineBlockedAndNonServing() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE, IdentityPermission.DIAGNOSTICS_READ);
        runtime.service.createIndex(
                descriptor("idx-fsck-fail", null, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session);
        final ArrayList<OperationalAuditEvent> operationalEvents = new ArrayList<>();
        final OperationalService operations = operations(runtime.service, operationalEvents);

        final OperationalResult result = operations.fsck(runtime.session, "idx-fsck-fail");

        assertEquals(OperationalStatus.FAILED, result.status());
        assertEquals(OperationalReason.FSCK_FAILED, result.reason());
        assertFalse(runtime.service.isOpen("idx-fsck-fail"));
        assertEquals(CatalogIndexState.OFFLINE, new IndexLocalConfigStore(temporaryDirectory)
                .load("idx-fsck-fail")
                .payload()
                .state());
        assertEquals(CatalogOfflineReason.FSCK_FAILED, new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-fsck-fail")
                .offlineReason());
        assertThrows(IndexLifecycleException.class, () -> runtime.service.openIndex("idx-fsck-fail", runtime.context));
        assertTrue(runtime.events.stream().anyMatch(event -> event.operation() == IndexLifecycleOperation.FSCK
                && "FSCK_FAILED".equals(event.reasonCode())));
        assertTrue(operationalEvents.stream().anyMatch(event -> event.action() == OperationalAction.FSCK_REQUEST
                && event.reason() == OperationalReason.FSCK_FAILED));
        assertFalse(result.toString().contains(temporaryDirectory.toString()));
        assertFalse(result.toString().contains("CURRENT"));
        assertFalse(result.toString().contains(".gdb"));
    }

    @Test
    void operationalLivenessReadinessDiagnosticsAndFsckAreAuditedAndBounded() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE, IdentityPermission.DIAGNOSTICS_READ);
        runtime.service.createIndex(
                descriptor("idx-ops", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false),
                runtime.session);
        final ArrayList<OperationalAuditEvent> operationalEvents = new ArrayList<>();
        final OperationalService operations = operations(runtime.service, operationalEvents);

        final OperationalResult liveness = operations.liveness(runtime.session);
        final OperationalResult readiness = operations.readiness(runtime.session, true);
        final OperationalResult serverDiagnostics = operations.serverDiagnostics(runtime.session);
        final OperationalResult indexDiagnostics = operations.indexDiagnostics(runtime.session, "idx-ops");
        final OperationalResult fsck = operations.fsck(runtime.session, "idx-ops");
        final OperationalResult deniedDiagnostics = operations.indexDiagnostics(session(Set.of()), "idx-ops");

        assertEquals(OperationalStatus.SUCCESS, liveness.status());
        assertEquals(1, liveness.components().size());
        assertFalse(liveness.toString().contains("idx-ops"));
        assertEquals(OperationalStatus.SUCCESS, readiness.status());
        assertFalse(readiness.toString().contains(temporaryDirectory.toString()));
        assertEquals(OperationalStatus.SUCCESS, serverDiagnostics.status());
        assertTrue(serverDiagnostics.components().size() <= 16);
        assertEquals(OperationalStatus.SUCCESS, indexDiagnostics.status());
        assertEquals(OperationalStatus.SUCCESS, fsck.status());
        assertEquals(OperationalReason.FSCK_PASSED, fsck.reason());
        assertEquals(1, fsck.components().size());
        assertTrue(fsck.components().getFirst().count() > 0);
        assertEquals(OperationalStatus.DENIED, deniedDiagnostics.status());
        assertEquals("hidden", deniedDiagnostics.targetId());
        assertEquals(OperationalStatus.DENIED, operations.readiness(session(Set.of()), true).status());
        assertEquals("hidden", operations.fsck(session(Set.of()), "idx-ops").targetId());
        assertTrue(operationalEvents.stream().anyMatch(event -> event.action() == OperationalAction.LIVENESS_READ));
        assertTrue(operationalEvents.stream().anyMatch(event -> event.action() == OperationalAction.FSCK_REQUEST
                && event.reason() == OperationalReason.FSCK_PASSED));
        for (final OperationalAuditEvent event : operationalEvents) {
            assertFalse(event.toString().contains(temporaryDirectory.toString()));
            assertFalse(event.toString().contains("manifest"));
            assertFalse(event.toString().contains("barrel"));
        }
    }

    @Test
    void indexDiagnosticsRequiresPerIndexAuthorizationBeforeDisclosure() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor(
                        "idx-ops-hidden",
                        OWNER_ID,
                        restrictedSecurity(),
                        IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        final ArrayList<OperationalAuditEvent> operationalEvents = new ArrayList<>();
        final OperationalService operations = operations(runtime.service, operationalEvents);

        final OperationalResult result = operations.indexDiagnostics(
                session(Set.of(IdentityPermission.DIAGNOSTICS_READ)),
                "idx-ops-hidden");

        assertEquals(OperationalStatus.DENIED, result.status());
        assertEquals(OperationalReason.AUTHORIZATION_DENIED, result.reason());
        assertEquals("hidden", result.targetId());
        assertTrue(result.components().isEmpty());
        assertFalse(result.toString().contains("idx-ops-hidden"));
        assertFalse(result.toString().contains(OWNER_ID));
        assertFalse(result.toString().contains("SECRET"));
        assertFalse(result.toString().contains("INDEX_RUNTIME"));
        assertFalse(result.toString().contains("OPEN"));
        assertFalse(result.toString().contains(temporaryDirectory.toString()));
        assertTrue(operationalEvents.stream().anyMatch(event -> event.action() == OperationalAction.INDEX_DIAGNOSTICS_READ
                && event.status() == OperationalStatus.DENIED
                && "hidden".equals(event.targetId())));
        for (final OperationalAuditEvent event : operationalEvents) {
            assertFalse(event.toString().contains("idx-ops-hidden"));
            assertFalse(event.toString().contains(OWNER_ID));
            assertFalse(event.toString().contains("SECRET"));
            assertFalse(event.toString().contains(temporaryDirectory.toString()));
        }
    }

    @Test
    void fsckRequiresPerIndexAuthorizationBeforeDisclosureAndDoesNotMutateLifecycle() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor(
                        "idx-fsck-hidden",
                        OWNER_ID,
                        restrictedSecurity(),
                        IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.openIndex("idx-fsck-hidden", runtime.context);
        final ArrayList<OperationalAuditEvent> operationalEvents = new ArrayList<>();
        final OperationalService operations = operations(runtime.service, operationalEvents);

        final OperationalResult result = operations.fsck(
                session(Set.of(IdentityPermission.DIAGNOSTICS_READ)),
                "idx-fsck-hidden");

        assertEquals(OperationalStatus.DENIED, result.status());
        assertEquals(OperationalReason.AUTHORIZATION_DENIED, result.reason());
        assertEquals("hidden", result.targetId());
        assertTrue(result.components().isEmpty());
        assertEquals(CatalogIndexState.OPEN, new IndexLocalConfigStore(temporaryDirectory)
                .load("idx-fsck-hidden")
                .payload()
                .state());
        assertEquals(CatalogIndexState.OPEN, new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-fsck-hidden")
                .state());
        assertTrue(runtime.service.isOpen("idx-fsck-hidden"));
        assertFalse(runtime.events.stream().anyMatch(event -> event.operation() == IndexLifecycleOperation.FSCK));
        assertFalse(result.toString().contains("idx-fsck-hidden"));
        assertFalse(result.toString().contains(OWNER_ID));
        assertFalse(result.toString().contains("SECRET"));
        assertFalse(result.toString().contains("FSCK_FAILED"));
        assertFalse(result.toString().contains(temporaryDirectory.toString()));
        assertTrue(operationalEvents.stream().anyMatch(event -> event.action() == OperationalAction.FSCK_REQUEST
                && event.status() == OperationalStatus.DENIED
                && "hidden".equals(event.targetId())));
        for (final OperationalAuditEvent event : operationalEvents) {
            assertFalse(event.toString().contains("idx-fsck-hidden"));
            assertFalse(event.toString().contains(OWNER_ID));
            assertFalse(event.toString().contains("SECRET"));
            assertFalse(event.toString().contains(temporaryDirectory.toString()));
        }
    }

    @Test
    void readinessReportsAuditAndRuntimeProbeStateWithoutRawDetails() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE, IdentityPermission.DIAGNOSTICS_READ);
        runtime.service.createIndex(
                descriptor("idx-runtime-probe", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session);
        runtime.service.openIndex("idx-runtime-probe", runtime.context);
        final OperationalResult unavailableAudit = operations(runtime.service, OperationalAuditSink.noOp())
                .readiness(runtime.session, true);
        final IndexLifecycleService restarted = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                runtime.events::add,
                IndexLifecycleServiceTest::materialize,
                CLOCK);
        final OperationalResult runtimeMismatch = operations(restarted, new ArrayList<>()).readiness(runtime.session, true);

        assertEquals(OperationalReadinessState.DEGRADED,
                component(unavailableAudit, OperationalComponent.AUDIT).state());
        assertEquals(OperationalReason.AUDIT_UNAVAILABLE,
                component(unavailableAudit, OperationalComponent.AUDIT).reason());
        assertEquals(OperationalReadinessState.DEGRADED,
                component(runtimeMismatch, OperationalComponent.INDEX_RUNTIME).state());
        assertEquals(OperationalReason.RUNTIME_DEGRADED,
                component(runtimeMismatch, OperationalComponent.INDEX_RUNTIME).reason());
        assertFalse(unavailableAudit.toString().contains(temporaryDirectory.toString()));
        assertFalse(runtimeMismatch.toString().contains(temporaryDirectory.toString()));
    }

    @Test
    void lifecycleMutationsRequireIndexConfigLock() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-lock-life", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);

        try (IndexConfigLock heldLock = store.acquireLock("idx-lock-life")) {
            assertEquals(heldLock, heldLock);
            assertThrows(IndexLifecycleException.class, () -> runtime.service.closeIndex("idx-lock-life", runtime.context));
            assertThrows(IndexLifecycleException.class, () -> runtime.service.archiveIndex("idx-lock-life", runtime.context));
            assertThrows(IndexLifecycleException.class, () -> runtime.service.updateIndexPipelineConfig(
                    "idx-lock-life",
                    List.of(ref("plain-text-default")),
                    fields(),
                    runtime.context));
        }
    }

    @Test
    void indexConfigurePipelinePermissionAloneDoesNotUpdateIndexLocalPipelineConfig() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-pipe-auth", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        final TestRuntime unauthorized = runtime(IdentityPermission.INDEX_CONFIGURE_PIPELINE);

        assertThrows(IndexLifecycleException.class, () -> runtime.service.updateIndexPipelineConfig(
                "idx-pipe-auth",
                List.of(ref("plain-text-default")),
                fields(),
                unauthorized.context));
    }

    @Test
    void ownerReplacementRequiresEnabledTarget() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-owner", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false),
                runtime.session);

        assertEquals(NEXT_OWNER_ID, runtime.service.replaceOwner("idx-owner", NEXT_OWNER_ID, runtime.context, false)
                .payload().ownerSubjectId());
        assertThrows(IndexLifecycleException.class, () -> runtime.service.replaceOwner(
                "idx-owner",
                "sub-44444444-4444-4444-4444-444444444444",
                runtime.context,
                false));
        assertThrows(IndexLifecycleException.class, () -> runtime.service.replaceOwner(
                "idx-owner",
                "sub-44444444-4444-4444-4444-444444444444",
                runtime.context,
                true));
    }

    @Test
    void ownerAdministrationFacadeReplacesOwnerAcrossConfigAndCatalog() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-owner-facade", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        final IndexOwnerTransferResult result;
        try (IndexOwnerAdministrationService ownerAdministration = new IndexOwnerAdministrationService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                runtime.events::add,
                CLOCK)) {
            result = ownerAdministration.transferOwner(
                    "idx-owner-facade",
                    NEXT_OWNER_ID,
                    runtime.session,
                    runtime.context.identitySnapshot(),
                    false);
        }
        final CatalogIndexRecord catalogRecord = new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-owner-facade");

        assertEquals(NEXT_OWNER_ID, result.ownerSubjectId());
        assertEquals(NEXT_OWNER_ID, catalogRecord.ownerSubjectId());
    }

    @Test
    void ownerAdministrationFacadeUsesConfiguredOwnedIndexQuota() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-owner-facade-existing", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session);
        runtime.service.createIndex(
                descriptor("idx-owner-facade-transfer", SUBJECT_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session);
        try (IndexOwnerAdministrationService ownerAdministration = new IndexOwnerAdministrationService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                runtime.events::add,
                new EgothorIndexQuotaConfiguration(10, 1, 10),
                CLOCK)) {
            assertThrows(IndexLifecycleException.class, () -> ownerAdministration.transferOwner(
                    "idx-owner-facade-transfer",
                    OWNER_ID,
                    runtime.session,
                    runtime.context.identitySnapshot(),
                    false));
        }
        try (IndexOwnerAdministrationService ownerAdministration = new IndexOwnerAdministrationService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                runtime.events::add,
                new EgothorIndexQuotaConfiguration(10, 2, 10),
                CLOCK)) {
            final IndexOwnerTransferResult result = ownerAdministration.transferOwner(
                    "idx-owner-facade-transfer",
                    OWNER_ID,
                    runtime.session,
                    runtime.context.identitySnapshot(),
                    false);

            assertEquals(OWNER_ID, result.ownerSubjectId());
        }
    }

    @Test
    void securityAdministrationTransfersOwnerThroughT10FacadeAndAuditsSafely() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-t14-owner", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        final FileIdentityRepository identity = new FileIdentityRepository(temporaryDirectory);
        identity.initializeIfAbsent();
        identity.createRole(new IdentityRoleRecord(
                "role-admin",
                true,
                "Admin",
                null,
                List.of(IdentityPermission.SECURITY_ADMIN, IdentityPermission.INDEX_MANAGE)));
        identity.createSubject(subject(SUBJECT_ID));
        identity.createSubject(subject(OWNER_ID));
        identity.createSubject(subject(NEXT_OWNER_ID));
        final ArrayList<SecurityAdministrationAuditEvent> securityEvents = new ArrayList<>();
        try (IndexOwnerAdministrationService ownerAdministration = new IndexOwnerAdministrationService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                runtime.events::add,
                CLOCK)) {
            final SecurityAdministrationService securityAdministration = new SecurityAdministrationService(
                    identity,
                    new IndexCatalogRegistry(temporaryDirectory),
                    event -> {
                        securityEvents.add(event);
                        SecurityAdministrationAuditBridge.regulated(temporaryDirectory, CLOCK).record(event);
                    },
                    CLOCK,
                    ownerAdministration,
                    null,
                    null,
                    null,
                    new IndexSecurityMutationAccess(temporaryDirectory,
                            new IndexCatalogRegistry(temporaryDirectory)));
            final SecurityAdministrationResult denied = securityAdministration.transferIndexOwner(
                    session(Set.of()),
                    "idx-t14-owner",
                    NEXT_OWNER_ID);
            final SecurityAdministrationResult transferred = securityAdministration.transferIndexOwner(
                    session(Set.of(IdentityPermission.SECURITY_ADMIN, IdentityPermission.INDEX_MANAGE)),
                    "idx-t14-owner",
                    NEXT_OWNER_ID);

            assertEquals(SecurityAdministrationStatus.DENIED, denied.status());
            assertEquals(SecurityAdministrationReason.SECURITY_ADMIN_REQUIRED, denied.reason());
            assertEquals("hidden", securityEvents.getFirst().targetId());
            assertEquals(SecurityAdministrationStatus.SUCCESS, transferred.status());
            assertEquals(1, transferred.affectedCount());
            assertEquals(NEXT_OWNER_ID, new IndexCatalogRegistry(temporaryDirectory)
                    .requireIndex("idx-t14-owner")
                    .ownerSubjectId());
            assertEquals(NEXT_OWNER_ID, new IndexLocalConfigStore(temporaryDirectory)
                    .load("idx-t14-owner")
                    .payload()
                    .ownerSubjectId());
            assertTrue(securityEvents.stream().anyMatch(
                    event -> event.status() == SecurityAdministrationStatus.SUCCESS
                            && "idx-t14-owner".equals(event.targetId())));
            assertFalse(transferred.toString().contains(NEXT_OWNER_ID));
        }
    }

    @Test
    void keyedProfileFailsClosedOrCreatesExplicitOfflineGapOnlyWhenRequested() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN);

        assertThrows(IndexLifecycleException.class, () -> runtime.service.createIndex(
                descriptor("idx-keyed-fail", OWNER_ID, IndexProductProfile.REGULATED_KEYED,
                        IndexRetentionProfile.REGULATED_KEYED_NO_PLAINTEXT, false),
                runtime.session));

        final IndexLocalConfig offline = runtime.service.createIndex(
                descriptor("idx-keyed-offline", OWNER_ID, IndexProductProfile.REGULATED_KEYED,
                        IndexRetentionProfile.REGULATED_KEYED_NO_PLAINTEXT, true),
                runtime.session);
        assertEquals(CatalogIndexState.OFFLINE, offline.payload().state());
        assertEquals(CatalogOfflineReason.KERNEL_API_GAP, offline.payload().offlineReason());
    }

    @Test
    void ownerAssignmentPreservesProtectedDerivationOfflineBlocker() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        final IndexLocalConfig offline = runtime.service.createIndex(
                descriptor("idx-ownerless-keyed", null, IndexProductProfile.REGULATED_KEYED,
                        IndexRetentionProfile.REGULATED_KEYED_NO_PLAINTEXT, true),
                runtime.session);

        assertEquals(IndexCreateDescriptor.OWNER_UNASSIGNED, offline.payload().ownerSubjectId());
        assertEquals(CatalogIndexState.OFFLINE, offline.payload().state());
        assertEquals(CatalogOfflineReason.KERNEL_API_GAP, offline.payload().offlineReason());

        final IndexLocalConfig assigned = runtime.service.assignOwner("idx-ownerless-keyed", OWNER_ID, runtime.context);
        assertEquals(OWNER_ID, assigned.payload().ownerSubjectId());
        assertEquals(CatalogIndexState.OFFLINE, assigned.payload().state());
        assertEquals(CatalogOfflineReason.KERNEL_API_GAP, assigned.payload().offlineReason());
        assertThrows(IndexLifecycleException.class, () -> runtime.service.openIndex("idx-ownerless-keyed", runtime.context));
    }

    @Test
    void ownerAssignmentAndReplacementRequireEnabledTargetSubject() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-owner-target", null, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false),
                runtime.session);

        assertThrows(IndexLifecycleException.class, () -> runtime.service.assignOwner(
                "idx-owner-target",
                "sub-55555555-5555-5555-5555-555555555555",
                runtime.context));
        assertEquals(CatalogIndexState.OFFLINE, new IndexLocalConfigStore(temporaryDirectory)
                .load("idx-owner-target")
                .payload()
                .state());

        final TestRuntime disabledOwner = runtimeWithSnapshot(
                identitySnapshotWithDisabledOwner(Set.of(
                        IdentityPermission.INDEX_CREATE,
                        IdentityPermission.SECURITY_ADMIN,
                        IdentityPermission.INDEX_MANAGE)),
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        assertThrows(IndexLifecycleException.class, () -> disabledOwner.service.assignOwner(
                "idx-owner-target",
                NEXT_OWNER_ID,
                disabledOwner.context));
        assertEquals(IndexCreateDescriptor.OWNER_UNASSIGNED, new IndexLocalConfigStore(temporaryDirectory)
                .load("idx-owner-target")
                .payload()
                .ownerSubjectId());

        runtime.service.assignOwner("idx-owner-target", OWNER_ID, runtime.context);
        assertThrows(IndexLifecycleException.class, () -> runtime.service.replaceOwner(
                "idx-owner-target",
                "sub-55555555-5555-5555-5555-555555555555",
                runtime.context,
                false));
        assertThrows(IndexLifecycleException.class, () -> disabledOwner.service.replaceOwner(
                "idx-owner-target",
                NEXT_OWNER_ID,
                disabledOwner.context,
                false));
    }

    @Test
    void openReusesAlreadyOpenRuntimeHandleAndRejectsOtherNonClosedState() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-open-state", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);

        runtime.service.openIndex("idx-open-state", runtime.context);
        runtime.service.openIndex("idx-open-state", runtime.context);
        assertEquals(1, runtime.service.openHandleCount());
        assertTrue(runtime.events.stream().anyMatch(event -> "ALREADY_OPEN_REUSED".equals(event.reasonCode())));
        runtime.service.closeIndex("idx-open-state", runtime.context);
        runtime.service.openIndex("idx-open-state", runtime.context);
        runtime.service.archiveIndex("idx-open-state", runtime.context);
        assertThrows(IndexLifecycleException.class, () -> runtime.service.openIndex("idx-open-state", runtime.context));
    }

    @Test
    void idleCleanupUsesDefaultFiveMinuteTimeoutAndClosesOnlyIdleOpenHandles() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-idle-default", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.openIndex("idx-idle-default", runtime.context);

        final IndexRuntimeIdleCleanupResult early = runtime.service.cleanupIdleOpenIndexes(
                NOW.plus(IndexRuntimeIdlePolicy.DEFAULT_GLOBAL_HARD_TIMEOUT).minusMillis(1L));

        assertEquals(Duration.ofMinutes(5L), IndexRuntimeIdlePolicy.DEFAULT_GLOBAL_HARD_TIMEOUT);
        assertEquals(1, early.scannedOpenHandleCount());
        assertEquals(0, early.closedCount());
        assertTrue(runtime.service.isOpen("idx-idle-default"));
        final IndexRuntimeIdleCleanupResult due = runtime.service.cleanupIdleOpenIndexes(
                NOW.plus(IndexRuntimeIdlePolicy.DEFAULT_GLOBAL_HARD_TIMEOUT));
        assertEquals(1, due.closedCount());
        assertFalse(runtime.service.isOpen("idx-idle-default"));
        assertEquals(CatalogIndexState.CLOSED, new IndexLocalConfigStore(temporaryDirectory)
                .load("idx-idle-default")
                .payload()
                .state());
        assertEquals(CatalogIndexState.CLOSED, new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-idle-default")
                .state());
        assertTrue(new IndexCatalogRegistry(temporaryDirectory).containsIndex("idx-idle-default"));
        assertTrue(Files.exists(temporaryDirectory.resolve("indexes").resolve("idx-idle-default").resolve("kernel")));
        assertFalse(due.toString().contains(temporaryDirectory.toString()));
    }

    @Test
    void authorizedRuntimeUseRefreshesIdleTimestamp() {
        final MutableClock clock = new MutableClock(NOW);
        final TestRuntime runtime = runtime(clock, IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE, IdentityPermission.INDEX_READ);
        runtime.service.createIndex(
                descriptor("idx-idle-refresh", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.openIndex("idx-idle-refresh", runtime.context);

        clock.setInstant(NOW.plus(Duration.ofMinutes(4L)));
        try (IndexSearchLease lease = runtime.service.searchAccess().openSearch("idx-idle-refresh")) {
            assertNotNull(lease.kernel());
        }

        final IndexRuntimeIdleCleanupResult refreshed = runtime.service.cleanupIdleOpenIndexes(
                NOW.plus(Duration.ofMinutes(6L)));

        assertEquals(0, refreshed.closedCount());
        assertTrue(runtime.service.isOpen("idx-idle-refresh"));
        final IndexRuntimeIdleCleanupResult due = runtime.service.cleanupIdleOpenIndexes(
                NOW.plus(Duration.ofMinutes(9L)));
        assertEquals(1, due.closedCount());
        assertFalse(runtime.service.isOpen("idx-idle-refresh"));
    }

    @Test
    void deniedOperationDoesNotRefreshIdleTimestamp() {
        final MutableClock clock = new MutableClock(NOW);
        final TestRuntime runtime = runtime(clock, IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-idle-denied", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.openIndex("idx-idle-denied", runtime.context);
        final TestRuntime denied = runtime(clock, IdentityPermission.INDEX_READ);

        clock.setInstant(NOW.plus(Duration.ofMinutes(4L)));
        assertThrows(IndexLifecycleException.class, () -> denied.service.openIndex("idx-idle-denied", denied.context));
        final IndexRuntimeIdleCleanupResult result = runtime.service.cleanupIdleOpenIndexes(
                NOW.plus(IndexRuntimeIdlePolicy.DEFAULT_GLOBAL_HARD_TIMEOUT));

        assertEquals(1, result.closedCount());
        assertFalse(runtime.service.isOpen("idx-idle-denied"));
    }

    @Test
    void idleCleanupSkipsActiveOperationsAndThenClosesAfterLeaseRelease() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE, IdentityPermission.INDEX_READ);
        runtime.service.createIndex(
                descriptor("idx-idle-active", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.openIndex("idx-idle-active", runtime.context);

        try (IndexSearchLease lease = runtime.service.searchAccess().openSearch("idx-idle-active")) {
            assertNotNull(lease.kernel());
            final IndexRuntimeIdleCleanupResult active = runtime.service.cleanupIdleOpenIndexes(
                    NOW.plus(IndexRuntimeIdlePolicy.DEFAULT_GLOBAL_HARD_TIMEOUT));
            assertEquals(1, active.skippedActiveCount());
            assertTrue(runtime.service.isOpen("idx-idle-active"));
        }
        final IndexRuntimeIdleCleanupResult closed = runtime.service.cleanupIdleOpenIndexes(
                NOW.plus(IndexRuntimeIdlePolicy.DEFAULT_GLOBAL_HARD_TIMEOUT));

        assertEquals(1, closed.closedCount());
        assertFalse(runtime.service.isOpen("idx-idle-active"));
    }

    @Test
    void idleCleanupSkipsNonServingLifecycleState() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-idle-lifecycle", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.openIndex("idx-idle-lifecycle", runtime.context);
        forceStateWithCatalog("idx-idle-lifecycle", CatalogIndexState.OFFLINE, CatalogOfflineReason.FSCK_IN_PROGRESS);

        final IndexRuntimeIdleCleanupResult result = runtime.service.cleanupIdleOpenIndexes(
                NOW.plus(IndexRuntimeIdlePolicy.DEFAULT_GLOBAL_HARD_TIMEOUT));

        assertEquals(1, result.skippedLifecycleCount());
        assertTrue(runtime.service.isOpen("idx-idle-lifecycle"));
    }

    @Test
    void perIndexHardTimeoutCanOnlyReduceGlobalIdleTimeout() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-idle-policy", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        setIdleTimeout("idx-idle-policy", Duration.ofMinutes(1L).toMillis());
        runtime.service.openIndex("idx-idle-policy", runtime.context);

        final IndexRuntimeIdleCleanupResult result = runtime.service.cleanupIdleOpenIndexes(
                NOW.plus(Duration.ofMinutes(1L)));

        assertEquals(1, result.closedCount());
        assertThrows(IndexLifecycleException.class, () -> setIdleTimeout(
                "idx-idle-policy",
                IndexRuntimeIdlePolicy.DEFAULT_GLOBAL_HARD_TIMEOUT.toMillis() + 1L));
    }

    @Test
    void idleCleanupMaintenanceTaskInvokesExistingLifecycleHook() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-idle-task", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.openIndex("idx-idle-task", runtime.context);
        final IndexIdleOpenHandleCleanupTask task = new IndexIdleOpenHandleCleanupTask(
                runtime.service,
                Logger.getLogger("test.idleCleanupTask"));

        task.run(NOW.plus(IndexRuntimeIdlePolicy.DEFAULT_GLOBAL_HARD_TIMEOUT));

        final IndexRuntimeIdleCleanupResult result = task.lastResult();
        assertEquals(IndexIdleOpenHandleCleanupTask.DEFAULT_INTERVAL, task.interval());
        assertEquals(1, result.scannedOpenHandleCount());
        assertEquals(1, result.closedCount());
        assertFalse(runtime.service.isOpen("idx-idle-task"));
        assertTrue(new IndexCatalogRegistry(temporaryDirectory).containsIndex("idx-idle-task"));
        assertTrue(Files.exists(temporaryDirectory.resolve("indexes").resolve("idx-idle-task").resolve("kernel")));
        assertFalse(result.toString().contains(temporaryDirectory.toString()));
    }

    @Test
    void auditFailClosedPrecommitPreventsDurableMutation() {
        final SubjectSession session = session(Set.of(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE));
        final IndexLifecycleService createService = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                event -> {
                    throw new IndexLifecycleException("audit unavailable");
                },
                CLOCK);

        assertThrows(IndexLifecycleException.class, () -> createService.createIndex(
                descriptor("idx-audit-create-fail", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                session));
        assertFalse(new IndexLocalConfigStore(temporaryDirectory).exists("idx-audit-create-fail"));
        assertFalse(new IndexCatalogRegistry(temporaryDirectory).containsIndex("idx-audit-create-fail"));

        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-audit-open-fail", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session);
        final IndexLifecycleService failingOpen = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                event -> {
                    throw new IndexLifecycleException("audit unavailable");
                },
                CLOCK);

        assertThrows(IndexLifecycleException.class, () -> failingOpen.openIndex("idx-audit-open-fail", runtime.context));
        assertEquals(CatalogIndexState.CLOSED, new IndexLocalConfigStore(temporaryDirectory)
                .load("idx-audit-open-fail")
                .payload()
                .state());
    }

    @Test
    void validationFailureAndAuthorizationDenialAreAudited() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN);

        assertThrows(IndexLifecycleException.class, () -> runtime.service.createIndex(
                descriptor("idx-validation-audit", OWNER_ID, IndexProductProfile.REGULATED_KEYED,
                        IndexRetentionProfile.REGULATED_KEYED_NO_PLAINTEXT, false),
                runtime.session));
        assertTrue(runtime.events.stream()
                .anyMatch(event -> event.operation() == IndexLifecycleOperation.VALIDATION_FAILED));

        final TestRuntime creator = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        creator.service.createIndex(
                descriptor("idx-denial-audit", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                creator.session);
        final TestRuntime denied = runtime(IdentityPermission.INDEX_READ);

        assertThrows(IndexLifecycleException.class, () -> denied.service.openIndex("idx-denial-audit", denied.context));
        assertTrue(denied.events.stream().anyMatch(event -> "AUTHORIZATION_DENIED".equals(event.reasonCode())));
    }

    @Test
    void interruptedCreateWithConfigOnlyStateCanPublishCatalogOnRetry() {
        final IndexCreateDescriptor descriptor = descriptor(
                "idx-create-retry",
                OWNER_ID,
                IndexProductProfile.STANDARD,
                IndexRetentionProfile.STANDARD,
                false);
        final IndexLifecycleService service = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                IndexAuditSink.noOp(),
                CLOCK);
        final IndexLocalConfig prepared = service.validateCreateDescriptor(descriptor);
        new IndexLocalConfigStore(temporaryDirectory).create(prepared);

        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        final IndexLocalConfig recovered = runtime.service.createIndex(descriptor, runtime.session);

        assertEquals(CatalogIndexState.CLOSED, recovered.payload().state());
        assertEquals(recovered.payload().configFingerprint(), new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-create-retry")
                .configFingerprint());
    }

    @Test
    void interruptedPhysicalCreateCannotReplayOverNewGroupId() {
        final IndexCreateDescriptor descriptor = descriptor(
                "idx-orphan", OWNER_ID, IndexProductProfile.STANDARD,
                IndexRetentionProfile.STANDARD, false);
        final IndexLifecycleService preparer = new IndexLifecycleService(
                temporaryDirectory, new IndexAuthorizationService(), IndexAuditSink.noOp(), CLOCK);
        new IndexLocalConfigStore(temporaryDirectory).create(preparer.validateCreateDescriptor(descriptor));
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "idx-orphan", "inc-proposed", OWNER_ID, "Orphan guard", "", 0L, 1, List.of()));
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);

        assertThrows(IndexLifecycleException.class, () -> runtime.service.createIndex(descriptor, runtime.session));
        assertTrue(registry.containsMetaIndex("idx-orphan"));
        assertFalse(registry.containsIndex("idx-orphan"));
        assertTrue(new IndexLocalConfigStore(temporaryDirectory).exists("idx-orphan"));
        assertFalse(Files.exists(temporaryDirectory.resolve("indexes").resolve("idx-orphan").resolve("kernel")));
    }

    @Test
    void catalogConfigDriftIsReconciledFromIndexLocalConfigUnderMutationLock() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-reconcile", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        driftConfigAuditPolicy("idx-reconcile");

        final IndexLocalConfig opened = runtime.service.openIndex("idx-reconcile", runtime.context);

        assertEquals(CatalogIndexState.OPEN, opened.payload().state());
        assertEquals(opened.payload().configFingerprint(), new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-reconcile")
                .configFingerprint());
        assertTrue(runtime.events.stream().anyMatch(event -> "CATALOG_REPLAYED".equals(event.reasonCode())));
    }

    @Test
    void passiveGetAndListDoNotRepairCatalogDrift() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-passive-drift", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        final String originalCatalogFingerprint = catalogFingerprint("idx-passive-drift");
        driftConfigState("idx-passive-drift", CatalogIndexState.OPEN);
        final TestRuntime reader = runtime(IdentityPermission.INDEX_READ);

        assertThrows(IndexLifecycleException.class, () -> reader.service.getIndex("idx-passive-drift", reader.context));
        assertEquals(originalCatalogFingerprint, catalogFingerprint("idx-passive-drift"));
        assertThrows(IndexLifecycleException.class, () -> reader.service.listIndexes(reader.context));
        assertEquals(originalCatalogFingerprint, catalogFingerprint("idx-passive-drift"));
    }

    @Test
    void unauthorizedLifecycleAttemptsDoNotRepairCatalogDrift() {
        assertUnauthorizedAttemptDoesNotRepair("idx-deny-open-repair", CatalogIndexState.OPEN,
                (service, context) -> service.openIndex("idx-deny-open-repair", context));
        assertUnauthorizedAttemptDoesNotRepair("idx-deny-close-repair", CatalogIndexState.OPEN,
                (service, context) -> service.closeIndex("idx-deny-close-repair", context));
        assertUnauthorizedAttemptDoesNotRepair("idx-deny-archive-repair", CatalogIndexState.OPEN,
                (service, context) -> service.archiveIndex("idx-deny-archive-repair", context));
        assertUnauthorizedAttemptDoesNotRepair("idx-deny-restore-repair", CatalogIndexState.ARCHIVED,
                (service, context) -> service.restoreIndex("idx-deny-restore-repair", context));
        assertUnauthorizedAttemptDoesNotRepair("idx-deny-pipeline-repair", CatalogIndexState.OPEN,
                (service, context) -> service.updateIndexPipelineConfig(
                        "idx-deny-pipeline-repair",
                        List.of(ref("plain-text-default")),
                        fields(),
                        context));
    }

    @Test
    void auditFailClosedLifecycleAttemptsDoNotRepairCatalogDrift() {
        assertAuditFailureDoesNotRepair("idx-audit-open-repair", CatalogIndexState.OPEN,
                (service, context) -> service.openIndex("idx-audit-open-repair", context));
        assertAuditFailureDoesNotRepair("idx-audit-close-repair", CatalogIndexState.OPEN,
                (service, context) -> service.closeIndex("idx-audit-close-repair", context));
        assertAuditFailureDoesNotRepair("idx-audit-archive-repair", CatalogIndexState.OPEN,
                (service, context) -> service.archiveIndex("idx-audit-archive-repair", context));
        assertAuditFailureDoesNotRepair("idx-audit-restore-repair", CatalogIndexState.ARCHIVED,
                (service, context) -> service.restoreIndex("idx-audit-restore-repair", context));
        assertAuditFailureDoesNotRepair("idx-audit-pipeline-repair", CatalogIndexState.OPEN,
                (service, context) -> service.updateIndexPipelineConfig(
                        "idx-audit-pipeline-repair",
                        List.of(ref("plain-text-default")),
                        fields(),
                        context));
    }

    @Test
    void catalogAdvancedConfigStaleIsReplayedBeforeMutation() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-catalog-advanced", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session);
        final IndexCatalogRegistry catalogRegistry = new IndexCatalogRegistry(temporaryDirectory);
        final CatalogIndexRecord original = catalogRegistry.requireIndex("idx-catalog-advanced");
        catalogRegistry.upsert(catalogWithState(original, CatalogIndexState.OPEN, null, "sha256:" + "1".repeat(64)));

        final IndexLocalConfig opened = runtime.service.openIndex("idx-catalog-advanced", runtime.context);

        assertEquals(CatalogIndexState.OPEN, opened.payload().state());
        assertEquals(opened.payload().configFingerprint(), catalogFingerprint("idx-catalog-advanced"));
        assertEquals(original.incarnationId(), catalogRegistry.requireIndex("idx-catalog-advanced").incarnationId());
        assertTrue(runtime.events.stream().anyMatch(event -> "CATALOG_REPLAYED".equals(event.reasonCode())));
    }

    @Test
    void closeAuditPrecommitFailureLeavesRuntimeHandleOpenAndPersistentStateUnchanged() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-close-precommit", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        runtime.service.openIndex("idx-close-precommit", runtime.context);
        final IndexLifecycleService failing = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                event -> {
                    if (event.operation() == IndexLifecycleOperation.CLOSE
                            && "PRECOMMIT".equals(event.reasonCode())) {
                        throw new IndexLifecycleException("audit unavailable");
                    }
                },
                IndexLifecycleServiceTest::materialize,
                CLOCK);

        assertThrows(IndexLifecycleException.class, () -> failing.closeIndex("idx-close-precommit", runtime.context));

        assertEquals(CatalogIndexState.OPEN, new IndexLocalConfigStore(temporaryDirectory)
                .load("idx-close-precommit")
                .payload()
                .state());
    }

    @Test
    void archiveAuditPrecommitFailureLeavesRuntimeHandleOpenAndPersistentStateUnchanged() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-archive-precommit", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                runtime.session);
        runtime.service.openIndex("idx-archive-precommit", runtime.context);
        final IndexLifecycleService failing = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                event -> {
                    if (event.operation() == IndexLifecycleOperation.ARCHIVE
                            && "PRECOMMIT".equals(event.reasonCode())) {
                        throw new IndexLifecycleException("audit unavailable");
                    }
                },
                IndexLifecycleServiceTest::materialize,
                CLOCK);

        assertThrows(IndexLifecycleException.class, () -> failing.archiveIndex("idx-archive-precommit", runtime.context));

        assertEquals(CatalogIndexState.OPEN, new IndexLocalConfigStore(temporaryDirectory)
                .load("idx-archive-precommit")
                .payload()
                .state());
    }

    @Test
    void closeHandleFailureThroughServiceLeavesRuntimeAndPersistentStateOpen() {
        assertThrowingHandleFailureLeavesServiceStateOpen(
                "idx-close-handle-fail",
                IndexLifecycleOperation.CLOSE,
                "CLOSED",
                (service, context) -> service.closeIndex("idx-close-handle-fail", context));
    }

    @Test
    void archiveHandleFailureThroughServiceLeavesRuntimeAndPersistentStateOpen() {
        assertThrowingHandleFailureLeavesServiceStateOpen(
                "idx-archive-handle-fail",
                IndexLifecycleOperation.ARCHIVE,
                "ARCHIVED",
                (service, context) -> service.archiveIndex("idx-archive-handle-fail", context));
    }

    @Test
    void pipelineUpdateMaterializesThroughTemplateRefsAndRejectsMissingTemplate() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-pipe-update", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);

        final IndexLocalConfig updated = runtime.service.updateIndexPipelineConfig(
                "idx-pipe-update",
                List.of(ref("lowercase-text")),
                fields(),
                runtime.context);
        assertEquals("lowercase-text", updated.payload().pipelineSnapshots().get(0).sourceTemplateId());

        final IndexLifecycleService missingTemplateService = serviceWithMaterializer(reference -> {
            throw new IndexLifecycleException("Pipeline template is missing.");
        }, runtime.events);
        assertThrows(IndexLifecycleException.class, () -> missingTemplateService.updateIndexPipelineConfig(
                "idx-pipe-update",
                List.of(ref("missing-template")),
                fields(),
                runtime.context));
        final IndexLifecycleService disabledTemplateService = serviceWithMaterializer(reference -> {
            throw new IndexLifecycleException("Disabled pipeline template cannot be selected.");
        }, runtime.events);
        assertThrows(IndexLifecycleException.class, () -> disabledTemplateService.updateIndexPipelineConfig(
                "idx-pipe-update",
                List.of(ref("disabled-template")),
                fields(),
                runtime.context));
        final IndexLifecycleService deprecatedTemplateService = serviceWithMaterializer(reference -> {
            throw new IndexLifecycleException("Only ACTIVE pipeline templates can be selected for new use.");
        }, runtime.events);
        assertThrows(IndexLifecycleException.class, () -> deprecatedTemplateService.updateIndexPipelineConfig(
                "idx-pipe-update",
                List.of(ref("deprecated-template")),
                fields(),
                runtime.context));
    }

    @Test
    void pipelineUpdateChangingResidentCompatibilityIsRejected() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-pipe-compat", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);

        assertThrows(IndexLifecycleException.class, () -> runtime.service.updateIndexPipelineConfig(
                "idx-pipe-compat",
                List.of(ref("compat-changing-template")),
                List.of(new IndexFieldDescriptor(
                        "title",
                        0,
                        IndexFieldType.TEXT,
                        true,
                        false,
                        false,
                        false,
                        "pipe-1",
                        EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH))),
                runtime.context));
        assertEquals("plain-text-default", new IndexLocalConfigStore(temporaryDirectory)
                .load("idx-pipe-compat")
                .payload()
                .pipelineSnapshots()
                .get(0)
                .sourceTemplateId());
    }

    @Test
    void pipelineUpdateAuditFailClosedPreventsConfigChange() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-pipe-audit-fail", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        final IndexLifecycleService failing = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                event -> {
                    throw new IndexLifecycleException("audit unavailable");
                },
                IndexLifecycleServiceTest::materialize,
                CLOCK);

        assertThrows(IndexLifecycleException.class, () -> failing.updateIndexPipelineConfig(
                "idx-pipe-audit-fail",
                List.of(ref("lowercase-text")),
                fields(),
                runtime.context));
        assertEquals("plain-text-default", new IndexLocalConfigStore(temporaryDirectory)
                .load("idx-pipe-audit-fail")
                .payload()
                .pipelineSnapshots()
                .get(0)
                .sourceTemplateId());
    }

    @Test
    void postcommitAuditFailureIsVisibleAsWarning() {
        final ArrayList<IndexAuditEvent> events = new ArrayList<>();
        final IndexLifecycleService service = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                event -> {
                    events.add(event);
                    if ("CREATED".equals(event.reasonCode())) {
                        throw new IndexLifecycleException("postcommit audit unavailable");
                    }
                },
                IndexLifecycleServiceTest::materialize,
                CLOCK);
        final SubjectSession session = session(Set.of(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE));

        service.createIndex(
                descriptor("idx-postcommit-warning", OWNER_ID, IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD, false),
                session);

        assertEquals(1, service.auditWarnings().size());
        assertEquals("POSTCOMMIT_AUDIT_FAILED", service.auditWarnings().get(0).warningCode());
    }

    @Test
    void configCodecRejectsOutOfRangeIntegersBeforeCast() {
        final IndexLocalConfig config = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                IndexAuditSink.noOp(),
                CLOCK).validateCreateDescriptor(descriptor(
                        "idx-int-bounds",
                        OWNER_ID,
                        IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD,
                        false));
        final IndexLocalConfig stored = new IndexLocalConfigStore(temporaryDirectory).create(config);
        final String encoded = new IndexLocalConfigCodec().encode(stored);

        assertThrows(IndexLifecycleException.class, () -> new IndexLocalConfigCodec().decode(
                encoded.replace("\"fieldId\":0", "\"fieldId\":4294967296")));
        assertThrows(IndexLifecycleException.class, () -> new IndexLocalConfigCodec().decode(
                encoded.replace("\"sourceTemplateVersion\":1", "\"sourceTemplateVersion\":4294967296")));
        assertThrows(IndexLifecycleException.class, () -> new IndexLocalConfigCodec().decode(
                encoded.replace("\"outputBits\":128", "\"outputBits\":4294967296")));
    }

    @Test
    void indexConfigWriteLoopDrainsShortWritingChannel() throws IOException {
        final ByteBuffer buffer = ByteBuffer.wrap(new byte[] {1, 2, 3, 4, 5, 6, 7});
        final ShortWriteChannel channel = new ShortWriteChannel(2);

        IndexLocalConfigStore.writeFully(channel, buffer);

        assertEquals(7, channel.written());
        assertFalse(buffer.hasRemaining());
    }

    @Test
    void runtimeHandleRegistryPreservesOwnershipWhenCloseFails() {
        final IndexHandleRegistry registry = new IndexHandleRegistry();
        registry.register("idx-handle-fail", () -> {
            throw new IndexLifecycleException("close failed");
        }, NOW);

        assertThrows(IndexLifecycleException.class, () -> registry.closeAndRemove("idx-handle-fail"));
        assertTrue(registry.isOpen("idx-handle-fail"));
    }

    @Test
    void noPlaintextPrefixRequiresRiskAcceptanceAndLocalLexiconIsRejected() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN);
        final IndexCreateDescriptor noRisk = descriptorWithCapabilities(
                "idx-risk",
                OWNER_ID,
                IndexProductProfile.REGULATED,
                IndexRetentionProfile.REGULATED_NO_PLAINTEXT_TERMS_EXACT,
                false,
                false,
                EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.PREFIX_SEARCH));
        assertThrows(IndexLifecycleException.class, () -> runtime.service.createIndex(noRisk, runtime.session));

        final IndexCreateDescriptor localLexicon = descriptorWithCapabilities(
                "idx-lexicon",
                OWNER_ID,
                IndexProductProfile.STANDARD,
                IndexRetentionProfile.STANDARD,
                false,
                true,
                EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.LOCAL_LEXICON));
        assertThrows(IndexLifecycleException.class, () -> runtime.service.createIndex(localLexicon, runtime.session));
    }

    @Test
    void indexLocalConfigStoreValidatesChecksumVersionSequenceAndLock() {
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        final IndexLocalConfig config = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                IndexAuditSink.noOp(),
                CLOCK).validateCreateDescriptor(descriptor(
                        "idx-store",
                        OWNER_ID,
                        IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD,
                        false));

        final IndexLocalConfig stored = store.create(config);
        assertEquals(stored, store.load("idx-store"));
        assertThrows(IndexLifecycleException.class, () -> store.store(new IndexLocalConfig(
                "idx-store",
                7L,
                config.payload())));
        assertThrows(IndexLifecycleException.class, () -> new IndexLocalConfigCodec().decode(
                new IndexLocalConfigCodec().encode(config).replace("\"version\":1", "\"version\":99")));
        assertThrows(IndexLifecycleException.class, () -> new IndexLocalConfigCodec().decode(
                new IndexLocalConfigCodec().encode(config).replace("idx-store", "idx-other")));

        try (IndexConfigLock first = store.acquireLock("idx-store")) {
            assertThrows(IndexLifecycleException.class, () -> store.acquireLock("idx-store"));
            assertEquals(first, first);
        }
    }

    @Test
    void canonicalConfigFingerprintIsStableAndPayloadTamperingFailsVerification() {
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        final IndexLocalConfig config = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                IndexAuditSink.noOp(),
                CLOCK).validateCreateDescriptor(descriptor(
                        "idx-fingerprint",
                        OWNER_ID,
                        IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD,
                        false));
        final IndexLocalConfig stored = store.create(config);
        final IndexLocalConfig loaded = store.load("idx-fingerprint");
        final List<IndexFieldDescriptor> changedFields = List.of(new IndexFieldDescriptor(
                "body",
                0,
                IndexFieldType.TEXT,
                true,
                true,
                false,
                false,
                "pipe-1",
                EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH)));
        final IndexLocalConfig tampered = new IndexLocalConfig(
                stored.indexId(),
                stored.sequence(),
                new IndexLocalConfigPayload(
                        stored.payload().state(),
                        stored.payload().offlineReason(),
                        stored.payload().ownerSubjectId(),
                        stored.payload().productProfile(),
                        stored.payload().retentionProfile(),
                        stored.payload().dynamizationProfile(),
                        stored.payload().termHashBinding(),
                        stored.payload().kernelFeatures(),
                        stored.payload().auditPolicy(),
                        stored.payload().capabilities(),
                        stored.payload().pipelineSnapshots(),
                        changedFields,
                        stored.payload().createOffline(),
                        stored.payload().riskAccepted(),
                        stored.payload().idleOpenHandleHardTimeoutMillis(),
                        false,
                        stored.payload().configFingerprint()));

        assertEquals(stored.payload().configFingerprint(), loaded.payload().configFingerprint());
        assertThrows(IndexLifecycleException.class, () -> new IndexLocalConfigCodec().decode(
                new IndexLocalConfigCodec().encode(tampered)));
    }

    @Test
    void driftedTermHashBindingIsRejectedOnOpen() {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor("idx-term-drift", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                runtime.session);
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        final IndexLocalConfig active = store.load("idx-term-drift");
        final IndexLocalConfigPayload driftedPayload = new IndexLocalConfigPayload(
                active.payload().state(),
                active.payload().offlineReason(),
                active.payload().ownerSubjectId(),
                active.payload().productProfile(),
                active.payload().retentionProfile(),
                active.payload().dynamizationProfile(),
                new IndexTermHashBinding(
                        active.payload().termHashBinding().functionKind(),
                        "external-termhash",
                        active.payload().termHashBinding().functionVersion(),
                        active.payload().termHashBinding().configFingerprint(),
                        active.payload().termHashBinding().externalContextFingerprint(),
                        active.payload().termHashBinding().outputBits(),
                        active.payload().termHashBinding().compatibilityFingerprint()),
                active.payload().kernelFeatures(),
                active.payload().auditPolicy(),
                active.payload().capabilities(),
                active.payload().pipelineSnapshots(),
                active.payload().fields(),
                active.payload().createOffline(),
                active.payload().riskAccepted(),
                active.payload().idleOpenHandleHardTimeoutMillis(),
                false,
                IndexLocalConfigPayload.CONFIG_FINGERPRINT_PLACEHOLDER);
        final IndexLocalConfig drifted = store.store(new IndexLocalConfig(active.indexId(), active.sequence(), driftedPayload));
        final IndexCatalogRegistry catalogRegistry = new IndexCatalogRegistry(temporaryDirectory);
        catalogRegistry.upsert(catalogWithFingerprint(
                catalogRegistry.requireIndex("idx-term-drift"),
                drifted.payload().configFingerprint()));

        assertThrows(IndexLifecycleException.class, () -> runtime.service.openIndex("idx-term-drift", runtime.context));
    }

    @Test
    void t10AuditBridgeWritesThroughT8AuditLogPath() throws IOException {
        final IndexLifecycleService service = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                IndexLifecycleAuditBridge.regulated(temporaryDirectory, CLOCK),
                CLOCK);
        final SubjectSession session = session(Set.of(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE));
        service.createIndex(
                descriptor("idx-audit-bridge", OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                        false),
                session);

        final Path segment = temporaryDirectory.resolve("audit").resolve("segments").resolve("audit-000001.jsonl");
        final String content = Files.readString(segment, StandardCharsets.UTF_8);

        assertTrue(content.contains("\"eventType\":\"INDEX_LIFECYCLE\""));
        assertTrue(content.contains("\"action\":\"CREATE\""));
        assertFalse(content.contains(temporaryDirectory.toString()));
    }

    @Test
    void invalidIndexIdStorageEscapeAndDuplicateFieldAreRejected() {
        assertThrows(IndexLifecycleException.class, () -> descriptor(
                "bad",
                OWNER_ID,
                IndexProductProfile.STANDARD,
                IndexRetentionProfile.STANDARD,
                false));
        assertThrows(IndexLifecycleException.class, () -> IndexValidation.validateRelativeStoragePath(
                "../escape",
                temporaryDirectory));
        final IndexCreateDescriptor duplicate = new IndexCreateDescriptor(
                "idx-duplicate",
                "Duplicate",
                OWNER_ID,
                security(),
                IndexProductProfile.STANDARD,
                IndexRetentionProfile.STANDARD,
                IndexDynamizationProfile.STANDARD,
                EnumSet.of(IndexCapability.EXACT_SEARCH),
                List.of(snapshot("plain-text-default")),
                List.of(
                        new IndexFieldDescriptor("body", 0, IndexFieldType.TEXT, true, false, false, false,
                                "pipe-1", EnumSet.of(IndexCapability.EXACT_SEARCH)),
                        new IndexFieldDescriptor("body", 1, IndexFieldType.TEXT, true, false, false, false,
                                "pipe-1", EnumSet.of(IndexCapability.EXACT_SEARCH))),
                IndexAuditPolicy.lifecycleOnly(),
                false,
                false);
        assertThrows(IndexLifecycleException.class, () -> new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                IndexAuditSink.noOp(),
                CLOCK).validateCreateDescriptor(duplicate));
    }

    private TestRuntime runtime(final IdentityPermission... permissions) {
        return runtime(CLOCK, permissions);
    }

    private TestRuntime runtime(final Clock clock, final IdentityPermission... permissions) {
        final IdentityRepositorySnapshot snapshot = identitySnapshot(permissions);
        return runtimeWithSnapshot(clock, snapshot, permissions);
    }

    private TestRuntime runtimeWithSnapshot(
            final IdentityRepositorySnapshot snapshot,
            final IdentityPermission... permissions) {
        return runtimeWithSnapshot(CLOCK, snapshot, permissions);
    }

    private TestRuntime runtimeWithSnapshot(
            final Clock clock,
            final IdentityRepositorySnapshot snapshot,
            final IdentityPermission... permissions) {
        final SubjectSession session = session(Set.of(permissions));
        final ArrayList<IndexAuditEvent> events = new ArrayList<>();
        final IndexLifecycleService service = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                events::add,
                IndexLifecycleServiceTest::materialize,
                clock);
        final IndexOperationContext context = new IndexOperationContext(
                session,
                snapshot,
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                clock.instant());
        return new TestRuntime(service, session, context, events);
    }

    private IndexLifecycleService serviceWithMaterializer(
            final IndexPipelineSnapshotMaterializer materializer,
            final List<IndexAuditEvent> events) {
        return new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                events::add,
                materializer,
                CLOCK);
    }

    private OperationalService operations(
            final IndexLifecycleService lifecycleService,
            final List<OperationalAuditEvent> events) {
        return operations(lifecycleService, OperationalAuditSink.available(events::add));
    }

    private OperationalService operations(
            final IndexLifecycleService lifecycleService,
            final OperationalAuditSink auditSink) {
        final FileIdentityRepository identity = new FileIdentityRepository(temporaryDirectory);
        final IdentityRepositorySnapshot activeIdentity = identity.initializeIfAbsent();
        identity.store(identitySnapshotForRepository(
                activeIdentity.repositoryId(),
                activeIdentity.sequence(),
                Set.of(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE,
                IdentityPermission.DIAGNOSTICS_READ)));
        return new OperationalService(
                () -> new EgothorServerReadinessSnapshot(
                        true,
                        EgothorServerLifecycleState.RUNNING,
                        "ready"),
                new IndexCatalogRegistry(temporaryDirectory),
                identity,
                SecretProviderRegistry.defaults(name -> null),
                lifecycleService,
                auditSink,
                CLOCK);
    }

    private static OperationalComponentSummary component(
            final OperationalResult result,
            final OperationalComponent component) {
        for (final OperationalComponentSummary summary : result.components()) {
            if (summary.component() == component) {
                return summary;
            }
        }
        throw new AssertionError("Missing operational component " + component.name());
    }

    private void assertUnauthorizedAttemptDoesNotRepair(
            final String indexId,
            final CatalogIndexState driftState,
            final ServiceAttempt attempt) {
        final TestRuntime creator = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        creator.service.createIndex(
                descriptor(indexId, OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false),
                creator.session);
        final String originalCatalogFingerprint = catalogFingerprint(indexId);
        driftConfigState(indexId, driftState);
        final TestRuntime denied = runtime(IdentityPermission.INDEX_READ);

        assertThrows(IndexLifecycleException.class, () -> attempt.run(denied.service, denied.context));

        assertEquals(originalCatalogFingerprint, catalogFingerprint(indexId));
        assertTrue(denied.events.stream().anyMatch(event -> "AUTHORIZATION_DENIED".equals(event.reasonCode())));
    }

    private void assertAuditFailureDoesNotRepair(
            final String indexId,
            final CatalogIndexState driftState,
            final ServiceAttempt attempt) {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor(indexId, OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false),
                runtime.session);
        final String originalCatalogFingerprint = catalogFingerprint(indexId);
        driftConfigState(indexId, driftState);
        final IndexLifecycleService failing = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                event -> {
                    if (event.operation() == IndexLifecycleOperation.CONFIG_CHANGE
                            && "PRECOMMIT".equals(event.reasonCode())) {
                        throw new IndexLifecycleException("audit unavailable");
                    }
                },
                IndexLifecycleServiceTest::materialize,
                CLOCK);

        assertThrows(IndexLifecycleException.class, () -> attempt.run(failing, runtime.context));

        assertEquals(originalCatalogFingerprint, catalogFingerprint(indexId));
    }

    private void assertThrowingHandleFailureLeavesServiceStateOpen(
            final String indexId,
            final IndexLifecycleOperation operation,
            final String postcommitReason,
            final ServiceAttempt attempt) {
        final TestRuntime runtime = runtime(IdentityPermission.INDEX_CREATE, IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        runtime.service.createIndex(
                descriptor(indexId, OWNER_ID, IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD, false),
                runtime.session);
        runtime.service.openIndex(indexId, runtime.context);
        runtime.service.replaceRuntimeHandleForTest(indexId, () -> {
            throw new IndexLifecycleException("close failed");
        });

        final IndexLifecycleException exception = assertThrows(
                IndexLifecycleException.class,
                () -> attempt.run(runtime.service, runtime.context));

        assertEquals("close failed", exception.getMessage());
        assertEquals(CatalogIndexState.OPEN, new IndexLocalConfigStore(temporaryDirectory)
                .load(indexId)
                .payload()
                .state());
        assertEquals(CatalogIndexState.OPEN, new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex(indexId)
                .state());
        assertTrue(runtime.service.isOpen(indexId));
        assertFalse(runtime.events.stream().anyMatch(event -> event.operation() == operation
                && postcommitReason.equals(event.reasonCode())));
    }

    private IndexLocalConfig driftConfigState(final String indexId, final CatalogIndexState state) {
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        final IndexLocalConfig active = store.load(indexId);
        return store.store(new IndexLocalConfig(
                active.indexId(),
                active.sequence(),
                active.payload().withState(state, null)));
    }

    private IndexLocalConfig forceStateWithCatalog(
            final String indexId,
            final CatalogIndexState state,
            final CatalogOfflineReason offlineReason) {
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        final IndexLocalConfig active = store.load(indexId);
        final IndexLocalConfig stored = store.store(new IndexLocalConfig(
                active.indexId(),
                active.sequence(),
                active.payload().withState(state, offlineReason)));
        final IndexCatalogRegistry catalogRegistry = new IndexCatalogRegistry(temporaryDirectory);
        catalogRegistry.upsert(catalogWithState(
                catalogRegistry.requireIndex(indexId),
                state,
                offlineReason,
                stored.payload().configFingerprint()));
        return stored;
    }

    private IndexLocalConfig setIdleTimeout(final String indexId, final long timeoutMillis) {
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        final IndexLocalConfig active = store.load(indexId);
        final IndexLocalConfig stored = store.store(new IndexLocalConfig(
                active.indexId(),
                active.sequence(),
                active.payload().withIdleOpenHandleHardTimeoutMillis(timeoutMillis)));
        final IndexCatalogRegistry catalogRegistry = new IndexCatalogRegistry(temporaryDirectory);
        catalogRegistry.upsert(catalogWithFingerprint(
                catalogRegistry.requireIndex(indexId),
                stored.payload().configFingerprint()));
        return stored;
    }

    private IndexLocalConfig driftConfigAuditPolicy(final String indexId) {
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        final IndexLocalConfig active = store.load(indexId);
        final IndexLocalConfigPayload payload = active.payload();
        return store.store(new IndexLocalConfig(
                active.indexId(),
                active.sequence(),
                new IndexLocalConfigPayload(
                        payload.state(),
                        payload.offlineReason(),
                        payload.ownerSubjectId(),
                        payload.productProfile(),
                        payload.retentionProfile(),
                        payload.dynamizationProfile(),
                        payload.termHashBinding(),
                        payload.kernelFeatures(),
                        new IndexAuditPolicy(true, true, false, false, false, false),
                        payload.capabilities(),
                        payload.pipelineSnapshots(),
                        payload.fields(),
                        payload.createOffline(),
                        payload.riskAccepted(),
                        payload.idleOpenHandleHardTimeoutMillis(),
                        false,
                        IndexLocalConfigPayload.CONFIG_FINGERPRINT_PLACEHOLDER)));
    }

    private String catalogFingerprint(final String indexId) {
        return new IndexCatalogRegistry(temporaryDirectory).requireIndex(indexId).configFingerprint();
    }

    private static IndexCreateDescriptor descriptor(
            final String indexId,
            final String ownerSubjectId,
            final IndexProductProfile productProfile,
            final IndexRetentionProfile retentionProfile,
            final boolean createOffline) {
        return descriptor(indexId, ownerSubjectId, security(), productProfile, retentionProfile, createOffline);
    }

    private static IndexCreateDescriptor descriptor(
            final String indexId,
            final String ownerSubjectId,
            final CatalogSecurityDescriptor securityDescriptor,
            final IndexProductProfile productProfile,
            final IndexRetentionProfile retentionProfile,
            final boolean createOffline) {
        return descriptorWithCapabilities(
                indexId,
                ownerSubjectId,
                securityDescriptor,
                productProfile,
                retentionProfile,
                createOffline,
                true,
                EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH));
    }

    private static IndexCreateDescriptor descriptorWithCapabilities(
            final String indexId,
            final String ownerSubjectId,
            final IndexProductProfile productProfile,
            final IndexRetentionProfile retentionProfile,
            final boolean createOffline,
            final boolean riskAccepted,
            final Set<IndexCapability> capabilities) {
        return descriptorWithCapabilities(
                indexId,
                ownerSubjectId,
                security(),
                productProfile,
                retentionProfile,
                createOffline,
                riskAccepted,
                capabilities);
    }

    private static IndexCreateDescriptor descriptorWithCapabilities(
            final String indexId,
            final String ownerSubjectId,
            final CatalogSecurityDescriptor securityDescriptor,
            final IndexProductProfile productProfile,
            final IndexRetentionProfile retentionProfile,
            final boolean createOffline,
            final boolean riskAccepted,
            final Set<IndexCapability> capabilities) {
        return new IndexCreateDescriptor(
                indexId,
                "Test index",
                ownerSubjectId,
                securityDescriptor,
                productProfile,
                retentionProfile,
                IndexDynamizationProfile.STANDARD,
                capabilities,
                List.of(snapshot("plain-text-default")),
                fields(),
                IndexAuditPolicy.lifecycleOnly(),
                createOffline,
                riskAccepted);
    }

    private static List<IndexFieldDescriptor> fields() {
        return List.of(new IndexFieldDescriptor(
                "body",
                0,
                IndexFieldType.TEXT,
                true,
                false,
                false,
                false,
                "pipe-1",
                EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH)));
    }

    private static PipelineSnapshotDescriptor snapshot(final String sourceTemplateId) {
        final PipelineDescriptor descriptor = PipelineDescriptor.create(
                "Plain text",
                "plain-text",
                List.of(),
                List.of(),
                List.of(),
                "und",
                "NONE",
                "NONE",
                "",
                "",
                "",
                Map.of());
        return new PipelineSnapshotDescriptor(
                descriptor,
                descriptor.fingerprint(),
                new PipelineSnapshotOrigin(
                        sourceTemplateId,
                        1,
                        descriptor.fingerprint(),
                        descriptor.fingerprint(),
                        NOW,
                        false));
    }

    private static PipelineTemplateRef ref(final String sourceTemplateId) {
        final PipelineSnapshotDescriptor snapshot = snapshot(sourceTemplateId);
        return new PipelineTemplateRef(
                snapshot.origin().sourceTemplateId(),
                snapshot.origin().sourceTemplateVersion(),
                snapshot.origin().sourceTemplateFingerprint());
    }

    private static PipelineSnapshotDescriptor materialize(final PipelineTemplateRef reference) {
        return snapshot(reference.pipelineId());
    }

    private static CatalogSecurityDescriptor security() {
        return new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor("PUBLIC", 1, List.of()),
                new CatalogIntegrityDescriptor("REVIEWED", 1, false, List.of()),
                new CatalogConflictDescriptor("none", "none"),
                new IndexAuthorizationDescriptor(
                        List.of(),
                        org.egothor.server.internal.authorization.ExistenceHidingMode.REVEAL_DENIAL,
                        AcceptedAuthenticationPolicy.unrestricted(),
                        ConfidentialityPolicy.disabled(),
                        IntegrityPolicy.disabled(),
                        ConflictPolicy.disabled()));
    }

    private static CatalogSecurityDescriptor protectedSecurity() {
        return new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor("PUBLIC", 1, List.of()),
                new CatalogIntegrityDescriptor("REVIEWED", 1, false, List.of()),
                new CatalogConflictDescriptor("industry", "Alfa"),
                new IndexAuthorizationDescriptor(
                        List.of(),
                        org.egothor.server.internal.authorization.ExistenceHidingMode.REVEAL_DENIAL,
                        AcceptedAuthenticationPolicy.unrestricted(),
                        ConfidentialityPolicy.disabled(),
                        IntegrityPolicy.disabled(),
                        new ConflictPolicy(true, "industry", "Alfa")));
    }

    private static CatalogSecurityDescriptor restrictedSecurity() {
        return new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor("SECRET", 4, List.of()),
                new CatalogIntegrityDescriptor("REVIEWED", 1, false, List.of()),
                new CatalogConflictDescriptor("none", "none"),
                new IndexAuthorizationDescriptor(
                        List.of(),
                        org.egothor.server.internal.authorization.ExistenceHidingMode.HIDE_AS_NOT_FOUND,
                        AcceptedAuthenticationPolicy.unrestricted(),
                        new ConfidentialityPolicy(
                                true,
                                ConfidentialityReadRule.NO_READ_UP,
                                ConfidentialityWriteRule.NO_WRITE_DOWN,
                                CompartmentRule.REQUIRE_ALL,
                                "SECRET",
                                4,
                                List.of()),
                        IntegrityPolicy.disabled(),
                        ConflictPolicy.disabled()));
    }

    private static CatalogIndexRecord catalogWithFingerprint(
            final CatalogIndexRecord active,
            final String configFingerprint) {
        return new CatalogIndexRecord(
                active.indexId(),
                active.displayName(),
                active.relativeStoragePath(),
                active.ownerSubjectId(),
                active.state(),
                active.offlineReason(),
                configFingerprint,
                active.security(),
                active.termHashDerivation(),
                active.profileRefs(),
                active.pipelineRefs());
    }

    private static CatalogIndexRecord catalogWithState(
            final CatalogIndexRecord active,
            final CatalogIndexState state,
            final CatalogOfflineReason offlineReason,
            final String configFingerprint) {
        return new CatalogIndexRecord(
                active.indexId(),
                active.displayName(),
                active.relativeStoragePath(),
                active.ownerSubjectId(),
                state,
                offlineReason,
                configFingerprint,
                active.security(),
                active.termHashDerivation(),
                active.profileRefs(),
                active.pipelineRefs());
    }

    private static SubjectSession session(final Set<IdentityPermission> permissions) {
        return new SubjectSession(
                "ses-11111111-1111-1111-1111-111111111111",
                SUBJECT_ID,
                "domain-default",
                AuthenticationMethod.LOCAL_PASSWORD_MFA,
                "local-provider",
                NOW,
                null,
                "PUBLIC",
                1,
                List.of(),
                "REVIEWED",
                1,
                List.of("role-admin"),
                List.of(),
                permissions);
    }

    private static IdentityRepositorySnapshot identitySnapshot(final IdentityPermission... permissions) {
        return identitySnapshot(Set.of(permissions));
    }

    private static IdentityRepositorySnapshot identitySnapshot(final Set<IdentityPermission> permissions) {
        return identitySnapshotForRepository(
                "idr-11111111-1111-1111-1111-111111111111",
                0L,
                permissions);
    }

    private static IdentityRepositorySnapshot identitySnapshotForRepository(
            final String repositoryId,
            final long sequence,
            final Set<IdentityPermission> permissions) {
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-admin",
                true,
                "Admin",
                null,
                permissions.stream().sorted().toList());
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                List.of(subject(SUBJECT_ID), subject(OWNER_ID), subject(NEXT_OWNER_ID)),
                List.of(),
                List.of(role),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    private static IdentityRepositorySnapshot identitySnapshotWithDisabledOwner(
            final Set<IdentityPermission> permissions) {
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-admin",
                true,
                "Admin",
                null,
                permissions.stream().sorted().toList());
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111",
                0L,
                List.of(subject(SUBJECT_ID), subject(OWNER_ID), disabledSubject(NEXT_OWNER_ID)),
                List.of(),
                List.of(role),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    private static IdentitySubjectRecord subject(final String subjectId) {
        return subject(subjectId, true);
    }

    private static IdentitySubjectRecord disabledSubject(final String subjectId) {
        return subject(subjectId, false);
    }

    private static IdentitySubjectRecord subject(final String subjectId, final boolean enabled) {
        return new IdentitySubjectRecord(
                subjectId,
                enabled,
                "Subject",
                null,
                "domain-default",
                "PUBLIC",
                1,
                List.of(),
                "REVIEWED",
                1,
                List.of("role-admin"),
                List.of(),
                List.of(),
                Map.of());
    }

    private record TestRuntime(
            IndexLifecycleService service,
            SubjectSession session,
            IndexOperationContext context,
            List<IndexAuditEvent> events) {
    }

    private static final class DeleteFailingOperationalAuditSink implements OperationalAuditSink {

        @Override
        public void record(final OperationalAuditEvent event) {
            if (event.action() == OperationalAction.INDEX_DELETE) {
                throw new IndexLifecycleException("operational audit unavailable");
            }
        }

        @Override
        public OperationalComponentSummary readinessComponent() {
            return new OperationalComponentSummary(
                    OperationalComponent.AUDIT,
                    OperationalReadinessState.READY,
                    OperationalReason.OK,
                    1);
        }
    }

    @FunctionalInterface
    private interface ServiceAttempt {
        void run(IndexLifecycleService service, IndexOperationContext context);
    }

    private static final class ShortWriteChannel implements WritableByteChannel {

        private final int maximumBytesPerWrite;
        private int written;
        private boolean open;

        ShortWriteChannel(final int maximumBytesPerWrite) {
            this.maximumBytesPerWrite = maximumBytesPerWrite;
            this.open = true;
        }

        @Override
        public int write(final ByteBuffer source) {
            final int bytes = Math.min(maximumBytesPerWrite, source.remaining());
            for (int index = 0; index < bytes; index++) {
                source.get();
            }
            written += bytes;
            return bytes;
        }

        @Override
        public boolean isOpen() {
            return open;
        }

        @Override
        public void close() {
            open = false;
        }

        int written() {
            return written;
        }
    }

    private static final class MutableClock extends Clock {

        private Instant instant;

        MutableClock(final Instant instant) {
            this.instant = instant;
        }

        void setInstant(final Instant nextInstant) {
            instant = nextInstant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(final ZoneId zone) {
            return Clock.fixed(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
