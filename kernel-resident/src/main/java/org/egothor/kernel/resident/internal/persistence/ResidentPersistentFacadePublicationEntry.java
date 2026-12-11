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
import org.egothor.kernel.api.live.LiveDocsView;

/**
 * Internal publication input used by the resident facade bridge.
 *
 * <p>The record identifies an already-written immutable barrel file and the generation-owned
 * liveDocs view that should be published for that barrel. It intentionally does not expose
 * persistent manifest records, CURRENT pointer records, or file-format details to public API
 * packages.</p>
 *
 * @param barrelId barrel identifier
 * @param barrelGeneration barrel generation
 * @param barrelFile already-written {@code .gdbb} file in the storage root
 * @param liveDocs generation-owned liveDocs view to publish
 * @param buildMandatoryLocalLexicon whether publication must materialize a committed mandatory
 *        local lexicon and reference it from the manifest
 */
public record ResidentPersistentFacadePublicationEntry(
        long barrelId,
        long barrelGeneration,
        Path barrelFile,
        LiveDocsView liveDocs,
        boolean buildMandatoryLocalLexicon) {

    /**
     * Creates a publication entry without a mandatory local lexicon requirement.
     *
     * @param barrelId barrel identifier
     * @param barrelGeneration barrel generation
     * @param barrelFile already-written {@code .gdbb} file in the storage root
     * @param liveDocs generation-owned liveDocs view to publish
     */
    public ResidentPersistentFacadePublicationEntry(
            final long barrelId,
            final long barrelGeneration,
            final Path barrelFile,
            final LiveDocsView liveDocs) {
        this(barrelId, barrelGeneration, barrelFile, liveDocs, false);
    }

    /**
     * Creates a validated internal facade publication entry.
     *
     * @throws NullPointerException if {@code barrelFile} or {@code liveDocs} is {@code null}
     * @throws IllegalArgumentException if identifiers are negative
     */
    public ResidentPersistentFacadePublicationEntry {
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
        barrelFile = Objects.requireNonNull(barrelFile, "barrelFile");
        liveDocs = Objects.requireNonNull(liveDocs, "liveDocs");
    }
}
