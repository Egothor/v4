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

package org.egothor.kernel.analysis.internal;

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzedTermKind;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.analysis.WeightedTokenSink;
import org.egothor.stemmer.FrequencyTrie;
import org.egothor.stemmer.PatchCommandEncoder;
import org.egothor.stemmer.WordTraversalDirection;

/**
 * Mutable token workspace used by compiled analyzer runtime stages.
 *
 * <p>This class is intentionally located in the non-exported internal package. Public callers
 * receive only an opaque workspace handle and cannot append bytes or emit arbitrary token
 * metadata through the exported API. Instances are mutable, reusable, and not thread-safe.</p>
 */
public final class AnalyzerTokenWorkspace implements FrequencyTrie.EntrySink<String> {

    private byte[] normalizedTermBytes;
    private byte[] scratchBytes;
    private byte[] alternativeTermBytes;
    private int[] alternativeOffsets;
    private int[] alternativeLengths;
    private int[] alternativeRanks;
    private long[] alternativeCounts;
    private byte[] candidateTermBytes;
    private int[] candidateOffsets;
    private int[] candidateLengths;
    private float[] candidateWeights;
    private byte[] candidateKinds;
    private byte[] outputTermBytes;
    private int[] outputOffsets;
    private int[] outputLengths;
    private float[] outputWeights;
    private byte[] outputKinds;
    private char[] radixorInputChars;
    private char[] radixorStemChars;
    private int normalizedTermLength;
    private int scratchLength;
    private int alternativeByteLength;
    private int alternativeCount;
    private int radixorInputLength;
    private int radixorMaxTokenUtf8Bytes;
    private long originalStemCount;
    private int originalStemRank;
    private int candidateByteLength;
    private int candidateCount;
    private int outputByteLength;
    private int outputCount;
    private WordTraversalDirection radixorTraversalDirection;

    /**
     * Creates a workspace with the supplied initial token-buffer capacity.
     *
     * @param initialTermCapacity initial normalized token capacity in bytes
     */
    public AnalyzerTokenWorkspace(final int initialTermCapacity) {
        this(initialTermCapacity, 0, initialTermCapacity);
    }

    /**
     * Creates a workspace with preallocated Radixor candidate storage.
     *
     * @param initialTermCapacity initial normalized token capacity in bytes
     * @param maxStemAlternatives maximum configured Radixor stem alternatives, or zero when the
     *        plan has no Radixor stage
     * @param maxTokenUtf8Bytes maximum canonical token length in UTF-8 bytes
     */
    public AnalyzerTokenWorkspace(
            final int initialTermCapacity,
            final int maxStemAlternatives,
            final int maxTokenUtf8Bytes) {
        if (maxStemAlternatives < 0) {
            throw new IllegalArgumentException("maxStemAlternatives must not be negative: " + maxStemAlternatives);
        }
        if (maxTokenUtf8Bytes <= 0) {
            throw new IllegalArgumentException("maxTokenUtf8Bytes must be positive: " + maxTokenUtf8Bytes);
        }
        final int tokenCapacity = Math.max(Math.max(16, initialTermCapacity), maxTokenUtf8Bytes);
        this.normalizedTermBytes = new byte[tokenCapacity];
        this.scratchBytes = new byte[this.normalizedTermBytes.length];
        final int alternativeByteCapacity = maxStemAlternatives == 0
                ? this.normalizedTermBytes.length
                : Math.max(this.normalizedTermBytes.length, Math.multiplyExact(maxStemAlternatives, maxTokenUtf8Bytes));
        this.alternativeTermBytes = new byte[alternativeByteCapacity];
        this.alternativeOffsets = new int[maxStemAlternatives];
        this.alternativeLengths = new int[maxStemAlternatives];
        this.alternativeRanks = new int[maxStemAlternatives];
        this.alternativeCounts = new long[maxStemAlternatives];
        final int candidateCapacity = maxStemAlternatives + 1;
        final int candidateByteCapacity = Math.max(
                this.normalizedTermBytes.length,
                Math.multiplyExact(candidateCapacity, maxTokenUtf8Bytes));
        this.candidateTermBytes = new byte[candidateByteCapacity];
        this.candidateOffsets = new int[candidateCapacity];
        this.candidateLengths = new int[candidateCapacity];
        this.candidateWeights = new float[candidateCapacity];
        this.candidateKinds = new byte[candidateCapacity];
        this.outputTermBytes = new byte[candidateByteCapacity];
        this.outputOffsets = new int[candidateCapacity];
        this.outputLengths = new int[candidateCapacity];
        this.outputWeights = new float[candidateCapacity];
        this.outputKinds = new byte[candidateCapacity];
        this.radixorInputChars = new char[tokenCapacity];
        this.radixorStemChars = new char[tokenCapacity];
    }

