package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Glue for features/us09_order_dispatch.feature (US09, Jira TG-16).
 */
public class OrderDispatchSteps {

    private static final double BASE_LAT = 40.6405;
    private static final double BASE_LON = -8.6538;
    private static final double LAT_DEGREE_PER_KM = 0.009;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private RobotRepository robotRepository;
    @Autowired
    private ParcelRepository parcelRepository;
    @Autowired
    private AlertRepository alertRepository;

    private Fleet fleet;
    private final Location pickup = new Location(BASE_LAT, BASE_LON);
    private final Map<String, Robot> robots = new HashMap<>();
    private final Map<String, Parcel> parcels = new HashMap<>();
    private final List<String> assignedSequence = new ArrayList<>();
    private ResultActions lastResponse;

    @Given("a hospital fleet {string} exists for dispatch")
    public void aHospitalFleetExistsForDispatch(String hospital) {
        fleet = fleetRepository.save(Fleet.builder()
                .fleetName(hospital + " " + UUID.randomUUID())
                .build());
        robots.clear();
        parcels.clear();
        assignedSequence.clear();
    }

    @Given("dispatch robots {string} at {double} km and {string} at {double} km from pickup are both eligible")
    public void dispatchRobotsAtKmAreBothEligible(String name1, double km1, String name2, double km2) {
        robots.put(name1, saveStandardRobot(name1, 80f, 10f, locationAtKm(km1), RobotLifecycle.ACTIVE, RobotStatus.IDLE));
        robots.put(name2, saveStandardRobot(name2, 90f, 10f, locationAtKm(km2), RobotLifecycle.ACTIVE, RobotStatus.IDLE));
    }

    @Given("a single active idle robot {string} with {double} % battery")
    public void aSingleActiveIdleRobotWithBattery(String name, double battery) {
        robots.put(name, saveStandardRobot(name, (float) battery, 10f, pickup, RobotLifecycle.ACTIVE, RobotStatus.IDLE));
    }

    @And("a dispatch order {string} needing a {double} km round trip")
    public void aDispatchOrderNeedingRoundTrip(String code, double roundTripKm) {
        parcels.put(code, saveParcel(code, 1.0f, (float) (roundTripKm / 2.0), false, false, LocalDateTime.now()));
    }

    @Given("dispatch robot {string} with {double} kg capacity at {double} km and {string} with {double} kg capacity at {double} km")
    public void dispatchRobotsWithCapacities(String name1, double cap1, double km1, String name2, double cap2, double km2) {
        robots.put(name1, saveStandardRobot(name1, 90f, (float) cap1, locationAtKm(km1), RobotLifecycle.ACTIVE, RobotStatus.IDLE));
        robots.put(name2, saveStandardRobot(name2, 90f, (float) cap2, locationAtKm(km2), RobotLifecycle.ACTIVE, RobotStatus.IDLE));
    }

    @And("a dispatch order {string} weighing {double} kg")
    public void aDispatchOrderWeighingKg(String code, double weight) {
        parcels.put(code, saveParcel(code, (float) weight, 1.0f, false, false, LocalDateTime.now()));
    }

    @Given("a closer standard robot {string} at {double} km and a refrigerated robot {string} at {double} km")
    public void aCloserStandardAndRefrigeratedRobot(String stdName, double stdKm, String refName, double refKm) {
        robots.put(stdName, saveStandardRobot(stdName, 90f, 10f, locationAtKm(stdKm), RobotLifecycle.ACTIVE, RobotStatus.IDLE));
        robots.put(refName, robotRepository.save(Refrigerated.builder()
                .name(refName)
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .battery(90f)
                .maxSpeedKm(15f)
                .maxWeight(10f)
                .cargoSpaceLiters(20.0)
                .location(locationAtKm(refKm))
                .fleet(fleet)
                .minTempC(2.0f)
                .maxTempC(8.0f)
                .build()));
    }

    @And("a refrigerated dispatch order {string}")
    public void aRefrigeratedDispatchOrder(String code) {
        parcels.put(code, saveParcel(code, 2.0f, 1.0f, true, false, LocalDateTime.now()));
    }

    @Given("an out-of-service robot {string} at {double} km from pickup")
    public void anOutOfServiceRobot(String name, double km) {
        robots.put(name, saveStandardRobot(name, 90f, 10f, locationAtKm(km), RobotLifecycle.OUT_OF_SERVICE, RobotStatus.OFFLINE));
    }

    @Given("waiting orders {string} Normal at {string}, {string} Urgent at {string} and {string} Normal at {string}")
    public void waitingOrders(String c1, String t1, String c2, String t2, String c3, String t3) {
        parcels.put(c1, saveParcel(c1, 1.0f, 0.5f, false, false, LocalDateTime.of(LocalDate.now(), LocalTime.parse(t1))));
        parcels.put(c2, saveParcel(c2, 1.0f, 0.5f, false, true, LocalDateTime.of(LocalDate.now(), LocalTime.parse(t2))));
        parcels.put(c3, saveParcel(c3, 1.0f, 0.5f, false, false, LocalDateTime.of(LocalDate.now(), LocalTime.parse(t3))));
    }

    @Given("no robot is eligible in the fleet")
    public void noRobotIsEligibleInTheFleet() {
        // Fleet has no active idle robots
    }

