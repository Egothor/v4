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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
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
import org.egothor.kernel.query.parser.diagnostics.QueryParseDiagnostic;
import org.egothor.kernel.query.parser.diagnostics.QueryRecoveryAction;
import org.egothor.kernel.query.parser.diagnostics.QueryDiagnosticSeverity;
import org.junit.jupiter.api.Test;

final class QueryStringParserTest {

    @Test
    void parsesStrictAtomicForms() {
        final TermAtom exact = assertRoot("alpha", TermAtom.class);
        assertEquals("alpha", exact.term());
        assertEquals(0, exact.sourceSpan().startOffset());
        assertEquals(5, exact.sourceSpan().endOffset());

        assertEquals("Příliš", assertRoot("Příliš", TermAtom.class).term());
        assertEquals("𐐀abc", assertRoot("𐐀abc", TermAtom.class).term());

        final FieldScopeExpression fielded = assertRoot("title:alpha", FieldScopeExpression.class);
        assertEquals("title", fielded.fieldName());
        assertEquals("alpha", assertInstanceOf(TermAtom.class, fielded.expression()).term());

        final FieldScopeExpression textField = assertRoot("_text:alpha", FieldScopeExpression.class);
        assertEquals("_text", textField.fieldName());

        final PrefixAtom prefix = assertRoot("abc*", PrefixAtom.class);
        assertEquals("abc", prefix.prefix());
        assertEquals("abc*", prefix.tokenText());
        assertEquals(3, prefix.wildcardSpan().startOffset());

        final FieldScopeExpression fieldedPrefix = assertRoot("title:abc*", FieldScopeExpression.class);
        assertEquals("abc", assertInstanceOf(PrefixAtom.class, fieldedPrefix.expression()).prefix());
    }

    @Test
    void parsesPhraseAndProximityAtomsStructurally() {
        final PhraseAtom phrase = assertRoot("\"alpha beta\"", PhraseAtom.class);
        assertEquals("alpha beta", phrase.text());
        assertEquals(1, phrase.contentSpan().startOffset());
        assertEquals(11, phrase.contentSpan().endOffset());

        final PhraseAtom single = assertRoot("\"alpha\"", PhraseAtom.class);
        assertEquals("alpha", single.text());

        final FieldScopeExpression fieldedPhrase = assertRoot("title:\"alpha beta\"", FieldScopeExpression.class);
        assertEquals("alpha beta", assertInstanceOf(PhraseAtom.class, fieldedPhrase.expression()).text());

        final ProximityAtom proximity = assertRoot("[alpha 3 beta]", ProximityAtom.class);
        assertEquals("alpha", proximity.leftOperand());
        assertEquals(3, proximity.distance());
        assertEquals("beta", proximity.rightOperand());

        final FieldScopeExpression fieldedProximity = assertRoot("title:[alpha 3 beta]", FieldScopeExpression.class);
        assertEquals(3, assertInstanceOf(ProximityAtom.class, fieldedProximity.expression()).distance());

        final ProximityAtom adjacentProximity = assertRoot("[alpha 0 beta]", ProximityAtom.class);
        assertEquals("alpha", adjacentProximity.leftOperand());
        assertEquals(0, adjacentProximity.distance());
        assertEquals("beta", adjacentProximity.rightOperand());

        final FieldScopeExpression fieldedAdjacent = assertRoot("title:[alpha 0 beta]", FieldScopeExpression.class);
        assertEquals(0, assertInstanceOf(ProximityAtom.class, fieldedAdjacent.expression()).distance());
    }

