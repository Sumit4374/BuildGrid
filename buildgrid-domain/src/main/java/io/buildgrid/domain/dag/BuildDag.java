package io.buildgrid.domain.dag;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * BuildDag
 */
public final class BuildDag {

    private final Map<TaskId,TaskDefinition> tasks;
    private final Map<TaskId, List<TaskId>> dependents;
    private final Map<TaskId, Integer> initialInDegrees;
    private final List<TaskId> topologicalOrder;
    private final List<TaskId> roots;
    
    private BuildDag(
        Map<TaskId,TaskDefinition> tasks,
        Map<TaskId, List<TaskId>> dependents,
        Map<TaskId, Integer> initialInDegrees,
        List<TaskId> topologicalOrder
    ){
    
        this.tasks = Collections.unmodifiableMap(new LinkedHashMap<>(tasks));
        Map<TaskId,List<TaskId>> frozenDependents = new LinkedHashMap<>();
        dependents.forEach((id, children) -> frozenDependents.put(id, List.copyOf(children)));
        this.dependents = Collections.unmodifiableMap(frozenDependents);
        this.initialInDegrees = Collections.unmodifiableMap(new LinkedHashMap<>(initialInDegrees));
        this.topologicalOrder = List.copyOf(topologicalOrder);
        this.roots = this.initialInDegrees.entrySet()
                            .stream().filter(entry -> entry.getValue() == 0)
                            .map(Map.Entry::getKey)
                            .toList();
    }

    public static BuildDag of(List<TaskDefinition> definations){
        definations = List.copyOf(definations);
        if(definations.isEmpty()){
            throw new InvalidDagException(
              "A Build must contain atleast one task"  
            );
        }
        Map<TaskId,TaskDefinition> tasks = new LinkedHashMap<>();
        Map<TaskId,List<TaskId>> dependents = new LinkedHashMap<>();
        Map<TaskId, Integer> inDegree = new LinkedHashMap<>();
        for(TaskDefinition task : definations){
            if(tasks.putIfAbsent(task.id(), task) != null){
                throw new InvalidDagException(
                    "Duplicate Task Id: "+ task.id()
                );
            }
            dependents.put(task.id(), new ArrayList<>());
            inDegree.put(task.id(), task.dependencies().size());
        }
        for(TaskDefinition task : definations){
            for(TaskId dependency : task.dependencies()){
                if(!tasks.containsKey(dependency)){
                    throw new InvalidDagException(
                        "Task " + task.id() + " reference unknown dependency " + dependency
                    );
                }
                dependents.get(dependency).add(task.id());
            }
        }
        List<TaskId> topologicalOrder = topologicalSort(tasks, dependents, inDegree);
        return new BuildDag(tasks, dependents, inDegree, topologicalOrder);
    }

    private static List<TaskId> topologicalSort(
        Map<TaskId, TaskDefinition> tasks,
        Map<TaskId, List<TaskId>> dependents,
        Map<TaskId, Integer> initialInDegrees
    ) {
        Map<TaskId, Integer> remaining = new LinkedHashMap<>(initialInDegrees);
        ArrayDeque<TaskId> readyQueue = new ArrayDeque<>();
        List<TaskId> result = new ArrayList<>();
        remaining.forEach((id, degree) -> {
            if (degree == 0) {
                readyQueue.addLast(id);
            }
        });
        while (!readyQueue.isEmpty()) {
            TaskId current = readyQueue.removeFirst();
            result.add(current);
            for (TaskId dependent : dependents.get(current)) {
                int updatedDegree = remaining.get(dependent) - 1;
                remaining.put(dependent, updatedDegree);
                if (updatedDegree == 0) {
                    readyQueue.addLast(dependent);
                }
            }
        }
        if (result.size() != tasks.size()) {
            List<TaskId> cycle = findCycle(tasks,remaining);
            throw new InvalidDagException(
                    "Circular dependency detected: " + cycle,
                    cycle
            );
        }
        return result;
    }
    private static List<TaskId> findCycle(Map<TaskId, TaskDefinition> tasks, Map<TaskId, Integer> remaining) {
        TaskId current = remaining.entrySet()
        .stream()
        .filter(entry -> entry.getValue() > 0)
        .map(Map.Entry::getKey)
        .findFirst()
        .orElseThrow();
        Map<TaskId, Integer> visitedPositions = new HashMap<>();
        List<TaskId> path = new ArrayList<>();
        while (!visitedPositions.containsKey(current)) {
            visitedPositions.put(current,path.size());
            path.add(current);
            TaskDefinition task = tasks.get(current);
            current = task.dependencies()
            .stream()
            .filter(id -> remaining.get(id) > 0)
            .findFirst()
            .orElseThrow();
        }
        int cycleStart = visitedPositions.get(current);
        List<TaskId> cycle = new ArrayList<>(path.subList(cycleStart, path.size()));
        cycle.add(current);
        // Dependencies were followed backwards.
        // Reverse the cycle to match the edge direction.
        Collections.reverse(cycle);
        return List.copyOf(cycle);
    }

    public TaskDefinition task(TaskId id){
        Objects.requireNonNull(id);
        TaskDefinition task = tasks.get(id);
        if(task == null){
            throw new InvalidDagException(
                "Unknown Task ID: "+ id
            );
        }
        return task;
    }

    public Map<TaskId, TaskDefinition> tasks(){
        return this.tasks;
    }
    public List<TaskId> dependenciesOf(TaskId id){
        return task(id).dependencies();
    }
    public List<TaskId> dependentsOf(TaskId id){
        task(id);
        return dependents.get(id);
    }
    public Map<TaskId, Integer> initialInDegree(){
        return this.initialInDegrees;
    }
    public List<TaskId> topologicalOrder(){
        return this.topologicalOrder;
    }
    public List<TaskId> roots(){
        return roots;
    }
    public int size(){
        return tasks.size();
    }
}