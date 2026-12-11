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

/**
 * Internal range policy for selecting no hash, the runtime partial hash, or the persistent
 * full-hash sidecar for a barrel-local field-term table.
 *
 * @param fullHashMinTermCountInclusive inclusive lower bound for full-hash selection
 * @param fullHashMaxTermCountExclusive exclusive upper bound for full-hash selection, or
 *                                      {@link #UNBOUNDED_TERM_COUNT_EXCLUSIVE} for an unbounded
 *                                      enabled range
 * @param partialHashMinTermCountInclusive inclusive lower bound for partial-hash selection
 * @param partialHashMaxTermCountExclusive exclusive upper bound for partial-hash selection
 */
record ResidentPersistentFieldTermLookupSelectionPolicy(
        int fullHashMinTermCountInclusive,
        int fullHashMaxTermCountExclusive,
        int partialHashMinTermCountInclusive,
        int partialHashMaxTermCountExclusive) {

    private static final int DEFAULT_FULL_HASH_MIN_TERM_COUNT = 65_536;
    private static final int DEFAULT_PARTIAL_HASH_MIN_TERM_COUNT = 4_096;
    private static final int DEFAULT_FULL_HASH_LOAD_FACTOR_PERCENT = 70;
    static final int UNBOUNDED_TERM_COUNT_EXCLUSIVE = Integer.MAX_VALUE;
    private static final int DEFAULT_FULL_HASH_MAX_TERM_COUNT_EXCLUSIVE = UNBOUNDED_TERM_COUNT_EXCLUSIVE;
    private static final int FULL_HASH_FINGERPRINT_COMPAT_MAX_TERM_COUNT_EXCLUSIVE = 183_499;
    private static final int FULL_HASH_FINGERPRINT_PARTIAL_COMPAT_MIN_TERM_COUNT = DEFAULT_PARTIAL_HASH_MIN_TERM_COUNT;
    private static final int FULL_HASH_FINGERPRINT_PARTIAL_COMPAT_MAX_TERM_COUNT_EXCLUSIVE =
            DEFAULT_FULL_HASH_MIN_TERM_COUNT;
    private static final long FINGERPRINT_SEED = 0x4654_4B5F_504F_4C31L;

    static final ResidentPersistentFieldTermLookupSelectionPolicy DEFAULT =
            new ResidentPersistentFieldTermLookupSelectionPolicy(
                    DEFAULT_FULL_HASH_MIN_TERM_COUNT,
                    DEFAULT_FULL_HASH_MAX_TERM_COUNT_EXCLUSIVE,
                    DEFAULT_PARTIAL_HASH_MIN_TERM_COUNT,
                    DEFAULT_PARTIAL_HASH_MIN_TERM_COUNT);

    ResidentPersistentFieldTermLookupSelectionPolicy {
        validateRange("fullHash", fullHashMinTermCountInclusive, fullHashMaxTermCountExclusive);
        validateRange("partialHash", partialHashMinTermCountInclusive, partialHashMaxTermCountExclusive);
        if (rangesOverlap(
                fullHashMinTermCountInclusive,
                fullHashMaxTermCountExclusive,
                partialHashMinTermCountInclusive,
                partialHashMaxTermCountExclusive)) {
            throw new IllegalArgumentException("Field-term hash selection ranges must not overlap.");
        }
    }

    ResidentPersistentFieldTermLookupMode modeForTermCount(final int termCount) {
        if (termCount < 0) {
            throw new IllegalArgumentException("termCount must be non-negative: " + termCount);
        }
        if (contains(fullHashMinTermCountInclusive, fullHashMaxTermCountExclusive, termCount)) {
            return ResidentPersistentFieldTermLookupMode.FULL_HASH;
        }
        if (contains(partialHashMinTermCountInclusive, partialHashMaxTermCountExclusive, termCount)) {
            return ResidentPersistentFieldTermLookupMode.PARTIAL_HASH;
        }
        return ResidentPersistentFieldTermLookupMode.NONE;
    }

    int fullHashBucketCountForTermCount(final int termCount) {
        if (modeForTermCount(termCount) != ResidentPersistentFieldTermLookupMode.FULL_HASH) {
            throw new IllegalArgumentException("termCount does not select full-hash lookup: " + termCount);
        }
        return ResidentPersistentFieldTermFullHashSidecar.bucketCountForTermCount(
                termCount,
                DEFAULT_FULL_HASH_LOAD_FACTOR_PERCENT);
    }

    int fullHashMaximumProbeCount(final int bucketCount) {
        if (bucketCount <= 0) {
            throw new IllegalArgumentException("bucketCount must be positive: " + bucketCount);
        }
        return Math.min(bucketCount, ResidentPersistentFieldTermFullHashSidecar.MAXIMUM_PROBE_COUNT);
    }

    long policyFingerprint() {
        /*
         * The fingerprint protects the persistent full-hash sidecar layout, not selection-only
         * term-count bounds or the optional runtime partial-hash activation range. Keep the
         * historical default selection and partial range folded into the hash so correcting the
         * default full-hash upper bound and disabling default partial-hash do not invalidate
         * otherwise unchanged full-hash sidecars.
         */
        long value = FINGERPRINT_SEED;
        value = mix(value ^ (long) this.fullHashMinTermCountInclusive);
        value = mix(value ^ (long) FULL_HASH_FINGERPRINT_COMPAT_MAX_TERM_COUNT_EXCLUSIVE);
        value = mix(value ^ (long) FULL_HASH_FINGERPRINT_PARTIAL_COMPAT_MIN_TERM_COUNT);
        value = mix(value ^ (long) FULL_HASH_FINGERPRINT_PARTIAL_COMPAT_MAX_TERM_COUNT_EXCLUSIVE);
        value = mix(value ^ (long) DEFAULT_FULL_HASH_LOAD_FACTOR_PERCENT);
        value = mix(value ^ (long) ResidentPersistentFieldTermFullHashSidecar.RECORD_BYTES);
        value = mix(value ^ (long) ResidentPersistentFieldTermFullHashSidecar.GEOMETRY_DERIVED_TAIL_OPEN_ADDRESSING);
        value = mix(value ^ (long) ResidentPersistentFieldTermFullHashSidecar.HASH_POLICY_MIX64_MODULO);
        return mix(value ^ (long) ResidentPersistentFieldTermFullHashSidecar.PROBE_POLICY_LINEAR_TAIL);
    }

    private static void validateRange(final String name, final int minInclusive, final int maxExclusive) {
        if (minInclusive < 0) {
            throw new IllegalArgumentException(name + " minimum term count must be non-negative: " + minInclusive);
        }
        if (maxExclusive < minInclusive) {
            throw new IllegalArgumentException(name + " maximum term count must be at least the minimum term count.");
        }
    }

    private static boolean contains(final int minInclusive, final int maxExclusive, final int termCount) {
        return termCount >= minInclusive
                && (isUnboundedRange(minInclusive, maxExclusive) || termCount < maxExclusive);
    }

    private static boolean rangesOverlap(
            final int leftMinInclusive,
            final int leftMaxExclusive,
            final int rightMinInclusive,
            final int rightMaxExclusive) {
        if (isEmptyRange(leftMinInclusive, leftMaxExclusive) || isEmptyRange(rightMinInclusive, rightMaxExclusive)) {
            return false;
        }
        final long leftEndExclusive = isUnboundedRange(leftMinInclusive, leftMaxExclusive)
                ? Long.MAX_VALUE
                : (long) leftMaxExclusive;
        final long rightEndExclusive = isUnboundedRange(rightMinInclusive, rightMaxExclusive)
                ? Long.MAX_VALUE
                : (long) rightMaxExclusive;
        return (long) leftMinInclusive < rightEndExclusive && (long) rightMinInclusive < leftEndExclusive;
    }

    private static boolean isEmptyRange(final int minInclusive, final int maxExclusive) {
        return minInclusive == maxExclusive;
    }

    private static boolean isUnboundedRange(final int minInclusive, final int maxExclusive) {
        return maxExclusive == UNBOUNDED_TERM_COUNT_EXCLUSIVE && minInclusive < maxExclusive;
    }

    private static long mix(final long input) {
        long value = input;
        value ^= value >>> 33;
        value *= 0xff51_afd7_ed55_8ccdL;
        value ^= value >>> 33;
        value *= 0xc4ce_b9fe_1a85_ec53L;
        value ^= value >>> 33;
        return value;
    }
}
