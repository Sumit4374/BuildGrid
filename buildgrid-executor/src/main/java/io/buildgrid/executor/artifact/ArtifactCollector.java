package io.buildgrid.executor.artifact;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import io.buildgrid.domain.execution.ExecutionResult;
import io.buildgrid.domain.execution.artifact.ArtifactManifest;
import io.buildgrid.domain.execution.artifact.ArtifactMetadata;
import io.buildgrid.domain.execution.artifact.BlobDigest;
import io.buildgrid.executor.workspace.SafePathResolver;
import io.buildgrid.executor.workspace.Workspace;

/**
 * ArtifactCollector
 */
public final class ArtifactCollector {

    private final ArtifactStore artifactStore;

    public ArtifactCollector(ArtifactStore artifactStore){
        this.artifactStore = Objects.requireNonNull(artifactStore);
    }
    
    public record Output(String sourcePath, String repositoryPath){
        public Output{
            ArtifactMetadata.validateRelativePath(sourcePath);
            ArtifactMetadata.validateRelativePath(repositoryPath);
        }
    }

    public ArtifactManifest collect(Workspace workspace, ExecutionResult result, List<Output> outputs) throws IOException{
        Objects.requireNonNull(workspace);
        Objects.requireNonNull(result);
        outputs = List.copyOf(outputs);
        if(!workspace.executionId().equals(result.executionId())){
            throw new IOException(
                "Execution result does not belong the workspace"
            );
        }
        if(!result.isSuccessful()){
            throw new IOException(
                "Cannot publish artifacts from unsuccessful execution"
            );
        }
        Set<String> paths = new HashSet<>();
        for(Output output : outputs){
            if(!paths.add(output.repositoryPath())){
                throw new IOException(
                    "Duplicate Output Paths: "+output.repositoryPath()
                );
            }
            Path source = SafePathResolver.resolve(workspace.sourceDirectory(), output.sourcePath());
            if(!Files.isRegularFile(source,LinkOption.NOFOLLOW_LINKS)){
                throw new IOException(
                    "Required output is missing: "+source
                );
            }
        }
        List<ArtifactMetadata> artifacts = new ArrayList<>();
        for(Output output : outputs){
            Path source = SafePathResolver.resolve(workspace.sourceDirectory(), output.sourcePath());
            BlobDigest digest = artifactStore.put(source);
            artifacts.add(new ArtifactMetadata(output.repositoryPath(), digest));
        }
        return new ArtifactManifest(workspace.executionId(), artifacts);
    }
}