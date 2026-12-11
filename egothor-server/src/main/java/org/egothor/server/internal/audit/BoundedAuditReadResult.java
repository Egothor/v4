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

package org.egothor.server.internal.audit;

import java.util.List;

/**
 * Bounded redacted audit-read result.
 *
 * @param summaries redacted event summaries
 * @param chainValid whether hash-chain verification succeeded
 * @param chainDiagnostic safe chain diagnostic
 * @param verifiedEventCount verified event count
 * @param verifiedSegmentCount verified segment count
 * @param pageLimit requested page size
 * @param pageOffset newest-first page offset
 */
public record BoundedAuditReadResult(
        List<BoundedAuditEventSummary> summaries,
        boolean chainValid,
        String chainDiagnostic,
        long verifiedEventCount,
        long verifiedSegmentCount,
        int pageLimit,
        int pageOffset) {

    /**
     * Creates a validated bounded read result.
     */
    public BoundedAuditReadResult {
        summaries = List.copyOf(summaries);
        chainDiagnostic = AuditValidation.validateReference(chainDiagnostic, "chainDiagnostic");
        if (verifiedEventCount < 0L || verifiedSegmentCount < 0L || pageLimit <= 0 || pageOffset < 0) {
            throw new AuditException("Audit read result bounds are outside the supported range.");
        }
    }
}
