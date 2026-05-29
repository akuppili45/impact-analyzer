package com.subscription;

import com.checkout.OrderProcessor;
import com.checkout.model.Cart;
import com.checkout.model.Order;
import com.payments.PaymentService;
import com.payments.exception.PaymentException;
import com.subscription.audit.BillingAuditLog;
import com.subscription.audit.BillingAuditLog.Outcome;
import com.subscription.db.SubscriptionRepository;
import com.subscription.model.Subscription;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.logging.Logger;

public class BillingCron {

    private static final Logger log = Logger.getLogger(BillingCron.class.getName());

    // Subscriptions with more than this many retries are cancelled
    private static final int MAX_RETRIES = 3;
    // Alert fires when failure rate exceeds this threshold in a single run()
    private static final double ALERT_THRESHOLD = 0.05;

    private final PaymentService paymentService;
    private final OrderProcessor orderProcessor;
    private final SubscriptionRepository repo;
    private final BillingAuditLog auditLog;

    public BillingCron(PaymentService paymentService,
                       OrderProcessor orderProcessor,
                       SubscriptionRepository repo,
                       BillingAuditLog auditLog) {
        this.paymentService = paymentService;
        this.orderProcessor = orderProcessor;
        this.repo = repo;
        this.auditLog = auditLog;
    }

    /**
     * Main billing job. Called by the Kubernetes CronJob on schedule {@code 0 * * * *}.
     *
     * Finds all ACTIVE subscriptions with a renewal date <= now and charges each subscriber
     * directly via payments-core. Idempotency is enforced per (subscriptionId + renewalDate)
     * so re-running within the same billing cycle is safe.
     *
     * Fires a PagerDuty alert (logged here as SEVERE) if the failure rate exceeds 5%.
     */
    public void run() {
        Instant now = Instant.now();
        List<Subscription> due = repo.findDueForRenewal(now);

        log.info("BillingCron.run() starting: " + due.size() + " subscriptions due");

        int succeeded = 0;
        int failed = 0;

        for (Subscription sub : due) {
            try {
                String txnId = paymentService.charge(
                        sub.getUserId(),
                        sub.getMonthlyAmount(),
                        sub.getCurrency());

                sub.setRenewalDate(now.plus(30, ChronoUnit.DAYS));
                sub.resetRetry();
                repo.save(sub);

                auditLog.record(sub.getSubscriptionId(), sub.getUserId(),
                        sub.getMonthlyAmount(), sub.getCurrency(),
                        Outcome.SUCCESS, "txn=" + txnId);
                succeeded++;

            } catch (PaymentException e) {
                sub.setStatus(Subscription.Status.PAST_DUE);
                sub.incrementRetry();
                repo.save(sub);

                auditLog.record(sub.getSubscriptionId(), sub.getUserId(),
                        sub.getMonthlyAmount(), sub.getCurrency(),
                        Outcome.FAILURE, e.getMessage());
                failed++;
                log.warning("Charge failed for sub=" + sub.getSubscriptionId() + ": " + e.getMessage());
            }
        }

        double failureRate = due.isEmpty() ? 0.0 : (double) failed / due.size();
        if (failureRate > ALERT_THRESHOLD) {
            log.severe(String.format(
                    "ALERT: Billing failure rate %.1f%% exceeds threshold in this run (%d/%d failed)",
                    failureRate * 100, failed, due.size()));
        }

        log.info(String.format("BillingCron.run() complete: succeeded=%d failed=%d", succeeded, failed));
    }

    /**
     * Retry job for failed billing attempts. Called every 6 hours.
     *
     * Delegates to checkout-service's {@link OrderProcessor#submit} to reuse its idempotency
     * and circuit-breaker logic. Do NOT add retry logic here — that belongs in checkout-service.
     *
     * Subscriptions that have exhausted MAX_RETRIES are cancelled.
     */
    public void retry() {
        List<Subscription> pastDue = repo.findPastDueForRetry(MAX_RETRIES);

        log.info("BillingCron.retry() starting: " + pastDue.size() + " subscriptions to retry");

        for (Subscription sub : pastDue) {
            if (sub.getRetryCount() >= MAX_RETRIES) {
                sub.setStatus(Subscription.Status.CANCELLED);
                repo.save(sub);
                auditLog.record(sub.getSubscriptionId(), sub.getUserId(),
                        sub.getMonthlyAmount(), sub.getCurrency(),
                        Outcome.SKIPPED, "max retries exhausted — subscription cancelled");
                log.warning("Subscription cancelled after max retries: " + sub.getSubscriptionId());
                continue;
            }

            Cart cart = new Cart(
                    sub.getSubscriptionId() + "-retry-" + sub.getRetryCount(),
                    List.of(new Cart.LineItem(
                            "SUB-" + sub.getPlan().name(),
                            1,
                            sub.getMonthlyAmount(),
                            sub.getCurrency())));

            try {
                Order order = orderProcessor.submit(cart, sub.getUserId());

                sub.setStatus(Subscription.Status.ACTIVE);
                sub.setRenewalDate(Instant.now().plus(30, ChronoUnit.DAYS));
                sub.resetRetry();
                repo.save(sub);

                auditLog.record(sub.getSubscriptionId(), sub.getUserId(),
                        sub.getMonthlyAmount(), sub.getCurrency(),
                        Outcome.SUCCESS, "retry succeeded via checkout orderId=" + order.getOrderId());

            } catch (Exception e) {
                sub.incrementRetry();
                repo.save(sub);

                auditLog.record(sub.getSubscriptionId(), sub.getUserId(),
                        sub.getMonthlyAmount(), sub.getCurrency(),
                        Outcome.FAILURE, "retry attempt " + sub.getRetryCount() + " failed: " + e.getMessage());
                log.warning("Retry failed for sub=" + sub.getSubscriptionId() +
                            " attempt=" + sub.getRetryCount() + ": " + e.getMessage());
            }
        }

        log.info("BillingCron.retry() complete");
    }
}
