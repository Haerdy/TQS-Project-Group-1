package com.tahelaev.tahelaev.infrastructure.mqtt;

import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt5.Mqtt5AsyncClient;
import com.tahelaev.tahelaev.fleet.port.FleetCommandPort;
import com.tahelaev.tahelaev.fleet.port.VehicleFaultEvent;
import com.tahelaev.tahelaev.fleet.port.VehicleTelemetry;
import com.tahelaev.tahelaev.service.TelemetryIngestionService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Primary
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "mqtt.enabled", havingValue = "true")
public class MqttFleetAdapter implements FleetCommandPort {

    private static final String SCHEMA_VERSION = "1.0.0";

    private final TelemetryIngestionService telemetryIngestionService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Value("${mqtt.broker.host:localhost}")
    private String brokerHost;

    @Value("${mqtt.broker.port:1883}")
    private int brokerPort;

    private Mqtt5AsyncClient client;

    @PostConstruct
    public void connectAndSubscribe() {
        log.info("Initializing MqttFleetAdapter targeting {}:{}", brokerHost, brokerPort);
        client = MqttClient.builder()
                .useMqttVersion5()
                .identifier("tahelaev-backend-" + UUID.randomUUID().toString().substring(0, 8))
                .serverHost(brokerHost)
                .serverPort(brokerPort)
                .automaticReconnectWithDefaultConfig()
                .addConnectedListener(ctx -> subscribeTopics())
                .buildAsync();

        client.connect()
                .whenComplete((ack, throwable) -> {
                    if (throwable != null) {
                        log.error("Initial MQTT connect to {}:{} failed (automatic reconnect active)", brokerHost, brokerPort, throwable);
                        return;
                    }
                    log.info("Connected to MQTT broker {}:{}", brokerHost, brokerPort);
                });
    }

    private void subscribeTopics() {
        log.info("Subscribing MQTT topics on {}:{}", brokerHost, brokerPort);
        client.subscribeWith()
                .topicFilter("fleet/+/vehicles/+/telemetry")
                .qos(MqttQos.AT_LEAST_ONCE)
                .callback(publish -> handleTelemetryMessage(new String(publish.getPayloadAsBytes(), StandardCharsets.UTF_8)))
                .send();

        client.subscribeWith()
                .topicFilter("fleet/+/vehicles/+/events")
                .qos(MqttQos.AT_LEAST_ONCE)
                .callback(publish -> handleEventMessage(new String(publish.getPayloadAsBytes(), StandardCharsets.UTF_8)))
                .send();

        client.subscribeWith()
                .topicFilter("fleet/+/vehicles/+/responses")
                .qos(MqttQos.AT_LEAST_ONCE)
                .callback(publish -> handleResponseMessage(new String(publish.getPayloadAsBytes(), StandardCharsets.UTF_8)))
                .send();
    }

    void handleTelemetryMessage(String jsonPayload) {
        try {
            JsonNode root = objectMapper.readTree(jsonPayload);
            UUID fleetId = UUID.fromString(root.path("fleetId").asString());
            UUID vehicleId = UUID.fromString(root.path("vehicleId").asString());
            Instant timestamp = Instant.parse(root.path("timestamp").asString());

            JsonNode data = root.path("data");
            JsonNode batteryNode = data.path("batteryPercent");
            float battery = batteryNode.isNumber() ? (float) batteryNode.asDouble() : 0.0f;
            boolean locked = "locked".equalsIgnoreCase(data.path("lockState").asString());

            JsonNode pos = data.path("position");
            Double lat = pos.isObject() && pos.hasNonNull("lat") ? pos.get("lat").asDouble() : null;
            Double lon = pos.isObject() && pos.hasNonNull("lon") ? pos.get("lon").asDouble() : null;

            String hubId = data.path("hubId").isNull() ? null : data.path("hubId").asString(null);
            String faultCode = data.path("faultCode").isNull() ? null : data.path("faultCode").asString(null);
            float speedKmh = data.path("speedKmh").isNumber() ? (float) data.path("speedKmh").asDouble() : 0.0f;

            telemetryIngestionService.onTelemetryReceived(new VehicleTelemetry(
                    fleetId, vehicleId, timestamp, battery, locked, lat, lon, hubId, faultCode, speedKmh
            ));
        } catch (Exception ex) {
            log.warn("Discarding invalid MQTT telemetry payload: {}", ex.getMessage());
        }
    }

