package io.buildgrid.executor.artifact;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import io.buildgrid.domain.execution.artifact.BlobDigest;

/**
 * SHA256Hasher
 */
public class SHA256Hasher {
    private SHA256Hasher(){}

    private record HashResult(String hex, long size){}

    private static MessageDigest createDigest(String algorithm) {
        try {
            return MessageDigest.getInstance(algorithm);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                "Unsupported digest algorithm: " + algorithm,
                exception
            );
        }
    }
    private static HashResult transfer(Path source, OutputStream destination, String algorithm) throws IOException{
        if(!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)){
            throw new IOException(
                "Invalid artifact file: "+source
            );
        }
        MessageDigest digest = createDigest(algorithm);
        try (DigestInputStream input = new DigestInputStream(
            Files.newInputStream(source, LinkOption.NOFOLLOW_LINKS),digest
        )){ 
            long size = input.transferTo(destination);
            String hex = HexFormat.of().formatHex(digest.digest());
            return new HashResult(hex, size);
        }
    }

    public static BlobDigest hash(Path source) throws IOException{
        HashResult result = transfer(source, OutputStream.nullOutputStream(), "SHA-256");
        return new BlobDigest(result.hex(), result.size());
    }

    public static BlobDigest copyAndHash(Path source, Path destination) throws IOException{
        try (OutputStream outputStream = Files.newOutputStream(
            destination,
            StandardOpenOption.WRITE,
            StandardOpenOption.TRUNCATE_EXISTING,
            LinkOption.NOFOLLOW_LINKS
        )) {
            HashResult result = transfer(source, outputStream, "SHA-256");
            return new BlobDigest(result.hex(), result.size());
        }
    }

    public static HashResult sha1(Path source) throws IOException{
        return transfer(source, OutputStream.nullOutputStream(), "SHA-1");
    }
}