package com.subscription.model;

import java.time.Instant;

public class Subscription {

    public enum Status { ACTIVE, PAST_DUE, CANCELLED }
    public enum Plan { BASIC, PRO, ENTERPRISE }

    private final String subscriptionId;
    private final String userId;
    private final Plan plan;
    private Status status;
    private final double monthlyAmount;
    private final String currency;
    private Instant renewalDate;
    private int retryCount;

    public Subscription(String subscriptionId, String userId, Plan plan,
                        Status status, double monthlyAmount, String currency,
                        Instant renewalDate) {
        this.subscriptionId = subscriptionId;
        this.userId = userId;
        this.plan = plan;
        this.status = status;
        this.monthlyAmount = monthlyAmount;
        this.currency = currency;
        this.renewalDate = renewalDate;
        this.retryCount = 0;
    }

    public String getSubscriptionId() { return subscriptionId; }
    public String getUserId() { return userId; }
    public Plan getPlan() { return plan; }
    public Status getStatus() { return status; }
    public double getMonthlyAmount() { return monthlyAmount; }
    public String getCurrency() { return currency; }
    public Instant getRenewalDate() { return renewalDate; }
    public int getRetryCount() { return retryCount; }

    public void setStatus(Status status) { this.status = status; }
    public void setRenewalDate(Instant renewalDate) { this.renewalDate = renewalDate; }
    public void incrementRetry() { this.retryCount++; }
    public void resetRetry() { this.retryCount = 0; }

    @Override
    public String toString() {
        return "Subscription{id='" + subscriptionId + "', userId='" + userId +
               "', plan=" + plan + ", status=" + status + "}";
    }
}
