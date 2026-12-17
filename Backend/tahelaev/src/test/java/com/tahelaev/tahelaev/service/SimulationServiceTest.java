package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.LocationDto;
import com.tahelaev.tahelaev.dto.MalfunctionEventDto;
import com.tahelaev.tahelaev.dto.ParcelStatusUpdateDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.dto.SimulationRouteRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStartRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStatusDto;
import com.tahelaev.tahelaev.dto.SimulationTickResultDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.BadRequestException;
import com.tahelaev.tahelaev.exception.InvalidStateException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotLifecycleLogRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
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

    @Mock
    private ParcelService parcelService;

    @Mock
    private RobotLifecycleLogRepository robotLifecycleLogRepository;

    @Mock
    private ParcelRepository parcelRepository;

    @Mock
    private FleetLiveUpdatePublisher liveUpdatePublisher;

    private RobotService robotService;
    private SimulationService simulationService;

    private Fleet fleetAlpha;
    private UUID fleetAlphaId;

    @BeforeEach
    void setUp() {
        robotService = new RobotService(
                robotRepository,
                fleetRepository,
                alertService,
                robotLifecycleLogRepository,
                parcelRepository,
                liveUpdatePublisher,
                Clock.fixed(Instant.parse("2026-11-15T10:41:00Z"), ZoneId.of("UTC")),
                null);
        simulationService = new SimulationService(
                robotRepository, parcelRepository, robotService, alertService, dispatchService, parcelService);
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

        // Next simulation tick: switches to CHARGING and raises LOW_BATTERY alert via deduplicated service
        RobotDto afterTick1 = simulationService.tick().getRobots().get(0);
        assertEquals(RobotStatus.CHARGING, afterTick1.getStatus());
        verify(alertService).evaluateLowBattery(r2);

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
        SimulationService sim1 = new SimulationService(
                robotRepository, parcelRepository, robotService, alertService, dispatchService, parcelService);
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
        SimulationService sim2 = new SimulationService(
                robotRepository, parcelRepository, robotService, alertService, dispatchService, parcelService);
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

    @Test
    void assignedOrder_isPickedUpAtThePharmacyThenDelivered_andTheRobotIsFreed() {
        UUID robotId = UUID.randomUUID();
        // The pharmacy is ~0.2 km north of the robot (one step); the delivery is 0.5 km from the pharmacy.
        Location pharmacy = new Location(40.6400 + 0.2 / 111.0, -8.6600);
        Parcel parcel = Parcel.builder()
                .id(1L)
                .status(ParcelStatus.ASSIGNED)
                .statusHistory(new ArrayList<>())
                .pickupLocation(pharmacy)
                .deliveryCost(DeliveryCost.builder().distanceKm(0.5f).build())
                .build();
        Robot robot = Standard.builder()
                .id(robotId).name("R-10").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(80.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6400, -8.6600))
                .currentParcel(parcel)
                .build();
        parcel.setRobot(robot);
        answerStatusChanges(parcel, robot);

        when(robotRepository.findAll()).thenReturn(List.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
        simulationService.start(SimulationStartRequestDto.builder().seed(42L).malfunctionProbabilityPerTick(0.0).build());

        // Tick 1: reaches the pharmacy, the order is picked up.
        RobotDto atPharmacy = simulationService.tick().getRobots().get(0);
        assertEquals(ParcelStatus.IN_TRANSIT, parcel.getStatus());
        assertEquals(RobotStatus.EN_ROUTE, atPharmacy.getStatus());
        assertEquals(pharmacy.getLatitude(), atPharmacy.getLocation().getLatitude(), 1e-6);

        // Ticks 2-3: 0.5 km to the destination, then delivered and free.
        simulationService.tick();
        assertEquals(ParcelStatus.IN_TRANSIT, parcel.getStatus());
        RobotDto delivered = simulationService.tick().getRobots().get(0);
        assertEquals(ParcelStatus.DELIVERED, parcel.getStatus());
        assertEquals(RobotStatus.IDLE, delivered.getStatus());
        assertNull(robot.getCurrentParcel());
        assertEquals(0.70f, delivered.getMileageKm(), 0.01f);
        assertEquals(0, simulationService.getStatus().getActiveRoutes());

        InOrder order = inOrder(parcelService);
        order.verify(parcelService).updateStatus(1L, new ParcelStatusUpdateDto(ParcelStatus.IN_TRANSIT));
        order.verify(parcelService).updateStatus(1L, new ParcelStatusUpdateDto(ParcelStatus.DELIVERED));
    }

    @Test
    void ensureRouteIfAssignedParcel_inTransitParcelWithoutDeliveryCostOrLocation_usesDefaults() {
        UUID robotId = UUID.randomUUID();
        Parcel parcel = Parcel.builder()
                .id(2L)
                .status(ParcelStatus.IN_TRANSIT)
                .deliveryCost(null)
                .build();
        Robot robot = Standard.builder()
                .id(robotId).name("R-11").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(80.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(null)
                .currentParcel(parcel)
                .build();
        parcel.setRobot(robot);
        answerStatusChanges(parcel, robot);

        when(robotRepository.findAll()).thenReturn(List.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());

        RobotDto afterTick1 = simulationService.tick().getRobots().get(0);
        assertEquals(RobotStatus.EN_ROUTE, afterTick1.getStatus());
        assertNotNull(afterTick1.getLocation());
        assertTrue(afterTick1.getLocation().getLatitude() > 40.6300);
        assertEquals(-8.6500, afterTick1.getLocation().getLongitude(), 1e-6);

        // Default 2.0 km route -> 8 ticks total (7 more ticks)
        RobotDto afterArrival = simulationService.advanceTicks(7).getRobots().get(0);
        assertEquals(RobotStatus.IDLE, afterArrival.getStatus());
        assertEquals(2.0f, afterArrival.getMileageKm(), 0.01f);
        assertEquals(ParcelStatus.DELIVERED, parcel.getStatus());
    }

    @Test
    void anInTransitOrderWithAGeocodedDestination_isDrivenToThatAddress() {
        Location destination = new Location(40.6400, -8.6600 + 0.4 / 84.3); // ~0.4 km east
        Parcel parcel = Parcel.builder().id(6L).status(ParcelStatus.IN_TRANSIT)
                .deliveryLocation(destination)
                .deliveryCost(DeliveryCost.builder().distanceKm(5f).build()).build();
        Robot robot = Standard.builder()
                .id(UUID.randomUUID()).name("R-16").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(80.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6400, -8.6600))
                .currentParcel(parcel)
                .build();
        parcel.setRobot(robot);
        answerStatusChanges(parcel, robot);
        when(robotRepository.findAll()).thenReturn(List.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
        simulationService.start(SimulationStartRequestDto.builder().seed(42L).malfunctionProbabilityPerTick(0.0).build());

        simulationService.tick();
        RobotDto arrived = simulationService.tick().getRobots().get(0);

        // Two 0.25 km steps cover the ~0.4 km to the real address, not the 5 km stored as the price distance.
        assertEquals(ParcelStatus.DELIVERED, parcel.getStatus());
        assertEquals(destination.getLongitude(), arrived.getLocation().getLongitude(), 1e-6);
        assertEquals(destination.getLatitude(), arrived.getLocation().getLatitude(), 1e-6);
    }

    @Test
    void anOrderCancelledOnTheWay_dropsItsRoute() {
        Parcel parcel = Parcel.builder().id(4L).status(ParcelStatus.ASSIGNED)
                .pickupLocation(new Location(40.6400 + 1.0 / 111.0, -8.6600)).build();
        Robot robot = Standard.builder()
                .id(UUID.randomUUID()).name("R-14").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(80.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6400, -8.6600))
                .currentParcel(parcel)
                .build();
        when(robotRepository.findAll()).thenReturn(List.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
        simulationService.start(SimulationStartRequestDto.builder().seed(42L).malfunctionProbabilityPerTick(0.0).build());

        simulationService.tick();
        assertEquals(1, simulationService.getStatus().getActiveRoutes());

        // Cancelling frees the robot (BR5); the simulation must stop driving the old order.
        robot.setCurrentParcel(null);
        robot.setStatus(RobotStatus.IDLE);
        Location whereItStopped = robot.getLocation();
        simulationService.tick();

        assertEquals(0, simulationService.getStatus().getActiveRoutes());
        assertEquals(RobotStatus.IDLE, robot.getStatus());
        assertEquals(whereItStopped, robot.getLocation());
        verify(parcelService, never()).updateStatus(any(), any());
    }

    @Test
    void anOrderThatCannotMoveOn_releasesTheRobotInsteadOfFailingTheTick() {
        Parcel parcel = Parcel.builder().id(5L).status(ParcelStatus.IN_TRANSIT)
                .deliveryCost(DeliveryCost.builder().distanceKm(0.25f).build()).build();
        Robot robot = Standard.builder()
                .id(UUID.randomUUID()).name("R-15").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(80.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6400, -8.6600))
                .currentParcel(parcel)
                .build();
        when(parcelService.updateStatus(eq(5L), any())).thenThrow(new InvalidStateException("moved on"));
        when(robotRepository.findAll()).thenReturn(List.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
        simulationService.start(SimulationStartRequestDto.builder().seed(42L).malfunctionProbabilityPerTick(0.0).build());

        RobotDto after = simulationService.tick().getRobots().get(0);

        assertEquals(RobotStatus.IDLE, after.getStatus());
        assertNull(robot.getCurrentParcel());
        assertEquals(0, simulationService.getStatus().getActiveRoutes());
    }

    /** Behaves like ParcelService.updateStatus: moves the order on and frees the robot on delivery. */
    private void answerStatusChanges(Parcel parcel, Robot robot) {
        when(parcelService.updateStatus(eq(parcel.getId()), any())).thenAnswer(inv -> {
            ParcelStatus next = inv.<ParcelStatusUpdateDto>getArgument(1).getStatus();
            parcel.setStatus(next);
            if (next == ParcelStatus.DELIVERED) {
                robot.setCurrentParcel(null);
                robot.setStatus(RobotStatus.IDLE);
            }
            return null;
        });
    }

    @Test
    void ensureRouteIfAssignedParcel_robotWithoutParcelOrNonActiveParcel_staysUntouched() {
        UUID r1Id = UUID.randomUUID();
        UUID r2Id = UUID.randomUUID();
        Robot noParcel = Standard.builder()
                .id(r1Id).name("R-12").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(80.0f).mileageKm(1.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6300, -8.6500))
                .currentParcel(null)
                .build();
        Robot deliveredParcelRobot = Standard.builder()
                .id(r2Id).name("R-13").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(80.0f).mileageKm(2.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6310, -8.6510))
                .currentParcel(Parcel.builder().id(3L).status(ParcelStatus.DELIVERED).build())
                .build();

        when(robotRepository.findAll()).thenReturn(List.of(noParcel, deliveredParcelRobot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());

        simulationService.tick();

        assertEquals(RobotStatus.IDLE, noParcel.getStatus());
        assertEquals(40.6300, noParcel.getLocation().getLatitude());
        assertEquals(80.0f, noParcel.getBattery());
        assertEquals(RobotStatus.IDLE, deliveredParcelRobot.getStatus());
        assertEquals(0, simulationService.getStatus().getActiveRoutes());
    }

    @Test
    void reset_clearsRunningFlagTickCounterRoutesAndMalfunctionHistory() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId).name("R-14").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(80.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6300, -8.6500))
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.findAll()).thenReturn(List.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(99L)
                .malfunctionProbabilityPerTick(0.0)
                .build());
        simulationService.assignRoute(robotId, SimulationRouteRequestDto.builder()
                .origin(new LocationDto(40.6300, -8.6500))
                .destination(new LocationDto(40.6480, -8.6500))
                .totalDistanceKm(2.0f)
                .build());
        simulationService.tick();
        simulationService.injectMalfunction(robotId, "Wheel jam");

        assertTrue(simulationService.getStatus().isRunning());
        assertEquals(1L, simulationService.getStatus().getCurrentTick());
        assertEquals(1, simulationService.getMalfunctionHistory().size());

        // Assign another route to verify reset clears active routes too
        robot.setStatus(RobotStatus.IDLE);
        simulationService.assignRoute(robotId, SimulationRouteRequestDto.builder()
                .origin(new LocationDto(40.6300, -8.6500))
                .destination(new LocationDto(40.6480, -8.6500))
                .totalDistanceKm(2.0f)
                .build());
        assertEquals(1, simulationService.getStatus().getActiveRoutes());

        SimulationStatusDto resetStatus = simulationService.reset(7L, 0.25);

        assertFalse(resetStatus.isRunning());
        assertEquals(0L, resetStatus.getCurrentTick());
        assertEquals(7L, resetStatus.getSeed());
        assertEquals(0.25, resetStatus.getMalfunctionProbabilityPerTick());
        assertEquals(0, resetStatus.getActiveRoutes());
        assertTrue(resetStatus.getMalfunctionEvents().isEmpty());
        assertTrue(simulationService.getMalfunctionHistory().isEmpty());

        SimulationStatusDto defaultReset = simulationService.reset(null, null);
        assertEquals(42L, defaultReset.getSeed());
        assertEquals(0.25, defaultReset.getMalfunctionProbabilityPerTick());

        assertThrows(BadRequestException.class, () -> simulationService.reset(42L, -0.1));
        assertThrows(BadRequestException.class, () -> simulationService.reset(42L, 1.1));
    }

    @Test
    void assignRoute_onNonActiveRobot_throwsIllegalStateException() {
        UUID robotId = UUID.randomUUID();
        Robot registered = Standard.builder()
                .id(robotId).name("R-15").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.REGISTERED).status(RobotStatus.OFFLINE)
                .battery(100.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(registered));

        SimulationRouteRequestDto route = SimulationRouteRequestDto.builder()
                .origin(new LocationDto(40.6300, -8.6500))
                .destination(new LocationDto(40.6400, -8.6500))
                .totalDistanceKm(1.0f)
                .build();

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> simulationService.assignRoute(robotId, route));
        assertEquals("Only active robots can be assigned a simulated route", ex.getMessage());
    }

    @Test
    void assignRoute_validatesInputsAndComputesDistanceWhenOmitted() {
        UUID missingId = UUID.randomUUID();
        when(robotRepository.findById(missingId)).thenReturn(Optional.empty());
        SimulationRouteRequestDto validRoute = SimulationRouteRequestDto.builder()
                .origin(new LocationDto(40.6300, -8.6500))
                .destination(new LocationDto(40.6480, -8.6500))
                .build();
        assertThrows(ResourceNotFoundException.class, () -> simulationService.assignRoute(missingId, validRoute));

        UUID robotId = UUID.randomUUID();
        Robot active = Standard.builder()
                .id(robotId).name("R-16").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(90.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .build();
        when(robotRepository.findById(robotId)).thenReturn(Optional.of(active));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        SimulationRouteRequestDto missingOrigin = SimulationRouteRequestDto.builder()
                .destination(new LocationDto(40.6480, -8.6500))
                .build();
        assertThrows(BadRequestException.class, () -> simulationService.assignRoute(robotId, missingOrigin));

        SimulationRouteRequestDto zeroDistance = SimulationRouteRequestDto.builder()
                .origin(new LocationDto(40.6300, -8.6500))
                .destination(new LocationDto(40.6480, -8.6500))
                .totalDistanceKm(0.0f)
                .build();
        assertThrows(BadRequestException.class, () -> simulationService.assignRoute(robotId, zeroDistance));

        // Omitting totalDistanceKm computes distance via DispatchService.distanceToPickupKm
        RobotDto assigned = simulationService.assignRoute(robotId, validRoute);
        assertEquals(RobotStatus.EN_ROUTE, assigned.getStatus());
        assertEquals(1, simulationService.getStatus().getActiveRoutes());
    }

    @Test
    void advanceRobotMovement_batteryDropsBelowThreshold_raisesLowBatteryAlertAndChargesOnArrival() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId).name("R-17").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(20.5f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6300, -8.6500))
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.findAll()).thenReturn(List.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());
        simulationService.assignRoute(robotId, SimulationRouteRequestDto.builder()
                .origin(new LocationDto(40.6300, -8.6500))
                .destination(new LocationDto(40.6322, -8.6500))
                .totalDistanceKm(0.25f)
                .build());

        // 0.25 km drains 1.25% -> battery drops from 20.5% to 19.25% (< 20%)
        RobotDto afterTick = simulationService.tick().getRobots().get(0);
        assertEquals(19.25f, afterTick.getBattery(), 0.01f);
        assertEquals(RobotStatus.CHARGING, afterTick.getStatus());
        verify(alertService).evaluateLowBattery(robot);
    }

    @Test
    void advanceRobotMovement_batteryReachesZero_stopsRobotAndTakesOffline() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId).name("R-ZERO").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(1.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6300, -8.6500))
                .build();

        when(robotRepository.findAll()).thenReturn(List.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());

        SimulationTickResultDto result = simulationService.tick();
        assertEquals(0.0f, robot.getBattery(), 0.01f);
        assertEquals(RobotStatus.OFFLINE, robot.getStatus());
        assertEquals(1, result.getNewMalfunctions().size());
        assertEquals("Battery depleted (0%)", result.getNewMalfunctions().get(0).getReason());
        verify(dispatchService).handleRobotMalfunction(robotId, "Battery depleted (0%)");
    }

    @Test
    void simulateRefrigeratedTemperature_outsideSafeRange_raisesTempOutOfRangeAlert() {
        UUID hotId = UUID.randomUUID();
        UUID coldId = UUID.randomUUID();
        UUID defaultTempId = UUID.randomUUID();

        Refrigerated tooHot = Refrigerated.builder()
                .id(hotId).name("R-HOT").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(80.0f).maxSpeedKm(18.0f).maxWeight(10.0f).cargoSpaceLiters(35.0)
                .minTempC(2.0f).maxTempC(8.0f).targetTempC(4.0f).currentTempC(10.0f)
                .build();
        Refrigerated tooCold = Refrigerated.builder()
                .id(coldId).name("R-COLD").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(80.0f).maxSpeedKm(18.0f).maxWeight(10.0f).cargoSpaceLiters(35.0)
                .minTempC(2.0f).maxTempC(8.0f).targetTempC(4.0f).currentTempC(0.0f)
                .build();
        Refrigerated defaultTemp = Refrigerated.builder()
                .id(defaultTempId).name("R-DEF").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(80.0f).maxSpeedKm(18.0f).maxWeight(10.0f).cargoSpaceLiters(35.0)
                .minTempC(2.0f).maxTempC(8.0f).targetTempC(null).currentTempC(null)
                .build();

        when(robotRepository.findAll()).thenReturn(List.of(tooHot, tooCold, defaultTemp));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());

        simulationService.tick();

        assertTrue(tooHot.getCurrentTempC() > 8.0f);
        assertTrue(tooCold.getCurrentTempC() < 2.0f);
        assertTrue(RobotService.isTemperatureInSafeRange(defaultTemp.getCurrentTempC()));
        verify(alertService).evaluateTemperature(tooHot);
        verify(alertService).evaluateTemperature(tooCold);
        verify(alertService, never()).evaluateTemperature(defaultTemp);
    }

    @ParameterizedTest
    @ValueSource(doubles = {-0.01, 1.01})
    void start_invalidMalfunctionProbability_throwsBadRequestException(double invalidProbability) {
        SimulationStartRequestDto request = SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(invalidProbability)
                .build();

        assertThrows(BadRequestException.class, () -> simulationService.start(request));
    }

    @Test
    void start_nullRequest_usesDefaultSeedAndProbability() {
        SimulationStatusDto status = simulationService.start(null);
        assertTrue(status.isRunning());
        assertEquals(42L, status.getSeed());
        assertEquals(SimulationService.DEFAULT_MALFUNCTION_PROBABILITY, status.getMalfunctionProbabilityPerTick());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 1001})
    void advanceTicks_outOfBoundsCount_throwsBadRequestException(int invalidCount) {
        assertThrows(BadRequestException.class, () -> simulationService.advanceTicks(invalidCount));
    }

    @Test
    void scheduledTick_doesNothingWhenStoppedAndTicksWhenRunning() {
        // Initially stopped: scheduledTick does not query robots or increment tick
        simulationService.scheduledTick();
        assertEquals(0L, simulationService.getStatus().getCurrentTick());
        verify(robotRepository, never()).findAll();

        when(robotRepository.findAll()).thenReturn(List.of());
        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());

        simulationService.scheduledTick();
        assertEquals(1L, simulationService.getStatus().getCurrentTick());
        verify(robotRepository).findAll();

        simulationService.stop();
        simulationService.scheduledTick();
        assertEquals(1L, simulationService.getStatus().getCurrentTick());
    }

    @Test
    void tick_probabilityOneTriggersMalfunctionAndSkipsPausedRobot() {
        UUID enRouteId = UUID.randomUUID();
        UUID pausedId = UUID.randomUUID();

        Robot enRoute = Standard.builder()
                .id(enRouteId).name("R-18").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(80.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6300, -8.6500))
                .build();
        Robot paused = Standard.builder()
                .id(pausedId).name("R-19").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.PAUSED)
                .battery(80.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6310, -8.6510))
                .build();

        when(robotRepository.findAll()).thenReturn(List.of(enRoute, paused));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(1.0)
                .build());

        SimulationTickResultDto result = simulationService.tick();
        assertEquals(1, result.getNewMalfunctions().size());
        assertEquals(enRouteId, result.getNewMalfunctions().get(0).getRobotId());
        assertEquals("Simulated malfunction", result.getNewMalfunctions().get(0).getReason());
        assertEquals(RobotStatus.OFFLINE, enRoute.getStatus());
        assertEquals(RobotStatus.PAUSED, paused.getStatus());
        verify(dispatchService).handleRobotMalfunction(enRouteId, "Simulated malfunction");
        verify(robotRepository, never()).save(paused);
    }

    @Test
    void injectMalfunction_blankReasonUsesDefaultAndUnknownRobotThrowsNotFound() {
        UUID missingId = UUID.randomUUID();
        when(robotRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> simulationService.injectMalfunction(missingId, "Fault"));

        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId).name("R-20").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(70.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .build();
        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        MalfunctionEventDto event = simulationService.injectMalfunction(robotId, "   ");
        assertEquals("Injected malfunction", event.getReason());
        verify(dispatchService).handleRobotMalfunction(robotId, "Injected malfunction");
    }

    @Test
    void tick_handlesNullLocationMileageBatteryAndFleetSafely() {
        UUID freeRoamId = UUID.randomUUID();
        UUID chargingId = UUID.randomUUID();

        Robot freeRoamNullFields = Standard.builder()
                .id(freeRoamId).name("R-21").fleet(null)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(null).mileageKm(null).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(null)
                .build();
        Robot chargingNullBattery = Standard.builder()
                .id(chargingId).name("R-22").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.CHARGING)
                .battery(null).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .build();

        when(robotRepository.findAll()).thenReturn(List.of(freeRoamNullFields, chargingNullBattery));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());

        simulationService.tick();

        assertNotNull(freeRoamNullFields.getLocation());
        assertEquals(0.25f, freeRoamNullFields.getMileageKm(), 0.01f);
        assertEquals(0.0f, freeRoamNullFields.getBattery(), 0.01f);
        assertEquals(RobotStatus.OFFLINE, freeRoamNullFields.getStatus());
        assertEquals(10.0f, chargingNullBattery.getBattery(), 0.01f);
        verify(alertService, never()).createAlert(any(), eq(freeRoamId), any(), any(), anyFloat());
    }

    @Test
    void getRobotFleetId_coversWithFleetWithoutFleetAndNotFound() {
        UUID withFleetId = UUID.randomUUID();
        UUID withoutFleetId = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();

        Robot withFleet = Standard.builder().id(withFleetId).fleet(fleetAlpha).build();
        Robot withoutFleet = Standard.builder().id(withoutFleetId).fleet(null).build();

        when(robotRepository.findById(withFleetId)).thenReturn(Optional.of(withFleet));
        when(robotRepository.findById(withoutFleetId)).thenReturn(Optional.of(withoutFleet));
        when(robotRepository.findById(missingId)).thenReturn(Optional.empty());

        assertEquals(fleetAlphaId, simulationService.getRobotFleetId(withFleetId));
        assertNull(simulationService.getRobotFleetId(withoutFleetId));
        assertThrows(ResourceNotFoundException.class, () -> simulationService.getRobotFleetId(missingId));
    }

    @Test
    void setTransactionManager_executesInsideTransactionTemplate() {
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        TransactionStatus txStatus = mock(TransactionStatus.class);
        when(txManager.getTransaction(any())).thenReturn(txStatus);

        simulationService.setTransactionManager(null);
        simulationService.setTransactionManager(txManager);

        when(robotRepository.findAll()).thenReturn(List.of());
        SimulationTickResultDto result = simulationService.tick();
        assertEquals(1L, result.getTickNumber());
        verify(txManager).getTransaction(any());
        verify(txManager).commit(txStatus);
    }

    @Test
    void completeLeg_whenUpdateThrowsAndBatteryIsLow_sendsRobotToCharging() {
        Parcel parcel = Parcel.builder()
                .id(7L)
                .status(ParcelStatus.IN_TRANSIT)
                .deliveryCost(DeliveryCost.builder().distanceKm(0.25f).build())
                .build();
        Robot robot = Standard.builder()
                .id(UUID.randomUUID()).name("R-LOW").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(15.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6400, -8.6600))
                .currentParcel(parcel)
                .build();
        when(parcelService.updateStatus(eq(7L), any())).thenThrow(new ResourceNotFoundException("gone"));
        when(robotRepository.findAll()).thenReturn(List.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());

        RobotDto after = simulationService.tick().getRobots().get(0);
        assertEquals(RobotStatus.CHARGING, after.getStatus());
        assertNull(robot.getCurrentParcel());
    }

    @Test
    void ensureRouteIfAssignedParcel_whenPickupLocationIsNull_usesRobotCurrentLocation() {
        Parcel parcel = Parcel.builder()
                .id(8L)
                .status(ParcelStatus.ASSIGNED)
                .pickupLocation(null)
                .deliveryCost(DeliveryCost.builder().distanceKm(0.5f).build())
                .build();
        Robot robot = Standard.builder()
                .id(UUID.randomUUID()).name("R-NOPICK").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(80.0f).mileageKm(0.0f).maxSpeedKm(20.0f).maxWeight(10.0f).cargoSpaceLiters(40.0)
                .location(new Location(40.6400, -8.6600))
                .currentParcel(parcel)
                .build();
        parcel.setRobot(robot);
        answerStatusChanges(parcel, robot);

        when(robotRepository.findAll()).thenReturn(List.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        simulationService.start(SimulationStartRequestDto.builder()
                .seed(42L)
                .malfunctionProbabilityPerTick(0.0)
                .build());

        simulationService.tick();
        assertEquals(ParcelStatus.IN_TRANSIT, parcel.getStatus());
        assertEquals(40.6400, robot.getLocation().getLatitude(), 1e-6);
    }

    @Test
    void completeAssignedDelivery_coversLegacyHelperBranches() throws Exception {
        Method method = SimulationService.class.getDeclaredMethod(
                "completeAssignedDelivery", Robot.class);
        method.setAccessible(true);

        // 1. Robot sem parcel
        Robot noParcel = Standard.builder().id(UUID.randomUUID()).currentParcel(null).build();
        method.invoke(simulationService, noParcel);

        // 2. Parcel já DELIVERED
        Parcel delivered = Parcel.builder().id(9L).status(ParcelStatus.DELIVERED).build();
        Robot withDelivered = Standard.builder().id(UUID.randomUUID()).currentParcel(delivered).build();
        method.invoke(simulationService, withDelivered);
        assertNull(withDelivered.getCurrentParcel());

        // 3. Parcel ativo com statusHistory
        Parcel active = Parcel.builder()
                .id(10L)
                .status(ParcelStatus.IN_TRANSIT)
                .statusHistory(new ArrayList<>())
                .build();
        Robot withActive = Standard.builder().id(UUID.randomUUID()).currentParcel(active).build();
        method.invoke(simulationService, withActive);
        assertEquals(ParcelStatus.DELIVERED, active.getStatus());
        assertEquals(1, active.getStatusHistory().size());
        assertNull(withActive.getCurrentParcel());
        verify(parcelRepository).save(active);
    }
}