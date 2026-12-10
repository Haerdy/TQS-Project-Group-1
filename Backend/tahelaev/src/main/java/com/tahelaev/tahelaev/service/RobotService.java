package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.dto.LocationDto;
import com.tahelaev.tahelaev.dto.RobotCreateRequestDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleUpdateDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.InvalidOperationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RobotService {

    private final RobotRepository robotRepository;
    private final FleetRepository fleetRepository;
    private final ParcelRepository parcelRepository;
    private final AlertService alertService;
    private final FleetLiveUpdatePublisher liveUpdatePublisher;
    private final Clock clock;

    public RobotDto registerRobot(RobotCreateRequestDto request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public RobotDto updateLifecycle(UUID robotId, RobotLifecycleUpdateDto request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public void deleteRobot(UUID robotId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Transactional
    public RobotDto updateTelemetry(UUID robotId, RobotTelemetryDto telemetry) {
        if (telemetry == null) {
            throw new InvalidOperationException("Telemetry payload is required");
        }
        if (telemetry.getBattery() != null && (telemetry.getBattery() < 0.0f || telemetry.getBattery() > 100.0f)) {
            throw new InvalidOperationException("Battery level must be between 0 and 100");
        }
        if (telemetry.getMileageDeltaKm() != null && telemetry.getMileageDeltaKm() < 0.0f) {
            throw new InvalidOperationException("Mileage delta cannot be negative");
        }

        Robot robot = robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + robotId));

        if (robot.getLifecycle() != RobotLifecycle.ACTIVE) {
            throw new InvalidOperationException("Only Active robots can report live telemetry");
        }

        RobotStatus previousStatus = robot.getStatus();
        boolean isPaused = previousStatus == RobotStatus.PAUSED;

        if (!isPaused && telemetry.getLocation() != null) {
            LocationDto loc = telemetry.getLocation();
            robot.setLocation(Location.builder()
                    .latitude(loc.getLatitude())
                    .longitude(loc.getLongitude())
                    .build());
        }

        if (!isPaused && telemetry.getMileageDeltaKm() != null) {
            float currentMileage = robot.getMileageKm() != null ? robot.getMileageKm() : 0.0f;
            robot.setMileageKm(currentMileage + telemetry.getMileageDeltaKm());
        }

        if (telemetry.getBattery() != null) {
            robot.setBattery(telemetry.getBattery());
        }

        if (telemetry.getCurrentTempC() != null && robot instanceof Refrigerated refrig) {
            refrig.setCurrentTempC(telemetry.getCurrentTempC());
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

        if (robot.getStatus() == RobotStatus.IDLE
                && robot.getBattery() != null
                && robot.getBattery() < AlertService.LOW_BATTERY_THRESHOLD) {
            robot.setStatus(RobotStatus.CHARGING);
        } else if (robot.getStatus() == RobotStatus.CHARGING
                && robot.getBattery() != null
                && robot.getBattery() >= 100.0f) {
            robot.setStatus(RobotStatus.IDLE);
        }

        robot.setLastTelemetryAt(LocalDateTime.now(clock));
        Robot saved = robotRepository.save(robot);

        alertService.evaluateLowBattery(saved);
        alertService.evaluateTemperature(saved);

        if (saved.getStatus() == RobotStatus.OFFLINE && previousStatus != RobotStatus.OFFLINE) {
            alertService.raiseRobotFailureAlert(saved, "Robot went offline");
        }

        if (saved.getFleet() != null) {
            alertService.checkDelayedDeliveries(saved.getFleet().getId());
        }

        RobotDto dto = toDto(saved);
        if (saved.getFleet() != null) {
            liveUpdatePublisher.publishEvent(saved.getFleet().getId(), "robot-telemetry", dto);
        }
        return dto;
    }

    @Transactional
    public RobotDto pauseRobot(UUID robotId) {
        return pauseRobot(robotId, null);
    }

    @Transactional
    public RobotDto pauseRobot(UUID robotId, UUID fleetId) {
        Robot robot = findRobotScoped(robotId, fleetId);

        if (robot.getLifecycle() != RobotLifecycle.ACTIVE) {
            throw new InvalidOperationException("Only an Active robot can be paused");
        }
        if (robot.getStatus() != RobotStatus.EN_ROUTE) {
            throw new InvalidOperationException("Only an En route robot can be paused");
        }

        robot.setStatus(RobotStatus.PAUSED);
        robot.setPausedAt(LocalDateTime.now(clock));
        Robot saved = robotRepository.save(robot);

        RobotDto dto = toDto(saved);
        if (saved.getFleet() != null) {
            liveUpdatePublisher.publishEvent(saved.getFleet().getId(), "robot-paused", dto);
        }
        return dto;
    }

    @Transactional
    public RobotDto resumeRobot(UUID robotId) {
        return resumeRobot(robotId, null);
    }

    @Transactional
    public RobotDto resumeRobot(UUID robotId, UUID fleetId) {
        Robot robot = findRobotScoped(robotId, fleetId);

        if (robot.getLifecycle() != RobotLifecycle.ACTIVE) {
            throw new InvalidOperationException("Only an Active robot can be resumed");
        }
        if (robot.getStatus() != RobotStatus.PAUSED) {
            throw new InvalidOperationException("Only a Paused robot can be resumed");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        Duration pauseDuration = Duration.ZERO;
        if (robot.getPausedAt() != null && now.isAfter(robot.getPausedAt())) {
            pauseDuration = Duration.between(robot.getPausedAt(), now);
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
        Robot saved = robotRepository.save(robot);

        RobotDto dto = toDto(saved);
        if (saved.getFleet() != null) {
            liveUpdatePublisher.publishEvent(saved.getFleet().getId(), "robot-resumed", dto);
        }
        return dto;
    }

    @Transactional(readOnly = true)
    public List<RobotDto> getFleetRobots(UUID fleetId, String type, RobotStatus status, RobotLifecycle lifecycle) {
        if (!fleetRepository.existsById(fleetId)) {
            throw new ResourceNotFoundException("Fleet not found: " + fleetId);
        }

        return robotRepository.findByFleetId(fleetId).stream()
                .filter(r -> matchesType(r, type))
                .filter(r -> status == null || r.getStatus() == status)
                .filter(r -> lifecycle == null || r.getLifecycle() == lifecycle)
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public RobotDto getRobotById(UUID robotId, UUID fleetId) {
        Robot robot = robotRepository.findByIdAndFleetId(robotId, fleetId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + robotId));
        return toDto(robot);
    }

    public RobotDto toDto(Robot robot) {
        boolean isRefrigerated = robot instanceof Refrigerated;
        Refrigerated refrig = isRefrigerated ? (Refrigerated) robot : null;
        Parcel parcel = robot.getCurrentParcel();

        LocationDto locationDto = null;
        if (robot.getLocation() != null) {
            locationDto = LocationDto.builder()
                    .latitude(robot.getLocation().getLatitude())
                    .longitude(robot.getLocation().getLongitude())
                    .build();
        }

        return RobotDto.builder()
                .id(robot.getId())
                .name(robot.getName())
                .robotType(isRefrigerated ? "REFRIGERATED" : "STANDARD")
                .status(robot.getStatus())
                .lifecycle(robot.getLifecycle())
                .battery(robot.getBattery())
                .mileageKm(robot.getMileageKm())
                .maxSpeedKm(robot.getMaxSpeedKm())
                .maxWeight(robot.getMaxWeight())
                .curWeight(robot.getCurWeight())
                .cargoSpaceLiters(robot.getCargoSpaceLiters())
                .location(locationDto)
                .fleetId(robot.getFleet() != null ? robot.getFleet().getId() : null)
                .currentParcelId(parcel != null ? parcel.getId() : null)
                .currentParcelTrackingCode(parcel != null ? parcel.getTrackingCode() : null)
                .currentParcelStatus(parcel != null ? parcel.getStatus() : null)
                .currentParcelEta(parcel != null ? parcel.getEta() : null)
                .returningToBase(Boolean.TRUE.equals(robot.getReturningToBase()))
                .pausedAt(robot.getPausedAt())
                .lastTelemetryAt(robot.getLastTelemetryAt())
                .minTempC(refrig != null ? refrig.getMinTempC() : null)
                .maxTempC(refrig != null ? refrig.getMaxTempC() : null)
                .targetTempC(refrig != null ? refrig.getTargetTempC() : null)
                .currentTempC(refrig != null ? refrig.getCurrentTempC() : null)
                .build();
    }

    private Robot findRobotScoped(UUID robotId, UUID fleetId) {
        if (fleetId != null) {
            return robotRepository.findByIdAndFleetId(robotId, fleetId)
                    .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + robotId));
        }
        return robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + robotId));
    }

    private boolean matchesType(Robot robot, String type) {
        if (type == null || type.isBlank()) {
            return true;
        }
        String normalized = type.trim().toUpperCase();
        if ("REFRIGERATED".equals(normalized)) {
            return robot instanceof Refrigerated;
        }
        if ("STANDARD".equals(normalized) || "BASE".equals(normalized)) {
            return !(robot instanceof Refrigerated);
        }
        return false;
    }
}
