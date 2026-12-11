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

/**
 * Immutable blocked Bloom candidate filter derived from barrel-owned document identity metadata.
 *
 * <p>The filter can only skip a barrel before document-key lookup. It is not authoritative and
 * never returns local document identifiers.</p>
 */
public final class ResidentDocumentKeyCandidateFilter {

    /**
     * Number of 64-bit words in one blocked Bloom sector.
     */
    public static final int BLOCK_LONGS = 8;
    /**
     * Number of bytes in one blocked Bloom sector.
     */
    public static final int BLOCK_BYTES = BLOCK_LONGS * Long.BYTES;
    /**
     * Target average number of keyed identity entries represented by one filter block.
     */
    public static final int DEFAULT_KEYS_PER_BLOCK = 32;

    private static final int PROBE_COUNT = 4;

    private final long barrelId;
    private final long barrelGeneration;
    private final int maxDoc;
    private final int keyCount;
    private final String keyPolicyId;
    private final int blockCount;
    private final long[] blocks;

    /**
     * Creates a candidate filter from already validated block words.
     *
     * <p>The supplied block array is defensively copied. The filter is immutable, thread-safe, and
     * owned by the resident snapshot that references it. It is a performance accelerator only: it
     * may prove a key absent from the owning barrel, but it is never authoritative document
     * identity and never exposes physical document locations.</p>
     *
     * @param barrelId owner barrel id
     * @param barrelGeneration owner barrel generation
     * @param maxDoc owner barrel physical document count
     * @param keyCount keyed identity-entry count in the owner barrel
     * @param keyPolicyId document-key policy id represented by this filter
     * @param blockCount number of blocked Bloom sectors; must be a positive power of two
     * @param blocks blocked Bloom words; copied before return
     * @throws NullPointerException if {@code keyPolicyId} or {@code blocks} is {@code null}
     * @throws IllegalArgumentException if owner metadata or block geometry is invalid
     */
    public ResidentDocumentKeyCandidateFilter(
            final long barrelId,
            final long barrelGeneration,
            final int maxDoc,
            final int keyCount,
            final String keyPolicyId,
            final int blockCount,
            final long[] blocks) {
        if (barrelId < 0L) {
            throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
        }
        if (barrelGeneration < 0L) {
            throw new IllegalArgumentException("barrelGeneration must be non-negative: " + barrelGeneration);
        }
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        if (keyCount < 0 || keyCount > maxDoc) {
            throw new IllegalArgumentException("keyCount must be in the range 0..maxDoc: " + keyCount);
        }
        if (blockCount <= 0 || Integer.bitCount(blockCount) != 1) {
            throw new IllegalArgumentException("blockCount must be a positive power of two: " + blockCount);
        }
        Objects.requireNonNull(blocks, "blocks");
        if (blocks.length != Math.multiplyExact(blockCount, BLOCK_LONGS)) {
            throw new IllegalArgumentException("blocks length must match block geometry.");
        }
        this.barrelId = barrelId;
        this.barrelGeneration = barrelGeneration;
        this.maxDoc = maxDoc;
        this.keyCount = keyCount;
        this.keyPolicyId = validatePolicyId(keyPolicyId);
        this.blockCount = blockCount;
        this.blocks = Arrays.copyOf(blocks, blocks.length);
    }

    /**
     * Builds a blocked Bloom candidate filter from authoritative barrel-owned identity metadata.
     *
     * <p>The filter includes every keyed identity entry physically present in the barrel for the
     * configured key policy id. It intentionally ignores liveDocs state because liveDocs can change
     * across manifest generations while barrel identity metadata is immutable. Deleted keys
     * therefore remain safe {@code maybe} outcomes rather than false negatives.</p>
     *
     * @param barrelId owner barrel id
     * @param barrelGeneration owner barrel generation
     * @param identity authoritative owner identity metadata
     * @param keyPolicyId document-key policy id to encode
     * @return immutable candidate filter derived from {@code identity}
     * @throws NullPointerException if {@code identity} or {@code keyPolicyId} is {@code null}
     * @throws IllegalArgumentException if {@code keyPolicyId} is blank
     */
    public static ResidentDocumentKeyCandidateFilter fromIdentity(
            final long barrelId,
            final long barrelGeneration,
            final ResidentDocumentIdentityIndex identity,
            final String keyPolicyId) {
        Objects.requireNonNull(identity, "identity");
        final String policy = validatePolicyId(keyPolicyId);
        final int keyCount = identity.keyCount();
        final int blockCount = blockCountFor(keyCount);
        final long[] blocks = new long[Math.multiplyExact(blockCount, BLOCK_LONGS)];
        final ResidentDocumentIdentityIndex.Entry[] entries = identity.entriesByLocalDocId();
        for (final ResidentDocumentIdentityIndex.Entry entry : entries) {
            if (!entry.keyPolicyId().equals(policy)) {
                continue;
            }
            addHash(blocks, blockCount, entry.keyHashHigh(), entry.keyHashLow());
        }
        return new ResidentDocumentKeyCandidateFilter(
                barrelId,
                barrelGeneration,
                identity.maxDoc(),
                keyCount,
                policy,
                blockCount,
                blocks);
    }

    /**
     * Returns the owner barrel id.
     *
     * @return owner barrel id
     */
    public long barrelId() {
        return this.barrelId;
    }

    /**
     * Returns the owner barrel generation.
     *
     * @return owner barrel generation
     */
    public long barrelGeneration() {
        return this.barrelGeneration;
    }

    /**
     * Returns the owner barrel physical document count.
     *
     * @return maximum local document id plus one
     */
    public int maxDoc() {
        return this.maxDoc;
    }

