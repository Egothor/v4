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

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.SecretLifecycleResult;
import org.egothor.server.internal.secrets.SecretLifecycleStatus;
import org.egothor.server.internal.secrets.SecretProvider;
import org.egothor.server.internal.secrets.SecretProviderException;
import org.egothor.server.internal.secrets.SecretProviderRegistry;
import org.egothor.server.internal.secrets.WipeableSecret;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationAuditSink;
import org.egothor.server.internal.security.SecurityAdministrationOperation;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.security.SecurityAdministrationStatus;

/**
 * T6 local-account recovery and reset service.
 *
 * <p>The service persists only recovery verifier material and non-secret references. Plaintext
 * recovery secrets, transaction tokens, passwords, and TOTP seeds are caller-owned response values
 * and are never written to the identity repository.</p>
 */
public final class LocalAccountRecoveryService {

    private static final int MIN_VALIDITY_MINUTES = 1;
    private static final int MAX_VALIDITY_MINUTES = 60;
    private static final int TOTP_SECRET_BYTES = 16;
    private static final String TOTP_IMPORT_ALGORITHM = "AES-128";
    private static final String PASSWORD_TRANSACTION_TOKEN_PREFIX = "egt-rec-pw-v1";
    private static final String TOTP_TRANSACTION_TOKEN_PREFIX = "egt-rec-totp-v1";
    private static final int MAX_RECOVERY_TRANSACTION_TOKEN_CHARS = 256;
    private static final int MIN_TRANSACTION_SECRET_CHARS = 32;
    private static final int MAX_TRANSACTION_SECRET_CHARS = 128;

    private final IdentityRepository repository;
    private final SecretProviderRegistry secretProviderRegistry;
    private final SecurityAdministrationAuditSink auditSink;
    private final Clock clock;
    private final SecureRandom secureRandom;
    private final KeyReferenceKind totpProviderKind;
    private final RecoveryDeliveryProvider recoveryDeliveryProvider;
    private final RecoveryRequestThrottle recoveryRequestThrottle;
    private final RecoveryVerifier recoveryVerifier;

    /**
     * Creates a local-account recovery service.
     *
     * @param repository local identity repository
     * @param secretProviderRegistry provider registry for TOTP rebind material
     * @param auditSink redacted audit sink
     * @param clock deterministic clock
     * @param secureRandom recovery random source
     * @param totpProviderKind provider kind used for newly rebound TOTP material
     */
    public LocalAccountRecoveryService(
            final IdentityRepository repository,
            final SecretProviderRegistry secretProviderRegistry,
            final SecurityAdministrationAuditSink auditSink,
            final Clock clock,
            final SecureRandom secureRandom,
            final KeyReferenceKind totpProviderKind) {
        this(
                repository,
                secretProviderRegistry,
                auditSink,
                clock,
                secureRandom,
                totpProviderKind,
                DisabledRecoveryDeliveryProvider.instance(),
                RecoveryRequestThrottle.defaults(clock));
    }

    /**
     * Creates a local-account recovery service with an explicit self-service delivery provider.
     *
     * @param repository local identity repository
     * @param secretProviderRegistry provider registry for TOTP rebind material
     * @param auditSink redacted audit sink
     * @param clock deterministic clock
     * @param secureRandom recovery random source
     * @param totpProviderKind provider kind used for newly rebound TOTP material
     * @param recoveryDeliveryProvider internal provider for ordinary-user recovery delivery
     * @param recoveryRequestThrottle bounded public request throttle
     */
    public LocalAccountRecoveryService(
            final IdentityRepository repository,
            final SecretProviderRegistry secretProviderRegistry,
            final SecurityAdministrationAuditSink auditSink,
            final Clock clock,
            final SecureRandom secureRandom,
            final KeyReferenceKind totpProviderKind,
            final RecoveryDeliveryProvider recoveryDeliveryProvider,
            final RecoveryRequestThrottle recoveryRequestThrottle) {
        this(
                repository,
                secretProviderRegistry,
                auditSink,
                clock,
                secureRandom,
                totpProviderKind,
                recoveryDeliveryProvider,
                recoveryRequestThrottle,
                DefaultRecoveryVerifier.INSTANCE);
    }

