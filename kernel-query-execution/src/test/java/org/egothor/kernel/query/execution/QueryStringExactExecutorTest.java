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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerCompatibilityPolicy;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.query.PrefixAcceptedTermDisclosureStatus;
import org.egothor.kernel.api.query.PrefixExpansionClauseKind;
import org.egothor.kernel.api.query.PrefixExpansionDiagnostics;
import org.egothor.kernel.api.query.QueryStringSearchOptions;
import org.egothor.kernel.api.query.PrefixExpansionFailureReason;
import org.egothor.kernel.api.query.PrefixExpansionStrategy;
import org.egothor.kernel.api.query.PhraseProximityOptions;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.query.SearchDiagnostics;
import org.egothor.kernel.api.query.SearchQueryDiagnosticCode;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.junit.jupiter.api.Test;

final class QueryStringExactExecutorTest {

    private static final int FIELD_ID = 2;
    private static final String FIELD_NAME = "body";
    private static final AnalyzerProfileDescriptor ANALYZER = analyzer();
    private static final SchemaSnapshot SCHEMA = schema(List.of(FieldCapability.EXACT_TERM_SEARCH));
    private static final SchemaSnapshot PREFIX_SCHEMA = schema(List.of(
            FieldCapability.EXACT_TERM_SEARCH,
            FieldCapability.PREFIX_SEARCH));
    private static final SchemaSnapshot POSITIONAL_SCHEMA = schema(List.of(
            FieldCapability.EXACT_TERM_SEARCH,
            FieldCapability.FULL_TEXT_SEARCH,
            FieldCapability.POSITIONAL_SEARCH));
    private static final SchemaSnapshot POSITIONAL_PREFIX_SCHEMA = schema(List.of(
            FieldCapability.EXACT_TERM_SEARCH,
            FieldCapability.PREFIX_SEARCH,
            FieldCapability.FULL_TEXT_SEARCH,
            FieldCapability.POSITIONAL_SEARCH));
    private static final TestHashFunction HASH = new TestHashFunction();
    private static final TestPostingData POSTING_DATA = postingData(false);

    @Test
    void perfP06VisitsMembershipOncePerCandidate() {
        for (final int depth : new int[] {1, 2, 4, 8, 16}) {
            String text = "\"alpha beta\"";
            for (int i = 0; i < depth; i++) {
                text = "gamma && (" + text + ")";
            }
            for (final int documents : new int[] {1, 2}) {
                final TestPostingData data = new TestPostingData(false);
                final int[] ids = documents == 1 ? new int[] {0} : new int[] {0, 1};
                final int[] tf = documents == 1 ? new int[] {1} : new int[] {1, 1};
                for (final String word : List.of("alpha", "beta", "gamma")) {
                    data.put(word, ids, tf);
                }
                for (final boolean negative : new boolean[] {false, true}) {
                    final CountingPositionAccess access = new CountingPositionAccess(
                            evidence("alpha", 0, 0), evidence("beta", 0, 1), evidence("alpha", 1, 0), evidence("beta", 1, 3));
                    final QueryStringExactExecutionResult result = executeWithPhraseContext(
                            negative ? "gamma && !(" + text + ")" : text, POSITIONAL_SCHEMA,
                            new TestPhraseProximityNormalizer(), ExactTermNormalizationStatus.SUCCESS,
                            new PrefixCapableSnapshot(data, access), true, options(false));
                    assertTrue(result.isSuccess());
                    assertEquals(negative ? documents - 1 : 1, result.executionResult().totalHits());
                    if (result.executionResult().totalHits() == 1) {
                        assertEquals(negative ? 1 : 0, result.executionResult().hits().getFirst().localDocId());
                    }
                    assertEquals(2 * documents, access.resetCount);
                }
            }
        }
    }

    @Test
    void perfP15OrdersRemainingConjuncts() {
        for (final int width : new int[] {2, 8, 32}) {
            for (final boolean sparseLast : new boolean[] {false, true}) {
                for (final boolean filter : new boolean[] {false, true}) {
                    final TestPostingData data = new TestPostingData(false);
                    final int[] ids = new int[30];
                    final int[] tf = new int[30];
                    java.util.Arrays.setAll(ids, i -> i);
                    java.util.Arrays.fill(tf, 1);
                    data.put("alpha", new int[] {1, 3, 5, 7}, new int[] {1, 2, 3, 4});
                    data.put("beta", new int[] {2, 4, 6, 8}, new int[] {1, 2, 3, 4});
                    final java.util.ArrayList<BoundExactBooleanQuery> terms = new java.util.ArrayList<>();
                    terms.add(boundTerm("alpha", 0));
                    for (int i = 0; i < width; i++) {
                        data.putHash(100 + i, ids, tf);
                        if (filter && i == width - 1) {
                            data.list(100 + i).unknownDf = true;
                        }
                        terms.add(new BoundExactBooleanQuery.BoundExactTerm(FIELD_ID, 0, 100 + i, i + 2));
                    }
                    terms.add(sparseLast ? terms.size() : 1, boundTerm("beta", 1));
                    terms.add(new BoundExactBooleanQuery.BoundExactNot(boundTerm("gamma", 100)));
                    final ExecutionSnapshot snapshot = new MultiBarrelSnapshot(new SingleBarrel(data, 7, 1, 31));
                    final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactAnd(terms);
                    final ScoringOptions scoring = filter ? ScoringOptions.booleanFilter() : ScoringOptions.tfIdf();
                    final ExactBooleanExecutionResult empty = new ExactBooleanExecutor().execute(snapshot, query, 10, scoring, null);
                    assertEquals(ExactBooleanExecutionStatus.SUCCESS, empty.status());
                    assertEquals(0, empty.totalHits());
                    int calls = 0;
                    for (int i = 0; i < width; i++) {
                        calls += data.list(100 + i).advances;
                    }
                    System.out.println("width=" + width + " sparseLast=" + sparseLast + " filter=" + filter + " denseAdvances=" + calls);
                    assertEquals(0, calls);
                    // A second fixture admits exactly one candidate, with unequal TF contributions at tied df.
                    data.list(HASH.hashValue("beta")).localDocIds[3] = 7;
                    final ExactBooleanExecutionResult one = new ExactBooleanExecutor().execute(snapshot, query, 10, scoring, null);
                    assertEquals(1, one.totalHits());
                    assertEquals(7, one.hits().getFirst().localDocId());
                    double expected = 0;
                    for (final BoundExactBooleanQuery term : terms) {
                        if (term instanceof BoundExactBooleanQuery.BoundExactTerm leaf) {
                            final boolean sparse = leaf.termHashLow() == HASH.hashValue("alpha")
                                    || leaf.termHashLow() == HASH.hashValue("beta");
                            expected += sparse ? (1 + Math.log(4)) * Math.log(31.0 / 4) : Math.log(31.0 / 30);
                        }
                    }
                    assertEquals(Double.doubleToRawLongBits(filter ? 0.0 : expected),
                            Double.doubleToRawLongBits(one.hits().getFirst().score()));
                }
            }
        }
    }

    @Test
    void perfP14PrunesEmptyRequiredBranches() {
        for (final boolean nested : new boolean[] {false, true}) {
            for (final boolean filter : new boolean[] {false, true}) {
                final TestPostingData first = new TestPostingData(false);
                final TestPostingData second = new TestPostingData(false);
                first.put("beta", new int[] {1}, new int[] {1});
                second.put("alpha", new int[] {0}, new int[] {1});
                final long[] hashes = new long[128];
                for (int i = 0; i < hashes.length; i++) {
                    hashes[i] = 100 + i;
                    first.putHash(hashes[i], new int[] {0}, new int[] {1});
                }
                second.putHash(hashes[0], new int[] {0}, new int[] {1});
                final PrefixExpansionResult expansion = PrefixExpansionResult.success(FIELD_ID,
                        org.egothor.kernel.api.query.PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY,
                        hashes.length, new long[hashes.length], hashes, new boolean[] {true, true}, SearchDiagnostics.empty());
                final BoundExactBooleanQuery required = boundTerm("alpha", 1);
                final BoundExactBooleanQuery and = new BoundExactBooleanQuery.BoundExactAnd(List.of(
                        new BoundExactBooleanQuery.BoundPrefix(FIELD_ID, expansion, 0), required));
                final BoundExactBooleanQuery query = nested
                        ? new BoundExactBooleanQuery.BoundExactOr(List.of(and, boundTerm("beta", 2))) : and;
                final ExecutionSnapshot snapshot = new MultiBarrelSnapshot(new SingleBarrel(first, 7, 1, 3),
                        new SingleBarrel(second, 8, 1, 3));
                if (filter) {
                    second.list(HASH.hashValue("alpha")).unknownDf = true;
                }
                final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(snapshot, query, 3,
                        filter ? ScoringOptions.booleanFilter() : ScoringOptions.tfIdf(), null);
                assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
                assertEquals(nested ? 2 : 1, result.totalHits());
                assertTrue(result.hits().stream().anyMatch(hit -> hit.barrelId() == 8 && hit.localDocId() == 0));
                if (nested) {
                    assertTrue(result.hits().stream().anyMatch(hit -> hit.barrelId() == 7 && hit.localDocId() == 1));
                }
                int opens = 0;
                int visited = 0;
                for (final long hash : hashes) {
                    opens += first.list(hash).opens;
                    visited += first.list(hash).visited;
                }
                System.out.println("nested=" + nested + " filter=" + filter + " opens=" + opens + " visited=" + visited);
                assertEquals(0, opens);
                assertEquals(0, visited);
            }
        }
    }

    @Test
    void perfP16ComputesSubtreeCostsOnce() {
        for (final int depth : new int[] {1, 2, 4, 8, 16}) {
            final long[] lows = {HASH.hashValue("alpha"), HASH.hashValue("beta")};
            final BoundExactBooleanQuery phrase = new BoundExactBooleanQuery.BoundPhraseProximity(
                    new BoundPhraseProximityClause.BoundPhrase(FIELD_ID, 0, 0,
                            org.egothor.kernel.query.parser.ast.SourceSpan.emptyAt(0), new long[2], lows, 2));
            BoundExactBooleanQuery query = phrase;
            for (int level = 0; level < depth; level++) {
                query = new BoundExactBooleanQuery.BoundExactAnd(List.of(boundTerm("gamma", level), query));
            }
            assertEquals(depth + 4, query.workPerCandidate());
            assertEquals(1, query.phraseProximityClauseCount());
            assertEquals(2, query.maxPhraseProximityRetainedTermCount());
            final TestPostingData[] data = {new TestPostingData(false), new TestPostingData(false)};
            final SingleBarrel[] barrels = new SingleBarrel[2];
            for (int b = 0; b < 2; b++) {
                final int[] ids = b == 0 ? new int[] {0} : new int[] {0, 1};
                final int[] tf = b == 0 ? new int[] {1} : new int[] {1, 1};
                for (final String word : List.of("alpha", "beta", "gamma")) {
                    data[b].put(word, ids, tf);
                }
                barrels[b] = new SingleBarrel(data[b], 7 + b, 1, 5);
            }
            final MultiBarrelSnapshot multi = new MultiBarrelSnapshot(barrels);
            final ExactBooleanScoringContext scoring = ExactBooleanScoringContext.prepare(multi, query, ScoringOptions.tfIdf());
            final BoundExactBooleanQuery.TermBindingContext bindings = new BoundExactBooleanQuery.TermBindingContext(barrels[0], 3);
            for (int b = 0; b < 2; b++) {
                bindings.reset(barrels[b]);
                assertEquals(1 + b, query.cardinality(bindings, b));
                assertEquals(1 + b, query.g9Cardinality(scoring, b));
            }
            for (final boolean hit : new boolean[] {false, true}) {
                final PrefixCapableSnapshot snapshot = new PrefixCapableSnapshot(data[0], new CountingPositionAccess(
                        evidence("alpha", 0, 0), evidence("beta", 0, hit ? 1 : 2)));
                try (PhraseProximityExecutionContext context = PhraseProximityExecutionContext.forQuery(
                        snapshot, org.egothor.kernel.api.query.PhraseProximityOptions.defaults(), query)) {
                    final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(snapshot, query,
                            1, ScoringOptions.tfIdf(), context);
                    assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
                    assertEquals(hit ? 1 : 0, result.totalHits());
                }
            }
        }
    }

