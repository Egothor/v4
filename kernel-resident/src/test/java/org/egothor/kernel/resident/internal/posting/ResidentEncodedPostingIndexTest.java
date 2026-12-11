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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.egothor.kernel.query.execution.ExecutionPositionCursor;
import org.egothor.kernel.query.execution.ExecutionPositionWindow;
import org.egothor.kernel.query.execution.ExecutionPositionStatus;
import org.egothor.kernel.query.execution.PhraseProximityVerifier;
import org.egothor.kernel.query.execution.PhraseProximityVerificationStatus;
import org.egothor.kernel.api.query.PhraseProximityOptions;
import org.egothor.kernel.resident.internal.persistence.PositionEvidenceFixture;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.lexicon.LocalLexicon;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.posting.PostingCodecKind;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.posting.PostingDirectory;
import org.egothor.kernel.api.posting.PostingListDescriptor;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.query.SkipUsagePolicy;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.FieldStatisticsProfile;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.query.execution.ExecutionDocumentFieldStatistics;
import org.egothor.kernel.query.execution.ExecutionDocumentFieldStatisticsProfile;
import org.egothor.kernel.query.execution.ExecutionPostingCursor;
import org.egothor.kernel.query.execution.ExecutionScoringFieldStatistics;
import org.egothor.kernel.query.execution.ExecutionScoringFieldStatisticsStatus;
import org.egothor.kernel.resident.ResidentExactSearcher;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentMetadataIndex;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentResourceBounds;
import org.egothor.kernel.resident.internal.persistence.ResidentSparsePendingDeleteLiveDocs;
import org.junit.jupiter.api.Test;

final class ResidentEncodedPostingIndexTest {

