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

package org.egothor.documentstore.internal.kappa;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Objects;

/**
 * Internal bridge from the exported document-server runtime facade to the package-internal K10c
 * verification-material readiness substrate.
 *
 * <p>The bridge is public only so another package in the same JPMS module can call it. The package
 * remains unexported, and callers outside {@code org.egothor.documentstore} must use the exported
 * facade package. The bridge exposes no private signing material and no Kappa storage structures.</p>
 */
public final class KappaDocumentServerVerificationReadinessBridge {

    private KappaDocumentServerVerificationReadinessBridge() {
        throw new AssertionError("No instances of KappaDocumentServerVerificationReadinessBridge are allowed.");
    }

    /**
     * Creates the internal readiness substrate.
     *
     * @param materialPath explicit verification-material file path
     * @param sourceKind configured source kind token
     * @param issuer expected issuer
     * @param audience expected audience
     * @param clockSkew accepted token clock skew
     * @param waitEnabled whether bounded wait is enabled
     * @param maximumAttempts maximum material-read attempts
     * @param initialDelay initial retry delay
     * @param maximumDelay maximum retry delay
     * @param requirePolicyFingerprint whether policy fingerprint matching is required
     * @param policyFingerprint expected policy fingerprint when required
     * @param requireAuthorityGeneration whether authority generation matching is required
     * @param authorityGeneration expected authority generation when required
     * @param requireKeyRealmFingerprint whether key-realm matching is required
     * @param keyRealmFingerprint expected key-realm fingerprint when required
     * @param clock validation clock
     * @return readiness substrate as an opaque owner
     */
    public static Object createMountedFile(
            final Path materialPath,
            final String sourceKind,
            final String issuer,
            final String audience,
            final Duration clockSkew,
            final boolean waitEnabled,
            final int maximumAttempts,
            final Duration initialDelay,
            final Duration maximumDelay,
            final boolean requirePolicyFingerprint,
            final String policyFingerprint,
            final boolean requireAuthorityGeneration,
            final long authorityGeneration,
            final boolean requireKeyRealmFingerprint,
            final String keyRealmFingerprint,
            final Clock clock) {
        final KappaDocumentServerVerificationReadiness.VerificationMaterialSourceKind internalSourceKind =
                sourceKind(sourceKind);
        final KappaDocumentServerVerificationReadiness.WaitPolicy waitPolicy =
                new KappaDocumentServerVerificationReadiness.WaitPolicy(
                        waitEnabled,
                        maximumAttempts,
                        Objects.requireNonNull(initialDelay, "initialDelay"),
                        Objects.requireNonNull(maximumDelay, "maximumDelay"));
        final KappaDocumentServerVerificationReadiness.VerificationReadinessPolicy policy =
                new KappaDocumentServerVerificationReadiness.VerificationReadinessPolicy(
                        internalSourceKind,
                        issuer,
                        audience,
                        Objects.requireNonNull(clockSkew, "clockSkew"),
                        waitPolicy,
                        requirePolicyFingerprint,
                        policyFingerprint,
                        requireAuthorityGeneration,
                        authorityGeneration,
                        requireKeyRealmFingerprint,
                        keyRealmFingerprint);
        return new KappaDocumentServerVerificationReadiness(
                policy,
                KappaDocumentServerVerificationReadiness.VerificationMaterialSource.mountedFile(materialPath),
                Objects.requireNonNull(clock, "clock"));
    }

