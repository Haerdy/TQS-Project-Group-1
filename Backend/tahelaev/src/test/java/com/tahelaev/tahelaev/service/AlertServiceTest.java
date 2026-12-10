package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.dto.AlertDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.ConflictException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AlertServiceTest {

    @Mock
    private AlertRepository alertRepository;
    @Mock
    private FleetRepository fleetRepository;
    @Mock
    private RobotRepository robotRepository;
    @Mock
    private ParcelRepository parcelRepository;
    @Mock
    private SystemAdminRepository systemAdminRepository;
    @Mock
    private FleetLiveUpdatePublisher liveUpdatePublisher;

    private Clock fixedClock;
    private AlertService alertService;

    private UUID fleetId;
    private Fleet fleet;

    @BeforeEach
    void setUp() {
        ZoneId zone = ZoneId.of("UTC");
        fixedClock = Clock.fixed(Instant.parse("2026-11-15T10:41:00Z"), zone);
        alertService = new AlertService(
                alertRepository,
                fleetRepository,
                robotRepository,
                parcelRepository,
                systemAdminRepository,
                liveUpdatePublisher,
                fixedClock
        );

        fleetId = UUID.randomUUID();
        fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();
    }

    @Test
    @DisplayName("BR8: Battery at 20% raises no low-battery alert")
    void evaluateLowBatteryAtThresholdRaisesNoAlert() {
        Robot robot = Standard.builder()
                .id(UUID.randomUUID())
                .name("R-01")
                .battery(20.0f)
                .fleet(fleet)
                .build();

        Optional<Alert> result = alertService.evaluateLowBattery(robot);

        assertTrue(result.isEmpty());
        verify(alertRepository, never()).save(any());
    }

    @Test
    @DisplayName("BR8: Battery at 19% raises low-battery alert with exact message")
    void evaluateLowBatteryBelowThresholdRaisesAlert() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .battery(19.0f)
                .fleet(fleet)
                .build();

        when(alertRepository.findFirstByRobotIdAndTypeAndAcknowledgedFalse(robotId, AlertType.LOW_BATTERY))
                .thenReturn(Optional.empty());
        when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> {
            Alert a = inv.getArgument(0);
            a.setId(UUID.randomUUID());
            return a;
        });

        Optional<Alert> result = alertService.evaluateLowBattery(robot);

        assertTrue(result.isPresent());
        assertEquals(AlertType.LOW_BATTERY, result.get().getType());
        assertEquals("Low battery: R-01 (19 %)", result.get().getMessage());
        assertEquals(19.0f, result.get().getValue());
        verify(liveUpdatePublisher).publishEvent(eq(fleetId), eq("alert-raised"), any(AlertDto.class));
    }

    @Test
    @DisplayName("BR8: Existing unacknowledged low-battery alert is updated instead of duplicated")
    void evaluateLowBatteryUpdatesExistingUnacknowledgedAlert() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-01")
                .battery(15.5f)
                .fleet(fleet)
                .build();

        Alert existing = Alert.builder()
                .id(UUID.randomUUID())
                .fleet(fleet)
                .robot(robot)
                .type(AlertType.LOW_BATTERY)
                .message("Low battery: R-01 (19 %)")
                .value(19.0f)
                .acknowledged(false)
                .build();

        when(alertRepository.findFirstByRobotIdAndTypeAndAcknowledgedFalse(robotId, AlertType.LOW_BATTERY))
                .thenReturn(Optional.of(existing));
        when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> inv.getArgument(0));

        Optional<Alert> result = alertService.evaluateLowBattery(robot);

        assertTrue(result.isPresent());
        assertEquals("Low battery: R-01 (15.5 %)", result.get().getMessage());
        assertEquals(15.5f, result.get().getValue());
        verify(liveUpdatePublisher).publishEvent(eq(fleetId), eq("alert-updated"), any(AlertDto.class));
    }

    @ParameterizedTest(name = "BR9: temp={0} °C -> alertExpected={1}")
    @CsvSource({
            "1.9, true",
            "2.0, false",
            "8.0, false",
            "8.1, true"
    })
    @DisplayName("BR9: Refrigerated temperature boundary checks (2.0-8.0 °C inclusive)")
    void evaluateTemperatureBoundaries(float temp, boolean alertExpected) {
        UUID robotId = UUID.randomUUID();
        Parcel parcel = Parcel.builder().id(102L).trackingCode("O-102").status(ParcelStatus.IN_TRANSIT).build();
        Refrigerated robot = Refrigerated.builder()
                .id(robotId)
                .name("R-03")
                .minTempC(2.0f)
                .maxTempC(8.0f)
                .currentTempC(temp)
                .currentParcel(parcel)
                .fleet(fleet)
                .build();

        if (alertExpected) {
            when(alertRepository.findFirstByRobotIdAndTypeAndAcknowledgedFalse(robotId, AlertType.TEMP_OUT_OF_RANGE))
                    .thenReturn(Optional.empty());
            when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
            when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
            when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> {
                Alert a = inv.getArgument(0);
                a.setId(UUID.randomUUID());
                return a;
            });
        }

        Optional<Alert> result = alertService.evaluateTemperature(robot);

        assertEquals(alertExpected, result.isPresent());
        if (alertExpected) {
            assertEquals(AlertType.TEMP_OUT_OF_RANGE, result.get().getType());
            assertEquals(String.format(java.util.Locale.US, "Temperature out of range: R-03 (%.1f °C)", temp),
                    result.get().getMessage());
            assertEquals(parcel, result.get().getParcel());
        }
    }

    @Test
    @DisplayName("BR9: Standard robot never raises temperature alert")
    void evaluateTemperatureIgnoredForStandardRobot() {
        Robot standard = Standard.builder().id(UUID.randomUUID()).name("R-01").fleet(fleet).build();
        assertTrue(alertService.evaluateTemperature(standard).isEmpty());
    }

    @Test
    @DisplayName("BR13: Delivery at +10 min past ETA raises no delay alert")
    void checkDelayedDeliveriesWithinToleranceRaisesNoAlert() {
        Clock at1040 = Clock.fixed(Instant.parse("2026-11-15T10:40:00Z"), ZoneId.of("UTC"));
        AlertService serviceAt1040 = new AlertService(
                alertRepository,
                fleetRepository,
                robotRepository,
                parcelRepository,
                systemAdminRepository,
                liveUpdatePublisher,
                at1040
        );

        Parcel parcel = Parcel.builder()
                .id(100L)
                .trackingCode("O-100")
                .status(ParcelStatus.IN_TRANSIT)
                .eta(LocalDateTime.of(2026, 11, 15, 10, 30))
                .fleet(fleet)
                .build();

        when(fleetRepository.existsById(fleetId)).thenReturn(true);
        when(parcelRepository.findByFleetIdAndStatusInOrderByIsUrgentDescCreatedAtAsc(eq(fleetId), any()))
                .thenReturn(List.of(parcel));

        List<AlertDto> raised = serviceAt1040.checkDelayedDeliveries(fleetId);

        assertTrue(raised.isEmpty());
        assertFalse(serviceAt1040.isDelayed(parcel, LocalDateTime.of(2026, 11, 15, 10, 40)));
    }

    @Test
    @DisplayName("BR13: Delivery at +11 min past ETA raises delayed-delivery alert")
    void checkDelayedDeliveriesBeyondToleranceRaisesAlert() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder().id(robotId).name("R-01").fleet(fleet).build();
        Parcel parcel = Parcel.builder()
                .id(100L)
                .trackingCode("O-100")
                .status(ParcelStatus.IN_TRANSIT)
                .eta(LocalDateTime.of(2026, 11, 15, 10, 30))
                .robot(robot)
                .fleet(fleet)
                .build();

        when(fleetRepository.existsById(fleetId)).thenReturn(true);
        when(parcelRepository.findByFleetIdAndStatusInOrderByIsUrgentDescCreatedAtAsc(eq(fleetId), any()))
                .thenReturn(List.of(parcel));
        when(alertRepository.existsByParcelIdAndTypeAndAcknowledgedFalse(100L, AlertType.DELAYED_DELIVERY))
                .thenReturn(false);
        when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> {
            Alert a = inv.getArgument(0);
            a.setId(UUID.randomUUID());
            return a;
        });

        List<AlertDto> raised = alertService.checkDelayedDeliveries(fleetId);

        assertEquals(1, raised.size());
        assertEquals(AlertType.DELAYED_DELIVERY, raised.get(0).getType());
        assertEquals("Delivery O-100 delayed", raised.get(0).getMessage());
        assertEquals(11.0f, raised.get(0).getValue());
        assertEquals(100L, raised.get(0).getParcelId());
    }

    @Test
    @DisplayName("BR13: Delivered parcel past ETA is not considered delayed")
    void deliveredParcelIsNotDelayed() {
        Parcel delivered = Parcel.builder()
                .id(105L)
                .trackingCode("O-105")
                .status(ParcelStatus.DELIVERED)
                .eta(LocalDateTime.of(2026, 11, 15, 10, 0))
                .build();

        assertFalse(alertService.isDelayed(delivered, LocalDateTime.of(2026, 11, 15, 11, 0)));
    }

    @Test
    @DisplayName("US11: Acknowledging an alert records admin and timestamp and moves it to history")
    void acknowledgeAlertRecordsUserAndTime() {
        UUID alertId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        SystemAdmin admin = SystemAdmin.builder()
                .id(adminId)
                .name("System Admin Alfa")
                .email("admin@alfa.test")
                .fleet(fleet)
                .build();
        Alert alert = Alert.builder()
                .id(alertId)
                .fleet(fleet)
                .type(AlertType.LOW_BATTERY)
                .message("Low battery: R-01 (19 %)")
                .value(19.0f)
                .acknowledged(false)
                .time(LocalDateTime.of(2026, 11, 15, 10, 35))
                .build();

        when(alertRepository.findById(alertId)).thenReturn(Optional.of(alert));
        when(systemAdminRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> inv.getArgument(0));

        AlertDto dto = alertService.acknowledgeAlert(alertId, adminId);

        assertTrue(dto.isAcknowledged());
        assertEquals(adminId, dto.getAcknowledgedById());
        assertEquals("System Admin Alfa", dto.getAcknowledgedByName());
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 41), dto.getAckTime());
        verify(liveUpdatePublisher).publishEvent(eq(fleetId), eq("alert-acknowledged"), eq(dto));
    }

    @Test
    @DisplayName("US11: Acknowledging an already acknowledged alert throws ConflictException")
    void acknowledgeAlreadyAcknowledgedThrowsConflict() {
        UUID alertId = UUID.randomUUID();
        Alert alert = Alert.builder().id(alertId).fleet(fleet).acknowledged(true).build();
        when(alertRepository.findById(alertId)).thenReturn(Optional.of(alert));

        assertThrows(ConflictException.class, () -> alertService.acknowledgeAlert(alertId, UUID.randomUUID()));
    }

    @Test
    @DisplayName("BR10: System Admin from another hospital cannot acknowledge alert (404)")
    void acknowledgeAlertFromOtherHospitalThrowsNotFound() {
        UUID alertId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        Fleet otherFleet = Fleet.builder().id(UUID.randomUUID()).fleetName("Hospital Beta").build();
        SystemAdmin otherAdmin = SystemAdmin.builder().id(adminId).name("Admin Beta").fleet(otherFleet).build();
        Alert alert = Alert.builder().id(alertId).fleet(fleet).acknowledged(false).build();

        when(alertRepository.findById(alertId)).thenReturn(Optional.of(alert));
        when(systemAdminRepository.findById(adminId)).thenReturn(Optional.of(otherAdmin));

        assertThrows(ResourceNotFoundException.class, () -> alertService.acknowledgeAlert(alertId, adminId));
    }

    @Test
    @DisplayName("US11: Alert history returns acknowledged alerts for fleet")
    void getAlertHistoryReturnsAcknowledgedAlerts() {
        Alert acked = Alert.builder()
                .id(UUID.randomUUID())
                .fleet(fleet)
                .type(AlertType.LOW_BATTERY)
                .message("Low battery: R-01 (19 %)")
                .value(19.0f)
                .acknowledged(true)
                .ackTime(LocalDateTime.of(2026, 11, 15, 10, 40))
                .build();

        when(fleetRepository.existsById(fleetId)).thenReturn(true);
        when(alertRepository.findByFleetIdAndAcknowledgedOrderByAckTimeDesc(fleetId, true))
                .thenReturn(List.of(acked));

        List<AlertDto> history = alertService.getAlertHistoryByFleet(fleetId);

        assertEquals(1, history.size());
        assertTrue(history.get(0).isAcknowledged());
        assertNotNull(history.get(0).getAckTime());
    }

    @Test
    @DisplayName("Robot failure alert includes robot name and reason")
    void raiseRobotFailureAlertCreatesAlert() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder()
                .id(robotId)
                .name("R-02")
                .status(RobotStatus.OFFLINE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .fleet(fleet)
                .build();

        when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> {
            Alert a = inv.getArgument(0);
            a.setId(UUID.randomUUID());
            return a;
        });

        Optional<Alert> alert = alertService.raiseRobotFailureAlert(robot, "Motor stall");

        assertTrue(alert.isPresent());
        assertEquals(AlertType.ROBOT_FAILURE, alert.get().getType());
        assertEquals("Robot failure: R-02 (Motor stall)", alert.get().getMessage());
    }

    @Test
    @DisplayName("US5: Creating an alert persists it with the configured timestamp")
    void createAlertPersistsAlertWithTimestamp() {
        UUID robotId = UUID.randomUUID();
        Robot robot = Standard.builder().id(robotId).name("R-01").fleet(fleet).build();
        when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> {
            Alert alert = inv.getArgument(0);
            alert.setId(UUID.randomUUID());
            return alert;
        });

        Alert created = alertService.createAlert(
                fleetId, robotId, AlertType.ROBOT_FAILURE, "Robot failure: R-01", 0.0f);

        assertNotNull(created.getId());
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 41), created.getTime());
        assertEquals(AlertType.ROBOT_FAILURE, created.getType());
        assertFalse(created.isAcknowledged());
    }

    @Test
    @DisplayName("US5: Fleet alerts can be filtered to unacknowledged alerts")
    void getAlertsByFleetFiltersUnacknowledgedAlerts() {
        Alert alert = Alert.builder()
                .id(UUID.randomUUID())
                .fleet(fleet)
                .type(AlertType.LOW_BATTERY)
                .message("Low battery: R-01 (19 %)")
                .value(19.0f)
                .acknowledged(false)
                .build();
        when(fleetRepository.existsById(fleetId)).thenReturn(true);
        when(alertRepository.findByFleetIdAndAcknowledgedOrderByTimeDesc(fleetId, false))
                .thenReturn(List.of(alert));

        List<AlertDto> result = alertService.getAlertsByFleet(fleetId, true);

        assertEquals(1, result.size());
        assertEquals(AlertType.LOW_BATTERY, result.get(0).getType());
        assertFalse(result.get(0).isAcknowledged());
    }
}
