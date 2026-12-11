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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.query.PhraseProximityOptions;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.query.parser.ast.SourceSpan;
import org.junit.jupiter.api.Test;

final class BooleanPhraseProximityScaffoldTest {

    private static final int FIELD_ID = 2;
    private static final long ALPHA = 11L;
    private static final long BETA = 13L;
    private static final long GAMMA = 17L;

    @Test
    void perfP12DefersRejectedCandidateScoring() {
        final int[] longPositions = new int[320];
        Arrays.setAll(longPositions, i -> i);
        final TestPostingData data = new TestPostingData();
        data.put(ALPHA, new int[] {0}, new int[] {320});
        data.put(BETA, new int[] {0}, new int[] {1});
        data.put(GAMMA, new int[] {0}, new int[] {1});
        final BoundExactBooleanQuery longClause = new BoundExactBooleanQuery.BoundPhraseProximity(
                phraseClause(0, ALPHA, ALPHA));
        final BoundExactBooleanQuery shortClause = new BoundExactBooleanQuery.BoundPhraseProximity(
                phraseClause(1, BETA, GAMMA));
        final BoundExactBooleanQuery prefix = new BoundExactBooleanQuery.BoundPrefix(FIELD_ID,
                PrefixExpansionResult.success(FIELD_ID,
                        org.egothor.kernel.api.query.PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY,
                        1, new long[] {0}, new long[] {BETA}, new boolean[] {true},
                        org.egothor.kernel.api.query.SearchDiagnostics.empty()), 0);
        for (final boolean longFirst : new boolean[] {true, false}) {
            for (int scenario = 0; scenario < 4; scenario++) {
                final boolean hit = scenario == 1;
                final Evidence last = scenario == 3 ? statusEvidence(GAMMA, 0,
                        ExecutionPositionStatus.MALFORMED_ACCESSED_RECORD) : evidence(GAMMA, 0, hit ? 1 : 3);
                final CountingPositionAccess access = new CountingPositionAccess(
                        evidence(ALPHA, 0, longPositions), evidence(BETA, 0, 0), last);
                final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(data), access);
                final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactAnd(
                        longFirst ? List.of(prefix, longClause, shortClause) : List.of(prefix, shortClause, longClause));
                final int budget = scenario == 2 ? 3 : 2000;
                try (PhraseProximityExecutionContext context = PhraseProximityExecutionContext.forQuery(
                        snapshot, options(budget, 1), query)) {
                    final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(snapshot, query,
                            2, ScoringOptions.defaults(), context);
                    System.out.println("longFirst=" + longFirst + " scenario=" + scenario + " reads="
                            + context.decodedPositions() + " resets=" + access.resetCount + " status=" + result.status());
                    assertEquals(hit ? 642 : scenario == 3 ? 1 : 2, context.decodedPositions());
                    assertEquals(hit ? 4 : 2, access.resetCount);
                    if (scenario != 3) {
                        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
                        assertEquals(hit ? 1 : 0, result.totalHits());
                        assertEquals(1, context.verifiedCandidates());
                        if (hit) {
                            assertEquals(0, result.hits().getFirst().localDocId());
                            assertEquals(2 * bm25Score(1, 1, 4) + bm25Score(319, 1, 4),
                                    result.hits().getFirst().score(), 0.0001D);
                        }
                    } else if (scenario == 3) {
                        assertEquals(ExactBooleanExecutionStatus.POSITIONAL_EVIDENCE_MALFORMED, result.status());
                    }
                }
            }
        }
    }

    @Test
    void perfP11SharesCandidateBudget() {
        for (final int count : new int[] {16, 128}) {
            final int[] ids = new int[count];
            Arrays.setAll(ids, i -> i);
            final int[] frequencies = new int[count];
            final TestPostingData data = new TestPostingData();
            Arrays.fill(frequencies, 2);
            data.put(ALPHA, ids, frequencies);
            Arrays.fill(frequencies, 1);
            data.put(BETA, ids, frequencies);
            final Evidence[] positions = new Evidence[2 * count];
            for (int i = 0; i < count; i++) {
                positions[2 * i] = evidence(ALPHA, i, 1, 2);
                positions[2 * i + 1] = evidence(BETA, i, 0);
            }
            final CountingPositionAccess access = new CountingPositionAccess(positions);
            final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(data, count), access);
            final BoundExactBooleanQuery left = new BoundExactBooleanQuery.BoundPhraseProximity(
                    phraseClause(0, ALPHA, ALPHA));
            final BoundExactBooleanQuery right = new BoundExactBooleanQuery.BoundPhraseProximity(
                    phraseClause(1, BETA, ALPHA));
            final BoundExactBooleanQuery union = new BoundExactBooleanQuery.BoundExactOr(List.of(left, right));
            try (PhraseProximityExecutionContext context = PhraseProximityExecutionContext.forQuery(
                    snapshot, options(4096, count), union)) {
                final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(snapshot, union,
                        count, ScoringOptions.defaults(), context);
                assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
                assertEquals(count, result.totalHits());
                assertEquals(count, context.verifiedCandidates());
                for (int i = 0; i < count; i++) {
                    assertEquals(i, result.hits().get(i).localDocId());
                    assertEquals(2 * bm25Score(1, count, count), result.hits().get(i).score(), 0.0001D);
                }
            }
            assertEquals(1, access.closeCount);
        }
    }

    @Test
    void reviewF0005ProhibitedUnionChecksDocumentOnlyBranchBeforeEitherPhraseOrder() {
        final TestPostingData data = new TestPostingData();
        for (final long term : new long[] {ALPHA, BETA, GAMMA}) {
            data.put(term, new int[] {0}, new int[] {1});
        }
        final CountingPositionAccess access = new CountingPositionAccess(
                statusEvidence(ALPHA, 0, ExecutionPositionStatus.MALFORMED_ACCESSED_RECORD));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(data), access);
        final BoundExactBooleanQuery phrase = new BoundExactBooleanQuery.BoundPhraseProximity(phraseClause(0, ALPHA, BETA));
        final BoundExactBooleanQuery gamma = exact(GAMMA, 2);
        for (final boolean first : new boolean[] {true, false}) {
            final BoundExactBooleanQuery nested = new BoundExactBooleanQuery.BoundExactOr(List.of(gamma, gamma));
            final BoundExactBooleanQuery union = new BoundExactBooleanQuery.BoundExactOr(
                    first ? List.of(phrase, nested) : List.of(nested, phrase));
            final ExactBooleanExecutionResult result = executeWithPhraseContext(snapshot,
                    new BoundExactBooleanQuery.BoundExactAnd(List.of(gamma, new BoundExactBooleanQuery.BoundExactNot(union))));
            assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
            assertEquals(0, result.totalHits());
            assertEquals(0, access.resetCount);
        }
    }

    @Test
    void reviewF0005RequiredDocumentPredicatePrecedesPositionVerificationInBothOrders() {
        final TestPostingData data = new TestPostingData();
        data.put(ALPHA, new int[] {0}, new int[] {1});
        data.put(BETA, new int[] {0}, new int[] {1});
        data.put(GAMMA, new int[] {1}, new int[] {1});
        final CountingPositionAccess access = new CountingPositionAccess(evidence(ALPHA, 0, 0), evidence(BETA, 0, 1));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(data), access);
        final BoundExactBooleanQuery phrase = new BoundExactBooleanQuery.BoundPhraseProximity(phraseClause(0, ALPHA, BETA));
        final BoundExactBooleanQuery required = exact(GAMMA, 2);
        for (final boolean first : new boolean[] {true, false}) {
            final BoundExactBooleanQuery and = new BoundExactBooleanQuery.BoundExactAnd(
                    first ? List.of(phrase, required) : List.of(required, phrase));
            assertEquals(0, executeWithPhraseContext(snapshot, and).totalHits());
            assertEquals(0, access.resetCount);
        }
    }

    @Test
    void reviewF0017AdmitsPhysicalCandidateOnceForTwoClauses() {
        final PhraseProximityOptions options = options(64, 1);
        final PhraseProximityVerificationBudget budget = new PhraseProximityVerificationBudget(options);
        final CountingPositionAccess access = new CountingPositionAccess(evidence(ALPHA, 0, 0), evidence(BETA, 0, 1));
        final PhraseProximityVerifier first = new PhraseProximityVerifier(access, options, 2, budget);
        assertEquals(PhraseProximityVerificationStatus.MATCH, first.verify(phraseClause(0, ALPHA, BETA), 0));
        assertEquals(PhraseProximityVerificationStatus.NO_MATCH, first.verify(phraseClause(1, BETA, ALPHA), 0));
        assertEquals(1, budget.verifiedCandidates());
        final CountingPositionAccess secondAccess = new CountingPositionAccess(
                evidence(ALPHA, 0, 0), evidence(BETA, 0, 1));
        final PhraseProximityVerifier second = new PhraseProximityVerifier(secondAccess, options, 2, budget);
        assertEquals(PhraseProximityVerificationStatus.VERIFIED_CANDIDATE_LIMIT_EXCEEDED,
                second.verify(phraseClause(0, ALPHA, BETA), 0));
        assertEquals(1, budget.verifiedCandidates());
    }

    @Test
    void boundPhraseProximityLeafRetainsRepeatedComponentsInBooleanTree() {
        final BoundPhraseProximityClause.BoundPhrase phrase = phraseClause(0, ALPHA, BETA, ALPHA);
        final BoundExactBooleanQuery.BoundPhraseProximity leaf =
                new BoundExactBooleanQuery.BoundPhraseProximity(phrase);

        assertTrue(leaf.hasPositiveAnchor());
        assertTrue(leaf.hasPhraseProximityClause());
        assertEquals(1, leaf.phraseProximityClauseCount());
        assertEquals(3, leaf.retainedTermCount());
        assertEquals(ALPHA, leaf.componentTerm(0).key().termHashLow());
        assertEquals(BETA, leaf.componentTerm(1).key().termHashLow());
        assertEquals(ALPHA, leaf.componentTerm(2).key().termHashLow());
    }

    @Test
    void queryWideBudgetIsSharedAcrossBarrelLocalVerifiers() {
        final PhraseProximityOptions options = options(64, 1);
        final PhraseProximityVerificationBudget budget = new PhraseProximityVerificationBudget(options);
        final CountingPositionAccess firstAccess = new CountingPositionAccess(
                evidence(ALPHA, 0, 0),
                evidence(BETA, 0, 1));
        final CountingPositionAccess secondAccess = new CountingPositionAccess(
                evidence(ALPHA, 0, 0),
                evidence(BETA, 0, 1));
        final PhraseProximityVerifier first = new PhraseProximityVerifier(firstAccess, options, 1, budget);
        final PhraseProximityVerifier second = new PhraseProximityVerifier(secondAccess, options, 1, budget);

        assertEquals(PhraseProximityVerificationStatus.MATCH, first.verify(phraseClause(0, ALPHA, BETA), 0));
        assertEquals(
                PhraseProximityVerificationStatus.VERIFIED_CANDIDATE_LIMIT_EXCEEDED,
                second.verify(phraseClause(0, ALPHA, BETA), 0));
        assertEquals(1, budget.verifiedCandidates());
    }

    @Test
    void decodedPositionBudgetConsumesSharedDeltas() {
        final PhraseProximityOptions options = options(2, 64);
        final PhraseProximityVerificationBudget budget = new PhraseProximityVerificationBudget(options);
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence(ALPHA, 0, 0, 2),
                evidence(BETA, 0, 3));
        final PhraseProximityVerifier verifier = new PhraseProximityVerifier(access, options, 1, budget);

        assertEquals(
                PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED,
                verifier.verify(phraseClause(0, ALPHA, BETA), 0));
        assertEquals(2, budget.decodedPositions());
    }

    @Test
    void verifierClassificationSeparatesCandidateFalseFromFatalFailure() {
        assertTrue(PhraseProximityVerificationClassifier.isCandidateFalse(PhraseProximityVerificationStatus.NO_MATCH));
        assertTrue(PhraseProximityVerificationClassifier.isCandidateFalse(
                PhraseProximityVerificationStatus.CANDIDATE_DOES_NOT_HAVE_TERM));
        assertFalse(PhraseProximityVerificationClassifier.isFatal(PhraseProximityVerificationStatus.NO_MATCH));
        assertTrue(PhraseProximityVerificationClassifier.isFatal(
                PhraseProximityVerificationStatus.MALFORMED_ACCESSED_RECORD));
        assertEquals(
                ExactBooleanExecutionStatus.POSITIONAL_EVIDENCE_MALFORMED,
                PhraseProximityVerificationClassifier.toExecutionStatus(
                        PhraseProximityVerificationStatus.MALFORMED_ACCESSED_RECORD));
        assertEquals(
                ExactBooleanExecutionStatus.SUCCESS,
                PhraseProximityVerificationClassifier.toExecutionStatus(
                        PhraseProximityVerificationStatus.CANDIDATE_DOES_NOT_HAVE_TERM));
    }

    @Test
    void fatalVerifierStatusPropagatesToBooleanExecutionFailure() {
        final TestPostingData postingData = new TestPostingData();
        postingData.put(ALPHA, new int[] {0}, new int[] {1});
        postingData.put(BETA, new int[] {0}, new int[] {1});
        final CountingPositionAccess access = new CountingPositionAccess(
                statusEvidence(ALPHA, 0, ExecutionPositionStatus.MALFORMED_ACCESSED_RECORD));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(postingData), access);
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundPhraseProximity(
                phraseClause(0, ALPHA, BETA));

        final ExactBooleanExecutionResult result = executeWithPhraseContext(snapshot, query);

        assertEquals(ExactBooleanExecutionStatus.POSITIONAL_EVIDENCE_MALFORMED, result.status());
        assertEquals(FIELD_ID, result.failureFieldId());
    }

    @Test
    void negativePhrasePrefilterAvoidsPositionAccessWhenComponentMembershipIsMissing() {
        final TestPostingData postingData = new TestPostingData();
        postingData.put(ALPHA, new int[] {0}, new int[] {1});
        postingData.put(BETA, new int[] {0}, new int[] {1});
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence(BETA, 0, 0),
                evidence(GAMMA, 0, 1));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(postingData), access);
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactAnd(List.of(
                exact(ALPHA, 0),
                new BoundExactBooleanQuery.BoundExactNot(new BoundExactBooleanQuery.BoundPhraseProximity(
                        phraseClause(1, BETA, GAMMA)))));

        final ExactBooleanExecutionResult result = executeWithPhraseContext(snapshot, query);

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals(1L, result.totalHits());
        assertEquals(0, snapshot.openPositionAccessCount);
        assertEquals(0, access.resetCount);
    }

    @Test
    void negativePhraseFatalVerifierStatusFailsClosed() {
        final TestPostingData postingData = new TestPostingData();
        postingData.put(ALPHA, new int[] {0}, new int[] {1});
        postingData.put(BETA, new int[] {0}, new int[] {1});
        postingData.put(GAMMA, new int[] {0}, new int[] {1});
        final CountingPositionAccess access = new CountingPositionAccess(
                statusEvidence(BETA, 0, ExecutionPositionStatus.MALFORMED_ACCESSED_RECORD));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(postingData), access);
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactAnd(List.of(
                exact(ALPHA, 0),
                new BoundExactBooleanQuery.BoundExactNot(new BoundExactBooleanQuery.BoundPhraseProximity(
                        phraseClause(1, BETA, GAMMA)))));

        final ExactBooleanExecutionResult result = executeWithPhraseContext(snapshot, query);

        assertEquals(ExactBooleanExecutionStatus.POSITIONAL_EVIDENCE_MALFORMED, result.status());
        assertTrue(access.resetCount > 0);
    }

    @Test
    void matchStateReusesOneVerificationForMembershipAndScore() {
        final TestPostingData postingData = new TestPostingData();
        postingData.put(ALPHA, new int[] {0}, new int[] {1});
        postingData.put(BETA, new int[] {0}, new int[] {1});
        postingData.put(GAMMA, new int[] {0}, new int[] {1});
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence(BETA, 0, 0),
                evidence(GAMMA, 0, 1));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(postingData), access);
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactAnd(List.of(
                exact(ALPHA, 0),
                new BoundExactBooleanQuery.BoundPhraseProximity(phraseClause(1, BETA, GAMMA))));

        final ExactBooleanExecutionResult result = executeWithPhraseContext(snapshot, query);

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals(1L, result.totalHits());
        assertEquals(2, access.resetCount);
    }

    @Test
    void matchedPhraseUsesEstimatedVirtualDocumentFrequencyScore() {
        final TestPostingData postingData = new TestPostingData();
        postingData.put(ALPHA, new int[] {0}, new int[] {3});
        postingData.put(BETA, new int[] {0}, new int[] {2});
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence(ALPHA, 0, 0),
                evidence(BETA, 0, 1));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(postingData), access);

        final ExactBooleanExecutionResult result = executeWithPhraseContext(
                snapshot,
                new BoundExactBooleanQuery.BoundPhraseProximity(phraseClause(0, ALPHA, BETA)));

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals(1L, result.totalHits());
        assertEquals(Math.log(3.5D / 1.5D), result.hits().getFirst().score(), 0.0001D);
        assertEquals(1L, result.estimatedPhraseProximityDocumentFrequencyCount());
        assertEquals(2, access.resetCount);
    }

    @Test
    void phraseScoringUsesActualVerifiedMatchCount() {
        final TestPostingData postingData = new TestPostingData();
        postingData.put(ALPHA, new int[] {0, 1}, new int[] {2, 1});
        postingData.put(BETA, new int[] {0, 1}, new int[] {2, 1});
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence(ALPHA, 0, 0, 2),
                evidence(BETA, 0, 1, 3),
                evidence(ALPHA, 1, 0),
                evidence(BETA, 1, 1));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(postingData), access);

        final ExactBooleanExecutionResult result = executeWithPhraseContext(
                snapshot,
                new BoundExactBooleanQuery.BoundPhraseProximity(phraseClause(0, ALPHA, BETA)));

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals(2L, result.totalHits());
        assertEquals(0, result.hits().get(0).localDocId());
        assertEquals(bm25Score(2, 1, 4), result.hits().get(0).score(), 0.0001D);
        assertEquals(bm25Score(1, 1, 4), result.hits().get(1).score(), 0.0001D);
    }

    @Test
    void proximityScoringUsesActualVerifiedMatchCount() {
        final TestPostingData postingData = new TestPostingData();
        postingData.put(ALPHA, new int[] {0, 1}, new int[] {2, 1});
        postingData.put(BETA, new int[] {0, 1}, new int[] {2, 1});
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence(ALPHA, 0, 0, 4),
                evidence(BETA, 0, 1, 5),
                evidence(ALPHA, 1, 0),
                evidence(BETA, 1, 1));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(postingData), access);

        final ExactBooleanExecutionResult result = executeWithPhraseContext(
                snapshot,
                new BoundExactBooleanQuery.BoundPhraseProximity(proximityClause(0, ALPHA, BETA, 0)));

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals(2L, result.totalHits());
        assertEquals(0, result.hits().get(0).localDocId());
        assertEquals(bm25Score(2, 1, 4), result.hits().get(0).score(), 0.0001D);
        assertEquals(bm25Score(1, 1, 4), result.hits().get(1).score(), 0.0001D);
    }

    @Test
    void phraseTfIdfScoringDoesNotRequireFieldLengthContribution() {
        final TestPostingData postingData = new TestPostingData();
        postingData.put(ALPHA, new int[] {0}, new int[] {1});
        postingData.put(BETA, new int[] {0}, new int[] {1});
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence(ALPHA, 0, 0, 2),
                evidence(BETA, 0, 1, 3));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(postingData), access);

        final ExactBooleanExecutionResult result = executeWithPhraseContext(
                snapshot,
                new BoundExactBooleanQuery.BoundPhraseProximity(phraseClause(0, ALPHA, BETA)),
                ScoringOptions.tfIdf());

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals((1.0D + Math.log(2.0D)) * Math.log(4.0D), result.hits().getFirst().score(), 0.0001D);
    }

    @Test
    void negativePhraseDoesNotContributeScore() {
        final TestPostingData postingData = new TestPostingData();
        postingData.put(ALPHA, new int[] {0}, new int[] {4});
        postingData.put(BETA, new int[] {0}, new int[] {1});
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence(BETA, 0, 2),
                evidence(GAMMA, 0, 4));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(postingData), access);
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactAnd(List.of(
                exact(ALPHA, 0),
                new BoundExactBooleanQuery.BoundExactNot(new BoundExactBooleanQuery.BoundPhraseProximity(
                        phraseClause(1, BETA, GAMMA)))));

        final ExactBooleanExecutionResult result = executeWithPhraseContext(snapshot, query);

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals(1L, result.totalHits());
        assertEquals(bm25Score(4, 1, 4), result.hits().getFirst().score(), 0.0001D);
    }

    @Test
    void negativeOrMatcherShortCircuitsBeforeUnneededPhraseVerification() {
        final TestPostingData postingData = new TestPostingData();
        postingData.put(ALPHA, new int[] {0}, new int[] {1});
        postingData.put(BETA, new int[] {0}, new int[] {1});
        postingData.put(GAMMA, new int[] {0}, new int[] {1});
        final CountingPositionAccess access = new CountingPositionAccess(
                statusEvidence(BETA, 0, ExecutionPositionStatus.MALFORMED_ACCESSED_RECORD));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(postingData), access);
        final BoundExactBooleanQuery negativeOr = new BoundExactBooleanQuery.BoundExactOr(List.of(
                exact(BETA, 1),
                new BoundExactBooleanQuery.BoundPhraseProximity(phraseClause(2, BETA, GAMMA))));
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactAnd(List.of(
                exact(ALPHA, 0),
                new BoundExactBooleanQuery.BoundExactNot(negativeOr)));

        final ExactBooleanExecutionResult result = executeWithPhraseContext(snapshot, query);

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals(0L, result.totalHits());
        assertEquals(0, snapshot.openPositionAccessCount);
        assertEquals(0, access.resetCount);
    }

    @Test
    void verifierWorkspaceUsesBoundRetainedTermMaximum() {
        final TestPostingData postingData = new TestPostingData();
        postingData.put(ALPHA, new int[] {0}, new int[] {1});
        postingData.put(BETA, new int[] {0}, new int[] {1});
        final CountingPositionAccess access = new CountingPositionAccess(
                evidence(ALPHA, 0, 0, 2),
                evidence(BETA, 0, 1));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(postingData), access);
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundPhraseProximity(
                phraseClause(0, ALPHA, BETA, ALPHA));

        final ExactBooleanExecutor executor = new ExactBooleanExecutor();
        try (PhraseProximityExecutionContext context = PhraseProximityExecutionContext.forQuery(
                snapshot,
                options(64, 64),
                query)) {
            final ExactBooleanExecutionResult result = executor.execute(snapshot, query, 10, context);

            assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
            assertEquals(3, context.retainedTermSlotCount());
        }
        assertEquals(3, access.openCursorCount);
    }

    @Test
    void reviewF0018ClosesEachBarrelBeforeTheNextAndPreservesPrimaryFailure() {
        final CountingPositionAccess first = new CountingPositionAccess();
        final CountingPositionAccess second = new CountingPositionAccess();
        final CountingPositionAccess third = new CountingPositionAccess();
        final MultiSnapshot snapshot = new MultiSnapshot(first, second, third);
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundPhraseProximity(
                phraseClause(0, ALPHA, BETA));
        try (PhraseProximityExecutionContext context = PhraseProximityExecutionContext.forQuery(
                snapshot, options(64, 64), query)) {
            context.verifier(0);
            assertEquals(1, context.openedAccessCount());
            context.verifier(1);
            assertEquals(1, first.closeCount);
            assertEquals(1, context.openedAccessCount());
            final IllegalStateException primary = new IllegalStateException("Verification failed.");
            final IllegalStateException closing = new IllegalStateException("Closing failed.");
            third.closeFailure = closing;
            final IllegalStateException failure = assertThrows(IllegalStateException.class, () -> {
                final PhraseProximityExecutionContext.BarrelScope scope = context.enterBarrel(2);
                try (scope) {
                    context.verifier(2);
                    assertEquals(1, second.closeCount);
                    throw primary;
                }
            });
            assertSame(primary, failure);
            assertSame(closing, failure.getSuppressed()[0]);
            assertEquals(0, context.openedAccessCount());
            assertEquals(1, third.closeCount);
        }
    }

    @Test
    void reviewF0018RetainsVerificationStatusWhenClosingAlsoFails() {
        final TestPostingData data = new TestPostingData();
        data.put(ALPHA, new int[] {0}, new int[] {1});
        data.put(BETA, new int[] {0}, new int[] {1});
        final CountingPositionAccess access = new CountingPositionAccess(evidence(ALPHA, 0, 0), evidence(BETA, 0, 1));
        access.closeFailure = new IllegalStateException("Close failed.");
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(data), access);
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundPhraseProximity(
                phraseClause(0, ALPHA, BETA));
        try (PhraseProximityExecutionContext context = PhraseProximityExecutionContext.forQuery(
                snapshot, options(1, 64), query)) {
            final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(snapshot, query, 10, context);
            assertEquals(ExactBooleanExecutionStatus.DECODED_POSITION_LIMIT_EXCEEDED, result.status());
            assertTrue(context.cleanupFailed());
            assertEquals(1, access.closeCount);
        }
    }

    @Test
    void reviewF0014SharesPostingForRepeatedPhraseButRetainsIndependentPositionSlots() {
        final TestPostingData data = new TestPostingData();
        data.put(ALPHA, new int[] {0}, new int[] {4});
        final CountingPositionAccess access = new CountingPositionAccess(evidence(ALPHA, 0, 0, 1, 2, 3));
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(data), access);
        final BoundExactBooleanQuery.BoundPhraseProximity clause =
                new BoundExactBooleanQuery.BoundPhraseProximity(phraseClause(0, ALPHA, ALPHA, ALPHA));
        try (PhraseProximityExecutionContext context = PhraseProximityExecutionContext.forQuery(
                snapshot, options(64, 64), clause)) {
            final BoundExactBooleanQuery.BarrelScorer scorer = clause.scorer(
                    new BoundExactBooleanQuery.TermBindingContext(snapshot.barrel(0), 3), 0, context);
            assertTrue(scorer.matches(0));
            assertEquals(1, data.list(ALPHA).opened);
            assertEquals(3, access.openCursorCount);
            final PhraseProximityVerifier verifier = context.verifier(0);
            assertEquals(PhraseProximityVerificationStatus.MATCH,
                    verifier.countPhraseMatches(0, FIELD_ID, new long[3], new long[] {ALPHA, ALPHA, ALPHA}, 3, 0));
            assertEquals(2, verifier.matchCount(0));
        }
    }

    @Test
    void reviewF0028InvalidatesOnlyPreviouslyVisitedCandidateState() {
        for (final int clauses : new int[] {2, PhraseProximityOptions.HARD_MAX_PHRASE_PROXIMITY_CLAUSES_PER_QUERY}) {
            final PhraseProximityCandidateMatchState state = new PhraseProximityCandidateMatchState(clauses);
            for (int doc = 0; doc < 128; doc++) {
                state.prepareCandidate(0, doc);
                final int slot = doc % clauses;
                assertFalse(state.hasStatus(slot));
                state.recordCount(slot, PhraseProximityVerificationStatus.MATCH, 2);
                assertEquals(2, state.matchCount(slot));
                assertFalse(state.hasStatus((slot + 1) % clauses));
            }
            state.prepareCandidate(1, 127);
            assertEquals(0, state.matchCount(127 % clauses));
        }
    }

    @Test
    void exactOnlyExecutionDoesNotOpenPositionAccessEvenWithAvailableContext() {
        final TestPostingData postingData = new TestPostingData();
        postingData.put(ALPHA, new int[] {0}, new int[] {1});
        final CountingPositionAccess access = new CountingPositionAccess();
        final TestSnapshot snapshot = new TestSnapshot(new TestBarrel(postingData), access);

        final ExactBooleanExecutionResult result = executeWithPhraseContext(snapshot, exact(ALPHA, 0));

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals(1L, result.totalHits());
        assertEquals(0, snapshot.openPositionAccessCount);
        assertEquals(0, access.openCursorCount);
    }

    private static ExactBooleanExecutionResult executeWithPhraseContext(
            final TestSnapshot snapshot,
            final BoundExactBooleanQuery query) {
        return executeWithPhraseContext(snapshot, query, ScoringOptions.defaults());
    }

    private static ExactBooleanExecutionResult executeWithPhraseContext(
            final TestSnapshot snapshot,
            final BoundExactBooleanQuery query,
            final ScoringOptions scoringOptions) {
        final ExactBooleanExecutor executor = new ExactBooleanExecutor();
        try (PhraseProximityExecutionContext context = new PhraseProximityExecutionContext(
                snapshot,
                options(64, 64),
                8,
                query.maxPhraseProximityRetainedTermCount())) {
            return executor.execute(snapshot, query, 10, scoringOptions, context);
        }
    }

    private static BoundExactBooleanQuery.BoundExactTerm exact(final long termHashLow, final int sourceOrder) {
        return new BoundExactBooleanQuery.BoundExactTerm(new FieldTermKey(FIELD_ID, 0L, termHashLow), sourceOrder);
    }

    private static BoundPhraseProximityClause.BoundPhrase phraseClause(
            final int clauseId,
            final long... termHashLows) {
        final long[] highs = new long[termHashLows.length];
        Arrays.fill(highs, 0L);
        return new BoundPhraseProximityClause.BoundPhrase(
                FIELD_ID,
                clauseId,
                0,
                SourceSpan.emptyAt(0),
                highs,
                termHashLows,
                termHashLows.length);
    }

    private static BoundPhraseProximityClause.BoundOrderedProximity proximityClause(
            final int clauseId,
            final long leftTermHashLow,
            final long rightTermHashLow,
            final int distance) {
        return new BoundPhraseProximityClause.BoundOrderedProximity(
                FIELD_ID,
                clauseId,
                0,
                SourceSpan.emptyAt(0),
                0L,
                leftTermHashLow,
                0L,
                rightTermHashLow,
                distance);
    }

    private static PhraseProximityOptions options(
            final int maxDecodedPositions,
            final int maxVerifiedCandidates) {
        return new PhraseProximityOptions(
                16,
                64,
                16,
                maxDecodedPositions,
                maxVerifiedCandidates,
                256,
                64,
                2);
    }

    private static double bm25Score(final int tf, final long df, final long fieldDocumentCount) {
        final double idf = Math.log(((double) fieldDocumentCount - (double) df + 0.5D) / ((double) df + 0.5D));
        return idf * (((double) tf * 2.2D) / ((double) tf + 1.2D));
    }

    static ExecutionPositionAccess adjacentPositions(final long first, final long second, final int doc,
            final int barrelOrdinal) {
        return new CountingPositionAccess(evidence(first, doc, 2), evidence(second, doc, 3)) {
            @Override
            public int barrelOrdinal() {
                return barrelOrdinal;
            }
        };
    }

    private static Evidence evidence(final long termHashLow, final int localDocId, final int... positions) {
        return new Evidence(termHashLow, localDocId, positions, ExecutionPositionStatus.SUCCESS);
    }

    private static Evidence statusEvidence(
            final long termHashLow,
            final int localDocId,
            final ExecutionPositionStatus status) {
        return new Evidence(termHashLow, localDocId, new int[0], status);
    }

    private record Evidence(
            long termHashLow,
            int localDocId,
            int[] positions,
            ExecutionPositionStatus resetStatus) {

        private Evidence {
            positions = Arrays.copyOf(Objects.requireNonNull(positions, "positions"), positions.length);
            resetStatus = Objects.requireNonNull(resetStatus, "resetStatus");
        }
    }

    private static final class TestPostingData {

        private final ArrayList<TestPostingList> lists = new ArrayList<>();

        private void put(final long termHashLow, final int[] localDocIds, final int[] frequencies) {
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
        private int opened;
        private final int[] localDocIds;
        private final int[] frequencies;

        private TestPostingList(
                final long termHashLow,
                final int[] localDocIds,
                final int[] frequencies) {
            this.termHashLow = termHashLow;
            this.localDocIds = Arrays.copyOf(localDocIds, localDocIds.length);
            this.frequencies = Arrays.copyOf(frequencies, frequencies.length);
        }
    }

    private static final class TestSnapshot implements ExecutionPositionalSnapshot {

        private final TestBarrel barrel;
        private final CountingPositionAccess access;
        private int openPositionAccessCount;

        private TestSnapshot(final TestBarrel barrel, final CountingPositionAccess access) {
            this.barrel = Objects.requireNonNull(barrel, "barrel");
            this.access = Objects.requireNonNull(access, "access");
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
            this.openPositionAccessCount++;
            return this.access;
        }
    }

    private static final class MultiSnapshot implements ExecutionPositionalSnapshot {

        private final CountingPositionAccess[] accesses;

        private MultiSnapshot(final CountingPositionAccess... accesses) {
            this.accesses = Arrays.copyOf(accesses, accesses.length);
        }

        @Override
        public int barrelCount() {
            return this.accesses.length;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            Objects.checkIndex(index, this.accesses.length);
            return new TestBarrel(new TestPostingData());
        }

        @Override
        public ExecutionPositionAccess openPositionAccess(final int barrelOrdinal) {
            Objects.checkIndex(barrelOrdinal, this.accesses.length);
            return this.accesses[barrelOrdinal];
        }
    }

    private static final class TestBarrel implements ExecutionBarrel {

        private final TestPostingData postingData;

        private final int maxDoc;

        private TestBarrel(final TestPostingData postingData) {
            this(postingData, 4);
        }

        private TestBarrel(final TestPostingData postingData, final int maxDoc) {
            this.maxDoc = maxDoc;
            this.postingData = Objects.requireNonNull(postingData, "postingData");
        }

        @Override
        public long barrelId() {
            return 7L;
        }

        @Override
        public long barrelGeneration() {
            return 1L;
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
            return true;
        }

        @Override
        public ExecutionScoringStatistics scoringStatistics() {
            return TestExecutionScoringStatistics.constant(maxDoc(), 1);
        }

        @Override
        public void materializeLocalHit(final int localDocId, final ExecutionHitSink sink) {
            sink.accept(barrelId(), barrelGeneration(), localDocId);
        }
    }

    private static final class TestPostingCursor implements ExecutionPostingCursor {

        private final TestPostingList list;
        private int index = -1;
        private int currentLocalDocId = NO_MORE_DOCS;

        private TestPostingCursor(final TestPostingList list) {
            this.list = list;
        }

        @Override
        public int next() {
            if (this.index + 1 >= this.list.localDocIds.length) {
                this.index = this.list.localDocIds.length;
                this.currentLocalDocId = NO_MORE_DOCS;
                return NO_MORE_DOCS;
            }
            this.index++;
            this.currentLocalDocId = this.list.localDocIds[this.index];
            return this.currentLocalDocId;
        }

        @Override
        public int advanceTo(final int targetLocalDocId) {
            int nextIndex = this.index + 1;
            if (this.currentLocalDocId != NO_MORE_DOCS && this.currentLocalDocId >= targetLocalDocId) {
                return this.currentLocalDocId;
            }
            while (nextIndex < this.list.localDocIds.length && this.list.localDocIds[nextIndex] < targetLocalDocId) {
                nextIndex++;
            }
            if (nextIndex >= this.list.localDocIds.length) {
                this.index = this.list.localDocIds.length;
                this.currentLocalDocId = NO_MORE_DOCS;
                return NO_MORE_DOCS;
            }
            this.index = nextIndex;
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
            return this.list.localDocIds.length;
        }

        @Override
        public ExecutionPostingCursor openCursor() {
            this.list.opened++;
            return new TestPostingCursor(this.list);
        }
    }

    private static class CountingPositionAccess implements ExecutionPositionAccess {

        private final Evidence[] evidences;
        private int openCursorCount;
        private int resetCount;
        private int closeCount;
        private RuntimeException closeFailure;

        private CountingPositionAccess(final Evidence... evidences) {
            this.evidences = Arrays.copyOf(evidences, evidences.length);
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
            this.closeCount++;
            if (this.closeFailure != null) {
                throw this.closeFailure;
            }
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
            if (this.evidence.resetStatus != ExecutionPositionStatus.SUCCESS) {
                this.status = this.evidence.resetStatus;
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
}
