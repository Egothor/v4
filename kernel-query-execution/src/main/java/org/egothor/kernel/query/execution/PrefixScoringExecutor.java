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

/**
 * Executes one successful prefix expansion through the Gamma G9 scalar scoring path.
 *
 * <p>The executor is a query-execution bridge between a prefix-expansion producer and the bound
 * Boolean scorer. It accepts only already-expanded prefix evidence, keeps accepted term identities
 * as structural term hashes, uses the G9 scalar scorer preparation layer for BM25 or TF-IDF, and
 * returns retained physical hits without materializing document keys, metadata, stored fields, or
 * public result payloads. Materialization remains the caller's responsibility after final top-N
 * selection.</p>
 *
 * <p>Instances are immutable, thread-safe, and resource-free. Each invocation allocates only
 * query-local collector, binding, and cursor arrays bounded by the accepted prefix term count and
 * requested top-N size. No heap allocation is required per posting or per scored hit in traversal
 * hot loops.</p>
 */
public final class PrefixScoringExecutor {

    private final ExactBooleanExecutor executor;

    /**
     * Creates a prefix scoring executor.
     */
    public PrefixScoringExecutor() {
        this.executor = new ExactBooleanExecutor();
    }

    /**
     * Scores one successful prefix expansion against a pinned execution snapshot.
     *
     * @param snapshot execution snapshot to search
     * @param expansion successful prefix expansion result
     * @param topN positive retained-hit limit
     * @param scoringOptions scalar scoring options
     * @return successful retained physical hits or a fail-closed scoring result
     * @throws NullPointerException if {@code snapshot}, {@code expansion}, or
     *         {@code scoringOptions} is {@code null}
     * @throws IllegalArgumentException if {@code topN} is not positive or the expansion is failed
     */
    public ExactBooleanExecutionResult execute(
            final ExecutionSnapshot snapshot,
            final PrefixExpansionResult expansion,
            final int topN,
            final ScoringOptions scoringOptions) {
        return execute(snapshot, expansion, topN, 0, scoringOptions);
    }

    /**
     * Scores a prefix expansion and materializes retained ranks starting at the supplied offset.
     * Each call owns its traversal and collector. Only hits from the requested suffix are copied
     * into the result, while the total includes all matching documents in the snapshot.
     *
     * @param snapshot pinned execution snapshot borrowed for this call
     * @param expansion successful expansion bound to the snapshot
     * @param topN positive upper bound on the number of ranks retained
     * @param fromIndex non-negative first retained rank to return, zero-based
     * @param scoringOptions scalar scoring options
     * @return the ranked window and total hit count, or a scoring failure
     * @throws IllegalArgumentException if the bounds are invalid or the expansion failed
     * @throws NullPointerException if a reference argument is null
     */
    public ExactBooleanExecutionResult execute(
            final ExecutionSnapshot snapshot,
            final PrefixExpansionResult expansion,
            final int topN,
            final int fromIndex,
            final ScoringOptions scoringOptions) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(expansion, "expansion");
        Objects.requireNonNull(scoringOptions, "scoringOptions");
        if (topN <= 0 || fromIndex < 0) {
            throw new IllegalArgumentException("Prefix ranking requires a positive limit and a non-negative offset.");
        }
        if (!expansion.isSuccess()) {
            throw new IllegalArgumentException("Prefix scoring requires a successful prefix expansion.");
        }
        if (expansion.acceptedTermCount() == 0) {
            return ExactBooleanExecutionResult.success(java.util.List.of(), 0L);
        }
        final BoundExactBooleanQuery.BoundPrefix boundPrefix =
                new BoundExactBooleanQuery.BoundPrefix(expansion.fieldId(), expansion, 0);
        return this.executor.execute(snapshot, boundPrefix, topN, fromIndex, scoringOptions, null);
    }
}
