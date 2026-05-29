package com.subscription;

import com.checkout.OrderProcessor;
import com.checkout.inventory.InventoryClient;
import com.payments.PaymentService;
import com.payments.stripe.StripeGateway;
import com.subscription.audit.BillingAuditLog;
import com.subscription.db.SubscriptionRepository;
import com.subscription.model.Subscription;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.*;

class BillingCronTest {

    private BillingCron cron;
    private SubscriptionRepository repo;
    private BillingAuditLog auditLog;

    @BeforeEach
    void setUp() {
        PaymentService payments = new PaymentService(new StripeGateway("sk_test_mock"));
        InventoryClient inventory = new InventoryClient("http://inventory-service");
        OrderProcessor orderProcessor = new OrderProcessor(payments, inventory);
        repo = new SubscriptionRepository();
        auditLog = new BillingAuditLog();
        cron = new BillingCron(payments, orderProcessor, repo, auditLog);
    }

    private Subscription activeSubDueNow(String id, String userId) {
        return new Subscription(id, userId, Subscription.Plan.PRO,
                Subscription.Status.ACTIVE, 29.99, "USD",
                Instant.now().minus(1, ChronoUnit.HOURS));
    }

    @Test
    void run_charges_active_subscriptions_due_for_renewal() {
        repo.save(activeSubDueNow("sub-1", "user-a"));
        repo.save(activeSubDueNow("sub-2", "user-b"));

        cron.run();

        assertEquals(2, auditLog.countByOutcome(BillingAuditLog.Outcome.SUCCESS));
        assertEquals(0, auditLog.countByOutcome(BillingAuditLog.Outcome.FAILURE));
    }

    @Test
    void run_skips_subscriptions_not_yet_due() {
        Subscription notDue = new Subscription("sub-future", "user-c", Subscription.Plan.BASIC,
                Subscription.Status.ACTIVE, 9.99, "USD",
                Instant.now().plus(7, ChronoUnit.DAYS));
        repo.save(notDue);

        cron.run();

        assertEquals(0, auditLog.countByOutcome(BillingAuditLog.Outcome.SUCCESS));
    }

    @Test
    void retry_reactivates_past_due_subscription() {
        Subscription pastDue = new Subscription("sub-retry", "user-d", Subscription.Plan.ENTERPRISE,
                Subscription.Status.PAST_DUE, 99.00, "USD",
                Instant.now().minus(1, ChronoUnit.DAYS));
        repo.save(pastDue);

        cron.retry();

        Subscription updated = repo.findById("sub-retry").orElseThrow();
        assertEquals(Subscription.Status.ACTIVE, updated.getStatus());
        assertEquals(1, auditLog.countByOutcome(BillingAuditLog.Outcome.SUCCESS));
    }

    @Test
    void retry_cancels_subscription_after_max_retries() {
        Subscription exhausted = new Subscription("sub-cancel", "user-e", Subscription.Plan.BASIC,
                Subscription.Status.PAST_DUE, 9.99, "USD",
                Instant.now().minus(1, ChronoUnit.DAYS));
        // Simulate 3 prior retries already recorded
        exhausted.incrementRetry();
        exhausted.incrementRetry();
        exhausted.incrementRetry();
        repo.save(exhausted);

        cron.retry();

        Subscription updated = repo.findById("sub-cancel").orElseThrow();
        assertEquals(Subscription.Status.CANCELLED, updated.getStatus());
        assertEquals(1, auditLog.countByOutcome(BillingAuditLog.Outcome.SKIPPED));
    }
}
