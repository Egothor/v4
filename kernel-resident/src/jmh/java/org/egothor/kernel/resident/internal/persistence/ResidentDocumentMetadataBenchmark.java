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
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddResult;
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
import org.egothor.kernel.resident.ResidentBarrelReader;
import org.egothor.kernel.resident.ResidentExactSearcher;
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
 * Compile-verified G4 document metadata benchmark coverage.
 *
 * <p>These benchmarks are source coverage for future measurements; they do not claim production
 * results. Trial setup builds deterministic barrels and encoded metadata once. Measured operations
 * cover metadata region encoding, validation/materialization, storage-footprint accounting, public
 * result materialization by top-N size, and a posting traversal baseline that does not request
 * document metadata.</p>
 *
 * <p>Expected allocation categories are metadata byte arrays during write, {@link DocumentMetadata}
 * and payload arrays during reopen validation, public {@link SearchResult} hit objects during
 * materialization, and primitive decode buffers in the traversal baseline.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentDocumentMetadataBenchmark {

    private static final int FIELD_ID = 2;
    private static final String FIELD_NAME = "body";
    private static final String HIT_TERM = "alpha";
    private static final AnalyzerId ANALYZER_ID = new AnalyzerProfileDescriptor(
            "resident-g4-document-metadata-benchmark",
            FormatTokenizerDescriptor.plainText("gamma-g4", Map.of("fixture", "metadata")),
            List.of(),
            AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
            AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS).analyzerId();

    /**
     * Measures authoritative metadata region encoding by document count, coverage, format mix, and
     * payload size.
     *
     * @param state deterministic metadata fixture
     * @return encoded metadata region bytes
     */
    @Benchmark
    public byte[] metadataRegionWriteCost(final MetadataState state) {
        return ResidentPersistentDocumentMetadata.toBytes(
                1L,
                1L,
                state.index.metadataIndex(),
                ResidentPersistentResourceBounds.defaults());
    }

    /**
     * Measures metadata region validation and materialization from prebuilt bytes.
     *
     * @param state deterministic metadata fixture
     * @return number of materialized metadata-bearing documents
     */
    @Benchmark
    public int metadataRegionReopenValidationCost(final MetadataState state) {
        return ResidentPersistentDocumentMetadata.fromBytes(
                state.metadataBytes,
                1L,
                1L,
                state.index.maxDoc(),
                state.index.identityIndex(),
                ResidentPersistentResourceBounds.defaults()).metadataCount();
    }

    /**
     * Measures storage overhead accounting for the metadata directory and arena.
     *
     * @param state deterministic metadata fixture
     * @return encoded metadata region byte length
     */
    @Benchmark
    public int metadataStorageOverheadBytes(final MetadataState state) {
        return ResidentPersistentDocumentMetadata.encodedLength(state.index.metadataIndex());
    }

    /**
     * Measures public search result materialization by top-N and metadata payload size.
     *
     * @param state deterministic metadata fixture
     * @return public search result
     */
    @Benchmark
    public SearchResult resultMaterializationCost(final MetadataState state) {
        return state.searcher.search(state.request, List.of(state.reader));
    }

    /**
     * Measures posting traversal and scoring admission without materializing metadata.
     *
     * @param state deterministic metadata fixture
     * @return decoded posting checksum
     */
    @Benchmark
    public long searchTraversalBaselineWithoutMetadataMaterialization(final MetadataState state) {
        final PostingCursor cursor = state.reader.lookup(state.hitKey);
        long checksum = 0L;
        int decoded = cursor.decodeNext(state.localDocIds, state.frequencies);
        while (decoded > 0) {
            for (int index = 0; index < decoded; index++) {
                checksum += state.localDocIds[index];
                checksum += state.frequencies[index];
            }
            decoded = cursor.decodeNext(state.localDocIds, state.frequencies);
        }
        return checksum;
    }

    /** Deterministic G4 metadata fixture parameterization. */
    @State(Scope.Thread)
    public static class MetadataState {

        /** Number of documents in the benchmark barrel. */
        @Param({"128", "4096"})
        public int documentCount;

        /** Percentage of documents carrying metadata; remaining documents are key-only. */
        @Param({"0", "50", "100"})
        public int metadataCoveragePercent;

        /** Metadata format distribution for metadata-bearing documents. */
        @Param({"BINARY", "UTF8", "MIXED"})
        public String formatMix;

        /** Metadata payload size in bytes. */
        @Param({"0", "32", "1024"})
        public int payloadSize;

        /** Number of public hits retained and materialized. */
        @Param({"10", "100"})
        public int topK;

        private ResidentEncodedPostingIndex index;
        private ResidentBarrelReader reader;
        private ResidentExactSearcher searcher;
        private SearchRequest request;
        private FieldTermKey hitKey;
        private byte[] metadataBytes;
        private int[] localDocIds;
        private int[] frequencies;

        /** Builds deterministic encoded and resident fixtures outside measured operations. */
        @Setup(Level.Trial)
        public void setup() {
            final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
            final byte[] hitBytes = HIT_TERM.getBytes(StandardCharsets.UTF_8);
            final TermHash termHash = hash.hash(ANALYZER_ID, hitBytes, 0, hitBytes.length);
            this.hitKey = FieldTermKey.of(FIELD_ID, termHash);
            final ResidentBarrel barrel = buildBarrel(hash);
            this.index = ResidentEncodedPostingIndex.build(barrel, 128);
            this.reader = new ResidentBarrelReader(1L, barrel);
            this.searcher = new ResidentExactSearcher(128);
            this.request = new SearchRequest(new ExactTermQuery(this.hitKey), this.topK);
            this.metadataBytes = ResidentPersistentDocumentMetadata.toBytes(
                    1L,
                    1L,
                    this.index.metadataIndex(),
                    ResidentPersistentResourceBounds.defaults());
            this.localDocIds = new int[128];
            this.frequencies = new int[128];
        }

        private ResidentBarrel buildBarrel(final Fnv1aTermHashFunction hash) {
            final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(
                    this.documentCount,
                    Math.multiplyExact(this.documentCount, 2L),
                    16));
            final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                    new StaticFieldProjectionPlan(List.of(new FieldProjection(
                            FIELD_NAME,
                            FIELD_ID,
                            ANALYZER_ID,
                            0,
                            AcceptAllTokenAdmissionPolicy.INSTANCE,
                            IdentityVariantProducer.INSTANCE))),
                    hash,
                    IngestProfile.defaultProfile());
            for (int doc = 0; doc < this.documentCount; doc++) {
                final BarrelAddResult result = assembler.tryAdd(compiler.compile(document(doc)));
                if (result.status() != BarrelAddStatus.ADDED) {
                    throw new IllegalStateException("G4 metadata benchmark fixture exceeded barrel capacity.");
                }
            }
            return assembler.seal();
        }

        private DocumentInput document(final int doc) {
            final String externalId = "g4-doc-" + doc;
            final List<DocumentField> fields = List.of(new DocumentField(
                    FIELD_NAME,
                    HIT_TERM.getBytes(StandardCharsets.UTF_8)));
            final DocumentMetadata metadata = metadataFor(doc);
            if (metadata == null) {
                return DocumentInput.withDocumentKey(externalId, fields, documentKey(doc));
            }
            if ((doc & 1) == 0) {
                return DocumentInput.withDocumentMetadata(externalId, fields, metadata);
            }
            return DocumentInput.withDocumentKeyAndMetadata(externalId, fields, documentKey(doc), metadata);
        }

        private DocumentMetadata metadataFor(final int doc) {
            if ((doc * 100L) / this.documentCount >= this.metadataCoveragePercent) {
                return null;
            }
            final int formatId = switch (this.formatMix) {
                case "BINARY" -> DocumentMetadata.FORMAT_BINARY;
                case "UTF8" -> DocumentMetadata.FORMAT_UTF8;
                case "MIXED" -> (doc & 1) == 0 ? DocumentMetadata.FORMAT_BINARY : 200;
                default -> throw new IllegalArgumentException("Unsupported formatMix: " + this.formatMix);
            };
            if (formatId == DocumentMetadata.FORMAT_UTF8) {
                return DocumentMetadata.utf8(utf8Payload(doc, this.payloadSize));
            }
            return DocumentMetadata.of(formatId, binaryPayload(doc, this.payloadSize));
        }

        private static DocumentKey documentKey(final int doc) {
            final byte[] keyBytes = ("g4-key-" + doc).getBytes(StandardCharsets.UTF_8);
            return DocumentKey.of("g4-jmh-key-policy", keyBytes, new TermHash(0L, doc));
        }

        private static byte[] binaryPayload(final int doc, final int payloadSize) {
            final byte[] payload = new byte[payloadSize];
            for (int index = 0; index < payload.length; index++) {
                payload[index] = (byte) (doc + index);
            }
            return payload;
        }

        private static String utf8Payload(final int doc, final int payloadSize) {
            final String seed = "metadata-" + doc + '-';
            final StringBuilder builder = new StringBuilder(Math.max(seed.length(), payloadSize));
            while (builder.length() < payloadSize) {
                builder.append(seed);
            }
            if (builder.length() > payloadSize) {
                builder.setLength(payloadSize);
            }
            return builder.toString();
        }
    }
}