    /**
     * Clears buffered token state while retaining allocated arrays.
     */
    public void clear() {
        this.normalizedTermLength = 0;
        this.scratchLength = 0;
        this.alternativeByteLength = 0;
        this.alternativeCount = 0;
        this.originalStemCount = 0L;
        this.originalStemRank = Integer.MAX_VALUE;
        this.candidateByteLength = 0;
        this.candidateCount = 0;
        this.outputByteLength = 0;
        this.outputCount = 0;
        this.radixorInputLength = 0;
        this.radixorMaxTokenUtf8Bytes = 0;
        this.radixorTraversalDirection = WordTraversalDirection.FORWARD;
    }

    boolean hasNormalizedTerm() {
        return this.normalizedTermLength > 0;
    }

    void resetNormalizedTerm() {
        this.normalizedTermLength = 0;
        this.scratchLength = 0;
        this.alternativeByteLength = 0;
        this.alternativeCount = 0;
        this.originalStemCount = 0L;
        this.originalStemRank = Integer.MAX_VALUE;
        this.candidateByteLength = 0;
        this.candidateCount = 0;
        this.outputByteLength = 0;
        this.outputCount = 0;
        this.radixorInputLength = 0;
        this.radixorMaxTokenUtf8Bytes = 0;
        this.radixorTraversalDirection = WordTraversalDirection.FORWARD;
    }

    void appendByte(final int value, final int maxLength) {
        ensureAppendCapacity(1, maxLength);
        this.normalizedTermBytes[this.normalizedTermLength] = (byte) value;
        this.normalizedTermLength++;
    }

    void appendUtf8(final int codePoint, final int maxLength) {
        if (codePoint <= 0x7f) {
            appendByte(codePoint, maxLength);
        } else if (codePoint <= 0x7ff) {
            ensureAppendCapacity(2, maxLength);
            this.normalizedTermBytes[this.normalizedTermLength] = (byte) (0xc0 | (codePoint >>> 6));
            this.normalizedTermBytes[this.normalizedTermLength + 1] = (byte) (0x80 | (codePoint & 0x3f));
            this.normalizedTermLength += 2;
        } else if (codePoint <= 0xffff) {
            ensureAppendCapacity(3, maxLength);
            this.normalizedTermBytes[this.normalizedTermLength] = (byte) (0xe0 | (codePoint >>> 12));
            this.normalizedTermBytes[this.normalizedTermLength + 1] =
                    (byte) (0x80 | ((codePoint >>> 6) & 0x3f));
            this.normalizedTermBytes[this.normalizedTermLength + 2] = (byte) (0x80 | (codePoint & 0x3f));
            this.normalizedTermLength += 3;
        } else {
            ensureAppendCapacity(4, maxLength);
            this.normalizedTermBytes[this.normalizedTermLength] = (byte) (0xf0 | (codePoint >>> 18));
            this.normalizedTermBytes[this.normalizedTermLength + 1] =
                    (byte) (0x80 | ((codePoint >>> 12) & 0x3f));
            this.normalizedTermBytes[this.normalizedTermLength + 2] =
                    (byte) (0x80 | ((codePoint >>> 6) & 0x3f));
            this.normalizedTermBytes[this.normalizedTermLength + 3] = (byte) (0x80 | (codePoint & 0x3f));
            this.normalizedTermLength += 4;
        }
    }

    void lowercaseNormalizedTerm(final int maxLength) {
        this.scratchLength = 0;
        int index = 0;
        while (index < this.normalizedTermLength) {
            final int codePoint = decodeCodePoint(this.normalizedTermBytes, index);
            final int normalized = LowercaseFilter.normalize(codePoint, true);
            appendScratchUtf8(normalized, maxLength);
            index += utf8Length(codePoint);
        }
        final byte[] previousTermBytes = this.normalizedTermBytes;
        this.normalizedTermBytes = this.scratchBytes;
        this.scratchBytes = previousTermBytes;
        this.normalizedTermLength = this.scratchLength;
        this.scratchLength = 0;
    }

    boolean matchesStoplist(final StoplistTable stoplistTable) {
        return stoplistTable.contains(this.normalizedTermBytes, 0, this.normalizedTermLength);
    }

