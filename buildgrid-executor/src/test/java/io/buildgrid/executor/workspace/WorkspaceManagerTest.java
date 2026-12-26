
package io.buildgrid.executor.workspace;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class WorkspaceManagerTest {

    @TempDir
    Path temporaryDirectory;

    private WorkspaceManager manager;

    private Path source;

    @BeforeEach
    void setUp() throws Exception {

        manager = new WorkspaceManager(
                temporaryDirectory.resolve("workspaces")
        );

        source = Files.createDirectory(
                temporaryDirectory.resolve("project")
        );

        Files.writeString(
                source.resolve("pom.xml"),
                "<project>example</project>"
        );

        Files.createDirectories(
                source.resolve("src/main/java")
        );

        Files.writeString(
                source.resolve("src/main/java/Main.java"),
                "class Main {}"
        );
    }

    @Test
    void shouldCreateWorkspaceStructure() {

        UUID executionId = UUID.randomUUID();

        Workspace workspace = manager.create(executionId);

        assertEquals(
                executionId,
                workspace.executionId()
        );

        assertTrue(
                Files.isDirectory(workspace.rootDirectory())
        );

        assertTrue(
                Files.isDirectory(workspace.sourceDirectory())
        );

        assertTrue(
                Files.isDirectory(workspace.mavenRepository())
        );

        assertTrue(
                Files.isDirectory(workspace.artifactDirectory())
        );

        assertTrue(
                Files.isDirectory(workspace.temporaryDirectory())
        );
    }

    @Test
    void shouldCopySourceFiles() throws Exception {

        Workspace workspace = manager.prepare(
                UUID.randomUUID(),
                source
        );

        assertEquals(
                "<project>example</project>",
                Files.readString(
                        workspace.sourceDirectory()
                                .resolve("pom.xml")
                )
        );

        assertTrue(
                Files.exists(
                        workspace.sourceDirectory()
                                .resolve("src/main/java/Main.java")
                )
        );
    }

    @Test
    void shouldExcludeGeneratedDirectories()
            throws Exception {

        Files.createDirectory(
                source.resolve("target")
        );

        Files.writeString(
                source.resolve("target/old.jar"),
                "stale artifact"
        );

        Files.createDirectory(
                source.resolve(".git")
        );

        Workspace workspace = manager.prepare(
                UUID.randomUUID(),
                source
        );

        assertFalse(
                Files.exists(
                        workspace.sourceDirectory()
                                .resolve("target")
                )
        );

        assertFalse(
                Files.exists(
                        workspace.sourceDirectory()
                                .resolve(".git")
                )
        );
    }

    @Test
    void shouldIsolateIndependentWorkspaces()
            throws Exception {

        Workspace first = manager.prepare(
                UUID.randomUUID(),
                source
        );

        Workspace second = manager.prepare(
                UUID.randomUUID(),
                source
        );

        Files.writeString(
                first.sourceDirectory().resolve("pom.xml"),
                "modified by first execution"
        );

        assertEquals(
                "<project>example</project>",
                Files.readString(
                        second.sourceDirectory()
                                .resolve("pom.xml")
                )
        );

        assertEquals(
                "<project>example</project>",
                Files.readString(
                        source.resolve("pom.xml")
                )
        );
    }

    @Test
    void shouldRejectDuplicateWorkspaceId() {

        UUID executionId = UUID.randomUUID();

        Workspace first = manager.create(executionId);

        assertThrows(
                WorkspaceException.class,
                () -> manager.create(executionId)
        );

        // Failed allocation must not delete the original.
        assertTrue(
                Files.exists(first.rootDirectory())
        );
    }

    @Test
    void shouldCleanupWorkspace() {

        UUID executionId = UUID.randomUUID();

        Workspace workspace = manager.prepare(
                executionId,
                source
        );

        try {
            manager.cleanup(executionId);
        } catch (IOException e) {}

        assertFalse(
                Files.exists(workspace.rootDirectory())
        );

        assertFalse(manager.exists(executionId));

        // Original source must remain untouched.
        assertTrue(Files.exists(source));
    }

    @Test
    void shouldAllowRepeatedCleanup() {

        UUID executionId = UUID.randomUUID();

        manager.create(executionId);

        try {
            manager.cleanup(executionId);
        } catch (IOException e) {}

        assertDoesNotThrow(
                () -> manager.cleanup(executionId)
        );
    }

    @Test
    void shouldRejectPathTraversal() {

        Workspace workspace = manager.create(
                UUID.randomUUID()
        );

        assertThrows(
                WorkspaceException.class,
                () -> SafePathResolver.resolve(
                        workspace.sourceDirectory(),
                        "../../outside.txt"
                )
        );
    }

    @Test
    void shouldRejectAbsolutePaths() {

        Workspace workspace = manager.create(
                UUID.randomUUID()
        );

        assertThrows(
                WorkspaceException.class,
                () -> SafePathResolver.resolve(
                        workspace.sourceDirectory(),
                        "/etc/passwd"
                )
        );
    }

    @Test
    void shouldResolveValidRelativePath() {

        Workspace workspace = manager.create(
                UUID.randomUUID()
        );

        Path resolved = SafePathResolver.resolve(
                workspace.sourceDirectory(),
                "target/application.jar"
        );

        assertEquals(
                workspace.sourceDirectory()
                        .resolve("target/application.jar"),
                resolved
        );
    }

    @Test
    void shouldRejectSymbolicLinksDuringCopy()
            throws Exception {

        Path externalFile = Files.writeString(
                temporaryDirectory.resolve("external.txt"),
                "external content"
        );

        Files.createSymbolicLink(
                source.resolve("external-link"),
                externalFile
        );

        UUID executionId = UUID.randomUUID();

        assertThrows(
                WorkspaceException.class,
                () -> manager.prepare(executionId, source)
        );

        // Failed preparation must roll back its workspace.
        assertFalse(manager.exists(executionId));

        assertTrue(Files.exists(externalFile));
    }

    @Test
    void shouldRejectSymbolicLinksDuringResolution()
            throws Exception {

        Workspace workspace = manager.create(
                UUID.randomUUID()
        );

        Files.createSymbolicLink(
                workspace.sourceDirectory()
                        .resolve("external"),
                temporaryDirectory
        );

        assertThrows(
                WorkspaceException.class,
                () -> SafePathResolver.resolve(
                        workspace.sourceDirectory(),
                        "external/file.txt"
                )
        );
    }

    @Test
    void shouldCleanupWithoutFollowingSymbolicLinks()
            throws Exception {

        Path externalFile = Files.writeString(
                temporaryDirectory.resolve("important.txt"),
                "preserve this"
        );

        Workspace workspace = manager.create(
                UUID.randomUUID()
        );

        Files.createSymbolicLink(
                workspace.sourceDirectory().resolve("link"),
                externalFile
        );

        manager.cleanup(workspace.executionId());

        assertTrue(Files.exists(externalFile));

        assertEquals(
                "preserve this",
                Files.readString(externalFile)
        );
    }

    @Test
    void shouldAllowOnlyOneConcurrentAllocation()
            throws Exception {

        UUID executionId = UUID.randomUUID();

        CountDownLatch start = new CountDownLatch(1);

        try (var executor =
                     Executors.newVirtualThreadPerTaskExecutor()) {

            var first = executor.submit(() -> {

                start.await();

                try {

                    manager.create(executionId);
                    return true;

                } catch (WorkspaceException e) {

                    return false;
                }
            });

            var second = executor.submit(() -> {

                start.await();

                try {

                    manager.create(executionId);
                    return true;

                } catch (WorkspaceException e) {

                    return false;
                }
            });

            start.countDown();

            boolean firstCreated =
                    first.get(5, TimeUnit.SECONDS);

            boolean secondCreated =
                    second.get(5, TimeUnit.SECONDS);

            assertTrue(firstCreated ^ secondCreated);

            assertTrue(manager.exists(executionId));
        }
    }

    @Test
    void shouldRollbackWhenSourceIsMissing() {

        UUID executionId = UUID.randomUUID();

        Path missingSource =
                temporaryDirectory.resolve("missing-project");

        assertThrows(
                WorkspaceException.class,
                () -> manager.prepare(
                        executionId,
                        missingSource
                )
        );

        assertFalse(manager.exists(executionId));
    }
}
