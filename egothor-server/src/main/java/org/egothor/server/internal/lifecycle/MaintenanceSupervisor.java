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

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Lifecycle-owned supervisor for internal server maintenance tasks.
 *
 * <p>The supervisor owns one scheduler for explicitly registered maintenance tasks. It starts and
 * stops through the T3 internal service lifecycle, catches task failures so later ticks can continue,
 * and does not implement maintenance policy itself.</p>
 */
@SuppressWarnings("PMD.AvoidCatchingGenericException")
public final class MaintenanceSupervisor implements InternalServerService {

    /**
     * Default bounded wait used when stopping the maintenance scheduler.
     */
    public static final Duration DEFAULT_STOP_TIMEOUT = Duration.ofSeconds(5L);

    private final List<MaintenanceTask> tasks;
    private final Clock clock;
    private final MaintenanceScheduler scheduler;
    private final Duration stopTimeout;
    private final ReentrantLock lifecycleLock;
    private InternalServiceState state;
    private Logger logger;

    /**
     * Creates a supervisor using a JDK single-thread scheduled executor.
     *
     * @param tasks explicitly registered tasks
     * @param clock clock used to pass deterministic time to tasks
     * @return maintenance supervisor
     */
    public static MaintenanceSupervisor create(final List<MaintenanceTask> tasks, final Clock clock) {
        return new MaintenanceSupervisor(
                tasks,
                clock,
                new JdkMaintenanceScheduler(new MaintenanceThreadFactory()),
                DEFAULT_STOP_TIMEOUT);
    }

    MaintenanceSupervisor(
            final List<MaintenanceTask> tasks,
            final Clock clock,
            final MaintenanceScheduler scheduler,
            final Duration stopTimeout) {
        Objects.requireNonNull(tasks, "tasks");
        this.tasks = List.copyOf(tasks);
        validateTasks(this.tasks);
        this.clock = Objects.requireNonNull(clock, "clock");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.stopTimeout = validateStopTimeout(stopTimeout);
        this.lifecycleLock = new ReentrantLock();
        this.state = InternalServiceState.CREATED;
        this.logger = Logger.getLogger(MaintenanceSupervisor.class.getName());
    }

    @Override
    public String name() {
        return "maintenance-supervisor";
    }

    @Override
    public void start(final ServerRuntimeContext context) {
        Objects.requireNonNull(context, "context");
        lifecycleLock.lock();
        try {
            if (state == InternalServiceState.RUNNING) {
                return;
            }
            if (state == InternalServiceState.STOPPED) {
                throw new IllegalStateException("Cannot restart maintenance supervisor after stop.");
            }
            logger = context.logger();
            for (final MaintenanceTask task : tasks) {
                scheduler.scheduleAtFixedRate(task.name(), () -> runTask(task), task.interval());
            }
            state = InternalServiceState.RUNNING;
        } catch (final RuntimeException exception) {
            state = InternalServiceState.FAILED;
            throw exception;
        } finally {
            lifecycleLock.unlock();
        }
    }

    @Override
    public void stop() {
        lifecycleLock.lock();
        try {
            if (state == InternalServiceState.STOPPED) {
                return;
            }
            try {
                scheduler.stop(stopTimeout);
                state = InternalServiceState.STOPPED;
            } catch (final RuntimeException exception) {
                state = InternalServiceState.FAILED;
                throw exception;
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    @Override
    public InternalServiceState state() {
        lifecycleLock.lock();
        try {
            return state;
        } finally {
            lifecycleLock.unlock();
        }
    }

    private void runTask(final MaintenanceTask task) {
        if (state() != InternalServiceState.RUNNING) {
            return;
        }
        final Instant now = clock.instant();
        try {
            task.run(now);
        } catch (final Throwable exception) {
            logTaskFailure(task, exception);
        }
    }

    private void logTaskFailure(final MaintenanceTask task, final Throwable exception) {
        final Logger activeLogger = logger;
        if (activeLogger.isLoggable(Level.WARNING)) {
            activeLogger.log(
                    Level.WARNING,
                    "Internal maintenance task {0} failed with controlled containment: {1}.",
                    new Object[] {task.name(), exception.getClass().getName()});
        }
    }

    private static void validateTasks(final List<MaintenanceTask> tasks) {
        final Set<String> names = new HashSet<>();
        for (final MaintenanceTask task : tasks) {
            Objects.requireNonNull(task, "tasks contains null");
            final String name = task.name();
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Maintenance task name must not be blank.");
            }
            if (!names.add(name)) {
                throw new IllegalArgumentException("Duplicate maintenance task name: " + name);
            }
            validateInterval(task.interval());
        }
    }

    private static Duration validateInterval(final Duration interval) {
        final Duration validated = Objects.requireNonNull(interval, "interval");
        if (validated.isZero() || validated.isNegative()) {
            throw new IllegalArgumentException("Maintenance task interval must be positive.");
        }
        if (validated.toMillis() <= 0L) {
            throw new IllegalArgumentException("Maintenance task interval must be at least one millisecond.");
        }
        return validated;
    }

    private static Duration validateStopTimeout(final Duration timeout) {
        final Duration validated = Objects.requireNonNull(timeout, "stopTimeout");
        if (validated.isZero() || validated.isNegative()) {
            throw new IllegalArgumentException("Maintenance supervisor stop timeout must be positive.");
        }
        if (validated.toMillis() <= 0L) {
            throw new IllegalArgumentException("Maintenance supervisor stop timeout must be at least one millisecond.");
        }
        return validated;
    }

    @SuppressWarnings("PMD.DoNotUseThreads")
    private static final class MaintenanceThreadFactory implements ThreadFactory {

        private final AtomicInteger sequence = new AtomicInteger();

        @Override
        public Thread newThread(final Runnable runnable) {
            return Thread.ofPlatform()
                    .name("egothor-maintenance-", sequence.incrementAndGet())
                    .daemon(false)
                    .unstarted(runnable);
        }
    }
}