    @Test
    void parsesBooleanPrecedenceAndOccurrences() {
        final BooleanExpression implicit = assertRoot("a b c", BooleanExpression.class);
        assertEquals(QueryBooleanOperator.AND, implicit.operator());
        assertEquals(List.of("a", "b", "c"), terms(implicit));

        final BooleanExpression explicit = assertRoot("a && b", BooleanExpression.class);
        assertEquals(QueryBooleanOperator.AND, explicit.operator());
        assertEquals(List.of("a", "b"), terms(explicit));

        final BooleanExpression or = assertRoot("a || b", BooleanExpression.class);
        assertEquals(QueryBooleanOperator.OR, or.operator());

        final BooleanExpression precedence = assertRoot("a || b c", BooleanExpression.class);
        assertEquals(QueryBooleanOperator.OR, precedence.operator());
        assertInstanceOf(BooleanExpression.class, precedence.operands().get(1));

        final BooleanExpression grouped = assertRoot("(a || b) c", BooleanExpression.class);
        assertEquals(QueryBooleanOperator.AND, grouped.operator());
        final ParenthesizedExpression parenthesized = assertInstanceOf(ParenthesizedExpression.class,
                grouped.operands().get(0));
        assertEquals(QueryBooleanOperator.OR, assertInstanceOf(BooleanExpression.class, parenthesized.expression())
                .operator());

        assertEquals(QueryOccurrence.REQUIRED, assertRoot("+a", OccurrenceExpression.class).occurrence());
        assertEquals(QueryOccurrence.PROHIBITED, assertRoot("-a", OccurrenceExpression.class).occurrence());
        assertEquals(QueryOccurrence.PROHIBITED, assertRoot("!a", OccurrenceExpression.class).occurrence());
        assertEquals(QueryParseStatus.SUCCESS, QueryStringParser.parse("-a").status());

        assertEquals(List.of("a", "OR", "b"), terms(assertRoot("a OR b", BooleanExpression.class)));
    }

    @Test
    void preservesFieldScopeStructure() {
        final BooleanExpression oneAtomScope = assertRoot("field:a b", BooleanExpression.class);
        final FieldScopeExpression left = assertInstanceOf(FieldScopeExpression.class, oneAtomScope.operands().get(0));
        assertEquals("field", left.fieldName());
        assertEquals("a", assertInstanceOf(TermAtom.class, left.expression()).term());
        assertEquals("b", assertInstanceOf(TermAtom.class, oneAtomScope.operands().get(1)).term());

        final FieldScopeExpression groupedAnd = assertRoot("field:(a b)", FieldScopeExpression.class);
        final ParenthesizedExpression andGroup = assertInstanceOf(ParenthesizedExpression.class,
                groupedAnd.expression());
        assertEquals(QueryBooleanOperator.AND, assertInstanceOf(BooleanExpression.class, andGroup.expression())
                .operator());

        final FieldScopeExpression groupedOr = assertRoot("field:(a || b)", FieldScopeExpression.class);
        final ParenthesizedExpression orGroup = assertInstanceOf(ParenthesizedExpression.class, groupedOr.expression());
        assertEquals(QueryBooleanOperator.OR, assertInstanceOf(BooleanExpression.class, orGroup.expression())
                .operator());
    }

    @Test
    void failsStrictMalformedInput() {
        assertFailed("\"a b", QueryDiagnosticCode.UNCLOSED_QUOTE);
        assertFailed("(a b", QueryDiagnosticCode.UNMATCHED_OPEN_PARENTHESIS);
        assertFailed("a )", QueryDiagnosticCode.UNMATCHED_CLOSE_PARENTHESIS);
        assertFailed("[a 3", QueryDiagnosticCode.MALFORMED_PROXIMITY);
        assertFailed("[a b]", QueryDiagnosticCode.MALFORMED_PROXIMITY);
        assertFailed("[a x b]", QueryDiagnosticCode.MALFORMED_PROXIMITY);
        assertFailed("[a -1 b]", QueryDiagnosticCode.MALFORMED_PROXIMITY);
        assertFailed("a*b", QueryDiagnosticCode.INVALID_WILDCARD_SHAPE);
        assertFailed("*a", QueryDiagnosticCode.INVALID_WILDCARD_SHAPE);
        assertFailed("a*b*", QueryDiagnosticCode.INVALID_WILDCARD_SHAPE);
        assertFailed("&& a", QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT);
        assertFailed("&&", QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT);
        assertFailed("a &&", QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT);
        assertFailed("+", QueryDiagnosticCode.DANGLING_UNARY_OPERATOR);
        assertFailed("-", QueryDiagnosticCode.DANGLING_UNARY_OPERATOR);
        assertFailed("!", QueryDiagnosticCode.DANGLING_UNARY_OPERATOR);
        assertFailed("field:", QueryDiagnosticCode.MISSING_FIELD_TARGET);
    }

