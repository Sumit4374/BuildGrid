package io.buildgrid.executor.workspace;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Set;

/**
 * SourceTreeManager
 */
public final class SourceTreeCopier {

    private static final Set<String> EXCLUEDED_DIRECTORY = Set.of(
        ".git","target",".idea",".vscode"
    );

    public void copy(Path source, Path destination) throws IOException{
        if(!Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)){
            throw new IOException(
                "Invalid Source Directory: "+source
            );
        }
        Path sourceRoot = source.toRealPath();
        Path destinationRoot = destination.toRealPath();
        if(sourceRoot.startsWith(destinationRoot) || destinationRoot.startsWith(sourceRoot)){
            throw new IOException(
                "Source and Destination must not overlap"
            );
        }
        try(var entries = Files.list(destinationRoot)){
            if(entries.findAny().isPresent()){
                throw new IOException(
                    "Destination must be empty"
                );
            }
        }
        Files.walkFileTree(sourceRoot, 
            new SimpleFileVisitor<Path>(){

                @Override
                public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException{
                    if (directory.equals(sourceRoot)) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (EXCLUEDED_DIRECTORY.contains(directory.getFileName().toString())) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    Path relative = sourceRoot.relativize(directory);
                    Path destiny = destinationRoot.resolve(relative);
                    Files.createDirectory(destiny);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException{
                    if(attributes.isSymbolicLink()){
                        throw new IOException(
                            "Symbolic Links are not supported: "+file
                        );
                    }
                    if(!attributes.isRegularFile()){
                        throw new IOException(
                            "Unsupported file type: "+file
                        );
                    }
                    Path relative = sourceRoot.relativize(file);
                    Path target = destinationRoot.resolve(relative);
                    Files.copy(
                        file,
                        target,
                        StandardCopyOption.COPY_ATTRIBUTES,
                        LinkOption.NOFOLLOW_LINKS
                    );
                    return FileVisitResult.CONTINUE;
                }
            }
        );
    }
}