    int copyNormalizedTermToRadixorInput(final int maxCharLength) {
        int inputLength = 0;
        int index = 0;
        while (index < this.normalizedTermLength) {
            final int codePoint = decodeCodePoint(this.normalizedTermBytes, index);
            if (codePoint > 0x7f) {
                throw new IllegalArgumentException(
                        "G2d RADIXOR_STEM accepts only ASCII tokens until Locale.ROOT "
                                + "lowercase equivalence is implemented.");
            }
            final int charCount = Character.charCount(codePoint);
            final int required = Math.addExact(inputLength, charCount);
            if (required > maxCharLength) {
                throw new IllegalArgumentException(
                        "Radixor input exceeds configured token character capacity: "
                                + required + " > " + maxCharLength);
            }
            ensureRadixorInputCapacity(required);
            if (charCount == 1) {
                this.radixorInputChars[inputLength] = (char) codePoint;
            } else {
                this.radixorInputChars[inputLength] = Character.highSurrogate(codePoint);
                this.radixorInputChars[inputLength + 1] = Character.lowSurrogate(codePoint);
            }
            inputLength = required;
            index += utf8Length(codePoint);
        }
        return inputLength;
    }

    void beginRadixorAlternatives(final int maxStemAlternatives) {
        ensureAlternativeCapacity(maxStemAlternatives);
        this.alternativeByteLength = 0;
        this.alternativeCount = 0;
        this.originalStemCount = 0L;
        this.originalStemRank = Integer.MAX_VALUE;
        this.radixorInputLength = 0;
        this.radixorMaxTokenUtf8Bytes = 0;
        this.radixorTraversalDirection = WordTraversalDirection.FORWARD;
    }

    int collectRadixorPatches(
            final FrequencyTrie<String> trie,
            final int inputLength,
            final WordTraversalDirection traversalDirection,
            final int maxTokenUtf8Bytes,
            final int maxStemAlternatives) {
        Objects.requireNonNull(trie, "trie");
        beginRadixorPatchCollection(inputLength, traversalDirection, maxTokenUtf8Bytes, maxStemAlternatives);
        if (maxStemAlternatives == 1) {
            return trie.getFirstNormalized(
                    this.radixorInputChars,
                    0,
                    inputLength,
                    this) ? 1 : 0;
        }
        return trie.getAllNormalized(
                this.radixorInputChars,
                0,
                inputLength,
                this,
                maxStemAlternatives);
    }

    void beginRadixorPatchCollection(
            final int inputLength,
            final WordTraversalDirection traversalDirection,
            final int maxTokenUtf8Bytes,
            final int maxStemAlternatives) {
        beginRadixorAlternatives(maxStemAlternatives);
        this.radixorInputLength = inputLength;
        this.radixorTraversalDirection = Objects.requireNonNull(traversalDirection, "traversalDirection");
        this.radixorMaxTokenUtf8Bytes = maxTokenUtf8Bytes;
    }

    @Override
    public boolean accept(final String patchCommand, final int count, final int rank) {
        Objects.requireNonNull(patchCommand, "patchCommand");
        ensureRadixorStemCapacity(this.radixorMaxTokenUtf8Bytes);
        final int producedLength = PatchCommandEncoder.applyTo(
                this.radixorInputChars,
                0,
                this.radixorInputLength,
                patchCommand,
                this.radixorTraversalDirection,
                this.radixorStemChars,
                0,
                this.radixorStemChars.length);
        if (producedLength == PatchCommandEncoder.APPLY_INSUFFICIENT_CAPACITY) {
            throw new IllegalArgumentException("Radixor stem output exceeds maxTokenUtf8Bytes.");
        }
        addRadixorStem(this.radixorStemChars, producedLength, count, rank, this.radixorMaxTokenUtf8Bytes);
        return true;
    }

