
package io.buildgrid.executor.maven;

import io.buildgrid.domain.execution.ExecutionResult;
import io.buildgrid.domain.execution.ExecutionStatus;
import io.buildgrid.executor.workspace.SourceTreeCopier;
import io.buildgrid.executor.workspace.Workspace;
import io.buildgrid.executor.workspace.WorkspaceManager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.*;

class MavenBuildExecutorTest {

    @TempDir
    Path temporaryDirectory;

    private MavenCommandBuilder commandBuilder() {

        return new MavenCommandBuilder(

                Path.of(System.getProperty(
                        "buildgrid.maven",
                        "/usr/bin/mvn"
                )),

                Path.of(System.getProperty(
                        "buildgrid.java.home", System.getProperty("java.home")))
        );
    }

    private MavenBuildExecutor createExecutor(
            WorkspaceManager workspaceManager
    ) {

        return new MavenBuildExecutor(
                workspaceManager,
                commandBuilder(),
                temporaryDirectory.resolve("logs"),
                2,
                4
        );
    }

    @Test
    void shouldBuildRealMultiModuleProject()
            throws Exception {

        Path base = Path.of(System.getProperty("basedir", "."))
                .toAbsolutePath().normalize();
        Path root = base.endsWith("buildgrid-executor") ? base.getParent() : base;
        Path fixture = Path.of(System.getProperty(
                "buildgrid.example",
                root.resolve("examples/banking-application").toString()));
        assertTrue(Files.isRegularFile(fixture.resolve("pom.xml")),
                () -> "Missing banking fixture POM at " + fixture.toAbsolutePath());
        Path exampleProject = fixture.toRealPath();

        Path source = Files.createDirectory(
                temporaryDirectory.resolve("project")
        );

        new SourceTreeCopier().copy(
                exampleProject,
                source
        );

        WorkspaceManager workspaceManager =
                new WorkspaceManager(
                        temporaryDirectory.resolve("workspaces")
                );

        UUID executionId = UUID.randomUUID();

        MavenBuildRequest request = new MavenBuildRequest(
                executionId,
                source,
                List.of("payment"),
                MavenBuildRequest.Goal.INSTALL,
                true,
                Duration.ofMinutes(10)
        );

        try (MavenBuildExecutor executor =
                     createExecutor(workspaceManager)) {

            MavenBuildExecutor.BuildHandle handle =
                    executor.submit(request);

            ExecutionResult result = handle.completion()
                    .toCompletableFuture()
                    .get(11, TimeUnit.MINUTES);

            assertEquals(
                    ExecutionStatus.SUCCESS,
                    result.status(),
                    () -> "Inspect logs at " + result.stdoutFile() + " and " + result.stderrFile()
            );

            assertEquals(0, result.exitCode());

            Workspace workspace = handle.workspace();

            Path commonJar = workspace.sourceDirectory()
                    .resolve("common/target/common-1.0.0.jar");

            Path paymentJar = workspace.sourceDirectory()
                    .resolve("payment/target/payment-1.0.0.jar");

            assertTrue(Files.isRegularFile(commonJar));

            assertTrue(Files.isRegularFile(paymentJar));

            // Verify the JARs contain real compiled classes.
            try (JarFile jar = new JarFile(commonJar.toFile())) {

                assertNotNull(
                        jar.getJarEntry(
                                "io/buildgrid/example/common/Money.class"
                        )
                );
            }

            try (JarFile jar = new JarFile(paymentJar.toFile())) {

                assertNotNull(
                        jar.getJarEntry(
                                "io/buildgrid/example/payment/PaymentService.class"
                        )
                );
            }

            // Verify the prerequisite artifact was installed.
            Path installedJar = workspace.mavenRepository()
                    .resolve(
                            "io/buildgrid/example/common/1.0.0/common-1.0.0.jar"
                    );

            assertTrue(Files.isRegularFile(installedJar));

            assertEquals(
                    -1L,
                    Files.mismatch(commonJar, installedJar)
            );

            // Verify an actual test report was produced.
            Path testReport = workspace.sourceDirectory()
                    .resolve(
                            "payment/target/surefire-reports/"
                            + "TEST-io.buildgrid.example.payment.PaymentServiceTest.xml"
                    );

            assertTrue(Files.isRegularFile(testReport));

            String report = Files.readString(testReport);

            assertTrue(report.contains("tests=\"1\""));

            assertTrue(report.contains("failures=\"0\""));

            assertTrue(report.contains("errors=\"0\""));

            // Verify the original source was not modified.
            assertFalse(
                    Files.exists(source.resolve("payment/target"))
            );

            assertFalse(
                    Files.exists(source.resolve("common/target"))
            );

            workspaceManager.cleanup(executionId);

            assertFalse(workspaceManager.exists(executionId));

            // Execution logs survive workspace deletion.
            assertTrue(Files.isRegularFile(result.stdoutFile()));
        }
    }

