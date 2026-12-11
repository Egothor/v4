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

package org.egothor.kernel.query.parser;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.egothor.kernel.query.parser.ast.QueryExpression;
import org.egothor.kernel.query.parser.diagnostics.QueryDiagnosticSeverity;
import org.egothor.kernel.query.parser.diagnostics.QueryParseDiagnostic;
import org.egothor.kernel.query.parser.diagnostics.QueryRecoveryAction;

/**
 * Immutable result of parsing one query string.
 *
 * <p>A result is syntax-layer state only. A present AST is not executable until later layers bind
 * fields, validate analyzer compatibility, enforce field capabilities, expand prefixes, plan
 * posting cursors, verify phrase/proximity constraints, score, and collect results. Instances are
 * immutable, thread-safe, resource-free, and may be retained after parsing.</p>
 *
 * <p>The valid status matrix is:</p>
 *
 * <ul>
 *   <li>{@link QueryParseStatus#SUCCESS}: a root AST is present and no diagnostics are retained.</li>
 *   <li>{@link QueryParseStatus#RECOVERED}: recovering mode was used, at least one syntax-recovery
 *       warning is present, no error diagnostics are present, and a root AST may or may not be
 *       present. A syntax-recovery warning has {@link QueryDiagnosticSeverity#WARNING} severity and
 *       a {@link QueryRecoveryAction} other than {@link QueryRecoveryAction#NONE} or
 *       {@link QueryRecoveryAction#TRUNCATED_DIAGNOSTICS}.</li>
 *   <li>{@link QueryParseStatus#FAILED}: no root AST is present and at least one error diagnostic
 *       is present.</li>
 * </ul>
 */
public final class QueryParseResult {

    private final QueryParseStatus status;
    private final QueryParseMode mode;
    private final QueryExpression root;
    private final List<QueryParseDiagnostic> diagnostics;

    /**
     * Creates an immutable parse result.
     *
     * @param status parse status; must not be {@code null}
     * @param mode parser mode used for the parse; must not be {@code null}
     * @param root root AST node, or {@code null} when no valid AST is available
     * @param diagnostics structured diagnostics; must not be {@code null} and must not contain
     *        {@code null}
     * @throws NullPointerException if {@code status}, {@code mode}, {@code diagnostics}, or any
     *         diagnostic is {@code null}
     * @throws IllegalArgumentException if the supplied status, mode, root, and diagnostics do not
     *         match the valid result-state matrix documented by this class
     */
    public QueryParseResult(
            final QueryParseStatus status,
            final QueryParseMode mode,
            final QueryExpression root,
            final List<QueryParseDiagnostic> diagnostics) {
        this.status = Objects.requireNonNull(status, "status");
        this.mode = Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(diagnostics, "diagnostics");
        for (int index = 0; index < diagnostics.size(); index++) {
            Objects.requireNonNull(diagnostics.get(index), "diagnostics[" + index + "]");
        }
        final DiagnosticSummary diagnosticSummary = summarizeDiagnostics(diagnostics);
        if (status == QueryParseStatus.SUCCESS && root == null) {
            throw new IllegalArgumentException("Successful parse results must include a root AST node.");
        }
        if (status == QueryParseStatus.SUCCESS && !diagnostics.isEmpty()) {
            throw new IllegalArgumentException("Successful parse results must not include diagnostics.");
        }
        if (status == QueryParseStatus.FAILED && root != null) {
            throw new IllegalArgumentException("Failed parse results must not include a root AST node.");
        }
        if (status == QueryParseStatus.FAILED && !diagnosticSummary.hasError()) {
            throw new IllegalArgumentException("Failed parse results must include at least one error diagnostic.");
        }
        if (status == QueryParseStatus.RECOVERED && mode != QueryParseMode.RECOVERING) {
            throw new IllegalArgumentException("Recovered parse results require recovering parser mode.");
        }
        if (status == QueryParseStatus.RECOVERED && !diagnosticSummary.hasRecovery()) {
            throw new IllegalArgumentException("Recovered parse results must include a recovery diagnostic.");
        }
        if (status == QueryParseStatus.RECOVERED && diagnosticSummary.hasError()) {
            throw new IllegalArgumentException("Recovered parse results must not include error diagnostics.");
        }
        this.root = root;
        this.diagnostics = List.copyOf(diagnostics);
    }

    /**
     * Returns the parse status.
     *
     * @return syntax parse status
     */
    public QueryParseStatus status() {
        return this.status;
    }

    /**
     * Returns the parser mode used for the parse.
     *
     * @return parser mode
     */
    public QueryParseMode mode() {
        return this.mode;
    }

    /**
     * Returns whether this result contains a root AST node.
     *
     * @return {@code true} when {@link #root()} is non-empty
     */
    public boolean hasRoot() {
        return this.root != null;
    }

    /**
     * Returns the root AST node when parsing produced one.
     *
     * @return optional root AST node
     */
    public Optional<QueryExpression> root() {
        return Optional.ofNullable(this.root);
    }

    /**
     * Returns the immutable structured diagnostics.
     *
     * @return immutable diagnostics list
     */
    public List<QueryParseDiagnostic> diagnostics() {
        return this.diagnostics;
    }

    private static DiagnosticSummary summarizeDiagnostics(final List<QueryParseDiagnostic> diagnostics) {
        boolean hasError = false;
        boolean hasRecovery = false;
        for (final QueryParseDiagnostic diagnostic : diagnostics) {
            hasError |= diagnostic.severity() == QueryDiagnosticSeverity.ERROR;
            hasRecovery |= isSyntaxRecoveryDiagnostic(diagnostic);
        }
        return new DiagnosticSummary(hasError, hasRecovery);
    }

    private static boolean isSyntaxRecoveryDiagnostic(final QueryParseDiagnostic diagnostic) {
        return diagnostic.severity() == QueryDiagnosticSeverity.WARNING
                && diagnostic.recoveryAction() != QueryRecoveryAction.NONE
                && diagnostic.recoveryAction() != QueryRecoveryAction.TRUNCATED_DIAGNOSTICS;
    }

    private record DiagnosticSummary(boolean hasError, boolean hasRecovery) {
    }
}
