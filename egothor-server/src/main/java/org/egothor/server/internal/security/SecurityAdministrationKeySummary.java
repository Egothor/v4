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

package org.egothor.server.internal.security;

import java.util.List;
import java.util.Objects;

/**
 * Safe subject-owned key summary.
 *
 * @param keyReferenceId key-reference id
 * @param ownerSubjectId owner subject id, or {@code null} while unassigned
 * @param providerKind provider kind
 * @param algorithmId safe algorithm id
 * @param state lifecycle state
 * @param usageReferences safe usage references
 */
public record SecurityAdministrationKeySummary(
        String keyReferenceId,
        String ownerSubjectId,
        String providerKind,
        String algorithmId,
        String state,
        List<String> usageReferences) {

    /**
     * Creates a validated key summary.
     */
    public SecurityAdministrationKeySummary {
        keyReferenceId = SecurityAdministrationValidation.safeIdentifier(keyReferenceId, "keyReferenceId");
        ownerSubjectId = optionalSafeIdentifier(ownerSubjectId, "ownerSubjectId");
        providerKind = SecurityAdministrationValidation.safeToken(providerKind, "providerKind");
        algorithmId = SecurityAdministrationValidation.safeIdentifier(algorithmId, "algorithmId");
        state = SecurityAdministrationValidation.safeToken(state, "state");
        usageReferences = List.copyOf(Objects.requireNonNull(usageReferences, "usageReferences"));
    }

    private static String optionalSafeIdentifier(final String value, final String fieldName) {
        if (value == null) {
            return null;
        }
        return SecurityAdministrationValidation.safeIdentifier(value, fieldName);
    }
}
