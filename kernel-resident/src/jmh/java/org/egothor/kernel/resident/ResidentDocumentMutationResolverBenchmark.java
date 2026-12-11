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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.identity.DocumentIdentityPolicy;
import org.egothor.kernel.api.identity.DocumentKeyCollisionPolicy;
import org.egothor.kernel.api.identity.DocumentKeyUniquenessPolicy;
import org.egothor.kernel.api.identity.DocumentMutationExactKeywordFallback;
import org.egothor.kernel.api.identity.DocumentMutationResolution;
import org.egothor.kernel.api.identity.DocumentMutationResolverProfile;
import org.egothor.kernel.api.identity.DocumentMutationResolverStrategy;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.posting.PostingCursor;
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
 * JMH smoke benchmarks for document-key resolver profile, exact-keyword fallback, and B2
 * barrel-local document-key lookup costs.
 *
 * <p>The benchmarks are deterministic compile-and-smoke coverage for the resolver control plane.
 * They are not production evidence. Allocation-sensitive runs should be executed with the JMH GC
 * profiler, for example {@code -prof gc}.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentDocumentMutationResolverBenchmark {

    /**
     * Measures control-plane strategy dispatch over an already validated profile.
     *
     * @param state resolver profile fixture
     * @return deterministic strategy checksum
     */
    @Benchmark
    public int resolverDispatchOverhead(final ResolverState state) {
        int checksum = 0;
        final List<DocumentMutationResolverStrategy> strategies = state.profile.strategyChain();
        for (final DocumentMutationResolverStrategy strategy : strategies) {
            checksum += strategy.ordinal();
        }
        checksum += state.profile.fallbackStrategy().ordinal();
        return checksum;
    }

    /**
     * Measures exact-keyword fallback fan-out cost as active barrel count changes.
     *
     * @param state exact fallback fixture
     * @return live candidate count
     */
    @Benchmark
    public long exactKeywordFallbackByActiveBarrelCount(final ExactFallbackState state) {
        return scanExactKeyword(state.readers, state.hitKey, state.localDocIds, state.frequencies);
    }

    /**
     * Measures the control-flow cost of a strategy chain where the B2 local-key index is absent
     * and the resolver falls back to exact-keyword fan-out.
     *
     * @param state exact fallback fixture
     * @return live candidate count plus a deterministic fallback marker
     */
    @Benchmark
    public long strategyChainFirstStrategyMissThenExactFallback(final ExactFallbackState state) {
        long marker = 0L;
        if (state.profile.containsStrategy(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX)) {
            marker = 1L;
        }
        return marker + scanExactKeyword(state.readers, state.hitKey, state.localDocIds, state.frequencies);
    }

    /**
     * Measures B2 barrel-local document-key lookup hit throughput after the configured build policy
     * has materialized any required accelerator.
     *
     * @param state persistent document-key resolver fixture
     * @return candidate count
     */
    @Benchmark
    public int barrelLocalDocumentKeyLookupHit(final PersistentDocumentKeyState state) {
        final DocumentMutationResolution resolution = state.kernel.resolveDocumentKey(state.hitKey);
        return resolution.candidates().size();
    }

    /**
     * Measures B2 barrel-local document-key lookup miss throughput.
     *
     * @param state persistent document-key resolver fixture
     * @return candidate count
     */
    @Benchmark
    public int barrelLocalDocumentKeyLookupMiss(final PersistentDocumentKeyState state) {
        final DocumentMutationResolution resolution = state.kernel.resolveDocumentKey(state.missKey);
        return resolution.candidates().size();
    }

    /**
     * Measures lazy first-use materialization cost for one active keyed barrel.
     *
     * @param state per-invocation lazy resolver fixture
     * @return candidate count
     */
    @Benchmark
    public int lazyFirstUseDocumentKeyMaterialization(final LazyMaterializationState state) {
        final DocumentMutationResolution resolution = state.kernel.resolveDocumentKey(state.hitKey);
        return resolution.candidates().size();
    }

    private static long scanExactKeyword(
            final List<ResidentBarrelReader> readers,
            final FieldTermKey key,
            final int[] localDocIds,
            final int[] frequencies) {
        long liveCandidates = 0L;
        for (final ResidentBarrelReader reader : readers) {
            final LiveDocsView liveDocs = reader.liveDocs();
            final PostingCursor cursor = reader.lookup(key);
            int decoded = cursor.decodeNext(localDocIds, frequencies);
            while (decoded > 0) {
                for (int index = 0; index < decoded; index++) {
                    if (liveDocs.isLive(localDocIds[index])) {
                        liveCandidates++;
                    }
                }
                decoded = cursor.decodeNext(localDocIds, frequencies);
            }
        }
        return liveCandidates;
    }

    /**
     * Resolver profile fixture for dispatch overhead.
     */
    @State(Scope.Thread)
    public static class ResolverState {

        private DocumentMutationResolverProfile profile;

        /**
         * Builds the immutable profile once per trial.
         */
        @Setup(Level.Trial)
        public void setup() {
            this.profile = DocumentMutationResolverProfile.barrelLocalIndexWithExactKeywordFallback(
                    identityPolicy(),
                    new DocumentMutationExactKeywordFallback(ResidentLifecycleBenchmarkData.FIELD_ID, false),
                    DocumentMutationResolverProfile.DEFAULT_MAX_CANDIDATE_COUNT);
        }
    }

    /**
     * Exact-keyword fallback fixture with deterministic active barrel counts.
     */
    @State(Scope.Thread)
    public static class ExactFallbackState {

        /**
         * Number of active barrels scanned by exact fallback.
         */
        @Param({"1", "16", "64"})
        public int activeBarrelCount;

        private List<ResidentBarrelReader> readers;
        private FieldTermKey hitKey;
        private int[] localDocIds;
        private int[] frequencies;
        private DocumentMutationResolverProfile profile;

        /**
         * Builds deterministic resident readers once per trial.
         */
        @Setup(Level.Trial)
        public void setup() {
            final ResidentTankerKernel kernel = ResidentLifecycleBenchmarkData.populatedM2Kernel(
                    this.activeBarrelCount,
                    128,
                    "DENSE",
                    ResidentExactSearcher.DEFAULT_BATCH_SIZE);
            this.readers = ResidentLifecycleBenchmarkData.readersFromKernel(kernel);
            this.hitKey = ResidentLifecycleBenchmarkData.hitKey();
            this.localDocIds = new int[ResidentExactSearcher.DEFAULT_BATCH_SIZE];
            this.frequencies = new int[ResidentExactSearcher.DEFAULT_BATCH_SIZE];
            this.profile = DocumentMutationResolverProfile.barrelLocalIndexWithExactKeywordFallback(
                    identityPolicy(),
                    new DocumentMutationExactKeywordFallback(ResidentLifecycleBenchmarkData.FIELD_ID, false),
                    DocumentMutationResolverProfile.DEFAULT_MAX_CANDIDATE_COUNT);
        }
    }

    /**
     * Persistent document-key lookup fixture parameterized by eager and lazy build policies.
     */
    @State(Scope.Thread)
    public static class PersistentDocumentKeyState {

        /**
         * Document-key index build policy.
         */
        @Param({"EAGER_ON_BARREL_PUBLICATION", "LAZY_ON_FIRST_USE"})
        public ResidentDocumentKeyIndexBuildPolicy buildPolicy;

        private ResidentTankerKernel kernel;
        private DocumentKey hitKey;
        private DocumentKey missKey;

        /**
         * Builds one persistent keyed barrel and resolves once to materialize lazy indexes outside
         * the measured lookup method.
         *
         * @throws IOException if temporary persistent storage cannot be created
         */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.hitKey = documentKey("jmh-hit");
            this.missKey = documentKey("jmh-miss");
            this.kernel = persistentKernel(this.buildPolicy);
            this.kernel.applyMutations(List.of(new AddDocument(documentWithKey(0, this.hitKey))));
            this.kernel.resolveDocumentKey(this.hitKey);
        }
    }

    /**
     * Per-invocation fixture for lazy first-use materialization.
     */
    @State(Scope.Thread)
    public static class LazyMaterializationState {

        private ResidentTankerKernel kernel;
        private DocumentKey hitKey;

        /**
         * Builds one lazy persistent keyed barrel for each measured invocation.
         *
         * @throws IOException if temporary persistent storage cannot be created
         */
        @Setup(Level.Invocation)
        public void setup() throws IOException {
            this.hitKey = documentKey("jmh-lazy-hit");
            this.kernel = persistentKernel(ResidentDocumentKeyIndexBuildPolicy.LAZY_ON_FIRST_USE);
            this.kernel.applyMutations(List.of(new AddDocument(documentWithKey(0, this.hitKey))));
        }
    }

    private static ResidentTankerKernel persistentKernel(
            final ResidentDocumentKeyIndexBuildPolicy buildPolicy) throws IOException {
        final DocumentMutationResolverProfile profile = new DocumentMutationResolverProfile(
                identityPolicy(),
                List.of(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX),
                DocumentMutationResolverStrategy.NONE,
                false,
                null,
                DocumentMutationResolverProfile.DEFAULT_MAX_CANDIDATE_COUNT);
        return ResidentTankerKernel.openPersistent(
                Files.createTempDirectory("gdbs-jmh-doc-key-"),
                ResidentPersistentOpenOptions.defaults(
                        projectionPlan(),
                        new Fnv1aTermHashFunction(),
                        IngestProfile.defaultProfile(),
                        new ResidentBarrelConfig(1, 16, 16),
                        new SchemaSnapshot(0L, List.of(), List.of(), List.of()),
                        compatibility(),
                        profile,
                        buildPolicy));
    }

    private static StaticFieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                ResidentLifecycleBenchmarkData.FIELD_NAME,
                ResidentLifecycleBenchmarkData.FIELD_ID,
                ResidentLifecycleBenchmarkData.ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static ResidentPersistentCompatibilityMetadata compatibility() {
        return ResidentPersistentCompatibilityMetadata.of(
                "schema-empty-v1",
                "analyzer-baseline-v1",
                "fnv1a-128",
                0,
                "fnv1a-default",
                "projection-body-field-2-analyzer-3-v1",
                "ingest-default-v1+jmh-doc-key",
                "barrel-1-16-16");
    }

    private static DocumentInput documentWithKey(final int documentId, final DocumentKey key) {
        return DocumentInput.withDocumentKey(
                "doc-key-jmh-" + documentId,
                List.of(new DocumentField(
                        ResidentLifecycleBenchmarkData.FIELD_NAME,
                        ResidentLifecycleBenchmarkData.HIT_TERM.getBytes(StandardCharsets.UTF_8))),
                key);
    }

    private static DocumentKey documentKey(final String value) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        return DocumentKey.of(identityPolicy().keyPolicyId(), bytes, new TermHash(0L, value.hashCode()));
    }

    private static DocumentIdentityPolicy identityPolicy() {
        return DocumentIdentityPolicy.of(
                "resident-jmh-document-key-v1",
                DocumentKeyUniquenessPolicy.ALLOW_DUPLICATES,
                DocumentKeyCollisionPolicy.FAST_HASH_ONLY);
    }
}
