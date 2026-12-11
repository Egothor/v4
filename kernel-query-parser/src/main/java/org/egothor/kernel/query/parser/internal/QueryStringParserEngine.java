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

package org.egothor.kernel.query.parser.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.query.parser.QueryParseMode;
import org.egothor.kernel.query.parser.QueryParseOptions;
import org.egothor.kernel.query.parser.QueryParseResult;
import org.egothor.kernel.query.parser.QueryParseStatus;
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
import org.egothor.kernel.query.parser.diagnostics.QueryRecoveryAction;

/**
 * Internal hand-written parser for the Gamma G6 query string language.
 *
 * <p>This class is public only so the exported parser entry point can invoke it across the
 * module's internal package boundary. The package is not exported by
 * {@code org.egothor.kernel.query.parser}; callers outside this module must use
 * {@link org.egothor.kernel.query.parser.QueryStringParser}. This type has no source or binary
 * compatibility contract.</p>
 *
 * <p>Instances are operation-local, mutable, not thread-safe, and resource-free. A parser instance
 * owns its transient cursor state and diagnostic buffer for one parse operation. Parsing performs
 * bounded linear scanning over the configured input and allocates immutable result, AST, and
 * diagnostic objects according to {@link QueryParseOptions} limits. The implementation performs no
 * field binding, analyzer normalization, term hashing, lexicon access, posting traversal, scoring,
 * or barrel fan-out.</p>
 */
public final class QueryStringParserEngine {

    private final String input;
    private final QueryParseOptions options;
    private final int length;
    private final ArrayList<QueryParseDiagnostic> diagnostics;

    private int position;
    private int nodeCount;
    private boolean failed;
    private boolean recovered;
    private boolean diagnosticsTruncated;
    private boolean syntheticDelimiter;

    /**
     * Creates an operation-local parser engine.
     *
     * @param input query input; must not be {@code null}
     * @param options parser options; must not be {@code null}
     * @throws NullPointerException if {@code input} or {@code options} is {@code null}
     */
    public QueryStringParserEngine(final String input, final QueryParseOptions options) {
        this.input = Objects.requireNonNull(input, "input");
        this.options = Objects.requireNonNull(options, "options");
        this.length = input.length();
        this.diagnostics = new ArrayList<>(Math.min(options.maxDiagnosticsCount(), 8));
    }

    /**
     * Parses the configured input.
     *
     * @return immutable parse result
     */
    public QueryParseResult parse() {
        if (this.length > this.options.maxQueryLength()) {
            addError(
                    QueryDiagnosticCode.MAX_QUERY_LENGTH_EXCEEDED,
                    new SourceSpan(this.options.maxQueryLength(), this.length),
                    "Query length exceeds the configured parser limit.");
            return new QueryParseResult(QueryParseStatus.FAILED, this.options.mode(), null, this.diagnostics);
        }

        QueryExpression root = parseOrExpression(0);
        root = consumeTrailingInput(root);

        if (root == null && this.diagnostics.isEmpty()) {
            addError(
                    QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    SourceSpan.emptyAt(this.position),
                    "Query must contain at least one expression.");
        }

        final QueryParseStatus status;
        final QueryExpression resultRoot;
        if (this.failed) {
            status = QueryParseStatus.FAILED;
            resultRoot = null;
        } else if (this.recovered || hasWarningDiagnostic()) {
            status = QueryParseStatus.RECOVERED;
            resultRoot = root;
        } else if (root != null) {
            status = QueryParseStatus.SUCCESS;
            resultRoot = root;
        } else {
            status = QueryParseStatus.FAILED;
            resultRoot = null;
        }
        return new QueryParseResult(status, this.options.mode(), resultRoot, this.diagnostics);
    }

    private QueryExpression consumeTrailingInput(final QueryExpression firstRoot) {
        QueryExpression root = firstRoot;
        boolean continueScanning = true;
        while (continueScanning) {
            skipWhitespace();
            if (this.position >= this.length) {
                break;
            }
            final char current = this.input.charAt(this.position);
            if (current == ')' && isRecovering()) {
                final SourceSpan span = currentSingleCharSpan();
                this.position++;
                addRecovery(
                        QueryDiagnosticCode.UNMATCHED_CLOSE_PARENTHESIS,
                        span,
                        "Ignored an unmatched close parenthesis.",
                        QueryRecoveryAction.IGNORED_UNMATCHED_CLOSE_PARENTHESIS);
                final QueryExpression trailing = parseOrExpression(0);
                root = combine(QueryBooleanOperator.AND, root, trailing);
            } else if (isRecovering()) {
                final SourceSpan span = currentSingleCharSpan();
                this.position++;
                addRecovery(
                        QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                        span,
                        "Ignored unsupported punctuation during recovery.",
                        QueryRecoveryAction.SPLIT_INVALID_WILDCARD);
                final QueryExpression trailing = parseOrExpression(0);
                root = combine(QueryBooleanOperator.AND, root, trailing);
            } else {
                addError(
                        current == ')' ? QueryDiagnosticCode.UNMATCHED_CLOSE_PARENTHESIS
                                : QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                        currentSingleCharSpan(),
                        current == ')' ? "Close parenthesis has no matching open parenthesis."
                                : "Unsupported punctuation is not valid query syntax.");
                continueScanning = false;
            }
        }
        return root;
    }

