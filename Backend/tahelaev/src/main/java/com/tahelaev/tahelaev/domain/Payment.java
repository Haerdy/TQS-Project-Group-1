package com.tahelaev.tahelaev.domain;

import com.tahelaev.tahelaev.enums.PaymentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** An order's payment (sandbox). Only the card's last four digits are stored, never the full number or CVC. */
@Embeddable
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Payment {

    @Column(name = "payment_reference")
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status")
    private PaymentStatus status;

    @Column(name = "payment_card_last4")
    private String cardLast4;

    /** Boxed: the column is null for orders placed before payments existed (Parcel.payment is nullable). */
    @Column(name = "payment_amount")
    private Float amount;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "refunded_at")
    private LocalDateTime refundedAt;
}
