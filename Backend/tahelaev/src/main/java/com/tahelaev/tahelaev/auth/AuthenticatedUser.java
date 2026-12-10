package com.tahelaev.tahelaev.auth;

import java.io.Serializable;
import java.util.UUID;

/** Minimal session-safe identity; entities are deliberately not stored in the HTTP session. */
public record AuthenticatedUser(UUID id, String name, String email, String role, UUID fleetId, String address)
        implements Serializable {
    public static final String SESSION_ATTRIBUTE = "authenticatedUser";

    /** Convenience 5-arg constructor kept for tests/callers that do not carry an address. */
    public AuthenticatedUser(UUID id, String name, String email, String role, UUID fleetId) {
        this(id, name, email, role, fleetId, null);
    }
}
