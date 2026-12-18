package com.tahelaev.tahelaev.service;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.DispatchOverrideLog;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.dto.DispatchOverrideLogDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.DispatchOverrideLogRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DispatchServiceUS10Test {

    @Mock
    private ParcelRepository parcelRepository;

    @Mock
    private AlertRepository alertRepository;

    @Mock
    private RobotRepository robotRepository;

    @Mock
    private SystemAdminRepository systemAdminRepository;

    @Mock
    private DispatchOverrideLogRepository dispatchOverrideLogRepository;

    @Mock
    private AlertService alertService;

    @Spy
    private ParcelService parcelService = new ParcelService(null, null, null, null, null, null, null, null, event -> { }, null);

    @Spy
    private RobotService robotService = new RobotService(
            null, null, null, null, null, null,
            Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC));

    @Mock
    private FleetLiveUpdatePublisher liveUpdatePublisher;

    @InjectMocks
    private DispatchService dispatchService;

    private UUID fleetId;
    private UUID adminId;
    private Fleet fleet;
    private SystemAdmin systemAdmin;
    private Standard robot1;
    private Standard robot2;

    @BeforeEach
    void setUp() {
        fleetId = UUID.randomUUID();
        adminId = UUID.randomUUID();

        fleet = Fleet.builder()
                .id(fleetId)
                .fleetName("Hospital Alfa")
                .build();

        systemAdmin = SystemAdmin.builder()
                .id(adminId)
                .name("Admin Alfa")
                .email("admin@alfa.test")
                .password("secret")
                .fleet(fleet)
                .build();
        fleet.setSystemAdmin(systemAdmin);

        robot1 = Standard.builder()
                .id(UUID.randomUUID())
                .name("R-01")
                .status(RobotStatus.EN_ROUTE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(80.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .curWeight(2.0f)
                .cargoSpaceLiters(40.0)
                .fleet(fleet)
                .build();

        robot2 = Standard.builder()
                .id(UUID.randomUUID())
                .name("R-02")
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(90.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .curWeight(0.0f)
                .cargoSpaceLiters(40.0)
                .fleet(fleet)
                .build();

        lenient().when(parcelRepository.save(any(Parcel.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @Requirement("TG-17")
    void handleRobotMalfunction_whenParcelAssigned_requeuesPreservingPriorityAndTimestampAndReassigns() {
        LocalDateTime originalCreatedAt = LocalDateTime.of(2026, 12, 1, 10, 0);
        Parcel order = buildParcel(100L, "O-100", ParcelStatus.ASSIGNED, true, originalCreatedAt, 2.0f, false, 1.0f);
        order.setRobot(robot1);
        robot1.setCurrentParcel(order);

        when(robotRepository.findById(robot1.getId())).thenReturn(Optional.of(robot1));
        when(robotRepository.findByFleetIdAndLifecycleAndStatus(fleetId, RobotLifecycle.ACTIVE, RobotStatus.IDLE))
                .thenReturn(List.of(robot2));

        dispatchService.handleRobotMalfunction(robot1.getId(), "Motor stall");

        assertEquals(RobotStatus.OFFLINE, robot1.getStatus());
        assertNull(robot1.getCurrentParcel());
        assertEquals(0.0f, robot1.getCurWeight());

        assertEquals(ParcelStatus.ASSIGNED, order.getStatus());
        assertTrue(order.isUrgent());
        assertEquals(originalCreatedAt, order.getCreatedAt());
        assertEquals(robot2, order.getRobot());
        assertEquals(RobotStatus.EN_ROUTE, robot2.getStatus());
        assertEquals(order, robot2.getCurrentParcel());

        verify(alertService).createAlert(
                eq(fleetId),
                eq(robot1.getId()),
                eq(AlertType.ROBOT_FAILURE),
                eq("Robot failure: R-01"),
                eq(0.0f));
    }

    @Test
    @Requirement("TG-17")
    void handleRobotMalfunction_whenParcelAssignedAndNoOtherRobotEligible_keepsOrderInQueueWithOriginalMetadata() {
        LocalDateTime originalCreatedAt = LocalDateTime.of(2026, 12, 1, 10, 0);
        Parcel order = buildParcel(100L, "O-100", ParcelStatus.ASSIGNED, true, originalCreatedAt, 2.0f, false, 1.0f);
        order.setRobot(robot1);
        robot1.setCurrentParcel(order);

        when(robotRepository.findById(robot1.getId())).thenReturn(Optional.of(robot1));
        when(robotRepository.findByFleetIdAndLifecycleAndStatus(fleetId, RobotLifecycle.ACTIVE, RobotStatus.IDLE))
                .thenReturn(List.of());

        dispatchService.handleRobotMalfunction(robot1.getId(), null);

        assertEquals(RobotStatus.OFFLINE, robot1.getStatus());
        assertEquals(ParcelStatus.CREATED, order.getStatus());
        assertNull(order.getRobot());
        assertTrue(order.isUrgent());
        assertEquals(originalCreatedAt, order.getCreatedAt());

        verify(alertService).createAlert(
                eq(fleetId),
                eq(robot1.getId()),
                eq(AlertType.ROBOT_FAILURE),
                eq("Robot failure: R-01"),
                eq(0.0f));
        ArgumentCaptor<Alert> alertCaptor = ArgumentCaptor.forClass(Alert.class);
        verify(alertRepository).save(alertCaptor.capture());
        assertEquals(AlertType.NO_ROBOTS_AVAILABLE, alertCaptor.getValue().getType());
        assertEquals("No robots available", alertCaptor.getValue().getMessage());
    }

    @Test
    @Requirement("TG-17")
    void handleRobotMalfunction_whenParcelInTransit_marksOrderFailedWithDefaultReasonAndRaisesAlert() {
        Parcel order = buildParcel(100L, "O-100", ParcelStatus.IN_TRANSIT, false, LocalDateTime.now(), 2.0f, false, 1.0f);
        order.setRobot(robot1);
        robot1.setCurrentParcel(order);

        when(robotRepository.findById(robot1.getId())).thenReturn(Optional.of(robot1));

        RobotDto result = dispatchService.reportRobotMalfunction(robot1.getId(), null);

        assertEquals(RobotStatus.OFFLINE, result.getStatus());
        assertNull(robot1.getCurrentParcel());
        assertEquals(ParcelStatus.FAILED, order.getStatus());
        assertEquals("Robot malfunction during delivery", order.getFailureReason());

        verify(alertService).createAlert(
                eq(fleetId),
                eq(robot1.getId()),
                eq(AlertType.ROBOT_FAILURE),
                eq("Robot failure: R-01"),
                eq(0.0f));
    }

    @Test
    @Requirement("TG-17")
    void handleRobotMalfunction_whenRobotHasNoParcel_marksRobotOfflineAndCreatesAlert() {
        robot2.setStatus(RobotStatus.IDLE);
        when(robotRepository.findById(robot2.getId())).thenReturn(Optional.of(robot2));

        dispatchService.handleRobotMalfunction(robot2.getId(), "Sensor fault");

        assertEquals(RobotStatus.OFFLINE, robot2.getStatus());
        verify(alertService).createAlert(
                eq(fleetId),
                eq(robot2.getId()),
                eq(AlertType.ROBOT_FAILURE),
                eq("Robot failure: R-02"),
                eq(0.0f));
    }

    @Test
    @Requirement("TG-17")
    void manualReassign_whenAssignedAndNewRobotEligible_reassignsReleasesOldRobotAndLogsOverride() {
        Parcel order = buildParcel(100L, "O-100", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), 2.0f, false, 1.0f);
        order.setRobot(robot1);
        robot1.setCurrentParcel(order);

        when(parcelRepository.findById(100L)).thenReturn(Optional.of(order));
        when(systemAdminRepository.findById(adminId)).thenReturn(Optional.of(systemAdmin));
        when(robotRepository.findById(robot2.getId())).thenReturn(Optional.of(robot2));

        ParcelDto result = dispatchService.manualReassignAndGetDto(
                100L, robot2.getId(), "R-01 blocked in corridor", adminId);

        assertEquals(ParcelStatus.ASSIGNED, result.getStatus());
        assertEquals(robot2.getId(), result.getRobotId());
        assertEquals(RobotStatus.IDLE, robot1.getStatus());
        assertNull(robot1.getCurrentParcel());
        assertEquals(0.0f, robot1.getCurWeight());
        assertEquals(RobotStatus.EN_ROUTE, robot2.getStatus());
        assertEquals(order, robot2.getCurrentParcel());

        ArgumentCaptor<DispatchOverrideLog> logCaptor = ArgumentCaptor.forClass(DispatchOverrideLog.class);
        verify(dispatchOverrideLogRepository).save(logCaptor.capture());
        DispatchOverrideLog savedLog = logCaptor.getValue();
        assertEquals(order, savedLog.getParcel());
        assertEquals(robot1, savedLog.getPreviousRobot());
        assertEquals(robot2, savedLog.getNewRobot());
        assertEquals(systemAdmin, savedLog.getPerformedBy());
        assertEquals("R-01 blocked in corridor", savedLog.getNote());
        assertNotNull(savedLog.getCreatedAt());
    }

    @Test
    @Requirement("TG-17")
    void manualReassignThreeArgOverload_resolvesFleetAdminAndLogsOverride() {
        Parcel order = buildParcel(100L, "O-100", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), 2.0f, false, 1.0f);
        order.setRobot(robot1);
        robot1.setCurrentParcel(order);

        when(parcelRepository.findById(100L)).thenReturn(Optional.of(order));
        when(systemAdminRepository.findByFleetId(fleetId)).thenReturn(Optional.of(systemAdmin));
        when(robotRepository.findById(robot2.getId())).thenReturn(Optional.of(robot2));

        dispatchService.manualReassign(100L, robot2.getId(), "Manual dispatch");

        assertEquals(robot2, order.getRobot());
        verify(dispatchOverrideLogRepository).save(any(DispatchOverrideLog.class));
    }

    @ParameterizedTest
    @ValueSource(floats = {15.0f, 19.0f, 19.9f})
    @Requirement("TG-17")
    void manualReassign_whenRobotBelowMinimumBattery_throwsBusinessRuleViolation(float battery) {
        Parcel order = buildParcel(100L, "O-100", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), 2.0f, false, 0.5f);
        order.setRobot(robot1);
        robot1.setCurrentParcel(order);

        Standard lowBatteryRobot = Standard.builder()
                .id(UUID.randomUUID())
                .name("R-04")
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(battery)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(40.0)
                .fleet(fleet)
                .build();

        when(parcelRepository.findById(100L)).thenReturn(Optional.of(order));
        when(systemAdminRepository.findById(adminId)).thenReturn(Optional.of(systemAdmin));
        when(robotRepository.findById(lowBatteryRobot.getId())).thenReturn(Optional.of(lowBatteryRobot));

        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class, () ->
                dispatchService.manualReassignAndGetDto(100L, lowBatteryRobot.getId(), "Override", adminId));

        assertEquals("R-04 is below the minimum battery level", ex.getMessage());
        verify(dispatchOverrideLogRepository, never()).save(any());
    }

    @Test
    @Requirement("TG-17")
    void manualReassign_whenRobotAtExactMinimumBatteryBoundary_succeeds() {
        Parcel order = buildParcel(100L, "O-100", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), 2.0f, false, 0.5f);
        order.setRobot(robot1);
        robot1.setCurrentParcel(order);
        robot2.setBattery(20.0f);

        when(parcelRepository.findById(100L)).thenReturn(Optional.of(order));
        when(systemAdminRepository.findById(adminId)).thenReturn(Optional.of(systemAdmin));
        when(robotRepository.findById(robot2.getId())).thenReturn(Optional.of(robot2));

        ParcelDto result = dispatchService.manualReassignAndGetDto(100L, robot2.getId(), "Boundary 20%", adminId);

        assertEquals(robot2.getId(), result.getRobotId());
    }

    @Test
    @Requirement("TG-17")
    void manualReassign_whenBatteryInsufficientForRoundTrip_throwsBusinessRuleViolation() {
        // 30% battery with 2.1 km one-way (4.2 km round trip * 5%/km = 21% drain -> 9% < 10% reserve)
        Parcel order = buildParcel(100L, "O-100", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), 2.0f, false, 2.1f);
        order.setRobot(robot1);
        robot1.setCurrentParcel(order);
        robot2.setBattery(30.0f);

        when(parcelRepository.findById(100L)).thenReturn(Optional.of(order));
        when(systemAdminRepository.findById(adminId)).thenReturn(Optional.of(systemAdmin));
        when(robotRepository.findById(robot2.getId())).thenReturn(Optional.of(robot2));

        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class, () ->
                dispatchService.manualReassignAndGetDto(100L, robot2.getId(), "Too far", adminId));

        assertTrue(ex.getMessage().contains("does not have enough battery for the round trip"));
    }

    @Test
    @Requirement("TG-17")
    void manualReassign_whenBatteryExactForRoundTripBoundary_succeeds() {
        // 30% battery with 2.0 km one-way (4.0 km round trip * 5%/km = 20% drain -> 10% == reserve)
        Parcel order = buildParcel(100L, "O-100", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), 2.0f, false, 2.0f);
        order.setRobot(robot1);
        robot1.setCurrentParcel(order);
        robot2.setBattery(30.0f);

        when(parcelRepository.findById(100L)).thenReturn(Optional.of(order));
        when(systemAdminRepository.findById(adminId)).thenReturn(Optional.of(systemAdmin));
        when(robotRepository.findById(robot2.getId())).thenReturn(Optional.of(robot2));

        ParcelDto result = dispatchService.manualReassignAndGetDto(100L, robot2.getId(), "Exact BR2", adminId);

        assertEquals(robot2.getId(), result.getRobotId());
    }

    @Test
    @Requirement("TG-17")
    void manualReassign_whenWeightExceedsCapacityOrRefrigerationMissing_throwsBusinessRuleViolation() {
        Parcel heavyOrder = buildParcel(101L, "O-101", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), 10.1f, false, 1.0f);
        heavyOrder.setRobot(robot1);
        robot2.setMaxWeight(10.0f);

        when(parcelRepository.findById(101L)).thenReturn(Optional.of(heavyOrder));
        when(systemAdminRepository.findById(adminId)).thenReturn(Optional.of(systemAdmin));
        when(robotRepository.findById(robot2.getId())).thenReturn(Optional.of(robot2));

        assertThrows(BusinessRuleViolationException.class, () ->
                dispatchService.manualReassignAndGetDto(101L, robot2.getId(), "Heavy", adminId));

        Parcel coldOrder = buildParcel(102L, "O-102", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), 1.0f, true, 1.0f);
        coldOrder.setRobot(robot1);
        when(parcelRepository.findById(102L)).thenReturn(Optional.of(coldOrder));

        BusinessRuleViolationException coldEx = assertThrows(BusinessRuleViolationException.class, () ->
                dispatchService.manualReassignAndGetDto(102L, robot2.getId(), "Cold", adminId));
        assertEquals("R-02 is not refrigerated", coldEx.getMessage());

        Refrigerated coldRobot = Refrigerated.builder()
                .id(UUID.randomUUID())
                .name("R-03")
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(95.0f)
                .maxSpeedKm(18.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(35.0)
                .minTempC(2.0f)
                .maxTempC(8.0f)
                .targetTempC(4.0f)
                .currentTempC(4.0f)
                .fleet(fleet)
                .build();
        when(robotRepository.findById(coldRobot.getId())).thenReturn(Optional.of(coldRobot));

        ParcelDto coldReassigned = dispatchService.manualReassignAndGetDto(102L, coldRobot.getId(), "Cold ok", adminId);
        assertEquals(coldRobot.getId(), coldReassigned.getRobotId());
    }

    @Test
    @Requirement("TG-17")
    void manualReassign_whenParcelInTransit_throwsMedicinesAlreadyOnBoard() {
        Parcel order = buildParcel(100L, "O-100", ParcelStatus.IN_TRANSIT, false, LocalDateTime.now(), 2.0f, false, 1.0f);
        order.setRobot(robot1);

        when(parcelRepository.findById(100L)).thenReturn(Optional.of(order));
        when(systemAdminRepository.findById(adminId)).thenReturn(Optional.of(systemAdmin));

        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class, () ->
                dispatchService.manualReassignAndGetDto(100L, robot2.getId(), "Late override", adminId));

        assertEquals("The medicines are already on board", ex.getMessage());
    }

    @Test
    @Requirement("TG-17")
    void manualReassign_whenParcelOrRobotBelongsToDifferentFleet_throwsResourceNotFound() {
        Fleet otherFleet = Fleet.builder().id(UUID.randomUUID()).fleetName("Hospital Beta").build();
        SystemAdmin otherAdmin = SystemAdmin.builder().id(UUID.randomUUID()).fleet(otherFleet).build();
        Standard otherRobot = Standard.builder()
                .id(UUID.randomUUID())
                .name("B-01")
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(90.0f)
                .maxWeight(10.0f)
                .fleet(otherFleet)
                .build();
        Parcel order = buildParcel(100L, "O-100", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), 2.0f, false, 1.0f);
        order.setRobot(robot1);

        when(parcelRepository.findById(100L)).thenReturn(Optional.of(order));
        when(systemAdminRepository.findById(otherAdmin.getId())).thenReturn(Optional.of(otherAdmin));
        when(systemAdminRepository.findById(adminId)).thenReturn(Optional.of(systemAdmin));
        when(robotRepository.findById(otherRobot.getId())).thenReturn(Optional.of(otherRobot));

        assertThrows(ResourceNotFoundException.class, () ->
                dispatchService.manualReassignAndGetDto(100L, robot2.getId(), "Cross-tenant admin", otherAdmin.getId()));

        assertThrows(ResourceNotFoundException.class, () ->
                dispatchService.manualReassignAndGetDto(100L, otherRobot.getId(), "Cross-tenant robot", adminId));
    }

    @Test
    @Requirement("TG-17")
    void reprioritizeOrder_whenChangedToUrgent_dispatchesBeforeOlderNormalOrders() {
        Parcel order1 = buildParcel(1L, "O-1", ParcelStatus.CREATED, false, LocalDateTime.of(2026, 12, 1, 10, 0), 1.0f, false, 1.0f);
        Parcel order3 = buildParcel(3L, "O-3", ParcelStatus.CREATED, false, LocalDateTime.of(2026, 12, 1, 10, 2), 1.0f, false, 1.0f);

        when(parcelRepository.findById(3L)).thenReturn(Optional.of(order3));
        when(systemAdminRepository.findById(adminId)).thenReturn(Optional.of(systemAdmin));
        when(parcelRepository.findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc(fleetId, ParcelStatus.CREATED))
                .thenReturn(List.of(order3, order1));
        // Only robot2 is IDLE, so first dispatched order gets it
        when(robotRepository.findByFleetIdAndLifecycleAndStatus(fleetId, RobotLifecycle.ACTIVE, RobotStatus.IDLE))
                .thenReturn(List.of(robot2))
                .thenReturn(List.of());

        ParcelDto result = dispatchService.reprioritizeOrder(3L, true, adminId);

        assertTrue(result.isUrgent());
        assertEquals(ParcelStatus.ASSIGNED, result.getStatus());
        assertEquals(robot2.getId(), result.getRobotId());
        assertEquals(ParcelStatus.CREATED, order1.getStatus());
        assertFalse(order1.isUrgent());
    }

    @Test
    @Requirement("TG-17")
    void reprioritizeOrder_whenOrderNotWaiting_throwsBusinessRuleViolation() {
        Parcel order = buildParcel(10L, "O-10", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), 1.0f, false, 1.0f);
        when(parcelRepository.findById(10L)).thenReturn(Optional.of(order));

        assertThrows(BusinessRuleViolationException.class, () ->
                dispatchService.reprioritizeOrder(10L, true, null));
    }

    @Test
    @Requirement("TG-17")
    void getReassignmentLogs_returnsMappedAuditEntries() {
        Parcel order = buildParcel(100L, "O-100", ParcelStatus.ASSIGNED, false, LocalDateTime.now(), 1.0f, false, 1.0f);
        LocalDateTime logTime = LocalDateTime.of(2026, 12, 1, 12, 0);
        DispatchOverrideLog log = DispatchOverrideLog.builder()
                .id(UUID.randomUUID())
                .parcel(order)
                .previousRobot(robot1)
                .newRobot(robot2)
                .performedBy(systemAdmin)
                .note("R-01 blocked in corridor")
                .createdAt(logTime)
                .build();

        when(parcelRepository.existsById(100L)).thenReturn(true);
        when(dispatchOverrideLogRepository.findByParcelIdOrderByCreatedAtDesc(100L)).thenReturn(List.of(log));

        List<DispatchOverrideLogDto> logs = dispatchService.getReassignmentLogs(100L);

        assertEquals(1, logs.size());
        assertEquals("R-01 blocked in corridor", logs.get(0).getNote());
        assertEquals(adminId, logs.get(0).getPerformedById());
        assertEquals(robot1.getId(), logs.get(0).getPreviousRobotId());
        assertEquals(robot2.getId(), logs.get(0).getNewRobotId());
        assertEquals(logTime, logs.get(0).getCreatedAt());
    }

    private Parcel buildParcel(
            Long id,
            String trackingCode,
            ParcelStatus status,
            boolean urgent,
            LocalDateTime createdAt,
            float weight,
            boolean needsRefrigeration,
            float distanceKm) {
        return Parcel.builder()
                .id(id)
                .trackingCode(trackingCode)
                .pickupCode("1234")
                .size(Size.M)
                .weight(weight)
                .needsRefrigeration(needsRefrigeration)
                .deliveryAddress("Ward 3")
                .pickupAddress("Main Pharmacy")
                .status(status)
                .isUrgent(urgent)
                .createdAt(createdAt)
                .fleet(fleet)
                .deliveryCost(DeliveryCost.builder().distanceKm(distanceKm).build())
                .build();
    }
}
