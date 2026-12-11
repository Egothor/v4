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

package org.egothor.kernel.analysis.document;

final class ExtractionDeadline {

    private static final long MINIMUM_ENFORCEABLE_NANOS = 1_000_000L;

    private final long deadlineNanos;
    private final boolean enabled;
    private final boolean expiredAtStart;

    private ExtractionDeadline(
            final long deadlineNanos,
            final boolean enabled,
            final boolean expiredAtStart) {
        this.deadlineNanos = deadlineNanos;
        this.enabled = enabled;
        this.expiredAtStart = expiredAtStart;
    }

    static ExtractionDeadline from(final ExtractionResourceLimits limits) {
        final long timeoutNanos = limits.timeoutNanos();
        if (timeoutNanos == 0L) {
            return new ExtractionDeadline(0L, false, false);
        }
        if (timeoutNanos < MINIMUM_ENFORCEABLE_NANOS) {
            return new ExtractionDeadline(0L, true, true);
        }
        final long start = System.nanoTime();
        final long deadline = start + timeoutNanos;
        return new ExtractionDeadline(deadline, true, deadline < start);
    }

    void check() {
        if (this.enabled && (this.expiredAtStart || System.nanoTime() - this.deadlineNanos >= 0L)) {
            throw new ExtractionRejectedException(
                    ExtractionStatus.REJECTED_RESOURCE_LIMIT,
                    ExtractionDiagnosticCode.DEADLINE_EXPIRED);
        }
    }
}
