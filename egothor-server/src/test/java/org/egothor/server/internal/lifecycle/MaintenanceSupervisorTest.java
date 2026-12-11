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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.junit.jupiter.api.Test;

/**
 * Deterministic tests for the lifecycle-owned maintenance supervisor.
 */
final class MaintenanceSupervisorTest {

    private static final Instant NOW = Instant.parse("2026-06-07T12:00:00Z");
    private static final Duration INTERVAL = Duration.ofMinutes(1L);

    @Test
    void supervisorSchedulesRegisteredTaskAndManualTickInvokesIt() {
        final ManualScheduler scheduler = new ManualScheduler();
        final RecordingTask task = new RecordingTask("idle-cleanup", INTERVAL);
        final MaintenanceSupervisor supervisor = supervisor(List.of(task), scheduler);

        supervisor.start(context());
        scheduler.tickAll();

        assertEquals(InternalServiceState.RUNNING, supervisor.state());
        assertEquals(1, scheduler.scheduledCount());
        assertEquals("idle-cleanup", scheduler.scheduledName(0));
        assertEquals(INTERVAL, scheduler.scheduledInterval(0));
        assertEquals(List.of(NOW), task.invocations);
    }

    @Test
    void stopPreventsFutureInvocations() {
        final ManualScheduler scheduler = new ManualScheduler();
        final RecordingTask task = new RecordingTask("idle-cleanup", INTERVAL);
        final MaintenanceSupervisor supervisor = supervisor(List.of(task), scheduler);

        supervisor.start(context());
        supervisor.stop();
        scheduler.tickAll();

        assertEquals(InternalServiceState.STOPPED, supervisor.state());
        assertEquals(1, scheduler.stops);
        assertEquals(0, task.invocations.size());
    }

    @Test
    void throwingTaskDoesNotKillFutureExecutions() {
        final ManualScheduler scheduler = new ManualScheduler();
        final RecordingTask task = new RecordingTask("idle-cleanup", INTERVAL);
        task.failNext = true;
        final MaintenanceSupervisor supervisor = supervisor(List.of(task), scheduler);

        supervisor.start(context());
        scheduler.tickAll();
        scheduler.tickAll();

        assertEquals(1, task.failures);
        assertEquals(List.of(NOW), task.invocations);
        assertEquals(InternalServiceState.RUNNING, supervisor.state());
    }

    @Test
    void throwingTaskLogsOnlySafeFailureClassification() {
        final ManualScheduler scheduler = new ManualScheduler();
        final RecordingLogHandler handler = new RecordingLogHandler();
        final Logger logger = Logger.getLogger("test.maintenanceSupervisor.failure");
        logger.setUseParentHandlers(false);
        logger.addHandler(handler);
        final MaintenanceSupervisor supervisor = supervisor(
                List.of(new SensitiveFailureTask()),
                scheduler);

        try {
            supervisor.start(context(logger));
            scheduler.tickAll();
        } finally {
            logger.removeHandler(handler);
        }

        assertEquals(1, handler.records.size());
        final LogRecord record = handler.records.getFirst();
        assertEquals(Level.WARNING, record.getLevel());
        assertEquals("Internal maintenance task {0} failed with controlled containment: {1}.", record.getMessage());
        assertEquals("sensitive-task", record.getParameters()[0]);
        assertEquals(IllegalStateException.class.getName(), record.getParameters()[1]);
    }

    @Test
    void registryStartsSupervisorAfterDependencyAndStopsItBeforeDependency() {
        final List<String> events = new ArrayList<>();
        final ManualScheduler scheduler = new ManualScheduler(events);
        final MaintenanceSupervisor supervisor = supervisor(
                List.of(new RecordingTask("idle-cleanup", INTERVAL)),
                scheduler);
        final InternalServerService dependency = new OrderedService("index-lifecycle", events);
        final InternalServiceRegistry registry = new InternalServiceRegistry(List.of(dependency, supervisor));

        registry.startAll(context());
        registry.stopAll();

        assertEquals(List.of(
                "start-index-lifecycle",
                "start-maintenance-supervisor",
                "stop-maintenance-supervisor",
                "stop-index-lifecycle"), events);
    }

