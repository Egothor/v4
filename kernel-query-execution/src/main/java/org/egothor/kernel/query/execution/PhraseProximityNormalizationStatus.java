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
 * Terminal status for whole-clause phrase/proximity normalization.
 *
 * <p>Statuses are fail-closed binding outcomes, not execution exceptions. They allow
 * {@code kernel-query-execution} to produce bounded public diagnostics while keeping analyzer
 * runtime details inside the adapter implementation. Enum constants are immutable, thread-safe,
 * and resource-free.</p>
 */
public enum PhraseProximityNormalizationStatus {
    /** Normalization retained one or more executable canonical terms. */
    SUCCESS,
    /** Query analysis retained no executable canonical terms. */
    NO_RETAINED_TERMS,
    /** Query analysis retained more terms than the configured soft limit permits. */
    TOO_MANY_RETAINED_TERMS,
    /** Query analysis produced multiple alternatives for one retained query token. */
    MULTIPLE_ALTERNATIVES,
    /** Query analysis produced a token with unsupported {@code positionLength > 1}. */
    POSITION_LENGTH_UNSUPPORTED,
    /** The query analyzer is not compatible with the target index analyzer. */
    ANALYZER_COMPATIBILITY_FAILURE,
    /** The normalizer exceeded a bounded resource limit before producing a usable result. */
    RESOURCE_LIMIT_EXCEEDED
}
