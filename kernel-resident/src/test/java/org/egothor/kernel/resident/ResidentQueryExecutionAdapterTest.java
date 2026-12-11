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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.query.PhraseProximityOptions;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldGroup;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.FieldStatisticsProfile;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.query.execution.ExecutionDocumentFieldStatistics;
import org.egothor.kernel.query.execution.ExecutionDocumentFieldStatisticsProfile;
import org.egothor.kernel.query.execution.ExecutionBarrel;
import org.egothor.kernel.query.execution.ExecutionFieldLengthView;
import org.egothor.kernel.query.execution.ExecutionHitSink;
import org.egothor.kernel.query.execution.ExecutionPositionAccess;
import org.egothor.kernel.query.execution.ExecutionPositionCursor;
import org.egothor.kernel.query.execution.ExecutionPositionStatus;
import org.egothor.kernel.query.execution.ExecutionPositionWindow;
import org.egothor.kernel.query.execution.ExecutionPostingCursor;
import org.egothor.kernel.query.execution.ExecutionScoringBarrelStatistics;
import org.egothor.kernel.query.execution.ExecutionScoringFieldStatistics;
import org.egothor.kernel.query.execution.ExecutionScoringFieldStatisticsStatus;
import org.egothor.kernel.query.execution.ExecutionScoringStatisticScope;
import org.egothor.kernel.query.execution.ExactTermExecutionHit;
import org.egothor.kernel.query.execution.ExactTermExecutionRequest;
import org.egothor.kernel.query.execution.ExactTermExecutionResult;
import org.egothor.kernel.query.execution.ExactTermExecutionStatus;
import org.egothor.kernel.query.execution.ExactTermExecutor;
import org.egothor.kernel.query.execution.PhraseProximityVerificationStatus;
import org.egothor.kernel.query.execution.PhraseProximityVerifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentQueryExecutionAdapterTest {

    private static final String FIELD_NAME = "body";
    private static final int FIELD_ID = 2;
    private static final int MISSING_FIELD_ID = 99;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);
    private static final AnalyzerProfileDescriptor POSITIONAL_ANALYZER = positionalAnalyzer();
    private static final AnalyzerId POSITIONAL_ANALYZER_ID = POSITIONAL_ANALYZER.analyzerId();

    @TempDir
    private Path tempDir;
    private int phraseRootSequence;

    @Test
    void exactExecutionCursorTraversesPostingsSequentially() {
        final ExecutionBarrel barrel = executionBarrel("alpha alpha", "beta", "alpha beta", "gamma", "alpha");
        final ExecutionPostingCursor cursor = openExactCursor(barrel, "alpha");

        assertEquals(0, cursor.next());
        assertEquals(2, cursor.frequency());
        assertEquals(2, cursor.next());
        assertEquals(1, cursor.frequency());
        assertEquals(4, cursor.next());
        assertEquals(1, cursor.frequency());
        assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, cursor.next());
        assertTrue(cursor.exhausted());
    }

    @Test
    void advanceToMovesToFirstPostingAtOrAfterTarget() {
        final ExecutionPostingCursor cursor = openExactCursor(executionBarrel(
                "alpha alpha",
                "beta",
                "alpha beta",
                "gamma",
                "alpha"), "alpha");

        assertEquals(2, cursor.advanceTo(1));
        assertEquals(1, cursor.frequency());
        assertEquals(2, cursor.advanceTo(2));
        assertEquals(2, cursor.advanceTo(0));
        assertEquals(4, cursor.advanceTo(3));
        assertEquals(1, cursor.frequency());
        assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, cursor.advanceTo(5));
        assertTrue(cursor.exhausted());
    }

    @Test
    void advanceToIsEquivalentToRepeatedNextForIdentityAndFrequency() {
        final int[] targets = {0, 1, 2, 3, 4, 5};
        for (final int target : targets) {
            final ExecutionPostingCursor skipped = openExactCursor(executionBarrel(
                    "alpha alpha",
                    "beta",
                    "alpha beta",
                    "gamma",
                    "alpha"), "alpha");
            final ExpectedPosting expected = expectedByRepeatedNext(target);

            assertEquals(expected.localDocId(), skipped.advanceTo(target));
            assertEquals(expected.frequency(), skipped.frequency());
        }
    }

    @Test
    void missingExactCursorIsExhaustedWithoutThrowing() {
        final ExecutionPostingCursor cursor = openExactCursor(executionBarrel("alpha"), "missing");

        assertTrue(cursor.exhausted());
        assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, cursor.next());
        assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, cursor.advanceTo(0));
        assertEquals(0, cursor.frequency());
    }

    @Test
    void liveDocsRemainSeparateFromPostingEvidence() {
        final ResidentBarrelReader reader = new ResidentBarrelReader(
                7L,
                barrel("alpha", "alpha"),
                new FilteringLiveDocs(2, 1));
        final ExecutionBarrel barrel = new ResidentQueryExecutionBarrel(reader);
        final ExecutionPostingCursor cursor = openExactCursor(barrel, "alpha");

        assertEquals(0, cursor.next());
        assertTrue(barrel.isLive(0));
        assertEquals(1, cursor.next());
        assertFalse(barrel.isLive(1));
    }

    @Test
    void fieldLengthViewDistinguishesValidZeroFromUnavailableEvidence() {
        final ExecutionBarrel barrel = executionBarrel("", "alpha beta");
        final ExecutionFieldLengthView view = new ExecutionFieldLengthView();

        assertTrue(barrel.scoringStatistics().bindFieldLengthView(FIELD_ID, view));
        assertEquals(0, view.lengthOrUnavailable(0));
        assertEquals(2, view.lengthOrUnavailable(1));
        assertFalse(barrel.scoringStatistics().bindFieldLengthView(MISSING_FIELD_ID, view));
    }

    @Test
    void measuredScoringStatisticsTreatZeroLengthAsAbsent() {
        final ExecutionBarrel barrel = executionScoringBarrel(scoringSchema(FieldStatisticsProfile.measuredInt32FieldLength()),
                "", "alpha beta", "gamma");

        final ExecutionScoringFieldStatistics statistics = barrel.scoringStatistics().fieldStatistics(FIELD_ID);

        assertEquals(ExecutionScoringFieldStatisticsStatus.PRESENT, statistics.status());
        assertEquals(2L, statistics.fieldDocumentCount());
        assertEquals(3L, statistics.fieldLengthSum());
    }

    @Test
    void constantScoringStatisticsUseFieldPostingPopulationAndExplicitLength() {
        final ExecutionBarrel barrel = executionScoringBarrel(scoringSchema(FieldStatisticsProfile.constantLength(5)),
                "", "alpha beta");

        final ExecutionScoringFieldStatistics statistics = barrel.scoringStatistics().fieldStatistics(FIELD_ID);
        final ExecutionDocumentFieldStatistics documentFieldStatistics =
                barrel.scoringStatistics().documentFieldStatistics(FIELD_ID);
        final ExecutionFieldLengthView view = new ExecutionFieldLengthView();

        assertEquals(ExecutionScoringFieldStatisticsStatus.PRESENT, statistics.status());
        assertEquals(ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH, statistics.documentFieldProfile());
        assertEquals(0, statistics.documentFieldRecordSizeBytes());
        assertEquals(1L, statistics.fieldDocumentCount());
        assertEquals(5L, statistics.fieldLengthSum());
        assertEquals(5, statistics.constantLength());
        assertEquals(ExecutionScoringFieldStatisticsStatus.PRESENT, documentFieldStatistics.status());
        assertEquals(ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH, documentFieldStatistics.profile());
        assertEquals(0, documentFieldStatistics.recordSizeBytes());
        assertTrue(barrel.scoringStatistics().bindFieldLengthView(FIELD_ID, view));
        assertEquals(5, view.lengthOrUnavailable(1));
    }

    @Test
    void scoringStatisticsExposeAbsentAndUnavailableSeparately() {
        final ExecutionBarrel schemaBacked = executionScoringBarrel(
                scoringSchema(FieldStatisticsProfile.measuredInt32FieldLength()),
                "alpha");
        final ExecutionBarrel legacy = executionUnscoredBarrel("alpha");
        final ExecutionFieldLengthView legacyView = new ExecutionFieldLengthView();

        assertEquals(ExecutionScoringFieldStatisticsStatus.ABSENT,
                schemaBacked.scoringStatistics().fieldStatistics(MISSING_FIELD_ID).status());
        assertEquals(ExecutionScoringFieldStatisticsStatus.UNAVAILABLE,
                legacy.scoringStatistics().fieldStatistics(FIELD_ID).status());
        assertFalse(legacy.scoringStatistics().bindFieldLengthView(FIELD_ID, legacyView));
    }

    @Test
    void termDocumentFrequencyUsesPostingCountEvidence() {
        final ExecutionBarrel barrel = executionScoringBarrel(
                scoringSchema(FieldStatisticsProfile.measuredInt32FieldLength()),
                "alpha beta", "alpha", "gamma");
        final TermHash alpha = termHash("alpha");
        final TermHash missing = termHash("missing");

        assertEquals(2L, barrel.scoringStatistics().termDocumentFrequency(FIELD_ID, alpha.high(), alpha.low()));
        assertEquals(0L, barrel.scoringStatistics().termDocumentFrequency(FIELD_ID, missing.high(), missing.low()));
    }

    @Test
    void barrelScopeStatisticsExposeRootCountsAndScopes() {
        final ExecutionBarrel barrel = executionScoringBarrel(
                scoringSchema(FieldStatisticsProfile.measuredInt32FieldLength()),
                "alpha beta", "alpha", "gamma");

        final ExecutionScoringBarrelStatistics statistics = barrel.scoringStatistics().barrelStatistics();

        assertEquals(ExecutionScoringFieldStatisticsStatus.PRESENT, statistics.status());
        assertEquals(3, statistics.maxDoc());
        assertEquals(1, statistics.fieldStatisticsCount());
        assertTrue(statistics.termStatisticsCount() >= 3);
        assertEquals(1, statistics.documentFieldProfileCount());
        assertScopeSupported(statistics, ExecutionScoringStatisticScope.BARREL);
        assertScopeSupported(statistics, ExecutionScoringStatisticScope.FIELD);
        assertScopeSupported(statistics, ExecutionScoringStatisticScope.TERM);
        assertScopeSupported(statistics, ExecutionScoringStatisticScope.DOCUMENT_FIELD);
    }

    @Test
    void reopenedPersistentSnapshotProvidesExactCursorAndFieldLengths() throws IOException {
        final ResidentPersistentOpenOptions options = persistentScoringOptions();
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, options)) {
            kernel.applyMutations(List.of(
                    new AddDocument(document("doc-0", "")),
                    new AddDocument(document("doc-1", "alpha alpha")),
                    new AddDocument(document("doc-2", "alpha beta gamma"))));
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, options);
                ResidentQueryExecutionSnapshot snapshot = new ResidentQueryExecutionSnapshot(
                        (ResidentReaderSnapshot) reopened.acquireReaderSnapshot())) {
            assertEquals(3, snapshot.barrelCount());
            final ExecutionBarrel emptyBarrel = snapshot.barrel(0);
            final ExecutionBarrel repeatedAlphaBarrel = snapshot.barrel(1);
            final ExecutionBarrel mixedAlphaBarrel = snapshot.barrel(2);
            final ExecutionPostingCursor emptyCursor = openExactCursor(emptyBarrel, "alpha");
            final ExecutionPostingCursor repeatedAlphaCursor = openExactCursor(repeatedAlphaBarrel, "alpha");
            final ExecutionPostingCursor mixedAlphaCursor = openExactCursor(mixedAlphaBarrel, "alpha");
            final ExecutionFieldLengthView emptyLengthView = new ExecutionFieldLengthView();
            final ExecutionFieldLengthView repeatedAlphaLengthView = new ExecutionFieldLengthView();
            final ExecutionFieldLengthView mixedAlphaLengthView = new ExecutionFieldLengthView();

            assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, emptyCursor.next());
            assertEquals(0, repeatedAlphaCursor.next());
            assertEquals(2, repeatedAlphaCursor.frequency());
            assertEquals(0, mixedAlphaCursor.advanceTo(0));
            assertEquals(1, mixedAlphaCursor.frequency());
            assertTrue(emptyBarrel.scoringStatistics().bindFieldLengthView(FIELD_ID, emptyLengthView));
            assertTrue(repeatedAlphaBarrel.scoringStatistics().bindFieldLengthView(FIELD_ID, repeatedAlphaLengthView));
            assertTrue(mixedAlphaBarrel.scoringStatistics().bindFieldLengthView(FIELD_ID, mixedAlphaLengthView));
            assertEquals(0, emptyLengthView.lengthOrUnavailable(0));
            assertEquals(2, repeatedAlphaLengthView.lengthOrUnavailable(0));
            assertEquals(3, mixedAlphaLengthView.lengthOrUnavailable(0));
            assertFalse(emptyBarrel.scoringStatistics().bindFieldLengthView(MISSING_FIELD_ID, emptyLengthView));
        }
    }

    @Test
    void reopenedPersistentSnapshotProvidesScoringFieldStatistics() throws IOException {
        final ResidentPersistentOpenOptions options = persistentScoringOptions();
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, options)) {
            kernel.applyMutations(List.of(
                    new AddDocument(document("doc-0", "")),
                    new AddDocument(document("doc-1", "alpha alpha")),
                    new AddDocument(document("doc-2", "alpha beta gamma"))));
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, options);
                ResidentQueryExecutionSnapshot snapshot = new ResidentQueryExecutionSnapshot(
                        (ResidentReaderSnapshot) reopened.acquireReaderSnapshot())) {
            assertEquals(3, snapshot.barrelCount());
            final ExecutionBarrel emptyBarrel = snapshot.barrel(0);
            final ExecutionBarrel repeatedAlphaBarrel = snapshot.barrel(1);
            final ExecutionBarrel mixedAlphaBarrel = snapshot.barrel(2);

            assertEquals(0L, emptyBarrel.scoringStatistics().fieldStatistics(FIELD_ID).fieldDocumentCount());
            assertEquals(0L, emptyBarrel.scoringStatistics().fieldStatistics(FIELD_ID).fieldLengthSum());
            assertEquals(1L, repeatedAlphaBarrel.scoringStatistics().fieldStatistics(FIELD_ID).fieldDocumentCount());
            assertEquals(2L, repeatedAlphaBarrel.scoringStatistics().fieldStatistics(FIELD_ID).fieldLengthSum());
            assertEquals(1L, mixedAlphaBarrel.scoringStatistics().fieldStatistics(FIELD_ID).fieldDocumentCount());
            assertEquals(3L, mixedAlphaBarrel.scoringStatistics().fieldStatistics(FIELD_ID).fieldLengthSum());
        }
    }

    @Test
    void residentAdapterReturnsRamPositionsForKnownCandidate() {
        final ResidentBarrelReader reader = new ResidentBarrelReader(
                13L,
                positionalBarrel("alpha beta alpha", "beta alpha"),
                positionalSchema());
        final TermHash hash = positionalTermHash("alpha");
        try (ExecutionPositionAccess access = reader.openPositionAccess(0)) {
            final ExecutionPositionCursor cursor = access.openCursor();
            final ExecutionPositionWindow window = new ExecutionPositionWindow(new int[1]);

            assertEquals(ExecutionPositionStatus.SUCCESS, cursor.reset(
                    0,
                    FIELD_ID,
                    hash.high(),
                    hash.low(),
                    0,
                    1,
                    8));
            assertEquals(1, cursor.fillNext(window));
            assertArrayEquals(new int[] {0}, Arrays.copyOf(window.positions(), window.count()));
            assertEquals(1, window.transformedPositionAt(0));
            assertEquals(1, cursor.advanceTo(3, window));
            assertArrayEquals(new int[] {2}, Arrays.copyOf(window.positions(), window.count()));
            assertEquals(ExecutionPositionStatus.EXHAUSTED, cursor.status());
        }
    }

    @Test
    void residentAdapterReturnsPersistentPositionsForKnownCandidate() throws IOException {
        final ResidentPersistentOpenOptions options = persistentPositionalOptions();
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, options)) {
            kernel.applyMutations(List.of(new AddDocument(document("doc-0", "alpha beta alpha"))));
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, options);
                ResidentQueryExecutionSnapshot snapshot = new ResidentQueryExecutionSnapshot(
                        (ResidentReaderSnapshot) reopened.acquireReaderSnapshot())) {
            final TermHash hash = positionalTermHash("alpha");
            try (ExecutionPositionAccess access = snapshot.openPositionAccess(0)) {
                final ExecutionPositionCursor cursor = access.openCursor();
                final ExecutionPositionWindow window = new ExecutionPositionWindow(new int[4]);

                assertEquals(ExecutionPositionStatus.SUCCESS, cursor.reset(
                        0,
                        FIELD_ID,
                        hash.high(),
                        hash.low(),
                        0,
                        0,
                        8));
                assertEquals(2, cursor.fillNext(window));
                assertArrayEquals(new int[] {0, 2}, Arrays.copyOf(window.positions(), window.count()));
                assertTrue(window.exhausted());
            }
        }
    }

    @Test
    void phraseVerifierChecksRamPositionalCandidateThroughResidentAdapter() {
        final ResidentBarrelReader reader = new ResidentBarrelReader(
                13L,
                positionalBarrel("alpha beta alpha", "alpha gamma"),
                positionalSchema());
        final TermHash alpha = positionalTermHash("alpha");
        final TermHash beta = positionalTermHash("beta");
        try (ExecutionPositionAccess access = reader.openPositionAccess(0)) {
            final PhraseProximityVerifier verifier = new PhraseProximityVerifier(
                    access,
                    PhraseProximityOptions.defaults(),
                    2);

            assertEquals(
                    PhraseProximityVerificationStatus.MATCH,
                    verifier.verifyPhrase(
                            0,
                            FIELD_ID,
                            new long[] {alpha.high(), beta.high(), alpha.high()},
                            new long[] {alpha.low(), beta.low(), alpha.low()},
                            3,
                            0));
            assertEquals(
                    PhraseProximityVerificationStatus.CANDIDATE_DOES_NOT_HAVE_TERM,
                    verifier.verifyPhrase(
                            1,
                            FIELD_ID,
                            new long[] {alpha.high(), beta.high()},
                            new long[] {alpha.low(), beta.low()},
                            2,
                            1));
        }
    }

    @Test
    void phraseVerifierChecksReopenedPersistentRepeatedTermCandidateThroughResidentAdapter() throws IOException {
        final ResidentPersistentOpenOptions options = persistentPositionalOptions();
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, options)) {
            kernel.applyMutations(List.of(new AddDocument(document("doc-0", "alpha beta alpha"))));
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, options);
                ResidentQueryExecutionSnapshot snapshot = new ResidentQueryExecutionSnapshot(
                        (ResidentReaderSnapshot) reopened.acquireReaderSnapshot())) {
            final TermHash alpha = positionalTermHash("alpha");
            final TermHash beta = positionalTermHash("beta");
            try (ExecutionPositionAccess access = snapshot.openPositionAccess(0)) {
                final PhraseProximityVerifier verifier = new PhraseProximityVerifier(
                        access,
                        PhraseProximityOptions.defaults(),
                        1);

                assertEquals(
                        PhraseProximityVerificationStatus.MATCH,
                        verifier.verifyPhrase(
                                0,
                                FIELD_ID,
                                new long[] {alpha.high(), beta.high(), alpha.high()},
                                new long[] {alpha.low(), beta.low(), alpha.low()},
                                3,
                                0));
            }
        }
    }

    @Test
    void phraseVerifierReadsInlineOnlyPositionMixedShiftedStreamsAfterReopen() throws IOException {
        final ResidentG5PositionProfile inlineOnly = ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                10_000,
                16,
                64,
                512,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);

        assertShiftedPhraseCounts(
                inlineOnly,
                shiftedMergePositiveDocument(),
                PhraseProximityVerificationStatus.MATCH,
                1);
        assertShiftedPhraseCounts(
                inlineOnly,
                shiftedMergeNegativeDocument(),
                PhraseProximityVerificationStatus.NO_MATCH,
                0);
    }

    @Test
    void phraseVerifierReadsExternalOnlyShiftedStreamsAfterReopen() throws IOException {
        assertShiftedPhraseCounts(
                ResidentG5PositionProfile.externalOnly(),
                shiftedMergePositiveDocument(),
                PhraseProximityVerificationStatus.MATCH,
                1);
        assertShiftedPhraseCounts(
                ResidentG5PositionProfile.externalOnly(),
                shiftedMergeNegativeDocument(),
                PhraseProximityVerificationStatus.NO_MATCH,
                0);
    }

    @Test
    void phraseVerifierReadsMixedInlineAndExternalShiftedStreamsAfterReopen() throws IOException {
        final ResidentG5PositionProfile mixedShortExternalLong = ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                10_000,
                2,
                64,
                512,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);

        assertShiftedPhraseCounts(
                mixedShortExternalLong,
                shiftedMergePositiveDocument(),
                PhraseProximityVerificationStatus.MATCH,
                1);
        assertShiftedPhraseCounts(
                mixedShortExternalLong,
                shiftedMergeNegativeDocument(),
                PhraseProximityVerificationStatus.NO_MATCH,
                0);
    }

    @Test
    void phraseVerifierProducesSameResultsForOptimizedAndMirroredMixedStorageAfterReopen() throws IOException {
        final ResidentG5PositionProfile optimized = ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED,
                10_000,
                2,
                64,
                512,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);
        final ResidentG5PositionProfile mirrored = optimized.withMixedStorageMode(
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED);

        assertShiftedPhraseCounts(
                optimized,
                shiftedMergePositiveDocument(),
                PhraseProximityVerificationStatus.MATCH,
                1);
        assertShiftedPhraseCounts(
                mirrored,
                shiftedMergePositiveDocument(),
                PhraseProximityVerificationStatus.MATCH,
                1);
        assertShiftedPhraseCounts(
                optimized,
                shiftedMergeNegativeDocument(),
                PhraseProximityVerificationStatus.NO_MATCH,
                0);
        assertShiftedPhraseCounts(
                mirrored,
                shiftedMergeNegativeDocument(),
                PhraseProximityVerificationStatus.NO_MATCH,
                0);
    }

    @Test
    void phraseVerifierReadsPositionMixedStreamsAcrossReopenedPersistentBarrels() throws IOException {
        final ResidentG5PositionProfile mixedShortExternalLong = ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                10_000,
                2,
                64,
                512,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);
        final ResidentPersistentOpenOptions options =
                persistentPositionalOptions(new ResidentBarrelConfig(128, 8_192, 64))
                        .withG5PositionProfile(mixedShortExternalLong);
        final List<DocumentMutation> documents = manyShiftedMergeDocuments(96);
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, options)) {
            kernel.applyMutations(documents);
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, options);
                ResidentQueryExecutionSnapshot snapshot = new ResidentQueryExecutionSnapshot(
                        (ResidentReaderSnapshot) reopened.acquireReaderSnapshot())) {
            assertEquals(96, snapshot.barrelCount());
            assertReopenedBarrelShiftedPhrase(snapshot, 0);
            assertReopenedBarrelShiftedPhrase(snapshot, 95);
        }
    }

    @Test
    void repeatedPositionCursorsHaveIndependentState() {
        final ResidentBarrelReader reader = new ResidentBarrelReader(
                13L,
                positionalBarrel("alpha beta alpha"),
                positionalSchema());
        final TermHash hash = positionalTermHash("alpha");
        try (ExecutionPositionAccess access = reader.openPositionAccess(0)) {
            final ExecutionPositionCursor first = access.openCursor();
            final ExecutionPositionCursor second = access.openCursor();
            final ExecutionPositionWindow firstWindow = new ExecutionPositionWindow(new int[1]);
            final ExecutionPositionWindow secondWindow = new ExecutionPositionWindow(new int[2]);

            assertEquals(ExecutionPositionStatus.SUCCESS, first.reset(0, FIELD_ID, hash.high(), hash.low(), 0, 0, 8));
            assertEquals(ExecutionPositionStatus.SUCCESS, second.reset(0, FIELD_ID, hash.high(), hash.low(), 0, 0, 8));
            assertEquals(1, first.fillNext(firstWindow));
            assertEquals(2, second.fillNext(secondWindow));
            assertArrayEquals(new int[] {0}, Arrays.copyOf(firstWindow.positions(), firstWindow.count()));
            assertArrayEquals(new int[] {0, 2}, Arrays.copyOf(secondWindow.positions(), secondWindow.count()));
        }
    }

    @Test
    void positionAccessReportsNoTermAndNoPositionEvidenceAsStatuses() {
        final ResidentBarrelReader positionalReader = new ResidentBarrelReader(
                13L,
                positionalBarrel("alpha"),
                positionalSchema());
        final TermHash missing = positionalTermHash("missing");
        try (ExecutionPositionAccess access = positionalReader.openPositionAccess(0)) {
            assertEquals(ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM,
                    access.openCursor().reset(0, FIELD_ID, missing.high(), missing.low(), 0, 0, 8));
        }

        final ResidentBarrelReader nonPositionalReader = new ResidentBarrelReader(13L, barrel("alpha"));
        final TermHash alpha = termHash("alpha");
        try (ExecutionPositionAccess access = nonPositionalReader.openPositionAccess(0)) {
            assertEquals(ExecutionPositionStatus.NO_POSITION_EVIDENCE,
                    access.openCursor().reset(0, FIELD_ID, alpha.high(), alpha.low(), 0, 0, 8));
        }
    }

    @Test
    void exactExecutionOnPositionalBarrelDoesNotRequirePositionAccess() {
        final ExecutionBarrel barrel = new ResidentQueryExecutionBarrel(new ResidentBarrelReader(
                13L,
                positionalBarrel("alpha beta alpha"),
                positionalSchema()));
        final TermHash hash = positionalTermHash("alpha");
        final ExecutionPostingCursor cursor = barrel.bindExactTerm(FIELD_ID, hash.high(), hash.low()).openCursor();

        assertEquals(0, cursor.next());
        assertEquals(2, cursor.frequency());
        assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, cursor.next());
    }

    @Test
    void materializationCallbackExposesPrimitiveLocalHitIdentity() {
        final ExecutionBarrel barrel = executionBarrel("alpha");
        final RecordingHitSink sink = new RecordingHitSink();

        barrel.materializeLocalHit(0, sink);

        assertEquals(11L, sink.barrelId);
        assertEquals(0L, sink.barrelGeneration);
        assertEquals(0, sink.localDocId);
    }

    @Test
    void exactExecutorRunsAgainstInMemoryResidentPorts() {
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(executionBarrel("alpha alpha", "alpha beta", "beta")),
                exactRequest("alpha", 10));

        assertEquals(ExactTermExecutionStatus.SUCCESS, result.status());
        assertEquals(2L, result.totalHits());
        assertEquals(2, result.hits().size());
        assertExactHit(result.hits().get(0), 11L, 0, 1);
        assertExactHit(result.hits().get(1), 11L, 0, 0);
        assertTrue(result.hits().get(0).score() > result.hits().get(1).score());
        assertTrue(result.hits().get(1).score() < 0.0D);
    }

    @Test
    void exactExecutorFiltersDeletedResidentHits() {
        final ResidentBarrelReader reader = new ResidentBarrelReader(
                new ResidentIndexedBarrel(
                        7L,
                        0L,
                        barrel("alpha alpha", "alpha"),
                        scoringSchema(FieldStatisticsProfile.measuredInt32FieldLength())),
                new FilteringLiveDocs(2, 0));
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(new ResidentQueryExecutionBarrel(reader)),
                exactRequest("alpha", 10));

        assertEquals(ExactTermExecutionStatus.SUCCESS, result.status());
        assertEquals(1L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertExactHit(result.hits().get(0), 7L, 0, 1);
    }

    @Test
    void exactExecutorRespectsTopNOverResidentPorts() {
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(executionBarrel("alpha", "alpha alpha", "alpha")),
                exactRequest("alpha", 1));

        assertEquals(3L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertEquals(0, result.hits().get(0).localDocId());
    }

    @Test
    void exactExecutorRunsAgainstReopenedPersistentResidentPorts() throws IOException {
        final ResidentPersistentOpenOptions options = persistentScoringOptions();
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, options)) {
            kernel.applyMutations(List.of(
                    new AddDocument(document("doc-0", "")),
                    new AddDocument(document("doc-1", "alpha alpha")),
                    new AddDocument(document("doc-2", "alpha beta gamma"))));
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, options);
                ResidentQueryExecutionSnapshot snapshot = new ResidentQueryExecutionSnapshot(
                        (ResidentReaderSnapshot) reopened.acquireReaderSnapshot())) {
            final ExactTermExecutionResult result = new ExactTermExecutor().execute(snapshot, exactRequest("alpha", 10));

            assertEquals(ExactTermExecutionStatus.SUCCESS, result.status());
            assertEquals(2L, result.totalHits());
            assertEquals(2, result.hits().size());
            assertExactHit(result.hits().get(0), 2L, 2L, 0);
            assertExactHit(result.hits().get(1), 1L, 1L, 0);
        }
    }

    @Test
    void adapterRejectsInvalidCursorAndLengthInputs() {
        final ExecutionBarrel barrel = executionBarrel("alpha");
        final TermHash alpha = termHash("alpha");
        final ExecutionFieldLengthView view = new ExecutionFieldLengthView();

        assertThrows(IllegalArgumentException.class, () -> barrel.bindExactTerm(-1, alpha.high(), alpha.low()));
        assertThrows(IllegalArgumentException.class,
                () -> barrel.bindExactTerm(FIELD_ID, alpha.high(), alpha.low()).openCursor().advanceTo(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> barrel.isLive(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> barrel.isLive(7));
        assertTrue(barrel.scoringStatistics().bindFieldLengthView(FIELD_ID, view));
        assertThrows(IndexOutOfBoundsException.class, () -> view.lengthOrUnavailable(7));
        assertThrows(IndexOutOfBoundsException.class, () -> barrel.materializeLocalHit(7, new RecordingHitSink()));
    }

    private static ExpectedPosting expectedByRepeatedNext(final int target) {
        final ExecutionPostingCursor cursor = openExactCursor(executionBarrel(
                "alpha alpha",
                "beta",
                "alpha beta",
                "gamma",
                "alpha"), "alpha");
        int localDocId = cursor.next();
        while (localDocId != ExecutionPostingCursor.NO_MORE_DOCS && localDocId < target) {
            localDocId = cursor.next();
        }
        return new ExpectedPosting(localDocId, cursor.frequency());
    }

    private static ExecutionBarrel executionBarrel(final String... documents) {
        return executionScoringBarrel(scoringSchema(FieldStatisticsProfile.measuredInt32FieldLength()), documents);
    }

    private static ExecutionBarrel executionUnscoredBarrel(final String... documents) {
        return new ResidentQueryExecutionBarrel(new ResidentBarrelReader(11L, barrel(documents)));
    }

    private static ExecutionBarrel executionScoringBarrel(
            final SchemaSnapshot schemaSnapshot,
            final String... documents) {
        return new ResidentQueryExecutionBarrel(new ResidentBarrelReader(11L, barrel(documents), schemaSnapshot));
    }

    private static ExecutionPostingCursor openExactCursor(final ExecutionBarrel barrel, final String term) {
        final TermHash hash = termHash(term);
        return barrel.bindExactTerm(FIELD_ID, hash.high(), hash.low()).openCursor();
    }

    private static ExactTermExecutionRequest exactRequest(final String term, final int topN) {
        final TermHash hash = termHash(term);
        return new ExactTermExecutionRequest(new org.egothor.kernel.api.term.FieldTermKey(
                FIELD_ID,
                hash.high(),
                hash.low()), topN);
    }

    private static org.egothor.kernel.query.execution.ExecutionSnapshot snapshot(final ExecutionBarrel... barrels) {
        return new TestExecutionSnapshot(barrels);
    }

    private static void assertScopeSupported(
            final ExecutionScoringBarrelStatistics statistics,
            final ExecutionScoringStatisticScope scope) {
        assertNotEquals(0, statistics.supportedScopeMask() & (1 << scope.ordinal()));
    }

    private static void assertExactHit(
            final ExactTermExecutionHit hit,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId) {
        assertEquals(barrelId, hit.barrelId());
        assertEquals(barrelGeneration, hit.barrelGeneration());
        assertEquals(localDocId, hit.localDocId());
        assertFalse(Double.isNaN(hit.score()));
    }

    private static ResidentBarrel barrel(final String... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(barrelConfig());
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                projectionPlan(),
                hash(),
                IngestProfile.defaultProfile());
        for (int index = 0; index < documents.length; index++) {
            assertEquals(BarrelAddStatus.ADDED,
                    assembler.tryAdd(compiler.compile(document("doc-" + index, documents[index]))).status());
        }
        return assembler.seal();
    }

    private static ResidentBarrel positionalBarrel(final String... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(barrelConfig());
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                positionalProjectionPlan(),
                hash(),
                IngestProfile.defaultProfile());
        for (int index = 0; index < documents.length; index++) {
            assertEquals(BarrelAddStatus.ADDED,
                    assembler.tryAdd(compiler.compile(document("doc-" + index, documents[index]))).status());
        }
        return assembler.seal();
    }

    private static TermHash termHash(final String term) {
        return termHash(term, ANALYZER_ID);
    }

    private static TermHash positionalTermHash(final String term) {
        return termHash(term, POSITIONAL_ANALYZER_ID);
    }

    private static TermHash termHash(final String term, final AnalyzerId analyzerId) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        return hash().hash(analyzerId, bytes, 0, bytes.length);
    }

    private static StaticFieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static StaticFieldProjectionPlan positionalProjectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                POSITIONAL_ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static Fnv1aTermHashFunction hash() {
        return new Fnv1aTermHashFunction();
    }

    private static ResidentBarrelConfig barrelConfig() {
        return new ResidentBarrelConfig(16, 128, 64);
    }

    private static ResidentPersistentOpenOptions persistentScoringOptions() {
        final SchemaSnapshot schema = scoringSchema(FieldStatisticsProfile.measuredInt32FieldLength());
        return ResidentPersistentOpenOptions.defaults(
                projectionPlan(),
                hash(),
                IngestProfile.defaultProfile(),
                barrelConfig(),
                schema,
                ResidentPersistentCompatibilityMetadata.derive(
                        schema,
                        "fnv1a-128",
                        0,
                        "fnv1a-default",
                        "projection-body-field-2-analyzer-3-scoring-v1",
                        IngestProfile.defaultProfile(),
                        barrelConfig()));
    }

    private static ResidentPersistentOpenOptions persistentPositionalOptions() {
        return persistentPositionalOptions(barrelConfig());
    }

    private static ResidentPersistentOpenOptions persistentPositionalOptions(final ResidentBarrelConfig config) {
        return ResidentPersistentOpenOptions.defaults(
                positionalProjectionPlan(),
                hash(),
                IngestProfile.defaultProfile(),
                config,
                positionalSchema(),
                ResidentPersistentCompatibilityMetadata.derive(
                        positionalSchema(),
                        "fnv1a-128",
                        0,
                        "fnv1a-default",
                        "projection-body-field-2-positional-analyzer-v1",
                        IngestProfile.defaultProfile(),
                        config));
    }

    private void assertShiftedPhraseCounts(
            final ResidentG5PositionProfile profile,
            final String documentText,
            final PhraseProximityVerificationStatus expectedStatus,
            final int expectedCount) throws IOException {
        final ResidentPersistentOpenOptions options = persistentPositionalOptions()
                .withG5PositionProfile(profile)
                .withCompactG5PostingEvidence(true);
        final Path root = this.tempDir.resolve("phrase-" + this.phraseRootSequence);
        this.phraseRootSequence++;
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(root, options)) {
            kernel.applyMutations(List.of(new AddDocument(document("doc-0", documentText))));
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(root, options);
                ResidentQueryExecutionSnapshot snapshot = new ResidentQueryExecutionSnapshot(
                        (ResidentReaderSnapshot) reopened.acquireReaderSnapshot())) {
            try (ExecutionPositionAccess access = snapshot.openPositionAccess(0)) {
                final PhraseProximityVerifier verifier = new PhraseProximityVerifier(
                        access,
                        PhraseProximityOptions.defaults(),
                        1);

                assertEquals(
                        expectedStatus,
                        verifier.countPhraseMatches(
                                0,
                                FIELD_ID,
                                phraseHighs("alpha", "beta", "gamma"),
                                phraseLows("alpha", "beta", "gamma"),
                                3,
                                0));
                assertEquals(expectedCount, verifier.matchCount(0));
            }
        }
    }

    private static void assertReopenedBarrelShiftedPhrase(
            final ResidentQueryExecutionSnapshot snapshot,
            final int barrelOrdinal) {
        try (ExecutionPositionAccess access = snapshot.openPositionAccess(barrelOrdinal)) {
            final PhraseProximityVerifier verifier = new PhraseProximityVerifier(
                    access,
                    PhraseProximityOptions.defaults(),
                    1);

            assertEquals(
                    PhraseProximityVerificationStatus.MATCH,
                    verifier.countPhraseMatches(
                            0,
                            FIELD_ID,
                            phraseHighs("alpha", "beta", "gamma"),
                            phraseLows("alpha", "beta", "gamma"),
                            3,
                            0));
            assertEquals(1, verifier.matchCount(0));
        }
    }

    private static List<DocumentMutation> manyShiftedMergeDocuments(final int count) {
        final DocumentMutation[] documents = new DocumentMutation[count];
        for (int index = 0; index < count; index++) {
            documents[index] = new AddDocument(document("doc-" + index, shiftedMergePositiveDocument()));
        }
        return List.of(documents);
    }

    private static String shiftedMergePositiveDocument() {
        return repeatedToken("filler", 10)
                + " alpha beta gamma "
                + repeatedToken("filler", 17)
                + " alpha beta "
                + repeatedToken("filler", 8)
                + " gamma "
                + repeatedToken("filler", 9)
                + " gamma";
    }

    private static String shiftedMergeNegativeDocument() {
        return repeatedToken("filler", 10)
                + " alpha beta "
                + repeatedToken("filler", 18)
                + " alpha beta "
                + repeatedToken("filler", 8)
                + " gamma "
                + repeatedToken("filler", 9)
                + " gamma";
    }

    private static String repeatedToken(final String token, final int count) {
        final StringBuilder builder = new StringBuilder(count * (token.length() + 1));
        for (int index = 0; index < count; index++) {
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append(token);
        }
        return builder.toString();
    }

    private static long[] phraseHighs(final String... terms) {
        final long[] highs = new long[terms.length];
        for (int index = 0; index < terms.length; index++) {
            highs[index] = positionalTermHash(terms[index]).high();
        }
        return highs;
    }

    private static long[] phraseLows(final String... terms) {
        final long[] lows = new long[terms.length];
        for (int index = 0; index < terms.length; index++) {
            lows[index] = positionalTermHash(terms[index]).low();
        }
        return lows;
    }

    private static SchemaSnapshot scoringSchema(final FieldStatisticsProfile statisticsProfile) {
        final AnalyzerProfileDescriptor analyzer = new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("g9b-scoring-fixture", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        return new SchemaSnapshot(
                8L,
                List.of(new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        analyzer.analyzerId(),
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH),
                        statisticsProfile)),
                List.of(new FieldGroup("_text", List.of(new FieldId(FIELD_ID)))),
                List.of(analyzer));
    }

    private static SchemaSnapshot positionalSchema() {
        return new SchemaSnapshot(
                7L,
                List.of(new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        POSITIONAL_ANALYZER_ID,
                        List.of(
                                FieldCapability.EXACT_TERM_SEARCH,
                                FieldCapability.FULL_TEXT_SEARCH,
                                FieldCapability.POSITIONAL_SEARCH))),
                List.of(new FieldGroup("_text", List.of(new FieldId(FIELD_ID)))),
                List.of(POSITIONAL_ANALYZER));
    }

    private static AnalyzerProfileDescriptor positionalAnalyzer() {
        return new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("g8b-position-fixture", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static DocumentInput document(final String externalId, final String body) {
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(new DocumentField(FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private record ExpectedPosting(int localDocId, int frequency) {
    }

    private static final class FilteringLiveDocs implements LiveDocsView {

        private final int maxDoc;
        private final int deletedDoc;

        private FilteringLiveDocs(final int maxDoc, final int deletedDoc) {
            this.maxDoc = maxDoc;
            this.deletedDoc = deletedDoc;
        }

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IllegalArgumentException("localDocId is outside the test live-doc range: " + localDocId);
            }
            return localDocId != this.deletedDoc;
        }

        @Override
        public int maxDoc() {
            return this.maxDoc;
        }

        @Override
        public int liveCount() {
            return this.maxDoc - 1;
        }
    }

    private static final class RecordingHitSink implements ExecutionHitSink {

        private long barrelId;
        private long barrelGeneration;
        private int localDocId;

        @Override
        public void accept(final long barrelId, final long barrelGeneration, final int localDocId) {
            this.barrelId = barrelId;
            this.barrelGeneration = barrelGeneration;
            this.localDocId = localDocId;
        }
    }

    private static final class TestExecutionSnapshot implements org.egothor.kernel.query.execution.ExecutionSnapshot {

        private final ExecutionBarrel[] barrels;

        private TestExecutionSnapshot(final ExecutionBarrel[] barrels) {
            this.barrels = barrels;
        }

        @Override
        public int barrelCount() {
            return this.barrels.length;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            return this.barrels[index];
        }
    }
}
