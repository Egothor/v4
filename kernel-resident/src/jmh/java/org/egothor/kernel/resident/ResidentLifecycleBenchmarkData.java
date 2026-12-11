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

package org.egothor.kernel.resident;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.UpdateDocument;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.schema.SchemaSnapshot;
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
 * JMH fixture utilities for resident lifecycle and mutation benchmark scenarios.
 *
 * <p>Factories in this class build deterministic kernel states (including updates and deletes) so
 * benchmark workloads remain reproducible while stressing publication, snapshot, and query paths.</p>
 */
final class ResidentLifecycleBenchmarkData {

    static final int FIELD_ID = 2;
    static final AnalyzerId ANALYZER_ID = analyzerId("resident-lifecycle-benchmark");
    static final String FIELD_NAME = "body";
    static final String HIT_TERM = "alpha";
    static final String MISS_TERM = "absentterm";
    static final String SPARSE_DELETE_TERM = "predelsparse";
    static final String CLUSTERED_DELETE_TERM = "predelcluster";

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentLifecycleBenchmarkData() {
    }

    private static AnalyzerId analyzerId(final String name) {
        return new AnalyzerProfileDescriptor(
                name,
                FormatTokenizerDescriptor.plainText("gamma-g1", Map.of("fixture", name)),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS).analyzerId();
    }

    /**
     * Creates a non-persistent kernel configured for deterministic lifecycle benchmark profiles.
     *
     * @param termCardinality number of distinct term variants to allow
     * @param batchSize mutation batch size for kernel publication behavior
     * @return preconfigured kernel instance
     */
    static ResidentTankerKernel newKernel(final int termCardinality, final int batchSize) {
        return new ResidentTankerKernel(
                projectionPlan(),
                new Fnv1aTermHashFunction(),
                ingestProfile(termCardinality, 8),
                new ResidentBarrelConfig(1, 16L, Math.max(16, termCardinality + 8)),
                new SchemaSnapshot(0L, List.of(), List.of(), List.of()),
                batchSize);
    }

    static ResidentTankerKernel populatedM2Kernel(
            final int initialOneDocumentBarrelCount,
            final int termCardinality,
            final String hitDensity,
            final int batchSize) {
        final ResidentTankerKernel kernel = newKernel(termCardinality, batchSize);
        if (initialOneDocumentBarrelCount > 0) {
            kernel.applyMutations(addMutations(0, initialOneDocumentBarrelCount, termCardinality, hitDensity));
        }
        return kernel;
    }

