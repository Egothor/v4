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

package org.egothor.kernel.resident.internal.identity;

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.identity.DocumentLocationVerificationState;

/**
 * Immutable barrel-local derived lookup accelerator for document keys.
 *
 * <p>The lookup index is derived from {@link ResidentDocumentIdentityIndex}. It is not
 * authoritative and never routes across barrels.</p>
 */
public final class ResidentDocumentKeyLookupIndex {

    private final long barrelId;
    private final long barrelGeneration;
    private final int maxDoc;
    private final Entry[] entries;

    /**
     * Creates a lookup index from sorted entries.
     *
     * @param barrelId owner barrel id
     * @param barrelGeneration owner barrel generation
     * @param maxDoc owner maxDoc
     * @param entries sorted lookup entries
     */
    public ResidentDocumentKeyLookupIndex(
            final long barrelId,
            final long barrelGeneration,
            final int maxDoc,
            final Entry[] entries) {
        if (barrelId < 0L) {
            throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
        }
        if (barrelGeneration < 0L) {
            throw new IllegalArgumentException("barrelGeneration must be non-negative: " + barrelGeneration);
        }
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        this.barrelId = barrelId;
        this.barrelGeneration = barrelGeneration;
        this.maxDoc = maxDoc;
        Objects.requireNonNull(entries, "entries");
        this.entries = Arrays.copyOf(entries, entries.length);
        Entry previous = null;
        for (int index = 0; index < this.entries.length; index++) {
            final Entry entry = Objects.requireNonNull(this.entries[index], "entries[" + index + "]");
            if (entry.localDocId() < 0 || entry.localDocId() >= maxDoc) {
                throw new IllegalArgumentException("Lookup localDocId is outside maxDoc.");
            }
            if (previous != null && compare(previous, entry) > 0) {
                throw new IllegalArgumentException("Lookup entries must be sorted.");
            }
            previous = entry;
        }
    }

    /**
     * Builds a sorted lookup index from authoritative identity metadata.
     *
     * @param barrelId owner barrel id
     * @param barrelGeneration owner barrel generation
     * @param identity authoritative identity metadata
     * @return lookup index
     */
    public static ResidentDocumentKeyLookupIndex fromIdentity(
            final long barrelId,
            final long barrelGeneration,
            final ResidentDocumentIdentityIndex identity) {
        Objects.requireNonNull(identity, "identity");
        final ResidentDocumentIdentityIndex.Entry[] identityEntries = identity.entriesByLocalDocId();
        final Entry[] lookupEntries = new Entry[identityEntries.length];
        for (int index = 0; index < identityEntries.length; index++) {
            lookupEntries[index] = Entry.fromIdentity(identityEntries[index]);
        }
        sort(lookupEntries);
        return new ResidentDocumentKeyLookupIndex(barrelId, barrelGeneration, identity.maxDoc(), lookupEntries);
    }

    /**
     * Returns the owner barrel id.
     *
     * @return barrel id
     */
    public long barrelId() {
        return this.barrelId;
    }

    /**
     * Returns the owner barrel generation.
     *
     * @return barrel generation
     */
    public long barrelGeneration() {
        return this.barrelGeneration;
    }

    /**
     * Returns owner maxDoc.
     *
     * @return maxDoc
     */
    public int maxDoc() {
        return this.maxDoc;
    }

    /**
     * Returns entry count.
     *
     * @return entry count
     */
    public int entryCount() {
        return this.entries.length;
    }

    /**
     * Returns a copy of sorted entries.
     *
     * @return entries
     */
    public Entry[] entriesCopy() {
        return Arrays.copyOf(this.entries, this.entries.length);
    }

