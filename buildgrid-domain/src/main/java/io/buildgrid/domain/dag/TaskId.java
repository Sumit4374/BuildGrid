package io.buildgrid.domain.dag;

import java.util.Objects;

/**
 * TaskId
 */
public record TaskId(String value) {

    public TaskId{
        Objects.requireNonNull(value, "Task ID cannot be null");
        if(!value.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}")){
            throw new IllegalArgumentException(
                "Invalid Task Id: "+value
            );
        }
    }

    @Override
    public final String toString() {
        return value;
    }
}