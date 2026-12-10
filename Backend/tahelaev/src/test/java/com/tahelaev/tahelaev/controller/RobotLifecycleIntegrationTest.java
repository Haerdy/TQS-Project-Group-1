package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotLifecycleLogRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RobotLifecycleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FleetRepository fleetRepository;

    @Autowired
    private RobotRepository robotRepository;

    @Autowired
    private ParcelRepository parcelRepository;

    @Autowired
    private RobotLifecycleLogRepository robotLifecycleLogRepository;

    private Standard robot;
    private UUID fleetId;

    @BeforeEach
    void setUp() {
        Fleet fleet = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Alfa " + UUID.randomUUID())
                .build());
        fleetId = fleet.getId();

        robot = robotRepository.save(Standard.builder()
                .name("R-01")
                .lifecycle(RobotLifecycle.REGISTERED)
                .status(RobotStatus.OFFLINE)
                .maxSpeedKm(15.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(25.0)
                .fleet(fleet)
                .build());
    }

    @Test
    @Requirement("TG-11")
    void updateLifecycleTransitionsAndLogsUserAndTimestamp() throws Exception {
        mockMvc.perform(patch("/api/robots/fleet/{fleetId}/{robotId}/lifecycle", fleetId, robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycle\":\"ACTIVE\",\"changedBy\":\"admin@alfa.test\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycle").value("ACTIVE"))
                .andExpect(jsonPath("$.status").value("IDLE"));

        mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}/lifecycle/history", fleetId, robot.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].fromLifecycle").value("REGISTERED"))
                .andExpect(jsonPath("$[0].toLifecycle").value("ACTIVE"))
                .andExpect(jsonPath("$[0].changedBy").value("admin@alfa.test"))
                .andExpect(jsonPath("$[0].changedAt").value(notNullValue()));
    }

    @Test
    @Requirement("TG-11")
    void forbiddenLifecycleTransitionReturns409AndKeepsState() throws Exception {
        robot.setLifecycle(RobotLifecycle.RETIRED);
        robotRepository.save(robot);

        mockMvc.perform(patch("/api/robots/fleet/{fleetId}/{robotId}/lifecycle", fleetId, robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycle\":\"ACTIVE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Transition not allowed"));

        Standard persisted = (Standard) robotRepository.findById(robot.getId()).orElseThrow();
        assertEquals(RobotLifecycle.RETIRED, persisted.getLifecycle());
        assertEquals(0, robotLifecycleLogRepository.findByRobotIdOrderByChangedAtDesc(robot.getId()).size());
    }

    @Test
    @Requirement("TG-11")
    void activeDeliveryBlocksOutOfServiceTransition() throws Exception {
        Parcel activeOrder = parcelRepository.save(Parcel.builder()
                .trackingCode("O-100-" + UUID.randomUUID())
                .pickupCode("1234")
                .size(Size.S)
                .weight(1.5f)
                .deliveryAddress("Ward 3")
                .pickupAddress("Pharmacy")
                .status(ParcelStatus.IN_TRANSIT)
                .build());

        robot.setLifecycle(RobotLifecycle.ACTIVE);
        robot.setStatus(RobotStatus.EN_ROUTE);
        robot.setCurrentParcel(activeOrder);
        robotRepository.save(robot);

        mockMvc.perform(patch("/api/robots/fleet/{fleetId}/{robotId}/lifecycle", fleetId, robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycle\":\"OUT_OF_SERVICE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Robot has an active delivery"));
    }

    @Test
    @Requirement("TG-11")
    void getAllowedTransitionsReturnsOnlyValidNextStates() throws Exception {
        mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}/lifecycle/allowed-transitions", fleetId, robot.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", contains("ACTIVE", "RETIRED")));
    }

    @Test
    @Requirement("TG-11")
    void missingLifecycleReturns400ValidationError() throws Exception {
        mockMvc.perform(patch("/api/robots/fleet/{fleetId}/{robotId}/lifecycle", fleetId, robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Lifecycle state is required"));
    }

    @Test
    @Requirement("TG-11")
    void unknownRobotReturns404() throws Exception {
        mockMvc.perform(patch("/api/robots/fleet/{fleetId}/{robotId}/lifecycle", fleetId, UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycle\":\"ACTIVE\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Requirement("TG-11")
    void anotherHospitalsRobotIsNotVisibleInLifecycleEndpoints() throws Exception {
        UUID otherFleetId = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Bravo " + UUID.randomUUID())
                .build()).getId();

        mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}/lifecycle/history", otherFleetId, robot.getId()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}/lifecycle/allowed-transitions",
                        otherFleetId, robot.getId()))
                .andExpect(status().isNotFound());
    }
}
