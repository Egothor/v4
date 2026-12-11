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
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.configuration.KernelConfiguration;
import org.egothor.kernel.api.diagnostics.DiagnosticMessage;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.exception.KernelException;
import org.egothor.kernel.api.exception.ManifestCommitException;
import org.egothor.kernel.api.exception.UnsupportedQueryException;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.identity.DocumentKeyCandidateFilterDecision;
import org.egothor.kernel.api.identity.DocumentKeyCandidateFilterPolicy;
import org.egothor.kernel.api.identity.DocumentKeyCandidateFilterType;
import org.egothor.kernel.api.identity.DocumentKeyCollisionPolicy;
import org.egothor.kernel.api.identity.DocumentKeyUniquenessPolicy;
import org.egothor.kernel.api.identity.DocumentLocationCandidate;
import org.egothor.kernel.api.identity.DocumentLocationLiveState;
import org.egothor.kernel.api.identity.DocumentLocationVerificationState;
import org.egothor.kernel.api.identity.DocumentMutationFallbackReason;
import org.egothor.kernel.api.identity.DocumentMutationResolution;
import org.egothor.kernel.api.identity.DocumentMutationResolutionStatus;
import org.egothor.kernel.api.identity.DocumentMutationResolverDiagnostics;
import org.egothor.kernel.api.identity.DocumentMutationResolverProfile;
import org.egothor.kernel.api.identity.DocumentMutationResolverStrategy;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DeleteByQuery;
import org.egothor.kernel.api.indexing.DocumentKeyAddOrUpdateResult;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.IndexingResult;
import org.egothor.kernel.api.indexing.UpdateDocument;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.manifest.BarrelDescriptor;
import org.egothor.kernel.api.manifest.ManifestCommitPlan;
import org.egothor.kernel.api.manifest.ManifestGeneration;
import org.egothor.kernel.api.manifest.ManifestSnapshot;
import org.egothor.kernel.api.manifest.ReaderSnapshot;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.query.PrefixAcceptedTermDisclosureStatus;
import org.egothor.kernel.api.query.PrefixExpansionClauseKind;
import org.egothor.kernel.api.query.PrefixExpansionDiagnostics;
import org.egothor.kernel.api.query.PrefixExpansionFailureReason;
import org.egothor.kernel.api.query.PrefixExpansionStrategy;
import org.egothor.kernel.api.query.PrefixQuery;
import org.egothor.kernel.api.query.Query;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchDiagnostics;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.query.SearchWindow;
import org.egothor.kernel.api.query.TotalHitRelation;
import org.egothor.kernel.api.query.WildcardQuery;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.storage.BarrelFileSet;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.tanker.TankerKernel;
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
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeBarrel;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeBridge;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeFaultInjector;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeNewBarrelPublicationEntry;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadePublicationEntry;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeState;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFsckBridge;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentLocalLexiconBinding;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentResourceBounds;
import org.egothor.kernel.resident.internal.persistence.ResidentSparsePendingDeleteLiveDocs;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyCandidateFilter;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyLookupIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentMetadataIndex;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidence;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidenceRequirement;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentExternalPositionRecordReaderFactory;
import org.egothor.kernel.resident.internal.posting.ResidentFieldLengthEvidence;
import org.egothor.kernel.resident.internal.posting.ResidentPostingEvidenceReplacementExecutor;
import org.egothor.kernel.query.execution.ExactBooleanExecutionHit;
import org.egothor.kernel.query.execution.QueryStringExactExecutionRequest;
import org.egothor.kernel.query.execution.QueryStringExactExecutionResult;
import org.egothor.kernel.query.execution.QueryStringExactExecutor;
import org.egothor.kernel.query.execution.QueryStringExecutionContext;

/**
 * Resident {@link TankerKernel} implementation for volatile or persistent barrel snapshots.
 *
 * <p>The default constructors and {@link #create(FieldProjectionPlan, TermHashFunction,
 * IngestProfile, ResidentBarrelConfig)} create volatile in-memory kernels. Volatile kernels publish
 * logical state by swapping immutable in-memory manifest generations, support exact query fan-out,
 * direct prefix query fan-out, trailing wildcard prefix sugar, delete-by-query, and update as
 * delete plus add. They do not write manifest files, fsync data, clean obsolete files, memory-map
 * storage, route global identifiers, or mutate posting payloads in place.</p>
 *
 * <p>{@link #openPersistent(Path, ResidentPersistentOpenOptions)} opens a persistent resident
 * snapshot through {@code CURRENT -> manifest -> referenced .gdbb/.gdbld} validation and eagerly
 * loads active encoded barrels into heap memory. Metadata-bearing persistent manifests validate
 * caller-supplied compatibility metadata before the kernel is returned. Legacy metadata-less
 * persistent manifests may reopen for search where supported, but they are not eligible for
 * mutation publication unless a future explicit upgrade path is implemented. Persistent mode
 * supports add, liveDocs-only {@link #deleteByQuery(Query)}, and ordered mixed mutation batches
 * through synchronous durable publication. Update is represented as delete plus add in one durable
 * generation.</p>
 *
 * <p>Persistent add-only insertion can compile documents with buffered multi-document assembler packing
 * or legacy one-barrel-per-document behavior, both preserving ordered mutation-batch semantics and
 * snapshot correctness.</p>
 *
 * <p><strong>Thread safety:</strong> search and snapshot acquisition are lock-free with respect to
 * the current immutable generation reference. Mutation methods are serialized by this instance.
 * Each effective primary mutation batch publishes one generation. When internal lifecycle
 * dynamization is explicitly enabled, a bounded synchronous maintenance pass may publish one
 * additional reorganization generation after the primary mutation has committed. Persistent
 * mutation and reorganization publication also use a storage-root {@code WRITE.lock} for
 * cooperating writers and validate the expected base generation under that lock. Separate kernel
 * instances opened on the same storage root are not transparently rebased; a competing writer,
 * stale writer, or unavailable required file lock may cause mutation publication to fail with
 * {@link ManifestCommitException}. Reader snapshots retain a strong reference to the exact
 * immutable state they acquired.</p>
 *
 * <p>Persistent publication failures have phase-dependent recovery semantics. If publication fails
 * before {@code CURRENT} is replaced, the old heap-visible generation remains active and retrying
 * the mutation on the same instance may be possible after the cause is corrected. If publication
 * fails after {@code CURRENT} may have been replaced, the target generation may already be durably
 * committed on disk. In that ambiguous post-{@code CURRENT} window this instance fails closed;
 * same-instance retry is not promised. Recovery is by discarding or closing the failed instance and
 * reopening the storage root with {@link #openPersistent(Path, ResidentPersistentOpenOptions)}. A
 * newly opened instance follows {@code CURRENT}: it succeeds when {@code CURRENT} references a
 * valid committed generation and fails safely, without falling back to older manifests, when
 * {@code CURRENT} references a corrupt active generation.</p>
 *
 * <p>{@link #diagnostics()} returns an immutable on-demand alpha diagnostics snapshot. Diagnostics
 * describe the current heap-visible manifest, active barrels, query execution model, compact
 * layout utilization, checksum and atomic-boundary policy, storage-policy status, and
 * resident-internal replacement/dynamization status. Diagnostics are not part of the query hot path
 * and do not expose mutable internal storage.</p>
 */
public final class ResidentTankerKernel implements TankerKernel {

    private static final Logger LOGGER = Logger.getLogger(ResidentTankerKernel.class.getName());
    private static final int DEFAULT_BATCH_SIZE = ResidentExactSearcher.DEFAULT_BATCH_SIZE;
    private static final String PERSISTENT_WRITE_LOCK_FILE_NAME = "WRITE.lock";
    private static final int ADAPTIVE_FILTER_MIN_ACTIVE_BARRELS = 4;
    private static final int ADAPTIVE_FILTER_MIN_PROBES = 2;

    private final ResidentCandidateSource candidateSource = new ResidentCandidateSource();
    private final FieldProjectionPlan projectionPlan;
    private final TermHashFunction termHashFunction;
    private final IngestProfile ingestProfile;
    private final ResidentBarrelConfig barrelConfig;
    private final SchemaSnapshot schemaSnapshot;
    private final ResidentExactSearcher searcher;
    private final ResidentPrefixSearcher prefixSearcher;
    private final QueryStringExactExecutor queryStringExactExecutor;
    private final int batchSize;
    private final AtomicReference<ResidentManifestState> currentState;
    private final AtomicReference<ResidentPersistentFacadeState> persistentFacadeState;
    private final ReentrantLock mutationLock;
    private final AtomicBoolean closed;
    private final boolean persistentMode;
    private final Path persistentStorageDirectory;
    private final ResidentPersistentResourceBounds persistentResourceBounds;
    private final ResidentPersistentCompatibilityMetadata persistentCompatibilityMetadata;
    private final ResidentG5DocIdCodecProfile g5DocIdCodecProfile;
    private final ResidentSkipDirectoryProfile skipDirectoryProfile;
    private final ResidentG5PositionProfile g5PositionProfile;
    private final DocumentMutationResolverProfile documentMutationResolverProfile;
    private final ResidentDocumentKeyIndexBuildPolicy documentKeyIndexBuildPolicy;
    private final ResidentPersistentFacadeFaultInjector persistentFaultInjector;
    private final AtomicReference<ResidentLifecycleDynamizationPolicy> lifecycleDynamizationPolicy;
    private final AtomicReference<ResidentDynamizationTriggerResult> lastDynamizationTriggerResult;
    private final AtomicReference<ResidentDocumentKeyTransactionDiagnostics> lastDocumentKeyTransactionDiagnostics;
    private ResidentTransactionPlanner transactionPlanner;
    private boolean useAddMutationBuffering;
    private long adaptiveFilterProbeCount;
    private int lifecycleDynamizationTriggerDepth;

    /**
     * Returns the resident public feature set for this release.
     *
     * <p>The returned value describes technical public API capabilities only. It does not expose
     * internal implementation classes, product profiles, authorization metadata, audit policy, or
     * server-owned index configuration descriptors.</p>
     *
     * @return current resident public feature set
     */
    public static ResidentFeatureSet featureSet() {
        return ResidentFeatureSet.current();
    }

    /**
     * Runs read-only fsck over a whole persistent resident storage root and returns a safe aggregate
     * summary.
     *
     * <p>This product-agnostic facade delegates to resident persistent validation code and exposes
     * only counts and aggregate status. It does not expose paths, manifest names, barrel ids,
     * artifact names, document identifiers, terms, query text, or persistent-layout internals. It
     * does not repair, publish, delete, cleanup, or mutate storage.</p>
     *
     * <p>Confirmed absence of an optional full-hash lookup accelerator is informational.
     * A present accelerator that fails validation or whose type cannot be verified can still
     * contribute a warning. Authoritative index artifacts are checked independently.</p>
     *
     * @param storageRoot resident persistent storage root
     * @param findingLimit maximum internal finding rows retained while counting
     * @return aggregate fsck result
     * @throws IOException if an I/O error prevents the check from completing
     * @throws NullPointerException if {@code storageRoot} is {@code null}
     * @throws IllegalArgumentException if {@code findingLimit} is negative or above the resident
     *         implementation limit
     */
    public static ResidentPersistentFsckResult fsckPersistent(
            final Path storageRoot,
            final int findingLimit) throws IOException {
        return ResidentPersistentFsckBridge.checkPersistent(
                Objects.requireNonNull(storageRoot, "storageRoot"),
                findingLimit);
    }

