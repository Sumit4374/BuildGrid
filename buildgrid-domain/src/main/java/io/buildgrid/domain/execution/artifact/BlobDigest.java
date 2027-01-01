package io.buildgrid.domain.execution.artifact;

import java.util.Objects;

/**
 * BlobDigest
 */
public record BlobDigest(
    String sha256,
    long sizeBytes
) {
    public BlobDigest{
        Objects.requireNonNull(sha256, "SHA-256 cannot be empty");
        if(!sha256.matches("[0-9a-f]{64}")){
            throw new IllegalArgumentException(
                "Invalid SHA-256 digest: "+sha256
            );
        }
        if(sizeBytes < 0){
            throw new IllegalArgumentException(
                "Blob size cannot be negative"
            );
        }
    }
}