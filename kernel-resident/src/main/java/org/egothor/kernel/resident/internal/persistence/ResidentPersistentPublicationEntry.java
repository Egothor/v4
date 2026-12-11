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

package org.egothor.kernel.resident.internal.persistence;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Publication carry record for one barrel/livedocs unit in a commit attempt.
 *
 * @param barrelId barrel identifier
 * @param barrelGeneration barrel generation
 * @param barrelFile source barrel file path
 * @param liveDocs live-doc state for the barrel
 * @param buildDocumentKeyIndex whether publication should materialize a derived document-key
 *        lookup accelerator for a keyed barrel
 * @param positionsFileReference existing committed authoritative positions artifact reference for
 *        a reused barrel, or {@code null} when no existing reference is retained
 * @param mandatoryLocalLexiconReference existing committed mandatory local lexicon reference for a
 *        reused barrel, or {@code null} when no existing reference is retained
 * @param buildMandatoryLocalLexicon whether publication must materialize a committed mandatory
 *        local lexicon and reference it from the manifest
 */
record ResidentPersistentPublicationEntry(
        long barrelId,
        long barrelGeneration,
        Path barrelFile,
        ResidentPersistentLiveDocs liveDocs,
        boolean buildDocumentKeyIndex,
        ResidentPersistentPositionsFileReference positionsFileReference,
        ResidentPersistentSkipDirectoryFileReference[] skipDirectoryFileReferences,
        ResidentPersistentLocalLexiconFileReference mandatoryLocalLexiconReference,
        boolean buildMandatoryLocalLexicon,
        ResidentBarrelStaticAttributes staticAttributes) {

    ResidentPersistentPublicationEntry(
            final long barrelId,
            final long barrelGeneration,
            final Path barrelFile,
            final ResidentPersistentLiveDocs liveDocs) {
        this(barrelId, barrelGeneration, barrelFile, liveDocs, true, null,
                new ResidentPersistentSkipDirectoryFileReference[0], null, false,
                ResidentBarrelStaticAttributes.absent());
    }

    ResidentPersistentPublicationEntry(
            final long barrelId,
            final long barrelGeneration,
            final Path barrelFile,
            final ResidentPersistentLiveDocs liveDocs,
            final boolean buildDocumentKeyIndex) {
        this(barrelId, barrelGeneration, barrelFile, liveDocs, buildDocumentKeyIndex, null,
                new ResidentPersistentSkipDirectoryFileReference[0], null, false,
                ResidentBarrelStaticAttributes.absent());
    }

    ResidentPersistentPublicationEntry(
            final long barrelId,
            final long barrelGeneration,
            final Path barrelFile,
            final ResidentPersistentLiveDocs liveDocs,
            final boolean buildDocumentKeyIndex,
            final ResidentPersistentLocalLexiconFileReference mandatoryLocalLexiconReference,
            final boolean buildMandatoryLocalLexicon) {
        this(
                barrelId,
                barrelGeneration,
                barrelFile,
                liveDocs,
                buildDocumentKeyIndex,
                null,
                new ResidentPersistentSkipDirectoryFileReference[0],
                mandatoryLocalLexiconReference,
                buildMandatoryLocalLexicon,
                ResidentBarrelStaticAttributes.absent());
    }

    ResidentPersistentPublicationEntry(
            final long barrelId,
            final long barrelGeneration,
            final Path barrelFile,
            final ResidentPersistentLiveDocs liveDocs,
            final boolean buildDocumentKeyIndex,
            final boolean buildMandatoryLocalLexicon) {
        this(
                barrelId,
                barrelGeneration,
                barrelFile,
                liveDocs,
                buildDocumentKeyIndex,
                null,
                new ResidentPersistentSkipDirectoryFileReference[0],
                null,
                buildMandatoryLocalLexicon,
                ResidentBarrelStaticAttributes.absent());
    }

    /**
     * Creates a validated publication entry linking a barrel payload path and live-doc snapshot.
     *
     * @param barrelId physical barrel identifier for this commit entry
     * @param barrelGeneration generation of the corresponding barrel payload
     * @param barrelFile filesystem path for the staged barrel file
     * @param liveDocs reconstructed live-doc state for that barrel
     */
    ResidentPersistentPublicationEntry {
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
        Objects.requireNonNull(barrelFile, "barrelFile");
        Objects.requireNonNull(liveDocs, "liveDocs");
        if (mandatoryLocalLexiconReference != null
                && (mandatoryLocalLexiconReference.barrelId() != barrelId
                || mandatoryLocalLexiconReference.barrelGeneration() != barrelGeneration)) {
            throw new IllegalArgumentException(
                    "Mandatory local lexicon reference must match the publication barrel identity.");
        }
        if (positionsFileReference != null
                && (positionsFileReference.barrelId() != barrelId
                || positionsFileReference.barrelGeneration() != barrelGeneration)) {
            throw new IllegalArgumentException(
                    "Positions artifact reference must match the publication barrel identity.");
        }
        skipDirectoryFileReferences = skipDirectoryFileReferences == null
                ? new ResidentPersistentSkipDirectoryFileReference[0]
                : skipDirectoryFileReferences.clone();
        if (staticAttributes == null) {
            staticAttributes = ResidentBarrelStaticAttributes.absent();
        }
        if (mandatoryLocalLexiconReference != null && buildMandatoryLocalLexicon) {
            throw new IllegalArgumentException(
                    "Mandatory local lexicon reference cannot be reused and rebuilt in the same publication entry.");
        }
    }
}