    @Test
    void duplicateTaskNamesAreRejected() {
        final ManualScheduler scheduler = new ManualScheduler();

        assertThrows(IllegalArgumentException.class, () -> supervisor(List.of(
                new RecordingTask("duplicate", INTERVAL),
                new RecordingTask("duplicate", INTERVAL)), scheduler));
    }

    private static MaintenanceSupervisor supervisor(
            final List<MaintenanceTask> tasks,
            final ManualScheduler scheduler) {
        return new MaintenanceSupervisor(
                tasks,
                Clock.fixed(NOW, ZoneOffset.UTC),
                scheduler,
                Duration.ofSeconds(1L));
    }

    private static ServerRuntimeContext context() {
        return context(Logger.getLogger("test.maintenanceSupervisor"));
    }

    private static ServerRuntimeContext context(final Logger logger) {
        return new ServerRuntimeContext(
                new EgothorServerConfiguration(
                        Path.of("/srv/egothor"),
                        EgothorServerRuntimeMode.DEVELOPMENT,
                        8080,
                        "",
                        EgothorAccessControlMode.REQUIRED),
                logger);
    }

    private static final class ManualScheduler implements MaintenanceScheduler {

        private final List<ScheduledCommand> commands;
        private final List<String> events;
        private boolean stopped;
        private int stops;

        ManualScheduler() {
            this(null);
        }

        ManualScheduler(final List<String> events) {
            this.commands = new ArrayList<>();
            this.events = events;
        }

        @Override
        public void scheduleAtFixedRate(final String taskName, final Runnable command, final Duration interval) {
            commands.add(new ScheduledCommand(taskName, command, interval));
            if (events != null && commands.size() == 1) {
                events.add("start-maintenance-supervisor");
            }
        }

        @Override
        public void stop(final Duration timeout) {
            Objects.requireNonNull(timeout, "timeout");
            stopped = true;
            stops++;
            if (events != null) {
                events.add("stop-maintenance-supervisor");
            }
        }

        void tickAll() {
            if (stopped) {
                return;
            }
            final List<ScheduledCommand> snapshot = List.copyOf(commands);
            for (final ScheduledCommand command : snapshot) {
                command.command().run();
            }
        }

        int scheduledCount() {
            return commands.size();
        }

        String scheduledName(final int index) {
            return commands.get(index).taskName();
        }

        Duration scheduledInterval(final int index) {
            return commands.get(index).interval();
        }
    }

    private record ScheduledCommand(String taskName, Runnable command, Duration interval) {

        ScheduledCommand {
            taskName = Objects.requireNonNull(taskName, "taskName");
            command = Objects.requireNonNull(command, "command");
            interval = Objects.requireNonNull(interval, "interval");
        }
    }

    private static final class RecordingTask implements MaintenanceTask {

        private final String name;
        private final Duration interval;
        private final List<Instant> invocations;
        private boolean failNext;
        private int failures;

        RecordingTask(final String name, final Duration interval) {
            this.name = name;
            this.interval = interval;
            this.invocations = new ArrayList<>();
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public Duration interval() {
            return interval;
        }

        @Override
        public void run(final Instant now) {
            if (failNext) {
                failNext = false;
                failures++;
                throw new IllegalStateException("Controlled test maintenance failure.");
            }
            invocations.add(now);
        }
    }

    private static final class OrderedService implements InternalServerService {

        private final String name;
        private final List<String> events;
        private InternalServiceState state;

        OrderedService(final String name, final List<String> events) {
            this.name = name;
            this.events = events;
            this.state = InternalServiceState.CREATED;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void start(final ServerRuntimeContext context) {
            events.add("start-" + name);
            state = InternalServiceState.RUNNING;
        }

        @Override
        public void stop() {
            events.add("stop-" + name);
            state = InternalServiceState.STOPPED;
        }

        @Override
        public InternalServiceState state() {
            return state;
        }
    }

    private static final class SensitiveFailureTask implements MaintenanceTask {

        @Override
        public String name() {
            return "sensitive-task";
        }

        @Override
        public Duration interval() {
            return INTERVAL;
        }

        @Override
        public void run(final Instant now) {
            throw new IllegalStateException("SECRET.VALUE");
        }
    }

    private static final class RecordingLogHandler extends Handler {

        private final List<LogRecord> records = new ArrayList<>();

        @Override
        public void publish(final LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {
            // No buffered output.
        }

        @Override
        public void close() {
            records.clear();
        }
    }
}
