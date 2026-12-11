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

package org.egothor.server.internal.security;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AclPrincipalKind;
import org.egothor.server.internal.authorization.AuthorizationLevelRecord;
import org.egothor.server.internal.authorization.AuthorizationLevelRegistry;
import org.egothor.server.internal.authorization.CompartmentRule;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConfidentialityReadRule;
import org.egothor.server.internal.authorization.ConfidentialityWriteRule;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.IndexAclPermission;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.PhysicalIndexExecutionContext;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.authorization.IntegrityReadRule;
import org.egothor.server.internal.authorization.IntegrityWriteRule;
import org.egothor.server.internal.audit.BoundedAuditReadService;
import org.egothor.server.internal.audit.SecurityAdministrationAuditBridge;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogKeyReferenceRecord;
import org.egothor.server.internal.catalog.CatalogProfileRefs;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.CatalogTermHashDerivationRef;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.DocumentServerDomainPermissionPolicyRecord;
import org.egothor.server.internal.identity.DocumentServerPermissionGrantRecord;
import org.egothor.server.internal.identity.DocumentServerPermissionPrincipalKind;
import org.egothor.server.internal.identity.ExternalEnrollmentAdministrationResult;
import org.egothor.server.internal.identity.ExternalEnrollmentDecision;
import org.egothor.server.internal.identity.ExternalEnrollmentMatchMode;
import org.egothor.server.internal.identity.ExternalEnrollmentPolicyAdministrationRequest;
import org.egothor.server.internal.identity.ExternalEnrollmentPolicyMode;
import org.egothor.server.internal.identity.ExternalIdentityBindingAdministrationRequest;
import org.egothor.server.internal.identity.FileIdentityRepository;
import org.egothor.server.internal.identity.IdentityGroupRecord;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.PendingExternalEnrollmentRecord;
import org.egothor.server.internal.identity.PendingExternalEnrollmentState;
import org.egothor.server.internal.identity.SessionAssurancePolicyRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.identity.TrustedProxyAuthenticationTestSupport;
import org.egothor.server.internal.secrets.KeyAvailability;
import org.egothor.server.internal.secrets.KeyAvailabilityStatus;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.MonitoredKeyImportService;
import org.egothor.server.internal.secrets.SecretLifecycleDiagnostic;
import org.egothor.server.internal.secrets.SecretLifecycleStatus;
import org.egothor.server.internal.secrets.SecretLifecycleResult;
import org.egothor.server.internal.secrets.SecretProvider;
import org.egothor.server.internal.secrets.SecretProviderRegistry;
import org.egothor.server.internal.secrets.TestInMemorySecretProvider;
import org.egothor.server.internal.secrets.WipeableSecret;
import org.egothor.server.internal.secrets.ZeroEchoSecretProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Deterministic tests for the internal T14 security-administration substrate.
 */
final class SecurityAdministrationServiceTest {

    private static final String ADMIN_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String USER_ID = "sub-22222222-2222-2222-2222-222222222222";
    private static final String OWNER_ID = "sub-33333333-3333-3333-3333-333333333333";
    private static final String INDEX_ID = "idx-finance";
    private static final Instant NOW = Instant.parse("2026-06-06T10:15:30Z");

    @TempDir
    private Path temporaryDirectory;

    @Test
    void securityAdminAuthorizationIsRequiredBeforeIndexDisclosure() {
        final TestFixture fixture = fixture();

        final SecurityAdministrationResult result = fixture.service.grantIndexAcl(
                fixture.userSession,
                "missing-index",
                AclPrincipalKind.SUBJECT,
                USER_ID,
                IndexAclPermission.INDEX_SEARCH);

        assertEquals(SecurityAdministrationStatus.DENIED, result.status());
        assertEquals(SecurityAdministrationReason.SECURITY_ADMIN_REQUIRED, result.reason());
        assertTrue(fixture.catalog.requireIndex(INDEX_ID).security().authorization().aclEntries().isEmpty());
        assertEquals("hidden", fixture.auditEvents.get(0).targetId());
    }

    @Test
    void roleAssignmentAndRevocationPersistThroughIdentityRepository() {
        final TestFixture fixture = fixture();

        final SecurityAdministrationResult assign = fixture.service.assignRole(
                fixture.adminSession,
                USER_ID,
                "audit-role");
        final SecurityAdministrationResult revoke = fixture.service.revokeRole(
                fixture.adminSession,
                USER_ID,
                "audit-role");
        final IdentitySubjectRecord stored = fixture.identity.load().subject(USER_ID);

        assertEquals(SecurityAdministrationStatus.SUCCESS, assign.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, revoke.status());
        assertFalse(stored.roleIds().contains("audit-role"));
        assertEquals(4, fixture.auditEvents.size());
    }

    @Test
    void subjectMetadataMutationsPreserveRecoveryContact() {
        final TestFixture fixture = fixture();
        final IdentitySubjectRecord user = fixture.identity.load().subject(USER_ID);
        final String contact = "reader@example.test";
        final IdentitySubjectRecord withContact = new IdentitySubjectRecord(
                user.subjectId(),
                user.enabled(),
                user.displayName(),
                user.description(),
                user.securityDomainId(),
                user.maxClearanceLabel(),
                user.maxClearanceRank(),
                user.compartments(),
                user.integrityLabel(),
                user.integrityRank(),
                user.roleIds(),
                user.groupIds(),
                user.principalAliases(),
                contact,
                user.extensionAttributes());

        fixture.identity.updateSubject(withContact);
        final SecurityAdministrationResult update = fixture.service.updateIdentitySecurityLevels(
                fixture.adminSession, USER_ID, "INTERNAL", 1, List.of("ALPHA"), "APPROVED", 1);
        final IdentitySubjectRecord afterSecurityUpdate = fixture.identity.load().subject(USER_ID);

        fixture.identity.updateSubject(withContact);
        final SecurityAdministrationResult assignRole = fixture.service.assignRole(
                fixture.adminSession, USER_ID, "audit-role");
        final SecurityAdministrationResult revokeRole = fixture.service.revokeRole(
                fixture.adminSession, USER_ID, "audit-role");
        final IdentitySubjectRecord afterRoleRevocation = fixture.identity.load().subject(USER_ID);

        fixture.identity.updateSubject(withContact);
        final SecurityAdministrationResult createGroup = fixture.service.createGroup(
                fixture.adminSession, new IdentityGroupRecord("group-contact", true, "Contact group", null, Map.of()));
        final SecurityAdministrationResult addGroup = fixture.service.addSubjectToGroup(
                fixture.adminSession, USER_ID, "group-contact");
        final SecurityAdministrationResult removeGroup = fixture.service.removeSubjectFromGroup(
                fixture.adminSession, USER_ID, "group-contact");
        final IdentitySubjectRecord afterGroupRemoval = fixture.identity.load().subject(USER_ID);

        assertAll(
                () -> assertEquals(SecurityAdministrationStatus.SUCCESS, update.status()),
                () -> assertEquals(SecurityAdministrationStatus.SUCCESS, assignRole.status()),
                () -> assertEquals(SecurityAdministrationStatus.SUCCESS, revokeRole.status()),
                () -> assertEquals(SecurityAdministrationStatus.SUCCESS, createGroup.status()),
                () -> assertEquals(SecurityAdministrationStatus.SUCCESS, addGroup.status()),
                () -> assertEquals(SecurityAdministrationStatus.SUCCESS, removeGroup.status()),
                () -> assertEquals("INTERNAL", afterSecurityUpdate.maxClearanceLabel()),
                () -> assertEquals(1, afterSecurityUpdate.maxClearanceRank()),
                () -> assertEquals(List.of("ALPHA"), afterSecurityUpdate.compartments()),
                () -> assertEquals("APPROVED", afterSecurityUpdate.integrityLabel()),
                () -> assertEquals(1, afterSecurityUpdate.integrityRank()),
                () -> assertFalse(afterRoleRevocation.roleIds().contains("audit-role")),
                () -> assertFalse(afterGroupRemoval.groupIds().contains("group-contact")),
                () -> assertEquals(contact, afterSecurityUpdate.contactValue()),
                () -> assertEquals(contact, afterRoleRevocation.contactValue()),
                () -> assertEquals(contact, afterGroupRemoval.contactValue()));
    }

