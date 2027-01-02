package io.buildgrid.domain.execution.artifact;


/**
 * ArtifactOutput
 */
public record ArtifactOutput(String sourePath, String repositoryPath) {
    public ArtifactOutput{
        ArtifactMetadata.validateRelativePath(sourePath);
        ArtifactMetadata.validateRelativePath(repositoryPath);
    }
}