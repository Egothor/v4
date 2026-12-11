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
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.manifest.BarrelDescriptor;
import org.egothor.kernel.api.manifest.ManifestGeneration;
import org.egothor.kernel.api.manifest.ManifestSnapshot;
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
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeBarrel;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeBridge;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeEncodedPublicationEntry;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeState;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;

/**
 * Internal B9 profile fixture builder for persistent warm-cache benchmark sources.
 *
 * <p>The helper constructs already-shaped persistent roots for selected B9 benchmark profiles. It
 * is not a public API and does not change normal persistent add publication behavior. Fixture
 * roots are published through the existing persistent facade bridge so ordinary
 * {@code CURRENT -> manifest -> files} reopen validation still applies.</p>
 */
final class ResidentB9PersistentProfileFixture {

    private static final long BARREL_GENERATION = 0L;
    private static final long INITIAL_MANIFEST_GENERATION = 0L;
    private static final long EMPTY_BASE_GENERATION = -1L;
    private static final int B9_PAGE_TARGET_BYTES = 128;
    private static final int TERM_HASH_FUNCTION_VERSION = 0;
    private static final ResidentSkipDirectoryProfile B9_SKIP_DIRECTORY_PROFILE =
            ResidentSkipDirectoryProfile.of(4);

    private ResidentB9PersistentProfileFixture() {
    }

    static ResidentPersistentOpenOptions options(
            final ResidentB9WorkloadProfiles.ProfileId profileId,
            final int batchSize) {
        return options(ResidentB9WorkloadProfiles.profile(profileId), batchSize);
    }

    static ResidentPersistentOpenOptions options(
            final ResidentB9WorkloadProfiles.WorkloadProfile profile,
            final int batchSize) {
        Objects.requireNonNull(profile, "profile");
        return new ResidentPersistentOpenOptions(
                projectionPlan(profile),
                new Fnv1aTermHashFunction(),
                ingestProfile(profile),
                barrelConfig(profile),
                schemaSnapshot(),
                compatibility(profile),
                batchSize,
                ResidentPersistentResourceLimits.defaults())
                .withSkipDirectoryProfile(B9_SKIP_DIRECTORY_PROFILE);
    }

