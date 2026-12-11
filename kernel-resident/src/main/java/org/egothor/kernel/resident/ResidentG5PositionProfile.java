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

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Persistent G5 positional page-mode and inline-position selection profile.
 *
 * <p>The profile controls how newly published resident persistent G5 pages encode authoritative
 * positional evidence. It is a control-plane build option: reopened barrels validate the stored page
 * mode and evidence before trusting it, and existing immutable barrels are not rewritten by changing
 * this profile.</p>
 *
 * <p>{@link ResidentG5PositionMode#POSITION_MIXED} is the default preferred mode. Mixed pages may
 * inline small Pack7 position records when doing so is bounded by {@code inlinePositionBudgetRatio}
     * and {@code maxInlinePositionCount}; other postings keep external {@code .gdbpos} references.
     * The default mixed storage mode is {@link
     * ResidentG5PositionMixedStorageMode#POSITION_MIXED_OPTIMIZED}, which emits sidecar position
     * records only for external postings. {@link ResidentG5PositionMode#POSITION_EXTERNAL} and {@link
     * ResidentG5PositionMixedStorageMode#POSITION_MIXED_MIRRORED} remain available for conservative
     * deployments, tests, and benchmarks.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 */
public final class ResidentG5PositionProfile {

    /** Default inline-position budget ratio in basis points: 20 percent of a logical page budget. */
    public static final int DEFAULT_INLINE_POSITION_BUDGET_RATIO_BASIS_POINTS = 2_000;

    /** Default maximum inline positions per posting. */
    public static final int DEFAULT_MAX_INLINE_POSITION_COUNT = 16;

    /** Default hard maximum positions retained per posting before overflow policy is applied. */
    public static final int DEFAULT_MAX_POSITIONS_PER_POSTING = 1_048_576;

    /** Default hard maximum encoded Pack7 bytes retained per position record. */
    public static final int DEFAULT_MAX_POSITION_RECORD_ENCODED_BYTES = 16 * 1024 * 1024;

    private static final int MAX_RATIO_BASIS_POINTS = 10_000;
    private static final int MAX_INLINE_POSITION_COUNT_LIMIT = 4096;
    private static final ResidentG5PositionProfile DEFAULT =
            new ResidentG5PositionProfile(
                    EnumSet.of(ResidentG5PositionMode.POSITION_MIXED, ResidentG5PositionMode.POSITION_EXTERNAL),
                    ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED,
                    DEFAULT_INLINE_POSITION_BUDGET_RATIO_BASIS_POINTS,
                    DEFAULT_MAX_INLINE_POSITION_COUNT,
                    DEFAULT_MAX_POSITIONS_PER_POSTING,
                    DEFAULT_MAX_POSITION_RECORD_ENCODED_BYTES,
                    ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);
    private static final ResidentG5PositionProfile EXTERNAL_ONLY =
            new ResidentG5PositionProfile(
                    EnumSet.of(ResidentG5PositionMode.POSITION_EXTERNAL),
                    ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED,
                    DEFAULT_INLINE_POSITION_BUDGET_RATIO_BASIS_POINTS,
                    DEFAULT_MAX_INLINE_POSITION_COUNT,
                    DEFAULT_MAX_POSITIONS_PER_POSTING,
                    DEFAULT_MAX_POSITION_RECORD_ENCODED_BYTES,
                    ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);

    private final EnumSet<ResidentG5PositionMode> enabledModes;
    private final ResidentG5PositionMixedStorageMode mixedStorageMode;
    private final int inlinePositionBudgetRatioBasisPoints;
    private final int maxInlinePositionCount;
    private final int maxPositionsPerPosting;
    private final int maxPositionRecordEncodedBytes;
    private final ResidentPositionOverflowPolicy overflowPolicy;

    private ResidentG5PositionProfile(
            final Set<ResidentG5PositionMode> enabledModes,
            final ResidentG5PositionMixedStorageMode mixedStorageMode,
            final int inlinePositionBudgetRatioBasisPoints,
            final int maxInlinePositionCount,
            final int maxPositionsPerPosting,
            final int maxPositionRecordEncodedBytes,
            final ResidentPositionOverflowPolicy overflowPolicy) {
        this.enabledModes = validateModes(enabledModes);
        this.mixedStorageMode = Objects.requireNonNull(mixedStorageMode, "mixedStorageMode");
        this.inlinePositionBudgetRatioBasisPoints =
                validateRatio(inlinePositionBudgetRatioBasisPoints);
        this.maxInlinePositionCount = validateMaxInlinePositionCount(maxInlinePositionCount);
        this.maxPositionsPerPosting = validatePositive("maxPositionsPerPosting", maxPositionsPerPosting);
        this.maxPositionRecordEncodedBytes =
                validatePositive("maxPositionRecordEncodedBytes", maxPositionRecordEncodedBytes);
        if (this.maxInlinePositionCount > this.maxPositionsPerPosting) {
            throw new IllegalArgumentException("maxInlinePositionCount must not exceed maxPositionsPerPosting.");
        }
        this.overflowPolicy = Objects.requireNonNull(overflowPolicy, "overflowPolicy");
    }

    /**
     * Returns the default stable positional profile.
     *
     * <p>The default allows mixed and external positional pages and uses
     * {@link ResidentG5PositionMixedStorageMode#POSITION_MIXED_OPTIMIZED}. An eligible mixed page
     * may have a larger position lane than its external-only equivalent. At most 20 percent of the
     * logical page budget is available for inline position bytes, and at most 16 positions per
     * posting are eligible for inline storage. Records exceeding the hard position count or encoded
     * size limit are rejected.</p>
     *
     * @return default positional profile
     */
    public static ResidentG5PositionProfile defaults() {
        return DEFAULT;
    }

    /**
     * Returns a profile that preserves the historical external-only positional page behavior.
     *
     * @return external-only positional profile
     */
    public static ResidentG5PositionProfile externalOnly() {
        return EXTERNAL_ONLY;
    }

    /**
     * Creates a profile from explicit values.
     *
     * @param enabledModes enabled positional page modes for new G5 pages
     * @param mixedStorageMode storage mode used when {@link ResidentG5PositionMode#POSITION_MIXED}
     *        is selected
     * @param inlinePositionBudgetRatioBasisPoints inline-position budget ratio in basis points,
     *        from {@code 0} through {@code 10000}
     * @param maxInlinePositionCount maximum positions allowed in one inline record
     * @param maxPositionsPerPosting maximum positions retained for one posting
     * @param maxPositionRecordEncodedBytes maximum encoded Pack7 bytes retained for one position
     *        record
     * @param overflowPolicy source position overflow policy
     * @return validated profile
     * @throws NullPointerException if {@code enabledModes}, an enabled mode, or
     *         {@code overflowPolicy} is {@code null}
     * @throws IllegalArgumentException if the mode set is empty or any numeric bound is invalid
     */
    public static ResidentG5PositionProfile of(
            final Set<ResidentG5PositionMode> enabledModes,
            final ResidentG5PositionMixedStorageMode mixedStorageMode,
            final int inlinePositionBudgetRatioBasisPoints,
            final int maxInlinePositionCount,
            final int maxPositionsPerPosting,
            final int maxPositionRecordEncodedBytes,
            final ResidentPositionOverflowPolicy overflowPolicy) {
        return new ResidentG5PositionProfile(
                enabledModes,
                mixedStorageMode,
                inlinePositionBudgetRatioBasisPoints,
                maxInlinePositionCount,
                maxPositionsPerPosting,
                maxPositionRecordEncodedBytes,
                overflowPolicy);
    }

    /**
     * Creates a profile from explicit values using the default optimized mixed storage mode.
     *
     * @param enabledModes enabled positional page modes for new G5 pages
     * @param inlinePositionBudgetRatioBasisPoints inline-position budget ratio in basis points,
     *        from {@code 0} through {@code 10000}
     * @param maxInlinePositionCount maximum positions allowed in one inline record
     * @param maxPositionsPerPosting maximum positions retained for one posting
     * @param maxPositionRecordEncodedBytes maximum encoded Pack7 bytes retained for one position
     *        record
     * @param overflowPolicy source position overflow policy
     * @return validated profile
     * @throws NullPointerException if {@code enabledModes}, an enabled mode, or
     *         {@code overflowPolicy} is {@code null}
     * @throws IllegalArgumentException if the mode set is empty or any numeric bound is invalid
     */
    public static ResidentG5PositionProfile of(
            final Set<ResidentG5PositionMode> enabledModes,
            final int inlinePositionBudgetRatioBasisPoints,
            final int maxInlinePositionCount,
            final int maxPositionsPerPosting,
            final int maxPositionRecordEncodedBytes,
            final ResidentPositionOverflowPolicy overflowPolicy) {
        return of(
                enabledModes,
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED,
                inlinePositionBudgetRatioBasisPoints,
                maxInlinePositionCount,
                maxPositionsPerPosting,
                maxPositionRecordEncodedBytes,
                overflowPolicy);
    }

    /**
     * Returns a copy with the supplied overflow policy.
     *
     * @param policy overflow policy for future publications
     * @return profile copy
     * @throws NullPointerException if {@code policy} is {@code null}
     */
    public ResidentG5PositionProfile withOverflowPolicy(final ResidentPositionOverflowPolicy policy) {
        return new ResidentG5PositionProfile(
                this.enabledModes,
                this.mixedStorageMode,
                this.inlinePositionBudgetRatioBasisPoints,
                this.maxInlinePositionCount,
                this.maxPositionsPerPosting,
                this.maxPositionRecordEncodedBytes,
                policy);
    }

    /**
     * Returns a copy with the supplied mixed page storage mode.
     *
     * @param storageMode storage mode for future mixed-page publications
     * @return profile copy
     * @throws NullPointerException if {@code storageMode} is {@code null}
     */
    public ResidentG5PositionProfile withMixedStorageMode(final ResidentG5PositionMixedStorageMode storageMode) {
        return new ResidentG5PositionProfile(
                this.enabledModes,
                storageMode,
                this.inlinePositionBudgetRatioBasisPoints,
                this.maxInlinePositionCount,
                this.maxPositionsPerPosting,
                this.maxPositionRecordEncodedBytes,
                this.overflowPolicy);
    }

    /**
     * Returns whether the supplied mode may be selected for a newly planned G5 page.
     *
     * @param mode mode to test
     * @return {@code true} when the mode is enabled
     * @throws NullPointerException if {@code mode} is {@code null}
     */
    public boolean enables(final ResidentG5PositionMode mode) {
        return this.enabledModes.contains(Objects.requireNonNull(mode, "mode"));
    }

    /**
     * Returns a defensive copy of the enabled positional page modes.
     *
     * @return enabled modes
     */
    public Set<ResidentG5PositionMode> enabledModes() {
        return EnumSet.copyOf(this.enabledModes);
    }

    /**
     * Returns the storage mode used for pages encoded as {@code POSITION_MIXED}.
     *
     * @return mixed page storage mode
     */
    public ResidentG5PositionMixedStorageMode mixedStorageMode() {
        return this.mixedStorageMode;
    }

    /**
     * Returns the inline-position budget ratio in basis points.
     *
     * @return inline-position budget ratio from {@code 0} through {@code 10000}
     */
    public int inlinePositionBudgetRatioBasisPoints() {
        return this.inlinePositionBudgetRatioBasisPoints;
    }

    /**
     * Returns the maximum position count eligible for inline storage.
     *
     * @return maximum inline position count
     */
    public int maxInlinePositionCount() {
        return this.maxInlinePositionCount;
    }

    /**
     * Returns the hard maximum positions retained per posting.
     *
     * @return maximum positions per posting
     */
    public int maxPositionsPerPosting() {
        return this.maxPositionsPerPosting;
    }

    /**
     * Returns the hard maximum encoded Pack7 bytes retained per position record.
     *
     * @return maximum encoded position-record bytes
     */
    public int maxPositionRecordEncodedBytes() {
        return this.maxPositionRecordEncodedBytes;
    }

    /**
     * Returns the configured source position overflow policy.
     *
     * @return overflow policy
     */
    public ResidentPositionOverflowPolicy overflowPolicy() {
        return this.overflowPolicy;
    }

    private static EnumSet<ResidentG5PositionMode> validateModes(final Set<ResidentG5PositionMode> modes) {
        Objects.requireNonNull(modes, "enabledModes");
        if (modes.isEmpty()) {
            throw new IllegalArgumentException("enabledModes must not be empty.");
        }
        final EnumSet<ResidentG5PositionMode> copy = EnumSet.noneOf(ResidentG5PositionMode.class);
        for (final ResidentG5PositionMode mode : modes) {
            copy.add(Objects.requireNonNull(mode, "enabledModes element"));
        }
        return copy;
    }

    private static int validateRatio(final int value) {
        if (value < 0 || value > MAX_RATIO_BASIS_POINTS) {
            throw new IllegalArgumentException(
                    "inlinePositionBudgetRatioBasisPoints must be in the range 0..10000: " + value);
        }
        return value;
    }

    private static int validateMaxInlinePositionCount(final int value) {
        final int positive = validatePositive("maxInlinePositionCount", value);
        if (positive > MAX_INLINE_POSITION_COUNT_LIMIT) {
            throw new IllegalArgumentException("maxInlinePositionCount exceeds the supported bound: " + value);
        }
        return positive;
    }

    private static int validatePositive(final String name, final int value) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
        return value;
    }
}