    @Test
    void recoversWithCheapAndBiasedSemantics() {
        assertRecoveredTerms("\"a b", List.of("a", "b"), QueryDiagnosticCode.UNCLOSED_QUOTE);
        assertRecoveredTerms("a*b", List.of("a", "b"), QueryDiagnosticCode.INVALID_WILDCARD_SHAPE);
        assertRecoveredTerms("a*b*c", List.of("a", "b", "c"), QueryDiagnosticCode.INVALID_WILDCARD_SHAPE);
        assertRecoveredTerms("*a", List.of("a"), QueryDiagnosticCode.INVALID_WILDCARD_SHAPE);
        assertEquals(QueryParseStatus.SUCCESS, QueryStringParser.parse("a*",
                QueryParseOptions.recoveringDefaults()).status());

        assertRecoveredTerms("[a 3", List.of("a", "3"), QueryDiagnosticCode.MALFORMED_PROXIMITY);
        assertRecoveredTerms("[a b]", List.of("a", "b"), QueryDiagnosticCode.MALFORMED_PROXIMITY);
        assertRecoveredTerms("[a x b]", List.of("a", "x", "b"), QueryDiagnosticCode.MALFORMED_PROXIMITY);
        assertRecoveredTerms("[a -1 b]", List.of("a", "1", "b"), QueryDiagnosticCode.MALFORMED_PROXIMITY);
        assertRecoveredTerms("a ) b", List.of("a", "b"), QueryDiagnosticCode.UNMATCHED_CLOSE_PARENTHESIS);

        final QueryParseResult missingClose = parseRecovering("field:(a b");
        assertEquals(QueryParseStatus.RECOVERED, missingClose.status());
        final FieldScopeExpression scoped = assertInstanceOf(FieldScopeExpression.class, root(missingClose));
        final ParenthesizedExpression parenthesized = assertInstanceOf(ParenthesizedExpression.class,
                scoped.expression());
        assertTrue(parenthesized.recoveredClose());
        assertEquals(List.of("a", "b"), terms(parenthesized.expression()));

        assertRecoveredTerms("a ||", List.of("a"), QueryDiagnosticCode.DROPPED_EMPTY_OR_BRANCH);
        assertRecoveredTerms("|| a", List.of("a"), QueryDiagnosticCode.DROPPED_EMPTY_OR_BRANCH);
        assertRecoveredTerms("&& a", List.of("a"), QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT);
        assertRecoveredTerms("a &&", List.of("a"), QueryDiagnosticCode.UNSUPPORTED_CONSTRUCT);

        final QueryParseResult dangling = parseRecovering("+");
        assertEquals(QueryParseStatus.RECOVERED, dangling.status());
        assertFalse(dangling.hasRoot());
        assertDiagnostic(dangling, QueryDiagnosticCode.DANGLING_UNARY_OPERATOR);

        final QueryParseResult missingField = parseRecovering("field:");
        assertEquals(QueryParseStatus.RECOVERED, missingField.status());
        assertFalse(missingField.hasRoot());
        assertDiagnostic(missingField, QueryDiagnosticCode.MISSING_FIELD_TARGET);
    }

