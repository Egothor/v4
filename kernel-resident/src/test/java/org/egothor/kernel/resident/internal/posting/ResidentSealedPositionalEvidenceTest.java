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

package org.egothor.kernel.resident.internal.posting;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentMetadataIndex;
import org.junit.jupiter.api.Test;

final class ResidentSealedPositionalEvidenceTest {

    private static final int FIELD = 2;
    private static final int OTHER_FIELD = 5;
    private static final long HIGH = 11L;
    private static final long LOW = 17L;
    private static final long OTHER_HIGH = 13L;
    private static final long OTHER_LOW = 19L;

    @Test
    void duplicateTripleSealsToOnePosition() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(4);

        carrier.append(FIELD, HIGH, LOW, 0, 4, 1);
        carrier.append(FIELD, HIGH, LOW, 0, 4, 1);

        assertPositions(carrier.seal(1), FIELD, HIGH, LOW, 0, new int[] {4});
    }

    @Test
    void repeatedTermInOneDocumentSealsStrictPositionList() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(4);

        carrier.append(FIELD, HIGH, LOW, 0, 7, 1);
        carrier.append(FIELD, HIGH, LOW, 0, 0, 1);
        carrier.append(FIELD, HIGH, LOW, 0, 3, 1);

        final ResidentSealedPositionalEvidence evidence = carrier.seal(1);

        assertPositions(evidence, FIELD, HIGH, LOW, 0, new int[] {0, 3, 7});
        assertEquals(3, evidence.postingPositionCount(0));
    }

    @Test
    void unorderedRamInputSealsIntoDeterministicTermDocPositionOrder() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(8);

        carrier.append(OTHER_FIELD, OTHER_HIGH, OTHER_LOW, 1, 3, 2);
        carrier.append(FIELD, HIGH, LOW, 1, 2, 2);
        carrier.append(FIELD, HIGH, LOW, 0, 1, 2);
        carrier.append(OTHER_FIELD, OTHER_HIGH, OTHER_LOW, 0, 5, 2);

        final ResidentSealedPositionalEvidence evidence = carrier.seal(2);

        assertEquals(2, evidence.termCount());
        assertEquals(FIELD, evidence.termFieldId(0));
        assertEquals(OTHER_FIELD, evidence.termFieldId(1));
        assertEquals(0, evidence.postingLocalDocId(evidence.postingGroupStart(0)));
        assertEquals(1, evidence.postingLocalDocId(evidence.postingGroupStart(0) + 1));
        assertPositions(evidence, FIELD, HIGH, LOW, 0, new int[] {1});
        assertPositions(evidence, FIELD, HIGH, LOW, 1, new int[] {2});
    }

    @Test
    void stopwordGapsRemainAbsolutePositions() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(2);

        carrier.append(FIELD, HIGH, LOW, 0, 0, 1);
        carrier.append(FIELD, HIGH, LOW, 0, 2, 1);

        assertPositions(carrier.seal(1), FIELD, HIGH, LOW, 0, new int[] {0, 2});
    }

    @Test
    void samePositionAlternativesForDifferentTermsArePreservedSeparately() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(2);

        carrier.append(FIELD, HIGH, LOW, 0, 9, 1);
        carrier.append(FIELD, OTHER_HIGH, OTHER_LOW, 0, 9, 1);

        final ResidentSealedPositionalEvidence evidence = carrier.seal(1);

        assertEquals(2, evidence.termCount());
        assertPositions(evidence, FIELD, HIGH, LOW, 0, new int[] {9});
        assertPositions(evidence, FIELD, OTHER_HIGH, OTHER_LOW, 0, new int[] {9});
    }

    @Test
    void identicalSamePositionAlternativeIsDeduplicated() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(3);

        carrier.append(FIELD, HIGH, LOW, 0, 9, 1);
        carrier.append(FIELD, HIGH, LOW, 0, 9, 1);
        carrier.append(FIELD, HIGH, LOW, 0, 10, 1);

        assertPositions(carrier.seal(1), FIELD, HIGH, LOW, 0, new int[] {9, 10});
    }

    @Test
    void occurrenceCountsAreDerivedFromUniquePositionCountAndMismatchValidationFails() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(3);
        carrier.append(FIELD, HIGH, LOW, 0, 0, 1);
        carrier.append(FIELD, HIGH, LOW, 0, 3, 1);
        final ResidentSealedPositionalEvidence evidence = carrier.seal(1);
        final ResidentEncodedPostingIndex.AggregatedPostings mismatched =
                new ResidentEncodedPostingIndex.AggregatedPostings(
                        new int[] {0, 1},
                        new int[] {0},
                        new int[] {7},
                        new int[] {1});

        final ResidentEncodedPostingIndex.AggregatedPostings derived = evidence.applyPositionCounts(
                mismatched,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                ResidentPositionalFieldSet.of(FIELD));

        assertArrayEquals(new int[] {2}, derived.frequencies());
        assertThrows(
                IllegalArgumentException.class,
                () -> evidence.validateOccurrenceCounts(
                        new int[] {FIELD},
                        new long[] {HIGH},
                        new long[] {LOW},
                        mismatched.starts(),
                        mismatched.localDocIds(),
                        mismatched.frequencies()));
    }

    @Test
    void nonPositionalFieldDoesNotProducePositionalState() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(1);
        final ResidentSealedPositionalEvidence evidence = carrier.seal(1);
        final ResidentEncodedPostingIndex.AggregatedPostings postings =
                new ResidentEncodedPostingIndex.AggregatedPostings(
                        new int[] {0, 1},
                        new int[] {0},
                        new int[] {3},
                        new int[] {1});

        final ResidentEncodedPostingIndex.AggregatedPostings unchanged = evidence.applyPositionCounts(
                postings,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                ResidentPositionalFieldSet.EMPTY);

        assertFalse(evidence.hasPositions());
        assertArrayEquals(new int[] {3}, unchanged.frequencies());
    }

    @Test
    void positionalRouteMissingPositionsFails() {
        final ResidentSealedPositionalEvidence evidence = ResidentSealedPositionalEvidence.empty(1);
        final ResidentEncodedPostingIndex.AggregatedPostings postings =
                new ResidentEncodedPostingIndex.AggregatedPostings(
                        new int[] {0, 1},
                        new int[] {0},
                        new int[] {1},
                        new int[] {1});

        assertThrows(
                IllegalArgumentException.class,
                () -> evidence.applyPositionCounts(
                        postings,
                        new int[] {FIELD},
                        new long[] {HIGH},
                        new long[] {LOW},
                        ResidentPositionalFieldSet.of(FIELD)));
    }

    @Test
    void builderPhaseLocalDocIdValidationUsesCurrentBuilderDomain() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(2);

        carrier.append(FIELD, HIGH, LOW, 1, 0, 2);

        assertEquals(1, carrier.count());
        assertThrows(
                IllegalArgumentException.class,
                () -> carrier.append(FIELD, HIGH, LOW, 2, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> carrier.seal(1));
        assertPositions(carrier.seal(2), FIELD, HIGH, LOW, 1, new int[] {0});
    }

    @Test
    void sealedRamSourceAdapterExposesPositionsWithoutDiskFlush() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(1);
        carrier.append(FIELD, HIGH, LOW, 1, 6, 2);
        final ResidentSealedPositionalEvidence positionalEvidence = carrier.seal(2);
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.fromSortedEvidence(
                64,
                2,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 1},
                new int[] {1},
                new int[] {1},
                ResidentCanonicalTermEvidence.EMPTY,
                positionalEvidence);
        final ResidentPostingEvidenceSource source = new ResidentPostingEvidenceSource(index, new AllLiveDocs(2));

        final ResidentPositionalPostingCursor cursor = source.positionalCursor(FIELD, HIGH, LOW);

        assertTrue(source.hasPositionalEvidence());
        assertTrue(cursor.nextPosting());
        assertEquals(1, cursor.localDocId());
        assertEquals(1, cursor.positionCount());
        assertEquals(6, cursor.positionAt(0));
        assertFalse(cursor.nextPosting());
    }

    @Test
    void sortedEvidenceSourceRejectsFrequencyPositionMismatch() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(2);
        carrier.append(FIELD, HIGH, LOW, 0, 0, 1);
        carrier.append(FIELD, HIGH, LOW, 0, 1, 1);

        assertThrows(
                IllegalArgumentException.class,
                () -> ResidentEncodedPostingIndex.fromSortedEvidence(
                        64,
                        1,
                        new int[] {FIELD},
                        new long[] {HIGH},
                        new long[] {LOW},
                        new int[] {0, 1},
                        new int[] {0},
                        new int[] {1},
                        ResidentCanonicalTermEvidence.EMPTY,
                        carrier.seal(1)));
    }

    @Test
    void sortedEvidenceSourceRejectsPartialPositionalCoverageForTerm() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(1);
        carrier.append(FIELD, HIGH, LOW, 0, 0, 2);

        assertThrows(
                IllegalArgumentException.class,
                () -> ResidentEncodedPostingIndex.fromSortedEvidence(
                        64,
                        2,
                        new int[] {FIELD},
                        new long[] {HIGH},
                        new long[] {LOW},
                        new int[] {0, 2},
                        new int[] {0, 1},
                        new int[] {1, 1},
                        ResidentCanonicalTermEvidence.EMPTY,
                        carrier.seal(2)));
    }

    @Test
    void sortedEvidenceSourceRejectsWholeSelectedPositionalTermOmission() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(1);
        carrier.append(FIELD, HIGH, LOW, 0, 0, 1);

        assertThrows(
                IllegalArgumentException.class,
                () -> ResidentEncodedPostingIndex.fromSortedEvidence(
                        64,
                        1,
                        new int[] {FIELD, FIELD},
                        new long[] {HIGH, OTHER_HIGH},
                        new long[] {LOW, OTHER_LOW},
                        new int[] {0, 1, 2},
                        new int[] {0, 0},
                        new int[] {1, 1},
                        ResidentCanonicalTermEvidence.EMPTY,
                        carrier.seal(1),
                        ResidentPositionalFieldSet.of(FIELD)));
    }

    @Test
    void sortedEvidenceSourceRejectsPositionalLocalDocAbsentFromOrdinaryEvidence() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(1);
        carrier.append(FIELD, HIGH, LOW, 1, 0, 2);

        assertThrows(
                IllegalArgumentException.class,
                () -> ResidentEncodedPostingIndex.fromSortedEvidence(
                        64,
                        2,
                        new int[] {FIELD},
                        new long[] {HIGH},
                        new long[] {LOW},
                        new int[] {0, 1},
                        new int[] {0},
                        new int[] {1},
                        ResidentCanonicalTermEvidence.EMPTY,
                        carrier.seal(2),
                        ResidentPositionalFieldSet.of(FIELD)));
    }

    @Test
    void sealedEvidenceRejectsDuplicatePostingGroups() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new ResidentSealedPositionalEvidence(
                        1,
                        new int[] {FIELD},
                        new long[] {HIGH},
                        new long[] {LOW},
                        new int[] {0, 2},
                        new int[] {0, 0},
                        new int[] {0, 1, 2},
                        new int[] {1, 1},
                        new int[] {0, 1}));
    }

    @Test
    void sealedEvidenceRejectsZeroPositionPostingGroup() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new ResidentSealedPositionalEvidence(
                        1,
                        new int[] {FIELD},
                        new long[] {HIGH},
                        new long[] {LOW},
                        new int[] {0, 1},
                        new int[] {0},
                        new int[] {0, 0},
                        new int[] {0},
                        new int[0]));
    }

    @Test
    void exactPostingLookupRemainsIndependentFromPositionalEvidence() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(2);
        carrier.append(FIELD, HIGH, LOW, 0, 0, 2);
        carrier.append(FIELD, HIGH, LOW, 1, 2, 2);
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.fromSortedEvidence(
                64,
                2,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 2},
                new int[] {0, 1},
                new int[] {1, 1},
                ResidentCanonicalTermEvidence.EMPTY,
                carrier.seal(2));

        assertTrue(index.hasPositionalEvidence());
        assertEquals(2, index.postingCountForFieldTermKey(FIELD, HIGH, LOW));
    }

    @Test
    void replacementMergePreservesLiveRamPositionalEvidence() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(1);
        carrier.append(FIELD, HIGH, LOW, 0, 0, 1);
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.fromSortedEvidence(
                64,
                1,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 1},
                new int[] {0},
                new int[] {1},
                ResidentCanonicalTermEvidence.EMPTY,
                carrier.seal(1),
                ResidentPositionalFieldSet.of(FIELD));

        final ResidentPostingEvidenceMergeResult result =
                ResidentPostingEvidenceMerger.compact(index, new AllLiveDocs(1));

        assertTrue(result.hasReplacement());
        assertTrue(result.replacementIndex().hasPositionalEvidence());
        assertPositions(result.replacementIndex().positionalEvidence(), FIELD, HIGH, LOW, 0, new int[] {0});
    }

    @Test
    void allDeletedPositionalEvidenceDoesNotForceCompactionReplacementFailure() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(1);
        carrier.append(FIELD, HIGH, LOW, 0, 0, 1);
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.fromSortedEvidence(
                64,
                1,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 1},
                new int[] {0},
                new int[] {1},
                ResidentCanonicalTermEvidence.EMPTY,
                carrier.seal(1),
                ResidentPositionalFieldSet.of(FIELD));

        final ResidentPostingEvidenceMergeResult result =
                ResidentPostingEvidenceMerger.compact(index, new NoLiveDocs(1));

        assertFalse(result.hasReplacement());
        assertEquals(0, result.targetMaxDoc());
    }

    @Test
    void deletedOnlyPositionalEvidenceCanBeOmittedFromCompactionWithLiveNonPositionalEvidence() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(1);
        carrier.append(FIELD, HIGH, LOW, 0, 0, 2);
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.fromSortedEvidence(
                64,
                2,
                new int[] {FIELD, OTHER_FIELD},
                new long[] {HIGH, OTHER_HIGH},
                new long[] {LOW, OTHER_LOW},
                new int[] {0, 1, 2},
                new int[] {0, 1},
                new int[] {1, 1},
                ResidentCanonicalTermEvidence.EMPTY,
                carrier.seal(2),
                ResidentPositionalFieldSet.of(FIELD));

        final ResidentPostingEvidenceMergeResult result =
                ResidentPostingEvidenceMerger.compact(index, new SingleLiveDoc(2, 1));

        assertTrue(result.hasReplacement());
        assertFalse(result.replacementIndex().hasPositionalEvidence());
        assertEquals(1, result.replacementIndex().postingCountForFieldTermKey(OTHER_FIELD, OTHER_HIGH, OTHER_LOW));
    }

    @Test
    void mixedLiveDeletedPositionalEvidencePreservesOnlyLivePositions() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(2);
        carrier.append(FIELD, HIGH, LOW, 0, 0, 2);
        carrier.append(FIELD, HIGH, LOW, 1, 1, 2);
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.fromSortedEvidence(
                64,
                2,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 2},
                new int[] {0, 1},
                new int[] {1, 1},
                ResidentCanonicalTermEvidence.EMPTY,
                carrier.seal(2),
                ResidentPositionalFieldSet.of(FIELD));

        final ResidentPostingEvidenceMergeResult result =
                ResidentPostingEvidenceMerger.compact(index, new SingleLiveDoc(2, 1));

        assertTrue(result.hasReplacement());
        assertTrue(result.replacementIndex().hasPositionalEvidence());
        assertEquals(1, result.replacementIndex().postingCountForFieldTermKey(FIELD, HIGH, LOW));
        assertPositions(result.replacementIndex().positionalEvidence(), FIELD, HIGH, LOW, 0, new int[] {1});
    }

    @Test
    void deletedOnlyPositionalEvidenceCanBeOmittedFromMergeWithLiveNonPositionalSource() {
        final ResidentMutablePositionalEvidence carrier = new ResidentMutablePositionalEvidence(1);
        carrier.append(FIELD, HIGH, LOW, 0, 0, 1);
        final ResidentEncodedPostingIndex positionalIndex = ResidentEncodedPostingIndex.fromSortedEvidence(
                64,
                1,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 1},
                new int[] {0},
                new int[] {1},
                ResidentCanonicalTermEvidence.EMPTY,
                carrier.seal(1),
                ResidentPositionalFieldSet.of(FIELD));
        final ResidentEncodedPostingIndex nonPositionalIndex = ResidentEncodedPostingIndex.fromSortedEvidence(
                64,
                1,
                new int[] {OTHER_FIELD},
                new long[] {OTHER_HIGH},
                new long[] {OTHER_LOW},
                new int[] {0, 1},
                new int[] {0},
                new int[] {1});

        final ResidentPostingEvidenceMergeResult result = ResidentPostingEvidenceMerger.merge(
                List.of(
                        new ResidentPostingEvidenceSource(positionalIndex, new NoLiveDocs(1)),
                        new ResidentPostingEvidenceSource(nonPositionalIndex, new AllLiveDocs(1))),
                2,
                64,
                1);

        assertTrue(result.hasReplacement());
        assertFalse(result.replacementIndex().hasPositionalEvidence());
        assertEquals(1, result.replacementIndex().postingCountForFieldTermKey(OTHER_FIELD, OTHER_HIGH, OTHER_LOW));
    }

    @Test
    void externalReplacementReadsOnlyLivePositionRecordsOnDemand() {
        final ResidentEncodedPostingIndex index = externalIndex(
                2,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 2},
                new int[] {0, 1},
                new int[] {1, 1},
                new int[] {100, 200});
        final TrackingExternalPositionRecordReaderFactory factory =
                new TrackingExternalPositionRecordReaderFactory(new int[] {100, 200}, new int[][] {
                        new int[] {0},
                        new int[] {7}
                });

        final ResidentPostingEvidenceMergeResult result = ResidentPostingEvidenceMerger.merge(
                List.of(new ResidentPostingEvidenceSource(
                        index,
                        new SingleLiveDoc(2, 1),
                        ResidentCanonicalTermEvidence.EMPTY,
                        ResidentCanonicalTermEvidenceRequirement.EMPTY,
                        factory)),
                1,
                64,
                1);

        assertTrue(result.hasReplacement());
        assertTrue(result.replacementIndex().hasPositionalEvidence());
        assertPositions(result.replacementIndex().positionalEvidence(), FIELD, HIGH, LOW, 0, new int[] {7});
        assertEquals(1, factory.openReaderCount());
        assertEquals(0, factory.openChecksumVerifiedReaderCount());
        assertEquals(0, factory.validatePrimaryReferencesCount());
        assertEquals(List.of(200), factory.reader().readOffsets());
        assertTrue(factory.reader().closed());
    }

    @Test
    void externalReplacementSkipsDeletedPrimaryPositionReferenceOnDemand() {
        final ResidentEncodedPostingIndex index = externalIndex(
                2,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 2},
                new int[] {0, 1},
                new int[] {1, 1},
                new int[] {999, 200});
        final TrackingExternalPositionRecordReaderFactory factory =
                new TrackingExternalPositionRecordReaderFactory(new int[] {200}, new int[][] {new int[] {7}});

        final ResidentPostingEvidenceMergeResult result = ResidentPostingEvidenceMerger.merge(
                List.of(new ResidentPostingEvidenceSource(
                        index,
                        new SingleLiveDoc(2, 1),
                        ResidentCanonicalTermEvidence.EMPTY,
                        ResidentCanonicalTermEvidenceRequirement.EMPTY,
                        factory)),
                1,
                64,
                1);

        assertTrue(result.hasReplacement());
        assertTrue(result.replacementIndex().hasPositionalEvidence());
        assertPositions(result.replacementIndex().positionalEvidence(), FIELD, HIGH, LOW, 0, new int[] {7});
        assertEquals(1, factory.openReaderCount());
        assertEquals(0, factory.openChecksumVerifiedReaderCount());
        assertEquals(0, factory.validatePrimaryReferencesCount());
        assertEquals(List.of(200), factory.reader().readOffsets());
        assertTrue(factory.reader().closed());
    }

    @Test
    void externalReplacementFailsClosedForMalformedLivePositionRecord() {
        final ResidentEncodedPostingIndex index = externalIndex(
                1,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 1},
                new int[] {0},
                new int[] {1},
                new int[] {100});
        final TrackingExternalPositionRecordReaderFactory factory =
                new TrackingExternalPositionRecordReaderFactory(new int[] {100}, new int[][] {new int[] {3}});
        factory.failOffset(100);

        assertThrows(CorruptBarrelException.class, () -> ResidentPostingEvidenceMerger.merge(
                List.of(new ResidentPostingEvidenceSource(
                        index,
                        new AllLiveDocs(1),
                        ResidentCanonicalTermEvidence.EMPTY,
                        ResidentCanonicalTermEvidenceRequirement.EMPTY,
                        factory)),
                1,
                64,
                1));
        assertEquals(List.of(100), factory.reader().readOffsets());
        assertTrue(factory.reader().closed());
    }

    @Test
    void externalReplacementFailsBeforeScratchAllocationWhenDecodeBoundIsExceeded() {
        final ResidentEncodedPostingIndex index = externalIndex(
                1,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 1},
                new int[] {0},
                new int[] {9},
                new int[] {100});
        final TrackingExternalPositionRecordReaderFactory factory =
                new TrackingExternalPositionRecordReaderFactory(new int[] {100}, new int[][] {new int[] {1}});

        assertThrows(IllegalArgumentException.class, () -> ResidentPostingEvidenceMerger.merge(
                List.of(new ResidentPostingEvidenceSource(
                        index,
                        new AllLiveDocs(1),
                        ResidentCanonicalTermEvidence.EMPTY,
                        ResidentCanonicalTermEvidenceRequirement.EMPTY,
                        factory)),
                1,
                64,
                1));
        assertEquals(0, factory.openReaderCount());
    }

    @Test
    void externalReplacementRejectsFactoryWithoutPrimaryExternalOffsets() {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.fromSortedEvidence(
                64,
                1,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 1},
                new int[] {0},
                new int[] {1});
        final TrackingExternalPositionRecordReaderFactory factory =
                new TrackingExternalPositionRecordReaderFactory(new int[] {100}, new int[][] {new int[] {1}});

        assertThrows(IllegalArgumentException.class, () -> new ResidentPostingEvidenceSource(
                index,
                new AllLiveDocs(1),
                ResidentCanonicalTermEvidence.EMPTY,
                ResidentCanonicalTermEvidenceRequirement.EMPTY,
                factory));
    }

    @Test
    void externalReplacementClosesOpenedReadersWhenLaterSourceFails() {
        final ResidentEncodedPostingIndex first = externalIndex(
                1,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 1},
                new int[] {0},
                new int[] {1},
                new int[] {100});
        final ResidentEncodedPostingIndex second = externalIndex(
                1,
                new int[] {FIELD},
                new long[] {HIGH + 1L},
                new long[] {LOW},
                new int[] {0, 1},
                new int[] {0},
                new int[] {1},
                new int[] {200});
        final TrackingExternalPositionRecordReaderFactory firstFactory =
                new TrackingExternalPositionRecordReaderFactory(new int[] {100}, new int[][] {new int[] {1}});
        final TrackingExternalPositionRecordReaderFactory secondFactory =
                new TrackingExternalPositionRecordReaderFactory(new int[] {200}, new int[][] {new int[] {2}});
        secondFactory.failOpen();

        assertThrows(CorruptBarrelException.class, () -> ResidentPostingEvidenceMerger.merge(
                List.of(
                        new ResidentPostingEvidenceSource(
                                first,
                                new AllLiveDocs(1),
                                ResidentCanonicalTermEvidence.EMPTY,
                                ResidentCanonicalTermEvidenceRequirement.EMPTY,
                                firstFactory),
                        new ResidentPostingEvidenceSource(
                                second,
                                new AllLiveDocs(1),
                                ResidentCanonicalTermEvidence.EMPTY,
                                ResidentCanonicalTermEvidenceRequirement.EMPTY,
                                secondFactory)),
                2,
                64,
                1));
        assertTrue(firstFactory.reader().closed());
    }

    @Test
    void externalReplacementPreservesSuppressedCloseFailures() {
        final ResidentEncodedPostingIndex first = externalIndex(
                1,
                new int[] {FIELD},
                new long[] {HIGH},
                new long[] {LOW},
                new int[] {0, 1},
                new int[] {0},
                new int[] {1},
                new int[] {100});
        final ResidentEncodedPostingIndex second = externalIndex(
                1,
                new int[] {FIELD},
                new long[] {HIGH + 1L},
                new long[] {LOW},
                new int[] {0, 1},
                new int[] {0},
                new int[] {1},
                new int[] {200});
        final TrackingExternalPositionRecordReaderFactory firstFactory =
                new TrackingExternalPositionRecordReaderFactory(new int[] {100}, new int[][] {new int[] {1}});
        final TrackingExternalPositionRecordReaderFactory secondFactory =
                new TrackingExternalPositionRecordReaderFactory(new int[] {200}, new int[][] {new int[] {2}});
        firstFactory.failClose();
        secondFactory.failClose();

        final IllegalStateException exception = assertThrows(IllegalStateException.class, () ->
                ResidentPostingEvidenceMerger.merge(
                        List.of(
                                new ResidentPostingEvidenceSource(
                                        first,
                                        new AllLiveDocs(1),
                                        ResidentCanonicalTermEvidence.EMPTY,
                                        ResidentCanonicalTermEvidenceRequirement.EMPTY,
                                        firstFactory),
                                new ResidentPostingEvidenceSource(
                                        second,
                                        new AllLiveDocs(1),
                                        ResidentCanonicalTermEvidence.EMPTY,
                                        ResidentCanonicalTermEvidenceRequirement.EMPTY,
                                        secondFactory)),
                        2,
                        64,
                        1));

        assertEquals(1, exception.getSuppressed().length);
        assertTrue(firstFactory.reader().closed());
        assertTrue(secondFactory.reader().closed());
    }

    private static void assertPositions(
            final ResidentSealedPositionalEvidence evidence,
            final int fieldId,
            final long high,
            final long low,
            final int localDocId,
            final int[] positions) {
        final ResidentPositionalPostingCursor cursor = evidence.cursor(fieldId, high, low);
        while (cursor.nextPosting()) {
            if (cursor.localDocId() == localDocId) {
                assertEquals(positions.length, cursor.positionCount());
                for (int index = 0; index < positions.length; index++) {
                    assertEquals(positions[index], cursor.positionAt(index));
                }
                return;
            }
        }
        throw new AssertionError("Expected positional posting was not found.");
    }

    @SuppressWarnings("PMD.AvoidArrayLoops")
    private static ResidentEncodedPostingIndex externalIndex(
            final int maxDoc,
            final int[] fieldIds,
            final long[] highs,
            final long[] lows,
            final int[] starts,
            final int[] localDocIds,
            final int[] frequencies,
            final int[] positionRecordOffsets) {
        final int termCount = fieldIds.length;
        final int[] firstPageIndexes = new int[termCount];
        final int[] pageCounts = new int[termCount];
        final int[] postingCounts = new int[termCount];
        final int[] pagePayloadOffsets = new int[termCount];
        final int[] pagePayloadLengths = new int[termCount];
        final int[] pagePostingCounts = new int[termCount];
        final int[] pageFirstLocalDocIds = new int[termCount];
        final int[] pageLastLocalDocIds = new int[termCount];
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            firstPageIndexes[termIndex] = termIndex;
            pageCounts[termIndex] = 1;
            postingCounts[termIndex] = starts[termIndex + 1] - starts[termIndex];
            pagePostingCounts[termIndex] = postingCounts[termIndex];
            pageFirstLocalDocIds[termIndex] = localDocIds[starts[termIndex]];
            pageLastLocalDocIds[termIndex] = localDocIds[starts[termIndex + 1] - 1];
        }
        return ResidentEncodedPostingIndex.fromG5PersistentEvidence(
                128,
                maxDoc,
                fieldIds,
                highs,
                lows,
                firstPageIndexes,
                pageCounts,
                postingCounts,
                pagePayloadOffsets,
                pagePayloadLengths,
                pagePostingCounts,
                pageFirstLocalDocIds,
                pageLastLocalDocIds,
                new int[] {0},
                new int[] {0},
                new byte[0],
                starts,
                localDocIds,
                frequencies,
                positionRecordOffsets,
                ResidentDocumentIdentityIndex.empty(maxDoc),
                ResidentDocumentMetadataIndex.empty(maxDoc),
                ResidentCanonicalTermEvidence.EMPTY);
    }

    private record NoLiveDocs(int maxDoc) implements LiveDocsView {

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IllegalArgumentException("localDocId is outside the liveDocs range.");
            }
            return false;
        }

        @Override
        public int liveCount() {
            return 0;
        }
    }

    private record SingleLiveDoc(int maxDoc, int liveLocalDocId) implements LiveDocsView {

        private SingleLiveDoc {
            if (liveLocalDocId < 0 || liveLocalDocId >= maxDoc) {
                throw new IllegalArgumentException("liveLocalDocId is outside the liveDocs range.");
            }
        }

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IllegalArgumentException("localDocId is outside the liveDocs range.");
            }
            return localDocId == this.liveLocalDocId;
        }

        @Override
        public int liveCount() {
            return 1;
        }
    }

    private record AllLiveDocs(int maxDoc) implements LiveDocsView {

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IllegalArgumentException("localDocId is outside the liveDocs range.");
            }
            return true;
        }

        @Override
        public int liveCount() {
            return this.maxDoc;
        }
    }

    private static final class TrackingExternalPositionRecordReaderFactory
            implements ResidentExternalPositionRecordReaderFactory {

        private final int[] offsets;
        private final int[][] positions;
        private TrackingExternalPositionRecordReader reader;
        private int failOffset = -1;
        private int openReaderCount;
        private int openChecksumVerifiedReaderCount;
        private int validatePrimaryReferencesCount;
        private boolean failOpen;
        private boolean failClose;

        private TrackingExternalPositionRecordReaderFactory(final int[] offsets, final int[][] positions) {
            this.offsets = offsets;
            this.positions = positions;
        }

        @Override
        public ResidentExternalPositionRecordReader openReader() {
            this.openReaderCount++;
            if (this.failOpen) {
                throw new CorruptBarrelException("Test external reader open failed.");
            }
            this.reader = new TrackingExternalPositionRecordReader(
                    this.offsets,
                    this.positions,
                    this.failOffset,
                    this.failClose);
            return this.reader;
        }

        @Override
        public ResidentExternalPositionRecordReader openChecksumVerifiedReader() {
            this.openChecksumVerifiedReaderCount++;
            throw new AssertionError("Replacement must not use checksum-verified external reader open.");
        }

        @Override
        public void validateDecodeBufferValues(final int positionCount) {
            if (positionCount <= 0 || positionCount > 8) {
                throw new IllegalArgumentException("Unsupported test position count.");
            }
        }

        @Override
        public void validatePrimaryReferences(final ResidentEncodedPostingIndex postingIndex) {
            assertNotNull(postingIndex);
            this.validatePrimaryReferencesCount++;
            throw new AssertionError("Replacement must not pre-validate all external position references.");
        }

        private void failOffset(final int offset) {
            this.failOffset = offset;
        }

        private void failOpen() {
            this.failOpen = true;
        }

        private void failClose() {
            this.failClose = true;
        }

        private int openReaderCount() {
            return this.openReaderCount;
        }

        private int openChecksumVerifiedReaderCount() {
            return this.openChecksumVerifiedReaderCount;
        }

        private int validatePrimaryReferencesCount() {
            return this.validatePrimaryReferencesCount;
        }

        private TrackingExternalPositionRecordReader reader() {
            return this.reader;
        }
    }

    private static final class TrackingExternalPositionRecordReader implements ResidentExternalPositionRecordReader {

        private final int[] offsets;
        private final int[][] positions;
        private final ArrayList<Integer> readOffsets = new ArrayList<>();
        private final int failOffset;
        private final boolean failClose;
        private boolean closed;

        private TrackingExternalPositionRecordReader(
                final int[] offsets,
                final int[][] positions,
                final int failOffset,
                final boolean failClose) {
            this.offsets = offsets;
            this.positions = positions;
            this.failOffset = failOffset;
            this.failClose = failClose;
        }

        @Override
        public ResidentPositionWindowCursor openWindowCursor() {
            throw new UnsupportedOperationException("Test reader does not provide window cursor coverage.");
        }

        @Override
        public int readPositions(
                final int positionRecordOffset,
                final int expectedPositionCount,
                final int[] destination) {
            this.readOffsets.add(positionRecordOffset);
            if (positionRecordOffset == this.failOffset) {
                throw new CorruptBarrelException("Test external position record is malformed.");
            }
            for (int index = 0; index < this.offsets.length; index++) {
                if (this.offsets[index] == positionRecordOffset) {
                    final int[] record = this.positions[index];
                    if (record.length != expectedPositionCount) {
                        throw new CorruptBarrelException("Test external position count mismatch.");
                    }
                    System.arraycopy(record, 0, destination, 0, record.length);
                    return record.length;
                }
            }
            throw new CorruptBarrelException("Test external position offset is unknown.");
        }

        @Override
        public int readPositions(
                final ResidentTrustedPositionReference reference,
                final int[] destination) {
            return readPositions(reference.positionRecordOffset(), reference.expectedPositionCount(), destination);
        }

        @Override
        public void close() {
            this.closed = true;
            if (this.failClose) {
                throw new IllegalStateException("Test external reader close failed.");
            }
        }

        private List<Integer> readOffsets() {
            return List.copyOf(this.readOffsets);
        }

        private boolean closed() {
            return this.closed;
        }
    }
}
