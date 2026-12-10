package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.domain.Alert;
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
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Glue for features/us11_live_fleet.feature (US11).
 * Shares the single @CucumberContextConfiguration in CucumberSpringConfiguration.
 */
public class LiveFleetSteps {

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

    private Fleet fleet;
    private Fleet otherFleet;
    private SystemAdmin systemAdmin;
    private final Map<String, Robot> robots = new HashMap<>();
    private final Map<String, Parcel> parcels = new HashMap<>();
    private ResultActions lastResponse;
    private UUID acknowledgedAlertId;

    @Given("a hospital fleet {string} with a System Admin for US11")
    public void aHospitalFleetWithSystemAdminForUs11(String hospital) {
        String suffix = UUID.randomUUID().toString();
        SystemAdmin admin = SystemAdmin.builder()
                .name("System Admin US11")
                .email("admin-us11-" + suffix + "@alfa.test")
                .password("secret")
                .build();
        fleet = fleetRepository.save(Fleet.builder()
                .fleetName(hospital + " US11 " + suffix)
                .systemAdmin(admin)
                .build());
        systemAdmin = fleet.getSystemAdmin();
        systemAdmin.setFleet(fleet);
        systemAdmin = systemAdminRepository.save(systemAdmin);

        otherFleet = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Beta US11 " + suffix)
                .build());

