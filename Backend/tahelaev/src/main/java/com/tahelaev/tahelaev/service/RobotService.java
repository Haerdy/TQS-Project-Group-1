package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.RobotLifecycleLog;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.LocationDto;
import com.tahelaev.tahelaev.dto.RobotCreateRequestDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleLogDto;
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
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@Slf4j
public class RobotService {

    private static final String TYPE_REFRIGERATED = "REFRIGERATED";
    private static final String TYPE_STANDARD = "STANDARD";
    private static final String TYPE_BASE = "BASE";
    private static final String ROBOT_NOT_FOUND = "Robot not found";
    private static final String NAME_REQUIRED_MSG = "Robot name is required";
    private static final String DUPLICATE_NAME_PREFIX = "Robot name already exists in this hospital: ";
    private static final String INVALID_PAYLOAD_MSG = "Payload capacity must be greater than 0";
    private static final String INVALID_SPEED_MSG = "Max speed must be greater than 0";
    private static final String INVALID_CARGO_MSG = "Cargo space must be greater than 0";

    private static final float DEFAULT_MAX_SPEED_KM = 20.0f;
    private static final double DEFAULT_CARGO_SPACE_LITERS = 50.0;
    private static final float LOW_BATTERY_THRESHOLD = 20.0f;
    private static final float FULL_BATTERY = 100.0f;
    private static final float SAFE_MIN_TEMP_C = 2.0f;
    private static final float SAFE_MAX_TEMP_C = 8.0f;
    private static final float DEFAULT_TARGET_TEMP_C = 4.0f;

    public static boolean isTemperatureInSafeRange(float temperatureC) {
        return temperatureC >= SAFE_MIN_TEMP_C && temperatureC <= SAFE_MAX_TEMP_C;
    }

    private final RobotRepository robotRepository;
    private final FleetRepository fleetRepository;
    private final AlertService alertService;
    private final RobotLifecycleLogRepository robotLifecycleLogRepository;
    private final ParcelRepository parcelRepository;
    private final FleetLiveUpdatePublisher liveUpdatePublisher;
    private final Clock clock;
    private final FleetCommandPort fleetCommandPort;

    public RobotService(
            RobotRepository robotRepository,
            FleetRepository fleetRepository,
            AlertService alertService,
            RobotLifecycleLogRepository robotLifecycleLogRepository,
            ParcelRepository parcelRepository,
            FleetLiveUpdatePublisher liveUpdatePublisher,
            Clock clock,
            @Lazy FleetCommandPort fleetCommandPort
    ) {
        this.robotRepository = robotRepository;
        this.fleetRepository = fleetRepository;
        this.alertService = alertService;
        this.robotLifecycleLogRepository = robotLifecycleLogRepository;
        this.parcelRepository = parcelRepository;
        this.liveUpdatePublisher = liveUpdatePublisher;
        this.clock = clock;
        this.fleetCommandPort = fleetCommandPort;
    }

    @Transactional
    public RobotDto registerRobot(RobotCreateRequestDto request) {
        String trimmedName = validateCreateRequest(request);

        Fleet fleet = fleetRepository.findById(request.getFleetId())
                .orElseThrow(() -> new ResourceNotFoundException("Fleet not found with id: " + request.getFleetId()));

        if (robotRepository.existsByFleetIdAndNameIgnoreCase(fleet.getId(), trimmedName)) {
            throw new BusinessRuleViolationException(DUPLICATE_NAME_PREFIX + trimmedName);
        }

        String normalizedType = normalizeRobotType(request.getRobotType());
        Robot robot = buildRobot(request, fleet, trimmedName, normalizedType);

        robot = robotRepository.save(robot);
        updateFleetRobotCounts(fleet);

        return toDto(robot);
    }

    @Transactional
    public RobotDto updateRobot(UUID robotId, UUID fleetId, RobotUpdateRequestDto request) {
        Robot robot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException(ROBOT_NOT_FOUND));

