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
 * Callback target for weighted positional analyzer output.
 *
 * <p>The sink contract allows analyzer implementations to emit primitive token evidence without
 * allocating a token object per emission. The supplied byte slice is owned by the caller unless the
 * sink explicitly documents ownership transfer. A sink that retains canonical normalized term bytes
 * beyond the callback must copy them or transfer ownership safely.</p>
 *
 * <p>Implementations are normally workspace-owned and not thread-safe unless documented otherwise.
 * A sink owns no resources by contract; implementations that buffer, spill, map, or otherwise hold
 * external resources must document their lifecycle and close requirements. Implementations should
 * keep validation and dispatch outside token-processing hot loops when the producer has already
 * validated its stream.</p>
 *
 * @implSpec A conforming production sink must not allocate one Java object per emitted token or
 * per alternative during steady-state processing. It must be able to consume caller-owned byte
 * slices directly and must not require {@link String}, {@link WeightedToken}, {@link java.util.List},
 * {@link java.util.stream.Stream}, {@link java.util.Iterator}, {@link java.util.Optional}, boxed
 * numeric values, descriptor traversal, SPI lookup, reflection, registry lookup, or map traversal
 * in the token loop. Producers must emit monotonically non-decreasing positions; emissions for the
 * same positional slot must be contiguous; same-position alternatives must be deterministic; and
 * {@code positionLength} must be positive.
 */
public interface WeightedTokenSink {

    /**
     * Emits one analyzed token.
     *
     * <p>The source array may be reused or modified by the caller after this method returns unless
     * the sink's implementation contract explicitly transfers ownership. Implementations that
     * retain the term bytes must copy exactly the {@code [offset, offset + length)} slice. The
     * method is expected to run in analyzer hot paths; implementations should avoid per-token heap
     * allocation, blocking I/O, registry lookup, reflection, and unnecessary synchronization.</p>
     *
     * @param fieldId non-negative numeric field identifier
     * @param analyzerId full deterministic analyzer identifier
     * @param position non-negative position scoped to one field value stream
     * @param positionLength positive number of positions covered by this token
     * @param canonicalNormalizedTermBytes byte array containing the canonical normalized term bytes;
     *        the array remains caller-owned unless a concrete sink documents otherwise
     * @param offset first byte offset, inclusive, of the canonical normalized term
     * @param length positive number of canonical normalized term bytes
     * @param termKind term kind
     * @param zoneKind source zone kind
     * @param effectiveWeight finite positive effective token weight
     * @param sourceTokenOrdinal deterministic non-negative ordinal of the source lexical token or
     *        graph source group that produced this emission
     * @param alternativeIndex zero-based same-position alternative index
     * @param alternativeCount positive same-position alternative count
     * @throws NullPointerException if a required object parameter is {@code null}
     * @throws IndexOutOfBoundsException if the byte slice is outside
     *         {@code canonicalNormalizedTermBytes}
     * @throws IllegalArgumentException if any numeric contract is violated
     */
    void emit(
            int fieldId,
            AnalyzerId analyzerId,
            int position,
            int positionLength,
            byte[] canonicalNormalizedTermBytes,
            int offset,
            int length,
            AnalyzedTermKind termKind,
            TokenZoneKind zoneKind,
            float effectiveWeight,
            int sourceTokenOrdinal,
            int alternativeIndex,
            int alternativeCount);
}
