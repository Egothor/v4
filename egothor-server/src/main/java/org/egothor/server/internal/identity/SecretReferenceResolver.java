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

package org.egothor.server.internal.identity;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.egothor.server.internal.secrets.KeyReference;

/**
 * Resolves non-secret local key-reference ids to provider references.
 *
 * <p>Each authentication runtime owns one thread-safe lookup seeded from its startup catalog.
 * During issuance it adds only validated API verifier references already present in the
 * bounded server catalog. The administration routes reserve verifier IDs against retirement,
 * and a published ID cannot be rebound in this lookup. Each ID uses one entry regardless
 * of the number of credentials. Resolution performs no catalog I/O.</p>
 */
final class SecretReferenceResolver {

    private final ConcurrentMap<String, KeyReference> references;

    SecretReferenceResolver(final Map<String, KeyReference> references) {
        Objects.requireNonNull(references, "references");
        this.references = new ConcurrentHashMap<>(references);
    }

    /**
     * Makes an issued credential's verifier resolvable before its identity record is published.
     * A concurrent publication of the same provider reference is idempotent.
     *
     * @param keyReferenceId verifier identifier
     * @param reference resolved provider reference supplied by the issuance path
     * @throws IdentityRepositoryFormatException if the reference ID is invalid or already
     *         resolves to a different source
     */
    void publishApiKeyVerifier(final String keyReferenceId, final KeyReference reference) {
        final String id = IdentityValidation.validateApiKeyVerificationSecretRef(keyReferenceId);
        final KeyReference existing = references.putIfAbsent(id, Objects.requireNonNull(reference, "reference"));
        if (existing != null && !existing.source().equals(reference.source())) {
            throw new IdentityRepositoryFormatException("API-key verifier reference conflicts with its published source.");
        }
    }

    KeyReference reference(final String keyReferenceId) {
        final String id = IdentityValidation.validateMachineId(keyReferenceId, "keyReferenceId");
        return references.get(id);
    }

    KeyReference reference(final String keyReferenceId, final String fallbackSource) {
        final KeyReference mapped = reference(keyReferenceId);
        if (mapped != null || fallbackSource == null) {
            return mapped;
        }
        return KeyReference.parse(fallbackSource);
    }
}
