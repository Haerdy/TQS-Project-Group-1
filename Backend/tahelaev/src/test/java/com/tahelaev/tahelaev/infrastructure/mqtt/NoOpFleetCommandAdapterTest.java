package com.tahelaev.tahelaev.infrastructure.mqtt;

import org.junit.jupiter.api.Test;

import com.tahelaev.tahelaev.fleet.port.FleetCommandPort;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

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
        assertDoesNotThrow(() -> adapter.sendReturnToBaseCommand(fleetId, vehicleId));
    }
    @Test
    void defaultSendUnlockCommandDelegatesWithNullDestinationCoordinates() {
        FleetCommandPort port = mock(FleetCommandPort.class);
        UUID fleetId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();

        org.mockito.Mockito.doCallRealMethod().when(port).sendUnlockCommand(fleetId, vehicleId);
        port.sendUnlockCommand(fleetId, vehicleId);

        verify(port).sendUnlockCommand(fleetId, vehicleId, null, null);
    }
}