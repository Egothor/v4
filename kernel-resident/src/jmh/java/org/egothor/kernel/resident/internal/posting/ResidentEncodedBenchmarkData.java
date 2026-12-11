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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.lexicon.LocalLexicon;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.posting.PostingDirectory;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddResult;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.DroppedTokenPolicy;
import org.egothor.kernel.ingest.FieldLengthPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;

/**
 * JMH fixture utilities for encoded posting and search benchmark payloads.
 *
 * <p>Factories here create deterministic term distributions and live-doc patterns used to benchmark
 * packed posting decode and traversal behavior.</p>
 */
final class ResidentEncodedBenchmarkData {

    static final int FIELD_ID = 2;
    static final AnalyzerId ANALYZER_ID = analyzerId("resident-encoded-posting-benchmark");
    static final String FIELD_NAME = "body";
    static final String GAP_DENSE = "DENSE";
    static final String GAP_SPARSE = "SPARSE";
    static final String GAP_MIXED = "MIXED";
    static final String FREQ_ALL_ONE = "ALL_ONE";
    static final String FREQ_SMALL_REPEATED = "SMALL_REPEATED";
    static final String FREQ_HEAVY = "FREQUENCY_HEAVY";
    static final String LIVE_ALL = "ALL";
    static final String LIVE_SPARSE = "SPARSE_DELETED";
    static final String LIVE_HALF = "HALF_LIVE";

    private static final int INITIAL_DOCUMENT_CAPACITY = 64;

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentEncodedBenchmarkData() {
    }

    private static AnalyzerId analyzerId(final String name) {
        return new AnalyzerProfileDescriptor(
                name,
                FormatTokenizerDescriptor.plainText("gamma-g1", Map.of("fixture", name)),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS).analyzerId();
    }

