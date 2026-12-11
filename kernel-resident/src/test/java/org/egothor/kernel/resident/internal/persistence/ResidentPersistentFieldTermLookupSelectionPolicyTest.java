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
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class ResidentPersistentFieldTermLookupSelectionPolicyTest {

    private static final long EXPECTED_DEFAULT_FULL_HASH_POLICY_FINGERPRINT = -742_345_656_893_033_117L;

    @Test
    void defaultPolicyDisablesPartialAndUsesUnboundedFullHashRange() {
        final ResidentPersistentFieldTermLookupSelectionPolicy policy =
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT;

        assertEquals(ResidentPersistentFieldTermLookupMode.NONE, policy.modeForTermCount(0));
        assertEquals(ResidentPersistentFieldTermLookupMode.NONE, policy.modeForTermCount(4_095));
        assertEquals(ResidentPersistentFieldTermLookupMode.NONE, policy.modeForTermCount(4_096));
        assertEquals(ResidentPersistentFieldTermLookupMode.NONE, policy.modeForTermCount(65_535));
        assertEquals(
                ResidentPersistentFieldTermLookupSelectionPolicy.UNBOUNDED_TERM_COUNT_EXCLUSIVE,
                policy.fullHashMaxTermCountExclusive());
        assertEquals(ResidentPersistentFieldTermLookupMode.FULL_HASH, policy.modeForTermCount(65_536));
        assertEquals(ResidentPersistentFieldTermLookupMode.FULL_HASH, policy.modeForTermCount(183_498));
        assertEquals(ResidentPersistentFieldTermLookupMode.FULL_HASH, policy.modeForTermCount(183_499));
        assertEquals(ResidentPersistentFieldTermLookupMode.FULL_HASH, policy.modeForTermCount(1_000_000_000));
        assertEquals(
                ResidentPersistentFieldTermLookupMode.FULL_HASH,
                policy.modeForTermCount(Integer.MAX_VALUE));
    }

    @Test
    void explicitPartialRangeSelectsPartialAndSelectionIsStable() {
        final ResidentPersistentFieldTermLookupSelectionPolicy policy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(32, 64, 8, 32);
        final int[] termCounts = new int[] {0, 7, 8, 31, 32, 63, 64};
        final ResidentPersistentFieldTermLookupMode[] expected = new ResidentPersistentFieldTermLookupMode[] {
                ResidentPersistentFieldTermLookupMode.NONE,
                ResidentPersistentFieldTermLookupMode.NONE,
                ResidentPersistentFieldTermLookupMode.PARTIAL_HASH,
                ResidentPersistentFieldTermLookupMode.PARTIAL_HASH,
                ResidentPersistentFieldTermLookupMode.FULL_HASH,
                ResidentPersistentFieldTermLookupMode.FULL_HASH,
                ResidentPersistentFieldTermLookupMode.NONE
        };

        for (int index = 0; index < termCounts.length; index++) {
            assertEquals(expected[index], policy.modeForTermCount(termCounts[index]));
        }
        for (int index = termCounts.length - 1; index >= 0; index--) {
            assertEquals(expected[index], policy.modeForTermCount(termCounts[index]));
        }
    }

    @Test
    void selectionPolicyRejectsInvalidRangesAndNegativeTermCounts() {
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentPersistentFieldTermLookupSelectionPolicy(-1, 16, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentPersistentFieldTermLookupSelectionPolicy(16, 8, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentPersistentFieldTermLookupSelectionPolicy(16, 32, -1, 8));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentPersistentFieldTermLookupSelectionPolicy(16, 32, 8, 4));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT.modeForTermCount(-1));
    }

    @Test
    void selectionPolicyRejectsAmbiguousOverlapInsteadOfDependingOnRuntimePrecedence() {
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentPersistentFieldTermLookupSelectionPolicy(8, 32, 16, 64));
    }

    @Test
    void fullHashPolicyFingerprintDoesNotDependOnRuntimePartialRange() {
        final ResidentPersistentFieldTermLookupSelectionPolicy defaultPolicy =
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT;
        final ResidentPersistentFieldTermLookupSelectionPolicy previousDefaultPartialRange =
                new ResidentPersistentFieldTermLookupSelectionPolicy(
                        defaultPolicy.fullHashMinTermCountInclusive(),
                        defaultPolicy.fullHashMaxTermCountExclusive(),
                        4_096,
                        65_536);
        final ResidentPersistentFieldTermLookupSelectionPolicy explicitDifferentPartialRange =
                new ResidentPersistentFieldTermLookupSelectionPolicy(
                        defaultPolicy.fullHashMinTermCountInclusive(),
                        defaultPolicy.fullHashMaxTermCountExclusive(),
                        0,
                        4_096);

        assertEquals(previousDefaultPartialRange.policyFingerprint(), defaultPolicy.policyFingerprint());
        assertEquals(explicitDifferentPartialRange.policyFingerprint(), defaultPolicy.policyFingerprint());
        assertEquals(EXPECTED_DEFAULT_FULL_HASH_POLICY_FINGERPRINT, defaultPolicy.policyFingerprint());
    }

    @Test
    void disabledRangesSelectNoAcceleratorDeterministically() {
        final ResidentPersistentFieldTermLookupSelectionPolicy policy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(8, 8, 0, 0);

        assertEquals(ResidentPersistentFieldTermLookupMode.NONE, policy.modeForTermCount(0));
        assertEquals(ResidentPersistentFieldTermLookupMode.NONE, policy.modeForTermCount(7));
        assertEquals(ResidentPersistentFieldTermLookupMode.NONE, policy.modeForTermCount(8));
    }

    @Test
    void fullHashBucketGeometryIsAvailableOnlyWhenFullHashPolicyMatches() {
        final ResidentPersistentFieldTermLookupSelectionPolicy policy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(32, 64, 8, 32);

        assertThrows(IllegalArgumentException.class, () -> policy.fullHashBucketCountForTermCount(31));
        assertEquals(46, policy.fullHashBucketCountForTermCount(32));
        assertThrows(IllegalArgumentException.class, () -> policy.fullHashBucketCountForTermCount(64));
    }

    @Test
    void fullHashSelectionDoesNotUseHeapByteImageSizeAsUpperBound() {
        final ResidentPersistentFieldTermLookupSelectionPolicy policy =
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT;
        final int firstTermCountAboveOldSixteenMibBound =
                ResidentPersistentFieldTermFullHashSidecar.maximumTermCountForFileBytes(
                        70,
                        16L * 1024L * 1024L) + 1;

        assertEquals(
                ResidentPersistentFieldTermLookupMode.FULL_HASH,
                policy.modeForTermCount(firstTermCountAboveOldSixteenMibBound));
        assertEquals(
                ResidentPersistentFieldTermLookupMode.FULL_HASH,
                policy.modeForTermCount(1_000_000_000));
        assertEquals(1_428_571_429, policy.fullHashBucketCountForTermCount(1_000_000_000));
        assertThrows(
                IllegalArgumentException.class,
                () -> policy.fullHashBucketCountForTermCount(Integer.MAX_VALUE));
    }

    @Test
    void loadFactorChangesBucketCountButNotFullHashSelection() {
        final ResidentPersistentFieldTermLookupSelectionPolicy policy =
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT;

        assertEquals(143, ResidentPersistentFieldTermFullHashSidecar.bucketCountForTermCount(100, 70));
        assertEquals(125, ResidentPersistentFieldTermFullHashSidecar.bucketCountForTermCount(100, 80));
        assertEquals(ResidentPersistentFieldTermLookupMode.FULL_HASH, policy.modeForTermCount(1_000_000));
        assertThrows(
                IllegalArgumentException.class,
                () -> ResidentPersistentFieldTermFullHashSidecar.bucketCountForTermCount(1_000_000, 100));
    }
}
