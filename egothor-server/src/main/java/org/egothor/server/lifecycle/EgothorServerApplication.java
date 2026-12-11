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

package org.egothor.server.lifecycle;

import java.time.Clock;
import java.util.List;
import java.util.function.Function;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.internal.http.HttpRuntimeAssembly;
import org.egothor.server.internal.secrets.EnvironmentSecretProvider;
import org.egothor.server.internal.lifecycle.InternalServerService;
import org.egothor.server.internal.lifecycle.InternalServiceRegistry;
import org.egothor.server.internal.lifecycle.OperationalLogInstaller;
import org.egothor.server.internal.lifecycle.ServerRuntimeContext;

/**
 * Lifecycle owner for the EGOTHOR backend server application.
 *
 * <p>The application owns lifecycle state and starts or stops explicitly provided internal
 * services. The default public constructor uses an empty internal service registry for embedded
 * lifecycle tests and controlled composition. Use {@link #routeBackedHttp(EgothorServerConfiguration)}
 * for the exported route-backed HTTP daemon assembly.</p>
 *
 * <p>Instances are thread-safe for lifecycle operations. {@link #start()} and {@link #stop()} are
 * synchronized, repeated start while running is a no-op, repeated stop is a no-op, and starting after
 * stop is rejected.</p>
 */
public final class EgothorServerApplication implements AutoCloseable {

    private static final Handler NO_OPERATION_HANDLER = new NoOperationHandler();

    private final EgothorServerConfiguration configuration;
    private final InternalServiceRegistry serviceRegistry;
    private final Logger logger;
    private final ReentrantLock lifecycleLock;
    private EgothorServerLifecycleState state;
    private EgothorServerReadinessSnapshot readinessSnapshot;
    private Handler operationalLogHandler;

    /**
     * Creates an application shell with no internal services.
     *
     * @param configuration validated server configuration; must not be {@code null}
     */
    public EgothorServerApplication(final EgothorServerConfiguration configuration) {
        this(configuration, List.of(), Logger.getLogger(EgothorServerApplication.class.getName()));
    }

    /**
     * Creates the supported route-backed HTTP server assembly used by the exported launcher.
     *
     * <p>The returned application starts the existing service-backed route families, authentication,
     * authorization, audit, readiness, startup auto-start, and HTTP transport services. It does not
     * terminate direct TLS/mTLS or implement frontend/UI behavior.</p>
     *
     * @param configuration validated server configuration; must not be {@code null}
     * @return route-backed HTTP application
     */
    public static EgothorServerApplication routeBackedHttp(final EgothorServerConfiguration configuration) {
        return routeBackedHttp(configuration, System::getenv);
    }

    /**
     * Creates a route-backed server using the supplied environment source for secret provisioning.
     * The keyring password is read during assembly; the environment provider retains the source
     * for ordinary environment-backed key references during runtime.
     *
     * @param configuration validated server configuration
     * @param environment source of the ZeroEcho keyring password
     * @return route-backed HTTP application that owns the configured keyring provider
     */
    public static EgothorServerApplication routeBackedHttp(
            final EgothorServerConfiguration configuration,
            final Function<String, String> environment) {
        return routeBackedHttp(
                configuration,
                Logger.getLogger(EgothorServerApplication.class.getName()),
                Clock.systemUTC(),
                environment::apply);
    }

    static EgothorServerApplication routeBackedHttp(
            final EgothorServerConfiguration configuration,
            final Logger logger,
            final Clock clock) {
        return routeBackedHttp(configuration, logger, clock, System::getenv);
    }

    static EgothorServerApplication routeBackedHttp(
            final EgothorServerConfiguration configuration,
            final Logger logger,
            final Clock clock,
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        final HttpRuntimeAssembly assembly = HttpRuntimeAssembly.create(configuration, logger, clock, environment);
        final EgothorServerApplication application = new EgothorServerApplication(
                configuration,
                assembly.services(),
                logger);
        assembly.useReadinessSupplier(application::readinessSnapshot);
        return application;
    }