    static ResidentBarrel buildBarrel(
            final int termCount,
            final int postingsPerTerm,
            final int smallTermRatio,
            final int largeTermRatio,
            final String gapPattern,
            final String frequencyPattern) {
        final GeneratedDocuments generated = generateDocuments(
                termCount,
                postingsPerTerm,
                smallTermRatio,
                largeTermRatio,
                gapPattern,
                frequencyPattern);
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(
                generated.documentCount,
                generated.occurrenceCount,
                Math.max(16, termCount + 4)));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                projectionPlan(),
                new Fnv1aTermHashFunction(),
                ingestProfile(generated.maxTokensPerDocument));
        for (int documentId = 0; documentId < generated.documentCount; documentId++) {
            final BarrelAddResult result = assembler.tryAdd(compiler.compile(document(
                    documentId,
                    generated.documentTexts[documentId])));
            if (result.status() != BarrelAddStatus.ADDED) {
                throw new IllegalStateException("Benchmark resident barrel capacity rejected generated document.");
            }
        }
        return assembler.seal();
    }

    static FieldTermKey key(final int termIndex) {
        return key(termName(termIndex));
    }

    static FieldTermKey missKey() {
        return key("m3absent");
    }

    static String termName(final int termIndex) {
        return "m3term" + termIndex;
    }

    static int smallTermIndex(final int termCount, final int smallTermRatio) {
        final int smallTerms = ratioCount(termCount, smallTermRatio);
        return smallTerms == 0 ? 0 : smallTerms - 1;
    }

    static int largeTermIndex(final int termCount, final int largeTermRatio) {
        final int largeTerms = ratioCount(termCount, largeTermRatio);
        return largeTerms == 0 ? Math.max(0, termCount - 1) : termCount - 1;
    }

    static LiveDocsView liveDocs(final int maxDoc, final String liveDocsDensity) {
        if (LIVE_ALL.equals(liveDocsDensity)) {
            return new BenchmarkAllLiveDocs(maxDoc);
        }
        final int stride = LIVE_HALF.equals(liveDocsDensity) ? 2 : 8;
        return new BenchmarkStridedLiveDocs(maxDoc, stride);
    }

    static long decodeAll(final PostingCursor cursor, final int[] localDocIds, final int[] frequencies) {
        long checksum = 0L;
        int decoded = cursor.decodeNext(localDocIds, frequencies);
        while (decoded > 0) {
            checksum = accumulate(checksum, localDocIds, frequencies, decoded);
            decoded = cursor.decodeNext(localDocIds, frequencies);
        }
        return checksum;
    }

    static long accumulate(
            final long initialChecksum,
            final int[] localDocIds,
            final int[] frequencies,
            final int count) {
        long checksum = initialChecksum;
        for (int index = 0; index < count; index++) {
            checksum = (checksum * 31L) + localDocIds[index];
            checksum = (checksum * 17L) + frequencies[index];
        }
        return checksum;
    }

    static long layoutByteChecksum(final ResidentEncodedPostingIndex index) {
        long checksum = index.termCount();
        checksum = (checksum * 31L) + index.sliceCount();
        checksum = (checksum * 31L) + index.physicalPageCount();
        for (int pageIndex = 0; pageIndex < index.physicalPageCount(); pageIndex++) {
            final int used = index.physicalPageUsedBytes(pageIndex);
            checksum = (checksum * 31L) + used;
            checksum = (checksum * 31L) + (index.pageTargetBytes() - used);
        }
        return checksum;
    }

    static long freeByteChecksum(final ResidentEncodedPostingIndex index) {
        long checksum = 0L;
        for (int pageIndex = 0; pageIndex < index.physicalPageCount(); pageIndex++) {
            checksum += index.pageTargetBytes() - index.physicalPageUsedBytes(pageIndex);
        }
        return checksum;
    }

    static BenchmarkBarrelReader benchmarkReader(
            final long barrelId,
            final ResidentBarrel barrel,
            final int pageTargetBytes,
            final LiveDocsView liveDocs) {
        return new BenchmarkBarrelReader(barrelId, barrel, pageTargetBytes, liveDocs);
    }

    private static GeneratedDocuments generateDocuments(
            final int termCount,
            final int postingsPerTerm,
            final int smallTermRatio,
            final int largeTermRatio,
            final String gapPattern,
            final String frequencyPattern) {
        if (termCount <= 0) {
            throw new IllegalArgumentException("termCount must be positive: " + termCount);
        }
        if (postingsPerTerm <= 0) {
            throw new IllegalArgumentException("postingsPerTerm must be positive: " + postingsPerTerm);
        }
        StringBuilder[] documents = new StringBuilder[INITIAL_DOCUMENT_CAPACITY];
        int documentCount = 0;
        long occurrenceCount = 0L;
        int maxTokensPerDocument = 0;
        final int smallTerms = ratioCount(termCount, smallTermRatio);
        final int largeTerms = Math.min(termCount - smallTerms, ratioCount(termCount, largeTermRatio));
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            final int termPostingCount = postingCountForTerm(
                    termIndex,
                    termCount,
                    postingsPerTerm,
                    smallTerms,
                    largeTerms);
            int localDocId = Math.floorMod(termIndex, 3);
            for (int postingIndex = 0; postingIndex < termPostingCount; postingIndex++) {
                if (postingIndex > 0) {
                    localDocId += gap(termIndex, postingIndex, gapPattern);
                }
                documents = ensureDocumentCapacity(documents, localDocId + 1);
                documentCount = Math.max(documentCount, localDocId + 1);
                if (documents[localDocId] == null) {
                    documents[localDocId] = new StringBuilder(64);
                }
                final int frequency = frequency(termIndex, postingIndex, frequencyPattern);
                appendRepeated(documents[localDocId], termName(termIndex), frequency);
                occurrenceCount += frequency;
                maxTokensPerDocument = Math.max(maxTokensPerDocument, tokenEstimate(documents[localDocId]));
            }
        }
        if (occurrenceCount > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Benchmark occurrence count is too large: " + occurrenceCount);
        }
        final String[] documentTexts = new String[documentCount];
        for (int documentId = 0; documentId < documentCount; documentId++) {
            documentTexts[documentId] = documents[documentId] == null ? "m3padding" : documents[documentId].toString();
        }
        return new GeneratedDocuments(
                documentTexts,
                documentCount,
                (int) occurrenceCount + emptyDocumentPadding(documentTexts),
                Math.max(4, maxTokensPerDocument));
    }

    private static int emptyDocumentPadding(final String[] documentTexts) {
        int padding = 0;
        for (String documentText : documentTexts) {
            if ("m3padding".equals(documentText)) {
                padding++;
            }
        }
        return padding;
    }

    private static int postingCountForTerm(
            final int termIndex,
            final int termCount,
            final int postingsPerTerm,
            final int smallTerms,
            final int largeTerms) {
        if (termIndex < smallTerms) {
            return Math.max(1, postingsPerTerm >>> 3);
        }
        if (termIndex >= termCount - largeTerms) {
            return Math.multiplyExact(postingsPerTerm, 4);
        }
        return postingsPerTerm;
    }

    private static int ratioCount(final int total, final int ratio) {
        if (ratio < 0 || ratio > 100) {
            throw new IllegalArgumentException("ratio must be in the range [0, 100]: " + ratio);
        }
        return (int) (((long) total * ratio) / 100L);
    }

    private static int gap(final int termIndex, final int postingIndex, final String gapPattern) {
        return switch (gapPattern) {
            case GAP_DENSE -> 1;
            case GAP_SPARSE -> 8 + (termIndex & 3);
            case GAP_MIXED -> (postingIndex & 7) == 0 ? 17 : 1 + ((termIndex + postingIndex) & 1);
            default -> throw new IllegalArgumentException("Unsupported gapPattern: " + gapPattern);
        };
    }

    private static int frequency(final int termIndex, final int postingIndex, final String frequencyPattern) {
        return switch (frequencyPattern) {
            case FREQ_ALL_ONE -> 1;
            case FREQ_SMALL_REPEATED -> 1 + ((termIndex + postingIndex) & 3);
            case FREQ_HEAVY -> 8 + ((termIndex * 3 + postingIndex) & 7);
            default -> throw new IllegalArgumentException("Unsupported frequencyPattern: " + frequencyPattern);
        };
    }

    private static StringBuilder[] ensureDocumentCapacity(final StringBuilder[] documents, final int required) {
        if (required <= documents.length) {
            return documents;
        }
        int capacity = documents.length;
        while (capacity < required) {
            capacity += Math.max(capacity >>> 1, 1);
        }
        final StringBuilder[] grown = new StringBuilder[capacity];
        System.arraycopy(documents, 0, grown, 0, documents.length);
        return grown;
    }

    private static void appendRepeated(final StringBuilder builder, final String token, final int count) {
        for (int repeat = 0; repeat < count; repeat++) {
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append(token);
        }
    }

    private static int tokenEstimate(final StringBuilder builder) {
        int count = 1;
        for (int index = 0; index < builder.length(); index++) {
            if (builder.charAt(index) == ' ') {
                count++;
            }
        }
        return count;
    }

    private static FieldTermKey key(final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash hash = new Fnv1aTermHashFunction().hash(ANALYZER_ID, bytes, 0, bytes.length);
        return FieldTermKey.of(FIELD_ID, hash);
    }

    private static DocumentInput document(final int documentId, final String text) {
        return DocumentInput.withDocumentMetadata(
                "m3-doc-" + documentId,
                List.of(new DocumentField(FIELD_NAME, text.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8("m3-doc-" + documentId));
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

    private static IngestProfile ingestProfile(final int maxTokensPerDocument) {
        return new IngestProfile(
                Math.max(16, maxTokensPerDocument),
                8192,
                8,
                1023,
                DroppedTokenPolicy.REMOVE_POSITION,
                FieldLengthPolicy.ACCEPTED_POSITIONS_ONLY);
    }

    /**
     * Benchmark document corpus precomputed for posting layout experiments.
     *
     * @param documentTexts generated document bodies
     * @param documentCount document count represented by {@code documentTexts}
     * @param occurrenceCount total term occurrences across the corpus
     * @param maxTokensPerDocument upper-bound token estimate used for ingestion profile sizing
     */
    private record GeneratedDocuments(
            String[] documentTexts,
            int documentCount,
            int occurrenceCount,
            int maxTokensPerDocument) {
    }

    /**
     * Synthetic live-doc view that reports all documents as live for hot-path decoding benchmarks.
     */
    private static final class BenchmarkAllLiveDocs implements LiveDocsView {

        private final int maxDoc;

        /**
         * Creates an all-live live-doc view.
         *
         * @param maxDoc maximum local document id plus one
         */
        private BenchmarkAllLiveDocs(final int maxDoc) {
            if (maxDoc < 0) {
                throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
            }
            this.maxDoc = maxDoc;
        }

        @Override
        public boolean isLive(final int localDocId) {
            checkLocalDocId(localDocId, this.maxDoc);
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

    /**
     * Synthetic strided live-doc view for sparse-live benchmark distributions.
     *
     * <p>Deleted documents are selected by periodic stride, enabling deterministic partial live sets.</p>
     */
    private static final class BenchmarkStridedLiveDocs implements LiveDocsView {

        private final int maxDoc;
        private final int stride;
        private final int liveCount;

        /**
         * Creates a deterministic strided live-doc view.
         *
         * @param maxDoc maximum local document id plus one
         * @param stride positive stride used to mark deletions (every {@code stride}-th document)
         */
        private BenchmarkStridedLiveDocs(final int maxDoc, final int stride) {
            if (maxDoc < 0) {
                throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
            }
            if (stride <= 0) {
                throw new IllegalArgumentException("stride must be positive: " + stride);
            }
            this.maxDoc = maxDoc;
            this.stride = stride;
            this.liveCount = maxDoc - deletedCount(maxDoc, stride);
        }

        @Override
        public boolean isLive(final int localDocId) {
            checkLocalDocId(localDocId, this.maxDoc);
            return localDocId % this.stride != 0;
        }

        @Override
        public int maxDoc() {
            return this.maxDoc;
        }

        @Override
        public int liveCount() {
            return this.liveCount;
        }

        private static int deletedCount(final int maxDoc, final int stride) {
            if (maxDoc == 0) {
                return 0;
            }
            return ((maxDoc - 1) / stride) + 1;
        }
    }

    private static void checkLocalDocId(final int localDocId, final int maxDoc) {
        if (localDocId < 0 || localDocId >= maxDoc) {
            throw new IllegalArgumentException("localDocId is outside the benchmark live-doc range: " + localDocId);
        }
    }

    /**
     * Lightweight benchmark barrel reader over an in-memory resident barrel.
     *
     * <p>Reader instances are ephemeral, thread-confined, and allocate no persistent resources.</p>
     */
    static final class BenchmarkBarrelReader implements BarrelReader {

        private final long barrelId;
        private final LiveDocsView liveDocs;
        private final ResidentEncodedPostingIndex postingIndex;
        private final ResidentPostingDirectory postingDirectory;

        /**
         * Creates a benchmark reader for deterministic posting traversal measurements.
         *
         * @param barrelId logical barrel identifier exposed by {@link BarrelReader#barrelId()}
         * @param barrel source resident barrel used to build posting index
         * @param pageTargetBytes posting layout page target used for index construction
         * @param liveDocs live-doc view retained for this reader
         */
        BenchmarkBarrelReader(
                final long barrelId,
                final ResidentBarrel barrel,
                final int pageTargetBytes,
                final LiveDocsView liveDocs) {
            if (barrelId < 0L) {
                throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
            }
            this.barrelId = barrelId;
            this.liveDocs = Objects.requireNonNull(liveDocs, "liveDocs");
            this.postingIndex = ResidentEncodedPostingIndex.build(
                    Objects.requireNonNull(barrel, "barrel"),
                    pageTargetBytes);
            if (this.liveDocs.maxDoc() != barrel.localDocumentCount()) {
                throw new IllegalArgumentException("liveDocs maxDoc must match resident barrel document count.");
            }
            this.postingDirectory = new ResidentPostingDirectory(this.postingIndex);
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
            return this.postingIndex.cursor(fieldTermKey);
        }

        @Override
        public void close() {
            // Benchmark resident readers own heap arrays only.
        }
    }
}
