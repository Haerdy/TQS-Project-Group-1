package com.tahelaev.tahelaev.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "Payload to onboard a new hospital fleet and its initial System Admin")
public class FleetCreateRequestDto {

    @Schema(description = "Hospital/fleet display name", example = "Hospital Central de Aveiro")
    @NotBlank(message = "Fleet name is required")
    private String fleetName;

    @Schema(description = "Hospital pickup address", example = "Av. Artur Ravara, Aveiro")
    @NotBlank(message = "Pickup address is required")
    private String pickupAddress;

    /** Optional coordinates of the pickup point; without them dispatch cannot rank robots by distance. */
    @Schema(description = "Optional pickup point latitude", example = "40.6340")
    private Double pickupLatitude;
    @Schema(description = "Optional pickup point longitude", example = "-8.6540")
    private Double pickupLongitude;

    @Schema(description = "Initial System Admin full name", example = "João Pereira")
    @NotBlank(message = "System admin name is required")
    private String systemAdminName;

    @Schema(description = "Initial System Admin email", example = "admin@hospitalaveiro.pt")
    @NotBlank(message = "System admin email is required")
    @Email(message = "System admin email must be valid")
    private String systemAdminEmail;

    @Schema(description = "Initial System Admin password", example = "password", format = "password")
    @NotBlank(message = "System admin password is required")
    private String systemAdminPassword;

    @Schema(description = "Optional Platform Manager UUID owning this fleet")
    private UUID platformManagerId;
}
