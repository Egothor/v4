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

package org.egothor.server.internal.http;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.internal.audit.BoundedAuditReadService;
import org.egothor.server.internal.audit.DocumentMutationAuditBridge;
import org.egothor.server.internal.audit.IndexLifecycleAuditBridge;
import org.egothor.server.internal.audit.OperationalAuditBridge;
import org.egothor.server.internal.audit.SearchAuditBridge;
import org.egothor.server.internal.audit.SecurityAdministrationAuditBridge;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.metaindex.MetaIndexAdministrationService;
import org.egothor.server.internal.metaindex.MetaIndexSelectionService;
import org.egothor.server.internal.catalog.CatalogKeyReferenceRecord;
import org.egothor.server.internal.catalog.CatalogKeyReferenceState;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.document.DocumentMutationAuditSink;
import org.egothor.server.internal.document.DocumentMutationService;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService;
import org.egothor.server.internal.documentserver.DocumentServerVerificationMaterialExportService;
import org.egothor.server.internal.governance.DeleteByQueryGovernanceService;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.FileIdentityRepository;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.LocalAccountRecoveryService;
import org.egothor.server.internal.identity.RecoveryDeliveryProvider;
import org.egothor.server.internal.identity.RecoveryDeliveryProviderFactory;
import org.egothor.server.internal.identity.RecoveryRequestThrottle;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.identity.TransportAuthenticationFacade;
import org.egothor.server.internal.index.IndexAutoStartReport;
import org.egothor.server.internal.index.IndexLifecycleHttpFacade;
import org.egothor.server.internal.index.IndexOwnerAdministrationService;
import org.egothor.server.internal.index.OperationalService;
import org.egothor.server.internal.lifecycle.InternalServerService;
import org.egothor.server.internal.lifecycle.InternalServiceState;
import org.egothor.server.internal.lifecycle.ServerRuntimeContext;
import org.egothor.server.internal.pipeline.PipelineAdministrationService;
import org.egothor.server.internal.search.ServerSearchAuditSink;
import org.egothor.server.internal.search.FederatedSearchCoordinator;
import org.egothor.server.internal.search.ServerSearchService;
import org.egothor.server.internal.search.SearchAuthorizationRefresh;
import org.egothor.server.internal.security.SecurityAdministrationAuditSink;
import org.egothor.server.internal.security.SecurityAdministrationService;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.EnvironmentSecretProvider;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.MonitoredKeyImportService;
import org.egothor.server.internal.secrets.SecretProviderRegistry;
import org.egothor.server.internal.secrets.SecretResolutionService;
import org.egothor.server.internal.secrets.ZeroEchoSecretProvider;
import org.egothor.server.lifecycle.EgothorServerLifecycleState;
import org.egothor.server.lifecycle.EgothorServerReadinessSnapshot;

/**
 * Explicit runtime composition for the route-backed HTTP daemon assembly.
 *
 * <p>The assembly wires existing service-backed route facades, request limit enforcement,
 * authentication, authorization, audit bridges, readiness, auto-start, and transport lifecycle. It
 * does not discover classes dynamically, create frontend assets, terminate direct TLS/mTLS, or
 * implement OIDC/SAML identity protocols.</p>
 */
public final class HttpRuntimeAssembly {

    private static final String ZEROECHO_KEYRING = "security/bootstrap-zeroecho.keyring";
    private static final String BOOTSTRAP_ROLE_ID = "root-admin";
    private static final String BOOTSTRAP_EXTENSION_KEY = "bootstrap";

    private final List<InternalServerService> services;
    private final MutableReadinessSupplier readinessSupplier;

    private HttpRuntimeAssembly(
            final List<InternalServerService> services,
            final MutableReadinessSupplier readinessSupplier) {
        this.services = List.copyOf(services);
        this.readinessSupplier = Objects.requireNonNull(readinessSupplier, "readinessSupplier");
    }

