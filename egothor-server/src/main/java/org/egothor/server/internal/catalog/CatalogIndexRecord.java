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

import java.util.List;
import java.util.Objects;

/**
 * Immutable catalog record for one product-layer index.
 *
 * @param indexId stable machine identifier
 * @param displayName bounded human-readable name
 * @param relativeStoragePath server-root-relative storage path
 * @param ownerSubjectId exactly one opaque owner subject identifier
 * @param state catalog index state
 * @param offlineReason offline reason, required only when {@code state} is {@code OFFLINE}
 * @param configFingerprint current index-local configuration fingerprint
 * @param security security metadata descriptor
 * @param termHashDerivation term hash derivation reference
 * @param profileRefs audit, redaction, and leakage profile references
 * @param pipelineRefs deterministic pipeline references
 * @param incarnationId immutable physical identity for this index creation
 */
public record CatalogIndexRecord(
        String indexId,
        String displayName,
        String relativeStoragePath,
        String ownerSubjectId,
        CatalogIndexState state,
        CatalogOfflineReason offlineReason,
        String configFingerprint,
        CatalogSecurityDescriptor security,
        CatalogTermHashDerivationRef termHashDerivation,
        CatalogProfileRefs profileRefs,
        List<String> pipelineRefs,
        String incarnationId) {

    /**
     * Creates a record with a deterministic provisional incarnation marker for existing builders.
     * {@link ServerCatalog#withIndex(CatalogIndexRecord)} replaces that marker with a fresh
     * incarnation when inserting a physical index and retains the active incarnation when
     * replacing its configuration. The marker is not a durable physical identity.
     *
     * @param indexId stable machine identifier
     * @param displayName bounded human-readable name
     * @param relativeStoragePath server-root-relative storage path
     * @param ownerSubjectId owner subject identifier
     * @param state catalog state
     * @param offlineReason optional offline reason
     * @param configFingerprint index-local configuration fingerprint
     * @param security security descriptor
     * @param termHashDerivation term-hash derivation reference
     * @param profileRefs profile references
     * @param pipelineRefs pipeline references
     */
    public CatalogIndexRecord(
            final String indexId,
            final String displayName,
            final String relativeStoragePath,
            final String ownerSubjectId,
            final CatalogIndexState state,
            final CatalogOfflineReason offlineReason,
            final String configFingerprint,
            final CatalogSecurityDescriptor security,
            final CatalogTermHashDerivationRef termHashDerivation,
            final CatalogProfileRefs profileRefs,
            final List<String> pipelineRefs) {
        this(indexId, displayName, relativeStoragePath, ownerSubjectId, state, offlineReason,
                configFingerprint, security, termHashDerivation, profileRefs, pipelineRefs,
                "inc-default-" + indexId);
    }

    /**
     * Creates a catalog index record with an unspecified index-local configuration fingerprint.
     *
     * <p>This constructor is retained for older internal tests and helper paths that do not yet
     * publish T10 index-local configuration. New T10 lifecycle code should use the canonical
     * constructor and provide the current configuration fingerprint explicitly.</p>
     *
     * @param indexId stable machine identifier
     * @param displayName bounded human-readable name
     * @param relativeStoragePath server-root-relative storage path
     * @param ownerSubjectId exactly one opaque owner subject identifier
     * @param state catalog index state
     * @param offlineReason offline reason, required only when {@code state} is {@code OFFLINE}
     * @param security security metadata descriptor
     * @param termHashDerivation term hash derivation reference
     * @param profileRefs audit, redaction, and leakage profile references
     * @param pipelineRefs deterministic pipeline references
     */
    public CatalogIndexRecord(
            final String indexId,
            final String displayName,
            final String relativeStoragePath,
            final String ownerSubjectId,
            final CatalogIndexState state,
            final CatalogOfflineReason offlineReason,
            final CatalogSecurityDescriptor security,
            final CatalogTermHashDerivationRef termHashDerivation,
            final CatalogProfileRefs profileRefs,
            final List<String> pipelineRefs) {
        this(
                indexId,
                displayName,
                relativeStoragePath,
                ownerSubjectId,
                state,
                offlineReason,
                "sha256:" + "0".repeat(64),
                security,
                termHashDerivation,
                profileRefs,
                pipelineRefs);
    }

    /**
     * Creates a validated catalog index record.
     */
    public CatalogIndexRecord {
        indexId = CatalogValidation.validateMachineId(indexId, "indexId");
        displayName = CatalogValidation.validateDisplayName(displayName, "displayName");
        relativeStoragePath = CatalogValidation.validateRelativeStoragePath(relativeStoragePath, null);
        ownerSubjectId = CatalogValidation.validateReference(ownerSubjectId, "ownerSubjectId");
        Objects.requireNonNull(state, "state");
        if (state == CatalogIndexState.OFFLINE && offlineReason == null) {
            throw new ServerCatalogFormatException("offlineReason is required when state is OFFLINE.");
        }
        if (state != CatalogIndexState.OFFLINE && offlineReason != null) {
            throw new ServerCatalogFormatException("offlineReason must be absent unless state is OFFLINE.");
        }
        configFingerprint = CatalogValidation.validateReference(configFingerprint, "configFingerprint");
        Objects.requireNonNull(security, "security");
        Objects.requireNonNull(termHashDerivation, "termHashDerivation");
        Objects.requireNonNull(profileRefs, "profileRefs");
        pipelineRefs = CatalogValidation.validateSortedReferenceSet(pipelineRefs, "pipelineRefs", true);
        incarnationId = CatalogValidation.validateReference(incarnationId, "incarnationId");
    }

    static CatalogIndexRecord closedDefault(
            final String indexId,
            final String displayName,
            final String ownerSubjectId,
            final CatalogSecurityDescriptor security,
            final CatalogTermHashDerivationRef termHashDerivation,
            final CatalogProfileRefs profileRefs,
            final List<String> pipelineRefs) {
        return new CatalogIndexRecord(
                indexId,
                displayName,
                "indexes/" + CatalogValidation.validateMachineId(indexId, "indexId"),
                ownerSubjectId,
                CatalogIndexState.CLOSED,
                null,
                "sha256:" + "0".repeat(64),
                security,
                termHashDerivation,
                profileRefs,
                pipelineRefs);
    }

    CatalogIndexRecord withIncarnationId(final String retainedIncarnationId) {
        return new CatalogIndexRecord(
                indexId, displayName, relativeStoragePath, ownerSubjectId, state, offlineReason,
                configFingerprint, security, termHashDerivation, profileRefs, pipelineRefs,
                retainedIncarnationId);
    }
}
