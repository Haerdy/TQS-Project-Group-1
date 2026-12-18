package com.tahelaev.tahelaev.payment;

/** The payment gateway refused the card; the order is not created (HTTP 402). */
public class PaymentDeclinedException extends RuntimeException {
    public PaymentDeclinedException(String message) {
        super(message);
    }
}