    @Test
    void subjectRoleAndPermissionAdministrationPersistAndFailClosed() {
        final TestFixture fixture = fixture();
        final String createdSubjectId = "sub-44444444-4444-4444-4444-444444444444";
        final String createdRoleId = "ops-role";
        final IdentitySubjectRecord newSubject = subject(createdSubjectId, "Created", List.of("user-role"));
        final IdentityRoleRecord newRole = role(createdRoleId, List.of(IdentityPermission.INDEX_MANAGE));

        final SecurityAdministrationResult unauthorized = fixture.service.createSubject(
                fixture.userSession,
                subject("sub-55555555-5555-5555-5555-555555555555", "Hidden", List.of("user-role")));
        final SecurityAdministrationResult createdSubject =
                fixture.service.createSubject(fixture.adminSession, newSubject);
        final SecurityAdministrationResult duplicateSubject =
                fixture.service.createSubject(fixture.adminSession, newSubject);
        final SecurityAdministrationResult disabledSubject =
                fixture.service.disableSubject(fixture.adminSession, createdSubjectId);
        final SecurityAdministrationResult missingSubject =
                fixture.service.disableSubject(fixture.adminSession, "sub-66666666-6666-6666-6666-666666666666");
        final SecurityAdministrationResult createdRole = fixture.service.createRole(fixture.adminSession, newRole);
        final SecurityAdministrationResult duplicateRole = fixture.service.createRole(fixture.adminSession, newRole);
        final SecurityAdministrationResult permissions = fixture.service.updateRolePermissions(
                fixture.adminSession,
                createdRoleId,
                List.of(IdentityPermission.AUDIT_READ, IdentityPermission.INDEX_READ));
        final SecurityAdministrationResult invalidPermissions = fixture.service.updateRolePermissions(
                fixture.adminSession,
                createdRoleId,
                List.of());
        final SecurityAdministrationResult disabledRole =
                fixture.service.disableRole(fixture.adminSession, createdRoleId);
        final SecurityAdministrationResult missingRole = fixture.service.updateRolePermissions(
                fixture.adminSession,
                "missing-role",
                List.of(IdentityPermission.AUDIT_READ));
        final SecurityAdministrationResult assignDisabledRole = fixture.service.assignRole(
                fixture.adminSession,
                USER_ID,
                createdRoleId);
        final SecurityAdministrationResult assignDisabledSubject = fixture.service.assignRole(
                fixture.adminSession,
                createdSubjectId,
                "audit-role");
        final IdentityRepositorySnapshot stored = fixture.identity.load();

        assertEquals(SecurityAdministrationStatus.DENIED, unauthorized.status());
        assertEquals(SecurityAdministrationReason.SECURITY_ADMIN_REQUIRED, unauthorized.reason());
        assertEquals("hidden", fixture.auditEvents.get(0).targetId());
        assertEquals(SecurityAdministrationStatus.SUCCESS, createdSubject.status());
        assertEquals(SecurityAdministrationStatus.FAILED, duplicateSubject.status());
        assertEquals(SecurityAdministrationReason.STORE_REJECTED, duplicateSubject.reason());
        assertEquals(SecurityAdministrationStatus.SUCCESS, disabledSubject.status());
        assertFalse(stored.subject(createdSubjectId).enabled());
        assertEquals(SecurityAdministrationStatus.FAILED, missingSubject.status());
        assertEquals(SecurityAdministrationReason.STORE_REJECTED, missingSubject.reason());
        assertEquals(SecurityAdministrationStatus.SUCCESS, createdRole.status());
        assertEquals(SecurityAdministrationStatus.FAILED, duplicateRole.status());
        assertEquals(SecurityAdministrationReason.STORE_REJECTED, duplicateRole.reason());
        assertEquals(SecurityAdministrationStatus.SUCCESS, permissions.status());
        assertEquals(
                List.of(IdentityPermission.AUDIT_READ, IdentityPermission.INDEX_READ),
                storedRole(stored, createdRoleId).permissions());
        assertEquals(SecurityAdministrationStatus.FAILED, invalidPermissions.status());
        assertEquals(SecurityAdministrationReason.STORE_REJECTED, invalidPermissions.reason());
        assertEquals(SecurityAdministrationStatus.SUCCESS, disabledRole.status());
        assertFalse(storedRole(stored, createdRoleId).enabled());
        assertEquals(SecurityAdministrationStatus.REJECTED, missingRole.status());
        assertEquals(SecurityAdministrationReason.ROLE_UNAVAILABLE, missingRole.reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, assignDisabledRole.status());
        assertEquals(SecurityAdministrationReason.ROLE_UNAVAILABLE, assignDisabledRole.reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, assignDisabledSubject.status());
        assertEquals(SecurityAdministrationReason.SUBJECT_UNAVAILABLE, assignDisabledSubject.reason());
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.CREATE_SUBJECT
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.CREATE_SUBJECT
                        && event.status() == SecurityAdministrationStatus.DENIED));
    }

    @Test
    void groupAdministrationAndSafeInventoriesPersistAndDenyBeforeDisclosure() {
        final TestFixture fixture = fixture();
        final IdentityGroupRecord group = new IdentityGroupRecord(
                "group-alpha",
                true,
                "Group Alpha",
                "Safe group",
                Map.of());

        final SecurityAdministrationIdentityInventoryResult unauthorizedSubjects =
                fixture.service.listSubjects(fixture.userSession);
        final SecurityAdministrationResult created = fixture.service.createGroup(fixture.adminSession, group);
        final SecurityAdministrationResult duplicate = fixture.service.createGroup(fixture.adminSession, group);
        final SecurityAdministrationResult added = fixture.service.addSubjectToGroup(
                fixture.adminSession,
                USER_ID,
                "group-alpha");
        final SecurityAdministrationIdentityInventoryResult subjects =
                fixture.service.listSubjects(fixture.adminSession);
        final SecurityAdministrationIdentityInventoryResult groups =
                fixture.service.listGroups(fixture.adminSession);
        final SecurityAdministrationIdentityInventoryResult roles =
                fixture.service.listRoles(fixture.adminSession);
        final SecurityAdministrationIdentityInventoryResult permissions =
                fixture.service.listPermissionCatalog(fixture.adminSession);
        final IdentityRepositorySnapshot storedAfterAdd = fixture.identity.load();
        final SecurityAdministrationResult removed = fixture.service.removeSubjectFromGroup(
                fixture.adminSession,
                USER_ID,
                "group-alpha");
        final SecurityAdministrationResult disabled = fixture.service.disableGroup(
                fixture.adminSession,
                "group-alpha");
        final SecurityAdministrationResult addDisabled = fixture.service.addSubjectToGroup(
                fixture.adminSession,
                USER_ID,
                "group-alpha");

        assertEquals(SecurityAdministrationStatus.DENIED, unauthorizedSubjects.result().status());
        assertTrue(unauthorizedSubjects.subjects().isEmpty());
        assertEquals("hidden", fixture.auditEvents.get(0).targetId());
        assertEquals(SecurityAdministrationStatus.SUCCESS, created.status());
        assertEquals(SecurityAdministrationStatus.FAILED, duplicate.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, added.status());
        assertTrue(storedAfterAdd.subject(USER_ID).groupIds().contains("group-alpha"));
        assertTrue(subjects.subjects().stream().anyMatch(subject -> USER_ID.equals(subject.subjectId())
                && subject.groupIds().contains("group-alpha")));
        assertTrue(groups.groups().stream().anyMatch(summary -> "group-alpha".equals(summary.groupId())
                && summary.memberSubjectIds().contains(USER_ID)));
        assertTrue(roles.roles().stream().anyMatch(role -> "admin-role".equals(role.roleId())
                && role.permissions().contains(IdentityPermission.SECURITY_ADMIN)));
        assertTrue(permissions.permissions().contains(IdentityPermission.SECURITY_ADMIN.name()));
        assertFalse(subjects.toString().contains("Local subject"));
        assertFalse(groups.toString().contains("Safe group"));
        assertEquals(SecurityAdministrationStatus.SUCCESS, removed.status());
        assertFalse(fixture.identity.load().subject(USER_ID).groupIds().contains("group-alpha"));
        assertEquals(SecurityAdministrationStatus.SUCCESS, disabled.status());
        assertEquals(SecurityAdministrationStatus.REJECTED, addDisabled.status());
        assertEquals(SecurityAdministrationReason.GROUP_UNAVAILABLE, addDisabled.reason());
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.ADD_SUBJECT_TO_GROUP
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.LIST_PERMISSIONS
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
    }

    @Test
    void documentServerPermissionPolicyAdministrationRequiresSecurityAdminAndPersistsSafely() {
        final TestFixture fixture = fixture();
        final List<DocumentServerPermissionGrantRecord> grants = List.of(
                new DocumentServerPermissionGrantRecord(
                        DocumentServerPermissionPrincipalKind.SUBJECT,
                        USER_ID,
                        List.of(IdentityPermission.DOCUMENT_READ_CURRENT),
                        true),
                new DocumentServerPermissionGrantRecord(
                        DocumentServerPermissionPrincipalKind.ROLE,
                        "user-role",
                        List.of(IdentityPermission.DOCUMENT_READ_METADATA),
                        true));

        final SecurityAdministrationDocumentServerPermissionPolicyResult denied =
                fixture.service.updateDocumentServerPermissionPolicy(
                        fixture.userSession,
                        "domain-a",
                        true,
                        grants);
        final SecurityAdministrationDocumentServerPermissionPolicyResult updated =
                fixture.service.updateDocumentServerPermissionPolicy(
                        fixture.adminSession,
                        "domain-a",
                        true,
                        grants);
        final SecurityAdministrationDocumentServerPermissionPolicyResult read =
                fixture.service.readDocumentServerPermissionPolicy(fixture.adminSession, "domain-a");
        final DocumentServerDomainPermissionPolicyRecord stored =
                fixture.identity.load().documentServerDomainPermissionPolicy("domain-a");

        assertEquals(SecurityAdministrationStatus.DENIED, denied.result().status());
        assertNull(denied.policy());
        assertEquals("hidden", fixture.auditEvents.get(0).targetId());
        assertEquals(SecurityAdministrationStatus.SUCCESS, updated.result().status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, read.result().status());
        assertEquals("domain-a", stored.domainId());
        assertEquals(1L, stored.generation());
        assertTrue(stored.policyFingerprint().startsWith("sha256:"));
        assertEquals(2, read.policy().grants().size());
        assertFalse(fixture.auditEvents.toString().contains("raw token"));
        assertFalse(fixture.auditEvents.toString().contains("private key"));
    }

    @Test
    void documentServerPermissionPolicyRejectsDisabledPrincipalAndInvalidDomain() {
        final TestFixture fixture = fixture();
        final String disabledSubjectId = "sub-44444444-4444-4444-4444-444444444444";
        fixture.identity.createSubject(new IdentitySubjectRecord(
                disabledSubjectId,
                false,
                "Disabled",
                null,
                "default",
                "PUBLIC",
                1,
                List.of(),
                "LOW",
                1,
                List.of("user-role"),
                List.of(),
                List.of(),
                Map.of()));

        final SecurityAdministrationDocumentServerPermissionPolicyResult disabledSubject =
                fixture.service.updateDocumentServerPermissionPolicy(
                        fixture.adminSession,
                        "domain-a",
                        true,
                        List.of(new DocumentServerPermissionGrantRecord(
                                DocumentServerPermissionPrincipalKind.SUBJECT,
                                disabledSubjectId,
                                List.of(IdentityPermission.DOCUMENT_READ_CURRENT),
                                true)));
        final SecurityAdministrationDocumentServerPermissionPolicyResult invalidDomain =
                fixture.service.updateDocumentServerPermissionPolicy(
                        fixture.adminSession,
                        "../bad",
                        true,
                        List.of(new DocumentServerPermissionGrantRecord(
                                DocumentServerPermissionPrincipalKind.SUBJECT,
                                USER_ID,
                                List.of(IdentityPermission.DOCUMENT_READ_CURRENT),
                                true)));
        final SecurityAdministrationDocumentServerPermissionPolicyResult missing =
                fixture.service.readDocumentServerPermissionPolicy(fixture.adminSession, "domain-missing");

        assertEquals(SecurityAdministrationStatus.REJECTED, disabledSubject.result().status());
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_PERMISSION_POLICY_INVALID,
                disabledSubject.result().reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, invalidDomain.result().status());
        assertEquals(SecurityAdministrationStatus.REJECTED, missing.result().status());
        assertNull(fixture.identity.load().documentServerDomainPermissionPolicy("domain-a"));
    }

    @Test
    void aclGrantAndRevokePersistThroughCatalog() {
        final TestFixture fixture = fixture();
        fixture.service.createGroup(fixture.adminSession, new IdentityGroupRecord(
                "group-acl",
                true,
                "Group ACL",
                null,
                Map.of()));

        final SecurityAdministrationResult grant = fixture.service.grantIndexAcl(
                fixture.adminSession,
                INDEX_ID,
                AclPrincipalKind.SUBJECT,
                USER_ID,
                IndexAclPermission.INDEX_SEARCH);
        final SecurityAdministrationResult groupGrant = fixture.service.grantIndexAcl(
                fixture.adminSession,
                INDEX_ID,
                AclPrincipalKind.GROUP,
                "group-acl",
                IndexAclPermission.INDEX_READ_METADATA);
        final SecurityAdministrationResult roleGrant = fixture.service.grantIndexAcl(
                fixture.adminSession,
                INDEX_ID,
                AclPrincipalKind.ROLE,
                "audit-role",
                IndexAclPermission.INDEX_READ_DOCUMENT);
        final CatalogIndexRecord storedAfterGrant = fixture.catalog.requireIndex(INDEX_ID);
        final SecurityAdministrationIndexSecurityInventoryResult inventoryAfterGrant =
                fixture.service.listIndexSecurity(fixture.adminSession);
        final SecurityAdministrationResult revoke = fixture.service.revokeIndexAcl(
                fixture.adminSession,
                INDEX_ID,
                AclPrincipalKind.SUBJECT,
                USER_ID,
                IndexAclPermission.INDEX_SEARCH);
        final SecurityAdministrationResult groupRevoke = fixture.service.revokeIndexAcl(
                fixture.adminSession,
                INDEX_ID,
                AclPrincipalKind.GROUP,
                "group-acl",
                IndexAclPermission.INDEX_READ_METADATA);
        final SecurityAdministrationResult roleRevoke = fixture.service.revokeIndexAcl(
                fixture.adminSession,
                INDEX_ID,
                AclPrincipalKind.ROLE,
                "audit-role",
                IndexAclPermission.INDEX_READ_DOCUMENT);
        final CatalogIndexRecord stored = fixture.catalog.requireIndex(INDEX_ID);

        assertEquals(SecurityAdministrationStatus.SUCCESS, grant.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, groupGrant.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, roleGrant.status());
        assertTrue(aclEntryExists(
                storedAfterGrant,
                AclPrincipalKind.SUBJECT,
                USER_ID,
                IndexAclPermission.INDEX_SEARCH));
        assertTrue(aclEntryExists(
                storedAfterGrant,
                AclPrincipalKind.GROUP,
                "group-acl",
                IndexAclPermission.INDEX_READ_METADATA));
        assertTrue(aclEntryExists(
                storedAfterGrant,
                AclPrincipalKind.ROLE,
                "audit-role",
                IndexAclPermission.INDEX_READ_DOCUMENT));
        assertTrue(inventoryAfterGrant.indexes().getFirst().aclEntries().stream().anyMatch(
                entry -> "GROUP".equals(entry.principalKind())
                        && "group-acl".equals(entry.principalId())
                        && entry.permissions().contains(IndexAclPermission.INDEX_READ_METADATA.name())));
        assertTrue(inventoryAfterGrant.indexes().getFirst().aclEntries().stream().anyMatch(
                entry -> "ROLE".equals(entry.principalKind())
                        && "audit-role".equals(entry.principalId())
                        && entry.permissions().contains(IndexAclPermission.INDEX_READ_DOCUMENT.name())));
        assertEquals(SecurityAdministrationStatus.SUCCESS, revoke.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, groupRevoke.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, roleRevoke.status());
        assertTrue(stored.security().authorization().aclEntries().isEmpty());
        assertEquals(ADMIN_ID, stored.ownerSubjectId());
        assertFalse(inventoryAfterGrant.toString().contains(temporaryDirectory.toString()));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.GRANT_INDEX_ACL
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.REVOKE_INDEX_ACL
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
    }

    @Test
    void indexSecurityInventoryListsSafeMetadataAndDeniesBeforeDisclosure() {
        final TestFixture fixture = fixture();
        fixture.service.grantIndexAcl(
                fixture.adminSession,
                INDEX_ID,
                AclPrincipalKind.SUBJECT,
                USER_ID,
                IndexAclPermission.INDEX_SEARCH);

        final SecurityAdministrationIndexSecurityInventoryResult denied =
                fixture.service.listIndexSecurity(fixture.userSession);
        final SecurityAdministrationIndexSecurityInventoryResult inventory =
                fixture.service.listIndexSecurity(fixture.adminSession);
        final SecurityAdministrationIndexSecuritySummary summary = inventory.indexes().getFirst();

        assertEquals(SecurityAdministrationStatus.DENIED, denied.result().status());
        assertTrue(denied.indexes().isEmpty());
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.LIST_INDEX_SECURITY
                        && event.status() == SecurityAdministrationStatus.DENIED
                        && "hidden".equals(event.targetId())));
        assertEquals(SecurityAdministrationStatus.SUCCESS, inventory.result().status());
        assertEquals(INDEX_ID, summary.indexId());
        assertEquals(ADMIN_ID, summary.ownerSubjectId());
        assertTrue(summary.aclEntries().stream().anyMatch(entry -> USER_ID.equals(entry.principalId())
                && entry.permissions().contains(IndexAclPermission.INDEX_SEARCH.name())));
        assertEquals("PUBLIC", summary.confidentiality().classificationLevel());
        assertEquals("UNVERIFIED", summary.integrity().integrityLevel());
        assertFalse(inventory.toString().contains("indexes/" + INDEX_ID));
        assertFalse(inventory.toString().contains(temporaryDirectory.toString()));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.LIST_INDEX_SECURITY
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
    }

    @Test
    void ownerTransferRequiresConfiguredT10OwnerFacade() {
        final TestFixture fixture = fixture();

        final SecurityAdministrationResult transfer = fixture.service.transferIndexOwner(
                fixture.adminSession,
                INDEX_ID,
                OWNER_ID);

        assertEquals(SecurityAdministrationStatus.UNSUPPORTED, transfer.status());
        assertEquals(SecurityAdministrationReason.OWNER_TRANSFER_STORE_UNSUPPORTED, transfer.reason());
        assertEquals(ADMIN_ID, fixture.catalog.requireIndex(INDEX_ID).ownerSubjectId());
    }

    @Test
    void securityMetadataAndAcceptedAuthenticationPolicyPersistWithoutEvaluatorSemanticChanges() {
        final TestFixture fixture = fixture();
        final CatalogConfidentialityDescriptor confidentiality =
                new CatalogConfidentialityDescriptor("SECRET", 4, List.of("ALPHA"));
        final ConfidentialityPolicy confidentialityPolicy = new ConfidentialityPolicy(
                true,
                ConfidentialityReadRule.NO_READ_UP,
                ConfidentialityWriteRule.NO_WRITE_DOWN,
                CompartmentRule.REQUIRE_ALL,
                "SECRET",
                4,
                List.of("ALPHA"));
        final CatalogIntegrityDescriptor integrity =
                new CatalogIntegrityDescriptor("APPROVED", 3, true, List.of("trusted-ingest"));
        final IntegrityPolicy integrityPolicy = new IntegrityPolicy(
                true,
                IntegrityReadRule.READ_UNRESTRICTED,
                IntegrityWriteRule.NO_WRITE_UP,
                "APPROVED",
                3,
                true,
                List.of("trusted-ingest"));
        final CatalogConflictDescriptor conflict = new CatalogConflictDescriptor("client", "alpha");
        final ConflictPolicy conflictPolicy = new ConflictPolicy(true, "client", "alpha");
        final AcceptedAuthenticationPolicy acceptedAuthenticationPolicy = new AcceptedAuthenticationPolicy(
                List.of("api-key-provider"),
                List.of(),
                List.of(AuthenticationMethod.API_KEY),
                List.of(),
                2,
                false,
                false,
                true,
                false,
                false);

        fixture.service.updateConfidentiality(
                fixture.adminSession,
                INDEX_ID,
                confidentiality,
                confidentialityPolicy);
        fixture.service.updateIntegrity(fixture.adminSession, INDEX_ID, integrity, integrityPolicy);
        fixture.service.updateAcceptedAuthenticationPolicy(
                fixture.adminSession,
                INDEX_ID,
                acceptedAuthenticationPolicy);
        fixture.service.updateConflict(fixture.adminSession, INDEX_ID, conflict, conflictPolicy,
                new PhysicalIndexExecutionContext(
                        new org.egothor.server.internal.authorization.AuthorizationAuthenticationContext(
                                null, null, 2, false, false, true, false, false),
                        org.egothor.server.internal.authorization.ConflictContext.empty(), null,
                        "security-policy-test"));
        final CatalogIndexRecord stored = fixture.catalog.requireIndex(INDEX_ID);

        assertEquals("SECRET", stored.security().confidentiality().classificationLevel());
        assertEquals("APPROVED", stored.security().integrity().integrityLevel());
        assertEquals("client", stored.security().conflict().conflictClass());
        assertEquals(2, stored.security().authorization().acceptedAuthenticationPolicy().minimumAssuranceRank());
        assertTrue(stored.security().authorization().conflictPolicy().enabled());
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.UPDATE_CONFIDENTIALITY
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.UPDATE_INTEGRITY
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
    }

    @Test
    void levelRegistryMutationPersistsAndInvalidReferencesFailClosed() {
        final TestFixture fixture = fixture();
        final AuthorizationLevelRegistry confidentiality = confidentialityRegistry(
                new AuthorizationLevelRecord("PUBLIC", 1, true),
                new AuthorizationLevelRecord("SECRET", 4, true),
                new AuthorizationLevelRecord("TOPSECRET", 5, true));
        final AuthorizationLevelRegistry integrity = integrityRegistry(
                new AuthorizationLevelRecord("UNVERIFIED", 1, true),
                new AuthorizationLevelRecord("APPROVED", 3, true),
                new AuthorizationLevelRecord("REGULATORY_RECORD", 4, true));
        final AuthorizationLevelRegistry missingPublic = confidentialityRegistry(
                new AuthorizationLevelRecord("SECRET", 4, true));
        final AuthorizationLevelRegistry missingSecret = confidentialityRegistry(
                new AuthorizationLevelRecord("PUBLIC", 1, true));
        final CatalogConfidentialityDescriptor secretDescriptor =
                new CatalogConfidentialityDescriptor("SECRET", 4, List.of("ALPHA"));
        final ConfidentialityPolicy secretPolicy = new ConfidentialityPolicy(
                true,
                ConfidentialityReadRule.NO_READ_UP,
                ConfidentialityWriteRule.NO_WRITE_DOWN,
                CompartmentRule.REQUIRE_ALL,
                "SECRET",
                4,
                List.of("ALPHA"));
        final CatalogConfidentialityDescriptor invalidDescriptor =
                new CatalogConfidentialityDescriptor("MISSING", 9, List.of());
        final ConfidentialityPolicy invalidPolicy = new ConfidentialityPolicy(
                true,
                ConfidentialityReadRule.NO_READ_UP,
                ConfidentialityWriteRule.NO_WRITE_DOWN,
                CompartmentRule.REQUIRE_ALL,
                "MISSING",
                9,
                List.of());

        final SecurityAdministrationResult unauthorized = fixture.service.updateLevelRegistries(
                fixture.userSession,
                "missing-index",
                confidentiality,
                integrity);
        final SecurityAdministrationResult updated = fixture.service.updateLevelRegistries(
                fixture.adminSession,
                INDEX_ID,
                confidentiality,
                integrity);
        final SecurityAdministrationResult missingDescriptorLevel = fixture.service.updateLevelRegistries(
                fixture.adminSession,
                INDEX_ID,
                missingPublic,
                integrity);
        final SecurityAdministrationResult secretMetadata = fixture.service.updateConfidentiality(
                fixture.adminSession,
                INDEX_ID,
                secretDescriptor,
                secretPolicy);
        final SecurityAdministrationResult missingActivePolicyLevel = fixture.service.updateLevelRegistries(
                fixture.adminSession,
                INDEX_ID,
                missingSecret,
                integrity);
        final SecurityAdministrationResult invalidMetadata = fixture.service.updateConfidentiality(
                fixture.adminSession,
                INDEX_ID,
                invalidDescriptor,
                invalidPolicy);
        final CatalogIndexRecord stored = fixture.catalog.requireIndex(INDEX_ID);

        assertEquals(SecurityAdministrationStatus.DENIED, unauthorized.status());
        assertEquals(SecurityAdministrationReason.SECURITY_ADMIN_REQUIRED, unauthorized.reason());
        assertEquals("hidden", fixture.auditEvents.get(0).targetId());
        assertEquals(SecurityAdministrationStatus.SUCCESS, updated.status());
        assertEquals(5, stored.security().authorization().confidentialityLevelRegistry().resolveRank("TOPSECRET"));
        assertEquals(4, stored.security().authorization().integrityLevelRegistry().resolveRank("REGULATORY_RECORD"));
        assertEquals(SecurityAdministrationStatus.FAILED, missingDescriptorLevel.status());
        assertEquals(SecurityAdministrationReason.INDEX_UNAVAILABLE, missingDescriptorLevel.reason());
        assertEquals(SecurityAdministrationStatus.SUCCESS, secretMetadata.status());
        assertEquals(SecurityAdministrationStatus.FAILED, missingActivePolicyLevel.status());
        assertEquals(SecurityAdministrationReason.INDEX_UNAVAILABLE, missingActivePolicyLevel.reason());
        assertEquals(SecurityAdministrationStatus.FAILED, invalidMetadata.status());
        assertEquals(SecurityAdministrationReason.INDEX_UNAVAILABLE, invalidMetadata.reason());
        assertEquals("SECRET", fixture.catalog.requireIndex(INDEX_ID).security().confidentiality().classificationLevel());
        assertThrows(RuntimeException.class, () -> confidentialityRegistry(
                new AuthorizationLevelRecord("PUBLIC", 1, true),
                new AuthorizationLevelRecord("PUBLIC", 1, true)));
        assertThrows(RuntimeException.class, () -> new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord("ANONYMOUS", 1, true))));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.UPDATE_LEVEL_REGISTRIES
                        && event.status() == SecurityAdministrationStatus.DENIED));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.UPDATE_LEVEL_REGISTRIES
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.UPDATE_CONFIDENTIALITY
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
    }

    @Test
    void currentSessionDowngradeIsOneWayValueReplacementOnly() {
        final TestFixture fixture = fixture();

        final SecurityAdministrationSessionResult downgraded = fixture.service.downgradeCurrentSession(
                fixture.adminSession,
                "PUBLIC",
                1,
                List.of("ALPHA"));
        final SecurityAdministrationSessionResult elevated = fixture.service.downgradeCurrentSession(
                downgraded.session(),
                "SECRET",
                4,
                List.of("ALPHA"));
        final SecurityAdministrationSessionResult extraCompartment = fixture.service.downgradeCurrentSession(
                downgraded.session(),
                "PUBLIC",
                1,
                List.of("ALPHA", "BETA"));

        assertEquals(SecurityAdministrationStatus.SUCCESS, downgraded.result().status());
        assertEquals(SecurityAdministrationReason.SESSION_DOWNGRADED, downgraded.result().reason());
        assertEquals(1, downgraded.session().activeClearanceRank());
        assertEquals(SecurityAdministrationStatus.REJECTED, elevated.result().status());
        assertEquals(SecurityAdministrationReason.SESSION_ELEVATION_REJECTED, elevated.result().reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, extraCompartment.result().status());
        assertEquals(
                SecurityAdministrationReason.SESSION_COMPARTMENT_ELEVATION_REJECTED,
                extraCompartment.result().reason());
    }

    @Test
    void keyGenerationImportOwnershipUsageAndAuditReadUseResolvedSubstrates() throws Exception {
        final TestFixture fixture = fixtureWithDurableAudit();
        final Path importDirectory = temporaryDirectory.resolve("imports");
        Files.createDirectories(importDirectory);
        final Path importFile = importDirectory.resolve("import-key.bin");
        Files.write(importFile, new byte[] {1, 2, 3, 4, 5, 6});
        setOwnerOnlyDirectoryPermissions(importDirectory);
        setOwnerOnlyFilePermissions(importFile);

        final SecurityAdministrationResult generated = fixture.service.generateKey(
                fixture.adminSession,
                USER_ID,
                "key-generated",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");
        final SecurityAdministrationResult unusedGenerated = fixture.service.generateKey(
                fixture.adminSession,
                USER_ID,
                "key-unused",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");
        final SecurityAdministrationResult imported = fixture.service.importKeyFromMonitoredFile(
                fixture.adminSession,
                "import-key.bin",
                USER_ID,
                "key-imported",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");
        final SecurityAdministrationKeyInventoryResult inventory = fixture.service.listOwnKeys(fixture.userSession);
        fixture.catalog.updateIndex(INDEX_ID, record -> new CatalogIndexRecord(
                record.indexId(),
                record.displayName(),
                record.relativeStoragePath(),
                record.ownerSubjectId(),
                record.state(),
                record.offlineReason(),
                record.configFingerprint(),
                record.security(),
                new CatalogTermHashDerivationRef(
                        "termhash-keyed",
                        "HMAC_SHA256_TRUNC128",
                        1,
                        "INDEX",
                        "key-generated",
                        true),
                record.profileRefs(),
                record.pipelineRefs()));
        final SecurityAdministrationResult deleteInUse = fixture.service.deleteOwnKey(
                fixture.userSession,
                "key-generated");
        final SecurityAdministrationResult disableUnused = fixture.service.disableOwnKey(
                fixture.userSession,
                "key-unused");
        final SecurityAdministrationAuditReadResult auditRead = fixture.service.readAudit(fixture.adminSession, 20);

        assertEquals(SecurityAdministrationStatus.SUCCESS, generated.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, unusedGenerated.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, imported.status());
        assertFalse(Files.exists(importFile));
        assertEquals(3, inventory.keys().size());
        assertEquals(SecurityAdministrationStatus.REJECTED, deleteInUse.status());
        assertEquals(SecurityAdministrationReason.KEY_IN_USE, deleteInUse.reason());
        assertEquals(SecurityAdministrationStatus.SUCCESS, disableUnused.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, auditRead.result().status());
        assertTrue(auditRead.chainValid());
        assertTrue(auditRead.summaries().stream().anyMatch(
                summary -> "SECURITY_ADMIN_CHANGE".equals(summary.eventType())));
    }

    @Test
    void keyProviderAndAdminInventoriesExposeSafeMetadataOnlyAfterAuthorization() {
        final TestFixture fixture = fixture();
        final SecurityAdministrationKeyProviderInventoryResult deniedProviders =
                fixture.service.listKeyProviders(fixture.userSession);
        final SecurityAdministrationResult generated = fixture.service.generateKey(
                fixture.adminSession,
                USER_ID,
                "key-inventory",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");
        final SecurityAdministrationKeyProviderInventoryResult providers =
                fixture.service.listKeyProviders(fixture.adminSession);
        final SecurityAdministrationKeyInventoryResult deniedKeys =
                fixture.service.listAdminKeys(fixture.userSession);
        final SecurityAdministrationKeyInventoryResult adminKeys =
                fixture.service.listAdminKeys(fixture.adminSession);

        assertEquals(SecurityAdministrationStatus.DENIED, deniedProviders.result().status());
        assertTrue(deniedProviders.providers().isEmpty());
        assertEquals(SecurityAdministrationStatus.SUCCESS, generated.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, providers.result().status());
        assertTrue(providers.providers().stream().anyMatch(provider -> "TEST_IN_MEMORY".equals(provider.providerKind())
                && provider.configured()
                && provider.generateSupported()
                && provider.importSupported()
                && provider.disableSupported()
                && provider.deleteSupported()
                && provider.metadataSupported()
                && "CONFIGURED".equals(provider.discoveryStatus())));
        assertTrue(providers.providers().stream().anyMatch(provider -> "KMS".equals(provider.providerKind())
                && provider.configured()
                && !provider.generateSupported()
                && !provider.importSupported()
                && !provider.deleteSupported()
                && "CONFIGURED_UNSUPPORTED".equals(provider.discoveryStatus())));
        assertEquals(SecurityAdministrationStatus.DENIED, deniedKeys.result().status());
        assertTrue(deniedKeys.keys().isEmpty());
        assertEquals(SecurityAdministrationStatus.SUCCESS, adminKeys.result().status());
        assertTrue(adminKeys.keys().stream().anyMatch(key -> "key-inventory".equals(key.keyReferenceId())
                && USER_ID.equals(key.ownerSubjectId())
                && "TEST_IN_MEMORY".equals(key.providerKind())
                && "ACTIVE".equals(key.state())));
        assertFalse(providers.toString().contains("memory:"));
        assertFalse(adminKeys.toString().contains("memory:"));
        assertFalse(adminKeys.toString().contains("test-provider:key-inventory:AES-256"));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.KEY_LIST_PROVIDERS
                        && event.status() == SecurityAdministrationStatus.DENIED
                        && "hidden".equals(event.targetId())));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.KEY_LIST_PROVIDERS
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.KEY_LIST_ADMIN
                        && event.status() == SecurityAdministrationStatus.DENIED
                        && "hidden".equals(event.targetId())));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.KEY_LIST_ADMIN
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
    }

    @Test
    void duplicateGenerateAndImportRejectBeforeProviderMutation() throws Exception {
        final CountingLifecycleProvider provider = new CountingLifecycleProvider();
        final TestFixture fixture = fixture(provider);
        final Path importDirectory = temporaryDirectory.resolve("imports");
        Files.createDirectories(importDirectory);
        final Path importFile = importDirectory.resolve("duplicate-import.bin");
        Files.write(importFile, new byte[] {4, 5, 6});
        setOwnerOnlyDirectoryPermissions(importDirectory);
        setOwnerOnlyFilePermissions(importFile);
        final SecurityAdministrationResult initial = fixture.service.generateKey(
                fixture.adminSession,
                USER_ID,
                "key-duplicate",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");

        final SecurityAdministrationResult duplicateGenerate = fixture.service.generateKey(
                fixture.adminSession,
                OWNER_ID,
                "key-duplicate",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");
        final SecurityAdministrationResult duplicateImport = fixture.service.importKeyFromMonitoredFile(
                fixture.adminSession,
                "duplicate-import.bin",
                OWNER_ID,
                "key-duplicate",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");

        assertEquals(SecurityAdministrationStatus.SUCCESS, initial.status());
        assertEquals(SecurityAdministrationStatus.REJECTED, duplicateGenerate.status());
        assertEquals(SecurityAdministrationReason.KEY_OWNER_TRANSFER_REJECTED, duplicateGenerate.reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, duplicateImport.status());
        assertEquals(SecurityAdministrationReason.KEY_OWNER_TRANSFER_REJECTED, duplicateImport.reason());
        assertEquals(1, provider.generateCalls);
        assertEquals(0, provider.importCalls);
        assertEquals(0, provider.deleteCalls);
        assertTrue(Files.exists(importFile));
        assertEquals(1, ownedKeyCount(fixture.catalog.listKeyReferences(), USER_ID, "key-duplicate"));
        assertEquals(0, ownedKeyCount(fixture.catalog.listKeyReferences(), OWNER_ID, "key-duplicate"));
        assertTrue(fixture.auditEvents.stream().anyMatch(event -> event.operation()
                == SecurityAdministrationOperation.KEY_IMPORT
                && event.status() == SecurityAdministrationStatus.REJECTED
                && "hidden".equals(event.targetId())));
    }

    @Test
    void providerReturnedDuplicateKeyReferenceDoesNotOverwriteExistingOwner() throws Exception {
        final CountingLifecycleProvider provider = new CountingLifecycleProvider();
        final TestFixture fixture = fixture(provider);
        final Path importDirectory = temporaryDirectory.resolve("imports");
        Files.createDirectories(importDirectory);
        final Path importFile = importDirectory.resolve("post-provider-duplicate.bin");
        Files.write(importFile, new byte[] {9, 10, 11});
        setOwnerOnlyDirectoryPermissions(importDirectory);
        setOwnerOnlyFilePermissions(importFile);
        final SecurityAdministrationResult initial = fixture.service.generateKey(
                fixture.adminSession,
                USER_ID,
                "key-existing",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");
        provider.returnedKeyReferenceId = "key-existing";

        final SecurityAdministrationResult generatedDuplicate = fixture.service.generateKey(
                fixture.adminSession,
                OWNER_ID,
                "key-new",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");
        final SecurityAdministrationResult importedDuplicate = fixture.service.importKeyFromMonitoredFile(
                fixture.adminSession,
                "post-provider-duplicate.bin",
                OWNER_ID,
                "key-import-new",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");

        assertEquals(SecurityAdministrationStatus.SUCCESS, initial.status());
        assertEquals(SecurityAdministrationStatus.REJECTED, generatedDuplicate.status());
        assertEquals(SecurityAdministrationReason.KEY_OWNER_TRANSFER_REJECTED, generatedDuplicate.reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, importedDuplicate.status());
        assertEquals(SecurityAdministrationReason.KEY_OWNER_TRANSFER_REJECTED, importedDuplicate.reason());
        assertEquals(2, provider.generateCalls);
        assertEquals(1, provider.importCalls);
        assertEquals(0, provider.deleteCalls);
        assertFalse(Files.exists(importFile));
        assertEquals(1, ownedKeyCount(fixture.catalog.listKeyReferences(), USER_ID, "key-existing"));
        assertEquals(0, ownedKeyCount(fixture.catalog.listKeyReferences(), OWNER_ID, "key-existing"));
        assertTrue(fixture.catalog.listKeyReferences().stream()
                .noneMatch(key -> "key-new".equals(key.keyReferenceId())
                        || "key-import-new".equals(key.keyReferenceId())));
        assertTrue(fixture.auditEvents.stream().anyMatch(event -> event.operation()
                == SecurityAdministrationOperation.KEY_GENERATE
                && event.status() == SecurityAdministrationStatus.REJECTED
                && "SKIPPED_EXISTING_REFERENCE".equals(event.payload().get("providerCleanup"))));
        assertTrue(fixture.auditEvents.stream().anyMatch(event -> event.operation()
                == SecurityAdministrationOperation.KEY_IMPORT
                        && event.status() == SecurityAdministrationStatus.REJECTED
                && "SKIPPED_EXISTING_REFERENCE".equals(event.payload().get("providerCleanup"))));
    }

    @Test
    void malformedMonitoredImportFilenameRejectsBeforeProviderImport() {
        final CountingLifecycleProvider provider = new CountingLifecycleProvider();
        final TestFixture fixture = fixture(provider);

        final SecurityAdministrationResult result = fixture.service.importKeyFromMonitoredFile(
                fixture.adminSession,
                "../unsafe-import.bin",
                USER_ID,
                "key-unsafe-import",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");

        assertEquals(SecurityAdministrationStatus.REJECTED, result.status());
        assertEquals(SecurityAdministrationReason.IMPORT_FILE_NAME_REJECTED, result.reason());
        assertEquals(0, provider.importCalls);
        assertTrue(fixture.catalog.listKeyReferences().stream()
                .noneMatch(key -> "key-unsafe-import".equals(key.keyReferenceId())));
    }

    @Test
    void providerImportFailureDoesNotRegisterOrAssignKey() throws Exception {
        final TestFixture fixture = fixture(new FailingImportProvider());
        final Path importDirectory = temporaryDirectory.resolve("imports");
        Files.createDirectories(importDirectory);
        final Path importFile = importDirectory.resolve("failed-import.bin");
        Files.write(importFile, new byte[] {7, 8, 9});
        setOwnerOnlyDirectoryPermissions(importDirectory);
        setOwnerOnlyFilePermissions(importFile);

        final SecurityAdministrationResult result = fixture.service.importKeyFromMonitoredFile(
                fixture.adminSession,
                "failed-import.bin",
                USER_ID,
                "key-provider-failed",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");

        assertEquals(SecurityAdministrationStatus.FAILED, result.status());
        assertEquals(SecurityAdministrationReason.PROVIDER_LIFECYCLE_REJECTED, result.reason());
        assertFalse(Files.exists(importFile));
        assertTrue(fixture.catalog.listKeyReferences().stream()
                .noneMatch(key -> "key-provider-failed".equals(key.keyReferenceId())));
    }

    @Test
    void monitoredImportMissingProviderRegistrationReturnsProviderUnsupported() {
        final TestFixture fixture = fixture(new SecretProviderRegistry());

        final SecurityAdministrationResult result = fixture.service.importKeyFromMonitoredFile(
                fixture.adminSession,
                "import-key.bin",
                USER_ID,
                "key-missing-provider",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");

        assertEquals(SecurityAdministrationStatus.UNSUPPORTED, result.status());
        assertEquals(SecurityAdministrationReason.PROVIDER_IMPORT_UNSUPPORTED, result.reason());
        assertTrue(fixture.catalog.listKeyReferences().stream()
                .noneMatch(key -> "key-missing-provider".equals(key.keyReferenceId())));
    }

    @Test
    void zeroEchoKeyGenerationRegistersOnlyAfterProviderSuccess() {
        final Path keyringPath = temporaryDirectory.resolve("zeroecho").resolve("keyring.txt");
        final TestFixture fixture = fixture(SecretProviderRegistry.defaults(
                name -> "test-password", keyringPath));

        final SecurityAdministrationResult generated = fixture.service.generateKey(
                fixture.adminSession,
                USER_ID,
                "zero-key",
                KeyReferenceKind.ZEROECHO,
                "AES-256");
        final SecurityAdministrationResult unsupported = fixture.service.generateKey(
                fixture.adminSession,
                USER_ID,
                "zero-unsupported",
                KeyReferenceKind.ZEROECHO,
                "RSA");
        final SecurityAdministrationResult ed25519Generated = fixture.service.generateKey(
                fixture.adminSession,
                USER_ID,
                "document-token-signing-primary",
                KeyReferenceKind.ZEROECHO,
                "Ed25519");
        final SecurityAdministrationKeyInventoryResult inventory = fixture.service.listOwnKeys(fixture.userSession);
        final CatalogKeyReferenceRecord stored = fixture.catalog.listKeyReferences().stream()
                .filter(key -> "zero-key".equals(key.keyReferenceId()))
                .findFirst()
                .orElseThrow();
        final CatalogKeyReferenceRecord ed25519Stored = fixture.catalog.listKeyReferences().stream()
                .filter(key -> "document-token-signing-primary".equals(key.keyReferenceId()))
                .findFirst()
                .orElseThrow();

        assertEquals(SecurityAdministrationStatus.SUCCESS, generated.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, ed25519Generated.status());
        assertEquals(USER_ID, stored.ownerSubjectId());
        assertEquals(KeyReferenceKind.ZEROECHO, stored.providerKind());
        assertEquals("zeroecho:zero-key", stored.source());
        assertEquals("AES-256", stored.algorithmId());
        assertEquals(USER_ID, ed25519Stored.ownerSubjectId());
        assertEquals(KeyReferenceKind.ZEROECHO, ed25519Stored.providerKind());
        assertEquals("zeroecho:document-token-signing-primary", ed25519Stored.source());
        assertEquals("Ed25519", ed25519Stored.algorithmId());
        assertTrue(inventory.keys().stream().anyMatch(key -> "zero-key".equals(key.keyReferenceId())));
        assertTrue(inventory.keys().stream()
                .anyMatch(key -> "document-token-signing-primary".equals(key.keyReferenceId())));
        assertEquals(SecurityAdministrationStatus.UNSUPPORTED, unsupported.status());
        assertEquals(SecurityAdministrationReason.PROVIDER_GENERATION_UNSUPPORTED, unsupported.reason());
        assertTrue(fixture.catalog.listKeyReferences().stream()
                .noneMatch(key -> "zero-unsupported".equals(key.keyReferenceId())));
        assertFalse(generated.toString().contains(keyringPath.toString()));
        assertFalse(generated.toString().contains("memory:"));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.KEY_GENERATE
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
    }

    @Test
    void keyOwnershipRejectsTransferAndInUseRetirementFailsClosed() {
        final TestFixture fixture = fixture();
        final SecurityAdministrationResult generated = fixture.service.generateKey(
                fixture.adminSession,
                USER_ID,
                "key-owned",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");
        final SecurityAdministrationResult transferAttempt = fixture.service.assignKeyToSubject(
                fixture.adminSession,
                "key-owned",
                OWNER_ID);

        referenceIndexToKey(fixture.catalog, "key-owned");
        final SecurityAdministrationResult disableInUse = fixture.service.disableOwnKey(
                fixture.userSession,
                "key-owned");
        final SecurityAdministrationResult deleteInUse = fixture.service.deleteOwnKey(
                fixture.userSession,
                "key-owned");
        final SecurityAdministrationResult unknownUsage = fixture.service.deleteOwnKey(
                fixture.userSession,
                "key-missing");
        final SecurityAdministrationKeyInventoryResult inventory = fixture.service.listOwnKeys(fixture.userSession);

        assertEquals(SecurityAdministrationStatus.SUCCESS, generated.status());
        assertEquals(SecurityAdministrationStatus.REJECTED, transferAttempt.status());
        assertEquals(SecurityAdministrationReason.KEY_OWNER_TRANSFER_REJECTED, transferAttempt.reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, disableInUse.status());
        assertEquals(SecurityAdministrationReason.KEY_IN_USE, disableInUse.reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, deleteInUse.status());
        assertEquals(SecurityAdministrationReason.KEY_IN_USE, deleteInUse.reason());
        assertEquals(SecurityAdministrationStatus.FAILED, unknownUsage.status());
        assertEquals(SecurityAdministrationReason.KEY_USAGE_UNKNOWN, unknownUsage.reason());
        assertEquals(1, ownedKeyCount(fixture.catalog.listKeyReferences(), USER_ID, "key-owned"));
        assertEquals(0, ownedKeyCount(fixture.catalog.listKeyReferences(), OWNER_ID, "key-owned"));
        assertTrue(inventory.keys().stream().anyMatch(key -> key.usageReferences()
                .contains(INDEX_ID + "_TERM_HASH_DERIVATION")));
        assertFalse(inventory.toString().contains("test-provider:key-owned:AES-256"));
        assertFalse(inventory.toString().contains("memory:"));
        assertFalse(inventory.toString().contains(temporaryDirectory.toString()));
    }

    @Test
    void apiVerifierPurposeKeyCannotBeRetiredEvenWithoutIndexUsage() {
        final TestInMemorySecretProvider provider = new TestInMemorySecretProvider(Map.of());
        final TestFixture fixture = fixture(provider);
        final String keyReferenceId = "api-key-retirement-guard";
        final SecurityAdministrationResult generated = fixture.service.generateKey(
                fixture.adminSession,
                USER_ID,
                keyReferenceId,
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");

        final SecurityAdministrationResult disabled = fixture.service.disableOwnKey(
                fixture.userSession,
                keyReferenceId);
        final SecurityAdministrationResult deleted = fixture.service.deleteOwnKey(
                fixture.userSession,
                keyReferenceId);
        final KeyAvailability availability = provider.resolve(
                keyReferenceId,
                KeyReference.parse("memory:" + keyReferenceId));

        assertEquals(SecurityAdministrationStatus.SUCCESS, generated.status());
        assertTrue(fixture.catalog.keyUsageReferences(keyReferenceId).isEmpty());
        assertEquals(SecurityAdministrationStatus.REJECTED, disabled.status());
        assertEquals(SecurityAdministrationReason.KEY_IN_USE, disabled.reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, deleted.status());
        assertEquals(SecurityAdministrationReason.KEY_IN_USE, deleted.reason());
        assertEquals(KeyAvailabilityStatus.AVAILABLE, availability.status());
        assertEquals(1, ownedKeyCount(fixture.catalog.listKeyReferences(), USER_ID, keyReferenceId));
        availability.close();
    }

    @Test
    void localTotpPurposeKeyCannotBeRetiredEvenWithoutIndexUsage() {
        final TestInMemorySecretProvider provider = new TestInMemorySecretProvider(Map.of());
        final TestFixture fixture = fixture(provider);
        final String keyReferenceId = "mfa-totp-retirement-guard";
        final SecurityAdministrationResult generated = fixture.service.generateKey(
                fixture.adminSession,
                USER_ID,
                keyReferenceId,
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-128");

        final SecurityAdministrationResult disabled = fixture.service.disableOwnKey(
                fixture.userSession,
                keyReferenceId);
        final SecurityAdministrationResult deleted = fixture.service.deleteOwnKey(
                fixture.userSession,
                keyReferenceId);
        final KeyAvailability availability = provider.resolve(
                keyReferenceId,
                KeyReference.parse("memory:" + keyReferenceId));

        assertEquals(SecurityAdministrationStatus.SUCCESS, generated.status());
        assertTrue(fixture.catalog.keyUsageReferences(keyReferenceId).isEmpty());
        assertEquals(SecurityAdministrationStatus.REJECTED, disabled.status());
        assertEquals(SecurityAdministrationReason.KEY_IN_USE, disabled.reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, deleted.status());
        assertEquals(SecurityAdministrationReason.KEY_IN_USE, deleted.reason());
        assertEquals(KeyAvailabilityStatus.AVAILABLE, availability.status());
        assertEquals(1, ownedKeyCount(fixture.catalog.listKeyReferences(), USER_ID, keyReferenceId));
        availability.close();
    }

    @Test
    void unusedKeyDeleteRemovesCatalogRecordAndProviderStateSafely() {
        final TestInMemorySecretProvider provider = new TestInMemorySecretProvider(Map.of());
        final TestFixture fixture = fixture(provider);
        final SecurityAdministrationResult generated = fixture.service.generateKey(
                fixture.adminSession,
                USER_ID,
                "key-delete",
                KeyReferenceKind.TEST_IN_MEMORY,
                "AES-256");

        final SecurityAdministrationResult deleted = fixture.service.deleteOwnKey(
                fixture.userSession,
                "key-delete");
        final SecurityAdministrationKeyInventoryResult inventory = fixture.service.listOwnKeys(fixture.userSession);
        final SecretLifecycleResult providerDescription =
                provider.describe("key-delete", KeyReference.parse("memory:key-delete"));
        final KeyAvailability availability = provider.resolve("key-delete", KeyReference.parse("memory:key-delete"));

        assertEquals(SecurityAdministrationStatus.SUCCESS, generated.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, deleted.status());
        assertTrue(fixture.catalog.listKeyReferences().stream()
                .noneMatch(key -> "key-delete".equals(key.keyReferenceId())));
        assertTrue(inventory.keys().stream().noneMatch(key -> "key-delete".equals(key.keyReferenceId())));
        assertEquals(SecretLifecycleStatus.FAILED, providerDescription.status());
        assertEquals(KeyAvailabilityStatus.UNAVAILABLE, availability.status());
        availability.close();
        assertTrue(fixture.catalog.keyUsageReferences("key-delete").isEmpty());
        assertFalse(deleted.toString().contains("test-provider:key-delete:AES-256"));
        assertFalse(deleted.toString().contains("memory:"));
        assertFalse(deleted.toString().contains(temporaryDirectory.toString()));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.KEY_DELETE_OWN
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
    }

    @Test
    void auditReadDeniesUnauthorizedRejectsUnsafeBoundsAndReturnsSafeSummariesOnly() {
        final TestFixture fixture = fixtureWithDurableAudit();
        final SecurityAdministrationAuditReadResult denied = fixture.service.readAudit(fixture.userSession, 20);
        fixture.service.createRole(fixture.adminSession, role("raw-audit-role", List.of(IdentityPermission.AUDIT_READ)));
        fixture.service.readAudit(fixture.adminSession, 10);

        final SecurityAdministrationAuditReadResult auditRead = fixture.service.readAudit(fixture.adminSession, 2);
        final SecurityAdministrationAuditReadResult olderAuditRead = fixture.service.readAudit(fixture.adminSession, 2, 2);

        assertEquals(SecurityAdministrationStatus.DENIED, denied.result().status());
        assertEquals(SecurityAdministrationReason.AUDITOR_REQUIRED, denied.result().reason());
        assertTrue(denied.summaries().isEmpty());
        final RuntimeException zeroLimit = assertThrows(
                RuntimeException.class,
                () -> fixture.service.readAudit(fixture.adminSession, 0));
        final RuntimeException excessiveLimit = assertThrows(
                RuntimeException.class,
                () -> fixture.service.readAudit(fixture.adminSession, 101));
        final RuntimeException negativeOffset = assertThrows(
                RuntimeException.class,
                () -> fixture.service.readAudit(fixture.adminSession, 20, -1));
        assertEquals(SecurityAdministrationStatus.SUCCESS, auditRead.result().status());
        assertEquals("Audit read limit is outside the supported range.", zeroLimit.getMessage());
        assertEquals("Audit read limit is outside the supported range.", excessiveLimit.getMessage());
        assertEquals("Audit read offset is outside the supported range.", negativeOffset.getMessage());
        assertTrue(auditRead.summaries().size() <= 2);
        assertEquals(0, auditRead.pageOffset());
        assertEquals(2, auditRead.pageLimit());
        assertTrue(auditRead.totalEventCount() >= auditRead.summaries().size());
        assertEquals(2, olderAuditRead.pageOffset());
        assertTrue(auditRead.totalEventCount() >= olderAuditRead.summaries().size());
        assertTrue(auditRead.chainDiagnostic().length() <= 128);
        assertFalse(auditRead.toString().contains("raw-audit-role"));
        assertFalse(auditRead.toString().contains("import-secret"));
        assertFalse(auditRead.toString().contains("secret raw query"));
        assertFalse(auditRead.toString().contains("secret-document-key"));
        assertFalse(auditRead.toString().contains(temporaryDirectory.toString()));
        assertFalse(auditRead.toString().contains(".jsonl"));
        assertFalse(auditRead.toString().contains("segments"));
    }

    @Test
    void sessionAssurancePolicyPersistsThroughIdentityRepository() {
        final TestFixture fixture = fixture();
        final SessionAssurancePolicyRecord policy = new SessionAssurancePolicyRecord(
                "api-low-clearance",
                true,
                List.of(AuthenticationMethod.API_KEY),
                List.of("api-key-provider"),
                "PUBLIC",
                1,
                List.of("ALPHA"));

        final SecurityAdministrationResult result = fixture.service.updateSessionAssurancePolicy(
                fixture.adminSession,
                policy);

        assertEquals(SecurityAdministrationStatus.SUCCESS, result.status());
        assertEquals(1, fixture.identity.load().sessionAssurancePolicies().size());
    }

    @Test
    void externalEvidenceBindingAdministrationAuditsAndHidesBeforeAuthorization() {
        final TestFixture fixture = fixture();
        TrustedProxyAuthenticationTestSupport.installTrustedProxyProvider(fixture.identity);
        final String fingerprint = "sha256:" + "8".repeat(64);
        final String rotatedFingerprint = "sha256:" + "9".repeat(64);
        final ExternalIdentityBindingAdministrationRequest request = trustedProxyRequest(fingerprint);

        final SecurityAdministrationExternalBindingResult denied = fixture.service.createExternalBinding(
                fixture.userSession,
                USER_ID,
                request);
        final SecurityAdministrationExternalBindingResult created = fixture.service.createExternalBinding(
                fixture.adminSession,
                USER_ID,
                request);
        final String mappingId = created.binding().mappingId();
        final SecurityAdministrationExternalBindingResult listed = fixture.service.listExternalBindings(
                fixture.adminSession);
        final SecurityAdministrationExternalBindingResult updated = fixture.service.updateExternalBinding(
                fixture.adminSession,
                mappingId,
                USER_ID,
                trustedProxyRequest(rotatedFingerprint));
        final SecurityAdministrationExternalBindingResult disabled = fixture.service.disableExternalBinding(
                fixture.adminSession,
                mappingId);
        final SecurityAdministrationExternalBindingResult missingSubject = fixture.service.createExternalBinding(
                fixture.adminSession,
                "sub-99999999-9999-9999-9999-999999999999",
                request);

        assertEquals(SecurityAdministrationStatus.DENIED, denied.result().status());
        assertEquals(SecurityAdministrationReason.SECURITY_ADMIN_REQUIRED, denied.result().reason());
        assertEquals("hidden", fixture.auditEvents.get(0).targetId());
        assertEquals(SecurityAdministrationStatus.SUCCESS, created.result().status());
        assertEquals(USER_ID, created.binding().subjectId());
        assertEquals(fingerprint, created.binding().certificateFingerprintSummary());
        assertEquals(1, listed.bindings().size());
        assertEquals(SecurityAdministrationStatus.SUCCESS, updated.result().status());
        assertEquals(rotatedFingerprint, updated.binding().certificateFingerprintSummary());
        assertEquals(SecurityAdministrationStatus.SUCCESS, disabled.result().status());
        assertFalse(disabled.binding().enabled());
        assertEquals(SecurityAdministrationStatus.REJECTED, missingSubject.result().status());
        assertEquals(SecurityAdministrationReason.SUBJECT_UNAVAILABLE, missingSubject.result().reason());
        final SecurityAdministrationExternalBindingResult listedAfterDisable = fixture.service.listExternalBindings(
                fixture.adminSession);
        assertEquals(1, listedAfterDisable.bindings().size());
        assertFalse(listedAfterDisable.bindings().getFirst().enabled());
        assertFalse(listed.toString().contains("BEGIN CERTIFICATE"));
        assertFalse(listed.toString().contains("alice@example.com"));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.CREATE_EXTERNAL_BINDING
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.DISABLE_EXTERNAL_BINDING
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
    }

    @Test
    void externalEnrollmentPolicyAdministrationAuditsAndHidesBeforeAuthorization() {
        final TestFixture fixture = fixture();
        TrustedProxyAuthenticationTestSupport.installTrustedProxyProvider(fixture.identity);
        final ExternalEnrollmentPolicyAdministrationRequest request = externalEnrollmentPolicyRequest();

        final ExternalEnrollmentAdministrationResult denied = fixture.service.upsertExternalEnrollmentPolicy(
                fixture.userSession,
                request,
                true);
        final ExternalEnrollmentAdministrationResult created = fixture.service.upsertExternalEnrollmentPolicy(
                fixture.adminSession,
                request,
                true);
        final ExternalEnrollmentAdministrationResult listed = fixture.service.listExternalEnrollmentPolicies(
                fixture.adminSession);
        final ExternalEnrollmentAdministrationResult simulated = fixture.service.simulateExternalEnrollment(
                fixture.adminSession,
                trustedProxyRequest("sha256:" + "8".repeat(64)));
        final ExternalEnrollmentAdministrationResult disabled = fixture.service.disableExternalEnrollmentPolicy(
                fixture.adminSession,
                request.policyId());

        assertEquals("DENIED", denied.status().name());
        assertEquals("SECURITY_ADMIN_REQUIRED", denied.reason().name());
        assertEquals("hidden", fixture.auditEvents.get(0).targetId());
        assertEquals("SUCCESS", created.status().name());
        assertEquals(1, created.policies().size());
        assertEquals(request.policyId(), created.policies().getFirst().policyId());
        assertEquals("SUCCESS", listed.status().name());
        assertEquals(1, listed.policies().size());
        assertEquals(ExternalEnrollmentDecision.PENDING, simulated.simulation().decision());
        assertEquals("SUCCESS", disabled.status().name());
        assertFalse(disabled.policies().getFirst().enabled());
        assertFalse(created.toString().contains("BEGIN CERTIFICATE"));
        assertFalse(created.toString().contains("alice@example.com"));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.CREATE_EXTERNAL_ENROLLMENT_POLICY
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.SIMULATE_EXTERNAL_ENROLLMENT
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
        assertTrue(fixture.auditEvents.stream().anyMatch(
                event -> event.operation() == SecurityAdministrationOperation.DISABLE_EXTERNAL_ENROLLMENT_POLICY
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
    }

    @Test
    void decideExternalEnrollmentCoversPendingTerminalAndDeniedStates() {
        final TestFixture fixture = fixture();
        TrustedProxyAuthenticationTestSupport.installTrustedProxyProvider(fixture.identity);
        final ExternalEnrollmentPolicyAdministrationRequest policy = externalEnrollmentPolicyRequest();
        assertEquals("SUCCESS", fixture.service.upsertExternalEnrollmentPolicy(
                fixture.adminSession, policy, true).status().name());
        final String enrollmentId = "enrollment-direct-decision";
        final PendingExternalEnrollmentRecord pending = new PendingExternalEnrollmentRecord(
                enrollmentId, policy.policyId(), PendingExternalEnrollmentState.PENDING,
                "oidc-main", "OIDC_SUBJECT", "oidc-normalized-v1",
                "sha256:" + "a".repeat(64), "sha256:" + "b".repeat(64), null,
                List.of("sub"), NOW.minusSeconds(1).toString(), NOW.minusSeconds(1).toString(),
                NOW.plusSeconds(60).toString(), 1, null, null, null);
        fixture.identity.updatePendingExternalEnrollment(pending);
        final ExternalEnrollmentAdministrationResult denied = fixture.service.decideExternalEnrollment(
                fixture.userSession, enrollmentId, false);
        final ExternalEnrollmentAdministrationResult rejected = fixture.service.decideExternalEnrollment(
                fixture.adminSession, enrollmentId, false);
        final ExternalEnrollmentAdministrationResult repeated = fixture.service.decideExternalEnrollment(
                fixture.adminSession, enrollmentId, true);
        assertEquals("DENIED", denied.status().name());
        assertEquals("SUCCESS", rejected.status().name());
        assertEquals(PendingExternalEnrollmentState.REJECTED,
                fixture.identity.load().pendingExternalEnrollments().getFirst().state());
        assertEquals("FAILED", repeated.status().name());
    }

    @Test
    void updateIdentitySecurityLevelsCoversBoundsAndHiddenSubject() {
        final TestFixture fixture = fixture();
        final SecurityAdministrationResult denied = fixture.service.updateIdentitySecurityLevels(
                fixture.userSession, USER_ID, "PUBLIC", 0, List.of(), "ORDINARY", 0);
        final SecurityAdministrationResult elevated = fixture.service.updateIdentitySecurityLevels(
                fixture.adminSession, USER_ID, "CONFIDENTIAL", 1, List.of("FIN"), "ORDINARY", 0);
        final SecurityAdministrationResult minimum = fixture.service.updateIdentitySecurityLevels(
                fixture.adminSession, USER_ID, "PUBLIC", 0, List.of(), "ORDINARY", 0);
        final SecurityAdministrationResult missing = fixture.service.updateIdentitySecurityLevels(
                fixture.adminSession, "sub-99999999-9999-9999-9999-999999999999",
                "PUBLIC", 0, List.of(), "ORDINARY", 0);
        assertEquals(SecurityAdministrationStatus.DENIED, denied.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, elevated.status());
        assertEquals(SecurityAdministrationStatus.SUCCESS, minimum.status());
        assertEquals(SecurityAdministrationStatus.REJECTED, missing.status());
        assertEquals(0, fixture.identity.load().subject(USER_ID).maxClearanceRank());
    }

    @Test
    void listApiKeysReturnsEmptyInventoryAndDeniesOrdinaryCaller() {
        final TestFixture fixture = fixture();
        final SecurityAdministrationApiKeyInventoryResult first = fixture.service.listApiKeys(
                fixture.adminSession);
        final SecurityAdministrationApiKeyInventoryResult denied = fixture.service.listApiKeys(
                fixture.userSession);
        fixture.identity.disableSubject(USER_ID);
        final SecurityAdministrationApiKeyInventoryResult afterSubjectChange = fixture.service.listApiKeys(
                fixture.adminSession);
        assertEquals(SecurityAdministrationStatus.SUCCESS, first.result().status());
        assertTrue(first.apiKeys().isEmpty());
        assertEquals(SecurityAdministrationStatus.DENIED, denied.result().status());
        assertTrue(denied.apiKeys().isEmpty());
        assertEquals(SecurityAdministrationStatus.SUCCESS, afterSubjectChange.result().status());
        assertTrue(afterSubjectChange.apiKeys().isEmpty());
    }

    @Test
    void externalEvidenceBindingAdministrationRejectsLifecycleEdgeCasesSafely() {
        final TestFixture fixture = fixture();
        TrustedProxyAuthenticationTestSupport.installTrustedProxyProvider(fixture.identity);
        final String fingerprint = "sha256:" + "8".repeat(64);
        final String rotatedFingerprint = "sha256:" + "9".repeat(64);
        final ExternalIdentityBindingAdministrationRequest request = trustedProxyRequest(fingerprint);
        final SecurityAdministrationExternalBindingResult created = fixture.service.createExternalBinding(
                fixture.adminSession,
                USER_ID,
                request);
        final String mappingId = created.binding().mappingId();
        fixture.identity.disableSubject(OWNER_ID);

        final SecurityAdministrationExternalBindingResult duplicate = fixture.service.createExternalBinding(
                fixture.adminSession,
                USER_ID,
                request);
        final SecurityAdministrationExternalBindingResult missingUpdate = fixture.service.updateExternalBinding(
                fixture.adminSession,
                "mapping-99999999-9999-9999-9999-999999999999",
                USER_ID,
                trustedProxyRequest(rotatedFingerprint));
        final SecurityAdministrationExternalBindingResult missingDisable = fixture.service.disableExternalBinding(
                fixture.adminSession,
                "mapping-99999999-9999-9999-9999-999999999999");
        final SecurityAdministrationExternalBindingResult disabledSubjectCreate = fixture.service.createExternalBinding(
                fixture.adminSession,
                OWNER_ID,
                trustedProxyRequest(rotatedFingerprint));
        final SecurityAdministrationExternalBindingResult disabledSubjectUpdate = fixture.service.updateExternalBinding(
                fixture.adminSession,
                mappingId,
                OWNER_ID,
                trustedProxyRequest(rotatedFingerprint));

        assertEquals(SecurityAdministrationStatus.REJECTED, duplicate.result().status());
        assertEquals(SecurityAdministrationReason.EXTERNAL_EVIDENCE_REJECTED, duplicate.result().reason());
        assertNull(duplicate.binding());
        assertEquals(SecurityAdministrationStatus.REJECTED, missingUpdate.result().status());
        assertEquals(SecurityAdministrationReason.EXTERNAL_EVIDENCE_REJECTED, missingUpdate.result().reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, missingDisable.result().status());
        assertEquals(SecurityAdministrationReason.EXTERNAL_BINDING_UNAVAILABLE, missingDisable.result().reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, disabledSubjectCreate.result().status());
        assertEquals(SecurityAdministrationReason.SUBJECT_UNAVAILABLE, disabledSubjectCreate.result().reason());
        assertEquals(SecurityAdministrationStatus.REJECTED, disabledSubjectUpdate.result().status());
        assertEquals(SecurityAdministrationReason.SUBJECT_UNAVAILABLE, disabledSubjectUpdate.result().reason());
        assertEquals(1, fixture.identity.load().externalMappings().size());
        assertFalse(duplicate.toString().contains(fingerprint));
        assertFalse(missingUpdate.toString().contains(rotatedFingerprint));
        assertFalse(missingDisable.toString().contains("99999999"));
        assertFalse(disabledSubjectCreate.toString().contains(OWNER_ID));
    }

    @Test
    void securityAdministrationResultWarningsUseClosedCodes() {
        assertThrows(IllegalArgumentException.class, () -> new SecurityAdministrationResult(
                SecurityAdministrationStatus.SUCCESS,
                SecurityAdministrationReason.SUCCESS,
                1,
                Map.of("postcommitAudit", "CUSTOMER-123")));
        assertThrows(IllegalArgumentException.class, () -> new SecurityAdministrationResult(
                SecurityAdministrationStatus.SUCCESS,
                SecurityAdministrationReason.SUCCESS,
                1,
                Map.of("warning", "POSTCOMMIT_AUDIT_FAILED")));
    }

    private TestFixture fixture() {
        return fixture(SecretProviderRegistry.testDefaults(name -> null, Map.of()), false);
    }

    @Test
    void physicalSecurityMutationFixtureHasCurrentT7Authority() {
        final TestFixture fixture = fixture();
        final IdentityRepositorySnapshot snapshot = fixture.identity.load();
        assertTrue(org.egothor.server.internal.metaindex.SearchTargetAccess.currentSessionPermissionsMatch(
                fixture.adminSession, snapshot, NOW));
        final org.egothor.server.internal.authorization.AuthorizationDecision decision =
                new org.egothor.server.internal.authorization.IndexAuthorizationService().authorize(
                        new org.egothor.server.internal.authorization.AuthorizationRequest(
                                fixture.adminSession, snapshot, fixture.catalog.requireIndex(INDEX_ID),
                                org.egothor.server.internal.authorization.IndexOperation.INDEX_CONFIGURE_SECURITY,
                                NOW,
                                org.egothor.server.internal.authorization.AuthorizationAuthenticationContext.unknown(),
                                null, null, false, false, null,
                                org.egothor.server.internal.authorization.ConflictContext.empty(), "fixture"));
        assertTrue(decision.allowed(), decision.toString());
        assertEquals(INDEX_ID, new org.egothor.server.internal.index.IndexSecurityMutationAccess(
                temporaryDirectory, fixture.catalog).updateIndex(INDEX_ID, current -> { }, current -> current).indexId());
    }

    @Test
    void protectedIndexSecurityMutationRequiresLiveBrowserPermit() {
        final TestFixture fixture = fixture();
        assertEquals(SecurityAdministrationStatus.SUCCESS,
                fixture.service.updateConflict(fixture.adminSession, INDEX_ID,
                        new CatalogConflictDescriptor("client", "alpha"),
                        new org.egothor.server.internal.authorization.ConflictPolicy(true, "client", "alpha"))
                        .status());
        assertEquals(SecurityAdministrationStatus.FAILED,
                fixture.service.grantIndexAcl(fixture.adminSession, INDEX_ID, AclPrincipalKind.SUBJECT,
                        USER_ID, IndexAclPermission.INDEX_SEARCH).status());
        final org.egothor.server.internal.authorization.SearchConflictAuthority authority =
                new org.egothor.server.internal.authorization.SearchConflictAuthority(2);
        final org.egothor.server.internal.authorization.SearchBrowserBinding binding =
                new org.egothor.server.internal.authorization.SearchBrowserBinding(
                        "browser-admin", ADMIN_ID, NOW.plusSeconds(60));
        assertEquals(List.of(INDEX_ID), authority.selectAndReserve(binding,
                List.of(new org.egothor.server.internal.authorization.SearchConflictAuthority.Candidate(
                        INDEX_ID, "client", "alpha")), NOW, (candidate, at) -> true).targetIds());
        final org.egothor.server.internal.authorization.SearchConflictAuthority.PhysicalExecutionPermit permit =
                authority.physicalExecutionPermit(binding, fixture.catalog.requireIndex(INDEX_ID),
                        fixture.adminSession, NOW,
                        (candidate, at) -> true, (subject, at) -> true);
        final PhysicalIndexExecutionContext execution = new PhysicalIndexExecutionContext(
                org.egothor.server.internal.authorization.AuthorizationAuthenticationContext.unknown(),
                new org.egothor.server.internal.authorization.ConflictContext(Map.of("client", "alpha")),
                permit, "protected-admin-test");
        assertEquals(SecurityAdministrationStatus.SUCCESS,
                fixture.service.grantIndexAcl(fixture.adminSession, INDEX_ID, AclPrincipalKind.SUBJECT,
                        USER_ID, IndexAclPermission.INDEX_SEARCH, execution).status());
        authority.invalidate(binding);
        assertEquals(SecurityAdministrationStatus.FAILED,
                fixture.service.revokeIndexAcl(fixture.adminSession, INDEX_ID, AclPrincipalKind.SUBJECT,
                        USER_ID, IndexAclPermission.INDEX_SEARCH, execution).status());
    }

    private TestFixture fixture(final SecretProvider provider) {
        final SecretProviderRegistry registry = SecretProviderRegistry.defaults(name -> null);
        registry.register(provider);
        return fixture(registry, false);
    }

    private TestFixture fixtureWithDurableAudit() {
        return fixture(SecretProviderRegistry.testDefaults(name -> null, Map.of()), true);
    }

    private TestFixture fixture(final SecretProviderRegistry secretProviderRegistry) {
        return fixture(secretProviderRegistry, false);
    }

    private TestFixture fixture(
            final SecretProviderRegistry secretProviderRegistry,
            final boolean durableAudit) {
        final FileIdentityRepository identity = new FileIdentityRepository(temporaryDirectory);
        identity.initializeIfAbsent();
        identity.createRole(role("admin-role", List.of(
                IdentityPermission.AUDIT_READ,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.SERVER_ADMIN)));
        identity.createRole(role("user-role", List.of(IdentityPermission.INDEX_READ)));
        identity.createRole(role("audit-role", List.of(IdentityPermission.AUDIT_READ)));
        identity.createSubject(subject(ADMIN_ID, "Admin", List.of("admin-role")));
        identity.createSubject(subject(USER_ID, "User", List.of("user-role")));
        identity.createSubject(subject(OWNER_ID, "Owner", List.of("user-role")));
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(temporaryDirectory);
        catalog.initializeAndListIndexes();
        catalog.upsert(index());
        final IdentityRepositorySnapshot snapshot = identity.load();
        final SubjectSession adminSession = session(snapshot.subject(ADMIN_ID), Set.of(
                IdentityPermission.AUDIT_READ,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.SERVER_ADMIN));
        final SubjectSession userSession = session(snapshot.subject(USER_ID), Set.of(IdentityPermission.INDEX_READ));
        final ArrayList<SecurityAdministrationAuditEvent> events = new ArrayList<>();
        final SecurityAdministrationAuditSink durableSink = durableAudit
                ? SecurityAdministrationAuditBridge.regulated(temporaryDirectory, Clock.fixed(NOW, ZoneOffset.UTC))
                : event -> { };
        final SecurityAdministrationService service = new SecurityAdministrationService(
                identity,
                catalog,
                event -> {
                    events.add(event);
                    durableSink.record(event);
                },
                Clock.fixed(NOW, ZoneOffset.UTC),
                null,
                secretProviderRegistry,
                new MonitoredKeyImportService(temporaryDirectory.resolve("imports"), 1024L),
                new BoundedAuditReadService(temporaryDirectory),
                new org.egothor.server.internal.index.IndexSecurityMutationAccess(temporaryDirectory, catalog));
        return new TestFixture(identity, catalog, service, adminSession, userSession, events);
    }

    private static IdentityRoleRecord role(final String roleId, final List<IdentityPermission> permissions) {
        return new IdentityRoleRecord(roleId, true, "Role " + roleId, null, permissions);
    }

    private static ExternalIdentityBindingAdministrationRequest trustedProxyRequest(final String fingerprint) {
        return new ExternalIdentityBindingAdministrationRequest(
                "trusted-proxy-mtls",
                "MTLS_CLIENT_CERTIFICATE",
                "egothor-trusted-proxy-mtls-v1",
                null,
                "egothor-server",
                fingerprint,
                "trusted-reverse-proxy",
                fingerprint,
                NOW.toString(),
                null,
                "CERTIFICATE_VERIFIED",
                null,
                fingerprint,
                null);
    }

    private static ExternalEnrollmentPolicyAdministrationRequest externalEnrollmentPolicyRequest() {
        return new ExternalEnrollmentPolicyAdministrationRequest(
                "external-low-default",
                true,
                ExternalEnrollmentPolicyMode.PENDING_APPROVAL,
                "trusted-proxy-mtls",
                "trusted-proxy-mtls",
                "MTLS_CLIENT_CERTIFICATE",
                "egothor-trusted-proxy-mtls-v1",
                null,
                "egothor-server",
                "trusted-reverse-proxy",
                null,
                null,
                ExternalEnrollmentMatchMode.ANY,
                null,
                List.of("certificateFingerprint"),
                "domain-alpha",
                "PUBLIC",
                0,
                "LOW",
                0,
                List.of(),
                List.of(),
                List.of(),
                null,
                false,
                1440);
    }

    private static IdentityRoleRecord storedRole(
            final IdentityRepositorySnapshot snapshot,
            final String roleId) {
        for (final IdentityRoleRecord role : snapshot.roles()) {
            if (role.roleId().equals(roleId)) {
                return role;
            }
        }
        throw new AssertionError("Expected stored role was not found.");
    }

    private static IdentitySubjectRecord subject(
            final String subjectId,
            final String displayName,
            final List<String> roles) {
        return new IdentitySubjectRecord(
                subjectId,
                true,
                displayName,
                "Local subject",
                "domain-alpha",
                "SECRET",
                4,
                List.of("ALPHA", "BETA"),
                "APPROVED",
                3,
                roles,
                List.of(),
                List.of(),
                Map.of());
    }

    private static SubjectSession session(
            final IdentitySubjectRecord subject,
            final Set<IdentityPermission> permissions) {
        return new SubjectSession(
                "session-11111111-1111-1111-1111-111111111111",
                subject.subjectId(),
                subject.securityDomainId(),
                AuthenticationMethod.API_KEY,
                "api-key-provider",
                NOW,
                null,
                subject.maxClearanceLabel(),
                subject.maxClearanceRank(),
                subject.compartments(),
                subject.integrityLabel(),
                subject.integrityRank(),
                subject.roleIds(),
                subject.groupIds(),
                permissions);
    }

    private static CatalogIndexRecord index() {
        return new CatalogIndexRecord(
                INDEX_ID,
                "Finance Index",
                "indexes/" + INDEX_ID,
                ADMIN_ID,
                CatalogIndexState.CLOSED,
                null,
                "sha256:" + "0".repeat(64),
                security(),
                termHash(),
                new CatalogProfileRefs("audit-standard", "redaction-regulated", "leakage-disclosed"),
                List.of());
    }

    private static CatalogSecurityDescriptor security() {
        return new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor("PUBLIC", 1, List.of()),
                new CatalogIntegrityDescriptor("UNVERIFIED", 1, false, List.of()),
                new CatalogConflictDescriptor("none", "none"),
                IndexAuthorizationDescriptor.denyByDefault());
    }

    private static CatalogTermHashDerivationRef termHash() {
        return new CatalogTermHashDerivationRef(
                "termhash-v1",
                "DEFAULT_UNKEYED",
                1,
                "INDEX",
                null,
                true);
    }

    private static boolean aclEntryExists(
            final CatalogIndexRecord record,
            final AclPrincipalKind principalKind,
            final String principalId,
            final IndexAclPermission permission) {
        return record.security().authorization().aclEntries().stream().anyMatch(entry -> entry.principalKind()
                == principalKind
                && principalId.equals(entry.principalId())
                && entry.permissions().contains(permission));
    }

    private static AuthorizationLevelRegistry confidentialityRegistry(
            final AuthorizationLevelRecord... levels) {
        return levelRegistry(levels);
    }

    private static AuthorizationLevelRegistry integrityRegistry(
            final AuthorizationLevelRecord... levels) {
        return levelRegistry(levels);
    }

    private static AuthorizationLevelRegistry levelRegistry(
            final AuthorizationLevelRecord... levels) {
        final ArrayList<AuthorizationLevelRecord> allLevels = new ArrayList<>(levels.length + 1);
        allLevels.add(new AuthorizationLevelRecord(AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID, 0, true));
        allLevels.addAll(Arrays.asList(levels));
        return new AuthorizationLevelRegistry(allLevels);
    }

    private static void referenceIndexToKey(final IndexCatalogRegistry catalog, final String keyReferenceId) {
        catalog.updateIndex(INDEX_ID, record -> new CatalogIndexRecord(
                record.indexId(),
                record.displayName(),
                record.relativeStoragePath(),
                record.ownerSubjectId(),
                record.state(),
                record.offlineReason(),
                record.configFingerprint(),
                record.security(),
                new CatalogTermHashDerivationRef(
                        "termhash-keyed",
                        "HMAC_SHA256_TRUNC128",
                        1,
                        "INDEX",
                        keyReferenceId,
                        true),
                record.profileRefs(),
                record.pipelineRefs()));
    }

    private static int ownedKeyCount(
            final List<CatalogKeyReferenceRecord> keyReferences,
            final String ownerSubjectId,
            final String keyReferenceId) {
        int count = 0;
        for (final CatalogKeyReferenceRecord keyReference : keyReferences) {
            if (ownerSubjectId.equals(keyReference.ownerSubjectId())
                    && keyReferenceId.equals(keyReference.keyReferenceId())) {
                count++;
            }
        }
        return count;
    }

    private static void setOwnerOnlyDirectoryPermissions(final Path directory) throws Exception {
        if (Files.getFileAttributeView(directory, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null) {
            Files.setPosixFilePermissions(directory, Set.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE));
        }
    }

    private static void setOwnerOnlyFilePermissions(final Path file) throws Exception {
        if (Files.getFileAttributeView(file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null) {
            Files.setPosixFilePermissions(file, Set.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE));
        }
    }

    private record TestFixture(
            FileIdentityRepository identity,
            IndexCatalogRegistry catalog,
            SecurityAdministrationService service,
            SubjectSession adminSession,
            SubjectSession userSession,
            List<SecurityAdministrationAuditEvent> auditEvents) {
    }

    private static final class FailingImportProvider implements SecretProvider {

        @Override
        public KeyReferenceKind kind() {
            return KeyReferenceKind.TEST_IN_MEMORY;
        }

        @Override
        public KeyAvailability resolve(final String keyReferenceId, final KeyReference reference) {
            throw new UnsupportedOperationException("Counting import provider does not resolve keys.");
        }

        @Override
        public SecretLifecycleResult importSecret(
                final String keyReferenceId,
                final String algorithmId,
                final WipeableSecret secret) {
            return SecretLifecycleResult.failed(
                    keyReferenceId,
                    KeyReference.parse("memory:" + keyReferenceId),
                    SecretLifecycleDiagnostic.PROVIDER_REJECTED);
        }
    }

    private static final class CountingLifecycleProvider implements SecretProvider {

        private String returnedKeyReferenceId;
        private int generateCalls;
        private int importCalls;
        private int deleteCalls;

        @Override
        public KeyReferenceKind kind() {
            return KeyReferenceKind.TEST_IN_MEMORY;
        }

        @Override
        public KeyAvailability resolve(final String keyReferenceId, final KeyReference reference) {
            throw new UnsupportedOperationException("Counting lifecycle provider does not resolve keys.");
        }

        @Override
        public SecretLifecycleResult generate(final String keyReferenceId, final String algorithmId) {
            generateCalls++;
            return successFor(returnedKeyReferenceId == null ? keyReferenceId : returnedKeyReferenceId, algorithmId);
        }

        @Override
        public SecretLifecycleResult importSecret(
                final String keyReferenceId,
                final String algorithmId,
                final WipeableSecret secret) {
            importCalls++;
            return successFor(returnedKeyReferenceId == null ? keyReferenceId : returnedKeyReferenceId, algorithmId);
        }

        @Override
        public SecretLifecycleResult delete(final String keyReferenceId, final KeyReference reference) {
            deleteCalls++;
            return SecretLifecycleResult.success(keyReferenceId, reference, Map.of("providerState", "DELETED"));
        }

        private static SecretLifecycleResult successFor(final String keyReferenceId, final String algorithmId) {
            return SecretLifecycleResult.success(
                    keyReferenceId,
                    KeyReference.parse("memory:" + keyReferenceId),
                    Map.of("algorithmId", algorithmId, "providerState", "ACTIVE"));
        }
    }
}
