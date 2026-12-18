package com.tahelaev.tahelaev.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "User account representation (also used for public end-user registration)")
public class UserDto {
    @Schema(description = "User UUID", accessMode = Schema.AccessMode.READ_ONLY)
    private UUID id;
    @Schema(description = "Full name", example = "Maria Silva")
    private String name;
    @Schema(description = "Unique email address", example = "maria@email.com")
    private String email;
    @Schema(description = "Assigned role (`PLATFORM_ADMIN`, `SYSTEM_ADMIN`, or `END_USER`)", accessMode = Schema.AccessMode.READ_ONLY, example = "END_USER")
    private String role;
    @Schema(description = "Hospital fleet UUID this user belongs to")
    private UUID fleetId;
    @Schema(description = "Default delivery address (End Users)", example = "Rua da Boavista 12, Aveiro")
    private String address;
    /** Plain-text password used only on sign-up (POST /api/users/end-users); never populated on reads. */
    @Schema(description = "Plain-text password used only on sign-up; never returned in responses", accessMode = Schema.AccessMode.WRITE_ONLY, format = "password", example = "password")
    private String password;
}
