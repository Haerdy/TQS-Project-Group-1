package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.MalfunctionEventDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.SimulationStatusDto;
import com.tahelaev.tahelaev.dto.SimulationTickResultDto;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.GlobalExceptionHandler;
import com.tahelaev.tahelaev.service.SimulationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SimulationController.class)
@Import(GlobalExceptionHandler.class)
class SimulationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SimulationService simulationService;

    @Test
    void startAndStatus_returnsSeedAndRunningFlag() throws Exception {
        SimulationStatusDto statusDto = SimulationStatusDto.builder()
                .running(true)
                .seed(42L)
                .currentTick(0L)
                .tickIntervalMs(2000L)
                .malfunctionProbabilityPerTick(0.01)
                .activeRoutes(0)
                .malfunctionEvents(List.of())
                .build();

        when(simulationService.start(any())).thenReturn(statusDto);
        when(simulationService.getStatus()).thenReturn(statusDto);

        mockMvc.perform(post("/api/simulation/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seed\": 42}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running").value(true))
                .andExpect(jsonPath("$.seed").value(42))
                .andExpect(jsonPath("$.tickIntervalMs").value(2000));

        mockMvc.perform(get("/api/simulation/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seed").value(42));
    }

    @Test
    void advanceTicks_returnsUpdatedTickAndRobots() throws Exception {
        RobotDto robot = RobotDto.builder()
                .id(UUID.randomUUID())
                .name("R-01")
                .robotType("REFRIGERATED")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .battery(75.0f)
                .currentTempC(4.0f)
                .temperatureOutOfRange(false)
                .temperatureState("in range")
                .build();

        when(simulationService.advanceTicks(5)).thenReturn(SimulationTickResultDto.builder()
                .tickNumber(5L)
                .robots(List.of(robot))
                .newMalfunctions(List.of())
                .build());

        mockMvc.perform(post("/api/simulation/tick").param("count", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tickNumber").value(5))
                .andExpect(jsonPath("$.robots[0].temperatureState").value("in range"));
    }

    @Test
    void injectMalfunction_returnsTimestampedEvent() throws Exception {
        UUID robotId = UUID.randomUUID();
        MalfunctionEventDto event = MalfunctionEventDto.builder()
                .robotId(robotId)
                .robotName("R-02")
                .reason("Sensor fault")
                .tickNumber(3L)
                .timestamp(LocalDateTime.now())
                .build();

        when(simulationService.injectMalfunction(eq(robotId), eq("Sensor fault"))).thenReturn(event);

        mockMvc.perform(post("/api/simulation/robots/{robotId}/malfunction", robotId)
                        .param("reason", "Sensor fault"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.robotName").value("R-02"))
                .andExpect(jsonPath("$.reason").value("Sensor fault"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }
}
