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

package org.egothor.server.internal.documentserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueRequest;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueResult;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueStatus;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenSigningKeyResult;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenSigningKeyStatus;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenVerificationMaterial;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.DocumentServerDomainPermissionPolicyRecord;
import org.egothor.server.internal.identity.DocumentServerPermissionGrantRecord;
import org.egothor.server.internal.identity.DocumentServerPermissionPrincipalKind;
import org.egothor.server.internal.identity.IdentityGroupRecord;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.secrets.ZeroEchoSecretProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class DocumentServerTokenIssuerServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-07T12:00:00Z"), ZoneOffset.UTC);
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String ROLE_ID = "document-role";
    private static final String GROUP_ID = "document-group";
    private static final String POLICY_ROLE_ID = "document-policy-role";
    private static final String DEFAULT_DOMAIN = DocumentServerTokenIssuerService.DEFAULT_DOCUMENT_STORE_DOMAIN;

    @TempDir
    private Path temporaryDirectory;

    @Test
    void authorizedCallerReceivesSignedCompactJwsWithSafeAudit() throws Exception {
        final Fixture fixture = fixture(true, IdentityPermission.DOCUMENT_READ_CURRENT);
        final DocumentServerTokenVerificationMaterial material = fixture.generateSigningKey();
        final DocumentServerTokenIssueRequest request = request(
                null,
                Set.of(IdentityPermission.DOCUMENT_READ_CURRENT),
                Duration.ofMinutes(5L));

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request,
                "req-k10b",
                "corr-k10b");

        assertEquals(DocumentServerTokenIssueStatus.SUCCESS, result.status());
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_ISSUED, result.reason());
        assertEquals("Bearer", result.tokenType());
        assertEquals("EdDSA", result.algorithm());
        assertEquals(DocumentServerTokenIssuerService.DEFAULT_AUDIENCE, result.audience());
        assertEquals(SUBJECT_ID, result.subjectId());
        assertEquals("jti-test-1", result.tokenId());
        assertTrue(result.tokenFingerprint().startsWith("sha256:"));
        assertEquals(List.of(DEFAULT_DOMAIN), result.domainIds());
        assertEquals(List.of("DOCUMENT_READ_CURRENT"), result.permissionNames());

        final String[] segments = result.tokenValue().split("\\.");
        assertEquals(3, segments.length);
        assertTrue(verify(material.x509SubjectPublicKeyInfo(), segments[0] + "." + segments[1], segments[2]));
        final String header = decode(segments[0]);
        final String payload = decode(segments[1]);
        assertTrue(header.contains("\"alg\":\"EdDSA\""));
        assertTrue(header.contains("\"kid\":\"" + material.keyId() + "\""));
        assertTrue(payload.contains("\"iss\":\"egothor-server\""));
        assertTrue(payload.contains("\"aud\":\"egothor-document-server\""));
        assertTrue(payload.contains("\"sub\":\"" + SUBJECT_ID + "\""));
        assertTrue(payload.contains("\"dsd\":[\"" + DEFAULT_DOMAIN + "\"]"));
        assertTrue(payload.contains("\"dsp\":[\"DOCUMENT_READ_CURRENT\"]"));
        assertTrue(payload.contains("\"pfp\":\"sha256:"));
        assertTrue(payload.contains("\"agen\":7"));
        assertTrue(payload.contains("\"krf\":\"" + material.publicKeyFingerprint() + "\""));

        assertEquals(1, fixture.auditEvents.size());
        final SecurityAdministrationAuditEvent audit = fixture.auditEvents.getFirst();
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_ISSUED, audit.reason());
        assertEquals(result.tokenId(), audit.payload().get("tokenId"));
        assertEquals(result.tokenFingerprint(), audit.payload().get("tokenFingerprint"));
        assertEquals("CALLER_SUPPLIED", audit.payload().get("tokenCustody"));
        assertEquals("DOCUMENT_SERVER_TOKEN_ISSUE", audit.payload().get("tokenPurpose"));
        assertAuditOmitsToken(fixture.auditEvents, result.tokenValue());
        assertFalse(result.toString().contains(result.tokenValue()));
    }

    @Test
    void backendSearchMaterializationTokenIsScopedAndNotCallerIssuePermissionGated() throws Exception {
        final Fixture fixture = fixtureWithDomainPolicyGrant(
                DocumentServerPermissionPrincipalKind.SUBJECT,
                SUBJECT_ID,
                List.of(ROLE_ID),
                List.of(),
                List.of(
                        IdentityPermission.DOCUMENT_MATERIALIZE_RESULT,
                        IdentityPermission.DOCUMENT_READ_METADATA,
                        IdentityPermission.DOCUMENT_READ_SNIPPET),
                List.of(
                        IdentityPermission.DOCUMENT_MATERIALIZE_RESULT,
                        IdentityPermission.DOCUMENT_READ_METADATA,
                        IdentityPermission.DOCUMENT_READ_SNIPPET));
        final DocumentServerTokenVerificationMaterial material = fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issueBackendSearchResultMaterializationToken(
                fixture.session,
                fixture.snapshot,
                "req-backend-materialize",
                "corr-backend-materialize");

        assertEquals(DocumentServerTokenIssueStatus.SUCCESS, result.status());
        assertEquals(DocumentServerTokenIssuerService.DEFAULT_AUDIENCE, result.audience());
        assertEquals(SUBJECT_ID, result.subjectId());
        assertEquals(List.of(DEFAULT_DOMAIN), result.domainIds());
        assertEquals(List.of(
                "DOCUMENT_MATERIALIZE_RESULT",
                "DOCUMENT_READ_METADATA",
                "DOCUMENT_READ_SNIPPET"), result.permissionNames());
        final String[] segments = result.tokenValue().split("\\.");
        assertEquals(3, segments.length);
        assertTrue(verify(material.x509SubjectPublicKeyInfo(), segments[0] + "." + segments[1], segments[2]));
        final String payload = decode(segments[1]);
        assertTrue(payload.contains("\"aud\":\"egothor-document-server\""));
        assertTrue(payload.contains("\"sub\":\"" + SUBJECT_ID + "\""));
        assertTrue(payload.contains("\"dsd\":[\"" + DEFAULT_DOMAIN + "\"]"));
        assertTrue(payload.contains(
                "\"dsp\":[\"DOCUMENT_MATERIALIZE_RESULT\",\"DOCUMENT_READ_METADATA\",\"DOCUMENT_READ_SNIPPET\"]"));

        final SecurityAdministrationAuditEvent audit = fixture.auditEvents.getFirst();
        assertEquals("BACKEND_SUBSTITUTE_NOT_EXPOSED", audit.payload().get("tokenCustody"));
        assertEquals("SEARCH_RESULT_MATERIALIZATION", audit.payload().get("tokenPurpose"));
        assertAuditOmitsToken(fixture.auditEvents, result.tokenValue());
    }

    @Test
    void backendSearchMaterializationTokenIsScopedToDefaultEvenWhenAdditionalPoliciesExist() throws Exception {
        final ZeroEchoSecretProvider provider = new ZeroEchoSecretProvider(
                temporaryDirectory.resolve("zeroecho.keyring"), "test-password".toCharArray());
        final DocumentServerTokenSigningKeyService signingKeyService = new DocumentServerTokenSigningKeyService(provider);
        final CopyOnWriteArrayList<SecurityAdministrationAuditEvent> auditEvents = new CopyOnWriteArrayList<>();
        final DocumentServerTokenIssuerService issuer = new DocumentServerTokenIssuerService(
                signingKeyService,
                auditEvents::add,
                CLOCK,
                DocumentServerTokenIssuerService.DocumentServerTokenIssuerPolicy.defaults(),
                new SequenceTokenIds());
        final IdentityRepositorySnapshot snapshot = snapshot(
                List.of(
                        IdentityPermission.DOCUMENT_MATERIALIZE_RESULT,
                        IdentityPermission.DOCUMENT_READ_METADATA,
                        IdentityPermission.DOCUMENT_READ_SNIPPET),
                List.of(
                        policy(DEFAULT_DOMAIN, DocumentServerPermissionPrincipalKind.SUBJECT, SUBJECT_ID,
                                List.of(
                                        IdentityPermission.DOCUMENT_MATERIALIZE_RESULT,
                                        IdentityPermission.DOCUMENT_READ_METADATA,
                                        IdentityPermission.DOCUMENT_READ_SNIPPET)),
                        policy("domain-b", DocumentServerPermissionPrincipalKind.SUBJECT, SUBJECT_ID,
                                List.of(
                                        IdentityPermission.DOCUMENT_MATERIALIZE_RESULT,
                                        IdentityPermission.DOCUMENT_READ_METADATA,
                                        IdentityPermission.DOCUMENT_READ_SNIPPET))),
                List.of(ROLE_ID),
                List.of());
        final SubjectSession session = session(Set.of(
                IdentityPermission.DOCUMENT_MATERIALIZE_RESULT,
                IdentityPermission.DOCUMENT_READ_METADATA,
                IdentityPermission.DOCUMENT_READ_SNIPPET));
        final Fixture fixture = new Fixture(signingKeyService, issuer, auditEvents, snapshot, session);
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issueBackendSearchResultMaterializationToken(
                fixture.session,
                fixture.snapshot,
                "req-backend-materialize-many",
                "corr-backend-materialize-many");

        assertEquals(DocumentServerTokenIssueStatus.SUCCESS, result.status());
        assertEquals(List.of(DEFAULT_DOMAIN), result.domainIds());
        assertEquals(List.of(
                "DOCUMENT_MATERIALIZE_RESULT",
                "DOCUMENT_READ_METADATA",
                "DOCUMENT_READ_SNIPPET"), result.permissionNames());
        final String payload = decode(result.tokenValue().split("\\.")[1]);
        assertTrue(payload.contains("\"dsd\":[\"" + DEFAULT_DOMAIN + "\"]"));
        assertFalse(payload.contains("domain-b"));
        assertAuditOmitsToken(auditEvents, result.tokenValue());
    }

    @Test
    void backendSearchMaterializationTokenRequiresMaterializePermission() {
        final Fixture fixture = fixtureWithDomainPolicyGrant(
                DocumentServerPermissionPrincipalKind.SUBJECT,
                SUBJECT_ID,
                List.of(ROLE_ID),
                List.of(),
                List.of(IdentityPermission.DOCUMENT_TOKEN_ISSUE),
                List.of(IdentityPermission.DOCUMENT_MATERIALIZE_RESULT));
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issueBackendSearchResultMaterializationToken(
                fixture.session,
                fixture.snapshot,
                "req-backend-denied",
                "corr-backend-denied");

        assertEquals(DocumentServerTokenIssueStatus.DENIED, result.status());
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SCOPE_DENIED, result.reason());
        assertEquals("not-issued", result.tokenValue());
        assertEquals("BACKEND_SUBSTITUTE_NOT_EXPOSED", fixture.auditEvents.getFirst().payload().get("tokenCustody"));
        assertEquals("SEARCH_RESULT_MATERIALIZATION", fixture.auditEvents.getFirst().payload().get("tokenPurpose"));
    }

    @Test
    void callerWithoutIssuePermissionIsDeniedWithoutToken() {
        final Fixture fixture = fixture(false, IdentityPermission.DOCUMENT_READ_CURRENT);
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_READ_CURRENT), Duration.ofMinutes(5L)),
                "req-denied",
                "corr-denied");

        assertEquals(DocumentServerTokenIssueStatus.DENIED, result.status());
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_DENIED, result.reason());
        assertEquals("not-issued", result.tokenValue());
        assertEquals(1, fixture.auditEvents.size());
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_DENIED, fixture.auditEvents.getFirst().reason());
    }

    @Test
    void requestedPermissionBeyondCurrentAuthorityIsDenied() {
        final Fixture fixture = fixture(true, IdentityPermission.DOCUMENT_READ_CURRENT);
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_PURGE), Duration.ofMinutes(5L)),
                "req-scope",
                "corr-scope");

        assertEquals(DocumentServerTokenIssueStatus.DENIED, result.status());
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SCOPE_DENIED, result.reason());
        assertEquals("not-issued", result.tokenValue());
    }

    @Test
    void missingDomainPolicyDeniesIssuanceEvenWithGlobalPermission() {
        final Fixture fixture = fixtureWithoutDomainPolicy(true, IdentityPermission.DOCUMENT_READ_CURRENT);
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_READ_CURRENT), Duration.ofMinutes(5L)),
                "req-domain-policy",
                "corr-domain-policy");

        assertEquals(DocumentServerTokenIssueStatus.DENIED, result.status());
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SCOPE_DENIED, result.reason());
        assertEquals("not-issued", result.tokenValue());
        assertEquals("domainPolicy", fixture.auditEvents.getFirst().payload().get("outcome"));
    }

    @Test
    void domainPolicyGrantWithoutGlobalPermissionDoesNotIssueToken() {
        final Fixture fixture = fixture(true, IdentityPermission.DOCUMENT_READ_CURRENT);
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_PURGE), Duration.ofMinutes(5L)),
                "req-global-policy",
                "corr-global-policy");

        assertEquals(DocumentServerTokenIssueStatus.DENIED, result.status());
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SCOPE_DENIED, result.reason());
        assertEquals("not-issued", result.tokenValue());
    }

    @Test
    void tokenIssueRequestRejectsExplicitNonDefaultDomain() {
        assertThrows(
                IllegalArgumentException.class,
                () -> request(
                        List.of("domain-a"),
                        Set.of(IdentityPermission.DOCUMENT_READ_CURRENT),
                        Duration.ofMinutes(5L)));
    }

    @Test
    void tokenIssuanceAcceptsDomainPolicyGroupGrant() {
        final Fixture fixture = fixtureWithDomainPolicyGrant(
                DocumentServerPermissionPrincipalKind.GROUP,
                GROUP_ID,
                List.of(ROLE_ID),
                List.of(GROUP_ID),
                List.of(IdentityPermission.DOCUMENT_READ_CURRENT, IdentityPermission.DOCUMENT_TOKEN_ISSUE));
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_READ_CURRENT), Duration.ofMinutes(5L)),
                "req-group-policy",
                "corr-group-policy");

        assertIssuedForSingleReadPermission(result);
        assertAuditOmitsToken(fixture.auditEvents, result.tokenValue());
    }

    @Test
    void tokenIssuanceAcceptsDomainPolicyRoleGrant() {
        final Fixture fixture = fixtureWithDomainPolicyGrant(
                DocumentServerPermissionPrincipalKind.ROLE,
                POLICY_ROLE_ID,
                List.of(ROLE_ID, POLICY_ROLE_ID),
                List.of(),
                List.of(IdentityPermission.DOCUMENT_READ_CURRENT, IdentityPermission.DOCUMENT_TOKEN_ISSUE));
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_READ_CURRENT), Duration.ofMinutes(5L)),
                "req-role-policy",
                "corr-role-policy");

        assertIssuedForSingleReadPermission(result);
        assertAuditOmitsToken(fixture.auditEvents, result.tokenValue());
    }

    @Test
    void tokenIssuanceAcceptsIndexFromSourceAndMaterializationPermissions() {
        final List<IdentityPermission> documentPermissions = List.of(
                IdentityPermission.DOCUMENT_INDEX_FROM_SOURCE,
                IdentityPermission.DOCUMENT_MATERIALIZE_RESULT,
                IdentityPermission.DOCUMENT_TOKEN_ISSUE);
        final Fixture fixture = fixtureWithDomainPolicyGrant(
                DocumentServerPermissionPrincipalKind.SUBJECT,
                SUBJECT_ID,
                List.of(ROLE_ID),
                List.of(),
                documentPermissions,
                documentPermissions);
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(
                        List.of(DEFAULT_DOMAIN),
                        Set.of(
                                IdentityPermission.DOCUMENT_INDEX_FROM_SOURCE,
                                IdentityPermission.DOCUMENT_MATERIALIZE_RESULT),
                        Duration.ofMinutes(5L)),
                "req-index-materialize",
                "corr-index-materialize");

        assertEquals(DocumentServerTokenIssueStatus.SUCCESS, result.status());
        assertTrue(result.permissionNames().contains("DOCUMENT_INDEX_FROM_SOURCE"));
        assertTrue(result.permissionNames().contains("DOCUMENT_MATERIALIZE_RESULT"));
        assertAuditOmitsToken(fixture.auditEvents, result.tokenValue());
    }

    @Test
    void tokenIssuanceRejectsGroupGrantWithoutBackendPermission() {
        final Fixture fixture = fixtureWithDomainPolicyGrant(
                DocumentServerPermissionPrincipalKind.GROUP,
                GROUP_ID,
                List.of(ROLE_ID),
                List.of(GROUP_ID),
                List.of(IdentityPermission.DOCUMENT_TOKEN_ISSUE));
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_READ_CURRENT), Duration.ofMinutes(5L)),
                "req-group-no-global",
                "corr-group-no-global");

        assertScopeDeniedWithoutToken(result);
        assertEquals("scope", fixture.auditEvents.getFirst().payload().get("outcome"));
    }

    @Test
    void tokenIssuanceRejectsRoleGrantWithoutBackendPermission() {
        final Fixture fixture = fixtureWithDomainPolicyGrant(
                DocumentServerPermissionPrincipalKind.ROLE,
                POLICY_ROLE_ID,
                List.of(ROLE_ID, POLICY_ROLE_ID),
                List.of(),
                List.of(IdentityPermission.DOCUMENT_TOKEN_ISSUE));
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_READ_CURRENT), Duration.ofMinutes(5L)),
                "req-role-no-global",
                "corr-role-no-global");

        assertScopeDeniedWithoutToken(result);
        assertEquals("scope", fixture.auditEvents.getFirst().payload().get("outcome"));
    }

    @Test
    void tokenIssuanceRejectsGroupGrantWithoutMembership() {
        final Fixture fixture = fixtureWithDomainPolicyGrant(
                DocumentServerPermissionPrincipalKind.GROUP,
                GROUP_ID,
                List.of(ROLE_ID),
                List.of(),
                List.of(IdentityPermission.DOCUMENT_READ_CURRENT, IdentityPermission.DOCUMENT_TOKEN_ISSUE));
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_READ_CURRENT), Duration.ofMinutes(5L)),
                "req-group-missing",
                "corr-group-missing");

        assertScopeDeniedWithoutToken(result);
        assertEquals("domainPolicy", fixture.auditEvents.getFirst().payload().get("outcome"));
    }

    @Test
    void tokenIssuanceRejectsRoleGrantWithoutMembership() {
        final Fixture fixture = fixtureWithDomainPolicyGrant(
                DocumentServerPermissionPrincipalKind.ROLE,
                POLICY_ROLE_ID,
                List.of(ROLE_ID),
                List.of(),
                List.of(IdentityPermission.DOCUMENT_READ_CURRENT, IdentityPermission.DOCUMENT_TOKEN_ISSUE));
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_READ_CURRENT), Duration.ofMinutes(5L)),
                "req-role-missing",
                "corr-role-missing");

        assertScopeDeniedWithoutToken(result);
        assertEquals("domainPolicy", fixture.auditEvents.getFirst().payload().get("outcome"));
    }

    @Test
    void missingSigningKeyFailsClosedWithoutToken() {
        final Fixture fixture = fixture(true, IdentityPermission.DOCUMENT_READ_CURRENT);

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_READ_CURRENT), Duration.ofMinutes(5L)),
                "req-key",
                "corr-key");

        assertEquals(DocumentServerTokenIssueStatus.UNAVAILABLE, result.status());
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SIGNING_KEY_UNAVAILABLE, result.reason());
        assertEquals("not-issued", result.tokenValue());
        assertEquals(1, fixture.auditEvents.size());
        assertFalse(fixture.auditEvents.getFirst().payload().containsKey("tokenFingerprint"));
    }

    @Test
    void requestedTtlIsCappedByMaximumPolicy() {
        final Fixture fixture = fixture(true, IdentityPermission.DOCUMENT_READ_CURRENT);
        fixture.generateSigningKey();

        final DocumentServerTokenIssueResult result = fixture.issuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_READ_CURRENT), Duration.ofHours(1L)),
                "req-ttl",
                "corr-ttl");

        assertEquals(DocumentServerTokenIssueStatus.SUCCESS, result.status());
        assertEquals(900L, Duration.between(result.notBefore(), result.expiresAt()).toSeconds());
        final String payload = decode(result.tokenValue().split("\\.")[1]);
        assertEquals(900L, numericClaim(payload, "exp") - numericClaim(payload, "nbf"));
    }

    @Test
    void auditFailurePreventsTokenDisclosure() {
        final Fixture fixture = fixture(true, IdentityPermission.DOCUMENT_READ_CURRENT);
        fixture.generateSigningKey();
        final DocumentServerTokenIssuerService failingIssuer = new DocumentServerTokenIssuerService(
                fixture.signingKeyService,
                event -> {
                    throw new IllegalStateException("audit unavailable");
                },
                CLOCK,
                DocumentServerTokenIssuerService.DocumentServerTokenIssuerPolicy.defaults(),
                new SequenceTokenIds());

        final DocumentServerTokenIssueResult result = failingIssuer.issue(
                fixture.session,
                fixture.snapshot,
                request(List.of(DEFAULT_DOMAIN), Set.of(IdentityPermission.DOCUMENT_READ_CURRENT), Duration.ofMinutes(5L)),
                "req-audit",
                "corr-audit");

        assertEquals(DocumentServerTokenIssueStatus.FAILED, result.status());
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_AUDIT_FAILED, result.reason());
        assertEquals("not-issued", result.tokenValue());
    }

    private Fixture fixture(
            final boolean includeIssuePermission,
            final IdentityPermission documentPermission) {
        return fixture(includeIssuePermission, documentPermission, true);
    }

    private Fixture fixtureWithoutDomainPolicy(
            final boolean includeIssuePermission,
            final IdentityPermission documentPermission) {
        return fixture(includeIssuePermission, documentPermission, false);
    }

    private Fixture fixture(
            final boolean includeIssuePermission,
            final IdentityPermission documentPermission,
            final boolean includeDomainPolicy) {
        final ZeroEchoSecretProvider provider = new ZeroEchoSecretProvider(
                temporaryDirectory.resolve("zeroecho.keyring"), "test-password".toCharArray());
        final DocumentServerTokenSigningKeyService signingKeyService = new DocumentServerTokenSigningKeyService(provider);
        final CopyOnWriteArrayList<SecurityAdministrationAuditEvent> auditEvents = new CopyOnWriteArrayList<>();
        final DocumentServerTokenIssuerService issuer = new DocumentServerTokenIssuerService(
                signingKeyService,
                auditEvents::add,
                CLOCK,
                DocumentServerTokenIssuerService.DocumentServerTokenIssuerPolicy.defaults(),
                new SequenceTokenIds());
        final List<IdentityPermission> permissions = includeIssuePermission
                ? List.of(documentPermission, IdentityPermission.DOCUMENT_TOKEN_ISSUE)
                : List.of(documentPermission);
        final IdentityRepositorySnapshot snapshot = snapshot(permissions, includeDomainPolicy);
        final SubjectSession session = session(Set.copyOf(permissions));
        return new Fixture(signingKeyService, issuer, auditEvents, snapshot, session);
    }

    private Fixture fixtureWithDomainPolicyGrant(
            final DocumentServerPermissionPrincipalKind principalKind,
            final String principalId,
            final List<String> subjectRoleIds,
            final List<String> subjectGroupIds,
            final List<IdentityPermission> authorityRolePermissions) {
        return fixtureWithDomainPolicyGrant(
                principalKind,
                principalId,
                subjectRoleIds,
                subjectGroupIds,
                authorityRolePermissions,
                List.of(IdentityPermission.DOCUMENT_READ_CURRENT));
    }

    private Fixture fixtureWithDomainPolicyGrant(
            final DocumentServerPermissionPrincipalKind principalKind,
            final String principalId,
            final List<String> subjectRoleIds,
            final List<String> subjectGroupIds,
            final List<IdentityPermission> authorityRolePermissions,
            final List<IdentityPermission> policyPermissions) {
        final ZeroEchoSecretProvider provider = new ZeroEchoSecretProvider(
                temporaryDirectory.resolve("zeroecho.keyring"), "test-password".toCharArray());
        final DocumentServerTokenSigningKeyService signingKeyService = new DocumentServerTokenSigningKeyService(provider);
        final CopyOnWriteArrayList<SecurityAdministrationAuditEvent> auditEvents = new CopyOnWriteArrayList<>();
        final DocumentServerTokenIssuerService issuer = new DocumentServerTokenIssuerService(
                signingKeyService,
                auditEvents::add,
                CLOCK,
                DocumentServerTokenIssuerService.DocumentServerTokenIssuerPolicy.defaults(),
                new SequenceTokenIds());
        final IdentityRepositorySnapshot snapshot = snapshot(
                authorityRolePermissions,
                List.of(policy(principalKind, principalId, policyPermissions)),
                subjectRoleIds,
                subjectGroupIds);
        final SubjectSession session = session(Set.copyOf(authorityRolePermissions));
        return new Fixture(signingKeyService, issuer, auditEvents, snapshot, session);
    }

    private static IdentityRepositorySnapshot snapshot(
            final List<IdentityPermission> permissions,
            final boolean includeDomainPolicy) {
        return snapshot(
                permissions,
                includeDomainPolicy ? domainPolicies() : List.of(),
                List.of(ROLE_ID),
                List.of());
    }

    private static IdentityRepositorySnapshot snapshot(
            final List<IdentityPermission> permissions,
            final List<DocumentServerDomainPermissionPolicyRecord> domainPolicies,
            final List<String> subjectRoleIds,
            final List<String> subjectGroupIds) {
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111",
                7L,
                List.of(new IdentitySubjectRecord(
                        SUBJECT_ID,
                        true,
                        "Document Subject",
                        null,
                        "default",
                        "SECRET",
                        3,
                        List.of("blue"),
                        "TRUSTED",
                        2,
                        subjectRoleIds,
                        subjectGroupIds,
                        List.of(),
                        Map.of())),
                List.of(new IdentityGroupRecord(GROUP_ID, true, "Document Group", null, Map.of())),
                List.of(
                        new IdentityRoleRecord(ROLE_ID, true, "Document Role", null, permissions),
                        new IdentityRoleRecord(
                                POLICY_ROLE_ID,
                                true,
                                "Document Policy Role",
                                null,
                                List.of(IdentityPermission.DOCUMENT_TOKEN_ISSUE))),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                domainPolicies);
    }

    private static List<DocumentServerDomainPermissionPolicyRecord> domainPolicies() {
        final DocumentServerPermissionGrantRecord grant = new DocumentServerPermissionGrantRecord(
                DocumentServerPermissionPrincipalKind.SUBJECT,
                SUBJECT_ID,
                List.of(IdentityPermission.DOCUMENT_READ_CURRENT),
                true);
        return List.of(
                new DocumentServerDomainPermissionPolicyRecord(
                        DEFAULT_DOMAIN,
                        true,
                        1L,
                        "sha256:" + DEFAULT_DOMAIN,
                        List.of(grant)),
                new DocumentServerDomainPermissionPolicyRecord(
                        "domain-b",
                        true,
                        1L,
                        "sha256:domain-b",
                        List.of(grant)));
    }

    private static DocumentServerDomainPermissionPolicyRecord policy(
            final DocumentServerPermissionPrincipalKind principalKind,
            final String principalId,
            final List<IdentityPermission> permissions) {
        return policy(DEFAULT_DOMAIN, principalKind, principalId, permissions);
    }

    private static DocumentServerDomainPermissionPolicyRecord policy(
            final String domainId,
            final DocumentServerPermissionPrincipalKind principalKind,
            final String principalId,
            final List<IdentityPermission> permissions) {
        return new DocumentServerDomainPermissionPolicyRecord(
                domainId,
                true,
                1L,
                "sha256:" + domainId,
                List.of(new DocumentServerPermissionGrantRecord(
                        principalKind,
                        principalId,
                        permissions,
                        true)));
    }

    private static SubjectSession session(final Set<IdentityPermission> permissions) {
        return new SubjectSession(
                "session-11111111-1111-1111-1111-111111111111",
                SUBJECT_ID,
                "default",
                AuthenticationMethod.API_KEY,
                "api-key",
                CLOCK.instant(),
                null,
                "SECRET",
                3,
                List.of("blue"),
                "TRUSTED",
                2,
                List.of(ROLE_ID),
                List.of(),
                permissions);
    }

    private static DocumentServerTokenIssueRequest request(
            final List<String> domains,
            final Set<IdentityPermission> permissions,
            final Duration ttl) {
        return new DocumentServerTokenIssueRequest(
                domains,
                permissions,
                ttl,
                DocumentServerTokenIssuerService.DEFAULT_AUDIENCE,
                "test");
    }

    private static void assertIssuedForSingleReadPermission(final DocumentServerTokenIssueResult result) {
        assertEquals(DocumentServerTokenIssueStatus.SUCCESS, result.status());
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_ISSUED, result.reason());
        assertEquals(List.of(DEFAULT_DOMAIN), result.domainIds());
        assertEquals(List.of("DOCUMENT_READ_CURRENT"), result.permissionNames());
        final String payload = decode(result.tokenValue().split("\\.")[1]);
        assertTrue(payload.contains("\"dsd\":[\"" + DEFAULT_DOMAIN + "\"]"));
        assertTrue(payload.contains("\"dsp\":[\"DOCUMENT_READ_CURRENT\"]"));
        assertFalse(payload.contains("domain-b"));
        assertFalse(payload.contains("DOCUMENT_PURGE"));
    }

    private static void assertScopeDeniedWithoutToken(final DocumentServerTokenIssueResult result) {
        assertEquals(DocumentServerTokenIssueStatus.DENIED, result.status());
        assertEquals(SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SCOPE_DENIED, result.reason());
        assertEquals("not-issued", result.tokenValue());
        assertFalse(result.toString().contains("eyJ"));
    }

    private static String decode(final String segment) {
        return new String(Base64.getUrlDecoder().decode(segment), StandardCharsets.UTF_8);
    }

    private static boolean verify(
            final byte[] publicKeyBytes,
            final String signingInput,
            final String signatureSegment) throws Exception {
        final PublicKey publicKey = KeyFactory
                .getInstance("Ed25519")
                .generatePublic(new X509EncodedKeySpec(publicKeyBytes));
        final Signature verifier = Signature.getInstance("Ed25519");
        verifier.initVerify(publicKey);
        verifier.update(signingInput.getBytes(StandardCharsets.US_ASCII));
        return verifier.verify(Base64.getUrlDecoder().decode(signatureSegment));
    }

    private static long numericClaim(final String payload, final String name) {
        final String marker = "\"" + name + "\":";
        final int start = payload.indexOf(marker);
        assertTrue(start >= 0, "Missing numeric claim " + name);
        int end = start + marker.length();
        while (end < payload.length()) {
            final char character = payload.charAt(end);
            if (character < '0' || character > '9') {
                break;
            }
            end++;
        }
        return Long.parseLong(payload.substring(start + marker.length(), end));
    }

    private static void assertAuditOmitsToken(
            final List<SecurityAdministrationAuditEvent> auditEvents,
            final String tokenValue) {
        for (final SecurityAdministrationAuditEvent event : auditEvents) {
            assertFalse(event.toString().contains(tokenValue));
            for (final String value : event.payload().values()) {
                assertFalse(value.contains(tokenValue));
            }
        }
    }

    private record Fixture(
            DocumentServerTokenSigningKeyService signingKeyService,
            DocumentServerTokenIssuerService issuer,
            CopyOnWriteArrayList<SecurityAdministrationAuditEvent> auditEvents,
            IdentityRepositorySnapshot snapshot,
            SubjectSession session) {

        DocumentServerTokenVerificationMaterial generateSigningKey() {
            final DocumentServerTokenSigningKeyResult result = signingKeyService.generateProviderOwned(
                    DocumentServerTokenSigningKeyService.KEY_PURPOSE,
                    DocumentServerTokenIssuerService.DEFAULT_KEY_ID);
            assertEquals(DocumentServerTokenSigningKeyStatus.SUCCESS, result.status());
            return result.verificationMaterial();
        }
    }

    private static final class SequenceTokenIds implements java.util.function.Supplier<String> {

        private int next = 1;

        @Override
        public String get() {
            final String tokenId = "jti-test-" + next;
            next++;
            return tokenId;
        }
    }
}
