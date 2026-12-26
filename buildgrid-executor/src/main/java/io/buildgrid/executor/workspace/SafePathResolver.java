package io.buildgrid.executor.workspace;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * SafePathResolver
 */
public final class SafePathResolver {
    private SafePathResolver(){}
    
    public static Path resolve(Path root, String relativePath){
        Objects.requireNonNull(root);
        Objects.requireNonNull(relativePath);
        Path normalizedRoot = root.toAbsolutePath().normalize();
        Path relative = Path.of(relativePath);
        if(relative.isAbsolute()){
            throw new WorkspaceException(
                "Absolute paths are not allowed" + relativePath
            );
        }
        Path resolved = normalizedRoot.resolve(relative).normalize();
        if(!resolved.startsWith(normalizedRoot)){
            throw new WorkspaceException(
                "Path escapes the workspace: " + relative
            );
        }
        rejectSymbolicLinks(normalizedRoot,resolved);
        return resolved;
    }

    public static void rejectSymbolicLinks(Path root, Path resolved){
        if(Files.isSymbolicLink(root)){
            throw new WorkspaceException(
                "Symbolic workspace root is not allowed"
            );
        }
        Path current = root;
        for (Path component : root.relativize(resolved)) {
            current = current.resolve(component);
            if(Files.isSymbolicLink(current)){
                throw new WorkspaceException(
                    "Symbolic links are not allowed" + current
                );
            }
        }
    }
}