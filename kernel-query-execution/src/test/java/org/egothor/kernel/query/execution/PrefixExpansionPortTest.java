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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.query.PrefixAcceptedTermDisclosureStatus;
import org.egothor.kernel.api.query.PrefixExpansionClauseKind;
import org.egothor.kernel.api.query.PrefixExpansionDiagnostics;
import org.egothor.kernel.api.query.PrefixExpansionFailureReason;
import org.egothor.kernel.api.query.PrefixExpansionOptions;
import org.egothor.kernel.api.query.PrefixExpansionStrategy;
import org.egothor.kernel.api.query.PrefixScoringMode;
import org.egothor.kernel.api.query.SearchDiagnostics;
import org.junit.jupiter.api.Test;

final class PrefixExpansionPortTest {

    @Test
    void perfP25FallsBackWithoutCoverage() {
        final PrefixExpansionResult result = PrefixExpansionResult.success(2,
                PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY, 2, new long[] {1, 2}, new long[] {3, 5},
                new boolean[] {true, false, true}, SearchDiagnostics.empty());
        assertTrue(result.barrelParticipates(0));
        assertFalse(result.barrelParticipates(1));
        assertTrue(result.barrelParticipates(2));
        assertEquals(2, result.acceptedTermCount());
        final Object owner = new Object();
        final int[][] observations = {{1, 0}, {}, {1}};
        final PrefixExpansionResult covered = result.withBarrelCoverage(owner, observations);
        observations[0][0] = 0;
        assertTrue(covered.hasCoverageFrom(owner));
        assertFalse(covered.hasCoverageFrom(new Object()));
        assertFalse(result.hasCoverageFrom(owner));
        final ExecutionSnapshot provider = new ExecutionSnapshot() {
            @Override
            public int barrelCount() {
                return 3;
            }

            @Override
            public ExecutionBarrel barrel(final int index) {
                throw new AssertionError("Coverage authentication must not open a barrel.");
            }
        };
        assertFalse(provider.acceptsPrefixCoverage(covered));
        org.junit.jupiter.api.Assertions.assertNull(covered.coverage(provider));
        assertThrows(IllegalArgumentException.class,
                () -> result.withBarrelCoverage(owner, new int[][] {{0, 0}, {}, {1}}));
        assertThrows(IllegalArgumentException.class,
                () -> result.withBarrelCoverage(owner, new int[][] {{0}, {1}, {}}));
        assertThrows(IllegalArgumentException.class,
                () -> result.withBarrelCoverage(owner, new int[][] {{0}}));
    }

    @Test
    void requestDefensivelyCopiesNormalizedPrefix() {
        final byte[] prefix = bytes("alp");

        final PrefixExpansionRequest request = new PrefixExpansionRequest(
                2,
                analyzerId(),
                prefix,
                PrefixExpansionOptions.defaults(),
                PrefixExpansionClauseKind.PREFIX_QUERY);
        prefix[0] = (byte) 'z';
        final byte[] firstCopy = request.normalizedPrefix();
        firstCopy[1] = (byte) 'z';

        assertArrayEquals(bytes("alp"), request.normalizedPrefix());
    }

    @Test
    void resultExposesPrimitiveHashesAndBarrelFlagsWithoutMutableArrays() {
        final long[] highs = new long[] {11L, 13L};
        final long[] lows = new long[] {17L, 19L};
        final boolean[] participatingBarrels = new boolean[] {true, false, true};

        final PrefixExpansionResult result = PrefixExpansionResult.success(
                2,
                PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES,
                2,
                highs,
                lows,
                participatingBarrels,
                SearchDiagnostics.empty());
        highs[0] = 99L;
        lows[1] = 99L;
        participatingBarrels[0] = false;

        assertEquals(PrefixExpansionStatus.SUCCESS, result.status());
        assertTrue(result.isSuccess());
        assertEquals(2, result.fieldId());
        assertEquals(2, result.acceptedTermCount());
        assertEquals(11L, result.termHashHigh(0));
        assertEquals(19L, result.termHashLow(1));
        assertEquals(3, result.barrelCount());
        assertTrue(result.barrelParticipates(0));
        assertFalse(result.barrelParticipates(1));
        assertTrue(result.barrelParticipates(2));
        assertThrows(IndexOutOfBoundsException.class, () -> result.termHashHigh(2));
        assertThrows(IndexOutOfBoundsException.class, () -> result.barrelParticipates(3));
    }

    @Test
    void failedResultCarriesNoAcceptedTerms() {
        final PrefixExpansionResult result = PrefixExpansionResult.failure(
                2,
                PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES,
                3,
                SearchDiagnostics.empty(),
                PrefixExpansionFailureReason.MISSING_REQUIRED_LEXICON);

        assertEquals(PrefixExpansionStatus.FAILED, result.status());
        assertFalse(result.isSuccess());
        assertEquals(0, result.acceptedTermCount());
        assertEquals(3, result.barrelCount());
        assertFalse(result.barrelParticipates(0));
        assertEquals(PrefixExpansionFailureReason.MISSING_REQUIRED_LEXICON, result.failureReason());
        assertThrows(IndexOutOfBoundsException.class, () -> result.termHashLow(0));
    }

