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

package org.egothor.server.internal.search;

import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.egothor.kernel.api.exception.KernelException;
import org.egothor.kernel.api.exception.UnsupportedQueryException;
import org.egothor.kernel.api.query.BooleanClause;
import org.egothor.kernel.api.query.BooleanQuery;
import org.egothor.kernel.api.query.ConjunctionQuery;
import org.egothor.kernel.api.query.DisjunctionQuery;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.PrefixQuery;
import org.egothor.kernel.api.query.Query;
import org.egothor.kernel.api.query.QueryStringSearchOptions;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.query.SearchWindow;
import org.egothor.kernel.api.query.WildcardQuery;
import org.egothor.kernel.resident.ResidentCandidateWindow;
import org.egothor.kernel.resident.ResidentCandidateReference;
import org.egothor.kernel.resident.ResidentCandidateSource;
import org.egothor.kernel.resident.ResidentMaterializedCandidate;
import org.egothor.server.internal.authorization.AuthorizationDecision;
import org.egothor.server.internal.authorization.AuthorizationOutcome;
import org.egothor.server.internal.authorization.AuthorizationRequest;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IndexOperation;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.index.IndexSearchAccess;
import org.egothor.server.internal.index.IndexSearchConfigView;
import org.egothor.server.internal.index.IndexSearchFieldView;
import org.egothor.server.internal.index.IndexSearchLease;
import org.egothor.server.internal.metaindex.SearchTargetAccess;

/**
 * Internal T12 search service over public kernel search APIs.
 *
 * <p>The service performs generic non-disclosing request validation, authorizes through T7 before
 * returning index-specific failures, emits redacted T8-backed search audit where configured, passes
 * public {@link SearchWindow} requests directly to the kernel, and shapes bounded internal results.
 * It does not expose HTTP, parse a server query DSL, store source documents, materialize raw
 * document payloads, cache search results, or use kernel internals.</p>
 */
public final class ServerSearchService {

    private static final String REDACTED_QUERY = "<redacted-query>";
    private static final String KEY_PRESENT = "<document-key-present>";

    private final IndexSearchAccess searchAccess;
    private final IndexAuthorizationService authorizationService;
    private final ServerSearchAuditSink auditSink;
    private final ServerSearchLimits limits;
    private final Clock clock;
    private final SearchConflictAuthority conflictAuthority;
    private final SearchConflictAuthority.BindingValidator bindingValidator;
    private final SearchAuthorizationSource authorizationRefresh;
    private final boolean directDelegationRequired;
    private final ExecutionObserver executionObserver;

    /**
     * Creates a search service with default limits.
     *
     * @param searchAccess T10 search access bridge
     * @param authorizationService T7 authorization service
     * @param auditSink redacted search audit sink
     * @param clock deterministic service clock
     * @param authorizationRefresh server-owned current authority reader
     */
    public ServerSearchService(
            final IndexSearchAccess searchAccess,
            final IndexAuthorizationService authorizationService,
            final ServerSearchAuditSink auditSink,
            final Clock clock,
            final SearchAuthorizationSource authorizationRefresh) {
        this(searchAccess, authorizationService, auditSink, ServerSearchLimits.defaults(), clock,
                null, null, authorizationRefresh, false);
    }

    /**
     * Creates a search service with explicit limits.
     *
     * @param searchAccess T10 search access bridge
     * @param authorizationService T7 authorization service
     * @param auditSink redacted search audit sink
     * @param limits named search limits
     * @param clock deterministic service clock
     * @param authorizationRefresh server-owned current authority reader
     */
    public ServerSearchService(
            final IndexSearchAccess searchAccess,
            final IndexAuthorizationService authorizationService,
            final ServerSearchAuditSink auditSink,
            final ServerSearchLimits limits,
            final Clock clock,
            final SearchAuthorizationSource authorizationRefresh) {
        this(searchAccess, authorizationService, auditSink, limits, clock, null, null, authorizationRefresh, false);
    }

    /**
     * Creates a search service with a shared browser-session conflict authority.
     *
     * @param searchAccess T10 search access bridge
     * @param authorizationService T7 authorization service
     * @param auditSink redacted search audit sink
     * @param limits bounded search limits
     * @param clock deterministic service clock
     * @param conflictAuthority shared atomic Chinese Wall authority
     * @param bindingValidator live browser-session validator
     * @param authorizationRefresh server-owned current authority reader
     */
    public ServerSearchService(
            final IndexSearchAccess searchAccess,
            final IndexAuthorizationService authorizationService,
            final ServerSearchAuditSink auditSink,
            final ServerSearchLimits limits,
            final Clock clock,
            final SearchConflictAuthority conflictAuthority,
            final SearchConflictAuthority.BindingValidator bindingValidator,
            final SearchAuthorizationSource authorizationRefresh) {
        this(searchAccess, authorizationService, auditSink, limits, clock,
                conflictAuthority, bindingValidator, authorizationRefresh, false);
    }

    /**
     * Creates a search service with current direct-search delegation enforcement.
     *
     * @param searchAccess T10 search access bridge
     * @param authorizationService T7 authorization service
     * @param auditSink redacted search audit sink
     * @param limits bounded search limits
     * @param clock deterministic service clock
     * @param conflictAuthority shared atomic Chinese Wall authority, or null for unprotected tests
     * @param bindingValidator live browser-session validator, required with a conflict authority
     * @param authorizationRefresh server-owned current authority reader
     * @param directDelegationRequired whether direct physical search requires current delegation
     */
    public ServerSearchService(
            final IndexSearchAccess searchAccess,
            final IndexAuthorizationService authorizationService,
            final ServerSearchAuditSink auditSink,
            final ServerSearchLimits limits,
            final Clock clock,
            final SearchConflictAuthority conflictAuthority,
            final SearchConflictAuthority.BindingValidator bindingValidator,
            final SearchAuthorizationSource authorizationRefresh,
            final boolean directDelegationRequired) {
        this(searchAccess, authorizationService, auditSink, limits, clock, conflictAuthority,
                bindingValidator, authorizationRefresh, directDelegationRequired, null);
    }

