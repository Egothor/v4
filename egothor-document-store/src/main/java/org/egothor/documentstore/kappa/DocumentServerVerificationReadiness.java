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

package org.egothor.documentstore.kappa;

import java.time.Clock;
import java.util.Objects;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerVerificationReadinessBridge;

/**
 * Lifecycle owner for document-server public verification-material readiness.
 *
 * <p>This facade is the supported boundary used by the physical document-server runtime. It wraps
 * the package-internal K10c verifier without exporting Kappa storage internals, parser internals, or
 * token-claim authority as durable storage truth. It accepts only public verification-material
 * descriptor JSON through an explicit configured file path or a fixed descriptor used for
 * deterministic validation and tests.</p>
 *
 * <p>Instances are not a background service. Callers explicitly invoke {@link #probe()} to attempt
 * a read and validation step, inspect {@link #currentReport()} for safe diagnostics, and call
 * {@link #stop()} during runtime shutdown.</p>
 */
public final class DocumentServerVerificationReadiness implements AutoCloseable {

    private final Object delegate;

    private DocumentServerVerificationReadiness(final Object delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    /**
     * Creates readiness backed by the configured verification-material file.
     *
     * @param policy verification-material loading policy
     * @param clock validation clock
     * @return readiness owner
     */
    public static DocumentServerVerificationReadiness mountedFile(
            final DocumentServerVerificationPolicy policy,
            final Clock clock) {
        final DocumentServerVerificationPolicy checkedPolicy = Objects.requireNonNull(policy, "policy");
        return new DocumentServerVerificationReadiness(KappaDocumentServerVerificationReadinessBridge.createMountedFile(
                checkedPolicy.verificationMaterialPath(),
                checkedPolicy.sourceKind().name(),
                checkedPolicy.issuer(),
                checkedPolicy.audience(),
                checkedPolicy.clockSkew(),
                checkedPolicy.waitPolicy().enabled(),
                checkedPolicy.waitPolicy().maximumAttempts(),
                checkedPolicy.waitPolicy().initialDelay(),
                checkedPolicy.waitPolicy().maximumDelay(),
                checkedPolicy.requirePolicyFingerprint(),
                checkedPolicy.policyFingerprint(),
                checkedPolicy.requireAuthorityGeneration(),
                checkedPolicy.authorityGeneration(),
                checkedPolicy.requireKeyRealmFingerprint(),
                checkedPolicy.keyRealmFingerprint(),
                Objects.requireNonNull(clock, "clock")));
    }

    /**
     * Creates readiness backed by a fixed descriptor JSON string.
     *
     * <p>This factory is intended for deterministic validation of descriptor writers and tests. It
     * still applies the same public-material validation rules as file-backed readiness.</p>
     *
     * @param descriptorJson public verification-material descriptor JSON
     * @param sourceKind expected source kind
     * @param issuer expected issuer
     * @param audience expected audience
     * @param clock validation clock
     * @return readiness owner
     */
    public static DocumentServerVerificationReadiness fixedDescriptor(
            final String descriptorJson,
            final DocumentServerVerificationMaterialSourceKind sourceKind,
            final String issuer,
            final String audience,
            final Clock clock) {
        return new DocumentServerVerificationReadiness(KappaDocumentServerVerificationReadinessBridge.createFixed(
                descriptorJson,
                Objects.requireNonNull(sourceKind, "sourceKind").name(),
                issuer,
                audience,
                Objects.requireNonNull(clock, "clock")));
    }

    /**
     * Performs one deterministic material-read and validation attempt.
     *
     * @return safe readiness report
     */
    public DocumentServerVerificationReadinessReport probe() {
        return report(KappaDocumentServerVerificationReadinessBridge.probe(delegate));
    }

    /**
     * Returns the current safe readiness report without forcing another read.
     *
     * @return safe readiness report
     */
    public DocumentServerVerificationReadinessReport currentReport() {
        return report(KappaDocumentServerVerificationReadinessBridge.currentReport(delegate));
    }

    /**
     * Stops readiness and clears loaded verification material.
     */
    public void stop() {
        KappaDocumentServerVerificationReadinessBridge.stop(delegate);
    }

    Object delegate() {
        return delegate;
    }

    @Override
    public void close() {
        stop();
    }

    private static DocumentServerVerificationReadinessReport report(
            final KappaDocumentServerVerificationReadinessBridge.ReadinessReportView view) {
        return new DocumentServerVerificationReadinessReport(
                DocumentServerVerificationReadinessState.valueOf(view.state()),
                DocumentServerVerificationReadinessReason.valueOf(view.reason()),
                DocumentServerVerificationMaterialSourceKind.valueOf(view.sourceKind()),
                view.attemptCount(),
                view.nextRetryDelay(),
                view.keyId(),
                view.algorithm(),
                view.issuer(),
                view.audience(),
                view.publicKeyFingerprint());
    }
}