    /**
     * Creates the internal readiness substrate from fixed descriptor JSON.
     *
     * @param descriptorJson descriptor JSON
     * @param sourceKind configured source kind token
     * @param issuer expected issuer
     * @param audience expected audience
     * @param clock validation clock
     * @return readiness substrate as an opaque owner
     */
    public static Object createFixed(
            final String descriptorJson,
            final String sourceKind,
            final String issuer,
            final String audience,
            final Clock clock) {
        final KappaDocumentServerVerificationReadiness.VerificationMaterialSourceKind internalSourceKind =
                sourceKind(sourceKind);
        final KappaDocumentServerVerificationReadiness.VerificationReadinessPolicy policy =
                new KappaDocumentServerVerificationReadiness.VerificationReadinessPolicy(
                        internalSourceKind,
                        issuer,
                        audience,
                        Duration.ZERO,
                        KappaDocumentServerVerificationReadiness.WaitPolicy.disabled(),
                        false,
                        "sha256:not-required",
                        false,
                        0L,
                        false,
                        "sha256:not-required");
        return new KappaDocumentServerVerificationReadiness(
                policy,
                KappaDocumentServerVerificationReadiness.VerificationMaterialSource.fixed(descriptorJson),
                Objects.requireNonNull(clock, "clock"));
    }

    /**
     * Probes readiness and returns a safe report view.
     *
     * @param readiness internal readiness substrate
     * @return safe readiness view
     */
    public static ReadinessReportView probe(final Object readiness) {
        return view(owner(readiness).probe());
    }

    /**
     * Returns the current readiness view without forcing a new read attempt.
     *
     * @param readiness internal readiness substrate
     * @return safe readiness view
     */
    public static ReadinessReportView currentReport(final Object readiness) {
        return view(owner(readiness).currentReport());
    }

    /**
     * Stops the internal readiness substrate.
     *
     * @param readiness internal readiness substrate
     */
    public static void stop(final Object readiness) {
        owner(readiness).stop();
    }

    private static ReadinessReportView view(
            final KappaDocumentServerVerificationReadiness.ReadinessReport report) {
        return new ReadinessReportView(
                report.state().name(),
                report.reason().name(),
                report.sourceKind().name(),
                report.attemptCount(),
                report.nextRetryDelay(),
                report.keyId(),
                report.algorithm(),
                report.issuer(),
                report.audience(),
                report.publicKeyFingerprint());
    }

    private static KappaDocumentServerVerificationReadiness.VerificationMaterialSourceKind sourceKind(
            final String sourceKind) {
        if ("EXTERNALLY_MOUNTED".equals(sourceKind)) {
            return KappaDocumentServerVerificationReadiness.VerificationMaterialSourceKind.EXTERNALLY_MOUNTED;
        }
        if ("SERVER_EXPORTED".equals(sourceKind)) {
            return KappaDocumentServerVerificationReadiness.VerificationMaterialSourceKind.SERVER_EXPORTED;
        }
        throw new IllegalArgumentException("Verification material source kind is unsupported.");
    }

    private static KappaDocumentServerVerificationReadiness owner(final Object readiness) {
        if (readiness instanceof KappaDocumentServerVerificationReadiness owner) {
            return owner;
        }
        throw new IllegalArgumentException("Verification readiness owner is unsupported.");
    }

    /**
     * Safe readiness report view used by the exported facade.
     *
     * @param state readiness state
     * @param reason safe reason code
     * @param sourceKind configured source kind
     * @param attemptCount bounded attempt count
     * @param nextRetryDelay bounded next retry delay
     * @param keyId safe key id when ready
     * @param algorithm safe algorithm when ready
     * @param issuer configured issuer
     * @param audience configured audience
     * @param publicKeyFingerprint safe public-key fingerprint when ready
     */
    public record ReadinessReportView(
            String state,
            String reason,
            String sourceKind,
            int attemptCount,
            Duration nextRetryDelay,
            String keyId,
            String algorithm,
            String issuer,
            String audience,
            String publicKeyFingerprint) {

        /**
         * Creates a validated report view.
         */
        public ReadinessReportView {
            state = Objects.requireNonNull(state, "state");
            reason = Objects.requireNonNull(reason, "reason");
            sourceKind = Objects.requireNonNull(sourceKind, "sourceKind");
            nextRetryDelay = Objects.requireNonNull(nextRetryDelay, "nextRetryDelay");
        }
    }
}
