package com.tahelaev.tahelaev.infrastructure.mqtt;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class NoOpFleetCommandAdapterTest {

    private final NoOpFleetCommandAdapter adapter = new NoOpFleetCommandAdapter();

    @Test
    void allCommandsAreNoOpAndDoNotThrow() {
        UUID fleetId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();

        assertDoesNotThrow(() -> adapter.sendUnlockCommand(fleetId, vehicleId));
        assertDoesNotThrow(() -> adapter.sendLockCommand(fleetId, vehicleId));
        assertDoesNotThrow(() -> adapter.sendPauseCommand(fleetId, vehicleId));
        assertDoesNotThrow(() -> adapter.sendResumeCommand(fleetId, vehicleId));
        assertDoesNotThrow(() -> adapter.sendRepairCommand(fleetId, vehicleId));
        assertDoesNotThrow(() -> adapter.sendPingCommand(fleetId, vehicleId));
    }
}