    private QueryExpression parseOrExpression(final int depth) {
        QueryExpression left = parseAndExpression(depth);
        skipWhitespace();
        if (left == null && startsWith("||")) {
            final SourceSpan operatorSpan = spanFromCurrent(2);
            this.position += 2;
            handleEmptyOrBranch(operatorSpan);
            return isRecovering() ? parseAndExpression(depth) : null;
        }
        while (startsWith("||")) {
            final SourceSpan operatorSpan = spanFromCurrent(2);
            this.position += 2;
            final QueryExpression right = parseAndExpression(depth);
            if (right == null) {
                handleEmptyOrBranch(operatorSpan);
                if (!isRecovering()) {
                    return null;
                }
            } else {
                left = combine(QueryBooleanOperator.OR, left, right);
            }
            skipWhitespace();
        }
        return left;
    }

    private QueryExpression parseAndExpression(final int depth) {
        QueryExpression left = parseUnaryExpression(depth);
        boolean continueScanning = true;
        while (continueScanning) {
            final boolean hadWhitespace = skipWhitespace();
            if (startsWith("&&")) {
                if (left == null) {
                    final SourceSpan operatorSpan = spanFromCurrent(2);
                    this.position += 2;
                    handleEmptyAndBranch(operatorSpan);
                    if (isRecovering()) {
                        left = parseUnaryExpression(depth);
                        continue;
                    }
                    return null;
                }
                this.position += 2;
                final QueryExpression right = parseUnaryExpression(depth);
                if (right == null) {
                    handleEmptyAndBranch(emptySpanAtCurrent());
                    return left;
                }
                left = combine(QueryBooleanOperator.AND, left, right);
            } else if ((hadWhitespace || this.syntheticDelimiter) && startsExpression()) {
                this.syntheticDelimiter = false;
                final QueryExpression right = parseUnaryExpression(depth);
                left = combine(QueryBooleanOperator.AND, left, right);
            } else {
                this.syntheticDelimiter = false;
                continueScanning = false;
            }
        }
        return left;
    }

    private QueryExpression parseUnaryExpression(final int depth) {
        skipWhitespace();
        if (this.position >= this.length) {
            return null;
        }
        char current = this.input.charAt(this.position);
        if (current != '+' && current != '-' && current != '!') {
            return parsePrimaryExpression(depth);
        }
        final UnaryOperators operators = new UnaryOperators(
                this.position,
                current == '+' ? QueryOccurrence.REQUIRED : QueryOccurrence.PROHIBITED);
        this.position++;
        skipWhitespace();
        int operatorCount = 1;
        while (this.position < this.length) {
            current = this.input.charAt(this.position);
            if (current != '+' && current != '-' && current != '!') {
                break;
            }
            operators.add(this.position, current == '+' ? QueryOccurrence.REQUIRED : QueryOccurrence.PROHIBITED);
            operatorCount++;
            this.position++;
            skipWhitespace();
        }
        final QueryExpression child = parsePrimaryExpression(depth);
        if (child == null) {
            final int offset = operators.offset(operatorCount - 1);
            handleDanglingUnary(new SourceSpan(offset, offset + 1));
            return null;
        }
        QueryExpression wrapped = child;
        for (int index = operatorCount - 1; index >= 0; index--) {
            wrapped = occurrence(operators.occurrence(index), operatorSpan(operators.offset(index)), wrapped);
            if (wrapped == null) {
                return null;
            }
        }
        return wrapped;
    }

