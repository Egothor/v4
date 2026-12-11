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
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import org.egothor.server.internal.authorization.AuthorizationDecision;
import org.egothor.server.internal.authorization.AuthorizationRequest;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IndexOperation;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogMetaIndexMember;
import org.egothor.server.internal.catalog.CatalogMetaIndexRecord;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationAuditSink;
import org.egothor.server.internal.security.SecurityAdministrationOperation;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.security.SecurityAdministrationStatus;

/**
 * Authorized control-plane administration of named read-only metaindexes.
 *
 * <p>Every definition edit requires the current group owner or a server administrator, together
 * with {@code META_INDEX_MANAGE}.
 * Each targeted membership edit additionally evaluates T7 {@code INDEX_MANAGE} on the current
 * physical record and reserves its Chinese Wall group through the same authority used for search.
 * Edits operate on one targeted member inside a catalog transaction, preserving members hidden
 * from a partial administrative view. A durable precommit audit is required before publication;
 * an audit exception aborts the edit. The service never opens a kernel or changes a physical
 * document. It is thread-safe if its injected registry, authority and audit sink are thread-safe.</p>
 */
public final class MetaIndexAdministrationService {

    private final IndexCatalogRegistry registry;
    private final IndexAuthorizationService authorization;
    private final SearchConflictAuthority conflictAuthority;
    private final SearchConflictAuthority.BindingValidator bindingValidator;
    private final SecurityAdministrationAuditSink auditSink;
    private final Clock clock;

    /**
     * Creates a server-scoped administration service.
     *
     * @param registry transactional catalog registry
     * @param authorization T7 physical-index authorization service
     * @param conflictAuthority shared browser conflict authority
     * @param bindingValidator live browser-session validator
     * @param auditSink durable privileged audit sink
     * @param clock runtime clock
     */
    public MetaIndexAdministrationService(
            final IndexCatalogRegistry registry,
            final IndexAuthorizationService authorization,
            final SearchConflictAuthority conflictAuthority,
            final SearchConflictAuthority.BindingValidator bindingValidator,
            final SecurityAdministrationAuditSink auditSink,
            final Clock clock) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.authorization = Objects.requireNonNull(authorization, "authorization");
        this.conflictAuthority = Objects.requireNonNull(conflictAuthority, "conflictAuthority");
        this.bindingValidator = Objects.requireNonNull(bindingValidator, "bindingValidator");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Creates an empty definition owned by the authenticated manager.
     *
     * @param id group machine ID
     * @param name display name
     * @param description optional description
     * @param prefetchPages bounded page prefetch setting
     * @param context trusted administration context
     * @return caller-visible view of the published definition
     * @throws SecurityException if management authority is missing
     */
    public GroupView create(
            final String id,
            final String name,
            final String description,
            final int prefetchPages,
            final MetaIndexAdministrationContext context) {
        requireManager(context);
        final CatalogMetaIndexRecord proposed = new CatalogMetaIndexRecord(
                id, "inc-proposed", context.session().subjectId(), name, description,
                0L, prefetchPages, List.of());
        return view(registry.createMetaIndex(proposed,
                () -> auditPrecommit(context, SecurityAdministrationOperation.CREATE_META_INDEX, id)), context);
    }

    /**
     * Changes only display properties at an explicit expected revision.
     *
     * @param id group machine ID
     * @param expectedRevision current group revision
     * @param expectedIncarnation current group incarnation
     * @param name replacement display name
     * @param description replacement description
     * @param prefetchPages replacement bounded prefetch setting
     * @param context trusted administration context
     * @return caller-visible view of the published definition
     */
    public GroupView updateDetails(
            final String id,
            final long expectedRevision,
            final String expectedIncarnation,
            final String name,
            final String description,
            final int prefetchPages,
            final MetaIndexAdministrationContext context) {
        requireManager(context);
        final CatalogMetaIndexRecord published = registry.updateMetaIndex(id, expectedRevision, expectedIncarnation,
                current -> {
            requireOwner(current, context);
            final CatalogMetaIndexRecord replacement = new CatalogMetaIndexRecord(
                    id, current.incarnationId(), current.ownerSubjectId(),
                    name, description, Math.addExact(current.revision(), 1L), prefetchPages, current.members());
            auditPrecommit(context, SecurityAdministrationOperation.UPDATE_META_INDEX_DETAILS, id);
            return replacement;
                });
        return view(published, context);
    }

