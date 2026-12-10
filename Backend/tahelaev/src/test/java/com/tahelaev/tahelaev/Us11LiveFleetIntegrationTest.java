package com.tahelaev.tahelaev;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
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
import com.tahelaev.tahelaev.repository.RobotLifecycleLogRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class Us11LiveFleetIntegrationTest {

    static class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone;

        MutableClock(Instant initial, ZoneId zone) {
            this.instant = initial;
            this.zone = zone;
        }

        void setInstant(Instant newInstant) {
            this.instant = newInstant;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    @TestConfiguration
    static class TestClockConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2026-11-15T10:20:00Z"), ZoneId.of("UTC"));
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MutableClock testClock;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private SystemAdminRepository systemAdminRepository;
    @Autowired
    private RobotRepository robotRepository;
    @Autowired
    private RobotLifecycleLogRepository robotLifecycleLogRepository;
    @Autowired
    private DispatchOverrideLogRepository dispatchOverrideLogRepository;
    @Autowired
    private ParcelRepository parcelRepository;
    @Autowired
    private AlertRepository alertRepository;

    private Fleet fleetAlfa;
    private Fleet fleetBeta;
    private SystemAdmin adminAlfa;
    private Robot r01EnRoute;
    private Robot r02EnRoute;
    private Refrigerated r03Refrig;
    private Robot r04Charging;
    private Robot r05Offline;
    private Parcel orderInTransit;
    private Parcel orderAssigned;

    @BeforeEach
    void setUp() {
        testClock.setInstant(Instant.parse("2026-11-15T10:20:00Z"));
        cleanupDatabase();

        SystemAdmin unsavedAdmin = SystemAdmin.builder()
                .name("System Admin Alfa")
                .email("admin-us11-" + UUID.randomUUID() + "@alfa.test")
                .password("secret")
                .build();

        fleetAlfa = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Alfa US11 " + UUID.randomUUID())
                .systemAdmin(unsavedAdmin)
                .build());
        adminAlfa = fleetAlfa.getSystemAdmin();

        fleetBeta = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Beta US11 " + UUID.randomUUID())
                .build());

        r01EnRoute = robotRepository.save(Standard.builder()
                .name("R-01")
                .status(RobotStatus.EN_ROUTE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(80.0f)
                .mileageKm(12.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .curWeight(1.0f)
                .cargoSpaceLiters(40.0)
                .location(new Location(40.6300, -8.6500))
                .fleet(fleetAlfa)
                .build());

        r02EnRoute = robotRepository.save(Standard.builder()
                .name("R-02")
                .status(RobotStatus.EN_ROUTE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(75.0f)
                .mileageKm(8.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .curWeight(0.5f)
                .cargoSpaceLiters(40.0)
                .location(new Location(40.6310, -8.6510))
                .fleet(fleetAlfa)
                .build());

        r03Refrig = robotRepository.save(Refrigerated.builder()
                .name("R-03")
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(90.0f)
                .mileageKm(5.0f)
                .maxSpeedKm(18.0f)
                .maxWeight(8.0f)
                .curWeight(0.0f)
                .cargoSpaceLiters(35.0)
                .minTempC(2.0f)
                .maxTempC(8.0f)
                .targetTempC(4.0f)
                .currentTempC(4.0f)
                .location(new Location(40.6320, -8.6520))
                .fleet(fleetAlfa)
                .build());

        r04Charging = robotRepository.save(Standard.builder()
                .name("R-04")
                .status(RobotStatus.CHARGING)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(15.0f)
                .mileageKm(30.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .curWeight(0.0f)
                .cargoSpaceLiters(40.0)
                .location(new Location(40.6330, -8.6530))
                .fleet(fleetAlfa)
                .build());

        r05Offline = robotRepository.save(Standard.builder()
                .name("R-05")
                .status(RobotStatus.OFFLINE)
                .lifecycle(RobotLifecycle.OUT_OF_SERVICE)
                .battery(50.0f)
                .mileageKm(40.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .curWeight(0.0f)
                .cargoSpaceLiters(40.0)
                .location(new Location(40.6340, -8.6540))
                .fleet(fleetAlfa)
                .build());

        orderInTransit = parcelRepository.save(Parcel.builder()
                .trackingCode("O-100")
                .pickupCode("1234")
                .size(Size.M)
                .weight(1.0f)
                .deliveryAddress("Ward 3")
                .pickupAddress("Pharmacy")
                .status(ParcelStatus.IN_TRANSIT)
                .isUrgent(true)
                .createdAt(LocalDateTime.of(2026, 11, 15, 10, 0))
                .eta(LocalDateTime.of(2026, 11, 15, 10, 30))
                .robot(r01EnRoute)
                .fleet(fleetAlfa)
                .build());
        r01EnRoute.setCurrentParcel(orderInTransit);
        robotRepository.save(r01EnRoute);

        orderAssigned = parcelRepository.save(Parcel.builder()
                .trackingCode("O-101")
                .pickupCode("5678")
                .size(Size.S)
                .weight(0.5f)
                .deliveryAddress("Ward 5")
                .pickupAddress("Pharmacy")
                .status(ParcelStatus.ASSIGNED)
                .isUrgent(false)
                .createdAt(LocalDateTime.of(2026, 11, 15, 10, 5))
                .eta(LocalDateTime.of(2026, 11, 15, 10, 45))
                .robot(r02EnRoute)
                .fleet(fleetAlfa)
                .build());
        r02EnRoute.setCurrentParcel(orderAssigned);
        robotRepository.save(r02EnRoute);

        // Delivered order should NOT appear in active-orders panel
        parcelRepository.save(Parcel.builder()
                .trackingCode("O-099")
                .pickupCode("9999")
                .size(Size.S)
                .weight(0.2f)
                .deliveryAddress("Ward 1")
                .pickupAddress("Pharmacy")
                .status(ParcelStatus.DELIVERED)
                .createdAt(LocalDateTime.of(2026, 11, 15, 9, 0))
                .eta(LocalDateTime.of(2026, 11, 15, 9, 20))
                .fleet(fleetAlfa)
                .build());
    }

    @AfterEach
    void tearDown() {
        cleanupDatabase();
    }

    private void cleanupDatabase() {
        alertRepository.deleteAll();
        dispatchOverrideLogRepository.deleteAll();
        robotLifecycleLogRepository.deleteAll();
        robotRepository.findAll().forEach(r -> {
            if (r.getCurrentParcel() != null) {
                r.setCurrentParcel(null);
                robotRepository.save(r);
            }
        });
        parcelRepository.findAll().forEach(p -> {
            if (p.getRobot() != null) {
                p.setRobot(null);
                parcelRepository.save(p);
            }
        });
        parcelRepository.deleteAll();
        robotRepository.deleteAll();
        fleetRepository.deleteAll();
        systemAdminRepository.deleteAll();
    }

    @Test
    @DisplayName("US11 Scenario 1 & 2: Dashboard shows live positions, 5 status counts, active orders with robot and ETA, and SSE stream")
    void dashboardShowsLivePositionsSummaryAndActiveOrders() throws Exception {
        mockMvc.perform(get("/api/fleets/{fleetId}/dashboard", fleetAlfa.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fleetId", is(fleetAlfa.getId().toString())))
                .andExpect(jsonPath("$.summary.totalRobots", is(5)))
                .andExpect(jsonPath("$.summary.enRouteCount", is(2)))
                .andExpect(jsonPath("$.summary.idleCount", is(1)))
                .andExpect(jsonPath("$.summary.pausedCount", is(0)))
                .andExpect(jsonPath("$.summary.chargingCount", is(1)))
                .andExpect(jsonPath("$.summary.offlineCount", is(1)))
                .andExpect(jsonPath("$.robots", hasSize(5)))
                .andExpect(jsonPath("$.robots[?(@.name == 'R-01')].status", hasItem("EN_ROUTE")))
                .andExpect(jsonPath("$.robots[?(@.name == 'R-01')].currentParcelTrackingCode", hasItem("O-100")))
                .andExpect(jsonPath("$.activeOrders", hasSize(2)))
                .andExpect(jsonPath("$.activeOrders[0].trackingCode", is("O-100")))
                .andExpect(jsonPath("$.activeOrders[0].robotName", is("R-01")))
                .andExpect(jsonPath("$.activeOrders[0].eta", is("2026-11-15T10:30:00")))
                .andExpect(jsonPath("$.activeOrders[1].trackingCode", is("O-101")));

        // Send live telemetry update and verify position moves immediately on dashboard
        mockMvc.perform(post("/api/robots/{id}/telemetry", r01EnRoute.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "location": {"latitude": 40.6400, "longitude": -8.6600},
                                  "battery": 76.0,
                                  "mileageDeltaKm": 0.8
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.location.latitude", is(40.64)))
                .andExpect(jsonPath("$.location.longitude", is(-8.66)));

        mockMvc.perform(get("/api/fleets/{fleetId}/dashboard", fleetAlfa.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.robots[?(@.name == 'R-01')].location.latitude", hasItem(40.64)))
                .andExpect(jsonPath("$.robots[?(@.name == 'R-01')].location.longitude", hasItem(-8.66)));

        mockMvc.perform(get("/api/fleets/{fleetId}/dashboard/summary", fleetAlfa.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enRouteCount", is(2)));

        mockMvc.perform(get("/api/fleets/{fleetId}/dashboard/active-orders", fleetAlfa.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mockMvc.perform(get("/api/fleets/{fleetId}/dashboard/stream", fleetAlfa.getId())
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM));
    }

    @Test
    @DisplayName("US11 Scenario 3 @BR8: Low-battery alert boundary (20% no alert, 19% raises alert) and Scenario 8: Acknowledge moves to history")
    void lowBatteryBoundaryAndAcknowledgeAlertFlow() throws Exception {
        // 20% -> no low-battery alert
        mockMvc.perform(post("/api/robots/{id}/telemetry", r01EnRoute.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"battery\": 20.0}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/alerts/fleet/{fleetId}", fleetAlfa.getId())
                        .param("unacknowledgedOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        // 19% -> alert "Low battery: R-01 (19 %)"
        mockMvc.perform(post("/api/robots/{id}/telemetry", r01EnRoute.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"battery\": 19.0}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/alerts/fleet/{fleetId}", fleetAlfa.getId())
                        .param("unacknowledgedOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type", is("LOW_BATTERY")))
                .andExpect(jsonPath("$[0].message", is("Low battery: R-01 (19 %)")));

        UUID alertId = alertRepository.findByFleetIdAndAcknowledged(fleetAlfa.getId(), false).get(0).getId();

        mockMvc.perform(post("/api/alerts/{id}/acknowledge", alertId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemAdminId\": \"" + adminAlfa.getId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledged", is(true)))
                .andExpect(jsonPath("$.acknowledgedById", is(adminAlfa.getId().toString())))
                .andExpect(jsonPath("$.acknowledgedByName", is("System Admin Alfa")))
                .andExpect(jsonPath("$.ackTime", is("2026-11-15T10:20:00")));

        mockMvc.perform(get("/api/alerts/fleet/{fleetId}", fleetAlfa.getId())
                        .param("unacknowledgedOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/alerts/fleet/{fleetId}/history", fleetAlfa.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id", is(alertId.toString())))
                .andExpect(jsonPath("$[0].acknowledged", is(true)));

        mockMvc.perform(post("/api/alerts/{id}/acknowledge", alertId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemAdminId\": \"" + adminAlfa.getId() + "\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("US11 Scenario 4 @BR13: Delayed-delivery alert boundary (10:40 no alert, 10:41 alert)")
    void delayedDeliveryAlertBoundary() throws Exception {
        testClock.setInstant(Instant.parse("2026-11-15T10:40:00Z"));
        mockMvc.perform(post("/api/alerts/fleet/{fleetId}/check-delays", fleetAlfa.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        testClock.setInstant(Instant.parse("2026-11-15T10:41:00Z"));
        mockMvc.perform(post("/api/alerts/fleet/{fleetId}/check-delays", fleetAlfa.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type", is("DELAYED_DELIVERY")))
                .andExpect(jsonPath("$[0].message", is("Delivery O-100 delayed")))
                .andExpect(jsonPath("$[0].parcelId", is(orderInTransit.getId().intValue())));
    }

    @Test
    @DisplayName("US11 Scenario 5 @BR9: Temperature out-of-range alert for refrigerated robot")
    void temperatureAlertForRefrigeratedRobot() throws Exception {
        mockMvc.perform(post("/api/robots/{id}/telemetry", r03Refrig.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentTempC\": 8.0}"))
                .andExpect(status().isOk());

        assertTrue(alertRepository.findByFleetIdAndType(fleetAlfa.getId(), AlertType.TEMP_OUT_OF_RANGE).isEmpty());

        mockMvc.perform(post("/api/robots/{id}/telemetry", r03Refrig.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentTempC\": 8.1}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/alerts/fleet/{fleetId}", fleetAlfa.getId())
                        .param("unacknowledgedOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type", is("TEMP_OUT_OF_RANGE")))
                .andExpect(jsonPath("$[0].message", is("Temperature out of range: R-03 (8.1 °C)")));
    }

    @Test
    @DisplayName("US11 Scenario 6: Pause stops movement and Resume continues route with recalculated ETA")
    void pauseAndResumeRobotFlow() throws Exception {
        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/pause", fleetAlfa.getId(), r01EnRoute.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("PAUSED")))
                .andExpect(jsonPath("$.pausedAt", is("2026-11-15T10:20:00")));

        mockMvc.perform(post("/api/robots/{id}/telemetry", r01EnRoute.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"location\": {\"latitude\": 40.9999, \"longitude\": -8.9999}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("PAUSED")))
                .andExpect(jsonPath("$.location.latitude", is(40.63)));

        testClock.setInstant(Instant.parse("2026-11-15T10:26:00Z"));
        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/resume", fleetAlfa.getId(), r01EnRoute.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("EN_ROUTE")))
                .andExpect(jsonPath("$.currentParcelEta", is("2026-11-15T10:36:00")));

        Parcel updatedParcel = parcelRepository.findById(orderInTransit.getId()).orElseThrow();
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 36), updatedParcel.getEta());
    }

    @Test
    @DisplayName("US11 Scenario 7 @BR12: Hospital-scoped recall requeues ASSIGNED order and fails IN_TRANSIT order")
    void recallRobotAssignedAndInTransitFlows() throws Exception {
        // Put R-03 into CHARGING so no other robot grabs O-101 immediately when verifying queue state
        r03Refrig.setStatus(RobotStatus.CHARGING);
        robotRepository.save(r03Refrig);

        // Unconfirmed recall rejected with 400
        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/recall", fleetAlfa.getId(), r02EnRoute.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmed\": false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("confirmed")));

        // BR10: Recall with another hospital's fleetId in path returns 404 even WITHOUT X-Fleet-Id header
        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/recall", fleetBeta.getId(), r02EnRoute.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmed\": true}"))
                .andExpect(status().isNotFound());

        // Recall R-02 carrying ASSIGNED order O-101 -> order requeued (CREATED), original createdAt preserved
        LocalDateTime originalCreatedAt = orderAssigned.getCreatedAt();
        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/recall", fleetAlfa.getId(), r02EnRoute.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmed\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.robot.status", is("EN_ROUTE")))
                .andExpect(jsonPath("$.robot.returningToBase", is(true)))
                .andExpect(jsonPath("$.affectedParcelStatus", is("CREATED")));

        Parcel requeued = parcelRepository.findById(orderAssigned.getId()).orElseThrow();
        assertEquals(ParcelStatus.CREATED, requeued.getStatus());
        assertEquals(originalCreatedAt, requeued.getCreatedAt());
        assertNull(requeued.getRobot());

        // Recall R-01 carrying IN_TRANSIT order O-100 -> order becomes FAILED with "Recalled by System Admin"
        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/recall", fleetAlfa.getId(), r01EnRoute.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmed\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.robot.status", is("EN_ROUTE")))
                .andExpect(jsonPath("$.robot.returningToBase", is(true)))
                .andExpect(jsonPath("$.affectedParcelStatus", is("FAILED")))
                .andExpect(jsonPath("$.failureReason", is("Recalled by System Admin")));

        Parcel failed = parcelRepository.findById(orderInTransit.getId()).orElseThrow();
        assertEquals(ParcelStatus.FAILED, failed.getStatus());
        assertEquals("Recalled by System Admin", failed.getFailureReason());
    }

    @Test
    @DisplayName("BR10: Role and tenant isolation enforced on dashboard, controls, and alerts")
    void roleAndTenantIsolation() throws Exception {
        // End User -> 403 Forbidden
        mockMvc.perform(get("/api/fleets/{fleetId}/dashboard", fleetAlfa.getId())
                        .header("X-User-Role", "END_USER"))
                .andExpect(status().isForbidden());

        // Platform Admin -> 200 read-only on dashboard, 403 on write controls
        mockMvc.perform(get("/api/fleets/{fleetId}/dashboard", fleetAlfa.getId())
                        .header("X-User-Role", "PLATFORM_ADMIN"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/pause", fleetAlfa.getId(), r01EnRoute.getId())
                        .header("X-User-Role", "PLATFORM_ADMIN"))
                .andExpect(status().isForbidden());

        // System Admin of Hospital Beta requesting Hospital Alfa's dashboard or robot -> 404 Not Found
        mockMvc.perform(get("/api/fleets/{fleetId}/dashboard", fleetAlfa.getId())
                        .header("X-User-Role", "SYSTEM_ADMIN")
                        .header("X-Fleet-Id", fleetBeta.getId().toString()))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/pause", fleetBeta.getId(), r01EnRoute.getId()))
                .andExpect(status().isNotFound());

        // Malfunction endpoint uses dev's contract (200 OK with RobotDto) and creates single ROBOT_FAILURE alert
        mockMvc.perform(post("/api/robots/{id}/malfunction", r01EnRoute.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"Robot malfunction during delivery\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("OFFLINE")));

        assertEquals(ParcelStatus.FAILED, parcelRepository.findById(orderInTransit.getId()).orElseThrow().getStatus());
        mockMvc.perform(get("/api/alerts/fleet/{fleetId}", fleetAlfa.getId())
                        .param("unacknowledgedOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type", is("ROBOT_FAILURE")))
                .andExpect(jsonPath("$[0].id", notNullValue()));
    }

    @Test
    @DisplayName("API validation, alert-by-id, and fleet robot endpoints")
    void validationAlertByIdAndFleetRobotsEndpoints() throws Exception {
        mockMvc.perform(post("/api/robots/{id}/telemetry", r01EnRoute.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"battery\": 18.0}"))
                .andExpect(status().isOk());

        UUID alertId = alertRepository.findByFleetIdAndAcknowledged(fleetAlfa.getId(), false).get(0).getId();

        mockMvc.perform(get("/api/alerts/{id}", alertId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(alertId.toString())))
                .andExpect(jsonPath("$.message", is("Low battery: R-01 (18 %)")));

        mockMvc.perform(post("/api/alerts/{id}/acknowledge", alertId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("System admin ID is required")));

        // Platform Admin read-only mode cannot acknowledge alerts (403)
        mockMvc.perform(post("/api/alerts/{id}/acknowledge", alertId)
                        .header("X-User-Role", "PLATFORM_ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemAdminId\": \"" + adminAlfa.getId() + "\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/robots/fleet/{fleetId}", fleetAlfa.getId())
                        .param("type", "REFRIGERATED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name", is("R-03")));

        mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}", fleetAlfa.getId(), r01EnRoute.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name", is("R-01")));

        mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}", fleetBeta.getId(), r01EnRoute.getId()))
                .andExpect(status().isNotFound());
    }
}
