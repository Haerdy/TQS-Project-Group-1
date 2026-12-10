package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.exception.AccessDeniedException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class TenantAccessGuard {

    public void checkReadAccess(UUID requestedFleetId, UUID callerFleetId, String callerRole) {
        if (callerRole != null && !callerRole.isBlank()) {
            String normalized = callerRole.trim().toUpperCase();
            if ("END_USER".equals(normalized)) {
                throw new AccessDeniedException("End Users cannot access fleet management operations");
            }
            if ("PLATFORM_ADMIN".equals(normalized)) {
                return;
            }
        }
        if (callerFleetId != null && requestedFleetId != null && !callerFleetId.equals(requestedFleetId)) {
            throw new ResourceNotFoundException("Fleet not found: " + requestedFleetId);
        }
    }

    public void checkWriteAccess(UUID requestedFleetId, UUID callerFleetId, String callerRole) {
        if (callerRole != null && !callerRole.isBlank()) {
            String normalized = callerRole.trim().toUpperCase();
            if ("END_USER".equals(normalized)) {
                throw new AccessDeniedException("End Users cannot perform fleet management actions");
            }
            if ("PLATFORM_ADMIN".equals(normalized)) {
                throw new AccessDeniedException("Platform Admin has read-only support access");
            }
        }
        if (callerFleetId != null && requestedFleetId != null && !callerFleetId.equals(requestedFleetId)) {
            throw new ResourceNotFoundException("Fleet not found: " + requestedFleetId);
        }
    }
}
