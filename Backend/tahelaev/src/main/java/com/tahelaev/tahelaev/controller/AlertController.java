package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.AlertAcknowledgeDto;
import com.tahelaev.tahelaev.dto.AlertDto;
import com.tahelaev.tahelaev.service.AlertService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/alerts")
@RequiredArgsConstructor
public class AlertController {

    private final AlertService alertService;
    private final TenantAccessGuard tenantAccessGuard = new TenantAccessGuard();

    @GetMapping("/fleet/{fleetId}")
    public ResponseEntity<List<AlertDto>> getFleetAlerts(
            @PathVariable UUID fleetId,
            @RequestParam(required = false) Boolean unacknowledgedOnly,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(alertService.getAlertsByFleet(fleetId, unacknowledgedOnly));
    }

    @GetMapping("/fleet/{fleetId}/history")
    public ResponseEntity<List<AlertDto>> getFleetAlertHistory(
            @PathVariable UUID fleetId,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(alertService.getAlertHistoryByFleet(fleetId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AlertDto> getAlertById(
            @PathVariable UUID id,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        AlertDto alert = alertService.getAlertById(id);
        tenantAccessGuard.checkReadAccess(alert.getFleetId(), callerFleetId, callerRole);
        return ResponseEntity.ok(alert);
    }

    @PostMapping("/{id}/acknowledge")
    public ResponseEntity<AlertDto> acknowledgeAlert(
            @PathVariable UUID id,
            @Valid @RequestBody AlertAcknowledgeDto request,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        if (callerFleetId != null || callerRole != null) {
            AlertDto existing = alertService.getAlertById(id);
            tenantAccessGuard.checkWriteAccess(existing.getFleetId(), callerFleetId, callerRole);
        }
        return ResponseEntity.ok(alertService.acknowledgeAlert(id, request.getSystemAdminId()));
    }

    @PostMapping("/fleet/{fleetId}/check-delays")
    public ResponseEntity<List<AlertDto>> checkDelayedDeliveries(
            @PathVariable UUID fleetId,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(alertService.checkDelayedDeliveries(fleetId));
    }
}
