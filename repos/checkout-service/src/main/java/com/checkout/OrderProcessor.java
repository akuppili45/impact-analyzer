package com.checkout;

import com.checkout.exception.OrderException;
import com.checkout.inventory.InventoryClient;
import com.checkout.model.Cart;
import com.checkout.model.Order;
import com.payments.PaymentService;
import com.payments.exception.PaymentException;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

public class OrderProcessor {

    private static final Logger log = Logger.getLogger(OrderProcessor.class.getName());

    // Circuit breaker: open after this many consecutive payment failures
    private static final int CIRCUIT_BREAKER_THRESHOLD = 3;
    // Duration the circuit stays open (ms)
    private static final long CIRCUIT_OPEN_DURATION_MS = 30_000;

    private final PaymentService paymentService;
    private final InventoryClient inventory;

    private final Map<String, Order> orders = new ConcurrentHashMap<>();
    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private volatile long circuitOpenedAt = 0;

    public OrderProcessor(PaymentService paymentService, InventoryClient inventory) {
        this.paymentService = paymentService;
        this.inventory = inventory;
    }

    /**
     * Validates the cart, reserves inventory, and charges the customer via payments-core.
     *
     * @param cart   validated cart containing line items and a stable orderId
     * @param userId the authenticated user placing the order
     * @return confirmed Order with status CONFIRMED and the payments-core transaction ID
     * @throws OrderException if inventory is unavailable, payment fails, or the circuit breaker is open
     */
    public Order submit(Cart cart, String userId) {
        if (cart == null || cart.isEmpty()) {
            throw new OrderException("EMPTY_CART", "Cart must contain at least one item");
        }
        if (userId == null || userId.isBlank()) {
            throw new OrderException("INVALID_USER", "userId must not be blank");
        }

        if (isCircuitOpen()) {
            throw new OrderException("CIRCUIT_OPEN",
                    "Payment circuit breaker is open — too many recent failures. Retry after 30s.");
        }

        // Reserve inventory for all items first; roll back on payment failure
        for (Cart.LineItem item : cart.getItems()) {
            boolean reserved = inventory.reserve(item.getSkuId(), item.getQuantity());
            if (!reserved) {
                throw new OrderException("INVENTORY_UNAVAILABLE",
                        "Insufficient stock for SKU: " + item.getSkuId());
            }
        }

        String transactionId;
        try {
            transactionId = paymentService.charge(userId, cart.total(), cart.currency());
            consecutiveFailures.set(0);
        } catch (PaymentException e) {
            // Release inventory since payment failed
            for (Cart.LineItem item : cart.getItems()) {
                inventory.release(item.getSkuId(), item.getQuantity());
            }
            int failures = consecutiveFailures.incrementAndGet();
            if (failures >= CIRCUIT_BREAKER_THRESHOLD) {
                circuitOpenedAt = System.currentTimeMillis();
                log.severe("Circuit breaker opened after " + failures + " consecutive payment failures");
            }
            throw new OrderException("PAYMENT_FAILED", "Payment declined: " + e.getMessage(), e);
        }

        Order order = new Order(
                cart.getOrderId(),
                userId,
                cart.total(),
                cart.currency(),
                transactionId,
                Order.Status.CONFIRMED,
                Instant.now());
        orders.put(order.getOrderId(), order);

        log.info("Order confirmed: " + order);
        return order;
    }

    /**
     * Cancels an order and initiates a refund via payments-core if payment was collected.
     *
     * @param orderId the ID of the order to cancel
     * @return true if the cancellation and refund were accepted
     * @throws OrderException if the order is unknown or already cancelled
     */
    public boolean cancel(String orderId) {
        Order order = orders.get(orderId);
        if (order == null) {
            throw new OrderException("ORDER_NOT_FOUND", "No order found with ID: " + orderId);
        }
        if (order.getStatus() == Order.Status.CANCELLED || order.getStatus() == Order.Status.REFUNDED) {
            throw new OrderException("ALREADY_CANCELLED", "Order already cancelled: " + orderId);
        }

        boolean refunded = false;
        if (order.getTransactionId() != null) {
            try {
                refunded = paymentService.refund(order.getTransactionId());
                order.setStatus(Order.Status.REFUNDED);
            } catch (PaymentException e) {
                log.warning("Refund failed for order " + orderId + ": " + e.getMessage());
                throw new OrderException("REFUND_FAILED", "Refund rejected by processor: " + e.getMessage(), e);
            }
        } else {
            order.setStatus(Order.Status.CANCELLED);
        }

        log.info("Order cancelled: " + orderId + " refunded=" + refunded);
        return refunded;
    }

    private boolean isCircuitOpen() {
        if (consecutiveFailures.get() < CIRCUIT_BREAKER_THRESHOLD) return false;
        return System.currentTimeMillis() - circuitOpenedAt < CIRCUIT_OPEN_DURATION_MS;
    }
}
