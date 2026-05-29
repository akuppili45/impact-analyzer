package com.payments;

import com.payments.exception.PaymentException;
import com.payments.stripe.StripeGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PaymentServiceTest {

    private PaymentService service;

    @BeforeEach
    void setUp() {
        service = new PaymentService(new StripeGateway("sk_test_mock"));
    }

    @Test
    void charge_succeeds_and_returns_transaction_id() {
        String txnId = service.charge("user-123", 49.99, "USD");
        assertNotNull(txnId);
        assertTrue(txnId.startsWith("txn_"));
    }

    @Test
    void charge_rejects_unsupported_currency() {
        PaymentException ex = assertThrows(PaymentException.class,
                () -> service.charge("user-123", 10.00, "XYZ"));
        assertEquals("UNSUPPORTED_CURRENCY", ex.getCode());
    }

    @Test
    void charge_rejects_negative_amount() {
        PaymentException ex = assertThrows(PaymentException.class,
                () -> service.charge("user-123", -5.00, "USD"));
        assertEquals("INVALID_AMOUNT", ex.getCode());
    }

    @Test
    void refund_fails_for_unknown_transaction() {
        PaymentException ex = assertThrows(PaymentException.class,
                () -> service.refund("txn_doesnotexist"));
        assertEquals("UNKNOWN_TRANSACTION", ex.getCode());
    }

    @Test
    void refund_succeeds_after_charge() {
        String txnId = service.charge("user-456", 20.00, "EUR");
        boolean refunded = service.refund(txnId);
        assertTrue(refunded);
    }
}
