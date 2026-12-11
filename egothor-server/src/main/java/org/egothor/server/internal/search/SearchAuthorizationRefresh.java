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

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.function.Supplier;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.metaindex.SearchTargetAccess;

/**
 * Server-owned source of current identity and browser-session authority for search.
 *
 * <p>The source is installed by runtime assembly, never supplied by a request or its context.
 * Each call loads current identity state and checks the original authenticated session against
 * current roles, grants, groups, clearance, integrity and expiry. A supplied browser binding must
 * still identify the same live session. The returned snapshot is detached and must be checked
 * again at the final disclosure boundary; this class does not hold a lock across kernel I/O.</p>
 */
public final class SearchAuthorizationRefresh implements SearchAuthorizationSource {

    private final Supplier<IdentityRepositorySnapshot> identities;
    private final Clock clock;
    private final SearchConflictAuthority.BindingValidator bindingValidator;

    /**
     * Creates a trusted refresh source.
     *
     * @param identities current identity repository reader, owned by the server runtime
     * @param clock server decision clock
     * @param bindingValidator current browser-session validator
     */
    public SearchAuthorizationRefresh(
            final Supplier<IdentityRepositorySnapshot> identities,
            final Clock clock,
            final SearchConflictAuthority.BindingValidator bindingValidator) {
        this.identities = Objects.requireNonNull(identities, "identities");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.bindingValidator = Objects.requireNonNull(bindingValidator, "bindingValidator");
    }

    /**
     * Refreshes the authority for an original search session.
     *
     * @param context original authenticated search context
     * @return current authority, or {@code null} if the session or browser binding is no longer valid
     */
    @Override
    public Current refresh(final ServerSearchContext context) {
        Objects.requireNonNull(context, "context");
        final IdentityRepositorySnapshot snapshot = Objects.requireNonNull(
                identities.get(), "current identity snapshot");
        final Instant checkedAt = clock.instant();
        if (!SearchTargetAccess.currentSessionPermissionsMatch(context.session(), snapshot, checkedAt)
                || context.browserBinding() != null
                && !bindingValidator.isLive(context.browserBinding(), checkedAt)) {
            return null;
        }
        return new Current(snapshot, checkedAt);
    }

    /**
     * One validated identity snapshot for a short authorization decision.
     *
     * @param identitySnapshot current immutable repository state
     * @param checkedAt server decision time
     */
    public record Current(IdentityRepositorySnapshot identitySnapshot, Instant checkedAt) {

        /** Creates a non-null current authority value. */
        public Current {
            identitySnapshot = Objects.requireNonNull(identitySnapshot, "identitySnapshot");
            checkedAt = Objects.requireNonNull(checkedAt, "checkedAt");
        }
    }
}
