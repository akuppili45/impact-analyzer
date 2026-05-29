# subscription-service

Handles recurring billing for all subscription plans. Runs on a scheduled cron and charges subscribers at their renewal dates.

## Purpose
Manages the full subscription lifecycle: plan activation, renewal billing, failed payment retries, and cancellation. The most critical downstream consumer of payments-core — a breaking change in charge() directly affects revenue collection.

## Dependencies
- **payments-core**: for all charge operations
- **checkout-service**: for retry flow (reuses OrderProcessor.submit() to get checkout-level idempotency and retry logic)
- subscription-db (internal MySQL instance)

## Public API

### BillingCron

```java
// Main billing job. Called by the scheduler every hour.
// Finds all subscriptions due for renewal and charges each subscriber.
// Logs results to the billing audit log.
void run()

// Retry job for failed billing attempts.
// Resubmits failed charges through checkout-service for consistent retry logic.
// Called every 6 hours for up to 3 retry cycles.
void retry()
```

## Internal Call Graph
```
BillingCron.run()
  └─ PaymentService.charge(userId, amount, currency)     ← payments-core

BillingCron.retry()
  └─ OrderProcessor.submit(cart, userId)                 ← checkout-service
       └─ PaymentService.charge(userId, amount, currency) ← payments-core
```

## Deployment
- Runs as a cron container, not a long-lived HTTP service
- Triggered by Kubernetes CronJob on schedule `0 * * * *`
- Must be redeployed whenever payments-core or checkout-service changes their public API

## Failure Handling
- `run()` is idempotent per billing cycle: uses subscriptionId + renewalDate as idempotency key
- `retry()` delegates retry logic to checkout-service entirely — do not add retry logic here
- Alert threshold: if >5% of charges fail in a single run(), PagerDuty alert fires

## Upgrade Notes
This service is impacted by **any** breaking change in payments-core or checkout-service. During the PR-17 migration, both run() and retry() required updates. The retry() method is doubly exposed: it calls checkout-service which itself calls payments-core, so a single payments-core breaking change can require updates at two levels here.
