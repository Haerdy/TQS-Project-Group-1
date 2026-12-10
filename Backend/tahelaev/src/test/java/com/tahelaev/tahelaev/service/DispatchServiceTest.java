package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotRecallRequestDto;
import com.tahelaev.tahelaev.dto.RobotRecallResponseDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.BadRequestException;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.DispatchOverrideLogRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DispatchServiceTest {

    @Mock
    private RobotRepository robotRepository;
    @Mock
    private ParcelRepository parcelRepository;
    @Mock
    private AlertRepository alertRepository;
    @Mock
    private AlertService alertService;
    @Mock
    private ParcelService parcelService;
    @Mock
    private SystemAdminRepository systemAdminRepository;
    @Mock
    private DispatchOverrideLogRepository dispatchOverrideLogRepository;
    @Mock
    private RobotService robotService;
    @Mock
    private FleetLiveUpdatePublisher liveUpdatePublisher;

    private DispatchService dispatchService;
    private UUID fleetId;
    private Fleet fleet;

    @BeforeEach
    void setUp() {
        dispatchService = new DispatchService(
                robotRepository,
                parcelRepository,
                alertRepository,
                alertService,
                parcelService,
                systemAdminRepository,
                dispatchOverrideLogRepository,
                robotService
        );
        dispatchService.setLiveUpdatePublisher(liveUpdatePublisher);

        fleetId = UUID.randomUUID();
        fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();

        lenient().doAnswer(inv -> {
            Parcel p = inv.getArgument(0);
            p.setStatus(inv.getArgument(1));
            return null;
        }).when(parcelService).changeStatus(any(Parcel.class), any(ParcelStatus.class));
        lenient().when(parcelRepository.save(any(Parcel.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("US11 @BR12: Recalling robot with ASSIGNED order delegates to recallRobot and requeues order when no other robot is eligible")
    void recallRobotWithAssignedOrderRequeuesParcel() {
        UUID robotId = UUID.randomUUID();
        LocalDateTime originalCreatedAt = LocalDateTime.of(2026, 11, 15, 10, 0);
        Parcel parcel = Parcel.builder()
                .id(100L)
                .trackingCode("O-100")
                .status(ParcelStatus.ASSIGNED)
                .isUrgent(true)
                .createdAt(originalCreatedAt)
                .eta(LocalDateTime.of(2026, 11, 15, 10, 30))
                .fleet(fleet)
                .build();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .curWeight(2.5f)
                .currentParcel(parcel)
                .fleet(fleet)
                .build();
        parcel.setRobot(robot);

        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(robot));
        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.findByFleetIdAndLifecycleAndStatus(fleetId, RobotLifecycle.ACTIVE, RobotStatus.IDLE))
                .thenReturn(List.of());
        when(parcelRepository.findById(100L)).thenReturn(Optional.of(parcel));
        when(robotService.toDto(any(Robot.class))).thenAnswer(inv -> {
            Robot r = inv.getArgument(0);
            return RobotDto.builder()
                    .id(r.getId())
                    .name(r.getName())
                    .status(r.getStatus())
                    .returningToBase(Boolean.TRUE.equals(r.getReturningToBase()))
                    .build();
        });

        RobotRecallResponseDto response = dispatchService.recallRobotWithDetails(
                robotId,
                fleetId,
                RobotRecallRequestDto.builder().confirmed(true).build()
        );

        assertEquals(ParcelStatus.CREATED, parcel.getStatus());
        assertTrue(parcel.isUrgent());
        assertEquals(originalCreatedAt, parcel.getCreatedAt());
        assertNull(parcel.getRobot());
        assertNull(parcel.getEta());
        assertNull(parcel.getFailureReason());

        assertEquals(RobotStatus.EN_ROUTE, robot.getStatus());
        assertTrue(Boolean.TRUE.equals(robot.getReturningToBase()));
        assertNull(robot.getCurrentParcel());
        assertEquals(0.0f, robot.getCurWeight());

        assertEquals(ParcelStatus.CREATED, response.getAffectedParcelStatus());
        assertTrue(response.getRobot().isReturningToBase());
        verify(liveUpdatePublisher).publishEvent(eq(fleetId), eq("robot-recalled"), eq(response));
    }

    @Test
    @DisplayName("US11 @BR12: Recalling robot with IN_TRANSIT order marks order Failed with 'Recalled by System Admin'")
    void recallRobotWithInTransitOrderMarksParcelFailed() {
        UUID robotId = UUID.randomUUID();
        Parcel parcel = Parcel.builder()
                .id(100L)
                .trackingCode("O-100")
                .status(ParcelStatus.IN_TRANSIT)
                .fleet(fleet)
                .build();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.PAUSED)
                .pausedAt(LocalDateTime.of(2026, 11, 15, 10, 10))
                .curWeight(1.5f)
                .currentParcel(parcel)
                .fleet(fleet)
                .build();
        parcel.setRobot(robot);

        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(robot));
        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(parcelRepository.findById(100L)).thenReturn(Optional.of(parcel));
        when(robotService.toDto(any(Robot.class))).thenReturn(
                RobotDto.builder().id(robotId).name("R-01").status(RobotStatus.EN_ROUTE).returningToBase(true).build());

        RobotRecallResponseDto response = dispatchService.recallRobotWithDetails(
                robotId,
                fleetId,
                RobotRecallRequestDto.builder().confirmed(true).build()
        );

        assertEquals(ParcelStatus.FAILED, parcel.getStatus());
        assertEquals("Recalled by System Admin", parcel.getFailureReason());
        assertEquals(RobotStatus.EN_ROUTE, robot.getStatus());
        assertTrue(Boolean.TRUE.equals(robot.getReturningToBase()));
        assertNull(robot.getPausedAt());

        assertEquals(ParcelStatus.FAILED, response.getAffectedParcelStatus());
        assertEquals("Recalled by System Admin", response.getFailureReason());
    }

    @Test
    @DisplayName("US11: Recall without confirmation is rejected with BadRequestException")
    void recallWithoutConfirmationRejected() {
        UUID robotId = UUID.randomUUID();

        assertThrows(BadRequestException.class, () ->
                dispatchService.recallRobotWithDetails(
                        robotId,
                        fleetId,
                        RobotRecallRequestDto.builder().confirmed(false).build()
                ));
    }

    @Test
    @DisplayName("US11: Recall of IDLE or non-Active robot is rejected with BusinessRuleViolationException")
    void recallIdleOrInactiveRobotRejected() {
        UUID robotId = UUID.randomUUID();
        Robot idle = Standard.builder()
                .id(robotId)
                .name("R-02")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .fleet(fleet)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.of(idle));

        assertThrows(BusinessRuleViolationException.class, () ->
                dispatchService.recallRobotWithDetails(
                        robotId,
                        fleetId,
                        RobotRecallRequestDto.builder().confirmed(true).build()
                ));

        idle.setLifecycle(RobotLifecycle.OUT_OF_SERVICE);
        idle.setStatus(RobotStatus.EN_ROUTE);
        assertThrows(BusinessRuleViolationException.class, () ->
                dispatchService.recallRobotWithDetails(
                        robotId,
                        fleetId,
                        RobotRecallRequestDto.builder().confirmed(true).build()
                ));
    }

    @Test
    @DisplayName("BR10: Hospital-scoped recall throws 404 for another hospital's robot")
    void recallScopedToAnotherFleetThrowsNotFound() {
        UUID robotId = UUID.randomUUID();
        UUID otherFleetId = UUID.randomUUID();
        when(robotRepository.findByIdAndFleetId(robotId, otherFleetId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () ->
                dispatchService.recallRobotWithDetails(
                        robotId,
                        otherFleetId,
                        RobotRecallRequestDto.builder().confirmed(true).build()
                ));
    }

    @Test
    @DisplayName("BR12: Robot malfunction takes robot OFFLINE, fails IN_TRANSIT parcel, and creates single ROBOT_FAILURE alert")
    void handleRobotMalfunctionInTransitFailsOrderAndRaisesAlert() {
        UUID robotId = UUID.randomUUID();
        Parcel parcel = Parcel.builder()
                .id(200L)
                .trackingCode("O-200")
                .status(ParcelStatus.IN_TRANSIT)
                .fleet(fleet)
                .build();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-02")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .currentParcel(parcel)
                .fleet(fleet)
                .build();
        parcel.setRobot(robot);

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));

        dispatchService.handleRobotMalfunction(robotId, null);

        assertEquals(RobotStatus.OFFLINE, robot.getStatus());
        assertEquals(ParcelStatus.FAILED, parcel.getStatus());
        assertEquals("Robot malfunction during delivery", parcel.getFailureReason());
        verify(alertService).createAlert(fleetId, robotId, AlertType.ROBOT_FAILURE, "Robot failure: R-02", 0.0f);
    }
}
