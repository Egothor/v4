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

import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.server.internal.audit.BoundedAuditEventSummary;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AclPrincipalKind;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.AuthorizationLevelRecord;
import org.egothor.server.internal.authorization.AuthorizationLevelRegistry;
import org.egothor.server.internal.authorization.CompartmentRule;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConfidentialityReadRule;
import org.egothor.server.internal.authorization.ConfidentialityWriteRule;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.IndexAclPermission;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.authorization.IntegrityReadRule;
import org.egothor.server.internal.authorization.IntegrityWriteRule;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.document.DocumentMutationContext;
import org.egothor.server.internal.document.DocumentMutationFailureReason;
import org.egothor.server.internal.document.DocumentMutationField;
import org.egothor.server.internal.document.DocumentMutationResult;
import org.egothor.server.internal.document.DocumentMutationService;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueRequest;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueResult;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueStatus;
import org.egothor.server.internal.governance.DeleteByQueryGovernanceRequest;
import org.egothor.server.internal.governance.DeleteByQueryGovernanceFailureReason;
import org.egothor.server.internal.governance.DeleteByQueryGovernanceResult;
import org.egothor.server.internal.governance.DeleteByQueryGovernanceService;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.DocumentServerDomainPermissionPolicyRecord;
import org.egothor.server.internal.identity.DocumentServerPermissionGrantRecord;
import org.egothor.server.internal.identity.DocumentServerPermissionPrincipalKind;
import org.egothor.server.internal.identity.ExternalEnrollmentAdministrationResult;
import org.egothor.server.internal.identity.ExternalEnrollmentMatchMode;
import org.egothor.server.internal.identity.ExternalEnrollmentPolicyAdministrationRequest;
import org.egothor.server.internal.identity.ExternalEnrollmentPolicyAdministrationSummary;
import org.egothor.server.internal.identity.ExternalEnrollmentPolicyMode;
import org.egothor.server.internal.identity.ExternalEnrollmentPolicyRecord;
import org.egothor.server.internal.identity.ExternalEnrollmentReason;
import org.egothor.server.internal.identity.ExternalEnrollmentSimulationSummary;
import org.egothor.server.internal.identity.ExternalIdentityBindingAdministrationRequest;
import org.egothor.server.internal.identity.ExternalIdentityBindingAdministrationSummary;
import org.egothor.server.internal.identity.IdentityGroupRecord;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRepositoryFormatException;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.LocalAccountRecoveryService;
import org.egothor.server.internal.identity.PendingExternalEnrollmentAdministrationSummary;
import org.egothor.server.internal.identity.SessionAssurancePolicyRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.index.IndexLifecycleHttpFacade;
import org.egothor.server.internal.index.PhysicalIndexAccessDeniedException;
import org.egothor.server.internal.pipeline.PipelineAdministrationService;
import org.egothor.server.internal.pipeline.PipelineDescriptor;
import org.egothor.server.internal.pipeline.PipelineDescriptorFingerprint;
import org.egothor.server.internal.pipeline.PipelineRegistryFormatException;
import org.egothor.server.internal.pipeline.PipelineTemplateRef;
import org.egothor.server.internal.security.SecurityAdministrationGroupSummary;
import org.egothor.server.internal.security.SecurityAdministrationIdentityInventoryResult;
import org.egothor.server.internal.search.ServerSearchContext;
import org.egothor.server.internal.search.ServerSearchFailureReason;
import org.egothor.server.internal.search.ServerSearchHitCountKind;
import org.egothor.server.internal.search.ServerSearchRequest;
import org.egothor.server.internal.search.ServerSearchResponse;
import org.egothor.server.internal.search.ServerSearchResultPolicy;
import org.egothor.server.internal.search.ServerSearchScorePolicy;
import org.egothor.server.internal.search.ServerSearchService;
import org.egothor.server.internal.search.ServerSearchStatus;
import org.egothor.server.internal.security.SecurityAdministrationAuditReadResult;
import org.egothor.server.internal.security.SecurityAdministrationApiKeyInventoryResult;
import org.egothor.server.internal.security.SecurityAdministrationApiKeyIssueResult;
import org.egothor.server.internal.security.SecurityAdministrationApiKeySummary;
import org.egothor.server.internal.security.SecurityAdministrationDocumentServerPermissionPolicyResult;
import org.egothor.server.internal.security.SecurityAdministrationIndexSecurityInventoryResult;
import org.egothor.server.internal.security.SecurityAdministrationIndexSecuritySummary;
import org.egothor.server.internal.security.SecurityAdministrationKeyInventoryResult;
import org.egothor.server.internal.security.SecurityAdministrationKeyProviderInventoryResult;
import org.egothor.server.internal.security.SecurityAdministrationKeyProviderSummary;
import org.egothor.server.internal.security.SecurityAdministrationKeySummary;
import org.egothor.server.internal.security.SecurityAdministrationExternalBindingResult;
import org.egothor.server.internal.security.SecurityAdministrationResult;
import org.egothor.server.internal.security.SecurityAdministrationRoleSummary;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.security.SecurityAdministrationService;
import org.egothor.server.internal.security.SecurityAdministrationSubjectSummary;
import org.egothor.server.internal.secrets.KeyReferenceKind;

final class ServiceBackedHttpApplicationFacade implements HttpApplicationFacade {

    private final IndexLifecycleHttpFacade lifecycleFacade;
    private final DocumentMutationService documentMutationService;
    private final ServerSearchService searchService;
    private final DirectSearchDisclosureGuard directSearchDisclosureGuard;
    private final DeleteByQueryGovernanceService governanceService;
    private final SecurityAdministrationService securityAdministrationService;
    private final LocalAccountRecoveryService localAccountRecoveryService;
    private final DocumentServerTokenIssuerService documentServerTokenIssuerService;
    private final PipelineAdministrationService pipelineAdministrationService;
    private final DocumentServerBackendIndexFromSourceService documentServerIndexFromSourceService;
    private final Clock clock;

    ServiceBackedHttpApplicationFacade(
            final IndexLifecycleHttpFacade lifecycleFacade,
            final DocumentMutationService documentMutationService,
            final ServerSearchService searchService,
            final DirectSearchDisclosureGuard directSearchDisclosureGuard,
            final DeleteByQueryGovernanceService governanceService,
            final SecurityAdministrationService securityAdministrationService,
            final LocalAccountRecoveryService localAccountRecoveryService,
            final DocumentServerTokenIssuerService documentServerTokenIssuerService,
            final PipelineAdministrationService pipelineAdministrationService,
            final DocumentServerBackendIndexFromSourceService documentServerIndexFromSourceService,
            final Clock clock) {
        this.lifecycleFacade = Objects.requireNonNull(lifecycleFacade, "lifecycleFacade");
        this.documentMutationService = Objects.requireNonNull(documentMutationService, "documentMutationService");
        this.searchService = Objects.requireNonNull(searchService, "searchService");
        this.directSearchDisclosureGuard = Objects.requireNonNull(
                directSearchDisclosureGuard, "directSearchDisclosureGuard");
        this.governanceService = Objects.requireNonNull(governanceService, "governanceService");
        this.securityAdministrationService = Objects.requireNonNull(
                securityAdministrationService,
                "securityAdministrationService");
        this.localAccountRecoveryService = Objects.requireNonNull(
                localAccountRecoveryService,
                "localAccountRecoveryService");
        this.documentServerTokenIssuerService = Objects.requireNonNull(
                documentServerTokenIssuerService,
                "documentServerTokenIssuerService");
        this.pipelineAdministrationService = Objects.requireNonNull(
                pipelineAdministrationService,
                "pipelineAdministrationService");
        this.documentServerIndexFromSourceService = Objects.requireNonNull(
                documentServerIndexFromSourceService,
                "documentServerIndexFromSourceService");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public HttpTransportResponse currentSession(
            final SubjectSession session,
            final HttpRequestIdentity identity) {
        return HttpTransportResponse.json(200, sessionStatusJson(identity, session));
    }

    @Override
    public HttpTransportResponse authenticatedTransportSession(
            final SubjectSession session,
            final HttpRequestIdentity identity) {
        return HttpTransportResponse.json(200, transportSessionJson(identity, session));
    }

    @Override
    public HttpTransportResponse anonymousCurrentSession(final HttpRequestIdentity identity) {
        return HttpTransportResponse.json(200, anonymousSessionStatusJson(identity));
    }

    @Override
    public HttpTransportResponse listIndexes(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        final List<IndexLifecycleHttpFacade.IndexLifecycleHttpSummary> indexes =
                lifecycleFacade.listIndexes(session, snapshot);
        final StringBuilder builder = new StringBuilder(64 + indexes.size() * 48);
        builder.append("{\"indexes\":[");
        for (int index = 0; index < indexes.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final IndexLifecycleHttpFacade.IndexLifecycleHttpSummary item = indexes.get(index);
            builder.append("{\"indexId\":").append(HttpTransportJson.quote(item.indexId()))
                    .append(",\"state\":").append(HttpTransportJson.quote(item.state()))
                    .append(",\"maySearch\":").append(item.maySearch());
            if (item.searchUnavailableReason() != null) {
                builder.append(",\"searchUnavailableReason\":")
                        .append(HttpTransportJson.quote(item.searchUnavailableReason()));
            }
            builder.append('}');
        }
        builder.append("]}");
        return HttpTransportResponse.json(200, builder.toString());
    }

    @Override
    public HttpTransportResponse anonymousIndexList(final HttpRequestIdentity identity) {
        return HttpTransportResponse.json(200, "{\"indexes\":[]}");
    }

    private static String sessionStatusJson(final HttpRequestIdentity identity, final SubjectSession session) {
        final StringBuilder builder = new StringBuilder(384);
        builder.append("{\"state\":\"AUTHENTICATED\",\"requestId\":")
                .append(HttpTransportJson.quote(identity.requestId()))
                .append(",\"correlationId\":").append(HttpTransportJson.quote(identity.correlationId()))
                .append(",\"subject\":{\"subjectId\":").append(HttpTransportJson.quote(session.subjectId()))
                .append("},\"authenticationMethodFamily\":")
                .append(HttpTransportJson.quote(authenticationMethodFamily(session)));
        if (session.authenticationMethod() == AuthenticationMethod.LOCAL_PASSWORD_MFA) {
            builder.append(",\"mfaSatisfied\":true");
        }
        if (session.expiresAt() != null) {
            builder.append(",\"expiresAt\":").append(HttpTransportJson.quote(session.expiresAt().toString()));
        }
        builder.append(",\"adminCapabilities\":")
                .append(adminCapabilitiesJson(session))
                .append('}');
        return builder.toString();
    }

    private static String adminCapabilitiesJson(final SubjectSession session) {
        final Set<IdentityPermission> permissions = session.identityPermissions();
        final boolean securityAdmin = hasPermission(permissions, IdentityPermission.SERVER_ADMIN)
                || hasPermission(permissions, IdentityPermission.SECURITY_ADMIN);
        final boolean indexLifecycle = securityAdmin
                || hasPermission(permissions, IdentityPermission.INDEX_CREATE)
                || hasPermission(permissions, IdentityPermission.INDEX_MANAGE)
                || hasPermission(permissions, IdentityPermission.INDEX_CONFIGURE_AUTOSTART);
        final boolean securityAdministration = securityAdmin;
        final boolean accessPolicyAdministration = securityAdmin;
        final boolean operationsAdministration = securityAdmin
                || hasPermission(permissions, IdentityPermission.DIAGNOSTICS_READ);
        final boolean keyProviderAdministration = securityAdmin;
        final boolean pipelineAdministration = securityAdmin
                || hasPermission(permissions, IdentityPermission.PIPELINE_MANAGE)
                || hasPermission(permissions, IdentityPermission.INDEX_CREATE)
                || hasPermission(permissions, IdentityPermission.INDEX_CONFIGURE_PIPELINE);
        final boolean auditRead = securityAdmin || hasPermission(permissions, IdentityPermission.AUDIT_READ);
        final boolean metaIndexAdministration = hasPermission(permissions, IdentityPermission.META_INDEX_MANAGE);
        final boolean adminConsole = indexLifecycle
                || metaIndexAdministration
                || securityAdministration
                || accessPolicyAdministration
                || operationsAdministration
                || keyProviderAdministration
                || pipelineAdministration
                || auditRead;
        return "{\"adminConsole\":" + adminConsole
                + ",\"metaIndexAdministration\":" + metaIndexAdministration
                + ",\"indexLifecycle\":" + indexLifecycle
                + ",\"securityAdministration\":" + securityAdministration
                + ",\"accessPolicyAdministration\":" + accessPolicyAdministration
                + ",\"operationsAdministration\":" + operationsAdministration
                + ",\"keyProviderAdministration\":" + keyProviderAdministration
                + ",\"pipelineAdministration\":" + pipelineAdministration
                + ",\"auditRead\":" + auditRead
                + "}";
    }

    private static boolean hasPermission(
            final Set<IdentityPermission> permissions,
            final IdentityPermission permission) {
        return permissions.contains(permission);
    }

    private static String anonymousSessionStatusJson(final HttpRequestIdentity identity) {
        return "{\"state\":\"ANONYMOUS\""
                + ",\"requestId\":" + HttpTransportJson.quote(identity.requestId())
                + ",\"correlationId\":" + HttpTransportJson.quote(identity.correlationId())
                + "}";
    }

    private static String transportSessionJson(final HttpRequestIdentity identity, final SubjectSession session) {
        return "{\"subjectId\":" + HttpTransportJson.quote(session.subjectId())
                + ",\"requestId\":" + HttpTransportJson.quote(identity.requestId())
                + "}";
    }

    private static String authenticationMethodFamily(final SubjectSession session) {
        return switch (session.authenticationMethod()) {
            case API_KEY -> "API_KEY";
            case LOCAL_PASSWORD_MFA -> "LOCAL_PASSWORD_MFA";
            case DEVELOPMENT_TRUSTED_NAME -> "DEVELOPMENT_TRUSTED";
            case EXTERNAL_EVIDENCE -> externalEvidenceFamily(session.providerId());
        };
    }

    private static String externalEvidenceFamily(final String providerId) {
        if (providerId == null) {
            return "UNKNOWN";
        }
        final String lower = providerId.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("mtls") || lower.contains("certificate")) {
            return "TRUSTED_PROXY_MTLS";
        }
        if (lower.contains("oidc") || lower.contains("entra") || lower.contains("google")) {
            return "EXTERNAL_OIDC";
        }
        if (lower.contains("saml")) {
            return "EXTERNAL_SAML";
        }
        return "UNKNOWN";
    }

    @Override
    public HttpTransportResponse createIndex(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        try {
            return lifecycle(
                    "{\"status\":\"CREATED\"",
                    lifecycleFacade.createStandardIndex(
                            HttpTransportJson.requireString(object, "indexId", 96),
                            HttpTransportJson.requireString(object, "displayName", 256),
                            HttpTransportJson.requireString(object, "ownerSubjectId", 64),
                            HttpTransportJson.requireString(object, "preset", 48),
                            session),
                    201);
        } catch (final IllegalStateException | IllegalArgumentException exception) {
            ignoreFailure(exception);
            return HttpTransportRouter.error(
                    422,
                    "INDEX_DESCRIPTOR_INVALID",
                    "Index descriptor is invalid.",
                    identity,
                    false);
        }
    }

    @Override
    public HttpTransportResponse openIndex(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String indexId) {
        return lifecycle("{\"status\":\"OPENED\"", lifecycleFacade.openIndex(indexId, session, snapshot,
                identity.authenticationContext(), identity.conflictContext(), identity.physicalExecutionPermit()));
    }

    @Override
    public HttpTransportResponse closeIndex(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String indexId) {
        return lifecycle("{\"status\":\"CLOSED\"", lifecycleFacade.closeIndex(indexId, session, snapshot,
                identity.authenticationContext(), identity.conflictContext(), identity.physicalExecutionPermit()));
    }

