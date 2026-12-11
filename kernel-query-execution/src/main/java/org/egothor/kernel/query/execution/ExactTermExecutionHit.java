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

/**
 * Retained physical hit from provisional exact-term execution.
 *
 * <p>The hit carries only barrel-local physical identity and the scoring inputs retained for
 * compatibility with earlier exact-term tests and adapters. It is
 * not a public search result and does not contain document keys, metadata, stored fields, query
 * diagnostics, or public result payload. Ranking creates these instances after bounded top-N selection. Filters
 * create them as the ordered traversal reaches each requested rank.</p>
 *
 * @param barrelId source barrel identifier
 * @param barrelOrder deterministic snapshot barrel order
 * @param barrelGeneration source barrel generation
 * @param localDocId local document id within the source barrel
 * @param frequency matched exact-term frequency
 * @param fieldLength measured field length used for scoring, or {@code 0} when the selected model
 *        does not require document-field length
 * @param score retained {@code double} score
 */
public record ExactTermExecutionHit(
        long barrelId,
        int barrelOrder,
        long barrelGeneration,
        int localDocId,
        int frequency,
        int fieldLength,
        double score) {

    /**
     * Creates a validated retained exact execution hit.
     *
     * @throws IllegalArgumentException if identifiers are negative, {@code frequency} is not
     *         positive, {@code fieldLength} is negative, or {@code score} is {@code NaN}
     */
    public ExactTermExecutionHit {
        if (barrelId < 0L) {
            throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
        }
        if (barrelOrder < 0) {
            throw new IllegalArgumentException("barrelOrder must be non-negative: " + barrelOrder);
        }
        if (barrelGeneration < 0L) {
            throw new IllegalArgumentException("barrelGeneration must be non-negative: " + barrelGeneration);
        }
        if (localDocId < 0) {
            throw new IllegalArgumentException("localDocId must be non-negative: " + localDocId);
        }
        if (frequency <= 0) {
            throw new IllegalArgumentException("frequency must be positive: " + frequency);
        }
        if (fieldLength < 0) {
            throw new IllegalArgumentException("fieldLength must be non-negative: " + fieldLength);
        }
        if (Double.isNaN(score)) {
            throw new IllegalArgumentException("score must not be NaN.");
        }
    }
}