        // US03: Operational status is read-only and cannot be edited by hand
        if (request.getStatus() != null) {
            throw new BusinessRuleViolationException("Operational status cannot be edited manually");
        }

        applyNameUpdate(robot, robotId, fleetId, request.getName());
        if (request.getModel() != null) {
            robot.setModel(normalizeOptionalText(request.getModel()));
        }
        applyNumericUpdates(robot, request);

        if (robot instanceof Refrigerated refrigerated) {
            applyTemperatureUpdates(refrigerated, request);
        }

        robot = robotRepository.save(robot);
        return toDto(robot);
    }

    @Transactional
    public RobotDto updateLifecycle(UUID robotId, UUID fleetId, RobotLifecycleUpdateDto request) {
        Robot robot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException(ROBOT_NOT_FOUND));

        RobotLifecycle current = robot.getLifecycle();
        RobotLifecycle next = request.getLifecycle();

        if (current == next) {
            return toDto(robot);
        }

        // BR6: Check if allowed transition
        if (!isLifecycleTransitionAllowed(current, next)) {
            throw new ConflictException("Transition not allowed");
        }

        // BR6: No change to OUT_OF_SERVICE or RETIRED during an active delivery
        if (isDisablingLifecycle(next) && robot.getCurrentParcel() != null) {
            throw new ConflictException("Robot has an active delivery");
        }

        robot.setLifecycle(next);
        applyLifecycleStatus(robot, next);

        robot = robotRepository.save(robot);
        updateFleetRobotCounts(robot.getFleet());

        String actor = request.getChangedBy() != null && !request.getChangedBy().isBlank()
                ? request.getChangedBy().trim()
                : "system";
        LocalDateTime changedAt = LocalDateTime.now(clock);
        robotLifecycleLogRepository.save(RobotLifecycleLog.builder()
                .robot(robot)
                .fromLifecycle(current)
                .toLifecycle(next)
                .changedBy(actor)
                .changedAt(changedAt)
                .build());
        log.info("Robot {} ({}) lifecycle changed from {} to {} by {} at {}",
                robot.getName(), robot.getId(), current, next, actor, changedAt);

        return toDto(robot);
    }

    @Transactional(readOnly = true)
    public List<RobotLifecycle> getAllowedLifecycleTransitions(UUID robotId, UUID fleetId) {
        Robot robot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException(ROBOT_NOT_FOUND));
        return robot.getLifecycle().getAllowedNextStates();
    }

    @Transactional(readOnly = true)
    public List<RobotLifecycleLogDto> getLifecycleHistory(UUID robotId, UUID fleetId) {
        robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException(ROBOT_NOT_FOUND));
        return robotLifecycleLogRepository.findByRobotIdOrderByChangedAtDesc(robotId).stream()
                .map(entry -> RobotLifecycleLogDto.builder()
                        .id(entry.getId())
                        .robotId(entry.getRobot().getId())
                        .fromLifecycle(entry.getFromLifecycle())
                        .toLifecycle(entry.getToLifecycle())
                        .changedBy(entry.getChangedBy())
                        .changedAt(entry.getChangedAt())
                        .build())
                .toList();
    }

    @Transactional
    public void deleteRobot(UUID robotId, UUID fleetId) {
        Robot robot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException(ROBOT_NOT_FOUND));

        if (robot.getLifecycle() != RobotLifecycle.REGISTERED) {
            throw new ConflictException("Retire this robot instead");
        }

        Fleet fleet = robot.getFleet();
        if (fleet != null && fleet.getRobots() != null) {
            fleet.getRobots().remove(robot);
        }
        robotRepository.delete(robot);
        robotRepository.flush();
        updateFleetRobotCounts(fleet);
    }

    @Transactional
    public RobotDto updateTelemetry(UUID robotId, RobotTelemetryDto telemetry) {
        Robot robot = robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found with id: " + robotId));

        // US05: Robots that are not Active are not simulated
        if (robot.getLifecycle() != RobotLifecycle.ACTIVE) {
            return toDto(robot);
        }

        boolean isPaused = robot.getStatus() == RobotStatus.PAUSED;

        if (!isPaused && telemetry.getLocation() != null) {
            robot.setLocation(new Location(telemetry.getLocation().getLatitude(), telemetry.getLocation().getLongitude()));
        }
        if (!isPaused && telemetry.getMileageDeltaKm() != null && telemetry.getMileageDeltaKm() > 0) {
            float currentMileage = robot.getMileageKm() != null ? robot.getMileageKm() : 0.0f;
            robot.setMileageKm(currentMileage + telemetry.getMileageDeltaKm());
        }
        if (telemetry.getStatus() != null) {
            if (!isPaused || telemetry.getStatus() == RobotStatus.OFFLINE) {
                robot.setStatus(telemetry.getStatus());
                if (telemetry.getStatus() == RobotStatus.OFFLINE) {
                    robot.setPausedAt(null);
                }
                if (telemetry.getStatus() == RobotStatus.IDLE && Boolean.TRUE.equals(robot.getReturningToBase())) {
                    robot.setReturningToBase(false);
                }
            }
        }

        applyBatteryTelemetry(robot, telemetry.getBattery());
        applyTemperatureTelemetry(robot, telemetry.getCurrentTempC());
        robot.setLastTelemetryAt(LocalDateTime.now(clock));

        Robot saved = robotRepository.save(robot);
        RobotDto dto = toDto(saved);
        if (saved.getFleet() != null) {
            liveUpdatePublisher.publishEvent(saved.getFleet().getId(), "robot-telemetry", dto);
        }
        return dto;
    }

    @Transactional
    public RobotDto pauseRobot(UUID robotId, UUID fleetId) {
        Robot robot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException(ROBOT_NOT_FOUND));
        if (robot.getStatus() == RobotStatus.EN_ROUTE) {
            robot.setStatus(RobotStatus.PAUSED);
            robot.setPausedAt(LocalDateTime.now(clock));
            robot = robotRepository.save(robot);
            if (fleetCommandPort != null && robot.getFleet() != null) {
                try {
                    fleetCommandPort.sendPauseCommand(robot.getFleet().getId(), robot.getId());
                } catch (Exception ex) {
                    log.debug("Could not send pause command for robot {}: {}", robot.getId(), ex.getMessage());
                }
            }
            RobotDto dto = toDto(robot);
            if (robot.getFleet() != null) {
                liveUpdatePublisher.publishEvent(robot.getFleet().getId(), "robot-paused", dto);
            }
            return dto;
        }
        return toDto(robot);
    }

    @Transactional
    public RobotDto resumeRobot(UUID robotId, UUID fleetId) {
        Robot robot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException(ROBOT_NOT_FOUND));
        if (robot.getStatus() == RobotStatus.PAUSED) {
            LocalDateTime now = LocalDateTime.now(clock);
            Duration pauseDuration = Duration.ZERO;
            if (robot.getPausedAt() != null && now.isAfter(robot.getPausedAt())) {
                pauseDuration = Duration.between(
                        robot.getPausedAt().atZone(clock.getZone()),
                        now.atZone(clock.getZone()));
            }

            Parcel currentParcel = robot.getCurrentParcel();
            if (currentParcel != null) {
                if (currentParcel.getEta() != null) {
                    currentParcel.setEta(currentParcel.getEta().plus(pauseDuration));
                    parcelRepository.save(currentParcel);
                } else if (currentParcel.getDeliveryCost() != null
                        && currentParcel.getDeliveryCost().getDistanceKm() > 0
                        && robot.getMaxSpeedKm() != null
                        && robot.getMaxSpeedKm() > 0) {
                    long estimatedSeconds = Math.round((currentParcel.getDeliveryCost().getDistanceKm() / robot.getMaxSpeedKm()) * 3600.0);
                    currentParcel.setEta(now.plusSeconds(Math.max(estimatedSeconds, 60L)));
                    parcelRepository.save(currentParcel);
                }
            }

            robot.setPausedAt(null);
            robot.setStatus(RobotStatus.EN_ROUTE);
            robot = robotRepository.save(robot);
            if (fleetCommandPort != null && robot.getFleet() != null) {
                try {
                    fleetCommandPort.sendResumeCommand(robot.getFleet().getId(), robot.getId());
                } catch (Exception ex) {
                    log.debug("Could not send resume command for robot {}: {}", robot.getId(), ex.getMessage());
                }
            }
            RobotDto dto = toDto(robot);
            if (robot.getFleet() != null) {
                liveUpdatePublisher.publishEvent(robot.getFleet().getId(), "robot-resumed", dto);
            }
            return dto;
        }
        return toDto(robot);
    }

    @Transactional(readOnly = true)
    public List<RobotDto> getFleetRobots(UUID fleetId, String type, RobotStatus status, RobotLifecycle lifecycle) {
        return getFleetRobots(fleetId, type, status, lifecycle, null);
    }

    @Transactional(readOnly = true)
    public List<RobotDto> getFleetRobots(UUID fleetId, String type, RobotStatus status, RobotLifecycle lifecycle, String search) {
        List<Robot> list = robotRepository.findByFleetId(fleetId);
        String normalizedSearch = normalizeSearch(search);

        return list.stream()
                .filter(r -> matchesType(r, type))
                .filter(r -> status == null || r.getStatus() == status)
                .filter(r -> lifecycle == null || r.getLifecycle() == lifecycle)
                .filter(r -> matchesSearch(r, normalizedSearch))
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public RobotDto getRobotById(UUID robotId, UUID fleetId) {
        Robot robot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException(ROBOT_NOT_FOUND));
        return toDto(robot);
    }

    private String validateCreateRequest(RobotCreateRequestDto request) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new BusinessRuleViolationException(NAME_REQUIRED_MSG);
        }
        if (request.getMaxWeight() == null || request.getMaxWeight() <= 0) {
            throw new BusinessRuleViolationException(INVALID_PAYLOAD_MSG);
        }
        if (request.getFleetId() == null) {
            throw new BusinessRuleViolationException("Fleet ID is required");
        }
        validatePositiveOptional(request.getMaxSpeedKm(), INVALID_SPEED_MSG);
        validatePositiveOptional(request.getCargoSpaceLiters(), INVALID_CARGO_MSG);
        return request.getName().trim();
    }

    private Robot buildRobot(RobotCreateRequestDto request, Fleet fleet, String trimmedName, String normalizedType) {
        String trimmedModel = normalizeOptionalText(request.getModel());
        float maxSpeed = request.getMaxSpeedKm() != null ? request.getMaxSpeedKm() : DEFAULT_MAX_SPEED_KM;
        double cargoSpace = request.getCargoSpaceLiters() != null ? request.getCargoSpaceLiters() : DEFAULT_CARGO_SPACE_LITERS;

        if (TYPE_REFRIGERATED.equals(normalizedType)) {
            float minTemp = request.getMinTempC() != null ? request.getMinTempC() : SAFE_MIN_TEMP_C;
            float maxTemp = request.getMaxTempC() != null ? request.getMaxTempC() : SAFE_MAX_TEMP_C;
            float targetTemp = request.getTargetTempC() != null ? request.getTargetTempC() : DEFAULT_TARGET_TEMP_C;
            validateTemperatureBounds(minTemp, maxTemp, targetTemp);

            return Refrigerated.builder()
                    .name(trimmedName)
                    .model(trimmedModel)
                    .fleet(fleet)
                    .status(RobotStatus.OFFLINE)
                    .lifecycle(RobotLifecycle.REGISTERED)
                    .battery(FULL_BATTERY)
                    .mileageKm(0.0f)
                    .maxSpeedKm(maxSpeed)
                    .maxWeight(request.getMaxWeight())
                    .curWeight(0.0f)
                    .cargoSpaceLiters(cargoSpace)
                    .minTempC(minTemp)
                    .maxTempC(maxTemp)
                    .targetTempC(targetTemp)
                    .currentTempC(targetTemp)
                    .build();
        }

        return Standard.builder()
                .name(trimmedName)
                .model(trimmedModel)
                .fleet(fleet)
                .status(RobotStatus.OFFLINE)
                .lifecycle(RobotLifecycle.REGISTERED)
                .battery(FULL_BATTERY)
                .mileageKm(0.0f)
                .maxSpeedKm(maxSpeed)
                .maxWeight(request.getMaxWeight())
                .curWeight(0.0f)
                .cargoSpaceLiters(cargoSpace)
                .build();
    }

    private void applyNameUpdate(Robot robot, UUID robotId, UUID fleetId, String name) {
        if (name == null) {
            return;
        }
        if (name.isBlank()) {
            throw new BusinessRuleViolationException(NAME_REQUIRED_MSG);
        }
        String trimmedName = name.trim();
        if (robotRepository.existsByFleetIdAndNameIgnoreCaseAndIdNot(fleetId, trimmedName, robotId)) {
            throw new BusinessRuleViolationException(DUPLICATE_NAME_PREFIX + trimmedName);
        }
        robot.setName(trimmedName);
    }

    private void applyNumericUpdates(Robot robot, RobotUpdateRequestDto request) {
        if (request.getMaxWeight() != null) {
            validatePositiveOptional(request.getMaxWeight(), INVALID_PAYLOAD_MSG);
            robot.setMaxWeight(request.getMaxWeight());
        }
        if (request.getMaxSpeedKm() != null) {
            validatePositiveOptional(request.getMaxSpeedKm(), INVALID_SPEED_MSG);
            robot.setMaxSpeedKm(request.getMaxSpeedKm());
        }
        if (request.getCargoSpaceLiters() != null) {
            validatePositiveOptional(request.getCargoSpaceLiters(), INVALID_CARGO_MSG);
            robot.setCargoSpaceLiters(request.getCargoSpaceLiters());
        }
    }

    private void applyTemperatureUpdates(Refrigerated refrigerated, RobotUpdateRequestDto request) {
        Float minTemp = request.getMinTempC() != null ? request.getMinTempC() : refrigerated.getMinTempC();
        Float maxTemp = request.getMaxTempC() != null ? request.getMaxTempC() : refrigerated.getMaxTempC();
        Float targetTemp = request.getTargetTempC() != null ? request.getTargetTempC() : refrigerated.getTargetTempC();

        if (minTemp != null && maxTemp != null) {
            validateTemperatureBounds(minTemp, maxTemp, targetTemp);
        }
        if (request.getMinTempC() != null) {
            refrigerated.setMinTempC(request.getMinTempC());
        }
        if (request.getMaxTempC() != null) {
            refrigerated.setMaxTempC(request.getMaxTempC());
        }
        if (request.getTargetTempC() != null) {
            refrigerated.setTargetTempC(request.getTargetTempC());
        }
    }

    private boolean isLifecycleTransitionAllowed(RobotLifecycle current, RobotLifecycle next) {
        return switch (current) {
            case REGISTERED, OUT_OF_SERVICE -> next == RobotLifecycle.ACTIVE || next == RobotLifecycle.RETIRED;
            case ACTIVE -> isDisablingLifecycle(next);
            case RETIRED -> false;
        };
    }

    private boolean isDisablingLifecycle(RobotLifecycle lifecycle) {
        return lifecycle == RobotLifecycle.OUT_OF_SERVICE || lifecycle == RobotLifecycle.RETIRED;
    }

    private void applyLifecycleStatus(Robot robot, RobotLifecycle next) {
        if (next == RobotLifecycle.ACTIVE && robot.getStatus() == RobotStatus.OFFLINE) {
            robot.setStatus(RobotStatus.IDLE);
        } else if (isDisablingLifecycle(next)) {
            robot.setStatus(RobotStatus.OFFLINE);
        }
    }

    private void applyBatteryTelemetry(Robot robot, Float battery) {
        if (battery == null) {
            return;
        }
        robot.setBattery(battery);

        // BR8: Low battery alert threshold 20%
        if (battery < LOW_BATTERY_THRESHOLD) {
            alertService.createAlert(
                    robot.getFleet().getId(),
                    robot.getId(),
                    AlertType.LOW_BATTERY,
                    String.format(Locale.ROOT, "Low battery: %s (%.0f %%)", robot.getName(), battery),
                    battery
            );
            if (robot.getStatus() == RobotStatus.IDLE) {
                robot.setStatus(RobotStatus.CHARGING);
            }
        } else if (battery >= FULL_BATTERY && robot.getStatus() == RobotStatus.CHARGING) {
            robot.setStatus(RobotStatus.IDLE);
        }
    }

    private void applyTemperatureTelemetry(Robot robot, Float currentTempC) {
        if (!(robot instanceof Refrigerated refrigerated) || currentTempC == null) {
            return;
        }
        refrigerated.setCurrentTempC(currentTempC);

        // BR9: Refrigerated safe range 2.0 to 8.0 °C
        if (currentTempC < SAFE_MIN_TEMP_C || currentTempC > SAFE_MAX_TEMP_C) {
            alertService.createAlert(
                    robot.getFleet().getId(),
                    robot.getId(),
                    AlertType.TEMP_OUT_OF_RANGE,
                    String.format(Locale.ROOT, "Temperature out of range: %s (%.1f °C)", robot.getName(), currentTempC),
                    currentTempC
            );
        }
    }

    private void validatePositiveOptional(Number value, String message) {
        if (value != null && value.doubleValue() <= 0) {
            throw new BusinessRuleViolationException(message);
        }
    }

    private String normalizeRobotType(String robotType) {
        if (robotType == null || robotType.isBlank()) {
            throw new BusinessRuleViolationException("Robot type is required (STANDARD, BASE, or REFRIGERATED)");
        }
        String upper = robotType.trim().toUpperCase(Locale.ROOT);
        if (TYPE_REFRIGERATED.equals(upper)) {
            return TYPE_REFRIGERATED;
        }
        if (TYPE_STANDARD.equals(upper) || TYPE_BASE.equals(upper)) {
            return TYPE_STANDARD;
        }
        throw new BusinessRuleViolationException("Invalid robot type: " + robotType + ". Allowed values: STANDARD, BASE, REFRIGERATED");
    }

    private boolean matchesType(Robot robot, String type) {
        if (type == null || type.isBlank()) {
            return true;
        }
        String upper = type.trim().toUpperCase(Locale.ROOT);
        if (TYPE_REFRIGERATED.equals(upper)) {
            return robot instanceof Refrigerated;
        }
        if (TYPE_STANDARD.equals(upper) || TYPE_BASE.equals(upper)) {
            return !(robot instanceof Refrigerated);
        }
        return false;
    }

    private String normalizeSearch(String search) {
        return search != null && !search.isBlank() ? search.trim().toLowerCase(Locale.ROOT) : null;
    }

    private boolean matchesSearch(Robot robot, String normalizedSearch) {
        if (normalizedSearch == null) {
            return true;
        }
        boolean nameMatches = robot.getName() != null
                && robot.getName().toLowerCase(Locale.ROOT).contains(normalizedSearch);
        boolean modelMatches = robot.getModel() != null
                && robot.getModel().toLowerCase(Locale.ROOT).contains(normalizedSearch);
        return nameMatches || modelMatches;
    }

    private String normalizeOptionalText(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private void validateTemperatureBounds(float minTemp, float maxTemp, Float targetTemp) {
        if (minTemp > maxTemp) {
            throw new BusinessRuleViolationException("Minimum temperature cannot exceed maximum temperature");
        }
        if (targetTemp != null && (targetTemp < minTemp || targetTemp > maxTemp)) {
            throw new BusinessRuleViolationException("Target temperature must be between minimum and maximum temperature");
        }
    }

    private void updateFleetRobotCounts(Fleet fleet) {
        if (fleet == null) {
            return;
        }
        List<Robot> robots = robotRepository.findByFleetId(fleet.getId());
        fleet.setNoOfRobots(robots.size());
        long activeCount = robots.stream().filter(r -> r.getLifecycle() == RobotLifecycle.ACTIVE).count();
        fleet.setNoOfActiveRobots((int) activeCount);
        fleetRepository.save(fleet);
    }

    private static boolean hasCoordinates(Location location) {
        return location != null && location.getLatitude() != null && location.getLongitude() != null;
    }

    public RobotDto toDto(Robot robot) {
        LocationDto locDto = null;
        if (robot.getLocation() != null) {
            locDto = new LocationDto(robot.getLocation().getLatitude(), robot.getLocation().getLongitude());
        }
        Parcel parcel = robot.getCurrentParcel();

        Float totalDistanceKm = null;
        Float traveledDistanceKm = null;
        if (parcel != null && parcel.getDeliveryCost() != null && parcel.getDeliveryCost().getDistanceKm() > 0) {
            totalDistanceKm = parcel.getDeliveryCost().getDistanceKm();
            if (parcel.getStatus() == ParcelStatus.DELIVERED) {
                traveledDistanceKm = totalDistanceKm;
            } else if (parcel.getStatus() == ParcelStatus.ASSIGNED) {
                traveledDistanceKm = 0.0f;
            } else if (hasCoordinates(parcel.getDeliveryLocation()) && hasCoordinates(robot.getLocation())) {
                // Measured back from the destination: the robot may start from the previous patient's address,
                // not from the hospital, so the distance from the pickup point would skew the progress.
                double remainingKm = DispatchService.distanceToPickupKm(robot.getLocation(), parcel.getDeliveryLocation());
                double clampedKm = Math.min(totalDistanceKm.doubleValue(), Math.max(0.0, totalDistanceKm - remainingKm));
                traveledDistanceKm = Math.round(clampedKm * 1000.0f) / 1000.0f;
            } else if (parcel.getPickupLocation() != null && robot.getLocation() != null) {
                double rawKm = DispatchService.distanceToPickupKm(parcel.getPickupLocation(), robot.getLocation());
                double clampedKm = Math.min(totalDistanceKm.doubleValue(), Math.max(0.0, rawKm));
                traveledDistanceKm = Math.round(clampedKm * 1000.0f) / 1000.0f;
            } else {
                traveledDistanceKm = 0.0f;
            }
        }

        RobotDto.RobotDtoBuilder builder = RobotDto.builder()
                .id(robot.getId())
                .name(robot.getName())
                .model(robot.getModel())
                .status(robot.getStatus())
                .lifecycle(robot.getLifecycle())
                .battery(robot.getBattery())
                .mileageKm(robot.getMileageKm())
                .maxSpeedKm(robot.getMaxSpeedKm())
                .maxWeight(robot.getMaxWeight())
                .curWeight(robot.getCurWeight())
                .cargoSpaceLiters(robot.getCargoSpaceLiters())
                .location(locDto)
                .fleetId(robot.getFleet() != null ? robot.getFleet().getId() : null)
                .currentParcelId(parcel != null ? parcel.getId() : null)
                .currentParcelTrackingCode(parcel != null ? parcel.getTrackingCode() : null)
                .currentParcelStatus(parcel != null ? parcel.getStatus() : null)
                .currentParcelEta(parcel != null ? parcel.getEta() : null)
                .routeDistanceTraveledKm(traveledDistanceKm)
                .routeTotalDistanceKm(totalDistanceKm)
                .returningToBase(Boolean.TRUE.equals(robot.getReturningToBase()))
                .pausedAt(robot.getPausedAt())
                .lastTelemetryAt(robot.getLastTelemetryAt());

        if (robot instanceof Refrigerated refrig) {
            builder.robotType(TYPE_REFRIGERATED)
                    .minTempC(refrig.getMinTempC())
                    .maxTempC(refrig.getMaxTempC())
                    .targetTempC(refrig.getTargetTempC())
                    .currentTempC(refrig.getCurrentTempC());
        } else {
            builder.robotType(TYPE_STANDARD);
        }

        return builder.build();
    }
}