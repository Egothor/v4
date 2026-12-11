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

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.egothor.server.internal.authorization.AuthorizationDecision;
import org.egothor.server.internal.authorization.AuthorizationRequest;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IndexOperation;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.document.DocumentMutationTrustContext;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.index.IndexSecurityMutationAccess;
import org.egothor.server.internal.metaindex.SearchTargetAccess;

/**
 * Applies the shared browser Chinese Wall authority to public physical-index operations.
 *
 * <p>The read-only probe runs before transport busy admission and never creates an assignment.
 * Reservation is repeated after admission using fresh identity and catalog state. A protected
 * operation without a live browser binding is denied. Both methods return only a closed decision;
 * callers must map denial to the same response as an unknown physical target.</p>
 */
final class PhysicalIndexConflictGate {

    private final IndexCatalogRegistry catalog;
    private final HttpIdentitySnapshotSource identities;
    private final IndexAuthorizationService authorization;
    private final SearchConflictAuthority conflicts;
    private final SearchConflictAuthority.BindingValidator bindingValidator;
    private final IndexSecurityMutationAccess admission;
    private final Clock clock;

    PhysicalIndexConflictGate(
            final IndexCatalogRegistry catalog,
            final HttpIdentitySnapshotSource identities,
            final IndexAuthorizationService authorization,
            final SearchConflictAuthority conflicts,
            final SearchConflictAuthority.BindingValidator bindingValidator,
            final IndexSecurityMutationAccess admission,
            final Clock clock) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.identities = Objects.requireNonNull(identities, "identities");
        this.authorization = Objects.requireNonNull(authorization, "authorization");
        this.conflicts = Objects.requireNonNull(conflicts, "conflicts");
        this.bindingValidator = Objects.requireNonNull(bindingValidator, "bindingValidator");
        this.admission = Objects.requireNonNull(admission, "admission");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    boolean probe(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId,
            final IndexOperation... operations) {
        return check(session, identity, indexId, false, null, operations) != null;
    }

    boolean probeMutation(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId,
            final DocumentMutationTrustContext trust,
            final IndexOperation... operations) {
        return check(session, identity, indexId, false, Objects.requireNonNull(trust, "trust"), operations) != null;
    }

    Grant reserve(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId,
            final IndexOperation... operations) {
        return check(session, identity, indexId, true, null, operations);
    }

    Grant reserveMutation(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId,
            final DocumentMutationTrustContext trust,
            final IndexOperation... operations) {
        return check(session, identity, indexId, true, Objects.requireNonNull(trust, "trust"), operations);
    }

