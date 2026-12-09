package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.dto.RobotCreateRequestDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleUpdateDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.dto.LocationDto;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.domain.Refrigerated;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service 
@RequiredArgsConstructor
public class RobotService {

    private final RobotRepository robotRepository;

    public RobotDto registerRobot(RobotCreateRequestDto request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public RobotDto updateLifecycle(UUID robotId, RobotLifecycleUpdateDto request) {
        throw new UnsupportedOperationException("Not implemented yet");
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
        return robotRepository.findByFleetId(fleetId).stream()
                .filter(robot -> type == null || type.isBlank() || robot.getClass().getSimpleName().equalsIgnoreCase(type))
                .filter(robot -> status == null || robot.getStatus() == status)
                .filter(robot -> lifecycle == null || robot.getLifecycle() == lifecycle)
                .map(this::toDto).toList();
    }

    public RobotDto getRobotById(UUID robotId, UUID fleetId) {
        return robotRepository.findByIdAndFleetId(robotId, fleetId).map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found"));
    }

    public RobotDto toDto(Robot robot) {
        RobotDto.RobotDtoBuilder builder = RobotDto.builder().id(robot.getId()).name(robot.getName())
                .robotType(robot instanceof Refrigerated ? "REFRIGERATED" : "STANDARD")
                .status(robot.getStatus()).lifecycle(robot.getLifecycle()).battery(robot.getBattery())
                .mileageKm(robot.getMileageKm()).maxSpeedKm(robot.getMaxSpeedKm()).maxWeight(robot.getMaxWeight())
                .curWeight(robot.getCurWeight()).cargoSpaceLiters(robot.getCargoSpaceLiters())
                .location(robot.getLocation() == null ? null : LocationDto.builder()
                        .latitude(robot.getLocation().getLatitude()).longitude(robot.getLocation().getLongitude()).build())
                .fleetId(robot.getFleet() == null ? null : robot.getFleet().getId())
                .currentParcelId(robot.getCurrentParcel() == null ? null : robot.getCurrentParcel().getId());
        if (robot instanceof Refrigerated refrigerated) {
            builder.minTempC(refrigerated.getMinTempC()).maxTempC(refrigerated.getMaxTempC())
                    .targetTempC(refrigerated.getTargetTempC()).currentTempC(refrigerated.getCurrentTempC());
        }
        return builder.build();
    }
}
