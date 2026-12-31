package io.buildgrid.example.payment;

import io.buildgrid.example.common.Money;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PaymentServiceTest {
    @Test
    void paymentReducesBalance() {
        PaymentService service = new PaymentService();

        assertEquals(new Money(750), service.pay(new Money(1000), new Money(250)));
    }
}
