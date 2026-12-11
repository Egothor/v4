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

package org.egothor.server.internal.authorization;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;

/**
 * Configurable level registry for one authorization axis.
 *
 * <p>The registry is deliberately axis-neutral so confidentiality and integrity can use independent
 * instances. The only mandatory level is {@code ANONYMOUS}, which is enabled at rank {@code 0}.
 * Unknown or disabled level references resolve deterministically to {@code ANONYMOUS}.</p>
 *
 * @param levels configured levels for one axis
 */
public record AuthorizationLevelRegistry(List<AuthorizationLevelRecord> levels) {

    /**
     * Mandatory lowest level identifier.
     */
    public static final String ANONYMOUS_LEVEL_ID = "ANONYMOUS";

    /**
     * Creates a validated registry.
     */
    public AuthorizationLevelRegistry {
        Objects.requireNonNull(levels, "levels");
        if (levels.size() > AuthorizationValidation.MAX_LIST_VALUES) {
            throw new ServerCatalogFormatException("authorization level registry exceeds the maximum supported count.");
        }
        final TreeMap<String, AuthorizationLevelRecord> byId = new TreeMap<>();
        for (final AuthorizationLevelRecord level : levels) {
            if (byId.put(level.levelId(), level) != null) {
                throw new ServerCatalogFormatException("authorization level registry contains duplicate levels.");
            }
        }
        final AuthorizationLevelRecord anonymous = byId.get(ANONYMOUS_LEVEL_ID);
        if (anonymous == null || anonymous.rank() != 0 || !anonymous.enabled()) {
            throw new ServerCatalogFormatException("authorization level registry must contain enabled ANONYMOUS rank 0.");
        }
        levels = List.copyOf(byId.values());
    }

    /**
     * Returns a default confidentiality registry.
     *
     * @return default confidentiality levels
     */
    public static AuthorizationLevelRegistry defaultConfidentiality() {
        return new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord(ANONYMOUS_LEVEL_ID, 0, true),
                new AuthorizationLevelRecord("PUBLIC", 1, true),
                new AuthorizationLevelRecord("INTERNAL", 2, true),
                new AuthorizationLevelRecord("CONFIDENTIAL", 3, true),
                new AuthorizationLevelRecord("SECRET", 4, true)));
    }

    /**
     * Returns a default integrity registry.
     *
     * @return default integrity levels
     */
    public static AuthorizationLevelRegistry defaultIntegrity() {
        return new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord(ANONYMOUS_LEVEL_ID, 0, true),
                new AuthorizationLevelRecord("UNVERIFIED", 1, true),
                new AuthorizationLevelRecord("REVIEWED", 2, true),
                new AuthorizationLevelRecord("APPROVED", 3, true),
                new AuthorizationLevelRecord("REGULATORY_RECORD", 4, true)));
    }

    /**
     * Resolves a configured level to its active rank.
     *
     * @param levelId level identifier to resolve
     * @return active rank, or {@code 0} when the level is absent or disabled
     */
    public int resolveRank(final String levelId) {
        final String validatedLevelId = AuthorizationValidation.validateReference(levelId, "levelId");
        for (final AuthorizationLevelRecord level : levels) {
            if (level.levelId().equals(validatedLevelId)) {
                return level.enabled() ? level.rank() : 0;
            }
        }
        return 0;
    }

    /**
     * Returns whether a reference would fall back to {@code ANONYMOUS}.
     *
     * @param levelId level identifier to inspect
     * @return {@code true} if the reference is absent or disabled and is not already {@code ANONYMOUS}
     */
    public boolean resolvesToAnonymousFallback(final String levelId) {
        final String validatedLevelId = AuthorizationValidation.validateReference(levelId, "levelId");
        if (ANONYMOUS_LEVEL_ID.equals(validatedLevelId)) {
            return false;
        }
        for (final AuthorizationLevelRecord level : levels) {
            if (level.levelId().equals(validatedLevelId)) {
                return !level.enabled();
            }
        }
        return true;
    }

    /**
     * Returns a copy with one level removed.
     *
     * @param levelId level identifier to remove
     * @return registry without the requested non-mandatory level
     */
    public AuthorizationLevelRegistry without(final String levelId) {
        final String validatedLevelId = AuthorizationValidation.validateReference(levelId, "levelId");
        if (ANONYMOUS_LEVEL_ID.equals(validatedLevelId)) {
            throw new ServerCatalogFormatException("ANONYMOUS authorization level cannot be removed.");
        }
        final ArrayList<AuthorizationLevelRecord> next = new ArrayList<>(levels.size());
        for (final AuthorizationLevelRecord level : levels) {
            if (!level.levelId().equals(validatedLevelId)) {
                next.add(level);
            }
        }
        return new AuthorizationLevelRegistry(next);
    }
}