    private QueryExpression parsePrimaryExpression(final int depth) {
        while (true) {
            skipWhitespace();
            if (this.position >= this.length || this.input.charAt(this.position) == ')') {
                return null;
            }
            if (startsWith("||") || startsWith("&&")) {
                return null;
            }
            final char current = this.input.charAt(this.position);
            if (current == '(') {
                return parseParenthesizedExpression(depth);
            }
            if (current == '"') {
                return parsePhrase();
            }
            if (current == '[') {
                return parseProximity();
            }
            if (current == '*') {
                if (!handleLeadingWildcard()) {
                    return null;
                }
                continue;
            }
            if (isAsciiFieldStart(current)) {
                final int identifierEnd = scanFieldIdentifier(this.position);
                if (identifierEnd < this.length && this.input.charAt(identifierEnd) == ':') {
                    return parseFieldScope(identifierEnd, depth);
                }
            }
            if (isTermStart(this.input.codePointAt(this.position))) {
                return parseTermOrPrefix();
            }
            final SourceSpan span = currentCodePointSpan();
            if (!isRecovering()) {
                addError(
                        QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                        span,
                        "Unsupported punctuation is not valid query syntax.");
                this.position = span.endOffset();
                return null;
            }
            this.position = span.endOffset();
            addRecovery(
                    QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    span,
                    "Ignored unsupported punctuation during recovery.",
                    QueryRecoveryAction.SPLIT_INVALID_WILDCARD);
            this.syntheticDelimiter = true;
        }
    }

    private QueryExpression parseParenthesizedExpression(final int depth) {
        final int openOffset = this.position;
        final SourceSpan openSpan = new SourceSpan(openOffset, openOffset + 1);
        if (depth >= this.options.maxNestingDepth()) {
            addError(
                    QueryDiagnosticCode.MAX_NESTING_EXCEEDED,
                    openSpan,
                    "Parenthesis nesting exceeds the configured parser limit.");
            return null;
        }
        this.position++;
        final QueryExpression child = parseOrExpression(depth + 1);
        skipWhitespace();
        if (this.position < this.length && this.input.charAt(this.position) == ')') {
            final SourceSpan closeSpan = new SourceSpan(this.position, this.position + 1);
            this.position++;
            if (child == null) {
                addError(
                        QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                        new SourceSpan(openOffset, this.position),
                        "Parenthesized expression must contain an operand.");
                return null;
            }
            return parenthesized(child, openSpan, closeSpan, false, new SourceSpan(openOffset, this.position));
        }
        final SourceSpan recoverySpan = SourceSpan.emptyAt(this.position);
        if (isRecovering() && child != null) {
            addRecovery(
                    QueryDiagnosticCode.UNMATCHED_OPEN_PARENTHESIS,
                    recoverySpan,
                    "Recovered a missing close parenthesis.",
                    QueryRecoveryAction.INSERTED_MISSING_CLOSE_PARENTHESIS);
            return parenthesized(child, openSpan, recoverySpan, true, new SourceSpan(openOffset, this.position));
        }
        addError(
                QueryDiagnosticCode.UNMATCHED_OPEN_PARENTHESIS,
                recoverySpan,
                "Open parenthesis has no matching close parenthesis.");
        return null;
    }

    private QueryExpression parseFieldScope(final int identifierEnd, final int depth) {
        final int fieldStart = this.position;
        final SourceSpan fieldSpan = new SourceSpan(fieldStart, identifierEnd);
        final SourceSpan colonSpan = new SourceSpan(identifierEnd, identifierEnd + 1);
        if (!checkTokenLength(fieldSpan, QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED)) {
            this.position = identifierEnd + 1;
            return null;
        }
        final String fieldName = this.input.substring(fieldStart, identifierEnd);
        this.position = identifierEnd + 1;
        skipWhitespace();
        final QueryExpression child = parsePrimaryExpression(depth);
        if (child == null) {
            addMissingFieldTarget(colonSpan);
            return null;
        }
        return fieldScope(fieldName, fieldSpan, colonSpan, child, new SourceSpan(fieldStart, child.sourceSpan()
                .endOffset()));
    }

    private QueryExpression parsePhrase() {
        final int quoteStart = this.position;
        int cursor = quoteStart + 1;
        while (cursor < this.length && this.input.charAt(cursor) != '"') {
            cursor += Character.charCount(this.input.codePointAt(cursor));
        }
        if (cursor >= this.length) {
            final SourceSpan span = new SourceSpan(quoteStart, this.length);
            if (isRecovering()) {
                addRecovery(
                        QueryDiagnosticCode.UNCLOSED_QUOTE,
                        span,
                        "Ignored an unmatched quote and preserved recognized terms.",
                        QueryRecoveryAction.IGNORED_UNMATCHED_QUOTE);
                this.position = this.length;
                return recognizedTermsAsAnd(quoteStart + 1, this.length);
            }
            addError(QueryDiagnosticCode.UNCLOSED_QUOTE, span, "Quoted phrase has no closing quote.");
            this.position = this.length;
            return null;
        }
        final SourceSpan contentSpan = new SourceSpan(quoteStart + 1, cursor);
        if (!checkPhraseBounds(contentSpan)) {
            this.position = cursor + 1;
            return null;
        }
        final String text = this.input.substring(contentSpan.startOffset(), contentSpan.endOffset());
        this.position = cursor + 1;
        return phrase(text, new SourceSpan(quoteStart, this.position), contentSpan);
    }

