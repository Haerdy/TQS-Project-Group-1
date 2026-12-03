package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.dto.AlertDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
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
    private SystemAdminRepository systemAdminRepository;

    @InjectMocks
    private AlertService alertService;

    @Test
    void createAlert_persistsAlertWithTimestamp() {
        UUID fleetId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();
        Fleet fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();
        Robot robot = Standard.builder().id(robotId).name("R-01").fleet(fleet).build();

        when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> {
            Alert saved = inv.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });

        Alert created = alertService.createAlert(fleetId, robotId, AlertType.ROBOT_FAILURE, "Robot failure: R-01", 0.0f);

        assertNotNull(created.getId());
        assertNotNull(created.getTime());
        assertEquals(AlertType.ROBOT_FAILURE, created.getType());
        assertFalse(created.isAcknowledged());
    }

    @Test
    void acknowledgeAlert_setsAdminAndAckTime() {
        UUID alertId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        Fleet fleet = Fleet.builder().id(UUID.randomUUID()).fleetName("Hospital Alfa").build();
        Alert alert = Alert.builder()
                .id(alertId).fleet(fleet).type(AlertType.LOW_BATTERY)
                .message("Low battery: R-01 (19 %)").value(19.0f)
                .time(LocalDateTime.now()).acknowledged(false).build();
        SystemAdmin admin = new SystemAdmin();
        admin.setId(adminId);

        when(alertRepository.findById(alertId)).thenReturn(Optional.of(alert));
        when(systemAdminRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> inv.getArgument(0));

        AlertDto acked = alertService.acknowledgeAlert(alertId, adminId);

        assertTrue(acked.isAcknowledged());
        assertNotNull(acked.getAckTime());
        assertEquals(adminId, acked.getAcknowledgedById());
    }

    @Test
    void getAlertsByFleet_filtersUnacknowledgedWhenRequested() {
        UUID fleetId = UUID.randomUUID();
        Fleet fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();
        Alert a1 = Alert.builder().id(UUID.randomUUID()).fleet(fleet).type(AlertType.LOW_BATTERY)
                .message("Low battery").value(15.0f).time(LocalDateTime.now()).acknowledged(false).build();

        when(alertRepository.findByFleetIdAndAcknowledged(fleetId, false)).thenReturn(List.of(a1));

        List<AlertDto> result = alertService.getAlertsByFleet(fleetId, true);
        assertEquals(1, result.size());
        assertEquals(AlertType.LOW_BATTERY, result.get(0).getType());
    }
}
