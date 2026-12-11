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

/**
 * Authenticates normalized external identity evidence through explicit existing mappings.
 */
final class ExternalEvidenceAuthenticationProvider implements AuthenticationProvider {

    private final AuthenticationProviderDescriptor descriptor;
    private final ExternalEvidenceValidator validator;
    private final ExternalEnrollmentService enrollmentService;

    ExternalEvidenceAuthenticationProvider(final String providerId) {
        this(providerId, null);
    }

    ExternalEvidenceAuthenticationProvider(
            final String providerId,
            final ExternalEnrollmentService enrollmentService) {
        final String descriptorFingerprint = AuthenticationProviderDescriptor.fingerprint(
                "external-evidence",
                "org.egothor.server.auth.external-evidence",
                "1",
                "external-evidence-v1",
                true,
                false);
        this.descriptor = new AuthenticationProviderDescriptor(
                providerId,
                "external-evidence",
                "org.egothor.server.auth.external-evidence",
                "1",
                "external-evidence-v1",
                true,
                false,
                descriptorFingerprint,
                descriptorFingerprint);
        this.validator = new ExternalEvidenceValidator();
        this.enrollmentService = enrollmentService;
    }

    @Override
    public AuthenticationProviderDescriptor descriptor() {
        return descriptor;
    }

    @Override
    public AuthenticationMethod method() {
        return AuthenticationMethod.EXTERNAL_EVIDENCE;
    }

    @Override
    public ProviderAuthenticationResult authenticate(
            final AuthenticationRequest request,
            final IdentityRepositorySnapshot snapshot,
            final AuthenticationRuntimeContext context) {
        final ExternalIdentityEvidence evidence = request.externalEvidence();
        if (evidence == null) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.MISSING_CREDENTIAL,
                    "EXTERNAL_EVIDENCE_MISSING");
        }
        if (!request.providerId().equals(evidence.providerId())) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.EVIDENCE_INVALID,
                    "EXTERNAL_PROVIDER_MISMATCH");
        }
        final ExternalProviderDescriptorRecord provider = provider(snapshot, evidence.providerId());
        final ExternalEvidenceValidationResult validation = validator.validate(provider, evidence, context);
        if (!validation.valid()) {
            return ProviderAuthenticationResult.failure(validation.failureReason(), validation.diagnosticCode());
        }
        ExternalIdentityMappingRecord resolved = null;
        int count = 0;
        for (final ExternalIdentityMappingRecord mapping : snapshot.externalMappings()) {
            if (mapping.enabled()
                    && mapping.providerId().equals(evidence.providerId())
                    && mapping.stableExternalSubjectId().equals(evidence.stableExternalSubjectId())
                    && mappingMatchesProviderPolicy(provider, evidence, mapping)) {
                resolved = mapping;
                count++;
            }
        }
        if (count == 0) {
            final String externalSubjectHash = ExternalEnrollmentService.externalSubjectHash(evidence);
            for (final ExternalIdentityMappingRecord mapping : snapshot.externalMappings()) {
                if (mapping.enabled()
                        && mapping.providerId().equals(evidence.providerId())
                        && mapping.stableExternalSubjectId().equals(externalSubjectHash)
                        && mappingMatchesProviderPolicy(provider, evidence, mapping)) {
                    resolved = mapping;
                    count++;
                }
            }
        }
        if (count == 0) {
            if (enrollmentService != null) {
                return enrollmentService.authenticateUnknownEvidence(evidence);
            }
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.NO_BINDING_FOUND,
                    "EXTERNAL_NO_BINDING");
        }
        if (count > 1) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.AMBIGUOUS_BINDING,
                    "EXTERNAL_BINDING_AMBIGUOUS");
        }
        return ProviderAuthenticationResult.success(resolved.subjectId(), null);
    }

    private static boolean mappingMatchesProviderPolicy(
            final ExternalProviderDescriptorRecord provider,
            final ExternalIdentityEvidence evidence,
            final ExternalIdentityMappingRecord mapping) {
        final boolean requireIssuer = Boolean.parseBoolean(provider.policyAttributes().getOrDefault(
                "mapping-requires-issuer",
                "false"));
        final boolean requireAudience = Boolean.parseBoolean(provider.policyAttributes().getOrDefault(
                "mapping-requires-audience",
                "false"));
        if (requireIssuer && !stringEquals(evidence.issuer(), mapping.evidenceSummary().issuer())) {
            return false;
        }
        return !requireAudience || stringEquals(evidence.audience(), mapping.evidenceSummary().audience());
    }

    private static boolean stringEquals(final String left, final String right) {
        if (left == null) {
            return right == null;
        }
        return left.equals(right);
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
}
