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
import org.egothor.kernel.api.live.MutableLiveDocs;
import org.egothor.kernel.resident.internal.persistence.ResidentLiveDocsBatchFilter;
import org.egothor.kernel.resident.internal.persistence.ResidentLiveDocsHitSink;

/**
 * Immutable, bitset-backed live-doc view used as the mutable non-all-live path.
 *
 * <p>Membership and cardinality are computed from a cloned snapshot of 64-bit words
 * supplied at construction time, so instances are safe for concurrent reads after publication.</p>
 */
final class ResidentBitSetLiveDocs implements LiveDocsView, ResidentLiveDocsBatchFilter {

    /**
     * Bit width used by each word.
     */
    private static final int ADDRESS_BITS_PER_WORD = 6;
    /**
     * Word size in bits.
     */
    private static final int BITS_PER_WORD = 1 << ADDRESS_BITS_PER_WORD;

    /**
     * Maximum local doc id for this live-doc implementation.
     */
    private final int maxDoc;
    /**
     * Count of live documents represented by this instance.
     */
    private final int liveCount;
    /**
     * Packed live bits, least-significant bit corresponds to local doc id zero.
     */
    private final long[] words;

    /**
     * Creates a materialized bitset-backed live-doc view.
     *
     * @param maxDoc local document upper bound
     * @param liveCount cached cardinality of live documents
     * @param words live-doc bits stored as a cloned copy
     */
    private ResidentBitSetLiveDocs(final int maxDoc, final int liveCount, final long[] words) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        if (liveCount < 0 || liveCount > maxDoc) {
            throw new IllegalArgumentException("liveCount is outside the live-doc range: " + liveCount);
        }
        this.maxDoc = maxDoc;
        this.liveCount = liveCount;
        this.words = Objects.requireNonNull(words, "words").clone();
    }

    /**
     * Creates an all-live bitset live-doc view.
     *
     * @param maxDoc maximum document count
     * @return all-live live-doc view
     */
    static ResidentBitSetLiveDocs allLive(final int maxDoc) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        final long[] words = new long[wordCount(maxDoc)];
        Arrays.fill(words, -1L);
        if (words.length > 0) {
            words[words.length - 1] &= tailMask(maxDoc);
        }
        return new ResidentBitSetLiveDocs(maxDoc, maxDoc, words);
    }

    /**
     * Creates a mutable copy wrapper for conversions and incremental updates.
     *
     * @param view source live-doc view
     * @return mutable copy suitable for replaying deletes
     */
    static MutableCopy mutableCopyOf(final LiveDocsView view) {
        Objects.requireNonNull(view, "view");
        if (view instanceof ResidentBitSetLiveDocs bitSetLiveDocs) {
            return bitSetLiveDocs.mutableCopy();
        }
        if (view instanceof ResidentAllLiveDocs) {
            return allLive(view.maxDoc()).mutableCopy();
        }
        final int maxDoc = view.maxDoc();
        final MutableCopy copy = new MutableCopy(maxDoc, view.liveCount(), new long[wordCount(maxDoc)]);
        for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
            if (view.isLive(localDocId)) {
                copy.setLive(localDocId);
            }
        }
        return copy;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isLive(final int localDocId) {
        checkLocalDocId(localDocId, this.maxDoc);
        return (this.words[wordIndex(localDocId)] & bitMask(localDocId)) != 0L;
    }

    @Override
    public int maxDoc() {
        return this.maxDoc;
    }

    @Override
    public int liveCount() {
        return this.liveCount;
    }

    MutableCopy mutableCopy() {
        return new MutableCopy(this.maxDoc, this.liveCount, this.words.clone());
    }

    @Override
    public long offerLiveBatch(
            final long barrelId,
            final int[] localDocIds,
            final int[] frequencies,
            final int batchCount,
            final ResidentLiveDocsHitSink sink) {
        long liveHits = 0L;
        for (int index = 0; index < batchCount; index++) {
            final int localDocId = localDocIds[index];
            checkLocalDocId(localDocId, this.maxDoc);
            if ((this.words[wordIndex(localDocId)] & bitMask(localDocId)) != 0L) {
                sink.acceptLiveHit(barrelId, localDocId, frequencies[index]);
                liveHits++;
            }
        }
        return liveHits;
    }

    /**
     * Number of 64-bit words required for the requested maxDoc.
     *
     * @param maxDoc local document count
     * @return number of backing words
     */
    private static int wordCount(final int maxDoc) {
        return (maxDoc + BITS_PER_WORD - 1) >>> ADDRESS_BITS_PER_WORD;
    }

    private static int wordIndex(final int localDocId) {
        return localDocId >>> ADDRESS_BITS_PER_WORD;
    }

    private static long bitMask(final int localDocId) {
        return 1L << (localDocId & (BITS_PER_WORD - 1));
    }

    private static long tailMask(final int maxDoc) {
        final int usedBits = maxDoc & (BITS_PER_WORD - 1);
        if (usedBits == 0) {
            return -1L;
        }
        return (1L << usedBits) - 1L;
    }

    private static void checkLocalDocId(final int localDocId, final int maxDoc) {
        if (localDocId < 0 || localDocId >= maxDoc) {
            throw new IllegalArgumentException("localDocId is outside the live-doc range: " + localDocId);
        }
    }

    /**
     * Mutable live-docs copy that is used to apply deletes and track live-doc cardinality during
     * a write batch.
     *
     * <p>Instances are temporary and short-lived; the mutable state is transitioned into an
     * immutable {@link ResidentBitSetLiveDocs} via {@link #freeze()} once the mutation phase ends.
     */
    static final class MutableCopy implements MutableLiveDocs {
        private final int maxDoc;
        private final long[] words;
        private int liveCount;

        /**
         * Creates a mutable live-doc copy from preallocated tracking words.
         *
         * @param maxDoc maximum local document count for this mutable view
         * @param liveCount initial live count seed
         * @param words mutable backing words shared only by this copy
         */
        private MutableCopy(final int maxDoc, final int liveCount, final long[] words) {
            this.maxDoc = maxDoc;
            this.liveCount = liveCount;
            this.words = Objects.requireNonNull(words, "words");
        }

        /**
         * Marks local document as deleted in-place.
         *
         * @param localDocId local document id
         * @return {@code true} if the doc changed state
         */
        @Override
        public boolean delete(final int localDocId) {
            checkLocalDocId(localDocId, this.maxDoc);
            final int wordIndex = wordIndex(localDocId);
            final long mask = bitMask(localDocId);
            if ((this.words[wordIndex] & mask) == 0L) {
                return false;
            }
            this.words[wordIndex] &= ~mask;
            this.liveCount--;
            return true;
        }

        @Override
        public boolean isLive(final int localDocId) {
            checkLocalDocId(localDocId, this.maxDoc);
            return (this.words[wordIndex(localDocId)] & bitMask(localDocId)) != 0L;
        }

        @Override
        public int maxDoc() {
            return this.maxDoc;
        }

        @Override
        public int liveCount() {
            return this.liveCount;
        }

        /**
         * Converts the mutable copy into an immutable live-doc instance.
         *
         * @return frozen live-doc view
         */
        ResidentBitSetLiveDocs freeze() {
            return new ResidentBitSetLiveDocs(this.maxDoc, this.liveCount, this.words);
        }

        private void setLive(final int localDocId) {
            this.words[wordIndex(localDocId)] |= bitMask(localDocId);
        }
    }
}
