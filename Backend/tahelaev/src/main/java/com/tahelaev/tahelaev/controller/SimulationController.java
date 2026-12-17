package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.ErrorResponseDto;
import com.tahelaev.tahelaev.dto.MalfunctionEventDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.SimulationRouteRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStartRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStatusDto;
import com.tahelaev.tahelaev.dto.SimulationTickResultDto;
import com.tahelaev.tahelaev.service.SimulationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Simulation")
public class SimulationController {

    private final SimulationService simulationService;
    private final TenantAccessGuard tenantAccessGuard = new TenantAccessGuard();

    @Operation(
            summary = "Start the robot telemetry simulator",
            description = "US05. Starts a deterministic simulation run (optionally passing a random seed and tick configuration). Roles: `SYSTEM_ADMIN` or `PLATFORM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Simulation started"),
            @ApiResponse(responseCode = "400", description = "Invalid configuration",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Operator role required", content = @Content),
            @ApiResponse(responseCode = "409", description = "Simulation already running",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/start")
    public ResponseEntity<SimulationStatusDto> start(
            @RequestBody(required = false) SimulationStartRequestDto request,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkWriteAccess(null, callerFleetId, callerRole);
        return ResponseEntity.ok(simulationService.start(request));
    }

    @Operation(
            summary = "Stop the robot telemetry simulator",
            description = "US05. Stops the active simulation run. Roles: `SYSTEM_ADMIN` or `PLATFORM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Simulation stopped"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Operator role required", content = @Content)
    })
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

    @Operation(
            summary = "Get current simulator status",
            description = "US05. Returns whether the simulator is running, its seed, and current tick count. Roles: `SYSTEM_ADMIN` or `PLATFORM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Simulation status returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Operator role required", content = @Content)
    })
    @GetMapping("/status")
    public ResponseEntity<SimulationStatusDto> getStatus(
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(null, callerFleetId, callerRole);
        return ResponseEntity.ok(simulationService.getStatus());
    }

    @Operation(
            summary = "Advance the simulation by one or more ticks",
            description = "US05. Deterministically steps robot positions, battery drain, compartment temperatures, and delivery progress. Roles: `SYSTEM_ADMIN` or `PLATFORM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Simulation ticks executed"),
            @ApiResponse(responseCode = "400", description = "Invalid tick count",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Operator role required", content = @Content),
            @ApiResponse(responseCode = "409", description = "Simulation is not running",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/tick")
    public ResponseEntity<SimulationTickResultDto> advanceTicks(
            @Parameter(description = "Number of ticks to advance", example = "1")
            @RequestParam(defaultValue = "1") @Min(1) @Max(1000) int count,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkWriteAccess(null, callerFleetId, callerRole);
        return ResponseEntity.ok(simulationService.advanceTicks(count));
    }

    @Operation(
            summary = "Assign a simulated route to a robot",
            description = "US05. Attaches waypoints/route coordinates to a robot in the active simulation. Roles: `SYSTEM_ADMIN` or `PLATFORM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Route assigned"),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Operator role required", content = @Content),
            @ApiResponse(responseCode = "404", description = "Robot not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/robots/{robotId}/route")
    public ResponseEntity<RobotDto> assignRoute(
            @Parameter(description = "Robot UUID") @PathVariable UUID robotId,
            @Valid @RequestBody SimulationRouteRequestDto request,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        UUID robotFleetId = simulationService.getRobotFleetId(robotId);
        tenantAccessGuard.checkWriteAccess(robotFleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(simulationService.assignRoute(robotId, request));
    }

    @Operation(
            summary = "Inject a simulated malfunction on a robot",
            description = "US05. Triggers a fault event on the robot and propagates the malfunction to dispatch/alerting rules. Roles: `SYSTEM_ADMIN` or `PLATFORM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Malfunction injected"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Operator role required", content = @Content),
            @ApiResponse(responseCode = "404", description = "Robot not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/robots/{robotId}/malfunction")
    public ResponseEntity<MalfunctionEventDto> injectMalfunction(
            @Parameter(description = "Robot UUID") @PathVariable UUID robotId,
            @Parameter(description = "Optional malfunction reason", example = "Motor jam")
            @RequestParam(required = false) String reason,
            @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        UUID robotFleetId = simulationService.getRobotFleetId(robotId);
        tenantAccessGuard.checkWriteAccess(robotFleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(simulationService.injectMalfunction(robotId, reason));
    }
}