    ServerSearchService(
            final IndexSearchAccess searchAccess,
            final IndexAuthorizationService authorizationService,
            final ServerSearchAuditSink auditSink,
            final ServerSearchLimits limits,
            final Clock clock,
            final SearchConflictAuthority conflictAuthority,
            final SearchConflictAuthority.BindingValidator bindingValidator,
            final SearchAuthorizationSource authorizationRefresh,
            final boolean directDelegationRequired,
            final ExecutionObserver executionObserver) {
        this.searchAccess = Objects.requireNonNull(searchAccess, "searchAccess");
        this.authorizationService = Objects.requireNonNull(authorizationService, "authorizationService");
        this.auditSink = auditSink;
        this.limits = Objects.requireNonNull(limits, "limits");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.conflictAuthority = conflictAuthority;
        this.bindingValidator = conflictAuthority == null ? null
                : Objects.requireNonNull(bindingValidator, "bindingValidator");
        this.authorizationRefresh = Objects.requireNonNull(authorizationRefresh, "authorizationRefresh");
        this.directDelegationRequired = directDelegationRequired;
        this.executionObserver = executionObserver;
    }

    /** Optional control-plane observation of physical lease and candidate-query boundaries. */
    interface ExecutionObserver {
        void leaseOpened(String indexId);

        void candidateQuery(String indexId);

        void leaseClosed(String indexId);
    }

    /**
     * Validates one request using only generic, non-index-disclosing bounds.
     *
     * @param request search request
     * @return accepted or rejected validation response
     */
    public ServerSearchResponse validateSearchRequest(final ServerSearchRequest request) {
        Objects.requireNonNull(request, "request");
        final ServerSearchFailureReason failure = validateGeneric(request);
        if (failure != null) {
            return ServerSearchResponse.rejected(failure);
        }
        return ServerSearchResponse.accepted();
    }

    /**
     * Returns the immutable bounds used by this search service.
     *
     * <p>The returned value is safe for HTTP contract adaptation because it contains only numeric
     * request and shaping limits. It does not expose index metadata, authorization state, query
     * text, or kernel implementation details.</p>
     *
     * @return configured search limits
     */
    public ServerSearchLimits limits() {
        return limits;
    }

