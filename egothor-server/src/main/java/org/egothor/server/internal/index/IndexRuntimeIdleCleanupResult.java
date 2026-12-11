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

import java.util.EnumMap;
import java.util.Map;

/**
 * Bounded aggregate result for one idle-open-index cleanup sweep.
 *
 * @param scannedOpenHandleCount number of known open handles examined
 * @param closedCount number of idle handles closed
 * @param skippedActiveCount number of handles skipped because an operation was active
 * @param skippedLifecycleCount number of handles skipped because lifecycle state was not serving
 * @param failureCount number of close failures
 * @param safeReasonCounts safe outcome counts
 */
record IndexRuntimeIdleCleanupResult(
        int scannedOpenHandleCount,
        int closedCount,
        int skippedActiveCount,
        int skippedLifecycleCount,
        int failureCount,
        Map<IndexRuntimeIdleCloseOutcome, Integer> safeReasonCounts) {

    IndexRuntimeIdleCleanupResult {
        scannedOpenHandleCount = validateCount(scannedOpenHandleCount, "scannedOpenHandleCount");
        closedCount = validateCount(closedCount, "closedCount");
        skippedActiveCount = validateCount(skippedActiveCount, "skippedActiveCount");
        skippedLifecycleCount = validateCount(skippedLifecycleCount, "skippedLifecycleCount");
        failureCount = validateCount(failureCount, "failureCount");
        safeReasonCounts = Map.copyOf(safeReasonCounts);
    }

    static Builder builder() {
        return new Builder();
    }

    private static int validateCount(final int value, final String name) {
        if (value < 0) {
            throw new IndexLifecycleException(name + " must not be negative.");
        }
        return value;
    }

    static final class Builder {

        private int scannedOpenHandleCount;
        private int closedCount;
        private int skippedActiveCount;
        private int skippedLifecycleCount;
        private int failureCount;
        private final EnumMap<IndexRuntimeIdleCloseOutcome, Integer> safeReasonCounts =
                new EnumMap<>(IndexRuntimeIdleCloseOutcome.class);

        void scanned() {
            scannedOpenHandleCount++;
        }

        void record(final IndexRuntimeIdleCloseOutcome outcome) {
            safeReasonCounts.merge(outcome, Integer.valueOf(1), Integer::sum);
            switch (outcome) {
                case CLOSED -> closedCount++;
                case ACTIVE -> skippedActiveCount++;
                case LIFECYCLE -> skippedLifecycleCount++;
                case FAILURE -> failureCount++;
                case MISSING, NOT_IDLE -> {
                    // Bounded reason counts retain these safe non-terminal outcomes.
                }
            }
        }

        IndexRuntimeIdleCleanupResult build() {
            return new IndexRuntimeIdleCleanupResult(
                    scannedOpenHandleCount,
                    closedCount,
                    skippedActiveCount,
                    skippedLifecycleCount,
                    failureCount,
                    safeReasonCounts);
        }
    }
}
