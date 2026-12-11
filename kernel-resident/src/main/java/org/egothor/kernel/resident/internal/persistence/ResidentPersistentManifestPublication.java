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

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.exception.ManifestCommitException;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.TermHashFunction;
import org.egothor.kernel.ingest.BarrelAddResult;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjectionPlan;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.PreparedIngestDocument;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.ResidentPositionOverflowPolicy;
import org.egothor.kernel.resident.ResidentPersistentCompatibilityMetadata;
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyLookupIndex;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;

/**
 * Orchestrates durable manifest publication for a mutation cycle.
 * <p>
 * Publication is performed as a staged workflow: write candidate artifacts, validate them,
 * atomically publish manifest/related files under policy, then update {@code CURRENT}.
 * Any failure point yields a partial publication state that is still recoverable by replay logic.
 * </p>
 */
final class ResidentPersistentManifestPublication {

    private static final Logger LOGGER = Logger.getLogger(ResidentPersistentManifestPublication.class.getName());

    private static final String WRITE_LOCK_FILE_NAME = "WRITE.lock";

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPersistentManifestPublication() {
    }

    static ResidentPersistentReopenResult publish(
            final Path storageRoot,
            final long manifestGeneration,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentPublicationEntry> entries,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        return publish(
                storageRoot,
                manifestGeneration,
                baseGeneration,
                nextBarrelId,
                entries,
                policy,
                ResidentPersistentResourceBounds.unboundedInternal());
    }

    static ResidentPersistentReopenResult publish(
            final Path storageRoot,
            final long manifestGeneration,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentPublicationEntry> entries,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return publish(
                storageRoot,
                manifestGeneration,
                baseGeneration,
                nextBarrelId,
                entries,
                policy,
                null,
                bounds);
    }

    static ResidentPersistentReopenResult publish(
            final Path storageRoot,
            final long manifestGeneration,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentPublicationEntry> entries,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return publish(
                storageRoot,
                manifestGeneration,
                baseGeneration,
                nextBarrelId,
                entries,
                policy,
                compatibilityMetadata,
                bounds,
                ResidentPersistentPublicationFaultHook.NO_OP);
    }

    static ResidentPersistentReopenResult publish(
            final Path storageRoot,
            final long manifestGeneration,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentPublicationEntry> entries,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        final ResidentPersistentManifestCompatibility compatibility =
                compatibilityMetadata == null
                        ? ResidentPersistentManifestCompatibility.absent()
                        : ResidentPersistentManifestCompatibility.fromPublic(compatibilityMetadata);
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(entries, "entries");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(bounds, "bounds").validateActiveBarrelCount(entries.size());
        Objects.requireNonNull(faultHook, "faultHook");
        Files.createDirectories(storageRoot);
        final PublicationLock publicationLock = acquireLock(storageRoot, policy);
        ResidentPersistentReopenResult publishedResult = null;
        IOException publicationFailure = null;
        try {
            publicationLock.validateOpen();
            validateGeneration(storageRoot, manifestGeneration, baseGeneration);
            publishedResult = publishEntriesLocked(
                    storageRoot,
                    manifestGeneration,
                    baseGeneration,
                    nextBarrelId,
                    entries,
                    policy,
                    compatibility,
                    bounds,
                    faultHook);
            return publishedResult;
        } catch (final IOException exception) {
            publicationFailure = exception;
            throw exception;
        } finally {
            closePublicationLock(publicationLock, publicationFailure, publishedResult, faultHook);
        }
    }

    static ResidentPersistentReopenResult publishAdditions(
            final Path storageRoot,
            final long baseGeneration,
            final List<DocumentInput> documents,
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return publishAdditions(
                storageRoot,
                baseGeneration,
                documents,
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                policy,
                bounds,
                ResidentPersistentPublicationFaultHook.NO_OP);
    }

    static ResidentPersistentReopenResult publishAdditions(
            final Path storageRoot,
            final long baseGeneration,
            final List<DocumentInput> documents,
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        return publishAdditions(
                storageRoot,
                baseGeneration,
                documents,
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                policy,
                bounds,
                faultHook,
                true);
    }

    static ResidentPersistentReopenResult publishAdditions(
            final Path storageRoot,
            final long baseGeneration,
            final List<DocumentInput> documents,
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook,
            final boolean buildDocumentKeyIndexes) throws IOException {
        return publishAdditions(
                storageRoot,
                baseGeneration,
                documents,
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                policy,
                bounds,
                faultHook,
                buildDocumentKeyIndexes,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT);
    }

    static ResidentPersistentReopenResult publishAdditions(
            final Path storageRoot,
            final long baseGeneration,
            final List<DocumentInput> documents,
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook,
            final boolean buildDocumentKeyIndexes,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentG5PositionProfile g5PositionProfile) throws IOException {
        return publishAdditions(
                storageRoot,
                baseGeneration,
                documents,
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                policy,
                bounds,
                faultHook,
                buildDocumentKeyIndexes,
                g5DocIdCodecProfile,
                skipDirectoryProfile,
                g5PositionProfile,
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT);
    }