    /**
     * Adds one currently manageable physical index without changing other memberships.
     *
     * @param id group machine ID
     * @param expectedRevision current group revision
     * @param expectedIncarnation current group incarnation
     * @param physicalId physical index ID
     * @param weight positive bounded membership weight
     * @param context trusted administration context
     * @return caller-visible view of the published definition
     */
    public GroupView addMember(
            final String id,
            final long expectedRevision,
            final String expectedIncarnation,
            final String physicalId,
            final BigDecimal weight,
            final MetaIndexAdministrationContext context) {
        requireManager(context);
        final CatalogMetaIndexRecord published = registry.updateMetaIndex(id, expectedRevision, expectedIncarnation,
                current -> {
            requireOwner(current, context);
            for (final CatalogMetaIndexMember member : current.members()) {
                if (member.indexId().equals(physicalId)) {
                    throw new IllegalArgumentException("Physical member already exists.");
                }
            }
            final CatalogIndexRecord physical = registry.requireIndex(physicalId);
            final ArrayList<CatalogMetaIndexMember> replacement = new ArrayList<>(current.members());
            replacement.add(new CatalogMetaIndexMember(physicalId, physical.incarnationId(), weight));
            final CatalogMetaIndexRecord validated = current.withMembers(replacement);
            requirePhysicalManage(physical, context);
            auditPrecommit(context, SecurityAdministrationOperation.ADD_META_INDEX_MEMBER, id);
            return validated;
                });
        return view(published, context);
    }

    /**
     * Changes only one currently manageable membership's weight.
     *
     * @param id group machine ID
     * @param expectedRevision current group revision
     * @param expectedIncarnation current group incarnation
     * @param physicalId physical index ID
     * @param weight replacement positive bounded weight
     * @param context trusted administration context
     * @return caller-visible view of the published definition
     */
    public GroupView updateWeight(
            final String id,
            final long expectedRevision,
            final String expectedIncarnation,
            final String physicalId,
            final BigDecimal weight,
            final MetaIndexAdministrationContext context) {
        return replaceMember(id, expectedRevision, expectedIncarnation, physicalId, weight, context,
                SecurityAdministrationOperation.UPDATE_META_INDEX_MEMBER_WEIGHT);
    }

    /**
     * Removes only one currently manageable physical membership.
     *
     * @param id group machine ID
     * @param expectedRevision current group revision
     * @param expectedIncarnation current group incarnation
     * @param physicalId physical index ID
     * @param context trusted administration context
     * @return caller-visible view of the published definition
     */
    public GroupView removeMember(
            final String id,
            final long expectedRevision,
            final String expectedIncarnation,
            final String physicalId,
            final MetaIndexAdministrationContext context) {
        return replaceMember(id, expectedRevision, expectedIncarnation, physicalId, null, context,
                SecurityAdministrationOperation.REMOVE_META_INDEX_MEMBER);
    }

    /**
     * Removes only an owned definition at the expected revision.
     *
     * @param id group machine ID
     * @param expectedRevision current group revision
     * @param expectedIncarnation current group incarnation
     * @param context trusted administration context
     */
    public void delete(
            final String id,
            final long expectedRevision,
            final String expectedIncarnation,
            final MetaIndexAdministrationContext context) {
        requireManager(context);
        registry.removeMetaIndex(id, expectedRevision, expectedIncarnation, current -> {
            requireOwner(current, context);
            auditPrecommit(context, SecurityAdministrationOperation.DELETE_META_INDEX, id);
        });
    }

    /**
     * Lists only owned group definitions and per-member details visible through current T7 management.
     * This control-plane read never reserves a conflict class or opens a kernel.
     *
     * @param context trusted administration context
     * @return immutable safe group views
     */
    public List<GroupView> list(final MetaIndexAdministrationContext context) {
        requireManager(context);
        final ArrayList<GroupView> result = new ArrayList<>();
        for (final CatalogMetaIndexRecord group : registry.listMetaIndexes()) {
            if (mayActForOwner(group, context)) {
                result.add(view(group, context));
            }
        }
        return List.copyOf(result);
    }

    /**
     * Reads one owned group without disclosing inaccessible member details or hidden member count.
     *
     * @param id group machine ID
     * @param context trusted administration context
     * @return safe group view
     */
    public GroupView get(final String id, final MetaIndexAdministrationContext context) {
        requireManager(context);
        final CatalogMetaIndexRecord group = registry.requireMetaIndex(id);
        requireOwner(group, context);
        return view(group, context);
    }

