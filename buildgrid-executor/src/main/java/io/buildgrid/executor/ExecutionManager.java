package io.buildgrid.executor;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import io.buildgrid.domain.execution.ExecutionRequest;
import io.buildgrid.domain.execution.ExecutionResult;
import io.buildgrid.domain.execution.ExecutionStatus;

/**
 * ExecutionManager
 */
public class ExecutionManager implements AutoCloseable{

    private final TaskExecutor taskExecutor;
    private final ExecutorService virtualThreadExecutor;
    private final Semaphore executionSlots;
    private final Semaphore admissionSlots;
    private final ConcurrentMap<UUID,ExecutionHandle> executions = new ConcurrentHashMap<>();
    private final int maxConcurrentExecution;

    private boolean closed;

    ExecutionManager(TaskExecutor taskExecutor, int maxConcurrentExecution, int maxQueuedExecution){
        if(maxConcurrentExecution <= 0){
            throw new IllegalArgumentException(
                "Concurrent Execution should be positive"
            );
        }
        if(maxQueuedExecution < 0){
            throw new IllegalArgumentException(
                "Queued Capacity cannot be negative"
            );
        }
        this.taskExecutor = taskExecutor;
        this.maxConcurrentExecution = maxConcurrentExecution;
        int totalCapacity = Math.addExact(maxConcurrentExecution, maxQueuedExecution);
        this.executionSlots = new Semaphore(maxConcurrentExecution,true);
        this.admissionSlots = new Semaphore(totalCapacity, true);
        this.virtualThreadExecutor = Executors.newVirtualThreadPerTaskExecutor();
    }

    public synchronized ExecutionHandle submit(ExecutionRequest request){
        Objects.requireNonNull(request);
        if(closed){
            throw new RejectedExecutionException(
                "Execution manager is closed"
            );
        }
        if(executions.containsKey(request.executionId())){
            throw new IllegalArgumentException(
                "Execution ID already active: " + request.executionId()
            );
        }
        if(!admissionSlots.tryAcquire()){
            throw new RejectedExecutionException(
                "Execution Capacity Exhausted"
            );
        }
        ExecutionHandle handle = new ExecutionHandle(request.executionId());
        try {
            virtualThreadExecutor.execute(
                () -> runExecution(request,handle)
            );
            executions.put(request.executionId(), handle);
            return handle;
        } catch (RuntimeException exception) {
            executions.remove(
                request.executionId(),handle
            );
            admissionSlots.release();
            throw exception;
        }
    }

    private void runExecution(ExecutionRequest request, ExecutionHandle handle) {
        boolean slotsAcquired = false;
        Instant startedAt = Instant.now();
        long startNano = System.nanoTime();
        ExecutionResult result = null; 
        try {
            if(handle.attachRunner(Thread.currentThread())){
                executionSlots.acquire();
                slotsAcquired = true;
                if(handle.markRunning()){
                    result = Objects.requireNonNull(
                        taskExecutor.execute(request)
                    );
                }
            }
            if(result == null){
                result = createSyntheticResult(request, ExecutionStatus.INFRASTRUCTURE_ERROR, startedAt, startNano, 
                    "Execution ended without results"
                );
            }
        } catch (InterruptedException exception){
            Thread.currentThread().interrupt();
            result = createSyntheticResult(request, ExecutionStatus.CANCELLED, startedAt, startNano,
                "Execution interrupted while waiting"
            );
        } catch (RuntimeException exception){
            result = createSyntheticResult(request, ExecutionStatus.INFRASTRUCTURE_ERROR, startedAt, startNano, 
                exception.toString()
            );
        } finally {
            boolean cancellationRequested = handle.markCompleted();
            if(slotsAcquired){
                executionSlots.release();
            }
            synchronized(this){
                executions.remove(request.executionId(),handle);
                admissionSlots.release();
            }
            if(result == null){
                result = createSyntheticResult(request, ExecutionStatus.INFRASTRUCTURE_ERROR, startedAt, startNano, 
                    "Execution ended without Result"
                );
            }
            if(cancellationRequested && result.status() == ExecutionStatus.CANCELLED){
                result = new ExecutionResult(
                    result.executionId(),
                    ExecutionStatus.CANCELLED,
                    result.exitCode(),
                    result.startedAt(),
                    result.finishedAt(),
                    result.duration(),
                    result.stdoutFile(),
                    result.stderrFile(),
                    "Cancellation Request before result commitment"
                );
            }
            handle.publishResult(result);
        }
    }

    private ExecutionResult createSyntheticResult(
            ExecutionRequest request,
            ExecutionStatus status,
            Instant startedAt,
            long startNanos,
            String reason
    ) {

        return new ExecutionResult(
                request.executionId(),
                status,
                null,
                startedAt,
                Instant.now(),
                Duration.ofNanos(
                        System.nanoTime() - startNanos
                ),
                null,
                null,
                reason
        );
    }

    public Optional<ExecutionHandle> findExecution(UUID executionId) {
        return Optional.ofNullable(executions.get(executionId));
    }

    public boolean cancel(UUID executionId) {
        ExecutionHandle handle = executions.get(executionId);
        return handle != null && handle.cancel();
    }

    public int activeExecutionCount() {
        return executions.size();
    }

    public int availableExecutionSlots() {
        return executionSlots.availablePermits();
    }

    public int runningSlotCount() {
        return maxConcurrentExecution - executionSlots.availablePermits();
    }

    public synchronized void shutdown() {
        if(closed){
            return;
        }
        closed = true;
        executions.values().forEach(ExecutionHandle::cancel);
        virtualThreadExecutor.shutdown();
    }

    public boolean awaitTermination(Duration timeout) throws InterruptedException {
        return virtualThreadExecutor.awaitTermination(
                timeout.toNanos(),
                TimeUnit.NANOSECONDS
        );
    }

    @Override
    public void close() {
        shutdown();
        try {
            if(!awaitTermination(Duration.ofSeconds(10))){
                throw new IllegalStateException(
                    "Execution did not terminate within shutdown deadline"
                );
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                "Interrupted while shutting down execution manager", exception
            );
        }
    }

    
}
