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

package org.egothor.server.internal.http;

import java.util.Locale;
import java.util.Objects;

final class HttpTransportValidation {

    private HttpTransportValidation() {
    }

    static String safeIdentifier(final String value, final String name, final int maxLength) {
        Objects.requireNonNull(value, name);
        if (value.isBlank() || value.length() > maxLength) {
            throw new IllegalArgumentException(name + " is outside the accepted transport bounds.");
        }
        for (int index = 0; index < value.length(); index++) {
            final char ch = value.charAt(index);
            if (!((ch >= 'A' && ch <= 'Z')
                    || (ch >= 'a' && ch <= 'z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '-'
                    || ch == '_'
                    || ch == '.')) {
                throw new IllegalArgumentException(name + " contains an unsafe character.");
            }
        }
        return value;
    }

    static String safeToken(final String value, final String name, final int maxLength) {
        final String token = safeIdentifier(value, name, maxLength).toUpperCase(Locale.ROOT);
        for (int index = 0; index < token.length(); index++) {
            final char ch = token.charAt(index);
            if (!((ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '_')) {
                throw new IllegalArgumentException(name + " must be an uppercase diagnostic token.");
            }
        }
        return token;
    }

    static String safeMessage(final String value, final String name, final int maxLength) {
        Objects.requireNonNull(value, name);
        if (value.isBlank() || value.length() > maxLength) {
            throw new IllegalArgumentException(name + " is outside the accepted transport bounds.");
        }
        for (int index = 0; index < value.length(); index++) {
            final char ch = value.charAt(index);
            if (ch < 0x20 || ch == '"' || ch == '\\') {
                throw new IllegalArgumentException(name + " contains an unsafe character.");
            }
        }
        return value;
    }

    static String sanitizeCorrelationId(final String candidate) {
        if (candidate == null || candidate.isBlank() || candidate.length() > 128) {
            return "none";
        }
        try {
            return safeIdentifier(candidate.trim(), "correlationId", 128);
        } catch (final IllegalArgumentException exception) {
            return "replaced";
        }
    }
}