    /**
     * Records that a fully buffered HTTP search response was discarded after T12 completion.
     *
     * <p>This exceptional security event is attempted through the durable search audit sink even
     * when ordinary query auditing is disabled. It uses no current index-local configuration, so
     * delete/recreate or policy edits cannot redirect it to a replacement index's policy. Callers
     * must never release the buffered response when this method is invoked, regardless of the
     * return value. A prior postcommit event describes completed kernel work, not successful HTTP
     * disclosure.</p>
     *
     * @param context original authenticated search context
     * @param request original search request
     * @return whether the denial event was durably recorded
     */
    public boolean auditDiscardedDisclosure(
            final ServerSearchContext context,
            final ServerSearchRequest request) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(request, "request");
        return recordTerminal(request.indexId(), context, request,
                "DENY", ServerSearchFailureReason.UNAUTHORIZED.name());
    }

    /**
     * Executes one authorized internal search request.
     *
     * @param request search request
     * @param context search context
     * @return bounded search response
     */
    public ServerSearchResponse search(
            final ServerSearchRequest request,
            final ServerSearchContext context) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(context, "context");
        final ServerSearchFailureReason genericFailure = validateGeneric(request);
        if (genericFailure != null) {
            return ServerSearchResponse.rejected(genericFailure);
        }
        final SearchAuthorizationRefresh.Current initialAuthority;
        try {
            initialAuthority = authorizationRefresh.refresh(context);
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            ignoreSearchException(exception);
            return ServerSearchResponse.rejected(ServerSearchFailureReason.UNAUTHORIZED);
        }
        if (initialAuthority == null || directDelegationRequired
                && !SearchTargetAccess.maySearchPhysicalDirectly(
                        context.session(), initialAuthority.identitySnapshot(), initialAuthority.checkedAt())) {
            return ServerSearchResponse.rejected(ServerSearchFailureReason.UNAUTHORIZED);
        }
        final CatalogIndexRecord authorizationSummary;
        try {
            authorizationSummary = searchAccess.authorizationSummary(request.indexId());
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            ignoreSearchException(exception);
            return ServerSearchResponse.rejected(ServerSearchFailureReason.UNAUTHORIZED);
        }
        final AuthorizationDecision searchDecision = authorize(
                authorizationSummary,
                context,
                request,
                initialAuthority,
                context.conflictContext(),
                IndexOperation.INDEX_SEARCH);
        if (searchDecision.outcome() != AuthorizationOutcome.ALLOW) {
            return deniedAfterAuthorization(context, request);
        }
        ServerSearchResultPolicy resultPolicy = request.resultPolicy();
        if (request.resultPolicy().returnMetadata()) {
            final AuthorizationDecision metadataDecision = authorize(
                    authorizationSummary,
                    context,
                    request,
                    initialAuthority,
                    context.conflictContext(),
                    IndexOperation.INDEX_READ_METADATA);
            if (metadataDecision.outcome() != AuthorizationOutcome.ALLOW) {
                if (!request.resultPolicy().returnDocumentKeyMarker()) {
                    return deniedAfterAuthorization(context, request);
                }
                resultPolicy = new ServerSearchResultPolicy(
                        true,
                        false,
                        request.resultPolicy().scorePolicy(),
                        request.resultPolicy().hitCountKind(),
                        request.resultPolicy().hitCountCap());
            }
        }
        if (!reserveConflict(authorizationSummary, context, request)) {
            return deniedAfterAuthorization(context, request);
        }
        try (IndexSearchLease lease = searchAccess.openSearch(request.indexId())) {
            final IndexSearchConfigView config = lease.config();
            final ServerSearchResponse leaseAuthorization = reauthorizeLease(
                    lease, config, context, request, resultPolicy, authorizationSummary, true);
            if (leaseAuthorization != null) {
                return leaseAuthorization;
            }
            final ServerSearchFailureReason precondition = preconditions(config, lease.kernel());
            if (precondition != null) {
                if (!emitTerminalIfEnabled(config, context, request, "DENY", precondition.name())) {
                    return ServerSearchResponse.failed(ServerSearchFailureReason.AUDIT_FAILURE);
                }
                return ServerSearchResponse.rejected(precondition);
            }
            final ServerSearchFailureReason validation = validateIndexSpecific(config, request);
            if (validation != null) {
                if (!emitTerminalIfEnabled(config, context, request, "FAILURE", validation.name())) {
                    return ServerSearchResponse.failed(ServerSearchFailureReason.AUDIT_FAILURE);
                }
                return ServerSearchResponse.rejected(validation);
            }
            if (request.explainRequested()) {
                if (!emitTerminalIfEnabled(
                        config,
                        context,
                        request,
                        "FAILURE",
                        ServerSearchFailureReason.QUERY_UNSUPPORTED.name())) {
                    return ServerSearchResponse.failed(ServerSearchFailureReason.AUDIT_FAILURE);
                }
                return ServerSearchResponse.rejected(ServerSearchFailureReason.QUERY_UNSUPPORTED);
            }
            final ArrayList<String> warnings = new ArrayList<>(1);
            if (!emitPrecommitIfEnabled(config, context, request)) {
                return ServerSearchResponse.rejected(ServerSearchFailureReason.AUDIT_PRECOMMIT_FAILED);
            }
            final ServerSearchResponse preKernelAuthorization = reauthorizeLease(
                    lease, config, context, request, resultPolicy, authorizationSummary, true);
            if (preKernelAuthorization != null) {
                return preKernelAuthorization;
            }
            final SearchOptions options = searchOptions(config, request);
            final SearchWindow window = SearchWindow.of(request.firstRankInclusive(), request.maxHits());
            final SearchResult kernelResult;
            try {
                kernelResult = request.mode() == ServerSearchMode.QUERY_STRING
                        ? lease.kernel().search(request.queryString(), options)
                        : lease.kernel().search(new SearchRequest(request.query(), window, options));
            } catch (final UnsupportedQueryException exception) {
                ignoreSearchException(exception);
                if (!emitTerminalIfEnabled(
                        config,
                        context,
                        request,
                        "FAILURE",
                        ServerSearchFailureReason.QUERY_INVALID.name())) {
                    return ServerSearchResponse.failed(ServerSearchFailureReason.AUDIT_FAILURE);
                }
                return ServerSearchResponse.rejected(ServerSearchFailureReason.QUERY_INVALID);
            } catch (final KernelException
                    | UncheckedIOException
                    | IllegalArgumentException
                    | IllegalStateException
                    | SecurityException exception) {
                ignoreSearchException(exception);
                if (!emitTerminalIfEnabled(
                        config,
                        context,
                        request,
                        "FAILURE",
                        ServerSearchFailureReason.KERNEL_SEARCH_FAILED.name())) {
                    return ServerSearchResponse.failed(ServerSearchFailureReason.AUDIT_FAILURE);
                }
                return ServerSearchResponse.failed(ServerSearchFailureReason.KERNEL_SEARCH_FAILED);
            }
            final ServerSearchResponse shaped = shape(kernelResult, resultPolicy, warnings);
            if (shaped.status() != ServerSearchStatus.SUCCESS) {
                if (!emitTerminalIfEnabled(config, context, request, "FAILURE", shaped.failureReason().name())) {
                    return ServerSearchResponse.failed(ServerSearchFailureReason.AUDIT_FAILURE);
                }
                return shaped;
            }
            final ServerSearchResponse disclosureAuthorization = reauthorizeLease(
                    lease, config, context, request, resultPolicy, authorizationSummary, true);
            if (disclosureAuthorization != null) {
                return disclosureAuthorization;
            }
            emitPostcommitIfEnabled(config, context, request, shaped, warnings);
            // Postcommit records kernel completion. A later denial records that disclosure did not occur.
            final ServerSearchResponse postAuditAuthorization = reauthorizeLease(
                    lease, config, context, request, resultPolicy, authorizationSummary, true);
            if (postAuditAuthorization != null) {
                return postAuditAuthorization;
            }
            return new ServerSearchResponse(
                    shaped.status(),
                    shaped.failureReason(),
                    shaped.hits(),
                    shaped.hitCount(),
                    List.copyOf(warnings));
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            ignoreSearchException(exception);
            return openFailureAfterAuthorization(context, request);
        }
    }

    /**
     * Executes one selected federated source as a detached first-window candidate query.
     *
     * <p>The caller must have selected the source through the shared group authority. This method
     * nevertheless repeats T7 and Chinese Wall checks before any index-specific work, under the
     * actual search lease, after kernel execution and after postcommit audit. It never requires the
     * separate direct-physical-search delegation. The result has no document keys, metadata,
     * snapshot or open lease. A {@code null} result means the entire federated request must fail
     * without publishing a partial page. The caller must reauthorize every executed contributor
     * again at final whole-response disclosure.</p>
     *
     * @param request bounded query-string request beginning at local rank one
     * @param context original authenticated request context
     * @param selectedRecord selected physical catalog summary and immutable incarnation
     * @return detached candidate execution, or {@code null} on authorization, precommit audit or execution failure
     */
    public CandidateExecution searchCandidates(
            final ServerSearchRequest request,
            final ServerSearchContext context,
            final CatalogIndexRecord selectedRecord) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(selectedRecord, "selectedRecord");
        if (request.mode() != ServerSearchMode.QUERY_STRING
                || request.firstRankInclusive() != 1
                || request.maxHits() < 1
                || request.maxHits() > 1_000
                || validateGeneric(request) != null
                || !request.indexId().equals(selectedRecord.indexId())) {
            return null;
        }
        final SearchAuthorizationRefresh.Current initialAuthority;
        final CatalogIndexRecord currentSummary;
        try {
            initialAuthority = authorizationRefresh.refresh(context);
            if (initialAuthority == null) {
                return null;
            }
            currentSummary = searchAccess.authorizationSummary(request.indexId());
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            ignoreSearchException(exception);
            return null;
        }
        if (!selectedRecord.equals(currentSummary)
                || !authorize(currentSummary, context, request, initialAuthority,
                        context.conflictContext(), IndexOperation.INDEX_SEARCH).allowed()
                || !reserveConflict(currentSummary, context, request)) {
            return null;
        }
        final ServerSearchResultPolicy candidatePolicy = new ServerSearchResultPolicy(
                true, false, ServerSearchScorePolicy.PLAIN_DECIMAL,
                ServerSearchHitCountKind.OMITTED, 0L);
        boolean observedLease = false;
        try (IndexSearchLease lease = searchAccess.openSearch(request.indexId())) {
            if (executionObserver != null) {
                executionObserver.leaseOpened(request.indexId());
                observedLease = true;
            }
            final IndexSearchConfigView config = lease.config();
            if (!selectedRecord.equals(lease.catalogRecord())
                    || reauthorizeLease(lease, config, context, request, candidatePolicy,
                            selectedRecord, false) != null) {
                return null;
            }
            final ServerSearchFailureReason precondition = preconditions(config, lease.kernel());
            final ServerSearchFailureReason validation = precondition == null
                    ? validateIndexSpecific(config, request) : precondition;
            if (validation != null) {
                emitTerminalIfEnabled(config, context, request, "FAILURE", validation.name());
                return null;
            }
            if (!emitPrecommitIfEnabled(config, context, request)) {
                return null;
            }
            if (reauthorizeLease(lease, config, context, request, candidatePolicy,
                    selectedRecord, false) != null) {
                return null;
            }
            final ResidentCandidateWindow candidates;
            try {
                if (executionObserver != null) {
                    executionObserver.candidateQuery(request.indexId());
                }
                candidates = lease.kernel().searchCandidates(
                        request.queryString(), searchOptions(config, request));
            } catch (final KernelException | UncheckedIOException
                    | IllegalArgumentException | IllegalStateException | SecurityException exception) {
                ignoreSearchException(exception);
                emitTerminalIfEnabled(config, context, request, "FAILURE",
                        ServerSearchFailureReason.KERNEL_SEARCH_FAILED.name());
                return null;
            }
            if (reauthorizeLease(lease, config, context, request, candidatePolicy,
                    selectedRecord, false) != null) {
                return null;
            }
            final boolean postcommitAuditFailed = !emitCandidatePostcommit(
                    config, context, request, candidates.size());
            if (reauthorizeLease(lease, config, context, request, candidatePolicy,
                    selectedRecord, false) != null) {
                return null;
            }
            return new CandidateExecution(candidates, postcommitAuditFailed);
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            ignoreSearchException(exception);
            return null;
        } finally {
            if (observedLease) {
                executionObserver.leaseClosed(request.indexId());
            }
        }
    }

    /**
     * Validates one executed contributor and materializes only its selected display rows.
     *
     * <p>An empty reference list still validates current authorization, physical incarnation,
     * runtime instance and exact manifest generation because the source may have influenced the
     * global order or offset. The method owns and closes its short search lease. An empty optional
     * requires the coordinator to discard the entire federated response. The caller must
     * perform one more whole-plan authorization check before HTTP disclosure.</p>
     *
     * @param request original bounded local query request
     * @param context original authenticated context
     * @param selectedRecord catalog record captured in the selected plan
     * @param source opaque token from this contributor's candidate window
     * @param manifestGeneration exact candidate manifest generation
     * @param references selected page references from this contributor, possibly empty
     * @param returnMetadata whether current and selected T7 metadata rights permit payloads
     * @return detached materialized rows, or an empty optional if validation or authority fails
     */
    public Optional<List<ResidentMaterializedCandidate>> materializeCandidatePage(
            final ServerSearchRequest request,
            final ServerSearchContext context,
            final CatalogIndexRecord selectedRecord,
            final ResidentCandidateSource source,
            final long manifestGeneration,
            final List<ResidentCandidateReference> references,
            final boolean returnMetadata) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(selectedRecord, "selectedRecord");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(references, "references");
        if (manifestGeneration < 0L || references.size() > request.maxHits()
                || !request.indexId().equals(selectedRecord.indexId())) {
            return Optional.empty();
        }
        try {
            final SearchAuthorizationRefresh.Current initial = authorizationRefresh.refresh(context);
            if (initial == null || !selectedRecord.equals(searchAccess.authorizationSummary(request.indexId()))
                    || !authorize(selectedRecord, context, request, initial,
                            context.conflictContext(), IndexOperation.INDEX_SEARCH).allowed()
                    || !reserveConflict(selectedRecord, context, request)) {
                return Optional.empty();
            }
            final ServerSearchResultPolicy policy = new ServerSearchResultPolicy(
                    true, returnMetadata, ServerSearchScorePolicy.PLAIN_DECIMAL,
                    ServerSearchHitCountKind.OMITTED, 0L);
            boolean observedLease = false;
            try (IndexSearchLease lease = searchAccess.openSearch(request.indexId())) {
                if (executionObserver != null) {
                    executionObserver.leaseOpened(request.indexId());
                    observedLease = true;
                }
                if (!selectedRecord.equals(lease.catalogRecord())
                        || lease.kernel() == null
                        || reauthorizeLease(lease, lease.config(), context, request,
                                policy, selectedRecord, false) != null) {
                    return Optional.empty();
                }
                lease.kernel().validateCandidateSnapshot(source, manifestGeneration);
                final List<ResidentMaterializedCandidate> materialized =
                        lease.kernel().materializeCandidates(
                                references, true, returnMetadata, returnMetadata);
                for (final ResidentMaterializedCandidate candidate : materialized) {
                    if (candidate.metadata() != null
                            && candidate.metadata().payloadLength() > limits.maxMetadataBytesPerHit()) {
                        return Optional.empty();
                    }
                }
                if (reauthorizeLease(lease, lease.config(), context, request,
                        policy, selectedRecord, false) != null) {
                    return Optional.empty();
                }
                return Optional.of(materialized);
            } finally {
                if (observedLease) {
                    executionObserver.leaseClosed(request.indexId());
                }
            }
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            ignoreSearchException(exception);
            return Optional.empty();
        }
    }

    private boolean emitCandidatePostcommit(
            final IndexSearchConfigView config,
            final ServerSearchContext context,
            final ServerSearchRequest request,
            final int candidateCount) {
        if (!shouldAuditSearch(config)) {
            return true;
        }
        if (!durableAuditSinkAvailable()) {
            return false;
        }
        try {
            auditSink.record(event(config.indexId(), context, request, "SUCCESS", "CANDIDATES_COMPLETED",
                    auditPayload(request, candidateCount, ServerSearchHitCountKind.OMITTED.name())));
            return true;
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            ignoreSearchException(exception);
            return false;
        }
    }

    /**
     * Detached result of one authorized federated member execution.
     *
     * <p>The audit flag must be reduced to a source-free public warning by the coordinator. The
     * window has no open lease or snapshot and must still pass whole-response reauthorization and
     * exact-generation materialization before any hit is disclosed.</p>
     *
     * @param window detached primitive candidate evidence
     * @param postcommitAuditFailed whether the optional postcommit audit could not be recorded
     */
    public record CandidateExecution(ResidentCandidateWindow window, boolean postcommitAuditFailed) {

        /** Creates an immutable candidate execution result. */
        public CandidateExecution {
            window = Objects.requireNonNull(window, "window");
        }
    }

    private ServerSearchFailureReason validateGeneric(final ServerSearchRequest request) {
        try {
            SearchWindow.of(request.firstRankInclusive(), request.maxHits());
        } catch (final IllegalArgumentException exception) {
            return ServerSearchFailureReason.QUERY_TOO_LARGE;
        }
        final long endRank = (long) request.firstRankInclusive() + (long) request.maxHits() - 1L;
        if (request.firstRankInclusive() > limits.maxFirstRankInclusive()
                || request.maxHits() > limits.maxHits()
                || endRank > limits.maxWindowEndRankInclusive()
                || request.maxHits() > limits.maxReturnedHits()) {
            return ServerSearchFailureReason.QUERY_TOO_LARGE;
        }
        if (request.mode() == ServerSearchMode.QUERY_STRING) {
            if (!ServerSearchValidation.queryUtf8WithinLimit(request.queryString(), limits.maxQueryStringBytes())) {
                return ServerSearchFailureReason.QUERY_TOO_LARGE;
            }
        } else {
            return ServerSearchQueryBounds.validate(request.query(), limits);
        }
        return null;
    }

    private ServerSearchFailureReason validateIndexSpecific(
            final IndexSearchConfigView config,
            final ServerSearchRequest request) {
        if (request.mode() == ServerSearchMode.QUERY_STRING) {
            final String defaultField = defaultField(config, request);
            if (defaultField.isEmpty()) {
                return ServerSearchFailureReason.QUERY_INVALID;
            }
            final IndexSearchFieldView field = fieldByName(config, defaultField);
            if (field == null || !field.searchable() || !field.exactSearch()) {
                return ServerSearchFailureReason.FIELD_NOT_SEARCHABLE;
            }
            return null;
        }
        final ServerSearchFailureReason supported = ServerSearchQueryBounds.validateSupportedForSearch(request.query());
        if (supported != null) {
            return supported;
        }
        return validateQueryFields(config, request.query());
    }

    private ServerSearchFailureReason validateQueryFields(
            final IndexSearchConfigView config,
            final Query query) {
        if (query instanceof ExactTermQuery exactTermQuery) {
            final IndexSearchFieldView field = fieldById(config, exactTermQuery.key().fieldId());
            if (field == null || !field.searchable() || !field.exactSearch()) {
                return ServerSearchFailureReason.FIELD_NOT_SEARCHABLE;
            }
            return null;
        }
        if (query instanceof PrefixQuery prefixQuery) {
            return validatePrefixField(config, prefixQuery.fieldId());
        }
        if (query instanceof WildcardQuery wildcardQuery) {
            return validatePrefixField(config, wildcardQuery.fieldId());
        }
        if (query instanceof BooleanQuery booleanQuery) {
            for (final BooleanClause clause : booleanQuery.clauses()) {
                final ServerSearchFailureReason failure = validateQueryFields(config, clause.query());
                if (failure != null) {
                    return failure;
                }
            }
        } else if (query instanceof ConjunctionQuery conjunctionQuery) {
            for (final Query child : conjunctionQuery.children()) {
                final ServerSearchFailureReason failure = validateQueryFields(config, child);
                if (failure != null) {
                    return failure;
                }
            }
        } else if (query instanceof DisjunctionQuery disjunctionQuery) {
            for (final Query child : disjunctionQuery.children()) {
                final ServerSearchFailureReason failure = validateQueryFields(config, child);
                if (failure != null) {
                    return failure;
                }
            }
        }
        return null;
    }

    private ServerSearchFailureReason validatePrefixField(
            final IndexSearchConfigView config,
            final int fieldId) {
        if (!config.kernelFeatures().prefixQuerySupported()) {
            return ServerSearchFailureReason.KERNEL_API_GAP;
        }
        final IndexSearchFieldView field = fieldById(config, fieldId);
        if (field == null || !field.searchable()) {
            return ServerSearchFailureReason.FIELD_NOT_SEARCHABLE;
        }
        if (!field.prefixSearch()) {
            return ServerSearchFailureReason.PREFIX_NOT_ALLOWED;
        }
        if (noPlaintext(config) && !config.riskAccepted()) {
            return ServerSearchFailureReason.PREFIX_NOT_ALLOWED;
        }
        return null;
    }

    private static boolean noPlaintext(final IndexSearchConfigView config) {
        return !"STANDARD".equals(config.retentionProfile());
    }

    private ServerSearchResponse shape(
            final SearchResult kernelResult,
            final ServerSearchResultPolicy resultPolicy,
            final List<String> warnings) {
        final List<SearchHit> kernelHits = kernelResult.hits();
        if (kernelHits.size() > limits.maxReturnedHits()) {
            return ServerSearchResponse.failed(ServerSearchFailureReason.RESULT_REDACTION_FAILED);
        }
        final ArrayList<ServerSearchHit> hits = new ArrayList<>(kernelHits.size());
        for (final SearchHit kernelHit : kernelHits) {
            final ServerSearchHit hit = shapeHit(kernelHit, resultPolicy);
            if (hit == null) {
                return ServerSearchResponse.failed(ServerSearchFailureReason.RESULT_REDACTION_FAILED);
            }
            hits.add(hit);
        }
        final ServerSearchHitCount hitCount = hitCount(kernelResult.totalHits(), resultPolicy);
        return new ServerSearchResponse(
                ServerSearchStatus.SUCCESS,
                null,
                List.copyOf(hits),
                hitCount,
                List.copyOf(warnings));
    }

    private ServerSearchHit shapeHit(
            final SearchHit kernelHit,
            final ServerSearchResultPolicy policy) {
        final String keyMarker = policy.returnDocumentKeyMarker() && kernelHit.hasDocumentKey() ? KEY_PRESENT : "";
        final org.egothor.kernel.api.doc.DocumentMetadata metadata;
        if (policy.returnMetadata() && kernelHit.hasMetadata()) {
            if (kernelHit.metadata().payloadLength() > limits.maxMetadataBytesPerHit()) {
                return null;
            }
            metadata = kernelHit.metadata();
        } else {
            metadata = null;
        }
        final String score = policy.scorePolicy() == ServerSearchScorePolicy.PLAIN_DECIMAL
                ? score(kernelHit.score())
                : "";
        if (score == null) {
            return null;
        }
        if (keyMarker.isEmpty() && metadata == null) {
            return null;
        }
        return new ServerSearchHit(
                keyMarker,
                policy.returnMetadata() ? kernelHit.documentKey() : null,
                metadata,
                score);
    }

    private String score(final double value) {
        if (!Double.isFinite(value)) {
            return "";
        }
        final String score = BigDecimal.valueOf(value).toPlainString();
        return score.length() <= limits.maxScoreStringLength() ? score : null;
    }

    private static ServerSearchHitCount hitCount(
            final long kernelReported,
            final ServerSearchResultPolicy policy) {
        return switch (policy.hitCountKind()) {
            case OMITTED -> new ServerSearchHitCount(ServerSearchHitCountKind.OMITTED, 0L);
            case CAPPED -> new ServerSearchHitCount(
                    kernelReported > policy.hitCountCap()
                            ? ServerSearchHitCountKind.CAPPED
                            : ServerSearchHitCountKind.REPORTED,
                    Math.min(kernelReported, policy.hitCountCap()));
            case BUCKETED -> new ServerSearchHitCount(
                    ServerSearchHitCountKind.BUCKETED,
                    bucket(kernelReported));
            case REPORTED -> new ServerSearchHitCount(ServerSearchHitCountKind.REPORTED, kernelReported);
        };
    }

    private static long bucket(final long value) {
        if (value == 0L) {
            return 0L;
        }
        if (value <= 10L) {
            return 10L;
        }
        if (value <= 100L) {
            return 100L;
        }
        if (value <= 1_000L) {
            return 1_000L;
        }
        return 10_000L;
    }

    private SearchOptions searchOptions(
            final IndexSearchConfigView config,
            final ServerSearchRequest request) {
        final SearchWindow window = SearchWindow.of(request.firstRankInclusive(), request.maxHits());
        if (request.mode() != ServerSearchMode.QUERY_STRING) {
            return SearchOptions.defaults().withWindow(window);
        }
        return SearchOptions.defaults()
                .withQueryStringOptions(QueryStringSearchOptions.strictDefaultField(defaultField(config, request)))
                .withWindow(window);
    }

    private String defaultField(
            final IndexSearchConfigView config,
            final ServerSearchRequest request) {
        if (!request.defaultFieldName().isEmpty()) {
            return request.defaultFieldName();
        }
        String fieldName = "";
        for (final IndexSearchFieldView field : config.fields()) {
            if (field.searchable() && field.exactSearch()) {
                if (!fieldName.isEmpty()) {
                    return "";
                }
                fieldName = field.fieldName();
            }
        }
        return fieldName;
    }

    private static ServerSearchFailureReason preconditions(
            final IndexSearchConfigView config,
            final org.egothor.kernel.resident.ResidentTankerKernel kernel) {
        if (config.state() == CatalogIndexState.ARCHIVED) {
            return ServerSearchFailureReason.INDEX_ARCHIVED;
        }
        if (config.state() == CatalogIndexState.OFFLINE) {
            if (config.offlineReason() != null
                    && ("KERNEL_API_GAP".equals(config.offlineReason().name())
                    || "UNSUPPORTED_DERIVATION".equals(config.offlineReason().name()))) {
                return ServerSearchFailureReason.KERNEL_API_GAP;
            }
            if ("owner-unassigned".equals(config.ownerSubjectId())) {
                return ServerSearchFailureReason.OWNER_UNASSIGNED;
            }
            return ServerSearchFailureReason.INDEX_OFFLINE;
        }
        if ("owner-unassigned".equals(config.ownerSubjectId())) {
            return ServerSearchFailureReason.OWNER_UNASSIGNED;
        }
        if (config.state() != CatalogIndexState.OPEN || kernel == null) {
            return ServerSearchFailureReason.INDEX_NOT_OPEN;
        }
        return null;
    }

    private ServerSearchResponse deniedAfterAuthorization(
            final ServerSearchContext context,
            final ServerSearchRequest request) {
        if (!emitDeniedIfEnabled(context, request)) {
            return ServerSearchResponse.failed(ServerSearchFailureReason.AUDIT_FAILURE);
        }
        return ServerSearchResponse.rejected(ServerSearchFailureReason.UNAUTHORIZED);
    }

    private AuthorizationDecision authorize(
            final CatalogIndexRecord index,
            final ServerSearchContext context,
            final ServerSearchRequest request,
            final SearchAuthorizationRefresh.Current authority,
            final ConflictContext conflicts,
            final IndexOperation operation) {
        return authorizationService.authorize(new AuthorizationRequest(
                context.session(),
                authority.identitySnapshot(),
                index,
                operation,
                authority.checkedAt(),
                context.authenticationContext(),
                null,
                null,
                false,
                false,
                null,
                conflicts,
                request.requestId()));
    }

    private static IndexSearchFieldView fieldById(
            final IndexSearchConfigView config,
            final int fieldId) {
        for (final IndexSearchFieldView field : config.fields()) {
            if (field.fieldId() == fieldId) {
                return field;
            }
        }
        return null;
    }

    private static IndexSearchFieldView fieldByName(
            final IndexSearchConfigView config,
            final String fieldName) {
        for (final IndexSearchFieldView field : config.fields()) {
            if (field.fieldName().equals(fieldName)) {
                return field;
            }
        }
        return null;
    }

    private boolean shouldAuditSearch(final IndexSearchConfigView config) {
        return config.auditPolicy().auditQueries();
    }

    private boolean emitPrecommitIfEnabled(
            final IndexSearchConfigView config,
            final ServerSearchContext context,
            final ServerSearchRequest request) {
        if (!shouldAuditSearch(config)) {
            return true;
        }
        if (!durableAuditSinkAvailable()) {
            return false;
        }
        try {
            auditSink.record(event(
                    config.indexId(),
                    context,
                    request,
                    "SUCCESS",
                    "PRECOMMIT",
                    auditPayload(request, 0, "NONE")));
            return true;
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            return false;
        }
    }

    private boolean emitDeniedIfEnabled(
            final ServerSearchContext context,
            final ServerSearchRequest request) {
        final boolean auditEnabled;
        try {
            auditEnabled = searchAccess.queryAuditEnabled(request.indexId());
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            ignoreSearchException(exception);
            return false;
        }
        if (!auditEnabled) {
            return true;
        }
        return recordTerminal(
                request.indexId(),
                context,
                request,
                "DENY",
                ServerSearchFailureReason.UNAUTHORIZED.name());
    }

    private boolean emitTerminalIfEnabled(
            final IndexSearchConfigView config,
            final ServerSearchContext context,
            final ServerSearchRequest request,
            final String outcome,
            final String reasonCode) {
        if (!shouldAuditSearch(config)) {
            return true;
        }
        return recordTerminal(config.indexId(), context, request, outcome, reasonCode);
    }

    private boolean recordTerminal(
            final String indexId,
            final ServerSearchContext context,
            final ServerSearchRequest request,
            final String outcome,
            final String reasonCode) {
        if (!durableAuditSinkAvailable()) {
            return false;
        }
        try {
            auditSink.record(event(indexId, context, request, outcome, reasonCode, auditPayload(request, 0, "NONE")));
            return true;
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            ignoreSearchException(exception);
            return false;
        }
    }

    private void emitPostcommitIfEnabled(
            final IndexSearchConfigView config,
            final ServerSearchContext context,
            final ServerSearchRequest request,
            final ServerSearchResponse response,
            final List<String> warnings) {
        if (!shouldAuditSearch(config)) {
            return;
        }
        if (!durableAuditSinkAvailable()) {
            warnings.add("POSTCOMMIT_AUDIT_FAILED");
            return;
        }
        try {
            auditSink.record(event(
                    config.indexId(),
                    context,
                    request,
                    "SUCCESS",
                    response.status().name(),
                    auditPayload(request, response.hits().size(), response.hitCount().kind().name())));
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            warnings.add("POSTCOMMIT_AUDIT_FAILED");
        }
    }

    private ServerSearchAuditEvent event(
            final String indexId,
            final ServerSearchContext context,
            final ServerSearchRequest request,
            final String outcome,
            final String reasonCode,
            final Map<String, String> payload) {
        return new ServerSearchAuditEvent(
                clock.instant(),
                request.requestId(),
                request.correlationId(),
                context.session().subjectId(),
                indexId,
                "SEARCH",
                outcome,
                reasonCode,
                safePayload(payload));
    }

    private Map<String, String> auditPayload(
            final ServerSearchRequest request,
            final int returnedHitCount,
            final String hitCountKind) {
        return payload(
                "query", REDACTED_QUERY,
                "queryMode", request.mode().name(),
                "firstRankInclusive", Integer.toString(request.firstRankInclusive()),
                "maxHits", Integer.toString(request.maxHits()),
                "returnedHitCount", Integer.toString(returnedHitCount),
                "hitCountKind", hitCountKind);
    }

    private Map<String, String> safePayload(final Map<String, String> payload) {
        final LinkedHashMap<String, String> result = new LinkedHashMap<>();
        for (final Map.Entry<String, String> entry : payload.entrySet()) {
            final String key = ServerSearchValidation.requireText(entry.getKey(), "payloadKey", 64);
            final String value = ServerSearchValidation.requireUtf8Text(
                    entry.getValue(),
                    "payloadValue",
                    limits.maxAuditPayloadValueBytes());
            result.put(key, value);
        }
        return Map.copyOf(result);
    }

    private ServerSearchResponse reauthorizeLease(
            final IndexSearchLease lease,
            final IndexSearchConfigView config,
            final ServerSearchContext context,
            final ServerSearchRequest request,
            final ServerSearchResultPolicy resultPolicy,
            final CatalogIndexRecord initialRecord,
            final boolean requireDirectDelegation) {
        final SearchAuthorizationRefresh.Current currentAuthority;
        try {
            currentAuthority = authorizationRefresh.refresh(context);
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            ignoreSearchException(exception);
            return deniedAfterLease(config, context, request);
        }
        if (currentAuthority == null || requireDirectDelegation && directDelegationRequired
                && !SearchTargetAccess.maySearchPhysicalDirectly(
                        context.session(), currentAuthority.identitySnapshot(), currentAuthority.checkedAt())) {
            return deniedAfterLease(config, context, request);
        }
        if (!lease.catalogRecord().incarnationId().equals(initialRecord.incarnationId())
                || !lease.catalogRecord().security().authorization().conflictPolicy().equals(
                        initialRecord.security().authorization().conflictPolicy())
                || !reserveConflict(lease.catalogRecord(), context, request)) {
            return deniedAfterLease(config, context, request);
        }
        final ConflictContext currentConflicts;
        try {
            currentConflicts = currentConflictContext(context, currentAuthority.checkedAt());
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            ignoreSearchException(exception);
            return deniedAfterLease(config, context, request);
        }
        if (currentConflicts == null) {
            return deniedAfterLease(config, context, request);
        }
        final AuthorizationDecision searchDecision = authorize(
                lease.catalogRecord(),
                context,
                request,
                currentAuthority,
                currentConflicts,
                IndexOperation.INDEX_SEARCH);
        if (searchDecision.outcome() != AuthorizationOutcome.ALLOW) {
            return deniedAfterLease(config, context, request);
        }
        if (resultPolicy.returnMetadata()) {
            final AuthorizationDecision metadataDecision = authorize(
                    lease.catalogRecord(),
                    context,
                    request,
                    currentAuthority,
                    currentConflicts,
                    IndexOperation.INDEX_READ_METADATA);
            if (metadataDecision.outcome() != AuthorizationOutcome.ALLOW) {
                return deniedAfterLease(config, context, request);
            }
        }
        return null;
    }

    private ConflictContext currentConflictContext(final ServerSearchContext context, final java.time.Instant now) {
        if (conflictAuthority == null) {
            return context.conflictContext();
        }
        final SearchConflictAuthority.Snapshot snapshot = conflictAuthority.snapshot(
                context.browserBinding(), now, bindingValidator);
        if (context.browserBinding() != null && !snapshot.bindingValid()) {
            return null;
        }
        return new ConflictContext(snapshot.groups());
    }

    private boolean reserveConflict(
            final CatalogIndexRecord index,
            final ServerSearchContext context,
            final ServerSearchRequest request) {
        final ConflictPolicy policy = index.security().authorization().conflictPolicy();
        if (!policy.enabled()) {
            return true;
        }
        if (conflictAuthority == null) {
            return false;
        }
        try {
            final SearchConflictAuthority.Selection selection = conflictAuthority.selectAndReserve(
                    context.browserBinding(),
                    List.of(new SearchConflictAuthority.Candidate(
                            request.indexId(), policy.conflictClass(), policy.conflictGroup())),
                    context.requestedAt(),
                    bindingValidator);
            return !selection.authorityDenied() && !selection.targetIds().isEmpty();
        } catch (final IllegalArgumentException | IllegalStateException exception) {
            ignoreSearchException(exception);
            return false;
        }
    }

    private ServerSearchResponse deniedAfterLease(
            final IndexSearchConfigView config,
            final ServerSearchContext context,
            final ServerSearchRequest request) {
        if (!emitTerminalIfEnabled(config, context, request, "DENY", ServerSearchFailureReason.UNAUTHORIZED.name())) {
            return ServerSearchResponse.failed(ServerSearchFailureReason.AUDIT_FAILURE);
        }
        return ServerSearchResponse.rejected(ServerSearchFailureReason.UNAUTHORIZED);
    }

    private ServerSearchResponse openFailureAfterAuthorization(
            final ServerSearchContext context,
            final ServerSearchRequest request) {
        final boolean auditEnabled;
        try {
            auditEnabled = searchAccess.queryAuditEnabled(request.indexId());
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            ignoreSearchException(exception);
            return ServerSearchResponse.failed(ServerSearchFailureReason.AUDIT_FAILURE);
        }
        if (!auditEnabled) {
            return ServerSearchResponse.failed(ServerSearchFailureReason.KERNEL_SEARCH_FAILED);
        }
        if (!recordTerminal(
                request.indexId(),
                context,
                request,
                "FAILURE",
                ServerSearchFailureReason.KERNEL_SEARCH_FAILED.name())) {
            return ServerSearchResponse.failed(ServerSearchFailureReason.AUDIT_FAILURE);
        }
        return ServerSearchResponse.failed(ServerSearchFailureReason.KERNEL_SEARCH_FAILED);
    }

    private boolean durableAuditSinkAvailable() {
        return auditSink != null && auditSink.mode() == ServerSearchAuditSinkMode.DURABLE;
    }

    private static Map<String, String> payload(
            final String key1,
            final String value1,
            final String key2,
            final String value2,
            final String key3,
            final String value3,
            final String key4,
            final String value4,
            final String key5,
            final String value5,
            final String key6,
            final String value6) {
        final LinkedHashMap<String, String> result = new LinkedHashMap<>();
        result.put(key1, value1);
        result.put(key2, value2);
        result.put(key3, value3);
        result.put(key4, value4);
        result.put(key5, value5);
        result.put(key6, value6);
        return Map.copyOf(result);
    }

    private static void ignoreSearchException(final RuntimeException exception) {
        Objects.requireNonNull(exception, "exception");
    }
}