    /**
     * Creates a route-backed HTTP runtime assembly.
     *
     * @param configuration validated server configuration
     * @param logger bounded runtime logger
     * @param clock runtime clock
     * @return runtime assembly
     */
    public static HttpRuntimeAssembly create(
            final EgothorServerConfiguration configuration,
            final Logger logger,
            final Clock clock) {
        return create(configuration, logger, clock, System::getenv);
    }

    /**
     * Creates a route-backed assembly with explicit access to the process environment.
     * The resulting service list owns and closes its ZeroEcho provider on shutdown.
     *
     * @param configuration validated server configuration
     * @param logger bounded runtime logger
     * @param clock runtime clock
     * @param environment source of the ZeroEcho keyring password
     * @return runtime assembly
     */
    @SuppressWarnings("PMD.UseTryWithResources") // Ownership transfers to the first lifecycle service on success.
    public static HttpRuntimeAssembly create(
            final EgothorServerConfiguration configuration,
            final Logger logger,
            final Clock clock,
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        final EgothorServerConfiguration config = Objects.requireNonNull(configuration, "configuration");
        final Logger runtimeLogger = Objects.requireNonNull(logger, "logger");
        final Clock runtimeClock = Objects.requireNonNull(clock, "clock");
        final Path serverRoot = config.serverRoot();
        final FileIdentityRepository identityRepository = new FileIdentityRepository(serverRoot);
        final IndexCatalogRegistry catalogRegistry = new IndexCatalogRegistry(serverRoot);
        final SecretProviderRegistry secretProviderRegistry = SecretProviderRegistry.defaults(
                environment,
                serverRoot.resolve(ZEROECHO_KEYRING));
        boolean assembled = false;
        FederatedSearchCoordinator federatedSearch = null;
        try {
            final SecretResolutionService secretResolutionService = new SecretResolutionService(secretProviderRegistry);
            final SecurityAdministrationAuditSink securityAuditSink =
                    SecurityAdministrationAuditBridge.regulated(serverRoot, runtimeClock);
            final TransportAuthenticationFacade transportAuthentication = transportAuthentication(
                    config,
                    identityRepository,
                    secretResolutionService,
                    catalogRegistry,
                    securityAuditSink,
                    runtimeClock);
            final SearchConflictAuthority searchConflictAuthority =
                    new SearchConflictAuthority(Math.min(
                            config.browserSessions().maxSessions(),
                            SearchConflictAuthority.DEFAULT_MAX_BINDINGS));
            final BrowserSessionStore browserSessions = new BrowserSessionStore(
                    config.browserSessions(),
                    runtimeClock,
                    new SecureRandom(),
                    transportAuthentication,
                    securityAuditSink,
                    searchConflictAuthority);
            final HttpTransportAuthenticator authenticator = HttpTransportAuthenticator.combined(
                    config,
                    runtimeClock,
                    transportAuthentication,
                    browserSessions);
            final IndexAuthorizationService authorizationService = new IndexAuthorizationService();
            final MetaIndexAdministrationService metaIndexAdministration = new MetaIndexAdministrationService(
                    catalogRegistry, authorizationService, searchConflictAuthority,
                    browserSessions::isLiveSearchBinding, securityAuditSink, runtimeClock);
            final PipelineAdministrationService pipelineAdministration =
                    new PipelineAdministrationService(serverRoot, runtimeClock);
            final IndexLifecycleHttpFacade lifecycleFacade = IndexLifecycleHttpFacade.create(
                    serverRoot,
                    authorizationService,
                    IndexLifecycleAuditBridge.regulated(serverRoot, runtimeClock),
                    pipelineAdministration::materializeAuthorizedReference,
                    config.indexQuotas(),
                    runtimeClock);
            final MetaIndexSelectionService metaIndexSelection = new MetaIndexSelectionService(
                    catalogRegistry, authorizationService, searchConflictAuthority,
                    browserSessions::isLiveSearchBinding, lifecycleFacade::hasOpenRuntimeHandle);
            final DocumentMutationAuditSink mutationAudit =
                    DocumentMutationAuditBridge.regulated(serverRoot, runtimeClock);
            final DocumentMutationService documentMutationService = lifecycleFacade.documentMutationService(
                    authorizationService,
                    mutationAudit);
            final ServerSearchAuditSink searchAudit = SearchAuditBridge.regulated(serverRoot, runtimeClock);
            final SearchAuthorizationRefresh searchAuthorizationRefresh = new SearchAuthorizationRefresh(
                    identityRepository::load, runtimeClock, browserSessions::isLiveSearchBinding);
            final ServerSearchService searchService = lifecycleFacade.searchService(
                    authorizationService,
                    searchAudit,
                    searchConflictAuthority,
                    browserSessions::isLiveSearchBinding,
                    searchAuthorizationRefresh);
            federatedSearch = new FederatedSearchCoordinator(
                    metaIndexSelection, searchService, searchAuthorizationRefresh, runtimeClock,
                    config.federatedSearch().globalActiveBranches(),
                    config.federatedSearch().globalQueuedBranches(),
                    config.federatedSearch().perRequestBranches(),
                    HttpTransportLimits.defaults().maxSearchHits());
            browserSessions.setSearchCacheInvalidator(federatedSearch::invalidateBrowserCache);
            final DeleteByQueryGovernanceService governanceService = lifecycleFacade.deleteByQueryGovernanceService(
                    authorizationService,
                    documentMutationService,
                    mutationAudit);
            final IndexOwnerAdministrationService ownerAdministration = new IndexOwnerAdministrationService(
                    serverRoot,
                    authorizationService,
                    IndexLifecycleAuditBridge.regulated(serverRoot, runtimeClock),
                    config.indexQuotas(),
                    runtimeClock);
            final SecurityAdministrationService securityAdministration = new SecurityAdministrationService(
                    identityRepository,
                    catalogRegistry,
                    securityAuditSink,
                    runtimeClock,
                    ownerAdministration,
                    secretProviderRegistry,
                    new MonitoredKeyImportService(serverRoot.resolve("imports"), 1_048_576L),
                    new BoundedAuditReadService(serverRoot),
                    transportAuthentication,
                    new org.egothor.server.internal.index.IndexSecurityMutationAccess(serverRoot, catalogRegistry));
            final MutableReadinessSupplier readinessSupplier = new MutableReadinessSupplier();
            final OperationalService operationalService = lifecycleFacade.operationalService(
                    readinessSupplier,
                    catalogRegistry,
                    identityRepository,
                    secretProviderRegistry,
                    OperationalAuditBridge.regulated(serverRoot, runtimeClock));
            final RecoveryDeliveryProvider recoveryDeliveryProvider =
                    RecoveryDeliveryProviderFactory.create(config.recoveryDelivery());
            final LocalAccountRecoveryService localAccountRecoveryService = new LocalAccountRecoveryService(
                    identityRepository,
                    secretProviderRegistry,
                    securityAuditSink,
                    runtimeClock,
                    new SecureRandom(),
                    KeyReferenceKind.ZEROECHO,
                    recoveryDeliveryProvider,
                    RecoveryRequestThrottle.defaults(runtimeClock));
            final ServiceBackedHttpApplicationFacade applicationFacade = new ServiceBackedHttpApplicationFacade(
                    lifecycleFacade,
                    documentMutationService,
                    searchService,
                    new DirectSearchDisclosureGuard(
                            catalogRegistry, authorizationService, searchAuthorizationRefresh,
                            searchConflictAuthority, browserSessions::isLiveSearchBinding, true),
                    governanceService,
                    securityAdministration,
                    localAccountRecoveryService,
                    DocumentServerTokenIssuerService.zeroEchoBacked(
                            secretProviderRegistry.provider(KeyReferenceKind.ZEROECHO),
                            securityAuditSink,
                            runtimeClock),
                    pipelineAdministration,
                    DocumentServerBackendIndexFromSourceService.configured(
                            config.documentServerIndexFromSource(),
                            documentMutationService,
                            runtimeClock),
                    runtimeClock);
            final HttpTransportLimits limits = HttpTransportLimits.defaults();
            final ActiveRequestRegistry activeRequests = new ActiveRequestRegistry(runtimeClock);
            final HttpTransportRouter router = new HttpTransportRouter(limits, activeRequests);
            final EgothorHttpApi api = new EgothorHttpApi(
                    authenticator,
                    identityRepository::load,
                    new ServiceBackedHttpOperationalFacade(operationalService),
                    applicationFacade,
                    new DocumentMutationStreamingWriter(documentMutationService),
                    new DocumentSourceStreamingWriter(documentMutationService),
                    new HttpIndexOperationGate(limits.maxActiveOperationsPerIndex()),
                    new HttpConcurrencyLimiter(limits),
                    activeRequests,
                    limits,
                    runtimeClock,
                    browserSessions,
                    config,
                    localAccountRecoveryService.selfServiceRecoveryState(),
                    new MetaIndexAdministrationHttpFacade(metaIndexAdministration, runtimeClock),
                    documentMutationService,
                    governanceService,
                    metaIndexSelection,
                    new MetaIndexSearchHttpFacade(federatedSearch, limits, searchService.limits(),
                            runtimeClock, searchAudit),
                    new PhysicalIndexConflictGate(catalogRegistry, identityRepository::load,
                            authorizationService, searchConflictAuthority,
                            browserSessions::isLiveSearchBinding,
                            new org.egothor.server.internal.index.IndexSecurityMutationAccess(
                                    serverRoot, catalogRegistry), runtimeClock));
            api.register(router);
            final StartupAutoStartService autoStartService = new StartupAutoStartService(
                    lifecycleFacade,
                    identityRepository,
                    runtimeLogger,
                    runtimeClock);
            final DocumentServerVerificationMaterialExportService verificationMaterialExportService =
                    DocumentServerVerificationMaterialExportService.zeroEchoBacked(
                            config.documentServerVerificationExport(),
                            secretProviderRegistry.provider(KeyReferenceKind.ZEROECHO),
                            identityRepository::load,
                            runtimeClock);
            final HttpTransportService transportService = new HttpTransportService(
                    new InetSocketAddress(config.bindHost(), config.port()),
                    router,
                    httpThreadFactory());
            final HttpRuntimeAssembly assembly = new HttpRuntimeAssembly(
                    List.of(new KeyringLifecycleService(
                            (ZeroEchoSecretProvider) secretProviderRegistry.provider(KeyReferenceKind.ZEROECHO)),
                            verificationMaterialExportService, autoStartService,
                            new FederatedSearchLifecycleService(federatedSearch), transportService),
                    readinessSupplier);
            assembled = true;
            return assembly;
        } finally {
            if (!assembled) {
                if (federatedSearch != null) {
                    federatedSearch.close();
                }
                secretProviderRegistry.close();
            }
        }
    }