    @Test
    void shouldReportInvalidMavenProject()
            throws Exception {

        Path source = Files.createDirectory(
                temporaryDirectory.resolve("invalid-project")
        );

        Files.writeString(
                source.resolve("pom.xml"),
                "<invalid-pom>"
        );

        WorkspaceManager workspaceManager =
                new WorkspaceManager(
                        temporaryDirectory.resolve("workspaces")
                );

        MavenBuildRequest request = new MavenBuildRequest(
                UUID.randomUUID(),
                source,
                List.of(),
                MavenBuildRequest.Goal.VERIFY,
                false,
                Duration.ofMinutes(2)
        );

        try (MavenBuildExecutor executor =
                     createExecutor(workspaceManager)) {

            var handle = executor.submit(request);

            ExecutionResult result = handle.completion()
                    .toCompletableFuture()
                    .get(3, TimeUnit.MINUTES);

            assertEquals(
                    ExecutionStatus.FAILED,
                    result.status()
            );

            assertNotNull(result.exitCode());

            assertNotEquals(0, result.exitCode());

            String output = Files.readString(result.stdoutFile()) + "\n"
                    + Files.readString(result.stderrFile());
            assertTrue(output.contains("Non-readable POM")
                    || output.contains("Non-parseable POM"), output);
            assertTrue(output.contains("<invalid-pom>"), output);

            assertTrue(
                    workspaceManager.exists(request.executionId())
            );

            workspaceManager.cleanup(request.executionId());
        }
    }

    @Test
    void shouldCleanupWorkspaceWhenPomIsMissing()
            throws Exception {

        Path source = Files.createDirectory(
                temporaryDirectory.resolve("empty-project")
        );

        WorkspaceManager workspaceManager =
                new WorkspaceManager(
                        temporaryDirectory.resolve("workspaces")
                );

        UUID executionId = UUID.randomUUID();

        MavenBuildRequest request = new MavenBuildRequest(
                executionId,
                source,
                List.of(),
                MavenBuildRequest.Goal.VERIFY,
                false,
                Duration.ofMinutes(1)
        );

        try (MavenBuildExecutor executor =
                     createExecutor(workspaceManager)) {

            assertThrows(
                    java.io.IOException.class,
                    () -> executor.submit(request)
            );

            assertFalse(workspaceManager.exists(executionId));
        }
    }

    @Test
    void shouldCleanupWorkspaceWhenSubmissionIsRejected()
            throws Exception {

        Path source = Files.createDirectory(
                temporaryDirectory.resolve("project")
        );

        Files.writeString(
                source.resolve("pom.xml"),
                "<project/>"
        );

        WorkspaceManager workspaceManager =
                new WorkspaceManager(
                        temporaryDirectory.resolve("workspaces")
                );

        UUID executionId = UUID.randomUUID();

        MavenBuildRequest request = new MavenBuildRequest(
                executionId,
                source,
                List.of(),
                MavenBuildRequest.Goal.VERIFY,
                false,
                Duration.ofMinutes(1)
        );

        try (MavenBuildExecutor executor =
                     createExecutor(workspaceManager)) {

            executor.close();

            assertThrows(
                    RejectedExecutionException.class,
                    () -> executor.submit(request)
            );

            assertFalse(workspaceManager.exists(executionId));
        }
    }

    @Test
    void shouldRejectModulePathTraversal() {

        assertThrows(
                IllegalArgumentException.class,

                () -> new MavenBuildRequest(
                        UUID.randomUUID(),
                        temporaryDirectory,
                        List.of("../outside"),
                        MavenBuildRequest.Goal.INSTALL,
                        false,
                        Duration.ofMinutes(1)
                )
        );
    }
}
