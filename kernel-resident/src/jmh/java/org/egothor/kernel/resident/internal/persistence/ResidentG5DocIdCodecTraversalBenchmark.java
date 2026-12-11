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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.query.SkipUsagePolicy;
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
import org.egothor.kernel.resident.ResidentG5DocIdPageCodec;
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.egothor.kernel.resident.internal.posting.ResidentBoundTermEntry;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentPostingSkipDirectory;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * JMH source coverage for Epsilon E1b G5 doc-id codec traversal.
 *
 * <p>The benchmark opens real reopened persistent G5 posting cursors and exercises sequential
 * traversal, page-local {@code advanceTo}, mixed codec term lists, and skip-enabled mixed traversal.
 * It is source coverage only and does not claim production benchmark evidence.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentG5DocIdCodecTraversalBenchmark {

    /**
     * Measures sequential traversal over bitmap doc-id pages.
     *
     * @param state deterministic codec traversal fixture
     * @return checksum over decoded local document ids
     */
    @Benchmark
    public long nextBitmap(final CodecTraversalState state) {
        return state.drain(state.bitmapIndex, state.bitmapTerm, SkipUsagePolicy.DISABLED);
    }

    /**
     * Measures sequential traversal over contiguous doc-id pages.
     *
     * @param state deterministic codec traversal fixture
     * @return checksum over decoded local document ids
     */
    @Benchmark
    public long nextContiguous(final CodecTraversalState state) {
        return state.drain(state.contiguousIndex, state.contiguousTerm, SkipUsagePolicy.DISABLED);
    }

    /**
     * Measures repeated {@code advanceTo} calls inside bitmap doc-id pages.
     *
     * @param state deterministic codec traversal fixture
     * @return checksum over advanced local document ids
     */
    @Benchmark
    public long advanceInsideBitmap(final CodecTraversalState state) {
        return state.advanceSchedule(state.bitmapIndex, state.bitmapTerm, SkipUsagePolicy.DISABLED, state.bitmapTargets);
    }

    /**
     * Measures repeated {@code advanceTo} calls inside contiguous doc-id pages.
     *
     * @param state deterministic codec traversal fixture
     * @return checksum over advanced local document ids
     */
    @Benchmark
    public long advanceInsideContiguous(final CodecTraversalState state) {
        return state.advanceSchedule(
                state.contiguousIndex,
                state.contiguousTerm,
                SkipUsagePolicy.DISABLED,
                state.contiguousTargets);
    }

    /**
     * Measures sequential traversal over one term list containing mixed E1b doc-id codecs.
     *
     * @param state deterministic codec traversal fixture
     * @return checksum over decoded local document ids
     */
    @Benchmark
    public long nextMixedCodecTermList(final CodecTraversalState state) {
        return state.drain(state.mixedIndex, state.mixedTerm, SkipUsagePolicy.DISABLED);
    }

    /**
     * Measures skip-enabled {@code advanceTo} over one term list containing mixed E1b doc-id
     * codecs.
     *
     * @param state deterministic codec traversal fixture
     * @return checksum over advanced local document ids
     */
    @Benchmark
    public long advanceMixedCodecTermListWithSkip(final CodecTraversalState state) {
        return state.advanceSchedule(
                state.mixedSkipIndex,
                state.mixedTermWithSkip,
                SkipUsagePolicy.ENABLED_AUTO,
                state.mixedTargets);
    }

    /**
     * Benchmark state for reopened persistent G5 codec traversal.
     */
    @State(Scope.Thread)
    public static class CodecTraversalState {

        private static final String BODY_FIELD = "body";
        private static final int BODY_FIELD_ID = 2;
        private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);
        private static final int PAGE_TARGET_BYTES = 128;
        private static final int DOCUMENT_COUNT = 512;

        private Path directory;
        private ResidentEncodedPostingIndex bitmapIndex;
        private ResidentEncodedPostingIndex contiguousIndex;
        private ResidentEncodedPostingIndex mixedIndex;
        private ResidentEncodedPostingIndex mixedSkipIndex;
        private FieldTermKey bitmapTerm;
        private FieldTermKey contiguousTerm;
        private FieldTermKey mixedTerm;
        private FieldTermKey mixedTermWithSkip;
        private int[] bitmapTargets;
        private int[] contiguousTargets;
        private int[] mixedTargets;

        /**
         * Builds reopened persistent fixtures for E1b codec traversal.
         *
         * @throws IOException if a temporary persistent fixture cannot be created or reopened
         */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.directory = Files.createTempDirectory("gdbs-g5-docid-codec-jmh-");
            this.bitmapIndex = writeAndRead(
                    this.directory.resolve("bitmap"),
                    1L,
                    bitmapDocuments(DOCUMENT_COUNT),
                    ResidentG5DocIdCodecProfile.of(ResidentG5DocIdPageCodec.DOCID_BITMAP));
            this.contiguousIndex = writeAndRead(
                    this.directory.resolve("contiguous"),
                    2L,
                    repeatedDocuments(DOCUMENT_COUNT),
                    ResidentG5DocIdCodecProfile.of(ResidentG5DocIdPageCodec.DOCID_CONTIGUOUS_ALL));
            this.mixedIndex = writeAndRead(
                    this.directory.resolve("mixed"),
                    3L,
                    mixedDocuments(DOCUMENT_COUNT),
                    ResidentG5DocIdCodecProfile.defaults());
            this.mixedSkipIndex = writeAndReadWithSkip(
                    this.directory.resolve("mixed-skip"),
                    4L,
                    mixedDocuments(DOCUMENT_COUNT));
            this.bitmapTerm = key("alpha");
            this.contiguousTerm = key("alpha");
            this.mixedTerm = key("alpha");
            this.mixedTermWithSkip = key("alpha");
            this.bitmapTargets = new int[] {17, 42, 85, 170, 341};
            this.contiguousTargets = new int[] {17, 42, 85, 170, 341};
            this.mixedTargets = new int[] {64, 192, 288, 384, 496};
        }

        /**
         * Removes the trial-local persistent benchmark fixtures.
         *
         * @throws IOException if fixture cleanup fails
         */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            if (this.directory == null || !Files.exists(this.directory)) {
                return;
            }
            Files.walkFileTree(this.directory, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(final Path file, final BasicFileAttributes attrs) throws IOException {
                    Files.deleteIfExists(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(final Path dir, final IOException exception)
                        throws IOException {
                    if (exception != null) {
                        throw exception;
                    }
                    Files.deleteIfExists(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        }

        long drain(
                final ResidentEncodedPostingIndex index,
                final FieldTermKey key,
                final SkipUsagePolicy skipUsagePolicy) {
            final ExecutionPostingCursor cursor = openCursor(index, key, skipUsagePolicy);
            long checksum = 0L;
            int localDocId = cursor.next();
            while (localDocId != ExecutionPostingCursor.NO_MORE_DOCS) {
                checksum = (checksum * 31L) + localDocId;
                localDocId = cursor.next();
            }
            return checksum;
        }

        long advanceSchedule(
                final ResidentEncodedPostingIndex index,
                final FieldTermKey key,
                final SkipUsagePolicy skipUsagePolicy,
                final int[] targets) {
            final ExecutionPostingCursor cursor = openCursor(index, key, skipUsagePolicy);
            long checksum = 0L;
            for (final int target : targets) {
                checksum = (checksum * 31L) + cursor.advanceTo(target);
            }
            return checksum;
        }

        private static ExecutionPostingCursor openCursor(
                final ResidentEncodedPostingIndex index,
                final FieldTermKey key,
                final SkipUsagePolicy skipUsagePolicy) {
            final ResidentBoundTermEntry entry = index.bindTermEntry(
                    BODY_FIELD_ID,
                    key.termHashHigh(),
                    key.termHashLow(),
                    skipUsagePolicy);
            return entry.openCursor();
        }

        private static ResidentEncodedPostingIndex writeAndRead(
                final Path directory,
                final long barrelId,
                final DocumentInput[] documents,
                final ResidentG5DocIdCodecProfile profile) throws IOException {
            final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                    barrel(documents),
                    PAGE_TARGET_BYTES);
            final ResidentPersistentEncodedBarrel barrel = ResidentPersistentBarrelWriter.writeAndRead(
                    directory,
                    barrelId,
                    0L,
                    index,
                    ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                    ResidentPersistentResourceBounds.unboundedInternal(),
                    profile);
            return barrel.postingIndex();
        }

        private static ResidentEncodedPostingIndex writeAndReadWithSkip(
                final Path directory,
                final long barrelId,
                final DocumentInput[] documents) throws IOException {
            final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                    barrel(documents),
                    PAGE_TARGET_BYTES);
            final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                    ResidentPersistentBarrelWriter.stageAndReadReference(
                            directory,
                            barrelId,
                            0L,
                            index,
                            ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                            ResidentPersistentResourceBounds.unboundedInternal(),
                            ResidentG5DocIdCodecProfile.defaults(),
                            ResidentSkipDirectoryProfile.of(2, 2),
                            ResidentPersistentPublicationFaultHook.NO_OP);
            staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
            final ResidentPersistentEncodedBarrel reopened =
                    ResidentPersistentBarrelReader.read(directory.resolve(staged.fileReference().fileName()));
            final ResidentPostingSkipDirectory skipDirectory = ResidentPersistentSkipDirectoryArtifact.readStrictSet(
                    directory,
                    staged.skipDirectoryFileReferences(),
                    reopened.fileReference(),
                    reopened.postingIndex().termCount());
            return reopened.postingIndex().withSkipDirectory(skipDirectory);
        }

        private static ResidentBarrel barrel(final DocumentInput[] documents) {
            final ResidentBarrelAssembler assembler =
                    new ResidentBarrelAssembler(new ResidentBarrelConfig(DOCUMENT_COUNT, DOCUMENT_COUNT, 1));
            final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                    projectionPlan(),
                    new Fnv1aTermHashFunction(),
                    IngestProfile.defaultProfile());
            for (final DocumentInput document : documents) {
                if (assembler.tryAdd(compiler.compile(document)).status() != BarrelAddStatus.ADDED) {
                    throw new IllegalStateException("Benchmark fixture document was rejected.");
                }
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

        private static DocumentInput[] repeatedDocuments(final int count) {
            final DocumentInput[] documents = new DocumentInput[count];
            for (int index = 0; index < count; index++) {
                documents[index] = document(index, "alpha");
            }
            return documents;
        }

        private static DocumentInput[] bitmapDocuments(final int count) {
            final DocumentInput[] documents = new DocumentInput[count];
            for (int index = 0; index < count; index++) {
                documents[index] = document(index, index % 4 == 3 ? "" : "alpha");
            }
            return documents;
        }

        private static DocumentInput[] mixedDocuments(final int count) {
            final DocumentInput[] documents = new DocumentInput[count];
            for (int index = 0; index < count; index++) {
                final boolean contiguousSegment = index < 192;
                final boolean bitmapSegment = index >= 192 && index < 384 && index % 4 != 3;
                final boolean sparseSegment = index >= 384 && index % 16 == 0;
                documents[index] = document(index, contiguousSegment || bitmapSegment || sparseSegment ? "alpha" : "");
            }
            return documents;
        }

        private static DocumentInput document(final int index, final String body) {
            return DocumentInput.withDocumentMetadata(
                    "doc-" + index,
                    List.of(new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                    DocumentMetadata.utf8("doc-" + index));
        }

        private static FieldTermKey key(final String term) {
            final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
            final TermHash hash = new Fnv1aTermHashFunction().hash(ANALYZER_ID, bytes, 0, bytes.length);
            return FieldTermKey.of(BODY_FIELD_ID, hash);
        }
    }
}
