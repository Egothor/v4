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

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;

/**
 * Immutable validated profile for byte-oriented charset candidate tracking.
 *
 * <p>A profile defines the deterministic candidate order, candidate bound, retained diagnostic
 * limit, and setup-time single-byte decoding tables used by trackers created from the profile. It
 * is byte-oriented: callers feed raw bytes to {@link TextCharsetCandidateTracker}, not already
 * decoded characters. Once a producer has decoded bytes to characters, charset evidence may already
 * have been lost.</p>
 *
 * <p>Profiles are immutable and thread-safe. They expose no mutable internal arrays. Construction
 * performs bounded setup work, including JDK {@link java.nio.charset.Charset} validation for
 * single-byte candidates, and does not depend on filesystem order, locale defaults, wall-clock
 * time, randomization, or process-global mutable state.</p>
 */
public final class TextCharsetDetectionProfile {

    /**
     * Maximum number of candidates supported by the primitive mask representation.
     */
    public static final int MAX_CANDIDATES = 64;

    /**
     * Maximum number of diagnostics retained by one tracker snapshot.
     */
    public static final int MAX_RETAINED_DIAGNOSTICS = 1_024;

    private static final int DEFAULT_MAX_DIAGNOSTICS = 32;

    private final List<TextCharsetCandidate> candidates;
    private final TextCharsetCandidate[] candidateArray;
    private final int[] profileIndexByOrdinal;
    private final long initialMaskBits;
    private final int maxDiagnostics;
    private final char[] decodedCharsByByteThenCandidate;
    private final boolean[] byteValidByByteThenCandidate;

    /**
     * Creates a validated detection profile.
     *
     * @param candidates ordered candidate set; order controls deterministic tie-breaking
     * @param maxDiagnostics maximum retained diagnostics
     * @throws NullPointerException if {@code candidates} or any element is {@code null}
     * @throws IllegalArgumentException if the candidate set is empty, has duplicates, has more than
     *         {@link #MAX_CANDIDATES} entries, or {@code maxDiagnostics} is outside the supported
     *         retained diagnostic range
     */
    public TextCharsetDetectionProfile(
            final List<TextCharsetCandidate> candidates,
            final int maxDiagnostics) {
        final List<TextCharsetCandidate> copiedCandidates = copyAndValidateCandidates(candidates);
        if (maxDiagnostics <= 0 || maxDiagnostics > MAX_RETAINED_DIAGNOSTICS) {
            throw new IllegalArgumentException(
                    "maxDiagnostics must be in the range 1.." + MAX_RETAINED_DIAGNOSTICS + ": " + maxDiagnostics);
        }
        this.candidates = List.copyOf(copiedCandidates);
        this.candidateArray = copiedCandidates.toArray(TextCharsetCandidate[]::new);
        this.profileIndexByOrdinal = buildProfileIndexByOrdinal(this.candidateArray);
        this.initialMaskBits = TextCharsetCandidateMask.of(copiedCandidates).bits();
        this.maxDiagnostics = maxDiagnostics;
        this.decodedCharsByByteThenCandidate = new char[256 * this.candidateArray.length];
        this.byteValidByByteThenCandidate = new boolean[256 * this.candidateArray.length];
        buildSingleByteTables();
    }

    /**
     * Returns the default Central-European oriented profile.
     *
     * <p>The default candidates are, in deterministic order, UTF-8, windows-1250, IBM852,
     * ISO-8859-2, windows-1252, and ISO-8859-1. ASCII-only input remains ambiguous with this
     * profile because those byte values are valid under all default candidates.</p>
     *
     * @return default detection profile
     */
    public static TextCharsetDetectionProfile defaults() {
        return new TextCharsetDetectionProfile(List.of(
                TextCharsetCandidate.UTF_8,
                TextCharsetCandidate.WINDOWS_1250,
                TextCharsetCandidate.IBM852,
                TextCharsetCandidate.ISO_8859_2,
                TextCharsetCandidate.WINDOWS_1252,
                TextCharsetCandidate.ISO_8859_1), DEFAULT_MAX_DIAGNOSTICS);
    }