    @Test
    void perfP18SharesSiblingTermNavigation() {
        for (final int count : new int[] {2, 8, 32}) {
            for (final boolean and : new boolean[] {false, true}) {
                for (final boolean filter : new boolean[] {false, true}) {
                    final TestPostingData data = new TestPostingData(false);
                    data.put("alpha", new int[] {0, 2}, new int[] {3, 5});
                    data.put("beta", new int[] {0, 1}, new int[] {2, 1});
                    final ExecutionSnapshot snapshot = new MultiBarrelSnapshot(new SingleBarrel(data, 7L, 1L, 7));
                    final java.util.ArrayList<BoundExactBooleanQuery> terms = new java.util.ArrayList<>();
                    final double[] reference = new double[3];
                    final double idf = Math.log(7.0 / 2);
                    for (int i = 0; i < count; i++) {
                        if (i == count / 2) {
                            terms.add(boundTerm("beta", i));
                            reference[0] += (1 + Math.log(2)) * idf;
                            reference[1] = idf;
                        }
                        terms.add(boundTerm("alpha", i + 1));
                        reference[0] += (1 + Math.log(3)) * idf;
                        reference[2] += (1 + Math.log(5)) * idf;
                    }
                    final BoundExactBooleanQuery query = and ? new BoundExactBooleanQuery.BoundExactAnd(terms)
                            : new BoundExactBooleanQuery.BoundExactOr(terms);
                    final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(snapshot, query, 7,
                            filter ? ScoringOptions.booleanFilter() : ScoringOptions.tfIdf(), null);
                    assertEquals(and ? 1 : 3, result.totalHits());
                    for (final ExactBooleanExecutionHit hit : result.hits()) {
                        assertEquals(Double.doubleToRawLongBits(filter ? 0.0 : reference[hit.localDocId()]),
                                Double.doubleToRawLongBits(hit.score()));
                    }
                    final TestPostingList alpha = data.list(HASH.hashValue("alpha"));
                    System.out.println("k=" + count + " and=" + and + " filter=" + filter + " opens=" + alpha.opens
                            + " postings=" + alpha.visited);
                    assertEquals(1, alpha.opens);
                    assertEquals(2, alpha.visited);
                    alpha.opens = 0;
                    alpha.visited = 0;
                    terms.remove(count / 2);
                    final BoundExactBooleanQuery pure = and ? new BoundExactBooleanQuery.BoundExactAnd(terms)
                            : new BoundExactBooleanQuery.BoundExactOr(terms);
                    final ExactBooleanExecutionResult pureResult = new ExactBooleanExecutor().execute(snapshot, pure, 7,
                            filter ? ScoringOptions.booleanFilter() : ScoringOptions.tfIdf(), null);
                    assertEquals(2, pureResult.totalHits());
                    assertEquals(1, alpha.opens);
                    assertEquals(2, alpha.visited);
                }
            }
        }
        final TestPostingData data = new TestPostingData(false);
        data.put("alpha", new int[] {0}, new int[] {1});
        data.put("beta", new int[] {1}, new int[] {1});
        final BoundExactBooleanQuery a = boundTerm("alpha", 0);
        final BoundExactBooleanQuery b = boundTerm("beta", 1);
        final BoundExactBooleanQuery scoped = new BoundExactBooleanQuery.BoundExactOr(List.of(a,
                new BoundExactBooleanQuery.BoundExactAnd(List.of(a, new BoundExactBooleanQuery.BoundExactNot(b))),
                new BoundExactBooleanQuery.BoundExactTerm(FIELD_ID + 1, 0, HASH.hashValue("alpha"), 2)));
        final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(
                new MultiBarrelSnapshot(new SingleBarrel(data, 7L, 1L, 7)), scoped, 1, ScoringOptions.tfIdf(), null);
        assertEquals(1, result.totalHits());
        assertEquals(3, data.list(HASH.hashValue("alpha")).opens);
        assertEquals(1, data.list(HASH.hashValue("beta")).opens);
    }

    @Test
    void perfP28AdaptsToOverlappingDisjunction() {
        for (final int width : new int[] {8, 32, 128}) {
            for (final int overlap : new int[] {0, 50, 100}) {
                final int postings = 128;
                final int common = postings * overlap / 100;
                final int expectedHits = common + (postings - common) * width;
                final int maxDoc = expectedHits + 1;
                final TestPostingData data = new TestPostingData(false);
                final double[] reference = new double[expectedHits];
                final java.util.ArrayList<BoundExactBooleanQuery> terms = new java.util.ArrayList<>();
                for (int term = 0; term < width; term++) {
                    final int[] ids = new int[postings];
                    final int[] frequencies = new int[postings];
                    for (int j = 0; j < postings; j++) {
                        ids[j] = j < common ? j : common + (j - common) * width + term;
                        frequencies[j] = 1 + (term + j) % 4;
                        reference[ids[j]] += (1 + Math.log(frequencies[j])) * Math.log((double) maxDoc / postings);
                    }
                    data.putHash(100L + term, ids, frequencies);
                    terms.add(new BoundExactBooleanQuery.BoundExactTerm(FIELD_ID, 0, 100L + term, term));
                }
                final ExecutionSnapshot snapshot = new MultiBarrelSnapshot(new SingleBarrel(data, 7L, 1L, maxDoc));
                assertEquals(1, snapshot.barrelCount());
                final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(snapshot,
                        new BoundExactBooleanQuery.BoundExactOr(terms), maxDoc, ScoringOptions.tfIdf(), null);
                assertEquals(expectedHits, result.totalHits());
                assertEquals(expectedHits, result.hits().size());
                final boolean[] seen = new boolean[expectedHits];
                for (final ExactBooleanExecutionHit hit : result.hits()) {
                    assertEquals(7, hit.barrelId());
                    assertEquals(false, seen[hit.localDocId()]);
                    seen[hit.localDocId()] = true;
                    assertEquals(Double.doubleToRawLongBits(reference[hit.localDocId()]),
                            Double.doubleToRawLongBits(hit.score()));
                }
            }
        }
    }

    @Test
    void reviewF0004HeapUnionScoresEveryContributingBranchInOriginalOrder() {
        for (final int width : new int[] {2, 8, 32, 128}) {
            for (final boolean overlap : new boolean[] {false, true}) {
                final TestPostingData data = new TestPostingData(false);
                final java.util.ArrayList<BoundExactBooleanQuery> terms = new java.util.ArrayList<>();
                final int maxDoc = width * 2 + 1;
                final double[] reference = new double[maxDoc];
                for (int i = 0; i < width; i++) {
                    final int first = overlap ? 0 : i;
                    final int second = width + i;
                    data.putHash(100L + i, new int[] {first, second}, new int[] {1 + i % 3, 2});
                    terms.add(new BoundExactBooleanQuery.BoundExactTerm(FIELD_ID, 0, 100L + i, i));
                    reference[first] += (1 + Math.log(1 + i % 3)) * Math.log(maxDoc / 2.0);
                    reference[second] += (1 + Math.log(2)) * Math.log(maxDoc / 2.0);
                }
                final ExecutionSnapshot snapshot = new MultiBarrelSnapshot(new SingleBarrel(data, 7L, 1L, maxDoc));
                final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(snapshot,
                        new BoundExactBooleanQuery.BoundExactOr(terms), maxDoc, ScoringOptions.tfIdf(), null);
                assertEquals(overlap ? width + 1 : 2 * width, result.totalHits());
                for (final ExactBooleanExecutionHit hit : result.hits()) {
                    assertEquals(reference[hit.localDocId()], hit.score());
                }
            }
        }
    }

    @Test
    void reviewF0003CompositeFilterPropagatesDisjointBoundBackToLead() {
        final TestPostingData data = new TestPostingData(false);
        final int[] lead = new int[1000];
        final int[] far = new int[1001];
        final int[] unit = new int[far.length];
        java.util.Arrays.setAll(lead, i -> i);
        java.util.Arrays.setAll(far, i -> 10000 + i);
        java.util.Arrays.fill(unit, 1);
        data.put("alpha", lead, java.util.Arrays.copyOf(unit, lead.length));
        data.put("beta", far, unit);
        data.put("gamma", far, unit);
        final BoundExactBooleanQuery beta = boundTerm("beta", 1);
        final BoundExactBooleanQuery union = new BoundExactBooleanQuery.BoundExactOr(List.of(beta,
                new BoundExactBooleanQuery.BoundExactOr(List.of(beta, boundTerm("gamma", 2)))));
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactAnd(
                List.of(boundTerm("alpha", 0), union));
        final ExecutionSnapshot snapshot = new MultiBarrelSnapshot(new SingleBarrel(data, 3, 2, 11001));
        assertEquals(0L, new ExactBooleanExecutor().execute(snapshot, query, 10, ScoringOptions.tfIdf(), null).totalHits());
        assertEquals(0, data.list(HASH.hashValue("alpha")).nextCalls);
    }

    @Test
    void reviewF0029CapsCardinalityAndSeparatesWorkFromDocumentCount() {
        final TestPostingData data = new TestPostingData(false);
        for (final String term : List.of("alpha", "beta")) {
            final int size = term.equals("alpha") ? 80 : 70;
            final int[] ids = new int[size];
            final int[] frequencies = new int[size];
            for (int index = 0; index < size; index++) {
                ids[index] = index;
                frequencies[index] = 1;
            }
            data.put(term, ids, frequencies);
        }
        final SingleBarrel barrel = new SingleBarrel(data, 7L, 1L, 100);
        final BoundExactBooleanQuery.TermBindingContext bindings = new BoundExactBooleanQuery.TermBindingContext(barrel, 2);
        final List<BoundExactBooleanQuery> terms = List.of(boundTerm("alpha", 0), boundTerm("beta", 1));
        final BoundExactBooleanQuery or = new BoundExactBooleanQuery.BoundExactOr(terms);
        final BoundExactBooleanQuery and = new BoundExactBooleanQuery.BoundExactAnd(terms);
        assertEquals(100L, or.cardinality(bindings, 0));
        assertEquals(70L, and.cardinality(bindings, 0));
        assertEquals(2L, or.workPerCandidate());
        assertEquals(100L, BoundExactBooleanQuery.cappedSum(80, Long.MAX_VALUE, 100));
        assertEquals(80L, new ExactBooleanExecutor().execute(new MultiBarrelSnapshot(barrel), or, 100).totalHits());
        assertEquals(70L, new ExactBooleanExecutor().execute(new MultiBarrelSnapshot(barrel), and, 100).totalHits());
    }

    @Test
    void distinctExactConjunctionMatchesGenericScoringAndSkipsDisjointAnchor() {
        final TestPostingData data = new TestPostingData(false);
        data.put("alpha", new int[] {0, 1, 2, 3}, new int[] {1, 2, 1, 2});
        data.put("beta", new int[] {4, 5, 6, 7}, new int[] {2, 1, 2, 1});
        data.put("gamma", new int[] {0, 3, 6}, new int[] {1, 1, 1});
        final ExecutionSnapshot snapshot = new MultiBarrelSnapshot(new SingleBarrel(data, 7L, 1L, 8));
        final BoundExactBooleanQuery.BoundExactTerm alpha = boundTerm("alpha", 0);
        final BoundExactBooleanQuery.BoundExactTerm beta = boundTerm("beta", 1);
        final BoundExactBooleanQuery.BoundExactTerm gamma = boundTerm("gamma", 2);
        final ExactBooleanExecutor executor = new ExactBooleanExecutor();

        final BoundExactBooleanQuery.BoundExactAnd disjoint =
                new BoundExactBooleanQuery.BoundExactAnd(List.of(alpha, beta));
        assertEquals(executeGenericAnd(executor, snapshot, alpha, beta), executor.execute(snapshot, disjoint, 10));
        data.list(HASH.hashValue("alpha")).nextCalls = 0;
        assertEquals(0L, executor.execute(snapshot, disjoint, 10).totalHits());
        assertEquals(0, data.list(HASH.hashValue("alpha")).nextCalls);

        final BoundExactBooleanQuery.BoundExactAnd threeTerms =
                new BoundExactBooleanQuery.BoundExactAnd(List.of(alpha, beta, gamma));
        assertEquals(
                executeGenericAnd(executor, snapshot, alpha, beta, gamma),
                executor.execute(snapshot, threeTerms, 10));

        final TestPostingData overlapping = new TestPostingData(false);
        overlapping.put("alpha", new int[] {0, 1, 2, 3}, new int[] {1, 2, 1, 2});
        overlapping.put("beta", new int[] {1, 2, 3}, new int[] {1, 2, 3});
        overlapping.put("gamma", new int[] {2, 3}, new int[] {2, 1});
        final ExecutionSnapshot overlapSnapshot = new MultiBarrelSnapshot(
                new SingleBarrel(overlapping, 7L, 1L, 5, 2),
                new SingleBarrel(data, 8L, 1L, 8));
        assertEquals(
                executeGenericAnd(executor, overlapSnapshot, alpha, beta, gamma),
                executor.execute(overlapSnapshot, threeTerms, 10));
        final BoundExactBooleanQuery.BoundExactAnd genericThreeTerms =
                new BoundExactBooleanQuery.BoundExactAnd(List.of(threeTerms));
        assertEquals(
                executor.execute(overlapSnapshot, genericThreeTerms, 10, ScoringOptions.tfIdf(), null),
                executor.execute(overlapSnapshot, threeTerms, 10, ScoringOptions.tfIdf(), null));

        final BoundExactBooleanQuery.BoundExactAnd duplicate =
                new BoundExactBooleanQuery.BoundExactAnd(List.of(alpha, alpha));
        assertEquals(
                executeGenericAnd(executor, overlapSnapshot, alpha, alpha),
                executor.execute(overlapSnapshot, duplicate, 10));

        final BoundExactBooleanQuery.BoundExactTerm absent = boundTerm("absent", 3);
        final BoundExactBooleanQuery.BoundExactAnd missing =
                new BoundExactBooleanQuery.BoundExactAnd(List.of(alpha, absent));
        assertEquals(
                executeGenericAnd(executor, overlapSnapshot, alpha, absent),
                executor.execute(overlapSnapshot, missing, 10));
    }

