package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.MalfunctionEventDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.SimulationRouteRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStartRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStatusDto;
import com.tahelaev.tahelaev.dto.SimulationTickResultDto;
import com.tahelaev.tahelaev.service.SimulationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/simulation")
@RequiredArgsConstructor
public class SimulationController {

    private final SimulationService simulationService;

    @PostMapping("/start")
    public ResponseEntity<SimulationStatusDto> start(
            @RequestBody(required = false) SimulationStartRequestDto request) {
        return ResponseEntity.ok(simulationService.start(request));
    }

    @PostMapping("/stop")
    public ResponseEntity<SimulationStatusDto> stop() {
        return ResponseEntity.ok(simulationService.stop());
    }

    @GetMapping("/status")
    public ResponseEntity<SimulationStatusDto> getStatus() {
        return ResponseEntity.ok(simulationService.getStatus());
    }

    @PostMapping("/tick")
    public ResponseEntity<SimulationTickResultDto> advanceTicks(
            @RequestParam(defaultValue = "1") int count) {
        return ResponseEntity.ok(simulationService.advanceTicks(count));
    }

    @PostMapping("/robots/{robotId}/route")
    public ResponseEntity<RobotDto> assignRoute(
            @PathVariable UUID robotId,
            @Valid @RequestBody SimulationRouteRequestDto request) {
        return ResponseEntity.ok(simulationService.assignRoute(robotId, request));
    }

    @PostMapping("/robots/{robotId}/malfunction")
    public ResponseEntity<MalfunctionEventDto> injectMalfunction(
            @PathVariable UUID robotId,
            @RequestParam(required = false) String reason) {
        return ResponseEntity.ok(simulationService.injectMalfunction(robotId, reason));
    }
}
