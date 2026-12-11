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

package org.egothor.server.internal.document;

import java.util.Arrays;
import java.util.Objects;

/**
 * User-supplied logical document key bytes for T11 mutations.
 *
 * <p>The key bytes are caller-normalized identity material. This record defensively owns them and
 * never exposes them through {@link #toString()}.</p>
 *
 * @param keyPolicyId key policy identifier
 * @param normalizedKeyBytes canonical normalized key bytes
 */
public record DocumentMutationDocumentKey(String keyPolicyId, byte[] normalizedKeyBytes) {

    /**
     * Creates a validated immutable mutation document key.
     *
     * <p>The normalized key bytes are copied on input and output. The raw key bytes are identity
     * material for the public kernel {@link org.egothor.kernel.api.identity.DocumentKey} only and
     * are redacted from {@link #toString()}, mutation results, diagnostics, and audit payloads.</p>
     *
     * @throws NullPointerException if {@code keyPolicyId} or {@code normalizedKeyBytes} is
     *         {@code null}
     * @throws IllegalArgumentException if {@code keyPolicyId} is blank or too long, or if
     *         {@code normalizedKeyBytes} is empty
     */
    public DocumentMutationDocumentKey {
        keyPolicyId = requireText(keyPolicyId, "keyPolicyId", 128);
        Objects.requireNonNull(normalizedKeyBytes, "normalizedKeyBytes");
        if (normalizedKeyBytes.length == 0) {
            throw new IllegalArgumentException("normalizedKeyBytes must not be empty.");
        }
        normalizedKeyBytes = Arrays.copyOf(normalizedKeyBytes, normalizedKeyBytes.length);
    }

    /**
     * Returns a defensive copy of the normalized key bytes.
     *
     * @return canonical key bytes owned by the caller
     */
    @Override
    public byte[] normalizedKeyBytes() {
        return Arrays.copyOf(normalizedKeyBytes, normalizedKeyBytes.length);
    }

    @Override
    public String toString() {
        return "DocumentMutationDocumentKey[keyPolicyId=" + keyPolicyId
                + ", normalizedKeyByteLength=" + normalizedKeyBytes.length + ']';
    }

    static String requireText(final String value, final String name, final int maxLength) {
        Objects.requireNonNull(value, name);
        final String text = value.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        if (text.length() > maxLength) {
            throw new IllegalArgumentException(name + " exceeds the maximum length.");
        }
        return text;
    }
}
