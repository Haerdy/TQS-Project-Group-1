package com.tahelaev.tahelaev.fleet.port;

import java.time.Instant;
import java.util.UUID;

public record VehicleFaultEvent(
        UUID fleetId,
        UUID vehicleId,
        Instant timestamp,
        String eventType,
        String severity,
        String faultCode
) {
}