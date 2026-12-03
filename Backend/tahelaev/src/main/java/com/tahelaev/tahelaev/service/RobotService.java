package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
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
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.BadRequestException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RobotService {

    public static final float BATTERY_DRAIN_PER_KM = 5.0f;
    public static final float LOW_BATTERY_THRESHOLD = 20.0f;
    public static final float SAFE_MIN_TEMP_C = 2.0f;
    public static final float SAFE_MAX_TEMP_C = 8.0f;

    private static final String TYPE_REFRIGERATED = "REFRIGERATED";
    private static final String TYPE_STANDARD = "STANDARD";
    private static final String TYPE_BASE = "BASE";

    private final RobotRepository robotRepository;
    private final FleetRepository fleetRepository;
    private final AlertService alertService;

    @Transactional
    public RobotDto registerRobot(RobotCreateRequestDto request) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new BadRequestException("Robot name is required");
        }
        String trimmedName = request.getName().trim();

        if (request.getMaxWeight() == null || request.getMaxWeight() <= 0) {
            throw new BadRequestException("Payload capacity must be greater than 0");
        }

        if (request.getFleetId() == null) {
            throw new BadRequestException("Fleet ID is required");
        }

        if (request.getMaxSpeedKm() != null && request.getMaxSpeedKm() <= 0) {
            throw new BadRequestException("Max speed must be greater than 0");
        }

        if (request.getCargoSpaceLiters() != null && request.getCargoSpaceLiters() <= 0) {
            throw new BadRequestException("Cargo space must be greater than 0");
        }

        Fleet fleet = fleetRepository.findById(request.getFleetId())
                .orElseThrow(() -> new ResourceNotFoundException("Fleet not found with id: " + request.getFleetId()));

        if (robotRepository.existsByFleetIdAndNameIgnoreCase(fleet.getId(), trimmedName)) {
            throw new BadRequestException("Robot name already exists in this hospital: " + trimmedName);
        }

        String normalizedType = normalizeRobotType(request.getRobotType());
        String trimmedModel = normalizeOptionalText(request.getModel());
        float maxSpeed = request.getMaxSpeedKm() != null ? request.getMaxSpeedKm() : 20.0f;
        double cargoSpace = request.getCargoSpaceLiters() != null ? request.getCargoSpaceLiters() : 50.0;

        Robot robot;
        if (TYPE_REFRIGERATED.equals(normalizedType)) {
            float minTemp = request.getMinTempC() != null ? request.getMinTempC() : SAFE_MIN_TEMP_C;
            float maxTemp = request.getMaxTempC() != null ? request.getMaxTempC() : SAFE_MAX_TEMP_C;
            float targetTemp = request.getTargetTempC() != null ? request.getTargetTempC() : 4.0f;
            validateTemperatureBounds(minTemp, maxTemp, targetTemp);

            robot = Refrigerated.builder()
                    .name(trimmedName)
                    .model(trimmedModel)
                    .fleet(fleet)
                    .status(RobotStatus.OFFLINE)
                    .lifecycle(RobotLifecycle.REGISTERED)
                    .battery(100.0f)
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
        } else {
            robot = Standard.builder()
                    .name(trimmedName)
                    .model(trimmedModel)
                    .fleet(fleet)
                    .status(RobotStatus.OFFLINE)
                    .lifecycle(RobotLifecycle.REGISTERED)
                    .battery(100.0f)
                    .mileageKm(0.0f)
                    .maxSpeedKm(maxSpeed)
                    .maxWeight(request.getMaxWeight())
                    .curWeight(0.0f)
                    .cargoSpaceLiters(cargoSpace)
                    .build();
        }

        robot = robotRepository.save(robot);
        updateFleetRobotCounts(fleet);

        return toDto(robot);
    }

    @Transactional
    public RobotDto updateRobot(UUID robotId, UUID fleetId, RobotUpdateRequestDto request) {
        Robot robot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found"));

        // US03: Operational status is read-only and cannot be edited by hand
        if (request.getStatus() != null) {
            throw new BadRequestException("Operational status cannot be edited manually");
        }

        if (request.getName() != null) {
            if (request.getName().isBlank()) {
                throw new BadRequestException("Robot name is required");
            }
            String trimmedName = request.getName().trim();
            if (robotRepository.existsByFleetIdAndNameIgnoreCaseAndIdNot(fleetId, trimmedName, robotId)) {
                throw new BadRequestException("Robot name already exists in this hospital: " + trimmedName);
            }
            robot.setName(trimmedName);
        }

        if (request.getModel() != null) {
            robot.setModel(normalizeOptionalText(request.getModel()));
        }

        if (request.getMaxWeight() != null) {
            if (request.getMaxWeight() <= 0) {
                throw new BadRequestException("Payload capacity must be greater than 0");
            }
            robot.setMaxWeight(request.getMaxWeight());
        }

        if (request.getMaxSpeedKm() != null) {
            if (request.getMaxSpeedKm() <= 0) {
                throw new BadRequestException("Max speed must be greater than 0");
            }
            robot.setMaxSpeedKm(request.getMaxSpeedKm());
        }

        if (request.getCargoSpaceLiters() != null) {
            if (request.getCargoSpaceLiters() <= 0) {
                throw new BadRequestException("Cargo space must be greater than 0");
            }
            robot.setCargoSpaceLiters(request.getCargoSpaceLiters());
        }

        if (robot instanceof Refrigerated refrigerated) {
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

        robot = robotRepository.save(robot);
        return toDto(robot);
    }

    @Transactional
    public RobotDto updateLifecycle(UUID robotId, RobotLifecycleUpdateDto request) {
        Robot robot = robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found with id: " + robotId));

        RobotLifecycle current = robot.getLifecycle();
        RobotLifecycle next = request.getLifecycle();

        if (current == next) {
            return toDto(robot);
        }

        // BR6: Check if allowed transition
        boolean isAllowed = switch (current) {
            case REGISTERED -> next == RobotLifecycle.ACTIVE || next == RobotLifecycle.RETIRED;
            case ACTIVE -> next == RobotLifecycle.OUT_OF_SERVICE || next == RobotLifecycle.RETIRED;
            case OUT_OF_SERVICE -> next == RobotLifecycle.ACTIVE || next == RobotLifecycle.RETIRED;
            case RETIRED -> false; // Retired is final
        };

        if (!isAllowed) {
            throw new IllegalStateException("Transition not allowed");
        }

        // BR6: No change to OUT_OF_SERVICE or RETIRED during an active delivery
        if ((next == RobotLifecycle.OUT_OF_SERVICE || next == RobotLifecycle.RETIRED) && robot.getCurrentParcel() != null) {
            throw new IllegalStateException("Robot has an active delivery");
        }

        robot.setLifecycle(next);

        // When activated, set to IDLE
        if (next == RobotLifecycle.ACTIVE && robot.getStatus() == RobotStatus.OFFLINE) {
            robot.setStatus(RobotStatus.IDLE);
        } else if (next == RobotLifecycle.OUT_OF_SERVICE || next == RobotLifecycle.RETIRED) {
            robot.setStatus(RobotStatus.OFFLINE);
        }

        robot = robotRepository.save(robot);
        updateFleetRobotCounts(robot.getFleet());

        return toDto(robot);
    }

    @Transactional
    public void deleteRobot(UUID robotId, UUID fleetId) {
        Robot robot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found"));

        if (robot.getLifecycle() != RobotLifecycle.REGISTERED) {
            throw new IllegalStateException("Retire this robot instead");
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

        if (telemetry.getLocation() != null) {
            robot.setLocation(new Location(telemetry.getLocation().getLatitude(), telemetry.getLocation().getLongitude()));
        }

        if (telemetry.getStatus() != null) {
            robot.setStatus(telemetry.getStatus());
        }

        boolean batteryUpdated = false;
        if (telemetry.getMileageDeltaKm() != null && telemetry.getMileageDeltaKm() > 0) {
            float currentMileage = robot.getMileageKm() != null ? robot.getMileageKm() : 0.0f;
            robot.setMileageKm(currentMileage + telemetry.getMileageDeltaKm());

            // BR2: Battery drains 5%/km with distance when explicit battery reading is not provided
            if (telemetry.getBattery() == null) {
                float currentBattery = robot.getBattery() != null ? robot.getBattery() : 100.0f;
                float drained = Math.max(0.0f, currentBattery - (telemetry.getMileageDeltaKm() * BATTERY_DRAIN_PER_KM));
                robot.setBattery(drained);
                batteryUpdated = true;
            }
        }

        if (telemetry.getBattery() != null) {
            robot.setBattery(Math.max(0.0f, Math.min(100.0f, telemetry.getBattery())));
            batteryUpdated = true;
        }

        if (batteryUpdated) {
            // BR8: Low battery alert threshold 20%
            if (robot.getBattery() < LOW_BATTERY_THRESHOLD) {
                if (robot.getFleet() != null) {
                    alertService.createAlert(
                            robot.getFleet().getId(),
                            robot.getId(),
                            AlertType.LOW_BATTERY,
                            String.format("Low battery: %s (%.0f %%)", robot.getName(), robot.getBattery()),
                            robot.getBattery()
                    );
                }

                if (robot.getStatus() == RobotStatus.IDLE) {
                    robot.setStatus(RobotStatus.CHARGING);
                }
            } else if (robot.getBattery() >= 100.0f && robot.getStatus() == RobotStatus.CHARGING) {
                robot.setStatus(RobotStatus.IDLE);
            }
        }

        if (robot instanceof Refrigerated refrigerated && telemetry.getCurrentTempC() != null) {
            refrigerated.setCurrentTempC(telemetry.getCurrentTempC());

            // BR9: Refrigerated safe range 2.0 to 8.0 °C inclusive
            if (!isTemperatureInSafeRange(refrigerated.getCurrentTempC()) && robot.getFleet() != null) {
                alertService.createAlert(
                        robot.getFleet().getId(),
                        robot.getId(),
                        AlertType.TEMP_OUT_OF_RANGE,
                        String.format("Temperature out of range: %s (%.1f °C)", robot.getName(), refrigerated.getCurrentTempC()),
                        refrigerated.getCurrentTempC()
                );
            }
        }

        return toDto(robotRepository.save(robot));
    }

    @Transactional
    public RobotDto pauseRobot(UUID robotId) {
        Robot robot = robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found with id: " + robotId));
        if (robot.getStatus() == RobotStatus.EN_ROUTE) {
            robot.setStatus(RobotStatus.PAUSED);
            robot = robotRepository.save(robot);
        }
        return toDto(robot);
    }

    @Transactional
    public RobotDto resumeRobot(UUID robotId) {
        Robot robot = robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found with id: " + robotId));
        if (robot.getStatus() == RobotStatus.PAUSED) {
            robot.setStatus(RobotStatus.EN_ROUTE);
            robot = robotRepository.save(robot);
        }
        return toDto(robot);
    }

    public List<RobotDto> getFleetRobots(UUID fleetId, String type, RobotStatus status, RobotLifecycle lifecycle) {
        return getFleetRobots(fleetId, type, status, lifecycle, null);
    }

    public List<RobotDto> getFleetRobots(UUID fleetId, String type, RobotStatus status, RobotLifecycle lifecycle, String search) {
        List<Robot> list = robotRepository.findByFleetId(fleetId);
        String normalizedSearch = search != null && !search.isBlank() ? search.trim().toLowerCase(Locale.ROOT) : null;

        return list.stream()
                .filter(r -> matchesType(r, type))
                .filter(r -> status == null || r.getStatus() == status)
                .filter(r -> lifecycle == null || r.getLifecycle() == lifecycle)
                .filter(r -> matchesSearch(r, normalizedSearch))
                .map(this::toDto)
                .toList();
    }

    public RobotDto getRobotById(UUID robotId, UUID fleetId) {
        Robot robot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found"));
        return toDto(robot);
    }

    public static boolean isTemperatureInSafeRange(float tempC) {
        return tempC >= SAFE_MIN_TEMP_C && tempC <= SAFE_MAX_TEMP_C;
    }

    private String normalizeRobotType(String robotType) {
        if (robotType == null || robotType.isBlank()) {
            throw new BadRequestException("Robot type is required (STANDARD, BASE, or REFRIGERATED)");
        }
        String upper = robotType.trim().toUpperCase(Locale.ROOT);
        if (TYPE_REFRIGERATED.equals(upper)) {
            return TYPE_REFRIGERATED;
        }
        if (TYPE_STANDARD.equals(upper) || TYPE_BASE.equals(upper)) {
            return TYPE_STANDARD;
        }
        throw new BadRequestException("Invalid robot type: " + robotType + ". Allowed values: STANDARD, BASE, REFRIGERATED");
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
            throw new BadRequestException("Minimum temperature cannot exceed maximum temperature");
        }
        if (targetTemp != null && (targetTemp < minTemp || targetTemp > maxTemp)) {
            throw new BadRequestException("Target temperature must be between minimum and maximum temperature");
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

    public RobotDto toDto(Robot robot) {
        LocationDto locDto = null;
        if (robot.getLocation() != null) {
            locDto = new LocationDto(robot.getLocation().getLatitude(), robot.getLocation().getLongitude());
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
                .currentParcelId(robot.getCurrentParcel() != null ? robot.getCurrentParcel().getId() : null);

        if (robot instanceof Refrigerated refrig) {
            Boolean outOfRange = refrig.getCurrentTempC() != null
                    ? !isTemperatureInSafeRange(refrig.getCurrentTempC())
                    : null;
            String tempState = outOfRange != null
                    ? (outOfRange ? "out of range" : "in range")
                    : null;

            builder.robotType(TYPE_REFRIGERATED)
                    .minTempC(refrig.getMinTempC())
                    .maxTempC(refrig.getMaxTempC())
                    .targetTempC(refrig.getTargetTempC())
                    .currentTempC(refrig.getCurrentTempC())
                    .temperatureOutOfRange(outOfRange)
                    .temperatureState(tempState);
        } else {
            builder.robotType(TYPE_STANDARD);
        }

        return builder.build();
    }
}
