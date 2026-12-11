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

package org.egothor.server.internal.lifecycle;

import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.egothor.server.lifecycle.EgothorServerApplication;

/**
 * Minimal daemon blocker for the T3 lifecycle shell.
 *
 * <p>The runner installs a shutdown hook and waits without creating worker pools or request
 * processing threads. It exists only to exercise lifecycle ownership until later milestones add a
 * real runtime surface.</p>
 */
public final class ServerDaemonRunner {

    private final Logger logger;

    /**
     * Creates a daemon runner.
     *
     * @param logger JUL logger; must not be {@code null}
     */
    public ServerDaemonRunner(final Logger logger) {
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /**
     * Blocks until JVM shutdown or interruption.
     *
     * @param application started application; must not be {@code null}
     * @throws InterruptedException if the waiting thread is interrupted
     */
    @SuppressWarnings("PMD.DoNotUseThreads")
    public void blockUntilShutdown(final EgothorServerApplication application) throws InterruptedException {
        Objects.requireNonNull(application, "application");
        final CountDownLatch shutdownLatch = new CountDownLatch(1);
        final Thread shutdownHook = new Thread(() -> {
            try {
                application.stop();
            } finally {
                shutdownLatch.countDown();
            }
        }, "egothor-server-shutdown");
        Runtime.getRuntime().addShutdownHook(shutdownHook);
        logger.log(Level.INFO, "EGOTHOR server shell daemon is waiting for shutdown.");
        shutdownLatch.await();
    }
}
