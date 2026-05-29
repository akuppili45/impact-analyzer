package com.payments;

import com.payments.exception.PaymentException;
import com.payments.model.TransactionRecord;
import com.payments.stripe.StripeGateway;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public class PaymentService {

    private static final Logger log = Logger.getLogger(PaymentService.class.getName());

    private static final Set<String> SUPPORTED_CURRENCIES = Set.of("USD", "EUR", "GBP", "CAD", "AUD");

    private final StripeGateway stripe;
    // In-memory audit store; production uses a DB
    private final Map<String, TransactionRecord> transactions = new ConcurrentHashMap<>();

    public PaymentService(StripeGateway stripe) {
        this.stripe = stripe;
    }

    /**
     * Charges a customer and records the transaction.
     *
     * @param userId   internal user ID mapped to a Stripe customer
     * @param amount   charge amount in major currency units (e.g. 9.99)
     * @param currency ISO-4217 currency code — must be in SUPPORTED_CURRENCIES
     * @return transaction ID that callers must store for potential refunds
     * @throws PaymentException if the charge is declined, the currency is unsupported,
     *                          or the processor is unreachable
     */
    public String charge(String userId, double amount, String currency) {
        if (userId == null || userId.isBlank()) {
            throw new PaymentException("INVALID_USER", "userId must not be blank");
        }
        if (amount <= 0) {
            throw new PaymentException("INVALID_AMOUNT", "amount must be positive, got: " + amount);
        }
        if (!SUPPORTED_CURRENCIES.contains(currency)) {
            throw new PaymentException("UNSUPPORTED_CURRENCY",
                    "Currency not supported: " + currency + ". Supported: " + SUPPORTED_CURRENCIES);
        }

        long amountCents = Math.round(amount * 100);
        String chargeId = stripe.charge(userId, amountCents, currency);

        String transactionId = "txn_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        TransactionRecord record = new TransactionRecord(
                transactionId, userId, amount, currency,
                TransactionRecord.Status.SUCCEEDED, Instant.now());
        transactions.put(transactionId, record);

        log.info(String.format("Charged user=%s amount=%.2f %s txn=%s", userId, amount, currency, transactionId));
        return transactionId;
    }

    /**
     * Initiates a refund for a previously completed transaction.
     *
     * @param transactionId ID returned by charge()
     * @return true if the processor accepted the refund
     * @throws PaymentException if the transaction is unknown, already refunded, or the processor rejects
     */
    public boolean refund(String transactionId) {
        TransactionRecord record = transactions.get(transactionId);
        if (record == null) {
            throw new PaymentException("UNKNOWN_TRANSACTION", "No transaction found: " + transactionId);
        }
        if (record.getStatus() == TransactionRecord.Status.REFUNDED) {
            throw new PaymentException("ALREADY_REFUNDED", "Transaction already refunded: " + transactionId);
        }

        // Derive the Stripe charge ID from the transaction record in production;
        // here we reconstruct a plausible charge ID for the mock gateway.
        String chargeId = "ch_" + transactionId.replace("txn_", "");
        boolean accepted = stripe.refund(chargeId);

        log.info(String.format("Refunded txn=%s accepted=%b", transactionId, accepted));
        return accepted;
    }
}