    /**
     * Returns the keyed identity-entry count represented by this filter.
     *
     * @return keyed identity-entry count
     */
    public int keyCount() {
        return this.keyCount;
    }

    /**
     * Returns the document-key policy id represented by this filter.
     *
     * @return key policy id
     */
    public String keyPolicyId() {
        return this.keyPolicyId;
    }

    /**
     * Returns the number of blocked Bloom sectors in this filter.
     *
     * @return block count
     */
    public int blockCount() {
        return this.blockCount;
    }

    /**
     * Returns a defensive copy of the filter block words.
     *
     * @return copied blocked Bloom words
     */
    public long[] blocksCopy() {
        return Arrays.copyOf(this.blocks, this.blocks.length);
    }

    /**
     * Tests whether the prepared key may be present in the owning barrel.
     *
     * <p>A {@code false} result is usable only after the filter has been validated against the
     * owning barrel identity metadata. A {@code true} result is a possible false positive and must
     * be followed by barrel-local document-key lookup and publication-time candidate validation.</p>
     *
     * @param key prepared immutable key data
     * @return {@code true} when the key may be present; {@code false} when a trusted filter proves
     *         absence
     * @throws NullPointerException if {@code key} is {@code null}
     */
    public boolean mightContain(final ResidentDocumentKeyLookupIndex.PreparedKey key) {
        Objects.requireNonNull(key, "key");
        if (!this.keyPolicyId.equals(key.keyPolicyId())) {
            return false;
        }
        return mightContainHash(key.keyHashHigh(), key.keyHashLow());
    }

    /**
     * Validates that this filter has no false negatives for the supplied identity metadata.
     *
     * <p>This method is used before a persistent sidecar can be trusted for barrel skipping. It is
     * intentionally stricter than a normal lookup because using an unvalidated filter for a skip
     * could make the accelerator correctness-critical.</p>
     *
     * @param identity authoritative barrel-owned identity metadata
     * @return {@code true} when all keyed identity entries for this policy are represented by the
     *         filter
     * @throws NullPointerException if {@code identity} is {@code null}
     */
    public boolean validatesIdentity(final ResidentDocumentIdentityIndex identity) {
        Objects.requireNonNull(identity, "identity");
        if (identity.maxDoc() != this.maxDoc || identity.keyCount() != this.keyCount) {
            return false;
        }
        final ResidentDocumentIdentityIndex.Entry[] entries = identity.entriesByLocalDocId();
        for (final ResidentDocumentIdentityIndex.Entry entry : entries) {
            if (entry.keyPolicyId().equals(this.keyPolicyId)
                    && !mightContainHash(entry.keyHashHigh(), entry.keyHashLow())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Compares owner metadata and block contents.
     *
     * @param other filter to compare
     * @return {@code true} when both filters have identical owner metadata, policy id, block
     *         geometry, and block words
     */
    public boolean hasSameContent(final ResidentDocumentKeyCandidateFilter other) {
        return other != null
                && this.barrelId == other.barrelId
                && this.barrelGeneration == other.barrelGeneration
                && this.maxDoc == other.maxDoc
                && this.keyCount == other.keyCount
                && this.blockCount == other.blockCount
                && this.keyPolicyId.equals(other.keyPolicyId)
                && Arrays.equals(this.blocks, other.blocks);
    }

    private boolean mightContainHash(final long high, final long low) {
        final int block = blockIndex(high, low, this.blockCount);
        final int base = Math.multiplyExact(block, BLOCK_LONGS);
        long mixed = mix64(high ^ Long.rotateLeft(low, 17));
        for (int probe = 0; probe < PROBE_COUNT; probe++) {
            mixed = mix64(mixed + 0x9E37_79B9_7F4A_7C15L + probe);
            final int bit = (int) mixed & ((BLOCK_LONGS * Long.SIZE) - 1);
            final int word = base + (bit >>> 6);
            final long mask = 1L << (bit & 63);
            if ((this.blocks[word] & mask) == 0L) {
                return false;
            }
        }
        return true;
    }

    private static void addHash(
            final long[] blocks,
            final int blockCount,
            final long high,
            final long low) {
        final int block = blockIndex(high, low, blockCount);
        final int base = Math.multiplyExact(block, BLOCK_LONGS);
        long mixed = mix64(high ^ Long.rotateLeft(low, 17));
        for (int probe = 0; probe < PROBE_COUNT; probe++) {
            mixed = mix64(mixed + 0x9E37_79B9_7F4A_7C15L + probe);
            final int bit = (int) mixed & ((BLOCK_LONGS * Long.SIZE) - 1);
            blocks[base + (bit >>> 6)] |= 1L << (bit & 63);
        }
    }

    private static int blockIndex(final long high, final long low, final int blockCount) {
        return (int) mix64(high + Long.rotateLeft(low, 31)) & (blockCount - 1);
    }

    private static int blockCountFor(final int keyCount) {
        int blocks = 1;
        final int target = Math.max(1, (keyCount + DEFAULT_KEYS_PER_BLOCK - 1) / DEFAULT_KEYS_PER_BLOCK);
        while (blocks < target) {
            blocks <<= 1;
        }
        return blocks;
    }

    private static long mix64(final long value) {
        long mixed = value;
        mixed ^= mixed >>> 33;
        mixed *= 0xff51afd7ed558ccdL;
        mixed ^= mixed >>> 33;
        mixed *= 0xc4ceb9fe1a85ec53L;
        mixed ^= mixed >>> 33;
        return mixed;
    }

    private static String validatePolicyId(final String keyPolicyId) {
        final String policy = Objects.requireNonNull(keyPolicyId, "keyPolicyId");
        if (policy.isBlank()) {
            throw new IllegalArgumentException("keyPolicyId must not be blank.");
        }
        return policy;
    }
}
