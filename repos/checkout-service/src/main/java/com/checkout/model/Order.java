package com.checkout.model;

import java.time.Instant;

public class Order {

    public enum Status { PENDING, CONFIRMED, CANCELLED, REFUNDED }

    private final String orderId;
    private final String userId;
    private final double amount;
    private final String currency;
    private final String transactionId;
    private Status status;
    private final Instant createdAt;

    public Order(String orderId, String userId, double amount, String currency,
                 String transactionId, Status status, Instant createdAt) {
        this.orderId = orderId;
        this.userId = userId;
        this.amount = amount;
        this.currency = currency;
        this.transactionId = transactionId;
        this.status = status;
        this.createdAt = createdAt;
    }

    public String getOrderId() { return orderId; }
    public String getUserId() { return userId; }
    public double getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getTransactionId() { return transactionId; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }

    public void setStatus(Status status) { this.status = status; }

    @Override
    public String toString() {
        return "Order{orderId='" + orderId + "', status=" + status + ", amount=" + amount + " " + currency + "}";
    }
}
