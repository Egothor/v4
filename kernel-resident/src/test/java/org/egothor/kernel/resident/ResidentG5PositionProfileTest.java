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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

final class ResidentG5PositionProfileTest {

    @Test
    void defaultProfileEnablesMixedWithExternalFallbackAndFailClosedOverflow() {
        final ResidentG5PositionProfile profile = ResidentG5PositionProfile.defaults();

        assertTrue(profile.enables(ResidentG5PositionMode.POSITION_MIXED));
        assertTrue(profile.enables(ResidentG5PositionMode.POSITION_EXTERNAL));
        assertEquals(
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED,
                profile.mixedStorageMode());
        assertEquals(ResidentG5PositionProfile.DEFAULT_INLINE_POSITION_BUDGET_RATIO_BASIS_POINTS,
                profile.inlinePositionBudgetRatioBasisPoints());
        assertEquals(ResidentG5PositionProfile.DEFAULT_MAX_INLINE_POSITION_COUNT,
                profile.maxInlinePositionCount());
        assertEquals(1_048_576, profile.maxPositionsPerPosting());
        assertEquals(16 * 1024 * 1024, profile.maxPositionRecordEncodedBytes());
        assertEquals(ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS, profile.overflowPolicy());
    }

    @Test
    void supportsExternalOnlyAndExplicitTruncationProfile() {
        final ResidentG5PositionProfile externalOnly = ResidentG5PositionProfile.externalOnly();
        final ResidentG5PositionProfile truncating = ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                1_000,
                8,
                32,
                128,
                ResidentPositionOverflowPolicy.TRUNCATE_WITH_DIAGNOSTIC);

        assertFalse(externalOnly.enables(ResidentG5PositionMode.POSITION_MIXED));
        assertTrue(externalOnly.enables(ResidentG5PositionMode.POSITION_EXTERNAL));
        assertEquals(
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED,
                externalOnly.mixedStorageMode());
        assertTrue(truncating.enables(ResidentG5PositionMode.POSITION_MIXED));
        assertFalse(truncating.enables(ResidentG5PositionMode.POSITION_EXTERNAL));
        assertEquals(ResidentPositionOverflowPolicy.TRUNCATE_WITH_DIAGNOSTIC, truncating.overflowPolicy());
        assertEquals(Set.of(ResidentG5PositionMode.POSITION_MIXED), truncating.enabledModes());
    }

    @Test
    void supportsExplicitMirroredMixedStorageMode() {
        final ResidentG5PositionProfile mirrored = ResidentG5PositionProfile.defaults()
                .withMixedStorageMode(ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED);
        final ResidentG5PositionProfile explicit = ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED,
                2_000,
                16,
                64,
                256,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);

        assertEquals(
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED,
                mirrored.mixedStorageMode());
        assertEquals(
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED,
                explicit.mixedStorageMode());
        assertThrows(NullPointerException.class, () -> ResidentG5PositionProfile.defaults()
                .withMixedStorageMode(null));
    }

    @Test
    void acceptsMinimumPositiveRecordLimits() {
        final ResidentG5PositionProfile profile = ResidentG5PositionProfile.of(
                Set.of(ResidentG5PositionMode.POSITION_EXTERNAL),
                0,
                1,
                1,
                1,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);

        assertEquals(1, profile.maxInlinePositionCount());
        assertEquals(1, profile.maxPositionsPerPosting());
        assertEquals(1, profile.maxPositionRecordEncodedBytes());
    }

    @Test
    void rejectsEmptyNullAndUnsafeBounds() {
        assertThrows(IllegalArgumentException.class, () -> ResidentG5PositionProfile.of(
                Set.of(),
                2_000,
                16,
                64,
                256,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS));
        assertThrows(NullPointerException.class, () -> ResidentG5PositionProfile.of(
                null,
                2_000,
                16,
                64,
                256,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS));
        assertThrows(IllegalArgumentException.class, () -> ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                10_001,
                16,
                64,
                256,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS));
        assertThrows(IllegalArgumentException.class, () -> ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                2_000,
                65,
                64,
                256,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS));
        assertThrows(IllegalArgumentException.class, () -> ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                2_000,
                16,
                0,
                256,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS));
        assertThrows(IllegalArgumentException.class, () -> ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                2_000,
                16,
                64,
                0,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS));
        assertThrows(NullPointerException.class, () -> ResidentG5PositionProfile.defaults().withOverflowPolicy(null));
    }
}