    /**
     * Destroys a whole persistent resident storage root.
     *
     * <p>This method is a product-agnostic lifecycle facade for callers that own the supplied
     * persistent root and have already closed all resident kernel instances, reader snapshots, and
     * other runtime users for that root. The method does not inspect active-state markers, parse
     * manifests, validate barrels, repair storage, classify obsolete files, or implement cleanup
     * dry-run behavior. It recursively removes the supplied root and all descendants as one
     * destructive lifecycle action.</p>
     *
     * <p>If deletion fails partway through, an {@link IOException} is thrown. Callers must treat the
     * product index as unavailable until their own higher-level catalog and lifecycle state is made
     * safe; this method does not publish product catalog state.</p>
     *
     * @param storageRoot owned persistent resident storage root
     * @throws IOException if the filesystem cannot remove the root completely
     */
    public static void destroyPersistent(final Path storageRoot) throws IOException {
        final Path root = Objects.requireNonNull(storageRoot, "storageRoot").toAbsolutePath().normalize();
        if (!Files.exists(root)) {
            return;
        }
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public java.nio.file.FileVisitResult visitFile(
                    final Path file,
                    final BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return java.nio.file.FileVisitResult.CONTINUE;
            }

            @Override
            public java.nio.file.FileVisitResult postVisitDirectory(
                    final Path directory,
                    final IOException exception) throws IOException {
                if (exception != null) {
                    throw exception;
                }
                Files.delete(directory);
                return java.nio.file.FileVisitResult.CONTINUE;
            }
        });
    }

    /**
     * Creates an empty resident tanker using an empty schema snapshot and the default posting batch
     * size.
     *
     * @param projectionPlan field projection plan used to compile added documents
     * @param termHashFunction deterministic term hash function used by the ingestion compiler
     * @param ingestProfile ingestion workspace and evidence profile
     * @param barrelConfig resident barrel capacity configuration
     * @throws NullPointerException if any argument is {@code null}
     */
    public ResidentTankerKernel(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig) {
        this(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                new SchemaSnapshot(0L, List.of(), List.of(), List.of()),
                DEFAULT_BATCH_SIZE);
    }

    /**
     * Creates an empty resident tanker with explicit schema metadata and posting batch size.
     *
     * @param projectionPlan field projection plan used to compile added documents
     * @param termHashFunction deterministic term hash function used by the ingestion compiler
     * @param ingestProfile ingestion workspace and evidence profile
     * @param barrelConfig resident barrel capacity configuration
     * @param schemaSnapshot schema snapshot published in resident manifest snapshots
     * @param batchSize positive posting decode batch size for search and delete fan-out
     * @throws NullPointerException if any reference argument is {@code null}
     * @throws IllegalArgumentException if {@code batchSize} is not positive
     */
    public ResidentTankerKernel(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final int batchSize) {
        this(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                Objects.requireNonNull(schemaSnapshot, "schemaSnapshot"),
                batchSize,
                new ResidentManifestState(
                        new ManifestGeneration(0L),
                        schemaSnapshot,
                        List.of(),
                        0L),
                false,
                null,
                null,
                null,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                ResidentPersistentOpenOptions.defaultResolverProfile(),
                ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION,
                null,
                ResidentPersistentFacadeFaultInjector.noOp());
    }

    /**
     * Internal constructor used by public factory and lifecycle entry points.
     *
     * @param projectionPlan field projection and analyzer plan
     * @param termHashFunction deterministic term-hashing function
     * @param ingestProfile ingestion profile and token budgets
     * @param barrelConfig resident barrel capacity configuration
     * @param schemaSnapshot schema snapshot published into manifest state
     * @param batchSize positive posting cursor decode and merge batch size
     * @param initialState initial manifest state to start from
     * @param persistentMode whether the kernel operates in persistent mode
     * @param persistentStorageDirectory storage directory for persistent mode, {@code null} for in-memory mode
     * @param persistentResourceBounds optional resource limit policy for publication
     * @param persistentCompatibilityMetadata compatibility metadata emitted for persistent manifests
     * @param g5DocIdCodecProfile G5 doc-id codec profile for newly published persistent barrels
     * @param skipDirectoryProfile optional persistent skip-directory construction profile
     * @param g5PositionProfile G5 positional page-mode profile for newly published persistent
     *        barrels
     * @param documentMutationResolverProfile document-key resolver profile validated for this kernel
     * @param persistentFacadeState optional cached persistent facade state
     * @param persistentFaultInjector publication fault injector for test determinism
     */
    private ResidentTankerKernel(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final int batchSize,
            final ResidentManifestState initialState,
            final boolean persistentMode,
            final Path persistentStorageDirectory,
            final ResidentPersistentResourceBounds persistentResourceBounds,
            final ResidentPersistentCompatibilityMetadata persistentCompatibilityMetadata,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentG5PositionProfile g5PositionProfile,
            final DocumentMutationResolverProfile documentMutationResolverProfile,
            final ResidentDocumentKeyIndexBuildPolicy documentKeyIndexBuildPolicy,
            final ResidentPersistentFacadeState persistentFacadeState,
            final ResidentPersistentFacadeFaultInjector persistentFaultInjector) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("batchSize must be positive: " + batchSize);
        }
        this.projectionPlan = Objects.requireNonNull(projectionPlan, "projectionPlan");
        this.termHashFunction = Objects.requireNonNull(termHashFunction, "termHashFunction");
        this.ingestProfile = Objects.requireNonNull(ingestProfile, "ingestProfile");
        this.barrelConfig = Objects.requireNonNull(barrelConfig, "barrelConfig");
        this.schemaSnapshot = Objects.requireNonNull(schemaSnapshot, "schemaSnapshot");
        this.searcher = new ResidentExactSearcher(batchSize);
        this.prefixSearcher = new ResidentPrefixSearcher(batchSize);
        this.queryStringExactExecutor = new QueryStringExactExecutor();
        this.batchSize = batchSize;
        this.mutationLock = new ReentrantLock();
        this.closed = new AtomicBoolean();
        this.currentState = new AtomicReference<>(Objects.requireNonNull(initialState, "initialState"));
        this.persistentMode = persistentMode;
        this.persistentStorageDirectory = persistentStorageDirectory;
        this.persistentResourceBounds = persistentResourceBounds;
        this.persistentCompatibilityMetadata = persistentCompatibilityMetadata;
        this.g5DocIdCodecProfile = Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        this.skipDirectoryProfile = Objects.requireNonNull(skipDirectoryProfile, "skipDirectoryProfile");
        this.g5PositionProfile = Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        this.documentMutationResolverProfile =
                Objects.requireNonNull(documentMutationResolverProfile, "documentMutationResolverProfile");
        this.documentKeyIndexBuildPolicy =
                Objects.requireNonNull(documentKeyIndexBuildPolicy, "documentKeyIndexBuildPolicy");
        this.persistentFacadeState = new AtomicReference<>(persistentFacadeState);
        this.persistentFaultInjector = Objects.requireNonNull(persistentFaultInjector, "persistentFaultInjector");
        this.lifecycleDynamizationPolicy = new AtomicReference<>(ResidentLifecycleDynamizationPolicy.disabled());
        this.lastDynamizationTriggerResult = new AtomicReference<>(ResidentDynamizationTriggerResult.disabled(
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                this.lifecycleDynamizationPolicy.get()));
        this.lastDocumentKeyTransactionDiagnostics = new AtomicReference<>();
        this.transactionPlanner = ResidentSingleMergeGroupTransactionPlanner::plan;
        this.useAddMutationBuffering = false;
    }

    /**
     * Creates an empty resident tanker using an empty schema snapshot and default posting batch
     * size.
     *
     * @param projectionPlan field projection plan used to compile added documents
     * @param termHashFunction deterministic term hash function used by the ingestion compiler
     * @param ingestProfile ingestion workspace and evidence profile
     * @param barrelConfig resident barrel capacity configuration
     * @return resident tanker kernel instance
     */
    public static ResidentTankerKernel create(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig) {
        return new ResidentTankerKernel(projectionPlan, termHashFunction, ingestProfile, barrelConfig);
    }

    /**
     * Opens resident persistent storage through the generation-pointer manifest contract.
     *
     * <p>If {@code storageDirectory} does not exist or exists and is empty, this method initializes
     * generation {@code 0} by publishing an empty manifest through the internal persistent
     * generation-pointer path. If {@code CURRENT} exists, the method reopens exactly the manifest
     * named by {@code CURRENT} and validates every referenced barrel and liveDocs file. A non-empty
     * directory without {@code CURRENT}, a corrupt {@code CURRENT}, a corrupt active manifest, or a
     * missing/corrupt referenced file fails safely. The method never scans for the highest manifest
     * generation and never falls back to older manifests. The default persistent publication policy
     * requires atomic file moves and file force for published files. Directory synchronization is
     * best-effort in the default robust profile; stricter internal profiles may require it and fail
     * safely when the platform cannot satisfy the requested operation.</p>
     *
     * <p>The reopened resident state is primarily heap-resident. Accepted optional full-hash
     * field-term lookup sidecars are accessed through file-backed descriptors rather than retained
     * whole-file heap images. The persistent open path does not use mmap, storage SPI, aligned
     * storage, automatic cleanup, global document routing, persistent lexicons, stored fields, or
     * caches. Explicit cleanup is available separately as maintenance and is not part of open or
     * commit success. Internal persistent file formats remain implementation details and are not
     * part of the public API.</p>
     *
     * <p>The caller owns the storage root and must provide runtime configuration compatible with
     * the barrels being reopened. For metadata-bearing manifests, the supplied
     * {@link ResidentPersistentCompatibilityMetadata} must match the persisted compatibility
     * metadata. Legacy metadata-less manifests may reopen for search, but persistent mutation
     * publication remains unavailable until an explicit upgrade path is implemented. The supplied
     * schema snapshot is exposed in resident manifest snapshots.</p>
     *
     * <p><strong>Mutation behavior:</strong> persistent kernels opened by this method support
     * ordered {@link #applyMutations(List)} batches and liveDocs-only {@link #deleteByQuery(Query)}
     * publication. Update is delete plus add in one durable generation. Persistent mutations require
     * metadata-bearing storage compatible with {@code options}; legacy metadata-less storage is
     * search-only. A successful persistent mutation returns only after the new generation has been
     * published through {@code CURRENT} and reopened for validation. Existing immutable
     * {@code .gdbb} files are reused, while generation-owned {@code .gdbld} files are rewritten for
     * every active barrel in the new manifest generation. {@link #commit()} reports the current
     * generation and {@link #close()} does not publish pending data.</p>
     *
     * <p>When a persistent mutation failure happens after {@code CURRENT} replacement, the failed
     * instance may no longer know whether its heap state matches the durable active generation. The
     * instance fails closed rather than serving stale heap state as a harmless rollback. Recovery is
     * by opening a new instance, which validates the generation named by {@code CURRENT} and never
     * falls back to an older manifest.</p>
     *
     * @param storageDirectory storage directory owned by the resident persistent index
     * @param options public persistent open options and resource limits
     * @return opened resident tanker kernel
     * @throws ResidentPersistentOpenException if persistent state is malformed, incomplete,
     *         incompatible with the supplied options, rejected by resource limits, or otherwise
     *         unsafe to open. The exception preserves the lower-level cause, states that the index
     *         was not opened, and does not perform repair.
     * @throws IOException if filesystem access fails before it can be classified as a persistent
     *         open diagnostic
     * @throws NullPointerException if an argument is {@code null}
     */
    public static ResidentTankerKernel openPersistent(
            final Path storageDirectory,
            final ResidentPersistentOpenOptions options) throws IOException {
        return openPersistent(storageDirectory, options, ResidentPersistentFacadeFaultInjector.noOp());
    }

    static ResidentTankerKernel openPersistentWithFaultInjector(
            final Path storageDirectory,
            final ResidentPersistentOpenOptions options,
            final ResidentPersistentFacadeFaultInjector faultInjector) throws IOException {
        return openPersistent(storageDirectory, options, faultInjector);
    }

    private static ResidentTankerKernel openPersistent(
            final Path storageDirectory,
            final ResidentPersistentOpenOptions options,
            final ResidentPersistentFacadeFaultInjector faultInjector) throws IOException {
        Objects.requireNonNull(storageDirectory, "storageDirectory");
        Objects.requireNonNull(options, "options");
        Objects.requireNonNull(faultInjector, "faultInjector");
        ResidentManifestState manifestState = null;
        ResidentPersistentFacadeState persistentState = null;
        boolean manifestStateOwnsPersistentResources = false;
        try {
            validateResidentResolverProfile(options.resolverProfile());
            final ResidentPersistentResourceBounds bounds = options.resourceLimits()
                    .toInternalBounds(options.batchSize())
                    .withCompactG5PostingEvidence(options.compactG5PostingEvidence());
            persistentState = openPersistentState(storageDirectory, bounds, options.compatibilityMetadata());
            manifestState = toManifestState(options.schemaSnapshot(), persistentState, storageDirectory, bounds);
            manifestStateOwnsPersistentResources = true;
            manifestState = prepareCandidateFiltersForOpen(
                    storageDirectory,
                    bounds,
                    options.resolverProfile(),
                    manifestState);
            validateDocumentKeyIndexAvailability(options, manifestState);
            final ResidentTankerKernel kernel = new ResidentTankerKernel(
                    options.projectionPlan(),
                    options.termHashFunction(),
                    options.ingestProfile(),
                    options.barrelConfig(),
                    options.schemaSnapshot(),
                    options.batchSize(),
                    manifestState,
                    true,
                    storageDirectory,
                    bounds,
                    options.compatibilityMetadata(),
                    options.g5DocIdCodecProfile(),
                    options.skipDirectoryProfile(),
                    options.g5PositionProfile(),
                    options.resolverProfile(),
                    options.documentKeyIndexBuildPolicy(),
                    persistentState,
                    faultInjector);
            return kernel;
        } catch (final ResidentPersistentOpenException exception) {
            retireManifestStateAfterOpenFailure(manifestState, exception);
            closePersistentStateAfterOpenFailure(
                    persistentState,
                    manifestStateOwnsPersistentResources,
                    exception);
            throw exception;
        } catch (final IOException | KernelException | IllegalArgumentException | ArithmeticException exception) {
            retireManifestStateAfterOpenFailure(manifestState, exception);
            closePersistentStateAfterOpenFailure(
                    persistentState,
                    manifestStateOwnsPersistentResources,
                    exception);
            throw ResidentPersistentOpenException.forOpenFailure(exception);
        }
    }

    static void retireManifestStateAfterOpenFailure(
            final ResidentManifestState manifestState,
            final Throwable primaryFailure) {
        Objects.requireNonNull(primaryFailure, "primaryFailure");
        if (manifestState != null) {
            manifestState.retireSuppressingCloseFailures(primaryFailure);
        }
    }

    static void closePersistentStateAfterOpenFailure(
            final ResidentPersistentFacadeState persistentState,
            final boolean manifestStateOwnsPersistentResources,
            final Throwable primaryFailure) {
        Objects.requireNonNull(primaryFailure, "primaryFailure");
        if (persistentState == null || manifestStateOwnsPersistentResources) {
            return;
        }
        for (final ResidentPersistentFacadeBarrel barrel : persistentState.activeBarrels()) {
            try {
                barrel.postingIndex().closeOwnedResources();
            } catch (final IllegalStateException exception) {
                primaryFailure.addSuppressed(exception);
            }
        }
    }

    private static void validateDocumentKeyIndexAvailability(
            final ResidentPersistentOpenOptions options,
            final ResidentManifestState manifestState) {
        final DocumentMutationResolverProfile profile = options.resolverProfile();
        if (!profile.containsStrategy(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX)
                && !profile.containsStrategy(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP)) {
            return;
        }
        if (options.documentKeyIndexBuildPolicy() == ResidentDocumentKeyIndexBuildPolicy.LAZY_ON_FIRST_USE) {
            return;
        }
        if (!hasMissingDocumentKeyLookupIndex(manifestState)) {
            return;
        }
        if (profile.fallbackAllowed()) {
            return;
        }
        throw new CorruptBarrelException(
                "Resolver profile requires a manifest-referenced document-key index for every keyed active barrel.");
    }

    private static ResidentManifestState prepareCandidateFiltersForOpen(
            final Path storageDirectory,
            final ResidentPersistentResourceBounds bounds,
            final DocumentMutationResolverProfile profile,
            final ResidentManifestState state) {
        if (!candidateFiltersConfigured(profile)) {
            return state;
        }
        final ResidentManifestState loaded = loadExistingCandidateFilters(storageDirectory, bounds, profile, state);
        if (!Objects.equals(loaded, state)) {
            state.retire();
        }
        return loaded;
    }

    /**
     * Validates that this already constructed resident kernel is still open.
     *
     * <p>Resident kernels do not perform deferred resource acquisition through this method. Volatile
     * kernels are ready after construction, and persistent kernels are ready only after
     * {@link #openPersistent(Path, ResidentPersistentOpenOptions)} has completed its
     * {@code CURRENT}-based validation.</p>
     *
     * @throws IllegalStateException if this kernel has been closed
     */
    @Override
    public void open() {
        ensureNotClosed();
    }

    /**
     * Validates that this already constructed resident kernel is still open.
     *
     * <p>The supplied configuration is accepted for interface compatibility only. Resident M4
     * runtime configuration is supplied to constructors or
     * {@link #openPersistent(Path, ResidentPersistentOpenOptions)} and is not rebound by this
     * lifecycle method.</p>
     *
     * @param configuration ignored lifecycle configuration; must not be {@code null}
     * @throws NullPointerException if {@code configuration} is {@code null}
     * @throws IllegalStateException if this kernel has been closed
     */
    @Override
    public void open(final KernelConfiguration configuration) {
        Objects.requireNonNull(configuration, "configuration");
        ensureNotClosed();
    }

    /** {@inheritDoc} */
    @Override
    public ManifestSnapshot activeManifest() {
        ensureNotClosed();
        return this.currentState.get().manifestSnapshot();
    }

    /**
     * Returns an immutable on-demand alpha diagnostics snapshot for this resident kernel.
     *
     * <p>The returned snapshot is a control-plane report over the currently heap-visible resident
     * manifest generation. It describes manifest state, active barrel counts, live/deleted
     * document counts, compact posting layout utilization, resident query behavior, persistent
     * storage policy, checksum policy, atomic-boundary policy, and resident-internal replacement
     * and minimal dynamization status. Persistent barrels also report durable positional evidence
     * attributes such as lossy truncation markers and mixed-position storage mode when those
     * attributes were published in the manifest. It does not scan persistent storage, reopen files,
     * mutate manifests, install caches, expose mutable internal arrays, provide a public prefix or
     * wildcard expansion diagnostics shape, or provide a public dynamization control API.</p>
     *
     * @return immutable diagnostics snapshot for the current resident manifest state
     * @throws IllegalStateException if this kernel has been closed or failed closed
     */
    public ResidentDiagnosticsSnapshot diagnostics() {
        ensureNotClosed();
        final ResidentManifestState state = this.currentState.get();
        final ArrayList<ResidentDiagnosticsSnapshot.BarrelDiagnostics> barrelDiagnostics =
                new ArrayList<>(state.barrels().size());
        int totalMaxDoc = 0;
        int totalLive = 0;
        int totalDeleted = 0;
        int totalPageCount = 0;
        int totalSliceCount = 0;
        int totalPayloadBytes = 0;
        int totalUsedBytes = 0;
        int totalFreeBytes = 0;
        int totalPaddingBytes = 0;
        String compactStoragePolicy = "compact resident logical pages";
        String alignedStoragePolicy = "unsupported/deferred for alpha";
        for (final ResidentPublishedBarrel barrel : state.barrels()) {
            final ResidentIndexedBarrel indexed = barrel.indexedBarrel();
            final ResidentEncodedPostingIndex postingIndex = indexed.postingIndex();
            final int maxDoc = indexed.maxDoc();
            final int live = barrel.liveDocs().liveCount();
            final int deleted = maxDoc - live;
            final int pageCount = postingIndex.physicalPageCount();
            int usedBytes = 0;
            int freeBytes = 0;
            int paddingBytes = 0;
            for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
                usedBytes = Math.addExact(usedBytes, postingIndex.physicalPageUsedBytes(pageIndex));
                freeBytes = Math.addExact(freeBytes, postingIndex.physicalPageFreeBytes(pageIndex));
                paddingBytes = Math.addExact(paddingBytes, postingIndex.physicalPagePaddingBytes(pageIndex));
            }
            final long totalPageCapacity = (long) pageCount * (long) postingIndex.pageTargetBytes();
            final double utilizationRatio = totalPageCapacity == 0
                    ? 0.0d
                    : (double) usedBytes / (double) totalPageCapacity;
            barrelDiagnostics.add(new ResidentDiagnosticsSnapshot.BarrelDiagnostics(
                    indexed.barrelId(),
                    indexed.barrelGeneration(),
                    maxDoc,
                    live,
                    deleted,
                    postingIndex.termCount(),
                    postingIndex.sliceCount(),
                    pageCount,
                    postingIndex.pageTargetBytes(),
                    postingIndex.payloadBytes(),
                    usedBytes,
                    freeBytes,
                    paddingBytes,
                    utilizationRatio,
                    indexed.positionalEvidenceDiagnostics()));
            totalMaxDoc = Math.addExact(totalMaxDoc, maxDoc);
            totalLive = Math.addExact(totalLive, live);
            totalDeleted = Math.addExact(totalDeleted, deleted);
            totalPageCount = Math.addExact(totalPageCount, pageCount);
            totalSliceCount = Math.addExact(totalSliceCount, postingIndex.sliceCount());
            totalPayloadBytes = Math.addExact(totalPayloadBytes, postingIndex.payloadBytes());
            totalUsedBytes = Math.addExact(totalUsedBytes, usedBytes);
            totalFreeBytes = Math.addExact(totalFreeBytes, freeBytes);
            totalPaddingBytes = Math.addExact(totalPaddingBytes, paddingBytes);
            compactStoragePolicy = postingIndex.compactStorageInterpretation();
            alignedStoragePolicy = postingIndex.alignedStorageInterpretation();
        }
        return new ResidentDiagnosticsSnapshot(
                new ResidentDiagnosticsSnapshot.ManifestDiagnostics(
                        state.generation().value(),
                        state.nextBarrelId(),
                        state.barrels().size(),
                        totalMaxDoc,
                        totalLive,
                        totalDeleted,
                        state.pinnedSnapshotCount(),
                        this.persistentMode,
                        this.persistentMode ? "persistent" : "volatile"),
                barrelDiagnostics,
                new ResidentDiagnosticsSnapshot.QueryDiagnostics(
                        "ExactTermQuery, PrefixQuery, WildcardQuery trailing-prefix sugar, "
                                + "G7f/G8e exact-prefix-phrase-proximity Boolean query strings",
                        List.of(
                                "general WildcardQuery",
                                "regex-like WildcardQuery",
                                "automaton WildcardQuery",
                                "query-language general wildcard/range/regex/fuzzy/automaton roots",
                                "query-language pure-negative and complement-root roots",
                                "TermRangeQuery",
                                "MatchAllQuery"),
                        true,
                        true,
                        true,
                        true,
                        this.batchSize,
                        "score descending, barrel id ascending, localDocId ascending"),
                new ResidentDiagnosticsSnapshot.StorageDiagnostics(
                        "resident-pack7-v0",
                        compactStoragePolicy,
                        true,
                        alignedStoragePolicy,
                        false,
                        this.persistentMode
                                ? "CRC32C validation for CURRENT, manifest, .gdbb, and .gdbld files"
                                : "no persistent checksum for volatile heap-only state",
                        "Pack7 values, posting records, codec frames, and fixed-width scalar metadata have explicit boundaries",
                        totalPageCount,
                        totalSliceCount,
                        totalPayloadBytes,
                        totalUsedBytes,
                        totalFreeBytes,
                        totalPaddingBytes),
                new ResidentDiagnosticsSnapshot.DynamizationDiagnostics(
                        true,
                        true,
                        true,
                        true,
                        true,
                        true,
                        true,
                        false,
                        "G10d resident-internal lifecycle dynamization is available through explicit configuration; automatic triggers are disabled by default and public dynamization controls are not exposed"),
                this.documentMutationResolverProfile.diagnostics(
                        state.barrels().size(),
                        resolverFallbackReason(this.documentMutationResolverProfile),
                        resolverUnsupportedReason(this.documentMutationResolverProfile)),
                diagnosticMessages(
                        this.persistentMode,
                        state.barrels().size(),
                        this.lastDynamizationTriggerResult.get()));
    }

    ResidentDynamizationSnapshot dynamizationSnapshot(
            final ResidentDynamizationTrigger trigger,
            final ResidentDynamizationPolicyConfig policyConfig) {
        ensureNotClosed();
        Objects.requireNonNull(trigger, "trigger");
        Objects.requireNonNull(policyConfig, "policyConfig");
        this.mutationLock.lock();
        try {
            return ResidentDynamizationSnapshot.from(this.currentState.get(), trigger, policyConfig);
        } finally {
            this.mutationLock.unlock();
        }
    }

    ResidentReorganizationPlan planDynamization(
            final ResidentDynamizationStrategyFamily strategyFamily,
            final ResidentDynamizationTrigger trigger,
            final ResidentDynamizationPolicyConfig policyConfig) {
        ensureNotClosed();
        Objects.requireNonNull(strategyFamily, "strategyFamily");
        Objects.requireNonNull(trigger, "trigger");
        Objects.requireNonNull(policyConfig, "policyConfig");
        this.mutationLock.lock();
        try {
            final ResidentDynamizationSnapshot snapshot =
                    ResidentDynamizationSnapshot.from(this.currentState.get(), trigger, policyConfig);
            return new ResidentReadOnlyDynamizationPlanner().plan(snapshot, strategyFamily);
        } finally {
            this.mutationLock.unlock();
        }
    }

    void configureLifecycleDynamization(final ResidentLifecycleDynamizationPolicy policy) {
        Objects.requireNonNull(policy, "policy");
        this.mutationLock.lock();
        try {
            ensureNotClosed();
            this.lifecycleDynamizationPolicy.set(policy);
            this.lastDynamizationTriggerResult.set(ResidentDynamizationTriggerResult.disabled(
                    ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                    policy));
        } finally {
            this.mutationLock.unlock();
        }
    }

    void configureTransactionPlanner(final ResidentTransactionPlanner planner) {
        Objects.requireNonNull(planner, "planner");
        this.mutationLock.lock();
        try {
            ensureNotClosed();
            this.transactionPlanner = planner;
        } finally {
            this.mutationLock.unlock();
        }
    }

    void configureAddMutationBuffering(final boolean useAddMutationBuffering) {
        this.mutationLock.lock();
        try {
            ensureNotClosed();
            this.useAddMutationBuffering = useAddMutationBuffering;
        } finally {
            this.mutationLock.unlock();
        }
    }

    ResidentDynamizationTriggerResult lastDynamizationTriggerResult() {
        return this.lastDynamizationTriggerResult.get();
    }

    ResidentDynamizationTriggerResult triggerManualDynamization() {
        this.mutationLock.lock();
        try {
            ensureNotClosed();
            return runLifecycleDynamizationTrigger(
                    ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                    ResidentPlannerEventOperation.ORDINARY_REORGANIZATION);
        } finally {
            this.mutationLock.unlock();
        }
    }

    private static void validateResidentResolverProfile(final DocumentMutationResolverProfile profile) {
        Objects.requireNonNull(profile, "profile");
        if (!profile.resolutionEnabled()) {
            return;
        }
        if (profile.fallbackAllowed()
                && profile.fallbackStrategy() == DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY
                && !profile.hasExactKeywordFallback()) {
            throw new IllegalArgumentException(
                    "EXACT_KEYWORD_QUERY fallback requires exact-keyword fallback settings.");
        }
    }

    private static DocumentMutationFallbackReason resolverFallbackReason(
            final DocumentMutationResolverProfile profile) {
        if (profile.containsStrategy(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX)) {
            return DocumentMutationFallbackReason.NONE;
        }
        return DocumentMutationFallbackReason.NONE;
    }

    private static String resolverUnsupportedReason(final DocumentMutationResolverProfile profile) {
        if (profile.containsStrategy(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX)) {
            return "none";
        }
        return "none";
    }

    private static List<DiagnosticMessage> diagnosticMessages(
            final boolean persistentMode,
            final int activeBarrelCount,
            final ResidentDynamizationTriggerResult dynamizationResult) {
        final ArrayList<DiagnosticMessage> messages = new ArrayList<>(9);
        messages.add(new DiagnosticMessage(
                "resident.manifest.active",
                "Resident manifest snapshot has " + activeBarrelCount + " active barrels."));
        messages.add(new DiagnosticMessage(
                "resident.query.supported-roots",
                "Resident search supports exact term roots, direct prefix roots, B8d3 trailing wildcard prefix sugar, and G8e exact, prefix, phrase, and ordered-proximity Boolean query-string roots; general wildcard, regex-like wildcard, automaton, range, match-all, pure-negative roots, complement-root shapes, and unsupported query-language roots are rejected."));
        messages.add(new DiagnosticMessage(
                "resident.query.live-docs",
                "Exact, prefix, translated trailing wildcard, and phrase/proximity search fan out over active barrels, use numeric FieldTermKey lookup, and filter every hit through liveDocs."));
        messages.add(new DiagnosticMessage(
                "resident.layout.compact",
                "Resident alpha posting payloads use compact logical pages with explicit term-owned slice and frame boundaries."));
        messages.add(new DiagnosticMessage(
                "resident.storage.aligned-deferred",
                "Aligned storage, mmap storage, public persistent lexicon APIs, stored fields, and caches are deferred; B8 local lexicon sidecars are internal prefix-query artifacts, and explicit cleanup is maintenance-only."));
        messages.add(new DiagnosticMessage(
                "resident.dynamization.internal",
                "G10 lifecycle-origin reorganization triggers, replacement publication, compaction, merge, zero-live retirement, and strategy selection are resident-internal; automatic lifecycle triggers are disabled unless explicitly configured."));
        messages.add(new DiagnosticMessage(
                "resident.dynamization.last-trigger",
                "Last lifecycle dynamization trigger status is " + dynamizationResult.status()
                        + " for " + dynamizationResult.trigger()
                        + ", plan " + dynamizationResult.planStatus()
                        + ", execution " + dynamizationResult.executionStatus()
                        + ", reason " + dynamizationResult.reason() + "."));
        if (dynamizationResult.publishedManifestGeneration() >= 0L) {
            messages.add(new DiagnosticMessage(
                    "resident.dynamization.last-publication",
                    "Last lifecycle dynamization maintenance publication produced manifest generation "
                            + dynamizationResult.publishedManifestGeneration() + "."));
        }
        messages.add(new DiagnosticMessage(
                "resident.lifecycle." + (persistentMode ? "persistent" : "volatile"),
                persistentMode
                        ? "Persistent mode publishes through CURRENT and validates the target generation before heap-state swap."
                        : "Volatile mode publishes by swapping immutable heap manifest generations."));
        return List.copyOf(messages);
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private ResidentDynamizationTriggerResult runLifecycleDynamizationTrigger(
            final ResidentDynamizationTrigger trigger,
            final ResidentPlannerEventOperation eventOperation) {
        if (!this.mutationLock.isHeldByCurrentThread()) {
            throw new IllegalStateException("Lifecycle dynamization trigger requires the mutation lock.");
        }
        validateLifecycleEvent(eventOperation);
        final ResidentLifecycleDynamizationPolicy policy = this.lifecycleDynamizationPolicy.get();
        if (!policy.enabled()) {
            return recordLifecycleDynamizationResult(
                    ResidentDynamizationTriggerResult.disabled(trigger, policy));
        }
        if (!policy.enabledFor(trigger)) {
            return recordLifecycleDynamizationResult(
                    ResidentDynamizationTriggerResult.triggerNotEnabled(trigger, policy));
        }
        if (this.lifecycleDynamizationTriggerDepth > 0) {
            return recordLifecycleDynamizationResult(
                    ResidentDynamizationTriggerResult.recursionSuppressed(trigger, policy));
        }
        this.lifecycleDynamizationTriggerDepth++;
        ResidentReorganizationPlan plan = null;
        try {
            final ResidentDynamizationSnapshot snapshot = ResidentDynamizationSnapshot.from(
                    this.currentState.get(),
                    trigger,
                    policy.policyConfig());
            plan = new ResidentReadOnlyDynamizationPlanner().plan(snapshot, policy.strategyFamily());
            if (!plan.hasTargetGroups()) {
                return recordLifecycleDynamizationResult(
                        ResidentDynamizationTriggerResult.noAction(trigger, policy, plan));
            }
            final String rejectionReason = lifecyclePlanRejectionReason(policy, plan);
            if (rejectionReason != null) {
                return recordLifecycleDynamizationResult(
                        ResidentDynamizationTriggerResult.rejected(trigger, policy, plan, rejectionReason));
            }
            final ResidentReorganizationExecutionResult executionResult = applyReorganizationPlan(plan);
            return recordLifecycleDynamizationResult(
                    ResidentDynamizationTriggerResult.executed(trigger, policy, plan, executionResult));
        } catch (final RuntimeException exception) {
            return recordLifecycleDynamizationResult(
                    ResidentDynamizationTriggerResult.failed(trigger, policy, plan, exception));
        } finally {
            this.lifecycleDynamizationTriggerDepth--;
        }
    }

    private ResidentDynamizationTriggerResult recordLifecycleDynamizationResult(
            final ResidentDynamizationTriggerResult result) {
        this.lastDynamizationTriggerResult.set(result);
        return result;
    }

    private static String lifecyclePlanRejectionReason(
            final ResidentLifecycleDynamizationPolicy policy,
            final ResidentReorganizationPlan plan) {
        final long[] sourceBarrelIds = plan.sourceBarrelIds();
        if (sourceBarrelIds.length > policy.maxSourceBarrelsPerPlan()) {
            return "source-count-over-policy-limit";
        }
        if (plan.targetGroups().size() > policy.policyConfig().maxTargetGroups()) {
            return "target-group-count-over-policy-limit";
        }
        for (final ResidentReorganizationTargetGroup targetGroup : plan.targetGroups()) {
            if (targetGroup.sourceBarrelIds().length > policy.maxSourceBarrelsPerTargetGroup()) {
                return "target-group-source-count-over-policy-limit";
            }
            if (targetGroup.action() == ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL
                    && !policy.compactionAllowed()) {
                return "compaction-disabled-by-policy";
            }
        }
        return null;
    }

    /** {@inheritDoc} */
    @Override
    public ReaderSnapshot acquireReaderSnapshot() {
        ensureNotClosed();
        return acquireCurrentSnapshot();
    }

    /**
     * Reports the current resident manifest generation.
     *
     * <p>Resident mutation methods publish their generation synchronously before returning. This
     * method does not perform additional volatile or persistent publication, does not write
     * {@code CURRENT}, and does not flush pending data. In persistent mode it is therefore a
     * generation report rather than a durability operation.</p>
     *
     * @return current manifest generation number
     * @throws IllegalStateException if this kernel has been closed
     */
    @Override
    public long commit() {
        ensureNotClosed();
        return this.currentState.get().generation().value();
    }

    /**
     * Rejects external manifest commit plans.
     *
     * <p>The resident facade owns its manifest lifecycle internally. Volatile mutations swap
     * immutable heap state, and persistent mutations publish through the resident
     * generation-pointer protocol. External commit plans are not accepted by this implementation.</p>
     *
     * @param commitPlan external plan that is not supported by the resident facade
     * @return never returns normally
     * @throws NullPointerException if {@code commitPlan} is {@code null}
     * @throws ManifestCommitException always, because external commit plans are unsupported
     * @throws IllegalStateException if this kernel has been closed
     */
    @Override
    public ManifestGeneration commit(final ManifestCommitPlan commitPlan) {
        Objects.requireNonNull(commitPlan, "commitPlan");
        ensureNotClosed();
        throw new ManifestCommitException("Resident tanker does not accept external manifest commit plans.");
    }

    /**
     * Applies resident document mutations in caller order.
     *
     * <p>Volatile and persistent resident kernels use the same mutation planner: add creates a new
     * resident barrel, delete is query-style fan-out over active barrels, and update is delete plus
     * add. Delete and update selectors currently support exact term queries only; unsupported query
     * roots fail with {@link UnsupportedQueryException}. A no-op batch or a batch whose delete and
     * update selectors match no existing documents and add no replacements returns an empty
     * {@link IndexingResult} and does not publish a new generation.</p>
     *
     * <p>In persistent mode, each effective mutation batch publishes synchronously under the local
     * mutation lock and the storage-root {@code WRITE.lock}. The implementation validates the
     * expected base generation under that lock, writes new immutable {@code .gdbb} files only for
     * add or replacement barrels, rewrites generation-owned {@code .gdbld} files for every active
     * barrel, publishes {@code CURRENT}, reopens the target generation for validation, and swaps
     * heap-visible state only after that validation succeeds. A successful return means the
     * generation is visible through {@code CURRENT}. Legacy metadata-less persistent storage is
     * mutation-ineligible until a future explicit upgrade path exists.</p>
     *
     * @apiNote In persistent mode, a {@link ManifestCommitException} does not always mean that the
     * mutation rolled back harmlessly. A failure before {@code CURRENT} replacement leaves the old
     * heap-visible generation active and same-instance retry may be possible after the failure cause
     * is resolved. A failure after {@code CURRENT} replacement may already be durable on disk; the
     * same instance fails closed, same-instance retry is not promised, and recovery is by reopening
     * the storage root with {@link #openPersistent(Path, ResidentPersistentOpenOptions)}. The new
     * instance follows {@code CURRENT} and fails safely, without fallback, if the active generation
     * is corrupt.
     *
     * @apiNote Internal G10d lifecycle dynamization is disabled by default. When explicitly
     * enabled, an effective primary mutation may synchronously evaluate one lifecycle-origin
     * reorganization trigger after the primary generation has committed, except for E3
     * transaction-owned persistent delete-only batches that publish exactly one logical mutation
     * generation. A successful trigger may publish one additional maintenance generation; trigger
     * failures are reported through bounded resident diagnostics and do not roll back the already
     * committed primary mutation.
     *
     * @param mutations ordered mutation batch
     * @return added and deleted document counts plus affected barrel count
     * @throws NullPointerException if {@code mutations} or any element is {@code null}
     * @throws UnsupportedQueryException if a delete or update selector is not an exact term query
     * @throws ManifestCommitException if persistent publication fails, the writer is stale, the
     *         required writer lock is unavailable, compatibility metadata does not match, legacy
     *         metadata-less storage is mutated, or resource bounds reject the target generation
     * @throws IllegalArgumentException if an added or replacement document exceeds resident barrel
     *         capacity
     * @throws IllegalStateException if this kernel is closed
     */
    @Override
    public IndexingResult applyMutations(final List<DocumentMutation> mutations) {
        Objects.requireNonNull(mutations, "mutations");
        this.mutationLock.lock();
        try {
            ensureNotClosed();
            if (mutations.isEmpty()) {
                this.lastDocumentKeyTransactionDiagnostics.set(null);
                return new IndexingResult(0L, 0L, 0);
            }
            final ArrayList<DocumentMutation> mutationCopy = new ArrayList<>(mutations.size());
            boolean addOnly = true;
            boolean deleteOnly = true;
            for (final DocumentMutation candidate : mutations) {
                final DocumentMutation mutation =
                        Objects.requireNonNull(candidate, "mutation");
                mutationCopy.add(mutation);
                addOnly = addOnly && mutation instanceof AddDocument;
                deleteOnly = deleteOnly && mutation instanceof DeleteByQuery;
            }
            final List<DocumentMutation> mutationList = List.copyOf(mutationCopy);
            final ResidentPlannerEventOperation eventOperation =
                    ResidentPlannerEventContract.classifyPersistentApplyMutationShape(
                            mutationList.size(),
                            addOnly,
                            deleteOnly);
            if (this.persistentMode) {
                final IndexingResult result = applyPersistentMutations(mutationList, eventOperation);
                if ((result.addedDocuments() > 0L || result.deletedDocuments() > 0L)
                        && persistentMutationLifecycleEligible(eventOperation)) {
                    runLifecycleDynamizationTrigger(mutationTrigger(eventOperation), eventOperation);
                }
                return result;
            }

            final ResidentManifestState baseState = this.currentState.get();
            final MutationPlan plan = buildMutationPlan(baseState, mutationList);
            if (!plan.changed()) {
                return new IndexingResult(0L, 0L, 0);
            }
            publish(baseState, plan.barrels(), plan.nextBarrelId());
            runLifecycleDynamizationTrigger(
                    mutationTrigger(eventOperation),
                    postPublicationEventOperation(eventOperation));
            return new IndexingResult(plan.addedDocuments(), plan.deletedDocuments(), plan.affectedBarrels());
        } finally {
            this.mutationLock.unlock();
        }
    }

    /**
     * Executes a resident search over the currently active manifest snapshot.
     *
     * <p>The resident B8e facade supports {@link org.egothor.kernel.api.query.ExactTermQuery}
     * roots, direct {@link PrefixQuery} roots, and {@link WildcardQuery} roots only when the
     * wildcard pattern is the unambiguous trailing-prefix form {@code abc*}. Accepted wildcard
     * roots are translated to {@code PrefixQuery(field, abc)} before expansion. Exact queries
     * remain numeric {@code FieldTermKey} lookups and never consult local lexicons. Prefix queries
     * first expand matching canonical terms through required barrel-local lexicons, enforce the
     * resident globally unique expanded-term hard maximum before posting execution, and then
     * execute the accepted terms through the same exact posting dictionary lookup path. The B8
     * scalar term-frequency scorer makes the two public prefix scoring modes equivalent: a live
     * document matching multiple accepted expanded terms is emitted once with the sum of its
     * accepted-term frequencies. Diagnostics and accepted-term disclosure are observational and do
     * not change scores or result ordering. Leading wildcard, infix wildcard, multiple wildcard,
     * bare wildcard, escaped or ambiguous wildcard, range, match-all, and boolean roots remain
     * unsupported by this resident execution slice.</p>
     *
     * <p>The method acquires a transient reader snapshot, runs fan-out lookup over active barrels,
     * enforces liveDocs, and closes that transient snapshot before returning. Prefix expansion and
     * posting execution are bound to the same pinned snapshot. In persistent mode, a prefix query
     * over a lazy-rebuildable field may materialize an owner-bound auxiliary {@code .gdblx}
     * sidecar before posting execution. That sidecar publication does not publish a manifest
     * generation and does not change logical index visibility.</p>
     *
     * @param request search request containing a supported root query and ranked result window
     * @return immutable ranked result window in kernel rank order; {@link SearchResult#totalHits()}
     *         is exact for executed posting paths, but explicit degraded prefix execution reports
     *         incomplete full-snapshot recall through diagnostics when active barrels are omitted
     * @throws NullPointerException if {@code request} is {@code null}
     * @throws UnsupportedQueryException if the request root query is unsupported, a wildcard root
     *         is not the supported trailing-prefix form, the target field is not prefix-capable, a
     *         required prefix lexicon is unavailable, or prefix expansion exceeds the resident hard
     *         maximum
     * @throws CorruptBarrelException if required local lexicon evidence is corrupt, inconsistent
     *         with the exact posting dictionary, or cannot be read safely
     * @throws IllegalStateException if this kernel is closed
     */
    @Override
    public SearchResult search(final SearchRequest request) {
        Objects.requireNonNull(request, "request");
        ensureNotClosed();
        try (ResidentReaderSnapshot snapshot = acquireCurrentSnapshot()) {
            return search(request, snapshot);
        }
    }

    /**
     * Executes the Gamma public query-string exact, prefix, phrase, and proximity Boolean subset.
     *
     * <p>The resident facade acquires a pinned reader snapshot, delegates parsing and AST binding to
     * {@code kernel-query-execution}, and materializes document key or metadata payloads only after
     * top-N Boolean execution has completed. Resident supplies the
     * snapshot-bound prefix expansion, prefix normalization, and phrase/proximity whole-clause
     * normalization adapters, but does not own query-string AST interpretation, Boolean execution,
     * phrase/proximity matching, scoring, or top-N selection.</p>
     *
     * <p>The default parse policy is strict. Recovered parser output is executable only when
     * enabled explicitly through {@link SearchOptions#queryStringOptions()}. Prefix atoms use the
     * caller's {@link SearchOptions#prefixExpansionOptions()}, including B8 fail-closed defaults,
     * explicit degraded execution policy, diagnostics, disclosure controls, and selected prefix
     * scoring mode. Single-token phrases and phrase/proximity reductions to one retained term may
     * execute as exact terms through Gamma G8c binding. Multi-term phrase and ordered proximity
     * clauses execute through the query-execution Boolean engine when the target field is
     * positional and the pinned snapshot has authoritative positional evidence. General wildcard,
     * range, regex, fuzzy, automaton, pure-negative, and complement-root shapes fail closed by
     * throwing {@link UnsupportedQueryException} with bounded safe diagnostics.
     * Persistent and volatile kernels follow the same query contract; persistent execution may
     * perform local-lexicon I/O required by the pinned snapshot before posting traversal.</p>
     *
     * @param query query string to parse and execute
     * @param topK maximum number of first-window hits to retain; must be positive and must not
     *        exceed {@link SearchWindow#MAX_MAX_HITS}
     * @param options immutable parse, prefix expansion, diagnostics, and disclosure options
     * @return immutable search result containing materialized ranked-window hits and safe diagnostics
     * @throws NullPointerException if {@code query} or {@code options} is {@code null}
     * @throws IllegalArgumentException if {@code topK} is zero, negative, or greater than
     *         {@link SearchWindow#MAX_MAX_HITS}
     * @throws UnsupportedQueryException if parsing, binding, prefix expansion, positive-anchor
     *         validation, or scoring evidence fails closed
     * @throws IllegalStateException if this kernel is closed
     */
    @Override
    public SearchResult search(final String query, final int topK, final SearchOptions options) {
        Objects.requireNonNull(options, "options");
        return search(query, options.withWindow(SearchWindow.first(topK)));
    }

    /**
     * Executes a public query string against all barrels in the currently active manifest snapshot.
     *
     * <p>The method evaluates the complete query against one pinned snapshot and returns only the
     * requested one-based ranked window from {@link SearchOptions#window()}.</p>
     *
     * @param query query string to parse and execute
     * @param options immutable parse, prefix expansion, diagnostics, disclosure, and window options
     * @return immutable search result containing materialized ranked-window hits and safe diagnostics
     * @throws NullPointerException if {@code query} or {@code options} is {@code null}
     * @throws UnsupportedQueryException if parsing, binding, prefix expansion, positive-anchor
     *         validation, or scoring evidence fails closed
     * @throws IllegalStateException if this kernel is closed
     */
    @Override
    public SearchResult search(final String query, final SearchOptions options) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(options, "options");
        ensureNotClosed();
        try (ResidentReaderSnapshot snapshot = acquireCurrentSnapshot()) {
            return search(query, options, snapshot);
        }
    }

    /** Executes against a reader already pinned by the caller for the duration of materialization. */
    SearchResult search(final String query, final SearchOptions options, final ResidentReaderSnapshot snapshot) {
        return materializeQueryStringExactResult(queryStringExecutionResult(query, options, snapshot), snapshot);
    }

    /**
     * Executes a first-window query against one pinned snapshot without reading document keys or
     * metadata for retained candidates.
     *
     * <p>The returned primitive evidence is detached before the snapshot closes. Every candidate
     * is checked against the pinned manifest's barrel identity, local range and live-document
     * state. The result holds no snapshot, cursor or kernel lease. Product callers must validate
     * all local scores and reauthorize the contributing source before merging or disclosing hits.</p>
     *
     * @param query supported query string
     * @param options options whose window starts at rank one and requests at most 1,000 candidates
     * @return detached sorted physical candidates and exact pinned manifest generation
     * @throws NullPointerException if {@code query} or {@code options} is {@code null}
     * @throws IllegalArgumentException if the window is not a bounded first window
     * @throws UnsupportedQueryException if query parsing or execution fails closed
     * @throws IllegalStateException if the kernel is closed or candidate evidence is inconsistent
     */
    public ResidentCandidateWindow searchCandidates(final String query, final SearchOptions options) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(options, "options");
        if (options.window().firstRankInclusive() != 1 || options.window().maxHits() > 1_000) {
            throw new IllegalArgumentException("Candidate search requires a first window of at most 1,000 hits.");
        }
        ensureNotClosed();
        try (ResidentReaderSnapshot snapshot = acquireCurrentSnapshot()) {
            final QueryStringExactExecutionResult result = queryStringExecutionResult(query, options, snapshot);
            final List<ExactBooleanExecutionHit> hits = result.executionResult().hits();
            for (final ExactBooleanExecutionHit hit : hits) {
                validateCandidate(snapshot, hit.barrelOrder(), hit.barrelId(),
                        hit.barrelGeneration(), hit.localDocId());
            }
            return new ResidentCandidateWindow(candidateSource,
                    snapshot.manifestSnapshot().generation().value(), hits);
        }
    }

    /**
     * Verifies that detached candidates still belong to this live kernel and its current manifest.
     *
     * <p>The check pins one short reader snapshot and reads no document key or metadata. It is
     * intended for sources that influenced a federated window even when none of their hits appear
     * on the displayed page. Callers must also reauthorize the physical source and repeat the
     * check at their whole-response disclosure boundary. No snapshot or lease is retained.</p>
     *
     * @param source opaque token carried by the original candidate window
     * @param manifestGeneration exact generation used for the candidate query
     * @throws NullPointerException if {@code source} is {@code null}
     * @throws IllegalArgumentException if {@code manifestGeneration} is negative
     * @throws IllegalStateException if this kernel is closed or the source or generation changed
     */
    public void validateCandidateSnapshot(
            final ResidentCandidateSource source,
            final long manifestGeneration) {
        Objects.requireNonNull(source, "source");
        if (manifestGeneration < 0L) {
            throw new IllegalArgumentException("Candidate manifest generation must be non-negative.");
        }
        if (!source.equals(candidateSource)) {
            throw new IllegalStateException("Candidate belongs to another kernel instance.");
        }
        ensureNotClosed();
        try (ResidentReaderSnapshot snapshot = acquireCurrentSnapshot()) {
            if (snapshot.manifestSnapshot().generation().value() != manifestGeneration) {
                throw new IllegalStateException("Candidate manifest generation is stale.");
            }
        }
    }

    /**
     * Materializes only the selected, already authorized rows of one physical source.
     *
     * <p>All references are validated against one newly pinned snapshot of the exact execution
     * generation before any key or metadata is read. The method does not authorize either payload;
     * the caller must check current product permissions and index incarnation first. A stale or
     * malformed reference fails the entire batch. The returned list is detached and immutable.</p>
     *
     * @param references at most 1,000 displayed physical references from this kernel instance
     * @param includeKeyPresence whether to inspect key presence without reconstructing the key
     * @param includeKey whether to reconstruct and return permitted document keys
     * @param includeMetadata whether to return permitted metadata
     * @return immutable display payloads in the supplied reference order
     * @throws NullPointerException if {@code references} or an element is {@code null}
     * @throws IllegalArgumentException if the batch is oversized or key projection is inconsistent
     * @throws IllegalStateException if the exact generation or a physical candidate is stale
     */
    public List<ResidentMaterializedCandidate> materializeCandidates(
            final List<ResidentCandidateReference> references,
            final boolean includeKeyPresence,
            final boolean includeKey,
            final boolean includeMetadata) {
        Objects.requireNonNull(references, "references");
        if (references.size() > 1_000 || includeKey && !includeKeyPresence) {
            throw new IllegalArgumentException("Candidate materialization projection is invalid.");
        }
        for (final ResidentCandidateReference reference : references) {
            Objects.requireNonNull(reference, "reference");
            if (!reference.source().equals(candidateSource)) {
                throw new IllegalStateException("Candidate belongs to another kernel instance.");
            }
        }
        ensureNotClosed();
        try (ResidentReaderSnapshot snapshot = acquireCurrentSnapshot()) {
            final long generation = snapshot.manifestSnapshot().generation().value();
            for (final ResidentCandidateReference reference : references) {
                Objects.requireNonNull(reference, "reference");
                if (reference.manifestGeneration() != generation) {
                    throw new IllegalStateException("Candidate manifest generation is stale.");
                }
                validateCandidate(snapshot, reference.barrelOrder(), reference.barrelId(),
                        reference.barrelGeneration(), reference.localDocId());
            }
            final ArrayList<ResidentMaterializedCandidate> output = new ArrayList<>(references.size());
            for (final ResidentCandidateReference reference : references) {
                final BarrelReader reader = snapshot.readers().get(reference.barrelOrder());
                final int localDocId = reference.localDocId();
                final boolean hasKey = includeKeyPresence && reader.hasDocumentKey(localDocId);
                final org.egothor.kernel.api.identity.DocumentKey key = includeKey && hasKey
                        ? reader.documentKey(localDocId) : null;
                final org.egothor.kernel.api.doc.DocumentMetadata metadata =
                        includeMetadata && reader.hasDocumentMetadata(localDocId)
                                ? reader.documentMetadata(localDocId) : null;
                output.add(new ResidentMaterializedCandidate(hasKey, key, metadata));
            }
            return List.copyOf(output);
        }
    }

    private static void validateCandidate(
            final ResidentReaderSnapshot snapshot,
            final int barrelOrder,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId) {
        final List<BarrelReader> readers = snapshot.readers();
        final List<BarrelDescriptor> descriptors = snapshot.manifestSnapshot().activeBarrels();
        if (barrelOrder < 0 || barrelOrder >= readers.size() || barrelOrder >= descriptors.size()) {
            throw new IllegalStateException("Candidate barrel order is outside the pinned snapshot.");
        }
        final BarrelReader reader = readers.get(barrelOrder);
        final BarrelDescriptor descriptor = descriptors.get(barrelOrder);
        if (!(reader instanceof ResidentBarrelReader resident)
                || resident.barrelId() != barrelId
                || resident.barrelGeneration() != barrelGeneration
                || descriptor.barrelId() != barrelId
                || descriptor.barrelGeneration() != barrelGeneration
                || localDocId < 0
                || localDocId >= reader.liveDocs().maxDoc()
                || !reader.liveDocs().isLive(localDocId)) {
            throw new IllegalStateException("Candidate is not live in the pinned barrel snapshot.");
        }
    }

    private QueryStringExactExecutionResult queryStringExecutionResult(
            final String query, final SearchOptions options, final ResidentReaderSnapshot snapshot) {
        final ResidentQueryExecutionSnapshot executionSnapshot =
                new ResidentQueryExecutionSnapshot(snapshot, options.skipUsagePolicy());
        final ResidentQueryAnalyzers analyzers = new ResidentQueryAnalyzers();
        final QueryStringExecutionContext queryContext = new QueryStringExecutionContext(
                executionSnapshot,
                new ResidentPrefixNormalizer(analyzers),
                new ResidentPhraseProximityNormalizer(analyzers),
                executionSnapshot);
        final QueryStringExactExecutionResult result = executeQueryString(
                query,
                options.window(),
                options,
                snapshot,
                queryContext,
                analyzers);
        if (!result.isSuccess()) {
            throw new UnsupportedQueryException(
                    "Resident query-string search failed closed before producing public hits.",
                    result.diagnostics());
        }
        return result;
    }

    /**
     * Deletes documents selected by an exact resident query.
     *
     * <p>The resident M4 facade supports {@link org.egothor.kernel.api.query.ExactTermQuery} delete
     * roots only. Delete remains query-style fan-out over active barrels and updates liveDocs state;
     * it does not rewrite immutable posting payloads and does not consult a global document-routing
     * table. In persistent mode, an effective delete publishes one generation through
     * {@code CURRENT} and reopen validation before returning. A delete miss returns {@code 0} and
     * does not publish a new generation. Persistent delete-by-query is an E3 transaction-owned
     * delete source and does not run lifecycle dynamization after the committed delete
     * generation.</p>
     *
     * @apiNote Persistent delete publication has the same failure-phase contract as
     * {@link #applyMutations(List)}. A failure before {@code CURRENT} replacement leaves the old
     * heap-visible generation active and may allow same-instance retry. A failure after
     * {@code CURRENT} replacement may already have made the delete durable; the same instance fails
     * closed, and recovery is by reopening the storage root through
     * {@link #openPersistent(Path, ResidentPersistentOpenOptions)}.
     *
     * @param query exact query used to select documents for liveDocs deletion
     * @return number of documents marked deleted
     * @throws NullPointerException if {@code query} is {@code null}
     * @throws UnsupportedQueryException if {@code query} is not an exact term query
     * @throws ManifestCommitException if persistent publication fails, the writer is stale, or the
     *         required writer lock cannot be obtained
     * @throws IllegalStateException if this kernel is closed
     */
    @Override
    public long deleteByQuery(final Query query) {
        Objects.requireNonNull(query, "query");
        this.mutationLock.lock();
        try {
            ensureNotClosed();
            final ResidentManifestState baseState = this.currentState.get();
            if (this.persistentMode) {
                final ResidentDocumentKeyTransactionPublication publication =
                        executePersistentQueryTransaction(
                                baseState,
                                List.of(query),
                                List.of(),
                                ResidentPlannerEventOperation.DELETE_BY_QUERY);
                return publication.plan().deletedDocuments();
            }
            final DeletePlan deletePlan = buildDeletePlan(baseState, query);
            if (deletePlan.deletedDocuments() == 0L) {
                return 0L;
            }
            publish(baseState, deletePlan.barrels(), baseState.nextBarrelId());
            runLifecycleDynamizationTrigger(
                    ResidentDynamizationTrigger.ON_DELETED_DOCUMENT_SET,
                    ResidentPlannerEventOperation.VOLATILE_DELETE_MUTATION);
            return deletePlan.deletedDocuments();
        } finally {
            this.mutationLock.unlock();
        }
    }

    /**
     * Deletes live documents addressed by a document key.
     *
     * <p>The resolver result is treated as a snapshot-bound plan. Candidates are revalidated
     * against the publication snapshot and authoritative barrel identity metadata immediately
     * before liveDocs are cleared. The operation publishes only liveDocs changes and never mutates
     * immutable barrel files or document-key lookup accelerators in place.</p>
     *
     * @param key logical document key to delete
     * @return number of live documents marked deleted
     * @throws NullPointerException if {@code key} is {@code null}
     * @throws ManifestCommitException if resolver configuration, duplicate-key policy, or
     *         candidate revalidation rejects publication
     * @throws IllegalStateException if this kernel is closed
     */
    @Override
    public long deleteByDocumentKey(final DocumentKey key) {
        Objects.requireNonNull(key, "key");
        this.mutationLock.lock();
        try {
            ensureNotClosed();
            validateDocumentKeyPolicy(key);
            final ResidentManifestState baseState = this.currentState.get();
            final DocumentMutationResolution resolution = resolveDocumentKeyForState(key, baseState);
            final ValidatedDocumentKeyCandidates candidates =
                    validateDocumentKeyCandidates(key, baseState, resolution);
            if (candidates.count() == 0) {
                this.lastDocumentKeyTransactionDiagnostics.set(null);
                return 0L;
            }
            if (candidates.count() > 1
                    && this.documentMutationResolverProfile.identityPolicy().uniquenessPolicy()
                            == DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED) {
                throw new ManifestCommitException(
                        "Document key resolved to multiple live documents under UNIQUE_REQUIRED.");
            }
            final ArrayList<ResidentPublishedBarrel> workingBarrels = new ArrayList<>(baseState.barrels());
            if (this.persistentMode) {
                final ResidentDocumentKeyTransactionPublication publication =
                        executePersistentDocumentKeyTransaction(
                                baseState,
                                List.of(),
                                candidates,
                                1,
                                1L,
                                ResidentPlannerEventOperation.DELETE_BY_DOCUMENT_KEY);
                return publication.plan().deletedDocuments();
            }
            final long deletedDocuments = deleteDocumentKeyCandidates(
                    workingBarrels,
                    candidates,
                    this.persistentResourceBounds,
                    this.persistentMode);
            if (deletedDocuments == 0L) {
                return 0L;
            }
            if (this.persistentMode) {
                publishPersistentLiveDocsOnly(baseState, List.copyOf(workingBarrels));
            } else {
                publish(baseState, List.copyOf(workingBarrels), baseState.nextBarrelId());
            }
            runLifecycleDynamizationTrigger(
                    ResidentDynamizationTrigger.ON_DELETED_DOCUMENT_SET,
                    ResidentPlannerEventOperation.VOLATILE_DELETE_MUTATION);
            return deletedDocuments;
        } finally {
            this.mutationLock.unlock();
        }
    }

    /**
     * Replaces one live document addressed by a document key.
     *
     * <p>The replacement is published as delete plus add in a single manifest generation. If the
     * replacement has no document key, it is indexed with {@code key}; if it already has the same
     * key, it is used as supplied. A different replacement key is rejected because B3 does not
     * define key-changing update semantics. In persistent mode, this document-key transaction does
     * not run lifecycle dynamization after commit because E3c guarantees exactly one manifest
     * publication for the delete-plus-add transaction. In volatile mode, if internal lifecycle
     * dynamization is explicitly enabled, an effective update may also publish one follow-up
     * maintenance generation after the primary update generation has committed.</p>
     *
     * @param key logical document key to update
     * @param replacement replacement document
     * @return mutation summary for the single delete-plus-add publication
     * @throws NullPointerException if {@code key} or {@code replacement} is {@code null}
     * @throws IllegalArgumentException if {@code replacement} carries a different key
     * @throws ManifestCommitException if the key is missing, duplicate, stale, or unsafe for
     *         publication
     * @throws IllegalStateException if this kernel is closed
     */
    @Override
    public IndexingResult updateByDocumentKey(final DocumentKey key, final DocumentInput replacement) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(replacement, "replacement");
        final DocumentInput replacementWithKey = replacementForDocumentKeyUpdate(key, replacement);
        this.mutationLock.lock();
        ResidentManifestState baseState = null;
        try {
            ensureNotClosed();
            validateDocumentKeyPolicy(key);
            baseState = this.currentState.get();
            final DocumentMutationResolution resolution = resolveDocumentKeyForState(key, baseState);
            final ValidatedDocumentKeyCandidates candidates =
                    validateDocumentKeyCandidates(key, baseState, resolution);
            if (candidates.count() == 0) {
                throw new ManifestCommitException("Document key does not match a live document.");
            }
            if (candidates.count() != 1) {
                throw new ManifestCommitException(
                        "Document key update requires exactly one live document.");
            }
            if (this.persistentMode) {
                final ResidentDocumentKeyTransactionPublication publication =
                        executePersistentDocumentKeyTransaction(
                                baseState,
                                List.of(replacementWithKey),
                                candidates,
                                1,
                                1L,
                                ResidentPlannerEventOperation.UPDATE_BY_DOCUMENT_KEY);
                if (publication.plan().deletedDocuments() != 1L) {
                    throw new ManifestCommitException(
                            "Document key update candidate became non-live before publication.");
                }
                return new IndexingResult(
                        publication.plan().addedDocuments(),
                        publication.plan().deletedDocuments(),
                        publication.plan().affectedBarrels());
            }
            final ArrayList<ResidentPublishedBarrel> workingBarrels = new ArrayList<>(baseState.barrels());
            final ArrayList<ResidentPublishedBarrel> addedBarrels = new ArrayList<>(1);
            final long deletedDocuments = deleteDocumentKeyCandidates(
                    workingBarrels,
                    candidates,
                    this.persistentResourceBounds,
                    false);
            if (deletedDocuments != 1L) {
                throw new ManifestCommitException("Document key update candidate became non-live before publication.");
            }
            final long nextBarrelId = addDocument(
                    workingBarrels,
                    addedBarrels,
                    baseState.nextBarrelId(),
                    replacementWithKey);
            final MutationPlan plan = new MutationPlan(
                    List.copyOf(workingBarrels),
                    nextBarrelId,
                    1L,
                    deletedDocuments,
                    affectedBarrels(baseState.barrels(), workingBarrels, addedBarrels.size()));
            publish(baseState, plan.barrels(), plan.nextBarrelId());
            runLifecycleDynamizationTrigger(
                    ResidentDynamizationTrigger.ON_UPDATED_DOCUMENT_SET,
                    ResidentPlannerEventOperation.VOLATILE_UPDATE_BY_DOCUMENT_KEY);
            return new IndexingResult(plan.addedDocuments(), plan.deletedDocuments(), plan.affectedBarrels());
        } catch (final ManifestCommitException exception) {
            recordEntryPointStaleDiagnosticsIfNeeded(
                    baseState,
                    1L,
                    1L,
                    ResidentPlannerEventOperation.UPDATE_BY_DOCUMENT_KEY,
                    exception);
            throw exception;
        } finally {
            this.mutationLock.unlock();
        }
    }

    /**
     * Publishes a document-key-aware add-or-update barrel operation.
     *
     * <p>Keyed input documents define a delete set against the base manifest, while unkeyed input
     * documents are added without participating in document-key resolution. In persistent mode, the
     * transaction may retain changed active barrels with new liveDocs, adopt ghost add evidence
     * as-is, or merge selected active and ghost evidence into one replacement target before
     * publishing exactly one final manifest generation. The public result counts old barrels whose
     * liveDocs changed or that were consumed by the transaction merge, and new manifest barrels
     * adopted or emitted by the operation. Persistent document-key transactions do not run
     * lifecycle dynamization after commit because E3 transactions are already pre-publication
     * dynamization decisions. In volatile mode, if internal lifecycle dynamization is explicitly
     * enabled, the operation may also publish one follow-up maintenance generation after the
     * primary generation has committed.</p>
     *
     * @param documents documents to add or replace by key
     * @return logical publication counts
     * @throws NullPointerException if {@code documents} or an element is {@code null}
     * @throws ManifestCommitException if resolver, validation, or persistent publication fails
     * @throws IllegalStateException if this kernel is closed
     */
    @Override
    public DocumentKeyAddOrUpdateResult addOrUpdateDocumentsByDocumentKey(
            final Iterable<DocumentInput> documents) {
        final BulkDocumentKeyInputs inputs = collectDocumentKeyAddOrUpdateInputs(documents);
        this.mutationLock.lock();
        ResidentManifestState baseState = null;
        try {
            ensureNotClosed();
            if (inputs.documents().isEmpty()) {
                this.lastDocumentKeyTransactionDiagnostics.set(null);
                return new DocumentKeyAddOrUpdateResult(0L, 0L, 0L, 0L, 0L, 0L, 0, 0, 0);
            }
            baseState = this.currentState.get();
            final BulkDocumentKeyDeleteSet deleteSet = resolveBulkDocumentKeyDeleteSet(inputs.keys(), baseState);
            if (this.persistentMode) {
                final ResidentDocumentKeyTransactionPublication publication =
                        executePersistentDocumentKeyTransaction(
                                baseState,
                                inputs.documents(),
                                deleteSet.toValidatedCandidates(),
                                deleteSet.replacedKeyCount(),
                                inputs.keys().size(),
                                ResidentPlannerEventOperation.ADD_OR_UPDATE_DOCUMENTS_BY_DOCUMENT_KEY);
                final MutationPlan plan = publication.plan();
                return new DocumentKeyAddOrUpdateResult(
                        inputs.documents().size(),
                        inputs.keys().size(),
                        inputs.unkeyedInputDocumentCount(),
                        deleteSet.replacedKeyCount(),
                        plan.deletedDocuments(),
                        inputs.documents().size(),
                        Math.addExact(publication.liveDocsOnlyBarrelCount(), publication.consumedActiveBarrelCount()),
                        Math.max(publication.adoptedGhostCount(), publication.emittedBarrelCount()),
                        plan.affectedBarrels());
            }
            final ArrayList<ResidentPublishedBarrel> workingBarrels = new ArrayList<>(baseState.barrels());
            final BulkDeleteApplication deleteApplication =
                    deleteBulkDocumentKeyCandidates(workingBarrels, deleteSet, this.persistentResourceBounds, false);
            final ArrayList<ResidentPublishedBarrel> addedBarrels = new ArrayList<>(1);
            final long nextBarrelId = addDocumentsInConfiguredMode(
                    workingBarrels,
                    addedBarrels,
                    baseState.nextBarrelId(),
                    inputs.documents());
            final int affectedBarrels = deleteApplication.affectedOldBarrels() + addedBarrels.size();
            final MutationPlan plan = new MutationPlan(
                    List.copyOf(workingBarrels),
                    nextBarrelId,
                    inputs.documents().size(),
                    deleteApplication.deletedDocuments(),
                    affectedBarrels);
            publish(baseState, plan.barrels(), plan.nextBarrelId());
            runLifecycleDynamizationTrigger(
                    deleteApplication.deletedDocuments() > 0L
                            ? ResidentDynamizationTrigger.ON_UPDATED_DOCUMENT_SET
                            : ResidentDynamizationTrigger.ON_NEW_BARREL,
                    ResidentPlannerEventOperation.VOLATILE_ADD_OR_UPDATE_DOCUMENTS_BY_DOCUMENT_KEY);
            return new DocumentKeyAddOrUpdateResult(
                    inputs.documents().size(),
                    inputs.keys().size(),
                    inputs.unkeyedInputDocumentCount(),
                    deleteSet.replacedKeyCount(),
                    deleteApplication.deletedDocuments(),
                    inputs.documents().size(),
                    deleteApplication.affectedOldBarrels(),
                    addedBarrels.size(),
                    affectedBarrels);
        } catch (final ManifestCommitException exception) {
            recordEntryPointStaleDiagnosticsIfNeeded(
                    baseState,
                    inputs.documents().size(),
                    inputs.keys().size(),
                    ResidentPlannerEventOperation.ADD_OR_UPDATE_DOCUMENTS_BY_DOCUMENT_KEY,
                    exception);
            throw exception;
        } finally {
            this.mutationLock.unlock();
        }
    }

    /**
     * Runs explicit maintenance cleanup for this persistent kernel's storage root.
     *
     * <p>Cleanup is maintenance, not commit. This method reads {@code CURRENT}, reads
     * retained manifests, classifies storage-root entries, and may attempt to delete
     * resident-owned files that are obsolete, stale, or abandoned under {@code options}.
     * It never publishes a manifest, never rewrites existing manifest files, never
     * rewrites {@code CURRENT}, never rolls back to an older generation, never repairs
     * persistent files, never mutates {@code .gdbb}, {@code .gdbld}, {@code .gdbdk}, or
     * {@code .gdbkf} files in place, and never changes the logical index state observed
     * by search, delete, update, add, reopen, or reader snapshots.</p>
     *
     * <p>Retention is derived from the manifest generation selected by {@code CURRENT}
     * after the resident persistent writer lock is acquired and before classification
     * begins. The current manifest generation is always retained. The configured number
     * of immediately preceding generation numbers is retained when those manifests exist
     * and can be read; missing older generations are not synthesized. Files referenced by
     * retained manifests, the persistent control files, and retained owner-bound
     * auxiliary candidate filters are preserved. Reader snapshots acquired from this
     * kernel hold the immutable state they observed. The previous-generation retention
     * window defines what cleanup preserves, not how far cleanup scans; known obsolete
     * resident artifacts much older than the retained generation set may still be
     * classified and removed when no retained manifest references them. The window is
     * therefore the operator's conservative protection for long-lived
     * snapshots, recently reopened readers, and cooperating processes that may still hold
     * handles to older immutable files.</p>
     *
     * <p>Unknown files are preserved. Ordinary unknown files are counted and may be
     * logged through this class's {@link java.util.logging.Logger} at {@link
     * java.util.logging.Level#INFO}. Suspicious kernel-like unknown files are counted,
     * contribute warning events, and may be logged at {@link
     * java.util.logging.Level#WARNING}. Logging and returned file-name samples are
     * guarded by {@link ResidentPersistentCleanupOptions#maxReportedFileNames()} so a
     * large directory cannot force unbounded diagnostic output.</p>
     *
     * <p>If {@link ResidentPersistentCleanupOptions#dryRun()} is {@code true}, the same
     * writer lock acquisition, {@code CURRENT} read, retention construction, directory
     * scan, metadata probing, unknown-file preservation, and classification are
     * performed, but no filesystem deletion is attempted. Obsolete candidates are
     * reported and categorized as dry-run skips. In delete mode, failed delete attempts
     * are reported as retry candidates. A retry candidate means only that the entry was
     * eligible for deletion and the attempt failed during this pass; it does not imply
     * logical corruption, commit failure, or guaranteed success on a later pass.</p>
     *
     * <p>Platform delete-open-file behavior is intentionally exposed as a maintenance
     * outcome, not hidden behind logical state changes. On POSIX-like filesystems, an
     * unlinked file can remain available to processes that already hold an open handle.
     * On platforms such as Windows, deleting an open or memory-mapped file may fail until
     * the handle or mapping is released. Such failures are counted as failed deletes and
     * retry candidates; the current logical generation remains unchanged.</p>
     *
     * <p><strong>Concurrency:</strong> this instance serializes cleanup with local
     * mutation publication and close through the same mutation lock used by mutation
     * methods. The maintenance pass also obtains the resident persistent writer lock
     * used by manifest publication. If that writer lock is unavailable or already held
     * in this JVM, this method fails before deleting any file. Searches and already
     * acquired reader snapshots continue to observe their immutable generations. Do not
     * rely on cleanup as a substitute for closing old readers, coordinating multiple
     * writers, or repairing storage modified by a competing writer.</p>
     *
     * <p>The pass performs filesystem I/O: it reads {@code CURRENT}, scans the storage
     * root, reads retained manifests, probes file metadata, optionally obtains
     * last-modified timestamps for known temporary or staging artifacts, and in delete
     * mode issues one or more delete operations for eligible candidates. Classification
     * is deterministic for a stable directory snapshot. Expected memory use is
     * proportional to the number of storage-root entries plus retained manifest entries,
     * retained-owner identities, and bounded diagnostic samples. Runtime is dominated by
     * directory scanning, manifest parsing, metadata probes, logger level checks for
     * preserved unknown files, and filesystem delete latency; this method is not part of
     * the query, ingestion, scoring, or posting-decoding hot paths.</p>
     *
     * @param options cleanup policy and reporting limits
     * @return immutable maintenance result whose counts describe classification,
     *         deletion, skipped entries, preserved unknown files, failed deletes, retry
     *         candidates, and cheaply known retained or deleted bytes for this pass
     * @throws IOException if reading {@code CURRENT}, scanning the storage root, reading
     *         retained manifests, opening the writer-lock file, releasing cleanup
     *         resources, or required filesystem metadata access fails
     * @throws NullPointerException if {@code options} is {@code null}
     * @throws IllegalStateException if this kernel is closed or is not a persistent kernel
     * @throws ManifestCommitException if the required resident persistent writer lock is
     *         unavailable, already held in this JVM, or becomes invalid before cleanup can
     *         proceed safely
     */
    public ResidentPersistentCleanupResult cleanupPersistentStorage(
            final ResidentPersistentCleanupOptions options) throws IOException {
        Objects.requireNonNull(options, "options");
        validateNotDynamizationEvent(ResidentPlannerEventOperation.CLEANUP);
        this.mutationLock.lock();
        try {
            ensureNotClosed();
            if (!this.persistentMode) {
                throw new IllegalStateException("Resident persistent cleanup requires a persistent kernel.");
            }
            return ResidentPersistentFacadeBridge.cleanupPersistentStorage(
                    this.persistentStorageDirectory,
                    this.persistentResourceBounds,
                    options,
                    LOGGER);
        } finally {
            this.mutationLock.unlock();
        }
    }

    /**
     * Runs explicit cleanup with the default resident persistent cleanup policy.
     *
     * <p>This convenience method is equivalent to calling {@link
     * #cleanupPersistentStorage(ResidentPersistentCleanupOptions)} with {@link
     * ResidentPersistentCleanupOptions#defaults()}. It uses delete mode, retains the
     * current manifest generation plus two previous generations, preserves unknown
     * files, retains owner-bound auxiliary candidate filters with retained barrels, and
     * treats known resident temporary artifacts as stale after the default age.</p>
     *
     * <p>The same maintenance-only, writer-lock, retention, reader-snapshot, platform
     * delete-open-file, dry-run, logging, retry-candidate, concurrency, I/O,
     * performance, and result-count contracts documented by {@link
     * #cleanupPersistentStorage(ResidentPersistentCleanupOptions)} apply.</p>
     *
     * @return immutable maintenance result for the default cleanup policy
     * @throws IOException if filesystem access fails
     * @throws IllegalStateException if this kernel is closed or is not a persistent kernel
     * @throws ManifestCommitException if the required resident persistent writer lock is
     *         unavailable, already held in this JVM, or becomes invalid before cleanup can
     *         proceed safely
     * @see #cleanupPersistentStorage(ResidentPersistentCleanupOptions)
     */
    public ResidentPersistentCleanupResult cleanupPersistentStorage() throws IOException {
        return cleanupPersistentStorage(ResidentPersistentCleanupOptions.defaults());
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        this.mutationLock.lock();
        try {
            this.closed.set(true);
            this.currentState.get().retire();
        } finally {
            this.mutationLock.unlock();
        }
    }

    private void replaceCurrentState(final ResidentManifestState replacement) {
        final ResidentManifestState previous = this.currentState.getAndSet(Objects.requireNonNull(
                replacement,
                "replacement"));
        previous.retire();
    }

    private ResidentReaderSnapshot acquireCurrentSnapshot() {
        while (true) {
            final ResidentManifestState state = this.currentState.get();
            final ResidentReaderSnapshot snapshot = state.tryAcquireSnapshot();
            if (snapshot != null) {
                return snapshot;
            }
            ensureNotClosed();
        }
    }

    SearchResult search(final SearchRequest request, final ResidentReaderSnapshot snapshot) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(snapshot, "snapshot");
        if (request.query() instanceof PrefixQuery) {
            return this.prefixSearcher.search(request, snapshot, PrefixExpansionClauseKind.PREFIX_QUERY);
        }
        if (request.query() instanceof WildcardQuery wildcardQuery) {
            final PrefixQuery prefixQuery = translateTrailingWildcard(wildcardQuery);
            return this.prefixSearcher.search(
                    new SearchRequest(prefixQuery, request.window(), request.options()),
                    snapshot,
                    PrefixExpansionClauseKind.WILDCARD_TRAILING_PREFIX);
        }
        return this.searcher.search(request, snapshot.readers());
    }

    private QueryStringExactExecutionResult executeQueryString(
            final String query,
            final SearchWindow window,
            final SearchOptions options,
            final ResidentReaderSnapshot snapshot,
            final QueryStringExecutionContext queryContext,
            final ResidentQueryAnalyzers analyzers) {
        return this.queryStringExactExecutor.execute(
                queryContext,
                new QueryStringExactExecutionRequest(
                        query,
                        window.rankingHitLimit(),
                        options,
                        snapshot.manifestSnapshot().schemaSnapshot(),
                        this.termHashFunction,
                        new ResidentExactTermNormalizer(analyzers), window.zeroBasedStartIndex()));
    }

    private SearchResult materializeQueryStringExactResult(
            final QueryStringExactExecutionResult result,
            final ResidentReaderSnapshot snapshot) {
        final List<ExactBooleanExecutionHit> executionHits = result.executionResult().hits();
        final ArrayList<SearchHit> hits = new ArrayList<>(executionHits.size());
        final List<BarrelReader> readers = snapshot.readers();
        for (final ExactBooleanExecutionHit executionHit : executionHits) {
            final ResidentBarrelReader reader = readerFor(readers, executionHit);
            final int localDocId = executionHit.localDocId();
            org.egothor.kernel.api.identity.DocumentKey key = null;
            if (reader.hasDocumentKey(localDocId)) {
                key = reader.documentKey(localDocId);
            }
            org.egothor.kernel.api.doc.DocumentMetadata metadata = null;
            if (reader.hasDocumentMetadata(localDocId)) {
                metadata = reader.documentMetadata(localDocId);
            }
            hits.add(new SearchHit(
                    executionHit.barrelId(),
                    localDocId,
                    -1L,
                    executionHit.score(),
                    key,
                    metadata));
        }
        return new SearchResult(hits, result.executionResult().totalHits(), TotalHitRelation.EXACT, result.diagnostics());
    }

    private static ResidentBarrelReader readerFor(
            final List<BarrelReader> readers,
            final ExactBooleanExecutionHit hit) {
        final BarrelReader reader = readers.get(hit.barrelOrder());
        if (reader instanceof ResidentBarrelReader residentReader
                && residentReader.barrelId() == hit.barrelId()
                && residentReader.barrelGeneration() == hit.barrelGeneration()) {
            return residentReader;
        }
        throw new IllegalStateException("Query-string exact execution returned a hit from an unknown barrel.");
    }

    private static PrefixQuery translateTrailingWildcard(final WildcardQuery query) {
        final byte[] normalizedPattern = query.normalizedPattern();
        int wildcardIndex = -1;
        for (int index = 0; index < normalizedPattern.length; index++) {
            final byte value = normalizedPattern[index];
            if (value == (byte) '*') {
                if (wildcardIndex >= 0) {
                    throw unsupportedWildcardShape(query);
                }
                wildcardIndex = index;
            } else if (isUnsupportedWildcardOperator(value)) {
                throw unsupportedWildcardShape(query);
            }
        }
        if (wildcardIndex <= 0 || wildcardIndex != normalizedPattern.length - 1) {
            throw unsupportedWildcardShape(query);
        }
        return new PrefixQuery(query.fieldId(), normalizedPatternPrefix(normalizedPattern, wildcardIndex));
    }

    private static byte[] normalizedPatternPrefix(final byte[] normalizedPattern, final int prefixLength) {
        final byte[] normalizedPrefix = new byte[prefixLength];
        System.arraycopy(normalizedPattern, 0, normalizedPrefix, 0, prefixLength);
        return normalizedPrefix;
    }

    private static boolean isUnsupportedWildcardOperator(final byte value) {
        return value == (byte) '?'
                || value == (byte) '\\'
                || value == (byte) '['
                || value == (byte) ']'
                || value == (byte) '{'
                || value == (byte) '}'
                || value == (byte) '('
                || value == (byte) ')'
                || value == (byte) '|'
                || value == (byte) '+'
                || value == (byte) '.'
                || value == (byte) '^'
                || value == (byte) '$';
    }

    private static UnsupportedQueryException unsupportedWildcardShape(final WildcardQuery query) {
        final SearchDiagnostics diagnostics = new SearchDiagnostics(List.of(new PrefixExpansionDiagnostics(
                PrefixExpansionClauseKind.WILDCARD_UNSUPPORTED,
                query.fieldId(),
                new byte[0],
                PrefixExpansionStrategy.COMPLETE,
                0,
                0,
                0L,
                0L,
                false,
                false,
                false,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                false,
                PrefixAcceptedTermDisclosureStatus.NOT_REQUESTED,
                List.of(),
                PrefixExpansionFailureReason.UNSUPPORTED_WILDCARD_SHAPE)));
        return new UnsupportedQueryException(
                "Resident WildcardQuery supports only one trailing '*' byte with a non-empty prefix.",
                diagnostics);
    }

    ResidentManifestState currentState() {
        return this.currentState.get();
    }

    ResidentPrefixExpansionPlan planPrefixExpansion(
            final PrefixQuery query,
            final long hardLocalTermScanLimit) {
        Objects.requireNonNull(query, "query");
        ensureNotClosed();
        return ResidentPrefixExpansionPlanner.plan(query, this.currentState.get(), hardLocalTermScanLimit);
    }

    SearchResult searchPrefixFirstN(
            final PrefixQuery query,
            final int topK,
            final int firstN,
            final int hardMaxExpandedTerms) {
        Objects.requireNonNull(query, "query");
        ensureNotClosed();
        try (ResidentReaderSnapshot snapshot = acquireCurrentSnapshot()) {
            return this.prefixSearcher.searchFirstN(
                    query,
                    topK,
                    snapshot.state(),
                    firstN,
                    hardMaxExpandedTerms);
        }
    }

    SearchResult searchPrefixComplete(
            final PrefixQuery query,
            final int topK,
            final int hardMaxExpandedTerms) {
        Objects.requireNonNull(query, "query");
        ensureNotClosed();
        try (ResidentReaderSnapshot snapshot = acquireCurrentSnapshot()) {
            return this.prefixSearcher.searchComplete(query, topK, snapshot.state(), hardMaxExpandedTerms);
        }
    }

    SearchResult searchPrefixGlobalIdfTopN(
            final PrefixQuery query,
            final int topK,
            final int topN,
            final int hardMaxExpandedTerms) {
        Objects.requireNonNull(query, "query");
        ensureNotClosed();
        try (ResidentReaderSnapshot snapshot = acquireCurrentSnapshot()) {
            return this.prefixSearcher.searchGlobalIdfTopN(
                    query,
                    topK,
                    snapshot.state(),
                    topN,
                    hardMaxExpandedTerms);
        }
    }

    DocumentMutationResolution resolveDocumentKey(final DocumentKey key) {
        Objects.requireNonNull(key, "key");
        this.mutationLock.lock();
        try {
            ensureNotClosed();
            ensureLazyDocumentKeyIndexesForConfiguredStrategy();
            return resolveDocumentKeyForState(key, this.currentState.get());
        } finally {
            this.mutationLock.unlock();
        }
    }

    ResidentDocumentKeyTransactionDiagnostics lastDocumentKeyTransactionDiagnostics() {
        return this.lastDocumentKeyTransactionDiagnostics.get();
    }

    IndexingResult applyPersistentQueryTransaction(
            final List<Query> deleteQueries,
            final List<DocumentInput> ghostDocuments) {
        Objects.requireNonNull(deleteQueries, "deleteQueries");
        Objects.requireNonNull(ghostDocuments, "ghostDocuments");
        final ArrayList<Query> queryCopy = new ArrayList<>(deleteQueries.size());
        for (int index = 0; index < deleteQueries.size(); index++) {
            queryCopy.add(Objects.requireNonNull(deleteQueries.get(index), "deleteQueries[" + index + "]"));
        }
        final ArrayList<DocumentInput> ghostCopy = new ArrayList<>(ghostDocuments.size());
        for (int index = 0; index < ghostDocuments.size(); index++) {
            ghostCopy.add(Objects.requireNonNull(ghostDocuments.get(index), "ghostDocuments[" + index + "]"));
        }
        this.mutationLock.lock();
        try {
            ensureNotClosed();
            if (!this.persistentMode) {
                throw new IllegalStateException("Query transactions require a persistent resident tanker.");
            }
            final ResidentManifestState baseState = this.currentState.get();
            final ResidentDocumentKeyTransactionPublication publication =
                    executePersistentQueryTransaction(
                            baseState,
                            List.copyOf(queryCopy),
                            List.copyOf(ghostCopy),
                            ResidentPlannerEventOperation.INTERNAL_QUERY_TRANSACTION);
            final MutationPlan plan = publication.plan();
            return new IndexingResult(plan.addedDocuments(), plan.deletedDocuments(), plan.affectedBarrels());
        } finally {
            this.mutationLock.unlock();
        }
    }

    private DocumentMutationResolution resolveDocumentKeyForState(
            final DocumentKey key,
            final ResidentManifestState state) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(state, "state");
        if (!this.documentMutationResolverProfile.resolutionEnabled()) {
            return resolverUnsupportedResolution(
                    DocumentMutationFallbackReason.NONE,
                    "document-key resolution is disabled");
        }
        if (this.documentMutationResolverProfile.strategyChain()
                .contains(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP)) {
            final boolean missingIndex = hasMissingDocumentKeyLookupIndex(state);
            if (missingIndex) {
                if (this.documentMutationResolverProfile.fallbackAllowed()
                        && this.documentMutationResolverProfile.fallbackStrategy()
                                == DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY) {
                    return resolveExactKeywordFallback(
                            key,
                            state,
                            DocumentMutationFallbackReason.MISSING_DOCUMENT_KEY_INDEX);
                }
                return resolverUnsupportedResolution(
                        DocumentMutationFallbackReason.FALLBACK_DISABLED,
                        "document-key index is missing for at least one active keyed barrel");
            }
            return resolveFilteredBarrelLocalDocumentKey(key, state);
        }
        if (this.documentMutationResolverProfile.strategyChain()
                .contains(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX)) {
            final boolean missingIndex = hasMissingDocumentKeyLookupIndex(state);
            if (missingIndex) {
                if (this.documentMutationResolverProfile.fallbackAllowed()
                        && this.documentMutationResolverProfile.fallbackStrategy()
                                == DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY) {
                    return resolveExactKeywordFallback(
                            key,
                            state,
                            DocumentMutationFallbackReason.MISSING_DOCUMENT_KEY_INDEX);
                }
                return resolverUnsupportedResolution(
                        DocumentMutationFallbackReason.FALLBACK_DISABLED,
                        "document-key index is missing for at least one active keyed barrel");
            }
            return resolveBarrelLocalDocumentKey(key, state);
        }
        if (this.documentMutationResolverProfile.strategyChain()
                .contains(DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY)) {
            return resolveExactKeywordFallback(
                    key,
                    state,
                    DocumentMutationFallbackReason.NONE);
        }
        return resolverUnsupportedResolution(
                DocumentMutationFallbackReason.PREFERRED_STRATEGY_UNSUPPORTED,
                "configured document-key resolver strategy is not supported by resident B4");
    }

    private boolean ensureLazyDocumentKeyIndexesForConfiguredStrategy() {
        if (!this.documentMutationResolverProfile.strategyChain()
                .contains(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX)
                && !this.documentMutationResolverProfile.strategyChain()
                        .contains(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP)) {
            return false;
        }
        return ensureLazyDocumentKeyIndexesIfNeeded();
    }

    private void validateDocumentKeyPolicy(final DocumentKey key) {
        final String expectedPolicyId = this.documentMutationResolverProfile.identityPolicy().keyPolicyId();
        if (!expectedPolicyId.equals(key.keyPolicyId())) {
            throw new IllegalArgumentException(
                    "Document key policy id does not match the active resolver profile.");
        }
    }

    private static DocumentInput replacementForDocumentKeyUpdate(
            final DocumentKey key,
            final DocumentInput replacement) {
        if (!replacement.hasDocumentKey()) {
            return replacement.withDocumentKey(key);
        }
        if (!replacement.documentKey().equals(key)) {
            throw new IllegalArgumentException(
                    "Replacement document key must be absent or equal to the update key.");
        }
        return replacement;
    }

    private BulkDocumentKeyInputs collectDocumentKeyAddOrUpdateInputs(
            final Iterable<DocumentInput> documents) {
        Objects.requireNonNull(documents, "documents");
        final ArrayList<DocumentInput> inputDocuments = new ArrayList<>();
        final ArrayList<DocumentKey> keys = new ArrayList<>();
        final DocumentKeyCollisionPolicy collisionPolicy =
                this.documentMutationResolverProfile.identityPolicy().collisionPolicy();
        HashMap<DocumentKey, Integer> strictKeys = null;
        HashMap<TermHash, Integer> fastHashes = null;
        int index = 0;
        for (final DocumentInput document : documents) {
            final DocumentInput input = Objects.requireNonNull(document, "documents[" + index + "]");
            inputDocuments.add(input);
            if (input.hasDocumentKey()) {
                final DocumentKey key = input.documentKey();
                validateDocumentKeyPolicy(key);
                final Integer previous;
                if (collisionPolicy == DocumentKeyCollisionPolicy.FAST_HASH_ONLY) {
                    if (fastHashes == null) {
                        fastHashes = newDocumentKeyHashInputMap();
                    }
                    previous = fastHashes.putIfAbsent(key.keyHash(), index);
                } else {
                    if (strictKeys == null) {
                        strictKeys = newDocumentKeyInputMap();
                    }
                    previous = strictKeys.putIfAbsent(key, index);
                }
                if (previous != null) {
                    throw new IllegalArgumentException(
                            "Duplicate document key in add-or-update input at indexes "
                                    + previous + " and " + index + ".");
                }
                keys.add(key);
            }
            index++;
        }
        return new BulkDocumentKeyInputs(
                List.copyOf(inputDocuments),
                List.copyOf(keys),
                inputDocuments.size() - keys.size());
    }

    private static HashMap<DocumentKey, Integer> newDocumentKeyInputMap() {
        return new HashMap<>();
    }

    private static HashMap<TermHash, Integer> newDocumentKeyHashInputMap() {
        return new HashMap<>();
    }

    private ValidatedDocumentKeyCandidates validateDocumentKeyCandidates(
            final DocumentKey key,
            final ResidentManifestState state,
            final DocumentMutationResolution resolution) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(resolution, "resolution");
        switch (resolution.status()) {
            case MISSING_KEY, DELETED_CANDIDATE -> {
                return ValidatedDocumentKeyCandidates.empty();
            }
            case UNIQUE_HIT, DUPLICATE_HIT, DUPLICATE_KEY_REJECTED -> {
                return validateLiveDocumentKeyCandidateLocations(key, state, resolution.candidates());
            }
            case TOO_MANY_CANDIDATES -> throw new ManifestCommitException(
                    "Document key resolver exceeded the configured candidate limit.");
            case HASH_COLLISION_REJECTED -> throw new ManifestCommitException(
                    "Document key resolver rejected a hash collision.");
            case UNVERIFIED_CANDIDATE -> throw new ManifestCommitException(
                    "Document key resolver returned an unverified candidate.");
            case UNSUPPORTED_STRATEGY -> throw new ManifestCommitException(
                    "Document key resolver is unsupported: " + resolution.diagnostics().unsupportedReason());
            case STALE_CANDIDATE -> throw new ManifestCommitException(
                    "Document key resolver returned a stale candidate.");
        }
        throw new ManifestCommitException("Document key resolver returned an unknown status.");
    }

    private ValidatedDocumentKeyCandidates validateLiveDocumentKeyCandidateLocations(
            final DocumentKey key,
            final ResidentManifestState state,
            final List<DocumentLocationCandidate> candidates) {
        final int candidateCount = candidates.size();
        final int[] barrelIndexes = new int[candidateCount];
        final int[] localDocIds = new int[candidateCount];
        final byte[] normalizedKeyBytes = key.copyNormalizedKeyBytes();
        int accepted = 0;
        for (int index = 0; index < candidateCount; index++) {
            final DocumentLocationCandidate candidate = candidates.get(index);
            final CandidateValidation validation = validateDocumentKeyCandidate(
                    key,
                    normalizedKeyBytes,
                    state,
                    candidate);
            if (validation.live()) {
                barrelIndexes[accepted] = validation.barrelIndex();
                localDocIds[accepted] = candidate.localDocId();
                accepted++;
            }
        }
        if (accepted == 0) {
            return ValidatedDocumentKeyCandidates.empty();
        }
        return new ValidatedDocumentKeyCandidates(barrelIndexes, localDocIds, accepted);
    }

    private CandidateValidation validateDocumentKeyCandidate(
            final DocumentKey key,
            final byte[] normalizedKeyBytes,
            final ResidentManifestState state,
            final DocumentLocationCandidate candidate) {
        if (candidate.isStaleFor(state.generation())) {
            throw new ManifestCommitException("Document key resolver candidate is stale.");
        }
        if (!candidate.keyHash().equals(key.keyHash())) {
            throw new ManifestCommitException("Document key resolver candidate hash does not match the requested key.");
        }
        if (candidate.verificationState() == DocumentLocationVerificationState.HASH_COLLISION_REJECTED) {
            throw new ManifestCommitException("Document key resolver candidate was rejected as a hash collision.");
        }
        final int barrelIndex = findActiveBarrelIndex(state, candidate.barrelId());
        if (barrelIndex < 0) {
            throw new ManifestCommitException("Document key resolver candidate references an inactive barrel.");
        }
        final ResidentPublishedBarrel barrel = state.barrels().get(barrelIndex);
        if (candidate.localDocId() >= barrel.indexedBarrel().maxDoc()) {
            throw new ManifestCommitException("Document key resolver candidate localDocId is outside the barrel.");
        }
        final ResidentDocumentIdentityIndex.Entry identity =
                barrel.indexedBarrel().identityIndex().entry(candidate.localDocId());
        if (identity == null) {
            throw new ManifestCommitException("Document key resolver candidate has no authoritative document key.");
        }
        validateDocumentKeyCandidateIdentity(key, normalizedKeyBytes, identity);
        return new CandidateValidation(barrelIndex, barrel.liveDocs().isLive(candidate.localDocId()));
    }

    private void validateDocumentKeyCandidateIdentity(
            final DocumentKey key,
            final byte[] normalizedKeyBytes,
            final ResidentDocumentIdentityIndex.Entry identity) {
        if (!identity.keyPolicyId().equals(key.keyPolicyId())) {
            throw new ManifestCommitException("Document key resolver candidate policy id does not match.");
        }
        if (identity.keyHashHigh() != key.keyHash().high() || identity.keyHashLow() != key.keyHash().low()) {
            throw new ManifestCommitException("Document key resolver candidate key hash does not match.");
        }
        if (this.documentMutationResolverProfile.identityPolicy().collisionPolicy()
                == DocumentKeyCollisionPolicy.STRICT_COLLISION_CHECK
                && !identity.matchesNormalizedKeyBytes(normalizedKeyBytes)) {
            throw new ManifestCommitException("Document key resolver candidate canonical key does not match.");
        }
    }

    private static int findActiveBarrelIndex(final ResidentManifestState state, final long barrelId) {
        final List<ResidentPublishedBarrel> barrels = state.barrels();
        for (int index = 0; index < barrels.size(); index++) {
            if (barrels.get(index).indexedBarrel().barrelId() == barrelId) {
                return index;
            }
        }
        return -1;
    }

    private BulkDocumentKeyDeleteSet resolveBulkDocumentKeyDeleteSet(
            final List<DocumentKey> keys,
            final ResidentManifestState state) {
        if (keys.isEmpty()) {
            return BulkDocumentKeyDeleteSet.empty();
        }
        if (!this.documentMutationResolverProfile.resolutionEnabled()) {
            throw new ManifestCommitException("Document-key resolution is disabled.");
        }
        final boolean useExactFallback = bulkResolutionRequiresExactFallback(state);
        final int limit = this.documentMutationResolverProfile.maxCandidateCount();
        final int[] lookupLocalDocIds = new int[Math.addExact(limit, 1)];
        final int[] frequencies = useExactFallback ? new int[lookupLocalDocIds.length] : null;
        final DocumentLocationVerificationState[] verificationStates =
                new DocumentLocationVerificationState[lookupLocalDocIds.length];
        final int candidateCapacity = Math.max(4, Math.multiplyExact(keys.size(), limit));
        final int[] barrelIndexes = new int[candidateCapacity];
        final int[] localDocIds = new int[barrelIndexes.length];
        int acceptedCount = 0;
        int replacedKeyCount = 0;
        for (final DocumentKey key : keys) {
            final int beforeKey = acceptedCount;
            acceptedCount = useExactFallback
                    ? collectExactFallbackBulkCandidates(
                            key,
                            state,
                            lookupLocalDocIds,
                            frequencies,
                            verificationStates,
                            barrelIndexes,
                            localDocIds,
                            acceptedCount)
                    : collectBarrelLocalBulkCandidates(
                            key,
                            state,
                            lookupLocalDocIds,
                            verificationStates,
                            barrelIndexes,
                            localDocIds,
                            acceptedCount);
            if (acceptedCount - beforeKey > 1
                    && this.documentMutationResolverProfile.identityPolicy().uniquenessPolicy()
                            == DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED) {
                throw new ManifestCommitException(
                        "Document key resolved to multiple live documents under UNIQUE_REQUIRED.");
            }
            if (acceptedCount - beforeKey > limit) {
                throw new ManifestCommitException("Document key resolver exceeded the configured candidate limit.");
            }
            if (acceptedCount > barrelIndexes.length) {
                throw new IllegalStateException("Bulk document-key resolver exceeded candidate array capacity.");
            }
            if (acceptedCount > beforeKey) {
                replacedKeyCount++;
            }
        }
        return new BulkDocumentKeyDeleteSet(barrelIndexes, localDocIds, acceptedCount, replacedKeyCount);
    }

    private boolean bulkResolutionRequiresExactFallback(final ResidentManifestState state) {
        if (this.documentMutationResolverProfile.strategyChain()
                .contains(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP)
                || this.documentMutationResolverProfile.strategyChain()
                        .contains(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX)) {
            if (!hasMissingDocumentKeyLookupIndex(state)) {
                return false;
            }
            if (this.documentMutationResolverProfile.fallbackAllowed()
                    && this.documentMutationResolverProfile.fallbackStrategy()
                            == DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY) {
                return true;
            }
            throw new ManifestCommitException(
                    "Document-key index is missing for at least one active keyed barrel.");
        }
        if (this.documentMutationResolverProfile.strategyChain()
                .contains(DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY)) {
            return true;
        }
        throw new ManifestCommitException("Configured document-key resolver strategy is not supported by resident B4.");
    }

    private int collectBarrelLocalBulkCandidates(
            final DocumentKey key,
            final ResidentManifestState state,
            final int[] lookupLocalDocIds,
            final DocumentLocationVerificationState[] verificationStates,
            final int[] barrelIndexes,
            final int[] localDocIds,
            int acceptedCount) {
        final ResidentDocumentKeyLookupIndex.PreparedKey preparedKey =
                ResidentDocumentKeyLookupIndex.PreparedKey.from(key);
        final boolean strict = this.documentMutationResolverProfile.identityPolicy().collisionPolicy()
                == DocumentKeyCollisionPolicy.STRICT_COLLISION_CHECK;
        final byte[] normalizedKeyBytes = strict ? preparedKey.normalizedKeyBytesCopy() : null;
        int written = acceptedCount;
        for (int barrelIndex = 0; barrelIndex < state.barrels().size(); barrelIndex++) {
            final ResidentPublishedBarrel barrel = state.barrels().get(barrelIndex);
            if (!barrel.indexedBarrel().identityIndex().hasKeys()) {
                continue;
            }
            if (this.documentMutationResolverProfile.strategyChain()
                    .contains(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP)
                    && candidateFiltersConfigured(this.documentMutationResolverProfile)) {
                ResidentDocumentKeyCandidateFilter candidateFilter =
                        barrel.indexedBarrel().documentKeyCandidateFilter();
                if (candidateFilter == null) {
                    candidateFilter = retainedCandidateFilter(state, barrel);
                }
                if (candidateFilter == null
                        && !barrel.indexedBarrel().documentKeyCandidateFilterRejected()) {
                    candidateFilter = materializeCandidateFilterIfAllowed(barrel, state).filter();
                }
                if (candidateFilter != null && !candidateFilter.mightContain(preparedKey)) {
                    continue;
                }
            }
            final ResidentDocumentKeyLookupIndex lookupIndex = barrel.indexedBarrel().documentKeyLookupIndex();
            if (lookupIndex == null) {
                throw new ManifestCommitException(
                        "Document-key index is missing for at least one active keyed barrel.");
            }
            final int count = lookupIndex.lookup(preparedKey, strict, lookupLocalDocIds, verificationStates);
            if (count >= lookupLocalDocIds.length) {
                throw new ManifestCommitException("Document key resolver exceeded the configured candidate limit.");
            }
            for (int index = 0; index < count; index++) {
                written = appendBulkCandidateIfLive(
                        key,
                        normalizedKeyBytes,
                        state,
                        barrelIndex,
                        lookupLocalDocIds[index],
                        verificationStates[index],
                        barrelIndexes,
                        localDocIds,
                        written);
            }
        }
        return written;
    }

    private int collectExactFallbackBulkCandidates(
            final DocumentKey key,
            final ResidentManifestState state,
            final int[] lookupLocalDocIds,
            final int[] frequencies,
            final DocumentLocationVerificationState[] verificationStates,
            final int[] barrelIndexes,
            final int[] localDocIds,
            int acceptedCount) {
        final byte[] normalizedKeyBytes = key.copyNormalizedKeyBytes();
        final FieldTermKey fieldTermKey = FieldTermKey.of(
                this.documentMutationResolverProfile.exactKeywordFallback().fieldId(),
                key.keyHash());
        int written = acceptedCount;
        for (int barrelIndex = 0; barrelIndex < state.barrels().size(); barrelIndex++) {
            final ResidentPublishedBarrel barrel = state.barrels().get(barrelIndex);
            final PostingCursor cursor = barrel.reader().lookup(fieldTermKey);
            int decoded = cursor.decodeNext(lookupLocalDocIds, frequencies);
            while (decoded > 0) {
                if (decoded >= lookupLocalDocIds.length) {
                    throw new ManifestCommitException(
                            "Document key resolver exceeded the configured candidate limit.");
                }
                for (int index = 0; index < decoded; index++) {
                    verificationStates[index] = exactFallbackVerificationState(
                            key,
                            normalizedKeyBytes,
                            barrel,
                            lookupLocalDocIds[index]);
                    written = appendBulkCandidateIfLive(
                            key,
                            normalizedKeyBytes,
                            state,
                            barrelIndex,
                            lookupLocalDocIds[index],
                            verificationStates[index],
                            barrelIndexes,
                            localDocIds,
                            written);
                }
                decoded = cursor.decodeNext(lookupLocalDocIds, frequencies);
            }
        }
        return written;
    }

    private int appendBulkCandidateIfLive(
            final DocumentKey key,
            final byte[] normalizedKeyBytes,
            final ResidentManifestState state,
            final int barrelIndex,
            final int localDocId,
            final DocumentLocationVerificationState verificationState,
            final int[] barrelIndexes,
            final int[] localDocIds,
            final int acceptedCount) {
        if (verificationState == DocumentLocationVerificationState.HASH_COLLISION_REJECTED) {
            throw new ManifestCommitException("Document key resolver rejected a hash collision.");
        }
        if (verificationState == DocumentLocationVerificationState.UNVERIFIED
                && this.documentMutationResolverProfile.identityPolicy().collisionPolicy()
                        == DocumentKeyCollisionPolicy.STRICT_COLLISION_CHECK) {
            throw new ManifestCommitException("Document key resolver returned an unverified candidate.");
        }
        final ResidentPublishedBarrel barrel = state.barrels().get(barrelIndex);
        if (localDocId < 0 || localDocId >= barrel.indexedBarrel().maxDoc()) {
            throw new ManifestCommitException("Document key resolver candidate localDocId is outside the barrel.");
        }
        final ResidentDocumentIdentityIndex.Entry identity = barrel.indexedBarrel().identityIndex().entry(localDocId);
        if (identity == null) {
            throw new ManifestCommitException("Document key resolver candidate has no authoritative document key.");
        }
        validateDocumentKeyCandidateIdentity(key, normalizedKeyBytes, identity);
        if (!barrel.liveDocs().isLive(localDocId)) {
            return acceptedCount;
        }
        if (acceptedCount >= barrelIndexes.length) {
            throw new ManifestCommitException("Document key resolver exceeded the configured candidate limit.");
        }
        barrelIndexes[acceptedCount] = barrelIndex;
        localDocIds[acceptedCount] = localDocId;
        return acceptedCount + 1;
    }

    private static long deleteDocumentKeyCandidates(
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final ValidatedDocumentKeyCandidates candidates,
            final ResidentPersistentResourceBounds bounds,
            final boolean sparseEnabled) {
        final DeleteTarget[] targets = new DeleteTarget[workingBarrels.size()];
        long deletedDocuments = 0L;
        for (int index = 0; index < candidates.count(); index++) {
            final int barrelIndex = candidates.barrelIndexes()[index];
            DeleteTarget target = targets[barrelIndex];
            if (target == null) {
                target = deleteTarget(workingBarrels.get(barrelIndex), bounds, sparseEnabled);
                targets[barrelIndex] = target;
            }
            if (target.delete(candidates.localDocIds()[index])) {
                deletedDocuments++;
            }
        }
        for (int index = 0; index < targets.length; index++) {
            final DeleteTarget target = targets[index];
            if (target != null && target.changed()) {
                workingBarrels.set(index, target.barrel().withLiveDocs(target.freeze()));
            }
        }
        return deletedDocuments;
    }

    private CandidateFilterMaterialization materializeCandidateFilterIfAllowed(
            final ResidentPublishedBarrel barrel,
            final ResidentManifestState state) {
        validateNotDynamizationEvent(ResidentPlannerEventOperation.LAZY_SIDECAR_MATERIALIZATION);
        final DocumentKeyCandidateFilterPolicy policy =
                this.documentMutationResolverProfile.candidateFilterPolicy();
        if (policy == DocumentKeyCandidateFilterPolicy.STATIC_NONE
                || this.documentMutationResolverProfile.candidateFilterType()
                        != DocumentKeyCandidateFilterType.BLOCKED_BLOOM) {
            return CandidateFilterMaterialization.none();
        }
        if (policy == DocumentKeyCandidateFilterPolicy.STATIC_EAGER) {
            return CandidateFilterMaterialization.none();
        }
        if (policy == DocumentKeyCandidateFilterPolicy.ADAPTIVE) {
            this.adaptiveFilterProbeCount++;
            if (state.barrels().size() < ADAPTIVE_FILTER_MIN_ACTIVE_BARRELS
                    || this.adaptiveFilterProbeCount < ADAPTIVE_FILTER_MIN_PROBES) {
                return CandidateFilterMaterialization.adaptiveNone();
            }
        }
        final ResidentDocumentKeyCandidateFilter filter = ResidentDocumentKeyCandidateFilter.fromIdentity(
                barrel.indexedBarrel().barrelId(),
                barrel.indexedBarrel().barrelGeneration(),
                barrel.indexedBarrel().identityIndex(),
                this.documentMutationResolverProfile.identityPolicy().keyPolicyId());
        if (this.persistentMode) {
            try {
                ResidentPersistentFacadeBridge.writeDocumentKeyCandidateFilter(
                        this.persistentStorageDirectory,
                        filter);
            } catch (final IOException exception) {
                logCandidateFilterWarning("Unable to persist lazy document-key candidate filter.", exception);
            }
        }
        retainCandidateFilter(state, barrel, filter);
        return new CandidateFilterMaterialization(
                filter,
                true,
                true,
                policy == DocumentKeyCandidateFilterPolicy.ADAPTIVE,
                DocumentKeyCandidateFilterDecision.LAZY_ON_FIRST_USE);
    }

    private void retainCandidateFilter(
            final ResidentManifestState expectedState,
            final ResidentPublishedBarrel sourceBarrel,
            final ResidentDocumentKeyCandidateFilter filter) {
        final ResidentManifestState current = this.currentState.get();
        if (current.generation().value() != expectedState.generation().value()) {
            return;
        }
        final ArrayList<ResidentPublishedBarrel> barrels = new ArrayList<>(current.barrels().size());
        boolean changed = false;
        for (final ResidentPublishedBarrel barrel : current.barrels()) {
            if (barrel.indexedBarrel().barrelId() == sourceBarrel.indexedBarrel().barrelId()
                    && barrel.indexedBarrel().barrelGeneration()
                            == sourceBarrel.indexedBarrel().barrelGeneration()) {
                barrels.add(barrel.withDocumentKeyCandidateFilter(filter));
                changed = true;
            } else {
                barrels.add(barrel);
            }
        }
        if (changed) {
            replaceCurrentState(new ResidentManifestState(
                    current.generation(),
                    current.schemaSnapshot(),
                    List.copyOf(barrels),
                    current.nextBarrelId()));
        }
    }

    private ResidentDocumentKeyCandidateFilter retainedCandidateFilter(
            final ResidentManifestState expectedState,
            final ResidentPublishedBarrel sourceBarrel) {
        final ResidentManifestState current = this.currentState.get();
        if (current.generation().value() != expectedState.generation().value()) {
            return null;
        }
        for (final ResidentPublishedBarrel barrel : current.barrels()) {
            if (barrel.indexedBarrel().barrelId() == sourceBarrel.indexedBarrel().barrelId()
                    && barrel.indexedBarrel().barrelGeneration()
                            == sourceBarrel.indexedBarrel().barrelGeneration()) {
                return barrel.indexedBarrel().documentKeyCandidateFilter();
            }
        }
        return null;
    }

    private static BulkDeleteApplication deleteBulkDocumentKeyCandidates(
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final BulkDocumentKeyDeleteSet candidates,
            final ResidentPersistentResourceBounds bounds,
            final boolean sparseEnabled) {
        final DeleteTarget[] targets = new DeleteTarget[workingBarrels.size()];
        long deletedDocuments = 0L;
        for (int index = 0; index < candidates.count(); index++) {
            final int barrelIndex = candidates.barrelIndexes()[index];
            DeleteTarget target = targets[barrelIndex];
            if (target == null) {
                target = deleteTarget(workingBarrels.get(barrelIndex), bounds, sparseEnabled);
                targets[barrelIndex] = target;
            }
            if (target.delete(candidates.localDocIds()[index])) {
                deletedDocuments++;
            }
        }
        int affectedOldBarrels = 0;
        for (int index = 0; index < targets.length; index++) {
            final DeleteTarget target = targets[index];
            if (target != null && target.changed()) {
                workingBarrels.set(index, target.barrel().withLiveDocs(target.freeze()));
                affectedOldBarrels++;
            }
        }
        return new BulkDeleteApplication(deletedDocuments, affectedOldBarrels);
    }

    private ResidentDocumentKeyTransactionPublication executePersistentDocumentKeyTransaction(
            final ResidentManifestState baseState,
            final List<DocumentInput> ghostDocuments,
            final ValidatedDocumentKeyCandidates deleteCandidates,
            final int replacedKeyCount,
            final long requestedDeleteKeyCount,
            final ResidentPlannerEventOperation eventOperation) {
        validatePrePublicationEvent(eventOperation);
        final ArrayList<ResidentPublishedBarrel> workingBarrels = new ArrayList<>(baseState.barrels());
        final BulkDeleteApplication deleteApplication = deleteValidatedDocumentKeyCandidates(
                workingBarrels,
                deleteCandidates,
                this.persistentResourceBounds);
        final ArrayList<ResidentPublishedBarrel> addedBarrels = new ArrayList<>(1);
        final long nextBarrelId = addDocumentsInConfiguredMode(
                workingBarrels,
                addedBarrels,
                baseState.nextBarrelId(),
                ghostDocuments);
        final ResidentTransactionPlannerResult plannerResult = planTransaction(
                baseState,
                workingBarrels,
                addedBarrels);
        final ResidentDocumentKeyTransactionDiagnostics preparationDiagnostics =
                new ResidentDocumentKeyTransactionDiagnostics(
                        eventOperation.eventType(),
                        eventOperation,
                        baseState.generation().value(),
                        -1L,
                        ghostDocuments.size(),
                        ghostDocuments.size(),
                        requestedDeleteKeyCount,
                        deleteCandidates.count(),
                        0L,
                        0L,
                        0L,
                        0L,
                        0L,
                        deleteApplication.deletedDocuments(),
                        requestedDeleteKeyCount - replacedKeyCount,
                        addedBarrels.size(),
                        0,
                        baseState.barrels().size(),
                        0,
                        0,
                        0,
                        0,
                        plannerResult.plannerPolicyId(),
                        plannerResult.kMergeK(),
                        plannerResult.kMergeStratumCount(),
                        plannerResult.kMergeSelectedStratumCount(),
                        plannerResult.galambos1998CompatibilityPartitionCount(),
                        plannerResult.galambos1998PlacementIterationCount(),
                        plannerResult.galambos1998DiscardedZeroLiveSourceCount(),
                        plannerResult.galambos1998LowFillSelfCompactionCount(),
                        plannerResult.selectedMergeThresholdBasisPoints(),
                        plannerResult.selectedMergeSourceCount(),
                        plannerResult.selectedActiveSourceCount(),
                        plannerResult.selectedActiveWithPendingDeleteSourceCount(),
                        plannerResult.selectedGhostSourceCount(),
                        plannerResult.plan().mergeGroups().size(),
                        0,
                        plannerResult.skippedReason(),
                        false);
        final TransactionMergeExecution mergeExecution;
        try {
            validateTransactionMergePlan(plannerResult.plan(), plannerResult.plannerPolicyId());
            mergeExecution = buildTransactionMergeExecution(
                    baseState,
                    workingBarrels,
                    addedBarrels,
                    nextBarrelId,
                    plannerResult);
        } catch (final ManifestCommitException exception) {
            if (staleBaseFailure(exception)) {
                this.lastDocumentKeyTransactionDiagnostics.set(preparationDiagnostics.withStaleBaseFailure());
            }
            throw exception;
        }
        final MutationPlan mutationPlan = new MutationPlan(
                mergeExecution.targetBarrels(),
                mergeExecution.nextBarrelId(),
                ghostDocuments.size(),
                deleteApplication.deletedDocuments(),
                mergeExecution.affectedBarrelCount());
        final ResidentDocumentKeyTransactionDiagnostics diagnostics = new ResidentDocumentKeyTransactionDiagnostics(
                eventOperation.eventType(),
                eventOperation,
                baseState.generation().value(),
                -1L,
                ghostDocuments.size(),
                ghostDocuments.size(),
                requestedDeleteKeyCount,
                deleteCandidates.count(),
                0L,
                0L,
                0L,
                0L,
                0L,
                deleteApplication.deletedDocuments(),
                requestedDeleteKeyCount - replacedKeyCount,
                addedBarrels.size(),
                mergeExecution.adoptedGhostCount(),
                mergeExecution.retainedActiveBarrelCount(),
                mergeExecution.liveDocsOnlyBarrelCount(),
                mergeExecution.affectedBarrelCount(),
                mergeExecution.emittedBarrelCount(),
                0,
                plannerResult.plannerPolicyId(),
                plannerResult.kMergeK(),
                plannerResult.kMergeStratumCount(),
                plannerResult.kMergeSelectedStratumCount(),
                plannerResult.galambos1998CompatibilityPartitionCount(),
                plannerResult.galambos1998PlacementIterationCount(),
                plannerResult.galambos1998DiscardedZeroLiveSourceCount(),
                plannerResult.galambos1998LowFillSelfCompactionCount(),
                plannerResult.selectedMergeThresholdBasisPoints(),
                plannerResult.selectedMergeSourceCount(),
                plannerResult.selectedActiveSourceCount(),
                plannerResult.selectedActiveWithPendingDeleteSourceCount(),
                plannerResult.selectedGhostSourceCount(),
                plannerResult.plan().mergeGroups().size(),
                mergeExecution.consumedActiveBarrelCount(),
                plannerResult.skippedReason(),
                false);
        try {
            publishPersistentTransactionMerge(baseState, mergeExecution);
        } catch (final ManifestCommitException exception) {
            if (staleBaseFailure(exception)) {
                this.lastDocumentKeyTransactionDiagnostics.set(diagnostics.withStaleBaseFailure());
            }
            throw exception;
        }
        final ResidentDocumentKeyTransactionDiagnostics committedDiagnostics =
                diagnostics.withCommittedGeneration(this.currentState.get().generation().value());
        this.lastDocumentKeyTransactionDiagnostics.set(committedDiagnostics);
        return new ResidentDocumentKeyTransactionPublication(
                mutationPlan,
                mergeExecution.liveDocsOnlyBarrelCount(),
                mergeExecution.adoptedGhostCount(),
                mergeExecution.emittedBarrelCount(),
                Math.addExact(
                        mergeExecution.consumedActiveBarrelCount(),
                        plannerResult.plan().discardedZeroLiveActiveViews().size()));
    }

    private ResidentDocumentKeyTransactionPublication executePersistentQueryTransaction(
            final ResidentManifestState baseState,
            final List<Query> deleteQueries,
            final List<DocumentInput> ghostDocuments,
            final ResidentPlannerEventOperation eventOperation) {
        validatePrePublicationEvent(eventOperation);
        final int unsupportedQueryCount = unsupportedDeleteQueryCount(deleteQueries);
        if (unsupportedQueryCount > 0) {
            this.lastDocumentKeyTransactionDiagnostics.set(queryTransactionDiagnostics(
                    baseState,
                    ghostDocuments.size(),
                    0,
                    0,
                    0,
                    deleteQueries.size(),
                    new QueryDeleteApplication(0L, 0L, 0L, 0, 0L),
                    unsupportedQueryCount,
                    ResidentSingleMergeGroupTransactionPlanner.plan(
                            baseState.generation().value(),
                            List.of(),
                            List.of(),
                            ResidentTransactionMergePolicy.defaults()),
                    TransactionMergeExecution.noChange(baseState.barrels(), baseState.nextBarrelId()),
                    eventOperation));
            throw new UnsupportedQueryException("Resident delete supports only ExactTermQuery roots.");
        }
        final ArrayList<ResidentPublishedBarrel> workingBarrels = new ArrayList<>(baseState.barrels());
        final QueryDeleteApplication deleteApplication = deleteQueriesFromBaseSnapshot(
                baseState.barrels(),
                workingBarrels,
                deleteQueries,
                this.batchSize,
                this.persistentResourceBounds);
        final ArrayList<ResidentPublishedBarrel> addedBarrels = new ArrayList<>(1);
        final long nextBarrelId = addDocumentsInConfiguredMode(
                workingBarrels,
                addedBarrels,
                baseState.nextBarrelId(),
                ghostDocuments);
        final ResidentTransactionPlannerResult plannerResult = planTransaction(
                baseState,
                workingBarrels,
                addedBarrels);
        validateTransactionMergePlan(plannerResult.plan(), plannerResult.plannerPolicyId());
        final TransactionMergeExecution mergeExecution = buildTransactionMergeExecution(
                baseState,
                workingBarrels,
                addedBarrels,
                nextBarrelId,
                plannerResult);
        final MutationPlan mutationPlan = new MutationPlan(
                mergeExecution.targetBarrels(),
                mergeExecution.nextBarrelId(),
                ghostDocuments.size(),
                deleteApplication.deletedDocuments(),
                mergeExecution.affectedBarrelCount());
        final ResidentDocumentKeyTransactionDiagnostics diagnostics = queryTransactionDiagnostics(
                baseState,
                ghostDocuments.size(),
                ghostDocuments.size(),
                addedBarrels.size(),
                mergeExecution.adoptedGhostCount(),
                deleteQueries.size(),
                deleteApplication,
                0,
                plannerResult,
                mergeExecution,
                eventOperation);
        if (!mutationPlan.changed()) {
            this.lastDocumentKeyTransactionDiagnostics.set(
                    diagnostics.withCommittedGeneration(baseState.generation().value()));
            return new ResidentDocumentKeyTransactionPublication(mutationPlan, 0, 0, 0, 0);
        }
        try {
            if (mergeExecution.replacementPublicationRequired()) {
                publishPersistentTransactionMerge(baseState, mergeExecution);
            } else if (addedBarrels.isEmpty()) {
                publishPersistentLiveDocsOnly(baseState, mutationPlan.barrels());
            } else {
                publishPersistentOrderedMutation(baseState, mutationPlan);
            }
        } catch (final ManifestCommitException exception) {
            if (staleBaseFailure(exception)) {
                this.lastDocumentKeyTransactionDiagnostics.set(diagnostics.withStaleBaseFailure());
            }
            throw exception;
        }
        final ResidentDocumentKeyTransactionDiagnostics committedDiagnostics =
                diagnostics.withCommittedGeneration(this.currentState.get().generation().value());
        this.lastDocumentKeyTransactionDiagnostics.set(committedDiagnostics);
        return new ResidentDocumentKeyTransactionPublication(
                mutationPlan,
                mergeExecution.liveDocsOnlyBarrelCount(),
                mergeExecution.adoptedGhostCount(),
                mergeExecution.emittedBarrelCount(),
                Math.addExact(
                        mergeExecution.consumedActiveBarrelCount(),
                        plannerResult.plan().discardedZeroLiveActiveViews().size()));
    }

    private static QueryDeleteApplication deleteQueriesFromBaseSnapshot(
            final List<ResidentPublishedBarrel> baseBarrels,
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final List<Query> deleteQueries,
            final int batchSize,
            final ResidentPersistentResourceBounds bounds) {
        final ResidentDeleteEnumerator deleteEnumerator = new ResidentDeleteEnumerator(batchSize);
        final DeleteTarget[] targets = new DeleteTarget[workingBarrels.size()];
        final LiveQueryDeleteSink sink = new LiveQueryDeleteSink();
        long deletedDocuments = 0L;
        long enumeratedQueryCandidates = 0L;
        long duplicateQueryCandidates = 0L;
        for (final Query query : deleteQueries) {
            ResidentDeleteEnumerator.validateSupported(query);
            for (int barrelIndex = 0; barrelIndex < baseBarrels.size(); barrelIndex++) {
                DeleteTarget target = targets[barrelIndex];
                if (target == null) {
                    target = deleteTarget(workingBarrels.get(barrelIndex), bounds, true);
                    targets[barrelIndex] = target;
                }
                sink.reset(baseBarrels.get(barrelIndex), target);
                deletedDocuments += deleteEnumerator.delete(query, baseBarrels.get(barrelIndex), sink);
                enumeratedQueryCandidates += sink.liveCandidateCount();
                duplicateQueryCandidates += sink.duplicateCandidateCount();
            }
        }
        int affectedOldBarrels = 0;
        for (int index = 0; index < targets.length; index++) {
            final DeleteTarget target = targets[index];
            if (target != null && target.changed()) {
                workingBarrels.set(index, target.barrel().withLiveDocs(target.freeze()));
                affectedOldBarrels++;
            }
        }
        return new QueryDeleteApplication(
                deletedDocuments,
                enumeratedQueryCandidates,
                duplicateQueryCandidates,
                affectedOldBarrels,
                deleteQueries.size());
    }

    private static int unsupportedDeleteQueryCount(final List<Query> deleteQueries) {
        int unsupportedQueryCount = 0;
        for (final Query query : deleteQueries) {
            if (!ResidentDeleteEnumerator.supports(query)) {
                unsupportedQueryCount++;
            }
        }
        return unsupportedQueryCount;
    }

    private static ResidentDocumentKeyTransactionDiagnostics queryTransactionDiagnostics(
            final ResidentManifestState baseState,
            final long requestedGhostDocumentCount,
            final long acceptedGhostDocumentCount,
            final int ghostCandidateBarrelCount,
            final int adoptedGhostBarrelCount,
            final int requestedDeleteQueryCount,
            final QueryDeleteApplication deleteApplication,
            final int unsupportedQueryCount,
            final ResidentTransactionPlannerResult plannerResult,
            final TransactionMergeExecution mergeExecution,
            final ResidentPlannerEventOperation eventOperation) {
        Objects.requireNonNull(plannerResult, "plannerResult");
        Objects.requireNonNull(mergeExecution, "mergeExecution");
        validatePrePublicationEvent(eventOperation);
        return new ResidentDocumentKeyTransactionDiagnostics(
                eventOperation.eventType(),
                eventOperation,
                baseState.generation().value(),
                -1L,
                requestedGhostDocumentCount,
                acceptedGhostDocumentCount,
                0L,
                0L,
                requestedDeleteQueryCount,
                deleteApplication.deleteQueryCount(),
                deleteApplication.enumeratedQueryCandidates(),
                deleteApplication.deletedDocuments(),
                deleteApplication.duplicateQueryCandidates(),
                deleteApplication.deletedDocuments(),
                0L,
                ghostCandidateBarrelCount,
                adoptedGhostBarrelCount,
                mergeExecution.retainedActiveBarrelCount(),
                mergeExecution.liveDocsOnlyBarrelCount(),
                mergeExecution.affectedBarrelCount(),
                mergeExecution.emittedBarrelCount(),
                unsupportedQueryCount,
                plannerResult.plannerPolicyId(),
                plannerResult.kMergeK(),
                plannerResult.kMergeStratumCount(),
                plannerResult.kMergeSelectedStratumCount(),
                plannerResult.galambos1998CompatibilityPartitionCount(),
                plannerResult.galambos1998PlacementIterationCount(),
                plannerResult.galambos1998DiscardedZeroLiveSourceCount(),
                plannerResult.galambos1998LowFillSelfCompactionCount(),
                plannerResult.selectedMergeThresholdBasisPoints(),
                plannerResult.selectedMergeSourceCount(),
                plannerResult.selectedActiveSourceCount(),
                plannerResult.selectedActiveWithPendingDeleteSourceCount(),
                plannerResult.selectedGhostSourceCount(),
                plannerResult.plan().mergeGroups().size(),
                mergeExecution.consumedActiveBarrelCount(),
                plannerResult.skippedReason(),
                false);
    }

    private static BulkDeleteApplication deleteValidatedDocumentKeyCandidates(
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final ValidatedDocumentKeyCandidates candidates,
            final ResidentPersistentResourceBounds bounds) {
        final BulkDocumentKeyDeleteSet deleteSet = new BulkDocumentKeyDeleteSet(
                candidates.barrelIndexes(),
                candidates.localDocIds(),
                candidates.count(),
                candidates.count());
        return deleteBulkDocumentKeyCandidates(workingBarrels, deleteSet, bounds, true);
    }

    private ResidentTransactionPlannerResult planTransaction(
            final ResidentManifestState baseState,
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final ArrayList<ResidentPublishedBarrel> addedBarrels) {
        final HashMap<Long, Integer> compatibilityClasses = transactionCompatibilityClasses(baseState, addedBarrels);
        final List<ResidentTransactionSourceView> activeViews =
                activeTransactionViews(baseState, workingBarrels, compatibilityClasses);
        final List<ResidentGhostBarrelView> ghostViews = ghostTransactionViews(addedBarrels, compatibilityClasses);
        final ResidentTransactionPlannerResult result = this.transactionPlanner.plan(
                baseState.generation().value(),
                activeViews,
                ghostViews,
                ResidentTransactionMergePolicy.defaults());
        validateTransactionPlannerResult(baseState.generation().value(), activeViews, ghostViews, result);
        return result;
    }

    private static void validatePrePublicationEvent(final ResidentPlannerEventOperation eventOperation) {
        Objects.requireNonNull(eventOperation, "eventOperation");
        if (eventOperation.eventType() != ResidentPlannerEventType.PRE_PUBLICATION_MUTATION_EVENT
                && eventOperation.eventType() != ResidentPlannerEventType.TEST_ONLY_OR_INTERNAL_SEAM) {
            throw new IllegalArgumentException("Operation is not a pre-publication transaction planner event.");
        }
    }

    private static void validateLifecycleEvent(final ResidentPlannerEventOperation eventOperation) {
        Objects.requireNonNull(eventOperation, "eventOperation");
        if (eventOperation.eventType() != ResidentPlannerEventType.POST_PUBLICATION_REACTIVE_EVENT
                && eventOperation.eventType() != ResidentPlannerEventType.SNAPSHOT_SAFE_ORDINARY_REORGANIZATION_EVENT) {
            throw new IllegalArgumentException("Operation is not a lifecycle dynamization planner event.");
        }
    }

    private static void validateOrdinaryReorganizationEvent(final ResidentPlannerEventOperation eventOperation) {
        Objects.requireNonNull(eventOperation, "eventOperation");
        if (eventOperation.eventType() != ResidentPlannerEventType.SNAPSHOT_SAFE_ORDINARY_REORGANIZATION_EVENT) {
            throw new IllegalArgumentException("Operation is not an ordinary reorganization event.");
        }
    }

    private static void validateNotDynamizationEvent(final ResidentPlannerEventOperation eventOperation) {
        Objects.requireNonNull(eventOperation, "eventOperation");
        ResidentPlannerEventContract.validateNotDynamizationEvent(eventOperation);
    }

    private static List<ResidentTransactionSourceView> activeTransactionViews(
            final ResidentManifestState baseState,
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final HashMap<Long, Integer> compatibilityClasses) {
        final List<ResidentPublishedBarrel> baseBarrels = baseState.barrels();
        final ArrayList<ResidentTransactionSourceView> sourceViews = new ArrayList<>(baseBarrels.size());
        for (int index = 0; index < baseBarrels.size(); index++) {
            final ResidentPublishedBarrel baseBarrel = baseBarrels.get(index);
            final ResidentPublishedBarrel targetBarrel = workingBarrels.get(index);
            final int baseLiveCount = baseBarrel.liveDocs().liveCount();
            final int pendingDeletedLiveCount = Math.subtractExact(
                    baseLiveCount,
                    targetBarrel.liveDocs().liveCount());
            if (pendingDeletedLiveCount == 0) {
                sourceViews.add(ResidentActiveBarrelView.create(
                        baseBarrel.indexedBarrel().barrelId(),
                        baseBarrel.indexedBarrel().barrelGeneration(),
                        baseBarrel.indexedBarrel().maxDoc(),
                        baseLiveCount,
                        requiredCompatibilityClass(compatibilityClasses, baseBarrel)));
            } else {
                sourceViews.add(ResidentActiveBarrelWithPendingDeletesView.create(
                        baseBarrel.indexedBarrel().barrelId(),
                        baseBarrel.indexedBarrel().barrelGeneration(),
                        baseBarrel.indexedBarrel().maxDoc(),
                        new ResidentPendingDeleteOverlay(baseLiveCount, pendingDeletedLiveCount),
                        requiredCompatibilityClass(compatibilityClasses, baseBarrel)));
            }
        }
        return List.copyOf(sourceViews);
    }

    private static List<ResidentGhostBarrelView> ghostTransactionViews(
            final ArrayList<ResidentPublishedBarrel> addedBarrels,
            final HashMap<Long, Integer> compatibilityClasses) {
        final ArrayList<ResidentGhostBarrelView> ghostViews = new ArrayList<>(addedBarrels.size());
        for (int index = 0; index < addedBarrels.size(); index++) {
            final ResidentPublishedBarrel ghostBarrel = addedBarrels.get(index);
            if (ghostBarrel.liveDocs().liveCount() != ghostBarrel.indexedBarrel().maxDoc()) {
                throw new ManifestCommitException("Ghost candidate barrel must be all-live before adoption or merge.");
            }
            ghostViews.add(ResidentGhostBarrelView.create(
                    index,
                    ghostBarrel.indexedBarrel().maxDoc(),
                    ResidentTransactionGhostValidationStatus.COMPATIBLE,
                    requiredCompatibilityClass(compatibilityClasses, ghostBarrel)));
        }
        return List.copyOf(ghostViews);
    }

    private static HashMap<Long, Integer> transactionCompatibilityClasses(
            final ResidentManifestState baseState,
            final ArrayList<ResidentPublishedBarrel> addedBarrels) {
        final ArrayList<ResidentPublishedBarrel> compatibilityBarrels =
                new ArrayList<>(Math.addExact(baseState.barrels().size(), addedBarrels.size()));
        compatibilityBarrels.addAll(baseState.barrels());
        compatibilityBarrels.addAll(addedBarrels);
        compatibilityBarrels.sort(Comparator.comparingLong(barrel -> barrel.indexedBarrel().barrelId()));
        final ResidentManifestState compatibilityState = new ResidentManifestState(
                baseState.generation(),
                baseState.schemaSnapshot(),
                compatibilityBarrels,
                baseState.nextBarrelId());
        final ResidentDynamizationSnapshot compatibilitySnapshot = ResidentDynamizationSnapshot.from(
                compatibilityState,
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                ResidentDynamizationPolicyConfig.defaults());
        final HashMap<Long, Integer> compatibilityClasses = new HashMap<>(compatibilitySnapshot.activeBarrelCount() * 2);
        for (final ResidentBarrelDynamizationStatistics row : compatibilitySnapshot.barrels()) {
            compatibilityClasses.put(row.staticStatistics().barrelId(), row.compatibilityGroupId());
        }
        return compatibilityClasses;
    }

    private static int requiredCompatibilityClass(
            final HashMap<Long, Integer> compatibilityClasses,
            final ResidentPublishedBarrel barrel) {
        final Integer compatibilityClass = compatibilityClasses.get(barrel.indexedBarrel().barrelId());
        if (compatibilityClass == null) {
            throw new ManifestCommitException("E3 transaction source compatibility class is unavailable.");
        }
        return compatibilityClass.intValue();
    }

    private static void validateTransactionMergePlan(
            final ResidentTransactionPlan transactionPlan,
            final String plannerPolicyId) {
        for (final ResidentTransactionMergeGroup mergeGroup : transactionPlan.mergeGroups()) {
            if (!mergeGroup.targetTerminal() || mergeGroup.terminalTargetCount() != 1) {
                throw new ManifestCommitException("E3 transaction merge group must have one terminal target.");
            }
            if (requiresCompatibleMergeGroups(plannerPolicyId)) {
                validateTransactionMergeGroupCompatibility(mergeGroup);
            }
        }
    }

    private static boolean requiresCompatibleMergeGroups(final String plannerPolicyId) {
        return ResidentGalambos1998TransactionPlanner.POLICY_ID.equals(plannerPolicyId)
                || ResidentKMergeTransactionPlanner.POLICY_ID.equals(plannerPolicyId);
    }

    private static void validateTransactionMergeGroupCompatibility(
            final ResidentTransactionMergeGroup mergeGroup) {
        int compatibilityClass = -1;
        for (final ResidentTransactionSourceView sourceView : mergeGroup.sourceViews()) {
            if (compatibilityClass < 0) {
                compatibilityClass = sourceView.compatibilityClass();
            } else if (compatibilityClass != sourceView.compatibilityClass()) {
                throw new ManifestCommitException(
                        "E3 transaction merge group cannot mix source compatibility classes.");
            }
        }
    }

    private static void validateTransactionPlannerResult(
            final long baseManifestGeneration,
            final List<ResidentTransactionSourceView> activeViews,
            final List<ResidentGhostBarrelView> ghostViews,
            final ResidentTransactionPlannerResult result) {
        Objects.requireNonNull(result, "result");
        final ResidentTransactionPlan plan = result.plan();
        if (plan.baseManifestGeneration() != baseManifestGeneration) {
            throw new ManifestCommitException("E3 transaction plan base generation is stale.");
        }
        validateTransactionMergePlan(plan, result.plannerPolicyId());
        for (final ResidentGhostBarrelView discardedGhostView : plan.discardedGhostViews()) {
            if (discardedGhostView.statistics().effectiveLiveDocumentCount() != 0) {
                throw new ManifestCommitException("E3 transaction execution can discard only zero-live ghosts.");
            }
        }
        final HashMap<ResidentTransactionSourceId, ResidentTransactionSourceView> expected = new HashMap<>(
                Math.addExact(activeViews.size(), ghostViews.size()));
        for (final ResidentTransactionSourceView activeView : activeViews) {
            expected.put(activeView.sourceId(), activeView);
        }
        for (final ResidentGhostBarrelView ghostView : ghostViews) {
            expected.put(ghostView.sourceId(), ghostView);
        }
        final HashSet<ResidentTransactionSourceId> seen = new HashSet<>(expected.size());
        addAndValidatePlanSourceIds(seen, expected, plan);
        if (!expected.keySet().equals(seen)) {
            throw new ManifestCommitException("E3 transaction plan must classify every source view exactly once.");
        }
        final SelectedTransactionSourceCounts counts = selectedTransactionSourceCounts(plan.mergeGroups());
        if (result.selectedMergeSourceCount() != counts.total()
                || result.selectedActiveSourceCount() != counts.active()
                || result.selectedActiveWithPendingDeleteSourceCount() != counts.activeWithPendingDeletes()
                || result.selectedGhostSourceCount() != counts.ghost()) {
            throw new ManifestCommitException("E3 transaction planner diagnostics do not match selected sources.");
        }
    }

    private static void addAndValidatePlanSourceIds(
            final HashSet<ResidentTransactionSourceId> seen,
            final HashMap<ResidentTransactionSourceId, ResidentTransactionSourceView> expected,
            final ResidentTransactionPlan plan) {
        for (final ResidentTransactionMergeGroup mergeGroup : plan.mergeGroups()) {
            for (final ResidentTransactionSourceView sourceView : mergeGroup.sourceViews()) {
                validatePlanSourceView(seen, expected, sourceView);
            }
        }
        for (final ResidentActiveBarrelView sourceView : plan.retainedUnchangedActiveViews()) {
            validatePlanSourceView(seen, expected, sourceView);
        }
        for (final ResidentActiveBarrelWithPendingDeletesView sourceView : plan.retainedLiveDocsOnlyActiveViews()) {
            validatePlanSourceView(seen, expected, sourceView);
        }
        for (final ResidentTransactionSourceView sourceView : plan.discardedZeroLiveActiveViews()) {
            validatePlanSourceView(seen, expected, sourceView);
        }
        for (final ResidentGhostBarrelView sourceView : plan.adoptedGhostViews()) {
            validatePlanSourceView(seen, expected, sourceView);
        }
        for (final ResidentGhostBarrelView sourceView : plan.discardedGhostViews()) {
            validatePlanSourceView(seen, expected, sourceView);
        }
    }

    private static void validatePlanSourceView(
            final HashSet<ResidentTransactionSourceId> seen,
            final HashMap<ResidentTransactionSourceId, ResidentTransactionSourceView> expected,
            final ResidentTransactionSourceView sourceView) {
        final ResidentTransactionSourceView expectedView = expected.get(sourceView.sourceId());
        if (expectedView == null || !expectedView.equals(sourceView)) {
            throw new ManifestCommitException("E3 transaction plan references an unknown or stale source view.");
        }
        seen.add(sourceView.sourceId());
    }

    private static SelectedTransactionSourceCounts selectedTransactionSourceCounts(
            final List<ResidentTransactionMergeGroup> mergeGroups) {
        int total = 0;
        int active = 0;
        int pending = 0;
        int ghost = 0;
        for (final ResidentTransactionMergeGroup mergeGroup : mergeGroups) {
            for (final ResidentTransactionSourceView sourceView : mergeGroup.sourceViews()) {
                total++;
                if (sourceView instanceof ResidentGhostBarrelView) {
                    ghost++;
                } else if (sourceView instanceof ResidentActiveBarrelWithPendingDeletesView) {
                    pending++;
                } else if (sourceView instanceof ResidentActiveBarrelView) {
                    active++;
                }
            }
        }
        return new SelectedTransactionSourceCounts(total, active, pending, ghost);
    }

    private void recordEntryPointStaleDiagnosticsIfNeeded(
            final ResidentManifestState baseState,
            final long requestedAddDocumentCount,
            final long requestedDeleteKeyCount,
            final ResidentPlannerEventOperation eventOperation,
            final ManifestCommitException exception) {
        if (baseState == null || !staleBaseFailure(exception)) {
            return;
        }
        validatePrePublicationEvent(eventOperation);
        final ResidentDocumentKeyTransactionDiagnostics existing =
                this.lastDocumentKeyTransactionDiagnostics.get();
        if (existing != null
                && existing.staleBaseFailure()
                && existing.baseGeneration() == baseState.generation().value()) {
            return;
        }
        this.lastDocumentKeyTransactionDiagnostics.set(new ResidentDocumentKeyTransactionDiagnostics(
                eventOperation.eventType(),
                eventOperation,
                baseState.generation().value(),
                -1L,
                requestedAddDocumentCount,
                0L,
                requestedDeleteKeyCount,
                0L,
                0L,
                0L,
                0L,
                0L,
                0L,
                0L,
                0L,
                0,
                0,
                baseState.barrels().size(),
                0,
                0,
                0,
                0,
                "resident-stale-base-diagnostic-v1",
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                ResidentTransactionMergePolicy.defaults().liveDocumentRatioThresholdBasisPoints(),
                0,
                0,
                0,
                0,
                0,
                0,
                ResidentTransactionMergeSkippedReason.NO_ACTIVE_SOURCE_BELOW_THRESHOLD,
                true));
    }

    private static boolean staleBaseFailure(final ManifestCommitException exception) {
        Throwable cursor = exception;
        while (cursor != null) {
            final String message = cursor.getMessage();
            if ("Persistent manifest base generation is stale.".equals(message)
                    || "Persistent replacement base generation is stale.".equals(message)
                    || "Persistent E3e transaction merge publication heap state is stale.".equals(message)
                    || "Persistent replacement publication heap state is stale.".equals(message)
                    || "Persistent ordered mutation publication heap state is stale.".equals(message)
                    || "Persistent delete publication heap state is stale.".equals(message)
                    || "Document key resolver candidate is stale.".equals(message)
                    || "Document key resolver returned a stale candidate.".equals(message)) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private boolean ensureLazyDocumentKeyIndexesIfNeeded() {
        validateNotDynamizationEvent(ResidentPlannerEventOperation.LAZY_SIDECAR_MATERIALIZATION);
        if (!this.persistentMode
                || this.documentKeyIndexBuildPolicy != ResidentDocumentKeyIndexBuildPolicy.LAZY_ON_FIRST_USE) {
            return false;
        }
        final ResidentManifestState state = this.currentState.get();
        if (!hasMissingDocumentKeyLookupIndex(state)) {
            return false;
        }
        final ResidentPersistentFacadeState basePersistentState =
                Objects.requireNonNull(this.persistentFacadeState.get(), "persistentFacadeState");
        if (state.generation().value() != basePersistentState.manifestGeneration()) {
            throw new ManifestCommitException("Lazy document-key index publication heap state is stale.");
        }
        try {
            final ResidentPersistentFacadeState publishedState = ResidentPersistentFacadeBridge.publishDocumentKeyIndexes(
                    this.persistentStorageDirectory,
                    basePersistentState.manifestGeneration(),
                    this.persistentResourceBounds,
                    this.persistentCompatibilityMetadata,
                    this.persistentFaultInjector);
            final ResidentManifestState manifestState = prepareCandidateFiltersAfterPublication(
                    toManifestState(this.schemaSnapshot, publishedState, this.persistentStorageDirectory,
                            this.persistentResourceBounds));
            this.persistentFacadeState.set(publishedState);
            replaceCurrentState(manifestState);
            return true;
        } catch (final IOException exception) {
            failClosedIfCurrentMayHaveAdvanced(exception);
            throw new ManifestCommitException("Lazy document-key index publication failed.", exception);
        }
    }

    private static boolean hasMissingDocumentKeyLookupIndex(final ResidentManifestState state) {
        for (final ResidentPublishedBarrel barrel : state.barrels()) {
            if (barrel.indexedBarrel().identityIndex().hasKeys()
                    && barrel.indexedBarrel().documentKeyLookupIndex() == null) {
                return true;
            }
        }
        return false;
    }

    private DocumentMutationResolution resolveBarrelLocalDocumentKey(
            final DocumentKey key,
            final ResidentManifestState state) {
        final int limit = this.documentMutationResolverProfile.maxCandidateCount();
        final ArrayList<DocumentLocationCandidate> candidates = new ArrayList<>(Math.min(limit, 16));
        final int[] localDocIds = new int[Math.addExact(limit, 1)];
        final DocumentLocationVerificationState[] states = new DocumentLocationVerificationState[localDocIds.length];
        final ResidentDocumentKeyLookupIndex.PreparedKey preparedKey =
                ResidentDocumentKeyLookupIndex.PreparedKey.from(key);
        final boolean strict = this.documentMutationResolverProfile.identityPolicy().collisionPolicy()
                == DocumentKeyCollisionPolicy.STRICT_COLLISION_CHECK;
        boolean tooMany = false;
        int skippedUnkeyedBarrels = 0;
        int missingKeyedLookupIndexes = 0;
        for (final ResidentPublishedBarrel barrel : state.barrels()) {
            if (!barrel.indexedBarrel().identityIndex().hasKeys()) {
                skippedUnkeyedBarrels++;
                continue;
            }
            final ResidentDocumentKeyLookupIndex lookupIndex = barrel.indexedBarrel().documentKeyLookupIndex();
            if (lookupIndex == null) {
                missingKeyedLookupIndexes++;
                return resolution(
                        DocumentMutationResolutionStatus.UNSUPPORTED_STRATEGY,
                        List.of(),
                        DocumentMutationResolverStrategy.NONE,
                        DocumentMutationFallbackReason.FALLBACK_DISABLED,
                        "document-key index is missing for at least one active keyed barrel",
                        state.barrels().size(),
                        skippedUnkeyedBarrels,
                        missingKeyedLookupIndexes);
            }
            final int count = lookupIndex.lookup(
                    preparedKey,
                    strict,
                    localDocIds,
                    states);
            if (count > limit || candidates.size() + count > limit) {
                tooMany = true;
                break;
            }
            addDocumentKeyCandidates(key, state, candidates, localDocIds, states, count, barrel);
        }
        if (tooMany) {
            return resolution(
                    DocumentMutationResolutionStatus.TOO_MANY_CANDIDATES,
                    candidates,
                    DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX,
                    DocumentMutationFallbackReason.TOO_MANY_CANDIDATES,
                    "candidate count exceeded resolver profile limit",
                    state.barrels().size(),
                    skippedUnkeyedBarrels,
                    missingKeyedLookupIndexes);
        }
        return resolution(
                statusForCandidates(candidates),
                candidates,
                DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX,
                DocumentMutationFallbackReason.NONE,
                "none",
                state.barrels().size(),
                skippedUnkeyedBarrels,
                missingKeyedLookupIndexes);
    }

    private DocumentMutationResolution resolveFilteredBarrelLocalDocumentKey(
            final DocumentKey key,
            final ResidentManifestState state) {
        final int limit = this.documentMutationResolverProfile.maxCandidateCount();
        final ArrayList<DocumentLocationCandidate> candidates = new ArrayList<>(Math.min(limit, 16));
        final int[] localDocIds = new int[Math.addExact(limit, 1)];
        final DocumentLocationVerificationState[] states = new DocumentLocationVerificationState[localDocIds.length];
        final ResidentDocumentKeyLookupIndex.PreparedKey preparedKey =
                ResidentDocumentKeyLookupIndex.PreparedKey.from(key);
        final boolean strict = this.documentMutationResolverProfile.identityPolicy().collisionPolicy()
                == DocumentKeyCollisionPolicy.STRICT_COLLISION_CHECK;
        boolean tooMany = false;
        int skippedUnkeyedBarrels = 0;
        int missingKeyedLookupIndexes = 0;
        int filterAvailableBarrels = 0;
        int filterMissingBarrels = 0;
        int filterCorruptBarrels = 0;
        int filterAbsentSkips = 0;
        int filterMaybeCount = 0;
        int localLookupCount = 0;
        int falsePositives = 0;
        int filterBuildCount = 0;
        int lazyFilterBuildCount = 0;
        int adaptiveBuildDecisionCount = 0;
        DocumentKeyCandidateFilterDecision decision = DocumentKeyCandidateFilterDecision.NONE;
        for (final ResidentPublishedBarrel barrel : state.barrels()) {
            if (!barrel.indexedBarrel().identityIndex().hasKeys()) {
                skippedUnkeyedBarrels++;
                continue;
            }
            ResidentDocumentKeyCandidateFilter filter = barrel.indexedBarrel().documentKeyCandidateFilter();
            if (filter == null) {
                filter = retainedCandidateFilter(state, barrel);
            }
            if (candidateFiltersConfigured(this.documentMutationResolverProfile)
                    && filter == null
                    && barrel.indexedBarrel().documentKeyCandidateFilterRejected()) {
                filterCorruptBarrels++;
            } else if (candidateFiltersConfigured(this.documentMutationResolverProfile) && filter == null) {
                final CandidateFilterMaterialization materialization = materializeCandidateFilterIfAllowed(barrel, state);
                filter = materialization.filter();
                filterBuildCount += materialization.built() ? 1 : 0;
                lazyFilterBuildCount += materialization.lazyBuilt() ? 1 : 0;
                adaptiveBuildDecisionCount += materialization.adaptiveDecision() ? 1 : 0;
                if (materialization.decision() != DocumentKeyCandidateFilterDecision.NONE) {
                    decision = materialization.decision();
                }
            } else if (candidateFiltersConfigured(this.documentMutationResolverProfile)
                    && this.documentMutationResolverProfile.candidateFilterPolicy()
                            == DocumentKeyCandidateFilterPolicy.STATIC_EAGER) {
                decision = DocumentKeyCandidateFilterDecision.EAGER_ON_BARREL_PUBLICATION;
            }
            if (filter != null) {
                filterAvailableBarrels++;
                if (!filter.mightContain(preparedKey)) {
                    filterAbsentSkips++;
                    continue;
                }
                filterMaybeCount++;
            } else if (candidateFiltersConfigured(this.documentMutationResolverProfile)
                    && !barrel.indexedBarrel().documentKeyCandidateFilterRejected()) {
                filterMissingBarrels++;
            }
            final ResidentDocumentKeyLookupIndex lookupIndex = barrel.indexedBarrel().documentKeyLookupIndex();
            if (lookupIndex == null) {
                missingKeyedLookupIndexes++;
                return resolution(
                        DocumentMutationResolutionStatus.UNSUPPORTED_STRATEGY,
                        List.of(),
                        DocumentMutationResolverStrategy.NONE,
                        DocumentMutationFallbackReason.FALLBACK_DISABLED,
                        "document-key index is missing for at least one active keyed barrel",
                        state.barrels().size(),
                        skippedUnkeyedBarrels,
                        missingKeyedLookupIndexes);
            }
            localLookupCount++;
            final int count = lookupIndex.lookup(preparedKey, strict, localDocIds, states);
            if (filter != null && count == 0) {
                falsePositives++;
            }
            if (count > limit || candidates.size() + count > limit) {
                tooMany = true;
                break;
            }
            addDocumentKeyCandidates(key, state, candidates, localDocIds, states, count, barrel);
        }
        if (tooMany) {
            return resolution(
                    DocumentMutationResolutionStatus.TOO_MANY_CANDIDATES,
                    candidates,
                    DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP,
                    DocumentMutationFallbackReason.TOO_MANY_CANDIDATES,
                    "candidate count exceeded resolver profile limit",
                    state.barrels().size(),
                    skippedUnkeyedBarrels,
                    missingKeyedLookupIndexes,
                    filterAvailableBarrels,
                    filterMissingBarrels,
                    0,
                    filterCorruptBarrels,
                    filterAbsentSkips,
                    filterMaybeCount,
                    localLookupCount,
                    0,
                    falsePositives,
                    filterBuildCount,
                    lazyFilterBuildCount,
                    adaptiveBuildDecisionCount,
                    decision);
        }
        return resolution(
                statusForCandidates(candidates),
                candidates,
                DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP,
                DocumentMutationFallbackReason.NONE,
                "none",
                state.barrels().size(),
                skippedUnkeyedBarrels,
                missingKeyedLookupIndexes,
                filterAvailableBarrels,
                filterMissingBarrels,
                0,
                filterCorruptBarrels,
                filterAbsentSkips,
                filterMaybeCount,
                localLookupCount,
                0,
                falsePositives,
                filterBuildCount,
                lazyFilterBuildCount,
                adaptiveBuildDecisionCount,
                decision);
    }

    private DocumentMutationResolution resolveExactKeywordFallback(
            final DocumentKey key,
            final ResidentManifestState state,
            final DocumentMutationFallbackReason fallbackReason) {
        final int limit = this.documentMutationResolverProfile.maxCandidateCount();
        final ArrayList<DocumentLocationCandidate> candidates = new ArrayList<>(Math.min(limit, 16));
        final int[] localDocIds = new int[this.batchSize];
        final int[] frequencies = new int[this.batchSize];
        final byte[] normalizedKeyBytes = key.copyNormalizedKeyBytes();
        final FieldTermKey fieldTermKey = FieldTermKey.of(
                this.documentMutationResolverProfile.exactKeywordFallback().fieldId(),
                key.keyHash());
        boolean tooMany = false;
        for (final ResidentPublishedBarrel barrel : state.barrels()) {
            final PostingCursor cursor = barrel.reader().lookup(fieldTermKey);
            int decoded = cursor.decodeNext(localDocIds, frequencies);
            while (decoded > 0) {
                if (candidates.size() + decoded > limit) {
                    tooMany = true;
                    break;
                }
                for (int index = 0; index < decoded; index++) {
                    candidates.add(new DocumentLocationCandidate(
                            state.generation(),
                            barrel.indexedBarrel().barrelId(),
                            localDocIds[index],
                            key.keyHash(),
                            exactFallbackVerificationState(key, normalizedKeyBytes, barrel, localDocIds[index]),
                            barrel.liveDocs().isLive(localDocIds[index])
                                    ? DocumentLocationLiveState.LIVE
                                    : DocumentLocationLiveState.DELETED));
                }
                if (tooMany) {
                    break;
                }
                decoded = cursor.decodeNext(localDocIds, frequencies);
            }
            if (tooMany) {
                break;
            }
        }
        if (tooMany) {
            return resolution(
                    DocumentMutationResolutionStatus.TOO_MANY_CANDIDATES,
                    candidates,
                    DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY,
                    DocumentMutationFallbackReason.TOO_MANY_CANDIDATES,
                    "candidate count exceeded resolver profile limit",
                    state.barrels().size());
        }
        return resolution(
                statusForCandidates(candidates),
                candidates,
                DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY,
                fallbackReason,
                "none",
                state.barrels().size());
    }

    private DocumentLocationVerificationState exactFallbackVerificationState(
            final DocumentKey key,
            final byte[] normalizedKeyBytes,
            final ResidentPublishedBarrel barrel,
            final int localDocId) {
        if (this.documentMutationResolverProfile.identityPolicy().collisionPolicy()
                == DocumentKeyCollisionPolicy.FAST_HASH_ONLY) {
            return DocumentLocationVerificationState.HASH_MATCH_ONLY;
        }
        if (!this.documentMutationResolverProfile.exactKeywordFallback().canonicalKeyVerificationAvailable()) {
            return DocumentLocationVerificationState.UNVERIFIED;
        }
        final ResidentDocumentIdentityIndex.Entry identity = barrel.indexedBarrel().identityIndex().entry(localDocId);
        if (identity == null) {
            return DocumentLocationVerificationState.HASH_COLLISION_REJECTED;
        }
        if (!identity.keyPolicyId().equals(key.keyPolicyId())) {
            return DocumentLocationVerificationState.HASH_COLLISION_REJECTED;
        }
        if (identity.keyHashHigh() != key.keyHash().high() || identity.keyHashLow() != key.keyHash().low()) {
            return DocumentLocationVerificationState.HASH_COLLISION_REJECTED;
        }
        if (!identity.matchesNormalizedKeyBytes(normalizedKeyBytes)) {
            return DocumentLocationVerificationState.HASH_COLLISION_REJECTED;
        }
        return DocumentLocationVerificationState.CANONICAL_KEY_VERIFIED;
    }

    private static void addDocumentKeyCandidates(
            final DocumentKey key,
            final ResidentManifestState state,
            final ArrayList<DocumentLocationCandidate> candidates,
            final int[] localDocIds,
            final DocumentLocationVerificationState[] verificationStates,
            final int count,
            final ResidentPublishedBarrel barrel) {
        for (int index = 0; index < count; index++) {
            final int localDocId = localDocIds[index];
            candidates.add(new DocumentLocationCandidate(
                    state.generation(),
                    barrel.indexedBarrel().barrelId(),
                    localDocId,
                    key.keyHash(),
                    verificationStates[index],
                    barrel.liveDocs().isLive(localDocId)
                            ? DocumentLocationLiveState.LIVE
                            : DocumentLocationLiveState.DELETED));
        }
    }

    private DocumentMutationResolutionStatus statusForCandidates(
            final List<DocumentLocationCandidate> candidates) {
        int liveAccepted = 0;
        boolean deletedOnly = false;
        boolean collisionRejected = false;
        boolean unverifiedStrict = false;
        for (final DocumentLocationCandidate candidate : candidates) {
            if (candidate.verificationState() == DocumentLocationVerificationState.HASH_COLLISION_REJECTED) {
                collisionRejected = true;
                continue;
            }
            if (candidate.liveState() == DocumentLocationLiveState.DELETED) {
                deletedOnly = true;
                continue;
            }
            if (candidate.liveState() == DocumentLocationLiveState.LIVE) {
                if (this.documentMutationResolverProfile.identityPolicy().collisionPolicy()
                        == DocumentKeyCollisionPolicy.STRICT_COLLISION_CHECK
                        && candidate.verificationState()
                                != DocumentLocationVerificationState.CANONICAL_KEY_VERIFIED) {
                    unverifiedStrict = true;
                } else {
                    liveAccepted++;
                }
            }
        }
        if (collisionRejected || unverifiedStrict) {
            return DocumentMutationResolutionStatus.HASH_COLLISION_REJECTED;
        }
        if (liveAccepted == 0) {
            return deletedOnly ? DocumentMutationResolutionStatus.DELETED_CANDIDATE
                    : DocumentMutationResolutionStatus.MISSING_KEY;
        }
        final DocumentKeyUniquenessPolicy uniqueness =
                this.documentMutationResolverProfile.identityPolicy().uniquenessPolicy();
        if (liveAccepted > 1 && uniqueness == DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED) {
            return DocumentMutationResolutionStatus.DUPLICATE_KEY_REJECTED;
        }
        if (liveAccepted > 1) {
            return DocumentMutationResolutionStatus.DUPLICATE_HIT;
        }
        return DocumentMutationResolutionStatus.UNIQUE_HIT;
    }

    private DocumentMutationResolution resolverUnsupportedResolution(
            final DocumentMutationFallbackReason fallbackReason,
            final String reason) {
        return resolution(
                DocumentMutationResolutionStatus.UNSUPPORTED_STRATEGY,
                List.of(),
                DocumentMutationResolverStrategy.NONE,
                fallbackReason,
                reason,
                this.currentState.get().barrels().size());
    }

    private DocumentMutationResolution resolution(
            final DocumentMutationResolutionStatus status,
            final List<DocumentLocationCandidate> candidates,
            final DocumentMutationResolverStrategy strategyUsed,
            final DocumentMutationFallbackReason fallbackReason,
            final String unsupportedReason,
            final int activeBarrelCount) {
        return resolution(
                status,
                candidates,
                strategyUsed,
                fallbackReason,
                unsupportedReason,
                activeBarrelCount,
                0,
                0);
    }

    private DocumentMutationResolution resolution(
            final DocumentMutationResolutionStatus status,
            final List<DocumentLocationCandidate> candidates,
            final DocumentMutationResolverStrategy strategyUsed,
            final DocumentMutationFallbackReason fallbackReason,
            final String unsupportedReason,
            final int activeBarrelCount,
            final int skippedUnkeyedBarrelCount,
            final int keyedBarrelMissingLookupIndexCount,
            final int filterAvailableBarrelCount,
            final int filterMissingBarrelCount,
            final int filterUnsupportedBarrelCount,
            final int filterCorruptBarrelCount,
            final int filterAbsentSkipCount,
            final int filterMaybeCount,
            final int localLookupCount,
            final int exactFallbackCount,
            final int observedFalsePositiveCount,
            final int filterBuildCount,
            final int lazyFilterBuildCount,
            final int adaptiveBuildDecisionCount,
            final DocumentKeyCandidateFilterDecision candidateFilterDecision) {
        return new DocumentMutationResolution(
                status,
                candidates,
                new DocumentMutationResolverDiagnostics(
                        strategyUsed,
                        this.documentMutationResolverProfile.strategyChain(),
                        this.documentMutationResolverProfile.fallbackStrategy(),
                        candidates.size(),
                        activeBarrelCount,
                        filterAbsentSkipCount,
                        skippedUnkeyedBarrelCount,
                        keyedBarrelMissingLookupIndexCount,
                        this.documentMutationResolverProfile.candidateFilterType(),
                        this.documentMutationResolverProfile.candidateFilterPolicy(),
                        candidateFilterDecision,
                        filterAvailableBarrelCount,
                        filterMissingBarrelCount,
                        filterUnsupportedBarrelCount,
                        filterCorruptBarrelCount,
                        filterAbsentSkipCount,
                        filterMaybeCount,
                        localLookupCount,
                        exactFallbackCount,
                        observedFalsePositiveCount,
                        filterBuildCount,
                        lazyFilterBuildCount,
                        adaptiveBuildDecisionCount,
                        this.documentMutationResolverProfile.identityPolicy().collisionPolicy(),
                        this.documentMutationResolverProfile.identityPolicy().uniquenessPolicy(),
                        fallbackReason,
                        unsupportedReason));
    }

    private DocumentMutationResolution resolution(
            final DocumentMutationResolutionStatus status,
            final List<DocumentLocationCandidate> candidates,
            final DocumentMutationResolverStrategy strategyUsed,
            final DocumentMutationFallbackReason fallbackReason,
            final String unsupportedReason,
            final int activeBarrelCount,
            final int skippedUnkeyedBarrelCount,
            final int keyedBarrelMissingLookupIndexCount) {
        return new DocumentMutationResolution(
                status,
                candidates,
                new DocumentMutationResolverDiagnostics(
                        strategyUsed,
                        this.documentMutationResolverProfile.strategyChain(),
                        this.documentMutationResolverProfile.fallbackStrategy(),
                        candidates.size(),
                        activeBarrelCount,
                        0,
                        skippedUnkeyedBarrelCount,
                        keyedBarrelMissingLookupIndexCount,
                        this.documentMutationResolverProfile.candidateFilterType(),
                        this.documentMutationResolverProfile.candidateFilterPolicy(),
                        DocumentKeyCandidateFilterDecision.NONE,
                        0,
                        0,
                        0,
                        0,
                        0,
                        0,
                        0,
                        strategyUsed == DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY ? activeBarrelCount : 0,
                        0,
                        0,
                        0,
                        0,
                        this.documentMutationResolverProfile.identityPolicy().collisionPolicy(),
                        this.documentMutationResolverProfile.identityPolicy().uniquenessPolicy(),
                        fallbackReason,
                        unsupportedReason));
    }

    ResidentReplacementResult applyReplacementPlan(final ResidentReplacementPlan plan) {
        Objects.requireNonNull(plan, "plan");
        validateOrdinaryReorganizationEvent(ResidentPlannerEventOperation.ORDINARY_REORGANIZATION);
        this.mutationLock.lock();
        try {
            ensureNotClosed();
            final ResidentManifestState baseState = this.currentState.get();
            final ReplacementExecution execution = buildReplacementExecution(baseState, plan);
            if (this.persistentMode) {
                publishPersistentReplacement(baseState, execution);
            } else {
                publish(baseState, execution.targetBarrels(), execution.nextBarrelId());
            }
            final ResidentManifestState current = this.currentState.get();
            return new ResidentReplacementResult(
                    current.generation().value(),
                    current.nextBarrelId(),
                    execution.retiredBarrelCount(),
                    execution.replacementBarrel() != null,
                    execution.replacementBarrel() == null
                            ? -1L
                            : execution.replacementBarrel().indexedBarrel().barrelId(),
                    current.barrels().size());
        } finally {
            this.mutationLock.unlock();
        }
    }

    ResidentReorganizationExecutionResult applyReorganizationPlan(final ResidentReorganizationPlan plan) {
        Objects.requireNonNull(plan, "plan");
        validateOrdinaryReorganizationEvent(ResidentPlannerEventOperation.ORDINARY_REORGANIZATION);
        this.mutationLock.lock();
        try {
            ensureNotClosed();
            final ResidentManifestState baseState = this.currentState.get();
            final ReorganizationExecution execution = buildReorganizationExecution(baseState, plan);
            if (execution.targetGroupCount() == 0) {
                return new ResidentReorganizationExecutionResult(
                        ResidentReorganizationExecutionStatus.NO_ACTION,
                        baseState.generation().value(),
                        baseState.nextBarrelId(),
                        0,
                        0,
                        baseState.barrels().size(),
                        0,
                        0L,
                        -1L,
                        reorganizationLockingMode(),
                        false,
                        new long[0]);
            }
            if (this.persistentMode) {
                publishPersistentReorganization(baseState, execution);
            } else {
                publish(baseState, execution.targetBarrels(), execution.nextBarrelId());
            }
            final ResidentManifestState current = this.currentState.get();
            return new ResidentReorganizationExecutionResult(
                    ResidentReorganizationExecutionStatus.PUBLISHED,
                    current.generation().value(),
                    current.nextBarrelId(),
                    execution.targetGroupCount(),
                    execution.sourceCount(),
                    execution.retainedCount(),
                    execution.replacementBarrels().size(),
                    execution.liveDocumentsEmitted(),
                    current.generation().value(),
                    reorganizationLockingMode(),
                    false,
                    replacementBarrelIds(execution.replacementBarrels()));
        } finally {
            this.mutationLock.unlock();
        }
    }

    private TransactionMergeExecution buildTransactionMergeExecution(
            final ResidentManifestState baseState,
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final ArrayList<ResidentPublishedBarrel> addedBarrels,
            final long adoptOnlyNextBarrelId,
            final ResidentTransactionPlannerResult plannerResult) {
        Objects.requireNonNull(plannerResult, "plannerResult");
        if (!plannerResult.hasMergeGroup()) {
            final List<ResidentTransactionSourceView> discardedZeroLiveActiveViews =
                    plannerResult.plan().discardedZeroLiveActiveViews();
            final List<ResidentPublishedBarrel> targetBarrels;
            final List<ResidentPublishedBarrel> publicationNewBarrels;
            final int retainedActiveBarrelCount;
            if (discardedZeroLiveActiveViews.isEmpty()) {
                targetBarrels = List.copyOf(workingBarrels);
                publicationNewBarrels = List.of();
                retainedActiveBarrelCount = baseState.barrels().size();
            } else {
                final HashSet<ResidentTransactionSourceId> discardedActiveSourceIds = new HashSet<>();
                for (final ResidentTransactionSourceView discardedView : discardedZeroLiveActiveViews) {
                    discardedActiveSourceIds.add(discardedView.sourceId());
                }
                final ArrayList<ResidentPublishedBarrel> retainedBarrels =
                        retainedTransactionBarrels(baseState, workingBarrels, discardedActiveSourceIds);
                final ArrayList<ResidentPublishedBarrel> retainedAndAdoptedBarrels =
                        new ArrayList<>(Math.addExact(retainedBarrels.size(), addedBarrels.size()));
                retainedAndAdoptedBarrels.addAll(retainedBarrels);
                retainedAndAdoptedBarrels.addAll(addedBarrels);
                targetBarrels = List.copyOf(retainedAndAdoptedBarrels);
                publicationNewBarrels = List.copyOf(addedBarrels);
                retainedActiveBarrelCount = retainedBarrels.size();
            }
            return TransactionMergeExecution.adoptOrLiveDocsOnly(
                    targetBarrels,
                    publicationNewBarrels,
                    adoptOnlyNextBarrelId,
                    retainedActiveBarrelCount,
                    discardedZeroLiveActiveViews.size(),
                    plannerResult.plan().retainedLiveDocsOnlyActiveViews().size(),
                    addedBarrels.size());
        }
        final List<ResidentTransactionMergeGroup> mergeGroups = plannerResult.plan().mergeGroups();
        final ResidentPersistentFacadeState basePersistentState = persistentReplacementBaseState(baseState);
        final HashMap<ResidentTransactionSourceId, ResidentPublishedBarrel> sourceBarrelsById =
                transactionSourceBarrelsById(baseState, workingBarrels, addedBarrels);
        final HashSet<ResidentTransactionSourceId> consumedActiveSourceIds = consumedActiveSourceIds(mergeGroups);
        for (final ResidentTransactionSourceView discardedView
                : plannerResult.plan().discardedZeroLiveActiveViews()) {
            consumedActiveSourceIds.add(discardedView.sourceId());
        }
        final ArrayList<ResidentPublishedBarrel> retainedBarrels =
                retainedTransactionBarrels(baseState, workingBarrels, consumedActiveSourceIds);
        final ArrayList<ResidentPublishedBarrel> emittedBarrels =
                new ArrayList<>(Math.addExact(mergeGroups.size(), plannerResult.plan().adoptedGhostViews().size()));
        final ArrayList<Boolean> mandatoryLexicons = new ArrayList<>(emittedBarrels.size());
        long nextBarrelId = baseState.nextBarrelId();
        for (final ResidentTransactionMergeGroup mergeGroup : mergeGroups) {
            final TargetGroupExecution groupExecution = buildTransactionTargetGroup(
                    basePersistentState,
                    sourceBarrelsById,
                    mergeGroup,
                    nextBarrelId);
            emittedBarrels.add(groupExecution.replacementBarrel());
            mandatoryLexicons.add(Boolean.valueOf(groupExecution.buildMandatoryLocalLexicon()));
            nextBarrelId = Math.addExact(nextBarrelId, 1L);
        }
        for (final ResidentGhostBarrelView adoptedGhostView : plannerResult.plan().adoptedGhostViews()) {
            final ResidentPublishedBarrel adoptedGhost = reidentifiedGhostBarrel(
                    transactionSourceBarrel(sourceBarrelsById, adoptedGhostView),
                    nextBarrelId,
                    this.schemaSnapshot);
            preflightReplacementIndex(adoptedGhost.indexedBarrel().postingIndex());
            emittedBarrels.add(adoptedGhost);
            mandatoryLexicons.add(Boolean.FALSE);
            nextBarrelId = Math.addExact(nextBarrelId, 1L);
        }
        final int targetActiveBarrelCount = Math.addExact(retainedBarrels.size(), emittedBarrels.size());
        preflightReplacementTarget(targetActiveBarrelCount, 0);
        final ArrayList<ResidentPublishedBarrel> targetBarrels = new ArrayList<>(targetActiveBarrelCount);
        targetBarrels.addAll(retainedBarrels);
        targetBarrels.addAll(emittedBarrels);
        return TransactionMergeExecution.withMergeGroups(
                List.copyOf(targetBarrels),
                List.copyOf(emittedBarrels),
                mandatoryBooleanArray(mandatoryLexicons),
                nextBarrelId,
                activeMergeSourceCount(mergeGroups),
                plannerResult.plan().discardedZeroLiveActiveViews().size(),
                plannerResult.plan().retainedLiveDocsOnlyActiveViews().size(),
                plannerResult.plan().adoptedGhostViews().size(),
                retainedBarrels.size());
    }

    private TargetGroupExecution buildTransactionTargetGroup(
            final ResidentPersistentFacadeState basePersistentState,
            final HashMap<ResidentTransactionSourceId, ResidentPublishedBarrel> sourceBarrelsById,
            final ResidentTransactionMergeGroup mergeGroup,
            final long targetBarrelId) {
        final ArrayList<ResidentPublishedBarrel> sourceBarrels = new ArrayList<>(mergeGroup.sourceViews().size());
        final ArrayList<ResidentPostingEvidenceReplacementExecutor.Source> mergeSources =
                new ArrayList<>(mergeGroup.sourceViews().size());
        boolean buildMandatoryLocalLexicon = false;
        long liveDocumentCount = 0L;
        for (final ResidentTransactionSourceView sourceView : mergeGroup.sourceViews()) {
            final ResidentPublishedBarrel sourceBarrel =
                    transactionSourceBarrel(sourceBarrelsById, sourceView);
            final ResidentIndexedBarrel indexedBarrel = sourceBarrel.indexedBarrel();
            preflightReplacementMergeSource(sourceBarrel);
            liveDocumentCount = Math.addExact(liveDocumentCount, (long) sourceBarrel.liveDocs().liveCount());
            sourceBarrels.add(sourceBarrel);
            buildMandatoryLocalLexicon = buildMandatoryLocalLexicon
                    || sourceRequiresMandatoryLocalLexicon(indexedBarrel);
            final ResidentCanonicalTermEvidence canonicalTermEvidence =
                    transactionReplacementCanonicalTermEvidence(basePersistentState, sourceBarrel);
            final ResidentExternalPositionRecordReaderFactory externalPositionReaderFactory =
                    transactionReplacementExternalPositionReaderFactory(basePersistentState, sourceBarrel);
            mergeSources.add(new ResidentPostingEvidenceReplacementExecutor.Source(
                    indexedBarrel.postingIndex(),
                    sourceBarrel.liveDocs(),
                    canonicalTermEvidence,
                    ResidentCanonicalTermEvidenceRequirement.fromCanonicalEvidence(canonicalTermEvidence),
                    externalPositionReaderFactory));
        }
        if (liveDocumentCount <= 0L || liveDocumentCount > Integer.MAX_VALUE) {
            throw new ManifestCommitException("E3e transaction merge target live document count is unsupported.");
        }
        final int replacementMaxDoc = Math.toIntExact(liveDocumentCount);
        preflightReplacementTarget(1, replacementMaxDoc);
        final ResidentPostingEvidenceReplacementExecutor.Result replacementResult =
                ResidentPostingEvidenceReplacementExecutor.merge(mergeSources, mergeSources.size());
        if (!replacementResult.hasReplacement()) {
            throw new ManifestCommitException("E3e transaction merge did not emit the expected target barrel.");
        }
        final ResidentEncodedPostingIndex replacementIndex = replacementResult.replacementIndex()
                .withIdentityIndex(replacementIdentity(sourceBarrels))
                .withMetadataIndex(replacementMetadata(sourceBarrels))
                .withFieldLengthEvidence(replacementFieldLengths(sourceBarrels));
        preflightReplacementIndex(replacementIndex);
        final ResidentPublishedBarrel replacementBarrel =
                newReplacementBarrel(targetBarrelId, replacementIndex, this.schemaSnapshot);
        return new TargetGroupExecution(replacementBarrel, liveDocumentCount, buildMandatoryLocalLexicon);
    }

    private static ArrayList<ResidentPublishedBarrel> retainedTransactionBarrels(
            final ResidentManifestState baseState,
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final HashSet<ResidentTransactionSourceId> consumedActiveSourceIds) {
        final ArrayList<ResidentPublishedBarrel> retainedBarrels = new ArrayList<>(baseState.barrels().size());
        for (int index = 0; index < baseState.barrels().size(); index++) {
            final ResidentPublishedBarrel baseBarrel = baseState.barrels().get(index);
            final ResidentTransactionSourceId sourceId = ResidentTransactionSourceId.activeBarrel(
                    baseBarrel.indexedBarrel().barrelId(),
                    baseBarrel.indexedBarrel().barrelGeneration());
            if (!consumedActiveSourceIds.contains(sourceId)) {
                retainedBarrels.add(workingBarrels.get(index));
            }
        }
        return retainedBarrels;
    }

    private static HashSet<ResidentTransactionSourceId> consumedActiveSourceIds(
            final List<ResidentTransactionMergeGroup> mergeGroups) {
        final HashSet<ResidentTransactionSourceId> consumedSourceIds = new HashSet<>();
        for (final ResidentTransactionMergeGroup mergeGroup : mergeGroups) {
            for (final ResidentTransactionSourceView sourceView : mergeGroup.sourceViews()) {
                if (sourceView.sourceId().activeBarrel()) {
                    consumedSourceIds.add(sourceView.sourceId());
                }
            }
        }
        return consumedSourceIds;
    }

    private static int activeMergeSourceCount(final List<ResidentTransactionMergeGroup> mergeGroups) {
        int activeSourceCount = 0;
        for (final ResidentTransactionMergeGroup mergeGroup : mergeGroups) {
            for (final ResidentTransactionSourceView sourceView : mergeGroup.sourceViews()) {
                if (sourceView.sourceId().activeBarrel()) {
                    activeSourceCount++;
                }
            }
        }
        return activeSourceCount;
    }

    private static ResidentPublishedBarrel reidentifiedGhostBarrel(
            final ResidentPublishedBarrel ghostBarrel,
            final long barrelId,
            final SchemaSnapshot schemaSnapshot) {
        final ResidentIndexedBarrel ghostIndexedBarrel = ghostBarrel.indexedBarrel();
        final ResidentIndexedBarrel indexedBarrel = new ResidentIndexedBarrel(
                barrelId,
                barrelId,
                ghostIndexedBarrel.postingIndex(),
                ghostIndexedBarrel.maxDoc(),
                new BarrelFileSet(List.of(Path.of(
                        "resident",
                        "barrels",
                        "barrel-" + barrelId + "-generation-" + barrelId))),
                null,
                null,
                null,
                null,
                schemaSnapshot,
                ghostIndexedBarrel.positionalEvidenceDiagnostics());
        return new ResidentPublishedBarrel(indexedBarrel, ghostBarrel.liveDocs());
    }

    private static HashMap<ResidentTransactionSourceId, ResidentPublishedBarrel> transactionSourceBarrelsById(
            final ResidentManifestState baseState,
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final ArrayList<ResidentPublishedBarrel> addedBarrels) {
        final HashMap<ResidentTransactionSourceId, ResidentPublishedBarrel> sourceBarrelsById = new HashMap<>(
                Math.addExact(workingBarrels.size(), addedBarrels.size()));
        for (int index = 0; index < baseState.barrels().size(); index++) {
            final ResidentPublishedBarrel baseBarrel = baseState.barrels().get(index);
            sourceBarrelsById.put(
                    ResidentTransactionSourceId.activeBarrel(
                            baseBarrel.indexedBarrel().barrelId(),
                            baseBarrel.indexedBarrel().barrelGeneration()),
                    workingBarrels.get(index));
        }
        for (int index = 0; index < addedBarrels.size(); index++) {
            sourceBarrelsById.put(ResidentTransactionSourceId.ghostCandidate(index), addedBarrels.get(index));
        }
        return sourceBarrelsById;
    }

    private static ResidentPublishedBarrel transactionSourceBarrel(
            final HashMap<ResidentTransactionSourceId, ResidentPublishedBarrel> sourceBarrelsById,
            final ResidentTransactionSourceView sourceView) {
        final ResidentPublishedBarrel sourceBarrel = sourceBarrelsById.get(sourceView.sourceId());
        if (sourceBarrel == null) {
            throw new ManifestCommitException("E3 transaction merge references an unknown transaction source.");
        }
        return sourceBarrel;
    }

    private void preflightReplacementMergeSource(final ResidentPublishedBarrel sourceBarrel) {
        preflightReplacementSource(sourceBarrel.indexedBarrel().maxDoc());
        if (this.persistentMode && denseLocalDocIdRemapRequired(sourceBarrel.liveDocs())) {
            this.persistentResourceBounds.validateLocalDocIdRemapRuntimeBytes(sourceBarrel.liveDocs().maxDoc());
        }
    }

    private static boolean denseLocalDocIdRemapRequired(final org.egothor.kernel.api.live.LiveDocsView liveDocs) {
        if (liveDocs.liveCount() == liveDocs.maxDoc() || liveDocs.liveCount() == 0) {
            return false;
        }
        return !(liveDocs instanceof ResidentSparsePendingDeleteLiveDocs sparsePendingDeleteLiveDocs
                && sparsePendingDeleteLiveDocs.baseLiveDocs().liveCount() == sparsePendingDeleteLiveDocs.maxDoc());
    }

    private ResidentCanonicalTermEvidence transactionReplacementCanonicalTermEvidence(
            final ResidentPersistentFacadeState basePersistentState,
            final ResidentPublishedBarrel sourceBarrel) {
        if (!this.persistentMode || sourceBarrel.indexedBarrel().barrelId() >= basePersistentState.nextBarrelId()) {
            return sourceBarrel.indexedBarrel().postingIndex().canonicalTermEvidence();
        }
        return replacementCanonicalTermEvidence(
                persistentFacadeBarrel(basePersistentState, sourceBarrel.indexedBarrel()),
                sourceBarrel.indexedBarrel());
    }

    private ResidentExternalPositionRecordReaderFactory transactionReplacementExternalPositionReaderFactory(
            final ResidentPersistentFacadeState basePersistentState,
            final ResidentPublishedBarrel sourceBarrel) {
        if (!this.persistentMode || sourceBarrel.indexedBarrel().barrelId() >= basePersistentState.nextBarrelId()) {
            return null;
        }
        return replacementExternalPositionReaderFactory(
                persistentFacadeBarrel(basePersistentState, sourceBarrel.indexedBarrel()));
    }

    private ReorganizationExecution buildReorganizationExecution(
            final ResidentManifestState baseState,
            final ResidentReorganizationPlan plan) {
        validateReorganizationPlanHeader(baseState, plan);
        if (!plan.hasTargetGroups()) {
            return ReorganizationExecution.noAction(baseState.barrels(), baseState.nextBarrelId());
        }
        final List<ResidentPublishedBarrel> activeBarrels = baseState.barrels();
        final HashMap<Long, ResidentPublishedBarrel> activeById = activeBarrelsById(activeBarrels);
        final ResidentDynamizationSnapshot snapshot = ResidentDynamizationSnapshot.from(
                baseState,
                plan.trigger(),
                ResidentDynamizationPolicyConfig.defaults());
        validateReorganizationSourcesAndRetained(activeBarrels, activeById, plan);
        validateReorganizationGroups(activeById, snapshot, plan);

        final ResidentPersistentFacadeState basePersistentState = persistentReplacementBaseState(baseState);
        final ArrayList<ResidentPublishedBarrel> retainedBarrels =
                retainedReorganizationBarrels(activeBarrels, plan.retainedBarrelIds());
        final ArrayList<ResidentPublishedBarrel> replacementBarrels = new ArrayList<>(plan.targetGroups().size());
        final ArrayList<Boolean> mandatoryLexicons = new ArrayList<>(plan.targetGroups().size());
        long nextBarrelId = baseState.nextBarrelId();
        long liveDocumentsEmitted = 0L;
        for (final ResidentReorganizationTargetGroup targetGroup : plan.targetGroups()) {
            final TargetGroupExecution groupExecution = buildReorganizationTargetGroup(
                    basePersistentState,
                    activeById,
                    targetGroup,
                    nextBarrelId);
            liveDocumentsEmitted = Math.addExact(liveDocumentsEmitted, groupExecution.liveDocumentCount());
            if (groupExecution.replacementBarrel() != null) {
                replacementBarrels.add(groupExecution.replacementBarrel());
                mandatoryLexicons.add(Boolean.valueOf(groupExecution.buildMandatoryLocalLexicon()));
                nextBarrelId = Math.addExact(nextBarrelId, 1L);
            }
        }
        final int targetActiveBarrelCount = Math.addExact(retainedBarrels.size(), replacementBarrels.size());
        preflightReplacementTarget(targetActiveBarrelCount, 0);
        final ArrayList<ResidentPublishedBarrel> targetBarrels = new ArrayList<>(targetActiveBarrelCount);
        targetBarrels.addAll(retainedBarrels);
        targetBarrels.addAll(replacementBarrels);
        return new ReorganizationExecution(
                targetBarrels,
                replacementBarrels,
                mandatoryBooleanArray(mandatoryLexicons),
                nextBarrelId,
                plan.sourceBarrelIds().length,
                retainedBarrels.size(),
                plan.targetGroups().size(),
                liveDocumentsEmitted);
    }

    private static void validateReorganizationPlanHeader(
            final ResidentManifestState baseState,
            final ResidentReorganizationPlan plan) {
        if (plan.baseManifestGeneration() != baseState.generation().value()) {
            throw new ManifestCommitException("Reorganization plan base generation is stale.");
        }
        if (plan.status() == ResidentReorganizationPlanStatus.NO_ACTION && plan.hasTargetGroups()) {
            throw new ManifestCommitException("No-action reorganization plan must not contain target groups.");
        }
        if (plan.status() == ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN && !plan.hasTargetGroups()) {
            throw new ManifestCommitException("Executable reorganization plan requires target groups.");
        }
        if (!plan.hasTargetGroups() && plan.sourceBarrelIds().length != 0) {
            throw new ManifestCommitException("No-action reorganization plan must not contain source barrels.");
        }
        final List<ResidentPublishedBarrel> activeBarrels = baseState.barrels();
        if (!activeBarrels.isEmpty()) {
            final long lastActiveBarrelId = activeBarrels.get(activeBarrels.size() - 1).indexedBarrel().barrelId();
            if (baseState.nextBarrelId() <= lastActiveBarrelId) {
                throw new ManifestCommitException("Resident reorganization base nextBarrelId is not monotonic.");
            }
        }
    }

    private static HashMap<Long, ResidentPublishedBarrel> activeBarrelsById(
            final List<ResidentPublishedBarrel> activeBarrels) {
        final HashMap<Long, ResidentPublishedBarrel> activeById = new HashMap<>(activeBarrels.size());
        for (final ResidentPublishedBarrel activeBarrel : activeBarrels) {
            final ResidentPublishedBarrel previous =
                    activeById.put(Long.valueOf(activeBarrel.indexedBarrel().barrelId()), activeBarrel);
            if (previous != null) {
                throw new ManifestCommitException("Active manifest contains duplicate barrel ids.");
            }
        }
        return activeById;
    }

    private static void validateReorganizationSourcesAndRetained(
            final List<ResidentPublishedBarrel> activeBarrels,
            final HashMap<Long, ResidentPublishedBarrel> activeById,
            final ResidentReorganizationPlan plan) {
        final long[] sourceIds = plan.sourceBarrelIds();
        final long[] retainedIds = plan.retainedBarrelIds();
        if (Math.addExact(sourceIds.length, retainedIds.length) != activeBarrels.size()) {
            throw new ManifestCommitException("Reorganization plan must classify every active barrel.");
        }
        for (final long sourceId : sourceIds) {
            if (!activeById.containsKey(Long.valueOf(sourceId))) {
                throw new ManifestCommitException("Reorganization plan references an inactive source barrel.");
            }
            if (containsSorted(retainedIds, sourceId)) {
                throw new ManifestCommitException("Reorganization source barrel is also retained.");
            }
        }
        for (final long retainedId : retainedIds) {
            if (!activeById.containsKey(Long.valueOf(retainedId))) {
                throw new ManifestCommitException("Reorganization plan retains an inactive barrel.");
            }
        }
        for (final ResidentPublishedBarrel activeBarrel : activeBarrels) {
            final long barrelId = activeBarrel.indexedBarrel().barrelId();
            if (!containsSorted(sourceIds, barrelId) && !containsSorted(retainedIds, barrelId)) {
                throw new ManifestCommitException("Reorganization plan omitted an active barrel.");
            }
        }
    }

    private static void validateReorganizationGroups(
            final HashMap<Long, ResidentPublishedBarrel> activeById,
            final ResidentDynamizationSnapshot snapshot,
            final ResidentReorganizationPlan plan) {
        final HashMap<Long, Boolean> seenSources = new HashMap<>(plan.sourceBarrelIds().length);
        for (final ResidentReorganizationTargetGroup targetGroup : plan.targetGroups()) {
            final long[] sourceIds = targetGroup.sourceBarrelIds();
            final long[] sourceGenerations = targetGroup.sourceBarrelGenerations();
            if (targetGroup.action() == ResidentReorganizationAction.MERGE_COMPATIBLE_BARRELS
                    && sourceIds.length < 2) {
                throw new ManifestCommitException("Reorganization merge target group requires at least two sources.");
            }
            if (targetGroup.action() == ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL
                    && sourceIds.length != 1) {
                throw new ManifestCommitException("Reorganization compaction requires exactly one source.");
            }
            for (int index = 0; index < sourceIds.length; index++) {
                final long sourceId = sourceIds[index];
                if (seenSources.put(Long.valueOf(sourceId), Boolean.TRUE) != null) {
                    throw new ManifestCommitException("Reorganization source appears in multiple target groups.");
                }
                final ResidentPublishedBarrel activeBarrel = activeById.get(Long.valueOf(sourceId));
                if (activeBarrel == null) {
                    throw new ManifestCommitException("Reorganization target group references inactive source.");
                }
                if (activeBarrel.indexedBarrel().barrelGeneration() != sourceGenerations[index]) {
                    throw new ManifestCommitException("Reorganization source barrel generation is stale.");
                }
                final ResidentBarrelDynamizationStatistics statistics = snapshotStatistics(snapshot, sourceId);
                if (statistics.compatibilityGroupId() != targetGroup.compatibilityGroupId()) {
                    throw new ManifestCommitException("Reorganization target group compatibility is stale.");
                }
            }
        }
    }

    private TargetGroupExecution buildReorganizationTargetGroup(
            final ResidentPersistentFacadeState basePersistentState,
            final HashMap<Long, ResidentPublishedBarrel> activeById,
            final ResidentReorganizationTargetGroup targetGroup,
            final long targetBarrelId) {
        final long[] sourceIds = targetGroup.sourceBarrelIds();
        final ArrayList<ResidentPublishedBarrel> sourceBarrels = new ArrayList<>(sourceIds.length);
        final ArrayList<ResidentPostingEvidenceReplacementExecutor.Source> mergeSources =
                new ArrayList<>(sourceIds.length);
        long liveDocumentCount = 0L;
        boolean buildMandatoryLocalLexicon = false;
        for (final long sourceId : sourceIds) {
            final ResidentPublishedBarrel sourceBarrel = activeById.get(Long.valueOf(sourceId));
            final ResidentIndexedBarrel indexedBarrel = sourceBarrel.indexedBarrel();
            preflightReplacementMergeSource(sourceBarrel);
            liveDocumentCount = Math.addExact(liveDocumentCount, (long) sourceBarrel.liveDocs().liveCount());
            sourceBarrels.add(sourceBarrel);
            buildMandatoryLocalLexicon = buildMandatoryLocalLexicon
                    || sourceRequiresMandatoryLocalLexicon(indexedBarrel);
            final ResidentPersistentFacadeBarrel persistentBarrel = this.persistentMode
                    ? persistentFacadeBarrel(basePersistentState, indexedBarrel)
                    : null;
            final ResidentCanonicalTermEvidence canonicalTermEvidence =
                    replacementCanonicalTermEvidence(persistentBarrel, indexedBarrel);
            final ResidentExternalPositionRecordReaderFactory externalPositionReaderFactory =
                    replacementExternalPositionReaderFactory(persistentBarrel);
            mergeSources.add(new ResidentPostingEvidenceReplacementExecutor.Source(
                    indexedBarrel.postingIndex(),
                    sourceBarrel.liveDocs(),
                    canonicalTermEvidence,
                    ResidentCanonicalTermEvidenceRequirement.fromCanonicalEvidence(canonicalTermEvidence),
                    externalPositionReaderFactory));
        }
        if (targetGroup.action() == ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL
                && liveDocumentCount == sourceBarrels.getFirst().indexedBarrel().maxDoc()) {
            throw new ManifestCommitException("Reorganization compaction source has no deleted documents.");
        }
        if (liveDocumentCount > Integer.MAX_VALUE) {
            throw new ManifestCommitException("Reorganization target maxDoc exceeds the supported document range.");
        }
        final boolean replacementExpected = liveDocumentCount > 0L;
        final int replacementMaxDoc = Math.toIntExact(liveDocumentCount);
        preflightReplacementTarget(1, replacementMaxDoc);
        final ResidentPostingEvidenceReplacementExecutor.Result replacementResult =
                ResidentPostingEvidenceReplacementExecutor.merge(mergeSources, Math.max(2, sourceIds.length));
        if (replacementResult.hasReplacement() != replacementExpected) {
            throw new ManifestCommitException("Reorganization merge result does not match liveDocs preflight.");
        }
        if (!replacementResult.hasReplacement()) {
            return new TargetGroupExecution(null, 0L, false);
        }
        final ResidentEncodedPostingIndex replacementIndex = replacementResult.replacementIndex()
                .withIdentityIndex(replacementIdentity(sourceBarrels))
                .withMetadataIndex(replacementMetadata(sourceBarrels))
                .withFieldLengthEvidence(replacementFieldLengths(sourceBarrels));
        preflightReplacementIndex(replacementIndex);
        final ResidentPublishedBarrel replacementBarrel =
                newReplacementBarrel(targetBarrelId, replacementIndex, this.schemaSnapshot);
        return new TargetGroupExecution(replacementBarrel, liveDocumentCount, buildMandatoryLocalLexicon);
    }

    private static ResidentBarrelDynamizationStatistics snapshotStatistics(
            final ResidentDynamizationSnapshot snapshot,
            final long barrelId) {
        for (final ResidentBarrelDynamizationStatistics statistics : snapshot.barrels()) {
            if (statistics.staticStatistics().barrelId() == barrelId) {
                return statistics;
            }
        }
        throw new ManifestCommitException("Reorganization source statistics are unavailable.");
    }

    private static ArrayList<ResidentPublishedBarrel> retainedReorganizationBarrels(
            final List<ResidentPublishedBarrel> activeBarrels,
            final long[] retainedIds) {
        final ArrayList<ResidentPublishedBarrel> retainedBarrels = new ArrayList<>(retainedIds.length);
        for (final ResidentPublishedBarrel activeBarrel : activeBarrels) {
            if (containsSorted(retainedIds, activeBarrel.indexedBarrel().barrelId())) {
                retainedBarrels.add(activeBarrel);
            }
        }
        return retainedBarrels;
    }

    private static boolean containsSorted(final long[] values, final long target) {
        for (final long value : values) {
            if (value == target) {
                return true;
            }
            if (value > target) {
                return false;
            }
        }
        return false;
    }

    private static boolean sourceRequiresMandatoryLocalLexicon(final ResidentIndexedBarrel indexedBarrel) {
        final ResidentPersistentLocalLexiconBinding binding = indexedBarrel.persistentLocalLexiconBinding();
        return binding != null && binding.mandatorySource() != null;
    }

    private static boolean[] mandatoryBooleanArray(final List<Boolean> values) {
        final boolean[] result = new boolean[values.size()];
        for (int index = 0; index < values.size(); index++) {
            result[index] = values.get(index).booleanValue();
        }
        return result;
    }

    private ResidentReorganizationExecutionLockingMode reorganizationLockingMode() {
        return this.persistentMode
                ? ResidentReorganizationExecutionLockingMode.IN_PROCESS_AND_PERSISTENT_WRITE_LOCK
                : ResidentReorganizationExecutionLockingMode.IN_PROCESS_ONLY;
    }

    private static long[] replacementBarrelIds(final List<ResidentPublishedBarrel> replacementBarrels) {
        final long[] ids = new long[replacementBarrels.size()];
        for (int index = 0; index < replacementBarrels.size(); index++) {
            ids[index] = replacementBarrels.get(index).indexedBarrel().barrelId();
        }
        return ids;
    }

    private ReplacementExecution buildReplacementExecution(
            final ResidentManifestState baseState,
            final ResidentReplacementPlan plan) {
        validateReplacementPlanHeader(baseState, plan);
        final long[] inputBarrelIds = plan.inputBarrelIds();
        final ArrayList<ResidentPublishedBarrel> targetBarrels = new ArrayList<>(baseState.barrels().size());
        final ArrayList<ResidentPublishedBarrel> sourceBarrels = new ArrayList<>(inputBarrelIds.length);
        final ArrayList<ResidentPostingEvidenceReplacementExecutor.Source> mergeSources =
                new ArrayList<>(inputBarrelIds.length);
        final ResidentPersistentFacadeState basePersistentState = persistentReplacementBaseState(baseState);
        int inputIndex = 0;
        long liveDocumentCount = 0L;
        for (final ResidentPublishedBarrel barrel : baseState.barrels()) {
            final long barrelId = barrel.indexedBarrel().barrelId();
            if (inputIndex < inputBarrelIds.length && barrelId == inputBarrelIds[inputIndex]) {
                final ResidentIndexedBarrel indexedBarrel = barrel.indexedBarrel();
                preflightReplacementSource(indexedBarrel.maxDoc());
                liveDocumentCount = Math.addExact(liveDocumentCount, (long) barrel.liveDocs().liveCount());
                sourceBarrels.add(barrel);
                final ResidentPersistentFacadeBarrel persistentBarrel = this.persistentMode
                        ? persistentFacadeBarrel(basePersistentState, indexedBarrel)
                        : null;
                final ResidentCanonicalTermEvidence canonicalTermEvidence =
                        replacementCanonicalTermEvidence(persistentBarrel, indexedBarrel);
                final ResidentExternalPositionRecordReaderFactory externalPositionReaderFactory =
                        replacementExternalPositionReaderFactory(persistentBarrel);
                mergeSources.add(new ResidentPostingEvidenceReplacementExecutor.Source(
                        indexedBarrel.postingIndex(),
                        barrel.liveDocs(),
                        canonicalTermEvidence,
                        ResidentCanonicalTermEvidenceRequirement.fromCanonicalEvidence(canonicalTermEvidence),
                        externalPositionReaderFactory));
                inputIndex++;
            } else {
                targetBarrels.add(barrel);
            }
        }
        if (inputIndex != inputBarrelIds.length) {
            throw new ManifestCommitException("Replacement plan references a missing or inactive source barrel.");
        }
        if (liveDocumentCount > Integer.MAX_VALUE) {
            throw new ManifestCommitException("Replacement target maxDoc exceeds the supported document range.");
        }
        final boolean replacementExpected = liveDocumentCount > 0L;
        final int targetActiveBarrelCount = Math.addExact(targetBarrels.size(), replacementExpected ? 1 : 0);
        final int replacementMaxDoc = Math.toIntExact(liveDocumentCount);
        preflightReplacementTarget(targetActiveBarrelCount, replacementMaxDoc);
        final ResidentPostingEvidenceReplacementExecutor.Result replacementResult = executeReplacementMerge(
                plan,
                mergeSources);
        if (replacementResult.hasReplacement() != replacementExpected) {
            throw new ManifestCommitException("Replacement merge result does not match liveDocs preflight.");
        }
        ResidentPublishedBarrel replacementBarrel = null;
        long nextBarrelId = baseState.nextBarrelId();
        if (replacementResult.hasReplacement()) {
            final ResidentEncodedPostingIndex replacementIndex = replacementResult.replacementIndex()
                    .withIdentityIndex(replacementIdentity(sourceBarrels))
                    .withMetadataIndex(replacementMetadata(sourceBarrels))
                    .withFieldLengthEvidence(replacementFieldLengths(sourceBarrels));
            preflightReplacementIndex(replacementIndex);
            replacementBarrel = newReplacementBarrel(nextBarrelId, replacementIndex, this.schemaSnapshot);
            targetBarrels.add(replacementBarrel);
            nextBarrelId = Math.addExact(nextBarrelId, 1L);
        }
        return new ReplacementExecution(
                List.copyOf(targetBarrels),
                replacementBarrel,
                nextBarrelId,
                inputBarrelIds.length);
    }

    private ResidentPersistentFacadeState persistentReplacementBaseState(final ResidentManifestState baseState) {
        if (!this.persistentMode) {
            return null;
        }
        final ResidentPersistentFacadeState basePersistentState =
                Objects.requireNonNull(this.persistentFacadeState.get(), "persistentFacadeState");
        if (basePersistentState.manifestGeneration() != baseState.generation().value()) {
            throw new ManifestCommitException("Persistent replacement publication heap state is stale.");
        }
        return basePersistentState;
    }

    private static ResidentExternalPositionRecordReaderFactory replacementExternalPositionReaderFactory(
            final ResidentPersistentFacadeBarrel persistentBarrel) {
        if (persistentBarrel == null || !persistentBarrel.hasAuthoritativePositions()) {
            return null;
        }
        if (!persistentBarrel.postingIndex().hasExternalPositionReferences()) {
            return null;
        }
        return persistentBarrel.externalPositionRecordReaderFactory();
    }

    private ResidentCanonicalTermEvidence replacementCanonicalTermEvidence(
            final ResidentPersistentFacadeBarrel persistentBarrel,
            final ResidentIndexedBarrel indexedBarrel) {
        if (!this.persistentMode) {
            return indexedBarrel.postingIndex().canonicalTermEvidence();
        }
        try {
            return persistentBarrel.canonicalTermEvidenceForReplacement();
        } catch (final IOException exception) {
            throw new ManifestCommitException(
                    "Persistent replacement could not read source canonical term evidence.",
                    exception);
        }
    }

    private static ResidentPersistentFacadeBarrel persistentFacadeBarrel(
            final ResidentPersistentFacadeState basePersistentState,
            final ResidentIndexedBarrel indexedBarrel) {
        final List<ResidentPersistentFacadeBarrel> persistentBarrels = basePersistentState.activeBarrels();
        for (final ResidentPersistentFacadeBarrel barrel : persistentBarrels) {
            if (barrel.barrelId() == indexedBarrel.barrelId()
                    && barrel.barrelGeneration() == indexedBarrel.barrelGeneration()) {
                return barrel;
            }
        }
        throw new ManifestCommitException("Persistent replacement source canonical evidence metadata is missing.");
    }

    private static void validateReplacementPlanHeader(
            final ResidentManifestState baseState,
            final ResidentReplacementPlan plan) {
        if (plan.expectedBaseGeneration() != baseState.generation().value()) {
            throw new ManifestCommitException("Replacement plan base generation is stale.");
        }
        if (plan.expectedNextBarrelId() != baseState.nextBarrelId()) {
            throw new ManifestCommitException("Replacement plan next barrel id is stale.");
        }
        if (plan.zeroLivePolicy() != ResidentZeroLiveReplacementPolicy.RETIRE_WITHOUT_REPLACEMENT) {
            throw new ManifestCommitException("Unsupported replacement zero-live policy.");
        }
        final long[] inputBarrelIds = plan.inputBarrelIds();
        if (inputBarrelIds.length == 0) {
            throw new ManifestCommitException("Replacement plan requires at least one source barrel.");
        }
        if (inputBarrelIds.length > plan.maxInputBarrels()) {
            throw new ManifestCommitException("Replacement plan exceeds its bounded fan-in.");
        }
        if (plan.kind() == ResidentReplacementKind.ONE_BARREL_COMPACTION && inputBarrelIds.length != 1) {
            throw new ManifestCommitException("One-barrel compaction requires exactly one source barrel.");
        }
        if (plan.kind() == ResidentReplacementKind.MULTI_BARREL_MERGE && inputBarrelIds.length < 2) {
            throw new ManifestCommitException("Multi-barrel merge requires at least two source barrels.");
        }
        long previous = -1L;
        for (final long inputBarrelId : inputBarrelIds) {
            if (inputBarrelId < 0L) {
                throw new ManifestCommitException("Replacement plan source barrel id is negative.");
            }
            if (inputBarrelId <= previous) {
                throw new ManifestCommitException("Replacement plan source barrel ids must be strictly increasing.");
            }
            previous = inputBarrelId;
        }
        final List<ResidentPublishedBarrel> activeBarrels = baseState.barrels();
        if (!activeBarrels.isEmpty()) {
            final long lastActiveBarrelId = activeBarrels.get(activeBarrels.size() - 1).indexedBarrel().barrelId();
            if (baseState.nextBarrelId() <= lastActiveBarrelId) {
                throw new ManifestCommitException("Resident replacement base nextBarrelId is not monotonic.");
            }
        }
    }

    private ResidentPostingEvidenceReplacementExecutor.Result executeReplacementMerge(
            final ResidentReplacementPlan plan,
            final List<ResidentPostingEvidenceReplacementExecutor.Source> mergeSources) {
        if (plan.kind() == ResidentReplacementKind.ONE_BARREL_COMPACTION) {
            final ResidentPostingEvidenceReplacementExecutor.Source source = mergeSources.get(0);
            return ResidentPostingEvidenceReplacementExecutor.merge(List.of(source), plan.maxInputBarrels());
        }
        return ResidentPostingEvidenceReplacementExecutor.merge(mergeSources, plan.maxInputBarrels());
    }

    private static ResidentDocumentIdentityIndex replacementIdentity(
            final List<ResidentPublishedBarrel> sourceBarrels) {
        final ResidentDocumentIdentityIndex[] identities = new ResidentDocumentIdentityIndex[sourceBarrels.size()];
        final org.egothor.kernel.api.live.LiveDocsView[] liveDocs =
                new org.egothor.kernel.api.live.LiveDocsView[sourceBarrels.size()];
        for (int index = 0; index < sourceBarrels.size(); index++) {
            final ResidentPublishedBarrel source = sourceBarrels.get(index);
            identities[index] = source.indexedBarrel().identityIndex();
            liveDocs[index] = source.liveDocs();
        }
        return ResidentDocumentIdentityIndex.merge(identities, liveDocs);
    }

    private static ResidentDocumentMetadataIndex replacementMetadata(
            final List<ResidentPublishedBarrel> sourceBarrels) {
        final ResidentDocumentMetadataIndex[] metadata = new ResidentDocumentMetadataIndex[sourceBarrels.size()];
        final org.egothor.kernel.api.live.LiveDocsView[] liveDocs =
                new org.egothor.kernel.api.live.LiveDocsView[sourceBarrels.size()];
        for (int index = 0; index < sourceBarrels.size(); index++) {
            final ResidentPublishedBarrel source = sourceBarrels.get(index);
            metadata[index] = source.indexedBarrel().postingIndex().metadataIndex();
            liveDocs[index] = source.liveDocs();
        }
        return ResidentDocumentMetadataIndex.merge(metadata, liveDocs);
    }

    private static ResidentFieldLengthEvidence replacementFieldLengths(
            final List<ResidentPublishedBarrel> sourceBarrels) {
        final ResidentFieldLengthEvidence[] evidence = new ResidentFieldLengthEvidence[sourceBarrels.size()];
        final org.egothor.kernel.api.live.LiveDocsView[] liveDocs =
                new org.egothor.kernel.api.live.LiveDocsView[sourceBarrels.size()];
        for (int index = 0; index < sourceBarrels.size(); index++) {
            final ResidentPublishedBarrel source = sourceBarrels.get(index);
            evidence[index] = source.indexedBarrel().postingIndex().fieldLengthEvidence();
            liveDocs[index] = source.liveDocs();
        }
        return ResidentFieldLengthEvidence.merge(evidence, liveDocs);
    }

    private void preflightReplacementSource(final int sourceMaxDoc) {
        if (this.persistentMode) {
            ResidentPersistentFacadeBridge.preflightReplacementSource(
                    this.persistentResourceBounds,
                    sourceMaxDoc);
        }
    }

    private void preflightReplacementTarget(
            final int targetActiveBarrelCount,
            final int replacementMaxDoc) {
        if (this.persistentMode) {
            ResidentPersistentFacadeBridge.preflightReplacementTarget(
                    this.persistentResourceBounds,
                    targetActiveBarrelCount,
                    replacementMaxDoc);
        }
    }

    private void preflightReplacementIndex(final ResidentEncodedPostingIndex replacementIndex) {
        if (this.persistentMode) {
            ResidentPersistentFacadeBridge.preflightReplacementIndex(
                    this.persistentResourceBounds,
                    replacementIndex);
        }
    }

    private static ResidentPublishedBarrel newReplacementBarrel(
            final long barrelId,
            final ResidentEncodedPostingIndex postingIndex,
            final SchemaSnapshot schemaSnapshot) {
        final ResidentIndexedBarrel indexedBarrel = new ResidentIndexedBarrel(
                barrelId,
                barrelId,
                postingIndex,
                postingIndex.maxDoc(),
                new BarrelFileSet(List.of(Path.of(
                        "resident",
                        "barrels",
                        "barrel-" + barrelId + "-generation-" + barrelId))),
                null,
                null,
                null,
                null,
                schemaSnapshot);
        return new ResidentPublishedBarrel(indexedBarrel, new ResidentAllLiveDocs(postingIndex.maxDoc()));
    }

    private void publishPersistentReplacement(
            final ResidentManifestState baseState,
            final ReplacementExecution execution) {
        final ResidentPersistentFacadeState basePersistentState =
                Objects.requireNonNull(this.persistentFacadeState.get(), "persistentFacadeState");
        if (baseState.generation().value() != basePersistentState.manifestGeneration()) {
            throw new ManifestCommitException("Persistent replacement publication heap state is stale.");
        }
        final PersistentPublicationEntries publicationEntries =
                persistentReplacementPublicationEntries(basePersistentState, execution.targetBarrels());
        try {
            final ResidentPersistentFacadeState publishedState = ResidentPersistentFacadeBridge.publishReplacement(
                    this.persistentStorageDirectory,
                    basePersistentState.manifestGeneration(),
                    execution.nextBarrelId(),
                    publicationEntries.existingEntries(),
                    publicationEntries.newEntries(),
                    this.persistentResourceBounds,
                    this.persistentCompatibilityMetadata,
                    this.persistentFaultInjector,
                    this.documentKeyIndexBuildPolicy,
                    this.g5DocIdCodecProfile,
                    this.skipDirectoryProfile,
                    this.g5PositionProfile);
            final ResidentManifestState manifestState = prepareCandidateFiltersAfterPublication(
                    toManifestState(this.schemaSnapshot, publishedState, this.persistentStorageDirectory,
                            this.persistentResourceBounds));
            // Replacement becomes heap-visible only after durable publication validates through CURRENT.
            this.persistentFacadeState.set(publishedState);
            replaceCurrentState(manifestState);
        } catch (final IOException exception) {
            failClosedIfCurrentMayHaveAdvanced(exception);
            throw new ManifestCommitException("Persistent replacement publication failed.", exception);
        }
    }

    private void publishPersistentReorganization(
            final ResidentManifestState baseState,
            final ReorganizationExecution execution) {
        final ResidentPersistentFacadeState basePersistentState =
                Objects.requireNonNull(this.persistentFacadeState.get(), "persistentFacadeState");
        if (baseState.generation().value() != basePersistentState.manifestGeneration()) {
            throw new ManifestCommitException("Persistent reorganization publication heap state is stale.");
        }
        final PersistentPublicationEntries publicationEntries =
                persistentReorganizationPublicationEntries(basePersistentState, execution);
        try {
            final ResidentPersistentFacadeState publishedState = ResidentPersistentFacadeBridge.publishReplacement(
                    this.persistentStorageDirectory,
                    basePersistentState.manifestGeneration(),
                    execution.nextBarrelId(),
                    publicationEntries.existingEntries(),
                    publicationEntries.newEntries(),
                    this.persistentResourceBounds,
                    this.persistentCompatibilityMetadata,
                    this.persistentFaultInjector,
                    this.documentKeyIndexBuildPolicy,
                    this.g5DocIdCodecProfile,
                    this.skipDirectoryProfile,
                    this.g5PositionProfile);
            final ResidentManifestState manifestState = prepareCandidateFiltersAfterPublication(
                    toManifestState(this.schemaSnapshot, publishedState, this.persistentStorageDirectory,
                            this.persistentResourceBounds));
            this.persistentFacadeState.set(publishedState);
            replaceCurrentState(manifestState);
        } catch (final IOException exception) {
            failClosedIfCurrentMayHaveAdvanced(exception);
            throw new ManifestCommitException("Persistent reorganization publication failed.", exception);
        }
    }

    private void publishPersistentTransactionMerge(
            final ResidentManifestState baseState,
            final TransactionMergeExecution execution) {
        if (!execution.replacementPublicationRequired()) {
            publishPersistentOrderedMutation(
                    baseState,
                    new MutationPlan(
                            execution.targetBarrels(),
                            execution.nextBarrelId(),
                            execution.adoptedGhostCount(),
                            0L,
                            execution.affectedBarrelCount()));
            return;
        }
        final ResidentPersistentFacadeState basePersistentState =
                Objects.requireNonNull(this.persistentFacadeState.get(), "persistentFacadeState");
        if (baseState.generation().value() != basePersistentState.manifestGeneration()) {
            throw new ManifestCommitException("Persistent E3e transaction merge publication heap state is stale.");
        }
        final PersistentPublicationEntries publicationEntries =
                persistentTransactionMergePublicationEntries(basePersistentState, execution);
        try {
            final ResidentPersistentFacadeState publishedState = ResidentPersistentFacadeBridge.publishReplacement(
                    this.persistentStorageDirectory,
                    basePersistentState.manifestGeneration(),
                    execution.nextBarrelId(),
                    publicationEntries.existingEntries(),
                    publicationEntries.newEntries(),
                    this.persistentResourceBounds,
                    this.persistentCompatibilityMetadata,
                    this.persistentFaultInjector,
                    this.documentKeyIndexBuildPolicy,
                    this.g5DocIdCodecProfile,
                    this.skipDirectoryProfile,
                    this.g5PositionProfile);
            final ResidentManifestState manifestState = prepareCandidateFiltersAfterPublication(
                    toManifestState(this.schemaSnapshot, publishedState, this.persistentStorageDirectory,
                            this.persistentResourceBounds));
            this.persistentFacadeState.set(publishedState);
            replaceCurrentState(manifestState);
        } catch (final IOException exception) {
            failClosedIfCurrentMayHaveAdvanced(exception);
            throw new ManifestCommitException("Persistent E3e transaction merge publication failed.", exception);
        }
    }

    private PersistentPublicationEntries persistentReplacementPublicationEntries(
            final ResidentPersistentFacadeState persistentState,
            final List<ResidentPublishedBarrel> targetBarrels) {
        final List<ResidentPersistentFacadeBarrel> persistentBarrels = persistentState.activeBarrels();
        final ArrayList<ResidentPersistentFacadePublicationEntry> existingEntries =
                new ArrayList<>(targetBarrels.size());
        final ArrayList<ResidentPersistentFacadeNewBarrelPublicationEntry> newEntries = new ArrayList<>(1);
        int persistentIndex = 0;
        for (final ResidentPublishedBarrel barrel : targetBarrels) {
            final ResidentIndexedBarrel indexedBarrel = barrel.indexedBarrel();
            if (indexedBarrel.barrelId() < persistentState.nextBarrelId()) {
                while (persistentIndex < persistentBarrels.size()
                        && persistentBarrels.get(persistentIndex).barrelId() < indexedBarrel.barrelId()) {
                    persistentIndex++;
                }
                if (persistentIndex >= persistentBarrels.size()) {
                    throw new ManifestCommitException("Persistent replacement retained an unknown barrel.");
                }
                final ResidentPersistentFacadeBarrel persistentBarrel = persistentBarrels.get(persistentIndex);
                if (persistentBarrel.barrelId() != indexedBarrel.barrelId()
                        || persistentBarrel.barrelGeneration() != indexedBarrel.barrelGeneration()) {
                    throw new ManifestCommitException(
                            "Persistent replacement retained barrel metadata is missing or stale.");
                }
                existingEntries.add(new ResidentPersistentFacadePublicationEntry(
                        persistentBarrel.barrelId(),
                        persistentBarrel.barrelGeneration(),
                        this.persistentStorageDirectory.resolve(persistentBarrel.barrelFileName()),
                        barrel.liveDocs()));
                persistentIndex++;
            } else {
                newEntries.add(new ResidentPersistentFacadeNewBarrelPublicationEntry(
                        indexedBarrel.barrelId(),
                        indexedBarrel.barrelGeneration(),
                        indexedBarrel.postingIndex(),
                        barrel.liveDocs()));
            }
        }
        return new PersistentPublicationEntries(List.copyOf(existingEntries), List.copyOf(newEntries));
    }

    private PersistentPublicationEntries persistentReorganizationPublicationEntries(
            final ResidentPersistentFacadeState persistentState,
            final ReorganizationExecution execution) {
        final List<ResidentPersistentFacadeBarrel> persistentBarrels = persistentState.activeBarrels();
        final ArrayList<ResidentPersistentFacadePublicationEntry> existingEntries =
                new ArrayList<>(execution.targetBarrels().size());
        final ArrayList<ResidentPersistentFacadeNewBarrelPublicationEntry> newEntries =
                new ArrayList<>(execution.replacementBarrels().size());
        final boolean[] buildMandatoryLocalLexicons = execution.buildMandatoryLocalLexicons();
        int persistentIndex = 0;
        int replacementIndex = 0;
        for (final ResidentPublishedBarrel barrel : execution.targetBarrels()) {
            final ResidentIndexedBarrel indexedBarrel = barrel.indexedBarrel();
            if (indexedBarrel.barrelId() < persistentState.nextBarrelId()) {
                while (persistentIndex < persistentBarrels.size()
                        && persistentBarrels.get(persistentIndex).barrelId() < indexedBarrel.barrelId()) {
                    persistentIndex++;
                }
                if (persistentIndex >= persistentBarrels.size()) {
                    throw new ManifestCommitException("Persistent reorganization retained an unknown barrel.");
                }
                final ResidentPersistentFacadeBarrel persistentBarrel = persistentBarrels.get(persistentIndex);
                if (persistentBarrel.barrelId() != indexedBarrel.barrelId()
                        || persistentBarrel.barrelGeneration() != indexedBarrel.barrelGeneration()) {
                    throw new ManifestCommitException(
                            "Persistent reorganization retained barrel metadata is missing or stale.");
                }
                existingEntries.add(new ResidentPersistentFacadePublicationEntry(
                        persistentBarrel.barrelId(),
                        persistentBarrel.barrelGeneration(),
                        this.persistentStorageDirectory.resolve(persistentBarrel.barrelFileName()),
                        barrel.liveDocs()));
                persistentIndex++;
            } else {
                newEntries.add(new ResidentPersistentFacadeNewBarrelPublicationEntry(
                        indexedBarrel.barrelId(),
                        indexedBarrel.barrelGeneration(),
                        indexedBarrel.postingIndex(),
                        barrel.liveDocs(),
                        buildMandatoryLocalLexicons[replacementIndex]));
                replacementIndex++;
            }
        }
        if (replacementIndex != execution.replacementBarrels().size()) {
            throw new ManifestCommitException("Persistent reorganization replacement metadata is incomplete.");
        }
        return new PersistentPublicationEntries(List.copyOf(existingEntries), List.copyOf(newEntries));
    }

    private PersistentPublicationEntries persistentTransactionMergePublicationEntries(
            final ResidentPersistentFacadeState persistentState,
            final TransactionMergeExecution execution) {
        final List<ResidentPersistentFacadeBarrel> persistentBarrels = persistentState.activeBarrels();
        final ArrayList<ResidentPersistentFacadePublicationEntry> existingEntries =
                new ArrayList<>(execution.targetBarrels().size());
        final ArrayList<ResidentPersistentFacadeNewBarrelPublicationEntry> newEntries =
                new ArrayList<>(execution.replacementBarrels().size());
        final boolean[] buildMandatoryLocalLexicons = execution.buildMandatoryLocalLexicons();
        int persistentIndex = 0;
        int replacementIndex = 0;
        for (final ResidentPublishedBarrel barrel : execution.targetBarrels()) {
            final ResidentIndexedBarrel indexedBarrel = barrel.indexedBarrel();
            if (indexedBarrel.barrelId() < persistentState.nextBarrelId()) {
                while (persistentIndex < persistentBarrels.size()
                        && persistentBarrels.get(persistentIndex).barrelId() < indexedBarrel.barrelId()) {
                    persistentIndex++;
                }
                if (persistentIndex >= persistentBarrels.size()) {
                    throw new ManifestCommitException("Persistent E3e transaction retained an unknown barrel.");
                }
                final ResidentPersistentFacadeBarrel persistentBarrel = persistentBarrels.get(persistentIndex);
                if (persistentBarrel.barrelId() != indexedBarrel.barrelId()
                        || persistentBarrel.barrelGeneration() != indexedBarrel.barrelGeneration()) {
                    throw new ManifestCommitException(
                            "Persistent E3e transaction retained barrel metadata is missing or stale.");
                }
                existingEntries.add(new ResidentPersistentFacadePublicationEntry(
                        persistentBarrel.barrelId(),
                        persistentBarrel.barrelGeneration(),
                        this.persistentStorageDirectory.resolve(persistentBarrel.barrelFileName()),
                        barrel.liveDocs()));
                persistentIndex++;
            } else {
                newEntries.add(new ResidentPersistentFacadeNewBarrelPublicationEntry(
                        indexedBarrel.barrelId(),
                        indexedBarrel.barrelGeneration(),
                        indexedBarrel.postingIndex(),
                        barrel.liveDocs(),
                        buildMandatoryLocalLexicons[replacementIndex]));
                replacementIndex++;
            }
        }
        if (replacementIndex != execution.replacementBarrels().size()) {
            throw new ManifestCommitException("Persistent E3e transaction replacement metadata is incomplete.");
        }
        return new PersistentPublicationEntries(List.copyOf(existingEntries), List.copyOf(newEntries));
    }

    private IndexingResult applyPersistentMutations(
            final List<DocumentMutation> mutations,
            final ResidentPlannerEventOperation eventOperation) {
        Objects.requireNonNull(eventOperation, "eventOperation");
        if (eventOperation.eventType() == ResidentPlannerEventType.POST_PUBLICATION_REACTIVE_EVENT) {
            this.lastDocumentKeyTransactionDiagnostics.set(null);
        }
        if (eventOperation == ResidentPlannerEventOperation.APPLY_MUTATIONS_ADD_ONLY) {
            return applyPersistentAddMutations(mutations);
        }
        if (eventOperation == ResidentPlannerEventOperation.APPLY_MUTATIONS_DELETE_ONLY) {
            final ResidentManifestState baseState = this.currentState.get();
            final ArrayList<Query> deleteQueries = new ArrayList<>(mutations.size());
            for (final DocumentMutation mutation : mutations) {
                if (mutation instanceof DeleteByQuery deleteByQuery) {
                    deleteQueries.add(deleteByQuery.query());
                } else {
                    throw new IllegalArgumentException("Delete-only path received non-delete mutation.");
                }
            }
            final ResidentDocumentKeyTransactionPublication publication =
                    executePersistentQueryTransaction(
                            baseState,
                            List.copyOf(deleteQueries),
                            List.of(),
                            ResidentPlannerEventOperation.APPLY_MUTATIONS_DELETE_ONLY);
            final MutationPlan plan = publication.plan();
            return new IndexingResult(0L, plan.deletedDocuments(), plan.affectedBarrels());
        }
        final ResidentManifestState baseState = this.currentState.get();
        final MutationPlan plan = buildMutationPlan(baseState, mutations);
        if (!plan.changed()) {
            this.lastDocumentKeyTransactionDiagnostics.set(null);
            return new IndexingResult(0L, 0L, 0);
        }
        publishPersistentOrderedMutation(baseState, plan);
        this.lastDocumentKeyTransactionDiagnostics.set(null);
        return new IndexingResult(plan.addedDocuments(), plan.deletedDocuments(), plan.affectedBarrels());
    }

    private IndexingResult applyPersistentAddMutations(final List<DocumentMutation> mutations) {
        this.lastDocumentKeyTransactionDiagnostics.set(null);
        final ArrayList<DocumentInput> documents = new ArrayList<>(mutations.size());
        for (final DocumentMutation mutation : mutations) {
            switch (mutation) {
                case AddDocument addDocument -> documents.add(addDocument.document());
                case DeleteByQuery ignored -> throw new IllegalArgumentException("Add-only path received delete.");
                case UpdateDocument ignored -> throw new IllegalArgumentException("Add-only path received update.");
            }
        }
        if (documents.isEmpty()) {
            this.lastDocumentKeyTransactionDiagnostics.set(null);
            return new IndexingResult(0L, 0L, 0);
        }
        if (!this.useAddMutationBuffering) {
            return applyPersistentAddMutationsWithoutBuffering(documents);
        }
        return applyPersistentAddMutationsWithBuffering(documents);
    }

    private IndexingResult applyPersistentAddMutationsWithBuffering(final List<DocumentInput> documents) {
        final ResidentManifestState baseState = this.currentState.get();
        final ArrayList<ResidentPublishedBarrel> workingBarrels = new ArrayList<>(baseState.barrels());
        final ArrayList<ResidentPublishedBarrel> addedBarrels = new ArrayList<>(Math.max(1, documents.size()));
        final long nextBarrelId = addDocuments(
                workingBarrels,
                addedBarrels,
                baseState.nextBarrelId(),
                documents);
        final MutationPlan plan = new MutationPlan(
                List.copyOf(workingBarrels),
                nextBarrelId,
                documents.size(),
                0L,
                affectedBarrels(baseState.barrels(), workingBarrels, addedBarrels.size()));
        if (!plan.changed()) {
            this.lastDocumentKeyTransactionDiagnostics.set(null);
            return new IndexingResult(0L, 0L, 0);
        }
        publishPersistentOrderedMutation(baseState, plan);
        this.lastDocumentKeyTransactionDiagnostics.set(null);
        return new IndexingResult(plan.addedDocuments(), plan.deletedDocuments(), plan.barrels().size());
    }

    private IndexingResult applyPersistentAddMutationsWithoutBuffering(final List<DocumentInput> documents) {
        final ResidentManifestState baseState = this.currentState.get();
        final ArrayList<ResidentPublishedBarrel> workingBarrels = new ArrayList<>(baseState.barrels());
        final ArrayList<ResidentPublishedBarrel> addedBarrels = new ArrayList<>(Math.max(1, documents.size()));
        long nextBarrelId = baseState.nextBarrelId();
        for (final DocumentInput document : documents) {
            nextBarrelId = addDocument(workingBarrels, addedBarrels, nextBarrelId, document);
        }
        final MutationPlan plan = new MutationPlan(
                List.copyOf(workingBarrels),
                nextBarrelId,
                documents.size(),
                0L,
                affectedBarrels(baseState.barrels(), workingBarrels, addedBarrels.size()));
        if (!plan.changed()) {
            this.lastDocumentKeyTransactionDiagnostics.set(null);
            return new IndexingResult(0L, 0L, 0);
        }
        publishPersistentOrderedMutation(baseState, plan);
        this.lastDocumentKeyTransactionDiagnostics.set(null);
        return new IndexingResult(plan.addedDocuments(), plan.deletedDocuments(), plan.barrels().size());
    }

    private void publishPersistentOrderedMutation(
            final ResidentManifestState baseState,
            final MutationPlan plan) {
        final ResidentPersistentFacadeState basePersistentState =
                Objects.requireNonNull(this.persistentFacadeState.get(), "persistentFacadeState");
        if (baseState.generation().value() != basePersistentState.manifestGeneration()) {
            throw new ManifestCommitException("Persistent ordered mutation publication heap state is stale.");
        }
        final PersistentPublicationEntries publicationEntries =
                persistentPublicationEntries(basePersistentState, plan.barrels(), Math.toIntExact(plan.addedDocuments()));
        try {
            final ResidentPersistentFacadeState publishedState = ResidentPersistentFacadeBridge.publishOrderedMutation(
                    this.persistentStorageDirectory,
                    basePersistentState.manifestGeneration(),
                    plan.nextBarrelId(),
                    publicationEntries.existingEntries(),
                    publicationEntries.newEntries(),
                    this.persistentResourceBounds,
                    this.persistentCompatibilityMetadata,
                    this.persistentFaultInjector,
                    this.documentKeyIndexBuildPolicy,
                    this.g5DocIdCodecProfile,
                    this.skipDirectoryProfile,
                    this.g5PositionProfile);
            final ResidentManifestState manifestState = prepareCandidateFiltersAfterPublication(
                    toManifestState(this.schemaSnapshot, publishedState, this.persistentStorageDirectory,
                            this.persistentResourceBounds));
            // Ordered persistent batches become visible only after durable publication validates.
            this.persistentFacadeState.set(publishedState);
            replaceCurrentState(manifestState);
        } catch (final IOException exception) {
            failClosedIfCurrentMayHaveAdvanced(exception);
            throw new ManifestCommitException("Persistent ordered mutation publication failed.", exception);
        }
    }

    private void publishPersistentLiveDocsOnly(
            final ResidentManifestState baseState,
            final List<ResidentPublishedBarrel> barrels) {
        final ResidentPersistentFacadeState basePersistentState =
                Objects.requireNonNull(this.persistentFacadeState.get(), "persistentFacadeState");
        if (baseState.generation().value() != basePersistentState.manifestGeneration()) {
            throw new ManifestCommitException("Persistent delete publication heap state is stale.");
        }
        final PersistentPublicationEntries publicationEntries =
                persistentPublicationEntries(basePersistentState, barrels, 0);
        if (!publicationEntries.newEntries().isEmpty()) {
            throw new ManifestCommitException("Persistent delete publication cannot include new barrels.");
        }
        try {
            final ResidentPersistentFacadeState publishedState = ResidentPersistentFacadeBridge.publishLiveDocsOnly(
                    this.persistentStorageDirectory,
                    basePersistentState.manifestGeneration(),
                    publicationEntries.existingEntries(),
                    this.persistentResourceBounds,
                    this.persistentCompatibilityMetadata,
                    this.persistentFaultInjector);
            final ResidentManifestState manifestState = prepareCandidateFiltersAfterPublication(
                    toManifestState(this.schemaSnapshot, publishedState, this.persistentStorageDirectory,
                            this.persistentResourceBounds));
            // Delete mutates only liveDocs; heap-visible state changes after durable publication validates.
            this.persistentFacadeState.set(publishedState);
            replaceCurrentState(manifestState);
        } catch (final IOException exception) {
            failClosedIfCurrentMayHaveAdvanced(exception);
            throw new ManifestCommitException("Persistent delete publication failed.", exception);
        }
    }

    private void failClosedIfCurrentMayHaveAdvanced(final Throwable failure) {
        if (ResidentPersistentFacadeBridge.currentMayHaveAdvanced(failure)) {
            this.closed.set(true);
        }
    }

    private static boolean persistentMutationLifecycleEligible(final ResidentPlannerEventOperation eventOperation) {
        return eventOperation.eventType() == ResidentPlannerEventType.POST_PUBLICATION_REACTIVE_EVENT;
    }

    private static ResidentPlannerEventOperation postPublicationEventOperation(
            final ResidentPlannerEventOperation eventOperation) {
        if (eventOperation == ResidentPlannerEventOperation.APPLY_MUTATIONS_DELETE_ONLY) {
            return ResidentPlannerEventOperation.VOLATILE_DELETE_MUTATION;
        }
        return eventOperation;
    }

    private static ResidentDynamizationTrigger mutationTrigger(final ResidentPlannerEventOperation eventOperation) {
        if (eventOperation == ResidentPlannerEventOperation.APPLY_MUTATIONS_ADD_ONLY) {
            return ResidentDynamizationTrigger.ON_NEW_BARREL;
        }
        if (eventOperation == ResidentPlannerEventOperation.APPLY_MUTATIONS_DELETE_ONLY
                || eventOperation == ResidentPlannerEventOperation.VOLATILE_DELETE_MUTATION) {
            return ResidentDynamizationTrigger.ON_DELETED_DOCUMENT_SET;
        }
        return ResidentDynamizationTrigger.ON_UPDATED_DOCUMENT_SET;
    }

    private PersistentPublicationEntries persistentPublicationEntries(
            final ResidentPersistentFacadeState persistentState,
            final List<ResidentPublishedBarrel> barrels,
            final int newEntryCapacity) {
        final List<ResidentPersistentFacadeBarrel> persistentBarrels = persistentState.activeBarrels();
        final ArrayList<ResidentPersistentFacadePublicationEntry> existingEntries =
                new ArrayList<>(persistentBarrels.size());
        final ArrayList<ResidentPersistentFacadeNewBarrelPublicationEntry> newEntries =
                new ArrayList<>(newEntryCapacity);
        int persistentIndex = 0;
        for (final ResidentPublishedBarrel barrel : barrels) {
            final ResidentIndexedBarrel indexedBarrel = barrel.indexedBarrel();
            if (indexedBarrel.barrelId() < persistentState.nextBarrelId()) {
                if (persistentIndex >= persistentBarrels.size()) {
                    throw new ManifestCommitException("Persistent publication has more old barrels than CURRENT.");
                }
                final ResidentPersistentFacadeBarrel persistentBarrel = persistentBarrels.get(persistentIndex);
                if (persistentBarrel.barrelId() != indexedBarrel.barrelId()) {
                    throw new ManifestCommitException(
                            "Persistent publication active barrel metadata is missing or out of order.");
                }
                if (persistentBarrel.barrelGeneration() != indexedBarrel.barrelGeneration()) {
                    throw new ManifestCommitException("Persistent publication barrel generation is stale.");
                }
                existingEntries.add(new ResidentPersistentFacadePublicationEntry(
                        persistentBarrel.barrelId(),
                        persistentBarrel.barrelGeneration(),
                        this.persistentStorageDirectory.resolve(persistentBarrel.barrelFileName()),
                        barrel.liveDocs()));
                persistentIndex++;
            } else {
                newEntries.add(new ResidentPersistentFacadeNewBarrelPublicationEntry(
                        indexedBarrel.barrelId(),
                        indexedBarrel.barrelGeneration(),
                        indexedBarrel.postingIndex(),
                        barrel.liveDocs()));
            }
        }
        if (persistentIndex != persistentBarrels.size()) {
            throw new ManifestCommitException("Persistent publication omitted active barrel metadata from CURRENT.");
        }
        return new PersistentPublicationEntries(List.copyOf(existingEntries), List.copyOf(newEntries));
    }

    private MutationPlan buildMutationPlan(
            final ResidentManifestState baseState,
            final List<DocumentMutation> mutations) {
        final ResidentDeleteEnumerator deleteEnumerator = new ResidentDeleteEnumerator(this.batchSize);
        final ArrayList<ResidentPublishedBarrel> workingBarrels = new ArrayList<>(baseState.barrels());
        final ArrayList<ResidentPublishedBarrel> addedBarrels = new ArrayList<>(mutations.size());
        long deletedDocuments = 0L;
        long addedDocuments = 0L;
        long nextBarrelId = baseState.nextBarrelId();
        for (DocumentMutation mutation : mutations) {
            switch (mutation) {
                case AddDocument addDocument -> {
                    nextBarrelId = addDocument(workingBarrels, addedBarrels, nextBarrelId, addDocument.document());
                    addedDocuments++;
                }
                case DeleteByQuery deleteByQuery -> deletedDocuments += deleteFromWorkingBarrels(
                        workingBarrels,
                        deleteEnumerator,
                        deleteByQuery.query());
                case UpdateDocument updateDocument -> {
                    deletedDocuments += deleteFromWorkingBarrels(
                            workingBarrels,
                            deleteEnumerator,
                            updateDocument.deleteQuery());
                    nextBarrelId = addDocument(workingBarrels, addedBarrels, nextBarrelId, updateDocument.replacement());
                    addedDocuments++;
                }
            }
        }

        return new MutationPlan(
                List.copyOf(workingBarrels),
                nextBarrelId,
                addedDocuments,
                deletedDocuments,
                affectedBarrels(baseState.barrels(), workingBarrels, addedBarrels.size()));
    }

    private DeletePlan buildDeletePlan(final ResidentManifestState baseState, final Query query) {
        final ResidentDeleteEnumerator deleteEnumerator = new ResidentDeleteEnumerator(this.batchSize);
        final ArrayList<ResidentPublishedBarrel> workingBarrels = new ArrayList<>(baseState.barrels());
        final long deletedDocuments = deleteFromWorkingBarrels(workingBarrels, deleteEnumerator, query);
        if (deletedDocuments == 0L) {
            return new DeletePlan(baseState.barrels(), 0L);
        }
        return new DeletePlan(List.copyOf(workingBarrels), deletedDocuments);
    }

    private long deleteFromWorkingBarrels(
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final ResidentDeleteEnumerator deleteEnumerator,
            final Query query) {
        long deletedDocuments = 0L;
        for (int index = 0; index < workingBarrels.size(); index++) {
            final DeleteTarget target =
                    deleteTarget(workingBarrels.get(index), this.persistentResourceBounds, this.persistentMode);
            deletedDocuments += deleteEnumerator.delete(query, target.barrel(), target);
            if (target.changed()) {
                workingBarrels.set(index, workingBarrels.get(index).withLiveDocs(target.freeze()));
            }
        }
        return deletedDocuments;
    }

    private long addDocument(
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final ArrayList<ResidentPublishedBarrel> addedBarrels,
            final long nextBarrelId,
            final DocumentInput document) {
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                this.projectionPlan,
                this.termHashFunction,
                this.ingestProfile);
        final PreparedIngestDocument preparedDocument = compiler.compile(document);
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(this.barrelConfig);
        final BarrelAddResult result = assembler.tryAdd(preparedDocument);
        if (result.status() != BarrelAddStatus.ADDED) {
            throw new IllegalArgumentException("Document exceeds resident barrel capacity.");
        }
        final ResidentPublishedBarrel barrel = publishAssembler(nextBarrelId, assembler);
        workingBarrels.add(barrel);
        addedBarrels.add(barrel);
        return nextBarrelId + 1L;
    }

    private long addDocuments(
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final ArrayList<ResidentPublishedBarrel> addedBarrels,
            final long firstBarrelId,
            final List<DocumentInput> documents) {
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                this.projectionPlan,
                this.termHashFunction,
                this.ingestProfile);
        ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(this.barrelConfig);
        long nextBarrelId = firstBarrelId;
        for (final DocumentInput document : documents) {
            final PreparedIngestDocument preparedDocument = compiler.compile(document);
            BarrelAddResult result = assembler.tryAdd(preparedDocument);
            if (result.status() == BarrelAddStatus.ADDED) {
                continue;
            }
            if (assembler.localDocumentCount() == 0) {
                throw new IllegalArgumentException("Document exceeds resident barrel capacity.");
            }
            final ResidentPublishedBarrel barrel = publishAssembler(nextBarrelId, assembler);
            workingBarrels.add(barrel);
            addedBarrels.add(barrel);
            nextBarrelId++;
            assembler = newResidentBarrelAssembler();
            result = assembler.tryAdd(preparedDocument);
            if (result.status() != BarrelAddStatus.ADDED) {
                throw new IllegalArgumentException("Document exceeds resident barrel capacity.");
            }
        }
        if (assembler.localDocumentCount() > 0) {
            final ResidentPublishedBarrel barrel = publishAssembler(nextBarrelId, assembler);
            workingBarrels.add(barrel);
            addedBarrels.add(barrel);
            nextBarrelId++;
        }
        return nextBarrelId;
    }

    private long addDocumentsInConfiguredMode(
            final ArrayList<ResidentPublishedBarrel> workingBarrels,
            final ArrayList<ResidentPublishedBarrel> addedBarrels,
            final long firstBarrelId,
            final List<DocumentInput> documents) {
        if (this.useAddMutationBuffering) {
            return addDocuments(workingBarrels, addedBarrels, firstBarrelId, documents);
        }
        long nextBarrelId = firstBarrelId;
        for (final DocumentInput document : documents) {
            nextBarrelId = addDocument(workingBarrels, addedBarrels, nextBarrelId, document);
        }
        return nextBarrelId;
    }

    private ResidentBarrelAssembler newResidentBarrelAssembler() {
        return new ResidentBarrelAssembler(this.barrelConfig);
    }

    private static DeleteTarget deleteTarget(
            final ResidentPublishedBarrel barrel,
            final ResidentPersistentResourceBounds bounds,
            final boolean sparseEnabled) {
        return new DeleteTarget(barrel, bounds, sparseEnabled);
    }

    private ResidentPublishedBarrel publishAssembler(
            final long barrelId,
            final ResidentBarrelAssembler assembler) {
        final ResidentBarrel barrel = assembler.seal();
        final ResidentIndexedBarrel indexedBarrel =
                new ResidentIndexedBarrel(barrelId, barrelId, barrel, this.schemaSnapshot);
        return new ResidentPublishedBarrel(indexedBarrel, new ResidentAllLiveDocs(barrel.localDocumentCount()));
    }

    private void publish(
            final ResidentManifestState baseState,
            final List<ResidentPublishedBarrel> barrels,
            final long nextBarrelId) {
        final long nextGeneration = baseState.generation().value() + 1L;
        if (nextGeneration <= baseState.generation().value()) {
            throw new ManifestCommitException("Manifest generation overflow.");
        }
        replaceCurrentState(new ResidentManifestState(
                new ManifestGeneration(nextGeneration),
                this.schemaSnapshot,
                barrels,
                nextBarrelId));
    }

    private void ensureNotClosed() {
        if (this.closed.get()) {
            throw new IllegalStateException("Resident tanker kernel is closed.");
        }
    }

    private static ResidentPersistentFacadeState openPersistentState(
            final Path storageDirectory,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata) throws IOException {
        if (!Files.exists(storageDirectory)) {
            Files.createDirectories(storageDirectory);
            return initializeEmptyPersistentState(storageDirectory, bounds, compatibilityMetadata);
        }
        if (!Files.isDirectory(storageDirectory)) {
            throw new IOException("Persistent storage path is not a directory.");
        }
        final Path current = storageDirectory.resolve("CURRENT");
        if (Files.exists(current)) {
            return ResidentPersistentFacadeBridge.reopen(storageDirectory, bounds, compatibilityMetadata);
        }
        if (isDirectoryEmpty(storageDirectory)) {
            return initializeEmptyPersistentState(storageDirectory, bounds, compatibilityMetadata);
        }
        throw new CorruptBarrelException("Persistent storage directory is non-empty but CURRENT is missing.");
    }

    private static ResidentPersistentFacadeState initializeEmptyPersistentState(
            final Path storageDirectory,
            final ResidentPersistentResourceBounds bounds,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata) throws IOException {
        return ResidentPersistentFacadeBridge.publish(
                storageDirectory,
                0L,
                -1L,
                0L,
                List.of(),
                bounds,
                compatibilityMetadata);
    }

    private static boolean isDirectoryEmpty(final Path storageDirectory) throws IOException {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(storageDirectory)) {
            for (final Path path : stream) {
                if (!PERSISTENT_WRITE_LOCK_FILE_NAME.equals(path.getFileName().toString())) {
                    return false;
                }
            }
            return true;
        }
    }

    private static ResidentManifestState toManifestState(
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentFacadeState persistentState,
            final Path storageDirectory,
            final ResidentPersistentResourceBounds bounds) {
        final ArrayList<ResidentPublishedBarrel> barrels =
                new ArrayList<>(persistentState.activeBarrels().size());
        for (final ResidentPersistentFacadeBarrel barrel : persistentState.activeBarrels()) {
            barrels.add(toPublishedBarrel(barrel, storageDirectory, bounds, schemaSnapshot));
        }
        return new ResidentManifestState(
                new ManifestGeneration(persistentState.manifestGeneration()),
                schemaSnapshot,
                List.copyOf(barrels),
                persistentState.nextBarrelId());
    }

    private ResidentManifestState prepareCandidateFiltersAfterPublication(final ResidentManifestState state) {
        if (!candidateFiltersConfigured(this.documentMutationResolverProfile)) {
            return state;
        }
        ResidentManifestState loaded = loadExistingCandidateFilters(
                this.persistentStorageDirectory,
                this.persistentResourceBounds,
                this.documentMutationResolverProfile,
                state);
        if (!Objects.equals(loaded, state)) {
            state.retire();
        }
        if (this.documentMutationResolverProfile.candidateFilterPolicy()
                == DocumentKeyCandidateFilterPolicy.STATIC_EAGER) {
            final ResidentManifestState built = buildMissingCandidateFilters(
                    this.persistentStorageDirectory,
                    this.documentMutationResolverProfile,
                    loaded);
            if (!Objects.equals(built, loaded)) {
                loaded.retire();
            }
            loaded = built;
        }
        return loaded;
    }

    private static ResidentManifestState loadExistingCandidateFilters(
            final Path storageDirectory,
            final ResidentPersistentResourceBounds bounds,
            final DocumentMutationResolverProfile profile,
            final ResidentManifestState state) {
        final ArrayList<ResidentPublishedBarrel> barrels = new ArrayList<>(state.barrels().size());
        boolean changed = false;
        for (final ResidentPublishedBarrel barrel : state.barrels()) {
            if (!barrel.indexedBarrel().identityIndex().hasKeys()
                    || barrel.indexedBarrel().documentKeyCandidateFilter() != null
                    || barrel.indexedBarrel().documentKeyCandidateFilterRejected()) {
                barrels.add(barrel);
                continue;
            }
            try {
                final ResidentDocumentKeyCandidateFilter filter =
                        ResidentPersistentFacadeBridge.readDocumentKeyCandidateFilterIfPresent(
                                storageDirectory,
                                barrel.indexedBarrel().barrelId(),
                                barrel.indexedBarrel().barrelGeneration(),
                                barrel.indexedBarrel().identityIndex(),
                                profile.identityPolicy().keyPolicyId(),
                                bounds);
                if (filter == null) {
                    barrels.add(barrel);
                } else {
                    barrels.add(barrel.withDocumentKeyCandidateFilter(filter));
                    changed = true;
                }
            } catch (final IOException | CorruptBarrelException | IllegalArgumentException | ArithmeticException
                    exception) {
                logCandidateFilterWarning("Ignoring invalid document-key candidate filter.", exception);
                barrels.add(barrel.withRejectedDocumentKeyCandidateFilter());
                changed = true;
            }
        }
        if (!changed) {
            return state;
        }
        return new ResidentManifestState(state.generation(), state.schemaSnapshot(), List.copyOf(barrels),
                state.nextBarrelId());
    }

    private static ResidentManifestState buildMissingCandidateFilters(
            final Path storageDirectory,
            final DocumentMutationResolverProfile profile,
            final ResidentManifestState state) {
        final ArrayList<ResidentPublishedBarrel> barrels = new ArrayList<>(state.barrels().size());
        boolean changed = false;
        for (final ResidentPublishedBarrel barrel : state.barrels()) {
            if (!barrel.indexedBarrel().identityIndex().hasKeys()
                    || barrel.indexedBarrel().documentKeyCandidateFilter() != null
                    || barrel.indexedBarrel().documentKeyCandidateFilterRejected()) {
                barrels.add(barrel);
                continue;
            }
            final ResidentDocumentKeyCandidateFilter filter = ResidentDocumentKeyCandidateFilter.fromIdentity(
                    barrel.indexedBarrel().barrelId(),
                    barrel.indexedBarrel().barrelGeneration(),
                    barrel.indexedBarrel().identityIndex(),
                    profile.identityPolicy().keyPolicyId());
            if (!filter.validatesIdentity(barrel.indexedBarrel().identityIndex())) {
                barrels.add(barrel);
                continue;
            }
            if (storageDirectory != null) {
                try {
                    ResidentPersistentFacadeBridge.writeDocumentKeyCandidateFilter(storageDirectory, filter);
                } catch (final IOException exception) {
                    logCandidateFilterWarning("Unable to persist document-key candidate filter.", exception);
                }
            }
            barrels.add(barrel.withDocumentKeyCandidateFilter(filter));
            changed = true;
        }
        if (!changed) {
            return state;
        }
        return new ResidentManifestState(state.generation(), state.schemaSnapshot(), List.copyOf(barrels),
                state.nextBarrelId());
    }

    private static boolean candidateFiltersConfigured(final DocumentMutationResolverProfile profile) {
        return profile.containsStrategy(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP)
                && profile.candidateFilterType() == DocumentKeyCandidateFilterType.BLOCKED_BLOOM
                && profile.candidateFilterPolicy() != DocumentKeyCandidateFilterPolicy.STATIC_NONE;
    }

    private static void logCandidateFilterWarning(final String message, final Exception exception) {
        if (LOGGER.isLoggable(Level.WARNING)) {
            LOGGER.log(Level.WARNING, message, exception);
        }
    }

    private static ResidentPublishedBarrel toPublishedBarrel(
            final ResidentPersistentFacadeBarrel barrel,
            final Path storageDirectory,
            final ResidentPersistentResourceBounds bounds,
            final SchemaSnapshot schemaSnapshot) {
        final ResidentPersistentLocalLexiconBinding localLexiconBinding =
                ResidentPersistentLocalLexiconBinding.fromFacadeBarrel(storageDirectory, barrel, bounds);
        final ResidentIndexedBarrel indexedBarrel = new ResidentIndexedBarrel(
                barrel.barrelId(),
                barrel.barrelGeneration(),
                barrel.postingIndex(),
                barrel.maxDoc(),
                barrel.fileSet(),
                barrel.documentKeyLookupIndex(),
                null,
                localLexiconBinding,
                barrel.postingIndex().hasExternalPositionReferences()
                        ? barrel.externalPositionRecordReaderFactory()
                        : null,
                schemaSnapshot,
                barrel.positionalEvidenceDiagnostics());
        return new ResidentPublishedBarrel(indexedBarrel, barrel.liveDocs());
    }

    private static int affectedBarrels(
            final List<ResidentPublishedBarrel> baseBarrels,
            final List<ResidentPublishedBarrel> workingBarrels,
            final int addedBarrels) {
        int affected = addedBarrels;
        final int baseSize = baseBarrels.size();
        final IdentityHashMap<ResidentPublishedBarrel, Boolean> workingIdentity = new IdentityHashMap<>(baseSize);
        for (int index = 0; index < baseSize; index++) {
            workingIdentity.put(workingBarrels.get(index), Boolean.TRUE);
        }
        for (int index = 0; index < baseSize; index++) {
            if (!workingIdentity.containsKey(baseBarrels.get(index))) {
                affected++;
            }
        }
        return affected;
    }

    private static final class DeleteTarget implements ResidentDeleteEnumerator.LocalDocIdSink {

        private final ResidentPublishedBarrel barrel;
        private final ResidentPendingDeleteAccumulator pendingDeletes;

        private DeleteTarget(
                final ResidentPublishedBarrel barrel,
                final ResidentPersistentResourceBounds bounds,
                final boolean sparseEnabled) {
            this.barrel = Objects.requireNonNull(barrel, "barrel");
            this.pendingDeletes = new ResidentPendingDeleteAccumulator(
                    barrel.liveDocs(),
                    bounds,
                    sparseEnabled);
        }

        @Override
        public boolean delete(final int localDocId) {
            return this.pendingDeletes.delete(localDocId);
        }

        private ResidentPublishedBarrel barrel() {
            return this.barrel;
        }

        private boolean changed() {
            return this.pendingDeletes.changed();
        }

        private LiveDocsView freeze() {
            return this.pendingDeletes.freeze();
        }
    }

    private static final class LiveQueryDeleteSink implements ResidentDeleteEnumerator.LocalDocIdSink {

        private ResidentPublishedBarrel baseBarrel;
        private DeleteTarget target;
        private long liveCandidateCount;
        private long duplicateCandidateCount;

        private void reset(final ResidentPublishedBarrel baseBarrel, final DeleteTarget target) {
            this.baseBarrel = Objects.requireNonNull(baseBarrel, "baseBarrel");
            this.target = Objects.requireNonNull(target, "target");
            this.liveCandidateCount = 0L;
            this.duplicateCandidateCount = 0L;
        }

        @Override
        public boolean delete(final int localDocId) {
            if (!this.baseBarrel.liveDocs().isLive(localDocId)) {
                return false;
            }
            this.liveCandidateCount++;
            final boolean deleted = this.target.delete(localDocId);
            if (!deleted) {
                this.duplicateCandidateCount++;
            }
            return deleted;
        }

        private long liveCandidateCount() {
            return this.liveCandidateCount;
        }

        private long duplicateCandidateCount() {
            return this.duplicateCandidateCount;
        }
    }

    private record DeletePlan(List<ResidentPublishedBarrel> barrels, long deletedDocuments) {
    }

    private record ValidatedDocumentKeyCandidates(int[] barrelIndexes, int[] localDocIds, int count) {

        private ValidatedDocumentKeyCandidates {
            Objects.requireNonNull(barrelIndexes, "barrelIndexes");
            Objects.requireNonNull(localDocIds, "localDocIds");
            if (barrelIndexes.length != localDocIds.length) {
                throw new IllegalArgumentException("barrelIndexes and localDocIds must have matching lengths.");
            }
            if (count < 0 || count > barrelIndexes.length) {
                throw new IllegalArgumentException("count is outside the validated candidate range.");
            }
        }

        private static ValidatedDocumentKeyCandidates empty() {
            return new ValidatedDocumentKeyCandidates(new int[0], new int[0], 0);
        }
    }

    private record CandidateValidation(int barrelIndex, boolean live) {
    }

    private record BulkDocumentKeyInputs(
            List<DocumentInput> documents,
            List<DocumentKey> keys,
            int unkeyedInputDocumentCount) {

        private BulkDocumentKeyInputs {
            documents = List.copyOf(Objects.requireNonNull(documents, "documents"));
            keys = List.copyOf(Objects.requireNonNull(keys, "keys"));
            if (unkeyedInputDocumentCount < 0) {
                throw new IllegalArgumentException(
                        "unkeyedInputDocumentCount must be non-negative: " + unkeyedInputDocumentCount);
            }
        }
    }

    private record BulkDocumentKeyDeleteSet(
            int[] barrelIndexes,
            int[] localDocIds,
            int count,
            int replacedKeyCount) {

        private BulkDocumentKeyDeleteSet {
            barrelIndexes = Objects.requireNonNull(barrelIndexes, "barrelIndexes");
            localDocIds = Objects.requireNonNull(localDocIds, "localDocIds");
            if (barrelIndexes.length != localDocIds.length) {
                throw new IllegalArgumentException("barrelIndexes and localDocIds must have matching lengths.");
            }
            if (count < 0 || count > barrelIndexes.length) {
                throw new IllegalArgumentException("count is outside the bulk delete-set range.");
            }
            if (replacedKeyCount < 0) {
                throw new IllegalArgumentException("replacedKeyCount must be non-negative: " + replacedKeyCount);
            }
        }

        private static BulkDocumentKeyDeleteSet empty() {
            return new BulkDocumentKeyDeleteSet(new int[0], new int[0], 0, 0);
        }

        private ValidatedDocumentKeyCandidates toValidatedCandidates() {
            return new ValidatedDocumentKeyCandidates(this.barrelIndexes, this.localDocIds, this.count);
        }
    }

    private record BulkDeleteApplication(long deletedDocuments, int affectedOldBarrels) {

        private BulkDeleteApplication {
            if (deletedDocuments < 0L) {
                throw new IllegalArgumentException("deletedDocuments must be non-negative: " + deletedDocuments);
            }
            if (affectedOldBarrels < 0) {
                throw new IllegalArgumentException("affectedOldBarrels must be non-negative: " + affectedOldBarrels);
            }
        }
    }

    private record QueryDeleteApplication(
            long deletedDocuments,
            long enumeratedQueryCandidates,
            long duplicateQueryCandidates,
            int affectedOldBarrels,
            long deleteQueryCount) {

        private QueryDeleteApplication {
            if (deletedDocuments < 0L) {
                throw new IllegalArgumentException("deletedDocuments must be non-negative: " + deletedDocuments);
            }
            if (enumeratedQueryCandidates < 0L) {
                throw new IllegalArgumentException(
                        "enumeratedQueryCandidates must be non-negative: " + enumeratedQueryCandidates);
            }
            if (duplicateQueryCandidates < 0L) {
                throw new IllegalArgumentException(
                        "duplicateQueryCandidates must be non-negative: " + duplicateQueryCandidates);
            }
            if (duplicateQueryCandidates > enumeratedQueryCandidates) {
                throw new IllegalArgumentException("duplicateQueryCandidates cannot exceed enumeratedQueryCandidates.");
            }
            if (affectedOldBarrels < 0) {
                throw new IllegalArgumentException("affectedOldBarrels must be non-negative: " + affectedOldBarrels);
            }
            if (deleteQueryCount < 0L) {
                throw new IllegalArgumentException("deleteQueryCount must be non-negative: " + deleteQueryCount);
            }
        }
    }

    private record CandidateFilterMaterialization(
            ResidentDocumentKeyCandidateFilter filter,
            boolean built,
            boolean lazyBuilt,
            boolean adaptiveDecision,
            DocumentKeyCandidateFilterDecision decision) {

        private CandidateFilterMaterialization {
            decision = Objects.requireNonNull(decision, "decision");
        }

        private static CandidateFilterMaterialization none() {
            return new CandidateFilterMaterialization(
                    null,
                    false,
                    false,
                    false,
                    DocumentKeyCandidateFilterDecision.NONE);
        }

        private static CandidateFilterMaterialization adaptiveNone() {
            return new CandidateFilterMaterialization(
                    null,
                    false,
                    false,
                    true,
                    DocumentKeyCandidateFilterDecision.NONE);
        }
    }

    private record MutationPlan(
            List<ResidentPublishedBarrel> barrels,
            long nextBarrelId,
            long addedDocuments,
            long deletedDocuments,
            int affectedBarrels) {

        private boolean changed() {
            return this.addedDocuments > 0L || this.deletedDocuments > 0L;
        }
    }

    private record ResidentDocumentKeyTransactionPublication(
            MutationPlan plan,
            int liveDocsOnlyBarrelCount,
            int adoptedGhostCount,
            int emittedBarrelCount,
            int consumedActiveBarrelCount) {

        private ResidentDocumentKeyTransactionPublication {
            plan = Objects.requireNonNull(plan, "plan");
            if (liveDocsOnlyBarrelCount < 0
                    || adoptedGhostCount < 0
                    || emittedBarrelCount < 0
                    || consumedActiveBarrelCount < 0) {
                throw new IllegalArgumentException("Transaction publication counts must be non-negative.");
            }
        }
    }

    private record PersistentPublicationEntries(
            List<ResidentPersistentFacadePublicationEntry> existingEntries,
            List<ResidentPersistentFacadeNewBarrelPublicationEntry> newEntries) {

        private PersistentPublicationEntries {
            existingEntries = List.copyOf(Objects.requireNonNull(existingEntries, "existingEntries"));
            newEntries = List.copyOf(Objects.requireNonNull(newEntries, "newEntries"));
        }
    }

    private record ReplacementExecution(
            List<ResidentPublishedBarrel> targetBarrels,
            ResidentPublishedBarrel replacementBarrel,
            long nextBarrelId,
            int retiredBarrelCount) {

        private ReplacementExecution {
            targetBarrels = List.copyOf(Objects.requireNonNull(targetBarrels, "targetBarrels"));
            if (retiredBarrelCount <= 0) {
                throw new IllegalArgumentException("retiredBarrelCount must be positive: " + retiredBarrelCount);
            }
        }
    }

    private record TransactionMergeExecution(
            List<ResidentPublishedBarrel> targetBarrels,
            List<ResidentPublishedBarrel> replacementBarrels,
            boolean[] buildMandatoryLocalLexicons,
            long nextBarrelId,
            int retainedActiveBarrelCount,
            int liveDocsOnlyBarrelCount,
            int adoptedGhostCount,
            int emittedBarrelCount,
            int consumedActiveBarrelCount,
            int affectedBarrelCount,
            boolean hasMergeGroup,
            boolean replacementPublicationRequired) {

        private TransactionMergeExecution {
            targetBarrels = List.copyOf(Objects.requireNonNull(targetBarrels, "targetBarrels"));
            replacementBarrels = List.copyOf(Objects.requireNonNull(replacementBarrels, "replacementBarrels"));
            buildMandatoryLocalLexicons =
                    Objects.requireNonNull(buildMandatoryLocalLexicons, "buildMandatoryLocalLexicons").clone();
            if (buildMandatoryLocalLexicons.length != replacementBarrels.size()) {
                throw new IllegalArgumentException("Mandatory lexicon flags must match transaction new barrels.");
            }
            if (nextBarrelId < 0L || retainedActiveBarrelCount < 0 || liveDocsOnlyBarrelCount < 0
                    || adoptedGhostCount < 0 || emittedBarrelCount < 0 || consumedActiveBarrelCount < 0
                    || affectedBarrelCount < 0) {
                throw new IllegalArgumentException("Transaction merge execution values must be non-negative.");
            }
        }

        private static TransactionMergeExecution noChange(
                final List<ResidentPublishedBarrel> targetBarrels,
                final long nextBarrelId) {
            return new TransactionMergeExecution(
                    targetBarrels,
                    List.of(),
                    new boolean[0],
                    nextBarrelId,
                    targetBarrels.size(),
                    0,
                    0,
                    0,
                    0,
                    0,
                    false,
                    false);
        }

        private static TransactionMergeExecution adoptOrLiveDocsOnly(
                final List<ResidentPublishedBarrel> targetBarrels,
                final List<ResidentPublishedBarrel> publicationNewBarrels,
                final long nextBarrelId,
                final int retainedActiveBarrelCount,
                final int discardedZeroLiveActiveCount,
                final int liveDocsOnlyBarrelCount,
                final int adoptedGhostCount) {
            return new TransactionMergeExecution(
                    targetBarrels,
                    publicationNewBarrels,
                    new boolean[publicationNewBarrels.size()],
                    nextBarrelId,
                    retainedActiveBarrelCount,
                    liveDocsOnlyBarrelCount,
                    adoptedGhostCount,
                    adoptedGhostCount,
                    0,
                    Math.addExact(
                            Math.addExact(discardedZeroLiveActiveCount, liveDocsOnlyBarrelCount),
                            adoptedGhostCount),
                    false,
                    discardedZeroLiveActiveCount > 0);
        }

        private static TransactionMergeExecution withMergeGroups(
                final List<ResidentPublishedBarrel> targetBarrels,
                final List<ResidentPublishedBarrel> emittedBarrels,
                final boolean[] buildMandatoryLocalLexicons,
                final long nextBarrelId,
                final int consumedActiveBarrelCount,
                final int discardedZeroLiveActiveCount,
                final int liveDocsOnlyBarrelCount,
                final int adoptedGhostCount,
                final int retainedActiveBarrelCount) {
            return new TransactionMergeExecution(
                    targetBarrels,
                    emittedBarrels,
                    buildMandatoryLocalLexicons,
                    nextBarrelId,
                    retainedActiveBarrelCount,
                    liveDocsOnlyBarrelCount,
                    adoptedGhostCount,
                    emittedBarrels.size(),
                    consumedActiveBarrelCount,
                    Math.addExact(
                            Math.addExact(
                                    Math.addExact(consumedActiveBarrelCount, discardedZeroLiveActiveCount),
                                    liveDocsOnlyBarrelCount),
                            emittedBarrels.size()),
                    true,
                    true);
        }
    }

    private record TargetGroupExecution(
            ResidentPublishedBarrel replacementBarrel,
            long liveDocumentCount,
            boolean buildMandatoryLocalLexicon) {

        private TargetGroupExecution {
            if (liveDocumentCount < 0L) {
                throw new IllegalArgumentException("liveDocumentCount must be non-negative: " + liveDocumentCount);
            }
        }
    }

    private record SelectedTransactionSourceCounts(
            int total,
            int active,
            int activeWithPendingDeletes,
            int ghost) {

        private SelectedTransactionSourceCounts {
            if (total < 0 || active < 0 || activeWithPendingDeletes < 0 || ghost < 0) {
                throw new IllegalArgumentException("Selected transaction source counts must be non-negative.");
            }
        }
    }

    private record ReorganizationExecution(
            List<ResidentPublishedBarrel> targetBarrels,
            List<ResidentPublishedBarrel> replacementBarrels,
            boolean[] buildMandatoryLocalLexicons,
            long nextBarrelId,
            int sourceCount,
            int retainedCount,
            int targetGroupCount,
            long liveDocumentsEmitted) {

        private ReorganizationExecution {
            targetBarrels = List.copyOf(Objects.requireNonNull(targetBarrels, "targetBarrels"));
            replacementBarrels = List.copyOf(Objects.requireNonNull(replacementBarrels, "replacementBarrels"));
            buildMandatoryLocalLexicons =
                    Objects.requireNonNull(buildMandatoryLocalLexicons, "buildMandatoryLocalLexicons").clone();
            if (buildMandatoryLocalLexicons.length != replacementBarrels.size()) {
                throw new IllegalArgumentException("Mandatory lexicon flags must match replacement barrels.");
            }
            if (nextBarrelId < 0L || sourceCount < 0 || retainedCount < 0 || targetGroupCount < 0
                    || liveDocumentsEmitted < 0L) {
                throw new IllegalArgumentException("Reorganization execution values must be non-negative.");
            }
            if (targetGroupCount > 0 && sourceCount <= 0) {
                throw new IllegalArgumentException("Executable reorganization must have sources.");
            }
        }

        private static ReorganizationExecution noAction(
                final List<ResidentPublishedBarrel> targetBarrels,
                final long nextBarrelId) {
            return new ReorganizationExecution(
                    targetBarrels,
                    List.of(),
                    new boolean[0],
                    nextBarrelId,
                    0,
                    targetBarrels.size(),
                    0,
                    0L);
        }

        @Override
        public boolean[] buildMandatoryLocalLexicons() {
            return this.buildMandatoryLocalLexicons.clone();
        }
    }
}
