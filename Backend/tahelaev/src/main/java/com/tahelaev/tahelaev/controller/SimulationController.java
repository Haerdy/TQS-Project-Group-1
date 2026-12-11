package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.MalfunctionEventDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.SimulationRouteRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStartRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStatusDto;
import com.tahelaev.tahelaev.dto.SimulationTickResultDto;
import com.tahelaev.tahelaev.service.SimulationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/simulation")
@Validated
@RequiredArgsConstructor
public class SimulationController {

    private final SimulationService simulationService;
    private final TenantAccessGuard tenantAccessGuard = new TenantAccessGuard();

    @PostMapping("/start")
    public ResponseEntity<SimulationStatusDto> start(
            @RequestBody(required = false) SimulationStartRequestDto request,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkWriteAccess(null, callerFleetId, callerRole);
        return ResponseEntity.ok(simulationService.start(request));
    }

    @PostMapping("/stop")
    public ResponseEntity<SimulationStatusDto> stop(
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkWriteAccess(null, callerFleetId, callerRole);
        return ResponseEntity.ok(simulationService.stop());
    }

    @PostMapping("/reset")
    public ResponseEntity<SimulationStatusDto> reset(
            @RequestParam(required = false) Long seed,
            @RequestParam(required = false) Double malfunctionProbability,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkWriteAccess(null, callerFleetId, callerRole);
        return ResponseEntity.ok(simulationService.reset(seed, malfunctionProbability));
    }

    @GetMapping("/status")
    public ResponseEntity<SimulationStatusDto> getStatus(
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(null, callerFleetId, callerRole);
        return ResponseEntity.ok(simulationService.getStatus());
    }

    @PostMapping("/tick")
    public ResponseEntity<SimulationTickResultDto> advanceTicks(
            @RequestParam(defaultValue = "1") @Min(1) @Max(1000) int count,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkWriteAccess(null, callerFleetId, callerRole);
        return ResponseEntity.ok(simulationService.advanceTicks(count));
    }

    @PostMapping("/robots/{robotId}/route")
    public ResponseEntity<RobotDto> assignRoute(
            @PathVariable UUID robotId,
            @Valid @RequestBody SimulationRouteRequestDto request,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        UUID robotFleetId = simulationService.getRobotFleetId(robotId);
        tenantAccessGuard.checkWriteAccess(robotFleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(simulationService.assignRoute(robotId, request));
    }

    @PostMapping("/robots/{robotId}/malfunction")
    public ResponseEntity<MalfunctionEventDto> injectMalfunction(
            @PathVariable UUID robotId,
            @RequestParam(required = false) String reason,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        UUID robotFleetId = simulationService.getRobotFleetId(robotId);
        tenantAccessGuard.checkWriteAccess(robotFleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(simulationService.injectMalfunction(robotId, reason));
    }
}