    private static final class FederatedSearchLifecycleService implements InternalServerService {

        private final FederatedSearchCoordinator coordinator;
        private InternalServiceState state = InternalServiceState.CREATED;

        private FederatedSearchLifecycleService(final FederatedSearchCoordinator coordinator) {
            this.coordinator = coordinator;
        }

        @Override
        public String name() {
            return "federated-search";
        }

        @Override
        public void start(final ServerRuntimeContext context) {
            Objects.requireNonNull(context, "context");
            state = InternalServiceState.RUNNING;
        }

        @Override
        public void stop() {
            coordinator.close();
            state = InternalServiceState.STOPPED;
        }

        @Override
        public InternalServiceState state() {
            return state;
        }
    }

    private static final class KeyringLifecycleService implements InternalServerService {

        private final ZeroEchoSecretProvider provider;
        private InternalServiceState state = InternalServiceState.CREATED;

        private KeyringLifecycleService(final ZeroEchoSecretProvider provider) {
            this.provider = provider;
        }

        @Override
        public String name() {
            return "zeroecho-keyring";
        }

        @Override
        public void start(final ServerRuntimeContext context) {
            Objects.requireNonNull(context, "context");
            state = InternalServiceState.RUNNING;
        }

        @Override
        public void stop() {
            provider.close();
            state = InternalServiceState.STOPPED;
        }

