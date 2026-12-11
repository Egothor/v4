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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorRecoveryDeliveryConfiguration;
import org.egothor.server.configuration.EgothorRecoveryDeliveryProviderKind;
import org.egothor.server.configuration.EgothorRecoverySmtpAuthMode;
import org.egothor.server.configuration.EgothorRecoverySmtpTlsMode;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.SecretProviderRegistry;
import org.egothor.server.internal.secrets.SecretResolutionService;
import org.egothor.server.internal.secrets.WipeableSecret;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationOperation;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.security.SecurityAdministrationStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class LocalAccountRecoveryServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-13T12:00:00Z"), ZoneOffset.UTC);
    private static final String USERNAME = "alice";
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String ADMIN_ID = "sub-22222222-2222-2222-2222-222222222222";
    private static final String SHA_A = "sha256:" + "a".repeat(64);
    private static final String SHA_B = "sha256:" + "b".repeat(64);
    private static final String MFA_SECRET_REF = "mfa-totp-primary";

    @TempDir
    private java.nio.file.Path temporaryDirectory;
    private int fixtureCounter;

    @Test
    void administrationMutationResponsesReflectStoredRecoveryState() {
        final Fixture fixture = fixture(true);

        final LocalAccountRecoveryService.RecoveryAdministrationResult issued =
                fixture.service.issueRecovery(fixture.adminSession, SUBJECT_ID, 15, true);
        final LocalAccountRecoveryService.RecoveryAdministrationResult issuedState =
                fixture.service.recoveryState(fixture.adminSession, SUBJECT_ID);
        assertEquals(SecurityAdministrationStatus.SUCCESS, issued.status());
        assertTrue(issued.contactPresent());
        assertTrue(issued.activeRecovery());
        assertTrue(issued.totpRebindRequired());
        assertEquals(issuedState.expiresAt(), issued.expiresAt());

        final LocalAccountRecoveryService.RecoveryAdministrationResult updated =
                fixture.service.updateContact(fixture.adminSession, SUBJECT_ID, "new@example.test", false);
        final LocalAccountRecoveryService.RecoveryAdministrationResult updatedState =
                fixture.service.recoveryState(fixture.adminSession, SUBJECT_ID);
        assertTrue(updated.contactPresent());
        assertTrue(updated.activeRecovery());
        assertTrue(updated.totpRebindRequired());
        assertEquals(updatedState.expiresAt(), updated.expiresAt());

        final LocalAccountRecoveryService.RecoveryAdministrationResult invalidated =
                fixture.service.invalidateRecovery(fixture.adminSession, SUBJECT_ID);
        assertTrue(invalidated.contactPresent());
        assertFalse(invalidated.activeRecovery());
        assertFalse(invalidated.totpRebindRequired());
        assertNull(invalidated.expiresAt());

        final LocalAccountRecoveryService.RecoveryAdministrationResult cleared =
                fixture.service.updateContact(fixture.adminSession, SUBJECT_ID, null, true);
        assertFalse(cleared.contactPresent());
        assertFalse(cleared.activeRecovery());
    }

    @Test
    void selfServiceRecoveryStateDistinguishesEnabledDisabledAndMissingDelivery() {
        final Fixture enabled = fixture(
                true,
                CLOCK,
                new RecordingRecoveryDeliveryProvider(true),
                RecoveryRequestThrottle.defaults(CLOCK));
        final Fixture disabled = fixture(
                true,
                CLOCK,
                new RecordingRecoveryDeliveryProvider(false),
                RecoveryRequestThrottle.defaults(CLOCK));
        final Fixture missingDelivery = fixture(true);

        assertEquals(RecoveryDeliveryState.ENABLED, enabled.service.selfServiceRecoveryState());
        assertEquals(RecoveryDeliveryState.DISABLED, disabled.service.selfServiceRecoveryState());
        assertEquals(RecoveryDeliveryState.UNAVAILABLE_MISSING_DELIVERY,
                missingDelivery.service.selfServiceRecoveryState());
    }

    @Test
    void recoveryResetsPasswordAndStoresOnlyVerificationMaterial() {
        final Fixture fixture = fixture(true);
        final LocalAccountRecoveryService.RecoveryAdministrationResult issued =
                fixture.service.issueRecovery(fixture.adminSession, SUBJECT_ID, 15, false);

        assertEquals(SecurityAdministrationStatus.SUCCESS, issued.status());
        assertEquals("alice@example.test", issued.contactValue());
        assertNotNull(issued.recoverySecret());
        final LocalAccountRecoveryRecord stored = fixture.repository.load().activeRecoveryForSubject(SUBJECT_ID);
        assertFalse(stored.recoveryVerifier().contains(issued.recoverySecret()));
        assertFalse(stored.recoverySalt().contains(issued.recoverySecret()));

        final LocalAccountRecoveryService.RecoveryConfirmationResult confirmed =
                fixture.service.confirmRecovery(USERNAME, issued.recoverySecret());
        assertEquals(SecurityAdministrationStatus.SUCCESS, confirmed.status());
        assertNotNull(confirmed.passwordRecoveryToken());
        assertNull(confirmed.totpRecoveryToken());
        assertEquals(
                SecurityAdministrationStatus.REJECTED,
                fixture.service.confirmRecovery(USERNAME, issued.recoverySecret()).status());

        final byte[] newPassword = "new recovery password".getBytes(StandardCharsets.UTF_8);
        final LocalAccountRecoveryService.RecoveryCompletionResult completed =
                fixture.service.completePassword(confirmed.passwordRecoveryToken(), newPassword);
        assertEquals(SecurityAdministrationStatus.SUCCESS, completed.status());
        assertFalse(completed.totpPendingRebind());
        assertFalse(authenticate(fixture, "old password"));
        assertTrue(authenticate(fixture, "new recovery password"));
        assertEquals(SecurityAdministrationOperation.COMPLETE_RECOVERY_PASSWORD,
                fixture.auditEvents.get(fixture.auditEvents.size() - 1).operation());
        assertTrue(fixture.auditEvents.stream()
                .noneMatch(event -> event.payload().toString().contains(issued.recoverySecret())));
    }

    @Test
    void totpRecoveryFailsClosedUntilUserRebindsProviderOwnedSecret() {
        final Fixture fixture = fixture(true);
        final LocalAccountRecoveryService.RecoveryAdministrationResult issued =
                fixture.service.issueRecovery(fixture.adminSession, SUBJECT_ID, 15, true);
        assertEquals(SecurityAdministrationStatus.SUCCESS, issued.status());
        assertFalse(authenticate(fixture, "old password"));

        final LocalAccountRecoveryService.RecoveryConfirmationResult confirmed =
                fixture.service.confirmRecovery(USERNAME, issued.recoverySecret());
        assertNotNull(confirmed.totpRecoveryToken());
        final byte[] newPassword = "new recovery password".getBytes(StandardCharsets.UTF_8);
        assertEquals(SecurityAdministrationStatus.SUCCESS,
                fixture.service.completePassword(confirmed.passwordRecoveryToken(), newPassword).status());
        assertFalse(authenticate(fixture, "new recovery password"));

        final LocalAccountRecoveryService.RecoveryCompletionResult rebound =
                fixture.service.completeTotp(confirmed.totpRecoveryToken());
        assertEquals(SecurityAdministrationStatus.SUCCESS, rebound.status());
        assertNotNull(rebound.totpProvisioningSecret());
        final byte[] reboundSeed = decodeBase32(rebound.totpProvisioningSecret());
        final byte[] reboundCode = AuthenticationCrypto.totpBytes(
                reboundSeed,
                "HmacSHA1",
                6,
                30,
                Instant.now(CLOCK));
        assertTrue(authenticate(fixture, "new recovery password", reboundCode));
        assertTrue(fixture.auditEvents.stream()
                .anyMatch(event -> event.operation() == SecurityAdministrationOperation.COMPLETE_RECOVERY_TOTP));
    }

    @Test
    void totpCompletionBeforePasswordIsRejectedAndKeepsOrdinaryLoginClosed() {
        final Fixture fixture = fixture(true);
        final LocalAccountRecoveryService.RecoveryAdministrationResult issued =
                fixture.service.issueRecovery(fixture.adminSession, SUBJECT_ID, 15, true);
        final LocalAccountRecoveryService.RecoveryConfirmationResult confirmed =
                fixture.service.confirmRecovery(USERNAME, issued.recoverySecret());

        final LocalAccountRecoveryService.RecoveryCompletionResult rejected =
                fixture.service.completeTotp(confirmed.totpRecoveryToken());

        assertEquals(SecurityAdministrationStatus.REJECTED, rejected.status());
        assertEquals(SecurityAdministrationReason.RECOVERY_SEQUENCE_INVALID, rejected.reason());
        assertNull(rejected.totpProvisioningSecret());
        assertFalse(authenticate(fixture, "old password"));

        final byte[] newPassword = "new recovery password".getBytes(StandardCharsets.UTF_8);
        assertEquals(SecurityAdministrationStatus.SUCCESS,
                fixture.service.completePassword(confirmed.passwordRecoveryToken(), newPassword).status());
        assertFalse(authenticate(fixture, "old password"));
        assertFalse(authenticate(fixture, "new recovery password"));

        final LocalAccountRecoveryService.RecoveryCompletionResult rebound =
                fixture.service.completeTotp(confirmed.totpRecoveryToken());
        assertEquals(SecurityAdministrationStatus.SUCCESS, rebound.status());
        final byte[] reboundCode = AuthenticationCrypto.totpBytes(
                decodeBase32(rebound.totpProvisioningSecret()),
                "HmacSHA1",
                6,
                30,
                Instant.now(CLOCK));
        assertFalse(authenticate(fixture, "old password", reboundCode));
        assertTrue(authenticate(fixture, "new recovery password", reboundCode));
    }

    @Test
    void totpTransactionRejectsReuseExpirationAndDisabledAccounts() {
        final Fixture reused = fixture(true);
        final LocalAccountRecoveryService.RecoveryConfirmationResult confirmed =
                confirmTotpRecoveryAfterPassword(reused);
        assertEquals(SecurityAdministrationStatus.SUCCESS,
                reused.service.completeTotp(confirmed.totpRecoveryToken()).status());
        assertEquals(SecurityAdministrationStatus.REJECTED,
                reused.service.completeTotp(confirmed.totpRecoveryToken()).status());

        final Fixture expired = fixture(true);
        final LocalAccountRecoveryService.RecoveryConfirmationResult expiredConfirmation =
                confirmTotpRecoveryAfterPassword(expired);
        final LocalAccountRecoveryService expiredService = serviceAt(
                expired,
                Clock.fixed(CLOCK.instant().plus(Duration.ofMinutes(2)), ZoneOffset.UTC));
        assertEquals(SecurityAdministrationStatus.REJECTED,
                expiredService.completeTotp(expiredConfirmation.totpRecoveryToken()).status());

        final Fixture disabled = fixture(true);
        final LocalAccountRecoveryService.RecoveryConfirmationResult disabledConfirmation =
                confirmTotpRecoveryAfterPassword(disabled);
        disabled.repository.disableSubject(SUBJECT_ID);
        assertEquals(SecurityAdministrationStatus.REJECTED,
                disabled.service.completeTotp(disabledConfirmation.totpRecoveryToken()).status());
    }

    @Test
    void completionTokenLookupPerformsSingleVerifierOperation() {
        final CountingRecoveryVerifier verifier = new CountingRecoveryVerifier();
        final Fixture fixture = fixture(
                true,
                CLOCK,
                DisabledRecoveryDeliveryProvider.instance(),
                RecoveryRequestThrottle.defaults(CLOCK),
                verifier);
        final LocalAccountRecoveryService.RecoveryConfirmationResult confirmed =
                issueConfirmedRecoveryForSubject(fixture, SUBJECT_ID, USERNAME, true);
        for (int index = 0; index < 5; index++) {
            final String subjectId = "sub-33333333-3333-3333-3333-33333333333" + index;
            final String username = "user" + index;
            createOrdinaryLocalSubject(fixture, subjectId, username, username + "@example.test");
            issueConfirmedRecoveryForSubject(fixture, subjectId, username, true);
        }
        final String recoveryId = fixture.repository.load().activeRecoveryForSubject(SUBJECT_ID).recoveryId();

        verifier.reset();
        assertEquals(SecurityAdministrationStatus.REJECTED,
                fixture.service.completePassword("egt-rec-pw-v1.recovery-00000000-0000-0000-0000-000000000000."
                        + "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", "another password".getBytes(StandardCharsets.UTF_8))
                        .status());
        assertEquals(0, verifier.verifyCalls);
        assertEquals(1, verifier.dummyVerifyCalls);

        verifier.reset();
        assertEquals(SecurityAdministrationStatus.REJECTED,
                fixture.service.completePassword(
                        "egt-rec-pw-v1." + recoveryId + ".AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
                        "another password".getBytes(StandardCharsets.UTF_8))
                        .status());
        assertEquals(1, verifier.verifyCalls);
        assertEquals(0, verifier.dummyVerifyCalls);

        verifier.reset();
        assertEquals(SecurityAdministrationStatus.REJECTED,
                fixture.service.completeTotp("egt-rec-totp-v1.recovery-00000000-0000-0000-0000-000000000000."
                        + "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA").status());
        assertEquals(0, verifier.verifyCalls);
        assertEquals(1, verifier.dummyVerifyCalls);

        verifier.reset();
        assertEquals(SecurityAdministrationStatus.REJECTED,
                fixture.service.completeTotp(confirmed.passwordRecoveryToken()).status());
        assertEquals(0, verifier.verifyCalls);
        assertEquals(1, verifier.dummyVerifyCalls);

        verifier.reset();
        assertEquals(SecurityAdministrationStatus.REJECTED,
                fixture.service.completePassword(confirmed.totpRecoveryToken(), "another password".getBytes(
                        StandardCharsets.UTF_8)).status());
        assertEquals(0, verifier.verifyCalls);
        assertEquals(1, verifier.dummyVerifyCalls);
    }

    @Test
    void confirmationNegativePathsUseComparableVerifierOperation() {
        final CountingRecoveryVerifier verifier = new CountingRecoveryVerifier();
        final Fixture fixture = fixture(
                true,
                CLOCK,
                DisabledRecoveryDeliveryProvider.instance(),
                RecoveryRequestThrottle.defaults(CLOCK),
                verifier);
        final LocalAccountRecoveryService.RecoveryAdministrationResult issued =
                fixture.service.issueRecovery(fixture.adminSession, SUBJECT_ID, 15, false);
        createOrdinaryLocalSubject(
                fixture,
                "sub-44444444-4444-4444-4444-444444444444",
                "inactive",
                "inactive@example.test");

        verifier.reset();
        assertEquals(SecurityAdministrationStatus.REJECTED,
                fixture.service.confirmRecovery(USERNAME, issued.recoverySecret() + "x").status());
        assertEquals(1, verifier.verifyCalls);
        assertEquals(0, verifier.dummyVerifyCalls);

        verifier.reset();
        assertEquals(SecurityAdministrationStatus.REJECTED,
                fixture.service.confirmRecovery("missing", issued.recoverySecret() + "x").status());
        assertEquals(0, verifier.verifyCalls);
        assertEquals(1, verifier.dummyVerifyCalls);

        verifier.reset();
        assertEquals(SecurityAdministrationStatus.REJECTED,
                fixture.service.confirmRecovery("inactive", issued.recoverySecret() + "x").status());
        assertEquals(0, verifier.verifyCalls);
        assertEquals(1, verifier.dummyVerifyCalls);
    }

    @Test
    void passwordRecoveryRejectsOverlongPasswordAndReplacedSecrets() {
        final Fixture fixture = fixture(true);
        final LocalAccountRecoveryService.RecoveryAdministrationResult first =
                fixture.service.issueRecovery(fixture.adminSession, SUBJECT_ID, 15, false);
        final LocalAccountRecoveryService.RecoveryAdministrationResult second =
                fixture.service.issueRecovery(fixture.adminSession, SUBJECT_ID, 15, false);

        assertEquals(SecurityAdministrationStatus.REJECTED,
                fixture.service.confirmRecovery(USERNAME, first.recoverySecret()).status());

        final LocalAccountRecoveryService.RecoveryConfirmationResult confirmed =
                fixture.service.confirmRecovery(USERNAME, second.recoverySecret());
        final byte[] overlong = new byte[AuthenticationInputLimits.MAX_PRESENTED_PASSWORD_BYTES + 1];
        Arrays.fill(overlong, (byte) 'x');
        final LocalAccountRecoveryService.RecoveryCompletionResult rejected =
                fixture.service.completePassword(confirmed.passwordRecoveryToken(), overlong);

        assertEquals(SecurityAdministrationStatus.REJECTED, rejected.status());
        assertEquals(SecurityAdministrationReason.STORE_REJECTED, rejected.reason());
        assertTrue(authenticate(fixture, "old password"));
    }

    @Test
    void recoveryRejectsDisabledAndNonLocalAccountsSafely() {
        final Fixture disabled = fixture(true);
        disabled.repository.disableSubject(SUBJECT_ID);
        assertEquals(SecurityAdministrationReason.NOT_FOUND,
                disabled.service.issueRecovery(disabled.adminSession, SUBJECT_ID, 15, false).reason());

        final Fixture externalOnly = fixture(true);
        externalOnly.repository.createSubject(subject(
                "sub-33333333-3333-3333-3333-333333333333",
                "external@example.test",
                List.of(),
                5));
        final LocalAccountRecoveryService.RecoveryAdministrationResult rejected =
                externalOnly.service.issueRecovery(
                        externalOnly.adminSession,
                        "sub-33333333-3333-3333-3333-333333333333",
                        15,
                        false);
        assertEquals(SecurityAdministrationReason.LOCAL_ACCOUNT_REQUIRED, rejected.reason());
    }

    @Test
    void confirmationRejectsWrongExpiredDisabledMissingAndReusedProofs() {
        final Fixture wrong = fixture(true);
        final LocalAccountRecoveryService.RecoveryAdministrationResult wrongIssued =
                wrong.service.issueRecovery(wrong.adminSession, SUBJECT_ID, 1, false);
        assertEquals(SecurityAdministrationStatus.REJECTED,
                wrong.service.confirmRecovery(USERNAME, wrongIssued.recoverySecret() + "x").status());

        final Fixture expired = fixture(true);
        final LocalAccountRecoveryService.RecoveryAdministrationResult expiredIssued =
                expired.service.issueRecovery(expired.adminSession, SUBJECT_ID, 1, false);
        final LocalAccountRecoveryService expiredService = serviceAt(
                expired,
                Clock.fixed(CLOCK.instant().plus(Duration.ofMinutes(2)), ZoneOffset.UTC));
        assertEquals(SecurityAdministrationStatus.REJECTED,
                expiredService.confirmRecovery(USERNAME, expiredIssued.recoverySecret()).status());

        final Fixture disabled = fixture(true);
        final LocalAccountRecoveryService.RecoveryAdministrationResult disabledIssued =
                disabled.service.issueRecovery(disabled.adminSession, SUBJECT_ID, 1, false);
        disabled.repository.disableSubject(SUBJECT_ID);
        assertEquals(SecurityAdministrationStatus.REJECTED,
                disabled.service.confirmRecovery(USERNAME, disabledIssued.recoverySecret()).status());

        assertEquals(SecurityAdministrationStatus.REJECTED,
                wrong.service.confirmRecovery("missing", wrongIssued.recoverySecret()).status());
        final LocalAccountRecoveryService.RecoveryConfirmationResult confirmed =
                wrong.service.confirmRecovery(USERNAME, wrongIssued.recoverySecret());
        assertEquals(SecurityAdministrationStatus.SUCCESS, confirmed.status());
        assertEquals(SecurityAdministrationStatus.REJECTED,
                wrong.service.confirmRecovery(USERNAME, wrongIssued.recoverySecret()).status());
    }

    @Test
    void recoveryRequiresContactAndDominatingAdminForAdminTargets() {
        final Fixture missingContact = fixture(false);
        final LocalAccountRecoveryService.RecoveryAdministrationResult noContact =
                missingContact.service.issueRecovery(missingContact.adminSession, SUBJECT_ID, 15, false);
        assertEquals(SecurityAdministrationReason.CONTACT_MISSING, noContact.reason());

        final Fixture adminTarget = fixture(true);
        adminTarget.repository.updateSubject(adminTarget.repository.load().subject(SUBJECT_ID).withRoleId("security-admin"));
        final SubjectSession selfAdmin = session(SUBJECT_ID, Set.of(IdentityPermission.SERVER_ADMIN), 10, List.of("A"));
        final LocalAccountRecoveryService.RecoveryAdministrationResult self =
                adminTarget.service.issueRecovery(selfAdmin, SUBJECT_ID, 15, false);
        assertEquals(SecurityAdministrationStatus.DENIED, self.status());
        final SubjectSession lowerAdmin = session(ADMIN_ID, Set.of(IdentityPermission.SERVER_ADMIN), 0, List.of());
        assertEquals(SecurityAdministrationStatus.DENIED,
                adminTarget.service.issueRecovery(lowerAdmin, SUBJECT_ID, 15, false).status());
        final SubjectSession dominatingAdmin = session(ADMIN_ID, Set.of(IdentityPermission.SERVER_ADMIN), 10, List.of("A"));
        assertEquals(SecurityAdministrationStatus.SUCCESS,
                adminTarget.service.issueRecovery(dominatingAdmin, SUBJECT_ID, 15, false).status());
    }

    @Test
    void recoveryValidityDurationRejectsExplicitOutOfRangeValues() {
        final Fixture fixture = fixture(true);

        assertThrows(IdentityRepositoryFormatException.class,
                () -> fixture.service.issueRecovery(fixture.adminSession, SUBJECT_ID, 0, false));
        assertThrows(IdentityRepositoryFormatException.class,
                () -> fixture.service.issueRecovery(fixture.adminSession, SUBJECT_ID, 61, false));
    }

    @Test
    void selfServiceRecoveryDeliversOnlyForEligibleOrdinaryLocalUser() {
        final RecordingRecoveryDeliveryProvider provider = new RecordingRecoveryDeliveryProvider(true);
        final Fixture fixture = fixture(true, CLOCK, provider, RecoveryRequestThrottle.defaults(CLOCK));
        installAdminLocalCredential(fixture, "admin");

        final LocalAccountRecoveryService.SelfServiceRecoveryRequestResult eligible =
                fixture.service.requestSelfServiceRecovery("alice");
        assertNotNull(fixture.repository.load().activeRecoveryForSubject(SUBJECT_ID));
        final LocalAccountRecoveryService.SelfServiceRecoveryRequestResult unknown =
                fixture.service.requestSelfServiceRecovery("missing");
        final LocalAccountRecoveryService.SelfServiceRecoveryRequestResult admin =
                fixture.service.requestSelfServiceRecovery("admin");
        fixture.repository.disableSubject(SUBJECT_ID);
        final LocalAccountRecoveryService.SelfServiceRecoveryRequestResult disabled =
                fixture.service.requestSelfServiceRecovery("alice");

        assertTrue(eligible.accepted());
        assertTrue(unknown.accepted());
        assertTrue(admin.accepted());
        assertTrue(disabled.accepted());
        assertEquals(1, provider.requests.size());
        assertEquals("alice@example.test", provider.requests.get(0).contactValue());
        assertNotNull(provider.requests.get(0).recoverySecret());
        assertFalse(provider.requests.get(0).toString().contains("alice@example.test"));
        assertFalse(provider.requests.get(0).toString().contains(provider.requests.get(0).recoverySecret()));
        assertTrue(fixture.auditEvents.stream()
                .anyMatch(event -> event.operation() == SecurityAdministrationOperation.REQUEST_ACCOUNT_RECOVERY
                        && event.status() == SecurityAdministrationStatus.SUCCESS));
        assertTrue(fixture.auditEvents.stream().noneMatch(event -> {
            final String text = event.toString();
            return text.contains(provider.requests.get(0).contactValue())
                    || text.contains(provider.requests.get(0).recoverySecret())
                    || text.contains("admin@example.test")
                    || text.contains("alice");
        }));
    }

    @Test
    void selfServiceRecoveryWithSmtpRelayProviderSubmitsOnlyForEligibleOrdinaryUser() throws Exception {
        final RecordingSmtpTransport transport = new RecordingSmtpTransport();
        final SmtpRelayRecoveryDeliveryProvider provider =
                new SmtpRelayRecoveryDeliveryProvider(smtpConfiguration(), transport);
        final Fixture fixture = fixture(true, CLOCK, provider, RecoveryRequestThrottle.defaults(CLOCK));
        installAdminLocalCredential(fixture, "admin");

        final LocalAccountRecoveryService.SelfServiceRecoveryRequestResult eligible =
                fixture.service.requestSelfServiceRecovery("alice");
        final LocalAccountRecoveryService.SelfServiceRecoveryRequestResult unknown =
                fixture.service.requestSelfServiceRecovery("missing");
        final LocalAccountRecoveryService.SelfServiceRecoveryRequestResult admin =
                fixture.service.requestSelfServiceRecovery("admin");

        assertTrue(eligible.accepted());
        assertTrue(unknown.accepted());
        assertTrue(admin.accepted());
        assertEquals(1, transport.messages.size());
        final MimeMessage message = transport.messages.get(0);
        assertEquals("alice@example.test", message.getAllRecipients()[0].toString());
        final String body = (String) message.getContent();
        assertTrue(body.contains("legitimate EGOTHOR recovery page"));
        assertFalse(body.contains("relay.internal.example"));
        assertFalse(body.contains("smtp-password"));
        assertFalse(body.contains("passwordRecoveryToken"));
        assertFalse(body.contains("totpRecoveryToken"));
    }

    @Test
    void selfServiceRecoveryUnavailableAndMissingContactDoNotDeliver() {
        final RecordingRecoveryDeliveryProvider enabledProvider = new RecordingRecoveryDeliveryProvider(true);
        final Fixture unavailable = fixture(true, CLOCK, DisabledRecoveryDeliveryProvider.instance(),
                RecoveryRequestThrottle.defaults(CLOCK));
        final Fixture missingContact = fixture(false, CLOCK, enabledProvider, RecoveryRequestThrottle.defaults(CLOCK));

        assertFalse(unavailable.service.requestSelfServiceRecovery("alice").serviceAvailable());
        assertTrue(missingContact.service.requestSelfServiceRecovery("alice").accepted());

        assertEquals(0, enabledProvider.requests.size());
        assertNull(unavailable.repository.load().activeRecoveryForSubject(SUBJECT_ID));
        assertNull(missingContact.repository.load().activeRecoveryForSubject(SUBJECT_ID));
    }

    @Test
    void selfServiceRecoveryDeliveryFailureInvalidatesUndeliveredRecovery() {
        final RecordingRecoveryDeliveryProvider provider = new RecordingRecoveryDeliveryProvider(true, false);
        final Fixture fixture = fixture(true, CLOCK, provider, RecoveryRequestThrottle.defaults(CLOCK));

        final LocalAccountRecoveryService.SelfServiceRecoveryRequestResult result =
                fixture.service.requestSelfServiceRecovery("alice");

        assertTrue(result.accepted());
        assertEquals(1, provider.requests.size());
        assertNull(fixture.repository.load().activeRecoveryForSubject(SUBJECT_ID));
        assertTrue(fixture.auditEvents.stream()
                .anyMatch(event -> event.operation() == SecurityAdministrationOperation.REQUEST_ACCOUNT_RECOVERY
                        && event.status() == SecurityAdministrationStatus.FAILED));
    }

    @Test
    void selfServiceRecoveryThrottleIsGenericAndDoesNotRepeatDelivery() {
        final RecordingRecoveryDeliveryProvider provider = new RecordingRecoveryDeliveryProvider(true);
        final Fixture fixture = fixture(true, CLOCK, provider,
                new RecoveryRequestThrottle(CLOCK, 16, 1, Duration.ofMinutes(15)));

        final LocalAccountRecoveryService.SelfServiceRecoveryRequestResult first =
                fixture.service.requestSelfServiceRecovery("alice");
        final LocalAccountRecoveryService.SelfServiceRecoveryRequestResult second =
                fixture.service.requestSelfServiceRecovery("alice");

        assertTrue(first.accepted());
        assertTrue(second.accepted());
        assertEquals(1, provider.requests.size());
        assertTrue(fixture.auditEvents.stream()
                .anyMatch(event -> event.reason() == SecurityAdministrationReason.RECOVERY_REQUEST_THROTTLED));
    }

    private Fixture fixture(final boolean contact) {
        return fixture(contact, CLOCK);
    }

    private Fixture fixture(final boolean contact, final Clock clock) {
        return fixture(contact, clock, DisabledRecoveryDeliveryProvider.instance(), RecoveryRequestThrottle.defaults(clock));
    }

    private Fixture fixture(
            final boolean contact,
            final Clock clock,
            final RecoveryDeliveryProvider provider,
            final RecoveryRequestThrottle throttle) {
        return fixture(contact, clock, provider, throttle, LocalAccountRecoveryService.DefaultRecoveryVerifier.INSTANCE);
    }

    private Fixture fixture(
            final boolean contact,
            final Clock clock,
            final RecoveryDeliveryProvider provider,
            final RecoveryRequestThrottle throttle,
            final LocalAccountRecoveryService.RecoveryVerifier recoveryVerifier) {
        final FileIdentityRepository repository = new FileIdentityRepository(temporaryDirectory.resolve(
                "identity-" + fixtureCounter));
        fixtureCounter++;
        repository.initializeIfAbsent();
        repository.createExternalProvider(localProvider());
        repository.createRole(new IdentityRoleRecord(
                "security-admin",
                true,
                "Security Admin",
                null,
                List.of(IdentityPermission.SECURITY_ADMIN)));
        repository.createSubject(subject(SUBJECT_ID, contact ? "alice@example.test" : null, List.of(), 10));
        repository.createSubject(subject(ADMIN_ID, "admin@example.test", List.of("security-admin"), 10));
        final LocalPasswordMfaCredentialFactory factory = new LocalPasswordMfaCredentialFactory(new SecureRandom(
                new byte[] {7, 8, 9, 10}));
        repository.createLocalPasswordCredential(factory.create(
                "local-provider",
                "alice",
                SUBJECT_ID,
                WipeableSecret.copyOf("old password".getBytes(StandardCharsets.UTF_8)),
                MFA_SECRET_REF,
                "HmacSHA1",
                6,
                30,
                1,
                null,
                null));
        final byte[] totpSeed = "1234567890123456".getBytes(StandardCharsets.UTF_8);
        final SecretProviderRegistry registry = SecretProviderRegistry.testDefaults(
                name -> null,
                Map.of("totp-seed", totpSeed));
        final SecretResolutionService resolutionService = new SecretResolutionService(registry);
        final AuthenticationRuntimeContext context = AuthenticationRuntimeContext.of(
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                CLOCK,
                Map.of(MFA_SECRET_REF, KeyReference.parse("memory:totp-seed")));
        final AuthenticationProviderRegistry providers = AuthenticationProviderRegistry.of(
                List.of(new LocalPasswordMfaAuthenticationProvider("local-provider", resolutionService)),
                EgothorServerRuntimeMode.PRODUCTION);
        final ArrayList<SecurityAdministrationAuditEvent> auditEvents = new ArrayList<>();
        return new Fixture(
                repository,
                new AuthenticationService(repository, providers, context),
                new LocalAccountRecoveryService(
                        repository,
                        registry,
                        auditEvents::add,
                        clock,
                        new SecureRandom(new byte[] {1, 2, 3, 4}),
                        KeyReferenceKind.TEST_IN_MEMORY,
                        provider,
                        throttle,
                        recoveryVerifier),
                session(ADMIN_ID, Set.of(IdentityPermission.SECURITY_ADMIN), 10, List.of("A")),
                auditEvents,
                registry,
                totpSeed);
    }

    private static LocalAccountRecoveryService.RecoveryConfirmationResult confirmTotpRecoveryAfterPassword(
            final Fixture fixture) {
        final LocalAccountRecoveryService.RecoveryAdministrationResult issued =
                fixture.service.issueRecovery(fixture.adminSession, SUBJECT_ID, 1, true);
        final LocalAccountRecoveryService.RecoveryConfirmationResult confirmed =
                fixture.service.confirmRecovery(USERNAME, issued.recoverySecret());
        final byte[] newPassword = "new recovery password".getBytes(StandardCharsets.UTF_8);
        assertEquals(SecurityAdministrationStatus.SUCCESS,
                fixture.service.completePassword(confirmed.passwordRecoveryToken(), newPassword).status());
        return confirmed;
    }

    private static LocalAccountRecoveryService.RecoveryConfirmationResult issueConfirmedRecoveryForSubject(
            final Fixture fixture,
            final String subjectId,
            final String username,
            final boolean requireTotpRebind) {
        final LocalAccountRecoveryService.RecoveryAdministrationResult issued =
                fixture.service.issueRecovery(fixture.adminSession, subjectId, 15, requireTotpRebind);
        assertEquals(SecurityAdministrationStatus.SUCCESS, issued.status());
        final LocalAccountRecoveryService.RecoveryConfirmationResult confirmed =
                fixture.service.confirmRecovery(username, issued.recoverySecret());
        assertEquals(SecurityAdministrationStatus.SUCCESS, confirmed.status());
        return confirmed;
    }

    private static void createOrdinaryLocalSubject(
            final Fixture fixture,
            final String subjectId,
            final String username,
            final String contactValue) {
        fixture.repository.createSubject(subject(subjectId, contactValue, List.of(), 10));
        final LocalPasswordMfaCredentialFactory factory = new LocalPasswordMfaCredentialFactory(new SecureRandom(
                new byte[] {21, 22, 23, 24}));
        fixture.repository.createLocalPasswordCredential(factory.create(
                "local-provider",
                username,
                subjectId,
                WipeableSecret.copyOf("old password".getBytes(StandardCharsets.UTF_8)),
                "mfa-totp-" + username,
                "HmacSHA1",
                6,
                30,
                1,
                null,
                null));
    }

    private static LocalAccountRecoveryService serviceAt(final Fixture fixture, final Clock clock) {
        return new LocalAccountRecoveryService(
                fixture.repository,
                fixture.secretProviderRegistry,
                fixture.auditEvents::add,
                clock,
                new SecureRandom(new byte[] {5, 6, 7, 8}),
                KeyReferenceKind.TEST_IN_MEMORY);
    }

    private static EgothorRecoveryDeliveryConfiguration smtpConfiguration() {
        return new EgothorRecoveryDeliveryConfiguration(
                EgothorRecoveryDeliveryProviderKind.SMTP_RELAY,
                "relay.internal.example",
                587,
                EgothorRecoverySmtpTlsMode.STARTTLS_REQUIRED,
                EgothorRecoverySmtpAuthMode.USERNAME_PASSWORD,
                "smtp-user",
                "smtp-password",
                "recovery@example.test",
                "",
                Duration.ofSeconds(5L),
                Duration.ofSeconds(5L),
                Duration.ofSeconds(5L),
                "EGOTHOR recovery");
    }

    private static boolean authenticate(final Fixture fixture, final String password) {
        final byte[] code = AuthenticationCrypto.totpBytes(fixture.totpSeed, "HmacSHA1", 6, 30, Instant.now(CLOCK));
        return authenticate(fixture, password, code);
    }

    private static boolean authenticate(final Fixture fixture, final String password, final byte[] code) {
        final AuthenticationResult result = fixture.authenticationService.authenticate(AuthenticationRequest.localPasswordMfa(
                "local-provider",
                "alice",
                WipeableSecret.copyOf(password.getBytes(StandardCharsets.UTF_8)),
                WipeableSecret.copyOf(code),
                null,
                0,
                List.of()));
        return result.authenticated();
    }

    private static IdentitySubjectRecord subject(
            final String subjectId,
            final String contactValue,
            final List<String> roleIds,
            final int clearanceRank) {
        return new IdentitySubjectRecord(
                subjectId,
                true,
                "Subject",
                null,
                "default",
                "SECRET",
                clearanceRank,
                List.of("A"),
                "ORDINARY",
                0,
                roleIds,
                List.of(),
                List.of(),
                contactValue,
                Map.of());
    }

    private static SubjectSession session(
            final String subjectId,
            final Set<IdentityPermission> permissions,
            final int clearanceRank,
            final List<String> compartments) {
        return new SubjectSession(
                "session-11111111-1111-1111-1111-111111111111",
                subjectId,
                "default",
                AuthenticationMethod.API_KEY,
                "api-key",
                Instant.now(CLOCK),
                null,
                "SECRET",
                clearanceRank,
                compartments,
                "ORDINARY",
                0,
                List.of(),
                List.of(),
                permissions);
    }

    private static ExternalProviderDescriptorRecord localProvider() {
        return new ExternalProviderDescriptorRecord(
                "local-provider",
                true,
                "local-credential-mfa",
                "1",
                "local-credential-mfa",
                "local-credential-mfa-v1",
                true,
                false,
                Map.of(),
                SHA_A,
                SHA_B,
                List.of("LOCAL_CREDENTIAL_MFA"));
    }

    private static void installAdminLocalCredential(final Fixture fixture, final String username) {
        final LocalPasswordMfaCredentialFactory factory = new LocalPasswordMfaCredentialFactory(new SecureRandom(
                new byte[] {11, 12, 13, 14}));
        fixture.repository.createLocalPasswordCredential(factory.create(
                "local-provider",
                username,
                ADMIN_ID,
                WipeableSecret.copyOf("admin password".getBytes(StandardCharsets.UTF_8)),
                "mfa-totp-admin",
                "HmacSHA1",
                6,
                30,
                1,
                null,
                null));
    }

    private static final class CountingRecoveryVerifier implements LocalAccountRecoveryService.RecoveryVerifier {

        private int verifyCalls;
        private int dummyVerifyCalls;

        @Override
        public boolean verify(
                final String presentedSecret,
                final String saltHex,
                final String expectedVerifier,
                final String purpose) {
            verifyCalls++;
            return LocalAccountRecoveryCrypto.verify(presentedSecret, saltHex, expectedVerifier, purpose);
        }

        @Override
        public void verifyDummy(final String purpose) {
            dummyVerifyCalls++;
            LocalAccountRecoveryCrypto.verifyDummy(purpose);
        }

        private void reset() {
            verifyCalls = 0;
            dummyVerifyCalls = 0;
        }
    }

    private static byte[] decodeBase32(final String value) {
        int buffer = 0;
        int bitsLeft = 0;
        final byte[] output = new byte[value.length() * 5 / 8];
        int outputIndex = 0;
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            final int digit = character >= 'A' && character <= 'Z'
                    ? character - 'A'
                    : character - '2' + 26;
            buffer = (buffer << 5) | digit;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                output[outputIndex] = (byte) ((buffer >> (bitsLeft - 8)) & 0xff);
                outputIndex++;
                bitsLeft -= 8;
            }
        }
        return output;
    }

    private record Fixture(
            FileIdentityRepository repository,
            AuthenticationService authenticationService,
            LocalAccountRecoveryService service,
            SubjectSession adminSession,
            ArrayList<SecurityAdministrationAuditEvent> auditEvents,
            SecretProviderRegistry secretProviderRegistry,
            byte[] totpSeed) {
    }

    private static final class RecordingRecoveryDeliveryProvider implements RecoveryDeliveryProvider {

        private final ArrayList<RecoveryDeliveryRequest> requests = new ArrayList<>();
        private final boolean enabled;
        private final boolean deliver;

        RecordingRecoveryDeliveryProvider(final boolean enabled) {
            this(enabled, true);
        }

        RecordingRecoveryDeliveryProvider(final boolean enabled, final boolean deliver) {
            this.enabled = enabled;
            this.deliver = deliver;
        }

        @Override
        public RecoveryDeliveryState state() {
            return enabled ? RecoveryDeliveryState.ENABLED : RecoveryDeliveryState.DISABLED;
        }

        @Override
        public RecoveryDeliveryResult deliver(final RecoveryDeliveryRequest request) {
            requests.add(request);
            return deliver ? RecoveryDeliveryResult.deliveredResult() : RecoveryDeliveryResult.failedResult();
        }
    }

    private static final class RecordingSmtpTransport implements SmtpRelayMailTransport {

        private final ArrayList<MimeMessage> messages = new ArrayList<>();

        @Override
        public void send(final MimeMessage message) {
            messages.add(message);
        }
    }
}
