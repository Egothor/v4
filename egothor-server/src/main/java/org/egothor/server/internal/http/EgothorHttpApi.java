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

import com.sun.net.httpserver.HttpExchange;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorTrustedProxyConfiguration;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.IndexOperation;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.document.DocumentMutationContext;
import org.egothor.server.internal.document.DocumentMutationService;
import org.egothor.server.internal.document.DocumentMutationFailureReason;
import org.egothor.server.internal.document.DocumentMutationField;
import org.egothor.server.internal.document.DocumentMutationFieldType;
import org.egothor.server.internal.document.DocumentMutationResult;
import org.egothor.server.internal.document.DocumentMutationStatus;
import org.egothor.server.internal.document.DocumentMutationTrustContext;
import org.egothor.server.internal.governance.DeleteByQueryGovernanceService;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.RecoveryDeliveryState;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.index.OperationalAction;
import org.egothor.server.internal.index.OperationalComponentSummary;
import org.egothor.server.internal.index.OperationalReason;
import org.egothor.server.internal.index.OperationalResult;
import org.egothor.server.internal.index.OperationalStatus;
import org.egothor.server.internal.index.PhysicalIndexAccessDeniedException;
import org.egothor.server.internal.metaindex.MetaIndexSelectionService;
import org.egothor.server.internal.metaindex.SearchTargetAccess;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.security.SecurityAdministrationStatus;

final class EgothorHttpApi {

    private static final int DEFAULT_AUDIT_EVENT_LIMIT = 20;
    private static final int MAX_AUDIT_EVENT_LIMIT = 100;
    private static final int DEFAULT_EXTERNAL_ENROLLMENT_INVENTORY_LIMIT = 20;
    private static final int MAX_EXTERNAL_ENROLLMENT_INVENTORY_LIMIT = 100;
    private static final int DEFAULT_BROWSER_SESSION_LIMIT = 50;
    private static final int MAX_BROWSER_SESSION_LIMIT = 100;
    private static final String SEARCH_AUTHENTICATION_CONTEXT_ATTRIBUTE = "egothor.searchAuthenticationContext";

    private final HttpTransportAuthenticator authenticator;
    private final HttpIdentitySnapshotSource identitySnapshotSource;
    private final HttpOperationalFacade operationalFacade;
    private final HttpApplicationFacade applicationFacade;
    private final HttpStreamingDocumentWriter streamingDocumentWriter;
    private final HttpSourceDocumentWriter sourceDocumentWriter;
    private final HttpIndexOperationGate operationGate;
    private final HttpConcurrencyLimiter concurrencyLimiter;
    private final ActiveRequestRegistry activeRequests;
    private final HttpTransportLimits limits;
    private final Clock clock;
    private final BrowserSessionStore browserSessions;
    private final HttpAuthCapabilities authCapabilities;
    private final MetaIndexAdministrationHttpFacade metaIndexAdministration;
    private final DocumentMutationService streamMutationService;
    private final DeleteByQueryGovernanceService deleteByQueryGovernanceService;
    private final MetaIndexSelectionService metaIndexSelection;
    private final MetaIndexSearchHttpFacade metaIndexSearch;
    private final PhysicalIndexConflictGate physicalConflictGate;

    EgothorHttpApi(
            final HttpTransportAuthenticator authenticator,
            final HttpIdentitySnapshotSource identitySnapshotSource,
            final HttpOperationalFacade operationalFacade,
            final HttpApplicationFacade applicationFacade,
            final HttpStreamingDocumentWriter streamingDocumentWriter,
            final HttpSourceDocumentWriter sourceDocumentWriter,
            final HttpIndexOperationGate operationGate,
            final HttpConcurrencyLimiter concurrencyLimiter,
            final ActiveRequestRegistry activeRequests,
            final HttpTransportLimits limits,
            final Clock clock,
            final EgothorServerConfiguration configuration) {
        this(
                authenticator,
                identitySnapshotSource,
                operationalFacade,
                applicationFacade,
                streamingDocumentWriter,
                sourceDocumentWriter,
                operationGate,
                concurrencyLimiter,
                activeRequests,
                limits,
                clock,
                BrowserSessionStore.disabled(),
                configuration);
    }

    EgothorHttpApi(
            final HttpTransportAuthenticator authenticator,
            final HttpIdentitySnapshotSource identitySnapshotSource,
            final HttpOperationalFacade operationalFacade,
            final HttpApplicationFacade applicationFacade,
            final HttpStreamingDocumentWriter streamingDocumentWriter,
            final HttpSourceDocumentWriter sourceDocumentWriter,
            final HttpIndexOperationGate operationGate,
            final HttpConcurrencyLimiter concurrencyLimiter,
            final ActiveRequestRegistry activeRequests,
            final HttpTransportLimits limits,
            final Clock clock,
            final BrowserSessionStore browserSessions,
            final EgothorServerConfiguration configuration) {
        this(
                authenticator,
                identitySnapshotSource,
                operationalFacade,
                applicationFacade,
                streamingDocumentWriter,
                sourceDocumentWriter,
                operationGate,
                concurrencyLimiter,
                activeRequests,
                limits,
                clock,
                browserSessions,
                configuration,
                RecoveryDeliveryState.UNAVAILABLE_MISSING_DELIVERY);
    }

    EgothorHttpApi(
            final HttpTransportAuthenticator authenticator,
            final HttpIdentitySnapshotSource identitySnapshotSource,
            final HttpOperationalFacade operationalFacade,
            final HttpApplicationFacade applicationFacade,
            final HttpStreamingDocumentWriter streamingDocumentWriter,
            final HttpSourceDocumentWriter sourceDocumentWriter,
            final HttpIndexOperationGate operationGate,
            final HttpConcurrencyLimiter concurrencyLimiter,
            final ActiveRequestRegistry activeRequests,
            final HttpTransportLimits limits,
            final Clock clock,
            final BrowserSessionStore browserSessions,
            final EgothorServerConfiguration configuration,
            final RecoveryDeliveryState selfServiceRecoveryState) {
        this(authenticator, identitySnapshotSource, operationalFacade, applicationFacade,
                streamingDocumentWriter, sourceDocumentWriter, operationGate, concurrencyLimiter,
                activeRequests, limits, clock, browserSessions, configuration,
                selfServiceRecoveryState, null, null, null, null);
    }

    EgothorHttpApi(
            final HttpTransportAuthenticator authenticator,
            final HttpIdentitySnapshotSource identitySnapshotSource,
            final HttpOperationalFacade operationalFacade,
            final HttpApplicationFacade applicationFacade,
            final HttpStreamingDocumentWriter streamingDocumentWriter,
            final HttpSourceDocumentWriter sourceDocumentWriter,
            final HttpIndexOperationGate operationGate,
            final HttpConcurrencyLimiter concurrencyLimiter,
            final ActiveRequestRegistry activeRequests,
            final HttpTransportLimits limits,
            final Clock clock,
            final BrowserSessionStore browserSessions,
            final EgothorServerConfiguration configuration,
            final RecoveryDeliveryState selfServiceRecoveryState,
            final MetaIndexAdministrationHttpFacade metaIndexAdministration,
            final DocumentMutationService streamMutationService,
            final DeleteByQueryGovernanceService deleteByQueryGovernanceService) {
        this(authenticator, identitySnapshotSource, operationalFacade, applicationFacade,
                streamingDocumentWriter, sourceDocumentWriter, operationGate, concurrencyLimiter,
                activeRequests, limits, clock, browserSessions, configuration, selfServiceRecoveryState,
                metaIndexAdministration, streamMutationService, deleteByQueryGovernanceService, null, null);
    }

    EgothorHttpApi(
            final HttpTransportAuthenticator authenticator,
            final HttpIdentitySnapshotSource identitySnapshotSource,
            final HttpOperationalFacade operationalFacade,
            final HttpApplicationFacade applicationFacade,
            final HttpStreamingDocumentWriter streamingDocumentWriter,
            final HttpSourceDocumentWriter sourceDocumentWriter,
            final HttpIndexOperationGate operationGate,
            final HttpConcurrencyLimiter concurrencyLimiter,
            final ActiveRequestRegistry activeRequests,
            final HttpTransportLimits limits,
            final Clock clock,
            final BrowserSessionStore browserSessions,
            final EgothorServerConfiguration configuration,
            final RecoveryDeliveryState selfServiceRecoveryState,
            final MetaIndexAdministrationHttpFacade metaIndexAdministration,
            final DocumentMutationService streamMutationService,
            final DeleteByQueryGovernanceService deleteByQueryGovernanceService,
            final MetaIndexSelectionService metaIndexSelection) {
        this(authenticator, identitySnapshotSource, operationalFacade, applicationFacade,
                streamingDocumentWriter, sourceDocumentWriter, operationGate, concurrencyLimiter,
                activeRequests, limits, clock, browserSessions, configuration, selfServiceRecoveryState,
                metaIndexAdministration, streamMutationService, deleteByQueryGovernanceService,
                metaIndexSelection, null);
    }

    EgothorHttpApi(
            final HttpTransportAuthenticator authenticator,
            final HttpIdentitySnapshotSource identitySnapshotSource,
            final HttpOperationalFacade operationalFacade,
            final HttpApplicationFacade applicationFacade,
            final HttpStreamingDocumentWriter streamingDocumentWriter,
            final HttpSourceDocumentWriter sourceDocumentWriter,
            final HttpIndexOperationGate operationGate,
            final HttpConcurrencyLimiter concurrencyLimiter,
            final ActiveRequestRegistry activeRequests,
            final HttpTransportLimits limits,
            final Clock clock,
            final BrowserSessionStore browserSessions,
            final EgothorServerConfiguration configuration,
            final RecoveryDeliveryState selfServiceRecoveryState,
            final MetaIndexAdministrationHttpFacade metaIndexAdministration,
            final DocumentMutationService streamMutationService,
            final DeleteByQueryGovernanceService deleteByQueryGovernanceService,
            final MetaIndexSelectionService metaIndexSelection,
            final MetaIndexSearchHttpFacade metaIndexSearch) {
        this(authenticator, identitySnapshotSource, operationalFacade, applicationFacade,
                streamingDocumentWriter, sourceDocumentWriter, operationGate, concurrencyLimiter,
                activeRequests, limits, clock, browserSessions, configuration, selfServiceRecoveryState,
                metaIndexAdministration, streamMutationService, deleteByQueryGovernanceService,
                metaIndexSelection, metaIndexSearch, null);
    }

    EgothorHttpApi(
            final HttpTransportAuthenticator authenticator,
            final HttpIdentitySnapshotSource identitySnapshotSource,
            final HttpOperationalFacade operationalFacade,
            final HttpApplicationFacade applicationFacade,
            final HttpStreamingDocumentWriter streamingDocumentWriter,
            final HttpSourceDocumentWriter sourceDocumentWriter,
            final HttpIndexOperationGate operationGate,
            final HttpConcurrencyLimiter concurrencyLimiter,
            final ActiveRequestRegistry activeRequests,
            final HttpTransportLimits limits,
            final Clock clock,
            final BrowserSessionStore browserSessions,
            final EgothorServerConfiguration configuration,
            final RecoveryDeliveryState selfServiceRecoveryState,
            final MetaIndexAdministrationHttpFacade metaIndexAdministration,
            final DocumentMutationService streamMutationService,
            final DeleteByQueryGovernanceService deleteByQueryGovernanceService,
            final MetaIndexSelectionService metaIndexSelection,
            final MetaIndexSearchHttpFacade metaIndexSearch,
            final PhysicalIndexConflictGate physicalConflictGate) {
        this.authenticator = Objects.requireNonNull(authenticator, "authenticator");
        this.identitySnapshotSource = Objects.requireNonNull(identitySnapshotSource, "identitySnapshotSource");
        this.operationalFacade = Objects.requireNonNull(operationalFacade, "operationalFacade");
        this.applicationFacade = Objects.requireNonNull(applicationFacade, "applicationFacade");
        this.streamingDocumentWriter = Objects.requireNonNull(streamingDocumentWriter, "streamingDocumentWriter");
        this.sourceDocumentWriter = Objects.requireNonNull(sourceDocumentWriter, "sourceDocumentWriter");
        this.operationGate = Objects.requireNonNull(operationGate, "operationGate");
        this.concurrencyLimiter = Objects.requireNonNull(concurrencyLimiter, "concurrencyLimiter");
        this.activeRequests = Objects.requireNonNull(activeRequests, "activeRequests");
        this.limits = Objects.requireNonNull(limits, "limits");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.browserSessions = Objects.requireNonNull(browserSessions, "browserSessions");
        this.authCapabilities = HttpAuthCapabilities.fromConfiguration(configuration, selfServiceRecoveryState);
        this.metaIndexAdministration = metaIndexAdministration;
        this.streamMutationService = streamMutationService;
        this.deleteByQueryGovernanceService = deleteByQueryGovernanceService;
        this.metaIndexSelection = metaIndexSelection;
        this.metaIndexSearch = metaIndexSearch;
        this.physicalConflictGate = physicalConflictGate;
    }

