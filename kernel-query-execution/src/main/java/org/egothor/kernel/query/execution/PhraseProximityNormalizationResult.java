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

package org.egothor.kernel.query.execution;

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;

/**
 * Immutable result of whole-clause phrase/proximity normalization.
 *
 * <p>A successful result owns a packed canonical-term byte arena plus offset and length arrays for
 * each retained query term. Query execution hashes each retained byte slice with the target field's
 * index {@link AnalyzerId}. A successful exact-literal phrase result marks
 * {@link #exactLiteral()} as {@code true}; its single retained byte slice is the raw phrase token
 * bytes and has not been lowercased, stemmed, stopword-filtered, or otherwise analyzer
 * transformed.</p>
 *
 * <p>Failure results carry the target analyzer identity and no retained bytes. Instances are
 * immutable, thread-safe, resource-free, and created outside posting, position, and scoring hot
 * loops.</p>
 *
 * @param status terminal normalization status
 * @param analyzerId target field index analyzer identity for retained term bytes
 * @param canonicalTermBytes packed retained canonical term bytes, or an empty array for failure
 * @param termOffsets byte offsets into {@code canonicalTermBytes}
 * @param termLengths byte lengths for retained terms
 * @param relativePositions increasing token offsets measured from the first retained token
 * @param exactLiteral whether this result represents the single-token phrase exact-literal
 *        exception
 */
