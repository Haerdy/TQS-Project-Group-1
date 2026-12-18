package com.tahelaev.tahelaev;

import com.tahelaev.tahelaev.dto.PaymentRequestDto;
import com.tahelaev.tahelaev.payment.SandboxPaymentGateway;

/** Sandbox test cards for order requests: these never move real money. */
public final class PaymentFixture {

    /** JSON for the "payment" field of an order with a card the sandbox approves. */
    public static final String APPROVED_JSON = card(SandboxPaymentGateway.APPROVED_CARD);

    private PaymentFixture() {
    }

    public static String card(String number) {
        return """
                {"cardNumber": "%s", "expiryMonth": 12, "expiryYear": 2099, "cvc": "123"}"""
                .formatted(number);
    }

    public static PaymentRequestDto approved() {
        return PaymentRequestDto.builder()
                .cardNumber(SandboxPaymentGateway.APPROVED_CARD).expiryMonth(12).expiryYear(2099).cvc("123").build();
    }
}
