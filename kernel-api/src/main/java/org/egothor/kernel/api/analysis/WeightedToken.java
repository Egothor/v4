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

package org.egothor.kernel.api.analysis;

import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable retained snapshot of one weighted positional analyzer token.
 *
 * <p>This class is a safe retained representation for tests, diagnostics, or control-plane
 * materialization. It defensively copies canonical normalized term bytes and never exposes the
 * internal byte array. Runtime ingestion hot paths must prefer {@link WeightedTokenCursor} or
 * {@link WeightedTokenSink} because this snapshot intentionally materializes one object per
 * retained token.</p>
 *
 * <p>The token position is scoped to one analyzed field-value stream. Same-position alternatives
 * share the same {@linkplain #position() position} and usually the same
 * {@link #sourceTokenOrdinal() source token ordinal}. Removed source tokens, such as stopwords,
 * may consume positions without producing a {@code WeightedToken}; therefore callers must not
 * assume that retained token positions are contiguous.</p>
 *
 * <p>Instances are immutable and thread-safe. The constructor copies the supplied term bytes, and
 * all byte accessors either return a defensive copy or copy into caller-owned storage. The class
 * owns no I/O resource and has no lifecycle method. Memory use is proportional to the normalized
 * term byte length retained by the instance.</p>
 */
public final class WeightedToken {

    private final int fieldId;
    private final AnalyzerId analyzerId;
    private final int position;
    private final int positionLength;
    private final byte[] canonicalNormalizedTermBytes;
    private final AnalyzedTermKind termKind;
    private final TokenZoneKind zoneKind;
    private final float effectiveWeight;
    private final int sourceTokenOrdinal;
    private final int alternativeIndex;
    private final int alternativeCount;

    /**
     * Creates an immutable weighted token snapshot.
     *
     * @param fieldId non-negative numeric field identifier
     * @param analyzerId analyzer identity associated with the emitted term
     * @param position non-negative token position scoped to one field value stream
     * @param positionLength positive number of positions covered by this token
     * @param canonicalNormalizedTermBytes non-empty canonical normalized term bytes to copy; the
     *        caller retains ownership of the supplied array
     * @param termKind analyzed term kind
     * @param zoneKind source zone kind
     * @param effectiveWeight finite positive effective token weight
     * @param sourceTokenOrdinal deterministic non-negative ordinal of the source lexical token or
     *        graph source group that produced this emission
     * @param alternativeIndex zero-based same-position alternative index
     * @param alternativeCount positive same-position alternative count
     * @throws NullPointerException if a required object parameter is {@code null}
     * @throws IllegalArgumentException if a numeric value violates the token contract
     */
    public WeightedToken(
            final int fieldId,
            final AnalyzerId analyzerId,
            final int position,
            final int positionLength,
            final byte[] canonicalNormalizedTermBytes,
            final AnalyzedTermKind termKind,
            final TokenZoneKind zoneKind,
            final float effectiveWeight,
            final int sourceTokenOrdinal,
            final int alternativeIndex,
            final int alternativeCount) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        this.fieldId = fieldId;
        this.analyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
        this.position = requireNonNegative(position, "position");
        this.positionLength = requirePositive(positionLength, "positionLength");
        Objects.requireNonNull(canonicalNormalizedTermBytes, "canonicalNormalizedTermBytes");
        if (canonicalNormalizedTermBytes.length == 0) {
            throw new IllegalArgumentException("canonicalNormalizedTermBytes must not be empty.");
        }
        this.canonicalNormalizedTermBytes = canonicalNormalizedTermBytes.clone();
        this.termKind = Objects.requireNonNull(termKind, "termKind");
        this.zoneKind = Objects.requireNonNull(zoneKind, "zoneKind");
        if (!Float.isFinite(effectiveWeight) || effectiveWeight <= 0.0f) {
            throw new IllegalArgumentException("effectiveWeight must be finite and positive.");
        }
        this.effectiveWeight = effectiveWeight;
        this.sourceTokenOrdinal = requireNonNegative(sourceTokenOrdinal, "sourceTokenOrdinal");
        this.alternativeCount = requirePositive(alternativeCount, "alternativeCount");
        this.alternativeIndex = requireNonNegative(alternativeIndex, "alternativeIndex");
        if (alternativeIndex >= alternativeCount) {
            throw new IllegalArgumentException("alternativeIndex must be less than alternativeCount.");
        }
    }

    /**
     * Returns the numeric field identifier.
     *
     * @return non-negative field identifier
     */
    public int fieldId() {
        return fieldId;
    }

    /**
     * Returns the analyzer identity associated with this token.
     *
     * @return analyzer identity; the returned value is immutable
     */
    public AnalyzerId analyzerId() {
        return analyzerId;
    }

    /**
     * Returns the token position.
     *
     * @return non-negative token position
     */
    public int position() {
        return position;
    }

    /**
     * Returns the number of positions covered by this token.
     *
     * @return positive position length
     */
    public int positionLength() {
        return positionLength;
    }

    /**
     * Returns the number of canonical normalized term bytes.
     *
     * @return positive byte length
     */
    public int canonicalNormalizedTermByteLength() {
        return canonicalNormalizedTermBytes.length;
    }

    /**
     * Returns a defensive copy of the canonical normalized term bytes.
     *
     * <p>The returned array is owned by the caller and may be modified without affecting this
     * token. The method allocates one array whose length is
     * {@link #canonicalNormalizedTermByteLength()}.</p>
     *
     * @return canonical normalized term bytes
     */
    public byte[] copyCanonicalNormalizedTermBytes() {
        return canonicalNormalizedTermBytes.clone();
    }

    /**
     * Copies canonical normalized term bytes into a caller-owned destination.
     *
     * <p>This method performs no allocation and is suitable for callers that reuse term buffers in
     * diagnostics or tests. The destination slice beginning at {@code offset} must have at least
     * {@link #canonicalNormalizedTermByteLength()} writable bytes.</p>
     *
     * @param destination caller-owned destination array
     * @param offset first destination offset to write
     * @throws NullPointerException if {@code destination} is {@code null}
     * @throws IndexOutOfBoundsException if the destination slice is too small
     */
    public void copyCanonicalNormalizedTermBytes(final byte[] destination, final int offset) {
        Objects.requireNonNull(destination, "destination");
        Objects.checkFromIndexSize(offset, canonicalNormalizedTermBytes.length, destination.length);
        System.arraycopy(canonicalNormalizedTermBytes, 0, destination, offset, canonicalNormalizedTermBytes.length);
    }

    /**
     * Returns the analyzed term kind.
     *
     * @return term kind
     */
    public AnalyzedTermKind termKind() {
        return termKind;
    }

    /**
     * Returns the source zone kind.
     *
     * @return token zone kind
     */
    public TokenZoneKind zoneKind() {
        return zoneKind;
    }

    /**
     * Returns the effective token weight.
     *
     * @return finite positive effective weight
     */
    public float effectiveWeight() {
        return effectiveWeight;
    }

    /**
     * Returns the deterministic source lexical token or graph source-group ordinal.
     *
     * <p>Original and stem alternatives produced from one lexical token share this ordinal. Future
     * graph-like emissions may use distinct ordinals for overlapping source groups without
     * requiring object graph construction.</p>
     *
     * @return non-negative source token ordinal
     */
    public int sourceTokenOrdinal() {
        return sourceTokenOrdinal;
    }

    /**
     * Returns the zero-based same-position alternative index.
     *
     * @return alternative index
     */
    public int alternativeIndex() {
        return alternativeIndex;
    }

    /**
     * Returns the same-position alternative count.
     *
     * @return positive alternative count
     */
    public int alternativeCount() {
        return alternativeCount;
    }

    /**
     * Returns whether this token is one of multiple alternatives at the same source position.
     *
     * @return {@code true} when {@link #alternativeCount()} is greater than one; otherwise
     *         {@code false}
     */
    public boolean hasSamePositionAlternatives() {
        return alternativeCount > 1;
    }

    /**
     * Compares this token with another object for value equality.
     *
     * <p>Equality includes all scalar token metadata and byte-for-byte equality of canonical
     * normalized term bytes. The comparison performs no I/O and does not expose internal mutable
     * state.</p>
     *
     * @param other object to compare with this token
     * @return {@code true} if {@code other} is a {@code WeightedToken} with the same field,
     *         analyzer, position, term bytes, term kind, zone kind, weight, and alternative
     *         metadata; otherwise {@code false}
     */
    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof WeightedToken token)) {
            return false;
        }
        return fieldId == token.fieldId
                && position == token.position
                && positionLength == token.positionLength
                && Float.compare(effectiveWeight, token.effectiveWeight) == 0
                && sourceTokenOrdinal == token.sourceTokenOrdinal
                && alternativeIndex == token.alternativeIndex
                && alternativeCount == token.alternativeCount
                && analyzerId.equals(token.analyzerId)
                && Arrays.equals(canonicalNormalizedTermBytes, token.canonicalNormalizedTermBytes)
                && termKind == token.termKind
                && zoneKind == token.zoneKind;
    }

    /**
     * Returns a hash code consistent with {@link #equals(Object)}.
     *
     * <p>The hash includes a content hash of the retained canonical normalized term bytes and
     * performs no I/O.</p>
     *
     * @return hash code for this token
     */
    @Override
    public int hashCode() {
        int result = Objects.hash(
                fieldId,
                analyzerId,
                position,
                positionLength,
                termKind,
                zoneKind,
                effectiveWeight,
                sourceTokenOrdinal,
                alternativeIndex,
                alternativeCount);
        result = 31 * result + Arrays.hashCode(canonicalNormalizedTermBytes);
        return result;
    }

    private static int requireNonNegative(final int value, final String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
        return value;
    }

    private static int requirePositive(final int value, final String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
        return value;
    }
}
