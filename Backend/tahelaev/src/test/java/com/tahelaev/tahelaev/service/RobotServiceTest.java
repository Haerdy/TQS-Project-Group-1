package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.LocationDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.InvalidOperationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RobotServiceTest {

    @Mock
    private RobotRepository robotRepository;
    @Mock
    private FleetRepository fleetRepository;
    @Mock
    private ParcelRepository parcelRepository;
    @Mock
    private AlertService alertService;
    @Mock
    private FleetLiveUpdatePublisher liveUpdatePublisher;

    private Clock clock;
    private RobotService robotService;

    private UUID fleetId;
    private Fleet fleet;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-11-15T10:15:00Z"), ZoneId.of("UTC"));
        robotService = new RobotService(
                robotRepository,
                fleetRepository,
                parcelRepository,
                alertService,
                liveUpdatePublisher,
                clock
        );
        fleetId = UUID.randomUUID();
        fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();
    }

    @Test
    @DisplayName("US11: Live telemetry updates position, battery, temperature and publishes live event")
    void updateTelemetryUpdatesLiveStateAndEvaluatesAlerts() {
        UUID robotId = UUID.randomUUID();
        Refrigerated robot = Refrigerated.builder()
                .id(robotId)
                .name("R-03")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .battery(80.0f)
                .mileageKm(10.0f)
                .minTempC(2.0f)
                .maxTempC(8.0f)
                .currentTempC(4.0f)
                .location(new Location(40.6300, -8.6500))
                .fleet(fleet)
                .build();

        RobotTelemetryDto telemetry = RobotTelemetryDto.builder()
                .location(new LocationDto(40.6350, -8.6550))
                .battery(78.0f)
                .mileageDeltaKm(0.4f)
                .currentTempC(8.1f)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto updated = robotService.updateTelemetry(robotId, telemetry);

        assertEquals(40.6350, updated.getLocation().getLatitude());
        assertEquals(-8.6550, updated.getLocation().getLongitude());
        assertEquals(78.0f, updated.getBattery());
        assertEquals(10.4f, updated.getMileageKm(), 0.001f);
        assertEquals(8.1f, updated.getCurrentTempC());
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 15), updated.getLastTelemetryAt());

        verify(alertService).evaluateLowBattery(robot);
        verify(alertService).evaluateTemperature(robot);
        verify(alertService).checkDelayedDeliveries(fleetId);
        verify(liveUpdatePublisher).publishEvent(eq(fleetId), eq("robot-telemetry"), eq(updated));
    }

    @Test
    @DisplayName("BR8: Idle robot reporting battery < 20% automatically transitions to CHARGING")
    void idleRobotBelowBatteryThresholdGoesToCharge() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-02")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .battery(25.0f)
                .fleet(fleet)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto updated = robotService.updateTelemetry(robotId, RobotTelemetryDto.builder().battery(19.0f).build());

        assertEquals(RobotStatus.CHARGING, updated.getStatus());
        verify(alertService).evaluateLowBattery(robot);
    }

    @Test
    @DisplayName("BR8: Charging robot reaching 100% transitions back to IDLE")
    void chargingRobotAt100TransitionsToIdle() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-02")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.CHARGING)
                .battery(95.0f)
                .fleet(fleet)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto updated = robotService.updateTelemetry(robotId, RobotTelemetryDto.builder().battery(100.0f).build());

        assertEquals(RobotStatus.IDLE, updated.getStatus());
    }

    @Test
    @DisplayName("Telemetry transition to OFFLINE raises robot failure alert")
    void telemetryGoingOfflineRaisesFailureAlert() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .battery(70.0f)
                .fleet(fleet)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto updated = robotService.updateTelemetry(
                robotId, RobotTelemetryDto.builder().status(RobotStatus.OFFLINE).build());

        assertEquals(RobotStatus.OFFLINE, updated.getStatus());
        verify(alertService).raiseRobotFailureAlert(eq(robot), any());
    }

    @Test
    @DisplayName("Telemetry rejects non-Active robots and out-of-range battery values")
    void updateTelemetryValidations() {
        UUID robotId = UUID.randomUUID();
        Robot outOfService = Standard.builder()
                .id(robotId)
                .name("R-05")
                .lifecycle(RobotLifecycle.OUT_OF_SERVICE)
                .status(RobotStatus.OFFLINE)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(outOfService));

        assertThrows(InvalidOperationException.class, () ->
                robotService.updateTelemetry(robotId, RobotTelemetryDto.builder().battery(50.0f).build()));
        assertThrows(InvalidOperationException.class, () ->
                robotService.updateTelemetry(robotId, RobotTelemetryDto.builder().battery(-1.0f).build()));
        assertThrows(InvalidOperationException.class, () ->
                robotService.updateTelemetry(robotId, RobotTelemetryDto.builder().battery(101.0f).build()));
        assertThrows(InvalidOperationException.class, () ->
                robotService.updateTelemetry(robotId, RobotTelemetryDto.builder().mileageDeltaKm(-0.5f).build()));
    }

    @Test
    @DisplayName("US11: Pausing an En route robot stops movement and sets status to PAUSED")
    void pauseRobotStopsMovement() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .location(new Location(40.6300, -8.6500))
                .mileageKm(5.0f)
                .fleet(fleet)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto paused = robotService.pauseRobot(robotId);

        assertEquals(RobotStatus.PAUSED, paused.getStatus());
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 15), paused.getPausedAt());
        verify(liveUpdatePublisher).publishEvent(eq(fleetId), eq("robot-paused"), eq(paused));

        // While paused, telemetry must NOT move position or add mileage
        RobotDto afterTelemetry = robotService.updateTelemetry(robotId, RobotTelemetryDto.builder()
                .location(new LocationDto(40.9999, -8.9999))
                .mileageDeltaKm(2.0f)
                .battery(75.0f)
                .build());

        assertEquals(RobotStatus.PAUSED, afterTelemetry.getStatus());
        assertEquals(40.6300, afterTelemetry.getLocation().getLatitude());
        assertEquals(-8.6500, afterTelemetry.getLocation().getLongitude());
        assertEquals(5.0f, afterTelemetry.getMileageKm());
        assertEquals(75.0f, afterTelemetry.getBattery());
    }

    @Test
    @DisplayName("US11: Resuming a Paused robot restores EN_ROUTE and recalculates ETA by pause duration")
    void resumeRobotRecalculatesEta() {
        UUID robotId = UUID.randomUUID();
        Parcel parcel = Parcel.builder()
                .id(100L)
                .trackingCode("O-100")
                .status(ParcelStatus.IN_TRANSIT)
                .eta(LocalDateTime.of(2026, 11, 15, 10, 30))
                .build();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.PAUSED)
                .pausedAt(LocalDateTime.of(2026, 11, 15, 10, 8)) // paused for 7 minutes before 10:15
                .currentParcel(parcel)
                .fleet(fleet)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto resumed = robotService.resumeRobot(robotId);

        assertEquals(RobotStatus.EN_ROUTE, resumed.getStatus());
        assertNull(resumed.getPausedAt());
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 37), parcel.getEta());
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 37), resumed.getCurrentParcelEta());
        verify(parcelRepository).save(parcel);
        verify(liveUpdatePublisher).publishEvent(eq(fleetId), eq("robot-resumed"), eq(resumed));
    }

    @Test
    @DisplayName("US11: Resuming a Paused robot with null ETA calculates estimated ETA from distance and speed")
    void resumeRobotCalculatesInitialEtaWhenMissing() {
        UUID robotId = UUID.randomUUID();
        Parcel parcel = Parcel.builder()
                .id(101L)
                .trackingCode("O-101")
                .status(ParcelStatus.IN_TRANSIT)
                .deliveryCost(DeliveryCost.builder().distanceKm(5.0f).build())
                .build();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.PAUSED)
                .maxSpeedKm(20.0f) // 5 km / 20 km/h = 15 minutes
                .pausedAt(LocalDateTime.of(2026, 11, 15, 10, 10))
                .currentParcel(parcel)
                .fleet(fleet)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto resumed = robotService.resumeRobot(robotId);

        assertEquals(RobotStatus.EN_ROUTE, resumed.getStatus());
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 30), parcel.getEta());
    }

    @Test
    @DisplayName("Cannot pause non-EN_ROUTE robot or resume non-PAUSED robot")
    void invalidPauseAndResumeTransitionsRejected() {
        UUID idleId = UUID.randomUUID();
        Robot idle = Standard.builder()
                .id(idleId)
                .name("R-02")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .fleet(fleet)
                .build();

        when(robotRepository.findById(idleId)).thenReturn(Optional.of(idle));

        assertThrows(InvalidOperationException.class, () -> robotService.pauseRobot(idleId));
        assertThrows(InvalidOperationException.class, () -> robotService.resumeRobot(idleId));
    }

    @Test
    @DisplayName("Returning to base flag resets when robot arrives IDLE at base")
    void returningToBaseClearsWhenIdle() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .battery(60.0f)
                .returningToBase(true)
                .fleet(fleet)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto updated = robotService.updateTelemetry(
                robotId, RobotTelemetryDto.builder().status(RobotStatus.IDLE).build());

        assertEquals(RobotStatus.IDLE, updated.getStatus());
        assertFalse(updated.isReturningToBase());
    }

    @Test
    @DisplayName("Fleet robot filtering by type and status and tenant-scoped lookup")
    void fleetRobotsFilteringAndTenantScoping() {
        Robot r1 = Refrigerated.builder().id(UUID.randomUUID()).name("R-01").status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE).fleet(fleet).build();
        Robot r2 = Standard.builder().id(UUID.randomUUID()).name("R-02").status(RobotStatus.CHARGING)
                .lifecycle(RobotLifecycle.ACTIVE).fleet(fleet).build();
        Robot r3 = Standard.builder().id(UUID.randomUUID()).name("R-03").status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE).fleet(fleet).build();

        when(fleetRepository.existsById(fleetId)).thenReturn(true);
        when(robotRepository.findByFleetId(fleetId)).thenReturn(List.of(r1, r2, r3));

        List<RobotDto> filtered = robotService.getFleetRobots(fleetId, "BASE", RobotStatus.IDLE, null);
        assertEquals(1, filtered.size());
        assertEquals("R-03", filtered.get(0).getName());

        UUID otherFleetId = UUID.randomUUID();
        when(robotRepository.findByIdAndFleetId(r1.getId(), otherFleetId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> robotService.getRobotById(r1.getId(), otherFleetId));
    }
}
