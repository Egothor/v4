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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Mutable byte-oriented tracker for configured charset candidates.
 *
 * <p>The tracker accepts raw bytes one at a time or in caller-supplied chunks, updates a compact
 * active-candidate mask, maintains deterministic heuristic scores, and produces immutable
 * snapshots. It validates UTF-8 incrementally across chunk boundaries and scores configured
 * single-byte candidates through setup-time JDK charset tables owned by the immutable
 * {@link TextCharsetDetectionProfile}.</p>
 *
 * <p>Instances are mutable and not thread-safe. A caller may use one tracker per producer attempt,
 * parser run, or byte stream. The tracker does not remember which charsets a producer has already
 * tried, does not select a final charset, does not decide restart timing, and does not own source
 * buffering or parser lifecycle.</p>
 *
 * <p>For {@code n} input bytes and {@code c} configured candidates, input processing takes
 * at most {@code O(n * c)} time. Ordinary byte processing uses reusable primitive state.
 * Diagnostic events can allocate objects. Candidate state uses {@code O(c)} space, with
 * additional retained storage bounded by the profile's diagnostic limit.
 * Ranking the candidates for a snapshot takes {@code O(c * c)} time and {@code O(c)}
 * auxiliary space. Snapshot creation also copies the retained diagnostics.</p>
 *
 * <p>ASCII-only input keeps multiple candidates plausible and remains ambiguous unless the
 * configured profile itself contains only one still-active candidate.</p>
 */
public final class TextCharsetCandidateTracker {

    private static final int ASCII_CONTROL_PENALTY = 80;
    private static final int C1_CONTROL_PENALTY = 120;
    private static final int REPLACEMENT_PENALTY = 300;
    private static final int CE_LETTER_SCORE = 75;
    private static final int LATIN_EXTENDED_SCORE = 24;
    private static final int UTF8_MULTIBYTE_SCORE = 45;
    private static final int MOJIBAKE_LEAD_PENALTY = 24;
    private static final int MOJIBAKE_PAIR_PENALTY = 180;
    private static final int ELIMINATION_PENALTY = 10_000;

    private final TextCharsetDetectionProfile profile;
    private final int[] scores;
    private final char[] previousChars;
    private final ArrayList<TextCharsetDiagnostic> diagnostics;
    private long activeMaskBits;
    private long consumedByteCount;
    private int nonAsciiByteCount;
    private int discardedDiagnosticCount;
    private boolean diagnosticLimitRecorded;
    private boolean noActiveDiagnosticRecorded;
    private boolean finished;
    private int utf8Remaining;
    private int utf8ContinuationMin;
    private int utf8ContinuationMax;
    private int utf8CodePoint;
    private long utf8SequenceStartOffset;

    /**
     * Creates a tracker using the default detection profile.
     */
    public TextCharsetCandidateTracker() {
        this(TextCharsetDetectionProfile.defaults());
    }

    /**
     * Creates a tracker using the supplied immutable detection profile.
     *
     * @param profile detection profile
     * @throws NullPointerException if {@code profile} is {@code null}
     */
    public TextCharsetCandidateTracker(final TextCharsetDetectionProfile profile) {
        this.profile = Objects.requireNonNull(profile, "profile");
        this.scores = new int[profile.candidateCount()];
        this.previousChars = new char[profile.candidateCount()];
        this.diagnostics = new ArrayList<>(Math.min(profile.maxDiagnostics(), 8));
        this.activeMaskBits = profile.initialMask().bits();
        this.utf8SequenceStartOffset = TextCharsetDiagnostic.UNKNOWN_BYTE_OFFSET;
    }

    /**
     * Accepts one observed byte.
     *
     * @param value byte value to observe
     * @throws IllegalStateException if end of input was already finalized
     */
    public void accept(final byte value) {
        requireOpen();
        final long byteOffset = this.consumedByteCount;
        final int unsignedByte = value & 0xFF;
        if (unsignedByte < 0x80) {
            acceptAscii(unsignedByte);
        } else {
            this.nonAsciiByteCount++;
            acceptNonAscii(unsignedByte);
        }
        recordNoActiveIfNeeded(byteOffset);
        this.consumedByteCount++;
    }

