package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.ErrorResponseDto;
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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Robots")
public class RobotController {

    private final RobotService robotService;
    private final DispatchService dispatchService;
    private final TenantAccessGuard tenantAccessGuard = new TenantAccessGuard();

    @Operation(
            summary = "Register a new robot",
            description = "US03. Creates a `STANDARD` (or `BASE`) or `REFRIGERATED` robot in the `REGISTERED` lifecycle state. Role: `SYSTEM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Robot registered"),
            @ApiResponse(responseCode = "400", description = "Validation or business rule error",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can register robots", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "Robot name already exists in fleet",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping
    public ResponseEntity<RobotDto> registerRobot(@Valid @RequestBody RobotCreateRequestDto request) {
        RobotDto robot = robotService.registerRobot(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(robot);
    }

    @Operation(
            summary = "List and filter robots in a fleet",
            description = "US03. Filters by robot type, operational status, lifecycle state, or name search. Roles: `SYSTEM_ADMIN` (own fleet) or `PLATFORM_ADMIN` (read-only).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Matching robots returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/fleet/{fleetId}")
    public ResponseEntity<List<RobotDto>> getFleetRobots(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Filter by robot type (`STANDARD`, `REFRIGERATED`)") @RequestParam(required = false) String type,
            @Parameter(description = "Filter by operational status") @RequestParam(required = false) RobotStatus status,
            @Parameter(description = "Filter by lifecycle state") @RequestParam(required = false) RobotLifecycle lifecycle,
            @Parameter(description = "Case-insensitive search on robot name/model") @RequestParam(required = false) String search,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`, `PLATFORM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(robotService.getFleetRobots(fleetId, type, status, lifecycle, search));
    }

    @Operation(
            summary = "Get a robot by fleet and robot ID",
            description = "Roles: `SYSTEM_ADMIN` (own fleet) or `PLATFORM_ADMIN` (read-only).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Robot returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Robot or fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/fleet/{fleetId}/{robotId}")
    public ResponseEntity<RobotDto> getRobotById(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Robot UUID") @PathVariable UUID robotId,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`, `PLATFORM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkReadAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(robotService.getRobotById(robotId, fleetId));
    }

    @Operation(
            summary = "Update robot specifications",
            description = "US03. Updates mutable attributes (name, model, capacity, speed, temperature bounds). Role: `SYSTEM_ADMIN` (own fleet).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Robot updated"),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can update robots", content = @Content),
            @ApiResponse(responseCode = "404", description = "Robot or fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "Conflict with robot name or state",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PutMapping("/fleet/{fleetId}/{robotId}")
    public ResponseEntity<RobotDto> updateRobot(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Robot UUID") @PathVariable UUID robotId,
            @Valid @RequestBody RobotUpdateRequestDto request) {
        return ResponseEntity.ok(robotService.updateRobot(robotId, fleetId, request));
    }

    @Operation(
            summary = "Transition robot lifecycle state",
            description = "US04 / BR6. Transitions between `REGISTERED`, `ACTIVE`, `OUT_OF_SERVICE`, and `RETIRED` (terminal). Role: `SYSTEM_ADMIN` (own fleet).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lifecycle updated"),
            @ApiResponse(responseCode = "400", description = "Validation or disallowed transition",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can update lifecycle", content = @Content),
            @ApiResponse(responseCode = "404", description = "Robot or fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "Invalid lifecycle state transition",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PatchMapping("/fleet/{fleetId}/{robotId}/lifecycle")
    public ResponseEntity<RobotDto> updateLifecycle(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Robot UUID") @PathVariable UUID robotId,
            @Valid @RequestBody RobotLifecycleUpdateDto request) {
        return ResponseEntity.ok(robotService.updateLifecycle(robotId, fleetId, request));
    }

    @Operation(
            summary = "List allowed lifecycle transitions for a robot",
            description = "US04. Returns the valid next lifecycle states from the robot's current state. Roles: `SYSTEM_ADMIN` (own fleet) or `PLATFORM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Allowed transitions returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Robot or fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/fleet/{fleetId}/{robotId}/lifecycle/allowed-transitions")
    public ResponseEntity<List<RobotLifecycle>> getAllowedLifecycleTransitions(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Robot UUID") @PathVariable UUID robotId) {
        return ResponseEntity.ok(robotService.getAllowedLifecycleTransitions(robotId, fleetId));
    }

    @Operation(
            summary = "Get robot lifecycle audit history",
            description = "US04. Returns chronological log entries of lifecycle changes for the robot. Roles: `SYSTEM_ADMIN` (own fleet) or `PLATFORM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lifecycle history returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Robot or fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/fleet/{fleetId}/{robotId}/lifecycle/history")
    public ResponseEntity<List<RobotLifecycleLogDto>> getLifecycleHistory(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Robot UUID") @PathVariable UUID robotId) {
        return ResponseEntity.ok(robotService.getLifecycleHistory(robotId, fleetId));
    }

    @Operation(
            summary = "Delete a robot",
            description = "US03. Removes a robot from the fleet when eligible for deletion. Role: `SYSTEM_ADMIN` (own fleet).")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Robot deleted"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can delete robots", content = @Content),
            @ApiResponse(responseCode = "404", description = "Robot or fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "Robot cannot be deleted in its current state",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @DeleteMapping("/fleet/{fleetId}/{robotId}")
    public ResponseEntity<Void> deleteRobot(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Robot UUID") @PathVariable UUID robotId) {
        robotService.deleteRobot(robotId, fleetId);
        return ResponseEntity.noContent().build();
    }

    @Operation(
            summary = "Ingest robot telemetry update",
            description = "Updates live location, battery percentage, and compartment temperature (refrigerated robots). Triggers low-battery (`< 20%`, BR8) and temperature (`2.0–8.0 °C`, BR9) alerts. Role: `SYSTEM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Telemetry updated"),
            @ApiResponse(responseCode = "400", description = "Invalid telemetry payload",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can push telemetry", content = @Content),
            @ApiResponse(responseCode = "404", description = "Robot not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/{id}/telemetry")
    public ResponseEntity<RobotDto> updateTelemetry(
            @Parameter(description = "Robot UUID") @PathVariable UUID id,
            @RequestBody RobotTelemetryDto telemetry) {
        return ResponseEntity.ok(robotService.updateTelemetry(id, telemetry));
    }

    @Operation(
            summary = "Pause a robot",
            description = "US11. Operational control that pauses an active robot. Role: `SYSTEM_ADMIN` (own fleet; `PLATFORM_ADMIN` is read-only and receives `403`).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Robot paused"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can pause robots",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Robot or fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "Robot cannot be paused in its current state",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/fleet/{fleetId}/{robotId}/pause")
    public ResponseEntity<RobotDto> pauseRobot(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Robot UUID") @PathVariable UUID robotId,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkWriteAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(robotService.pauseRobot(robotId, fleetId));
    }

    @Operation(
            summary = "Resume a paused robot",
            description = "US11. Operational control that resumes a paused robot. Role: `SYSTEM_ADMIN` (own fleet).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Robot resumed"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can resume robots",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Robot or fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "Robot cannot be resumed in its current state",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/fleet/{fleetId}/{robotId}/resume")
    public ResponseEntity<RobotDto> resumeRobot(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Robot UUID") @PathVariable UUID robotId,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkWriteAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(robotService.resumeRobot(robotId, fleetId));
    }

    @Operation(
            summary = "Recall a robot to base",
            description = "US11 / BR12. Recalls a robot, requeueing `ASSIGNED` orders and marking `IN_TRANSIT` orders as `FAILED`. Role: `SYSTEM_ADMIN` (own fleet).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Robot recalled with affected order details"),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can recall robots",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Robot or fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "Robot cannot be recalled in its current state",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/fleet/{fleetId}/{robotId}/recall")
    public ResponseEntity<RobotRecallResponseDto> recallRobot(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Robot UUID") @PathVariable UUID robotId,
            @Valid @RequestBody RobotRecallRequestDto request,
            @Parameter(description = "Optional caller fleet UUID header for tenant guard checks") @RequestHeader(value = "X-Fleet-Id", required = false) UUID callerFleetId,
            @Parameter(description = "Optional caller role header (`SYSTEM_ADMIN`)") @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        tenantAccessGuard.checkWriteAccess(fleetId, callerFleetId, callerRole);
        return ResponseEntity.ok(dispatchService.recallRobotWithDetails(robotId, fleetId, request));
    }

    @Operation(
            summary = "Report a robot malfunction",
            description = "US10 / BR12. Marks the robot as malfunctioning, raises an alert, requeues `ASSIGNED` orders, and marks `IN_TRANSIT` orders as `FAILED`. Role: `SYSTEM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Malfunction recorded"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can report malfunctions", content = @Content),
            @ApiResponse(responseCode = "404", description = "Robot not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/{id}/malfunction")
    public ResponseEntity<RobotDto> reportMalfunction(
            @Parameter(description = "Robot UUID") @PathVariable UUID id,
            @RequestBody(required = false) RobotMalfunctionRequestDto request) {
        String reason = request != null ? request.getReason() : null;
        return ResponseEntity.ok(dispatchService.reportRobotMalfunction(id, reason));
    }
}