    void register(final HttpTransportRouter router) {
        if (metaIndexAdministration != null) {
            registerMetaIndexAdministration(router);
        }
        if (metaIndexSelection != null) {
            router.route("GET", "/v1/search-targets", HttpConcurrencyLimiter.HttpEndpointFamily.SEARCH,
                    this::searchTargets);
        }
        if (metaIndexSearch != null) {
            router.route("POST", "/v1/search", HttpConcurrencyLimiter.HttpEndpointFamily.SEARCH,
                    this::metaIndexSearch);
        }
        router.route("GET", "/v1/health/live", HttpConcurrencyLimiter.HttpEndpointFamily.OPERATIONS, this::liveness);
        router.route("GET", "/v1/health/ready", HttpConcurrencyLimiter.HttpEndpointFamily.OPERATIONS, this::readiness);
        router.route("POST", "/v1/auth/session", HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION,
                this::authenticateSession);
        router.route("GET", "/v1/auth/capabilities", HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION,
                this::authCapabilities);
        router.route("POST", "/v1/auth/local:login", HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION,
                this::localLogin);
        router.route("POST", "/v1/auth/session:logout", HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION,
                this::logout);
        router.route("GET", "/v1/session/current", HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION,
                this::currentSession);
        router.route("POST", "/v1/document-server/tokens",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::issueDocumentServerToken);
        router.routePattern("GET", "/v1/document-server/domains/{documentStoreDomainId}/permission-policy",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::documentServerPermissionPolicy);
        router.routePattern("POST", "/v1/document-server/domains/{documentStoreDomainId}/permission-policy",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::updateDocumentServerPermissionPolicy);
        router.route("GET", "/v1/security/browser-sessions",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::browserSessionList);
        router.route("POST", "/v1/security/browser-sessions:invalidate",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::invalidateBrowserSession);
        router.route("POST", "/v1/security/browser-sessions:invalidate-subject",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::invalidateSubjectBrowserSessions);
        router.route("GET", "/v1/operations/diagnostics/server",
                HttpConcurrencyLimiter.HttpEndpointFamily.OPERATIONS, this::serverDiagnostics);
        router.route("GET", "/v1/operations/requests/active",
                HttpConcurrencyLimiter.HttpEndpointFamily.OPERATIONS, this::activeRequestList);
        router.route("POST", "/v1/operations/requests:cancel",
                HttpConcurrencyLimiter.HttpEndpointFamily.OPERATIONS, this::cancelActiveRequest);
        router.route("GET", "/v1/indexes", HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::listIndexes);
        router.route("POST", "/v1/indexes", HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::createIndex);
        router.routePattern("GET", "/v1/indexes/{indexId}/diagnostics",
                HttpConcurrencyLimiter.HttpEndpointFamily.OPERATIONS, this::indexDiagnostics);
        router.routePattern("POST", "/v1/indexes/{indexId}/fsck",
                HttpConcurrencyLimiter.HttpEndpointFamily.OPERATIONS, this::fsck);
        router.routePattern("POST", "/v1/indexes/{indexId}:open",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::openIndex);
        router.routePattern("POST", "/v1/indexes/{indexId}:close",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::closeIndex);
        router.routePattern("POST", "/v1/indexes/{indexId}/auto-start",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::configureAutoStart);
        router.routePattern("DELETE", "/v1/indexes/{indexId}",
                HttpConcurrencyLimiter.HttpEndpointFamily.OPERATIONS, this::deleteIndex);
        router.routePattern("POST", "/v1/indexes/{indexId}/documents:put",
                HttpConcurrencyLimiter.HttpEndpointFamily.DOCUMENT_MUTATION, this::putDocument);
        router.routePattern("POST", "/v1/indexes/{indexId}/documents:stream",
                HttpConcurrencyLimiter.HttpEndpointFamily.DOCUMENT_MUTATION, this::streamDocuments);
        router.routePattern("POST", "/v1/indexes/{indexId}/documents:index-from-source",
                HttpConcurrencyLimiter.HttpEndpointFamily.DOCUMENT_MUTATION, this::indexDocumentsFromSource);
        router.routePattern("POST", "/v1/indexes/{indexId}/document-sources:stream",
                HttpConcurrencyLimiter.HttpEndpointFamily.DOCUMENT_MUTATION, this::streamDocumentSources);
        router.routePattern("POST", "/v1/indexes/{indexId}/search",
                HttpConcurrencyLimiter.HttpEndpointFamily.SEARCH, this::search);
        router.routePattern("POST", "/v1/indexes/{indexId}/delete-by-query",
                HttpConcurrencyLimiter.HttpEndpointFamily.GOVERNANCE, this::deleteByQuery);
        router.route("POST", "/v1/security/subjects",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::createSubject);
        router.route("GET", "/v1/security/subjects",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::listSubjects);
        router.route("POST", "/v1/security/subjects:disable",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::disableSubject);
        router.route("POST", "/v1/security/subjects:update-security",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::updateSubjectSecurity);
        router.route("POST", "/v1/security/subjects:update-contact",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::updateSubjectContact);
        router.route("POST", "/v1/security/subjects:issue-recovery",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::issueSubjectRecovery);
        router.route("POST", "/v1/security/subjects:invalidate-recovery",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::invalidateSubjectRecovery);
        router.routePattern("GET", "/v1/security/subjects/{subjectId}/recovery-state",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::subjectRecoveryState);
        router.route("POST", "/v1/auth/recovery:request",
                HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, this::requestRecovery);
        router.route("POST", "/v1/auth/recovery:confirm",
                HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, this::confirmRecovery);
        router.route("POST", "/v1/auth/recovery:complete-password",
                HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, this::completeRecoveryPassword);
        router.route("POST", "/v1/auth/recovery:complete-totp",
                HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, this::completeRecoveryTotp);
        router.route("POST", "/v1/security/session-assurance-policies",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::updateSessionAssurancePolicy);
        router.route("POST", "/v1/security/groups",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::createGroup);
        router.route("GET", "/v1/security/groups",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::listGroups);
        router.route("POST", "/v1/security/groups:disable",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::disableGroup);
        router.route("POST", "/v1/security/groups:add-subject",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::addSubjectToGroup);
        router.route("POST", "/v1/security/groups:remove-subject",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::removeSubjectFromGroup);
        router.route("POST", "/v1/security/roles",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::createRole);
        router.route("GET", "/v1/security/roles",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::listRoles);
        router.route("POST", "/v1/security/roles:disable",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::disableRole);
        router.route("POST", "/v1/security/roles:update-permissions",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::updateRolePermissions);
        router.route("POST", "/v1/security/roles:assign",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::assignRole);
        router.route("POST", "/v1/security/roles:revoke",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::revokeRole);
        router.route("GET", "/v1/security/permissions",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::permissionCatalog);
        router.route("GET", "/v1/security/external-bindings",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::listExternalBindings);
        router.route("POST", "/v1/security/external-bindings",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::createExternalBinding);
        router.route("POST", "/v1/security/external-bindings:update",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::updateExternalBinding);
        router.route("POST", "/v1/security/external-bindings:disable",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::disableExternalBinding);
        router.route("GET", "/v1/security/external-enrollment-policies",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::listExternalEnrollmentPolicies);
        router.route("POST", "/v1/security/external-enrollment-policies",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::createExternalEnrollmentPolicy);
        router.route("POST", "/v1/security/external-enrollment-policies:update",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::updateExternalEnrollmentPolicy);
        router.route("POST", "/v1/security/external-enrollment-policies:disable",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::disableExternalEnrollmentPolicy);
        router.route("GET", "/v1/security/external-enrollments",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::listExternalEnrollments);
        router.route("POST", "/v1/security/external-enrollments:approve",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::approveExternalEnrollment);
        router.route("POST", "/v1/security/external-enrollments:reject",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::rejectExternalEnrollment);
        router.route("POST", "/v1/security/external-enrollments:expire",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::expireExternalEnrollment);
        router.route("POST", "/v1/security/external-enrollments:simulate",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::simulateExternalEnrollment);
        router.route("GET", "/v1/security/audit-events",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::auditEvents);
        router.route("GET", "/v1/security/indexes",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::listIndexSecurity);
        router.route("POST", "/v1/security/indexes:transfer-owner",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::transferIndexOwner);
        router.route("POST", "/v1/security/indexes:grant-acl",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::grantIndexAcl);
        router.route("POST", "/v1/security/indexes:revoke-acl",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::revokeIndexAcl);
        router.route("POST", "/v1/security/indexes:update-confidentiality",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::updateIndexConfidentiality);
        router.route("POST", "/v1/security/indexes:update-integrity",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::updateIndexIntegrity);
        router.route("POST", "/v1/security/indexes:update-level-registries",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::updateIndexLevelRegistries);
        router.route("POST", "/v1/security/indexes:update-conflict",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::updateIndexConflict);
        router.route("POST", "/v1/security/indexes:update-accepted-authentication",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                this::updateIndexAcceptedAuthentication);
        router.route("GET", "/v1/security/key-providers",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::keyProviders);
        router.route("GET", "/v1/security/keys",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::adminKeys);
        router.route("GET", "/v1/security/keys/own",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::ownKeys);
        router.route("GET", "/v1/security/api-keys",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::apiKeys);
        router.route("POST", "/v1/security/api-keys:issue",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::issueApiKey);
        router.route("POST", "/v1/security/api-keys:disable",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::disableApiKey);
        router.route("POST", "/v1/security/keys:generate",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::generateKey);
        router.route("POST", "/v1/security/keys:import",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::importKey);
        router.route("POST", "/v1/security/keys:assign",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::assignKey);
        router.route("POST", "/v1/security/keys:disable-own",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::disableOwnKey);
        router.route("POST", "/v1/security/keys:delete-own",
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, this::deleteOwnKey);
        router.route("GET", "/v1/pipelines/components",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::pipelineComponents);
        router.route("POST", "/v1/pipelines/components:update-simulation-policy",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::updatePipelineComponentSimulationPolicy);
        router.route("GET", "/v1/pipelines/templates",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::pipelineTemplates);
        router.routePattern("GET", "/v1/pipelines/templates/{templateId}",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::pipelineTemplate);
        router.route("POST", "/v1/pipelines/templates",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::createPipelineTemplate);
        router.route("POST", "/v1/pipelines/templates:update",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::updatePipelineTemplate);
        router.route("POST", "/v1/pipelines/templates:activate",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::activatePipelineTemplate);
        router.route("POST", "/v1/pipelines/templates:deprecate",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::deprecatePipelineTemplate);
        router.route("POST", "/v1/pipelines/templates:disable",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::disablePipelineTemplate);
        router.routePattern("POST", "/v1/indexes/{indexId}/pipeline:bind-template",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::bindPipelineTemplate);
        router.routePattern("POST", "/v1/pipelines/templates/{templateId}:simulate",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::simulatePipelineTemplate);
        router.route("POST", "/v1/pipelines/descriptors:simulate",
                HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, this::simulatePipelineDescriptor);
    }

    private void registerMetaIndexAdministration(final HttpTransportRouter router) {
        final HttpConcurrencyLimiter.HttpEndpointFamily family =
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION;
        router.route("GET", "/v1/admin/metaindexes", family,
                (exchange, identity) -> metaIndexRequest(exchange, identity,
                        MetaIndexAdministrationHttpFacade.Operation.LIST, false));
        router.route("POST", "/v1/admin/metaindexes", family,
                (exchange, identity) -> metaIndexRequest(exchange, identity,
                        MetaIndexAdministrationHttpFacade.Operation.CREATE, true));
        router.route("GET", "/v1/admin/metaindexes/eligible-indexes", family,
                (exchange, identity) -> metaIndexRequest(exchange, identity,
                        MetaIndexAdministrationHttpFacade.Operation.INVENTORY, false));
        router.routePattern("GET", "/v1/admin/metaindexes/{metaIndexId}", family,
                (exchange, identity) -> metaIndexRequest(exchange, identity,
                        MetaIndexAdministrationHttpFacade.Operation.GET, false));
        router.routePattern("PUT", "/v1/admin/metaindexes/{metaIndexId}", family,
                (exchange, identity) -> metaIndexRequest(exchange, identity,
                        MetaIndexAdministrationHttpFacade.Operation.UPDATE, true));
        router.routePattern("DELETE", "/v1/admin/metaindexes/{metaIndexId}", family,
                (exchange, identity) -> metaIndexRequest(exchange, identity,
                        MetaIndexAdministrationHttpFacade.Operation.DELETE, true));
        router.routePattern("POST", "/v1/admin/metaindexes/{metaIndexId}/members", family,
                (exchange, identity) -> metaIndexRequest(exchange, identity,
                        MetaIndexAdministrationHttpFacade.Operation.ADD_MEMBER, true));
        router.routePattern("PUT", "/v1/admin/metaindexes/{metaIndexId}/members", family,
                (exchange, identity) -> metaIndexRequest(exchange, identity,
                        MetaIndexAdministrationHttpFacade.Operation.UPDATE_WEIGHT, true));
        router.routePattern("DELETE", "/v1/admin/metaindexes/{metaIndexId}/members", family,
                (exchange, identity) -> metaIndexRequest(exchange, identity,
                        MetaIndexAdministrationHttpFacade.Operation.REMOVE_MEMBER, true));
    }

