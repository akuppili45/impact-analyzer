package com.subscription.audit;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.logging.Logger;

public class BillingAuditLog {

    private static final Logger log = Logger.getLogger(BillingAuditLog.class.getName());

    public enum Outcome { SUCCESS, FAILURE, SKIPPED }

    public record Entry(String subscriptionId, String userId, double amount,
                        String currency, Outcome outcome, String detail, Instant ts) {}

    private final List<Entry> entries = Collections.synchronizedList(new ArrayList<>());

    public void record(String subscriptionId, String userId, double amount,
                       String currency, Outcome outcome, String detail) {
        Entry entry = new Entry(subscriptionId, userId, amount, currency, outcome, detail, Instant.now());
        entries.add(entry);
        log.info(String.format("[BillingAudit] sub=%s user=%s %.2f %s outcome=%s detail=%s",
                subscriptionId, userId, amount, currency, outcome, detail));
    }

    public List<Entry> getEntries() {
        return List.copyOf(entries);
    }

    public long countByOutcome(Outcome outcome) {
        return entries.stream().filter(e -> e.outcome() == outcome).count();
    }
}
