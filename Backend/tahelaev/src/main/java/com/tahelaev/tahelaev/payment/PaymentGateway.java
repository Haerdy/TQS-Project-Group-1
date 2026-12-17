package com.tahelaev.tahelaev.payment;

import java.time.LocalDateTime;

/**
 * Takes payment for orders. The MVP has no live payment processing (see README), so the only
 * implementation is {@link SandboxPaymentGateway}; a real provider would implement this interface.
 */
public interface PaymentGateway {

    /**
     * Charges the card.
     *
     * @throws com.tahelaev.tahelaev.exception.BadRequestException if the card details are malformed
     * @throws PaymentDeclinedException if the card is refused
     */
    PaymentReceipt charge(float amount, CardDetails card);

    /**
     * Refunds a charge in full and returns when it was refunded. Must be idempotent: refunding the same
     * reference again returns the original refund and moves no money, so a retried cancellation or a
     * repeated compensating refund never pays out twice.
     */
    LocalDateTime refund(String reference);
}
