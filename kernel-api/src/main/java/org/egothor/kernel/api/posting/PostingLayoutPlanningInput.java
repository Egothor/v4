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

package org.egothor.kernel.api.posting;

/**
 * Input statistics and policy constraints required by {@link PostingLayoutPlanner}.
 *
 * <p>The record is immutable and thread-safe. It intentionally contains primitive values only so
 * layout planning can be performed without allocation-heavy DTO graphs.
 *
 * @param postingCount posting count for the term
 * @param firstLocalDocId minimum local document identifier
 * @param lastLocalDocId maximum local document identifier
 * @param averageFrequency average positive term frequency for the interval
 * @param targetPageBytes configured target payload bytes per posting page
 * @param maximumCodecKindsPerList maximum number of distinct codec kinds allowed in one posting
 *        list
 * @param minimumCodecSwitchGain minimum relative estimated gain required before switching codec
 *        kinds inside one posting list
 */
public record PostingLayoutPlanningInput(int postingCount, int firstLocalDocId, int lastLocalDocId,
                                         float averageFrequency, int targetPageBytes,
                                         int maximumCodecKindsPerList, double minimumCodecSwitchGain) {

    /**
     * Creates a validated immutable planning input.
     */
    public PostingLayoutPlanningInput {
        if (postingCount <= 0) {
            throw new IllegalArgumentException("postingCount must be positive: " + postingCount);
        }
        if (firstLocalDocId < 0) {
            throw new IllegalArgumentException("firstLocalDocId must be non-negative: " + firstLocalDocId);
        }
        if (lastLocalDocId < firstLocalDocId) {
            throw new IllegalArgumentException("lastLocalDocId must be greater than or equal to firstLocalDocId.");
        }
        if (!Float.isFinite(averageFrequency) || averageFrequency <= 0.0f) {
            throw new IllegalArgumentException("averageFrequency must be finite and positive: " + averageFrequency);
        }
        if (targetPageBytes <= 0) {
            throw new IllegalArgumentException("targetPageBytes must be positive: " + targetPageBytes);
        }
        if (maximumCodecKindsPerList <= 0) {
            throw new IllegalArgumentException("maximumCodecKindsPerList must be positive: " + maximumCodecKindsPerList);
        }
        if (!Double.isFinite(minimumCodecSwitchGain) || minimumCodecSwitchGain < 0.0d) {
            throw new IllegalArgumentException(
                    "minimumCodecSwitchGain must be finite and non-negative: " + minimumCodecSwitchGain);
        }
    }

    /**
     * Returns the inclusive local document id span represented by the input distribution.
     *
     * @return positive inclusive document span
     */
    public int docSpan() {
        return Math.addExact(Math.subtractExact(lastLocalDocId, firstLocalDocId), 1);
    }
}