    void addRadixorStem(
            final char[] stemChars,
            final int stemLength,
            final int count,
            final int rank,
            final int maxTokenUtf8Bytes) {
        if (count <= 0) {
            throw new IllegalArgumentException("Radixor stem count must be positive: " + count);
        }
        final int stemByteLength = encodeCharsToScratch(stemChars, stemLength, maxTokenUtf8Bytes);
        if (byteSlicesEqual(this.scratchBytes, 0, stemByteLength, this.normalizedTermBytes, 0, this.normalizedTermLength)) {
            this.originalStemCount = Math.addExact(this.originalStemCount, count);
            this.originalStemRank = Math.min(this.originalStemRank, rank);
            return;
        }
        for (int index = 0; index < this.alternativeCount; index++) {
            final int offset = this.alternativeOffsets[index];
            final int length = this.alternativeLengths[index];
            if (byteSlicesEqual(this.scratchBytes, 0, stemByteLength, this.alternativeTermBytes, offset, length)) {
                this.alternativeCounts[index] = Math.addExact(this.alternativeCounts[index], count);
                this.alternativeRanks[index] = Math.min(this.alternativeRanks[index], rank);
                return;
            }
        }
        if (this.alternativeCount == this.alternativeOffsets.length) {
            throw new IllegalArgumentException("Radixor emitted more stem alternatives than the configured maximum.");
        }
        ensureAlternativeByteCapacity(stemByteLength);
        final int offset = this.alternativeByteLength;
        System.arraycopy(this.scratchBytes, 0, this.alternativeTermBytes, offset, stemByteLength);
        this.alternativeOffsets[this.alternativeCount] = offset;
        this.alternativeLengths[this.alternativeCount] = stemByteLength;
        this.alternativeCounts[this.alternativeCount] = count;
        this.alternativeRanks[this.alternativeCount] = rank;
        this.alternativeByteLength += stemByteLength;
        this.alternativeCount++;
    }

    void sortRadixorAlternatives() {
        for (int index = 1; index < this.alternativeCount; index++) {
            final int offset = this.alternativeOffsets[index];
            final int length = this.alternativeLengths[index];
            final long count = this.alternativeCounts[index];
            final int rank = this.alternativeRanks[index];
            int insertion = index - 1;
            while (insertion >= 0 && compareAlternativeToValues(insertion, offset, length, count, rank) > 0) {
                this.alternativeOffsets[insertion + 1] = this.alternativeOffsets[insertion];
                this.alternativeLengths[insertion + 1] = this.alternativeLengths[insertion];
                this.alternativeCounts[insertion + 1] = this.alternativeCounts[insertion];
                this.alternativeRanks[insertion + 1] = this.alternativeRanks[insertion];
                insertion--;
            }
            this.alternativeOffsets[insertion + 1] = offset;
            this.alternativeLengths[insertion + 1] = length;
            this.alternativeCounts[insertion + 1] = count;
            this.alternativeRanks[insertion + 1] = rank;
        }
    }

    void emitRadixorOrOriginal(
            final WeightedTokenSink sink,
            final int fieldId,
            final AnalyzerId analyzerId,
            final int position,
            final TokenZoneKind zoneKind,
            final float effectiveWeight,
            final int sourceTokenOrdinal,
            final float originalShare,
            final float stemShare) {
        if (this.originalStemCount == 0L && this.alternativeCount == 0) {
            emitOriginal(sink, fieldId, analyzerId, position, zoneKind, effectiveWeight, sourceTokenOrdinal);
            return;
        }
        long totalStemCount = this.originalStemCount;
        for (int index = 0; index < this.alternativeCount; index++) {
            totalStemCount = Math.addExact(totalStemCount, this.alternativeCounts[index]);
        }
        final int emittedCount = this.alternativeCount + 1;
        final float originalStemWeight = totalStemCount == 0L
                ? 0.0f
                : effectiveWeight * stemShare * ((float) this.originalStemCount / (float) totalStemCount);
        sink.emit(
                fieldId,
                analyzerId,
                position,
                1,
                this.normalizedTermBytes,
                0,
                this.normalizedTermLength,
                AnalyzedTermKind.ORIGINAL,
                zoneKind,
                effectiveWeight * originalShare + originalStemWeight,
                sourceTokenOrdinal,
                0,
                emittedCount);
        for (int index = 0; index < this.alternativeCount; index++) {
            final float stemWeight = effectiveWeight * stemShare
                    * ((float) this.alternativeCounts[index] / (float) totalStemCount);
            sink.emit(
                    fieldId,
                    analyzerId,
                    position,
                    1,
                    this.alternativeTermBytes,
                    this.alternativeOffsets[index],
                    this.alternativeLengths[index],
                    AnalyzedTermKind.STEM,
                    zoneKind,
                    stemWeight,
                    sourceTokenOrdinal,
                    index + 1,
                    emittedCount);
        }
    }

