package com.tahelaev.tahelaev.payment;

import java.time.LocalDateTime;

/** What an approved charge returns: the gateway's reference, the card's last four digits and when it was paid. */
public record PaymentReceipt(String reference, String cardLast4, float amount, LocalDateTime paidAt) {
}