    static ResidentPersistentReopenResult publishAdditions(
            final Path storageRoot,
            final long baseGeneration,
            final List<DocumentInput> documents,
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook,
            final boolean buildDocumentKeyIndexes,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentG5PositionProfile g5PositionProfile,
            final ResidentPersistentFieldTermLookupSelectionPolicy fieldTermLookupSelectionPolicy) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(documents, "documents");
        Objects.requireNonNull(projectionPlan, "projectionPlan");
        Objects.requireNonNull(termHashFunction, "termHashFunction");
        Objects.requireNonNull(ingestProfile, "ingestProfile");
        Objects.requireNonNull(barrelConfig, "barrelConfig");
        Objects.requireNonNull(schemaSnapshot, "schemaSnapshot");
        Objects.requireNonNull(compatibilityMetadata, "compatibilityMetadata");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(faultHook, "faultHook");
        Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        Objects.requireNonNull(skipDirectoryProfile, "skipDirectoryProfile");
        Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        Objects.requireNonNull(fieldTermLookupSelectionPolicy, "fieldTermLookupSelectionPolicy");
        if (documents.isEmpty()) {
            throw new IllegalArgumentException("Persistent add publication requires at least one document.");
        }
        Files.createDirectories(storageRoot);
        final PublicationLock publicationLock = acquireLock(storageRoot, policy);
        ResidentPersistentReopenResult publishedResult = null;
        IOException publicationFailure = null;
        try {
            publicationLock.validateOpen();
            final ResidentPersistentReopenResult base = reopen(storageRoot, bounds, compatibilityMetadata);
            final ResidentPersistentManifest baseManifest = base.manifestFile().manifest();
            if (base.current().manifestGeneration() != baseGeneration) {
                throw new ManifestCommitException("Persistent manifest base generation is stale.");
            }
            if (!baseManifest.compatibility().present()) {
                throw new ManifestCommitException(
                        "Legacy metadata-less persistent storage is not eligible for durable add publication.");
            }
            final long manifestGeneration = Math.addExact(baseGeneration, 1L);
            final int targetActiveBarrelCount = Math.addExact(base.barrels().size(), documents.size());
            bounds.validateActiveBarrelCount(targetActiveBarrelCount);
            final ArrayList<ResidentPersistentPublicationEntry> entries =
                    new ArrayList<>(targetActiveBarrelCount);
            final PreflightResidentBytes preflight = preflightForTarget(
                    targetActiveBarrelCount,
                    baseManifest.compatibility(),
                    hasMandatoryReopenedLocalLexicon(base.barrels()),
                    hasReopenedPositionsArtifactReference(base.barrels()) || hasPositionalFields(schemaSnapshot),
                    hasReopenedSkipDirectoryReference(base.barrels()),
                    hasReopenedStaticAttributes(base.barrels())
                            || g5PositionProfile.overflowPolicy()
                                    == ResidentPositionOverflowPolicy.TRUNCATE_WITH_DIAGNOSTIC,
                    bounds);
            for (final ResidentPersistentReopenedBarrel reopenedBarrel : base.barrels()) {
                final ResidentPersistentBarrelFileReference barrelReference =
                        reopenedBarrel.barrel().fileReference();
                preflight.add(barrelReference.fileLength(), reopenedBarrel.liveDocs().liveDocs().persistentFileLength());
                entries.add(new ResidentPersistentPublicationEntry(
                        barrelReference.barrelId(),
                        barrelReference.barrelGeneration(),
                        storageRoot.resolve(barrelReference.fileName()),
                        reopenedBarrel.liveDocs().liveDocs(),
                        true,
                        reopenedBarrel.positionsFileReference(),
                        reopenedBarrel.skipDirectoryFileReferences(),
                        reopenedBarrel.mandatoryLocalLexiconReference(),
                        false,
                        reopenedBarrel.staticAttributes()));
            }
            final ArrayList<ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel> stagedBarrels =
                    new ArrayList<>(documents.size());
            long nextBarrelId = baseManifest.nextBarrelId();
            try {
                final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                        projectionPlan,
                        termHashFunction,
                        ingestProfile);
                for (int index = 0; index < documents.size(); index++) {
                    final ResidentEncodedPostingIndex postingIndex = buildAddedIndex(
                            Objects.requireNonNull(documents.get(index), "documents[" + index + "]"),
                            compiler,
                            barrelConfig,
                            schemaSnapshot,
                            bounds);
                    preflight.add(
                            ResidentPersistentBarrelWriter.estimatedFileLength(postingIndex, bounds),
                            ResidentPersistentLiveDocs.allLive(postingIndex.maxDoc()).persistentFileLength());
                    final long positionsFileLength =
                            ResidentPersistentBarrelWriter.estimatedPositionsFileLength(postingIndex, bounds);
                    if (positionsFileLength > 0L) {
                        preflight.add(positionsFileLength);
                    }
                    final long fieldTermLookupSidecarFileLength =
                            ResidentPersistentBarrelWriter.estimatedFieldTermLookupSidecarFileLength(
                                    postingIndex,
                                    fieldTermLookupSelectionPolicy);
                    if (fieldTermLookupSidecarFileLength > 0L) {
                        preflight.add(fieldTermLookupSidecarFileLength);
                    }
                    prepareAssignedBarrelTarget(storageRoot, baseManifest, nextBarrelId, nextBarrelId, policy);
                    stagedBarrels.add(ResidentPersistentBarrelWriter.stageAndReadReference(
                            storageRoot,
                            nextBarrelId,
                            nextBarrelId,
                            postingIndex,
                            policy,
                            bounds,
                            g5DocIdCodecProfile,
                            skipDirectoryProfile,
                            g5PositionProfile,
                            faultHook,
                            fieldTermLookupSelectionPolicy));
                    nextBarrelId = Math.addExact(nextBarrelId, 1L);
                }
                publishStagedBarrels(stagedBarrels, policy, faultHook);
                for (final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel stagedBarrel : stagedBarrels) {
                    final ResidentPersistentBarrelFileReference reference = stagedBarrel.fileReference();
                    entries.add(new ResidentPersistentPublicationEntry(
                            reference.barrelId(),
                            reference.barrelGeneration(),
                            storageRoot.resolve(reference.fileName()),
                            ResidentPersistentLiveDocs.allLive(reference.maxDoc()),
                            buildDocumentKeyIndexes,
                            stagedBarrel.positionsFileReference(),
                            stagedBarrel.skipDirectoryFileReferences(),
                            null,
                            false,
                            stagedBarrel.staticAttributes()));
                }
                publishedResult = publishEntriesLocked(
                        storageRoot,
                        manifestGeneration,
                        baseGeneration,
                        nextBarrelId,
                        entries,
                        policy,
                        baseManifest.compatibility(),
                        bounds,
                        faultHook);
                return publishedResult;
            } catch (final IOException exception) {
                publicationFailure = exception;
                throw exception;
            } finally {
                discardStagedBarrelsAfterPublication(stagedBarrels, faultHook, publicationFailure, publishedResult);
            }
        } catch (final IOException exception) {
            publicationFailure = exception;
            throw exception;
        } finally {
            closePublicationLock(publicationLock, publicationFailure, publishedResult, faultHook);
        }
    }

    static ResidentPersistentReopenResult publishLiveDocsOnly(
            final Path storageRoot,
            final long baseGeneration,
            final List<ResidentPersistentLiveDocsPublicationEntry> entries,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return publishLiveDocsOnly(
                storageRoot,
                baseGeneration,
                entries,
                compatibilityMetadata,
                policy,
                bounds,
                ResidentPersistentPublicationFaultHook.NO_OP);
    }

    static ResidentPersistentReopenResult publishLiveDocsOnly(
            final Path storageRoot,
            final long baseGeneration,
            final List<ResidentPersistentLiveDocsPublicationEntry> entries,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(entries, "entries");
        Objects.requireNonNull(compatibilityMetadata, "compatibilityMetadata");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(faultHook, "faultHook");
        if (entries.isEmpty()) {
            throw new IllegalArgumentException("Persistent liveDocs publication requires at least one active barrel.");
        }
        Files.createDirectories(storageRoot);
        final PublicationLock publicationLock = acquireLock(storageRoot, policy);
        ResidentPersistentReopenResult publishedResult = null;
        IOException publicationFailure = null;
        try {
            publicationLock.validateOpen();
            final ResidentPersistentReopenResult base = reopen(storageRoot, bounds, compatibilityMetadata);
            final ResidentPersistentManifest baseManifest = base.manifestFile().manifest();
            if (base.current().manifestGeneration() != baseGeneration) {
                throw new ManifestCommitException("Persistent manifest base generation is stale.");
            }
            if (!baseManifest.compatibility().present()) {
                throw new ManifestCommitException(
                        "Legacy metadata-less persistent storage is not eligible for durable delete publication.");
            }
            final long manifestGeneration = Math.addExact(baseGeneration, 1L);
            final ArrayList<ResidentPersistentLiveDocsTargetEntry> targetEntries =
                    liveDocsTargetEntries(base, entries);
            preflightLiveDocsOnlyPublication(targetEntries, baseManifest.compatibility(), bounds);
            publishedResult = publishLiveDocsEntriesLocked(
                    storageRoot,
                    manifestGeneration,
                    baseGeneration,
                    baseManifest.nextBarrelId(),
                    targetEntries,
                    policy,
                    baseManifest.compatibility(),
                    bounds,
                    faultHook);
            return publishedResult;
        } catch (final IOException exception) {
            publicationFailure = exception;
            throw exception;
        } finally {
            closePublicationLock(publicationLock, publicationFailure, publishedResult, faultHook);
        }
    }

    static ResidentPersistentReopenResult publishDocumentKeyIndexes(
            final Path storageRoot,
            final long baseGeneration,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(compatibilityMetadata, "compatibilityMetadata");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(faultHook, "faultHook");
        Files.createDirectories(storageRoot);
        final PublicationLock publicationLock = acquireLock(storageRoot, policy);
        ResidentPersistentReopenResult publishedResult = null;
        IOException publicationFailure = null;
        try {
            publicationLock.validateOpen();
            final ResidentPersistentReopenResult base = reopen(storageRoot, bounds, compatibilityMetadata);
            final ResidentPersistentManifest baseManifest = base.manifestFile().manifest();
            if (base.current().manifestGeneration() != baseGeneration) {
                throw new ManifestCommitException("Persistent document-key index publication base generation is stale.");
            }
            if (!baseManifest.compatibility().present()) {
                throw new ManifestCommitException(
                        "Legacy metadata-less persistent storage is not eligible for document-key index publication.");
            }
            final List<ResidentPersistentManifestEntry> manifestEntries = baseManifest.entries();
            final ArrayList<ResidentPersistentLiveDocsTargetEntry> targetEntries =
                    new ArrayList<>(base.barrels().size());
            boolean changed = false;
            for (int index = 0; index < base.barrels().size(); index++) {
                final ResidentPersistentReopenedBarrel reopenedBarrel = base.barrels().get(index);
                final ResidentPersistentManifestEntry manifestEntry = manifestEntries.get(index);
                final ResidentPersistentBarrelFileReference barrelReference =
                        reopenedBarrel.barrel().fileReference();
                ResidentPersistentDocumentKeyIndexFileReference documentKeyReference =
                        reopenedBarrel.documentKeyIndex() == null
                                ? null
                                : reopenedBarrel.documentKeyIndex().reference();
                if (documentKeyReference == null && reopenedBarrel.barrel().postingIndex().identityIndex().hasKeys()) {
                    documentKeyReference = writeDocumentKeyIndexIfPresent(
                            storageRoot,
                            barrelReference,
                            reopenedBarrel.barrel().postingIndex(),
                            policy);
                    changed = true;
                } else if (documentKeyReference == null && manifestEntry.hasDocumentKeyIndexFileReference()) {
                    changed = true;
                }
                targetEntries.add(new ResidentPersistentLiveDocsTargetEntry(
                        barrelReference,
                        reopenedBarrel.liveDocs().liveDocs(),
                        documentKeyReference,
                        manifestEntry.hasPositionsFileReference()
                                ? manifestEntry.positionsFileReference()
                                : null,
                        manifestEntry.skipDirectoryFileReferencesCopy(),
                        manifestEntry.hasMandatoryLocalLexiconFileReference()
                                ? manifestEntry.mandatoryLocalLexiconFileReference()
                                : null,
                        manifestEntry.staticAttributes()));
            }
            if (!changed) {
                return base;
            }
            publishedResult = publishLiveDocsEntriesLocked(
                    storageRoot,
                    Math.addExact(baseGeneration, 1L),
                    baseGeneration,
                    baseManifest.nextBarrelId(),
                    targetEntries,
                    policy,
                    baseManifest.compatibility(),
                    bounds,
                    faultHook);
            return publishedResult;
        } catch (final IOException exception) {
            publicationFailure = exception;
            throw exception;
        } finally {
            closePublicationLock(publicationLock, publicationFailure, publishedResult, faultHook);
        }
    }

    static ResidentPersistentReopenResult publishOrderedMutation(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentLiveDocsPublicationEntry> existingEntries,
            final List<ResidentPersistentNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return publishOrderedMutation(
                storageRoot,
                baseGeneration,
                nextBarrelId,
                existingEntries,
                newEntries,
                compatibilityMetadata,
                policy,
                bounds,
                ResidentPersistentPublicationFaultHook.NO_OP);
    }

    static ResidentPersistentReopenResult publishOrderedMutation(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentLiveDocsPublicationEntry> existingEntries,
            final List<ResidentPersistentNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        return publishOrderedMutation(
                storageRoot,
                baseGeneration,
                nextBarrelId,
                existingEntries,
                newEntries,
                compatibilityMetadata,
                policy,
                bounds,
                faultHook,
                true);
    }

    static ResidentPersistentReopenResult publishOrderedMutation(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentLiveDocsPublicationEntry> existingEntries,
            final List<ResidentPersistentNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook,
            final boolean buildDocumentKeyIndexes) throws IOException {
        return publishOrderedMutation(
                storageRoot,
                baseGeneration,
                nextBarrelId,
                existingEntries,
                newEntries,
                compatibilityMetadata,
                policy,
                bounds,
                faultHook,
                buildDocumentKeyIndexes,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults());
    }

    static ResidentPersistentReopenResult publishOrderedMutation(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentLiveDocsPublicationEntry> existingEntries,
            final List<ResidentPersistentNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook,
            final boolean buildDocumentKeyIndexes,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentG5PositionProfile g5PositionProfile) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(existingEntries, "existingEntries");
        Objects.requireNonNull(newEntries, "newEntries");
        Objects.requireNonNull(compatibilityMetadata, "compatibilityMetadata");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(faultHook, "faultHook");
        Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        Objects.requireNonNull(skipDirectoryProfile, "skipDirectoryProfile");
        Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        Files.createDirectories(storageRoot);
        final PublicationLock publicationLock = acquireLock(storageRoot, policy);
        ResidentPersistentReopenResult publishedResult = null;
        IOException publicationFailure = null;
        try {
            publicationLock.validateOpen();
            final ResidentPersistentReopenResult base = reopen(storageRoot, bounds, compatibilityMetadata);
            final ResidentPersistentManifest baseManifest = base.manifestFile().manifest();
            if (base.current().manifestGeneration() != baseGeneration) {
                throw new ManifestCommitException("Persistent manifest base generation is stale.");
            }
            if (!baseManifest.compatibility().present()) {
                throw new ManifestCommitException(
                        "Legacy metadata-less persistent storage is not eligible for durable mutation publication.");
            }
            final long manifestGeneration = Math.addExact(baseGeneration, 1L);
            final ArrayList<ResidentPersistentLiveDocsTargetEntry> targetEntries =
                    liveDocsTargetEntries(base, existingEntries);
            validateNewBarrelEntries(baseManifest.nextBarrelId(), nextBarrelId, newEntries, bounds);
            preflightOrderedMutationPublication(
                    targetEntries,
                    newEntries,
                    baseManifest.compatibility(),
                    g5PositionProfile,
                    bounds);
            final ArrayList<ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel> stagedBarrels =
                    new ArrayList<>(newEntries.size());
            try {
                for (final ResidentPersistentNewBarrelPublicationEntry entry : newEntries) {
                    prepareAssignedBarrelTarget(
                            storageRoot,
                            baseManifest,
                            entry.barrelId(),
                            entry.barrelGeneration(),
                            policy);
                    stagedBarrels.add(ResidentPersistentBarrelWriter.stageAndReadReference(
                            storageRoot,
                            entry.barrelId(),
                            entry.barrelGeneration(),
                            entry.postingIndex(),
                            policy,
                            bounds,
                            g5DocIdCodecProfile,
                            skipDirectoryProfile,
                            g5PositionProfile,
                            faultHook,
                            ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT));
                }
                publishStagedBarrels(stagedBarrels, policy, faultHook);
                for (int index = 0; index < newEntries.size(); index++) {
                    final ResidentPersistentNewBarrelPublicationEntry entry = newEntries.get(index);
                    final ResidentPersistentBarrelFileReference reference = stagedBarrels.get(index).fileReference();
                    targetEntries.add(new ResidentPersistentLiveDocsTargetEntry(
                            reference,
                            entry.liveDocs(),
                            buildDocumentKeyIndexes
                                    ? writeDocumentKeyIndexIfPresent(
                                            storageRoot,
                                            reference,
                                            entry.postingIndex(),
                                            policy)
                                    : null,
                            stagedBarrels.get(index).positionsFileReference(),
                            stagedBarrels.get(index).skipDirectoryFileReferences(),
                            entry.buildMandatoryLocalLexicon()
                                    ? ResidentPersistentLocalLexiconWriter.writeMandatory(
                                            storageRoot,
                                            reference,
                                            entry.postingIndex(),
                                            policy,
                                            bounds)
                                    : null,
                            stagedBarrels.get(index).staticAttributes()));
                }
                publishedResult = publishLiveDocsEntriesLocked(
                        storageRoot,
                        manifestGeneration,
                        baseGeneration,
                        nextBarrelId,
                        targetEntries,
                        policy,
                        baseManifest.compatibility(),
                        bounds,
                        faultHook);
                return publishedResult;
            } catch (final IOException exception) {
                publicationFailure = exception;
                throw exception;
            } finally {
                discardStagedBarrelsAfterPublication(stagedBarrels, faultHook, publicationFailure, publishedResult);
            }
        } catch (final IOException exception) {
            publicationFailure = exception;
            throw exception;
        } finally {
            closePublicationLock(publicationLock, publicationFailure, publishedResult, faultHook);
        }
    }

    static ResidentPersistentReopenResult publishReplacement(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentLiveDocsPublicationEntry> retainedEntries,
            final List<ResidentPersistentNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        return publishReplacement(
                storageRoot,
                baseGeneration,
                nextBarrelId,
                retainedEntries,
                newEntries,
                compatibilityMetadata,
                policy,
                bounds,
                faultHook,
                true);
    }

    static ResidentPersistentReopenResult publishReplacement(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentLiveDocsPublicationEntry> retainedEntries,
            final List<ResidentPersistentNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook,
            final boolean buildDocumentKeyIndexes) throws IOException {
        return publishReplacement(
                storageRoot,
                baseGeneration,
                nextBarrelId,
                retainedEntries,
                newEntries,
                compatibilityMetadata,
                policy,
                bounds,
                faultHook,
                buildDocumentKeyIndexes,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults());
    }

    static ResidentPersistentReopenResult publishReplacement(
            final Path storageRoot,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentLiveDocsPublicationEntry> retainedEntries,
            final List<ResidentPersistentNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook,
            final boolean buildDocumentKeyIndexes,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentG5PositionProfile g5PositionProfile) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(retainedEntries, "retainedEntries");
        Objects.requireNonNull(newEntries, "newEntries");
        Objects.requireNonNull(compatibilityMetadata, "compatibilityMetadata");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(faultHook, "faultHook");
        Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        Objects.requireNonNull(skipDirectoryProfile, "skipDirectoryProfile");
        Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        Files.createDirectories(storageRoot);
        final PublicationLock publicationLock = acquireLock(storageRoot, policy);
        ResidentPersistentReopenResult publishedResult = null;
        IOException publicationFailure = null;
        try {
            publicationLock.validateOpen();
            final ResidentPersistentReopenResult base = reopen(storageRoot, bounds, compatibilityMetadata);
            final ResidentPersistentManifest baseManifest = base.manifestFile().manifest();
            if (base.current().manifestGeneration() != baseGeneration) {
                throw new ManifestCommitException("Persistent replacement base generation is stale.");
            }
            if (!baseManifest.compatibility().present()) {
                throw new ManifestCommitException(
                        "Legacy metadata-less persistent storage is not eligible for durable replacement publication.");
            }
            final long manifestGeneration = Math.addExact(baseGeneration, 1L);
            final ArrayList<ResidentPersistentLiveDocsTargetEntry> targetEntries =
                    retainedLiveDocsTargetEntries(base, retainedEntries);
            validateNewBarrelEntries(baseManifest.nextBarrelId(), nextBarrelId, newEntries, bounds);
            preflightOrderedMutationPublication(
                    targetEntries,
                    newEntries,
                    baseManifest.compatibility(),
                    g5PositionProfile,
                    bounds);
            final ArrayList<ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel> stagedBarrels =
                    new ArrayList<>(newEntries.size());
            try {
                for (final ResidentPersistentNewBarrelPublicationEntry entry : newEntries) {
                    prepareAssignedBarrelTarget(
                            storageRoot,
                            baseManifest,
                            entry.barrelId(),
                            entry.barrelGeneration(),
                            policy);
                    stagedBarrels.add(ResidentPersistentBarrelWriter.stageAndReadReference(
                            storageRoot,
                            entry.barrelId(),
                            entry.barrelGeneration(),
                            entry.postingIndex(),
                            policy,
                            bounds,
                            g5DocIdCodecProfile,
                            skipDirectoryProfile,
                            g5PositionProfile,
                            faultHook,
                            ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT));
                }
                publishStagedBarrels(stagedBarrels, policy, faultHook);
                for (int index = 0; index < newEntries.size(); index++) {
                    final ResidentPersistentNewBarrelPublicationEntry entry = newEntries.get(index);
                    final ResidentPersistentBarrelFileReference reference = stagedBarrels.get(index).fileReference();
                    targetEntries.add(new ResidentPersistentLiveDocsTargetEntry(
                            reference,
                            entry.liveDocs(),
                            buildDocumentKeyIndexes
                                    ? writeDocumentKeyIndexIfPresent(
                                            storageRoot,
                                            reference,
                                            entry.postingIndex(),
                                            policy)
                                    : null,
                            stagedBarrels.get(index).positionsFileReference(),
                            stagedBarrels.get(index).skipDirectoryFileReferences(),
                            entry.buildMandatoryLocalLexicon()
                                    ? ResidentPersistentLocalLexiconWriter.writeMandatory(
                                            storageRoot,
                                            reference,
                                            entry.postingIndex(),
                                            policy,
                                            bounds)
                                    : null,
                            stagedBarrels.get(index).staticAttributes()));
                }
                publishedResult = publishLiveDocsEntriesLocked(
                        storageRoot,
                        manifestGeneration,
                        baseGeneration,
                        nextBarrelId,
                        targetEntries,
                        policy,
                        baseManifest.compatibility(),
                        bounds,
                        faultHook);
                return publishedResult;
            } catch (final IOException exception) {
                publicationFailure = exception;
                throw exception;
            } finally {
                discardStagedBarrelsAfterPublication(stagedBarrels, faultHook, publicationFailure, publishedResult);
            }
        } catch (final IOException exception) {
            publicationFailure = exception;
            throw exception;
        } finally {
            closePublicationLock(publicationLock, publicationFailure, publishedResult, faultHook);
        }
    }

    static ResidentPersistentReopenResult reopen(final Path storageRoot) throws IOException {
        return reopen(storageRoot, ResidentPersistentResourceBounds.unboundedInternal());
    }

    static ResidentPersistentReopenResult reopen(
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return reopen(storageRoot, bounds, null);
    }

    static ResidentPersistentReopenResult reopen(
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata expectedCompatibility) throws IOException {
        return reopen(
                storageRoot,
                bounds,
                expectedCompatibility,
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT);
    }

    // Reopen creates immutable descriptor objects for each manifest entry by design; this is not a
    // posting/query hot loop, and avoiding these allocations would weaken snapshot ownership.
    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    static ResidentPersistentReopenResult reopen(
            final Path storageRoot,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata expectedCompatibility,
            final ResidentPersistentFieldTermLookupSelectionPolicy fieldTermLookupSelectionPolicy) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(fieldTermLookupSelectionPolicy, "fieldTermLookupSelectionPolicy");
        final ResidentPersistentCurrentPointer current = ResidentPersistentCurrentPointerReader.read(storageRoot);
        final Path manifestPath = storageRoot.resolve(current.manifestFileName());
        if (!Files.isRegularFile(manifestPath)) {
            throw new CorruptBarrelException("CURRENT points to a missing manifest file.");
        }
        final long manifestFileLength = Files.size(manifestPath);
        bounds.validateManifestBytes(manifestFileLength);
        if (manifestFileLength != current.manifestFileLength()) {
            throw new CorruptBarrelException("CURRENT manifest file length does not match the referenced manifest.");
        }
        if (ResidentPersistentIo.crc32c(manifestPath) != current.manifestChecksumCrc32c()) {
            throw new CorruptBarrelException("CURRENT manifest checksum does not match the referenced manifest.");
        }
        final ResidentPersistentManifestFile manifestFile =
                ResidentPersistentManifestReader.readManifestOnly(manifestPath, storageRoot, bounds);
        if (manifestFile.manifest().manifestGeneration() != current.manifestGeneration()) {
            throw new CorruptBarrelException("CURRENT generation does not match the referenced manifest.");
        }
        if (expectedCompatibility != null) {
            manifestFile.manifest().compatibility().validateMatches(expectedCompatibility);
        }
        final ArrayList<ResidentPersistentReopenedBarrel> reopened =
                new ArrayList<>(manifestFile.manifest().entries().size());
        final long mandatoryResidentBytes = mandatoryResidentBytes(
                manifestFileLength,
                manifestFile.manifest(),
                bounds);
        long optionalFieldTermLookupResidentBytes = 0L;
        long totalResidentBytes = manifestFileLength;
        bounds.validateTotalResidentBytes(totalResidentBytes);
        try {
            for (final ResidentPersistentManifestEntry entry : manifestFile.manifest().entries()) {
                final ResidentPersistentBarrelFileReference barrelReference = entry.barrelFileReference();
                final ResidentPersistentLiveDocsFileReference liveDocsReference =
                        entry.liveDocsFileReference(manifestFile.manifest().manifestGeneration());
                bounds.validateBarrelFileBytes(barrelReference.fileLength());
                bounds.validateLiveDocsBytes(liveDocsReference.fileLength());
                totalResidentBytes = Math.addExact(totalResidentBytes, barrelReference.fileLength());
                totalResidentBytes = Math.addExact(totalResidentBytes, liveDocsReference.fileLength());
                if (entry.hasDocumentKeyIndexFileReference()) {
                    bounds.validateBarrelFileBytes(entry.documentKeyIndexFileLength());
                    totalResidentBytes = Math.addExact(totalResidentBytes, entry.documentKeyIndexFileLength());
                }
                if (entry.hasMandatoryLocalLexiconFileReference()) {
                    bounds.validateLocalLexiconFileBytes(entry.localLexiconFileLength());
                    totalResidentBytes = Math.addExact(totalResidentBytes, entry.localLexiconFileLength());
                }
                if (entry.hasPositionsFileReference()) {
                    bounds.validatePositionsFileBytes(entry.positionsFileLength());
                    totalResidentBytes = Math.addExact(totalResidentBytes, entry.positionsFileLength());
                }
                final Path barrelPath = storageRoot.resolve(barrelReference.fileName());
                final Path liveDocsPath = storageRoot.resolve(liveDocsReference.fileName());
                final Path documentKeyPath = entry.hasDocumentKeyIndexFileReference()
                        ? storageRoot.resolve(entry.documentKeyIndexFileReference().fileName())
                        : null;
                final Path localLexiconPath = entry.hasMandatoryLocalLexiconFileReference()
                        ? storageRoot.resolve(entry.mandatoryLocalLexiconFileReference().fileName())
                        : null;
                final Path positionsPath = entry.hasPositionsFileReference()
                        ? storageRoot.resolve(entry.positionsFileReference().fileName())
                        : null;
                final ResidentPersistentEncodedBarrel readBarrel =
                        ResidentPersistentBarrelReader.read(barrelPath, barrelReference, bounds);
                final ResidentPersistentSkipDirectoryArtifact.TrustedReadResult skipReadResult =
                        ResidentPersistentSkipDirectoryArtifact.readTrustedSet(
                                storageRoot,
                                entry.skipDirectoryFileReferencesCopy(),
                                readBarrel.fileReference(),
                                readBarrel.postingIndex().termCount(),
                                bounds);
                final ResidentEncodedPostingIndex indexWithSkipDirectory =
                        readBarrel.postingIndex().withSkipDirectory(skipReadResult.directory());
                final ResidentPersistentSkipDirectoryFileReference[] trustedSkipReferences =
                        retainedTrustedSkipReferences(
                                skipReadResult.references(),
                                indexWithSkipDirectory.skipDirectoryTrustedLevelCount());
                for (final ResidentPersistentSkipDirectoryFileReference reference : trustedSkipReferences) {
                    totalResidentBytes = Math.addExact(totalResidentBytes, reference.fileLength());
                }
                ResidentEncodedPostingIndex postingIndex = null;
                try {
                    final ReopenedFieldTermLookupActivation fieldTermLookupActivation =
                            activateFieldTermLookupSidecarIfPresent(
                                    storageRoot,
                                    readBarrel.fileReference(),
                                    indexWithSkipDirectory,
                                    fieldTermLookupSelectionPolicy,
                                    bounds,
                                    Math.addExact(mandatoryResidentBytes, optionalFieldTermLookupResidentBytes));
                    postingIndex = fieldTermLookupActivation.postingIndex();
                    optionalFieldTermLookupResidentBytes = Math.addExact(
                            optionalFieldTermLookupResidentBytes,
                            fieldTermLookupActivation.persistentResidentBytes());
                    totalResidentBytes = Math.addExact(
                            totalResidentBytes,
                            fieldTermLookupActivation.persistentResidentBytes());
                    bounds.validateTotalResidentBytes(totalResidentBytes);
                    final ResidentPersistentEncodedBarrel barrel = new ResidentPersistentEncodedBarrel(
                            readBarrel.barrelId(),
                            readBarrel.barrelGeneration(),
                            postingIndex,
                            readBarrel.fileReference(),
                            readBarrel.canonicalTermEvidence(),
                            readBarrel.externalPositionsPresent());
                    validatePositionsReferencePresence(barrel, entry.hasPositionsFileReference());
                    final ResidentPersistentPositionsArtifact.Descriptor positionsDescriptor = positionsPath == null
                            ? null
                            : ResidentPersistentPositionsArtifact.readStructuralReferenced(
                                    positionsPath,
                                    entry.positionsFileReference(),
                                    barrel.fileReference(),
                                    bounds);
                    final ResidentPersistentLiveDocsFile liveDocs =
                            ResidentPersistentLiveDocsReader.read(liveDocsPath, liveDocsReference, bounds);
                    final ResidentPersistentDocumentKeyIndexFile documentKeyIndex = documentKeyPath == null
                            ? null
                            : ResidentPersistentDocumentKeyIndexReader.read(
                                    documentKeyPath,
                                    entry.documentKeyIndexFileReference(),
                                    ResidentDocumentKeyLookupIndex.fromIdentity(
                                            barrelReference.barrelId(),
                                            barrelReference.barrelGeneration(),
                                            barrel.postingIndex().identityIndex()),
                                    bounds);
                    final ResidentPersistentLocalLexiconSource mandatoryLocalLexiconSource =
                            localLexiconPath == null
                                    ? null
                                    : ResidentPersistentLocalLexiconSource.mandatory(
                                            localLexiconPath,
                                            entry.mandatoryLocalLexiconFileReference(),
                                            barrelReference,
                                            barrel.postingIndex(),
                                            bounds);
                    final ResidentPersistentLocalLexiconFileReference mandatoryLocalLexiconReference =
                            mandatoryLocalLexiconSource == null ? null : mandatoryLocalLexiconSource.reference();
                    validateReopenedEntry(entry, manifestFile.manifest().manifestGeneration(), barrel, liveDocs);
                    reopened.add(new ResidentPersistentReopenedBarrel(
                            barrel,
                            liveDocs,
                            documentKeyIndex,
                            entry.hasPositionsFileReference() ? entry.positionsFileReference() : null,
                            positionsDescriptor,
                            trustedSkipReferences,
                            mandatoryLocalLexiconReference,
                            mandatoryLocalLexiconSource,
                            entry.staticAttributes()));
                } catch (final IOException | CorruptBarrelException | ManifestCommitException
                        | IllegalArgumentException | IllegalStateException | ArithmeticException exception) {
                    if (postingIndex != null) {
                        closePostingIndexResourcesSuppressing(postingIndex, exception);
                    }
                    throw exception;
                }
            }
            return new ResidentPersistentReopenResult(current, manifestFile, reopened);
        } catch (final IOException | CorruptBarrelException | ManifestCommitException
                | IllegalArgumentException | IllegalStateException | ArithmeticException exception) {
            closeReopenedBarrelResourcesSuppressing(reopened, exception);
            throw exception;
        }
    }

    private static ReopenedFieldTermLookupActivation activateFieldTermLookupSidecarIfPresent(
            final Path storageRoot,
            final ResidentPersistentBarrelFileReference barrelReference,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentFieldTermLookupSelectionPolicy fieldTermLookupSelectionPolicy,
            final ResidentPersistentResourceBounds bounds,
            final long currentResidentBytes) {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(barrelReference, "barrelReference");
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(fieldTermLookupSelectionPolicy, "fieldTermLookupSelectionPolicy");
        Objects.requireNonNull(bounds, "bounds");
        if (fieldTermLookupSelectionPolicy.modeForTermCount(postingIndex.termCount())
                != ResidentPersistentFieldTermLookupMode.FULL_HASH) {
            return new ReopenedFieldTermLookupActivation(postingIndex, 0L);
        }
        final ResidentPersistentFieldTermLookupSidecarReference reference =
                ResidentPersistentFieldTermLookupSidecarReference.of(
                        barrelReference.barrelId(),
                        barrelReference.barrelGeneration());
        final Path sidecarPath = storageRoot.resolve(reference.fileName());
        if (!Files.isRegularFile(sidecarPath, LinkOption.NOFOLLOW_LINKS)) {
            return new ReopenedFieldTermLookupActivation(postingIndex, 0L);
        }
        final long sidecarFileLength;
        try {
            sidecarFileLength = Files.size(sidecarPath);
            bounds.validateTotalResidentBytes(Math.addExact(currentResidentBytes, sidecarFileLength));
        } catch (final IOException | CorruptBarrelException | ArithmeticException | IllegalArgumentException exception) {
            return new ReopenedFieldTermLookupActivation(postingIndex, 0L);
        }
        final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding ownerBinding =
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        barrelReference.barrelId(),
                        barrelReference.barrelGeneration(),
                        barrelReference.fileLength(),
                        barrelReference.checksumCrc32c());
        final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor;
        try {
            descriptor = ResidentPersistentFieldTermFullHashSidecar.readIfPresent(
                    sidecarPath,
                    ownerBinding,
                    fieldTermLookupSelectionPolicy.policyFingerprint());
        } catch (final IOException exception) {
            return new ReopenedFieldTermLookupActivation(postingIndex, 0L);
        }
        if (descriptor == null) {
            return new ReopenedFieldTermLookupActivation(postingIndex, 0L);
        }
        try {
            final ResidentEncodedPostingIndex acceleratedIndex =
                    postingIndex.withTrustedFieldTermFullHashLookupForReopen(descriptor);
            final long persistentSidecarBytes = descriptor.persistentBytes();
            if (persistentSidecarBytes != sidecarFileLength) {
                closeFieldTermLookupDescriptor(descriptor);
                return new ReopenedFieldTermLookupActivation(postingIndex, 0L);
            }
            return new ReopenedFieldTermLookupActivation(acceleratedIndex, persistentSidecarBytes);
        } catch (final ArithmeticException | CorruptBarrelException | IllegalArgumentException
                | UncheckedIOException exception) {
            closeFieldTermLookupDescriptor(descriptor);
            return new ReopenedFieldTermLookupActivation(postingIndex, 0L);
        }
    }

    private static void closeFieldTermLookupDescriptor(
            final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor) {
        try {
            descriptor.close();
        } catch (final IOException exception) {
            LOGGER.log(Level.FINE, "Rejected optional full-hash descriptor close failed.", exception);
        }
    }

    private static void closeReopenedBarrelResourcesSuppressing(
            final ArrayList<ResidentPersistentReopenedBarrel> reopened,
            final Exception primaryFailure) {
        for (final ResidentPersistentReopenedBarrel barrel : reopened) {
            closePostingIndexResourcesSuppressing(barrel.barrel().postingIndex(), primaryFailure);
        }
    }

    private static void closePostingIndexResourcesSuppressing(
            final ResidentEncodedPostingIndex postingIndex,
            final Exception primaryFailure) {
        try {
            postingIndex.closeOwnedResources();
        } catch (final IllegalStateException exception) {
            primaryFailure.addSuppressed(exception);
        }
    }

    private static long mandatoryResidentBytes(
            final long manifestFileLength,
            final ResidentPersistentManifest manifest,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(bounds, "bounds");
        long total = manifestFileLength;
        for (final ResidentPersistentManifestEntry entry : manifest.entries()) {
            bounds.validateBarrelFileBytes(entry.barrelFileLength());
            total = Math.addExact(total, entry.barrelFileLength());
            bounds.validateLiveDocsBytes(entry.liveDocsFileLength());
            total = Math.addExact(total, entry.liveDocsFileLength());
            if (entry.hasDocumentKeyIndexFileReference()) {
                bounds.validateBarrelFileBytes(entry.documentKeyIndexFileLength());
                total = Math.addExact(total, entry.documentKeyIndexFileLength());
            }
            if (entry.hasMandatoryLocalLexiconFileReference()) {
                bounds.validateLocalLexiconFileBytes(entry.localLexiconFileLength());
                total = Math.addExact(total, entry.localLexiconFileLength());
            }
            if (entry.hasPositionsFileReference()) {
                bounds.validatePositionsFileBytes(entry.positionsFileLength());
                total = Math.addExact(total, entry.positionsFileLength());
            }
            final ResidentPersistentSkipDirectoryFileReference[] skipReferences =
                    entry.skipDirectoryFileReferencesCopy();
            for (final ResidentPersistentSkipDirectoryFileReference skipReference : skipReferences) {
                bounds.validateBarrelFileBytes(skipReference.fileLength());
                total = Math.addExact(total, skipReference.fileLength());
            }
        }
        return total;
    }

    private static ResidentPersistentSkipDirectoryFileReference[] retainedTrustedSkipReferences(
            final ResidentPersistentSkipDirectoryFileReference[] structurallyTrustedReferences,
            final int semanticallyTrustedLevelCount) {
        if (semanticallyTrustedLevelCount <= 0 || structurallyTrustedReferences.length == 0) {
            return new ResidentPersistentSkipDirectoryFileReference[0];
        }
        if (semanticallyTrustedLevelCount > structurallyTrustedReferences.length) {
            throw new CorruptBarrelException("Trusted skip-directory level count exceeds manifest references.");
        }
        if (semanticallyTrustedLevelCount == structurallyTrustedReferences.length) {
            return structurallyTrustedReferences;
        }
        final ResidentPersistentSkipDirectoryFileReference[] retained =
                new ResidentPersistentSkipDirectoryFileReference[semanticallyTrustedLevelCount];
        System.arraycopy(structurallyTrustedReferences, 0, retained, 0, semanticallyTrustedLevelCount);
        return retained;
    }

    private static void prepareAssignedBarrelTarget(
            final Path storageRoot,
            final ResidentPersistentManifest baseManifest,
            final long barrelId,
            final long barrelGeneration,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        if (barrelId < baseManifest.nextBarrelId()) {
            throw new ManifestCommitException("Assigned persistent barrel id is already active or obsolete.");
        }
        final String fileName = ResidentPersistentFormat.barrelFileName(barrelId, barrelGeneration);
        if (baseManifestContainsBarrelFile(baseManifest, fileName)) {
            throw new ManifestCommitException("Assigned persistent barrel file is already referenced by CURRENT.");
        }
        final Path target = storageRoot.resolve(fileName);
        boolean deleted = false;
        if (Files.exists(target)) {
            Files.delete(target);
            deleted = true;
        }
        final Path sidecarTarget = storageRoot.resolve(
                ResidentPersistentFieldTermLookupSidecarReference.fileName(barrelId, barrelGeneration));
        if (Files.exists(sidecarTarget)) {
            Files.delete(sidecarTarget);
            deleted = true;
        }
        if (deleted) {
            ResidentPersistentIo.forceDirectory(storageRoot, policy);
        }
    }

    private static boolean baseManifestContainsBarrelFile(
            final ResidentPersistentManifest baseManifest,
            final String fileName) {
        for (final ResidentPersistentManifestEntry entry : baseManifest.entries()) {
            if (entry.barrelFileReference().fileName().equals(fileName)) {
                return true;
            }
        }
        return false;
    }

    private static ResidentEncodedPostingIndex buildAddedIndex(
            final DocumentInput document,
            final DocumentIngestCompiler compiler,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentResourceBounds bounds) {
        final PreparedIngestDocument preparedDocument = compiler.compile(document);
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(barrelConfig);
        final BarrelAddResult result = assembler.tryAdd(preparedDocument);
        if (result.status() != BarrelAddStatus.ADDED) {
            throw new IllegalArgumentException("Document exceeds resident barrel capacity.");
        }
        final ResidentBarrel barrel = assembler.seal();
        final ResidentEncodedPostingIndex postingIndex = ResidentEncodedPostingIndex.build(barrel, schemaSnapshot);
        validateAddedIndex(postingIndex, bounds);
        return postingIndex;
    }

    private static void validateAddedIndex(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentResourceBounds bounds) {
        bounds.validateBarrelTermCount(postingIndex.termCount());
        bounds.validateBarrelPhysicalPageCount(postingIndex.physicalPageCount());
        bounds.validateBarrelSliceCount(postingIndex.sliceCount());
        bounds.validatePayloadBytes(postingIndex.payloadBytes());
    }

    private static ResidentPersistentReopenResult publishEntriesLocked(
            final Path storageRoot,
            final long manifestGeneration,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentPublicationEntry> entries,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentManifestCompatibility compatibility,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        preflightPublicationEntries(entries, compatibility, bounds);
        final ArrayList<ResidentPersistentManifestEntry> manifestEntries = new ArrayList<>(entries.size());
        final ArrayList<ResidentPersistentPublicationEntry> sortedEntries = new ArrayList<>(entries);
        sortedEntries.sort(Comparator.comparingLong(ResidentPersistentPublicationEntry::barrelId));
        for (final ResidentPersistentPublicationEntry entry : sortedEntries) {
            manifestEntries.add(publishEntry(storageRoot, manifestGeneration, entry, policy, bounds, faultHook));
        }
        final ResidentPersistentManifest manifest = new ResidentPersistentManifest(
                manifestGeneration,
                baseGeneration,
                nextBarrelId,
                manifestEntries,
                compatibility);
        faultHook.onFaultPoint(
                ResidentPersistentPublicationFaultPoint.AFTER_LIVE_DOCS_PREPARED_BEFORE_MANIFEST_TEMP_WRITE,
                storageRoot,
                null,
                manifestGeneration);
        final Path manifestFile = ResidentPersistentManifestWriter.write(storageRoot, manifest, policy, faultHook);
        final ResidentPersistentManifestFile manifestReadBack =
                ResidentPersistentManifestReader.read(manifestFile, storageRoot, bounds);
        validateTargetResidentBytes(manifestReadBack, bounds);
        final ResidentPersistentCurrentPointer pointer = new ResidentPersistentCurrentPointer(
                manifestGeneration,
                manifestFile.getFileName().toString(),
                manifestReadBack.fileLength(),
                manifestReadBack.fileChecksumCrc32c());
        ResidentPersistentCurrentPointerWriter.write(storageRoot, pointer, policy, faultHook);
        try {
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.BEFORE_POST_CURRENT_REOPEN_VALIDATION,
                    storageRoot,
                    manifestFile,
                    manifestGeneration);
            return reopen(storageRoot, bounds);
        } catch (final IOException | CorruptBarrelException | ManifestCommitException | IllegalArgumentException exception) {
            throw new ResidentPersistentPostCurrentPublicationException(
                    "Persistent publication failed while validating the generation referenced by CURRENT.",
                    exception);
        }
    }

    private static ResidentPersistentReopenResult publishLiveDocsEntriesLocked(
            final Path storageRoot,
            final long manifestGeneration,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentLiveDocsTargetEntry> entries,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentManifestCompatibility compatibility,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        preflightLiveDocsOnlyPublication(entries, compatibility, bounds);
        final ArrayList<ResidentPersistentManifestEntry> manifestEntries = new ArrayList<>(entries.size());
        final ArrayList<ResidentPersistentLiveDocsTargetEntry> sortedEntries = new ArrayList<>(entries);
        sortedEntries.sort(Comparator.comparingLong(entry -> entry.barrelReference().barrelId()));
        for (final ResidentPersistentLiveDocsTargetEntry entry : sortedEntries) {
            manifestEntries.add(publishLiveDocsEntry(storageRoot, manifestGeneration, entry, policy, bounds, faultHook));
        }
        final ResidentPersistentManifest manifest = new ResidentPersistentManifest(
                manifestGeneration,
                baseGeneration,
                nextBarrelId,
                manifestEntries,
                compatibility);
        faultHook.onFaultPoint(
                ResidentPersistentPublicationFaultPoint.AFTER_LIVE_DOCS_PREPARED_BEFORE_MANIFEST_TEMP_WRITE,
                storageRoot,
                null,
                manifestGeneration);
        final Path manifestFile = ResidentPersistentManifestWriter.write(storageRoot, manifest, policy, faultHook);
        final ResidentPersistentManifestFile manifestReadBack =
                ResidentPersistentManifestReader.read(manifestFile, storageRoot, bounds);
        validateTargetResidentBytes(manifestReadBack, bounds);
        final ResidentPersistentCurrentPointer pointer = new ResidentPersistentCurrentPointer(
                manifestGeneration,
                manifestFile.getFileName().toString(),
                manifestReadBack.fileLength(),
                manifestReadBack.fileChecksumCrc32c());
        ResidentPersistentCurrentPointerWriter.write(storageRoot, pointer, policy, faultHook);
        try {
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.BEFORE_POST_CURRENT_REOPEN_VALIDATION,
                    storageRoot,
                    manifestFile,
                    manifestGeneration);
            return reopen(storageRoot, bounds);
        } catch (final IOException | CorruptBarrelException | ManifestCommitException | IllegalArgumentException exception) {
            throw new ResidentPersistentPostCurrentPublicationException(
                    "Persistent publication failed while validating the generation referenced by CURRENT.",
                    exception);
        }
    }

    private static void validateTargetResidentBytes(
            final ResidentPersistentManifestFile manifestFile,
            final ResidentPersistentResourceBounds bounds) {
        long totalResidentBytes = manifestFile.fileLength();
        bounds.validateManifestBytes(manifestFile.fileLength());
        bounds.validateTotalResidentBytes(totalResidentBytes);
        for (final ResidentPersistentManifestEntry entry : manifestFile.manifest().entries()) {
            bounds.validateBarrelFileBytes(entry.barrelFileLength());
            bounds.validateLiveDocsBytes(entry.liveDocsFileLength());
            totalResidentBytes = Math.addExact(totalResidentBytes, entry.barrelFileLength());
            totalResidentBytes = Math.addExact(totalResidentBytes, entry.liveDocsFileLength());
            if (entry.hasDocumentKeyIndexFileReference()) {
                totalResidentBytes = Math.addExact(totalResidentBytes, entry.documentKeyIndexFileLength());
            }
            if (entry.hasMandatoryLocalLexiconFileReference()) {
                bounds.validateLocalLexiconFileBytes(entry.localLexiconFileLength());
                totalResidentBytes = Math.addExact(totalResidentBytes, entry.localLexiconFileLength());
            }
            if (entry.hasPositionsFileReference()) {
                bounds.validatePositionsFileBytes(entry.positionsFileLength());
                totalResidentBytes = Math.addExact(totalResidentBytes, entry.positionsFileLength());
            }
            bounds.validateTotalResidentBytes(totalResidentBytes);
        }
    }

    private static void preflightPublicationEntries(
            final List<ResidentPersistentPublicationEntry> entries,
            final ResidentPersistentManifestCompatibility compatibility,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final PreflightResidentBytes preflight = preflightForTarget(
                entries.size(),
                compatibility,
                hasMandatoryPublicationLocalLexicon(entries),
                hasPublicationPositionsArtifactReference(entries),
                hasPublicationSkipDirectoryReference(entries),
                hasPublicationStaticAttributes(entries),
                bounds);
        for (final ResidentPersistentPublicationEntry entry : entries) {
            final Path barrelPath = entry.barrelFile();
            final long barrelFileLength = Files.size(barrelPath);
            final long liveDocsFileLength = entry.liveDocs().persistentFileLength();
            bounds.validateBarrelFileBytes(barrelFileLength);
            bounds.validateLiveDocsBytes(liveDocsFileLength);
            preflight.add(barrelFileLength, liveDocsFileLength);
            if (entry.buildMandatoryLocalLexicon()) {
                final ResidentPersistentEncodedBarrel barrel =
                        ResidentPersistentBarrelReader.read(barrelPath, bounds);
                preflight.add(ResidentPersistentLocalLexicon.estimatedFileLength(
                        ResidentPersistentCanonicalTermEvidence.materialize(barrel.canonicalTermEvidence()),
                        bounds));
            } else if (entry.mandatoryLocalLexiconReference() != null) {
                bounds.validateLocalLexiconFileBytes(entry.mandatoryLocalLexiconReference().fileLength());
                preflight.add(entry.mandatoryLocalLexiconReference().fileLength());
            }
            if (entry.positionsFileReference() != null) {
                bounds.validatePositionsFileBytes(entry.positionsFileReference().fileLength());
                preflight.add(entry.positionsFileReference().fileLength());
            }
            for (final ResidentPersistentSkipDirectoryFileReference reference : entry.skipDirectoryFileReferences()) {
                bounds.validateBarrelFileBytes(reference.fileLength());
                preflight.add(reference.fileLength());
            }
        }
    }

    private static ArrayList<ResidentPersistentLiveDocsTargetEntry> liveDocsTargetEntries(
            final ResidentPersistentReopenResult base,
            final List<ResidentPersistentLiveDocsPublicationEntry> entries) {
        final List<ResidentPersistentReopenedBarrel> reopenedBarrels = base.barrels();
        final List<ResidentPersistentManifestEntry> manifestEntries = base.manifestFile().manifest().entries();
        if (entries.size() != reopenedBarrels.size()) {
            throw new ManifestCommitException(
                    "Persistent liveDocs-only publication must include every active barrel.");
        }
        final ArrayList<ResidentPersistentLiveDocsPublicationEntry> sortedEntries =
                new ArrayList<>(entries.size());
        for (int index = 0; index < entries.size(); index++) {
            sortedEntries.add(Objects.requireNonNull(entries.get(index), "entries[" + index + "]"));
        }
        sortedEntries.sort(Comparator.comparingLong(ResidentPersistentLiveDocsPublicationEntry::barrelId));
        final ArrayList<ResidentPersistentLiveDocsTargetEntry> targetEntries =
                new ArrayList<>(reopenedBarrels.size());
        for (int index = 0; index < reopenedBarrels.size(); index++) {
            final ResidentPersistentReopenedBarrel reopenedBarrel = reopenedBarrels.get(index);
            final ResidentPersistentBarrelFileReference barrelReference =
                    reopenedBarrel.barrel().fileReference();
            final ResidentPersistentLiveDocsPublicationEntry entry = sortedEntries.get(index);
            if (entry.barrelId() != barrelReference.barrelId()
                    || entry.barrelGeneration() != barrelReference.barrelGeneration()) {
                throw new ManifestCommitException(
                        "Persistent liveDocs-only publication does not match the active barrel set.");
            }
            if (entry.liveDocs().maxDoc() != barrelReference.maxDoc()) {
                throw new ManifestCommitException(
                        "Persistent liveDocs-only publication maxDoc does not match the active barrel.");
            }
            targetEntries.add(new ResidentPersistentLiveDocsTargetEntry(
                    barrelReference,
                    entry.liveDocs(),
                    manifestEntries.get(index).hasDocumentKeyIndexFileReference()
                            ? manifestEntries.get(index).documentKeyIndexFileReference()
                            : null,
                    manifestEntries.get(index).hasPositionsFileReference()
                            ? manifestEntries.get(index).positionsFileReference()
                            : null,
                    reopenedBarrel.skipDirectoryFileReferences(),
                    manifestEntries.get(index).hasMandatoryLocalLexiconFileReference()
                            ? manifestEntries.get(index).mandatoryLocalLexiconFileReference()
                            : null,
                    manifestEntries.get(index).staticAttributes()));
        }
        return targetEntries;
    }

    private static ArrayList<ResidentPersistentLiveDocsTargetEntry> retainedLiveDocsTargetEntries(
            final ResidentPersistentReopenResult base,
            final List<ResidentPersistentLiveDocsPublicationEntry> entries) {
        final List<ResidentPersistentReopenedBarrel> reopenedBarrels = base.barrels();
        final List<ResidentPersistentManifestEntry> manifestEntries = base.manifestFile().manifest().entries();
        final ArrayList<ResidentPersistentLiveDocsPublicationEntry> sortedEntries =
                new ArrayList<>(entries.size());
        for (int index = 0; index < entries.size(); index++) {
            sortedEntries.add(Objects.requireNonNull(entries.get(index), "entries[" + index + "]"));
        }
        sortedEntries.sort(Comparator.comparingLong(ResidentPersistentLiveDocsPublicationEntry::barrelId));
        final ArrayList<ResidentPersistentLiveDocsTargetEntry> targetEntries =
                new ArrayList<>(sortedEntries.size());
        int baseIndex = 0;
        long previousBarrelId = -1L;
        for (final ResidentPersistentLiveDocsPublicationEntry entry : sortedEntries) {
            if (entry.barrelId() <= previousBarrelId) {
                throw new ManifestCommitException("Persistent replacement retained duplicate barrel ids.");
            }
            previousBarrelId = entry.barrelId();
            while (baseIndex < reopenedBarrels.size()
                    && reopenedBarrels.get(baseIndex).barrel().fileReference().barrelId() < entry.barrelId()) {
                baseIndex++;
            }
            if (baseIndex >= reopenedBarrels.size()) {
                throw new ManifestCommitException("Persistent replacement retained a missing active barrel.");
            }
            final ResidentPersistentReopenedBarrel reopenedBarrel = reopenedBarrels.get(baseIndex);
            final ResidentPersistentBarrelFileReference barrelReference =
                    reopenedBarrel.barrel().fileReference();
            if (entry.barrelId() != barrelReference.barrelId()
                    || entry.barrelGeneration() != barrelReference.barrelGeneration()) {
                throw new ManifestCommitException("Persistent replacement retained barrel metadata is stale.");
            }
            if (entry.liveDocs().maxDoc() != barrelReference.maxDoc()) {
                throw new ManifestCommitException(
                        "Persistent replacement retained liveDocs maxDoc does not match the active barrel.");
            }
            targetEntries.add(new ResidentPersistentLiveDocsTargetEntry(
                    barrelReference,
                    entry.liveDocs(),
                    manifestEntries.get(baseIndex).hasDocumentKeyIndexFileReference()
                            ? manifestEntries.get(baseIndex).documentKeyIndexFileReference()
                            : null,
                    manifestEntries.get(baseIndex).hasPositionsFileReference()
                            ? manifestEntries.get(baseIndex).positionsFileReference()
                            : null,
                    reopenedBarrel.skipDirectoryFileReferences(),
                    manifestEntries.get(baseIndex).hasMandatoryLocalLexiconFileReference()
                            ? manifestEntries.get(baseIndex).mandatoryLocalLexiconFileReference()
                            : null,
                    manifestEntries.get(baseIndex).staticAttributes()));
            baseIndex++;
        }
        return targetEntries;
    }

    private static void validateNewBarrelEntries(
            final long baseNextBarrelId,
            final long targetNextBarrelId,
            final List<ResidentPersistentNewBarrelPublicationEntry> entries,
            final ResidentPersistentResourceBounds bounds) {
        long expectedBarrelId = baseNextBarrelId;
        for (int index = 0; index < entries.size(); index++) {
            final ResidentPersistentNewBarrelPublicationEntry entry =
                    Objects.requireNonNull(entries.get(index), "entries[" + index + "]");
            if (entry.barrelId() != expectedBarrelId || entry.barrelGeneration() != expectedBarrelId) {
                throw new ManifestCommitException(
                        "Persistent mutation new barrel ids must be contiguous from the base nextBarrelId.");
            }
            validateAddedIndex(entry.postingIndex(), bounds);
            if (entry.buildMandatoryLocalLexicon() && entry.postingIndex().canonicalTermEvidence().count() == 0) {
                throw new ManifestCommitException(
                        "Mandatory local lexicon publication requires canonical term bytes.");
            }
            expectedBarrelId = Math.addExact(expectedBarrelId, 1L);
        }
        if (targetNextBarrelId != expectedBarrelId) {
            throw new ManifestCommitException("Persistent mutation target nextBarrelId is inconsistent.");
        }
    }

    private static void preflightLiveDocsOnlyPublication(
            final List<ResidentPersistentLiveDocsTargetEntry> entries,
            final ResidentPersistentManifestCompatibility compatibility,
            final ResidentPersistentResourceBounds bounds) {
        final PreflightResidentBytes preflight = preflightForTarget(
                entries.size(),
                compatibility,
                hasMandatoryLiveDocsLocalLexicon(entries),
                hasLiveDocsPositionsArtifactReference(entries),
                hasLiveDocsSkipDirectoryReference(entries),
                hasLiveDocsStaticAttributes(entries),
                bounds);
        for (final ResidentPersistentLiveDocsTargetEntry entry : entries) {
            final ResidentPersistentBarrelFileReference barrelReference = entry.barrelReference();
            final long liveDocsFileLength = entry.liveDocs().persistentFileLength();
            bounds.validateBarrelFileBytes(barrelReference.fileLength());
            bounds.validateLiveDocsBytes(liveDocsFileLength);
            preflight.add(barrelReference.fileLength(), liveDocsFileLength);
            if (entry.documentKeyIndexReference() != null) {
                bounds.validateBarrelFileBytes(entry.documentKeyIndexReference().fileLength());
            }
            if (entry.mandatoryLocalLexiconReference() != null) {
                bounds.validateLocalLexiconFileBytes(entry.mandatoryLocalLexiconReference().fileLength());
                preflight.add(entry.mandatoryLocalLexiconReference().fileLength());
            }
            if (entry.positionsFileReference() != null) {
                bounds.validatePositionsFileBytes(entry.positionsFileReference().fileLength());
                preflight.add(entry.positionsFileReference().fileLength());
            }
            for (final ResidentPersistentSkipDirectoryFileReference reference : entry.skipDirectoryFileReferences()) {
                bounds.validateBarrelFileBytes(reference.fileLength());
                preflight.add(reference.fileLength());
            }
        }
    }

    private static void preflightOrderedMutationPublication(
            final List<ResidentPersistentLiveDocsTargetEntry> existingEntries,
            final List<ResidentPersistentNewBarrelPublicationEntry> newEntries,
            final ResidentPersistentManifestCompatibility compatibility,
            final ResidentG5PositionProfile g5PositionProfile,
            final ResidentPersistentResourceBounds bounds) {
        final PreflightResidentBytes preflight = preflightForTarget(
                Math.addExact(existingEntries.size(), newEntries.size()),
                compatibility,
                hasMandatoryLocalLexicon(existingEntries, newEntries),
                hasLiveDocsPositionsArtifactReference(existingEntries) || hasNewBarrelPositions(newEntries),
                hasLiveDocsSkipDirectoryReference(existingEntries),
                hasLiveDocsStaticAttributes(existingEntries)
                        || g5PositionProfile.overflowPolicy()
                                == ResidentPositionOverflowPolicy.TRUNCATE_WITH_DIAGNOSTIC,
                bounds);
        for (final ResidentPersistentLiveDocsTargetEntry entry : existingEntries) {
            final ResidentPersistentBarrelFileReference barrelReference = entry.barrelReference();
            final long liveDocsFileLength = entry.liveDocs().persistentFileLength();
            bounds.validateBarrelFileBytes(barrelReference.fileLength());
            bounds.validateLiveDocsBytes(liveDocsFileLength);
            preflight.add(barrelReference.fileLength(), liveDocsFileLength);
            if (entry.documentKeyIndexReference() != null) {
                bounds.validateBarrelFileBytes(entry.documentKeyIndexReference().fileLength());
            }
            if (entry.mandatoryLocalLexiconReference() != null) {
                bounds.validateLocalLexiconFileBytes(entry.mandatoryLocalLexiconReference().fileLength());
                preflight.add(entry.mandatoryLocalLexiconReference().fileLength());
            }
            if (entry.positionsFileReference() != null) {
                bounds.validatePositionsFileBytes(entry.positionsFileReference().fileLength());
                preflight.add(entry.positionsFileReference().fileLength());
            }
        }
        for (final ResidentPersistentNewBarrelPublicationEntry entry : newEntries) {
            final long barrelFileLength = ResidentPersistentBarrelWriter.estimatedFileLength(
                    entry.postingIndex(),
                    bounds);
            final long liveDocsFileLength = entry.liveDocs().persistentFileLength();
            bounds.validateBarrelFileBytes(barrelFileLength);
            bounds.validateLiveDocsBytes(liveDocsFileLength);
            preflight.add(barrelFileLength, liveDocsFileLength);
            if (entry.buildMandatoryLocalLexicon()) {
                preflight.add(ResidentPersistentLocalLexicon.estimatedFileLength(
                        entry.postingIndex().canonicalTermEvidence(),
                        bounds));
            }
            final long positionsFileLength = ResidentPersistentBarrelWriter.estimatedPositionsFileLength(
                    entry.postingIndex(),
                    bounds);
            if (positionsFileLength > 0L) {
                preflight.add(positionsFileLength);
            }
            final long fieldTermLookupSidecarFileLength =
                    ResidentPersistentBarrelWriter.estimatedFieldTermLookupSidecarFileLength(
                            entry.postingIndex(),
                            ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT);
            if (fieldTermLookupSidecarFileLength > 0L) {
                preflight.add(fieldTermLookupSidecarFileLength);
            }
        }
    }

    private static PreflightResidentBytes preflightForTarget(
            final int entryCount,
            final ResidentPersistentManifestCompatibility compatibility,
            final boolean hasMandatoryLocalLexicon,
            final boolean hasPositionsArtifactReference,
            final boolean hasSkipDirectoryReference,
            final boolean hasStaticAttributes,
            final ResidentPersistentResourceBounds bounds) {
        bounds.validateActiveBarrelCount(entryCount);
        final long manifestFileLength = ResidentPersistentManifestWriter.estimatedFileLength(
                entryCount,
                compatibility,
                hasMandatoryLocalLexicon,
                hasPositionsArtifactReference,
                hasSkipDirectoryReference,
                hasStaticAttributes);
        bounds.validateManifestBytes(manifestFileLength);
        bounds.validateTotalResidentBytes(manifestFileLength);
        return new PreflightResidentBytes(manifestFileLength, bounds);
    }

    private static boolean hasMandatoryReopenedLocalLexicon(final List<ResidentPersistentReopenedBarrel> entries) {
        for (final ResidentPersistentReopenedBarrel entry : entries) {
            if (entry.mandatoryLocalLexiconReference() != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasReopenedPositionsArtifactReference(final List<ResidentPersistentReopenedBarrel> entries) {
        for (final ResidentPersistentReopenedBarrel entry : entries) {
            if (entry.positionsFileReference() != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasReopenedSkipDirectoryReference(final List<ResidentPersistentReopenedBarrel> entries) {
        for (final ResidentPersistentReopenedBarrel entry : entries) {
            if (entry.skipDirectoryFileReferences().length > 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasReopenedStaticAttributes(final List<ResidentPersistentReopenedBarrel> entries) {
        for (final ResidentPersistentReopenedBarrel entry : entries) {
            if (entry.staticAttributes().hasAttributes()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasPositionalFields(final SchemaSnapshot schemaSnapshot) {
        for (final FieldDefinition field : schemaSnapshot.fields()) {
            if (field.capabilities().contains(FieldCapability.POSITIONAL_SEARCH)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMandatoryPublicationLocalLexicon(
            final List<ResidentPersistentPublicationEntry> entries) {
        for (final ResidentPersistentPublicationEntry entry : entries) {
            if (entry.buildMandatoryLocalLexicon() || entry.mandatoryLocalLexiconReference() != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasPublicationPositionsArtifactReference(
            final List<ResidentPersistentPublicationEntry> entries) {
        for (final ResidentPersistentPublicationEntry entry : entries) {
            if (entry.positionsFileReference() != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasPublicationSkipDirectoryReference(
            final List<ResidentPersistentPublicationEntry> entries) {
        for (final ResidentPersistentPublicationEntry entry : entries) {
            if (entry.skipDirectoryFileReferences().length > 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasPublicationStaticAttributes(
            final List<ResidentPersistentPublicationEntry> entries) {
        for (final ResidentPersistentPublicationEntry entry : entries) {
            if (entry.staticAttributes().hasAttributes()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMandatoryLiveDocsLocalLexicon(
            final List<ResidentPersistentLiveDocsTargetEntry> entries) {
        for (final ResidentPersistentLiveDocsTargetEntry entry : entries) {
            if (entry.mandatoryLocalLexiconReference() != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasLiveDocsPositionsArtifactReference(
            final List<ResidentPersistentLiveDocsTargetEntry> entries) {
        for (final ResidentPersistentLiveDocsTargetEntry entry : entries) {
            if (entry.positionsFileReference() != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasLiveDocsSkipDirectoryReference(
            final List<ResidentPersistentLiveDocsTargetEntry> entries) {
        for (final ResidentPersistentLiveDocsTargetEntry entry : entries) {
            if (entry.skipDirectoryFileReferences().length > 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasLiveDocsStaticAttributes(
            final List<ResidentPersistentLiveDocsTargetEntry> entries) {
        for (final ResidentPersistentLiveDocsTargetEntry entry : entries) {
            if (entry.staticAttributes().hasAttributes()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasNewBarrelPositions(final List<ResidentPersistentNewBarrelPublicationEntry> entries) {
        for (final ResidentPersistentNewBarrelPublicationEntry entry : entries) {
            if (entry.postingIndex().hasPositionalEvidence()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMandatoryLocalLexicon(
            final List<ResidentPersistentLiveDocsTargetEntry> existingEntries,
            final List<ResidentPersistentNewBarrelPublicationEntry> newEntries) {
        for (final ResidentPersistentLiveDocsTargetEntry entry : existingEntries) {
            if (entry.mandatoryLocalLexiconReference() != null) {
                return true;
            }
        }
        for (final ResidentPersistentNewBarrelPublicationEntry entry : newEntries) {
            if (entry.buildMandatoryLocalLexicon()) {
                return true;
            }
        }
        return false;
    }

    private static void publishStagedBarrels(
            final List<ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel> stagedBarrels,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        for (final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel stagedBarrel : stagedBarrels) {
            stagedBarrel.publish(policy, faultHook);
        }
    }

    private static void discardStagedBarrels(
            final List<ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel> stagedBarrels,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        IOException failure = null;
        for (final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel stagedBarrel : stagedBarrels) {
            try {
                stagedBarrel.discard(faultHook);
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

    private static void discardStagedBarrelsAfterPublication(
            final List<ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel> stagedBarrels,
            final ResidentPersistentPublicationFaultHook faultHook,
            final IOException publicationFailure,
            final ResidentPersistentReopenResult publishedResult) throws IOException {
        try {
            discardStagedBarrels(stagedBarrels, faultHook);
        } catch (final IOException cleanupFailure) {
            if (publicationFailure != null) {
                publicationFailure.addSuppressed(cleanupFailure);
                return;
            }
            if (publishedResult == null) {
                throw cleanupFailure;
            }
        }
    }

    private static void closePublicationLock(
            final PublicationLock publicationLock,
            final IOException publicationFailure,
            final ResidentPersistentReopenResult publishedResult,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        try {
            faultHook.onFaultPoint(
                    ResidentPersistentPublicationFaultPoint.BEFORE_PUBLICATION_LOCK_CLOSE,
                    null,
                    null,
                    publishedResult == null ? -1L : publishedResult.current().manifestGeneration());
            publicationLock.close();
        } catch (final IOException cleanupFailure) {
            if (publicationFailure != null) {
                publicationFailure.addSuppressed(cleanupFailure);
                return;
            }
            if (publishedResult == null) {
                throw cleanupFailure;
            }
        }
    }

    private static ResidentPersistentManifestEntry publishEntry(
            final Path storageRoot,
            final long manifestGeneration,
            final ResidentPersistentPublicationEntry entry,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        final Path barrelPath = storageRoot.resolve(entry.barrelFile().getFileName());
        if (!barrelPath.normalize().equals(entry.barrelFile().normalize())) {
            throw new IllegalArgumentException("Publication barrel file must be located directly in the storage root.");
        }
        final ResidentPersistentEncodedBarrel barrel = ResidentPersistentBarrelReader.read(barrelPath, bounds);
        if (barrel.barrelId() != entry.barrelId() || barrel.barrelGeneration() != entry.barrelGeneration()) {
            throw new IllegalArgumentException("Publication entry identity does not match the referenced barrel.");
        }
        validatePositionsReferencePresence(barrel, entry.positionsFileReference() != null);
        final int maxDoc = barrel.postingIndex().maxDoc();
        if (entry.liveDocs().maxDoc() != maxDoc) {
            throw new IllegalArgumentException("Publication liveDocs maxDoc does not match the referenced barrel.");
        }
        final Path liveDocsPath = ResidentPersistentLiveDocsWriter.write(
                storageRoot,
                manifestGeneration,
                entry.barrelId(),
                entry.liveDocs(),
                policy,
                faultHook,
                bounds);
        final ResidentPersistentLiveDocsFile liveDocsReadBack = ResidentPersistentLiveDocsReader.read(
                liveDocsPath,
                bounds);
        if (liveDocsReadBack.liveDocs().maxDoc() != maxDoc) {
            throw new IllegalArgumentException("Publication liveDocs maxDoc does not match the referenced barrel.");
        }
        final ResidentPersistentBarrelFileReference barrelReference = barrel.fileReference();
        final ResidentPersistentDocumentKeyIndexFileReference documentKeyReference = entry.buildDocumentKeyIndex()
                ? writeDocumentKeyIndexIfPresent(storageRoot, barrelReference, barrel.postingIndex(), policy)
                : null;
        final ResidentPersistentLocalLexiconFileReference localLexiconReference = entry.buildMandatoryLocalLexicon()
                ? ResidentPersistentLocalLexiconWriter.writeMandatory(storageRoot, barrel, policy, bounds)
                : entry.mandatoryLocalLexiconReference();
        final ResidentPersistentLiveDocsFileReference liveDocsReference = liveDocsReadBack.fileReference();
        return new ResidentPersistentManifestEntry(
                barrelReference.barrelId(),
                barrelReference.barrelGeneration(),
                maxDoc,
                entry.liveDocs().liveCount(),
                entry.liveDocs().deletedCount(),
                barrelReference.fileName(),
                liveDocsReference.fileName(),
                barrelReference.fileLength(),
                barrelReference.checksumCrc32c(),
                liveDocsReference.fileLength(),
                liveDocsReference.checksumCrc32c(),
                documentKeyReference == null ? null : documentKeyReference.fileName(),
                documentKeyReference == null ? 0L : documentKeyReference.fileLength(),
                documentKeyReference == null ? 0L : documentKeyReference.checksumCrc32c(),
                localLexiconReference == null ? null : localLexiconReference.fileName(),
                localLexiconReference == null ? 0L : localLexiconReference.fileLength(),
                localLexiconReference == null ? 0L : localLexiconReference.checksumCrc32c(),
                localLexiconReference == null ? 0 : localLexiconReference.formatId(),
                localLexiconReference == null ? 0 : localLexiconReference.mode(),
                localLexiconReference == null ? 0 : localLexiconReference.version(),
                entry.positionsFileReference() == null ? null : entry.positionsFileReference().fileName(),
                entry.positionsFileReference() == null ? 0L : entry.positionsFileReference().fileLength(),
                entry.positionsFileReference() == null ? 0L : entry.positionsFileReference().checksumCrc32c(),
                entry.positionsFileReference() == null ? 0 : entry.positionsFileReference().formatId(),
                entry.positionsFileReference() == null ? 0 : entry.positionsFileReference().layoutId(),
                entry.positionsFileReference() == null ? 0 : entry.positionsFileReference().version(),
                entry.skipDirectoryFileReferences(),
                entry.staticAttributes());
    }

    private static void validatePositionsReferencePresence(
            final ResidentPersistentEncodedBarrel barrel,
            final boolean hasPositionsReference) {
        if (barrel.externalPositionsPresent() && !hasPositionsReference) {
            throw new CorruptBarrelException(
                    "Persistent G5 POSITION_EXTERNAL barrel is missing a manifest positions reference.");
        }
        if (!barrel.externalPositionsPresent() && hasPositionsReference) {
            throw new CorruptBarrelException(
                    "Persistent manifest references positions for a non-positional barrel.");
        }
    }

    private static ResidentPersistentManifestEntry publishLiveDocsEntry(
            final Path storageRoot,
            final long manifestGeneration,
            final ResidentPersistentLiveDocsTargetEntry entry,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentPublicationFaultHook faultHook) throws IOException {
        final ResidentPersistentBarrelFileReference barrelReference = entry.barrelReference();
        final ResidentPersistentLiveDocs liveDocs = entry.liveDocs();
        final Path liveDocsPath = ResidentPersistentLiveDocsWriter.write(
                storageRoot,
                manifestGeneration,
                barrelReference.barrelId(),
                liveDocs,
                policy,
                faultHook,
                bounds);
        final ResidentPersistentLiveDocsFile liveDocsReadBack = ResidentPersistentLiveDocsReader.read(
                liveDocsPath,
                bounds);
        final ResidentPersistentLiveDocsFileReference liveDocsReference = liveDocsReadBack.fileReference();
        return new ResidentPersistentManifestEntry(
                barrelReference.barrelId(),
                barrelReference.barrelGeneration(),
                barrelReference.maxDoc(),
                liveDocs.liveCount(),
                liveDocs.deletedCount(),
                barrelReference.fileName(),
                liveDocsReference.fileName(),
                barrelReference.fileLength(),
                barrelReference.checksumCrc32c(),
                liveDocsReference.fileLength(),
                liveDocsReference.checksumCrc32c(),
                entry.documentKeyIndexReference() == null ? null : entry.documentKeyIndexReference().fileName(),
                entry.documentKeyIndexReference() == null ? 0L : entry.documentKeyIndexReference().fileLength(),
                entry.documentKeyIndexReference() == null ? 0L : entry.documentKeyIndexReference().checksumCrc32c(),
                entry.mandatoryLocalLexiconReference() == null ? null : entry.mandatoryLocalLexiconReference().fileName(),
                entry.mandatoryLocalLexiconReference() == null ? 0L : entry.mandatoryLocalLexiconReference().fileLength(),
                entry.mandatoryLocalLexiconReference() == null ? 0L
                        : entry.mandatoryLocalLexiconReference().checksumCrc32c(),
                entry.mandatoryLocalLexiconReference() == null ? 0 : entry.mandatoryLocalLexiconReference().formatId(),
                entry.mandatoryLocalLexiconReference() == null ? 0 : entry.mandatoryLocalLexiconReference().mode(),
                entry.mandatoryLocalLexiconReference() == null ? 0 : entry.mandatoryLocalLexiconReference().version(),
                entry.positionsFileReference() == null ? null : entry.positionsFileReference().fileName(),
                entry.positionsFileReference() == null ? 0L : entry.positionsFileReference().fileLength(),
                entry.positionsFileReference() == null ? 0L : entry.positionsFileReference().checksumCrc32c(),
                entry.positionsFileReference() == null ? 0 : entry.positionsFileReference().formatId(),
                entry.positionsFileReference() == null ? 0 : entry.positionsFileReference().layoutId(),
                entry.positionsFileReference() == null ? 0 : entry.positionsFileReference().version(),
                entry.skipDirectoryFileReferences(),
                entry.staticAttributes());
    }

    private static ResidentPersistentDocumentKeyIndexFileReference writeDocumentKeyIndexIfPresent(
            final Path storageRoot,
            final ResidentPersistentBarrelFileReference barrelReference,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        if (!postingIndex.identityIndex().hasKeys()) {
            return null;
        }
        final ResidentDocumentKeyLookupIndex expectedLookup = ResidentDocumentKeyLookupIndex.fromIdentity(
                barrelReference.barrelId(),
                barrelReference.barrelGeneration(),
                postingIndex.identityIndex());
        final Path path = ResidentPersistentDocumentKeyIndexWriter.write(
                storageRoot,
                expectedLookup,
                policy);
        return ResidentPersistentDocumentKeyIndexReader.read(
                path,
                new ResidentPersistentDocumentKeyIndexFileReference(
                        path.getFileName().toString(),
                        barrelReference.barrelId(),
                        barrelReference.barrelGeneration(),
                        Files.size(path),
                        ResidentPersistentIo.crc32c(path)),
                expectedLookup,
                ResidentPersistentResourceBounds.unboundedInternal()).reference();
    }

    private static void validateReopenedEntry(
            final ResidentPersistentManifestEntry entry,
            final long manifestGeneration,
            final ResidentPersistentEncodedBarrel barrel,
            final ResidentPersistentLiveDocsFile liveDocs) {
        if (!barrel.fileReference().equals(entry.barrelFileReference())) {
            throw new CorruptBarrelException("Reopened barrel metadata does not match manifest entry.");
        }
        if (!liveDocs.fileReference().equals(entry.liveDocsFileReference(manifestGeneration))) {
            throw new CorruptBarrelException("Reopened liveDocs metadata does not match manifest entry.");
        }
        if (barrel.postingIndex().maxDoc() != liveDocs.liveDocs().maxDoc()) {
            throw new CorruptBarrelException("Reopened barrel and liveDocs maxDoc values do not match.");
        }
    }

    private static void validateGeneration(
            final Path storageRoot,
            final long manifestGeneration,
            final long baseGeneration) throws IOException {
        ResidentPersistentFormat.validateNonNegativeId("manifestGeneration", manifestGeneration);
        final Path currentPath = storageRoot.resolve(ResidentPersistentFormat.CURRENT_FILE_NAME);
        if (Files.exists(currentPath)) {
            final ResidentPersistentCurrentPointer current = ResidentPersistentCurrentPointerReader.read(storageRoot);
            if (baseGeneration != current.manifestGeneration()) {
                throw new ManifestCommitException("Persistent manifest base generation is stale.");
            }
            final long expectedGeneration = Math.addExact(baseGeneration, 1L);
            if (manifestGeneration != expectedGeneration) {
                throw new ManifestCommitException("Persistent manifest generation must equal base generation plus one.");
            }
            return;
        }
        if (baseGeneration != ResidentPersistentManifest.NO_BASE_GENERATION) {
            throw new ManifestCommitException("Empty persistent initialization requires no base generation.");
        }
        if (manifestGeneration != 0L) {
            throw new ManifestCommitException("Empty persistent initialization must publish manifest generation zero.");
        }
    }

    private static PublicationLock acquireLock(
            final Path storageRoot,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        if (policy.writerLockMode() == ResidentWriterLockMode.DISABLED) {
            return PublicationLock.disabled();
        }
        final Path lockPath = storageRoot.resolve(WRITE_LOCK_FILE_NAME);
        final FileChannel channel = FileChannel.open(
                lockPath,
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE);
        try {
            final FileLock lock = channel.tryLock();
            if (lock == null) {
                return handleUnavailableLock(channel, policy);
            }
            return new PublicationLock(channel, lock);
        } catch (final OverlappingFileLockException exception) {
            if (policy.writerLockMode() == ResidentWriterLockMode.REQUIRED) {
                try {
                    channel.close();
                } catch (final IOException closeException) {
                    exception.addSuppressed(closeException);
                }
                throw new ManifestCommitException("Required persistent writer lock is already held.", exception);
            }
            channel.close();
            return PublicationLock.disabled();
        } catch (final IOException exception) {
            if (policy.writerLockMode() == ResidentWriterLockMode.REQUIRED) {
                try {
                    channel.close();
                } catch (final IOException closeException) {
                    exception.addSuppressed(closeException);
                }
                throw exception;
            }
            channel.close();
            return PublicationLock.disabled();
        }
    }

    static Closeable acquireMaintenanceLock(final Path storageRoot) throws IOException {
        return acquireLock(storageRoot, ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
    }

    private static PublicationLock handleUnavailableLock(
            final FileChannel channel,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        if (policy.writerLockMode() == ResidentWriterLockMode.REQUIRED) {
            channel.close();
            throw new ManifestCommitException("Required persistent writer lock is unavailable.");
        }
        channel.close();
        return PublicationLock.disabled();
    }

    /**
     * RAII-style holder for a publication-time writer lock and its owning file channel.
     *
     * <p>When lock acquisition succeeds this type owns both resources and releases them from
     * {@link #close()}; when publication lock policy disables locking, an instance may hold neither.</p>
     */
    private static final class PublicationLock implements Closeable {

        private final FileChannel channel;
        private final FileLock lock;

        /**
         * Creates a publication lock holder.
         *
         * @param channel channel owning the manifest file lock, required when lock is enabled
         * @param lock optional file lock, {@code null} when lock acquisition is disabled
         */
        private PublicationLock(final FileChannel channel, final FileLock lock) {
            this.channel = channel;
            this.lock = lock;
        }

        static PublicationLock disabled() {
            return new PublicationLock(null, null);
        }

        void validateOpen() {
            if (this.lock != null && !this.lock.isValid()) {
                throw new ManifestCommitException("Persistent writer lock is not valid.");
            }
        }

        @Override
        public void close() throws IOException {
            IOException failure = null;
            if (this.lock != null) {
                try {
                    this.lock.release();
                } catch (final IOException exception) {
                    failure = exception;
                }
            }
            if (this.channel != null) {
                try {
                    this.channel.close();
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
    }

    /**
     * Accumulates estimated resident memory residency during publication preflight.
     *
     * <p>Tracks running total bytes as barrel and live-doc payload sizes are added, validating
     * aggregate boundaries before actual publication.</p>
     */
    private static final class PreflightResidentBytes {

        private long totalResidentBytes;
        private final ResidentPersistentResourceBounds bounds;

        /**
         * Creates a preflight counter with an initial resident budget usage.
         *
         * @param initialResidentBytes starting resident byte count
         * @param bounds publication resource bounds to validate against
         */
        private PreflightResidentBytes(
                final long initialResidentBytes,
                final ResidentPersistentResourceBounds bounds) {
            this.totalResidentBytes = initialResidentBytes;
            this.bounds = Objects.requireNonNull(bounds, "bounds");
        }

        private void add(final long barrelFileLength, final long liveDocsFileLength) {
            this.totalResidentBytes = Math.addExact(this.totalResidentBytes, barrelFileLength);
            this.totalResidentBytes = Math.addExact(this.totalResidentBytes, liveDocsFileLength);
            this.bounds.validateTotalResidentBytes(this.totalResidentBytes);
        }

        private void add(final long fileLength) {
            this.totalResidentBytes = Math.addExact(this.totalResidentBytes, fileLength);
            this.bounds.validateTotalResidentBytes(this.totalResidentBytes);
        }
    }

    private record ReopenedFieldTermLookupActivation(
            ResidentEncodedPostingIndex postingIndex,
            long persistentResidentBytes) {

        private ReopenedFieldTermLookupActivation {
            postingIndex = Objects.requireNonNull(postingIndex, "postingIndex");
            if (persistentResidentBytes < 0L) {
                throw new IllegalArgumentException(
                        "persistentResidentBytes must be non-negative: " + persistentResidentBytes);
            }
        }
    }

    /**
     * Pairing of an output barrel reference with its matching live-doc snapshot.
     *
     * <p>Records are only valid when live-doc maxDoc matches the barrel reference to preserve query-time
     * consistency.</p>
     *
     * @param barrelReference barrel identity and geometry
     * @param liveDocs live-doc bitmap for the published barrel
     * @param documentKeyIndexReference optional retained document-key index reference
     * @param positionsFileReference optional retained authoritative positions artifact reference
     * @param mandatoryLocalLexiconReference optional retained mandatory local lexicon reference
     */
    private record ResidentPersistentLiveDocsTargetEntry(
            ResidentPersistentBarrelFileReference barrelReference,
            ResidentPersistentLiveDocs liveDocs,
            ResidentPersistentDocumentKeyIndexFileReference documentKeyIndexReference,
            ResidentPersistentPositionsFileReference positionsFileReference,
            ResidentPersistentSkipDirectoryFileReference[] skipDirectoryFileReferences,
            ResidentPersistentLocalLexiconFileReference mandatoryLocalLexiconReference,
            ResidentBarrelStaticAttributes staticAttributes) {

        private ResidentPersistentLiveDocsTargetEntry(
                final ResidentPersistentBarrelFileReference barrelReference,
                final ResidentPersistentLiveDocs liveDocs) {
            this(barrelReference, liveDocs, null, null, new ResidentPersistentSkipDirectoryFileReference[0], null,
                    ResidentBarrelStaticAttributes.absent());
        }

        /**
         * Creates a target entry for publication validation.
         *
         * @param barrelReference barrel file reference
         * @param liveDocs live-doc state for the barrel
         */
        private ResidentPersistentLiveDocsTargetEntry {
            barrelReference = Objects.requireNonNull(barrelReference, "barrelReference");
            liveDocs = Objects.requireNonNull(liveDocs, "liveDocs");
            if (liveDocs.maxDoc() != barrelReference.maxDoc()) {
                throw new IllegalArgumentException("liveDocs maxDoc must match the referenced barrel.");
            }
            skipDirectoryFileReferences = skipDirectoryFileReferences == null
                    ? new ResidentPersistentSkipDirectoryFileReference[0]
                    : skipDirectoryFileReferences.clone();
            if (staticAttributes == null) {
                staticAttributes = ResidentBarrelStaticAttributes.absent();
            }
        }
    }
}
