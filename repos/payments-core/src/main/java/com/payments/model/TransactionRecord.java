package com.payments.model;

import java.time.Instant;

public class TransactionRecord {

    public enum Status { PENDING, SUCCEEDED, FAILED, REFUNDED }

    private final String transactionId;
    private final String userId;
    private final double amount;
    private final String currency;
    private final Status status;
    private final Instant createdAt;

    public TransactionRecord(String transactionId, String userId,
                             double amount, String currency,
                             Status status, Instant createdAt) {
        this.transactionId = transactionId;
        this.userId = userId;
        this.amount = amount;
        this.currency = currency;
        this.status = status;
        this.createdAt = createdAt;
    }

    public String getTransactionId() { return transactionId; }
    public String getUserId() { return userId; }
    public double getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
