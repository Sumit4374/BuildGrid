
package io.buildgrid.executor;

import io.buildgrid.domain.execution.ExecutionRequest;
import io.buildgrid.domain.execution.ExecutionResult;
import io.buildgrid.domain.execution.ExecutionState;
import io.buildgrid.domain.execution.ExecutionStatus;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ExecutionManagerTest {

        @TempDir
        Path temporaryDirectory;

        private ExecutionRequest request(String... command) {

                return new ExecutionRequest(
                                UUID.randomUUID(),
                                List.of(command),
                                temporaryDirectory,
                                Map.of(),
                                Duration.ofSeconds(10));
        }

        private ExecutionResult result(
                        ExecutionRequest request,
                        ExecutionStatus status) {

                Instant now = Instant.now();

                return new ExecutionResult(
                                request.executionId(),
                                status,
                                status == ExecutionStatus.SUCCESS ? 0 : null,
                                now,
                                now,
                                Duration.ZERO,
                                null,
                                null,
                                null);
        }

        private ExecutionResult await(ExecutionHandle handle)
                        throws Exception {

                return handle.completion()
                                .toCompletableFuture()
                                .get(10, TimeUnit.SECONDS);
        }

        @Test
        void shouldExecuteRealCommandsConcurrently()
                        throws Exception {

                ProcessExecutor executor = new ProcessExecutor(
                                temporaryDirectory.resolve("logs"));

                try (ExecutionManager manager = new ExecutionManager(executor, 2, 4)) {

                        ExecutionHandle first = manager.submit(
                                        request("echo", "First task"));

                        ExecutionHandle second = manager.submit(
                                        request("echo", "Second task"));

                        assertTrue(await(first).isSuccessful());
                        assertTrue(await(second).isSuccessful());

                        assertEquals(0, manager.activeExecutionCount());

                        assertEquals(2, manager.availableExecutionSlots());
                }
        }

        @Test
        void shouldNeverExceedConcurrencyLimit()
                        throws Exception {

                AtomicInteger running = new AtomicInteger();

                AtomicInteger maximumObserved = new AtomicInteger();

                CountDownLatch started = new CountDownLatch(2);

                CountDownLatch release = new CountDownLatch(1);

                TaskExecutor executor = request -> {

                        int current = running.incrementAndGet();

                        maximumObserved.accumulateAndGet(
                                        current,
                                        Math::max);

                        started.countDown();

                        try {

                                if (!release.await(5, TimeUnit.SECONDS)) {

                                        return result(
                                                        request,
                                                        ExecutionStatus.INFRASTRUCTURE_ERROR);
                                }

                                return result(
                                                request,
                                                ExecutionStatus.SUCCESS);

                        } catch (InterruptedException e) {

                                Thread.currentThread().interrupt();

                                return result(
                                                request,
                                                ExecutionStatus.CANCELLED);

                        } finally {

                                running.decrementAndGet();
                        }
                };

                try (ExecutionManager manager = new ExecutionManager(executor, 2, 8)) {

                        List<ExecutionHandle> handles = new ArrayList<>();

                        try {

                                for (int i = 0; i < 10; i++) {

                                        handles.add(
                                                        manager.submit(request("echo", "task")));
                                }

                                assertTrue(
                                                started.await(5, TimeUnit.SECONDS));

                                assertEquals(2, running.get());

                                assertEquals(2, manager.runningSlotCount());

                        } finally {

                                release.countDown();
                        }

                        for (ExecutionHandle handle : handles) {

                                assertTrue(await(handle).isSuccessful());
                        }

                        assertEquals(2, maximumObserved.get());

                        assertEquals(0, manager.activeExecutionCount());

                        assertEquals(2, manager.availableExecutionSlots());
                }
        }

        @Test
        void shouldRejectSubmissionWhenCapacityIsExhausted()
                        throws Exception {

                CountDownLatch release = new CountDownLatch(1);

                TaskExecutor executor = request -> {

                        try {

                                release.await();

                                return result(
                                                request,
                                                ExecutionStatus.SUCCESS);

                        } catch (InterruptedException e) {

                                Thread.currentThread().interrupt();

                                return result(
                                                request,
                                                ExecutionStatus.CANCELLED);
                        }
                };

                try (ExecutionManager manager = new ExecutionManager(executor, 1, 1)) {

                        ExecutionHandle first = manager.submit(
                                        request("echo", "first"));

                        ExecutionHandle second = manager.submit(
                                        request("echo", "second"));

                        try {

                                assertThrows(
                                                RejectedExecutionException.class,
                                                () -> manager.submit(
                                                                request("echo", "third")));

                        } finally {

                                release.countDown();
                        }

                        assertTrue(await(first).isSuccessful());
                        assertTrue(await(second).isSuccessful());

                        // Capacity should be reusable.
                        ExecutionHandle next = manager.submit(
                                        request("echo", "next"));

                        assertTrue(await(next).isSuccessful());
                }
        }

        @Test
        void shouldCancelQueuedExecution()
                        throws Exception {

                CountDownLatch started = new CountDownLatch(1);

                CountDownLatch release = new CountDownLatch(1);

                AtomicInteger invocations = new AtomicInteger();

                TaskExecutor executor = request -> {

                        invocations.incrementAndGet();

                        started.countDown();

                        try {

                                release.await();

                                return result(
                                                request,
                                                ExecutionStatus.SUCCESS);

                        } catch (InterruptedException e) {

                                Thread.currentThread().interrupt();

                                return result(
                                                request,
                                                ExecutionStatus.CANCELLED);
                        }
                };

                try (ExecutionManager manager = new ExecutionManager(executor, 1, 2)) {

                        ExecutionHandle first = manager.submit(
                                        request("echo", "first"));

                        try {

                                assertTrue(
                                                started.await(5, TimeUnit.SECONDS));

                                ExecutionHandle queued = manager.submit(
                                                request("echo", "queued"));

                                assertEquals(
                                                ExecutionState.QUEUED,
                                                queued.state());

                                assertTrue(queued.cancel());

                                assertEquals(
                                                ExecutionStatus.CANCELLED,
                                                await(queued).status());

                                assertEquals(1, invocations.get());

                        } finally {

                                release.countDown();
                        }

                        assertTrue(await(first).isSuccessful());
                }
        }

        @Test
        void shouldCancelRunningExecution()
                        throws Exception {

                CountDownLatch started = new CountDownLatch(1);

                TaskExecutor executor = request -> {

                        started.countDown();

                        try {

                                new CountDownLatch(1).await();

                                return result(
                                                request,
                                                ExecutionStatus.SUCCESS);

                        } catch (InterruptedException e) {

                                Thread.currentThread().interrupt();

                                return result(
                                                request,
                                                ExecutionStatus.CANCELLED);
                        }
                };

                try (ExecutionManager manager = new ExecutionManager(executor, 1, 2)) {

                        ExecutionHandle handle = manager.submit(
                                        request("sleep", "10"));

                        assertTrue(
                                        started.await(5, TimeUnit.SECONDS));

                        assertTrue(manager.cancel(handle.executionId()));

                        assertEquals(
                                        ExecutionStatus.CANCELLED,
                                        await(handle).status());

                        assertEquals(
                                        ExecutionState.COMPLETED,
                                        handle.state());

                        assertEquals(1, manager.availableExecutionSlots());

                        assertFalse(handle.cancel());
                }
        }

        @Test
        void shouldReleaseCapacityAfterExecutorFailure()
                        throws Exception {

                TaskExecutor executor = request -> {

                        throw new IllegalStateException(
                                        "Simulated executor failure");
                };

                try (ExecutionManager manager = new ExecutionManager(executor, 1, 0)) {

                        ExecutionHandle first = manager.submit(
                                        request("echo", "first"));

                        assertEquals(
                                        ExecutionStatus.INFRASTRUCTURE_ERROR,
                                        await(first).status());

                        assertEquals(1, manager.availableExecutionSlots());

                        ExecutionHandle second = manager.submit(
                                        request("echo", "second"));

                        assertEquals(
                                        ExecutionStatus.INFRASTRUCTURE_ERROR,
                                        await(second).status());
                }
        }

        @Test
        void shouldRejectDuplicateActiveExecutionId()
                        throws Exception {

                CountDownLatch release = new CountDownLatch(1);

                TaskExecutor executor = request -> {

                        try {

                                release.await();

                                return result(
                                                request,
                                                ExecutionStatus.SUCCESS);

                        } catch (InterruptedException e) {

                                Thread.currentThread().interrupt();

                                return result(
                                                request,
                                                ExecutionStatus.CANCELLED);
                        }
                };

                try (ExecutionManager manager = new ExecutionManager(executor, 2, 2)) {

                        ExecutionRequest request = request("echo", "task");

                        ExecutionHandle handle = manager.submit(request);

                        try {

                                assertThrows(
                                                IllegalArgumentException.class,
                                                () -> manager.submit(request));

                        } finally {

                                release.countDown();
                        }

                        assertTrue(await(handle).isSuccessful());
                }
        }

        @Test
        void shouldRejectSubmissionsAfterShutdown() throws Exception {

                TaskExecutor executor = request -> result(request, ExecutionStatus.SUCCESS);

                try (ExecutionManager manager = new ExecutionManager(executor, 1, 2)) {

                        manager.shutdown();
                        assertThrows(
                                        RejectedExecutionException.class,
                                        () -> manager.submit(
                                                        request("echo", "task")));
                }
        }

        // @Test
        // void compareSequentialAndConcurrentExecution()
        //                 throws Exception {

        //         ProcessExecutor executor = new ProcessExecutor(
        //                         temporaryDirectory.resolve("benchmark-logs"));

        //         long sequentialStart = System.nanoTime();

        //         for (int i = 0; i < 4; i++) {

        //                 assertTrue(
        //                                 executor.execute(
        //                                                 request("sleep", "2")).isSuccessful());
        //         }

        //         long sequentialDuration = System.nanoTime() - sequentialStart;

        //         long concurrentDuration;

        //         try (ExecutionManager manager = new ExecutionManager(executor, 4, 0)) {

        //                 long concurrentStart = System.nanoTime();

        //                 List<ExecutionHandle> handles = new ArrayList<>();

        //                 for (int i = 0; i < 4; i++) {

        //                         handles.add(
        //                                         manager.submit(request("sleep", "2")));
        //                 }

        //                 for (ExecutionHandle handle : handles) {

        //                         assertTrue(await(handle).isSuccessful());
        //                 }

        //                 concurrentDuration = System.nanoTime() - concurrentStart;
        //         }

        //         System.out.printf(
        //                         "Sequential: %.2f seconds%n",
        //                         sequentialDuration / 1_000_000_000.0);

        //         System.out.printf(
        //                         "Concurrent: %.2f seconds%n",
        //                         concurrentDuration / 1_000_000_000.0);

        //         System.out.printf(
        //                         "Speedup: %.2fx%n",
        //                         (double) sequentialDuration / concurrentDuration);
        // }
}
