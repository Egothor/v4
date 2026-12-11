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

import java.time.Duration;
import java.util.Objects;

/**
 * Safe readiness report for document-server public verification material.
 *
 * <p>The report intentionally contains only bounded public metadata. It never contains raw
 * descriptor JSON, local filesystem paths, raw tokens, bearer headers, cookies, private key
 * material, seed bytes, credentials, stack traces, or Kappa storage internals.</p>
 *
 * @param state readiness lifecycle state
 * @param reason safe reason code
 * @param sourceKind configured source kind
 * @param attemptCount number of material-read attempts
 * @param nextRetryDelay advisory bounded retry delay
 * @param keyId safe key identifier when material is ready, otherwise empty
 * @param algorithm safe JWS algorithm when material is ready, otherwise empty
 * @param issuer configured or descriptor issuer
 * @param audience configured or descriptor audience
 * @param publicKeyFingerprint safe public-key fingerprint when material is ready, otherwise empty
 */
public record DocumentServerVerificationReadinessReport(
        DocumentServerVerificationReadinessState state,
        DocumentServerVerificationReadinessReason reason,
        DocumentServerVerificationMaterialSourceKind sourceKind,
        int attemptCount,
        Duration nextRetryDelay,
        String keyId,
        String algorithm,
        String issuer,
        String audience,
        String publicKeyFingerprint) {

    /**
     * Creates a safe readiness report.
     */
    public DocumentServerVerificationReadinessReport {
        state = Objects.requireNonNull(state, "state");
        reason = Objects.requireNonNull(reason, "reason");
        sourceKind = Objects.requireNonNull(sourceKind, "sourceKind");
        if (attemptCount < 0) {
            throw new IllegalArgumentException("attemptCount must be non-negative.");
        }
        nextRetryDelay = Objects.requireNonNull(nextRetryDelay, "nextRetryDelay");
        if (nextRetryDelay.isNegative()) {
            throw new IllegalArgumentException("nextRetryDelay must not be negative.");
        }
        keyId = safeValue(keyId);
        algorithm = safeValue(algorithm);
        issuer = safeValue(issuer);
        audience = safeValue(audience);
        publicKeyFingerprint = safeValue(publicKeyFingerprint);
    }

    /**
     * Reports whether material is ready for offline verification.
     *
     * @return {@code true} when state is {@link DocumentServerVerificationReadinessState#READY}
     */
    public boolean ready() {
        return state == DocumentServerVerificationReadinessState.READY;
    }

    @Override
    public String toString() {
        return "DocumentServerVerificationReadinessReport[state=" + state
                + ",reason=" + reason
                + ",sourceKind=" + sourceKind
                + ",attemptCount=" + attemptCount
                + ",keyId=" + keyId
                + ",algorithm=" + algorithm
                + ",issuer=" + issuer
                + ",audience=" + audience
                + ",publicKeyFingerprint=" + publicKeyFingerprint + ']';
    }

    private static String safeValue(final String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        if (value.length() > 256) {
            return "invalid";
        }
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (Character.isISOControl(character)) {
                return "invalid";
            }
        }
        return value;
    }
}
