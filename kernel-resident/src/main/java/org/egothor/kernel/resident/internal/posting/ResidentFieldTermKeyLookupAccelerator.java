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

/**
 * Immutable derived lookup table from primitive {@code FieldTermKey} components to term indexes.
 *
 * <p>This accelerator is barrel-local runtime state. It is derived from, and validated against,
 * the authoritative sorted term metadata retained by {@link ResidentEncodedPostingIndex}. It is
 * safe to omit, reject, rebuild, or discard because sorted metadata remains the correctness source.</p>
 */
final class ResidentFieldTermKeyLookupAccelerator {

    private static final int EMPTY_BUCKET = -1;

    private final int[] bucketTermIndexes;
    private final int mask;
    private final int maximumProbeCount;

    private ResidentFieldTermKeyLookupAccelerator(final int[] bucketTermIndexes, final int maximumProbeCount) {
        this.bucketTermIndexes = bucketTermIndexes;
        this.mask = bucketTermIndexes.length - 1;
        this.maximumProbeCount = maximumProbeCount;
    }

    static ResidentFieldTermKeyLookupAccelerator buildOrNull(
            final ResidentFieldTermKeyLookupPolicy policy,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows) {
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(fieldIds, "fieldIds");
        Objects.requireNonNull(termHashHighs, "termHashHighs");
        Objects.requireNonNull(termHashLows, "termHashLows");
        final int termCount = fieldIds.length;
        if (termHashHighs.length != termCount || termHashLows.length != termCount) {
            throw new IllegalArgumentException("Accelerator source term arrays must have matching lengths.");
        }
        final int bucketCount = policy.bucketCountForTermCount(termCount);
        if (bucketCount == 0) {
            return null;
        }
        final int[] bucketTermIndexes = new int[bucketCount];
        Arrays.fill(bucketTermIndexes, EMPTY_BUCKET);
        if (!buildDirectPlacement(policy, fieldIds, termHashHighs, termHashLows, bucketTermIndexes)) {
            return null;
        }
        final ResidentFieldTermKeyLookupAccelerator accelerator =
                new ResidentFieldTermKeyLookupAccelerator(bucketTermIndexes, policy.maximumProbeCount());
        accelerator.validateAgainstSortedMetadata(fieldIds, termHashHighs, termHashLows);
        return accelerator;
    }

    int lookup(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows) {
        int bucket = bucket(fieldId, termHashHigh, termHashLow, this.bucketTermIndexes.length);
        int probeCount = 0;
        while (true) {
            final int termIndex = this.bucketTermIndexes[bucket];
            if (termIndex == EMPTY_BUCKET) {
                return -1;
            }
            if (fieldIds[termIndex] == fieldId
                    && termHashHighs[termIndex] == termHashHigh
                    && termHashLows[termIndex] == termHashLow) {
                return termIndex;
            }
            probeCount++;
            if (probeCount > this.maximumProbeCount) {
                return -1;
            }
            bucket = (bucket + 1) & this.mask;
        }
    }

    int bucketCount() {
        return this.bucketTermIndexes.length;
    }

    int bucketPayloadBytes() {
        return Math.multiplyExact(this.bucketTermIndexes.length, Integer.BYTES);
    }

    int termIndexAtBucketForTesting(final int bucket) {
        if (bucket < 0 || bucket >= this.bucketTermIndexes.length) {
            throw new IllegalArgumentException("bucket is outside the lookup table: " + bucket);
        }
        return this.bucketTermIndexes[bucket];
    }

    static int bucketForTesting(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int bucketCount) {
        return bucket(fieldId, termHashHigh, termHashLow, bucketCount);
    }

    private static boolean buildDirectPlacement(
            final ResidentFieldTermKeyLookupPolicy policy,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] bucketTermIndexes) {
        for (int termIndex = 0; termIndex < fieldIds.length; termIndex++) {
            int bucket = bucket(
                    fieldIds[termIndex],
                    termHashHighs[termIndex],
                    termHashLows[termIndex],
                    bucketTermIndexes.length);
            int probeCount = 0;
            while (true) {
                if (bucketTermIndexes[bucket] == EMPTY_BUCKET) {
                    bucketTermIndexes[bucket] = termIndex;
                    break;
                }
                probeCount++;
                if (probeCount > policy.maximumProbeCount()) {
                    return false;
                }
                bucket = (bucket + 1) & (bucketTermIndexes.length - 1);
            }
        }
        return validateProbeBounds(policy, fieldIds, termHashHighs, termHashLows, bucketTermIndexes);
    }

    private static boolean validateProbeBounds(
            final ResidentFieldTermKeyLookupPolicy policy,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] bucketTermIndexes) {
        for (int bucket = 0; bucket < bucketTermIndexes.length; bucket++) {
            final int termIndex = bucketTermIndexes[bucket];
            if (termIndex == EMPTY_BUCKET) {
                continue;
            }
            final int homeBucket = bucket(
                    fieldIds[termIndex],
                    termHashHighs[termIndex],
                    termHashLows[termIndex],
                    bucketTermIndexes.length);
            if (distance(homeBucket, bucketTermIndexes.length, bucket) > policy.maximumProbeCount()) {
                return false;
            }
        }
        return true;
    }

    private static int distance(final int homeBucket, final int bucketCount, final int bucket) {
        if (bucket >= homeBucket) {
            return bucket - homeBucket;
        }
        return Math.addExact(bucketCount - homeBucket, bucket);
    }

    private void validateAgainstSortedMetadata(
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows) {
        for (int termIndex = 0; termIndex < fieldIds.length; termIndex++) {
            final int resolved = lookup(
                    fieldIds[termIndex],
                    termHashHighs[termIndex],
                    termHashLows[termIndex],
                    fieldIds,
                    termHashHighs,
                    termHashLows);
            if (resolved != termIndex) {
                throw new IllegalStateException(
                        "FieldTermKey lookup accelerator failed authoritative metadata validation.");
            }
        }
    }

    private static int bucket(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int bucketCount) {
        long mixed = termHashHigh
                ^ Long.rotateLeft(termHashLow, 23)
                ^ ((long) fieldId * 0x9e37_79b9_7f4a_7c15L);
        mixed = mix64(mixed);
        return (int) mixed & (bucketCount - 1);
    }

    private static long mix64(final long value) {
        long mixed = value;
        mixed = (mixed ^ (mixed >>> 30)) * 0xbf58_476d_1ce4_e5b9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94d0_49bb_1331_11ebL;
        return mixed ^ (mixed >>> 31);
    }
}
