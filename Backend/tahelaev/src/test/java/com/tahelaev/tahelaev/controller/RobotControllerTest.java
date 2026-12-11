package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.BadRequestException;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.exception.ConflictException;
import com.tahelaev.tahelaev.exception.ForbiddenOperationException;
import com.tahelaev.tahelaev.exception.GlobalExceptionHandler;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.service.DispatchService;
import com.tahelaev.tahelaev.service.RobotService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RobotController.class)
@Import(GlobalExceptionHandler.class)
class RobotControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RobotService robotService;

    @MockitoBean
    private DispatchService dispatchService;

    @Test
    void registerRobot_invalidPayloadCapacity_returns400WithExactMessage() throws Exception {
        UUID fleetId = UUID.randomUUID();
        String body = """
                {
                  "name": "R-01",
                  "model": "MedBot M2",
                  "fleetId": "%s",
                  "robotType": "Refrigerated",
                  "maxWeight": 0
                }
                """.formatted(fleetId);

        mockMvc.perform(post("/api/robots")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Payload capacity must be greater than 0"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void updateRobot_manualOperationalStatusChange_returns400() throws Exception {
        UUID fleetId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();

        when(robotService.updateRobot(eq(robotId), eq(fleetId), any()))
                .thenThrow(new BusinessRuleViolationException("Operational status cannot be edited manually"));

        mockMvc.perform(put("/api/robots/fleet/{fleetId}/{robotId}", fleetId, robotId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CHARGING\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Operational status cannot be edited manually"));
    }

    @Test
    void getRobotById_otherHospitalRobot_returns404() throws Exception {
        UUID fleetId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();

        when(robotService.getRobotById(robotId, fleetId))
                .thenThrow(new ResourceNotFoundException("Robot not found"));

        mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}", fleetId, robotId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Robot not found"));
    }

    @Test
    void getFleetRobots_passesFilterAndSearchParams() throws Exception {
        UUID fleetId = UUID.randomUUID();
        RobotDto dto = RobotDto.builder()
                .id(UUID.randomUUID())
                .name("R-03")
                .model("MedBot S2")
                .robotType("STANDARD")
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .build();

        when(robotService.getFleetRobots(fleetId, "Base", RobotStatus.IDLE, null, "R-03"))
                .thenReturn(List.of(dto));

        mockMvc.perform(get("/api/robots/fleet/{fleetId}", fleetId)
                        .param("type", "Base")
                        .param("status", "IDLE")
                        .param("search", "R-03"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("R-03"))
                .andExpect(jsonPath("$[0].model").value("MedBot S2"));
    }

    @Test
    void deleteRobot_activeRobot_returns409WithMessage() throws Exception {
        UUID fleetId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();

        doThrow(new ConflictException("Retire this robot instead"))
                .when(robotService).deleteRobot(robotId, fleetId);

        mockMvc.perform(delete("/api/robots/fleet/{fleetId}/{robotId}", fleetId, robotId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Retire this robot instead"));
    }

    @Test
    void updateLifecycle_otherHospitalRobot_returns404() throws Exception {
        UUID fleetId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();

        when(robotService.updateLifecycle(eq(robotId), eq(fleetId), any()))
                .thenThrow(new ResourceNotFoundException("Robot not found"));

        mockMvc.perform(patch("/api/robots/fleet/{fleetId}/{robotId}/lifecycle", fleetId, robotId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycle\": \"ACTIVE\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Robot not found"));
    }

    @Test
    void pauseAndResumeRobot_otherHospitalRobot_returns404() throws Exception {
        UUID fleetId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();

        when(robotService.pauseRobot(robotId, fleetId))
                .thenThrow(new ResourceNotFoundException("Robot not found"));
        when(robotService.resumeRobot(robotId, fleetId))
                .thenThrow(new ResourceNotFoundException("Robot not found"));

        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/pause", fleetId, robotId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Robot not found"));

        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/resume", fleetId, robotId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Robot not found"));
    }

    @Test
    void registerRobot_validRequest_returns201() throws Exception {
        UUID fleetId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();
        RobotDto created = RobotDto.builder()
                .id(robotId).name("R-01").model("MedBot M2").robotType("REFRIGERATED")
                .lifecycle(RobotLifecycle.REGISTERED).status(RobotStatus.OFFLINE).battery(100.0f)
                .build();

        when(robotService.registerRobot(any())).thenReturn(created);

        mockMvc.perform(post("/api/robots")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "R-01",
                                  "model": "MedBot M2",
                                  "fleetId": "%s",
                                  "robotType": "REFRIGERATED",
                                  "maxWeight": 10.0
                                }
                                """.formatted(fleetId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(robotId.toString()))
                .andExpect(jsonPath("$.name").value("R-01"));
    }

    @Test
    void robotCrudLifecycleTelemetryPauseResume_happyPaths_returnExpectedStatuses() throws Exception {
        UUID fleetId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();
        RobotDto dto = RobotDto.builder()
                .id(robotId).name("R-01").status(RobotStatus.IDLE).lifecycle(RobotLifecycle.ACTIVE).build();

        when(robotService.getRobotById(robotId, fleetId)).thenReturn(dto);
        when(robotService.updateRobot(eq(robotId), eq(fleetId), any())).thenReturn(dto);
        when(robotService.updateLifecycle(eq(robotId), eq(fleetId), any())).thenReturn(dto);
        doNothing().when(robotService).deleteRobot(robotId, fleetId);
        when(robotService.updateTelemetry(eq(robotId), any())).thenReturn(dto);
        when(robotService.pauseRobot(robotId, fleetId)).thenReturn(dto);
        when(robotService.resumeRobot(robotId, fleetId)).thenReturn(dto);

        mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}", fleetId, robotId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("R-01"));

        mockMvc.perform(put("/api/robots/fleet/{fleetId}/{robotId}", fleetId, robotId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"R-01\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/robots/fleet/{fleetId}/{robotId}/lifecycle", fleetId, robotId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycle\": \"ACTIVE\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/robots/fleet/{fleetId}/{robotId}", fleetId, robotId))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/robots/{id}/telemetry", robotId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"battery\": 85.0}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/pause", fleetId, robotId))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/resume", fleetId, robotId))
                .andExpect(status().isOk());
    }

    @Test
    void globalExceptionHandler_handlesBadRequestForbiddenAndIllegalState() throws Exception {
        UUID fleetId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();

        when(robotService.getRobotById(robotId, fleetId))
                .thenThrow(new BadRequestException("Invalid input"))
                .thenThrow(new ForbiddenOperationException("Forbidden action"))
                .thenThrow(new IllegalStateException("Invalid state"));

        mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}", fleetId, robotId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid input"));

        mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}", fleetId, robotId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Forbidden action"));

        mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}", fleetId, robotId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Invalid state"));
    }
}
