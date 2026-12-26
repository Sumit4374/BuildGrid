package io.buildgrid.executor.workspace;

import java.nio.file.Path;
import java.util.UUID;

/**
 * Workspace
 */
public record Workspace(
    UUID executionId,
    Path rootDirectory,
    Path sourceDirectory,
    Path mavenRepository,
    Path artifactDirectory,
    Path temporaryDirectory
) {
}