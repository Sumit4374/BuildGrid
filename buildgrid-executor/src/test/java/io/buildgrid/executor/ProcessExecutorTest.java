
package io.buildgrid.executor;

import io.buildgrid.domain.execution.ExecutionRequest;
import io.buildgrid.domain.execution.ExecutionResult;
import io.buildgrid.domain.execution.ExecutionStatus;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ProcessExecutorTest {

    @TempDir
    Path temporaryDirectory;

    private ProcessExecutor executor;

    @BeforeEach
    void setUp() {

        executor = new ProcessExecutor(
                temporaryDirectory.resolve("logs"));
    }

    private ExecutionRequest request(
            List<String> command,
            Duration timeout) {

        return new ExecutionRequest(
                UUID.randomUUID(),
                command,
                temporaryDirectory,
                Map.of(),
                timeout);
    }

    @Test
    void shouldExecuteSuccessfulCommand()
            throws IOException {

        ExecutionRequest request = request(
                List.of("echo", "Hello BuildGrid"),
                Duration.ofSeconds(5));

        ExecutionResult result = executor.execute(request);

        assertEquals(
                ExecutionStatus.SUCCESS,
                result.status());

        assertEquals(0, result.exitCode());

        assertTrue(result.isSuccessful());

        assertEquals(
                "Hello BuildGrid",
                Files.readString(result.stdoutFile()).trim());
    }

    @Test
    void shouldCaptureStandardError()
            throws IOException {

        ExecutionRequest request = request(
                List.of(
                        "sh",
                        "-c",
                        "echo 'Build error' >&2; exit 2"),
                Duration.ofSeconds(5));

        ExecutionResult result = executor.execute(request);

        assertEquals(
                ExecutionStatus.FAILED,
                result.status());

        assertEquals(2, result.exitCode());

        assertEquals(
                "Build error",
                Files.readString(result.stderrFile()).trim());
    }

    @Test
    void shouldTerminateTimedOutProcess() {

        ExecutionRequest request = request(
                List.of("sleep", "10"),
                Duration.ofMillis(300));

        ExecutionResult result = executor.execute(request);

        assertEquals(
                ExecutionStatus.TIMED_OUT,
                result.status());

        assertNull(result.exitCode());

        assertTrue(
                result.duration().compareTo(
                        Duration.ofSeconds(5)) < 0);
    }

    @Test
    void shouldHandleMissingExecutable() {

        ExecutionRequest request = request(
                List.of("nonexistent-buildgrid-executable"),
                Duration.ofSeconds(5));

        ExecutionResult result = executor.execute(request);

        assertEquals(
                ExecutionStatus.INFRASTRUCTURE_ERROR,
                result.status());

        assertNull(result.exitCode());

        assertNotNull(result.failureReason());
    }

    @Test
    void shouldPassEnvironmentVariables()
            throws IOException {

        ExecutionRequest request = new ExecutionRequest(
                UUID.randomUUID(),
                List.of("printenv", "BUILDGRID_TEST"),
                temporaryDirectory,
                Map.of("BUILDGRID_TEST", "enabled"),
                Duration.ofSeconds(5));

        ExecutionResult result = executor.execute(request);

        assertTrue(result.isSuccessful());

        assertEquals(
                "enabled",
                Files.readString(result.stdoutFile()).trim());
    }

    @Test
    void shouldHandleLargeOutputWithoutPipeDeadlock()
            throws IOException {

        ExecutionRequest request = request(
                List.of(
                        "sh",
                        "-c",
                        "head -c 1048576 /dev/zero; " +
                                "head -c 1048576 /dev/zero >&2"),
                Duration.ofSeconds(10));

        ExecutionResult result = executor.execute(request);

        assertTrue(result.isSuccessful());

        assertEquals(
                1048576L,
                Files.size(result.stdoutFile()));

        assertEquals(
                1048576L,
                Files.size(result.stderrFile()));
    }

    @Test
    void shouldRejectDuplicateExecutionDirectory() {

        ExecutionRequest request = request(
                List.of("echo", "BuildGrid"),
                Duration.ofSeconds(5));

        ExecutionResult first = executor.execute(request);

        ExecutionResult second = executor.execute(request);

        assertTrue(first.isSuccessful());

        assertEquals(
                ExecutionStatus.INFRASTRUCTURE_ERROR,
                second.status());
    }
}
