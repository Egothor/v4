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

import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldGroup;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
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
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5PositionMode;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.ResidentPositionOverflowPolicy;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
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
import org.openjdk.jmh.annotations.Warmup;

/**
 * JMH source coverage for Epsilon E1c POSITION_MIXED page planning.
 *
 * <p>The benchmark measures deterministic layout construction surfaces and exposes inline versus
 * external posting counts as state fields. It is source coverage only and does not claim production
 * benchmark evidence.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentG5PositionMixedLayoutBenchmark {

    /**
     * Builds a POSITION_EXTERNAL baseline layout.
     *
     * @param state deterministic positional fixture
     * @return compact metadata checksum
     */
    @Benchmark
    public long positionExternalBaseline(final LayoutState state) {
        final ResidentPersistentG5PrimaryLayout layout = layout(
                state.index,
                ResidentG5PositionProfile.externalOnly());
        return stateCounters(layout);
    }

    /**
     * Builds a POSITION_MIXED layout for mostly single-position postings.
     *
     * @param state deterministic positional fixture
     * @return compact metadata checksum
     */
    @Benchmark
    public long positionMixedMostlySinglePosition(final LayoutState state) {
        final ResidentPersistentG5PrimaryLayout layout = layout(state.singlePositionIndex, state.positionProfile());
        return stateCounters(layout);
    }

    /**
     * Builds a POSITION_MIXED layout containing both short and long position records.
     *
     * @param state deterministic positional fixture
     * @return compact metadata checksum
     */
    @Benchmark
    public long positionMixedShortAndLongRecords(final LayoutState state) {
        final ResidentPersistentG5PrimaryLayout layout = layout(state.index, state.positionProfile());
        return stateCounters(layout);
    }

    private static ResidentPersistentG5PrimaryLayout layout(
            final ResidentEncodedPostingIndex index,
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
                ResidentG5DocIdCodecProfile.defaults(),
                positionProfile);
        layout.patchMixedExternalReferences(positionReferences);
        return layout;
    }

    private static long stateCounters(final ResidentPersistentG5PrimaryLayout layout) {
        long checksum = layout.logicalPageCount();
        int inlineCount = 0;
        int externalCount = 0;
        final boolean[] externalRecords = layout.externalPositionRecordsCopy();
        for (final boolean external : externalRecords) {
            if (external) {
                externalCount++;
            } else {
                inlineCount++;
            }
        }
        checksum = (checksum * 31L) + inlineCount;
        checksum = (checksum * 31L) + externalCount;
        checksum = (checksum * 31L) + layout.payload.length;
        return checksum;
    }

    /**
     * Shared deterministic fixture for E1c position-mode layout benchmarks.
     */
    @State(Scope.Thread)
    public static class LayoutState {

        /** Inline position budget ratio in basis points. */
        @Param({"1000", "2000", "4000"})
        public int inlinePositionBudgetRatioBasisPoints;

        /** Number of documents in the generated positional fixture. */
        @Param({"128"})
        public int documentCount;

        ResidentEncodedPostingIndex index;
        ResidentEncodedPostingIndex singlePositionIndex;
        /** Number of inline records in the mixed short/long fixture after setup. */
        public int inlineRecordCount;
        /** Number of external records in the mixed short/long fixture after setup. */
        public int externalRecordCount;
        /** Payload fill ratio in basis points for the mixed short/long fixture after setup. */
        public int pageFillRatioBasisPoints;

        /**
         * Builds reusable encoded posting indexes and auxiliary counters.
         */
        @Setup(Level.Trial)
        public void setup() {
            this.index = encodedIndex(mixedDocuments(this.documentCount));
            this.singlePositionIndex = encodedIndex(singlePositionDocuments(this.documentCount));
            final ResidentPersistentG5PrimaryLayout layout = layout(this.index, positionProfile());
            int inlineCount = 0;
            int externalCount = 0;
            final boolean[] externalRecords = layout.externalPositionRecordsCopy();
            for (final boolean external : externalRecords) {
                if (external) {
                    externalCount++;
                } else {
                    inlineCount++;
                }
            }
            this.inlineRecordCount = inlineCount;
            this.externalRecordCount = externalCount;
            this.pageFillRatioBasisPoints = Math.toIntExact(
                    Math.min(10_000L, (long) layout.payload.length * 10_000L
                            / Math.max(1L, (long) layout.logicalPageCount() * 4096L)));
        }

        ResidentG5PositionProfile positionProfile() {
            return ResidentG5PositionProfile.of(
                    EnumSet.of(ResidentG5PositionMode.POSITION_MIXED, ResidentG5PositionMode.POSITION_EXTERNAL),
                    this.inlinePositionBudgetRatioBasisPoints,
                    4,
                    256,
                    4096,
                    ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);
        }
    }

    private static ResidentEncodedPostingIndex encodedIndex(final DocumentInput[] documents) {
        return ResidentEncodedPostingIndex.build(barrel(documents), 256, schema());
    }

    private static ResidentBarrel barrel(final DocumentInput[] documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(256, 1024, 8));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                projectionPlan(),
                new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile());
        for (final DocumentInput document : documents) {
            if (assembler.tryAdd(compiler.compile(document)).status() != BarrelAddStatus.ADDED) {
                throw new IllegalStateException("Benchmark fixture document was not accepted.");
            }
        }
        return assembler.seal();
    }

    private static DocumentInput[] singlePositionDocuments(final int count) {
        final DocumentInput[] documents = new DocumentInput[count];
        for (int index = 0; index < count; index++) {
            documents[index] = document(index, "alpha");
        }
        return documents;
    }

    private static DocumentInput[] mixedDocuments(final int count) {
        final DocumentInput[] documents = new DocumentInput[count];
        for (int index = 0; index < count; index++) {
            documents[index] = document(index, index % 4 == 0
                    ? "alpha alpha alpha alpha alpha alpha alpha alpha"
                    : "alpha");
        }
        return documents;
    }

    private static DocumentInput document(final int index, final String body) {
        final String id = "doc-" + index;
        return DocumentInput.withDocumentMetadata(
                id,
                List.of(new DocumentField("body", body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static StaticFieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                "body",
                2,
                analyzer().analyzerId(),
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static SchemaSnapshot schema() {
        final AnalyzerProfileDescriptor analyzer = analyzer();
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(2),
                        "body",
                        analyzer.analyzerId(),
                        List.of(
                                FieldCapability.EXACT_TERM_SEARCH,
                                FieldCapability.FULL_TEXT_SEARCH,
                                FieldCapability.POSITIONAL_SEARCH))),
                List.of(new FieldGroup("_text", List.of(new FieldId(2)))),
                List.of(analyzer));
    }

    private static AnalyzerProfileDescriptor analyzer() {
        return new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("e1c-position-mixed-benchmark", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }
}
