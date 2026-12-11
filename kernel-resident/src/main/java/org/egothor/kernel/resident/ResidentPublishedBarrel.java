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

package org.egothor.kernel.resident;

import java.util.Objects;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.manifest.BarrelDescriptor;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyCandidateFilter;

/**
 * Immutable publication record that binds one indexed barrel to a specific live-doc view.
 *
 * <p>Each instance represents the snapshot-visible barrel artifact used for query fan-out and
 * descriptor publication.</p>
 */
final class ResidentPublishedBarrel {

    /**
     * Indexed barrel payload and posting index.
     */
    private final ResidentIndexedBarrel indexedBarrel;
    /**
     * Live-doc view pinned with this barrel publication.
     */
    private final LiveDocsView liveDocs;
    /**
     * Public barrel descriptor snapshot.
     */
    private final BarrelDescriptor descriptor;
    /**
     * Reader wrapper for query execution.
     */
    private final ResidentBarrelReader reader;

    /**
     * Builds a pinned publication record pairing one indexed barrel with a live-doc view.
     *
     * @param indexedBarrel physical/indexed barrel identity and payload
     * @param liveDocs live-doc contract for the publication snapshot
     */
    ResidentPublishedBarrel(final ResidentIndexedBarrel indexedBarrel, final LiveDocsView liveDocs) {
        this.indexedBarrel = Objects.requireNonNull(indexedBarrel, "indexedBarrel");
        this.liveDocs = Objects.requireNonNull(liveDocs, "liveDocs");
        if (this.liveDocs.maxDoc() != this.indexedBarrel.maxDoc()) {
            throw new IllegalArgumentException("liveDocs maxDoc must match resident barrel document count.");
        }
        this.descriptor = this.indexedBarrel.descriptor(this.liveDocs.liveCount());
        this.reader = new ResidentBarrelReader(this.indexedBarrel, this.liveDocs);
    }

    /**
     * Indexed barrel backing this publication.
     *
     * @return indexed barrel
     */
    ResidentIndexedBarrel indexedBarrel() {
        return this.indexedBarrel;
    }

    /**
     * Live-doc state for this barrel publication.
     *
     * @return live-doc view
     */
    LiveDocsView liveDocs() {
        return this.liveDocs;
    }

    /**
     * Barrel descriptor derived from live-doc cardinality and physical id.
     *
     * @return descriptor
     */
    BarrelDescriptor descriptor() {
        return this.descriptor;
    }

    /**
     * Reader view exposing postings and query lookup.
     *
     * @return barrel reader
     */
    ResidentBarrelReader reader() {
        return this.reader;
    }

    void closeOwnedResources() {
        this.indexedBarrel.closeOwnedResources();
    }

    void retainOwnedResources() {
        this.indexedBarrel.retainOwnedResources();
    }

    /**
     * Creates a new publication record reusing the same indexed barrel with alternate live-doc view.
     *
     * @param newLiveDocs replacement live-doc state
     * @return newly wrapped published barrel
     */
    ResidentPublishedBarrel withLiveDocs(final LiveDocsView newLiveDocs) {
        return new ResidentPublishedBarrel(this.indexedBarrel, newLiveDocs);
    }

    ResidentPublishedBarrel withDocumentKeyCandidateFilter(final ResidentDocumentKeyCandidateFilter candidateFilter) {
        return new ResidentPublishedBarrel(
                this.indexedBarrel.withDocumentKeyCandidateFilter(candidateFilter),
                this.liveDocs);
    }

    ResidentPublishedBarrel withRejectedDocumentKeyCandidateFilter() {
        return new ResidentPublishedBarrel(
                this.indexedBarrel.withRejectedDocumentKeyCandidateFilter(),
                this.liveDocs);
    }
}
