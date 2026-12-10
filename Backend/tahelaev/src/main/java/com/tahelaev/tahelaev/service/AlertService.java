package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.dto.AlertDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.exception.ConflictException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AlertService {

    public static final float LOW_BATTERY_THRESHOLD = 20.0f;
    public static final float DEFAULT_MIN_TEMP_C = 2.0f;
    public static final float DEFAULT_MAX_TEMP_C = 8.0f;
    public static final long DELAY_TOLERANCE_MINUTES = 10L;

    private static final List<ParcelStatus> ACTIVE_PARCEL_STATUSES =
            List.of(ParcelStatus.ASSIGNED, ParcelStatus.IN_TRANSIT);

    private final AlertRepository alertRepository;
    private final FleetRepository fleetRepository;
    private final RobotRepository robotRepository;

    @Autowired(required = false)
    private ParcelRepository parcelRepository;

    @Autowired(required = false)
    private SystemAdminRepository systemAdminRepository;

    @Autowired(required = false)
    private FleetLiveUpdatePublisher liveUpdatePublisher;

    @Autowired(required = false)
    private Clock clock;

    public void setParcelRepository(ParcelRepository parcelRepository) {
        this.parcelRepository = parcelRepository;
    }

    public void setSystemAdminRepository(SystemAdminRepository systemAdminRepository) {
        this.systemAdminRepository = systemAdminRepository;
    }

    public void setLiveUpdatePublisher(FleetLiveUpdatePublisher liveUpdatePublisher) {
        this.liveUpdatePublisher = liveUpdatePublisher;
    }

    public void setClock(Clock clock) {
        this.clock = clock;
    }

    @Transactional
    public Alert createAlert(UUID fleetId, UUID robotId, AlertType type, String message, float value) {
        Fleet fleet = fleetRepository.findById(fleetId)
                .orElseThrow(() -> new ResourceNotFoundException("Fleet not found: " + fleetId));

        Robot robot = null;
        if (robotId != null) {
            robot = robotRepository.findById(robotId)
                    .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + robotId));
        }

        Alert alert = Alert.builder()
                .fleet(fleet)
                .robot(robot)
                .type(type)
                .message(message)
                .value(value)
                .time(LocalDateTime.now(resolvedClock()))
                .acknowledged(false)
                .build();

        Alert saved = alertRepository.save(alert);
        publishLiveEvent(fleetId, "alert-raised", toDto(saved));
        return saved;
    }

    @Transactional
    public Alert createParcelAlert(UUID fleetId, UUID robotId, Parcel parcel, AlertType type, String message, float value) {
        Fleet fleet = fleetRepository.findById(fleetId)
                .orElseThrow(() -> new ResourceNotFoundException("Fleet not found: " + fleetId));

        Robot robot = null;
        if (robotId != null) {
            robot = robotRepository.findById(robotId)
                    .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + robotId));
        }

        Alert alert = Alert.builder()
                .fleet(fleet)
                .robot(robot)
                .parcel(parcel)
                .type(type)
                .message(message)
                .value(value)
                .time(LocalDateTime.now(resolvedClock()))
                .acknowledged(false)
                .build();

        Alert saved = alertRepository.save(alert);
        publishLiveEvent(fleetId, "alert-raised", toDto(saved));
        return saved;
    }

    @Transactional
    public List<AlertDto> getAlertsByFleet(UUID fleetId, Boolean unacknowledgedOnly) {
        if (!fleetRepository.existsById(fleetId)) {
            throw new ResourceNotFoundException("Fleet not found: " + fleetId);
        }

        if (parcelRepository != null) {
            checkDelayedDeliveries(fleetId);
        }

        List<Alert> alerts = Boolean.TRUE.equals(unacknowledgedOnly)
                ? alertRepository.findByFleetIdAndAcknowledgedOrderByTimeDesc(fleetId, false)
                : alertRepository.findByFleetIdOrderByTimeDesc(fleetId);

        return alerts.stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<AlertDto> getAlertHistoryByFleet(UUID fleetId) {
        if (!fleetRepository.existsById(fleetId)) {
            throw new ResourceNotFoundException("Fleet not found: " + fleetId);
        }
        return alertRepository.findByFleetIdAndAcknowledgedOrderByAckTimeDesc(fleetId, true)
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public AlertDto getAlertById(UUID alertId) {
        Alert alert = alertRepository.findById(alertId)
                .orElseThrow(() -> new ResourceNotFoundException("Alert not found: " + alertId));
        return toDto(alert);
    }

    @Transactional
    public AlertDto acknowledgeAlert(UUID alertId, UUID systemAdminId) {
        Alert alert = alertRepository.findById(alertId)
                .orElseThrow(() -> new ResourceNotFoundException("Alert not found: " + alertId));

        if (alert.isAcknowledged()) {
            throw new ConflictException("Alert is already acknowledged");
        }

        SystemAdmin admin = systemAdminRepository.findById(systemAdminId)
                .orElseThrow(() -> new ResourceNotFoundException("System Admin not found: " + systemAdminId));

        if (admin.getFleet() != null && alert.getFleet() != null
                && !admin.getFleet().getId().equals(alert.getFleet().getId())) {
            throw new ResourceNotFoundException("Alert not found: " + alertId);
        }

        alert.setAcknowledged(true);
        alert.setAcknowledgedBy(admin);
        alert.setAckTime(LocalDateTime.now(resolvedClock()));

        Alert saved = alertRepository.save(alert);
        AlertDto dto = toDto(saved);
        if (saved.getFleet() != null) {
            publishLiveEvent(saved.getFleet().getId(), "alert-acknowledged", dto);
        }
        return dto;
    }

    @Transactional
    public Optional<Alert> evaluateLowBattery(Robot robot) {
        if (robot == null || robot.getFleet() == null || robot.getBattery() == null) {
            return Optional.empty();
        }
        float battery = robot.getBattery();
        if (battery >= LOW_BATTERY_THRESHOLD) {
            return Optional.empty();
        }

        String formattedBattery = formatNumber(battery);
        String message = String.format("Low battery: %s (%s %%)", robot.getName(), formattedBattery);

        Optional<Alert> existing = alertRepository
                .findFirstByRobotIdAndTypeAndAcknowledgedFalse(robot.getId(), AlertType.LOW_BATTERY);
        if (existing.isPresent()) {
            Alert alert = existing.get();
            alert.setValue(battery);
            alert.setMessage(message);
            alert.setTime(LocalDateTime.now(resolvedClock()));
            Alert updated = alertRepository.save(alert);
            publishLiveEvent(robot.getFleet().getId(), "alert-updated", toDto(updated));
            return Optional.of(updated);
        }

        Alert created = createParcelAlert(
                robot.getFleet().getId(),
                robot.getId(),
                robot.getCurrentParcel(),
                AlertType.LOW_BATTERY,
                message,
                battery
        );
        return Optional.of(created);
    }

    @Transactional
    public Optional<Alert> evaluateTemperature(Robot robot) {
        if (!(robot instanceof Refrigerated refrig) || robot.getFleet() == null || refrig.getCurrentTempC() == null) {
            return Optional.empty();
        }

        float temp = refrig.getCurrentTempC();
        float minTemp = refrig.getMinTempC() != null ? refrig.getMinTempC() : DEFAULT_MIN_TEMP_C;
        float maxTemp = refrig.getMaxTempC() != null ? refrig.getMaxTempC() : DEFAULT_MAX_TEMP_C;

        if (temp >= minTemp && temp <= maxTemp) {
            return Optional.empty();
        }

        String message = String.format(Locale.US, "Temperature out of range: %s (%.1f °C)", robot.getName(), temp);

        Optional<Alert> existing = alertRepository
                .findFirstByRobotIdAndTypeAndAcknowledgedFalse(robot.getId(), AlertType.TEMP_OUT_OF_RANGE);
        if (existing.isPresent()) {
            Alert alert = existing.get();
            alert.setValue(temp);
            alert.setMessage(message);
            alert.setParcel(robot.getCurrentParcel());
            alert.setTime(LocalDateTime.now(resolvedClock()));
            Alert updated = alertRepository.save(alert);
            publishLiveEvent(robot.getFleet().getId(), "alert-updated", toDto(updated));
            return Optional.of(updated);
        }

        Alert created = createParcelAlert(
                robot.getFleet().getId(),
                robot.getId(),
                robot.getCurrentParcel(),
                AlertType.TEMP_OUT_OF_RANGE,
                message,
                temp
        );
        return Optional.of(created);
    }

    @Transactional
    public Optional<Alert> raiseRobotFailureAlert(Robot robot, String details) {
        if (robot == null || robot.getFleet() == null) {
            return Optional.empty();
        }

        String message = (details != null && !details.isBlank())
                ? String.format("Robot failure: %s (%s)", robot.getName(), details.trim())
                : String.format("Robot failure: %s", robot.getName());

        Alert created = createParcelAlert(
                robot.getFleet().getId(),
                robot.getId(),
                robot.getCurrentParcel(),
                AlertType.ROBOT_FAILURE,
                message,
                0.0f
        );
        return Optional.of(created);
    }

    @Transactional
    public List<AlertDto> checkDelayedDeliveries(UUID fleetId) {
        if (!fleetRepository.existsById(fleetId)) {
            throw new ResourceNotFoundException("Fleet not found: " + fleetId);
        }

        LocalDateTime now = LocalDateTime.now(resolvedClock());
        List<Parcel> activeParcels = parcelRepository
                .findByFleetIdAndStatusInOrderByIsUrgentDescCreatedAtAsc(fleetId, ACTIVE_PARCEL_STATUSES);

        List<AlertDto> raised = new ArrayList<>();
        for (Parcel parcel : activeParcels) {
            if (!isDelayed(parcel, now)) {
                continue;
            }
            if (alertRepository.existsByParcelIdAndTypeAndAcknowledgedFalse(parcel.getId(), AlertType.DELAYED_DELIVERY)) {
                continue;
            }
            long minutesLate = Duration.between(parcel.getEta(), now).toMinutes();
            String message = String.format("Delivery %s delayed", parcel.getTrackingCode());
            UUID robotId = parcel.getRobot() != null ? parcel.getRobot().getId() : null;
            Alert alert = createParcelAlert(
                    fleetId,
                    robotId,
                    parcel,
                    AlertType.DELAYED_DELIVERY,
                    message,
                    (float) minutesLate
            );
            raised.add(toDto(alert));
        }
        return raised;
    }

    public boolean isDelayed(Parcel parcel, LocalDateTime referenceTime) {
        if (parcel == null || parcel.getEta() == null || referenceTime == null) {
            return false;
        }
        if (!ACTIVE_PARCEL_STATUSES.contains(parcel.getStatus())) {
            return false;
        }
        return referenceTime.isAfter(parcel.getEta().plusMinutes(DELAY_TOLERANCE_MINUTES));
    }

    public AlertDto toDto(Alert alert) {
        return AlertDto.builder()
                .id(alert.getId())
                .type(alert.getType())
                .message(alert.getMessage())
                .value(alert.getValue())
                .time(alert.getTime())
                .acknowledged(alert.isAcknowledged())
                .ackTime(alert.getAckTime())
                .fleetId(alert.getFleet() != null ? alert.getFleet().getId() : null)
                .robotId(alert.getRobot() != null ? alert.getRobot().getId() : null)
                .robotName(alert.getRobot() != null ? alert.getRobot().getName() : null)
                .parcelId(alert.getParcel() != null ? alert.getParcel().getId() : null)
                .acknowledgedById(alert.getAcknowledgedBy() != null ? alert.getAcknowledgedBy().getId() : null)
                .acknowledgedByName(alert.getAcknowledgedBy() != null ? alert.getAcknowledgedBy().getName() : null)
                .build();
    }

    private Clock resolvedClock() {
        return clock != null ? clock : Clock.systemDefaultZone();
    }

    private void publishLiveEvent(UUID fleetId, String eventName, Object payload) {
        if (liveUpdatePublisher != null) {
            liveUpdatePublisher.publishEvent(fleetId, eventName, payload);
        }
    }

    private String formatNumber(float value) {
        if (Math.abs(value - Math.round(value)) < 0.0001f) {
            return String.valueOf(Math.round(value));
        }
        return String.format(Locale.US, "%.1f", value);
    }
}