    /**
     * Returns whether this lookup has exactly the same owner metadata and lookup rows as another
     * lookup index.
     *
     * @param other other lookup index
     * @return {@code true} when both indexes contain the same sorted lookup content
     */
    public boolean hasSameContent(final ResidentDocumentKeyLookupIndex other) {
        if (other == null
                || this.barrelId != other.barrelId
                || this.barrelGeneration != other.barrelGeneration
                || this.maxDoc != other.maxDoc
                || this.entries.length != other.entries.length) {
            return false;
        }
        for (int index = 0; index < this.entries.length; index++) {
            if (!this.entries[index].hasSameContent(other.entries[index])) {
                return false;
            }
        }
        return true;
    }

    /**
     * Looks up candidates matching the supplied key.
     *
     * @param key document key
     * @param localDocIds output localDocId buffer
     * @param states output verification-state buffer
     * @return number of written candidates
     */
    public int lookup(
            final DocumentKey key,
            final int[] localDocIds,
            final DocumentLocationVerificationState[] states) {
        return lookup(PreparedKey.from(key), true, localDocIds, states);
    }

    /**
     * Looks up candidates matching the supplied key hash, optionally verifying canonical key
     * bytes.
     *
     * @param key document key
     * @param verifyCanonicalKey whether same-hash candidates must match canonical key bytes
     * @param localDocIds output localDocId buffer
     * @param states output verification-state buffer
     * @return number of written candidates
     */
    public int lookup(
            final DocumentKey key,
            final boolean verifyCanonicalKey,
            final int[] localDocIds,
            final DocumentLocationVerificationState[] states) {
        return lookup(PreparedKey.from(key), verifyCanonicalKey, localDocIds, states);
    }

