package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.MalfunctionEventDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.SimulationStatusDto;
import com.tahelaev.tahelaev.dto.SimulationTickResultDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.service.RobotService;
import com.tahelaev.tahelaev.service.SimulationService;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Glue for features/us05_robot_simulation.feature (US05).
 */
public class RobotSimulationSteps {

    private static final double PHARMACY_LAT = 40.6300;
    private static final double PHARMACY_LON = -8.6500;
    private static final double WARD3_LAT = 40.6480;
    private static final double WARD3_LON = -8.6500;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private SimulationService simulationService;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private RobotRepository robotRepository;
    @Autowired
    private ParcelRepository parcelRepository;
    @Autowired
    private AlertRepository alertRepository;

    private Fleet fleet;
    private final Map<String, Robot> robots = new HashMap<>();
    private final Map<UUID, RobotStatus> parkedPreExistingStatuses = new HashMap<>();
    private RobotDto firstTickRobot;
    private Location positionBeforeMalfunction;
    private Location initialOutOfServiceLocation;
    private float lastReportedTempC;
    private long configuredSeed;
    private Robot runRobot1;
    private Robot runRobot2;
    private SimulationTickResultDto run1Result;
    private SimulationTickResultDto run2Result;
    private List<MalfunctionEventDto> run1Malfunctions;
    private List<MalfunctionEventDto> run2Malfunctions;

    @Before("@US05")
    public void beforeSimulationScenario() {
        simulationService.stop();
        simulationService.reset(42L, 0.0);
        parkedPreExistingStatuses.clear();
        for (Robot existing : robotRepository.findAll()) {
            if (existing.getStatus() != RobotStatus.OFFLINE) {
                parkedPreExistingStatuses.put(existing.getId(), existing.getStatus());
                existing.setStatus(RobotStatus.OFFLINE);
                robotRepository.save(existing);
            }
        }
        robots.clear();
        firstTickRobot = null;
        positionBeforeMalfunction = null;
        initialOutOfServiceLocation = null;
        run1Result = null;
        run2Result = null;
        run1Malfunctions = null;
        run2Malfunctions = null;
    }

    @After("@US05")
    public void afterSimulationScenario() {
        // Always stop the simulation so the 2s @Scheduled tick cannot affect subsequent tests
        simulationService.stop();
        simulationService.reset(42L, SimulationService.DEFAULT_MALFUNCTION_PROBABILITY);
        for (Map.Entry<UUID, RobotStatus> entry : parkedPreExistingStatuses.entrySet()) {
            robotRepository.findById(entry.getKey()).ifPresent(r -> {
                r.setStatus(entry.getValue());
                robotRepository.save(r);
            });
        }
        parkedPreExistingStatuses.clear();
    }

    @Given("a hospital fleet {string} exists for simulation")
    public void aHospitalFleetExistsForSimulation(String hospital) {
        fleet = fleetRepository.save(Fleet.builder()
                .fleetName(hospital + " " + UUID.randomUUID())
                .build());
    }

    @Given("simulation robot {string} is {string} and assigned order {string} from {string} to {string} \\({double} km)")
    public void simulationRobotAssignedOrder(
            String robotName, String lifecycleLabel, String orderCode, String origin, String destination, double distanceKm) {
        RobotLifecycle lifecycle = RobotLifecycle.valueOf(toEnumName(lifecycleLabel));
        Robot robot = saveStandardRobot(robotName, 80.0f, lifecycle, RobotStatus.IDLE,
                new Location(PHARMACY_LAT, PHARMACY_LON));

        Parcel parcel = parcelRepository.save(Parcel.builder()
                .trackingCode(orderCode + "-" + UUID.randomUUID().toString().substring(0, 6))
                .pickupCode("123456")
                .size(Size.M)
                .weight(1.0f)
                .needsRefrigeration(false)
                .isUrgent(false)
                .createdAt(LocalDateTime.now())
                .pickupAddress(origin)
                .deliveryAddress(destination)
                .pickupLocation(new Location(PHARMACY_LAT, PHARMACY_LON))
                .status(ParcelStatus.ASSIGNED)
                .fleet(fleet)
                .robot(robot)
                .deliveryCost(DeliveryCost.builder().distanceKm((float) distanceKm).build())
                .build());

        robot.setCurrentParcel(parcel);
        robotRepository.save(robot);
        robots.put(robotName, robot);
    }

