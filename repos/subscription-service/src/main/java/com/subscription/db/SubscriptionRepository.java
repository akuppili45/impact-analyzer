package com.subscription.db;

import com.subscription.model.Subscription;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * In-memory stand-in for the subscription MySQL table.
 * Production implementation uses JDBC with connection pooling.
 */
public class SubscriptionRepository {

    private final Map<String, Subscription> store = new ConcurrentHashMap<>();

    public void save(Subscription subscription) {
        store.put(subscription.getSubscriptionId(), subscription);
    }

    public Optional<Subscription> findById(String subscriptionId) {
        return Optional.ofNullable(store.get(subscriptionId));
    }

    public List<Subscription> findDueForRenewal(Instant asOf) {
        return store.values().stream()
                .filter(s -> s.getStatus() == Subscription.Status.ACTIVE)
                .filter(s -> !s.getRenewalDate().isAfter(asOf))
                .collect(Collectors.toList());
    }

    public List<Subscription> findPastDueForRetry(int maxRetries) {
        return store.values().stream()
                .filter(s -> s.getStatus() == Subscription.Status.PAST_DUE)
                .filter(s -> s.getRetryCount() < maxRetries)
                .collect(Collectors.toList());
    }
}
