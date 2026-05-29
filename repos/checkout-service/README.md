# checkout-service

Manages the full order lifecycle: cart validation, order submission, and cancellation with refunds.

## Purpose
Orchestrates the checkout flow for all customer purchases. Responsible for validating cart contents, collecting payment via payments-core, and updating order state in the order database.

## Dependencies
- **payments-core**: for all payment operations
- order-db (internal Postgres instance)
- inventory-service (stock reservation)

## Public API

### OrderProcessor

```java
// Validates cart, reserves inventory, and charges the customer.
// Returns an Order object with status CONFIRMED on success.
// Throws OrderException if payment fails or inventory is unavailable.
Order submit(Cart cart, String userId)

// Cancels an order and initiates a refund if payment was collected.
// Returns true if cancellation was accepted.
boolean cancel(String orderId)
```

## Internal Call Graph
```
OrderProcessor.submit()
  └─ PaymentService.charge(userId, amount, currency)   ← payments-core

OrderProcessor.cancel()
  └─ PaymentService.refund(transactionId)              ← payments-core
```

## Deployment
- REST service on port 8081
- Requires payments-core to be reachable; fails fast if unavailable
- Circuit breaker: after 3 consecutive payment failures, submit() returns 503 for 30s

## Upgrade Notes
When payments-core releases a breaking change to charge(), checkout-service must be updated and deployed **before** the new payments-core version goes live. The PR-17 migration (idempotency key) required passing `cart.orderId` as the key — same pattern should be followed for future parameter additions.
