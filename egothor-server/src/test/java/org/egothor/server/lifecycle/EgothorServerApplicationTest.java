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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.internal.lifecycle.InternalServerService;
import org.egothor.server.internal.lifecycle.InternalServiceState;
import org.egothor.server.internal.lifecycle.ServerRuntimeContext;
import org.egothor.server.internal.bootstrap.ServerStateBootstrapService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for the public T3 application lifecycle shell.
 */
final class EgothorServerApplicationTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void routeBackedHttpUsesInjectedPasswordAndRejectsMissingPassword() {
        final EgothorServerConfiguration config = new EgothorServerConfiguration(
                temporaryDirectory.resolve("state"), EgothorServerRuntimeMode.DEVELOPMENT,
                8081, "localhost", EgothorAccessControlMode.REQUIRED);
        new ServerStateBootstrapService(Clock.systemUTC(), new SecureRandom(), name -> "test-password")
                .initialize(config, new ByteArrayInputStream("test-token\n".getBytes(StandardCharsets.UTF_8)));
        try (EgothorServerApplication application =
                EgothorServerApplication.routeBackedHttp(config, name -> "test-password")) {
            assertEquals(EgothorServerLifecycleState.CREATED, application.lifecycleState());
        }
        assertThrows(IllegalStateException.class,
                () -> EgothorServerApplication.routeBackedHttp(config, name -> null));
        assertThrows(IllegalStateException.class,
                () -> EgothorServerApplication.routeBackedHttp(config, name -> "wrong-password"));
        assertThrows(NullPointerException.class,
                () -> EgothorServerApplication.routeBackedHttp(null));
    }

    /**
     * Verifies start, readiness, and stop behavior.
     */
    @Test
    void startReadyStopBehavior() {
        final EgothorServerApplication application = new EgothorServerApplication(configuration());

        assertFalse(application.readinessSnapshot().ready());
        assertEquals(EgothorServerLifecycleState.CREATED, application.lifecycleState());

        application.start();

        assertTrue(application.readinessSnapshot().ready());
        assertEquals(EgothorServerLifecycleState.RUNNING, application.lifecycleState());

        application.stop();

        assertFalse(application.readinessSnapshot().ready());
        assertEquals(EgothorServerLifecycleState.STOPPED, application.lifecycleState());
    }

    /**
     * Verifies repeated start while running is a no-op.
     */
    @Test
    void repeatedStartIsNoOp() {
        final CountingService service = new CountingService("service", false);
        final EgothorServerApplication application = new EgothorServerApplication(
                configuration(),
                List.of(service),
                Logger.getLogger("test.repeatedStart"));

        application.start();
        application.start();

        assertEquals(1, service.starts);
        application.stop();
    }

    /**
     * Verifies repeated stop is a no-op.
     */
    @Test
    void repeatedStopIsNoOp() {
        final CountingService service = new CountingService("service", false);
        final EgothorServerApplication application = new EgothorServerApplication(
                configuration(),
                List.of(service),
                Logger.getLogger("test.repeatedStop"));

        application.start();
        application.stop();
        application.stop();

        assertEquals(1, service.stops);
    }

    /**
     * Verifies start after stop is rejected.
     */
    @Test
    void startAfterStopIsRejected() {
        final EgothorServerApplication application = new EgothorServerApplication(configuration());

        application.stop();

        assertThrows(IllegalStateException.class, application::start);
    }

    /**
     * Verifies failed startup leaves readiness false and state failed.
     */
    @Test
    void failedStartLeavesClearState() {
        final EgothorServerApplication application = new EgothorServerApplication(
                configuration(),
                List.of(new CountingService("failing", true)),
                Logger.getLogger("test.failedStart"));

        assertThrows(IllegalStateException.class, application::start);

        assertFalse(application.readinessSnapshot().ready());
        assertEquals(EgothorServerLifecycleState.FAILED, application.lifecycleState());
    }

    /**
     * Verifies a non-{@link IllegalStateException} startup failure unwinds prior services and leaves
     * the public lifecycle state non-ready and failed.
     */
    @Test
    void runtimeStartFailureUnwindsAlreadyStartedServicesAndMarksFailed() {
        final CountingService startedService = new CountingService("started", false);
        final RuntimeException startFailure = new TestLifecycleFailure("unchecked startup failure");
        final CountingService failingService = new CountingService("failing", startFailure, null, null);
        final EgothorServerApplication application = new EgothorServerApplication(
                configuration(),
                List.of(startedService, failingService),
                Logger.getLogger("test.runtimeStartFailure"));

        final RuntimeException exception = assertThrows(RuntimeException.class, application::start);

        assertSame(startFailure, exception);
        assertEquals(1, startedService.starts);
        assertEquals(1, startedService.stops);
        assertEquals(1, failingService.starts);
        assertEquals(0, failingService.stops);
        assertFalse(application.readinessSnapshot().ready());
        assertEquals(EgothorServerLifecycleState.FAILED, application.lifecycleState());
    }

    /**
     * Verifies stop attempts every started service, reports the first stop failure, and records later
     * stop failures as suppressed exceptions.
     */
    @Test
    void stopContinuesAfterFailureAndLeavesApplicationNonReady() {
        final List<String> events = new ArrayList<>();
        final RuntimeException firstStopFailure = new TestLifecycleFailure("stop three");
        final RuntimeException secondStopFailure = new TestLifecycleFailure("stop two");
        final CountingService firstService = new CountingService("one", null, null, events);
        final CountingService secondService = new CountingService("two", null, secondStopFailure, events);
        final CountingService thirdService = new CountingService("three", null, firstStopFailure, events);
        final EgothorServerApplication application = new EgothorServerApplication(
                configuration(),
                List.of(firstService, secondService, thirdService),
                Logger.getLogger("test.stopFailure"));

        application.start();
        final RuntimeException exception = assertThrows(RuntimeException.class, application::stop);

        assertSame(firstStopFailure, exception);
        assertEquals(1, exception.getSuppressed().length);
        assertSame(secondStopFailure, exception.getSuppressed()[0]);
        assertEquals(List.of("start-one", "start-two", "start-three", "stop-three", "stop-two", "stop-one"), events);
        assertEquals(1, firstService.stops);
        assertEquals(1, secondService.stops);
        assertEquals(1, thirdService.stops);
        assertFalse(application.readinessSnapshot().ready());
        assertEquals(EgothorServerLifecycleState.STOPPED, application.lifecycleState());
    }

    private static EgothorServerConfiguration configuration() {
        return new EgothorServerConfiguration(
                Path.of("/srv/egothor"),
                EgothorServerRuntimeMode.DEVELOPMENT,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED);
    }

    private static final class CountingService implements InternalServerService {

        private final String name;
        private final RuntimeException startFailure;
        private final RuntimeException stopFailure;
        private final List<String> events;
        private InternalServiceState state;
        private int starts;
        private int stops;

        CountingService(final String name, final boolean failOnStart) {
            this(
                    name,
                    failOnStart ? new IllegalStateException("Service failed for test.") : null,
                    null,
                    null);
        }

        CountingService(
                final String name,
                final RuntimeException startFailure,
                final RuntimeException stopFailure,
                final List<String> events) {
            this.name = name;
            this.startFailure = startFailure;
            this.stopFailure = stopFailure;
            this.events = events;
            this.state = InternalServiceState.CREATED;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void start(final ServerRuntimeContext context) {
            starts++;
            recordEvent("start");
            if (startFailure != null) {
                state = InternalServiceState.FAILED;
                throw startFailure;
            }
            state = InternalServiceState.RUNNING;
        }

        @Override
        public void stop() {
            stops++;
            recordEvent("stop");
            if (stopFailure != null) {
                state = InternalServiceState.FAILED;
                throw stopFailure;
            }
            state = InternalServiceState.STOPPED;
        }

        @Override
        public InternalServiceState state() {
            return state;
        }

        private void recordEvent(final String action) {
            if (events != null) {
                events.add(action + "-" + name);
            }
        }
    }

    private static final class TestLifecycleFailure extends RuntimeException {

        private static final long serialVersionUID = 1L;

        TestLifecycleFailure(final String message) {
            super(message);
        }
    }
}
