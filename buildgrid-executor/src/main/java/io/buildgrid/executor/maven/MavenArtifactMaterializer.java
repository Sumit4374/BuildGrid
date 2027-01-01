package io.buildgrid.executor.maven;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import io.buildgrid.domain.execution.artifact.ArtifactManifest;
import io.buildgrid.domain.execution.artifact.ArtifactMetadata;
import io.buildgrid.domain.execution.artifact.BlobDigest;
import io.buildgrid.executor.artifact.ArtifactStore;
import io.buildgrid.executor.artifact.SHA256Hasher;
import io.buildgrid.executor.workspace.SafePathResolver;
import io.buildgrid.executor.workspace.Workspace;

/**
 * MavenArtifactMaterializer
 */
public class MavenArtifactMaterializer {

    private final ArtifactStore artifactStore;
    public MavenArtifactMaterializer(ArtifactStore artifactStore){
        this.artifactStore = artifactStore;
    }
    
    public void materialize(Workspace workspace, List<ArtifactManifest> manifests) throws IOException{
        Objects.requireNonNull(workspace);
        manifests = List.copyOf(manifests);
        Map<String, BlobDigest> requiredArtifacts = new LinkedHashMap<>();
        for(ArtifactManifest manifest : manifests){
            for(ArtifactMetadata artifact : manifest.artifacts()){
                String path = artifact.relativePath();
                validateRepositoryPath(path);
                BlobDigest existing = requiredArtifacts.putIfAbsent(path, artifact.digest());
                if(existing != null && !existing.equals(artifact.digest())){
                    throw new IOException(
                        "Conflicting dependency artifact: " + path
                    );
                }
            }
        }
        if(requiredArtifacts.isEmpty()){
            return;
        }
        Path inputRepository = SafePathResolver.resolve(workspace.artifactDirectory(), "input");
        Files.createDirectory(inputRepository);
        for(Map.Entry<String,BlobDigest> entry : requiredArtifacts.entrySet()){
            Path destination = SafePathResolver.resolve(inputRepository, entry.getKey());
            artifactStore.materialized(entry.getValue(), destination);
            writeCheckSum(inputRepository, entry.getValue());
        }
    }

    private void writeCheckSum(Path path, BlobDigest digest) throws IOException{
        Path sha256File = path.resolveSibling(path.getFileName() + ".sha256");
        Path sha1File = path.resolveSibling(path.getFileName() + ".sha1");
        Files.writeString(sha256File,digest.sha256()+"\n",StandardOpenOption.CREATE_NEW);
        Files.writeString(sha1File, SHA256Hasher.sha1(path) + "\n", StandardOpenOption.CREATE_NEW);
    }   
    private void validateRepositoryPath(String path) throws IOException{
        ArtifactMetadata.validateRelativePath(path);
        String[] components = path.split("/");
        if(components.length < 4){
            throw new IOException(
                "Invalid Maven Repository path: " + path
            );
        }
        String artifactId = components[components.length-3];
        String version = components[components.length-2];
        String filename = components[components.length-1];
        if(version.toUpperCase(Locale.ROOT).endsWith(".SNAPSHOT")){
            throw new IOException(
                "SNAPSHOTS artifacts are not supported yet: " + path
            );
        }
        String expectedName = artifactId + "-" + version; 
        if(!filename.equals(expectedName + ".jar") && !filename.equals(expectedName + ".pom")){
            throw new IOException(
                "Unsupported maven artifact path: "+ path
            );
        }
    }
}