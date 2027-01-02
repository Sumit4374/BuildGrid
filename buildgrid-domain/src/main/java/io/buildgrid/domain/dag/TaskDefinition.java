package io.buildgrid.domain.dag;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import io.buildgrid.domain.execution.artifact.ArtifactOutput;

/**
 * TaskDefination
 */
public record TaskDefinition(TaskId id, List<TaskId> dependencies, MavenTaskSpec maven, List<ArtifactOutput> outputs){

    public TaskDefinition{
        Objects.requireNonNull(id);
        Objects.requireNonNull(dependencies);
        Objects.requireNonNull(maven);
        Objects.requireNonNull(outputs);
        dependencies = List.copyOf(dependencies);
        outputs = List.copyOf(outputs);
        if(new HashSet<>(dependencies).size() != dependencies.size()){
            throw new IllegalArgumentException(
                "Duplicate Dependency for Task: "+dependencies
            );
        }
        Set<String> outputPaths = new HashSet<>();
        for(ArtifactOutput output : outputs){
            if(!outputPaths.add(output.repositoryPath())){
                throw new IllegalArgumentException(
                    "Duplicate output path for Task "+id+": "+ output.repositoryPath()
                );
            }
        }
    }
}