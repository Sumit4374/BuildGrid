package io.buildgrid.domain.execution.artifact;

import java.util.Objects;

/**
 * ArtifactMetadata
 */
public record ArtifactMetadata(
    String relativePath,
    BlobDigest digest
) {

    public ArtifactMetadata{
        validateRelativePath(relativePath);
        Objects.requireNonNull(digest);
    }

    public static void validateRelativePath(String path){
        Objects.requireNonNull(path, "Path cannot be null");
        if(!path.matches("[A-Za-z0-9_.-]+(/[A-Za-z0-9_.-]+)*")){
            throw new IllegalArgumentException(
                "Invalid artifact Path: "+path
            );
        }
        for(String component : path.split("/")){
            if(component.equals(".") || component.equals("..")){
                throw new IllegalArgumentException(
                    "Path Traversal is not allowed: " + path
                );
            }
        }
    }
}