    @When("order {string} is dispatched")
    public void orderIsDispatched(String code) throws Exception {
        Parcel parcel = parcels.computeIfAbsent(code,
                c -> saveParcel(c, 1.0f, 0.5f, false, false, LocalDateTime.now()));
        lastResponse = mockMvc.perform(post("/api/parcels/{id}/dispatch", parcel.getId()))
                .andExpect(status().isOk());
    }

    @When("dispatch runs for {string}")
    public void dispatchRunsFor(String code) throws Exception {
        Parcel parcel = parcels.get(code);
        lastResponse = mockMvc.perform(post("/api/parcels/{id}/dispatch", parcel.getId()))
                .andExpect(status().isOk());
    }

    @When("one eligible robot {string} becomes available at a time")
    public void oneEligibleRobotBecomesAvailableAtATime(String baseName) throws Exception {
        for (int i = 1; i <= 3; i++) {
            Robot r = saveStandardRobot(baseName + "-" + i, 90f, 10f, pickup, RobotLifecycle.ACTIVE, RobotStatus.IDLE);
            mockMvc.perform(post("/api/parcels/fleet/{fleetId}/dispatch-waiting", fleet.getId()))
                    .andExpect(status().isOk());
            Parcel assigned = parcelRepository.findByRobotId(r.getId()).stream().findFirst().orElseThrow();
            assignedSequence.add(assigned.getTrackingCode().split("-")[0] + "-" + assigned.getTrackingCode().split("-")[1]);
        }
    }

    @Then("order {string} is assigned to robot {string}")
    public void orderIsAssignedToRobot(String code, String robotName) throws Exception {
        Robot expected = robots.get(robotName);
        lastResponse
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.robotId").value(expected.getId().toString()));
    }

    @And("robot {string} reports operational status {string}")
    public void robotReportsOperationalStatus(String robotName, String expectedStatus) {
        Robot persisted = robotRepository.findById(robots.get(robotName).getId()).orElseThrow();
        assertThat(persisted.getStatus().name()).isEqualTo(expectedStatus);
    }

    @Then("robot {string} assignment result is {string}")
    public void robotAssignmentResultIs(String robotName, String expectedResult) throws Exception {
        if ("assigned".equals(expectedResult)) {
            Robot expected = robots.get(robotName);
            lastResponse
                    .andExpect(jsonPath("$.status").value("ASSIGNED"))
                    .andExpect(jsonPath("$.robotId").value(expected.getId().toString()));
        } else {
            lastResponse.andExpect(jsonPath("$.status").value("CREATED"));
        }
    }

    @Then("robot {string} is not assigned any order")
    public void robotIsNotAssignedAnyOrder(String robotName) {
        Robot persisted = robotRepository.findById(robots.get(robotName).getId()).orElseThrow();
        assertThat(persisted.getCurrentParcel()).isNull();
        assertThat(parcelRepository.findByRobotId(persisted.getId())).isEmpty();
    }

    @Then("the waiting orders are assigned in sequence {string}, {string}, {string}")
    public void theWaitingOrdersAreAssignedInSequence(String first, String second, String third) {
        assertThat(assignedSequence).containsExactly(first, second, third);
    }

    @Then("order {string} stays {string} with message {string}")
    public void orderStaysWithMessage(String code, String expectedStatus, String expectedMessage) throws Exception {
        lastResponse
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.statusMessage").value(expectedMessage));
    }

    @And("a {string} alert is raised")
    public void aAlertIsRaised(String expectedMessage) {
        List<Alert> alerts = alertRepository.findByFleetId(fleet.getId());
        assertThat(alerts).anySatisfy(alert -> {
            assertThat(alert.getType()).isEqualTo(AlertType.NO_ROBOTS_AVAILABLE);
            assertThat(alert.getMessage()).isEqualTo(expectedMessage);
        });
    }

    private Standard saveStandardRobot(
            String name, float battery, float maxWeight, Location location,
            RobotLifecycle lifecycle, RobotStatus status) {
        return robotRepository.save(Standard.builder()
                .name(name)
                .lifecycle(lifecycle)
                .status(status)
                .battery(battery)
                .maxSpeedKm(15f)
                .maxWeight(maxWeight)
                .cargoSpaceLiters(20.0)
                .location(location)
                .fleet(fleet)
                .build());
    }

    private Parcel saveParcel(
            String code, float weight, float oneWayKm, boolean needsRefrigeration,
            boolean isUrgent, LocalDateTime createdAt) {
        return parcelRepository.save(Parcel.builder()
                .trackingCode(code + "-" + UUID.randomUUID().toString().substring(0, 6))
                .pickupCode("123456")
                .size(Size.M)
                .weight(weight)
                .needsRefrigeration(needsRefrigeration)
                .isUrgent(isUrgent)
                .createdAt(createdAt)
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Ward 3")
                .pickupLocation(pickup)
                .status(ParcelStatus.CREATED)
                .fleet(fleet)
                .deliveryCost(DeliveryCost.builder().distanceKm(oneWayKm).build())
                .build());
    }

    private static Location locationAtKm(double km) {
        return new Location(BASE_LAT + km * LAT_DEGREE_PER_KM, BASE_LON);
    }
}
