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

import java.time.Instant;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;

/**
 * Current role-based delegation boundary for public direct physical search.
 *
 * <p>The check uses the authoritative identity snapshot on each request. It must run before
 * resolving a physical target. Federation does not use this delegation. This control-plane
 * check performs no index I/O and does not replace T7's per-index decision.</p>
 */
public final class SearchTargetAccess {

    private SearchTargetAccess() {
    }

    /**
     * Checks a live session and its current direct-search role grant.
     *
     * @param session authenticated session
     * @param snapshot current identity repository snapshot
     * @param now request time
     * @return whether the caller is currently delegated for direct physical search
     */
    public static boolean maySearchPhysicalDirectly(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final Instant now) {
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(now, "now");
        if (!session.identityPermissions().contains(IdentityPermission.INDEX_SEARCH_DIRECT)) {
            return false;
        }
        return currentSessionPermissionsMatch(session, snapshot, now);
    }

    /**
     * Checks current management authority for the separate legacy physical-index inventory.
     * Individual entries still require their existing T7 checks.
     *
     * @param session authenticated session
     * @param snapshot current identity repository snapshot
     * @param now request time
     * @return whether the caller may enter the physical management inventory
     */
    public static boolean mayInspectPhysicalInventory(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final Instant now) {
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(now, "now");
        final Set<IdentityPermission> permissions = session.identityPermissions();
        return (permissions.contains(IdentityPermission.INDEX_MANAGE)
                || permissions.contains(IdentityPermission.SERVER_ADMIN)
                || permissions.contains(IdentityPermission.SECURITY_ADMIN))
                && currentSessionPermissionsMatch(session, snapshot, now);
    }

    /**
     * Checks that an authenticated session still matches current repository authority.
     *
     * <p>All role permissions and the subject's security attributes must still match; a stale
     * session is rejected even when its original expiry has not been reached. The method reads
     * only the supplied immutable snapshot and performs no index I/O.</p>
     *
     * @param session original authenticated session
     * @param snapshot current identity repository snapshot
     * @param now current server decision time
     * @return whether the original session still reflects current authority
     */
    public static boolean currentSessionPermissionsMatch(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final Instant now) {
        if (session.expiresAt() != null && !now.isBefore(session.expiresAt())) {
            return false;
        }
        final IdentitySubjectRecord subject = snapshot.subject(session.subjectId());
        if (subject == null || !subject.enabled()
                || !subject.roleIds().equals(session.roleIds())
                || !subject.groupIds().equals(session.groupIds())
                || !subject.securityDomainId().equals(session.securityDomainId())
                || session.activeClearanceRank() > subject.maxClearanceRank()
                || session.activeClearanceRank() == subject.maxClearanceRank()
                        && !session.activeClearanceLabel().equals(subject.maxClearanceLabel())
                || !subject.compartments().containsAll(session.activeCompartments())
                || !subject.integrityLabel().equals(session.integrityLabel())
                || subject.integrityRank() != session.integrityRank()) {
            return false;
        }
        final Set<IdentityPermission> current = EnumSet.noneOf(IdentityPermission.class);
        for (final String roleId : subject.roleIds()) {
            boolean found = false;
            for (final IdentityRoleRecord role : snapshot.roles()) {
                if (role.enabled() && role.roleId().equals(roleId)) {
                    current.addAll(role.permissions());
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return current.equals(session.identityPermissions());
    }
}
