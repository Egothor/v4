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
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/**
 * Explicit internal operations for external identity bindings.
 */
final class ExternalIdentityBindingService {

    private static final String EVIDENCE_FINGERPRINT_DOMAIN = "egothor-external-binding-evidence-summary-v1";

    private final IdentityRepository repository;
    private final AuthenticationRuntimeContext runtimeContext;
    private final ExternalEvidenceValidator validator;

    ExternalIdentityBindingService(
            final IdentityRepository repository,
            final AuthenticationRuntimeContext runtimeContext) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.runtimeContext = Objects.requireNonNull(runtimeContext, "runtimeContext");
        this.validator = new ExternalEvidenceValidator();
    }

    ExternalIdentityMappingRecord createBinding(
            final String subjectId,
            final ExternalIdentityEvidence evidence,
            final IdentityOperationAuthorization authorization) {
        requireAuthorized(authorization, IdentityOperation.CREATE_EXTERNAL_BINDING);
        final IdentityRepositorySnapshot snapshot = repository.load();
        final ExternalProviderDescriptorRecord provider = provider(snapshot, evidence.providerId());
        final ExternalEvidenceValidationResult validation = validator.validate(provider, evidence, runtimeContext);
        if (!validation.valid()) {
            throw new IdentityRepositoryFormatException("External binding evidence is invalid.");
        }
        final String mappingId = "mapping-" + UUID.randomUUID();
        final BindingEvidenceSummary evidenceSummary = evidence.toSummary();
        final ExternalIdentityMappingRecord mapping = new ExternalIdentityMappingRecord(
                mappingId,
                evidence.providerId(),
                evidence.stableExternalSubjectId(),
                subjectId,
                true,
                "explicit",
                evidenceSummary,
                evidenceFingerprint(evidenceSummary),
                Instant.now(runtimeContext.clock()).toString(),
                authorization.authorizedBy(),
                evidence.expiresAt(),
                new BindingAuthorizationSummary(
                        authorization.authorizationKind(),
                        authorization.authorizedBy(),
                        authorization.authorizationFingerprint()));
        repository.createExternalMapping(mapping);
        return mapping;
    }

    void disableBinding(final String mappingId, final IdentityOperationAuthorization authorization) {
        requireAuthorized(authorization, IdentityOperation.DISABLE_EXTERNAL_BINDING);
        repository.disableExternalMapping(mappingId);
    }

    ExternalIdentityMappingRecord updateBinding(
            final String mappingId,
            final String subjectId,
            final ExternalIdentityEvidence evidence,
            final IdentityOperationAuthorization authorization) {
        requireAuthorized(authorization, IdentityOperation.UPDATE_EXTERNAL_BINDING);
        final IdentityRepositorySnapshot snapshot = repository.load();
        final ExternalProviderDescriptorRecord provider = provider(snapshot, evidence.providerId());
        final ExternalEvidenceValidationResult validation = validator.validate(provider, evidence, runtimeContext);
        if (!validation.valid()) {
            throw new IdentityRepositoryFormatException("External binding evidence is invalid.");
        }
        final ExternalIdentityMappingRecord existing = mapping(snapshot, mappingId);
        final BindingEvidenceSummary evidenceSummary = evidence.toSummary();
        final ExternalIdentityMappingRecord mapping = new ExternalIdentityMappingRecord(
                existing.mappingId(),
                evidence.providerId(),
                evidence.stableExternalSubjectId(),
                subjectId,
                existing.enabled(),
                "explicit-update",
                evidenceSummary,
                evidenceFingerprint(evidenceSummary),
                Instant.now(runtimeContext.clock()).toString(),
                authorization.authorizedBy(),
                evidence.expiresAt(),
                new BindingAuthorizationSummary(
                        authorization.authorizationKind(),
                        authorization.authorizedBy(),
                        authorization.authorizationFingerprint()));
        repository.updateExternalMapping(mapping);
        return mapping;
    }

    Clock clock() {
        return runtimeContext.clock();
    }

    private static ExternalProviderDescriptorRecord provider(
            final IdentityRepositorySnapshot snapshot,
            final String providerId) {
        for (final ExternalProviderDescriptorRecord provider : snapshot.externalProviders()) {
            if (provider.providerId().equals(providerId)) {
                return provider;
            }
        }
        return null;
    }

    private static ExternalIdentityMappingRecord mapping(
            final IdentityRepositorySnapshot snapshot,
            final String mappingId) {
        final String id = IdentityValidation.validateMachineId(mappingId, "mappingId");
        for (final ExternalIdentityMappingRecord mapping : snapshot.externalMappings()) {
            if (mapping.mappingId().equals(id)) {
                return mapping;
            }
        }
        throw new IdentityRepositoryFormatException("External mapping does not exist.");
    }

    static String evidenceFingerprint(final BindingEvidenceSummary evidence) {
        Objects.requireNonNull(evidence, "evidence");
        final StringBuilder canonical = new StringBuilder(768);
        canonical.append(EVIDENCE_FINGERPRINT_DOMAIN).append('\n');
        appendCanonicalField(canonical, "evidenceKindId", evidence.evidenceKindId());
        appendCanonicalField(canonical, "evidenceSchemaId", evidence.evidenceSchemaId());
        appendCanonicalField(canonical, "providerId", evidence.providerId());
        appendCanonicalField(canonical, "issuer", evidence.issuer());
        appendCanonicalField(canonical, "audience", evidence.audience());
        appendCanonicalField(canonical, "stableExternalSubjectId", evidence.stableExternalSubjectId());
        appendCanonicalField(canonical, "proofFingerprint", evidence.proofFingerprint());
        appendCanonicalField(canonical, "verificationComponentId", evidence.verificationComponentId());
        appendCanonicalField(canonical, "verificationTime", evidence.verificationTime());
        appendCanonicalField(canonical, "expiresAt", evidence.expiresAt());
        appendCanonicalField(canonical, "challengeOrNonceStatus", evidence.challengeOrNonceStatus());
        appendCanonicalField(canonical, "trustAnchorFingerprintSummary", evidence.trustAnchorFingerprintSummary());
        appendCanonicalField(canonical, "certificateFingerprintSummary", evidence.certificateFingerprintSummary());
        appendCanonicalField(canonical, "claimsDigest", evidence.claimsDigest());
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return "sha256:" + HexFormat.of().formatHex(
                    digest.digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 message digest is unavailable.", exception);
        }
    }

    private static void appendCanonicalField(
            final StringBuilder canonical,
            final String fieldName,
            final String value) {
        canonical.append(fieldName).append('=');
        if (value == null) {
            canonical.append("-1");
        } else {
            canonical.append(value.length()).append(':').append(value);
        }
        canonical.append('\n');
    }

    private static void requireAuthorized(
            final IdentityOperationAuthorization authorization,
            final IdentityOperation expectedOperation) {
        if (authorization == null
                || !authorization.authorized()
                || authorization.operation() != expectedOperation) {
            throw new IdentityRepositoryFormatException("Identity operation is not authorized.");
        }
    }
}