    /**
     * Accepts a byte array range.
     *
     * <p>The method validates the range before processing and does not retain the supplied array.
     * Candidate elimination and other diagnostic events can allocate diagnostic objects.</p>
     *
     * @param bytes source byte array
     * @param offset first byte offset
     * @param length number of bytes to process
     * @throws NullPointerException if {@code bytes} is {@code null}
     * @throws IndexOutOfBoundsException if the range is outside the array
     * @throws IllegalStateException if end of input was already finalized
     */
    public void accept(final byte[] bytes, final int offset, final int length) {
        Objects.checkFromIndexSize(offset, length, Objects.requireNonNull(bytes, "bytes").length);
        requireOpen();
        final int end = offset + length;
        for (int index = offset; index < end; index++) {
            accept(bytes[index]);
        }
    }

    /**
     * Accepts all remaining bytes from a byte buffer without changing the buffer position.
     *
     * <p>The method reads bytes from {@link ByteBuffer#position()} inclusive to
     * {@link ByteBuffer#limit()} exclusive by absolute index. It does not retain the buffer and
     * performs no I/O.</p>
     *
     * @param bytes source byte buffer
     * @throws NullPointerException if {@code bytes} is {@code null}
     * @throws IllegalStateException if end of input was already finalized
     */
    public void accept(final ByteBuffer bytes) {
        final ByteBuffer source = Objects.requireNonNull(bytes, "bytes");
        requireOpen();
        final int end = source.limit();
        for (int index = source.position(); index < end; index++) {
            accept(source.get(index));
        }
    }

    /**
     * Returns an immutable partial-input snapshot.
     *
     * <p>Incomplete UTF-8 multibyte state is retained as active in a partial snapshot. Call
     * {@link #finish()} when the caller has reached end of input and wants truncated UTF-8
     * sequences diagnosed.</p>
     *
     * @return immutable snapshot of current state
     */
    public TextCharsetDetectionSnapshot snapshot() {
        return createSnapshot(this.finished);
    }

    /**
     * Finalizes end-of-input state and returns an immutable snapshot.
     *
     * <p>Calling this method is not a producer restart decision. It only tells the tracker that no
     * more bytes are available, allowing incomplete UTF-8 multibyte sequences to eliminate UTF-8 and
     * produce a bounded diagnostic. The method is idempotent.</p>
     *
     * @return immutable finalized snapshot
     */
    public TextCharsetDetectionSnapshot finish() {
        if (!this.finished) {
            if (this.utf8Remaining != 0 && isActive(TextCharsetCandidate.UTF_8)) {
                eliminateCandidate(
                        TextCharsetCandidate.UTF_8,
                        TextCharsetDiagnosticCode.INCOMPLETE_UTF8_SEQUENCE,
                        this.utf8SequenceStartOffset,
                        "UTF-8 ended with an incomplete multibyte sequence.");
            }
            this.finished = true;
            recordNoActiveIfNeeded(TextCharsetDiagnostic.UNKNOWN_BYTE_OFFSET);
        }
        return createSnapshot(true);
    }

    /**
     * Returns the active candidate mask for the current partial-input state.
     *
     * @return active candidate mask
     */
    public TextCharsetCandidateMask activeMask() {
        return new TextCharsetCandidateMask(this.activeMaskBits);
    }

    /**
     * Returns whether the supplied candidate remains active.
     *
     * @param candidate candidate to inspect
     * @return {@code true} if the candidate is configured and still active
     * @throws NullPointerException if {@code candidate} is {@code null}
     */
    public boolean isActive(final TextCharsetCandidate candidate) {
        final TextCharsetCandidate checkedCandidate = Objects.requireNonNull(candidate, "candidate");
        return this.profile.contains(checkedCandidate)
                && (this.activeMaskBits & TextCharsetCandidateMask.bit(checkedCandidate)) != 0L;
    }

