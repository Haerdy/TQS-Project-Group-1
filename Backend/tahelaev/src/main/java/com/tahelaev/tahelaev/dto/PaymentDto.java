package com.tahelaev.tahelaev.dto;

import com.tahelaev.tahelaev.enums.PaymentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentDto {
    private String reference;
    private PaymentStatus status;
    private String cardLast4;
    private float amount;
    private LocalDateTime paidAt;
    private LocalDateTime refundedAt;
}
