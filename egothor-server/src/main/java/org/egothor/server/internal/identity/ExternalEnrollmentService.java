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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationAuditSink;
import org.egothor.server.internal.security.SecurityAdministrationOperation;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.security.SecurityAdministrationStatus;

/**
 * Bounded external enrollment and low-provisioning service over normalized evidence.
 */
public final class ExternalEnrollmentService {

    private static final String SUBJECT_HASH_DOMAIN = "egothor-external-enrollment-subject-hash-v1";
    private static final String POLICY_FINGERPRINT_DOMAIN = "egothor-external-enrollment-policy-v1";
    private static final String AUTO_ACTOR = "sub-00000000-0000-0000-0000-000000000000";
    private static final String AUDIT_TARGET_HIDDEN = "external-enrollment";

    private final IdentityRepository repository;
    private final Clock clock;
    private final SecurityAdministrationAuditSink auditSink;

    /**
     * Creates an external enrollment service.
     *
     * @param repository identity repository
     * @param clock deterministic clock
     */
    public ExternalEnrollmentService(final IdentityRepository repository, final Clock clock) {
        this(repository, clock, SecurityAdministrationAuditSink.noOp());
    }

    /**
     * Creates an external enrollment service with an authentication-time audit sink.
     *
     * @param repository identity repository
     * @param clock deterministic clock
     * @param auditSink redacted security audit sink, or {@code null} for an explicit no-op sink
     */
    public ExternalEnrollmentService(
            final IdentityRepository repository,
            final Clock clock,
            final SecurityAdministrationAuditSink auditSink) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.auditSink = auditSink == null ? SecurityAdministrationAuditSink.noOp() : auditSink;
    }

    /**
     * Lists safe policy summaries.
     *
     * @return policy summaries
     */
    public List<ExternalEnrollmentPolicyAdministrationSummary> listPolicies() {
        final List<ExternalEnrollmentPolicyRecord> policies = repository.load().externalEnrollmentPolicies();
        final ArrayList<ExternalEnrollmentPolicyAdministrationSummary> summaries = new ArrayList<>(policies.size());
        for (final ExternalEnrollmentPolicyRecord policy : policies) {
            summaries.add(ExternalEnrollmentPolicyAdministrationSummary.fromRecord(policy));
        }
        return List.copyOf(summaries);
    }

    /**
     * Creates or replaces a durable enrollment policy.
     *
     * @param request policy request
     * @param actorSubjectId authorized administrator subject id
     * @return safe policy summary
     */
    public ExternalEnrollmentPolicyAdministrationSummary upsertPolicy(
            final ExternalEnrollmentPolicyAdministrationRequest request,
            final String actorSubjectId) {
        final String actor = IdentityValidation.validateSubjectId(actorSubjectId);
        final String now = clock.instant().toString();
        final IdentityRepositorySnapshot snapshot = repository.load();
        final ExternalEnrollmentPolicyRecord existing = policy(snapshot, request.policyId());
        final String createdAt = existing == null ? now : existing.createdAt();
        final String createdBy = existing == null ? actor : existing.createdBy();
        final String fingerprint = policyFingerprint(request, createdAt, now, createdBy, actor);
        final ExternalEnrollmentPolicyRecord record = new ExternalEnrollmentPolicyRecord(
                request.policyId(),
                request.enabled(),
                request.enabled() ? request.mode() : ExternalEnrollmentPolicyMode.DISABLED,
                request.providerId(),
                request.providerKindId(),
                request.evidenceKindId(),
                request.evidenceSchemaId(),
                request.issuer(),
                request.audience(),
                request.verificationComponentId(),
                request.trustAnchorFingerprintSummary(),
                request.certificateFingerprintSummary(),
                request.matchMode(),
                request.externalSubjectHash(),
                request.claimNames(),
                request.defaultSecurityDomainId(),
                request.defaultClearanceLabel(),
                request.defaultClearanceRank(),
                request.defaultIntegrityLabel(),
                request.defaultIntegrityRank(),
                request.defaultCompartments(),
                request.defaultGroupIds(),
                request.defaultRoleIds(),
                request.targetSubjectId(),
                request.fallbackToPending(),
                request.pendingTtlMinutes(),
                createdAt,
                now,
                createdBy,
                actor,
                fingerprint);
        repository.updateExternalEnrollmentPolicy(record);
        return ExternalEnrollmentPolicyAdministrationSummary.fromRecord(record);
    }

    /**
     * Disables an enrollment policy.
     *
     * @param policyId policy identifier
     * @param actorSubjectId authorized administrator subject id
     * @return safe policy summary
     */
    public ExternalEnrollmentPolicyAdministrationSummary disablePolicy(
            final String policyId,
            final String actorSubjectId) {
        final IdentityRepositorySnapshot snapshot = repository.load();
        final ExternalEnrollmentPolicyRecord existing = requirePolicy(snapshot, policyId);
        final String actor = IdentityValidation.validateSubjectId(actorSubjectId);
        final String now = clock.instant().toString();
        final ExternalEnrollmentPolicyRecord disabled = existing.withEnabled(
                false,
                actor,
                now,
                sha256(POLICY_FINGERPRINT_DOMAIN + "\ndisabled\n" + existing.policyFingerprint() + '\n' + now));
        repository.updateExternalEnrollmentPolicy(disabled);
        return ExternalEnrollmentPolicyAdministrationSummary.fromRecord(disabled);
    }

    /**
     * Lists safe pending enrollment summaries.
     *
     * @return pending enrollment summaries
     */
    public List<PendingExternalEnrollmentAdministrationSummary> listPendingEnrollments() {
        final List<PendingExternalEnrollmentRecord> records = repository.load().pendingExternalEnrollments();
        final ArrayList<PendingExternalEnrollmentAdministrationSummary> summaries = new ArrayList<>(records.size());
        for (final PendingExternalEnrollmentRecord record : records) {
            summaries.add(PendingExternalEnrollmentAdministrationSummary.fromRecord(record));
        }
        return List.copyOf(summaries);
    }

    /**
     * Evaluates a validated unknown external evidence item during authentication.
     *
     * @param evidence normalized evidence
     * @return provider authentication result
     */
    ProviderAuthenticationResult authenticateUnknownEvidence(final ExternalIdentityEvidence evidence) {
        final EnrollmentMutationResult result;
        try {
            result = evaluateAndMaybeMutate(evidence, true);
        } catch (final IdentityRepositoryFormatException | IllegalArgumentException exception) {
            auditAuthenticationDecision(
                    SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_DENIED,
                    SecurityAdministrationStatus.REJECTED,
                    ExternalEnrollmentReason.POLICY_INVALID,
                    null,
                    null,
                    null,
                    evidence);
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.NO_BINDING_FOUND,
                    ExternalEnrollmentReason.POLICY_INVALID.name());
        }
        if (result.decision == ExternalEnrollmentDecision.AUTO_CREATE_LOW
                || result.decision == ExternalEnrollmentDecision.AUTO_BIND_EXISTING_LOW) {
            return ProviderAuthenticationResult.success(result.subjectId, evidence.expiresAt() == null
                    ? null
                    : Instant.parse(evidence.expiresAt()));
        }
        return ProviderAuthenticationResult.failure(AuthenticationFailureReason.NO_BINDING_FOUND, result.reason.name());
    }

    /**
     * Simulates policy matching for normalized external evidence without mutation.
     *
     * @param evidence normalized evidence
     * @return safe simulation summary
     */
    public ExternalEnrollmentSimulationSummary simulate(final ExternalIdentityEvidence evidence) {
        final EnrollmentMutationResult result = evaluateAndMaybeMutate(evidence, false);
        return result.summary;
    }

    /**
     * Simulates policy matching for a public administration request without mutation.
     *
     * @param request normalized evidence request
     * @return safe simulation summary
     */
    public ExternalEnrollmentSimulationSummary simulate(final ExternalIdentityBindingAdministrationRequest request) {
        return simulate(Objects.requireNonNull(request, "request").evidence());
    }

    /**
     * Approves a pending enrollment by creating a low subject and binding the evidence.
     *
     * @param enrollmentId enrollment identifier
     * @param actorSubjectId authorized administrator subject id
     * @return pending enrollment summary
     */
    public PendingExternalEnrollmentAdministrationSummary approveCreateLow(
            final String enrollmentId,
            final String actorSubjectId) {
        return approve(enrollmentId, actorSubjectId, null, true);
    }

    /**
     * Approves a pending enrollment by binding an existing low subject.
     *
     * @param enrollmentId enrollment identifier
     * @param actorSubjectId authorized administrator subject id
     * @param subjectId existing low subject identifier
     * @return pending enrollment summary
     */
    public PendingExternalEnrollmentAdministrationSummary approveBindExisting(
            final String enrollmentId,
            final String actorSubjectId,
            final String subjectId) {
        return approve(enrollmentId, actorSubjectId, subjectId, false);
    }

    /**
     * Rejects a pending enrollment.
     *
     * @param enrollmentId enrollment identifier
     * @param actorSubjectId authorized administrator subject id
     * @return pending enrollment summary
     */
    public PendingExternalEnrollmentAdministrationSummary reject(
            final String enrollmentId,
            final String actorSubjectId) {
        return decide(enrollmentId, actorSubjectId, PendingExternalEnrollmentState.REJECTED, "REJECTED");
    }

    /**
     * Expires a pending enrollment.
     *
     * @param enrollmentId enrollment identifier
     * @param actorSubjectId authorized administrator subject id
     * @return pending enrollment summary
     */
    public PendingExternalEnrollmentAdministrationSummary expire(
            final String enrollmentId,
            final String actorSubjectId) {
        return decide(enrollmentId, actorSubjectId, PendingExternalEnrollmentState.EXPIRED, "EXPIRED");
    }

    private PendingExternalEnrollmentAdministrationSummary approve(
            final String enrollmentId,
            final String actorSubjectId,
            final String subjectId,
            final boolean createLow) {
        final String actor = IdentityValidation.validateSubjectId(actorSubjectId);
        final IdentityRepositorySnapshot snapshot = repository.load();
        final PendingExternalEnrollmentRecord enrollment = requirePending(snapshot, enrollmentId);
        final Instant now = clock.instant();
        if (!now.isBefore(Instant.parse(enrollment.expiresAt()))) {
            throw new IdentityRepositoryFormatException("Pending external enrollment is expired.");
        }
        final ExternalEnrollmentPolicyRecord policy = requirePolicy(snapshot, enrollment.policyId());
        if (!policy.enabled() || policy.mode() == ExternalEnrollmentPolicyMode.DISABLED) {
            throw new IdentityRepositoryFormatException("External enrollment policy is disabled.");
        }
        if (createLow && policy.mode() != ExternalEnrollmentPolicyMode.PENDING_APPROVAL) {
            throw new IdentityRepositoryFormatException("Create-low approval requires a pending-approval policy.");
        }
        final String targetSubjectId = createLow
                ? "sub-" + UUID.randomUUID()
                : IdentityValidation.validateSubjectId(subjectId);
        final IdentitySubjectRecord subject = createLow
                ? lowSubject(policy, targetSubjectId)
                : requireLowSubject(snapshot, policy, targetSubjectId);
        final ExternalIdentityMappingRecord mapping = mappingFromEnrollment(policy, enrollment, targetSubjectId, actor, now);
        final PendingExternalEnrollmentRecord approved = enrollment.withDecision(
                PendingExternalEnrollmentState.APPROVED,
                actor,
                now.toString(),
                createLow ? "APPROVED_CREATE_LOW" : "APPROVED_BIND_EXISTING");
        repository.store(snapshot.withSubjectMappingAndPending(subject, mapping, approved));
        return PendingExternalEnrollmentAdministrationSummary.fromRecord(approved);
    }

    private PendingExternalEnrollmentAdministrationSummary decide(
            final String enrollmentId,
            final String actorSubjectId,
            final PendingExternalEnrollmentState state,
            final String reason) {
        final IdentityRepositorySnapshot snapshot = repository.load();
        final PendingExternalEnrollmentRecord enrollment = requirePending(snapshot, enrollmentId);
        final PendingExternalEnrollmentRecord decided = enrollment.withDecision(
                state,
                IdentityValidation.validateSubjectId(actorSubjectId),
                clock.instant().toString(),
                reason);
        repository.updatePendingExternalEnrollment(decided);
        return PendingExternalEnrollmentAdministrationSummary.fromRecord(decided);
    }

    private EnrollmentMutationResult evaluateAndMaybeMutate(
            final ExternalIdentityEvidence evidence,
            final boolean mutate) {
        final IdentityRepositorySnapshot snapshot = repository.load();
        final PolicyMatchResult match = matchingPolicy(snapshot, evidence);
        if (match.ambiguous()) {
            if (mutate) {
                auditAuthenticationDecision(
                        SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_DENIED,
                        SecurityAdministrationStatus.REJECTED,
                        ExternalEnrollmentReason.AMBIGUOUS_POLICY,
                        null,
                        null,
                        null,
                        evidence);
            }
            return mutationResult(ExternalEnrollmentDecision.DENY, ExternalEnrollmentReason.AMBIGUOUS_POLICY, null, null);
        }
        final ExternalEnrollmentPolicyRecord policy = match.policy();
        if (policy == null) {
            if (mutate) {
                auditAuthenticationDecision(
                        SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_DENIED,
                        SecurityAdministrationStatus.REJECTED,
                        ExternalEnrollmentReason.NO_MATCHING_POLICY,
                        null,
                        null,
                        null,
                        evidence);
            }
            return mutationResult(ExternalEnrollmentDecision.DENY, ExternalEnrollmentReason.NO_MATCHING_POLICY, null, null);
        }
        if (!policy.enabled() || policy.mode() == ExternalEnrollmentPolicyMode.DISABLED) {
            if (mutate) {
                auditAuthenticationDecision(
                        SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_DENIED,
                        SecurityAdministrationStatus.REJECTED,
                        ExternalEnrollmentReason.POLICY_DISABLED,
                        policy,
                        null,
                        null,
                        evidence);
            }
            return mutationResult(ExternalEnrollmentDecision.DENY, ExternalEnrollmentReason.POLICY_DISABLED, policy, null);
        }
        return switch (policy.mode()) {
            case PENDING_APPROVAL -> pending(evidence, snapshot, policy, mutate);
            case AUTO_CREATE_LOW -> autoCreateLow(evidence, snapshot, policy, mutate);
            case AUTO_BIND_EXISTING_LOW -> autoBindExistingLow(evidence, snapshot, policy, mutate);
            case DISABLED -> mutationResult(ExternalEnrollmentDecision.DENY, ExternalEnrollmentReason.POLICY_DISABLED,
                    policy, null);
        };
    }

    private EnrollmentMutationResult pending(
            final ExternalIdentityEvidence evidence,
            final IdentityRepositorySnapshot snapshot,
            final ExternalEnrollmentPolicyRecord policy,
            final boolean mutate) {
        PendingExternalEnrollmentRecord enrollment = pendingRecord(snapshot, policy, evidence);
        final Instant now = clock.instant();
        if (enrollment == null) {
            enrollment = new PendingExternalEnrollmentRecord(
                    "enr-" + UUID.randomUUID(),
                    policy.policyId(),
                    PendingExternalEnrollmentState.PENDING,
                    evidence.providerId(),
                    evidence.evidenceKindId(),
                    evidence.evidenceSchemaId(),
                    externalSubjectHash(evidence),
                    ExternalIdentityBindingService.evidenceFingerprint(evidence.toSummary()),
                    evidence.claimsDigest(),
                    policy.claimNames(),
                    now.toString(),
                    now.toString(),
                    now.plus(policy.pendingTtlMinutes(), ChronoUnit.MINUTES).toString(),
                    1,
                    null,
                    null,
                    null);
        } else {
            enrollment = enrollment.withSeen(now.toString());
        }
        if (mutate) {
            repository.updatePendingExternalEnrollment(enrollment);
            auditAuthenticationDecision(
                    enrollment.attemptCount() == 1
                            ? SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_PENDING_CREATED
                            : SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_PENDING_UPDATED,
                    SecurityAdministrationStatus.SUCCESS,
                    ExternalEnrollmentReason.SUCCESS,
                    policy,
                    enrollment.enrollmentId(),
                    null,
                    evidence);
        }
        return mutationResult(ExternalEnrollmentDecision.PENDING, ExternalEnrollmentReason.SUCCESS, policy, null);
    }

    private EnrollmentMutationResult autoCreateLow(
            final ExternalIdentityEvidence evidence,
            final IdentityRepositorySnapshot snapshot,
            final ExternalEnrollmentPolicyRecord policy,
            final boolean mutate) {
        final String subjectId = "sub-" + UUID.randomUUID();
        final IdentitySubjectRecord subject = lowSubject(policy, subjectId);
        final ExternalIdentityMappingRecord mapping = mappingFromEvidence(
                policy,
                evidence,
                subjectId,
                AUTO_ACTOR,
                clock.instant());
        if (mutate) {
            repository.store(snapshot.withSubjectMappingAndPending(subject, mapping, null));
            auditAuthenticationDecision(
                    SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_AUTO_CREATED_LOW,
                    SecurityAdministrationStatus.SUCCESS,
                    ExternalEnrollmentReason.SUCCESS,
                    policy,
                    null,
                    subjectId,
                    evidence);
        }
        return mutationResult(
                ExternalEnrollmentDecision.AUTO_CREATE_LOW,
                ExternalEnrollmentReason.SUCCESS,
                policy,
                subjectId);
    }

    private EnrollmentMutationResult autoBindExistingLow(
            final ExternalIdentityEvidence evidence,
            final IdentityRepositorySnapshot snapshot,
            final ExternalEnrollmentPolicyRecord policy,
            final boolean mutate) {
        final IdentitySubjectRecord subject;
        try {
            subject = requireLowSubject(snapshot, policy, policy.targetSubjectId());
        } catch (final IdentityRepositoryFormatException | IllegalArgumentException exception) {
            if (policy.fallbackToPending()) {
                return pending(evidence, snapshot, policy, mutate);
            }
            if (mutate) {
                auditAuthenticationDecision(
                        SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_DENIED,
                        SecurityAdministrationStatus.REJECTED,
                        ExternalEnrollmentReason.SUBJECT_UNAVAILABLE,
                        policy,
                        null,
                        null,
                        evidence);
            }
            return mutationResult(
                    ExternalEnrollmentDecision.DENY,
                    ExternalEnrollmentReason.SUBJECT_UNAVAILABLE,
                    policy,
                    null);
        }
        final ExternalIdentityMappingRecord mapping = mappingFromEvidence(
                policy,
                evidence,
                subject.subjectId(),
                AUTO_ACTOR,
                clock.instant());
        if (mutate) {
            repository.store(snapshot.withExternalMapping(mapping));
            auditAuthenticationDecision(
                    SecurityAdministrationOperation.EXTERNAL_ENROLLMENT_AUTO_BOUND_LOW,
                    SecurityAdministrationStatus.SUCCESS,
                    ExternalEnrollmentReason.SUCCESS,
                    policy,
                    null,
                    subject.subjectId(),
                    evidence);
        }
        return mutationResult(
                ExternalEnrollmentDecision.AUTO_BIND_EXISTING_LOW,
                ExternalEnrollmentReason.SUCCESS,
                policy,
                subject.subjectId());
    }

    private PolicyMatchResult matchingPolicy(
            final IdentityRepositorySnapshot snapshot,
            final ExternalIdentityEvidence evidence) {
        ExternalEnrollmentPolicyRecord matched = null;
        int count = 0;
        for (final ExternalEnrollmentPolicyRecord policy : snapshot.externalEnrollmentPolicies()) {
            if (matches(policy, evidence)) {
                matched = policy;
                count++;
            }
        }
        if (count > 1) {
            return new PolicyMatchResult(null, true);
        }
        return new PolicyMatchResult(matched, false);
    }

    private static boolean matches(final ExternalEnrollmentPolicyRecord policy, final ExternalIdentityEvidence evidence) {
        if (!policy.enabled()) {
            return false;
        }
        if (!policy.providerId().equals(evidence.providerId())
                || !policy.evidenceKindId().equals(evidence.evidenceKindId())
                || !policy.evidenceSchemaId().equals(evidence.evidenceSchemaId())) {
            return false;
        }
        if (!optionalEquals(policy.issuer(), evidence.issuer())
                || !optionalEquals(policy.audience(), evidence.audience())
                || !optionalEquals(policy.verificationComponentId(), evidence.verificationComponentId())
                || !optionalEquals(policy.trustAnchorFingerprintSummary(), evidence.trustAnchorFingerprintSummary())
                || !optionalEquals(policy.certificateFingerprintSummary(), evidence.certificateFingerprintSummary())) {
            return false;
        }
        return policy.matchMode() == ExternalEnrollmentMatchMode.ANY
                || policy.externalSubjectHash().equals(externalSubjectHash(evidence));
    }

    private static boolean optionalEquals(final String expected, final String actual) {
        return expected == null || expected.equals(actual);
    }

    private static IdentitySubjectRecord lowSubject(
            final ExternalEnrollmentPolicyRecord policy,
            final String subjectId) {
        return new IdentitySubjectRecord(
                subjectId,
                true,
                "External Low Subject",
                "Externally provisioned low/default subject",
                policy.defaultSecurityDomainId(),
                policy.defaultClearanceLabel(),
                policy.defaultClearanceRank(),
                policy.defaultCompartments(),
                policy.defaultIntegrityLabel(),
                policy.defaultIntegrityRank(),
                policy.defaultRoleIds(),
                policy.defaultGroupIds(),
                List.of(),
                null,
                Map.of(
                        "external-provisioning", "low",
                        "external-verification", "unverified"));
    }

    private static IdentitySubjectRecord requireLowSubject(
            final IdentityRepositorySnapshot snapshot,
            final ExternalEnrollmentPolicyRecord policy,
            final String subjectId) {
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        if (subject == null || !subject.enabled()
                || !policy.defaultSecurityDomainId().equals(subject.securityDomainId())
                || !ExternalEnrollmentPolicyRecord.LOW_CLEARANCE_LABEL.equals(subject.maxClearanceLabel())
                || subject.maxClearanceRank() != ExternalEnrollmentPolicyRecord.LOW_CLEARANCE_RANK
                || !ExternalEnrollmentPolicyRecord.LOW_INTEGRITY_LABEL.equals(subject.integrityLabel())
                || subject.integrityRank() != ExternalEnrollmentPolicyRecord.LOW_INTEGRITY_RANK
                || !subject.compartments().isEmpty()
                || !subject.roleIds().isEmpty()
                || !subject.groupIds().isEmpty()) {
            throw new IdentityRepositoryFormatException("Target subject is not eligible for low external binding.");
        }
        return subject;
    }

    private void auditAuthenticationDecision(
            final SecurityAdministrationOperation operation,
            final SecurityAdministrationStatus status,
            final ExternalEnrollmentReason reason,
            final ExternalEnrollmentPolicyRecord policy,
            final String enrollmentId,
            final String subjectId,
            final ExternalIdentityEvidence evidence) {
        final LinkedHashMap<String, String> payload = new LinkedHashMap<>();
        payload.put("decision", reason.name());
        payload.put("providerId", evidence.providerId());
        payload.put("evidenceKindId", evidence.evidenceKindId());
        payload.put("evidenceSchemaId", evidence.evidenceSchemaId());
        payload.put("externalSubjectHash", externalSubjectHash(evidence));
        if (policy != null) {
            payload.put("policyId", policy.policyId());
            payload.put("mode", policy.mode().name());
            payload.put("defaultClearanceLabel", policy.defaultClearanceLabel());
            payload.put("defaultClearanceRank", Integer.toString(policy.defaultClearanceRank()));
            payload.put("defaultIntegrityLabel", policy.defaultIntegrityLabel());
            payload.put("defaultIntegrityRank", Integer.toString(policy.defaultIntegrityRank()));
            payload.put("defaultCompartmentCount", Integer.toString(policy.defaultCompartments().size()));
            payload.put("defaultRoleCount", Integer.toString(policy.defaultRoleIds().size()));
            payload.put("defaultGroupCount", Integer.toString(policy.defaultGroupIds().size()));
        }
        if (enrollmentId != null) {
            payload.put("enrollmentId", enrollmentId);
        }
        if (subjectId != null) {
            payload.put("subjectId", subjectId);
        }
        final String targetKind;
        final String targetId;
        if (enrollmentId != null) {
            targetKind = "externalEnrollment";
            targetId = enrollmentId;
        } else if (subjectId != null) {
            targetKind = "subject";
            targetId = subjectId;
        } else if (policy != null) {
            targetKind = "externalEnrollmentPolicy";
            targetId = policy.policyId();
        } else {
            targetKind = "externalEnrollment";
            targetId = AUDIT_TARGET_HIDDEN;
        }
        final SecurityAdministrationReason securityReason = status == SecurityAdministrationStatus.SUCCESS
                ? SecurityAdministrationReason.SUCCESS
                : SecurityAdministrationReason.EXTERNAL_EVIDENCE_REJECTED;
        auditSink.record(new SecurityAdministrationAuditEvent(
                clock.instant(),
                operation,
                AUTO_ACTOR,
                targetKind,
                targetId,
                status,
                securityReason,
                payload));
    }

    private static ExternalIdentityMappingRecord mappingFromEvidence(
            final ExternalEnrollmentPolicyRecord policy,
            final ExternalIdentityEvidence evidence,
            final String subjectId,
            final String actor,
            final Instant now) {
        final String externalSubjectHash = externalSubjectHash(evidence);
        final BindingEvidenceSummary summary = new BindingEvidenceSummary(
                evidence.evidenceKindId(),
                evidence.evidenceSchemaId(),
                evidence.providerId(),
                evidence.issuer(),
                evidence.audience(),
                externalSubjectHash,
                evidence.proofFingerprint(),
                evidence.verificationComponentId(),
                evidence.observedAt(),
                evidence.expiresAt(),
                evidence.challengeOrNonceStatus(),
                evidence.trustAnchorFingerprintSummary(),
                evidence.certificateFingerprintSummary(),
                evidence.claimsDigest());
        return new ExternalIdentityMappingRecord(
                "mapping-" + UUID.randomUUID(),
                evidence.providerId(),
                externalSubjectHash,
                subjectId,
                true,
                policy.mode().name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'),
                summary,
                ExternalIdentityBindingService.evidenceFingerprint(summary),
                now.toString(),
                actor,
                evidence.expiresAt(),
                new BindingAuthorizationSummary(
                        BindingAuthorizationKind.ADMIN_APPROVED,
                        actor,
                        sha256("egothor-external-enrollment-binding-v1\n" + policy.policyFingerprint())));
    }

    private static ExternalIdentityMappingRecord mappingFromEnrollment(
            final ExternalEnrollmentPolicyRecord policy,
            final PendingExternalEnrollmentRecord enrollment,
            final String subjectId,
            final String actor,
            final Instant now) {
        final BindingEvidenceSummary summary = new BindingEvidenceSummary(
                enrollment.evidenceKindId(),
                enrollment.evidenceSchemaId(),
                enrollment.providerId(),
                null,
                null,
                enrollment.externalSubjectHash(),
                enrollment.evidenceFingerprint(),
                "pending-approval",
                enrollment.createdAt(),
                null,
                "PENDING_APPROVAL_APPROVED",
                null,
                null,
                enrollment.claimsDigest());
        return new ExternalIdentityMappingRecord(
                "mapping-" + UUID.randomUUID(),
                enrollment.providerId(),
                enrollment.externalSubjectHash(),
                subjectId,
                true,
                "pending-approval",
                summary,
                enrollment.evidenceFingerprint(),
                now.toString(),
                actor,
                null,
                new BindingAuthorizationSummary(
                        BindingAuthorizationKind.ADMIN_APPROVED,
                        actor,
                        sha256("egothor-external-enrollment-approval-v1\n" + policy.policyFingerprint()
                                + '\n' + enrollment.enrollmentId())));
    }

    private static PendingExternalEnrollmentRecord pendingRecord(
            final IdentityRepositorySnapshot snapshot,
            final ExternalEnrollmentPolicyRecord policy,
            final ExternalIdentityEvidence evidence) {
        final String subjectHash = externalSubjectHash(evidence);
        for (final PendingExternalEnrollmentRecord record : snapshot.pendingExternalEnrollments()) {
            if (record.state() == PendingExternalEnrollmentState.PENDING
                    && record.policyId().equals(policy.policyId())
                    && record.providerId().equals(evidence.providerId())
                    && record.evidenceKindId().equals(evidence.evidenceKindId())
                    && record.externalSubjectHash().equals(subjectHash)) {
                return record;
            }
        }
        return null;
    }

    private static ExternalEnrollmentPolicyRecord policy(
            final IdentityRepositorySnapshot snapshot,
            final String policyId) {
        for (final ExternalEnrollmentPolicyRecord policy : snapshot.externalEnrollmentPolicies()) {
            if (policy.policyId().equals(policyId)) {
                return policy;
            }
        }
        return null;
    }

    private static ExternalEnrollmentPolicyRecord requirePolicy(
            final IdentityRepositorySnapshot snapshot,
            final String policyId) {
        final ExternalEnrollmentPolicyRecord policy = policy(snapshot, policyId);
        if (policy == null) {
            throw new IdentityRepositoryFormatException("External enrollment policy does not exist.");
        }
        return policy;
    }

    private static PendingExternalEnrollmentRecord requirePending(
            final IdentityRepositorySnapshot snapshot,
            final String enrollmentId) {
        final String id = IdentityValidation.validateMachineId(enrollmentId, "enrollmentId");
        for (final PendingExternalEnrollmentRecord record : snapshot.pendingExternalEnrollments()) {
            if (record.enrollmentId().equals(id) && record.state() == PendingExternalEnrollmentState.PENDING) {
                return record;
            }
        }
        throw new IdentityRepositoryFormatException("Pending external enrollment is unavailable.");
    }

    private static EnrollmentMutationResult mutationResult(
            final ExternalEnrollmentDecision decision,
            final ExternalEnrollmentReason reason,
            final ExternalEnrollmentPolicyRecord policy,
            final String subjectId) {
        final ExternalEnrollmentSimulationSummary summary = new ExternalEnrollmentSimulationSummary(
                decision,
                reason,
                policy == null ? null : policy.policyId(),
                subjectId == null && policy != null ? policy.targetSubjectId() : subjectId,
                policy == null ? null : policy.defaultClearanceLabel(),
                policy == null ? 0 : policy.defaultClearanceRank(),
                policy == null ? null : policy.defaultIntegrityLabel(),
                policy == null ? 0 : policy.defaultIntegrityRank(),
                policy == null ? List.of() : policy.defaultCompartments(),
                policy == null ? List.of() : policy.defaultGroupIds(),
                policy == null ? List.of() : policy.defaultRoleIds());
        return new EnrollmentMutationResult(decision, reason, subjectId, summary);
    }

    private static String policyFingerprint(
            final ExternalEnrollmentPolicyAdministrationRequest request,
            final String createdAt,
            final String updatedAt,
            final String createdBy,
            final String updatedBy) {
        final String canonical = POLICY_FINGERPRINT_DOMAIN + '\n'
                + request.policyId() + '\n'
                + request.enabled() + '\n'
                + request.mode().name() + '\n'
                + request.providerId() + '\n'
                + request.providerKindId() + '\n'
                + request.evidenceKindId() + '\n'
                + request.evidenceSchemaId() + '\n'
                + request.matchMode().name() + '\n'
                + nullSafe(request.externalSubjectHash()) + '\n'
                + request.defaultClearanceLabel() + '\n'
                + request.defaultClearanceRank() + '\n'
                + request.defaultIntegrityLabel() + '\n'
                + request.defaultIntegrityRank() + '\n'
                + request.defaultRoleIds() + '\n'
                + request.defaultGroupIds() + '\n'
                + createdAt + '\n'
                + updatedAt + '\n'
                + createdBy + '\n'
                + updatedBy;
        return sha256(canonical);
    }

    static String externalSubjectHash(final ExternalIdentityEvidence evidence) {
        return sha256(SUBJECT_HASH_DOMAIN + '\n'
                + evidence.providerId() + '\n'
                + evidence.evidenceKindId() + '\n'
                + evidence.stableExternalSubjectId());
    }

    static String sha256(final String canonical) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return "sha256:" + HexFormat.of().formatHex(
                    digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 message digest is unavailable.", exception);
        }
    }

    private static String nullSafe(final String value) {
        return value == null ? "" : value;
    }

    private record EnrollmentMutationResult(
            ExternalEnrollmentDecision decision,
            ExternalEnrollmentReason reason,
            String subjectId,
            ExternalEnrollmentSimulationSummary summary) {
    }

    private record PolicyMatchResult(
            ExternalEnrollmentPolicyRecord policy,
            boolean ambiguous) {
    }
}
