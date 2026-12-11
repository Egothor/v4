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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerCompatibilityPolicy;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.exception.KernelException;
import org.egothor.kernel.api.query.PhraseProximityOptions;
import org.egothor.kernel.api.query.PrefixExpansionClauseKind;
import org.egothor.kernel.api.query.PrefixExpansionDiagnostics;
import org.egothor.kernel.api.query.PrefixExpansionOptions;
import org.egothor.kernel.api.query.QueryStringSearchOptions;
import org.egothor.kernel.api.query.SearchDiagnostics;
import org.egothor.kernel.api.query.SearchQueryDiagnostic;
import org.egothor.kernel.api.query.SearchQueryDiagnosticCode;
import org.egothor.kernel.api.query.SearchQueryDiagnosticSeverity;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.query.execution.BoundPhraseProximityClause.BoundOrderedProximity;
import org.egothor.kernel.query.execution.BoundPhraseProximityClause.BoundPhrase;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundExactAnd;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundExactNot;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundExactOr;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundPhraseProximity;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundPrefix;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundExactTerm;
import org.egothor.kernel.query.parser.QueryParseMode;
import org.egothor.kernel.query.parser.QueryParseOptions;
import org.egothor.kernel.query.parser.QueryParseResult;
import org.egothor.kernel.query.parser.QueryParseStatus;
import org.egothor.kernel.query.parser.QueryStringParser;
import org.egothor.kernel.query.parser.ast.BooleanExpression;
import org.egothor.kernel.query.parser.ast.FieldScopeExpression;
import org.egothor.kernel.query.parser.ast.OccurrenceExpression;
import org.egothor.kernel.query.parser.ast.ParenthesizedExpression;
import org.egothor.kernel.query.parser.ast.PhraseAtom;
import org.egothor.kernel.query.parser.ast.PrefixAtom;
import org.egothor.kernel.query.parser.ast.ProximityAtom;
import org.egothor.kernel.query.parser.ast.QueryBooleanOperator;
import org.egothor.kernel.query.parser.ast.QueryExpression;
import org.egothor.kernel.query.parser.ast.QueryOccurrence;
import org.egothor.kernel.query.parser.ast.SourceSpan;
import org.egothor.kernel.query.parser.ast.TermAtom;
import org.egothor.kernel.query.parser.diagnostics.QueryDiagnosticCode;
import org.egothor.kernel.query.parser.diagnostics.QueryDiagnosticSeverity;
import org.egothor.kernel.query.parser.diagnostics.QueryParseDiagnostic;

/**
 * Binds the Gamma G6 query-string AST to Gamma exact, prefix, phrase, and proximity Boolean execution.
 *
 * <p>This executor implements the G7f exact and prefix Boolean subset: exact terms, valid trailing
 * prefix atoms, implicit and explicit {@code AND}, {@code OR}, {@code +}, {@code -}, {@code !},
 * field scopes, semantic parentheses, positive-anchor validation, and Gamma G8c phrase/proximity
 * binding reductions. Single-token phrases and phrase/proximity reductions to one retained term
 * may execute as exact terms. Multi-term phrase/proximity clauses execute only when the explicit
 * query-string context carries a positional execution snapshot. This class does not implement
 * general wildcard execution, phrase boosts, payload scoring, CNF conversion, optimizer behavior,
 * final G9 scoring, complement lists, full-scan pure-negative execution, or production benchmark
 * claims.</p>
 *
 * <p>Instances are immutable and thread-safe. Parsing, binding, diagnostics construction, and
 * analyzer normalization happen once per query outside posting traversal. Boolean posting
 * traversal, liveDocs enforcement, field-length scoring, and deterministic top-N retention are
 * delegated to {@link ExactBooleanExecutor}.</p>
 */
public final class QueryStringExactExecutor {

    private final ExactBooleanExecutor exactBooleanExecutor;

    /**
     * Creates a query-string executor backed by a stateless G7 Boolean executor.
     */
    public QueryStringExactExecutor() {
        this(new ExactBooleanExecutor());
    }

    /**
     * Creates a source-compatible query-string executor.
     *
     * <p>The supplied G7c exact-term executor is accepted to preserve the Gamma G7d provisional
     * constructor shape. Gamma G7 Boolean execution is implemented by this class through
     * {@link ExactBooleanExecutor}; the exact-term executor is not used.</p>
     *
     * @param exactExecutor retained G7d constructor parameter; must not be {@code null}
     * @throws NullPointerException if {@code exactExecutor} is {@code null}
     */
    public QueryStringExactExecutor(final ExactTermExecutor exactExecutor) {
        this(new ExactBooleanExecutor());
        Objects.requireNonNull(exactExecutor, "exactExecutor");
    }

    QueryStringExactExecutor(final ExactBooleanExecutor exactBooleanExecutor) {
        this.exactBooleanExecutor = Objects.requireNonNull(exactBooleanExecutor, "exactBooleanExecutor");
    }

