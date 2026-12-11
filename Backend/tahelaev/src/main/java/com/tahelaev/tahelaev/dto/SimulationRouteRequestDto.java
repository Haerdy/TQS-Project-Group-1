package com.tahelaev.tahelaev.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SimulationRouteRequestDto {

    @NotNull(message = "Origin location is required")
    private LocationDto origin;

    @NotNull(message = "Destination location is required")
    private LocationDto destination;

    @Positive(message = "Route distance must be greater than 0")
    private Float totalDistanceKm;
}
