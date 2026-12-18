package com.tahelaev.tahelaev.fleet.port;

import java.time.Instant;
import java.util.UUID;

public record VehicleTelemetry(
        UUID fleetId,
        UUID vehicleId,
        Instant timestamp,
        float batteryPercent,
        boolean locked,
        Double latitude,
        Double longitude,
        String hubId,
        String faultCode,
        float speedKmh
) {
}