        robots.clear();
        parcels.clear();
        acknowledgedAlertId = null;
    }

    @Given("live robot {string} is {string} carrying order {string} in status {string}")
    public void liveRobotCarryingOrder(String robotName, String robotStatus, String orderCode, String parcelStatus) {
        Standard robot = saveStandardRobot(robotName, RobotStatus.valueOf(robotStatus), RobotLifecycle.ACTIVE, 80.0f);
        Parcel parcel = saveParcel(orderCode, ParcelStatus.valueOf(parcelStatus), robot, LocalDateTime.now().plusMinutes(20));
        robot.setCurrentParcel(parcel);
        robot.setCurWeight(parcel.getWeight());
        robotRepository.save(robot);
        robots.put(robotName, robot);
        parcels.put(orderCode, parcel);
    }

    @Given("live robot {string} is {string} carrying order {string} whose ETA was {int} minutes ago")
    public void liveRobotCarryingOrderWithPastEta(String robotName, String robotStatus, String orderCode, int minutesAgo) {
        Standard robot = saveStandardRobot(robotName, RobotStatus.valueOf(robotStatus), RobotLifecycle.ACTIVE, 80.0f);
        // If exactly 10 minutes ago, add a 5s margin so wall-clock latency doesn't cross the +10 min boundary
        LocalDateTime eta = minutesAgo <= 10
                ? LocalDateTime.now().minusMinutes(minutesAgo).plusSeconds(5)
                : LocalDateTime.now().minusMinutes(minutesAgo).minusSeconds(5);
        Parcel parcel = saveParcel(orderCode, ParcelStatus.IN_TRANSIT, robot, eta);
        robot.setCurrentParcel(parcel);
        robotRepository.save(robot);
        robots.put(robotName, robot);
        parcels.put(orderCode, parcel);
    }

    @Given("live refrigerated robot {string} is {string} carrying order {string}")
    public void liveRefrigeratedRobotCarryingOrder(String robotName, String robotStatus, String orderCode) {
        Refrigerated robot = robotRepository.save(Refrigerated.builder()
                .name(robotName)
                .status(RobotStatus.valueOf(robotStatus))
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(85.0f)
                .mileageKm(5.0f)
                .maxSpeedKm(18.0f)
                .maxWeight(8.0f)
                .curWeight(1.0f)
                .cargoSpaceLiters(35.0)
                .minTempC(2.0f)
                .maxTempC(8.0f)
                .targetTempC(4.0f)
                .currentTempC(4.0f)
                .location(new Location(40.6300, -8.6500))
                .fleet(fleet)
                .build());
        Parcel parcel = saveParcel(orderCode, ParcelStatus.IN_TRANSIT, robot, LocalDateTime.now().plusMinutes(20));
        robot.setCurrentParcel(parcel);
        robotRepository.save(robot);
        robots.put(robotName, robot);
        parcels.put(orderCode, parcel);
    }

    @Given("the live fleet has 2 robots {string}, 1 {string}, 1 {string} and 1 {string}")
    public void liveFleetHasStatusMix(String s1, String s2, String s3, String s4) {
        robots.put("R-01", saveStandardRobot("R-01", RobotStatus.valueOf(s1), RobotLifecycle.ACTIVE, 80.0f));
        robots.put("R-02", saveStandardRobot("R-02", RobotStatus.valueOf(s1), RobotLifecycle.ACTIVE, 75.0f));
        robots.put("R-03", saveStandardRobot("R-03", RobotStatus.valueOf(s2), RobotLifecycle.ACTIVE, 90.0f));
        robots.put("R-04", saveStandardRobot("R-04", RobotStatus.valueOf(s3), RobotLifecycle.ACTIVE, 15.0f));
        robots.put("R-05", saveStandardRobot("R-05", RobotStatus.valueOf(s4), RobotLifecycle.OUT_OF_SERVICE, 50.0f));
    }

    @And("active orders exist in statuses {string} and {string}")
    public void activeOrdersExistInStatuses(String st1, String st2) {
        Robot r1 = robots.get("R-01");
        Robot r2 = robots.get("R-02");
        Parcel p1 = saveParcel("O-201", ParcelStatus.valueOf(st1), r1, LocalDateTime.now().plusMinutes(15));
        Parcel p2 = saveParcel("O-202", ParcelStatus.valueOf(st2), r2, LocalDateTime.now().plusMinutes(25));
        r1.setCurrentParcel(p1);
        r2.setCurrentParcel(p2);
        robotRepository.save(r1);
        robotRepository.save(r2);
        parcels.put("O-201", p1);
        parcels.put("O-202", p2);
    }

    @When("the System Admin opens the live fleet dashboard")
    public void systemAdminOpensLiveFleetDashboard() throws Exception {
        lastResponse = mockMvc.perform(get("/api/fleets/{fleetId}/dashboard", fleet.getId()));
    }

    @Then("the live dashboard shows robot {string} with status {string} and order {string}")
    public void liveDashboardShowsRobotStatusAndOrder(String robotName, String expectedStatus, String orderCode) throws Exception {
        String trackingCode = parcels.get(orderCode).getTrackingCode();
        lastResponse
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.robots[?(@.name == '" + robotName + "')].status", hasItem(expectedStatus)))
                .andExpect(jsonPath("$.robots[?(@.name == '" + robotName + "')].currentParcelTrackingCode", hasItem(trackingCode)));
    }

    @And("when robot {string} reports position {double} and {double} its live dashboard position updates immediately")
    public void robotReportsPositionAndUpdatesDashboard(String robotName, double lat, double lon) throws Exception {
        Robot robot = robots.get(robotName);
        String body = String.format(java.util.Locale.US,
                "{\"location\":{\"latitude\":%.4f,\"longitude\":%.4f}}", lat, lon);
        mockMvc.perform(post("/api/robots/{id}/telemetry", robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/fleets/{fleetId}/dashboard", fleet.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.robots[?(@.name == '" + robotName + "')].location.latitude", hasItem(lat)))
                .andExpect(jsonPath("$.robots[?(@.name == '" + robotName + "')].location.longitude", hasItem(lon)));
    }

    @Then("the summary panel shows {int} en route, {int} idle, {int} paused, {int} charging and {int} offline")
    public void summaryPanelShowsCounts(int enRoute, int idle, int paused, int charging, int offline) throws Exception {
        lastResponse
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.enRouteCount", is(enRoute)))
                .andExpect(jsonPath("$.summary.idleCount", is(idle)))
                .andExpect(jsonPath("$.summary.pausedCount", is(paused)))
                .andExpect(jsonPath("$.summary.chargingCount", is(charging)))
                .andExpect(jsonPath("$.summary.offlineCount", is(offline)));
    }

    @And("the active-orders panel lists every assigned and in-transit order with its robot and ETA")
    public void activeOrdersPanelListsOrdersWithRobotAndEta() throws Exception {
        lastResponse
                .andExpect(jsonPath("$.activeOrders", hasSize(2)))
                .andExpect(jsonPath("$.activeOrders[0].robotName", notNullValue()))
                .andExpect(jsonPath("$.activeOrders[0].eta", notNullValue()))
                .andExpect(jsonPath("$.activeOrders[1].robotName", notNullValue()))
                .andExpect(jsonPath("$.activeOrders[1].eta", notNullValue()));
    }

    @When("live robot {string} reports battery {int} %")
    public void liveRobotReportsBattery(String robotName, int battery) throws Exception {
        Robot robot = robots.get(robotName);
        mockMvc.perform(post("/api/robots/{id}/telemetry", robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"battery\": " + battery + "}"))
                .andExpect(status().isOk());
    }

    @Then("low-battery alert expectation is {string}")
    public void lowBatteryAlertExpectation(String outcome) {
        List<Alert> alerts = alertRepository.findByFleetIdAndType(fleet.getId(), AlertType.LOW_BATTERY);
        if ("none".equalsIgnoreCase(outcome)) {
            assertThat(alerts).isEmpty();
        } else {
            assertThat(alerts).anySatisfy(a -> assertThat(a.getMessage()).isEqualTo(outcome));
        }
    }

    @When("delayed deliveries are checked for the live fleet")
    public void delayedDeliveriesCheckedForLiveFleet() throws Exception {
        lastResponse = mockMvc.perform(post("/api/alerts/fleet/{fleetId}/check-delays", fleet.getId()))
                .andExpect(status().isOk());
    }

    @Then("delayed-delivery alert expectation is {string}")
    public void delayedDeliveryAlertExpectation(String outcome) {
        List<Alert> alerts = alertRepository.findByFleetIdAndType(fleet.getId(), AlertType.DELAYED_DELIVERY);
        if ("none".equalsIgnoreCase(outcome)) {
            assertThat(alerts).isEmpty();
        } else {
            Parcel p = parcels.get("O-100");
            String expected = outcome.replace("O-100", p.getTrackingCode());
            assertThat(alerts).anySatisfy(a -> assertThat(a.getMessage()).isEqualTo(expected));
        }
    }

    @When("live robot {string} reports internal temperature {double} °C")
    public void liveRobotReportsInternalTemperature(String robotName, double temp) throws Exception {
        Robot robot = robots.get(robotName);
        String body = String.format(java.util.Locale.US, "{\"currentTempC\": %.1f}", temp);
        mockMvc.perform(post("/api/robots/{id}/telemetry", robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    @Then("temperature alert expectation is {string}")
    public void temperatureAlertExpectation(String outcome) {
        List<Alert> alerts = alertRepository.findByFleetIdAndType(fleet.getId(), AlertType.TEMP_OUT_OF_RANGE);
        if ("none".equalsIgnoreCase(outcome)) {
            assertThat(alerts).isEmpty();
        } else {
            assertThat(alerts).anySatisfy(a -> assertThat(a.getMessage()).isEqualTo(outcome));
        }
    }

    @When("the System Admin pauses live robot {string}")
    public void systemAdminPausesLiveRobot(String robotName) throws Exception {
        Robot robot = robots.get(robotName);
        lastResponse = mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/pause", fleet.getId(), robot.getId()))
                .andExpect(status().isOk());
    }

    @Then("live robot {string} has status {string} and stops moving on telemetry updates")
    public void liveRobotHasStatusAndStopsMoving(String robotName, String expectedStatus) throws Exception {
        Robot robot = robots.get(robotName);
        double originalLat = robot.getLocation().getLatitude();
        mockMvc.perform(post("/api/robots/{id}/telemetry", robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"location\":{\"latitude\":40.9999,\"longitude\":-8.9999}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is(expectedStatus)))
                .andExpect(jsonPath("$.location.latitude", is(originalLat)));
    }

    @When("the System Admin resumes live robot {string}")
    public void systemAdminResumesLiveRobot(String robotName) throws Exception {
        Robot robot = robots.get(robotName);
        lastResponse = mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/resume", fleet.getId(), robot.getId()))
                .andExpect(status().isOk());
    }

    @Then("live robot {string} returns to status {string} with a valid ETA")
    public void liveRobotReturnsToStatusWithValidEta(String robotName, String expectedStatus) throws Exception {
        lastResponse
                .andExpect(jsonPath("$.status", is(expectedStatus)))
                .andExpect(jsonPath("$.currentParcelEta", notNullValue()));
    }

    @When("the System Admin recalls live robot {string} with confirmation")
    public void systemAdminRecallsLiveRobotWithConfirmation(String robotName) throws Exception {
        Robot robot = robots.get(robotName);
        lastResponse = mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/recall", fleet.getId(), robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmed\": true}"))
                .andExpect(status().isOk());
    }

    @Then("live robot {string} heads back to base")
    public void liveRobotHeadsBackToBase(String robotName) throws Exception {
        lastResponse
                .andExpect(jsonPath("$.robot.status", is("EN_ROUTE")))
                .andExpect(jsonPath("$.robot.returningToBase", is(true)));
    }

    @And("recalled order {string} ends in status {string} with failure reason {string}")
    public void recalledOrderEndsInStatusWithReason(String orderCode, String expectedStatus, String expectedReason) {
        Parcel persisted = parcelRepository.findById(parcels.get(orderCode).getId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(ParcelStatus.valueOf(expectedStatus));
        if ("none".equalsIgnoreCase(expectedReason)) {
            assertThat(persisted.getFailureReason()).isNull();
        } else {
            assertThat(persisted.getFailureReason()).isEqualTo(expectedReason);
        }
    }

    @When("the System Admin acknowledges the active low-battery alert")
    public void systemAdminAcknowledgesActiveLowBatteryAlert() throws Exception {
        Alert alert = alertRepository.findByFleetIdAndAcknowledged(fleet.getId(), false).stream()
                .filter(a -> a.getType() == AlertType.LOW_BATTERY)
                .findFirst()
                .orElseThrow();
        acknowledgedAlertId = alert.getId();

        lastResponse = mockMvc.perform(post("/api/alerts/{id}/acknowledge", acknowledgedAlertId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemAdminId\": \"" + systemAdmin.getId() + "\"}"))
                .andExpect(status().isOk());
    }

    @Then("the alert moves to the live fleet alert history with the System Admin and acknowledgment time")
    public void alertMovesToAlertHistoryWithAdminAndTime() throws Exception {
        mockMvc.perform(get("/api/alerts/fleet/{fleetId}/history", fleet.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + acknowledgedAlertId + "')].acknowledged", hasItem(true)))
                .andExpect(jsonPath("$[?(@.id == '" + acknowledgedAlertId + "')].acknowledgedById",
                        hasItem(systemAdmin.getId().toString())))
                .andExpect(jsonPath("$[?(@.id == '" + acknowledgedAlertId + "')].ackTime", notNullValue()));
    }

    @When("another hospital attempts to recall live robot {string}")
    public void anotherHospitalAttemptsToRecallLiveRobot(String robotName) throws Exception {
        Robot robot = robots.get(robotName);
        lastResponse = mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/recall", otherFleet.getId(), robot.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirmed\": true}"));
    }

    @Then("the live fleet request is rejected with status {int}")
    public void liveFleetRequestRejectedWithStatus(int expectedStatus) throws Exception {
        lastResponse.andExpect(status().is(expectedStatus));
    }

    private Standard saveStandardRobot(String name, RobotStatus status, RobotLifecycle lifecycle, float battery) {
        return robotRepository.save(Standard.builder()
                .name(name)
                .status(status)
                .lifecycle(lifecycle)
                .battery(battery)
                .mileageKm(10.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .curWeight(0.0f)
                .cargoSpaceLiters(40.0)
                .location(new Location(40.6300, -8.6500))
                .fleet(fleet)
                .build());
    }

    private Parcel saveParcel(String code, ParcelStatus status, Robot robot, LocalDateTime eta) {
        return parcelRepository.save(Parcel.builder()
                .trackingCode(code + "-" + UUID.randomUUID().toString().substring(0, 6))
                .pickupCode("123456")
                .size(Size.M)
                .weight(1.0f)
                .pickupAddress("Pharmacy")
                .deliveryAddress("Ward 3")
                .status(status)
                .isUrgent(false)
                .createdAt(LocalDateTime.now().minusMinutes(30))
                .eta(eta)
                .robot(robot)
                .fleet(fleet)
                .build());
    }
}
