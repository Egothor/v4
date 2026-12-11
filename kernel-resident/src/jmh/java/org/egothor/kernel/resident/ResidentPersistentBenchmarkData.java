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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DeleteByQuery;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.UpdateDocument;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.DroppedTokenPolicy;
import org.egothor.kernel.ingest.FieldLengthPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;

/**
 * Deterministic persistent resident fixtures shared by M4 persistent JMH benchmarks.
 *
 * <p>Legacy fixture paths use public persistent facade APIs to create storage roots. The selected
 * B9j profile-shaped fixture uses package-private bridge support to publish an already-shaped root
 * during trial setup, then relies on ordinary persistent reopen validation. This helper does not
 * inspect persistent file formats and it does not provide storage/validation attribution; those
 * costs are reserved for dedicated internal benchmarks.</p>
 */
final class ResidentPersistentBenchmarkData {

    private ResidentPersistentBenchmarkData() {
    }

    static Path createRoot(final String label) throws IOException {
        return Files.createTempDirectory("gdbs-m4-jmh-a-" + label + "-");
    }

    static ResidentPersistentOpenOptions options(final int batchSize, final int termCardinality) {
        return new ResidentPersistentOpenOptions(
                projectionPlan(),
                new Fnv1aTermHashFunction(),
                ingestProfile(termCardinality),
                barrelConfig(termCardinality),
                new SchemaSnapshot(0L, List.of(), List.of(), List.of()),
                compatibility(),
                batchSize,
                ResidentPersistentResourceLimits.defaults());
    }

    static ResidentTankerKernel openPersistent(
            final Path root,
            final int batchSize,
            final int termCardinality) throws IOException {
        return ResidentTankerKernel.openPersistent(root, options(batchSize, termCardinality));
    }

    static ResidentTankerKernel openB9ProfilePersistent(
            final Path root,
            final ResidentB9WorkloadProfiles.ProfileId profileId,
            final int batchSize) throws IOException {
        return ResidentTankerKernel.openPersistent(
                root,
                ResidentB9PersistentProfileFixture.options(profileId, batchSize));
    }

    static ResidentTankerKernel seededKernel(
            final Path root,
            final int activeBarrelCount,
            final int termCardinality,
            final String hitDensity,
            final int batchSize) throws IOException {
        final ResidentTankerKernel kernel = openPersistent(root, batchSize, termCardinality);
        if (activeBarrelCount > 0) {
            kernel.applyMutations(ResidentLifecycleBenchmarkData.addMutations(
                    0,
                    activeBarrelCount,
                    termCardinality,
                    hitDensity));
        }
        return kernel;
    }

    static void prepareSeededRoot(
            final Path root,
            final int activeBarrelCount,
            final int termCardinality,
            final String hitDensity,
            final int batchSize) throws IOException {
        try (ResidentTankerKernel kernel = seededKernel(root, activeBarrelCount, termCardinality, hitDensity, batchSize)) {
            kernel.commit();
        }
    }

    static void prepareB9ProfileRoot(
            final Path root,
            final ResidentB9WorkloadProfiles.ProfileId profileId,
            final int batchSize) throws IOException {
        ResidentB9PersistentProfileFixture.preparePersistentRoot(root, profileId, batchSize);
    }

    static void prepareDeletedRoot(
            final Path root,
            final int activeBarrelCount,
            final int termCardinality,
            final int batchSize) throws IOException {
        try (ResidentTankerKernel kernel = seededKernel(root, activeBarrelCount, termCardinality, "DENSE", batchSize)) {
            final long deleted = kernel.deleteByQuery(new ExactTermQuery(ResidentLifecycleBenchmarkData.sparseDeleteKey()));
            if (deleted <= 0L) {
                throw new IllegalStateException("Persistent delete benchmark fixture produced no deleted documents.");
            }
        }
    }

    static void prepareMixedRoot(
            final Path root,
            final int activeBarrelCount,
            final int termCardinality,
            final int batchSize) throws IOException {
        try (ResidentTankerKernel kernel = seededKernel(root, activeBarrelCount, termCardinality, "DENSE", batchSize)) {
            kernel.applyMutations(mixedMutations(activeBarrelCount + 10_000, 1, termCardinality));
        }
    }

    static List<DocumentMutation> addMutations(
            final int firstDocumentId,
            final int count,
            final int termCardinality) {
        return ResidentLifecycleBenchmarkData.addMutations(firstDocumentId, count, termCardinality, "DENSE");
    }

    static List<DocumentMutation> updateMutations(
            final int firstDocumentId,
            final int count,
            final int termCardinality) {
        return ResidentLifecycleBenchmarkData.updateMutations(
                firstDocumentId,
                count,
                termCardinality,
                ResidentLifecycleBenchmarkData.hitKey());
    }

    static List<DocumentMutation> mixedMutations(
            final int firstDocumentId,
            final int count,
            final int termCardinality) {
        final ArrayList<DocumentMutation> mutations = new ArrayList<>(count + 2);
        mutations.add(new DeleteByQuery(new ExactTermQuery(ResidentLifecycleBenchmarkData.sparseDeleteKey())));
        mutations.add(new AddDocument(ResidentLifecycleBenchmarkData.document(
                firstDocumentId,
                termCardinality,
                "DENSE",
                1)));
        for (int index = 0; index < count; index++) {
            mutations.add(new UpdateDocument(
                    new ExactTermQuery(ResidentLifecycleBenchmarkData.hitKey()),
                    ResidentLifecycleBenchmarkData.document(
                            firstDocumentId + index + 1,
                            termCardinality,
                            "DENSE",
                            1)));
        }
        return List.copyOf(mutations);
    }

    static SearchRequest hitRequest(final int topK) {
        return ResidentLifecycleBenchmarkData.hitRequest(topK);
    }

    static SearchRequest missRequest(final int topK) {
        return ResidentLifecycleBenchmarkData.missRequest(topK);
    }

    static SearchRequest sparseDeleteRequest(final int topK) {
        return new SearchRequest(new ExactTermQuery(ResidentLifecycleBenchmarkData.sparseDeleteKey()), topK);
    }

    static SearchRequest b9ExactCommonRequest(final int topK) {
        return ResidentB9PersistentProfileFixture.exactCommonRequest(topK);
    }

    static FieldTermKey hitKey() {
        return ResidentLifecycleBenchmarkData.hitKey();
    }

    static FieldTermKey missKey() {
        return ResidentLifecycleBenchmarkData.missKey();
    }

    static void deleteRecursively(final Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        final List<Path> paths;
        try (Stream<Path> stream = Files.walk(root)) {
            paths = stream.sorted(Comparator.reverseOrder()).toList();
        }
        for (Path path : paths) {
            Files.deleteIfExists(path);
        }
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

    private static IngestProfile ingestProfile(final int termCardinality) {
        return new IngestProfile(
                32,
                Math.max(1024, termCardinality * 16),
                8,
                1023,
                DroppedTokenPolicy.REMOVE_POSITION,
                FieldLengthPolicy.ACCEPTED_POSITIONS_ONLY);
    }

    private static ResidentBarrelConfig barrelConfig(final int termCardinality) {
        return new ResidentBarrelConfig(1, 16L, Math.max(16, termCardinality + 8));
    }

    private static ResidentPersistentCompatibilityMetadata compatibility() {
        return ResidentPersistentCompatibilityMetadata.of(
                "jmh-schema-v1",
                "identity-analyzer-v1",
                "fnv1a-default",
                1,
                "default-config",
                "static-body-field-v1",
                "jmh-ingest-v1",
                "one-doc-barrel-v1");
    }
}
