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

/**
 * Low-allocation cursor over weighted positional analyzer output.
 *
 * <p>The cursor contract is designed for runtime analyzer execution and ingest integration. A
 * cursor implementation may reuse internal buffers while advancing. Hot-path consumers should read
 * the current term through {@link #canonicalNormalizedTermByteArray()},
 * {@link #canonicalNormalizedTermByteOffset()}, and {@link #canonicalNormalizedTermByteLength()}.
 * Callers must copy canonical normalized term bytes through
 * {@link #copyCanonicalNormalizedTermBytes(byte[], int)} before retaining them beyond the current
 * cursor position or workspace boundary.</p>
 *
 * <p>Positions are scoped to one field value stream. The first emitted token position is zero
 * unless a future field-composition policy explicitly declares otherwise. Removed tokens such as
 * stopwords consume positions even when no term is emitted, so emitted positions may contain gaps.
 * Same-position alternatives share the same position and source ordinal and are represented by
 * {@link #sourceTokenOrdinal()}, {@link #alternativeIndex()}, and {@link #alternativeCount()}.</p>
 *
 * <p>Implementations are not required to be thread-safe. A cursor is normally owned by one analyzer
 * workspace and one ingest worker at a time. Cursor methods other than {@link #next()} are valid
 * only while positioned on a current token. Unless a concrete implementation documents otherwise,
 * calling {@link #next()} invalidates the current-position accessor contract and any previously
 * observed workspace-owned byte slice; primitive values already copied by the caller and immutable
 * value objects already returned to the caller remain valid.</p>
 *
 * <p>The interface owns no I/O resource and does not prescribe close semantics.</p>
 *
 * @implSpec A conforming production cursor must not allocate one Java object per emitted token or
 * per alternative during steady-state processing. Emitted positions must be monotonically
 * non-decreasing; all emissions for one positional slot must be contiguous; same-position
 * alternatives must be emitted in deterministic order; {@link #positionLength()} must be positive;
 * and stopword gaps are represented by advancing positions without emissions. The token loop must
 * not require descriptor traversal, SPI lookup, reflection, registry lookup, {@link String}
 * materialization, or {@link WeightedToken} materialization.
 */
public interface WeightedTokenCursor {

    /**
     * Advances this cursor to the next emitted token.
     *
     * <p>When this method returns {@code false}, the cursor is exhausted and is no longer
     * positioned on a token. Implementations may either remain exhausted for subsequent calls or
     * document a stricter single-use contract.</p>
     *
     * @return {@code true} if a token is available; {@code false} when the stream is exhausted
     */
    boolean next();

    /**
     * Returns the numeric field identifier for the current token.
     *
     * @return non-negative field identifier
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    int fieldId();

    /**
     * Returns the full analyzer identifier for the current token.
     *
     * @return full deterministic analyzer identifier
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    AnalyzerId analyzerId();

    /**
     * Returns the current token position.
     *
     * @return non-negative token position scoped to one field value stream
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    int position();

    /**
     * Returns the number of positions covered by the current token.
     *
     * @return positive position length
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    int positionLength();

    /**
     * Returns the current term kind.
     *
     * @return analyzed term kind
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    AnalyzedTermKind termKind();

    /**
     * Returns the current token source zone.
     *
     * @return token zone kind
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    TokenZoneKind zoneKind();

    /**
     * Returns the effective token weight.
     *
     * @return finite positive token weight
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    float effectiveWeight();

    /**
     * Returns the deterministic source lexical token or graph source-group ordinal.
     *
     * @return non-negative source token ordinal
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    int sourceTokenOrdinal();

    /**
     * Returns the index of the current same-position alternative.
     *
     * @return zero-based alternative index
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    int alternativeIndex();

    /**
     * Returns the number of alternatives emitted for the same source lexical token.
     *
     * @return positive alternative count
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    int alternativeCount();

    /**
     * Returns the length of the current canonical normalized term byte slice.
     *
     * @return positive normalized term byte length
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    int canonicalNormalizedTermByteLength();

    /**
     * Returns the array containing the current canonical normalized term byte slice.
     *
     * <p>The returned array is workspace-owned and must be treated as read-only by consumers unless
     * the concrete cursor explicitly documents otherwise. The slice is valid only until this cursor
     * advances, resets, or closes. Callers must not retain the returned array or slice beyond that
     * lifetime; retained use requires copying or an explicit ownership-transfer contract.</p>
     *
     * @return array containing the current canonical normalized term bytes
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    byte[] canonicalNormalizedTermByteArray();

    /**
     * Returns the first offset of the current canonical normalized term byte slice.
     *
     * @return non-negative offset into {@link #canonicalNormalizedTermByteArray()}
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    int canonicalNormalizedTermByteOffset();

    /**
     * Copies the current canonical normalized term bytes into a caller-owned destination array.
     *
     * <p>The destination slice beginning at {@code offset} must provide at least
     * {@link #canonicalNormalizedTermByteLength()} writable bytes. The method should not allocate
     * and is the preferred way to retain term bytes beyond the current cursor position.</p>
     *
     * @param destination caller-owned destination array
     * @param offset first destination offset to write
     * @throws NullPointerException if {@code destination} is {@code null}
     * @throws IndexOutOfBoundsException if the destination slice is too small
     * @throws IllegalStateException if the cursor is not positioned on a token
     */
    void copyCanonicalNormalizedTermBytes(byte[] destination, int offset);
}