        @Override
        public InternalServiceState state() {
            return state;
        }
    }

    /**
     * Returns the internal services that must be started by the application lifecycle.
     *
     * @return ordered internal services
     */
    public List<InternalServerService> services() {
        return services;
    }

    /**
     * Connects this assembly to the owning application readiness snapshot.
     *
     * @param supplier owning application readiness supplier
     */
    public void useReadinessSupplier(final Supplier<EgothorServerReadinessSnapshot> supplier) {
        readinessSupplier.use(Objects.requireNonNull(supplier, "supplier"));
    }

    private static TransportAuthenticationFacade transportAuthentication(
            final EgothorServerConfiguration configuration,
            final FileIdentityRepository identityRepository,
            final SecretResolutionService secretResolutionService,
            final IndexCatalogRegistry catalogRegistry,
            final SecurityAdministrationAuditSink securityAuditSink,
            final Clock clock) {
        final Map<String, KeyReference> references = activeKeyReferences(catalogRegistry);
        if (configuration.trustedProxy().enabled()) {
            return TransportAuthenticationFacade.apiKeyAndTrustedProxy(
                    identityRepository,
                    secretResolutionService,
                    configuration.runtimeMode(),
                    configuration.accessControlMode(),
                    clock,
                    references,
                    configuration.trustedProxy().externalProviderId(),
                    securityAuditSink);
        }
        return TransportAuthenticationFacade.apiKey(
                identityRepository,
                secretResolutionService,
                configuration.runtimeMode(),
                configuration.accessControlMode(),
                clock,
                references);
    }