    LocalAccountRecoveryService(
            final IdentityRepository repository,
            final SecretProviderRegistry secretProviderRegistry,
            final SecurityAdministrationAuditSink auditSink,
            final Clock clock,
            final SecureRandom secureRandom,
            final KeyReferenceKind totpProviderKind,
            final RecoveryDeliveryProvider recoveryDeliveryProvider,
            final RecoveryRequestThrottle recoveryRequestThrottle,
            final RecoveryVerifier recoveryVerifier) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.secretProviderRegistry = Objects.requireNonNull(secretProviderRegistry, "secretProviderRegistry");
        this.auditSink = auditSink == null ? SecurityAdministrationAuditSink.noOp() : auditSink;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom");
        this.totpProviderKind = Objects.requireNonNull(totpProviderKind, "totpProviderKind");
        this.recoveryDeliveryProvider = Objects.requireNonNull(recoveryDeliveryProvider, "recoveryDeliveryProvider");
        this.recoveryRequestThrottle = Objects.requireNonNull(recoveryRequestThrottle, "recoveryRequestThrottle");
        this.recoveryVerifier = Objects.requireNonNull(recoveryVerifier, "recoveryVerifier");
    }

    /**
     * Sets or clears a subject recovery contact value.
     *
     * <p>The value is stored only as bounded contact metadata for higher-layer delivery. It is not
     * treated as authentication evidence and is not echoed by normal administration responses.</p>
     *
     * @param actor authenticated administrator session
     * @param subjectId target subject identifier
     * @param contactValue bounded contact value to store when {@code clearContact} is false
     * @param clearContact whether to remove the stored contact value
     * @return redacted administration result
     */
    public RecoveryAdministrationResult updateContact(
            final SubjectSession actor,
            final String subjectId,
            final String contactValue,
            final boolean clearContact) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.UPDATE_SUBJECT_CONTACT, "subject", "hidden");
        }
        final IdentityRepositorySnapshot snapshot = repository.load();
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        if (subject == null) {
            return rejected(actor, SecurityAdministrationOperation.UPDATE_SUBJECT_CONTACT, "subject", "hidden",
                    SecurityAdministrationReason.NOT_FOUND);
        }
        final String nextContact = clearContact ? null : IdentityValidation.validateOptionalContact(
                contactValue,
                "contactValue");
        final IdentitySubjectRecord updatedSubject = subject.withContactValue(nextContact);
        repository.store(snapshot.withSubject(updatedSubject));
        audit(actor, SecurityAdministrationOperation.UPDATE_SUBJECT_CONTACT, "subject", subject.subjectId(),
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.NONE,
                Map.of("contactPresent", Boolean.toString(nextContact != null)));
        return RecoveryAdministrationResult.success(
                updatedSubject,
                snapshot.activeRecoveryForSubject(subject.subjectId()),
                null,
                nextContact);
    }

    /**
     * Issues a one-time recovery secret for a local account.
     *
     * <p>The returned secret is the only plaintext copy produced by the service. The identity
     * repository stores only salted verifier material and replaces any previously active recovery
     * secret for the same subject.</p>
     *
     * @param actor authenticated administrator session
     * @param subjectId target local subject identifier
     * @param validityMinutes validity period in minutes; must be from 1 through 60
     * @param requireTotpRebind whether the target's existing TOTP factor must be invalidated until
     *     the recovering user rebinds a new factor
     * @return result containing the one-time recovery secret and contact value on success
     */
    public RecoveryAdministrationResult issueRecovery(
            final SubjectSession actor,
            final String subjectId,
            final int validityMinutes,
            final boolean requireTotpRebind) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.ISSUE_ACCOUNT_RECOVERY, "subject", "hidden");
        }
        final IdentityRepositorySnapshot snapshot = repository.load();
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        if (subject == null || !subject.enabled()) {
            return rejected(actor, SecurityAdministrationOperation.ISSUE_ACCOUNT_RECOVERY, "subject", "hidden",
                    SecurityAdministrationReason.NOT_FOUND);
        }
        if (subject.contactValue() == null) {
            return rejected(actor, SecurityAdministrationOperation.ISSUE_ACCOUNT_RECOVERY, "subject", subject.subjectId(),
                    SecurityAdministrationReason.CONTACT_MISSING);
        }
        if (!dominatesAdminTarget(actor, snapshot, subject)) {
            return denied(actor, SecurityAdministrationOperation.ISSUE_ACCOUNT_RECOVERY, "subject", "hidden");
        }
        final LocalPasswordCredentialRecord credential = enabledLocalCredential(snapshot, subject.subjectId());
        if (credential == null) {
            return rejected(actor, SecurityAdministrationOperation.ISSUE_ACCOUNT_RECOVERY, "subject", subject.subjectId(),
                    SecurityAdministrationReason.LOCAL_ACCOUNT_REQUIRED);
        }
        final int minutes = validateValidityMinutes(validityMinutes);
        final Instant now = Instant.now(clock);
        final Instant expiresAt = now.plus(Duration.ofMinutes(minutes));
        final LocalAccountRecoveryCrypto.IssuedSecret recoverySecret =
                LocalAccountRecoveryCrypto.issueSecret(secureRandom, "recovery-secret");
        final LocalAccountRecoveryRecord record = new LocalAccountRecoveryRecord(
                "recovery-" + IdentityValidation.newRepositoryId().substring("repo-".length()),
                subject.subjectId(),
                credential.credentialId(),
                true,
                now.toString(),
                expiresAt.toString(),
                recoverySecret.saltHex(),
                recoverySecret.verifier(),
                false,
                null,
                null,
                false,
                null,
                null,
                false,
                requireTotpRebind,
                null,
                null);
        IdentityRepositorySnapshot next = invalidateActiveRecovery(snapshot, subject.subjectId(), now);
        if (requireTotpRebind) {
            next = next.withLocalPasswordCredential(credential.withPendingMfaRebind());
        }
        repository.store(next.withLocalAccountRecovery(record));
        audit(actor, SecurityAdministrationOperation.ISSUE_ACCOUNT_RECOVERY, "subject", subject.subjectId(),
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.NONE,
                Map.of("validityMinutes", Integer.toString(minutes),
                        "totpRebindRequired", Boolean.toString(requireTotpRebind)));
        return RecoveryAdministrationResult.success(
                subject,
                record,
                recoverySecret.plaintext(),
                subject.contactValue());
    }

    /**
     * Returns the ordinary self-service recovery request capability state.
     *
     * @return closed delivery provider state
     */
    public RecoveryDeliveryState selfServiceRecoveryState() {
        return recoveryDeliveryProvider.state();
    }

    /**
     * Requests ordinary-user self-service recovery without disclosing account state.
     *
     * <p>The result is intentionally generic for unknown, disabled, non-local, missing-contact,
     * elevated, throttled, and delivery-failed outcomes. Only malformed input and global service
     * unavailability are distinguishable by callers outside this service.</p>
     *
     * @param username validated local username supplied by the caller
     * @return generic public request result
     */
    public SelfServiceRecoveryRequestResult requestSelfServiceRecovery(final String username) {
        final String normalizedUsername = IdentityValidation.validateLocalUsername(username);
        if (recoveryDeliveryProvider.state() != RecoveryDeliveryState.ENABLED) {
            auditAnonymous(SecurityAdministrationOperation.REQUEST_ACCOUNT_RECOVERY,
                    SecurityAdministrationStatus.UNSUPPORTED,
                    SecurityAdministrationReason.RECOVERY_DELIVERY_UNAVAILABLE);
            return SelfServiceRecoveryRequestResult.unavailableResult();
        }
        if (!recoveryRequestThrottle.allow(normalizedUsername)) {
            auditAnonymous(SecurityAdministrationOperation.REQUEST_ACCOUNT_RECOVERY,
                    SecurityAdministrationStatus.REJECTED,
                    SecurityAdministrationReason.RECOVERY_REQUEST_THROTTLED);
            return SelfServiceRecoveryRequestResult.acceptedResult();
        }
        final IdentityRepositorySnapshot snapshot = repository.load();
        final LocalPasswordCredentialRecord credential = enabledLocalCredentialByUsername(snapshot, normalizedUsername);
        final IdentitySubjectRecord subject = credential == null ? null : snapshot.subject(credential.subjectId());
        if (!eligibleSelfServiceSubject(snapshot, subject, credential)) {
            auditAnonymous(SecurityAdministrationOperation.REQUEST_ACCOUNT_RECOVERY,
                    SecurityAdministrationStatus.REJECTED,
                    SecurityAdministrationReason.NOT_FOUND);
            return SelfServiceRecoveryRequestResult.acceptedResult();
        }
        final IssuedRecovery issued = issueRecoveryRecord(snapshot, subject, credential, 15, false);
        RecoveryDeliveryResult delivered;
        try {
            delivered = recoveryDeliveryProvider.deliver(new RecoveryDeliveryRequest(
                    subject.contactValue(),
                    issued.recoverySecret().plaintext(),
                    issued.expiresAt().toString()));
        } catch (final RecoveryDeliveryException exception) {
            ignoreDeliveryFailure(exception);
            delivered = RecoveryDeliveryResult.failedResult();
        }
        if (!delivered.delivered()) {
            repository.store(invalidateActiveRecovery(repository.load(), subject.subjectId(), Instant.now(clock)));
            auditAnonymous(SecurityAdministrationOperation.REQUEST_ACCOUNT_RECOVERY,
                    SecurityAdministrationStatus.FAILED,
                    SecurityAdministrationReason.RECOVERY_DELIVERY_UNAVAILABLE);
            return SelfServiceRecoveryRequestResult.acceptedResult();
        }
        auditAnonymous(SecurityAdministrationOperation.REQUEST_ACCOUNT_RECOVERY,
                SecurityAdministrationStatus.SUCCESS,
                SecurityAdministrationReason.NONE);
        return SelfServiceRecoveryRequestResult.acceptedResult();
    }

    /**
     * Invalidates the active recovery state for a subject.
     *
     * @param actor authenticated administrator session
     * @param subjectId target subject identifier
     * @return redacted administration result
     */
    public RecoveryAdministrationResult invalidateRecovery(final SubjectSession actor, final String subjectId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.INVALIDATE_ACCOUNT_RECOVERY, "subject", "hidden");
        }
        final IdentityRepositorySnapshot snapshot = repository.load();
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        if (subject == null) {
            return rejected(actor, SecurityAdministrationOperation.INVALIDATE_ACCOUNT_RECOVERY, "subject", "hidden",
                    SecurityAdministrationReason.NOT_FOUND);
        }
        repository.store(invalidateActiveRecovery(snapshot, subject.subjectId(), Instant.now(clock)));
        audit(actor, SecurityAdministrationOperation.INVALIDATE_ACCOUNT_RECOVERY, "subject", subject.subjectId(),
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.NONE, Map.of());
        return RecoveryAdministrationResult.success(subject, null, null, null);
    }

    /**
     * Reads safe recovery state for a subject.
     *
     * <p>The result reports whether a contact and active recovery exist, but does not expose
     * verifier material, recovery secrets, transaction tokens, or contact values.</p>
     *
     * @param actor authenticated administrator session
     * @param subjectId target subject identifier
     * @return redacted recovery state result
     */
    public RecoveryAdministrationResult recoveryState(final SubjectSession actor, final String subjectId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.RECOVERY_STATE, "subject", "hidden");
        }
        final IdentityRepositorySnapshot snapshot = repository.load();
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        if (subject == null) {
            return rejected(actor, SecurityAdministrationOperation.RECOVERY_STATE, "subject", "hidden",
                    SecurityAdministrationReason.NOT_FOUND);
        }
        final LocalAccountRecoveryRecord recovery = snapshot.activeRecoveryForSubject(subject.subjectId());
        return RecoveryAdministrationResult.state(
                SecurityAdministrationReason.NONE,
                subject.contactValue() != null,
                recovery != null,
                recovery == null ? null : recovery.expiresAt(),
                recovery != null && recovery.totpRebindRequired());
    }

    /**
     * Confirms a recovery secret and creates constrained recovery transaction tokens.
     *
     * <p>The returned tokens are not ordinary subject sessions and grant no normal permissions.
     * They may only be presented to the recovery completion methods while the recovery record
     * remains active and unexpired.</p>
     *
     * @param username user-facing local username
     * @param recoverySecret one-time recovery secret presented by the recovering user
     * @return confirmation result with constrained transaction tokens on success
     */
    public RecoveryConfirmationResult confirmRecovery(final String username, final String recoverySecret) {
        final String normalizedUsername = IdentityValidation.validateLocalUsername(username);
        final IdentityRepositorySnapshot snapshot = repository.load();
        final LocalPasswordCredentialRecord usernameCredential = enabledLocalCredentialByUsername(
                snapshot,
                normalizedUsername);
        final IdentitySubjectRecord subject = usernameCredential == null
                ? null
                : snapshot.subject(usernameCredential.subjectId());
        final LocalAccountRecoveryRecord recovery = subject == null ? null : snapshot.activeRecoveryForSubject(subject.subjectId());
        final LocalPasswordCredentialRecord credential = recovery == null
                ? null
                : snapshot.localPasswordCredential(recovery.credentialId());
        if (subject == null || !subject.enabled() || subject.contactValue() == null || recovery == null
                || credential == null || !credential.enabled()
                || !credential.credentialId().equals(usernameCredential.credentialId())
                || recovery.recoverySecretConsumed()
                || recovery.expired(Instant.now(clock))) {
            recoveryVerifier.verifyDummy("recovery-secret");
            auditAnonymous(SecurityAdministrationOperation.CONFIRM_ACCOUNT_RECOVERY, SecurityAdministrationStatus.REJECTED,
                    SecurityAdministrationReason.RECOVERY_SECRET_INVALID);
            return RecoveryConfirmationResult.rejected(SecurityAdministrationReason.RECOVERY_SECRET_INVALID);
        }
        if (!recoveryVerifier.verify(
                recoverySecret,
                recovery.recoverySalt(),
                recovery.recoveryVerifier(),
                "recovery-secret")) {
            auditAnonymous(SecurityAdministrationOperation.CONFIRM_ACCOUNT_RECOVERY, SecurityAdministrationStatus.REJECTED,
                    SecurityAdministrationReason.RECOVERY_SECRET_INVALID);
            return RecoveryConfirmationResult.rejected(SecurityAdministrationReason.RECOVERY_SECRET_INVALID);
        }
        final LocalAccountRecoveryCrypto.IssuedSecret passwordToken =
                LocalAccountRecoveryCrypto.issueSecret(secureRandom, "password-transaction");
        final LocalAccountRecoveryCrypto.IssuedSecret totpToken = recovery.totpRebindRequired()
                ? LocalAccountRecoveryCrypto.issueSecret(secureRandom, "totp-transaction")
                : null;
        repository.store(snapshot.withLocalAccountRecovery(recovery.withConfirmation(
                passwordToken.saltHex(),
                passwordToken.verifier(),
                totpToken == null ? null : totpToken.saltHex(),
                totpToken == null ? null : totpToken.verifier())));
        auditAnonymous(SecurityAdministrationOperation.CONFIRM_ACCOUNT_RECOVERY, SecurityAdministrationStatus.SUCCESS,
                SecurityAdministrationReason.NONE);
        return RecoveryConfirmationResult.confirmed(
                recoveryTransactionToken(
                        PASSWORD_TRANSACTION_TOKEN_PREFIX,
                        recovery.recoveryId(),
                        passwordToken.plaintext()),
                totpToken == null
                        ? null
                        : recoveryTransactionToken(
                                TOTP_TRANSACTION_TOKEN_PREFIX,
                                recovery.recoveryId(),
                                totpToken.plaintext()),
                recovery.expiresAt(),
                recovery.totpRebindRequired());
    }

    /**
     * Completes password reset using a constrained recovery transaction token.
     *
     * <p>The supplied password bytes are copied into the verifier computation and wiped before this
     * method returns. A successful password reset consumes the password transaction token and leaves
     * any required TOTP rebind pending until {@link #completeTotp(String)} succeeds.</p>
     *
     * @param passwordRecoveryToken constrained password recovery transaction token
     * @param newPassword caller-owned plaintext password bytes
     * @return password completion result
     */
    public RecoveryCompletionResult completePassword(
            final String passwordRecoveryToken,
            final byte[] newPassword) {
        Objects.requireNonNull(newPassword, "newPassword");
        final IdentityRepositorySnapshot snapshot = repository.load();
        final VerifiedRecovery verifiedRecovery = activeConfirmedRecoveryByPasswordToken(snapshot, passwordRecoveryToken);
        final LocalAccountRecoveryRecord recovery = verifiedRecovery == null ? null : verifiedRecovery.recovery();
        if (recovery == null) {
            auditAnonymous(SecurityAdministrationOperation.COMPLETE_RECOVERY_PASSWORD,
                    SecurityAdministrationStatus.REJECTED, SecurityAdministrationReason.RECOVERY_SECRET_INVALID);
            return RecoveryCompletionResult.rejected(SecurityAdministrationReason.RECOVERY_SECRET_INVALID);
        }
        final LocalPasswordCredentialRecord credential = snapshot.localPasswordCredential(recovery.credentialId());
        final byte[] salt = AuthenticationCrypto.randomBytes(secureRandom, 32);
        try (WipeableSecret password = WipeableSecret.copyOf(newPassword)) {
            if (LocalPasswordMfaCredentialFactory.passwordExceedsLimit(password)) {
                auditAnonymous(SecurityAdministrationOperation.COMPLETE_RECOVERY_PASSWORD,
                        SecurityAdministrationStatus.REJECTED, SecurityAdministrationReason.STORE_REJECTED);
                return RecoveryCompletionResult.rejected(SecurityAdministrationReason.STORE_REJECTED);
            }
            final LocalPasswordCredentialRecord replacement = credential.withPasswordVerifier(
                    AuthenticationCrypto.lowerHex(salt),
                    AuthenticationCrypto.computePasswordVerifier(
                            password,
                            salt,
                            LocalPasswordCredentialRecord.minimumPbkdf2Iterations()),
                    LocalPasswordCredentialRecord.minimumPbkdf2Iterations());
            final String now = Instant.now(clock).toString();
            repository.store(snapshot
                    .withLocalPasswordCredential(replacement)
                    .withLocalAccountRecovery(recovery.withPasswordConsumed(now)));
        } finally {
            Arrays.fill(newPassword, (byte) 0);
            Arrays.fill(salt, (byte) 0);
        }
        auditAnonymous(SecurityAdministrationOperation.COMPLETE_RECOVERY_PASSWORD,
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.NONE);
        return RecoveryCompletionResult.passwordCompleted(recovery.totpRebindRequired());
    }

    /**
     * Completes TOTP rebind using a constrained recovery transaction token.
     *
     * <p>The method generates new TOTP seed material, imports it into the configured provider, and
     * stores only the provider-owned reference on the local credential. The provisioning secret is
     * returned once to the recovering user and is not persisted in the identity repository.</p>
     *
     * @param totpRecoveryToken constrained TOTP recovery transaction token
     * @return TOTP completion result with one-time provisioning material on success
     */
    public RecoveryCompletionResult completeTotp(final String totpRecoveryToken) {
        final IdentityRepositorySnapshot snapshot = repository.load();
        final VerifiedRecovery verifiedRecovery = activeConfirmedRecoveryByTotpToken(snapshot, totpRecoveryToken);
        final LocalAccountRecoveryRecord recovery = verifiedRecovery == null ? null : verifiedRecovery.recovery();
        if (recovery == null) {
            auditAnonymous(SecurityAdministrationOperation.COMPLETE_RECOVERY_TOTP,
                    SecurityAdministrationStatus.REJECTED, SecurityAdministrationReason.RECOVERY_SECRET_INVALID);
            return RecoveryCompletionResult.rejected(SecurityAdministrationReason.RECOVERY_SECRET_INVALID);
        }
        if (!recovery.passwordTransactionConsumed()) {
            auditAnonymous(SecurityAdministrationOperation.COMPLETE_RECOVERY_TOTP,
                    SecurityAdministrationStatus.REJECTED, SecurityAdministrationReason.RECOVERY_SEQUENCE_INVALID);
            return RecoveryCompletionResult.rejected(SecurityAdministrationReason.RECOVERY_SEQUENCE_INVALID);
        }
        final LocalPasswordCredentialRecord credential = snapshot.localPasswordCredential(recovery.credentialId());
        final String secretRef = "mfa-totp-" + IdentityValidation.newRepositoryId().substring("repo-".length());
        final byte[] seed = AuthenticationCrypto.randomBytes(secureRandom, TOTP_SECRET_BYTES);
        final String provisioningSecret = base32(seed);
        try (WipeableSecret secret = WipeableSecret.copyOf(seed)) {
            final SecretProvider provider = secretProviderRegistry.provider(totpProviderKind);
            final SecretLifecycleResult imported = provider.importSecret(secretRef, TOTP_IMPORT_ALGORITHM, secret);
            if (imported.status() != SecretLifecycleStatus.SUCCESS) {
                auditAnonymous(SecurityAdministrationOperation.COMPLETE_RECOVERY_TOTP,
                        SecurityAdministrationStatus.UNSUPPORTED,
                        SecurityAdministrationReason.RECOVERY_TOTP_UNSUPPORTED);
                return RecoveryCompletionResult.rejected(SecurityAdministrationReason.RECOVERY_TOTP_UNSUPPORTED);
            }
            final LocalPasswordCredentialRecord replacement = credential.withActiveMfa(
                    secretRef,
                    imported.reference().source());
            repository.store(snapshot
                    .withLocalPasswordCredential(replacement)
                    .withLocalAccountRecovery(recovery.withTotpConsumed(Instant.now(clock).toString())));
        } catch (final SecretProviderException exception) {
            auditAnonymous(SecurityAdministrationOperation.COMPLETE_RECOVERY_TOTP,
                    SecurityAdministrationStatus.UNSUPPORTED,
                    SecurityAdministrationReason.RECOVERY_TOTP_UNSUPPORTED);
            return RecoveryCompletionResult.rejected(SecurityAdministrationReason.RECOVERY_TOTP_UNSUPPORTED);
        } finally {
            Arrays.fill(seed, (byte) 0);
        }
        auditAnonymous(SecurityAdministrationOperation.COMPLETE_RECOVERY_TOTP,
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.NONE);
        return RecoveryCompletionResult.totpCompleted(provisioningSecret, secretRef);
    }

    private LocalAccountRecoveryRecord activeConfirmedRecovery(
            final IdentityRepositorySnapshot snapshot,
            final IdentitySubjectRecord subject) {
        if (subject == null || !subject.enabled() || subject.contactValue() == null) {
            return null;
        }
        final LocalAccountRecoveryRecord recovery = snapshot.activeRecoveryForSubject(subject.subjectId());
        if (recovery == null || !recovery.recoverySecretConsumed()) {
            return null;
        }
        final LocalPasswordCredentialRecord credential = snapshot.localPasswordCredential(recovery.credentialId());
        if (credential == null || !credential.enabled()) {
            return null;
        }
        return recovery;
    }

    private VerifiedRecovery activeConfirmedRecoveryByPasswordToken(
            final IdentityRepositorySnapshot snapshot,
            final String passwordRecoveryToken) {
        final RecoveryTransactionToken token = parseRecoveryTransactionToken(
                passwordRecoveryToken,
                PASSWORD_TRANSACTION_TOKEN_PREFIX);
        if (token == null) {
            recoveryVerifier.verifyDummy("password-transaction");
            return null;
        }
        final LocalAccountRecoveryRecord recovery = snapshot.activeRecoveryByRecoveryId(token.recoveryId());
        if (recovery == null
                || !recovery.recoverySecretConsumed()
                || recovery.passwordTransactionConsumed()
                || recovery.passwordTransactionSalt() == null
                || recovery.expired(Instant.now(clock))) {
            recoveryVerifier.verifyDummy("password-transaction");
            return null;
        }
        if (!recoveryVerifier.verify(
                token.secret(),
                recovery.passwordTransactionSalt(),
                recovery.passwordTransactionVerifier(),
                "password-transaction")) {
            return null;
        }
        return verifiedRecovery(snapshot, recovery);
    }

    private VerifiedRecovery activeConfirmedRecoveryByTotpToken(
            final IdentityRepositorySnapshot snapshot,
            final String totpRecoveryToken) {
        final RecoveryTransactionToken token = parseRecoveryTransactionToken(
                totpRecoveryToken,
                TOTP_TRANSACTION_TOKEN_PREFIX);
        if (token == null) {
            recoveryVerifier.verifyDummy("totp-transaction");
            return null;
        }
        final LocalAccountRecoveryRecord recovery = snapshot.activeRecoveryByRecoveryId(token.recoveryId());
        if (recovery == null
                || !recovery.recoverySecretConsumed()
                || !recovery.totpRebindRequired()
                || recovery.totpTransactionConsumed()
                || recovery.totpTransactionSalt() == null
                || recovery.expired(Instant.now(clock))) {
            recoveryVerifier.verifyDummy("totp-transaction");
            return null;
        }
        if (!recoveryVerifier.verify(
                token.secret(),
                recovery.totpTransactionSalt(),
                recovery.totpTransactionVerifier(),
                "totp-transaction")) {
            return null;
        }
        return verifiedRecovery(snapshot, recovery);
    }

    private VerifiedRecovery verifiedRecovery(
            final IdentityRepositorySnapshot snapshot,
            final LocalAccountRecoveryRecord tokenMatchedRecovery) {
        final IdentitySubjectRecord subject = snapshot.subject(tokenMatchedRecovery.subjectId());
        final LocalAccountRecoveryRecord activeRecovery = activeConfirmedRecovery(snapshot, subject);
        if (activeRecovery == null || !activeRecovery.recoveryId().equals(tokenMatchedRecovery.recoveryId())) {
            return null;
        }
        return new VerifiedRecovery(activeRecovery);
    }

    private static String recoveryTransactionToken(
            final String prefix,
            final String recoveryId,
            final String secret) {
        return prefix + '.' + recoveryId + '.' + secret;
    }

    private static RecoveryTransactionToken parseRecoveryTransactionToken(
            final String token,
            final String expectedPrefix) {
        if (token == null || token.isBlank() || token.length() > MAX_RECOVERY_TRANSACTION_TOKEN_CHARS) {
            return null;
        }
        final int firstSeparator = token.indexOf('.');
        if (firstSeparator <= 0) {
            return null;
        }
        final int secondSeparator = token.indexOf('.', firstSeparator + 1);
        if (secondSeparator <= firstSeparator + 1 || secondSeparator == token.length() - 1
                || token.indexOf('.', secondSeparator + 1) >= 0) {
            return null;
        }
        if (!token.substring(0, firstSeparator).equals(expectedPrefix)) {
            return null;
        }
        final String recoveryId = token.substring(firstSeparator + 1, secondSeparator);
        if (!validRecoveryTransactionId(recoveryId)) {
            return null;
        }
        final String secret = token.substring(secondSeparator + 1);
        if (invalidTransactionSecret(secret)) {
            return null;
        }
        return new RecoveryTransactionToken(recoveryId, secret);
    }

    private static boolean validRecoveryTransactionId(final String recoveryId) {
        if (!recoveryId.startsWith("recovery-") || recoveryId.length() > 64) {
            return false;
        }
        for (int index = 0; index < recoveryId.length(); index++) {
            final char character = recoveryId.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-') {
                return false;
            }
        }
        return true;
    }

    private static boolean invalidTransactionSecret(final String secret) {
        if (secret.length() < MIN_TRANSACTION_SECRET_CHARS || secret.length() > MAX_TRANSACTION_SECRET_CHARS) {
            return true;
        }
        for (int index = 0; index < secret.length(); index++) {
            final char character = secret.charAt(index);
            if (!((character >= 'A' && character <= 'Z')
                    || (character >= 'a' && character <= 'z')
                    || (character >= '0' && character <= '9')
                    || character == '-'
                    || character == '_')) {
                return true;
            }
        }
        return false;
    }

    private IdentityRepositorySnapshot invalidateActiveRecovery(
            final IdentityRepositorySnapshot snapshot,
            final String subjectId,
            final Instant now) {
        final LocalAccountRecoveryRecord recovery = snapshot.activeRecoveryForSubject(subjectId);
        if (recovery == null) {
            return snapshot;
        }
        return snapshot.withLocalAccountRecovery(recovery.withInvalidated(now.toString()));
    }

    private IssuedRecovery issueRecoveryRecord(
            final IdentityRepositorySnapshot snapshot,
            final IdentitySubjectRecord subject,
            final LocalPasswordCredentialRecord credential,
            final int validityMinutes,
            final boolean requireTotpRebind) {
        final int minutes = validateValidityMinutes(validityMinutes);
        final Instant now = Instant.now(clock);
        final Instant expiresAt = now.plus(Duration.ofMinutes(minutes));
        final LocalAccountRecoveryCrypto.IssuedSecret recoverySecret =
                LocalAccountRecoveryCrypto.issueSecret(secureRandom, "recovery-secret");
        final LocalAccountRecoveryRecord record = new LocalAccountRecoveryRecord(
                "recovery-" + IdentityValidation.newRepositoryId().substring("repo-".length()),
                subject.subjectId(),
                credential.credentialId(),
                true,
                now.toString(),
                expiresAt.toString(),
                recoverySecret.saltHex(),
                recoverySecret.verifier(),
                false,
                null,
                null,
                false,
                null,
                null,
                false,
                requireTotpRebind,
                null,
                null);
        IdentityRepositorySnapshot next = invalidateActiveRecovery(snapshot, subject.subjectId(), now);
        if (requireTotpRebind) {
            next = next.withLocalPasswordCredential(credential.withPendingMfaRebind());
        }
        repository.store(next.withLocalAccountRecovery(record));
        return new IssuedRecovery(recoverySecret, expiresAt);
    }

    private boolean dominatesAdminTarget(
            final SubjectSession actor,
            final IdentityRepositorySnapshot snapshot,
            final IdentitySubjectRecord target) {
        if (actor.subjectId().equals(target.subjectId())) {
            return false;
        }
        if (!targetIsAdministrator(snapshot, target)) {
            return true;
        }
        return actor.identityPermissions().contains(IdentityPermission.SERVER_ADMIN)
                && actor.activeClearanceRank() >= target.maxClearanceRank()
                && actor.integrityRank() >= target.integrityRank()
                && actor.activeCompartments().containsAll(target.compartments());
    }

    private static boolean targetIsAdministrator(
            final IdentityRepositorySnapshot snapshot,
            final IdentitySubjectRecord target) {
        for (final IdentityRoleRecord role : snapshot.roles()) {
            if (target.roleIds().contains(role.roleId())
                    && role.enabled()
                    && (role.permissions().contains(IdentityPermission.SECURITY_ADMIN)
                    || role.permissions().contains(IdentityPermission.SERVER_ADMIN))) {
                return true;
            }
        }
        return false;
    }

    private static LocalPasswordCredentialRecord enabledLocalCredential(
            final IdentityRepositorySnapshot snapshot,
            final String subjectId) {
        for (final LocalPasswordCredentialRecord credential : snapshot.localPasswordCredentials()) {
            if (credential.enabled() && credential.subjectId().equals(subjectId)) {
                return credential;
            }
        }
        return null;
    }

    private static LocalPasswordCredentialRecord enabledLocalCredentialByUsername(
            final IdentityRepositorySnapshot snapshot,
            final String username) {
        for (final LocalPasswordCredentialRecord credential : snapshot.localPasswordCredentials()) {
            if (credential.enabled()
                    && TransportAuthenticationFacade.LOCAL_PASSWORD_MFA_PROVIDER_ID.equals(credential.providerId())
                    && credential.username().equals(username)) {
                return credential;
            }
        }
        return null;
    }

    private static boolean eligibleSelfServiceSubject(
            final IdentityRepositorySnapshot snapshot,
            final IdentitySubjectRecord subject,
            final LocalPasswordCredentialRecord credential) {
        return subject != null
                && subject.enabled()
                && subject.contactValue() != null
                && credential != null
                && credential.enabled()
                && !targetIsAdministrator(snapshot, subject);
    }

    private static int validateValidityMinutes(final int minutes) {
        if (minutes < MIN_VALIDITY_MINUTES || minutes > MAX_VALIDITY_MINUTES) {
            throw new IdentityRepositoryFormatException("Recovery validity minutes are outside the supported range.");
        }
        return minutes;
    }

    private static void ignoreDeliveryFailure(final RecoveryDeliveryException exception) {
        Objects.requireNonNull(exception, "exception");
    }

    private static boolean isSecurityAdmin(final SubjectSession actor) {
        return actor != null && (actor.identityPermissions().contains(IdentityPermission.SECURITY_ADMIN)
                || actor.identityPermissions().contains(IdentityPermission.SERVER_ADMIN));
    }

    private RecoveryAdministrationResult denied(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String targetKind,
            final String targetId) {
        audit(actor, operation, targetKind, targetId, SecurityAdministrationStatus.DENIED,
                SecurityAdministrationReason.UNAUTHORIZED, Map.of());
        return RecoveryAdministrationResult.rejected(SecurityAdministrationStatus.DENIED,
                SecurityAdministrationReason.UNAUTHORIZED);
    }

    private RecoveryAdministrationResult rejected(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String targetKind,
            final String targetId,
            final SecurityAdministrationReason reason) {
        audit(actor, operation, targetKind, targetId, SecurityAdministrationStatus.REJECTED, reason, Map.of());
        return RecoveryAdministrationResult.rejected(SecurityAdministrationStatus.REJECTED, reason);
    }

    private void auditAnonymous(
            final SecurityAdministrationOperation operation,
            final SecurityAdministrationStatus status,
            final SecurityAdministrationReason reason) {
        audit(null, operation, "recovery", "hidden", status, reason, Map.of());
    }

    private void audit(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String targetKind,
            final String targetId,
            final SecurityAdministrationStatus status,
            final SecurityAdministrationReason reason,
            final Map<String, String> payload) {
        final String actorId = actor == null ? "anonymous" : actor.subjectId();
        auditSink.record(new SecurityAdministrationAuditEvent(
                Instant.now(clock),
                operation,
                actorId,
                targetKind,
                targetId,
                status,
                reason,
                Map.copyOf(payload)));
    }

    private static String base32(final byte[] value) {
        final char[] alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();
        final StringBuilder builder = new StringBuilder(((value.length + 4) / 5) * 8);
        int buffer = 0;
        int bitsLeft = 0;
        for (final byte current : value) {
            buffer = (buffer << 8) | (current & 0xff);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                builder.append(alphabet[(buffer >> (bitsLeft - 5)) & 0x1f]);
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            builder.append(alphabet[(buffer << (5 - bitsLeft)) & 0x1f]);
        }
        return builder.toString();
    }

    /**
     * Redacted result for administrator recovery operations.
     *
     * @param status closed administration status
     * @param reason closed reason code
     * @param affectedCount number of mutated records represented by the result
     * @param recoverySecret one-time plaintext recovery secret, present only on successful issue
     * @param contactValue target contact value, present only on successful issue
     * @param expiresAt recovery expiration instant when safely available
     * @param contactPresent whether the target has recovery contact metadata
     * @param activeRecovery whether an active recovery record exists
     * @param totpRebindRequired whether the active recovery requires TOTP rebind
     */
    public record RecoveryAdministrationResult(
            SecurityAdministrationStatus status,
            SecurityAdministrationReason reason,
            int affectedCount,
            String recoverySecret,
            String contactValue,
            String expiresAt,
            boolean contactPresent,
            boolean activeRecovery,
            boolean totpRebindRequired) {

        static RecoveryAdministrationResult success(
                final IdentitySubjectRecord subject,
                final LocalAccountRecoveryRecord activeRecovery,
                final String recoverySecret,
                final String contactValue) {
            return new RecoveryAdministrationResult(
                    SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.NONE,
                    1,
                    recoverySecret,
                    contactValue,
                    activeRecovery == null ? null : activeRecovery.expiresAt(),
                    subject.contactValue() != null,
                    activeRecovery != null,
                    activeRecovery != null && activeRecovery.totpRebindRequired());
        }

        static RecoveryAdministrationResult state(
                final SecurityAdministrationReason reason,
                final boolean contactPresent,
                final boolean activeRecovery,
                final String expiresAt,
                final boolean totpRebindRequired) {
            return new RecoveryAdministrationResult(
                    SecurityAdministrationStatus.SUCCESS,
                    reason,
                    0,
                    null,
                    null,
                    expiresAt,
                    contactPresent,
                    activeRecovery,
                    totpRebindRequired);
        }

        static RecoveryAdministrationResult rejected(
                final SecurityAdministrationStatus status,
                final SecurityAdministrationReason reason) {
            return new RecoveryAdministrationResult(status, reason, 0, null, null, null, false, false, false);
        }
    }

    /**
     * Result for user recovery confirmation.
     *
     * @param status closed administration status
     * @param reason closed reason code
     * @param passwordRecoveryToken constrained token for password completion
     * @param totpRecoveryToken constrained token for TOTP completion when rebind is required
     * @param expiresAt recovery expiration instant
     * @param totpRequired whether TOTP rebind remains required
     */
    public record RecoveryConfirmationResult(
            SecurityAdministrationStatus status,
            SecurityAdministrationReason reason,
            String passwordRecoveryToken,
            String totpRecoveryToken,
            String expiresAt,
            boolean totpRequired) {

        static RecoveryConfirmationResult confirmed(
                final String passwordToken,
                final String totpToken,
                final String expiresAt,
                final boolean totpRequired) {
            return new RecoveryConfirmationResult(
                    SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.NONE,
                    passwordToken,
                    totpToken,
                    expiresAt,
                    totpRequired);
        }

        static RecoveryConfirmationResult rejected(final SecurityAdministrationReason reason) {
            return new RecoveryConfirmationResult(
                    SecurityAdministrationStatus.REJECTED,
                    reason,
                    null,
                    null,
                    null,
                    false);
        }
    }

    /**
     * Result for recovery completion operations.
     *
     * @param status closed administration status
     * @param reason closed reason code
     * @param totpPendingRebind whether ordinary login remains blocked pending TOTP rebind
     * @param totpProvisioningSecret one-time TOTP provisioning secret returned only to the recovery user
     * @param totpSecretRef non-secret provider reference for the rebound TOTP factor
     */
    public record RecoveryCompletionResult(
            SecurityAdministrationStatus status,
            SecurityAdministrationReason reason,
            boolean totpPendingRebind,
            String totpProvisioningSecret,
            String totpSecretRef) {

        static RecoveryCompletionResult passwordCompleted(final boolean totpPendingRebind) {
            return new RecoveryCompletionResult(
                    SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.NONE,
                    totpPendingRebind,
                    null,
                    null);
        }

        static RecoveryCompletionResult totpCompleted(
                final String provisioningSecret,
                final String secretRef) {
            return new RecoveryCompletionResult(
                    SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.NONE,
                    false,
                    provisioningSecret,
                    secretRef);
        }

        static RecoveryCompletionResult rejected(final SecurityAdministrationReason reason) {
            return new RecoveryCompletionResult(
                    SecurityAdministrationStatus.REJECTED,
                    reason,
                false,
                null,
                null);
        }
    }

    /**
     * Generic public result for self-service recovery request initiation.
     *
     * @param accepted whether the request received a generic accepted response
     * @param serviceAvailable whether self-service request delivery is globally available
     */
    public record SelfServiceRecoveryRequestResult(boolean accepted, boolean serviceAvailable) {

        static SelfServiceRecoveryRequestResult acceptedResult() {
            return new SelfServiceRecoveryRequestResult(true, true);
        }

        static SelfServiceRecoveryRequestResult unavailableResult() {
            return new SelfServiceRecoveryRequestResult(false, false);
        }
    }

    private record IssuedRecovery(LocalAccountRecoveryCrypto.IssuedSecret recoverySecret, Instant expiresAt) {
    }

    private record VerifiedRecovery(LocalAccountRecoveryRecord recovery) {
    }

    private record RecoveryTransactionToken(String recoveryId, String secret) {
    }

    interface RecoveryVerifier {

        boolean verify(String presentedSecret, String saltHex, String expectedVerifier, String purpose);

        void verifyDummy(String purpose);
    }

    enum DefaultRecoveryVerifier implements RecoveryVerifier {
        INSTANCE;

        @Override
        public boolean verify(
                final String presentedSecret,
                final String saltHex,
                final String expectedVerifier,
                final String purpose) {
            return LocalAccountRecoveryCrypto.verify(presentedSecret, saltHex, expectedVerifier, purpose);
        }

        @Override
        public void verifyDummy(final String purpose) {
            LocalAccountRecoveryCrypto.verifyDummy(purpose);
        }
    }
}