    @Test
    void enforcesResourceBoundsAndImmutableCollections() {
        final QueryParseOptions shortQuery = new QueryParseOptions(
                QueryParseMode.STRICT,
                3,
                8,
                16,
                8,
                16,
                16,
                8,
                8,
                16);
        assertEquals(QueryDiagnosticCode.MAX_QUERY_LENGTH_EXCEEDED, QueryStringParser.parse("abcd", shortQuery)
                .diagnostics().get(0).code());

        assertFailedWithOptions("abcd", optionsWithTokenLimit(3), QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        assertFailedWithOptions("((a))", optionsWithDepth(1), QueryDiagnosticCode.MAX_NESTING_EXCEEDED);
        assertFailedWithOptions("a b", optionsWithNodeLimit(1), QueryDiagnosticCode.MAX_NODE_COUNT_EXCEEDED);
        assertFailedWithOptions("\"a b c\"", optionsWithPhraseTokenLimit(2),
                QueryDiagnosticCode.MAX_PHRASE_TOKEN_COUNT_EXCEEDED);
        assertFailedWithOptions("[a 9 b]", optionsWithProximityDistance(3), QueryDiagnosticCode.MALFORMED_PROXIMITY);
        assertEquals(QueryParseStatus.SUCCESS, QueryStringParser.parse("[a 0 b]", optionsWithProximityDistance(0))
                .status());
        assertFailedWithOptions("[a 1 b]", optionsWithProximityDistance(0), QueryDiagnosticCode.MALFORMED_PROXIMITY);
        assertFailedWithOptions("[abcd 1 b]", optionsWithProximityOperandLimit(3),
                QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        assertFailedWithOptions("[a 1 bcde]", optionsWithProximityOperandLimit(3),
                QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        assertFailedWithOptions("[abcd x]", optionsWithProximityOperandLimit(3),
                QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        assertFailedWithOptions("field:a", optionsWithTokenLimit(3), QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);

        final QueryParseResult recoveringNodeLimit = QueryStringParser.parse(
                "a b",
                new QueryParseOptions(QueryParseMode.RECOVERING, 128, 8, 1, 8, 16, 64, 8, 8, 16));
        assertEquals(QueryParseStatus.FAILED, recoveringNodeLimit.status());
        assertDiagnostic(recoveringNodeLimit, QueryDiagnosticCode.MAX_NODE_COUNT_EXCEEDED);

        final QueryParseResult fieldDepth = QueryStringParser.parse(
                "(field:(a))",
                new QueryParseOptions(QueryParseMode.STRICT, 128, 1, 32, 8, 16, 64, 8, 8, 16));
        assertEquals(QueryParseStatus.FAILED, fieldDepth.status());
        assertDiagnostic(fieldDepth, QueryDiagnosticCode.MAX_NESTING_EXCEEDED);

        final StringBuilder unaryBuilder = new StringBuilder(256);
        for (int index = 0; index < 128; index++) {
            unaryBuilder.append('+');
        }
        unaryBuilder.append('a');
        assertEquals(QueryParseStatus.SUCCESS, QueryStringParser.parse(unaryBuilder.toString(),
                new QueryParseOptions(QueryParseMode.STRICT, 512, 8, 256, 8, 16, 64, 8, 8, 16)).status());

        final QueryParseResult capped = QueryStringParser.parse("a*b*c*d", new QueryParseOptions(
                QueryParseMode.RECOVERING,
                128,
                8,
                32,
                1,
                16,
                64,
                8,
                8,
                16));
        assertEquals(1, capped.diagnostics().size());

        final BooleanExpression expression = assertRoot("a b", BooleanExpression.class);
        assertThrows(UnsupportedOperationException.class, () -> expression.operands().add(new TermAtom(
                "c",
                expression.sourceSpan())));
        assertThrows(UnsupportedOperationException.class, () -> capped.diagnostics().add(capped.diagnostics()
                .get(0)));

        assertEquals(0, expression.sourceSpan().startOffset());
        assertEquals(3, expression.sourceSpan().endOffset());
        final QueryParseDiagnostic diagnostic = parseRecovering("a*b").diagnostics().get(0);
        assertEquals(QueryDiagnosticSeverity.WARNING, diagnostic.severity());
        assertEquals(QueryRecoveryAction.SPLIT_INVALID_WILDCARD, diagnostic.recoveryAction());
    }

    @Test
    void resourceBoundsFailInRecoveringMode() {
        assertFailedWithOptions("abcd", optionsWithMode(optionsWithTokenLimit(3), QueryParseMode.RECOVERING),
                QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        assertFailedWithOptions("[abcd 1 b]", optionsWithMode(optionsWithProximityOperandLimit(3),
                QueryParseMode.RECOVERING), QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        assertFailedWithOptions("[a 1 bcde]", optionsWithMode(optionsWithProximityOperandLimit(3),
                QueryParseMode.RECOVERING), QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        assertFailedWithOptions("[abcd x]", optionsWithMode(optionsWithProximityOperandLimit(3),
                QueryParseMode.RECOVERING), QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        assertFailedWithOptions("[a 9 b]", optionsWithMode(optionsWithProximityDistance(3),
                QueryParseMode.RECOVERING), QueryDiagnosticCode.MALFORMED_PROXIMITY);
        assertFailedWithOptions("a*bbbb", optionsWithMode(optionsWithTokenLimit(3), QueryParseMode.RECOVERING),
                QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        assertFailedWithOptions("\"abcd", optionsWithMode(optionsWithTokenLimit(3), QueryParseMode.RECOVERING),
                QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        assertFailedWithOptions("field:a", optionsWithMode(optionsWithTokenLimit(3), QueryParseMode.RECOVERING),
                QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED);
        assertEquals(QueryDiagnosticCode.MAX_QUERY_LENGTH_EXCEEDED, QueryStringParser.parse(
                "abcd",
                new QueryParseOptions(QueryParseMode.RECOVERING, 3, 8, 32, 8, 16, 64, 8, 8, 16)).diagnostics()
                .get(0).code());
        assertFailedWithOptions("((a))", optionsWithMode(optionsWithDepth(1), QueryParseMode.RECOVERING),
                QueryDiagnosticCode.MAX_NESTING_EXCEEDED);
        assertFailedWithOptions("\"abcd\"", optionsWithMode(new QueryParseOptions(
                QueryParseMode.STRICT,
                128,
                8,
                32,
                8,
                16,
                3,
                8,
                8,
                16), QueryParseMode.RECOVERING), QueryDiagnosticCode.MAX_PHRASE_LENGTH_EXCEEDED);
        assertFailedWithOptions("\"a b c\"", optionsWithMode(optionsWithPhraseTokenLimit(2),
                QueryParseMode.RECOVERING), QueryDiagnosticCode.MAX_PHRASE_TOKEN_COUNT_EXCEEDED);
    }

    @Test
    void diagnosticCapPreservesConcreteRootCause() {
        final QueryParseResult capOneErrorAfterWarning = QueryStringParser.parse("a*bbbb", new QueryParseOptions(
                QueryParseMode.RECOVERING,
                128,
                8,
                32,
                1,
                3,
                64,
                8,
                8,
                16));
        assertEquals(QueryParseStatus.FAILED, capOneErrorAfterWarning.status());
        assertEquals(1, capOneErrorAfterWarning.diagnostics().size());
        assertEquals(QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED, capOneErrorAfterWarning.diagnostics().get(0)
                .code());
        assertEquals(QueryDiagnosticSeverity.ERROR, capOneErrorAfterWarning.diagnostics().get(0).severity());

        final QueryParseResult cappedWarnings = QueryStringParser.parse("a*b*c*d", new QueryParseOptions(
                QueryParseMode.RECOVERING,
                128,
                8,
                32,
                2,
                16,
                64,
                8,
                8,
                16));
        assertEquals(QueryParseStatus.RECOVERED, cappedWarnings.status());
        assertEquals(2, cappedWarnings.diagnostics().size());
        assertDiagnostic(cappedWarnings, QueryDiagnosticCode.MAX_DIAGNOSTICS_EXCEEDED);
    }

    @Test
    void publicConstructorsRejectInconsistentStates() {
        final SourceSpan span = new SourceSpan(0, 1);
        final TermAtom term = new TermAtom("a", span);
        final QueryParseDiagnostic warning = new QueryParseDiagnostic(
                QueryDiagnosticCode.INVALID_WILDCARD_SHAPE,
                QueryDiagnosticSeverity.WARNING,
                span,
                "Recovered invalid wildcard.",
                QueryRecoveryAction.SPLIT_INVALID_WILDCARD);
        final QueryParseDiagnostic error = new QueryParseDiagnostic(
                QueryDiagnosticCode.MAX_TOKEN_LENGTH_EXCEEDED,
                QueryDiagnosticSeverity.ERROR,
                span,
                "Token length exceeds the configured parser limit.",
                QueryRecoveryAction.NONE);
        final QueryParseDiagnostic truncation = new QueryParseDiagnostic(
                QueryDiagnosticCode.MAX_DIAGNOSTICS_EXCEEDED,
                QueryDiagnosticSeverity.WARNING,
                span,
                "Additional parser diagnostics were omitted after the configured limit.",
                QueryRecoveryAction.TRUNCATED_DIAGNOSTICS);

        assertThrows(IllegalArgumentException.class, () -> new QueryParseResult(
                QueryParseStatus.FAILED,
                QueryParseMode.STRICT,
                term,
                List.of()));
        assertThrows(IllegalArgumentException.class, () -> new QueryParseResult(
                QueryParseStatus.SUCCESS,
                QueryParseMode.STRICT,
                term,
                List.of(warning)));
        assertThrows(IllegalArgumentException.class, () -> new QueryParseResult(
                QueryParseStatus.RECOVERED,
                QueryParseMode.RECOVERING,
                term,
                List.of()));
        assertThrows(IllegalArgumentException.class, () -> new QueryParseResult(
                QueryParseStatus.RECOVERED,
                QueryParseMode.STRICT,
                term,
                List.of(warning)));
        assertThrows(IllegalArgumentException.class, () -> new QueryParseResult(
                QueryParseStatus.RECOVERED,
                QueryParseMode.RECOVERING,
                term,
                List.of(error)));
        assertThrows(IllegalArgumentException.class, () -> new QueryParseResult(
                QueryParseStatus.RECOVERED,
                QueryParseMode.RECOVERING,
                term,
                List.of(truncation)));
        assertThrows(IllegalArgumentException.class, () -> new QueryParseResult(
                QueryParseStatus.FAILED,
                QueryParseMode.STRICT,
                null,
                List.of(warning)));
        assertThrows(IllegalArgumentException.class, () -> new TermAtom("a-b", span));
        assertThrows(IllegalArgumentException.class, () -> new PrefixAtom("abc", "abcd*", new SourceSpan(0, 4),
                new SourceSpan(3, 4)));
        assertThrows(IllegalArgumentException.class, () -> new PrefixAtom("a-b", "a-b*", new SourceSpan(0, 4),
                new SourceSpan(3, 4)));
        assertThrows(IllegalArgumentException.class, () -> new FieldScopeExpression("český", span, span, term, span));
        assertThrows(IllegalArgumentException.class, () -> new FieldScopeExpression("9field", span, span, term, span));
        assertEquals(0, new ProximityAtom("a", span, 0, span, "c", span, new SourceSpan(0, 7)).distance());
        assertThrows(IllegalArgumentException.class, () -> new ProximityAtom(
                "a-b",
                span,
                1,
                span,
                "c",
                span,
                new SourceSpan(0, 7)));
        assertThrows(IllegalArgumentException.class, () -> new ProximityAtom(
                "a",
                span,
                -1,
                span,
                "c",
                span,
                new SourceSpan(0, 7)));
    }

    private static <T extends QueryExpression> T assertRoot(final String input, final Class<T> type) {
        final QueryParseResult result = QueryStringParser.parse(input);
        assertEquals(QueryParseStatus.SUCCESS, result.status());
        return assertInstanceOf(type, root(result));
    }

    private static QueryExpression root(final QueryParseResult result) {
        assertTrue(result.hasRoot());
        return result.root().orElseThrow();
    }

    private static void assertFailed(final String input, final QueryDiagnosticCode code) {
        assertFailedWithOptions(input, QueryParseOptions.defaults(), code);
    }

    private static void assertFailedWithOptions(
            final String input,
            final QueryParseOptions options,
            final QueryDiagnosticCode code) {
        final QueryParseResult result = QueryStringParser.parse(input, options);
        assertEquals(QueryParseStatus.FAILED, result.status());
        assertDiagnostic(result, code);
    }

    private static void assertRecoveredTerms(
            final String input,
            final List<String> expectedTerms,
            final QueryDiagnosticCode code) {
        final QueryParseResult result = parseRecovering(input);
        assertEquals(QueryParseStatus.RECOVERED, result.status());
        assertDiagnostic(result, code);
        assertEquals(expectedTerms, terms(root(result)));
    }

    private static QueryParseResult parseRecovering(final String input) {
        return QueryStringParser.parse(input, QueryParseOptions.recoveringDefaults());
    }

    private static void assertDiagnostic(final QueryParseResult result, final QueryDiagnosticCode code) {
        boolean found = false;
        for (int index = 0; index < result.diagnostics().size(); index++) {
            found |= result.diagnostics().get(index).code() == code;
        }
        assertTrue(found, "Expected diagnostic code " + code);
    }

    private static List<String> terms(final QueryExpression expression) {
        final ArrayList<String> output = new ArrayList<>();
        collectTerms(expression, output);
        return output;
    }

    private static void collectTerms(final QueryExpression expression, final List<String> output) {
        if (expression instanceof TermAtom term) {
            output.add(term.term());
        } else if (expression instanceof BooleanExpression booleanExpression) {
            for (int index = 0; index < booleanExpression.operands().size(); index++) {
                collectTerms(booleanExpression.operands().get(index), output);
            }
        } else if (expression instanceof ParenthesizedExpression parenthesizedExpression) {
            collectTerms(parenthesizedExpression.expression(), output);
        } else if (expression instanceof FieldScopeExpression fieldScopeExpression) {
            collectTerms(fieldScopeExpression.expression(), output);
        } else if (expression instanceof OccurrenceExpression occurrenceExpression) {
            collectTerms(occurrenceExpression.expression(), output);
        }
    }

    private static QueryParseOptions optionsWithTokenLimit(final int limit) {
        return new QueryParseOptions(QueryParseMode.STRICT, 128, 8, 32, 8, limit, 64, 8, 8, limit);
    }

    private static QueryParseOptions optionsWithDepth(final int depth) {
        return new QueryParseOptions(QueryParseMode.STRICT, 128, depth, 32, 8, 16, 64, 8, 8, 16);
    }

    private static QueryParseOptions optionsWithNodeLimit(final int nodeLimit) {
        return new QueryParseOptions(QueryParseMode.STRICT, 128, 8, nodeLimit, 8, 16, 64, 8, 8, 16);
    }

    private static QueryParseOptions optionsWithPhraseTokenLimit(final int limit) {
        return new QueryParseOptions(QueryParseMode.STRICT, 128, 8, 32, 8, 16, 64, limit, 8, 16);
    }

    private static QueryParseOptions optionsWithProximityDistance(final int distance) {
        return new QueryParseOptions(QueryParseMode.STRICT, 128, 8, 32, 8, 16, 64, 8, distance, 16);
    }

    private static QueryParseOptions optionsWithProximityOperandLimit(final int limit) {
        return new QueryParseOptions(QueryParseMode.STRICT, 128, 8, 32, 8, 16, 64, 8, 8, limit);
    }

    private static QueryParseOptions optionsWithMode(final QueryParseOptions options, final QueryParseMode mode) {
        return options.withMode(mode);
    }
}
