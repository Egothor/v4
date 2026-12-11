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
import org.egothor.kernel.api.query.SearchDiagnostics;

/**
 * Result of query-string exact, prefix, phrase, and proximity Boolean binding and execution.
 *
 * <p>A successful result contains the underlying Boolean execution result and safe immutable
 * diagnostics, including parser recovery warnings, prefix expansion diagnostics, and
 * phrase/proximity fail-closed diagnostics when they are produced by the active options. Failure
 * results contain diagnostics only and expose no partial hits. The class is immutable,
 * thread-safe, and owns no I/O resources.</p>
 */
public final class QueryStringExactExecutionResult {

    private final QueryStringExecutionStatus status;
    private final ExactBooleanExecutionResult executionResult;
    private final ExactTermExecutionResult exactResultCompatibilityView;
    private final SearchDiagnostics diagnostics;

    private QueryStringExactExecutionResult(
            final QueryStringExecutionStatus status,
            final ExactBooleanExecutionResult executionResult,
            final ExactTermExecutionResult exactResultCompatibilityView,
            final SearchDiagnostics diagnostics) {
        this.status = Objects.requireNonNull(status, "status");
        this.executionResult = executionResult;
        this.exactResultCompatibilityView = exactResultCompatibilityView;
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        if (status == QueryStringExecutionStatus.SUCCESS && executionResult == null) {
            throw new IllegalArgumentException("Successful query-string execution requires an execution result.");
        }
        if (status != QueryStringExecutionStatus.SUCCESS && executionResult != null) {
            throw new IllegalArgumentException("Failed query-string execution must not expose an execution result.");
        }
        if (status != QueryStringExecutionStatus.SUCCESS && exactResultCompatibilityView != null) {
            throw new IllegalArgumentException("Failed query-string execution must not expose an exact result.");
        }
    }

    /**
     * Creates a successful result.
     *
     * @param executionResult successful Boolean execution result
     * @param diagnostics safe immutable diagnostics
     * @return successful query-string execution result
     */
    public static QueryStringExactExecutionResult success(
            final ExactBooleanExecutionResult executionResult,
            final SearchDiagnostics diagnostics) {
        Objects.requireNonNull(executionResult, "executionResult");
        if (executionResult.status() != ExactBooleanExecutionStatus.SUCCESS) {
            throw new IllegalArgumentException(
                    "Successful query-string execution requires successful Boolean execution.");
        }
        return new QueryStringExactExecutionResult(
                QueryStringExecutionStatus.SUCCESS,
                executionResult,
                null,
                diagnostics);
    }

    /**
     * Creates a source-compatible successful result for a single exact-term execution result.
     *
     * <p>This factory preserves the Gamma G7d provisional API shape for tests and integrations that
     * construct a query-string result from the single-term skeleton. Boolean execution uses
     * {@link #success(ExactBooleanExecutionResult, SearchDiagnostics)} internally.</p>
     *
     * @param exactResult successful exact-term execution result
     * @param diagnostics safe immutable diagnostics
     * @return successful query-string execution result
     * @throws NullPointerException if {@code exactResult} or {@code diagnostics} is {@code null}
     * @throws IllegalArgumentException if {@code exactResult} is not successful
     */
    public static QueryStringExactExecutionResult success(
            final ExactTermExecutionResult exactResult,
            final SearchDiagnostics diagnostics) {
        Objects.requireNonNull(exactResult, "exactResult");
        if (exactResult.status() != ExactTermExecutionStatus.SUCCESS) {
            throw new IllegalArgumentException("Successful query-string execution requires successful exact execution.");
        }
        final ExactBooleanExecutionResult executionResult = exactResultCompatibilityResult(exactResult);
        return new QueryStringExactExecutionResult(
                QueryStringExecutionStatus.SUCCESS,
                executionResult,
                exactResult,
                diagnostics);
    }

    /**
     * Creates a fail-closed result.
     *
     * @param status failure status
     * @param diagnostics safe immutable diagnostics
     * @return failure result
     */
    public static QueryStringExactExecutionResult failure(
            final QueryStringExecutionStatus status,
            final SearchDiagnostics diagnostics) {
        if (status == QueryStringExecutionStatus.SUCCESS) {
            throw new IllegalArgumentException("Use success for successful query-string execution.");
        }
        return new QueryStringExactExecutionResult(status, null, null, diagnostics);
    }

    /**
     * Returns terminal execution status.
     *
     * @return execution status
     */
    public QueryStringExecutionStatus status() {
        return this.status;
    }

    /**
     * Returns whether execution completed successfully.
     *
     * @return {@code true} when {@link #status()} is {@link QueryStringExecutionStatus#SUCCESS}
     */
    public boolean isSuccess() {
        return this.status == QueryStringExecutionStatus.SUCCESS;
    }

    /**
     * Returns the successful Boolean execution result.
     *
     * @return Boolean execution result
     * @throws IllegalStateException if this result is not successful
     */
    public ExactBooleanExecutionResult executionResult() {
        if (this.executionResult == null) {
            throw new IllegalStateException("No execution result is available for failed query-string execution.");
        }
        return this.executionResult;
    }

    /**
     * Returns a source-compatible exact-term result view for single-term query-string results.
     *
     * <p>For results created by G7 Boolean execution, the returned value is a compatibility
     * projection from retained Boolean hits into the historical G7d single-term hit shape. Callers
     * that need the Boolean score should prefer {@link #executionResult()}.</p>
     *
     * @return exact-term compatibility result
     * @throws IllegalStateException if this result is not successful
     */
    public ExactTermExecutionResult exactResult() {
        if (this.executionResult == null) {
            throw new IllegalStateException("No exact result is available for failed query-string execution.");
        }
        if (this.exactResultCompatibilityView != null) {
            return this.exactResultCompatibilityView;
        }
        return exactResultCompatibilityResult(this.executionResult);
    }

    /**
     * Returns immutable query diagnostics.
     *
     * @return safe diagnostics
     */
    public SearchDiagnostics diagnostics() {
        return this.diagnostics;
    }

    private static ExactBooleanExecutionResult exactResultCompatibilityResult(final ExactTermExecutionResult result) {
        final java.util.ArrayList<ExactBooleanExecutionHit> hits = new java.util.ArrayList<>(result.hits().size());
        for (final ExactTermExecutionHit hit : result.hits()) {
            hits.add(new ExactBooleanExecutionHit(
                    hit.barrelId(),
                    hit.barrelOrder(),
                    hit.barrelGeneration(),
                    hit.localDocId(),
                    hit.score()));
        }
        return ExactBooleanExecutionResult.success(hits, result.totalHits());
    }

    private static ExactTermExecutionResult exactResultCompatibilityResult(final ExactBooleanExecutionResult result) {
        final java.util.ArrayList<ExactTermExecutionHit> hits = new java.util.ArrayList<>(result.hits().size());
        for (final ExactBooleanExecutionHit hit : result.hits()) {
            hits.add(new ExactTermExecutionHit(
                    hit.barrelId(),
                    hit.barrelOrder(),
                    hit.barrelGeneration(),
                    hit.localDocId(),
                    1,
                    1,
                    hit.score()));
        }
        return ExactTermExecutionResult.success(hits, result.totalHits());
    }
}
