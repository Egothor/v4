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

import java.util.Objects;

/**
 * Validated URI-like non-secret key-source reference.
 *
 * <p>The full source string is retained for provider routing, but {@link #toString()} and
 * {@link #redactedDisplay()} never reveal the full reference. The source must not contain inline
 * secret material.</p>
 */
public final class KeyReference {

    private static final int MAX_SOURCE_LENGTH = 512;

    private final String source;
    private final KeyReferenceKind kind;
    private final String payload;

    private KeyReference(final String source, final KeyReferenceKind kind, final String payload) {
        this.source = source;
        this.kind = kind;
        this.payload = payload;
    }

    /**
     * Parses and validates a key reference.
     *
     * @param source URI-like reference string
     * @return validated key reference
     * @throws SecretProviderException if the reference is blank, unsafe, or unsupported
     */
    public static KeyReference parse(final String source) {
        final String text = SecretValidation.requireBoundedText(source, "key reference", MAX_SOURCE_LENGTH);
        final int colon = text.indexOf(':');
        if (colon <= 0 || colon == text.length() - 1) {
            throw new SecretProviderException("Key reference must use a non-empty URI-like scheme and payload.");
        }
        final String scheme = text.substring(0, colon);
        SecretValidation.rejectInlineSecretScheme(scheme);
        final KeyReferenceKind kind = KeyReferenceKind.fromScheme(scheme);
        final String payload = SecretValidation.requireBoundedText(
                text.substring(colon + 1),
                "key reference payload",
                MAX_SOURCE_LENGTH);
        return new KeyReference(text, kind, payload);
    }

    /**
     * Returns the provider kind.
     *
     * @return provider kind
     */
    public KeyReferenceKind kind() {
        return kind;
    }

    /**
     * Returns the payload after the scheme. Provider implementations must not log this value.
     *
     * @return provider-specific payload
     */
    String payload() {
        return payload;
    }

    /**
     * Returns the original source for provider resolution. Callers must not expose this value in
     * diagnostics.
     *
     * @return original source string
     */
    public String source() {
        return source;
    }

    /**
     * Returns a safe display string for diagnostics.
     *
     * @return redacted display value
     */
    public String redactedDisplay() {
        return kind.scheme() + ":<redacted>";
    }

    @Override
    public String toString() {
        return redactedDisplay();
    }

    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof KeyReference that)) {
            return false;
        }
        return source.equals(that.source);
    }

    @Override
    public int hashCode() {
        return Objects.hash(source);
    }
}
