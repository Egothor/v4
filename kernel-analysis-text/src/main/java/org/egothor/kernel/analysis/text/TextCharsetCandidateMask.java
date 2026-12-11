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

package org.egothor.kernel.analysis.text;

import java.util.Collection;
import java.util.Objects;

/**
 * Immutable bit mask of charset candidates.
 *
 * <p>Each bit corresponds to the stable ordinal of a {@link TextCharsetCandidate}. Membership
 * checks are {@code O(1)} single-bit tests, and count operations delegate to
 * {@link Long#bitCount(long)}. The type is thread-safe, exposes no mutable state, and stores no
 * producer lifecycle information such as attempted charsets or fallback decisions.</p>
 *
 * <p>The raw bit value is exposed because it is a primitive immutable value and is useful for
 * callers that need to combine masks with caller-owned state. A caller may combine this value with
 * its own tried-charset mask outside the module; the module itself never stores that state.</p>
 *
 * @param bits raw candidate bits
 */
public record TextCharsetCandidateMask(long bits) {

    private static final long KNOWN_BITS = knownBits();

    /**
     * Creates a candidate mask from raw bits.
     *
     * @param bits raw candidate bits
     * @throws IllegalArgumentException if {@code bits} contains a bit that is not assigned to a
     *         supported {@link TextCharsetCandidate}
     */
    public TextCharsetCandidateMask {
        if ((bits & ~KNOWN_BITS) != 0L) {
            throw new IllegalArgumentException("bits contain an unknown charset candidate bit.");
        }
    }

    /**
     * Returns an empty candidate mask.
     *
     * @return empty mask
     */
    public static TextCharsetCandidateMask empty() {
        return new TextCharsetCandidateMask(0L);
    }

    /**
     * Returns a mask containing one candidate.
     *
     * @param candidate candidate to include
     * @return single-candidate mask
     * @throws NullPointerException if {@code candidate} is {@code null}
     */
    public static TextCharsetCandidateMask of(final TextCharsetCandidate candidate) {
        return new TextCharsetCandidateMask(bit(Objects.requireNonNull(candidate, "candidate")));
    }

    /**
     * Returns a mask containing all supplied candidates.
     *
     * @param candidates candidates to include
     * @return candidate mask
     * @throws NullPointerException if {@code candidates} or an element is {@code null}
     */
    public static TextCharsetCandidateMask of(final Collection<TextCharsetCandidate> candidates) {
        Objects.requireNonNull(candidates, "candidates");
        long mask = 0L;
        for (TextCharsetCandidate candidate : candidates) {
            mask |= bit(Objects.requireNonNull(candidate, "candidate"));
        }
        return new TextCharsetCandidateMask(mask);
    }

    /**
     * Returns whether this mask contains the supplied candidate.
     *
     * @param candidate candidate to test
     * @return {@code true} if the candidate bit is set
     * @throws NullPointerException if {@code candidate} is {@code null}
     */
    public boolean contains(final TextCharsetCandidate candidate) {
        return (this.bits & bit(Objects.requireNonNull(candidate, "candidate"))) != 0L;
    }

    /**
     * Returns whether no candidate bits are set.
     *
     * @return {@code true} if the mask is empty
     */
    public boolean isEmpty() {
        return this.bits == 0L;
    }

    /**
     * Returns the number of set candidate bits.
     *
     * @return active candidate count
     */
    public int count() {
        return Long.bitCount(this.bits);
    }

    /**
     * Returns a mask that excludes the supplied candidate.
     *
     * @param candidate candidate to remove
     * @return mask without {@code candidate}
     * @throws NullPointerException if {@code candidate} is {@code null}
     */
    public TextCharsetCandidateMask without(final TextCharsetCandidate candidate) {
        return new TextCharsetCandidateMask(this.bits & ~bit(Objects.requireNonNull(candidate, "candidate")));
    }

    /**
     * Returns the intersection of this mask and another mask.
     *
     * @param other other mask
     * @return intersected mask
     * @throws NullPointerException if {@code other} is {@code null}
     */
    public TextCharsetCandidateMask and(final TextCharsetCandidateMask other) {
        return new TextCharsetCandidateMask(this.bits & Objects.requireNonNull(other, "other").bits);
    }

    /**
     * Returns the union of this mask and another mask.
     *
     * @param other other mask
     * @return union mask
     * @throws NullPointerException if {@code other} is {@code null}
     */
    public TextCharsetCandidateMask or(final TextCharsetCandidateMask other) {
        return new TextCharsetCandidateMask(this.bits | Objects.requireNonNull(other, "other").bits);
    }

    static long bit(final TextCharsetCandidate candidate) {
        return 1L << candidate.ordinal();
    }

    private static long knownBits() {
        final int count = TextCharsetCandidate.values().length;
        if (count == Long.SIZE) {
            return -1L;
        }
        return (1L << count) - 1L;
    }
}
