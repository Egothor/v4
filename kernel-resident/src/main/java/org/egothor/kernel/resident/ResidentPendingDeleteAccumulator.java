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

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentResourceBounds;
import org.egothor.kernel.resident.internal.persistence.ResidentSparsePendingDeleteLiveDocs;

final class ResidentPendingDeleteAccumulator {

    private static final int[] EMPTY_DELETED_LOCAL_DOC_IDS = new int[0];

    private final LiveDocsView baseLiveDocs;
    private final ResidentPersistentResourceBounds bounds;
    private final boolean sparseEnabled;
    private int[] sparseDeletedLocalDocIds = EMPTY_DELETED_LOCAL_DOC_IDS;
    private int sparseCount;
    private ResidentBitSetLiveDocs.MutableCopy mutableLiveDocs;

    ResidentPendingDeleteAccumulator(
            final LiveDocsView baseLiveDocs,
            final ResidentPersistentResourceBounds bounds,
            final boolean sparseEnabled) {
        this.baseLiveDocs = Objects.requireNonNull(baseLiveDocs, "baseLiveDocs");
        this.bounds = bounds;
        this.sparseEnabled = sparseEnabled;
    }

    boolean delete(final int localDocId) {
        if (this.mutableLiveDocs != null) {
            return this.mutableLiveDocs.delete(localDocId);
        }
        if (!this.baseLiveDocs.isLive(localDocId)) {
            return false;
        }
        if (this.sparseCount > 0 && containsSparse(localDocId)) {
            return false;
        }
        if (!this.sparseEnabled || !sparseCountAllowed(this.sparseCount + 1)) {
            materializeMutableBitset();
            return this.mutableLiveDocs.delete(localDocId);
        }
        return insertSparse(localDocId);
    }

    boolean changed() {
        return this.mutableLiveDocs != null || this.sparseCount > 0;
    }

    int deletedDocumentCount() {
        if (this.mutableLiveDocs != null) {
            return Math.subtractExact(this.baseLiveDocs.liveCount(), this.mutableLiveDocs.liveCount());
        }
        return this.sparseCount;
    }

    LiveDocsView freeze() {
        if (this.mutableLiveDocs != null) {
            return this.mutableLiveDocs.freeze();
        }
        if (this.sparseCount == 0) {
            return this.baseLiveDocs;
        }
        if (this.bounds == null) {
            materializeMutableBitset();
            return this.mutableLiveDocs.freeze();
        }
        return ResidentSparsePendingDeleteLiveDocs.create(
                this.baseLiveDocs,
                this.sparseDeletedLocalDocIds,
                this.sparseCount,
                this.bounds);
    }

    ResidentPendingDeleteStorageKind storageKind() {
        if (this.mutableLiveDocs != null) {
            return ResidentPendingDeleteStorageKind.DENSE_LIVE_BITSET;
        }
        if (this.sparseCount > 0) {
            return ResidentPendingDeleteStorageKind.SPARSE_DELETED_LIST;
        }
        return ResidentPendingDeleteStorageKind.EMPTY;
    }

    int sparseCount() {
        return this.mutableLiveDocs == null ? this.sparseCount : 0;
    }

    private boolean insertSparse(final int localDocId) {
        final int foundIndex = Arrays.binarySearch(
                this.sparseDeletedLocalDocIds,
                0,
                this.sparseCount,
                localDocId);
        if (foundIndex >= 0) {
            return false;
        }
        if (!ensureSparseCapacity(this.sparseCount + 1)) {
            return this.mutableLiveDocs.delete(localDocId);
        }
        final int insertionIndex = -foundIndex - 1;
        final int moved = this.sparseCount - insertionIndex;
        if (moved > 0) {
            System.arraycopy(
                    this.sparseDeletedLocalDocIds,
                    insertionIndex,
                    this.sparseDeletedLocalDocIds,
                    insertionIndex + 1,
                    moved);
        }
        this.sparseDeletedLocalDocIds[insertionIndex] = localDocId;
        this.sparseCount++;
        return true;
    }

    private boolean containsSparse(final int localDocId) {
        return Arrays.binarySearch(
                this.sparseDeletedLocalDocIds,
                0,
                this.sparseCount,
                localDocId) >= 0;
    }

    private boolean ensureSparseCapacity(final int requiredCapacity) {
        if (this.sparseDeletedLocalDocIds.length >= requiredCapacity) {
            return true;
        }
        int newCapacity = Math.max(requiredCapacity, this.sparseDeletedLocalDocIds.length * 2);
        if (!sparseCapacityAllowed(newCapacity)) {
            newCapacity = requiredCapacity;
        }
        if (!sparseCapacityAllowed(newCapacity)) {
            materializeMutableBitset();
            return false;
        }
        this.sparseDeletedLocalDocIds = Arrays.copyOf(this.sparseDeletedLocalDocIds, newCapacity);
        return true;
    }

    private boolean sparseCountAllowed(final int count) {
        return this.bounds != null
                && this.bounds.liveDocsRepresentationPolicy().pack7DeletedListEnabled()
                && this.bounds.liveDocsRepresentationPolicy().allowsDecodedDeletedList(count);
    }

    private boolean sparseCapacityAllowed(final int capacity) {
        if (this.bounds == null) {
            return false;
        }
        final long heapBytes = Math.multiplyExact((long) capacity, (long) Integer.BYTES);
        return capacity <= this.bounds.liveDocsRepresentationPolicy().maxDecodedDeletedListEntries()
                && heapBytes <= this.bounds.liveDocsRepresentationPolicy().maxDecodedDeletedListHeapBytes();
    }

    private void materializeMutableBitset() {
        if (this.bounds != null) {
            this.bounds.validateLiveDocsBitsetPublicationBytes(this.baseLiveDocs.maxDoc());
        }
        this.mutableLiveDocs = ResidentBitSetLiveDocs.mutableCopyOf(this.baseLiveDocs);
        for (int index = 0; index < this.sparseCount; index++) {
            this.mutableLiveDocs.delete(this.sparseDeletedLocalDocIds[index]);
        }
        this.sparseDeletedLocalDocIds = EMPTY_DELETED_LOCAL_DOC_IDS;
        this.sparseCount = 0;
    }

    enum ResidentPendingDeleteStorageKind {
        EMPTY,
        SPARSE_DELETED_LIST,
        DENSE_LIVE_BITSET
    }
}
