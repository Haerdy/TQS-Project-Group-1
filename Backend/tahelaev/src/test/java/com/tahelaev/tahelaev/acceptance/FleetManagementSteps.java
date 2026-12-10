package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Glue for features/us03_fleet_management.feature (US03).
 * Each scenario creates its own hospitals with unique names, so no cleanup is needed.
 */
public class FleetManagementSteps {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private RobotRepository robotRepository;

    private final Map<String, Fleet> fleets = new HashMap<>();
    private final Map<String, Robot> robotsByName = new HashMap<>();
    private Fleet currentFleet;
    private ResultActions response;

    @Given("I am logged in as the System Admin of {string}")
    public void iAmLoggedInAsTheSystemAdminOf(String hospital) {
        currentFleet = getOrCreateFleet(hospital);
    }

    @When("I register a robot with name {string}, model {string}, type {string} and payload capacity {double} kg")
    public void iRegisterARobot(String name, String model, String type, double capacity) throws Exception {
        response = mockMvc.perform(post("/api/robots")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "%s", "model": "%s", "fleetId": "%s", "robotType": "%s", "maxWeight": %s}
                        """.formatted(name, model, currentFleet.getId(), type, capacity)));
    }

    @Then("{string} appears in the fleet list with lifecycle state {string}")
    public void appearsInTheFleetListWithLifecycleState(String name, String lifecycle) throws Exception {
        response.andExpect(status().isCreated());
        mockMvc.perform(get("/api/robots/fleet/{fleetId}", currentFleet.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value(name))
                .andExpect(jsonPath("$[0].lifecycle").value(toEnumName(lifecycle)));
    }

    @And("its operational status is {string} and its battery level is {int} %")
    public void itsOperationalStatusAndBatteryLevelAre(String statusName, int battery) throws Exception {
        mockMvc.perform(get("/api/robots/fleet/{fleetId}", currentFleet.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value(toEnumName(statusName)))
                .andExpect(jsonPath("$[0].battery").value((double) battery));
    }

    @When("I register a robot with payload capacity {double} kg")
    public void iRegisterARobotWithPayloadCapacity(double capacity) throws Exception {
        iRegisterARobot("R-CAP", "MedBot S1", "Standard", capacity);
    }

    @Then("the robot is created")
    public void theRobotIsCreated() throws Exception {
        response.andExpect(status().isCreated());
    }

    @Then("the robot is rejected with {string}")
    public void theRobotIsRejectedWith(String message) throws Exception {
        response.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(message));
    }

    @Given("{string} has a robot named {string}")
    public void hospitalHasARobotNamed(String hospital, String name) {
        Fleet fleet = getOrCreateFleet(hospital);
        Robot saved = saveRobot(fleet, name, "STANDARD", RobotLifecycle.ACTIVE, RobotStatus.IDLE);
        robotsByName.put(hospital + ":" + name, saved);
        robotsByName.put(name, saved);
    }

    @When("the System Admin of {string} registers a robot named {string}")
    public void systemAdminOfHospitalRegistersARobotNamed(String hospital, String name) throws Exception {
        Fleet fleet = getOrCreateFleet(hospital);
        response = mockMvc.perform(post("/api/robots")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "%s", "model": "MedBot S1", "fleetId": "%s", "robotType": "STANDARD", "maxWeight": 10.0}
                        """.formatted(name, fleet.getId())));
    }

    @Then("the robot is created for {string}")
    public void theRobotIsCreatedFor(String hospital) throws Exception {
        Fleet fleet = getOrCreateFleet(hospital);
        response.andExpect(status().isCreated())
                .andExpect(jsonPath("$.fleetId").value(fleet.getId().toString()));
    }

    @And("registering a second {string} in {string} is rejected")
    public void registeringASecondInHospitalIsRejected(String name, String hospital) throws Exception {
        Fleet fleet = getOrCreateFleet(hospital);
        mockMvc.perform(post("/api/robots")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "%s", "model": "MedBot S1", "fleetId": "%s", "robotType": "STANDARD", "maxWeight": 10.0}
                                """.formatted(name, fleet.getId())))
                .andExpect(status().isBadRequest());
    }

    @Given("robot {string} has operational status {string}")
    public void robotHasOperationalStatus(String name, String statusName) {
        Robot saved = saveRobot(currentFleet, name, "STANDARD", RobotLifecycle.ACTIVE, RobotStatus.valueOf(toEnumName(statusName)));
        robotsByName.put(name, saved);
    }

    @When("I send an update that sets its operational status to {string}")
    public void iSendAnUpdateSettingOperationalStatus(String statusName) throws Exception {
        Robot robot = robotsByName.values().iterator().next();
        response = mockMvc.perform(put("/api/robots/fleet/{fleetId}/{robotId}", currentFleet.getId(), robot.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"status": "%s"}
                        """.formatted(toEnumName(statusName))));
    }

    @Then("the request is rejected with status {int}")
    public void theRequestIsRejectedWithStatus(int expectedStatus) throws Exception {
        response.andExpect(status().is(expectedStatus));
    }

    @And("{string} is still {string}")
    public void robotIsStill(String name, String expectedStatus) {
        Robot stored = robotRepository.findById(robotsByName.get(name).getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(RobotStatus.valueOf(toEnumName(expectedStatus)));
    }

    @Given("the fleet has {string} \\({word}, {word}), {string} \\({word}, {word}) and {string} \\({word}, {word})")
    public void theFleetHasThreeRobots(
            String n1, String t1, String s1,
            String n2, String t2, String s2,
            String n3, String t3, String s3) {
        robotsByName.put(n1, saveRobot(currentFleet, n1, t1, RobotLifecycle.ACTIVE, RobotStatus.valueOf(toEnumName(s1))));
        robotsByName.put(n2, saveRobot(currentFleet, n2, t2, RobotLifecycle.ACTIVE, RobotStatus.valueOf(toEnumName(s2))));
        robotsByName.put(n3, saveRobot(currentFleet, n3, t3, RobotLifecycle.ACTIVE, RobotStatus.valueOf(toEnumName(s3))));
    }

    @When("I filter by type {string} and status {string}")
    public void iFilterByTypeAndStatus(String type, String statusName) throws Exception {
        response = mockMvc.perform(get("/api/robots/fleet/{fleetId}", currentFleet.getId())
                .param("type", type)
                .param("status", toEnumName(statusName)));
    }

    @Then("the list shows only {string}")
    public void theListShowsOnly(String name) throws Exception {
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value(name));
    }

    @Given("robot {string} is {string} and robot {string} is {string}")
    public void twoRobotsWithLifecycles(String n1, String l1, String n2, String l2) {
        RobotLifecycle lc1 = RobotLifecycle.valueOf(toEnumName(l1));
        RobotLifecycle lc2 = RobotLifecycle.valueOf(toEnumName(l2));
        robotsByName.put(n1, saveRobot(currentFleet, n1, "STANDARD", lc1, lc1 == RobotLifecycle.ACTIVE ? RobotStatus.IDLE : RobotStatus.OFFLINE));
        robotsByName.put(n2, saveRobot(currentFleet, n2, "STANDARD", lc2, lc2 == RobotLifecycle.ACTIVE ? RobotStatus.IDLE : RobotStatus.OFFLINE));
    }

    @When("I delete {string}")
    public void iDeleteRobot(String name) throws Exception {
        Robot robot = robotsByName.get(name);
        response = mockMvc.perform(delete("/api/robots/fleet/{fleetId}/{robotId}", currentFleet.getId(), robot.getId()));
    }

    @Then("it no longer appears in the fleet list")
    public void itNoLongerAppearsInTheFleetList() throws Exception {
        response.andExpect(status().isNoContent());
        mockMvc.perform(get("/api/robots/fleet/{fleetId}", currentFleet.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @And("deleting {string} is rejected with {string}")
    public void deletingIsRejectedWith(String name, String message) throws Exception {
        Robot robot = robotsByName.get(name);
        mockMvc.perform(delete("/api/robots/fleet/{fleetId}/{robotId}", currentFleet.getId(), robot.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(message));
    }

    @When("I request robot {string} from {string}")
    public void iRequestRobotFromHospital(String name, String hospital) throws Exception {
        Fleet callerFleet = getOrCreateFleet(hospital);
        Robot robot = robotsByName.get(name);
        response = mockMvc.perform(get("/api/robots/fleet/{fleetId}/{robotId}", callerFleet.getId(), robot.getId()));
        // Also verify tenant-scoped mutation endpoints return 404 (BR10)
        mockMvc.perform(patch("/api/robots/fleet/{fleetId}/{robotId}/lifecycle", callerFleet.getId(), robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycle\": \"OUT_OF_SERVICE\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/pause", callerFleet.getId(), robot.getId()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/robots/fleet/{fleetId}/{robotId}/resume", callerFleet.getId(), robot.getId()))
                .andExpect(status().isNotFound());
    }

    private Fleet getOrCreateFleet(String hospital) {
        return fleets.computeIfAbsent(hospital, name ->
                fleetRepository.save(Fleet.builder()
                        .fleetName(name + " " + UUID.randomUUID())
                        .build()));
    }

    private Robot saveRobot(Fleet fleet, String name, String type, RobotLifecycle lifecycle, RobotStatus status) {
        if ("REFRIGERATED".equalsIgnoreCase(type)) {
            return robotRepository.save(Refrigerated.builder()
                    .name(name).model("MedBot M2").fleet(fleet)
                    .lifecycle(lifecycle).status(status)
                    .battery(100f).mileageKm(0f).maxSpeedKm(18f).maxWeight(10f).curWeight(0f).cargoSpaceLiters(35.0)
                    .minTempC(2f).maxTempC(8f).targetTempC(4f).currentTempC(4f)
                    .build());
        }
        return robotRepository.save(Standard.builder()
                .name(name).model("MedBot S1").fleet(fleet)
                .lifecycle(lifecycle).status(status)
                .battery(100f).mileageKm(0f).maxSpeedKm(20f).maxWeight(10f).curWeight(0f).cargoSpaceLiters(40.0)
                .build());
    }

    private static String toEnumName(String label) {
        return label.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
    }
}
