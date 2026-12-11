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
import org.egothor.server.internal.catalog.IndexCatalogRegistry.SearchCatalogSnapshot;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.metaindex.SearchTargetAccess;
import org.egothor.server.internal.search.SearchAuthorizationRefresh;
import org.egothor.server.internal.search.SearchAuthorizationSource;
import org.egothor.server.internal.search.ServerSearchContext;
import org.egothor.server.internal.search.ServerSearchHit;
import org.egothor.server.internal.search.ServerSearchResponse;

/**
 * Short, whole-response authority check around direct-search HTTP materialization.
 *
 * <p>The capture precedes T12 execution. Each verification reads current identity, catalog and
 * Chinese Wall authority, checks the original physical incarnation and every projected payload,
 * then double-reads their generations. No lock is held during kernel search or Kappa enrichment.
 * A failed check discards the entire buffered response. The second successful check immediately
 * before transport response construction is the disclosure decision point; a revocation after
 * that point can race network transmission because the stores have no shared transaction.</p>
 */
final class DirectSearchDisclosureGuard {

    private final IndexCatalogRegistry catalog;
    private final IndexAuthorizationService authorization;
    private final SearchAuthorizationSource authoritySource;
    private final SearchConflictAuthority conflicts;
    private final SearchConflictAuthority.BindingValidator bindingValidator;
    private final boolean directDelegationRequired;

    DirectSearchDisclosureGuard(
            final IndexCatalogRegistry catalog,
            final IndexAuthorizationService authorization,
            final SearchAuthorizationSource authoritySource,
            final SearchConflictAuthority conflicts,
            final SearchConflictAuthority.BindingValidator bindingValidator,
            final boolean directDelegationRequired) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.authorization = Objects.requireNonNull(authorization, "authorization");
        this.authoritySource = Objects.requireNonNull(authoritySource, "authoritySource");
        this.conflicts = Objects.requireNonNull(conflicts, "conflicts");
        this.bindingValidator = Objects.requireNonNull(bindingValidator, "bindingValidator");
        this.directDelegationRequired = directDelegationRequired;
    }

    Proof capture(final String indexId) {
        Objects.requireNonNull(indexId, "indexId");
        try {
            final CatalogIndexRecord record = find(catalog.searchSnapshot(), indexId);
            return record == null ? null : new Proof(record);
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            return null;
        }
    }

    IdentityRepositorySnapshot verify(
            final Proof proof,
            final ServerSearchContext context,
            final ServerSearchResponse response) {
        if (proof == null || context == null || response == null) {
            return null;
        }
        try {
            final SearchAuthorizationRefresh.Current first = authoritySource.refresh(context);
            if (first == null || directDelegationRequired && !SearchTargetAccess.maySearchPhysicalDirectly(
                    context.session(), first.identitySnapshot(), first.checkedAt())) {
                return null;
            }
            final SearchCatalogSnapshot firstCatalog = catalog.searchSnapshot();
            final CatalogIndexRecord currentRecord = find(firstCatalog, proof.record().indexId());
            if (!proof.record().equals(currentRecord)) {
                return null;
            }
            final SearchConflictAuthority.Snapshot firstConflicts = conflicts.snapshot(
                    context.browserBinding(), first.checkedAt(), bindingValidator);
            if (!conflictPermits(currentRecord, firstConflicts)) {
                return null;
            }
            final ConflictContext conflictContext = new ConflictContext(firstConflicts.groups());
            if (!allowed(currentRecord, context, first, conflictContext, IndexOperation.INDEX_SEARCH)) {
                return null;
            }
            if (disclosesPayload(response)
                    && !allowed(currentRecord, context, first, conflictContext, IndexOperation.INDEX_READ_METADATA)) {
                return null;
            }
            final SearchAuthorizationRefresh.Current second = authoritySource.refresh(context);
            if (second == null
                    || second.identitySnapshot().sequence() != first.identitySnapshot().sequence()
                    || !second.identitySnapshot().repositoryId().equals(first.identitySnapshot().repositoryId())) {
                return null;
            }
            final SearchCatalogSnapshot secondCatalog = catalog.searchSnapshot();
            if (secondCatalog.sequence() != firstCatalog.sequence()) {
                return null;
            }
            final SearchConflictAuthority.Snapshot secondConflicts = conflicts.snapshot(
                    context.browserBinding(), second.checkedAt(), bindingValidator);
            if (secondConflicts.revision() != firstConflicts.revision()
                    || !secondConflicts.groups().equals(firstConflicts.groups())
                    || secondConflicts.bindingValid() != firstConflicts.bindingValid()) {
                return null;
            }
            return second.identitySnapshot();
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                | SecurityException exception) {
            return null;
        }
    }

    private boolean allowed(
            final CatalogIndexRecord record,
            final ServerSearchContext context,
            final SearchAuthorizationRefresh.Current current,
            final ConflictContext conflictsForRequest,
            final IndexOperation operation) {
        final AuthorizationDecision decision = authorization.authorize(new AuthorizationRequest(
                context.session(), current.identitySnapshot(), record, operation, current.checkedAt(),
                context.authenticationContext(), null, null, false, false, null,
                conflictsForRequest, null));
        return decision.allowed();
    }

    private static boolean disclosesPayload(final ServerSearchResponse response) {
        for (final ServerSearchHit hit : response.hits()) {
            if (hit.documentKey() != null || hit.metadata() != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean conflictPermits(
            final CatalogIndexRecord record,
            final SearchConflictAuthority.Snapshot snapshot) {
        final ConflictPolicy policy = record.security().authorization().conflictPolicy();
        return !policy.enabled() || snapshot.bindingValid()
                && policy.conflictGroup().equals(snapshot.groups().get(policy.conflictClass()));
    }

    private static CatalogIndexRecord find(final SearchCatalogSnapshot catalog, final String indexId) {
        for (final CatalogIndexRecord record : catalog.indexes()) {
            if (record.indexId().equals(indexId)) {
                return record;
            }
        }
        return null;
    }

    record Proof(CatalogIndexRecord record) {

        Proof {
            record = Objects.requireNonNull(record, "record");
        }

        @Override
        public String toString() {
            return "Proof[redacted]";
        }
    }
}
