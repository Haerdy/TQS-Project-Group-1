package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.AlertAcknowledgeDto;
import com.tahelaev.tahelaev.dto.AlertDto;
import com.tahelaev.tahelaev.dto.ErrorResponseDto;
import com.tahelaev.tahelaev.service.AlertService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Alerts")
public class AlertController {

    private final AlertService alertService;
    private final TenantAccessGuard tenantAccessGuard = new TenantAccessGuard();

    @Operation(
            summary = "List alerts for a fleet",
            description = "Role: `SYSTEM_ADMIN` (own fleet). Optionally filters to unacknowledged alerts only.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "List of fleet alerts"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can access alerts", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/fleet/{fleetId}")
    public ResponseEntity<List<AlertDto>> getFleetAlerts(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "When `true`, returns only unacknowledged alerts") @RequestParam(required = false) Boolean unacknowledgedOnly,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(alertService.getAlertsByFleet(fleetId, unacknowledgedOnly));
    }

    @Operation(
            summary = "Get fleet alert history",
            description = "Role: `SYSTEM_ADMIN` (own fleet). Returns full historical alert records for the fleet.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Alert history returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/fleet/{fleetId}/history")
    public ResponseEntity<List<AlertDto>> getFleetAlertHistory(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(alertService.getAlertHistoryByFleet(fleetId));
    }

    @Operation(
            summary = "Get alert by ID",
            description = "Role: `SYSTEM_ADMIN` (own fleet).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Alert returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Alert not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/{id}")
    public ResponseEntity<AlertDto> getAlertById(
            @Parameter(description = "Alert UUID") @PathVariable UUID id,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        AlertDto alert = alertService.getAlertById(id);
        tenantAccessGuard.checkReadAccess(alert.getFleetId(), callerFleetId, callerRole);
        return ResponseEntity.ok(alert);
    }

    @Operation(
            summary = "Acknowledge an alert",
            description = "Role: `SYSTEM_ADMIN` (own fleet). Marks the alert as acknowledged by the specified system administrator.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Alert acknowledged"),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Alert not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/{id}/acknowledge")
    public ResponseEntity<AlertDto> acknowledgeAlert(
            @Parameter(description = "Alert UUID") @PathVariable UUID id,
            @Valid @RequestBody AlertAcknowledgeDto request,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        if (callerFleetId != null || callerRole != null) {
            AlertDto existing = alertService.getAlertById(id);
            tenantAccessGuard.checkWriteAccess(existing.getFleetId(), callerFleetId, callerRole);
        }
        return ResponseEntity.ok(alertService.acknowledgeAlert(id, request.getSystemAdminId()));
    }

    @Operation(
            summary = "Check for delayed deliveries",
            description = "Role: `SYSTEM_ADMIN` (own fleet). Scans active orders and raises delay alerts for deliveries exceeding ETA by more than 10 minutes.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Newly raised delay alerts"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/fleet/{fleetId}/check-delays")
    public ResponseEntity<List<AlertDto>> checkDelayedDeliveries(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(alertService.checkDelayedDeliveries(fleetId));
    }
}