    private static Map<String, KeyReference> activeKeyReferences(final IndexCatalogRegistry catalogRegistry) {
        final LinkedHashMap<String, KeyReference> references = new LinkedHashMap<>();
        for (final CatalogKeyReferenceRecord record : catalogRegistry.listKeyReferences()) {
            if (record.state() == CatalogKeyReferenceState.ACTIVE) {
                references.put(record.keyReferenceId(), KeyReference.parse(record.source()));
            }
        }
        return Map.copyOf(references);
    }

    @SuppressWarnings("PMD.DoNotUseThreads")
    private static ThreadFactory httpThreadFactory() {
        return Thread.ofVirtual().name("egothor-http-", 0).factory();
    }

    private static final class MutableReadinessSupplier implements Supplier<EgothorServerReadinessSnapshot> {

        private final AtomicReference<Supplier<EgothorServerReadinessSnapshot>> delegate;

        MutableReadinessSupplier() {
            this.delegate = new AtomicReference<>(() -> new EgothorServerReadinessSnapshot(
                        false,
                        EgothorServerLifecycleState.CREATED,
                        "EGOTHOR route-backed HTTP runtime is being assembled."));
        }

        void use(final Supplier<EgothorServerReadinessSnapshot> supplier) {
            delegate.set(Objects.requireNonNull(supplier, "supplier"));
        }

        @Override
        public EgothorServerReadinessSnapshot get() {
            return delegate.get().get();
        }
    }

    private static final class StartupAutoStartService implements InternalServerService {

        private final IndexLifecycleHttpFacade lifecycleFacade;
        private final FileIdentityRepository identityRepository;
        private final Logger logger;
        private final Clock clock;
        private InternalServiceState state;

