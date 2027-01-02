package io.buildgrid.domain.dag;

import org.junit.jupiter.api.Test;

import io.buildgrid.domain.execution.artifact.ArtifactOutput;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BuildDagTest {

    private static final MavenTaskSpec DEFAULT_SPEC =
            new MavenTaskSpec(
                    List.of("common"),
                    MavenTaskSpec.Goal.VERIFY,
                    Duration.ofMinutes(5)
            );

    private TaskId id(String value) {

        return new TaskId(value);
    }

    private TaskDefinition task(
            String name,
            String... dependencies
    ) {

        return new TaskDefinition(

                id(name),

                Arrays.stream(dependencies)
                        .map(TaskId::new)
                        .toList(),

                DEFAULT_SPEC,

                List.of()
        );
    }

    @Test
    void shouldBuildDiamondGraph() {

        BuildDag dag = BuildDag.of(
                List.of(
                        task("package", "payment", "accounts"),
                        task("common"),
                        task("payment", "common"),
                        task("accounts", "common")
                )
        );

        assertEquals(4, dag.size());

        assertEquals(
                List.of(id("common")),
                dag.roots()
        );

        assertEquals(
                List.of(
                        id("payment"),
                        id("accounts")
                ),
                dag.dependentsOf(id("common"))
        );

        assertEquals(
                List.of(
                        id("payment"),
                        id("accounts")
                ),
                dag.dependenciesOf(id("package"))
        );

        assertEquals(
                List.of(
                        id("common"),
                        id("payment"),
                        id("accounts"),
                        id("package")
                ),
                dag.topologicalOrder()
        );

        assertEquals(
                2,
                dag.initialInDegree().get(id("package"))
        );
    }

    @Test
    void shouldSupportDisconnectedTasks() {

        BuildDag dag = BuildDag.of(
                List.of(
                        task("common"),
                        task("documentation"),
                        task("payment", "common")
                )
        );

        assertEquals(
                List.of(
                        id("common"),
                        id("documentation")
                ),
                dag.roots()
        );

        assertEquals(
                List.of(
                        id("common"),
                        id("documentation"),
                        id("payment")
                ),
                dag.topologicalOrder()
        );
    }

    @Test
    void shouldRejectDuplicateTaskIds() {

        assertThrows(
                InvalidDagException.class,
                () -> BuildDag.of(
                        List.of(
                                task("common"),
                                task("common")
                        )
                )
        );
    }

    @Test
    void shouldRejectUnknownDependency() {

        InvalidDagException exception = assertThrows(
                InvalidDagException.class,

                () -> BuildDag.of(
                        List.of(
                                task("payment", "missing-common")
                        )
                )
        );

        assertTrue(
                exception.getMessage()
                        .contains("missing-common")
        );
    }

    @Test
    void shouldRejectEmptyGraph() {

        assertThrows(
                InvalidDagException.class,
                () -> BuildDag.of(List.of())
        );
    }

    @Test
    void shouldRejectSelfDependency() {

        InvalidDagException exception = assertThrows(
                InvalidDagException.class,

                () -> BuildDag.of(
                        List.of(
                                task("common", "common")
                        )
                )
        );

        assertEquals(
                List.of(
                        id("common"),
                        id("common")
                ),
                exception.cycle()
        );
    }

    @Test
    void shouldIdentifyActualCycle() {

        InvalidDagException exception = assertThrows(
                InvalidDagException.class,

                () -> BuildDag.of(
                        List.of(
                                task("downstream", "A"),
                                task("A", "C"),
                                task("B", "A"),
                                task("C", "B")
                        )
                )
        );

        assertEquals(
                List.of(
                        id("A"),
                        id("B"),
                        id("C"),
                        id("A")
                ),
                exception.cycle()
        );

        assertFalse(
                exception.cycle()
                        .contains(id("downstream"))
        );
    }

    @Test
    void shouldRejectDuplicateDependencies() {

        assertThrows(
                IllegalArgumentException.class,

                () -> task(
                        "payment",
                        "common",
                        "common"
                )
        );
    }

    @Test
    void shouldKeepGraphImmutable() {

        List<TaskId> dependencies = new ArrayList<>();

        dependencies.add(id("common"));

        TaskDefinition payment =
                new TaskDefinition(
                        id("payment"),
                        dependencies,
                        DEFAULT_SPEC,
                        List.of()
                );

        List<TaskDefinition> definitions =
                new ArrayList<>();

        definitions.add(task("common"));
        definitions.add(payment);

        BuildDag dag = BuildDag.of(definitions);

        // Modify the original collections.
        dependencies.clear();
        definitions.clear();

        assertEquals(2, dag.size());

        assertEquals(
                List.of(id("common")),
                dag.dependenciesOf(id("payment"))
        );

        assertThrows(
                UnsupportedOperationException.class,
                () -> dag.tasks().clear()
        );

        assertThrows(
                UnsupportedOperationException.class,
                () -> dag.initialInDegree().clear()
        );

        assertThrows(
                UnsupportedOperationException.class,
                () -> dag.dependentsOf(id("common")).clear()
        );

        assertThrows(
                UnsupportedOperationException.class,
                () -> dag.topologicalOrder().clear()
        );
    }

    @Test
    void shouldHandleLargeDependencyChain() {

        int taskCount = 10_000;

        List<TaskDefinition> definitions =
                new ArrayList<>(taskCount);

        definitions.add(task("task-0"));

        for (int i = 1; i < taskCount; i++) {

            definitions.add(
                    task(
                            "task-" + i,
                            "task-" + (i - 1)
                    )
            );
        }

        BuildDag dag = BuildDag.of(definitions);

        assertEquals(taskCount, dag.size());

        assertEquals(
                id("task-0"),
                dag.topologicalOrder().getFirst()
        );

        assertEquals(
                id("task-9999"),
                dag.topologicalOrder().getLast()
        );
    }

    @Test
    void shouldRejectInvalidMavenSpecification() {

        assertThrows(
                IllegalArgumentException.class,

                () -> new MavenTaskSpec(
                        List.of(),
                        MavenTaskSpec.Goal.VERIFY,
                        Duration.ofMinutes(5)
                )
        );

        assertThrows(
                IllegalArgumentException.class,

                () -> new MavenTaskSpec(
                        List.of("../outside"),
                        MavenTaskSpec.Goal.VERIFY,
                        Duration.ofMinutes(5)
                )
        );

        assertThrows(
                IllegalArgumentException.class,

                () -> new MavenTaskSpec(
                        List.of("common"),
                        MavenTaskSpec.Goal.VERIFY,
                        Duration.ZERO
                )
        );
    }

    @Test
    void shouldRejectDuplicateOutputPaths() {

        assertThrows(
                IllegalArgumentException.class,

                () -> new TaskDefinition(
                        id("common"),
                        List.of(),
                        DEFAULT_SPEC,

                        List.of(
                                new ArtifactOutput(
                                        "common/target/a.jar",
                                        "io/example/common/1.0/common-1.0.jar"
                                ),

                                new ArtifactOutput(
                                        "common/target/b.jar",
                                        "io/example/common/1.0/common-1.0.jar"
                                )
                        )
                )
        );
    }

    @Test
    void shouldRejectInvalidTaskId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new TaskId("")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new TaskId("../invalid")
        );
    }
}