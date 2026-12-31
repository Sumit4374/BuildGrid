package io.buildgrid.executor.maven;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CompletionStage;

import io.buildgrid.domain.execution.ExecutionRequest;
import io.buildgrid.domain.execution.ExecutionResult;
import io.buildgrid.executor.ExecutionHandle;
import io.buildgrid.executor.ExecutionManager;
import io.buildgrid.executor.ProcessExecutor;
import io.buildgrid.executor.workspace.Workspace;
import io.buildgrid.executor.workspace.WorkspaceManager;

public class MavenBuildExecutor implements AutoCloseable{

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

    public record BuildHandle(
        Workspace workspace,
        ExecutionHandle execution
    ) {
        public CompletionStage<ExecutionResult> completion(){
            return execution.completion();
        }
        public boolean cancel(){
            return execution.cancel();
        }
    }

    public BuildHandle submit(MavenBuildRequest request) throws IOException {
        Objects.requireNonNull(request);
        Workspace workspace = workspaceManager.prepare(request.executionId(), request.sourceDirectory());
        try {
            ExecutionRequest executionRequest = commandBuilder.build(request, workspace);
            ExecutionHandle executionHandle = executionManager.submit(executionRequest);
            return new BuildHandle(workspace,executionHandle);
        } catch (IOException | RuntimeException exception) {
            try {
                workspaceManager.cleanup(workspace.executionId());
            } catch (IOException | RuntimeException cleanUpError) {
                exception.addSuppressed(cleanUpError);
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
