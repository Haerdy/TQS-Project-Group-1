package com.tahelaev.tahelaev.auth;

import io.swagger.v3.oas.annotations.media.Schema;

import java.io.Serializable;
import java.util.UUID;

/** Minimal session-safe identity; entities are deliberately not stored in the HTTP session. */
@Schema(description = "Authenticated session user identity")
public record AuthenticatedUser(
        @Schema(description = "User UUID") UUID id,
        @Schema(description = "Full name", example = "Maria Silva") String name,
        @Schema(description = "Email address", example = "maria@email.com") String email,
        @Schema(description = "Role", allowableValues = {"PLATFORM_ADMIN", "SYSTEM_ADMIN", "END_USER"}, example = "END_USER") String role,
        @Schema(description = "Associated hospital fleet UUID (null for Platform Admin)") UUID fleetId,
        @Schema(description = "Default delivery address (End Users)") String address,
        @Schema(description = "Default hospital pickup address") String pickupAddress,
        @Schema(description = "Associated hospital name (null for Platform Admin)", example = "Hospital Central de Aveiro") String fleetName)
        implements Serializable {
    public static final String SESSION_ATTRIBUTE = "authenticatedUser";

    /** Without a hospital name (tests and callers that only need the identity). */
    public AuthenticatedUser(UUID id, String name, String email, String role, UUID fleetId, String address, String pickupAddress) {
        this(id, name, email, role, fleetId, address, pickupAddress, null);
    }

    /** Without a hospital pickup point (admins, tests). */
    public AuthenticatedUser(UUID id, String name, String email, String role, UUID fleetId, String address) {
        this(id, name, email, role, fleetId, address, null);
    }

    /** Convenience 5-arg constructor kept for tests/callers that do not carry an address. */
    public AuthenticatedUser(UUID id, String name, String email, String role, UUID fleetId) {
        this(id, name, email, role, fleetId, null);
    }
}
