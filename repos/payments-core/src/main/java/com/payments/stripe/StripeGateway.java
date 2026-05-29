package com.payments.stripe;

import com.payments.exception.PaymentException;

import java.util.UUID;
import java.util.logging.Logger;

/**
 * Thin wrapper around the Stripe SDK. Swap this out to change payment processors
 * without touching PaymentService.
 */
public class StripeGateway {

    private static final Logger log = Logger.getLogger(StripeGateway.class.getName());

    private final String apiKey;

    public StripeGateway(String apiKey) {
        this.apiKey = apiKey;
    }

    public String charge(String customerId, long amountCents, String currency) {
        log.info(String.format("Stripe charge: customer=%s amount=%d %s", customerId, amountCents, currency));
        // In production: Stripe.apiKey = apiKey; PaymentIntent.create(params)
        if (amountCents <= 0) {
            throw new PaymentException("INVALID_AMOUNT", "Amount must be positive");
        }
        return "ch_" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
    }

    public boolean refund(String chargeId) {
        log.info("Stripe refund for charge: " + chargeId);
        // In production: Refund.create(params)
        if (chargeId == null || !chargeId.startsWith("ch_")) {
            throw new PaymentException("INVALID_CHARGE_ID", "Charge ID format invalid: " + chargeId);
        }
        return true;
    }
}
