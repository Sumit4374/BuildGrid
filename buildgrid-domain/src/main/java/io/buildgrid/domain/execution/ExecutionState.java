package io.buildgrid.domain.execution;

/**
 * ExecutionState
 */
public enum ExecutionState {
    QUEUED,
    RUNNING,
    CANCELLING,
    COMPLETED
}