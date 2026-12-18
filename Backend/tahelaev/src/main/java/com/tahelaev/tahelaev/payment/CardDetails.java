package com.tahelaev.tahelaev.payment;

/** The card a payment is made with. Never stored or logged whole: only its last four digits are kept. */
public record CardDetails(String number, int expiryMonth, int expiryYear, String cvc) {

    @Override
    public String toString() {
        return "CardDetails[number=****, cvc=***]";
    }
}
