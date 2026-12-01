package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.RobotCreateRequestDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleUpdateDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.service.DispatchService;
import com.tahelaev.tahelaev.service.RobotService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RobotController.class)
class RobotControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RobotService robotService;

    @MockitoBean
    private DispatchService dispatchService;

    @Test
    void registerRobot_returnsCreatedRobot() throws Exception {
        UUID robotId = UUID.randomUUID();
        UUID fleetId = UUID.randomUUID();
        RobotDto dto = RobotDto.builder()
                .id(robotId)
                .name("R-01")
                .robotType("STANDARD")
                .status(RobotStatus.OFFLINE)
                .lifecycle(RobotLifecycle.REGISTERED)
                .battery(100.0f)
                .maxWeight(10.0f)
                .fleetId(fleetId)
                .build();

        when(robotService.registerRobot(any(RobotCreateRequestDto.class))).thenReturn(dto);

        String body = """
                {
                  "name": "R-01",
                  "fleetId": "%s",
                  "robotType": "STANDARD",
                  "maxWeight": 10.0
                }
                """.formatted(fleetId);

        mockMvc.perform(post("/api/robots")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", is(robotId.toString())))
                .andExpect(jsonPath("$.name", is("R-01")));
    }

    @Test
    void getFleetRobots_andGetRobotById_returnRobots() throws Exception {
        UUID fleetId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();
        RobotDto dto = RobotDto.builder()
                .id(robotId)
                .name("R-01")
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .fleetId(fleetId)
                .build();

        when(robotService.getFleetRobots(fleetId, "STANDARD", RobotStatus.IDLE, RobotLifecycle.ACTIVE))
                .thenReturn(List.of(dto));
        when(robotService.getRobotById(robotId, fleetId)).thenReturn(dto);

        mockMvc.perform(get("/api/robots/fleet/{fleetId}", fleetId)
                        .param("type", "STANDARD")
                        .param("status", "IDLE")
                        .param("lifecycle", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name", is("R-01")));

        mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}", fleetId, robotId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(robotId.toString())));
    }

    @Test
    void lifecycleDeleteTelemetryPauseAndResume_invokeRobotService() throws Exception {
        UUID robotId = UUID.randomUUID();
        RobotDto active = RobotDto.builder().id(robotId).lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE).build();
        RobotDto paused = RobotDto.builder().id(robotId).lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.PAUSED).build();
        RobotDto resumed = RobotDto.builder().id(robotId).lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE).build();

        when(robotService.updateLifecycle(eq(robotId), any(RobotLifecycleUpdateDto.class))).thenReturn(active);
        when(robotService.updateTelemetry(eq(robotId), any(RobotTelemetryDto.class))).thenReturn(active);
        when(robotService.pauseRobot(robotId)).thenReturn(paused);
        when(robotService.resumeRobot(robotId)).thenReturn(resumed);

        mockMvc.perform(patch("/api/robots/{id}/lifecycle", robotId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycle\": \"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycle", is("ACTIVE")));

        mockMvc.perform(post("/api/robots/{id}/telemetry", robotId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"battery\": 85.0, \"status\": \"IDLE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("IDLE")));

        mockMvc.perform(post("/api/robots/{id}/pause", robotId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("PAUSED")));

        mockMvc.perform(post("/api/robots/{id}/resume", robotId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("EN_ROUTE")));

        mockMvc.perform(delete("/api/robots/{id}", robotId))
                .andExpect(status().isNoContent());

        verify(robotService).deleteRobot(robotId);
    }
}