    /**
     * Returns the current deterministic score for a configured candidate.
     *
     * @param candidate candidate to inspect
     * @return heuristic score
     * @throws NullPointerException if {@code candidate} is {@code null}
     * @throws IllegalArgumentException if the candidate is not configured in the profile
     */
    public int score(final TextCharsetCandidate candidate) {
        final int profileIndex = requireProfileIndex(candidate);
        return this.scores[profileIndex];
    }

    /**
     * Returns whether the current partial-input state is ambiguous.
     *
     * <p>The method reports ASCII-only ambiguity and score ties. It does not finalize incomplete
     * UTF-8 state; use {@link #finish()} when the caller has reached end of input.</p>
     *
     * @return {@code true} if the current evidence has no unique active best candidate
     */
    public boolean isAmbiguous() {
        return computeAmbiguous(this.activeMaskBits);
    }

    /**
     * Returns the unique best candidate for the current partial-input state when evidence is
     * sufficient.
     *
     * @return unique best candidate, or empty when ambiguous or no candidate is active
     */
    public Optional<TextCharsetCandidate> bestCandidate() {
        if (isAmbiguous() || this.activeMaskBits == 0L) {
            return Optional.empty();
        }
        final int bestIndex = bestActiveProfileIndex(this.activeMaskBits);
        if (bestIndex < 0) {
            return Optional.empty();
        }
        return Optional.of(this.profile.candidateAt(bestIndex));
    }

    private void acceptAscii(final int unsignedByte) {
        updateUtf8Ascii();
        if (isDisallowedAsciiControl(unsignedByte)) {
            penalizeActive(ASCII_CONTROL_PENALTY);
        }
    }

    private void acceptNonAscii(final int unsignedByte) {
        updateUtf8NonAscii(unsignedByte);
        for (int profileIndex = 0; profileIndex < this.profile.candidateCount(); profileIndex++) {
            final TextCharsetCandidate candidate = this.profile.candidateAt(profileIndex);
            if (candidate.isUtf8() || !isActive(candidate)) {
                continue;
            }
            if (!this.profile.validSingleByte(unsignedByte, profileIndex)) {
                eliminateCandidate(
                        candidate,
                        TextCharsetDiagnosticCode.CANDIDATE_ELIMINATED,
                        this.consumedByteCount,
                        "Candidate has no defined mapping for the observed byte.");
                continue;
            }
            final char decoded = this.profile.decodedSingleByte(unsignedByte, profileIndex);
            addScore(profileIndex, scoreDecodedChar(decoded));
            addScore(profileIndex, -mojibakePenalty(this.previousChars[profileIndex], decoded));
            this.previousChars[profileIndex] = decoded;
        }
    }

    private void updateUtf8Ascii() {
        if (!isActive(TextCharsetCandidate.UTF_8)) {
            return;
        }
        if (this.utf8Remaining != 0) {
            eliminateInvalidUtf8(this.consumedByteCount, "UTF-8 continuation byte was expected.");
        }
    }

    private void updateUtf8NonAscii(final int unsignedByte) {
        if (!isActive(TextCharsetCandidate.UTF_8)) {
            return;
        }
        if (this.utf8Remaining != 0) {
            updateUtf8Continuation(unsignedByte);
            return;
        }
        startUtf8Sequence(unsignedByte);
    }

