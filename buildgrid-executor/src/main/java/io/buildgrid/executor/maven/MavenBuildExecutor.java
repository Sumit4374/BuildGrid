package io.buildgrid.executor.maven;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletionStage;

import io.buildgrid.domain.execution.ExecutionRequest;
import io.buildgrid.domain.execution.ExecutionResult;
import io.buildgrid.domain.execution.artifact.ArtifactManifest;
import io.buildgrid.executor.ExecutionHandle;
import io.buildgrid.executor.ExecutionManager;
import io.buildgrid.executor.ProcessExecutor;
import io.buildgrid.executor.workspace.Workspace;
import io.buildgrid.executor.workspace.WorkspaceManager;

public class MavenBuildExecutor implements AutoCloseable{

    @FunctionalInterface
    public interface WorkspaceInitializer { void initialize(Workspace workspace) throws IOException; }

    private final WorkspaceManager workspaceManager;
    private final MavenCommandBuilder commandBuilder;
    private final ExecutionManager executionManager;

    public MavenBuildExecutor(WorkspaceManager workspaceManager, MavenCommandBuilder commandBuilder, Path logDirectory,
                                int maxConcurrentBuilds, int maxQueuedBuilds){
        this.workspaceManager = Objects.requireNonNull(workspaceManager);
        this.commandBuilder = Objects.requireNonNull(commandBuilder);
        ProcessExecutor processExecutor = new ProcessExecutor(logDirectory,false);
        this.executionManager = new ExecutionManager(processExecutor, maxConcurrentBuilds, maxQueuedBuilds);
    }

    public record BuildHandle(Workspace workspace, ExecutionHandle execution){
        public CompletionStage<ExecutionResult> completion(){
            return execution.completion();
        }
        public boolean cancel(){
            return execution.cancel();
        }
    }

    public BuildHandle submit(MavenBuildRequest request) throws IOException {
        return submit(request, workspace -> {});
    }

    public BuildHandle submit(MavenBuildRequest request, List<ArtifactManifest> inputManifests, MavenArtifactMaterializer materializer) 
                                throws IOException {
        Objects.requireNonNull(materializer);
        List<ArtifactManifest> manifests = List.copyOf(inputManifests);
        return submit(
            request,
            workspace -> materializer.materialize(workspace, manifests)
        );
    }

    private BuildHandle submit(MavenBuildRequest request, WorkspaceInitializer initializer) throws IOException {
        Objects.requireNonNull(request);
        Workspace workspace = workspaceManager.prepare(
                request.executionId(),
                request.sourceDirectory()
        );
        try {
            initializer.initialize(workspace);
            ExecutionRequest executionRequest = commandBuilder.build(request, workspace);
            ExecutionHandle executionHandle = executionManager.submit(executionRequest);
            return new BuildHandle(workspace, executionHandle);
        } catch (IOException | RuntimeException exception) {
            try {
                workspaceManager.cleanup(workspace.executionId());
            } catch (IOException | RuntimeException cleanupError) {
                exception.addSuppressed(cleanupError);
            }
            throw exception;
        }
    }

    public int activeBuildCount(){
        return executionManager.activeExecutionCount();
    }
    public int availableBuildSlots(){
        return executionManager.availableExecutionSlots();
    }

    @Override
    public void close() throws Exception {
        executionManager.close();
    }
}
