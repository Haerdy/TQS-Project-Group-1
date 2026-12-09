package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.DispatchOverrideLog;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.dto.DispatchOverrideLogDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.DispatchOverrideLogRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DispatchService {

    static final float MIN_BATTERY_LEVEL = 20.0f;
    static final float RESERVE_BATTERY_LEVEL = 10.0f;
    static final float BATTERY_DRAIN_PER_KM = 5.0f;
    static final String DEFAULT_MALFUNCTION_REASON = "Robot malfunction during delivery";

    private final ParcelRepository parcelRepository;
    private final RobotRepository robotRepository;
    private final SystemAdminRepository systemAdminRepository;
    private final DispatchOverrideLogRepository dispatchOverrideLogRepository;
    private final AlertService alertService;
    private final ParcelService parcelService;
    private final RobotService robotService;

    /**
     * Attempts to assign a CREATED order to the best eligible ACTIVE/IDLE robot in the same fleet.
     */
    @Transactional
    public boolean dispatchOrder(Parcel parcel) {
        if (parcel == null || parcel.getFleet() == null || parcel.getStatus() != ParcelStatus.CREATED) {
            return false;
        }

        UUID fleetId = parcel.getFleet().getId();
        List<Robot> candidates = robotRepository.findByFleetIdAndLifecycleAndStatus(
                fleetId, RobotLifecycle.ACTIVE, RobotStatus.IDLE);

        // Parcel currently stores pickupAddress as text without coordinates, so distance to pickup
        // cannot be computed yet; tie-break deterministically by highest battery then robot name.
        Optional<Robot> selectedRobot = candidates.stream()
                .filter(robot -> isRobotEligible(robot, parcel))
                .max(Comparator
                        .comparing((Robot r) -> r.getBattery() != null ? r.getBattery() : 0.0f)
                        .thenComparing(Robot::getName, Comparator.reverseOrder()));

        if (selectedRobot.isPresent()) {
            assignParcelToRobot(parcel, selectedRobot.get());
            return true;
        }

        parcel.setRobot(null);
        parcelService.changeStatus(parcel, ParcelStatus.CREATED);
        parcelRepository.save(parcel);
        alertService.createAlert(
                fleetId,
                null,
                AlertType.NO_ROBOTS_AVAILABLE,
                "No robots available for order " + parcel.getTrackingCode(),
                0.0f);
        return false;
    }

    /**
     * Dispatches waiting CREATED orders in BR11 order (urgent first, then oldest createdAt).
     */
    @Transactional
    public void processWaitingOrders(UUID fleetId) {
        List<Parcel> waitingParcels = parcelRepository
                .findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc(fleetId, ParcelStatus.CREATED);
        for (Parcel waitingParcel : waitingParcels) {
            dispatchOrder(waitingParcel);
        }
    }

    /**
     * Handles a robot malfunction according to BR12:
     * marks the robot OFFLINE, raises a ROBOT_FAILURE alert, requeues ASSIGNED orders preserving
     * original priority/timestamp, or marks IN_TRANSIT orders as FAILED.
     */
    @Transactional
    public void handleRobotMalfunction(UUID robotId, String reason) {
        Robot robot = robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + robotId));

        robot.setStatus(RobotStatus.OFFLINE);
        alertService.createAlert(
                robot.getFleet().getId(),
                robot.getId(),
                AlertType.ROBOT_FAILURE,
                "Robot failure: " + robot.getName(),
                0.0f);

        Parcel currentParcel = robot.getCurrentParcel();
        if (currentParcel == null) {
            robotRepository.save(robot);
            return;
        }

        robot.setCurrentParcel(null);
        robot.setCurWeight(0.0f);

        if (currentParcel.getStatus() == ParcelStatus.ASSIGNED) {
            // Requeue preserving original isUrgent and createdAt (BR12 / US10 Scenario 1)
            currentParcel.setRobot(null);
            parcelService.changeStatus(currentParcel, ParcelStatus.CREATED);
            robotRepository.save(robot);
            parcelRepository.save(currentParcel);
            dispatchOrder(currentParcel);
        } else if (currentParcel.getStatus() == ParcelStatus.IN_TRANSIT) {
            String resolvedReason = (reason != null && !reason.isBlank()) ? reason : DEFAULT_MALFUNCTION_REASON;
            parcelService.changeStatus(currentParcel, ParcelStatus.FAILED);
            currentParcel.setFailureReason(resolvedReason);
            robotRepository.save(robot);
            parcelRepository.save(currentParcel);
        } else {
            robotRepository.save(robot);
        }
    }

    @Transactional
    public RobotDto reportRobotMalfunction(UUID robotId, String reason) {
        handleRobotMalfunction(robotId, reason);
        Robot updated = robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + robotId));
        return robotService.toDto(updated);
    }

    public void recallRobot(UUID robotId, String reason) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Transactional
    public void manualReassign(Long parcelId, UUID newRobotId, String note) {
        manualReassignAndGetDto(parcelId, newRobotId, note, null);
    }

    /**
     * Manually reassigns a CREATED or ASSIGNED order to another eligible robot in the same fleet
     * and logs the System Admin override.
     */
    @Transactional
    public ParcelDto manualReassignAndGetDto(Long parcelId, UUID newRobotId, String note, UUID systemAdminId) {
        Parcel parcel = parcelRepository.findById(parcelId)
                .orElseThrow(() -> new ResourceNotFoundException("Parcel not found: " + parcelId));

        if (parcel.getFleet() == null) {
            throw new ResourceNotFoundException("Fleet not found for parcel: " + parcelId);
        }
        UUID fleetId = parcel.getFleet().getId();
        SystemAdmin admin = resolveFleetSystemAdmin(fleetId, systemAdminId);

        if (parcel.getStatus() == ParcelStatus.IN_TRANSIT) {
            throw new BusinessRuleViolationException("The medicines are already on board");
        }
        if (parcel.getStatus() != ParcelStatus.ASSIGNED && parcel.getStatus() != ParcelStatus.CREATED) {
            throw new BusinessRuleViolationException("Order cannot be reassigned in status " + parcel.getStatus());
        }

        Robot newRobot = robotRepository.findById(newRobotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + newRobotId));

        if (newRobot.getFleet() == null || !newRobot.getFleet().getId().equals(fleetId)) {
            throw new ResourceNotFoundException("Robot not found in this hospital fleet");
        }
        if (parcel.getRobot() != null && parcel.getRobot().getId().equals(newRobotId)) {
            throw new BusinessRuleViolationException("Order is already assigned to " + newRobot.getName());
        }

        validateRobotEligibility(newRobot, parcel);

        Robot previousRobot = parcel.getRobot();
        if (previousRobot != null) {
            previousRobot.setCurrentParcel(null);
            previousRobot.setCurWeight(0.0f);
            previousRobot.setStatus(RobotStatus.IDLE);
            robotRepository.save(previousRobot);
        }

        assignParcelToRobot(parcel, newRobot);

        DispatchOverrideLog overrideLog = DispatchOverrideLog.builder()
                .parcel(parcel)
                .previousRobot(previousRobot)
                .newRobot(newRobot)
                .performedBy(admin)
                .note(note)
                .createdAt(LocalDateTime.now())
                .build();
        dispatchOverrideLogRepository.save(overrideLog);

        return parcelService.toDto(parcel);
    }

    /**
     * Changes the urgency priority of a waiting (CREATED) order while preserving createdAt (BR11).
     */
    @Transactional
    public ParcelDto reprioritizeOrder(Long parcelId, boolean urgent, UUID systemAdminId) {
        Parcel parcel = parcelRepository.findById(parcelId)
                .orElseThrow(() -> new ResourceNotFoundException("Parcel not found: " + parcelId));

        if (parcel.getFleet() == null) {
            throw new ResourceNotFoundException("Fleet not found for parcel: " + parcelId);
        }
        if (systemAdminId != null) {
            resolveFleetSystemAdmin(parcel.getFleet().getId(), systemAdminId);
        }
        if (parcel.getStatus() != ParcelStatus.CREATED) {
            throw new BusinessRuleViolationException("Only waiting orders can be reprioritized");
        }

        parcel.setUrgent(urgent);
        Parcel saved = parcelRepository.save(parcel);
        processWaitingOrders(saved.getFleet().getId());

        Parcel refreshed = parcelRepository.findById(parcelId).orElse(saved);
        return parcelService.toDto(refreshed);
    }

    @Transactional(readOnly = true)
    public List<DispatchOverrideLogDto> getReassignmentLogs(Long parcelId) {
        if (!parcelRepository.existsById(parcelId)) {
            throw new ResourceNotFoundException("Parcel not found: " + parcelId);
        }
        return dispatchOverrideLogRepository.findByParcelIdOrderByCreatedAtDesc(parcelId).stream()
                .map(this::toOverrideLogDto)
                .toList();
    }

    private SystemAdmin resolveFleetSystemAdmin(UUID fleetId, UUID systemAdminId) {
        if (systemAdminId != null) {
            SystemAdmin admin = systemAdminRepository.findById(systemAdminId)
                    .orElseThrow(() -> new ResourceNotFoundException("SystemAdmin not found: " + systemAdminId));
            boolean sameFleet = admin.getFleet() != null
                    ? admin.getFleet().getId().equals(fleetId)
                    : systemAdminRepository.findByFleetId(fleetId)
                            .map(fleetAdmin -> fleetAdmin.getId().equals(admin.getId()))
                            .orElse(false);
            if (!sameFleet) {
                throw new ResourceNotFoundException("Order not found in this hospital fleet");
            }
            return admin;
        }

        return systemAdminRepository.findByFleetId(fleetId)
                .orElseThrow(() -> new ResourceNotFoundException("SystemAdmin not found for fleet: " + fleetId));
    }

    private void assignParcelToRobot(Parcel parcel, Robot robot) {
        robot.setCurrentParcel(parcel);
        robot.setCurWeight(parcel.getWeight());
        robot.setStatus(RobotStatus.EN_ROUTE);

        parcel.setRobot(robot);
        parcelService.changeStatus(parcel, ParcelStatus.ASSIGNED);

        robotRepository.save(robot);
        parcelRepository.save(parcel);
    }

    boolean isRobotEligible(Robot robot, Parcel parcel) {
        return findEligibilityFailure(robot, parcel).isEmpty();
    }

    private void validateRobotEligibility(Robot robot, Parcel parcel) {
        findEligibilityFailure(robot, parcel).ifPresent(message -> {
            throw new BusinessRuleViolationException(message);
        });
    }

    private Optional<String> findEligibilityFailure(Robot robot, Parcel parcel) {
        if (robot.getLifecycle() != RobotLifecycle.ACTIVE || robot.getStatus() != RobotStatus.IDLE) {
            return Optional.of(robot.getName() + " is not available for dispatch");
        }
        float battery = robot.getBattery() != null ? robot.getBattery() : 0.0f;
        if (battery < MIN_BATTERY_LEVEL) {
            return Optional.of(robot.getName() + " is below the minimum battery level");
        }
        float roundTripKm = estimateRoundTripKm(parcel);
        if (battery - (roundTripKm * BATTERY_DRAIN_PER_KM) < RESERVE_BATTERY_LEVEL) {
            return Optional.of(robot.getName() + " does not have enough battery for the round trip");
        }
        if (parcel.getWeight() <= 0 || robot.getMaxWeight() == null || parcel.getWeight() > robot.getMaxWeight()) {
            return Optional.of("Order weight exceeds " + robot.getName() + "'s payload capacity");
        }
        if (parcel.isNeedsRefrigeration() && !(robot instanceof Refrigerated)) {
            return Optional.of(robot.getName() + " is not refrigerated");
        }
        return Optional.empty();
    }

    private float estimateRoundTripKm(Parcel parcel) {
        if (parcel.getDeliveryCost() == null || parcel.getDeliveryCost().getDistanceKm() <= 0) {
            return 0.0f;
        }
        return parcel.getDeliveryCost().getDistanceKm() * 2.0f;
    }

    private DispatchOverrideLogDto toOverrideLogDto(DispatchOverrideLog log) {
        return DispatchOverrideLogDto.builder()
                .id(log.getId())
                .parcelId(log.getParcel().getId())
                .previousRobotId(log.getPreviousRobot() != null ? log.getPreviousRobot().getId() : null)
                .newRobotId(log.getNewRobot().getId())
                .performedById(log.getPerformedBy().getId())
                .performedByName(log.getPerformedBy().getName())
                .note(log.getNote())
                .createdAt(log.getCreatedAt())
                .build();
    }
}