    /**
     * Returns the ordered candidate set.
     *
     * @return immutable candidates in deterministic rank tie-break order
     */
    public List<TextCharsetCandidate> candidates() {
        return this.candidates;
    }

    /**
     * Returns the maximum number of retained diagnostics.
     *
     * @return diagnostic retention bound
     */
    public int maxDiagnostics() {
        return this.maxDiagnostics;
    }

    /**
     * Returns the initial mask containing every configured candidate.
     *
     * @return initial candidate mask
     */
    public TextCharsetCandidateMask initialMask() {
        return new TextCharsetCandidateMask(this.initialMaskBits);
    }

    int candidateCount() {
        return this.candidateArray.length;
    }

    TextCharsetCandidate candidateAt(final int profileIndex) {
        return this.candidateArray[profileIndex];
    }

    int profileIndex(final TextCharsetCandidate candidate) {
        return this.profileIndexByOrdinal[candidate.ordinal()];
    }

    boolean contains(final TextCharsetCandidate candidate) {
        return profileIndex(candidate) >= 0;
    }

    boolean validSingleByte(final int unsignedByte, final int profileIndex) {
        return this.byteValidByByteThenCandidate[(unsignedByte * this.candidateArray.length) + profileIndex];
    }

    char decodedSingleByte(final int unsignedByte, final int profileIndex) {
        return this.decodedCharsByByteThenCandidate[(unsignedByte * this.candidateArray.length) + profileIndex];
    }

    private static List<TextCharsetCandidate> copyAndValidateCandidates(final List<TextCharsetCandidate> candidates) {
        final List<TextCharsetCandidate> source = Objects.requireNonNull(candidates, "candidates");
        if (source.isEmpty()) {
            throw new IllegalArgumentException("candidates must not be empty.");
        }
        if (source.size() > MAX_CANDIDATES) {
            throw new IllegalArgumentException("candidate count exceeds the 64-candidate mask bound: " + source.size());
        }
        final EnumSet<TextCharsetCandidate> seen = EnumSet.noneOf(TextCharsetCandidate.class);
        final ArrayList<TextCharsetCandidate> copied = new ArrayList<>(source.size());
        for (TextCharsetCandidate candidate : source) {
            final TextCharsetCandidate checked = Objects.requireNonNull(candidate, "candidate");
            if (!seen.add(checked)) {
                throw new IllegalArgumentException("duplicate charset candidate: " + checked.stableName());
            }
            copied.add(checked);
        }
        return copied;
    }

    private static int[] buildProfileIndexByOrdinal(final TextCharsetCandidate[] candidates) {
        final int[] indexes = new int[TextCharsetCandidate.values().length];
        for (int index = 0; index < indexes.length; index++) {
            indexes[index] = -1;
        }
        for (int index = 0; index < candidates.length; index++) {
            indexes[candidates[index].ordinal()] = index;
        }
        return indexes;
    }

    private void buildSingleByteTables() {
        for (int profileIndex = 0; profileIndex < this.candidateArray.length; profileIndex++) {
            final TextCharsetCandidate candidate = this.candidateArray[profileIndex];
            if (!candidate.isUtf8()) {
                buildSingleByteTable(candidate, profileIndex);
            }
        }
    }

    private void buildSingleByteTable(final TextCharsetCandidate candidate, final int profileIndex) {
        final CharsetDecoder decoder = candidate.charset()
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        final ByteBuffer input = ByteBuffer.allocate(1);
        final CharBuffer output = CharBuffer.allocate(2);
        for (int byteValue = 0; byteValue <= 0xFF; byteValue++) {
            final int tableIndex = (byteValue * this.candidateArray.length) + profileIndex;
            input.clear();
            output.clear();
            input.put((byte) byteValue);
            input.flip();
            decoder.reset();
            CoderResult result = decoder.decode(input, output, true);
            if (!result.isError()) {
                result = decoder.flush(output);
            }
            if (!result.isError() && output.position() == 1) {
                this.byteValidByByteThenCandidate[tableIndex] = true;
                this.decodedCharsByByteThenCandidate[tableIndex] = output.get(0);
            }
        }
    }
}
