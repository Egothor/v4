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

import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;

/**
 * Immutable policy for loading public document-server verification material.
 *
 * <p>The policy describes only offline verification-material readiness. It is not an identity
 * repository, permission catalog, Kappa storage catalog, or source of durable domain truth. Private
 * signing material, raw bearer tokens, cookies, credentials, and server-side authorization
 * administration data are intentionally outside this contract.</p>
 *
 * @param verificationMaterialPath explicit full-path filename for the descriptor
 * @param sourceKind configured source classification expected in the descriptor
 * @param issuer expected token issuer
 * @param audience expected token audience
 * @param clockSkew bounded validation clock skew
 * @param waitPolicy bounded missing-material wait policy
 * @param requirePolicyFingerprint whether descriptor policy fingerprint must match
 * @param policyFingerprint expected policy fingerprint when required
 * @param requireAuthorityGeneration whether descriptor authority generation must match
 * @param authorityGeneration expected authority generation when required
 * @param requireKeyRealmFingerprint whether descriptor key-realm fingerprint must match
 * @param keyRealmFingerprint expected key-realm fingerprint when required
 */
public record DocumentServerVerificationPolicy(
        Path verificationMaterialPath,
        DocumentServerVerificationMaterialSourceKind sourceKind,
        String issuer,
        String audience,
        Duration clockSkew,
        DocumentServerVerificationWaitPolicy waitPolicy,
        boolean requirePolicyFingerprint,
        String policyFingerprint,
        boolean requireAuthorityGeneration,
        long authorityGeneration,
        boolean requireKeyRealmFingerprint,
        String keyRealmFingerprint) {

    /**
     * Default issuer used by the backend document-server token issuer.
     */
    public static final String DEFAULT_ISSUER = "egothor-server";
    /**
     * Default audience accepted by the document-server runtime.
     */
    public static final String DEFAULT_AUDIENCE = "egothor-document-server";

    private static final int MAX_TOKEN_LENGTH = 256;
    private static final int MAX_FINGERPRINT_LENGTH = 96;

    /**
     * Creates a validated verification-material policy.
     *
     * @throws IllegalArgumentException if a configured value is outside the bounded public
     *         readiness contract
     */
    public DocumentServerVerificationPolicy {
        verificationMaterialPath = Objects.requireNonNull(
                verificationMaterialPath,
                "verificationMaterialPath").normalize();
        if (verificationMaterialPath.toString().isBlank()) {
            throw new IllegalArgumentException("Verification material path is required.");
        }
        if (!verificationMaterialPath.isAbsolute()) {
            throw new IllegalArgumentException("Verification material path must be an absolute filename.");
        }
        sourceKind = Objects.requireNonNull(sourceKind, "sourceKind");
        issuer = requireToken(issuer, "issuer", MAX_TOKEN_LENGTH);
        audience = requireToken(audience, "audience", MAX_TOKEN_LENGTH);
        clockSkew = Objects.requireNonNull(clockSkew, "clockSkew");
        if (clockSkew.isNegative() || clockSkew.compareTo(Duration.ofMinutes(5L)) > 0) {
            throw new IllegalArgumentException("Document-server verification clock skew is invalid.");
        }
        waitPolicy = Objects.requireNonNull(waitPolicy, "waitPolicy");
        policyFingerprint = requireToken(policyFingerprint, "policyFingerprint", MAX_FINGERPRINT_LENGTH);
        if (authorityGeneration < 0L) {
            throw new IllegalArgumentException("authorityGeneration must be non-negative.");
        }
        keyRealmFingerprint = requireToken(keyRealmFingerprint, "keyRealmFingerprint", MAX_FINGERPRINT_LENGTH);
    }

    /**
     * Creates the default file-based policy for server-exported public verification material.
     *
     * @param verificationMaterialPath explicit full-path filename
     * @return default server-exported material policy
     */
    public static DocumentServerVerificationPolicy serverExportedFile(final Path verificationMaterialPath) {
        return new DocumentServerVerificationPolicy(
                verificationMaterialPath,
                DocumentServerVerificationMaterialSourceKind.SERVER_EXPORTED,
                DEFAULT_ISSUER,
                DEFAULT_AUDIENCE,
                Duration.ZERO,
                new DocumentServerVerificationWaitPolicy(true, 8, Duration.ofMillis(100L), Duration.ofSeconds(2L)),
                false,
                zeroFingerprint(),
                false,
                0L,
                false,
                zeroFingerprint());
    }

    /**
     * Returns a bounded non-secret diagnostic summary.
     *
     * @return safe policy summary without the configured path
     */
    public String safeSummary() {
        return "verificationMaterialPathConfigured=true"
                + ", sourceKind=" + sourceKind
                + ", issuer=" + issuer
                + ", audience=" + audience
                + ", waitEnabled=" + waitPolicy.enabled()
                + ", maximumAttempts=" + waitPolicy.maximumAttempts();
    }

    private static String zeroFingerprint() {
        return "sha256:0000000000000000000000000000000000000000000000000000000000000000";
    }

    private static String requireToken(final String value, final String fieldName, final int maxLength) {
        Objects.requireNonNull(value, fieldName);
        final String text = value.trim();
        if (text.isEmpty() || text.length() > maxLength) {
            throw new IllegalArgumentException(fieldName + " is invalid.");
        }
        for (int index = 0; index < text.length(); index++) {
            final char character = text.charAt(index);
            if (Character.isISOControl(character) || Character.isWhitespace(character)) {
                throw new IllegalArgumentException(fieldName + " is invalid.");
            }
        }
        return text;
    }
}
