package com.tahelaev.tahelaev.dto;

import com.tahelaev.tahelaev.payment.CardDetails;
import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "Card details for the sandbox payment gateway. Test cards: 4242 4242 4242 4242 is approved, "
        + "4000 0000 0000 0002 is declined, 4000 0000 0000 9995 is declined for insufficient funds")
public class PaymentRequestDto {

    @Schema(description = "Card number, 13 to 19 digits (spaces or dashes allowed)", example = "4242 4242 4242 4242")
    @NotBlank(message = "Card number is required")
    @ToString.Exclude
    private String cardNumber;

    @Schema(description = "Expiry month (1-12); the card is valid until the end of this month", example = "12")
    @NotNull(message = "Card expiry month is required")
    private Integer expiryMonth;

    @Schema(description = "Four-digit expiry year (2000-9999)", example = "2030")
    @NotNull(message = "Card expiry year is required")
    private Integer expiryYear;

    @Schema(description = "Card security code, 3 or 4 digits", example = "123")
    @NotBlank(message = "Card security code is required")
    @ToString.Exclude
    private String cvc;

    public CardDetails toCard() {
        return new CardDetails(cardNumber, expiryMonth, expiryYear, cvc);
    }
}
