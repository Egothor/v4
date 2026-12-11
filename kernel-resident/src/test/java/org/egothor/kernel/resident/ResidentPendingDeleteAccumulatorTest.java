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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.resident.ResidentPendingDeleteAccumulator.ResidentPendingDeleteStorageKind;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentResourceBounds;
import org.egothor.kernel.resident.internal.persistence.ResidentSparsePendingDeleteLiveDocs;
import org.junit.jupiter.api.Test;

final class ResidentPendingDeleteAccumulatorTest {

    private static final int MILLION_DOCUMENTS = 1_000_000;

    @Test
    void sparseMillionDocumentDeletesDoNotMaterializeBitset() {
        final ResidentPendingDeleteAccumulator accumulator = new ResidentPendingDeleteAccumulator(
                new ResidentAllLiveDocs(MILLION_DOCUMENTS),
                defaultBounds(),
                true);

        assertTrue(accumulator.delete(7));
        assertTrue(accumulator.delete(900_001));
        final LiveDocsView frozen = accumulator.freeze();

        assertEquals(ResidentPendingDeleteStorageKind.SPARSE_DELETED_LIST, accumulator.storageKind());
        assertInstanceOf(ResidentSparsePendingDeleteLiveDocs.class, frozen);
        assertEquals(MILLION_DOCUMENTS, frozen.maxDoc());
        assertEquals(MILLION_DOCUMENTS - 2, frozen.liveCount());
        assertFalse(frozen.isLive(7));
        assertFalse(frozen.isLive(900_001));
        assertTrue(frozen.isLive(8));
    }

    @Test
    void duplicateSparseCandidatesAreDeduplicatedWithoutDenseBitset() {
        final ResidentPendingDeleteAccumulator accumulator = new ResidentPendingDeleteAccumulator(
                new ResidentAllLiveDocs(MILLION_DOCUMENTS),
                defaultBounds(),
                true);

        assertTrue(accumulator.delete(42));
        assertFalse(accumulator.delete(42));
        assertTrue(accumulator.delete(41));
        assertFalse(accumulator.delete(42));

        assertEquals(ResidentPendingDeleteStorageKind.SPARSE_DELETED_LIST, accumulator.storageKind());
        assertEquals(2, accumulator.deletedDocumentCount());
        assertEquals(2, accumulator.sparseCount());
        final LiveDocsView frozen = accumulator.freeze();
        assertFalse(frozen.isLive(41));
        assertFalse(frozen.isLive(42));
        assertEquals(MILLION_DOCUMENTS - 2, frozen.liveCount());
    }

    @Test
    void duplicateAtSparseLimitDoesNotForceDenseBitset() {
        final ResidentLiveDocsRepresentationPolicy sparseLimitPolicy =
                new ResidentLiveDocsRepresentationPolicy(true, 2, 2L * Integer.BYTES, 1_024L, 100);
        final ResidentPendingDeleteAccumulator accumulator = new ResidentPendingDeleteAccumulator(
                new ResidentAllLiveDocs(MILLION_DOCUMENTS),
                boundedLiveDocsBytes(1_024L, sparseLimitPolicy),
                true);

        assertTrue(accumulator.delete(42));
        assertTrue(accumulator.delete(84));
        assertFalse(accumulator.delete(42));

        assertEquals(ResidentPendingDeleteStorageKind.SPARSE_DELETED_LIST, accumulator.storageKind());
        assertEquals(2, accumulator.deletedDocumentCount());
        assertEquals(2, accumulator.sparseCount());
    }

    @Test
    void firstSparseAllocationHonorsPrimitiveCapacityBounds() {
        final ResidentLiveDocsRepresentationPolicy oneEntryPolicy =
                new ResidentLiveDocsRepresentationPolicy(true, 1, Integer.BYTES, 1_024L, 100);
        final ResidentPendingDeleteAccumulator accumulator = new ResidentPendingDeleteAccumulator(
                new ResidentAllLiveDocs(MILLION_DOCUMENTS),
                boundedLiveDocsBytes(1_024L, oneEntryPolicy),
                true);

        assertTrue(accumulator.delete(42));
        assertFalse(accumulator.delete(42));

        assertEquals(ResidentPendingDeleteStorageKind.SPARSE_DELETED_LIST, accumulator.storageKind());
        assertEquals(1, accumulator.deletedDocumentCount());
        assertEquals(1, accumulator.sparseCount());
        assertThrows(CorruptBarrelException.class, () -> accumulator.delete(84));
    }

