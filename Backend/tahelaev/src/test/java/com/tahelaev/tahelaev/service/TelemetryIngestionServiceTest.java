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
import com.tahelaev.tahelaev.fleet.port.VehicleTelemetry;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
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
    private AlertRepository alertRepository;
    @Mock
    private AlertService alertService;
    @Mock
    private DispatchService dispatchService;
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
    }

    @Test
    void assignedParcelAtHubSendsUnlockCommandToSimulator() {
        VehicleTelemetry telemetry = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 90.0f, true, 40.6405, -8.6538, "hub-1", null, 0.0f);

        telemetryIngestionService.onTelemetryReceived(telemetry);

        verify(fleetCommandPort, timeout(2000)).sendUnlockCommand(fleetId, robotId);
        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.ASSIGNED);
    }

    @Test
    void movingEnRouteIncrementsMileageAndCompletesDeliveryAtDestinationHub() {
        // Tick 1: vehicle leaves hub (hubId == null) and moves ~1 km north
        VehicleTelemetry leavingHub = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 88.0f, false, 40.6495, -8.6538, null, null, 20.0f);
        telemetryIngestionService.onTelemetryReceived(leavingHub);

        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.IN_TRANSIT);
        assertThat(robot.getMileageKm()).isGreaterThan(0.9f);
        assertThat(robot.getStatus()).isEqualTo(RobotStatus.EN_ROUTE);
        verify(parcelStatusStream).publishTelemetry(org.mockito.ArgumentMatchers.eq(parcel.getId()), any());

        // Tick 2: vehicle arrives at destination hub (hubId != null, still unlocked until lock command is processed)
        VehicleTelemetry arrivedAtHub = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 85.0f, false, 40.6585, -8.6538, "hub-2", null, 0.0f);
        telemetryIngestionService.onTelemetryReceived(arrivedAtHub);

        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.DELIVERED);
        assertThat(robot.getCurrentParcel()).isNull();
        assertThat(robot.getMileageKm()).isGreaterThan(1.8f);
        verify(fleetCommandPort).sendLockCommand(fleetId, robotId);

        // Tick 3: simulator confirms locked at destination hub
        VehicleTelemetry lockedAtHub = new VehicleTelemetry(
                fleetId, robotId, Instant.now(), 85.0f, true, 40.6585, -8.6538, "hub-2", null, 0.0f);
        telemetryIngestionService.onTelemetryReceived(lockedAtHub);

        assertThat(robot.getStatus()).isEqualTo(RobotStatus.CHARGING);
    }
}