    void beginPostRadixorCandidates(
            final float effectiveWeight,
            final float originalShare,
            final float stemShare) {
        this.candidateByteLength = 0;
        this.candidateCount = 0;
        this.outputByteLength = 0;
        this.outputCount = 0;
        if (this.originalStemCount == 0L && this.alternativeCount == 0) {
            addCandidate(
                    this.normalizedTermBytes,
                    0,
                    this.normalizedTermLength,
                    AnalyzedTermKind.ORIGINAL,
                    effectiveWeight);
            return;
        }
        long totalStemCount = this.originalStemCount;
        for (int index = 0; index < this.alternativeCount; index++) {
            totalStemCount = Math.addExact(totalStemCount, this.alternativeCounts[index]);
        }
        final float originalStemWeight = totalStemCount == 0L
                ? 0.0f
                : effectiveWeight * stemShare * ((float) this.originalStemCount / (float) totalStemCount);
        addCandidate(
                this.normalizedTermBytes,
                0,
                this.normalizedTermLength,
                AnalyzedTermKind.ORIGINAL,
                effectiveWeight * originalShare + originalStemWeight);
        for (int index = 0; index < this.alternativeCount; index++) {
            final float stemWeight = effectiveWeight * stemShare
                    * ((float) this.alternativeCounts[index] / (float) totalStemCount);
            addCandidate(
                    this.alternativeTermBytes,
                    this.alternativeOffsets[index],
                    this.alternativeLengths[index],
                    AnalyzedTermKind.STEM,
                    stemWeight);
        }
    }

    int postRadixorCandidateCount() {
        return this.candidateCount;
    }

    void loadPostRadixorCandidate(final int candidateIndex) {
        if (candidateIndex < 0 || candidateIndex >= this.candidateCount) {
            throw new IndexOutOfBoundsException("candidateIndex out of range: " + candidateIndex);
        }
        final int length = this.candidateLengths[candidateIndex];
        ensureNormalizedCapacity(length);
        System.arraycopy(
                this.candidateTermBytes,
                this.candidateOffsets[candidateIndex],
                this.normalizedTermBytes,
                0,
                length);
        this.normalizedTermLength = length;
        this.scratchLength = 0;
    }

    void storeCurrentPostRadixorCandidate(final int candidateIndex) {
        if (candidateIndex < 0 || candidateIndex >= this.candidateCount) {
            throw new IndexOutOfBoundsException("candidateIndex out of range: " + candidateIndex);
        }
        final byte candidateKind = this.candidateKinds[candidateIndex];
        for (int index = 0; index < this.outputCount; index++) {
            if (byteSlicesEqual(
                    this.outputTermBytes,
                    this.outputOffsets[index],
                    this.outputLengths[index],
                    this.normalizedTermBytes,
                    0,
                    this.normalizedTermLength)) {
                this.outputWeights[index] += this.candidateWeights[candidateIndex];
                if (candidateKind == kindCode(AnalyzedTermKind.ORIGINAL)) {
                    this.outputKinds[index] = candidateKind;
                }
                return;
            }
        }
        ensureOutputCapacity(1);
        ensureOutputByteCapacity(this.normalizedTermLength);
        final int offset = this.outputByteLength;
        System.arraycopy(this.normalizedTermBytes, 0, this.outputTermBytes, offset, this.normalizedTermLength);
        this.outputOffsets[this.outputCount] = offset;
        this.outputLengths[this.outputCount] = this.normalizedTermLength;
        this.outputWeights[this.outputCount] = this.candidateWeights[candidateIndex];
        this.outputKinds[this.outputCount] = candidateKind;
        this.outputByteLength += this.normalizedTermLength;
        this.outputCount++;
    }

    void emitPostRadixorCandidates(
            final WeightedTokenSink sink,
            final int fieldId,
            final AnalyzerId analyzerId,
            final int position,
            final TokenZoneKind zoneKind,
            final int sourceTokenOrdinal) {
        for (int index = 0; index < this.outputCount; index++) {
            sink.emit(
                    fieldId,
                    analyzerId,
                    position,
                    1,
                    this.outputTermBytes,
                    this.outputOffsets[index],
                    this.outputLengths[index],
                    kindFromCode(this.outputKinds[index]),
                    zoneKind,
                    this.outputWeights[index],
                    sourceTokenOrdinal,
                    index,
                    this.outputCount);
        }
    }

    void emitOriginal(
            final WeightedTokenSink sink,
            final int fieldId,
            final AnalyzerId analyzerId,
            final int position,
            final TokenZoneKind zoneKind,
            final float effectiveWeight,
            final int sourceTokenOrdinal) {
        Objects.requireNonNull(sink, "sink");
        Objects.requireNonNull(analyzerId, "analyzerId");
        Objects.requireNonNull(zoneKind, "zoneKind");
        sink.emit(
                fieldId,
                analyzerId,
                position,
                1,
                this.normalizedTermBytes,
                0,
                this.normalizedTermLength,
                AnalyzedTermKind.ORIGINAL,
                zoneKind,
                effectiveWeight,
                sourceTokenOrdinal,
                0,
                1);
    }

