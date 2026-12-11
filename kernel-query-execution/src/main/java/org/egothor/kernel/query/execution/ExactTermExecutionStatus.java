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
 * Terminal status for provisional exact-term execution.
 */
public enum ExactTermExecutionStatus {

    /**
     * Execution completed and retained hits, if any, are available.
     */
    SUCCESS,

    /**
     * A live matching posting required measured field length evidence that was unavailable.
     *
     * <p>This status is fail-closed. A result with this status must not expose partial hits.</p>
     */
    FIELD_LENGTH_UNAVAILABLE,
    /** Required field-level scoring statistics were absent or unavailable. */
    SCORING_FIELD_STATISTICS_UNAVAILABLE,
    /** Required term-level scoring statistics were unavailable. */
    SCORING_TERM_STATISTICS_UNAVAILABLE,
    /** A required BM25 field-length view or document length was unavailable. */
    SCORING_FIELD_LENGTH_UNAVAILABLE,
    /** Scoring statistics were malformed or internally inconsistent. */
    SCORING_STATISTICS_INVALID,
    /** The selected scoring model is not supported by this execution path. */
    SCORING_MODEL_UNSUPPORTED,
    /** A scorer produced a {@code NaN} score. */
    SCORING_RESULT_NON_FINITE
}