    @Test
    void resultReportsDegradedOmissionFromDiagnostics() {
        final PrefixExpansionResult result = PrefixExpansionResult.success(
                2,
                PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES,
                0,
                new long[0],
                new long[0],
                new boolean[] {false, false},
                new SearchDiagnostics(List.of(prefixDiagnostics(true, 2))));

        assertTrue(result.hasDegradedOmission());
    }

    @Test
    void nonParticipatingBarrelIsNotItselfDegradedOmission() {
        final PrefixExpansionResult result = PrefixExpansionResult.success(
                2,
                PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES,
                0,
                new long[0],
                new long[0],
                new boolean[] {false},
                new SearchDiagnostics(List.of(prefixDiagnostics(false, 0))));

        assertFalse(result.hasDegradedOmission());
    }

    @Test
    void queryStringContextCarriesExplicitPrefixServices() {
        final TestPrefixExpansionContext expansionContext = new TestPrefixExpansionContext();
        final TestPrefixNormalizer normalizer = new TestPrefixNormalizer(PrefixNormalizationStatus.SUCCESS);

        final QueryStringExecutionContext context = new QueryStringExecutionContext(expansionContext, normalizer);
        final PrefixExpansionResult expansionResult = context.prefixExpansionContext().expandPrefix(
                new PrefixExpansionRequest(
                        2,
                        analyzerId(),
                        bytes("alp"),
                        PrefixExpansionOptions.defaults(),
                        PrefixExpansionClauseKind.PREFIX_QUERY));
        final PrefixNormalizationResult normalizationResult = context.prefixNormalizer().normalizePrefix(
                new PrefixNormalizationRequest(2, "body", analyzer(), "alp"));

        assertEquals(expansionContext, context.snapshot());
        assertEquals(expansionContext, context.prefixExpansionContext());
        assertEquals(PrefixExpansionStatus.SUCCESS, expansionResult.status());
        assertEquals(1, expansionContext.expandCallCount);
        assertEquals(PrefixNormalizationStatus.SUCCESS, normalizationResult.status());
        assertArrayEquals(bytes("alp"), normalizationResult.canonicalPrefixBytes());
    }

    @Test
    void prefixNormalizationResultDefensivelyCopiesCanonicalPrefix() {
        final byte[] prefix = bytes("alp");

        final PrefixNormalizationResult result = PrefixNormalizationResult.success(analyzerId(), prefix);
        prefix[0] = (byte) 'z';
        final byte[] firstCopy = result.canonicalPrefixBytes();
        firstCopy[1] = (byte) 'z';

        assertEquals(PrefixNormalizationStatus.SUCCESS, result.status());
        assertEquals(analyzerId(), result.analyzerId());
        assertArrayEquals(bytes("alp"), result.canonicalPrefixBytes());
    }

    @Test
    void prefixNormalizationFailureCarriesNoCanonicalBytes() {
        final PrefixNormalizationResult result = PrefixNormalizationResult.failure(
                PrefixNormalizationStatus.MULTIPLE_TERMS,
                analyzerId());

        assertEquals(PrefixNormalizationStatus.MULTIPLE_TERMS, result.status());
        assertEquals(0, result.canonicalPrefixBytes().length);
        assertThrows(
                IllegalArgumentException.class,
                () -> PrefixNormalizationResult.failure(PrefixNormalizationStatus.SUCCESS, analyzerId()));
    }

    private static PrefixExpansionDiagnostics prefixDiagnostics(
            final boolean incompleteRecall,
            final int ignoredDegradedBarrelCount) {
        return new PrefixExpansionDiagnostics(
                PrefixExpansionClauseKind.PREFIX_QUERY,
                2,
                bytes("alp"),
                PrefixExpansionStrategy.COMPLETE,
                0,
                0,
                0L,
                0L,
                true,
                false,
                false,
                2,
                0,
                0,
                0,
                ignoredDegradedBarrelCount,
                0,
                0,
                0,
                0,
                incompleteRecall,
                PrefixAcceptedTermDisclosureStatus.HIDDEN_BY_POLICY,
                List.of(),
                PrefixExpansionFailureReason.NONE);
    }

    private static AnalyzerId analyzerId() {
        return new AnalyzerId(1L, 2L, 3L, 4L);
    }

    private static AnalyzerProfileDescriptor analyzer() {
        return new AnalyzerProfileDescriptor(
                "query-test",
                FormatTokenizerDescriptor.plainText("g1", java.util.Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static byte[] bytes(final String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static final class TestPrefixExpansionContext implements PrefixExpansionContext {

        private int expandCallCount;

        @Override
        public PrefixExpansionResult expandPrefix(final PrefixExpansionRequest request) {
            this.expandCallCount++;
            return PrefixExpansionResult.success(
                    request.fieldId(),
                    request.options().scoringMode(),
                    0,
                    new long[0],
                    new long[0],
                    new boolean[0],
                    SearchDiagnostics.empty());
        }

        @Override
        public int barrelCount() {
            return 0;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            throw new IndexOutOfBoundsException("index");
        }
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
}
