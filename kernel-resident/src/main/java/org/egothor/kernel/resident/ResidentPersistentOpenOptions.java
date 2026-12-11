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

import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.identity.DocumentIdentityPolicy;
import org.egothor.kernel.api.identity.DocumentKeyCollisionPolicy;
import org.egothor.kernel.api.identity.DocumentKeyUniquenessPolicy;
import org.egothor.kernel.api.identity.DocumentMutationResolverProfile;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.TermHashCompatibilityDescriptor;
import org.egothor.kernel.api.term.TermHashFunction;
import org.egothor.kernel.ingest.FieldProjectionPlan;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;

/**
 * Public options for opening resident persistent storage.
 *
 * <p>The options include the runtime indexing configuration that persistent add publication uses
 * when compiling new resident barrels. The supplied schema is validated against the Gamma G1
 * analyzer descriptor subset when options are constructed, so unsupported analyzer profiles fail at
 * configuration time rather than during token emission. The compatibility metadata records stable
 * semantic fingerprints for those values so metadata-bearing persistent manifests can be validated
 * before a kernel is returned to the caller. Legacy metadata-less manifests may still reopen for
 * search where supported, but persistent add, delete, update, and ordered mixed mutation
 * publication require metadata-bearing storage until an explicit upgrade path is implemented.</p>
 *
 * <p>Gamma G5 persistent positional storage is explicitly capability-gated. Fields that declare
 * {@link FieldCapability#POSITIONAL_SEARCH} preserve positional occurrence evidence during
 * persistent add publication and use manifest-referenced authoritative position artifacts. Fields
 * that do not declare the capability remain non-positional and do not require or create
 * positional artifacts.</p>
 *
 * <p>The options also include resource limits used before eager heap loading of manifest metadata,
 * compact encoded barrel payloads, and generation-owned liveDocs. The same limits apply to
 * persistent mutation publication. Add, delete, update, or mixed mutation batches can fail before
 * publication when the target generation would exceed the configured active-barrel, manifest,
 * barrel, liveDocs, payload, compatibility metadata, or total resident byte limits. The
 * {@link ResidentPersistentResourceLimits#liveDocsRepresentationPolicy()} value also controls
 * which generation-owned liveDocs representation may be selected for newly published
 * {@code .gdbld} files and which decoded deleted-list runtime footprints are accepted during
 * reopen. Exact encoded barrel sizes may be validated after temporary or staged encoding, but
 * before manifest/{@code CURRENT} publication and before heap-visible state is swapped. Resident
 * persistent open does not use mmap, storage SPI, aligned storage, automatic cleanup, global
 * document routing, persistent lexicons, stored fields, or caches. Explicit cleanup is a separate
 * maintenance operation and is not part of open or commit success.</p>
 *
 * <p>The document-key resolver profile and document-key index build policy are open-time
 * control-plane configuration. The resident default disables document-key resolution, and
 * exact-keyword fallback remains explicit opt-in. Configuring a resolver profile does not create a
 * stable public physical document id and does not authorize a tanker-level global routing map.
 * Resident B2 storage may persist authoritative barrel-owned {@code localDocId -> optional
 * DocumentKey} metadata in {@code .gdbb} files and may reference derived {@code .gdbdk}
 * accelerators in manifests. Resolver candidates produced later are bound to the manifest
 * generation in which they were observed and must be revalidated before any mutation publication
 * that consumes them.</p>
 *
 * <p>The {@link ResidentDocumentKeyIndexBuildPolicy} controls only when derived per-barrel
 * {@code .gdbdk} accelerators are materialized. Eager materialization shifts validation and I/O to
 * publication. Lazy materialization can defer that cost until a document-key resolver first needs a
 * missing accelerator and may publish a new manifest generation that references the rebuilt
 * sidecar. Ordinary exact search does not require the accelerator.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe if the supplied
 * configuration objects are immutable or used as immutable values. Instances own only references to
 * caller-supplied configuration objects; callers must not mutate those objects concurrently unless
 * the object-specific API defines that as safe.</p>
 *
 * <p><strong>I/O and lifecycle:</strong> constructing this record performs validation only. It
 * does not open directories, read manifests, create files, build document-key accelerators, or
 * acquire operating-system resources. The supplied values are consumed when passed to
 * {@link ResidentTankerKernel#openPersistent(java.nio.file.Path, ResidentPersistentOpenOptions)}
 * or persistent mutation publication paths.</p>
 *
 * <p><strong>Performance and memory:</strong> instances are small immutable value objects.
 * Resource limits in {@link ResidentPersistentResourceLimits} bound the heap-visible data accepted
 * during open and publication; this record itself does not allocate buffers proportional to index
 * size.</p>
 *
 * @param projectionPlan field projection plan for persistent add publication
 * @param termHashFunction deterministic term hash function compatible with existing barrels
 * @param ingestProfile ingestion workspace profile for persistent add publication
 * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
 * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
 * @param compatibilityMetadata stable compatibility metadata for the supplied runtime indexing
 *        configuration
 * @param resolverProfile document-key mutation resolver profile validated at open time
 * @param documentKeyIndexBuildPolicy {@code .gdbdk} accelerator materialization policy
 * @param g5DocIdCodecProfile G5 logical-page document-id codec profile for newly published
 *        persistent barrels; must not be {@code null}
 * @param skipDirectoryProfile optional persistent skip-directory build profile; must not be
 *        {@code null}
 * @param g5PositionProfile G5 positional page-mode profile for newly published persistent barrels;
 *        must not be {@code null}
 * @param batchSize positive posting decode batch size for search and delete fan-out
 * @param resourceLimits public resource limits applied during persistent open and mutation
 *        publication
 * @param compactG5PostingEvidence whether reopened G5 posting evidence is retained only in its
 *        validated encoded form; disabled by default
 */
