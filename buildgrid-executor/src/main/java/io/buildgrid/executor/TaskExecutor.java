package io.buildgrid.executor;

import io.buildgrid.domain.execution.ExecutionRequest;
import io.buildgrid.domain.execution.ExecutionResult;

/**
 * TaskExecutor
 */
public interface TaskExecutor {

    ExecutionResult execute(ExecutionRequest request);
    
}