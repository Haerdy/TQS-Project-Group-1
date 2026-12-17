package com.tahelaev.tahelaev.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "Payload to register a new delivery robot")
public class RobotCreateRequestDto {

    @Schema(description = "Unique robot name within the fleet", example = "AV-REF-01")
    @NotBlank(message = "Robot name is required")
    private String name;

    @Schema(description = "Hardware model name", example = "MediBot X2")
    private String model;

    @Schema(description = "Target hospital fleet UUID")
    @NotNull(message = "Fleet ID is required")
    private UUID fleetId;

    @Schema(description = "Robot category", allowableValues = {"STANDARD", "BASE", "REFRIGERATED"}, example = "REFRIGERATED")
    @NotBlank(message = "Robot type is required (BASE/STANDARD or REFRIGERATED)")
    private String robotType;

    @Schema(description = "Maximum payload capacity in kilograms", example = "10.0")
    @NotNull(message = "Payload capacity must be greater than 0")
    @Positive(message = "Payload capacity must be greater than 0")
    private Float maxWeight;

    @Schema(description = "Maximum speed in km/h", example = "20.0", defaultValue = "20.0")
    @Builder.Default
    private Float maxSpeedKm = 20.0f;

    @Schema(description = "Cargo compartment volume in liters", example = "50.0", defaultValue = "50.0")
    @Builder.Default
    private Double cargoSpaceLiters = 50.0;

    // Optional temperature bounds for refrigerated robots
    @Schema(description = "Minimum safe compartment temperature in °C (refrigerated only)", example = "2.0")
    private Float minTempC;
    @Schema(description = "Maximum safe compartment temperature in °C (refrigerated only)", example = "8.0")
    private Float maxTempC;
    @Schema(description = "Target compartment temperature in °C (refrigerated only)", example = "4.0")
    private Float targetTempC;
}