    /**
     * Lists physical indexes eligible for a targeted membership edit without opening kernels.
     * Conflicting unassigned classes are omitted from this read-only inventory.
     *
     * @param context trusted administration context
     * @return immutable safe candidate views
     */
    public List<CandidateView> inventory(final MetaIndexAdministrationContext context) {
        requireManager(context);
        final ArrayList<CatalogIndexRecord> eligible = new ArrayList<>();
        for (final CatalogIndexRecord physical : registry.initializeAndListIndexes()) {
            if (mayManagePhysical(physical, context)) {
                eligible.add(physical);
            }
        }
        final List<CatalogIndexRecord> visible = visibleConflictSelection(eligible, context);
        final ArrayList<CandidateView> result = new ArrayList<>(visible.size());
        for (final CatalogIndexRecord physical : visible) {
            result.add(new CandidateView(physical.indexId(), physical.displayName()));
        }
        return List.copyOf(result);
    }

    private GroupView replaceMember(
            final String id,
            final long expectedRevision,
            final String expectedIncarnation,
            final String physicalId,
            final BigDecimal weight,
            final MetaIndexAdministrationContext context,
            final SecurityAdministrationOperation operation) {
        requireManager(context);
        final CatalogMetaIndexRecord published = registry.updateMetaIndex(id, expectedRevision, expectedIncarnation,
                current -> {
            requireOwner(current, context);
            final CatalogIndexRecord physical = registry.requireIndex(physicalId);
            final ArrayList<CatalogMetaIndexMember> replacement = new ArrayList<>(current.members().size());
            boolean found = false;
            for (final CatalogMetaIndexMember member : current.members()) {
                if (member.indexId().equals(physicalId)) {
                    found = true;
                    if (weight != null) {
                        replacement.add(new CatalogMetaIndexMember(
                                physicalId, physical.incarnationId(), weight));
                    }
                } else {
                    replacement.add(member);
                }
            }
            if (!found) {
                throw new IllegalArgumentException("Physical member is unavailable.");
            }
            final CatalogMetaIndexRecord validated = current.withMembers(replacement);
            requirePhysicalManage(physical, context);
            auditPrecommit(context, operation, id);
            return validated;
                });
        return view(published, context);
    }

    private void requirePhysicalManage(
            final CatalogIndexRecord physical,
            final MetaIndexAdministrationContext context) {
        if (!mayManagePhysical(physical, context)) {
            throw new SecurityException("Physical member is unavailable.");
        }
        final ConflictPolicy policy = physical.security().authorization().conflictPolicy();
        if (policy.enabled()) {
            final SearchConflictAuthority.Selection selection = conflictAuthority.selectAndReserve(
                    context.browserBinding(),
                    List.of(new SearchConflictAuthority.Candidate(
                            physical.indexId(), policy.conflictClass(), policy.conflictGroup())),
                    context.requestedAt(), bindingValidator);
            if (selection.authorityDenied() || selection.targetIds().isEmpty()) {
                throw new SecurityException("Physical member is unavailable.");
            }
        }
    }

    private boolean mayManagePhysical(
            final CatalogIndexRecord physical,
            final MetaIndexAdministrationContext context) {
        final SearchConflictAuthority.Snapshot snapshot = conflictAuthority.snapshot(
                context.browserBinding(), context.requestedAt(), bindingValidator);
        final AuthorizationDecision decision = authorization.authorize(new AuthorizationRequest(
                context.session(), context.identitySnapshot(), physical, IndexOperation.INDEX_MANAGE,
                context.requestedAt(), context.authenticationContext(), null, null,
                false, false, null, new ConflictContext(snapshot.groups()), null));
        return decision.allowed();
    }

    private GroupView view(final CatalogMetaIndexRecord group, final MetaIndexAdministrationContext context) {
        final ArrayList<CatalogIndexRecord> authorized = new ArrayList<>();
        final TreeMap<String, CatalogMetaIndexMember> members = new TreeMap<>();
        for (final CatalogMetaIndexMember member : group.members()) {
            final CatalogIndexRecord physical = registry.requireIndex(member.indexId());
            if (physical.incarnationId().equals(member.physicalIncarnationId())
                    && mayManagePhysical(physical, context)) {
                authorized.add(physical);
                members.put(physical.indexId(), member);
            }
        }
        final List<CatalogIndexRecord> visible = visibleConflictSelection(authorized, context);
        final ArrayList<MemberView> memberViews = new ArrayList<>(visible.size());
        for (final CatalogIndexRecord physical : visible) {
            memberViews.add(new MemberView(physical.indexId(), physical.displayName(),
                    members.get(physical.indexId()).weight()));
        }
        return new GroupView(group.metaIndexId(), group.incarnationId(), group.displayName(), group.description(),
                group.revision(), group.prefetchPages(), memberViews);
    }

