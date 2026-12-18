package com.tahelaev.tahelaev.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.tahelaev.tahelaev.enums.Size;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "Payload to create a multi-item medicine delivery order")
public class ParcelCreateRequestDto {

    @Schema(description = "Ordering End User UUID (overridden by authenticated session when role is END_USER)")
    @NotNull(message = "End user ID is required")
    private UUID endUserId;

    @Schema(description = "Hospital fleet UUID (overridden by authenticated session when role is END_USER)")
    @NotNull(message = "Fleet ID is required")
    private UUID fleetId;

    @Schema(description = "Delivery destination address", example = "Rua da Boavista 12, Aveiro")
    @NotBlank(message = "Destination is required")
    private String deliveryAddress;

    @Schema(description = "Estimated parcel size", defaultValue = "M")
    @Builder.Default
    private Size size = Size.M;

    @Schema(description = "Whether the order should be prioritized as urgent", example = "false")
    @JsonProperty("isUrgent")
    private boolean isUrgent;
    @Schema(description = "Optional requested pickup deadline")
    private LocalDateTime pickupDeadline;
    /** Only used when geocoding is switched off; otherwise the server measures the route itself. */
    @Schema(description = "Optional one-way delivery distance in km (used only when geocoding is disabled)", example = "2.5")
    private Float distanceKm;

    @Schema(description = "Medicine items included in the parcel (at least one required)")
    @NotEmpty(message = "Add at least one medicine")
    private List<ItemCreateDto> items;

    /** The order is paid when it is confirmed (sandbox gateway); without an approved payment it is not created. */
    @Schema(description = "Card that pays the order's frozen total on confirmation (sandbox gateway; never stored)")
    @NotNull(message = "Payment details are required")
    @Valid
    private PaymentRequestDto payment;
}
