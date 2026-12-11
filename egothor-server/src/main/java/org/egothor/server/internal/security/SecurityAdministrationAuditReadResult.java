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
import org.egothor.server.internal.audit.BoundedAuditEventSummary;

/**
 * Safe T14 wrapper for bounded redacted audit summaries.
 *
 * @param result aggregate operation result
 * @param summaries redacted T8 event summaries
 * @param chainValid whether T8 chain verification succeeded
 * @param chainDiagnostic safe chain diagnostic
 * @param totalEventCount verified total event count
 * @param pageLimit requested page size
 * @param pageOffset newest-first page offset
 */
public record SecurityAdministrationAuditReadResult(
        SecurityAdministrationResult result,
        List<BoundedAuditEventSummary> summaries,
        boolean chainValid,
        String chainDiagnostic,
        long totalEventCount,
        int pageLimit,
        int pageOffset) {

    /**
     * Creates a validated audit-read result.
     */
    public SecurityAdministrationAuditReadResult {
        summaries = List.copyOf(summaries);
        chainDiagnostic = SecurityAdministrationValidation.safeToken(chainDiagnostic, "chainDiagnostic");
        if (totalEventCount < 0L || pageLimit < 0 || pageOffset < 0) {
            throw new IllegalArgumentException("Audit read page values are outside the supported range.");
        }
    }
}
