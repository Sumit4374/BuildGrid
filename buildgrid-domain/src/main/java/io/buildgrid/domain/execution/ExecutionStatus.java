package io.buildgrid.domain.execution;

/**
 * ExecutionStatus
 */
public enum ExecutionStatus {
    SUCCESS,
    FAILED,
    TIMED_OUT,
    CANCELLED,
    INFRASTRUCTURE_ERROR
}