    private void addCandidate(
            final byte[] source,
            final int sourceOffset,
            final int sourceLength,
            final AnalyzedTermKind termKind,
            final float effectiveWeight) {
        ensureCandidateCapacity(1);
        ensureCandidateByteCapacity(sourceLength);
        final int offset = this.candidateByteLength;
        System.arraycopy(source, sourceOffset, this.candidateTermBytes, offset, sourceLength);
        this.candidateOffsets[this.candidateCount] = offset;
        this.candidateLengths[this.candidateCount] = sourceLength;
        this.candidateWeights[this.candidateCount] = effectiveWeight;
        this.candidateKinds[this.candidateCount] = kindCode(termKind);
        this.candidateByteLength += sourceLength;
        this.candidateCount++;
    }

    private static byte kindCode(final AnalyzedTermKind termKind) {
        if (termKind == AnalyzedTermKind.ORIGINAL) {
            return 0;
        }
        if (termKind == AnalyzedTermKind.STEM) {
            return 1;
        }
        throw new IllegalArgumentException("Unsupported analyzed term kind: " + termKind);
    }

    private static AnalyzedTermKind kindFromCode(final byte code) {
        if (code == 0) {
            return AnalyzedTermKind.ORIGINAL;
        }
        if (code == 1) {
            return AnalyzedTermKind.STEM;
        }
        throw new IllegalStateException("Unsupported analyzed term kind code: " + code);
    }

    private void ensureAppendCapacity(final int additionalBytes, final int maxLength) {
        final int required = Math.addExact(this.normalizedTermLength, additionalBytes);
        if (required > maxLength) {
            throw new IllegalArgumentException(
                    "Analyzed token exceeds maxTokenUtf8Bytes: " + required + " > " + maxLength);
        }
        if (required > this.normalizedTermBytes.length) {
            int capacity = this.normalizedTermBytes.length;
            while (capacity < required) {
                capacity = Math.multiplyExact(capacity, 2);
            }
            this.normalizedTermBytes = Arrays.copyOf(this.normalizedTermBytes, capacity);
            if (this.scratchBytes.length < capacity) {
                this.scratchBytes = Arrays.copyOf(this.scratchBytes, capacity);
            }
        }
    }

    private void ensureNormalizedCapacity(final int required) {
        if (required > this.normalizedTermBytes.length) {
            int capacity = this.normalizedTermBytes.length;
            while (capacity < required) {
                capacity = Math.multiplyExact(capacity, 2);
            }
            this.normalizedTermBytes = Arrays.copyOf(this.normalizedTermBytes, capacity);
            if (this.scratchBytes.length < capacity) {
                this.scratchBytes = Arrays.copyOf(this.scratchBytes, capacity);
            }
        }
    }

    private void ensureRadixorInputCapacity(final int required) {
        if (required > this.radixorInputChars.length) {
            int capacity = this.radixorInputChars.length;
            while (capacity < required) {
                capacity = Math.multiplyExact(capacity, 2);
            }
            this.radixorInputChars = Arrays.copyOf(this.radixorInputChars, capacity);
        }
    }

    private void ensureRadixorStemCapacity(final int required) {
        if (required > this.radixorStemChars.length) {
            int capacity = this.radixorStemChars.length;
            while (capacity < required) {
                capacity = Math.multiplyExact(capacity, 2);
            }
            this.radixorStemChars = Arrays.copyOf(this.radixorStemChars, capacity);
        }
    }

    private void ensureAlternativeCapacity(final int required) {
        if (required > this.alternativeOffsets.length) {
            this.alternativeOffsets = Arrays.copyOf(this.alternativeOffsets, required);
            this.alternativeLengths = Arrays.copyOf(this.alternativeLengths, required);
            this.alternativeRanks = Arrays.copyOf(this.alternativeRanks, required);
            this.alternativeCounts = Arrays.copyOf(this.alternativeCounts, required);
        }
    }

    int alternativeCapacity() {
        return this.alternativeOffsets.length;
    }

    int alternativeByteCapacity() {
        return this.alternativeTermBytes.length;
    }

    int normalizedTermCapacity() {
        return this.normalizedTermBytes.length;
    }

