package com.tahelaev.tahelaev.controller;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.exception.ForbiddenOperationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TenantAccessGuardTest {
    private final TenantAccessGuard guard = new TenantAccessGuard();
    private final UUID requested = UUID.randomUUID();

    @Test
    @Requirement("TG-9")
    void readAllowsUnscopedAndMatchingCallersAndPlatformAdmin() {
        guard.checkReadAccess(requested, requested, "SYSTEM_ADMIN");
        guard.checkReadAccess(requested, null, "SYSTEM_ADMIN");
        guard.checkReadAccess(requested, UUID.randomUUID(), " PLATFORM_ADMIN ");
        guard.checkReadAccess(requested, null, null);
        guard.checkReadAccess(requested, null, " ");
    }

    @Test
    @Requirement("TG-9")
    void readRejectsEndUserAndHidesOtherTenant() {
        assertThrows(ForbiddenOperationException.class, () -> guard.checkReadAccess(requested, requested, " end_user "));
        assertThrows(ResourceNotFoundException.class, () -> guard.checkReadAccess(requested, UUID.randomUUID(), "SYSTEM_ADMIN"));
    }

    @Test
    @Requirement("TG-9")
    void writeAllowsMatchingAndUnscopedCallersButRejectsRestrictedRoles() {
        guard.checkWriteAccess(requested, requested, "SYSTEM_ADMIN");
        guard.checkWriteAccess(requested, null, "SYSTEM_ADMIN");
        assertThrows(ForbiddenOperationException.class, () -> guard.checkWriteAccess(requested, requested, "END_USER"));
        assertThrows(ForbiddenOperationException.class, () -> guard.checkWriteAccess(requested, requested, "PLATFORM_ADMIN"));
        assertThrows(ResourceNotFoundException.class, () -> guard.checkWriteAccess(requested, UUID.randomUUID(), "SYSTEM_ADMIN"));
    }
}