    void handleEventMessage(String jsonPayload) {
        try {
            JsonNode root = objectMapper.readTree(jsonPayload);
            UUID fleetId = UUID.fromString(root.path("fleetId").asString());
            UUID vehicleId = UUID.fromString(root.path("vehicleId").asString());
            Instant timestamp = Instant.parse(root.path("timestamp").asString());

            JsonNode data = root.path("data");
            String eventType = data.path("eventType").asString();
            String severity = data.path("severity").asString("INFO");
            String faultCode = data.path("faultCode").isNull() ? null : data.path("faultCode").asString(null);

            telemetryIngestionService.onFaultEventReceived(new VehicleFaultEvent(
                    fleetId, vehicleId, timestamp, eventType, severity, faultCode
            ));
        } catch (Exception ex) {
            log.warn("Discarding invalid MQTT event payload: {}", ex.getMessage());
        }
    }

    void handleResponseMessage(String jsonPayload) {
        try {
            JsonNode root = objectMapper.readTree(jsonPayload);
            String vehicleId = root.path("vehicleId").asString("");
            JsonNode data = root.path("data");
            String commandId = data.path("commandId").asString("");
            String command = data.path("command").asString("");
            String status = data.path("status").asString("");
            String reason = data.path("reason").isNull() ? null : data.path("reason").asString(null);

            if ("COMPLETED".equalsIgnoreCase(status)) {
                log.debug("Command {} ({}) completed for vehicle {}", command, commandId, vehicleId);
            } else {
                log.warn("Command {} ({}) for vehicle {} returned status={} reason={}",
                        command, commandId, vehicleId, status, reason);
            }
        } catch (Exception ex) {
            log.warn("Discarding invalid MQTT response payload: {}", ex.getMessage());
        }
    }

    @Override
    public void sendUnlockCommand(UUID fleetId, UUID vehicleId) {
        sendUnlockCommand(fleetId, vehicleId, null, null);
    }

    @Override
    public void sendUnlockCommand(UUID fleetId, UUID vehicleId, Double destLat, Double destLon) {
        Map<String, Object> extraData = new LinkedHashMap<>();
        if (destLat != null && destLon != null) {
            extraData.put("destLat", destLat);
            extraData.put("destLon", destLon);
        }
        publishCommand(fleetId, vehicleId, "unlock", extraData);
    }

    @Override
    public void sendLockCommand(UUID fleetId, UUID vehicleId) {
        publishCommand(fleetId, vehicleId, "lock", Map.of());
    }

    @Override
    public void sendPauseCommand(UUID fleetId, UUID vehicleId) {
        publishCommand(fleetId, vehicleId, "pause", Map.of());
    }

    @Override
    public void sendResumeCommand(UUID fleetId, UUID vehicleId) {
        publishCommand(fleetId, vehicleId, "resume", Map.of());
    }

    @Override
    public void sendRepairCommand(UUID fleetId, UUID vehicleId) {
        publishCommand(fleetId, vehicleId, "repair", Map.of());
    }

    @Override
    public void sendPingCommand(UUID fleetId, UUID vehicleId) {
        publishCommand(fleetId, vehicleId, "ping", Map.of());
    }

    @Override
    public void sendReturnToBaseCommand(UUID fleetId, UUID vehicleId) {
        publishCommand(fleetId, vehicleId, "return", Map.of());
    }

    String buildCommandPayload(UUID fleetId, UUID vehicleId) {
        return buildCommandPayload(fleetId, vehicleId, Map.of());
    }

    String buildCommandPayload(UUID fleetId, UUID vehicleId, Map<String, Object> extraData) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("commandId", UUID.randomUUID().toString());
        Instant now = Instant.now(clock);
        data.put("expiresAt", now.plus(2, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS).toString());
        if (extraData != null && !extraData.isEmpty()) {
            data.putAll(extraData);
        }

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("schemaVersion", SCHEMA_VERSION);
        envelope.put("messageId", UUID.randomUUID().toString());
        envelope.put("type", "command");
        envelope.put("timestamp", now.truncatedTo(ChronoUnit.SECONDS).toString());
        envelope.put("fleetId", fleetId.toString());
        envelope.put("vehicleId", vehicleId.toString());
        envelope.put("data", data);

        return objectMapper.writeValueAsString(envelope);
    }

    private void publishCommand(UUID fleetId, UUID vehicleId, String action, Map<String, Object> extraData) {
        if (client == null || fleetId == null || vehicleId == null) {
            log.warn("Cannot publish {} command: MQTT client or IDs are null", action);
            return;
        }
        try {
            String topic = String.format("fleet/%s/vehicles/%s/commands/%s", fleetId, vehicleId, action);
            String payload = buildCommandPayload(fleetId, vehicleId, extraData);
            log.info("Publishing MQTT command {} to topic {}", action, topic);
            client.publishWith()
                    .topic(topic)
                    .qos(MqttQos.AT_LEAST_ONCE)
                    .payload(payload.getBytes(StandardCharsets.UTF_8))
                    .send();
        } catch (Exception ex) {
            log.error("Failed to publish {} command for vehicle {}", action, vehicleId, ex);
        }
    }

    @PreDestroy
    public void disconnect() {
        if (client != null) {
            client.disconnect();
        }
    }
}