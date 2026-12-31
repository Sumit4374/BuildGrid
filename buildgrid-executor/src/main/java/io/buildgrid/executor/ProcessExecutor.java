package io.buildgrid.executor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

import io.buildgrid.domain.execution.ExecutionRequest;
import io.buildgrid.domain.execution.ExecutionResult;
import io.buildgrid.domain.execution.ExecutionStatus;

/**
 * ProcessExecutor
 */
public class ProcessExecutor implements TaskExecutor {

    private final Path logDirectory;
    private final boolean inheritEnvironment;

    public ProcessExecutor(Path logDirectory){
        this(logDirectory,true);
    }

    public ProcessExecutor(Path logDirectory, boolean inheritEnvironment){
        this.logDirectory = Objects.requireNonNull(
            logDirectory
        ).toAbsolutePath().normalize();
        this.inheritEnvironment = inheritEnvironment;
    }

    @Override
    public ExecutionResult execute(ExecutionRequest request) {
        Instant startedAt = Instant.now();
        long startNanos = System.nanoTime();
        Path executionDirectory = logDirectory.resolve(
            request.executionId().toString()
        );
        Path stdoutfile = executionDirectory.resolve("stdout.log");
        Path stderrfile = executionDirectory.resolve("stderr.log");
        Process process = null;
        try {
            validateWorkingDirectory(request.workingDirectory());
            Files.createDirectories(logDirectory);
            Files.createDirectory(executionDirectory);
            ProcessBuilder builder = new ProcessBuilder(
                request.command()
            );
            builder.directory(
                request.workingDirectory().toFile()
            );
            if (!inheritEnvironment) {
                builder.environment().clear();
            }
            builder.environment().putAll(
                request.environment()
            );
            builder.redirectOutput(stdoutfile.toFile());
            builder.redirectError(stderrfile.toFile());
            process = builder.start();
            process.getOutputStream().close();
            boolean completed = process.waitFor(
                request.timeout().toMillis(),
                TimeUnit.MILLISECONDS
            );
            if(!completed){
                ProcessTreeTerminator.terminate(process);
                return createResult(
                    request,
                    ExecutionStatus.TIMED_OUT,
                    null,
                    startedAt,
                    startNanos,
                    stdoutfile,
                    stderrfile,
                    "Execution timed out after " + request.timeout().toMillis() + " ms"
                );
            }
            int exitCode = process.exitValue();
            ExecutionStatus status = exitCode == 0 ? ExecutionStatus.SUCCESS : ExecutionStatus.FAILED;
            return  createResult(
                request,
                status,
                exitCode,
                startedAt,
                startNanos,
                stdoutfile,
                stderrfile,
                exitCode == 0? null : "Exited with code: " + exitCode 
            );
        } catch (InterruptedException exception) {
            ProcessTreeTerminator.terminate(process);
            Thread.currentThread().interrupt();
            return createResult(
                request,
                ExecutionStatus.CANCELLED,
                null,
                startedAt,
                startNanos,
                stdoutfile,
                stderrfile,
                "Execution thread was interrupted"
            );
        } catch (IOException | IllegalArgumentException exception) {
            if(process != null){
                ProcessTreeTerminator.terminate(process);
            }
            return createResult(
                request,
                ExecutionStatus.INFRASTRUCTURE_ERROR,
                null,
                startedAt,
                startNanos,
                stdoutfile,
                stderrfile,
                exception.getMessage()
            );
        }
    }

    private void validateWorkingDirectory(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            throw new IOException(
                "Invalid working directory: " + directory
            );
        }
    }

    private ExecutionResult createResult(
            ExecutionRequest request,
            ExecutionStatus status,
            Integer exitCode,
            Instant startedAt,
            long startNanos,
            Path stdoutFile,
            Path stderrFile,
            String failureReason
    ) {

        return new ExecutionResult(
                request.executionId(),
                status,
                exitCode,
                startedAt,
                Instant.now(),
                Duration.ofNanos(
                        System.nanoTime() - startNanos
                ),
                stdoutFile,
                stderrFile,
                failureReason
        );
    }
    
}
