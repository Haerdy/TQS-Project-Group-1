package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DispatchService {

    static final double MIN_BOOKING_BATTERY = 20.0;
    static final BigDecimal BATTERY_DRAIN_PER_KM = BigDecimal.valueOf(5);
    static final BigDecimal RESERVE_BATTERY = BigDecimal.TEN;
    static final String NO_ROBOTS_AVAILABLE_MESSAGE = "No robots available";
    private static final double EARTH_RADIUS_KM = 6371.0;

    private final RobotRepository robotRepository;
    private final ParcelRepository parcelRepository;
    private final AlertRepository alertRepository;
    private final ParcelService parcelService;

    /**
     * Attempts to automatically match and assign a created order to the best eligible robot (US09, BR1-BR4).
     * If no robot is eligible, the order stays CREATED and a NO_ROBOTS_AVAILABLE alert is raised.
     */
    @Transactional
    public boolean dispatchOrder(Parcel parcel) {
        return tryDispatch(parcel, true);
    }

    /**
     * Dispatches an existing parcel by ID.
     */
    @Transactional
    public Parcel dispatchParcelById(Long parcelId) {
        Parcel parcel = parcelRepository.findById(parcelId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        tryDispatch(parcel, true);
        return parcel;
    }

    /**
     * Processes waiting CREATED orders for a fleet in priority order: Urgent first, then oldest first (BR11).
     */
    @Transactional
    public List<Parcel> processWaitingOrders(UUID fleetId) {
        List<Parcel> waitingOrders = parcelRepository
                .findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc(fleetId, ParcelStatus.CREATED);
        for (Parcel parcel : waitingOrders) {
            tryDispatch(parcel, false);
        }
        return waitingOrders;
    }

    public void handleRobotMalfunction(UUID robotId, String reason) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public void recallRobot(UUID robotId, String reason) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public void manualReassign(Long parcelId, UUID newRobotId, String note) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    private boolean tryDispatch(Parcel parcel, boolean raiseAlertIfUnavailable) {
        if (parcel == null || parcel.getFleet() == null || parcel.getStatus() != ParcelStatus.CREATED) {
            return false;
        }

        UUID fleetId = parcel.getFleet().getId();
        double roundTripKm = parcel.getDeliveryCost() != null
                ? parcel.getDeliveryCost().getDistanceKm() * 2.0
                : 0.0;

        List<Robot> candidates = robotRepository.findByFleetIdAndLifecycleAndStatus(
                fleetId, RobotLifecycle.ACTIVE, RobotStatus.IDLE);

        Optional<Robot> bestRobot = candidates.stream()
                .filter(robot -> isEligible(robot, parcel, roundTripKm))
                .min(Comparator
                        .comparingDouble((Robot r) -> distanceToPickupKm(r.getLocation(), parcel.getPickupLocation()))
                        .thenComparing(Comparator.comparing(
                                (Robot r) -> r.getBattery() != null ? r.getBattery() : 0.0f,
                                Comparator.reverseOrder())));

        if (bestRobot.isEmpty()) {
            if (raiseAlertIfUnavailable) {
                alertRepository.save(Alert.builder()
                        .type(AlertType.NO_ROBOTS_AVAILABLE)
                        .message(NO_ROBOTS_AVAILABLE_MESSAGE)
                        .value(0.0f)
                        .time(LocalDateTime.now())
                        .acknowledged(false)
                        .fleet(parcel.getFleet())
                        .build());
            }
            return false;
        }

        Robot selected = bestRobot.get();
        parcelService.changeStatus(parcel, ParcelStatus.ASSIGNED);
        parcel.setRobot(selected);
        selected.setStatus(RobotStatus.EN_ROUTE);
        selected.setCurrentParcel(parcel);
        float currentWeight = selected.getCurWeight() != null ? selected.getCurWeight() : 0.0f;
        selected.setCurWeight(currentWeight + parcel.getWeight());

        robotRepository.save(selected);
        parcelRepository.save(parcel);
        return true;
    }

    boolean isEligible(Robot robot, Parcel parcel, double roundTripKm) {
        if (robot.getLifecycle() != RobotLifecycle.ACTIVE || robot.getStatus() != RobotStatus.IDLE) {
            return false;
        }
        // BR1: minimum battery at booking >= 20%
        if (robot.getBattery() == null || robot.getBattery() < MIN_BOOKING_BATTERY) {
            return false;
        }
        // BR2: battery after round trip >= 10% reserve (5% drain per km)
        if (!hasEnoughBatteryForRoundTrip(robot.getBattery(), roundTripKm)) {
            return false;
        }
        // BR3: order weight > 0 and fits payload capacity
        float currentWeight = robot.getCurWeight() != null ? robot.getCurWeight() : 0.0f;
        if (parcel.getWeight() <= 0 || currentWeight + parcel.getWeight() > robot.getMaxWeight()) {
            return false;
        }
        // BR4: temperature-sensitive order requires a refrigerated robot
        return !parcel.isNeedsRefrigeration() || robot instanceof Refrigerated;
    }

    static boolean hasEnoughBatteryForRoundTrip(float batteryPercent, double roundTripKm) {
        BigDecimal remaining = BigDecimal.valueOf(batteryPercent)
                .subtract(BigDecimal.valueOf(roundTripKm).multiply(BATTERY_DRAIN_PER_KM));
        return remaining.compareTo(RESERVE_BATTERY) >= 0;
    }

    static double distanceToPickupKm(Location robotLocation, Location pickupLocation) {
        if (robotLocation == null || pickupLocation == null
                || robotLocation.getLatitude() == null || robotLocation.getLongitude() == null
                || pickupLocation.getLatitude() == null || pickupLocation.getLongitude() == null) {
            return 0.0;
        }
        double lat1 = Math.toRadians(robotLocation.getLatitude());
        double lon1 = Math.toRadians(robotLocation.getLongitude());
        double lat2 = Math.toRadians(pickupLocation.getLatitude());
        double lon2 = Math.toRadians(pickupLocation.getLongitude());

        double dLat = lat2 - lat1;
        double dLon = lon2 - lon1;
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_KM * c;
    }
}