    /**
     * Looks up candidates matching a prepared document key.
     *
     * <p>The prepared key owns the single defensive copy of canonical key bytes used for every
     * barrel-local lookup in one resolver invocation.</p>
     *
     * @param key prepared key
     * @param verifyCanonicalKey whether same-hash candidates must match canonical key bytes
     * @param localDocIds output localDocId buffer
     * @param states output verification-state buffer
     * @return number of written candidates
     */
    public int lookup(
            final PreparedKey key,
            final boolean verifyCanonicalKey,
            final int[] localDocIds,
            final DocumentLocationVerificationState[] states) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(localDocIds, "localDocIds");
        Objects.requireNonNull(states, "states");
        if (localDocIds.length != states.length) {
            throw new IllegalArgumentException("localDocIds and states must have matching lengths.");
        }
        final int first = firstHashIndex(key.keyHashHigh(), key.keyHashLow());
        if (first < 0) {
            return 0;
        }
        int written = 0;
        int index = first;
        while (index < this.entries.length
                && this.entries[index].keyHashHigh() == key.keyHashHigh()
                && this.entries[index].keyHashLow() == key.keyHashLow()) {
            final Entry entry = this.entries[index];
            if (written >= localDocIds.length) {
                return written;
            }
            if (!verifyCanonicalKey) {
                localDocIds[written] = entry.localDocId();
                states[written] = DocumentLocationVerificationState.HASH_MATCH_ONLY;
                written++;
            } else if (entry.keyPolicyId().equals(key.keyPolicyId())
                    && Arrays.equals(entry.normalizedKeyBytes, key.normalizedKeyBytes())) {
                localDocIds[written] = entry.localDocId();
                states[written] = DocumentLocationVerificationState.CANONICAL_KEY_VERIFIED;
                written++;
            } else {
                localDocIds[written] = entry.localDocId();
                states[written] = DocumentLocationVerificationState.HASH_COLLISION_REJECTED;
                written++;
            }
            index++;
        }
        sortLookupOutput(localDocIds, states, written);
        return written;
    }

    private static void sortLookupOutput(
            final int[] localDocIds,
            final DocumentLocationVerificationState[] states,
            final int count) {
        for (int index = 1; index < count; index++) {
            final int localDocId = localDocIds[index];
            final DocumentLocationVerificationState state = states[index];
            int insertion = index - 1;
            while (insertion >= 0 && localDocIds[insertion] > localDocId) {
                localDocIds[insertion + 1] = localDocIds[insertion];
                states[insertion + 1] = states[insertion];
                insertion--;
            }
            localDocIds[insertion + 1] = localDocId;
            states[insertion + 1] = state;
        }
    }

    /**
     * One prepared lookup key for repeated barrel-local lookup in a single resolver invocation.
     *
     * <p>The type is immutable and owns a defensive copy of the canonical key bytes. It is resident
     * internal and does not expose mutable key material.</p>
     */
    public static final class PreparedKey {

        private final String keyPolicyId;
        private final long keyHashHigh;
        private final long keyHashLow;
        private final byte[] normalizedKeyBytes;

        private PreparedKey(final DocumentKey key) {
            Objects.requireNonNull(key, "key");
            this.keyPolicyId = key.keyPolicyId();
            this.keyHashHigh = key.keyHash().high();
            this.keyHashLow = key.keyHash().low();
            this.normalizedKeyBytes = key.copyNormalizedKeyBytes();
        }

        /**
         * Prepares a public document key for internal repeated lookup.
         *
         * @param key document key
         * @return prepared key
         */
        public static PreparedKey from(final DocumentKey key) {
            return new PreparedKey(key);
        }

        /**
         * Returns key policy id.
         *
         * @return key policy id
         */
        public String keyPolicyId() {
            return this.keyPolicyId;
        }

        /**
         * Returns high key-hash word.
         *
         * @return high key-hash word
         */
        public long keyHashHigh() {
            return this.keyHashHigh;
        }

        /**
         * Returns low key-hash word.
         *
         * @return low key-hash word
         */
        public long keyHashLow() {
            return this.keyHashLow;
        }

        private byte[] normalizedKeyBytes() {
            return this.normalizedKeyBytes;
        }

        /**
         * Returns a defensive copy of the prepared canonical key bytes.
         *
         * @return canonical key bytes
         */
        public byte[] normalizedKeyBytesCopy() {
            return Arrays.copyOf(this.normalizedKeyBytes, this.normalizedKeyBytes.length);
        }
    }

    private int firstHashIndex(final long high, final long low) {
        int lower = 0;
        int upper = this.entries.length - 1;
        int found = -1;
        while (lower <= upper) {
            final int middle = (lower + upper) >>> 1;
            final Entry entry = this.entries[middle];
            final int comparison = compareHash(entry.keyHashHigh(), entry.keyHashLow(), high, low);
            if (comparison < 0) {
                lower = middle + 1;
            } else if (comparison > 0) {
                upper = middle - 1;
            } else {
                found = middle;
                upper = middle - 1;
            }
        }
        return found;
    }

    private static void sort(final Entry[] entries) {
        for (int start = (entries.length >>> 1) - 1; start >= 0; start--) {
            siftDown(entries, start, entries.length);
        }
        for (int end = entries.length - 1; end > 0; end--) {
            final Entry value = entries[0];
            entries[0] = entries[end];
            entries[end] = value;
            siftDown(entries, 0, end);
        }
    }

    private static void siftDown(final Entry[] entries, final int start, final int size) {
        int root = start;
        while (true) {
            final int child = (root << 1) + 1;
            if (child >= size) {
                return;
            }
            int swap = root;
            if (compare(entries[swap], entries[child]) < 0) {
                swap = child;
            }
            if (child + 1 < size && compare(entries[swap], entries[child + 1]) < 0) {
                swap = child + 1;
            }
            if (swap == root) {
                return;
            }
            final Entry value = entries[root];
            entries[root] = entries[swap];
            entries[swap] = value;
            root = swap;
        }
    }

    private static int compare(final Entry left, final Entry right) {
        final int hashComparison = compareHash(
                left.keyHashHigh(),
                left.keyHashLow(),
                right.keyHashHigh(),
                right.keyHashLow());
        if (hashComparison != 0) {
            return hashComparison;
        }
        final int policyComparison = left.keyPolicyId().compareTo(right.keyPolicyId());
        if (policyComparison != 0) {
            return policyComparison;
        }
        final int byteComparison = compareBytes(left.normalizedKeyBytes, right.normalizedKeyBytes);
        if (byteComparison != 0) {
            return byteComparison;
        }
        return Integer.compare(left.localDocId(), right.localDocId());
    }

    private static int compareHash(
            final long leftHigh,
            final long leftLow,
            final long rightHigh,
            final long rightLow) {
        if (leftHigh != rightHigh) {
            return Long.compare(leftHigh, rightHigh);
        }
        return Long.compare(leftLow, rightLow);
    }

    private static int compareBytes(final byte[] left, final byte[] right) {
        final int limit = Math.min(left.length, right.length);
        for (int index = 0; index < limit; index++) {
            final int comparison = Integer.compare(left[index] & 0xff, right[index] & 0xff);
            if (comparison != 0) {
                return comparison;
            }
        }
        return Integer.compare(left.length, right.length);
    }

    /**
     * One sorted lookup row.
     */
    public static final class Entry {

        private final int localDocId;
        private final String keyPolicyId;
        private final long keyHashHigh;
        private final long keyHashLow;
        private final byte[] normalizedKeyBytes;

        /**
         * Creates a validated lookup row.
         *
         * @param localDocId local document id
         * @param keyPolicyId key policy id
         * @param keyHashHigh high hash word
         * @param keyHashLow low hash word
         * @param normalizedKeyBytes canonical key bytes
         */
        public Entry(
                final int localDocId,
                final String keyPolicyId,
                final long keyHashHigh,
                final long keyHashLow,
                final byte[] normalizedKeyBytes) {
            final ResidentDocumentIdentityIndex.Entry identityEntry = new ResidentDocumentIdentityIndex.Entry(
                    localDocId,
                    keyPolicyId,
                    keyHashHigh,
                    keyHashLow,
                    normalizedKeyBytes);
            this.localDocId = identityEntry.localDocId();
            this.keyPolicyId = identityEntry.keyPolicyId();
            this.keyHashHigh = identityEntry.keyHashHigh();
            this.keyHashLow = identityEntry.keyHashLow();
            this.normalizedKeyBytes = identityEntry.normalizedKeyBytesCopy();
        }

        static Entry fromIdentity(final ResidentDocumentIdentityIndex.Entry entry) {
            return new Entry(
                    entry.localDocId(),
                    entry.keyPolicyId(),
                    entry.keyHashHigh(),
                    entry.keyHashLow(),
                    entry.normalizedKeyBytesCopy());
        }

        /**
         * Returns local document id.
         *
         * @return local document id
         */
        public int localDocId() {
            return this.localDocId;
        }

        /**
         * Returns key policy id.
         *
         * @return key policy id
         */
        public String keyPolicyId() {
            return this.keyPolicyId;
        }

        /**
         * Returns high hash word.
         *
         * @return high hash word
         */
        public long keyHashHigh() {
            return this.keyHashHigh;
        }

        /**
         * Returns low hash word.
         *
         * @return low hash word
         */
        public long keyHashLow() {
            return this.keyHashLow;
        }

        /**
         * Returns a defensive copy of canonical key bytes.
         *
         * @return key bytes
         */
        public byte[] normalizedKeyBytesCopy() {
            return Arrays.copyOf(this.normalizedKeyBytes, this.normalizedKeyBytes.length);
        }

        private boolean hasSameContent(final Entry other) {
            return other != null
                    && this.localDocId == other.localDocId
                    && this.keyHashHigh == other.keyHashHigh
                    && this.keyHashLow == other.keyHashLow
                    && this.keyPolicyId.equals(other.keyPolicyId)
                    && Arrays.equals(this.normalizedKeyBytes, other.normalizedKeyBytes);
        }
    }
}
