package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.fleet.port.FleetCommandPort;
import com.tahelaev.tahelaev.fleet.port.VehicleFaultEvent;
import com.tahelaev.tahelaev.fleet.port.VehicleTelemetry;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class TelemetryIngestionService {

    static final float LOW_BATTERY_THRESHOLD = 20.0f;
    static final double ARRIVAL_THRESHOLD_KM = 0.05;

    @Value("${tahelaev.unlock-delay-seconds:10}")
    private long unlockDelaySeconds = 10L;

    private final RobotRepository robotRepository;
    private final ParcelRepository parcelRepository;
    private final AlertRepository alertRepository;
    private final AlertService alertService;
    private final DispatchService dispatchService;
    private final ParcelService parcelService;
    private final RobotService robotService;
    private final FleetLiveUpdatePublisher liveUpdatePublisher;
    private final FleetCommandPort fleetCommandPort;

    @Autowired(required = false)
    private ParcelStatusStream parcelStatusStream;

    private final Set<Long> pendingSeedUnlockParcels = ConcurrentHashMap.newKeySet();

    private final ScheduledExecutorService seedUnlockScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "telemetry-seed-unlock-delay");
        t.setDaemon(true);
        return t;
    });

    public TelemetryIngestionService(
            RobotRepository robotRepository,
            ParcelRepository parcelRepository,
            AlertRepository alertRepository,
            AlertService alertService,
            DispatchService dispatchService,
            ParcelService parcelService,
            RobotService robotService,
            FleetLiveUpdatePublisher liveUpdatePublisher,
            @Lazy FleetCommandPort fleetCommandPort
    ) {
        this.robotRepository = robotRepository;
        this.parcelRepository = parcelRepository;
        this.alertRepository = alertRepository;
        this.alertService = alertService;
        this.dispatchService = dispatchService;
        this.parcelService = parcelService;
        this.robotService = robotService;
        this.liveUpdatePublisher = liveUpdatePublisher;
        this.fleetCommandPort = fleetCommandPort;
    }

    @PreDestroy
    public void shutdownScheduler() {
        seedUnlockScheduler.shutdownNow();
    }

    @Transactional
    public void onTelemetryReceived(VehicleTelemetry telemetry) {
        Optional<Robot> robotOpt = robotRepository.findByIdAndFleetId(telemetry.vehicleId(), telemetry.fleetId());
        if (robotOpt.isEmpty()) {
            log.debug("Ignoring telemetry for unknown vehicle {} in fleet {}", telemetry.vehicleId(), telemetry.fleetId());
            return;
        }

        Robot robot = robotOpt.get();
        Location previousLocation = robot.getLocation();

        robot.setBattery(telemetry.batteryPercent());
        if (telemetry.latitude() != null && telemetry.longitude() != null) {
            Location nextLocation = Location.builder()
                    .latitude(telemetry.latitude())
                    .longitude(telemetry.longitude())
                    .build();
            if (previousLocation != null && previousLocation.getLatitude() != null && previousLocation.getLongitude() != null) {
                double stepKm = DispatchService.distanceToPickupKm(previousLocation, nextLocation);
                if (stepKm > 0.00001 && stepKm < 50.0) {
                    float currentMileage = robot.getMileageKm() != null ? robot.getMileageKm() : 0.0f;
                    robot.setMileageKm(currentMileage + (float) stepKm);
                }
            }
            robot.setLocation(nextLocation);
        }

        Parcel activeParcel = robot.getCurrentParcel();
        if (activeParcel != null && activeParcel.getPickupLocation() == null && robot.getLocation() != null) {
            activeParcel.setPickupLocation(Location.builder()
                    .latitude(robot.getLocation().getLatitude())
                    .longitude(robot.getLocation().getLongitude())
                    .build());
            parcelRepository.save(activeParcel);
        }

        LocalDateTime eventTime = telemetry.timestamp() != null
                ? LocalDateTime.ofInstant(telemetry.timestamp(), ZoneOffset.UTC)
                : LocalDateTime.now(ZoneOffset.UTC);
        robot.setLastTelemetryAt(eventTime);

        Long completedParcelId = null;
        if (robot.getLifecycle() == RobotLifecycle.ACTIVE) {
            completedParcelId = advanceParcelLifecycleIfNeeded(robot, telemetry);
            RobotStatus resolvedStatus = resolveRobotStatus(robot, telemetry);
            robot.setStatus(resolvedStatus);
            if (telemetry.hubId() != null || resolvedStatus == RobotStatus.IDLE) {
                robot.setReturningToBase(false);
            }
        }

        Robot savedRobot = robotRepository.save(robot);

        if (telemetry.batteryPercent() < LOW_BATTERY_THRESHOLD
                && alertRepository.findFirstByRobotIdAndTypeAndAcknowledgedFalse(savedRobot.getId(), AlertType.LOW_BATTERY).isEmpty()) {
            alertService.createAlert(
                    telemetry.fleetId(),
                    savedRobot.getId(),
                    AlertType.LOW_BATTERY,
                    "Low battery (" + Math.round(telemetry.batteryPercent()) + "%) on robot " + savedRobot.getName(),
                    telemetry.batteryPercent()
            );
        }

        if (savedRobot.getLifecycle() == RobotLifecycle.ACTIVE
                && savedRobot.getCurrentParcel() == null
                && (savedRobot.getStatus() == RobotStatus.IDLE || savedRobot.getStatus() == RobotStatus.CHARGING)
                && savedRobot.getBattery() != null && savedRobot.getBattery() >= DispatchService.MIN_BOOKING_BATTERY) {
            dispatchService.processWaitingOrders(telemetry.fleetId());
            savedRobot = robotRepository.findByIdAndFleetId(telemetry.vehicleId(), telemetry.fleetId()).orElse(savedRobot);
        }

        RobotDto robotDto = robotService.toDto(savedRobot);
        liveUpdatePublisher.publishEvent(telemetry.fleetId(), "robot-telemetry", robotDto);
        if (parcelStatusStream != null) {
            Long streamParcelId = savedRobot.getCurrentParcel() != null
                    ? savedRobot.getCurrentParcel().getId()
                    : completedParcelId;
            if (streamParcelId != null) {
                parcelStatusStream.publishTelemetry(streamParcelId, robotDto);
            }
        }
    }

    private Long advanceParcelLifecycleIfNeeded(Robot robot, VehicleTelemetry telemetry) {
        if (robot.getStatus() == RobotStatus.PAUSED) {
            return null;
        }
        Parcel parcel = robot.getCurrentParcel();
        if (parcel == null) {
            return null;
        }

        if (parcel.getStatus() != ParcelStatus.ASSIGNED && parcel.getId() != null) {
            pendingSeedUnlockParcels.remove(parcel.getId());
        }

        if (parcel.getPickupLocation() == null && robot.getLocation() != null) {
            parcel.setPickupLocation(Location.builder()
                    .latitude(robot.getLocation().getLatitude())
                    .longitude(robot.getLocation().getLongitude())
                    .build());
            parcelRepository.save(parcel);
        }

        // The parcel only leaves ASSIGNED once the vehicle reports it is unlocked, i.e. it has accepted
        // the unlock command and started the trip. Being away from a hub is not enough: after a delivery
        // the vehicle parks, locked, at the patient's address with no hubId, and the next order must
        // still wait for its own unlock (TG-20).
        if (parcel.getStatus() == ParcelStatus.ASSIGNED && !telemetry.locked()) {
            if (parcel.getId() != null) {
                pendingSeedUnlockParcels.remove(parcel.getId());
            }
            parcelService.changeStatus(parcel, ParcelStatus.IN_TRANSIT);
            parcelRepository.save(parcel);
            return null;
        }

        if (parcel.getStatus() == ParcelStatus.IN_TRANSIT && hasReachedDestination(robot, parcel, telemetry)) {
            Long deliveredParcelId = parcel.getId();
            parcelService.changeStatus(parcel, ParcelStatus.DELIVERED);
            parcelRepository.save(parcel);
            robot.setCurrentParcel(null);
            robot.setCurWeight(0.0f);

            if (fleetCommandPort != null && robot.getFleet() != null) {
                try {
                    fleetCommandPort.sendLockCommand(robot.getFleet().getId(), robot.getId());
                } catch (Exception ex) {
                    log.debug("Could not send lock command after delivery for robot {}: {}", robot.getId(), ex.getMessage());
                }
            }
            return deliveredParcelId;
        }

        // Fallback: a vehicle that is still parked and locked with an ASSIGNED parcel (at a hub or at the
        // previous delivery address) gets an unlock in case the one scheduled at dispatch was lost.
        if (parcel.getStatus() == ParcelStatus.ASSIGNED
                && telemetry.locked()
                && parcel.getId() != null
                && robot.getFleet() != null
                && fleetCommandPort != null
                && pendingSeedUnlockParcels.add(parcel.getId())) {
            Long parcelId = parcel.getId();
            UUID robotId = robot.getId();
            UUID fleetId = robot.getFleet().getId();
            Location deliveryLocation = parcel.getDeliveryLocation();
            Double destLat = deliveryLocation != null ? deliveryLocation.getLatitude() : null;
            Double destLon = deliveryLocation != null ? deliveryLocation.getLongitude() : null;
            seedUnlockScheduler.schedule(
                    () -> executeDelayedSeedUnlock(parcelId, robotId, fleetId, destLat, destLon),
                    Math.max(0L, unlockDelaySeconds),
                    TimeUnit.SECONDS
            );
        }
        return null;
    }

    private boolean hasReachedDestination(Robot robot, Parcel parcel, VehicleTelemetry telemetry) {
        if (telemetry.hubId() != null) {
            return true;
        }
        Location deliveryLocation = parcel.getDeliveryLocation();
        Location currentLocation = robot.getLocation();
        if (deliveryLocation != null
                && deliveryLocation.getLatitude() != null
                && deliveryLocation.getLongitude() != null
                && currentLocation != null
                && currentLocation.getLatitude() != null
                && currentLocation.getLongitude() != null) {
            double remainingKm = DispatchService.distanceToPickupKm(currentLocation, deliveryLocation);
            return remainingKm <= ARRIVAL_THRESHOLD_KM;
        }
        return false;
    }

    private void executeDelayedSeedUnlock(Long parcelId, UUID robotId, UUID fleetId, Double destLat, Double destLon) {
        try {
            Optional<Parcel> parcelOpt = parcelRepository.findById(parcelId);
            if (parcelOpt.isEmpty()) {
                return;
            }
            Parcel currentParcel = parcelOpt.get();
            if (currentParcel.getStatus() != ParcelStatus.ASSIGNED) {
                return;
            }
            Robot assignedRobot = currentParcel.getRobot();
            if (assignedRobot == null || !robotId.equals(assignedRobot.getId())) {
                return;
            }
            if (assignedRobot.getLifecycle() != RobotLifecycle.ACTIVE || assignedRobot.getStatus() == RobotStatus.PAUSED) {
                log.debug("Skipping delayed seed unlock for parcel {} because robot {} is inactive or PAUSED", parcelId, robotId);
                return;
            }
            Location deliveryLocation = currentParcel.getDeliveryLocation();
            Double targetLat = destLat != null ? destLat : (deliveryLocation != null ? deliveryLocation.getLatitude() : null);
            Double targetLon = destLon != null ? destLon : (deliveryLocation != null ? deliveryLocation.getLongitude() : null);
            fleetCommandPort.sendUnlockCommand(fleetId, robotId, targetLat, targetLon);
        } catch (Exception ex) {
            log.debug("Delayed seed unlock failed for parcel {} / robot {}: {}", parcelId, robotId, ex.getMessage());
        } finally {
            pendingSeedUnlockParcels.remove(parcelId);
        }
    }

    @Transactional
    public void onFaultEventReceived(VehicleFaultEvent event) {
        Optional<Robot> robotOpt = robotRepository.findByIdAndFleetId(event.vehicleId(), event.fleetId());
        if (robotOpt.isEmpty()) {
            log.debug("Ignoring event {} for unknown vehicle {} in fleet {}", event.eventType(), event.vehicleId(), event.fleetId());
            return;
        }

        if ("FAULT_RAISED".equalsIgnoreCase(event.eventType())) {
            String reason = event.faultCode() != null ? event.faultCode() : "Telemetry fault raised";
            dispatchService.handleRobotMalfunction(event.vehicleId(), reason);
        } else if ("FAULT_CLEARED".equalsIgnoreCase(event.eventType())) {
            Robot robot = robotOpt.get();
            if (robot.getLifecycle() == RobotLifecycle.ACTIVE && robot.getStatus() == RobotStatus.OFFLINE) {
                robot.setStatus(RobotStatus.IDLE);
                robot.setReturningToBase(false);
                robotRepository.save(robot);
            }
        }

        robotRepository.findByIdAndFleetId(event.vehicleId(), event.fleetId())
                .ifPresent(updated -> liveUpdatePublisher.publishEvent(
                        event.fleetId(),
                        "robot-event",
                        robotService.toDto(updated)
                ));
    }

    private RobotStatus resolveRobotStatus(Robot robot, VehicleTelemetry telemetry) {
        if (telemetry.faultCode() != null && !telemetry.faultCode().isBlank()) {
            return RobotStatus.OFFLINE;
        }
        if (robot.getStatus() == RobotStatus.PAUSED) {
            return RobotStatus.PAUSED;
        }
        if (robot.getCurrentParcel() != null || !telemetry.locked()) {
            return RobotStatus.EN_ROUTE;
        }
        if (telemetry.hubId() != null && telemetry.batteryPercent() < 100.0f) {
            return RobotStatus.CHARGING;
        }
        return RobotStatus.IDLE;
    }
}