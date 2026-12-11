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

package org.egothor.kernel.resident.internal.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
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
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5PositionMode;
import org.egothor.kernel.resident.ResidentG5PositionMixedStorageMode;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.ResidentPositionOverflowPolicy;
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.egothor.kernel.resident.internal.posting.ResidentDeltaPack7CodecV0;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentPositionalRecordSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentG5PrimaryPositionReferenceTest {

    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(1L, 2L, 3L, 4L);
    private static final String BODY_FIELD = "body";
    private static final int BODY_FIELD_ID = 1;
    private static final long BARREL_ID = 17L;
    private static final long BARREL_GENERATION = 5L;
    private static final long OWNER_LENGTH = 4096L;
    private static final long OWNER_CHECKSUM = 0x0bad_cafeL;

    @TempDir
    private Path tempDir;
    private int writeSequence;

    @Test
    void perfP31BuildsEvidencePlanOnce() throws IOException {
        final ResidentPersistentResourceBounds bounds = ResidentPersistentResourceBounds.defaults();
        for (int scenario = 0; scenario < 5; scenario++) {
            final int lastFrequency = scenario == 0 ? 1 : 20;
            final DocumentInput[] docs = {document("x", "alpha"), document("y", "alpha ".repeat(lastFrequency))};
            final ResidentEncodedPostingIndex index = scenario == 4 ? index(docs) : positionalIndex(docs);
            final ResidentG5PositionMixedStorageMode mode = scenario == 3
                    ? ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED
                    : ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED;
            final ResidentG5PositionProfile profile = scenario == 1 ? ResidentG5PositionProfile.externalOnly()
                    : ResidentG5PositionProfile.of(EnumSet.of(ResidentG5PositionMode.POSITION_MIXED), mode,
                            10_000, 4, 64, 256, ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);
            final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                    ResidentPersistentBarrelWriter.stageAndReadReference(this.tempDir, BARREL_ID, BARREL_GENERATION,
                            index, ResidentManifestPublicationPolicy.DEFAULT_ROBUST, bounds,
                            ResidentG5DocIdCodecProfile.defaults(), ResidentSkipDirectoryProfile.disabled(),
                            profile, ResidentPersistentPublicationFaultHook.NO_OP);
            try {
                assertEquals(scenario == 0 || scenario == 4, staged.positionsFileReference() == null);
                final ResidentEncodedPostingIndex reopened = ResidentPersistentBarrelReader.readCompact(
                        staged.stagedFile(), staged.fileReference(), bounds).postingIndex();
                if (scenario != 4) {
                    final ResidentPersistentPositionRecordReaderFactory factory = staged.positionsFileReference() == null
                            ? null : new ResidentPersistentPositionRecordReaderFactory(ResidentPersistentPositionsArtifact
                                    .read(staged.stagedPositionsFile(), staged.fileReference(), bounds), bounds);
                    try (org.egothor.kernel.resident.internal.posting.ResidentExecutionPositionAccess access =
                            new org.egothor.kernel.resident.internal.posting.ResidentExecutionPositionAccess(
                                    0, reopened, factory)) {
                        final org.egothor.kernel.query.execution.ExecutionPositionCursor cursor = access.openCursor();
                        for (int doc = 0; doc < 2; doc++) {
                            final int expected = doc == 0 ? 1 : lastFrequency;
                            assertEquals(org.egothor.kernel.query.execution.ExecutionPositionStatus.SUCCESS,
                                    cursor.reset(0, BODY_FIELD_ID, 10, 10, doc, 0, expected));
                            final int[] raw = new int[expected];
                            assertEquals(expected, cursor.fillNext(
                                    new org.egothor.kernel.query.execution.ExecutionPositionWindow(raw)));
                            for (int pos = 0; pos < expected; pos++) {
                                assertEquals(pos, raw[pos]);
                            }
                        }
                    }
                }
            } finally {
                staged.discard();
            }
        }
    }

    @Test
    void perfP07ValidatesMixedPageInOnePass() throws IOException {
        for (final int count : new int[] {8, 32, 128}) {
            final DocumentInput[] docs = new DocumentInput[count];
            final int[][] records = new int[count][];
            for (int i = 0; i < count; i++) {
                final int frequency = i == count - 1 ? 20 : 1;
                docs[i] = document("doc-" + i, "alpha ".repeat(frequency));
                records[i] = new int[frequency];
                java.util.Arrays.setAll(records[i], position -> position);
            }
            final ResidentEncodedPostingIndex index = indexWithPageTarget(8192, docs);
            final ResidentPersistentPositionsArtifact.WriteResult full = writePositions(records);
            final int[] offsets = new int[count];
            java.util.Arrays.setAll(offsets, full.positionReferences()::recordOffsetAt);
            for (final ResidentG5PositionMixedStorageMode mode : ResidentG5PositionMixedStorageMode.values()) {
                final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                        index, new boolean[] {true}, syntheticReferences(offsets, records),
                        ResidentG5DocIdCodecProfile.defaults(), ResidentG5PositionProfile.defaults());
                assertEquals(1, layout.logicalPageCount());
                assertEquals(count, layout.pagePostingCounts[0]);
                assertEquals(ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID, layout.pagePositionModes[0]);
                final ResidentPersistentPositionsArtifact.WriteResult sidecar =
                        mode == ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED
                                ? writePositions(new int[][] {records[count - 1]}) : full;
                layout.patchMixedExternalReferences(sidecar.positionReferences(), mode);
                final ResidentPersistentResourceBounds bounds = ResidentPersistentResourceBounds.defaults();
                layout.validatePositionReferences(sidecar.positionReferences(), mode);
                layout.validatePositionReferences(sidecar.descriptor(), bounds, mode);
                final int last = layout.pagePayloadOffsets[0] + layout.pageValueLaneOffsets[0] + count - 1;
                layout.payload[last] = 19;
                assertThrows(CorruptBarrelException.class, () -> layout.validatePositionReferences(
                        sidecar.descriptor(), bounds, mode));
                layout.payload[last] = 20;
                layout.pageValueLaneLengths[0]--;
                assertThrows(CorruptBarrelException.class, () -> layout.validatePositionReferences(
                        sidecar.positionReferences(), mode));
            }
        }
    }

    @Test
    void reviewF0001SingletonUsesActualMixedLaneBudget() {
        final ResidentPersistentG5PositionReferenceSource references =
                syntheticReferences(new int[] {128}, new int[][] {{0}});
        for (final int budget : new int[] {227, 228, 229}) {
            final ResidentEncodedPostingIndex index = indexWithPageTarget(budget, document("doc", "alpha beta"));
            final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                    index, new boolean[] {false, true}, references,
                    ResidentG5DocIdCodecProfile.defaults(), ResidentG5PositionProfile.defaults());
            assertEquals(2, layout.logicalPageCount());
            assertEquals(0, layout.pageFirstLocalDocIds[1]);
            assertEquals(1, layout.pagePostingCounts[1]);
            final int offset = layout.pagePayloadOffsets[1];
            assertEquals(1, layout.payload[offset + layout.pageValueLaneOffsets[1]]);
            assertEquals(0, layout.payload[offset + layout.pagePositionReferenceLaneOffsets[1] + 2]);
            layout.validatePositionReferences(references);
        }
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                indexWithPageTarget(114, document("doc", "alpha")), new boolean[] {true}, references,
                ResidentG5DocIdCodecProfile.defaults(), ResidentG5PositionProfile.defaults()));
    }

    @Test
    void reviewF0001ReopensBothFieldsAtPhysicalPageBoundary() throws IOException {
        final SchemaSnapshot schema = positionalSchema();
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(64, 512, 128));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(
                        new FieldProjection(BODY_FIELD, 0, ANALYZER_ID, 0,
                                AcceptAllTokenAdmissionPolicy.INSTANCE, IdentityVariantProducer.INSTANCE),
                        new FieldProjection(BODY_FIELD, BODY_FIELD_ID, ANALYZER_ID, 0,
                                AcceptAllTokenAdmissionPolicy.INSTANCE, IdentityVariantProducer.INSTANCE))),
                new FixedTermHashFunction(), IngestProfile.defaultProfile());
        assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(document("doc", "alpha"))).status());
        final ResidentBarrel sealed = assembler.seal();
        for (final int budget : new int[] {227, 228, 229}) {
            final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                    stageBoundaryBarrel(ResidentEncodedPostingIndex.build(sealed, budget, schema));
            try {
                final ResidentEncodedPostingIndex reopened = ResidentPersistentBarrelReader.read(
                        staged.stagedFile(), ResidentPersistentResourceBounds.defaults()).postingIndex();
                final int[] ids = {-1};
                final int[] frequencies = {-1};
                assertEquals(1, reopened.cursor(BODY_FIELD_ID, 10L, 10L).decodeNext(ids, frequencies));
                assertEquals(0, ids[0]);
                assertEquals(1, frequencies[0]);
                final int marker = reopened.externalPositionRecordOffsetsCopy()[1];
                final int[] positions = {-1};
                assertEquals(1, reopened.copyInlinePositionRecordFromMarker(marker, 1, positions));
                assertEquals(0, positions[0]);
            } finally {
                staged.discard();
            }
        }
        assertThrows(IllegalArgumentException.class, () ->
                stageBoundaryBarrel(ResidentEncodedPostingIndex.build(sealed, 114, schema)));
        try (java.util.stream.Stream<Path> files = java.nio.file.Files.list(this.tempDir)) {
            assertEquals(0L, files.count());
        }
    }

    private ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel stageBoundaryBarrel(
            final ResidentEncodedPostingIndex index) throws IOException {
        return ResidentPersistentBarrelWriter.stageAndReadReference(
                this.tempDir, BARREL_ID, BARREL_GENERATION, index,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST, ResidentPersistentResourceBounds.defaults(),
                ResidentG5DocIdCodecProfile.defaults(), ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(), ResidentPersistentPublicationFaultHook.NO_OP);
    }

    @Test
    void reviewF0024IncrementalPlanningPreservesExternalAndMixedPayloads() {
        for (final int count : new int[] {7, 8, 9, 16}) {
            final DocumentInput[] documents = new DocumentInput[count];
            final int[][] records = new int[count][1];
            final int[] offsets = new int[count];
            for (int i = 0; i < count; i++) {
                documents[i] = document("doc-" + i, "alpha");
                records[i][0] = i;
                offsets[i] = 128 + i * 128;
            }
            final ResidentEncodedPostingIndex index = indexWithPageTarget(1024, documents);
            final ResidentPersistentG5PositionReferenceSource references = syntheticReferences(offsets, records);
            for (final ResidentG5PositionProfile profile : List.of(
                    ResidentG5PositionProfile.externalOnly(), ResidentG5PositionProfile.defaults())) {
                final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                        index, new boolean[] {true}, references, ResidentG5DocIdCodecProfile.defaults(), profile);
                assertEquals(1, layout.logicalPageCount());
                assertEquals(0, layout.pageDocLaneLengths[0]);
                assertEquals(count, layout.pageValueLaneLengths[0]);
                final int selectors = profile == ResidentG5PositionProfile.defaults() ? (count + 7) / 8 : 0;
                final byte[] expected = new byte[count + selectors + 2 * count];
                for (int i = 0; i < count; i++) {
                    expected[i] = 1;
                    if (selectors > 0) {
                        expected[count + i / 8] |= (byte) (1 << (i % 8));
                        expected[count + selectors + 2 * i] = 1;
                        expected[count + selectors + 2 * i + 1] = (byte) i;
                    } else {
                        ResidentDeltaPack7CodecV0.writeUnsignedInt(128, expected, count + 2 * i, count + 2 * i + 2);
                    }
                }
                org.junit.jupiter.api.Assertions.assertArrayEquals(expected, layout.payload);
                layout.validatePositionReferences(references);
            }
        }
    }

    @Test
    void positionalPageWritesExternalReferenceLaneAndCursorReadsOffsets() throws IOException {
        final ResidentEncodedPostingIndex index = index(
                document("doc-0", "alpha"),
                document("doc-1", "alpha alpha"));
        final ResidentPersistentPositionsArtifact.WriteResult positions = writePositions(
                new int[][] {new int[] {4}, new int[] {4, 9}});

        final ResidentPersistentG5PrimaryLayout layout = positionalLayout(index, positions.positionReferences());

        assertEquals(1, layout.logicalPageCount());
        assertEquals(ResidentPersistentFormat.G5_POSITION_EXTERNAL_MODE_ID, layout.pagePositionModes[0]);
        assertTrue(layout.pagePositionReferenceLaneLengths[0] > 0);
        assertEquals(0L, layout.logicalPageDirectoryBytes().getLong(96));
        assertEquals(0L, layout.logicalPageDirectoryBytes().getLong(104));
        final int firstEncoded = firstReferenceLaneValue(layout);
        final int secondEncoded = secondReferenceLaneValue(layout);
        assertEquals(positions.positionReferences().recordOffsetAt(0), firstEncoded);
        assertEquals(
                positions.positionReferences().recordOffsetAt(1) - positions.positionReferences().recordOffsetAt(0),
                secondEncoded);
        assertOrdinaryPostingTraversal(index.cursor(BODY_FIELD_ID, 10L, 10L));
        final ResidentPersistentG5PrimaryLayout.PositionReferenceCursor cursor =
                layout.openPositionReferenceCursor(0);
        assertTrue(cursor.next());
        assertEquals(0, cursor.localDocId());
        assertEquals(1, cursor.occurrenceCount());
        assertEquals(positions.positionReferences().recordOffsetAt(0), cursor.positionRecordOffset());
        assertTrue(cursor.next());
        assertEquals(1, cursor.localDocId());
        assertEquals(2, cursor.occurrenceCount());
        assertEquals(positions.positionReferences().recordOffsetAt(1), cursor.positionRecordOffset());
        assertFalse(cursor.next());
        layout.validatePositionReferences(positions.positionReferences());
        layout.validatePositionReferences(positions.descriptor(), ResidentPersistentResourceBounds.defaults());
    }

    @Test
    void singletonPostingWritesOneAbsoluteReferenceOnly() throws IOException {
        final ResidentEncodedPostingIndex index = index(document("doc-0", "alpha alpha"));
        final ResidentPersistentPositionsArtifact.WriteResult positions = writePositions(new int[][] {
                new int[] {127, 128}
        });

        final ResidentPersistentG5PrimaryLayout layout = positionalLayout(index, positions.positionReferences());

        assertEquals(1, layout.pagePostingCounts[0]);
        assertEquals(
                ResidentDeltaPack7CodecV0.encodedLength(positions.positionReferences().recordOffsetAt(0)),
                layout.pagePositionReferenceLaneLengths[0]);
        final ResidentPersistentG5PrimaryLayout.PositionReferenceCursor cursor =
                layout.openPositionReferenceCursor(0);
        assertTrue(cursor.next());
        assertEquals(positions.positionReferences().recordOffsetAt(0), cursor.positionRecordOffset());
        assertFalse(cursor.next());
    }

    @Test
    void splitTermRestartsEachPageReferenceLaneWithAbsoluteOffset() throws IOException {
        final ResidentEncodedPostingIndex index = indexWithPageTarget(
                117,
                document("doc-0", "alpha"),
                document("doc-1", "alpha"),
                document("doc-2", "alpha"));
        final ResidentPersistentPositionsArtifact.WriteResult positions = writePositions(new int[][] {
                new int[] {1},
                new int[] {2},
                new int[] {3}
        });

        final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                index,
                new boolean[] {true},
                positions.positionReferences());

        assertTrue(layout.logicalPageCount() > 1);
        int firstRecordOnPage = 0;
        for (int pageIndex = 0; pageIndex < layout.logicalPageCount(); pageIndex++) {
            assertEquals(
                    positions.positionReferences().recordOffsetAt(firstRecordOnPage),
                    firstReferenceLaneValue(layout, pageIndex));
            firstRecordOnPage += layout.pagePostingCounts[pageIndex];
        }
        layout.validatePositionReferences(positions.positionReferences());
        layout.validatePositionReferences(positions.descriptor(), ResidentPersistentResourceBounds.defaults());
    }

    @Test
    void mixedPositionPageStoresInlineRecordsWithoutExternalReferencesWhenAllRecordsFitInline() throws IOException {
        final ResidentEncodedPostingIndex index = index(
                document("doc-0", "alpha"),
                document("doc-1", "alpha"));
        final int[][] records = new int[][] {new int[] {3}, new int[] {5}};
        final ResidentPersistentG5PositionReferenceSource references = syntheticReferences(
                new int[] {1_000_000, 2_000_000},
                records);

        final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                index,
                new boolean[] {true},
                references,
                org.egothor.kernel.resident.ResidentG5DocIdCodecProfile.deltaOnly(),
                ResidentG5PositionProfile.defaults());
        layout.patchMixedExternalReferences(references);

        assertEquals(ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID, layout.pagePositionModes[0]);
        assertFalse(layout.externalPositionRecordsCopy()[0]);
        assertFalse(layout.externalPositionRecordsCopy()[1]);
        assertEquals(0b0000_0011, selectorByte(layout, 0));
        layout.validatePositionReferences(references);
    }

    @Test
    void mixedPositionPageCombinesInlineRecordsAndFixedExternalReferencesInPostingOrder() throws IOException {
        final ResidentEncodedPostingIndex index = index(
                document("doc-0", "alpha"),
                document("doc-1", "alpha alpha alpha alpha alpha alpha alpha alpha alpha alpha "
                        + "alpha alpha alpha alpha alpha alpha alpha alpha alpha alpha"));
        final int[][] records = new int[][] {
                new int[] {3},
                new int[] {5, 7, 9, 11, 13, 15, 17, 19, 21, 23, 25, 27, 29, 31, 33, 35, 37, 39, 41, 43}
        };
        final ResidentPersistentG5PositionReferenceSource references = syntheticReferences(
                new int[] {100_000_000, 200_000_000},
                records);

        final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                index,
                new boolean[] {true},
                references,
                org.egothor.kernel.resident.ResidentG5DocIdCodecProfile.deltaOnly(),
                ResidentG5PositionProfile.defaults());
        layout.patchMixedExternalReferences(references);

        assertEquals(ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID, layout.pagePositionModes[0]);
        assertFalse(layout.externalPositionRecordsCopy()[0]);
        assertTrue(layout.externalPositionRecordsCopy()[1]);
        assertEquals(0b0000_0001, selectorByte(layout, 0));
        assertEquals(200_000_000, mixedExternalReferenceAfterFirstInline(layout, 0));
        layout.validatePositionReferences(references);
    }

    @Test
    void stagedMixedOnlyInlinePublicationDoesNotRequireExternalPositionsArtifact() throws IOException {
        final ResidentEncodedPostingIndex index = positionalIndex(document("doc-0", "alpha alpha alpha"));
        final ResidentG5PositionProfile profile = ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                10_000,
                16,
                64,
                256,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);

        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                ResidentPersistentBarrelWriter.stageAndReadReference(
                        this.tempDir,
                        BARREL_ID,
                        BARREL_GENERATION,
                        index,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults(),
                        ResidentG5DocIdCodecProfile.deltaOnly(),
                        ResidentSkipDirectoryProfile.disabled(),
                        profile,
                        ResidentPersistentPublicationFaultHook.NO_OP);

        try {
            assertNull(staged.positionsFileReference());
            assertTrue(staged.staticAttributes().hasAttributes());
            assertEquals(
                    ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED,
                    staged.staticAttributes().mixedStorageMode());
        } finally {
            staged.discard();
        }
    }

    @Test
    void optimizedMixedPublicationWritesOnlyExternalSelectedRecordsToPositionsArtifact() throws IOException {
        final ResidentEncodedPostingIndex index = positionalIndex(
                document("doc-0", "alpha"),
                document("doc-1", "alpha alpha alpha alpha alpha alpha alpha alpha alpha alpha "
                        + "alpha alpha alpha alpha alpha alpha alpha alpha alpha alpha"));
        final ResidentG5PositionProfile profile = ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED,
                10_000,
                4,
                64,
                256,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);

        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                ResidentPersistentBarrelWriter.stageAndReadReference(
                        this.tempDir,
                        BARREL_ID,
                        BARREL_GENERATION,
                        index,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults(),
                        ResidentG5DocIdCodecProfile.deltaOnly(),
                        ResidentSkipDirectoryProfile.disabled(),
                        profile,
                        ResidentPersistentPublicationFaultHook.NO_OP);

        try {
            assertNotNull(staged.positionsFileReference());
            final ResidentPersistentPositionsArtifact.Descriptor descriptor =
                    ResidentPersistentPositionsArtifact.read(
                            staged.stagedPositionsFile(),
                            staged.fileReference(),
                            ResidentPersistentResourceBounds.defaults());
            assertEquals(1L, descriptor.recordCount());
            assertEquals(
                    ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED,
                    staged.staticAttributes().mixedStorageMode());
            final ResidentPersistentEncodedBarrel barrel = ResidentPersistentBarrelReader.read(
                    staged.stagedFile(),
                    ResidentPersistentResourceBounds.defaults());
            final int[] offsets = barrel.postingIndex().externalPositionRecordOffsetsCopy();
            assertTrue(offsets[0] < -1);
            assertEquals(descriptor.payloadOffset(), offsets[1]);
            final ResidentPersistentEncodedBarrel compact = ResidentPersistentBarrelReader.readCompact(
                    staged.stagedFile(), staged.fileReference(), ResidentPersistentResourceBounds.defaults());
            assertEquals(barrel.postingIndex().hasExternalPositionReferences(),
                    compact.postingIndex().hasExternalPositionReferences());
            org.junit.jupiter.api.Assertions.assertArrayEquals(
                    offsets, compact.postingIndex().externalPositionRecordOffsetsCopy());
        } finally {
            staged.discard();
        }
    }

    @Test
    void mirroredMixedPublicationRetainsFullPositionsArtifactStream() throws IOException {
        final ResidentEncodedPostingIndex index = positionalIndex(
                document("doc-0", "alpha"),
                document("doc-1", "alpha alpha alpha alpha alpha alpha alpha alpha alpha alpha "
                        + "alpha alpha alpha alpha alpha alpha alpha alpha alpha alpha"));
        final ResidentG5PositionProfile profile = ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED,
                10_000,
                4,
                64,
                256,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);

        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                ResidentPersistentBarrelWriter.stageAndReadReference(
                        this.tempDir,
                        BARREL_ID,
                        BARREL_GENERATION,
                        index,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults(),
                        ResidentG5DocIdCodecProfile.deltaOnly(),
                        ResidentSkipDirectoryProfile.disabled(),
                        profile,
                        ResidentPersistentPublicationFaultHook.NO_OP);

        try {
            assertNotNull(staged.positionsFileReference());
            final ResidentPersistentPositionsArtifact.Descriptor descriptor =
                    ResidentPersistentPositionsArtifact.read(
                            staged.stagedPositionsFile(),
                            staged.fileReference(),
                            ResidentPersistentResourceBounds.defaults());
            assertEquals(2L, descriptor.recordCount());
            assertEquals(
                    ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED,
                    staged.staticAttributes().mixedStorageMode());
        } finally {
            staged.discard();
        }
    }

    @Test
    void truncatingOverflowPersistsLossyBarrelStaticAttributes() throws IOException {
        final ResidentEncodedPostingIndex index = positionalIndex(document("doc-0", "alpha alpha alpha alpha alpha"));
        final ResidentG5PositionProfile profile = ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                10_000,
                2,
                2,
                256,
                ResidentPositionOverflowPolicy.TRUNCATE_WITH_DIAGNOSTIC);

        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                ResidentPersistentBarrelWriter.stageAndReadReference(
                        this.tempDir,
                        BARREL_ID,
                        BARREL_GENERATION,
                        index,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults(),
                        ResidentG5DocIdCodecProfile.deltaOnly(),
                        ResidentSkipDirectoryProfile.disabled(),
                        profile,
                        ResidentPersistentPublicationFaultHook.NO_OP);

        try {
            assertTrue(staged.staticAttributes().lossyPositionalEvidence());
            assertEquals(1L, staged.staticAttributes().positionalTruncatedRecordCount());
            assertEquals(3L, staged.staticAttributes().positionalTruncatedPositionValueCount());
        } finally {
            staged.discard();
        }
    }

    @Test
    void failClosedOverflowRejectsExcessivePositionRecordsBeforePublication() {
        final ResidentEncodedPostingIndex index = positionalIndex(document("doc-0", "alpha alpha alpha"));
        final ResidentG5PositionProfile profile = ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                10_000,
                2,
                2,
                256,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);

        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentBarrelWriter.stageAndReadReference(
                this.tempDir,
                BARREL_ID,
                BARREL_GENERATION,
                index,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                ResidentPersistentResourceBounds.defaults(),
                ResidentG5DocIdCodecProfile.deltaOnly(),
                ResidentSkipDirectoryProfile.disabled(),
                profile,
                ResidentPersistentPublicationFaultHook.NO_OP));
    }

    @Test
    void nonPositionalLayoutRemainsPositionNoneWithoutReferenceLaneOrArtifact() throws IOException {
        final ResidentEncodedPostingIndex index = index(document("doc-0", "alpha beta"));

        final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(index);
        final ResidentPersistentPositionsArtifact.WriteResult positions = ResidentPersistentPositionsArtifact.writeStandalone(
                this.tempDir.resolve("empty-positions"),
                owner(),
                new RecordSource(new int[0][]),
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                ResidentPersistentResourceBounds.defaults());
        final Path barrelFile = ResidentPersistentBarrelWriter.write(
                this.tempDir.resolve("non-positional-barrel"),
                BARREL_ID,
                BARREL_GENERATION,
                index);

        assertFalse(positions.required());
        assertFalse(Files.exists(this.tempDir.resolve("empty-positions").resolve(
                ResidentPersistentFormat.positionsFileName(BARREL_ID, BARREL_GENERATION))));
        assertTrue(Files.exists(barrelFile));
        assertFalse(Files.exists(barrelFile.resolveSibling(
                ResidentPersistentFormat.positionsFileName(BARREL_ID, BARREL_GENERATION))));
        for (int pageIndex = 0; pageIndex < layout.logicalPageCount(); pageIndex++) {
            assertEquals(ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID, layout.pagePositionModes[pageIndex]);
            assertEquals(0, layout.pagePositionReferenceLaneLengths[pageIndex]);
        }
    }

    @Test
    void crossValidationRejectsCountMismatchNonRecordStartAndOutsideReference() throws IOException {
        final ResidentEncodedPostingIndex index = index(
                document("doc-0", "alpha"),
                document("doc-1", "alpha alpha"));
        final ResidentPersistentPositionsArtifact.WriteResult positions = writePositions(
                new int[][] {new int[] {4}, new int[] {4, 9}});

        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                index,
                new boolean[] {true},
                mismatchedCountSource(positions)));

        final ResidentPersistentG5PrimaryLayout nonRecordStart = positionalLayout(index, positions.positionReferences());
        overwriteFirstReference(nonRecordStart, positions.positionReferences().recordOffsetAt(0) + 1);
        assertThrows(CorruptBarrelException.class, () -> nonRecordStart.validatePositionReferences(
                positions.descriptor(),
                ResidentPersistentResourceBounds.defaults()));

        final ResidentPersistentG5PrimaryLayout outside = positionalLayout(index, positions.positionReferences());
        overwriteFirstReference(outside, Math.toIntExact(positions.descriptor().payloadOffset()
                + positions.descriptor().payloadLength() + 1L));
        assertThrows(CorruptBarrelException.class, () -> outside.validatePositionReferences(
                positions.descriptor(),
                ResidentPersistentResourceBounds.defaults()));
    }

    @Test
    void optimizedMixedValidationRejectsMalformedCompactExternalReference() throws IOException {
        final ResidentEncodedPostingIndex index = index(
                document("doc-0", "alpha"),
                document("doc-1", "alpha alpha alpha alpha alpha alpha alpha alpha alpha alpha "
                        + "alpha alpha alpha alpha alpha alpha alpha alpha alpha alpha"));
        final int[][] records = new int[][] {
                new int[] {3},
                new int[] {5, 7, 9, 11, 13, 15, 17, 19, 21, 23, 25, 27, 29, 31, 33, 35, 37, 39, 41, 43}
        };
        final ResidentPersistentG5PositionReferenceSource fullReferences = syntheticReferences(
                new int[] {100_000_000, 200_000_000},
                records);
        final ResidentPersistentPositionsArtifact.WriteResult compactPositions = writePositions(new int[][] {
                records[1]
        });
        final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                index,
                new boolean[] {true},
                fullReferences,
                ResidentG5DocIdCodecProfile.deltaOnly(),
                ResidentG5PositionProfile.defaults());
        layout.patchMixedExternalReferences(
                compactPositions.positionReferences(),
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED);
        layout.validatePositionReferences(
                compactPositions.descriptor(),
                ResidentPersistentResourceBounds.defaults(),
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED);

        overwriteMixedExternalReferenceAfterFirstInline(
                layout,
                0,
                Math.toIntExact(compactPositions.descriptor().payloadOffset()
                        + compactPositions.descriptor().payloadLength() + 1L));

        assertThrows(CorruptBarrelException.class, () -> layout.validatePositionReferences(
                compactPositions.descriptor(),
                ResidentPersistentResourceBounds.defaults(),
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED));
    }

    @Test
    void crossValidationRejectsZeroDeltaOverflowTruncationAndTrailingPayload() throws IOException {
        final ResidentEncodedPostingIndex index = index(
                document("doc-0", "alpha"),
                document("doc-1", "alpha alpha"));
        final ResidentPersistentPositionsArtifact.WriteResult positions = writePositions(
                new int[][] {new int[] {4}, new int[] {4, 9}});

        final ResidentPersistentG5PrimaryLayout zeroDelta = positionalLayout(index, positions.positionReferences());
        overwriteSecondReferenceDelta(zeroDelta, 0);
        assertThrows(CorruptBarrelException.class, () -> zeroDelta.validatePositionReferences(
                positions.descriptor(),
                ResidentPersistentResourceBounds.defaults()));

        final ResidentPersistentG5PrimaryLayout truncated = positionalLayout(index, positions.positionReferences());
        truncated.pagePositionReferenceLaneLengths[0]--;
        assertThrows(CorruptBarrelException.class, () -> truncated.validatePositionReferences(
                positions.descriptor(),
                ResidentPersistentResourceBounds.defaults()));

        final ResidentPersistentG5PrimaryLayout trailing = positionalLayout(index, positions.positionReferences());
        trailing.pagePositionReferenceLaneLengths[0]++;
        assertThrows(CorruptBarrelException.class, () -> trailing.validatePositionReferences(
                positions.descriptor(),
                ResidentPersistentResourceBounds.defaults()));

        final ResidentPersistentG5PrimaryLayout overflow = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                index,
                new boolean[] {true},
                ResidentPersistentG5PositionReferenceSource.fromRecordStarts(
                        new int[] {Integer.MAX_VALUE - 1, Integer.MAX_VALUE},
                        new int[] {1, 2}));
        overwriteSecondReferenceDelta(overflow, 2);
        final ResidentPersistentG5PrimaryLayout.PositionReferenceCursor cursor = overflow.openPositionReferenceCursor(0);
        assertTrue(cursor.next());
        assertThrows(CorruptBarrelException.class, cursor::next);
    }

    private ResidentPersistentG5PrimaryLayout positionalLayout(
            final ResidentEncodedPostingIndex index,
            final ResidentPersistentG5PositionReferenceSource references) {
        return ResidentPersistentG5PrimaryLayout.fromPostingIndex(index, new boolean[] {true}, references);
    }

    private ResidentPersistentG5PositionReferenceSource mismatchedCountSource(
            final ResidentPersistentPositionsArtifact.WriteResult positions) {
        return ResidentPersistentG5PositionReferenceSource.fromRecordStarts(
                new int[] {
                        positions.positionReferences().recordOffsetAt(0),
                        positions.positionReferences().recordOffsetAt(1)
                },
                new int[] {1, 1});
    }

    private ResidentPersistentPositionsArtifact.WriteResult writePositions(final int[][] records) throws IOException {
        final Path directory = this.tempDir.resolve("positions-" + this.writeSequence);
        this.writeSequence++;
        return ResidentPersistentPositionsArtifact.writeStandalone(
                directory,
                owner(),
                new RecordSource(records),
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                ResidentPersistentResourceBounds.defaults());
    }

    private static void overwriteFirstReference(
            final ResidentPersistentG5PrimaryLayout layout,
            final int value) {
        final int offset = layout.pagePayloadOffsets[0] + layout.pagePositionReferenceLaneOffsets[0];
        final int limit = offset + ResidentDeltaPack7CodecV0.encodedLength(value);
        ResidentDeltaPack7CodecV0.writeUnsignedInt(value, layout.payload, offset, limit);
    }

    private static int firstReferenceLaneValue(final ResidentPersistentG5PrimaryLayout layout) {
        return firstReferenceLaneValue(layout, 0);
    }

    private static int firstReferenceLaneValue(final ResidentPersistentG5PrimaryLayout layout, final int pageIndex) {
        final int offset = layout.pagePayloadOffsets[pageIndex] + layout.pagePositionReferenceLaneOffsets[pageIndex];
        final long decoded = ResidentDeltaPack7CodecV0.readUnsignedInt(
                layout.payload,
                offset,
                offset + layout.pagePositionReferenceLaneLengths[pageIndex]);
        return ResidentDeltaPack7CodecV0.decodedValue(decoded);
    }

    private static int secondReferenceLaneValue(final ResidentPersistentG5PrimaryLayout layout) {
        final int offset = layout.pagePayloadOffsets[0] + layout.pagePositionReferenceLaneOffsets[0];
        final int limit = offset + layout.pagePositionReferenceLaneLengths[0];
        final long first = ResidentDeltaPack7CodecV0.readUnsignedInt(layout.payload, offset, limit);
        final long second = ResidentDeltaPack7CodecV0.readUnsignedInt(
                layout.payload,
                ResidentDeltaPack7CodecV0.nextOffset(first),
                limit);
        return ResidentDeltaPack7CodecV0.decodedValue(second);
    }

    private static int selectorByte(final ResidentPersistentG5PrimaryLayout layout, final int pageIndex) {
        return layout.payload[layout.pagePayloadOffsets[pageIndex] + layout.pagePositionReferenceLaneOffsets[pageIndex]]
                & 0xff;
    }

    private static int mixedExternalReferenceAfterFirstInline(
            final ResidentPersistentG5PrimaryLayout layout,
            final int pageIndex) {
        final int cursor = mixedExternalReferenceAfterFirstInlineOffset(layout, pageIndex);
        return (layout.payload[cursor] & 0xff)
                | ((layout.payload[cursor + 1] & 0xff) << 8)
                | ((layout.payload[cursor + 2] & 0xff) << 16)
                | ((layout.payload[cursor + 3] & 0xff) << 24);
    }

    private static void overwriteMixedExternalReferenceAfterFirstInline(
            final ResidentPersistentG5PrimaryLayout layout,
            final int pageIndex,
            final int value) {
        final int cursor = mixedExternalReferenceAfterFirstInlineOffset(layout, pageIndex);
        layout.payload[cursor] = (byte) value;
        layout.payload[cursor + 1] = (byte) (value >>> 8);
        layout.payload[cursor + 2] = (byte) (value >>> 16);
        layout.payload[cursor + 3] = (byte) (value >>> 24);
    }

    private static int mixedExternalReferenceAfterFirstInlineOffset(
            final ResidentPersistentG5PrimaryLayout layout,
            final int pageIndex) {
        final int laneStart = layout.pagePayloadOffsets[pageIndex] + layout.pagePositionReferenceLaneOffsets[pageIndex];
        final int selectorBytes = (layout.pagePostingCounts[pageIndex] + Byte.SIZE - 1) >>> 3;
        int cursor = laneStart + selectorBytes;
        final long count = ResidentDeltaPack7CodecV0.readUnsignedInt(
                layout.payload,
                cursor,
                laneStart + layout.pagePositionReferenceLaneLengths[pageIndex]);
        cursor = ResidentDeltaPack7CodecV0.nextOffset(count);
        final long firstPosition = ResidentDeltaPack7CodecV0.readUnsignedInt(
                layout.payload,
                cursor,
                laneStart + layout.pagePositionReferenceLaneLengths[pageIndex]);
        cursor = ResidentDeltaPack7CodecV0.nextOffset(firstPosition);
        return cursor;
    }

    private static ResidentPersistentG5PositionReferenceSource syntheticReferences(
            final int[] offsets,
            final int[][] records) {
        return ResidentPersistentG5PositionReferenceSource.fromRecordStarts(
                offsets,
                positionCounts(records),
                encodedPositionBytes(records),
                new RecordSource(records));
    }

    private static int[] positionCounts(final int[][] records) {
        final int[] counts = new int[records.length];
        for (int index = 0; index < records.length; index++) {
            counts[index] = records[index].length;
        }
        return counts;
    }

    private static int[] encodedPositionBytes(final int[][] records) {
        final int[] bytes = new int[records.length];
        final RecordSource source = new RecordSource(records);
        for (int index = 0; index < records.length; index++) {
            bytes[index] = ResidentPersistentPositionEvidencePlan.encodedBytesForRetainedRecord(
                    source,
                    index,
                    records[index].length);
        }
        return bytes;
    }

    private static void overwriteSecondReferenceDelta(
            final ResidentPersistentG5PrimaryLayout layout,
            final int value) {
        final int offset = layout.pagePayloadOffsets[0] + layout.pagePositionReferenceLaneOffsets[0];
        final long first = ResidentDeltaPack7CodecV0.readUnsignedInt(
                layout.payload,
                offset,
                offset + layout.pagePositionReferenceLaneLengths[0]);
        final int secondOffset = ResidentDeltaPack7CodecV0.nextOffset(first);
        final int limit = secondOffset + ResidentDeltaPack7CodecV0.encodedLength(value);
        ResidentDeltaPack7CodecV0.writeUnsignedInt(value, layout.payload, secondOffset, limit);
    }

    private static ResidentPersistentBarrelFileReference owner() {
        return new ResidentPersistentBarrelFileReference(
                ResidentPersistentFormat.barrelFileName(BARREL_ID, BARREL_GENERATION),
                BARREL_ID,
                BARREL_GENERATION,
                2,
                OWNER_LENGTH,
                OWNER_CHECKSUM,
                ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID,
                ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID);
    }

    private static void assertOrdinaryPostingTraversal(final PostingCursor cursor) {
        final int[] localDocIds = new int[4];
        final int[] frequencies = new int[4];
        final int count = cursor.decodeNext(localDocIds, frequencies);
        assertEquals(2, count);
        assertEquals(0, localDocIds[0]);
        assertEquals(1, frequencies[0]);
        assertEquals(1, localDocIds[1]);
        assertEquals(2, frequencies[1]);
        assertEquals(0, cursor.decodeNext(localDocIds, frequencies));
    }

    private static ResidentEncodedPostingIndex index(final DocumentInput... documents) {
        return ResidentEncodedPostingIndex.build(barrel(documents), 256);
    }

    static ResidentEncodedPostingIndex positionalIndex(final DocumentInput... documents) {
        return ResidentEncodedPostingIndex.build(barrel(documents), positionalSchema());
    }

    private static ResidentEncodedPostingIndex indexWithPageTarget(
            final int pageTargetBytes,
            final DocumentInput... documents) {
        return ResidentEncodedPostingIndex.build(barrel(documents), pageTargetBytes);
    }

    private static ResidentBarrel barrel(final DocumentInput... documents) {
        return barrel(Math.max(512L, 5L * documents.length), documents);
    }

    static ResidentEncodedPostingIndex positionalIndex(final long occurrenceCapacity, final DocumentInput... documents) {
        return ResidentEncodedPostingIndex.build(barrel(occurrenceCapacity, documents), positionalSchema());
    }

    private static ResidentBarrel barrel(final long occurrenceCapacity, final DocumentInput... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(
                Math.max(64, documents.length), occurrenceCapacity, 128));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        BODY_FIELD,
                        BODY_FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE))),
                new FixedTermHashFunction(),
                IngestProfile.defaultProfile());
        for (final DocumentInput document : documents) {
            assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(document)).status());
        }
        return assembler.seal();
    }

    static DocumentInput document(final String id, final String body) {
        return DocumentInput.withDocumentMetadata(
                id,
                List.of(new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static SchemaSnapshot positionalSchema() {
        final AnalyzerProfileDescriptor analyzer = analyzerDescriptor();
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(BODY_FIELD_ID),
                        BODY_FIELD,
                        analyzer.analyzerId(),
                        List.of(
                                FieldCapability.EXACT_TERM_SEARCH,
                                FieldCapability.FULL_TEXT_SEARCH,
                                FieldCapability.POSITIONAL_SEARCH))),
                List.of(),
                List.of(analyzer));
    }

    private static AnalyzerProfileDescriptor analyzerDescriptor() {
        return new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("1", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static final class RecordSource implements ResidentPositionalRecordSource {

        private final int[][] records;

        private RecordSource(final int[][] records) {
            this.records = records;
        }

        @Override
        public boolean hasPositions() {
            return this.records.length > 0;
        }

        @Override
        public int positionRecordCount() {
            return this.records.length;
        }

        @Override
        public int positionValueCount() {
            int count = 0;
            for (final int[] record : this.records) {
                count += record.length;
            }
            return count;
        }

        @Override
        public int positionCountAt(final int recordIndex) {
            return this.records[recordIndex].length;
        }

        @Override
        public int positionAt(final int recordIndex, final int positionIndex) {
            return this.records[recordIndex][positionIndex];
        }
    }

    private static final class FixedTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            final String term = new String(normalizedTermBytes, offset, length, StandardCharsets.UTF_8);
            return switch (term) {
                case "alpha" -> new TermHash(10L, 10L);
                case "beta" -> new TermHash(10L, 20L);
                case "pad" -> new TermHash(10L, 30L);
                default -> throw new IllegalArgumentException("Unexpected test term: " + term);
            };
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
    }
}