    EgothorServerApplication(
            final EgothorServerConfiguration configuration,
            final List<InternalServerService> services,
            final Logger logger) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.serviceRegistry = new InternalServiceRegistry(services);
        this.logger = Objects.requireNonNull(logger, "logger");
        this.lifecycleLock = new ReentrantLock();
        this.state = EgothorServerLifecycleState.CREATED;
        this.readinessSnapshot = new EgothorServerReadinessSnapshot(
                false,
                EgothorServerLifecycleState.CREATED,
                "EGOTHOR server has not started.");
        this.operationalLogHandler = NO_OPERATION_HANDLER;
    }

    /**
     * Returns the immutable configuration used by this application.
     *
     * @return server configuration
     */
    public EgothorServerConfiguration configuration() {
        return configuration;
    }

    /**
     * Starts the application shell.
     *
     * <p>Calling this method while the application is already running is a no-op. Calling it after
     * stop or after a failed start is rejected to keep lifecycle ownership explicit.</p>
     *
     * @throws IllegalStateException if the application was already stopped or failed
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    public void start() {
        lifecycleLock.lock();
        try {
            if (state == EgothorServerLifecycleState.RUNNING) {
                return;
            }
            if (state == EgothorServerLifecycleState.STOPPED) {
                throw new IllegalStateException("Cannot start EGOTHOR server after stop.");
            }
            if (state == EgothorServerLifecycleState.FAILED) {
                throw new IllegalStateException("Cannot start EGOTHOR server after failed start.");
            }

            try {
                logStartupPosture();
                final Handler installedHandler = OperationalLogInstaller.install(configuration.operationalLogs(), logger);
                operationalLogHandler = installedHandler == null ? NO_OPERATION_HANDLER : installedHandler;
                serviceRegistry.startAll(new ServerRuntimeContext(configuration, logger));
                state = EgothorServerLifecycleState.RUNNING;
                readinessSnapshot = new EgothorServerReadinessSnapshot(
                        true,
                        state,
                        "EGOTHOR server is ready.");
                if (logger.isLoggable(Level.INFO)) {
                    logger.log(Level.INFO, "EGOTHOR server started.");
                }
            } catch (final RuntimeException exception) {
                state = EgothorServerLifecycleState.FAILED;
                readinessSnapshot = new EgothorServerReadinessSnapshot(
                        false,
                        state,
                        "EGOTHOR server failed to start.");
                closeOperationalLogHandler();
                throw exception;
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Stops the application shell.
     *
     * <p>Stopping before start transitions the shell to {@link EgothorServerLifecycleState#STOPPED}.
     * Repeated stops are no-ops. If an internal service reports a stop failure, all remaining
     * started services are still asked to stop, readiness is cleared, the shell transitions to a
     * non-ready stopped state, and the first stop failure is rethrown with later failures attached as
     * suppressed exceptions.</p>
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    public void stop() {
        lifecycleLock.lock();
        try {
            if (state == EgothorServerLifecycleState.STOPPED) {
                return;
            }
            final boolean shouldStopServices =
                    state == EgothorServerLifecycleState.RUNNING || state == EgothorServerLifecycleState.FAILED;
            state = EgothorServerLifecycleState.STOPPED;
            readinessSnapshot = new EgothorServerReadinessSnapshot(
                    false,
                    state,
                    "EGOTHOR server is stopped.");
            RuntimeException stopFailure = null;
            if (shouldStopServices) {
                try {
                    serviceRegistry.stopAll();
                } catch (final RuntimeException exception) {
                    stopFailure = exception;
                }
            }
            closeOperationalLogHandler();
            if (logger.isLoggable(Level.INFO)) {
                logger.log(Level.INFO, "EGOTHOR server stopped.");
            }
            if (stopFailure != null) {
                throw stopFailure;
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Returns the current lifecycle state.
     *
     * @return lifecycle state
     */
    public EgothorServerLifecycleState lifecycleState() {
        lifecycleLock.lock();
        try {
            return state;
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Returns the current readiness snapshot.
     *
     * @return immutable readiness snapshot
     */
    public EgothorServerReadinessSnapshot readinessSnapshot() {
        lifecycleLock.lock();
        try {
            return readinessSnapshot;
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Stops the application shell.
     */
    @Override
    public void close() {
        stop();
    }

    private void logStartupPosture() {
        if (logger.isLoggable(Level.INFO)) {
            logger.log(Level.INFO, "Starting EGOTHOR server with {0}.", configuration.safeOperationalSummary());
        }
        if (configuration.runtimeMode() == EgothorServerRuntimeMode.DEVELOPMENT
                && configuration.accessControlMode() == EgothorAccessControlMode.DEVELOPMENT_INSECURE
                && logger.isLoggable(Level.WARNING)) {
            logger.log(Level.WARNING, "DEVELOPMENT_INSECURE access mode is allowed only for development.");
        }
    }

    private void closeOperationalLogHandler() {
        if (operationalLogHandler == NO_OPERATION_HANDLER) {
            return;
        }
        logger.removeHandler(operationalLogHandler);
        operationalLogHandler.close();
        operationalLogHandler = NO_OPERATION_HANDLER;
    }

    private static final class NoOperationHandler extends Handler {

        @Override
        public void publish(final java.util.logging.LogRecord record) {
            // Sentinel handler is never registered.
        }

        @Override
        public void flush() {
            // Sentinel handler is never registered.
        }

        @Override
        public void close() {
            // Sentinel handler is never registered.
        }
    }
}
