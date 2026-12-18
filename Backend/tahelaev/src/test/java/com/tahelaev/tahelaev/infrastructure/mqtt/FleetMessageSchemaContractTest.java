package com.tahelaev.tahelaev.infrastructure.mqtt;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.tahelaev.tahelaev.service.TelemetryIngestionService;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Checks the MQTT messages against the JSON Schemas in {@code contracts/schemas}, the contract shared with the
 * fleet simulator: what the backend sends (commands) and what it expects to receive (telemetry, events, responses).
 */
class FleetMessageSchemaContractTest {

    private static final String SCHEMA_BASE = "https://fleet-telemetry-contract.example/v1/";
    private static final String FLEET_ID = "11111111-1111-1111-1111-111111111111";
    private static final String VEHICLE_ID = "10101010-0001-0000-0000-000000000001";

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private final SchemaRegistry registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12,
            builder -> builder.schemaIdResolvers(resolvers -> resolvers.mapPrefix(SCHEMA_BASE, "classpath:contracts/schemas/")));
    private final MqttFleetAdapter adapter = new MqttFleetAdapter(
            mock(TelemetryIngestionService.class), objectMapper,
            Clock.fixed(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC));

    @Test
    void commandsBuiltByTheBackendMatchTheCommandSchema() {
        UUID fleetId = UUID.fromString(FLEET_ID);
        UUID vehicleId = UUID.fromString(VEHICLE_ID);

        assertThat(errors("command", adapter.buildCommandPayload(fleetId, vehicleId))).isEmpty();
        assertThat(errors("command", adapter.buildCommandPayload(
                fleetId, vehicleId, Map.of("destLat", 40.6304, "destLon", -8.6577)))).isEmpty();
    }

    @Test
    void commandWithOnlyOneDestinationCoordinateIsRejectedBySchema() {
        String json = adapter.buildCommandPayload(UUID.fromString(FLEET_ID), UUID.fromString(VEHICLE_ID),
                Map.of("destLat", 40.6304));

        assertThat(errors("command", json)).isNotEmpty();
    }

    @Test
    void simulatorTelemetryEventAndResponseShapesMatchTheirSchemas() {
        assertThat(errors("telemetry", envelope("telemetry", """
                {"batteryPercent": 88.5, "lockState": "unlocked", "position": {"lat": 40.6345, "lon": -8.6542},
                 "hubId": null, "faultCode": null, "speedKmh": 120.0}"""))).isEmpty();
        assertThat(errors("event", envelope("event", """
                {"eventType": "FAULT_RAISED", "severity": "CRITICAL", "faultCode": "BATTERY_DEPLETED", "lockState": null}""")))
                .isEmpty();
        assertThat(errors("response", envelope("response", """
                {"commandId": "%s", "command": "return", "status": "COMPLETED", "reason": null}"""
                .formatted(UUID.randomUUID())))).isEmpty();
        assertThat(errors("response", envelope("response", """
                {"commandId": "%s", "command": "lock", "status": "REJECTED", "reason": "NOT_AT_DESTINATION"}"""
                .formatted(UUID.randomUUID())))).isEmpty();
    }

    @Test
    void invalidTelemetryIsRejectedBySchema() {
        assertThat(errors("telemetry", envelope("telemetry", """
                {"batteryPercent": 140, "lockState": "open", "position": null, "hubId": null, "faultCode": null}""")))
                .isNotEmpty();
    }

    private String envelope(String type, String data) {
        return """
                {"schemaVersion": "1.0.0", "messageId": "%s", "type": "%s", "timestamp": "2026-12-18T10:00:00Z",
                 "fleetId": "%s", "vehicleId": "%s", "data": %s}"""
                .formatted(UUID.randomUUID(), type, FLEET_ID, VEHICLE_ID, data);
    }

    private List<Error> errors(String schemaName, String json) {
        Schema schema = registry.getSchema(SchemaLocation.of(SCHEMA_BASE + schemaName + ".schema.json"));
        JsonNode node = objectMapper.readTree(json);
        return schema.validate(node);
    }
}