    int scratchCapacity() {
        return this.scratchBytes.length;
    }

    int radixorInputCapacity() {
        return this.radixorInputChars.length;
    }

    int radixorStemCapacity() {
        return this.radixorStemChars.length;
    }

    private void ensureAlternativeByteCapacity(final int additionalBytes) {
        final int required = Math.addExact(this.alternativeByteLength, additionalBytes);
        if (required > this.alternativeTermBytes.length) {
            int capacity = this.alternativeTermBytes.length;
            while (capacity < required) {
                capacity = Math.multiplyExact(capacity, 2);
            }
            this.alternativeTermBytes = Arrays.copyOf(this.alternativeTermBytes, capacity);
        }
    }

    private void ensureCandidateCapacity(final int additional) {
        final int required = Math.addExact(this.candidateCount, additional);
        if (required > this.candidateOffsets.length) {
            int capacity = this.candidateOffsets.length;
            while (capacity < required) {
                capacity = Math.multiplyExact(capacity, 2);
            }
            this.candidateOffsets = Arrays.copyOf(this.candidateOffsets, capacity);
            this.candidateLengths = Arrays.copyOf(this.candidateLengths, capacity);
            this.candidateWeights = Arrays.copyOf(this.candidateWeights, capacity);
            this.candidateKinds = Arrays.copyOf(this.candidateKinds, capacity);
        }
    }

    private void ensureCandidateByteCapacity(final int additionalBytes) {
        final int required = Math.addExact(this.candidateByteLength, additionalBytes);
        if (required > this.candidateTermBytes.length) {
            int capacity = this.candidateTermBytes.length;
            while (capacity < required) {
                capacity = Math.multiplyExact(capacity, 2);
            }
            this.candidateTermBytes = Arrays.copyOf(this.candidateTermBytes, capacity);
        }
    }

    private void ensureOutputCapacity(final int additional) {
        final int required = Math.addExact(this.outputCount, additional);
        if (required > this.outputOffsets.length) {
            int capacity = this.outputOffsets.length;
            while (capacity < required) {
                capacity = Math.multiplyExact(capacity, 2);
            }
            this.outputOffsets = Arrays.copyOf(this.outputOffsets, capacity);
            this.outputLengths = Arrays.copyOf(this.outputLengths, capacity);
            this.outputWeights = Arrays.copyOf(this.outputWeights, capacity);
            this.outputKinds = Arrays.copyOf(this.outputKinds, capacity);
        }
    }

    private void ensureOutputByteCapacity(final int additionalBytes) {
        final int required = Math.addExact(this.outputByteLength, additionalBytes);
        if (required > this.outputTermBytes.length) {
            int capacity = this.outputTermBytes.length;
            while (capacity < required) {
                capacity = Math.multiplyExact(capacity, 2);
            }
            this.outputTermBytes = Arrays.copyOf(this.outputTermBytes, capacity);
        }
    }

    private int encodeCharsToScratch(
            final char[] chars,
            final int length,
            final int maxTokenUtf8Bytes) {
        this.scratchLength = 0;
        int index = 0;
        while (index < length) {
            final char character = chars[index];
            final int codePoint;
            if (Character.isHighSurrogate(character)) {
                if (index + 1 >= length || !Character.isLowSurrogate(chars[index + 1])) {
                    throw new IllegalArgumentException("Radixor stem output contains an unpaired high surrogate.");
                }
                codePoint = Character.toCodePoint(character, chars[index + 1]);
                index += 2;
            } else if (Character.isLowSurrogate(character)) {
                throw new IllegalArgumentException("Radixor stem output contains an unpaired low surrogate.");
            } else {
                codePoint = character;
                index++;
            }
            appendScratchUtf8(codePoint, maxTokenUtf8Bytes);
        }
        return this.scratchLength;
    }

    private int compareAlternativeToValues(
            final int alternativeIndex,
            final int offset,
            final int length,
            final long count,
            final int rank) {
        final long existingCount = this.alternativeCounts[alternativeIndex];
        if (existingCount != count) {
            return Long.compare(count, existingCount);
        }
        final int existingRank = this.alternativeRanks[alternativeIndex];
        if (existingRank != rank) {
            return Integer.compare(existingRank, rank);
        }
        return compareBytes(
                this.alternativeTermBytes,
                this.alternativeOffsets[alternativeIndex],
                this.alternativeLengths[alternativeIndex],
                this.alternativeTermBytes,
                offset,
                length);
    }

