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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.internal.posting.ResidentPostingEvidenceReplacementExecutor;

/**
 * JMH fixture utilities for resident dynamization replacement benchmark scenarios.
 *
 * <p>All factory methods produce deterministic kernels, policies, and request fixtures so benchmark
 * runs remain stable across repeated executions.</p>
 */
final class ResidentDynamizationBenchmarkData {

    static final String FIELD_NAME = "body";
    static final int FIELD_ID = 2;
    static final AnalyzerId ANALYZER_ID = analyzerId("resident-dynamization-benchmark");

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentDynamizationBenchmarkData() {
    }

    private static AnalyzerId analyzerId(final String name) {
        return new AnalyzerProfileDescriptor(
                name,
                FormatTokenizerDescriptor.plainText("gamma-g1", Map.of("fixture", name)),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS).analyzerId();
    }

    static ResidentDynamizationPolicy policy(
            final int maxFanIn,
            final int deletedRatioThresholdBasisPoints,
            final int activeBarrelCountThreshold) {
        return new ResidentDynamizationPolicy(
                maxFanIn,
                deletedRatioThresholdBasisPoints,
                activeBarrelCountThreshold);
    }

    static ResidentMinimalDynamizationStrategy strategy(final ResidentDynamizationPolicy policy) {
        return new ResidentMinimalDynamizationStrategy(policy);
    }

    /**
     * Creates an in-memory resident kernel with deterministic ingest profile for benchmark fixtures.
     *
     * @param maxDocumentsPerBarrel barrel capacity used by the kernel
     * @return non-persistent resident kernel
     */
    static ResidentTankerKernel volatileKernel(final int maxDocumentsPerBarrel) {
        return new ResidentTankerKernel(
                projectionPlan(),
                new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile(),
                new ResidentBarrelConfig(maxDocumentsPerBarrel, 4096, 512));
    }

    /**
     * Builds an all-live workload kernel with predictable generated body content.
     *
     * @param maxDocumentsPerBarrel barrel capacity
     * @param documents document count to ingest
     * @param bodyPrefix content prefix for deterministic body text
     * @return populated kernel with no deleted documents
     */
    static ResidentTankerKernel allLiveKernel(
            final int maxDocumentsPerBarrel,
            final int documents,
            final String bodyPrefix) {
        final ResidentTankerKernel kernel = volatileKernel(maxDocumentsPerBarrel);
        addDocuments(kernel, 0, documents, bodyPrefix, false);
        return kernel;
    }

    static ResidentTankerKernel deletedRatioKernel(final int documents) {
        final ResidentTankerKernel kernel = volatileKernel(Math.max(1, documents));
        addDocuments(kernel, 0, documents, "compact", false);
        kernel.deleteByQuery(exact("compact-0"));
        return kernel;
    }

    static ResidentTankerKernel sharedTermKernel(final int documents) {
        final ResidentTankerKernel kernel = volatileKernel(1);
        addDocuments(kernel, 0, documents, "shared", true);
        return kernel;
    }

    static ResidentTankerKernel disjointTermKernel(final int documents) {
        final ResidentTankerKernel kernel = volatileKernel(1);
        addDocuments(kernel, 0, documents, "disjoint", false);
        return kernel;
    }

    static Path createRoot(final String label) throws IOException {
        return ResidentPersistentBenchmarkData.createRoot("m5-" + label);
    }

    static ResidentTankerKernel persistentKernel(
            final Path root,
            final int maxDocumentsPerBarrel,
            final int batchSize) throws IOException {
        return ResidentTankerKernel.openPersistent(root, persistentOptions(maxDocumentsPerBarrel, batchSize));
    }

    static ResidentPersistentOpenOptions persistentOptions(
            final int maxDocumentsPerBarrel,
            final int batchSize) {
        return new ResidentPersistentOpenOptions(
                projectionPlan(),
                new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile(),
                new ResidentBarrelConfig(maxDocumentsPerBarrel, 4096, 512),
                new SchemaSnapshot(0L, List.of(), List.of(), List.of()),
                ResidentPersistentCompatibilityMetadata.of(
                        "m5-jmh-schema-v1",
                        "identity-analyzer-v1",
                        "fnv1a-default",
                        1,
                        "default-config",
                        "static-body-field-v1",
                        "m5-jmh-ingest-v1",
                        "resident-barrel-v1"),
                batchSize,
                ResidentPersistentResourceLimits.defaults());
    }

    static void addDocuments(
            final ResidentTankerKernel kernel,
            final int firstDocumentId,
            final int documents,
            final String bodyPrefix,
            final boolean includeSharedTerm) {
        final ArrayList<DocumentMutation> mutations = new ArrayList<>(documents);
        for (int index = 0; index < documents; index++) {
            final int documentId = firstDocumentId + index;
            final String body;
            if (includeSharedTerm) {
                body = "shared " + bodyPrefix + '-' + documentId;
            } else {
                body = bodyPrefix + '-' + documentId;
            }
            mutations.add(new AddDocument(document("doc-" + documentId, body)));
        }
        kernel.applyMutations(mutations);
    }

    static ResidentReplacementPlan propose(final ResidentTankerKernel kernel, final ResidentDynamizationPolicy policy) {
        return strategy(policy).proposeReplacementPlan(kernel.currentState());
    }

    static List<ResidentPostingEvidenceReplacementExecutor.Source> sources(
            final ResidentTankerKernel kernel,
            final int count) {
        final List<ResidentPublishedBarrel> barrels = kernel.currentState().barrels();
        final int sourceCount = Math.min(count, barrels.size());
        final ArrayList<ResidentPostingEvidenceReplacementExecutor.Source> sources =
                new ArrayList<>(sourceCount);
        for (int index = 0; index < sourceCount; index++) {
            final ResidentPublishedBarrel barrel = barrels.get(index);
            sources.add(new ResidentPostingEvidenceReplacementExecutor.Source(
                    barrel.indexedBarrel().postingIndex(),
                    barrel.liveDocs()));
        }
        return List.copyOf(sources);
    }

    static SearchRequest sharedHitRequest(final int topK) {
        return new SearchRequest(exact("shared"), topK);
    }

    static SearchRequest exactRequest(final String term, final int topK) {
        return new SearchRequest(exact(term), topK);
    }

    static void deleteRecursively(final Path root) throws IOException {
        ResidentPersistentBenchmarkData.deleteRecursively(root);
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

    private static ExactTermQuery exact(final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash termHash = new Fnv1aTermHashFunction().hash(ANALYZER_ID, bytes, 0, bytes.length);
        return new ExactTermQuery(FieldTermKey.of(FIELD_ID, termHash));
    }

    private static DocumentInput document(final String externalId, final String body) {
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(new DocumentField(FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }
}
