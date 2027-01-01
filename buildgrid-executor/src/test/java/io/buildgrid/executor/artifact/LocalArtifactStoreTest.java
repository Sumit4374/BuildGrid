package io.buildgrid.executor.artifact;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.buildgrid.domain.execution.artifact.ArtifactMetadata;
import io.buildgrid.domain.execution.artifact.BlobDigest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

class LocalArtifactStoreTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void shouldDeduplicateConcurrentUploads() throws Exception {

        Path storageRoot = temporaryDirectory.resolve("store");
        LocalArtifactStore store = new LocalArtifactStore(storageRoot);

        Path first = Files.writeString(
                temporaryDirectory.resolve("first.jar"),
                "identical-artifact-content"
        );

        Path second = Files.writeString(
                temporaryDirectory.resolve("second.jar"),
                "identical-artifact-content"
        );

        try (var pool = Executors.newFixedThreadPool(2)) {

            var firstUpload = pool.submit(() -> store.put(first));
            var secondUpload = pool.submit(() -> store.put(second));

            assertEquals(firstUpload.get(), secondUpload.get());
        }

        try (var files = Files.walk(storageRoot.resolve("sha256"))) {

            long blobCount = files
                    .filter(Files::isRegularFile)
                    .count();

            assertEquals(1L, blobCount);
        }
    }

    @Test
    void shouldMaterializeArtifactSuccessfully() throws Exception {

        LocalArtifactStore store = new LocalArtifactStore(
                temporaryDirectory.resolve("store")
        );

        Path source = Files.writeString(
                temporaryDirectory.resolve("artifact.jar"),
                "abc"
        );

        io.buildgrid.domain.execution.artifact.BlobDigest digest = store.put(source);

        assertEquals(
                "ba7816bf8f01cfea414140de5dae2223"
                        + "b00361a396177a9cb410ff61f20015ad",
                digest.sha256()
        );

        assertEquals(3L, digest.sizeBytes());

        Path destination = temporaryDirectory.resolve(
                "consumer/artifact.jar"
        );

        store.materialized(digest, destination);

        assertTrue(Files.isRegularFile(destination));
        assertEquals(-1L, Files.mismatch(source, destination));
        assertEquals(digest, SHA256Hasher.hash(destination));
    }

    @Test
    void shouldRejectCorruptedBlob() throws Exception {

        Path storageRoot = temporaryDirectory.resolve("store");
        LocalArtifactStore store = new LocalArtifactStore(storageRoot);

        Path source = Files.writeString(
                temporaryDirectory.resolve("artifact.jar"),
                "original-content"
        );

        BlobDigest digest = store.put(source);

        Path storedBlob = storageRoot
                .resolve("sha256")
                .resolve(digest.sha256().substring(0, 2))
                .resolve(digest.sha256());

        Files.writeString(storedBlob, "corrupted-content");

        Path destination = temporaryDirectory.resolve(
                "consumer/artifact.jar"
        );

        assertThrows(
                IOException.class,
                () -> store.materialized(digest, destination)
        );

        assertFalse(Files.exists(destination));
    }

    @Test
    void shouldRejectMissingBlob() throws Exception {

        LocalArtifactStore store = new LocalArtifactStore(
                temporaryDirectory.resolve("store")
        );

        BlobDigest missing = new BlobDigest("0".repeat(64), 1024);

        Path destination = temporaryDirectory.resolve("missing.jar");

        assertThrows(
                IOException.class,
                () -> store.materialized(missing, destination)
        );

        assertFalse(Files.exists(destination));
    }

    @Test
    void shouldNeverOverwriteExistingDestination() throws Exception {

        LocalArtifactStore store = new LocalArtifactStore(
                temporaryDirectory.resolve("store")
        );

        Path source = Files.writeString(
                temporaryDirectory.resolve("source.jar"),
                "new-artifact"
        );

        Path destination = Files.writeString(
                temporaryDirectory.resolve("destination.jar"),
                "existing-artifact"
        );

        BlobDigest digest = store.put(source);

        assertThrows(
                IOException.class,
                () -> store.materialized(digest, destination)
        );

        assertEquals(
                "existing-artifact",
                Files.readString(destination)
        );
    }

    @Test
    void shouldRejectInvalidArtifactMetadata() {

        BlobDigest validDigest = new BlobDigest("a".repeat(64), 100);

        assertThrows(
                IllegalArgumentException.class,
                () -> new ArtifactMetadata("../outside.jar", validDigest)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new ArtifactMetadata("/tmp/outside.jar", validDigest)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new BlobDigest("invalid-hash", 100)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new BlobDigest("a".repeat(64), -1)
        );
    }
}