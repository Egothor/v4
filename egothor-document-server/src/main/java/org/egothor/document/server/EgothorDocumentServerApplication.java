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

package org.egothor.document.server;

import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime;
import org.egothor.documentstore.kappa.DocumentServerVerificationReadiness;
import org.egothor.documentstore.kappa.DocumentServerVerificationReadinessReport;
import org.egothor.documentstore.kappa.DocumentServerVerificationReadinessState;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;

/**
 * Lifecycle owner for the EGOTHOR document-server daemon.
 *
 * <p>The application owns the HTTP listener within the Document Server process. The listener
 * serves liveness and readiness probes and, when source-key routes are enabled, provides document
 * storage, current and versioned reads, metadata, snippets, index-from-source, and result-card
 * materialization.</p>
 *
 * <p>Readiness depends on public bearer-token verification material. The daemon validates
 * Document Server bearer tokens, makes source disclosure decisions, and records the required
 * audit before disclosure. The Search Server remains responsible for target-index authorization,
 * mutation, and search.</p>
 *
 * <p>The application serializes changes to lifecycle state. The caller owns this application
 * and must release its listener and readiness resources with {@link #close()} or {@link #stop()}.
 * Use a new application instance to start a listener after shutdown.</p>
 */
public final class EgothorDocumentServerApplication implements AutoCloseable {

    private final EgothorDocumentServerConfiguration configuration;
    private final Clock clock;
    private final Logger logger;
    private final ReentrantLock lifecycleLock;
    private DocumentServerVerificationReadiness readiness;
    private DocumentServerHttpDaemon daemon;
    private boolean started;
    private boolean stopped;

    /**
     * Creates a document-server application.
     *
     * @param configuration validated configuration
     * @throws NullPointerException if {@code configuration} is {@code null}
     */
    public EgothorDocumentServerApplication(final EgothorDocumentServerConfiguration configuration) {
        this(configuration, Clock.systemUTC(), Logger.getLogger(EgothorDocumentServerApplication.class.getName()));
    }

    EgothorDocumentServerApplication(
            final EgothorDocumentServerConfiguration configuration,
            final Clock clock,
            final Logger logger) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.logger = Objects.requireNonNull(logger, "logger");
        this.lifecycleLock = new ReentrantLock();
    }

    /**
     * Probes verification readiness and starts the HTTP listener.
     *
     * <p>A call after a successful start returns immediately, even if the application has
     * since stopped. A call after stopping an instance that never started is rejected.</p>
     *
     * @throws IllegalStateException if the instance was stopped before a successful start
     *         or the HTTP listener cannot be created
     */
    public void start() {
        lifecycleLock.lock();
        try {
            if (started) {
                return;
            }
            if (stopped) {
                throw new IllegalStateException("Cannot start EGOTHOR document-server after stop.");
            }
            readiness = DocumentServerVerificationReadiness.mountedFile(configuration.verificationPolicy(), clock);
            readiness.probe();
            daemon = new DocumentServerHttpDaemon(
                    configuration.bindHost(),
                    configuration.port(),
                    this::probeReadiness,
                    sourceKeyRuntime(),
                    indexFromSourceRuntime());
            daemon.start();
            started = true;
            if (logger.isLoggable(Level.INFO)) {
                logger.log(
                        Level.INFO,
                        "EGOTHOR document-server started: {0}.",
                        DocumentServerSupportabilitySummary.from(configuration).safeSummary());
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    private DocumentServerSourceKeyRuntime sourceKeyRuntime() {
        if (!configuration.sourceKeyRoutes().enabled()) {
            return null;
        }
        return new DocumentServerSourceKeyRuntime(
                configuration.sourceKeyRoutes().runtimeConfiguration(),
                readiness,
                DocumentServerSourceKeyRuntime.appendOnlyAuditFile(configuration.sourceKeyRoutes().auditPath()));
    }

    private DocumentServerIndexFromSourceRuntime indexFromSourceRuntime() {
        if (!configuration.sourceKeyRoutes().enabled()) {
            return null;
        }
        return new DocumentServerIndexFromSourceRuntime(
                configuration.sourceKeyRoutes().runtimeConfiguration(),
                readiness,
                DocumentServerSourceKeyRuntime.appendOnlyAuditFile(configuration.sourceKeyRoutes().auditPath()),
                16_384);
    }

    /**
     * Returns one safe readiness report, probing material when the runtime is active.
     *
     * @return safe readiness report
     */
    public DocumentServerVerificationReadinessReport probeReadiness() {
        lifecycleLock.lock();
        try {
            if (readiness == null) {
                return new DocumentServerVerificationReadinessReport(
                        DocumentServerVerificationReadinessState.UNCONFIGURED,
                        org.egothor.documentstore.kappa.DocumentServerVerificationReadinessReason.UNCONFIGURED,
                        configuration.verificationPolicy().sourceKind(),
                        0,
                        java.time.Duration.ZERO,
                        "",
                        "",
                        configuration.verificationPolicy().issuer(),
                        configuration.verificationPolicy().audience(),
                        "");
            }
            return readiness.probe();
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Reports the local port assigned to the HTTP listener, if it has been created.
     *
     * @return the listener's assigned port, or the configured port before listener creation,
     *         which may be zero to request automatic port assignment
     */
    public int port() {
        lifecycleLock.lock();
        try {
            if (daemon == null) {
                return configuration.port();
            }
            return daemon.port();
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Stops the listener and releases the readiness resources.
     *
     * <p>Repeated calls return immediately.</p>
     */
    public void stop() {
        lifecycleLock.lock();
        try {
            if (stopped) {
                return;
            }
            stopped = true;
            if (daemon != null) {
                daemon.stop();
            }
            if (readiness != null) {
                readiness.stop();
            }
            if (logger.isLoggable(Level.INFO)) {
                logger.log(Level.INFO, "EGOTHOR document-server stopped.");
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Releases the application resources by calling {@link #stop()}.
     */
    @Override
    public void close() {
        stop();
    }
}