    private HttpTransportResponse metaIndexRequest(
            final HttpExchange exchange,
            final HttpRequestIdentity identity,
            final MetaIndexAdministrationHttpFacade.Operation operation,
            final boolean hasBody) throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = hasBody ? readBody(exchange) : null;
        final Object routeId = exchange.getAttribute("metaIndexId");
        final String groupId = routeId instanceof String id ? id : null;
        final SearchBrowserBinding browserBinding =
                (SearchBrowserBinding) exchange.getAttribute(BrowserSessionStore.SEARCH_BINDING_ATTRIBUTE);
        final AuthorizationAuthenticationContext authenticationContext =
                (AuthorizationAuthenticationContext) exchange.getAttribute(SEARCH_AUTHENTICATION_CONTEXT_ATTRIBUTE);
        final HttpRequestIdentity verifiedIdentity = identity.withAuthentication(browserBinding, authenticationContext);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> metaIndexAdministration.execute(
                        session, identitySnapshotSource.load(), verifiedIdentity, operation, groupId, body));
    }

    private HttpTransportResponse liveness(final HttpExchange ignored, final HttpRequestIdentity identity) {
        return operational(operationalFacade.liveness(anonymous(identity)), identity);
    }

    private HttpTransportResponse readiness(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final boolean detailed = "true".equals(queryValue(exchange, "details"));
        final SubjectSession session = detailed ? authenticated(exchange, identity) : anonymous(identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return operational(operationalFacade.readiness(session, detailed), identity);
    }

    private HttpTransportResponse serverDiagnostics(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return operational(operationalFacade.serverDiagnostics(session), identity);
    }

    private HttpTransportResponse activeRequestList(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        if (!hasOperationsPermission(session)) {
            return HttpTransportRouter.error(
                    403,
                    "AUTHORIZATION_DENIED",
                    "Active request diagnostics are unavailable.",
                    identity,
                    false);
        }
        return guarded(
                HttpConcurrencyLimiter.HttpEndpointFamily.OPERATIONS,
                identity,
                () -> activeRequestList(identity));
    }

    private HttpTransportResponse cancelActiveRequest(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        if (!hasServerAdminPermission(session)) {
            return HttpTransportRouter.error(
                    403,
                    "AUTHORIZATION_DENIED",
                    "Active request cancellation is unavailable.",
                    identity,
                    false);
        }
        final String body = readBody(exchange);
        return guarded(
                HttpConcurrencyLimiter.HttpEndpointFamily.OPERATIONS,
                identity,
                () -> cancelActiveRequestGuarded(session, identity, body));
    }

    private HttpTransportResponse indexDiagnostics(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String indexId = indexId(exchange);
        final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
        if (!probePhysical(session, trusted, indexId, IndexOperation.INDEX_READ_DIAGNOSTICS)) {
            return unavailablePhysicalTarget(identity);
        }
        final HttpRequestIdentity reserved = reservePhysical(
                session, trusted, indexId, IndexOperation.INDEX_READ_DIAGNOSTICS);
        return reserved == null ? unavailablePhysicalTarget(identity)
                : operational(operationalFacade.indexDiagnostics(
                        session, indexId, reserved.physicalSecurityExecution()), identity);
    }

    private HttpTransportResponse authenticateSession(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        if (browserSessions.enabled() && session.authenticationMethod() == AuthenticationMethod.EXTERNAL_EVIDENCE) {
            final Object bindingAttribute = exchange.getAttribute(
                    HttpTransportAuthenticator.EXTERNAL_BINDING_ID_ATTRIBUTE);
            if (!(bindingAttribute instanceof String externalBindingId)) {
                return unauthenticated(identity);
            }
            final BrowserSessionStore.LocalLoginResult login = browserSessions.externalLogin(
                    session,
                    externalBindingId,
                    identity);
            if (login.authenticated()) {
                final String cookie = browserSessions.sessionCookie(login.token(), login.expiresAt());
                return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, identity,
                        () -> applicationFacade.currentSession(login.session(), identity).withHeader("Set-Cookie", cookie));
            }
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, identity,
                () -> applicationFacade.authenticatedTransportSession(session, identity));
    }

    private HttpTransportResponse authCapabilities(final HttpExchange exchange, final HttpRequestIdentity identity) {
        Objects.requireNonNull(exchange, "exchange");
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, identity,
                () -> HttpTransportResponse.json(200, authCapabilities.json(identity, identitySnapshotSource.load())));
    }

    private HttpTransportResponse currentSession(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            if (hasCredentialEvidence(exchange)) {
                return unauthenticated(identity);
            }
            return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, identity,
                    () -> applicationFacade.anonymousCurrentSession(identity));
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, identity,
                () -> applicationFacade.currentSession(session, identity));
    }

    private HttpTransportResponse browserSessionList(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        if (!hasServerAdminPermission(session)) {
            return browserSessionAdministrationError(
                    SecurityAdministrationReason.SERVER_ADMIN_REQUIRED.name(),
                    identity);
        }
        final int limit;
        try {
            limit = browserSessionLimit(exchange);
        } catch (final IllegalArgumentException exception) {
            return HttpTransportRouter.error(
                    422,
                    "BROWSER_SESSION_LIMIT_INVALID",
                    "Browser session inventory limit is invalid.",
                    identity,
                    false);
        }
        return guarded(
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                identity,
                () -> browserSessionInventoryJson(browserSessions.listSessions(session, limit), identity));
    }

    private HttpTransportResponse invalidateBrowserSession(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        if (!hasServerAdminPermission(session)) {
            return browserSessionAdministrationError(
                    SecurityAdministrationReason.SERVER_ADMIN_REQUIRED.name(),
                    identity);
        }
        final String body = readBody(exchange);
        return guarded(
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                identity,
                () -> browserSessionMutationJson(
                        browserSessions.invalidateSession(
                                session,
                                HttpTransportJson.requireString(HttpTransportJson.parseObject(body), "sessionId", 64)),
                        identity));
    }

    private HttpTransportResponse invalidateSubjectBrowserSessions(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        if (!hasServerAdminPermission(session)) {
            return browserSessionAdministrationError(
                    SecurityAdministrationReason.SERVER_ADMIN_REQUIRED.name(),
                    identity);
        }
        final String body = readBody(exchange);
        return guarded(
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                identity,
                () -> browserSessionMutationJson(
                        browserSessions.invalidateSubjectSessions(
                                session,
                                HttpTransportJson.requireString(HttpTransportJson.parseObject(body), "subjectId", 64)),
                        identity));
    }

    private HttpTransportResponse localLogin(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, identity,
                () -> localLoginGuarded(body, identity));
    }

    private HttpTransportResponse localLoginGuarded(
            final String body,
            final HttpRequestIdentity identity) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final String username = HttpTransportJson.requireString(object, "username", 128);
        final String passwordText = HttpTransportJson.requireString(object, "password", 1024);
        final String totpText = HttpTransportJson.requireString(object, "totpCode", 16);
        final byte[] password = passwordText.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        final byte[] totp = totpText.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try {
            final BrowserSessionStore.LocalLoginResult login = browserSessions.login(username, password, totp, identity);
            if (!login.authenticated()) {
                return HttpTransportRouter.error(
                        401,
                        "AUTHENTICATION_FAILED",
                        "Authentication failed.",
                        identity,
                        false);
            }
            final String cookie = browserSessions.sessionCookie(login.token(), login.expiresAt());
            return applicationFacade.currentSession(login.session(), identity).withHeader("Set-Cookie", cookie);
        } finally {
            java.util.Arrays.fill(password, (byte) 0);
            java.util.Arrays.fill(totp, (byte) 0);
        }
    }

    private HttpTransportResponse logout(final HttpExchange exchange, final HttpRequestIdentity identity) {
        SubjectSession explicitSession = null;
        if (hasExplicitTransportCredentialEvidence(exchange)) {
            explicitSession = authenticated(exchange, identity);
            if (explicitSession == null) {
                return unauthenticated(identity);
            }
        }
        if (explicitSession == null && !browserSessions.acceptsCookieUnsafeRequest(exchange)) {
            return unauthenticated(identity);
        }
        final BrowserSessionStore.LogoutResult logout = browserSessions.logout(exchange);
        final String body = "{\"status\":\"LOGGED_OUT\",\"requestId\":" + HttpTransportJson.quote(identity.requestId())
                + ",\"correlationId\":" + HttpTransportJson.quote(identity.correlationId()) + "}";
        return HttpTransportResponse.json(200, body, Map.of("Set-Cookie", List.of(logout.clearingCookie())));
    }

    private HttpTransportResponse listIndexes(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            if (hasCredentialEvidence(exchange)) {
                return unauthenticated(identity);
            }
            return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, identity,
                    () -> applicationFacade.anonymousIndexList(identity));
        }
        final IdentityRepositorySnapshot snapshot = identitySnapshotSource.load();
        if (metaIndexSelection != null
                && !SearchTargetAccess.mayInspectPhysicalInventory(session, snapshot, clock.instant())) {
            return HttpTransportResponse.json(200, "{\"indexes\":[]}");
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, identity,
                () -> applicationFacade.listIndexes(session, snapshot, identity));
    }

    private HttpTransportResponse searchTargets(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final SearchBrowserBinding browserBinding =
                (SearchBrowserBinding) exchange.getAttribute(BrowserSessionStore.SEARCH_BINDING_ATTRIBUTE);
        final AuthorizationAuthenticationContext authenticationContext =
                (AuthorizationAuthenticationContext) exchange.getAttribute(SEARCH_AUTHENTICATION_CONTEXT_ATTRIBUTE);
        final MetaIndexSelectionService.Context context = new MetaIndexSelectionService.Context(
                session, identitySnapshotSource.load(),
                authenticationContext == null ? AuthorizationAuthenticationContext.unknown() : authenticationContext,
                browserBinding, clock.instant());
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SEARCH, identity, () -> {
            final List<MetaIndexSelectionService.SearchTarget> targets = metaIndexSelection.discover(context);
            final StringBuilder builder = new StringBuilder(32 + targets.size() * 64);
            builder.append("{\"targets\":[");
            for (int position = 0; position < targets.size(); position++) {
                if (position > 0) {
                    builder.append(',');
                }
                final MetaIndexSelectionService.SearchTarget target = targets.get(position);
                builder.append("{\"kind\":").append(HttpTransportJson.quote(target.kind()))
                        .append(",\"id\":").append(HttpTransportJson.quote(target.id()))
                        .append(",\"label\":").append(HttpTransportJson.quote(target.label()))
                        .append('}');
            }
            builder.append("]}");
            return HttpTransportResponse.json(200, builder.toString());
        });
    }

    private HttpTransportResponse createIndex(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, identity,
                () -> applicationFacade.createIndex(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse openIndex(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String indexId = indexId(exchange);
        final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, identity, () -> {
            if (!probePhysical(session, trusted, indexId, IndexOperation.INDEX_OPEN)) {
                return unavailablePhysicalTarget(identity);
            }
            final HttpRequestIdentity reserved = reservePhysical(session, trusted, indexId, IndexOperation.INDEX_OPEN);
            return reserved == null ? unavailablePhysicalTarget(identity)
                    : applicationFacade.openIndex(session, identitySnapshotSource.load(), reserved, indexId);
        });
    }

    private HttpTransportResponse closeIndex(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String indexId = indexId(exchange);
        final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, identity,
                () -> {
                    if (!probePhysical(session, trusted, indexId, IndexOperation.INDEX_CLOSE)) {
                        return unavailablePhysicalTarget(identity);
                    }
                    activeRequests.state(identity.requestId(), ActiveRequestState.DRAINING);
                    try (HttpIndexOperationGate.DrainLease lease = operationGate.beginDrain(
                            indexId,
                            Duration.ofMillis(limits.drainTimeoutMillis()))) {
                        if (!lease.accepted()) {
                            return HttpTransportRouter.error(409, "OPERATION_BUSY", "Index operation is busy.", identity, true);
                        }
                        final HttpRequestIdentity reserved = reservePhysical(
                                session, trusted, indexId, IndexOperation.INDEX_CLOSE);
                        return reserved == null ? unavailablePhysicalTarget(identity)
                                : applicationFacade.closeIndex(session, identitySnapshotSource.load(),
                                        reserved, indexId);
                    } catch (final InterruptedException exception) {
                        restoreInterrupt();
                        return HttpTransportRouter.error(503, "REQUEST_TIMEOUT", "Request timed out before mutation.", identity, true);
                    }
                });
    }

    private HttpTransportResponse configureAutoStart(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        final String indexId = indexId(exchange);
        final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, identity, () -> {
            if (!probePhysical(session, trusted, indexId, IndexOperation.INDEX_CONFIGURE_AUTOSTART)) {
                return unavailablePhysicalTarget(identity);
            }
            HttpTransportJson.parseObject(body);
            final HttpRequestIdentity reserved = reservePhysical(
                    session, trusted, indexId, IndexOperation.INDEX_CONFIGURE_AUTOSTART);
            return reserved == null ? unavailablePhysicalTarget(identity)
                    : applicationFacade.configureAutoStart(session, identitySnapshotSource.load(),
                            reserved, indexId, body);
        });
    }

    private HttpTransportResponse putDocument(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String indexId = indexId(exchange);
        final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.DOCUMENT_MUTATION, identity,
                () -> {
                    if (!mayStreamToTarget(session, trusted, indexId)
                            || !probePhysicalMutation(session, trusted, indexId,
                                    DocumentMutationTrustContext.ordinary(),
                                    IndexOperation.INDEX_ADD_DOCUMENT, IndexOperation.INDEX_UPDATE_DOCUMENT)) {
                        return unavailablePhysicalTarget(identity);
                    }
                    try (HttpIndexOperationGate.OperationLease lease = operationGate.beginWrite(indexId)) {
                        if (!lease.accepted()) {
                            return HttpTransportRouter.error(429, "WRITE_BUSY", "Index writer is busy.", identity, true);
                        }
                        final String body = readBody(exchange);
                        HttpTransportJson.parseObject(body);
                        final HttpRequestIdentity reserved = reservePhysicalMutation(session, trusted, indexId,
                                DocumentMutationTrustContext.ordinary(),
                                IndexOperation.INDEX_ADD_DOCUMENT, IndexOperation.INDEX_UPDATE_DOCUMENT);
                        if (reserved == null) {
                            return unavailablePhysicalTarget(identity);
                        }
                        return applicationFacade.putDocument(
                                session,
                                identitySnapshotSource.load(),
                                reserved,
                                indexId,
                                body);
                    } catch (final IOException exception) {
                        return HttpTransportRouter.error(400, "MALFORMED_REQUEST", "Request shape is invalid.", identity, false);
                    }
                });
    }

    private HttpTransportResponse indexDocumentsFromSource(
            final HttpExchange exchange,
            final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String indexId = indexId(exchange);
        final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.DOCUMENT_MUTATION, identity,
                () -> {
                    if (!mayPutAtTarget(session, trusted, indexId,
                            DocumentMutationTrustContext.documentServerBackedIndexing())
                            || !probePhysicalMutation(session, trusted, indexId,
                                    DocumentMutationTrustContext.documentServerBackedIndexing(),
                                    IndexOperation.INDEX_ADD_DOCUMENT, IndexOperation.INDEX_UPDATE_DOCUMENT)) {
                        return unavailablePhysicalTarget(identity);
                    }
                    try (HttpIndexOperationGate.OperationLease lease = operationGate.beginWrite(indexId)) {
                        if (!lease.accepted()) {
                            return HttpTransportRouter.error(429, "WRITE_BUSY", "Index writer is busy.", identity, true);
                        }
                        final String body = readBody(exchange);
                        HttpTransportJson.parseObject(body);
                        final HttpRequestIdentity reserved = reservePhysicalMutation(session, trusted, indexId,
                                DocumentMutationTrustContext.documentServerBackedIndexing(),
                                IndexOperation.INDEX_ADD_DOCUMENT, IndexOperation.INDEX_UPDATE_DOCUMENT);
                        if (reserved == null) {
                            return unavailablePhysicalTarget(identity);
                        }
                        return applicationFacade.indexDocumentsFromSource(
                                session,
                                identitySnapshotSource.load(),
                                reserved,
                                indexId,
                                body);
                    } catch (final IOException exception) {
                        return HttpTransportRouter.error(
                                400,
                                "MALFORMED_REQUEST",
                                "Request shape is invalid.",
                                identity,
                                false);
                    }
                });
    }

    private HttpTransportResponse search(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final IdentityRepositorySnapshot snapshot = identitySnapshotSource.load();
        if (metaIndexSelection != null && !SearchTargetAccess.maySearchPhysicalDirectly(
                session, snapshot, clock.instant())) {
            return HttpTransportRouter.error(
                    404, "UNAUTHORIZED", "Search did not complete.", identity, false);
        }
        if (queryTooLarge(exchange)) {
            return HttpTransportRouter.error(422, "QUERY_TOO_LARGE", "Query limit exceeded.", identity, false);
        }
        final String body = readBody(exchange);
        final SearchBrowserBinding browserBinding =
                (SearchBrowserBinding) exchange.getAttribute(BrowserSessionStore.SEARCH_BINDING_ATTRIBUTE);
        final AuthorizationAuthenticationContext authenticationContext =
                (AuthorizationAuthenticationContext) exchange.getAttribute(SEARCH_AUTHENTICATION_CONTEXT_ATTRIBUTE);
        final HttpRequestIdentity searchIdentity = identity.withAuthentication(browserBinding, authenticationContext);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SEARCH, identity,
                () -> applicationFacade.search(
                        session,
                        snapshot,
                        searchIdentity,
                        indexId(exchange),
                        body,
                        limits));
    }

    private HttpTransportResponse metaIndexSearch(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        final HttpRequestDeadline deadline = HttpRequestDeadline.from(clock, limits.requestTimeoutMillis());
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        if (queryTooLarge(exchange)) {
            return HttpTransportRouter.error(422, "QUERY_TOO_LARGE", "Query limit exceeded.", identity, false);
        }
        final String body = readBody(exchange);
        final SearchBrowserBinding browserBinding =
                (SearchBrowserBinding) exchange.getAttribute(BrowserSessionStore.SEARCH_BINDING_ATTRIBUTE);
        final AuthorizationAuthenticationContext authenticationContext =
                (AuthorizationAuthenticationContext) exchange.getAttribute(SEARCH_AUTHENTICATION_CONTEXT_ATTRIBUTE);
        final HttpRequestIdentity searchIdentity = identity.withAuthentication(browserBinding, authenticationContext);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SEARCH, identity,
                () -> metaIndexSearch.search(session, identitySnapshotSource.load(), searchIdentity,
                        body, deadline));
    }

    private HttpTransportResponse deleteByQuery(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String indexId = indexId(exchange);
        final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.GOVERNANCE, identity,
                () -> {
                    if (!mayDeleteByQueryAtTarget(session, trusted, indexId)
                            || !probePhysicalMutation(session, trusted, indexId,
                                    DocumentMutationTrustContext.ordinary(),
                                    IndexOperation.INDEX_DELETE_BY_QUERY)) {
                        return unavailablePhysicalTarget(identity);
                    }
                    try (HttpIndexOperationGate.OperationLease lease = operationGate.beginWrite(indexId)) {
                        if (!lease.accepted()) {
                            return HttpTransportRouter.error(429, "WRITE_BUSY", "Index writer is busy.", identity, true);
                        }
                        final String body = readBody(exchange);
                        HttpTransportJson.parseObject(body);
                        final HttpRequestIdentity reserved = reservePhysicalMutation(session, trusted, indexId,
                                DocumentMutationTrustContext.ordinary(),
                                IndexOperation.INDEX_DELETE_BY_QUERY);
                        if (reserved == null) {
                            return unavailablePhysicalTarget(identity);
                        }
                        return applicationFacade.deleteByQuery(
                                session,
                                identitySnapshotSource.load(),
                                reserved,
                                indexId,
                                body);
                    } catch (final IOException exception) {
                        return HttpTransportRouter.error(400, "MALFORMED_REQUEST", "Request shape is invalid.", identity, false);
                    }
                });
    }

    private boolean mayDeleteByQueryAtTarget(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId) {
        if (deleteByQueryGovernanceService == null) {
            return true;
        }
        final DocumentMutationContext context = new DocumentMutationContext(
                session, identitySnapshotSource.load(), identity.authenticationContext(),
                identity.conflictContext(), clock.instant(), identity.requestId(), identity.correlationId(),
                DocumentMutationTrustContext.ordinary());
        return deleteByQueryGovernanceService.mayDeleteByQueryAtTarget(indexId, context);
    }

    private HttpTransportResponse createSubject(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.createSubject(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse listSubjects(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.listSubjects(session, identitySnapshotSource.load(), identity));
    }

    private HttpTransportResponse disableSubject(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.disableSubject(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse updateSubjectSecurity(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.updateSubjectSecurity(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse updateSubjectContact(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.updateSubjectContact(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse issueSubjectRecovery(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.issueSubjectRecovery(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse invalidateSubjectRecovery(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.invalidateSubjectRecovery(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        body));
    }

    private HttpTransportResponse subjectRecoveryState(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.subjectRecoveryState(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        pathValue(exchange, "subjectId")));
    }

    private HttpTransportResponse requestRecovery(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, identity,
                () -> applicationFacade.requestRecovery(identity, body));
    }

    private HttpTransportResponse confirmRecovery(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, identity,
                () -> applicationFacade.confirmRecovery(identity, body));
    }

    private HttpTransportResponse completeRecoveryPassword(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, identity,
                () -> applicationFacade.completeRecoveryPassword(identity, body));
    }

    private HttpTransportResponse completeRecoveryTotp(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION, identity,
                () -> applicationFacade.completeRecoveryTotp(identity, body));
    }

    private HttpTransportResponse updateSessionAssurancePolicy(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(
                HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION,
                identity,
                () -> applicationFacade.updateSessionAssurancePolicy(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        body));
    }

    private HttpTransportResponse createGroup(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.createGroup(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse listGroups(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.listGroups(session, identitySnapshotSource.load(), identity));
    }

    private HttpTransportResponse disableGroup(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.disableGroup(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse addSubjectToGroup(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.addSubjectToGroup(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse removeSubjectFromGroup(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.removeSubjectFromGroup(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse createRole(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.createRole(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse listRoles(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.listRoles(session, identitySnapshotSource.load(), identity));
    }

    private HttpTransportResponse disableRole(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.disableRole(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse updateRolePermissions(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.updateRolePermissions(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse assignRole(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.assignRole(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse revokeRole(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.revokeRole(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse permissionCatalog(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.permissionCatalog(session, identitySnapshotSource.load(), identity));
    }

    private HttpTransportResponse listExternalBindings(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.listExternalBindings(session, identitySnapshotSource.load(), identity));
    }

    private HttpTransportResponse createExternalBinding(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.createExternalBinding(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse updateExternalBinding(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.updateExternalBinding(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse disableExternalBinding(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.disableExternalBinding(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse listExternalEnrollmentPolicies(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final int limit;
        try {
            limit = externalEnrollmentInventoryLimit(exchange);
        } catch (final IllegalArgumentException exception) {
            return HttpTransportRouter.error(
                    422,
                    "EXTERNAL_ENROLLMENT_LIMIT_INVALID",
                    "External enrollment inventory limit is invalid.",
                    identity,
                    false);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.listExternalEnrollmentPolicies(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        limit));
    }

    private HttpTransportResponse createExternalEnrollmentPolicy(
            final HttpExchange exchange,
            final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.createExternalEnrollmentPolicy(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        body));
    }

    private HttpTransportResponse updateExternalEnrollmentPolicy(
            final HttpExchange exchange,
            final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.updateExternalEnrollmentPolicy(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        body));
    }

    private HttpTransportResponse disableExternalEnrollmentPolicy(
            final HttpExchange exchange,
            final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.disableExternalEnrollmentPolicy(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        body));
    }

    private HttpTransportResponse listExternalEnrollments(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final int limit;
        try {
            limit = externalEnrollmentInventoryLimit(exchange);
        } catch (final IllegalArgumentException exception) {
            return HttpTransportRouter.error(
                    422,
                    "EXTERNAL_ENROLLMENT_LIMIT_INVALID",
                    "External enrollment inventory limit is invalid.",
                    identity,
                    false);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.listExternalEnrollments(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        limit));
    }

    private HttpTransportResponse approveExternalEnrollment(
            final HttpExchange exchange,
            final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.approveExternalEnrollment(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        body));
    }

    private HttpTransportResponse rejectExternalEnrollment(
            final HttpExchange exchange,
            final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.rejectExternalEnrollment(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        body));
    }

    private HttpTransportResponse expireExternalEnrollment(
            final HttpExchange exchange,
            final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.expireExternalEnrollment(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        body));
    }

    private HttpTransportResponse simulateExternalEnrollment(
            final HttpExchange exchange,
            final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.simulateExternalEnrollment(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        body));
    }

    private HttpTransportResponse auditEvents(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final int limit;
        final int offset;
        try {
            limit = auditEventLimit(exchange);
            offset = auditEventOffset(exchange);
        } catch (final IllegalArgumentException exception) {
            return HttpTransportRouter.error(
                    422,
                    "AUDIT_READ_LIMIT_INVALID",
                    "Audit read limit is invalid.",
                    identity,
                    false);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.auditEvents(session, identitySnapshotSource.load(), identity, limit, offset));
    }

    private HttpTransportResponse listIndexSecurity(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.listIndexSecurity(session, identitySnapshotSource.load(), identity));
    }

    private HttpTransportResponse transferIndexOwner(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return securedIndexSecurityMutation(exchange, identity, session, body,
                reserved -> applicationFacade.transferIndexOwner(
                        session, identitySnapshotSource.load(), reserved, body));
    }

    private HttpTransportResponse grantIndexAcl(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return securedIndexSecurityMutation(exchange, identity, session, body,
                reserved -> applicationFacade.grantIndexAcl(
                        session, identitySnapshotSource.load(), reserved, body));
    }

    private HttpTransportResponse revokeIndexAcl(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return securedIndexSecurityMutation(exchange, identity, session, body,
                reserved -> applicationFacade.revokeIndexAcl(
                        session, identitySnapshotSource.load(), reserved, body));
    }

    private HttpTransportResponse updateIndexConfidentiality(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return securedIndexSecurityMutation(exchange, identity, session, body,
                reserved -> applicationFacade.updateIndexConfidentiality(
                        session, identitySnapshotSource.load(), reserved, body));
    }

    private HttpTransportResponse updateIndexIntegrity(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return securedIndexSecurityMutation(exchange, identity, session, body,
                reserved -> applicationFacade.updateIndexIntegrity(
                        session, identitySnapshotSource.load(), reserved, body));
    }

    private HttpTransportResponse updateIndexLevelRegistries(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return securedIndexSecurityMutation(exchange, identity, session, body,
                reserved -> applicationFacade.updateIndexLevelRegistries(
                        session, identitySnapshotSource.load(), reserved, body));
    }

    private HttpTransportResponse updateIndexConflict(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return securedIndexSecurityMutation(exchange, identity, session, body,
                reserved -> applicationFacade.updateIndexConflict(
                        session, identitySnapshotSource.load(), reserved, body));
    }

    private HttpTransportResponse updateIndexAcceptedAuthentication(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return securedIndexSecurityMutation(exchange, identity, session, body,
                reserved -> applicationFacade.updateIndexAcceptedAuthentication(
                        session, identitySnapshotSource.load(), reserved, body));
    }

    private HttpTransportResponse securedIndexSecurityMutation(
            final HttpExchange exchange,
            final HttpRequestIdentity identity,
            final SubjectSession session,
            final String body,
            final Function<HttpRequestIdentity, HttpTransportResponse> mutation) {
        final String indexId = HttpTransportJson.requireString(HttpTransportJson.parseObject(body), "indexId", 96);
        final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity, () -> {
            if (!probePhysical(session, trusted, indexId, IndexOperation.INDEX_CONFIGURE_SECURITY)) {
                return unavailablePhysicalTarget(identity);
            }
            final HttpRequestIdentity reserved = reservePhysical(
                    session, trusted, indexId, IndexOperation.INDEX_CONFIGURE_SECURITY);
            return reserved == null ? unavailablePhysicalTarget(identity) : mutation.apply(reserved);
        });
    }

    private HttpTransportResponse ownKeys(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.ownKeys(session, identitySnapshotSource.load(), identity));
    }

    private HttpTransportResponse keyProviders(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.keyProviders(session, identitySnapshotSource.load(), identity));
    }

    private HttpTransportResponse adminKeys(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.adminKeys(session, identitySnapshotSource.load(), identity));
    }

    private HttpTransportResponse apiKeys(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.apiKeys(session, identitySnapshotSource.load(), identity));
    }

    private HttpTransportResponse issueApiKey(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.issueApiKey(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse issueDocumentServerToken(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.issueDocumentServerToken(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse documentServerPermissionPolicy(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String documentStoreDomainId = pathValue(exchange, "documentStoreDomainId");
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.documentServerPermissionPolicy(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        documentStoreDomainId));
    }

    private HttpTransportResponse updateDocumentServerPermissionPolicy(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String documentStoreDomainId = pathValue(exchange, "documentStoreDomainId");
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.updateDocumentServerPermissionPolicy(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        documentStoreDomainId,
                        body));
    }

    private HttpTransportResponse disableApiKey(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.disableApiKey(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse generateKey(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.generateKey(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse importKey(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.importKey(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse assignKey(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.assignKey(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse disableOwnKey(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.disableOwnKey(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse deleteOwnKey(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.SECURITY_ADMINISTRATION, identity,
                () -> applicationFacade.deleteOwnKey(session, identitySnapshotSource.load(), identity, body));
    }

    private HttpTransportResponse pipelineComponents(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, identity,
                () -> applicationFacade.pipelineComponents(session, identitySnapshotSource.load(), identity));
    }

    private HttpTransportResponse pipelineTemplates(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, identity,
                () -> applicationFacade.pipelineTemplates(session, identitySnapshotSource.load(), identity));
    }

    private HttpTransportResponse pipelineTemplate(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, identity,
                () -> applicationFacade.pipelineTemplate(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        pathValue(exchange, "templateId")));
    }

    private HttpTransportResponse createPipelineTemplate(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        return pipelineBody(exchange, identity, (session, body) -> applicationFacade.createPipelineTemplate(
                session,
                identitySnapshotSource.load(),
                identity,
                body));
    }

    private HttpTransportResponse updatePipelineTemplate(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        return pipelineBody(exchange, identity, (session, body) -> applicationFacade.updatePipelineTemplate(
                session,
                identitySnapshotSource.load(),
                identity,
                body));
    }

    private HttpTransportResponse activatePipelineTemplate(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        return pipelineBody(exchange, identity, (session, body) -> applicationFacade.activatePipelineTemplate(
                session,
                identitySnapshotSource.load(),
                identity,
                body));
    }

    private HttpTransportResponse deprecatePipelineTemplate(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        return pipelineBody(exchange, identity, (session, body) -> applicationFacade.deprecatePipelineTemplate(
                session,
                identitySnapshotSource.load(),
                identity,
                body));
    }

    private HttpTransportResponse disablePipelineTemplate(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        return pipelineBody(exchange, identity, (session, body) -> applicationFacade.disablePipelineTemplate(
                session,
                identitySnapshotSource.load(),
                identity,
                body));
    }

    private HttpTransportResponse updatePipelineComponentSimulationPolicy(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        return pipelineBody(exchange, identity, (session, body) ->
                applicationFacade.updatePipelineComponentSimulationPolicy(
                        session,
                        identitySnapshotSource.load(),
                        identity,
                        body));
    }

    private HttpTransportResponse bindPipelineTemplate(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final String indexId = indexId(exchange);
        return pipelineBody(exchange, identity, (session, body) -> {
            final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
            if (!probePhysical(session, trusted, indexId, IndexOperation.INDEX_CONFIGURE_PIPELINE)) {
                return unavailablePhysicalTarget(identity);
            }
            HttpTransportJson.parseObject(body);
            final HttpRequestIdentity reserved = reservePhysical(
                    session, trusted, indexId, IndexOperation.INDEX_CONFIGURE_PIPELINE);
            return reserved == null ? unavailablePhysicalTarget(identity)
                    : applicationFacade.bindPipelineTemplate(session, identitySnapshotSource.load(),
                            reserved, indexId, body);
        });
    }

    private HttpTransportResponse simulatePipelineTemplate(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final String templateId = pathValue(exchange, "templateId");
        return pipelineBody(exchange, identity, (session, body) -> applicationFacade.simulatePipelineTemplate(
                session,
                identitySnapshotSource.load(),
                identity,
                templateId,
                body));
    }

    private HttpTransportResponse simulatePipelineDescriptor(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) throws IOException {
        return pipelineBody(exchange, identity, (session, body) -> applicationFacade.simulatePipelineDescriptor(
                session,
                identitySnapshotSource.load(),
                identity,
                body));
    }

    private HttpTransportResponse pipelineBody(
            final HttpExchange exchange,
            final HttpRequestIdentity identity,
            final PipelineBodyHandler handler) throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String body = readBody(exchange);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.LIFECYCLE, identity, () -> handler.handle(session, body));
    }

    private HttpTransportResponse fsck(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String indexId = indexId(exchange);
        final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.OPERATIONS, identity,
                () -> fsckGuarded(session, trusted, indexId));
    }

    private HttpTransportResponse deleteIndex(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String indexId = indexId(exchange);
        final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
        final IdentityRepositorySnapshot snapshot = identitySnapshotSource.load();
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.OPERATIONS, identity,
                () -> deleteIndexGuarded(session, trusted, indexId, snapshot));
    }

    private HttpTransportResponse streamDocuments(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String indexId = indexId(exchange);
        final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.DOCUMENT_MUTATION, identity,
                () -> streamDocumentsGuarded(exchange, trusted, session, indexId));
    }

    private HttpTransportResponse streamDocumentSources(final HttpExchange exchange, final HttpRequestIdentity identity)
            throws IOException {
        final SubjectSession session = authenticated(exchange, identity);
        if (session == null) {
            return unauthenticated(identity);
        }
        final String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (!sourceStreamContentType(contentType)) {
            return HttpTransportRouter.error(
                    415,
                    "UNSUPPORTED_MEDIA_TYPE",
                    "Document-source stream media type is unsupported.",
                    identity,
                    false);
        }
        final String indexId = indexId(exchange);
        final HttpRequestIdentity trusted = authenticatedPhysicalIdentity(exchange, identity);
        return guarded(HttpConcurrencyLimiter.HttpEndpointFamily.DOCUMENT_MUTATION, identity,
                () -> streamDocumentSourcesGuarded(exchange, trusted, session, indexId));
    }

    private boolean mayStreamToTarget(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId) {
        return mayPutAtTarget(session, identity, indexId, DocumentMutationTrustContext.ordinary());
    }

    private HttpRequestIdentity authenticatedPhysicalIdentity(
            final HttpExchange exchange,
            final HttpRequestIdentity identity) {
        final SearchBrowserBinding browserBinding =
                (SearchBrowserBinding) exchange.getAttribute(BrowserSessionStore.SEARCH_BINDING_ATTRIBUTE);
        final AuthorizationAuthenticationContext authenticationContext =
                (AuthorizationAuthenticationContext) exchange.getAttribute(SEARCH_AUTHENTICATION_CONTEXT_ATTRIBUTE);
        return identity.withAuthentication(browserBinding, authenticationContext);
    }

    private boolean probePhysical(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId,
            final IndexOperation... operations) {
        return physicalConflictGate == null || physicalConflictGate.probe(session, identity, indexId, operations);
    }

    private boolean probePhysicalMutation(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId,
            final DocumentMutationTrustContext trust,
            final IndexOperation... operations) {
        return physicalConflictGate == null
                || physicalConflictGate.probeMutation(session, identity, indexId, trust, operations);
    }

    private HttpRequestIdentity reservePhysical(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId,
            final IndexOperation... operations) {
        if (physicalConflictGate == null) {
            return identity;
        }
        final PhysicalIndexConflictGate.Grant grant = physicalConflictGate.reserve(
                session, identity, indexId, operations);
        return grant == null ? null : identity.withPhysicalGrant(grant);
    }

    private HttpRequestIdentity reservePhysicalMutation(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId,
            final DocumentMutationTrustContext trust,
            final IndexOperation... operations) {
        if (physicalConflictGate == null) {
            return identity;
        }
        final PhysicalIndexConflictGate.Grant grant = physicalConflictGate.reserveMutation(
                session, identity, indexId, trust, operations);
        return grant == null ? null : identity.withPhysicalGrant(grant);
    }

    private boolean mayPutAtTarget(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId,
            final DocumentMutationTrustContext trust) {
        if (streamMutationService == null) {
            return true;
        }
        final DocumentMutationContext context = new DocumentMutationContext(
                session, identitySnapshotSource.load(), identity.authenticationContext(),
                identity.conflictContext(), clock.instant(), identity.requestId(), identity.correlationId(),
                trust);
        return streamMutationService.mayPutAtTarget(indexId, context);
    }

    private static HttpTransportResponse unavailablePhysicalTarget(final HttpRequestIdentity identity) {
        return HttpTransportRouter.error(404, "INDEX_UNAVAILABLE",
                "Index is unavailable.", identity, false);
    }

    private HttpTransportResponse fsckGuarded(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId) {
        if (!probePhysical(session, identity, indexId, IndexOperation.INDEX_READ_DIAGNOSTICS)) {
            return unavailablePhysicalTarget(identity);
        }
        activeRequests.state(identity.requestId(), ActiveRequestState.DRAINING);
        try (HttpIndexOperationGate.DrainLease lease = operationGate.beginDrain(
                indexId,
                Duration.ofMillis(limits.drainTimeoutMillis()))) {
            if (!lease.accepted()) {
                return HttpTransportRouter.error(409, "OPERATION_BUSY", "Index operation is busy.", identity, true);
            }
            final HttpRequestIdentity reserved = reservePhysical(
                    session, identity, indexId, IndexOperation.INDEX_READ_DIAGNOSTICS);
            if (reserved == null) {
                return unavailablePhysicalTarget(identity);
            }
            return operational(operationalFacade.fsck(
                    session, indexId, reserved.physicalSecurityExecution()), identity);
        } catch (final InterruptedException exception) {
            restoreInterrupt();
            return HttpTransportRouter.error(503, "REQUEST_TIMEOUT", "Request timed out before mutation.", identity, true);
        }
    }

    private HttpTransportResponse deleteIndexGuarded(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId,
            final IdentityRepositorySnapshot snapshot) {
        if (!probePhysical(session, identity, indexId, IndexOperation.INDEX_DELETE_INDEX)) {
            return unavailablePhysicalTarget(identity);
        }
        activeRequests.state(identity.requestId(), ActiveRequestState.DRAINING);
        try (HttpIndexOperationGate.DrainLease lease = operationGate.beginDrain(
                indexId,
                Duration.ofMillis(limits.drainTimeoutMillis()))) {
            if (!lease.accepted()) {
                return HttpTransportRouter.error(409, "OPERATION_BUSY", "Index operation is busy.", identity, true);
            }
            final HttpRequestIdentity reserved = reservePhysical(
                    session, identity, indexId, IndexOperation.INDEX_DELETE_INDEX);
            if (reserved == null) {
                return unavailablePhysicalTarget(identity);
            }
            return operational(operationalFacade.deleteIndex(
                    session, snapshot, indexId, reserved.physicalSecurityExecution()), identity);
        } catch (final InterruptedException exception) {
            restoreInterrupt();
            return HttpTransportRouter.error(503, "REQUEST_TIMEOUT", "Request timed out before mutation.", identity, true);
        }
    }

    private HttpTransportResponse streamDocumentsGuarded(
            final HttpExchange exchange,
            final HttpRequestIdentity identity,
            final SubjectSession session,
            final String indexId) {
        if (!mayStreamToTarget(session, identity, indexId)
                || !probePhysicalMutation(session, identity, indexId, DocumentMutationTrustContext.ordinary(),
                        IndexOperation.INDEX_ADD_DOCUMENT, IndexOperation.INDEX_UPDATE_DOCUMENT)) {
            return unavailablePhysicalTarget(identity);
        }
        try (HttpIndexOperationGate.OperationLease lease = operationGate.beginWrite(indexId)) {
            if (!lease.accepted()) {
                return HttpTransportRouter.error(429, "WRITE_BUSY", "Index writer is busy.", identity, true);
            }
            final HttpRequestIdentity reserved = reservePhysicalMutation(session, identity, indexId,
                    DocumentMutationTrustContext.ordinary(),
                    IndexOperation.INDEX_ADD_DOCUMENT, IndexOperation.INDEX_UPDATE_DOCUMENT);
            if (reserved == null) {
                return unavailablePhysicalTarget(identity);
            }
            return streamDocumentsWithLease(exchange, reserved, session, indexId);
        } catch (final IOException exception) {
            return HttpTransportRouter.error(400, "MALFORMED_REQUEST", "Request shape is invalid.", identity, false);
        }
    }

    private HttpTransportResponse streamDocumentSourcesGuarded(
            final HttpExchange exchange,
            final HttpRequestIdentity identity,
            final SubjectSession session,
            final String indexId) {
        if (!mayStreamToTarget(session, identity, indexId)
                || !probePhysicalMutation(session, identity, indexId, DocumentMutationTrustContext.ordinary(),
                        IndexOperation.INDEX_ADD_DOCUMENT, IndexOperation.INDEX_UPDATE_DOCUMENT)) {
            return unavailablePhysicalTarget(identity);
        }
        try (HttpIndexOperationGate.OperationLease lease = operationGate.beginWrite(indexId)) {
            if (!lease.accepted()) {
                return HttpTransportRouter.error(429, "WRITE_BUSY", "Index writer is busy.", identity, true);
            }
            final HttpRequestIdentity reserved = reservePhysicalMutation(session, identity, indexId,
                    DocumentMutationTrustContext.ordinary(),
                    IndexOperation.INDEX_ADD_DOCUMENT, IndexOperation.INDEX_UPDATE_DOCUMENT);
            if (reserved == null) {
                return unavailablePhysicalTarget(identity);
            }
            return streamDocumentSourcesWithLease(exchange, reserved, session, indexId);
        } catch (final IOException exception) {
            return HttpTransportRouter.error(
                    400,
                    "MALFORMED_SOURCE_STREAM",
                    "Document-source stream is invalid.",
                    identity,
                    false);
        } catch (final IllegalArgumentException exception) {
            return HttpTransportRouter.error(
                    400,
                    "MALFORMED_SOURCE_STREAM",
                    "Document-source stream is invalid.",
                    identity,
                    false);
        }
    }

    private HttpTransportResponse streamDocumentSourcesWithLease(
            final HttpExchange exchange,
            final HttpRequestIdentity identity,
            final SubjectSession session,
            final String indexId) throws IOException {
        final HttpCountingInputStream compressed = new HttpCountingInputStream(
                exchange.getRequestBody(),
                limits.maxCompressedIndexBytes());
        final InputStream payload = "gzip".equalsIgnoreCase(exchange.getRequestHeaders().getFirst("Content-Encoding"))
                ? new GZIPInputStream(compressed)
                : compressed;
        final HttpCountingInputStream uncompressed = new HttpCountingInputStream(payload, limits.maxUncompressedIndexBytes());
        long accepted = 0L;
        long rejected = 0L;
        long failed = 0L;
        long acceptedBytes = 0L;
        long rejectedBytes = 0L;
        long receivedBytes = 0L;
        long recordNumber = 0L;
        boolean truncated = false;
        String closedReason = "END_OF_STREAM";
        final Set<String> clientRecordIds = new HashSet<>();
        final Set<String> documentKeys = new HashSet<>();
        final ArrayList<String> records = new ArrayList<>(Math.min(limits.maxStreamingResultRecords(), 16));
        try {
            HttpSourceStreamFormat.readMagic(uncompressed);
            HttpSourceStreamFormat.FrameHeader header = HttpSourceStreamFormat.readFrameHeader(uncompressed);
            while (header != null) {
                if (accepted + rejected + failed >= limits.maxDocumentCount()) {
                    return HttpTransportRouter.error(413, "DOCUMENT_COUNT_LIMIT", "Document count limit exceeded.", identity, true);
                }
                if (header.payloadLength() > limits.maxSingleDocumentBytes()) {
                    return HttpTransportRouter.error(413, "DOCUMENT_TOO_LARGE", "Single source document limit exceeded.", identity, true);
                }
                recordNumber++;
                final byte[] descriptorBytes = HttpSourceStreamFormat.readExactBytes(
                        uncompressed,
                        header.descriptorLength(),
                        16_384,
                        "Source descriptor");
                final HttpSourceStreamDescriptor descriptor = HttpSourceStreamDescriptor.parse(
                        descriptorBytes,
                        header.payloadLength());
                if (!clientRecordIds.add(descriptor.clientRecordId()) || !documentKeys.add(descriptor.documentKey())) {
                    rejected++;
                    rejectedBytes += descriptor.contentLength();
                    truncated = appendSourceRecord(
                            records,
                            limits,
                            descriptor.clientRecordId(),
                            "REJECTED",
                            "DUPLICATE_RECORD",
                            "NOT_ATTEMPTED",
                            truncated);
                    closedReason = "DUPLICATE_RECORD";
                    return sourceStreamingResponse(
                            identity,
                            accepted,
                            rejected,
                            failed,
                            acceptedBytes,
                            rejectedBytes,
                            receivedBytes,
                            records,
                            truncated,
                            closedReason,
                            207);
                }
                final byte[] rawPayload = HttpSourceStreamFormat.readExactBytes(
                        uncompressed,
                        header.payloadLength(),
                        limits.maxSingleDocumentBytes(),
                        "Source payload");
                receivedBytes += rawPayload.length;
                if (!probePhysicalMutation(session, identity, indexId, DocumentMutationTrustContext.ordinary(),
                        IndexOperation.INDEX_ADD_DOCUMENT, IndexOperation.INDEX_UPDATE_DOCUMENT)) {
                    return unavailablePhysicalTarget(identity);
                }
                final HttpSourceWriteResult result = writeSourceDocument(indexId, descriptor, rawPayload,
                        currentMutationContext(session, identity));
                if (!result.accepted() && "UNAUTHORIZED".equals(result.reason()) && accepted == 0L) {
                    return unavailablePhysicalTarget(identity);
                }
                if (result.accepted()) {
                    accepted++;
                    acceptedBytes += result.acceptedBytes();
                    truncated = appendSourceRecord(
                            records,
                            limits,
                            descriptor.clientRecordId(),
                            "ACCEPTED",
                            "UNAUTHORIZED".equals(result.reason()) ? "INDEX_UNAVAILABLE" : result.reason(),
                            result.extractionStatus(),
                            truncated);
                } else {
                    rejected++;
                    rejectedBytes += result.rejectedBytes();
                    truncated = appendSourceRecord(
                            records,
                            limits,
                            descriptor.clientRecordId(),
                            "REJECTED",
                            result.reason(),
                            result.extractionStatus(),
                            truncated);
                }
                header = HttpSourceStreamFormat.readFrameHeader(uncompressed);
            }
        } catch (final java.io.EOFException exception) {
            failed++;
            closedReason = "TRUNCATED_STREAM";
            truncated = appendSourceRecord(
                    records,
                    limits,
                    "unknown-" + (recordNumber + 1L),
                    "FAILED",
                    closedReason,
                    "NOT_ATTEMPTED",
                    truncated);
            return sourceStreamingResponse(
                    identity,
                    accepted,
                    rejected,
                    failed,
                    acceptedBytes,
                    rejectedBytes,
                    receivedBytes,
                    records,
                    truncated,
                    closedReason,
                    accepted == 0L && rejected == 0L ? 400 : 207);
        } catch (final IllegalArgumentException exception) {
            failed++;
            closedReason = "MALFORMED_FRAME";
            truncated = appendSourceRecord(
                    records,
                    limits,
                    "unknown-" + (recordNumber + 1L),
                    "FAILED",
                    closedReason,
                    "NOT_ATTEMPTED",
                    truncated);
            return sourceStreamingResponse(
                    identity,
                    accepted,
                    rejected,
                    failed,
                    acceptedBytes,
                    rejectedBytes,
                    receivedBytes,
                    records,
                    truncated,
                    closedReason,
                    accepted == 0L && rejected == 0L ? 400 : 207);
        } catch (final HttpLimitExceededException exception) {
            return HttpTransportRouter.error(413, "BODY_TOO_LARGE", "Streaming source body limit exceeded.", identity, true);
        }
        return sourceStreamingResponse(
                identity,
                accepted,
                rejected,
                failed,
                acceptedBytes,
                rejectedBytes,
                receivedBytes,
                records,
                truncated,
                closedReason,
                rejected == 0L && failed == 0L ? 202 : 207);
    }

    private HttpTransportResponse streamDocumentsWithLease(
            final HttpExchange exchange,
            final HttpRequestIdentity identity,
            final SubjectSession session,
            final String indexId) throws IOException {
        final HttpCountingInputStream compressed = new HttpCountingInputStream(
                exchange.getRequestBody(),
                limits.maxCompressedIndexBytes());
        final InputStream payload = "gzip".equalsIgnoreCase(exchange.getRequestHeaders().getFirst("Content-Encoding"))
                ? new GZIPInputStream(compressed)
                : compressed;
        final HttpCountingInputStream uncompressed = new HttpCountingInputStream(payload, limits.maxUncompressedIndexBytes());
        long accepted = 0L;
        long failed = 0L;
        long recordNumber = 0L;
        boolean truncated = false;
        final ArrayList<String> records = new ArrayList<>(Math.min(limits.maxStreamingResultRecords(), 16));
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(uncompressed, StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            while (line != null) {
                if (!line.isBlank()) {
                    if (accepted + failed >= limits.maxDocumentCount()) {
                        return HttpTransportRouter.error(413, "DOCUMENT_COUNT_LIMIT", "Document count limit exceeded.", identity, true);
                    }
                    recordNumber++;
                    final HttpStreamingDocument document;
                    try {
                        document = parseDocument(line);
                    } catch (final IllegalArgumentException exception) {
                        failed++;
                        truncated = appendRecord(records, limits, recordNumber, "FAILED", "MALFORMED_RECORD", truncated);
                        return streamingResponse(identity, accepted, failed, records, truncated, 207);
                    }
                    if (document.uncompressedBytes() > limits.maxSingleDocumentBytes()) {
                        return HttpTransportRouter.error(413, "DOCUMENT_TOO_LARGE", "Single document limit exceeded.", identity, true);
                    }
                    if (!probePhysicalMutation(session, identity, indexId, DocumentMutationTrustContext.ordinary(),
                            IndexOperation.INDEX_ADD_DOCUMENT, IndexOperation.INDEX_UPDATE_DOCUMENT)) {
                        return unavailablePhysicalTarget(identity);
                    }
                    final DocumentMutationResult result = streamingDocumentWriter.write(indexId, document,
                            currentMutationContext(session, identity));
                    if (result.failureReason() == DocumentMutationFailureReason.UNAUTHORIZED && accepted == 0L) {
                        return unavailablePhysicalTarget(identity);
                    }
                    if (success(result.status())) {
                        accepted += Math.max(1L, result.acceptedCount());
                        truncated = appendRecord(records, limits, recordNumber, "ACCEPTED", "OK", truncated);
                    } else {
                        failed++;
                        final String reason = result.failureReason() == null ? "MUTATION_FAILED"
                                : result.failureReason() == DocumentMutationFailureReason.UNAUTHORIZED
                                        ? "INDEX_UNAVAILABLE" : result.failureReason().name();
                        truncated = appendRecord(records, limits, recordNumber, "FAILED", reason, truncated);
                    }
                }
                line = reader.readLine();
            }
        } catch (final HttpLimitExceededException exception) {
            return HttpTransportRouter.error(413, "BODY_TOO_LARGE", "Streaming body limit exceeded.", identity, true);
        }
        return streamingResponse(identity, accepted, failed, records, truncated, failed == 0L ? 202 : 207);
    }

    private HttpSourceWriteResult writeSourceDocument(
            final String indexId,
            final HttpSourceStreamDescriptor descriptor,
            final byte[] rawPayload,
            final DocumentMutationContext context) {
        return sourceDocumentWriter.write(indexId, new HttpSourceStreamDocument(descriptor, rawPayload), context);
    }

    private DocumentMutationContext currentMutationContext(
            final SubjectSession session,
            final HttpRequestIdentity identity) {
        return new DocumentMutationContext(session, identitySnapshotSource.load(),
                identity.authenticationContext(), identity.conflictContext(), clock.instant(),
                identity.requestId(), identity.correlationId(), DocumentMutationTrustContext.ordinary(),
                identity.physicalExecutionPermit());
    }

    private static boolean appendRecord(
            final ArrayList<String> records,
            final HttpTransportLimits limits,
            final long recordNumber,
            final String status,
            final String reason,
            final boolean alreadyTruncated) {
        if (alreadyTruncated) {
            return true;
        }
        if (records.size() >= limits.maxStreamingResultRecords()) {
            return true;
        }
        records.add("{\"recordNumber\":" + recordNumber
                + ",\"status\":" + HttpTransportJson.quote(status)
                + ",\"reason\":" + HttpTransportJson.quote(HttpTransportValidation.safeToken(reason, "reason", 64))
                + "}");
        return false;
    }

    private static boolean appendSourceRecord(
            final ArrayList<String> records,
            final HttpTransportLimits limits,
            final String clientRecordId,
            final String status,
            final String reason,
            final String extractionStatus,
            final boolean alreadyTruncated) {
        if (alreadyTruncated) {
            return true;
        }
        if (records.size() >= limits.maxStreamingResultRecords()) {
            return true;
        }
        records.add("{\"clientRecordId\":" + HttpTransportJson.quote(clientRecordId)
                + ",\"status\":" + HttpTransportJson.quote(status)
                + ",\"reason\":" + HttpTransportJson.quote(HttpTransportValidation.safeToken(reason, "reason", 96))
                + ",\"sourceStatus\":\"RECEIVED\""
                + ",\"extractionStatus\":"
                + HttpTransportJson.quote(HttpTransportValidation.safeToken(extractionStatus, "extractionStatus", 96))
                + "}");
        return false;
    }

    private static HttpTransportResponse streamingResponse(
            final HttpRequestIdentity identity,
            final long accepted,
            final long failed,
            final List<String> records,
            final boolean truncated,
            final int statusCode) {
        final String body = "{\"status\":\"ACCEPTED\",\"requestId\":" + HttpTransportJson.quote(identity.requestId())
                + ",\"correlationId\":" + HttpTransportJson.quote(identity.correlationId())
                + ",\"acceptedCount\":" + accepted
                + ",\"failedCount\":" + failed
                + ",\"commitUnit\":\"PER_DOCUMENT\""
                + ",\"resultRecords\":[" + String.join(",", records) + ']'
                + ",\"resultRecordsTruncated\":" + truncated + '}';
        return HttpTransportResponse.json(statusCode, body);
    }

    private static HttpTransportResponse sourceStreamingResponse(
            final HttpRequestIdentity identity,
            final long accepted,
            final long rejected,
            final long failed,
            final long acceptedBytes,
            final long rejectedBytes,
            final long receivedBytes,
            final List<String> records,
            final boolean truncated,
            final String closedReason,
            final int statusCode) {
        final String aggregateStatus;
        if (failed > 0L) {
            aggregateStatus = accepted > 0L || rejected > 0L ? "PARTIAL" : "FAILED";
        } else if (rejected > 0L) {
            aggregateStatus = accepted > 0L ? "PARTIAL" : "REJECTED";
        } else {
            aggregateStatus = "ACCEPTED";
        }
        final String body = "{\"status\":" + HttpTransportJson.quote(aggregateStatus)
                + ",\"requestId\":" + HttpTransportJson.quote(identity.requestId())
                + ",\"correlationId\":" + HttpTransportJson.quote(identity.correlationId())
                + ",\"acceptedCount\":" + accepted
                + ",\"rejectedCount\":" + rejected
                + ",\"failedCount\":" + failed
                + ",\"acceptedBytes\":" + acceptedBytes
                + ",\"rejectedBytes\":" + rejectedBytes
                + ",\"receivedBytes\":" + receivedBytes
                + ",\"commitUnit\":\"PER_DOCUMENT\""
                + ",\"closedReasonCode\":" + HttpTransportJson.quote(closedReason)
                + ",\"resultRecords\":[" + String.join(",", records) + ']'
                + ",\"resultRecordsTruncated\":" + truncated + '}';
        return HttpTransportResponse.json(statusCode, body);
    }

    private static boolean sourceStreamContentType(final String contentType) {
        if (contentType == null) {
            return false;
        }
        final int semicolon = contentType.indexOf(';');
        final String mediaType = semicolon < 0 ? contentType : contentType.substring(0, semicolon);
        return HttpSourceStreamFormat.MEDIA_TYPE.equalsIgnoreCase(mediaType.trim());
    }

    private static HttpStreamingDocument parseDocument(final String line) {
        final Map<String, Object> object = HttpTransportJson.parseObject(line);
        final String externalId = HttpTransportJson.requireString(object, "externalId", 128);
        final String documentKey = HttpTransportJson.optionalString(object, "documentKey", 128);
        final HttpStreamingDocument.ParsedMetadata metadata = HttpStreamingDocument.parseMetadata(object);
        final List<Object> fieldObjects = HttpTransportJson.requireArray(object, "fields");
        final java.util.ArrayList<DocumentMutationField> fields = new java.util.ArrayList<>(fieldObjects.size());
        int bytes = line.getBytes(StandardCharsets.UTF_8).length + metadata.payloadBytes();
        for (final Object fieldObject : fieldObjects) {
            final Map<String, Object> field = HttpTransportJson.requireObject(fieldObject);
            final String name = HttpTransportJson.requireString(field, "name", 96);
            final String type = HttpTransportJson.requireString(field, "type", 32);
            final String value = HttpTransportJson.requireString(field, "value", 1_048_576);
            final byte[] valueBytes = value.getBytes(StandardCharsets.UTF_8);
            bytes += valueBytes.length;
            fields.add(new DocumentMutationField(name, DocumentMutationFieldType.valueOf(type), valueBytes));
        }
        return new HttpStreamingDocument(externalId, documentKey, fields, metadata.metadata(), bytes);
    }

    private static boolean success(final DocumentMutationStatus status) {
        return switch (status) {
            case ACCEPTED, ADDED, UPDATED, MUTATED -> true;
            case DELETED, NOT_FOUND, REJECTED, FAILED -> false;
        };
    }

    private HttpTransportResponse operational(final OperationalResult result, final HttpRequestIdentity identity) {
        if (result.status() == OperationalStatus.SUCCESS || result.status() == OperationalStatus.DEGRADED) {
            return HttpTransportResponse.json(200, operationalJson(result));
        }
        if (result.status() == OperationalStatus.DENIED && "hidden".equals(result.targetId())
                && (result.action() == OperationalAction.INDEX_DIAGNOSTICS_READ
                        || result.action() == OperationalAction.FSCK_REQUEST
                        || result.action() == OperationalAction.INDEX_DELETE)) {
            return unavailablePhysicalTarget(identity);
        }
        if (result.status() == OperationalStatus.DENIED) {
            final int status = "hidden".equals(result.targetId()) ? 404 : 403;
            return HttpTransportRouter.error(
                    status, result.reason().name(), "Operation did not complete.", identity, false);
        }
        return HttpTransportRouter.error(
                503, result.reason().name(), "Operation did not complete.", identity, false);
    }

    private static String operationalJson(final OperationalResult result) {
        final StringBuilder builder = new StringBuilder(256);
        builder.append("{\"action\":")
                .append(HttpTransportJson.quote(result.action().name()))
                .append(",\"status\":")
                .append(HttpTransportJson.quote(result.status().name()))
                .append(",\"reason\":")
                .append(HttpTransportJson.quote(result.reason().name()))
                .append(",\"readiness\":")
                .append(HttpTransportJson.quote(result.readiness().name()))
                .append(",\"targetId\":")
                .append(HttpTransportJson.quote(result.targetId()))
                .append(",\"components\":[");
        for (int index = 0; index < result.components().size(); index++) {
            final OperationalComponentSummary component = result.components().get(index);
            if (index > 0) {
                builder.append(',');
            }
            builder.append("{\"component\":")
                    .append(HttpTransportJson.quote(component.component().name()))
                    .append(",\"state\":")
                    .append(HttpTransportJson.quote(component.state().name()))
                    .append(",\"reason\":")
                    .append(HttpTransportJson.quote(component.reason().name()))
                    .append(",\"count\":")
                    .append(component.count())
                    .append('}');
        }
        builder.append("],\"warnings\":[");
        for (int index = 0; index < result.warnings().size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append(HttpTransportJson.quote(result.warnings().get(index).name()));
        }
        builder.append("]}");
        return builder.toString();
    }

    private SubjectSession authenticated(final HttpExchange exchange, final HttpRequestIdentity identity) {
        final HttpTransportAuthenticator.AuthenticationOutcome outcome = authenticator.authenticate(exchange, identity);
        if (outcome.authenticated()) {
            if (outcome.browserBinding() != null) {
                exchange.setAttribute(BrowserSessionStore.SEARCH_BINDING_ATTRIBUTE, outcome.browserBinding());
            }
            exchange.setAttribute(SEARCH_AUTHENTICATION_CONTEXT_ATTRIBUTE, outcome.authenticationContext());
            activeRequests.authenticated(identity.requestId(), outcome.session());
            return outcome.session();
        }
        return null;
    }

    private static SubjectSession anonymous(final HttpRequestIdentity identity) {
        return new SubjectSession(
                identity.requestId(),
                "sub-00000000-0000-0000-0000-000000000000",
                "default",
                AuthenticationMethod.DEVELOPMENT_TRUSTED_NAME,
                "anonymous-http",
                java.time.Instant.EPOCH,
                null,
                "PUBLIC",
                0,
                List.of(),
                "ORDINARY",
                0,
                List.of(),
                List.of(),
                java.util.Set.of());
    }

    private static HttpTransportResponse unauthenticated(final HttpRequestIdentity identity) {
        return HttpTransportRouter.error(401, "UNAUTHENTICATED", "Authentication is required.", identity, false);
    }

    private boolean hasCredentialEvidence(final HttpExchange exchange) {
        return hasExplicitTransportCredentialEvidence(exchange)
                || browserSessions.hasCookie(exchange);
    }

    private static boolean hasExplicitTransportCredentialEvidence(final HttpExchange exchange) {
        return exchange.getRequestHeaders().containsKey("Authorization")
                || exchange.getRequestHeaders().containsKey("X-Egothor-Subject")
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_CERT_VERIFIED)
                || exchange.getRequestHeaders().containsKey(
                        EgothorTrustedProxyConfiguration.HEADER_CERT_FINGERPRINT_SHA256)
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_CERT_SUBJECT)
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_CERT_ISSUER)
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_CERT_SERIAL);
    }

    private static String indexId(final HttpExchange exchange) {
        final Object indexId = exchange.getAttribute("indexId");
        if (indexId instanceof String value) {
            return value;
        }
        throw new IllegalArgumentException("Index route is missing its target.");
    }

    private static String pathValue(final HttpExchange exchange, final String name) {
        final Object value = exchange.getAttribute(name);
        if (value instanceof String text && !text.isBlank()) {
            return text;
        }
        throw new IllegalArgumentException("Route is missing its target.");
    }

    private static String queryValue(final HttpExchange exchange, final String name) {
        final String query = exchange.getRequestURI().getRawQuery();
        if (query == null || query.isBlank()) {
            return "";
        }
        final String prefix = name + "=";
        final String[] parts = query.split("&");
        for (final String part : parts) {
            if (part.startsWith(prefix)) {
                return part.substring(prefix.length());
            }
        }
        return "";
    }

    private static int auditEventLimit(final HttpExchange exchange) {
        final String value = queryValue(exchange, "limit");
        if (value.isBlank()) {
            return DEFAULT_AUDIT_EVENT_LIMIT;
        }
        if (value.length() > 3) {
            throw new IllegalArgumentException("Audit read limit is invalid.");
        }
        int parsed = 0;
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character < '0' || character > '9') {
                throw new IllegalArgumentException("Audit read limit is invalid.");
            }
            parsed = parsed * 10 + character - '0';
        }
        if (parsed <= 0 || parsed > MAX_AUDIT_EVENT_LIMIT) {
            throw new IllegalArgumentException("Audit read limit is invalid.");
        }
        return parsed;
    }

    private static int auditEventOffset(final HttpExchange exchange) {
        final String value = queryValue(exchange, "offset");
        if (value.isBlank()) {
            return 0;
        }
        if (value.length() > 9) {
            throw new IllegalArgumentException("Audit read offset is invalid.");
        }
        int parsed = 0;
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character < '0' || character > '9') {
                throw new IllegalArgumentException("Audit read offset is invalid.");
            }
            parsed = parsed * 10 + character - '0';
        }
        return parsed;
    }

    private static int browserSessionLimit(final HttpExchange exchange) {
        final String value = queryValue(exchange, "limit");
        if (value.isBlank()) {
            return DEFAULT_BROWSER_SESSION_LIMIT;
        }
        if (value.length() > 3) {
            throw new IllegalArgumentException("Browser session inventory limit is invalid.");
        }
        int parsed = 0;
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character < '0' || character > '9') {
                throw new IllegalArgumentException("Browser session inventory limit is invalid.");
            }
            parsed = parsed * 10 + character - '0';
        }
        if (parsed <= 0 || parsed > MAX_BROWSER_SESSION_LIMIT) {
            throw new IllegalArgumentException("Browser session inventory limit is invalid.");
        }
        return parsed;
    }

    private static int externalEnrollmentInventoryLimit(final HttpExchange exchange) {
        final String value = queryValue(exchange, "limit");
        if (value.isBlank()) {
            return DEFAULT_EXTERNAL_ENROLLMENT_INVENTORY_LIMIT;
        }
        if (value.length() > 3) {
            throw new IllegalArgumentException("External enrollment inventory limit is invalid.");
        }
        int parsed = 0;
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character < '0' || character > '9') {
                throw new IllegalArgumentException("External enrollment inventory limit is invalid.");
            }
            parsed = parsed * 10 + character - '0';
        }
        if (parsed <= 0 || parsed > MAX_EXTERNAL_ENROLLMENT_INVENTORY_LIMIT) {
            throw new IllegalArgumentException("External enrollment inventory limit is invalid.");
        }
        return parsed;
    }

    private HttpTransportResponse guarded(
            final HttpConcurrencyLimiter.HttpEndpointFamily family,
            final HttpRequestIdentity identity,
            final GuardedAction action) {
        final HttpRequestDeadline deadline = HttpRequestDeadline.from(clock, limits.requestTimeoutMillis());
        if (deadline.expired(clock)) {
            return HttpTransportRouter.error(503, "REQUEST_TIMEOUT", "Request timed out before service call.", identity, true);
        }
        try (HttpConcurrencyLimiter.RequestLease lease = concurrencyLimiter.begin(family)) {
            if (!lease.accepted()) {
                return HttpTransportRouter.error(429, "CONCURRENCY_LIMIT", "Concurrency limit exceeded.", identity, true);
            }
            if (deadline.expired(clock)) {
                return HttpTransportRouter.error(503, "REQUEST_TIMEOUT", "Request timed out before mutation.", identity, true);
            }
            try {
                return action.run();
            } catch (final PhysicalIndexAccessDeniedException exception) {
                return unavailablePhysicalTarget(identity);
            }
        }
    }

    private String readBody(final HttpExchange exchange) throws IOException {
        final HttpCountingInputStream input = new HttpCountingInputStream(
                exchange.getRequestBody(),
                limits.maxRequestBodyBytes());
        try {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (final HttpLimitExceededException exception) {
            throw new IllegalArgumentException("Request body exceeds transport limit.", exception);
        }
    }

    @SuppressWarnings("PMD.DoNotUseThreads")
    private static void restoreInterrupt() {
        Thread.currentThread().interrupt();
    }

    private boolean queryTooLarge(final HttpExchange exchange) {
        final String query = exchange.getRequestURI().getRawQuery();
        return query != null && query.getBytes(StandardCharsets.UTF_8).length > limits.maxQueryBytes();
    }

    private HttpTransportResponse activeRequestList(final HttpRequestIdentity identity) {
        final List<ActiveRequestRegistry.ActiveRequestSnapshot> snapshots = activeRequests.snapshot();
        final StringBuilder builder = new StringBuilder(64 + snapshots.size() * 192);
        builder.append("{\"requestId\":")
                .append(HttpTransportJson.quote(identity.requestId()))
                .append(",\"correlationId\":")
                .append(HttpTransportJson.quote(identity.correlationId()))
                .append(",\"activeRequests\":[");
        for (int index = 0; index < snapshots.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final ActiveRequestRegistry.ActiveRequestSnapshot snapshot = snapshots.get(index);
            builder.append("{\"requestId\":")
                    .append(HttpTransportJson.quote(snapshot.requestId()))
                    .append(",\"principalId\":")
                    .append(HttpTransportJson.quote(snapshot.principalId()))
                    .append(",\"authMechanism\":")
                    .append(HttpTransportJson.quote(snapshot.authMechanism()))
                    .append(",\"routeFamily\":")
                    .append(HttpTransportJson.quote(snapshot.routeFamily()))
                    .append(",\"routeIdentifier\":")
                    .append(HttpTransportJson.quote(snapshot.routeIdentifier()))
                    .append(",\"method\":")
                    .append(HttpTransportJson.quote(snapshot.method()))
                    .append(",\"startedAt\":")
                    .append(HttpTransportJson.quote(snapshot.startedAt().toString()))
                    .append(",\"elapsedMs\":")
                    .append(snapshot.elapsedMs())
                    .append(",\"state\":")
                    .append(HttpTransportJson.quote(snapshot.state().name()))
                    .append(",\"deadlineClass\":")
                    .append(HttpTransportJson.quote(snapshot.deadlineClass()))
                    .append('}');
        }
        builder.append("]}");
        return HttpTransportResponse.json(200, builder.toString());
    }

    private HttpTransportResponse cancelActiveRequestGuarded(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final String requestId = HttpTransportJson.requireString(object, "requestId", 64);
        final ActiveRequestRegistry.ActiveRequestCancellationResult result =
                activeRequests.requestCancellation(requestId);
        operationalFacade.activeRequestCancellation(
                session,
                result.requestId(),
                activeRequestCancellationAuditReason(result.status()));
        return HttpTransportResponse.json(200, "{\"status\":"
                + HttpTransportJson.quote(result.status())
                + ",\"reason\":"
                + HttpTransportJson.quote(result.reason())
                + ",\"requestId\":"
                + HttpTransportJson.quote(result.requestId())
                + ",\"correlationId\":"
                + HttpTransportJson.quote(identity.correlationId())
                + "}");
    }

    private static OperationalReason activeRequestCancellationAuditReason(final String status) {
        return switch (status) {
            case "CANCELLATION_REQUESTED" -> OperationalReason.OK;
            case "NOT_FOUND_OR_ALREADY_COMPLETED" -> OperationalReason.ACTIVE_REQUEST_NOT_FOUND;
            case "NOT_CANCELLABLE" -> OperationalReason.ACTIVE_REQUEST_NOT_CANCELLABLE;
            default -> throw new IllegalArgumentException("Active request cancellation status is unsupported.");
        };
    }

    private HttpTransportResponse browserSessionInventoryJson(
            final BrowserSessionStore.SessionInventoryResult result,
            final HttpRequestIdentity identity) {
        if (result.status() != SecurityAdministrationStatus.SUCCESS) {
            return browserSessionAdministrationError(result.reason().name(), identity);
        }
        final List<BrowserSessionStore.SessionSummary> sessions = result.sessions();
        final StringBuilder builder = new StringBuilder(96 + sessions.size() * 192);
        builder.append("{\"status\":\"SUCCESS\",\"reason\":")
                .append(HttpTransportJson.quote(result.reason().name()))
                .append(",\"sessionCount\":")
                .append(sessions.size())
                .append(",\"requestId\":")
                .append(HttpTransportJson.quote(identity.requestId()))
                .append(",\"correlationId\":")
                .append(HttpTransportJson.quote(identity.correlationId()))
                .append(",\"sessions\":[");
        for (int index = 0; index < sessions.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final BrowserSessionStore.SessionSummary session = sessions.get(index);
            builder.append("{\"sessionId\":")
                    .append(HttpTransportJson.quote(session.sessionId()))
                    .append(",\"subjectId\":")
                    .append(HttpTransportJson.quote(session.subjectId()))
                    .append(",\"authenticationMethod\":")
                    .append(HttpTransportJson.quote(session.authenticationMethod()))
                    .append(",\"providerId\":")
                    .append(HttpTransportJson.quote(session.providerId()))
                    .append(",\"issuedAt\":")
                    .append(HttpTransportJson.quote(session.issuedAt().toString()))
                    .append(",\"expiresAt\":")
                    .append(HttpTransportJson.quote(session.expiresAt().toString()))
                    .append(",\"state\":")
                    .append(HttpTransportJson.quote(session.state()))
                    .append('}');
        }
        builder.append("]}");
        return HttpTransportResponse.json(200, builder.toString());
    }

    private HttpTransportResponse browserSessionMutationJson(
            final BrowserSessionStore.SessionMutationResult result,
            final HttpRequestIdentity identity) {
        if (result.status() == SecurityAdministrationStatus.DENIED) {
            return browserSessionAdministrationError(result.reason().name(), identity);
        }
        final int status = result.status() == SecurityAdministrationStatus.SUCCESS ? 200 : 404;
        return HttpTransportResponse.json(status, "{\"status\":"
                + HttpTransportJson.quote(result.status().name())
                + ",\"reason\":"
                + HttpTransportJson.quote(result.reason().name())
                + ",\"affectedCount\":"
                + result.affectedCount()
                + ",\"requestId\":"
                + HttpTransportJson.quote(identity.requestId())
                + ",\"correlationId\":"
                + HttpTransportJson.quote(identity.correlationId())
                + "}");
    }

    private static HttpTransportResponse browserSessionAdministrationError(
            final String reason,
            final HttpRequestIdentity identity) {
        return HttpTransportRouter.error(
                403,
                reason,
                "Browser session administration is unavailable.",
                identity,
                false);
    }

    private static boolean hasOperationsPermission(final SubjectSession session) {
        return session.identityPermissions().contains(IdentityPermission.DIAGNOSTICS_READ)
                || session.identityPermissions().contains(IdentityPermission.SECURITY_ADMIN)
                || session.identityPermissions().contains(IdentityPermission.SERVER_ADMIN);
    }

    private static boolean hasServerAdminPermission(final SubjectSession session) {
        return session.identityPermissions().contains(IdentityPermission.SERVER_ADMIN);
    }

    @FunctionalInterface
    private interface GuardedAction {

        HttpTransportResponse run();
    }

    @FunctionalInterface
    private interface PipelineBodyHandler {

        HttpTransportResponse handle(SubjectSession session, String body);
    }
}