    private void startUtf8Sequence(final int unsignedByte) {
        this.utf8SequenceStartOffset = this.consumedByteCount;
        if (unsignedByte >= 0xC2 && unsignedByte <= 0xDF) {
            this.utf8Remaining = 1;
            this.utf8CodePoint = unsignedByte & 0x1F;
            this.utf8ContinuationMin = 0x80;
            this.utf8ContinuationMax = 0xBF;
        } else if (unsignedByte == 0xE0) {
            startThreeByteUtf8(unsignedByte, 0xA0, 0xBF);
        } else if (unsignedByte >= 0xE1 && unsignedByte <= 0xEC) {
            startThreeByteUtf8(unsignedByte, 0x80, 0xBF);
        } else if (unsignedByte == 0xED) {
            startThreeByteUtf8(unsignedByte, 0x80, 0x9F);
        } else if (unsignedByte >= 0xEE && unsignedByte <= 0xEF) {
            startThreeByteUtf8(unsignedByte, 0x80, 0xBF);
        } else if (unsignedByte == 0xF0) {
            startFourByteUtf8(unsignedByte, 0x90, 0xBF);
        } else if (unsignedByte >= 0xF1 && unsignedByte <= 0xF3) {
            startFourByteUtf8(unsignedByte, 0x80, 0xBF);
        } else if (unsignedByte == 0xF4) {
            startFourByteUtf8(unsignedByte, 0x80, 0x8F);
        } else {
            eliminateInvalidUtf8(this.consumedByteCount, "Observed byte cannot start a valid UTF-8 sequence.");
        }
    }

    private void startThreeByteUtf8(
            final int unsignedByte,
            final int continuationMin,
            final int continuationMax) {
        this.utf8Remaining = 2;
        this.utf8CodePoint = unsignedByte & 0x0F;
        this.utf8ContinuationMin = continuationMin;
        this.utf8ContinuationMax = continuationMax;
    }

    private void startFourByteUtf8(
            final int unsignedByte,
            final int continuationMin,
            final int continuationMax) {
        this.utf8Remaining = 3;
        this.utf8CodePoint = unsignedByte & 0x07;
        this.utf8ContinuationMin = continuationMin;
        this.utf8ContinuationMax = continuationMax;
    }

    private void updateUtf8Continuation(final int unsignedByte) {
        if (unsignedByte < this.utf8ContinuationMin || unsignedByte > this.utf8ContinuationMax) {
            eliminateInvalidUtf8(this.consumedByteCount, "Observed byte is not a valid UTF-8 continuation.");
            return;
        }
        this.utf8CodePoint = (this.utf8CodePoint << 6) | (unsignedByte & 0x3F);
        this.utf8Remaining--;
        this.utf8ContinuationMin = 0x80;
        this.utf8ContinuationMax = 0xBF;
        if (this.utf8Remaining == 0) {
            final int profileIndex = this.profile.profileIndex(TextCharsetCandidate.UTF_8);
            if (profileIndex >= 0) {
                addScore(profileIndex, UTF8_MULTIBYTE_SCORE + scoreCodePoint(this.utf8CodePoint));
            }
            this.utf8CodePoint = 0;
            this.utf8SequenceStartOffset = TextCharsetDiagnostic.UNKNOWN_BYTE_OFFSET;
        }
    }

    private void eliminateInvalidUtf8(final long byteOffset, final String message) {
        this.utf8Remaining = 0;
        this.utf8CodePoint = 0;
        this.utf8ContinuationMin = 0;
        this.utf8ContinuationMax = 0;
        this.utf8SequenceStartOffset = TextCharsetDiagnostic.UNKNOWN_BYTE_OFFSET;
        eliminateCandidate(TextCharsetCandidate.UTF_8, TextCharsetDiagnosticCode.INVALID_UTF8_SEQUENCE, byteOffset, message);
    }

    private void eliminateCandidate(
            final TextCharsetCandidate candidate,
            final TextCharsetDiagnosticCode code,
            final long byteOffset,
            final String message) {
        final long bit = TextCharsetCandidateMask.bit(candidate);
        if ((this.activeMaskBits & bit) == 0L) {
            return;
        }
        this.activeMaskBits &= ~bit;
        final int profileIndex = this.profile.profileIndex(candidate);
        if (profileIndex >= 0) {
            addScore(profileIndex, -ELIMINATION_PENALTY);
        }
        addDiagnostic(new TextCharsetDiagnostic(code, candidate.stableName(), byteOffset, message));
    }

