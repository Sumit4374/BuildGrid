package io.buildgrid.executor.workspace;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;
import java.util.UUID;

import javax.management.RuntimeErrorException;

/**
 * WorkspaceManager
 */
public final class WorkspaceManager {

    private final Path workspaceRoot;    
    private final SourceTreeCopier sourceTreeCopier;

    public WorkspaceManager(Path workspaceRoot){
        Objects.requireNonNull(workspaceRoot,"workspace Should not be empty");
        try{
            Files.createDirectories(workspaceRoot);
            if(Files.isSymbolicLink(workspaceRoot)){
                throw new WorkspaceException(
                    "Workspace cannot be a symbolic link" + workspaceRoot
                );
            }
            this.workspaceRoot = workspaceRoot.toRealPath();
        } catch (IOException exception) {
            throw new WorkspaceException(
                "Failed to initialize workspace root",exception
            );
        }
        this.sourceTreeCopier = new SourceTreeCopier();
    }

    private void deleteTree(Path root) throws IOException{
        if(Files.notExists(root, LinkOption.NOFOLLOW_LINKS)){
            return;
        }
        Files.walkFileTree(root, new SimpleFileVisitor<Path>(){

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException{
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }
            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException err) throws IOException{
                if(err != null){
                    throw err;
                }
                Files.deleteIfExists(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }
    public  void cleanup(UUID executionId) throws IOException{
        Objects.requireNonNull(executionId);
        Path root = workspaceRoot.resolve(
            executionId.toString()
        );
        try {
            deleteTree(root);
        } catch (Exception exception) {
            throw new WorkspaceException(
                "Failed to clean up workspace", exception
            );
        }
    }

    public Workspace create(UUID executionId){
        Objects.requireNonNull(executionId,"Execution Id cannot be null");
        Path root = workspaceRoot.resolve(
            executionId.toString()
        );
        boolean rootCreated = false;
        try {
            Files.createDirectory(root);
            rootCreated = true;
            Path sourceDirectory = Files.createDirectory(root.resolve("source"));
            Path mavenRepository = Files.createDirectory(root.resolve("maven-repository"));
            Path artifactDirectory = Files.createDirectory(root.resolve("artifact"));
            Path temporaryDirectory = Files.createDirectory(root.resolve("tmp"));
            return new Workspace(
                executionId,
                root,
                sourceDirectory,
                mavenRepository,
                artifactDirectory,
                temporaryDirectory
            );
        } catch (IOException | RuntimeException exception) {
            if(rootCreated){
                try {
                    deleteTree(root);
                } catch (IOException | RuntimeException cleanUpError) {
                    exception.addSuppressed(cleanUpError);
                }
            }
            throw new WorkspaceException(
                "Failed to create workspace: "+executionId,exception 
            );
        }
    }

    public Workspace prepare(UUID executionId, Path sourceDirectory){
        Workspace workspace = create(executionId);
        try {
            sourceTreeCopier.copy(sourceDirectory, workspace.sourceDirectory());
            return workspace;
        } catch (IOException | RuntimeException exception) {
            try {
                cleanup(executionId);
            } catch (IOException | RuntimeErrorException cleanUpException) {
                exception.addSuppressed(cleanUpException);
            }
            throw new WorkspaceException(
                "Failed to prepare workspace",exception
            );
        }
    }
    public boolean exists(UUID executionId){
        Objects.requireNonNull(executionId);
        return Files.isDirectory(
            workspaceRoot.resolve(
                executionId.toString()
            ), LinkOption.NOFOLLOW_LINKS
        );
    }
}
