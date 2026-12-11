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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.resident.ResidentLiveDocsRepresentationPolicy;
import org.junit.jupiter.api.Test;

final class ResidentSparsePendingDeleteLiveDocsTest {

    private static final int MILLION_DOCUMENTS = 1_000_000;

    @Test
    void perfP09SkipsDistantDeletedIds() {
        for (final int count : new int[] {64, 1024, 16384}) {
            final int[] deleted = new int[count];
            final int[] pending = new int[count];
            java.util.Arrays.setAll(deleted, index -> 4 * index + 1);
            java.util.Arrays.setAll(pending, index -> 4 * index + 2);
            final int maxDoc = 4 * count + 1;
            final LiveDocsView base = ResidentPersistentLiveDocs.deletedDocIdList(maxDoc, deleted);
            final LiveDocsView overlay = ResidentSparsePendingDeleteLiveDocs.create(base, pending, count,
                    ResidentPersistentResourceBounds.defaults());
            for (final LiveDocsView view : new LiveDocsView[] {base, overlay}) {
                for (final int first : new int[] {0, 2 * count + 1, 2 * count + 2, maxDoc - 1}) {
                    final java.util.function.IntPredicate cursor = ResidentAscendingLiveDocs.open(view);
                    assertEquals(view.isLive(first), cursor.test(first));
                    assertEquals(view.isLive(first), cursor.test(first));
                }
                final java.util.function.IntPredicate dense = ResidentAscendingLiveDocs.open(view);
                for (int id = 0; id < maxDoc; id++) {
                    assertEquals(view.isLive(id), dense.test(id));
                }
            }
        }
    }

    @Test
    void reviewF0019ForwardCursorsComposeSparseBaseAndOverlayAndPreserveSnapshots() {
        final LiveDocsView old = ResidentPersistentLiveDocs.deletedDocIdList(256, new int[] {0, 64, 255});
        final LiveDocsView current = ResidentSparsePendingDeleteLiveDocs.create(old, new int[] {1, 63, 128}, 3,
                ResidentPersistentResourceBounds.defaults());
        final java.util.function.IntPredicate oldCursor = ResidentAscendingLiveDocs.open(old);
        final java.util.function.IntPredicate currentCursor = ResidentAscendingLiveDocs.open(current);
        for (int i = 0; i < old.maxDoc(); i++) {
            assertEquals(old.isLive(i), oldCursor.test(i));
            assertEquals(current.isLive(i), currentCursor.test(i));
            assertEquals(current.isLive(i), currentCursor.test(i));
        }
    }

    @Test
    void allLiveBasePublishesSparseDeletedListWithoutBitsetLimit() {
        final ResidentPersistentResourceBounds bounds =
                bounds(1_024L, ResidentLiveDocsRepresentationPolicy.defaults());
        final ResidentSparsePendingDeleteLiveDocs overlay = ResidentSparsePendingDeleteLiveDocs.create(
                allLive(MILLION_DOCUMENTS),
                new int[] {17, 900_001},
                2,
                bounds);

        final ResidentPersistentLiveDocs published =
                ResidentPersistentLiveDocs.fromLiveDocs(overlay, bounds, MILLION_DOCUMENTS);

        assertEquals(ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7,
                published.representation());
        assertEquals(MILLION_DOCUMENTS - 2, published.liveCount());
        assertFalse(published.isLive(17));
        assertFalse(published.isLive(900_001));
        assertTrue(published.isLive(18));
    }

    @Test
    void baseDeletedListCombinesWithPendingDeletesWithoutDenseBitset() {
        final ResidentPersistentResourceBounds bounds =
                bounds(1_024L, ResidentLiveDocsRepresentationPolicy.defaults());
        final ResidentPersistentLiveDocs base =
                ResidentPersistentLiveDocs.deletedDocIdList(MILLION_DOCUMENTS, new int[] {3, 5});
        final ResidentSparsePendingDeleteLiveDocs overlay = ResidentSparsePendingDeleteLiveDocs.create(
                base,
                new int[] {7, 11},
                2,
                bounds);

        final ResidentPersistentLiveDocs published =
                ResidentPersistentLiveDocs.fromLiveDocs(overlay, bounds, MILLION_DOCUMENTS);

        assertEquals(ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7,
                published.representation());
        assertEquals(MILLION_DOCUMENTS - 4, published.liveCount());
        assertFalse(published.isLive(3));
        assertFalse(published.isLive(5));
        assertFalse(published.isLive(7));
        assertFalse(published.isLive(11));
        assertTrue(published.isLive(12));
    }

