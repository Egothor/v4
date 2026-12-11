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

/**
 * Persistent resident skip-directory build profile.
 *
 * <p>Skip directories are optional, rebuildable performance helpers for long posting lists. They
 * are written as manifest-referenced sidecars when this profile supplies one or more relative
 * strides. Empty strides disable skip-directory construction and preserve the historical resident
 * persistent layout. Skip directories do not change posting evidence, live-document semantics,
 * scoring, or query correctness; authoritative evidence remains in the owning {@code .gdbb}
 * barrel.</p>
 *
 * <p>The stride at index {@code 0} controls level-0 skip entries over term-owned G5 logical pages.
 * Higher strides control hierarchical entries over the immediately lower skip level. Each stride
 * must be at least {@code 2}. The current Epsilon E1a implementation bounds the level count to
 * keep manifest records, sidecar validation, and query-time cursors explicit and predictable.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 */
public final class ResidentSkipDirectoryProfile {

    /**
     * Maximum number of skip levels supported by the Epsilon E1a persistent manifest layout.
     */
    public static final int MAX_LEVEL_COUNT = 3;

    private static final ResidentSkipDirectoryProfile DISABLED = new ResidentSkipDirectoryProfile(new int[0]);

    private final int[] relativeSkipStrides;

    private ResidentSkipDirectoryProfile(final int[] relativeSkipStrides) {
        this.relativeSkipStrides = validate(relativeSkipStrides);
    }

    /**
     * Returns a profile that disables skip-directory construction.
     *
     * @return disabled skip-directory profile
     */
    public static ResidentSkipDirectoryProfile disabled() {
        return DISABLED;
    }

    /**
     * Creates a profile from explicit relative strides.
     *
     * <p>An empty array disables skip-directory construction. Non-empty arrays define one stride per
     * skip level. The supplied array is defensively copied.</p>
     *
     * @param relativeSkipStrides level strides; may be empty but must not be {@code null}
     * @return validated skip-directory profile
     * @throws NullPointerException if {@code relativeSkipStrides} is {@code null}
     * @throws IllegalArgumentException if too many levels are supplied or any stride is below
     *         {@code 2}
     */
    public static ResidentSkipDirectoryProfile of(final int... relativeSkipStrides) {
        return new ResidentSkipDirectoryProfile(relativeSkipStrides);
    }

    /**
     * Returns whether this profile enables skip-directory construction.
     *
     * @return {@code true} when at least one level is configured
     */
    public boolean enabled() {
        return this.relativeSkipStrides.length > 0;
    }

    /**
     * Returns the configured skip level count.
     *
     * @return non-negative level count
     */
    public int levelCount() {
        return this.relativeSkipStrides.length;
    }

    /**
     * Returns the relative stride for one skip level.
     *
     * @param levelIndex zero-based skip level
     * @return stride for the level
     * @throws IndexOutOfBoundsException if {@code levelIndex} is outside this profile
     */
    public int relativeSkipStride(final int levelIndex) {
        return this.relativeSkipStrides[levelIndex];
    }

    /**
     * Returns a defensive copy of the configured strides.
     *
     * @return copied stride array
     */
    public int[] relativeSkipStridesCopy() {
        return Arrays.copyOf(this.relativeSkipStrides, this.relativeSkipStrides.length);
    }

    private static int[] validate(final int[] strides) {
        if (strides == null) {
            throw new NullPointerException("relativeSkipStrides");
        }
        if (strides.length > MAX_LEVEL_COUNT) {
            throw new IllegalArgumentException("relativeSkipStrides level count exceeds "
                    + MAX_LEVEL_COUNT + ": " + strides.length);
        }
        final int[] copy = Arrays.copyOf(strides, strides.length);
        for (int index = 0; index < copy.length; index++) {
            if (copy[index] < 2) {
                throw new IllegalArgumentException("relativeSkipStrides[" + index + "] must be at least 2: "
                        + copy[index]);
            }
        }
        return copy;
    }
}
