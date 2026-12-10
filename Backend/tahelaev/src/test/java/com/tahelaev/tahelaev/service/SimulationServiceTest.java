package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.LocationDto;
import com.tahelaev.tahelaev.dto.MalfunctionEventDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.dto.SimulationRouteRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStartRequestDto;
import com.tahelaev.tahelaev.dto.SimulationTickResultDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SimulationServiceTest {

    @Mock
    private RobotRepository robotRepository;

    @Mock
    private FleetRepository fleetRepository;

    @Mock
    private AlertService alertService;

    @Mock
    private DispatchService dispatchService;

    private RobotService robotService;
    private SimulationService simulationService;

    private Fleet fleetAlpha;
    private UUID fleetAlphaId;

    @BeforeEach
    void setUp() {
        robotService = new RobotService(robotRepository, fleetRepository, alertService);
        simulationService = new SimulationService(robotRepository, robotService, alertService, dispatchService);
        fleetAlphaId = UUID.randomUUID();
        fleetAlpha = Fleet.builder().id(fleetAlphaId).fleetName("Hospital Alfa").build();
    }

    @AfterEach
    void stopSimulation() {
        simulationService.stop();
    }

    // US05 Scenario 1: A robot follows its route and reports its position (<= 2s tick interval)
    @Test
    void routeSimulation_robotFollowsRouteAndReachesDestination() {
        UUID robotId = UUID.randomUUID();
        Location pharmacy = new Location(40.6300, -8.6500);
        Location ward3 = new Location(40.6480, -8.6500);

        Robot r1 = Standard.builder()
                .id(robotId).name("R-01").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(80.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(pharmacy.getLatitude(), pharmacy.getLongitude()))
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(r1));
        when(robotRepository.findAll()).thenReturn(List.of(r1));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());
        assertTrue(simulationService.getStatus().getTickIntervalMs() <= 2000L);

        SimulationRouteRequestDto route = SimulationRouteRequestDto.builder()
                .origin(new LocationDto(pharmacy.getLatitude(), pharmacy.getLongitude()))
                .destination(new LocationDto(ward3.getLatitude(), ward3.getLongitude()))
                .totalDistanceKm(2.0f)
                .build();

        RobotDto assigned = simulationService.assignRoute(robotId, route);
        assertEquals(RobotStatus.EN_ROUTE, assigned.getStatus());

        // First tick: still EN_ROUTE and position moved along the planned route
        SimulationTickResultDto firstTick = simulationService.tick();
        RobotDto afterTick1 = firstTick.getRobots().get(0);
        assertEquals(RobotStatus.EN_ROUTE, afterTick1.getStatus());
        assertNotEquals(pharmacy.getLatitude(), afterTick1.getLocation().getLatitude());
        assertTrue(afterTick1.getLocation().getLatitude() > pharmacy.getLatitude());
        assertTrue(afterTick1.getLocation().getLatitude() < ward3.getLatitude());

        // 2.0 km at 0.25 km/tick = 8 ticks total (7 more ticks)
        SimulationTickResultDto arrival = simulationService.advanceTicks(7);
        RobotDto arrivedRobot = arrival.getRobots().get(0);
        assertEquals(ward3.getLatitude(), arrivedRobot.getLocation().getLatitude(), 1e-6);
        assertEquals(ward3.getLongitude(), arrivedRobot.getLocation().getLongitude(), 1e-6);
        assertEquals(2.0f, arrivedRobot.getMileageKm(), 0.01f);
        assertEquals(RobotStatus.IDLE, arrivedRobot.getStatus());
    }

    // US05 Scenario 2 (@BR2): Battery drains with distance (5%/km -> 2 km drains 10% from 80% to 70%)
    @Test
    void batteryDrainsWithDistance_bothInSimulationAndTelemetry() {
        UUID robotId = UUID.randomUUID();
        Robot r1 = Standard.builder()
                .id(robotId).name("R-01").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(80.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6300, -8.6500))
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(r1));
        when(robotRepository.findAll()).thenReturn(List.of(r1));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());
        simulationService.assignRoute(robotId, SimulationRouteRequestDto.builder()
                .origin(new LocationDto(40.6300, -8.6500))
                .destination(new LocationDto(40.6480, -8.6500))
                .totalDistanceKm(2.0f)
                .build());

        SimulationTickResultDto result = simulationService.advanceTicks(8);
        RobotDto afterTrip = result.getRobots().get(0);

        assertTrue(afterTrip.getBattery() < 80.0f);
        assertEquals(70.0f, afterTrip.getBattery(), 0.01f);

        // Telemetry updates mileage, while simulation ticks apply distance-based battery drain.
        RobotDto afterTelemetry = robotService.updateTelemetry(robotId, RobotTelemetryDto.builder()
                .mileageDeltaKm(2.0f)
                .build());
        assertEquals(4.0f, afterTelemetry.getMileageKm(), 0.01f);
        assertEquals(70.0f, afterTelemetry.getBattery(), 0.01f);
    }

    // US05 Scenario 3 (@BR8): Idle robot with 19% battery goes to Charging, then returns to Idle at 100%
    @Test
    void idleRobotBelowThreshold_goesToChargeAndReturnsToIdleAt100Percent() {
        UUID robotId = UUID.randomUUID();
        Robot r2 = Standard.builder()
                .id(robotId).name("R-02").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(19.0f).mileageKm(10.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .build();

        when(robotRepository.findAll()).thenReturn(List.of(r2));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());

        // Next simulation tick: switches to CHARGING and raises LOW_BATTERY alert
        RobotDto afterTick1 = simulationService.tick().getRobots().get(0);
        assertEquals(RobotStatus.CHARGING, afterTick1.getStatus());
        verify(alertService).createAlert(eq(fleetAlphaId), eq(robotId), eq(AlertType.LOW_BATTERY), any(), eq(19.0f));

        // Charge until battery reaches 100% (from 19% at +10%/tick -> 9 ticks)
        RobotDto afterCharging = simulationService.advanceTicks(9).getRobots().get(0);
        assertEquals(100.0f, afterCharging.getBattery(), 0.01f);
        assertEquals(RobotStatus.IDLE, afterCharging.getStatus());
    }

    // US05 Scenario 4 (@BR9): Refrigerated temperature boundaries 1.9, 2.0, 8.0, 8.1 °C
    @ParameterizedTest
    @CsvSource({
            "1.9, true",
            "2.0, false",
            "8.0, false",
            "8.1, true"
    })
    void refrigeratedTemperature_checkedAgainstSafeRange(float temp, boolean expectedOutOfRange) {
        UUID robotId = UUID.randomUUID();
        Refrigerated r1 = Refrigerated.builder()
                .id(robotId).name("R-01").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(85.0f).mileageKm(5.0f).maxSpeedKm(18.0f).maxWeight(10.0f).cargoSpaceLiters(35.0)
                .minTempC(2.0f).maxTempC(8.0f).targetTempC(4.0f).currentTempC(4.0f)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(r1));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto result = simulationService.reportSimulatedTemperature(robotId, temp);

        assertEquals(temp, result.getCurrentTempC());
        assertEquals(expectedOutOfRange, !RobotService.isTemperatureInSafeRange(temp));

        if (expectedOutOfRange) {
            verify(alertService).createAlert(eq(fleetAlphaId), eq(robotId), eq(AlertType.TEMP_OUT_OF_RANGE), any(), eq(temp));
        } else {
            verify(alertService, never()).createAlert(any(), any(), eq(AlertType.TEMP_OUT_OF_RANGE), any(), anyFloat());
        }
    }

    // US05 Scenario 5: A simulated malfunction takes the robot offline and records timestamped event
    @Test
    void simulatedMalfunction_takesRobotOfflineStopsMovementAndRecordsTimestamp() {
        UUID robotId = UUID.randomUUID();
        Robot r2 = Standard.builder()
                .id(robotId).name("R-02").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(75.0f).mileageKm(3.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6300, -8.6500))
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(r2));
        when(robotRepository.findAll()).thenReturn(List.of(r2));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());
        simulationService.assignRoute(robotId, SimulationRouteRequestDto.builder()
                .origin(new LocationDto(40.6300, -8.6500))
                .destination(new LocationDto(40.6500, -8.6500))
                .totalDistanceKm(2.0f)
                .build());

        simulationService.tick();
        Location positionBeforeMalfunction = new Location(r2.getLocation().getLatitude(), r2.getLocation().getLongitude());

        MalfunctionEventDto event = simulationService.injectMalfunction(robotId, "Motor stall");

        assertEquals(RobotStatus.OFFLINE, r2.getStatus());
        assertNotNull(event.getTimestamp());
        assertEquals(robotId, event.getRobotId());
        assertEquals("R-02", event.getRobotName());
        verify(dispatchService).handleRobotMalfunction(robotId, "Motor stall");
        verify(alertService, never()).createAlert(any(), any(), eq(AlertType.ROBOT_FAILURE), any(), anyFloat());

        // Subsequent ticks must not change position or status
        SimulationTickResultDto afterMalfunction = simulationService.advanceTicks(5);
        RobotDto frozen = afterMalfunction.getRobots().get(0);
        assertEquals(RobotStatus.OFFLINE, frozen.getStatus());
        assertEquals(positionBeforeMalfunction.getLatitude(), frozen.getLocation().getLatitude());
        assertEquals(positionBeforeMalfunction.getLongitude(), frozen.getLocation().getLongitude());
    }

    // US05 Scenario 6: Robots that are not Active are not simulated
    @Test
    void nonActiveRobots_areNotSimulatedAndDoNotMove() {
        UUID robotId = UUID.randomUUID();
        Robot r5 = Standard.builder()
                .id(robotId).name("R-05").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.OUT_OF_SERVICE).status(RobotStatus.OFFLINE)
                .battery(80.0f).mileageKm(12.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6310, -8.6510))
                .build();

        when(robotRepository.findAll()).thenReturn(List.of(r5));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.5)
                .build());

        SimulationTickResultDto result = simulationService.advanceTicks(10);
        RobotDto unchanged = result.getRobots().get(0);

        assertEquals(RobotStatus.OFFLINE, unchanged.getStatus());
        assertEquals(40.6310, unchanged.getLocation().getLatitude());
        assertEquals(-8.6510, unchanged.getLocation().getLongitude());
        assertEquals(80.0f, unchanged.getBattery());
        assertTrue(result.getNewMalfunctions().isEmpty());
        verify(robotRepository, never()).save(any());
    }

    // US05 Scenario 7: A fixed seed (42) makes a 100-tick run completely repeatable
    @Test
    void fixedSeed_producesIdenticalPositionsBatteriesAndMalfunctionsOver100Ticks() {
        UUID id1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID id2 = UUID.fromString("00000000-0000-0000-0000-000000000002");

        List<Robot> run1Fleet = createDeterministicFleet(id1, id2);
        List<Robot> run2Fleet = createDeterministicFleet(id1, id2);

        // Run 1
        SimulationService sim1 = new SimulationService(robotRepository, robotService, alertService, dispatchService);
        when(robotRepository.findAll()).thenReturn(run1Fleet);
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        sim1.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.02)
                .build());
        SimulationTickResultDto result1 = sim1.advanceTicks(100);
        List<MalfunctionEventDto> malfunctions1 = sim1.getMalfunctionHistory();
        sim1.stop();

        // Run 2 with identical seed and identical initial fleet
        SimulationService sim2 = new SimulationService(robotRepository, robotService, alertService, dispatchService);
        when(robotRepository.findAll()).thenReturn(run2Fleet);

        sim2.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.02)
                .build());
        SimulationTickResultDto result2 = sim2.advanceTicks(100);
        List<MalfunctionEventDto> malfunctions2 = sim2.getMalfunctionHistory();
        sim2.stop();

        assertEquals(result1.getTickNumber(), result2.getTickNumber());
        assertEquals(result1.getRobots().size(), result2.getRobots().size());

        for (int i = 0; i < result1.getRobots().size(); i++) {
            RobotDto a = result1.getRobots().get(i);
            RobotDto b = result2.getRobots().get(i);
            assertEquals(a.getId(), b.getId());
            assertEquals(a.getLocation(), b.getLocation());
            assertEquals(a.getBattery(), b.getBattery());
            assertEquals(a.getStatus(), b.getStatus());
            assertEquals(a.getCurrentTempC(), b.getCurrentTempC());
        }

        assertEquals(malfunctions1.size(), malfunctions2.size());
        for (int i = 0; i < malfunctions1.size(); i++) {
            assertEquals(malfunctions1.get(i).getRobotId(), malfunctions2.get(i).getRobotId());
            assertEquals(malfunctions1.get(i).getTickNumber(), malfunctions2.get(i).getTickNumber());
            assertEquals(malfunctions1.get(i).getReason(), malfunctions2.get(i).getReason());
        }
        verify(robotRepository, atLeastOnce()).save(any());
    }

    private List<Robot> createDeterministicFleet(UUID id1, UUID id2) {
        Robot std = Standard.builder()
                .id(id1).name("R-01").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(95.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(45.0)
                .location(new Location(40.6300, -8.6500))
                .build();
        Refrigerated ref = Refrigerated.builder()
                .id(id2).name("R-02").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(90.0f).mileageKm(0.0f).maxSpeedKm(18.0f).maxWeight(8.0f).cargoSpaceLiters(35.0)
                .minTempC(2.0f).maxTempC(8.0f).targetTempC(4.0f).currentTempC(4.0f)
                .location(new Location(40.6310, -8.6510))
                .build();
        return List.of(std, ref);
    }
}
