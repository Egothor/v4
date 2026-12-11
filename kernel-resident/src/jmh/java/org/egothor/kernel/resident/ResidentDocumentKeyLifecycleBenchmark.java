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
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentIdentityPolicy;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.identity.DocumentKeyCandidateFilterPolicy;
import org.egothor.kernel.api.identity.DocumentKeyCandidateFilterType;
import org.egothor.kernel.api.identity.DocumentKeyCollisionPolicy;
import org.egothor.kernel.api.identity.DocumentKeyUniquenessPolicy;
import org.egothor.kernel.api.identity.DocumentMutationExactKeywordFallback;
import org.egothor.kernel.api.identity.DocumentMutationResolverProfile;
import org.egothor.kernel.api.identity.DocumentMutationResolverStrategy;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentKeyAddOrUpdateResult;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.IndexingResult;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;

/**
 * JMH compile-time coverage for B3 document-key lifecycle paths.
 *
 * <p>The fixture uses small deterministic persistent indexes. It is intended to keep the B3 hot
 * paths present in benchmark sources and to compare relative costs in later tuning work; smoke
 * results from this fixture must not be treated as production evidence.</p>
 */
public class ResidentDocumentKeyLifecycleBenchmark {

    private static final String FIELD_NAME = "body";
    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = analyzerId("resident-document-key-lifecycle-benchmark");
    private static final AnalyzerId KEY_HASH_ANALYZER_ID = analyzerId("resident-document-key-lifecycle-hash");
    private static final int ACTIVE_BARRELS = 8;

    private static AnalyzerId analyzerId(final String name) {
        return new AnalyzerProfileDescriptor(
                name,
                FormatTokenizerDescriptor.plainText("gamma-g1", Map.of("fixture", name)),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS).analyzerId();
    }

    /**
     * Measures eager document-key delete publication after lookup indexes already exist.
     *
     * @param state benchmark state
     * @return deleted document count
     */
    @Benchmark
    public long deleteByKeyEager(final EagerDeleteState state) {
        return state.kernel.deleteByDocumentKey(state.targetKey);
    }

    /**
     * Measures lazy-policy delete publication through the configured exact-keyword fallback.
     *
     * @param state benchmark state
     * @return deleted document count
     */
    @Benchmark
    public long deleteByKeyLazyFallback(final LazyDeleteState state) {
        return state.kernel.deleteByDocumentKey(state.targetKey);
    }

    /**
     * Measures key-based update publication for a small replacement document.
     *
     * @param state benchmark state
     * @return indexing result
     */
    @Benchmark
    public IndexingResult updateByKeySmallDocument(final UpdateState state) {
        return state.kernel.updateByDocumentKey(state.targetKey, document("replacement", "replacement-term"));
    }

    /**
     * Measures one barrel-oriented add-or-update publication with keyed and unkeyed input.
     *
     * @param state benchmark state
     * @return add-or-update result
     */
    @Benchmark
    public DocumentKeyAddOrUpdateResult addOrUpdateByKeyMixedBarrel(final AddOrUpdateState state) {
        return state.kernel.addOrUpdateDocumentsByDocumentKey(state.documents);
    }

    /**
     * Measures resolver fan-out over a mixed keyed/unkeyed active-barrel set.
     *
     * @param state benchmark state
     * @return candidate count
     */
    @Benchmark
    public int resolveMixedKeyedAndUnkeyedBarrels(final MixedResolutionState state) {
        return state.kernel.resolveDocumentKey(state.targetKey).candidates().size();
    }

    /**
     * Measures filtered resolver fan-out over a mixed keyed/unkeyed active-barrel set.
     *
     * @param state benchmark state
     * @return candidate count
     */
    @Benchmark
    public int resolveFilteredMixedKeyedAndUnkeyedBarrels(final FilteredMixedResolutionState state) {
        return state.kernel.resolveDocumentKey(state.targetKey).candidates().size();
    }

    /**
     * Eager delete state.
     */
    @State(Scope.Thread)
    public static class EagerDeleteState extends BenchmarkState {

        /**
         * Creates a fresh eager persistent index for one delete invocation.
         *
         * @throws IOException if fixture storage cannot be created
         */
        @Setup(Level.Invocation)
        public void setup() throws IOException {
            open(false);
            addKeyedDocuments();
        }
    }

    /**
     * Lazy-policy fallback delete state.
     */
    @State(Scope.Thread)
    public static class LazyDeleteState extends BenchmarkState {

