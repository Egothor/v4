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

import java.util.Objects;
import org.egothor.server.internal.secrets.KeyAccessModel;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.KeyReferenceScope;
import org.egothor.server.internal.secrets.KeyVerificationMethod;
import org.egothor.server.internal.secrets.KeyVerificationRecord;
import org.egothor.server.internal.secrets.SecretProviderException;

/**
 * Catalog record for a non-secret key reference.
 *
 * @param keyReferenceId stable machine identifier
 * @param source URI-like key reference source
 * @param providerKind provider kind selected by the reference
 * @param scope intended key scope
 * @param verificationMethod verification method
 * @param verificationValue method-specific verification value, or {@code null}
 * @param accessModel key access/rotation model metadata
 * @param ownerSubjectId exactly one owner subject after assignment, or {@code null} while unassigned
 * @param state key lifecycle state
 * @param algorithmId safe algorithm or provider specification id
 * @param createdBySubjectId safe subject id that created or imported the reference
 */
public record CatalogKeyReferenceRecord(
        String keyReferenceId,
        String source,
        KeyReferenceKind providerKind,
        KeyReferenceScope scope,
        KeyVerificationMethod verificationMethod,
        String verificationValue,
        KeyAccessModel accessModel,
        String ownerSubjectId,
        CatalogKeyReferenceState state,
        String algorithmId,
        String createdBySubjectId) {

    /**
     * Creates a legacy active key-reference record without owner metadata.
     *
     * @param keyReferenceId stable machine identifier
     * @param source URI-like key reference source
     * @param providerKind provider kind selected by the reference
     * @param scope intended key scope
     * @param verificationMethod verification method
     * @param verificationValue method-specific verification value, or {@code null}
     * @param accessModel key access/rotation model metadata
     */
    public CatalogKeyReferenceRecord(
            final String keyReferenceId,
            final String source,
            final KeyReferenceKind providerKind,
            final KeyReferenceScope scope,
            final KeyVerificationMethod verificationMethod,
            final String verificationValue,
            final KeyAccessModel accessModel) {
        this(
                keyReferenceId,
                source,
                providerKind,
                scope,
                verificationMethod,
                verificationValue,
                accessModel,
                null,
                CatalogKeyReferenceState.UNASSIGNED,
                "unspecified",
                null);
    }

    /**
     * Creates a validated catalog key-reference record.
     */
    public CatalogKeyReferenceRecord {
        keyReferenceId = CatalogValidation.validateMachineId(keyReferenceId, "keyReferenceId");
        final KeyReference reference = parseCatalogKeyReference(source);
        source = reference.source();
        providerKind = Objects.requireNonNull(providerKind, "providerKind");
        if (providerKind != reference.kind()) {
            throw new ServerCatalogFormatException("keyReference providerKind must match the source scheme.");
        }
        scope = Objects.requireNonNull(scope, "scope");
        verificationMethod = Objects.requireNonNull(verificationMethod, "verificationMethod");
        verificationValue = validateVerificationValue(verificationMethod, verificationValue);
        accessModel = Objects.requireNonNull(accessModel, "accessModel");
        ownerSubjectId = validateOptionalReference(ownerSubjectId, "ownerSubjectId");
        state = Objects.requireNonNull(state, "state");
        algorithmId = CatalogValidation.validateReference(algorithmId, "algorithmId");
        createdBySubjectId = validateOptionalReference(createdBySubjectId, "createdBySubjectId");
        if (state == CatalogKeyReferenceState.ACTIVE && ownerSubjectId == null) {
            throw new ServerCatalogFormatException("Active key reference must have exactly one owner.");
        }
    }

    private static KeyReference parseCatalogKeyReference(final String source) {
        try {
            return KeyReference.parse(source);
        } catch (final SecretProviderException exception) {
            throw new ServerCatalogFormatException("Catalog key reference source is invalid.", exception);
        }
    }

    private static String validateVerificationValue(
            final KeyVerificationMethod method,
            final String value) {
        if (method == KeyVerificationMethod.NONE && value != null) {
            throw new ServerCatalogFormatException("verificationValue must be absent when verificationMethod is NONE.");
        }
        if (method == KeyVerificationMethod.HMAC_CONFIRMATION_TAG && value == null) {
            throw new ServerCatalogFormatException(
                    "verificationValue is required for HMAC_CONFIRMATION_TAG.");
        }
        if (value == null) {
            return null;
        }
        final String validated = CatalogValidation.validateReference(value, "verificationValue");
        if (method == KeyVerificationMethod.HMAC_CONFIRMATION_TAG) {
            try {
                return KeyVerificationRecord.validateHmacConfirmationTag(validated);
            } catch (final SecretProviderException exception) {
                throw new ServerCatalogFormatException("verificationValue is invalid.", exception);
            }
        }
        return validated;
    }

    private static String validateOptionalReference(final String value, final String fieldName) {
        return value == null ? null : CatalogValidation.validateReference(value, fieldName);
    }

    @Override
    public String toString() {
        return "CatalogKeyReferenceRecord[keyReferenceId=" + keyReferenceId
                + ",source=" + providerKind.scheme() + ":<redacted>"
                + ",providerKind=" + providerKind
                + ",scope=" + scope
                + ",verificationMethod=" + verificationMethod
                + ",verificationValue=" + (verificationValue == null ? "absent" : "<redacted>")
                + ",accessModel=" + accessModel
                + ",ownerSubjectId=" + (ownerSubjectId == null ? "unassigned" : ownerSubjectId)
                + ",state=" + state
                + ",algorithmId=" + algorithmId
                + ",createdBySubjectId=" + (createdBySubjectId == null ? "absent" : createdBySubjectId) + "]";
    }
}
