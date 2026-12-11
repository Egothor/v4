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

import java.util.Objects;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.api.term.FieldTermKey;

/**
 * Pre-bound exact-term execution request for the Gamma G7c vertical skeleton.
 *
 * <p>The request contains a structural field-term key, a top-N retention limit, and the selected
 * G9 scoring options. It does not contain raw query text, parser AST nodes, analyzer descriptors,
 * field names, default-field policy, Boolean structure, or prefix expansion options.</p>
 *
 * <p>Instances are immutable and thread-safe. Construction performs only structural validation and
 * does not open barrels, normalize text, or allocate execution workspaces.</p>
 *
 * @param key structural exact field-term identity
 * @param topN maximum number of hits to retain; must be non-negative
 * @param scoringOptions selected scoring options
 * @param fromIndex first retained rank to materialize, zero-based and at most {@code topN}
 */
public record ExactTermExecutionRequest(FieldTermKey key, int topN, ScoringOptions scoringOptions, int fromIndex) {

    /**
     * Creates a validated exact execution request with default G9 scoring options.
     *
     * @param key structural exact field-term identity
     * @param topN maximum number of hits to retain; must be non-negative
     */
    public ExactTermExecutionRequest(final FieldTermKey key, final int topN) {
        this(key, topN, ScoringOptions.defaults());
    }

    /**
     * Creates a request that returns the complete retained prefix in rank order.
     *
     * @param key structural exact field-term identity
     * @param topN maximum number of hits to retain
     * @param scoringOptions scoring configuration
     * @throws IllegalArgumentException if the retention limit is negative
     * @throws NullPointerException if the key or scoring configuration is null
     */
    public ExactTermExecutionRequest(final FieldTermKey key, final int topN, final ScoringOptions scoringOptions) {
        this(key, topN, scoringOptions, 0);
    }

    /**
     * Creates a validated exact execution request.
     *
     * @throws NullPointerException if {@code key} is {@code null}
     * @throws IllegalArgumentException if the rank bounds are invalid
     */
    public ExactTermExecutionRequest {
        key = Objects.requireNonNull(key, "key");
        scoringOptions = Objects.requireNonNull(scoringOptions, "scoringOptions");
        if (fromIndex < 0 || fromIndex > topN) {
            throw new IllegalArgumentException("Rank offset must be within the retained prefix.");
        }
        if (topN < 0) {
            throw new IllegalArgumentException("topN must be non-negative: " + topN);
        }
    }
}
