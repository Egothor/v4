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
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.storage.BarrelFileSet;
import org.egothor.kernel.api.term.TermHashFunction;
import org.egothor.kernel.ingest.FieldProjectionPlan;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.resident.ResidentPersistentCleanupOptions;
import org.egothor.kernel.resident.ResidentPersistentCleanupResult;
import org.egothor.kernel.resident.ResidentDiagnosticsSnapshot;
import org.egothor.kernel.resident.ResidentG5PositionMixedStorageMode;
import org.egothor.kernel.resident.ResidentDocumentKeyIndexBuildPolicy;
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.ResidentPersistentCompatibilityMetadata;
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyCandidateFilter;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;

/**
 * Internal bridge between the resident facade package and persistent generation-pointer storage.
 *
 * <p>The bridge is intentionally narrow. It exposes reopened encoded posting indexes, liveDocs
 * views, and durable file metadata needed to build resident manifest state later, while keeping
 * the persistent file-format records and publication implementation inside the non-exported
 * persistence package.</p>
 *
 * <p><strong>Publication model:</strong> M4d1 uses the existing {@code GENERATION_POINTER}
 * implementation. Stale-base validation occurs under {@code WRITE.lock}. Readers reopen exactly
 * {@code CURRENT -> manifest -> referenced .gdbb/.gdbld}; they do not scan for highest generation
 * and do not fall back to older manifests.</p>
 *
 * <p><strong>Resource model:</strong> all barrel payloads and liveDocs are eagerly loaded into heap
 * memory. The supplied resource bounds are checked before large allocation. This bridge does not
 * run cleanup during reopen and does not implement mmap, aligned storage, storage SPI, or public
 * persistent open APIs.</p>
 */
public final class ResidentPersistentFacadeBridge {

    private ResidentPersistentFacadeBridge() {
    }

    /**
     * Reopens the active persistent resident state selected by {@code CURRENT}.
     *
     * @param storageRoot storage directory containing {@code CURRENT}, manifest, barrel, and
     *        liveDocs files
     * @param bounds resource limits applied before eager heap loading
     * @return reopened persistent facade state
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if an argument is {@code null}
     */
    public static ResidentPersistentFacadeState reopen(
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(bounds, "bounds");
        return toFacadeState(ResidentPersistentManifestPublication.reopen(storageRoot, bounds), bounds);
    }

    /**
     * Reopens the active persistent resident state and validates metadata-bearing manifests against
     * caller-supplied compatibility metadata.
     *
     * @param storageRoot storage directory containing {@code CURRENT}, manifest, barrel, and
     *        liveDocs files
     * @param bounds resource limits applied before eager heap loading
     * @param compatibilityMetadata expected compatibility metadata for non-legacy manifests
     * @return reopened persistent facade state
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if an argument is {@code null}
     */
    public static ResidentPersistentFacadeState reopen(
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(compatibilityMetadata, "compatibilityMetadata");
        return toFacadeState(
                ResidentPersistentManifestPublication.reopen(storageRoot, bounds, compatibilityMetadata),
                bounds);
    }

    /**
     * Runs explicit resident persistent cleanup as maintenance.
     *
     * <p>The cleanup pass follows {@code CURRENT} to determine the current generation and deletes
     * only files that can be classified as obsolete or stale resident artifacts. It does not
     * publish a manifest, rewrite {@code CURRENT}, repair persistent files, or change logical
     * index state.</p>
     *
     * @param storageRoot storage directory containing resident persistent files
     * @param bounds resource limits used when reading retained manifests
     * @param options cleanup policy
     * @param logger guarded JUL logger for unknown-file diagnostics
     * @return immutable cleanup result
     * @throws IOException if filesystem access fails
     */
    public static ResidentPersistentCleanupResult cleanupPersistentStorage(
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCleanupOptions options,
            final Logger logger) throws IOException {
        return ResidentPersistentCleanup.cleanup(storageRoot, bounds, options, logger);
    }

    /**
     * Writes one immutable encoded barrel file for later manifest publication.
     *
     * <p>This helper is internal bridge preparation for facade integration. It writes only a
     * compact encoded {@code .gdbb} file and does not publish a manifest, write liveDocs, write a
     * companion {@code .gdbpos} artifact, update {@code CURRENT}, clean obsolete files, or expose
     * public persistent open behavior. Positional posting indexes must use the manifest publication
     * path so that the primary barrel and positions artifact are published as a consistent pair.</p>
     *
     * @param storageRoot storage directory
     * @param barrelId barrel identifier
     * @param barrelGeneration barrel generation
     * @param postingIndex immutable encoded posting index to persist
     * @return path to the written barrel file
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if {@code storageRoot} or {@code postingIndex} is {@code null}
     */
    public static Path writeEncodedBarrel(
            final Path storageRoot,
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(postingIndex, "postingIndex");
        if (postingIndex.hasPositionalEvidence()) {
            throw new IllegalArgumentException(
                    "Standalone encoded-barrel writing cannot publish G5 positional evidence; "
                            + "use manifest publication for .gdbb + .gdbpos pairs.");
        }
        return ResidentPersistentBarrelWriter.write(storageRoot, barrelId, barrelGeneration, postingIndex);
    }

    /**
     * Publishes a new manifest generation using the default robust generation-pointer policy.
     *
     * <p>The call requires {@code baseGeneration} to match the current generation under
     * {@code WRITE.lock}. Empty initialization requires {@code baseGeneration == -1} and
     * {@code manifestGeneration == 0}. The method returns the validated reopened state after
     * CURRENT publication.</p>
     *
     * @param storageRoot storage directory
     * @param manifestGeneration manifest generation to publish
     * @param baseGeneration expected current generation, or {@code -1} for empty initialization
     * @param nextBarrelId next barrel id to record in the manifest
     * @param entries active barrel publication entries
     * @param bounds resource limits applied before eager heap loading
     * @return reopened persistent facade state after publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if a reference argument is {@code null}
     */
    public static ResidentPersistentFacadeState publish(
            final Path storageRoot,
            final long manifestGeneration,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentFacadePublicationEntry> entries,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return publish(storageRoot, manifestGeneration, baseGeneration, nextBarrelId, entries, bounds, null);
    }

