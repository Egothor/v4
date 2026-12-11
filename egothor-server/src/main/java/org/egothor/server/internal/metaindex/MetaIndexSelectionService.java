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

package org.egothor.server.internal.metaindex;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.AuthorizationDecision;
import org.egothor.server.internal.authorization.AuthorizationRequest;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IndexOperation;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogMetaIndexMember;
import org.egothor.server.internal.catalog.CatalogMetaIndexRecord;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.catalog.IndexCatalogRegistry.SearchCatalogSnapshot;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;

/**
 * Selects authorized physical members of one named search group from a coherent catalog generation.
 *
 * <p>Discovery reads the shared Chinese Wall authority without reserving it or opening a kernel.
 * Execution reserves the complete independently authorized set atomically before any data-plane
 * operation. The returned plan is internal control-plane evidence only; M05 must reauthorize every
 * selected member against its actual lease and again before disclosure.</p>
 */
public final class MetaIndexSelectionService {

    private final IndexCatalogRegistry registry;
    private final IndexAuthorizationService authorization;
    private final SearchConflictAuthority conflicts;
    private final SearchConflictAuthority.BindingValidator bindingValidator;
    private final Predicate<String> runtimeOpen;

    /**
     * Creates a selection service using the server's shared browser conflict authority.
     *
     * @param registry validated catalog registry
     * @param authorization T7 evaluator
     * @param conflicts shared conflict authority
     * @param bindingValidator live browser-session validator
     * @param runtimeOpen process-local index handle check used for target discovery
     */
    public MetaIndexSelectionService(
            final IndexCatalogRegistry registry,
            final IndexAuthorizationService authorization,
            final SearchConflictAuthority conflicts,
            final SearchConflictAuthority.BindingValidator bindingValidator,
            final Predicate<String> runtimeOpen) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.authorization = Objects.requireNonNull(authorization, "authorization");
        this.conflicts = Objects.requireNonNull(conflicts, "conflicts");
        this.bindingValidator = Objects.requireNonNull(bindingValidator, "bindingValidator");
        this.runtimeOpen = Objects.requireNonNull(runtimeOpen, "runtimeOpen");
    }

    /**
     * Lists only safe, currently usable targets without reserving a conflict group.
     *
     * @param context trusted request context
     * @return detached target labels; group member identities and weights are omitted
     */
    public List<SearchTarget> discover(final Context context) {
        Objects.requireNonNull(context, "context");
        if (!SearchTargetAccess.currentSessionPermissionsMatch(
                context.session(), context.identitySnapshot(), context.requestedAt())) {
            return List.of();
        }
        final SearchConflictAuthority.Snapshot conflictsBefore = snapshot(context);
        if (!bindingUsable(context, conflictsBefore)) {
            return List.of();
        }
        final SearchCatalogSnapshot catalog = registry.searchSnapshot();
        final Map<String, CatalogIndexRecord> physicalById = physicalLookup(catalog);
        final ArrayList<SearchTarget> targets = new ArrayList<>();
        for (final CatalogMetaIndexRecord group : catalog.metaIndexes()) {
            final List<SelectedMember> eligible = eligible(group, physicalById, context, conflictsBefore, false);
            if (!eligible.isEmpty()
                    && eligible.stream().allMatch(member -> runtimeOpen.test(member.physical().indexId()))) {
                targets.add(new SearchTarget("META_INDEX", group.metaIndexId(), group.displayName()));
            }
        }
        if (SearchTargetAccess.maySearchPhysicalDirectly(
                context.session(), context.identitySnapshot(), context.requestedAt())) {
            for (final CatalogIndexRecord physical : catalog.indexes()) {
                if (allowed(physical, context, conflictsBefore, IndexOperation.INDEX_SEARCH)
                        && visibleConflict(physical, conflictsBefore)
                        && runtimeOpen.test(physical.indexId())) {
                    targets.add(new SearchTarget("PHYSICAL_INDEX", physical.indexId(), physical.displayName()));
                }
            }
        }
        final SearchConflictAuthority.Snapshot conflictsAfter = snapshot(context);
        if (!bindingUsable(context, conflictsAfter) || conflictsAfter.revision() != conflictsBefore.revision()) {
            return List.of();
        }
        return List.copyOf(targets);
    }

    /**
     * Selects one group and atomically reserves all newly chosen conflict assignments.
     *
     * @param groupId requested group machine ID
     * @param context trusted request context
     * @return a detached internal plan, or {@code null} for unknown or unusable groups
     */
    public Plan select(final String groupId, final Context context) {
        Objects.requireNonNull(groupId, "groupId");
        Objects.requireNonNull(context, "context");
        if (!SearchTargetAccess.currentSessionPermissionsMatch(
                context.session(), context.identitySnapshot(), context.requestedAt())) {
            return null;
        }
        final SearchConflictAuthority.Snapshot before = snapshot(context);
        if (!bindingUsable(context, before)) {
            return null;
        }
        final SearchCatalogSnapshot catalog = registry.searchSnapshot();
        CatalogMetaIndexRecord group = null;
        for (final CatalogMetaIndexRecord candidate : catalog.metaIndexes()) {
            if (candidate.metaIndexId().equals(groupId)) {
                group = candidate;
                break;
            }
        }
        if (group == null) {
            return null;
        }
        final List<SelectedMember> eligible = eligible(
                group, physicalLookup(catalog), context, before, true);
        if (eligible.isEmpty()) {
            return null;
        }
        final ArrayList<SearchConflictAuthority.Candidate> candidates = new ArrayList<>(eligible.size());
        for (final SelectedMember member : eligible) {
            final ConflictPolicy policy = member.physical().security().authorization().conflictPolicy();
            candidates.add(new SearchConflictAuthority.Candidate(member.physical().indexId(),
                    policy.enabled() ? policy.conflictClass() : null,
                    policy.enabled() ? policy.conflictGroup() : null));
        }
        final SearchConflictAuthority.Selection reserved = conflicts.selectAndReserve(
                context.browserBinding(), candidates, context.requestedAt(), bindingValidator);
        if (reserved.targetIds().isEmpty()) {
            return null;
        }
        final SearchConflictAuthority.Snapshot after = snapshot(context);
        if (!bindingUsable(context, after)) {
            return null;
        }
        final ArrayList<SelectedMember> selected = new ArrayList<>(reserved.targetIds().size());
        for (final SelectedMember member : eligible) {
            if (reserved.targetIds().contains(member.physical().indexId())) {
                if (!allowed(member.physical(), context, after, IndexOperation.INDEX_SEARCH)) {
                    return null;
                }
                final boolean metadata = allowed(member.physical(), context, after,
                        IndexOperation.INDEX_READ_METADATA);
                selected.add(new SelectedMember(member.physical(), member.weight(), metadata));
            }
        }
        return selected.isEmpty() ? null : new Plan(
                group.metaIndexId(), group.incarnationId(), group.revision(), group.prefetchPages(),
                group.displayName(), catalog.sequence(), after.revision(), selected);
    }

    /**
     * Rechecks one previously selected plan without reserving any newly eligible conflict group.
     *
     * <p>Changes to selected members, their physical records, weights, metadata rights, group
     * identity or public label invalidate the plan. Edits affecting only hidden ineligible members
     * do not. This read-only operation cannot establish a Chinese Wall assignment for a source
     * that was not executed in the original plan.</p>
     *
     * @param plan previously selected and reserved execution plan
     * @param context refreshed trusted request context
     * @return whether the same effective selected plan remains authorized
     */
    public boolean revalidate(final Plan plan, final Context context) {
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(context, "context");
        if (!SearchTargetAccess.currentSessionPermissionsMatch(
                context.session(), context.identitySnapshot(), context.requestedAt())) {
            return false;
        }
        final SearchConflictAuthority.Snapshot before = snapshot(context);
        if (!bindingUsable(context, before)) {
            return false;
        }
        final SearchCatalogSnapshot catalog = registry.searchSnapshot();
        CatalogMetaIndexRecord group = null;
        for (final CatalogMetaIndexRecord candidate : catalog.metaIndexes()) {
            if (candidate.metaIndexId().equals(plan.groupId())) {
                group = candidate;
                break;
            }
        }
        if (group == null || !group.incarnationId().equals(plan.groupIncarnation())
                || !group.displayName().equals(plan.label())) {
            return false;
        }
        final List<SelectedMember> eligible = eligible(
                group, physicalLookup(catalog), context, before, false);
        if (eligible.size() != plan.members().size()) {
            return false;
        }
        for (int position = 0; position < eligible.size(); position++) {
            final SelectedMember current = eligible.get(position);
            final SelectedMember initial = plan.members().get(position);
            if (!current.physical().equals(initial.physical())
                    || !current.weight().equals(initial.weight())
                    || allowed(current.physical(), context, before,
                            IndexOperation.INDEX_READ_METADATA) != initial.metadataAllowed()) {
                return false;
            }
        }
        final SearchConflictAuthority.Snapshot after = snapshot(context);
        return bindingUsable(context, after)
                && after.revision() == before.revision()
                && after.groups().equals(before.groups());
    }

    /**
     * Reduces a selected plan to bounded, canonical evidence suitable for a detached candidate cache.
     *
     * <p>Physical catalog objects are replaced by fixed-size digests of all persisted fields. The
     * returned proof contains no reader, lease, document metadata or query text.</p>
     *
     * @param plan previously selected and authorized plan
     * @return immutable compact proof of the effective selected membership
     */
    public CompactPlan compact(final Plan plan) {
        Objects.requireNonNull(plan, "plan");
        final ArrayList<CompactMember> members = new ArrayList<>(plan.members().size());
        for (final SelectedMember member : plan.members()) {
            members.add(new CompactMember(member.physical().indexId(),
                    IndexCatalogRegistry.fingerprintForSearch(member.physical()),
                    member.weight(), member.metadataAllowed()));
        }
        return new CompactPlan(plan.groupId(), plan.groupIncarnation(), plan.label(),
                plan.prefetchPages(), members);
    }

    /**
     * Reconstitutes a current plan only when every effective authorized member matches a compact
     * proof, without reserving any new Chinese Wall assignment.
     *
     * @param proof previously admitted compact plan proof
     * @param context refreshed trusted request context
     * @return current safe plan, or {@code null} if any selected authority or source changed
     */
    public Plan restore(final CompactPlan proof, final Context context) {
        Objects.requireNonNull(proof, "proof");
        Objects.requireNonNull(context, "context");
        if (!SearchTargetAccess.currentSessionPermissionsMatch(
                context.session(), context.identitySnapshot(), context.requestedAt())) {
            return null;
        }
        final SearchConflictAuthority.Snapshot before = snapshot(context);
        if (!bindingUsable(context, before)) {
            return null;
        }
        final SearchCatalogSnapshot catalog = registry.searchSnapshot();
        CatalogMetaIndexRecord group = null;
        for (final CatalogMetaIndexRecord candidate : catalog.metaIndexes()) {
            if (candidate.metaIndexId().equals(proof.groupId())) {
                group = candidate;
                break;
            }
        }
        if (group == null || !group.incarnationId().equals(proof.groupIncarnation())
                || !group.displayName().equals(proof.label())
                || group.prefetchPages() != proof.prefetchPages()) {
            return null;
        }
        final List<SelectedMember> eligible = eligible(
                group, physicalLookup(catalog), context, before, false);
        if (eligible.size() != proof.members().size()) {
            return null;
        }
        final ArrayList<SelectedMember> currentMembers = new ArrayList<>(eligible.size());
        for (int position = 0; position < eligible.size(); position++) {
            final SelectedMember current = eligible.get(position);
            final CompactMember pinned = proof.members().get(position);
            final boolean metadataAllowed = allowed(current.physical(), context, before,
                    IndexOperation.INDEX_READ_METADATA);
            if (!current.physical().indexId().equals(pinned.indexId())
                    || !IndexCatalogRegistry.fingerprintForSearch(current.physical())
                            .equals(pinned.catalogFingerprint())
                    || !current.weight().equals(pinned.weight())
                    || metadataAllowed != pinned.metadataAllowed()) {
                return null;
            }
            currentMembers.add(new SelectedMember(current.physical(), current.weight(), metadataAllowed));
        }
        final SearchConflictAuthority.Snapshot after = snapshot(context);
        if (!bindingUsable(context, after)
                || after.revision() != before.revision()
                || !after.groups().equals(before.groups())) {
            return null;
        }
        return new Plan(group.metaIndexId(), group.incarnationId(), group.revision(),
                group.prefetchPages(), group.displayName(), catalog.sequence(), after.revision(),
                currentMembers);
    }

    private List<SelectedMember> eligible(
            final CatalogMetaIndexRecord group,
            final Map<String, CatalogIndexRecord> physicalById,
            final Context context,
            final SearchConflictAuthority.Snapshot snapshot,
            final boolean forReservation) {
        final ArrayList<SelectedMember> accepted = new ArrayList<>(group.members().size());
        for (final CatalogMetaIndexMember member : group.members()) {
            final CatalogIndexRecord physical = physicalById.get(member.indexId());
            if (physical != null && physical.incarnationId().equals(member.physicalIncarnationId())
                    && allowed(physical, context, snapshot, IndexOperation.INDEX_SEARCH)) {
                accepted.add(new SelectedMember(physical, member.weight(), false));
            }
        }
        if (forReservation) {
            return List.copyOf(accepted);
        }
        final TreeMap<String, String> initial = new TreeMap<>();
        final Set<String> ambiguous = new HashSet<>();
        for (final SelectedMember member : accepted) {
            final ConflictPolicy policy = member.physical().security().authorization().conflictPolicy();
            if (policy.enabled() && !snapshot.groups().containsKey(policy.conflictClass())) {
                final String prior = initial.putIfAbsent(policy.conflictClass(), policy.conflictGroup());
                if (prior != null && !prior.equals(policy.conflictGroup())) {
                    ambiguous.add(policy.conflictClass());
                }
            }
        }
        final ArrayList<SelectedMember> visible = new ArrayList<>(accepted.size());
        for (final SelectedMember member : accepted) {
            final ConflictPolicy policy = member.physical().security().authorization().conflictPolicy();
            if (!policy.enabled() || visibleConflict(member.physical(), snapshot)
                    && !ambiguous.contains(policy.conflictClass())) {
                visible.add(member);
            }
        }
        return List.copyOf(visible);
    }

    private static Map<String, CatalogIndexRecord> physicalLookup(final SearchCatalogSnapshot catalog) {
        final TreeMap<String, CatalogIndexRecord> physicalById = new TreeMap<>();
        for (final CatalogIndexRecord physical : catalog.indexes()) {
            physicalById.put(physical.indexId(), physical);
        }
        return physicalById;
    }

    private boolean allowed(
            final CatalogIndexRecord physical,
            final Context context,
            final SearchConflictAuthority.Snapshot snapshot,
            final IndexOperation operation) {
        final AuthorizationDecision decision = authorization.authorize(new AuthorizationRequest(
                context.session(), context.identitySnapshot(), physical, operation, context.requestedAt(),
                context.authenticationContext(), null, null, false, false, null,
                new ConflictContext(snapshot.groups()), null));
        return decision.allowed();
    }

    private static boolean visibleConflict(
            final CatalogIndexRecord physical,
            final SearchConflictAuthority.Snapshot snapshot) {
        final ConflictPolicy policy = physical.security().authorization().conflictPolicy();
        if (!policy.enabled()) {
            return true;
        }
        if (!snapshot.bindingValid()) {
            return false;
        }
        final String assigned = snapshot.groups().get(policy.conflictClass());
        return assigned == null || assigned.equals(policy.conflictGroup());
    }

    private SearchConflictAuthority.Snapshot snapshot(final Context context) {
        return conflicts.snapshot(context.browserBinding(), context.requestedAt(), bindingValidator);
    }

    private static boolean bindingUsable(
            final Context context,
            final SearchConflictAuthority.Snapshot snapshot) {
        return context.browserBinding() == null || snapshot.bindingValid();
    }

    /**
     * Trusted search request context.
     *
     * @param session authenticated session
     * @param identitySnapshot current identity repository snapshot
     * @param authenticationContext trusted authentication evidence
     * @param browserBinding stable live browser identity, or null
     * @param requestedAt request decision time
     */
    public record Context(
            SubjectSession session,
            IdentityRepositorySnapshot identitySnapshot,
            AuthorizationAuthenticationContext authenticationContext,
            SearchBrowserBinding browserBinding,
            Instant requestedAt) {

        /** Creates a validated trusted context. */
        public Context {
            session = Objects.requireNonNull(session, "session");
            identitySnapshot = Objects.requireNonNull(identitySnapshot, "identitySnapshot");
            authenticationContext = Objects.requireNonNull(authenticationContext, "authenticationContext");
            requestedAt = Objects.requireNonNull(requestedAt, "requestedAt");
            if (browserBinding != null && !session.subjectId().equals(browserBinding.subjectId())) {
                throw new IllegalArgumentException("Browser binding subject does not match the session.");
            }
        }
    }

    /**
     * Safe search target projection for public discovery.
     *
     * @param kind META_INDEX or PHYSICAL_INDEX
     * @param id target machine ID
     * @param label safe display label
     */
    public record SearchTarget(String kind, String id, String label) {

        /** Creates an immutable, safe target projection. */
        public SearchTarget {
            kind = Objects.requireNonNull(kind, "kind");
            id = Objects.requireNonNull(id, "id");
            label = Objects.requireNonNull(label, "label");
        }
    }

    /**
     * One selected physical member and its internal weight/disclosure flag.
     *
     * @param physical cataloged physical index summary
     * @param weight group-local membership weight
     * @param metadataAllowed whether T7 permits metadata disclosure
     */
    public record SelectedMember(CatalogIndexRecord physical, BigDecimal weight, boolean metadataAllowed) {

        /** Creates an immutable selected member. */
        public SelectedMember {
            physical = Objects.requireNonNull(physical, "physical");
            weight = Objects.requireNonNull(weight, "weight");
        }

        @Override
        public String toString() {
            return "SelectedMember[redacted]";
        }
    }

    /**
     * Internal, detached control-plane execution plan requiring M05 lease and disclosure rechecks.
     *
     * @param groupId selected group machine ID
     * @param groupIncarnation immutable group incarnation
     * @param groupRevision captured definition revision
     * @param prefetchPages bounded group prefetch setting
     * @param label safe group display label
     * @param catalogSequence coherent catalog generation
     * @param conflictRevision current browser conflict assignment revision
     * @param members selected physical members
     */
    public record Plan(
            String groupId,
            String groupIncarnation,
            long groupRevision,
            int prefetchPages,
            String label,
            long catalogSequence,
            long conflictRevision,
            List<SelectedMember> members) {

        /** Creates a detached plan with immutable membership. */
        public Plan {
            groupId = Objects.requireNonNull(groupId, "groupId");
            groupIncarnation = Objects.requireNonNull(groupIncarnation, "groupIncarnation");
            label = Objects.requireNonNull(label, "label");
            members = List.copyOf(Objects.requireNonNull(members, "members"));
            if (members.isEmpty() || groupRevision < 0L || prefetchPages < 1 || prefetchPages > 10
                    || catalogSequence < 0L || conflictRevision < 0L) {
                throw new IllegalArgumentException("Search plan is invalid.");
            }
        }

        @Override
        public String toString() {
            return "Plan[redacted]";
        }
    }

    /**
     * Fixed-size source digest and membership evidence for a candidate cache.
     *
     * @param indexId physical source ID retained only inside the server
     * @param catalogFingerprint SHA-256 digest of all persisted physical catalog fields
     * @param weight selected positive membership weight
     * @param metadataAllowed selected metadata-disclosure decision
     */
    public record CompactMember(
            String indexId,
            String catalogFingerprint,
            BigDecimal weight,
            boolean metadataAllowed) {

        /** Creates detached immutable member evidence. */
        public CompactMember {
            indexId = Objects.requireNonNull(indexId, "indexId");
            catalogFingerprint = Objects.requireNonNull(catalogFingerprint, "catalogFingerprint");
            weight = Objects.requireNonNull(weight, "weight");
            if (catalogFingerprint.length() != 71 || !catalogFingerprint.startsWith("sha256:")) {
                throw new IllegalArgumentException("Catalog fingerprint is invalid.");
            }
        }

        @Override
        public String toString() {
            return "CompactMember[redacted]";
        }
    }

    /**
     * Detached compact proof of the effective selected membership and group identity.
     *
     * @param groupId named group ID
     * @param groupIncarnation immutable group incarnation
     * @param label safe group label at admission
     * @param prefetchPages selected prefetch setting
     * @param members selected compact members in deterministic order
     */
    public record CompactPlan(
            String groupId,
            String groupIncarnation,
            String label,
            int prefetchPages,
            List<CompactMember> members) {

        /** Creates an immutable compact plan. */
        public CompactPlan {
            groupId = Objects.requireNonNull(groupId, "groupId");
            groupIncarnation = Objects.requireNonNull(groupIncarnation, "groupIncarnation");
            label = Objects.requireNonNull(label, "label");
            members = List.copyOf(Objects.requireNonNull(members, "members"));
            if (prefetchPages < 1 || prefetchPages > 10 || members.isEmpty() || members.size() > 64) {
                throw new IllegalArgumentException("Compact plan is invalid.");
            }
        }

        @Override
        public String toString() {
            return "CompactPlan[redacted]";
        }
    }
}
