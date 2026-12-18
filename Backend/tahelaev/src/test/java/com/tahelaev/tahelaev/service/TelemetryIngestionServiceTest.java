package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.fleet.port.FleetCommandPort;
import com.tahelaev.tahelaev.fleet.port.VehicleFaultEvent;
import com.tahelaev.tahelaev.fleet.port.VehicleTelemetry;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TelemetryIngestionServiceTest {

    @Mock
    private RobotRepository robotRepository;
    @Mock
    private ParcelRepository parcelRepository;
    @Mock
    private AlertService alertService;
    @Mock
    private DispatchService dispatchService;
    @Mock
    private ParcelService parcelService;
    @Mock
    private RobotService robotService;
    @Mock
    private FleetLiveUpdatePublisher liveUpdatePublisher;
    @Mock
    private FleetCommandPort fleetCommandPort;
    @Mock
    private ParcelStatusStream parcelStatusStream;

    @InjectMocks
    private TelemetryIngestionService telemetryIngestionService;

    private UUID fleetId;
    private UUID robotId;
    private Fleet fleet;
    private Standard robot;
    private Parcel parcel;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(telemetryIngestionService, "fleetCommandPort", fleetCommandPort);
        ReflectionTestUtils.setField(telemetryIngestionService, "parcelStatusStream", parcelStatusStream);
        ReflectionTestUtils.setField(telemetryIngestionService, "unlockDelaySeconds", 0L);
        ReflectionTestUtils.setField(telemetryIngestionService, "clock", Clock.fixed(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC));

        fleetId = UUID.randomUUID();
        robotId = UUID.randomUUID();
        fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();

        robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .battery(90.0f)
                .mileageKm(0.0f)
                .location(new Location(40.6405, -8.6538))
                .fleet(fleet)
                .build();

        parcel = Parcel.builder()
                .id(1L)
                .trackingCode("TL-001")
                .status(ParcelStatus.ASSIGNED)
                .statusHistory(new ArrayList<>())
                .fleet(fleet)
                .robot(robot)
                .build();

        robot.setCurrentParcel(parcel);

        lenient().when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(robot));
        lenient().when(parcelRepository.findById(1L)).thenReturn(Optional.of(parcel));
        lenient().when(robotRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(parcelRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(robotService.toDto(any())).thenReturn(RobotDto.builder().id(robotId).build());
        lenient().doAnswer(inv -> {
            Parcel target = inv.getArgument(0);
            ParcelStatus nextStatus = inv.getArgument(1);
            target.setStatus(nextStatus);
            return null;
        }).when(parcelService).changeStatus(any(Parcel.class), any(ParcelStatus.class));
    }

    @Test
    void assignedParcelAtHubSendsUnlockCommandToSimulator() {
        VehicleTelemetry telemetry = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 90.0f, true, 40.6405, -8.6538, "hub-1", null, 0.0f);

        telemetryIngestionService.onTelemetryReceived(telemetry);

        verify(fleetCommandPort, timeout(2000)).sendUnlockCommand(fleetId, robotId, null, null);
        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.ASSIGNED);
        assertThat(parcel.getPickupLocation()).isNotNull();
    }

    @Test
    void movingEnRouteIncrementsMileageAndCompletesDeliveryAtDestinationHub() {
        // Tick 1: vehicle leaves hub (hubId == null) and moves ~1 km north
        VehicleTelemetry leavingHub = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 88.0f, false, 40.6495, -8.6538, null, null, 20.0f);
        telemetryIngestionService.onTelemetryReceived(leavingHub);

        verify(parcelService).changeStatus(parcel, ParcelStatus.IN_TRANSIT);
        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.IN_TRANSIT);
        assertThat(robot.getMileageKm()).isGreaterThan(0.9f);
        assertThat(robot.getStatus()).isEqualTo(RobotStatus.EN_ROUTE);
        verify(parcelStatusStream).publishTelemetry(eq(parcel.getId()), any());

        // Tick 2: vehicle arrives at destination hub (hubId != null, still unlocked until lock command is processed)
        VehicleTelemetry arrivedAtHub = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 85.0f, false, 40.6585, -8.6538, "hub-2", null, 0.0f);
        telemetryIngestionService.onTelemetryReceived(arrivedAtHub);

        verify(parcelService).changeStatus(parcel, ParcelStatus.DELIVERED);
        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.DELIVERED);
        assertThat(robot.getCurrentParcel()).isNull();
        assertThat(robot.getMileageKm()).isGreaterThan(1.8f);
        verify(fleetCommandPort).sendLockCommand(fleetId, robotId);
        verify(parcelStatusStream, org.mockito.Mockito.times(2)).publishTelemetry(eq(1L), any());

        // Tick 3: simulator confirms locked at destination hub
        VehicleTelemetry lockedAtHub = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 85.0f, true, 40.6585, -8.6538, "hub-2", null, 0.0f);
        telemetryIngestionService.onTelemetryReceived(lockedAtHub);

        assertThat(robot.getStatus()).isEqualTo(RobotStatus.CHARGING);
    }

    @Test
    void secondOrderStaysAssignedAndGetsUnlockedWhenRobotIsParkedAtPreviousDeliveryAddress() {
        // After the first delivery the robot is parked and locked at the patient's address (no hubId)
        robot.setLocation(new Location(40.6300, -8.6600));
        parcel.setDeliveryLocation(new Location(40.6450, -8.6500));
        VehicleTelemetry parkedAtPatient = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 80.0f, true, 40.6300, -8.6600, null, null, 0.0f);

        telemetryIngestionService.onTelemetryReceived(parkedAtPatient);

        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.ASSIGNED);
        verify(parcelService, never()).changeStatus(parcel, ParcelStatus.IN_TRANSIT);
        verify(fleetCommandPort, timeout(2000)).sendUnlockCommand(fleetId, robotId, 40.6450, -8.6500);

        // The simulator accepts the unlock and starts the trip: only now is the parcel in transit
        VehicleTelemetry leaving = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 79.0f, false, 40.6310, -8.6590, null, null, 20.0f);
        telemetryIngestionService.onTelemetryReceived(leaving);

        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.IN_TRANSIT);

        // Arriving at the new address delivers it
        VehicleTelemetry arrived = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 77.0f, true, 40.6450, -8.6500, null, null, 0.0f);
        telemetryIngestionService.onTelemetryReceived(arrived);

        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.DELIVERED);
        assertThat(robot.getCurrentParcel()).isNull();
    }

    @Test
    void parcelWithCoordinatesIsNotDeliveredWhenRobotOnlyPassesAHub() {
        parcel.setStatus(ParcelStatus.IN_TRANSIT);
        parcel.setDeliveryLocation(new Location(40.6600, -8.6400));
        VehicleTelemetry atHub = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 85.0f, false, 40.6495, -8.6538, "hub-2", null, 20.0f);

        telemetryIngestionService.onTelemetryReceived(atHub);

        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.IN_TRANSIT);
        assertThat(robot.getCurrentParcel()).isEqualTo(parcel);
    }

    @Test
    void recalledRobotStaysEnRouteUntilItReportsAHub() {
        robot.setCurrentParcel(null);
        parcel.setRobot(null);
        robot.setReturningToBase(true);

        VehicleTelemetry drivingBack = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 70.0f, true, 40.6450, -8.6538, null, null, 15.0f);
        telemetryIngestionService.onTelemetryReceived(drivingBack);

        assertThat(robot.getStatus()).isEqualTo(RobotStatus.EN_ROUTE);
        assertThat(robot.getReturningToBase()).isTrue();
        verify(dispatchService, never()).processWaitingOrders(any());

        VehicleTelemetry atHub = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 69.0f, true, 40.6405, -8.6538, "hub-1", null, 0.0f);
        telemetryIngestionService.onTelemetryReceived(atHub);

        assertThat(robot.getReturningToBase()).isFalse();
        assertThat(robot.getStatus()).isEqualTo(RobotStatus.CHARGING);
    }

    @Test
    void telemetryWithoutTimestampUsesInjectedClock() {
        VehicleTelemetry noTimestamp = new VehicleTelemetry(
                fleetId, robotId, null, 90.0f, true, 40.6405, -8.6538, "hub-1", null, 0.0f);

        telemetryIngestionService.onTelemetryReceived(noTimestamp);

        assertThat(robot.getLastTelemetryAt()).isEqualTo(LocalDateTime.of(2026, 12, 18, 10, 0));
    }

    @Test
    void ignoresTelemetryForUnknownRobot() {
        UUID unknownRobotId = UUID.randomUUID();
        when(robotRepository.findByIdAndFleetId(unknownRobotId, fleetId)).thenReturn(Optional.empty());

        VehicleTelemetry telemetry = new VehicleTelemetry(
                fleetId, unknownRobotId, null, 95.0f, true, 40.6405, -8.6538, "hub-1", null, 0.0f);

        telemetryIngestionService.onTelemetryReceived(telemetry);

        verify(robotRepository, never()).save(any());
        verify(liveUpdatePublisher, never()).publishEvent(any(), any(), any());
    }

    @Test
    void lowBatteryCreatesAlertWithoutDispatchingWhenBelowMinimumBattery() {
        robot.setCurrentParcel(null);
        parcel.setRobot(null);

        VehicleTelemetry lowBatteryIdle = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 15.0f, true, 40.6405, -8.6538, null, null, 0.0f);

        telemetryIngestionService.onTelemetryReceived(lowBatteryIdle);

        verify(alertService).evaluateLowBattery(robot);
        assertThat(robot.getBattery()).isEqualTo(15.0f);
        verify(dispatchService, never()).processWaitingOrders(any());
        assertThat(robot.getStatus()).isEqualTo(RobotStatus.IDLE);
        assertThat(robot.getLastTelemetryAt()).isNotNull();
    }

    @Test
    void idleRobotWithEnoughBatteryProcessesWaitingOrders() {
        robot.setCurrentParcel(null);
        parcel.setRobot(null);

        VehicleTelemetry idleHealthy = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 80.0f, true, 40.6405, -8.6538, null, null, 0.0f);

        telemetryIngestionService.onTelemetryReceived(idleHealthy);

        verify(dispatchService).processWaitingOrders(fleetId);
        assertThat(robot.getStatus()).isEqualTo(RobotStatus.IDLE);
    }

    @Test
    void pausedRobotDoesNotAdvanceParcelOrChangeStatus() {
        robot.setStatus(RobotStatus.PAUSED);

        VehicleTelemetry telemetry = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 80.0f, false, 40.6495, -8.6538, null, null, 15.0f);

        telemetryIngestionService.onTelemetryReceived(telemetry);

        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.ASSIGNED);
        assertThat(robot.getStatus()).isEqualTo(RobotStatus.PAUSED);
        verify(fleetCommandPort, never()).sendUnlockCommand(any(), any(), any(), any());
    }

    @Test
    void faultEventHandlesFaultRaisedAndCleared() {
        VehicleFaultEvent raised = new VehicleFaultEvent(
                fleetId, robotId, Instant.now(), "FAULT_RAISED", "CRITICAL", "MOTOR_OVERHEAT");
        telemetryIngestionService.onFaultEventReceived(raised);
        verify(dispatchService).handleRobotMalfunction(robotId, "MOTOR_OVERHEAT");

        robot.setStatus(RobotStatus.OFFLINE);
        VehicleFaultEvent cleared = new VehicleFaultEvent(
                fleetId, robotId, Instant.now(), "FAULT_CLEARED", "INFO", null);
        telemetryIngestionService.onFaultEventReceived(cleared);

        assertThat(robot.getStatus()).isEqualTo(RobotStatus.IDLE);
        verify(liveUpdatePublisher, org.mockito.Mockito.times(2)).publishEvent(eq(fleetId), eq("robot-event"), any());
    }

    @Test
    void delayedSeedUnlockSkipsWhenRobotPausedOrHandlesExceptionGracefully() {
        robot.setStatus(RobotStatus.PAUSED);
        ReflectionTestUtils.invokeMethod(telemetryIngestionService, "executeDelayedSeedUnlock", 1L, robotId, fleetId, null, null);
        verify(fleetCommandPort, never()).sendUnlockCommand(fleetId, robotId, null, null);

        robot.setStatus(RobotStatus.EN_ROUTE);
        doThrow(new RuntimeException("broker down")).when(fleetCommandPort).sendUnlockCommand(fleetId, robotId, null, null);
        ReflectionTestUtils.invokeMethod(telemetryIngestionService, "executeDelayedSeedUnlock", 1L, robotId, fleetId, null, null);
        verify(fleetCommandPort).sendUnlockCommand(fleetId, robotId, null, null);
    }
}