    private QueryExpression parseTermOrPrefix() {
        final int start = this.position;
        final int end = scanTerm(this.position);
        final SourceSpan termSpan = new SourceSpan(start, end);
        if (!checkTokenLength(termSpan, QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED)) {
            this.position = end;
            return null;
        }
        final String term = this.input.substring(start, end);
        this.position = end;
        if (this.position < this.length && this.input.charAt(this.position) == '*') {
            final SourceSpan wildcardSpan = new SourceSpan(this.position, this.position + 1);
            if (this.position + 1 < this.length && isTermStart(this.input.codePointAt(this.position + 1))) {
                if (isRecovering()) {
                    this.position++;
                    this.syntheticDelimiter = true;
                    addRecovery(
                            QueryDiagnosticCode.INVALID_WILDCARD_SHAPE,
                            wildcardSpan,
                            "Treated an infix wildcard marker as a delimiter.",
                            QueryRecoveryAction.SPLIT_INVALID_WILDCARD);
                    return term(term, termSpan);
                }
                addError(
                        QueryDiagnosticCode.INVALID_WILDCARD_SHAPE,
                        new SourceSpan(start, this.position + 1),
                        "Infix wildcard syntax is not supported.");
                this.position++;
                return null;
            }
            if (this.position + 1 < this.length && this.input.charAt(this.position + 1) == '*') {
                if (isRecovering()) {
                    while (this.position < this.length && this.input.charAt(this.position) == '*') {
                        this.position++;
                    }
                    this.syntheticDelimiter = true;
                    addRecovery(
                            QueryDiagnosticCode.INVALID_WILDCARD_SHAPE,
                            wildcardSpan,
                            "Ignored malformed wildcard markers.",
                            QueryRecoveryAction.SPLIT_INVALID_WILDCARD);
                    return term(term, termSpan);
                }
                addError(
                        QueryDiagnosticCode.INVALID_WILDCARD_SHAPE,
                        new SourceSpan(start, this.position + 2),
                        "Repeated wildcard markers are not supported.");
                this.position += 2;
                return null;
            }
            this.position++;
            return prefix(term, term + "*", new SourceSpan(start, this.position), wildcardSpan);
        }
        return term(term, termSpan);
    }

    private boolean handleLeadingWildcard() {
        final SourceSpan span = new SourceSpan(this.position, this.position + 1);
        if (isRecovering()) {
            this.position++;
            addRecovery(
                    QueryDiagnosticCode.INVALID_WILDCARD_SHAPE,
                    span,
                    "Ignored a leading wildcard marker.",
                    QueryRecoveryAction.IGNORED_INVALID_WILDCARD_MARKER);
            return true;
        }
        addError(QueryDiagnosticCode.INVALID_WILDCARD_SHAPE, span, "Leading wildcard syntax is not supported.");
        this.position++;
        return false;
    }

    private QueryExpression parseProximity() {
        final int start = this.position;
        final int close = findClosingBracket(start + 1);
        final int scanEnd = close >= 0 ? close : this.length;
        final ProximityParts parts = scanProximityParts(start + 1, scanEnd);
        if (close >= 0 && parts.valid()) {
            this.position = close + 1;
            return proximity(
                    parts.left(),
                    parts.leftSpan(),
                    parts.distance(),
                    parts.distanceSpan(),
                    parts.right(),
                    parts.rightSpan(),
                    new SourceSpan(start, this.position));
        }
        final SourceSpan diagnosticSpan = new SourceSpan(start, close >= 0 ? close + 1 : this.length);
        final QueryDiagnosticCode diagnosticCode = parts.failureCode() == null ? QueryDiagnosticCode.MALFORMED_PROXIMITY
                : parts.failureCode();
        if (parts.resourceFailure()) {
            this.position = close >= 0 ? close + 1 : this.length;
            addError(diagnosticCode, diagnosticSpan, resourceDiagnosticMessage(diagnosticCode));
            return null;
        }
        if (isRecovering()) {
            this.position = close >= 0 ? close + 1 : this.length;
            addRecovery(
                    diagnosticCode,
                    diagnosticSpan,
                    "Dropped malformed proximity syntax and preserved recognized terms.",
                    QueryRecoveryAction.DROPPED_MALFORMED_PROXIMITY);
            return recognizedTermsAsAnd(start + 1, scanEnd);
        }
        this.position = close >= 0 ? close + 1 : this.length;
        addError(diagnosticCode, diagnosticSpan, "Malformed proximity syntax.");
        return null;
    }