    static List<DocumentMutation> addMutations(
            final int firstDocumentId,
            final int count,
            final int termCardinality,
            final String hitDensity) {
        final ArrayList<DocumentMutation> mutations = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            final int documentId = firstDocumentId + index;
            mutations.add(new AddDocument(document(documentId, termCardinality, hitDensity, 1)));
        }
        return List.copyOf(mutations);
    }

    static List<DocumentMutation> updateMutations(
            final int firstDocumentId,
            final int count,
            final int termCardinality,
            final FieldTermKey deleteKey) {
        final ArrayList<DocumentMutation> mutations = new ArrayList<>(count);
        final ExactTermQuery deleteQuery = new ExactTermQuery(deleteKey);
        for (int index = 0; index < count; index++) {
            final int documentId = firstDocumentId + index;
            mutations.add(new UpdateDocument(
                    deleteQuery,
                    document(1_000_000 + documentId, termCardinality, "DENSE", 1)));
        }
        return List.copyOf(mutations);
    }

    static DocumentInput document(
            final int documentId,
            final int termCardinality,
            final String hitDensity,
            final int duplicateHitFrequency) {
        final StringBuilder builder = new StringBuilder(96);
        if (hasHit(documentId, hitDensity)) {
            for (int repeat = 0; repeat < duplicateHitFrequency; repeat++) {
                appendToken(builder, HIT_TERM);
            }
        }
        if ((documentId & 3) == 0) {
            appendToken(builder, SPARSE_DELETE_TERM);
        }
        if ((documentId & 1) == 0) {
            appendToken(builder, CLUSTERED_DELETE_TERM);
        }
        appendToken(builder, token(documentId, termCardinality));
        appendToken(builder, token(documentId * 31 + 7, termCardinality));
        appendToken(builder, token(documentId * 17 + 11, termCardinality));
        return DocumentInput.withDocumentMetadata(
                "doc-" + documentId,
                List.of(new DocumentField(FIELD_NAME, builder.toString().getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8("doc-" + documentId));
    }

    static ResidentBarrel buildBarrel(
            final int docsPerBarrel,
            final int termCardinality,
            final String hitDensity,
            final int duplicateHitFrequency) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(
                docsPerBarrel,
                Math.max(16L, (long) docsPerBarrel * (duplicateHitFrequency + 6L)),
                Math.max(16, termCardinality + 8)));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                projectionPlan(),
                new Fnv1aTermHashFunction(),
                ingestProfile(termCardinality, duplicateHitFrequency));
        for (int documentId = 0; documentId < docsPerBarrel; documentId++) {
            final BarrelAddResult result = assembler.tryAdd(compiler.compile(document(
                    documentId,
                    termCardinality,
                    hitDensity,
                    duplicateHitFrequency)));
            if (result.status() != BarrelAddStatus.ADDED) {
                throw new IllegalStateException("Benchmark resident barrel capacity rejected generated document.");
            }
        }
        return assembler.seal();
    }

    static List<ResidentPublishedBarrel> publishedBarrels(
            final int barrelCount,
            final int docsPerBarrel,
            final int termCardinality,
            final String hitDensity,
            final String liveDocsDensity) {
        final ArrayList<ResidentPublishedBarrel> barrels = new ArrayList<>(barrelCount);
        for (int barrelIndex = 0; barrelIndex < barrelCount; barrelIndex++) {
            final ResidentBarrel barrel = buildBarrel(docsPerBarrel, termCardinality, hitDensity, 1);
            @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
            final ResidentIndexedBarrel indexedBarrel = new ResidentIndexedBarrel(barrelIndex, barrelIndex, barrel);
            barrels.add(new ResidentPublishedBarrel(indexedBarrel, liveDocs(docsPerBarrel, liveDocsDensity)));
        }
        return List.copyOf(barrels);
    }

    static List<ResidentBarrelReader> readersFromKernel(final ResidentTankerKernel kernel) {
        final List<BarrelReader> snapshotReaders = kernel.currentState().readers();
        final ArrayList<ResidentBarrelReader> readers = new ArrayList<>(snapshotReaders.size());
        for (BarrelReader reader : snapshotReaders) {
            readers.add((ResidentBarrelReader) reader);
        }
        return List.copyOf(readers);
    }

    static FieldTermKey hitKey() {
        return key(HIT_TERM);
    }

    static FieldTermKey missKey() {
        return key(MISS_TERM);
    }

    static FieldTermKey sparseDeleteKey() {
        return key(SPARSE_DELETE_TERM);
    }

    static FieldTermKey clusteredDeleteKey() {
        return key(CLUSTERED_DELETE_TERM);
    }

    static SearchRequest hitRequest(final int topK) {
        return new SearchRequest(new ExactTermQuery(hitKey()), topK);
    }

    static SearchRequest missRequest(final int topK) {
        return new SearchRequest(new ExactTermQuery(missKey()), topK);
    }

    static LiveDocsView liveDocs(final int maxDoc, final String liveDocsDensity) {
        return switch (liveDocsDensity) {
            case "ALL" -> new ResidentAllLiveDocs(maxDoc);
            case "SPARSE_DELETED" -> bitSetLiveDocs(maxDoc, "SPARSE");
            case "CLUSTERED_DELETED" -> bitSetLiveDocs(maxDoc, "CLUSTERED");
            case "HALF_LIVE" -> bitSetLiveDocs(maxDoc, "HALF");
            default -> throw new IllegalArgumentException("Unsupported liveDocsDensity: " + liveDocsDensity);
        };
    }

    static ResidentBitSetLiveDocs bitSetLiveDocs(final int maxDoc, final String deletePattern) {
        final ResidentBitSetLiveDocs.MutableCopy mutable = ResidentBitSetLiveDocs.mutableCopyOf(
                new ResidentAllLiveDocs(maxDoc));
        applyDeletes(mutable, deleteIds(maxDoc, deleteDensity(deletePattern), deletePattern));
        return mutable.freeze();
    }

    static int[] deleteIds(final int maxDoc, final double deleteDensity, final String deletePattern) {
        if (maxDoc <= 0) {
            return new int[0];
        }
        return deleteIdsInRange(maxDoc, deleteDensity, deletePattern, 0, maxDoc);
    }

    static int[] deleteIdsInRange(
            final int maxDoc,
            final double deleteDensity,
            final String deletePattern,
            final int startInclusive,
            final int endExclusive) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        if (startInclusive < 0 || startInclusive > maxDoc) {
            throw new IllegalArgumentException("startInclusive is outside the live-doc range: " + startInclusive);
        }
        if (endExclusive < startInclusive || endExclusive > maxDoc) {
            throw new IllegalArgumentException("endExclusive is outside the requested range: " + endExclusive);
        }
        final int rangeLength = endExclusive - startInclusive;
        if (rangeLength == 0) {
            return new int[0];
        }
        final int targetDeletes = Math.max(1, Math.min(maxDoc, (int) (maxDoc * deleteDensity)));
        final int rangeDeletes = Math.min(rangeLength, targetDeletes);
        final int[] deleteIds = new int[rangeDeletes];
        if ("CLUSTERED".equals(deletePattern)) {
            for (int index = 0; index < rangeDeletes; index++) {
                deleteIds[index] = startInclusive + index;
            }
        } else {
            final int stride = Math.max(1, rangeLength / rangeDeletes);
            int deleteIndex = 0;
            for (int localDocId = startInclusive; localDocId < endExclusive && deleteIndex < rangeDeletes;
                    localDocId += stride) {
                deleteIds[deleteIndex] = localDocId;
                deleteIndex++;
            }
        }
        return deleteIds;
    }

    static void applyDeletes(final ResidentBitSetLiveDocs.MutableCopy mutableLiveDocs, final int[] deleteIds) {
        for (int localDocId : deleteIds) {
            mutableLiveDocs.delete(localDocId);
        }
    }

    static long generation(final ResidentTankerKernel kernel) {
        return kernel.currentState().generation().value();
    }

    static int checkedDocumentCount(final int barrelCount, final int docsPerBarrel) {
        final long count = (long) barrelCount * docsPerBarrel;
        if (count > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Benchmark document count is too large: " + count);
        }
        return (int) count;
    }

    private static FieldTermKey key(final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash hash = new Fnv1aTermHashFunction().hash(ANALYZER_ID, bytes, 0, bytes.length);
        return FieldTermKey.of(FIELD_ID, hash);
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

    private static IngestProfile ingestProfile(final int termCardinality, final int duplicateHitFrequency) {
        return new IngestProfile(
                Math.max(32, duplicateHitFrequency + 6),
                Math.max(1024, termCardinality * 16),
                8,
                1023,
                DroppedTokenPolicy.REMOVE_POSITION,
                FieldLengthPolicy.ACCEPTED_POSITIONS_ONLY);
    }

    private static boolean hasHit(final int documentId, final String hitDensity) {
        return switch (hitDensity) {
            case "DENSE" -> true;
            case "SPARSE" -> (documentId & 7) == 0;
            case "NONE" -> false;
            default -> throw new IllegalArgumentException("Unsupported hitDensity: " + hitDensity);
        };
    }

    private static double deleteDensity(final String deletePattern) {
        return switch (deletePattern) {
            case "SPARSE" -> 0.125D;
            case "CLUSTERED", "HALF" -> 0.5D;
            default -> 0.0D;
        };
    }

    private static String token(final int value, final int termCardinality) {
        return "term" + Math.floorMod(value, termCardinality);
    }

    private static void appendToken(final StringBuilder builder, final String token) {
        if (!builder.isEmpty()) {
            builder.append(' ');
        }
        builder.append(token);
    }
}
