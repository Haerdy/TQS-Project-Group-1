package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotRecallRequestDto;
import com.tahelaev.tahelaev.dto.RobotRecallResponseDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.InvalidOperationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DispatchServiceTest {

    @Mock
    private RobotRepository robotRepository;
    @Mock
    private ParcelRepository parcelRepository;
    @Mock
    private AlertService alertService;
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
                alertService,
                robotService,
                liveUpdatePublisher
        );
        fleetId = UUID.randomUUID();
        fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();
    }

    @Test
    @DisplayName("US11 @BR12: Recalling robot with ASSIGNED order requeues order with original priority and creation time")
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

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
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
                RobotRecallRequestDto.builder().confirmed(true).build(),
                null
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
        verify(parcelRepository).save(parcel);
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

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(robotService.toDto(any(Robot.class))).thenReturn(
                RobotDto.builder().id(robotId).name("R-01").status(RobotStatus.EN_ROUTE).returningToBase(true).build());

        RobotRecallResponseDto response = dispatchService.recallRobotWithDetails(
                robotId,
                RobotRecallRequestDto.builder().confirmed(true).build(),
                null
        );

        assertEquals(ParcelStatus.FAILED, parcel.getStatus());
        assertEquals("Recalled by System Admin", parcel.getFailureReason());
        assertNull(parcel.getRobot());
        assertEquals(RobotStatus.EN_ROUTE, robot.getStatus());
        assertTrue(Boolean.TRUE.equals(robot.getReturningToBase()));
        assertNull(robot.getPausedAt());

        assertEquals(ParcelStatus.FAILED, response.getAffectedParcelStatus());
        assertEquals("Recalled by System Admin", response.getFailureReason());
    }

    @Test
    @DisplayName("US11: Recall without confirmation is rejected")
    void recallWithoutConfirmationRejected() {
        UUID robotId = UUID.randomUUID();

        assertThrows(InvalidOperationException.class, () ->
                dispatchService.recallRobotWithDetails(
                        robotId,
                        RobotRecallRequestDto.builder().confirmed(false).build(),
                        null
                ));
    }

    @Test
    @DisplayName("US11: Recall of IDLE or OFFLINE robot is rejected")
    void recallIdleOrOfflineRobotRejected() {
        UUID robotId = UUID.randomUUID();
        Robot idle = Standard.builder()
                .id(robotId)
                .name("R-02")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .fleet(fleet)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(idle));

        assertThrows(InvalidOperationException.class, () ->
                dispatchService.recallRobotWithDetails(
                        robotId,
                        RobotRecallRequestDto.builder().confirmed(true).build(),
                        null
                ));
    }

    @Test
    @DisplayName("BR10: Tenant-scoped recall throws 404 for another fleet's robot")
    void recallScopedToAnotherFleetThrowsNotFound() {
        UUID robotId = UUID.randomUUID();
        UUID callerFleetId = UUID.randomUUID();
        when(robotRepository.findByIdAndFleetId(robotId, callerFleetId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () ->
                dispatchService.recallRobotWithDetails(
                        robotId,
                        RobotRecallRequestDto.builder().confirmed(true).build(),
                        callerFleetId
                ));
    }

    @Test
    @DisplayName("BR12: Robot malfunction takes robot OFFLINE, fails IN_TRANSIT parcel, and raises ROBOT_FAILURE alert")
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
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(robotService.toDto(any(Robot.class))).thenReturn(RobotDto.builder().id(robotId).status(RobotStatus.OFFLINE).build());

        dispatchService.handleRobotMalfunction(robotId, null);

        assertEquals(RobotStatus.OFFLINE, robot.getStatus());
        assertEquals(ParcelStatus.FAILED, parcel.getStatus());
        assertEquals("Robot malfunction during delivery", parcel.getFailureReason());
        verify(alertService).raiseRobotFailureAlert(robot, "Robot malfunction during delivery");
        verify(liveUpdatePublisher).publishEvent(eq(fleetId), eq("robot-malfunction"), any());
    }
}
