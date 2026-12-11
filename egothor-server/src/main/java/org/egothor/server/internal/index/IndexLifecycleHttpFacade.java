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

package org.egothor.server.internal.index;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import org.egothor.server.configuration.EgothorIndexQuotaConfiguration;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.ExistenceHidingMode;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.document.DocumentMutationAuditSink;
import org.egothor.server.internal.document.DocumentMutationService;
import org.egothor.server.internal.governance.DeleteByQueryGovernanceService;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;
import org.egothor.server.internal.identity.IdentityRepository;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.pipeline.PipelineDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotOrigin;
import org.egothor.server.internal.pipeline.PipelineTemplateRef;
import org.egothor.server.internal.search.ServerSearchAuditSink;
import org.egothor.server.internal.search.ServerSearchService;
import org.egothor.server.internal.search.ServerSearchLimits;
import org.egothor.server.internal.search.SearchAuthorizationSource;
import org.egothor.server.internal.secrets.SecretProviderRegistry;
import org.egothor.server.lifecycle.EgothorServerReadinessSnapshot;

/**
 * Narrow T16 HTTP-facing lifecycle facade over the T10 lifecycle service.
 *
 * <p>The facade exposes only transport-safe aggregate lifecycle operations needed by T16 without
 * exporting package-local T10 descriptors or mutable lifecycle internals. Index creation is limited
 * to the explicit {@code STANDARD_PLAIN_TEXT_V1} transport contract, which maps to a complete
 * internally constructed T10 descriptor.</p>
 */
public final class IndexLifecycleHttpFacade {

    private static final String STANDARD_PLAIN_TEXT_PRESET = "STANDARD_PLAIN_TEXT_V1";
    private static final String STANDARD_FIELD_NAME = "body";
    private static final String STANDARD_PIPELINE_ID = "plain-text-default";

    private final IndexLifecycleService service;
    private final IndexAutoStartQuotaPolicy quotaPolicy;
    private final Clock clock;

    /**
     * Creates a facade over an existing lifecycle service.
     *
     * @param service lifecycle service
     * @param clock deterministic request clock
     */
    public IndexLifecycleHttpFacade(final IndexLifecycleService service, final Clock clock) {
        this(service, IndexAutoStartQuotaPolicy.DEFAULT, clock);
    }

