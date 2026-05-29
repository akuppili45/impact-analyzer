package com.checkout;

import com.checkout.exception.OrderException;
import com.checkout.inventory.InventoryClient;
import com.checkout.model.Cart;
import com.checkout.model.Order;
import com.payments.PaymentService;
import com.payments.stripe.StripeGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OrderProcessorTest {

    private OrderProcessor processor;

    @BeforeEach
    void setUp() {
        PaymentService payments = new PaymentService(new StripeGateway("sk_test_mock"));
        InventoryClient inventory = new InventoryClient("http://inventory-service");
        processor = new OrderProcessor(payments, inventory);
    }

    private Cart singleItemCart(String orderId) {
        return new Cart(orderId, List.of(
                new Cart.LineItem("SKU-001", 2, 14.99, "USD")));
    }

    @Test
    void submit_confirms_order_and_returns_transaction_id() {
        Cart cart = singleItemCart("order-abc");
        Order order = processor.submit(cart, "user-1");

        assertEquals(Order.Status.CONFIRMED, order.getStatus());
        assertNotNull(order.getTransactionId());
        assertEquals("order-abc", order.getOrderId());
    }

    @Test
    void submit_rejects_empty_cart() {
        Cart empty = new Cart("order-empty", List.of());
        assertThrows(OrderException.class, () -> processor.submit(empty, "user-1"));
    }

    @Test
    void cancel_refunds_confirmed_order() {
        Cart cart = singleItemCart("order-xyz");
        processor.submit(cart, "user-2");
        boolean refunded = processor.cancel("order-xyz");
        assertTrue(refunded);
    }

    @Test
    void cancel_fails_for_unknown_order() {
        OrderException ex = assertThrows(OrderException.class,
                () -> processor.cancel("order-doesnotexist"));
        assertEquals("ORDER_NOT_FOUND", ex.getCode());
    }

    @Test
    void cancel_fails_for_already_cancelled_order() {
        Cart cart = singleItemCart("order-dupe");
        processor.submit(cart, "user-3");
        processor.cancel("order-dupe");

        OrderException ex = assertThrows(OrderException.class,
                () -> processor.cancel("order-dupe"));
        assertEquals("ALREADY_CANCELLED", ex.getCode());
    }
}