    private static boolean byteSlicesEqual(
            final byte[] left,
            final int leftOffset,
            final int leftLength,
            final byte[] right,
            final int rightOffset,
            final int rightLength) {
        if (leftLength != rightLength) {
            return false;
        }
        for (int index = 0; index < leftLength; index++) {
            if (left[leftOffset + index] != right[rightOffset + index]) {
                return false;
            }
        }
        return true;
    }

    private static int compareBytes(
            final byte[] left,
            final int leftOffset,
            final int leftLength,
            final byte[] right,
            final int rightOffset,
            final int rightLength) {
        final int sharedLength = Math.min(leftLength, rightLength);
        for (int index = 0; index < sharedLength; index++) {
            final int leftValue = left[leftOffset + index] & 0xff;
            final int rightValue = right[rightOffset + index] & 0xff;
            if (leftValue != rightValue) {
                return Integer.compare(leftValue, rightValue);
            }
        }
        return Integer.compare(leftLength, rightLength);
    }

    private void appendScratchUtf8(final int codePoint, final int maxLength) {
        if (codePoint <= 0x7f) {
            ensureScratchAppendCapacity(1, maxLength);
            this.scratchBytes[this.scratchLength] = (byte) codePoint;
            this.scratchLength++;
        } else if (codePoint <= 0x7ff) {
            ensureScratchAppendCapacity(2, maxLength);
            this.scratchBytes[this.scratchLength] = (byte) (0xc0 | (codePoint >>> 6));
            this.scratchBytes[this.scratchLength + 1] = (byte) (0x80 | (codePoint & 0x3f));
            this.scratchLength += 2;
        } else if (codePoint <= 0xffff) {
            ensureScratchAppendCapacity(3, maxLength);
            this.scratchBytes[this.scratchLength] = (byte) (0xe0 | (codePoint >>> 12));
            this.scratchBytes[this.scratchLength + 1] = (byte) (0x80 | ((codePoint >>> 6) & 0x3f));
            this.scratchBytes[this.scratchLength + 2] = (byte) (0x80 | (codePoint & 0x3f));
            this.scratchLength += 3;
        } else {
            ensureScratchAppendCapacity(4, maxLength);
            this.scratchBytes[this.scratchLength] = (byte) (0xf0 | (codePoint >>> 18));
            this.scratchBytes[this.scratchLength + 1] = (byte) (0x80 | ((codePoint >>> 12) & 0x3f));
            this.scratchBytes[this.scratchLength + 2] = (byte) (0x80 | ((codePoint >>> 6) & 0x3f));
            this.scratchBytes[this.scratchLength + 3] = (byte) (0x80 | (codePoint & 0x3f));
            this.scratchLength += 4;
        }
    }

    private void ensureScratchAppendCapacity(final int additionalBytes, final int maxLength) {
        final int required = Math.addExact(this.scratchLength, additionalBytes);
        if (required > maxLength) {
            throw new IllegalArgumentException(
                    "Analyzed token exceeds maxTokenUtf8Bytes: " + required + " > " + maxLength);
        }
        if (required > this.scratchBytes.length) {
            int capacity = this.scratchBytes.length;
            while (capacity < required) {
                capacity = Math.multiplyExact(capacity, 2);
            }
            this.scratchBytes = Arrays.copyOf(this.scratchBytes, capacity);
        }
    }

    private static int decodeCodePoint(final byte[] bytes, final int index) {
        final int first = bytes[index] & 0xff;
        if (first < 0x80) {
            return first;
        }
        if (first >= 0xc2 && first <= 0xdf) {
            final int second = continuation(bytes, index + 1);
            return ((first & 0x1f) << 6) | second;
        }
        if (first >= 0xe0 && first <= 0xef) {
            final int second = continuation(bytes, index + 1);
            final int third = continuation(bytes, index + 2);
            return ((first & 0x0f) << 12) | (second << 6) | third;
        }
        final int second = continuation(bytes, index + 1);
        final int third = continuation(bytes, index + 2);
        final int fourth = continuation(bytes, index + 3);
        return ((first & 0x07) << 18) | (second << 12) | (third << 6) | fourth;
    }

    private static int continuation(final byte[] bytes, final int index) {
        return bytes[index] & 0x3f;
    }

    private static int utf8Length(final int codePoint) {
        if (codePoint <= 0x7f) {
            return 1;
        }
        if (codePoint <= 0x7ff) {
            return 2;
        }
        if (codePoint <= 0xffff) {
            return 3;
        }
        return 4;
    }
}
