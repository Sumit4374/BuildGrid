# BuildGrid project progress

**26 December 2026** · Version `0.1.0-SNAPSHOT` · Implementation through commit `b46807f`

The local executor can run a command, capture its output, and report its outcome. The execution manager limits concurrent work and accepts cancellation requests. The workspace manager prepares a separate source tree for each execution. These components can be used together through the [local example](../README.md#run-a-command-in-a-workspace).

## Milestones

| Date | Work completed | Commits |
| --- | --- | --- |
| 23 Dec | Set up the multi-module Maven project, introduced the execution domain, and started the local process executor. | `282797e`, `e1958d9`, `f85d26b`, `69be1b9` |
| 24 Dec | Added process tests and fixes, then integrated concurrent submission, capacity limits, cancellation, and shutdown. | `1749cdf`, `d275d31`, `99cd52e` |
| 26 Dec | Added workspace creation, source copying, path checks, cleanup, and tests. Corrected allocation, symbolic-link checks, queued cancellation, and copying into an existing source directory. | `5da28f0`, `b46807f` |

## Execution lifecycle

1. [ExecutionRequest](../buildgrid-domain/src/main/java/io/buildgrid/domain/execution/ExecutionRequest.java) carries a UUID, an executable and arguments, a working directory, environment overrides, and a positive timeout. It copies the command and environment and normalizes the working directory to an absolute path.
2. [ExecutionManager](../buildgrid-executor/src/main/java/io/buildgrid/executor/ExecutionManager.java) admits up to the sum of its running and queued limits. With two running slots and four queued slots, it can accept six active requests. A seventh submission raises `RejectedExecutionException` until capacity becomes available. Duplicate active IDs raise `IllegalArgumentException`.
3. Each accepted request gets a virtual thread and an [ExecutionHandle](../buildgrid-executor/src/main/java/io/buildgrid/executor/ExecutionHandle.java). The thread waits for a running slot before calling the task executor. The handle exposes the current state, cancellation, and a completion stage for the result.
4. [ProcessExecutor](../buildgrid-executor/src/main/java/io/buildgrid/executor/ProcessExecutor.java) checks the working directory, creates a fresh log directory, and starts the command using `ProcessBuilder`. It overlays the supplied environment variables, closes standard input, and redirects output to files. The process timeout starts when the executor waits for the process, after queueing and startup.
5. On timeout or interruption, [ProcessTreeTerminator](../buildgrid-executor/src/main/java/io/buildgrid/executor/ProcessTreeTerminator.java) requests termination of the process and its known descendants. It waits up to 500 ms for the root process and requests forced termination for any remaining handles.
6. The manager releases capacity, removes the active entry, and publishes the result. Shutdown rejects new submissions and requests cancellation of active executions.

The handle normally moves from `QUEUED` to `RUNNING` to `COMPLETED`. An accepted cancellation moves a queued or running handle to `CANCELLING`. A queued task cancelled before it starts completes without invoking the task executor. For a running task, cancellation interrupts its thread. The task's response determines the final outcome.

### Results and logs

[ExecutionResult](../buildgrid-domain/src/main/java/io/buildgrid/domain/execution/ExecutionResult.java) records the execution ID, status, timestamps, elapsed duration, and available exit code, log paths, and failure reason. Check the status to determine the outcome. A completed handle can carry any of these statuses.

| Status | Meaning |
| --- | --- |
| `SUCCESS` | The command exited with code zero. |
| `FAILED` | The command exited with a nonzero code. |
| `TIMED_OUT` | The process exceeded its allotted wait time. |
| `CANCELLED` | The task was cancelled before execution or execution was interrupted. |
| `INFRASTRUCTURE_ERROR` | The executor encountered an error such as a missing executable, invalid working directory, or existing log directory. |

The executor writes `<log-root>/<execution-id>/stdout.log` and `stderr.log`. A fresh log directory is required for each run. Use a new UUID for a retry when the previous logs still exist. A result produced before process startup may lack log files.

## Workspace lifecycle

[WorkspaceManager](../buildgrid-executor/src/main/java/io/buildgrid/executor/workspace/WorkspaceManager.java) creates the shared root once. Calling `create(id)` allocates an empty workspace. Calling `prepare(id, source)` also copies the project into it. Only one allocation can succeed for a given UUID while its directory exists.

```text
<workspace-root>/<execution-id>/
├── source/             Copied project files
├── maven-repository/   Directory reserved for Maven dependencies
├── artifact/           Directory reserved for build outputs
└── tmp/                Directory reserved for temporary files
```

[SourceTreeCopier](../buildgrid-executor/src/main/java/io/buildgrid/executor/workspace/SourceTreeCopier.java) requires an empty destination and rejects overlapping trees. It copies regular files and skips directories named `.git`, `target`, `.idea`, and `.vscode`. It rejects symbolic links in the copied tree. A failed copy triggers cleanup of the newly allocated workspace.

[SafePathResolver](../buildgrid-executor/src/main/java/io/buildgrid/executor/workspace/SafePathResolver.java) resolves relative paths under a supplied root. It rejects absolute paths, normalized paths that escape the root, and symbolic links along the resolved path. The caller invokes this check when resolving workspace paths.

After execution, the caller can invoke `cleanup(id)` repeatedly. Cleanup deletes the workspace tree without following symbolic links. Logs stored outside the workspace remain available.

## Verification

The root Maven wrapper ran **30 tests on Linux with JDK 27 and Java 25 as the compilation target**. All passed with zero failures, errors, or skipped tests. The queued cancellation test also passed 100 consecutive runs in a separate check.

| Suite | Tests | Coverage |
| --- | ---: | --- |
| [ProcessExecutorTest](../buildgrid-executor/src/test/java/io/buildgrid/executor/ProcessExecutorTest.java) | 7 | Exit codes, output capture, timeout, missing executable, environment variables, large output, and duplicate log directories. |
| [ExecutionManagerTest](../buildgrid-executor/src/test/java/io/buildgrid/executor/ExecutionManagerTest.java) | 8 | Concurrent commands, capacity limits and reuse, queued and running cancellation, executor failure, duplicate IDs, and shutdown. |
| [WorkspaceManagerTest](../buildgrid-executor/src/test/java/io/buildgrid/executor/workspace/WorkspaceManagerTest.java) | 15 | Allocation, concurrent duplicate requests, copying, exclusions, independent workspaces, path checks, rollback, and cleanup. |

## Remaining scope

- **Build orchestration.** The caller currently connects workspace preparation, command execution, and cleanup. The Maven repository, artifact, and temporary directories are available for a future build runner to configure and use.
- **Remote execution.** The repository has no remote submission API, worker protocol, distributed scheduler, or persistent job store. Active executions live in memory on one machine.
- **Process isolation.** Workspace checks apply to filesystem operations performed by the workspace utilities. Commands run with host permissions. Running untrusted builds requires a separate isolation mechanism.
