package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.RobotLifecycleLog;
import com.tahelaev.tahelaev.dto.LocationDto;
import com.tahelaev.tahelaev.dto.RobotCreateRequestDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleLogDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleUpdateDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.InvalidLifecycleTransitionException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.RobotLifecycleLogRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class RobotService {

    private final RobotRepository robotRepository;
    private final RobotLifecycleLogRepository robotLifecycleLogRepository;

    public RobotDto registerRobot(RobotCreateRequestDto request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    /**
     * Transitions a robot's lifecycle state according to BR6 and records an audit log entry.
     */
    @Transactional
    public RobotDto updateLifecycle(UUID robotId, RobotLifecycleUpdateDto request) {
        Robot robot = findRobotOrThrow(robotId);
        RobotLifecycle current = robot.getLifecycle();
        RobotLifecycle target = request.getLifecycle();

        if (!current.canTransitionTo(target)) {
            throw new InvalidLifecycleTransitionException("Transition not allowed");
        }

        if ((target == RobotLifecycle.OUT_OF_SERVICE || target == RobotLifecycle.RETIRED)
                && hasActiveDelivery(robot)) {
            throw new InvalidLifecycleTransitionException("Robot has an active delivery");
        }

        applyLifecycleSideEffects(robot, current, target);
        robot.setLifecycle(target);
        Robot savedRobot = robotRepository.save(robot);

        String actor = (request.getChangedBy() != null && !request.getChangedBy().isBlank())
                ? request.getChangedBy().trim()
                : "system";
        LocalDateTime changedAt = LocalDateTime.now();

        RobotLifecycleLog auditLog = RobotLifecycleLog.builder()
                .robot(savedRobot)
                .fromLifecycle(current)
                .toLifecycle(target)
                .changedBy(actor)
                .changedAt(changedAt)
                .build();
        robotLifecycleLogRepository.save(auditLog);

        log.info("Robot {} ({}) lifecycle changed from {} to {} by {} at {}",
                savedRobot.getName(), savedRobot.getId(), current, target, actor, changedAt);

        return toDto(savedRobot);
    }

    /**
     * Returns the allowed next lifecycle states for the given robot (US04).
     */
    @Transactional(readOnly = true)
    public List<RobotLifecycle> getAllowedLifecycleTransitions(UUID robotId) {
        Robot robot = findRobotOrThrow(robotId);
        return robot.getLifecycle().getAllowedNextStates();
    }

    /**
     * Returns the lifecycle transition audit history for the given robot, newest first.
     */
    @Transactional(readOnly = true)
    public List<RobotLifecycleLogDto> getLifecycleHistory(UUID robotId) {
        findRobotOrThrow(robotId);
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

    public void deleteRobot(UUID robotId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public RobotDto updateTelemetry(UUID robotId, RobotTelemetryDto telemetry) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public RobotDto pauseRobot(UUID robotId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public RobotDto resumeRobot(UUID robotId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public List<RobotDto> getFleetRobots(UUID fleetId, String type, RobotStatus status, RobotLifecycle lifecycle) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public RobotDto getRobotById(UUID robotId, UUID fleetId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public RobotDto toDto(Robot robot) {
        Location loc = robot.getLocation();
        LocationDto locationDto = loc != null
                ? LocationDto.builder().latitude(loc.getLatitude()).longitude(loc.getLongitude()).build()
                : null;

        RobotDto.RobotDtoBuilder builder = RobotDto.builder()
                .id(robot.getId())
                .name(robot.getName())
                .robotType(robot instanceof Refrigerated ? "REFRIGERATED" : "STANDARD")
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
                .currentParcelId(robot.getCurrentParcel() != null ? robot.getCurrentParcel().getId() : null);

        if (robot instanceof Refrigerated refrigerated) {
            builder.minTempC(refrigerated.getMinTempC())
                    .maxTempC(refrigerated.getMaxTempC())
                    .targetTempC(refrigerated.getTargetTempC())
                    .currentTempC(refrigerated.getCurrentTempC());
        }

        return builder.build();
    }

    private Robot findRobotOrThrow(UUID robotId) {
        return robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + robotId));
    }

    private boolean hasActiveDelivery(Robot robot) {
        if (robot.getStatus() == RobotStatus.EN_ROUTE || robot.getStatus() == RobotStatus.PAUSED) {
            return true;
        }
        Parcel parcel = robot.getCurrentParcel();
        if (parcel == null) {
            return false;
        }
        ParcelStatus parcelStatus = parcel.getStatus();
        return parcelStatus == null
                || parcelStatus == ParcelStatus.CREATED
                || parcelStatus == ParcelStatus.ASSIGNED
                || parcelStatus == ParcelStatus.IN_TRANSIT;
    }

    private void applyLifecycleSideEffects(Robot robot, RobotLifecycle from, RobotLifecycle to) {
        if (to == RobotLifecycle.ACTIVE && robot.getStatus() == RobotStatus.OFFLINE) {
            robot.setStatus(RobotStatus.IDLE);
        } else if (to == RobotLifecycle.OUT_OF_SERVICE || to == RobotLifecycle.RETIRED) {
            robot.setStatus(RobotStatus.OFFLINE);
        }

        Fleet fleet = robot.getFleet();
        if (fleet != null) {
            if (from != RobotLifecycle.ACTIVE && to == RobotLifecycle.ACTIVE) {
                fleet.setNoOfActiveRobots(fleet.getNoOfActiveRobots() + 1);
            } else if (from == RobotLifecycle.ACTIVE && to != RobotLifecycle.ACTIVE) {
                fleet.setNoOfActiveRobots(Math.max(0, fleet.getNoOfActiveRobots() - 1));
            }
        }
    }
}