    /**
     * Parses, binds, and executes one query string against a pinned execution snapshot.
     *
     * <p>This source-compatible overload executes the exact Boolean subset only. It does not
     * discover prefix services from {@code snapshot} with {@code instanceof}; callers that need the
     * G7f prefix contract must use {@link #execute(QueryStringExecutionContext,
     * QueryStringExactExecutionRequest)}.</p>
     *
     * @param snapshot execution snapshot to search
     * @param request query-string execution request
     * @return successful exact-only Boolean result or a fail-closed diagnostic result
     * @throws NullPointerException if {@code snapshot} or {@code request} is {@code null}
     */
    public QueryStringExactExecutionResult execute(
            final ExecutionSnapshot snapshot,
            final QueryStringExactExecutionRequest request) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(request, "request");
        return executeExactOnly(snapshot, request);
    }

    /**
     * Parses, binds, and executes one query string against an explicit query-string context.
     *
     * <p>The context carries the snapshot-bound prefix expansion port, prefix normalizer, and
     * optional phrase/proximity normalizer used by the Gamma G7f/G8 binding path. Prefix atoms are
     * normalized and expanded before posting traversal; accepted primitive term identities then
     * participate as one logical prefix clause rather than as a rewritten query-string tree.
     * Phrase/proximity atoms use a whole-clause normalizer during binding and read positions only
     * when the context also carries an explicit aligned positional snapshot.</p>
     *
     * @param context explicit query-string execution context
     * @param request query-string execution request
     * @return successful Boolean result or a fail-closed diagnostic result
     * @throws NullPointerException if {@code context} or {@code request} is {@code null}
     */
    public QueryStringExactExecutionResult execute(
            final QueryStringExecutionContext context,
            final QueryStringExactExecutionRequest request) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(request, "request");
        return executeWithPrefixContext(context, request);
    }

    QueryStringBindingResult bindForPlanning(
            final QueryStringExecutionContext executionContext,
            final QueryStringExactExecutionRequest request) {
        Objects.requireNonNull(executionContext, "executionContext");
        Objects.requireNonNull(request, "request");
        final ArrayList<SearchQueryDiagnostic> diagnostics = new ArrayList<>(4);
        final ArrayList<PrefixExpansionDiagnostics> prefixDiagnostics = new ArrayList<>(2);
        final QueryStringSearchOptions queryOptions = request.options().queryStringOptions();
        final QueryParseMode mode = queryOptions.recoveredParseExecutionEnabled()
                ? QueryParseMode.RECOVERING
                : QueryParseMode.STRICT;
        final QueryParseResult parseResult = QueryStringParser.parse(request.query(), parseOptions(request, mode));
        final SearchQueryDiagnosticCode unsupportedRecoveredCode = appendParserDiagnostics(parseResult, diagnostics);
        if (parseResult.status() == QueryParseStatus.FAILED || !parseResult.hasRoot()) {
            if (!queryOptions.recoveredParseExecutionEnabled()) {
                diagnostics.add(diagnostic(
                        SearchQueryDiagnosticCode.RECOVERED_EXECUTION_DISABLED,
                        SearchQueryDiagnosticSeverity.ERROR,
                        new SourceSpan(0, 0),
                        "Recovering query-string parse execution is disabled."));
            }
            return bindingResult(QueryStringExecutionStatus.PARSE_FAILED, null, null, prefixDiagnostics, diagnostics);
        }
        final QueryExpression root = parseResult.root().orElseThrow();
        if (unsupportedRecoveredCode != null) {
            diagnostics.add(unsupportedRecoveredDiagnostic(unsupportedRecoveredCode, root.sourceSpan()));
            return bindingResult(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, null, null, prefixDiagnostics, diagnostics);
        }
        if (!validateStructuralAnchors(root, diagnostics)) {
            return bindingResult(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, null, null, prefixDiagnostics, diagnostics);
        }

        final BindingContext context = new BindingContext(
                queryOptions,
                request.schemaSnapshot(),
                request.normalizer(),
                request.termHashFunction(),
                request.options().prefixExpansionOptions(),
                executionContext.prefixExpansionContext(),
                executionContext.prefixNormalizer(),
                executionContext.phraseProximityNormalizer(),
                request.options().phraseProximityOptions(),
                prefixDiagnostics,
                diagnostics);
        final BoundExactBooleanQuery bound = bind(root, null, context);
        if (bound == null) {
            return bindingResult(statusForDiagnostics(diagnostics), null, context, prefixDiagnostics, diagnostics);
        }
        if (!bound.hasPositiveAnchor()) {
            appendRootAnchorDiagnostic(root, diagnostics);
            return bindingResult(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, bound, context, prefixDiagnostics, diagnostics);
        }
        return bindingResult(QueryStringExecutionStatus.SUCCESS, bound, context, prefixDiagnostics, diagnostics);
    }

    private QueryStringExactExecutionResult executeExactOnly(
            final ExecutionSnapshot snapshot,
            final QueryStringExactExecutionRequest request) {
        final ArrayList<SearchQueryDiagnostic> diagnostics = new ArrayList<>(4);
        final ArrayList<PrefixExpansionDiagnostics> prefixDiagnostics = new ArrayList<>(0);
        final QueryStringSearchOptions queryOptions = request.options().queryStringOptions();
        final QueryParseMode mode = queryOptions.recoveredParseExecutionEnabled()
                ? QueryParseMode.RECOVERING
                : QueryParseMode.STRICT;
        final QueryParseResult parseResult = QueryStringParser.parse(
                request.query(),
                parseOptions(request, mode));
        final SearchQueryDiagnosticCode unsupportedRecoveredCode = appendParserDiagnostics(parseResult, diagnostics);
        if (parseResult.status() == QueryParseStatus.FAILED || !parseResult.hasRoot()) {
            if (!queryOptions.recoveredParseExecutionEnabled()) {
                diagnostics.add(diagnostic(
                        SearchQueryDiagnosticCode.RECOVERED_EXECUTION_DISABLED,
                        SearchQueryDiagnosticSeverity.ERROR,
                        new SourceSpan(0, 0),
                        "Recovering query-string parse execution is disabled."));
            }
            return failure(QueryStringExecutionStatus.PARSE_FAILED, prefixDiagnostics, diagnostics);
        }
        if (unsupportedRecoveredCode != null) {
            diagnostics.add(unsupportedRecoveredDiagnostic(
                    unsupportedRecoveredCode,
                    parseResult.root().orElseThrow().sourceSpan()));
            return failure(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, prefixDiagnostics, diagnostics);
        }
        if (!validateStructuralAnchors(parseResult.root().orElseThrow(), diagnostics)) {
            return failure(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, prefixDiagnostics, diagnostics);
        }

        final BindingContext context = new BindingContext(
                queryOptions,
                request.schemaSnapshot(),
                request.normalizer(),
                request.termHashFunction(),
                request.options().prefixExpansionOptions(),
                null,
                null,
                null,
                request.options().phraseProximityOptions(),
                prefixDiagnostics,
                diagnostics);
        final BoundExactBooleanQuery bound = bind(
                parseResult.root().orElseThrow(),
                null,
                context);
        if (bound == null) {
            return failure(statusForDiagnostics(diagnostics), prefixDiagnostics, diagnostics);
        }
        if (bound.hasPhraseProximityClause()) {
            return failure(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, prefixDiagnostics, diagnostics);
        }
        if (!bound.hasPositiveAnchor()) {
            appendRootAnchorDiagnostic(parseResult.root().orElseThrow(), diagnostics);
            return failure(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, prefixDiagnostics, diagnostics);
        }

        final ExactBooleanExecutionResult executionResult = this.exactBooleanExecutor.execute(
                snapshot,
                bound,
                request.topN(),
                request.fromIndex(),
                request.options().scoringOptions(),
                null);
        if (executionResult.status() != ExactBooleanExecutionStatus.SUCCESS) {
            appendExecutionFailureDiagnostic(executionResult.status(), diagnostics);
            return failure(QueryStringExecutionStatus.EXECUTION_FAILED, prefixDiagnostics, diagnostics);
        }
        appendScoreDiagnostics(executionResult, diagnostics);
        return QueryStringExactExecutionResult.success(executionResult, diagnostics(prefixDiagnostics, diagnostics));
    }

    private QueryStringExactExecutionResult executeWithPrefixContext(
            final QueryStringExecutionContext executionContext,
            final QueryStringExactExecutionRequest request) {
        final ArrayList<SearchQueryDiagnostic> diagnostics = new ArrayList<>(4);
        final ArrayList<PrefixExpansionDiagnostics> prefixDiagnostics = new ArrayList<>(2);
        final QueryStringSearchOptions queryOptions = request.options().queryStringOptions();
        final QueryParseMode mode = queryOptions.recoveredParseExecutionEnabled()
                ? QueryParseMode.RECOVERING
                : QueryParseMode.STRICT;
        final QueryParseResult parseResult = QueryStringParser.parse(
                request.query(),
                parseOptions(request, mode));
        final SearchQueryDiagnosticCode unsupportedRecoveredCode = appendParserDiagnostics(parseResult, diagnostics);
        if (parseResult.status() == QueryParseStatus.FAILED || !parseResult.hasRoot()) {
            if (!queryOptions.recoveredParseExecutionEnabled()) {
                diagnostics.add(diagnostic(
                        SearchQueryDiagnosticCode.RECOVERED_EXECUTION_DISABLED,
                        SearchQueryDiagnosticSeverity.ERROR,
                        new SourceSpan(0, 0),
                        "Recovering query-string parse execution is disabled."));
            }
            return failure(QueryStringExecutionStatus.PARSE_FAILED, prefixDiagnostics, diagnostics);
        }
        if (unsupportedRecoveredCode != null) {
            diagnostics.add(unsupportedRecoveredDiagnostic(
                    unsupportedRecoveredCode,
                    parseResult.root().orElseThrow().sourceSpan()));
            return failure(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, prefixDiagnostics, diagnostics);
        }
        if (!validateStructuralAnchors(parseResult.root().orElseThrow(), diagnostics)) {
            return failure(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, prefixDiagnostics, diagnostics);
        }

        final BindingContext context = new BindingContext(
                queryOptions,
                request.schemaSnapshot(),
                request.normalizer(),
                request.termHashFunction(),
                request.options().prefixExpansionOptions(),
                executionContext.prefixExpansionContext(),
                executionContext.prefixNormalizer(),
                executionContext.phraseProximityNormalizer(),
                request.options().phraseProximityOptions(),
                prefixDiagnostics,
                diagnostics);
        final BoundExactBooleanQuery bound = bind(
                parseResult.root().orElseThrow(),
                null,
                context);
        if (bound == null) {
            return failure(statusForDiagnostics(diagnostics), prefixDiagnostics, diagnostics);
        }
        if (!bound.hasPositiveAnchor()) {
            appendRootAnchorDiagnostic(parseResult.root().orElseThrow(), diagnostics);
            return failure(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, prefixDiagnostics, diagnostics);
        }

        final ExactBooleanExecutionResult executionResult;
        if (bound.hasPhraseProximityClause()) {
            if (!executionContext.hasPositionalSnapshot()) {
                diagnostics.add(diagnostic(
                        SearchQueryDiagnosticCode.PHRASE_PROXIMITY_EXECUTION_UNAVAILABLE,
                        SearchQueryDiagnosticSeverity.ERROR,
                        new SourceSpan(0, 0),
                        "Phrase/proximity query-string execution requires an explicit positional execution context."));
                return failure(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, prefixDiagnostics, diagnostics);
            }
            try (PhraseProximityExecutionContext phraseContext = PhraseProximityExecutionContext.forQuery(
                    executionContext.positionalSnapshot(),
                    request.options().phraseProximityOptions(),
                    bound)) {
                executionResult = this.exactBooleanExecutor.execute(
                        executionContext.snapshot(),
                        bound,
                        request.topN(),
                        request.fromIndex(),
                        request.options().scoringOptions(),
                        phraseContext);
                if (phraseContext.cleanupFailed()) {
                    appendExecutionFailureDiagnostic(executionResult.status(), diagnostics);
                    appendPositionCleanupDiagnostic(diagnostics);
                    return failure(QueryStringExecutionStatus.EXECUTION_FAILED, prefixDiagnostics, diagnostics);
                }
            } catch (final KernelException | IllegalStateException exception) {
                diagnostics.add(diagnostic(
                        SearchQueryDiagnosticCode.EXECUTION_FAILURE,
                        SearchQueryDiagnosticSeverity.ERROR,
                        new SourceSpan(0, 0),
                        "Phrase/proximity query-string execution failed closed."));
                return failure(QueryStringExecutionStatus.EXECUTION_FAILED, prefixDiagnostics, diagnostics);
            }
        } else {
            executionResult = this.exactBooleanExecutor.execute(
                    executionContext.snapshot(),
                    bound,
                    request.topN(),
                    request.fromIndex(),
                    request.options().scoringOptions(),
                    null);
        }
        if (executionResult.status() != ExactBooleanExecutionStatus.SUCCESS) {
            appendExecutionFailureDiagnostic(executionResult.status(), diagnostics);
            return failure(QueryStringExecutionStatus.EXECUTION_FAILED, prefixDiagnostics, diagnostics);
        }
        appendScoreDiagnostics(executionResult, diagnostics);
        return QueryStringExactExecutionResult.success(executionResult, diagnostics(prefixDiagnostics, diagnostics));
    }

    private static BoundExactBooleanQuery bind(
            final QueryExpression expression,
            final String scopedFieldName,
            final BindingContext context) {
        if (expression instanceof TermAtom termAtom) {
            final String fieldName = resolveFieldName(
                    scopedFieldName,
                    context.queryOptions(),
                    termAtom.sourceSpan(),
                    context.diagnostics());
            if (fieldName == null) {
                return null;
            }
            return bindTerm(fieldName, termAtom, context);
        }
        if (expression instanceof PrefixAtom prefixAtom) {
            final String fieldName = resolveFieldName(
                    scopedFieldName,
                    context.queryOptions(),
                    prefixAtom.sourceSpan(),
                    context.diagnostics());
            if (fieldName == null) {
                return null;
            }
            return bindPrefix(fieldName, prefixAtom, context);
        }
        if (expression instanceof PhraseAtom phraseAtom) {
            final String fieldName = resolveFieldName(
                    scopedFieldName,
                    context.queryOptions(),
                    phraseAtom.sourceSpan(),
                    context.diagnostics());
            if (fieldName == null) {
                return null;
            }
            return bindPhrase(fieldName, phraseAtom, context);
        }
        if (expression instanceof ProximityAtom proximityAtom) {
            final String fieldName = resolveFieldName(
                    scopedFieldName,
                    context.queryOptions(),
                    proximityAtom.sourceSpan(),
                    context.diagnostics());
            if (fieldName == null) {
                return null;
            }
            return bindProximity(fieldName, proximityAtom, context);
        }
        if (expression instanceof ParenthesizedExpression parenthesizedExpression) {
            return bind(parenthesizedExpression.expression(), scopedFieldName, context);
        }
        if (expression instanceof FieldScopeExpression fieldScopeExpression) {
            return bind(fieldScopeExpression.expression(), fieldScopeExpression.fieldName(), context);
        }
        if (expression instanceof OccurrenceExpression occurrenceExpression) {
            final BoundExactBooleanQuery operand = bind(
                    occurrenceExpression.expression(),
                    scopedFieldName,
                    context);
            if (operand == null) {
                return null;
            }
            if (occurrenceExpression.occurrence() == QueryOccurrence.REQUIRED) {
                return operand;
            }
            if (operand.hasDegradedPrefixOmission()) {
                context.diagnostics().add(diagnostic(
                        SearchQueryDiagnosticCode.NEGATIVE_PREFIX_DEGRADED_UNSUPPORTED,
                        SearchQueryDiagnosticSeverity.ERROR,
                        occurrenceExpression.sourceSpan(),
                        "Prohibited prefix query-string clauses cannot execute with degraded prefix omissions."));
                return null;
            }
            if (!operand.hasPositiveAnchor()) {
                context.diagnostics().add(diagnostic(
                        SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED,
                        SearchQueryDiagnosticSeverity.ERROR,
                        occurrenceExpression.sourceSpan(),
                        "Chained negative query-string clauses are unsupported in Gamma G7f."));
                return null;
            }
            return new BoundExactNot(operand);
        }
        if (expression instanceof BooleanExpression booleanExpression) {
            return bindBoolean(booleanExpression, scopedFieldName, context);
        }
        appendUnsupportedDiagnostic(expression, context.diagnostics());
        return null;
    }

    private static BoundExactBooleanQuery bindBoolean(
            final BooleanExpression booleanExpression,
            final String scopedFieldName,
            final BindingContext context) {
        final ArrayList<BoundExactBooleanQuery> operands = new ArrayList<>(booleanExpression.operands().size());
        for (final QueryExpression operandExpression : booleanExpression.operands()) {
            final BoundExactBooleanQuery operand = bind(operandExpression, scopedFieldName, context);
            if (operand == null) {
                return null;
            }
            if (booleanExpression.operator() == QueryBooleanOperator.OR && !operand.hasPositiveAnchor()) {
                context.diagnostics().add(diagnostic(
                        SearchQueryDiagnosticCode.OR_BRANCH_WITHOUT_POSITIVE_ANCHOR,
                        SearchQueryDiagnosticSeverity.ERROR,
                        operandExpression.sourceSpan(),
                        "Every Gamma G8 OR branch requires at least one positive executable anchor."));
                return null;
            }
            operands.add(operand);
        }
        if (booleanExpression.operator() == QueryBooleanOperator.OR) {
            return new BoundExactOr(operands);
        }
        return new BoundExactAnd(operands);
    }

    private static BoundExactTerm bindTerm(
            final String fieldName,
            final TermAtom termAtom,
            final BindingContext context) {
        final FieldDefinition field = context.resolveField(fieldName, termAtom.sourceSpan());
        if (field == null) {
            return null;
        }
        if (!field.capabilities().contains(FieldCapability.EXACT_TERM_SEARCH)) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.FIELD_CAPABILITY_MISMATCH,
                    SearchQueryDiagnosticSeverity.ERROR,
                    termAtom.sourceSpan(),
                    "Resolved field does not declare exact term search capability."));
            return null;
        }
        final AnalyzerProfileDescriptor analyzer = context.resolveAnalyzer(field.analyzerId(), termAtom.sourceSpan());
        if (analyzer == null) {
            return null;
        }
        final ExactTermNormalizationResult normalized = context.normalizer().normalizeExactTerm(
                new ExactTermNormalizationRequest(
                        field.fieldId().value(),
                        field.name(),
                        analyzer,
                        termAtom.term()));
        if (normalized.status() != ExactTermNormalizationStatus.SUCCESS) {
            appendNormalizationDiagnostic(normalized.status(), termAtom.sourceSpan(), context.diagnostics());
            return null;
        }
        final byte[] canonicalTermBytes = normalized.canonicalTermBytes();
        final long[] hash = context.hashScratch();
        context.termHashFunction().hashInto(field.analyzerId(), canonicalTermBytes, 0, canonicalTermBytes.length, hash);
        return new BoundExactTerm(field.fieldId().value(), hash[0], hash[1], context.nextSourceOrder());
    }

    private static BoundPrefix bindPrefix(
            final String fieldName,
            final PrefixAtom prefixAtom,
            final BindingContext context) {
        if (context.prefixExpansionContext() == null || context.prefixNormalizer() == null) {
            appendUnsupportedDiagnostic(prefixAtom, context.diagnostics());
            return null;
        }
        final FieldDefinition field = context.resolveField(fieldName, prefixAtom.sourceSpan());
        if (field == null) {
            return null;
        }
        if (!field.capabilities().contains(FieldCapability.PREFIX_SEARCH)) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.FIELD_CAPABILITY_MISMATCH,
                    SearchQueryDiagnosticSeverity.ERROR,
                    prefixAtom.sourceSpan(),
                    "Resolved field does not declare prefix search capability."));
            return null;
        }
        final AnalyzerProfileDescriptor analyzer = context.resolveAnalyzer(field.analyzerId(), prefixAtom.sourceSpan());
        if (analyzer == null) {
            return null;
        }
        final PrefixNormalizationResult normalized = context.prefixNormalizer().normalizePrefix(
                new PrefixNormalizationRequest(
                        field.fieldId().value(),
                        field.name(),
                        analyzer,
                        prefixAtom.prefix()));
        if (normalized.status() != PrefixNormalizationStatus.SUCCESS) {
            appendPrefixNormalizationDiagnostic(normalized.status(), prefixAtom.sourceSpan(), context.diagnostics());
            return null;
        }
        if (!normalized.analyzerId().equals(field.analyzerId())) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE,
                    SearchQueryDiagnosticSeverity.ERROR,
                    prefixAtom.sourceSpan(),
                    "Prefix normalization returned an analyzer identity different from the target field analyzer."));
            return null;
        }
        final byte[] canonicalPrefixBytes = normalized.canonicalPrefixBytes();
        final PrefixExpansionResult expansion = context.prefixExpansionContext().expandPrefix(
                new PrefixExpansionRequest(
                        field.fieldId().value(),
                        field.analyzerId(),
                        canonicalPrefixBytes,
                        context.prefixExpansionOptions(),
                        PrefixExpansionClauseKind.PREFIX_QUERY));
        appendPrefixDiagnostics(expansion, context.prefixDiagnostics());
        if (!expansion.isSuccess()) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.EXECUTION_FAILURE,
                    SearchQueryDiagnosticSeverity.ERROR,
                    prefixAtom.sourceSpan(),
                    "Prefix query-string expansion failed closed before posting execution."));
            return null;
        }
        if (expansion.fieldId() != field.fieldId().value()
                || expansion.barrelCount() != context.prefixExpansionContext().barrelCount()) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.EXECUTION_FAILURE,
                    SearchQueryDiagnosticSeverity.ERROR,
                    prefixAtom.sourceSpan(),
                    "Prefix expansion result did not match the bound field or pinned snapshot."));
            return null;
        }
        return new BoundPrefix(
                field.fieldId().value(),
                expansion,
                context.reserveSourceOrders(expansion.acceptedTermCount()));
    }

    private static BoundExactBooleanQuery bindPhrase(
            final String fieldName,
            final PhraseAtom phraseAtom,
            final BindingContext context) {
        if (context.phraseProximityNormalizer() == null) {
            appendUnsupportedDiagnostic(phraseAtom, context.diagnostics());
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        if (!context.reservePhraseProximityClause(phraseAtom.sourceSpan())) {
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        if (containsPhraseInternalWildcard(phraseAtom.text())) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.PHRASE_PROXIMITY_WILDCARD_UNSUPPORTED,
                    SearchQueryDiagnosticSeverity.ERROR,
                    phraseAtom.sourceSpan(),
                    "Wildcard or prefix syntax inside phrase query-string clauses is unsupported in Gamma G8."));
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        final FieldDefinition field = context.resolveField(fieldName, phraseAtom.sourceSpan());
        if (field == null) {
            return null;
        }
        final AnalyzerProfileDescriptor analyzer = context.resolveAnalyzer(field.analyzerId(), phraseAtom.sourceSpan());
        if (analyzer == null) {
            return null;
        }
        final PhraseProximityNormalizationResult normalized =
                context.phraseProximityNormalizer().normalizePhraseProximity(
                        new PhraseProximityNormalizationRequest(
                                field.fieldId().value(),
                                field.name(),
                                analyzer,
                                phraseAtom.text(),
                                PhraseProximityNormalizationMode.PHRASE,
                                context.phraseProximityOptions()));
        if (normalized.status() != PhraseProximityNormalizationStatus.SUCCESS) {
            appendPhraseProximityNormalizationDiagnostic(
                    normalized.status(),
                    phraseAtom.sourceSpan(),
                    context.diagnostics());
            if (normalized.status() == PhraseProximityNormalizationStatus.NO_RETAINED_TERMS) {
                context.phraseProximityBindings().recordNoExecutable();
            } else {
                context.phraseProximityBindings().recordFailClosed();
            }
            return null;
        }
        if (!normalized.analyzerId().equals(field.analyzerId())) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE,
                    SearchQueryDiagnosticSeverity.ERROR,
                    phraseAtom.sourceSpan(),
                    "Phrase normalization returned an analyzer identity different from the target field analyzer."));
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        if (!context.reserveRetainedPhraseProximityTerms(normalized.retainedTermCount(), phraseAtom.sourceSpan())) {
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        final PhraseTermHashes hashes = hashPhraseTerms(field, normalized, context);
        if (normalized.retainedTermCount() == 1) {
            if (!field.capabilities().contains(FieldCapability.EXACT_TERM_SEARCH)) {
                context.diagnostics().add(diagnostic(
                        SearchQueryDiagnosticCode.FIELD_CAPABILITY_MISMATCH,
                        SearchQueryDiagnosticSeverity.ERROR,
                        phraseAtom.sourceSpan(),
                        "Phrase exact fallback requires exact term search capability."));
                return null;
            }
            if (normalized.exactLiteral()) {
                context.diagnostics().add(diagnostic(
                        SearchQueryDiagnosticCode.SINGLE_TOKEN_PHRASE_EXACT_LITERAL,
                        SearchQueryDiagnosticSeverity.WARNING,
                        phraseAtom.sourceSpan(),
                        "Single-token phrase query-string clause bound as an exact literal term."));
            }
            context.phraseProximityBindings().recordExactFallback();
            return new BoundExactTerm(
                    field.fieldId().value(),
                    hashes.high(0),
                    hashes.low(0),
                    context.nextSourceOrder());
        }
        if (!field.capabilities().contains(FieldCapability.POSITIONAL_SEARCH)) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NON_POSITIONAL_FIELD,
                    SearchQueryDiagnosticSeverity.ERROR,
                    phraseAtom.sourceSpan(),
                    "Multi-term phrase query-string clauses require positional field capability."));
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        final BoundPhrase phrase = new BoundPhrase(
                field.fieldId().value(),
                context.phraseProximityBindings().nextClauseId(),
                context.reserveSourceOrders(normalized.retainedTermCount()),
                phraseAtom.sourceSpan(),
                hashes.highs(),
                hashes.lows(),
                normalized.retainedTermCount(),
                normalized.relativePositions());
        context.phraseProximityBindings().recordVerifierInput(phrase);
        return new BoundPhraseProximity(phrase);
    }

    private static BoundExactBooleanQuery bindProximity(
            final String fieldName,
            final ProximityAtom proximityAtom,
            final BindingContext context) {
        if (context.phraseProximityNormalizer() == null) {
            appendUnsupportedDiagnostic(proximityAtom, context.diagnostics());
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        if (!context.reservePhraseProximityClause(proximityAtom.sourceSpan())) {
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        if (proximityAtom.distance() > context.phraseProximityOptions().maxProximityDistance()) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.PROXIMITY_DISTANCE_OUT_OF_RANGE,
                    SearchQueryDiagnosticSeverity.ERROR,
                    proximityAtom.sourceSpan(),
                    "Proximity query-string distance exceeds the configured maximum."));
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        final FieldDefinition field = context.resolveField(fieldName, proximityAtom.sourceSpan());
        if (field == null) {
            return null;
        }
        final AnalyzerProfileDescriptor analyzer = context.resolveAnalyzer(field.analyzerId(), proximityAtom.sourceSpan());
        if (analyzer == null) {
            return null;
        }
        final PhraseProximityNormalizationResult left = normalizeProximityOperand(
                field,
                analyzer,
                proximityAtom.leftOperand(),
                proximityAtom.leftOperandSpan(),
                context);
        if (left == null) {
            return null;
        }
        final PhraseProximityNormalizationResult right = normalizeProximityOperand(
                field,
                analyzer,
                proximityAtom.rightOperand(),
                proximityAtom.rightOperandSpan(),
                context);
        if (right == null) {
            return null;
        }
        final int retainedTermCount = left.retainedTermCount() + right.retainedTermCount();
        if (retainedTermCount == 0) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NO_EXECUTABLE_TERMS,
                    SearchQueryDiagnosticSeverity.ERROR,
                    proximityAtom.sourceSpan(),
                    "Proximity query-string analysis retained no executable terms."));
            context.phraseProximityBindings().recordNoExecutable();
            return null;
        }
        if (!context.reserveRetainedPhraseProximityTerms(retainedTermCount, proximityAtom.sourceSpan())) {
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        if (retainedTermCount == 1) {
            if (!field.capabilities().contains(FieldCapability.EXACT_TERM_SEARCH)) {
                context.diagnostics().add(diagnostic(
                        SearchQueryDiagnosticCode.FIELD_CAPABILITY_MISMATCH,
                        SearchQueryDiagnosticSeverity.ERROR,
                        proximityAtom.sourceSpan(),
                        "Proximity exact fallback requires exact term search capability."));
                return null;
            }
            final PhraseTermHashes hashes = retainedTermHashes(field, left, right, context);
            context.phraseProximityBindings().recordExactFallback();
            return new BoundExactTerm(
                    field.fieldId().value(),
                    hashes.high(0),
                    hashes.low(0),
                    context.nextSourceOrder());
        }
        if (retainedTermCount != 2) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.PROXIMITY_TERM_COUNT_INVALID,
                    SearchQueryDiagnosticSeverity.ERROR,
                    proximityAtom.sourceSpan(),
                    "Proximity query-string analysis must retain exactly two terms for positional verification."));
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        if (!field.capabilities().contains(FieldCapability.POSITIONAL_SEARCH)) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NON_POSITIONAL_FIELD,
                    SearchQueryDiagnosticSeverity.ERROR,
                    proximityAtom.sourceSpan(),
                    "Proximity query-string clauses require positional field capability."));
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        final PhraseTermHashes hashes = retainedTermHashes(field, left, right, context);
        final BoundOrderedProximity proximity = new BoundOrderedProximity(
                field.fieldId().value(),
                context.phraseProximityBindings().nextClauseId(),
                context.reserveSourceOrders(retainedTermCount),
                proximityAtom.sourceSpan(),
                hashes.high(0),
                hashes.low(0),
                hashes.high(1),
                hashes.low(1),
                proximityAtom.distance());
        context.phraseProximityBindings().recordVerifierInput(proximity);
        return new BoundPhraseProximity(proximity);
    }

    private static PhraseProximityNormalizationResult normalizeProximityOperand(
            final FieldDefinition field,
            final AnalyzerProfileDescriptor analyzer,
            final String operand,
            final SourceSpan span,
            final BindingContext context) {
        final PhraseProximityNormalizationResult normalized =
                context.phraseProximityNormalizer().normalizePhraseProximity(
                        new PhraseProximityNormalizationRequest(
                                field.fieldId().value(),
                                field.name(),
                                analyzer,
                                operand,
                                PhraseProximityNormalizationMode.PROXIMITY_OPERAND,
                                context.phraseProximityOptions()));
        if (normalized.status() == PhraseProximityNormalizationStatus.NO_RETAINED_TERMS) {
            return normalized;
        }
        if (normalized.status() != PhraseProximityNormalizationStatus.SUCCESS) {
            appendPhraseProximityNormalizationDiagnostic(normalized.status(), span, context.diagnostics());
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        if (!normalized.analyzerId().equals(field.analyzerId())) {
            context.diagnostics().add(diagnostic(
                    SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE,
                    SearchQueryDiagnosticSeverity.ERROR,
                    span,
                    "Proximity normalization returned an analyzer identity different from the target field analyzer."));
            context.phraseProximityBindings().recordFailClosed();
            return null;
        }
        return normalized;
    }

    private static PhraseTermHashes retainedTermHashes(
            final FieldDefinition field,
            final PhraseProximityNormalizationResult left,
            final PhraseProximityNormalizationResult right,
            final BindingContext context) {
        final int retainedTermCount = left.retainedTermCount() + right.retainedTermCount();
        final long[] highs = new long[retainedTermCount];
        final long[] lows = new long[retainedTermCount];
        int outputIndex = hashResultTerms(field, left, context, highs, lows, 0);
        hashResultTerms(field, right, context, highs, lows, outputIndex);
        return new PhraseTermHashes(highs, lows);
    }

    private static PhraseTermHashes hashPhraseTerms(
            final FieldDefinition field,
            final PhraseProximityNormalizationResult normalized,
            final BindingContext context) {
        final long[] highs = new long[normalized.retainedTermCount()];
        final long[] lows = new long[normalized.retainedTermCount()];
        hashResultTerms(field, normalized, context, highs, lows, 0);
        return new PhraseTermHashes(highs, lows);
    }

    private static int hashResultTerms(
            final FieldDefinition field,
            final PhraseProximityNormalizationResult normalized,
            final BindingContext context,
            final long[] highs,
            final long[] lows,
            final int startIndex) {
        final byte[] bytes = normalized.canonicalTermBytes();
        final int[] offsets = normalized.termOffsets();
        final int[] lengths = normalized.termLengths();
        final long[] hash = context.hashScratch();
        int outputIndex = startIndex;
        for (int index = 0; index < offsets.length; index++) {
            context.termHashFunction().hashInto(
                    field.analyzerId(),
                    bytes,
                    offsets[index],
                    lengths[index],
                    hash);
            highs[outputIndex] = hash[0];
            lows[outputIndex] = hash[1];
            outputIndex++;
        }
        return outputIndex;
    }

    private static String resolveFieldName(
            final String scopedFieldName,
            final QueryStringSearchOptions queryOptions,
            final SourceSpan span,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        if (scopedFieldName != null) {
            return scopedFieldName;
        }
        if (queryOptions.hasDefaultFieldName()) {
            return queryOptions.defaultFieldName();
        }
        diagnostics.add(diagnostic(
                SearchQueryDiagnosticCode.MISSING_DEFAULT_FIELD,
                SearchQueryDiagnosticSeverity.ERROR,
                span,
                "Unscoped query-string terms require one explicit default query field."));
        return null;
    }

    private static FieldDefinition resolveField(
            final SchemaSnapshot schema,
            final String fieldName,
            final SourceSpan span,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        FieldDefinition resolved = null;
        for (final FieldDefinition candidate : schema.fields()) {
            if (candidate.name().equals(fieldName)) {
                if (resolved != null) {
                    diagnostics.add(diagnostic(
                            SearchQueryDiagnosticCode.UNKNOWN_FIELD,
                            SearchQueryDiagnosticSeverity.ERROR,
                            span,
                            "Query field name does not resolve to exactly one schema field."));
                    return null;
                }
                resolved = candidate;
            }
        }
        if (resolved == null) {
            diagnostics.add(diagnostic(
                    SearchQueryDiagnosticCode.UNKNOWN_FIELD,
                    SearchQueryDiagnosticSeverity.ERROR,
                    span,
                    "Query field name is not present in the schema."));
        }
        return resolved;
    }

    private static AnalyzerProfileDescriptor resolveAnalyzer(
            final SchemaSnapshot schema,
            final AnalyzerId analyzerId,
            final SourceSpan span,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        AnalyzerProfileDescriptor resolved = null;
        for (final AnalyzerProfileDescriptor candidate : schema.analyzers()) {
            if (candidate.analyzerId().equals(analyzerId)) {
                if (resolved != null) {
                    diagnostics.add(diagnostic(
                            SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE,
                            SearchQueryDiagnosticSeverity.ERROR,
                            span,
                            "Target field analyzer identity is ambiguous in the schema."));
                    return null;
                }
                resolved = candidate;
            }
        }
        if (resolved == null) {
            diagnostics.add(diagnostic(
                    SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE,
                    SearchQueryDiagnosticSeverity.ERROR,
                    span,
                    "Target field analyzer identity is not declared in the schema."));
        } else if (!AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.accepts(resolved, resolved)) {
            diagnostics.add(diagnostic(
                    SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE,
                    SearchQueryDiagnosticSeverity.ERROR,
                    span,
                    "Query analyzer is not compatible with the target field analyzer."));
            return null;
        }
        return resolved;
    }

    private static void appendNormalizationDiagnostic(
            final ExactTermNormalizationStatus status,
            final SourceSpan span,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        final SearchQueryDiagnosticCode code = switch (status) {
            case ANALYZER_COMPATIBILITY_FAILURE -> SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE;
            case ZERO_TERMS -> SearchQueryDiagnosticCode.ZERO_NORMALIZED_TERMS;
            case MULTIPLE_TERMS -> SearchQueryDiagnosticCode.MULTIPLE_NORMALIZED_TERMS;
            case SUCCESS -> throw new IllegalArgumentException("Successful normalization has no diagnostic.");
        };
        final String message = switch (status) {
            case ANALYZER_COMPATIBILITY_FAILURE -> "Query analyzer is not compatible with the target field analyzer.";
            case ZERO_TERMS -> "Exact query atom normalization produced no canonical term.";
            case MULTIPLE_TERMS -> "Exact query atom normalization produced multiple terms or alternatives.";
            case SUCCESS -> throw new IllegalArgumentException("Successful normalization has no diagnostic.");
        };
        diagnostics.add(diagnostic(code, SearchQueryDiagnosticSeverity.ERROR, span, message));
    }

    private static void appendPositionCleanupDiagnostic(final List<SearchQueryDiagnostic> diagnostics) {
        diagnostics.add(diagnostic(SearchQueryDiagnosticCode.EXECUTION_FAILURE, SearchQueryDiagnosticSeverity.ERROR,
                new SourceSpan(0, 0), "Closing the barrel position reader also failed."));
    }

    private static void appendExecutionFailureDiagnostic(
            final ExactBooleanExecutionStatus status,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        final SearchQueryDiagnosticCode code = switch (status) {
            case FIELD_LENGTH_UNAVAILABLE -> SearchQueryDiagnosticCode.FIELD_LENGTH_UNAVAILABLE;
            case POSITIONAL_EVIDENCE_UNAVAILABLE -> SearchQueryDiagnosticCode.POSITIONAL_EVIDENCE_UNAVAILABLE;
            case POSITIONAL_EVIDENCE_MALFORMED -> SearchQueryDiagnosticCode.POSITIONAL_EVIDENCE_MALFORMED;
            case POSITIONAL_ACCESS_FAILURE,
                    UNSUPPORTED_POSITION_STATUS,
                    PHRASE_PROXIMITY_VERIFICATION_FAILED -> SearchQueryDiagnosticCode.EXECUTION_FAILURE;
            case DECODED_POSITION_LIMIT_EXCEEDED -> SearchQueryDiagnosticCode.POSITION_LIMIT_EXCEEDED;
            case VERIFIED_CANDIDATE_LIMIT_EXCEEDED ->
                    SearchQueryDiagnosticCode.CANDIDATE_VERIFICATION_LIMIT_EXCEEDED;
            case SCORING_FIELD_STATISTICS_UNAVAILABLE -> SearchQueryDiagnosticCode.SCORING_FIELD_STATISTICS_UNAVAILABLE;
            case SCORING_TERM_STATISTICS_UNAVAILABLE -> SearchQueryDiagnosticCode.SCORING_TERM_STATISTICS_UNAVAILABLE;
            case SCORING_FIELD_LENGTH_UNAVAILABLE -> SearchQueryDiagnosticCode.SCORING_FIELD_LENGTH_UNAVAILABLE;
            case SCORING_STATISTICS_INVALID -> SearchQueryDiagnosticCode.SCORING_STATISTICS_INVALID;
            case SCORING_MODEL_UNSUPPORTED -> SearchQueryDiagnosticCode.SCORING_MODEL_UNSUPPORTED;
            case SCORING_RESULT_NON_FINITE -> SearchQueryDiagnosticCode.SCORING_RESULT_NON_FINITE;
            case PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE ->
                    SearchQueryDiagnosticCode.PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE;
            case PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE ->
                    SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE;
            case PREFIX_SCORING_WITH_POSITIONAL_CLAUSES_UNSUPPORTED ->
                    SearchQueryDiagnosticCode.PREFIX_SCORING_WITH_POSITIONAL_CLAUSES_UNSUPPORTED;
            case SUCCESS -> throw new IllegalArgumentException("Successful execution has no diagnostic.");
        };
        final String message = switch (status) {
            case FIELD_LENGTH_UNAVAILABLE ->
                    "Boolean query-string execution failed because measured field length evidence is unavailable.";
            case POSITIONAL_EVIDENCE_UNAVAILABLE ->
                    "Phrase/proximity verification failed because positional evidence is unavailable.";
            case POSITIONAL_EVIDENCE_MALFORMED ->
                    "Phrase/proximity verification failed because accessed positional evidence is malformed.";
            case POSITIONAL_ACCESS_FAILURE ->
                    "Phrase/proximity verification failed because positional evidence could not be accessed.";
            case DECODED_POSITION_LIMIT_EXCEEDED ->
                    "Phrase/proximity verification exceeded the configured decoded-position limit.";
            case VERIFIED_CANDIDATE_LIMIT_EXCEEDED ->
                    "Phrase/proximity verification exceeded the configured verified-candidate limit.";
            case UNSUPPORTED_POSITION_STATUS ->
                    "Phrase/proximity verification received an unsupported positional access status.";
            case PHRASE_PROXIMITY_VERIFICATION_FAILED ->
                    "Phrase/proximity verification failed closed during Boolean execution.";
            case SCORING_FIELD_STATISTICS_UNAVAILABLE ->
                    "G9 scoring failed because required field-level scoring statistics are unavailable.";
            case SCORING_TERM_STATISTICS_UNAVAILABLE ->
                    "G9 scoring failed because required term-level scoring statistics are unavailable.";
            case SCORING_FIELD_LENGTH_UNAVAILABLE ->
                    "G9 scoring failed because required field-length evidence is unavailable.";
            case SCORING_STATISTICS_INVALID ->
                    "G9 scoring failed because scoring statistics are malformed or inconsistent.";
            case SCORING_MODEL_UNSUPPORTED ->
                    "G9 scoring failed because the selected scoring model is unsupported by this execution path.";
            case SCORING_RESULT_NON_FINITE ->
                    "G9 scoring produced an invalid NaN score.";
            case PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE ->
                    "G9 prefix scoring failed because merged-frequency document frequency could not be estimated safely.";
            case PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE ->
                    "G9 phrase/proximity scoring failed because virtual document frequency could not be estimated safely.";
            case PREFIX_SCORING_WITH_POSITIONAL_CLAUSES_UNSUPPORTED ->
                    "G9 mixed prefix and phrase/proximity scoring rejected an unsupported positional plan shape.";
            case SUCCESS -> throw new IllegalArgumentException("Successful execution has no diagnostic.");
        };
        diagnostics.add(diagnostic(code, SearchQueryDiagnosticSeverity.ERROR, new SourceSpan(0, 0), message));
    }

    private static void appendScoreDiagnostics(
            final ExactBooleanExecutionResult executionResult,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        if (executionResult.droppedNaNScoreCount() > 0L) {
            diagnostics.add(diagnostic(
                    SearchQueryDiagnosticCode.SCORING_RESULT_NON_FINITE,
                    SearchQueryDiagnosticSeverity.WARNING,
                    new SourceSpan(0, 0),
                    "G9 scoring dropped one or more NaN scores before top-N collection."));
        }
        if (executionResult.positiveInfinityScoreCount() > 0L
                || executionResult.negativeInfinityScoreCount() > 0L) {
            diagnostics.add(diagnostic(
                    SearchQueryDiagnosticCode.SCORING_RESULT_NON_FINITE,
                    SearchQueryDiagnosticSeverity.WARNING,
                    new SourceSpan(0, 0),
                    "G9 scoring accepted one or more infinite scores during top-N collection."));
        }
        if (executionResult.estimatedPrefixDocumentFrequencyCount() > 0L) {
            diagnostics.add(diagnostic(
                    SearchQueryDiagnosticCode.PREFIX_MERGED_FREQUENCY_DF_ESTIMATED,
                    SearchQueryDiagnosticSeverity.WARNING,
                    new SourceSpan(0, 0),
                    "G9 prefix scoring used estimated merged-frequency document frequency."));
        }
        if (executionResult.estimatedPhraseProximityDocumentFrequencyCount() > 0L) {
            diagnostics.add(diagnostic(
                    SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED,
                    SearchQueryDiagnosticSeverity.WARNING,
                    new SourceSpan(0, 0),
                    "G9 phrase/proximity scoring prepared a virtual term with estimated document frequency."));
        }
    }

    private static void appendPrefixNormalizationDiagnostic(
            final PrefixNormalizationStatus status,
            final SourceSpan span,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        final SearchQueryDiagnosticCode code = switch (status) {
            case ANALYZER_COMPATIBILITY_FAILURE -> SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE;
            case ZERO_TERMS -> SearchQueryDiagnosticCode.ZERO_NORMALIZED_TERMS;
            case MULTIPLE_TERMS, UNSUPPORTED_PREFIX_NORMALIZATION ->
                    SearchQueryDiagnosticCode.MULTIPLE_NORMALIZED_TERMS;
            case SUCCESS -> throw new IllegalArgumentException("Successful prefix normalization has no diagnostic.");
        };
        final String message = switch (status) {
            case ANALYZER_COMPATIBILITY_FAILURE -> "Query prefix analyzer is not compatible with the target field analyzer.";
            case ZERO_TERMS -> "Prefix query atom normalization produced no canonical prefix.";
            case MULTIPLE_TERMS -> "Prefix query atom normalization produced multiple terms or alternatives.";
            case UNSUPPORTED_PREFIX_NORMALIZATION -> "Prefix query atom normalization produced an unsupported analyzer output shape.";
            case SUCCESS -> throw new IllegalArgumentException("Successful prefix normalization has no diagnostic.");
        };
        diagnostics.add(diagnostic(code, SearchQueryDiagnosticSeverity.ERROR, span, message));
    }

    private static void appendPhraseProximityNormalizationDiagnostic(
            final PhraseProximityNormalizationStatus status,
            final SourceSpan span,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        final SearchQueryDiagnosticCode code = switch (status) {
            case ANALYZER_COMPATIBILITY_FAILURE -> SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE;
            case NO_RETAINED_TERMS -> SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NO_EXECUTABLE_TERMS;
            case TOO_MANY_RETAINED_TERMS -> SearchQueryDiagnosticCode.TOO_MANY_PHRASE_PROXIMITY_TERMS;
            case MULTIPLE_ALTERNATIVES -> SearchQueryDiagnosticCode.PHRASE_PROXIMITY_MULTIPLE_ALTERNATIVES;
            case POSITION_LENGTH_UNSUPPORTED -> SearchQueryDiagnosticCode.PHRASE_PROXIMITY_POSITION_LENGTH_UNSUPPORTED;
            case RESOURCE_LIMIT_EXCEEDED -> SearchQueryDiagnosticCode.POSITION_LIMIT_EXCEEDED;
            case SUCCESS -> throw new IllegalArgumentException("Successful phrase/proximity normalization has no diagnostic.");
        };
        final String message = switch (status) {
            case ANALYZER_COMPATIBILITY_FAILURE ->
                    "Phrase/proximity query analyzer is not compatible with the target field analyzer.";
            case NO_RETAINED_TERMS -> "Phrase/proximity query analysis retained no executable terms.";
            case TOO_MANY_RETAINED_TERMS -> "Phrase/proximity query analysis retained too many terms.";
            case MULTIPLE_ALTERNATIVES ->
                    "Phrase/proximity query analysis produced multiple alternatives for one retained token.";
            case POSITION_LENGTH_UNSUPPORTED ->
                    "Phrase/proximity query analysis produced an unsupported position length.";
            case RESOURCE_LIMIT_EXCEEDED -> "Phrase/proximity query analysis exceeded a configured resource limit.";
            case SUCCESS -> throw new IllegalArgumentException("Successful phrase/proximity normalization has no diagnostic.");
        };
        diagnostics.add(diagnostic(code, SearchQueryDiagnosticSeverity.ERROR, span, message));
    }

    private static QueryParseOptions parseOptions(
            final QueryStringExactExecutionRequest request,
            final QueryParseMode mode) {
        final PhraseProximityOptions options = request.options().phraseProximityOptions();
        return new QueryParseOptions(
                mode,
                QueryParseOptions.DEFAULT_MAX_QUERY_LENGTH,
                QueryParseOptions.DEFAULT_MAX_NESTING_DEPTH,
                QueryParseOptions.DEFAULT_MAX_AST_NODE_COUNT,
                options.maxPhraseProximityDiagnosticsPerQuery(),
                QueryParseOptions.DEFAULT_MAX_TOKEN_LENGTH,
                QueryParseOptions.DEFAULT_MAX_PHRASE_CONTENT_LENGTH,
                options.maxRetainedTermsPerPhrase(),
                QueryParseOptions.DEFAULT_MAX_PROXIMITY_DISTANCE,
                QueryParseOptions.DEFAULT_MAX_PROXIMITY_OPERAND_LENGTH);
    }

    private static void appendPrefixDiagnostics(
            final PrefixExpansionResult expansion,
            final ArrayList<PrefixExpansionDiagnostics> prefixDiagnostics) {
        final SearchDiagnostics diagnostics = expansion.diagnostics();
        for (int index = 0; index < diagnostics.prefixExpansions().size(); index++) {
            prefixDiagnostics.add(diagnostics.prefixExpansions().get(index));
        }
    }

    private static void appendUnsupportedDiagnostic(
            final QueryExpression expression,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        if (expression instanceof PrefixAtom) {
            diagnostics.add(diagnostic(
                    SearchQueryDiagnosticCode.PREFIX_UNSUPPORTED_UNTIL_G7F,
                    SearchQueryDiagnosticSeverity.ERROR,
                    expression.sourceSpan(),
                    "Prefix query-string execution requires an explicit Gamma G7f prefix context."));
        } else if (expression instanceof PhraseAtom) {
            diagnostics.add(diagnostic(
                    SearchQueryDiagnosticCode.PHRASE_UNSUPPORTED_UNTIL_G8,
                    SearchQueryDiagnosticSeverity.ERROR,
                    expression.sourceSpan(),
                    "Phrase query-string execution requires a query-string context with Gamma G8 positional services."));
        } else if (expression instanceof ProximityAtom) {
            diagnostics.add(diagnostic(
                    SearchQueryDiagnosticCode.PROXIMITY_UNSUPPORTED_UNTIL_G8,
                    SearchQueryDiagnosticSeverity.ERROR,
                    expression.sourceSpan(),
                    "Proximity query-string execution requires a query-string context with Gamma G8 positional services."));
        } else {
            diagnostics.add(diagnostic(
                    SearchQueryDiagnosticCode.UNSUPPORTED_QUERY_SHAPE,
                    SearchQueryDiagnosticSeverity.ERROR,
                    expression.sourceSpan(),
                    "Query-string shape is outside the active exact, prefix, phrase, and proximity Boolean subset."));
        }
    }

    private static boolean containsPhraseInternalWildcard(final String text) {
        for (int index = 0; index < text.length(); index++) {
            final char current = text.charAt(index);
            if (current == '*' || current == '?') {
                return true;
            }
        }
        return false;
    }

    private static SearchQueryDiagnosticCode appendParserDiagnostics(
            final QueryParseResult parseResult,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        SearchQueryDiagnosticCode unsupportedRecoveredCode = null;
        for (final QueryParseDiagnostic parserDiagnostic : parseResult.diagnostics()) {
            final SearchQueryDiagnosticCode code = parserDiagnostic.severity() == QueryDiagnosticSeverity.ERROR
                    ? SearchQueryDiagnosticCode.PARSER_FAILURE
                    : SearchQueryDiagnosticCode.PARSER_RECOVERED;
            final SearchQueryDiagnosticSeverity severity =
                    parserDiagnostic.severity() == QueryDiagnosticSeverity.ERROR
                            ? SearchQueryDiagnosticSeverity.ERROR
                            : SearchQueryDiagnosticSeverity.WARNING;
            diagnostics.add(new SearchQueryDiagnostic(
                    code,
                    severity,
                    parserDiagnostic.sourceSpan().startOffset(),
                    parserDiagnostic.sourceSpan().endOffset(),
                    bounded(parserDiagnostic.message())));
            final SearchQueryDiagnosticCode recoveredCode = unsupportedRecoveredCode(parserDiagnostic.code());
            if (unsupportedRecoveredCode == null && recoveredCode != null) {
                unsupportedRecoveredCode = recoveredCode;
            }
        }
        return unsupportedRecoveredCode;
    }

    private static SearchQueryDiagnosticCode unsupportedRecoveredCode(final QueryDiagnosticCode parserCode) {
        return switch (parserCode) {
            case INVALID_WILDCARD_SHAPE -> SearchQueryDiagnosticCode.WILDCARD_UNSUPPORTED;
            case MALFORMED_PROXIMITY -> SearchQueryDiagnosticCode.PROXIMITY_UNSUPPORTED_UNTIL_G8;
            case UNCLOSED_QUOTE -> SearchQueryDiagnosticCode.PHRASE_UNSUPPORTED_UNTIL_G8;
            case UNSUPPORTED_CONSTRUCT -> SearchQueryDiagnosticCode.UNSUPPORTED_QUERY_SHAPE;
            default -> null;
        };
    }

    private static SearchQueryDiagnostic unsupportedRecoveredDiagnostic(
            final SearchQueryDiagnosticCode code,
            final SourceSpan span) {
        final String message = switch (code) {
            case WILDCARD_UNSUPPORTED -> "Wildcard query-string constructs are unsupported in Gamma G7f.";
            case PROXIMITY_UNSUPPORTED_UNTIL_G8 ->
                    "Recovered malformed proximity-like query-string constructs cannot be executed safely.";
            case PHRASE_UNSUPPORTED_UNTIL_G8 ->
                    "Recovered malformed phrase-like query-string constructs cannot be executed safely.";
            case UNSUPPORTED_QUERY_SHAPE ->
                    "Recovered unsupported query-string constructs are outside the Gamma G7f subset.";
            default -> throw new IllegalArgumentException("Unsupported recovered diagnostic code: " + code);
        };
        return diagnostic(code, SearchQueryDiagnosticSeverity.ERROR, span, message);
    }

    private static void appendRootAnchorDiagnostic(
            final QueryExpression root,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        if (root instanceof OccurrenceExpression occurrenceExpression
                && occurrenceExpression.occurrence() == QueryOccurrence.PROHIBITED) {
            final QueryExpression prohibitedOperand = unwrapped(occurrenceExpression.expression());
            if (prohibitedOperand instanceof BooleanExpression) {
                diagnostics.add(diagnostic(
                        SearchQueryDiagnosticCode.COMPLEMENT_ROOT_UNSUPPORTED,
                        SearchQueryDiagnosticSeverity.ERROR,
                        root.sourceSpan(),
                        "Complement-root query-string execution is unsupported in Gamma G7f."));
                return;
            }
            diagnostics.add(diagnostic(
                    SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED,
                    SearchQueryDiagnosticSeverity.ERROR,
                    root.sourceSpan(),
                    "Pure-negative query-string execution is unsupported in Gamma G7f."));
            return;
        }
        diagnostics.add(diagnostic(
                SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED,
                SearchQueryDiagnosticSeverity.ERROR,
                root.sourceSpan(),
                "Exact and prefix Boolean query-string execution requires at least one positive anchor."));
    }

    private static QueryExpression unwrapped(final QueryExpression expression) {
        QueryExpression current = expression;
        while (current instanceof ParenthesizedExpression parenthesizedExpression) {
            current = parenthesizedExpression.expression();
        }
        return current;
    }

    private static boolean validateStructuralAnchors(
            final QueryExpression root,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        if (!validateOrBranchAnchors(root, diagnostics)) {
            return false;
        }
        if (!hasStructuralPositiveAnchor(root)) {
            appendRootAnchorDiagnostic(root, diagnostics);
            return false;
        }
        return true;
    }

    private static boolean validateOrBranchAnchors(
            final QueryExpression expression,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        if (expression instanceof ParenthesizedExpression parenthesizedExpression) {
            return validateOrBranchAnchors(parenthesizedExpression.expression(), diagnostics);
        }
        if (expression instanceof FieldScopeExpression fieldScopeExpression) {
            return validateOrBranchAnchors(fieldScopeExpression.expression(), diagnostics);
        }
        if (expression instanceof OccurrenceExpression occurrenceExpression) {
            return validateOrBranchAnchors(occurrenceExpression.expression(), diagnostics);
        }
        if (expression instanceof BooleanExpression booleanExpression) {
            for (final QueryExpression operand : booleanExpression.operands()) {
                if (booleanExpression.operator() == QueryBooleanOperator.OR && !hasStructuralPositiveAnchor(operand)) {
                    diagnostics.add(diagnostic(
                            SearchQueryDiagnosticCode.OR_BRANCH_WITHOUT_POSITIVE_ANCHOR,
                            SearchQueryDiagnosticSeverity.ERROR,
                            operand.sourceSpan(),
                            "Every Gamma G8 OR branch requires at least one positive executable anchor."));
                    return false;
                }
                if (!validateOrBranchAnchors(operand, diagnostics)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean hasStructuralPositiveAnchor(final QueryExpression expression) {
        if (expression instanceof TermAtom || expression instanceof PrefixAtom) {
            return true;
        }
        if (expression instanceof ParenthesizedExpression parenthesizedExpression) {
            return hasStructuralPositiveAnchor(parenthesizedExpression.expression());
        }
        if (expression instanceof FieldScopeExpression fieldScopeExpression) {
            return hasStructuralPositiveAnchor(fieldScopeExpression.expression());
        }
        if (expression instanceof OccurrenceExpression occurrenceExpression) {
            if (occurrenceExpression.occurrence() == QueryOccurrence.PROHIBITED) {
                return false;
            }
            return hasStructuralPositiveAnchor(occurrenceExpression.expression());
        }
        if (expression instanceof BooleanExpression booleanExpression) {
            if (booleanExpression.operator() == QueryBooleanOperator.OR) {
                for (final QueryExpression operand : booleanExpression.operands()) {
                    if (!hasStructuralPositiveAnchor(operand)) {
                        return false;
                    }
                }
                return true;
            }
            for (final QueryExpression operand : booleanExpression.operands()) {
                if (hasStructuralPositiveAnchor(operand)) {
                    return true;
                }
            }
            return false;
        }
        return true;
    }

    private static QueryStringExecutionStatus statusForDiagnostics(
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        for (final SearchQueryDiagnostic diagnostic : diagnostics) {
            final SearchQueryDiagnosticCode code = diagnostic.code();
            if (code == SearchQueryDiagnosticCode.PREFIX_UNSUPPORTED_UNTIL_G7F
                    || code == SearchQueryDiagnosticCode.PHRASE_UNSUPPORTED_UNTIL_G8
                    || code == SearchQueryDiagnosticCode.PROXIMITY_UNSUPPORTED_UNTIL_G8
                    || code == SearchQueryDiagnosticCode.PHRASE_PROXIMITY_EXECUTION_UNAVAILABLE
                    || code == SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NON_POSITIONAL_FIELD
                    || code == SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NO_EXECUTABLE_TERMS
                    || code == SearchQueryDiagnosticCode.TOO_MANY_PHRASE_PROXIMITY_CLAUSES
                    || code == SearchQueryDiagnosticCode.TOO_MANY_PHRASE_PROXIMITY_TERMS
                    || code == SearchQueryDiagnosticCode.TOO_MANY_PHRASE_TERMS
                    || code == SearchQueryDiagnosticCode.PROXIMITY_TERM_COUNT_INVALID
                    || code == SearchQueryDiagnosticCode.PROXIMITY_DISTANCE_OUT_OF_RANGE
                    || code == SearchQueryDiagnosticCode.PHRASE_PROXIMITY_WILDCARD_UNSUPPORTED
                    || code == SearchQueryDiagnosticCode.PHRASE_PROXIMITY_MULTIPLE_ALTERNATIVES
                    || code == SearchQueryDiagnosticCode.PHRASE_PROXIMITY_POSITION_LENGTH_UNSUPPORTED
                    || code == SearchQueryDiagnosticCode.POSITIONAL_EVIDENCE_UNAVAILABLE
                    || code == SearchQueryDiagnosticCode.POSITIONAL_EVIDENCE_MALFORMED
                    || code == SearchQueryDiagnosticCode.WILDCARD_UNSUPPORTED
                    || code == SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED
                    || code == SearchQueryDiagnosticCode.OR_BRANCH_WITHOUT_POSITIVE_ANCHOR
                    || code == SearchQueryDiagnosticCode.COMPLEMENT_ROOT_UNSUPPORTED
                    || code == SearchQueryDiagnosticCode.NEGATIVE_PREFIX_DEGRADED_UNSUPPORTED
                    || code == SearchQueryDiagnosticCode.UNSUPPORTED_QUERY_SHAPE) {
                if (code == SearchQueryDiagnosticCode.NEGATIVE_PREFIX_DEGRADED_UNSUPPORTED) {
                    return QueryStringExecutionStatus.NEGATIVE_PREFIX_DEGRADED_UNSUPPORTED;
                }
                return QueryStringExecutionStatus.UNSUPPORTED_SHAPE;
            }
            if (code == SearchQueryDiagnosticCode.EXECUTION_FAILURE) {
                return QueryStringExecutionStatus.EXECUTION_FAILED;
            }
            if (code == SearchQueryDiagnosticCode.POSITION_LIMIT_EXCEEDED
                    || code == SearchQueryDiagnosticCode.CANDIDATE_VERIFICATION_LIMIT_EXCEEDED) {
                return QueryStringExecutionStatus.EXECUTION_FAILED;
            }
        }
        return QueryStringExecutionStatus.BINDING_FAILED;
    }

    private static QueryStringExactExecutionResult failure(
            final QueryStringExecutionStatus status,
            final ArrayList<PrefixExpansionDiagnostics> prefixDiagnostics,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        return QueryStringExactExecutionResult.failure(status, diagnostics(prefixDiagnostics, diagnostics));
    }

    private static QueryStringBindingResult bindingResult(
            final QueryStringExecutionStatus status,
            final BoundExactBooleanQuery bound,
            final BindingContext context,
            final ArrayList<PrefixExpansionDiagnostics> prefixDiagnostics,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        final PhraseProximityBindingState phraseProximityBindings = context == null
                ? new PhraseProximityBindingState()
                : context.phraseProximityBindings();
        return new QueryStringBindingResult(
                status,
                bound,
                phraseProximityBindings.snapshotVerifierInputs(),
                phraseProximityBindings.exactFallbackCount(),
                phraseProximityBindings.noExecutableCount(),
                phraseProximityBindings.failClosedCount(),
                diagnostics(prefixDiagnostics, diagnostics));
    }

    private static SearchDiagnostics diagnostics(
            final ArrayList<PrefixExpansionDiagnostics> prefixDiagnostics,
            final ArrayList<SearchQueryDiagnostic> diagnostics) {
        if (prefixDiagnostics.isEmpty() && diagnostics.isEmpty()) {
            return SearchDiagnostics.empty();
        }
        return new SearchDiagnostics(prefixDiagnostics, diagnostics);
    }

    private static SearchQueryDiagnostic diagnostic(
            final SearchQueryDiagnosticCode code,
            final SearchQueryDiagnosticSeverity severity,
            final SourceSpan span,
            final String message) {
        return new SearchQueryDiagnostic(
                code,
                severity,
                span.startOffset(),
                span.endOffset(),
                bounded(message));
    }

    private static String bounded(final String message) {
        if (message.length() <= SearchQueryDiagnostic.MAX_MESSAGE_LENGTH) {
            return message;
        }
        return message.substring(0, SearchQueryDiagnostic.MAX_MESSAGE_LENGTH);
    }

    private static final class BindingContext {

        private final QueryStringSearchOptions queryOptions;
        private final SchemaSnapshot schema;
        private final HashMap<String, FieldDefinition> fields = new HashMap<>();
        private final HashMap<AnalyzerId, AnalyzerProfileDescriptor> analyzers = new HashMap<>();
        private final ExactTermNormalizer normalizer;
        private final org.egothor.kernel.api.term.TermHashFunction termHashFunction;
        private final PrefixExpansionOptions prefixExpansionOptions;
        private final PrefixExpansionContext prefixExpansionContext;
        private final PrefixNormalizer prefixNormalizer;
        private final PhraseProximityNormalizer phraseProximityNormalizer;
        private final PhraseProximityOptions phraseProximityOptions;
        private final PhraseProximityBindingState phraseProximityBindings = new PhraseProximityBindingState();
        private final ArrayList<PrefixExpansionDiagnostics> prefixDiagnostics;
        private final ArrayList<SearchQueryDiagnostic> diagnostics;
        private final long[] hashScratch = new long[2];
        private int sourceOrder;
        private int phraseProximityClauseCount;
        private int retainedPhraseProximityTermCount;

        private BindingContext(
                final QueryStringSearchOptions queryOptions,
                final SchemaSnapshot schema,
                final ExactTermNormalizer normalizer,
                final org.egothor.kernel.api.term.TermHashFunction termHashFunction,
                final PrefixExpansionOptions prefixExpansionOptions,
                final PrefixExpansionContext prefixExpansionContext,
                final PrefixNormalizer prefixNormalizer,
                final PhraseProximityNormalizer phraseProximityNormalizer,
                final PhraseProximityOptions phraseProximityOptions,
                final ArrayList<PrefixExpansionDiagnostics> prefixDiagnostics,
                final ArrayList<SearchQueryDiagnostic> diagnostics) {
            this.queryOptions = Objects.requireNonNull(queryOptions, "queryOptions");
            this.schema = Objects.requireNonNull(schema, "schema");
            this.normalizer = Objects.requireNonNull(normalizer, "normalizer");
            this.termHashFunction = Objects.requireNonNull(termHashFunction, "termHashFunction");
            this.prefixExpansionOptions = Objects.requireNonNull(prefixExpansionOptions, "prefixExpansionOptions");
            this.prefixExpansionContext = prefixExpansionContext;
            this.prefixNormalizer = prefixNormalizer;
            this.phraseProximityNormalizer = phraseProximityNormalizer;
            this.phraseProximityOptions = Objects.requireNonNull(phraseProximityOptions, "phraseProximityOptions");
            this.prefixDiagnostics = Objects.requireNonNull(prefixDiagnostics, "prefixDiagnostics");
            this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        }

        private QueryStringSearchOptions queryOptions() {
            return this.queryOptions;
        }

        private FieldDefinition resolveField(final String name, final SourceSpan span) {
            return this.fields.computeIfAbsent(name,
                    key -> QueryStringExactExecutor.resolveField(this.schema, key, span, this.diagnostics));
        }

        private AnalyzerProfileDescriptor resolveAnalyzer(final AnalyzerId id, final SourceSpan span) {
            return this.analyzers.computeIfAbsent(id,
                    key -> QueryStringExactExecutor.resolveAnalyzer(this.schema, key, span, this.diagnostics));
        }

        private ExactTermNormalizer normalizer() {
            return this.normalizer;
        }

        private org.egothor.kernel.api.term.TermHashFunction termHashFunction() {
            return this.termHashFunction;
        }

        private PrefixExpansionOptions prefixExpansionOptions() {
            return this.prefixExpansionOptions;
        }

        private PrefixExpansionContext prefixExpansionContext() {
            return this.prefixExpansionContext;
        }

        private PrefixNormalizer prefixNormalizer() {
            return this.prefixNormalizer;
        }

        private PhraseProximityNormalizer phraseProximityNormalizer() {
            return this.phraseProximityNormalizer;
        }

        private PhraseProximityOptions phraseProximityOptions() {
            return this.phraseProximityOptions;
        }

        private PhraseProximityBindingState phraseProximityBindings() {
            return this.phraseProximityBindings;
        }

        private ArrayList<PrefixExpansionDiagnostics> prefixDiagnostics() {
            return this.prefixDiagnostics;
        }

        private ArrayList<SearchQueryDiagnostic> diagnostics() {
            return this.diagnostics;
        }

        private long[] hashScratch() {
            return this.hashScratch;
        }

        private int nextSourceOrder() {
            final int value = this.sourceOrder;
            this.sourceOrder++;
            return value;
        }

        private int reserveSourceOrders(final int count) {
            if (count < 0) {
                throw new IllegalArgumentException("count must be non-negative: " + count);
            }
            final int value = this.sourceOrder;
            this.sourceOrder += count;
            return value;
        }

        private boolean reservePhraseProximityClause(final SourceSpan span) {
            if (this.phraseProximityClauseCount >= this.phraseProximityOptions.maxPhraseProximityClausesPerQuery()) {
                this.diagnostics.add(diagnostic(
                        SearchQueryDiagnosticCode.TOO_MANY_PHRASE_PROXIMITY_CLAUSES,
                        SearchQueryDiagnosticSeverity.ERROR,
                        span,
                        "Query contains more phrase/proximity clauses than the configured limit permits."));
                return false;
            }
            this.phraseProximityClauseCount++;
            return true;
        }

        private boolean reserveRetainedPhraseProximityTerms(final int count, final SourceSpan span) {
            if (count < 0) {
                throw new IllegalArgumentException("count must be non-negative: " + count);
            }
            final int limit = this.phraseProximityOptions.maxRetainedPhraseProximityTermsPerQuery();
            if (this.retainedPhraseProximityTermCount > limit - count) {
                this.diagnostics.add(diagnostic(
                        SearchQueryDiagnosticCode.TOO_MANY_PHRASE_PROXIMITY_TERMS,
                        SearchQueryDiagnosticSeverity.ERROR,
                        span,
                        "Query retained more phrase/proximity terms than the configured limit permits."));
                return false;
            }
            this.retainedPhraseProximityTermCount += count;
            return true;
        }
    }

    private record PhraseTermHashes(long[] highs, long[] lows) {

        private PhraseTermHashes {
            highs = Objects.requireNonNull(highs, "highs");
            lows = Objects.requireNonNull(lows, "lows");
            if (highs.length != lows.length) {
                throw new IllegalArgumentException("highs and lows must have the same length.");
            }
        }

        private long high(final int index) {
            Objects.checkIndex(index, this.highs.length);
            return this.highs[index];
        }

        private long low(final int index) {
            Objects.checkIndex(index, this.lows.length);
            return this.lows[index];
        }
    }
}
