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

package org.egothor.server.internal.authorization;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.documentstore.security.BellLaPadulaPolicy;
import org.egothor.documentstore.security.BellLaPadulaReadRule;
import org.egothor.documentstore.security.BellLaPadulaWriteRule;
import org.egothor.documentstore.security.BibaPolicy;
import org.egothor.documentstore.security.BibaReadRule;
import org.egothor.documentstore.security.BibaWriteRule;
import org.egothor.documentstore.security.DocumentSecurityCompartmentRule;
import org.egothor.documentstore.security.DocumentSecurityCompartmentSet;
import org.egothor.documentstore.security.DocumentSecurityLevel;
import org.egothor.documentstore.security.DocumentSecurityObjectLabel;
import org.egothor.documentstore.security.DocumentSecurityPolicyDecision;
import org.egothor.documentstore.security.DocumentSecurityPolicyEvaluator;
import org.egothor.documentstore.security.DocumentSecurityPolicyReason;
import org.egothor.documentstore.security.DocumentSecuritySubjectContext;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogOfflineReason;
import org.egothor.server.internal.catalog.CatalogProfileRefs;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.CatalogTermHashDerivationRef;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityGroupRecord;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for the T7 internal index authorization evaluator.
 */
final class IndexAuthorizationServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-04T10:15:30Z");
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String OWNER_ID = "sub-22222222-2222-2222-2222-222222222222";
    private static final String ADMIN_ID = "sub-33333333-3333-3333-3333-333333333333";

    @TempDir
    private Path temporaryDirectory;

    /**
     * Verifies subject ACL entries allow and deny deterministically.
     */
    @Test
    void aclSubjectAllowAndDeny() {
        final IndexAuthorizationService service = new IndexAuthorizationService();
        final AuthorizationDecision allowed = service.authorize(request(
                session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of()),
                snapshot(subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                index(IndexAclPermission.INDEX_SEARCH, AclPrincipalKind.SUBJECT, SUBJECT_ID),
                IndexOperation.INDEX_SEARCH));
        final AuthorizationDecision denied = service.authorize(request(
                session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of()),
                snapshot(subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                index(IndexAclPermission.INDEX_READ_DOCUMENT, AclPrincipalKind.SUBJECT, OWNER_ID),
                IndexOperation.INDEX_SEARCH));

        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, allowed);
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.OPERATION_PERMISSION_DENIED, denied);
    }

    /**
     * Verifies group ACL entries allow and deny deterministically.
     */
    @Test
    void aclGroupAllowAndDeny() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession session = session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());
        final AuthorizationDecision allowed = new IndexAuthorizationService().authorize(request(
                session,
                snapshot,
                index(IndexAclPermission.INDEX_READ_DOCUMENT, AclPrincipalKind.GROUP, "team-alpha"),
                IndexOperation.INDEX_READ_DOCUMENT));
        final AuthorizationDecision denied = new IndexAuthorizationService().authorize(request(
                session,
                snapshot,
                index(IndexAclPermission.INDEX_READ_DOCUMENT, AclPrincipalKind.GROUP, "team-beta"),
                IndexOperation.INDEX_READ_DOCUMENT));

        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, allowed);
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.OPERATION_PERMISSION_DENIED, denied);
    }

    /**
     * Verifies role ACL entries allow and deny deterministically.
     */
    @Test
    void aclRoleAllowAndDeny() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession session = session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());

        assertDecision(
                AuthorizationOutcome.ALLOW,
                AuthorizationReasonCode.ALLOWED,
                new IndexAuthorizationService().authorize(request(
                        session,
                        snapshot,
                        index(IndexAclPermission.INDEX_SEARCH, AclPrincipalKind.ROLE, "reader-role"),
                        IndexOperation.INDEX_SEARCH)));
        assertDecision(
                AuthorizationOutcome.DENY,
                AuthorizationReasonCode.OPERATION_PERMISSION_DENIED,
                new IndexAuthorizationService().authorize(request(
                        session,
                        snapshot,
                        index(IndexAclPermission.INDEX_SEARCH, AclPrincipalKind.ROLE, "writer-role"),
                        IndexOperation.INDEX_SEARCH)));
    }

    /**
     * Verifies disabled ACL entries are ignored.
     */
    @Test
    void disabledAclEntryIgnored() {
        final AuthorizationDecision decision = new IndexAuthorizationService().authorize(request(
                session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of()),
                snapshot(subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                index(List.of(new IndexAclEntry(
                        AclPrincipalKind.SUBJECT,
                        SUBJECT_ID,
                        List.of(IndexAclPermission.INDEX_SEARCH),
                        false))),
                IndexOperation.INDEX_SEARCH));

        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.OPERATION_PERMISSION_DENIED, decision);
    }

    /**
     * Verifies owner and admin satisfy only the ACL/RBAC layer and never bypass BLP.
     */
    @Test
    void ownerAndAdminDoNotBypassBlp() {
        final IndexAuthorizationDescriptor descriptor = descriptor(
                List.of(),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                confidentiality(true, ConfidentialityReadRule.NO_READ_UP, ConfidentialityWriteRule.NO_WRITE_DOWN, 4),
                IntegrityPolicy.disabled(),
                ConflictPolicy.disabled());
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(OWNER_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession owner = session(OWNER_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());
        final SubjectSession admin = session(
                ADMIN_ID,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of(IdentityPermission.SERVER_ADMIN));

        assertDecision(
                AuthorizationOutcome.DENY,
                AuthorizationReasonCode.BLP_READ_DENIED,
                new IndexAuthorizationService().authorize(request(
                        owner,
                        snapshot(subject(OWNER_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                        index(descriptor),
                        IndexOperation.INDEX_SEARCH)));
        assertDecision(
                AuthorizationOutcome.DENY,
                AuthorizationReasonCode.BLP_READ_DENIED,
                new IndexAuthorizationService().authorize(request(
                        admin,
                        snapshot,
                        index(descriptor),
                        IndexOperation.INDEX_SEARCH)));
    }

    /**
     * Verifies admin does not bypass authentication acceptance policy.
     */
    @Test
    void adminDoesNotBypassAcceptedAuthenticationPolicy() {
        final AcceptedAuthenticationPolicy policy = new AcceptedAuthenticationPolicy(
                List.of("internal-sso"),
                List.of(),
                List.of(),
                List.of(),
                0,
                false,
                false,
                false,
                false,
                false);
        final SubjectSession admin = session(
                ADMIN_ID,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of(IdentityPermission.SERVER_ADMIN));

        assertDecision(
                AuthorizationOutcome.DENY,
                AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED,
                new IndexAuthorizationService().authorize(request(
                        admin,
                        snapshot(subject(ADMIN_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                        index(descriptor(
                                List.of(),
                                ExistenceHidingMode.REVEAL_DENIAL,
                                policy,
                                ConfidentialityPolicy.disabled(),
                                IntegrityPolicy.disabled(),
                                ConflictPolicy.disabled())),
                        IndexOperation.INDEX_MANAGE)));
    }

    /**
     * Verifies owner does not bypass authentication acceptance policy.
     */
    @Test
    void ownerDoesNotBypassAcceptedAuthenticationPolicy() {
        final AcceptedAuthenticationPolicy policy = new AcceptedAuthenticationPolicy(
                List.of("internal-sso"),
                List.of(),
                List.of(),
                List.of(),
                0,
                false,
                false,
                false,
                false,
                false);
        final SubjectSession owner = session(OWNER_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());

        assertDecision(
                AuthorizationOutcome.DENY,
                AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED,
                new IndexAuthorizationService().authorize(request(
                        owner,
                        snapshot(subject(OWNER_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                        index(descriptor(
                                List.of(),
                                ExistenceHidingMode.REVEAL_DENIAL,
                                policy,
                                ConfidentialityPolicy.disabled(),
                                IntegrityPolicy.disabled(),
                                ConflictPolicy.disabled())),
                        IndexOperation.INDEX_SEARCH)));
    }

    /**
     * Verifies administrative permissions do not grant data-plane operations.
     */
    @Test
    void administrativePermissionsDoNotGrantDataPlaneOperations() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(ADMIN_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final List<IdentityPermission> administrativePermissions = List.of(
                IdentityPermission.SERVER_ADMIN,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE);
        final List<IndexOperation> dataPlaneOperations = List.of(
                IndexOperation.INDEX_SEARCH,
                IndexOperation.INDEX_READ_METADATA,
                IndexOperation.INDEX_READ_DOCUMENT,
                IndexOperation.INDEX_ADD_DOCUMENT,
                IndexOperation.INDEX_UPDATE_DOCUMENT,
                IndexOperation.INDEX_DELETE_DOCUMENT);
        final IndexAuthorizationService service = new IndexAuthorizationService();
        final CatalogIndexRecord unrestrictedIndex = index(List.of(), ExistenceHidingMode.REVEAL_DENIAL);

        for (final IdentityPermission permission : administrativePermissions) {
            final SubjectSession administrativeSession = session(
                    ADMIN_ID,
                    List.of("reader-role"),
                    List.of("team-alpha"),
                    Set.of(permission));
            for (final IndexOperation operation : dataPlaneOperations) {
                assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.OPERATION_PERMISSION_DENIED,
                        service.authorize(request(
                                administrativeSession,
                                snapshot,
                                unrestrictedIndex,
                                operation)));
            }
            assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.DELETE_BY_QUERY_PERMISSION_REQUIRED,
                    service.authorize(request(
                            administrativeSession,
                            snapshot,
                            unrestrictedIndex,
                            IndexOperation.INDEX_DELETE_BY_QUERY)));
        }
    }

    /**
     * Verifies administrative operations still work for administrative permissions.
     */
    @Test
    void administrativeOperationsRemainAllowed() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(ADMIN_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession indexManager = session(
                ADMIN_ID,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of(IdentityPermission.INDEX_MANAGE));
        final List<IndexOperation> managementOperations = List.of(
                IndexOperation.INDEX_OPEN,
                IndexOperation.INDEX_CLOSE,
                IndexOperation.INDEX_ARCHIVE,
                IndexOperation.INDEX_DELETE_INDEX,
                IndexOperation.INDEX_RESTORE,
                IndexOperation.INDEX_MANAGE,
                IndexOperation.INDEX_CONFIGURE_PIPELINE,
                IndexOperation.INDEX_READ_DIAGNOSTICS,
                IndexOperation.INDEX_EXPORT_SUPPORT_BUNDLE);
        final IndexAuthorizationService service = new IndexAuthorizationService();
        final CatalogIndexRecord unrestrictedIndex = index(List.of(), ExistenceHidingMode.REVEAL_DENIAL);

        for (final IndexOperation operation : managementOperations) {
            assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ADMIN_ALLOWED,
                    service.authorize(request(
                            indexManager,
                            snapshot,
                            unrestrictedIndex,
                            operation)));
        }
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ADMIN_ALLOWED,
                service.authorize(request(
                        session(ADMIN_ID, List.of("reader-role"), List.of("team-alpha"),
                                Set.of(IdentityPermission.SECURITY_ADMIN)),
                        snapshot,
                        unrestrictedIndex,
                        IndexOperation.INDEX_CONFIGURE_SECURITY)));
    }

    /**
     * Verifies accepted-authentication policy checks provider id, kind, MFA, development provider, and public provider.
     */
    @Test
    void acceptedAuthenticationPolicyDenials() {
        final SubjectSession session = session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final AcceptedAuthenticationPolicy internalSso = new AcceptedAuthenticationPolicy(
                List.of("internal-sso"),
                List.of("sso-kind"),
                List.of(AuthenticationMethod.EXTERNAL_EVIDENCE),
                List.of("oidc-normalized-v1"),
                2,
                true,
                false,
                true,
                true,
                false);
        final CatalogIndexRecord index = index(descriptor(
                List.of(acl(AclPrincipalKind.SUBJECT, SUBJECT_ID, IndexAclPermission.INDEX_SEARCH, true)),
                ExistenceHidingMode.REVEAL_DENIAL,
                internalSso,
                ConfidentialityPolicy.disabled(),
                IntegrityPolicy.disabled(),
                ConflictPolicy.disabled()));

        assertReason(AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED, authorizeWithAuthContext(
                session,
                snapshot,
                index,
                authContext("sso-kind", "oidc-normalized-v1", 2, true, false, true, false, false)));
        assertReason(AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED, authorizeWithAuthContext(
                sessionWithProvider("internal-sso", AuthenticationMethod.EXTERNAL_EVIDENCE),
                snapshot,
                index,
                authContext("wrong-kind", "oidc-normalized-v1", 2, true, false, true, false, false)));
        assertReason(AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED, authorizeWithAuthContext(
                sessionWithProvider("internal-sso", AuthenticationMethod.EXTERNAL_EVIDENCE),
                snapshot,
                index,
                authContext("sso-kind", "oidc-normalized-v1", 2, false, false, true, false, false)));
        assertReason(AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED, authorizeWithAuthContext(
                sessionWithProvider("internal-sso", AuthenticationMethod.EXTERNAL_EVIDENCE),
                snapshot,
                index,
                authContext("sso-kind", "oidc-normalized-v1", 2, true, true, true, false, false)));
        assertReason(AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED, authorizeWithAuthContext(
                sessionWithProvider("internal-sso", AuthenticationMethod.EXTERNAL_EVIDENCE),
                snapshot,
                index,
                authContext("sso-kind", "oidc-normalized-v1", 2, true, false, true, true, false)));
        assertReason(AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED, authorizeWithAuthContext(
                sessionWithProvider("internal-sso", AuthenticationMethod.API_KEY),
                snapshot,
                index,
                authContext("sso-kind", "oidc-normalized-v1", 2, true, false, true, false, false)));
        assertReason(AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED, authorizeWithAuthContext(
                sessionWithProvider("internal-sso", AuthenticationMethod.EXTERNAL_EVIDENCE),
                snapshot,
                index,
                authContext("sso-kind", null, 2, true, false, true, false, false)));
        assertReason(AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED, authorizeWithAuthContext(
                sessionWithProvider("internal-sso", AuthenticationMethod.EXTERNAL_EVIDENCE),
                snapshot,
                index,
                authContext("sso-kind", "saml-normalized-v1", 2, true, false, true, false, false)));
        assertReason(AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED, authorizeWithAuthContext(
                sessionWithProvider("internal-sso", AuthenticationMethod.EXTERNAL_EVIDENCE),
                snapshot,
                index,
                authContext("sso-kind", "oidc-normalized-v1", 2, true, false, false, false, false)));
    }

    /**
     * Verifies an index requiring internal SSO denies a public provider session.
     */
    @Test
    void internalSsoIndexDeniesPublicProviderSession() {
        final AcceptedAuthenticationPolicy policy = new AcceptedAuthenticationPolicy(
                List.of(),
                List.of("internal-sso"),
                List.of(AuthenticationMethod.EXTERNAL_EVIDENCE),
                List.of(),
                0,
                false,
                false,
                true,
                true,
                false);
        final AuthorizationDecision decision = authorizeWithAuthContext(
                sessionWithProvider("public-provider", AuthenticationMethod.EXTERNAL_EVIDENCE),
                snapshot(subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                index(descriptor(
                        List.of(acl(AclPrincipalKind.SUBJECT, SUBJECT_ID, IndexAclPermission.INDEX_SEARCH, true)),
                        ExistenceHidingMode.REVEAL_DENIAL,
                        policy,
                        ConfidentialityPolicy.disabled(),
                        IntegrityPolicy.disabled(),
                        ConflictPolicy.disabled())),
                authContext("public-social", null, 0, false, false, true, true, false));

        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED, decision);
    }

    /**
     * Verifies service-only accepted-authentication policy.
     */
    @Test
    void acceptedAuthenticationServiceOnlyPolicy() {
        final AcceptedAuthenticationPolicy policy = new AcceptedAuthenticationPolicy(
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                0,
                false,
                false,
                false,
                false,
                true);
        final CatalogIndexRecord index = index(descriptor(
                List.of(acl(AclPrincipalKind.SUBJECT, SUBJECT_ID, IndexAclPermission.INDEX_SEARCH, true)),
                ExistenceHidingMode.REVEAL_DENIAL,
                policy,
                ConfidentialityPolicy.disabled(),
                IntegrityPolicy.disabled(),
                ConflictPolicy.disabled()));
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());

        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED,
                authorizeWithAuthContext(
                        session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of()),
                        snapshot,
                        index,
                        authContext("api-key", null, 0, false, false, true, false, false)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED,
                authorizeWithAuthContext(
                        session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of()),
                        snapshot,
                        index,
                        authContext("api-key", null, 0, false, false, true, false, true)));
    }

    /**
     * Verifies Bell-LaPadula read rules.
     */
    @Test
    void bellLaPadulaReadRules() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession high = session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());
        final SubjectSession low = sessionWithClearance(SUBJECT_ID, 1, List.of("finance", "regulated"));

        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, new IndexAuthorizationService()
                .authorize(request(high, snapshot, blpIndex(ConfidentialityReadRule.NO_READ_UP, 2), IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_READ_DENIED, new IndexAuthorizationService()
                .authorize(request(low, snapshot, blpIndex(ConfidentialityReadRule.NO_READ_UP, 2), IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, new IndexAuthorizationService()
                .authorize(request(high, snapshot, blpIndex(ConfidentialityReadRule.SAME_LEVEL_READ, 3), IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_READ_DENIED, new IndexAuthorizationService()
                .authorize(request(high, snapshot, blpIndex(ConfidentialityReadRule.SAME_LEVEL_READ, 2), IndexOperation.INDEX_SEARCH)));
    }

    /**
     * Verifies Bell-LaPadula fail-closed variants.
     */
    @Test
    void bellLaPadulaFailClosedVariants() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession session = session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());

        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_READ_DENIED,
                new IndexAuthorizationService().authorize(request(
                        session,
                        snapshot,
                        blpIndex(ConfidentialityReadRule.READ_DISABLED, 1),
                        IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_WRITE_DENIED,
                authorizeWrite(session, snapshot, ConfidentialityWriteRule.WRITE_DISABLED, 3, 3, true));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_WRITE_DENIED,
                authorizeWrite(session, snapshot, ConfidentialityWriteRule.NO_WRITE_DOWN, 3, null, false));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_READ_DENIED,
                new IndexAuthorizationService().authorize(request(
                        sessionWithClearance(SUBJECT_ID, 3, List.of("finance")),
                        snapshot,
                        blpIndex(ConfidentialityReadRule.NO_READ_UP, 2),
                        IndexOperation.INDEX_SEARCH)));
    }

    /**
     * Verifies Bell-LaPadula write rules and explicit source context handling.
     */
    @Test
    void bellLaPadulaWriteRules() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession session = session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());

        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, authorizeWrite(
                session,
                snapshot,
                ConfidentialityWriteRule.NO_WRITE_DOWN,
                2,
                1,
                false));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_WRITE_DENIED, authorizeWrite(
                session,
                snapshot,
                ConfidentialityWriteRule.NO_WRITE_DOWN,
                2,
                3,
                false));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, authorizeWrite(
                session,
                snapshot,
                ConfidentialityWriteRule.SAME_LEVEL_WRITE,
                3,
                3,
                false));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_WRITE_DENIED, authorizeWrite(
                session,
                snapshot,
                ConfidentialityWriteRule.SAME_LEVEL_WRITE,
                4,
                4,
                false));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_WRITE_DENIED, authorizeWrite(
                session,
                snapshot,
                ConfidentialityWriteRule.TRUSTED_WRITE_ONLY,
                3,
                3,
                false));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, authorizeWrite(
                session,
                snapshot,
                ConfidentialityWriteRule.TRUSTED_WRITE_ONLY,
                3,
                3,
                true));
    }

    /**
     * Verifies Biba read and write rule variants.
     */
    @Test
    void bibaReadAndWriteRules() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession highIntegrity = session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());
        final SubjectSession lowIntegrity = sessionWithIntegrity(SUBJECT_ID, 1);

        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_READ_DENIED, authorizeBibaRead(
                highIntegrity,
                snapshot,
                IntegrityReadRule.NO_READ_DOWN,
                1));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, authorizeBibaRead(
                lowIntegrity,
                snapshot,
                IntegrityReadRule.NO_READ_DOWN,
                2));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, authorizeBibaRead(
                highIntegrity,
                snapshot,
                IntegrityReadRule.SAME_LEVEL_READ,
                2));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_READ_DENIED, authorizeBibaRead(
                lowIntegrity,
                snapshot,
                IntegrityReadRule.SAME_LEVEL_READ,
                2));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_WRITE_DENIED, authorizeBibaWrite(
                lowIntegrity,
                snapshot,
                IntegrityWriteRule.NO_WRITE_UP,
                2,
                true,
                "trusted-ingest"));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, authorizeBibaWrite(
                highIntegrity,
                snapshot,
                IntegrityWriteRule.SAME_LEVEL_WRITE,
                2,
                true,
                "trusted-ingest"));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_WRITE_DENIED, authorizeBibaWrite(
                highIntegrity,
                snapshot,
                IntegrityWriteRule.TRUSTED_WRITE_ONLY,
                2,
                false,
                "trusted-ingest"));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_WRITE_DENIED, authorizeBibaWrite(
                highIntegrity,
                snapshot,
                IntegrityWriteRule.NO_WRITE_UP,
                2,
                false,
                "trusted-ingest"));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_WRITE_DENIED, authorizeBibaWrite(
                highIntegrity,
                snapshot,
                IntegrityWriteRule.NO_WRITE_UP,
                2,
                true,
                "untrusted"));
    }

    /**
     * Verifies additional Biba rule variants and allow cases.
     */
    @Test
    void bibaAdditionalRuleVariants() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession highIntegrity = session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());
        final SubjectSession lowIntegrity = sessionWithIntegrity(SUBJECT_ID, 1);

        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, authorizeBibaRead(
                highIntegrity,
                snapshot,
                IntegrityReadRule.READ_UNRESTRICTED,
                1));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_WRITE_DENIED, authorizeBibaWrite(
                highIntegrity,
                snapshot,
                IntegrityWriteRule.WRITE_DISABLED,
                2,
                true,
                "trusted-ingest"));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, authorizeBibaWrite(
                highIntegrity,
                snapshot,
                IntegrityWriteRule.NO_WRITE_UP,
                2,
                true,
                "trusted-ingest"));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_WRITE_DENIED, authorizeBibaWrite(
                lowIntegrity,
                snapshot,
                IntegrityWriteRule.SAME_LEVEL_WRITE,
                2,
                true,
                "trusted-ingest"));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, authorizeBibaWrite(
                highIntegrity,
                snapshot,
                IntegrityWriteRule.TRUSTED_WRITE_ONLY,
                2,
                true,
                "trusted-ingest"));
    }

    /**
     * Verifies representative T7 outcomes match the shared K11c policy boundary.
     */
    @Test
    void sharedPolicyBoundaryMatchesRepresentativeT7Semantics() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession defaultSession = session(
                SUBJECT_ID,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of());
        final SubjectSession lowClearance = sessionWithClearance(
                SUBJECT_ID,
                1,
                List.of("finance", "regulated"));
        final SubjectSession missingCompartment = sessionWithClearance(
                SUBJECT_ID,
                3,
                List.of("finance"));
        final SubjectSession lowIntegrity = sessionWithIntegrity(SUBJECT_ID, 1);
        final BellLaPadulaPolicy confidentialityPolicy = new BellLaPadulaPolicy(
                true,
                BellLaPadulaReadRule.NO_READ_UP,
                BellLaPadulaWriteRule.NO_WRITE_DOWN,
                DocumentSecurityCompartmentRule.REQUIRE_ALL);
        final BibaPolicy integrityPolicy = new BibaPolicy(
                true,
                BibaReadRule.NO_READ_DOWN,
                BibaWriteRule.NO_WRITE_UP,
                true,
                List.of("trusted-ingest"));

        assertSharedMatchesT7(
                new IndexAuthorizationService().authorize(request(
                        defaultSession,
                        snapshot,
                        blpIndex(ConfidentialityReadRule.NO_READ_UP, 2),
                        IndexOperation.INDEX_SEARCH)),
                DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaRead(
                        sharedSubject(3, List.of("finance", "regulated"), 2, false, false, null),
                        sharedObject(2, List.of("finance", "regulated"), 2),
                        confidentialityPolicy));
        assertSharedMatchesT7(
                new IndexAuthorizationService().authorize(request(
                        lowClearance,
                        snapshot,
                        blpIndex(ConfidentialityReadRule.NO_READ_UP, 2),
                        IndexOperation.INDEX_SEARCH)),
                DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaRead(
                        sharedSubject(1, List.of("finance", "regulated"), 2, false, false, null),
                        sharedObject(2, List.of("finance", "regulated"), 2),
                        confidentialityPolicy));
        final AuthorizationDecision compartmentDenied = new IndexAuthorizationService().authorize(request(
                missingCompartment,
                snapshot,
                blpIndex(ConfidentialityReadRule.NO_READ_UP, 2),
                IndexOperation.INDEX_SEARCH));
        final DocumentSecurityPolicyDecision sharedCompartmentDenied =
                DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaRead(
                        sharedSubject(3, List.of("finance"), 2, false, false, null),
                        sharedObject(2, List.of("finance", "regulated"), 2),
                        confidentialityPolicy);
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_READ_DENIED, compartmentDenied);
        assertEquals(DocumentSecurityPolicyReason.BELL_LAPADULA_COMPARTMENT_DENIED,
                sharedCompartmentDenied.reason());
        assertSharedMatchesT7(compartmentDenied, sharedCompartmentDenied);
        assertSharedMatchesT7(
                authorizeWrite(defaultSession, snapshot, ConfidentialityWriteRule.NO_WRITE_DOWN, 2, 1, false),
                DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaWrite(
                        sharedSubject(3, List.of("finance", "regulated"), 2, false, false, null),
                        sharedObject(2, List.of("finance", "regulated"), 2),
                        1,
                        confidentialityPolicy));
        assertSharedMatchesT7(
                authorizeWrite(defaultSession, snapshot, ConfidentialityWriteRule.NO_WRITE_DOWN, 2, 3, false),
                DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaWrite(
                        sharedSubject(3, List.of("finance", "regulated"), 2, false, false, null),
                        sharedObject(2, List.of("finance", "regulated"), 2),
                        3,
                        confidentialityPolicy));
        assertSharedMatchesT7(
                authorizeBibaRead(defaultSession, snapshot, IntegrityReadRule.NO_READ_DOWN, 1),
                DocumentSecurityPolicyEvaluator.evaluateBibaRead(
                        sharedSubject(3, List.of("finance", "regulated"), 2, false, false, null),
                        sharedObject(2, List.of("finance", "regulated"), 1),
                        integrityPolicy));
        assertSharedMatchesT7(
                authorizeBibaRead(lowIntegrity, snapshot, IntegrityReadRule.NO_READ_DOWN, 2),
                DocumentSecurityPolicyEvaluator.evaluateBibaRead(
                        sharedSubject(3, List.of("finance", "regulated"), 1, false, false, null),
                        sharedObject(2, List.of("finance", "regulated"), 2),
                        integrityPolicy));
        assertSharedMatchesT7(
                authorizeBibaWrite(defaultSession, snapshot, IntegrityWriteRule.NO_WRITE_UP, 2, true,
                        "trusted-ingest"),
                DocumentSecurityPolicyEvaluator.evaluateBibaWrite(
                        sharedSubject(3, List.of("finance", "regulated"), 2, true, true,
                                "trusted-ingest"),
                        sharedObject(2, List.of("finance", "regulated"), 2),
                        integrityPolicy));
        assertSharedMatchesT7(
                authorizeBibaWrite(lowIntegrity, snapshot, IntegrityWriteRule.NO_WRITE_UP, 2, true,
                        "trusted-ingest"),
                DocumentSecurityPolicyEvaluator.evaluateBibaWrite(
                        sharedSubject(3, List.of("finance", "regulated"), 1, true, true,
                                "trusted-ingest"),
                        sharedObject(2, List.of("finance", "regulated"), 2),
                        integrityPolicy));
    }

    /**
     * Verifies owner and admin do not bypass Biba.
     */
    @Test
    void ownerAndAdminDoNotBypassBiba() {
        final CatalogIndexRecord protectedIndex = bibaIndex(
                IntegrityReadRule.READ_UNRESTRICTED,
                IntegrityWriteRule.NO_WRITE_UP,
                4,
                false,
                List.of());
        final SubjectSession owner = session(OWNER_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());
        final SubjectSession admin = session(
                ADMIN_ID,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of(IdentityPermission.SERVER_ADMIN));

        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_WRITE_DENIED,
                new IndexAuthorizationService().authorize(request(
                        owner,
                        snapshot(subject(OWNER_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                        protectedIndex,
                        IndexOperation.INDEX_ADD_DOCUMENT)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_WRITE_DENIED,
                new IndexAuthorizationService().authorize(request(
                        admin,
                        snapshot(subject(ADMIN_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                        protectedIndex,
                        IndexOperation.INDEX_ADD_DOCUMENT)));
    }

    /**
     * Verifies Chinese Wall decisions and returned conflict updates.
     */
    @Test
    void chineseWallPolicy() {
        final CatalogIndexRecord index = conflictIndex("client", "finance");
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession session = session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());

        final AuthorizationDecision first = new IndexAuthorizationService().authorize(request(
                session,
                snapshot,
                index,
                IndexOperation.INDEX_SEARCH,
                ConflictContext.empty()));
        final AuthorizationDecision same = new IndexAuthorizationService().authorize(request(
                session,
                snapshot,
                index,
                IndexOperation.INDEX_SEARCH,
                new ConflictContext(Map.of("client", "finance"))));
        final AuthorizationDecision different = new IndexAuthorizationService().authorize(request(
                session,
                snapshot,
                index,
                IndexOperation.INDEX_SEARCH,
                new ConflictContext(Map.of("client", "health"))));

        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, first);
        assertNotNull(first.conflictStateUpdate());
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, same);
        assertNull(same.conflictStateUpdate());
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.CHINESE_WALL_DENIED, different);
    }

    /**
     * Verifies owner and admin do not bypass Chinese Wall conflict denial.
     */
    @Test
    void ownerAndAdminDoNotBypassChineseWall() {
        final CatalogIndexRecord index = conflictIndex("client", "finance");

        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.CHINESE_WALL_DENIED,
                new IndexAuthorizationService().authorize(request(
                        session(OWNER_ID, List.of("reader-role"), List.of("team-alpha"), Set.of()),
                        snapshot(subject(OWNER_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                        index,
                        IndexOperation.INDEX_SEARCH,
                        new ConflictContext(Map.of("client", "health")))));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.CHINESE_WALL_DENIED,
                new IndexAuthorizationService().authorize(request(
                        session(ADMIN_ID, List.of("reader-role"), List.of("team-alpha"),
                                Set.of(IdentityPermission.SERVER_ADMIN)),
                        snapshot(subject(ADMIN_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                        index,
                        IndexOperation.INDEX_SEARCH,
                        new ConflictContext(Map.of("client", "health")))));
    }

    /**
     * Verifies Bell-LaPadula and Biba can be enabled together and are conjunctive.
     */
    @Test
    void combinedConfidentialityAndIntegrityPoliciesAreConjunctive() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession session = session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());

        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, new IndexAuthorizationService()
                .authorize(request(session, snapshot, combinedIndex(2, 2), IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, new IndexAuthorizationService()
                .authorize(request(session, snapshot, combinedIndex(2, 4), IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_READ_DENIED, new IndexAuthorizationService()
                .authorize(request(session, snapshot, combinedIndex(4, 2), IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_READ_DENIED, new IndexAuthorizationService()
                .authorize(request(session, snapshot, combinedIndex(2, 1), IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_READ_DENIED, new IndexAuthorizationService()
                .authorize(request(session, snapshot, combinedIndex(4, 1), IndexOperation.INDEX_SEARCH)));
    }

    /**
     * Verifies owner and admin do not bypass combined confidentiality and integrity policies.
     */
    @Test
    void ownerAndAdminDoNotBypassCombinedPolicies() {
        final SubjectSession owner = session(OWNER_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());
        final SubjectSession admin = session(
                ADMIN_ID,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of(IdentityPermission.SERVER_ADMIN));

        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_READ_DENIED,
                new IndexAuthorizationService().authorize(request(
                        owner,
                        snapshot(subject(OWNER_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                        combinedIndex(4, 2),
                        IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_READ_DENIED,
                new IndexAuthorizationService().authorize(request(
                        admin,
                        snapshot(subject(ADMIN_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                        combinedIndex(2, 1),
                        IndexOperation.INDEX_SEARCH)));
    }

    /**
     * Verifies level registries enforce mandatory enabled ANONYMOUS at the lowest rank.
     */
    @Test
    void levelRegistriesRequireAnonymousLowestLevel() {
        assertThrows(ServerCatalogFormatException.class, () -> new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord("PUBLIC", 1, true))));
        assertThrows(ServerCatalogFormatException.class, () -> new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord(AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID, 1, true))));
        assertThrows(ServerCatalogFormatException.class, () -> new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord(AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID, 0, false))));
        assertThrows(ServerCatalogFormatException.class, () -> AuthorizationLevelRegistry
                .defaultConfidentiality()
                .without(AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID));
    }

    /**
     * Verifies custom level registries are honored independently for both axes.
     */
    @Test
    void customLevelRegistriesAreHonoredIndependently() {
        final AuthorizationLevelRegistry confidentialityRegistry = new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord(AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID, 0, true),
                new AuthorizationLevelRecord("CUSTOM_LOW_CONF", 1, true),
                new AuthorizationLevelRecord("CUSTOM_HIGH_CONF", 5, true)));
        final AuthorizationLevelRegistry integrityRegistry = new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord(AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID, 0, true),
                new AuthorizationLevelRecord("CUSTOM_LOW_INTEGRITY", 1, true),
                new AuthorizationLevelRecord("CUSTOM_HIGH_INTEGRITY", 5, true)));
        final CatalogIndexRecord index = index(descriptor(
                List.of(acl(AclPrincipalKind.SUBJECT, SUBJECT_ID, IndexAclPermission.INDEX_SEARCH, true)),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                confidentialityRegistry,
                integrityRegistry,
                new ConfidentialityPolicy(
                        true,
                        ConfidentialityReadRule.NO_READ_UP,
                        ConfidentialityWriteRule.NO_WRITE_DOWN,
                        CompartmentRule.REQUIRE_ALL,
                        "CUSTOM_HIGH_CONF",
                        99,
                        List.of("finance", "regulated")),
                new IntegrityPolicy(
                        true,
                        IntegrityReadRule.NO_READ_DOWN,
                        IntegrityWriteRule.NO_WRITE_UP,
                        "CUSTOM_LOW_INTEGRITY",
                        99,
                        false,
                        List.of()),
                ConflictPolicy.disabled()));
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());

        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, new IndexAuthorizationService()
                .authorize(request(
                        sessionWithLevels("CUSTOM_HIGH_CONF", 5, "CUSTOM_LOW_INTEGRITY", 1),
                        snapshot,
                        index,
                        IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BLP_READ_DENIED, new IndexAuthorizationService()
                .authorize(request(
                        sessionWithLevels("CUSTOM_LOW_CONF", 1, "CUSTOM_LOW_INTEGRITY", 1),
                        snapshot,
                        index,
                        IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_READ_DENIED, new IndexAuthorizationService()
                .authorize(request(
                        sessionWithLevels("CUSTOM_HIGH_CONF", 5, "CUSTOM_HIGH_INTEGRITY", 5),
                        snapshot,
                        index,
                        IndexOperation.INDEX_SEARCH)));
    }

    /**
     * Verifies missing confidentiality levels resolve to ANONYMOUS without changing integrity resolution.
     */
    @Test
    void missingConfidentialityLevelFallsBackToAnonymousOnlyOnConfidentialityAxis() {
        final AuthorizationLevelRegistry confidentialityRegistry =
                AuthorizationLevelRegistry.defaultConfidentiality().without("SECRET");
        final CatalogIndexRecord index = index(descriptor(
                List.of(acl(AclPrincipalKind.SUBJECT, SUBJECT_ID, IndexAclPermission.INDEX_SEARCH, true)),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                confidentialityRegistry,
                AuthorizationLevelRegistry.defaultIntegrity(),
                new ConfidentialityPolicy(
                        true,
                        ConfidentialityReadRule.NO_READ_UP,
                        ConfidentialityWriteRule.NO_WRITE_DOWN,
                        CompartmentRule.REQUIRE_ALL,
                        "SECRET",
                        4,
                        List.of("finance", "regulated")),
                new IntegrityPolicy(
                        true,
                        IntegrityReadRule.NO_READ_DOWN,
                        IntegrityWriteRule.NO_WRITE_UP,
                        "APPROVED",
                        3,
                        false,
                        List.of()),
                ConflictPolicy.disabled()));

        final AuthorizationDecision decision = new IndexAuthorizationService().authorize(request(
                sessionWithLevels("PUBLIC", 1, "REVIEWED", 2),
                snapshot(subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                index,
                IndexOperation.INDEX_SEARCH));

        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, decision);
        assertTrue(decision.redactedDecisionRecord().contains("-lf-yes"));
    }

    /**
     * Verifies missing integrity levels resolve to ANONYMOUS without changing confidentiality resolution.
     */
    @Test
    void missingIntegrityLevelFallsBackToAnonymousOnlyOnIntegrityAxis() {
        final AuthorizationLevelRegistry integrityRegistry =
                AuthorizationLevelRegistry.defaultIntegrity().without("APPROVED");
        final CatalogIndexRecord index = index(descriptor(
                List.of(acl(AclPrincipalKind.SUBJECT, SUBJECT_ID, IndexAclPermission.INDEX_SEARCH, true)),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                AuthorizationLevelRegistry.defaultConfidentiality(),
                integrityRegistry,
                confidentiality(true, ConfidentialityReadRule.NO_READ_UP, ConfidentialityWriteRule.NO_WRITE_DOWN, 2),
                new IntegrityPolicy(
                        true,
                        IntegrityReadRule.NO_READ_DOWN,
                        IntegrityWriteRule.NO_WRITE_UP,
                        "APPROVED",
                        3,
                        false,
                        List.of()),
                ConflictPolicy.disabled()));

        final AuthorizationDecision decision = new IndexAuthorizationService().authorize(request(
                sessionWithLevels("CONFIDENTIAL", 3, "REVIEWED", 2),
                snapshot(subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                index,
                IndexOperation.INDEX_SEARCH));

        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_READ_DENIED, decision);
        assertTrue(decision.redactedDecisionRecord().contains("-lf-yes"));
    }

    /**
     * Verifies removing custom levels causes only affected axis references to resolve as ANONYMOUS.
     */
    @Test
    void removedCustomLevelsResolveToAnonymousByAxis() {
        final AuthorizationLevelRegistry confidentialityRegistry = new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord(AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID, 0, true),
                new AuthorizationLevelRecord("PUBLIC", 1, true),
                new AuthorizationLevelRecord("CUSTOM_CONF", 6, true))).without("CUSTOM_CONF");
        final AuthorizationLevelRegistry integrityRegistry = new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord(AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID, 0, true),
                new AuthorizationLevelRecord("REVIEWED", 2, true),
                new AuthorizationLevelRecord("CUSTOM_INTEGRITY", 6, true))).without("CUSTOM_INTEGRITY");
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());

        assertEquals(0, confidentialityRegistry.resolveRank("CUSTOM_CONF"));
        assertEquals(0, integrityRegistry.resolveRank("CUSTOM_INTEGRITY"));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, new IndexAuthorizationService()
                .authorize(request(
                        sessionWithLevels("PUBLIC", 1, AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID, 0),
                        snapshot,
                        index(descriptor(
                                List.of(acl(
                                        AclPrincipalKind.SUBJECT,
                                        SUBJECT_ID,
                                        IndexAclPermission.INDEX_SEARCH,
                                        true)),
                                ExistenceHidingMode.REVEAL_DENIAL,
                                AcceptedAuthenticationPolicy.unrestricted(),
                                confidentialityRegistry,
                                AuthorizationLevelRegistry.defaultIntegrity(),
                                new ConfidentialityPolicy(
                                        true,
                                        ConfidentialityReadRule.NO_READ_UP,
                                        ConfidentialityWriteRule.NO_WRITE_DOWN,
                                        CompartmentRule.REQUIRE_ALL,
                                        "CUSTOM_CONF",
                                        6,
                                        List.of("finance", "regulated")),
                                IntegrityPolicy.disabled(),
                                ConflictPolicy.disabled())),
                        IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.BIBA_READ_DENIED, new IndexAuthorizationService()
                .authorize(request(
                        sessionWithLevels(
                                AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID,
                                0,
                                "REVIEWED",
                                2),
                        snapshot,
                        index(descriptor(
                                List.of(acl(
                                        AclPrincipalKind.SUBJECT,
                                        SUBJECT_ID,
                                        IndexAclPermission.INDEX_SEARCH,
                                        true)),
                                ExistenceHidingMode.REVEAL_DENIAL,
                                AcceptedAuthenticationPolicy.unrestricted(),
                                AuthorizationLevelRegistry.defaultConfidentiality(),
                                integrityRegistry,
                                ConfidentialityPolicy.disabled(),
                                new IntegrityPolicy(
                                        true,
                                        IntegrityReadRule.NO_READ_DOWN,
                                        IntegrityWriteRule.NO_WRITE_UP,
                                        "CUSTOM_INTEGRITY",
                                        6,
                                        false,
                                        List.of()),
                                ConflictPolicy.disabled())),
                        IndexOperation.INDEX_SEARCH)));
    }

    /**
     * Verifies evaluator order is retained in authorization decisions.
     */
    @Test
    void appliedPolicyEvaluatorOrderIsPreserved() {
        final AuthorizationDecision decision = new IndexAuthorizationService().authorize(request(
                session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of()),
                snapshot(subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                combinedIndex(2, 2),
                IndexOperation.INDEX_SEARCH));

        assertEquals(List.of(
                "session",
                "state",
                "accepted-authentication",
                "bell-lapadula",
                "biba",
                "chinese-wall",
                "acl-rbac-owner-admin",
                "operation",
                "decision-record"), decision.appliedPolicyEvaluators());
    }

    /**
     * Verifies existence hiding converts denials into HIDE while reveal mode returns DENY.
     */
    @Test
    void existenceHidingModes() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession session = session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());

        assertDecision(AuthorizationOutcome.HIDE, AuthorizationReasonCode.EXISTENCE_HIDDEN, new IndexAuthorizationService()
                .authorize(request(session, snapshot, index(List.of(), ExistenceHidingMode.HIDE_AS_NOT_FOUND), IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.OPERATION_PERMISSION_DENIED, new IndexAuthorizationService()
                .authorize(request(session, snapshot, index(List.of(), ExistenceHidingMode.REVEAL_DENIAL), IndexOperation.INDEX_SEARCH)));
    }

    /**
     * Verifies catalog state constraints.
     */
    @Test
    void indexStateConstraints() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession admin = session(
                SUBJECT_ID,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of(IdentityPermission.INDEX_MANAGE));

        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.CLOSED, null), IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ADMIN_ALLOWED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.CLOSED, null), IndexOperation.INDEX_OPEN)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.CLOSED, null), IndexOperation.INDEX_CLOSE)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.CLOSED, null), IndexOperation.INDEX_ARCHIVE)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.CLOSED, null), IndexOperation.INDEX_RESTORE)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ADMIN_ALLOWED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.CLOSED, null), IndexOperation.INDEX_MANAGE)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ADMIN_ALLOWED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.CLOSED, null), IndexOperation.INDEX_DELETE_INDEX)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.OFFLINE, CatalogOfflineReason.KEY_UNAVAILABLE), IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.OFFLINE, CatalogOfflineReason.KEY_UNAVAILABLE), IndexOperation.INDEX_OPEN)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.OFFLINE, CatalogOfflineReason.KEY_UNAVAILABLE), IndexOperation.INDEX_CLOSE)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ADMIN_ALLOWED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.OFFLINE, CatalogOfflineReason.KEY_UNAVAILABLE), IndexOperation.INDEX_MANAGE)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ADMIN_ALLOWED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.OFFLINE, CatalogOfflineReason.KEY_UNAVAILABLE), IndexOperation.INDEX_DELETE_INDEX)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ADMIN_ALLOWED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.OFFLINE, CatalogOfflineReason.KEY_UNAVAILABLE), IndexOperation.INDEX_READ_DIAGNOSTICS)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.ARCHIVED, null), IndexOperation.INDEX_ADD_DOCUMENT)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.ARCHIVED, null), IndexOperation.INDEX_SEARCH)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.ARCHIVED, null), IndexOperation.INDEX_READ_DOCUMENT)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.OPERATION_PERMISSION_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.ARCHIVED, null), IndexOperation.INDEX_READ_METADATA)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, new IndexAuthorizationService()
                .authorize(request(
                        session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"),
                                Set.of(IdentityPermission.INDEX_READ)),
                        snapshot,
                        stateIndex(CatalogIndexState.ARCHIVED, null),
                        IndexOperation.INDEX_READ_METADATA)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.ARCHIVED, null), IndexOperation.INDEX_READ_DIAGNOSTICS)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.ARCHIVED, null), IndexOperation.INDEX_EXPORT_SUPPORT_BUNDLE)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.ARCHIVED, null), IndexOperation.INDEX_ARCHIVE)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ADMIN_ALLOWED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.ARCHIVED, null), IndexOperation.INDEX_RESTORE)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ADMIN_ALLOWED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.ARCHIVED, null), IndexOperation.INDEX_MANAGE)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ADMIN_ALLOWED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.ARCHIVED, null), IndexOperation.INDEX_DELETE_INDEX)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.ARCHIVED, null), IndexOperation.INDEX_OPEN)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.INDEX_STATE_DENIED, new IndexAuthorizationService()
                .authorize(request(admin, snapshot, stateIndex(CatalogIndexState.ARCHIVED, null), IndexOperation.INDEX_CLOSE)));
    }

    /**
     * Verifies delete-by-query requires the dedicated permission.
     */
    @Test
    void deleteByQueryRequiresDedicatedPermission() {
        final IdentityRepositorySnapshot snapshot = snapshot(
                subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")),
                readerRole());
        final SubjectSession documentDelete = session(
                SUBJECT_ID,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of(IdentityPermission.INDEX_DELETE));
        final SubjectSession queryDelete = session(
                SUBJECT_ID,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of(IdentityPermission.INDEX_DELETE_BY_QUERY));
        final SubjectSession owner = session(OWNER_ID, List.of("reader-role"), List.of("team-alpha"), Set.of());
        final SubjectSession admin = session(
                ADMIN_ID,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of(IdentityPermission.SERVER_ADMIN));

        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.DELETE_BY_QUERY_PERMISSION_REQUIRED, new IndexAuthorizationService()
                .authorize(request(documentDelete, snapshot, index(List.of(), ExistenceHidingMode.REVEAL_DENIAL), IndexOperation.INDEX_DELETE_BY_QUERY)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.DELETE_BY_QUERY_PERMISSION_REQUIRED, new IndexAuthorizationService()
                .authorize(request(
                        owner,
                        snapshot(subject(OWNER_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                        index(List.of(), ExistenceHidingMode.REVEAL_DENIAL),
                        IndexOperation.INDEX_DELETE_BY_QUERY)));
        assertDecision(AuthorizationOutcome.DENY, AuthorizationReasonCode.DELETE_BY_QUERY_PERMISSION_REQUIRED, new IndexAuthorizationService()
                .authorize(request(
                        admin,
                        snapshot(subject(ADMIN_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                        index(List.of(), ExistenceHidingMode.REVEAL_DENIAL),
                        IndexOperation.INDEX_DELETE_BY_QUERY)));
        assertDecision(AuthorizationOutcome.ALLOW, AuthorizationReasonCode.ALLOWED, new IndexAuthorizationService()
                .authorize(request(queryDelete, snapshot, index(List.of(), ExistenceHidingMode.REVEAL_DENIAL), IndexOperation.INDEX_DELETE_BY_QUERY)));
    }

    /**
     * Verifies decisions are redacted and no audit persistence is created by T7.
     */
    @Test
    void decisionRecordRedactedAndNoAuditPersistence() {
        final AuthorizationDecision decision = new IndexAuthorizationService().authorize(request(
                session(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha"), Set.of()),
                snapshot(subject(SUBJECT_ID, List.of("reader-role"), List.of("team-alpha")), readerRole()),
                index(IndexAclPermission.INDEX_SEARCH, AclPrincipalKind.SUBJECT, SUBJECT_ID),
                IndexOperation.INDEX_SEARCH));
        final String text = decision.toString() + decision.redactedDecisionRecord();

        assertFalse(text.contains(SUBJECT_ID));
        assertFalse(text.contains("finance-index"));
        assertFalse(text.contains("token"));
        assertFalse(text.contains("password"));
        assertFalse(Files.exists(temporaryDirectory.resolve("audit")));
    }

    /**
     * Verifies invalid duplicate ACL entries fail closed during descriptor construction.
     */
    @Test
    void duplicateAclEntriesRejected() {
        final IndexAclEntry first = acl(AclPrincipalKind.SUBJECT, SUBJECT_ID, IndexAclPermission.INDEX_SEARCH, true);
        final IndexAclEntry second = acl(AclPrincipalKind.SUBJECT, SUBJECT_ID, IndexAclPermission.INDEX_READ_DOCUMENT, true);

        assertThrows(ServerCatalogFormatException.class, () -> descriptor(
                List.of(first, second),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                ConfidentialityPolicy.disabled(),
                IntegrityPolicy.disabled(),
                ConflictPolicy.disabled()));
    }

    private static AuthorizationDecision authorizeWithAuthContext(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final CatalogIndexRecord index,
            final AuthorizationAuthenticationContext context) {
        return new IndexAuthorizationService().authorize(new AuthorizationRequest(
                session,
                snapshot,
                index,
                IndexOperation.INDEX_SEARCH,
                NOW,
                context,
                null,
                null,
                false,
                false,
                null,
                ConflictContext.empty(),
                "req-auth"));
    }

    private static AuthorizationDecision authorizeWrite(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final ConfidentialityWriteRule writeRule,
            final int indexRank,
            final Integer sourceRank,
            final boolean trustedWrite) {
        return new IndexAuthorizationService().authorize(new AuthorizationRequest(
                session,
                snapshot,
                blpWriteIndex(writeRule, indexRank),
                IndexOperation.INDEX_ADD_DOCUMENT,
                NOW,
                AuthorizationAuthenticationContext.unknown(),
                sourceRank,
                null,
                trustedWrite,
                false,
                null,
                ConflictContext.empty(),
                "req-write"));
    }

    private static AuthorizationDecision authorizeBibaRead(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final IntegrityReadRule readRule,
            final int indexRank) {
        return new IndexAuthorizationService().authorize(request(
                session,
                snapshot,
                bibaIndex(readRule, IntegrityWriteRule.NO_WRITE_UP, indexRank, false, List.of()),
                IndexOperation.INDEX_SEARCH));
    }

    private static AuthorizationDecision authorizeBibaWrite(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final IntegrityWriteRule writeRule,
            final int indexRank,
            final boolean trustedIngest,
            final String profile) {
        return new IndexAuthorizationService().authorize(new AuthorizationRequest(
                session,
                snapshot,
                bibaIndex(IntegrityReadRule.READ_UNRESTRICTED, writeRule, indexRank, true, List.of("trusted-ingest")),
                IndexOperation.INDEX_ADD_DOCUMENT,
                NOW,
                AuthorizationAuthenticationContext.unknown(),
                null,
                null,
                trustedIngest,
                trustedIngest,
                profile,
                ConflictContext.empty(),
                "req-biba"));
    }

    private static CatalogIndexRecord blpIndex(final ConfidentialityReadRule readRule, final int rank) {
        return index(descriptor(
                List.of(acl(AclPrincipalKind.SUBJECT, SUBJECT_ID, IndexAclPermission.INDEX_SEARCH, true)),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                confidentiality(true, readRule, ConfidentialityWriteRule.NO_WRITE_DOWN, rank),
                IntegrityPolicy.disabled(),
                ConflictPolicy.disabled()));
    }

    private static CatalogIndexRecord blpWriteIndex(final ConfidentialityWriteRule writeRule, final int rank) {
        return index(descriptor(
                List.of(acl(AclPrincipalKind.SUBJECT, SUBJECT_ID, IndexAclPermission.INDEX_ADD_DOCUMENT, true)),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                confidentiality(true, ConfidentialityReadRule.NO_READ_UP, writeRule, rank),
                IntegrityPolicy.disabled(),
                ConflictPolicy.disabled()));
    }

    private static CatalogIndexRecord bibaIndex(
            final IntegrityReadRule readRule,
            final IntegrityWriteRule writeRule,
            final int rank,
            final boolean trustedIngestRequired,
            final List<String> profiles) {
        return index(descriptor(
                List.of(new IndexAclEntry(
                        AclPrincipalKind.SUBJECT,
                        SUBJECT_ID,
                        List.of(IndexAclPermission.INDEX_ADD_DOCUMENT, IndexAclPermission.INDEX_SEARCH),
                        true)),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                ConfidentialityPolicy.disabled(),
                new IntegrityPolicy(
                        true,
                        readRule,
                        writeRule,
                        integrityLabel(rank),
                        rank,
                        trustedIngestRequired,
                        profiles),
                ConflictPolicy.disabled()));
    }

    private static CatalogIndexRecord conflictIndex(final String conflictClass, final String conflictGroup) {
        return index(descriptor(
                List.of(acl(AclPrincipalKind.SUBJECT, SUBJECT_ID, IndexAclPermission.INDEX_SEARCH, true)),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                ConfidentialityPolicy.disabled(),
                IntegrityPolicy.disabled(),
                new ConflictPolicy(true, conflictClass, conflictGroup)));
    }

    private static CatalogIndexRecord combinedIndex(final int classificationRank, final int integrityRank) {
        return index(descriptor(
                List.of(acl(AclPrincipalKind.SUBJECT, SUBJECT_ID, IndexAclPermission.INDEX_SEARCH, true)),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                confidentiality(true, ConfidentialityReadRule.NO_READ_UP, ConfidentialityWriteRule.NO_WRITE_DOWN,
                        classificationRank),
                new IntegrityPolicy(
                        true,
                        IntegrityReadRule.NO_READ_DOWN,
                        IntegrityWriteRule.NO_WRITE_UP,
                        integrityLabel(integrityRank),
                        integrityRank,
                        false,
                        List.of()),
                ConflictPolicy.disabled()));
    }

    private static CatalogIndexRecord stateIndex(
            final CatalogIndexState state,
            final CatalogOfflineReason offlineReason) {
        return new CatalogIndexRecord(
                "finance-index",
                "Finance Index",
                "indexes/finance-index",
                OWNER_ID,
                state,
                offlineReason,
                security(IndexAuthorizationDescriptor.denyByDefault()),
                termHash(),
                profiles(),
                List.of());
    }

    private static CatalogIndexRecord index(
            final IndexAclPermission permission,
            final AclPrincipalKind kind,
            final String principalId) {
        return index(List.of(acl(kind, principalId, permission, true)), ExistenceHidingMode.REVEAL_DENIAL);
    }

    private static CatalogIndexRecord index(
            final List<IndexAclEntry> entries,
            final ExistenceHidingMode mode) {
        return index(descriptor(
                entries,
                mode,
                AcceptedAuthenticationPolicy.unrestricted(),
                ConfidentialityPolicy.disabled(),
                IntegrityPolicy.disabled(),
                ConflictPolicy.disabled()));
    }

    private static CatalogIndexRecord index(final List<IndexAclEntry> entries) {
        return index(entries, ExistenceHidingMode.REVEAL_DENIAL);
    }

    private static CatalogIndexRecord index(final IndexAuthorizationDescriptor descriptor) {
        return new CatalogIndexRecord(
                "finance-index",
                "Finance Index",
                "indexes/finance-index",
                OWNER_ID,
                CatalogIndexState.OPEN,
                null,
                security(descriptor),
                termHash(),
                profiles(),
                List.of());
    }

    private static CatalogSecurityDescriptor security(final IndexAuthorizationDescriptor descriptor) {
        return new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor("confidential", 2, List.of("finance", "regulated")),
                new CatalogIntegrityDescriptor("trusted", 2, false, List.of()),
                new CatalogConflictDescriptor("client", "finance"),
                descriptor);
    }

    private static IndexAuthorizationDescriptor descriptor(
            final List<IndexAclEntry> entries,
            final ExistenceHidingMode hidingMode,
            final AcceptedAuthenticationPolicy authenticationPolicy,
            final ConfidentialityPolicy confidentialityPolicy,
            final IntegrityPolicy integrityPolicy,
            final ConflictPolicy conflictPolicy) {
        return new IndexAuthorizationDescriptor(
                entries,
                hidingMode,
                authenticationPolicy,
                confidentialityPolicy,
                integrityPolicy,
                conflictPolicy);
    }

    private static IndexAuthorizationDescriptor descriptor(
            final List<IndexAclEntry> entries,
            final ExistenceHidingMode hidingMode,
            final AcceptedAuthenticationPolicy authenticationPolicy,
            final AuthorizationLevelRegistry confidentialityLevelRegistry,
            final AuthorizationLevelRegistry integrityLevelRegistry,
            final ConfidentialityPolicy confidentialityPolicy,
            final IntegrityPolicy integrityPolicy,
            final ConflictPolicy conflictPolicy) {
        return new IndexAuthorizationDescriptor(
                entries,
                hidingMode,
                authenticationPolicy,
                confidentialityLevelRegistry,
                integrityLevelRegistry,
                confidentialityPolicy,
                integrityPolicy,
                conflictPolicy);
    }

    private static ConfidentialityPolicy confidentiality(
            final boolean enabled,
            final ConfidentialityReadRule readRule,
            final ConfidentialityWriteRule writeRule,
            final int rank) {
        return new ConfidentialityPolicy(
                enabled,
                readRule,
                writeRule,
                CompartmentRule.REQUIRE_ALL,
                confidentialityLabel(rank),
                rank,
                List.of("finance", "regulated"));
    }

    private static String confidentialityLabel(final int rank) {
        return switch (rank) {
            case 0 -> AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID;
            case 1 -> "PUBLIC";
            case 2 -> "INTERNAL";
            case 3 -> "CONFIDENTIAL";
            case 4 -> "SECRET";
            default -> throw new AssertionError("Unsupported test confidentiality rank.");
        };
    }

    private static String integrityLabel(final int rank) {
        return switch (rank) {
            case 0 -> AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID;
            case 1 -> "UNVERIFIED";
            case 2 -> "REVIEWED";
            case 3 -> "APPROVED";
            case 4 -> "REGULATORY_RECORD";
            default -> throw new AssertionError("Unsupported test integrity rank.");
        };
    }

    private static IndexAclEntry acl(
            final AclPrincipalKind kind,
            final String principalId,
            final IndexAclPermission permission,
            final boolean enabled) {
        return new IndexAclEntry(kind, principalId, List.of(permission), enabled);
    }

    private static AuthorizationRequest request(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final CatalogIndexRecord index,
            final IndexOperation operation) {
        return request(session, snapshot, index, operation, ConflictContext.empty());
    }

    private static AuthorizationRequest request(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final CatalogIndexRecord index,
            final IndexOperation operation,
            final ConflictContext conflictContext) {
        return new AuthorizationRequest(
                session,
                snapshot,
                index,
                operation,
                NOW,
                AuthorizationAuthenticationContext.unknown(),
                null,
                null,
                false,
                false,
                null,
                conflictContext,
                "req-main");
    }

    private static SubjectSession session(
            final String subjectId,
            final List<String> roleIds,
            final List<String> groupIds,
            final Set<IdentityPermission> permissions) {
        return new SubjectSession(
                "session-11111111-1111-1111-1111-111111111111",
                subjectId,
                "domain-alpha",
                AuthenticationMethod.API_KEY,
                "api-key-provider",
                NOW,
                null,
                "CONFIDENTIAL",
                3,
                List.of("finance", "regulated"),
                "REVIEWED",
                2,
                roleIds,
                groupIds,
                permissions);
    }

    private static SubjectSession sessionWithProvider(final String providerId, final AuthenticationMethod method) {
        return new SubjectSession(
                "session-22222222-2222-2222-2222-222222222222",
                SUBJECT_ID,
                "domain-alpha",
                method,
                providerId,
                NOW,
                null,
                "CONFIDENTIAL",
                3,
                List.of("finance", "regulated"),
                "REVIEWED",
                2,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of());
    }

    private static SubjectSession sessionWithClearance(
            final String subjectId,
            final int rank,
            final List<String> compartments) {
        return new SubjectSession(
                "session-33333333-3333-3333-3333-333333333333",
                subjectId,
                "domain-alpha",
                AuthenticationMethod.API_KEY,
                "api-key-provider",
                NOW,
                null,
                confidentialityLabel(rank),
                rank,
                compartments,
                "REVIEWED",
                2,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of());
    }

    private static SubjectSession sessionWithIntegrity(final String subjectId, final int rank) {
        return new SubjectSession(
                "session-44444444-4444-4444-4444-444444444444",
                subjectId,
                "domain-alpha",
                AuthenticationMethod.API_KEY,
                "api-key-provider",
                NOW,
                null,
                "CONFIDENTIAL",
                3,
                List.of("finance", "regulated"),
                integrityLabel(rank),
                rank,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of());
    }

    private static SubjectSession sessionWithLevels(
            final String clearanceLabel,
            final int clearanceRank,
            final String integrityLabel,
            final int integrityRank) {
        return new SubjectSession(
                "session-55555555-5555-5555-5555-555555555555",
                SUBJECT_ID,
                "domain-alpha",
                AuthenticationMethod.API_KEY,
                "api-key-provider",
                NOW,
                null,
                clearanceLabel,
                clearanceRank,
                List.of("finance", "regulated"),
                integrityLabel,
                integrityRank,
                List.of("reader-role"),
                List.of("team-alpha"),
                Set.of());
    }

    private static AuthorizationAuthenticationContext authContext(
            final String providerKindId,
            final String evidenceSchemaId,
            final int assuranceRank,
            final boolean mfaSatisfied,
            final boolean developmentProvider,
            final boolean productionEligibleProvider,
            final boolean publicProvider,
            final boolean servicePrincipal) {
        return new AuthorizationAuthenticationContext(
                providerKindId,
                evidenceSchemaId,
                assuranceRank,
                mfaSatisfied,
                developmentProvider,
                productionEligibleProvider,
                publicProvider,
                servicePrincipal);
    }

    private static IdentityRepositorySnapshot snapshot(
            final IdentitySubjectRecord subject,
            final IdentityRoleRecord role) {
        final java.util.ArrayList<IdentitySubjectRecord> subjects = new java.util.ArrayList<>(3);
        subjects.add(subject);
        addSubjectIfAbsent(subjects, subject(OWNER_ID, List.of("reader-role"), List.of("team-alpha")));
        addSubjectIfAbsent(subjects, subject(ADMIN_ID, List.of("reader-role"), List.of("team-alpha")));
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111",
                0L,
                subjects,
                List.of(group("team-alpha"), group("team-beta")),
                List.of(role, writerRole()),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    private static void addSubjectIfAbsent(
            final java.util.List<IdentitySubjectRecord> subjects,
            final IdentitySubjectRecord candidate) {
        for (final IdentitySubjectRecord subject : subjects) {
            if (subject.subjectId().equals(candidate.subjectId())) {
                return;
            }
        }
        subjects.add(candidate);
    }

    private static IdentitySubjectRecord subject(
            final String subjectId,
            final List<String> roleIds,
            final List<String> groupIds) {
        return new IdentitySubjectRecord(
                subjectId,
                true,
                "Subject",
                null,
                "domain-alpha",
                "CONFIDENTIAL",
                3,
                List.of("finance", "regulated"),
                "REVIEWED",
                2,
                roleIds,
                groupIds,
                List.of(),
                Map.of());
    }

    private static IdentityGroupRecord group(final String groupId) {
        return new IdentityGroupRecord(groupId, true, "Group", null, Map.of());
    }

    private static IdentityRoleRecord readerRole() {
        return new IdentityRoleRecord("reader-role", true, "Reader", null, List.of(IdentityPermission.INDEX_READ));
    }

    private static IdentityRoleRecord writerRole() {
        return new IdentityRoleRecord("writer-role", true, "Writer", null, List.of(IdentityPermission.INDEX_WRITE));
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

    private static CatalogProfileRefs profiles() {
        return new CatalogProfileRefs("audit-standard", "redaction-regulated", "leakage-disclosed");
    }

    private static DocumentSecuritySubjectContext sharedSubject(
            final int clearanceRank,
            final List<String> compartments,
            final int integrityRank,
            final boolean trustedWrite,
            final boolean trustedIngest,
            final String ingestTrustProfile) {
        final List<String> profiles = ingestTrustProfile == null ? List.of() : List.of(ingestTrustProfile);
        return new DocumentSecuritySubjectContext(
                DocumentSecurityLevel.resolved(confidentialityLabel(clearanceRank), clearanceRank),
                new DocumentSecurityCompartmentSet(compartments),
                DocumentSecurityLevel.resolved(integrityLabel(integrityRank), integrityRank),
                trustedWrite,
                trustedIngest,
                profiles);
    }

    private static DocumentSecurityObjectLabel sharedObject(
            final int classificationRank,
            final List<String> compartments,
            final int integrityRank) {
        return new DocumentSecurityObjectLabel(
                DocumentSecurityLevel.resolved(confidentialityLabel(classificationRank), classificationRank),
                new DocumentSecurityCompartmentSet(compartments),
                DocumentSecurityLevel.resolved(integrityLabel(integrityRank), integrityRank));
    }

    private static void assertSharedMatchesT7(
            final AuthorizationDecision t7Decision,
            final DocumentSecurityPolicyDecision sharedDecision) {
        assertEquals(t7Decision.outcome() == AuthorizationOutcome.ALLOW, sharedDecision.allowed());
    }

    private static void assertDecision(
            final AuthorizationOutcome outcome,
            final AuthorizationReasonCode reason,
            final AuthorizationDecision decision) {
        assertEquals(outcome, decision.outcome());
        assertEquals(reason, decision.reasonCode());
    }

    private static void assertReason(final AuthorizationReasonCode reason, final AuthorizationDecision decision) {
        assertEquals(reason, decision.reasonCode());
    }
}
