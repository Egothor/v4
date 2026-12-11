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

package org.egothor.server.internal.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationOperation;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.SecretProviderRegistry;
import org.egothor.server.internal.secrets.SecretResolutionService;
import org.egothor.server.internal.secrets.WipeableSecret;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Deterministic tests for the T6b authentication layer.
 */
final class AuthenticationServiceTest {

    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String SECOND_SUBJECT_ID = "sub-22222222-2222-2222-2222-222222222222";
    private static final String UPDATE_ADMIN_SUBJECT_ID = "sub-44444444-4444-4444-4444-444444444444";
    private static final String NOW = "2026-06-04T12:00:00Z";
    private static final String SHA_A = "sha256:" + "a".repeat(64);
    private static final String SHA_B = "sha256:" + "b".repeat(64);
    private static final String SHA_C = "sha256:" + "c".repeat(64);
    private static final String SHA_D = "sha256:" + "d".repeat(64);
    private static final String API_SECRET_REF = "api-key-primary";
    private static final String MFA_SECRET_REF = "mfa-totp-primary";

    @TempDir
    private java.nio.file.Path temporaryDirectory;

    @Test
    void apiKeyIssueVerifyDisableAndWipingWork() {
        final TestContext context = newContext(EgothorServerRuntimeMode.PRODUCTION);
        context.repository.createRole(role("security-admin", List.of(IdentityPermission.SECURITY_ADMIN)));
        context.repository.createSubject(subject(true, List.of("security-admin")));
        final SubjectSession adminSession = sessionFor(context.repository.load().subject(SUBJECT_ID),
                context.repository.load());
        final IdentityOperationAuthorization authorization =
                new IdentityOperationAuthorizer().authorizeSession(adminSession, IdentityOperation.ISSUE_API_KEY);

        final IssuedApiKey issued = context.issuer.issueApiKey(
                SUBJECT_ID,
                API_SECRET_REF,
                context.secretReferences.get(API_SECRET_REF),
                Instant.parse("2026-06-04T00:00:00Z"),
                Instant.parse("2026-06-05T00:00:00Z"),
                authorization);
        final byte[] tokenBytes = issued.plaintextToken().copyBytes();
        final WipeableSecret presented = WipeableSecret.copyOf(tokenBytes);
        final AuthenticationResult result = context.service.authenticate(AuthenticationRequest.apiKey(
                "api-key-provider",
                presented,
                "PUBLIC",
                0,
                List.of("ALPHA")));

        assertTrue(result.authenticated());
        assertNotNull(result.session().sessionId());
        assertTrue(presented.isDestroyed());
        final String tokenText = new String(tokenBytes, StandardCharsets.UTF_8);
        assertFalse(issued.toString().contains(tokenText));
        assertFalse(result.toString().contains(tokenText));
        assertFalse(context.repository.load().apiKeyCredentials().getFirst().toString().contains(tokenText));
        assertFalse(new IdentityRepositoryCodec().encode(context.repository.load()).contains(tokenText));

        final WipeableSecret wrong = WipeableSecret.copyOf("api-key-unknown.wrong".getBytes(StandardCharsets.UTF_8));
        final AuthenticationResult wrongResult = context.service.authenticate(AuthenticationRequest.apiKey(
                "api-key-provider",
                wrong,
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.INVALID_CREDENTIAL, wrongResult.failureReason());
        assertTrue(wrong.isDestroyed());

        final AuthenticationResult excessiveClearance = context.service.authenticate(AuthenticationRequest.apiKey(
                "api-key-provider",
                WipeableSecret.copyOf(tokenBytes),
                "SECRET",
                1,
                List.of("ALPHA")));
        assertEquals(AuthenticationFailureReason.CLEARANCE_INVALID, excessiveClearance.failureReason());

        final AuthenticationResult badCompartment = context.service.authenticate(AuthenticationRequest.apiKey(
                "api-key-provider",
                WipeableSecret.copyOf(tokenBytes),
                "PUBLIC",
                0,
                List.of("BETA")));
        assertEquals(AuthenticationFailureReason.CLEARANCE_INVALID, badCompartment.failureReason());

        assertThrows(IdentityRepositoryFormatException.class,
                () -> context.issuer.disableApiKey(issued.credentialId(), authorization));
        final IdentityOperationAuthorization disableAuthorization =
                new IdentityOperationAuthorizer().authorizeSession(adminSession, IdentityOperation.DISABLE_API_KEY);
        context.issuer.disableApiKey(issued.credentialId(), disableAuthorization);
        final AuthenticationResult disabled = context.service.authenticate(AuthenticationRequest.apiKey(
                "api-key-provider",
                WipeableSecret.copyOf(tokenBytes),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.CREDENTIAL_DISABLED, disabled.failureReason());
        issued.close();
        assertTrue(issued.plaintextToken().isDestroyed());
    }

    @Test
    void verifierPublicationKeepsExistingSourceAndRejectsOtherPurposes() {
        final SecretReferenceResolver resolver = new SecretReferenceResolver(Map.of());
        final String referenceId = "api-key-published";
        assertNull(resolver.reference(referenceId));
        resolver.publishApiKeyVerifier(referenceId, KeyReference.parse("memory:first"));
        resolver.publishApiKeyVerifier(referenceId, KeyReference.parse("memory:first"));
        assertThrows(IdentityRepositoryFormatException.class,
                () -> resolver.publishApiKeyVerifier(referenceId, KeyReference.parse("memory:second")));
        assertThrows(IdentityRepositoryFormatException.class,
                () -> resolver.publishApiKeyVerifier("mfa-totp-other", KeyReference.parse("memory:second")));
        assertEquals("memory:first", resolver.reference(referenceId).source());
        assertNull(resolver.reference("mfa-totp-other"));
    }

    @Test
    void apiKeyCredentialStateAndSecretFailuresFailSafely() {
        final TestContext context = newContext(EgothorServerRuntimeMode.PRODUCTION);
        context.repository.createSubject(subject(true, List.of()));
        final ApiKeyCredentialRecord future = apiCredential(
                "api-key-future",
                true,
                "2027-06-04T00:00:00Z",
                null,
                API_SECRET_REF,
                SHA_A);
        context.repository.createApiKeyCredential(future);

        final AuthenticationResult futureResult = context.service.authenticate(AuthenticationRequest.apiKey(
                "api-key-provider",
                WipeableSecret.copyOf("api-key-future.presented".getBytes(StandardCharsets.UTF_8)),
                null,
                0,
                List.of()));

        assertEquals(AuthenticationFailureReason.CREDENTIAL_NOT_ACTIVE, futureResult.failureReason());

        context.repository.updateApiKeyCredential(apiCredential(
                "api-key-future",
                true,
                null,
                "2026-06-04T00:00:00Z",
                API_SECRET_REF,
                SHA_A));
        final AuthenticationResult expired = context.service.authenticate(AuthenticationRequest.apiKey(
                "api-key-provider",
                WipeableSecret.copyOf("api-key-future.presented".getBytes(StandardCharsets.UTF_8)),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.CREDENTIAL_EXPIRED, expired.failureReason());

        context.repository.updateApiKeyCredential(apiCredential(
                "api-key-future",
                true,
                null,
                null,
                "api-key-missing",
                SHA_A));
        final AuthenticationResult missingSecret = context.service.authenticate(AuthenticationRequest.apiKey(
                "api-key-provider",
                WipeableSecret.copyOf("api-key-future.presented".getBytes(StandardCharsets.UTF_8)),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.SECRET_UNAVAILABLE, missingSecret.failureReason());
    }

    @Test
    void oversizedPresentedSecretsFailBeforeAuthenticationAndAreWiped() {
        final TestContext context = newContext(EgothorServerRuntimeMode.PRODUCTION);
        final WipeableSecret oversizedApiKey = WipeableSecret.copyOf(
                repeatedBytes(AuthenticationInputLimits.MAX_PRESENTED_API_KEY_BYTES + 1, (byte) 'a'));

        final AuthenticationResult oversizedApiResult = context.service.authenticate(AuthenticationRequest.apiKey(
                "api-key-provider",
                oversizedApiKey,
                null,
                0,
                List.of()));

        assertEquals(AuthenticationFailureReason.INVALID_CREDENTIAL, oversizedApiResult.failureReason());
        assertTrue(oversizedApiKey.isDestroyed());

        final WipeableSecret oversizedPassword = WipeableSecret.copyOf(
                repeatedBytes(AuthenticationInputLimits.MAX_PRESENTED_PASSWORD_BYTES + 1, (byte) 'p'));
        final WipeableSecret normalMfa = WipeableSecret.copyOf("123456".getBytes(StandardCharsets.UTF_8));
        final AuthenticationResult oversizedPasswordResult = context.service.authenticate(
                AuthenticationRequest.localPasswordMfa(
                        "local-provider",
                        "alice",
                        oversizedPassword,
                        normalMfa,
                        null,
                        0,
                        List.of()));
        assertEquals(AuthenticationFailureReason.INVALID_CREDENTIAL, oversizedPasswordResult.failureReason());
        assertTrue(oversizedPassword.isDestroyed());
        assertTrue(normalMfa.isDestroyed());

        final WipeableSecret normalPassword = WipeableSecret.copyOf("password".getBytes(StandardCharsets.UTF_8));
        final WipeableSecret oversizedMfa = WipeableSecret.copyOf(
                repeatedBytes(AuthenticationInputLimits.MAX_PRESENTED_MFA_CODE_BYTES + 1, (byte) '1'));
        final AuthenticationResult oversizedMfaResult = context.service.authenticate(
                AuthenticationRequest.localPasswordMfa(
                        "local-provider",
                        "alice",
                        normalPassword,
                        oversizedMfa,
                        null,
                        0,
                        List.of()));
        assertEquals(AuthenticationFailureReason.INVALID_CREDENTIAL, oversizedMfaResult.failureReason());
        assertTrue(normalPassword.isDestroyed());
        assertTrue(oversizedMfa.isDestroyed());
    }

    @Test
    void localPasswordMfaAuthenticatesAndRejectsMissingOrWrongFactors() {
        final TestContext context = newContext(EgothorServerRuntimeMode.PRODUCTION);
        context.repository.createExternalProvider(localProvider("local-provider", true));
        context.repository.createSubject(subject(true, List.of()));
        final LocalPasswordMfaCredentialFactory factory =
                new LocalPasswordMfaCredentialFactory(new DeterministicSecureRandom());
        final WipeableSecret setupPassword = WipeableSecret.copyOf("correct horse".getBytes(StandardCharsets.UTF_8));
        final LocalPasswordCredentialRecord credential = factory.create(
                "local-provider",
                "Alice",
                SUBJECT_ID,
                setupPassword,
                MFA_SECRET_REF,
                "HmacSHA1",
                6,
                30,
                1,
                null,
                null);
        context.repository.createLocalPasswordCredential(credential);
        final byte[] code = AuthenticationCrypto.totpBytes(
                context.totpSeed,
                "HmacSHA1",
                6,
                30,
                Instant.parse(NOW));

        final WipeableSecret password = WipeableSecret.copyOf("correct horse".getBytes(StandardCharsets.UTF_8));
        final WipeableSecret mfa = WipeableSecret.copyOf(code);
        final AuthenticationResult result = context.service.authenticate(AuthenticationRequest.localPasswordMfa(
                "local-provider",
                "alice",
                password,
                mfa,
                null,
                0,
                List.of()));

        assertTrue(result.authenticated());
        assertTrue(password.isDestroyed());
        assertTrue(mfa.isDestroyed());
        final String encoded = new IdentityRepositoryCodec().encode(context.repository.load());
        assertFalse(encoded.contains("correct horse"));
        assertFalse(encoded.contains(new String(context.totpSeed, StandardCharsets.UTF_8)));

        final AuthenticationResult missingMfa = context.service.authenticate(AuthenticationRequest.localPasswordMfa(
                "local-provider",
                "alice",
                WipeableSecret.copyOf("correct horse".getBytes(StandardCharsets.UTF_8)),
                null,
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.MISSING_CREDENTIAL, missingMfa.failureReason());

        final AuthenticationResult wrongPassword = context.service.authenticate(AuthenticationRequest.localPasswordMfa(
                "local-provider",
                "alice",
                WipeableSecret.copyOf("wrong".getBytes(StandardCharsets.UTF_8)),
                WipeableSecret.copyOf(code),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.INVALID_CREDENTIAL, wrongPassword.failureReason());

        final AuthenticationResult wrongMfa = context.service.authenticate(AuthenticationRequest.localPasswordMfa(
                "local-provider",
                "alice",
                WipeableSecret.copyOf("correct horse".getBytes(StandardCharsets.UTF_8)),
                WipeableSecret.copyOf("000000".getBytes(StandardCharsets.UTF_8)),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.INVALID_CREDENTIAL, wrongMfa.failureReason());

        final AuthenticationResult missingUsername = context.service.authenticate(AuthenticationRequest.localPasswordMfa(
                "local-provider",
                "bob",
                WipeableSecret.copyOf("correct horse".getBytes(StandardCharsets.UTF_8)),
                WipeableSecret.copyOf(code),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.INVALID_CREDENTIAL, missingUsername.failureReason());

        context.repository.disableLocalPasswordCredential(credential.credentialId());
        final AuthenticationResult disabled = context.service.authenticate(AuthenticationRequest.localPasswordMfa(
                "local-provider",
                "alice",
                WipeableSecret.copyOf("correct horse".getBytes(StandardCharsets.UTF_8)),
                WipeableSecret.copyOf(code),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.CREDENTIAL_DISABLED, disabled.failureReason());
    }

    @Test
    void developmentTrustedNameProviderIsDevelopmentOnlyAndDoesNotCreateSubjects() {
        final TestContext development = newContext(EgothorServerRuntimeMode.DEVELOPMENT);
        development.repository.createSubject(subject(true, List.of()));

        final AuthenticationResult accepted = development.service.authenticate(AuthenticationRequest.developmentTrustedName(
                "development-name-provider",
                "local:alice"));

        assertTrue(accepted.authenticated());
        assertEquals(1, development.repository.load().subjects().size());

        assertThrows(IdentityRepositoryFormatException.class, () -> AuthenticationProviderRegistry.of(
                List.of(new DevelopmentTrustedNameAuthenticationProvider("development-name-provider")),
                EgothorServerRuntimeMode.PRODUCTION));
    }

    @Test
    void externalEvidenceAuthenticatesOnlyExistingMappingsAndBindingOperationsAreExplicit() {
        final TestContext context = newContext(EgothorServerRuntimeMode.PRODUCTION);
        context.repository.createRole(role("security-admin", List.of(IdentityPermission.SECURITY_ADMIN)));
        context.repository.createSubject(subject(true, List.of("security-admin")));
        context.repository.createSubject(subject(SECOND_SUBJECT_ID, true, List.of()));
        context.repository.createExternalProvider(externalProvider("oidc-provider", true));
        final ExternalIdentityEvidence evidence = externalEvidence("oidc-provider", "alice@example.com", null);

        final AuthenticationResult noBinding = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "oidc-provider",
                evidence,
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.NO_BINDING_FOUND, noBinding.failureReason());
        assertTrue(context.repository.load().externalMappings().isEmpty());

        final SubjectSession adminSession = sessionFor(context.repository.load().subject(SUBJECT_ID),
                context.repository.load());
        final IdentityOperationAuthorization authorization =
                new IdentityOperationAuthorizer().authorizeSession(
                        adminSession,
                        IdentityOperation.CREATE_EXTERNAL_BINDING);
        final ExternalIdentityBindingService bindingService =
                new ExternalIdentityBindingService(context.repository, context.runtimeContext);
        final ExternalIdentityMappingRecord mapping = bindingService.createBinding(
                SECOND_SUBJECT_ID,
                evidence,
                authorization);

        final AuthenticationResult authenticated = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "oidc-provider",
                evidence,
                null,
                0,
                List.of()));
        assertTrue(authenticated.authenticated());
        assertEquals(SECOND_SUBJECT_ID, authenticated.session().subjectId());
        assertFalse(mapping.toString().contains("alice@example.com"));

        final ExternalIdentityEvidence updatedEvidence = externalEvidence("oidc-provider", "bob@example.com", null);
        assertThrows(IdentityRepositoryFormatException.class, () -> bindingService.updateBinding(
                mapping.mappingId(),
                SECOND_SUBJECT_ID,
                updatedEvidence,
                IdentityOperationAuthorization.denied(IdentityOperation.UPDATE_EXTERNAL_BINDING)));
        assertThrows(IdentityRepositoryFormatException.class, () -> bindingService.updateBinding(
                mapping.mappingId(),
                SECOND_SUBJECT_ID,
                updatedEvidence,
                authorization));
        final IdentityOperationAuthorization updateAuthorization = new IdentityOperationAuthorization(
                true,
                IdentityOperation.UPDATE_EXTERNAL_BINDING,
                UPDATE_ADMIN_SUBJECT_ID,
                BindingAuthorizationKind.ADMIN_APPROVED,
                SHA_C);
        assertThrows(IdentityRepositoryFormatException.class, () -> bindingService.updateBinding(
                mapping.mappingId(),
                SECOND_SUBJECT_ID,
                externalEvidence("missing-provider", "bob@example.com", null),
                updateAuthorization));
        final AuthenticationRuntimeContext updateRuntimeContext = AuthenticationRuntimeContext.of(
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                Clock.fixed(Instant.parse("2026-06-04T12:05:00Z"), ZoneOffset.UTC),
                context.secretReferences);
        final ExternalIdentityBindingService updateBindingService =
                new ExternalIdentityBindingService(context.repository, updateRuntimeContext);
        final ExternalIdentityMappingRecord updated = updateBindingService.updateBinding(
                mapping.mappingId(),
                SECOND_SUBJECT_ID,
                updatedEvidence,
                updateAuthorization);
        assertEquals("bob@example.com", updated.stableExternalSubjectId());
        assertNotEquals(mapping.verifiedAt(), updated.verifiedAt());
        assertNotEquals(mapping.verifiedBy(), updated.verifiedBy());
        assertEquals(updateAuthorization.authorizedBy(), updated.verifiedBy());
        assertEquals(updatedEvidence.toSummary(), updated.evidenceSummary());
        assertNotEquals(mapping.evidenceFingerprint(), updated.evidenceFingerprint());
        assertEquals(
                ExternalIdentityBindingService.evidenceFingerprint(updated.evidenceSummary()),
                updated.evidenceFingerprint());
        assertNotEquals(mapping.authorizationSummary(), updated.authorizationSummary());
        assertEquals(updateAuthorization.authorizationKind(), updated.authorizationSummary().kind());
        assertEquals(updateAuthorization.authorizedBy(), updated.authorizationSummary().authorizedBy());
        assertEquals(
                updateAuthorization.authorizationFingerprint(),
                updated.authorizationSummary().authorizationFingerprint());
        assertFalse(updated.toString().contains("bob@example.com"));
        assertEquals(1, context.repository.load().externalMappings().size());

        final AuthenticationResult oldEvidenceAfterUpdate = context.service.authenticate(
                AuthenticationRequest.externalEvidence(
                        "oidc-provider",
                        evidence,
                        null,
                        0,
                        List.of()));
        assertEquals(AuthenticationFailureReason.NO_BINDING_FOUND, oldEvidenceAfterUpdate.failureReason());
        final AuthenticationResult updatedAuthenticated = context.service.authenticate(
                AuthenticationRequest.externalEvidence(
                        "oidc-provider",
                        updatedEvidence,
                        null,
                        0,
                        List.of()));
        assertTrue(updatedAuthenticated.authenticated());

        final IdentityOperationAuthorization disableAuthorization =
                new IdentityOperationAuthorizer().authorizeSession(
                        adminSession,
                        IdentityOperation.DISABLE_EXTERNAL_BINDING);
        assertThrows(IdentityRepositoryFormatException.class,
                () -> bindingService.disableBinding(mapping.mappingId(), updateAuthorization));
        bindingService.disableBinding(mapping.mappingId(), disableAuthorization);
        final AuthenticationResult disabled = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "oidc-provider",
                updatedEvidence,
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.NO_BINDING_FOUND, disabled.failureReason());

        assertThrows(IdentityRepositoryFormatException.class, () -> bindingService.createBinding(
                SECOND_SUBJECT_ID,
                evidence,
                disableAuthorization));
        assertThrows(IdentityRepositoryFormatException.class, () -> bindingService.createBinding(
                SECOND_SUBJECT_ID,
                evidence,
                IdentityOperationAuthorization.denied(IdentityOperation.CREATE_EXTERNAL_BINDING)));
        assertEquals(1, context.repository.load().externalMappings().size());
    }

    @Test
    void pendingExternalEnrollmentCreatesSafeRecordAndDeniesSession() throws java.io.IOException {
        final TestContext context = newContext(EgothorServerRuntimeMode.PRODUCTION);
        context.repository.createExternalProvider(externalProvider("oidc-provider", true));
        final ExternalIdentityEvidence evidence = externalEvidence("oidc-provider", "alice@example.com", null);
        final ExternalEnrollmentService enrollmentService = enrollmentService(context);

        final AuthenticationResult noPolicy = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "oidc-provider",
                evidence,
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.NO_BINDING_FOUND, noPolicy.failureReason());
        assertTrue(context.repository.load().pendingExternalEnrollments().isEmpty());
        assertAuditOperation(context, SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_DENIED);
        assertAuditRedacted(context, "alice@example.com");

        enrollmentService.upsertPolicy(
                enrollmentPolicy(ExternalEnrollmentPolicyMode.PENDING_APPROVAL, ExternalEnrollmentMatchMode.ANY,
                        null, null, false, List.of()),
                SUBJECT_ID);
        final AuthenticationResult firstContact = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "oidc-provider",
                evidence,
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.NO_BINDING_FOUND, firstContact.failureReason());
        assertEquals(1, context.repository.load().pendingExternalEnrollments().size());
        final PendingExternalEnrollmentRecord pending = context.repository.load().pendingExternalEnrollments().getFirst();
        assertEquals(PendingExternalEnrollmentState.PENDING, pending.state());
        assertEquals(ExternalEnrollmentService.externalSubjectHash(evidence), pending.externalSubjectHash());
        assertAuditOperation(context, SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_PENDING_CREATED);
        assertAuditRedacted(context, "alice@example.com");

        context.service.authenticate(AuthenticationRequest.externalEvidence("oidc-provider", evidence, null, 0, List.of()));
        assertEquals(1, context.repository.load().pendingExternalEnrollments().size());
        assertEquals(2, context.repository.load().pendingExternalEnrollments().getFirst().attemptCount());
        assertAuditOperation(context, SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_PENDING_UPDATED);
        final String stored = Files.readString(context.repository.identityFile(), StandardCharsets.UTF_8);
        assertFalse(stored.contains("alice@example.com"));
    }

    @Test
    void autoCreateLowExternalEnrollmentCreatesLowSubjectAndSession() throws java.io.IOException {
        final TestContext context = newContext(EgothorServerRuntimeMode.PRODUCTION);
        context.repository.createExternalProvider(externalProvider("oidc-provider", true));
        final ExternalIdentityEvidence evidence = externalEvidence("oidc-provider", "alice@example.com", null);
        enrollmentService(context).upsertPolicy(
                enrollmentPolicy(ExternalEnrollmentPolicyMode.AUTO_CREATE_LOW, ExternalEnrollmentMatchMode.ANY,
                        null, null, false, List.of()),
                SUBJECT_ID);

        final AuthenticationResult authenticated = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "oidc-provider",
                evidence,
                null,
                0,
                List.of()));

        assertTrue(authenticated.authenticated());
        assertNotEquals(SUBJECT_ID, authenticated.session().subjectId());
        assertEquals("PUBLIC", authenticated.session().activeClearanceLabel());
        assertEquals(0, authenticated.session().activeClearanceRank());
        assertEquals("LOW", authenticated.session().integrityLabel());
        assertEquals(0, authenticated.session().integrityRank());
        assertTrue(authenticated.session().identityPermissions().isEmpty());
        assertEquals(1, context.repository.load().externalMappings().size());
        assertTrue(context.repository.load().apiKeyCredentials().isEmpty());
        assertTrue(context.repository.load().localPasswordCredentials().isEmpty());
        final IdentitySubjectRecord subject = context.repository.load().subject(authenticated.session().subjectId());
        assertTrue(subject.roleIds().isEmpty());
        assertTrue(subject.groupIds().isEmpty());
        assertTrue(subject.compartments().isEmpty());
        assertEquals("low", subject.extensionAttributes().get("external-provisioning"));
        assertEquals("unverified", subject.extensionAttributes().get("external-verification"));
        assertAuditOperation(context, SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_AUTO_CREATED_LOW);
        assertAuditRedacted(context, "alice@example.com");
        final String stored = Files.readString(context.repository.identityFile(), StandardCharsets.UTF_8);
        assertFalse(stored.contains("alice@example.com"));
    }

    @Test
    void autoBindExistingLowExternalEnrollmentRequiresExactLowTarget() {
        final TestContext context = newContext(EgothorServerRuntimeMode.PRODUCTION);
        context.repository.createExternalProvider(externalProvider("oidc-provider", true));
        context.repository.createSubject(subject(SECOND_SUBJECT_ID, true, List.of(), "PUBLIC", 0, List.of()));
        final ExternalIdentityEvidence evidence = externalEvidence("oidc-provider", "alice@example.com", null);
        enrollmentService(context).upsertPolicy(
                enrollmentPolicy(ExternalEnrollmentPolicyMode.AUTO_BIND_EXISTING_LOW,
                        ExternalEnrollmentMatchMode.EXACT_SUBJECT_HASH,
                        ExternalEnrollmentService.externalSubjectHash(evidence),
                        SECOND_SUBJECT_ID,
                        false,
                        List.of()),
                SUBJECT_ID);

        final IdentitySubjectRecord before = context.repository.load().subject(SECOND_SUBJECT_ID);
        final AuthenticationResult authenticated = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "oidc-provider",
                evidence,
                null,
                0,
                List.of()));

