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

package org.egothor.server.internal.catalog;

/**
 * Technical catalog reference for future protected term hash derivation.
 *
 * @param derivationId stable derivation identifier
 * @param derivationKind technical derivation kind
 * @param derivationVersion non-negative technical derivation version
 * @param keyScope technical key scope
 * @param keyReferenceId non-secret key reference identifier
 * @param fieldSeparated whether field id is selected as a technical input
 */
public record CatalogTermHashDerivationRef(
        String derivationId,
        String derivationKind,
        int derivationVersion,
        String keyScope,
        String keyReferenceId,
        boolean fieldSeparated) {

    /**
     * Creates a validated term-hash derivation reference.
     */
    public CatalogTermHashDerivationRef {
        derivationId = CatalogValidation.validateReference(derivationId, "derivationId");
        derivationKind = CatalogValidation.validateReference(derivationKind, "derivationKind");
        derivationVersion = CatalogValidation.validateNonNegativeInt(
                derivationVersion,
                "derivationVersion");
        keyScope = CatalogValidation.validateReference(keyScope, "keyScope");
        if (keyReferenceId != null) {
            keyReferenceId = CatalogValidation.validateMachineId(keyReferenceId, "keyReferenceId");
        }
        final DerivationKeyPolicy keyPolicy = classify(derivationKind);
        if (keyPolicy == DerivationKeyPolicy.KEY_REQUIRED && keyReferenceId == null) {
            throw new ServerCatalogFormatException(
                    "Key-dependent term hash derivation requires keyReferenceId.");
        }
    }

    boolean keyDependent() {
        return classify(derivationKind) == DerivationKeyPolicy.KEY_REQUIRED;
    }

    private static DerivationKeyPolicy classify(final String derivationKind) {
        return switch (derivationKind) {
            case "DEFAULT_UNKEYED" -> DerivationKeyPolicy.KEY_FORBIDDEN;
            case "HMAC_SHA256_TRUNC128" -> DerivationKeyPolicy.KEY_REQUIRED;
            default -> throw new ServerCatalogFormatException(
                    "Unknown term hash derivation kind is not allowed in catalog version 2.");
        };
    }

    private enum DerivationKeyPolicy {
        KEY_FORBIDDEN,
        KEY_REQUIRED
    }
}
