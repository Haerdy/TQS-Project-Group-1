package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.DispatchOverrideLog;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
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
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class DispatchService {

    static final double MIN_BOOKING_BATTERY = 20.0;
    static final BigDecimal BATTERY_DRAIN_PER_KM = BigDecimal.valueOf(5);
    static final BigDecimal RESERVE_BATTERY = BigDecimal.TEN;
    static final String NO_ROBOTS_AVAILABLE_MESSAGE = "No robots available";
    static final String DEFAULT_MALFUNCTION_REASON = "Robot malfunction during delivery";
    public static final String DEFAULT_RECALL_REASON = "Recalled by System Admin";
    private static final double EARTH_RADIUS_KM = 6371.0;

    private final RobotRepository robotRepository;
    private final ParcelRepository parcelRepository;
    private final AlertRepository alertRepository;
    private final AlertService alertService;
    private final ParcelService parcelService;
    private final SystemAdminRepository systemAdminRepository;
    private final DispatchOverrideLogRepository dispatchOverrideLogRepository;
    private final RobotService robotService;
    private final FleetLiveUpdatePublisher liveUpdatePublisher;
    private final FleetCommandPort fleetCommandPort;

    /** Same delay as the telemetry fallback unlock in {@link TelemetryIngestionService}. */
    @Value("${tahelaev.unlock-delay-seconds:10}")
    private long unlockDelaySeconds = 10L;

    private final ScheduledExecutorService unlockScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "dispatch-unlock-delay");
        t.setDaemon(true);
        return t;
    });

    public DispatchService(
            RobotRepository robotRepository,
            ParcelRepository parcelRepository,
            AlertRepository alertRepository,
            AlertService alertService,
            ParcelService parcelService,
            SystemAdminRepository systemAdminRepository,
            DispatchOverrideLogRepository dispatchOverrideLogRepository,
            RobotService robotService,
            FleetLiveUpdatePublisher liveUpdatePublisher,
            @Lazy FleetCommandPort fleetCommandPort
    ) {
        this.robotRepository = robotRepository;
        this.parcelRepository = parcelRepository;
        this.alertRepository = alertRepository;
        this.alertService = alertService;
        this.parcelService = parcelService;
        this.systemAdminRepository = systemAdminRepository;
        this.dispatchOverrideLogRepository = dispatchOverrideLogRepository;
        this.robotService = robotService;
        this.liveUpdatePublisher = liveUpdatePublisher;
        this.fleetCommandPort = fleetCommandPort;
    }

    @PreDestroy
    public void shutdownScheduler() {
        unlockScheduler.shutdownNow();
    }

    @Transactional
    public boolean dispatchOrder(Parcel parcel) {
        return tryDispatch(parcel, true);
    }

    @Transactional
    public Parcel dispatchParcelById(Long parcelId) {
        Parcel parcel = parcelRepository.findById(parcelId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        tryDispatch(parcel, true);
        return parcel;
    }

    /** Dispatches an existing parcel and maps it while its lazy associations can still load. */
    @Transactional
    public ParcelDto dispatchParcelByIdAndGetDto(Long parcelId) {
        return parcelService.toDto(dispatchParcelById(parcelId));
    }

    /** {@link #processWaitingOrders(UUID)} mapped to DTOs inside the same transaction. */
    @Transactional
    public List<ParcelDto> processWaitingOrdersAndGetDtos(UUID fleetId) {
        return processWaitingOrders(fleetId).stream().map(parcelService::toDto).toList();
    }

    /** Retries the waiting orders of every hospital that has any (see {@link WaitingOrderDispatcher}). */
    @Transactional
    public void dispatchAllWaitingOrders() {
        parcelRepository.findFleetIdsWithStatus(ParcelStatus.CREATED).forEach(this::processWaitingOrders);
    }

    /**
     * Processes waiting CREATED orders for a fleet in priority order: Urgent first, then oldest first (BR11).
     */
    @Transactional
    public List<Parcel> processWaitingOrders(UUID fleetId) {
        List<Parcel> waitingOrders = parcelRepository
                .findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc(fleetId, ParcelStatus.CREATED);
        for (Parcel parcel : waitingOrders) {
            tryDispatch(parcel, false);
        }
        return waitingOrders;
    }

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
            currentParcel.setRobot(null);
            parcelService.changeStatus(currentParcel, ParcelStatus.CREATED);
            robotRepository.save(robot);
            parcelRepository.save(currentParcel);
            dispatchOrder(currentParcel);
        } else if (currentParcel.getStatus() == ParcelStatus.IN_TRANSIT) {
            String resolvedReason = reason != null && !reason.isBlank() ? reason : DEFAULT_MALFUNCTION_REASON;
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

    @Transactional
    public void recallRobot(UUID robotId, String reason) {
        handleRobotMalfunction(robotId, reason);
    }

    @Transactional
    public RobotRecallResponseDto recallRobotWithDetails(UUID robotId, UUID fleetId, RobotRecallRequestDto request) {
        if (request == null || !Boolean.TRUE.equals(request.getConfirmed())) {
            throw new BadRequestException("Recall must be confirmed");
        }

        Robot robot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found"));

        if (robot.getLifecycle() != RobotLifecycle.ACTIVE) {
            throw new BusinessRuleViolationException("Only an Active robot can be recalled");
        }
        if (robot.getStatus() != RobotStatus.EN_ROUTE && robot.getStatus() != RobotStatus.PAUSED) {
            throw new BusinessRuleViolationException("Only an En route or Paused robot can be recalled to base");
        }

        String effectiveReason = (request.getReason() != null && !request.getReason().isBlank())
                ? request.getReason().trim()
                : DEFAULT_RECALL_REASON;

        Parcel affectedParcel = robot.getCurrentParcel();
        Long affectedParcelId = affectedParcel != null ? affectedParcel.getId() : null;

        recallRobot(robotId, effectiveReason);

        Robot recalledRobot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElse(robot);
        recalledRobot.setPausedAt(null);
        recalledRobot.setReturningToBase(true);
        recalledRobot.setStatus(RobotStatus.EN_ROUTE);
        Robot savedRobot = robotRepository.save(recalledRobot);

        if (fleetCommandPort != null) {
            try {
                // The return command also resumes a paused vehicle before it heads back to the hub.
                fleetCommandPort.sendReturnToBaseCommand(fleetId, robotId);
            } catch (Exception ex) {
                log.debug("Could not notify fleet command port on recall for robot {}: {}", robotId, ex.getMessage());
            }
        }

        Parcel updatedParcel = affectedParcelId != null
                ? parcelRepository.findById(affectedParcelId).orElse(affectedParcel)
                : affectedParcel;
        if (updatedParcel != null && updatedParcel.getStatus() == ParcelStatus.CREATED && updatedParcel.getEta() != null) {
            updatedParcel.setEta(null);
            updatedParcel = parcelRepository.save(updatedParcel);
        }

        String orderOutcome = describeRecallOrderOutcome(updatedParcel, effectiveReason);
        RobotRecallResponseDto response = RobotRecallResponseDto.builder()
                .robot(robotService.toDto(savedRobot))
                .affectedParcelId(updatedParcel != null ? updatedParcel.getId() : null)
                .affectedParcelTrackingCode(updatedParcel != null ? updatedParcel.getTrackingCode() : null)
                .affectedParcelStatus(updatedParcel != null ? updatedParcel.getStatus() : null)
                .failureReason(updatedParcel != null ? updatedParcel.getFailureReason() : null)
                .orderOutcome(orderOutcome)
                .build();

        liveUpdatePublisher.publishEvent(fleetId, "robot-recalled", response);
        return response;
    }

    @Transactional
    public void manualReassign(Long parcelId, UUID newRobotId, String note) {
        manualReassignAndGetDto(parcelId, newRobotId, note, null);
    }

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

    private String describeRecallOrderOutcome(Parcel parcel, String failureReason) {
        if (parcel == null) {
            return "No active order affected";
        }
        if (parcel.getStatus() == ParcelStatus.CREATED) {
            return "Order requeued with original priority and creation time";
        }
        if (parcel.getStatus() == ParcelStatus.ASSIGNED) {
            return "Order requeued and reassigned to next eligible robot";
        }
        if (parcel.getStatus() == ParcelStatus.FAILED) {
            return "Order marked as Failed: " + (parcel.getFailureReason() != null ? parcel.getFailureReason() : failureReason);
        }
        return "Order detached from robot";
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
        if (parcel.getPickupLocation() == null && robot.getLocation() != null
                && robot.getLocation().getLatitude() != null && robot.getLocation().getLongitude() != null) {
            parcel.setPickupLocation(new Location(robot.getLocation().getLatitude(), robot.getLocation().getLongitude()));
        }
        robot.setCurrentParcel(parcel);
        robot.setCurWeight(parcel.getWeight());
        robot.setStatus(RobotStatus.EN_ROUTE);
        parcel.setRobot(robot);
        parcelService.changeStatus(parcel, ParcelStatus.ASSIGNED);
        robotRepository.save(robot);
        parcelRepository.save(parcel);
        scheduleUnlockCommand(parcel, robot);
    }

    private void validateRobotEligibility(Robot robot, Parcel parcel) {
        double roundTripKm = parcel.getDeliveryCost() != null
                ? parcel.getDeliveryCost().getDistanceKm() * 2.0
                : 0.0;
        if (isEligible(robot, parcel, roundTripKm)) {
            return;
        }
        String robotName = robot.getName();
        if (robot.getLifecycle() != RobotLifecycle.ACTIVE
                || (robot.getStatus() != RobotStatus.IDLE && robot.getStatus() != RobotStatus.CHARGING)) {
            throw new BusinessRuleViolationException(robotName + " is not available for dispatch");
        }
        if (carriesAnotherOrder(robot, parcel)) {
            throw new BusinessRuleViolationException(robotName + " is already assigned to another order");
        }
        if (robot.getBattery() == null || robot.getBattery() < MIN_BOOKING_BATTERY) {
            throw new BusinessRuleViolationException(robotName + " is below the minimum battery level");
        }
        if (!hasEnoughBatteryForRoundTrip(robot.getBattery(), roundTripKm)) {
            throw new BusinessRuleViolationException(robotName + " does not have enough battery for the round trip");
        }
        float currentWeight = robot.getCurWeight() != null ? robot.getCurWeight() : 0.0f;
        if (parcel.getWeight() <= 0 || robot.getMaxWeight() == null
                || currentWeight + parcel.getWeight() > robot.getMaxWeight()) {
            throw new BusinessRuleViolationException("Order weight exceeds " + robotName + "'s payload capacity");
        }
        if (parcel.isNeedsRefrigeration() && !(robot instanceof Refrigerated)) {
            throw new BusinessRuleViolationException(robotName + " is not refrigerated");
        }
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

    private boolean tryDispatch(Parcel parcel, boolean raiseAlertIfUnavailable) {
        if (parcel == null || parcel.getFleet() == null || parcel.getStatus() != ParcelStatus.CREATED) {
            return false;
        }

        UUID fleetId = parcel.getFleet().getId();
        double roundTripKm = parcel.getDeliveryCost() != null
                ? parcel.getDeliveryCost().getDistanceKm() * 2.0
                : 0.0;

        List<Robot> candidates = robotRepository.findByFleetId(fleetId);

        Optional<Robot> bestRobot = candidates.stream()
                .filter(robot -> isEligible(robot, parcel, roundTripKm))
                .min(Comparator
                        .comparingDouble((Robot r) -> distanceToPickupKm(r.getLocation(), parcel.getPickupLocation()))
                        .thenComparing(Comparator.comparing(
                                (Robot r) -> r.getBattery() != null ? r.getBattery() : 0.0f,
                                Comparator.reverseOrder())));

        if (bestRobot.isEmpty()) {
            if (raiseAlertIfUnavailable) {
                alertRepository.save(Alert.builder()
                        .type(AlertType.NO_ROBOTS_AVAILABLE)
                        .message(NO_ROBOTS_AVAILABLE_MESSAGE)
                        .value(0.0f)
                        .time(LocalDateTime.now())
                        .acknowledged(false)
                        .fleet(parcel.getFleet())
                        .build());
            }
            return false;
        }

        Robot selected = bestRobot.get();
        if (parcel.getPickupLocation() == null && selected.getLocation() != null
                && selected.getLocation().getLatitude() != null && selected.getLocation().getLongitude() != null) {
            parcel.setPickupLocation(new Location(selected.getLocation().getLatitude(), selected.getLocation().getLongitude()));
        }
        parcelService.changeStatus(parcel, ParcelStatus.ASSIGNED);
        parcel.setRobot(selected);
        selected.setStatus(RobotStatus.EN_ROUTE);
        selected.setCurrentParcel(parcel);
        float currentWeight = selected.getCurWeight() != null ? selected.getCurWeight() : 0.0f;
        selected.setCurWeight(currentWeight + parcel.getWeight());

        robotRepository.save(selected);
        parcelRepository.save(parcel);
        scheduleUnlockCommand(parcel, selected);
        return true;
    }

    private void scheduleUnlockCommand(Parcel parcel, Robot robot) {
        if (fleetCommandPort == null || parcel == null || parcel.getId() == null || robot == null || robot.getId() == null || robot.getFleet() == null) {
            return;
        }
        Long parcelId = parcel.getId();
        UUID robotId = robot.getId();
        UUID fleetId = robot.getFleet().getId();
        unlockScheduler.schedule(() -> executeDelayedUnlock(parcelId, robotId, fleetId), Math.max(0L, unlockDelaySeconds), TimeUnit.SECONDS);
    }

    private void executeDelayedUnlock(Long parcelId, UUID robotId, UUID fleetId) {
        try {
            Optional<Parcel> parcelOpt = parcelRepository.findById(parcelId);
            if (parcelOpt.isEmpty()) {
                return;
            }
            Parcel currentParcel = parcelOpt.get();
            if (currentParcel.getStatus() != ParcelStatus.ASSIGNED) {
                return;
            }
            Robot assignedRobot = currentParcel.getRobot();
            if (assignedRobot == null || !robotId.equals(assignedRobot.getId())) {
                return;
            }
            if (assignedRobot.getStatus() == RobotStatus.PAUSED) {
                return;
            }
            Location deliveryLocation = currentParcel.getDeliveryLocation();
            Double destLat = deliveryLocation != null ? deliveryLocation.getLatitude() : null;
            Double destLon = deliveryLocation != null ? deliveryLocation.getLongitude() : null;
            fleetCommandPort.sendUnlockCommand(fleetId, robotId, destLat, destLon);
        } catch (Exception ignored) {
            // Keep dispatch resilient even if MQTT broker is temporarily unavailable
        }
    }

    boolean isEligible(Robot robot, Parcel parcel, double roundTripKm) {
        if (robot.getLifecycle() != RobotLifecycle.ACTIVE
                || (robot.getStatus() != RobotStatus.IDLE && robot.getStatus() != RobotStatus.CHARGING)) {
            return false;
        }
        // One order per robot: telemetry may report a robot Idle/Charging before its current order is closed.
        if (carriesAnotherOrder(robot, parcel)) {
            return false;
        }
        if (robot.getBattery() == null || robot.getBattery() < MIN_BOOKING_BATTERY) {
            return false;
        }
        if (!hasEnoughBatteryForRoundTrip(robot.getBattery(), roundTripKm)) {
            return false;
        }
        float currentWeight = robot.getCurWeight() != null ? robot.getCurWeight() : 0.0f;
        if (parcel.getWeight() <= 0 || currentWeight + parcel.getWeight() > robot.getMaxWeight()) {
            return false;
        }
        return !parcel.isNeedsRefrigeration() || robot instanceof Refrigerated;
    }

    private static boolean carriesAnotherOrder(Robot robot, Parcel parcel) {
        Parcel current = robot.getCurrentParcel();
        if (current == null) {
            return false;
        }
        return current.getId() == null || !current.getId().equals(parcel.getId());
    }

    static boolean hasEnoughBatteryForRoundTrip(float batteryPercent, double roundTripKm) {
        BigDecimal remaining = BigDecimal.valueOf(batteryPercent)
                .subtract(BigDecimal.valueOf(roundTripKm).multiply(BATTERY_DRAIN_PER_KM));
        return remaining.compareTo(RESERVE_BATTERY) >= 0;
    }

    static double distanceToPickupKm(Location robotLocation, Location pickupLocation) {
        if (robotLocation == null || pickupLocation == null
                || robotLocation.getLatitude() == null || robotLocation.getLongitude() == null
                || pickupLocation.getLatitude() == null || pickupLocation.getLongitude() == null) {
            return 0.0;
        }
        double lat1 = Math.toRadians(robotLocation.getLatitude());
        double lon1 = Math.toRadians(robotLocation.getLongitude());
        double lat2 = Math.toRadians(pickupLocation.getLatitude());
        double lon2 = Math.toRadians(pickupLocation.getLongitude());

        double dLat = lat2 - lat1;
        double dLon = lon2 - lon1;
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_KM * c;
    }
}