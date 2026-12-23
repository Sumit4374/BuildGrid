package io.buildgrid.domain.execution;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * ExecutionResult
 */
public record ExecutionResult(
    UUID executionId,
    ExecutionStatus status,
    Integer exitCode,
    Instant startedAt,
    Instant finishedAt,
    Duration duration,
    Path stdoutFile,
    Path stderrFile,
    String failureReason
) {
    public boolean isSuccessful(){
        return status == ExecutionStatus.SUCCESS;
    }
}