public record ResidentPersistentOpenOptions(
        FieldProjectionPlan projectionPlan,
        TermHashFunction termHashFunction,
        IngestProfile ingestProfile,
        ResidentBarrelConfig barrelConfig,
        SchemaSnapshot schemaSnapshot,
        ResidentPersistentCompatibilityMetadata compatibilityMetadata,
        DocumentMutationResolverProfile resolverProfile,
        ResidentDocumentKeyIndexBuildPolicy documentKeyIndexBuildPolicy,
        ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
        ResidentSkipDirectoryProfile skipDirectoryProfile,
        ResidentG5PositionProfile g5PositionProfile,
        int batchSize,
        ResidentPersistentResourceLimits resourceLimits,
        boolean compactG5PostingEvidence) {

    private static final DocumentIdentityPolicy DISABLED_DOCUMENT_IDENTITY_POLICY =
            DocumentIdentityPolicy.of(
                    "resident-document-key-disabled-v1",
                    DocumentKeyUniquenessPolicy.ALLOW_DUPLICATES,
                    DocumentKeyCollisionPolicy.FAST_HASH_ONLY);

    /**
     * Creates a validated persistent open options value.
     *
     * <p>The constructor validates the presence of a resolver profile and document-key index build
     * policy but does not open resolver resources or inspect persistent document-key structures.
     * Compatibility between the configured resolver profile, the selected build policy, and the
     * active manifest is checked by persistent open and publication operations.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param compatibilityMetadata stable compatibility metadata for the supplied runtime indexing
     *        configuration
     * @param resolverProfile document-key mutation resolver profile validated at open time
     * @param documentKeyIndexBuildPolicy {@code .gdbdk} accelerator materialization policy
     * @param batchSize positive posting decode batch size for search and delete fan-out
     * @param resourceLimits public resource limits applied during persistent open and mutation
     *        publication
     * @param compactG5PostingEvidence whether reopened G5 posting evidence is kept in encoded form
     * @throws NullPointerException if a required configuration value is {@code null}
     * @throws IllegalArgumentException if {@code batchSize} is not positive or if the schema
     *         contains an analyzer profile outside the supported Gamma G1 descriptor subset
     */
    public ResidentPersistentOpenOptions {
        projectionPlan = Objects.requireNonNull(projectionPlan, "projectionPlan");
        termHashFunction = Objects.requireNonNull(termHashFunction, "termHashFunction");
        ingestProfile = Objects.requireNonNull(ingestProfile, "ingestProfile");
        barrelConfig = Objects.requireNonNull(barrelConfig, "barrelConfig");
        schemaSnapshot = Objects.requireNonNull(schemaSnapshot, "schemaSnapshot");
        validateSchemaAnalyzersForGammaG1(schemaSnapshot);
        compatibilityMetadata = Objects.requireNonNull(compatibilityMetadata, "compatibilityMetadata");
        resolverProfile = Objects.requireNonNull(resolverProfile, "resolverProfile");
        documentKeyIndexBuildPolicy = Objects.requireNonNull(
                documentKeyIndexBuildPolicy,
                "documentKeyIndexBuildPolicy");
        g5DocIdCodecProfile = Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        skipDirectoryProfile = Objects.requireNonNull(skipDirectoryProfile, "skipDirectoryProfile");
        g5PositionProfile = Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        if (batchSize <= 0) {
            throw new IllegalArgumentException("batchSize must be positive: " + batchSize);
        }
        resourceLimits = Objects.requireNonNull(resourceLimits, "resourceLimits");
    }

    /**
     * Creates options with eager G5 posting evidence, preserving the established constructor shape.
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile
     * @param barrelConfig resident barrel assembler configuration
     * @param schemaSnapshot schema metadata for reopened snapshots
     * @param compatibilityMetadata stable compatibility metadata
     * @param resolverProfile document-key mutation resolver profile
     * @param documentKeyIndexBuildPolicy document-key sidecar build policy
     * @param g5DocIdCodecProfile G5 document-id codec profile for new barrels
     * @param skipDirectoryProfile skip-directory build profile for new barrels
     * @param g5PositionProfile positional page-mode profile for new barrels
     * @param batchSize positive posting decode batch size
     * @param resourceLimits resource limits for open and publication
     */
    public ResidentPersistentOpenOptions(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final DocumentMutationResolverProfile resolverProfile,
            final ResidentDocumentKeyIndexBuildPolicy documentKeyIndexBuildPolicy,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final ResidentG5PositionProfile g5PositionProfile,
            final int batchSize,
            final ResidentPersistentResourceLimits resourceLimits) {
        this(projectionPlan, termHashFunction, ingestProfile, barrelConfig, schemaSnapshot,
                compatibilityMetadata, resolverProfile, documentKeyIndexBuildPolicy,
                g5DocIdCodecProfile, skipDirectoryProfile, g5PositionProfile, batchSize,
                resourceLimits, false);
    }

    /**
     * Creates persistent open options with document-key resolution disabled.
     *
     * <p>This constructor preserves the pre-document-key open-options shape. It does not configure
     * the exact-keyword fallback and therefore does not make synthetic-token document-key resolution
     * a default beta behavior. The resulting options do not perform key-based candidate lookup.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param compatibilityMetadata stable compatibility metadata for the supplied runtime indexing
     *        configuration
     * @param resolverProfile document-key mutation resolver profile validated at open time
     * @param documentKeyIndexBuildPolicy {@code .gdbdk} accelerator materialization policy
     * @param batchSize positive posting decode batch size for search and delete fan-out
     * @param resourceLimits public resource limits applied during persistent open and mutation
     *        publication
     * @throws NullPointerException if a required configuration value is {@code null}
     * @throws IllegalArgumentException if {@code batchSize} is not positive
     */
    public ResidentPersistentOpenOptions(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final DocumentMutationResolverProfile resolverProfile,
            final ResidentDocumentKeyIndexBuildPolicy documentKeyIndexBuildPolicy,
            final int batchSize,
            final ResidentPersistentResourceLimits resourceLimits) {
        this(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                resolverProfile,
                documentKeyIndexBuildPolicy,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                batchSize,
                resourceLimits);
    }

    /**
     * Creates persistent open options with an explicit document-key build policy and skip-directory
     * profile while using the default G5 doc-id codec profile.
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param compatibilityMetadata stable compatibility metadata for the supplied runtime indexing
     *        configuration
     * @param resolverProfile document-key mutation resolver profile validated at open time
     * @param documentKeyIndexBuildPolicy {@code .gdbdk} accelerator materialization policy
     * @param skipDirectoryProfile optional persistent skip-directory build profile
     * @param batchSize positive posting decode batch size for search and delete fan-out
     * @param resourceLimits public resource limits applied during persistent open and mutation
     *        publication
     */
    public ResidentPersistentOpenOptions(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final DocumentMutationResolverProfile resolverProfile,
            final ResidentDocumentKeyIndexBuildPolicy documentKeyIndexBuildPolicy,
            final ResidentSkipDirectoryProfile skipDirectoryProfile,
            final int batchSize,
            final ResidentPersistentResourceLimits resourceLimits) {
        this(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                resolverProfile,
                documentKeyIndexBuildPolicy,
                ResidentG5DocIdCodecProfile.defaults(),
                skipDirectoryProfile,
                ResidentG5PositionProfile.defaults(),
                batchSize,
                resourceLimits);
    }

    /**
     * Creates persistent open options with document-key resolution disabled.
     *
     * <p>This constructor preserves the pre-document-key open-options shape. It does not configure
     * the exact-keyword fallback and therefore does not make synthetic-token document-key resolution
     * a default beta behavior. The resulting options do not perform key-based candidate lookup.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param compatibilityMetadata stable compatibility metadata for the supplied runtime indexing
     *        configuration
     * @param batchSize positive posting decode batch size for search and delete fan-out
     * @param resourceLimits public resource limits applied during persistent open and mutation
     *        publication
     * @throws NullPointerException if a required configuration value is {@code null}
     * @throws IllegalArgumentException if {@code batchSize} is not positive
     */
    public ResidentPersistentOpenOptions(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final int batchSize,
            final ResidentPersistentResourceLimits resourceLimits) {
        this(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                defaultResolverProfile(),
                ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                batchSize,
                resourceLimits);
    }

    /**
     * Creates persistent open options with an explicit resolver profile and the default eager
     * document-key accelerator build policy.
     *
     * <p>The selected build policy is
     * {@link ResidentDocumentKeyIndexBuildPolicy#EAGER_ON_BARREL_PUBLICATION}. Callers that need
     * lazy first-use materialization must use the canonical constructor or
     * {@link #defaults(FieldProjectionPlan, TermHashFunction, IngestProfile, ResidentBarrelConfig,
     * SchemaSnapshot, ResidentPersistentCompatibilityMetadata, DocumentMutationResolverProfile,
     * ResidentDocumentKeyIndexBuildPolicy)}.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param compatibilityMetadata stable compatibility metadata for the supplied runtime indexing
     *        configuration
     * @param resolverProfile document-key mutation resolver profile validated at open time
     * @param batchSize positive posting decode batch size for search and delete fan-out
     * @param resourceLimits public resource limits applied during persistent open and mutation
     *        publication
     * @throws NullPointerException if a required configuration value is {@code null}
     * @throws IllegalArgumentException if {@code batchSize} is not positive
     */
    public ResidentPersistentOpenOptions(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final DocumentMutationResolverProfile resolverProfile,
            final int batchSize,
            final ResidentPersistentResourceLimits resourceLimits) {
        this(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                resolverProfile,
                ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                batchSize,
                resourceLimits);
    }

    /**
     * Creates options with default search batch size and conservative resource limits.
     *
     * <p>No defaults are provided for schema, projection, hashing, ingest, or barrel configuration,
     * because those values must be compatible with the caller's index semantics.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param compatibilityMetadata stable compatibility metadata for the supplied runtime indexing
     *        configuration
     * @return validated persistent open options
     * @throws NullPointerException if a required configuration value is {@code null}
     * @throws IllegalArgumentException if a required value is invalid
     */
    public static ResidentPersistentOpenOptions defaults(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata) {
        return new ResidentPersistentOpenOptions(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                defaultResolverProfile(),
                ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                ResidentExactSearcher.DEFAULT_BATCH_SIZE,
                ResidentPersistentResourceLimits.defaults());
    }

    /**
     * Creates options with default search batch size, conservative resource limits, and an explicit
     * document-key resolver profile.
     *
     * <p>Resolver-profile semantics are not stored in a dedicated persistent compatibility record.
     * Callers that require durable mismatch detection must include the resolver-profile semantics
     * in one of the existing stable compatibility fingerprints supplied through
     * {@code compatibilityMetadata}. The profile remains a control-plane configuration; it does not
     * by itself change persistent manifest, barrel, liveDocs, or document-key index formats.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param compatibilityMetadata stable compatibility metadata for the supplied runtime indexing
     *        configuration
     * @param resolverProfile document-key mutation resolver profile
     * @return validated persistent open options
     * @throws NullPointerException if a required configuration value is {@code null}
     * @throws IllegalArgumentException if a required value is invalid
     */
    public static ResidentPersistentOpenOptions defaults(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final DocumentMutationResolverProfile resolverProfile) {
        return new ResidentPersistentOpenOptions(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                resolverProfile,
                ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                ResidentExactSearcher.DEFAULT_BATCH_SIZE,
                ResidentPersistentResourceLimits.defaults());
    }

    /**
     * Creates options with an explicit document-key index build policy.
     *
     * <p>The returned options use the default search batch size and conservative resource limits.
     * The build policy affects only derived {@code .gdbdk} accelerator materialization. It does not
     * change the authoritative identity metadata in {@code .gdbb}, does not create a global routing
     * map, and does not make key-based mutation publication APIs available by itself.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param compatibilityMetadata stable compatibility metadata for the supplied runtime indexing
     *        configuration
     * @param resolverProfile document-key mutation resolver profile validated at open time
     * @param documentKeyIndexBuildPolicy {@code .gdbdk} materialization policy
     * @return validated persistent open options
     * @throws NullPointerException if a required configuration value is {@code null}
     * @throws IllegalArgumentException if a required value is invalid
     */
    public static ResidentPersistentOpenOptions defaults(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final ResidentPersistentCompatibilityMetadata compatibilityMetadata,
            final DocumentMutationResolverProfile resolverProfile,
            final ResidentDocumentKeyIndexBuildPolicy documentKeyIndexBuildPolicy) {
        return new ResidentPersistentOpenOptions(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                resolverProfile,
                documentKeyIndexBuildPolicy,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                ResidentExactSearcher.DEFAULT_BATCH_SIZE,
                ResidentPersistentResourceLimits.defaults());
    }

    /**
     * Creates options with derived compatibility metadata, default search batch size, conservative
     * resource limits, and document-key resolution disabled.
     *
     * <p>The compatibility metadata is derived by
     * {@link ResidentPersistentCompatibilityMetadata#derive(SchemaSnapshot, String, int, String,
     * String, IngestProfile, ResidentBarrelConfig)}. The {@code projectionPlan} and
     * {@code termHashFunction} objects are stored in the returned options for persistent mutation
     * publication; they are not inspected, reflected over, sampled, or converted to class names for
     * compatibility derivation. Callers must supply explicit stable descriptor tokens for term hash
     * and field projection behavior.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param termHashFunctionId stable term hash function identifier
     * @param termHashFunctionVersion non-negative term hash function version
     * @param termHashFunctionConfigFingerprint stable term hash configuration fingerprint
     * @param fieldProjectionFingerprint stable fingerprint of field projection, analyzer routing,
     *        token admission, and lexical variant behavior
     * @return validated persistent open options
     * @throws NullPointerException if a required reference or token is {@code null}
     * @throws IllegalArgumentException if an explicit compatibility token is blank or too long, or
     *         if {@code termHashFunctionVersion} is negative
     */
    public static ResidentPersistentOpenOptions derivedDefaults(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final String termHashFunctionId,
            final int termHashFunctionVersion,
            final String termHashFunctionConfigFingerprint,
            final String fieldProjectionFingerprint) {
        return derived(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                termHashFunctionId,
                termHashFunctionVersion,
                termHashFunctionConfigFingerprint,
                fieldProjectionFingerprint,
                defaultResolverProfile(),
                ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION,
                ResidentExactSearcher.DEFAULT_BATCH_SIZE,
                ResidentPersistentResourceLimits.defaults());
    }

    /**
     * Creates options with derived compatibility metadata from a typed term-hash compatibility
     * contract.
     *
     * <p>The returned options use default search batch size, conservative resource limits,
     * document-key resolution disabled, and eager document-key index materialization. The supplied
     * term-hash compatibility descriptor is mapped into the existing resident compatibility
     * metadata fields by
     * {@link ResidentPersistentCompatibilityMetadata#derive(SchemaSnapshot,
     * TermHashCompatibilityDescriptor, String, IngestProfile, ResidentBarrelConfig)}. External
     * term hash functions must therefore carry a non-secret external context fingerprint before
     * options can be constructed.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add
     *        publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param termHashCompatibility typed term-hash compatibility descriptor
     * @param fieldProjectionFingerprint stable fingerprint of field projection, analyzer routing,
     *        token admission, and lexical variant behavior
     * @return validated persistent open options
     * @throws NullPointerException if a required reference or token is {@code null}
     * @throws IllegalArgumentException if an explicit compatibility token is invalid
     */
    public static ResidentPersistentOpenOptions derivedDefaults(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final TermHashCompatibilityDescriptor termHashCompatibility,
            final String fieldProjectionFingerprint) {
        return derived(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                termHashCompatibility,
                fieldProjectionFingerprint,
                defaultResolverProfile(),
                ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION,
                ResidentExactSearcher.DEFAULT_BATCH_SIZE,
                ResidentPersistentResourceLimits.defaults());
    }

    /**
     * Creates options with derived compatibility metadata and an explicit resolver profile.
     *
     * <p>The returned options use the default search batch size, conservative resource limits, and
     * eager document-key index materialization. Resolver-profile semantics are not stored in a
     * dedicated manifest compatibility field. If callers require durable resolver-profile mismatch
     * detection, they must include those semantics in an explicit stable token supplied to the
     * derivation, such as {@code fieldProjectionFingerprint}, until a future ADR changes the
     * persistent compatibility contract.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param termHashFunctionId stable term hash function identifier
     * @param termHashFunctionVersion non-negative term hash function version
     * @param termHashFunctionConfigFingerprint stable term hash configuration fingerprint
     * @param fieldProjectionFingerprint stable fingerprint of field projection, analyzer routing,
     *        token admission, and lexical variant behavior
     * @param resolverProfile document-key mutation resolver profile
     * @return validated persistent open options
     * @throws NullPointerException if a required reference or token is {@code null}
     * @throws IllegalArgumentException if an explicit compatibility token is blank or too long, or
     *         if {@code termHashFunctionVersion} is negative
     */
    public static ResidentPersistentOpenOptions derivedDefaults(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final String termHashFunctionId,
            final int termHashFunctionVersion,
            final String termHashFunctionConfigFingerprint,
            final String fieldProjectionFingerprint,
            final DocumentMutationResolverProfile resolverProfile) {
        return derived(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                termHashFunctionId,
                termHashFunctionVersion,
                termHashFunctionConfigFingerprint,
                fieldProjectionFingerprint,
                resolverProfile,
                ResidentDocumentKeyIndexBuildPolicy.EAGER_ON_BARREL_PUBLICATION,
                ResidentExactSearcher.DEFAULT_BATCH_SIZE,
                ResidentPersistentResourceLimits.defaults());
    }

    /**
     * Creates options with derived compatibility metadata and an explicit document-key index build
     * policy.
     *
     * <p>The returned options use the default search batch size and conservative resource limits.
     * The build policy controls only {@code .gdbdk} accelerator materialization and is not added as
     * typed persistent compatibility metadata by this factory.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param termHashFunctionId stable term hash function identifier
     * @param termHashFunctionVersion non-negative term hash function version
     * @param termHashFunctionConfigFingerprint stable term hash configuration fingerprint
     * @param fieldProjectionFingerprint stable fingerprint of field projection, analyzer routing,
     *        token admission, and lexical variant behavior
     * @param resolverProfile document-key mutation resolver profile
     * @param documentKeyIndexBuildPolicy {@code .gdbdk} materialization policy
     * @return validated persistent open options
     * @throws NullPointerException if a required reference or token is {@code null}
     * @throws IllegalArgumentException if an explicit compatibility token is blank or too long, or
     *         if {@code termHashFunctionVersion} is negative
     */
    public static ResidentPersistentOpenOptions derivedDefaults(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final String termHashFunctionId,
            final int termHashFunctionVersion,
            final String termHashFunctionConfigFingerprint,
            final String fieldProjectionFingerprint,
            final DocumentMutationResolverProfile resolverProfile,
            final ResidentDocumentKeyIndexBuildPolicy documentKeyIndexBuildPolicy) {
        return derived(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                termHashFunctionId,
                termHashFunctionVersion,
                termHashFunctionConfigFingerprint,
                fieldProjectionFingerprint,
                resolverProfile,
                documentKeyIndexBuildPolicy,
                ResidentExactSearcher.DEFAULT_BATCH_SIZE,
                ResidentPersistentResourceLimits.defaults());
    }

    /**
     * Creates options with derived compatibility metadata and fully explicit operational limits.
     *
     * <p>This factory is the most explicit B7a convenience entry point. It derives only the
     * compatibility metadata fields that can be computed from stable public value objects and
     * caller-supplied descriptor tokens, then delegates to the canonical
     * {@link ResidentPersistentOpenOptions#ResidentPersistentOpenOptions(FieldProjectionPlan,
     * TermHashFunction, IngestProfile, ResidentBarrelConfig, SchemaSnapshot,
     * ResidentPersistentCompatibilityMetadata, DocumentMutationResolverProfile,
     * ResidentDocumentKeyIndexBuildPolicy, ResidentG5DocIdCodecProfile,
     * ResidentSkipDirectoryProfile, ResidentG5PositionProfile, int,
     * ResidentPersistentResourceLimits)} constructor.
     * It performs no file I/O, manifest validation, cleanup, publication, or persistent-format
     * migration.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param termHashFunctionId stable term hash function identifier
     * @param termHashFunctionVersion non-negative term hash function version
     * @param termHashFunctionConfigFingerprint stable term hash configuration fingerprint
     * @param fieldProjectionFingerprint stable fingerprint of field projection, analyzer routing,
     *        token admission, and lexical variant behavior
     * @param resolverProfile document-key mutation resolver profile
     * @param documentKeyIndexBuildPolicy {@code .gdbdk} materialization policy
     * @param batchSize positive posting decode batch size for search and delete fan-out
     * @param resourceLimits public resource limits applied during persistent open and mutation
     *        publication
     * @return validated persistent open options
     * @throws NullPointerException if a required reference or token is {@code null}
     * @throws IllegalArgumentException if an explicit compatibility token is blank or too long, if
     *         {@code termHashFunctionVersion} is negative, or if {@code batchSize} is not positive
     */
    public static ResidentPersistentOpenOptions derived(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final String termHashFunctionId,
            final int termHashFunctionVersion,
            final String termHashFunctionConfigFingerprint,
            final String fieldProjectionFingerprint,
            final DocumentMutationResolverProfile resolverProfile,
            final ResidentDocumentKeyIndexBuildPolicy documentKeyIndexBuildPolicy,
            final int batchSize,
            final ResidentPersistentResourceLimits resourceLimits) {
        final ResidentPersistentCompatibilityMetadata compatibilityMetadata =
                ResidentPersistentCompatibilityMetadata.derive(
                        schemaSnapshot,
                        termHashFunctionId,
                        termHashFunctionVersion,
                        termHashFunctionConfigFingerprint,
                        fieldProjectionFingerprint,
                        ingestProfile,
                        barrelConfig);
        return new ResidentPersistentOpenOptions(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                resolverProfile,
                documentKeyIndexBuildPolicy,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                batchSize,
                resourceLimits);
    }

    /**
     * Creates options with derived compatibility metadata from a typed term-hash compatibility
     * contract and fully explicit operational limits.
     *
     * <p>This overload is the narrow public bridge for caller-supplied or built-in term hash
     * compatibility descriptors. It performs no reflection, does not inspect the supplied
     * {@link TermHashFunction}, and persists only the secret-free compatibility identity produced
     * by {@link TermHashCompatibilityDescriptor#compatibilityFingerprint()} through the existing
     * resident compatibility metadata model.</p>
     *
     * @param projectionPlan field projection plan for persistent add publication
     * @param termHashFunction deterministic term hash function compatible with existing barrels
     * @param ingestProfile ingestion workspace profile for persistent add publication
     * @param barrelConfig resident barrel assembler capacity configuration for persistent add
     *        publication
     * @param schemaSnapshot schema metadata to expose in reopened resident manifest snapshots
     * @param termHashCompatibility typed term-hash compatibility descriptor
     * @param fieldProjectionFingerprint stable fingerprint of field projection, analyzer routing,
     *        token admission, and lexical variant behavior
     * @param resolverProfile document-key mutation resolver profile
     * @param documentKeyIndexBuildPolicy {@code .gdbdk} materialization policy
     * @param batchSize positive posting decode batch size for search and delete fan-out
     * @param resourceLimits public resource limits applied during persistent open and mutation
     *        publication
     * @return validated persistent open options
     * @throws NullPointerException if a required reference or token is {@code null}
     * @throws IllegalArgumentException if an explicit compatibility token is invalid or if
     *         {@code batchSize} is not positive
     */
    public static ResidentPersistentOpenOptions derived(
            final FieldProjectionPlan projectionPlan,
            final TermHashFunction termHashFunction,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig barrelConfig,
            final SchemaSnapshot schemaSnapshot,
            final TermHashCompatibilityDescriptor termHashCompatibility,
            final String fieldProjectionFingerprint,
            final DocumentMutationResolverProfile resolverProfile,
            final ResidentDocumentKeyIndexBuildPolicy documentKeyIndexBuildPolicy,
            final int batchSize,
            final ResidentPersistentResourceLimits resourceLimits) {
        final ResidentPersistentCompatibilityMetadata compatibilityMetadata =
                ResidentPersistentCompatibilityMetadata.derive(
                        schemaSnapshot,
                        termHashCompatibility,
                        fieldProjectionFingerprint,
                        ingestProfile,
                        barrelConfig);
        return new ResidentPersistentOpenOptions(
                projectionPlan,
                termHashFunction,
                ingestProfile,
                barrelConfig,
                schemaSnapshot,
                compatibilityMetadata,
                resolverProfile,
                documentKeyIndexBuildPolicy,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                batchSize,
                resourceLimits);
    }

    /**
     * Returns a copy with the supplied persistent skip-directory build profile.
     *
     * <p>The profile controls only optional, rebuildable {@code .gdbskN} performance sidecars for
     * newly published persistent G5 barrels. It does not change query correctness, liveDocs
     * filtering, term identity, document identity, or the authoritative primary {@code .gdbb}
     * posting payload. Passing {@link ResidentSkipDirectoryProfile#disabled()} preserves the
     * current no-skip publication behavior.</p>
     *
     * @param profile skip-directory profile to use for future persistent publications
     * @return immutable options copy with the supplied profile
     * @throws NullPointerException if {@code profile} is {@code null}
     */
    public ResidentPersistentOpenOptions withSkipDirectoryProfile(final ResidentSkipDirectoryProfile profile) {
        return new ResidentPersistentOpenOptions(
                this.projectionPlan,
                this.termHashFunction,
                this.ingestProfile,
                this.barrelConfig,
                this.schemaSnapshot,
                this.compatibilityMetadata,
                this.resolverProfile,
                this.documentKeyIndexBuildPolicy,
                this.g5DocIdCodecProfile,
                profile,
                this.g5PositionProfile,
                this.batchSize,
                this.resourceLimits,
                this.compactG5PostingEvidence);
    }

    /**
     * Returns a copy with the supplied G5 document-id codec profile.
     *
     * <p>The profile controls only authoritative doc-id lane encoding for newly published G5 logical
     * pages. Reopened barrels validate each page's stored codec id and payload before trusting the
     * evidence. Existing barrels are immutable and are not rewritten by changing this option.</p>
     *
     * @param profile G5 doc-id codec profile to use for future persistent publications
     * @return immutable options copy with the supplied profile
     * @throws NullPointerException if {@code profile} is {@code null}
     */
    public ResidentPersistentOpenOptions withG5DocIdCodecProfile(final ResidentG5DocIdCodecProfile profile) {
        return new ResidentPersistentOpenOptions(
                this.projectionPlan,
                this.termHashFunction,
                this.ingestProfile,
                this.barrelConfig,
                this.schemaSnapshot,
                this.compatibilityMetadata,
                this.resolverProfile,
                this.documentKeyIndexBuildPolicy,
                profile,
                this.skipDirectoryProfile,
                this.g5PositionProfile,
                this.batchSize,
                this.resourceLimits,
                this.compactG5PostingEvidence);
    }

    /**
     * Returns a copy with the supplied G5 positional page-mode profile.
     *
     * <p>The profile controls authoritative positional evidence layout for newly published G5
     * logical pages. Existing immutable barrels are not rewritten by changing this option, and
     * exact, prefix, and Boolean posting traversal continue to use only doc-id and occurrence
     * lanes.</p>
     *
     * @param profile G5 positional profile to use for future persistent publications
     * @return immutable options copy with the supplied profile
     * @throws NullPointerException if {@code profile} is {@code null}
     */
    public ResidentPersistentOpenOptions withG5PositionProfile(final ResidentG5PositionProfile profile) {
        return new ResidentPersistentOpenOptions(
                this.projectionPlan,
                this.termHashFunction,
                this.ingestProfile,
                this.barrelConfig,
                this.schemaSnapshot,
                this.compatibilityMetadata,
                this.resolverProfile,
                this.documentKeyIndexBuildPolicy,
                this.g5DocIdCodecProfile,
                this.skipDirectoryProfile,
                profile,
                this.batchSize,
                this.resourceLimits,
                this.compactG5PostingEvidence);
    }

    /**
     * Returns a copy with the selected G5 reopen representation.
     *
     * <p>When enabled, persistent open validates every G5 posting and retains the encoded payload
     * and page directories. Query cursors decode postings as they are traversed. The setting
     * applies to this kernel instance and does not change the persistent format or rewrite existing
     * barrels. Compact cursors perform decoding during traversal, which may increase query CPU
     * cost; the default is the established eager representation.</p>
     *
     * @param compact whether to retain only encoded G5 posting evidence after validation
     * @return immutable options copy with the selected representation
     */
    public ResidentPersistentOpenOptions withCompactG5PostingEvidence(final boolean compact) {
        return new ResidentPersistentOpenOptions(
                this.projectionPlan,
                this.termHashFunction,
                this.ingestProfile,
                this.barrelConfig,
                this.schemaSnapshot,
                this.compatibilityMetadata,
                this.resolverProfile,
                this.documentKeyIndexBuildPolicy,
                this.g5DocIdCodecProfile,
                this.skipDirectoryProfile,
                this.g5PositionProfile,
                this.batchSize,
                this.resourceLimits,
                compact);
    }

    /**
     * Returns the resident default resolver profile.
     *
     * <p>The default disables document-key resolution. Existing delete/update-by-query behavior is
     * unchanged, exact-keyword document-key fallback remains opt-in, and no document-key resolver
     * candidates are materialized.</p>
     *
     * @return disabled document-key resolver profile
     */
    public static DocumentMutationResolverProfile defaultResolverProfile() {
        return DocumentMutationResolverProfile.disabled(DISABLED_DOCUMENT_IDENTITY_POLICY);
    }

    private static void validateSchemaAnalyzersForGammaG1(final SchemaSnapshot schemaSnapshot) {
        for (AnalyzerProfileDescriptor analyzer : schemaSnapshot.analyzers()) {
            try {
                analyzer.validateForGammaG1();
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException(
                        "Persistent open schema analyzer profile is not valid for Gamma G1: " + analyzer.name(),
                        exception);
            }
        }
    }

}