    @When("the simulation runs along the planned route for {string}")
    public void theSimulationRunsAlongThePlannedRouteFor(String robotName) throws Exception {
        Robot robot = robots.get(robotName);

        // Start via REST endpoint, verify tick interval <= 2s, then immediately stop to advance deterministically
        mockMvc.perform(post("/api/simulation/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seed\": 42, \"malfunctionProbabilityPerTick\": 0.0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running").value(true));

        mockMvc.perform(post("/api/simulation/stop"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running").value(false));

        mockMvc.perform(post("/api/simulation/robots/{robotId}/route", robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "origin": {"latitude": %s, "longitude": %s},
                                  "destination": {"latitude": %s, "longitude": %s},
                                  "totalDistanceKm": 2.0
                                }
                                """.formatted(PHARMACY_LAT, PHARMACY_LON, WARD3_LAT, WARD3_LON)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EN_ROUTE"));

        SimulationTickResultDto tick1 = simulationService.tick();
        firstTickRobot = tick1.getRobots().stream()
                .filter(r -> r.getId().equals(robot.getId()))
                .findFirst()
                .orElseThrow();
    }

    @Then("simulated robot {string} reports status {string} and a new position at least every 2 seconds")
    public void simulatedRobotReportsStatusAndNewPosition(String robotName, String expectedStatus) throws Exception {
        SimulationStatusDto statusDto = simulationService.getStatus();
        assertThat(statusDto.getTickIntervalMs()).isLessThanOrEqualTo(2000L);
        assertThat(firstTickRobot.getStatus()).isEqualTo(RobotStatus.valueOf(toEnumName(expectedStatus)));
        assertThat(firstTickRobot.getLocation().getLatitude()).isGreaterThan(PHARMACY_LAT);
        assertThat(firstTickRobot.getLocation().getLatitude()).isLessThan(WARD3_LAT);

        mockMvc.perform(get("/api/simulation/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tickIntervalMs").value(2000));
    }

    @And("simulated robot {string} reaches {string} along the planned route")
    public void simulatedRobotReachesDestination(String robotName, String destinationName) throws Exception {
        Robot robot = robots.get(robotName);

        // 2.0 km at 0.25 km/tick = 8 ticks total (7 remaining)
        mockMvc.perform(post("/api/simulation/tick").param("count", "7"))
                .andExpect(status().isOk());

        Robot arrived = robotRepository.findById(robot.getId()).orElseThrow();
        assertThat(arrived.getLocation().getLatitude()).isCloseTo(WARD3_LAT, within(1e-6));
        assertThat(arrived.getLocation().getLongitude()).isCloseTo(WARD3_LON, within(1e-6));
        assertThat(arrived.getMileageKm()).isCloseTo(2.0f, within(0.01f));
        assertThat(arrived.getStatus()).isEqualTo(RobotStatus.IDLE);
    }

    @Given("simulation robot {string} has {int} % battery")
    public void simulationRobotHasBattery(String robotName, int battery) {
        Robot robot = saveStandardRobot(robotName, (float) battery, RobotLifecycle.ACTIVE, RobotStatus.IDLE,
                new Location(PHARMACY_LAT, PHARMACY_LON));
        robots.put(robotName, robot);
    }

    @When("simulated robot {string} travels {double} km in simulation")
    public void simulatedRobotTravelsKm(String robotName, double distanceKm) throws Exception {
        Robot robot = robots.get(robotName);
        simulationService.reset(42L, 0.0);

        mockMvc.perform(post("/api/simulation/robots/{robotId}/route", robot.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "origin": {"latitude": %s, "longitude": %s},
                                  "destination": {"latitude": %s, "longitude": %s},
                                  "totalDistanceKm": %s
                                }
                                """.formatted(PHARMACY_LAT, PHARMACY_LON, WARD3_LAT, WARD3_LON, distanceKm)))
                .andExpect(status().isOk());

        int ticks = (int) Math.ceil(distanceKm / SimulationService.DEFAULT_DISTANCE_STEP_KM);
        mockMvc.perform(post("/api/simulation/tick").param("count", String.valueOf(ticks)))
                .andExpect(status().isOk());
    }

    @Then("simulated robot {string} has battery level below {int} %")
    public void simulatedRobotHasBatteryBelow(String robotName, int initialBattery) {
        Robot updated = robotRepository.findById(robots.get(robotName).getId()).orElseThrow();
        assertThat(updated.getBattery()).isLessThan((float) initialBattery);
        assertThat(updated.getBattery()).isCloseTo(70.0f, within(0.01f));
    }

    @Given("simulation robot {string} is {string} with {int} % battery")
    public void simulationRobotIsStatusWithBattery(String robotName, String statusLabel, int battery) {
        RobotStatus status = RobotStatus.valueOf(toEnumName(statusLabel));
        Robot robot = saveStandardRobot(robotName, (float) battery, RobotLifecycle.ACTIVE, status,
                new Location(PHARMACY_LAT, PHARMACY_LON));
        robots.put(robotName, robot);
    }

    @When("the next simulation tick runs")
    public void theNextSimulationTickRuns() throws Exception {
        simulationService.reset(42L, 0.0);
        mockMvc.perform(post("/api/simulation/tick").param("count", "1"))
                .andExpect(status().isOk());
    }

    @Then("simulated robot {string} reports status {string}")
    public void simulatedRobotReportsStatus(String robotName, String expectedStatus) {
        Robot updated = robotRepository.findById(robots.get(robotName).getId()).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(RobotStatus.valueOf(toEnumName(expectedStatus)));
    }

    @And("when simulated robot {string} charges to 100 % it reports status {string}")
    public void whenSimulatedRobotChargesTo100ItReportsStatus(String robotName, String expectedStatus) throws Exception {
        // From 19% at +10%/tick takes 9 ticks to reach 100%
        mockMvc.perform(post("/api/simulation/tick").param("count", "9"))
                .andExpect(status().isOk());

        Robot charged = robotRepository.findById(robots.get(robotName).getId()).orElseThrow();
        assertThat(charged.getBattery()).isCloseTo(100.0f, within(0.01f));
        assertThat(charged.getStatus()).isEqualTo(RobotStatus.valueOf(toEnumName(expectedStatus)));
    }

    @Given("simulated refrigerated robot {string} is carrying order {string}")
    public void simulatedRefrigeratedRobotIsCarryingOrder(String robotName, String orderCode) {
        Refrigerated robot = robotRepository.save(Refrigerated.builder()
                .name(robotName)
                .model("MedBot Cold")
                .fleet(fleet)
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .battery(85.0f)
                .mileageKm(0.0f)
                .maxSpeedKm(18.0f)
                .maxWeight(10.0f)
                .curWeight(1.0f)
                .cargoSpaceLiters(35.0)
                .location(new Location(PHARMACY_LAT, PHARMACY_LON))
                .minTempC(2.0f)
                .maxTempC(8.0f)
                .targetTempC(4.0f)
                .currentTempC(4.0f)
                .build());
        robots.put(robotName, robot);
    }

    @When("the simulator reports an internal temperature of {double} °C for {string}")
    public void theSimulatorReportsInternalTemperature(double tempC, String robotName) {
        Robot robot = robots.get(robotName);
        lastReportedTempC = (float) tempC;
        RobotDto updated = simulationService.reportSimulatedTemperature(robot.getId(), lastReportedTempC);
        assertThat(updated.getCurrentTempC()).isCloseTo(lastReportedTempC, within(0.01f));
    }

    @Then("the simulated temperature reading for {string} is marked {string}")
    public void theSimulatedTemperatureReadingIsMarked(String robotName, String expectedState) {
        boolean inSafeRange = RobotService.isTemperatureInSafeRange(lastReportedTempC);
        List<Alert> tempAlerts = alertRepository.findByFleetId(fleet.getId()).stream()
                .filter(a -> a.getType() == AlertType.TEMP_OUT_OF_RANGE)
                .toList();

        if ("out of range".equalsIgnoreCase(expectedState)) {
            assertThat(inSafeRange).isFalse();
            assertThat(tempAlerts).isNotEmpty();
        } else {
            assertThat(inSafeRange).isTrue();
            assertThat(tempAlerts).isEmpty();
        }
    }

    @Given("simulation robot {string} is {string}")
    public void simulationRobotIsInState(String robotName, String stateLabel) {
        String enumName = toEnumName(stateLabel);
        if ("OUT_OF_SERVICE".equals(enumName)) {
            initialOutOfServiceLocation = new Location(40.6310, -8.6510);
            Robot robot = saveStandardRobot(robotName, 80.0f, RobotLifecycle.OUT_OF_SERVICE, RobotStatus.OFFLINE,
                    new Location(initialOutOfServiceLocation.getLatitude(), initialOutOfServiceLocation.getLongitude()));
            robots.put(robotName, robot);
        } else {
            RobotStatus status = RobotStatus.valueOf(enumName);
            Robot robot = saveStandardRobot(robotName, 75.0f, RobotLifecycle.ACTIVE, status,
                    new Location(PHARMACY_LAT, PHARMACY_LON));
            robots.put(robotName, robot);
        }
    }

    @When("the simulator injects a malfunction on {string}")
    public void theSimulatorInjectsAMalfunctionOn(String robotName) throws Exception {
        Robot robot = robots.get(robotName);
        simulationService.reset(42L, 0.0);
        positionBeforeMalfunction = new Location(robot.getLocation().getLatitude(), robot.getLocation().getLongitude());

        mockMvc.perform(post("/api/simulation/robots/{robotId}/malfunction", robot.getId())
                        .param("reason", "Motor stall"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.robotId").value(robot.getId().toString()))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Then("simulated robot {string} reports status {string} and its position stops changing")
    public void simulatedRobotReportsOfflineAndStopsMoving(String robotName, String expectedStatus) throws Exception {
        Robot robot = robots.get(robotName);

        mockMvc.perform(post("/api/simulation/tick").param("count", "3"))
                .andExpect(status().isOk());

        Robot afterTicks = robotRepository.findById(robot.getId()).orElseThrow();
        assertThat(afterTicks.getStatus()).isEqualTo(RobotStatus.valueOf(toEnumName(expectedStatus)));
        assertThat(afterTicks.getLocation().getLatitude()).isCloseTo(positionBeforeMalfunction.getLatitude(), within(1e-6));
        assertThat(afterTicks.getLocation().getLongitude()).isCloseTo(positionBeforeMalfunction.getLongitude(), within(1e-6));
    }

    @And("a simulation malfunction event with a timestamp is recorded for {string}")
    public void aSimulationMalfunctionEventWithTimestampIsRecorded(String robotName) {
        Robot robot = robots.get(robotName);
        List<MalfunctionEventDto> history = simulationService.getMalfunctionHistory();
        assertThat(history).anySatisfy(event -> {
            assertThat(event.getRobotId()).isEqualTo(robot.getId());
            assertThat(event.getRobotName()).isEqualTo(robotName);
            assertThat(event.getTimestamp()).isNotNull();
        });
    }

    @When("the simulation advances {int} ticks")
    public void theSimulationAdvancesTicks(int count) throws Exception {
        simulationService.reset(42L, 0.0);
        mockMvc.perform(post("/api/simulation/tick").param("count", String.valueOf(count)))
                .andExpect(status().isOk());
    }

    @Then("simulated robot {string} reports status {string} and does not move")
    public void simulatedRobotReportsStatusAndDoesNotMove(String robotName, String expectedStatus) {
        Robot updated = robotRepository.findById(robots.get(robotName).getId()).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(RobotStatus.valueOf(toEnumName(expectedStatus)));
        assertThat(updated.getLocation().getLatitude()).isCloseTo(initialOutOfServiceLocation.getLatitude(), within(1e-6));
        assertThat(updated.getLocation().getLongitude()).isCloseTo(initialOutOfServiceLocation.getLongitude(), within(1e-6));
        assertThat(updated.getBattery()).isCloseTo(80.0f, within(0.01f));
    }

    @Given("the simulation is prepared for two runs with seed {long} and the same fleet")
    public void theSimulationIsPreparedForTwoRunsWithSeed(long seed) {
        this.configuredSeed = seed;
        runRobot1 = saveStandardRobot("R-DET-1", 95.0f, RobotLifecycle.ACTIVE, RobotStatus.EN_ROUTE,
                new Location(40.6300, -8.6500));
        runRobot2 = robotRepository.save(Refrigerated.builder()
                .name("R-DET-2")
                .model("MedBot Cold")
                .fleet(fleet)
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .battery(90.0f)
                .mileageKm(0.0f)
                .maxSpeedKm(18.0f)
                .maxWeight(8.0f)
                .curWeight(0.0f)
                .cargoSpaceLiters(35.0)
                .location(new Location(40.6310, -8.6510))
                .minTempC(2.0f)
                .maxTempC(8.0f)
                .targetTempC(4.0f)
                .currentTempC(4.0f)
                .build());
    }

    @When("both simulation runs advance {int} ticks")
    public void bothSimulationRunsAdvanceTicks(int ticks) {
        // Run 1
        simulationService.reset(configuredSeed, 0.02);
        run1Result = simulationService.advanceTicks(ticks);
        run1Malfunctions = simulationService.getMalfunctionHistory();

        // Restore identical initial fleet state before Run 2
        Robot r1 = robotRepository.findById(runRobot1.getId()).orElseThrow();
        r1.setStatus(RobotStatus.EN_ROUTE);
        r1.setBattery(95.0f);
        r1.setMileageKm(0.0f);
        r1.setLocation(new Location(40.6300, -8.6500));
        robotRepository.save(r1);

        Refrigerated r2 = (Refrigerated) robotRepository.findById(runRobot2.getId()).orElseThrow();
        r2.setStatus(RobotStatus.EN_ROUTE);
        r2.setBattery(90.0f);
        r2.setMileageKm(0.0f);
        r2.setLocation(new Location(40.6310, -8.6510));
        r2.setCurrentTempC(4.0f);
        robotRepository.save(r2);

        // Run 2
        simulationService.reset(configuredSeed, 0.02);
        run2Result = simulationService.advanceTicks(ticks);
        run2Malfunctions = simulationService.getMalfunctionHistory();
    }

    @Then("both simulation runs produce identical positions, battery levels and malfunction events")
    public void bothSimulationRunsProduceIdenticalResults() {
        assertThat(run1Result.getTickNumber()).isEqualTo(run2Result.getTickNumber());

        RobotDto r1Run1 = findRobotDto(run1Result, runRobot1.getId());
        RobotDto r1Run2 = findRobotDto(run2Result, runRobot1.getId());
        RobotDto r2Run1 = findRobotDto(run1Result, runRobot2.getId());
        RobotDto r2Run2 = findRobotDto(run2Result, runRobot2.getId());

        assertThat(r1Run1.getLocation()).isEqualTo(r1Run2.getLocation());
        assertThat(r1Run1.getBattery()).isEqualTo(r1Run2.getBattery());
        assertThat(r1Run1.getStatus()).isEqualTo(r1Run2.getStatus());

        assertThat(r2Run1.getLocation()).isEqualTo(r2Run2.getLocation());
        assertThat(r2Run1.getBattery()).isEqualTo(r2Run2.getBattery());
        assertThat(r2Run1.getStatus()).isEqualTo(r2Run2.getStatus());
        assertThat(r2Run1.getCurrentTempC()).isEqualTo(r2Run2.getCurrentTempC());

        assertThat(run1Malfunctions).hasSameSizeAs(run2Malfunctions);
        for (int i = 0; i < run1Malfunctions.size(); i++) {
            assertThat(run1Malfunctions.get(i).getRobotId()).isEqualTo(run2Malfunctions.get(i).getRobotId());
            assertThat(run1Malfunctions.get(i).getTickNumber()).isEqualTo(run2Malfunctions.get(i).getTickNumber());
            assertThat(run1Malfunctions.get(i).getReason()).isEqualTo(run2Malfunctions.get(i).getReason());
        }
    }

    private RobotDto findRobotDto(SimulationTickResultDto result, UUID robotId) {
        return result.getRobots().stream()
                .filter(r -> r.getId().equals(robotId))
                .findFirst()
                .orElseThrow();
    }

    private Standard saveStandardRobot(
            String name, float battery, RobotLifecycle lifecycle, RobotStatus status, Location location) {
        return robotRepository.save(Standard.builder()
                .name(name)
                .model("MedBot S1")
                .fleet(fleet)
                .lifecycle(lifecycle)
                .status(status)
                .battery(battery)
                .mileageKm(0.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .curWeight(0.0f)
                .cargoSpaceLiters(40.0)
                .location(location)
                .build());
    }

    private static String toEnumName(String label) {
        return label.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
    }
}
