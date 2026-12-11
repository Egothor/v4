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

package org.egothor.server.internal.index;

import java.util.List;
import java.util.Objects;

/**
 * Safe T15 operational result.
 *
 * @param action requested action
 * @param status terminal status
 * @param reason safe reason
 * @param readiness aggregate readiness
 * @param targetId non-secret target id or {@code server}/{@code hidden}
 * @param components bounded component summaries
 * @param warnings bounded warning reason codes
 */
public record OperationalResult(
        OperationalAction action,
        OperationalStatus status,
        OperationalReason reason,
        OperationalReadinessState readiness,
        String targetId,
        List<OperationalComponentSummary> components,
        List<OperationalReason> warnings) {

    /**
     * Creates a validated operational result.
     */
    public OperationalResult {
        action = Objects.requireNonNull(action, "action");
        status = Objects.requireNonNull(status, "status");
        reason = Objects.requireNonNull(reason, "reason");
        readiness = Objects.requireNonNull(readiness, "readiness");
        targetId = IndexValidation.validateReference(targetId, "targetId");
        components = List.copyOf(Objects.requireNonNull(components, "components"));
        warnings = List.copyOf(Objects.requireNonNull(warnings, "warnings"));
        if (components.size() > 16) {
            throw new IllegalArgumentException("Operational result contains too many components.");
        }
        if (warnings.size() > 8) {
            throw new IllegalArgumentException("Operational result contains too many warnings.");
        }
    }
}
