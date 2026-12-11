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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.FileVisitResult;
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
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentPostingSkipDirectory;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Source coverage benchmark for Epsilon E1a skip-assisted {@code advanceTo} traversal.
 *
 * <p>This benchmark exercises persistent G5-backed posting cursors with the same optional
 * manifest-referenced skip metadata used by reopened barrels. It is benchmark source coverage only;
 * it does not provide production qualification evidence.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPersistentSkipDirectoryAdvanceBenchmark {

    /**
     * Measures long-distance {@code advanceTo} with skip traversal disabled by query option.
     *
     * @param state deterministic persistent skip fixture
     * @return checksum over advanced local document ids
     */
    @Benchmark
    public long advanceLongDistanceSkipDisabled(final SkipAdvanceState state) {
        return state.advanceSchedule(SkipUsagePolicy.DISABLED, state.longDistanceTargets);
    }

    /**
     * Measures long-distance {@code advanceTo} with trusted skip traversal enabled.
     *
     * @param state deterministic persistent skip fixture
     * @return checksum over advanced local document ids
     */
    @Benchmark
    public long advanceLongDistanceSkipEnabled(final SkipAdvanceState state) {
        return state.advanceSchedule(SkipUsagePolicy.ENABLED_AUTO, state.longDistanceTargets);
    }

    /**
     * Measures small-distance {@code advanceTo} where ordinary traversal should dominate.
     *
     * @param state deterministic persistent skip fixture
     * @return checksum over advanced local document ids
     */
    @Benchmark
    public long advanceSmallDistanceSkipEnabled(final SkipAdvanceState state) {
        return state.advanceSchedule(SkipUsagePolicy.ENABLED_AUTO, state.smallDistanceTargets);
    }

    /**
     * Measures a conjunction-like lead/follower schedule over the same long posting list.
     *
     * @param state deterministic persistent skip fixture
     * @return checksum over follower matches
     */
    @Benchmark
    public long conjunctionLikeAdvanceSkipEnabled(final SkipAdvanceState state) {
        final ExecutionPostingCursor lead = state.openCursor(SkipUsagePolicy.DISABLED);
        final ExecutionPostingCursor follower = state.openCursor(SkipUsagePolicy.ENABLED_AUTO);
        long checksum = 0L;
        int localDocId = lead.advanceTo(state.conjunctionStart);
        while (localDocId != ExecutionPostingCursor.NO_MORE_DOCS && localDocId < state.documentCount) {
            final int followerDoc = follower.advanceTo(localDocId);
            if (followerDoc == localDocId) {
                checksum += followerDoc;
            }
            localDocId = lead.advanceTo(localDocId + state.conjunctionStride);
        }
        return checksum;
    }

    /**
     * Benchmark state for persistent skip-directory traversal.
     */
    @State(Scope.Thread)
    public static class SkipAdvanceState {

        /** Number of generated documents sharing one term. */
        @Param({"512"})
        public int documentCount;

        /** G5 page target used by the persistent barrel writer. */
        @Param({"128"})
        public int pageTargetBytes;

        private ResidentEncodedPostingIndex postingIndex;
        private FieldTermKey key;
        private int[] longDistanceTargets;
        private int[] smallDistanceTargets;
        private int conjunctionStart;
        private int conjunctionStride;
        private Path directory;

        /** Builds and reopens a G5 barrel with trusted persistent skip-directory metadata. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.directory = Files.createTempDirectory("gdbs-skip-advance-jmh-");
            final ResidentEncodedPostingIndex baseIndex = ResidentEncodedPostingIndex.build(
                    barrel(this.documentCount),
                    this.pageTargetBytes);
            final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                    ResidentPersistentBarrelWriter.stageAndReadReference(
                            this.directory,
                            1L,
                            1L,
                            baseIndex,
                            ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                            ResidentPersistentResourceBounds.unboundedInternal(),
                            ResidentSkipDirectoryProfile.of(4, 4));
            staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
            final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(
                    this.directory.resolve(staged.fileReference().fileName()));
            final ResidentPostingSkipDirectory directoryMetadata = ResidentPersistentSkipDirectoryArtifact.readStrictSet(
                    this.directory,
                    staged.skipDirectoryFileReferences(),
                    reopened.fileReference(),
                    reopened.postingIndex().termCount());
            this.postingIndex = reopened.postingIndex().withSkipDirectory(directoryMetadata);
            this.key = key("alpha");
            this.longDistanceTargets = new int[] {
                    this.documentCount / 4,
                    this.documentCount / 2,
                    (this.documentCount * 3) / 4,
                    this.documentCount - 1
            };
            this.smallDistanceTargets = new int[] {1, 2, 3, 4, 5, 6, 7, 8};
            this.conjunctionStart = this.documentCount / 8;
            this.conjunctionStride = 37;
        }

        /** Removes the trial-local persistent benchmark fixture. */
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

        long advanceSchedule(final SkipUsagePolicy policy, final int[] targets) {
            final ExecutionPostingCursor cursor = openCursor(policy);
            long checksum = cursor.next();
            for (final int target : targets) {
                checksum += cursor.advanceTo(target);
            }
            return checksum;
        }

        ExecutionPostingCursor openCursor(final SkipUsagePolicy policy) {
            return this.postingIndex.bindTermEntry(
                    2,
                    this.key.termHashHigh(),
                    this.key.termHashLow(),
                    policy).openCursor();
        }

        private static ResidentBarrel barrel(final int documentCount) {
            final ResidentBarrelAssembler assembler =
                    new ResidentBarrelAssembler(new ResidentBarrelConfig(documentCount, documentCount, 1));
            final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                    projectionPlan(),
                    new Fnv1aTermHashFunction(),
                    IngestProfile.defaultProfile());
            for (int index = 0; index < documentCount; index++) {
                if (assembler.tryAdd(compiler.compile(document(index))).status() != BarrelAddStatus.ADDED) {
                    throw new IllegalStateException("Benchmark fixture document was rejected.");
                }
            }
            return assembler.seal();
        }

        private static StaticFieldProjectionPlan projectionPlan() {
            return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                    "body",
                    2,
                    new AnalyzerId(0L, 0L, 0L, 3L),
                    0,
                    AcceptAllTokenAdmissionPolicy.INSTANCE,
                    IdentityVariantProducer.INSTANCE)));
        }

        private static DocumentInput document(final int index) {
            return DocumentInput.withDocumentMetadata(
                    "doc-" + index,
                    List.of(new DocumentField("body", "alpha".getBytes(StandardCharsets.UTF_8))),
                    DocumentMetadata.utf8("doc-" + index));
        }

        private static FieldTermKey key(final String term) {
            final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
            final TermHash hash = new Fnv1aTermHashFunction().hash(
                    new AnalyzerId(0L, 0L, 0L, 3L),
                    bytes,
                    0,
                    bytes.length);
            return FieldTermKey.of(2, hash);
        }
    }
}
