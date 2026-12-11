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

package org.egothor.server.internal.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogProfileRefs;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.CatalogTermHashDerivationRef;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.metaindex.MetaIndexAdministrationService;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationOperation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class MetaIndexAdministrationTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String MANAGER = "sub-11111111-1111-1111-1111-111111111111";
    private static final HttpRequestIdentity REQUEST = new HttpRequestIdentity("req-meta", "corr-meta");

    @TempDir
    private Path directory;

    @Test
    void rejectsPhysicalOperationsOnGroupIds() throws IOException {
        HttpTransportServiceTest.runMetaIndexPhysicalOperationProbe(directory.resolve("transport"));
        assertFalse(Files.exists(directory.resolve("transport/concrete-http/indexes/meta-transport")));
    }

    @Test
    void managesMembershipWithoutGrantingIndexAccess() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(physical("idx-a"));
        final Fixture manager = fixture(registry,
                Set.of(IdentityPermission.META_INDEX_MANAGE, IdentityPermission.INDEX_MANAGE), event -> { });
        final HttpTransportResponse created = manager.request(
                MetaIndexAdministrationHttpFacade.Operation.CREATE, null,
                "{\"id\":\"meta-a\",\"name\":\"Group A\",\"prefetchPages\":4}");
        assertEquals(201, created.statusCode());
        final String incarnation = (String) HttpTransportJson.parseObject(body(created)).get("incarnationId");
        final HttpTransportResponse added = manager.request(
                MetaIndexAdministrationHttpFacade.Operation.ADD_MEMBER, "meta-a",
                "{\"revision\":0,\"incarnationId\":\"" + incarnation
                        + "\",\"physicalIndexId\":\"idx-a\",\"weight\":\"2.5\"}");
        assertEquals(200, added.statusCode());
        assertTrue(body(added).contains("\"weight\":\"2.5\""));
        assertFalse(manager.session.identityPermissions().contains(IdentityPermission.INDEX_READ));
        assertEquals(1, registry.initializeAndListIndexes().size());
        final HttpTransportResponse unconfirmed = manager.request(
                MetaIndexAdministrationHttpFacade.Operation.DELETE, "meta-a",
                "{\"revision\":1,\"incarnationId\":\"" + incarnation + "\"}");
        assertEquals(404, unconfirmed.statusCode());
        assertEquals(1, registry.listMetaIndexes().size());
        final HttpTransportResponse deleted = manager.request(
                MetaIndexAdministrationHttpFacade.Operation.DELETE, "meta-a",
                "{\"revision\":1,\"incarnationId\":\"" + incarnation
                        + "\",\"confirmDefinitionOnly\":true}");
        assertEquals(204, deleted.statusCode());
        assertEquals(1, registry.initializeAndListIndexes().size());
    }

    @Test
    void adminInventoryRequiresManagementPermission() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(physical("idx-a"));
        final Fixture withoutGroupGrant = fixture(registry,
                Set.of(IdentityPermission.INDEX_MANAGE), event -> { });
        final Fixture withoutPhysicalGrant = fixture(registry,
                Set.of(IdentityPermission.META_INDEX_MANAGE), event -> { });
        final Fixture both = fixture(registry,
                Set.of(IdentityPermission.META_INDEX_MANAGE, IdentityPermission.INDEX_MANAGE), event -> { });
        assertEquals(404, withoutGroupGrant.request(
                MetaIndexAdministrationHttpFacade.Operation.INVENTORY, null, null).statusCode());
        assertEquals("{\"indexes\":[]}", body(withoutPhysicalGrant.request(
                MetaIndexAdministrationHttpFacade.Operation.INVENTORY, null, null)));
        assertTrue(body(both.request(MetaIndexAdministrationHttpFacade.Operation.INVENTORY, null, null))
                .contains("idx-a"));
    }

    @Test
    void auditFailureDoesNotPublishMutation() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(physical("idx-a"));
        final ArrayList<SecurityAdministrationAuditEvent> events = new ArrayList<>();
        final Fixture creating = fixture(registry,
                Set.of(IdentityPermission.META_INDEX_MANAGE, IdentityPermission.INDEX_MANAGE), events::add);
        final HttpTransportResponse created = creating.request(
                MetaIndexAdministrationHttpFacade.Operation.CREATE, null,
                "{\"id\":\"meta-a\",\"name\":\"Group A\"}");
        final String incarnation = (String) HttpTransportJson.parseObject(body(created)).get("incarnationId");
        final Fixture failing = fixture(registry,
                Set.of(IdentityPermission.META_INDEX_MANAGE, IdentityPermission.INDEX_MANAGE), event -> {
                    if (event.operation() == SecurityAdministrationOperation.ADD_META_INDEX_MEMBER) {
                        throw new IllegalStateException("audit unavailable");
                    }
                });
        assertThrows(IllegalStateException.class, () -> failing.request(
                MetaIndexAdministrationHttpFacade.Operation.ADD_MEMBER, "meta-a",
                "{\"revision\":0,\"incarnationId\":\"" + incarnation
                        + "\",\"physicalIndexId\":\"idx-a\",\"weight\":\"1\"}"));
        assertTrue(registry.requireMetaIndex("meta-a").members().isEmpty());
        assertEquals(1, events.size());
    }

    @Test
    void hiddenAndUnknownGroupIdsShareOneResponse() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final Fixture owner = fixture(registry, Set.of(IdentityPermission.META_INDEX_MANAGE), event -> { });
        owner.request(MetaIndexAdministrationHttpFacade.Operation.CREATE, null,
                "{\"id\":\"meta-a\",\"name\":\"Group A\"}");
        final Fixture outsider = fixture(registry, Set.of(IdentityPermission.META_INDEX_MANAGE),
                "sub-22222222-2222-2222-2222-222222222222", event -> { });
        final HttpTransportResponse hidden = outsider.request(
                MetaIndexAdministrationHttpFacade.Operation.GET, "meta-a", null);
        final HttpTransportResponse unknown = outsider.request(
                MetaIndexAdministrationHttpFacade.Operation.GET, "meta-b", null);
        assertEquals(404, hidden.statusCode());
        assertEquals(hidden.statusCode(), unknown.statusCode());
        assertEquals(body(hidden), body(unknown));
    }

    private Fixture fixture(
            final IndexCatalogRegistry registry,
            final Set<IdentityPermission> permissions,
            final org.egothor.server.internal.security.SecurityAdministrationAuditSink sink) {
        return fixture(registry, permissions, MANAGER, sink);
    }

    private Fixture fixture(
            final IndexCatalogRegistry registry,
            final Set<IdentityPermission> permissions,
            final String subjectId,
            final org.egothor.server.internal.security.SecurityAdministrationAuditSink sink) {
        final SubjectSession session = new SubjectSession(
                "session-manager", subjectId, "default", AuthenticationMethod.API_KEY, "api-key-provider",
                NOW, NOW.plusSeconds(3600), "PUBLIC", 0, List.of(), "ORDINARY", 0,
                List.of("role-manager"), List.of(), permissions);
        final IdentitySubjectRecord subject = new IdentitySubjectRecord(
                subjectId, true, "Manager", null, "default", "PUBLIC", 0, List.of(),
                "ORDINARY", 0, List.of("role-manager"), List.of(), List.of(), Map.of());
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-manager", true, "Manager", null, List.copyOf(permissions));
        final IdentityRepositorySnapshot snapshot = new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111", 0L, List.of(subject), List.of(), List.of(role),
                List.of(), List.of(), List.of(), List.of());
        final MetaIndexAdministrationService service = new MetaIndexAdministrationService(
                registry, new IndexAuthorizationService(), new SearchConflictAuthority(2),
                (binding, at) -> true, sink, CLOCK);
        return new Fixture(session, snapshot, new MetaIndexAdministrationHttpFacade(service, CLOCK));
    }

    private static CatalogIndexRecord physical(final String id) {
        return new CatalogIndexRecord(
                id, "Physical " + id, "indexes/" + id, "sub-other",
                CatalogIndexState.CLOSED, null, "sha256:" + "0".repeat(64),
                new CatalogSecurityDescriptor(
                        new CatalogConfidentialityDescriptor("PUBLIC", 0, List.of()),
                        new CatalogIntegrityDescriptor("ORDINARY", 0, false, List.of()),
                        new CatalogConflictDescriptor("none", "none"),
                        IndexAuthorizationDescriptor.denyByDefault()),
                new CatalogTermHashDerivationRef("termhash-v1", "DEFAULT_UNKEYED", 1, "INDEX", null, true),
                new CatalogProfileRefs("AUDIT_DISABLED", "STANDARD", "DEFAULT"), List.of());
    }

    private static String body(final HttpTransportResponse response) {
        return new String(response.body(), StandardCharsets.UTF_8);
    }

    private record Fixture(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            MetaIndexAdministrationHttpFacade facade) {

        HttpTransportResponse request(
                final MetaIndexAdministrationHttpFacade.Operation operation,
                final String groupId,
                final String body) {
            return facade.execute(session, snapshot, REQUEST, operation, groupId, body);
        }
    }
}
