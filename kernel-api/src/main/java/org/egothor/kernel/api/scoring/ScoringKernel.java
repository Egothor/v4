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
 * Batch-oriented scoring contract with scalar and optional vector execution paths.
 *
 * <p>Scoring operates on primitive buffers rather than per-document objects. Implementations must
 * read scoring features from barrel-local columnar data or from decoded posting buffers; stored
 * fields must not be fetched in the scoring hot path. A vector implementation must be
 * functionally equivalent to the scalar implementation for the same inputs and model parameters.
 *
 * <p><strong>Thread safety:</strong> implementation-specific. Immutable kernels that reference only
 * read-only model parameters and read-only columnar data should be thread-safe. Stateful kernels
 * must document ownership and synchronization requirements.
 */
public interface ScoringKernel {

    /**
     * Scores a decoded batch using the scalar reference implementation.
     *
     * @param count number of valid records in input and output buffers
     * @param localDocIds local document identifiers
     * @param frequencies term frequencies aligned with {@code localDocIds}
     * @param scoresOut destination buffer for computed scores
     * @throws NullPointerException if any buffer is {@code null}
     * @throws IllegalArgumentException if {@code count} is negative or exceeds any buffer length
     */
    void scoreScalar(int count, int[] localDocIds, int[] frequencies, double[] scoresOut);

    /**
     * Scores a decoded batch using vectorized operations when supported by runtime configuration.
     *
     * <p>Implementations that are compiled without a vector module or running on unsupported
     * hardware must either delegate to {@link #scoreScalar(int, int[], int[], double[])} or document
     * a safe feature-detection contract. The vector path must not change scoring semantics.
     *
     * @param count number of valid records in input and output buffers
     * @param localDocIds local document identifiers
     * @param frequencies term frequencies aligned with {@code localDocIds}
     * @param scoresOut destination buffer for computed scores
     * @throws NullPointerException if any buffer is {@code null}
     * @throws IllegalArgumentException if {@code count} is negative or exceeds any buffer length
     */
    void scoreVector(int count, int[] localDocIds, int[] frequencies, double[] scoresOut);
}