    /**
     * Creates a facade over an existing lifecycle service with explicit index quotas.
     *
     * @param service lifecycle service
     * @param quotaPolicy index ownership and auto-start quota policy
     * @param clock deterministic request clock
     */
    IndexLifecycleHttpFacade(
            final IndexLifecycleService service,
            final IndexAutoStartQuotaPolicy quotaPolicy,
            final Clock clock) {
        this.service = Objects.requireNonNull(service, "service");
        this.quotaPolicy = Objects.requireNonNull(quotaPolicy, "quotaPolicy");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Creates the default service-backed lifecycle facade for T16 HTTP assembly.
     *
     * <p>The facade uses the same internal lifecycle service as T10 and a built-in materializer for
     * the narrow {@code STANDARD_PLAIN_TEXT_V1} transport create contract. It does not expose
     * package-local T10 descriptor classes to the HTTP layer.</p>
     *
     * @param serverRoot server root directory
     * @param authorizationService index authorization service
     * @param auditSink lifecycle audit sink
     * @param clock deterministic request clock
     * @return lifecycle HTTP facade
     */
    public static IndexLifecycleHttpFacade create(
            final Path serverRoot,
            final IndexAuthorizationService authorizationService,
            final IndexAuditSink auditSink,
            final Clock clock) {
        return create(
                serverRoot,
                authorizationService,
                auditSink,
                IndexLifecycleHttpFacade::standardSnapshot,
                EgothorIndexQuotaConfiguration.defaults(),
                clock);
    }

    /**
     * Creates the default service-backed lifecycle facade with an explicit T9 materializer.
     *
     * @param serverRoot server root directory
     * @param authorizationService index authorization service
     * @param auditSink lifecycle audit sink
     * @param pipelineMaterializer validated T9 template materializer
     * @param clock deterministic request clock
     * @return lifecycle HTTP facade
     */
    public static IndexLifecycleHttpFacade create(
            final Path serverRoot,
            final IndexAuthorizationService authorizationService,
            final IndexAuditSink auditSink,
            final Function<PipelineTemplateRef, PipelineSnapshotDescriptor> pipelineMaterializer,
            final Clock clock) {
        return create(
                serverRoot,
                authorizationService,
                auditSink,
                pipelineMaterializer,
                EgothorIndexQuotaConfiguration.defaults(),
                clock);
    }

    /**
     * Creates the default service-backed lifecycle facade with explicit quota configuration.
     *
     * @param serverRoot server root directory
     * @param authorizationService index authorization service
     * @param auditSink lifecycle audit sink
     * @param pipelineMaterializer validated T9 template materializer
     * @param quotaConfiguration index quota configuration
     * @param clock deterministic request clock
     * @return lifecycle HTTP facade
     */
    public static IndexLifecycleHttpFacade create(
            final Path serverRoot,
            final IndexAuthorizationService authorizationService,
            final IndexAuditSink auditSink,
            final Function<PipelineTemplateRef, PipelineSnapshotDescriptor> pipelineMaterializer,
            final EgothorIndexQuotaConfiguration quotaConfiguration,
            final Clock clock) {
        return new IndexLifecycleHttpFacade(
                new IndexLifecycleService(
                        Objects.requireNonNull(serverRoot, "serverRoot"),
                        Objects.requireNonNull(authorizationService, "authorizationService"),
                        auditSink,
                        Objects.requireNonNull(pipelineMaterializer, "pipelineMaterializer")::apply,
                        Objects.requireNonNull(clock, "clock")),
                IndexAutoStartQuotaPolicy.from(Objects.requireNonNull(quotaConfiguration, "quotaConfiguration")),
                clock);
    }

    /**
     * Lists authorized index ids and states.
     *
     * @param session authenticated subject
     * @param snapshot identity snapshot
     * @return safe summaries
     */
    public List<IndexLifecycleHttpSummary> listIndexes(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot) {
        final List<IndexLifecycleService.IndexVisibilitySummary> summaries = service.listIndexes(
                context(session, snapshot));
        return summaries.stream()
                .map(IndexLifecycleHttpSummary::from)
                .toList();
    }

    /**
     * Creates one standard plain-text index through the T10 lifecycle service.
     *
     * <p>This is the deliberately narrow T16 HTTP create contract. It creates a standard,
     * unrestricted, single-text-field index from a complete internally constructed T10 descriptor.
     * More general descriptor transport remains outside the current T16 WIP.</p>
     *
     * @param indexId index identifier
     * @param displayName display name
     * @param ownerSubjectId owner subject id
     * @param preset transport preset; currently only {@code STANDARD_PLAIN_TEXT_V1}
     * @param session authenticated creator
     * @return safe summary
     */
    public IndexLifecycleHttpSummary createStandardIndex(
            final String indexId,
            final String displayName,
            final String ownerSubjectId,
            final String preset,
            final SubjectSession session) {
        if (!STANDARD_PLAIN_TEXT_PRESET.equals(preset)) {
            throw new IndexLifecycleException("Unsupported HTTP index create preset.");
        }
        return IndexLifecycleHttpSummary.from(service.createIndex(
                new IndexCreateDescriptor(
                        indexId,
                        displayName,
                        ownerSubjectId,
                        unrestrictedSecurity(),
                        IndexProductProfile.STANDARD,
                        IndexRetentionProfile.STANDARD,
                        IndexDynamizationProfile.STANDARD,
                        EnumSet.of(
                                IndexCapability.EXACT_SEARCH,
                                IndexCapability.FULL_TEXT_SEARCH,
                                IndexCapability.DELETE_BY_KEY),
                        List.of(standardSnapshot(STANDARD_PIPELINE_ID)),
                        standardFields(),
                        IndexAuditPolicy.lifecycleOnly(),
                        false,
                        true),
                Objects.requireNonNull(session, "session"),
                quotaPolicy));
    }

    /**
     * Checks whether this process holds a runtime handle for an index already authorized by the caller.
     *
     * <p>The check is instantaneous and acquires no lease. A subsequent search must still authorize
     * the request and acquire its own handle lease.</p>
     *
     * @param indexId validated physical index identifier from the catalog
     * @return whether the process currently holds an open runtime handle
     */
    public boolean hasOpenRuntimeHandle(final String indexId) {
        return service.isOpen(indexId);
    }

    /**
     * Opens one authorized index.
     *
     * @param indexId index id
     * @param session authenticated subject
     * @param snapshot identity snapshot
     * @return safe summary
     */
    public IndexLifecycleHttpSummary openIndex(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot) {
        return openIndex(indexId, session, snapshot,
                AuthorizationAuthenticationContext.unknown(), ConflictContext.empty());
    }

    /**
     * Opens one index under verified transport and conflict context.
     *
     * @param indexId physical index ID
     * @param session authenticated subject
     * @param snapshot current identity snapshot
     * @param authenticationContext trusted transport evidence
     * @param conflictContext current browser assignment
     * @return safe lifecycle summary
     */
    public IndexLifecycleHttpSummary openIndex(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext) {
        return openIndex(indexId, session, snapshot, authenticationContext, conflictContext, null);
    }

    /**
     * Opens a physical index with a live browser execution proof when required by policy.
     *
     * @param indexId physical index ID
     * @param session authenticated subject
     * @param snapshot current identity snapshot
     * @param authenticationContext trusted transport evidence
     * @param conflictContext current browser assignment
     * @param permit live proof for a protected target, or null when unprotected
     * @return safe lifecycle summary
     */
    public IndexLifecycleHttpSummary openIndex(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext,
            final SearchConflictAuthority.PhysicalExecutionPermit permit) {
        return IndexLifecycleHttpSummary.from(service.openIndex(
                indexId, context(session, snapshot, authenticationContext, conflictContext, permit)));
    }

    /**
     * Closes one authorized index.
     *
     * @param indexId index id
     * @param session authenticated subject
     * @param snapshot identity snapshot
     * @return safe summary
     */
    public IndexLifecycleHttpSummary closeIndex(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot) {
        return closeIndex(indexId, session, snapshot,
                AuthorizationAuthenticationContext.unknown(), ConflictContext.empty());
    }

    /**
     * Closes one index under verified transport and conflict context.
     *
     * @param indexId physical index ID
     * @param session authenticated subject
     * @param snapshot current identity snapshot
     * @param authenticationContext trusted transport evidence
     * @param conflictContext current browser assignment
     * @return safe lifecycle summary
     */
    public IndexLifecycleHttpSummary closeIndex(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext) {
        return closeIndex(indexId, session, snapshot, authenticationContext, conflictContext, null);
    }

    /**
     * Closes a physical index with a live browser execution proof when required by policy.
     *
     * @param indexId physical index ID
     * @param session authenticated subject
     * @param snapshot current identity snapshot
     * @param authenticationContext trusted transport evidence
     * @param conflictContext current browser assignment
     * @param permit live proof for a protected target, or null when unprotected
     * @return safe lifecycle summary
     */
    public IndexLifecycleHttpSummary closeIndex(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext,
            final SearchConflictAuthority.PhysicalExecutionPermit permit) {
        return IndexLifecycleHttpSummary.from(service.closeIndex(
                indexId, context(session, snapshot, authenticationContext, conflictContext, permit)));
    }

    /**
     * Configures durable index auto-start behavior.
     *
     * @param indexId index id
     * @param autoStart whether startup may attempt to open the index automatically
     * @param session authenticated subject
     * @param snapshot identity snapshot
     * @return safe summary
     */
    public IndexLifecycleHttpSummary configureAutoStart(
            final String indexId,
            final boolean autoStart,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot) {
        return configureAutoStart(indexId, autoStart, session, snapshot,
                AuthorizationAuthenticationContext.unknown(), ConflictContext.empty());
    }

    /**
     * Configures auto-start under verified transport and conflict context.
     *
     * @param indexId physical index ID
     * @param autoStart whether startup may open the index
     * @param session authenticated subject
     * @param snapshot current identity snapshot
     * @param authenticationContext trusted transport evidence
     * @param conflictContext current browser assignment
     * @return safe lifecycle summary
     */
    public IndexLifecycleHttpSummary configureAutoStart(
            final String indexId,
            final boolean autoStart,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext) {
        return configureAutoStart(indexId, autoStart, session, snapshot, authenticationContext,
                conflictContext, null);
    }

    /**
     * Configures auto-start with a live browser execution proof when required by policy.
     *
     * @param indexId physical index ID
     * @param autoStart whether startup may open the index
     * @param session authenticated subject
     * @param snapshot current identity snapshot
     * @param authenticationContext trusted transport evidence
     * @param conflictContext current browser assignment
     * @param permit live proof for a protected target, or null when unprotected
     * @return safe lifecycle summary
     */
    public IndexLifecycleHttpSummary configureAutoStart(
            final String indexId,
            final boolean autoStart,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext,
            final SearchConflictAuthority.PhysicalExecutionPermit permit) {
        return IndexLifecycleHttpSummary.from(service.configureAutoStart(indexId, autoStart,
                context(session, snapshot, authenticationContext, conflictContext, permit), quotaPolicy));
    }

    /**
     * Attempts startup auto-open for all configured indexes using catalog and index-local state as
     * source of truth.
     *
     * <p>One non-critical index failure is recorded in the returned bounded report and does not
     * abort the remaining startup sequence. Authorization and policy checks are evaluated with the
     * supplied startup session and identity snapshot.</p>
     *
     * @param session authenticated startup subject
     * @param snapshot identity snapshot
     * @return bounded startup auto-start report
     */
    public IndexAutoStartReport autoStartConfiguredIndexes(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot) {
        return service.autoStartConfiguredIndexes(context(session, snapshot), quotaPolicy);
    }

    /**
     * Binds one already-authorized global pipeline template reference to an index-local snapshot.
     *
     * @param indexId index id
     * @param templateRef validated template reference
     * @param session authenticated subject
     * @param snapshot identity snapshot
     * @return safe lifecycle summary for the mutated index
     */
    public IndexLifecycleHttpSummary bindPipelineTemplate(
            final String indexId,
            final PipelineTemplateRef templateRef,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot) {
        return bindPipelineTemplate(indexId, templateRef, session, snapshot,
                AuthorizationAuthenticationContext.unknown(), ConflictContext.empty());
    }

    /**
     * Binds a pipeline template under verified transport and conflict context.
     *
     * @param indexId physical index ID
     * @param templateRef authorized global template reference
     * @param session authenticated subject
     * @param snapshot current identity snapshot
     * @param authenticationContext trusted transport evidence
     * @param conflictContext current browser assignment
     * @return safe lifecycle summary
     */
    public IndexLifecycleHttpSummary bindPipelineTemplate(
            final String indexId,
            final PipelineTemplateRef templateRef,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext) {
        return bindPipelineTemplate(indexId, templateRef, session, snapshot, authenticationContext,
                conflictContext, null);
    }

    /**
     * Binds a pipeline template with a live browser execution proof when required by policy.
     *
     * @param indexId physical index ID
     * @param templateRef authorized global template reference
     * @param session authenticated subject
     * @param snapshot current identity snapshot
     * @param authenticationContext trusted transport evidence
     * @param conflictContext current browser assignment
     * @param permit live proof for a protected target, or null when unprotected
     * @return safe lifecycle summary
     */
    public IndexLifecycleHttpSummary bindPipelineTemplate(
            final String indexId,
            final PipelineTemplateRef templateRef,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext,
            final SearchConflictAuthority.PhysicalExecutionPermit permit) {
        final IndexOperationContext operationContext = context(
                session, snapshot, authenticationContext, conflictContext, permit);
        return IndexLifecycleHttpSummary.from(service.bindIndexPipelineTemplate(
                indexId,
                List.of(templateRef),
                operationContext));
    }

    /**
     * Checks whether the caller may configure an index-local pipeline without loading or
     * materializing a global pipeline template.
     *
     * @param indexId target index id
     * @param session authenticated subject
     * @param snapshot identity snapshot
     * @return {@code true} when the caller may configure the index pipeline
     */
    public boolean isPipelineTemplateBindingAuthorized(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot) {
        return isPipelineTemplateBindingAuthorized(indexId, session, snapshot,
                AuthorizationAuthenticationContext.unknown(), ConflictContext.empty());
    }

    /**
     * Checks pipeline configuration authority under verified transport and conflict context.
     *
     * @param indexId physical index ID
     * @param session authenticated subject
     * @param snapshot current identity snapshot
     * @param authenticationContext trusted transport evidence
     * @param conflictContext current browser assignment
     * @return whether the current policy permits configuration
     */
    public boolean isPipelineTemplateBindingAuthorized(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext) {
        try {
            service.preauthorizeIndexPipelineConfiguration(indexId,
                    context(session, snapshot, authenticationContext, conflictContext));
            return true;
        } catch (final IllegalStateException | ServerCatalogFormatException | UncheckedIOException exception) {
            Objects.requireNonNull(exception, "exception");
            return false;
        }
    }

    /**
     * Creates a document-mutation service over this lifecycle service.
     *
     * @param authorizationService index authorization service
     * @param auditSink document mutation audit sink
     * @return service-backed T11 mutation service
     */
    public DocumentMutationService documentMutationService(
            final IndexAuthorizationService authorizationService,
            final DocumentMutationAuditSink auditSink) {
        return new DocumentMutationService(
                service.documentMutationAccess(),
                Objects.requireNonNull(authorizationService, "authorizationService"),
                auditSink,
                clock);
    }

    /**
     * Creates a search service over this lifecycle service.
     *
     * @param authorizationService index authorization service
     * @param auditSink search audit sink
     * @param authorizationRefresh trusted current identity and browser-session reader
     * @return service-backed T12 search service
     */
    public ServerSearchService searchService(
            final IndexAuthorizationService authorizationService,
            final ServerSearchAuditSink auditSink,
            final SearchAuthorizationSource authorizationRefresh) {
        return new ServerSearchService(
                service.searchAccess(),
                Objects.requireNonNull(authorizationService, "authorizationService"),
                auditSink,
                clock,
                Objects.requireNonNull(authorizationRefresh, "authorizationRefresh"));
    }

    /**
     * Creates a search service using the server-scoped browser conflict authority.
     *
     * @param authorizationService index authorization service
     * @param auditSink search audit sink
     * @param conflictAuthority shared conflict authority
     * @param bindingValidator live browser-session validator
     * @param authorizationRefresh trusted current identity and browser-session reader
     * @return service-backed T12 search service
     */
    public ServerSearchService searchService(
            final IndexAuthorizationService authorizationService,
            final ServerSearchAuditSink auditSink,
            final SearchConflictAuthority conflictAuthority,
            final SearchConflictAuthority.BindingValidator bindingValidator,
            final SearchAuthorizationSource authorizationRefresh) {
        return new ServerSearchService(
                service.searchAccess(),
                Objects.requireNonNull(authorizationService, "authorizationService"),
                auditSink,
                ServerSearchLimits.defaults(),
                clock,
                Objects.requireNonNull(conflictAuthority, "conflictAuthority"),
                Objects.requireNonNull(bindingValidator, "bindingValidator"),
                Objects.requireNonNull(authorizationRefresh, "authorizationRefresh"),
                true);
    }

    /**
     * Creates a governed delete-by-query service over this lifecycle service.
     *
     * @param authorizationService index authorization service
     * @param mutationService document mutation service
     * @param auditSink document mutation audit sink
     * @return service-backed T13 governance service
     */
    public DeleteByQueryGovernanceService deleteByQueryGovernanceService(
            final IndexAuthorizationService authorizationService,
            final DocumentMutationService mutationService,
            final DocumentMutationAuditSink auditSink) {
        return new DeleteByQueryGovernanceService(
                service.documentMutationAccess(),
                Objects.requireNonNull(authorizationService, "authorizationService"),
                Objects.requireNonNull(mutationService, "mutationService"),
                auditSink,
                clock);
    }

    /**
     * Creates an operational service over this lifecycle service.
     *
     * @param readinessSupplier server readiness supplier
     * @param catalogRegistry catalog registry
     * @param identityRepository identity repository
     * @param secretProviderRegistry secret provider registry
     * @param auditSink operational audit sink
     * @return service-backed T15 operational service
     */
    public OperationalService operationalService(
            final Supplier<EgothorServerReadinessSnapshot> readinessSupplier,
            final IndexCatalogRegistry catalogRegistry,
            final IdentityRepository identityRepository,
            final SecretProviderRegistry secretProviderRegistry,
            final OperationalAuditSink auditSink) {
        return new OperationalService(
                Objects.requireNonNull(readinessSupplier, "readinessSupplier"),
                Objects.requireNonNull(catalogRegistry, "catalogRegistry"),
                Objects.requireNonNull(identityRepository, "identityRepository"),
                Objects.requireNonNull(secretProviderRegistry, "secretProviderRegistry"),
                service,
                auditSink,
                clock);
    }

    private IndexOperationContext context(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot) {
        return context(session, snapshot, AuthorizationAuthenticationContext.unknown(), ConflictContext.empty());
    }

    private IndexOperationContext context(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext) {
        return context(session, snapshot, authenticationContext, conflictContext, null);
    }

    private IndexOperationContext context(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext,
            final SearchConflictAuthority.PhysicalExecutionPermit permit) {
        return new IndexOperationContext(
                session,
                snapshot,
                authenticationContext,
                conflictContext,
                clock.instant(),
                permit);
    }

    private static List<IndexFieldDescriptor> standardFields() {
        return List.of(new IndexFieldDescriptor(
                STANDARD_FIELD_NAME,
                0,
                IndexFieldType.TEXT,
                true,
                false,
                false,
                false,
                "pipe-1",
                EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH)));
    }

