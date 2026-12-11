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

/**
 * Internal activation policy for the derived resident {@code FieldTermKey} lookup accelerator.
 *
 * <p>The values in {@link #DEFAULT} keep the runtime partial-hash accelerator disabled unless an
 * internal caller supplies an explicit non-empty range. The policy is intentionally package-private
 * because this implementation slice does not introduce public configuration knobs.</p>
 */
record ResidentFieldTermKeyLookupPolicy(
        int minimumTermCount,
        int maximumTermCountExclusive,
        int loadFactorPercent,
        int maximumBucketPayloadBytes,
        int maximumBucketCount,
        int maximumProbeCount) {

    static final int DEFAULT_MINIMUM_TERM_COUNT = 4096;
    static final int DEFAULT_MAXIMUM_TERM_COUNT_EXCLUSIVE = DEFAULT_MINIMUM_TERM_COUNT;
    static final int DEFAULT_LOAD_FACTOR_PERCENT = 70;
    static final int DEFAULT_MAXIMUM_BUCKET_PAYLOAD_BYTES = 512 * 1024;
    static final int DEFAULT_MAXIMUM_BUCKET_COUNT = 1 << 20;
    static final int DEFAULT_MAXIMUM_PROBE_COUNT = 256;
    static final int MAXIMUM_POLICY_BUCKET_COUNT = 1 << 28;
    static final int MAXIMUM_POLICY_BUCKET_PAYLOAD_BYTES = 1 << 30;

    static final ResidentFieldTermKeyLookupPolicy DEFAULT = new ResidentFieldTermKeyLookupPolicy(
            DEFAULT_MINIMUM_TERM_COUNT,
            DEFAULT_MAXIMUM_TERM_COUNT_EXCLUSIVE,
            DEFAULT_LOAD_FACTOR_PERCENT,
            DEFAULT_MAXIMUM_BUCKET_PAYLOAD_BYTES,
            DEFAULT_MAXIMUM_BUCKET_COUNT,
            DEFAULT_MAXIMUM_PROBE_COUNT);

    ResidentFieldTermKeyLookupPolicy(
            final int minimumTermCount,
            final int loadFactorPercent,
            final int maximumBucketPayloadBytes,
            final int maximumBucketCount,
            final int maximumProbeCount) {
        this(
                minimumTermCount,
                Integer.MAX_VALUE,
                loadFactorPercent,
                maximumBucketPayloadBytes,
                maximumBucketCount,
                maximumProbeCount);
    }

    ResidentFieldTermKeyLookupPolicy {
        if (minimumTermCount < 0) {
            throw new IllegalArgumentException("minimumTermCount must be non-negative: " + minimumTermCount);
        }
        if (maximumTermCountExclusive < minimumTermCount) {
            throw new IllegalArgumentException(
                    "maximumTermCountExclusive must be at least minimumTermCount: "
                            + maximumTermCountExclusive);
        }
        if (loadFactorPercent <= 0 || loadFactorPercent >= 100) {
            throw new IllegalArgumentException(
                    "loadFactorPercent must be in the range [1, 99]: " + loadFactorPercent);
        }
        if (maximumBucketPayloadBytes < 0 || maximumBucketPayloadBytes > MAXIMUM_POLICY_BUCKET_PAYLOAD_BYTES) {
            throw new IllegalArgumentException(
                    "maximumBucketPayloadBytes must be in the range [0, 1073741824]: "
                            + maximumBucketPayloadBytes);
        }
        if (maximumBucketCount < 2 || maximumBucketCount > MAXIMUM_POLICY_BUCKET_COUNT) {
            throw new IllegalArgumentException(
                    "maximumBucketCount must be in the range [2, 268435456]: " + maximumBucketCount);
        }
        if (maximumProbeCount <= 0) {
            throw new IllegalArgumentException("maximumProbeCount must be positive: " + maximumProbeCount);
        }
    }

    int bucketPayloadBytes(final int bucketCount) {
        if (bucketCount < 0) {
            throw new IllegalArgumentException("bucketCount must be non-negative: " + bucketCount);
        }
        return Math.multiplyExact(bucketCount, Integer.BYTES);
    }

    int bucketCountForTermCount(final int termCount) {
        if (termCount < 0) {
            throw new IllegalArgumentException("termCount must be non-negative: " + termCount);
        }
        if (termCount < this.minimumTermCount || termCount >= this.maximumTermCountExclusive) {
            return 0;
        }
        final long minimum = Math.max(
                2L,
                ((long) termCount * 100L + this.loadFactorPercent - 1L) / this.loadFactorPercent);
        if (minimum > this.maximumBucketCount || minimum > MAXIMUM_POLICY_BUCKET_COUNT) {
            return 0;
        }
        int bucketCount = 2;
        while (bucketCount < minimum) {
            if (bucketCount > (MAXIMUM_POLICY_BUCKET_COUNT >>> 1)) {
                return 0;
            }
            bucketCount <<= 1;
        }
        if (bucketCount > this.maximumBucketCount) {
            return 0;
        }
        final int payloadBytes = bucketPayloadBytes(bucketCount);
        if (payloadBytes > this.maximumBucketPayloadBytes) {
            return 0;
        }
        return bucketCount;
    }
}
