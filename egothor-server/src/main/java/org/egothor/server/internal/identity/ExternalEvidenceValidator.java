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

import java.time.Instant;
import org.egothor.server.configuration.EgothorServerRuntimeMode;

/**
 * Validates normalized external evidence against provider policy.
 */
final class ExternalEvidenceValidator {

    ExternalEvidenceValidationResult validate(
            final ExternalProviderDescriptorRecord provider,
            final ExternalIdentityEvidence evidence,
            final AuthenticationRuntimeContext context) {
        if (provider == null || !provider.enabled()) {
            return ExternalEvidenceValidationResult.invalid(
                    AuthenticationFailureReason.PROVIDER_DISABLED,
                    "EXTERNAL_PROVIDER_DISABLED");
        }
        if (context.runtimeMode() == EgothorServerRuntimeMode.PRODUCTION
                && (provider.developmentOnly() || !provider.productionEligible())) {
            return ExternalEvidenceValidationResult.invalid(
                    AuthenticationFailureReason.PROVIDER_UNSUPPORTED,
                    "EXTERNAL_PROVIDER_NOT_PRODUCTION_ELIGIBLE");
        }
        if (!provider.evidenceSchemaId().equals(evidence.evidenceSchemaId())) {
            return ExternalEvidenceValidationResult.invalid(
                    AuthenticationFailureReason.EVIDENCE_INVALID,
                    "EXTERNAL_SCHEMA_MISMATCH");
        }
        if (!provider.supportedEvidenceTypes().contains(evidence.evidenceKindId())) {
            return ExternalEvidenceValidationResult.invalid(
                    AuthenticationFailureReason.PROVIDER_UNSUPPORTED,
                    "EXTERNAL_EVIDENCE_UNSUPPORTED");
        }
        final Instant now = Instant.now(context.clock());
        if (evidence.expiresAt() != null && !now.isBefore(Instant.parse(evidence.expiresAt()))) {
            return ExternalEvidenceValidationResult.invalid(
                    AuthenticationFailureReason.EVIDENCE_EXPIRED,
                    "EXTERNAL_EVIDENCE_EXPIRED");
        }
        final ExternalEvidenceValidationResult issuerResult = matchPolicy(
                provider,
                "required-issuer",
                evidence.issuer(),
                "EXTERNAL_ISSUER_MISMATCH");
        if (!issuerResult.valid()) {
            return issuerResult;
        }
        final ExternalEvidenceValidationResult audienceResult = matchPolicy(
                provider,
                "required-audience",
                evidence.audience(),
                "EXTERNAL_AUDIENCE_MISMATCH");
        if (!audienceResult.valid()) {
            return audienceResult;
        }
        final ExternalEvidenceValidationResult componentResult = matchPolicy(
                provider,
                "required-verification-component-id",
                evidence.verificationComponentId(),
                "EXTERNAL_COMPONENT_MISMATCH");
        if (!componentResult.valid()) {
            return componentResult;
        }
        final ExternalEvidenceValidationResult trustAnchorResult = matchPolicy(
                provider,
                "required-trust-anchor-fingerprint-summary",
                evidence.trustAnchorFingerprintSummary(),
                "EXTERNAL_TRUST_ANCHOR_MISMATCH");
        if (!trustAnchorResult.valid()) {
            return trustAnchorResult;
        }
        final ExternalEvidenceValidationResult certificateResult = matchPolicy(
                provider,
                "required-certificate-fingerprint-summary",
                evidence.certificateFingerprintSummary(),
                "EXTERNAL_CERTIFICATE_MISMATCH");
        if (!certificateResult.valid()) {
            return certificateResult;
        }
        return ExternalEvidenceValidationResult.success();
    }

    private static ExternalEvidenceValidationResult matchPolicy(
            final ExternalProviderDescriptorRecord provider,
            final String key,
            final String actual,
            final String diagnosticCode) {
        final String expected = provider.policyAttributes().get(key);
        if (expected != null && !expected.equals(actual)) {
            return ExternalEvidenceValidationResult.invalid(
                    AuthenticationFailureReason.EVIDENCE_INVALID,
                    diagnosticCode);
        }
        return ExternalEvidenceValidationResult.success();
    }
}
