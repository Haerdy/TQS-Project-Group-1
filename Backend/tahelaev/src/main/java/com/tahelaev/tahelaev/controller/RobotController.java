package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.RobotCreateRequestDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleLogDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleUpdateDto;
import com.tahelaev.tahelaev.dto.RobotMalfunctionRequestDto;
import com.tahelaev.tahelaev.dto.RobotRecallRequestDto;
import com.tahelaev.tahelaev.dto.RobotRecallResponseDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.dto.RobotUpdateRequestDto;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.service.DispatchService;
import com.tahelaev.tahelaev.service.RobotService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/robots")
@RequiredArgsConstructor
public class RobotController {

    private final RobotService robotService;
    private final DispatchService dispatchService;
    private final TenantAccessGuard tenantAccessGuard = new TenantAccessGuard();

    @PostMapping
    public ResponseEntity<RobotDto> registerRobot(@Valid @RequestBody RobotCreateRequestDto request) {
        RobotDto robot = robotService.registerRobot(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(robot);
    }

    @GetMapping("/fleet/{fleetId}")
    public ResponseEntity<List<RobotDto>> getFleetRobots(
            @PathVariable UUID fleetId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) RobotStatus status,
            @RequestParam(required = false) RobotLifecycle lifecycle,
            @RequestParam(required = false) String search,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(robotService.getFleetRobots(fleetId, type, status, lifecycle, search));
    }

    @GetMapping("/fleet/{fleetId}/{robotId}")
    public ResponseEntity<RobotDto> getRobotById(
            @PathVariable UUID fleetId,
            @PathVariable UUID robotId,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(robotService.getRobotById(robotId, fleetId));
    }

    @PutMapping("/fleet/{fleetId}/{robotId}")
    public ResponseEntity<RobotDto> updateRobot(
            @PathVariable UUID fleetId,
            @PathVariable UUID robotId,
            @Valid @RequestBody RobotUpdateRequestDto request) {
        return ResponseEntity.ok(robotService.updateRobot(robotId, fleetId, request));
    }

    @PatchMapping("/fleet/{fleetId}/{robotId}/lifecycle")
    public ResponseEntity<RobotDto> updateLifecycle(
            @PathVariable UUID fleetId,
            @PathVariable UUID robotId,
            @Valid @RequestBody RobotLifecycleUpdateDto request) {
        return ResponseEntity.ok(robotService.updateLifecycle(robotId, fleetId, request));
    }

    @GetMapping("/fleet/{fleetId}/{robotId}/lifecycle/allowed-transitions")
    public ResponseEntity<List<RobotLifecycle>> getAllowedLifecycleTransitions(
            @PathVariable UUID fleetId,
            @PathVariable UUID robotId) {
        return ResponseEntity.ok(robotService.getAllowedLifecycleTransitions(robotId, fleetId));
    }

    @GetMapping("/fleet/{fleetId}/{robotId}/lifecycle/history")
    public ResponseEntity<List<RobotLifecycleLogDto>> getLifecycleHistory(
            @PathVariable UUID fleetId,
            @PathVariable UUID robotId) {
        return ResponseEntity.ok(robotService.getLifecycleHistory(robotId, fleetId));
    }

    @DeleteMapping("/fleet/{fleetId}/{robotId}")
    public ResponseEntity<Void> deleteRobot(@PathVariable UUID fleetId, @PathVariable UUID robotId) {
        robotService.deleteRobot(robotId, fleetId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/telemetry")
    public ResponseEntity<RobotDto> updateTelemetry(
            @PathVariable UUID id,
            @RequestBody RobotTelemetryDto telemetry) {
        return ResponseEntity.ok(robotService.updateTelemetry(id, telemetry));
    }

    @PostMapping("/fleet/{fleetId}/{robotId}/pause")
    public ResponseEntity<RobotDto> pauseRobot(
            @PathVariable UUID fleetId,
            @PathVariable UUID robotId,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkWriteAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(robotService.pauseRobot(robotId, fleetId));
    }

    @PostMapping("/fleet/{fleetId}/{robotId}/resume")
    public ResponseEntity<RobotDto> resumeRobot(
            @PathVariable UUID fleetId,
            @PathVariable UUID robotId,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkWriteAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(robotService.resumeRobot(robotId, fleetId));
    }

    @PostMapping("/fleet/{fleetId}/{robotId}/recall")
    public ResponseEntity<RobotRecallResponseDto> recallRobot(
            @PathVariable UUID fleetId,
            @PathVariable UUID robotId,
            @Valid @RequestBody RobotRecallRequestDto request,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkWriteAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(dispatchService.recallRobotWithDetails(robotId, fleetId, request));
    }

    @PostMapping("/{id}/malfunction")
    public ResponseEntity<RobotDto> reportMalfunction(
            @PathVariable UUID id,
            @RequestBody(required = false) RobotMalfunctionRequestDto request) {
        String reason = request != null ? request.getReason() : null;
        return ResponseEntity.ok(dispatchService.reportRobotMalfunction(id, reason));
    }
}