    private ProximityParts scanProximityParts(final int start, final int end) {
        int cursor = skipWhitespace(start, end);
        final int leftStart = cursor;
        if (cursor >= end || !isTermStart(this.input.codePointAt(cursor))) {
            return ProximityParts.invalid();
        }
        cursor = scanTerm(cursor);
        final SourceSpan leftSpan = new SourceSpan(leftStart, cursor);
        if (leftSpan.length() > this.options.maxProximityOperandLength()) {
            return ProximityParts.resourceFailure(QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        }
        final String left = this.input.substring(leftStart, cursor);
        cursor = skipWhitespace(cursor, end);
        final int distanceStart = cursor;
        if (cursor >= end || !isAsciiDigit(this.input.charAt(cursor))) {
            return ProximityParts.invalid();
        }
        long parsedDistance = 0L;
        while (cursor < end && isAsciiDigit(this.input.charAt(cursor))) {
            parsedDistance = (parsedDistance * 10L) + (this.input.charAt(cursor) - '0');
            if (parsedDistance > this.options.maxProximityDistance()) {
                return ProximityParts.resourceFailure(QueryDiagnosticCode.MALFORMED_PROXIMITY);
            }
            cursor++;
        }
        final SourceSpan distanceSpan = new SourceSpan(distanceStart, cursor);
        cursor = skipWhitespace(cursor, end);
        final int rightStart = cursor;
        if (cursor >= end || !isTermStart(this.input.codePointAt(cursor))) {
            return ProximityParts.invalid();
        }
        cursor = scanTerm(cursor);
        final SourceSpan rightSpan = new SourceSpan(rightStart, cursor);
        if (rightSpan.length() > this.options.maxProximityOperandLength()) {
            return ProximityParts.resourceFailure(QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        }
        final String right = this.input.substring(rightStart, cursor);
        cursor = skipWhitespace(cursor, end);
        if (cursor != end) {
            return ProximityParts.invalid();
        }
        return new ProximityParts(left, leftSpan, (int) parsedDistance, distanceSpan, right, rightSpan, true, null,
                false);
    }

    private QueryExpression recognizedTermsAsAnd(final int start, final int end) {
        QueryExpression root = null;
        int cursor = start;
        while (cursor < end) {
            final int codePoint = this.input.codePointAt(cursor);
            if (Character.isLetterOrDigit(codePoint)) {
                final int termStart = cursor;
                cursor = scanTerm(cursor);
                final SourceSpan span = sourceSpan(termStart, cursor);
                if (span.length() > this.options.maxTokenLength()) {
                    addError(
                            QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED,
                            span,
                            "Token length exceeds the configured parser limit.");
                    return null;
                }
                final QueryExpression term = term(this.input.substring(termStart, cursor), span);
                root = combine(QueryBooleanOperator.AND, root, term);
            } else {
                cursor += Character.charCount(codePoint);
            }
        }
        return root;
    }

    private QueryExpression combine(
            final QueryBooleanOperator operator,
            final QueryExpression left,
            final QueryExpression right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return booleanExpression(operator, List.of(left, right), union(left.sourceSpan(), right.sourceSpan()));
    }

    private QueryExpression booleanExpression(
            final QueryBooleanOperator operator,
            final List<QueryExpression> operands,
            final SourceSpan sourceSpan) {
        if (!claimNode(sourceSpan)) {
            return null;
        }
        return new BooleanExpression(operator, operands, sourceSpan);
    }

    private QueryExpression fieldScope(
            final String fieldName,
            final SourceSpan fieldSpan,
            final SourceSpan colonSpan,
            final QueryExpression child,
            final SourceSpan sourceSpan) {
        if (!claimNode(sourceSpan)) {
            return null;
        }
        return new FieldScopeExpression(fieldName, fieldSpan, colonSpan, child, sourceSpan);
    }

    private QueryExpression occurrence(
            final QueryOccurrence occurrence,
            final SourceSpan operatorSpan,
            final QueryExpression child) {
        final SourceSpan span = union(operatorSpan, child.sourceSpan());
        if (!claimNode(span)) {
            return null;
        }
        return new OccurrenceExpression(occurrence, operatorSpan, child, span);
    }

    private QueryExpression parenthesized(
            final QueryExpression child,
            final SourceSpan openSpan,
            final SourceSpan closeSpan,
            final boolean recoveredClose,
            final SourceSpan sourceSpan) {
        if (!claimNode(sourceSpan)) {
            return null;
        }
        return new ParenthesizedExpression(child, openSpan, closeSpan, recoveredClose, sourceSpan);
    }

    private QueryExpression phrase(final String text, final SourceSpan sourceSpan, final SourceSpan contentSpan) {
        if (!claimNode(sourceSpan)) {
            return null;
        }
        return new PhraseAtom(text, sourceSpan, contentSpan);
    }

    private QueryExpression prefix(
            final String prefix,
            final String tokenText,
            final SourceSpan sourceSpan,
            final SourceSpan wildcardSpan) {
        if (!claimNode(sourceSpan)) {
            return null;
        }
        return new PrefixAtom(prefix, tokenText, sourceSpan, wildcardSpan);
    }

    private QueryExpression proximity(
            final String left,
            final SourceSpan leftSpan,
            final int distance,
            final SourceSpan distanceSpan,
            final String right,
            final SourceSpan rightSpan,
            final SourceSpan sourceSpan) {
        if (!claimNode(sourceSpan)) {
            return null;
        }
        return new ProximityAtom(left, leftSpan, distance, distanceSpan, right, rightSpan, sourceSpan);
    }

    private QueryExpression term(final String term, final SourceSpan span) {
        if (!claimNode(span)) {
            return null;
        }
        return new TermAtom(term, span);
    }

    private boolean claimNode(final SourceSpan span) {
        if (this.nodeCount >= this.options.maxAstNodeCount()) {
            addError(
                    QueryDiagnosticCode.MAX_NODE_COUNT_EXCEEDED,
                    span,
                    "AST node count exceeds the configured parser limit.");
            return false;
        }
        this.nodeCount++;
        return true;
    }

    private boolean checkTokenLength(final SourceSpan span, final QueryDiagnosticCode code) {
        if (span.length() <= this.options.maxTokenLength()) {
            return true;
        }
        addError(code, span, "Token length exceeds the configured parser limit.");
        return false;
    }

    private boolean checkPhraseBounds(final SourceSpan contentSpan) {
        if (contentSpan.length() > this.options.maxPhraseContentLength()) {
            addError(
                    QueryDiagnosticCode.MAX_PHRASE_LENGTH_EXCEEDED,
                    contentSpan,
                    "Phrase content length exceeds the configured parser limit.");
            return false;
        }
        int tokenCount = 0;
        int cursor = contentSpan.startOffset();
        boolean insideToken = false;
        while (cursor < contentSpan.endOffset()) {
            final int codePoint = this.input.codePointAt(cursor);
            if (Character.isLetterOrDigit(codePoint)) {
                if (!insideToken) {
                    tokenCount++;
                    if (tokenCount > this.options.maxPhraseTokenCount()) {
                        addError(
                                QueryDiagnosticCode.MAX_PHRASE_TOKEN_COUNT_EXCEEDED,
                                contentSpan,
                                "Phrase token count exceeds the configured parser limit.");
                        return false;
                    }
                    insideToken = true;
                }
            } else {
                insideToken = false;
            }
            cursor += Character.charCount(codePoint);
        }
        return true;
    }

    private void handleEmptyOrBranch(final SourceSpan operatorSpan) {
        if (isRecovering()) {
            addRecovery(
                    QueryDiagnosticCode.DROPPED_EMPTY_OR_BRANCH,
                    operatorSpan,
                    "Dropped an empty OR branch.",
                    QueryRecoveryAction.DROPPED_EMPTY_OR_BRANCH);
        } else {
            addError(
                    QueryDiagnosticCode.DROPPED_EMPTY_OR_BRANCH,
                    operatorSpan,
                    "OR operator requires operands on both sides.");
        }
    }

    private void handleEmptyAndBranch(final SourceSpan operatorSpan) {
        if (isRecovering()) {
            addRecovery(
                    QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    operatorSpan,
                    "Dropped an empty AND branch.",
                    QueryRecoveryAction.DROPPED_EMPTY_AND_BRANCH);
        } else {
            addError(
                    QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    operatorSpan,
                    "Explicit AND operator requires operands on both sides.");
        }
    }

    private void handleDanglingUnary(final SourceSpan operatorSpan) {
        if (isRecovering()) {
            addRecovery(
                    QueryDiagnosticCode.DANGLING_UNARY_OPERATOR,
                    operatorSpan,
                    "Ignored a unary occurrence operator with no operand.",
                    QueryRecoveryAction.IGNORED_DANGLING_UNARY_OPERATOR);
        } else {
            addError(
                    QueryDiagnosticCode.DANGLING_UNARY_OPERATOR,
                    operatorSpan,
                    "Unary occurrence operator requires an operand.");
        }
    }

    private void addMissingFieldTarget(final SourceSpan colonSpan) {
        if (isRecovering()) {
            addRecovery(
                    QueryDiagnosticCode.MISSING_FIELD_TARGET,
                    colonSpan,
                    "Dropped a field prefix with no target.",
                    QueryRecoveryAction.DROPPED_MISSING_FIELD_TARGET);
        } else {
            addError(QueryDiagnosticCode.MISSING_FIELD_TARGET, colonSpan, "Field prefix requires a target atom.");
        }
    }

    private void addError(final QueryDiagnosticCode code, final SourceSpan span, final String message) {
        this.failed = true;
        addDiagnostic(code, QueryDiagnosticSeverity.ERROR, span, message, QueryRecoveryAction.NONE);
    }

    private void addRecovery(
            final QueryDiagnosticCode code,
            final SourceSpan span,
            final String message,
            final QueryRecoveryAction action) {
        this.recovered = true;
        addDiagnostic(code, QueryDiagnosticSeverity.WARNING, span, message, action);
    }

    private void addDiagnostic(
            final QueryDiagnosticCode code,
            final QueryDiagnosticSeverity severity,
            final SourceSpan span,
            final String message,
            final QueryRecoveryAction action) {
        if (this.diagnostics.size() < this.options.maxDiagnosticsCount()) {
            this.diagnostics.add(new QueryParseDiagnostic(code, severity, span, message, action));
            return;
        }
        if (severity == QueryDiagnosticSeverity.ERROR && !hasErrorDiagnostic()) {
            this.diagnostics.set(this.options.maxDiagnosticsCount() - 1, new QueryParseDiagnostic(
                    code,
                    severity,
                    span,
                    message,
                    action));
            this.diagnosticsTruncated = true;
            return;
        }
        if (!this.diagnosticsTruncated && this.options.maxDiagnosticsCount() > 1) {
            final int replaceIndex = diagnosticTruncationReplacementIndex();
            this.diagnostics.set(replaceIndex, new QueryParseDiagnostic(
                    QueryDiagnosticCode.MAX_DIAGNOSTICS_EXCEEDED,
                    QueryDiagnosticSeverity.WARNING,
                    span,
                    "Additional parser diagnostics were omitted after the configured limit.",
                    QueryRecoveryAction.TRUNCATED_DIAGNOSTICS));
            this.diagnosticsTruncated = true;
        }
    }

    private boolean hasErrorDiagnostic() {
        for (final QueryParseDiagnostic diagnostic : this.diagnostics) {
            if (diagnostic.severity() == QueryDiagnosticSeverity.ERROR) {
                return true;
            }
        }
        return false;
    }

    private int diagnosticTruncationReplacementIndex() {
        final int lastIndex = this.diagnostics.size() - 1;
        if (this.diagnostics.get(lastIndex).severity() != QueryDiagnosticSeverity.ERROR) {
            return lastIndex;
        }
        for (int index = 0; index < lastIndex; index++) {
            if (this.diagnostics.get(index).severity() != QueryDiagnosticSeverity.ERROR) {
                return index;
            }
        }
        return lastIndex;
    }

    private boolean hasWarningDiagnostic() {
        for (final QueryParseDiagnostic diagnostic : this.diagnostics) {
            if (diagnostic.severity() == QueryDiagnosticSeverity.WARNING) {
                return true;
            }
        }
        return false;
    }

    private SourceSpan currentSingleCharSpan() {
        return new SourceSpan(this.position, this.position + 1);
    }

    private SourceSpan currentCodePointSpan() {
        return new SourceSpan(this.position, this.position + Character.charCount(this.input.codePointAt(
                this.position)));
    }

    private static SourceSpan operatorSpan(final int offset) {
        return new SourceSpan(offset, offset + 1);
    }

    private SourceSpan spanFromCurrent(final int length) {
        return new SourceSpan(this.position, this.position + length);
    }

    private SourceSpan emptySpanAtCurrent() {
        return SourceSpan.emptyAt(this.position);
    }

    private static SourceSpan sourceSpan(final int start, final int end) {
        return new SourceSpan(start, end);
    }

    private boolean skipWhitespace() {
        final int original = this.position;
        while (this.position < this.length && Character.isWhitespace(this.input.charAt(this.position))) {
            this.position++;
        }
        return this.position != original;
    }

    private int skipWhitespace(final int start, final int end) {
        int cursor = start;
        while (cursor < end && Character.isWhitespace(this.input.charAt(cursor))) {
            cursor++;
        }
        return cursor;
    }

    private int scanTerm(final int start) {
        int cursor = start;
        while (cursor < this.length) {
            final int codePoint = this.input.codePointAt(cursor);
            if (!Character.isLetterOrDigit(codePoint)) {
                break;
            }
            cursor += Character.charCount(codePoint);
        }
        return cursor;
    }

    private int scanFieldIdentifier(final int start) {
        int cursor = start + 1;
        while (cursor < this.length && isAsciiFieldPart(this.input.charAt(cursor))) {
            cursor++;
        }
        return cursor;
    }

    private int findClosingBracket(final int start) {
        int cursor = start;
        while (cursor < this.length) {
            if (this.input.charAt(cursor) == ']') {
                return cursor;
            }
            cursor += Character.charCount(this.input.codePointAt(cursor));
        }
        return -1;
    }

    private boolean startsExpression() {
        if (this.position >= this.length) {
            return false;
        }
        if (startsWith("||") || startsWith("&&")) {
            return false;
        }
        final char current = this.input.charAt(this.position);
        return current != ')' && (current == '+' || current == '-' || current == '!' || current == '('
                || current == '"' || current == '[' || current == '*'
                || isTermStart(this.input.codePointAt(this.position))
                || isAsciiFieldStart(current));
    }

    private boolean startsWith(final String literal) {
        final int literalLength = literal.length();
        if (this.position + literalLength > this.length) {
            return false;
        }
        for (int index = 0; index < literalLength; index++) {
            if (this.input.charAt(this.position + index) != literal.charAt(index)) {
                return false;
            }
        }
        return true;
    }

    private boolean isRecovering() {
        return this.options.mode() == QueryParseMode.RECOVERING;
    }

    private static String resourceDiagnosticMessage(final QueryDiagnosticCode diagnosticCode) {
        if (diagnosticCode == QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED) {
            return "Token length exceeds the configured parser limit.";
        }
        return "Proximity distance exceeds the configured parser limit.";
    }

    private static SourceSpan union(final SourceSpan left, final SourceSpan right) {
        final int start = Math.min(left.startOffset(), right.startOffset());
        final int end = Math.max(left.endOffset(), right.endOffset());
        return new SourceSpan(start, end);
    }

    private static boolean isTermStart(final int value) {
        return Character.isLetterOrDigit(value);
    }

    private static boolean isAsciiFieldStart(final char value) {
        return (value >= 'A' && value <= 'Z') || (value >= 'a' && value <= 'z') || value == '_';
    }

    private static boolean isAsciiFieldPart(final char value) {
        return isAsciiFieldStart(value) || isAsciiDigit(value);
    }

    private static boolean isAsciiDigit(final char value) {
        return value >= '0' && value <= '9';
    }

    private record ProximityParts(
            String left,
            SourceSpan leftSpan,
            int distance,
            SourceSpan distanceSpan,
            String right,
            SourceSpan rightSpan,
            boolean valid,
            QueryDiagnosticCode failureCode,
            boolean resourceFailure) {

        private static ProximityParts invalid() {
            return invalid(QueryDiagnosticCode.MALFORMED_PROXIMITY);
        }

        private static ProximityParts invalid(final QueryDiagnosticCode code) {
            return createInvalid(code, false);
        }

        private static ProximityParts resourceFailure(final QueryDiagnosticCode code) {
            return createInvalid(code, true);
        }

        private static ProximityParts createInvalid(final QueryDiagnosticCode code, final boolean resourceFailure) {
            final SourceSpan empty = SourceSpan.emptyAt(0);
            return new ProximityParts("", empty, 0, empty, "", empty, false, code, resourceFailure);
        }
    }

    private static final class UnaryOperators {

        private final int firstOffset;
        private final QueryOccurrence firstOccurrence;
        private int[] additionalOffsets;
        private QueryOccurrence[] additionalOccurrences;
        private int additionalSize;

        private UnaryOperators(final int firstOffset, final QueryOccurrence firstOccurrence) {
            this.firstOffset = firstOffset;
            this.firstOccurrence = firstOccurrence;
        }

        private void add(final int offset, final QueryOccurrence occurrence) {
            if (this.additionalOffsets == null) {
                this.additionalOffsets = new int[4];
                this.additionalOccurrences = new QueryOccurrence[4];
            } else if (this.additionalOffsets.length == this.additionalSize) {
                expand();
            }
            this.additionalOffsets[this.additionalSize] = offset;
            this.additionalOccurrences[this.additionalSize] = occurrence;
            this.additionalSize++;
        }

        private int offset(final int index) {
            if (index == 0) {
                return this.firstOffset;
            }
            return this.additionalOffsets[index - 1];
        }

        private QueryOccurrence occurrence(final int index) {
            if (index == 0) {
                return this.firstOccurrence;
            }
            return this.additionalOccurrences[index - 1];
        }

        private void expand() {
            final int newLength = this.additionalOffsets.length * 2;
            final int[] expandedOffsets = new int[newLength];
            final QueryOccurrence[] expandedOccurrences = new QueryOccurrence[newLength];
            System.arraycopy(this.additionalOffsets, 0, expandedOffsets, 0, this.additionalOffsets.length);
            System.arraycopy(
                    this.additionalOccurrences,
                    0,
                    expandedOccurrences,
                    0,
                    this.additionalOccurrences.length);
            this.additionalOffsets = expandedOffsets;
            this.additionalOccurrences = expandedOccurrences;
        }
    }
}