    /**
     * Publishes a new manifest generation with compatibility metadata using the default robust
     * generation-pointer policy.
     *
     * @param storageRoot storage directory
     * @param manifestGeneration manifest generation to publish
     * @param baseGeneration expected current generation, or {@code -1} for empty initialization
     * @param nextBarrelId next barrel id to record in the manifest
     * @param entries active barrel publication entries
     * @param bounds resource limits applied before eager heap loading
     * @param compatibilityMetadata metadata to persist in the manifest, or {@code null} for a
     *        legacy metadata-less manifest used by older tests and compatibility fixtures
     * @return reopened persistent facade state after publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if a required reference argument is {@code null}
     */
    public static ResidentPersistentFacadeState publish(
            final Path storageRoot,
            final long manifestGeneration,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentFacadePublicationEntry> entries,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata) throws IOException {
        Objects.requireNonNull(entries, "entries");
        Objects.requireNonNull(bounds, "bounds").validateActiveBarrelCount(entries.size());
        final ArrayList<ResidentPersistentPublicationEntry> publicationEntries = new ArrayList<>(entries.size());
        for (int index = 0; index < entries.size(); index++) {
            final ResidentPersistentFacadePublicationEntry entry =
                    Objects.requireNonNull(entries.get(index), "entries[" + index + "]");
            final Path barrelPath = storageRoot.resolve(entry.barrelFile().getFileName());
            final ResidentPersistentEncodedBarrel barrel = ResidentPersistentBarrelReader.read(barrelPath, bounds);
            publicationEntries.add(new ResidentPersistentPublicationEntry(
                    entry.barrelId(),
                    entry.barrelGeneration(),
                    entry.barrelFile(),
                    ResidentPersistentLiveDocs.fromLiveDocs(entry.liveDocs(), bounds, barrel.postingIndex().maxDoc()),
                    true,
                    entry.buildMandatoryLocalLexicon()));
        }
        return toFacadeState(ResidentPersistentManifestPublication.publish(
                storageRoot,
                manifestGeneration,
                baseGeneration,
                nextBarrelId,
                publicationEntries,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                compatibilityMetadata,
                bounds), bounds);
    }

