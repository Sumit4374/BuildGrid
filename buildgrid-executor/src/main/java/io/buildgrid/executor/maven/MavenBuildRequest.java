package io.buildgrid.executor.maven;

import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * MavenBuildRequest
 */
public record MavenBuildRequest(
    UUID executionId,
    Path sourceDirectory,
    List<String> modules,
    Goal goal,
    boolean alsoMake,
    Duration timeout
) {
    public enum Goal{ VERIFY, INSTALL}
    public MavenBuildRequest{
        Objects.requireNonNull(executionId);
        Objects.requireNonNull(sourceDirectory);
        Objects.requireNonNull(modules);
        Objects.requireNonNull(goal);
        Objects.requireNonNull(timeout);
        sourceDirectory = sourceDirectory.toAbsolutePath().normalize();
        modules = List.copyOf(modules);
        if(timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofHours(24))>0){
            throw new IllegalArgumentException(
                "Timeout should be positive and at most 24 Hours"
            );
        }
        if (alsoMake && modules.isEmpty()){
            throw new IllegalArgumentException(
                "alsoMake requires atleast one selected Modules"
            );
        }
        if(new HashSet<>(modules).size() != modules.size()){
            throw new IllegalArgumentException(
                "Duplicate Maven Modules"
            );
        }
        for (String module : modules) {
            validateModules(module);
        }
    }

    private static void validateModules(String module){
        if(!module.matches("[A-Za-z0-9_.-]+(/[A-Za-z0-9_.-]+)*")){
            throw new IllegalArgumentException(
                "Invalid Module path: "+module
            );
        }
        if(module.startsWith("-")){
            throw new IllegalArgumentException(
                "Invalid Module selector: "+module
            );
        }
        for (String component : module.split("/")){
            if(component.equals(".") || component.equals("..")){
                throw new IllegalArgumentException(
                    "Invalid Module Path: "+module
                );
            }
        }

    }
}