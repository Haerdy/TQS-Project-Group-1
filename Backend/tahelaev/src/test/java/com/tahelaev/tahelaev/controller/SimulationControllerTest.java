package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.auth.AuthenticatedUser;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
                .build();

        when(simulationService.advanceTicks(5)).thenReturn(SimulationTickResultDto.builder()
                .tickNumber(5L)
                .robots(List.of(robot))
                .newMalfunctions(List.of())
                .build());

        mockMvc.perform(post("/api/simulation/tick").param("count", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tickNumber").value(5))
                .andExpect(jsonPath("$.robots[0].currentTempC").value(4.0));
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

    @Test
    void stop_returnsStoppedSimulationStatus() throws Exception {
        SimulationStatusDto stoppedStatus = SimulationStatusDto.builder()
                .running(false)
                .seed(42L)
                .currentTick(5L)
                .tickIntervalMs(2000L)
                .malfunctionProbabilityPerTick(0.01)
                .activeRoutes(0)
                .malfunctionEvents(List.of())
                .build();

        when(simulationService.stop()).thenReturn(stoppedStatus);

        mockMvc.perform(post("/api/simulation/stop"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running").value(false))
                .andExpect(jsonPath("$.currentTick").value(5));
    }

    @Test
    void assignRoute_returnsEnRouteRobot() throws Exception {
        UUID robotId = UUID.randomUUID();
        RobotDto robot = RobotDto.builder()
                .id(robotId)
                .name("R-01")
                .robotType("STANDARD")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .battery(80.0f)
                .build();

        when(simulationService.assignRoute(eq(robotId), any())).thenReturn(robot);

        mockMvc.perform(post("/api/simulation/robots/{robotId}/route", robotId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "origin": {"latitude": 40.6300, "longitude": -8.6500},
                                  "destination": {"latitude": 40.6480, "longitude": -8.6500},
                                  "totalDistanceKm": 2.0
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(robotId.toString()))
                .andExpect(jsonPath("$.name").value("R-01"))
                .andExpect(jsonPath("$.status").value("EN_ROUTE"));
    }

    @Test
    void reset_passesSeedAndMalfunctionProbability() throws Exception {
        SimulationStatusDto statusDto = SimulationStatusDto.builder()
                .running(false).seed(7L).currentTick(0L).malfunctionProbabilityPerTick(0.2).build();
        when(simulationService.reset(7L, 0.2)).thenReturn(statusDto);

        mockMvc.perform(post("/api/simulation/reset").param("seed", "7").param("malfunctionProbability", "0.2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seed").value(7))
                .andExpect(jsonPath("$.running").value(false));
    }

    @Test
    void advanceTicks_outOfRangeCountIsBadRequest() throws Exception {
        mockMvc.perform(post("/api/simulation/tick").param("count", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        mockMvc.perform(post("/api/simulation/tick").param("count", "1001"))
                .andExpect(status().isBadRequest());
        verify(simulationService, never()).advanceTicks(org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void malfunction_onAnotherHospitalsRobotIsNotFoundForSystemAdmin() throws Exception {
        UUID robotId = UUID.randomUUID();
        UUID robotFleet = UUID.randomUUID();
        AuthenticatedUser otherHospitalAdmin = new AuthenticatedUser(
                UUID.randomUUID(), "Admin", "admin@other.pt", "SYSTEM_ADMIN", UUID.randomUUID(), null);
        when(simulationService.getRobotFleetId(robotId)).thenReturn(robotFleet);

        mockMvc.perform(post("/api/simulation/robots/{robotId}/malfunction", robotId)
                        .requestAttr(AuthenticatedUser.SESSION_ATTRIBUTE, otherHospitalAdmin))
                .andExpect(status().isNotFound());
        verify(simulationService, never()).injectMalfunction(any(), any());
    }

    @Test
    void malfunction_isAllowedForOwnHospitalAdminAndPlatformAdmin() throws Exception {
        UUID robotId = UUID.randomUUID();
        UUID robotFleet = UUID.randomUUID();
        when(simulationService.getRobotFleetId(robotId)).thenReturn(robotFleet);
        when(simulationService.injectMalfunction(eq(robotId), any())).thenReturn(MalfunctionEventDto.builder().build());
        AuthenticatedUser ownAdmin = new AuthenticatedUser(
                UUID.randomUUID(), "Admin", "admin@own.pt", "SYSTEM_ADMIN", robotFleet, null);
        AuthenticatedUser platformAdmin = new AuthenticatedUser(
                UUID.randomUUID(), "Platform", "platform@tahelaev.pt", "PLATFORM_ADMIN", null, null);

        mockMvc.perform(post("/api/simulation/robots/{robotId}/malfunction", robotId)
                        .requestAttr(AuthenticatedUser.SESSION_ATTRIBUTE, ownAdmin))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/simulation/robots/{robotId}/malfunction", robotId)
                        .requestAttr(AuthenticatedUser.SESSION_ATTRIBUTE, platformAdmin))
                .andExpect(status().isOk());
    }
}
