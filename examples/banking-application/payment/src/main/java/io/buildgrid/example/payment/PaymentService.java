package io.buildgrid.example.payment;

import io.buildgrid.example.common.Money;

public final class PaymentService {
    public Money pay(Money balance, Money amount) {
        if (amount.cents() > balance.cents()) {
            throw new IllegalArgumentException("Insufficient funds");
        }
        return new Money(balance.cents() - amount.cents());
    }
}
