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
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.resident.ResidentCandidateReference;
import org.egothor.kernel.resident.ResidentCandidateSource;
import org.egothor.kernel.resident.ResidentCandidateWindow;
import org.egothor.kernel.resident.ResidentMaterializedCandidate;
import org.egothor.server.internal.metaindex.MetaIndexSelectionService;
import org.egothor.server.internal.authorization.SearchBrowserBinding;

/**
 * Executes one selected metaindex query through bounded physical branches and a weighted merge.
 *
 * <p>The coordinator never exposes source identities or counts to its result. Every executed
 * source, including a zero-hit source, is reauthorized and checked against the exact runtime and
 * manifest generation before a page is returned. Branch tasks own their T10 leases; only detached
 * candidate evidence reaches this class. It owns a bounded worker pool and must be closed before
 * the server closes physical index runtimes.</p>
 */
public final class FederatedSearchCoordinator implements AutoCloseable {

    private static final int RESIDENT_WINDOW_LIMIT = 1_000;

    private final MetaIndexSelectionService selection;
    private final ServerSearchService localSearch;
    private final SearchAuthorizationSource authoritySource;
    private final BoundedFederatedExecutor workers;
    private final int maximumPublicWindow;
    private final Clock clock;
    private final FederatedCandidateCache<CachedEvidence> cache =
            new FederatedCandidateCache<>(new SecureRandom());

    /**
     * Creates a server-owned coordinator with explicit branch limits.
     *
     * @param selection current group and T7 selection authority
     * @param localSearch T12 local candidate and guarded materialization service
     * @param authoritySource current identity and browser-session authority
     * @param clock server clock used for admission deadlines
     * @param globalActiveLimit maximum worker threads across requests
     * @param globalQueueLimit maximum queued branches across requests
     * @param perRequestLimit maximum admitted branches for one request
     * @param maximumPublicWindow highest rank reachable through the public HTTP search contract
     */
    public FederatedSearchCoordinator(
            final MetaIndexSelectionService selection,
            final ServerSearchService localSearch,
            final SearchAuthorizationSource authoritySource,
            final Clock clock,
            final int globalActiveLimit,
            final int globalQueueLimit,
            final int perRequestLimit,
            final int maximumPublicWindow) {
        this.selection = Objects.requireNonNull(selection, "selection");
        this.localSearch = Objects.requireNonNull(localSearch, "localSearch");
        this.authoritySource = Objects.requireNonNull(authoritySource, "authoritySource");
        this.clock = Objects.requireNonNull(clock, "clock");
        if (maximumPublicWindow < 1 || maximumPublicWindow > RESIDENT_WINDOW_LIMIT) {
            throw new IllegalArgumentException("Public federated window limit is invalid.");
        }
        this.maximumPublicWindow = maximumPublicWindow;
        this.workers = new BoundedFederatedExecutor(
                globalActiveLimit, globalQueueLimit, perRequestLimit, clock);
    }

