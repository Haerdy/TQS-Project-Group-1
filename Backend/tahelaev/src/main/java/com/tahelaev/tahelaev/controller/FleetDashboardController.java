package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.ActiveOrderDto;
import com.tahelaev.tahelaev.dto.FleetDashboardDto;
import com.tahelaev.tahelaev.dto.FleetSummaryDto;
import com.tahelaev.tahelaev.service.FleetDashboardService;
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
public class FleetDashboardController {

    private final FleetDashboardService fleetDashboardService;
    private final TenantAccessGuard tenantAccessGuard;

    @GetMapping
    public ResponseEntity<FleetDashboardDto> getDashboard(
            @PathVariable UUID fleetId,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(fleetDashboardService.getFleetDashboard(fleetId));
    }

    @GetMapping("/summary")
    public ResponseEntity<FleetSummaryDto> getFleetSummary(
            @PathVariable UUID fleetId,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(fleetDashboardService.getFleetSummary(fleetId));
    }

    @GetMapping("/active-orders")
    public ResponseEntity<List<ActiveOrderDto>> getActiveOrders(
            @PathVariable UUID fleetId,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(fleetDashboardService.getActiveOrders(fleetId));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamDashboard(
            @PathVariable UUID fleetId,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return fleetDashboardService.subscribeToLiveUpdates(fleetId);
    }
}
