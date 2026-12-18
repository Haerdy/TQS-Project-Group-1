package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.DispatchOverrideLog;
import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.dto.DispatchOverrideLogDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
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
import com.tahelaev.tahelaev.fleet.port.FleetCommandPort;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.DispatchOverrideLogRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
    @Mock
    private FleetCommandPort fleetCommandPort;

    private DispatchService dispatchService;
    private UUID fleetId;
    private Fleet fleet;
    private SystemAdmin admin;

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
                robotService,
                liveUpdatePublisher,
                fleetCommandPort
        );

        fleetId = UUID.randomUUID();
        fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();
        admin = SystemAdmin.builder().id(UUID.randomUUID()).name("Admin").fleet(fleet).build();

        lenient().doAnswer(inv -> {
            Parcel p = inv.getArgument(0);
            p.setStatus(inv.getArgument(1));
            return null;
        }).when(parcelService).changeStatus(any(Parcel.class), any(ParcelStatus.class));
        lenient().when(parcelService.toDto(any(Parcel.class))).thenAnswer(inv -> {
            Parcel p = inv.getArgument(0);
            return ParcelDto.builder()
                    .id(p.getId())
                    .status(p.getStatus())
                    .robotId(p.getRobot() != null ? p.getRobot().getId() : null)
                    .build();
        });
        lenient().when(robotService.toDto(any(Robot.class))).thenAnswer(inv -> {
            Robot r = inv.getArgument(0);
            return RobotDto.builder().id(r.getId()).name(r.getName()).status(r.getStatus()).build();
        });
        lenient().when(parcelRepository.save(any(Parcel.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        dispatchService.shutdownScheduler();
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
        when(robotRepository.findByFleetId(fleetId))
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
        verify(fleetCommandPort).sendReturnToBaseCommand(fleetId, robotId);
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
        // The return command also resumes the paused vehicle in the simulator.
        verify(fleetCommandPort).sendReturnToBaseCommand(fleetId, robotId);
        verify(fleetCommandPort, never()).sendResumeCommand(any(), any());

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

    @Test
    void dispatchParcelById_andDto_handlesFoundAndMissing() {
        Parcel parcel = Parcel.builder()
                .id(1L).status(ParcelStatus.CREATED).weight(1.0f).fleet(fleet).build();
        when(parcelRepository.findById(1L)).thenReturn(Optional.of(parcel));
        when(robotRepository.findByFleetId(fleetId)).thenReturn(List.of());

        ParcelDto dto = dispatchService.dispatchParcelByIdAndGetDto(1L);
        assertEquals(1L, dto.getId());

        when(parcelRepository.findById(99L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> dispatchService.dispatchParcelById(99L));
    }

    @Test
    void processWaitingOrdersAndGetDtos_mapsResults() {
        Parcel parcel = Parcel.builder().id(2L).status(ParcelStatus.CREATED).weight(1.0f).fleet(fleet).build();
        when(parcelRepository.findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc(fleetId, ParcelStatus.CREATED))
                .thenReturn(List.of(parcel));
        when(robotRepository.findByFleetId(fleetId)).thenReturn(List.of());

        List<ParcelDto> result = dispatchService.processWaitingOrdersAndGetDtos(fleetId);
        assertEquals(1, result.size());
        assertEquals(2L, result.get(0).getId());
    }

    @Test
    void dispatchOrder_returnsFalseForNullOrNonCreatedOrNullFleet_andSetsPickupWhenEligible() {
        assertFalse(dispatchService.dispatchOrder(null));
        assertFalse(dispatchService.dispatchOrder(Parcel.builder().status(ParcelStatus.CREATED).fleet(null).build()));
        assertFalse(dispatchService.dispatchOrder(Parcel.builder().status(ParcelStatus.ASSIGNED).fleet(fleet).build()));

        Robot robot = Standard.builder()
                .id(UUID.randomUUID()).name("R-1").fleet(fleet)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(90.0f).maxWeight(10.0f).curWeight(0.0f)
                .location(new Location(40.63, -8.65))
                .build();
        Parcel parcel = Parcel.builder()
                .id(10L).status(ParcelStatus.CREATED).weight(2.0f)
                .deliveryCost(DeliveryCost.builder().distanceKm(1.0f).build()).fleet(fleet).build();
        when(robotRepository.findByFleetId(fleetId)).thenReturn(List.of(robot));

        assertTrue(dispatchService.dispatchOrder(parcel));
        assertNotNull(parcel.getPickupLocation());
        assertEquals(40.63, parcel.getPickupLocation().getLatitude());
        assertEquals(ParcelStatus.ASSIGNED, parcel.getStatus());
    }

    @Test
    void malfunctionAndRecall_additionalBranches() {
        UUID missingId = UUID.randomUUID();
        when(robotRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> dispatchService.handleRobotMalfunction(missingId, "err"));

        UUID deliveredRobotId = UUID.randomUUID();
        Parcel delivered = Parcel.builder().id(5L).status(ParcelStatus.DELIVERED).fleet(fleet).build();
        Robot deliveredRobot = Standard.builder()
                .id(deliveredRobotId).name("R-5").fleet(fleet).status(RobotStatus.EN_ROUTE).currentParcel(delivered).build();
        when(robotRepository.findById(deliveredRobotId)).thenReturn(Optional.of(deliveredRobot));
        dispatchService.handleRobotMalfunction(deliveredRobotId, "err");
        assertEquals(RobotStatus.OFFLINE, deliveredRobot.getStatus());
        assertNull(deliveredRobot.getCurrentParcel());
        verify(parcelRepository, never()).save(delivered);

        UUID reportMissingId = UUID.randomUUID();
        Robot r6 = Standard.builder().id(reportMissingId).name("R-6").fleet(fleet).status(RobotStatus.IDLE).build();
        when(robotRepository.findById(reportMissingId)).thenReturn(Optional.of(r6)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> dispatchService.reportRobotMalfunction(reportMissingId, "x"));

        assertThrows(BadRequestException.class,
                () -> dispatchService.recallRobotWithDetails(UUID.randomUUID(), fleetId, null));

        UUID r1Id = UUID.randomUUID();
        Robot r1 = Standard.builder()
                .id(r1Id).name("R-1").fleet(fleet)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE).currentParcel(null).build();
        when(robotRepository.findByIdAndFleetId(r1Id, fleetId)).thenReturn(Optional.of(r1));
        when(robotRepository.findById(r1Id)).thenReturn(Optional.of(r1));
        RobotRecallResponseDto resp1 = dispatchService.recallRobotWithDetails(
                r1Id, fleetId, RobotRecallRequestDto.builder().confirmed(true).reason("  ").build());
        assertEquals("No active order affected", resp1.getOrderOutcome());

        UUID r2Id = UUID.randomUUID();
        UUID r3Id = UUID.randomUUID();
        Parcel pAssigned = Parcel.builder().id(20L).status(ParcelStatus.ASSIGNED).weight(1.0f).fleet(fleet).build();
        Robot r2 = Standard.builder()
                .id(r2Id).name("R-2").fleet(fleet)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE).currentParcel(pAssigned).build();
        Robot r3 = Standard.builder()
                .id(r3Id).name("R-3").fleet(fleet)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(90.0f).maxWeight(10.0f).curWeight(0.0f).build();
        pAssigned.setRobot(r2);
        when(robotRepository.findByIdAndFleetId(r2Id, fleetId)).thenReturn(Optional.of(r2));
        when(robotRepository.findById(r2Id)).thenReturn(Optional.of(r2));
        when(robotRepository.findByFleetId(fleetId)).thenReturn(List.of(r3));
        when(parcelRepository.findById(20L)).thenReturn(Optional.of(pAssigned));
        RobotRecallResponseDto resp2 = dispatchService.recallRobotWithDetails(
                r2Id, fleetId, RobotRecallRequestDto.builder().confirmed(true).reason("Custom reason").build());
        assertEquals("Order requeued and reassigned to next eligible robot", resp2.getOrderOutcome());

        UUID r4Id = UUID.randomUUID();
        Parcel pCancelled = Parcel.builder().id(21L).status(ParcelStatus.CANCELLED).fleet(fleet).build();
        Robot r4 = Standard.builder()
                .id(r4Id).name("R-4").fleet(fleet)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE).currentParcel(pCancelled).build();
        when(robotRepository.findByIdAndFleetId(r4Id, fleetId)).thenReturn(Optional.of(r4));
        when(robotRepository.findById(r4Id)).thenReturn(Optional.of(r4));
        when(parcelRepository.findById(21L)).thenReturn(Optional.of(pCancelled));
        RobotRecallResponseDto resp3 = dispatchService.recallRobotWithDetails(
                r4Id, fleetId, RobotRecallRequestDto.builder().confirmed(true).build());
        assertEquals("Order detached from robot", resp3.getOrderOutcome());
    }

    @Test
    void manualReassign_reprioritize_logs_eligibility_andDelayedUnlockBranches() throws Exception {
        when(parcelRepository.findById(99L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> dispatchService.manualReassignAndGetDto(99L, UUID.randomUUID(), "n", null));

        Parcel noFleet = Parcel.builder().id(1L).status(ParcelStatus.ASSIGNED).fleet(null).build();
        when(parcelRepository.findById(1L)).thenReturn(Optional.of(noFleet));
        assertThrows(ResourceNotFoundException.class,
                () -> dispatchService.manualReassignAndGetDto(1L, UUID.randomUUID(), "n", null));

        Parcel delivered = Parcel.builder().id(2L).status(ParcelStatus.DELIVERED).fleet(fleet).build();
        when(parcelRepository.findById(2L)).thenReturn(Optional.of(delivered));
        when(systemAdminRepository.findByFleetId(fleetId)).thenReturn(Optional.of(admin));
        assertThrows(BusinessRuleViolationException.class,
                () -> dispatchService.manualReassignAndGetDto(2L, UUID.randomUUID(), "n", null));

        UUID missingRobotId = UUID.randomUUID();
        Parcel assigned = Parcel.builder().id(3L).status(ParcelStatus.ASSIGNED).weight(1.0f).fleet(fleet).build();
        when(parcelRepository.findById(3L)).thenReturn(Optional.of(assigned));
        when(robotRepository.findById(missingRobotId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> dispatchService.manualReassignAndGetDto(3L, missingRobotId, "n", null));

        UUID sameRobotId = UUID.randomUUID();
        Robot sameRobot = Standard.builder().id(sameRobotId).name("R-SAME").fleet(fleet).build();
        assigned.setRobot(sameRobot);
        when(robotRepository.findById(sameRobotId)).thenReturn(Optional.of(sameRobot));
        assertThrows(BusinessRuleViolationException.class,
                () -> dispatchService.manualReassignAndGetDto(3L, sameRobotId, "n", null));

        UUID unavailableId = UUID.randomUUID();
        Robot unavailable = Standard.builder()
                .id(unavailableId).name("R-OFF").fleet(fleet)
                .lifecycle(RobotLifecycle.OUT_OF_SERVICE).status(RobotStatus.OFFLINE).build();
        when(robotRepository.findById(unavailableId)).thenReturn(Optional.of(unavailable));
        assertThrows(BusinessRuleViolationException.class,
                () -> dispatchService.manualReassignAndGetDto(3L, unavailableId, "n", null));

        SystemAdmin adminNoFleet = SystemAdmin.builder().id(UUID.randomUUID()).name("A").fleet(null).build();
        Parcel parcel4 = Parcel.builder().id(4L).status(ParcelStatus.CREATED).weight(1.0f).fleet(fleet).build();
        Robot target = Standard.builder()
                .id(UUID.randomUUID()).name("R-OK").fleet(fleet)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .battery(90.0f).maxWeight(10.0f).curWeight(0.0f)
                .location(new Location(40.6, -8.6)).build();
        when(parcelRepository.findById(4L)).thenReturn(Optional.of(parcel4));
        when(systemAdminRepository.findById(adminNoFleet.getId())).thenReturn(Optional.of(adminNoFleet));
        when(systemAdminRepository.findByFleetId(fleetId)).thenReturn(Optional.of(adminNoFleet));
        when(robotRepository.findById(target.getId())).thenReturn(Optional.of(target));
        assertEquals(ParcelStatus.ASSIGNED,
                dispatchService.manualReassignAndGetDto(4L, target.getId(), "ok", adminNoFleet.getId()).getStatus());

        when(parcelRepository.findById(99L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> dispatchService.reprioritizeOrder(99L, true, null));
        when(parcelRepository.findById(1L)).thenReturn(Optional.of(Parcel.builder().id(1L).status(ParcelStatus.CREATED).fleet(null).build()));
        assertThrows(ResourceNotFoundException.class, () -> dispatchService.reprioritizeOrder(1L, true, null));

        when(parcelRepository.existsById(99L)).thenReturn(false);
        assertThrows(ResourceNotFoundException.class, () -> dispatchService.getReassignmentLogs(99L));

        Parcel p = Parcel.builder().id(10L).fleet(fleet).build();
        Robot r = Standard.builder().id(UUID.randomUUID()).build();
        DispatchOverrideLog log = DispatchOverrideLog.builder()
                .id(UUID.randomUUID()).parcel(p).previousRobot(null).newRobot(r)
                .performedBy(admin).note("first assign").createdAt(LocalDateTime.now()).build();
        when(parcelRepository.existsById(10L)).thenReturn(true);
        when(dispatchOverrideLogRepository.findByParcelIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(log));
        List<DispatchOverrideLogDto> logs = dispatchService.getReassignmentLogs(10L);
        assertEquals(1, logs.size());
        assertNull(logs.get(0).getPreviousRobotId());

        assertFalse(dispatchService.isEligible(
                Standard.builder().lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.CHARGING)
                        .battery(80.0f).maxWeight(10.0f).curWeight(0.0f).build(),
                Parcel.builder().weight(0.0f).build(), 0.0));
        assertTrue(dispatchService.isEligible(
                Refrigerated.builder().lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                        .battery(80.0f).maxWeight(10.0f).curWeight(0.0f).build(),
                Parcel.builder().weight(1.0f).needsRefrigeration(true).build(), 2.0));
        assertEquals(0.0, DispatchService.distanceToPickupKm(null, new Location(40.6, -8.6)));
        assertFalse(dispatchService.isEligible(
                Standard.builder().lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                        .battery(80.0f).maxWeight(10.0f).curWeight(0.0f)
                        .currentParcel(Parcel.builder().id(77L).build()).build(),
                Parcel.builder().id(78L).weight(1.0f).build(), 0.0));
        assertEquals(0.0, DispatchService.distanceToPickupKm(new Location(null, -8.6), new Location(40.6, -8.6)));
        assertTrue(DispatchService.distanceToPickupKm(new Location(40.63, -8.65), new Location(40.64, -8.65)) > 0.0);

        Method delayedUnlock = DispatchService.class.getDeclaredMethod(
                "executeDelayedUnlock", Long.class, UUID.class, UUID.class);
        delayedUnlock.setAccessible(true);
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder().id(robotId).build();

        when(parcelRepository.findById(1L)).thenReturn(Optional.empty());
        delayedUnlock.invoke(dispatchService, 1L, robotId, fleetId);

        when(parcelRepository.findById(2L)).thenReturn(Optional.of(
                Parcel.builder().id(2L).status(ParcelStatus.IN_TRANSIT).robot(robot).build()));
        delayedUnlock.invoke(dispatchService, 2L, robotId, fleetId);

        when(parcelRepository.findById(3L)).thenReturn(Optional.of(
                Parcel.builder().id(3L).status(ParcelStatus.ASSIGNED)
                        .robot(Standard.builder().id(UUID.randomUUID()).build()).build()));
        delayedUnlock.invoke(dispatchService, 3L, robotId, fleetId);

        when(parcelRepository.findById(4L)).thenReturn(Optional.of(
                Parcel.builder().id(4L).status(ParcelStatus.ASSIGNED).robot(robot).build()));
        delayedUnlock.invoke(dispatchService, 4L, robotId, fleetId);
        verify(fleetCommandPort).sendUnlockCommand(fleetId, robotId, null, null);

        doThrow(new RuntimeException("MQTT down")).when(fleetCommandPort).sendUnlockCommand(fleetId, robotId, null, null);
        assertDoesNotThrow(() -> delayedUnlock.invoke(dispatchService, 4L, robotId, fleetId));
        verify(fleetCommandPort, times(2)).sendUnlockCommand(fleetId, robotId, null, null);
    }
}