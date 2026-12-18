package com.tahelaev.tahelaev.infrastructure.mqtt;

import com.hivemq.client.mqtt.mqtt5.Mqtt5AsyncClient;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.service.TelemetryIngestionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@Transactional
class MqttFleetSimulatorContractTest {

    @Autowired
    private TelemetryIngestionService telemetryIngestionService;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private RobotRepository robotRepository;
    @Autowired
    private ParcelRepository parcelRepository;
    @Autowired
    private AlertRepository alertRepository;

    private MqttFleetAdapter adapter;
    private Fleet fleet;
    private Standard robot;
    private Parcel parcel;

    @BeforeEach
    void setUp() {
        adapter = new MqttFleetAdapter(telemetryIngestionService, objectMapper, Clock.systemUTC());

        fleet = fleetRepository.save(Fleet.builder()
                .fleetName("Simulator Contract Fleet " + UUID.randomUUID())
                .build());

        robot = robotRepository.save(Standard.builder()
                .name("SIM-R01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.EN_ROUTE)
                .battery(90.0f)
                .mileageKm(0.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .curWeight(2.0f)
                .cargoSpaceLiters(25.0)
                .location(new Location(40.6405, -8.6538))
                .fleet(fleet)
                .build());

        parcel = parcelRepository.save(Parcel.builder()
                .trackingCode("TL-SIM-" + UUID.randomUUID().toString().substring(0, 6))
                .pickupCode("123456")
                .size(Size.M)
                .weight(2.0f)
                .pickupAddress("Hub A")
                .deliveryAddress("Hub B")
                .status(ParcelStatus.ASSIGNED)
                .fleet(fleet)
                .robot(robot)
                .build());

        robot.setCurrentParcel(parcel);
        robotRepository.save(robot);
    }

    @Test
    void buildCommandPayload_matchesSimulatorIso8601UtcContractAndIncludesExtraData() {
        String json = adapter.buildCommandPayload(fleet.getId(), robot.getId());
        JsonNode root = objectMapper.readTree(json);

        assertThat(root.path("schemaVersion").asString()).isEqualTo("1.0.0");
        assertThat(root.path("type").asString()).isEqualTo("command");
        assertThat(root.path("fleetId").asString()).isEqualTo(fleet.getId().toString());
        assertThat(root.path("vehicleId").asString()).isEqualTo(robot.getId().toString());
        assertThat(root.path("data").path("commandId").asString()).isNotBlank();

        String expiresAt = root.path("data").path("expiresAt").asString();
        assertThat(expiresAt).endsWith("Z");
        assertThat(Instant.parse(expiresAt)).isAfter(Instant.now());

        String withExtra = adapter.buildCommandPayload(
                fleet.getId(), robot.getId(), Map.of("destLat", 40.6304, "destLon", -8.6577));
        JsonNode extraRoot = objectMapper.readTree(withExtra);
        assertThat(extraRoot.path("data").path("destLat").asDouble()).isEqualTo(40.6304);
        assertThat(extraRoot.path("data").path("destLon").asDouble()).isEqualTo(-8.6577);
    }

    @Test
    void telemetryEnvelopeFromSimulator_drivesParcelToDeliveredAndIncrementsMileage() {
        adapter.handleTelemetryMessage(telemetryJson(88.5, "unlocked", 40.6495, -8.6538, null, null, 20.0));

        Parcel inTransit = parcelRepository.findById(parcel.getId()).orElseThrow();
        Standard movingRobot = (Standard) robotRepository.findById(robot.getId()).orElseThrow();
        assertThat(inTransit.getStatus()).isEqualTo(ParcelStatus.IN_TRANSIT);
        assertThat(movingRobot.getMileageKm()).isGreaterThan(0.9f);
        assertThat(movingRobot.getStatus()).isEqualTo(RobotStatus.EN_ROUTE);

        adapter.handleTelemetryMessage(telemetryJson(86.0, "locked", 40.6585, -8.6538, "hub-b", null, 0.0));

        Parcel delivered = parcelRepository.findById(parcel.getId()).orElseThrow();
        Standard arrivedRobot = (Standard) robotRepository.findById(robot.getId()).orElseThrow();
        assertThat(delivered.getStatus()).isEqualTo(ParcelStatus.DELIVERED);
        assertThat(arrivedRobot.getCurrentParcel()).isNull();
        assertThat(arrivedRobot.getStatus()).isEqualTo(RobotStatus.CHARGING);
        assertThat(arrivedRobot.getMileageKm()).isGreaterThan(1.8f);
    }

    @Test
    void telemetryMessage_handlesMissingPositionZeroBatteryNonNumericFieldsAndDiscardsInvalidPayload() {
        String withoutPosition = String.format(
                "{\"schemaVersion\":\"1.0.0\",\"messageId\":\"%s\",\"type\":\"telemetry\"," +
                "\"timestamp\":\"%s\",\"fleetId\":\"%s\",\"vehicleId\":\"%s\"," +
                "\"data\":{\"batteryPercent\":0.0,\"lockState\":\"LOCKED\",\"hubId\":\"hub-1\",\"faultCode\":null}}",
                UUID.randomUUID(), Instant.now().toString(), fleet.getId(), robot.getId());

        String nonNumericFieldsAndPartialPos = String.format(
                "{\"schemaVersion\":\"1.0.0\",\"messageId\":\"%s\",\"type\":\"telemetry\"," +
                "\"timestamp\":\"%s\",\"fleetId\":\"%s\",\"vehicleId\":\"%s\"," +
                "\"data\":{\"batteryPercent\":\"invalid\",\"lockState\":\"unlocked\"," +
                "\"position\":{\"lat\":40.6405,\"lon\":null},\"hubId\":null,\"faultCode\":null,\"speedKmh\":\"fast\"}}",
                UUID.randomUUID(), Instant.now().toString(), fleet.getId(), robot.getId());

        String onlyLonPos = String.format(
                "{\"schemaVersion\":\"1.0.0\",\"messageId\":\"%s\",\"type\":\"telemetry\"," +
                "\"timestamp\":\"%s\",\"fleetId\":\"%s\",\"vehicleId\":\"%s\"," +
                "\"data\":{\"batteryPercent\":55.0,\"lockState\":\"unlocked\"," +
                "\"position\":{\"lat\":null,\"lon\":-8.6538},\"hubId\":null,\"faultCode\":null,\"speedKmh\":10.0}}",
                UUID.randomUUID(), Instant.now().toString(), fleet.getId(), robot.getId());

        assertThatCode(() -> {
            adapter.handleTelemetryMessage(withoutPosition);
            adapter.handleTelemetryMessage(nonNumericFieldsAndPartialPos);
            adapter.handleTelemetryMessage(onlyLonPos);
            adapter.handleTelemetryMessage("{invalid-json");
        }).doesNotThrowAnyException();

        Standard updatedRobot = (Standard) robotRepository.findById(robot.getId()).orElseThrow();
        assertThat(updatedRobot.getBattery()).isEqualTo(55.0f);
    }

    @Test
    void faultEventEnvelopesFromSimulator_raiseAlertRecoverAndHandleNullOrInvalidPayloads() {
        adapter.handleEventMessage(eventJson("FAULT_RAISED", "WARNING", "BRAKE_WEAR"));

        Standard faultedRobot = (Standard) robotRepository.findById(robot.getId()).orElseThrow();
        assertThat(faultedRobot.getStatus()).isEqualTo(RobotStatus.OFFLINE);
        assertThat(alertRepository.findByFleetId(fleet.getId()))
                .anyMatch(a -> a.getType() == AlertType.ROBOT_FAILURE);

        adapter.handleEventMessage(eventJson("FAULT_CLEARED", "INFO", null));

        Standard recoveredRobot = (Standard) robotRepository.findById(robot.getId()).orElseThrow();
        assertThat(recoveredRobot.getStatus()).isEqualTo(RobotStatus.IDLE);

        String nullFaultTypeEvent = String.format(
                "{\"schemaVersion\":\"1.0.0\",\"messageId\":\"%s\",\"type\":\"event\"," +
                "\"timestamp\":\"%s\",\"fleetId\":\"%s\",\"vehicleId\":\"%s\"," +
                "\"data\":{\"eventType\":null,\"severity\":null,\"faultCode\":null}}",
                UUID.randomUUID(), Instant.now().toString(), fleet.getId(), robot.getId());

        assertThatCode(() -> {
            adapter.handleEventMessage(nullFaultTypeEvent);
            adapter.handleEventMessage("{invalid-json");
        }).doesNotThrowAnyException();
    }

    @Test
    void responseMessage_handlesCompletedCaseInsensitiveRejectedAndInvalidPayloads() {
        String completedLower = String.format(
                "{\"schemaVersion\":\"1.0.0\",\"messageId\":\"%s\",\"type\":\"response\"," +
                "\"timestamp\":\"%s\",\"fleetId\":\"%s\",\"vehicleId\":\"%s\"," +
                "\"data\":{\"commandId\":\"cmd-1\",\"command\":\"unlock\",\"status\":\"completed\",\"reason\":null}}",
                UUID.randomUUID(), Instant.now().toString(), fleet.getId(), robot.getId());

        String rejected = String.format(
                "{\"schemaVersion\":\"1.0.0\",\"messageId\":\"%s\",\"type\":\"response\"," +
                "\"timestamp\":\"%s\",\"fleetId\":\"%s\",\"vehicleId\":\"%s\"," +
                "\"data\":{\"commandId\":\"cmd-2\",\"command\":\"resume\",\"status\":\"REJECTED\",\"reason\":\"VEHICLE_FAULT\"}}",
                UUID.randomUUID(), Instant.now().toString(), fleet.getId(), robot.getId());

        assertThatCode(() -> {
            adapter.handleResponseMessage(completedLower);
            adapter.handleResponseMessage(rejected);
            adapter.handleResponseMessage("{invalid-json");
        }).doesNotThrowAnyException();
    }

    @Test
    void commandMethods_handleNullClientPartialCoordsNullIdsAndInvokePublishWhenClientPresent() {
        assertThatCode(() -> {
            adapter.sendUnlockCommand(fleet.getId(), robot.getId());
            adapter.sendUnlockCommand(fleet.getId(), robot.getId(), 40.6304, null);
            adapter.sendUnlockCommand(fleet.getId(), robot.getId(), null, -8.6577);
            adapter.sendUnlockCommand(null, robot.getId(), 40.6304, -8.6577);
            adapter.sendUnlockCommand(fleet.getId(), null, 40.6304, -8.6577);
            adapter.sendLockCommand(fleet.getId(), robot.getId());
            adapter.sendPauseCommand(fleet.getId(), robot.getId());
            adapter.sendResumeCommand(fleet.getId(), robot.getId());
            adapter.sendRepairCommand(fleet.getId(), robot.getId());
            adapter.sendPingCommand(fleet.getId(), robot.getId());
            adapter.disconnect();
        }).doesNotThrowAnyException();

        Mqtt5AsyncClient mockClient = mock(Mqtt5AsyncClient.class);
        ReflectionTestUtils.setField(adapter, "client", mockClient);

        assertThatCode(() -> {
            adapter.sendUnlockCommand(fleet.getId(), robot.getId(), 40.6304, -8.6577);
            adapter.sendLockCommand(fleet.getId(), robot.getId());
            adapter.sendPauseCommand(fleet.getId(), robot.getId());
            adapter.sendResumeCommand(fleet.getId(), robot.getId());
            adapter.sendRepairCommand(fleet.getId(), robot.getId());
            adapter.sendPingCommand(fleet.getId(), robot.getId());
            adapter.sendReturnToBaseCommand(fleet.getId(), robot.getId());
            adapter.disconnect();
        }).doesNotThrowAnyException();

        verify(mockClient, times(7)).publishWith();
        verify(mockClient).disconnect();

        Mqtt5AsyncClient failingClient = mock(Mqtt5AsyncClient.class);
        when(failingClient.publishWith()).thenThrow(new IllegalStateException("broker unavailable"));
        ReflectionTestUtils.setField(adapter, "client", failingClient);

        assertThatCode(() -> adapter.sendPingCommand(fleet.getId(), robot.getId()))
                .doesNotThrowAnyException();
    }

    private String telemetryJson(
            double battery, String lockState, double lat, double lon,
            String hubId, String faultCode, double speedKmh) {
        String hubJson = hubId == null ? "null" : "\"" + hubId + "\"";
        String faultJson = faultCode == null ? "null" : "\"" + faultCode + "\"";
        // Locale.ROOT keeps "." as the decimal separator, so the JSON is valid on any machine locale.
        return String.format(Locale.ROOT,
                "{\"schemaVersion\":\"1.0.0\",\"messageId\":\"%s\",\"type\":\"telemetry\"," +
                "\"timestamp\":\"%s\",\"fleetId\":\"%s\",\"vehicleId\":\"%s\"," +
                "\"data\":{\"batteryPercent\":%.2f,\"lockState\":\"%s\"," +
                "\"position\":{\"lat\":%.6f,\"lon\":%.6f},\"hubId\":%s,\"faultCode\":%s,\"speedKmh\":%.2f}}",
                UUID.randomUUID(), Instant.now().toString(), fleet.getId(), robot.getId(),
                battery, lockState, lat, lon, hubJson, faultJson, speedKmh);
    }

    private String eventJson(String eventType, String severity, String faultCode) {
        String faultJson = faultCode == null ? "null" : "\"" + faultCode + "\"";
        return String.format(
                "{\"schemaVersion\":\"1.0.0\",\"messageId\":\"%s\",\"type\":\"event\"," +
                "\"timestamp\":\"%s\",\"fleetId\":\"%s\",\"vehicleId\":\"%s\"," +
                "\"data\":{\"eventType\":\"%s\",\"severity\":\"%s\",\"faultCode\":%s,\"lockState\":null}}",
                UUID.randomUUID(), Instant.now().toString(), fleet.getId(), robot.getId(),
                eventType, severity, faultJson);
    }
}