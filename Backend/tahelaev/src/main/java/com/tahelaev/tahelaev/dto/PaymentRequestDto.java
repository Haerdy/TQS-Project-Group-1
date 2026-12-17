package com.tahelaev.tahelaev.dto;

import com.tahelaev.tahelaev.payment.CardDetails;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/** Card details sent with a new order. The sandbox gateway approves or declines them; they are never stored. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentRequestDto {

    @NotBlank(message = "Card number is required")
    @ToString.Exclude
    private String cardNumber;

    @NotNull(message = "Card expiry month is required")
    private Integer expiryMonth;

    @NotNull(message = "Card expiry year is required")
    private Integer expiryYear;

    @NotBlank(message = "Card security code is required")
    @ToString.Exclude
    private String cvc;

    public CardDetails toCard() {
        return new CardDetails(cardNumber, expiryMonth, expiryYear, cvc);
    }
}
