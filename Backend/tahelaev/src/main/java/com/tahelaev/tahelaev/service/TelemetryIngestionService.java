package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.fleet.port.VehicleFaultEvent;
import com.tahelaev.tahelaev.fleet.port.VehicleTelemetry;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class TelemetryIngestionService {

    static final float LOW_BATTERY_THRESHOLD = 20.0f;

    private final RobotRepository robotRepository;
    private final AlertRepository alertRepository;
    private final AlertService alertService;
    private final DispatchService dispatchService;
    private final RobotService robotService;
    private final FleetLiveUpdatePublisher liveUpdatePublisher;

    @Transactional
    public void onTelemetryReceived(VehicleTelemetry telemetry) {
        Optional<Robot> robotOpt = robotRepository.findByIdAndFleetId(telemetry.vehicleId(), telemetry.fleetId());
        if (robotOpt.isEmpty()) {
            log.debug("Ignoring telemetry for unknown vehicle {} in fleet {}", telemetry.vehicleId(), telemetry.fleetId());
            return;
        }

        Robot robot = robotOpt.get();
        robot.setBattery(telemetry.batteryPercent());
        if (telemetry.latitude() != null && telemetry.longitude() != null) {
            robot.setLocation(Location.builder()
                    .latitude(telemetry.latitude())
                    .longitude(telemetry.longitude())
                    .build());
        }

        LocalDateTime eventTime = telemetry.timestamp() != null
                ? LocalDateTime.ofInstant(telemetry.timestamp(), ZoneOffset.UTC)
                : LocalDateTime.now(ZoneOffset.UTC);
        robot.setLastTelemetryAt(eventTime);
        robot.setStatus(resolveRobotStatus(telemetry));

        Robot savedRobot = robotRepository.save(robot);

        if (telemetry.batteryPercent() < LOW_BATTERY_THRESHOLD
                && alertRepository.findFirstByRobotIdAndTypeAndAcknowledgedFalse(savedRobot.getId(), AlertType.LOW_BATTERY).isEmpty()) {
            alertService.createAlert(
                    telemetry.fleetId(),
                    savedRobot.getId(),
                    AlertType.LOW_BATTERY,
                    "Low battery (" + Math.round(telemetry.batteryPercent()) + "%) on robot " + savedRobot.getName(),
                    telemetry.batteryPercent()
            );
        }

        liveUpdatePublisher.publishEvent(telemetry.fleetId(), "robot-telemetry", robotService.toDto(savedRobot));
    }

    @Transactional
    public void onFaultEventReceived(VehicleFaultEvent event) {
        Optional<Robot> robotOpt = robotRepository.findByIdAndFleetId(event.vehicleId(), event.fleetId());
        if (robotOpt.isEmpty()) {
            log.debug("Ignoring event {} for unknown vehicle {} in fleet {}", event.eventType(), event.vehicleId(), event.fleetId());
            return;
        }

        if ("FAULT_RAISED".equalsIgnoreCase(event.eventType())) {
            String reason = event.faultCode() != null ? event.faultCode() : "Telemetry fault raised";
            dispatchService.handleRobotMalfunction(event.vehicleId(), reason);
        } else if ("FAULT_CLEARED".equalsIgnoreCase(event.eventType())) {
            Robot robot = robotOpt.get();
            if (robot.getStatus() == RobotStatus.OFFLINE) {
                robot.setStatus(RobotStatus.IDLE);
                robotRepository.save(robot);
            }
        }

        robotRepository.findByIdAndFleetId(event.vehicleId(), event.fleetId())
                .ifPresent(updated -> liveUpdatePublisher.publishEvent(
                        event.fleetId(),
                        "robot-event",
                        robotService.toDto(updated)
                ));
    }

    private RobotStatus resolveRobotStatus(VehicleTelemetry telemetry) {
        if (telemetry.faultCode() != null && !telemetry.faultCode().isBlank()) {
            return RobotStatus.OFFLINE;
        }
        if (!telemetry.locked()) {
            return RobotStatus.EN_ROUTE;
        }
        if (telemetry.hubId() != null && telemetry.batteryPercent() < 100.0f) {
            return RobotStatus.CHARGING;
        }
        return RobotStatus.IDLE;
    }
}