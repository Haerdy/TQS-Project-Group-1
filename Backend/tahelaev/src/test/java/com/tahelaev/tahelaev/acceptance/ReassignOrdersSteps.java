package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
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
import com.tahelaev.tahelaev.service.DispatchService;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Glue for features/us10_reassign_orders.feature (US10, Jira TG-17).
 */
public class ReassignOrdersSteps {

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
    private DispatchService dispatchService;

    private Fleet fleet;
    private SystemAdmin systemAdmin;
    private final Map<String, Robot> robots = new HashMap<>();
    private final Map<String, Parcel> parcels = new HashMap<>();
    private ResultActions lastResponse;

    @Given("a hospital fleet {string} with a System Admin for US10")
    public void aHospitalFleetWithSystemAdmin(String hospital) {
        String suffix = UUID.randomUUID().toString();
        SystemAdmin newAdmin = SystemAdmin.builder()
                .name("System Admin")
                .email("admin-" + suffix + "@alfa.test")
                .password("secret")
                .build();
        fleet = fleetRepository.save(Fleet.builder()
                .fleetName(hospital + " " + suffix)
                .systemAdmin(newAdmin)
                .build());
        systemAdmin = fleet.getSystemAdmin();
        systemAdmin.setFleet(fleet);
        systemAdmin = systemAdminRepository.save(systemAdmin);
        robots.clear();
        parcels.clear();
    }

    @Given("order {string} with priority {string} created at {string} is assigned to robot {string}")
    public void orderWithPriorityCreatedAtIsAssignedToRobot(
            String orderCode, String priority, String time, String robotName) {
        LocalDateTime createdAt = LocalDateTime.of(LocalDate.now(), LocalTime.parse(time));
        boolean urgent = "Urgent".equalsIgnoreCase(priority);

        Standard robot = saveRobot(robotName, 80.0f, RobotLifecycle.ACTIVE, RobotStatus.EN_ROUTE);
        Parcel parcel = parcelRepository.save(Parcel.builder()
                .trackingCode(orderCode + "-" + UUID.randomUUID().toString().substring(0, 6))
                .pickupCode("123456")
                .size(Size.M)
                .weight(2.0f)
                .isUrgent(urgent)
                .createdAt(createdAt)
                .pickupAddress("Pharmacy")
                .deliveryAddress("Ward 3")
                .status(ParcelStatus.ASSIGNED)
                .fleet(fleet)
                .robot(robot)
                .deliveryCost(DeliveryCost.builder().distanceKm(1.0f).build())
                .build());

        robot.setCurrentParcel(parcel);
        robot.setCurWeight(parcel.getWeight());
        robotRepository.save(robot);

        robots.put(robotName, robot);
        parcels.put(orderCode, parcel);
    }

    @Given("order {string} is {string} on robot {string}")
    public void orderIsStatusOnRobot(String orderCode, String statusName, String robotName) {
        ParcelStatus status = ParcelStatus.valueOf(statusName);
        Standard robot = saveRobot(robotName, 80.0f, RobotLifecycle.ACTIVE, RobotStatus.EN_ROUTE);
        Parcel parcel = parcelRepository.save(Parcel.builder()
                .trackingCode(orderCode + "-" + UUID.randomUUID().toString().substring(0, 6))
                .pickupCode("123456")
                .size(Size.M)
                .weight(2.0f)
                .isUrgent(false)
                .createdAt(LocalDateTime.now())
                .pickupAddress("Pharmacy")
                .deliveryAddress("Ward 3")
                .status(status)
                .fleet(fleet)
                .robot(robot)
                .deliveryCost(DeliveryCost.builder().distanceKm(1.0f).build())
                .build());

        robot.setCurrentParcel(parcel);
        robot.setCurWeight(parcel.getWeight());
        robotRepository.save(robot);

        robots.put(robotName, robot);
        parcels.put(orderCode, parcel);
    }

    @And("eligible robot {string} is available in the fleet")
    public void eligibleRobotIsAvailableInTheFleet(String robotName) {
        robots.put(robotName, saveRobot(robotName, 90.0f, RobotLifecycle.ACTIVE, RobotStatus.IDLE));
    }

    @And("robot {string} has {int} % battery")
    public void robotHasBattery(String robotName, int battery) {
        robots.put(robotName, saveRobot(robotName, (float) battery, RobotLifecycle.ACTIVE, RobotStatus.IDLE));
    }

    @Given("waiting orders {string} Normal at {string} and {string} Normal at {string} exist")
    public void waitingOrdersExist(String c1, String t1, String c2, String t2) {
        parcels.put(c1, saveWaitingParcel(c1, false, LocalDateTime.of(LocalDate.now(), LocalTime.parse(t1))));
        parcels.put(c2, saveWaitingParcel(c2, false, LocalDateTime.of(LocalDate.now(), LocalTime.parse(t2))));
    }

    @When("robot {string} malfunctions")
    public void robotMalfunctions(String robotName) throws Exception {
        Robot robot = robots.get(robotName);
        lastResponse = mockMvc.perform(post("/api/robots/{id}/malfunction", robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Robot malfunction during delivery\"}"))
                .andExpect(status().isOk());
    }

    @When("I manually reassign {string} to {string} with the note {string}")
    public void iManuallyReassignWithNote(String orderCode, String targetRobotName, String note) throws Exception {
        Parcel parcel = parcels.get(orderCode);
        Robot target = robots.get(targetRobotName);
        String payload = String.format(
                "{\"newRobotId\":\"%s\",\"note\":\"%s\",\"systemAdminId\":\"%s\"}",
                target.getId(), note, systemAdmin.getId());
        lastResponse = mockMvc.perform(post("/api/parcels/{id}/reassign", parcel.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload));
    }