    private Grant check(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final String indexId,
            final boolean reserve,
            final DocumentMutationTrustContext trust,
            final IndexOperation... operations) {
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(identity, "identity");
        Objects.requireNonNull(indexId, "indexId");
        if (operations.length == 0) {
            throw new IllegalArgumentException("At least one physical operation is required.");
        }
        final Instant now = clock.instant();
        final IdentityRepositorySnapshot snapshot = identities.load();
        if (!SearchTargetAccess.currentSessionPermissionsMatch(session, snapshot, now)) {
            return null;
        }
        final SearchConflictAuthority.Snapshot before = conflicts.snapshot(
                identity.browserBinding(), now, bindingValidator);
        if (identity.browserBinding() != null && !before.bindingValid()) {
            return null;
        }
        final CatalogIndexRecord physical = physical(indexId);
        if (physical == null) {
            return null;
        }
        final ConflictPolicy policy = physical.security().authorization().conflictPolicy();
        if (policy.enabled()) {
            if (!before.bindingValid()) {
                return null;
            }
            final String prior = before.groups().get(policy.conflictClass());
            if (prior != null && !prior.equals(policy.conflictGroup())) {
                return null;
            }
        }
        if (!allowed(session, identity, snapshot, physical, now,
                new ConflictContext(before.groups()), trust, operations)) {
            return null;
        }
        if (!reserve) {
            return new Grant(new ConflictContext(before.groups()), null);
        }
        try {
            return admission.withCurrentIndex(indexId, current -> {
            final Instant checkedAt = clock.instant();
            final IdentityRepositorySnapshot refreshed = identities.load();
            final SearchConflictAuthority.Snapshot currentAssignment = conflicts.snapshot(
                    identity.browserBinding(), checkedAt, bindingValidator);
            if (!current.incarnationId().equals(physical.incarnationId())
                    || !SearchTargetAccess.currentSessionPermissionsMatch(session, refreshed, checkedAt)
                    || (identity.browserBinding() != null && !currentAssignment.bindingValid())) {
                return null;
            }
            final ConflictPolicy currentPolicy = current.security().authorization().conflictPolicy();
            if (!samePolicy(policy, currentPolicy)
                    || !allowed(session, identity, refreshed, current, checkedAt,
                            new ConflictContext(currentAssignment.groups()), trust, operations)) {
                return null;
            }
            if (currentPolicy.enabled()) {
                if (!currentAssignment.bindingValid()) {
                    return null;
                }
                final SearchConflictAuthority.Selection selected = conflicts.selectAndReserve(
                        identity.browserBinding(),
                        List.of(new SearchConflictAuthority.Candidate(
                                indexId, currentPolicy.conflictClass(), currentPolicy.conflictGroup())),
                        checkedAt, bindingValidator);
                if (selected.authorityDenied() || selected.targetIds().isEmpty()) {
                    return null;
                }
            }
            final SearchConflictAuthority.PhysicalExecutionPermit permit = conflicts.physicalExecutionPermit(
                    identity.browserBinding(), current, session, checkedAt, bindingValidator,
                    (subject, at) -> SearchTargetAccess.currentSessionPermissionsMatch(
                            subject, identities.load(), at));
            return permit == null ? null : new Grant(
                    currentPolicy.enabled()
                            ? new ConflictContext(conflicts.snapshot(
                                    identity.browserBinding(), checkedAt, bindingValidator).groups())
                            : new ConflictContext(currentAssignment.groups()), permit);
            });
        } catch (final IllegalStateException exception) {
            return null;
        }
    }

    private static boolean samePolicy(final ConflictPolicy left, final ConflictPolicy right) {
        return left.enabled() == right.enabled()
                && (!left.enabled() || left.conflictClass().equals(right.conflictClass())
                        && left.conflictGroup().equals(right.conflictGroup()));
    }

    record Grant(ConflictContext conflictContext,
                 SearchConflictAuthority.PhysicalExecutionPermit permit) {
    }

    private CatalogIndexRecord physical(final String indexId) {
        for (final CatalogIndexRecord candidate : catalog.searchSnapshot().indexes()) {
            if (candidate.indexId().equals(indexId)) {
                return candidate;
            }
        }
        return null;
    }

    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    // At most two cold-path T7 operations are checked; each requires its own immutable request.
    private boolean allowed(
            final SubjectSession session,
            final HttpRequestIdentity identity,
            final IdentityRepositorySnapshot snapshot,
            final CatalogIndexRecord physical,
            final Instant now,
            final ConflictContext context,
            final DocumentMutationTrustContext trust,
            final IndexOperation[] operations) {
        for (final IndexOperation operation : operations) {
            final AuthorizationDecision decision = authorization.authorize(new AuthorizationRequest(
                    session, snapshot, physical, operation, now, identity.authenticationContext(),
                    trust == null ? null : trust.sourceClassificationRank(),
                    trust == null ? null : trust.sourceIntegrityRank(),
                    trust != null && trust.trustedWriteContext(),
                    trust != null && trust.trustedIngestContext(),
                    trust == null ? null : trust.ingestTrustProfile(), context, identity.requestId()));
            if (!decision.allowed()) {
                return false;
            }
        }
        return true;
    }
}
