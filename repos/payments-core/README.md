# payments-core

Core payment processing service. Acts as the single gateway for all financial transactions across the platform.

## Purpose
Provides a unified API for charging customers and processing refunds. All downstream services must go through payments-core — no service is allowed to call the payment processor directly.

## Dependencies
- Stripe SDK (external payment processor)
- Internal fraud detection service

## Public API

### PaymentService

```java
// Charges a customer. Returns a transaction ID on success.
// Throws PaymentException on decline or network failure.
String charge(String userId, double amount, String currency)

// Initiates a refund for a completed transaction.
// Returns true if refund was accepted by the processor.
boolean refund(String transactionId)
```

### AuthService

```java
// Validates a bearer token. Returns the decoded user principal.
// Throws UnauthorizedException if token is expired or invalid.
UserPrincipal validate(String token)
```

## Known Callers
- **checkout-service**: calls `charge()` on order submission, `refund()` on cancellation
- **subscription-service**: calls `charge()` for recurring billing runs

## Deployment
- Runs as a standalone JVM service on port 8080
- Stateless; all transaction state is in Stripe and the audit DB
- SLA: p99 < 400ms for charge(), p99 < 600ms for refund()

## Breaking Change Policy
Any change to `charge()` or `refund()` signatures is considered a breaking change and requires a coordinated deploy across all callers before the payments-core release goes live.
