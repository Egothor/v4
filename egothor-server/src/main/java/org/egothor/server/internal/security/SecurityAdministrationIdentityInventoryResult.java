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
 * Aggregate safe identity-administration inventory result.
 *
 * <p>Each route uses only the populated list relevant to that route. The common result wrapper
 * preserves the same denied/rejected/success behavior as mutating T14 operations while keeping
 * transport DTOs independent from internal repository records.</p>
 *
 * @param result aggregate operation result
 * @param subjects safe subject summaries
 * @param groups safe group summaries
 * @param roles safe role summaries
 * @param permissions safe permission catalog entries
 */
public record SecurityAdministrationIdentityInventoryResult(
        SecurityAdministrationResult result,
        List<SecurityAdministrationSubjectSummary> subjects,
        List<SecurityAdministrationGroupSummary> groups,
        List<SecurityAdministrationRoleSummary> roles,
        List<String> permissions) {

    /**
     * Creates a safe identity inventory result.
     */
    public SecurityAdministrationIdentityInventoryResult {
        result = Objects.requireNonNull(result, "result");
        subjects = List.copyOf(Objects.requireNonNull(subjects, "subjects"));
        groups = List.copyOf(Objects.requireNonNull(groups, "groups"));
        roles = List.copyOf(Objects.requireNonNull(roles, "roles"));
        permissions = List.copyOf(Objects.requireNonNull(permissions, "permissions"));
    }
}
