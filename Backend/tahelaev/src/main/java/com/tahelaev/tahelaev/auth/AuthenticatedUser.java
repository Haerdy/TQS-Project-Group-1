package com.tahelaev.tahelaev.auth;

import java.io.Serializable;
import java.util.UUID;

/** Minimal session-safe identity; entities are deliberately not stored in the HTTP session. */
public record AuthenticatedUser(UUID id, String name, String email, String role, UUID fleetId)
        implements Serializable {
    public static final String SESSION_ATTRIBUTE = "authenticatedUser";
}
