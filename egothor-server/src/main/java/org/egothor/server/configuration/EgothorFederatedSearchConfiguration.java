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

package org.egothor.server.configuration;

/**
 * Bounded worker admission for federated search across all named metaindexes.
 *
 * <p>These limits are server controlled. An admitted request owns at most {@code perRequestBranches}
 * branch tasks; active work across all requests is bounded by {@code globalActiveBranches} and
 * waiting branch tasks by {@code globalQueuedBranches}. The configuration is immutable and safe to
 * share between the HTTP runtime and its worker pool.</p>
 *
 * @param globalActiveBranches maximum concurrently running physical search branches
 * @param globalQueuedBranches maximum waiting physical search branches
 * @param perRequestBranches maximum admitted branches from one federated request
 */
public record EgothorFederatedSearchConfiguration(
        int globalActiveBranches,
        int globalQueuedBranches,
        int perRequestBranches) {

    /** Validates finite, bounded worker and queue limits. */
    public EgothorFederatedSearchConfiguration {
        if (globalActiveBranches < 1 || globalActiveBranches > 16
                || globalQueuedBranches < 1 || globalQueuedBranches > 64
                || perRequestBranches < 1 || perRequestBranches > 4
                || perRequestBranches > globalActiveBranches) {
            throw new IllegalArgumentException("Federated search branch limits are invalid.");
        }
    }

    /**
     * Returns the approved first-release worker limits.
     *
     * @return 16 active branches, 64 queued branches and four per request
     */
    public static EgothorFederatedSearchConfiguration defaults() {
        return new EgothorFederatedSearchConfiguration(16, 64, 4);
    }
}