        /**
         * Creates a fresh lazy persistent index for one fallback delete invocation.
         *
         * @throws IOException if fixture storage cannot be created
         */
        @Setup(Level.Invocation)
        public void setup() throws IOException {
            open(true);
            addKeyedDocuments();
        }
    }

    /**
     * Update state.
     */
    @State(Scope.Thread)
    public static class UpdateState extends BenchmarkState {

        /**
         * Creates a fresh eager persistent index for one update invocation.
         *
         * @throws IOException if fixture storage cannot be created
         */
        @Setup(Level.Invocation)
        public void setup() throws IOException {
            open(false);
            addKeyedDocuments();
        }
    }

    /**
     * Barrel-oriented add-or-update state.
     */
    @State(Scope.Thread)
    public static class AddOrUpdateState extends BenchmarkState {

        List<DocumentInput> documents;

        /**
         * Creates a fresh eager persistent index and a mixed update/add input set.
         *
         * @throws IOException if fixture storage cannot be created
         */
        @Setup(Level.Invocation)
        public void setup() throws IOException {
            open(false);
            addKeyedDocuments();
            this.documents = List.of(
                    documentWithKey("bulk-0", "bulk-replacement", this.targetKey),
                    documentWithKey("bulk-1", "bulk-keyed-new", documentKey("bulk-keyed-new")),
                    document("bulk-2", "bulk-unkeyed"));
        }
    }

    /**
     * Mixed keyed/unkeyed resolver state.
     */
    @State(Scope.Thread)
    public static class MixedResolutionState extends BenchmarkState {

        /**
         * Creates a mixed active-barrel set for resolver fan-out measurement.
         *
         * @throws IOException if fixture storage cannot be created
         */
        @Setup(Level.Invocation)
        public void setup() throws IOException {
            open(false);
            for (int index = 0; index < ACTIVE_BARRELS; index++) {
                if ((index & 1) == 0) {
                    this.kernel.applyMutations(List.of(new AddDocument(document("unkeyed-" + index, "unkeyed"))));
                } else {
                    final DocumentKey key = index == ACTIVE_BARRELS - 1
                            ? this.targetKey
                            : documentKey("mixed-key-" + index);
                    this.kernel.applyMutations(List.of(new AddDocument(
                            documentWithKey("keyed-" + index, "keyed", key))));
                }
            }
        }
    }

    /**
     * Filtered mixed keyed/unkeyed resolver state.
     */
    @State(Scope.Thread)
    public static class FilteredMixedResolutionState extends BenchmarkState {

        /**
         * Creates a mixed active-barrel set using eager blocked Bloom candidate filters.
         *
         * @throws IOException if fixture storage cannot be created
         */
        @Setup(Level.Invocation)
        public void setup() throws IOException {
            open(false, filteredResolverProfile(DocumentKeyCandidateFilterPolicy.STATIC_EAGER));
            for (int index = 0; index < ACTIVE_BARRELS; index++) {
                if ((index & 1) == 0) {
                    this.kernel.applyMutations(List.of(new AddDocument(document("unkeyed-" + index, "unkeyed"))));
                } else {
                    final DocumentKey key = index == ACTIVE_BARRELS - 1
                            ? this.targetKey
                            : documentKey("filtered-mixed-key-" + index);
                    this.kernel.applyMutations(List.of(new AddDocument(
                            documentWithKey("keyed-" + index, "keyed", key))));
                }
            }
        }
    }

    /**
     * Shared persistent fixture state.
     */
    @State(Scope.Thread)
    public static class BenchmarkState {

        ResidentTankerKernel kernel;
        DocumentKey targetKey;
        private Path directory;

        void open(final boolean lazy) throws IOException {
            open(lazy, resolverProfile());
        }

        void open(final boolean lazy, final DocumentMutationResolverProfile resolverProfile) throws IOException {
            this.directory = Files.createTempDirectory("gdbs-b3-key-benchmark");
            this.targetKey = lazy
                    ? fallbackDocumentKey("term-" + (ACTIVE_BARRELS - 1))
                    : documentKey("target-key");
            final ResidentPersistentOpenOptions options = lazy
                    ? ResidentPersistentOpenOptions.defaults(
                            projectionPlan(),
                            hash(),
                            IngestProfile.defaultProfile(),
                            barrelConfig(),
                            schema(),
                            compatibility(),
                            resolverProfile,
                            ResidentDocumentKeyIndexBuildPolicy.LAZY_ON_FIRST_USE)
                    : ResidentPersistentOpenOptions.defaults(
                            projectionPlan(),
                            hash(),
                            IngestProfile.defaultProfile(),
                            barrelConfig(),
                            schema(),
                            compatibility(),
                            resolverProfile);
            this.kernel = ResidentTankerKernel.openPersistent(this.directory, options);
        }

