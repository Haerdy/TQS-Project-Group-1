package com.tahelaev.tahelaev.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.tahelaev.tahelaev.enums.Size;
import io.swagger.v3.oas.annotations.media.Schema;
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

    @Schema(description = "Pickup address (e.g. hospital pharmacy)", example = "Central Pharmacy, Building A")
    @NotBlank(message = "Pickup address is required")
    private String pickupAddress;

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
    @Schema(description = "Estimated one-way delivery distance in kilometers", example = "2.5")
    private float distanceKm;

    @Schema(description = "Medicine items included in the parcel (at least one required)")
    @NotEmpty(message = "Add at least one medicine")
    private List<ItemCreateDto> items;
}
