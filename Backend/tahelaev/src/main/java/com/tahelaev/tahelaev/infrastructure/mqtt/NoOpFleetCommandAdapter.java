package com.tahelaev.tahelaev.infrastructure.mqtt;

import com.tahelaev.tahelaev.fleet.port.FleetCommandPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Slf4j
@Component
@ConditionalOnProperty(name = "mqtt.enabled", havingValue = "false", matchIfMissing = true)
public class NoOpFleetCommandAdapter implements FleetCommandPort {

    @Override
    public void sendUnlockCommand(UUID fleetId, UUID vehicleId) {
        log.debug("MQTT disabled - ignoring unlock command for vehicle {} in fleet {}", vehicleId, fleetId);
    }

    @Override
    public void sendLockCommand(UUID fleetId, UUID vehicleId) {
        log.debug("MQTT disabled - ignoring lock command for vehicle {} in fleet {}", vehicleId, fleetId);
    }

    @Override
    public void sendPauseCommand(UUID fleetId, UUID vehicleId) {
        log.debug("MQTT disabled - ignoring pause command for vehicle {} in fleet {}", vehicleId, fleetId);
    }

    @Override
    public void sendResumeCommand(UUID fleetId, UUID vehicleId) {
        log.debug("MQTT disabled - ignoring resume command for vehicle {} in fleet {}", vehicleId, fleetId);
    }

    @Override
    public void sendRepairCommand(UUID fleetId, UUID vehicleId) {
        log.debug("MQTT disabled - ignoring repair command for vehicle {} in fleet {}", vehicleId, fleetId);
    }

    @Override
    public void sendPingCommand(UUID fleetId, UUID vehicleId) {
        log.debug("MQTT disabled - ignoring ping command for vehicle {} in fleet {}", vehicleId, fleetId);
    }
}