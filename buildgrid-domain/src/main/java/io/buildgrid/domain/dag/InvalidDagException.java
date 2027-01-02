package io.buildgrid.domain.dag;

import java.util.List;

/**
 * InvalidDagException
 */
public class InvalidDagException extends IllegalArgumentException{

    private final List<TaskId> cycle;

    public InvalidDagException(String message){
        this(message,List.of());
    }

    public InvalidDagException(String message, List<TaskId> cycle){
        super(message);
        this.cycle = List.copyOf(cycle);
    }

    public List<TaskId> cycle(){
        return cycle;
    }
}