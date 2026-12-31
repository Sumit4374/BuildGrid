package io.buildgrid.executor;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import io.buildgrid.domain.execution.ExecutionResult;
import io.buildgrid.domain.execution.ExecutionState;

/**
 * ExecutionHandle
 */
public class ExecutionHandle {

    private final UUID executionId;

    private final CompletableFuture<ExecutionResult> completion = new CompletableFuture<>();
    private volatile ExecutionState state = ExecutionState.QUEUED;
    private Thread runner;
    
    ExecutionHandle(UUID executionId){
        this.executionId = executionId;
    }

    public UUID executionId(){
        return executionId;
    }
    public ExecutionState state(){
        return state;
    }
    public CompletionStage<ExecutionResult> completion(){
        return completion.minimalCompletionStage();
    }    

    synchronized boolean attachRunner(Thread runner){
        if(state != ExecutionState.QUEUED){
            return false;
        }
        this.runner = runner;
        return true;
    }

    synchronized boolean markRunning(){
        if(state != ExecutionState.QUEUED){
            return false;
        }
        this.state = ExecutionState.RUNNING;
        return true;
    }

    public synchronized boolean cancel(){
        if(state == ExecutionState.COMPLETED || state == ExecutionState.CANCELLING){
            return false;
        }
        this.state = ExecutionState.CANCELLING;
        if(runner != null){
            runner.interrupt();
        }
        return true;
    }
    
    synchronized boolean markCompleted(){
        boolean completed = state == ExecutionState.CANCELLING;
        state = ExecutionState.COMPLETED;
        runner = null;
        return completed;
    }

    void publishResult(ExecutionResult result){
        completion.complete(result);
    }
}