    private static final String TITLE_FIELD = "title";
    private static final String BODY_FIELD = "body";
    private static final int TITLE_FIELD_ID = 1;
    private static final int BODY_FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);
    private static final AnalyzerId SECOND_ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 4L);

    @TempDir
    private Path positionDirectory;

    @Test
    void perfP23ReleasesFlatEvidence() {
        for (final int count : new int[] {4096, 32768}) {
            final ResidentSortedPostingEvidenceBuilder builder = new ResidentSortedPostingEvidenceBuilder(128, count);
            builder.startTerm(BODY_FIELD_ID, 1, 2);
            for (int doc = 0; doc < count; doc++) {
                builder.appendPosting(doc, 1 + doc % 3);
            }
            final ResidentEncodedPostingIndex original = builder.build();
            for (final ResidentEncodedPostingIndex index : List.of(original,
                    ResidentEncodedPostingIndex.fromPersistentSnapshot(original.persistentSnapshot()))) {
                final int[] ids = index.evidenceLocalDocIdsCopy();
                final int[] counts = index.evidenceFrequenciesCopy();
                final int[] markers = index.externalPositionRecordOffsetsCopy();
                assertEquals(count, ids.length);
                assertEquals(count, counts.length);
                assertEquals(count, markers.length);
                for (int doc = 0; doc < count; doc++) {
                    assertEquals(doc, ids[doc]);
                    assertEquals(1 + doc % 3, counts[doc]);
                    assertEquals(-1, markers[doc]);
                }
                ids[0] = 9;
                counts[0] = 8;
                markers[0] = 7;
                assertEquals(0, index.evidenceLocalDocIdsCopy()[0]);
                assertEquals(1, index.evidenceFrequenciesCopy()[0]);
                assertEquals(-1, index.externalPositionRecordOffsetsCopy()[0]);
            }
        }
    }

    @Test
    void perfP10ReusesBoundPositionEvidence() throws IOException {
        assertFailedBindingCanBeRetried();
        PositionEvidenceFixture.visit(this.positionDirectory, 512,
                (mode, access) -> {
                    for (final int count : new int[] {8, 128, 512}) {
                        final PhraseProximityVerifier verifier =
                                new PhraseProximityVerifier(access,
                                        PhraseProximityOptions.defaults(), 1);
                        final long[] highs = {10, 10};
                        final long[] lows = {10, 20};
                        for (int doc = 0; doc < count; doc++) {
                            assertEquals(PhraseProximityVerificationStatus.MATCH,
                                    verifier.verifyPhrase(0, 1, highs, lows, 2, doc));
                        }
                        assertEquals(count, verifier.verifiedCandidates());
                    }
                    final ExecutionPositionCursor cursor = access.openCursor();
                    final int[] raw = new int[4];
                    final ExecutionPositionWindow window =
                            new ExecutionPositionWindow(raw);
                    for (final int doc : new int[] {0, 511, 512, 3, 0}) {
                        final ExecutionPositionStatus status =
                                cursor.reset(0, 1, 10, 10, doc, 0, 4);
                        if (doc == 512) {
                            assertEquals(ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM, status);
                        } else {
                            assertEquals(ExecutionPositionStatus.SUCCESS, status);
                            final int size = doc % 2 == 0 ? 1 : 3;
                            assertEquals(size, cursor.fillNext(window));
                            for (int i = 0; i < size; i++) {
                                assertEquals(i, raw[i]);
                            }
                        }
                    }
                    assertEquals(ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM,
                            cursor.reset(0, 2, 10, 10, 1, 0, 4));
                    assertEquals(ExecutionPositionStatus.SNAPSHOT_MISMATCH,
                            cursor.reset(1, 1, 10, 10, 1, 0, 4));
                    assertEquals(PhraseProximityVerificationStatus.MATCH,
                            new PhraseProximityVerifier(access,
                                    PhraseProximityOptions.defaults(), 1)
                                    .verifyPhrase(0, 1, new long[] {10, 10}, new long[] {10, 10}, 2, 1));
                    access.close();
                    assertThrows(IllegalStateException.class, () -> cursor.reset(0, 1, 10, 10, 0, 0, 4));
                });
    }

    private static void assertFailedBindingCanBeRetried() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel(hash,
                document("doc-0", "", "alpha"), document("doc-1", "", "beta")), 64);
        final ResidentEncodedPostingIndexSnapshot metadata = index.persistentSnapshot();
        final FailingFullHashLookup lookup = new FailingFullHashLookup(new ArrayBackedFullHashLookup(
                metadata.fieldIdsCopy(), metadata.termHashHighsCopy(), metadata.termHashLowsCopy(),
                metadata.termPostingCountsCopy(), metadata.firstSliceIndexesCopy(), metadata.termSliceCountsCopy()),
                null, null);
        final ResidentEncodedPostingIndex attached = index.withFieldTermFullHashLookup(lookup);
        try (ResidentExecutionPositionAccess access = new ResidentExecutionPositionAccess(0, attached, null)) {
            final ExecutionPositionCursor cursor = access.openCursor();
            assertEquals(ExecutionPositionStatus.NO_POSITION_EVIDENCE,
                    cursor.reset(0, BODY_FIELD_ID, hash.high("alpha"), hash.low("alpha"), 0, 0, 1));
            final int calls = lookup.lookupCalls();
            lookup.lookupFailure = new UncheckedIOException(new IOException("Injected lookup failure."));
            for (int attempt = 0; attempt < 2; attempt++) {
                assertThrows(UncheckedIOException.class,
                        () -> cursor.reset(0, BODY_FIELD_ID, hash.high("beta"), hash.low("beta"), 1, 0, 1));
            }
            assertEquals(ExecutionPositionStatus.NO_POSITION_EVIDENCE,
                    cursor.reset(0, BODY_FIELD_ID, hash.high("alpha"), hash.low("alpha"), 0, 0, 1));
            assertEquals(calls + 2, lookup.lookupCalls());
        } finally {
            attached.closeOwnedResources();
        }
    }

    @Test
    void perfP08BoundsNearbySliceSearch() {
        for (final int count : new int[] {64, 256, 1024}) {
            final ResidentPostingSliceDirectory.Builder builder = new ResidentPostingSliceDirectory.Builder();
            final byte[] payload = new byte[count];
            for (int page = 0; page < count; page++) {
                payload[page] = (byte) (1 + page % 3);
                builder.add(0, page, page, 0, 1, 0, page * 2, page * 2, 1, ResidentSliceDocuments.RANGE, 0);
            }
            final ResidentPostingSliceDirectory directory = builder.build();
            for (final int stride : new int[] {1, 2, count - 1}) {
                final ExecutionPostingCursor cursor = ResidentExecutionPostingCursor.overEncodedSlices(
                        payload, directory, 0, count);
                final ExecutionPostingCursor oracle = ResidentExecutionPostingCursor.overEncodedSlices(
                        payload, directory, 0, count);
                int expected = oracle.next();
                for (int page = 0; page < count; page += stride) {
                    final int target = Math.max(0, page * 2 - 1);
                    while (expected >= 0 && expected < target) {
                        expected = oracle.next();
                    }
                    assertEquals(expected, cursor.advanceTo(target));
                    assertEquals(oracle.frequency(), cursor.frequency());
                }
                assertEquals(2 * (count - 1), cursor.advanceTo(2 * (count - 1)));
                assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, cursor.next());
            }
        }
    }

    @Test
    void perfP04SeeksWithoutFrequencyDecode() {
        final int count = 3968;
        final byte[] payload = new byte[count];
        java.util.Arrays.fill(payload, (byte) 1);
        final ResidentPostingSliceDirectory.Builder directory = new ResidentPostingSliceDirectory.Builder();
        directory.add(0, 0, 0, 0, count, 0, 0, count - 1, count, ResidentSliceDocuments.RANGE, 0);
        final ExecutionPostingCursor range = ResidentExecutionPostingCursor.overEncodedSlices(
                payload, directory.build(), 0, 1);
        // Poison before navigation to detect any premature consumption of the value lane.
        payload[0] = 0;
        assertEquals(3900, range.advanceTo(3900));
        payload[0] = 1;
        payload[3900] = 7;
        assertEquals(7, range.frequency());
        payload[3900] = 0;
        assertEquals(7, range.frequency());
        assertEquals(3901, range.next());
        assertEquals(1, range.frequency());

        final ResidentSortedPostingEvidenceBuilder builder = new ResidentSortedPostingEvidenceBuilder(64, 8192);
        builder.startTerm(BODY_FIELD_ID, 0L, 1L);
        final int[] ids = new int[320];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = i < 160 ? 2 * i : 400 + (i - 160) * 40;
            builder.appendPosting(ids[i], 128 + i);
        }
        final ResidentEncodedPostingIndex index = builder.build();
        assertEquals(ResidentSliceDocuments.BITMAP, index.frameEntry(0).codecKind());
        assertEquals(ResidentSliceDocuments.DELTA, index.frameEntry(index.sliceCount() - 1).codecKind());
        final ExecutionPostingCursor cursor = index.executionCursorAtTermIndex(0);
        final ExecutionPostingCursor sequential = index.executionCursorAtTermIndex(0);
        assertEquals(sequential.next(), cursor.next());
        assertEquals(sequential.frequency(), cursor.frequency());
        for (final int i : new int[] {1, 3, 5, 15, 17, 100, 159, 160, 319}) {
            while (sequential.localDocId() < ids[i] - 1) {
                sequential.next();
            }
            assertEquals(sequential.localDocId(), cursor.advanceTo(ids[i] - 1));
            assertEquals(sequential.localDocId(), cursor.advanceTo(ids[i]));
            assertEquals(sequential.frequency(), cursor.frequency());
        }
        assertEquals(sequential.next(), cursor.next());
        assertEquals(sequential.frequency(), cursor.frequency());
    }

    @Test
    void reviewF0022ChoosesSmallestDocumentLaneForEachSliceAndReopens() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentSortedPostingEvidenceBuilder builder = new ResidentSortedPostingEvidenceBuilder(32, 8192);
        builder.startTerm(BODY_FIELD_ID, hash.high("alpha"), hash.low("alpha"));
        final int[] ids = new int[288];
        final int[] frequencies = new int[ids.length];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = i < 96 ? i : i < 192 ? 100 + (i - 96) * 2 : 400 + (i - 192) * 64;
            frequencies[i] = i % 4 + 1;
            builder.appendPosting(ids[i], frequencies[i]);
        }
        final ResidentEncodedPostingIndex original = builder.build();
        for (final ResidentEncodedPostingIndex index : List.of(original,
                ResidentEncodedPostingIndex.fromPersistentSnapshot(original.persistentSnapshot()))) {
            assertEquals(original.explanation().codecDescription(), index.explanation().codecDescription());
            final boolean[] seen = new boolean[4];
            for (int slice = 0; slice < index.sliceCount(); slice++) {
                final int kind = index.frameEntry(slice).codecKind();
                seen[kind] = true;
                if (kind == ResidentSliceDocuments.RANGE) {
                    assertEquals(0, index.sliceDocPayloadLength(slice));
                }
            }
            assertTrue(seen[ResidentSliceDocuments.RANGE] && seen[ResidentSliceDocuments.BITMAP]
                    && seen[ResidentSliceDocuments.DELTA]);
            assertDecoded(index.cursor(bodyKey("alpha")), ids, frequencies);
            assertExecutionDecoded(index.executionCursorAtTermIndex(0), ids, frequencies);
        }
    }

    @Test
    void reviewF0008ReusesForwardMarkerTraversalAcrossPageBoundariesAndHandlesRewind() {
        for (final int count : new int[] {8, 16}) {
            for (final boolean inline : new boolean[] {false, true}) {
                final int selectors = inline ? count / 8 : 0;
                final int lane = inline ? selectors + 2 * count : count;
                final int size = count + lane;
                final byte[] payload = new byte[2 * size];
                for (int page = 0; page < 2; page++) {
                    final int base = page * size;
                    java.util.Arrays.fill(payload, base, base + count, (byte) 1);
                    java.util.Arrays.fill(payload, base + count, base + count + selectors, (byte) 0xff);
                    for (int doc = 0; doc < count; doc++) {
                        if (inline) {
                            final int at = base + count + selectors + doc * 2;
                            payload[at] = 1;
                            payload[at + 1] = (byte) doc;
                        } else {
                            payload[base + count + doc] = 1;
                        }
                    }
                }
                final int codec = ResidentG5DocIdCodecId.DOCID_CONTIGUOUS_ALL.persistentId();
                final int mode = inline ? 3 : 2;
                final int[] zero = {0, 0};
                final ResidentG5SkipExecutionPostingCursor cursor = new ResidentG5SkipExecutionPostingCursor(
                        payload, new int[] {0, size}, new int[] {count, count}, new int[] {0, count},
                        new int[] {count - 1, 2 * count - 1}, new int[] {codec, codec}, zero, zero, zero,
                        new int[] {count, count}, new int[] {mode, mode}, new int[] {count, count},
                        new int[] {lane, lane}, new int[] {0, count}, ResidentPostingSkipDirectory.DISABLED,
                        0, 0, 0, true);
                for (int doc = 0; doc < 2 * count; doc++) {
                    assertTrue(cursor.positionForEvidence(0, 0, 2, doc));
                    assertEquals(1, cursor.frequency());
                    final int expected = inline ? ResidentEncodedPostingIndex.inlinePositionOffsetMarker(
                            doc / count * size + count + selectors + 2 * (doc % count)) : doc % count + 1;
                    assertEquals(expected, cursor.positionMarker());
                }
                assertFalse(cursor.positionForEvidence(0, 0, 2, 2 * count));
                assertTrue(cursor.positionForEvidence(0, 0, 2, 0));
            }
        }
    }

    @Test
    void reviewF0007AdjacentAndDistantArrayTargets() {
        for (final int count : new int[] {4096, 8192}) {
            final int[] ids = new int[count];
            final int[] frequencies = new int[count];
            for (int i = 0; i < count; i++) {
                ids[i] = 2 * i;
                frequencies[i] = 1 + (i % 5);
            }
            final ExecutionPostingCursor cursor = ResidentExecutionPostingCursor.overArrays(ids, frequencies, 0, count);
            for (int i = 0; i < count / 2; i++) {
                assertEquals(ids[i], cursor.advanceTo(ids[i]));
                assertEquals(frequencies[i], cursor.frequency());
            }
            assertEquals(ids[count - 1], cursor.advanceTo(ids[count - 1] - 1));
            assertEquals(ids[count - 1], cursor.advanceTo(ids[count - 1]));
            assertEquals(frequencies[count - 1], cursor.frequency());
            assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, cursor.advanceTo(Integer.MAX_VALUE));
        }
    }

    @Test
    void reviewF0010SkipsOpenSliceAndUnrelatedPayload() {
        final ResidentPostingSliceDirectory.Builder slices = new ResidentPostingSliceDirectory.Builder();
        final byte[] payload = new byte[65 * 8];
        for (int i = 0; i < 65; i++) {
            final int start = i * 8;
            final int first = i * 4;
            int pos = ResidentDeltaPack7CodecV0.writeUnsignedInt(first, payload, start, start + 8);
            pos = ResidentDeltaPack7CodecV0.writeUnsignedInt(2, payload, pos, start + 8);
            final int docBytes = pos - start;
            pos = ResidentDeltaPack7CodecV0.writeUnsignedInt(1, payload, pos, start + 8);
            pos = ResidentDeltaPack7CodecV0.writeUnsignedInt(5, payload, pos, start + 8);
            slices.add(0, i, start, 0, pos - start, docBytes, first, first + 2, 2,
                    ResidentDeltaPack7CodecV0.CODEC_KIND, 0);
        }
        final ResidentPostingSliceDirectory directory = slices.build();
        final ExecutionPostingCursor cursor = ResidentExecutionPostingCursor.overEncodedSlices(payload, directory, 0, 65);
        assertEquals(0, cursor.next());
        payload[1] = 0; // A decoder entering the skipped tail would reject its zero delta.
        assertEquals(256, cursor.advanceTo(255));
        assertEquals(1, cursor.frequency());
        assertEquals(258, cursor.advanceTo(258));
        assertEquals(5, cursor.frequency());
        assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, cursor.next());
    }

    @Test
    void g5MetricsAndFieldPopulationRespectPostingBoundaries() {
        final ResidentBarrel source = barrel(
                new FixedTermHashFunction(),
                document("doc-0", "", "alpha beta"),
                document("doc-1", "", "alpha"));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(source, 128);

        final ResidentEncodedPostingIndex.G5PrimaryLayoutMetrics metrics = index.g5PrimaryLayoutMetrics();
        assertTrue(metrics.physicalPageCount() > 0);
        assertTrue(metrics.logicalPageCount() > 0);
        assertTrue(metrics.payloadLength() > 0);
        assertEquals(2L, index.documentCountWithPostingsInField(BODY_FIELD_ID));
        assertEquals(0L, index.documentCountWithPostingsInField(99));
        assertEquals(0, index.skipDirectoryTrustedLevelCount());
        assertThrows(IllegalArgumentException.class, () -> index.documentCountWithPostingsInField(-1));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentEncodedPostingIndex.build(source, 64).g5PrimaryLayoutMetrics());
    }

    @Test
    void metadataCopiesValidateDocumentMaterializationAndPreserveFieldLengths() {
        final ResidentBarrel source = barrel(
                new FixedTermHashFunction(), document("doc-0", "", "alpha beta"));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(source);

        index.validateDocumentMaterialization();
        assertEquals(index.fieldLengthOrUnavailable(0, BODY_FIELD_ID),
                index.fieldLengths(BODY_FIELD_ID).lengthOrUnavailable(0));
        assertThrows(IndexOutOfBoundsException.class,
                () -> index.fieldLengths(BODY_FIELD_ID).lengthOrUnavailable(1));

        final ResidentEncodedPostingIndex withIdentity = index.withIdentityIndex(
                ResidentDocumentIdentityIndex.fromBarrel(source));
        final ResidentEncodedPostingIndex withMetadata = withIdentity.withMetadataIndex(
                ResidentDocumentMetadataIndex.fromBarrel(source));
        final ResidentEncodedPostingIndex withCanonical = withMetadata.withCanonicalTermEvidence(
                ResidentCanonicalTermEvidence.fromBarrel(source));
        withCanonical.validateDocumentMaterialization();
        assertEquals(index.canonicalTermEvidence().count(), withCanonical.canonicalTermEvidence().count());

        final ResidentEncodedPostingIndex unmaterialized = index
                .withIdentityIndex(ResidentDocumentIdentityIndex.empty(1))
                .withMetadataIndex(ResidentDocumentMetadataIndex.empty(1));
        assertThrows(IllegalArgumentException.class, unmaterialized::validateDocumentMaterialization);
        assertThrows(IllegalArgumentException.class,
                () -> index.withIdentityIndex(ResidentDocumentIdentityIndex.empty(2)));
        assertThrows(IllegalArgumentException.class,
                () -> index.withMetadataIndex(ResidentDocumentMetadataIndex.empty(2)));
    }

    @Test
    void positionReferenceMarkersAndOwnedResourceCallsHaveExplicitBoundaries() {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel(
                new FixedTermHashFunction(), document("doc-0", "", "alpha")));
        final int[] referenceCount = new int[1];
        index.forEachExternalPositionReference((offset, frequency) -> referenceCount[0]++);
        assertEquals(0, referenceCount[0]);
        assertThrows(NullPointerException.class, () -> index.forEachExternalPositionReference(null));
        assertEquals(-2, ResidentEncodedPostingIndex.inlinePositionOffsetMarker(0));
        assertEquals(-7, ResidentEncodedPostingIndex.inlinePositionOffsetMarker(5));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentEncodedPostingIndex.inlinePositionOffsetMarker(-1));
        assertThrows(ArithmeticException.class,
                () -> ResidentEncodedPostingIndex.inlinePositionOffsetMarker(Integer.MAX_VALUE));
        index.retainOwnedResources();
        index.closeOwnedResources();
    }

    @Test
    void ownedG5FactoryAcceptsEmptyValidatedEvidenceAndRejectsInvalidPageTarget() {
        final int[] none = new int[0];
        final long[] noHashes = new long[0];
        final byte[] noPayload = new byte[0];
        final ResidentDocumentIdentityIndex identity = ResidentDocumentIdentityIndex.empty(0);
        final ResidentDocumentMetadataIndex metadata = ResidentDocumentMetadataIndex.empty(0);
        final ResidentFieldLengthEvidence lengths = ResidentFieldLengthEvidence.unavailable(0);
        final ResidentEncodedPostingIndex empty = ResidentEncodedPostingIndex.fromOwnedG5PersistentEvidence(
                128, 0,
                none, noHashes, noHashes,
                none, none, none,
                none, none, none, none, none, none,
                none, none, none, none,
                none, none, none,
                none, none,
                noPayload,
                new int[] {0}, none, none, none,
                identity, metadata, ResidentCanonicalTermEvidence.EMPTY, lengths,
                ResidentPostingSkipDirectory.DISABLED);
        assertEquals(0, empty.termCount());
        assertEquals(0, empty.skipDirectoryTrustedLevelCount());
        assertEquals(0, empty.evidenceLocalDocIdsCopy().length);
        assertThrows(IllegalArgumentException.class,
                () -> ResidentEncodedPostingIndex.fromOwnedG5PersistentEvidence(
                        64, 0,
                        none, noHashes, noHashes,
                        none, none, none,
                        none, none, none, none, none, none,
                        none, none, none, none,
                        none, none, none,
                        none, none,
                        noPayload,
                        new int[] {0}, none, none, none,
                        identity, metadata, ResidentCanonicalTermEvidence.EMPTY, lengths,
                        ResidentPostingSkipDirectory.DISABLED));
    }

    @Test
    void sortsTermsByStructuralKeyUsingSignedLongOrdering() {
        final ResidentBarrel barrel = barrel(
                new FixedTermHashFunction(),
                document("doc-0", "neg highpos lowneg", "fieldtwo"));

        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 64);

        assertEquals(4, index.termCount());
        assertTerm(index, 0, TITLE_FIELD_ID, -1L, 0L);
        assertTerm(index, 1, TITLE_FIELD_ID, 1L, -1L);
        assertTerm(index, 2, TITLE_FIELD_ID, 1L, 0L);
        assertTerm(index, 3, BODY_FIELD_ID, -2L, 0L);
        assertEquals(ResidentMinimalPostingLayoutPlanner.SIGNED_TERM_ORDERING, index.explanation().termOrdering());
    }

    @Test
    void packsMultipleSmallTermsIntoOnePhysicalPayloadPage() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, document("doc-0", "", "alpha beta"));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 64);

        assertEquals(2, index.sliceCount());
        assertEquals(1, index.physicalPageCount());
        assertEquals(index.slicePhysicalPageIndex(0), index.slicePhysicalPageIndex(1));
        assertTrue(index.slicePayloadOffset(1) > index.slicePayloadOffset(0));

        assertDecoded(index.cursor(bodyKey("alpha")), new int[] {0}, new int[] {1});
        assertDecoded(index.cursor(bodyKey("beta")), new int[] {0}, new int[] {1});
    }

    @Test
    void fieldLengthEvidenceMergeOmitsDeletedSourceRows() {
        final ResidentBarrel source = barrel(
                new FixedTermHashFunction(),
                document("doc-0", "", "alpha beta"),
                document("doc-1", "", "gamma delta gamma"),
                document("doc-2", "", "alpha"));
        final ResidentFieldLengthEvidence merged = ResidentFieldLengthEvidence.merge(
                new ResidentFieldLengthEvidence[] {ResidentFieldLengthEvidence.fromBarrel(source)},
                new LiveDocsView[] {new SelectedLiveDocs(3, 0, 2)});

        assertTrue(merged.available());
        assertEquals(2, merged.maxDoc());
        assertEquals(2, merged.fieldLengthOrUnavailable(0, BODY_FIELD_ID));
        assertEquals(1, merged.fieldLengthOrUnavailable(1, BODY_FIELD_ID));
    }

    @Test
    void fixedDocumentFieldRecordMergeCopiesOpaqueNonLengthRecordsByWidth() {
        final byte[] sourceRecords = new byte[] {
                1, 2, 3, 4, 5, 6, 7, 8,
                9, 10, 11, 12, 13, 14, 15, 16,
                17, 18, 19, 20, 21, 22, 23, 24
        };
        final ResidentFieldLengthEvidence source = ResidentFieldLengthEvidence.fromOwnedRecords(
                3,
                new int[] {BODY_FIELD_ID},
                new int[] {99},
                new int[] {8},
                sourceRecords);

        final ResidentFieldLengthEvidence merged = ResidentFieldLengthEvidence.merge(
                new ResidentFieldLengthEvidence[] {source},
                new LiveDocsView[] {new SelectedLiveDocs(3, 0, 2)});

        assertEquals(2, merged.maxDoc());
        assertEquals(8, merged.recordSizeBytes(BODY_FIELD_ID));
        assertArrayEquals(new byte[] {
                1, 2, 3, 4, 5, 6, 7, 8,
                17, 18, 19, 20, 21, 22, 23, 24
        }, merged.recordsCopy());
    }

    @Test
    void measuredScoringFieldStatisticsUsePositiveLiveMergedLengthsOnly() {
        final ResidentBarrel source = barrel(
                new FixedTermHashFunction(),
                document("doc-0", "", "alpha beta"),
                document("doc-1", "", "gamma delta gamma"),
                document("doc-2", "", "alpha"));
        final ResidentFieldLengthEvidence merged = ResidentFieldLengthEvidence.merge(
                new ResidentFieldLengthEvidence[] {ResidentFieldLengthEvidence.fromBarrelFields(
                        source,
                        new int[] {BODY_FIELD_ID})},
                new LiveDocsView[] {new SelectedLiveDocs(3, 0, 2)});

        final ResidentBarrel target = barrel(
                new FixedTermHashFunction(),
                document("target-0", "", "alpha beta"),
                document("target-1", "", "alpha"));
        final ResidentEncodedPostingIndex targetIndex = ResidentEncodedPostingIndex.build(target)
                .withFieldLengthEvidence(merged);

        final ExecutionScoringFieldStatistics statistics = ResidentScoringStatistics.fromSchema(
                merged.maxDoc(),
                targetIndex,
                scoringSchema(FieldStatisticsProfile.measuredInt32FieldLength())).fieldStatistics(BODY_FIELD_ID);

        assertEquals(ExecutionScoringFieldStatisticsStatus.PRESENT, statistics.status());
        assertEquals(2L, statistics.fieldDocumentCount());
        assertEquals(3L, statistics.fieldLengthSum());
    }

    @Test
    void constantScoringFieldStatisticsUseFieldPostingPopulationNotMaxDoc() {
        final ResidentBarrel source = barrel(
                new FixedTermHashFunction(),
                document("doc-0", "", ""),
                document("doc-1", "", "alpha"));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                source,
                scoringSchema(FieldStatisticsProfile.constantLength(4)));

        final ExecutionScoringFieldStatistics statistics = ResidentScoringStatistics.fromSchema(
                source.localDocumentCount(),
                index,
                scoringSchema(FieldStatisticsProfile.constantLength(4))).fieldStatistics(BODY_FIELD_ID);
        final ExecutionDocumentFieldStatistics documentFieldStatistics = ResidentScoringStatistics.fromSchema(
                source.localDocumentCount(),
                index,
                scoringSchema(FieldStatisticsProfile.constantLength(4))).documentFieldStatistics(BODY_FIELD_ID);

        assertEquals(1L, statistics.fieldDocumentCount());
        assertEquals(4L, statistics.fieldLengthSum());
        assertEquals(4, statistics.constantLength());
        assertEquals(ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH, documentFieldStatistics.profile());
        assertEquals(0, documentFieldStatistics.recordSizeBytes());
        assertEquals(0, index.fieldLengthEvidence().fieldCount());
    }

    @Test
    void measuredScoringFieldStatisticsFailClosedWhenLengthEvidenceUnavailable() {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel(
                new FixedTermHashFunction(),
                document("doc-0", "", "alpha")))
                .withFieldLengthEvidence(ResidentFieldLengthEvidence.unavailable(1));

        final ExecutionScoringFieldStatistics statistics = ResidentScoringStatistics.fromSchema(
                1,
                index,
                scoringSchema(FieldStatisticsProfile.measuredInt32FieldLength())).fieldStatistics(BODY_FIELD_ID);

        assertEquals(ExecutionScoringFieldStatisticsStatus.UNAVAILABLE, statistics.status());
    }

    @Test
    void mixedDocumentFieldProfilesShareStatisticsSurface() {
        final ResidentBarrel source = barrel(
                new FixedTermHashFunction(),
                document("doc-0", "alpha", "alpha beta"),
                document("doc-1", "", "gamma"),
                document("doc-2", "", "beta"));
        final SchemaSnapshot schema = mixedScoringSchema();
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(source, schema);
        final ResidentScoringStatistics statistics = ResidentScoringStatistics.fromSchema(
                source.localDocumentCount(),
                index,
                schema);

        final ExecutionScoringFieldStatistics titleField = statistics.fieldStatistics(TITLE_FIELD_ID);
        final ExecutionDocumentFieldStatistics titleDocumentField =
                statistics.documentFieldStatistics(TITLE_FIELD_ID);
        final ExecutionScoringFieldStatistics bodyField = statistics.fieldStatistics(BODY_FIELD_ID);
        final ExecutionDocumentFieldStatistics bodyDocumentField =
                statistics.documentFieldStatistics(BODY_FIELD_ID);

        assertEquals(1L, titleField.fieldDocumentCount());
        assertEquals(6L, titleField.fieldLengthSum());
        assertEquals(ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH, titleDocumentField.profile());
        assertEquals(0, titleDocumentField.recordSizeBytes());
        assertEquals(3L, bodyField.fieldDocumentCount());
        assertEquals(4L, bodyField.fieldLengthSum());
        assertEquals(ExecutionDocumentFieldStatisticsProfile.MEASURED_INT32_FIELD_LENGTH, bodyDocumentField.profile());
        assertEquals(Integer.BYTES, bodyDocumentField.recordSizeBytes());
        assertArrayEquals(new int[] {BODY_FIELD_ID}, index.fieldLengthEvidence().fieldIdsCopy());
    }

    @Test
    void splitsLargeTermAcrossMultipleTermOwnedSlicesAndPages() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, repeatedBodyDocuments("alpha", 20));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 16);
        final int termIndex = index.lookupTermIndex(bodyKey("alpha"));

        assertTrue(index.sliceCount() > 1);
        assertTrue(index.physicalPageCount() > 1);
        for (int sliceIndex = 0; sliceIndex < index.sliceCount(); sliceIndex++) {
            assertEquals(termIndex, index.sliceTermIndex(sliceIndex));
            assertEquals(sliceIndex, index.frameEntry(sliceIndex).sliceIndex());
            assertEquals(ResidentSliceDocuments.RANGE, index.frameEntry(sliceIndex).codecKind());
        }
        final PostingListDescriptor descriptor = index.descriptor(bodyKey("alpha"));
        assertEquals(index.sliceCount(), descriptor.pages().size());
        assertEquals(index.sliceCount(), descriptor.frames().size());
        for (int sliceIndex = 0; sliceIndex < index.sliceCount(); sliceIndex++) {
            assertEquals(sliceIndex, descriptor.pages().get(sliceIndex).pageIndex());
            assertEquals(sliceIndex, descriptor.frames().get(sliceIndex).pageIndex());
            assertEquals(PostingCodecKind.RUN_LENGTH, descriptor.frames().get(sliceIndex).codecKind());
            assertEquals(index.slicePayloadOffset(sliceIndex),
                    descriptor.frames().get(sliceIndex).payloadRef().payloadOffset());
        }
        assertDecoded(index.cursor(bodyKey("alpha")), sequential(20), repeatedInt(1, 20));
    }

    @Test
    void boundTermEntryCarriesDocumentFrequencyAndOpensCursorFromTermIndex() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                document("doc-0", "", "alpha"),
                document("doc-1", "", "beta"),
                document("doc-2", "", "alpha alpha"));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 64);

        final ResidentBoundTermEntry alpha = index.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("alpha"),
                hash.low("alpha"));
        final ResidentBoundTermEntry mismatchedKey = new ResidentBoundTermEntry(
                index,
                BODY_FIELD_ID,
                99L,
                100L,
                alpha.termIndexForTesting(),
                Math.toIntExact(alpha.termDocumentFrequency()));

        assertTrue(alpha.present());
        assertEquals(2L, alpha.termDocumentFrequency());
        assertExecutionDecoded(alpha.openCursor(), new int[] {0, 2}, new int[] {1, 2});
        assertExecutionDecoded(mismatchedKey.openCursor(), new int[] {0, 2}, new int[] {1, 2});
        final PostingCursor reusable = index.reusableCursor();
        assertTrue(mismatchedKey.resetCursor(reusable));
        assertDecoded(reusable, new int[] {0, 2}, new int[] {1, 2});
    }

    @Test
    void boundTermEntryCarriesFullHashSpanThroughOpenAndReset() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                document("doc-0", "", "alpha"),
                document("doc-1", "", "beta"),
                document("doc-2", "", "alpha alpha"));
        final ResidentEncodedPostingIndex sortedIndex = ResidentEncodedPostingIndex.build(barrel, 64);
        final ResidentEncodedPostingIndexSnapshot snapshot = sortedIndex.persistentSnapshot();
        final ResidentEncodedPostingIndex fullHashIndex = sortedIndex.withFieldTermFullHashLookup(
                new ArrayBackedFullHashLookup(
                        snapshot.fieldIdsCopy(),
                        snapshot.termHashHighsCopy(),
                        snapshot.termHashLowsCopy(),
                        snapshot.termPostingCountsCopy(),
                        snapshot.firstSliceIndexesCopy(),
                        snapshot.termSliceCountsCopy()));

        final ResidentBoundTermEntry alpha = fullHashIndex.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("alpha"),
                hash.low("alpha"));

        assertTrue(alpha.present());
        assertTrue(alpha.fullHashBindingForTesting());
        assertEquals(2L, alpha.termDocumentFrequency());
        assertEquals(snapshot.firstSliceIndexesCopy()[alpha.termIndexForTesting()], alpha.firstSliceIndexForTesting());
        assertEquals(snapshot.termSliceCountsCopy()[alpha.termIndexForTesting()], alpha.sliceCountForTesting());
        assertExecutionDecoded(alpha.openCursor(), new int[] {0, 2}, new int[] {1, 2});
        final PostingCursor reusable = fullHashIndex.reusableCursor();
        assertTrue(alpha.resetCursor(reusable));
        assertDecoded(reusable, new int[] {0, 2}, new int[] {1, 2});
    }

    @Test
    void trustedFullHashAttachUsesSortedMetadataAfterShallowReopen() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                document("doc-0", "", "alpha"),
                document("doc-1", "", "beta"));
        final ResidentEncodedPostingIndex sortedIndex = ResidentEncodedPostingIndex.build(barrel, 64);
        final ResidentEncodedPostingIndexSnapshot snapshot = sortedIndex.persistentSnapshot();
        final int[] mismatchedPostingCounts = snapshot.termPostingCountsCopy();
        mismatchedPostingCounts[0] = Math.addExact(mismatchedPostingCounts[0], 1);
        final int[] mismatchedFirstSliceIndexes = snapshot.firstSliceIndexesCopy();
        mismatchedFirstSliceIndexes[0] = snapshot.firstSliceIndexesCopy()[1];
        final int[] mismatchedSliceCounts = snapshot.termSliceCountsCopy();
        mismatchedSliceCounts[0] = snapshot.termSliceCountsCopy()[1];
        final ArrayBackedFullHashLookup mismatchedLookup = new ArrayBackedFullHashLookup(
                snapshot.fieldIdsCopy(),
                snapshot.termHashHighsCopy(),
                snapshot.termHashLowsCopy(),
                mismatchedPostingCounts,
                mismatchedFirstSliceIndexes,
                mismatchedSliceCounts);

        assertThrows(IllegalArgumentException.class, () -> sortedIndex.withFieldTermFullHashLookup(mismatchedLookup));
        final ResidentEncodedPostingIndex trustedIndex =
                sortedIndex.withTrustedFieldTermFullHashLookupForReopen(mismatchedLookup);
        final ResidentBoundTermEntry alpha = trustedIndex.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("alpha"),
                hash.low("alpha"));

        assertTrue(trustedIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertTrue(alpha.present());
        assertEquals(1L, alpha.termDocumentFrequency());
        assertExecutionDecoded(alpha.openCursor(), new int[] {0}, new int[] {1});
    }

    @Test
    void trustedFullHashAttachFallsBackWhenTermIndexIsInvalidAfterShallowReopen() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                document("doc-0", "", "alpha"),
                document("doc-1", "", "beta"));
        final ResidentEncodedPostingIndex sortedIndex = ResidentEncodedPostingIndex.build(barrel, 64);
        final ResidentEncodedPostingIndexSnapshot snapshot = sortedIndex.persistentSnapshot();
        final int[] termIndexes = new int[] {1, 0};
        final ArrayBackedFullHashLookup mismatchedLookup = new ArrayBackedFullHashLookup(
                snapshot.fieldIdsCopy(),
                snapshot.termHashHighsCopy(),
                snapshot.termHashLowsCopy(),
                snapshot.termPostingCountsCopy(),
                snapshot.firstSliceIndexesCopy(),
                snapshot.termSliceCountsCopy(),
                termIndexes);
        final ResidentEncodedPostingIndex trustedIndex =
                sortedIndex.withTrustedFieldTermFullHashLookupForReopen(mismatchedLookup);
        final ResidentBoundTermEntry alpha = trustedIndex.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("alpha"),
                hash.low("alpha"));

        assertTrue(trustedIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertTrue(alpha.present());
        assertTrue(trustedIndex.fieldTermKeyFullHashLookupDisabledForTesting());
        assertEquals(1L, alpha.termDocumentFrequency());
        assertExecutionDecoded(alpha.openCursor(), new int[] {0}, new int[] {1});
    }

    @Test
    void trustedFullHashAttachFallsBackWhenLocatorMissesExistingSortedTerm() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                document("doc-0", "", "alpha"),
                document("doc-1", "", "beta"));
        final ResidentEncodedPostingIndex sortedIndex = ResidentEncodedPostingIndex.build(barrel, 64);
        final ResidentEncodedPostingIndexSnapshot snapshot = sortedIndex.persistentSnapshot();
        final long[] termHashHighs = snapshot.termHashHighsCopy();
        final long[] termHashLows = snapshot.termHashLowsCopy();
        termHashHighs[0] = hash.high("gamma");
        termHashLows[0] = hash.low("gamma");
        final ArrayBackedFullHashLookup missingAlphaLookup = new ArrayBackedFullHashLookup(
                snapshot.fieldIdsCopy(),
                termHashHighs,
                termHashLows,
                snapshot.termPostingCountsCopy(),
                snapshot.firstSliceIndexesCopy(),
                snapshot.termSliceCountsCopy());

        assertThrows(IllegalArgumentException.class, () -> sortedIndex.withFieldTermFullHashLookup(missingAlphaLookup));
        final ResidentEncodedPostingIndex trustedIndex =
                sortedIndex.withTrustedFieldTermFullHashLookupForReopen(missingAlphaLookup);
        final ResidentBoundTermEntry alpha = trustedIndex.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("alpha"),
                hash.low("alpha"));

        assertTrue(trustedIndex.fieldTermKeyFullHashLookupAcceleratedForTesting());
        assertTrue(alpha.present());
        assertTrue(trustedIndex.fieldTermKeyFullHashLookupDisabledForTesting());
        assertEquals(1L, alpha.termDocumentFrequency());
        assertExecutionDecoded(alpha.openCursor(), new int[] {0}, new int[] {1});
    }

    @Test
    void trustedFullHashAttachDisablesAfterCorruptLookupFailure() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                document("doc-0", "", "alpha"),
                document("doc-1", "", "beta"));
        final ResidentEncodedPostingIndex sortedIndex = ResidentEncodedPostingIndex.build(barrel, 64);
        final ResidentEncodedPostingIndexSnapshot snapshot = sortedIndex.persistentSnapshot();
        final FailingFullHashLookup failingLookup = new FailingFullHashLookup(
                new ArrayBackedFullHashLookup(
                        snapshot.fieldIdsCopy(),
                        snapshot.termHashHighsCopy(),
                        snapshot.termHashLowsCopy(),
                        snapshot.termPostingCountsCopy(),
                        snapshot.firstSliceIndexesCopy(),
                        snapshot.termSliceCountsCopy()),
                new CorruptBarrelException("Synthetic full-hash locator corruption."),
                null);
        final ResidentEncodedPostingIndex trustedIndex =
                sortedIndex.withTrustedFieldTermFullHashLookupForReopen(failingLookup);

        final ResidentBoundTermEntry alpha = assertDoesNotThrow(() -> trustedIndex.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("alpha"),
                hash.low("alpha")));
        assertTrue(alpha.present());
        assertEquals(1L, alpha.termDocumentFrequency());
        assertExecutionDecoded(alpha.openCursor(), new int[] {0}, new int[] {1});
        assertTrue(trustedIndex.fieldTermKeyFullHashLookupDisabledForTesting());
        assertEquals(1, failingLookup.lookupCalls());
        assertEquals(0, failingLookup.closeCalls());

        final ResidentBoundTermEntry beta = trustedIndex.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("beta"),
                hash.low("beta"));
        assertTrue(beta.present());
        assertEquals(1L, beta.termDocumentFrequency());
        assertEquals(1, failingLookup.lookupCalls());
        assertEquals(0, failingLookup.closeCalls());

        trustedIndex.closeOwnedResources();
        assertEquals(1, failingLookup.closeCalls());
    }

    @Test
    void trustedFullHashAttachDisablesAfterUncheckedIoLookupFailure() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, document("doc-0", "", "alpha"));
        final ResidentEncodedPostingIndex sortedIndex = ResidentEncodedPostingIndex.build(barrel, 64);
        final ResidentEncodedPostingIndexSnapshot snapshot = sortedIndex.persistentSnapshot();
        final FailingFullHashLookup failingLookup = new FailingFullHashLookup(
                new ArrayBackedFullHashLookup(
                        snapshot.fieldIdsCopy(),
                        snapshot.termHashHighsCopy(),
                        snapshot.termHashLowsCopy(),
                        snapshot.termPostingCountsCopy(),
                        snapshot.firstSliceIndexesCopy(),
                        snapshot.termSliceCountsCopy()),
                new UncheckedIOException("Synthetic full-hash locator read failure.", new IOException("synthetic")),
                null);
        final ResidentEncodedPostingIndex trustedIndex =
                sortedIndex.withTrustedFieldTermFullHashLookupForReopen(failingLookup);

        final ResidentBoundTermEntry alpha = assertDoesNotThrow(() -> trustedIndex.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("alpha"),
                hash.low("alpha")));

        assertTrue(alpha.present());
        assertExecutionDecoded(alpha.openCursor(), new int[] {0}, new int[] {1});
        assertTrue(trustedIndex.fieldTermKeyFullHashLookupDisabledForTesting());
        assertEquals(1, failingLookup.lookupCalls());
    }

    @Test
    void trustedFullHashAttachDisablesAfterBucketAccessorFailure() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, document("doc-0", "", "alpha"));
        final ResidentEncodedPostingIndex sortedIndex = ResidentEncodedPostingIndex.build(barrel, 64);
        final ResidentEncodedPostingIndexSnapshot snapshot = sortedIndex.persistentSnapshot();
        final FailingFullHashLookup failingLookup = new FailingFullHashLookup(
                new ArrayBackedFullHashLookup(
                        snapshot.fieldIdsCopy(),
                        snapshot.termHashHighsCopy(),
                        snapshot.termHashLowsCopy(),
                        snapshot.termPostingCountsCopy(),
                        snapshot.firstSliceIndexesCopy(),
                        snapshot.termSliceCountsCopy()),
                null,
                new IllegalArgumentException("Synthetic full-hash bucket metadata failure."));
        final ResidentEncodedPostingIndex trustedIndex =
                sortedIndex.withTrustedFieldTermFullHashLookupForReopen(failingLookup);

        final ResidentBoundTermEntry alpha = assertDoesNotThrow(() -> trustedIndex.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("alpha"),
                hash.low("alpha")));

        assertTrue(alpha.present());
        assertExecutionDecoded(alpha.openCursor(), new int[] {0}, new int[] {1});
        assertTrue(trustedIndex.fieldTermKeyFullHashLookupDisabledForTesting());
        assertEquals(1, failingLookup.lookupCalls());
        assertEquals(1, failingLookup.fieldAccessorCalls());
    }

    @Test
    void trustedFullHashAttachDisablesWhenLocatorKeyMismatchesSortedMetadata() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                document("doc-0", "", "alpha"),
                document("doc-1", "", "beta"));
        final ResidentEncodedPostingIndex sortedIndex = ResidentEncodedPostingIndex.build(barrel, 64);
        final ResidentEncodedPostingIndexSnapshot snapshot = sortedIndex.persistentSnapshot();
        final long[] termHashHighs = snapshot.termHashHighsCopy();
        final long[] termHashLows = snapshot.termHashLowsCopy();
        termHashHighs[0] = hash.high("gamma");
        termHashLows[0] = hash.low("gamma");
        final BucketReturningFullHashLookup mismatchedLookup = new BucketReturningFullHashLookup(
                new ArrayBackedFullHashLookup(
                        snapshot.fieldIdsCopy(),
                        termHashHighs,
                        termHashLows,
                        snapshot.termPostingCountsCopy(),
                        snapshot.firstSliceIndexesCopy(),
                        snapshot.termSliceCountsCopy()),
                0);
        final ResidentEncodedPostingIndex trustedIndex =
                sortedIndex.withTrustedFieldTermFullHashLookupForReopen(mismatchedLookup);

        final ResidentBoundTermEntry alpha = trustedIndex.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("alpha"),
                hash.low("alpha"));

        assertTrue(alpha.present());
        assertExecutionDecoded(alpha.openCursor(), new int[] {0}, new int[] {1});
        assertTrue(trustedIndex.fieldTermKeyFullHashLookupDisabledForTesting());
        assertEquals(1, mismatchedLookup.lookupCalls());
        final ResidentBoundTermEntry beta = trustedIndex.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("beta"),
                hash.low("beta"));
        assertTrue(beta.present());
        assertEquals(1, mismatchedLookup.lookupCalls());
    }

    @Test
    void trustedFullHashAttachDisablesWhenLocatorTermIndexIsOutsideSortedMetadata() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                document("doc-0", "", "alpha"),
                document("doc-1", "", "beta"));
        final ResidentEncodedPostingIndex sortedIndex = ResidentEncodedPostingIndex.build(barrel, 64);
        final ResidentEncodedPostingIndexSnapshot snapshot = sortedIndex.persistentSnapshot();
        final int[] termIndexes = new int[] {snapshot.fieldIdsCopy().length, 1};
        final ArrayBackedFullHashLookup invalidTermIndexLookup = new ArrayBackedFullHashLookup(
                snapshot.fieldIdsCopy(),
                snapshot.termHashHighsCopy(),
                snapshot.termHashLowsCopy(),
                snapshot.termPostingCountsCopy(),
                snapshot.firstSliceIndexesCopy(),
                snapshot.termSliceCountsCopy(),
                termIndexes);
        final ResidentEncodedPostingIndex trustedIndex =
                sortedIndex.withTrustedFieldTermFullHashLookupForReopen(invalidTermIndexLookup);

        final ResidentBoundTermEntry alpha = trustedIndex.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("alpha"),
                hash.low("alpha"));

        assertTrue(alpha.present());
        assertExecutionDecoded(alpha.openCursor(), new int[] {0}, new int[] {1});
        assertTrue(trustedIndex.fieldTermKeyFullHashLookupDisabledForTesting());
    }

    @Test
    void trustedFullHashAttachKeepsNormalMissTerminal() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, document("doc-0", "", "alpha"));
        final ResidentEncodedPostingIndex sortedIndex = ResidentEncodedPostingIndex.build(barrel, 64);
        final ResidentEncodedPostingIndexSnapshot snapshot = sortedIndex.persistentSnapshot();
        final ResidentEncodedPostingIndex trustedIndex =
                sortedIndex.withTrustedFieldTermFullHashLookupForReopen(new ArrayBackedFullHashLookup(
                        snapshot.fieldIdsCopy(),
                        snapshot.termHashHighsCopy(),
                        snapshot.termHashLowsCopy(),
                        snapshot.termPostingCountsCopy(),
                        snapshot.firstSliceIndexesCopy(),
                        snapshot.termSliceCountsCopy()));

        final ResidentBoundTermEntry missing = trustedIndex.bindTermEntry(
                BODY_FIELD_ID,
                hash.high("gamma"),
                hash.low("gamma"));

        assertFalse(missing.present());
        assertFalse(trustedIndex.fieldTermKeyFullHashLookupDisabledForTesting());
    }

    @Test
    void validatedFullHashAttachFailsClosedWhenLocatorAccessFails() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, document("doc-0", "", "alpha"));
        final ResidentEncodedPostingIndex sortedIndex = ResidentEncodedPostingIndex.build(barrel, 64);
        final ResidentEncodedPostingIndexSnapshot snapshot = sortedIndex.persistentSnapshot();
        final FailingFullHashLookup failingLookup = new FailingFullHashLookup(
                new ArrayBackedFullHashLookup(
                        snapshot.fieldIdsCopy(),
                        snapshot.termHashHighsCopy(),
                        snapshot.termHashLowsCopy(),
                        snapshot.termPostingCountsCopy(),
                        snapshot.firstSliceIndexesCopy(),
                        snapshot.termSliceCountsCopy()),
                null,
                new IllegalArgumentException("Synthetic validated full-hash failure."));

        assertThrows(IllegalArgumentException.class, () -> sortedIndex.withFieldTermFullHashLookup(failingLookup));
    }

    @Test
    void boundTermEntryOpenAndResetUseStoredSpanInsteadOfTermIndexSpan() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                document("doc-0", "", "alpha"),
                document("doc-1", "", "beta"),
                document("doc-2", "", "alpha alpha"));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 64);
        final int alphaTermIndex = index.lookupTermIndex(bodyKey("alpha"));
        final int betaTermIndex = index.lookupTermIndex(bodyKey("beta"));

        final ResidentBoundTermEntry alphaKeyWithBetaSpan = new ResidentBoundTermEntry(
                index,
                BODY_FIELD_ID,
                hash.high("alpha"),
                hash.low("alpha"),
                alphaTermIndex,
                index.postingCountForFieldTermKey(BODY_FIELD_ID, hash.high("beta"), hash.low("beta")),
                index.firstSliceIndexAtTermIndex(betaTermIndex),
                index.sliceCountAtTermIndex(betaTermIndex),
                true,
                SkipUsagePolicy.ENABLED_AUTO);

        assertTrue(alphaKeyWithBetaSpan.fullHashBindingForTesting());
        assertExecutionDecoded(alphaKeyWithBetaSpan.openCursor(), new int[] {1}, new int[] {1});
        final PostingCursor reusable = index.reusableCursor();
        assertTrue(alphaKeyWithBetaSpan.resetCursor(reusable));
        assertDecoded(reusable, new int[] {1}, new int[] {1});
    }

    @Test
    void nextTermFillsRemainingPageCapacityAtPostingRecordGranularity() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                termRunDocuments("alpha", 14, "beta", 16));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 16);
        final int alphaTermIndex = index.lookupTermIndex(bodyKey("alpha"));
        final int betaTermIndex = index.lookupTermIndex(bodyKey("beta"));

        assertEquals(3, index.sliceCount());
        assertEquals(2, index.physicalPageCount());
        assertEquals(16, index.physicalPageUsedBytes(0));
        assertEquals(0, index.physicalPageFreeBytes(0));
        assertEquals(0, index.physicalPagePaddingBytes(0));
        assertEquals(1.0D, index.physicalPageUtilizationRatio(0), 0.0D);
        assertEquals(14, index.physicalPageUsedBytes(1));
        assertEquals(2, index.physicalPageFreeBytes(1));
        assertEquals(2, index.slicesPerPhysicalPage(0));
        assertEquals(1, index.slicesPerPhysicalPage(1));
        assertEquals(alphaTermIndex, index.sliceTermIndex(0));
        assertEquals(betaTermIndex, index.sliceTermIndex(1));
        assertEquals(betaTermIndex, index.sliceTermIndex(2));
        assertEquals(0, index.slicePhysicalPageIndex(1));
        assertEquals(14, index.slicePageOffset(1));
        assertEquals(2, index.slicePostingCount(1));
        assertEquals(14, index.slicePostingCount(2));
        assertEquals("compact-resident-logical-page", index.compactStorageInterpretation());
        assertEquals("unsupported/deferred for alpha", index.alignedStorageInterpretation());
        assertEquals(0, index.paddingBytes());
        assertEquals(index.physicalPageUsedBytes(0) + index.physicalPageUsedBytes(1), index.payloadBytes());

        assertDecoded(index.cursor(bodyKey("alpha")), sequential(14), repeatedInt(1, 14));
        assertDecoded(index.cursor(bodyKey("beta")), sequentialRange(14, 16), repeatedInt(1, 16));
    }

    @Test
    void multiBytePack7RecordExactlyFillsRemainingPageCapacity() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                concat(
                        concat(termRunDocuments("alpha", 12, "beta", 0),
                                document("doc-12", "", repeatedTerm("alpha", 128))),
                        document("doc-13", "", repeatedTerm("beta", 128))));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 16);
        final int alphaTermIndex = index.lookupTermIndex(bodyKey("alpha"));
        final int betaTermIndex = index.lookupTermIndex(bodyKey("beta"));

        assertEquals(16, index.pageTargetBytes());
        assertEquals(1, index.physicalPageCount());
        assertEquals(16, index.physicalPageUsedBytes(0));
        assertEquals(0, index.physicalPageFreeBytes(0));
        assertEquals(0, index.physicalPagePaddingBytes(0));
        assertEquals(1.0D, index.physicalPageUtilizationRatio(0), 0.0D);
        assertEquals(16, index.payloadBytes());
        assertEquals(2, index.slicesPerPhysicalPage(0));
        assertEquals(alphaTermIndex, index.sliceTermIndex(0));
        assertEquals(betaTermIndex, index.sliceTermIndex(1));
        assertEquals(0, index.slicePhysicalPageIndex(1));
        assertEquals(14, index.slicePageOffset(1));
        assertEquals(14, index.slicePayloadOffset(1));
        assertEquals(2, index.slicePayloadLength(1));
        assertEquals(0, index.sliceDocPayloadLength(1));
        assertEquals(1, index.slicePostingCount(1));
        assertEquals("compact-resident-logical-page", index.compactStorageInterpretation());
        assertEquals("unsupported/deferred for alpha", index.alignedStorageInterpretation());

        assertDecoded(index.cursor(bodyKey("alpha")), sequential(13), new int[] {1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 128});
        assertDecoded(index.cursor(bodyKey("beta")), new int[] {13}, new int[] {128});
    }

    @Test
    void multiBytePack7RecordStartsNewPageWhenItDoesNotFitRemainingCapacity() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                concat(termRunDocuments("alpha", 15, "beta", 0), document("doc-15", "", repeatedTerm("beta", 128))));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 16);
        final int betaTermIndex = index.lookupTermIndex(bodyKey("beta"));

        assertEquals(16, index.pageTargetBytes());
        assertEquals(2, index.sliceCount());
        assertEquals(2, index.physicalPageCount());
        assertEquals(15, index.physicalPageUsedBytes(0));
        assertEquals(1, index.physicalPageFreeBytes(0));
        assertEquals(0, index.physicalPagePaddingBytes(0));
        assertEquals(0.9375D, index.physicalPageUtilizationRatio(0), 0.0D);
        assertEquals(2, index.physicalPageUsedBytes(1));
        assertEquals(14, index.physicalPageFreeBytes(1));
        assertEquals(0, index.physicalPagePaddingBytes(1));
        assertEquals(17, index.payloadBytes());
        assertEquals(1, index.slicesPerPhysicalPage(0));
        assertEquals(1, index.slicesPerPhysicalPage(1));
        assertEquals(betaTermIndex, index.sliceTermIndex(1));
        assertEquals(1, index.slicePhysicalPageIndex(1));
        assertEquals(15, index.slicePayloadOffset(1));
        assertEquals(0, index.slicePageOffset(1));
        assertEquals(2, index.slicePayloadLength(1));
        assertEquals(0, index.sliceDocPayloadLength(1));
        assertEquals(1, index.slicePostingCount(1));
        assertEquals("compact-resident-logical-page", index.compactStorageInterpretation());
        assertEquals("unsupported/deferred for alpha", index.alignedStorageInterpretation());

        assertDecoded(index.cursor(bodyKey("beta")), new int[] {15}, new int[] {128});
    }

    @Test
    void pack7IntRecordCannotExceedMinimumResidentPageTarget() {
        final int maxDocValueBytes = ResidentDeltaPack7CodecV0.encodedLength(Integer.MAX_VALUE);
        final int maxFrequencyBytes = ResidentDeltaPack7CodecV0.encodedLength(Integer.MAX_VALUE);
        final int maxV0RecordBytes = maxDocValueBytes + maxFrequencyBytes;

        assertEquals(5, maxDocValueBytes);
        assertEquals(5, maxFrequencyBytes);
        assertEquals(10, maxV0RecordBytes);
        assertTrue(maxV0RecordBytes < 16);
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> ResidentEncodedPostingIndex.build(
                        barrel(new FixedTermHashFunction(), document("doc-0", "", "alpha")),
                        maxV0RecordBytes));
        assertTrue(exception.getMessage().contains("pageTargetBytes must be at least 16"));
    }

    @Test
    void replacementSourceRejectsCanonicalEvidenceMissingFromPostingDictionary() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrel(hash, document("doc-0", "", "alpha")),
                64);
        final byte[] bytes = "beta".getBytes(StandardCharsets.UTF_8);
        final ResidentCanonicalTermEvidence invalidEvidence = new ResidentCanonicalTermEvidence(
                new int[] {BODY_FIELD_ID},
                new AnalyzerId[] {ANALYZER_ID},
                new long[] {hash.high("beta")},
                new long[] {hash.low("beta")},
                new int[] {0},
                new int[] {bytes.length},
                bytes);

        assertThrows(IllegalArgumentException.class,
                () -> new ResidentPostingEvidenceReplacementExecutor.Source(
                        index,
                        new FilteringLiveDocs(index.maxDoc(), -1),
                        invalidEvidence));
    }

    @Test
    void docAndFrequencyStreamBoundariesRemainCorrectAfterPageSplit() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrel(hash, repeatedBodyDocuments("alpha", 17)),
                16);

        assertEquals(2, index.sliceCount());
        assertEquals(2, index.physicalPageCount());
        assertEquals(16, index.physicalPageUsedBytes(0));
        assertEquals(1, index.physicalPageUsedBytes(1));
        assertEquals(16, index.slicePostingCount(0));
        assertEquals(0, index.sliceDocPayloadLength(0));
        assertEquals(16, index.slicePayloadLength(0));
        assertEquals(1, index.slicePostingCount(1));
        assertEquals(0, index.sliceDocPayloadLength(1));
        assertEquals(1, index.slicePayloadLength(1));
        assertEquals(index.slicePayloadOffset(1) + index.sliceDocPayloadLength(1),
                index.slicePayloadOffset(1));

        assertDecoded(index.cursor(bodyKey("alpha")), sequential(17), repeatedInt(1, 17));
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> ResidentDeltaPack7CodecV0.validateSlice(
                        new byte[] {0, 1, 0},
                        0,
                        3,
                        1,
                        1,
                        1,
                        0,
                        0));
        assertTrue(exception.getMessage().contains("trailing undecoded bytes"));
    }

    @Test
    void largeTermContinuationKeepsEachSliceOwnedByOneTerm() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrel(hash, repeatedBodyDocuments("alpha", 24)),
                16);
        final int alphaTermIndex = index.lookupTermIndex(bodyKey("alpha"));

        assertEquals(2, index.physicalPageCount());
        for (int sliceIndex = 0; sliceIndex < index.sliceCount(); sliceIndex++) {
            assertEquals(alphaTermIndex, index.sliceTermIndex(sliceIndex));
            assertTrue(index.slicePayloadLength(sliceIndex) <= index.pageTargetBytes());
            assertTrue(index.slicePageOffset(sliceIndex) + index.slicePayloadLength(sliceIndex)
                    <= index.physicalPageUsedBytes(index.slicePhysicalPageIndex(sliceIndex)));
        }
        assertDecoded(index.cursor(bodyKey("alpha")), sequential(24), repeatedInt(1, 24));
    }

    @Test
    void exactLookupUsesPackedSliceMetadataWithoutCrossTermPayloadLeakage() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, document("doc-0", "", "alpha beta beta"));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 64);
        final PostingListDescriptor betaDescriptor = index.descriptor(bodyKey("beta"));

        assertEquals(1, index.physicalPageCount());
        assertEquals(1, betaDescriptor.pages().size());
        assertEquals(1, betaDescriptor.frames().size());
        assertEquals(PostingCodecKind.RUN_LENGTH, betaDescriptor.frames().get(0).codecKind());
        assertEquals(index.slicePayloadOffset(index.lookupTermIndex(bodyKey("beta"))),
                betaDescriptor.pages().get(0).payloadRef().payloadOffset());
        assertDecoded(index.cursor(bodyKey("beta")), new int[] {0}, new int[] {2});
        assertDecoded(index.cursor(bodyKey("alpha")), new int[] {0}, new int[] {1});
    }

    @Test
    void aggregatesDuplicateEvidenceAndMatchesArraySlicePath() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(
                hash,
                document("doc-0", "", "alpha alpha alpha"),
                document("doc-1", "", "alpha beta"));
        final ResidentEncodedPostingIndex encoded = ResidentEncodedPostingIndex.build(barrel, 64);
        final ResidentPostingIndex array = ResidentPostingIndex.build(barrel);
        final int oldTermOrdinal = barrel.termOrdinal(
                BODY_FIELD_ID,
                hash.high("alpha"),
                hash.low("alpha"));

        final DecodedPostings arrayDecoded = decode(array.cursor(oldTermOrdinal));
        final DecodedPostings encodedDecoded = decode(encoded.cursor(bodyKey("alpha")));

        assertArrayEquals(new int[] {0, 1}, encodedDecoded.localDocIds);
        assertArrayEquals(new int[] {3, 1}, encodedDecoded.frequencies);
        assertArrayEquals(arrayDecoded.localDocIds, encodedDecoded.localDocIds);
        assertArrayEquals(arrayDecoded.frequencies, encodedDecoded.frequencies);
    }

    @Test
    void validatesMalformedBoundsCountsAndUnsupportedCodecKinds() {
        final byte[] payload = new byte[4];

        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingSliceDirectory.validateSliceBounds(
                        payload,
                        -1,
                        1,
                        1,
                        1,
                        ResidentDeltaPack7CodecV0.CODEC_KIND));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingSliceDirectory.validateSliceBounds(
                        payload,
                        3,
                        2,
                        1,
                        1,
                        ResidentDeltaPack7CodecV0.CODEC_KIND));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingSliceDirectory.validateSliceBounds(
                        payload,
                        0,
                        1,
                        1,
                        0,
                        ResidentDeltaPack7CodecV0.CODEC_KIND));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingSliceDirectory.validateSliceBounds(payload, 0, 1, 1, 1, 99));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingSliceDirectory.validatePhysicalPageBounds(
                        new int[] {0},
                        new int[] {1},
                        16,
                        1,
                        0,
                        0,
                        1));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingSliceDirectory.validatePhysicalPageBounds(
                        new int[] {0},
                        new int[] {17},
                        16,
                        0,
                        0,
                        0,
                        1));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingSliceDirectory.validatePhysicalPageBounds(
                        new int[] {4},
                        new int[] {4},
                        16,
                        0,
                        0,
                        0,
                        1));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingSliceDirectory.validatePhysicalPageBounds(
                        new int[] {0},
                        new int[] {1},
                        16,
                        0,
                        0,
                        0,
                        2));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingSliceDirectory.validatePhysicalPageDirectory(
                        payload,
                        new int[] {0, 3},
                        new int[] {1, 1},
                        16));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingSliceDirectory.validatePhysicalPageDirectory(
                        payload,
                        new int[] {0},
                        new int[] {5},
                        16));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingSliceDirectory.validatePhysicalPageDirectory(
                        payload,
                        new int[] {0},
                        new int[] {3},
                        16));

        final byte[] adjacentPayload = {0, 1, 0, 1};
        final ResidentPostingSliceDirectory.Builder adjacent = new ResidentPostingSliceDirectory.Builder();
        adjacent.add(singlePostingSlice(0, 0, 0, 0));
        adjacent.add(singlePostingSlice(1, 0, 2, 2));
        assertDoesNotThrow(() -> adjacent.build().validateAgainstPayload(
                adjacentPayload,
                new int[] {0},
                new int[] {4},
                16,
                1));

        final byte[] overlappingPayload = {0, 1};
        final ResidentPostingSliceDirectory.Builder overlapping = new ResidentPostingSliceDirectory.Builder();
        overlapping.add(singlePostingSlice(0, 0, 0, 0));
        overlapping.add(singlePostingSlice(1, 0, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> overlapping.build().validateAgainstPayload(
                        overlappingPayload,
                        new int[] {0},
                        new int[] {2},
                        16,
                        1));

        final byte[] gappedPayload = {0, 1, 0, 0, 1};
        final ResidentPostingSliceDirectory.Builder gapped = new ResidentPostingSliceDirectory.Builder();
        gapped.add(singlePostingSlice(0, 0, 0, 0));
        gapped.add(singlePostingSlice(1, 0, 3, 3));
        assertThrows(IllegalArgumentException.class,
                () -> gapped.build().validateAgainstPayload(
                        gappedPayload,
                        new int[] {0},
                        new int[] {5},
                        16,
                        1));
    }

    @Test
    void compactLayoutDiagnosticAccessorsRejectInvalidPageIndexes() {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrel(new FixedTermHashFunction(), repeatedBodyDocuments("alpha", 9)),
                16);
        final int pageCount = index.physicalPageCount();

        assertThrows(IndexOutOfBoundsException.class, () -> index.physicalPageUsedBytes(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> index.physicalPageFreeBytes(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> index.physicalPagePaddingBytes(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> index.physicalPageUtilizationRatio(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> index.physicalPageUsedBytes(pageCount));
        assertThrows(IndexOutOfBoundsException.class, () -> index.physicalPageFreeBytes(pageCount));
        assertThrows(IndexOutOfBoundsException.class, () -> index.physicalPagePaddingBytes(pageCount));
        assertThrows(IndexOutOfBoundsException.class, () -> index.physicalPageUtilizationRatio(pageCount));
    }

    @Test
    void malformedCompactPageUsageFailsBeforeDiagnosticsCanReportInvalidState() {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrel(new FixedTermHashFunction(), repeatedBodyDocuments("alpha", 9)),
                16);
        final ResidentEncodedPostingIndexSnapshot snapshot = index.persistentSnapshot();
        final int[] malformedUsedBytes = snapshot.physicalPageUsedBytesCopy();
        malformedUsedBytes[0] = index.pageTargetBytes() + 1;

        assertThrows(IllegalArgumentException.class, () -> ResidentEncodedPostingIndex.fromPersistentSnapshot(
                snapshotWithPhysicalPageUsedBytes(snapshot, malformedUsedBytes)));
    }

    @Test
    void persistentSnapshotRoundTripPreservesCompactLayoutDiagnostics() {
        final ResidentEncodedPostingIndex first = ResidentEncodedPostingIndex.build(
                barrel(new FixedTermHashFunction(), termRunDocuments("alpha", 7, "beta", 8)),
                16);

        final ResidentEncodedPostingIndex second =
                ResidentEncodedPostingIndex.fromPersistentSnapshot(first.persistentSnapshot());

        assertEquals(first.physicalPageCount(), second.physicalPageCount());
        assertEquals(first.pageTargetBytes(), second.pageTargetBytes());
        assertEquals(first.payloadBytes(), second.payloadBytes());
        for (int pageIndex = 0; pageIndex < first.physicalPageCount(); pageIndex++) {
            assertEquals(first.physicalPageUsedBytes(pageIndex), second.physicalPageUsedBytes(pageIndex));
            assertEquals(first.physicalPageFreeBytes(pageIndex), second.physicalPageFreeBytes(pageIndex));
            assertEquals(first.physicalPagePaddingBytes(pageIndex), second.physicalPagePaddingBytes(pageIndex));
            assertEquals(
                    first.physicalPageUtilizationRatio(pageIndex),
                    second.physicalPageUtilizationRatio(pageIndex),
                    0.0D);
            assertEquals(
                    second.pageTargetBytes(),
                    second.physicalPageUsedBytes(pageIndex)
                            + second.physicalPageFreeBytes(pageIndex)
                            + second.physicalPagePaddingBytes(pageIndex));
        }
    }

    @Test
    void deterministicLayoutHasStableExplanationAndDirectoryShape() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final DocumentInput[] documents = {
                document("doc-0", "", "alpha beta"),
                document("doc-1", "", "alpha gamma"),
                document("doc-2", "", "beta")
        };
        final ResidentEncodedPostingIndex first = ResidentEncodedPostingIndex.build(barrel(hash, documents), 64);
        final ResidentEncodedPostingIndex second = ResidentEncodedPostingIndex.build(barrel(hash, documents), 64);

        assertEquals(first.termCount(), second.termCount());
        assertEquals(first.sliceCount(), second.sliceCount());
        assertEquals(first.physicalPageCount(), second.physicalPageCount());
        assertEquals(first.physicalPageUsedBytes(0), second.physicalPageUsedBytes(0));
        assertEquals("resident-pack7-v0", first.explanation().layoutMode());
        assertEquals(64, first.explanation().pageTargetBytes());
        assertEquals(first.termCount(), first.explanation().termCount());
        assertEquals(first.sliceCount(), first.explanation().sliceCount());
        assertTrue(first.explanation().codecDescription().contains("Pack7"));
    }

    @Test
    void decodeUsesCallerProvidedPrimitiveBuffersAcrossBatches() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrel(hash, repeatedBodyDocuments("alpha", 5)),
                16);
        final PostingCursor cursor = index.cursor(bodyKey("alpha"));
        final int[] localDocIds = new int[2];
        final int[] frequencies = new int[2];

        assertEquals(2, cursor.decodeNext(localDocIds, frequencies));
        assertArrayEquals(new int[] {0, 1}, localDocIds);
        assertArrayEquals(new int[] {1, 1}, frequencies);
        assertEquals(2, cursor.decodeNext(localDocIds, frequencies));
        assertArrayEquals(new int[] {2, 3}, localDocIds);
        assertArrayEquals(new int[] {1, 1}, frequencies);
        assertEquals(1, cursor.decodeNext(localDocIds, frequencies));
        assertEquals(4, localDocIds[0]);
        assertEquals(1, frequencies[0]);
        assertEquals(0, cursor.decodeNext(localDocIds, frequencies));
    }

    @Test
    void liveDocsFilteringRemainsOutsideImmutablePostingPayloads() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, repeatedBodyDocuments("alpha", 3));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel);
        final BarrelReader filteredReader = new EncodedTestBarrelReader(7L, index, new FilteringLiveDocs(3, 1));
        final BarrelReader allLiveReader = new EncodedTestBarrelReader(7L, index, new AllLiveTestDocs(3));
        final ResidentExactSearcher searcher = new ResidentExactSearcher(3);

        final SearchResult filtered = searcher.search(
                new SearchRequest(new ExactTermQuery(bodyKey("alpha")), 10),
                List.of(filteredReader));

        assertEquals(2L, filtered.totalHits());
        assertDecoded(allLiveReader.lookup(bodyKey("alpha")), new int[] {0, 1, 2}, new int[] {1, 1, 1});
    }

    @Test
    void evidenceCursorEnumeratesTermsAndDecodesIntoCallerBuffers() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrel(hash, document("doc-0", "", "alpha beta beta"), document("doc-1", "", "alpha")),
                64);
        final ResidentEncodedPostingEvidenceCursor cursor = index.evidenceCursor();
        final int[] localDocIds = new int[1];
        final int[] frequencies = new int[1];

        assertTrue(cursor.nextTerm());
        assertEquals(BODY_FIELD_ID, cursor.fieldId());
        assertEquals(hash.high("alpha"), cursor.termHashHigh());
        assertEquals(hash.low("alpha"), cursor.termHashLow());
        assertEquals(2, cursor.postingCount());
        assertEquals(1, cursor.decodeNext(localDocIds, frequencies));
        assertArrayEquals(new int[] {0}, localDocIds);
        assertArrayEquals(new int[] {1}, frequencies);
        assertEquals(1, cursor.decodeNext(localDocIds, frequencies));
        assertArrayEquals(new int[] {1}, localDocIds);
        assertArrayEquals(new int[] {1}, frequencies);
        assertEquals(0, cursor.decodeNext(localDocIds, frequencies));

        assertTrue(cursor.nextTerm());
        assertEquals(hash.high("beta"), cursor.termHashHigh());
        assertEquals(hash.low("beta"), cursor.termHashLow());
        assertEquals(1, cursor.decodeNext(localDocIds, frequencies));
        assertArrayEquals(new int[] {0}, localDocIds);
        assertArrayEquals(new int[] {2}, frequencies);
        assertEquals(0, cursor.decodeNext(localDocIds, frequencies));
        assertFalse(cursor.nextTerm());
    }

    @Test
    void localDocIdRemappingIsDenseDeterministicAndSkipsDeletedDocs() {
        final ResidentLocalDocIdRemapping allLive = ResidentLocalDocIdRemapping.build(new AllLiveTestDocs(3));
        assertEquals(3, allLive.liveCount());
        assertFalse(allLive.denseMappingBacked());
        assertFalse(allLive.sparseDeletedListBacked());
        assertEquals(0, allLive.mappedLocalDocId(0));
        assertEquals(1, allLive.mappedLocalDocId(1));
        assertEquals(12, allLive.targetLocalDocId(2, 10));

        final ResidentLocalDocIdRemapping partial = ResidentLocalDocIdRemapping.build(new SelectedLiveDocs(5, 1, 3, 4));
        assertEquals(3, partial.liveCount());
        assertTrue(partial.denseMappingBacked());
        assertFalse(partial.sparseDeletedListBacked());
        assertEquals(ResidentLocalDocIdRemapping.DELETED, partial.mappedLocalDocId(0));
        assertEquals(0, partial.mappedLocalDocId(1));
        assertEquals(ResidentLocalDocIdRemapping.DELETED, partial.mappedLocalDocId(2));
        assertEquals(1, partial.mappedLocalDocId(3));
        assertEquals(9, partial.targetLocalDocId(4, 7));

        final ResidentLocalDocIdRemapping allDeleted = ResidentLocalDocIdRemapping.build(new SelectedLiveDocs(3));
        assertTrue(allDeleted.allDeleted());
        assertEquals(ResidentLocalDocIdRemapping.DELETED, allDeleted.mappedLocalDocId(2));
    }

    @Test
    void localDocIdRemappingKeepsSparsePendingDeleteOverlaySparseAtMillionDocumentScale() {
        final ResidentSparsePendingDeleteLiveDocs overlay = ResidentSparsePendingDeleteLiveDocs.create(
                new AllLiveTestDocs(1_000_000),
                new int[] {17, 900_001},
                2,
                ResidentPersistentResourceBounds.defaults());

        final ResidentLocalDocIdRemapping remapping = ResidentLocalDocIdRemapping.build(overlay);

        assertEquals(999_998, remapping.liveCount());
        assertTrue(remapping.sparseDeletedListBacked());
        assertFalse(remapping.denseMappingBacked());
        assertEquals(16, remapping.mappedLocalDocId(16));
        assertEquals(ResidentLocalDocIdRemapping.DELETED, remapping.mappedLocalDocId(17));
        assertEquals(17, remapping.mappedLocalDocId(18));
        assertEquals(899_999, remapping.mappedLocalDocId(900_000));
        assertEquals(ResidentLocalDocIdRemapping.DELETED, remapping.mappedLocalDocId(900_001));
        assertEquals(900_000, remapping.mappedLocalDocId(900_002));
    }

    @Test
    void localDocIdRemappingRejectsInconsistentLiveCounts() {
        assertThrows(IllegalArgumentException.class, () -> ResidentLocalDocIdRemapping.build(
                new InconsistentLiveDocs(3, 3, 0, 2)));
        assertThrows(IllegalArgumentException.class, () -> ResidentLocalDocIdRemapping.build(
                new InconsistentLiveDocs(3, 1, 0, 2)));
    }

    @Test
    void sortedEvidenceBuilderBuildsDeterministicEncodedIndex() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentSortedPostingEvidenceBuilder builder = new ResidentSortedPostingEvidenceBuilder(64, 4);

        builder.startTerm(BODY_FIELD_ID, hash.high("alpha"), hash.low("alpha"));
        builder.appendPosting(0, 2);
        builder.appendPosting(3, 1);
        builder.startTerm(BODY_FIELD_ID, hash.high("beta"), hash.low("beta"));
        builder.appendPosting(2, 5);
        final ResidentEncodedPostingIndex index = builder.build();

        assertEquals(2, index.termCount());
        assertDecoded(index.cursor(bodyKey("alpha")), new int[] {0, 3}, new int[] {2, 1});
        assertDecoded(index.cursor(bodyKey("beta")), new int[] {2}, new int[] {5});
        assertThrows(IllegalArgumentException.class, () -> {
            final ResidentSortedPostingEvidenceBuilder unsorted = new ResidentSortedPostingEvidenceBuilder(64, 2);
            unsorted.startTerm(BODY_FIELD_ID, hash.high("beta"), hash.low("beta"));
            unsorted.appendPosting(0, 1);
            unsorted.startTerm(BODY_FIELD_ID, hash.high("alpha"), hash.low("alpha"));
        });
    }

    @Test
    void oneBarrelCompactionPreservesAllLiveEvidence() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrel(hash, document("doc-0", "", "alpha alpha"), document("doc-1", "", "beta")),
                64);

        final ResidentPostingEvidenceMergeResult result =
                ResidentPostingEvidenceMerger.compact(index, new AllLiveTestDocs(index.maxDoc()));

        assertTrue(result.hasReplacement());
        assertEquals(index.maxDoc(), result.targetMaxDoc());
        assertDecoded(result.replacementIndex().cursor(bodyKey("alpha")), new int[] {0}, new int[] {2});
        assertDecoded(result.replacementIndex().cursor(bodyKey("beta")), new int[] {1}, new int[] {1});
    }

    @Test
    void oneBarrelCompactionPreservesCanonicalEvidenceForSurvivingTerms() {
        final ResidentEncodedPostingIndex index = twoTermEvidenceIndex();

        final ResidentPostingEvidenceMergeResult result =
                ResidentPostingEvidenceMerger.compact(index, new SelectedLiveDocs(2, 0));

        assertTrue(result.hasReplacement());
        assertDecoded(result.replacementIndex().cursor(bodyKey("alpha")), new int[] {0}, new int[] {1});
        assertDecoded(result.replacementIndex().cursor(bodyKey("beta")), new int[0], new int[0]);
        assertCanonicalEvidence(result.replacementIndex().canonicalTermEvidence(), "alpha");
    }

    @Test
    void oneBarrelCompactionOmitsDeletedOnlyCanonicalEvidence() {
        final ResidentEncodedPostingIndex index = twoTermEvidenceIndex();

        final ResidentPostingEvidenceMergeResult result =
                ResidentPostingEvidenceMerger.compact(index, new SelectedLiveDocs(2, 0));

        assertTrue(result.hasReplacement());
        assertEquals(1, result.replacementIndex().canonicalTermEvidence().count());
        assertDecoded(result.replacementIndex().cursor(bodyKey("beta")), new int[0], new int[0]);
    }

    @Test
    void replacementRejectsMissingRequiredCanonicalEvidenceForSurvivingTerm() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentSortedPostingEvidenceBuilder builder = new ResidentSortedPostingEvidenceBuilder(64, 2);
        builder.startTerm(BODY_FIELD_ID, hash.high("alpha"), hash.low("alpha"));
        builder.appendPosting(0, 1);
        builder.startTerm(BODY_FIELD_ID, hash.high("beta"), hash.low("beta"));
        builder.appendPosting(1, 1);
        final ResidentEncodedPostingIndex index = builder.build(canonicalEvidence("alpha"));
        final ResidentCanonicalTermEvidenceRequirement required =
                ResidentCanonicalTermEvidenceRequirement.fromRequiredFieldIds(new int[] {BODY_FIELD_ID});

        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingEvidenceMerger.compact(
                        index,
                        new SelectedLiveDocs(2, 0, 1),
                        index.canonicalTermEvidence(),
                        required));
    }

    @Test
    void replacementRejectsFieldHashCollisionAcrossAnalyzerScopes() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentSortedPostingEvidenceBuilder builder = new ResidentSortedPostingEvidenceBuilder(64, 1);
        builder.startTerm(BODY_FIELD_ID, hash.high("alpha"), hash.low("alpha"));
        builder.appendPosting(0, 1);
        final byte[] bytes = "alphaalpha".getBytes(StandardCharsets.UTF_8);
        final ResidentCanonicalTermEvidence collidingEvidence = new ResidentCanonicalTermEvidence(
                new int[] {BODY_FIELD_ID, BODY_FIELD_ID},
                new AnalyzerId[] {ANALYZER_ID, SECOND_ANALYZER_ID},
                new long[] {hash.high("alpha"), hash.high("alpha")},
                new long[] {hash.low("alpha"), hash.low("alpha")},
                new int[] {0, "alpha".getBytes(StandardCharsets.UTF_8).length},
                new int[] {"alpha".getBytes(StandardCharsets.UTF_8).length, "alpha".getBytes(StandardCharsets.UTF_8).length},
                bytes);
        final ResidentEncodedPostingIndex index = builder.build(collidingEvidence);

        assertThrows(IllegalArgumentException.class,
                () -> ResidentPostingEvidenceMerger.compact(index, new SelectedLiveDocs(1, 0)));
    }

    @Test
    void oneBarrelCompactionDropsDeletedEvidenceAndRemapsSurvivors() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrel(
                        hash,
                        document("doc-0", "", "alpha"),
                        document("doc-1", "", "alpha beta beta"),
                        document("doc-2", "", "gamma")),
                64);

        final ResidentPostingEvidenceMergeResult result =
                ResidentPostingEvidenceMerger.compact(index, new SelectedLiveDocs(3, 0, 2));

        assertTrue(result.hasReplacement());
        assertEquals(2, result.targetMaxDoc());
        assertDecoded(result.replacementIndex().cursor(bodyKey("alpha")), new int[] {0}, new int[] {1});
        assertDecoded(result.replacementIndex().cursor(bodyKey("beta")), new int[0], new int[0]);
        assertDecoded(result.replacementIndex().cursor(bodyKey("gamma")), new int[] {1}, new int[] {1});
    }

    @Test
    void oneBarrelCompactionAllDeletedProducesNoReplacementResult() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrel(hash, document("doc-0", "", "alpha"), document("doc-1", "", "beta")),
                64);

        final ResidentPostingEvidenceMergeResult result =
                ResidentPostingEvidenceMerger.compact(index, new SelectedLiveDocs(2));

        assertFalse(result.hasReplacement());
        assertEquals(0, result.targetMaxDoc());
        assertThrows(IllegalStateException.class, result::replacementIndex);
    }

    @Test
    void boundedMergeCombinesSharedAndDisjointTermsWithDenseTargetIds() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex first = ResidentEncodedPostingIndex.build(
                barrel(
                        hash,
                        document("first-0", "", "alpha alpha"),
                        document("first-1", "", "alpha beta")),
                64);
        final ResidentEncodedPostingIndex second = ResidentEncodedPostingIndex.build(
                barrel(
                        hash,
                        document("second-0", "", "alpha gamma"),
                        document("second-1", "", "beta beta")),
                64);

        final ResidentPostingEvidenceMergeResult result = ResidentPostingEvidenceMerger.merge(
                List.of(
                        new ResidentPostingEvidenceSource(first, new SelectedLiveDocs(2, 0)),
                        new ResidentPostingEvidenceSource(second, new AllLiveTestDocs(2))),
                4,
                64,
                1);

        assertTrue(result.hasReplacement());
        assertEquals(3, result.targetMaxDoc());
        assertDecoded(result.replacementIndex().cursor(bodyKey("alpha")), new int[] {0, 1}, new int[] {2, 1});
        assertDecoded(result.replacementIndex().cursor(bodyKey("beta")), new int[] {2}, new int[] {2});
        assertDecoded(result.replacementIndex().cursor(bodyKey("gamma")), new int[] {1}, new int[] {1});
    }

    @Test
    void mergeFourBarrelsWithSharedDisjointAndDeletedEvidence() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex first = ResidentEncodedPostingIndex.build(
                barrel(
                        hash,
                        document("first-0", "", "alpha alpha beta gamma delta"),
                        document("first-1", "", "alpha alpha beta beta gamma gamma delta delta"),
                        document("first-2", "", "alpha beta beta")),
                64);
        final ResidentEncodedPostingIndex second = ResidentEncodedPostingIndex.build(
                barrel(
                        hash,
                        document("second-0", "", "alpha beta"),
                        document("second-1", "", "alpha alpha beta beta")),
                64);
        final ResidentEncodedPostingIndex third = ResidentEncodedPostingIndex.build(
                barrel(
                        hash,
                        document("third-0", "", "alpha beta gamma delta"),
                        document("third-1", "", "alpha beta beta beta")),
                64);
        final ResidentEncodedPostingIndex fourth = ResidentEncodedPostingIndex.build(
                barrel(
                        hash,
                        document("fourth-0", "", "alpha gamma gamma"),
                        document("fourth-1", "", "alpha alpha gamma")),
                64);

        final ResidentPostingEvidenceMergeResult result = ResidentPostingEvidenceMerger.merge(
                List.of(
                        new ResidentPostingEvidenceSource(first, new SelectedLiveDocs(3, 0, 2)),
                        new ResidentPostingEvidenceSource(second, new AllLiveTestDocs(2)),
                        new ResidentPostingEvidenceSource(third, new SelectedLiveDocs(2, 1)),
                        new ResidentPostingEvidenceSource(fourth, new AllLiveTestDocs(2))),
                4,
                64,
                1);

        assertTrue(result.hasReplacement());
        assertEquals(7, result.targetMaxDoc());
        assertDecoded(result.replacementIndex().cursor(bodyKey("alpha")),
                new int[] {0, 1, 2, 3, 4, 5, 6},
                new int[] {2, 1, 1, 2, 1, 1, 2});
        assertDecoded(result.replacementIndex().cursor(bodyKey("beta")),
                new int[] {0, 1, 2, 3, 4},
                new int[] {1, 2, 1, 2, 3});
        assertDecoded(result.replacementIndex().cursor(bodyKey("gamma")),
                new int[] {0, 5, 6},
                new int[] {1, 2, 1});
        assertDecoded(result.replacementIndex().cursor(bodyKey("delta")), new int[] {0}, new int[] {1});
    }

    @Test
    void mergeWithSmallPageTargetSplitsMergedEvidenceDeterministically() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex first = ResidentEncodedPostingIndex.build(
                barrel(hash, repeatedBodyDocuments("alpha", 12)),
                16);
        final ResidentEncodedPostingIndex second = ResidentEncodedPostingIndex.build(
                barrel(hash, repeatedBodyDocuments("alpha", 12)),
                16);

        final ResidentPostingEvidenceMergeResult result = ResidentPostingEvidenceMerger.merge(
                List.of(
                        new ResidentPostingEvidenceSource(first, new AllLiveTestDocs(12)),
                        new ResidentPostingEvidenceSource(second, new AllLiveTestDocs(12))),
                2,
                16,
                1);

        assertTrue(result.hasReplacement());
        // The small page target intentionally forces multiple slices/pages so the merge output
        // exercises encoded layout boundaries, not only posting-order logic.
        assertTrue(result.replacementIndex().sliceCount() > 1);
        assertTrue(result.replacementIndex().physicalPageCount() > 1);
        assertDecoded(result.replacementIndex().cursor(bodyKey("alpha")), sequential(24), repeatedInt(1, 24));
    }

    @Test
    void boundedMergeRejectsFanInAboveCallerLimit() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex first = ResidentEncodedPostingIndex.build(
                barrel(hash, document("first", "", "alpha")),
                64);
        final ResidentEncodedPostingIndex second = ResidentEncodedPostingIndex.build(
                barrel(hash, document("second", "", "beta")),
                64);

        assertThrows(IllegalArgumentException.class, () -> ResidentPostingEvidenceMerger.merge(
                List.of(
                        new ResidentPostingEvidenceSource(first, new AllLiveTestDocs(1)),
                        new ResidentPostingEvidenceSource(second, new AllLiveTestDocs(1))),
                1,
                64,
                2));
    }

    @Test
    void boundedMergeHandlesEmptyAndTermlessInputs() {
        final ResidentPostingEvidenceMergeResult empty = ResidentPostingEvidenceMerger.merge(List.of(), 2, 64, 1);
        assertFalse(empty.hasReplacement());

        final ResidentEncodedPostingIndex termless = new ResidentSortedPostingEvidenceBuilder(64, 3).build();
        final ResidentPostingEvidenceMergeResult termlessResult = ResidentPostingEvidenceMerger.merge(
                List.of(new ResidentPostingEvidenceSource(termless, new AllLiveTestDocs(3))),
                1,
                64,
                1);

        assertTrue(termlessResult.hasReplacement());
        assertEquals(3, termlessResult.targetMaxDoc());
        assertEquals(0, termlessResult.replacementIndex().termCount());
    }

    @Test
    void boundedMergeValidatesDecodeBatchAndSourceMaxDoc() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                barrel(hash, document("doc", "", "alpha")),
                64);

        assertThrows(IllegalArgumentException.class, () -> ResidentPostingEvidenceMerger.merge(
                List.of(new ResidentPostingEvidenceSource(index, new AllLiveTestDocs(1))),
                1,
                64,
                0));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPostingEvidenceSource(
                index,
                new AllLiveTestDocs(2)));
    }

    private static void assertTerm(
            final ResidentEncodedPostingIndex index,
            final int termIndex,
            final int fieldId,
            final long high,
            final long low) {
        assertEquals(fieldId, index.termFieldId(termIndex));
        assertEquals(high, index.termHashHigh(termIndex));
        assertEquals(low, index.termHashLow(termIndex));
    }

    private static void assertDecoded(
            final PostingCursor cursor,
            final int[] expectedLocalDocIds,
            final int[] expectedFrequencies) {
        final DecodedPostings decoded = decode(cursor);
        assertArrayEquals(expectedLocalDocIds, decoded.localDocIds);
        assertArrayEquals(expectedFrequencies, decoded.frequencies);
    }

    private static void assertExecutionDecoded(
            final ExecutionPostingCursor cursor,
            final int[] expectedLocalDocIds,
            final int[] expectedFrequencies) {
        for (int index = 0; index < expectedLocalDocIds.length; index++) {
            assertEquals(expectedLocalDocIds[index], cursor.next());
            assertEquals(expectedFrequencies[index], cursor.frequency());
        }
        assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, cursor.next());
    }

    private static DecodedPostings decode(final PostingCursor cursor) {
        final int[] localDocIdsBatch = new int[3];
        final int[] frequenciesBatch = new int[3];
        int[] localDocIds = new int[8];
        int[] frequencies = new int[8];
        int count = 0;
        int decoded = cursor.decodeNext(localDocIdsBatch, frequenciesBatch);
        while (decoded > 0) {
            if (count + decoded > localDocIds.length) {
                final int newLength = (count + decoded) << 1;
                localDocIds = Arrays.copyOf(localDocIds, newLength);
                frequencies = Arrays.copyOf(frequencies, newLength);
            }
            System.arraycopy(localDocIdsBatch, 0, localDocIds, count, decoded);
            System.arraycopy(frequenciesBatch, 0, frequencies, count, decoded);
            count += decoded;
            decoded = cursor.decodeNext(localDocIdsBatch, frequenciesBatch);
        }
        return new DecodedPostings(
                Arrays.copyOf(localDocIds, count),
                Arrays.copyOf(frequencies, count));
    }

    private static ResidentEncodedPostingIndex twoTermEvidenceIndex() {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final ResidentSortedPostingEvidenceBuilder builder = new ResidentSortedPostingEvidenceBuilder(64, 2);
        builder.startTerm(BODY_FIELD_ID, hash.high("alpha"), hash.low("alpha"));
        builder.appendPosting(0, 1);
        builder.startTerm(BODY_FIELD_ID, hash.high("beta"), hash.low("beta"));
        builder.appendPosting(1, 1);
        return builder.build(canonicalEvidence("alpha", "beta"));
    }

    private static ResidentCanonicalTermEvidence canonicalEvidence(final String... terms) {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        final int[] fields = new int[terms.length];
        final AnalyzerId[] analyzers = new AnalyzerId[terms.length];
        final long[] highs = new long[terms.length];
        final long[] lows = new long[terms.length];
        final int[] offsets = new int[terms.length];
        final int[] lengths = new int[terms.length];
        int byteCount = 0;
        for (int index = 0; index < terms.length; index++) {
            final byte[] bytes = terms[index].getBytes(StandardCharsets.UTF_8);
            fields[index] = BODY_FIELD_ID;
            analyzers[index] = ANALYZER_ID;
            highs[index] = hash.high(terms[index]);
            lows[index] = hash.low(terms[index]);
            offsets[index] = byteCount;
            lengths[index] = bytes.length;
            byteCount = Math.addExact(byteCount, bytes.length);
        }
        final byte[] arena = new byte[byteCount];
        int offset = 0;
        for (final String term : terms) {
            final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
            System.arraycopy(bytes, 0, arena, offset, bytes.length);
            offset = Math.addExact(offset, bytes.length);
        }
        return new ResidentCanonicalTermEvidence(fields, analyzers, highs, lows, offsets, lengths, arena);
    }

    private static void assertCanonicalEvidence(
            final ResidentCanonicalTermEvidence evidence,
            final String... terms) {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        assertEquals(terms.length, evidence.count());
        for (int index = 0; index < terms.length; index++) {
            final byte[] expected = terms[index].getBytes(StandardCharsets.UTF_8);
            assertEquals(BODY_FIELD_ID, evidence.fieldIdAt(index));
            assertEquals(ANALYZER_ID, evidence.analyzerIdAt(index));
            assertEquals(hash.high(terms[index]), evidence.hashHighAt(index));
            assertEquals(hash.low(terms[index]), evidence.hashLowAt(index));
            assertEquals(0, evidence.compareBytesAt(index, expected, 0, expected.length));
        }
    }

    private static ResidentBarrel barrel(final TermHashFunction hash, final DocumentInput... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(64, 512, 128));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(
                        new FieldProjection(
                                TITLE_FIELD,
                                TITLE_FIELD_ID,
                                ANALYZER_ID,
                                0,
                                AcceptAllTokenAdmissionPolicy.INSTANCE,
                                IdentityVariantProducer.INSTANCE),
                        new FieldProjection(
                                BODY_FIELD,
                                BODY_FIELD_ID,
                                ANALYZER_ID,
                                0,
                                AcceptAllTokenAdmissionPolicy.INSTANCE,
                                IdentityVariantProducer.INSTANCE))),
                hash,
                IngestProfile.defaultProfile());
        for (final DocumentInput document : documents) {
            assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(document)).status());
        }
        return assembler.seal();
    }

    private static SchemaSnapshot scoringSchema(final FieldStatisticsProfile profile) {
        final AnalyzerProfileDescriptor analyzer = new AnalyzerProfileDescriptor(
                "internal-posting-test",
                FormatTokenizerDescriptor.plainText("g9b-scoring-fixture", java.util.Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        return new SchemaSnapshot(
                9L,
                List.of(new FieldDefinition(
                        new FieldId(BODY_FIELD_ID),
                        BODY_FIELD,
                        analyzer.analyzerId(),
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH),
                        profile)),
                List.of(),
                List.of(analyzer));
    }

    private static SchemaSnapshot mixedScoringSchema() {
        final AnalyzerProfileDescriptor analyzer = new AnalyzerProfileDescriptor(
                "internal-posting-test",
                FormatTokenizerDescriptor.plainText("g9b-mixed-scoring-fixture", java.util.Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        return new SchemaSnapshot(
                10L,
                List.of(
                        new FieldDefinition(
                                new FieldId(TITLE_FIELD_ID),
                                TITLE_FIELD,
                                analyzer.analyzerId(),
                                List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH),
                                FieldStatisticsProfile.constantLength(6)),
                        new FieldDefinition(
                                new FieldId(BODY_FIELD_ID),
                                BODY_FIELD,
                                analyzer.analyzerId(),
                                List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH),
                                FieldStatisticsProfile.measuredInt32FieldLength())),
                List.of(),
                List.of(analyzer));
    }

    private static DocumentInput document(final String id, final String title, final String body) {
        return DocumentInput.withDocumentMetadata(id, List.of(
                new DocumentField(TITLE_FIELD, title.getBytes(StandardCharsets.UTF_8)),
                new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static DocumentInput[] repeatedBodyDocuments(final String body, final int count) {
        final DocumentInput[] documents = new DocumentInput[count];
        for (int index = 0; index < count; index++) {
            documents[index] = document("doc-" + index, "", body);
        }
        return documents;
    }

    private static DocumentInput[] termRunDocuments(
            final String firstTerm,
            final int firstCount,
            final String secondTerm,
            final int secondCount) {
        final DocumentInput[] documents = new DocumentInput[firstCount + secondCount];
        for (int index = 0; index < firstCount; index++) {
            documents[index] = document("doc-" + index, "", firstTerm);
        }
        for (int index = 0; index < secondCount; index++) {
            final int documentIndex = firstCount + index;
            documents[documentIndex] = document("doc-" + documentIndex, "", secondTerm);
        }
        return documents;
    }

    private static DocumentInput[] concat(final DocumentInput[] documents, final DocumentInput document) {
        final DocumentInput[] result = Arrays.copyOf(documents, documents.length + 1);
        result[documents.length] = document;
        return result;
    }

    private static String repeatedTerm(final String term, final int count) {
        final StringBuilder builder = new StringBuilder(term.length() * count + count);
        for (int index = 0; index < count; index++) {
            if (index > 0) {
                builder.append(' ');
            }
            builder.append(term);
        }
        return builder.toString();
    }

    private static int[] sequential(final int count) {
        final int[] values = new int[count];
        for (int index = 0; index < count; index++) {
            values[index] = index;
        }
        return values;
    }

    private static int[] sequentialRange(final int start, final int count) {
        final int[] values = new int[count];
        for (int index = 0; index < count; index++) {
            values[index] = start + index;
        }
        return values;
    }

    private static int[] repeatedInt(final int value, final int count) {
        final int[] values = new int[count];
        Arrays.fill(values, value);
        return values;
    }

    private static ResidentPostingSlice singlePostingSlice(
            final int termIndex,
            final int physicalPageIndex,
            final int payloadOffset,
            final int pageOffset) {
        return new ResidentPostingSlice(
                termIndex,
                physicalPageIndex,
                payloadOffset,
                pageOffset,
                2,
                1,
                0,
                0,
                1,
                ResidentDeltaPack7CodecV0.CODEC_KIND,
                0);
    }

    private static ResidentEncodedPostingIndexSnapshot snapshotWithPhysicalPageUsedBytes(
            final ResidentEncodedPostingIndexSnapshot snapshot,
            final int[] physicalPageUsedBytes) {
        return new ResidentEncodedPostingIndexSnapshot(
                snapshot.pageTargetBytes(),
                snapshot.maxDoc(),
                snapshot.fieldIdsCopy(),
                snapshot.termHashHighsCopy(),
                snapshot.termHashLowsCopy(),
                snapshot.firstSliceIndexesCopy(),
                snapshot.termSliceCountsCopy(),
                snapshot.termPostingCountsCopy(),
                snapshot.physicalPageStartsCopy(),
                physicalPageUsedBytes,
                snapshot.sliceTermIndexesCopy(),
                snapshot.slicePhysicalPageIndexesCopy(),
                snapshot.slicePayloadOffsetsCopy(),
                snapshot.slicePageOffsetsCopy(),
                snapshot.slicePayloadLengthsCopy(),
                snapshot.sliceDocPayloadLengthsCopy(),
                snapshot.sliceFirstLocalDocIdsCopy(),
                snapshot.sliceLastLocalDocIdsCopy(),
                snapshot.slicePostingCountsCopy(),
                snapshot.sliceCodecKindsCopy(),
                snapshot.sliceFlagsCopy(),
                snapshot.payloadCopy());
    }

    private static FieldTermKey bodyKey(final String term) {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        return new FieldTermKey(BODY_FIELD_ID, hash.high(term), hash.low(term));
    }

    private record DecodedPostings(int[] localDocIds, int[] frequencies) {
    }

    private static final class EncodedTestBarrelReader implements BarrelReader {

        private final long barrelId;
        private final ResidentEncodedPostingIndex index;
        private final PostingDirectory postingDirectory;
        private final LiveDocsView liveDocs;

        private EncodedTestBarrelReader(
                final long barrelId,
                final ResidentEncodedPostingIndex index,
                final LiveDocsView liveDocs) {
            this.barrelId = barrelId;
            this.index = index;
            this.postingDirectory = index.postingDirectory();
            this.liveDocs = liveDocs;
        }

        @Override
        public long barrelId() {
            return this.barrelId;
        }

        @Override
        public PostingDirectory postingDirectory() {
            return this.postingDirectory;
        }

        @Override
        public LiveDocsView liveDocs() {
            return this.liveDocs;
        }

        @Override
        public LocalLexicon localLexicon() {
            return null;
        }

        @Override
        public PostingCursor lookup(final FieldTermKey fieldTermKey) {
            return this.index.cursor(fieldTermKey);
        }

        @Override
        public boolean hasDocumentKey(final int localDocId) {
            return this.index.identityIndex().hasKey(localDocId);
        }

        @Override
        public DocumentKey documentKey(final int localDocId) {
            return this.index.identityIndex().entry(localDocId).toDocumentKey();
        }

        @Override
        public boolean hasDocumentMetadata(final int localDocId) {
            return this.index.metadataIndex().hasMetadata(localDocId);
        }

        @Override
        public DocumentMetadata documentMetadata(final int localDocId) {
            return this.index.metadataIndex().metadata(localDocId);
        }

        @Override
        public void close() {
            // Heap-only test reader owns no closeable resources.
        }
    }

    private static final class AllLiveTestDocs implements LiveDocsView {

        private final int maxDoc;

        private AllLiveTestDocs(final int maxDoc) {
            this.maxDoc = maxDoc;
        }

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IllegalArgumentException("localDocId is outside the test live-doc range: " + localDocId);
            }
            return true;
        }

        @Override
        public int maxDoc() {
            return this.maxDoc;
        }

        @Override
        public int liveCount() {
            return this.maxDoc;
        }
    }

    private static final class FixedTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            if (!analyzerId.equals(ANALYZER_ID)) {
                throw new IllegalArgumentException("Unexpected analyzer id: " + analyzerId);
            }
            final String term = new String(normalizedTermBytes, offset, length, StandardCharsets.UTF_8);
            return new TermHash(high(term), low(term));
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            final TermHash hash = hash(analyzerId, normalizedTermBytes, offset, length);
            destination[0] = hash.high();
            destination[1] = hash.low();
        }

        long high(final String term) {
            return switch (term) {
                case "neg" -> -1L;
                case "fieldtwo" -> -2L;
                case "lowneg", "highpos" -> 1L;
                case "alpha" -> 10L;
                case "beta" -> 10L;
                case "gamma" -> 11L;
                case "delta" -> 12L;
                default -> throw new IllegalArgumentException("Unexpected test term.");
            };
        }

        long low(final String term) {
            return switch (term) {
                case "lowneg" -> -1L;
                case "neg", "highpos", "fieldtwo" -> 0L;
                case "alpha" -> 10L;
                case "beta" -> 20L;
                case "gamma" -> 30L;
                case "delta" -> 40L;
                default -> throw new IllegalArgumentException("Unexpected test term.");
            };
        }
    }

    private static final class ArrayBackedFullHashLookup implements ResidentFieldTermKeyFullHashLookup {

        private final int[] fieldIds;
        private final long[] termHashHighs;
        private final long[] termHashLows;
        private final int[] postingCounts;
        private final int[] firstSliceIndexes;
        private final int[] sliceCounts;
        private final int[] termIndexes;

        private ArrayBackedFullHashLookup(
                final int[] fieldIds,
                final long[] termHashHighs,
                final long[] termHashLows,
                final int[] postingCounts,
                final int[] firstSliceIndexes,
                final int[] sliceCounts) {
            this(fieldIds, termHashHighs, termHashLows, postingCounts, firstSliceIndexes, sliceCounts, null);
        }

        private ArrayBackedFullHashLookup(
                final int[] fieldIds,
                final long[] termHashHighs,
                final long[] termHashLows,
                final int[] postingCounts,
                final int[] firstSliceIndexes,
                final int[] sliceCounts,
                final int[] termIndexes) {
            this.fieldIds = Arrays.copyOf(fieldIds, fieldIds.length);
            this.termHashHighs = Arrays.copyOf(termHashHighs, termHashHighs.length);
            this.termHashLows = Arrays.copyOf(termHashLows, termHashLows.length);
            this.postingCounts = Arrays.copyOf(postingCounts, postingCounts.length);
            this.firstSliceIndexes = Arrays.copyOf(firstSliceIndexes, firstSliceIndexes.length);
            this.sliceCounts = Arrays.copyOf(sliceCounts, sliceCounts.length);
            if (termIndexes == null) {
                this.termIndexes = new int[fieldIds.length];
                for (int index = 0; index < this.termIndexes.length; index++) {
                    this.termIndexes[index] = index;
                }
            } else {
                this.termIndexes = Arrays.copyOf(termIndexes, termIndexes.length);
            }
        }

        @Override
        public int lookupBucket(final int fieldId, final long termHashHigh, final long termHashLow) {
            for (int bucket = 0; bucket < this.fieldIds.length; bucket++) {
                if (this.fieldIds[bucket] == fieldId
                        && this.termHashHighs[bucket] == termHashHigh
                        && this.termHashLows[bucket] == termHashLow) {
                    return bucket;
                }
            }
            return MISSING_BUCKET;
        }

        @Override
        public int termCount() {
            return this.fieldIds.length;
        }

        @Override
        public int bucketCount() {
            return this.fieldIds.length;
        }

        @Override
        public int fieldIdAtBucket(final int bucket) {
            return this.fieldIds[bucket];
        }

        @Override
        public long termHashHighAtBucket(final int bucket) {
            return this.termHashHighs[bucket];
        }

        @Override
        public long termHashLowAtBucket(final int bucket) {
            return this.termHashLows[bucket];
        }

        @Override
        public int postingCountAtBucket(final int bucket) {
            return this.postingCounts[bucket];
        }

        @Override
        public int firstSliceIndexAtBucket(final int bucket) {
            return this.firstSliceIndexes[bucket];
        }

        @Override
        public int sliceCountAtBucket(final int bucket) {
            return this.sliceCounts[bucket];
        }

        @Override
        public int termIndexAtBucket(final int bucket) {
            return this.termIndexes[bucket];
        }

        @Override
        public int runtimeBytes() {
            return this.fieldIds.length * Integer.BYTES;
        }
    }

    private static final class BucketReturningFullHashLookup implements ResidentFieldTermKeyFullHashLookup {

        private final ResidentFieldTermKeyFullHashLookup delegate;
        private final int bucket;
        private int lookupCalls;

        private BucketReturningFullHashLookup(
                final ResidentFieldTermKeyFullHashLookup delegate,
                final int bucket) {
            this.delegate = delegate;
            this.bucket = bucket;
        }

        @Override
        public int lookupBucket(final int fieldId, final long termHashHigh, final long termHashLow) {
            this.lookupCalls++;
            return this.bucket;
        }

        @Override
        public int termCount() {
            return this.delegate.termCount();
        }

        @Override
        public int bucketCount() {
            return this.delegate.bucketCount();
        }

        @Override
        public int fieldIdAtBucket(final int bucket) {
            return this.delegate.fieldIdAtBucket(bucket);
        }

        @Override
        public long termHashHighAtBucket(final int bucket) {
            return this.delegate.termHashHighAtBucket(bucket);
        }

        @Override
        public long termHashLowAtBucket(final int bucket) {
            return this.delegate.termHashLowAtBucket(bucket);
        }

        @Override
        public int postingCountAtBucket(final int bucket) {
            return this.delegate.postingCountAtBucket(bucket);
        }

        @Override
        public int firstSliceIndexAtBucket(final int bucket) {
            return this.delegate.firstSliceIndexAtBucket(bucket);
        }

        @Override
        public int sliceCountAtBucket(final int bucket) {
            return this.delegate.sliceCountAtBucket(bucket);
        }

        @Override
        public int termIndexAtBucket(final int bucket) {
            return this.delegate.termIndexAtBucket(bucket);
        }

        @Override
        public int runtimeBytes() {
            return this.delegate.runtimeBytes();
        }

        private int lookupCalls() {
            return this.lookupCalls;
        }
    }

    private static final class FailingFullHashLookup implements ResidentFieldTermKeyFullHashLookup {

        private final ResidentFieldTermKeyFullHashLookup delegate;
        private RuntimeException lookupFailure;
        private final RuntimeException fieldAccessorFailure;
        private int lookupCalls;
        private int fieldAccessorCalls;
        private int closeCalls;

        private FailingFullHashLookup(
                final ResidentFieldTermKeyFullHashLookup delegate,
                final RuntimeException lookupFailure,
                final RuntimeException fieldAccessorFailure) {
            this.delegate = delegate;
            this.lookupFailure = lookupFailure;
            this.fieldAccessorFailure = fieldAccessorFailure;
        }

        @Override
        public int lookupBucket(final int fieldId, final long termHashHigh, final long termHashLow) {
            this.lookupCalls++;
            if (this.lookupFailure != null) {
                throw this.lookupFailure;
            }
            return this.delegate.lookupBucket(fieldId, termHashHigh, termHashLow);
        }

        @Override
        public int termCount() {
            return this.delegate.termCount();
        }

        @Override
        public int bucketCount() {
            return this.delegate.bucketCount();
        }

        @Override
        public int fieldIdAtBucket(final int bucket) {
            this.fieldAccessorCalls++;
            if (this.fieldAccessorFailure != null) {
                throw this.fieldAccessorFailure;
            }
            return this.delegate.fieldIdAtBucket(bucket);
        }

        @Override
        public long termHashHighAtBucket(final int bucket) {
            return this.delegate.termHashHighAtBucket(bucket);
        }

        @Override
        public long termHashLowAtBucket(final int bucket) {
            return this.delegate.termHashLowAtBucket(bucket);
        }

        @Override
        public int postingCountAtBucket(final int bucket) {
            return this.delegate.postingCountAtBucket(bucket);
        }

        @Override
        public int firstSliceIndexAtBucket(final int bucket) {
            return this.delegate.firstSliceIndexAtBucket(bucket);
        }

        @Override
        public int sliceCountAtBucket(final int bucket) {
            return this.delegate.sliceCountAtBucket(bucket);
        }

        @Override
        public int termIndexAtBucket(final int bucket) {
            return this.delegate.termIndexAtBucket(bucket);
        }

        @Override
        public int runtimeBytes() {
            return this.delegate.runtimeBytes();
        }

        @Override
        public void close() throws IOException {
            this.closeCalls++;
        }

        private int lookupCalls() {
            return this.lookupCalls;
        }

        private int fieldAccessorCalls() {
            return this.fieldAccessorCalls;
        }

        private int closeCalls() {
            return this.closeCalls;
        }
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

    private static final class SelectedLiveDocs implements LiveDocsView {

        private final boolean[] live;
        private final int liveCount;

        private SelectedLiveDocs(final int maxDoc, final int... liveLocalDocIds) {
            this.live = new boolean[maxDoc];
            int count = 0;
            for (final int localDocId : liveLocalDocIds) {
                if (localDocId < 0 || localDocId >= maxDoc) {
                    throw new IllegalArgumentException("localDocId is outside the selected live-doc range.");
                }
                if (!this.live[localDocId]) {
                    this.live[localDocId] = true;
                    count++;
                }
            }
            this.liveCount = count;
        }

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.live.length) {
                throw new IllegalArgumentException("localDocId is outside the selected live-doc range: " + localDocId);
            }
            return this.live[localDocId];
        }

        @Override
        public int maxDoc() {
            return this.live.length;
        }

        @Override
        public int liveCount() {
            return this.liveCount;
        }
    }

    private static final class InconsistentLiveDocs implements LiveDocsView {

        private final boolean[] live;
        private final int reportedLiveCount;

        private InconsistentLiveDocs(final int maxDoc, final int reportedLiveCount, final int... liveLocalDocIds) {
            this.live = new boolean[maxDoc];
            this.reportedLiveCount = reportedLiveCount;
            for (final int localDocId : liveLocalDocIds) {
                if (localDocId < 0 || localDocId >= maxDoc) {
                    throw new IllegalArgumentException("localDocId is outside the inconsistent live-doc range.");
                }
                this.live[localDocId] = true;
            }
        }

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.live.length) {
                throw new IllegalArgumentException("localDocId is outside the inconsistent live-doc range.");
            }
            return this.live[localDocId];
        }

        @Override
        public int maxDoc() {
            return this.live.length;
        }

        @Override
        public int liveCount() {
            return this.reportedLiveCount;
        }
    }

}