    @When("I change waiting order {string} to {string}")
    public void iChangeWaitingOrderPriority(String orderCode, String priority) throws Exception {
        Parcel parcel = parcels.get(orderCode);
        boolean urgent = "Urgent".equalsIgnoreCase(priority);
        String payload = String.format("{\"urgent\":%s}", urgent);
        mockMvc.perform(patch("/api/parcels/{id}/priority", parcel.getId())
                        .param("systemAdminId", systemAdmin.getId().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk());
    }

    @And("an eligible robot {string} becomes available for waiting orders")
    public void anEligibleRobotBecomesAvailableForWaitingOrders(String robotName) {
        robots.put(robotName, saveRobot(robotName, 90.0f, RobotLifecycle.ACTIVE, RobotStatus.IDLE));
        dispatchService.processWaitingOrders(fleet.getId());
    }

    @Then("order {string} keeps priority {string} and its original creation time {string}")
    public void orderKeepsPriorityAndOriginalCreationTime(String orderCode, String priority, String time) {
        Parcel persisted = parcelRepository.findById(parcels.get(orderCode).getId()).orElseThrow();
        assertThat(persisted.isUrgent()).isEqualTo("Urgent".equalsIgnoreCase(priority));
        assertThat(persisted.getCreatedAt().toLocalTime()).isEqualTo(LocalTime.parse(time));
    }

    @Then("order {string} is reassigned to robot {string}")
    @And("order {string} is assigned to robot {string}")
    public void orderIsAssignedToRobot(String orderCode, String robotName) {
        Parcel persisted = parcelRepository.findById(parcels.get(orderCode).getId()).orElseThrow();
        Robot expected = robots.get(robotName);
        assertThat(persisted.getStatus()).isEqualTo(ParcelStatus.ASSIGNED);
        assertThat(persisted.getRobot()).isNotNull();
        assertThat(persisted.getRobot().getId()).isEqualTo(expected.getId());
    }

    @Then("order {string} becomes {string} with reason {string}")
    public void orderBecomesWithReason(String orderCode, String expectedStatus, String expectedReason) {
        Parcel persisted = parcelRepository.findById(parcels.get(orderCode).getId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(ParcelStatus.valueOf(expectedStatus));
        assertThat(persisted.getFailureReason()).isEqualTo(expectedReason);
    }

    @And("the System Admin sees a {string} alert for robot {string}")
    public void theSystemAdminSeesAlertForRobot(String prefix, String robotName) {
        Robot robot = robots.get(robotName);
        List<Alert> alerts = alertRepository.findByFleetId(fleet.getId());
        assertThat(alerts).anySatisfy(alert -> {
            assertThat(alert.getType()).isEqualTo(AlertType.ROBOT_FAILURE);
            assertThat(alert.getRobot()).isNotNull();
            assertThat(alert.getRobot().getId()).isEqualTo(robot.getId());
            assertThat(alert.getMessage()).contains(prefix);
        });
    }

    @Then("order {string} is assigned to robot {string} and {string} becomes {string}")
    public void orderIsAssignedAndPreviousRobotBecomes(
            String orderCode, String newRobotName, String prevRobotName, String expectedStatus) {
        orderIsAssignedToRobot(orderCode, newRobotName);
        Robot prev = robotRepository.findById(robots.get(prevRobotName).getId()).orElseThrow();
        assertThat(prev.getStatus()).isEqualTo(RobotStatus.valueOf(expectedStatus));
        assertThat(prev.getCurrentParcel()).isNull();
    }

    @And("the override is logged with my user, a timestamp and the note {string}")
    public void theOverrideIsLogged(String expectedNote) throws Exception {
        Parcel order = parcels.values().iterator().next();
        mockMvc.perform(get("/api/parcels/{id}/reassignments", order.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].performedById").value(systemAdmin.getId().toString()))
                .andExpect(jsonPath("$[0].createdAt").value(notNullValue()))
                .andExpect(jsonPath("$[0].note").value(expectedNote));
    }

    @Then("the reassignment is refused with {string}")
    public void theReassignmentIsRefusedWith(String expectedMessage) throws Exception {
        lastResponse
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(expectedMessage));
    }

    @Then("order {string} is assigned to robot {string} while {string} remains {string}")
    public void orderAssignedWhileOtherRemains(
            String assignedCode, String robotName, String waitingCode, String waitingStatus) {
        orderIsAssignedToRobot(assignedCode, robotName);
        Parcel waiting = parcelRepository.findById(parcels.get(waitingCode).getId()).orElseThrow();
        assertThat(waiting.getStatus()).isEqualTo(ParcelStatus.valueOf(waitingStatus));
    }

    private Standard saveRobot(String name, float battery, RobotLifecycle lifecycle, RobotStatus status) {
        return robotRepository.save(Standard.builder()
                .name(name)
                .lifecycle(lifecycle)
                .status(status)
                .battery(battery)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .curWeight(0.0f)
                .cargoSpaceLiters(40.0)
                .fleet(fleet)
                .build());
    }

    private Parcel saveWaitingParcel(String code, boolean urgent, LocalDateTime createdAt) {
        return parcelRepository.save(Parcel.builder()
                .trackingCode(code + "-" + UUID.randomUUID().toString().substring(0, 6))
                .pickupCode("123456")
                .size(Size.M)
                .weight(2.0f)
                .isUrgent(urgent)
                .createdAt(createdAt)
                .pickupAddress("Pharmacy")
                .deliveryAddress("Ward 3")
                .status(ParcelStatus.CREATED)
                .fleet(fleet)
                .deliveryCost(DeliveryCost.builder().distanceKm(1.0f).build())
                .build());
    }
}
