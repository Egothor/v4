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

package org.egothor.kernel.resident.internal.posting;

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.resident.internal.persistence.ResidentSparsePendingDeleteLiveDocs;

/**
 * Operation-scoped dense local document remapping for posting-evidence merge and compaction.
 *
 * <p>The remapping is built from one source barrel liveDocs view. It is not retained by the
 * tanker, is not a global routing structure, and maps only source-local ids to target-local ids
 * for one merge operation.</p>
 */
final class ResidentLocalDocIdRemapping {

    static final int DELETED = -1;

    private final int maxDoc;
    private final int liveCount;
    private final boolean allLive;
    private final int[] oldToNew;
    private final int[] sparseDeletedLocalDocIds;

    /**
     * Creates a remapping from source local document ids to target dense local ids for one merge.
     *
     * @param maxDoc source maximum local-document cardinality
     * @param liveCount number of live documents represented in {@code oldToNew}
     * @param allLive whether all source documents are live and can skip allocation
     * @param oldToNew source-to-target dense-id map, required when not all-live
     * @param sparseDeletedLocalDocIds sorted deleted id list for all-live base sparse overlays
     */
    private ResidentLocalDocIdRemapping(
            final int maxDoc,
            final int liveCount,
            final boolean allLive,
            final int[] oldToNew,
            final int[] sparseDeletedLocalDocIds) {
        this.maxDoc = maxDoc;
        this.liveCount = liveCount;
        this.allLive = allLive;
        this.oldToNew = oldToNew;
        this.sparseDeletedLocalDocIds = sparseDeletedLocalDocIds;
    }

    static ResidentLocalDocIdRemapping build(final LiveDocsView liveDocs) {
        Objects.requireNonNull(liveDocs, "liveDocs");
        final int maxDoc = liveDocs.maxDoc();
        final int liveCount = liveDocs.liveCount();
        if (maxDoc < 0) {
            throw new IllegalArgumentException("liveDocs maxDoc must be non-negative: " + maxDoc);
        }
        if (liveCount < 0 || liveCount > maxDoc) {
            throw new IllegalArgumentException("liveDocs liveCount is outside the local document range.");
        }
        if (liveCount == maxDoc) {
            for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
                if (!liveDocs.isLive(localDocId)) {
                    throw new IllegalArgumentException("liveDocs liveCount does not match observed live documents.");
                }
            }
            return new ResidentLocalDocIdRemapping(maxDoc, liveCount, true, new int[0], new int[0]);
        }
        if (liveCount == 0) {
            return new ResidentLocalDocIdRemapping(maxDoc, liveCount, false, new int[0], new int[0]);
        }
        if (liveDocs instanceof ResidentSparsePendingDeleteLiveDocs sparsePendingDeleteLiveDocs
                && sparsePendingDeleteLiveDocs.baseLiveDocs().liveCount() == maxDoc) {
            final int[] deletedLocalDocIds = sparsePendingDeleteLiveDocs.pendingDeletedLocalDocIdsCopy();
            if (Math.subtractExact(maxDoc, deletedLocalDocIds.length) != liveCount) {
                throw new IllegalArgumentException("Sparse pending liveDocs count is inconsistent.");
            }
            return new ResidentLocalDocIdRemapping(maxDoc, liveCount, false, new int[0], deletedLocalDocIds);
        }
        final int[] oldToNew = new int[maxDoc];
        Arrays.fill(oldToNew, DELETED);
        int nextLocalDocId = 0;
        for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
            if (liveDocs.isLive(localDocId)) {
                oldToNew[localDocId] = nextLocalDocId;
                nextLocalDocId++;
            }
        }
        if (nextLocalDocId != liveCount) {
            throw new IllegalArgumentException("liveDocs liveCount does not match observed live documents.");
        }
        return new ResidentLocalDocIdRemapping(maxDoc, liveCount, false, oldToNew, new int[0]);
    }

    int maxDoc() {
        return this.maxDoc;
    }

    int liveCount() {
        return this.liveCount;
    }

    boolean allDeleted() {
        return this.liveCount == 0;
    }

    boolean sparseDeletedListBacked() {
        return this.sparseDeletedLocalDocIds.length > 0;
    }

    boolean denseMappingBacked() {
        return this.oldToNew.length > 0;
    }

    int mappedLocalDocId(final int sourceLocalDocId) {
        checkLocalDocId(sourceLocalDocId);
        if (this.allLive) {
            return sourceLocalDocId;
        }
        if (this.liveCount == 0) {
            return DELETED;
        }
        if (this.sparseDeletedLocalDocIds.length > 0) {
            final int foundIndex = Arrays.binarySearch(this.sparseDeletedLocalDocIds, sourceLocalDocId);
            if (foundIndex >= 0) {
                return DELETED;
            }
            return sourceLocalDocId - (-foundIndex - 1);
        }
        return this.oldToNew[sourceLocalDocId];
    }

    int targetLocalDocId(final int sourceLocalDocId, final int targetBaseLocalDocId) {
        final int mappedLocalDocId = mappedLocalDocId(sourceLocalDocId);
        if (mappedLocalDocId == DELETED) {
            return DELETED;
        }
        return Math.addExact(targetBaseLocalDocId, mappedLocalDocId);
    }

    private void checkLocalDocId(final int localDocId) {
        if (localDocId < 0 || localDocId >= this.maxDoc) {
            throw new IllegalArgumentException("localDocId is outside the remap source range: " + localDocId);
        }
    }
}