public record PhraseProximityNormalizationResult(
        PhraseProximityNormalizationStatus status,
        AnalyzerId analyzerId,
        byte[] canonicalTermBytes,
        int[] termOffsets,
        int[] termLengths,
        boolean exactLiteral,
        int[] relativePositions) {

    /**
     * Constructs a result for consecutive token positions.
     *
     * @param status terminal normalization status
     * @param analyzerId target analyzer identity
     * @param canonicalTermBytes packed normalized terms
     * @param termOffsets offsets of the terms in the byte arena
     * @param termLengths lengths of the terms in bytes
     * @param exactLiteral whether the single term is an exact literal
     * @throws IllegalArgumentException if retained term slices or status are inconsistent
     * @throws NullPointerException if a required reference is null
     */
    public PhraseProximityNormalizationResult(final PhraseProximityNormalizationStatus status,
            final AnalyzerId analyzerId, final byte[] canonicalTermBytes, final int[] termOffsets,
            final int[] termLengths, final boolean exactLiteral) {
        this(status, analyzerId, canonicalTermBytes, termOffsets, termLengths, exactLiteral,
                consecutive(termOffsets.length));
    }

    static int[] consecutive(final int count) {
        final int[] positions = new int[count];
        for (int index = 0; index < count; index++) {
            positions[index] = index;
        }
        return positions;
    }

    /**
     * Creates a validated immutable normalization result.
     *
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IllegalArgumentException if the retained term arrays are inconsistent with
     *         {@code status}, {@code canonicalTermBytes}, or {@code exactLiteral}
     */
    public PhraseProximityNormalizationResult {
        status = Objects.requireNonNull(status, "status");
        analyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
        canonicalTermBytes = Objects.requireNonNull(canonicalTermBytes, "canonicalTermBytes");
        termOffsets = Objects.requireNonNull(termOffsets, "termOffsets");
        termLengths = Objects.requireNonNull(termLengths, "termLengths");
        if (termOffsets.length != termLengths.length) {
            throw new IllegalArgumentException("termOffsets and termLengths must have the same length.");
        }
        relativePositions = Arrays.copyOf(relativePositions, relativePositions.length);
        if (relativePositions.length != termOffsets.length
                || (relativePositions.length > 0 && relativePositions[0] != 0)) {
            throw new IllegalArgumentException("Expected one relative offset per term, starting at zero.");
        }
        for (int index = 1; index < relativePositions.length; index++) {
            if (relativePositions[index] <= relativePositions[index - 1]) {
                throw new IllegalArgumentException("Relative token offsets must increase.");
            }
        }
        if (status == PhraseProximityNormalizationStatus.SUCCESS) {
            if (termOffsets.length == 0) {
                throw new IllegalArgumentException("Successful phrase/proximity normalization requires retained terms.");
            }
            validateTermSlices(canonicalTermBytes, termOffsets, termLengths);
            if (exactLiteral && termOffsets.length != 1) {
                throw new IllegalArgumentException("Exact-literal phrase normalization requires one retained term.");
            }
        } else {
            if (canonicalTermBytes.length != 0 || termOffsets.length != 0 || exactLiteral) {
                throw new IllegalArgumentException("Failed phrase/proximity normalization must not carry terms.");
            }
        }
        canonicalTermBytes = Arrays.copyOf(canonicalTermBytes, canonicalTermBytes.length);
        termOffsets = Arrays.copyOf(termOffsets, termOffsets.length);
        termLengths = Arrays.copyOf(termLengths, termLengths.length);
    }

    /**
     * Creates a successful normalization result.
     *
     * @param analyzerId target field index analyzer identity for retained term bytes
     * @param canonicalTermBytes packed retained term bytes
     * @param termOffsets retained term offsets
     * @param termLengths retained term lengths
     * @param exactLiteral whether the result is the single-token phrase exact-literal exception
     * @return immutable success result
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IllegalArgumentException if retained term slices are invalid
     */
    public static PhraseProximityNormalizationResult success(
            final AnalyzerId analyzerId,
            final byte[] canonicalTermBytes,
            final int[] termOffsets,
            final int[] termLengths,
            final boolean exactLiteral) {
        return new PhraseProximityNormalizationResult(
                PhraseProximityNormalizationStatus.SUCCESS,
                analyzerId,
                canonicalTermBytes,
                termOffsets,
                termLengths,
                exactLiteral);
    }

    /**
     * Creates a fail-closed normalization result with no retained terms.
     *
     * @param status failure status
     * @param analyzerId target field index analyzer identity
     * @return immutable failure result
     * @throws NullPointerException if {@code analyzerId} is {@code null}
     * @throws IllegalArgumentException if {@code status} is
     *         {@link PhraseProximityNormalizationStatus#SUCCESS}
     */
    public static PhraseProximityNormalizationResult failure(
            final PhraseProximityNormalizationStatus status,
            final AnalyzerId analyzerId) {
        if (status == PhraseProximityNormalizationStatus.SUCCESS) {
            throw new IllegalArgumentException("Use success(...) for successful normalization.");
        }
        return new PhraseProximityNormalizationResult(status, analyzerId, new byte[0], new int[0], new int[0], false);
    }

    /**
     * Returns the number of retained terms.
     *
     * @return retained term count, or {@code 0} for failure results
     */
    public int retainedTermCount() {
        return this.termOffsets.length;
    }

    /**
     * Returns a defensive copy of the packed retained term bytes.
     *
     * @return packed canonical term bytes, or an empty array for failure
     */
    @Override
    public byte[] canonicalTermBytes() {
        return Arrays.copyOf(this.canonicalTermBytes, this.canonicalTermBytes.length);
    }

    /**
     * Returns a defensive copy of retained term byte offsets.
     *
     * @return retained term offsets, or an empty array for failure
     */
    @Override
    public int[] termOffsets() {
        return Arrays.copyOf(this.termOffsets, this.termOffsets.length);
    }

    /**
     * Returns a defensive copy of retained term byte lengths.
     *
     * @return retained term lengths, or an empty array for failure
     */
    @Override
    public int[] termLengths() {
        return Arrays.copyOf(this.termLengths, this.termLengths.length);
    }

    /**
     * Returns the relative token positions used to verify an exact phrase.
     *
     * @return an independently owned copy in retained term order
     */
    @Override
    public int[] relativePositions() {
        return Arrays.copyOf(this.relativePositions, this.relativePositions.length);
    }

    private static void validateTermSlices(
            final byte[] canonicalTermBytes,
            final int[] termOffsets,
            final int[] termLengths) {
        if (canonicalTermBytes.length == 0) {
            throw new IllegalArgumentException("Retained phrase/proximity terms require packed bytes.");
        }
        for (int index = 0; index < termOffsets.length; index++) {
            final int offset = termOffsets[index];
            final int length = termLengths[index];
            if (offset < 0 || length <= 0 || offset > canonicalTermBytes.length - length) {
                throw new IllegalArgumentException("Retained phrase/proximity term slice is outside packed bytes.");
            }
        }
    }
}
