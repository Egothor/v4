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

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.egothor.server.internal.lifecycle.MaintenanceTask;

/**
 * Maintenance task that invokes the T10-owned idle-open-index cleanup hook.
 *
 * <p>The task does not implement idle policy, does not inspect storage, and does not close handles
 * directly. It only calls {@link IndexLifecycleService#cleanupIdleOpenIndexes(Instant)} and logs a
 * bounded safe count summary.</p>
 */
public final class IndexIdleOpenHandleCleanupTask implements MaintenanceTask {

    /**
     * Default scheduler interval for idle-open-handle cleanup.
     */
    public static final Duration DEFAULT_INTERVAL = Duration.ofMinutes(1L);

    private final IndexLifecycleService lifecycleService;
    private final Logger logger;
    private final Duration interval;
    private final AtomicReference<IndexRuntimeIdleCleanupResult> lastResult;

    /**
     * Creates an idle-open-handle cleanup task using the default one-minute interval.
     *
     * @param lifecycleService T10 lifecycle service
     * @param logger logger for bounded operational summaries
     */
    public IndexIdleOpenHandleCleanupTask(final IndexLifecycleService lifecycleService, final Logger logger) {
        this(lifecycleService, logger, DEFAULT_INTERVAL);
    }

    IndexIdleOpenHandleCleanupTask(
            final IndexLifecycleService lifecycleService,
            final Logger logger,
            final Duration interval) {
        this.lifecycleService = Objects.requireNonNull(lifecycleService, "lifecycleService");
        this.logger = Objects.requireNonNull(logger, "logger");
        this.interval = validateInterval(interval);
        this.lastResult = new AtomicReference<>();
    }

    @Override
    public String name() {
        return "idle-open-index-cleanup";
    }

    @Override
    public Duration interval() {
        return interval;
    }

    @Override
    public void run(final Instant now) {
        final IndexRuntimeIdleCleanupResult result =
                lifecycleService.cleanupIdleOpenIndexes(Objects.requireNonNull(now, "now"));
        lastResult.set(result);
        logResult(result);
    }

    IndexRuntimeIdleCleanupResult lastResult() {
        return lastResult.get();
    }

    private void logResult(final IndexRuntimeIdleCleanupResult result) {
        if (result.failureCount() > 0 && logger.isLoggable(Level.WARNING)) {
            logger.log(
                    Level.WARNING,
                    "Idle open-index cleanup completed with {0} safe failures after scanning {1} open handles.",
                    new Object[] {
                            Integer.valueOf(result.failureCount()),
                            Integer.valueOf(result.scannedOpenHandleCount())});
        } else if (logger.isLoggable(Level.FINE)) {
            logger.log(
                    Level.FINE,
                    "Idle open-index cleanup scanned {0} handles and closed {1}.",
                    new Object[] {
                            Integer.valueOf(result.scannedOpenHandleCount()),
                            Integer.valueOf(result.closedCount())});
        }
    }

    private static Duration validateInterval(final Duration interval) {
        final Duration validated = Objects.requireNonNull(interval, "interval");
        if (validated.isZero() || validated.isNegative()) {
            throw new IndexLifecycleException("Idle open-index cleanup interval must be positive.");
        }
        if (validated.toMillis() <= 0L) {
            throw new IndexLifecycleException("Idle open-index cleanup interval must be at least one millisecond.");
        }
        return validated;
    }
}
