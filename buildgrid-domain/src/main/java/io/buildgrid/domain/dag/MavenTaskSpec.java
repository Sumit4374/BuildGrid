package io.buildgrid.domain.dag;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import io.buildgrid.domain.execution.artifact.ArtifactMetadata;

/**
 * MavenTaskSpec
 */
public record MavenTaskSpec(List<String> modules, Goal goal, Duration timeout) {

    public  enum Goal{
        VERIFY,
        INSTALL
    }

    public MavenTaskSpec{
        Objects.requireNonNull(modules);
        Objects.requireNonNull(goal);
        Objects.requireNonNull(timeout);
        if(modules.isEmpty()){
            throw new IllegalArgumentException(
                "A DAG task must select atleast one Maven module"
            );
        }
        if(new HashSet<>(modules).size() != modules.size()){
            throw new IllegalArgumentException(
                "Duplicate Maven Modules"
            );
        }
        for(String module : modules){
            ArtifactMetadata.validateRelativePath(module);
            if(module.startsWith("-")){
                throw new IllegalArgumentException(
                    "Invalid Module selector: "+ module
                );
            }
        }
        if(timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofHours(24)) > 0){
            throw new IllegalArgumentException(
                "Timeout must be Positive and at most 24 hours"
            );
        }
    }
}