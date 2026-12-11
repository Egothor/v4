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

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.search.FederatedSearchCoordinator;
import org.egothor.server.internal.search.ServerSearchContext;
import org.egothor.server.internal.search.ServerSearchLimits;
import org.egothor.server.internal.search.ServerSearchAuditEvent;
import org.egothor.server.internal.search.ServerSearchAuditSink;
import org.egothor.server.internal.search.ServerSearchAuditSinkMode;

/**
 * Strict, bounded HTTP adaptation of the read-only federated search coordinator.
 *
 * <p>The client supplies only a named group, query and global page window. No physical member,
 * weight, ACL or document-server token can enter this route. The entire JSON response is buffered
 * and byte-bounded before publication; an error releases no partial hit or source identity.</p>
 */
final class MetaIndexSearchHttpFacade {

    private static final int MAX_RESPONSE_BYTES = 256 * 1_024;

    private final FederatedSearchCoordinator coordinator;
    private final HttpTransportLimits httpLimits;
    private final ServerSearchLimits searchLimits;
    private final Clock clock;
    private final ServerSearchAuditSink auditSink;

    MetaIndexSearchHttpFacade(
            final FederatedSearchCoordinator coordinator,
            final HttpTransportLimits httpLimits,
            final ServerSearchLimits searchLimits,
            final Clock clock,
            final ServerSearchAuditSink auditSink) {
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.httpLimits = Objects.requireNonNull(httpLimits, "httpLimits");
        this.searchLimits = Objects.requireNonNull(searchLimits, "searchLimits");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
    }