    @Override
    public HttpTransportResponse configureAutoStart(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String indexId,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final boolean enabled = optionalBoolean(object, "autoStart", false);
        try {
            return lifecycle(
                    enabled ? "{\"status\":\"AUTOSTART_ENABLED\"" : "{\"status\":\"AUTOSTART_DISABLED\"",
                    lifecycleFacade.configureAutoStart(indexId, enabled, session, snapshot,
                            identity.authenticationContext(), identity.conflictContext(),
                            identity.physicalExecutionPermit()));
        } catch (final PhysicalIndexAccessDeniedException exception) {
            return HttpTransportRouter.error(404, "INDEX_UNAVAILABLE", "Index is unavailable.", identity, false);
        } catch (final IllegalStateException | IllegalArgumentException exception) {
            ignoreFailure(exception);
            return HttpTransportRouter.error(
                    422,
                    "AUTOSTART_CONFIGURATION_REJECTED",
                    "Auto-start configuration was rejected.",
                    identity,
                    false);
        }
    }

    @Override
    public HttpTransportResponse putDocument(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String indexId,
            final String body) {
        final HttpStreamingDocument document = parseTransportDocument(body);
        final DocumentMutationResult result = new DocumentMutationStreamingWriter(documentMutationService)
                .write(indexId, document, mutationContext(session, snapshot, identity));
        return mutationResult(result, identity);
    }

    @Override
    public HttpTransportResponse indexDocumentsFromSource(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String indexId,
            final String body) {
        final DocumentServerBackendIndexFromSourceService.IndexFromSourceRequest request;
        try {
            request = DocumentServerBackendIndexFromSourceService.parseRequest(body);
        } catch (final IllegalArgumentException | IllegalStateException exception) {
            ignoreFailure(exception);
            return HttpTransportRouter.error(
                    400,
                    "INDEX_FROM_SOURCE_REQUEST_INVALID",
                    "Index-from-source request is invalid.",
                    identity,
                    false);
        }
        final DocumentServerBackendIndexFromSourceService.IndexFromSourceResponse result =
                documentServerIndexFromSourceService.index(
                        indexId,
                        request,
                        trustedDocumentServerMutationContext(session, snapshot, identity));
        if ("DISABLED".equals(result.status())) {
            return HttpTransportRouter.error(
                    503,
                    "DOCUMENT_SERVER_INDEX_FROM_SOURCE_DISABLED",
                    "Document-server index-from-source is unavailable.",
                    identity,
                    false);
        }
        return HttpTransportResponse.json(207, indexFromSourceJson(identity, result));
    }

