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

package org.egothor.server.internal.identity;

import java.util.List;
import java.util.Objects;

/**
 * One principal grant inside a document-server domain permission policy.
 *
 * @param principalKind subject, group, or role principal kind
 * @param principalId local principal identifier
 * @param permissions closed document-server permission names granted for the domain
 * @param enabled whether this grant is active
 */
public record DocumentServerPermissionGrantRecord(
        DocumentServerPermissionPrincipalKind principalKind,
        String principalId,
        List<IdentityPermission> permissions,
        boolean enabled) {

    /**
     * Creates a validated grant.
     */
    public DocumentServerPermissionGrantRecord {
        principalKind = Objects.requireNonNull(principalKind, "principalKind");
        principalId = switch (principalKind) {
            case SUBJECT -> IdentityValidation.validateSubjectId(principalId);
            case GROUP -> IdentityValidation.validateMachineId(principalId, "groupId");
            case ROLE -> IdentityValidation.validateMachineId(principalId, "roleId");
        };
        permissions = IdentityValidation.validateSortedPermissions(permissions);
        for (final IdentityPermission permission : permissions) {
            if (!documentServerPermission(permission)) {
                throw new IdentityRepositoryFormatException(
                        "Document-server permission policy contains an unsupported permission.");
            }
        }
    }

    private static boolean documentServerPermission(final IdentityPermission permission) {
        return switch (permission) {
            case DOCUMENT_STORE,
                    DOCUMENT_READ_CURRENT,
                    DOCUMENT_READ_HISTORICAL,
                    DOCUMENT_LIST_VERSIONS,
                    DOCUMENT_READ_METADATA,
                    DOCUMENT_READ_PROJECTION,
                    DOCUMENT_READ_SNIPPET,
                    DOCUMENT_MATERIALIZE_RESULT,
                    DOCUMENT_REPORT_SOURCE_INDEXING_MARKER,
                    DOCUMENT_INDEX_FROM_SOURCE,
                    DOCUMENT_RECLASSIFY,
                    DOCUMENT_RETENTION_MUTATE,
                    DOCUMENT_PURGE,
                    DOCUMENT_TOKEN_ISSUE -> true;
            default -> false;
        };
    }
}
