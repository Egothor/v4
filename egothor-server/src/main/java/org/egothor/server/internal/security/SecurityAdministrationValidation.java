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

package org.egothor.server.internal.security;

import java.util.Locale;
import java.util.Objects;

final class SecurityAdministrationValidation {

    private static final int MAX_TOKEN_LENGTH = 128;

    private SecurityAdministrationValidation() {
        throw new AssertionError("No instances of SecurityAdministrationValidation are allowed.");
    }

    static String safeIdentifier(final String value, final String fieldName) {
        final String text = safeText(value, fieldName);
        final String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("secret")
                || lower.contains("password")
                || lower.contains("private key")
                || lower.contains("-----begin")
                || lower.contains("/")
                || lower.contains("\\")
                || lower.contains(":")) {
            throw new IllegalArgumentException(fieldName + " contains unsafe material.");
        }
        return text;
    }

    static String safeToken(final String value, final String fieldName) {
        final String text = safeText(value, fieldName);
        for (int index = 0; index < text.length(); index++) {
            final char character = text.charAt(index);
            final boolean upper = character >= 'A' && character <= 'Z';
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!upper && !lower && !digit && character != '-' && character != '_') {
                throw new IllegalArgumentException(fieldName + " contains an unsupported character.");
            }
        }
        return text;
    }

    private static String safeText(final String value, final String fieldName) {
        Objects.requireNonNull(value, fieldName);
        final String text = value.trim();
        if (text.isEmpty() || text.length() > MAX_TOKEN_LENGTH) {
            throw new IllegalArgumentException(fieldName + " must be a bounded non-blank value.");
        }
        for (int index = 0; index < text.length(); index++) {
            if (Character.isISOControl(text.charAt(index))) {
                throw new IllegalArgumentException(fieldName + " must not contain control characters.");
            }
        }
        return text;
    }
}
