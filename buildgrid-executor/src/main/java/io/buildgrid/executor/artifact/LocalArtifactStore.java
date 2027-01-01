package io.buildgrid.executor.artifact;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;

import io.buildgrid.domain.execution.artifact.BlobDigest;

/**
 * LocalArtifactStore
 */
public class LocalArtifactStore implements ArtifactStore{

    private final Path storageRoot;
    public LocalArtifactStore(Path storageRoot) throws IOException{
        Objects.requireNonNull(storageRoot);
        Files.createDirectories(storageRoot);
        this.storageRoot = storageRoot.toRealPath();
    }

    private Path resolveBlobPath(BlobDigest digest) {
        String hash = digest.sha256();
        return storageRoot
                .resolve("sha256")
                .resolve(hash.substring(0, 2))
                .resolve(hash);
    }
    private void verifyBlob(Path blobPath, BlobDigest expected) throws IOException{
        BlobDigest actual = SHA256Hasher.hash(blobPath);
        if (!expected.equals(actual)) {
            throw new IOException(
                "Existing blob is corrupted: " + expected.sha256()
            );
        }
    }

    @Override
    public BlobDigest put(Path source) throws IOException {
        Objects.requireNonNull(source);
        Path temporaryPath = Files.createTempFile(
            storageRoot,
            "upload-",
            ".tmp"
        );
        try{
            BlobDigest digest = SHA256Hasher.copyAndHash(source, temporaryPath);
            Path blobPath = resolveBlobPath(digest);
            Files.createDirectories(blobPath.getParent());
            try {
                Files.createLink(blobPath, temporaryPath);
            } catch (FileAlreadyExistsException exception) {
                verifyBlob(blobPath, digest);
            }
            return digest;
        } finally {
            Files.deleteIfExists(temporaryPath);
        }
    }
    @Override
    public void materialized(BlobDigest expectedDigest, Path destination) throws IOException {
        Objects.requireNonNull(expectedDigest);
        Objects.requireNonNull(destination);
        Path blobPath = resolveBlobPath(expectedDigest);
        if(!Files.isRegularFile(blobPath, LinkOption.NOFOLLOW_LINKS)){
            throw new IOException(
                "Blob not found: " + expectedDigest.sha256()
            );
        }
        Path target = destination.toAbsolutePath().normalize();
        Path parent = target.getParent();
        if(parent == null){
            throw new IOException(
                "Invalid destination: "+ destination
            );
        }
        Files.createDirectories(parent);
        Path temporaryPath = Files.createTempFile(parent, ".materialize-", "tmp");
        try{
            BlobDigest actualDigest = SHA256Hasher.copyAndHash(blobPath, temporaryPath);
            if(!expectedDigest.equals(actualDigest)){
                throw new IOException(
                    "Artifact Integrity verification failed: " + expectedDigest.sha256()
                );
            }
            Files.createLink(target, temporaryPath);
        } finally {
            Files.deleteIfExists(temporaryPath);
        }
    }
    
}
