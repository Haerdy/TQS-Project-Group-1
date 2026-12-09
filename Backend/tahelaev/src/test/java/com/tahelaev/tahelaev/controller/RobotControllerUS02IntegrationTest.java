package com.tahelaev.tahelaev.controller;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import com.tahelaev.tahelaev.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RobotControllerUS02IntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private SystemAdminRepository systemAdminRepository;
    @Autowired
    private RobotRepository robotRepository;

    private Fleet alfa;
    private Fleet beta;
    private Robot alfaRobot;
    private Robot betaRobot;
    private SystemAdmin alfaAdmin;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString();
        alfaAdmin = systemAdminRepository.save(SystemAdmin.builder()
                .name("Alfa Admin")
                .email("admin-alfa-" + suffix + "@test")
                .password("password")
                .build());
        SystemAdmin betaAdmin = systemAdminRepository.save(SystemAdmin.builder()
                .name("Beta Admin")
                .email("admin-beta-" + suffix + "@test")
                .password("password")
                .build());

        alfa = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Alfa " + suffix)
                .systemAdmin(alfaAdmin)
                .build());
        beta = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Beta " + suffix)
                .systemAdmin(betaAdmin)
                .build());

        alfaRobot = robotRepository.save(robot("ALFA-R-01", alfa));
        robotRepository.save(robot("ALFA-R-02", alfa));
        robotRepository.save(robot("ALFA-R-03", alfa));
        betaRobot = robotRepository.save(robot("BETA-R-07", beta));
    }

    @Test
    @Requirement("TG-9")
    void systemAdminSeesExactlyOwnFleetRobots() throws Exception {
        mockMvc.perform(get("/api/robots/fleet/{fleetId}", alfa.getId())
                        .session(systemAdminSession(alfaAdmin, alfa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[*].name").value(org.hamcrest.Matchers.containsInAnyOrder(
                        "ALFA-R-01", "ALFA-R-02", "ALFA-R-03")));
    }

    @Test
    @Requirement("TG-9")
    void systemAdminCannotReadAnotherHospitalRobotById() throws Exception {
        mockMvc.perform(get("/api/robots/{robotId}", betaRobot.getId())
                        .session(systemAdminSession(alfaAdmin, alfa)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Robot not found"));
    }

    @Test
    @Requirement("TG-9")
    void systemAdminCannotMutateAnotherHospitalRobot() throws Exception {
        mockMvc.perform(patch("/api/robots/{robotId}/lifecycle", betaRobot.getId())
                        .session(systemAdminSession(alfaAdmin, alfa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycle\":\"ACTIVE\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Hospital not found"));
    }

    private static Robot robot(String name, Fleet fleet) {
        return Standard.builder()
                .name(name)
                .maxWeight(10f)
                .maxSpeedKm(20f)
                .cargoSpaceLiters(40d)
                .lifecycle(RobotLifecycle.ACTIVE)
                .fleet(fleet)
                .build();
    }

    private static MockHttpSession systemAdminSession(SystemAdmin admin, Fleet fleet) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(AuthService.USER_ID, admin.getId());
        session.setAttribute(AuthService.ROLE, "SYSTEM_ADMIN");
        session.setAttribute(AuthService.FLEET_ID, fleet.getId());
        return session;
    }
}
