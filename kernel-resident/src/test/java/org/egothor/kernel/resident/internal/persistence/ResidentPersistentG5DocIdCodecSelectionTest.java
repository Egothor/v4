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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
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
import org.egothor.kernel.resident.ResidentG5DocIdPageCodec;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentG5DocIdCodecSelectionTest {

    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(1L, 2L, 3L, 4L);
    private static final String BODY_FIELD = "body";
    private static final int BODY_FIELD_ID = 1;

    @TempDir
    private java.nio.file.Path tempDir;

    @Test
    void perfP32ReportsFrameCodec() throws Exception {
        final List<DocumentInput> documents = new ArrayList<>();
        final List<Integer> expected = new ArrayList<>();
        for (int id = 0; id < 2304; id++) {
            final boolean hit = id < 64 || (id < 192 ? id % 2 == 0 : id % 64 == 0);
            documents.add(document("doc-" + id, hit ? "alpha" : ""));
            if (hit) {
                expected.add(id);
            }
        }
        final ResidentEncodedPostingIndex source = ResidentEncodedPostingIndex.build(barrel(documents), 144);
        final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                source, ResidentG5DocIdCodecProfile.defaults());
        final ResidentPersistentResourceBounds bounds = ResidentPersistentResourceBounds.unboundedInternal();
        final ResidentPersistentEncodedBarrel eager = ResidentPersistentBarrelWriter.writeAndRead(
                this.tempDir, 17, 1, source, ResidentManifestPublicationPolicy.DEFAULT_ROBUST, bounds);
        final ResidentEncodedPostingIndex compact = ResidentPersistentBarrelReader.readCompact(
                this.tempDir.resolve(eager.fileReference().fileName()), eager.fileReference(), bounds).postingIndex();
        for (final ResidentEncodedPostingIndex index : List.of(eager.postingIndex(), compact)) {
            final org.egothor.kernel.api.posting.PostingListDescriptor descriptor = index.postingDirectory().descriptor(
                    new org.egothor.kernel.api.term.FieldTermKey(BODY_FIELD_ID, 10, 10));
            final java.util.Set<Integer> codecs = new java.util.HashSet<>();
            assertEquals(layout.logicalPageCount(), descriptor.frames().size());
            for (int page = 0; page < layout.logicalPageCount(); page++) {
                final int id = layout.pageDocIdCodecIds[page];
                codecs.add(id);
                final org.egothor.kernel.api.posting.PostingCodecKind kind = switch (id) {
                    case 1 -> org.egothor.kernel.api.posting.PostingCodecKind.SPARSE_DELTA_PACKED;
                    case 2 -> org.egothor.kernel.api.posting.PostingCodecKind.BITSET_WITH_FREQ_STREAM;
                    case 3 -> org.egothor.kernel.api.posting.PostingCodecKind.RUN_LENGTH;
                    default -> throw new AssertionError(id);
                };
                assertEquals(kind, descriptor.frames().get(page).codecKind());
                assertEquals(layout.pageLastLocalDocIds[page], descriptor.frames().get(page).lastLocalDocId());
            }
            assertEquals(java.util.Set.of(1, 2, 3), codecs);
            final java.lang.reflect.Method explanation = index.getClass().getDeclaredMethod("explanation");
            explanation.setAccessible(true);
            final String text = explanation.invoke(index).toString();
            for (final String codec : List.of("DOCID_DELTA_PACK7", "DOCID_BITMAP", "DOCID_CONTIGUOUS_ALL")) {
                org.junit.jupiter.api.Assertions.assertTrue(text.contains(codec), text);
            }
            final org.egothor.kernel.query.execution.ExecutionPostingCursor cursor =
                    index.executionCursor(BODY_FIELD_ID, 10, 10);
            for (final int id : expected) {
                assertEquals(id, cursor.next());
                assertEquals(1, cursor.frequency());
            }
            assertEquals(-1, cursor.next());
        }
    }

    @Test
    void reviewF0009DenseSeekKeepsFrequencyOrdinalAcrossWordGaps() throws IOException {
        for (final ResidentG5DocIdPageCodec codec : List.of(
                ResidentG5DocIdPageCodec.DOCID_CONTIGUOUS_ALL, ResidentG5DocIdPageCodec.DOCID_BITMAP)) {
            final List<DocumentInput> documents = new ArrayList<>();
            for (int doc = 0; doc < 256; doc++) {
                final boolean gap = codec == ResidentG5DocIdPageCodec.DOCID_BITMAP && doc >= 63 && doc < 193;
                documents.add(document("doc-" + doc, gap ? "filler" : "alpha ".repeat(1 + doc % 3)));
            }
            final ResidentEncodedPostingIndex source = ResidentEncodedPostingIndex.build(barrel(documents));
            final Path directory = this.tempDir.resolve(codec.name());
            final ResidentPersistentEncodedBarrel eager = ResidentPersistentBarrelWriter.writeAndRead(
                    directory, 1, 0, source, ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                    ResidentPersistentResourceBounds.unboundedInternal(), ResidentG5DocIdCodecProfile.of(codec));
            final ResidentEncodedPostingIndex compact = ResidentPersistentBarrelReader.readCompact(
                    directory.resolve(eager.fileReference().fileName()), eager.fileReference(),
                    ResidentPersistentResourceBounds.unboundedInternal()).postingIndex();
            final org.egothor.kernel.query.execution.ExecutionPostingCursor cursor =
                    compact.executionCursor(BODY_FIELD_ID, 10L, 10L);
            assertEquals(0, cursor.next());
            final int landing = codec == ResidentG5DocIdPageCodec.DOCID_BITMAP ? 193 : 125;
            assertEquals(landing, cursor.advanceTo(125));
            assertEquals(1 + landing % 3, cursor.frequency());
            assertEquals(255, cursor.advanceTo(255));
            assertEquals(1, cursor.frequency());
            assertEquals(-1, cursor.next());
        }
    }

    @Test
    void contiguousDocIdsSelectContiguousAllWhenEnabled() {
        final ResidentPersistentG5PrimaryLayout layout = layoutForDocsWithTerm(
                ResidentG5DocIdCodecProfile.defaults(),
                localDocIds(0, 1, 2, 3, 4, 5, 6, 7),
                "alpha");

        assertEquals(ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID, layout.pageDocIdCodecIds[0]);
        assertEquals(0, layout.pageDocLaneLengths[0]);
    }

    @Test
    void denseNonContiguousDocIdsSelectBitmapWhenItBeatsDelta() {
        final ResidentPersistentG5PrimaryLayout layout = layoutForDocsWithTerm(
                ResidentG5DocIdCodecProfile.defaults(),
                localDocIds(0, 1, 2, 4, 5, 6, 8, 9, 10, 12, 13, 14, 16, 17, 18, 20, 21, 22),
                "alpha");

        assertEquals(ResidentPersistentFormat.G5_DOCID_BITMAP_CODEC_ID, layout.pageDocIdCodecIds[0]);
        assertEquals(Long.BYTES, layout.pageDocLaneLengths[0]);
    }

    @Test
    void sparseOutlierSelectsDeltaPack7Fallback() {
        final ResidentPersistentG5PrimaryLayout layout = layoutForDocsWithTerm(
                ResidentG5DocIdCodecProfile.defaults(),
                localDocIds(0, 1_000, 2_000),
                "alpha");

        assertEquals(ResidentPersistentFormat.G5_DOCID_DELTA_PACK7_CODEC_ID, layout.pageDocIdCodecIds[0]);
    }

    @Test
    void disabledCodecIsNotSelectedEvenWhenItWouldWin() {
        final ResidentPersistentG5PrimaryLayout deltaLayout = layoutForDocsWithTerm(
                ResidentG5DocIdCodecProfile.deltaOnly(),
                localDocIds(0, 1, 2, 3, 4),
                "alpha");
        final ResidentPersistentG5PrimaryLayout bitmapLayout = layoutForDocsWithTerm(
                ResidentG5DocIdCodecProfile.of(ResidentG5DocIdPageCodec.DOCID_BITMAP),
                localDocIds(0, 1, 2, 4, 5, 6, 8, 9, 10, 12, 13, 14),
                "alpha");

        assertEquals(ResidentPersistentFormat.G5_DOCID_DELTA_PACK7_CODEC_ID, deltaLayout.pageDocIdCodecIds[0]);
        assertEquals(ResidentPersistentFormat.G5_DOCID_BITMAP_CODEC_ID, bitmapLayout.pageDocIdCodecIds[0]);
    }

    @Test
    void writerRoundTripsBitmapAndContiguousEvidenceThroughReader() throws Exception {
        final ResidentEncodedPostingIndex index = indexWithTermOnLocalDocs(
                localDocIds(0, 1, 2, 4, 5, 6, 8, 9, 10, 12, 13, 14),
                "alpha");
        final ResidentPersistentEncodedBarrel read = ResidentPersistentBarrelWriter.writeAndRead(
                this.tempDir.resolve("roundtrip"),
                7L,
                0L,
                index,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                ResidentPersistentResourceBounds.unboundedInternal());

        assertArrayEquals(index.evidenceLocalDocIdsCopy(), read.postingIndex().evidenceLocalDocIdsCopy());
        assertArrayEquals(index.evidenceFrequenciesCopy(), read.postingIndex().evidenceFrequenciesCopy());
    }

    @Test
    void compactReaderTraversesValidatedG5PagesWithoutRetainedPostingArrays() throws Exception {
        final int[] expectedIds = localDocIds(0, 1, 2, 4, 5, 6, 8, 9, 10, 12, 13, 14);
        final ResidentEncodedPostingIndex source = indexWithTermOnLocalDocs(expectedIds, "alpha");
        final java.nio.file.Path directory = this.tempDir.resolve("compact-reader");
        final ResidentPersistentEncodedBarrel written = ResidentPersistentBarrelWriter.writeAndRead(
                directory,
                8L,
                0L,
                source,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                ResidentPersistentResourceBounds.unboundedInternal());
        final ResidentPersistentEncodedBarrel compact = ResidentPersistentBarrelReader.readCompact(
                directory.resolve(written.fileReference().fileName()),
                written.fileReference(),
                ResidentPersistentResourceBounds.unboundedInternal());

        final org.egothor.kernel.query.execution.ExecutionPostingCursor cursor =
                compact.postingIndex().executionCursor(BODY_FIELD_ID, 10L, 10L);
        assertEquals(0, cursor.next());
        assertEquals(8, cursor.advanceTo(7));
        assertEquals(1, cursor.frequency());
        assertEquals(9, cursor.next());
        assertEquals(org.egothor.kernel.query.execution.ExecutionPostingCursor.NO_MORE_DOCS,
                cursor.advanceTo(15));

        final int[] docBatch = new int[expectedIds.length];
        final int[] frequencyBatch = new int[expectedIds.length];
        final org.egothor.kernel.api.posting.PostingCursor batchCursor =
                compact.postingIndex().cursor(BODY_FIELD_ID, 10L, 10L);
        assertEquals(expectedIds.length, batchCursor.decodeNext(docBatch, frequencyBatch));
        assertArrayEquals(expectedIds, docBatch);
        assertEquals(0, batchCursor.decodeNext(docBatch, frequencyBatch));

        final org.egothor.kernel.api.posting.PostingCursor reusable = compact.postingIndex().reusableCursor();
        assertEquals(0, reusable.decodeNext(new int[1], new int[1]));
        org.junit.jupiter.api.Assertions.assertTrue(compact.postingIndex().resetCursor(reusable, BODY_FIELD_ID, 10L, 10L));
        assertEquals(1, reusable.decodeNext(new int[1], new int[1]));
        org.junit.jupiter.api.Assertions.assertFalse(compact.postingIndex().resetCursor(reusable, BODY_FIELD_ID, 99L, 99L));
        assertEquals(0, reusable.decodeNext(new int[1], new int[1]));
    }

    @Test
    void compactReaderMatchesEagerTraversalForEveryG5DocIdCodec() throws Exception {
        final int[][] documentSets = {
                localDocIds(0, 1, 2, 3, 4, 5, 6, 7),
                localDocIds(0, 1, 2, 4, 5, 6, 8, 9, 10, 12, 13, 14),
                localDocIds(0, 100, 200)
        };
        final ResidentG5DocIdCodecProfile[] profiles = {
                ResidentG5DocIdCodecProfile.of(ResidentG5DocIdPageCodec.DOCID_CONTIGUOUS_ALL),
                ResidentG5DocIdCodecProfile.of(ResidentG5DocIdPageCodec.DOCID_BITMAP),
                ResidentG5DocIdCodecProfile.deltaOnly()
        };
        for (int index = 0; index < profiles.length; index++) {
            final int[] expectedIds = documentSets[index];
            final ResidentEncodedPostingIndex source = indexWithTermOnLocalDocs(expectedIds, "alpha");
            final java.nio.file.Path directory = this.tempDir.resolve("codec-" + index);
            final ResidentPersistentEncodedBarrel eager = ResidentPersistentBarrelWriter.writeAndRead(
                    directory, index + 20L, 0L, source,
                    ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                    ResidentPersistentResourceBounds.unboundedInternal(), profiles[index]);
            final ResidentPersistentEncodedBarrel compact = ResidentPersistentBarrelReader.readCompact(
                    directory.resolve(eager.fileReference().fileName()), eager.fileReference(),
                    ResidentPersistentResourceBounds.unboundedInternal());
            assertArrayEquals(eager.postingIndex().evidenceLocalDocIdsCopy(),
                    compact.postingIndex().evidenceLocalDocIdsCopy());
            assertArrayEquals(eager.postingIndex().evidenceFrequenciesCopy(),
                    compact.postingIndex().evidenceFrequenciesCopy());
            final org.egothor.kernel.query.execution.ExecutionPostingCursor cursor =
                    compact.postingIndex().executionCursor(BODY_FIELD_ID, 10L, 10L);
            for (final int expectedId : expectedIds) {
                assertEquals(expectedId, cursor.advanceTo(expectedId));
                assertEquals(1, cursor.frequency());
            }
            assertEquals(org.egothor.kernel.query.execution.ExecutionPostingCursor.NO_MORE_DOCS,
                    cursor.next());
        }
    }

    @Test
    void compactReaderRejectsCorruptG5FileDuringOpen() throws Exception {
        final ResidentEncodedPostingIndex source = indexWithTermOnLocalDocs(localDocIds(0, 2, 4), "alpha");
        final java.nio.file.Path directory = this.tempDir.resolve("corrupt-compact");
        final ResidentPersistentEncodedBarrel eager = ResidentPersistentBarrelWriter.writeAndRead(
                directory, 37L, 0L, source,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                ResidentPersistentResourceBounds.unboundedInternal());
        final java.nio.file.Path barrelFile = directory.resolve(eager.fileReference().fileName());
        final byte[] bytes = Files.readAllBytes(barrelFile);
        bytes[bytes.length - 1] ^= 1;
        Files.write(barrelFile, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.readCompact(
                barrelFile, eager.fileReference(), ResidentPersistentResourceBounds.unboundedInternal()));
    }

    private static int[] localDocIds(final int... values) {
        return values;
    }

    private static ResidentPersistentG5PrimaryLayout layoutForDocsWithTerm(
            final ResidentG5DocIdCodecProfile profile,
            final int[] localDocIds,
            final String term) {
        return ResidentPersistentG5PrimaryLayout.fromPostingIndex(indexWithTermOnLocalDocs(localDocIds, term), profile);
    }

    private static ResidentEncodedPostingIndex indexWithTermOnLocalDocs(
            final int[] localDocIds,
            final String term) {
        final int maxDoc = localDocIds[localDocIds.length - 1] + 1;
        final List<DocumentInput> documents = new ArrayList<>(maxDoc);
        int nextHitIndex = 0;
        for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
            final boolean hit = nextHitIndex < localDocIds.length && localDocIds[nextHitIndex] == localDocId;
            documents.add(document("doc-" + localDocId, hit ? term : "filler"));
            if (hit) {
                nextHitIndex++;
            }
        }
        return ResidentEncodedPostingIndex.build(barrel(documents));
    }

    private static ResidentBarrel barrel(final List<DocumentInput> documents) {
        final ResidentBarrelAssembler assembler =
                new ResidentBarrelAssembler(new ResidentBarrelConfig(documents.size() + 1, 8_192, 128));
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

    private static DocumentInput document(final String id, final String body) {
        return DocumentInput.withDocumentMetadata(
                id,
                List.of(new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static final class FixedTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            final String value = new String(normalizedTermBytes, offset, length, StandardCharsets.UTF_8);
            if ("alpha".equals(value)) {
                return new TermHash(10L, 10L);
            }
            return new TermHash(20L, 20L);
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