    @Test
    void publicationPolicyRejectsRequiredDenseBitsetBeforeConversionAllocation() {
        final ResidentSparsePendingDeleteLiveDocs overlay = ResidentSparsePendingDeleteLiveDocs.create(
                allLive(MILLION_DOCUMENTS),
                new int[] {23},
                1,
                bounds(256L * 1024L, ResidentLiveDocsRepresentationPolicy.defaults()));
        final ResidentPersistentResourceBounds denseRejectedBounds =
                bounds(1_024L, ResidentLiveDocsRepresentationPolicy.bitsetOnly());

        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentLiveDocs.fromLiveDocs(
                        overlay,
                        denseRejectedBounds,
                        MILLION_DOCUMENTS));
    }

    @Test
    void baseDeletedListScratchOverflowTakesDensePathWithPreflightFailure() {
        final ResidentLiveDocsRepresentationPolicy scratchLimitedPolicy = new ResidentLiveDocsRepresentationPolicy(
                true,
                4,
                4L * Integer.BYTES,
                1L,
                100);
        final ResidentPersistentResourceBounds bounds = bounds(1_024L, scratchLimitedPolicy);
        final ResidentPersistentLiveDocs base =
                ResidentPersistentLiveDocs.deletedDocIdList(MILLION_DOCUMENTS, new int[] {3, 5});
        final ResidentSparsePendingDeleteLiveDocs overlay = ResidentSparsePendingDeleteLiveDocs.create(
                base,
                new int[] {7, 11},
                2,
                bounds(256L * 1024L, ResidentLiveDocsRepresentationPolicy.defaults()));

        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentLiveDocs.fromLiveDocs(
                        overlay,
                        bounds,
                        MILLION_DOCUMENTS));
    }

    @Test
    void denseFallbackValidatesPersistentFileLengthBeforeCopyingBaseWords() {
        final ResidentLiveDocsRepresentationPolicy scratchLimitedPolicy = new ResidentLiveDocsRepresentationPolicy(
                true,
                4,
                4L * Integer.BYTES,
                1L,
                100);
        final ResidentPersistentResourceBounds bounds = bounds(8L, scratchLimitedPolicy);
        final ResidentPersistentLiveDocs base =
                ResidentPersistentLiveDocs.deletedDocIdList(64, new int[] {3, 5});
        final ResidentSparsePendingDeleteLiveDocs overlay = ResidentSparsePendingDeleteLiveDocs.create(
                base,
                new int[] {7, 11},
                2,
                bounds(1_024L, ResidentLiveDocsRepresentationPolicy.defaults()));

        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentLiveDocs.fromLiveDocs(
                        overlay,
                        bounds,
                        64));
    }

    @Test
    void genericBitsetConversionValidatesPersistentFileLengthBeforeAllocation() {
        final ResidentPersistentResourceBounds bounds =
                bounds(8L, ResidentLiveDocsRepresentationPolicy.bitsetOnly());

        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentLiveDocs.fromLiveDocs(
                        oneDeleted(64, 17),
                        bounds,
                        64));
    }

    @Test
    void denseLocalDocIdRemapRuntimeBytesAreValidatedBeforeAllocation() {
        final ResidentPersistentResourceBounds bounds =
                bounds(1_024L, ResidentLiveDocsRepresentationPolicy.defaults());

        assertThrows(CorruptBarrelException.class,
                () -> bounds.validateLocalDocIdRemapRuntimeBytes(MILLION_DOCUMENTS));
    }

    @Test
    void mergedDeletedListValidatesPersistentFileLengthBeforeMergeAllocation() {
        final ResidentLiveDocsRepresentationPolicy pack7Policy = new ResidentLiveDocsRepresentationPolicy(
                true,
                4,
                4L * Integer.BYTES,
                1_024L,
                100);
        final ResidentPersistentResourceBounds bounds = bounds(8L, pack7Policy);
        final ResidentPersistentLiveDocs base =
                ResidentPersistentLiveDocs.deletedDocIdList(64, new int[] {3, 5});
        final ResidentSparsePendingDeleteLiveDocs overlay = ResidentSparsePendingDeleteLiveDocs.create(
                base,
                new int[] {7, 11},
                2,
                bounds(1_024L, ResidentLiveDocsRepresentationPolicy.defaults()));

        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentLiveDocs.fromLiveDocs(
                        overlay,
                        bounds,
                        64));
    }

    private static ResidentPersistentResourceBounds bounds(
            final long liveDocsBytes,
            final ResidentLiveDocsRepresentationPolicy liveDocsRepresentationPolicy) {
        return new ResidentPersistentResourceBounds(
                16,
                1024,
                1024,
                1024,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                liveDocsBytes,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                32,
                liveDocsRepresentationPolicy);
    }

    private static LiveDocsView allLive(final int maxDoc) {
        return new LiveDocsView() {
            @Override
            public boolean isLive(final int localDocId) {
                if (localDocId < 0 || localDocId >= maxDoc) {
                    throw new IllegalArgumentException("localDocId is outside the live-doc range.");
                }
                return true;
            }

            @Override
            public int maxDoc() {
                return maxDoc;
            }

            @Override
            public int liveCount() {
                return maxDoc;
            }
        };
    }

    private static LiveDocsView oneDeleted(final int maxDoc, final int deletedLocalDocId) {
        return new LiveDocsView() {
            @Override
            public boolean isLive(final int localDocId) {
                if (localDocId < 0 || localDocId >= maxDoc) {
                    throw new IllegalArgumentException("localDocId is outside the live-doc range.");
                }
                return localDocId != deletedLocalDocId;
            }

            @Override
            public int maxDoc() {
                return maxDoc;
            }

            @Override
            public int liveCount() {
                return maxDoc - 1;
            }
        };
    }
}
