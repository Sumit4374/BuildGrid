package io.buildgrid.executor.artifact;

import java.io.IOException;
import java.nio.file.Path;

import io.buildgrid.domain.execution.artifact.BlobDigest;

/**
 * ArtifactStore
 */
public interface ArtifactStore {
    BlobDigest put(Path source) throws IOException;
    void materialized(BlobDigest expectedDigest, Path destination) throws IOException;
}