    private List<CatalogIndexRecord> visibleConflictSelection(
            final List<CatalogIndexRecord> eligible,
            final MetaIndexAdministrationContext context) {
        final SearchConflictAuthority.Snapshot snapshot = conflictAuthority.snapshot(
                context.browserBinding(), context.requestedAt(), bindingValidator);
        final TreeMap<String, String> unassignedGroups = new TreeMap<>();
        final Set<String> ambiguous = new HashSet<>();
        for (final CatalogIndexRecord physical : eligible) {
            final ConflictPolicy policy = physical.security().authorization().conflictPolicy();
            if (!policy.enabled() || snapshot.groups().containsKey(policy.conflictClass())) {
                continue;
            }
            final String previous = unassignedGroups.putIfAbsent(policy.conflictClass(), policy.conflictGroup());
            if (previous != null && !previous.equals(policy.conflictGroup())) {
                ambiguous.add(policy.conflictClass());
            }
        }
        final ArrayList<CatalogIndexRecord> visible = new ArrayList<>(eligible.size());
        for (final CatalogIndexRecord physical : eligible) {
            final ConflictPolicy policy = physical.security().authorization().conflictPolicy();
            if (!policy.enabled()) {
                visible.add(physical);
            } else if (snapshot.bindingValid() && !ambiguous.contains(policy.conflictClass())) {
                final String assigned = snapshot.groups().get(policy.conflictClass());
                if (assigned == null || assigned.equals(policy.conflictGroup())) {
                    visible.add(physical);
                }
            }
        }
        return List.copyOf(visible);
    }

    private static void requireManager(final MetaIndexAdministrationContext context) {
        Objects.requireNonNull(context, "context");
        final IdentitySubjectRecord subject = context.identitySnapshot().subject(context.session().subjectId());
        if (subject == null || !subject.enabled()
                || !subject.roleIds().equals(context.session().roleIds())
                || !subject.groupIds().equals(context.session().groupIds())
                || !currentPermissions(context, subject).equals(context.session().identityPermissions())
                || !context.session().identityPermissions().contains(IdentityPermission.META_INDEX_MANAGE)
                || context.session().expiresAt() != null
                && !context.session().expiresAt().isAfter(context.requestedAt())) {
            throw new SecurityException("Metaindex management is unavailable.");
        }
    }

    private static void requireOwner(
            final CatalogMetaIndexRecord group,
            final MetaIndexAdministrationContext context) {
        if (!mayActForOwner(group, context)) {
            throw new SecurityException("Metaindex management is unavailable.");
        }
    }

    private static boolean mayActForOwner(
            final CatalogMetaIndexRecord group,
            final MetaIndexAdministrationContext context) {
        return group.ownerSubjectId().equals(context.session().subjectId())
                || context.session().identityPermissions().contains(IdentityPermission.SERVER_ADMIN);
    }

    private static Set<IdentityPermission> currentPermissions(
            final MetaIndexAdministrationContext context,
            final IdentitySubjectRecord subject) {
        final EnumSet<IdentityPermission> permissions = EnumSet.noneOf(IdentityPermission.class);
        for (final String roleId : subject.roleIds()) {
            for (final IdentityRoleRecord role : context.identitySnapshot().roles()) {
                if (role.enabled() && role.roleId().equals(roleId)) {
                    permissions.addAll(role.permissions());
                }
            }
        }
        return permissions;
    }

    private void auditPrecommit(
            final MetaIndexAdministrationContext context,
            final SecurityAdministrationOperation operation,
            final String groupId) {
        auditSink.record(new SecurityAdministrationAuditEvent(
                clock.instant(), operation, context.session().subjectId(), "metaindex", groupId,
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("precommit", "true")));
    }

    /**
     * Safe partial group detail for an authorized owner.
     *
     * @param id group machine ID
     * @param incarnationId immutable group incarnation for optimistic edits
     * @param name display name
     * @param description safe description
     * @param revision current edit revision
     * @param prefetchPages candidate prefetch pages
     * @param members only physical memberships manageable by this caller
     */
    public record GroupView(
            String id, String incarnationId, String name, String description, long revision, int prefetchPages,
            List<MemberView> members) {

        /** Creates a defensive immutable group view. */
        public GroupView {
            members = List.copyOf(Objects.requireNonNull(members, "members"));
        }
    }

    /**
     * One physical membership visible to the current manager.
     *
     * @param id physical index ID
     * @param label safe physical display name
     * @param weight membership weight
     */
    public record MemberView(String id, String label, BigDecimal weight) {
    }

    /**
     * One physical candidate eligible for a targeted membership edit.
     *
     * @param id physical index ID
     * @param label safe physical display name
     */
    public record CandidateView(String id, String label) {
    }
}