    @Test
    void distinctExactConjunctionPreservesFailClosedFieldLengthStatus() {
        final TestPostingData data = new TestPostingData(true);
        data.put("alpha", new int[] {0, 1}, new int[] {1, 1});
        data.put("beta", new int[] {0, 1}, new int[] {1, 1});
        final ExecutionSnapshot snapshot = new SingleBarrelSnapshot(data);
        final BoundExactBooleanQuery.BoundExactTerm alpha = boundTerm("alpha", 0);
        final BoundExactBooleanQuery.BoundExactTerm beta = boundTerm("beta", 1);
        final ExactBooleanExecutor executor = new ExactBooleanExecutor();

        assertEquals(
                executeGenericAnd(executor, snapshot, alpha, beta),
                executor.execute(snapshot, new BoundExactBooleanQuery.BoundExactAnd(List.of(alpha, beta)), 10));
    }

    private static BoundExactBooleanQuery.BoundExactTerm boundTerm(final String term, final int sourceOrder) {
        return new BoundExactBooleanQuery.BoundExactTerm(FIELD_ID, 0L, HASH.hashValue(term), sourceOrder);
    }

    private static ExactBooleanExecutionResult executeGenericAnd(
            final ExactBooleanExecutor executor,
            final ExecutionSnapshot snapshot,
            final BoundExactBooleanQuery... terms) {
        final BoundExactBooleanQuery.BoundExactAnd nested =
                new BoundExactBooleanQuery.BoundExactAnd(List.of(terms));
        return executor.execute(snapshot, new BoundExactBooleanQuery.BoundExactAnd(List.of(nested)), 10);
    }

    @Test
    void exactBindingHashesCanonicalBytesWithTargetAnalyzerIdentity() {
        final AnalyzerProfileDescriptor targetAnalyzer = ANALYZER;
        final AnalyzerProfileDescriptor differentAnalyzer = sameNamedDifferentAnalyzer();
        final AnalyzerSensitiveHashFunction hash = new AnalyzerSensitiveHashFunction(differentAnalyzer.analyzerId());
        final TestPostingData postingData = new TestPostingData(false);
        postingData.putHash(
                hash.hashValue(targetAnalyzer.analyzerId(), "alpha"),
                new int[] {0},
                new int[] {1});
        assertTrue(AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.accepts(
                targetAnalyzer,
                targetAnalyzer));

        final QueryStringExactExecutionResult result = new QueryStringExactExecutor().execute(
                new SingleBarrelSnapshot(postingData),
                new QueryStringExactExecutionRequest(
                        "alpha",
                        10,
                        options(false),
                        SCHEMA,
                        hash,
                        new TestNormalizer(ExactTermNormalizationStatus.SUCCESS)));

        assertNotEquals(targetAnalyzer.analyzerId(), differentAnalyzer.analyzerId());
        assertTrue(result.isSuccess());
        assertEquals(1L, result.executionResult().totalHits());
        assertEquals(targetAnalyzer.analyzerId(), hash.lastAnalyzerId());
        assertFalse(hash.usedForbiddenAnalyzerId());
    }

    @Test
    void exactBindingFailsClosedForIncompatibleQueryAnalyzerBeforePostingLookup() {
        final AnalyzerProfileDescriptor differentAnalyzer = sameNamedDifferentAnalyzer();
        final AnalyzerSensitiveHashFunction hash = new AnalyzerSensitiveHashFunction(differentAnalyzer.analyzerId());

        final QueryStringExactExecutionResult result = new QueryStringExactExecutor().execute(
                new NoLookupSnapshot(),
                new QueryStringExactExecutionRequest(
                        "alpha",
                        10,
                        options(false),
                        SCHEMA,
                        hash,
                        new TestNormalizer(ExactTermNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE)));

        assertFalse(result.isSuccess());
        assertDiagnostic(result, SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE);
        assertEquals(0, hash.callCount());
    }

    @Test
    void equalAnalyzerNamesAreInsufficientForQueryBindingCompatibility() {
        final AnalyzerProfileDescriptor sameNamedDifferentAnalyzer = sameNamedDifferentAnalyzer();
        final AnalyzerSensitiveHashFunction hash =
                new AnalyzerSensitiveHashFunction(sameNamedDifferentAnalyzer.analyzerId());
        assertFalse(AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.accepts(
                ANALYZER,
                sameNamedDifferentAnalyzer));

        final QueryStringExactExecutionResult result = new QueryStringExactExecutor().execute(
                new NoLookupSnapshot(),
                new QueryStringExactExecutionRequest(
                        "alpha",
                        10,
                        options(false),
                        SCHEMA,
                        hash,
                        new TestNormalizer(ExactTermNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE)));

        assertEquals(ANALYZER.name(), sameNamedDifferentAnalyzer.name());
        assertNotEquals(ANALYZER.analyzerId(), sameNamedDifferentAnalyzer.analyzerId());
        assertFalse(result.isSuccess());
        assertDiagnostic(result, SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE);
        assertEquals(0, hash.callCount());
    }

    @Test
    void prefixBindingExpandsCanonicalBytesInTargetAnalyzerTermSpace() {
        final AnalyzerProfileDescriptor differentAnalyzer = sameNamedDifferentAnalyzer();
        final AnalyzerSensitiveHashFunction hash = new AnalyzerSensitiveHashFunction(differentAnalyzer.analyzerId());
        final TestPostingData postingData = new TestPostingData(false);
        postingData.putHash(
                hash.hashValue(ANALYZER.analyzerId(), "alpha"),
                new int[] {0},
                new int[] {1});
        final AnalyzerSensitivePrefixSnapshot snapshot = new AnalyzerSensitivePrefixSnapshot(
                postingData,
                hash,
                ANALYZER.analyzerId());

        final QueryStringExactExecutionResult result = new QueryStringExactExecutor().execute(
                new QueryStringExecutionContext(
                        snapshot,
                        new TestPrefixNormalizer(PrefixNormalizationStatus.SUCCESS)),
                new QueryStringExactExecutionRequest(
                        "al*",
                        10,
                        options(false),
                        PREFIX_SCHEMA,
                        HASH,
                        new TestNormalizer(ExactTermNormalizationStatus.SUCCESS)));

        assertTrue(result.isSuccess());
        assertEquals(1L, result.executionResult().totalHits());
        assertEquals(ANALYZER.analyzerId(), snapshot.requestAnalyzerId());
        assertFalse(snapshot.usedForbiddenAnalyzerId());
    }

    @Test
    void phraseAndProximityBindingHashRetainedTermsWithTargetAnalyzerIdentity() {
        final AnalyzerProfileDescriptor differentAnalyzer = sameNamedDifferentAnalyzer();
        final AnalyzerSensitiveHashFunction hash = new AnalyzerSensitiveHashFunction(differentAnalyzer.analyzerId());
        final QueryStringExactExecutor executor = new QueryStringExactExecutor();
        final PrefixCapableSnapshot snapshot = new PrefixCapableSnapshot(POSTING_DATA);
        final QueryStringExecutionContext context = new QueryStringExecutionContext(
                snapshot,
                new TestPrefixNormalizer(PrefixNormalizationStatus.SUCCESS),
                new TestPhraseProximityNormalizer());

        final QueryStringBindingResult phrase = executor.bindForPlanning(
                context,
                new QueryStringExactExecutionRequest(
                        "\"alpha beta\"",
                        10,
                        options(false),
                        POSITIONAL_SCHEMA,
                        hash,
                        new TestNormalizer(ExactTermNormalizationStatus.SUCCESS)));
        final QueryStringBindingResult proximity = executor.bindForPlanning(
                context,
                new QueryStringExactExecutionRequest(
                        "[alpha 0 beta]",
                        10,
                        options(false),
                        POSITIONAL_SCHEMA,
                        hash,
                        new TestNormalizer(ExactTermNormalizationStatus.SUCCESS)));

        assertEquals(QueryStringExecutionStatus.SUCCESS, phrase.status());
        assertEquals(QueryStringExecutionStatus.SUCCESS, proximity.status());
        assertEquals(4, hash.callCount());
        assertEquals(ANALYZER.analyzerId(), hash.lastAnalyzerId());
        assertFalse(hash.usedForbiddenAnalyzerId());
    }

    @Test
    void phraseProximityBindingFailsClosedForMismatchedQueryAnalyzerIdentity() {
        final QueryStringExactExecutionResult phrase = executeWithPhraseContext(
                "\"alpha beta\"",
                POSITIONAL_SCHEMA,
                new WrongAnalyzerPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);
        final QueryStringExactExecutionResult proximity = executeWithPhraseContext(
                "[alpha 0 beta]",
                POSITIONAL_SCHEMA,
                new WrongAnalyzerPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);

        assertFalse(phrase.isSuccess());
        assertFalse(proximity.isSuccess());
        assertDiagnostic(phrase, SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE);
        assertDiagnostic(proximity, SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE);
    }

    @Test
    void executesSupportedSingleExactShapes() {
        assertTotalHits("alpha", 2L);
        assertTotalHits("body:alpha", 2L);
        assertTotalHits("+alpha", 2L);
        assertTotalHits("(alpha)", 2L);
        assertTotalHits("body:(alpha)", 2L);
        assertTotalHits("OR", 1L);
    }

    @Test
    void executesExactBooleanAndOrAndNotShapes() {
        assertDocOrder("alpha beta", "doc-0");
        assertDocOrder("alpha && beta", "doc-0");
        assertDocOrder("alpha || beta", "doc-0", "doc-1", "doc-2");
        assertDocOrder("alpha -beta", "doc-1");
        assertDocOrder("alpha !beta", "doc-1");
        assertDocOrder("alpha && !beta", "doc-1");
        assertDocOrder("(alpha || beta) gamma", "doc-0");
        assertDocOrder("(alpha || beta) -gamma", "doc-1", "doc-2");
        assertDocOrder("(alpha -beta) || gamma", "doc-0", "doc-1", "doc-3");
        assertDocOrder("gamma && !(alpha || beta)", "doc-3");
    }

    @Test
    void executesFieldScopedBooleanGroups() {
        assertDocOrder("body:alpha beta", "doc-0");
        assertDocOrder("body:(alpha beta)", "doc-0");
        assertDocOrder("body:(alpha || beta)", "doc-0", "doc-1", "doc-2");
    }