    static ResidentPersistentFacadeState preparePersistentRoot(
            final Path root,
            final ResidentB9WorkloadProfiles.ProfileId profileId,
            final int batchSize) throws IOException {
        Objects.requireNonNull(root, "root");
        final ResidentB9WorkloadProfiles.WorkloadProfile profile = ResidentB9WorkloadProfiles.profile(profileId);
        final ResidentB9WorkloadProfiles.GeneratedCorpus corpus = ResidentB9WorkloadProfiles.generate(profile);
        final List<DocumentInput> documents = corpus.documents();
        requireExactProfileShape(profile, documents.size());
        final ResidentPersistentOpenOptions options = options(profile, batchSize);
        final ArrayList<ResidentPersistentFacadeEncodedPublicationEntry> entries =
                new ArrayList<>(profile.activeBarrelCountTarget());
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                options.projectionPlan(),
                options.termHashFunction(),
                options.ingestProfile());
        long barrelId = 0L;
        for (int offset = 0; offset < documents.size(); offset += profile.docsPerBarrel()) {
            final int endExclusive = offset + profile.docsPerBarrel();
            final ResidentEncodedPostingIndex postingIndex = postingIndex(
                    compiler,
                    options.barrelConfig(),
                    options.schemaSnapshot(),
                    documents,
                    offset,
                    endExclusive);
            entries.add(new ResidentPersistentFacadeEncodedPublicationEntry(
                    barrelId,
                    BARREL_GENERATION,
                    postingIndex,
                    new AllLiveDocs(profile.docsPerBarrel()),
                    true,
                    false));
            barrelId++;
        }
        if (entries.size() != profile.activeBarrelCountTarget()) {
            throw new IllegalStateException("Unexpected B9 profile fixture barrel count: " + entries.size());
        }
        final ResidentPersistentFacadeState published = ResidentPersistentFacadeBridge.publishEncodedBarrels(
                root,
                INITIAL_MANIFEST_GENERATION,
                EMPTY_BASE_GENERATION,
                barrelId,
                List.copyOf(entries),
                options.resourceLimits().toInternalBounds(options.batchSize()),
                options.compatibilityMetadata(),
                options.g5DocIdCodecProfile(),
                options.skipDirectoryProfile(),
                options.g5PositionProfile(),
                requiresFieldTermLookupSidecars(profile));
        requireSidecarShape(root, manifestSnapshot(published, options.schemaSnapshot()), profile);
        return published;
    }

    static SearchRequest exactCommonRequest(final int topK) {
        final byte[] bytes = ResidentB9WorkloadProfiles.EXACT_COMMON_TERM.getBytes(StandardCharsets.UTF_8);
        final TermHash hash = new Fnv1aTermHashFunction().hash(
                ResidentB9WorkloadProfiles.ANALYZER,
                bytes,
                0,
                bytes.length);
        return new SearchRequest(new ExactTermQuery(
                FieldTermKey.of(ResidentB9WorkloadProfiles.BODY_FIELD_ID, hash)), topK);
    }

    static void requireManifestShape(
            final ManifestSnapshot manifest,
            final ResidentB9WorkloadProfiles.WorkloadProfile profile) {
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(profile, "profile");
        final List<BarrelDescriptor> activeBarrels = manifest.activeBarrels();
        if (activeBarrels.size() != profile.activeBarrelCountTarget()) {
            throw new IllegalStateException("Unexpected B9 profile active barrel count: " + activeBarrels.size());
        }
        int liveDocuments = 0;
        for (final BarrelDescriptor barrel : activeBarrels) {
            if (barrel.liveDocumentCount() != profile.docsPerBarrel()) {
                throw new IllegalStateException("Unexpected B9 profile barrel " + barrel.barrelId()
                        + " live document count: " + barrel.liveDocumentCount());
            }
            if (barrel.deletedDocumentCount() != 0) {
                throw new IllegalStateException("Unexpected B9 profile barrel " + barrel.barrelId()
                        + " deleted document count: " + barrel.deletedDocumentCount());
            }
            liveDocuments += barrel.liveDocumentCount();
        }
        if (liveDocuments != profile.documentCount()) {
            throw new IllegalStateException("Unexpected B9 profile live document total: " + liveDocuments);
        }
    }

    static void requireSidecarShape(
            final Path root,
            final ManifestSnapshot manifest,
            final ResidentB9WorkloadProfiles.WorkloadProfile profile) throws IOException {
        Objects.requireNonNull(root, "root");
        requireManifestShape(manifest, profile);
        if (requiresFieldTermLookupSidecars(profile)) {
            final int fieldTermLookupCount = rootFileNamesEndingWith(root, ".gdbftk").size();
            if (fieldTermLookupCount != profile.activeBarrelCountTarget()) {
                throw new IllegalStateException("Unexpected B9 profile .gdbftk sidecar count: "
                        + fieldTermLookupCount);
            }
        }
        if (requiresSkipDirectorySidecars(profile)) {
            final Set<String> rootSkipFiles = rootSkipDirectoryFileNames(root);
            final Set<String> manifestSkipFiles = manifestSkipDirectoryFileNames(manifest);
            final int skipFileCount = rootSkipFiles.size();
            final int manifestSkipReferenceCount = manifestSkipFiles.size();
            final int expectedSkipFileCount =
                    Math.multiplyExact(profile.activeBarrelCountTarget(), B9_SKIP_DIRECTORY_PROFILE.levelCount());
            if (skipFileCount != expectedSkipFileCount) {
                throw new IllegalStateException("Unexpected B9 profile .gdbsk sidecar count: " + skipFileCount);
            }
            if (manifestSkipReferenceCount != expectedSkipFileCount) {
                throw new IllegalStateException("Unexpected B9 profile manifest .gdbsk reference count: "
                        + manifestSkipReferenceCount);
            }
            if (!rootSkipFiles.equals(manifestSkipFiles)) {
                throw new IllegalStateException("B9 profile .gdbsk sidecar files must match manifest references.");
            }
        }
    }

    private static ResidentEncodedPostingIndex postingIndex(
            final DocumentIngestCompiler compiler,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final List<DocumentInput> documents,
            final int startInclusive,
            final int endExclusive) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(barrelConfig);
        for (int index = startInclusive; index < endExclusive; index++) {
            final BarrelAddResult result = assembler.tryAdd(compiler.compile(documents.get(index)));
            if (result.status() != BarrelAddStatus.ADDED) {
                throw new IllegalArgumentException("B9 profile document does not fit the target fixture barrel.");
            }
        }
        final int expectedDocumentCount = endExclusive - startInclusive;
        if (assembler.localDocumentCount() != expectedDocumentCount) {
            throw new IllegalStateException("Unexpected B9 fixture local document count: "
                    + assembler.localDocumentCount());
        }
        final ResidentBarrel barrel = assembler.seal();
        return ResidentEncodedPostingIndex.build(barrel, B9_PAGE_TARGET_BYTES, schemaSnapshot);
    }

    private static void requireExactProfileShape(
            final ResidentB9WorkloadProfiles.WorkloadProfile profile,
            final int generatedDocumentCount) {
        if (profile.documentCount() != generatedDocumentCount) {
            throw new IllegalStateException("Generated B9 profile document count mismatch: " + generatedDocumentCount);
        }
        if (profile.documentCount() != profile.activeBarrelCountTarget() * profile.docsPerBarrel()) {
            throw new IllegalStateException("B9 profile must divide evenly into active barrels.");
        }
    }

    private static boolean requiresFieldTermLookupSidecars(
            final ResidentB9WorkloadProfiles.WorkloadProfile profile) {
        return profile.storageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.FIELD_TERM_LOOKUP);
    }

    private static boolean requiresSkipDirectorySidecars(
            final ResidentB9WorkloadProfiles.WorkloadProfile profile) {
        return profile.storageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.SKIP_DIRECTORY);
    }

    private static Set<String> rootFileNamesEndingWith(final Path root, final String suffix) throws IOException {
        final HashSet<String> names = new HashSet<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(root)) {
            for (final Path path : stream) {
                final String fileName = path.getFileName().toString();
                if (fileName.endsWith(suffix) && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    names.add(fileName);
                }
            }
        }
        return Set.copyOf(names);
    }

    private static Set<String> rootSkipDirectoryFileNames(final Path root) throws IOException {
        final HashSet<String> names = new HashSet<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(root)) {
            for (final Path path : stream) {
                final String fileName = path.getFileName().toString();
                if (isSkipDirectoryFileName(fileName) && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    names.add(fileName);
                }
            }
        }
        return Set.copyOf(names);
    }

    private static Set<String> manifestSkipDirectoryFileNames(final ManifestSnapshot manifest) {
        final HashSet<String> names = new HashSet<>();
        for (final BarrelDescriptor barrel : manifest.activeBarrels()) {
            for (final Path file : barrel.fileSet().files()) {
                final String fileName = file.getFileName().toString();
                if (isSkipDirectoryFileName(fileName)) {
                    names.add(fileName);
                }
            }
        }
        return Set.copyOf(names);
    }

    private static boolean isSkipDirectoryFileName(final String fileName) {
        final String marker = ".gdbsk";
        final int markerOffset = fileName.lastIndexOf(marker);
        if (markerOffset < 0) {
            return false;
        }
        final int levelOffset = markerOffset + marker.length();
        if (levelOffset >= fileName.length()) {
            return false;
        }
        for (int index = levelOffset; index < fileName.length(); index++) {
            if (!Character.isDigit(fileName.charAt(index))) {
                return false;
            }
        }
        return true;
    }

    private static ManifestSnapshot manifestSnapshot(
            final ResidentPersistentFacadeState state,
            final SchemaSnapshot schemaSnapshot) {
        final ArrayList<BarrelDescriptor> descriptors = new ArrayList<>(state.activeBarrels().size());
        for (final ResidentPersistentFacadeBarrel barrel : state.activeBarrels()) {
            descriptors.add(new BarrelDescriptor(
                    barrel.barrelId(),
                    barrel.barrelGeneration(),
                    barrel.liveCount(),
                    barrel.deletedCount(),
                    barrel.fileSet()));
        }
        return new ManifestSnapshot(
                new ManifestGeneration(state.manifestGeneration()),
                schemaSnapshot,
                descriptors);
    }

    private static StaticFieldProjectionPlan projectionPlan(
            final ResidentB9WorkloadProfiles.WorkloadProfile profile) {
        final ArrayList<FieldProjection> projections = new ArrayList<>(profile.fields().size());
        for (ResidentB9WorkloadProfiles.FieldDefinition field : profile.fields()) {
            projections.add(new FieldProjection(
                    field.fieldName(),
                    field.fieldId(),
                    field.analyzerId(),
                    0,
                    AcceptAllTokenAdmissionPolicy.INSTANCE,
                    IdentityVariantProducer.INSTANCE));
        }
        return new StaticFieldProjectionPlan(projections);
    }

    private static IngestProfile ingestProfile(final ResidentB9WorkloadProfiles.WorkloadProfile profile) {
        return new IngestProfile(
                Math.max(32, profile.termDistribution().averageTermsPerDocument()),
                Math.max(1024, profile.termDistribution().termCardinality() * 16),
                8,
                1023,
                DroppedTokenPolicy.REMOVE_POSITION,
                FieldLengthPolicy.ACCEPTED_POSITIONS_ONLY);
    }

    private static ResidentBarrelConfig barrelConfig(final ResidentB9WorkloadProfiles.WorkloadProfile profile) {
        final long maxOccurrences = Math.max(
                1024L,
                (long) profile.docsPerBarrel() * (long) profile.termDistribution().averageTermsPerDocument() * 4L);
        return new ResidentBarrelConfig(
                profile.docsPerBarrel(),
                maxOccurrences,
                Math.max(64, profile.termDistribution().termCardinality() + 1024));
    }

    private static SchemaSnapshot schemaSnapshot() {
        return new SchemaSnapshot(0L, List.of(), List.of(), List.of());
    }

    private static ResidentPersistentCompatibilityMetadata compatibility(
            final ResidentB9WorkloadProfiles.WorkloadProfile profile) {
        return ResidentPersistentCompatibilityMetadata.of(
                "b9-" + profile.profileId().name().toLowerCase(Locale.ROOT) + "-schema-v1",
                "b9-workload-analyzer-" + profile.profileVersion(),
                "fnv1a-128",
                TERM_HASH_FUNCTION_VERSION,
                "fnv1a-default",
                "b9-" + profile.profileId().name().toLowerCase(Locale.ROOT) + "-projection-v1",
                "b9-" + profile.termDistribution().modelId() + "-ingest-v1",
                "b9-docs-per-barrel-" + profile.docsPerBarrel()
                        + "-page-target-" + B9_PAGE_TARGET_BYTES + "-v1");
    }

    private record AllLiveDocs(int maxDoc) implements LiveDocsView {

        private AllLiveDocs {
            if (maxDoc < 0) {
                throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
            }
        }

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IllegalArgumentException("localDocId is outside the live-doc range: " + localDocId);
            }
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
}