    private void addDiagnostic(final TextCharsetDiagnostic diagnostic) {
        if (this.diagnostics.size() < this.profile.maxDiagnostics()) {
            this.diagnostics.add(diagnostic);
            return;
        }
        this.discardedDiagnosticCount++;
        if (!this.diagnosticLimitRecorded) {
            this.diagnostics.set(this.profile.maxDiagnostics() - 1, diagnosticLimitDiagnostic());
            this.diagnosticLimitRecorded = true;
        }
    }

    private static boolean containsDiagnosticCode(
            final List<TextCharsetDiagnostic> diagnostics,
            final TextCharsetDiagnosticCode code) {
        for (TextCharsetDiagnostic diagnostic : diagnostics) {
            if (diagnostic.code() == code) {
                return true;
            }
        }
        return false;
    }

    private static TextCharsetDiagnostic diagnosticLimitDiagnostic() {
        return new TextCharsetDiagnostic(
                TextCharsetDiagnosticCode.DIAGNOSTIC_LIMIT_REACHED,
                "",
                TextCharsetDiagnostic.UNKNOWN_BYTE_OFFSET,
                "Additional charset diagnostics were discarded because the configured limit was reached.");
    }

    private record SnapshotDiagnostics(
            List<TextCharsetDiagnostic> diagnostics,
            int discardedDiagnosticCount) {
    }

    private void recordNoActiveIfNeeded(final long byteOffset) {
        if (this.activeMaskBits == 0L && !this.noActiveDiagnosticRecorded) {
            addDiagnostic(new TextCharsetDiagnostic(
                    TextCharsetDiagnosticCode.NO_ACTIVE_CANDIDATES,
                    "",
                    byteOffset,
                    "All configured charset candidates were eliminated."));
            this.noActiveDiagnosticRecorded = true;
        }
    }

    private TextCharsetDetectionSnapshot createSnapshot(final boolean endOfInput) {
        final SnapshotDiagnostics snapshotDiagnostics = snapshotDiagnostics();
        return new TextCharsetDetectionSnapshot(
                this.profile,
                new TextCharsetCandidateMask(this.activeMaskBits),
                candidateScores(),
                computeAmbiguous(this.activeMaskBits),
                this.consumedByteCount,
                endOfInput,
                snapshotDiagnostics.diagnostics(),
                snapshotDiagnostics.discardedDiagnosticCount());
    }

    private SnapshotDiagnostics snapshotDiagnostics() {
        final ArrayList<TextCharsetDiagnostic> snapshotDiagnostics = new ArrayList<>(this.diagnostics);
        int snapshotDiscardedDiagnosticCount = this.discardedDiagnosticCount;
        if (computeAmbiguous(this.activeMaskBits)) {
            final TextCharsetDiagnostic diagnostic = new TextCharsetDiagnostic(
                    TextCharsetDiagnosticCode.AMBIGUOUS_INPUT,
                    "",
                    TextCharsetDiagnostic.UNKNOWN_BYTE_OFFSET,
                    "Observed bytes do not provide a unique charset candidate.");
            if (!snapshotDiagnostics.contains(diagnostic)) {
                if (snapshotDiagnostics.size() < this.profile.maxDiagnostics()) {
                    snapshotDiagnostics.add(diagnostic);
                } else {
                    snapshotDiscardedDiagnosticCount++;
                    if (!containsDiagnosticCode(snapshotDiagnostics, TextCharsetDiagnosticCode.DIAGNOSTIC_LIMIT_REACHED)) {
                        snapshotDiagnostics.set(this.profile.maxDiagnostics() - 1, diagnosticLimitDiagnostic());
                    }
                }
            }
        }
        return new SnapshotDiagnostics(List.copyOf(snapshotDiagnostics), snapshotDiscardedDiagnosticCount);
    }