    /**
     * Executes a federated query and returns one fully authorized, detached page.
     *
     * <p>An unknown or unusable group returns {@link Status#UNAVAILABLE}; a failed selected
     * branch, stale contributor, authority change, resource rejection or expired soft deadline
     * returns {@link Status#FAILED}. In either case no partial hit is returned. The returned
     * success does not include physical source IDs, per-source counts or a total hit count.</p>
     *
     * @param query bounded public group query
     * @param context original trusted search context
     * @param deadline trusted server deadline for this request
     * @return detached page or a non-disclosing failure status
     */
    public Result search(
            final Query query,
            final ServerSearchContext context,
            final Instant deadline) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(deadline, "deadline");
        final long firstWindow = (long) query.offset() + query.limit();
        final int hardLimit = Math.min(maximumPublicWindow,
                Math.min(localSearch.limits().maxHits(),
                        Math.min(localSearch.limits().maxReturnedHits(),
                                localSearch.limits().maxWindowEndRankInclusive())));
        if (firstWindow > hardLimit || !clock.instant().isBefore(deadline)) {
            return Result.failed();
        }
        try {
            final ServerSearchRequest generic = localRequest(query, "idx-validation-only", (int) firstWindow);
            if (localSearch.validateSearchRequest(generic).status() != ServerSearchStatus.ACCEPTED) {
                return Result.failed();
            }
            final MetaIndexSelectionService.Plan plan = currentPlan(query.groupId(), context);
            if (plan == null) {
                return Result.unavailable();
            }
            return executeSelected(query, context, deadline, plan, firstWindow, hardLimit);
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            return Result.failed();
        }
    }

    private Result executeSelected(
            final Query query,
            final ServerSearchContext context,
            final Instant deadline,
            final MetaIndexSelectionService.Plan plan,
            final long firstWindow,
            final int hardLimit) {
        try {
            final int retainedTopW = (int) Math.min(firstWindow * plan.prefetchPages(), hardLimit);
            final WeightedFederatedMerge merge = new WeightedFederatedMerge(
                    query.offset(), query.limit(), retainedTopW, hardLimit);
            final ArrayList<Contributor> contributors = new ArrayList<>(plan.members().size());
            final boolean complete = workers.consume(plan.members(), deadline,
                    member -> localSearch.searchCandidates(
                            localRequest(query, member.physical().indexId(), retainedTopW),
                            context, member.physical()),
                    (member, executed) -> {
                        final ResidentCandidateWindow window = executed.window();
                        merge.offerMember(member.physical().indexId(), member.weight(),
                                new ResidentBatch(window));
                        contributors.add(new Contributor(member, window.source(),
                                window.manifestGeneration(), executed.postcommitAuditFailed()));
                    });
            if (!complete) {
                return Result.failed();
            }
            if (!samePlan(plan, context)) {
                return Result.failed();
            }
            final WeightedFederatedMerge.RankedWindow ranked = merge.finish();
            final Hit[] page = new Hit[ranked.pageSize()];
            boolean auditWarning = false;
            for (final Contributor contributor : contributors) {
                auditWarning |= contributor.postcommitAuditFailed();
                if (!materializeContributor(query, context, contributor, ranked, page, retainedTopW)) {
                    return Result.failed();
                }
                if (!clock.instant().isBefore(deadline)) {
                    return Result.failed();
                }
            }
            if (!samePlan(plan, context)) {
                return Result.failed();
            }
            for (final Contributor contributor : contributors) {
                if (localSearch.materializeCandidatePage(
                        localRequest(query, contributor.member().physical().indexId(), retainedTopW),
                        context, contributor.member().physical(), contributor.source(),
                        contributor.manifestGeneration(), List.of(), false).isEmpty()) {
                    return Result.failed();
                }
            }
            if (!clock.instant().isBefore(deadline)
                    || !samePlan(plan, context)) {
                return Result.failed();
            }
            return new Result(Status.SUCCESS, query.groupId(), plan.label(),
                    List.copyOf(Arrays.asList(page)), auditWarning,
                    new Proof(query, plan, List.copyOf(contributors), retainedTopW,
                            context.session().sessionId(), context.browserBinding(), ranked, null));
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            return Result.failed();
        }
    }

    /**
     * Admits detached candidate evidence for one stable browser session when the entry fits all
     * cache byte and lifetime limits. The returned token contains no source, query or group data.
     *
     * @param result completed first page from this coordinator
     * @param context trusted original request context
     * @return opaque token, or empty when admission is refused
     */
    public Optional<String> admitCache(final Result result, final ServerSearchContext context) {
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(context, "context");
        final Proof proof = result.proof;
        final SearchBrowserBinding binding = context.browserBinding();
        if (result.status != Status.SUCCESS || proof == null || binding == null
                || proof.query().offset() != 0
                || !proof.sessionId().equals(context.session().sessionId())) {
            return Optional.empty();
        }
        final CachedEvidence evidence = detachedEvidence(proof);
        final long estimated = estimatedBytes(evidence);
        if (estimated > FederatedCandidateCache.MAX_ENTRY_BYTES) {
            return Optional.empty();
        }
        return cache.admit(binding, evidence, (int) estimated, clock.instant());
    }

    private CachedEvidence detachedEvidence(final Proof proof) {
        final MetaIndexSelectionService.CompactPlan compact = selection.compact(proof.plan());
        final ArrayList<CachedContributor> sources = new ArrayList<>(proof.contributors().size());
        for (final Contributor contributor : proof.contributors()) {
            sources.add(new CachedContributor(contributor.member().physical().indexId(),
                    contributor.source(), contributor.manifestGeneration(),
                    contributor.postcommitAuditFailed()));
        }
        return new CachedEvidence(proof.query(), compact, proof.ranked(),
                List.copyOf(sources), proof.retainedTopW());
    }

    private static long estimatedBytes(final CachedEvidence evidence) {
        return 4096L
                + 4L * evidence.query().text().getBytes(StandardCharsets.UTF_8).length
                + 4L * (evidence.query().groupId().length()
                        + (evidence.query().defaultField() == null
                                ? 0 : evidence.query().defaultField().length()))
                + 1024L * evidence.plan().members().size()
                + 160L * evidence.sources().size()
                + 128L * evidence.retainedTopW();
    }

    /**
     * Materializes a page from a browser-bound unresolved candidate window after current
     * authorization, catalog and exact source-generation revalidation.
     *
     * @param token opaque server-issued window token
     * @param query same group/query/field and a requested bounded page
     * @param context current trusted browser request context
     * @param deadline trusted request deadline
     * @return authorized page or {@link Status#STALE} without a partial result
     */
    public Result searchCached(
            final String token,
            final Query query,
            final ServerSearchContext context,
            final Instant deadline) {
        Objects.requireNonNull(token, "token");
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(deadline, "deadline");
        final SearchBrowserBinding binding = context.browserBinding();
        if (binding == null || !clock.instant().isBefore(deadline)) {
            return Result.stale();
        }
        final CachedEvidence evidence = cache.lookup(token, binding, clock.instant()).orElse(null);
        if (evidence == null || !evidence.query().groupId().equals(query.groupId())
                || !evidence.query().text().equals(query.text())
                || !Objects.equals(evidence.query().defaultField(), query.defaultField())) {
            return Result.stale();
        }
        if ((long) query.offset() + query.limit() > evidence.retainedTopW()) {
            try {
                return expandCached(token, query, context, deadline, binding, evidence);
            } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                    | SecurityException exception) {
                cache.invalidateToken(token, binding);
                return Result.stale();
            }
        }
        try {
            final MetaIndexSelectionService.Context current = currentContext(context);
            final MetaIndexSelectionService.Plan plan = current == null
                    ? null : selection.restore(evidence.plan(), current);
            if (plan == null) {
                cache.invalidateToken(token, binding);
                return Result.stale();
            }
            final WeightedFederatedMerge.RankedWindow pageWindow =
                    evidence.ranked().pageAt(query.offset(), query.limit());
            final Hit[] page = new Hit[pageWindow.pageSize()];
            final ArrayList<Contributor> contributors = new ArrayList<>(plan.members().size());
            boolean auditWarning = false;
            for (final MetaIndexSelectionService.SelectedMember member : plan.members()) {
                final CachedContributor stored = cachedContributor(evidence.sources(),
                        member.physical().indexId());
                if (stored == null) {
                    cache.invalidateToken(token, binding);
                    return Result.stale();
                }
                final Contributor contributor = restoreContributor(member, stored);
                contributors.add(contributor);
                auditWarning |= contributor.postcommitAuditFailed();
                if (!materializeContributor(query, context, contributor, pageWindow, page,
                        evidence.retainedTopW()) || !clock.instant().isBefore(deadline)) {
                    cache.invalidateToken(token, binding);
                    return Result.stale();
                }
            }
            if (!samePlan(plan, context) || !cache.current(token, binding, clock.instant())) {
                return Result.stale();
            }
            return new Result(Status.SUCCESS, query.groupId(), plan.label(),
                    List.copyOf(Arrays.asList(page)), auditWarning,
                    new Proof(query, plan, List.copyOf(contributors), evidence.retainedTopW(),
                            context.session().sessionId(), binding, pageWindow, token));
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            cache.invalidateToken(token, binding);
            return Result.stale();
        }
    }

    private Result expandCached(
            final String token,
            final Query query,
            final ServerSearchContext context,
            final Instant deadline,
            final SearchBrowserBinding binding,
            final CachedEvidence prior) {
        final long firstWindow = (long) query.offset() + query.limit();
        final int hardLimit = Math.min(maximumPublicWindow,
                Math.min(localSearch.limits().maxHits(),
                        Math.min(localSearch.limits().maxReturnedHits(),
                                localSearch.limits().maxWindowEndRankInclusive())));
        if (firstWindow > hardLimit || localSearch.validateSearchRequest(
                localRequest(query, "idx-validation-only", (int) firstWindow)).status()
                != ServerSearchStatus.ACCEPTED) {
            return Result.stale();
        }
        final MetaIndexSelectionService.Context current = currentContext(context);
        final MetaIndexSelectionService.Plan selected = current == null
                ? null : selection.restore(prior.plan(), current);
        if (selected == null) {
            cache.invalidateToken(token, binding);
            return Result.stale();
        }
        for (final MetaIndexSelectionService.SelectedMember member : selected.members()) {
            final CachedContributor source = cachedContributor(prior.sources(),
                    member.physical().indexId());
            if (source == null || localSearch.materializeCandidatePage(
                    localRequest(query, member.physical().indexId(), prior.retainedTopW()),
                    context, member.physical(), source.source(), source.manifestGeneration(),
                    List.of(), false).isEmpty()) {
                cache.invalidateToken(token, binding);
                return Result.stale();
            }
        }
        final Result expanded = executeSelected(
                query, context, deadline, selected, firstWindow, hardLimit);
        if (expanded.status != Status.SUCCESS || expanded.proof == null
                || !selection.compact(expanded.proof.plan()).equals(prior.plan())
                || expanded.proof.contributors().size() != prior.sources().size()) {
            cache.invalidateToken(token, binding);
            return Result.stale();
        }
        for (final Contributor contributor : expanded.proof.contributors()) {
            final CachedContributor original = cachedContributor(prior.sources(),
                    contributor.member().physical().indexId());
            if (original == null || !original.source().equals(contributor.source())
                    || original.manifestGeneration() != contributor.manifestGeneration()) {
                cache.invalidateToken(token, binding);
                return Result.stale();
            }
        }
        final CachedEvidence next = detachedEvidence(expanded.proof);
        final long estimated = estimatedBytes(next);
        if (estimated > FederatedCandidateCache.MAX_ENTRY_BYTES) {
            cache.invalidateToken(token, binding);
            return Result.stale();
        }
        final String replacement = cache.replace(token, binding, next, (int) estimated,
                clock.instant()).orElse(null);
        if (replacement == null) {
            return Result.stale();
        }
        final Proof newProof = new Proof(query, expanded.proof.plan(),
                expanded.proof.contributors(), expanded.proof.retainedTopW(),
                context.session().sessionId(), binding, expanded.proof.ranked(), replacement);
        return new Result(Status.SUCCESS, expanded.groupId, expanded.label, expanded.hits,
                expanded.postcommitAuditFailed, newProof);
    }

    /**
     * Invalidates a browser-bound token after a failed response or session revocation.
     *
     * @param token opaque token to remove
     * @param binding trusted browser binding that owns the token
     */
    public void invalidateCache(final String token, final SearchBrowserBinding binding) {
        cache.invalidateToken(token, binding);
    }

    /**
     * Removes all cached candidate evidence belonging to a revoked browser session.
     *
     * @param binding trusted session binding being invalidated
     */
    public void invalidateBrowserCache(final SearchBrowserBinding binding) {
        cache.invalidateBinding(binding);
    }

    private static CachedContributor cachedContributor(
            final List<CachedContributor> sources,
            final String indexId) {
        for (final CachedContributor source : sources) {
            if (source.indexId().equals(indexId)) {
                return source;
            }
        }
        return null;
    }

    private static Contributor restoreContributor(
            final MetaIndexSelectionService.SelectedMember member,
            final CachedContributor stored) {
        return new Contributor(member, stored.source(), stored.manifestGeneration(),
                stored.postcommitAuditFailed());
    }

    /**
     * Rechecks a completed page after HTTP projection and immediately before transport release.
     *
     * <p>The check is read-only with respect to group membership and revalidates every executed
     * source's current T7 authority, physical instance and manifest generation. The returned
     * success is the disclosure decision point; subsequent revocation can race network delivery
     * because the independent authority stores have no shared transaction.</p>
     *
     * @param result completed detached page from this coordinator
     * @param context original authenticated search context
     * @param deadline trusted request deadline
     * @return whether the entire buffered page may still be released
     */
    public boolean verifyForDisclosure(
            final Result result,
            final ServerSearchContext context,
            final Instant deadline) {
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(deadline, "deadline");
        final Proof proof = result.proof;
        if (result.status != Status.SUCCESS || proof == null
                || !proof.sessionId().equals(context.session().sessionId())
                || !Objects.equals(proof.browserBinding(), context.browserBinding())
                || proof.cacheToken() != null && (context.browserBinding() == null
                        || !cache.current(proof.cacheToken(), context.browserBinding(), clock.instant()))
                || !clock.instant().isBefore(deadline)) {
            return false;
        }
        try {
            if (!samePlan(proof.plan(), context)) {
                return false;
            }
            for (final Contributor contributor : proof.contributors()) {
                if (localSearch.materializeCandidatePage(
                        localRequest(proof.query(), contributor.member().physical().indexId(),
                                proof.retainedTopW()),
                        context, contributor.member().physical(), contributor.source(),
                        contributor.manifestGeneration(), List.of(), false).isEmpty()) {
                    return false;
                }
            }
            return clock.instant().isBefore(deadline) && samePlan(proof.plan(), context)
                    && (proof.cacheToken() == null || cache.current(
                            proof.cacheToken(), context.browserBinding(), clock.instant()));
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            return false;
        }
    }

    private boolean materializeContributor(
            final Query query,
            final ServerSearchContext context,
            final Contributor contributor,
            final WeightedFederatedMerge.RankedWindow ranked,
            final Hit[] page,
            final int retainedTopW) {
        final String indexId = contributor.member().physical().indexId();
        final ArrayList<ResidentCandidateReference> references = new ArrayList<>();
        final ArrayList<Integer> positions = new ArrayList<>();
        final int end = ranked.pageStart() + ranked.pageSize();
        for (int position = ranked.pageStart(); position < end; position++) {
            if (indexId.equals(ranked.sourceId(position))) {
                references.add(new ResidentCandidateReference(
                        contributor.source(), ranked.manifestGeneration(position),
                        ranked.barrelOrder(position), ranked.barrelId(position),
                        ranked.barrelGeneration(position), ranked.localDocId(position)));
                positions.add(position);
            }
        }
        final Optional<List<ResidentMaterializedCandidate>> materialized =
                localSearch.materializeCandidatePage(
                        localRequest(query, indexId, retainedTopW), context,
                        contributor.member().physical(), contributor.source(),
                        contributor.manifestGeneration(), references,
                        contributor.member().metadataAllowed());
        if (materialized.isEmpty() || materialized.get().size() != positions.size()) {
            return false;
        }
        for (int item = 0; item < positions.size(); item++) {
            final int position = positions.get(item);
            final ResidentMaterializedCandidate payload = materialized.get().get(item);
            page[position - ranked.pageStart()] = new Hit(ranked.globalRank(position),
                    ranked.weightedScore(position), payload.documentKeyPresent(),
                    payload.documentKey(), payload.metadata());
        }
        return true;
    }

    private MetaIndexSelectionService.Plan currentPlan(
            final String groupId,
            final ServerSearchContext context) {
        final MetaIndexSelectionService.Context current = currentContext(context);
        return current == null ? null : selection.select(groupId, current);
    }

    private MetaIndexSelectionService.Context currentContext(final ServerSearchContext context) {
        final SearchAuthorizationRefresh.Current current = authoritySource.refresh(context);
        if (current == null) {
            return null;
        }
        return new MetaIndexSelectionService.Context(
                context.session(), current.identitySnapshot(), context.authenticationContext(),
                context.browserBinding(), current.checkedAt());
    }

    private boolean samePlan(
            final MetaIndexSelectionService.Plan initial,
            final ServerSearchContext context) {
        final MetaIndexSelectionService.Context current = currentContext(context);
        return current != null && selection.revalidate(initial, current);
    }

    private static ServerSearchRequest localRequest(
            final Query query,
            final String indexId,
            final int retainedTopW) {
        return ServerSearchRequest.queryString(indexId, query.requestId(), query.correlationId(),
                query.text(), query.defaultField(), 1, retainedTopW, null);
    }

    @Override
    public void close() {
        workers.close();
        cache.clear();
    }

    /**
     * One public metaindex query without client-supplied member identities or weights.
     *
     * @param groupId named group ID
     * @param text original query string
     * @param defaultField optional default field
     * @param offset zero-based global offset
     * @param limit displayed page size
     * @param requestId trusted request audit ID
     * @param correlationId trusted correlation ID
     */
    public record Query(
            String groupId,
            String text,
            String defaultField,
            int offset,
            int limit,
            String requestId,
            String correlationId) {

        /** Creates a structurally valid bounded query request. */
        public Query {
            groupId = Objects.requireNonNull(groupId, "groupId");
            text = Objects.requireNonNull(text, "text");
            requestId = Objects.requireNonNull(requestId, "requestId");
            correlationId = Objects.requireNonNull(correlationId, "correlationId");
            if (groupId.isBlank() || offset < 0 || limit < 1) {
                throw new IllegalArgumentException("Federated query window is invalid.");
            }
        }

        @Override
        public String toString() {
            return "Query[groupId=" + groupId + ",text=<redacted-query>,offset=" + offset
                    + ",limit=" + limit + ']';
        }
    }

    /** Public outcome category without member-specific diagnostics. */
    public enum Status {
        /** The complete authorized page is available. */
        SUCCESS,
        /** The group is unknown or has no eligible member. */
        UNAVAILABLE,
        /** A selected query, authority check, resource or deadline failed. */
        FAILED,
        /** A browser-bound cached window is missing or no longer authoritatively valid. */
        STALE
    }

    /**
     * Detached page with private contributor evidence for a final HTTP disclosure check.
     *
     * <p>Public accessors reveal only the group and authorized displayed hits. The internal proof
     * contains physical provenance and is never serialized or returned to the browser. Instances
     * are immutable and thread-safe and hold no live reader, lease or kernel reference.</p>
     */
    public static final class Result {

        private final Status status;
        private final String groupId;
        private final String label;
        private final List<Hit> hits;
        private final boolean postcommitAuditFailed;
        private final Proof proof;

        Result(
                final Status status,
                final String groupId,
                final String label,
                final List<Hit> hits,
                final boolean postcommitAuditFailed) {
            this(status, groupId, label, hits, postcommitAuditFailed, null);
        }

        private Result(
                final Status status,
                final String groupId,
                final String label,
                final List<Hit> hits,
                final boolean postcommitAuditFailed,
                final Proof proof) {
            this.status = Objects.requireNonNull(status, "status");
            this.groupId = groupId;
            this.label = label;
            this.hits = List.copyOf(Objects.requireNonNull(hits, "hits"));
            this.postcommitAuditFailed = postcommitAuditFailed;
            this.proof = proof;
        }

        /**
         * Returns the public outcome category without member-specific diagnostics.
         *
         * @return public outcome category
         */
        public Status status() {
            return status;
        }

        /**
         * Returns the requested group identifier on success.
         *
         * @return public group ID on success, otherwise {@code null}
         */
        public String groupId() {
            return groupId;
        }

        /**
         * Returns the safe public group label on success.
         *
         * @return group label on success, otherwise {@code null}
         */
        public String label() {
            return label;
        }

        /**
         * Returns only the authorized displayed hits without source identity or total count.
         *
         * @return immutable displayed hit list
         */
        public List<Hit> hits() {
            return hits;
        }

        /**
         * Reports an optional postcommit audit failure without identifying the affected source.
         *
         * @return whether a generic audit warning is needed
         */
        public boolean postcommitAuditFailed() {
            return postcommitAuditFailed;
        }

        /**
         * Returns the opaque browser-bound token used to obtain this cached page, when present.
         *
         * @return token for a cached page, otherwise {@code null}
         */
        public String pageToken() {
            return proof == null ? null : proof.cacheToken();
        }

        private static Result unavailable() {
            return new Result(Status.UNAVAILABLE, null, null, List.of(), false);
        }

        private static Result failed() {
            return new Result(Status.FAILED, null, null, List.of(), false);
        }

        private static Result stale() {
            return new Result(Status.STALE, null, null, List.of(), false);
        }

        @Override
        public String toString() {
            return "Result[status=" + status + ",groupId=" + groupId
                    + ",hitCount=" + hits.size() + ",hits=<redacted>]";
        }
    }

    /**
     * One authorized displayed hit with a weighted numeric score.
     *
     * @param globalRank one-based rank in the federated result
     * @param score finite weighted binary64 score
     * @param documentKeyPresent safe key-presence marker
     * @param documentKey key only when current metadata permission allows it
     * @param metadata metadata only when current metadata permission allows it
     */
    public record Hit(
            long globalRank,
            double score,
            boolean documentKeyPresent,
            DocumentKey documentKey,
            DocumentMetadata metadata) {

        /** Creates a valid detached displayed hit. */
        public Hit {
            if (globalRank < 1L || !Double.isFinite(score)) {
                throw new IllegalArgumentException("Federated displayed hit is invalid.");
            }
        }

        @Override
        public String toString() {
            return "Hit[globalRank=" + globalRank + ",score=" + score + ",payload=<redacted>]";
        }
    }

    private record Contributor(
            MetaIndexSelectionService.SelectedMember member,
            ResidentCandidateSource source,
            long manifestGeneration,
            boolean postcommitAuditFailed) {
    }

    private record Proof(
            Query query,
            MetaIndexSelectionService.Plan plan,
            List<Contributor> contributors,
            int retainedTopW,
            String sessionId,
            SearchBrowserBinding browserBinding,
            WeightedFederatedMerge.RankedWindow ranked,
            String cacheToken) {
    }

    private record CachedContributor(
            String indexId,
            ResidentCandidateSource source,
            long manifestGeneration,
            boolean postcommitAuditFailed) {
    }

    private record CachedEvidence(
            Query query,
            MetaIndexSelectionService.CompactPlan plan,
            WeightedFederatedMerge.RankedWindow ranked,
            List<CachedContributor> sources,
            int retainedTopW) {

        @Override
        public String toString() {
            return "CachedEvidence[redacted]";
        }
    }

    private record ResidentBatch(ResidentCandidateWindow window)
            implements WeightedFederatedMerge.CandidateBatch {

        @Override
        public int size() {
            return window.size();
        }

        @Override
        public long manifestGeneration() {
            return window.manifestGeneration();
        }

        @Override
        public long barrelId(final int position) {
            return window.barrelId(position);
        }

        @Override
        public int barrelOrder(final int position) {
            return window.barrelOrder(position);
        }

        @Override
        public long barrelGeneration(final int position) {
            return window.barrelGeneration(position);
        }

        @Override
        public int localDocId(final int position) {
            return window.localDocId(position);
        }

        @Override
        public double score(final int position) {
            return window.score(position);
        }
    }
}
