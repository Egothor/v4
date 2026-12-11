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

import java.util.Objects;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;

/**
 * Internal facade publication input for an already encoded resident barrel.
 *
 * <p>The record is used by controlled fixture and bridge code that must publish a pre-shaped
 * barrel while still using the normal persistent staging, optional sidecar construction, manifest
 * publication, and reopen validation machinery. It is not exported from the module as a supported
 * public API.</p>
 *
 * @param barrelId barrel identifier
 * @param barrelGeneration barrel generation
 * @param postingIndex immutable encoded posting index to stage and publish
 * @param liveDocs generation-owned liveDocs view to publish for the barrel
 * @param buildDocumentKeyIndex whether publication should materialize a derived document-key
 *        lookup accelerator when the barrel contains document keys
 * @param buildMandatoryLocalLexicon whether publication should materialize a mandatory local
 *        lexicon and reference it from the manifest
 */
public record ResidentPersistentFacadeEncodedPublicationEntry(
        long barrelId,
        long barrelGeneration,
        ResidentEncodedPostingIndex postingIndex,
        LiveDocsView liveDocs,
        boolean buildDocumentKeyIndex,
        boolean buildMandatoryLocalLexicon) {

    /**
     * Creates a validated encoded publication entry.
     *
     * @throws NullPointerException if {@code postingIndex} or {@code liveDocs} is {@code null}
     * @throws IllegalArgumentException if identifiers are negative or liveDocs do not match the
     *         encoded barrel document count
     */
    public ResidentPersistentFacadeEncodedPublicationEntry {
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
        postingIndex = Objects.requireNonNull(postingIndex, "postingIndex");
        liveDocs = Objects.requireNonNull(liveDocs, "liveDocs");
        if (liveDocs.maxDoc() != postingIndex.maxDoc()) {
            throw new IllegalArgumentException("liveDocs maxDoc must match postingIndex maxDoc.");
        }
    }
}
