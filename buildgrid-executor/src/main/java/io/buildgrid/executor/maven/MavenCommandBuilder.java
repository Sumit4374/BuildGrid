package io.buildgrid.executor.maven;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import io.buildgrid.domain.execution.ExecutionRequest;
import io.buildgrid.executor.workspace.SafePathResolver;
import io.buildgrid.executor.workspace.Workspace;

public final class MavenCommandBuilder {
    
    private final Path mavenExecutable;
    private final Path javaHome;

    public MavenCommandBuilder(Path mavenExecutable, Path javaHome){
        this.mavenExecutable = Objects.requireNonNull(mavenExecutable).toAbsolutePath().normalize();
        this.javaHome = Objects.requireNonNull(javaHome).toAbsolutePath().normalize();
        if (!Files.isRegularFile(this.mavenExecutable)
                || !Files.isExecutable(this.mavenExecutable)) {

            throw new IllegalArgumentException(
                    "Invalid Maven executable: " + this.mavenExecutable
            );
        }
        Path javaExecutable = this.javaHome.resolve("bin/java");
        Path javacExecutable = this.javaHome.resolve("bin/javac");
        if (!Files.isRegularFile(javaExecutable) || !Files.isExecutable(javaExecutable)) {
            throw new IllegalArgumentException(
                    "Invalid Java executable: " + javaExecutable
            );
        }
        if (!Files.isRegularFile(javacExecutable) || !Files.isExecutable(javacExecutable)) {
            throw new IllegalArgumentException(
                    "Invalid Java compiler executable: " + javacExecutable
            );
        }
    }

    public ExecutionRequest build(MavenBuildRequest request, Workspace workspace) throws IOException{
        if(!request.executionId().equals(workspace.executionId())){
            throw new IOException(
                "Execution ID did not match workspace"
            );
        }
        Path pomFile = SafePathResolver.resolve(
            workspace.sourceDirectory(), "pom.xml"
        );
        if(!Files.isRegularFile(pomFile, LinkOption.NOFOLLOW_LINKS)){
            throw new IOException(
                "Workspace does not contain a pom.xml"
            );
        }
        validateModuleDirectories(request, workspace);
        Path homeDirectory = Files.createDirectory(workspace.rootDirectory().resolve("home"));     
        Path settingsFile = createSetting(workspace);  
        List<String> command = new ArrayList<>(); 
        command.add(mavenExecutable.toString());
        command.add("-B");
        command.add("-ntp");
        command.add("-f");
        command.add(pomFile.toString());
        command.add("-s");
        command.add(settingsFile.toString());
        command.add("-gs");
        command.add(settingsFile.toString());
        command.add("-Dmaven.repo.local=" + workspace.mavenRepository());
        if(!request.modules().isEmpty()){
            command.add("-pl");
            command.add(String.join(",", request.modules()));
            if(request.alsoMake()){
                command.add("-am");
            }
        }
        command.add("clean");
        command.add(request.goal().name().toLowerCase(Locale.ROOT));
        Map<String, String> environment = Map.of(
                "JAVA_HOME", javaHome.toString(),
                "PATH", javaHome.resolve("bin") + ":/usr/bin:/bin",
                "HOME", homeDirectory.toString(),
                "TMPDIR", workspace.temporaryDirectory().toString(),
                "MAVEN_SKIP_RC", "true",
                "JDK_JAVA_OPTIONS",
                jvmProperties("user.home", homeDirectory) + " " + jvmProperties("java.io.tmpdir",workspace.temporaryDirectory())
        );
        return new ExecutionRequest(request.executionId(), command, workspace.sourceDirectory(), environment, request.timeout());
    }

    private void validateModuleDirectories(MavenBuildRequest request, Workspace workspace) throws IOException {
        for (String module : request.modules()) {
            Path modulePom = SafePathResolver.resolve(
                workspace.sourceDirectory(), module + "/pom.xml"
            );
            if(!Files.isRegularFile(modulePom, LinkOption.NOFOLLOW_LINKS)){
                throw new IOException(
                    "Module POM not found: " + modulePom
                );
            }
        }
    }
    private Path createSetting(Workspace workspace) throws IOException {
        Path settingsFile = workspace.rootDirectory().resolve("settings.xml");
        Path inputRepository = SafePathResolver.resolve(workspace.artifactDirectory(), "input");
        String settings;
        if (Files.isDirectory(inputRepository, LinkOption.NOFOLLOW_LINKS)) {
            String repositoryUrl = inputRepository
                    .toUri()
                    .toASCIIString()
                    .replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;");

            settings = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <settings xmlns="http://maven.apache.org/SETTINGS/1.2.0">

                        <profiles>
                            <profile>
                                <id>buildgrid-inputs</id>

                                <repositories>
                                    <repository>
                                        <id>buildgrid-inputs</id>
                                        <url>%s</url>

                                        <releases>
                                            <enabled>true</enabled>
                                            <checksumPolicy>fail</checksumPolicy>
                                        </releases>

                                        <snapshots>
                                            <enabled>false</enabled>
                                        </snapshots>
                                    </repository>
                                </repositories>

                            </profile>
                        </profiles>

                        <activeProfiles>
                            <activeProfile>buildgrid-inputs</activeProfile>
                        </activeProfiles>

                    </settings>
                    """.formatted(repositoryUrl);
        } else {
            settings = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <settings xmlns="http://maven.apache.org/SETTINGS/1.2.0">
                    </settings>
                    """;
        }
        return Files.writeString(
                settingsFile,
                settings,
                StandardOpenOption.CREATE_NEW
        );
    }
    private String jvmProperties(String name, Path path){
        String value = path.toString();
        if(value.contains("\"") || value.contains("\n") || value.contains("\r")){
            throw new IllegalArgumentException(
                "Unsupported JVM property path: "
            );
        }
        return "\"-D" + name + "=" + value + "\"";
    }
}
