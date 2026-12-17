package com.tahelaev.tahelaev.infrastructure.mqtt;

import com.tahelaev.tahelaev.fleet.port.FleetCommandPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Slf4j
@Component
public class NoOpFleetCommandAdapter implements FleetCommandPort {

    @Override
    public void sendUnlockCommand(UUID fleetId, UUID vehicleId) {
        sendUnlockCommand(fleetId, vehicleId, null, null);
    }

    @Override
    public void sendUnlockCommand(UUID fleetId, UUID vehicleId, Double destLat, Double destLon) {
        log.debug("NoOpFleetCommandAdapter: ignoring unlock command for fleet {} vehicle {} (dest={}, {})",
                fleetId, vehicleId, destLat, destLon);
    }

    @Override
    public void sendLockCommand(UUID fleetId, UUID vehicleId) {
        log.debug("NoOpFleetCommandAdapter: ignoring lock command for fleet {} vehicle {}", fleetId, vehicleId);
    }

    @Override
    public void sendPauseCommand(UUID fleetId, UUID vehicleId) {
        log.debug("NoOpFleetCommandAdapter: ignoring pause command for fleet {} vehicle {}", fleetId, vehicleId);
    }

    @Override
    public void sendResumeCommand(UUID fleetId, UUID vehicleId) {
        log.debug("NoOpFleetCommandAdapter: ignoring resume command for fleet {} vehicle {}", fleetId, vehicleId);
    }

    @Override
    public void sendRepairCommand(UUID fleetId, UUID vehicleId) {
        log.debug("NoOpFleetCommandAdapter: ignoring repair command for fleet {} vehicle {}", fleetId, vehicleId);
    }

    @Override
    public void sendPingCommand(UUID fleetId, UUID vehicleId) {
        log.debug("NoOpFleetCommandAdapter: ignoring ping command for fleet {} vehicle {}", fleetId, vehicleId);
    }
}