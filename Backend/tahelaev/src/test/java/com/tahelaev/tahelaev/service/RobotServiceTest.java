package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.LocationDto;
import com.tahelaev.tahelaev.dto.RobotCreateRequestDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleUpdateDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.dto.RobotUpdateRequestDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.exception.ConflictException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.fleet.port.FleetCommandPort;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotLifecycleLogRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RobotServiceTest {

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

    @Mock
    private FleetCommandPort fleetCommandPort;

    private Clock fixedClock;
    private RobotService robotService;

    private UUID fleetAlphaId;
    private UUID fleetBetaId;
    private Fleet fleetAlpha;
    private Fleet fleetBeta;

    @BeforeEach
    void setUp() {
        fixedClock = Clock.fixed(Instant.parse("2026-11-15T10:15:00Z"), ZoneOffset.UTC);
        robotService = new RobotService(
                robotRepository,
                fleetRepository,
                alertService,
                robotLifecycleLogRepository,
                parcelRepository,
                liveUpdatePublisher,
                fixedClock,
                fleetCommandPort
        );
        fleetAlphaId = UUID.randomUUID();
        fleetBetaId = UUID.randomUUID();
        fleetAlpha = Fleet.builder().id(fleetAlphaId).fleetName("Hospital Alfa").robots(new ArrayList<>()).build();
        fleetBeta = Fleet.builder().id(fleetBetaId).fleetName("Hospital Beta").robots(new ArrayList<>()).build();
    }

    @Test
    void registerRobot_refrigerated_setsRegisteredOfflineAndFullBattery() {
        RobotCreateRequestDto request = RobotCreateRequestDto.builder()
                .name("R-01")
                .model("MedBot M2")
                .fleetId(fleetAlphaId)
                .robotType("Refrigerated")
                .maxWeight(10.0f)
                .build();

        when(fleetRepository.findById(fleetAlphaId)).thenReturn(Optional.of(fleetAlpha));
        when(robotRepository.existsByFleetIdAndNameIgnoreCase(fleetAlphaId, "R-01")).thenReturn(false);
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> {
            Robot saved = inv.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });
        when(robotRepository.findByFleetId(fleetAlphaId)).thenReturn(List.of());

        RobotDto result = robotService.registerRobot(request);

        assertNotNull(result.getId());
        assertEquals("R-01", result.getName());
        assertEquals("MedBot M2", result.getModel());
        assertEquals("REFRIGERATED", result.getRobotType());
        assertEquals(RobotLifecycle.REGISTERED, result.getLifecycle());
        assertEquals(RobotStatus.OFFLINE, result.getStatus());
        assertEquals(100.0f, result.getBattery());
        assertEquals(10.0f, result.getMaxWeight());
        assertEquals(2.0f, result.getMinTempC());
        assertEquals(8.0f, result.getMaxTempC());
        assertEquals(4.0f, result.getTargetTempC());
    }

    @Test
    void registerRobot_baseTypeAlias_createsStandardRobot() {
        RobotCreateRequestDto request = RobotCreateRequestDto.builder()
                .name("R-02")
                .model("MedBot S1")
                .fleetId(fleetAlphaId)
                .robotType("Base")
                .maxWeight(0.1f)
                .build();

        when(fleetRepository.findById(fleetAlphaId)).thenReturn(Optional.of(fleetAlpha));
        when(robotRepository.existsByFleetIdAndNameIgnoreCase(fleetAlphaId, "R-02")).thenReturn(false);
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(robotRepository.findByFleetId(fleetAlphaId)).thenReturn(List.of());

        RobotDto result = robotService.registerRobot(request);

        assertEquals("STANDARD", result.getRobotType());
        assertEquals(0.1f, result.getMaxWeight());
    }

    @ParameterizedTest
    @ValueSource(floats = {-1.0f, 0.0f})
    void registerRobot_nonPositivePayloadCapacity_isRejected(float invalidCapacity) {
        RobotCreateRequestDto request = RobotCreateRequestDto.builder()
                .name("R-01")
                .fleetId(fleetAlphaId)
                .robotType("STANDARD")
                .maxWeight(invalidCapacity)
                .build();

        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class,
                () -> robotService.registerRobot(request));
        assertEquals("Payload capacity must be greater than 0", ex.getMessage());
        verify(robotRepository, never()).save(any());
    }

    @Test
    void registerRobot_invalidType_isRejected() {
        RobotCreateRequestDto request = RobotCreateRequestDto.builder()
                .name("R-01")
                .fleetId(fleetAlphaId)
                .robotType("FLYING")
                .maxWeight(5.0f)
                .build();

        when(fleetRepository.findById(fleetAlphaId)).thenReturn(Optional.of(fleetAlpha));
        when(robotRepository.existsByFleetIdAndNameIgnoreCase(fleetAlphaId, "R-01")).thenReturn(false);

        assertThrows(BusinessRuleViolationException.class, () -> robotService.registerRobot(request));
        verify(robotRepository, never()).save(any());
    }

    @Test
    void registerRobot_duplicateNameInSameHospital_isRejectedButAllowedInAnotherHospital() {
        RobotCreateRequestDto alphaReq = RobotCreateRequestDto.builder()
                .name("R-01")
                .fleetId(fleetAlphaId)
                .robotType("STANDARD")
                .maxWeight(10.0f)
                .build();

        when(fleetRepository.findById(fleetAlphaId)).thenReturn(Optional.of(fleetAlpha));
        when(robotRepository.existsByFleetIdAndNameIgnoreCase(fleetAlphaId, "R-01")).thenReturn(true);

        assertThrows(BusinessRuleViolationException.class, () -> robotService.registerRobot(alphaReq));

        RobotCreateRequestDto betaReq = RobotCreateRequestDto.builder()
                .name("R-01")
                .fleetId(fleetBetaId)
                .robotType("STANDARD")
                .maxWeight(10.0f)
                .build();

        when(fleetRepository.findById(fleetBetaId)).thenReturn(Optional.of(fleetBeta));
        when(robotRepository.existsByFleetIdAndNameIgnoreCase(fleetBetaId, "R-01")).thenReturn(false);
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(robotRepository.findByFleetId(fleetBetaId)).thenReturn(List.of());

        RobotDto betaRobot = robotService.registerRobot(betaReq);
        assertEquals("R-01", betaRobot.getName());
        assertEquals(fleetBetaId, betaRobot.getFleetId());
    }

    @Test
    void updateRobot_attemptToEditOperationalStatus_isRejectedAndStatusUnchanged() {
        UUID robotId = UUID.randomUUID();
        Robot existing = Standard.builder()
                .id(robotId)
                .name("R-01")
                .model("MedBot S1")
                .fleet(fleetAlpha)
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .maxWeight(10.0f)
                .maxSpeedKm(20.0f)
                .cargoSpaceLiters(40.0)
                .build();

        RobotUpdateRequestDto update = RobotUpdateRequestDto.builder()
                .status(RobotStatus.CHARGING)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetAlphaId)).thenReturn(Optional.of(existing));

        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class,
                () -> robotService.updateRobot(robotId, fleetAlphaId, update));
        assertEquals("Operational status cannot be edited manually", ex.getMessage());
        assertEquals(RobotStatus.IDLE, existing.getStatus());
        verify(robotRepository, never()).save(any());
    }

    @Test
    void updateRobot_validEditableFields_updatesRobot() {
        UUID robotId = UUID.randomUUID();
        Robot existing = Standard.builder()
                .id(robotId)
                .name("R-01")
                .model("MedBot S1")
                .fleet(fleetAlpha)
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .maxWeight(10.0f)
                .maxSpeedKm(20.0f)
                .cargoSpaceLiters(40.0)
                .build();

        RobotUpdateRequestDto update = RobotUpdateRequestDto.builder()
                .name("R-01-PRO")
                .model("MedBot S2")
                .maxWeight(12.5f)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetAlphaId)).thenReturn(Optional.of(existing));
        when(robotRepository.existsByFleetIdAndNameIgnoreCaseAndIdNot(fleetAlphaId, "R-01-PRO", robotId))
                .thenReturn(false);
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto updated = robotService.updateRobot(robotId, fleetAlphaId, update);

        assertEquals("R-01-PRO", updated.getName());
        assertEquals("MedBot S2", updated.getModel());
        assertEquals(12.5f, updated.getMaxWeight());
        assertEquals(RobotStatus.IDLE, updated.getStatus());
    }

    @Test
    void updateRobot_otherHospital_throwsNotFound() {
        UUID robotId = UUID.randomUUID();
        RobotUpdateRequestDto updateReq = RobotUpdateRequestDto.builder().name("X").build();
        when(robotRepository.findByIdAndFleetId(robotId, fleetAlphaId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> robotService.updateRobot(robotId, fleetAlphaId, updateReq));
    }

    @Test
    void getFleetRobots_filtersByBaseTypeStatusAndSearch() {
        Robot r1 = Refrigerated.builder()
                .id(UUID.randomUUID()).name("R-01").model("MedBot M2")
                .fleet(fleetAlpha).status(RobotStatus.IDLE).lifecycle(RobotLifecycle.ACTIVE).maxWeight(10.0f)
                .maxSpeedKm(18.0f).cargoSpaceLiters(35.0).build();
        Robot r2 = Standard.builder()
                .id(UUID.randomUUID()).name("R-02").model("MedBot S1")
                .fleet(fleetAlpha).status(RobotStatus.CHARGING).lifecycle(RobotLifecycle.ACTIVE).maxWeight(10.0f)
                .maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();
        Robot r3 = Standard.builder()
                .id(UUID.randomUUID()).name("R-03").model("MedBot S2")
                .fleet(fleetAlpha).status(RobotStatus.IDLE).lifecycle(RobotLifecycle.ACTIVE).maxWeight(10.0f)
                .maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();

        when(robotRepository.findByFleetId(fleetAlphaId)).thenReturn(List.of(r1, r2, r3));

        List<RobotDto> filtered = robotService.getFleetRobots(fleetAlphaId, "Base", RobotStatus.IDLE, null, null);
        assertEquals(1, filtered.size());
        assertEquals("R-03", filtered.get(0).getName());

        List<RobotDto> searchedByModel = robotService.getFleetRobots(fleetAlphaId, null, null, null, "m2");
        assertEquals(1, searchedByModel.size());
        assertEquals("R-01", searchedByModel.get(0).getName());
    }

    @Test
    void deleteRobot_registeredRobotIsDeleted_activeRobotIsRejected() {
        UUID r4Id = UUID.randomUUID();
        Robot r4 = Standard.builder()
                .id(r4Id).name("R-04").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.REGISTERED).status(RobotStatus.OFFLINE)
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();
        fleetAlpha.getRobots().add(r4);

        when(robotRepository.findByIdAndFleetId(r4Id, fleetAlphaId)).thenReturn(Optional.of(r4));
        when(robotRepository.findByFleetId(fleetAlphaId)).thenReturn(List.of());

        robotService.deleteRobot(r4Id, fleetAlphaId);

        verify(robotRepository).delete(r4);
        verify(robotRepository).flush();
        verify(fleetRepository).save(fleetAlpha);
        assertEquals(0, fleetAlpha.getNoOfRobots());

        UUID r1Id = UUID.randomUUID();
        Robot r1 = Standard.builder()
                .id(r1Id).name("R-01").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();

        when(robotRepository.findByIdAndFleetId(r1Id, fleetAlphaId)).thenReturn(Optional.of(r1));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> robotService.deleteRobot(r1Id, fleetAlphaId));
        assertEquals("Retire this robot instead", ex.getMessage());
        verify(robotRepository, never()).delete(r1);
    }

    @Test
    void deleteRobot_otherHospital_throwsNotFound() {
        UUID robotId = UUID.randomUUID();
        when(robotRepository.findByIdAndFleetId(robotId, fleetAlphaId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> robotService.deleteRobot(robotId, fleetAlphaId));
    }

    @Test
    void updateLifecycle_otherHospital_throwsNotFound() {
        UUID robotId = UUID.randomUUID();
        RobotLifecycleUpdateDto activateReq = RobotLifecycleUpdateDto.builder().lifecycle(RobotLifecycle.ACTIVE).build();
        when(robotRepository.findByIdAndFleetId(robotId, fleetAlphaId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> robotService.updateLifecycle(robotId, fleetAlphaId, activateReq));
    }

    @Test
    void updateLifecycle_forbiddenTransitionAndActiveDelivery_throwConflict() {
        UUID retiredId = UUID.randomUUID();
        Robot retired = Standard.builder()
                .id(retiredId).name("R-99").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.RETIRED).status(RobotStatus.OFFLINE)
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();
        RobotLifecycleUpdateDto activateReq = RobotLifecycleUpdateDto.builder().lifecycle(RobotLifecycle.ACTIVE).build();

        when(robotRepository.findByIdAndFleetId(retiredId, fleetAlphaId)).thenReturn(Optional.of(retired));

        ConflictException forbiddenEx = assertThrows(ConflictException.class,
                () -> robotService.updateLifecycle(retiredId, fleetAlphaId, activateReq));
        assertEquals("Transition not allowed", forbiddenEx.getMessage());

        UUID activeId = UUID.randomUUID();
        Robot busy = Standard.builder()
                .id(activeId).name("R-10").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .currentParcel(Parcel.builder().id(1L).build())
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();
        RobotLifecycleUpdateDto oosReq = RobotLifecycleUpdateDto.builder().lifecycle(RobotLifecycle.OUT_OF_SERVICE).build();

        when(robotRepository.findByIdAndFleetId(activeId, fleetAlphaId)).thenReturn(Optional.of(busy));

        ConflictException deliveryEx = assertThrows(ConflictException.class,
                () -> robotService.updateLifecycle(activeId, fleetAlphaId, oosReq));
        assertEquals("Robot has an active delivery", deliveryEx.getMessage());
    }

    @Test
    void pauseAndResumeRobot_scopedToHospital() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId).name("R-01").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetAlphaId)).thenReturn(Optional.of(robot));
        when(robotRepository.findByIdAndFleetId(robotId, fleetBetaId)).thenReturn(Optional.empty());
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        assertEquals(RobotStatus.PAUSED, robotService.pauseRobot(robotId, fleetAlphaId).getStatus());
        assertEquals(RobotStatus.EN_ROUTE, robotService.resumeRobot(robotId, fleetAlphaId).getStatus());

        assertThrows(ResourceNotFoundException.class, () -> robotService.pauseRobot(robotId, fleetBetaId));
        assertThrows(ResourceNotFoundException.class, () -> robotService.resumeRobot(robotId, fleetBetaId));
    }

    @Test
    void updateTelemetry_idleRobotBelow20PercentGoesToChargingEvenIfStatusIdleIsSent() {
        UUID robotId = UUID.randomUUID();
        Robot r2 = Standard.builder()
                .id(robotId).name("R-02").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE).battery(25.0f)
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();

        RobotTelemetryDto telemetry = RobotTelemetryDto.builder()
                .status(RobotStatus.IDLE)
                .battery(19.0f)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(r2));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto updated = robotService.updateTelemetry(robotId, telemetry);

        assertEquals(RobotStatus.CHARGING, updated.getStatus());
        verify(alertService).createAlert(eq(fleetAlphaId), eq(robotId), eq(AlertType.LOW_BATTERY), any(), eq(19.0f));
    }

    @Test
    void updateTelemetry_nonActiveRobotIsNotSimulated() {
        UUID robotId = UUID.randomUUID();
        Robot r5 = Standard.builder()
                .id(robotId).name("R-05").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.OUT_OF_SERVICE).status(RobotStatus.OFFLINE).battery(80.0f)
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();

        RobotTelemetryDto telemetry = RobotTelemetryDto.builder()
                .status(RobotStatus.EN_ROUTE)
                .battery(50.0f)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(r5));

        RobotDto result = robotService.updateTelemetry(robotId, telemetry);

        assertEquals(RobotStatus.OFFLINE, result.getStatus());
        assertEquals(80.0f, result.getBattery());
        verify(robotRepository, never()).save(any());
    }

    @Test
    void registerRobot_missingNameFleetOrInvalidNumericFields_rejected() {
        RobotCreateRequestDto blankName = RobotCreateRequestDto.builder()
                .name("   ").fleetId(fleetAlphaId).robotType("STANDARD").maxWeight(5.0f).build();
        assertThrows(BusinessRuleViolationException.class, () -> robotService.registerRobot(blankName));

        RobotCreateRequestDto missingFleet = RobotCreateRequestDto.builder()
                .name("R-01").fleetId(null).robotType("STANDARD").maxWeight(5.0f).build();
        assertThrows(BusinessRuleViolationException.class, () -> robotService.registerRobot(missingFleet));

        RobotCreateRequestDto invalidSpeed = RobotCreateRequestDto.builder()
                .name("R-01").fleetId(fleetAlphaId).robotType("STANDARD").maxWeight(5.0f).maxSpeedKm(0.0f).build();
        assertThrows(BusinessRuleViolationException.class, () -> robotService.registerRobot(invalidSpeed));

        RobotCreateRequestDto invalidCargo = RobotCreateRequestDto.builder()
                .name("R-01").fleetId(fleetAlphaId).robotType("STANDARD").maxWeight(5.0f).cargoSpaceLiters(-2.0).build();
        assertThrows(BusinessRuleViolationException.class, () -> robotService.registerRobot(invalidCargo));
    }

    @Test
    void registerRobot_unknownFleetOrBlankTypeOrInvalidTempBounds_rejected() {
        RobotCreateRequestDto unknownFleetReq = RobotCreateRequestDto.builder()
                .name("R-01").fleetId(fleetAlphaId).robotType("STANDARD").maxWeight(5.0f).build();
        when(fleetRepository.findById(fleetAlphaId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> robotService.registerRobot(unknownFleetReq));

        when(fleetRepository.findById(fleetAlphaId)).thenReturn(Optional.of(fleetAlpha));
        when(robotRepository.existsByFleetIdAndNameIgnoreCase(fleetAlphaId, "R-01")).thenReturn(false);

        RobotCreateRequestDto blankTypeReq = RobotCreateRequestDto.builder()
                .name("R-01").fleetId(fleetAlphaId).robotType("  ").maxWeight(5.0f).build();
        assertThrows(BusinessRuleViolationException.class, () -> robotService.registerRobot(blankTypeReq));

        RobotCreateRequestDto minGreaterThanMax = RobotCreateRequestDto.builder()
                .name("R-01").fleetId(fleetAlphaId).robotType("REFRIGERATED").maxWeight(5.0f)
                .minTempC(10.0f).maxTempC(5.0f).targetTempC(6.0f).build();
        assertThrows(BusinessRuleViolationException.class, () -> robotService.registerRobot(minGreaterThanMax));

        RobotCreateRequestDto targetOutsideRange = RobotCreateRequestDto.builder()
                .name("R-01").fleetId(fleetAlphaId).robotType("REFRIGERATED").maxWeight(5.0f)
                .minTempC(2.0f).maxTempC(8.0f).targetTempC(12.0f).build();
        assertThrows(BusinessRuleViolationException.class, () -> robotService.registerRobot(targetOutsideRange));
    }

    @Test
    void updateRobot_validationFailuresAndRefrigeratedTempUpdates() {
        UUID robotId = UUID.randomUUID();
        Refrigerated refrig = Refrigerated.builder()
                .id(robotId).name("R-REF").model("MedBot M2").fleet(fleetAlpha)
                .status(RobotStatus.IDLE).lifecycle(RobotLifecycle.ACTIVE)
                .maxWeight(10.0f).maxSpeedKm(18.0f).cargoSpaceLiters(35.0)
                .minTempC(2.0f).maxTempC(8.0f).targetTempC(4.0f).currentTempC(4.0f)
                .build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetAlphaId)).thenReturn(Optional.of(refrig));

        RobotUpdateRequestDto blankName = RobotUpdateRequestDto.builder().name("  ").build();
        assertThrows(BusinessRuleViolationException.class,
                () -> robotService.updateRobot(robotId, fleetAlphaId, blankName));

        RobotUpdateRequestDto duplicateName = RobotUpdateRequestDto.builder().name("DUP").build();
        when(robotRepository.existsByFleetIdAndNameIgnoreCaseAndIdNot(fleetAlphaId, "DUP", robotId)).thenReturn(true);
        assertThrows(BusinessRuleViolationException.class,
                () -> robotService.updateRobot(robotId, fleetAlphaId, duplicateName));

        RobotUpdateRequestDto zeroWeight = RobotUpdateRequestDto.builder().maxWeight(0f).build();
        RobotUpdateRequestDto negSpeed = RobotUpdateRequestDto.builder().maxSpeedKm(-1f).build();
        RobotUpdateRequestDto zeroCargo = RobotUpdateRequestDto.builder().cargoSpaceLiters(0.0).build();
        RobotUpdateRequestDto invalidMinTemp = RobotUpdateRequestDto.builder().minTempC(9.0f).build();
        assertThrows(BusinessRuleViolationException.class,
                () -> robotService.updateRobot(robotId, fleetAlphaId, zeroWeight));
        assertThrows(BusinessRuleViolationException.class,
                () -> robotService.updateRobot(robotId, fleetAlphaId, negSpeed));
        assertThrows(BusinessRuleViolationException.class,
                () -> robotService.updateRobot(robotId, fleetAlphaId, zeroCargo));
        assertThrows(BusinessRuleViolationException.class,
                () -> robotService.updateRobot(robotId, fleetAlphaId, invalidMinTemp));

        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
        RobotDto updated = robotService.updateRobot(robotId, fleetAlphaId, RobotUpdateRequestDto.builder()
                .model("   ")
                .maxSpeedKm(22.0f)
                .cargoSpaceLiters(45.0)
                .minTempC(1.0f)
                .maxTempC(7.0f)
                .targetTempC(3.5f)
                .build());

        assertNull(updated.getModel());
        assertEquals(22.0f, updated.getMaxSpeedKm());
        assertEquals(45.0, updated.getCargoSpaceLiters());
        assertEquals(1.0f, updated.getMinTempC());
        assertEquals(7.0f, updated.getMaxTempC());
        assertEquals(3.5f, updated.getTargetTempC());
    }

    @Test
    void updateLifecycle_validTransitionsAndNoOpSameState() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId).name("R-01").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.REGISTERED).status(RobotStatus.OFFLINE)
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetAlphaId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(robotRepository.findByFleetId(fleetAlphaId)).thenReturn(List.of(robot));

        RobotDto same = robotService.updateLifecycle(robotId, fleetAlphaId,
                RobotLifecycleUpdateDto.builder().lifecycle(RobotLifecycle.REGISTERED).build());
        assertEquals(RobotLifecycle.REGISTERED, same.getLifecycle());
        verify(robotRepository, never()).save(any());

        RobotDto active = robotService.updateLifecycle(robotId, fleetAlphaId,
                RobotLifecycleUpdateDto.builder().lifecycle(RobotLifecycle.ACTIVE).build());
        assertEquals(RobotLifecycle.ACTIVE, active.getLifecycle());
        assertEquals(RobotStatus.IDLE, active.getStatus());

        RobotDto oos = robotService.updateLifecycle(robotId, fleetAlphaId,
                RobotLifecycleUpdateDto.builder().lifecycle(RobotLifecycle.OUT_OF_SERVICE).build());
        assertEquals(RobotLifecycle.OUT_OF_SERVICE, oos.getLifecycle());
        assertEquals(RobotStatus.OFFLINE, oos.getStatus());

        RobotDto retired = robotService.updateLifecycle(robotId, fleetAlphaId,
                RobotLifecycleUpdateDto.builder().lifecycle(RobotLifecycle.RETIRED).build());
        assertEquals(RobotLifecycle.RETIRED, retired.getLifecycle());
        assertEquals(RobotStatus.OFFLINE, retired.getStatus());
    }

    @Test
    void updateTelemetry_locationMileageFullBatteryAndTemperatureAlerts() {
        UUID missingId = UUID.randomUUID();
        RobotTelemetryDto emptyTelemetry = RobotTelemetryDto.builder().build();
        when(robotRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> robotService.updateTelemetry(missingId, emptyTelemetry));

        UUID robotId = UUID.randomUUID();
        Refrigerated refrig = Refrigerated.builder()
                .id(robotId).name("R-REF").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.CHARGING)
                .battery(95.0f).mileageKm(10.0f)
                .maxWeight(10.0f).maxSpeedKm(18.0f).cargoSpaceLiters(35.0)
                .minTempC(2.0f).maxTempC(8.0f).targetTempC(4.0f).currentTempC(4.0f)
                .build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(refrig));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotTelemetryDto telemetry = RobotTelemetryDto.builder()
                .location(new LocationDto(40.6405, -8.6538))
                .mileageDeltaKm(2.5f)
                .battery(100.0f)
                .currentTempC(9.5f)
                .build();

        RobotDto updated = robotService.updateTelemetry(robotId, telemetry);

        assertEquals(RobotStatus.IDLE, updated.getStatus());
        assertEquals(12.5f, updated.getMileageKm());
        assertNotNull(updated.getLocation());
        assertEquals(40.6405, updated.getLocation().getLatitude());
        assertEquals(9.5f, updated.getCurrentTempC());
        verify(alertService).createAlert(eq(fleetAlphaId), eq(robotId), eq(AlertType.TEMP_OUT_OF_RANGE), any(), eq(9.5f));
    }

    @Test
    void pauseAndResumeRobot_whenNotInExpectedStatus_doesNotSave() {
        UUID robotId = UUID.randomUUID();
        Robot idle = Standard.builder()
                .id(robotId).name("R-01").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetAlphaId)).thenReturn(Optional.of(idle));

        assertEquals(RobotStatus.IDLE, robotService.pauseRobot(robotId, fleetAlphaId).getStatus());
        assertEquals(RobotStatus.IDLE, robotService.resumeRobot(robotId, fleetAlphaId).getStatus());
        verify(robotRepository, never()).save(any());
    }

    @Test
    void getFleetRobots_fourArgOverloadAndRefrigeratedAndInvalidTypeAndGetById() {
        UUID r1Id = UUID.randomUUID();
        Robot r1 = Refrigerated.builder()
                .id(r1Id).name("R-01").model("MedBot M2")
                .fleet(fleetAlpha).status(RobotStatus.IDLE).lifecycle(RobotLifecycle.ACTIVE)
                .location(new Location(40.6, -8.6))
                .currentParcel(Parcel.builder().id(42L).build())
                .maxWeight(10.0f).maxSpeedKm(18.0f).cargoSpaceLiters(35.0).build();

        when(robotRepository.findByFleetId(fleetAlphaId)).thenReturn(List.of(r1));
        when(robotRepository.findByIdAndFleetId(r1Id, fleetAlphaId)).thenReturn(Optional.of(r1));

        List<RobotDto> refrigOnly = robotService.getFleetRobots(fleetAlphaId, "REFRIGERATED", RobotStatus.IDLE, RobotLifecycle.ACTIVE);
        assertEquals(1, refrigOnly.size());
        assertEquals(42L, refrigOnly.get(0).getCurrentParcelId());

        List<RobotDto> unknownType = robotService.getFleetRobots(fleetAlphaId, "DRONE", null, null, "   ");
        assertTrue(unknownType.isEmpty());

        RobotDto byId = robotService.getRobotById(r1Id, fleetAlphaId);
        assertEquals("R-01", byId.getName());
        assertNotNull(byId.getLocation());

        UUID missingId = UUID.randomUUID();
        when(robotRepository.findByIdAndFleetId(missingId, fleetAlphaId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> robotService.getRobotById(missingId, fleetAlphaId));
    }

    @Test
    @DisplayName("US11: Paused robot stops moving on telemetry updates and broadcasts pause event")
    void pauseRobot_stopsMovementAndPublishesLiveEvent() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId).name("R-01").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .location(new Location(40.6300, -8.6500)).mileageKm(5.0f).battery(80.0f)
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetAlphaId)).thenReturn(Optional.of(robot));
        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto paused = robotService.pauseRobot(robotId, fleetAlphaId);
        assertEquals(RobotStatus.PAUSED, paused.getStatus());
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 15), paused.getPausedAt());
        verify(liveUpdatePublisher).publishEvent(eq(fleetAlphaId), eq("robot-paused"), eq(paused));
        verify(fleetCommandPort).sendPauseCommand(fleetAlphaId, robotId);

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
        verify(liveUpdatePublisher).publishEvent(eq(fleetAlphaId), eq("robot-telemetry"), eq(afterTelemetry));
    }

    @Test
    @DisplayName("US11: Pause and resume still succeed when the fleet command cannot be sent")
    void pauseAndResume_succeedWhenCommandPortFails() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId).name("R-01").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();
        when(robotRepository.findByIdAndFleetId(robotId, fleetAlphaId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new IllegalStateException("broker down")).when(fleetCommandPort).sendPauseCommand(fleetAlphaId, robotId);
        doThrow(new IllegalStateException("broker down")).when(fleetCommandPort).sendResumeCommand(fleetAlphaId, robotId);

        assertEquals(RobotStatus.PAUSED, robotService.pauseRobot(robotId, fleetAlphaId).getStatus());
        assertEquals(RobotStatus.EN_ROUTE, robotService.resumeRobot(robotId, fleetAlphaId).getStatus());
    }

    @Test
    @DisplayName("US11: Resuming a paused robot recalculates ETA by pause duration and estimates ETA when missing")
    void resumeRobot_recalculatesEtaAndPublishesLiveEvent() {
        UUID robotId = UUID.randomUUID();
        Parcel parcel = Parcel.builder()
                .id(100L).trackingCode("O-100").status(ParcelStatus.IN_TRANSIT)
                .eta(LocalDateTime.of(2026, 11, 15, 10, 30)).build();
        Robot robot = Standard.builder()
                .id(robotId).name("R-01").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.PAUSED)
                .pausedAt(LocalDateTime.of(2026, 11, 15, 10, 8))
                .currentParcel(parcel)
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();

        when(robotRepository.findByIdAndFleetId(robotId, fleetAlphaId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto resumed = robotService.resumeRobot(robotId, fleetAlphaId);

        assertEquals(RobotStatus.EN_ROUTE, resumed.getStatus());
        assertNull(resumed.getPausedAt());
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 37), parcel.getEta());
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 37), resumed.getCurrentParcelEta());
        verify(parcelRepository).save(parcel);
        verify(liveUpdatePublisher).publishEvent(eq(fleetAlphaId), eq("robot-resumed"), eq(resumed));
        verify(fleetCommandPort).sendResumeCommand(fleetAlphaId, robotId);

        Parcel noEtaParcel = Parcel.builder()
                .id(101L).trackingCode("O-101").status(ParcelStatus.IN_TRANSIT)
                .deliveryCost(DeliveryCost.builder().distanceKm(5.0f).build()).build();
        robot.setStatus(RobotStatus.PAUSED);
        robot.setPausedAt(LocalDateTime.of(2026, 11, 15, 10, 10));
        robot.setCurrentParcel(noEtaParcel);

        RobotDto resumed2 = robotService.resumeRobot(robotId, fleetAlphaId);
        assertEquals(RobotStatus.EN_ROUTE, resumed2.getStatus());
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 30), noEtaParcel.getEta());
    }

    @Test
    @DisplayName("US11: Returning to base flag clears when robot arrives IDLE at base")
    void updateTelemetry_returningToBaseClearsWhenIdle() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId).name("R-01").fleet(fleetAlpha)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE)
                .battery(60.0f).returningToBase(true)
                .maxWeight(10.0f).maxSpeedKm(20.0f).cargoSpaceLiters(40.0).build();

        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));

        RobotDto updated = robotService.updateTelemetry(
                robotId, RobotTelemetryDto.builder().status(RobotStatus.IDLE).build());

        assertEquals(RobotStatus.IDLE, updated.getStatus());
        assertFalse(updated.isReturningToBase());
    }
}