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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.junit.jupiter.api.Test;

final class SearchAuthorizationRefreshTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";

    @Test
    void refreshLoadsCurrentAuthorityAndAcceptsLiveBrowser() {
        final IdentityRepositorySnapshot current = snapshot(true);
        final SearchAuthorizationRefresh refresh = new SearchAuthorizationRefresh(
                () -> current, Clock.fixed(NOW, ZoneOffset.UTC), (binding, at) -> true);
        final SearchAuthorizationRefresh.Current decision = refresh.refresh(context(
                NOW.plusSeconds(60), new SearchBrowserBinding("browser-a", SUBJECT_ID, NOW.plusSeconds(60))));
        assertEquals(current, decision.identitySnapshot());
        assertEquals(NOW, decision.checkedAt());
    }

    @Test
    void refreshRejectsExpiryAndRevokedBrowserBinding() {
        final SearchAuthorizationRefresh refresh = new SearchAuthorizationRefresh(
                () -> snapshot(true), Clock.fixed(NOW, ZoneOffset.UTC), (binding, at) -> false);
        assertNull(refresh.refresh(context(NOW, null)));
        assertNull(refresh.refresh(context(
                NOW.plusSeconds(60), new SearchBrowserBinding("browser-a", SUBJECT_ID, NOW.plusSeconds(60)))));
        assertEquals(NOW, refresh.refresh(context(NOW.plusSeconds(60), null)).checkedAt());
    }

    @Test
    void refreshRejectsCurrentRoleRevocationRatherThanReusingRequestSnapshot() {
        final AtomicReference<IdentityRepositorySnapshot> current = new AtomicReference<>(snapshot(true));
        final SearchAuthorizationRefresh refresh = new SearchAuthorizationRefresh(
                current::get, Clock.fixed(NOW, ZoneOffset.UTC), (binding, at) -> true);
        final ServerSearchContext original = context(NOW.plusSeconds(60), null);
        assertEquals(0L, refresh.refresh(original).identitySnapshot().sequence());
        current.set(snapshot(false));
        assertNull(refresh.refresh(original));
    }

    static ServerSearchContext context(
            final Instant expiresAt,
            final SearchBrowserBinding browser) {
        final SubjectSession session = new SubjectSession(
                "session-a", SUBJECT_ID, "default", AuthenticationMethod.API_KEY, "api-key-provider",
                NOW.minusSeconds(1L), expiresAt, "PUBLIC", 0, List.of(), "ORDINARY", 0,
                List.of("role-a"), List.of(), Set.of(IdentityPermission.INDEX_READ));
        return new ServerSearchContext(session, snapshot(true), AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(), NOW, browser);
    }

    static IdentityRepositorySnapshot snapshot(final boolean grant) {
        final IdentitySubjectRecord subject = new IdentitySubjectRecord(
                SUBJECT_ID, true, "Subject", null, "default", "PUBLIC", 0, List.of(),
                "ORDINARY", 0, List.of("role-a"), List.of(), List.of(), Map.of());
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-a", true, "Role", null,
                grant ? List.of(IdentityPermission.INDEX_READ) : List.of(IdentityPermission.INDEX_WRITE));
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111", 0L, List.of(subject), List.of(), List.of(role),
                List.of(), List.of(), List.of(), List.of());
    }
}
