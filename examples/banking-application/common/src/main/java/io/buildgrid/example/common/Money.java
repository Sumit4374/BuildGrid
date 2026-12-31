package io.buildgrid.example.common;

public record Money(long cents) {
    public Money {
        if (cents < 0) {
            throw new IllegalArgumentException("Amount cannot be negative");
        }
    }
}
