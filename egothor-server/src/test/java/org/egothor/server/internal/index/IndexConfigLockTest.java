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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class IndexConfigLockTest {

    @TempDir
    private Path temporaryDirectory;

    @Test
    void stableDetachedLockCoordinatesIndependentCallers() {
        final Path lockFile = temporaryDirectory.resolve("locks/index-config/idx-a.lock");
        try (IndexConfigLock first = IndexConfigLock.acquire(lockFile)) {
            assertNotNull(first);
            assertTrue(Files.isRegularFile(lockFile));
            assertThrows(IndexLifecycleException.class, () -> IndexConfigLock.acquire(lockFile));
            try (IndexConfigLock distinct = IndexConfigLock.acquire(
                    temporaryDirectory.resolve("locks/index-config/idx-b.lock"))) {
                assertNotNull(distinct);
                assertTrue(Files.isRegularFile(temporaryDirectory.resolve("locks/index-config/idx-b.lock")));
            }
        }
        assertTrue(Files.isRegularFile(lockFile));
        try (IndexConfigLock reacquired = IndexConfigLock.acquire(lockFile)) {
            assertNotNull(reacquired);
            assertFalse(Files.exists(temporaryDirectory.resolve("indexes/idx-a")));
        }
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads") // Two real readers prove that neither serializes the other's query.
    void concurrentSearchReadersShareOneLockWhileWriterIsExcluded() throws Exception {
        final Path lockFile = temporaryDirectory.resolve("locks/index-config/idx-concurrent.lock");
        final CountDownLatch bothAcquired = new CountDownLatch(2);
        final CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            final Future<?> first = executor.submit(() -> holdReader(lockFile, bothAcquired, release));
            final Future<?> second = executor.submit(() -> holdReader(lockFile, bothAcquired, release));
            assertTrue(bothAcquired.await(5L, TimeUnit.SECONDS));
            assertThrows(IndexLifecycleException.class, () -> IndexConfigLock.acquire(lockFile));
            release.countDown();
            first.get(5L, TimeUnit.SECONDS);
            second.get(5L, TimeUnit.SECONDS);
        }
        try (IndexConfigLock writer = IndexConfigLock.acquire(lockFile)) {
            assertNotNull(writer);
        }
    }

    @Test
    void independentStoreInstancesShareReadersAndExcludeMutation() {
        final IndexLocalConfigStore first = new IndexLocalConfigStore(temporaryDirectory);
        final IndexLocalConfigStore second = new IndexLocalConfigStore(temporaryDirectory);
        try (IndexConfigLock firstReader = first.acquireSearchLock("idx-shared");
                IndexConfigLock secondReader = second.acquireSearchLock("idx-shared")) {
            assertNotNull(firstReader);
            assertNotNull(secondReader);
            assertThrows(IndexLifecycleException.class, () -> second.acquireLock("idx-shared"));
        }
        try (IndexConfigLock writer = second.acquireLock("idx-shared")) {
            assertNotNull(writer);
        }
    }

    @Test
    @SuppressWarnings("PMD.UseTryWithResources") // The child must remain alive while the parent tests OS lock exclusion.
    void crossProcessReadersCoexistAndExclusiveWriterWaitsForLastReader() throws Exception {
        final Path lockFile = temporaryDirectory.resolve("locks/index-config/idx-process.lock");
        final String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        final Process child = new ProcessBuilder(
                java, "-cp", System.getProperty("java.class.path"),
                IndexConfigLockProbe.class.getName(), lockFile.toString()).start();
        try {
            try (IndexConfigLock localReader = IndexConfigLock.acquireShared(lockFile, Duration.ofSeconds(5L))) {
                assertNotNull(localReader);
                assertEquals("READY", child.inputReader(StandardCharsets.UTF_8).readLine());
            }
            assertThrows(IndexLifecycleException.class, () -> IndexConfigLock.acquire(lockFile));
            child.getOutputStream().write(10);
            child.getOutputStream().flush();
            assertTrue(child.waitFor(5L, TimeUnit.SECONDS));
            assertEquals(0, child.exitValue());
            try (IndexConfigLock writer = IndexConfigLock.acquire(lockFile)) {
                assertNotNull(writer);
            }
        } finally {
            child.getOutputStream().close();
            if (child.isAlive()) {
                child.destroyForcibly();
                assertTrue(child.waitFor(5L, TimeUnit.SECONDS));
            }
        }
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads") // An interrupted waiter must leave the writer's OS lock intact.
    void interruptedReaderDoesNotReleaseActiveWriter() throws Exception {
        final Path lockFile = temporaryDirectory.resolve("locks/index-config/idx-interrupted.lock");
        final CountDownLatch started = new CountDownLatch(1);
        try (IndexConfigLock writer = IndexConfigLock.acquire(lockFile)) {
            assertNotNull(writer);
            final FutureTask<Void> waitingTask = new FutureTask<>(() -> {
                started.countDown();
                assertThrows(IndexLifecycleException.class,
                        () -> IndexConfigLock.acquireShared(lockFile, Duration.ofSeconds(5L)));
                assertTrue(Thread.currentThread().isInterrupted());
                return null;
            });
            final Thread waiting = new Thread(waitingTask);
            waiting.start();
            assertTrue(started.await(5L, TimeUnit.SECONDS));
            waiting.interrupt();
            waiting.join(5_000L);
            assertFalse(waiting.isAlive());
            waitingTask.get(5L, TimeUnit.SECONDS);
            assertThrows(IndexLifecycleException.class, () -> IndexConfigLock.acquire(lockFile));
        }
        try (IndexConfigLock reader = IndexConfigLock.acquireShared(lockFile, Duration.ofSeconds(5L))) {
            assertNotNull(reader);
        }
    }

    @SuppressWarnings("PMD.DoNotUseThreads") // This helper runs only inside the bounded concurrent-reader test.
    private static void holdReader(
            final Path lockFile,
            final CountDownLatch bothAcquired,
            final CountDownLatch release) {
        try (IndexConfigLock reader = IndexConfigLock.acquireShared(lockFile, Duration.ofSeconds(5L))) {
            assertNotNull(reader);
            bothAcquired.countDown();
            assertTrue(release.await(5L, TimeUnit.SECONDS));
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Concurrent reader test was interrupted.", exception);
        }
    }
}