    @Override
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // Any Kappa/projection runtime failure must discard the buffered page.
    public HttpTransportResponse search(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String indexId,
            final String body,
            final HttpTransportLimits limits) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final HttpSearchRequest searchRequest;
        try {
            searchRequest = HttpSearchRequest.parse(object, limits, searchService.limits());
        } catch (final HttpSearchRequest.SearchWindowValidationException exception) {
            ignoreFailure(exception);
            return HttpTransportRouter.error(
                    422,
                    "SEARCH_WINDOW_INVALID",
                    "Search result window is outside the supported bounds.",
                    identity,
                    false);
        }
        final DirectSearchDisclosureGuard.Proof proof = directSearchDisclosureGuard.capture(indexId);
        if (proof == null) {
            return HttpTransportRouter.error(404, "UNAUTHORIZED", "Search did not complete.", identity, false);
        }
        final ServerSearchRequest serverRequest = ServerSearchRequest.queryString(
                        indexId,
                        identity.requestId(),
                        identity.correlationId(),
                        searchRequest.query(),
                        searchRequest.defaultField(),
                        searchRequest.firstRankInclusive(),
                        searchRequest.limit(),
                        new ServerSearchResultPolicy(
                                true,
                                true,
                                ServerSearchScorePolicy.PLAIN_DECIMAL,
                                ServerSearchHitCountKind.REPORTED,
                                0L));
        final ServerSearchContext searchContext = new ServerSearchContext(
                        session,
                        snapshot,
                        identity.authenticationContext(),
                        ConflictContext.empty(),
                        clock.instant(),
                        identity.browserBinding());
        final ServerSearchResponse response = searchService.search(serverRequest, searchContext);
        if (response.failureReason() != null) {
            return searchFailure(response.failureReason(), identity);
        }
        if (response.status() != ServerSearchStatus.SUCCESS) {
            return HttpTransportRouter.error(
                    500,
                    "SEARCH_FAILED",
                    "Search did not complete.",
                    identity,
                    true);
        }
        final IdentityRepositorySnapshot beforeMaterialization = directSearchDisclosureGuard.verify(
                proof, searchContext, response);
        if (beforeMaterialization == null) {
            searchService.auditDiscardedDisclosure(searchContext, serverRequest);
            return HttpTransportRouter.error(500, "SEARCH_FAILED", "Search did not complete.", identity, true);
        }
        final String bufferedJson;
        try {
            bufferedJson = HttpSearchResponseJson.success(
                        identity,
                        indexId,
                        searchRequest,
                        response,
                        session,
                        beforeMaterialization,
                        documentServerTokenIssuerService::issueBackendSearchResultMaterializationToken,
                        documentServerIndexFromSourceService);
        } catch (final RuntimeException exception) {
            ignoreFailure(exception);
            searchService.auditDiscardedDisclosure(searchContext, serverRequest);
            return HttpTransportRouter.error(500, "SEARCH_FAILED", "Search did not complete.", identity, true);
        }
        final IdentityRepositorySnapshot afterMaterialization = directSearchDisclosureGuard.verify(
                proof, searchContext, response);
        if (afterMaterialization == null
                || !afterMaterialization.repositoryId().equals(beforeMaterialization.repositoryId())
                || afterMaterialization.sequence() != beforeMaterialization.sequence()) {
            searchService.auditDiscardedDisclosure(searchContext, serverRequest);
            return HttpTransportRouter.error(500, "SEARCH_FAILED", "Search did not complete.", identity, true);
        }
        return HttpTransportResponse.json(200, bufferedJson);
    }

    private static HttpTransportResponse searchFailure(
            final ServerSearchFailureReason reason,
            final HttpRequestIdentity identity) {
        return switch (reason) {
            case QUERY_TOO_LARGE, QUERY_UNSUPPORTED, QUERY_INVALID, FIELD_NOT_SEARCHABLE, PREFIX_NOT_ALLOWED,
                    VALIDATION_FAILED -> HttpTransportRouter.error(
                            422,
                            reason.name(),
                            "Search request is not supported for the current index contract.",
                            identity,
                            false);
            case KERNEL_SEARCH_FAILED, RESULT_REDACTION_FAILED, AUDIT_FAILURE, AUDIT_PRECOMMIT_FAILED ->
                    HttpTransportRouter.error(
                            500,
                            reason.name(),
                            "Search did not complete.",
                            identity,
                            true);
            default -> HttpTransportRouter.error(
                    404,
                    reason.name(),
                    "Search did not complete.",
                    identity,
                    false);
        };
    }

    @Override
    public HttpTransportResponse deleteByQuery(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String indexId,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final int fieldId = safeFieldId(HttpTransportJson.optionalLong(object, "fieldId", 0L));
        final long termHigh = HttpTransportJson.optionalLong(object, "termHashHigh", 0L);
        final long termLow = HttpTransportJson.optionalLong(object, "termHashLow", 0L);
        final DeleteByQueryGovernanceResult result = governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest(
                        indexId,
                        new ExactTermQuery(new FieldTermKey(fieldId, termHigh, termLow))),
                mutationContext(session, snapshot, identity));
        if (result.failureReason() == DeleteByQueryGovernanceFailureReason.UNAUTHORIZED) {
            return HttpTransportRouter.error(404, "INDEX_UNAVAILABLE", "Index is unavailable.", identity, false);
        }
        if (result.failureReason() != null) {
            return HttpTransportRouter.error(404, result.failureReason().name(), "Delete by query did not complete.", identity, false);
        }
        return HttpTransportResponse.json(200, "{\"status\":"
                + HttpTransportJson.quote(result.status().name())
                + ",\"deletedDocuments\":" + result.deletedDocuments() + "}");
    }

    @Override
    public HttpTransportResponse createSubject(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final String subjectId = HttpTransportJson.requireString(object, "subjectId", 64);
        final IdentitySubjectRecord subject;
        try {
            subject = new IdentitySubjectRecord(
                    subjectId,
                    true,
                    optionalString(object, "displayName", 256, "HTTP Subject"),
                    HttpTransportJson.optionalString(object, "description", 512),
                    optionalString(object, "securityDomainId", 64, "default"),
                    optionalString(object, "maxClearanceLabel", 128, "PUBLIC"),
                    safeInt(HttpTransportJson.optionalLong(object, "maxClearanceRank", 0L)),
                    optionalStringArray(object, "compartments", 128),
                    optionalString(object, "integrityLabel", 128, "ORDINARY"),
                    safeInt(HttpTransportJson.optionalLong(object, "integrityRank", 0L)),
                    List.of(),
                    List.of(),
                    List.of(),
                    Map.of());
        } catch (final IdentityRepositoryFormatException exception) {
            throw new IllegalArgumentException("Subject request is invalid.", exception);
        }
        final SecurityAdministrationResult result = securityAdministrationService.createSubject(session, subject);
        return securityResult(result, identity, 201);
    }

    @Override
    public HttpTransportResponse listSubjects(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        return identityInventory(
                securityAdministrationService.listSubjects(session),
                identity,
                "subjects");
    }

    @Override
    public HttpTransportResponse disableSubject(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.disableSubject(
                session,
                HttpTransportJson.requireString(object, "subjectId", 64));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse updateSubjectSecurity(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.updateIdentitySecurityLevels(
                session,
                HttpTransportJson.requireString(object, "subjectId", 64),
                HttpTransportJson.requireString(object, "maxClearanceLabel", 128),
                safeInt(HttpTransportJson.optionalLong(object, "maxClearanceRank", -1L)),
                optionalStringArray(object, "compartments", 128),
                HttpTransportJson.requireString(object, "integrityLabel", 128),
                safeInt(HttpTransportJson.optionalLong(object, "integrityRank", -1L)));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse updateSubjectContact(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        try {
            final LocalAccountRecoveryService.RecoveryAdministrationResult result =
                    localAccountRecoveryService.updateContact(
                            session,
                            HttpTransportJson.requireString(object, "subjectId", 64),
                            optionalRecoveryContact(object),
                            optionalBoolean(object, "clearContact", false));
            return recoveryAdministrationResult(result, identity, 200, false);
        } catch (final IdentityRepositoryFormatException | RecoveryRequestValidationException exception) {
            ignoreFailure(exception);
            return recoveryRequestRejected(identity);
        }
    }

    @Override
    public HttpTransportResponse issueSubjectRecovery(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        try {
            final LocalAccountRecoveryService.RecoveryAdministrationResult result =
                    localAccountRecoveryService.issueRecovery(
                            session,
                            HttpTransportJson.requireString(object, "subjectId", 64),
                            recoveryValidityMinutes(object),
                            optionalBoolean(object, "requireTotpRebind", false));
            return recoveryAdministrationResult(result, identity, 201, true);
        } catch (final IdentityRepositoryFormatException | RecoveryRequestValidationException exception) {
            ignoreFailure(exception);
            return recoveryRequestRejected(identity);
        }
    }

    @Override
    public HttpTransportResponse invalidateSubjectRecovery(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final LocalAccountRecoveryService.RecoveryAdministrationResult result =
                localAccountRecoveryService.invalidateRecovery(
                        session,
                        HttpTransportJson.requireString(object, "subjectId", 64));
        return recoveryAdministrationResult(result, identity, 200, false);
    }

    @Override
    public HttpTransportResponse subjectRecoveryState(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String subjectId) {
        final LocalAccountRecoveryService.RecoveryAdministrationResult result =
                localAccountRecoveryService.recoveryState(session, subjectId);
        return recoveryAdministrationResult(result, identity, 200, false);
    }

    @Override
    public HttpTransportResponse requestRecovery(final HttpRequestIdentity identity, final String body) {
        try {
            final Map<String, Object> object = HttpTransportJson.parseObject(body);
            final LocalAccountRecoveryService.SelfServiceRecoveryRequestResult result =
                    localAccountRecoveryService.requestSelfServiceRecovery(
                            HttpTransportJson.requireString(object, "username", 128));
            if (!result.serviceAvailable()) {
                return HttpTransportRouter.error(
                        503,
                        "RECOVERY_REQUEST_UNAVAILABLE",
                        "Self-service recovery request is unavailable.",
                        identity,
                        true);
            }
            return recoveryRequestAccepted(identity);
        } catch (final IdentityRepositoryFormatException | IllegalArgumentException exception) {
            ignoreFailure(exception);
            return HttpTransportRouter.error(
                    400,
                    "RECOVERY_REQUEST_INVALID",
                    "Recovery request is invalid.",
                    identity,
                    false);
        }
    }

    @Override
    public HttpTransportResponse confirmRecovery(final HttpRequestIdentity identity, final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        rejectPublicRecoverySubjectId(object);
        final LocalAccountRecoveryService.RecoveryConfirmationResult result =
                localAccountRecoveryService.confirmRecovery(
                        HttpTransportJson.requireString(object, "username", 128),
                        HttpTransportJson.requireString(object, "recoverySecret", 256));
        if (!"SUCCESS".equals(result.status().name())) {
            return HttpTransportRouter.error(
                    422,
                    result.reason().name(),
                    "Recovery confirmation did not complete.",
                    identity,
                    false);
        }
        final StringBuilder builder = new StringBuilder(192);
        builder.append("{\"status\":\"CONFIRMED\",\"passwordRecoveryToken\":")
                .append(HttpTransportJson.quote(result.passwordRecoveryToken()));
        if (result.totpRecoveryToken() != null) {
            builder.append(",\"totpRecoveryToken\":")
                    .append(HttpTransportJson.quote(result.totpRecoveryToken()));
        }
        builder.append(",\"expiresAt\":").append(HttpTransportJson.quote(result.expiresAt()))
                .append(",\"totpRequired\":").append(result.totpRequired())
                .append('}');
        return HttpTransportResponse.json(200, builder.toString());
    }

    @Override
    public HttpTransportResponse completeRecoveryPassword(final HttpRequestIdentity identity, final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        rejectPublicRecoverySubjectId(object);
        final String passwordRecoveryToken = HttpTransportJson.requireString(object, "passwordRecoveryToken", 256);
        final byte[] password = HttpTransportJson.requireString(object, "newPassword", 256)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try {
            final LocalAccountRecoveryService.RecoveryCompletionResult result =
                    localAccountRecoveryService.completePassword(passwordRecoveryToken, password);
            return recoveryCompletionResult(result, identity, "PASSWORD_RESET");
        } finally {
            Arrays.fill(password, (byte) 0);
        }
    }

    @Override
    public HttpTransportResponse completeRecoveryTotp(final HttpRequestIdentity identity, final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        rejectPublicRecoverySubjectId(object);
        final LocalAccountRecoveryService.RecoveryCompletionResult result =
                localAccountRecoveryService.completeTotp(
                        HttpTransportJson.requireString(object, "totpRecoveryToken", 256));
        return recoveryCompletionResult(result, identity, "TOTP_REBOUND");
    }

    private static void rejectPublicRecoverySubjectId(final Map<String, Object> object) {
        if (object.containsKey("subjectId")) {
            throw new IllegalArgumentException("Public recovery completion requests must not include subjectId.");
        }
    }

    @Override
    public HttpTransportResponse updateSessionAssurancePolicy(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SessionAssurancePolicyRecord policy;
        try {
            policy = new SessionAssurancePolicyRecord(
                    HttpTransportJson.requireString(object, "policyId", 64),
                    optionalBoolean(object, "enabled", true),
                    authenticationMethods(object),
                    optionalStringArray(object, "providerIds", 128),
                    HttpTransportJson.requireString(object, "maxClearanceLabel", 128),
                    safeInt(HttpTransportJson.optionalLong(object, "maxClearanceRank", -1L)),
                    optionalStringArray(object, "allowedCompartments", 128));
        } catch (final IdentityRepositoryFormatException exception) {
            throw new IllegalArgumentException("Session assurance policy request is invalid.", exception);
        }
        final SecurityAdministrationResult result = securityAdministrationService.updateSessionAssurancePolicy(
                session, policy);
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse createGroup(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final IdentityGroupRecord group;
        try {
            group = new IdentityGroupRecord(
                    HttpTransportJson.requireString(object, "groupId", 64),
                    true,
                    optionalString(object, "displayName", 256, "HTTP Group"),
                    HttpTransportJson.optionalString(object, "description", 512),
                    Map.of());
        } catch (final IdentityRepositoryFormatException exception) {
            throw new IllegalArgumentException("Group request is invalid.", exception);
        }
        final SecurityAdministrationResult result = securityAdministrationService.createGroup(session, group);
        return securityResult(result, identity, 201);
    }

    @Override
    public HttpTransportResponse listGroups(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        return identityInventory(
                securityAdministrationService.listGroups(session),
                identity,
                "groups");
    }

    @Override
    public HttpTransportResponse disableGroup(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.disableGroup(
                session,
                HttpTransportJson.requireString(object, "groupId", 64));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse addSubjectToGroup(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.addSubjectToGroup(
                session,
                HttpTransportJson.requireString(object, "subjectId", 64),
                HttpTransportJson.requireString(object, "groupId", 64));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse removeSubjectFromGroup(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.removeSubjectFromGroup(
                session,
                HttpTransportJson.requireString(object, "subjectId", 64),
                HttpTransportJson.requireString(object, "groupId", 64));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse createRole(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final String roleId = HttpTransportJson.requireString(object, "roleId", 64);
        final IdentityRoleRecord role;
        try {
            role = new IdentityRoleRecord(roleId, true, "HTTP Role", null, permissions(object));
        } catch (final IdentityRepositoryFormatException exception) {
            throw new IllegalArgumentException("Role request is invalid.", exception);
        }
        final SecurityAdministrationResult result = securityAdministrationService.createRole(session, role);
        return securityResult(result, identity, 201);
    }

    @Override
    public HttpTransportResponse listRoles(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        return identityInventory(
                securityAdministrationService.listRoles(session),
                identity,
                "roles");
    }

    @Override
    public HttpTransportResponse disableRole(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.disableRole(
                session,
                HttpTransportJson.requireString(object, "roleId", 64));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse updateRolePermissions(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.updateRolePermissions(
                session,
                HttpTransportJson.requireString(object, "roleId", 64),
                permissions(object));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse assignRole(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.assignRole(
                session,
                HttpTransportJson.requireString(object, "subjectId", 64),
                HttpTransportJson.requireString(object, "roleId", 64));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse revokeRole(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.revokeRole(
                session,
                HttpTransportJson.requireString(object, "subjectId", 64),
                HttpTransportJson.requireString(object, "roleId", 64));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse permissionCatalog(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        return identityInventory(
                securityAdministrationService.listPermissionCatalog(session),
                identity,
                "permissions");
    }

    @Override
    public HttpTransportResponse listExternalBindings(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        return externalBindingInventory(securityAdministrationService.listExternalBindings(session), identity);
    }

    @Override
    public HttpTransportResponse createExternalBinding(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationExternalBindingResult result = securityAdministrationService.createExternalBinding(
                session,
                HttpTransportJson.requireString(object, "subjectId", 64),
                externalBindingRequest(object));
        return externalBindingMutation(result, identity, 201);
    }

    @Override
    public HttpTransportResponse updateExternalBinding(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationExternalBindingResult result = securityAdministrationService.updateExternalBinding(
                session,
                HttpTransportJson.requireString(object, "mappingId", 64),
                HttpTransportJson.requireString(object, "subjectId", 64),
                externalBindingRequest(object));
        return externalBindingMutation(result, identity, 200);
    }

    @Override
    public HttpTransportResponse disableExternalBinding(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationExternalBindingResult result = securityAdministrationService.disableExternalBinding(
                session,
                HttpTransportJson.requireString(object, "mappingId", 64));
        return externalBindingMutation(result, identity, 200);
    }

    @Override
    public HttpTransportResponse listExternalEnrollmentPolicies(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final int limit) {
        final ExternalEnrollmentAdministrationResult result =
                securityAdministrationService.listExternalEnrollmentPolicies(session);
        return externalEnrollmentResponse(
                new ExternalEnrollmentAdministrationResult(
                        result.status(),
                        result.reason(),
                        result.affectedCount(),
                        limitList(result.policies(), limit),
                        result.enrollments(),
                        result.simulation()),
                identity,
                200,
                "External enrollment policy inventory is unavailable.");
    }

    @Override
    public HttpTransportResponse createExternalEnrollmentPolicy(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        try {
            final ExternalEnrollmentAdministrationResult result =
                    securityAdministrationService.upsertExternalEnrollmentPolicy(
                            session,
                            externalEnrollmentPolicyRequest(object),
                            true);
            return externalEnrollmentResponse(result, identity, 201,
                    "External enrollment policy operation did not complete.");
        } catch (final IdentityRepositoryFormatException exception) {
            ignoreFailure(exception);
            return externalEnrollmentRequestRejected(identity);
        }
    }

    @Override
    public HttpTransportResponse updateExternalEnrollmentPolicy(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        try {
            final ExternalEnrollmentAdministrationResult result =
                    securityAdministrationService.upsertExternalEnrollmentPolicy(
                            session,
                            externalEnrollmentPolicyRequest(object),
                            false);
            return externalEnrollmentResponse(result, identity, 200,
                    "External enrollment policy operation did not complete.");
        } catch (final IdentityRepositoryFormatException exception) {
            ignoreFailure(exception);
            return externalEnrollmentRequestRejected(identity);
        }
    }

    @Override
    public HttpTransportResponse disableExternalEnrollmentPolicy(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final ExternalEnrollmentAdministrationResult result =
                securityAdministrationService.disableExternalEnrollmentPolicy(
                        session,
                        HttpTransportJson.requireString(object, "policyId", 64));
        return externalEnrollmentResponse(result, identity, 200,
                "External enrollment policy operation did not complete.");
    }

    @Override
    public HttpTransportResponse listExternalEnrollments(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final int limit) {
        final ExternalEnrollmentAdministrationResult result =
                securityAdministrationService.listExternalEnrollments(session);
        return externalEnrollmentResponse(
                new ExternalEnrollmentAdministrationResult(
                        result.status(),
                        result.reason(),
                        result.affectedCount(),
                        result.policies(),
                        limitList(result.enrollments(), limit),
                        result.simulation()),
                identity,
                200,
                "External enrollment inventory is unavailable.");
    }

    @Override
    public HttpTransportResponse approveExternalEnrollment(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final ExternalEnrollmentAdministrationResult result =
                securityAdministrationService.approveExternalEnrollment(
                        session,
                        HttpTransportJson.requireString(object, "enrollmentId", 96),
                        HttpTransportJson.optionalString(object, "subjectId", 64));
        return externalEnrollmentResponse(result, identity, 200,
                "External enrollment approval did not complete.");
    }

    @Override
    public HttpTransportResponse rejectExternalEnrollment(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final ExternalEnrollmentAdministrationResult result =
                securityAdministrationService.decideExternalEnrollment(
                        session,
                        HttpTransportJson.requireString(object, "enrollmentId", 96),
                        false);
        return externalEnrollmentResponse(result, identity, 200,
                "External enrollment rejection did not complete.");
    }

    @Override
    public HttpTransportResponse expireExternalEnrollment(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final ExternalEnrollmentAdministrationResult result =
                securityAdministrationService.decideExternalEnrollment(
                        session,
                        HttpTransportJson.requireString(object, "enrollmentId", 96),
                        true);
        return externalEnrollmentResponse(result, identity, 200,
                "External enrollment expiration did not complete.");
    }

    @Override
    public HttpTransportResponse simulateExternalEnrollment(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final ExternalEnrollmentAdministrationResult result =
                securityAdministrationService.simulateExternalEnrollment(
                        session,
                        externalBindingRequest(object));
        return externalEnrollmentResponse(result, identity, 200,
                "External enrollment simulation did not complete.");
    }

    @Override
    public HttpTransportResponse auditEvents(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final int limit,
            final int offset) {
        final SecurityAdministrationAuditReadResult result = securityAdministrationService.readAudit(session, limit, offset);
        if (!"SUCCESS".equals(result.result().status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.result().status().name()) ? 404 : 422,
                    result.result().reason().name(),
                    "Audit summaries are unavailable.",
                    identity,
                    false);
        }
        return HttpTransportResponse.json(200, auditEventsResponse(result));
    }

    @Override
    public HttpTransportResponse listIndexSecurity(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        return indexSecurityInventory(securityAdministrationService.listIndexSecurity(session), identity);
    }

    @Override
    public HttpTransportResponse transferIndexOwner(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final IndexOwnerTransferRequest request = indexOwnerTransferRequest(object);
        final SecurityAdministrationResult result = securityAdministrationService.transferIndexOwner(
                session,
                request.indexId(),
                request.ownerSubjectId(),
                identity.physicalSecurityExecution());
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse grantIndexAcl(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final IndexAclMutationRequest request = indexAclMutationRequest(HttpTransportJson.parseObject(body));
        final SecurityAdministrationResult result = securityAdministrationService.grantIndexAcl(
                session,
                request.indexId(),
                request.principalKind(),
                request.principalId(),
                request.permission(),
                identity.physicalSecurityExecution());
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse revokeIndexAcl(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final IndexAclMutationRequest request = indexAclMutationRequest(HttpTransportJson.parseObject(body));
        final SecurityAdministrationResult result = securityAdministrationService.revokeIndexAcl(
                session,
                request.indexId(),
                request.principalKind(),
                request.principalId(),
                request.permission(),
                identity.physicalSecurityExecution());
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse updateIndexConfidentiality(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final IndexConfidentialityRequest request = indexConfidentialityRequest(HttpTransportJson.parseObject(body));
        final SecurityAdministrationResult result = securityAdministrationService.updateConfidentiality(
                session,
                request.indexId(),
                request.descriptor(),
                request.policy(),
                identity.physicalSecurityExecution());
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse updateIndexIntegrity(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final IndexIntegrityRequest request = indexIntegrityRequest(HttpTransportJson.parseObject(body));
        final SecurityAdministrationResult result = securityAdministrationService.updateIntegrity(
                session,
                request.indexId(),
                request.descriptor(),
                request.policy(),
                identity.physicalSecurityExecution());
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse updateIndexLevelRegistries(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final IndexLevelRegistryRequest request = indexLevelRegistryRequest(HttpTransportJson.parseObject(body));
        final SecurityAdministrationResult result = securityAdministrationService.updateLevelRegistries(
                session,
                request.indexId(),
                request.confidentialityLevels(),
                request.integrityLevels(),
                identity.physicalSecurityExecution());
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse updateIndexConflict(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final IndexConflictRequest request = indexConflictRequest(HttpTransportJson.parseObject(body));
        final SecurityAdministrationResult result = securityAdministrationService.updateConflict(
                session,
                request.indexId(),
                request.descriptor(),
                request.policy(),
                identity.physicalSecurityExecution());
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse updateIndexAcceptedAuthentication(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final IndexAcceptedAuthenticationRequest request =
                indexAcceptedAuthenticationRequest(HttpTransportJson.parseObject(body));
        final SecurityAdministrationResult result = securityAdministrationService.updateAcceptedAuthenticationPolicy(
                session,
                request.indexId(),
                request.policy(),
                identity.physicalSecurityExecution());
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse keyProviders(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        final SecurityAdministrationKeyProviderInventoryResult result =
                securityAdministrationService.listKeyProviders(session);
        if (!"SUCCESS".equals(result.result().status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.result().status().name()) ? 404 : 422,
                    result.result().reason().name(),
                    "Key provider inventory is unavailable.",
                    identity,
                    false);
        }
        return HttpTransportResponse.json(200, keyProviderInventory(result));
    }

    @Override
    public HttpTransportResponse adminKeys(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        final SecurityAdministrationKeyInventoryResult result = securityAdministrationService.listAdminKeys(session);
        return keyInventoryResponse(result, identity, "Key inventory is unavailable.");
    }

    @Override
    public HttpTransportResponse ownKeys(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        final SecurityAdministrationKeyInventoryResult result = securityAdministrationService.listOwnKeys(session);
        return keyInventoryResponse(result, identity, "Key inventory is unavailable.");
    }

    @Override
    public HttpTransportResponse apiKeys(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        final SecurityAdministrationApiKeyInventoryResult result = securityAdministrationService.listApiKeys(session);
        return apiKeyInventoryResponse(result, identity);
    }

    @Override
    public HttpTransportResponse issueApiKey(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        try (SecurityAdministrationApiKeyIssueResult result = securityAdministrationService.issueApiKey(
                session,
                HttpTransportJson.requireString(object, "subjectId", 64),
                HttpTransportJson.requireString(object, "verificationSecretRef", 64),
                HttpTransportJson.optionalString(object, "notBefore", 40),
                HttpTransportJson.optionalString(object, "notAfter", 40))) {
            return apiKeyIssueResponse(result, identity);
        }
    }

    @Override
    public HttpTransportResponse issueDocumentServerToken(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final DocumentServerTokenIssueRequest request = documentServerTokenRequest(object);
        final DocumentServerTokenIssueResult result = documentServerTokenIssuerService.issue(
                session,
                snapshot,
                request,
                identity.requestId(),
                identity.correlationId());
        return documentServerTokenIssueResponse(result, identity);
    }

    @Override
    public HttpTransportResponse documentServerPermissionPolicy(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String documentStoreDomainId) {
        final SecurityAdministrationDocumentServerPermissionPolicyResult result =
                securityAdministrationService.readDocumentServerPermissionPolicy(session, documentStoreDomainId);
        return documentServerPermissionPolicyResponse(result, identity, 200);
    }

    @Override
    public HttpTransportResponse updateDocumentServerPermissionPolicy(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String documentStoreDomainId,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final DocumentServerPermissionPolicyRequest request =
                documentServerPermissionPolicyRequest(documentStoreDomainId, object);
        final SecurityAdministrationDocumentServerPermissionPolicyResult result =
                securityAdministrationService.updateDocumentServerPermissionPolicy(
                        session,
                        documentStoreDomainId,
                        request.enabled(),
                        request.grants());
        return documentServerPermissionPolicyResponse(result, identity, 200);
    }

    @Override
    public HttpTransportResponse disableApiKey(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.disableApiKey(
                session,
                HttpTransportJson.requireString(object, "credentialId", 96));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse generateKey(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.generateKey(
                session,
                HttpTransportJson.requireString(object, "ownerSubjectId", 64),
                HttpTransportJson.requireString(object, "keyReferenceId", 64),
                KeyReferenceKind.valueOf(HttpTransportJson.requireString(object, "providerKind", 32)),
                HttpTransportJson.requireString(object, "algorithmId", 64));
        return securityResult(result, identity, 201);
    }

    @Override
    public HttpTransportResponse importKey(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.importKeyFromMonitoredFile(
                session,
                HttpTransportJson.requireString(object, "filename", 128),
                HttpTransportJson.requireString(object, "ownerSubjectId", 64),
                HttpTransportJson.requireString(object, "keyReferenceId", 64),
                KeyReferenceKind.valueOf(HttpTransportJson.requireString(object, "providerKind", 32)),
                HttpTransportJson.requireString(object, "algorithmId", 64));
        return securityResult(result, identity, 201);
    }

    @Override
    public HttpTransportResponse assignKey(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.assignKeyToSubject(
                session,
                HttpTransportJson.requireString(object, "keyReferenceId", 64),
                HttpTransportJson.requireString(object, "ownerSubjectId", 64));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse disableOwnKey(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.disableOwnKey(
                session,
                HttpTransportJson.requireString(object, "keyReferenceId", 64));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse deleteOwnKey(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final SecurityAdministrationResult result = securityAdministrationService.deleteOwnKey(
                session,
                HttpTransportJson.requireString(object, "keyReferenceId", 64));
        return securityResult(result, identity, 200);
    }

    @Override
    public HttpTransportResponse pipelineComponents(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        final PipelineAdministrationService.ComponentInventoryResult result =
                pipelineAdministrationService.listComponents(session);
        if (result.status() != PipelineAdministrationService.AdministrationStatus.SUCCESS) {
            return pipelineError(result.status(), result.reason(), "Pipeline components are unavailable.", identity);
        }
        return HttpTransportResponse.json(200, componentInventory(result));
    }

    @Override
    public HttpTransportResponse pipelineTemplates(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        final PipelineAdministrationService.TemplateInventoryResult result =
                pipelineAdministrationService.listTemplates(session);
        if (result.status() != PipelineAdministrationService.AdministrationStatus.SUCCESS) {
            return pipelineError(result.status(), result.reason(), "Pipeline templates are unavailable.", identity);
        }
        return HttpTransportResponse.json(200, templateInventory(result));
    }

    @Override
    public HttpTransportResponse pipelineTemplate(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String templateId) {
        final PipelineAdministrationService.TemplateDetailResult result =
                pipelineAdministrationService.templateDetail(session, templateId, 0);
        if (result.status() != PipelineAdministrationService.AdministrationStatus.SUCCESS) {
            return pipelineError(result.status(), result.reason(), "Pipeline template is unavailable.", identity);
        }
        return HttpTransportResponse.json(200, "{\"template\":" + template(result.template(), true) + "}");
    }

    @Override
    public HttpTransportResponse createPipelineTemplate(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final PipelineAdministrationService.TemplateMutationResult result =
                pipelineAdministrationService.createTemplate(
                        session,
                        HttpTransportJson.requireString(object, "templateId", 64),
                        HttpTransportJson.requireString(object, "displayName", 256),
                        HttpTransportJson.optionalString(object, "description", 512),
                        pipelineDescriptor(requiredObject(object, "descriptor")));
        return templateMutationResponse(result, identity, 201);
    }

    @Override
    public HttpTransportResponse updatePipelineTemplate(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final PipelineAdministrationService.TemplateMutationResult result =
                pipelineAdministrationService.updateTemplate(
                        session,
                        HttpTransportJson.requireString(object, "templateId", 64),
                        safeInt(HttpTransportJson.optionalLong(object, "version", 0L)),
                        pipelineDescriptor(requiredObject(object, "descriptor")));
        return templateMutationResponse(result, identity, 200);
    }

    @Override
    public HttpTransportResponse activatePipelineTemplate(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        return transitionPipelineTemplate(session, identity, body, "activate");
    }

    @Override
    public HttpTransportResponse deprecatePipelineTemplate(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        return transitionPipelineTemplate(session, identity, body, "deprecate");
    }

    @Override
    public HttpTransportResponse disablePipelineTemplate(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        return transitionPipelineTemplate(session, identity, body, "disable");
    }

    @Override
    public HttpTransportResponse bindPipelineTemplate(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String indexId,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final PipelineTemplateRef reference = pipelineTemplateRef(object);
        if (!lifecycleFacade.isPipelineTemplateBindingAuthorized(indexId, session, snapshot,
                identity.authenticationContext(), identity.conflictContext())) {
            return HttpTransportRouter.error(404, "INDEX_UNAVAILABLE", "Index is unavailable.", identity, false);
        }
        final PipelineAdministrationService.TemplateBindingResult binding =
                pipelineAdministrationService.materializeForBinding(session, reference);
        if (binding.status() != PipelineAdministrationService.AdministrationStatus.SUCCESS) {
            return pipelineError(binding.status(), binding.reason(), "Pipeline template binding is unavailable.", identity);
        }
        try {
            return lifecycle("{\"status\":\"BOUND_PIPELINE\"",
                    lifecycleFacade.bindPipelineTemplate(indexId, reference, session, snapshot,
                            identity.authenticationContext(), identity.conflictContext(),
                            identity.physicalExecutionPermit()));
        } catch (final PhysicalIndexAccessDeniedException exception) {
            return HttpTransportRouter.error(404, "INDEX_UNAVAILABLE", "Index is unavailable.", identity, false);
        } catch (final IllegalStateException | UncheckedIOException exception) {
            ignoreFailure(exception);
            return HttpTransportRouter.error(
                    404,
                    "PIPELINE_BINDING_UNAVAILABLE",
                    "Pipeline template binding is unavailable.",
                    identity,
                    false);
        }
    }

    @Override
    public HttpTransportResponse simulatePipelineTemplate(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String templateId,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final PipelineAdministrationService.SimulationResult result =
                pipelineAdministrationService.simulateTemplate(
                        session,
                        templateId,
                        HttpTransportJson.requireString(object, "input", 4096));
        return simulationResponse(result, identity);
    }

    @Override
    public HttpTransportResponse simulatePipelineDescriptor(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final PipelineAdministrationService.SimulationResult result =
                pipelineAdministrationService.simulateDescriptor(
                        session,
                        pipelineDescriptor(requiredObject(object, "descriptor")),
                        HttpTransportJson.requireString(object, "input", 4096));
        return simulationResponse(result, identity);
    }

    @Override
    public HttpTransportResponse updatePipelineComponentSimulationPolicy(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final PipelineAdministrationService.ComponentPolicyMutationResult result =
                pipelineAdministrationService.updateSimulationPolicy(
                        session,
                        HttpTransportJson.requireString(object, "componentId", 64),
                        PipelineAdministrationService.SimulationPolicy.valueOf(
                                HttpTransportJson.requireString(object, "simulationPolicy", 16)));
        if (result.status() != PipelineAdministrationService.AdministrationStatus.SUCCESS) {
            return pipelineError(result.status(), result.reason(), "Pipeline component policy is unavailable.", identity);
        }
        return HttpTransportResponse.json(200, "{\"status\":\"UPDATED\",\"component\":"
                + component(result.component()) + "}");
    }

    private DocumentMutationContext mutationContext(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        return new DocumentMutationContext(
                session,
                snapshot,
                identity.authenticationContext(),
                identity.conflictContext(),
                clock.instant(),
                identity.requestId(),
                identity.correlationId(),
                org.egothor.server.internal.document.DocumentMutationTrustContext.ordinary(),
                identity.physicalExecutionPermit());
    }

    private DocumentMutationContext trustedDocumentServerMutationContext(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity) {
        return new DocumentMutationContext(
                session,
                snapshot,
                identity.authenticationContext(),
                identity.conflictContext(),
                clock.instant(),
                identity.requestId(),
                identity.correlationId(),
                org.egothor.server.internal.document.DocumentMutationTrustContext.documentServerBackedIndexing(),
                identity.physicalExecutionPermit());
    }

    private static String indexFromSourceJson(
            final HttpRequestIdentity identity,
            final DocumentServerBackendIndexFromSourceService.IndexFromSourceResponse result) {
        final StringBuilder builder = new StringBuilder(256 + result.results().size() * 192);
        builder.append("{\"requestId\":").append(HttpTransportJson.quote(identity.requestId()))
                .append(",\"correlationId\":").append(HttpTransportJson.quote(identity.correlationId()))
                .append(",\"status\":").append(HttpTransportJson.quote(result.status()))
                .append(",\"acceptedSourceCount\":").append(result.acceptedSourceCount())
                .append(",\"indexedSourceCount\":").append(result.indexedSourceCount())
                .append(",\"failedSourceCount\":").append(result.failedSourceCount())
                .append(",\"results\":[");
        for (int index = 0; index < result.results().size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final DocumentServerBackendIndexFromSourceService.IndexFromSourceItemResult item =
                    result.results().get(index);
            builder.append("{\"sourceIndex\":").append(item.sourceIndex())
                    .append(",\"sourceKeyFingerprint\":").append(HttpTransportJson.quote(item.sourceKeyFingerprint()))
                    .append(",\"status\":").append(HttpTransportJson.quote(item.status()))
                    .append(",\"reason\":").append(HttpTransportJson.quote(item.reason()))
                    .append(",\"authorityReason\":").append(HttpTransportJson.quote(item.authorityReason()))
                    .append(",\"authorizationReason\":").append(HttpTransportJson.quote(item.authorizationReason()))
                    .append(",\"targetIndexReason\":").append(HttpTransportJson.quote(item.targetIndexReason()))
                    .append(",\"indexed\":").append(item.indexed())
                    .append('}');
        }
        builder.append("]}");
        return builder.toString();
    }

    private HttpTransportResponse transitionPipelineTemplate(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String body,
            final String operation) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final String templateId = HttpTransportJson.requireString(object, "templateId", 64);
        final int version = safeInt(HttpTransportJson.optionalLong(object, "version", 0L));
        final PipelineAdministrationService.TemplateMutationResult result;
        if ("activate".equals(operation)) {
            result = pipelineAdministrationService.activateTemplate(session, templateId, version);
        } else if ("deprecate".equals(operation)) {
            result = pipelineAdministrationService.deprecateTemplate(session, templateId, version);
        } else {
            result = pipelineAdministrationService.disableTemplate(session, templateId, version);
        }
        return templateMutationResponse(result, identity, 200);
    }

    private static HttpTransportResponse templateMutationResponse(
            final PipelineAdministrationService.TemplateMutationResult result,
            final HttpRequestIdentity identity,
            final int successStatus) {
        if (result.status() != PipelineAdministrationService.AdministrationStatus.SUCCESS) {
            return pipelineError(result.status(), result.reason(), "Pipeline template mutation is unavailable.", identity);
        }
        return HttpTransportResponse.json(successStatus, "{\"status\":\""
                + ("201".equals(Integer.toString(successStatus)) ? "CREATED" : "UPDATED")
                + "\",\"template\":" + template(result.template(), true) + "}");
    }

    private static HttpTransportResponse simulationResponse(
            final PipelineAdministrationService.SimulationResult result,
            final HttpRequestIdentity identity) {
        if (result.status() != PipelineAdministrationService.AdministrationStatus.SUCCESS) {
            return pipelineError(result.status(), result.reason(), "Pipeline simulation is unavailable.", identity);
        }
        final StringBuilder builder = new StringBuilder(128 + result.tokens().size() * 64);
        builder.append("{\"status\":\"SIMULATED\",\"descriptorFingerprint\":")
                .append(HttpTransportJson.quote(result.descriptorFingerprint()))
                .append(",\"tokenCount\":").append(result.tokenCount())
                .append(",\"truncated\":").append(result.truncated())
                .append(",\"diagnosticCount\":").append(result.diagnosticCount())
                .append(",\"tokens\":[");
        for (int index = 0; index < result.tokens().size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final PipelineAdministrationService.TokenPreview token = result.tokens().get(index);
            builder.append("{\"token\":").append(HttpTransportJson.quote(token.token()))
                    .append(",\"startOffset\":").append(token.startOffset())
                    .append(",\"endOffset\":").append(token.endOffset())
                    .append(",\"kind\":").append(HttpTransportJson.quote(token.kind()))
                    .append('}');
        }
        builder.append("],\"diagnostics\":").append(HttpTransportJson.stringArray(result.diagnostics())).append('}');
        return HttpTransportResponse.json(200, builder.toString());
    }

    private static HttpTransportResponse pipelineError(
            final PipelineAdministrationService.AdministrationStatus status,
            final PipelineAdministrationService.AdministrationReason reason,
            final String message,
            final HttpRequestIdentity identity) {
        final int statusCode = status == PipelineAdministrationService.AdministrationStatus.DENIED ? 404 : 422;
        return HttpTransportRouter.error(statusCode, reason.name(), message, identity, false);
    }

    private static String componentInventory(final PipelineAdministrationService.ComponentInventoryResult result) {
        final StringBuilder builder = new StringBuilder(96 + result.components().size() * 96);
        builder.append("{\"status\":\"SUCCESS\",\"components\":[");
        for (int index = 0; index < result.components().size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append(component(result.components().get(index)));
        }
        builder.append("]}");
        return builder.toString();
    }

    private static String component(final PipelineAdministrationService.ComponentSummary summary) {
        return "{\"componentId\":" + HttpTransportJson.quote(summary.componentId())
                + ",\"kind\":" + HttpTransportJson.quote(summary.kind())
                + ",\"behaviorVersion\":" + HttpTransportJson.quote(summary.behaviorVersion())
                + ",\"allowedOptionIds\":" + HttpTransportJson.stringArray(summary.allowedOptionIds())
                + ",\"descriptorFingerprint\":" + HttpTransportJson.quote(summary.descriptorFingerprint())
                + ",\"deprecated\":" + summary.deprecated()
                + ",\"disabled\":" + summary.disabled()
                + ",\"simulationPolicy\":" + HttpTransportJson.quote(summary.simulationPolicy()) + "}";
    }

    private static String templateInventory(final PipelineAdministrationService.TemplateInventoryResult result) {
        final StringBuilder builder = new StringBuilder(96 + result.templates().size() * 160);
        builder.append("{\"status\":\"SUCCESS\",\"templates\":[");
        for (int index = 0; index < result.templates().size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append(template(result.templates().get(index), false));
        }
        builder.append("]}");
        return builder.toString();
    }

    private static String template(final PipelineAdministrationService.TemplateSummary summary, final boolean detail) {
        final StringBuilder builder = new StringBuilder(256);
        builder.append("{\"templateId\":").append(HttpTransportJson.quote(summary.templateId()))
                .append(",\"displayName\":").append(HttpTransportJson.quote(summary.displayName()))
                .append(",\"description\":").append(HttpTransportJson.quote(summary.description()))
                .append(",\"version\":").append(summary.version())
                .append(",\"state\":").append(HttpTransportJson.quote(summary.state()))
                .append(",\"descriptorFingerprint\":").append(HttpTransportJson.quote(summary.descriptorFingerprint()))
                .append(",\"analyzerId\":").append(HttpTransportJson.quote(summary.analyzerId()))
                .append(",\"componentIds\":").append(HttpTransportJson.stringArray(summary.componentIds()))
                .append(",\"usableForNewBinding\":").append(summary.usableForNewBinding());
        if (detail && summary.descriptor() != null) {
            builder.append(",\"descriptor\":").append(descriptor(summary.descriptor()));
        }
        builder.append('}');
        return builder.toString();
    }

    private static String descriptor(final PipelineAdministrationService.DescriptorSummary summary) {
        return "{\"analyzerName\":" + HttpTransportJson.quote(summary.analyzerName())
                + ",\"tokenizerComponentId\":" + HttpTransportJson.quote(summary.tokenizerComponentId())
                + ",\"tokenFilterComponentIds\":" + HttpTransportJson.stringArray(summary.tokenFilterComponentIds())
                + ",\"languageTag\":" + HttpTransportJson.quote(summary.languageTag())
                + ",\"caseFolding\":" + HttpTransportJson.quote(summary.caseFolding())
                + ",\"stemming\":" + HttpTransportJson.quote(summary.stemming()) + "}";
    }

    private static PipelineTemplateRef pipelineTemplateRef(final Map<String, Object> object) {
        return new PipelineTemplateRef(
                HttpTransportJson.requireString(object, "templateId", 64),
                safeInt(HttpTransportJson.optionalLong(object, "version", 0L)),
                new PipelineDescriptorFingerprint(HttpTransportJson.requireString(object, "descriptorFingerprint", 80)));
    }

    private static PipelineDescriptor pipelineDescriptor(final Map<String, Object> object) {
        rejectForbiddenPipelineDescriptorFields(object);
        try {
            return PipelineDescriptor.create(
                    HttpTransportJson.requireString(object, "analyzerName", 256),
                    HttpTransportJson.requireString(object, "tokenizerComponentId", 64),
                    optionalStringArray(object, "charFilterComponentIds", 64),
                    optionalStringArray(object, "tokenFilterComponentIds", 64),
                    optionalStringArray(object, "normalizerComponentIds", 64),
                    optionalString(object, "languageTag", 64, "und"),
                    optionalString(object, "caseFolding", 64, "NONE"),
                    optionalString(object, "stemming", 64, "NONE"),
                    optionalString(object, "stopwordsRef", 128, ""),
                    optionalString(object, "synonymsRef", 128, ""),
                    optionalString(object, "charMapRef", 128, ""),
                    optionalStringMap(object, "componentOptions", 128));
        } catch (final PipelineRegistryFormatException | IllegalArgumentException exception) {
            ignoreFailure(exception);
            throw new IllegalArgumentException("Pipeline descriptor is invalid.", exception);
        }
    }

    private static Map<String, Object> requiredObject(final Map<String, Object> object, final String name) {
        final Object value = object.get(name);
        if (value instanceof Map<?, ?> map) {
            final LinkedHashMap<String, Object> result = new LinkedHashMap<>();
            for (final Map.Entry<?, ?> entry : map.entrySet()) {
                result.put((String) entry.getKey(), entry.getValue());
            }
            return result;
        }
        throw new IllegalArgumentException("JSON object field is missing.");
    }

    private static Map<String, String> optionalStringMap(
            final Map<String, Object> object,
            final String name,
            final int maxLength) {
        final Object value = object.get(name);
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("JSON object field is invalid.");
        }
        final LinkedHashMap<String, String> result = new LinkedHashMap<>();
        for (final Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getKey() instanceof String key && entry.getValue() instanceof String text
                    && key.length() <= maxLength && text.length() <= maxLength) {
                result.put(key, text);
            } else {
                throw new IllegalArgumentException("JSON object field is invalid.");
            }
        }
        return Map.copyOf(result);
    }

    private static void rejectForbiddenPipelineDescriptorFields(final Map<?, ?> object) {
        for (final Map.Entry<?, ?> entry : object.entrySet()) {
            if (!(entry.getKey() instanceof String key)) {
                throw new IllegalArgumentException("Pipeline descriptor contains a non-string field.");
            }
            if ("className".equals(key)
                    || "implementationClass".equals(key)
                    || "script".equals(key)
                    || "jar".equals(key)
                    || "jarUrl".equals(key)
                    || "pluginUrl".equals(key)
                    || "serviceLoader".equals(key)
                    || "resourceUrl".equals(key)
                    || "networkUrl".equals(key)
                    || "filePath".equals(key)
                    || "absolutePath".equals(key)) {
                throw new IllegalArgumentException("Pipeline descriptor contains a forbidden field.");
            }
            final Object value = entry.getValue();
            if (value instanceof Map<?, ?> nested) {
                rejectForbiddenPipelineDescriptorFields(nested);
            } else if (value instanceof List<?> list) {
                rejectForbiddenPipelineDescriptorArray(list);
            }
        }
    }

    private static void rejectForbiddenPipelineDescriptorArray(final List<?> list) {
        for (final Object value : list) {
            if (value instanceof Map<?, ?> nested) {
                rejectForbiddenPipelineDescriptorFields(nested);
            } else if (value instanceof List<?> childList) {
                rejectForbiddenPipelineDescriptorArray(childList);
            }
        }
    }

    private static HttpTransportResponse lifecycle(
            final String prefix,
            final IndexLifecycleHttpFacade.IndexLifecycleHttpSummary summary) {
        return lifecycle(prefix, summary, 200);
    }

    private static HttpTransportResponse lifecycle(
            final String prefix,
            final IndexLifecycleHttpFacade.IndexLifecycleHttpSummary summary,
            final int statusCode) {
        return HttpTransportResponse.json(statusCode, prefix
                + ",\"indexId\":" + HttpTransportJson.quote(summary.indexId())
                + ",\"state\":" + HttpTransportJson.quote(summary.state()) + "}");
    }

    private static int safeFieldId(final long value) {
        if (value < 0L || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("fieldId is outside supported bounds.");
        }
        return (int) value;
    }

    private static int safeInt(final long value) {
        if (value < 0L || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Numeric field is outside supported bounds.");
        }
        return (int) value;
    }

    private static int recoveryValidityMinutes(final Map<String, Object> object) {
        final long value = HttpTransportJson.optionalLong(object, "validityMinutes", 15L);
        if (value < 1L || value > 60L) {
            throw new RecoveryRequestValidationException();
        }
        return (int) value;
    }

    private static String optionalRecoveryContact(final Map<String, Object> object) {
        final Object value = object.get("contactValue");
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            if (text.length() > 254) {
                throw new RecoveryRequestValidationException();
            }
            return text;
        }
        throw new IllegalArgumentException("JSON field is invalid.");
    }

    private static String optionalString(
            final Map<String, Object> object,
            final String name,
            final int maxLength,
            final String defaultValue) {
        final String value = HttpTransportJson.optionalString(object, name, maxLength);
        return value == null || value.isBlank() ? defaultValue : value;
    }

    private static boolean optionalBoolean(
            final Map<String, Object> object,
            final String name,
            final boolean defaultValue) {
        final Object value = object.get(name);
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Boolean flag) {
            return flag.booleanValue();
        }
        throw new IllegalArgumentException("JSON boolean field is invalid.");
    }

    private static List<String> optionalStringArray(
            final Map<String, Object> object,
            final String name,
            final int maxLength) {
        final Object value = object.get(name);
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?> values) {
            final ArrayList<String> strings = new ArrayList<>(values.size());
            for (final Object entry : values) {
                if (entry instanceof String text && !text.isBlank() && text.length() <= maxLength) {
                    strings.add(text);
                } else {
                    throw new IllegalArgumentException("JSON string array entry is invalid.");
                }
            }
            return List.copyOf(strings);
        }
        throw new IllegalArgumentException("JSON array field is invalid.");
    }

    private static List<AuthenticationMethod> authenticationMethods(final Map<String, Object> object) {
        final List<Object> values = HttpTransportJson.requireArray(object, "authenticationMethods");
        final ArrayList<AuthenticationMethod> methods = new ArrayList<>(values.size());
        for (final Object value : values) {
            if (value instanceof String text) {
                methods.add(AuthenticationMethod.valueOf(text));
            } else {
                throw new IllegalArgumentException("Authentication method entry is invalid.");
            }
        }
        if (methods.isEmpty()) {
            throw new IllegalArgumentException("Authentication methods must not be empty.");
        }
        methods.sort(java.util.Comparator.comparing(Enum::name));
        return List.copyOf(methods);
    }

    private static List<IdentityPermission> permissions(final Map<String, Object> object) {
        final List<Object> values = HttpTransportJson.requireArray(object, "permissions");
        final TreeSet<IdentityPermission> permissions = new TreeSet<>();
        for (final Object value : values) {
            if (value instanceof String text) {
                permissions.add(IdentityPermission.valueOf(text));
            } else {
                throw new IllegalArgumentException("Permission entry is invalid.");
            }
        }
        if (permissions.isEmpty()) {
            throw new IllegalArgumentException("Role permissions must not be empty.");
        }
        return List.copyOf(new ArrayList<>(permissions));
    }

    static DocumentServerTokenIssueRequest documentServerTokenRequest(final Map<String, Object> object) {
        rejectDocumentServerTokenClaimFields(object);
        final List<String> domainIds = object.containsKey("domainIds")
                ? optionalStringArray(object, "domainIds", 128)
                : List.of(DocumentServerTokenIssuerService.DEFAULT_DOCUMENT_STORE_DOMAIN);
        final List<Object> permissionValues = HttpTransportJson.requireArray(object, "permissions");
        final TreeSet<IdentityPermission> permissions = new TreeSet<>();
        for (final Object value : permissionValues) {
            if (value instanceof String text) {
                final IdentityPermission permission = IdentityPermission.valueOf(text);
                if (!DocumentServerTokenIssuerService.documentPermission(permission)) {
                    throw new IllegalArgumentException("Document-server token permission is invalid.");
                }
                permissions.add(permission);
            } else {
                throw new IllegalArgumentException("Document-server token permission entry is invalid.");
            }
        }
        if (permissions.isEmpty()) {
            throw new IllegalArgumentException("Document-server token permissions must not be empty.");
        }
        final long requestedTtlSeconds = object.containsKey("ttlSeconds")
                ? HttpTransportJson.optionalLong(object, "ttlSeconds", DocumentServerTokenIssuerService.DEFAULT_TOKEN_TTL.toSeconds())
                : DocumentServerTokenIssuerService.DEFAULT_TOKEN_TTL.toSeconds();
        final String audience = optionalString(
                object,
                "audience",
                256,
                DocumentServerTokenIssuerService.DEFAULT_AUDIENCE);
        final String reason = HttpTransportJson.optionalString(object, "reason", 256);
        return new DocumentServerTokenIssueRequest(
                domainIds,
                Set.copyOf(permissions),
                java.time.Duration.ofSeconds(requestedTtlSeconds),
                audience,
                reason);
    }

    static DocumentServerPermissionPolicyRequest documentServerPermissionPolicyRequest(
            final String pathDomainId,
            final Map<String, Object> object) {
        rejectDocumentServerPermissionPolicyFields(object);
        final String bodyDomainId = HttpTransportJson.optionalString(object, "domainId", 128);
        if (bodyDomainId != null && !bodyDomainId.equals(pathDomainId)) {
            throw new IllegalArgumentException("Document-server policy domain does not match the route.");
        }
        final boolean enabled = optionalBoolean(object, "enabled", true);
        final List<Object> grantValues = HttpTransportJson.requireArray(object, "grants");
        if (grantValues.isEmpty() || grantValues.size() > 256) {
            throw new IllegalArgumentException("Document-server policy grant count is outside the accepted bounds.");
        }
        final ArrayList<DocumentServerPermissionGrantRecord> grants = new ArrayList<>(grantValues.size());
        for (final Object grantValue : grantValues) {
            if (grantValue instanceof Map<?, ?> map) {
                grants.add(documentServerPermissionGrant(map));
            } else {
                throw new IllegalArgumentException("Document-server policy grant shape is invalid.");
            }
        }
        return new DocumentServerPermissionPolicyRequest(enabled, List.copyOf(grants));
    }

    private static void rejectDocumentServerPermissionPolicyFields(final Map<String, Object> object) {
        for (final String name : object.keySet()) {
            switch (name) {
                case "domainId", "enabled", "grants" -> {
                    // Policy-scoping field.
                }
                default -> throw new IllegalArgumentException(
                        "Document-server policy request contains an unsupported field.");
            }
        }
    }

    private static DocumentServerPermissionGrantRecord documentServerPermissionGrant(final Map<?, ?> raw) {
        final LinkedHashMap<String, Object> object = new LinkedHashMap<>();
        for (final Map.Entry<?, ?> entry : raw.entrySet()) {
            if (entry.getKey() instanceof String key) {
                object.put(key, entry.getValue());
            } else {
                throw new IllegalArgumentException("Document-server policy grant field is invalid.");
            }
        }
        rejectDocumentServerPermissionGrantFields(object);
        final DocumentServerPermissionPrincipalKind principalKind = DocumentServerPermissionPrincipalKind.valueOf(
                HttpTransportJson.requireString(object, "principalType", 32));
        final String principalId = HttpTransportJson.requireString(object, "principalId", 128);
        final boolean enabled = optionalBoolean(object, "enabled", true);
        final List<Object> permissionValues = HttpTransportJson.requireArray(object, "permissions");
        if (permissionValues.isEmpty() || permissionValues.size() > 16) {
            throw new IllegalArgumentException("Document-server policy permission count is outside the accepted bounds.");
        }
        final TreeSet<IdentityPermission> permissions = new TreeSet<>();
        for (final Object permissionValue : permissionValues) {
            if (permissionValue instanceof String text) {
                final IdentityPermission permission = IdentityPermission.valueOf(text);
                if (!DocumentServerTokenIssuerService.documentPermission(permission)) {
                    throw new IllegalArgumentException("Document-server policy permission is invalid.");
                }
                permissions.add(permission);
            } else {
                throw new IllegalArgumentException("Document-server policy permission entry is invalid.");
            }
        }
        if (permissions.size() != permissionValues.size()) {
            throw new IllegalArgumentException("Document-server policy permissions contain duplicates.");
        }
        return new DocumentServerPermissionGrantRecord(
                principalKind,
                principalId,
                List.copyOf(new ArrayList<>(permissions)),
                enabled);
    }

    private static void rejectDocumentServerPermissionGrantFields(final Map<String, Object> object) {
        for (final String name : object.keySet()) {
            switch (name) {
                case "principalType", "principalId", "permissions", "enabled" -> {
                    // Grant field.
                }
                default -> throw new IllegalArgumentException(
                        "Document-server policy grant contains an unsupported field.");
            }
        }
    }

    private static void rejectDocumentServerTokenClaimFields(final Map<String, Object> object) {
        for (final String name : object.keySet()) {
            switch (name) {
                case "domainIds", "permissions", "ttlSeconds", "audience", "reason" -> {
                    // Request-scoping field.
                }
                default -> throw new IllegalArgumentException("Document-server token request contains an unsupported field.");
            }
        }
    }

    record DocumentServerPermissionPolicyRequest(
            boolean enabled,
            List<DocumentServerPermissionGrantRecord> grants) {

        DocumentServerPermissionPolicyRequest {
            grants = List.copyOf(Objects.requireNonNull(grants, "grants"));
        }
    }

    private ExternalIdentityBindingAdministrationRequest externalBindingRequest(final Map<String, Object> object) {
        final String certificateFingerprint = optionalNormalizedSha256(object, "certificateFingerprintSha256");
        final String now = clock.instant().toString();
        return new ExternalIdentityBindingAdministrationRequest(
                HttpTransportJson.requireString(object, "providerId", 64),
                optionalString(object, "evidenceKindId", 128, "MTLS_CLIENT_CERTIFICATE"),
                optionalString(object, "evidenceSchemaId", 128, "egothor-trusted-proxy-mtls-v1"),
                HttpTransportJson.optionalString(object, "issuer", 256),
                optionalString(object, "audience", 256, "egothor-server"),
                optionalString(object, "stableExternalSubjectId", 512, certificateFingerprint),
                optionalString(object, "verificationComponentId", 128, "trusted-reverse-proxy"),
                optionalString(object, "proofFingerprint", 128, certificateFingerprint),
                optionalString(object, "observedAt", 64, now),
                HttpTransportJson.optionalString(object, "expiresAt", 64),
                optionalString(object, "challengeOrNonceStatus", 64, "CERTIFICATE_VERIFIED"),
                optionalNormalizedSha256(object, "trustAnchorFingerprintSummary"),
                optionalString(object, "certificateFingerprintSummary", 128, certificateFingerprint),
                optionalNormalizedSha256(object, "claimsDigest"));
    }

    private static ExternalEnrollmentPolicyAdministrationRequest externalEnrollmentPolicyRequest(
            final Map<String, Object> object) {
        return new ExternalEnrollmentPolicyAdministrationRequest(
                HttpTransportJson.requireString(object, "policyId", 64),
                optionalBoolean(object, "enabled", true),
                ExternalEnrollmentPolicyMode.valueOf(HttpTransportJson.requireString(object, "mode", 32)),
                HttpTransportJson.requireString(object, "providerId", 64),
                HttpTransportJson.requireString(object, "providerKindId", 128),
                optionalString(object, "evidenceKindId", 128, "MTLS_CLIENT_CERTIFICATE"),
                optionalString(object, "evidenceSchemaId", 128, "egothor-trusted-proxy-mtls-v1"),
                HttpTransportJson.optionalString(object, "issuer", 256),
                optionalString(object, "audience", 256, "egothor-server"),
                optionalString(object, "verificationComponentId", 128, "trusted-reverse-proxy"),
                optionalNormalizedSha256(object, "trustAnchorFingerprintSummary"),
                optionalNormalizedSha256(object, "certificateFingerprintSummary"),
                ExternalEnrollmentMatchMode.valueOf(optionalString(object, "matchMode", 32, "ANY")),
                optionalNormalizedSha256(object, "externalSubjectHash"),
                optionalStringArray(object, "claimNames", 128),
                optionalString(object, "defaultSecurityDomainId", 64, "default"),
                optionalString(object, "defaultClearanceLabel", 128, "PUBLIC"),
                safeInt(HttpTransportJson.optionalLong(object, "defaultClearanceRank", 0L)),
                optionalString(object, "defaultIntegrityLabel", 128, "LOW"),
                safeInt(HttpTransportJson.optionalLong(object, "defaultIntegrityRank", 0L)),
                optionalStringArray(object, "defaultCompartments", 128),
                optionalStringArray(object, "defaultGroupIds", 64),
                optionalStringArray(object, "defaultRoleIds", 64),
                HttpTransportJson.optionalString(object, "targetSubjectId", 64),
                optionalBoolean(object, "fallbackToPending", false),
                safeInt(HttpTransportJson.optionalLong(
                        object,
                        "pendingTtlMinutes",
                        ExternalEnrollmentPolicyRecord.DEFAULT_PENDING_TTL_MINUTES)));
    }

    private static IndexOwnerTransferRequest indexOwnerTransferRequest(final Map<String, Object> object) {
        return new IndexOwnerTransferRequest(
                HttpTransportJson.requireString(object, "indexId", 96),
                HttpTransportJson.requireString(object, "ownerSubjectId", 64));
    }

    private static IndexAclMutationRequest indexAclMutationRequest(final Map<String, Object> object) {
        return new IndexAclMutationRequest(
                HttpTransportJson.requireString(object, "indexId", 96),
                AclPrincipalKind.valueOf(HttpTransportJson.requireString(object, "principalKind", 16)),
                HttpTransportJson.requireString(object, "principalId", 64),
                IndexAclPermission.valueOf(HttpTransportJson.requireString(object, "permission", 64)));
    }

    private static IndexConfidentialityRequest indexConfidentialityRequest(final Map<String, Object> object) {
        final Map<String, Object> policy = optionalObject(object, "policy");
        return new IndexConfidentialityRequest(
                HttpTransportJson.requireString(object, "indexId", 96),
                new CatalogConfidentialityDescriptor(
                        HttpTransportJson.requireString(object, "classificationLevel", 128),
                        safeInt(HttpTransportJson.optionalLong(object, "classificationRank", -1L)),
                        optionalStringArray(object, "compartments", 128)),
                new ConfidentialityPolicy(
                        optionalBoolean(policy, "enabled", false),
                        ConfidentialityReadRule.valueOf(optionalString(policy, "readRule", 64, "NO_READ_UP")),
                        ConfidentialityWriteRule.valueOf(optionalString(policy, "writeRule", 64, "NO_WRITE_DOWN")),
                        CompartmentRule.valueOf(optionalString(policy, "compartmentRule", 64, "REQUIRE_ALL")),
                        optionalString(policy, "classificationLabel", 128,
                                HttpTransportJson.requireString(object, "classificationLevel", 128)),
                        safeInt(HttpTransportJson.optionalLong(
                                policy,
                                "classificationRank",
                                HttpTransportJson.optionalLong(object, "classificationRank", -1L))),
                        optionalStringArray(policy, "compartments", 128)));
    }

    private static IndexIntegrityRequest indexIntegrityRequest(final Map<String, Object> object) {
        final Map<String, Object> policy = optionalObject(object, "policy");
        return new IndexIntegrityRequest(
                HttpTransportJson.requireString(object, "indexId", 96),
                new CatalogIntegrityDescriptor(
                        HttpTransportJson.requireString(object, "integrityLevel", 128),
                        safeInt(HttpTransportJson.optionalLong(object, "integrityRank", -1L)),
                        optionalBoolean(object, "trustedIngestRequired", false),
                        optionalStringArray(object, "allowedIngestProfiles", 128)),
                new IntegrityPolicy(
                        optionalBoolean(policy, "enabled", false),
                        IntegrityReadRule.valueOf(optionalString(policy, "readRule", 64, "READ_UNRESTRICTED")),
                        IntegrityWriteRule.valueOf(optionalString(policy, "writeRule", 64, "NO_WRITE_UP")),
                        optionalString(policy, "integrityLabel", 128,
                                HttpTransportJson.requireString(object, "integrityLevel", 128)),
                        safeInt(HttpTransportJson.optionalLong(
                                policy,
                                "integrityRank",
                                HttpTransportJson.optionalLong(object, "integrityRank", -1L))),
                        optionalBoolean(policy, "trustedIngestRequired", false),
                        optionalStringArray(policy, "allowedIngestProfiles", 128)));
    }

    private static IndexLevelRegistryRequest indexLevelRegistryRequest(final Map<String, Object> object) {
        return new IndexLevelRegistryRequest(
                HttpTransportJson.requireString(object, "indexId", 96),
                authorizationLevelRegistry(object, "confidentialityLevels"),
                authorizationLevelRegistry(object, "integrityLevels"));
    }

    private static IndexConflictRequest indexConflictRequest(final Map<String, Object> object) {
        final Map<String, Object> policy = optionalObject(object, "policy");
        return new IndexConflictRequest(
                HttpTransportJson.requireString(object, "indexId", 96),
                new CatalogConflictDescriptor(
                        HttpTransportJson.requireString(object, "conflictClass", 128),
                        HttpTransportJson.requireString(object, "conflictGroup", 128)),
                new ConflictPolicy(
                        optionalBoolean(policy, "enabled", false),
                        optionalString(policy, "conflictClass", 128,
                                HttpTransportJson.requireString(object, "conflictClass", 128)),
                        optionalString(policy, "conflictGroup", 128,
                                HttpTransportJson.requireString(object, "conflictGroup", 128))));
    }

    private static IndexAcceptedAuthenticationRequest indexAcceptedAuthenticationRequest(
            final Map<String, Object> object) {
        return new IndexAcceptedAuthenticationRequest(
                HttpTransportJson.requireString(object, "indexId", 96),
                new AcceptedAuthenticationPolicy(
                        optionalStringArray(object, "allowedProviderIds", 128),
                        optionalStringArray(object, "allowedProviderKindIds", 128),
                        optionalAuthenticationMethods(object, "allowedAuthenticationMethods"),
                        optionalStringArray(object, "allowedEvidenceSchemaIds", 128),
                        safeInt(HttpTransportJson.optionalLong(object, "minimumAssuranceRank", 0L)),
                        optionalBoolean(object, "requireMfa", false),
                        optionalBoolean(object, "allowDevelopmentProviders", false),
                        optionalBoolean(object, "requireProductionEligibleProvider", false),
                        optionalBoolean(object, "rejectPublicProviders", false),
                        optionalBoolean(object, "serviceOnly", false)));
    }

    private static AuthorizationLevelRegistry authorizationLevelRegistry(
            final Map<String, Object> object,
            final String name) {
        final List<Object> values = HttpTransportJson.requireArray(object, name);
        final ArrayList<AuthorizationLevelRecord> levels = new ArrayList<>(values.size());
        for (final Object value : values) {
            final Map<String, Object> level = HttpTransportJson.requireObject(value);
            levels.add(new AuthorizationLevelRecord(
                    HttpTransportJson.requireString(level, "levelId", 128),
                    safeInt(HttpTransportJson.optionalLong(level, "rank", -1L)),
                    optionalBoolean(level, "enabled", true)));
        }
        return new AuthorizationLevelRegistry(levels);
    }

    private static List<AuthenticationMethod> optionalAuthenticationMethods(
            final Map<String, Object> object,
            final String name) {
        final Object value = object.get(name);
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?> values) {
            final ArrayList<AuthenticationMethod> methods = new ArrayList<>(values.size());
            for (final Object entry : values) {
                if (entry instanceof String text) {
                    methods.add(AuthenticationMethod.valueOf(text));
                } else {
                    throw new IllegalArgumentException("Authentication method entry is invalid.");
                }
            }
            methods.sort(java.util.Comparator.comparing(Enum::name));
            return List.copyOf(methods);
        }
        throw new IllegalArgumentException("JSON array field is invalid.");
    }

    private static Map<String, Object> optionalObject(final Map<String, Object> object, final String name) {
        final Object value = object.get(name);
        if (value == null) {
            return Map.of();
        }
        return HttpTransportJson.requireObject(value);
    }

    private static String optionalNormalizedSha256(final Map<String, Object> object, final String name) {
        final String value = HttpTransportJson.optionalString(object, name, 128);
        if (value == null || value.isBlank()) {
            return null;
        }
        return normalizeSha256(value, name);
    }

    private static String normalizeSha256(final String value, final String name) {
        final String text;
        if (value.startsWith("sha256:")) {
            text = value.substring("sha256:".length());
        } else {
            text = value;
        }
        if (text.length() != 64) {
            throw new IllegalArgumentException(name + " must be a SHA-256 fingerprint.");
        }
        final String lower = text.toLowerCase(java.util.Locale.ROOT);
        for (int index = 0; index < lower.length(); index++) {
            final char character = lower.charAt(index);
            final boolean digit = character >= '0' && character <= '9';
            final boolean hex = character >= 'a' && character <= 'f';
            if (!digit && !hex) {
                throw new IllegalArgumentException(name + " must be a SHA-256 fingerprint.");
            }
        }
        return "sha256:" + lower;
    }

    private static void ignoreFailure(final Exception exception) {
        Objects.requireNonNull(exception, "exception");
    }

    private static HttpTransportResponse externalBindingInventory(
            final SecurityAdministrationExternalBindingResult result,
            final HttpRequestIdentity identity) {
        if (!"SUCCESS".equals(result.result().status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.result().status().name()) ? 404 : 422,
                    result.result().reason().name(),
                    "External binding inventory is unavailable.",
                    identity,
                    false);
        }
        final StringBuilder builder = new StringBuilder(128 + result.bindings().size() * 192);
        builder.append("{\"status\":\"SUCCESS\",\"bindings\":");
        appendExternalBindings(builder, result.bindings());
        builder.append('}');
        return HttpTransportResponse.json(200, builder.toString());
    }

    private static HttpTransportResponse externalBindingMutation(
            final SecurityAdministrationExternalBindingResult result,
            final HttpRequestIdentity identity,
            final int successStatus) {
        if (!"SUCCESS".equals(result.result().status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.result().status().name()) ? 404 : 422,
                    result.result().reason().name(),
                    "External binding operation did not complete.",
                    identity,
                    false);
        }
        final StringBuilder builder = new StringBuilder(256);
        builder.append("{\"status\":\"SUCCESS\",\"affectedCount\":")
                .append(result.result().affectedCount());
        if (result.binding() != null) {
            builder.append(",\"binding\":");
            appendExternalBinding(builder, result.binding());
        }
        builder.append('}');
        return HttpTransportResponse.json(successStatus, builder.toString());
    }

    private static <T> List<T> limitList(final List<T> values, final int limit) {
        if (values.size() <= limit) {
            return values;
        }
        return List.copyOf(values.subList(0, limit));
    }

    private static HttpTransportResponse externalEnrollmentResponse(
            final ExternalEnrollmentAdministrationResult result,
            final HttpRequestIdentity identity,
            final int successStatus,
            final String unavailableMessage) {
        if (!"SUCCESS".equals(result.status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.status().name()) ? 404 : 422,
                    result.reason().name(),
                    unavailableMessage,
                    identity,
                    false);
        }
        final StringBuilder builder = new StringBuilder(256);
        builder.append("{\"status\":").append(HttpTransportJson.quote(result.status().name()))
                .append(",\"reason\":").append(HttpTransportJson.quote(result.reason().name()))
                .append(",\"affectedCount\":").append(result.affectedCount())
                .append(",\"policies\":");
        appendExternalEnrollmentPolicies(builder, result.policies());
        builder.append(",\"enrollments\":");
        appendPendingExternalEnrollments(builder, result.enrollments());
        if (result.simulation() != null) {
            builder.append(",\"simulation\":");
            appendExternalEnrollmentSimulation(builder, result.simulation());
        }
        builder.append('}');
        return HttpTransportResponse.json(successStatus, builder.toString());
    }

    private static String auditEventsResponse(final SecurityAdministrationAuditReadResult result) {
        final StringBuilder builder = new StringBuilder(160 + result.summaries().size() * 192);
        builder.append("{\"status\":\"SUCCESS\",\"chainValid\":")
                .append(result.chainValid())
                .append(",\"chainDiagnostic\":").append(HttpTransportJson.quote(result.chainDiagnostic()))
                .append(",\"eventCount\":").append(result.summaries().size())
                .append(",\"totalEventCount\":").append(result.totalEventCount())
                .append(",\"limit\":").append(result.pageLimit())
                .append(",\"offset\":").append(result.pageOffset())
                .append(",\"hasNewer\":").append(result.pageOffset() > 0)
                .append(",\"hasOlder\":")
                .append(result.pageOffset() + result.summaries().size() < result.totalEventCount())
                .append(",\"events\":[");
        for (int index = 0; index < result.summaries().size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendAuditEvent(builder, result.summaries().get(index));
        }
        builder.append("]}");
        return builder.toString();
    }

    private static HttpTransportResponse indexSecurityInventory(
            final SecurityAdministrationIndexSecurityInventoryResult result,
            final HttpRequestIdentity identity) {
        if (!"SUCCESS".equals(result.result().status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.result().status().name()) ? 404 : 422,
                    result.result().reason().name(),
                    "Index security inventory is unavailable.",
                    identity,
                    false);
        }
        final StringBuilder builder = new StringBuilder(160 + result.indexes().size() * 320);
        builder.append("{\"status\":\"SUCCESS\",\"indexes\":[");
        for (int index = 0; index < result.indexes().size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendIndexSecurity(builder, result.indexes().get(index));
        }
        builder.append("]}");
        return HttpTransportResponse.json(200, builder.toString());
    }

    private static void appendIndexSecurity(
            final StringBuilder builder,
            final SecurityAdministrationIndexSecuritySummary summary) {
        builder.append("{\"indexId\":").append(HttpTransportJson.quote(summary.indexId()))
                .append(",\"ownerSubjectId\":").append(HttpTransportJson.quote(summary.ownerSubjectId()))
                .append(",\"state\":").append(HttpTransportJson.quote(summary.state()))
                .append(",\"aclEntries\":");
        appendAclSummaries(builder, summary.aclEntries());
        builder.append(",\"confidentiality\":");
        appendConfidentiality(builder, summary.confidentiality());
        builder.append(",\"integrity\":");
        appendIntegrity(builder, summary.integrity());
        builder.append(",\"conflict\":");
        appendConflict(builder, summary.conflict());
        builder.append(",\"acceptedAuthentication\":");
        appendAcceptedAuthentication(builder, summary.acceptedAuthentication());
        builder.append(",\"confidentialityLevels\":");
        appendLevelSummaries(builder, summary.confidentialityLevels());
        builder.append(",\"integrityLevels\":");
        appendLevelSummaries(builder, summary.integrityLevels());
        builder.append('}');
    }

    private static void appendAclSummaries(
            final StringBuilder builder,
            final List<SecurityAdministrationIndexSecuritySummary.AclSummary> entries) {
        builder.append('[');
        for (int index = 0; index < entries.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final SecurityAdministrationIndexSecuritySummary.AclSummary entry = entries.get(index);
            builder.append("{\"principalKind\":").append(HttpTransportJson.quote(entry.principalKind()))
                    .append(",\"principalId\":").append(HttpTransportJson.quote(entry.principalId()))
                    .append(",\"permissions\":").append(HttpTransportJson.stringArray(entry.permissions()))
                    .append(",\"enabled\":").append(entry.enabled())
                    .append('}');
        }
        builder.append(']');
    }

    private static void appendConfidentiality(
            final StringBuilder builder,
            final SecurityAdministrationIndexSecuritySummary.ConfidentialitySummary summary) {
        builder.append("{\"classificationLevel\":").append(HttpTransportJson.quote(summary.classificationLevel()))
                .append(",\"classificationRank\":").append(summary.classificationRank())
                .append(",\"compartments\":").append(HttpTransportJson.stringArray(summary.compartments()))
                .append(",\"policyEnabled\":").append(summary.policyEnabled())
                .append(",\"readRule\":").append(HttpTransportJson.quote(summary.readRule()))
                .append(",\"writeRule\":").append(HttpTransportJson.quote(summary.writeRule()))
                .append(",\"compartmentRule\":").append(HttpTransportJson.quote(summary.compartmentRule()))
                .append('}');
    }

    private static void appendIntegrity(
            final StringBuilder builder,
            final SecurityAdministrationIndexSecuritySummary.IntegritySummary summary) {
        builder.append("{\"integrityLevel\":").append(HttpTransportJson.quote(summary.integrityLevel()))
                .append(",\"integrityRank\":").append(summary.integrityRank())
                .append(",\"trustedIngestRequired\":").append(summary.trustedIngestRequired())
                .append(",\"allowedIngestProfiles\":")
                .append(HttpTransportJson.stringArray(summary.allowedIngestProfiles()))
                .append(",\"policyEnabled\":").append(summary.policyEnabled())
                .append(",\"readRule\":").append(HttpTransportJson.quote(summary.readRule()))
                .append(",\"writeRule\":").append(HttpTransportJson.quote(summary.writeRule()))
                .append('}');
    }

    private static void appendConflict(
            final StringBuilder builder,
            final SecurityAdministrationIndexSecuritySummary.ConflictSummary summary) {
        builder.append("{\"conflictClass\":").append(HttpTransportJson.quote(summary.conflictClass()))
                .append(",\"conflictGroup\":").append(HttpTransportJson.quote(summary.conflictGroup()))
                .append(",\"policyEnabled\":").append(summary.policyEnabled())
                .append('}');
    }

    private static void appendAcceptedAuthentication(
            final StringBuilder builder,
            final SecurityAdministrationIndexSecuritySummary.AcceptedAuthenticationSummary summary) {
        builder.append("{\"allowedProviderIds\":").append(HttpTransportJson.stringArray(summary.allowedProviderIds()))
                .append(",\"allowedProviderKindIds\":")
                .append(HttpTransportJson.stringArray(summary.allowedProviderKindIds()))
                .append(",\"allowedAuthenticationMethods\":")
                .append(HttpTransportJson.stringArray(summary.allowedAuthenticationMethods()))
                .append(",\"allowedEvidenceSchemaIds\":")
                .append(HttpTransportJson.stringArray(summary.allowedEvidenceSchemaIds()))
                .append(",\"minimumAssuranceRank\":").append(summary.minimumAssuranceRank())
                .append(",\"requireMfa\":").append(summary.requireMfa())
                .append(",\"allowDevelopmentProviders\":").append(summary.allowDevelopmentProviders())
                .append(",\"requireProductionEligibleProvider\":")
                .append(summary.requireProductionEligibleProvider())
                .append(",\"rejectPublicProviders\":").append(summary.rejectPublicProviders())
                .append(",\"serviceOnly\":").append(summary.serviceOnly())
                .append('}');
    }

    private static void appendLevelSummaries(
            final StringBuilder builder,
            final List<SecurityAdministrationIndexSecuritySummary.LevelSummary> levels) {
        builder.append('[');
        for (int index = 0; index < levels.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final SecurityAdministrationIndexSecuritySummary.LevelSummary level = levels.get(index);
            builder.append("{\"levelId\":").append(HttpTransportJson.quote(level.levelId()))
                    .append(",\"rank\":").append(level.rank())
                    .append(",\"enabled\":").append(level.enabled())
                    .append('}');
        }
        builder.append(']');
    }

    private static void appendAuditEvent(
            final StringBuilder builder,
            final BoundedAuditEventSummary event) {
        builder.append("{\"eventTime\":").append(HttpTransportJson.quote(event.eventTime().toString()))
                .append(",\"eventType\":").append(HttpTransportJson.quote(event.eventType()))
                .append(",\"requestId\":").append(HttpTransportJson.quote(event.requestId()))
                .append(",\"correlationId\":").append(HttpTransportJson.quote(event.correlationId()))
                .append(",\"actor\":").append(HttpTransportJson.quote(event.actor()))
                .append(",\"outcome\":").append(HttpTransportJson.quote(event.outcome()))
                .append(",\"reasonCode\":").append(HttpTransportJson.quote(event.reasonCode()))
                .append(",\"redactionProfile\":").append(HttpTransportJson.quote(event.redactionProfile()))
                .append('}');
    }

    private static void appendExternalBindings(
            final StringBuilder builder,
            final List<ExternalIdentityBindingAdministrationSummary> bindings) {
        builder.append('[');
        for (int index = 0; index < bindings.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendExternalBinding(builder, bindings.get(index));
        }
        builder.append(']');
    }

    private static void appendExternalBinding(
            final StringBuilder builder,
            final ExternalIdentityBindingAdministrationSummary binding) {
        builder.append("{\"mappingId\":").append(HttpTransportJson.quote(binding.mappingId()))
                .append(",\"providerId\":").append(HttpTransportJson.quote(binding.providerId()))
                .append(",\"subjectId\":").append(HttpTransportJson.quote(binding.subjectId()))
                .append(",\"enabled\":").append(binding.enabled())
                .append(",\"bindingMode\":").append(HttpTransportJson.quote(binding.bindingMode()))
                .append(",\"evidenceKindId\":").append(HttpTransportJson.quote(binding.evidenceKindId()))
                .append(",\"evidenceSchemaId\":").append(HttpTransportJson.quote(binding.evidenceSchemaId()))
                .append(",\"evidenceFingerprint\":").append(HttpTransportJson.quote(binding.evidenceFingerprint()))
                .append(",\"certificateFingerprintSummary\":")
                .append(quoteNullable(binding.certificateFingerprintSummary()))
                .append(",\"trustAnchorFingerprintSummary\":")
                .append(quoteNullable(binding.trustAnchorFingerprintSummary()))
                .append(",\"verifiedAt\":").append(HttpTransportJson.quote(binding.verifiedAt()))
                .append(",\"verifiedBy\":").append(HttpTransportJson.quote(binding.verifiedBy()))
                .append(",\"expiresAt\":").append(quoteNullable(binding.expiresAt()))
                .append('}');
    }

    private static void appendExternalEnrollmentPolicies(
            final StringBuilder builder,
            final List<ExternalEnrollmentPolicyAdministrationSummary> policies) {
        builder.append('[');
        for (int index = 0; index < policies.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendExternalEnrollmentPolicy(builder, policies.get(index));
        }
        builder.append(']');
    }

    private static void appendExternalEnrollmentPolicy(
            final StringBuilder builder,
            final ExternalEnrollmentPolicyAdministrationSummary policy) {
        builder.append("{\"policyId\":").append(HttpTransportJson.quote(policy.policyId()))
                .append(",\"enabled\":").append(policy.enabled())
                .append(",\"mode\":").append(HttpTransportJson.quote(policy.mode().name()))
                .append(",\"providerId\":").append(HttpTransportJson.quote(policy.providerId()))
                .append(",\"providerKindId\":").append(HttpTransportJson.quote(policy.providerKindId()))
                .append(",\"evidenceKindId\":").append(HttpTransportJson.quote(policy.evidenceKindId()))
                .append(",\"evidenceSchemaId\":").append(HttpTransportJson.quote(policy.evidenceSchemaId()))
                .append(",\"matchMode\":").append(HttpTransportJson.quote(policy.matchMode().name()))
                .append(",\"externalSubjectHash\":").append(quoteNullable(policy.externalSubjectHash()))
                .append(",\"claimNames\":").append(HttpTransportJson.stringArray(policy.claimNames()))
                .append(",\"defaultClearanceLabel\":")
                .append(HttpTransportJson.quote(policy.defaultClearanceLabel()))
                .append(",\"defaultClearanceRank\":").append(policy.defaultClearanceRank())
                .append(",\"defaultIntegrityLabel\":")
                .append(HttpTransportJson.quote(policy.defaultIntegrityLabel()))
                .append(",\"defaultIntegrityRank\":").append(policy.defaultIntegrityRank())
                .append(",\"defaultCompartments\":")
                .append(HttpTransportJson.stringArray(policy.defaultCompartments()))
                .append(",\"defaultGroupIds\":").append(HttpTransportJson.stringArray(policy.defaultGroupIds()))
                .append(",\"defaultRoleIds\":").append(HttpTransportJson.stringArray(policy.defaultRoleIds()))
                .append(",\"targetSubjectId\":").append(quoteNullable(policy.targetSubjectId()))
                .append(",\"fallbackToPending\":").append(policy.fallbackToPending())
                .append(",\"pendingTtlMinutes\":").append(policy.pendingTtlMinutes())
                .append(",\"createdAt\":").append(HttpTransportJson.quote(policy.createdAt()))
                .append(",\"updatedAt\":").append(HttpTransportJson.quote(policy.updatedAt()))
                .append(",\"createdBy\":").append(HttpTransportJson.quote(policy.createdBy()))
                .append(",\"updatedBy\":").append(HttpTransportJson.quote(policy.updatedBy()))
                .append(",\"policyFingerprint\":").append(HttpTransportJson.quote(policy.policyFingerprint()))
                .append('}');
    }

    private static void appendPendingExternalEnrollments(
            final StringBuilder builder,
            final List<PendingExternalEnrollmentAdministrationSummary> enrollments) {
        builder.append('[');
        for (int index = 0; index < enrollments.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendPendingExternalEnrollment(builder, enrollments.get(index));
        }
        builder.append(']');
    }

    private static void appendPendingExternalEnrollment(
            final StringBuilder builder,
            final PendingExternalEnrollmentAdministrationSummary enrollment) {
        builder.append("{\"enrollmentId\":").append(HttpTransportJson.quote(enrollment.enrollmentId()))
                .append(",\"policyId\":").append(HttpTransportJson.quote(enrollment.policyId()))
                .append(",\"state\":").append(HttpTransportJson.quote(enrollment.state().name()))
                .append(",\"providerId\":").append(HttpTransportJson.quote(enrollment.providerId()))
                .append(",\"evidenceKindId\":").append(HttpTransportJson.quote(enrollment.evidenceKindId()))
                .append(",\"evidenceSchemaId\":").append(HttpTransportJson.quote(enrollment.evidenceSchemaId()))
                .append(",\"externalSubjectHash\":")
                .append(HttpTransportJson.quote(enrollment.externalSubjectHash()))
                .append(",\"evidenceFingerprint\":")
                .append(HttpTransportJson.quote(enrollment.evidenceFingerprint()))
                .append(",\"claimsDigest\":").append(quoteNullable(enrollment.claimsDigest()))
                .append(",\"claimNames\":").append(HttpTransportJson.stringArray(enrollment.claimNames()))
                .append(",\"createdAt\":").append(HttpTransportJson.quote(enrollment.createdAt()))
                .append(",\"lastSeenAt\":").append(HttpTransportJson.quote(enrollment.lastSeenAt()))
                .append(",\"expiresAt\":").append(HttpTransportJson.quote(enrollment.expiresAt()))
                .append(",\"attemptCount\":").append(enrollment.attemptCount())
                .append(",\"decidedAt\":").append(quoteNullable(enrollment.decidedAt()))
                .append(",\"decidedBy\":").append(quoteNullable(enrollment.decidedBy()))
                .append(",\"decisionReason\":").append(quoteNullable(enrollment.decisionReason()))
                .append('}');
    }

    private static void appendExternalEnrollmentSimulation(
            final StringBuilder builder,
            final ExternalEnrollmentSimulationSummary simulation) {
        builder.append("{\"decision\":").append(HttpTransportJson.quote(simulation.decision().name()))
                .append(",\"reason\":").append(HttpTransportJson.quote(simulation.reason().name()))
                .append(",\"policyId\":").append(quoteNullable(simulation.policyId()))
                .append(",\"targetSubjectId\":").append(quoteNullable(simulation.targetSubjectId()))
                .append(",\"defaultClearanceLabel\":")
                .append(quoteNullable(simulation.defaultClearanceLabel()))
                .append(",\"defaultClearanceRank\":").append(simulation.defaultClearanceRank())
                .append(",\"defaultIntegrityLabel\":")
                .append(quoteNullable(simulation.defaultIntegrityLabel()))
                .append(",\"defaultIntegrityRank\":").append(simulation.defaultIntegrityRank())
                .append(",\"defaultCompartments\":")
                .append(HttpTransportJson.stringArray(simulation.defaultCompartments()))
                .append(",\"defaultGroupIds\":")
                .append(HttpTransportJson.stringArray(simulation.defaultGroupIds()))
                .append(",\"defaultRoleIds\":")
                .append(HttpTransportJson.stringArray(simulation.defaultRoleIds()))
                .append('}');
    }

    private static String quoteNullable(final String value) {
        return value == null ? "null" : HttpTransportJson.quote(value);
    }

    private static HttpTransportResponse keyInventoryResponse(
            final SecurityAdministrationKeyInventoryResult result,
            final HttpRequestIdentity identity,
            final String unavailableMessage) {
        if (!"SUCCESS".equals(result.result().status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.result().status().name()) ? 404 : 422,
                    result.result().reason().name(),
                    unavailableMessage,
                    identity,
                    false);
        }
        return HttpTransportResponse.json(200, keyInventory(result));
    }

    private static HttpTransportResponse apiKeyInventoryResponse(
            final SecurityAdministrationApiKeyInventoryResult result,
            final HttpRequestIdentity identity) {
        if (!"SUCCESS".equals(result.result().status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.result().status().name()) ? 404 : 422,
                    result.result().reason().name(),
                    "API-key lifecycle inventory is unavailable.",
                    identity,
                    false);
        }
        return HttpTransportResponse.json(200, apiKeyInventory(result));
    }

    private static HttpTransportResponse apiKeyIssueResponse(
            final SecurityAdministrationApiKeyIssueResult result,
            final HttpRequestIdentity identity) {
        if (!"SUCCESS".equals(result.result().status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.result().status().name()) ? 404 : 422,
                    result.result().reason().name(),
                    "API-key lifecycle operation did not complete.",
                    identity,
                    false);
        }
        byte[] secretBytes = result.oneTimeSecret().copyBytes();
        try {
            final String secret = new String(secretBytes, java.nio.charset.StandardCharsets.UTF_8);
            return HttpTransportResponse.json(201, apiKeyIssue(result.summary(), secret));
        } finally {
            Arrays.fill(secretBytes, (byte) 0);
        }
    }

    private static HttpTransportResponse documentServerTokenIssueResponse(
            final DocumentServerTokenIssueResult result,
            final HttpRequestIdentity identity) {
        if (result.status() != DocumentServerTokenIssueStatus.SUCCESS) {
            return HttpTransportRouter.error(
                    documentServerTokenFailureStatus(result.status()),
                    result.reason().name(),
                    "Document-server token issuance did not complete.",
                    identity,
                    false);
        }
        return HttpTransportResponse.json(201, documentServerTokenIssue(result));
    }

    private static HttpTransportResponse documentServerPermissionPolicyResponse(
            final SecurityAdministrationDocumentServerPermissionPolicyResult result,
            final HttpRequestIdentity identity,
            final int successStatus) {
        if (!"SUCCESS".equals(result.result().status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.result().status().name()) ? 404 : 422,
                    result.result().reason().name(),
                    "Document-server permission policy operation did not complete.",
                    identity,
                    false);
        }
        return HttpTransportResponse.json(successStatus, documentServerPermissionPolicy(result.policy(), identity));
    }

    private static String documentServerPermissionPolicy(
            final DocumentServerDomainPermissionPolicyRecord policy,
            final HttpRequestIdentity identity) {
        final StringBuilder builder = new StringBuilder(256 + policy.grants().size() * 128);
        builder.append("{\"status\":\"SUCCESS\",\"domainId\":")
                .append(HttpTransportJson.quote(policy.domainId()))
                .append(",\"enabled\":").append(policy.enabled())
                .append(",\"generation\":").append(policy.generation())
                .append(",\"policyFingerprint\":").append(HttpTransportJson.quote(policy.policyFingerprint()))
                .append(",\"grantCount\":").append(policy.grants().size())
                .append(",\"grants\":[");
        for (int index = 0; index < policy.grants().size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final DocumentServerPermissionGrantRecord grant = policy.grants().get(index);
            builder.append("{\"principalType\":")
                    .append(HttpTransportJson.quote(grant.principalKind().name()))
                    .append(",\"principalId\":").append(HttpTransportJson.quote(grant.principalId()))
                    .append(",\"enabled\":").append(grant.enabled())
                    .append(",\"permissions\":").append(documentServerPermissionNames(grant.permissions()))
                    .append('}');
        }
        builder.append("],\"requestId\":").append(HttpTransportJson.quote(identity.requestId()))
                .append(",\"correlationId\":").append(HttpTransportJson.quote(identity.correlationId()))
                .append('}');
        return builder.toString();
    }

    private static String documentServerPermissionNames(final List<IdentityPermission> permissions) {
        final ArrayList<String> names = new ArrayList<>(permissions.size());
        for (final IdentityPermission permission : permissions) {
            names.add(permission.name());
        }
        return HttpTransportJson.stringArray(names);
    }

    private static int documentServerTokenFailureStatus(final DocumentServerTokenIssueStatus status) {
        return switch (status) {
            case DENIED -> 404;
            case REJECTED -> 422;
            case UNAVAILABLE -> 503;
            case FAILED -> 503;
            case SUCCESS -> 201;
        };
    }

    private static String documentServerTokenIssue(final DocumentServerTokenIssueResult result) {
        final StringBuilder builder = new StringBuilder(512);
        builder.append("{\"status\":\"SUCCESS\",\"tokenType\":")
                .append(HttpTransportJson.quote(result.tokenType()))
                .append(",\"accessToken\":").append(HttpTransportJson.quote(result.tokenValue()))
                .append(",\"kid\":").append(HttpTransportJson.quote(result.keyId()))
                .append(",\"algorithm\":").append(HttpTransportJson.quote(result.algorithm()))
                .append(",\"issuer\":").append(HttpTransportJson.quote(result.issuer()))
                .append(",\"audience\":").append(HttpTransportJson.quote(result.audience()))
                .append(",\"subjectId\":").append(HttpTransportJson.quote(result.subjectId()))
                .append(",\"issuedAt\":").append(HttpTransportJson.quote(result.issuedAt().toString()))
                .append(",\"notBefore\":").append(HttpTransportJson.quote(result.notBefore().toString()))
                .append(",\"expiresAt\":").append(HttpTransportJson.quote(result.expiresAt().toString()))
                .append(",\"jti\":").append(HttpTransportJson.quote(result.tokenId()))
                .append(",\"tokenFingerprint\":").append(HttpTransportJson.quote(result.tokenFingerprint()))
                .append(",\"policyFingerprint\":").append(HttpTransportJson.quote(result.policyFingerprint()))
                .append(",\"authorityGeneration\":").append(result.authorityGeneration())
                .append(",\"domains\":").append(HttpTransportJson.stringArray(result.domainIds()))
                .append(",\"permissions\":").append(HttpTransportJson.stringArray(result.permissionNames()))
                .append(",\"requestId\":").append(HttpTransportJson.quote(result.requestId()))
                .append(",\"correlationId\":").append(HttpTransportJson.quote(result.correlationId()))
                .append('}');
        return builder.toString();
    }

    private static String apiKeyInventory(final SecurityAdministrationApiKeyInventoryResult result) {
        final StringBuilder builder = new StringBuilder(96 + result.apiKeys().size() * 128);
        builder.append("{\"status\":").append(HttpTransportJson.quote(result.result().status().name()))
                .append(",\"apiKeyCount\":").append(result.apiKeys().size())
                .append(",\"apiKeys\":");
        appendApiKeys(builder, result.apiKeys());
        builder.append('}');
        return builder.toString();
    }

    private static String apiKeyIssue(
            final SecurityAdministrationApiKeySummary summary,
            final String oneTimeSecret) {
        final StringBuilder builder = new StringBuilder(256);
        builder.append("{\"status\":\"SUCCESS\",\"apiKey\":");
        appendApiKey(builder, summary);
        builder.append(",\"oneTimeSecret\":").append(HttpTransportJson.quote(oneTimeSecret))
                .append(",\"custody\":\"DISPLAY_ONCE\"}");
        return builder.toString();
    }

    private static void appendApiKeys(
            final StringBuilder builder,
            final List<SecurityAdministrationApiKeySummary> apiKeys) {
        builder.append('[');
        for (int index = 0; index < apiKeys.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendApiKey(builder, apiKeys.get(index));
        }
        builder.append(']');
    }

    private static void appendApiKey(
            final StringBuilder builder,
            final SecurityAdministrationApiKeySummary apiKey) {
        builder.append("{\"credentialId\":").append(HttpTransportJson.quote(apiKey.credentialId()))
                .append(",\"subjectId\":").append(HttpTransportJson.quote(apiKey.subjectId()))
                .append(",\"status\":").append(HttpTransportJson.quote(apiKey.status()))
                .append(",\"notBefore\":").append(quoteNullable(apiKey.notBefore()))
                .append(",\"notAfter\":").append(quoteNullable(apiKey.notAfter()))
                .append('}');
    }

    private static String keyInventory(final SecurityAdministrationKeyInventoryResult result) {
        final StringBuilder builder = new StringBuilder(96 + result.keys().size() * 128);
        builder.append("{\"status\":").append(HttpTransportJson.quote(result.result().status().name()))
                .append(",\"keyCount\":").append(result.keys().size())
                .append(",\"keys\":");
        appendKeys(builder, result.keys());
        builder.append('}');
        return builder.toString();
    }

    private static void appendKeys(
            final StringBuilder builder,
            final List<SecurityAdministrationKeySummary> keys) {
        builder.append('[');
        for (int index = 0; index < keys.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final SecurityAdministrationKeySummary key = keys.get(index);
            builder.append("{\"keyReferenceId\":").append(HttpTransportJson.quote(key.keyReferenceId()))
                    .append(",\"ownerSubjectId\":").append(quoteNullable(key.ownerSubjectId()))
                    .append(",\"providerKind\":").append(HttpTransportJson.quote(key.providerKind()))
                    .append(",\"algorithmId\":").append(HttpTransportJson.quote(key.algorithmId()))
                    .append(",\"state\":").append(HttpTransportJson.quote(key.state()))
                    .append(",\"usageReferences\":").append(HttpTransportJson.stringArray(key.usageReferences()))
                    .append('}');
        }
        builder.append(']');
    }

    private static String keyProviderInventory(final SecurityAdministrationKeyProviderInventoryResult result) {
        final StringBuilder builder = new StringBuilder(96 + result.providers().size() * 128);
        builder.append("{\"status\":").append(HttpTransportJson.quote(result.result().status().name()))
                .append(",\"providerCount\":").append(result.providers().size())
                .append(",\"providers\":");
        appendKeyProviders(builder, result.providers());
        builder.append('}');
        return builder.toString();
    }

    private static void appendKeyProviders(
            final StringBuilder builder,
            final List<SecurityAdministrationKeyProviderSummary> providers) {
        builder.append('[');
        for (int index = 0; index < providers.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final SecurityAdministrationKeyProviderSummary provider = providers.get(index);
            builder.append("{\"providerKind\":").append(HttpTransportJson.quote(provider.providerKind()))
                    .append(",\"referenceScheme\":").append(HttpTransportJson.quote(provider.referenceScheme()))
                    .append(",\"configured\":").append(provider.configured())
                    .append(",\"generateSupported\":").append(provider.generateSupported())
                    .append(",\"importSupported\":").append(provider.importSupported())
                    .append(",\"disableSupported\":").append(provider.disableSupported())
                    .append(",\"deleteSupported\":").append(provider.deleteSupported())
                    .append(",\"metadataSupported\":").append(provider.metadataSupported())
                    .append(",\"discoveryStatus\":").append(HttpTransportJson.quote(provider.discoveryStatus()))
                    .append('}');
        }
        builder.append(']');
    }

    private static HttpTransportResponse identityInventory(
            final SecurityAdministrationIdentityInventoryResult result,
            final HttpRequestIdentity identity,
            final String memberName) {
        if (!"SUCCESS".equals(result.result().status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.result().status().name()) ? 404 : 422,
                    result.result().reason().name(),
                    "Security administration inventory is unavailable.",
                    identity,
                    false);
        }
        final StringBuilder builder = new StringBuilder(128);
        builder.append("{\"status\":\"SUCCESS\",\"")
                .append(memberName)
                .append("\":");
        if ("subjects".equals(memberName)) {
            appendSubjects(builder, result.subjects());
        } else if ("groups".equals(memberName)) {
            appendGroups(builder, result.groups());
        } else if ("roles".equals(memberName)) {
            appendRoles(builder, result.roles());
        } else {
            builder.append(HttpTransportJson.stringArray(result.permissions()));
        }
        builder.append('}');
        return HttpTransportResponse.json(200, builder.toString());
    }

    private static void appendSubjects(
            final StringBuilder builder,
            final List<SecurityAdministrationSubjectSummary> subjects) {
        builder.append('[');
        for (int index = 0; index < subjects.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final SecurityAdministrationSubjectSummary subject = subjects.get(index);
            builder.append("{\"subjectId\":").append(HttpTransportJson.quote(subject.subjectId()))
                    .append(",\"enabled\":").append(subject.enabled())
                    .append(",\"displayName\":").append(HttpTransportJson.quote(subject.displayName()))
                    .append(",\"securityDomainId\":").append(HttpTransportJson.quote(subject.securityDomainId()))
                    .append(",\"maxClearanceLabel\":").append(HttpTransportJson.quote(subject.maxClearanceLabel()))
                    .append(",\"maxClearanceRank\":").append(subject.maxClearanceRank())
                    .append(",\"compartments\":").append(HttpTransportJson.stringArray(subject.compartments()))
                    .append(",\"integrityLabel\":").append(HttpTransportJson.quote(subject.integrityLabel()))
                    .append(",\"integrityRank\":").append(subject.integrityRank())
                    .append(",\"roleIds\":").append(HttpTransportJson.stringArray(subject.roleIds()))
                    .append(",\"groupIds\":").append(HttpTransportJson.stringArray(subject.groupIds()))
                    .append('}');
        }
        builder.append(']');
    }

    private static void appendGroups(
            final StringBuilder builder,
            final List<SecurityAdministrationGroupSummary> groups) {
        builder.append('[');
        for (int index = 0; index < groups.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final SecurityAdministrationGroupSummary group = groups.get(index);
            builder.append("{\"groupId\":").append(HttpTransportJson.quote(group.groupId()))
                    .append(",\"enabled\":").append(group.enabled())
                    .append(",\"displayName\":").append(HttpTransportJson.quote(group.displayName()))
                    .append(",\"memberSubjectIds\":")
                    .append(HttpTransportJson.stringArray(group.memberSubjectIds()))
                    .append('}');
        }
        builder.append(']');
    }

    private static void appendRoles(
            final StringBuilder builder,
            final List<SecurityAdministrationRoleSummary> roles) {
        builder.append('[');
        for (int index = 0; index < roles.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final SecurityAdministrationRoleSummary role = roles.get(index);
            builder.append("{\"roleId\":").append(HttpTransportJson.quote(role.roleId()))
                    .append(",\"enabled\":").append(role.enabled())
                    .append(",\"displayName\":").append(HttpTransportJson.quote(role.displayName()))
                    .append(",\"permissions\":").append(permissionArray(role.permissions()))
                    .append('}');
        }
        builder.append(']');
    }

    private static String permissionArray(final List<IdentityPermission> permissions) {
        final ArrayList<String> values = new ArrayList<>(permissions.size());
        for (final IdentityPermission permission : permissions) {
            values.add(permission.name());
        }
        return HttpTransportJson.stringArray(values);
    }

    private static HttpTransportResponse mutationResult(
            final DocumentMutationResult result,
            final HttpRequestIdentity identity) {
        if (result.failureReason() == DocumentMutationFailureReason.UNAUTHORIZED) {
            return HttpTransportRouter.error(404, "INDEX_UNAVAILABLE", "Index is unavailable.", identity, false);
        }
        final int status = result.failureReason() == null ? 202 : 404;
        return HttpTransportResponse.json(status, "{\"status\":"
                + HttpTransportJson.quote(result.status().name())
                + ",\"acceptedCount\":" + result.acceptedCount()
                + ",\"failedCount\":" + result.failedCount() + "}");
    }

    private static HttpTransportResponse securityResult(
            final SecurityAdministrationResult result,
            final HttpRequestIdentity identity,
            final int successStatus) {
        if (result.reason() == SecurityAdministrationReason.INDEX_UNAVAILABLE) {
            return HttpTransportRouter.error(404, "INDEX_UNAVAILABLE", "Index is unavailable.", identity, false);
        }
        if (!"SUCCESS".equals(result.status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.status().name()) ? 404 : 422,
                    result.reason().name(),
                    "Security administration operation did not complete.",
                    identity,
                    false);
        }
        return HttpTransportResponse.json(successStatus, "{\"status\":\"SUCCESS\",\"affectedCount\":"
                + result.affectedCount() + "}");
    }

    private static HttpTransportResponse recoveryAdministrationResult(
            final LocalAccountRecoveryService.RecoveryAdministrationResult result,
            final HttpRequestIdentity identity,
            final int successStatus,
            final boolean includeIssueSecret) {
        if (!"SUCCESS".equals(result.status().name())) {
            return HttpTransportRouter.error(
                    "DENIED".equals(result.status().name()) ? 404 : 422,
                    result.reason().name(),
                    "Local account recovery administration did not complete.",
                    identity,
                    false);
        }
        final StringBuilder builder = new StringBuilder(192);
        builder.append("{\"status\":\"SUCCESS\",\"affectedCount\":").append(result.affectedCount())
                .append(",\"contactPresent\":").append(result.contactPresent())
                .append(",\"activeRecovery\":").append(result.activeRecovery())
                .append(",\"totpRebindRequired\":").append(result.totpRebindRequired());
        if (result.expiresAt() != null) {
            builder.append(",\"expiresAt\":").append(HttpTransportJson.quote(result.expiresAt()));
        }
        if (includeIssueSecret) {
            builder.append(",\"recoverySecret\":").append(HttpTransportJson.quote(result.recoverySecret()))
                    .append(",\"contactValue\":").append(HttpTransportJson.quote(result.contactValue()));
        }
        builder.append('}');
        return HttpTransportResponse.json(successStatus, builder.toString());
    }

    private static HttpTransportResponse recoveryRequestRejected(final HttpRequestIdentity identity) {
        return HttpTransportRouter.error(
                422,
                SecurityAdministrationReason.STORE_REJECTED.name(),
                "Local account recovery request is invalid.",
                identity,
                false);
    }

    private static HttpTransportResponse recoveryRequestAccepted(final HttpRequestIdentity identity) {
        return HttpTransportResponse.json(
                202,
                "{\"status\":\"ACCEPTED\""
                        + ",\"requestId\":" + HttpTransportJson.quote(identity.requestId())
                        + ",\"correlationId\":" + HttpTransportJson.quote(identity.correlationId())
                        + "}");
    }

    private static HttpTransportResponse externalEnrollmentRequestRejected(final HttpRequestIdentity identity) {
        return HttpTransportRouter.error(
                422,
                ExternalEnrollmentReason.STORE_REJECTED.name(),
                "External enrollment request is invalid.",
                identity,
                false);
    }

    private static HttpTransportResponse recoveryCompletionResult(
            final LocalAccountRecoveryService.RecoveryCompletionResult result,
            final HttpRequestIdentity identity,
            final String successCode) {
        if (!"SUCCESS".equals(result.status().name())) {
            return HttpTransportRouter.error(
                    422,
                    result.reason().name(),
                    "Local account recovery completion did not complete.",
                    identity,
                    false);
        }
        final StringBuilder builder = new StringBuilder(160);
        builder.append("{\"status\":").append(HttpTransportJson.quote(successCode))
                .append(",\"totpPendingRebind\":").append(result.totpPendingRebind());
        if (result.totpProvisioningSecret() != null) {
            builder.append(",\"totpProvisioningSecret\":")
                    .append(HttpTransportJson.quote(result.totpProvisioningSecret()))
                    .append(",\"totpSecretRef\":").append(HttpTransportJson.quote(result.totpSecretRef()));
        }
        builder.append('}');
        return HttpTransportResponse.json(200, builder.toString());
    }

    private record IndexOwnerTransferRequest(String indexId, String ownerSubjectId) {
    }

    private record IndexAclMutationRequest(
            String indexId,
            AclPrincipalKind principalKind,
            String principalId,
            IndexAclPermission permission) {
    }

    private record IndexConfidentialityRequest(
            String indexId,
            CatalogConfidentialityDescriptor descriptor,
            ConfidentialityPolicy policy) {
    }

    private record IndexIntegrityRequest(
            String indexId,
            CatalogIntegrityDescriptor descriptor,
            IntegrityPolicy policy) {
    }

    private record IndexLevelRegistryRequest(
            String indexId,
            AuthorizationLevelRegistry confidentialityLevels,
            AuthorizationLevelRegistry integrityLevels) {
    }

    private record IndexConflictRequest(
            String indexId,
            CatalogConflictDescriptor descriptor,
            ConflictPolicy policy) {
    }

    private record IndexAcceptedAuthenticationRequest(
            String indexId,
            AcceptedAuthenticationPolicy policy) {
    }

    private static final class RecoveryRequestValidationException extends RuntimeException {

        private static final long serialVersionUID = 1L;
    }

    private static HttpStreamingDocument parseTransportDocument(final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final String externalId = HttpTransportJson.requireString(object, "externalId", 128);
        final String documentKey = HttpTransportJson.optionalString(object, "documentKey", 128);
        final HttpStreamingDocument.ParsedMetadata metadata = HttpStreamingDocument.parseMetadata(object);
        final List<Object> fieldObjects = HttpTransportJson.requireArray(object, "fields");
        final java.util.ArrayList<DocumentMutationField> fields = new java.util.ArrayList<>(fieldObjects.size());
        int bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8).length + metadata.payloadBytes();
        for (final Object fieldObject : fieldObjects) {
            final Map<String, Object> field = HttpTransportJson.requireObject(fieldObject);
            final String name = HttpTransportJson.requireString(field, "name", 96);
            final String type = HttpTransportJson.requireString(field, "type", 32);
            final String value = HttpTransportJson.requireString(field, "value", 1_048_576);
            final byte[] valueBytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            bytes += valueBytes.length;
            fields.add(new DocumentMutationField(
                    name,
                    org.egothor.server.internal.document.DocumentMutationFieldType.valueOf(type),
                    valueBytes));
        }
        return new HttpStreamingDocument(externalId, documentKey, fields, metadata.metadata(), bytes);
    }
}
