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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.query.SkipUsagePolicy;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldGroup;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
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
import org.egothor.kernel.query.execution.ExecutionPostingCursor;
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5PositionMode;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.ResidentPositionOverflowPolicy;
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.egothor.kernel.resident.internal.posting.ResidentBoundTermEntry;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentPostingSkipDirectory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentSkipDirectoryArtifactTest {

    private static final String BODY_FIELD = "body";
    private static final int BODY_FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);
    private static final AnalyzerProfileDescriptor POSITIONAL_ANALYZER = positionalAnalyzer();
    private static final AnalyzerId POSITIONAL_ANALYZER_ID = POSITIONAL_ANALYZER.analyzerId();
    private static final long BARREL_ID = 11L;
    private static final long BARREL_GENERATION = 11L;

    @TempDir
    private Path tempDir;

    @Test
    void perfP08BoundsNearbyPageSearch() throws IOException {
        for (final int count : new int[] {64, 256, 1024}) {
            final DocumentInput[] docs = new DocumentInput[count * 2];
            java.util.Arrays.setAll(docs, index -> document("doc-" + index, index % 2 == 0 ? "alpha" : ""));
            final ResidentEncodedPostingIndex index = encodedIndex(113, docs);
            final Path directory = this.tempDir.resolve("pages-" + count);
            final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                    ResidentPersistentBarrelWriter.stageAndReadReference(directory, BARREL_ID, BARREL_GENERATION,
                            index, ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                            ResidentPersistentResourceBounds.unboundedInternal(), ResidentG5DocIdCodecProfile.defaults(),
                            ResidentSkipDirectoryProfile.of(4, 2, 2), ResidentPersistentPublicationFaultHook.NO_OP);
            staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
            final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.readCompact(
                    directory.resolve(staged.fileReference().fileName()), staged.fileReference(),
                    ResidentPersistentResourceBounds.unboundedInternal());
            final ResidentPostingSkipDirectory skip = ResidentPersistentSkipDirectoryArtifact.readTrustedSet(
                    directory, staged.skipDirectoryFileReferences(), reopened.fileReference(), 1);
            final ResidentEncodedPostingIndex attached = reopened.postingIndex().withSkipDirectory(skip);
            assertEquals(count, attached.sliceCount());
            for (final SkipUsagePolicy policy : List.of(SkipUsagePolicy.DISABLED, SkipUsagePolicy.ENABLED_AUTO)) {
                for (final int stride : new int[] {1, 2, count - 1}) {
                    final ExecutionPostingCursor cursor = alphaEntry(attached, policy).openCursor();
                    final ExecutionPostingCursor oracle = alphaEntry(attached, policy).openCursor();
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
    }

    @Test
    void reviewF0006DenseLocalStepsAndLongDistanceSeeks() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(128, repeatedBodyDocuments("alpha", 128));
        for (int levels = 0; levels <= 3; levels++) {
            final int[] strides = new int[levels];
            java.util.Arrays.fill(strides, 2);
            final Path directory = this.tempDir.resolve("levels-" + levels);
            final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                    ResidentPersistentBarrelWriter.stageAndReadReference(directory, BARREL_ID, BARREL_GENERATION,
                            index, ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                            ResidentPersistentResourceBounds.unboundedInternal(), ResidentG5DocIdCodecProfile.deltaOnly(),
                            ResidentSkipDirectoryProfile.of(strides), ResidentPersistentPublicationFaultHook.NO_OP);
            staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
            final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.readCompact(
                    directory.resolve(staged.fileReference().fileName()), staged.fileReference(),
                    ResidentPersistentResourceBounds.unboundedInternal());
            final ResidentPostingSkipDirectory skip = ResidentPersistentSkipDirectoryArtifact.readTrustedSet(
                    directory, staged.skipDirectoryFileReferences(), reopened.fileReference(), reopened.postingIndex().termCount());
            final ExecutionPostingCursor cursor = alphaEntry(reopened.postingIndex().withSkipDirectory(skip),
                    SkipUsagePolicy.ENABLED_AUTO).openCursor();
            for (int i = 0; i < 20; i++) {
                assertEquals(i, cursor.advanceTo(i));
                assertEquals(1, cursor.frequency());
            }
            assertEquals(123, cursor.advanceTo(123));
            assertEquals(127, cursor.advanceTo(127));
            assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, cursor.next());
        }
    }

    @Test
    void writesHierarchicalSkipLevelsWithoutInitialAnchor() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(128, repeatedBodyDocuments("alpha", 96));
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                stage(index, ResidentSkipDirectoryProfile.of(4, 2));
        staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(
                this.tempDir.resolve(staged.fileReference().fileName()));

        final ResidentPostingSkipDirectory directory = ResidentPersistentSkipDirectoryArtifact.readStrictSet(
                this.tempDir,
                staged.skipDirectoryFileReferences(),
                reopened.fileReference(),
                reopened.postingIndex().termCount());
        final int termIndex = 0;

        assertEquals(2, directory.levelCount());
        assertEquals(3, directory.level(0).entryCount(termIndex));
        assertEquals(1, directory.level(1).entryCount(termIndex));
        assertEquals(24, directory.level(0).firstLocalDocId(directory.level(0).entryStart(termIndex)));
        assertEquals(56, directory.level(1).firstLocalDocId(directory.level(1).entryStart(termIndex)));
        assertEquals(2, directory.level(1).target(directory.level(1).entryStart(termIndex)));
        assertTrue(staged.skipDirectoryFileReferences()[0].fileName().endsWith(".gdbsk0"));
        assertTrue(staged.skipDirectoryFileReferences()[1].fileName().endsWith(".gdbsk1"));
    }

    @Test
    void omitsSkipArtifactsForListsBelowStride() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(128, repeatedBodyDocuments("alpha", 8));
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                stage(index, ResidentSkipDirectoryProfile.of(4));

        assertEquals(0, staged.skipDirectoryFileReferences().length);
        assertEquals(0, staged.stagedSkipFiles().length);
    }

    @Test
    void skipEnabledDisabledAndSoftDisabledTraversalReturnIdenticalResults() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(128, repeatedBodyDocuments("alpha", 96));
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                stage(index, ResidentSkipDirectoryProfile.of(4, 2));
        staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(
                this.tempDir.resolve(staged.fileReference().fileName()));
        final ResidentPostingSkipDirectory trusted = ResidentPersistentSkipDirectoryArtifact.readTrustedSet(
                this.tempDir,
                staged.skipDirectoryFileReferences(),
                reopened.fileReference(),
                reopened.postingIndex().termCount());
        final ResidentEncodedPostingIndex withSkip = reopened.postingIndex().withSkipDirectory(trusted);

        assertArrayEquals(new int[] {0, 35, 70, 95}, advanceSequence(withSkip, SkipUsagePolicy.ENABLED_AUTO));
        assertArrayEquals(new int[] {0, 35, 70, 95}, advanceSequence(withSkip, SkipUsagePolicy.DISABLED));

        corruptMagic(this.tempDir.resolve(staged.skipDirectoryFileReferences()[0].fileName()));
        final ResidentPostingSkipDirectory softDisabled = ResidentPersistentSkipDirectoryArtifact.readTrustedSet(
                this.tempDir,
                staged.skipDirectoryFileReferences(),
                reopened.fileReference(),
                reopened.postingIndex().termCount());
        final ResidentEncodedPostingIndex withoutTrustedSkip = reopened.postingIndex().withSkipDirectory(softDisabled);

        assertFalse(softDisabled.enabled());
        assertArrayEquals(new int[] {0, 35, 70, 95}, advanceSequence(
                withoutTrustedSkip,
                SkipUsagePolicy.ENABLED_AUTO));
    }

    @Test
    void levelZeroSkipLandingContinuesAcrossLaterLogicalAndPhysicalPages() throws IOException {
        final int documentCount = 512;
        final ResidentEncodedPostingIndex index = encodedIndex(128, repeatedBodyDocuments("alpha", documentCount));
        assertTrue(index.physicalPageCount() > 1);
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                stage(index, ResidentSkipDirectoryProfile.of(2, 2));
        staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(
                this.tempDir.resolve(staged.fileReference().fileName()));
        assertTrue(reopened.postingIndex().physicalPageCount() > 1);
        final ResidentPostingSkipDirectory directory = ResidentPersistentSkipDirectoryArtifact.readStrictSet(
                this.tempDir,
                staged.skipDirectoryFileReferences(),
                reopened.fileReference(),
                reopened.postingIndex().termCount());
        final ResidentEncodedPostingIndex withSkip = reopened.postingIndex().withSkipDirectory(directory);
        final ResidentPostingSkipDirectory.Level levelZero = directory.level(0);
        final int termIndex = 0;
        assertTrue(levelZero.entryCount(termIndex) >= 2);
        final int middleEntry = levelZero.entryStart(termIndex) + 1;
        final int nextEntry = middleEntry + 1;
        final int skippedToFirstLocalDocId = levelZero.firstLocalDocId(middleEntry);
        final int followingSkipFirstLocalDocId = levelZero.firstLocalDocId(nextEntry);
        final int inferredPagePostingCount =
                (followingSkipFirstLocalDocId - skippedToFirstLocalDocId) / levelZero.relativeStride();

        assertEquals(2, directory.levelCount());
        assertTrue(levelZero.entryCount(termIndex) >= 5);
        assertTrue(directory.level(1).entryCount(termIndex) > 0);
        assertTrue(skippedToFirstLocalDocId > 0);
        assertTrue(followingSkipFirstLocalDocId < documentCount);
        assertTrue(inferredPagePostingCount > 2);

        assertAdvanceDrainMatchesBothPolicies(withSkip, skippedToFirstLocalDocId + 1, documentCount);
        assertAdvanceDrainMatchesBothPolicies(
                withSkip,
                skippedToFirstLocalDocId + inferredPagePostingCount - 1,
                documentCount);
        assertAdvanceDrainMatchesBothPolicies(
                withSkip,
                skippedToFirstLocalDocId + inferredPagePostingCount,
                documentCount);
        assertAdvanceDrainMatchesBothPolicies(withSkip, followingSkipFirstLocalDocId + inferredPagePostingCount, documentCount);
    }

    @Test
    void levelZeroSkipLandingIntoBitmapPageContinuesAcrossLaterPages() throws IOException {
        final int documentCount = 512;
        final DocumentInput[] documents = gappedAlphaDocuments(documentCount);
        final ResidentEncodedPostingIndex index = encodedIndex(192, documents);
        final ResidentPersistentG5PrimaryLayout plannedLayout =
                ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                        index,
                        org.egothor.kernel.resident.ResidentG5DocIdCodecProfile.defaults());
        assertTrue(containsDocIdCodec(plannedLayout, ResidentPersistentFormat.G5_DOCID_BITMAP_CODEC_ID));
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                stageAdaptive(index, ResidentSkipDirectoryProfile.of(2, 2));
        staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(
                this.tempDir.resolve(staged.fileReference().fileName()));
        final ResidentPostingSkipDirectory directory = ResidentPersistentSkipDirectoryArtifact.readStrictSet(
                this.tempDir,
                staged.skipDirectoryFileReferences(),
                reopened.fileReference(),
                reopened.postingIndex().termCount());
        final ResidentEncodedPostingIndex withSkip = reopened.postingIndex().withSkipDirectory(directory);
        final ResidentPostingSkipDirectory.Level levelZero = directory.level(0);
        final int termIndex = 0;
        assertTrue(levelZero.entryCount(termIndex) >= 2);
        final int middleEntry = levelZero.entryStart(termIndex) + 1;
        final int skippedToFirstLocalDocId = levelZero.firstLocalDocId(middleEntry);
        final int targetLocalDocId = nextAlphaAtOrAfter(skippedToFirstLocalDocId + 1, documentCount);
        final int[] expected = alphaLocalDocIdsAtOrAfter(targetLocalDocId, documentCount);

        assertEquals(2, directory.levelCount());
        assertTrue(directory.level(1).entryCount(termIndex) > 0);
        assertTrue(targetLocalDocId > skippedToFirstLocalDocId);
        assertArrayEquals(expected, advanceAndDrain(withSkip, SkipUsagePolicy.ENABLED_AUTO, targetLocalDocId));
        assertArrayEquals(expected, advanceAndDrain(withSkip, SkipUsagePolicy.DISABLED, targetLocalDocId));
    }

    @Test
    void levelZeroSkipLandingIntoContiguousPageContinuesAcrossLaterPages() throws IOException {
        final int documentCount = 512;
        final ResidentEncodedPostingIndex index = encodedIndex(128, repeatedBodyDocuments("alpha", documentCount));
        final ResidentPersistentG5PrimaryLayout plannedLayout =
                ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                        index,
                        org.egothor.kernel.resident.ResidentG5DocIdCodecProfile.defaults());
        assertTrue(containsDocIdCodec(plannedLayout, ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID));
        assertTrue(plannedLayout.logicalPageCount() > 4);
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                stageAdaptive(index, ResidentSkipDirectoryProfile.of(2, 2));
        staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(
                this.tempDir.resolve(staged.fileReference().fileName()));
        assertTrue(reopened.postingIndex().physicalPageCount() > 1);
        final ResidentPostingSkipDirectory directory = ResidentPersistentSkipDirectoryArtifact.readStrictSet(
                this.tempDir,
                staged.skipDirectoryFileReferences(),
                reopened.fileReference(),
                reopened.postingIndex().termCount());
        final ResidentEncodedPostingIndex withSkip = reopened.postingIndex().withSkipDirectory(directory);
        final ResidentPostingSkipDirectory.Level levelZero = directory.level(0);
        final int termIndex = 0;
        assertTrue(levelZero.entryCount(termIndex) >= 3);
        final int middleEntry = levelZero.entryStart(termIndex) + 1;
        final int targetPage = levelZero.target(middleEntry);
        final int skippedToFirstLocalDocId = levelZero.firstLocalDocId(middleEntry);
        final int targetLocalDocId = skippedToFirstLocalDocId + 1;

        assertEquals(2, directory.levelCount());
        assertTrue(directory.level(1).entryCount(termIndex) > 0);
        assertTrue(targetPage > 0);
        assertTrue(targetPage < plannedLayout.logicalPageCount() - 1);
        assertTrue(plannedLayout.pagePhysicalPageIndexes[targetPage]
                < plannedLayout.pagePhysicalPageIndexes[plannedLayout.logicalPageCount() - 1]);
        assertEquals(ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID,
                plannedLayout.pageDocIdCodecIds[targetPage]);
        assertEquals(targetLocalDocId, advanceAndDrain(
                withSkip,
                SkipUsagePolicy.ENABLED_AUTO,
                targetLocalDocId)[0]);
        assertAdvanceDrainMatchesBothPolicies(withSkip, targetLocalDocId, documentCount);
    }

    @Test
    void levelZeroSkipLandingIntoPositionMixedBitmapPageContinuesAcrossLaterPages() throws IOException {
        final int documentCount = 512;
        final ResidentG5PositionProfile positionProfile = positionMixedInlineOnlyProfile();
        final DocumentInput[] documents = gappedAlphaDocuments(documentCount);
        final ResidentEncodedPostingIndex index = positionalEncodedIndex(192, documents);
        final ResidentPersistentG5PrimaryLayout plannedLayout = plannedPositionLayout(
                index,
                ResidentG5DocIdCodecProfile.defaults(),
                positionProfile);
        assertTrue(containsDocIdCodec(plannedLayout, ResidentPersistentFormat.G5_DOCID_BITMAP_CODEC_ID));
        assertTrue(containsPositionMode(plannedLayout, ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID));
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                stageAdaptive(index, ResidentSkipDirectoryProfile.of(2, 2), positionProfile);
        staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(
                this.tempDir.resolve(staged.fileReference().fileName()));
        final ResidentPostingSkipDirectory directory = ResidentPersistentSkipDirectoryArtifact.readStrictSet(
                this.tempDir,
                staged.skipDirectoryFileReferences(),
                reopened.fileReference(),
                reopened.postingIndex().termCount());
        final ResidentEncodedPostingIndex withSkip = reopened.postingIndex().withSkipDirectory(directory);
        final ResidentPostingSkipDirectory.Level levelZero = directory.level(0);
        final int termIndex = 0;
        final int middleEntry = levelZero.entryStart(termIndex) + 1;
        final int skippedToFirstLocalDocId = levelZero.firstLocalDocId(middleEntry);
        final int targetLocalDocId = nextAlphaAtOrAfter(skippedToFirstLocalDocId + 1, documentCount);
        final int[] expected = alphaLocalDocIdsAtOrAfter(targetLocalDocId, documentCount);

        assertEquals(2, directory.levelCount());
        assertTrue(directory.level(1).entryCount(termIndex) > 0);
        assertArrayEquals(expected, advanceAndDrain(
                withSkip,
                SkipUsagePolicy.ENABLED_AUTO,
                targetLocalDocId,
                POSITIONAL_ANALYZER_ID));
        assertArrayEquals(expected, advanceAndDrain(
                withSkip,
                SkipUsagePolicy.DISABLED,
                targetLocalDocId,
                POSITIONAL_ANALYZER_ID));
    }

    @Test
    void levelZeroSkipLandingIntoPositionMixedContiguousPageContinuesAcrossLaterPages() throws IOException {
        final int documentCount = 512;
        final ResidentG5PositionProfile positionProfile = positionMixedInlineOnlyProfile();
        final ResidentEncodedPostingIndex index = positionalEncodedIndex(128, repeatedBodyDocuments("alpha", documentCount));
        final ResidentPersistentG5PrimaryLayout plannedLayout = plannedPositionLayout(
                index,
                ResidentG5DocIdCodecProfile.defaults(),
                positionProfile);
        assertTrue(containsDocIdCodec(plannedLayout, ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID));
        assertTrue(containsPositionMode(plannedLayout, ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID));
        assertTrue(plannedLayout.logicalPageCount() > 4);
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                stageAdaptive(index, ResidentSkipDirectoryProfile.of(2, 2), positionProfile);
        staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(
                this.tempDir.resolve(staged.fileReference().fileName()));
        assertTrue(reopened.postingIndex().physicalPageCount() > 1);
        final ResidentPostingSkipDirectory directory = ResidentPersistentSkipDirectoryArtifact.readStrictSet(
                this.tempDir,
                staged.skipDirectoryFileReferences(),
                reopened.fileReference(),
                reopened.postingIndex().termCount());
        final ResidentEncodedPostingIndex withSkip = reopened.postingIndex().withSkipDirectory(directory);
        final ResidentPostingSkipDirectory.Level levelZero = directory.level(0);
        final int termIndex = 0;
        final int middleEntry = levelZero.entryStart(termIndex) + 1;
        final int targetPage = levelZero.target(middleEntry);
        final int targetLocalDocId = levelZero.firstLocalDocId(middleEntry) + 1;

        assertEquals(2, directory.levelCount());
        assertTrue(directory.level(1).entryCount(termIndex) > 0);
        assertTrue(targetPage > 0);
        assertTrue(targetPage < plannedLayout.logicalPageCount() - 1);
        assertEquals(ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID,
                plannedLayout.pageDocIdCodecIds[targetPage]);
        assertEquals(ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID,
                plannedLayout.pagePositionModes[targetPage]);
        assertArrayEquals(
                consecutiveLocalDocIds(targetLocalDocId, documentCount),
                advanceAndDrain(withSkip, SkipUsagePolicy.ENABLED_AUTO, targetLocalDocId, POSITIONAL_ANALYZER_ID));
        assertArrayEquals(
                consecutiveLocalDocIds(targetLocalDocId, documentCount),
                advanceAndDrain(withSkip, SkipUsagePolicy.DISABLED, targetLocalDocId, POSITIONAL_ANALYZER_ID));
    }

    @Test
    void missingHigherLevelSoftDisablesOnlyDependentHigherLevels() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(128, repeatedBodyDocuments("alpha", 96));
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                stage(index, ResidentSkipDirectoryProfile.of(4, 2));
        staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(
                this.tempDir.resolve(staged.fileReference().fileName()));

        Files.delete(this.tempDir.resolve(staged.skipDirectoryFileReferences()[1].fileName()));
        final ResidentPostingSkipDirectory trusted = ResidentPersistentSkipDirectoryArtifact.readTrustedSet(
                this.tempDir,
                staged.skipDirectoryFileReferences(),
                reopened.fileReference(),
                reopened.postingIndex().termCount());

        assertTrue(trusted.enabled());
        assertEquals(1, trusted.levelCount());
        assertArrayEquals(new int[] {0, 35, 70, 95}, advanceSequence(
                reopened.postingIndex().withSkipDirectory(trusted),
                SkipUsagePolicy.ENABLED_AUTO));
    }

    @Test
    void resourceBoundsRejectOversizedSkipDirectoryBeforeAllocation() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(128, repeatedBodyDocuments("alpha", 96));
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                stage(index, ResidentSkipDirectoryProfile.of(4, 2));
        staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(
                this.tempDir.resolve(staged.fileReference().fileName()));
        final long skipFileLength = staged.skipDirectoryFileReferences()[0].fileLength();
        final ResidentPersistentResourceBounds bounds = new ResidentPersistentResourceBounds(
                1,
                128,
                128,
                128,
                1024L * 1024L,
                skipFileLength - 1L,
                1024L * 1024L,
                1024L * 1024L,
                1024L * 1024L,
                1024L * 1024L,
                128);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentSkipDirectoryArtifact.readStrictSet(
                this.tempDir,
                staged.skipDirectoryFileReferences(),
                reopened.fileReference(),
                reopened.postingIndex().termCount(),
                bounds));
    }

    @Test
    void unsupportedManifestSkipFormatSoftDisablesTrustedRead() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(128, repeatedBodyDocuments("alpha", 96));
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                stage(index, ResidentSkipDirectoryProfile.of(4, 2));
        staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(
                this.tempDir.resolve(staged.fileReference().fileName()));
        final ResidentPersistentSkipDirectoryFileReference unsupported =
                unsupportedVersionReference(staged.skipDirectoryFileReferences()[0]);

        final ResidentPersistentSkipDirectoryArtifact.TrustedReadResult trusted =
                ResidentPersistentSkipDirectoryArtifact.readTrustedSet(
                        this.tempDir,
                        new ResidentPersistentSkipDirectoryFileReference[] {unsupported},
                        reopened.fileReference(),
                        reopened.postingIndex().termCount(),
                        ResidentPersistentResourceBounds.unboundedInternal());

        assertFalse(trusted.directory().enabled());
        assertEquals(0, trusted.references().length);
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentSkipDirectoryArtifact.readStrictSet(
                this.tempDir,
                new ResidentPersistentSkipDirectoryFileReference[] {unsupported},
                reopened.fileReference(),
                reopened.postingIndex().termCount(),
                ResidentPersistentResourceBounds.unboundedInternal()));
    }

    private ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel stage(
            final ResidentEncodedPostingIndex index,
            final ResidentSkipDirectoryProfile profile) throws IOException {
        return ResidentPersistentBarrelWriter.stageAndReadReference(
                this.tempDir,
                BARREL_ID,
                BARREL_GENERATION,
                index,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                ResidentPersistentResourceBounds.unboundedInternal(),
                org.egothor.kernel.resident.ResidentG5DocIdCodecProfile.deltaOnly(),
                profile,
                ResidentPersistentPublicationFaultHook.NO_OP);
    }

    private ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel stageAdaptive(
            final ResidentEncodedPostingIndex index,
            final ResidentSkipDirectoryProfile profile) throws IOException {
        return stageAdaptive(index, profile, ResidentG5PositionProfile.defaults());
    }

    private ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel stageAdaptive(
            final ResidentEncodedPostingIndex index,
            final ResidentSkipDirectoryProfile profile,
            final ResidentG5PositionProfile positionProfile) throws IOException {
        return ResidentPersistentBarrelWriter.stageAndReadReference(
                this.tempDir,
                BARREL_ID,
                BARREL_GENERATION,
                index,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                ResidentPersistentResourceBounds.unboundedInternal(),
                ResidentG5DocIdCodecProfile.defaults(),
                profile,
                positionProfile,
                ResidentPersistentPublicationFaultHook.NO_OP);
    }

    private static ResidentPersistentSkipDirectoryFileReference unsupportedVersionReference(
            final ResidentPersistentSkipDirectoryFileReference reference) {
        return new ResidentPersistentSkipDirectoryFileReference(
                reference.fileName(),
                reference.barrelId(),
                reference.barrelGeneration(),
                reference.levelIndex(),
                reference.relativeStride(),
                reference.fileLength(),
                reference.checksumCrc32c(),
                reference.formatId(),
                reference.layoutId(),
                reference.version() + 1,
                reference.ownerBarrelFileLength(),
                reference.ownerBarrelChecksumCrc32c());
    }

    private static int[] advanceSequence(
            final ResidentEncodedPostingIndex index,
            final SkipUsagePolicy skipUsagePolicy) {
        final ExecutionPostingCursor cursor = alphaEntry(index, skipUsagePolicy).openCursor();
        return new int[] {
                cursor.next(),
                cursor.advanceTo(35),
                cursor.advanceTo(70),
                cursor.advanceTo(95)
        };
    }

    private static void assertAdvanceDrainMatchesBothPolicies(
            final ResidentEncodedPostingIndex index,
            final int targetLocalDocId,
            final int documentCount) {
        final int[] expected = consecutiveLocalDocIds(targetLocalDocId, documentCount);

        assertArrayEquals(expected, advanceAndDrain(index, SkipUsagePolicy.ENABLED_AUTO, targetLocalDocId));
        assertArrayEquals(expected, advanceAndDrain(index, SkipUsagePolicy.DISABLED, targetLocalDocId));
    }

    private static int[] advanceAndDrain(
            final ResidentEncodedPostingIndex index,
            final SkipUsagePolicy skipUsagePolicy,
            final int targetLocalDocId) {
        return advanceAndDrain(index, skipUsagePolicy, targetLocalDocId, ANALYZER_ID);
    }

    private static int[] advanceAndDrain(
            final ResidentEncodedPostingIndex index,
            final SkipUsagePolicy skipUsagePolicy,
            final int targetLocalDocId,
            final AnalyzerId analyzerId) {
        final ExecutionPostingCursor cursor = alphaEntry(index, skipUsagePolicy, analyzerId).openCursor();
        final int first = cursor.advanceTo(targetLocalDocId);
        if (first == ExecutionPostingCursor.NO_MORE_DOCS) {
            return new int[0];
        }
        final int[] scratch = new int[1024];
        int count = 0;
        scratch[count] = first;
        count++;
        int current = cursor.next();
        while (current != ExecutionPostingCursor.NO_MORE_DOCS) {
            scratch[count] = current;
            count++;
            current = cursor.next();
        }
        final int[] result = new int[count];
        System.arraycopy(scratch, 0, result, 0, count);
        return result;
    }

    private static int[] consecutiveLocalDocIds(final int firstLocalDocId, final int documentCount) {
        final int[] expected = new int[documentCount - firstLocalDocId];
        for (int index = 0; index < expected.length; index++) {
            expected[index] = firstLocalDocId + index;
        }
        return expected;
    }

    private static ResidentBoundTermEntry alphaEntry(
            final ResidentEncodedPostingIndex index,
            final SkipUsagePolicy skipUsagePolicy) {
        return alphaEntry(index, skipUsagePolicy, ANALYZER_ID);
    }

    private static ResidentBoundTermEntry alphaEntry(
            final ResidentEncodedPostingIndex index,
            final SkipUsagePolicy skipUsagePolicy,
            final AnalyzerId analyzerId) {
        final FieldTermKey key = key("alpha", analyzerId);
        return index.bindTermEntry(BODY_FIELD_ID, key.termHashHigh(), key.termHashLow(), skipUsagePolicy);
    }

    private static ResidentEncodedPostingIndex encodedIndex(
            final int pageTargetBytes,
            final DocumentInput... documents) {
        return ResidentEncodedPostingIndex.build(barrel(documents), pageTargetBytes);
    }

    private static ResidentEncodedPostingIndex positionalEncodedIndex(
            final int pageTargetBytes,
            final DocumentInput... documents) {
        return ResidentEncodedPostingIndex.build(positionalBarrel(documents), pageTargetBytes, positionalSchema());
    }

    private static ResidentBarrel barrel(final DocumentInput... documents) {
        return barrel(projectionPlan(), documents);
    }

    private static ResidentBarrel positionalBarrel(final DocumentInput... documents) {
        return barrel(positionalProjectionPlan(), documents);
    }

    private static ResidentBarrel barrel(
            final StaticFieldProjectionPlan projectionPlan,
            final DocumentInput... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(Math.max(512, documents.length), 1_024, 8));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                projectionPlan,
                new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile());
        for (final DocumentInput document : documents) {
            assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(document)).status());
        }
        return assembler.seal();
    }

    private static StaticFieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                BODY_FIELD,
                BODY_FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static StaticFieldProjectionPlan positionalProjectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                BODY_FIELD,
                BODY_FIELD_ID,
                POSITIONAL_ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static SchemaSnapshot positionalSchema() {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(BODY_FIELD_ID),
                        BODY_FIELD,
                        POSITIONAL_ANALYZER_ID,
                        List.of(
                                FieldCapability.EXACT_TERM_SEARCH,
                                FieldCapability.FULL_TEXT_SEARCH,
                                FieldCapability.POSITIONAL_SEARCH))),
                List.of(new FieldGroup("_text", List.of(new FieldId(BODY_FIELD_ID)))),
                List.of(POSITIONAL_ANALYZER));
    }

    private static AnalyzerProfileDescriptor positionalAnalyzer() {
        return new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("e1c-position-mixed-skip-fixture", java.util.Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static DocumentInput[] repeatedBodyDocuments(final String body, final int count) {
        final DocumentInput[] documents = new DocumentInput[count];
        for (int index = 0; index < count; index++) {
            documents[index] = document("doc-" + index, body);
        }
        return documents;
    }

    private static DocumentInput[] gappedAlphaDocuments(final int count) {
        final DocumentInput[] documents = new DocumentInput[count];
        for (int index = 0; index < count; index++) {
            documents[index] = document("doc-" + index, isAlphaLocalDocId(index) ? "alpha" : "");
        }
        return documents;
    }

    private static boolean isAlphaLocalDocId(final int localDocId) {
        return localDocId % 4 != 3;
    }

    private static boolean containsDocIdCodec(
            final ResidentPersistentG5PrimaryLayout layout,
            final int codecId) {
        for (final int pageCodecId : layout.pageDocIdCodecIds) {
            if (pageCodecId == codecId) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsPositionMode(
            final ResidentPersistentG5PrimaryLayout layout,
            final int positionMode) {
        for (final int pagePositionMode : layout.pagePositionModes) {
            if (pagePositionMode == positionMode) {
                return true;
            }
        }
        return false;
    }

    private static ResidentPersistentG5PrimaryLayout plannedPositionLayout(
            final ResidentEncodedPostingIndex index,
            final ResidentG5DocIdCodecProfile docIdProfile,
            final ResidentG5PositionProfile positionProfile) {
        final ResidentPersistentPositionEvidencePlan positionPlan =
                ResidentPersistentPositionEvidencePlan.from(index.positionalRecordSource(), positionProfile);
        final ResidentPersistentG5PositionReferenceSource positionReferences =
                ResidentPersistentPositionsArtifact.positionReferences(
                        positionPlan,
                        ResidentPersistentResourceBounds.unboundedInternal());
        final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                index,
                index.positionalTermSelectionCopy(),
                positionReferences,
                docIdProfile,
                positionProfile);
        layout.patchMixedExternalReferences(positionReferences);
        return layout;
    }

    private static ResidentG5PositionProfile positionMixedInlineOnlyProfile() {
        return ResidentG5PositionProfile.of(
                EnumSet.of(ResidentG5PositionMode.POSITION_MIXED),
                10_000,
                16,
                64,
                512,
                ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);
    }

    private static int nextAlphaAtOrAfter(final int localDocId, final int documentCount) {
        int current = localDocId;
        while (current < documentCount && !isAlphaLocalDocId(current)) {
            current++;
        }
        return current;
    }

    private static int[] alphaLocalDocIdsAtOrAfter(final int firstLocalDocId, final int documentCount) {
        int count = 0;
        for (int localDocId = firstLocalDocId; localDocId < documentCount; localDocId++) {
            if (isAlphaLocalDocId(localDocId)) {
                count++;
            }
        }
        final int[] expected = new int[count];
        int index = 0;
        for (int localDocId = firstLocalDocId; localDocId < documentCount; localDocId++) {
            if (isAlphaLocalDocId(localDocId)) {
                expected[index] = localDocId;
                index++;
            }
        }
        return expected;
    }

    private static DocumentInput document(final String externalId, final String body) {
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private static FieldTermKey key(final String term, final AnalyzerId analyzerId) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash termHash = new Fnv1aTermHashFunction().hash(analyzerId, bytes, 0, bytes.length);
        return FieldTermKey.of(BODY_FIELD_ID, termHash);
    }

    private static void corruptMagic(final Path path) throws IOException {
        final byte[] bytes = Files.readAllBytes(path);
        final ByteBuffer buffer = ByteBuffer.wrap(bytes);
        buffer.putInt(0, 0x1234_5678);
        Files.write(path, bytes);
    }
}