    /**
     * Stages and publishes pre-encoded barrels through the sidecar-capable persistent writer path.
     *
     * <p>This bridge is for controlled resident-internal fixture and publication adapters that
     * already own immutable encoded posting indexes. It uses the same staged writer path as normal
     * publication for optional positions, skip-directory, and field-term lookup sidecars, then
     * publishes a manifest and validates the resulting {@code CURRENT -> manifest -> files}
     * generation. It does not inspect directory state as active-state authority and does not expose
     * persistent layout classes through the exported resident package. The current contract is
     * intentionally limited to initialization of an empty fixture root; general mutation publication
     * must keep using the locked manifest publication paths.</p>
     *
     * @param storageRoot storage directory
     * @param manifestGeneration manifest generation to publish
     * @param baseGeneration expected current generation, or {@code -1} for empty initialization
     * @param nextBarrelId next barrel id to record in the manifest
     * @param entries pre-encoded active barrel publication entries
     * @param bounds resource limits applied before eager heap loading
     * @param compatibilityMetadata metadata to persist in the manifest
     * @param g5DocIdCodecProfile G5 document-id codec profile for staged barrels
     * @param skipDirectoryProfile skip-directory build profile for staged barrels
     * @param g5PositionProfile G5 positional page-mode profile for staged barrels
     * @param forceFieldTermLookupSidecars whether full-hash field-term lookup sidecars must be
     *        emitted for the staged barrels regardless of the default selection threshold
     * @return reopened persistent facade state after publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if a required reference argument is {@code null}
     */
    public static ResidentPersistentFacadeState publishEncodedBarrels(
            final Path storageRoot,
            final long manifestGeneration,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentFacadeEncodedPublicationEntry> entries,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentG5PositionProfile g5PositionProfile,
            final boolean forceFieldTermLookupSidecars) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(entries, "entries");
        Objects.requireNonNull(bounds, "bounds").validateActiveBarrelCount(entries.size());
        Objects.requireNonNull(compatibilityMetadata, "compatibilityMetadata");
        Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        Objects.requireNonNull(skipDirectoryProfile, "skipDirectoryProfile");
        Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        validateEmptyEncodedPublicationRoot(storageRoot, manifestGeneration, baseGeneration);
        final ResidentPersistentFieldTermLookupSelectionPolicy fieldTermLookupSelectionPolicy =
                forceFieldTermLookupSidecars
                        ? new ResidentPersistentFieldTermLookupSelectionPolicy(
                                0,
                                ResidentPersistentFieldTermLookupSelectionPolicy.UNBOUNDED_TERM_COUNT_EXCLUSIVE,
                                0,
                                0)
                        : ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT;
        final ArrayList<ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel> stagedBarrels =
                new ArrayList<>(entries.size());
        try {
            for (int index = 0; index < entries.size(); index++) {
                final ResidentPersistentFacadeEncodedPublicationEntry entry =
                        Objects.requireNonNull(entries.get(index), "entries[" + index + "]");
                stagedBarrels.add(ResidentPersistentBarrelWriter.stageAndReadReference(
                        storageRoot,
                        entry.barrelId(),
                        entry.barrelGeneration(),
                        entry.postingIndex(),
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        bounds,
                        g5DocIdCodecProfile,
                        skipDirectoryProfile,
                        g5PositionProfile,
                        ResidentPersistentPublicationFaultHook.NO_OP,
                        fieldTermLookupSelectionPolicy));
            }
            for (final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel stagedBarrel : stagedBarrels) {
                stagedBarrel.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
            }
            final ArrayList<ResidentPersistentPublicationEntry> publicationEntries =
                    new ArrayList<>(entries.size());
            for (int index = 0; index < entries.size(); index++) {
                final ResidentPersistentFacadeEncodedPublicationEntry entry = entries.get(index);
                final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel stagedBarrel =
                        stagedBarrels.get(index);
                final ResidentPersistentBarrelFileReference reference = stagedBarrel.fileReference();
                publicationEntries.add(new ResidentPersistentPublicationEntry(
                        reference.barrelId(),
                        reference.barrelGeneration(),
                        storageRoot.resolve(reference.fileName()),
                        ResidentPersistentLiveDocs.fromLiveDocs(
                                entry.liveDocs(),
                                bounds,
                                entry.postingIndex().maxDoc()),
                        entry.buildDocumentKeyIndex(),
                        stagedBarrel.positionsFileReference(),
                        stagedBarrel.skipDirectoryFileReferences(),
                        null,
                        entry.buildMandatoryLocalLexicon(),
                        stagedBarrel.staticAttributes()));
            }
            return toFacadeState(ResidentPersistentManifestPublication.publish(
                    storageRoot,
                    manifestGeneration,
                    baseGeneration,
                    nextBarrelId,
                    publicationEntries,
                    ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                    compatibilityMetadata,
                    bounds), bounds);
        } finally {
            discardEncodedPublicationStaging(stagedBarrels);
        }
    }

    private static void validateEmptyEncodedPublicationRoot(
            final Path storageRoot,
            final long manifestGeneration,
            final long baseGeneration) throws IOException {
        if (manifestGeneration != 0L || baseGeneration != ResidentPersistentManifest.NO_BASE_GENERATION) {
            throw new IllegalArgumentException(
                    "Encoded barrel publication is limited to empty fixture-root initialization.");
        }
        if (Files.exists(storageRoot.resolve(ResidentPersistentFormat.CURRENT_FILE_NAME))) {
            throw new IllegalArgumentException(
                    "Encoded barrel publication requires a storage root without CURRENT.");
        }
        if (!Files.exists(storageRoot)) {
            return;
        }
        if (!Files.isDirectory(storageRoot)) {
            throw new IllegalArgumentException("Encoded barrel publication requires a directory storage root.");
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(storageRoot)) {
            if (stream.iterator().hasNext()) {
                throw new IllegalArgumentException(
                        "Encoded barrel publication requires an empty fixture storage root.");
            }
        }
    }

    private static void discardEncodedPublicationStaging(
            final List<ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel> stagedBarrels)
            throws IOException {
        IOException failure = null;
        for (final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel stagedBarrel : stagedBarrels) {
            try {
                stagedBarrel.discard();
            } catch (final IOException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    /**
     * Publishes an add-only persistent mutation batch under the generation-pointer writer lock.
     *
     * <p>The implementation validates the current generation under {@code WRITE.lock}, assigns
     * new barrel identifiers, builds and writes immutable {@code .gdbb} files only for the added
     * documents, rewrites generation-owned {@code .gdbld} files for all active barrels in the new
     * manifest generation, publishes {@code CURRENT}, and returns the reopened validated target
     * state. Existing immutable {@code .gdbb} files are reused by typed metadata and are not
     * rewritten.</p>
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param documents add-only document batch
     * @param projectionPlan field projection plan
     * @param termHashFunction deterministic term hash function
     * @param ingestProfile ingest profile
     * @param barrelConfig resident barrel configuration
     * @param schemaSnapshot schema capabilities used to decide whether positional evidence must be
     *        persisted for added documents
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if a reference argument is {@code null}
     */
    public static ResidentPersistentFacadeState publishAdditions(
            final Path storageRoot,
            final long baseGeneration,
            final List<DocumentInput> documents,
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata) throws IOException {
        return publishAdditions(
                storageRoot,
                baseGeneration,
                documents,
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                bounds,
                compatibilityMetadata,
                ResidentPersistentFacadeFaultInjector.noOp());
    }

    /**
     * Publishes an add-only persistent mutation batch with an internal deterministic fault injector.
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param documents add-only document batch
     * @param projectionPlan field projection plan
     * @param termHashFunction deterministic term hash function
     * @param ingestProfile ingest profile
     * @param barrelConfig resident barrel configuration
     * @param schemaSnapshot schema capabilities used to decide whether positional evidence must be
     *        persisted for added documents
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @param faultInjector internal no-op-by-default fault injector
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if a reference argument is {@code null}
     */
    public static ResidentPersistentFacadeState publishAdditions(
            final Path storageRoot,
            final long baseGeneration,
            final List<DocumentInput> documents,
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentFacadeFaultInjector faultInjector) throws IOException {
        return publishAdditions(
                storageRoot,
                baseGeneration,
                documents,
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                bounds,
                compatibilityMetadata,
                faultInjector,
                ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION);
    }

    /**
     * Publishes an add-only persistent mutation batch with an explicit document-key index build
     * policy.
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param documents add-only document batch
     * @param projectionPlan field projection plan
     * @param termHashFunction deterministic term hash function
     * @param ingestProfile ingest profile
     * @param barrelConfig resident barrel configuration
     * @param schemaSnapshot schema capabilities used to decide whether positional evidence must be
     *        persisted for added documents
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @param faultInjector internal no-op-by-default fault injector
     * @param buildPolicy document-key index build policy
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if {@code buildPolicy} is {@code null}
     */
    public static ResidentPersistentFacadeState publishAdditions(
            final Path storageRoot,
            final long baseGeneration,
            final List<DocumentInput> documents,
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentFacadeFaultInjector faultInjector,
            final ResidentDocumentKeyIndexBuildPolicy buildPolicy) throws IOException {
        return publishAdditions(
                storageRoot,
                baseGeneration,
                documents,
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                bounds,
                compatibilityMetadata,
                faultInjector,
                buildPolicy,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults());
    }

    /**
     * Publishes an add-only persistent mutation batch with explicit document-key and skip-directory
     * policies.
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param documents add-only document batch
     * @param projectionPlan field projection plan
     * @param termHashFunction deterministic term hash function
     * @param ingestProfile ingest profile
     * @param barrelConfig resident barrel configuration
     * @param schemaSnapshot schema capabilities used to decide whether positional evidence must be
     *        persisted for added documents
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @param faultInjector internal no-op-by-default fault injector
     * @param buildPolicy document-key index build policy
     * @param g5DocIdCodecProfile G5 doc-id codec selection profile for newly written G5 barrels
     * @param skipDirectoryProfile optional skip-directory build profile for newly written G5 barrels
     * @param g5PositionProfile G5 positional page-mode profile for newly written G5 barrels
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if {@code buildPolicy}, {@code g5DocIdCodecProfile}, or
     *         {@code skipDirectoryProfile}, or {@code g5PositionProfile} is {@code null}
     */
    public static ResidentPersistentFacadeState publishAdditions(
            final Path storageRoot,
            final long baseGeneration,
            final List<DocumentInput> documents,
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentFacadeFaultInjector faultInjector,
            final ResidentDocumentKeyIndexBuildPolicy buildPolicy,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentG5PositionProfile g5PositionProfile) throws IOException {
        final ResidentDocumentKeyIndexBuildPolicy policy =
                Objects.requireNonNull(buildPolicy, "buildPolicy");
        Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        Objects.requireNonNull(skipDirectoryProfile, "skipDirectoryProfile");
        Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        Objects.requireNonNull(schemaSnapshot, "schemaSnapshot");
        return toFacadeState(ResidentPersistentManifestPublication.publishAdditions(
                storageRoot,
                baseGeneration,
                documents,
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                bounds,
                Objects.requireNonNull(faultInjector, "faultInjector").hook(),
                policy == ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION,
                g5DocIdCodecProfile,
                skipDirectoryProfile,
                g5PositionProfile), bounds);
    }

    /**
     * Publishes a liveDocs-only persistent mutation under the generation-pointer writer lock.
     *
     * <p>The implementation validates the current generation under {@code WRITE.lock}, rejects
     * legacy metadata-less manifests, reuses typed immutable {@code .gdbb} metadata from the
     * active generation, writes new generation-owned {@code .gdbld} files for all active barrels,
     * publishes {@code CURRENT}, and returns the reopened validated target state. Existing
     * immutable barrel payloads are not rewritten.</p>
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param entries liveDocs publication entries for every active barrel
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if a reference argument is {@code null}
     */
    public static ResidentPersistentFacadeState publishLiveDocsOnly(
            final Path storageRoot,
            final long baseGeneration,
            final List<ResidentPersistentFacadePublicationEntry> entries,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata) throws IOException {
        return publishLiveDocsOnly(
                storageRoot,
                baseGeneration,
                entries,
                bounds,
                compatibilityMetadata,
                ResidentPersistentFacadeFaultInjector.noOp());
    }

    /**
     * Publishes a liveDocs-only persistent mutation with an internal deterministic fault injector.
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param entries liveDocs publication entries for every active barrel
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @param faultInjector internal no-op-by-default fault injector
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if a reference argument is {@code null}
     */
    public static ResidentPersistentFacadeState publishLiveDocsOnly(
            final Path storageRoot,
            final long baseGeneration,
            final List<ResidentPersistentFacadePublicationEntry> entries,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentFacadeFaultInjector faultInjector) throws IOException {
        Objects.requireNonNull(entries, "entries");
        Objects.requireNonNull(bounds, "bounds").validateActiveBarrelCount(entries.size());
        final ArrayList<ResidentPersistentLiveDocsPublicationEntry> publicationEntries =
                new ArrayList<>(entries.size());
        for (int index = 0; index < entries.size(); index++) {
            final ResidentPersistentFacadePublicationEntry entry =
                    Objects.requireNonNull(entries.get(index), "entries[" + index + "]");
            publicationEntries.add(new ResidentPersistentLiveDocsPublicationEntry(
                    entry.barrelId(),
                    entry.barrelGeneration(),
                    ResidentPersistentLiveDocs.fromLiveDocs(entry.liveDocs(), bounds)));
        }
        return toFacadeState(ResidentPersistentManifestPublication.publishLiveDocsOnly(
                storageRoot,
                baseGeneration,
                publicationEntries,
                compatibilityMetadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                bounds,
                Objects.requireNonNull(faultInjector, "faultInjector").hook()), bounds);
    }

    /**
     * Materializes missing or invalid manifest-referenced document-key lookup accelerators by
     * publishing a new manifest generation.
     *
     * <p>The method rebuilds each missing derived {@code .gdbdk} file from the validated
     * barrel-owned identity metadata inside {@code .gdbb}. It does not mutate {@code .gdbb},
     * posting payloads, liveDocs semantics, or public document identity. Existing reader snapshots
     * remain bound to their acquired manifest generation.</p>
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param bounds resource limits applied before publication and reopen validation
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @param faultInjector internal no-op-by-default fault injector
     * @return reopened persistent facade state, possibly unchanged if no materialization was
     *         necessary
     * @throws IOException if filesystem access fails
     */
    public static ResidentPersistentFacadeState publishDocumentKeyIndexes(
            final Path storageRoot,
            final long baseGeneration,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentFacadeFaultInjector faultInjector) throws IOException {
        return toFacadeState(ResidentPersistentManifestPublication.publishDocumentKeyIndexes(
                storageRoot,
                baseGeneration,
                compatibilityMetadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                bounds,
                Objects.requireNonNull(faultInjector, "faultInjector").hook()), bounds);
    }

    /**
     * Writes a derived candidate filter sidecar without publishing a new manifest generation.
     *
     * <p>The sidecar is bound to immutable barrel identity metadata and is never authoritative.
     * Failure to write the file disables only the filter accelerator.</p>
     *
     * @param storageRoot storage directory
     * @param filter candidate filter to write
     * @return path to the written filter
     * @throws IOException if filesystem access fails
     */
    public static Path writeDocumentKeyCandidateFilter(
            final Path storageRoot,
            final ResidentDocumentKeyCandidateFilter filter) throws IOException {
        return ResidentPersistentDocumentKeyFilterWriter.write(
                storageRoot,
                filter,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
    }

    /**
     * Reads an optional derived candidate filter sidecar if it is present and valid.
     *
     * @param storageRoot storage directory
     * @param barrelId expected owner barrel id
     * @param barrelGeneration expected owner barrel generation
     * @param identity authoritative barrel-owned identity metadata
     * @param keyPolicyId resolver key policy id
     * @param bounds resource bounds
     * @return validated filter, or {@code null} when the canonical sidecar is absent
     * @throws IOException if filesystem access or validation fails
     */
    public static ResidentDocumentKeyCandidateFilter readDocumentKeyCandidateFilterIfPresent(
            final Path storageRoot,
            final long barrelId,
            final long barrelGeneration,
            final ResidentDocumentIdentityIndex identity,
            final String keyPolicyId,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return ResidentPersistentDocumentKeyFilterReader.readIfPresent(
                storageRoot,
                barrelId,
                barrelGeneration,
                identity,
                keyPolicyId,
                bounds);
    }

    /**
     * Publishes an ordered persistent mutation batch under the generation-pointer writer lock.
     *
     * <p>The implementation validates the current generation under {@code WRITE.lock}, rejects
     * legacy metadata-less manifests, reuses typed immutable {@code .gdbb} metadata for existing
     * barrels, writes new {@code .gdbb} files only for newly planned barrels, rewrites
     * generation-owned {@code .gdbld} files for all active barrels, publishes {@code CURRENT}, and
     * returns the reopened validated target state.</p>
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param nextBarrelId next barrel id to record in the target manifest
     * @param existingEntries liveDocs entries for every existing active barrel
     * @param newEntries newly planned immutable encoded barrels
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if a reference argument is {@code null}
     */
    public static ResidentPersistentFacadeState publishOrderedMutation(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentFacadePublicationEntry> existingEntries,
            final List<ResidentPersistentFacadeNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata) throws IOException {
        return publishOrderedMutation(
                storageRoot,
                baseGeneration,
                nextBarrelId,
                existingEntries,
                newEntries,
                bounds,
                compatibilityMetadata,
                ResidentPersistentFacadeFaultInjector.noOp());
    }

    /**
     * Publishes an ordered persistent mutation batch with an internal deterministic fault injector.
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param nextBarrelId next barrel id to record in the target manifest
     * @param existingEntries liveDocs entries for every existing active barrel
     * @param newEntries newly planned immutable encoded barrels
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @param faultInjector internal no-op-by-default fault injector
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if a reference argument is {@code null}
     */
    public static ResidentPersistentFacadeState publishOrderedMutation(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentFacadePublicationEntry> existingEntries,
            final List<ResidentPersistentFacadeNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentFacadeFaultInjector faultInjector) throws IOException {
        return publishOrderedMutation(
                storageRoot,
                baseGeneration,
                nextBarrelId,
                existingEntries,
                newEntries,
                bounds,
                compatibilityMetadata,
                faultInjector,
                ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION);
    }

    /**
     * Publishes an ordered persistent mutation batch with an explicit document-key index build
     * policy for newly sealed barrels.
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param nextBarrelId next barrel id to record in the target manifest
     * @param existingEntries liveDocs entries for every existing active barrel
     * @param newEntries newly planned immutable encoded barrels
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @param faultInjector internal no-op-by-default fault injector
     * @param buildPolicy document-key index build policy for new barrels
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if {@code buildPolicy} is {@code null}
     */
    public static ResidentPersistentFacadeState publishOrderedMutation(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentFacadePublicationEntry> existingEntries,
            final List<ResidentPersistentFacadeNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentFacadeFaultInjector faultInjector,
            final ResidentDocumentKeyIndexBuildPolicy buildPolicy) throws IOException {
        return publishOrderedMutation(
                storageRoot,
                baseGeneration,
                nextBarrelId,
                existingEntries,
                newEntries,
                bounds,
                compatibilityMetadata,
                faultInjector,
                buildPolicy,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults());
    }

    /**
     * Publishes an ordered persistent mutation batch with explicit document-key and skip-directory
     * policies for newly sealed barrels.
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param nextBarrelId next barrel id to record in the target manifest
     * @param existingEntries liveDocs entries for every existing active barrel
     * @param newEntries newly planned immutable encoded barrels
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @param faultInjector internal no-op-by-default fault injector
     * @param buildPolicy document-key index build policy for new barrels
     * @param g5DocIdCodecProfile G5 doc-id codec selection profile for newly written G5 barrels
     * @param skipDirectoryProfile optional skip-directory build profile for newly written G5 barrels
     * @param g5PositionProfile G5 positional page-mode profile for newly written G5 barrels
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if {@code buildPolicy}, {@code g5DocIdCodecProfile}, or
     *         {@code skipDirectoryProfile}, or {@code g5PositionProfile} is {@code null}
     */
    public static ResidentPersistentFacadeState publishOrderedMutation(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentFacadePublicationEntry> existingEntries,
            final List<ResidentPersistentFacadeNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentFacadeFaultInjector faultInjector,
            final ResidentDocumentKeyIndexBuildPolicy buildPolicy,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentG5PositionProfile g5PositionProfile) throws IOException {
        final ResidentDocumentKeyIndexBuildPolicy policy =
                Objects.requireNonNull(buildPolicy, "buildPolicy");
        Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        Objects.requireNonNull(skipDirectoryProfile, "skipDirectoryProfile");
        Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        Objects.requireNonNull(existingEntries, "existingEntries");
        Objects.requireNonNull(newEntries, "newEntries");
        Objects.requireNonNull(bounds, "bounds").validateActiveBarrelCount(
                Math.addExact(existingEntries.size(), newEntries.size()));
        final ArrayList<ResidentPersistentLiveDocsPublicationEntry> existingPublicationEntries =
                new ArrayList<>(existingEntries.size());
        for (int index = 0; index < existingEntries.size(); index++) {
            final ResidentPersistentFacadePublicationEntry entry =
                    Objects.requireNonNull(existingEntries.get(index), "existingEntries[" + index + "]");
            existingPublicationEntries.add(new ResidentPersistentLiveDocsPublicationEntry(
                    entry.barrelId(),
                    entry.barrelGeneration(),
                    ResidentPersistentLiveDocs.fromLiveDocs(entry.liveDocs(), bounds)));
        }
        final ArrayList<ResidentPersistentNewBarrelPublicationEntry> newPublicationEntries =
                new ArrayList<>(newEntries.size());
        for (int index = 0; index < newEntries.size(); index++) {
            final ResidentPersistentFacadeNewBarrelPublicationEntry entry =
                    Objects.requireNonNull(newEntries.get(index), "newEntries[" + index + "]");
            newPublicationEntries.add(new ResidentPersistentNewBarrelPublicationEntry(
                    entry.barrelId(),
                    entry.barrelGeneration(),
                    entry.postingIndex(),
                    ResidentPersistentLiveDocs.fromLiveDocs(
                            entry.liveDocs(),
                            bounds,
                            entry.postingIndex().maxDoc()),
                    entry.buildMandatoryLocalLexicon()));
        }
        return toFacadeState(ResidentPersistentManifestPublication.publishOrderedMutation(
                storageRoot,
                baseGeneration,
                nextBarrelId,
                existingPublicationEntries,
                newPublicationEntries,
                compatibilityMetadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                bounds,
                Objects.requireNonNull(faultInjector, "faultInjector").hook(),
                policy == ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION,
                g5DocIdCodecProfile,
                skipDirectoryProfile,
                g5PositionProfile), bounds);
    }

    /**
     * Preflights one source barrel before replacement merge allocation.
     *
     * @param bounds resource limits
     * @param sourceMaxDoc source barrel maxDoc
     * @throws NullPointerException if {@code bounds} is {@code null}
     * @throws CorruptBarrelException if resource limits reject the source liveDocs footprint
     */
    public static void preflightReplacementSource(
            final ResidentPersistentResourceBounds bounds,
            final int sourceMaxDoc) {
        Objects.requireNonNull(bounds, "bounds").validateLiveDocsRuntimeBytes(sourceMaxDoc);
    }

    /**
     * Preflights target manifest and replacement liveDocs sizes before replacement merge
     * allocation.
     *
     * @param bounds resource limits
     * @param targetActiveBarrelCount target active barrel count
     * @param replacementMaxDoc replacement maxDoc, or zero when no replacement will be emitted
     * @throws NullPointerException if {@code bounds} is {@code null}
     * @throws CorruptBarrelException if resource limits reject the target shape
     */
    public static void preflightReplacementTarget(
            final ResidentPersistentResourceBounds bounds,
            final int targetActiveBarrelCount,
            final int replacementMaxDoc) {
        Objects.requireNonNull(bounds, "bounds").validateActiveBarrelCount(targetActiveBarrelCount);
        if (replacementMaxDoc > 0) {
            bounds.validateLiveDocsRuntimeBytes(replacementMaxDoc);
            bounds.validateLiveDocsBytes(ResidentPersistentLiveDocs.allLive(replacementMaxDoc).persistentFileLength());
        }
    }

    /**
     * Preflights the encoded replacement index before durable staging.
     *
     * @param bounds resource limits
     * @param replacementIndex encoded replacement index
     * @throws NullPointerException if an argument is {@code null}
     * @throws CorruptBarrelException if resource limits reject the replacement index
     */
    public static void preflightReplacementIndex(
            final ResidentPersistentResourceBounds bounds,
            final ResidentEncodedPostingIndex replacementIndex) {
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(replacementIndex, "replacementIndex");
        bounds.validateBarrelTermCount(replacementIndex.termCount());
        bounds.validateBarrelPhysicalPageCount(replacementIndex.physicalPageCount());
        bounds.validateBarrelSliceCount(replacementIndex.sliceCount());
        bounds.validatePayloadBytes(replacementIndex.payloadBytes());
        bounds.validateBarrelFileBytes(ResidentPersistentBarrelWriter.estimatedFileLength(replacementIndex, bounds));
        bounds.validateLiveDocsBytes(
                ResidentPersistentLiveDocs.allLive(replacementIndex.maxDoc()).persistentFileLength());
    }

    /**
     * Publishes a replacement generation that may retire source barrels and may add one or more
     * replacement barrels.
     *
     * <p>The target manifest consists of retained existing barrels plus supplied replacement
     * barrels. Existing active barrels omitted from {@code retainedEntries} are retired by manifest
     * omission only; their files are not deleted. The publication uses the same generation-pointer
     * writer lock, {@code CURRENT} publication, and reopen validation path as other persistent
     * mutations.</p>
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param nextBarrelId target next barrel id
     * @param retainedEntries retained active barrel entries
     * @param newEntries replacement barrel entries
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @param faultInjector internal no-op-by-default fault injector
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if a reference argument is {@code null}
     */
    public static ResidentPersistentFacadeState publishReplacement(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentFacadePublicationEntry> retainedEntries,
            final List<ResidentPersistentFacadeNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentFacadeFaultInjector faultInjector) throws IOException {
        return publishReplacement(
                storageRoot,
                baseGeneration,
                nextBarrelId,
                retainedEntries,
                newEntries,
                bounds,
                compatibilityMetadata,
                faultInjector,
                ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION);
    }

    /**
     * Publishes a replacement generation with an explicit document-key index build policy for
     * replacement barrels.
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param nextBarrelId target next barrel id
     * @param retainedEntries retained active barrel entries
     * @param newEntries replacement barrel entries
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @param faultInjector internal no-op-by-default fault injector
     * @param buildPolicy document-key index build policy for replacement barrels
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if {@code buildPolicy} is {@code null}
     */
    public static ResidentPersistentFacadeState publishReplacement(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentFacadePublicationEntry> retainedEntries,
            final List<ResidentPersistentFacadeNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentFacadeFaultInjector faultInjector,
            final ResidentDocumentKeyIndexBuildPolicy buildPolicy) throws IOException {
        return publishReplacement(
                storageRoot,
                baseGeneration,
                nextBarrelId,
                retainedEntries,
                newEntries,
                bounds,
                compatibilityMetadata,
                faultInjector,
                buildPolicy,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults());
    }

    /**
     * Publishes a replacement generation with explicit document-key and skip-directory policies
     * for replacement barrels.
     *
     * @param storageRoot storage directory
     * @param baseGeneration expected current manifest generation
     * @param nextBarrelId target next barrel id
     * @param retainedEntries retained active barrel entries
     * @param newEntries replacement barrel entries
     * @param bounds resource limits applied before eager heap loading and publication
     * @param compatibilityMetadata expected manifest compatibility metadata
     * @param faultInjector internal no-op-by-default fault injector
     * @param buildPolicy document-key index build policy for replacement barrels
     * @param g5DocIdCodecProfile G5 doc-id codec selection profile for newly written G5 barrels
     * @param skipDirectoryProfile optional skip-directory build profile for newly written G5 barrels
     * @param g5PositionProfile G5 positional page-mode profile for newly written G5 barrels
     * @return reopened persistent facade state after durable publication
     * @throws IOException if filesystem access fails
     * @throws NullPointerException if {@code buildPolicy}, {@code g5DocIdCodecProfile}, or
     *         {@code skipDirectoryProfile}, or {@code g5PositionProfile} is {@code null}
     */
    public static ResidentPersistentFacadeState publishReplacement(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentFacadePublicationEntry> retainedEntries,
            final List<ResidentPersistentFacadeNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentFacadeFaultInjector faultInjector,
            final ResidentDocumentKeyIndexBuildPolicy buildPolicy,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentG5PositionProfile g5PositionProfile) throws IOException {
        final ResidentDocumentKeyIndexBuildPolicy policy =
                Objects.requireNonNull(buildPolicy, "buildPolicy");
        Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        Objects.requireNonNull(skipDirectoryProfile, "skipDirectoryProfile");
        Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        Objects.requireNonNull(retainedEntries, "retainedEntries");
        Objects.requireNonNull(newEntries, "newEntries");
        Objects.requireNonNull(bounds, "bounds").validateActiveBarrelCount(
                Math.addExact(retainedEntries.size(), newEntries.size()));
        final ArrayList<ResidentPersistentLiveDocsPublicationEntry> retainedPublicationEntries =
                new ArrayList<>(retainedEntries.size());
        for (int index = 0; index < retainedEntries.size(); index++) {
            final ResidentPersistentFacadePublicationEntry entry =
                    Objects.requireNonNull(retainedEntries.get(index), "retainedEntries[" + index + "]");
            retainedPublicationEntries.add(new ResidentPersistentLiveDocsPublicationEntry(
                    entry.barrelId(),
                    entry.barrelGeneration(),
                    ResidentPersistentLiveDocs.fromLiveDocs(entry.liveDocs(), bounds)));
        }
        final ArrayList<ResidentPersistentNewBarrelPublicationEntry> newPublicationEntries =
                new ArrayList<>(newEntries.size());
        for (int index = 0; index < newEntries.size(); index++) {
            final ResidentPersistentFacadeNewBarrelPublicationEntry entry =
                    Objects.requireNonNull(newEntries.get(index), "newEntries[" + index + "]");
            newPublicationEntries.add(new ResidentPersistentNewBarrelPublicationEntry(
                    entry.barrelId(),
                    entry.barrelGeneration(),
                    entry.postingIndex(),
                    ResidentPersistentLiveDocs.fromLiveDocs(
                            entry.liveDocs(),
                            bounds,
                            entry.postingIndex().maxDoc()),
                    entry.buildMandatoryLocalLexicon()));
        }
        return toFacadeState(ResidentPersistentManifestPublication.publishReplacement(
                storageRoot,
                baseGeneration,
                nextBarrelId,
                retainedPublicationEntries,
                newPublicationEntries,
                compatibilityMetadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                bounds,
                Objects.requireNonNull(faultInjector, "faultInjector").hook(),
                policy == ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION,
                g5DocIdCodecProfile,
                skipDirectoryProfile,
                g5PositionProfile), bounds);
    }

    /**
     * Returns whether a persistent publication failure may have happened after {@code CURRENT} was
     * replaced.
     *
     * <p>This internal helper lets the resident facade fail closed after the logical persistent
     * commit point without exposing persistence exception types through the exported public API.</p>
     *
     * @param failure publication failure
     * @return {@code true} if {@code CURRENT} may already reference the target generation
     */
    public static boolean currentMayHaveAdvanced(final Throwable failure) {
        return ResidentPersistentPostCurrentPublicationException.currentMayHaveAdvanced(failure);
    }

    static ResidentPersistentFacadeState toFacadeState(
            final ResidentPersistentReopenResult result,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(bounds, "bounds");
        try {
            final List<ResidentPersistentManifestEntry> manifestEntries = result.manifestFile().manifest().entries();
            final List<ResidentPersistentReopenedBarrel> reopenedBarrels = result.barrels();
            if (manifestEntries.size() != reopenedBarrels.size()) {
                throw new IllegalArgumentException("Reopened barrel count must match active manifest entry count.");
            }
            final ArrayList<ResidentPersistentFacadeBarrel> barrels = new ArrayList<>(reopenedBarrels.size());
            for (final ResidentPersistentReopenedBarrel reopenedBarrel : reopenedBarrels) {
                barrels.add(toFacadeBarrel(reopenedBarrel, bounds));
            }
            return new ResidentPersistentFacadeState(
                    result.current().manifestGeneration(),
                    result.manifestFile().manifest().baseGeneration(),
                    result.manifestFile().manifest().nextBarrelId(),
                    barrels);
        } catch (final CorruptBarrelException | IllegalArgumentException | IllegalStateException
                | ArithmeticException exception) {
            closeReopenResultResourcesSuppressing(result, exception);
            throw exception;
        }
    }

    private static void closeReopenResultResourcesSuppressing(
            final ResidentPersistentReopenResult result,
            final Throwable primaryFailure) {
        for (final ResidentPersistentReopenedBarrel barrel : result.barrels()) {
            try {
                barrel.barrel().postingIndex().closeOwnedResources();
            } catch (final IllegalStateException exception) {
                primaryFailure.addSuppressed(exception);
            }
        }
    }

    private static ResidentPersistentFacadeBarrel toFacadeBarrel(
            final ResidentPersistentReopenedBarrel reopenedBarrel,
            final ResidentPersistentResourceBounds bounds) {
        final ResidentPersistentEncodedBarrel barrel = reopenedBarrel.barrel();
        final ResidentPersistentLiveDocsFile liveDocsFile = reopenedBarrel.liveDocs();
        final ResidentPersistentDocumentKeyIndexFile documentKeyIndexFile = reopenedBarrel.documentKeyIndex();
        final ResidentPersistentBarrelFileReference barrelReference = barrel.fileReference();
        final ResidentPersistentLiveDocsFileReference liveDocsReference = liveDocsFile.fileReference();
        final ArrayList<Path> files = new ArrayList<>(5);
        files.add(Path.of(barrelReference.fileName()));
        files.add(Path.of(liveDocsReference.fileName()));
        if (documentKeyIndexFile != null) {
            files.add(Path.of(documentKeyIndexFile.reference().fileName()));
        }
        if (reopenedBarrel.mandatoryLocalLexiconReference() != null) {
            files.add(Path.of(reopenedBarrel.mandatoryLocalLexiconReference().fileName()));
        }
        if (reopenedBarrel.positionsFileReference() != null) {
            files.add(Path.of(reopenedBarrel.positionsFileReference().fileName()));
        }
        for (final ResidentPersistentSkipDirectoryFileReference reference : reopenedBarrel.skipDirectoryFileReferences()) {
            files.add(Path.of(reference.fileName()));
        }
        final BarrelFileSet fileSet = new BarrelFileSet(files);
        return new ResidentPersistentFacadeBarrel(
                barrelReference.barrelId(),
                barrelReference.barrelGeneration(),
                barrel.postingIndex(),
                liveDocsFile.liveDocs(),
                barrelReference.maxDoc(),
                liveDocsReference.liveCount(),
                liveDocsReference.deletedCount(),
                fileSet,
                barrelReference.fileName(),
                liveDocsReference.fileName(),
                barrelReference.fileLength(),
                barrelReference.checksumCrc32c(),
                liveDocsReference.fileLength(),
                liveDocsReference.checksumCrc32c(),
                documentKeyIndexFile == null ? null : documentKeyIndexFile.lookupIndex(),
                documentKeyIndexFile == null ? null : documentKeyIndexFile.reference().fileName(),
                documentKeyIndexFile == null ? 0L : documentKeyIndexFile.reference().fileLength(),
                documentKeyIndexFile == null ? 0L : documentKeyIndexFile.reference().checksumCrc32c(),
                barrel.canonicalTermEvidence(),
                reopenedBarrel.mandatoryLocalLexiconSource(),
                barrel.postingIndex().hasPersistentPositionReferences(),
                reopenedBarrel.positionsDescriptor() == null
                        ? null
                        : new ResidentPersistentPositionRecordReaderFactory(
                                reopenedBarrel.positionsDescriptor(),
                                bounds),
                positionalEvidenceDiagnostics(reopenedBarrel.staticAttributes()));
    }

    private static ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics positionalEvidenceDiagnostics(
            final ResidentBarrelStaticAttributes attributes) {
        final ResidentDiagnosticsSnapshot.PositionOverflowDiagnostic overflowDiagnostic =
                attributes.lossyPositionalEvidence()
                        ? ResidentDiagnosticsSnapshot.PositionOverflowDiagnostic.TRUNCATE_WITH_DIAGNOSTIC
                        : ResidentDiagnosticsSnapshot.PositionOverflowDiagnostic.NONE;
        final ResidentDiagnosticsSnapshot.MixedPositionStorageDiagnostic mixedStorageMode =
                mixedPositionStorageDiagnostic(attributes);
        return new ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics(
                attributes.lossyPositionalEvidence(),
                overflowDiagnostic,
                attributes.positionalTruncatedRecordCount(),
                attributes.positionalTruncatedPositionValueCount(),
                mixedStorageMode);
    }

    private static ResidentDiagnosticsSnapshot.MixedPositionStorageDiagnostic mixedPositionStorageDiagnostic(
            final ResidentBarrelStaticAttributes attributes) {
        if (!attributes.hasMixedPositionPages()) {
            return ResidentDiagnosticsSnapshot.MixedPositionStorageDiagnostic.NONE;
        }
        if (attributes.mixedStorageMode() == ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED) {
            return ResidentDiagnosticsSnapshot.MixedPositionStorageDiagnostic.POSITION_MIXED_MIRRORED;
        }
        return ResidentDiagnosticsSnapshot.MixedPositionStorageDiagnostic.POSITION_MIXED_OPTIMIZED;
    }
}