        void addKeyedDocuments() {
            for (int index = 0; index < ACTIVE_BARRELS; index++) {
                final DocumentKey key = index == ACTIVE_BARRELS - 1
                        ? this.targetKey
                        : documentKey("key-" + index);
                this.kernel.applyMutations(List.of(new AddDocument(
                        documentWithKey("doc-" + index, "term-" + index, key))));
            }
        }

        /**
         * Closes the kernel and removes temporary fixture storage.
         *
         * @throws IOException if fixture storage cannot be removed
         */
        @TearDown(Level.Invocation)
        public void tearDown() throws IOException {
            if (this.kernel != null) {
                this.kernel.close();
            }
            if (this.directory != null && Files.exists(this.directory)) {
                try (Stream<Path> paths = Files.walk(this.directory)) {
                    final List<Path> ordered = paths.sorted(Comparator.reverseOrder()).toList();
                    for (final Path path : ordered) {
                        Files.deleteIfExists(path);
                    }
                }
            }
        }
    }

    private static ResidentPersistentCompatibilityMetadata compatibility() {
        return ResidentPersistentCompatibilityMetadata.of(
                "schema-empty-v1",
                "analyzer-baseline-v1",
                "fnv1a-128",
                0,
                "fnv1a-default",
                "projection-body-field-2-analyzer-3-v1",
                "ingest-default-v1",
                "barrel-16-128-64");
    }

    private static DocumentMutationResolverProfile resolverProfile() {
        return DocumentMutationResolverProfile.barrelLocalIndexWithExactKeywordFallback(
                DocumentIdentityPolicy.of(
                        "resident-benchmark-key-policy-v1",
                        DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED,
                        DocumentKeyCollisionPolicy.FAST_HASH_ONLY),
                new DocumentMutationExactKeywordFallback(FIELD_ID, false),
                16);
    }

    private static DocumentMutationResolverProfile filteredResolverProfile(
            final DocumentKeyCandidateFilterPolicy filterPolicy) {
        return new DocumentMutationResolverProfile(
                DocumentIdentityPolicy.of(
                        "resident-benchmark-key-policy-v1",
                        DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED,
                        DocumentKeyCollisionPolicy.FAST_HASH_ONLY),
                List.of(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP),
                DocumentMutationResolverStrategy.NONE,
                false,
                null,
                16,
                DocumentKeyCandidateFilterType.BLOCKED_BLOOM,
                filterPolicy);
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

    private static Fnv1aTermHashFunction hash() {
        return new Fnv1aTermHashFunction();
    }

    private static ResidentBarrelConfig barrelConfig() {
        return new ResidentBarrelConfig(16, 128, 64);
    }

    private static SchemaSnapshot schema() {
        return new SchemaSnapshot(0L, List.of(), List.of(), List.of());
    }

    private static DocumentInput document(final String externalId, final String body) {
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(new DocumentField(FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private static DocumentInput documentWithKey(
            final String externalId,
            final String body,
            final DocumentKey key) {
        return DocumentInput.withDocumentKey(
                externalId,
                List.of(new DocumentField(FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                key);
    }

    private static DocumentKey documentKey(final String value) {
        final byte[] normalized = value.getBytes(StandardCharsets.UTF_8);
        final DocumentIdentityPolicy identityPolicy = resolverProfile().identityPolicy();
        final byte[] preimage = DocumentKey.copyHashPreimageBytes(identityPolicy.keyPolicyId(), normalized);
        final TermHash keyHash = hash().hash(KEY_HASH_ANALYZER_ID, preimage, 0, preimage.length);
        return DocumentKey.of(identityPolicy.keyPolicyId(), normalized, keyHash);
    }

    private static DocumentKey fallbackDocumentKey(final String indexedTerm) {
        final byte[] normalized = indexedTerm.getBytes(StandardCharsets.UTF_8);
        final DocumentIdentityPolicy identityPolicy = resolverProfile().identityPolicy();
        final TermHash keyHash = hash().hash(ANALYZER_ID, normalized, 0, normalized.length);
        return DocumentKey.of(identityPolicy.keyPolicyId(), normalized, keyHash);
    }
}
