package com.tahelaev.tahelaev.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PricePreviewRequestDto {

    @NotNull(message = "Fleet ID is required")
    private UUID fleetId;

    /** Where the order would go; the server geocodes it and measures the route (BR7). */
    private String deliveryAddress;

    /** Only used when geocoding is switched off; otherwise the server measures the route itself. */
    private Float distanceKm;

    @NotEmpty(message = "Add at least one medicine")
    private List<ItemCreateDto> items;
}
