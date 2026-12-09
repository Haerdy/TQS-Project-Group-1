package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.dto.RobotCreateRequestDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleUpdateDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service 
public class RobotService {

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
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public RobotDto getRobotById(UUID robotId, UUID fleetId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public RobotDto toDto(Robot robot) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
