package io.buildgrid.domain.execution;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * ExecutionRequest
 */
public record ExecutionRequest(
    UUID executionId,
    List<String> command,
    Path workingDirectory,
    Map<String,String> environment,
    Duration timeout
) {
    public ExecutionRequest{
        Objects.requireNonNull(executionId, "Execution Id is required");
        Objects.requireNonNull(command, "Command is required");
        Objects.requireNonNull(workingDirectory, "working Directroy is required");
        Objects.requireNonNull(environment, "Environment is required");
        Objects.requireNonNull(timeout, "Duration is Required");
        command = List.copyOf(command);
        environment = Map.copyOf(environment);
        if(command.isEmpty() || command.getFirst().isBlank()){
            throw new IllegalArgumentException(
                "Executable Command cannot be empty"
            );
        }
        if(timeout.isZero() || timeout.isNegative()){
            throw new IllegalArgumentException(
                "TimeOut must be possitive"
            );
        }
        workingDirectory = workingDirectory.toAbsolutePath().normalize();
    }
}