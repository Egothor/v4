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

package org.egothor.server.internal.audit;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * Central redaction helper for audit producers.
 */
final class AuditRedactor {

    private static final String REDACTED = "<redacted>";
    private static final String OMITTED = "<omitted>";

    private final AuditRedactionProfile profile;

    AuditRedactor(final AuditRedactionProfile profile) {
        this.profile = profile == null ? AuditRedactionProfile.REGULATED : profile;
    }

    AuditRedactionProfile profile() {
        return profile;
    }

    String safe(final String fieldName, final String value) {
        final String validatedField = AuditValidation.validateReference(fieldName, "fieldName");
        if (value == null || value.isBlank()) {
            return OMITTED;
        }
        if (isAlwaysSensitive(validatedField)) {
            return REDACTED;
        }
        if (isPathField(validatedField)) {
            return "<redacted-path>";
        }
        return AuditValidation.validatePayloadValue(value, validatedField);
    }

    String fingerprint(final String fieldName, final String value) {
        final String validatedField = AuditValidation.validateReference(fieldName, "fieldName");
        if (value == null || value.isBlank()) {
            return OMITTED;
        }
        if (profile == AuditRedactionProfile.REGULATED && isLowEntropySensitive(validatedField)) {
            return REDACTED;
        }
        return "sha256:" + sha256Hex(value);
    }

    private static boolean isAlwaysSensitive(final String fieldName) {
        final String normalized = normalizedFieldName(fieldName);
        return normalized.contains("password")
                || normalized.contains("token")
                || normalized.contains("secret")
                || normalized.contains("apikey")
                || normalized.contains("mfa")
                || normalized.contains("mfacode")
                || normalized.contains("seed")
                || normalized.contains("credential")
                || normalized.contains("assertion")
                || normalized.contains("certificate")
                || normalized.contains("claim")
                || normalized.contains("evidence")
                || normalized.contains("keyref")
                || normalized.contains("keyreference")
                || normalized.contains("hmac")
                || normalized.contains("hmactag")
                || normalized.contains("verifier")
                || normalized.contains("salt")
                || normalized.contains("querytext")
                || normalized.contains("rawquery")
                || normalized.contains("documenttext")
                || normalized.contains("documentpayload")
                || normalized.contains("raw");
    }

    private static boolean isLowEntropySensitive(final String fieldName) {
        final String normalized = normalizedFieldName(fieldName);
        return normalized.contains("query")
                || normalized.contains("document")
                || normalized.contains("token")
                || normalized.contains("credential")
                || normalized.contains("evidence");
    }

    private static boolean isPathField(final String fieldName) {
        final String normalized = normalizedFieldName(fieldName);
        return normalized.contains("path") || normalized.contains("file");
    }

    private static String normalizedFieldName(final String fieldName) {
        final String lower = fieldName.toLowerCase(Locale.ROOT);
        final StringBuilder builder = new StringBuilder(lower.length());
        int index = 0;
        while (index < lower.length()) {
            final int codePoint = lower.codePointAt(index);
            if (Character.isLetterOrDigit(codePoint)) {
                builder.appendCodePoint(codePoint);
            }
            index += Character.charCount(codePoint);
        }
        return builder.toString();
    }

    private static String sha256Hex(final String value) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] hash = digest.digest(AuditValidation.encodeUtf8Strict(value, "audit fingerprint input"));
            return AuditHashes.hex(hash);
        } catch (final NoSuchAlgorithmException exception) {
            throw new AuditException("SHA-256 digest is unavailable.", exception);
        }
    }
}
