# BuildGrid

BuildGrid is a Java project for distributed builds and remote execution. The current implementation runs commands on one machine. It provides build-task DAG modeling, a bounded execution manager, per-execution workspaces, and separate log files for standard output and standard error.

The [project progress report](docs/PROGRESS.md) covers the milestones through 26 December 2026, the execution lifecycle, and the work that remains.

## Build and test

Use a JDK that supports Java 25. The root Maven wrapper selects Maven 3.10.2. Run the commands from the repository root so Maven builds both modules in dependency order.

The tests use a Unix-like environment with `sh`, `echo`, `sleep`, `printenv`, `head`, `/dev/zero`, and support for symbolic links. The first build may need network access to download Maven and dependencies.

```sh
./mvnw test
```

To run only the workspace tests, include the domain dependency with `-am` and allow modules without matching tests to finish.

```sh
./mvnw -pl buildgrid-executor -am -Dtest=WorkspaceManagerTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Surefire writes test reports to `buildgrid-executor/target/surefire-reports/`.

## Build task graphs

The `buildgrid-domain` module models build tasks as a directed acyclic graph with `BuildDag`. It validates task IDs and dependencies, rejects cycles, and exposes immutable task, dependency, and dependent collections along with a topological order.

Run the DAG tests from the repository root:

```sh
./mvnw -pl buildgrid-domain -Dtest=BuildDagTest test
```

## Repository layout

| Module | Responsibility |
| --- | --- |
| [buildgrid-domain](buildgrid-domain/src/main/java/io/buildgrid/domain/) | Defines build-task DAGs, execution requests, results, lifecycle states, and outcome statuses. |
| [buildgrid-executor](buildgrid-executor/src/main/java/io/buildgrid/executor/) | Runs local processes, limits concurrent work, manages cancellation, and provides workspace utilities. |

## Run a command in a workspace

The caller prepares the workspace, passes its source directory to the executor, and cleans up after execution. The example uses the public synchronous API. For concurrent submissions within the executor package, see [ExecutionManagerTest](buildgrid-executor/src/test/java/io/buildgrid/executor/ExecutionManagerTest.java).

After running `./mvnw test`, save this example as `RunBuildGrid.java` outside the repository. It creates a temporary project, copies it into a workspace, and reads the copied file with `cat`.

```java
import io.buildgrid.domain.execution.ExecutionRequest;
import io.buildgrid.executor.ProcessExecutor;
import io.buildgrid.executor.workspace.WorkspaceManager;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

class RunBuildGrid {
    public static void main(String[] args) throws Exception {
        var base = Files.createTempDirectory("buildgrid-");
        var project = Files.createDirectory(base.resolve("project"));
        Files.writeString(project.resolve("message.txt"), "Hello BuildGrid");

        var id = UUID.randomUUID();
        var workspaces = new WorkspaceManager(base.resolve("workspaces"));
        var workspace = workspaces.prepare(id, project);
        try {
            var request = new ExecutionRequest(
                    id, List.of("cat", "message.txt"), workspace.sourceDirectory(),
                    Map.of(), Duration.ofSeconds(5));
            var result = new ProcessExecutor(base.resolve("logs")).execute(request);
            System.out.println(result.status());
            if (result.isSuccessful()) {
                System.out.println(Files.readString(result.stdoutFile()));
            } else {
                System.err.println(result.failureReason());
            }
            System.out.println("Logs in " + base.resolve("logs").resolve(id.toString()));
        } finally {
            workspaces.cleanup(id);
        }
    }
}
```

Run the example from the repository root, substituting the path where you saved the file.

```sh
java -cp buildgrid-domain/target/classes:buildgrid-executor/target/classes /tmp/RunBuildGrid.java
```

The expected output starts with `SUCCESS` and `Hello BuildGrid`. Cleanup removes the execution workspace. The temporary project and logs remain available for inspection.

**Use trusted commands.** The executor starts a host process with the caller's permissions and inherited environment. A workspace separates project files but does not sandbox the process.