    @Test
    void rejectsUnsupportedAndAnchorInvalidShapes() {
        assertFailureCode("alpha*", SearchQueryDiagnosticCode.PREFIX_UNSUPPORTED_UNTIL_G7F);
        assertFailureCode("\"alpha\"", SearchQueryDiagnosticCode.PHRASE_UNSUPPORTED_UNTIL_G8);
        assertFailureCode("[alpha 3 beta]", SearchQueryDiagnosticCode.PROXIMITY_UNSUPPORTED_UNTIL_G8);
        assertFailureCode("-alpha", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
        assertFailureCode("!alpha", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
        assertFailureCode("alpha !!beta", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
        assertFailureCode("alpha || !beta", SearchQueryDiagnosticCode.OR_BRANCH_WITHOUT_POSITIVE_ANCHOR);
        assertFailureCode("!(alpha || beta)", SearchQueryDiagnosticCode.COMPLEMENT_ROOT_UNSUPPORTED);
    }

    @Test
    void executesPrefixBooleanShapesThroughExplicitContext() {
        assertPrefixDocOrder("al*", "doc-0", "doc-1", "doc-4");
        assertPrefixDocOrder("body:al*", "doc-0", "doc-1", "doc-4");
        assertPrefixDocOrder("+al*", "doc-0", "doc-1", "doc-4");
        assertPrefixDocOrder("al* beta", "doc-0");
        assertPrefixDocOrder("alpha && be*", "doc-0");
        assertPrefixDocOrder("al* || beta", "doc-2", "doc-0", "doc-1", "doc-4");
        assertPrefixDocOrder("alpha -be*", "doc-1");
        assertPrefixDocOrder("alpha && !be*", "doc-1");
        assertPrefixDocOrder("(al* || beta) gamma", "doc-0");
        assertPrefixDocOrder("(alpha -be*) || gamma", "doc-0", "doc-1", "doc-3");
        assertPrefixDocOrder("gamma && !(al* || beta)", "doc-3");
        assertPrefixDocOrder("body:(al* beta)", "doc-0");
        assertPrefixDocOrder("body:(al* || beta)", "doc-2", "doc-0", "doc-1", "doc-4");
    }

    @Test
    void enforcesPrefixAnchorAndCapabilityFailures() {
        assertPrefixFailure("!al*", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
        assertPrefixFailure("-al*", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
        assertPrefixFailure("alpha || !be*", SearchQueryDiagnosticCode.OR_BRANCH_WITHOUT_POSITIVE_ANCHOR);
        assertPrefixFailure("!(al* || beta)", SearchQueryDiagnosticCode.COMPLEMENT_ROOT_UNSUPPORTED);
        assertPrefixFailureWithSchema(
                "al*",
                SCHEMA,
                PrefixNormalizationStatus.SUCCESS,
                SearchQueryDiagnosticCode.FIELD_CAPABILITY_MISMATCH);
    }

    @Test
    void enforcesPrefixNormalizationFailures() {
        assertPrefixFailureWithSchema(
                "al*",
                PREFIX_SCHEMA,
                PrefixNormalizationStatus.ZERO_TERMS,
                SearchQueryDiagnosticCode.ZERO_NORMALIZED_TERMS);
        assertPrefixFailureWithSchema(
                "al*",
                PREFIX_SCHEMA,
                PrefixNormalizationStatus.MULTIPLE_TERMS,
                SearchQueryDiagnosticCode.MULTIPLE_NORMALIZED_TERMS);
        assertPrefixFailureWithSchema(
                "al*",
                PREFIX_SCHEMA,
                PrefixNormalizationStatus.UNSUPPORTED_PREFIX_NORMALIZATION,
                SearchQueryDiagnosticCode.MULTIPLE_NORMALIZED_TERMS);
    }

    @Test
    void propagatesPrefixExpansionDiagnosticsAndSafety() {
        final PrefixCapableSnapshot failureSnapshot = new PrefixCapableSnapshot(
                POSTING_DATA,
                PrefixExpansionMode.FAILURE);
        final QueryStringExactExecutionResult failure = executeWithPrefixContext(
                "al*",
                PREFIX_SCHEMA,
                PrefixNormalizationStatus.SUCCESS,
                false,
                10,
                options(false),
                failureSnapshot);

        assertFalse(failure.isSuccess());
        assertDiagnostic(failure, SearchQueryDiagnosticCode.EXECUTION_FAILURE);
        assertEquals(1, failure.diagnostics().prefixExpansions().size());

        final PrefixCapableSnapshot degradedSnapshot = new PrefixCapableSnapshot(
                POSTING_DATA,
                PrefixExpansionMode.DEGRADED_SUCCESS);
        final QueryStringExactExecutionResult degradedNegative = executeWithPrefixContext(
                "alpha -be*",
                PREFIX_SCHEMA,
                PrefixNormalizationStatus.SUCCESS,
                false,
                10,
                options(false),
                degradedSnapshot);

        assertFalse(degradedNegative.isSuccess());
        assertEquals(QueryStringExecutionStatus.NEGATIVE_PREFIX_DEGRADED_UNSUPPORTED, degradedNegative.status());
        assertDiagnostic(degradedNegative, SearchQueryDiagnosticCode.NEGATIVE_PREFIX_DEGRADED_UNSUPPORTED);
        assertEquals(1, degradedNegative.diagnostics().prefixExpansions().size());

        final PrefixCapableSnapshot mismatchedFieldSnapshot = new PrefixCapableSnapshot(
                POSTING_DATA,
                PrefixExpansionMode.MISMATCHED_FIELD);
        final QueryStringExactExecutionResult mismatchedField = executeWithPrefixContext(
                "al*",
                PREFIX_SCHEMA,
                PrefixNormalizationStatus.SUCCESS,
                false,
                10,
                options(false),
                mismatchedFieldSnapshot);
        assertFalse(mismatchedField.isSuccess());
        assertDiagnostic(mismatchedField, SearchQueryDiagnosticCode.EXECUTION_FAILURE);

        final PrefixCapableSnapshot mismatchedBarrelsSnapshot = new PrefixCapableSnapshot(
                POSTING_DATA,
                PrefixExpansionMode.MISMATCHED_BARREL_COUNT);
        final QueryStringExactExecutionResult mismatchedBarrels = executeWithPrefixContext(
                "al*",
                PREFIX_SCHEMA,
                PrefixNormalizationStatus.SUCCESS,
                false,
                10,
                options(false),
                mismatchedBarrelsSnapshot);
        assertFalse(mismatchedBarrels.isSuccess());
        assertDiagnostic(mismatchedBarrels, SearchQueryDiagnosticCode.EXECUTION_FAILURE);

        final QueryStringExactExecutionResult analyzerResultMismatch = executeWithPrefixContext(
                "al*",
                PREFIX_SCHEMA,
                PrefixNormalizationStatus.SUCCESS,
                false,
                10,
                options(false),
                new PrefixCapableSnapshot(POSTING_DATA),
                new WrongAnalyzerPrefixNormalizer());
        assertFalse(analyzerResultMismatch.isSuccess());
        assertDiagnostic(analyzerResultMismatch, SearchQueryDiagnosticCode.ANALYZER_COMPATIBILITY_FAILURE);
    }

    @Test
    void prefixScoringAndTopNAreDeterministic() {
        final QueryStringExactExecutionResult result = executeWithPrefixContext(
                "al* || beta",
                PREFIX_SCHEMA,
                PrefixNormalizationStatus.SUCCESS,
                false,
                2,
                options(false),
                new PrefixCapableSnapshot(POSTING_DATA));

        assertEquals(QueryStringExecutionStatus.SUCCESS, result.status());
        assertEquals(4L, result.executionResult().totalHits());
        assertEquals(2, result.executionResult().hits().size());
        assertEquals(2, result.executionResult().hits().get(0).localDocId());
        assertTrue(result.executionResult().hits().get(0).score() > result.executionResult().hits().get(1).score());
    }

    @Test
    void exactOnlyOverloadDoesNotDiscoverImplicitPrefixPort() {
        final QueryStringExactExecutor executor = new QueryStringExactExecutor();
        final PrefixCapableSnapshot snapshot = new PrefixCapableSnapshot(POSTING_DATA);

        final QueryStringExactExecutionResult result = executor.execute(
                (ExecutionSnapshot) snapshot,
                new QueryStringExactExecutionRequest(
                        "alpha*",
                        10,
                        options(false),
                        PREFIX_SCHEMA,
                        HASH,
                        new TestNormalizer(ExactTermNormalizationStatus.SUCCESS)));

        assertFalse(result.isSuccess());
        assertDiagnostic(result, SearchQueryDiagnosticCode.PREFIX_UNSUPPORTED_UNTIL_G7F);
        assertEquals(0, snapshot.expandCallCount);
    }

    @Test
    void explicitContextExecutesPrefixInG7f() {
        final QueryStringExactExecutor executor = new QueryStringExactExecutor();
        final PrefixCapableSnapshot snapshot = new PrefixCapableSnapshot(POSTING_DATA);
        final QueryStringExecutionContext context = new QueryStringExecutionContext(
                snapshot,
                new TestPrefixNormalizer(PrefixNormalizationStatus.SUCCESS));

        final QueryStringExactExecutionResult result = executor.execute(
                context,
                new QueryStringExactExecutionRequest(
                        "alpha*",
                        10,
                        options(false),
                        PREFIX_SCHEMA,
                        HASH,
                        new TestNormalizer(ExactTermNormalizationStatus.SUCCESS)));

        assertTrue(result.isSuccess());
        assertEquals(1, snapshot.expandCallCount);
        assertEquals(2L, result.executionResult().totalHits());
    }

    @Test
    void bindsSingleTokenPhraseAsExactLiteralThroughExplicitG8cContext() {
        final QueryStringExactExecutionResult result = executeWithPhraseContext(
                "\"alpha\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.MULTIPLE_TERMS);

        assertTrue(result.isSuccess());
        assertEquals(2L, result.executionResult().totalHits());
        assertDiagnostic(result, SearchQueryDiagnosticCode.SINGLE_TOKEN_PHRASE_EXACT_LITERAL);
    }

    @Test
    void phraseBindingReducesAnalyzedSingleTermToExactFallback() {
        final QueryStringExactExecutionResult result = executeWithPhraseContext(
                "\"alpha the\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);

        assertTrue(result.isSuccess());
        assertEquals(2L, result.executionResult().totalHits());
    }

    @Test
    void phraseBindingFailsClosedForNoTermsAndDeferredPositionalExecution() {
        final QueryStringExactExecutionResult noTerms = executeWithPhraseContext(
                "\"stop words\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);
        assertFalse(noTerms.isSuccess());
        assertDiagnostic(noTerms, SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NO_EXECUTABLE_TERMS);

        final QueryStringExactExecutionResult boundPhrase = executeWithPhraseContext(
                "\"alpha beta\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);
        assertFalse(boundPhrase.isSuccess());
        assertDiagnostic(boundPhrase, SearchQueryDiagnosticCode.PHRASE_PROXIMITY_EXECUTION_UNAVAILABLE);
    }

    @Test
    void phraseExecutionRequiresExplicitPositionalContextWithoutInstanceofDiscovery() {
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence("alpha", 0, 0),
                evidence("beta", 0, 1));
        final PrefixCapableSnapshot snapshot = new PrefixCapableSnapshot(POSTING_DATA, access);

        final QueryStringExactExecutionResult result = executeWithPhraseContext(
                "\"alpha beta\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS,
                snapshot,
                false,
                options(false));

        assertFalse(result.isSuccess());
        assertDiagnostic(result, SearchQueryDiagnosticCode.PHRASE_PROXIMITY_EXECUTION_UNAVAILABLE);
        assertEquals(0, snapshot.openPositionAccessCount);
        assertEquals(0, access.openCursorCount);
    }

    @Test
    void positionalContextRejectsSameCountMismatchedSnapshotIdentity() {
        final PrefixCapableSnapshot postingSnapshot = new PrefixCapableSnapshot(POSTING_DATA);
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence("alpha", 0, 0),
                evidence("beta", 0, 1));
        final PrefixCapableSnapshot positionSnapshot = new PrefixCapableSnapshot(
                POSTING_DATA,
                8L,
                1L,
                5,
                access);

        assertThrows(IllegalArgumentException.class, () -> new QueryStringExecutionContext(
                postingSnapshot,
                new TestPrefixNormalizer(PrefixNormalizationStatus.SUCCESS),
                new TestPhraseProximityNormalizer(),
                positionSnapshot));
        assertEquals(0, positionSnapshot.openPositionAccessCount);
        assertEquals(0, access.openCursorCount);
    }

    @Test
    void positionalContextRejectsReorderedSnapshotBarrels() {
        final MultiBarrelSnapshot postingSnapshot = new MultiBarrelSnapshot(
                new SingleBarrel(POSTING_DATA, 7L, 1L, 5),
                new SingleBarrel(POSTING_DATA, 8L, 1L, 5));
        final MultiBarrelSnapshot positionSnapshot = new MultiBarrelSnapshot(
                new SingleBarrel(POSTING_DATA, 8L, 1L, 5),
                new SingleBarrel(POSTING_DATA, 7L, 1L, 5));

        assertThrows(IllegalArgumentException.class, () -> new QueryStringExecutionContext(
                postingSnapshot,
                new TestPrefixNormalizer(PrefixNormalizationStatus.SUCCESS),
                new TestPhraseProximityNormalizer(),
                positionSnapshot));
    }

    @Test
    void phraseExecutionUsesExplicitPositionalContextAndEstimatedDfScoring() {
        final TestPostingData postingData = new TestPostingData(false);
        postingData.put("alpha", new int[] {0, 1}, new int[] {3, 1});
        postingData.put("beta", new int[] {0, 1}, new int[] {2, 1});
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence("alpha", 0, 0),
                evidence("beta", 0, 1),
                evidence("alpha", 1, 0),
                evidence("beta", 1, 3));
        final PrefixCapableSnapshot snapshot = new PrefixCapableSnapshot(postingData, access);

        final QueryStringExactExecutionResult result = executeWithPhraseContext(
                "\"alpha beta\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS,
                snapshot,
                true,
                options(false));

        assertTrue(result.isSuccess());
        assertEquals(1L, result.executionResult().totalHits());
        assertEquals(0, result.executionResult().hits().getFirst().localDocId());
        assertEquals(Math.log(4.5D / 1.5D), result.executionResult().hits().getFirst().score(), 0.0001D);
        assertDiagnostic(result, SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED);
        assertEquals(1, snapshot.openPositionAccessCount);
        assertEquals(2, access.openCursorCount);
        assertEquals(4, access.resetCount);
    }

    @Test
    void phraseExecutionPreservesStopwordGapBetweenRetainedTerms() {
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence("alpha", 0, 0),
                evidence("beta", 0, 2));
        final PrefixCapableSnapshot snapshot = new PrefixCapableSnapshot(POSTING_DATA, access);

        final QueryStringExactExecutionResult result = executeWithPhraseContext(
                "\"alpha the beta\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS,
                snapshot,
                true,
                options(false));

        assertTrue(result.isSuccess());
        assertEquals(1L, result.executionResult().totalHits());
        assertEquals(0, result.executionResult().hits().getFirst().localDocId());
        assertEquals(Math.log(4.5D / 1.5D), result.executionResult().hits().getFirst().score(), 0.0001D);
        assertDiagnostic(result, SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED);
    }

    @Test
    void proximityExecutionUsesExplicitPositionalContext() {
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence("alpha", 0, 0),
                evidence("beta", 0, 1));
        final PrefixCapableSnapshot snapshot = new PrefixCapableSnapshot(POSTING_DATA, access);

        final QueryStringExactExecutionResult result = executeWithPhraseContext(
                "[alpha 0 beta]",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS,
                snapshot,
                true,
                options(false));

        assertTrue(result.isSuccess());
        assertEquals(1L, result.executionResult().totalHits());
        assertEquals(0, result.executionResult().hits().getFirst().localDocId());
        assertEquals(Math.log(4.5D / 1.5D), result.executionResult().hits().getFirst().score(), 0.0001D);
        assertDiagnostic(result, SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED);
    }

    @Test
    void proximityDistanceAboveExecutionLimitReportsOutOfRange() {
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence("alpha", 0, 0),
                evidence("beta", 0, 1));
        final PrefixCapableSnapshot snapshot = new PrefixCapableSnapshot(POSTING_DATA, access);

        final QueryStringExactExecutionResult result = executeWithPhraseContext(
                "[alpha 257 beta]",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS,
                snapshot,
                true,
                options(false));

        assertFalse(result.isSuccess());
        assertDiagnostic(result, SearchQueryDiagnosticCode.PROXIMITY_DISTANCE_OUT_OF_RANGE);
        assertEquals(0, snapshot.openPositionAccessCount);
    }

    @Test
    void phraseProximityPreservesAnchorPolicyForNegativeAndComplementRoots() {
        final QueryStringExactExecutionResult negativePhrase = executeWithPhraseContext(
                "-\"alpha beta\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);
        assertFalse(negativePhrase.isSuccess());
        assertDiagnostic(negativePhrase, SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);

        final QueryStringExactExecutionResult complementPhrase = executeWithPhraseContext(
                "!(\"alpha beta\")",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);
        assertFalse(complementPhrase.isSuccess());
        assertDiagnostic(complementPhrase, SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
    }

    @Test
    void phraseExecutionCombinesWithExactAndPrefixScoring() {
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence("beta", 0, 0),
                evidence("gamma", 0, 1),
                evidence("beta", 2, 0),
                evidence("gamma", 2, 3));
        final PrefixCapableSnapshot snapshot = new PrefixCapableSnapshot(POSTING_DATA, access);

        final QueryStringExactExecutionResult exactFilter = executeWithPhraseContext(
                "alpha \"beta gamma\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS,
                snapshot,
                true,
                options(false));
        assertTrue(exactFilter.isSuccess());
        assertEquals(1L, exactFilter.executionResult().totalHits());
        assertEquals(0, exactFilter.executionResult().hits().getFirst().localDocId());

        final QueryStringExactExecutionResult prefixFilter = executeWithPhraseContext(
                "al* \"beta gamma\"",
                POSITIONAL_PREFIX_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS,
                snapshot,
                true,
                options(false));
        assertTrue(prefixFilter.isSuccess());
        assertEquals(1L, prefixFilter.executionResult().totalHits());
        assertEquals(0, prefixFilter.executionResult().hits().getFirst().localDocId());
        assertDiagnostic(prefixFilter, SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED);
    }

    @Test
    void phraseExecutionPropagatesDecodedPositionLimitFailure() {
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence("alpha", 0, 0),
                evidence("beta", 0, 1));
        final PrefixCapableSnapshot snapshot = new PrefixCapableSnapshot(POSTING_DATA, access);
        final PhraseProximityOptions phraseOptions = new PhraseProximityOptions(
                16,
                64,
                16,
                1,
                64,
                256,
                64,
                2);

        final QueryStringExactExecutionResult result = executeWithPhraseContext(
                "\"alpha beta\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS,
                snapshot,
                true,
                options(false).withPhraseProximityOptions(phraseOptions));

        assertFalse(result.isSuccess());
        assertDiagnostic(result, SearchQueryDiagnosticCode.POSITION_LIMIT_EXCEEDED);
    }

    @Test
    void phraseBindingRetainsVerifierInputWithoutReparsing() {
        final QueryStringBindingResult result = bindWithPhraseContext("\"alpha beta\"");

        assertEquals(1, result.phraseProximityVerifierInputCount());
        assertEquals(0, result.exactFallbackCount());
        assertTrue(result.exactQuery() instanceof BoundExactBooleanQuery.BoundPhraseProximity);
        final BoundPhraseProximityClause.BoundPhrase phrase =
                (BoundPhraseProximityClause.BoundPhrase) result.phraseProximityVerifierInput(0);
        assertEquals(FIELD_ID, phrase.fieldId());
        assertEquals(0, phrase.clauseId());
        assertEquals(0, phrase.sourceOrder());
        assertEquals(2, phrase.retainedTermCount());
        assertEquals(HASH.hashValue("alpha"), phrase.termHashLow(0));
        assertEquals(HASH.hashValue("beta"), phrase.termHashLow(1));
    }

    @Test
    void phraseBindingRetainsRepeatedTermsAsSeparateComponents() {
        final QueryStringBindingResult result = bindWithPhraseContext("\"alpha beta alpha\"");

        assertEquals(1, result.phraseProximityVerifierInputCount());
        assertTrue(result.exactQuery() instanceof BoundExactBooleanQuery.BoundPhraseProximity);
        final BoundPhraseProximityClause.BoundPhrase phrase =
                (BoundPhraseProximityClause.BoundPhrase) result.phraseProximityVerifierInput(0);
        assertEquals(3, phrase.retainedTermCount());
        assertEquals(HASH.hashValue("alpha"), phrase.termHashLow(0));
        assertEquals(HASH.hashValue("beta"), phrase.termHashLow(1));
        assertEquals(HASH.hashValue("alpha"), phrase.termHashLow(2));
    }

    @Test
    void proximityBindingReducesAndDefersWithoutPositionReads() {
        final QueryStringExactExecutionResult adjacent = executeWithPhraseContext(
                "[alpha 0 beta]",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);
        assertFalse(adjacent.isSuccess());
        assertDiagnostic(adjacent, SearchQueryDiagnosticCode.PHRASE_PROXIMITY_EXECUTION_UNAVAILABLE);

        final QueryStringExactExecutionResult reduced = executeWithPhraseContext(
                "[the 3 gamma]",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);
        assertTrue(reduced.isSuccess());
        assertEquals(2L, reduced.executionResult().totalHits());
    }

    @Test
    void proximityBindingRetainsVerifierInputWithoutReparsing() {
        final QueryStringBindingResult result = bindWithPhraseContext("[alpha 0 beta]");

        assertEquals(1, result.phraseProximityVerifierInputCount());
        assertTrue(result.exactQuery() instanceof BoundExactBooleanQuery.BoundPhraseProximity);
        final BoundPhraseProximityClause.BoundOrderedProximity proximity =
                (BoundPhraseProximityClause.BoundOrderedProximity) result.phraseProximityVerifierInput(0);
        assertEquals(FIELD_ID, proximity.fieldId());
        assertEquals(0, proximity.clauseId());
        assertEquals(0, proximity.sourceOrder());
        assertEquals(2, proximity.retainedTermCount());
        assertEquals(0, proximity.distance());
        assertEquals(HASH.hashValue("alpha"), proximity.termHashLow(0));
        assertEquals(HASH.hashValue("beta"), proximity.termHashLow(1));
    }

    @Test
    void phraseProximityBudgetConsumesQueryWideDeltas() {
        final PhraseProximityOptions options = new PhraseProximityOptions(
                16,
                64,
                16,
                3,
                2,
                256,
                64,
                128);
        final PhraseProximityVerificationBudget candidateBudget = new PhraseProximityVerificationBudget(options);
        assertTrue(candidateBudget.tryConsumeVerifiedCandidate());
        assertTrue(candidateBudget.tryConsumeVerifiedCandidate());
        assertFalse(candidateBudget.tryConsumeVerifiedCandidate());
        assertEquals(2, candidateBudget.verifiedCandidates());
        assertEquals(
                PhraseProximityVerificationStatus.VERIFIED_CANDIDATE_LIMIT_EXCEEDED,
                candidateBudget.status());

        final PhraseProximityVerificationBudget decodedBudget = new PhraseProximityVerificationBudget(options);
        assertTrue(decodedBudget.tryConsumeDecodedPositionDelta(0, 2));
        assertTrue(decodedBudget.tryConsumeDecodedPositionDelta(2, 2));
        assertEquals(2, decodedBudget.decodedPositions());
        assertTrue(decodedBudget.tryConsumeDecodedPositionDelta(2, 3));
        assertEquals(3, decodedBudget.decodedPositions());
        assertFalse(decodedBudget.tryConsumeDecodedPositionDelta(3, 4));
        assertEquals(
                PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED,
                decodedBudget.status());
    }

    @Test
    void candidateMatchStateCanReusePreparedVerificationResult() {
        final PhraseProximityCandidateMatchState state = new PhraseProximityCandidateMatchState(2);
        state.prepareCandidate(1, 7);
        assertFalse(state.hasStatus(0));

        state.recordStatus(0, PhraseProximityVerificationStatus.MATCH);
        assertTrue(state.hasStatus(0));
        assertEquals(PhraseProximityVerificationStatus.MATCH, state.status(0));

        state.prepareCandidate(1, 7);
        assertEquals(PhraseProximityVerificationStatus.MATCH, state.status(0));

        state.prepareCandidate(2, 7);
        assertFalse(state.hasStatus(0));
        assertEquals(2, state.barrelOrdinal());
        assertEquals(7, state.localDocId());
    }

    @Test
    void phraseProximityBindingReportsCapabilityAndAnalyzerShapeFailures() {
        final QueryStringExactExecutionResult nonPositional = executeWithPhraseContext(
                "\"alpha beta\"",
                PREFIX_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);
        assertFalse(nonPositional.isSuccess());
        assertDiagnostic(nonPositional, SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NON_POSITIONAL_FIELD);

        final QueryStringExactExecutionResult wildcard = executeWithPhraseContext(
                "\"alpha*\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);
        assertFalse(wildcard.isSuccess());
        assertDiagnostic(wildcard, SearchQueryDiagnosticCode.PHRASE_PROXIMITY_WILDCARD_UNSUPPORTED);

        final QueryStringExactExecutionResult alternatives = executeWithPhraseContext(
                "\"multi alt\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);
        assertFalse(alternatives.isSuccess());
        assertDiagnostic(alternatives, SearchQueryDiagnosticCode.PHRASE_PROXIMITY_MULTIPLE_ALTERNATIVES);

        final QueryStringExactExecutionResult positionLength = executeWithPhraseContext(
                "\"wide token\"",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);
        assertFalse(positionLength.isSuccess());
        assertDiagnostic(positionLength, SearchQueryDiagnosticCode.PHRASE_PROXIMITY_POSITION_LENGTH_UNSUPPORTED);
    }

    @Test
    void proximityBindingRejectsInvalidRetainedTermCount() {
        final QueryStringExactExecutionResult result = executeWithPhraseContext(
                "[many 3 beta]",
                POSITIONAL_SCHEMA,
                new TestPhraseProximityNormalizer(),
                ExactTermNormalizationStatus.SUCCESS);

        assertFalse(result.isSuccess());
        assertDiagnostic(result, SearchQueryDiagnosticCode.PROXIMITY_TERM_COUNT_INVALID);
    }

    @Test
    void propagatesStrictAndRecoveringParserPolicy() {
        final QueryStringExactExecutionResult strict = execute(
                "*alpha",
                SCHEMA,
                ExactTermNormalizationStatus.SUCCESS,
                false,
                POSTING_DATA);
        assertEquals(QueryStringExecutionStatus.PARSE_FAILED, strict.status());
        assertDiagnostic(strict, SearchQueryDiagnosticCode.PARSER_FAILURE);
        assertDiagnostic(strict, SearchQueryDiagnosticCode.RECOVERED_EXECUTION_DISABLED);

        final QueryStringExactExecutionResult recovered = execute(
                "alpha ||",
                SCHEMA,
                ExactTermNormalizationStatus.SUCCESS,
                true,
                POSTING_DATA);
        assertEquals(QueryStringExecutionStatus.SUCCESS, recovered.status());
        assertDiagnostic(recovered, SearchQueryDiagnosticCode.PARSER_RECOVERED);
        assertEquals(2L, recovered.executionResult().totalHits());

        final QueryStringExactExecutionResult recoveredUnsupported = execute(
                "alpha*beta",
                SCHEMA,
                ExactTermNormalizationStatus.SUCCESS,
                true,
                POSTING_DATA);
        assertEquals(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, recoveredUnsupported.status());
        assertDiagnostic(recoveredUnsupported, SearchQueryDiagnosticCode.WILDCARD_UNSUPPORTED);

        final QueryStringExactExecutionResult recoveredPhrase = execute(
                "\"alpha",
                SCHEMA,
                ExactTermNormalizationStatus.SUCCESS,
                true,
                POSTING_DATA);
        assertEquals(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, recoveredPhrase.status());
        assertDiagnostic(recoveredPhrase, SearchQueryDiagnosticCode.PHRASE_UNSUPPORTED_UNTIL_G8);

        final QueryStringExactExecutionResult recoveredProximity = execute(
                "[alpha 3",
                SCHEMA,
                ExactTermNormalizationStatus.SUCCESS,
                true,
                POSTING_DATA);
        assertEquals(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, recoveredProximity.status());
        assertDiagnostic(recoveredProximity, SearchQueryDiagnosticCode.PROXIMITY_UNSUPPORTED_UNTIL_G8);

        final QueryStringExactExecutionResult recoveredUnsupportedConstruct = execute(
                "&& alpha",
                SCHEMA,
                ExactTermNormalizationStatus.SUCCESS,
                true,
                POSTING_DATA);
        assertEquals(QueryStringExecutionStatus.UNSUPPORTED_SHAPE, recoveredUnsupportedConstruct.status());
        assertDiagnostic(recoveredUnsupportedConstruct, SearchQueryDiagnosticCode.UNSUPPORTED_QUERY_SHAPE);
    }

    @Test
    void failsClosedForBindingAndNormalizationFailures() {
        assertFailureCodeWithOptions(
                "alpha",
                SearchOptions.defaults(),
                SCHEMA,
                ExactTermNormalizationStatus.SUCCESS,
                SearchQueryDiagnosticCode.MISSING_DEFAULT_FIELD);
        assertFailureCode("unknown:alpha", SearchQueryDiagnosticCode.UNKNOWN_FIELD);
        assertFailureCodeWithOptions(
                "alpha",
                options(false),
                schema(List.of(FieldCapability.FULL_TEXT_SEARCH)),
                ExactTermNormalizationStatus.SUCCESS,
                SearchQueryDiagnosticCode.FIELD_CAPABILITY_MISMATCH);
        assertFailureCodeWithOptions(
                "alpha",
                options(false),
                SCHEMA,
                ExactTermNormalizationStatus.ZERO_TERMS,
                SearchQueryDiagnosticCode.ZERO_NORMALIZED_TERMS);
        assertFailureCodeWithOptions(
                "alpha",
                options(false),
                SCHEMA,
                ExactTermNormalizationStatus.MULTIPLE_TERMS,
                SearchQueryDiagnosticCode.MULTIPLE_NORMALIZED_TERMS);
    }

    @Test
    void scoresAndTopNAreDeterministic() {
        final QueryStringExactExecutionResult result = execute(
                "alpha || beta",
                SCHEMA,
                ExactTermNormalizationStatus.SUCCESS,
                false,
                POSTING_DATA,
                2);

        assertEquals(QueryStringExecutionStatus.SUCCESS, result.status());
        assertEquals(3L, result.executionResult().totalHits());
        assertEquals(2, result.executionResult().hits().size());
        assertEquals(0, result.executionResult().hits().get(0).localDocId());
        assertTrue(result.executionResult().hits().get(0).score() > result.executionResult().hits().get(1).score());
    }

    @Test
    void fieldLengthUnavailableFailsClosedWithDiagnostics() {
        final QueryStringExactExecutionResult result = execute(
                "alpha",
                SCHEMA,
                ExactTermNormalizationStatus.SUCCESS,
                false,
                postingData(true));

        assertEquals(QueryStringExecutionStatus.EXECUTION_FAILED, result.status());
        assertDiagnostic(result, SearchQueryDiagnosticCode.SCORING_FIELD_LENGTH_UNAVAILABLE);
    }

    @Test
    void exactBooleanResultRejectsRetainedHitsAboveTotalHits() {
        final ExactBooleanExecutionHit hit = new ExactBooleanExecutionHit(1L, 0, 1L, 0, 1.0D);

        assertThrows(IllegalArgumentException.class, () -> ExactBooleanExecutionResult.success(List.of(hit), 0L));
    }

    private static void assertTotalHits(final String query, final long totalHits) {
        final QueryStringExactExecutionResult result = execute(
                query,
                SCHEMA,
                ExactTermNormalizationStatus.SUCCESS,
                false,
                POSTING_DATA);

        assertEquals(QueryStringExecutionStatus.SUCCESS, result.status());
        assertEquals(totalHits, result.executionResult().totalHits());
    }

    private static void assertDocOrder(final String query, final String... externalIds) {
        final QueryStringExactExecutionResult result = execute(
                query,
                SCHEMA,
                ExactTermNormalizationStatus.SUCCESS,
                false,
                POSTING_DATA);

        assertEquals(QueryStringExecutionStatus.SUCCESS, result.status());
        assertEquals(externalIds.length, result.executionResult().totalHits());
        assertEquals(externalIds.length, result.executionResult().hits().size());
        for (int index = 0; index < externalIds.length; index++) {
            final int expectedLocalDocId = Integer.parseInt(externalIds[index].substring("doc-".length()));
            assertEquals(expectedLocalDocId, result.executionResult().hits().get(index).localDocId());
        }
    }

    private static void assertPrefixDocOrder(final String query, final String... externalIds) {
        final QueryStringExactExecutionResult result = executeWithPrefixContext(
                query,
                PREFIX_SCHEMA,
                PrefixNormalizationStatus.SUCCESS,
                false,
                10,
                options(false),
                new PrefixCapableSnapshot(POSTING_DATA));

        assertEquals(QueryStringExecutionStatus.SUCCESS, result.status());
        assertEquals(externalIds.length, result.executionResult().totalHits());
        assertEquals(externalIds.length, result.executionResult().hits().size());
        for (int index = 0; index < externalIds.length; index++) {
            final int expectedLocalDocId = Integer.parseInt(externalIds[index].substring("doc-".length()));
            assertEquals(expectedLocalDocId, result.executionResult().hits().get(index).localDocId());
        }
    }

    private static void assertPrefixFailure(final String query, final SearchQueryDiagnosticCode code) {
        assertPrefixFailureWithSchema(query, PREFIX_SCHEMA, PrefixNormalizationStatus.SUCCESS, code);
    }

    private static void assertPrefixFailureWithSchema(
            final String query,
            final SchemaSnapshot schema,
            final PrefixNormalizationStatus normalizationStatus,
            final SearchQueryDiagnosticCode code) {
        final QueryStringExactExecutionResult result = executeWithPrefixContext(
                query,
                schema,
                normalizationStatus,
                false,
                10,
                options(false),
                new PrefixCapableSnapshot(POSTING_DATA));

        assertFalse(result.isSuccess());
        assertDiagnostic(result, code);
    }

    private static void assertFailureCode(final String query, final SearchQueryDiagnosticCode code) {
        assertFailureCodeWithOptions(
                query,
                options(false),
                SCHEMA,
                ExactTermNormalizationStatus.SUCCESS,
                code);
    }

    private static void assertFailureCodeWithOptions(
            final String query,
            final SearchOptions options,
            final SchemaSnapshot schema,
            final ExactTermNormalizationStatus status,
            final SearchQueryDiagnosticCode code) {
        final QueryStringExactExecutionResult result = execute(query, schema, status, POSTING_DATA, 10, options);

        assertFalse(result.isSuccess());
        assertDiagnostic(result, code);
    }

    private static void assertDiagnostic(
            final QueryStringExactExecutionResult result,
            final SearchQueryDiagnosticCode code) {
        for (int index = 0; index < result.diagnostics().queryDiagnostics().size(); index++) {
            if (result.diagnostics().queryDiagnostics().get(index).code() == code) {
                return;
            }
        }
        throw new AssertionError("Missing diagnostic code: " + code);
    }

    private static QueryStringExactExecutionResult execute(
            final String query,
            final SchemaSnapshot schema,
            final ExactTermNormalizationStatus normalizationStatus,
            final boolean recovering,
            final TestPostingData postingData) {
        return execute(query, schema, normalizationStatus, recovering, postingData, 10);
    }

    private static QueryStringExactExecutionResult execute(
            final String query,
            final SchemaSnapshot schema,
            final ExactTermNormalizationStatus normalizationStatus,
            final boolean recovering,
            final TestPostingData postingData,
            final int topN) {
        return execute(query, schema, normalizationStatus, postingData, topN, options(recovering));
    }

    private static QueryStringExactExecutionResult execute(
            final String query,
            final SchemaSnapshot schema,
            final ExactTermNormalizationStatus normalizationStatus,
            final TestPostingData postingData,
            final int topN,
            final SearchOptions options) {
        final QueryStringExactExecutor executor = new QueryStringExactExecutor();
        return executor.execute(
                new SingleBarrelSnapshot(postingData),
                new QueryStringExactExecutionRequest(
                        query,
                        topN,
                        options,
                        schema,
                        HASH,
                        new TestNormalizer(normalizationStatus)));
    }

    private static QueryStringExactExecutionResult executeWithPrefixContext(
            final String query,
            final SchemaSnapshot schema,
            final PrefixNormalizationStatus prefixNormalizationStatus,
            final boolean recovering,
            final int topN,
            final SearchOptions options,
            final PrefixCapableSnapshot snapshot) {
        return executeWithPrefixContext(
                query,
                schema,
                prefixNormalizationStatus,
                recovering,
                topN,
                options,
                snapshot,
                new TestPrefixNormalizer(prefixNormalizationStatus));
    }

    private static QueryStringExactExecutionResult executeWithPhraseContext(
            final String query,
            final SchemaSnapshot schema,
            final PhraseProximityNormalizer phraseProximityNormalizer,
            final ExactTermNormalizationStatus exactTermNormalizationStatus) {
        return executeWithPhraseContext(
                query,
                schema,
                phraseProximityNormalizer,
                exactTermNormalizationStatus,
                new PrefixCapableSnapshot(POSTING_DATA),
                false,
                options(false));
    }

    private static QueryStringExactExecutionResult executeWithPhraseContext(
            final String query,
            final SchemaSnapshot schema,
            final PhraseProximityNormalizer phraseProximityNormalizer,
            final ExactTermNormalizationStatus exactTermNormalizationStatus,
            final PrefixCapableSnapshot snapshot,
            final boolean includePositionalSnapshot,
            final SearchOptions options) {
        final QueryStringExactExecutor executor = new QueryStringExactExecutor();
        final QueryStringExecutionContext context = includePositionalSnapshot
                ? new QueryStringExecutionContext(
                        snapshot,
                        new TestPrefixNormalizer(PrefixNormalizationStatus.SUCCESS),
                        phraseProximityNormalizer,
                        snapshot)
                : new QueryStringExecutionContext(
                        snapshot,
                        new TestPrefixNormalizer(PrefixNormalizationStatus.SUCCESS),
                        phraseProximityNormalizer);
        return executor.execute(
                context,
                new QueryStringExactExecutionRequest(
                        query,
                        10,
                        options,
                        schema,
                        HASH,
                        new TestNormalizer(exactTermNormalizationStatus)));
    }

    private static QueryStringBindingResult bindWithPhraseContext(final String query) {
        final QueryStringExactExecutor executor = new QueryStringExactExecutor();
        final PrefixCapableSnapshot snapshot = new PrefixCapableSnapshot(POSTING_DATA);
        final QueryStringExecutionContext context = new QueryStringExecutionContext(
                snapshot,
                new TestPrefixNormalizer(PrefixNormalizationStatus.SUCCESS),
                new TestPhraseProximityNormalizer());
        return executor.bindForPlanning(
                context,
                new QueryStringExactExecutionRequest(
                        query,
                        10,
                        options(false),
                        POSITIONAL_SCHEMA,
                        HASH,
                        new TestNormalizer(ExactTermNormalizationStatus.SUCCESS)));
    }

    private static QueryStringExactExecutionResult executeWithPrefixContext(
            final String query,
            final SchemaSnapshot schema,
            final PrefixNormalizationStatus prefixNormalizationStatus,
            final boolean recovering,
            final int topN,
            final SearchOptions options,
            final PrefixCapableSnapshot snapshot,
            final PrefixNormalizer prefixNormalizer) {
        Objects.requireNonNull(prefixNormalizationStatus, "prefixNormalizationStatus");
        final QueryStringExactExecutor executor = new QueryStringExactExecutor();
        final QueryStringExecutionContext context = new QueryStringExecutionContext(
                snapshot,
                prefixNormalizer);
        return executor.execute(
                context,
                new QueryStringExactExecutionRequest(
                        query,
                        topN,
                        options.withQueryStringOptions(new QueryStringSearchOptions(FIELD_NAME, recovering)),
                        schema,
                        HASH,
                        new TestNormalizer(ExactTermNormalizationStatus.SUCCESS)));
    }

    private static SearchOptions options(final boolean recovering) {
        return SearchOptions.defaults().withQueryStringOptions(
                new QueryStringSearchOptions(FIELD_NAME, recovering));
    }

    private static SchemaSnapshot schema(final List<FieldCapability> capabilities) {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(new FieldId(FIELD_ID), FIELD_NAME, ANALYZER.analyzerId(), capabilities)),
                List.of(),
                List.of(ANALYZER));
    }

    private static AnalyzerProfileDescriptor analyzer() {
        return new AnalyzerProfileDescriptor(
                "query-test",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static AnalyzerProfileDescriptor sameNamedDifferentAnalyzer() {
        return new AnalyzerProfileDescriptor(
                ANALYZER.name(),
                FormatTokenizerDescriptor.plainText("query-compatible-g1", Map.of("normalization", "compatible")),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static TestPostingData postingData(final boolean missingFieldLength) {
        final TestPostingData data = new TestPostingData(missingFieldLength);
        data.put("alpha", new int[] {0, 1}, new int[] {1, 1});
        data.put("alpine", new int[] {4}, new int[] {1});
        data.put("beta", new int[] {0, 2}, new int[] {1, 1});
        data.put("gamma", new int[] {0, 3}, new int[] {1, 1});
        data.put("OR", new int[] {4}, new int[] {1});
        return data;
    }

    private static final class TestNormalizer implements ExactTermNormalizer {

        private final ExactTermNormalizationStatus status;

        private TestNormalizer(final ExactTermNormalizationStatus status) {
            this.status = status;
        }

        @Override
        public ExactTermNormalizationResult normalizeExactTerm(final ExactTermNormalizationRequest request) {
            if (this.status != ExactTermNormalizationStatus.SUCCESS) {
                return ExactTermNormalizationResult.failure(this.status);
            }
            return ExactTermNormalizationResult.success(request.term().getBytes(StandardCharsets.UTF_8));
        }
    }

    private static final class TestHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            final long[] destination = new long[2];
            hashInto(analyzerId, normalizedTermBytes, offset, length, destination);
            return new TermHash(destination[0], destination[1]);
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            TermHashFunction.requireHashDestination(destination);
            TermHashFunction.requireTermSlice(normalizedTermBytes, offset, length);
            destination[0] = 0L;
            destination[1] = hashValue(normalizedTermBytes, offset, length);
        }

        private long hashValue(final String term) {
            final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
            return hashValue(bytes, 0, bytes.length);
        }

        private long hashValue(final byte[] bytes, final int offset, final int length) {
            long value = 0L;
            for (int index = 0; index < length; index++) {
                value += bytes[offset + index] & 0xff;
            }
            return value;
        }
    }

    private static final class TestPostingData {

        private final List<TestPostingList> lists = new java.util.ArrayList<>();
        private final boolean missingFieldLength;

        private TestPostingData(final boolean missingFieldLength) {
            this.missingFieldLength = missingFieldLength;
        }

        private void put(final String term, final int[] localDocIds, final int[] frequencies) {
            this.lists.add(new TestPostingList(HASH.hashValue(term), localDocIds, frequencies));
        }

        private void putHash(final long termHashLow, final int[] localDocIds, final int[] frequencies) {
            this.lists.add(new TestPostingList(termHashLow, localDocIds, frequencies));
        }

        private TestPostingList list(final long termHashLow) {
            for (final TestPostingList list : this.lists) {
                if (list.termHashLow == termHashLow) {
                    return list;
                }
            }
            return TestPostingList.EMPTY;
        }
    }

    private static final class TestPostingList {

        private static final TestPostingList EMPTY = new TestPostingList(-1L, new int[0], new int[0]);

        private final long termHashLow;
        private final int[] localDocIds;
        private final int[] frequencies;
        private int advances;
        private boolean unknownDf;
        private int nextCalls;
        private int opens;
        private int visited;

        private TestPostingList(
                final long termHashLow,
                final int[] localDocIds,
                final int[] frequencies) {
            this.termHashLow = termHashLow;
            this.localDocIds = localDocIds.clone();
            this.frequencies = frequencies.clone();
        }
    }

    private static final class AnalyzerSensitiveHashFunction implements TermHashFunction {

        private final AnalyzerId forbiddenAnalyzerId;
        private AnalyzerId lastAnalyzerId;
        private boolean usedForbiddenAnalyzerId;
        private int callCount;

        private AnalyzerSensitiveHashFunction(final AnalyzerId forbiddenAnalyzerId) {
            this.forbiddenAnalyzerId = Objects.requireNonNull(forbiddenAnalyzerId, "forbiddenAnalyzerId");
        }

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            final long[] destination = new long[2];
            hashInto(analyzerId, normalizedTermBytes, offset, length, destination);
            return new TermHash(destination[0], destination[1]);
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            TermHashFunction.requireHashDestination(destination);
            TermHashFunction.requireTermSlice(normalizedTermBytes, offset, length);
            this.lastAnalyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
            this.usedForbiddenAnalyzerId |= analyzerId.equals(this.forbiddenAnalyzerId);
            this.callCount++;
            destination[0] = 0L;
            destination[1] = hashValue(analyzerId, normalizedTermBytes, offset, length);
        }

        private long hashValue(final AnalyzerId analyzerId, final String term) {
            final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
            return hashValue(analyzerId, bytes, 0, bytes.length);
        }

        private long hashValue(
                final AnalyzerId analyzerId,
                final byte[] bytes,
                final int offset,
                final int length) {
            long value = analyzerId.highHigh()
                    ^ analyzerId.highLow()
                    ^ analyzerId.lowHigh()
                    ^ analyzerId.lowLow();
            for (int index = 0; index < length; index++) {
                value = (value * 131L) + (bytes[offset + index] & 0xff);
            }
            return value;
        }

        private AnalyzerId lastAnalyzerId() {
            return this.lastAnalyzerId;
        }

        private boolean usedForbiddenAnalyzerId() {
            return this.usedForbiddenAnalyzerId;
        }

        private int callCount() {
            return this.callCount;
        }
    }

    private static final class WrongAnalyzerPhraseProximityNormalizer implements PhraseProximityNormalizer {

        @Override
        public PhraseProximityNormalizationResult normalizePhraseProximity(
                final PhraseProximityNormalizationRequest request) {
            final AnalyzerId wrongAnalyzerId = new AnalyzerId(9L, 8L, 7L, 6L);
            final byte[] alpha = "alpha".getBytes(StandardCharsets.UTF_8);
            return PhraseProximityNormalizationResult.success(
                    wrongAnalyzerId,
                    alpha,
                    new int[] {0},
                    new int[] {alpha.length},
                    false);
        }
    }

    private static final class AnalyzerSensitivePrefixSnapshot implements PrefixExpansionContext {

        private final ExecutionBarrel barrel;
        private final AnalyzerSensitiveHashFunction hash;
        private final AnalyzerId targetAnalyzerId;
        private AnalyzerId requestAnalyzerId;
        private boolean usedForbiddenAnalyzerId;

        private AnalyzerSensitivePrefixSnapshot(
                final TestPostingData postingData,
                final AnalyzerSensitiveHashFunction hash,
                final AnalyzerId targetAnalyzerId) {
            this.barrel = new SingleBarrel(postingData);
            this.hash = Objects.requireNonNull(hash, "hash");
            this.targetAnalyzerId = Objects.requireNonNull(targetAnalyzerId, "targetAnalyzerId");
        }

        @Override
        public PrefixExpansionResult expandPrefix(final PrefixExpansionRequest request) {
            this.requestAnalyzerId = request.analyzerId();
            this.usedForbiddenAnalyzerId = !this.targetAnalyzerId.equals(request.analyzerId());
            return PrefixExpansionResult.success(
                    request.fieldId(),
                    request.options().scoringMode(),
                    1,
                    new long[] {0L},
                    new long[] {this.hash.hashValue(request.analyzerId(), "alpha")},
                    new boolean[] {true},
                    SearchDiagnostics.empty());
        }

        @Override
        public int barrelCount() {
            return 1;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            if (index != 0) {
                throw new IndexOutOfBoundsException("index");
            }
            return this.barrel;
        }

        private AnalyzerId requestAnalyzerId() {
            return this.requestAnalyzerId;
        }

        private boolean usedForbiddenAnalyzerId() {
            return this.usedForbiddenAnalyzerId;
        }
    }

    private static final class SingleBarrelSnapshot implements ExecutionSnapshot {

        private final ExecutionBarrel barrel;

        private SingleBarrelSnapshot(final TestPostingData postingData) {
            this.barrel = new SingleBarrel(postingData);
        }

        @Override
        public int barrelCount() {
            return 1;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            if (index != 0) {
                throw new IndexOutOfBoundsException("index");
            }
            return this.barrel;
        }
    }

    private static final class NoLookupSnapshot implements ExecutionSnapshot {

        @Override
        public int barrelCount() {
            return 1;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            throw new AssertionError("Posting lookup must not be reached after analyzer binding failure.");
        }
    }

    private static final class PrefixCapableSnapshot implements PrefixExpansionContext, ExecutionPositionalSnapshot {

        private final ExecutionBarrel barrel;
        private final PrefixExpansionMode mode;
        private final CountingPositionAccess positionAccess;
        private int expandCallCount;
        private int openPositionAccessCount;

        private PrefixCapableSnapshot(final TestPostingData postingData) {
            this(postingData, PrefixExpansionMode.SUCCESS, null);
        }

        private PrefixCapableSnapshot(
                final TestPostingData postingData,
                final CountingPositionAccess positionAccess) {
            this(postingData, PrefixExpansionMode.SUCCESS, positionAccess);
        }

        private PrefixCapableSnapshot(final TestPostingData postingData, final PrefixExpansionMode mode) {
            this(postingData, mode, null);
        }

        private PrefixCapableSnapshot(
                final TestPostingData postingData,
                final PrefixExpansionMode mode,
                final CountingPositionAccess positionAccess) {
            this(postingData, mode, positionAccess, 7L, 1L, 5);
        }

        private PrefixCapableSnapshot(
                final TestPostingData postingData,
                final long barrelId,
                final long barrelGeneration,
                final int maxDoc,
                final CountingPositionAccess positionAccess) {
            this(postingData, PrefixExpansionMode.SUCCESS, positionAccess, barrelId, barrelGeneration, maxDoc);
        }

        private PrefixCapableSnapshot(
                final TestPostingData postingData,
                final PrefixExpansionMode mode,
                final CountingPositionAccess positionAccess,
                final long barrelId,
                final long barrelGeneration,
                final int maxDoc) {
            this.barrel = new SingleBarrel(postingData, barrelId, barrelGeneration, maxDoc);
            this.mode = mode;
            this.positionAccess = positionAccess;
        }

        @Override
        public PrefixExpansionResult expandPrefix(final PrefixExpansionRequest request) {
            this.expandCallCount++;
            if (this.mode == PrefixExpansionMode.FAILURE) {
                return PrefixExpansionResult.failure(
                        request.fieldId(),
                        request.options().scoringMode(),
                        1,
                        new SearchDiagnostics(List.of(prefixDiagnostics(
                                request,
                                PrefixExpansionFailureReason.MISSING_REQUIRED_LEXICON,
                                false))),
                        PrefixExpansionFailureReason.MISSING_REQUIRED_LEXICON);
            }
            final String prefix = new String(request.normalizedPrefix(), StandardCharsets.UTF_8);
            final List<String> terms = switch (prefix) {
                case "al" -> List.of("alpha", "alpine");
                case "be" -> List.of("beta");
                case "zz" -> List.of();
                default -> List.of(prefix);
            };
            final long[] highs = new long[terms.size()];
            final long[] lows = new long[terms.size()];
            for (int index = 0; index < terms.size(); index++) {
                highs[index] = 0L;
                lows[index] = HASH.hashValue(terms.get(index));
            }
            final boolean degraded = this.mode == PrefixExpansionMode.DEGRADED_SUCCESS;
            final int fieldId = this.mode == PrefixExpansionMode.MISMATCHED_FIELD
                    ? request.fieldId() + 1
                    : request.fieldId();
            final boolean[] participatingBarrels = this.mode == PrefixExpansionMode.MISMATCHED_BARREL_COUNT
                    ? new boolean[] {true, true}
                    : new boolean[] {true};
            return PrefixExpansionResult.success(
                    fieldId,
                    request.options().scoringMode(),
                    terms.size(),
                    highs,
                    lows,
                    participatingBarrels,
                    new SearchDiagnostics(List.of(prefixDiagnostics(request, PrefixExpansionFailureReason.NONE, degraded))));
        }

        @Override
        public int barrelCount() {
            return 1;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            if (index != 0) {
                throw new IndexOutOfBoundsException("index");
            }
            return this.barrel;
        }

        @Override
        public ExecutionPositionAccess openPositionAccess(final int barrelOrdinal) {
            if (barrelOrdinal != 0) {
                throw new IndexOutOfBoundsException("barrelOrdinal");
            }
            if (this.positionAccess == null) {
                throw new IllegalStateException("No test position access was configured.");
            }
            this.openPositionAccessCount++;
            return this.positionAccess;
        }
    }

    private static final class MultiBarrelSnapshot implements PrefixExpansionContext, ExecutionPositionalSnapshot {

        private final ExecutionBarrel[] barrels;

        private MultiBarrelSnapshot(final ExecutionBarrel... barrels) {
            this.barrels = barrels.clone();
        }

        @Override
        public PrefixExpansionResult expandPrefix(final PrefixExpansionRequest request) {
            throw new IllegalStateException("Prefix expansion is not used by this test.");
        }

        @Override
        public int barrelCount() {
            return this.barrels.length;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            return this.barrels[index];
        }

        @Override
        public ExecutionPositionAccess openPositionAccess(final int barrelOrdinal) {
            throw new IllegalStateException("Position access is not used by this test.");
        }
    }

    private record Evidence(
            long termHashLow,
            int localDocId,
            int[] positions) {

        private Evidence {
            positions = positions.clone();
        }
    }

    private static Evidence evidence(final String term, final int localDocId, final int... positions) {
        return new Evidence(HASH.hashValue(term), localDocId, positions);
    }

    private static final class CountingPositionAccess implements ExecutionPositionAccess {

        private final Evidence[] evidences;
        private int openCursorCount;
        private int resetCount;

        private CountingPositionAccess(final Evidence... evidences) {
            this.evidences = evidences.clone();
        }

        @Override
        public int barrelOrdinal() {
            return 0;
        }

        @Override
        public ExecutionPositionCursor openCursor() {
            this.openCursorCount++;
            return new TestPositionCursor(this);
        }

        @Override
        public void close() {
            // Test access has no owned resources.
        }

        private Evidence evidence(final long termHashLow, final int localDocId) {
            for (final Evidence evidence : this.evidences) {
                if (evidence.termHashLow == termHashLow && evidence.localDocId == localDocId) {
                    return evidence;
                }
            }
            return null;
        }
    }

    private static final class TestPositionCursor implements ExecutionPositionCursor {

        private final CountingPositionAccess access;
        private Evidence evidence;
        private int next;
        private int shift;
        private ExecutionPositionStatus status = ExecutionPositionStatus.EXHAUSTED;

        private TestPositionCursor(final CountingPositionAccess access) {
            this.access = access;
        }

        @Override
        public ExecutionPositionStatus reset(
                final int barrelOrdinal,
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final int localDocId,
                final int positionShift,
                final int maxDecodedPositions) {
            this.access.resetCount++;
            this.evidence = this.access.evidence(termHashLow, localDocId);
            this.next = 0;
            this.shift = positionShift;
            if (this.evidence == null) {
                this.status = ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM;
                return this.status;
            }
            if (this.evidence.positions.length > maxDecodedPositions) {
                this.status = ExecutionPositionStatus.RESOURCE_LIMIT_EXCEEDED;
                return this.status;
            }
            this.status = ExecutionPositionStatus.SUCCESS;
            return this.status;
        }

        @Override
        public int fillNext(final ExecutionPositionWindow window) {
            return fill(window, false, 0);
        }

        @Override
        public int advanceTo(final int transformedTarget, final ExecutionPositionWindow window) {
            return fill(window, true, transformedTarget);
        }

        @Override
        public ExecutionPositionStatus status() {
            return this.status;
        }

        private int fill(
                final ExecutionPositionWindow window,
                final boolean advance,
                final int transformedTarget) {
            if (this.status != ExecutionPositionStatus.SUCCESS) {
                return 0;
            }
            if (advance) {
                while (this.next < this.evidence.positions.length
                        && (long) this.evidence.positions[this.next] + (long) this.shift < transformedTarget) {
                    this.next++;
                }
            }
            final int filled = Math.min(window.positions().length, this.evidence.positions.length - this.next);
            for (int index = 0; index < filled; index++) {
                window.positions()[index] = this.evidence.positions[this.next + index];
            }
            this.next += filled;
            final boolean exhausted = this.next == this.evidence.positions.length;
            window.replaceState(filled, this.shift, this.evidence.positions.length, this.next, exhausted);
            if (exhausted) {
                this.status = ExecutionPositionStatus.EXHAUSTED;
            }
            return filled;
        }
    }

    private enum PrefixExpansionMode {
        SUCCESS,
        FAILURE,
        DEGRADED_SUCCESS,
        MISMATCHED_FIELD,
        MISMATCHED_BARREL_COUNT
    }

    private static PrefixExpansionDiagnostics prefixDiagnostics(
            final PrefixExpansionRequest request,
            final PrefixExpansionFailureReason failureReason,
            final boolean degraded) {
        final int acceptedTermCount = failureReason == PrefixExpansionFailureReason.NONE ? 1 : 0;
        final int missingLexiconBarrelCount = degraded || failureReason == PrefixExpansionFailureReason.MISSING_REQUIRED_LEXICON
                ? 1
                : 0;
        final int ignoredDegradedBarrelCount = degraded ? 1 : 0;
        return new PrefixExpansionDiagnostics(
                PrefixExpansionClauseKind.PREFIX_QUERY,
                request.fieldId(),
                request.normalizedPrefix(),
                PrefixExpansionStrategy.COMPLETE,
                request.options().requestedExpansionLimit(),
                acceptedTermCount,
                0L,
                acceptedTermCount,
                true,
                false,
                failureReason == PrefixExpansionFailureReason.EXPANSION_HARD_LIMIT_EXCEEDED,
                1,
                1,
                missingLexiconBarrelCount,
                0,
                ignoredDegradedBarrelCount,
                0,
                0,
                0,
                0,
                degraded,
                PrefixAcceptedTermDisclosureStatus.HIDDEN_BY_POLICY,
                List.of(),
                failureReason);
    }

    private static final class TestPrefixNormalizer implements PrefixNormalizer {

        private final PrefixNormalizationStatus status;

        private TestPrefixNormalizer(final PrefixNormalizationStatus status) {
            this.status = status;
        }

        @Override
        public PrefixNormalizationResult normalizePrefix(final PrefixNormalizationRequest request) {
            if (this.status != PrefixNormalizationStatus.SUCCESS) {
                return PrefixNormalizationResult.failure(this.status, request.indexAnalyzer().analyzerId());
            }
            return PrefixNormalizationResult.success(
                    request.indexAnalyzer().analyzerId(),
                    request.prefix().getBytes(StandardCharsets.UTF_8));
        }
    }

    private static final class WrongAnalyzerPrefixNormalizer implements PrefixNormalizer {

        @Override
        public PrefixNormalizationResult normalizePrefix(final PrefixNormalizationRequest request) {
            return PrefixNormalizationResult.success(
                    new AnalyzerId(9L, 8L, 7L, 6L),
                    request.prefix().getBytes(StandardCharsets.UTF_8));
        }
    }

    private static final class TestPhraseProximityNormalizer implements PhraseProximityNormalizer {

        @Override
        public PhraseProximityNormalizationResult normalizePhraseProximity(
                final PhraseProximityNormalizationRequest request) {
            final AnalyzerId analyzerId = request.indexAnalyzer().analyzerId();
            if (request.mode() == PhraseProximityNormalizationMode.PHRASE) {
                return switch (request.text()) {
                    case "alpha" -> success(analyzerId, true, "alpha");
                    case "alpha beta" -> success(analyzerId, false, "alpha", "beta");
                    case "alpha the beta" -> new PhraseProximityNormalizationResult(
                            PhraseProximityNormalizationStatus.SUCCESS, analyzerId,
                            "alphabeta".getBytes(StandardCharsets.UTF_8), new int[] {0, 5},
                            new int[] {5, 4}, false, new int[] {0, 2});
                    case "beta gamma" -> success(analyzerId, false, "beta", "gamma");
                    case "alpha beta alpha" -> success(analyzerId, false, "alpha", "beta", "alpha");
                    case "alpha the" -> success(analyzerId, false, "alpha");
                    case "stop words" -> failure(
                            PhraseProximityNormalizationStatus.NO_RETAINED_TERMS,
                            analyzerId);
                    case "multi alt" -> failure(
                            PhraseProximityNormalizationStatus.MULTIPLE_ALTERNATIVES,
                            analyzerId);
                    case "wide token" -> failure(
                            PhraseProximityNormalizationStatus.POSITION_LENGTH_UNSUPPORTED,
                            analyzerId);
                    default -> success(analyzerId, false, request.text());
                };
            }
            return switch (request.text()) {
                case "the" -> failure(PhraseProximityNormalizationStatus.NO_RETAINED_TERMS, analyzerId);
                case "many" -> success(analyzerId, false, "alpha", "beta");
                default -> success(analyzerId, false, request.text());
            };
        }

        private static PhraseProximityNormalizationResult failure(
                final PhraseProximityNormalizationStatus status,
                final AnalyzerId analyzerId) {
            return PhraseProximityNormalizationResult.failure(status, analyzerId);
        }

        private static PhraseProximityNormalizationResult success(
                final AnalyzerId analyzerId,
                final boolean exactLiteral,
                final String... terms) {
            int byteCount = 0;
            final byte[][] encodedTerms = new byte[terms.length][];
            for (int index = 0; index < terms.length; index++) {
                encodedTerms[index] = terms[index].getBytes(StandardCharsets.UTF_8);
                byteCount += encodedTerms[index].length;
            }
            final byte[] packed = new byte[byteCount];
            final int[] offsets = new int[terms.length];
            final int[] lengths = new int[terms.length];
            int offset = 0;
            for (int index = 0; index < terms.length; index++) {
                offsets[index] = offset;
                lengths[index] = encodedTerms[index].length;
                System.arraycopy(encodedTerms[index], 0, packed, offset, encodedTerms[index].length);
                offset += encodedTerms[index].length;
            }
            return PhraseProximityNormalizationResult.success(analyzerId, packed, offsets, lengths, exactLiteral);
        }
    }

    private static final class SingleBarrel implements ExecutionBarrel {

        private final TestPostingData postingData;
        private final long barrelId;
        private final long barrelGeneration;
        private final int maxDoc;
        private final int deletedLocalDocId;

        private SingleBarrel(final TestPostingData postingData) {
            this(postingData, 7L, 1L, 5);
        }

        private SingleBarrel(
                final TestPostingData postingData,
                final long barrelId,
                final long barrelGeneration,
                final int maxDoc) {
            this(postingData, barrelId, barrelGeneration, maxDoc, -1);
        }

        private SingleBarrel(
                final TestPostingData postingData,
                final long barrelId,
                final long barrelGeneration,
                final int maxDoc,
                final int deletedLocalDocId) {
            this.postingData = postingData;
            this.barrelId = barrelId;
            this.barrelGeneration = barrelGeneration;
            this.maxDoc = maxDoc;
            this.deletedLocalDocId = deletedLocalDocId;
        }

        @Override
        public long barrelId() {
            return this.barrelId;
        }

        @Override
        public long barrelGeneration() {
            return this.barrelGeneration;
        }

        @Override
        public int maxDoc() {
            return this.maxDoc;
        }

        @Override
        public ExecutionTermEntry bindExactTerm(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow) {
            return new TestTermEntry(fieldId, termHashHigh, termHashLow, this.postingData.list(termHashLow));
        }

        @Override
        public boolean isLive(final int localDocId) {
            return localDocId != this.deletedLocalDocId;
        }

        @Override
        public ExecutionScoringStatistics scoringStatistics() {
            return TestExecutionScoringStatistics.measured(
                    this.maxDoc,
                    localDocId -> this.postingData.missingFieldLength && localDocId == 0
                            ? ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE
                            : 1);
        }

        @Override
        public void materializeLocalHit(final int localDocId, final ExecutionHitSink sink) {
            sink.accept(barrelId(), barrelGeneration(), localDocId);
        }
    }

    private static final class TestCursor implements ExecutionPostingCursor {

        private final TestPostingList list;
        private int index = -1;
        private int currentLocalDocId = NO_MORE_DOCS;

        private TestCursor(final TestPostingList list) {
            this.list = list;
        }

        @Override
        public int next() {
            this.list.nextCalls++;
            if (this.index + 1 >= this.list.localDocIds.length) {
                this.index = this.list.localDocIds.length;
                this.currentLocalDocId = NO_MORE_DOCS;
                return NO_MORE_DOCS;
            }
            this.index++;
            this.list.visited++;
            this.currentLocalDocId = this.list.localDocIds[this.index];
            return this.currentLocalDocId;
        }

        @Override
        public int advanceTo(final int targetLocalDocId) {
            this.list.advances++;
            if (targetLocalDocId < 0) {
                throw new IllegalArgumentException("targetLocalDocId must be non-negative.");
            }
            if (this.currentLocalDocId != NO_MORE_DOCS && this.currentLocalDocId >= targetLocalDocId) {
                return this.currentLocalDocId;
            }
            int nextIndex = this.index + 1;
            while (nextIndex < this.list.localDocIds.length && this.list.localDocIds[nextIndex] < targetLocalDocId) {
                nextIndex++;
            }
            if (nextIndex >= this.list.localDocIds.length) {
                this.index = this.list.localDocIds.length;
                this.currentLocalDocId = NO_MORE_DOCS;
                return NO_MORE_DOCS;
            }
            this.index = nextIndex;
            this.list.visited++;
            this.currentLocalDocId = this.list.localDocIds[this.index];
            return this.currentLocalDocId;
        }

        @Override
        public int localDocId() {
            return this.currentLocalDocId;
        }

        @Override
        public int frequency() {
            if (this.currentLocalDocId == NO_MORE_DOCS) {
                return 0;
            }
            return this.list.frequencies[this.index];
        }

        @Override
        public boolean exhausted() {
            return this.currentLocalDocId == NO_MORE_DOCS && this.index >= this.list.localDocIds.length;
        }
    }

    private static final class TestTermEntry implements ExecutionTermEntry {

        private final int fieldId;
        private final long termHashHigh;
        private final long termHashLow;
        private final TestPostingList list;

        private TestTermEntry(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final TestPostingList list) {
            this.fieldId = fieldId;
            this.termHashHigh = termHashHigh;
            this.termHashLow = termHashLow;
            this.list = list;
        }

        @Override
        public int fieldId() {
            return this.fieldId;
        }

        @Override
        public long termHashHigh() {
            return this.termHashHigh;
        }

        @Override
        public long termHashLow() {
            return this.termHashLow;
        }

        @Override
        public boolean present() {
            return this.list.localDocIds.length > 0;
        }

        @Override
        public long termDocumentFrequency() {
            return this.list.unknownDf ? TERM_DOCUMENT_FREQUENCY_UNKNOWN : this.list.localDocIds.length;
        }

        @Override
        public ExecutionPostingCursor openCursor() {
            this.list.opens++;
            return new TestCursor(this.list);
        }
    }
}
