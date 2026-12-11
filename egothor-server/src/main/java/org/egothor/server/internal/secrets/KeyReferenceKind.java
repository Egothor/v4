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

package org.egothor.server.internal.secrets;

import java.util.Locale;

/**
 * Internal key-reference provider kinds recognized by the Theta server layer.
 */
public enum KeyReferenceKind {

    /**
     * Secret material is read from a process environment variable.
     */
    ENVIRONMENT("env"),

    /**
     * Secret material is read from a plain local file.
     */
    LOCAL_FILE("file"),

    /**
     * Secret material is supplied by deterministic test-only in-memory configuration.
     */
    TEST_IN_MEMORY("memory"),

    /**
     * The reference is deliberately unavailable for tests and offline-state behavior.
     */
    UNAVAILABLE("unavailable"),

    /**
     * Future external KMS reference. T5 does not integrate a KMS SDK.
     */
    KMS("kms"),

    /**
     * ZeroEcho provider-owned keyring reference.
     */
    ZEROECHO("zeroecho");

    private final String scheme;

    KeyReferenceKind(final String scheme) {
        this.scheme = scheme;
    }

    /**
     * Returns the URI-like scheme used in catalog key references.
     *
     * @return lower-case reference scheme
     */
    public String scheme() {
        return scheme;
    }

    /**
     * Resolves a key-reference scheme to a recognized provider kind.
     *
     * @param scheme URI-like scheme before the first colon
     * @return matching provider kind
     * @throws SecretProviderException if the scheme is unsupported
     */
    public static KeyReferenceKind fromScheme(final String scheme) {
        final String normalized = SecretValidation.requireBoundedText(scheme, "key reference scheme", 32)
                .toLowerCase(Locale.ROOT);
        for (final KeyReferenceKind kind : values()) {
            if (kind.scheme.equals(normalized)) {
                return kind;
            }
        }
        throw new SecretProviderException("Key reference provider kind is unsupported.");
    }
}