    private List<TextCharsetCandidateScore> candidateScores() {
        final int candidateCount = this.profile.candidateCount();
        final int[] ranks = new int[candidateCount];
        final boolean[] assigned = new boolean[candidateCount];
        for (int rank = 1; rank <= candidateCount; rank++) {
            int bestIndex = -1;
            for (int index = 0; index < candidateCount; index++) {
                if (assigned[index]) {
                    continue;
                }
                if (bestIndex < 0 || compareForRank(index, bestIndex) < 0) {
                    bestIndex = index;
                }
            }
            assigned[bestIndex] = true;
            ranks[bestIndex] = rank;
        }
        final ArrayList<TextCharsetCandidateScore> result = new ArrayList<>(candidateCount);
        for (int index = 0; index < candidateCount; index++) {
            final TextCharsetCandidate candidate = this.profile.candidateAt(index);
            result.add(new TextCharsetCandidateScore(candidate, isActive(candidate), this.scores[index], ranks[index]));
        }
        return result;
    }

    private int compareForRank(final int leftIndex, final int rightIndex) {
        final boolean leftActive = isActive(this.profile.candidateAt(leftIndex));
        final boolean rightActive = isActive(this.profile.candidateAt(rightIndex));
        if (leftActive != rightActive) {
            return leftActive ? -1 : 1;
        }
        if (this.scores[leftIndex] != this.scores[rightIndex]) {
            return Integer.compare(this.scores[rightIndex], this.scores[leftIndex]);
        }
        return Integer.compare(leftIndex, rightIndex);
    }

    private int bestActiveProfileIndex(final long maskBits) {
        int bestIndex = -1;
        for (int index = 0; index < this.profile.candidateCount(); index++) {
            final TextCharsetCandidate candidate = this.profile.candidateAt(index);
            if ((maskBits & TextCharsetCandidateMask.bit(candidate)) == 0L) {
                continue;
            }
            if (bestIndex < 0 || this.scores[index] > this.scores[bestIndex]) {
                bestIndex = index;
            }
        }
        return bestIndex;
    }

    private boolean computeAmbiguous(final long maskBits) {
        final int activeCount = Long.bitCount(maskBits);
        if (activeCount == 0) {
            return false;
        }
        if (activeCount == 1) {
            return false;
        }
        if (this.nonAsciiByteCount == 0) {
            return true;
        }
        final int bestIndex = bestActiveProfileIndex(maskBits);
        if (bestIndex < 0) {
            return false;
        }
        int bestScoreCount = 0;
        for (int index = 0; index < this.profile.candidateCount(); index++) {
            final TextCharsetCandidate candidate = this.profile.candidateAt(index);
            if ((maskBits & TextCharsetCandidateMask.bit(candidate)) != 0L
                    && this.scores[index] == this.scores[bestIndex]) {
                bestScoreCount++;
            }
        }
        return bestScoreCount != 1;
    }

    private void penalizeActive(final int penalty) {
        for (int index = 0; index < this.profile.candidateCount(); index++) {
            if (isActive(this.profile.candidateAt(index))) {
                addScore(index, -penalty);
            }
        }
    }

    private void addScore(final int profileIndex, final int delta) {
        this.scores[profileIndex] = saturatedScore(this.scores[profileIndex], delta);
    }

    static int saturatedScore(final int currentScore, final int delta) {
        final long score = (long) currentScore + delta;
        if (score > TextCharsetCandidateScore.MAX_SCORE) {
            return TextCharsetCandidateScore.MAX_SCORE;
        }
        if (score < TextCharsetCandidateScore.MIN_SCORE) {
            return TextCharsetCandidateScore.MIN_SCORE;
        }
        return (int) score;
    }

