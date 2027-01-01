package io.buildgrid.domain.execution.artifact;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * ArtifactManifest
 */
public record ArtifactManifest(
    UUID producerExecutionId,
    List<ArtifactMetadata> artifacts
) {
    public ArtifactManifest{
        Objects.requireNonNull(producerExecutionId);
        Objects.requireNonNull(artifacts);
        artifacts = List.copyOf(artifacts);
        Set<String> paths = new HashSet<>();
        for(ArtifactMetadata metadata : artifacts){
            if(!paths.add(metadata.relativePath())){
                throw new IllegalArgumentException(
                    "Duplicated artifact Path: "+ metadata.relativePath()
                );
            }
        }
    }
}