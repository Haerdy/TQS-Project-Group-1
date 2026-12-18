package com.tahelaev.tahelaev.fleet.port;

import java.util.UUID;

/**
 * Outbound port for sending operational commands to fleet vehicles.
 * Business services depend only on this interface, allowing the underlying
 * simulator or transport protocol (MQTT, REST, etc.) to be swapped via adapters.
 */
public interface FleetCommandPort {

    default void sendUnlockCommand(UUID fleetId, UUID vehicleId) {
        sendUnlockCommand(fleetId, vehicleId, null, null);
    }

    void sendUnlockCommand(UUID fleetId, UUID vehicleId, Double destLat, Double destLon);

    void sendLockCommand(UUID fleetId, UUID vehicleId);

    void sendPauseCommand(UUID fleetId, UUID vehicleId);

    void sendResumeCommand(UUID fleetId, UUID vehicleId);

    void sendRepairCommand(UUID fleetId, UUID vehicleId);

    void sendPingCommand(UUID fleetId, UUID vehicleId);

    /**
     * Recall to base (BR12 / US11): the vehicle drops its current route, resumes if paused,
     * and drives to the nearest hub.
     */
    void sendReturnToBaseCommand(UUID fleetId, UUID vehicleId);
}