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
 * Internal publication input for a newly planned persistent resident barrel.
 *
 * <p>This type is public only for use by the root resident facade package in this module. It is
 * located in a non-exported package and is not a downstream API.</p>
 *
 * @param barrelId barrel identifier assigned by the resident mutation planner
 * @param barrelGeneration barrel generation, equal to the barrel id for the current resident v0
 *        publication model
 * @param postingIndex immutable encoded posting index to write as a new {@code .gdbb}
 * @param liveDocs generation-owned liveDocs view for the new manifest generation
 * @param buildMandatoryLocalLexicon whether publication must materialize a committed mandatory
 *        local lexicon and reference it from the manifest
 */
public record ResidentPersistentFacadeNewBarrelPublicationEntry(
        long barrelId,
        long barrelGeneration,
        ResidentEncodedPostingIndex postingIndex,
        LiveDocsView liveDocs,
        boolean buildMandatoryLocalLexicon) {

    /**
     * Creates a publication entry without a mandatory local lexicon requirement.
     *
     * @param barrelId barrel identifier assigned by the resident mutation planner
     * @param barrelGeneration barrel generation, equal to the barrel id for the current resident v0
     *        publication model
     * @param postingIndex immutable encoded posting index to write as a new {@code .gdbb}
     * @param liveDocs generation-owned liveDocs view for the new manifest generation
     */
    public ResidentPersistentFacadeNewBarrelPublicationEntry(
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final LiveDocsView liveDocs) {
        this(barrelId, barrelGeneration, postingIndex, liveDocs, false);
    }

    /**
     * Creates a validated new-barrel publication entry.
     *
     * @throws NullPointerException if {@code postingIndex} or {@code liveDocs} is {@code null}
     * @throws IllegalArgumentException if identifiers or liveDocs metadata are inconsistent
     */
    public ResidentPersistentFacadeNewBarrelPublicationEntry {
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
        postingIndex = Objects.requireNonNull(postingIndex, "postingIndex");
        liveDocs = Objects.requireNonNull(liveDocs, "liveDocs");
        if (postingIndex.maxDoc() != liveDocs.maxDoc()) {
            throw new IllegalArgumentException("postingIndex maxDoc must match liveDocs maxDoc.");
        }
    }
}
