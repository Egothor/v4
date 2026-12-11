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

/**
 * Immutable policy that selects the persistent liveDocs representation used for newly published
 * resident generations.
 *
 * <p>The policy is control-plane configuration. It does not change logical live/deleted semantics:
 * every representation answers the same question, whether a barrel-local document id is live in a
 * manifest snapshot. The policy controls when B6 may persist a sparse deleted-document list instead
 * of a live bitset, and how much heap may be used when that list is materialized during reopen.</p>
 *
 * <p>Encoded file-size limits remain part of {@link ResidentPersistentResourceLimits}. This policy
 * adds decoded deleted-list runtime limits and scratch-buffer limits so a malformed or adversarial
 * {@code .gdbld} file cannot force unbounded primitive-array allocation. If decoded deleted-list
 * limits, scratch limits, or the configured size threshold make Pack7 unsuitable, publication
 * selects the {@code LIVE_BITSET} representation instead. Encoded file-size limits can still
 * reject publication, and reopen rejects an existing deleted-list file that violates decoded or
 * scratch limits.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 *
 * @param pack7DeletedListEnabled whether B6 may choose the Pack7 deleted-doc list representation
 * @param maxDecodedDeletedListEntries maximum deleted local-doc ids that may be materialized as an
 *        {@code int[]} during reopen
 * @param maxDecodedDeletedListHeapBytes maximum heap bytes allowed for a decoded deleted-doc
 *        {@code int[]} during reopen
 * @param maxScratchBytes maximum temporary scratch bytes allowed while selecting or encoding a
 *        liveDocs representation
 * @param maxPack7ToBitsetSizePercent maximum allowed encoded Pack7 payload size as a percentage of
 *        the equivalent live-bitset payload size
 */
public record ResidentLiveDocsRepresentationPolicy(
        boolean pack7DeletedListEnabled,
        int maxDecodedDeletedListEntries,
        long maxDecodedDeletedListHeapBytes,
        long maxScratchBytes,
        int maxPack7ToBitsetSizePercent) {

    private static final int DEFAULT_MAX_DECODED_DELETED_LIST_ENTRIES = 65_536;
    private static final long DEFAULT_MAX_DECODED_DELETED_LIST_HEAP_BYTES =
            DEFAULT_MAX_DECODED_DELETED_LIST_ENTRIES * (long) Integer.BYTES;
    private static final long DEFAULT_MAX_SCRATCH_BYTES = 1024L * 1024L;
    private static final int DEFAULT_MAX_PACK7_TO_BITSET_SIZE_PERCENT = 50;

    /**
     * Creates a validated representation policy.
     *
     * @throws IllegalArgumentException if a numeric limit is negative, if scratch bytes are zero,
     *         or if the Pack7 size threshold is outside {@code 1..100}
     */
    public ResidentLiveDocsRepresentationPolicy {
        if (maxDecodedDeletedListEntries < 0) {
            throw new IllegalArgumentException(
                    "maxDecodedDeletedListEntries must be non-negative: " + maxDecodedDeletedListEntries);
        }
        if (maxDecodedDeletedListHeapBytes < 0L) {
            throw new IllegalArgumentException(
                    "maxDecodedDeletedListHeapBytes must be non-negative: " + maxDecodedDeletedListHeapBytes);
        }
        if (maxScratchBytes <= 0L) {
            throw new IllegalArgumentException("maxScratchBytes must be positive: " + maxScratchBytes);
        }
        if (maxPack7ToBitsetSizePercent <= 0 || maxPack7ToBitsetSizePercent > 100) {
            throw new IllegalArgumentException(
                    "maxPack7ToBitsetSizePercent must be in the range 1..100: "
                            + maxPack7ToBitsetSizePercent);
        }
    }

    /**
     * Returns the default B6 representation policy.
     *
     * <p>The default enables Pack7 deleted-doc lists for sparse deleted sets when the encoded
     * payload is at most half of the equivalent live bitset and the decoded runtime list fits the
     * default heap limits.</p>
     *
     * @return default liveDocs representation policy
     */
    public static ResidentLiveDocsRepresentationPolicy defaults() {
        return new ResidentLiveDocsRepresentationPolicy(
                true,
                DEFAULT_MAX_DECODED_DELETED_LIST_ENTRIES,
                DEFAULT_MAX_DECODED_DELETED_LIST_HEAP_BYTES,
                DEFAULT_MAX_SCRATCH_BYTES,
                DEFAULT_MAX_PACK7_TO_BITSET_SIZE_PERCENT);
    }

    /**
     * Returns a policy that always chooses {@code LIVE_BITSET} for non-all-live states.
     *
     * @return bitset-only liveDocs representation policy
     */
    public static ResidentLiveDocsRepresentationPolicy bitsetOnly() {
        return new ResidentLiveDocsRepresentationPolicy(
                false,
                0,
                0L,
                DEFAULT_MAX_SCRATCH_BYTES,
                DEFAULT_MAX_PACK7_TO_BITSET_SIZE_PERCENT);
    }

    /**
     * Returns whether a deleted-doc list with the supplied count may be materialized into a
     * primitive runtime array under this policy.
     *
     * @param deletedCount deleted local-doc id count
     * @return {@code true} if the decoded list is within entry and heap limits
     * @throws IllegalArgumentException if {@code deletedCount} is negative
     */
    public boolean allowsDecodedDeletedList(final int deletedCount) {
        if (deletedCount < 0) {
            throw new IllegalArgumentException("deletedCount must be non-negative: " + deletedCount);
        }
        final long heapBytes = Math.multiplyExact((long) deletedCount, (long) Integer.BYTES);
        return deletedCount <= this.maxDecodedDeletedListEntries
                && heapBytes <= this.maxDecodedDeletedListHeapBytes;
    }

    /**
     * Returns whether a Pack7 deleted-list payload is preferred over a live bitset for the supplied
     * estimated payload sizes.
     *
     * @param pack7PayloadBytes estimated Pack7 payload bytes
     * @param bitsetPayloadBytes equivalent live-bitset payload bytes
     * @return {@code true} if Pack7 is enabled and within the configured size threshold
     * @throws IllegalArgumentException if {@code pack7PayloadBytes} is negative
     * @throws ArithmeticException if threshold scaling overflows {@code long}
     */
    public boolean prefersPack7(final int pack7PayloadBytes, final long bitsetPayloadBytes) {
        if (!this.pack7DeletedListEnabled) {
            return false;
        }
        if (pack7PayloadBytes < 0) {
            throw new IllegalArgumentException("pack7PayloadBytes must be non-negative: " + pack7PayloadBytes);
        }
        if (bitsetPayloadBytes <= 0L) {
            return true;
        }
        final long scaledPack7Bytes = Math.multiplyExact((long) pack7PayloadBytes, 100L);
        final long allowedBytes = Math.multiplyExact(bitsetPayloadBytes, (long) this.maxPack7ToBitsetSizePercent);
        return scaledPack7Bytes <= allowedBytes;
    }
}