    private int requireProfileIndex(final TextCharsetCandidate candidate) {
        final TextCharsetCandidate checkedCandidate = Objects.requireNonNull(candidate, "candidate");
        final int profileIndex = this.profile.profileIndex(checkedCandidate);
        if (profileIndex < 0) {
            throw new IllegalArgumentException("candidate is not part of the profile: " + checkedCandidate.stableName());
        }
        return profileIndex;
    }

    private void requireOpen() {
        if (this.finished) {
            throw new IllegalStateException("tracker has already been finalized at end of input.");
        }
    }

    private static boolean isDisallowedAsciiControl(final int unsignedByte) {
        return unsignedByte < 0x20 && unsignedByte != '\t' && unsignedByte != '\n' && unsignedByte != '\r';
    }

    private static int scoreDecodedChar(final char decoded) {
        if (decoded == '\uFFFD') {
            return -REPLACEMENT_PENALTY;
        }
        if (decoded < 0x20 && decoded != '\t' && decoded != '\n' && decoded != '\r') {
            return -ASCII_CONTROL_PENALTY;
        }
        if (decoded >= 0x80 && decoded <= 0x9F) {
            return -C1_CONTROL_PENALTY;
        }
        if (isCentralEuropeanLetter(decoded)) {
            return CE_LETTER_SCORE;
        }
        if (isLatinExtended(decoded)) {
            return LATIN_EXTENDED_SCORE;
        }
        if (isMojibakeLead(decoded)) {
            return -MOJIBAKE_LEAD_PENALTY;
        }
        return 0;
    }

    private static int scoreCodePoint(final int codePoint) {
        if (isCentralEuropeanCodePoint(codePoint)) {
            return CE_LETTER_SCORE;
        }
        if ((codePoint >= 0x0100 && codePoint <= 0x024F) || (codePoint >= 0x1E00 && codePoint <= 0x1EFF)) {
            return LATIN_EXTENDED_SCORE;
        }
        return 0;
    }

    private static int mojibakePenalty(final char previous, final char current) {
        if (isMojibakeLead(previous) && (isCentralEuropeanLetter(current) || isMojibakeTrail(current))) {
            return MOJIBAKE_PAIR_PENALTY;
        }
        return 0;
    }

    private static boolean isMojibakeLead(final char ch) {
        return ch == 'Ã' || ch == 'Ä' || ch == 'Å' || ch == 'Â' || ch == 'Ă' || ch == 'Ĺ';
    }

    private static boolean isMojibakeTrail(final char ch) {
        return ch == '¡' || ch == '©' || ch == '«' || ch == '­' || ch == '³' || ch == 'º'
                || ch == '½' || ch == '¾' || ch == '™' || ch == 'ˇ' || ch == '˘' || ch == '°';
    }

    private static boolean isLatinExtended(final char ch) {
        return (ch >= 0x0100 && ch <= 0x024F) || (ch >= 0x1E00 && ch <= 0x1EFF);
    }

    private static boolean isCentralEuropeanLetter(final char ch) {
        return isCentralEuropeanCodePoint(ch);
    }

    private static boolean isCentralEuropeanCodePoint(final int codePoint) {
        return switch (codePoint) {
            case 'Á', 'Ä', 'Č', 'Ď', 'É', 'Ě', 'Í', 'Ĺ', 'Ľ', 'Ł', 'Ń', 'Ó', 'Ö', 'Ő', 'Ŕ',
                    'Ř', 'Ś', 'Š', 'Ť', 'Ú', 'Ů', 'Ü', 'Ű', 'Ý', 'Ź', 'Ż', 'Ž',
                    'á', 'ä', 'č', 'ď', 'é', 'ě', 'í', 'ĺ', 'ľ', 'ł', 'ń', 'ó', 'ö', 'ő', 'ŕ',
                    'ř', 'ś', 'š', 'ť', 'ú', 'ů', 'ü', 'ű', 'ý', 'ź', 'ż', 'ž' -> true;
            default -> false;
        };
    }
}
