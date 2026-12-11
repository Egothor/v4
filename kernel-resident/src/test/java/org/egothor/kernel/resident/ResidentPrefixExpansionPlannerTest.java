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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.egothor.kernel.api.analysis.AnalyzerId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.analysis.CompiledAnalyzerPlan;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.exception.UnsupportedQueryException;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.manifest.ManifestGeneration;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.PrefixAcceptedTermDisclosurePolicy;
import org.egothor.kernel.api.query.PrefixAcceptedTermDisclosureStatus;
import org.egothor.kernel.api.query.PrefixExpandedTerm;
import org.egothor.kernel.api.query.PrefixExpansionClauseKind;
import org.egothor.kernel.api.query.PrefixExpansionDegradedExecutionPolicy;
import org.egothor.kernel.api.query.PrefixExpansionDiagnostics;
import org.egothor.kernel.api.query.PrefixExpansionFailureReason;
import org.egothor.kernel.api.query.PrefixExpansionOptions;
import org.egothor.kernel.api.query.PrefixExpansionStrategy;
import org.egothor.kernel.api.query.PrefixQuery;
import org.egothor.kernel.api.query.PrefixScoringMode;
import org.egothor.kernel.api.query.QueryStringSearchOptions;
import org.egothor.kernel.api.query.SearchDiagnostics;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.query.SearchQueryDiagnosticCode;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.query.SearchWindow;
import org.egothor.kernel.api.query.WildcardQuery;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldGroup;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.CanonicalTermEvidenceMode;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.FieldProjectionPlan;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.internal.lexicon.ResidentLocalLexiconCursor;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeBridge;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeEncodedPublicationEntry;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadePublicationEntry;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentResourceBounds;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.query.execution.PrefixExpansionContext;
import org.egothor.kernel.query.execution.PrefixExpansionRequest;
import org.egothor.kernel.query.execution.PrefixExpansionResult;
import org.egothor.kernel.query.execution.PrefixExpansionStatus;
import org.egothor.kernel.query.execution.PrefixNormalizationRequest;
import org.egothor.kernel.query.execution.PrefixNormalizationResult;
import org.egothor.kernel.query.execution.PrefixNormalizationStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPrefixExpansionPlannerTest {

    private static final String FIELD_NAME = "body";
    private static final String TITLE_FIELD_NAME = "title";
    private static final int FIELD_ID = 2;
    private static final int TITLE_FIELD_ID = 9;
    private static final AnalyzerId ANALYZER_ID = analyzerDescriptor("identity-config-v1").analyzerId();
    private static final AnalyzerId QUERY_STRING_ANALYZER_ID = runtimeAnalyzerDescriptor().analyzerId();
    private static final long HIGH_LIMIT = 128L;

    @TempDir
    private Path tempDir;

    @Test
    void perfP25RoutesVerifiedTermAssociations() {
        try (ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan())) {
            addDocuments(kernel, "alpha");
            try (ResidentQueryExecutionSnapshot old = new ResidentQueryExecutionSnapshot(kernel.currentState().acquireSnapshot())) {
                final PrefixExpansionResult first = old.expandPrefix(prefixRequest(PrefixExpansionOptions.defaults()));
                assertTrue(old.acceptsPrefixCoverage(first));
                final PrefixExpansionResult wrongField = old.expandPrefix(new PrefixExpansionRequest(
                        TITLE_FIELD_ID, ANALYZER_ID, bytes("alp"), PrefixExpansionOptions.defaults(),
                        PrefixExpansionClauseKind.PREFIX_QUERY));
                assertFalse(wrongField.isSuccess());
                assertFalse(old.acceptsPrefixCoverage(wrongField));
                addDocuments(kernel, "alpha alpine");
                try (ResidentQueryExecutionSnapshot newer = new ResidentQueryExecutionSnapshot(kernel.currentState().acquireSnapshot())) {
                    assertFalse(newer.acceptsPrefixCoverage(first));
                    assertEquals(2, new org.egothor.kernel.query.execution.PrefixScoringExecutor().execute(
                            newer, first, 3, org.egothor.kernel.api.scoring.ScoringOptions.booleanFilter()).totalHits());
                    assertFalse(old.acceptsPrefixCoverage(newer.expandPrefix(prefixRequest(PrefixExpansionOptions.defaults()))));
                }
            }
        }
        try (ResidentTankerKernel kernel = new ResidentTankerKernel(projectionPlan(), new FixedCollisionTermHashFunction(),
                IngestProfile.defaultProfile(), barrelConfig(), prefixSchema(), ResidentExactSearcher.DEFAULT_BATCH_SIZE)) {
            addDocuments(kernel, "alpha", "alpine alphabet");
            try (ResidentQueryExecutionSnapshot snapshot = new ResidentQueryExecutionSnapshot(kernel.currentState().acquireSnapshot())) {
                final PrefixExpansionResult ambiguous = snapshot.expandPrefix(new PrefixExpansionRequest(FIELD_ID,
                        ANALYZER_ID, bytes("alph"), PrefixExpansionOptions.defaults(), PrefixExpansionClauseKind.PREFIX_QUERY));
                assertTrue(ambiguous.isSuccess());
                assertTrue(snapshot.acceptsPrefixCoverage(ambiguous));
                final org.egothor.kernel.query.execution.ExactBooleanExecutionResult hits =
                        new org.egothor.kernel.query.execution.PrefixScoringExecutor().execute(snapshot, ambiguous, 2,
                                org.egothor.kernel.api.scoring.ScoringOptions.tfIdf());
                assertEquals(2, hits.totalHits());
                assertEquals(0.0, hits.hits().getLast().score());
            }
        }
        final String[] mixed = new String[128];
        java.util.Arrays.setAll(mixed, i -> "alp" + i);
        mixed[0] += " b c d e f g h i j k l";
        try (ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan())) {
            addDocuments(kernel, mixed);
            try (ResidentQueryExecutionSnapshot snapshot = new ResidentQueryExecutionSnapshot(kernel.currentState().acquireSnapshot())) {
                final PrefixExpansionResult expansion = snapshot.expandPrefix(prefixRequest(PrefixExpansionOptions.defaults().withScoringMode(PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY)));
                assertTrue(snapshot.acceptsPrefixCoverage(expansion));
                final org.egothor.kernel.query.execution.ExactBooleanExecutionResult hits =
                        new org.egothor.kernel.query.execution.PrefixScoringExecutor().execute(snapshot, expansion, 128,
                                org.egothor.kernel.api.scoring.ScoringOptions.tfIdf());
                assertEquals(128, hits.totalHits());
                assertEquals(128, hits.hits().size());
                for (int i = 0; i < 128; i++) {
                    assertEquals(i, hits.hits().get(i).barrelId());
                    assertEquals(Math.log(128.0), hits.hits().get(i).score(), 1e-12);
                }
            }
        }
        try (ResidentTankerKernel kernel = queryStringKernel()) {
            addDocuments(kernel, "alpaint alpb alpc alpd alpe alpf alpg alph alpi alpj alpk alpl",
                    "alpaint", "alpainted", "other");
            final SearchOptions options = queryStringOptions().withScoringOptions(
                    org.egothor.kernel.api.scoring.ScoringOptions.tfIdf()).withPrefixExpansionOptions(
                    PrefixExpansionOptions.defaults().withScoringMode(PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY));
            final double[] reference = new double[4];
            for (final String prefix : List.of("alp*", "alpaint*")) {
                for (final SearchHit hit : kernel.search(prefix, 4, options).hits()) {
                    reference[(int) hit.barrelId()] += hit.score();
                }
            }
            for (final String text : List.of("alp* || alpaint*", "alpaint* || alp*")) {
                final SearchResult result = kernel.search(text, 4, options);
                assertEquals(3L, result.totalHits());
                for (final SearchHit hit : result.hits()) {
                    assertEquals(reference[(int) hit.barrelId()], hit.score(), 1e-12);
                }
            }
        }
        for (final int barrels : new int[] {1, 16, 128}) {
            for (final boolean dense : new boolean[] {false, true}) {
                final String[] docs = new String[barrels];
                java.util.Arrays.setAll(docs, i -> dense ? "alpsame alpsame alpshared" : "alp" + i + " alp" + i);
                try (ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan())) {
                    addDocuments(kernel, docs);
                    try (ResidentQueryExecutionSnapshot snapshot = new ResidentQueryExecutionSnapshot(kernel.currentState().acquireSnapshot())) {
                        assertEquals(barrels, snapshot.barrelCount());
                        for (final PrefixExpansionOptions options : List.of(PrefixExpansionOptions.defaults(),
                                PrefixExpansionOptions.firstN(3), PrefixExpansionOptions.globalIdfTopN(3))) {
                            final PrefixExpansionResult routed = snapshot.expandPrefix(prefixRequest(options));
                            final int size = routed.acceptedTermCount();
                            final PrefixExpansionDiagnostics diagnostic = routed.diagnostics().prefixExpansions().getFirst();
                            assertEquals(size, diagnostic.acceptedTermCount());
                            assertEquals(barrels, diagnostic.involvedBarrelCount());
                            assertEquals(0, diagnostic.ignoredDegradedBarrelCount());
                            assertEquals((dense ? 2 : barrels) - size, diagnostic.prunedTermCount());
                            final long[] highs = new long[size];
                            final long[] lows = new long[size];
                            for (int i = 0; i < size; i++) {
                                highs[i] = routed.termHashHigh(i);
                                lows[i] = routed.termHashLow(i);
                            }
                            final boolean[] participates = new boolean[barrels];
                            java.util.Arrays.fill(participates, true);
                            final PrefixExpansionResult reference = PrefixExpansionResult.success(FIELD_ID,
                                    routed.scoringMode(), size, highs, lows, participates, routed.diagnostics());
                            final org.egothor.kernel.query.execution.PrefixScoringExecutor executor =
                                    new org.egothor.kernel.query.execution.PrefixScoringExecutor();
                            for (final org.egothor.kernel.api.scoring.ScoringOptions scoring : List.of(
                                    org.egothor.kernel.api.scoring.ScoringOptions.tfIdf(),
                                    org.egothor.kernel.api.scoring.ScoringOptions.booleanFilter())) {
                                final org.egothor.kernel.query.execution.ExactBooleanExecutionResult expected =
                                        executor.execute(snapshot, reference, barrels, scoring);
                                final org.egothor.kernel.query.execution.ExactBooleanExecutionResult actual =
                                        executor.execute(snapshot, routed, barrels, scoring);
                                assertEquals(dense ? barrels : size, expected.totalHits());
                                assertEquals(expected.totalHits(), actual.totalHits());
                                for (int i = 0; i < expected.hits().size(); i++) {
                                    assertEquals(expected.hits().get(i).barrelId(), actual.hits().get(i).barrelId());
                                    assertEquals(0, actual.hits().get(i).localDocId());
                                    assertEquals(Double.doubleToRawLongBits(expected.hits().get(i).score()),
                                            Double.doubleToRawLongBits(actual.hits().get(i).score()));
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void perfP24MergesFirstNLexicons() {
        final ResidentPrefixSearcher searcher = new ResidentPrefixSearcher(128);
        final PrefixExpansionOptions options = PrefixExpansionOptions.firstN(3)
                .withAcceptedTermDisclosurePolicy(PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES);
        for (final int barrels : new int[] {1, 16, 128}) {
            for (int shape = 0; shape < 4; shape++) {
                final String[] docs = new String[barrels];
                final java.util.SortedSet<String> reference = new java.util.TreeSet<>();
                for (int b = 0; b < barrels; b++) {
                    final String local = "alp" + b;
                    docs[b] = switch (shape) {
                        case 0 -> local;
                        case 1 -> "alpsame";
                        case 2 -> "alpsame " + local;
                        default -> "beta";
                    };
                    for (final String token : docs[b].split(" ")) {
                        if (token.startsWith("alp")) {
                            reference.add(token);
                        }
                    }
                }
                try (ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan())) {
                    addDocuments(kernel, docs);
                    assertEquals(barrels, kernel.currentState().barrels().size());
                    final PrefixExpansionResult result = searcher.expandOnly(prefixRequest(options),
                            kernel.currentState(), 1024);
                    final PrefixExpansionDiagnostics diagnostic = result.diagnostics().prefixExpansions().getFirst();
                    assertTrue(diagnostic.totalMatchedTermCountAvailable());
                    assertEquals(reference.size(), diagnostic.totalMatchedTermCount());
                    assertEquals(Math.max(0, reference.size() - 3), diagnostic.prunedTermCount());
                    assertEquals(reference.stream().limit(3).toList(), diagnostic.acceptedTerms().stream()
                            .map(term -> new String(term.normalizedTerm(), StandardCharsets.UTF_8)).toList());
                }
            }
        }
        final PrefixExpansionResult degraded = searcher.expandOnly(prefixRequest(options.withDegradedExecutionPolicy(
                PrefixExpansionDegradedExecutionPolicy.ALLOW_OMIT_UNAVAILABLE_BARRELS)), mixedEvidenceState(), 1024);
        final PrefixExpansionDiagnostics diagnostic = degraded.diagnostics().prefixExpansions().getFirst();
        assertFalse(diagnostic.totalMatchedTermCountAvailable());
        assertEquals(1, diagnostic.ignoredDegradedBarrelCount());
        assertEquals(1, degraded.acceptedTermCount());
    }

    @Test
    void perfP33PreservesPrimaryAndCloseFailures() {
        for (final PrefixExpansionOptions mode : List.of(PrefixExpansionOptions.firstN(2),
                PrefixExpansionOptions.globalIdfTopN(2))) {
            try (ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan())) {
                addDocuments(kernel, "alpha", "alpine");
                for (int scenario = 0; scenario < 7; scenario++) {
                    final int fault = scenario;
                    final IOException read = new IOException("injected read");
                    final RuntimeException unexpected = new UnsupportedOperationException("unexpected read");
                    final RuntimeException closeUnchecked = new UnsupportedOperationException("unchecked close");
                    final IOException[] close = {new IOException("close zero"), new IOException("close one")};
                    final int[] opens = new int[2];
                    final int[] closes = new int[2];
                    final ResidentPrefixSearcher searcher = new ResidentPrefixSearcher(128, barrel -> {
                        final int ordinal = Math.toIntExact(barrel.barrelId());
                        opens[ordinal]++;
                        final ResidentLocalLexiconCursor actual =
                                org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidenceCursor.open(
                                        barrel.postingIndex());
                        return (ResidentLocalLexiconCursor) java.lang.reflect.Proxy.newProxyInstance(
                                actual.getClass().getClassLoader(), new Class<?>[] {ResidentLocalLexiconCursor.class},
                                (proxy, method, args) -> {
                                    if (fault >= 5 && ordinal == 1 && method.getName().equals("seekCeiling")) {
                                        if (fault == 6) {
                                            throw unexpected;
                                        }
                                        throw read;
                                    }
                                    if (fault == 0 && ordinal == 0 && method.getName().equals("next")
                                            || (fault == 2 || fault == 3) && ordinal == 1
                                                    && method.getName().equals("seekCeiling")) {
                                        throw read;
                                    }
                                    if (method.getName().equals("close")) {
                                        closes[ordinal]++;
                                        actual.close();
                                        if (fault >= 5 && ordinal == 1) {
                                            throw closeUnchecked;
                                        }
                                        if (fault < 3 || fault == 3 && ordinal == 1) {
                                            throw close[ordinal];
                                        }
                                        return null;
                                    }
                                    try {
                                        return method.invoke(actual, args);
                                    } catch (final java.lang.reflect.InvocationTargetException exception) {
                                        throw exception.getCause();
                                    }
                                });
                    });
                    final PrefixExpansionOptions selected = scenario == 3 ? mode.withDegradedExecutionPolicy(
                            PrefixExpansionDegradedExecutionPolicy.ALLOW_OMIT_UNAVAILABLE_BARRELS) : mode;
                    final SearchRequest request = new SearchRequest(prefix("alp"), 2, new SearchOptions(selected));
                    try (ResidentReaderSnapshot snapshot = kernel.currentState().acquireSnapshot()) {
                        if (scenario < 3) {
                            final Throwable failure = assertThrows(CorruptBarrelException.class, () ->
                                    searcher.search(request, snapshot, PrefixExpansionClauseKind.PREFIX_QUERY));
                            Throwable primary = failure;
                            while (primary.getCause() != null) {
                                primary = primary.getCause();
                            }
                            org.junit.jupiter.api.Assertions.assertSame(scenario == 1 ? close[0] : read, primary);
                            final List<Throwable> errors = new ArrayList<>();
                            collectFailures(failure, errors);
                            assertTrue(errors.contains(close[0]));
                            assertTrue(errors.contains(close[1]));
                            assertEquals(scenario == 2, errors.indexOf(close[1]) < errors.indexOf(close[0]));
                        } else if (scenario >= 5) {
                            final Throwable failure = assertThrows(RuntimeException.class, () ->
                                    searcher.search(request, snapshot, PrefixExpansionClauseKind.PREFIX_QUERY));
                            final List<Throwable> errors = new ArrayList<>();
                            collectFailures(failure, errors);
                            Throwable primary = failure;
                            while (primary.getCause() != null) {
                                primary = primary.getCause();
                            }
                            org.junit.jupiter.api.Assertions.assertSame(scenario == 5 ? read : unexpected, primary);
                            assertTrue(errors.contains(closeUnchecked));
                        } else {
                            assertEquals(scenario == 3 ? 1 : 2,
                                    searcher.search(request, snapshot, PrefixExpansionClauseKind.PREFIX_QUERY).totalHits());
                        }
                    }
                    assertArrayEquals(opens, closes);
                }
            }
        }
    }

    private static void collectFailures(final Throwable error, final List<Throwable> errors) {
        errors.add(error);
        if (error.getCause() != null) {
            collectFailures(error.getCause(), errors);
        }
        for (final Throwable suppressed : error.getSuppressed()) {
            collectFailures(suppressed, errors);
        }
    }

    @Test
    void perfP20SelectsTopTermsWithBoundedHeap() throws ReflectiveOperationException {
        final Class<?> type = Class.forName(ResidentPrefixSearcher.class.getName() + "$GlobalIdfTopNSelector");
        final java.lang.reflect.Constructor<?> create = type.getDeclaredConstructor(int.class);
        final java.lang.reflect.Method offer = type.getDeclaredMethod("offer", byte[].class, int.class, int.class,
                long.class, long.class, long.class);
        final java.lang.reflect.Method sort = type.getDeclaredMethod("sortBestFirst");
        final java.lang.reflect.Method read = type.getDeclaredMethod("termHashLow", int.class);
        for (final java.lang.reflect.AccessibleObject member : List.of(create, offer, sort, read)) {
            member.setAccessible(true);
        }
        for (final int count : new int[] {64, 1024, 4096}) {
            for (final int limit : new int[] {1, 16, 64}) {
                for (int distribution = 0; distribution < 3; distribution++) {
                    final Object selector = create.newInstance(limit);
                    final List<Integer> reference = new ArrayList<>();
                    final long[] frequencies = new long[count];
                    for (int i = 0; i < count; i++) {
                        frequencies[i] = distribution == 0 ? 1 : distribution == 1 ? i + 1L : count - i;
                        final byte[] term = {(byte) (i >>> 8), (byte) i};
                        offer.invoke(selector, term, 0, 2, 0L, (long) i, frequencies[i]);
                        reference.add(i);
                    }
                    reference.sort(java.util.Comparator.<Integer>comparingLong(i -> frequencies[i])
                            .thenComparingInt(Integer::intValue));
                    sort.invoke(selector);
                    for (int i = 0; i < limit; i++) {
                        assertEquals(reference.get(i).longValue(), read.invoke(selector, i));
                    }
                }
            }
        }
        try (ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan())) {
            addDocuments(kernel, "alpha alpine", "alpha");
            final SearchResult result = kernel.searchPrefixGlobalIdfTopN(prefix("alp"), 10, 1, 10);
            assertEquals(1, result.totalHits());
            assertEquals(0, result.hits().getFirst().barrelId());
        }
    }

    @Test
    void perfP03IndexesCanonicalBytes() throws ReflectiveOperationException {
        final Class<?> type = Class.forName(ResidentPrefixSearcher.class.getName() + "$ExpansionSet");
        final java.lang.reflect.Constructor<?> create = type.getDeclaredConstructors()[0];
        create.setAccessible(true);
        final Object set = create.newInstance(FIELD_ID, bytes("alp"), 1024, 1024, true, false, 3, null);
        final java.lang.reflect.Method observe = type.getDeclaredMethod("observe", int.class, ResidentLocalLexiconCursor.class);
        final java.lang.reflect.Method checkpoint = type.getDeclaredMethod("checkpoint");
        final java.lang.reflect.Method rollback = type.getDeclaredMethod("rollback", checkpoint.getReturnType());
        final java.lang.reflect.Method accepted = type.getDeclaredMethod("acceptedCount");
        for (final java.lang.reflect.AccessibleObject member : List.of(observe, checkpoint, rollback, accepted)) {
            member.setAccessible(true);
        }
        observe.invoke(set, 0, new TestLexiconCursor(new byte[][] {bytes("alp0")}, new long[] {1}, new long[] {1}));
        final Object point = checkpoint.invoke(set);
        for (int i = 1; i < 10; i++) {
            observe.invoke(set, 0, new TestLexiconCursor(new byte[][] {bytes("alp" + i)}, new long[] {2}, new long[] {i}));
        }
        final TestLexiconCursor bad = new TestLexiconCursor(new byte[][] {bytes("alp0")}, new long[] {3}, new long[] {1});
        assertTrue(assertThrows(java.lang.reflect.InvocationTargetException.class,
                () -> observe.invoke(set, 0, bad)).getCause() instanceof CorruptBarrelException);
        rollback.invoke(set, point);
        assertEquals(1, accepted.invoke(set));
        observe.invoke(set, 0, new TestLexiconCursor(new byte[][] {bytes("alp9")}, new long[] {3}, new long[] {9}));
        observe.invoke(set, 0, new TestLexiconCursor(new byte[][] {bytes("alpX")}, new long[] {2}, new long[] {9}));
        observe.invoke(set, 0, new TestLexiconCursor(new byte[][] {bytes("alp0")}, new long[] {1}, new long[] {1}));
        assertEquals(3, accepted.invoke(set));

        // Both canonical terms have the same 32-bit FNV-1a hash (0x60a8a9f3 before mixing).
        try (ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan())) {
            addDocuments(kernel, "alp553b21d0638 alp4ffd5326d70", "alp553b21d0638 alp4ffd5326d70");
            final ResidentPrefixSearcher searcher = new ResidentPrefixSearcher(128);
            for (final PrefixExpansionOptions options : List.of(PrefixExpansionOptions.defaults(),
                    PrefixExpansionOptions.firstN(2), PrefixExpansionOptions.globalIdfTopN(2))) {
                final PrefixExpansionResult result = searcher.expandOnly(prefixRequest(options),
                        kernel.currentState(), 2);
                assertEquals(PrefixExpansionStatus.SUCCESS, result.status());
                assertEquals(2, result.acceptedTermCount());
            }
            final PrefixExpansionResult ambiguous = searcher.expandOnly(prefixRequest(PrefixExpansionOptions.defaults()),
                    inconsistentHashState(), 1024);
            assertEquals(PrefixExpansionFailureReason.STRICT_COLLISION_AMBIGUITY, ambiguous.failureReason());
            assertEquals(0, ambiguous.acceptedTermCount());
        }
    }

    @Test
    void perfP27GrowsFromObservedTerms() {
        for (final int count : new int[] {0, 1, 1024, 1025}) {
            try (ResidentTankerKernel kernel = new ResidentTankerKernel(projectionPlan(), hash(),
                    IngestProfile.defaultProfile(), new ResidentBarrelConfig(2, 8192, 4096), prefixSchema(),
                    ResidentExactSearcher.DEFAULT_BATCH_SIZE)) {
                addDocuments(kernel, count == 0 ? "beta" : String.join(" ", generatedTerms("alp", count)));
                assertEquals(1, kernel.currentState().barrels().size());
                final ResidentPrefixSearcher searcher = new ResidentPrefixSearcher(128);
                for (int repeat = 0; repeat < 2; repeat++) {
                    final PrefixExpansionResult result = searcher.expandOnly(prefixRequest(PrefixExpansionOptions.defaults()),
                            kernel.currentState(), 1024);
                    if (count > 1024) {
                        assertEquals(PrefixExpansionFailureReason.EXPANSION_HARD_LIMIT_EXCEEDED, result.failureReason());
                        assertEquals(0, result.acceptedTermCount());
                    } else {
                        assertEquals(count, result.acceptedTermCount());
                        assertEquals(PrefixExpansionFailureReason.NONE, result.failureReason());
                    }
                }
            }
        }
    }

    @Test
    void prefixCapableFieldCountsMatchingTermsWithoutPostingExecution() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha alpine beta", "alphabet gamma");

        final ResidentPrefixExpansionPlan plan = kernel.planPrefixExpansion(prefix("alp"), HIGH_LIMIT);

        assertEquals(ResidentPrefixExpansionStatus.SUCCESS, plan.status());
        assertEquals(FIELD_ID, plan.fieldId());
        assertEquals(ANALYZER_ID, plan.analyzerId());
        assertArrayEquals(bytes("alp"), plan.normalizedPrefix());
        assertEquals(2, plan.involvedBarrelCount());
        assertEquals(2, plan.usableLexiconBarrelCount());
        assertEquals(2, plan.residentHeapLexiconBarrelCount());
        assertEquals(3L, plan.matchedTermCount());
    }

    @Test
    void prefixMissProducesZeroMatchesWithoutPostingExecution() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha beta");

        final ResidentPrefixExpansionPlan plan = kernel.planPrefixExpansion(prefix("zzz"), HIGH_LIMIT);

        assertEquals(ResidentPrefixExpansionStatus.SUCCESS, plan.status());
        assertEquals(1, plan.usableLexiconBarrelCount());
        assertEquals(0L, plan.matchedTermCount());
    }

    @Test
    void prefixPlanningIsUnchangedForExplicitPositionalFieldCapability() {
        final ResidentTankerKernel kernel = volatileKernel(prefixPositionalSchema(), projectionPlan());
        addDocuments(kernel, "alpha alpine beta", "alphabet gamma");

        final ResidentPrefixExpansionPlan plan = kernel.planPrefixExpansion(prefix("alp"), HIGH_LIMIT);
        final SearchResult exactResult = kernel.search(exactRequest("beta"));

        assertEquals(ResidentPrefixExpansionStatus.SUCCESS, plan.status());
        assertEquals(3L, plan.matchedTermCount());
        assertEquals(2, plan.usableLexiconBarrelCount());
        assertEquals(1L, exactResult.totalHits());
    }

    @Test
    void exactOnlyFieldFailsClosedForDirectPrefixPlanning() {
        final ResidentTankerKernel kernel = volatileKernel(exactOnlySchema(), projectionPlan());
        addDocuments(kernel, "alpha alpine");

        final ResidentPrefixExpansionPlan plan = kernel.planPrefixExpansion(prefix("alp"), HIGH_LIMIT);

        assertEquals(ResidentPrefixExpansionStatus.PREFIX_CAPABILITY_DISABLED, plan.status());
        assertEquals(0, plan.usableLexiconBarrelCount());
        assertEquals(0L, plan.matchedTermCount());
    }

    @Test
    void planningRespectsFieldAndAnalyzerScope() {
        final ResidentTankerKernel kernel = volatileKernel(twoFieldPrefixSchema(), twoFieldProjectionPlan());
        addDocuments(kernel, "alpha", "title:alpha");

        final ResidentPrefixExpansionPlan bodyPlan = kernel.planPrefixExpansion(prefix("alp"), HIGH_LIMIT);
        final ResidentPrefixExpansionPlan titlePlan = kernel.planPrefixExpansion(
                new PrefixQuery(TITLE_FIELD_ID, bytes("tit")),
                HIGH_LIMIT);

        assertEquals(1L, bodyPlan.matchedTermCount());
        assertEquals(1L, titlePlan.matchedTermCount());
        assertEquals(FIELD_ID, bodyPlan.fieldId());
        assertEquals(TITLE_FIELD_ID, titlePlan.fieldId());
    }

    @Test
    void hardPlanningGuardFailsClosedInsteadOfTruncatingSilently() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha alpine alphabet");

        final ResidentPrefixExpansionPlan plan = kernel.planPrefixExpansion(prefix("alp"), 1L);

        assertEquals(ResidentPrefixExpansionStatus.HARD_LIMIT_EXCEEDED, plan.status());
        assertEquals(2L, plan.matchedTermCount());
        assertTrue(plan.hardLimitExceeded());
    }

    @Test
    void publicSearchExecutesCompletePrefixQueryWithHiddenDiagnosticsByDefault() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine", "beta");

        final SearchResult result = kernel.search(new SearchRequest(prefix("alp"), 10));

        assertEquals(2L, result.totalHits());
        assertEquals(2, result.hits().size());
        assertEquals(0L, result.hits().get(0).barrelId());
        assertEquals(1L, result.hits().get(1).barrelId());
        final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
        assertEquals(PrefixExpansionClauseKind.PREFIX_QUERY, diagnostics.clauseKind());
        assertEquals(PrefixExpansionStrategy.COMPLETE, diagnostics.strategy());
        assertEquals(2, diagnostics.acceptedTermCount());
        assertEquals(0L, diagnostics.prunedTermCount());
        assertTrue(diagnostics.totalMatchedTermCountAvailable());
        assertEquals(2L, diagnostics.totalMatchedTermCount());
        assertEquals(PrefixAcceptedTermDisclosureStatus.HIDDEN_BY_POLICY, diagnostics.disclosureStatus());
        assertTrue(diagnostics.acceptedTerms().isEmpty());
        assertFalse(diagnostics.incompleteRecall());
    }

    @Test
    void publicPrefixSearchReturnsRequestedRankWindow() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, repeated("alphabet", 24));

        final SearchResult second = kernel.search(new SearchRequest(prefix("alp"), SearchWindow.of(11, 10)));
        final SearchResult beyondAvailable = kernel.search(new SearchRequest(prefix("alp"), SearchWindow.of(31, 10)));

        assertEquals(24L, second.totalHits());
        assertWindowMetadata(second, 10, 10);
        assertEquals(24L, beyondAvailable.totalHits());
        assertTrue(beyondAvailable.hits().isEmpty());
    }

    @Test
    void perfP21MaterializesOnlyPrefixWindow() throws IOException {
        final int count = 100_000;
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(count, 2L * count, 3));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(queryStringProjectionPlan(), hash(),
                IngestProfile.defaultProfile());
        for (int id = 0; id < count; id++) {
            assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(
                    document("doc-" + id, id < 96 ? "alpha rare" : "alpha other"))).status());
        }
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(assembler.seal(), queryStringPrefixSchema());
        ResidentPersistentFacadeBridge.publishEncodedBarrels(this.tempDir, 0L, -1L, 1L, List.of(
                new ResidentPersistentFacadeEncodedPublicationEntry(0L, 0L, index, new ResidentAllLiveDocs(count), true, false)),
                ResidentPersistentResourceBounds.defaults(), queryStringPersistentCompatibility(),
                ResidentG5DocIdCodecProfile.defaults(), ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(), false);
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, queryStringPersistentOptions());
                ResidentQueryExecutionSnapshot snapshot = new ResidentQueryExecutionSnapshot(kernel.currentState().acquireSnapshot())) {
            assertEquals(1, snapshot.barrelCount());
            for (int scenario = 0; scenario < 3; scenario++) {
                final String term = scenario == 0 ? "alp" : "rar";
                final int total = scenario == 0 ? count : 96;
                final SearchWindow window = scenario == 2 ? SearchWindow.of(91, 10) : SearchWindow.of(count, 1);
                final SearchOptions options = queryStringOptions().withWindow(window);
                final List<SearchResult> results = List.of(
                        kernel.search(new SearchRequest(prefix(term), window, options)),
                        kernel.search(new SearchRequest(wildcard(term + "*"), window, options)),
                        kernel.search(term + "*", options));
                for (final SearchResult result : results) {
                    assertEquals(total, result.totalHits());
                    assertEquals(Math.max(0, Math.min(window.maxHits(), total - window.zeroBasedStartIndex())),
                            result.hits().size());
                    assertEquals(1, onlyPrefixDiagnostics(result).acceptedTermCount());
                    for (int i = 0; i < result.hits().size(); i++) {
                        final SearchHit hit = result.hits().get(i);
                        assertEquals(window.zeroBasedStartIndex() + i, hit.localDocId());
                        assertEquals(0L, hit.barrelId());
                        assertEquals(Double.doubleToRawLongBits(results.getFirst().hits().get(i).score()),
                                Double.doubleToRawLongBits(hit.score()));
                    }
                }
            }
            final PrefixExpansionResult expansion = snapshot.expandPrefix(new PrefixExpansionRequest(FIELD_ID,
                    QUERY_STRING_ANALYZER_ID, bytes("rar"), PrefixExpansionOptions.defaults(), PrefixExpansionClauseKind.PREFIX_QUERY));
            final org.egothor.kernel.query.execution.ExactBooleanExecutionResult first =
                    new org.egothor.kernel.query.execution.PrefixScoringExecutor().execute(snapshot, expansion, 1,
                            queryStringOptions().scoringOptions());
            assertEquals(96, first.totalHits());
            assertEquals(0, first.hits().getFirst().localDocId());
        }
    }

    @Test
    void publicDirectTrailingWildcardSearchReturnsRequestedRankWindow() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, repeated("alphabet", 24));

        final SearchResult first = kernel.search(new SearchRequest(wildcard("alp*"), SearchWindow.of(1, 10)));
        final SearchResult second = kernel.search(new SearchRequest(wildcard("alp*"), SearchWindow.of(11, 10)));
        final SearchResult beyondAvailable = kernel.search(new SearchRequest(wildcard("alp*"), SearchWindow.of(31, 10)));

        assertEquals(24L, first.totalHits());
        assertWindowMetadata(first, 0, 10);
        assertEquals(24L, second.totalHits());
        assertWindowMetadata(second, 10, 10);
        assertEquals(24L, beyondAvailable.totalHits());
        assertTrue(beyondAvailable.hits().isEmpty());
    }

    @Test
    void publicQueryStringSearchExecutesPrefixBooleanShapes() {
        final ResidentTankerKernel kernel = queryStringKernel();
        addDocuments(kernel, "alpha beta gamma", "alpha", "beta", "gamma", "alpine");

        assertMetadata(queryStringSearch(kernel, "alp*", 10, queryStringOptions()), "doc-0", "doc-1", "doc-4");
        assertMetadata(queryStringSearch(kernel, "body:alp*", 10, queryStringOptions()), "doc-0", "doc-1", "doc-4");
        assertMetadata(queryStringSearch(kernel, "+alp*", 10, queryStringOptions()), "doc-0", "doc-1", "doc-4");
        assertMetadata(queryStringSearch(kernel, "alp* beta", 10, queryStringOptions()), "doc-0");
        assertMetadata(queryStringSearch(kernel, "alpha && bet*", 10, queryStringOptions()), "doc-0");
        assertMetadata(queryStringSearch(kernel, "alp* || beta", 10, queryStringOptions()), "doc-2", "doc-0", "doc-1", "doc-4");
        assertMetadata(queryStringSearch(kernel, "alpha -bet*", 10, queryStringOptions()), "doc-1");
        assertMetadata(queryStringSearch(kernel, "alpha && !bet*", 10, queryStringOptions()), "doc-1");
        assertMetadata(queryStringSearch(kernel, "(alp* || beta) gamma", 10, queryStringOptions()), "doc-0");
        assertMetadata(queryStringSearch(kernel, "(alpha -bet*) || gamma", 10, queryStringOptions()), "doc-1", "doc-3", "doc-0");
        assertMetadata(queryStringSearch(kernel, "gamma && !(alp* || beta)", 10, queryStringOptions()), "doc-3");
        assertMetadata(queryStringSearch(kernel, "body:(alp* beta)", 10, queryStringOptions()), "doc-0");
        assertMetadata(queryStringSearch(kernel, "body:(alp* || beta)", 10, queryStringOptions()), "doc-2", "doc-0", "doc-1", "doc-4");
    }

    @Test
    void persistentExactConjunctionPreservesScoresAcrossG5CodecsAndSkipLevels() throws IOException {
        final String[] bodies = repeated("alpha beta", 8);
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrelWithProjection(queryStringProjectionPlan(), bodies), queryStringPrefixSchema());
        SearchResult reference = null;
        for (final ResidentG5DocIdPageCodec codec : ResidentG5DocIdPageCodec.values()) {
            for (int skipLevels = 0; skipLevels <= ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT; skipLevels++) {
                final Path root = this.tempDir.resolve(codec.name() + "-skip-" + skipLevels);
                java.nio.file.Files.createDirectories(root);
                final ResidentSkipDirectoryProfile skipProfile = switch (skipLevels) {
                    case 0 -> ResidentSkipDirectoryProfile.disabled();
                    case 1 -> ResidentSkipDirectoryProfile.of(2);
                    case 2 -> ResidentSkipDirectoryProfile.of(2, 2);
                    case 3 -> ResidentSkipDirectoryProfile.of(2, 2, 2);
                    default -> throw new IllegalStateException("Unsupported test skip level count.");
                };
                final ResidentG5DocIdCodecProfile codecProfile = ResidentG5DocIdCodecProfile.of(codec);
                ResidentPersistentFacadeBridge.publishEncodedBarrels(
                        root,
                        0L,
                        -1L,
                        1L,
                        List.of(new ResidentPersistentFacadeEncodedPublicationEntry(
                                0L, 0L, index, new ResidentAllLiveDocs(bodies.length), true, false)),
                        ResidentPersistentResourceBounds.defaults(),
                        queryStringPersistentCompatibility(),
                        codecProfile,
                        skipProfile,
                        ResidentG5PositionProfile.defaults(),
                        false);
                try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(
                        root,
                        queryStringPersistentOptions()
                                .withG5DocIdCodecProfile(codecProfile)
                                .withSkipDirectoryProfile(skipProfile))) {
                    final SearchResult actual = queryStringSearch(reopened, "alpha && beta", 8, queryStringOptions());
                    assertEquals(8L, actual.totalHits());
                    assertEquals(8, actual.hits().size());
                    if (reference == null) {
                        reference = actual;
                    } else {
                        for (int indexOfHit = 0; indexOfHit < reference.hits().size(); indexOfHit++) {
                            assertEquals(reference.hits().get(indexOfHit).localDocId(),
                                    actual.hits().get(indexOfHit).localDocId());
                            assertEquals(reference.hits().get(indexOfHit).score(),
                                    actual.hits().get(indexOfHit).score());
                        }
                    }
                }
            }
        }
    }

    @Test
    void publicQueryStringPrefixSearchExposesG9DiagnosticsAndScores() {
        final ResidentTankerKernel kernel = queryStringKernel();
        addDocuments(kernel, "alpha alpha", "alpine", "beta");
        final SearchOptions options = queryStringOptions().withPrefixExpansionOptions(PrefixExpansionOptions.defaults()
                .withAcceptedTermDisclosurePolicy(PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES));

        final SearchResult result = queryStringSearch(kernel, "alp*", 1, options);

        assertEquals(2L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertEquals("doc-1", result.hits().getFirst().metadata().utf8Text());
        assertTrue(Double.isFinite(result.hits().getFirst().score()));
        assertTrue(result.hits().getFirst().score() < 0.0D);
        final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
        assertEquals(PrefixExpansionClauseKind.PREFIX_QUERY, diagnostics.clauseKind());
        assertEquals(PrefixAcceptedTermDisclosureStatus.EXPOSED, diagnostics.disclosureStatus());
        assertTrue(containsAcceptedTerm(diagnostics, "alpha"));
        assertTrue(containsAcceptedTerm(diagnostics, "alpine"));
    }

    @Test
    void publicQueryStringPrefixSearchFailsClosedOnHardExpansionLimit() {
        final ResidentTankerKernel kernel = queryStringKernel();
        addDocuments(kernel, generatedTerms("alp", ResidentPrefixSearcher.HARD_MAX_EXPANDED_TERMS + 1));

        final UnsupportedQueryException exception = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search("alp*", 10, queryStringOptions()));

        final PrefixExpansionDiagnostics diagnostics = exception.diagnostics().prefixExpansions().get(0);
        assertEquals(PrefixExpansionFailureReason.EXPANSION_HARD_LIMIT_EXCEEDED, diagnostics.failureReason());
        assertTrue(diagnostics.hardLimitReached());
        assertFalse(diagnostics.incompleteRecall());
    }

    @Test
    void publicQueryStringPositiveDegradedPrefixReportsIncompleteRecall() {
        final ResidentTankerKernel kernel = volatileKernel(queryStringPrefixSchema(), noEvidenceQueryStringProjectionPlan());
        addDocuments(kernel, "alpha", "alpine");
        final SearchOptions options = queryStringOptions().withPrefixExpansionOptions(PrefixExpansionOptions.defaults()
                .withDegradedExecutionPolicy(PrefixExpansionDegradedExecutionPolicy.ALLOW_OMIT_UNAVAILABLE_BARRELS));

        final SearchResult result = queryStringSearch(kernel, "alp*", 10, options);

        assertEquals(0L, result.totalHits());
        final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
        assertTrue(diagnostics.incompleteRecall());
        assertEquals(diagnostics.involvedBarrelCount(), diagnostics.ignoredDegradedBarrelCount());
        assertEquals(0, diagnostics.usableLexiconBarrelCount());
    }

    @Test
    void publicQueryStringNegativeDegradedPrefixFailsClosed() {
        final ResidentTankerKernel kernel = volatileKernel(queryStringPrefixSchema(), noEvidenceQueryStringProjectionPlan());
        addDocuments(kernel, "alpha");
        final SearchOptions options = queryStringOptions().withPrefixExpansionOptions(PrefixExpansionOptions.defaults()
                .withDegradedExecutionPolicy(PrefixExpansionDegradedExecutionPolicy.ALLOW_OMIT_UNAVAILABLE_BARRELS));

        final UnsupportedQueryException exception = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search("alpha -alp*", 10, options));

        assertQueryDiagnostic(exception, SearchQueryDiagnosticCode.NEGATIVE_PREFIX_DEGRADED_UNSUPPORTED);
        final PrefixExpansionDiagnostics diagnostics = exception.diagnostics().prefixExpansions().get(0);
        assertTrue(diagnostics.incompleteRecall());
    }

    @Test
    void persistentReopenSupportsPublicQueryStringPrefixSearch() throws IOException {
        prepareQueryStringMandatoryPersistentStorage("alpha alpine beta");

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(
                this.tempDir,
                queryStringPersistentOptions())) {
            final SearchResult result = reopened.search("alp*", 10, queryStringOptions());

            assertEquals(1L, result.totalHits());
            final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
            assertEquals(PrefixExpansionStrategy.COMPLETE, diagnostics.strategy());
            assertEquals(2, diagnostics.acceptedTermCount());
            assertFalse(diagnostics.incompleteRecall());
        }
    }

    @Test
    void publicQueryStringPrefixSearchRejectsUnsafeShapes() {
        final ResidentTankerKernel kernel = queryStringKernel();
        addDocuments(kernel, "alpha", "beta");

        assertQueryStringFailure(kernel, "-alp*", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
        assertQueryStringFailure(kernel, "!alp*", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
        assertQueryStringFailure(kernel, "alpha || !bet*", SearchQueryDiagnosticCode.OR_BRANCH_WITHOUT_POSITIVE_ANCHOR);
        assertQueryStringFailure(kernel, "!(alp* || beta)", SearchQueryDiagnosticCode.COMPLEMENT_ROOT_UNSUPPORTED);
        assertQueryStringFailure(kernel, "\"alpha beta\"", SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NON_POSITIONAL_FIELD);
        assertQueryStringFailure(kernel, "[alpha 3 beta]", SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NON_POSITIONAL_FIELD);
        assertQueryStringFailure(kernel, "alp*bet", SearchQueryDiagnosticCode.PARSER_FAILURE);
    }

    @Test
    void acceptedExpandedTermsAreExposedOnlyWhenRequested() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine", "beta");
        final PrefixExpansionOptions options = PrefixExpansionOptions.defaults()
                .withAcceptedTermDisclosurePolicy(PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES);
        final SearchOptions searchOptions = new SearchOptions(options);

        final SearchResult result = kernel.search(new SearchRequest(prefix("alp"), 10, searchOptions));

        final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
        assertEquals(PrefixAcceptedTermDisclosureStatus.EXPOSED, diagnostics.disclosureStatus());
        assertEquals(2, diagnostics.acceptedTerms().size());
        assertTrue(containsAcceptedTerm(diagnostics, "alpha"));
        assertTrue(containsAcceptedTerm(diagnostics, "alpine"));
    }

    @Test
    void publicQueryStringTrailingWildcardSearchReturnsRequestedRankWindow() {
        final ResidentTankerKernel kernel = queryStringKernel();
        addDocuments(kernel, repeated("alphabet", 24));

        final SearchResult second = kernel.search(
                "alp*",
                queryStringOptions().withWindow(SearchWindow.of(11, 10)));

        assertEquals(24L, second.totalHits());
        assertWindowMetadata(second, 10, 10);
    }

    @Test
    void hashOnlyDisclosureSuppressesAcceptedTermBytes() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine");
        final PrefixExpansionOptions options = PrefixExpansionOptions.defaults()
                .withAcceptedTermDisclosurePolicy(PrefixAcceptedTermDisclosurePolicy.HASH_ONLY);
        final SearchOptions searchOptions = new SearchOptions(options);

        final SearchResult result = kernel.search(new SearchRequest(prefix("alp"), 10, searchOptions));

        final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
        assertEquals(PrefixAcceptedTermDisclosureStatus.HIDDEN_BY_HASH_ONLY, diagnostics.disclosureStatus());
        assertEquals(2, diagnostics.acceptedTermCount());
        assertTrue(diagnostics.acceptedTerms().isEmpty());
    }

    @Test
    void prefixExpansionPortReturnsPrimitiveIdentitiesAndBarrelParticipation() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine", "beta");

        final PrefixExpansionResult result = expandViaSnapshot(kernel, prefixRequest(PrefixExpansionOptions.defaults()));

        assertEquals(PrefixExpansionStatus.SUCCESS, result.status());
        assertEquals(FIELD_ID, result.fieldId());
        assertEquals(PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES, result.scoringMode());
        assertEquals(2, result.acceptedTermCount());
        assertTrue(containsPrimitiveTerm(result, "alpha"));
        assertTrue(containsPrimitiveTerm(result, "alpine"));
        assertEquals(3, result.barrelCount());
        assertTrue(result.barrelParticipates(0));
        assertTrue(result.barrelParticipates(1));
        assertFalse(result.barrelParticipates(2));
        final PrefixExpansionDiagnostics diagnostics = result.diagnostics().prefixExpansions().get(0);
        assertEquals(PrefixAcceptedTermDisclosureStatus.HIDDEN_BY_POLICY, diagnostics.disclosureStatus());
        assertTrue(diagnostics.acceptedTerms().isEmpty());
    }

    @Test
    void residentSnapshotExposesExplicitPrefixExpansionContext() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");
        final ResidentReaderSnapshot snapshot = kernel.currentState().acquireSnapshot();

        try (ResidentQueryExecutionSnapshot executionSnapshot = new ResidentQueryExecutionSnapshot(snapshot)) {
            final PrefixExpansionContext context = executionSnapshot;
            final PrefixExpansionResult result = context.expandPrefix(prefixRequest(PrefixExpansionOptions.defaults()));

            assertEquals(1, context.barrelCount());
            assertEquals(PrefixExpansionStatus.SUCCESS, result.status());
            assertEquals(1, result.acceptedTermCount());
            assertTrue(containsPrimitiveTerm(result, "alpha"));
        }
    }

    @Test
    void residentPrefixNormalizerProducesOneCanonicalPrefixUnderTargetAnalyzer() {
        final org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor analyzer = runtimeAnalyzerDescriptor();

        final PrefixNormalizationResult result = new ResidentPrefixNormalizer(new ResidentQueryAnalyzers()).normalizePrefix(
                new PrefixNormalizationRequest(
                        FIELD_ID,
                        FIELD_NAME,
                        analyzer,
                        "alp"));

        assertEquals(PrefixNormalizationStatus.SUCCESS, result.status());
        assertEquals(analyzer.analyzerId(), result.analyzerId());
        assertArrayEquals(bytes("alp"), result.canonicalPrefixBytes());
    }

    @Test
    void residentPrefixNormalizerFailsClosedForMultipleOutputs() {
        final org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor analyzer = runtimeAnalyzerDescriptor();

        final PrefixNormalizationResult result = new ResidentPrefixNormalizer(new ResidentQueryAnalyzers()).normalizePrefix(
                new PrefixNormalizationRequest(
                        FIELD_ID,
                        FIELD_NAME,
                        analyzer,
                        "alpha beta"));

        assertEquals(PrefixNormalizationStatus.MULTIPLE_TERMS, result.status());
        assertEquals(analyzer.analyzerId(), result.analyzerId());
        assertEquals(0, result.canonicalPrefixBytes().length);
    }

    @Test
    void residentPrefixNormalizerFailsClosedForZeroOutputs() {
        final org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor analyzer = runtimeAnalyzerDescriptor();

        final PrefixNormalizationResult result = new ResidentPrefixNormalizer(new ResidentQueryAnalyzers()).normalizePrefix(
                new PrefixNormalizationRequest(
                        FIELD_ID,
                        FIELD_NAME,
                        analyzer,
                        " "));

        assertEquals(PrefixNormalizationStatus.ZERO_TERMS, result.status());
        assertEquals(analyzer.analyzerId(), result.analyzerId());
        assertEquals(0, result.canonicalPrefixBytes().length);
    }

    @Test
    void prefixExpansionPortFailsClosedForFieldWithoutPrefixCapability() {
        final ResidentTankerKernel kernel = volatileKernel(exactOnlySchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        final PrefixExpansionResult result = expandViaSnapshot(kernel, prefixRequest(PrefixExpansionOptions.defaults()));

        assertEquals(PrefixExpansionStatus.FAILED, result.status());
        assertEquals(PrefixExpansionFailureReason.PREFIX_CAPABILITY_DISABLED, result.failureReason());
        assertEquals(0, result.acceptedTermCount());
        assertFalse(result.diagnostics().prefixExpansions().isEmpty());
    }

    @Test
    void prefixExpansionPortPreservesHardLimitFailureBeforePostingExecution() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha alpine alphabet");
        final ResidentPrefixSearcher searcher = new ResidentPrefixSearcher(ResidentExactSearcher.DEFAULT_BATCH_SIZE);

        final PrefixExpansionResult result = searcher.expandOnly(
                prefixRequest(PrefixExpansionOptions.defaults()),
                kernel.currentState(),
                1);

        assertEquals(PrefixExpansionStatus.FAILED, result.status());
        assertEquals(PrefixExpansionFailureReason.EXPANSION_HARD_LIMIT_EXCEEDED, result.failureReason());
        assertEquals(0, result.acceptedTermCount());
        final PrefixExpansionDiagnostics diagnostics = result.diagnostics().prefixExpansions().get(0);
        assertTrue(diagnostics.hardLimitReached());
        assertFalse(diagnostics.incompleteRecall());
    }

    @Test
    void prefixExpansionPortFailsClosedForUnavailableLexiconByDefault() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), noEvidenceProjectionPlan());
        addDocuments(kernel, "alpha");

        final PrefixExpansionResult result = expandViaSnapshot(kernel, prefixRequest(PrefixExpansionOptions.defaults()));

        assertEquals(PrefixExpansionStatus.FAILED, result.status());
        assertEquals(PrefixExpansionFailureReason.MISSING_REQUIRED_LEXICON, result.failureReason());
        assertEquals(0, result.acceptedTermCount());
        final PrefixExpansionDiagnostics diagnostics = result.diagnostics().prefixExpansions().get(0);
        assertEquals(PrefixExpansionFailureReason.MISSING_REQUIRED_LEXICON, diagnostics.failureReason());
        assertFalse(diagnostics.incompleteRecall());
    }

    @Test
    void prefixExpansionPortReportsExplicitDegradedOmissionWhenDiagnosticsDisabled() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), noEvidenceProjectionPlan());
        addDocuments(kernel, "alpha", "alpine");
        final PrefixExpansionOptions options = PrefixExpansionOptions.defaults()
                .withDiagnosticsEnabled(false)
                .withAcceptedTermDisclosurePolicy(PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES)
                .withDegradedExecutionPolicy(PrefixExpansionDegradedExecutionPolicy.ALLOW_OMIT_UNAVAILABLE_BARRELS);

        final PrefixExpansionResult result = expandViaSnapshot(kernel, prefixRequest(options));

        assertEquals(PrefixExpansionStatus.SUCCESS, result.status());
        assertEquals(0, result.acceptedTermCount());
        assertEquals(2, result.barrelCount());
        assertFalse(result.barrelParticipates(0));
        assertFalse(result.barrelParticipates(1));
        final PrefixExpansionDiagnostics diagnostics = result.diagnostics().prefixExpansions().get(0);
        assertTrue(diagnostics.incompleteRecall());
        assertEquals(diagnostics.involvedBarrelCount(), diagnostics.ignoredDegradedBarrelCount());
        assertEquals(PrefixAcceptedTermDisclosureStatus.NOT_REQUESTED, diagnostics.disclosureStatus());
        assertTrue(diagnostics.acceptedTerms().isEmpty());
    }

    @Test
    void prefixExpansionPortDisclosureChangesDiagnosticsOnly() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine");
        final PrefixExpansionOptions options = PrefixExpansionOptions.defaults()
                .withAcceptedTermDisclosurePolicy(PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES);

        final PrefixExpansionResult result = expandViaSnapshot(kernel, prefixRequest(options));

        assertEquals(PrefixExpansionStatus.SUCCESS, result.status());
        assertEquals(2, result.acceptedTermCount());
        assertTrue(containsPrimitiveTerm(result, "alpha"));
        assertTrue(containsPrimitiveTerm(result, "alpine"));
        final PrefixExpansionDiagnostics diagnostics = result.diagnostics().prefixExpansions().get(0);
        assertEquals(PrefixAcceptedTermDisclosureStatus.EXPOSED, diagnostics.disclosureStatus());
        assertEquals(2, diagnostics.acceptedTerms().size());
        assertTrue(containsAcceptedTerm(diagnostics, "alpha"));
        assertTrue(containsAcceptedTerm(diagnostics, "alpine"));
    }

    @Test
    void scoringModesAreExplicitAndDistinctForG9PrefixScoring() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha alpine alpha", "alpha", "alpine");
        final PrefixExpansionOptions independentOptions = PrefixExpansionOptions.defaults()
                .withScoringMode(PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY);
        final PrefixExpansionOptions mergedOptions = PrefixExpansionOptions.defaults()
                .withScoringMode(PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES);
        final SearchOptions independentSearchOptions = new SearchOptions(independentOptions);
        final SearchOptions mergedSearchOptions = new SearchOptions(mergedOptions);

        final SearchResult independentResult = kernel.search(new SearchRequest(
                prefix("alp"),
                10,
                independentSearchOptions));
        final SearchResult mergedResult = kernel.search(new SearchRequest(
                prefix("alp"),
                10,
                mergedSearchOptions));

        assertEquals(
                PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES,
                PrefixExpansionOptions.defaults().scoringMode());
        assertEquals(3L, independentResult.totalHits());
        assertEquals(3L, mergedResult.totalHits());
        assertNotEquals(scoreForLocalDoc(independentResult, 0), scoreForLocalDoc(mergedResult, 0));
    }

    @Test
    void diagnosticsAndDisclosureDoNotChangePrefixScoresOrOrdering() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha alpine", "alpha", "alpine");
        final SearchResult baseline = kernel.search(new SearchRequest(prefix("alp"), 10));
        final SearchOptions diagnosticsDisabledOptions = new SearchOptions(
                PrefixExpansionOptions.defaults().withDiagnosticsEnabled(false));
        final SearchOptions disclosureEnabledOptions = new SearchOptions(
                PrefixExpansionOptions.defaults().withAcceptedTermDisclosurePolicy(
                        PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES));
        final SearchResult diagnosticsDisabled = kernel.search(new SearchRequest(
                prefix("alp"),
                10,
                diagnosticsDisabledOptions));
        final SearchResult disclosureEnabled = kernel.search(new SearchRequest(
                prefix("alp"),
                10,
                disclosureEnabledOptions));

        assertSameSearchResult(baseline, diagnosticsDisabled);
        assertSameSearchResult(baseline, disclosureEnabled);
        assertTrue(diagnosticsDisabled.diagnostics().prefixExpansions().isEmpty());
        assertQueryDiagnostic(diagnosticsDisabled, SearchQueryDiagnosticCode.PREFIX_MERGED_FREQUENCY_DF_ESTIMATED);
        assertEquals(PrefixAcceptedTermDisclosureStatus.EXPOSED,
                onlyPrefixDiagnostics(disclosureEnabled).disclosureStatus());
    }

    @Test
    void firstNPublicDiagnosticsReportLimitAndPruning() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine", "alphabet");
        final SearchOptions searchOptions = new SearchOptions(PrefixExpansionOptions.firstN(1));

        final SearchResult result = kernel.search(new SearchRequest(
                prefix("alp"),
                10,
                searchOptions));

        final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
        assertEquals(PrefixExpansionStrategy.FIRST_N, diagnostics.strategy());
        assertEquals(1, diagnostics.requestedExpansionLimit());
        assertEquals(1, diagnostics.acceptedTermCount());
        assertTrue(diagnostics.pruningOccurred());
        assertEquals(2L, diagnostics.prunedTermCount());
        assertTrue(diagnostics.totalMatchedTermCountAvailable());
        assertEquals(3L, diagnostics.totalMatchedTermCount());
    }

    @Test
    void firstNPublicDiagnosticsReportExactMatchedCountWhenLimitDoesNotPrune() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine");

        final SearchResult result = kernel.search(new SearchRequest(
                prefix("alp"),
                10,
                new SearchOptions(PrefixExpansionOptions.firstN(4))));

        final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
        assertEquals(PrefixExpansionStrategy.FIRST_N, diagnostics.strategy());
        assertEquals(2, diagnostics.acceptedTermCount());
        assertFalse(diagnostics.pruningOccurred());
        assertEquals(0L, diagnostics.prunedTermCount());
        assertTrue(diagnostics.totalMatchedTermCountAvailable());
        assertEquals(2L, diagnostics.totalMatchedTermCount());
    }

    @Test
    void firstNPublicDiagnosticsReportExactMatchedCountWhenLimitEqualsMatchCount() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine");

        final SearchResult result = kernel.search(new SearchRequest(
                prefix("alp"),
                10,
                new SearchOptions(PrefixExpansionOptions.firstN(2))));

        final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
        assertEquals(2, diagnostics.acceptedTermCount());
        assertFalse(diagnostics.pruningOccurred());
        assertEquals(0L, diagnostics.prunedTermCount());
        assertTrue(diagnostics.totalMatchedTermCountAvailable());
        assertEquals(2L, diagnostics.totalMatchedTermCount());
    }

    @Test
    void firstNRejectsSameCanonicalTermBytesWithInconsistentHashes() {
        final ResidentManifestState state = inconsistentHashState();
        final ResidentPrefixSearcher searcher = new ResidentPrefixSearcher(ResidentExactSearcher.DEFAULT_BATCH_SIZE);

        try (ResidentReaderSnapshot snapshot = state.acquireSnapshot()) {
            assertThrows(
                    CorruptBarrelException.class,
                    () -> searcher.search(
                            new SearchRequest(
                                    prefix("alp"),
                                    10,
                                    new SearchOptions(PrefixExpansionOptions.firstN(1))),
                            snapshot,
                            PrefixExpansionClauseKind.PREFIX_QUERY));
        }
    }

    @Test
    void firstNAdvanceRejectsAdjacentSameCanonicalBytesWithInconsistentHashes() {
        final byte[] alpha = bytes("alpha");
        final TestLexiconCursor cursor = new TestLexiconCursor(
                new byte[][] {alpha, alpha},
                new long[] {11L, 11L},
                new long[] {13L, 17L});

        try (ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan())) {
            addDocuments(kernel, "alpha");
            final ResidentPrefixSearcher searcher = new ResidentPrefixSearcher(128, ignored -> cursor);
            final PrefixExpansionResult result = searcher.expandOnly(prefixRequest(PrefixExpansionOptions.firstN(1)),
                    kernel.currentState(), 1);
            assertEquals(PrefixExpansionFailureReason.STRICT_COLLISION_AMBIGUITY, result.failureReason());
        }
    }

    @Test
    void firstNRejectsPrunedTermSharingAcceptedHashWithDifferentBytes() {
        final ResidentManifestState state = firstNPrunedHashCollisionState();
        final ResidentPrefixSearcher searcher = new ResidentPrefixSearcher(ResidentExactSearcher.DEFAULT_BATCH_SIZE);

        try (ResidentReaderSnapshot snapshot = state.acquireSnapshot()) {
            assertThrows(
                    CorruptBarrelException.class,
                    () -> searcher.search(
                            new SearchRequest(
                                    prefix("alp"),
                                    10,
                                    new SearchOptions(PrefixExpansionOptions.firstN(1))),
                            snapshot,
                            PrefixExpansionClauseKind.PREFIX_QUERY));
        }
    }

    @Test
    void globalIdfTopNPublicDiagnosticsReportStrategyAndPruning() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha alpha", "alpine", "alphabet");

        final SearchResult result = kernel.search(new SearchRequest(
                prefix("alp"),
                10,
                new SearchOptions(PrefixExpansionOptions.globalIdfTopN(1))));

        final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
        assertEquals(PrefixExpansionStrategy.GLOBAL_IDF_TOP_N, diagnostics.strategy());
        assertEquals(1, diagnostics.requestedExpansionLimit());
        assertEquals(1, diagnostics.acceptedTermCount());
        assertTrue(diagnostics.totalMatchedTermCountAvailable());
        assertTrue(diagnostics.totalMatchedTermCount() >= diagnostics.acceptedTermCount());
        assertTrue(diagnostics.pruningOccurred());
    }

    @Test
    void exactQuerySearchResultHasNoPrefixDiagnostics() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        final SearchResult result = kernel.search(exactRequest("alpha"));

        assertEquals(1L, result.totalHits());
        assertTrue(result.diagnostics().prefixExpansions().isEmpty());
    }

    @Test
    void exactQueryResultsAreUnchangedByPrefixOptions() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha alpha", "alpha", "alpine");
        final SearchResult baseline = kernel.search(exactRequest("alpha"));
        final PrefixExpansionOptions options = PrefixExpansionOptions.defaults()
                .withScoringMode(PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY)
                .withAcceptedTermDisclosurePolicy(PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES);

        final SearchResult withPrefixOptions = kernel.search(new SearchRequest(
                exact("alpha"),
                10,
                new SearchOptions(options)));

        assertSameSearchResult(baseline, withPrefixOptions);
        assertTrue(withPrefixOptions.diagnostics().isEmpty());
    }

    @Test
    void publicDiagnosticsObjectsDefensivelyCopyMutableInputs() {
        final byte[] normalizedPrefix = bytes("alp");
        final byte[] normalizedTerm = bytes("alpha");
        final PrefixExpandedTerm expandedTerm = new PrefixExpandedTerm(
                hash().hash(ANALYZER_ID, normalizedTerm, 0, normalizedTerm.length),
                normalizedTerm);
        final ArrayList<PrefixExpandedTerm> acceptedTerms = new ArrayList<>();
        acceptedTerms.add(expandedTerm);

        final PrefixExpansionDiagnostics prefixDiagnostics = new PrefixExpansionDiagnostics(
                PrefixExpansionClauseKind.PREFIX_QUERY,
                FIELD_ID,
                normalizedPrefix,
                PrefixExpansionStrategy.COMPLETE,
                0,
                1,
                0L,
                1L,
                true,
                false,
                false,
                1,
                1,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                false,
                PrefixAcceptedTermDisclosureStatus.EXPOSED,
                acceptedTerms,
                PrefixExpansionFailureReason.NONE);
        final SearchDiagnostics diagnostics = new SearchDiagnostics(List.of(prefixDiagnostics));
        normalizedPrefix[0] = (byte) 'z';
        normalizedTerm[0] = (byte) 'z';
        acceptedTerms.clear();

        assertArrayEquals(bytes("alp"), prefixDiagnostics.normalizedPrefix());
        assertArrayEquals(bytes("alpha"), prefixDiagnostics.acceptedTerms().get(0).normalizedTerm());
        assertEquals(1, diagnostics.prefixExpansions().size());
        assertThrows(UnsupportedOperationException.class, () -> diagnostics.prefixExpansions().clear());
        assertThrows(UnsupportedOperationException.class, () -> prefixDiagnostics.acceptedTerms().clear());
    }

    @Test
    void trailingWildcardDiagnosticsIdentifyPrefixTranslation() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "beta");

        final SearchResult result = kernel.search(new SearchRequest(wildcard("alp*"), 10));

        final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
        assertEquals(PrefixExpansionClauseKind.WILDCARD_TRAILING_PREFIX, diagnostics.clauseKind());
        assertArrayEquals(bytes("alp"), diagnostics.normalizedPrefix());
        assertEquals(1, diagnostics.acceptedTermCount());
    }

    @Test
    void unsupportedWildcardFailureCarriesSafeDiagnostics() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        final UnsupportedQueryException exception = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(new SearchRequest(wildcard("al*a"), 10)));

        final PrefixExpansionDiagnostics diagnostics = exception.diagnostics().prefixExpansions().get(0);
        assertEquals(PrefixExpansionClauseKind.WILDCARD_UNSUPPORTED, diagnostics.clauseKind());
        assertEquals(PrefixExpansionFailureReason.UNSUPPORTED_WILDCARD_SHAPE, diagnostics.failureReason());
        assertTrue(diagnostics.acceptedTerms().isEmpty());
    }

    @Test
    void explicitDegradedExecutionOmitsUnavailableLexiconBarrels() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), noEvidenceProjectionPlan());
        addDocuments(kernel, "alpha", "alpine");
        final PrefixExpansionOptions options = PrefixExpansionOptions.defaults()
                .withDegradedExecutionPolicy(PrefixExpansionDegradedExecutionPolicy.ALLOW_OMIT_UNAVAILABLE_BARRELS);

        final SearchResult result = kernel.search(new SearchRequest(prefix("alp"), 10, new SearchOptions(options)));

        final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
        assertEquals(0L, result.totalHits());
        assertTrue(diagnostics.incompleteRecall());
        assertEquals(diagnostics.involvedBarrelCount(), diagnostics.ignoredDegradedBarrelCount());
        assertEquals(0, diagnostics.usableLexiconBarrelCount());
    }

    @Test
    void diagnosticsDisabledStillReportsExplicitDegradedOmission() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), noEvidenceProjectionPlan());
        addDocuments(kernel, "alpha", "alpine");
        final PrefixExpansionOptions options = PrefixExpansionOptions.defaults()
                .withDiagnosticsEnabled(false)
                .withAcceptedTermDisclosurePolicy(PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES)
                .withDegradedExecutionPolicy(PrefixExpansionDegradedExecutionPolicy.ALLOW_OMIT_UNAVAILABLE_BARRELS);

        final SearchResult result = kernel.search(new SearchRequest(prefix("alp"), 10, new SearchOptions(options)));

        final PrefixExpansionDiagnostics diagnostics = onlyPrefixDiagnostics(result);
        assertEquals(0L, result.totalHits());
        assertTrue(diagnostics.incompleteRecall());
        assertEquals(diagnostics.involvedBarrelCount(), diagnostics.ignoredDegradedBarrelCount());
        assertEquals(PrefixAcceptedTermDisclosureStatus.NOT_REQUESTED, diagnostics.disclosureStatus());
        assertTrue(diagnostics.acceptedTerms().isEmpty());
    }

    @Test
    void degradedExecutionDoesNotExecuteOmittedUnavailableBarrels() {
        final ResidentManifestState state = mixedEvidenceState();
        final ResidentPrefixSearcher searcher = new ResidentPrefixSearcher(ResidentExactSearcher.DEFAULT_BATCH_SIZE);
        final PrefixExpansionOptions options = PrefixExpansionOptions.defaults()
                .withDegradedExecutionPolicy(PrefixExpansionDegradedExecutionPolicy.ALLOW_OMIT_UNAVAILABLE_BARRELS);

        try (ResidentReaderSnapshot snapshot = state.acquireSnapshot()) {
            final UnsupportedQueryException exception = assertThrows(
                    UnsupportedQueryException.class,
                    () -> searcher.search(
                            new SearchRequest(prefix("alp"), 10, new SearchOptions(options)),
                            snapshot,
                            PrefixExpansionClauseKind.PREFIX_QUERY));

            assertQueryDiagnostic(exception, SearchQueryDiagnosticCode.SCORING_FIELD_STATISTICS_UNAVAILABLE);
        }
    }

    @Test
    void degradedExecutionDoesNotHideMandatoryLexiconQueryUnavailability() throws IOException {
        prepareMandatoryPersistentStorage("alpha");

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, persistentOptions())) {
            deleteFirstLocalLexicon();
            final PrefixExpansionOptions options = PrefixExpansionOptions.defaults()
                    .withDegradedExecutionPolicy(PrefixExpansionDegradedExecutionPolicy.ALLOW_OMIT_UNAVAILABLE_BARRELS);

            assertThrows(
                    CorruptBarrelException.class,
                    () -> reopened.search(new SearchRequest(prefix("alp"), 10, new SearchOptions(options))));
        }
    }

    @Test
    void failClosedRemainsDefaultForUnavailableLexiconBarrels() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), noEvidenceProjectionPlan());
        addDocuments(kernel, "alpha");

        final UnsupportedQueryException exception = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(new SearchRequest(prefix("alp"), 10)));

        final PrefixExpansionDiagnostics diagnostics = exception.diagnostics().prefixExpansions().get(0);
        assertEquals(PrefixExpansionFailureReason.MISSING_REQUIRED_LEXICON, diagnostics.failureReason());
        assertFalse(diagnostics.incompleteRecall());
    }

    @Test
    void degradedExecutionDoesNotOmitCompleteExpansionHardLimitOverflow() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, generatedTerms("alp", ResidentPrefixSearcher.HARD_MAX_EXPANDED_TERMS + 1));
        final PrefixExpansionOptions options = PrefixExpansionOptions.defaults()
                .withDegradedExecutionPolicy(PrefixExpansionDegradedExecutionPolicy.ALLOW_OMIT_UNAVAILABLE_BARRELS);

        final UnsupportedQueryException exception = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(new SearchRequest(prefix("alp"), 10, new SearchOptions(options))));

        final PrefixExpansionDiagnostics diagnostics = exception.diagnostics().prefixExpansions().get(0);
        assertEquals(PrefixExpansionFailureReason.EXPANSION_HARD_LIMIT_EXCEEDED, diagnostics.failureReason());
        assertTrue(diagnostics.hardLimitReached());
        assertEquals(0, diagnostics.ignoredDegradedBarrelCount());
        assertFalse(diagnostics.incompleteRecall());
    }

    @Test
    void invalidPublicExpansionLimitCarriesFailureDiagnostics() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        final UnsupportedQueryException exception = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(new SearchRequest(
                        prefix("alp"),
                        10,
                        new SearchOptions(PrefixExpansionOptions.firstN(
                                ResidentPrefixSearcher.HARD_MAX_EXPANDED_TERMS + 1)))));

        final PrefixExpansionDiagnostics diagnostics = exception.diagnostics().prefixExpansions().get(0);
        assertEquals(PrefixExpansionFailureReason.INVALID_EXPANSION_LIMIT, diagnostics.failureReason());
    }

    @Test
    void exactQueryIgnoresLocalLexiconPlanning() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        assertEquals(1L, kernel.search(exactRequest("alpha")).totalHits());
        assertEquals(
                ResidentPrefixExpansionStatus.SUCCESS,
                kernel.planPrefixExpansion(prefix("alp"), HIGH_LIMIT).status());
        assertEquals(1L, kernel.search(exactRequest("alpha")).totalHits());
    }

    @Test
    void lazyMissingLocalLexiconBuildsWithoutChangingManifestGeneration() throws IOException {
        try (ResidentTankerKernel kernel = persistentKernel()) {
            addDocuments(kernel, "alpha alpine");
            final long generation = kernel.activeManifest().generation().value();

            final ResidentPrefixExpansionPlan plan = kernel.planPrefixExpansion(prefix("alp"), HIGH_LIMIT);

            assertEquals(ResidentPrefixExpansionStatus.SUCCESS, plan.status());
            assertEquals(1, plan.lazyLexiconBarrelCount());
            assertEquals(1, plan.lazyBuiltAndPublishedCount());
            assertEquals(2L, plan.matchedTermCount());
            assertEquals(generation, kernel.activeManifest().generation().value());
            assertNull(kernel.lastDocumentKeyTransactionDiagnostics());
        }
    }

    @Test
    void mandatoryLocalLexiconPlanningUsesManifestReferencedDescriptor() throws IOException {
        prepareMandatoryPersistentStorage("alpha alpine beta");

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, persistentOptions())) {
            final ResidentPrefixExpansionPlan plan = reopened.planPrefixExpansion(prefix("alp"), HIGH_LIMIT);

            assertEquals(ResidentPrefixExpansionStatus.SUCCESS, plan.status());
            assertEquals(1, plan.mandatoryLexiconBarrelCount());
            assertEquals(0, plan.lazyLexiconBarrelCount());
            assertEquals(0, plan.lazyBuiltAndPublishedCount());
            assertEquals(2L, plan.matchedTermCount());
        }
    }

    @Test
    void validLazyLocalLexiconIsCachedAndReused() throws IOException {
        try (ResidentTankerKernel kernel = persistentKernel()) {
            addDocuments(kernel, "alpha alpine");
            assertEquals(
                    ResidentPrefixExpansionStatus.SUCCESS,
                    kernel.planPrefixExpansion(prefix("alp"), HIGH_LIMIT).status());

            final ResidentPrefixExpansionPlan secondPlan = kernel.planPrefixExpansion(prefix("alp"), HIGH_LIMIT);

            assertEquals(ResidentPrefixExpansionStatus.SUCCESS, secondPlan.status());
            assertEquals(1, secondPlan.lazyCachedReusedCount());
            assertEquals(0, secondPlan.lazyBuiltAndPublishedCount());
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, persistentOptions())) {
            final ResidentPrefixExpansionPlan reopenedPlan = reopened.planPrefixExpansion(prefix("alp"), HIGH_LIMIT);

            assertEquals(ResidentPrefixExpansionStatus.SUCCESS, reopenedPlan.status());
            assertEquals(1, reopenedPlan.lazyExistingReusedCount());
        }
    }

    @Test
    void corruptLazyLocalLexiconIsNotTrustedAndIsRebuiltFromEvidence() throws IOException {
        try (ResidentTankerKernel kernel = persistentKernel()) {
            addDocuments(kernel, "alpha alpine");
            assertEquals(
                    ResidentPrefixExpansionStatus.SUCCESS,
                    kernel.planPrefixExpansion(prefix("alp"), HIGH_LIMIT).status());
        }
        corruptFirstLocalLexicon();

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, persistentOptions())) {
            final ResidentPrefixExpansionPlan plan = reopened.planPrefixExpansion(prefix("alp"), HIGH_LIMIT);

            assertEquals(ResidentPrefixExpansionStatus.SUCCESS, plan.status());
            assertEquals(1, plan.lazyBuiltAndPublishedCount());
            assertEquals(2L, plan.matchedTermCount());
        }
    }

    @Test
    void prefixSearchMissReturnsEmptyResult() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha beta");

        final SearchResult result = kernel.search(new SearchRequest(prefix("zzz"), 10));

        assertEquals(0L, result.totalHits());
        assertTrue(result.hits().isEmpty());
    }

    @Test
    void prefixSearchUsesOrSemanticsAcrossExpandedTerms() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine", "beta");

        final SearchResult result = kernel.search(new SearchRequest(prefix("alp"), 10));

        assertEquals(2L, result.totalHits());
        assertEquals(2, result.hits().size());
        assertEquals(0L, result.hits().get(0).barrelId());
        assertEquals(1L, result.hits().get(1).barrelId());
    }

    @Test
    void prefixSearchDeduplicatesDocumentMatchingMultipleExpandedTerms() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha alpine beta");

        final SearchResult result = kernel.search(new SearchRequest(prefix("alp"), 10));

        assertEquals(1L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertEquals(0L, result.hits().get(0).barrelId());
        assertEquals(0, result.hits().get(0).localDocId());
        assertTrue(Double.isFinite(result.hits().get(0).score()));
        assertTrue(result.hits().get(0).score() < 0.0D);
    }

    @Test
    void prefixSearchAddsDuplicateAfterAccumulatorReachesExactCapacity() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha alpine");

        final SearchResult result = kernel.search(new SearchRequest(prefix("alp"), 10));

        assertEquals(1L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertTrue(Double.isFinite(result.hits().get(0).score()));
        assertTrue(result.hits().get(0).score() < 0.0D);
    }

    @Test
    void prefixSearchExcludesDeletedMatchingDocuments() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine");

        assertEquals(1L, kernel.deleteByQuery(exact("alpha")));
        final SearchResult result = kernel.search(new SearchRequest(prefix("alp"), 10));

        assertEquals(1L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertEquals(1L, result.hits().get(0).barrelId());
    }

    @Test
    void trailingWildcardSearchMatchesDirectPrefixSearch() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine", "beta");

        final SearchResult prefixResult = kernel.search(new SearchRequest(prefix("alp"), 10));
        final SearchResult wildcardResult = kernel.search(new SearchRequest(wildcard("alp*"), 10));

        assertSameSearchResult(prefixResult, wildcardResult);
    }

    @Test
    void trailingWildcardSearchUsesOrSemanticsAcrossExpandedTerms() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine", "beta");

        final SearchResult result = kernel.search(new SearchRequest(wildcard("alp*"), 10));

        assertEquals(2L, result.totalHits());
        assertEquals(2, result.hits().size());
        assertEquals(0L, result.hits().get(0).barrelId());
        assertEquals(1L, result.hits().get(1).barrelId());
    }

    @Test
    void trailingWildcardSearchExcludesDeletedMatchingDocuments() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine");

        assertEquals(1L, kernel.deleteByQuery(exact("alpha")));
        final SearchResult result = kernel.search(new SearchRequest(wildcard("alp*"), 10));

        assertEquals(1L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertEquals(1L, result.hits().get(0).barrelId());
    }

    @Test
    void exactQueryKeepsLiteralAsteriskBehavior() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "*", "alpha");

        assertEquals(1L, kernel.search(exactRequest("*")).totalHits());
        assertThrows(UnsupportedQueryException.class, () -> kernel.search(new SearchRequest(wildcard("*"), 10)));
    }

    @Test
    void prefixSearchFansOutAcrossMultipleActiveBarrels() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "beta", "alpine");

        final SearchResult result = kernel.search(new SearchRequest(prefix("alp"), 10));

        assertEquals(2L, result.totalHits());
        assertEquals(0L, result.hits().get(0).barrelId());
        assertEquals(2L, result.hits().get(1).barrelId());
    }

    @Test
    void exactOnlyFieldDirectPrefixSearchFailsClosed() {
        final ResidentTankerKernel kernel = volatileKernel(exactOnlySchema(), projectionPlan());
        addDocuments(kernel, "alpha alpine");

        assertThrows(UnsupportedQueryException.class, () -> kernel.search(new SearchRequest(prefix("alp"), 10)));
    }

    @Test
    void exactOnlyFieldDirectWildcardSearchFailsClosed() {
        final ResidentTankerKernel kernel = volatileKernel(exactOnlySchema(), projectionPlan());
        addDocuments(kernel, "alpha alpine");

        assertThrows(UnsupportedQueryException.class, () -> kernel.search(new SearchRequest(wildcard("alp*"), 10)));
    }

    @Test
    void mandatoryLocalLexiconBackedBarrelExecutesPrefixSearch() throws IOException {
        prepareMandatoryPersistentStorage("alpha alpine beta");

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, persistentOptions())) {
            final SearchResult result = reopened.search(new SearchRequest(prefix("alp"), 10));

            assertEquals(1L, result.totalHits());
            assertEquals(1, result.hits().size());
            assertTrue(Double.isFinite(result.hits().get(0).score()));
            assertTrue(result.hits().get(0).score() < 0.0D);
        }
    }

    @Test
    void lazyLocalLexiconBackedBarrelExecutesPrefixSearchWithoutManifestChange() throws IOException {
        try (ResidentTankerKernel kernel = persistentKernel()) {
            addDocuments(kernel, "alpha alpine");
            final long generation = kernel.activeManifest().generation().value();

            final SearchResult result = kernel.search(new SearchRequest(prefix("alp"), 10));

            assertEquals(1L, result.totalHits());
            assertTrue(Double.isFinite(result.hits().get(0).score()));
            assertTrue(result.hits().get(0).score() < 0.0D);
            assertEquals(generation, kernel.activeManifest().generation().value());
            assertNull(kernel.lastDocumentKeyTransactionDiagnostics());
        }
    }

    @Test
    void lazyLocalLexiconBackedBarrelExecutesTrailingWildcardSearchWithoutManifestChange() throws IOException {
        try (ResidentTankerKernel kernel = persistentKernel()) {
            addDocuments(kernel, "alpha alpine");
            final long generation = kernel.activeManifest().generation().value();

            final SearchResult result = kernel.search(new SearchRequest(wildcard("alp*"), 10));

            assertEquals(1L, result.totalHits());
            assertTrue(Double.isFinite(result.hits().get(0).score()));
            assertTrue(result.hits().get(0).score() < 0.0D);
            assertEquals(generation, kernel.activeManifest().generation().value());
            assertNull(kernel.lastDocumentKeyTransactionDiagnostics());
        }
    }

    @Test
    void missingMandatoryLocalLexiconFailsClosedDuringPrefixSearch() throws IOException {
        prepareMandatoryPersistentStorage("alpha");

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, persistentOptions())) {
            deleteFirstLocalLexicon();

            assertThrows(CorruptBarrelException.class, () -> reopened.search(new SearchRequest(prefix("alp"), 10)));
        }
    }

    @Test
    void exactQueryDoesNotConsultCorruptLazyLocalLexicon() throws IOException {
        try (ResidentTankerKernel kernel = persistentKernel()) {
            addDocuments(kernel, "alpha");
            assertEquals(1L, kernel.search(new SearchRequest(prefix("alp"), 10)).totalHits());
        }
        corruptFirstLocalLexicon();

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, persistentOptions())) {
            assertEquals(1L, reopened.search(exactRequest("alpha")).totalHits());
        }
    }

    @Test
    void exactAndPrefixSearchDoNotDecodeCorruptPositionalPayload() throws IOException {
        final SchemaSnapshot schema = prefixPositionalSchema();
        final ResidentPersistentCompatibilityMetadata compatibility = ResidentPersistentCompatibilityMetadata.derive(
                schema,
                "fnv1a-128",
                0,
                "fnv1a-default",
                "projection-prefix-evidence-v1",
                IngestProfile.defaultProfile(),
                barrelConfig());
        final ResidentPersistentOpenOptions options = ResidentPersistentOpenOptions.defaults(
                        projectionPlan(),
                        hash(),
                        IngestProfile.defaultProfile(),
                        barrelConfig(),
                        schema,
                        compatibility)
                .withG5PositionProfile(ResidentG5PositionProfile.externalOnly());
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, options)) {
            addDocuments(kernel, "alpha alpine");
            assertEquals(1L, kernel.search(new SearchRequest(prefix("alp"), 10)).totalHits());
        }
        corruptFirstPositionsPayloadByte();

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, options)) {
            assertEquals(1L, reopened.search(exactRequest("alpha")).totalHits());
            assertEquals(1L, reopened.search(new SearchRequest(prefix("alp"), 10)).totalHits());
        }
    }

    @Test
    void completePrefixExpansionEnforcesGlobalHardMaximumBeforePostingExecution() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine");

        assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.searchPrefixComplete(prefix("alp"), 10, 1));
    }

    @Test
    void firstNPrefixExpansionReturnsDeterministicAcceptedSubset() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alphabet", "alpine");

        final SearchResult result = kernel.searchPrefixFirstN(prefix("alp"), 10, 2, 10);

        assertEquals(2L, result.totalHits());
        assertEquals(2, result.hits().size());
        assertEquals(0L, result.hits().get(0).barrelId());
        assertEquals(1L, result.hits().get(1).barrelId());
    }

    @Test
    void firstNPrefixExpansionUsesGlobalLexicographicOrderAcrossBarrels() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "azzz", "aaaa");

        final SearchResult result = kernel.searchPrefixFirstN(prefix("a"), 10, 1, 10);

        assertEquals(1L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertEquals(1L, result.hits().get(0).barrelId());
    }

    @Test
    void firstNPrefixExpansionCannotExceedGlobalHardMaximum() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.searchPrefixFirstN(prefix("alp"), 10, 2, 1));
    }

    @Test
    void globalIdfTopNSelectsGloballyRarestPhysicalTerm() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha alpine", "alpha");

        final SearchResult result = kernel.searchPrefixGlobalIdfTopN(prefix("alp"), 10, 1, 10);

        assertEquals(1L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertEquals(0L, result.hits().get(0).barrelId());
    }

    @Test
    void globalIdfTopNAggregatesSameTermAcrossBarrelsBeforeRanking() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpha", "alpine");

        final SearchResult result = kernel.searchPrefixGlobalIdfTopN(prefix("alp"), 10, 1, 10);

        assertEquals(1L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertEquals(2L, result.hits().get(0).barrelId());
    }

    @Test
    void globalIdfTopNUsesDeterministicLexicographicTieBreak() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alfa", "alba");

        final SearchResult result = kernel.searchPrefixGlobalIdfTopN(prefix("al"), 10, 1, 10);

        assertEquals(1L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertEquals(1L, result.hits().get(0).barrelId());
    }

    @Test
    void globalIdfTopNSelectedTermsExecuteThroughExactOrPath() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine", "beta");

        final SearchResult result = kernel.searchPrefixGlobalIdfTopN(prefix("alp"), 10, 2, 10);

        assertEquals(2L, result.totalHits());
        assertEquals(2, result.hits().size());
        assertEquals(0L, result.hits().get(0).barrelId());
        assertEquals(1L, result.hits().get(1).barrelId());
    }

    @Test
    void globalIdfTopNFiltersDeletedDocumentsAfterPhysicalSelection() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha", "alpine", "alpine");

        assertEquals(1L, kernel.deleteByQuery(exact("alpha")));
        final SearchResult result = kernel.searchPrefixGlobalIdfTopN(prefix("alp"), 10, 1, 10);

        assertEquals(0L, result.totalHits());
        assertEquals(0, result.hits().size());
    }

    @Test
    void globalIdfTopNPrunesBroadPrefixWithoutHardMaximumOverflow() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "aa", "ab", "ac");

        final SearchResult result = kernel.searchPrefixGlobalIdfTopN(prefix("a"), 10, 1, 1);

        assertEquals(1L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertEquals(0L, result.hits().get(0).barrelId());
    }

    @Test
    void globalIdfTopNRejectsUnretainedCandidateSharingSelectedHashWithDifferentBytes() {
        final ResidentManifestState state = globalIdfPrunedHashCollisionState();
        final ResidentPrefixSearcher searcher = new ResidentPrefixSearcher(ResidentExactSearcher.DEFAULT_BATCH_SIZE);

        try (ResidentReaderSnapshot snapshot = state.acquireSnapshot()) {
            assertThrows(
                    CorruptBarrelException.class,
                    () -> searcher.search(
                            new SearchRequest(
                                    prefix("a"),
                                    10,
                                    new SearchOptions(PrefixExpansionOptions.globalIdfTopN(1))),
                            snapshot,
                            PrefixExpansionClauseKind.PREFIX_QUERY));
        }
    }

    @Test
    void globalIdfTopNRejectsNonPositiveLimit() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.searchPrefixGlobalIdfTopN(prefix("alp"), 10, 0, 10));
        assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.searchPrefixGlobalIdfTopN(prefix("alp"), 10, -1, 10));
    }

    @Test
    void globalIdfTopNRejectsLimitAboveHardMaximum() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.searchPrefixGlobalIdfTopN(prefix("alp"), 10, 2, 1));
    }

    @Test
    void globalIdfTopNUsesLazyLocalLexiconPath() throws IOException {
        try (ResidentTankerKernel kernel = persistentKernel()) {
            addDocuments(kernel, "alpha", "alpine", "alpine");

            final SearchResult result = kernel.searchPrefixGlobalIdfTopN(prefix("alp"), 10, 1, 10);

            assertEquals(1L, result.totalHits());
            assertEquals(1, result.hits().size());
            assertEquals(0L, result.hits().get(0).barrelId());
        }
    }

    @Test
    void globalIdfTopNUsesMandatoryLocalLexiconPath() throws IOException {
        prepareMandatoryPersistentStorage("alpha alpine", "alpha");

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, persistentOptions())) {
            final SearchResult result = reopened.searchPrefixGlobalIdfTopN(prefix("alp"), 10, 1, 10);

            assertEquals(1L, result.totalHits());
            assertEquals(1, result.hits().size());
            assertEquals(0L, result.hits().get(0).barrelId());
        }
    }

    @Test
    void leadingWildcardQueryFailsClosed() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(new SearchRequest(wildcard("*alp"), 10)));
    }

    @Test
    void infixWildcardQueryFailsClosed() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(new SearchRequest(wildcard("al*a"), 10)));
    }

    @Test
    void multipleWildcardQueryFailsClosed() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(new SearchRequest(wildcard("a*l*"), 10)));
    }

    @Test
    void questionMarkWildcardQueryFailsClosed() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(new SearchRequest(wildcard("al?*"), 10)));
    }

    @Test
    void regexLikeWildcardQueryFailsClosed() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(new SearchRequest(wildcard("al.*"), 10)));
    }

    @Test
    void characterClassWildcardQueryFailsClosed() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(new SearchRequest(wildcard("a[lp]*"), 10)));
    }

    @Test
    void wildcardQueryWithoutMarkerIsNotExactSearch() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        assertEquals(1L, kernel.search(exactRequest("alpha")).totalHits());
        assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(new SearchRequest(wildcard("alpha"), 10)));
    }

    @Test
    void deleteByWildcardQueryRemainsUnsupported() {
        final ResidentTankerKernel kernel = volatileKernel(prefixSchema(), projectionPlan());
        addDocuments(kernel, "alpha");

        assertThrows(UnsupportedQueryException.class, () -> kernel.deleteByQuery(wildcard("alp*")));
    }

    private void prepareMandatoryPersistentStorage(final String... bodies) throws IOException {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(evidenceBarrel(bodies));
        final Path barrelFile = ResidentPersistentFacadeBridge.writeEncodedBarrel(this.tempDir, 0L, 0L, index);
        ResidentPersistentFacadeBridge.publish(
                this.tempDir,
                0L,
                -1L,
                1L,
                List.of(new ResidentPersistentFacadePublicationEntry(
                        0L,
                        0L,
                        barrelFile,
                        new ResidentAllLiveDocs(bodies.length),
                        true)),
                resourceBounds(),
                persistentCompatibility());
    }

    private void prepareQueryStringMandatoryPersistentStorage(final String... bodies) throws IOException {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrelWithProjection(queryStringProjectionPlan(), bodies));
        final Path barrelFile = ResidentPersistentFacadeBridge.writeEncodedBarrel(this.tempDir, 0L, 0L, index);
        ResidentPersistentFacadeBridge.publish(
                this.tempDir,
                0L,
                -1L,
                1L,
                List.of(new ResidentPersistentFacadePublicationEntry(
                        0L,
                        0L,
                        barrelFile,
                        new ResidentAllLiveDocs(bodies.length),
                        true)),
                resourceBounds(),
                queryStringPersistentCompatibility());
    }

    private ResidentTankerKernel persistentKernel() throws IOException {
        return ResidentTankerKernel.openPersistent(this.tempDir, persistentOptions());
    }

    private static ResidentPersistentOpenOptions persistentOptions() {
        final SchemaSnapshot schema = prefixSchema();
        final ResidentBarrelConfig barrelConfig = barrelConfig();
        return ResidentPersistentOpenOptions.defaults(
                projectionPlan(),
                hash(),
                IngestProfile.defaultProfile(),
                barrelConfig,
                schema,
                persistentCompatibility());
    }

    private static ResidentPersistentOpenOptions queryStringPersistentOptions() {
        final SchemaSnapshot schema = queryStringPrefixSchema();
        final ResidentBarrelConfig barrelConfig = barrelConfig();
        return ResidentPersistentOpenOptions.defaults(
                queryStringProjectionPlan(),
                hash(),
                IngestProfile.defaultProfile(),
                barrelConfig,
                schema,
                queryStringPersistentCompatibility());
    }

    private static ResidentPersistentCompatibilityMetadata persistentCompatibility() {
        return ResidentPersistentCompatibilityMetadata.derive(
                prefixSchema(),
                "fnv1a-128",
                0,
                "fnv1a-default",
                "projection-prefix-evidence-v1",
                IngestProfile.defaultProfile(),
                barrelConfig());
    }

    private static ResidentPersistentCompatibilityMetadata queryStringPersistentCompatibility() {
        return ResidentPersistentCompatibilityMetadata.derive(
                queryStringPrefixSchema(),
                "fnv1a-128",
                0,
                "fnv1a-default",
                "query-string-prefix-evidence-v1",
                IngestProfile.defaultProfile(),
                barrelConfig());
    }

    private static ResidentPersistentResourceBounds resourceBounds() {
        return new ResidentPersistentResourceBounds(
                16,
                1024,
                1024,
                1024,
                1024L * 1024L,
                1024L * 1024L,
                1024L * 1024L,
                16L * 1024L,
                1024L * 1024L,
                8L * 1024L * 1024L,
                16);
    }

    private static ResidentTankerKernel volatileKernel(
            final SchemaSnapshot schema,
            final FieldProjectionPlan projectionPlan) {
        return new ResidentTankerKernel(
                projectionPlan,
                hash(),
                IngestProfile.defaultProfile(),
                barrelConfig(),
                schema,
                ResidentExactSearcher.DEFAULT_BATCH_SIZE);
    }

    private static ResidentTankerKernel queryStringKernel() {
        return volatileKernel(queryStringPrefixSchema(), queryStringProjectionPlan());
    }

    private static void addDocuments(final ResidentTankerKernel kernel, final String... bodies) {
        final ArrayList<DocumentMutation> mutations = new ArrayList<>(bodies.length);
        for (int index = 0; index < bodies.length; index++) {
            mutations.add(new AddDocument(document("doc-" + index, bodies[index])));
        }
        kernel.applyMutations(mutations);
    }

    private static String[] repeated(final String body, final int count) {
        final String[] values = new String[count];
        for (int index = 0; index < count; index++) {
            values[index] = body;
        }
        return values;
    }

    private static String[] generatedTerms(final String prefix, final int count) {
        final String[] terms = new String[count];
        for (int index = 0; index < count; index++) {
            terms[index] = prefix + index;
        }
        return terms;
    }

    private void corruptFirstLocalLexicon() throws IOException {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(this.tempDir)) {
            for (final Path path : stream) {
                if (path.getFileName().toString().endsWith(".gdblx")) {
                    final byte[] bytes = Files.readAllBytes(path);
                    bytes[0] = (byte) (bytes[0] ^ 0x7F);
                    Files.write(path, bytes);
                    return;
                }
            }
        }
        throw new AssertionError("Expected a lazy local lexicon sidecar.");
    }

    private void deleteFirstLocalLexicon() throws IOException {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(this.tempDir)) {
            for (final Path path : stream) {
                if (path.getFileName().toString().endsWith(".gdblx")) {
                    Files.delete(path);
                    return;
                }
            }
        }
        throw new AssertionError("Expected a local lexicon sidecar.");
    }

    private void corruptFirstPositionsPayloadByte() throws IOException {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(this.tempDir)) {
            for (final Path path : stream) {
                if (path.getFileName().toString().endsWith(".gdbpos")) {
                    final byte[] bytes = Files.readAllBytes(path);
                    bytes[128] = (byte) (bytes[128] ^ 0x7F);
                    Files.write(path, bytes);
                    return;
                }
            }
        }
        throw new AssertionError("Expected a positions artifact.");
    }

    private static SearchRequest exactRequest(final String term) {
        return new SearchRequest(new ExactTermQuery(key(term)), 10);
    }

    private static ExactTermQuery exact(final String term) {
        return new ExactTermQuery(key(term));
    }

    private static PrefixQuery prefix(final String value) {
        return new PrefixQuery(FIELD_ID, bytes(value));
    }

    private static WildcardQuery wildcard(final String value) {
        return new WildcardQuery(FIELD_ID, bytes(value));
    }

    private static FieldTermKey key(final String term) {
        final byte[] bytes = bytes(term);
        final TermHash termHash = hash().hash(ANALYZER_ID, bytes, 0, bytes.length);
        return FieldTermKey.of(FIELD_ID, termHash);
    }

    private static void assertSameSearchResult(final SearchResult expected, final SearchResult actual) {
        assertEquals(expected.totalHits(), actual.totalHits());
        assertEquals(expected.hits().size(), actual.hits().size());
        for (int index = 0; index < expected.hits().size(); index++) {
            assertEquals(expected.hits().get(index).barrelId(), actual.hits().get(index).barrelId());
            assertEquals(expected.hits().get(index).localDocId(), actual.hits().get(index).localDocId());
            assertEquals(expected.hits().get(index).globalId(), actual.hits().get(index).globalId());
            assertEquals(expected.hits().get(index).score(), actual.hits().get(index).score());
        }
    }

    private static void assertMetadata(final SearchResult result, final String... metadata) {
        assertEquals(metadata.length, result.totalHits());
        assertEquals(metadata.length, result.hits().size());
        for (int index = 0; index < metadata.length; index++) {
            assertEquals(metadata[index], result.hits().get(index).metadata().utf8Text());
        }
    }

    private static void assertWindowMetadata(
            final SearchResult result,
            final int firstDocumentIndex,
            final int expectedCount) {
        assertEquals(expectedCount, result.hits().size());
        for (int index = 0; index < expectedCount; index++) {
            assertEquals("doc-" + (firstDocumentIndex + index), result.hits().get(index).metadata().utf8Text());
        }
    }

    private static void assertQueryStringFailure(
            final ResidentTankerKernel kernel,
            final String query,
            final SearchQueryDiagnosticCode code) {
        final UnsupportedQueryException exception = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(query, 10, queryStringOptions()));
        assertQueryDiagnostic(exception, code);
    }

    private static void assertQueryDiagnostic(
            final UnsupportedQueryException exception,
            final SearchQueryDiagnosticCode code) {
        for (int index = 0; index < exception.diagnostics().queryDiagnostics().size(); index++) {
            if (exception.diagnostics().queryDiagnostics().get(index).code() == code) {
                return;
            }
        }
        throw new AssertionError("Missing diagnostic code: " + code + " in " + exception.diagnostics());
    }

    private static void assertQueryDiagnostic(
            final SearchResult result,
            final SearchQueryDiagnosticCode code) {
        for (int index = 0; index < result.diagnostics().queryDiagnostics().size(); index++) {
            if (result.diagnostics().queryDiagnostics().get(index).code() == code) {
                return;
            }
        }
        throw new AssertionError("Missing diagnostic code: " + code + " in " + result.diagnostics());
    }

    private static double scoreForLocalDoc(final SearchResult result, final int localDocId) {
        for (int index = 0; index < result.hits().size(); index++) {
            if (result.hits().get(index).localDocId() == localDocId) {
                return result.hits().get(index).score();
            }
        }
        throw new AssertionError("Missing hit for localDocId " + localDocId);
    }

    private static SearchResult queryStringSearch(
            final ResidentTankerKernel kernel,
            final String query,
            final int topK,
            final SearchOptions options) {
        try {
            return kernel.search(query, topK, options);
        } catch (UnsupportedQueryException exception) {
            throw new AssertionError("Unexpected query-string failure diagnostics: "
                    + exception.diagnostics(), exception);
        }
    }

    private static SearchOptions queryStringOptions() {
        return SearchOptions.defaults().withQueryStringOptions(
                QueryStringSearchOptions.strictDefaultField(FIELD_NAME));
    }

    private static PrefixExpansionDiagnostics onlyPrefixDiagnostics(final SearchResult result) {
        assertEquals(1, result.diagnostics().prefixExpansions().size());
        return result.diagnostics().prefixExpansions().get(0);
    }

    private static boolean containsAcceptedTerm(final PrefixExpansionDiagnostics diagnostics, final String value) {
        final byte[] expected = bytes(value);
        for (int index = 0; index < diagnostics.acceptedTerms().size(); index++) {
            if (Arrays.equals(expected, diagnostics.acceptedTerms().get(index).normalizedTerm())) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsPrimitiveTerm(final PrefixExpansionResult result, final String value) {
        final byte[] termBytes = bytes(value);
        final TermHash termHash = hash().hash(ANALYZER_ID, termBytes, 0, termBytes.length);
        for (int index = 0; index < result.acceptedTermCount(); index++) {
            if (result.termHashHigh(index) == termHash.high() && result.termHashLow(index) == termHash.low()) {
                return true;
            }
        }
        return false;
    }

    private static PrefixExpansionResult expandViaSnapshot(
            final ResidentTankerKernel kernel,
            final PrefixExpansionRequest request) {
        final ResidentReaderSnapshot snapshot = kernel.currentState().acquireSnapshot();
        try (ResidentQueryExecutionSnapshot executionSnapshot = new ResidentQueryExecutionSnapshot(snapshot)) {
            return executionSnapshot.expandPrefix(request);
        }
    }

    private static PrefixExpansionRequest prefixRequest(final PrefixExpansionOptions options) {
        return new PrefixExpansionRequest(
                FIELD_ID,
                ANALYZER_ID,
                bytes("alp"),
                options,
                PrefixExpansionClauseKind.PREFIX_QUERY);
    }

    private static DocumentInput document(final String externalId, final String body) {
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(
                        new DocumentField(FIELD_NAME, body.getBytes(StandardCharsets.UTF_8)),
                        new DocumentField(TITLE_FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private static byte[] bytes(final String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static Fnv1aTermHashFunction hash() {
        return new Fnv1aTermHashFunction();
    }

    private static ResidentBarrelConfig barrelConfig() {
        return new ResidentBarrelConfig(16, 128, 64);
    }

    private static ResidentBarrel evidenceBarrel(final String... bodies) {
        return barrelWithProjection(projectionPlan(), bodies);
    }

    private static ResidentBarrel evidenceBarrelWithHash(
            final TermHashFunction termHashFunction,
            final String... bodies) {
        return barrelWithProjection(projectionPlan(), termHashFunction, bodies);
    }

    private static ResidentBarrel noEvidenceBarrel(final String... bodies) {
        return barrelWithProjection(noEvidenceProjectionPlan(), bodies);
    }

    private static ResidentBarrel barrelWithProjection(
            final FieldProjectionPlan projectionPlan,
            final String... bodies) {
        return barrelWithProjection(projectionPlan, hash(), bodies);
    }

    private static ResidentBarrel barrelWithProjection(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final String... bodies) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(barrelConfig());
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                projectionPlan,
                termHashFunction,
                IngestProfile.defaultProfile());
        for (int index = 0; index < bodies.length; index++) {
            assertEquals(
                    BarrelAddStatus.ADDED,
                    assembler.tryAdd(compiler.compile(document("source-" + index, bodies[index]))).status());
        }
        return assembler.seal();
    }

    private static ResidentManifestState mixedEvidenceState() {
        return new ResidentManifestState(
                new ManifestGeneration(1L),
                prefixSchema(),
                List.of(
                        new ResidentPublishedBarrel(
                                new ResidentIndexedBarrel(0L, 0L, evidenceBarrel("alpha")),
                                new ResidentAllLiveDocs(1)),
                        new ResidentPublishedBarrel(
                                new ResidentIndexedBarrel(1L, 0L, noEvidenceBarrel("alpine")),
                                new ResidentAllLiveDocs(1))),
                2L);
    }

    private static ResidentManifestState inconsistentHashState() {
        return new ResidentManifestState(
                new ManifestGeneration(1L),
                prefixSchema(),
                List.of(
                        new ResidentPublishedBarrel(
                                new ResidentIndexedBarrel(0L, 0L, evidenceBarrelWithHash(hash(), "alpha")),
                                new ResidentAllLiveDocs(1)),
                        new ResidentPublishedBarrel(
                                new ResidentIndexedBarrel(
                                        1L,
                                        0L,
                                        evidenceBarrelWithHash(new OffsetTermHashFunction(31L), "alpha")),
                                new ResidentAllLiveDocs(1))),
                2L);
    }

    private static ResidentManifestState firstNPrunedHashCollisionState() {
        final TermHashFunction hashFunction = new FixedCollisionTermHashFunction();
        return new ResidentManifestState(
                new ManifestGeneration(1L),
                prefixSchema(),
                List.of(
                        new ResidentPublishedBarrel(
                                new ResidentIndexedBarrel(
                                        0L,
                                        0L,
                                        evidenceBarrelWithHash(hashFunction, "alpha")),
                                new ResidentAllLiveDocs(1)),
                        new ResidentPublishedBarrel(
                                new ResidentIndexedBarrel(
                                        1L,
                                        0L,
                                        evidenceBarrelWithHash(hashFunction, "alpine")),
                                new ResidentAllLiveDocs(1))),
                2L);
    }

    private static ResidentManifestState globalIdfPrunedHashCollisionState() {
        final TermHashFunction hashFunction = new FixedCollisionTermHashFunction();
        return new ResidentManifestState(
                new ManifestGeneration(1L),
                prefixSchema(),
                List.of(
                        new ResidentPublishedBarrel(
                                new ResidentIndexedBarrel(
                                        0L,
                                        0L,
                                        evidenceBarrelWithHash(hashFunction, "aaa alpha")),
                                new ResidentAllLiveDocs(1)),
                        new ResidentPublishedBarrel(
                                new ResidentIndexedBarrel(
                                        1L,
                                        0L,
                                        evidenceBarrelWithHash(hashFunction, "aaa alpha")),
                                new ResidentAllLiveDocs(1)),
                        new ResidentPublishedBarrel(
                                new ResidentIndexedBarrel(
                                        2L,
                                        0L,
                                        evidenceBarrelWithHash(hashFunction, "alpha")),
                                new ResidentAllLiveDocs(1)),
                        new ResidentPublishedBarrel(
                                new ResidentIndexedBarrel(
                                        3L,
                                        0L,
                                        evidenceBarrelWithHash(hashFunction, "alpine")),
                                new ResidentAllLiveDocs(1))),
                4L);
    }

    private static SchemaSnapshot prefixSchema() {
        return schema(List.of(new FieldDefinition(
                new FieldId(FIELD_ID),
                FIELD_NAME,
                ANALYZER_ID,
                List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.PREFIX_SEARCH))));
    }

    private static SchemaSnapshot queryStringPrefixSchema() {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        QUERY_STRING_ANALYZER_ID,
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.PREFIX_SEARCH))),
                List.of(new FieldGroup("_text", List.of(new FieldId(FIELD_ID)))),
                List.of(runtimeAnalyzerDescriptor()));
    }

    private static SchemaSnapshot prefixPositionalSchema() {
        return schema(List.of(new FieldDefinition(
                new FieldId(FIELD_ID),
                FIELD_NAME,
                ANALYZER_ID,
                List.of(
                        FieldCapability.EXACT_TERM_SEARCH,
                        FieldCapability.FULL_TEXT_SEARCH,
                        FieldCapability.POSITIONAL_SEARCH,
                        FieldCapability.PREFIX_SEARCH))));
    }

    private static SchemaSnapshot exactOnlySchema() {
        return schema(List.of(new FieldDefinition(
                new FieldId(FIELD_ID),
                FIELD_NAME,
                ANALYZER_ID,
                List.of(FieldCapability.EXACT_TERM_SEARCH))));
    }

    private static SchemaSnapshot twoFieldPrefixSchema() {
        return schema(List.of(
                new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        ANALYZER_ID,
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.PREFIX_SEARCH)),
                new FieldDefinition(
                        new FieldId(TITLE_FIELD_ID),
                        TITLE_FIELD_NAME,
                        ANALYZER_ID,
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.PREFIX_SEARCH))));
    }

    private static SchemaSnapshot schema(final List<FieldDefinition> fields) {
        return new SchemaSnapshot(
                1L,
                fields,
                List.of(new FieldGroup("_text", List.of(new FieldId(FIELD_ID)))),
                List.of(analyzerDescriptor("identity-config-v1")));
    }

    private static org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor analyzerDescriptor(final String version) {
        return new org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor(
                "identity",
                org.egothor.kernel.api.analysis.FormatTokenizerDescriptor.plainText(version, Map.of()),
                List.of(),
                org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                org.egothor.kernel.api.analysis.AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor runtimeAnalyzerDescriptor() {
        return new org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor(
                "runtime",
                org.egothor.kernel.api.analysis.FormatTokenizerDescriptor.plainText("1", Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                        "64",
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                        "delimiter",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                        "delimiter",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                        "delimiter")),
                List.of(),
                org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                org.egothor.kernel.api.analysis.AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static FieldProjectionPlan projectionPlan() {
        return new EvidenceProjectionPlan(List.of(new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static FieldProjectionPlan queryStringProjectionPlan() {
        return new EvidenceProjectionPlan(List.of(new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                QUERY_STRING_ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static FieldProjectionPlan noEvidenceProjectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static FieldProjectionPlan noEvidenceQueryStringProjectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                QUERY_STRING_ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static FieldProjectionPlan twoFieldProjectionPlan() {
        return new EvidenceProjectionPlan(List.of(
                new FieldProjection(
                        FIELD_NAME,
                        FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE),
                new FieldProjection(
                        TITLE_FIELD_NAME,
                        TITLE_FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE)));
    }

    private static final class OffsetTermHashFunction implements TermHashFunction {

        private final long lowOffset;

        private OffsetTermHashFunction(final long lowOffset) {
            this.lowOffset = lowOffset;
        }

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            final TermHash baseHash = ResidentPrefixExpansionPlannerTest.hash()
                    .hash(analyzerId, normalizedTermBytes, offset, length);
            return new TermHash(baseHash.high(), baseHash.low() + this.lowOffset);
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            ResidentPrefixExpansionPlannerTest.hash()
                    .hashInto(analyzerId, normalizedTermBytes, offset, length, destination);
            destination[1] += this.lowOffset;
        }
    }

    private static final class FixedCollisionTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            if (matchesTerm(normalizedTermBytes, offset, length, "alpha")
                    || matchesTerm(normalizedTermBytes, offset, length, "alpine")) {
                return new TermHash(200L, 300L);
            }
            return ResidentPrefixExpansionPlannerTest.hash()
                    .hash(analyzerId, normalizedTermBytes, offset, length);
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            if (matchesTerm(normalizedTermBytes, offset, length, "alpha")
                    || matchesTerm(normalizedTermBytes, offset, length, "alpine")) {
                destination[0] = 200L;
                destination[1] = 300L;
                return;
            }
            ResidentPrefixExpansionPlannerTest.hash()
                    .hashInto(analyzerId, normalizedTermBytes, offset, length, destination);
        }

        private static boolean matchesTerm(
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final String expectedTerm) {
            if (length != expectedTerm.length()) {
                return false;
            }
            for (int index = 0; index < length; index++) {
                if (normalizedTermBytes[offset + index] != (byte) expectedTerm.charAt(index)) {
                    return false;
                }
            }
            return true;
        }
    }

    private static final class TestLexiconCursor implements ResidentLocalLexiconCursor {

        private final byte[][] terms;
        private final long[] hashHighs;
        private final long[] hashLows;
        private int index;
        private boolean closed;

        private TestLexiconCursor(final byte[][] terms, final long[] hashHighs, final long[] hashLows) {
            this.terms = terms;
            this.hashHighs = hashHighs;
            this.hashLows = hashLows;
        }

        @Override
        public boolean seekCeiling(
                final int fieldId,
                final AnalyzerId analyzerId,
                final byte[] prefix,
                final int offset,
                final int length) {
            this.index = 0;
            return this.terms.length > 0;
        }

        @Override
        public boolean next() {
            this.index++;
            return isValid();
        }

        @Override
        public boolean isValid() {
            return !this.closed && this.index >= 0 && this.index < this.terms.length;
        }

        @Override
        public int currentFieldId() {
            return FIELD_ID;
        }

        @Override
        public AnalyzerId currentAnalyzerId() {
            return ANALYZER_ID;
        }

        @Override
        public long currentTermHashHigh() {
            return this.hashHighs[this.index];
        }

        @Override
        public long currentTermHashLow() {
            return this.hashLows[this.index];
        }

        @Override
        public int currentPostingCount() {
            return 1;
        }

        @Override
        public int currentTermByteLength() {
            return this.terms[this.index].length;
        }

        @Override
        public int copyCurrentTermBytes(final byte[] destination, final int offset) {
            System.arraycopy(this.terms[this.index], 0, destination, offset, this.terms[this.index].length);
            return this.terms[this.index].length;
        }

        @Override
        public int compareCurrentTermBytes(final byte[] bytes, final int offset, final int length) {
            return compareBytes(this.terms[this.index], bytes, offset, length);
        }

        @Override
        public boolean currentTermHasPrefix(final byte[] prefix, final int offset, final int length) {
            final byte[] term = this.terms[this.index];
            if (length > term.length) {
                return false;
            }
            for (int byteIndex = 0; byteIndex < length; byteIndex++) {
                if (term[byteIndex] != prefix[offset + byteIndex]) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public void close() {
            this.closed = true;
        }

        private static int compareBytes(
                final byte[] left,
                final byte[] right,
                final int rightOffset,
                final int rightLength) {
            final int sharedLength = Math.min(left.length, rightLength);
            for (int byteIndex = 0; byteIndex < sharedLength; byteIndex++) {
                final int leftByte = left[byteIndex] & 0xff;
                final int rightByte = right[rightOffset + byteIndex] & 0xff;
                if (leftByte != rightByte) {
                    return leftByte - rightByte;
                }
            }
            return left.length - rightLength;
        }
    }

    private static final class EvidenceProjectionPlan implements FieldProjectionPlan {

        private final StaticFieldProjectionPlan delegate;

        private EvidenceProjectionPlan(final List<FieldProjection> projections) {
            this.delegate = new StaticFieldProjectionPlan(projections);
        }

        @Override
        public int routeCount(final String sourceFieldName) {
            return this.delegate.routeCount(sourceFieldName);
        }

        @Override
        public FieldProjection route(final String sourceFieldName, final int routeOrdinal) {
            return this.delegate.route(sourceFieldName, routeOrdinal);
        }

        @Override
        public CanonicalTermEvidenceMode canonicalTermEvidenceMode(final int targetFieldId, final AnalyzerId analyzerId) {
            if ((analyzerId.equals(ANALYZER_ID) || analyzerId.equals(QUERY_STRING_ANALYZER_ID))
                    && (targetFieldId == FIELD_ID || targetFieldId == TITLE_FIELD_ID)) {
                return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
            }
            return CanonicalTermEvidenceMode.NONE;
        }
    }
}