        StartupAutoStartService(
                final IndexLifecycleHttpFacade lifecycleFacade,
                final FileIdentityRepository identityRepository,
                final Logger logger,
                final Clock clock) {
            this.lifecycleFacade = Objects.requireNonNull(lifecycleFacade, "lifecycleFacade");
            this.identityRepository = Objects.requireNonNull(identityRepository, "identityRepository");
            this.logger = Objects.requireNonNull(logger, "logger");
            this.clock = Objects.requireNonNull(clock, "clock");
            this.state = InternalServiceState.CREATED;
        }

        @Override
        public String name() {
            return "startup-auto-start";
        }

        @Override
        public void start(final ServerRuntimeContext context) {
            Objects.requireNonNull(context, "context");
            final IdentityRepositorySnapshot snapshot = identityRepository.load();
            final SubjectSession session = startupSession(snapshot, clock);
            final IndexAutoStartReport report = lifecycleFacade.autoStartConfiguredIndexes(session, snapshot);
            state = InternalServiceState.RUNNING;
            if (logger.isLoggable(Level.INFO)) {
                logger.log(Level.INFO, "Startup auto-start completed: attempted={0}, opened={1}, quotaSkipped={2},"
                        + " failedKeyProvider={3}, failedConfig={4}, failedAuthorizationPolicy={5}, failedOpen={6}.",
                        new Object[] {
                                Integer.valueOf(report.attempted()),
                                Integer.valueOf(report.opened()),
                                Integer.valueOf(report.skippedByQuota()),
                                Integer.valueOf(report.failedKeyProvider()),
                                Integer.valueOf(report.failedConfig()),
                                Integer.valueOf(report.failedAuthorizationPolicy()),
                                Integer.valueOf(report.failedOpen())});
            }
        }

        @Override
        public void stop() {
            state = InternalServiceState.STOPPED;
        }

        @Override
        public InternalServiceState state() {
            return state;
        }
    }

    private static SubjectSession startupSession(
            final IdentityRepositorySnapshot snapshot,
            final Clock clock) {
        final IdentitySubjectRecord subject = bootstrapSubject(snapshot);
        final Set<IdentityPermission> permissions = permissionsFor(subject, snapshot);
        if (permissions.isEmpty()) {
            throw new IllegalStateException("Bootstrapped root subject has no enabled role permissions.");
        }
        return new SubjectSession(
                "session-startup-autostart",
                subject.subjectId(),
                subject.securityDomainId(),
                AuthenticationMethod.API_KEY,
                "startup-runtime",
                clock.instant(),
                null,
                subject.maxClearanceLabel(),
                subject.maxClearanceRank(),
                subject.compartments(),
                subject.integrityLabel(),
                subject.integrityRank(),
                subject.roleIds(),
                subject.groupIds(),
                permissions);
    }

    private static IdentitySubjectRecord bootstrapSubject(final IdentityRepositorySnapshot snapshot) {
        IdentitySubjectRecord fallback = null;
        for (final IdentitySubjectRecord subject : snapshot.subjects()) {
            if (!subject.enabled()) {
                continue;
            }
            if ("true".equals(subject.extensionAttributes().get(BOOTSTRAP_EXTENSION_KEY))) {
                return subject;
            }
            if (subject.roleIds().contains(BOOTSTRAP_ROLE_ID)) {
                fallback = subject;
            }
        }
        if (fallback != null) {
            return fallback;
        }
        throw new IllegalStateException("Bootstrapped root subject is missing. Run egothor-server --init first.");
    }

    private static Set<IdentityPermission> permissionsFor(
            final IdentitySubjectRecord subject,
            final IdentityRepositorySnapshot snapshot) {
        final EnumSet<IdentityPermission> permissions = EnumSet.noneOf(IdentityPermission.class);
        for (final String roleId : subject.roleIds()) {
            for (final IdentityRoleRecord role : snapshot.roles()) {
                if (role.enabled() && role.roleId().equals(roleId)) {
                    permissions.addAll(role.permissions());
                }
            }
        }
        return Set.copyOf(permissions);
    }
}
