package com.tahelaev.tahelaev.controller;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.DispatchOverrideLog;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.DispatchOverrideLogRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DispatchIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FleetRepository fleetRepository;

    @Autowired
    private SystemAdminRepository systemAdminRepository;

    @Autowired
    private RobotRepository robotRepository;

    @Autowired
    private ParcelRepository parcelRepository;

    @Autowired
    private AlertRepository alertRepository;

    @Autowired
    private DispatchOverrideLogRepository dispatchOverrideLogRepository;

    private Fleet fleetAlfa;
    private Fleet fleetBeta;
    private SystemAdmin adminAlfa;
    private Standard robot1;
    private Standard robot2;
    private Standard robot4LowBattery;
    private Standard robotBeta;
    private Location pickup;

    @BeforeEach
    void setUp() {
        adminAlfa = systemAdminRepository.save(SystemAdmin.builder()
                .name("Admin Alfa")
                .email("admin-it@alfa.test")
                .password("password")
                .build());
        fleetAlfa = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Alfa IT")
                .systemAdmin(adminAlfa)
                .build());
        adminAlfa.setFleet(fleetAlfa);
        pickup = new Location(40.6405, -8.6538);

        SystemAdmin adminBeta = systemAdminRepository.save(SystemAdmin.builder()
                .name("Admin Beta")
                .email("admin-it@beta.test")
                .password("password")
                .build());
        fleetBeta = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Beta IT")
                .systemAdmin(adminBeta)
                .build());
        adminBeta.setFleet(fleetBeta);

        robot1 = robotRepository.save(Standard.builder()
                .name("R-01")
                .status(RobotStatus.EN_ROUTE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(80.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .curWeight(2.0f)
                .cargoSpaceLiters(40.0)
                .fleet(fleetAlfa)
                .build());

        robot2 = robotRepository.save(Standard.builder()
                .name("R-02")
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(90.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(40.0)
                .location(new Location(41.0, -8.6538))
                .fleet(fleetAlfa)
                .build());

        robot4LowBattery = robotRepository.save(Standard.builder()
                .name("R-04")
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(15.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(40.0)
                .fleet(fleetAlfa)
                .build());

        robotBeta = robotRepository.save(Standard.builder()
                .name("B-01")
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(95.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(40.0)
                .fleet(fleetBeta)
                .build());
    }

    @Test
    @Requirement("TG-17")
    void robotMalfunctionBeforePickup_requeuesAndReassignsToNextEligibleRobot() throws Exception {
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 1, 10, 0);
        Parcel parcel = createParcel("O-100", ParcelStatus.ASSIGNED, true, createdAt, fleetAlfa, robot1);
        robot1.setCurrentParcel(parcel);
        robotRepository.save(robot1);

        mockMvc.perform(post("/api/robots/{id}/malfunction", robot1.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("OFFLINE")));

        Parcel updatedParcel = parcelRepository.findById(parcel.getId()).orElseThrow();
        assertEquals(ParcelStatus.ASSIGNED, updatedParcel.getStatus());
        assertEquals(robot2.getId(), updatedParcel.getRobot().getId());
        assertTrue(updatedParcel.isUrgent());
        assertEquals(createdAt, updatedParcel.getCreatedAt());

        List<Alert> alerts = alertRepository.findByRobotId(robot1.getId());
        assertEquals(1, alerts.size());
        assertEquals(AlertType.ROBOT_FAILURE, alerts.get(0).getType());
    }

    @Test
    @Requirement("TG-17")
    void robotMalfunctionAfterPickup_marksParcelFailedWithReasonAndCreatesAlert() throws Exception {
        Parcel parcel = createParcel("O-100", ParcelStatus.IN_TRANSIT, false, LocalDateTime.now(), fleetAlfa, robot1);
        robot1.setCurrentParcel(parcel);
        robotRepository.save(robot1);

        mockMvc.perform(post("/api/robots/{id}/malfunction", robot1.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("OFFLINE")));

        Parcel updatedParcel = parcelRepository.findById(parcel.getId()).orElseThrow();
        assertEquals(ParcelStatus.FAILED, updatedParcel.getStatus());
        assertEquals("Robot malfunction during delivery", updatedParcel.getFailureReason());

        List<Alert> alerts = alertRepository.findByRobotId(robot1.getId());
        assertEquals(1, alerts.size());
        assertEquals(AlertType.ROBOT_FAILURE, alerts.get(0).getType());
    }

    @Test
    @Requirement("TG-17")
    void manualReassign_whenValid_reassignsReleasesOldRobotAndExposesAuditLog() throws Exception {
        Parcel parcel = createParcel("O-100", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), fleetAlfa, robot1);
        robot1.setCurrentParcel(parcel);
        robotRepository.save(robot1);

        String body = """
                {
                  "newRobotId": "%s",
                  "note": "R-01 blocked in corridor",
                  "systemAdminId": "%s"
                }
                """.formatted(robot2.getId(), adminAlfa.getId());

        mockMvc.perform(post("/api/parcels/{id}/reassign", parcel.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("ASSIGNED")))
                .andExpect(jsonPath("$.robotId", is(robot2.getId().toString())));

        assertEquals(RobotStatus.IDLE, robotRepository.findById(robot1.getId()).orElseThrow().getStatus());
        assertEquals(RobotStatus.EN_ROUTE, robotRepository.findById(robot2.getId()).orElseThrow().getStatus());

        List<DispatchOverrideLog> logs = dispatchOverrideLogRepository.findByParcelIdOrderByCreatedAtDesc(parcel.getId());
        assertEquals(1, logs.size());
        assertEquals("R-01 blocked in corridor", logs.get(0).getNote());
        assertEquals(adminAlfa.getId(), logs.get(0).getPerformedBy().getId());

        mockMvc.perform(get("/api/parcels/{id}/reassignments", parcel.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].note", is("R-01 blocked in corridor")));
    }

    @Test
    @Requirement("TG-17")
    void manualReassign_whenRobotBelowMinimumBattery_returns400WithExpectedMessage() throws Exception {
        Parcel parcel = createParcel("O-100", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), fleetAlfa, robot1);
        robot1.setCurrentParcel(parcel);
        robotRepository.save(robot1);

        String body = """
                {
                  "newRobotId": "%s",
                  "note": "Try low battery robot",
                  "systemAdminId": "%s"
                }
                """.formatted(robot4LowBattery.getId(), adminAlfa.getId());

        mockMvc.perform(post("/api/parcels/{id}/reassign", parcel.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", is("R-04 is below the minimum battery level")));
    }

    @Test
    @Requirement("TG-17")
    void manualReassign_whenParcelInTransit_returns400WithExpectedMessage() throws Exception {
        Parcel parcel = createParcel("O-100", ParcelStatus.IN_TRANSIT, false, LocalDateTime.now(), fleetAlfa, robot1);
        robot1.setCurrentParcel(parcel);
        robotRepository.save(robot1);

        String body = """
                {
                  "newRobotId": "%s",
                  "note": "Try reassign in transit",
                  "systemAdminId": "%s"
                }
                """.formatted(robot2.getId(), adminAlfa.getId());

        mockMvc.perform(post("/api/parcels/{id}/reassign", parcel.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", is("The medicines are already on board")));
    }

    @Test
    @Requirement("TG-17")
    void manualReassign_whenTargetRobotBelongsToAnotherHospital_returns404() throws Exception {
        Parcel parcel = createParcel("O-100", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), fleetAlfa, robot1);
        robot1.setCurrentParcel(parcel);
        robotRepository.save(robot1);

        String body = """
                {
                  "newRobotId": "%s",
                  "note": "Cross-hospital attempt",
                  "systemAdminId": "%s"
                }
                """.formatted(robotBeta.getId(), adminAlfa.getId());

        mockMvc.perform(post("/api/parcels/{id}/reassign", parcel.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    @Requirement("TG-17")
    void manualReassign_whenNoteIsBlank_returns400ValidationError() throws Exception {
        Parcel parcel = createParcel("O-100", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), fleetAlfa, robot1);
        robot1.setCurrentParcel(parcel);
        robotRepository.save(robot1);

        String body = """
                {
                  "newRobotId": "%s",
                  "note": "   ",
                  "systemAdminId": "%s"
                }
                """.formatted(robot2.getId(), adminAlfa.getId());

        mockMvc.perform(post("/api/parcels/{id}/reassign", parcel.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", is("Reassignment note is required")));
    }

    @Test
    @Requirement("TG-17")
    void reprioritizeWaitingOrder_whenSetToUrgent_isDispatchedBeforeOlderNormalOrder() throws Exception {
        // Make robot2 temporarily OFFLINE so both orders wait, then bring robot2 IDLE before reprioritizing
        robot2.setStatus(RobotStatus.OFFLINE);
        robot4LowBattery.setStatus(RobotStatus.OFFLINE);
        robotRepository.saveAll(List.of(robot2, robot4LowBattery));

        Parcel o1 = createParcel("O-1", ParcelStatus.CREATED, false, LocalDateTime.of(2026, 12, 1, 10, 0), fleetAlfa, null);
        Parcel o3 = createParcel("O-3", ParcelStatus.CREATED, false, LocalDateTime.of(2026, 12, 1, 10, 2), fleetAlfa, null);

        robot2.setStatus(RobotStatus.IDLE);
        robotRepository.save(robot2);

        mockMvc.perform(patch("/api/parcels/{id}/priority", o3.getId())
                        .param("systemAdminId", adminAlfa.getId().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"urgent\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.urgent", is(true)))
                .andExpect(jsonPath("$.status", is("ASSIGNED")))
                .andExpect(jsonPath("$.robotId", is(robot2.getId().toString())));

        assertEquals(ParcelStatus.CREATED, parcelRepository.findById(o1.getId()).orElseThrow().getStatus());
    }

    @Test
    @Requirement("TG-16")
    void dispatchParcel_assignsClosestEligibleRobot() throws Exception {
        Standard closeRobot = robotRepository.save(Standard.builder()
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .battery(80f)
                .maxSpeedKm(15f)
                .maxWeight(10f)
                .cargoSpaceLiters(20.0)
                .location(new Location(40.6495, -8.6538))
                .fleet(fleetAlfa)
                .build());

        robotRepository.save(Standard.builder()
                .name("R-02")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .battery(90f)
                .maxSpeedKm(15f)
                .maxWeight(10f)
                .cargoSpaceLiters(20.0)
                .location(new Location(40.6675, -8.6538))
                .fleet(fleetAlfa)
                .build());

        Parcel parcel = parcelRepository.save(Parcel.builder()
                .trackingCode("TL-" + UUID.randomUUID().toString().substring(0, 8))
                .pickupCode("123456")
                .size(Size.M)
                .weight(2.0f)
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Ward 3")
                .pickupLocation(pickup)
                .status(ParcelStatus.CREATED)
                .fleet(fleetAlfa)
                .deliveryCost(DeliveryCost.builder().distanceKm(1.0f).build())
                .build());

        mockMvc.perform(post("/api/parcels/{id}/dispatch", parcel.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.robotId").value(closeRobot.getId().toString()));

        Standard updatedRobot = (Standard) robotRepository.findById(closeRobot.getId()).orElseThrow();
        assertThat(updatedRobot.getStatus()).isEqualTo(RobotStatus.EN_ROUTE);
    }

    @Test
    @Requirement("TG-16")
    void dispatchParcel_noEligibleRobotKeepsCreatedAndRaisesAlert() throws Exception {
        robot2.setStatus(RobotStatus.OFFLINE);
        robotRepository.save(robot2);

        robotRepository.save(Standard.builder()
                .name("R-05")
                .lifecycle(RobotLifecycle.OUT_OF_SERVICE)
                .status(RobotStatus.OFFLINE)
                .battery(90f)
                .maxSpeedKm(15f)
                .maxWeight(10f)
                .cargoSpaceLiters(20.0)
                .location(pickup)
                .fleet(fleetAlfa)
                .build());

        Parcel parcel = parcelRepository.save(Parcel.builder()
                .trackingCode("TL-" + UUID.randomUUID().toString().substring(0, 8))
                .pickupCode("654321")
                .size(Size.M)
                .weight(2.0f)
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Ward 3")
                .pickupLocation(pickup)
                .status(ParcelStatus.CREATED)
                .fleet(fleetAlfa)
                .deliveryCost(DeliveryCost.builder().distanceKm(1.0f).build())
                .build());

        mockMvc.perform(post("/api/parcels/{id}/dispatch", parcel.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.statusMessage").value("Waiting for a robot"));

        List<Alert> alerts = alertRepository.findByFleetId(fleetAlfa.getId());
        assertThat(alerts).hasSize(1);
        assertThat(alerts.get(0).getType()).isEqualTo(AlertType.NO_ROBOTS_AVAILABLE);
        assertThat(alerts.get(0).getMessage()).isEqualTo("No robots available");
    }

    @Test
    @Requirement("TG-16")
    void dispatchWaitingOrders_servesUrgentBeforeOlderNormal() throws Exception {
        robot2.setStatus(RobotStatus.OFFLINE);
        robotRepository.save(robot2);

        Parcel normalOld = parcelRepository.save(Parcel.builder()
                .trackingCode("TL-N1-" + UUID.randomUUID().toString().substring(0, 6))
                .pickupCode("111111")
                .size(Size.M)
                .weight(1.0f)
                .isUrgent(false)
                .createdAt(LocalDateTime.of(2026, 12, 8, 10, 0))
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Ward 1")
                .pickupLocation(pickup)
                .status(ParcelStatus.CREATED)
                .fleet(fleetAlfa)
                .deliveryCost(DeliveryCost.builder().distanceKm(0.5f).build())
                .build());

        Parcel urgentNewer = parcelRepository.save(Parcel.builder()
                .trackingCode("TL-U1-" + UUID.randomUUID().toString().substring(0, 6))
                .pickupCode("222222")
                .size(Size.M)
                .weight(1.0f)
                .isUrgent(true)
                .createdAt(LocalDateTime.of(2026, 12, 8, 10, 5))
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Ward 2")
                .pickupLocation(pickup)
                .status(ParcelStatus.CREATED)
                .fleet(fleetAlfa)
                .deliveryCost(DeliveryCost.builder().distanceKm(0.5f).build())
                .build());

        robotRepository.save(Standard.builder()
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .battery(90f)
                .maxSpeedKm(15f)
                .maxWeight(10f)
                .cargoSpaceLiters(20.0)
                .location(pickup)
                .fleet(fleetAlfa)
                .build());

        mockMvc.perform(post("/api/parcels/fleet/{fleetId}/dispatch-waiting", fleetAlfa.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(urgentNewer.getId()))
                .andExpect(jsonPath("$[0].status").value("ASSIGNED"))
                .andExpect(jsonPath("$[1].id").value(normalOld.getId()))
                .andExpect(jsonPath("$[1].status").value("CREATED"));
    }

    @Test
    @Requirement("TG-16")
    void dispatchParcel_unknownIdReturns404() throws Exception {
        mockMvc.perform(post("/api/parcels/{id}/dispatch", 999999L))
                .andExpect(status().isNotFound());
    }

    private Parcel createParcel(
            String trackingCode,
            ParcelStatus status,
            boolean urgent,
            LocalDateTime createdAt,
            Fleet fleet,
            Standard robot) {
        return parcelRepository.save(Parcel.builder()
                .trackingCode(trackingCode)
                .pickupCode("4120")
                .size(Size.M)
                .weight(2.0f)
                .needsRefrigeration(false)
                .deliveryAddress("Ward 3")
                .pickupAddress("Main Pharmacy")
                .status(status)
                .isUrgent(urgent)
                .createdAt(createdAt)
                .fleet(fleet)
                .robot(robot)
                .deliveryCost(DeliveryCost.builder().distanceKm(1.0f).build())
                .build());
    }
}