        assertTrue(authenticated.authenticated());
        assertEquals(SECOND_SUBJECT_ID, authenticated.session().subjectId());
        assertEquals(before, context.repository.load().subject(SECOND_SUBJECT_ID));
        assertEquals(1, context.repository.load().externalMappings().size());
        assertAuditOperation(context, SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_AUTO_BOUND_LOW);
        assertAuditRedacted(context, "alice@example.com");
    }

    @Test
    void autoCreateLowExternalEnrollmentRejectsElevatedPolicyDefaults() {
        final TestContext context = newContext(EgothorServerRuntimeMode.PRODUCTION);
        context.repository.createExternalProvider(externalProvider("oidc-provider", true));
        final ExternalEnrollmentService service = enrollmentService(context);

        assertThrows(IdentityRepositoryFormatException.class, () -> service.upsertPolicy(
                enrollmentPolicy(
                        ExternalEnrollmentPolicyMode.AUTO_CREATE_LOW,
                        ExternalEnrollmentMatchMode.ANY,
                        null,
                        null,
                        false,
                        "PUBLIC",
                        1,
                        "LOW",
                        0,
                        List.of(),
                        List.of(),
                        List.of()),
                SUBJECT_ID));
        assertThrows(IdentityRepositoryFormatException.class, () -> service.upsertPolicy(
                enrollmentPolicy(
                        ExternalEnrollmentPolicyMode.AUTO_CREATE_LOW,
                        ExternalEnrollmentMatchMode.ANY,
                        null,
                        null,
                        false,
                        "PUBLIC",
                        0,
                        "LOW",
                        1,
                        List.of(),
                        List.of(),
                        List.of()),
                SUBJECT_ID));
        assertThrows(IdentityRepositoryFormatException.class, () -> service.upsertPolicy(
                enrollmentPolicy(
                        ExternalEnrollmentPolicyMode.AUTO_CREATE_LOW,
                        ExternalEnrollmentMatchMode.ANY,
                        null,
                        null,
                        false,
                        "PUBLIC",
                        0,
                        "LOW",
                        0,
                        List.of("ALPHA"),
                        List.of(),
                        List.of()),
                SUBJECT_ID));
        assertThrows(IdentityRepositoryFormatException.class, () -> service.upsertPolicy(
                enrollmentPolicy(
                        ExternalEnrollmentPolicyMode.AUTO_CREATE_LOW,
                        ExternalEnrollmentMatchMode.ANY,
                        null,
                        null,
                        false,
                        "PUBLIC",
                        0,
                        "LOW",
                        0,
                        List.of(),
                        List.of("group-operators"),
                        List.of("security-admin")),
                SUBJECT_ID));
    }

    @Test
    void autoBindExistingLowExternalEnrollmentRejectsAnyAndPrivilegedTarget() {
        final TestContext context = newContext(EgothorServerRuntimeMode.PRODUCTION);
        context.repository.createExternalProvider(externalProvider("oidc-provider", true));
        context.repository.createRole(role("security-admin", List.of(IdentityPermission.SECURITY_ADMIN)));
        context.repository.createSubject(subject(SECOND_SUBJECT_ID, true, List.of("security-admin"), "PUBLIC", 0,
                List.of()));
        final ExternalIdentityEvidence evidence = externalEvidence("oidc-provider", "alice@example.com", null);
        final ExternalEnrollmentService service = enrollmentService(context);

        assertThrows(IdentityRepositoryFormatException.class, () -> service.upsertPolicy(
                enrollmentPolicy(ExternalEnrollmentPolicyMode.AUTO_BIND_EXISTING_LOW,
                        ExternalEnrollmentMatchMode.ANY,
                        null,
                        SECOND_SUBJECT_ID,
                        false,
                        List.of()),
                SUBJECT_ID));

        service.upsertPolicy(
                enrollmentPolicy(ExternalEnrollmentPolicyMode.AUTO_BIND_EXISTING_LOW,
                        ExternalEnrollmentMatchMode.EXACT_SUBJECT_HASH,
                        ExternalEnrollmentService.externalSubjectHash(evidence),
                        SECOND_SUBJECT_ID,
                        false,
                        List.of()),
                SUBJECT_ID);
        final AuthenticationResult rejected = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "oidc-provider",
                evidence,
                null,
                0,
                List.of()));

        assertFalse(rejected.authenticated());
        assertEquals(AuthenticationFailureReason.NO_BINDING_FOUND, rejected.failureReason());
        assertTrue(context.repository.load().externalMappings().isEmpty());
        assertAuditOperation(context, SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_DENIED);
    }

    @Test
    void externalEvidenceValidationFailuresAreStructured() {
        final TestContext context = newContext(EgothorServerRuntimeMode.PRODUCTION);
        context.repository.createSubject(subject(true, List.of()));
        context.repository.createExternalProvider(externalProvider("oidc-provider", false));

        final AuthenticationResult disabledProvider = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "oidc-provider",
                externalEvidence("oidc-provider", "alice@example.com", null),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.PROVIDER_DISABLED, disabledProvider.failureReason());

        context.repository.updateExternalProvider(externalProvider("oidc-provider", true, false, true));
        final ExternalIdentityEvidence providerEligibilityEvidence =
                externalEvidence("oidc-provider", "alice@example.com", null);
        final AuthenticationResult developmentOnlyProvider = context.service.authenticate(
                AuthenticationRequest.externalEvidence(
                        "oidc-provider",
                        providerEligibilityEvidence,
                        null,
                        0,
                        List.of()));
        assertEquals(AuthenticationFailureReason.PROVIDER_UNSUPPORTED, developmentOnlyProvider.failureReason());

        final IdentityOperationAuthorization authorization = new IdentityOperationAuthorization(
                true,
                IdentityOperation.CREATE_EXTERNAL_BINDING,
                SUBJECT_ID,
                BindingAuthorizationKind.ADMIN_APPROVED,
                SHA_C);
        final ExternalIdentityBindingService bindingService =
                new ExternalIdentityBindingService(context.repository, context.runtimeContext);
        assertThrows(IdentityRepositoryFormatException.class, () -> bindingService.createBinding(
                SUBJECT_ID,
                providerEligibilityEvidence,
                authorization));

        context.repository.updateExternalProvider(externalProvider("oidc-provider", true, false, false));
        final AuthenticationResult nonProductionProvider = context.service.authenticate(
                AuthenticationRequest.externalEvidence(
                        "oidc-provider",
                        providerEligibilityEvidence,
                        null,
                        0,
                        List.of()));
        assertEquals(AuthenticationFailureReason.PROVIDER_UNSUPPORTED, nonProductionProvider.failureReason());
        assertThrows(IdentityRepositoryFormatException.class, () -> bindingService.createBinding(
                SUBJECT_ID,
                providerEligibilityEvidence,
                authorization));

        context.repository.updateExternalProvider(externalProvider("oidc-provider", true));
        final AuthenticationResult eligibleProvider = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "oidc-provider",
                providerEligibilityEvidence,
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.NO_BINDING_FOUND, eligibleProvider.failureReason());

        final AuthenticationRuntimeContext developmentRuntimeContext = AuthenticationRuntimeContext.of(
                EgothorServerRuntimeMode.DEVELOPMENT,
                EgothorAccessControlMode.DEVELOPMENT_INSECURE,
                Clock.fixed(Instant.parse(NOW), ZoneOffset.UTC),
                context.secretReferences);
        assertTrue(new ExternalEvidenceValidator()
                .validate(
                        externalProvider("oidc-provider", true, false, true),
                        providerEligibilityEvidence,
                        developmentRuntimeContext)
                .valid());
        final ExternalEvidenceValidationResult disabledDevelopmentProvider = new ExternalEvidenceValidator()
                .validate(
                        externalProvider("oidc-provider", false, false, true),
                        providerEligibilityEvidence,
                        developmentRuntimeContext);
        assertFalse(disabledDevelopmentProvider.valid());
        assertEquals(AuthenticationFailureReason.PROVIDER_DISABLED, disabledDevelopmentProvider.failureReason());

        final AuthenticationResult schemaMismatch = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "oidc-provider",
                new ExternalIdentityEvidence(
                        "oidc-provider",
                        "OIDC_SUBJECT",
                        "wrong-schema",
                        "https://issuer.example",
                        "egothor-server",
                        "alice@example.com",
                        "oidc-verifier",
                        SHA_A,
                        NOW,
                        null,
                        "SATISFIED",
                        null,
                        null,
                        SHA_B),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.EVIDENCE_INVALID, schemaMismatch.failureReason());

        final AuthenticationResult expired = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "oidc-provider",
                externalEvidence("oidc-provider", "alice@example.com", "2026-06-04T00:00:00Z"),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.EVIDENCE_EXPIRED, expired.failureReason());

        final AuthenticationResult providerMismatch = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "other-oidc-provider",
                externalEvidence("oidc-provider", "alice@example.com", null),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.EVIDENCE_INVALID, providerMismatch.failureReason());

        final ExternalProviderDescriptorRecord fingerprintProvider =
                externalProviderWithFingerprintPolicy("fingerprint-provider", true);
        context.repository.createExternalProvider(fingerprintProvider);
        final ExternalIdentityEvidence matching = externalEvidenceWithSummaries(
                "fingerprint-provider",
                "fingerprint-subject",
                SHA_C,
                SHA_D);
        assertTrue(new ExternalEvidenceValidator()
                .validate(fingerprintProvider, matching, context.runtimeContext)
                .valid());
        final AuthenticationResult fingerprintNoBinding = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "fingerprint-provider",
                matching,
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.NO_BINDING_FOUND, fingerprintNoBinding.failureReason());

        final AuthenticationResult trustAnchorMismatch = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "fingerprint-provider",
                externalEvidenceWithSummaries("fingerprint-provider", "fingerprint-subject", SHA_A, SHA_D),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.EVIDENCE_INVALID, trustAnchorMismatch.failureReason());

        final AuthenticationResult certificateMismatch = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "fingerprint-provider",
                externalEvidenceWithSummaries("fingerprint-provider", "fingerprint-subject", SHA_C, SHA_A),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.EVIDENCE_INVALID, certificateMismatch.failureReason());

        final AuthenticationResult missingFingerprint = context.service.authenticate(AuthenticationRequest.externalEvidence(
                "fingerprint-provider",
                externalEvidence("fingerprint-provider", "fingerprint-subject", null),
                null,
                0,
                List.of()));
        assertEquals(AuthenticationFailureReason.EVIDENCE_INVALID, missingFingerprint.failureReason());
    }

    @Test
    void trustedProxyCertificateFacadeUsesExistingExternalBindingOnly() {
        final TestContext context = newContext(EgothorServerRuntimeMode.PRODUCTION);
        context.repository.createSubject(subject(true, List.of()));
        context.repository.createExternalProvider(trustedProxyProvider(true));
        final String fingerprint = "sha256:" + "1".repeat(64);
        final TransportAuthenticationFacade facade = TransportAuthenticationFacade.apiKeyAndTrustedProxy(
                context.repository,
                secretResolutionService(Map.of()),
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                Clock.fixed(Instant.parse(NOW), ZoneOffset.UTC),
                Map.of(),
                "trusted-proxy-mtls",
                new DeterministicSecureRandom());

        final TransportAuthenticationFacade.TransportAuthenticationOutcome unbound =
                facade.authenticateTrustedProxyCertificate(
                        "trusted-proxy-mtls",
                        fingerprint,
                        null,
                        null,
                        null,
                        Instant.parse(NOW));
        assertFalse(unbound.authenticated());

        final ExternalIdentityEvidence evidence = new ExternalIdentityEvidence(
                "trusted-proxy-mtls",
                "MTLS_CLIENT_CERTIFICATE",
                "egothor-trusted-proxy-mtls-v1",
                null,
                "egothor-server",
                fingerprint,
                "trusted-reverse-proxy",
                fingerprint,
                NOW,
                null,
                "CERTIFICATE_VERIFIED",
                null,
                fingerprint,
                null);
        final IdentityOperationAuthorization authorization = new IdentityOperationAuthorization(
                true,
                IdentityOperation.CREATE_EXTERNAL_BINDING,
                SUBJECT_ID,
                BindingAuthorizationKind.ADMIN_APPROVED,
                SHA_C);
        new ExternalIdentityBindingService(context.repository, context.runtimeContext)
                .createBinding(SUBJECT_ID, evidence, authorization);

        final TransportAuthenticationFacade.TransportAuthenticationOutcome authenticated =
                facade.authenticateTrustedProxyCertificate(
                        "trusted-proxy-mtls",
                        fingerprint.substring("sha256:".length()),
                        null,
                        null,
                        null,
                        Instant.parse(NOW));
        final TransportAuthenticationFacade.TransportAuthenticationOutcome unknown =
                facade.authenticateTrustedProxyCertificate(
                        "trusted-proxy-mtls",
                        "sha256:" + "2".repeat(64),
                        null,
                        null,
                        null,
                        Instant.parse(NOW));

        assertTrue(authenticated.authenticated());
        assertEquals(SUBJECT_ID, authenticated.session().subjectId());
        assertFalse(unknown.authenticated());
    }

    @Test
    void bindingEvidenceFingerprintCoversPersistedSummaryFields() {
        final BindingEvidenceSummary base = bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_A,
                "oidc-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_D,
                SHA_B);

        assertFingerprintChanges("evidenceKindId", base, bindingEvidenceSummary(
                "SAML2_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_A,
                "oidc-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_D,
                SHA_B));
        assertFingerprintChanges("evidenceSchemaId", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v2",
                "oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_A,
                "oidc-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_D,
                SHA_B));
        assertFingerprintChanges("providerId", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "other-oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_A,
                "oidc-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_D,
                SHA_B));
        assertFingerprintChanges("issuer", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer-alt.example",
                "egothor-server",
                "alice@example.com",
                SHA_A,
                "oidc-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_D,
                SHA_B));
        assertFingerprintChanges("audience", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer.example",
                "egothor-admin",
                "alice@example.com",
                SHA_A,
                "oidc-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_D,
                SHA_B));
        assertFingerprintChanges("stableExternalSubjectId", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "bob@example.com",
                SHA_A,
                "oidc-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_D,
                SHA_B));
        assertFingerprintChanges("proofFingerprint", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_B,
                "oidc-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_D,
                SHA_B));
        assertFingerprintChanges("verificationComponentId", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_A,
                "alternate-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_D,
                SHA_B));
        assertFingerprintChanges("verificationTime", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_A,
                "oidc-verifier",
                "2026-06-04T12:01:00Z",
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_D,
                SHA_B));
        assertFingerprintChanges("expiresAt", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_A,
                "oidc-verifier",
                NOW,
                "2026-06-06T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_D,
                SHA_B));
        assertFingerprintChanges("challengeOrNonceStatus", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_A,
                "oidc-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "REPLAY_CHECKED",
                SHA_C,
                SHA_D,
                SHA_B));
        assertFingerprintChanges("trustAnchorFingerprintSummary", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_A,
                "oidc-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_B,
                SHA_D,
                SHA_B));
        assertFingerprintChanges("certificateFingerprintSummary", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_A,
                "oidc-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_B,
                SHA_B));
        assertFingerprintChanges("claimsDigest", base, bindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-provider",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_A,
                "oidc-verifier",
                NOW,
                "2026-06-05T00:00:00Z",
                "SATISFIED",
                SHA_C,
                SHA_D,
                SHA_D));
    }

    @Test
    void sessionsValidateClearanceCompartmentsSubjectAndIdentityPermissionsOnly() {
        final TestContext context = newContext(EgothorServerRuntimeMode.DEVELOPMENT);
        context.repository.createRole(role("identity-manager", List.of(IdentityPermission.IDENTITY_MANAGE)));
        context.repository.createSubject(subject(true, List.of("identity-manager")));

        final AuthenticationResult lowerClearance = context.service.authenticate(AuthenticationRequest.developmentTrustedName(
                "development-name-provider",
                "local:alice"));

        assertTrue(lowerClearance.authenticated());
        assertTrue(lowerClearance.session().identityPermissions().contains(IdentityPermission.IDENTITY_MANAGE));
        assertFalse(lowerClearance.session().identityPermissions().contains(IdentityPermission.INDEX_READ));
        assertFalse(Files.exists(temporaryDirectory.resolve("sessions")));

        final AuthenticationResult badCompartment = context.service.authenticate(AuthenticationRequest.apiKey(
                "api-key-provider",
                WipeableSecret.copyOf("api-key-missing.value".getBytes(StandardCharsets.UTF_8)),
                "PUBLIC",
                0,
                List.of("BETA")));
        assertEquals(AuthenticationFailureReason.INVALID_CREDENTIAL, badCompartment.failureReason());
    }

    @Test
    void sessionAssurancePoliciesReduceEstablishedSessionsWithoutElevation() {
        final TestContext context = newContext(EgothorServerRuntimeMode.DEVELOPMENT);
        context.repository.createRole(role("identity-manager", List.of(IdentityPermission.IDENTITY_MANAGE)));
        context.repository.createSubject(subject(
                SUBJECT_ID,
                true,
                List.of("identity-manager"),
                "SECRET",
                4,
                List.of("ALPHA", "BETA")));
        context.repository.updateSessionAssurancePolicy(new SessionAssurancePolicyRecord(
                "dev-elevation-attempt",
                true,
                List.of(AuthenticationMethod.DEVELOPMENT_TRUSTED_NAME),
                List.of("development-name-provider"),
                "TOPSECRET",
                9,
                List.of("ALPHA", "BETA", "GAMMA")));

        final AuthenticationResult notElevated = context.service.authenticate(AuthenticationRequest.developmentTrustedName(
                "development-name-provider",
                "local:alice"));

        context.repository.updateSessionAssurancePolicy(new SessionAssurancePolicyRecord(
                "dev-elevation-attempt",
                true,
                List.of(AuthenticationMethod.DEVELOPMENT_TRUSTED_NAME),
                List.of("development-name-provider"),
                "CONFIDENTIAL",
                2,
                List.of("ALPHA")));
        final AuthenticationResult reduced = context.service.authenticate(AuthenticationRequest.developmentTrustedName(
                "development-name-provider",
                "local:alice"));

        assertTrue(notElevated.authenticated());
        assertEquals(4, notElevated.session().activeClearanceRank());
        assertEquals("SECRET", notElevated.session().activeClearanceLabel());
        assertEquals(List.of("ALPHA", "BETA"), notElevated.session().activeCompartments());
        assertTrue(reduced.authenticated());
        assertEquals(2, reduced.session().activeClearanceRank());
        assertEquals("CONFIDENTIAL", reduced.session().activeClearanceLabel());
        assertEquals(List.of("ALPHA"), reduced.session().activeCompartments());
    }

    @Test
    void providerRegistryInventoryAndReporterAreRedacted() {
        final SecretResolutionService resolutionService = secretResolutionService(Map.of());
        final AuthenticationProviderRegistry registry = AuthenticationProviderRegistry.of(
                List.of(
                        new ApiKeyAuthenticationProvider("api-key-provider", resolutionService),
                        new LocalPasswordMfaAuthenticationProvider("local-provider", resolutionService)),
                EgothorServerRuntimeMode.PRODUCTION);
        final AuthenticationProviderInventory inventory = registry.inventory();
        final CapturingHandler handler = new CapturingHandler();
        final Logger logger = Logger.getLogger("auth-test-" + System.nanoTime());
        logger.setUseParentHandlers(false);
        logger.addHandler(handler);
        logger.setLevel(Level.INFO);

        new AuthenticationProviderInventoryReporter(logger).report(inventory);

        assertEquals(2, inventory.entries().size());
        assertTrue(handler.messages().stream().allMatch(message -> message.contains("<redacted>")));
        assertThrows(IdentityRepositoryFormatException.class, () -> AuthenticationProviderRegistry.of(
                List.of(
                        new ApiKeyAuthenticationProvider("duplicate-provider", resolutionService),
                        new ApiKeyAuthenticationProvider("duplicate-provider", resolutionService)),
                EgothorServerRuntimeMode.DEVELOPMENT));
    }

    @Test
    void identityOperationAuthorizerAllowsOnlyIdentityPermissions() {
        final IdentityOperationAuthorizer authorizer = new IdentityOperationAuthorizer();
        final SubjectSession permitted = new SubjectSession(
                "session-11111111-1111-1111-1111-111111111111",
                SUBJECT_ID,
                "domain-alpha",
                AuthenticationMethod.API_KEY,
                "api-key-provider",
                Instant.parse(NOW),
                null,
                "PUBLIC",
                0,
                List.of("ALPHA"),
                "LOW",
                0,
                List.of("identity-role"),
                List.of(),
                java.util.Set.of(IdentityPermission.IDENTITY_MANAGE));
        final SubjectSession denied = new SubjectSession(
                "session-22222222-2222-2222-2222-222222222222",
                SUBJECT_ID,
                "domain-alpha",
                AuthenticationMethod.API_KEY,
                "api-key-provider",
                Instant.parse(NOW),
                null,
                "PUBLIC",
                0,
                List.of("ALPHA"),
                "LOW",
                0,
                List.of("index-role"),
                List.of(),
                java.util.Set.of(IdentityPermission.INDEX_MANAGE));

        assertTrue(authorizer.authorizeSession(permitted, IdentityOperation.ISSUE_API_KEY).authorized());
        assertFalse(authorizer.authorizeSession(denied, IdentityOperation.ISSUE_API_KEY).authorized());
        for (final IdentityPermission permission : List.of(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.INDEX_MANAGE,
                IdentityPermission.INDEX_READ,
                IdentityPermission.INDEX_WRITE,
                IdentityPermission.INDEX_DELETE,
                IdentityPermission.INDEX_DELETE_BY_QUERY)) {
            assertIndexPermissionDoesNotAuthorizeIdentityOperation(authorizer, permission);
        }
        assertTrue(authorizer.authorizeDevelopmentSetup(
                IdentityOperation.CREATE_EXTERNAL_BINDING,
                EgothorServerRuntimeMode.DEVELOPMENT,
                EgothorAccessControlMode.DEVELOPMENT_INSECURE,
                "setup").authorized());
        assertFalse(authorizer.authorizeDevelopmentSetup(
                IdentityOperation.CREATE_EXTERNAL_BINDING,
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                "setup").authorized());
    }

    private static void assertIndexPermissionDoesNotAuthorizeIdentityOperation(
            final IdentityOperationAuthorizer authorizer,
            final IdentityPermission permission) {
        final SubjectSession indexSession = new SubjectSession(
                "session-44444444-4444-4444-4444-444444444444",
                SUBJECT_ID,
                "domain-alpha",
                AuthenticationMethod.API_KEY,
                "api-key-provider",
                Instant.parse(NOW),
                null,
                "PUBLIC",
                0,
                List.of("ALPHA"),
                "LOW",
                0,
                List.of("index-role"),
                List.of(),
                java.util.Set.of(permission));
        assertFalse(authorizer.authorizeSession(
                indexSession,
                IdentityOperation.CREATE_EXTERNAL_BINDING).authorized());
    }

    private TestContext newContext(final EgothorServerRuntimeMode runtimeMode) {
        final FileIdentityRepository repository = new FileIdentityRepository(temporaryDirectory);
        repository.initializeIfAbsent();
        final byte[] apiSecret = "api-verification-secret-material".getBytes(StandardCharsets.UTF_8);
        final byte[] totpSeed = "12345678901234567890".getBytes(StandardCharsets.UTF_8);
        final Map<String, byte[]> secrets = Map.of(
                "api-secret", apiSecret,
                "totp-seed", totpSeed);
        final Map<String, KeyReference> references = Map.of(
                API_SECRET_REF, KeyReference.parse("memory:api-secret"),
                MFA_SECRET_REF, KeyReference.parse("memory:totp-seed"));
        final SecretResolutionService resolutionService = secretResolutionService(secrets);
        final AuthenticationRuntimeContext runtimeContext = AuthenticationRuntimeContext.of(
                runtimeMode,
                runtimeMode == EgothorServerRuntimeMode.DEVELOPMENT
                        ? EgothorAccessControlMode.DEVELOPMENT_INSECURE
                        : EgothorAccessControlMode.REQUIRED,
                Clock.fixed(Instant.parse(NOW), ZoneOffset.UTC),
                references);
        final ArrayList<SecurityAdministrationAuditEvent> auditEvents = new ArrayList<>();
        final ExternalEnrollmentService enrollmentService = new ExternalEnrollmentService(
                repository,
                Clock.fixed(Instant.parse(NOW), ZoneOffset.UTC),
                auditEvents::add);
        final ArrayList<AuthenticationProvider> providers = new ArrayList<>();
        providers.add(new ApiKeyAuthenticationProvider("api-key-provider", resolutionService));
        providers.add(new LocalPasswordMfaAuthenticationProvider("local-provider", resolutionService));
        providers.add(new ExternalEvidenceAuthenticationProvider("oidc-provider", enrollmentService));
        providers.add(new ExternalEvidenceAuthenticationProvider("other-oidc-provider", enrollmentService));
        providers.add(new ExternalEvidenceAuthenticationProvider("fingerprint-provider", enrollmentService));
        if (runtimeMode == EgothorServerRuntimeMode.DEVELOPMENT) {
            providers.add(new DevelopmentTrustedNameAuthenticationProvider("development-name-provider"));
        }
        final AuthenticationProviderRegistry registry = AuthenticationProviderRegistry.of(providers, runtimeMode);
        return new TestContext(
                repository,
                runtimeContext,
                references,
                new AuthenticationService(repository, registry, runtimeContext),
                new ApiKeyIssuer(repository, resolutionService, runtimeContext.secretReferenceResolver(),
                        new DeterministicSecureRandom()),
                totpSeed,
                auditEvents);
    }

    private static SecretResolutionService secretResolutionService(final Map<String, byte[]> secrets) {
        return new SecretResolutionService(SecretProviderRegistry.testDefaults(name -> null, secrets));
    }

    private static SubjectSession sessionFor(
            final IdentitySubjectRecord subject,
            final IdentityRepositorySnapshot snapshot) {
        return new SubjectSession(
                "session-33333333-3333-3333-3333-333333333333",
                subject.subjectId(),
                subject.securityDomainId(),
                AuthenticationMethod.API_KEY,
                "api-key-provider",
                Instant.parse(NOW),
                null,
                subject.maxClearanceLabel(),
                subject.maxClearanceRank(),
                subject.compartments(),
                subject.integrityLabel(),
                subject.integrityRank(),
                subject.roleIds(),
                subject.groupIds(),
                SubjectSessionFactory.permissions(snapshot, subject));
    }

    private static IdentitySubjectRecord subject(final boolean enabled, final List<String> roleIds) {
        return subject(SUBJECT_ID, enabled, roleIds);
    }

    private static IdentitySubjectRecord subject(
            final String subjectId,
            final boolean enabled,
            final List<String> roleIds) {
        return subject(subjectId, enabled, roleIds, "PUBLIC", 0, List.of("ALPHA"));
    }

    private static IdentitySubjectRecord subject(
            final String subjectId,
            final boolean enabled,
            final List<String> roleIds,
            final String maxClearanceLabel,
            final int maxClearanceRank,
            final List<String> compartments) {
        return new IdentitySubjectRecord(
                subjectId,
                enabled,
                "Alice",
                "Local subject",
                "domain-alpha",
                maxClearanceLabel,
                maxClearanceRank,
                compartments,
                "LOW",
                0,
                roleIds,
                List.of(),
                List.of("local:alice"),
                Map.of());
    }

    private static IdentityRoleRecord role(final String roleId, final List<IdentityPermission> permissions) {
        return new IdentityRoleRecord(roleId, true, "Role " + roleId, null, permissions);
    }

    private static ExternalProviderDescriptorRecord localProvider(final String providerId, final boolean enabled) {
        return new ExternalProviderDescriptorRecord(
                providerId,
                enabled,
                "local-credential-mfa",
                "1",
                "local-credential-mfa",
                "local-credential-mfa-v1",
                true,
                false,
                Map.of(),
                SHA_C,
                SHA_D,
                List.of("LOCAL_CREDENTIAL_MFA"));
    }

    private static ExternalProviderDescriptorRecord externalProvider(final String providerId, final boolean enabled) {
        return externalProvider(providerId, enabled, true, false);
    }

    private static ExternalProviderDescriptorRecord externalProvider(
            final String providerId,
            final boolean enabled,
            final boolean productionEligible,
            final boolean developmentOnly) {
        return new ExternalProviderDescriptorRecord(
                providerId,
                enabled,
                "oidc-normalized-provider",
                "1",
                "oidc-generic",
                "oidc-normalized-v1",
                productionEligible,
                developmentOnly,
                Map.of("required-issuer", "https://issuer.example", "required-audience", "egothor-server"),
                SHA_C,
                SHA_D,
                List.of("OIDC_SUBJECT"));
    }

    private static ExternalProviderDescriptorRecord externalProviderWithFingerprintPolicy(
            final String providerId,
            final boolean enabled) {
        return new ExternalProviderDescriptorRecord(
                providerId,
                enabled,
                "oidc-normalized-provider",
                "1",
                "oidc-generic",
                "oidc-normalized-v1",
                true,
                false,
                Map.of(
                        "required-issuer", "https://issuer.example",
                        "required-audience", "egothor-server",
                        "required-trust-anchor-fingerprint-summary", SHA_C,
                        "required-certificate-fingerprint-summary", SHA_D),
                SHA_C,
                SHA_D,
                List.of("OIDC_SUBJECT"));
    }

    private static ExternalProviderDescriptorRecord trustedProxyProvider(final boolean enabled) {
        return new ExternalProviderDescriptorRecord(
                "trusted-proxy-mtls",
                enabled,
                "trusted-reverse-proxy-mtls",
                "1",
                "trusted-proxy-mtls",
                "egothor-trusted-proxy-mtls-v1",
                true,
                false,
                Map.of("required-audience", "egothor-server"),
                SHA_C,
                SHA_D,
                List.of("MTLS_CLIENT_CERTIFICATE"));
    }

    private static ApiKeyCredentialRecord apiCredential(
            final String credentialId,
            final boolean enabled,
            final String notBefore,
            final String notAfter,
            final String secretRef,
            final String verifier) {
        return new ApiKeyCredentialRecord(
                credentialId,
                SUBJECT_ID,
                enabled,
                notBefore,
                notAfter,
                "HMAC_SHA256_FULL",
                1,
                secretRef,
                "0123456789abcdef0123456789abcdef",
                verifier);
    }

    private static ExternalIdentityEvidence externalEvidence(
            final String providerId,
            final String stableExternalSubjectId,
            final String expiresAt) {
        return new ExternalIdentityEvidence(
                providerId,
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "https://issuer.example",
                "egothor-server",
                stableExternalSubjectId,
                "oidc-verifier",
                SHA_A,
                expiresAt == null ? NOW : "2026-06-03T00:00:00Z",
                expiresAt,
                "SATISFIED",
                null,
                null,
                SHA_B);
    }

    private static ExternalEnrollmentService enrollmentService(final TestContext context) {
        return new ExternalEnrollmentService(
                context.repository(),
                Clock.fixed(Instant.parse(NOW), ZoneOffset.UTC),
                context.auditEvents()::add);
    }

    private static ExternalEnrollmentPolicyAdministrationRequest enrollmentPolicy(
            final ExternalEnrollmentPolicyMode mode,
            final ExternalEnrollmentMatchMode matchMode,
            final String externalSubjectHash,
            final String targetSubjectId,
            final boolean fallbackToPending,
            final List<String> compartments) {
        return enrollmentPolicy(
                mode,
                matchMode,
                externalSubjectHash,
                targetSubjectId,
                fallbackToPending,
                "PUBLIC",
                0,
                "LOW",
                0,
                compartments,
                List.of(),
                List.of());
    }

    private static ExternalEnrollmentPolicyAdministrationRequest enrollmentPolicy(
            final ExternalEnrollmentPolicyMode mode,
            final ExternalEnrollmentMatchMode matchMode,
            final String externalSubjectHash,
            final String targetSubjectId,
            final boolean fallbackToPending,
            final String clearanceLabel,
            final int clearanceRank,
            final String integrityLabel,
            final int integrityRank,
            final List<String> compartments,
            final List<String> groupIds,
            final List<String> roleIds) {
        return new ExternalEnrollmentPolicyAdministrationRequest(
                "policy-primary",
                true,
                mode,
                "oidc-provider",
                "oidc-generic",
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "https://issuer.example",
                "egothor-server",
                "oidc-verifier",
                null,
                null,
                matchMode,
                externalSubjectHash,
                List.of("sub"),
                "domain-alpha",
                clearanceLabel,
                clearanceRank,
                integrityLabel,
                integrityRank,
                compartments,
                groupIds,
                roleIds,
                targetSubjectId,
                fallbackToPending,
                ExternalEnrollmentPolicyRecord.DEFAULT_PENDING_TTL_MINUTES);
    }

    private static void assertAuditOperation(
            final TestContext context,
            final SecurityAdministrationOperation operation) {
        assertTrue(
                context.auditEvents().stream().anyMatch(event -> event.operation() == operation),
                operation + " audit event must be present.");
    }

    private static void assertAuditRedacted(final TestContext context, final String rawValue) {
        for (final SecurityAdministrationAuditEvent event : context.auditEvents()) {
            assertFalse(event.toString().contains(rawValue));
        }
    }

    private static ExternalIdentityEvidence externalEvidenceWithSummaries(
            final String providerId,
            final String stableExternalSubjectId,
            final String trustAnchorFingerprintSummary,
            final String certificateFingerprintSummary) {
        return new ExternalIdentityEvidence(
                providerId,
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "https://issuer.example",
                "egothor-server",
                stableExternalSubjectId,
                "oidc-verifier",
                SHA_A,
                NOW,
                null,
                "SATISFIED",
                trustAnchorFingerprintSummary,
                certificateFingerprintSummary,
                SHA_B);
    }

    private static BindingEvidenceSummary bindingEvidenceSummary(
            final String evidenceKindId,
            final String evidenceSchemaId,
            final String providerId,
            final String issuer,
            final String audience,
            final String stableExternalSubjectId,
            final String proofFingerprint,
            final String verificationComponentId,
            final String verificationTime,
            final String expiresAt,
            final String challengeOrNonceStatus,
            final String trustAnchorFingerprintSummary,
            final String certificateFingerprintSummary,
            final String claimsDigest) {
        return new BindingEvidenceSummary(
                evidenceKindId,
                evidenceSchemaId,
                providerId,
                issuer,
                audience,
                stableExternalSubjectId,
                proofFingerprint,
                verificationComponentId,
                verificationTime,
                expiresAt,
                challengeOrNonceStatus,
                trustAnchorFingerprintSummary,
                certificateFingerprintSummary,
                claimsDigest);
    }

    private static void assertFingerprintChanges(
            final String fieldName,
            final BindingEvidenceSummary base,
            final BindingEvidenceSummary changed) {
        assertNotEquals(
                ExternalIdentityBindingService.evidenceFingerprint(base),
                ExternalIdentityBindingService.evidenceFingerprint(changed),
                fieldName + " must participate in evidenceFingerprint.");
    }

    private static byte[] repeatedBytes(final int length, final byte value) {
        final byte[] bytes = new byte[length];
        for (int index = 0; index < bytes.length; index++) {
            bytes[index] = value;
        }
        return bytes;
    }

    private record TestContext(
            FileIdentityRepository repository,
            AuthenticationRuntimeContext runtimeContext,
            Map<String, KeyReference> secretReferences,
            AuthenticationService service,
            ApiKeyIssuer issuer,
            byte[] totpSeed,
            List<SecurityAdministrationAuditEvent> auditEvents) {
    }

    private static final class DeterministicSecureRandom extends SecureRandom {

        private static final long serialVersionUID = 1L;

        private int next;

        @Override
        public void nextBytes(final byte[] bytes) {
            for (int index = 0; index < bytes.length; index++) {
                bytes[index] = (byte) (next & 0xff);
                next++;
            }
        }
    }

    private static final class CapturingHandler extends Handler {

        private final List<String> messages = new ArrayList<>();

        @Override
        public void publish(final LogRecord record) {
            messages.add(record.getMessage());
        }

        @Override
        public void flush() {
            // No buffered output.
        }

        @Override
        public void close() {
            messages.clear();
        }

        List<String> messages() {
            return messages;
        }
    }
}