    @Test
    void sparseDeletesRemainAllowedWhenBitsetLimitIsBelowMillionDocumentSize() {
        final ResidentPendingDeleteAccumulator accumulator = new ResidentPendingDeleteAccumulator(
                new ResidentAllLiveDocs(MILLION_DOCUMENTS),
                boundedLiveDocsBytes(1_024L, ResidentLiveDocsRepresentationPolicy.defaults()),
                true);

        assertTrue(accumulator.delete(13));
        assertTrue(accumulator.delete(999_999));

        assertEquals(ResidentPendingDeleteStorageKind.SPARSE_DELETED_LIST, accumulator.storageKind());
        assertEquals(2, accumulator.deletedDocumentCount());
        assertInstanceOf(ResidentSparsePendingDeleteLiveDocs.class, accumulator.freeze());
    }

    @Test
    void denseSelectionChecksResourceLimitBeforeAllocation() {
        final ResidentPendingDeleteAccumulator accumulator = new ResidentPendingDeleteAccumulator(
                new ResidentAllLiveDocs(MILLION_DOCUMENTS),
                boundedLiveDocsBytes(1_024L, ResidentLiveDocsRepresentationPolicy.bitsetOnly()),
                true);

        assertThrows(CorruptBarrelException.class, () -> accumulator.delete(17));
        assertEquals(ResidentPendingDeleteStorageKind.EMPTY, accumulator.storageKind());
    }

    @Test
    void denseSelectionChecksPersistentFileLengthBeforeAllocation() {
        final ResidentPendingDeleteAccumulator accumulator = new ResidentPendingDeleteAccumulator(
                new ResidentAllLiveDocs(64),
                boundedLiveDocsBytes(8L, ResidentLiveDocsRepresentationPolicy.bitsetOnly()),
                true);

        assertThrows(CorruptBarrelException.class, () -> accumulator.delete(17));
        assertEquals(ResidentPendingDeleteStorageKind.EMPTY, accumulator.storageKind());
    }

    @Test
    void denseSelectionIsAvailableWhenPolicyAndLimitAllowIt() {
        final ResidentPendingDeleteAccumulator accumulator = new ResidentPendingDeleteAccumulator(
                new ResidentAllLiveDocs(MILLION_DOCUMENTS),
                boundedLiveDocsBytes(256L * 1024L, ResidentLiveDocsRepresentationPolicy.bitsetOnly()),
                true);

        assertTrue(accumulator.delete(17));

        assertEquals(ResidentPendingDeleteStorageKind.DENSE_LIVE_BITSET, accumulator.storageKind());
        assertEquals(1, accumulator.deletedDocumentCount());
        final LiveDocsView frozen = accumulator.freeze();
        assertFalse(frozen.isLive(17));
        assertEquals(MILLION_DOCUMENTS - 1, frozen.liveCount());
    }

    @Test
    void disabledSparseModeKeepsVolatileDeletesOnDenseBitsetPath() {
        final ResidentPendingDeleteAccumulator accumulator = new ResidentPendingDeleteAccumulator(
                new ResidentAllLiveDocs(128),
                defaultBounds(),
                false);

        assertTrue(accumulator.delete(5));

        assertEquals(ResidentPendingDeleteStorageKind.DENSE_LIVE_BITSET, accumulator.storageKind());
        assertEquals(1, accumulator.deletedDocumentCount());
    }

    private static ResidentPersistentResourceBounds defaultBounds() {
        return ResidentPersistentResourceLimits.defaults().toInternalBounds(32);
    }

    private static ResidentPersistentResourceBounds boundedLiveDocsBytes(
            final long liveDocsBytes,
            final ResidentLiveDocsRepresentationPolicy liveDocsRepresentationPolicy) {
        final ResidentPersistentResourceLimits defaults = ResidentPersistentResourceLimits.defaults();
        return new ResidentPersistentResourceLimits(
                defaults.maxActiveBarrels(),
                defaults.maxManifestBytes(),
                defaults.maxBarrelFileBytes(),
                liveDocsBytes,
                defaults.maxCompatibilityMetadataBytes(),
                defaults.maxPayloadBytes(),
                defaults.maxTotalResidentBytes(),
                liveDocsRepresentationPolicy).toInternalBounds(32);
    }
}
