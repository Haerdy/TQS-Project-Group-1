package com.tahelaev.tahelaev.infrastructure.mqtt;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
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

import java.nio.charset.StandardCharsets;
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
                .buildAsync();

        client.connect()
                .whenComplete((ack, throwable) -> {
                    if (throwable != null) {
                        log.error("Failed to connect to MQTT broker {}:{}", brokerHost, brokerPort, throwable);
                        return;
                    }
                    log.info("Connected to MQTT broker {}:{}", brokerHost, brokerPort);
                    subscribeTopics();
                });
    }

    private void subscribeTopics() {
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
    }

    void handleTelemetryMessage(String jsonPayload) {
        try {
            JsonNode root = objectMapper.readTree(jsonPayload);
            UUID fleetId = UUID.fromString(root.path("fleetId").asString());
            UUID vehicleId = UUID.fromString(root.path("vehicleId").asString());
            Instant timestamp = Instant.parse(root.path("timestamp").asString());

            JsonNode data = root.path("data");
            float battery = (float) data.path("batteryPercent").asDouble();
            boolean locked = "locked".equalsIgnoreCase(data.path("lockState").asString());

            JsonNode pos = data.path("position");
            Double lat = pos.isObject() && pos.has("lat") ? pos.get("lat").asDouble() : null;
            Double lon = pos.isObject() && pos.has("lon") ? pos.get("lon").asDouble() : null;

            String hubId = data.path("hubId").isNull() ? null : data.path("hubId").asString(null);
            String faultCode = data.path("faultCode").isNull() ? null : data.path("faultCode").asString(null);
            float speedKmh = (float) data.path("speedKmh").asDouble(0.0);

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

    String buildCommandPayload(UUID fleetId, UUID vehicleId) {
        return buildCommandPayload(fleetId, vehicleId, Map.of());
    }

    String buildCommandPayload(UUID fleetId, UUID vehicleId, Map<String, Object> extraData) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("commandId", UUID.randomUUID().toString());
        data.put("expiresAt", Instant.now().plus(2, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS).toString());
        if (extraData != null && !extraData.isEmpty()) {
            data.putAll(extraData);
        }

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("schemaVersion", SCHEMA_VERSION);
        envelope.put("messageId", UUID.randomUUID().toString());
        envelope.put("type", "command");
        envelope.put("timestamp", Instant.now().truncatedTo(ChronoUnit.SECONDS).toString());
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