    HttpTransportResponse search(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final String body,
            final HttpRequestDeadline deadline) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        for (final String key : object.keySet()) {
            if (!"metaIndexId".equals(key) && !"query".equals(key)
                    && !"defaultField".equals(key) && !"offset".equals(key)
                    && !"limit".equals(key) && !"pageToken".equals(key)) {
                throw new IllegalArgumentException("Federated search request contains an unsupported field.");
            }
        }
        final String groupId = HttpTransportJson.requireString(object, "metaIndexId", 64);
        final HttpSearchRequest page;
        try {
            page = HttpSearchRequest.parse(object, httpLimits, searchLimits);
        } catch (final HttpSearchRequest.SearchWindowValidationException exception) {
            return HttpTransportRouter.error(422, "SEARCH_WINDOW_INVALID",
                    "Search result window is outside the supported bounds.", identity, false);
        }
        if (page.query().getBytes(StandardCharsets.UTF_8).length > httpLimits.maxQueryBytes()
                || (long) page.offset() + page.limit() > httpLimits.maxSearchHits()
                || (long) page.offset() + 1L > httpLimits.maxSearchFirstRankInclusive()) {
            return HttpTransportRouter.error(422, "SEARCH_WINDOW_INVALID",
                    "Search result window is outside the supported bounds.", identity, false);
        }
        if (auditSink.mode() != ServerSearchAuditSinkMode.DURABLE) {
            return tooLarge(identity);
        }
        audit(session, identity, groupId, "SUCCESS", "PRECOMMIT");
        final String requestedToken = object.containsKey("pageToken")
                ? HttpTransportJson.requireString(object, "pageToken", 64) : null;
        final ServerSearchContext context = new ServerSearchContext(
                session, snapshot, identity.authenticationContext(), ConflictContext.empty(),
                clock.instant(), identity.browserBinding());
        final FederatedSearchCoordinator.Query query = new FederatedSearchCoordinator.Query(
                groupId, page.query(), page.defaultField(), page.offset(), page.limit(),
                identity.requestId(), identity.correlationId());
        final FederatedSearchCoordinator.Result result = requestedToken == null
                ? coordinator.search(query, context, deadline.deadline())
                : coordinator.searchCached(requestedToken, query, context, deadline.deadline());
        if (result.status() == FederatedSearchCoordinator.Status.STALE) {
            audit(session, identity, groupId, "DENY", "STALE_WINDOW");
            return HttpTransportRouter.error(409, "STALE_SEARCH_WINDOW",
                    "Search window is no longer available.", identity, false);
        }
        if (result.status() == FederatedSearchCoordinator.Status.UNAVAILABLE) {
            audit(session, identity, groupId, "DENY", "UNAVAILABLE");
            return HttpTransportRouter.error(404, "META_INDEX_UNAVAILABLE",
                    "Search target is unavailable.", identity, false);
        }
        if (result.status() != FederatedSearchCoordinator.Status.SUCCESS) {
            audit(session, identity, groupId, "FAILURE", "EXECUTION_FAILED");
            return HttpTransportRouter.error(500, "SEARCH_FAILED",
                    "Search did not complete.", identity, true);
        }
        final StringBuilder hitsJson = new StringBuilder(128 + result.hits().size() * 128);
        try {
            for (int position = 0; position < result.hits().size(); position++) {
                if (position > 0) {
                    hitsJson.append(',');
                }
                final FederatedSearchCoordinator.Hit hit = result.hits().get(position);
                hitsJson.append("{\"rank\":").append(hit.globalRank())
                        .append(",\"score\":").append(hit.score())
                        .append(",\"fallbackText\":")
                        .append(HttpTransportJson.quote("Result " + hit.globalRank()));
                if (hit.documentKeyPresent()) {
                    hitsJson.append(",\"documentKeyMarker\":\"DOCUMENT_KEY_PRESENT\"");
                }
                hitsJson.append(",\"displayMetadata\":")
                        .append(hit.metadata() == null
                                ? HttpSearchDisplayProjection.DisplayMetadata.stateOnly(
                                        HttpSearchDisplayProjection.DisplayMetadataState.NOT_RETURNED).toJson()
                                : HttpSearchDisplayProjection.project(hit.metadata()).toJson())
                        .append('}');
                if (hitsJson.length() > MAX_RESPONSE_BYTES - 1_024) {
                    return failed(session, identity, groupId, "RESPONSE_LIMIT");
                }
            }
        } catch (final IllegalArgumentException exception) {
            return failed(session, identity, groupId, "PROJECTION_FAILED");
        }
        if (hitsJson.toString().getBytes(StandardCharsets.UTF_8).length > MAX_RESPONSE_BYTES - 1_024) {
            return failed(session, identity, groupId, "RESPONSE_LIMIT");
        }
        if (deadline.expired(clock)
                || !coordinator.verifyForDisclosure(result, context, deadline.deadline())) {
            audit(session, identity, groupId, "DENY", "DISCLOSURE_REJECTED");
            return tooLarge(identity);
        }
        final String pageToken = requestedToken == null
                ? coordinator.admitCache(result, context).orElse(null) : result.pageToken();
        final StringBuilder builder = new StringBuilder(512 + hitsJson.length());
        builder.append("{\"requestId\":").append(HttpTransportJson.quote(identity.requestId()))
                .append(",\"correlationId\":").append(HttpTransportJson.quote(identity.correlationId()))
                .append(",\"metaIndexId\":").append(HttpTransportJson.quote(result.groupId()))
                .append(",\"label\":").append(HttpTransportJson.quote(result.label()))
                .append(",\"offset\":").append(page.offset())
                .append(",\"limit\":").append(page.limit())
                .append(",\"returnedCount\":").append(result.hits().size())
                .append(",\"totalCountDisclosure\":\"NOT_DISCLOSED\",\"paginationMode\":")
                .append(HttpTransportJson.quote(pageToken == null ? "INDEPENDENT" : "CACHED"));
        if (pageToken != null) {
            builder.append(",\"pageToken\":").append(HttpTransportJson.quote(pageToken));
        }
        builder.append(",\"postcommitAuditWarning\":");
        final int warningStart = builder.length();
        builder.append(result.postcommitAuditFailed()).append(",\"hits\":[")
                .append(hitsJson).append("]}");
        if (builder.toString().getBytes(StandardCharsets.UTF_8).length > MAX_RESPONSE_BYTES) {
            invalidate(pageToken, context);
            return failed(session, identity, groupId, "RESPONSE_LIMIT");
        }
        final boolean postcommitAuditFailed = !postcommitAudit(session, identity, groupId);
        if (postcommitAuditFailed && !result.postcommitAuditFailed()) {
            builder.replace(warningStart, warningStart + "false".length(), "true");
        }
        if (deadline.expired(clock)
                || !coordinator.verifyForDisclosure(result, context, deadline.deadline())) {
            invalidate(pageToken, context);
            audit(session, identity, groupId, "DENY", "DISCLOSURE_REJECTED");
            return tooLarge(identity);
        }
        return HttpTransportResponse.json(200, builder.toString());
    }

    private void invalidate(final String token, final ServerSearchContext context) {
        if (token != null && context.browserBinding() != null) {
            coordinator.invalidateCache(token, context.browserBinding());
        }
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    // The audit sink is an injected boundary; any runtime append failure is a non-disclosing warning.
    private boolean postcommitAudit(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String groupId) {
        try {
            audit(session, identity, groupId, "SUCCESS", "COMMITTED");
            return true;
        } catch (final RuntimeException exception) {
            return false;
        }
    }

    private HttpTransportResponse failed(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String groupId,
            final String reason) {
        audit(session, identity, groupId, "FAILURE", reason);
        return tooLarge(identity);
    }

    private void audit(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String groupId,
            final String outcome,
            final String reason) {
        auditSink.record(new ServerSearchAuditEvent(clock.instant(), identity.requestId(),
                identity.correlationId(), session.subjectId(), groupId,
                "META_INDEX_SEARCH", outcome, reason, Map.of()));
    }

    private static HttpTransportResponse tooLarge(final HttpRequestIdentity identity) {
        return HttpTransportRouter.error(500, "SEARCH_FAILED",
                "Search did not complete.", identity, true);
    }
}
