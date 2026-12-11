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

package org.egothor.kernel.api.scoring;

/**
 * Built-in relevance model selected for query scoring.
 *
 * <p>The values in this enumeration identify scoring models that are provided by the kernel
 * itself. They are configuration values, not resolved scorer instances, plugin handles, callbacks,
 * or dispatch keys for posting hot loops. Implementations must resolve the selected model before
 * traversing postings or scoring candidates.</p>
 *
 * <p>The Gamma G9 contract selects {@link #BM25} as the default final relevance model. Supported
 * exact, Boolean, prefix, phrase, and proximity execution paths resolve the selected model during
 * scorer preparation, before posting or positional traversal enters hot loops.</p>
 *
 * @see ScoringOptions
 */
public enum ScoringModel {

    /**
     * Okapi BM25 relevance scoring over physical snapshot statistics.
     *
     * <p>The first Gamma BM25 implementation uses scalar scoring as the correctness reference and
     * computes inverse-document-frequency and average-field-length inputs from composable
     * accumulator statistics prepared outside posting hot loops.</p>
     */
    BM25,

    /**
     * Classic term-frequency/inverse-document-frequency scoring.
     *
     * <p>This model is intended as an optional verification and baseline scorer. It must not be
     * selected implicitly as a fallback when BM25 statistics are missing.</p>
     */
    TF_IDF,

    /**
     * Boolean or filter-style scoring.
     *
     * <p>Every matching live document receives positive zero. Equal scores follow the
     * deterministic physical hit order. This explicit mode requires no relevance statistics
     * or field lengths. A matching phrase needs one verified occurrence.</p>
     */
    BOOLEAN_FILTER
}
