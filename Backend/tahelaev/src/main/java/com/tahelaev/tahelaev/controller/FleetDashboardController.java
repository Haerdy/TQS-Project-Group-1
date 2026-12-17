package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.ActiveOrderDto;
import com.tahelaev.tahelaev.dto.ErrorResponseDto;
import com.tahelaev.tahelaev.dto.FleetDashboardDto;
import com.tahelaev.tahelaev.dto.FleetSummaryDto;
import com.tahelaev.tahelaev.service.FleetDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/fleets/{fleetId}/dashboard")
@RequiredArgsConstructor
@Tag(name = "Fleet Dashboard")
public class FleetDashboardController {

    private final FleetDashboardService fleetDashboardService;
    private final TenantAccessGuard tenantAccessGuard;

    @Operation(
            summary = "Get full live fleet dashboard snapshot",
            description = "US11. Returns summary counters, active orders, robots, and alerts for the fleet. Roles: `SYSTEM_ADMIN` (own fleet) or `PLATFORM_ADMIN` (read-only support).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Dashboard snapshot returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping
    public ResponseEntity<FleetDashboardDto> getDashboard(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`, `PLATFORM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(fleetDashboardService.getFleetDashboard(fleetId));
    }

    @Operation(
            summary = "Get fleet summary metrics",
            description = "Returns aggregate robot status and order counts for the fleet. Roles: `SYSTEM_ADMIN` (own fleet) or `PLATFORM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Fleet summary returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/summary")
    public ResponseEntity<FleetSummaryDto> getFleetSummary(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`, `PLATFORM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(fleetDashboardService.getFleetSummary(fleetId));
    }

    @Operation(
            summary = "List active orders for a fleet",
            description = "Returns all non-terminal orders currently waiting, assigned, or in transit. Roles: `SYSTEM_ADMIN` (own fleet) or `PLATFORM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Active orders returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/active-orders")
    public ResponseEntity<List<ActiveOrderDto>> getActiveOrders(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`, `PLATFORM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(fleetDashboardService.getActiveOrders(fleetId));
    }

    @Operation(
            summary = "Subscribe to live dashboard updates (SSE)",
            description = "Opens a Server-Sent Events (`text/event-stream`) connection pushing real-time telemetry, order, and alert updates for the fleet. Roles: `SYSTEM_ADMIN` (own fleet) or `PLATFORM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "SSE stream established",
                    content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE)),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamDashboard(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`, `PLATFORM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return fleetDashboardService.subscribeToLiveUpdates(fleetId);
    }
}
