package com.tahelaev.tahelaev.service;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.RobotLifecycleLog;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleLogDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleUpdateDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.exception.ConflictException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotLifecycleLogRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional; //
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RobotServiceLifecycleTest {

    private final UUID fleetId = UUID.randomUUID();

    @Mock
    private RobotRepository robotRepository;

    @Mock
    private FleetRepository fleetRepository;

    @Mock
    private AlertService alertService;

    @Mock
    private RobotLifecycleLogRepository robotLifecycleLogRepository;

    @Mock
    private ParcelRepository parcelRepository;

    @Mock
    private FleetLiveUpdatePublisher liveUpdatePublisher;

    private RobotService robotService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC);
        robotService = new RobotService(
                robotRepository,
                fleetRepository,
                alertService,
                robotLifecycleLogRepository,
                parcelRepository,
                liveUpdatePublisher,
                fixedClock
        );
    }

    @ParameterizedTest
    @Requirement("TG-11")
    @CsvSource({
            "REGISTERED, ACTIVE",
            "REGISTERED, RETIRED",
            "ACTIVE, OUT_OF_SERVICE",
            "OUT_OF_SERVICE, ACTIVE",
            "ACTIVE, RETIRED",
            "OUT_OF_SERVICE, RETIRED"
    })
    void allowedLifecycleTransitionsSucceedAndAreLogged(RobotLifecycle from, RobotLifecycle to) {
        UUID robotId = UUID.randomUUID();
        Fleet fleet = Fleet.builder()
                .id(fleetId)
                .fleetName("Hospital Alfa")
                .noOfActiveRobots(from == RobotLifecycle.ACTIVE ? 1 : 0)
                .build();

        Standard robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(from)
                .status(from == RobotLifecycle.ACTIVE ? RobotStatus.IDLE : RobotStatus.OFFLINE)
                .maxSpeedKm(15.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(20.0)
                .fleet(fleet)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(robot));
        when(robotRepository.findByFleetId(fleetId)).thenReturn(List.of(robot));
        when(robotRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(robotLifecycleLogRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RobotLifecycleUpdateDto request = RobotLifecycleUpdateDto.builder()
                .lifecycle(to)
                .changedBy("admin@alfa.test")
                .build();

        RobotDto result = robotService.updateLifecycle(robotId, fleetId, request);

        assertEquals(to, result.getLifecycle());
        if (to == RobotLifecycle.ACTIVE) {
            assertEquals(RobotStatus.IDLE, result.getStatus());
            assertEquals(1, fleet.getNoOfActiveRobots());
        } else {
            assertEquals(RobotStatus.OFFLINE, result.getStatus());
            assertEquals(0, fleet.getNoOfActiveRobots());
        }

        ArgumentCaptor<RobotLifecycleLog> logCaptor = ArgumentCaptor.forClass(RobotLifecycleLog.class);
        verify(robotLifecycleLogRepository).save(logCaptor.capture());
        RobotLifecycleLog savedLog = logCaptor.getValue();
        assertEquals(robot, savedLog.getRobot());
        assertEquals(from, savedLog.getFromLifecycle());
        assertEquals(to, savedLog.getToLifecycle());
        assertEquals("admin@alfa.test", savedLog.getChangedBy());
        assertNotNull(savedLog.getChangedAt());
    }

    @ParameterizedTest
    @Requirement("TG-11")
    @CsvSource({
            "RETIRED, ACTIVE",
            "RETIRED, OUT_OF_SERVICE",
            "RETIRED, REGISTERED",
            "ACTIVE, REGISTERED",
            "OUT_OF_SERVICE, REGISTERED",
            "REGISTERED, REGISTERED",
            "ACTIVE, ACTIVE",
            "OUT_OF_SERVICE, OUT_OF_SERVICE",
            "RETIRED, RETIRED"
    })
    void forbiddenLifecycleTransitionsAreRejected(RobotLifecycle from, RobotLifecycle to) {
        UUID robotId = UUID.randomUUID();
        Standard robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(from)
                .status(RobotStatus.OFFLINE)
                .maxSpeedKm(15.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(20.0)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(robot));

        if (from == to) {
            assertEquals(from, robotService.updateLifecycle(robotId, fleetId, new RobotLifecycleUpdateDto(to))
                    .getLifecycle());
            verify(robotRepository, never()).save(any());
            verify(robotLifecycleLogRepository, never()).save(any());
            return;
        }

        RobotLifecycleUpdateDto request = new RobotLifecycleUpdateDto(to);
        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> robotService.updateLifecycle(robotId, fleetId, request)
        );

        assertEquals("Transition not allowed", ex.getMessage());
        assertEquals(from, robot.getLifecycle());
        verify(robotRepository, never()).save(any());
        verify(robotLifecycleLogRepository, never()).save(any());
    }

    @ParameterizedTest
    @Requirement("TG-11")
    @CsvSource({
            "OUT_OF_SERVICE",
            "RETIRED"
    })
    void robotWithActiveDeliveryCannotBeTakenOutOfServiceOrRetired(RobotLifecycle target) {
        UUID robotId = UUID.randomUUID();
        Parcel activeParcel = Parcel.builder()
                .id(100L)
                .trackingCode("O-100")
                .pickupCode("1234")
                .size(Size.S)
                .weight(1.0f)
                .deliveryAddress("Ward 3")
                .pickupAddress("Pharmacy")
                .status(ParcelStatus.IN_TRANSIT)
                .build();

        Standard robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .currentParcel(activeParcel)
                .maxSpeedKm(15.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(20.0)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(robot));

        RobotLifecycleUpdateDto request = new RobotLifecycleUpdateDto(target);
        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> robotService.updateLifecycle(robotId, fleetId, request)
        );

        assertEquals("Robot has an active delivery", ex.getMessage());
        assertEquals(RobotLifecycle.ACTIVE, robot.getLifecycle());
        verify(robotRepository, never()).save(any());
        verify(robotLifecycleLogRepository, never()).save(any());
    }

    @Test
    @Requirement("TG-11")
    void robotWithoutCurrentParcelCanBeTakenOutOfService() {
        UUID robotId = UUID.randomUUID();
        Standard robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .maxSpeedKm(15.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(20.0)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(robotLifecycleLogRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RobotDto result = robotService.updateLifecycle(robotId, fleetId,
                new RobotLifecycleUpdateDto(RobotLifecycle.OUT_OF_SERVICE));

        assertEquals(RobotLifecycle.OUT_OF_SERVICE, result.getLifecycle());
        assertEquals(RobotStatus.OFFLINE, result.getStatus());
    }

    @Test
    @Requirement("TG-11")
    void getAllowedLifecycleTransitionsReturnsOnlyValidNextStates() {
        UUID robotId = UUID.randomUUID();
        Standard robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.REGISTERED)
                .maxSpeedKm(15.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(20.0)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(robot));

        assertEquals(List.of(RobotLifecycle.ACTIVE, RobotLifecycle.RETIRED),
                robotService.getAllowedLifecycleTransitions(robotId, fleetId));

        robot.setLifecycle(RobotLifecycle.ACTIVE);
        assertEquals(List.of(RobotLifecycle.OUT_OF_SERVICE, RobotLifecycle.RETIRED),
                robotService.getAllowedLifecycleTransitions(robotId, fleetId));

        robot.setLifecycle(RobotLifecycle.OUT_OF_SERVICE);
        assertEquals(List.of(RobotLifecycle.ACTIVE, RobotLifecycle.RETIRED),
                robotService.getAllowedLifecycleTransitions(robotId, fleetId));

        robot.setLifecycle(RobotLifecycle.RETIRED);
        assertEquals(List.of(), robotService.getAllowedLifecycleTransitions(robotId, fleetId));
    }

    @Test
    @Requirement("TG-11")
    void getLifecycleHistoryReturnsLoggedEntries() {
        UUID robotId = UUID.randomUUID();
        Standard robot = Standard.builder().id(robotId).name("R-01").build();
        LocalDateTime now = LocalDateTime.now();
        RobotLifecycleLog entry = RobotLifecycleLog.builder()
                .id(UUID.randomUUID())
                .robot(robot)
                .fromLifecycle(RobotLifecycle.REGISTERED)
                .toLifecycle(RobotLifecycle.ACTIVE)
                .changedBy("admin@alfa.test")
                .changedAt(now)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(robot));
        when(robotLifecycleLogRepository.findByRobotIdOrderByChangedAtDesc(robotId)).thenReturn(List.of(entry));

        List<RobotLifecycleLogDto> history = robotService.getLifecycleHistory(robotId, fleetId);

        assertEquals(1, history.size());
        assertEquals(RobotLifecycle.REGISTERED, history.get(0).getFromLifecycle());
        assertEquals(RobotLifecycle.ACTIVE, history.get(0).getToLifecycle());
        assertEquals("admin@alfa.test", history.get(0).getChangedBy());
        assertEquals(now, history.get(0).getChangedAt());
    }

    @Test
    @Requirement("TG-11")
    void updateLifecycleThrowsWhenRobotNotFound() {
        UUID unknownId = UUID.randomUUID();
        when(robotRepository.findByIdAndFleetId(unknownId, fleetId)).thenReturn(Optional.empty());

        RobotLifecycleUpdateDto request = new RobotLifecycleUpdateDto(RobotLifecycle.ACTIVE);
        assertThrows(
                ResourceNotFoundException.class,
                () -> robotService.updateLifecycle(unknownId, fleetId, request)
        );
    }

    @Test
    @Requirement("TG-11")
    void toDtoMapsRefrigeratedAndLocationFields() {
        UUID fleetId = UUID.randomUUID();
        Fleet fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();
        Refrigerated robot = Refrigerated.builder()
                .id(UUID.randomUUID())
                .name("R-02")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .battery(95.0f)
                .mileageKm(12.5f)
                .maxSpeedKm(18.0f)
                .maxWeight(12.0f)
                .curWeight(2.0f)
                .cargoSpaceLiters(30.0)
                .location(new Location(40.6405, -8.6538))
                .fleet(fleet)
                .minTempC(2.0f)
                .maxTempC(8.0f)
                .targetTempC(4.0f)
                .currentTempC(4.2f)
                .build();

        RobotDto dto = robotService.toDto(robot);

        assertEquals("REFRIGERATED", dto.getRobotType());
        assertEquals(fleetId, dto.getFleetId());
        assertEquals(40.6405, dto.getLocation().getLatitude());
        assertEquals(2.0f, dto.getMinTempC());
        assertEquals(8.0f, dto.getMaxTempC());
        assertEquals(4.0f, dto.getTargetTempC());
        assertEquals(4.2f, dto.getCurrentTempC());
    }

    @ParameterizedTest
    @Requirement("TG-11")
    @CsvSource({
            "CREATED, OUT_OF_SERVICE",
            "CREATED, RETIRED",
            "ASSIGNED, OUT_OF_SERVICE",
            "ASSIGNED, RETIRED",
            "IN_TRANSIT, OUT_OF_SERVICE",
            "IN_TRANSIT, RETIRED"
    })
    void robotWithNonTerminalParcelCannotBeTakenOutOfServiceOrRetired(
            ParcelStatus parcelStatus,
            RobotLifecycle target
    ) {
        UUID robotId = UUID.randomUUID();
        Parcel activeParcel = Parcel.builder()
                .id(102L)
                .trackingCode("O-102")
                .pickupCode("1234")
                .size(Size.S)
                .weight(1.0f)
                .deliveryAddress("Ward 3")
                .pickupAddress("Pharmacy")
                .status(parcelStatus)
                .build();

        Standard robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .currentParcel(activeParcel)
                .maxSpeedKm(15.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(20.0)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(robot));

        RobotLifecycleUpdateDto request = new RobotLifecycleUpdateDto(target);
        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> robotService.updateLifecycle(robotId, fleetId, request)
        );

        assertEquals("Robot has an active delivery", ex.getMessage());
        assertEquals(RobotLifecycle.ACTIVE, robot.getLifecycle());
        verify(robotRepository, never()).save(any());
        verify(robotLifecycleLogRepository, never()).save(any());
    }

    @ParameterizedTest
    @Requirement("TG-11")
    @CsvSource({
            "PAUSED, OUT_OF_SERVICE",
            "PAUSED, RETIRED"
    })
    void pausedRobotWithoutCurrentParcelCanBeTakenOutOfServiceOrRetired(
            RobotStatus status,
            RobotLifecycle target
    ) {
        UUID robotId = UUID.randomUUID();
        Standard robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(status)
                .currentParcel(null)
                .maxSpeedKm(15.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(20.0)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(robotLifecycleLogRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RobotDto result = robotService.updateLifecycle(robotId, fleetId, new RobotLifecycleUpdateDto(target));
        assertEquals(target, result.getLifecycle());
        assertEquals(RobotStatus.OFFLINE, result.getStatus());
    }

    @Test
    @Requirement("TG-11")
    void updateLifecycleDefaultsChangedByToSystemWhenNullOrBlank() {
        UUID robotId = UUID.randomUUID();
        Standard robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.REGISTERED)
                .status(RobotStatus.OFFLINE)
                .maxSpeedKm(15.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(20.0)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(robotLifecycleLogRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Caso 1: changedBy null
        robotService.updateLifecycle(robotId, fleetId, new RobotLifecycleUpdateDto(RobotLifecycle.ACTIVE));

        // Caso 2: changedBy blank ("   ")
        robotService.updateLifecycle(robotId, fleetId, RobotLifecycleUpdateDto.builder()
                .lifecycle(RobotLifecycle.OUT_OF_SERVICE)
                .changedBy("   ")
                .build());

        ArgumentCaptor<RobotLifecycleLog> logCaptor = ArgumentCaptor.forClass(RobotLifecycleLog.class);
        verify(robotLifecycleLogRepository, org.mockito.Mockito.times(2)).save(logCaptor.capture());

        List<RobotLifecycleLog> logs = logCaptor.getAllValues();
        assertEquals("system", logs.get(0).getChangedBy());
        assertEquals("system", logs.get(1).getChangedBy());
    }
}
