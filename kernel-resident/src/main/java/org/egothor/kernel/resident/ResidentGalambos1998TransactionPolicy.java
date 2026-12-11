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

package org.egothor.kernel.resident;

record ResidentGalambos1998TransactionPolicy(
        int maxSourceViews,
        int maxMergeGroups,
        int maxFlatMergeFanIn,
        int maxPlacementIterations) {

    static final int DEFAULT_MAX_SOURCE_VIEWS = 512;
    static final int DEFAULT_MAX_MERGE_GROUPS = 256;
    static final int DEFAULT_MAX_FLAT_MERGE_FAN_IN = 256;
    static final int DEFAULT_MAX_PLACEMENT_ITERATIONS = 512;

    ResidentGalambos1998TransactionPolicy {
        requirePositive("maxSourceViews", maxSourceViews);
        requirePositive("maxMergeGroups", maxMergeGroups);
        requirePositive("maxFlatMergeFanIn", maxFlatMergeFanIn);
        requirePositive("maxPlacementIterations", maxPlacementIterations);
        if (maxMergeGroups > maxSourceViews) {
            throw new IllegalArgumentException("Galambos1998 max merge groups cannot exceed max source views.");
        }
        if (maxFlatMergeFanIn > maxSourceViews) {
            throw new IllegalArgumentException("Galambos1998 max flat merge fan-in cannot exceed max source views.");
        }
    }

    static ResidentGalambos1998TransactionPolicy defaults() {
        return new ResidentGalambos1998TransactionPolicy(
                DEFAULT_MAX_SOURCE_VIEWS,
                DEFAULT_MAX_MERGE_GROUPS,
                DEFAULT_MAX_FLAT_MERGE_FAN_IN,
                DEFAULT_MAX_PLACEMENT_ITERATIONS);
    }

    private static void requirePositive(final String name, final int value) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }
}