    private static PipelineSnapshotDescriptor standardSnapshot(final PipelineTemplateRef reference) {
        return standardSnapshot(reference.pipelineId());
    }

    private static PipelineSnapshotDescriptor standardSnapshot(final String sourceTemplateId) {
        final PipelineDescriptor descriptor = PipelineDescriptor.create(
                "plain-text-default",
                "plain-text",
                List.of(),
                List.of("lowercase"),
                List.of(),
                "und",
                "LOWERCASE",
                "NONE",
                "",
                "",
                "",
                Map.of());
        return new PipelineSnapshotDescriptor(
                descriptor,
                descriptor.fingerprint(),
                new PipelineSnapshotOrigin(
                        sourceTemplateId,
                        1,
                        descriptor.fingerprint(),
                        descriptor.fingerprint(),
                        Instant.parse("2026-06-07T00:00:00Z"),
                        false));
    }

    private static CatalogSecurityDescriptor unrestrictedSecurity() {
        return new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor("PUBLIC", 1, List.of()),
                new CatalogIntegrityDescriptor("REVIEWED", 1, false, List.of()),
                new CatalogConflictDescriptor("none", "none"),
                new IndexAuthorizationDescriptor(
                        List.of(),
                        ExistenceHidingMode.REVEAL_DENIAL,
                        AcceptedAuthenticationPolicy.unrestricted(),
                        ConfidentialityPolicy.disabled(),
                        IntegrityPolicy.disabled(),
                        ConflictPolicy.disabled()));
    }

    /**
     * Safe lifecycle summary for transport adaptation.
     *
     * @param indexId index id
     * @param state safe catalog state
     * @param maySearch whether the current caller may search this visible index
     * @param searchUnavailableReason closed safe reason when {@code maySearch} is false
     */
    public record IndexLifecycleHttpSummary(
            String indexId,
            String state,
            boolean maySearch,
            String searchUnavailableReason) {

        private static IndexLifecycleHttpSummary from(final IndexLocalConfig config) {
            return new IndexLifecycleHttpSummary(
                    config.indexId(),
                    config.payload().state().name(),
                    false,
                    unavailableReason(config));
        }

        private static IndexLifecycleHttpSummary from(final IndexLifecycleService.IndexVisibilitySummary summary) {
            return new IndexLifecycleHttpSummary(
                    summary.config().indexId(),
                    summary.config().payload().state().name(),
                    summary.maySearch(),
                    summary.maySearch() ? null : unavailableReason(summary.config()));
        }

        private static String unavailableReason(final IndexLocalConfig config) {
            if (config.payload().state() != CatalogIndexState.OPEN) {
                return "INDEX_NOT_OPEN";
            }
            return "SEARCH_NOT_AVAILABLE";
        }
    }
}
