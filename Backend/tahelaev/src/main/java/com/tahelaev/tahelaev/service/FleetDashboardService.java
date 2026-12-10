package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.dto.ActiveOrderDto;
import com.tahelaev.tahelaev.dto.AlertDto;
import com.tahelaev.tahelaev.dto.FleetDashboardDto;
import com.tahelaev.tahelaev.dto.FleetSummaryDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FleetDashboardService {

    private static final List<ParcelStatus> ACTIVE_ORDER_STATUSES =
            List.of(ParcelStatus.ASSIGNED, ParcelStatus.IN_TRANSIT);

    private final FleetRepository fleetRepository;
    private final RobotRepository robotRepository;
    private final ParcelRepository parcelRepository;
    private final AlertService alertService;
    private final RobotService robotService;
    private final FleetLiveUpdatePublisher liveUpdatePublisher;
    private final Clock clock;

    @Transactional
    public FleetDashboardDto getFleetDashboard(UUID fleetId) {
        Fleet fleet = fleetRepository.findById(fleetId)
                .orElseThrow(() -> new ResourceNotFoundException("Fleet not found: " + fleetId));

        List<AlertDto> activeAlerts = alertService.getAlertsByFleet(fleetId, true);

        LocalDateTime now = LocalDateTime.now(clock);
        List<Robot> robots = robotRepository.findByFleetId(fleetId);
        FleetSummaryDto summary = buildSummary(robots);
        List<RobotDto> robotDtos = robots.stream().map(robotService::toDto).toList();
        List<ActiveOrderDto> activeOrders = buildActiveOrders(fleetId, now);

        return FleetDashboardDto.builder()
                .fleetId(fleet.getId())
                .fleetName(fleet.getFleetName())
                .summary(summary)
                .robots(robotDtos)
                .activeOrders(activeOrders)
                .activeAlerts(activeAlerts)
                .generatedAt(now)
                .build();
    }

    @Transactional(readOnly = true)
    public FleetSummaryDto getFleetSummary(UUID fleetId) {
        if (!fleetRepository.existsById(fleetId)) {
            throw new ResourceNotFoundException("Fleet not found: " + fleetId);
        }
        List<Robot> robots = robotRepository.findByFleetId(fleetId);
        return buildSummary(robots);
    }

    @Transactional(readOnly = true)
    public List<ActiveOrderDto> getActiveOrders(UUID fleetId) {
        if (!fleetRepository.existsById(fleetId)) {
            throw new ResourceNotFoundException("Fleet not found: " + fleetId);
        }
        return buildActiveOrders(fleetId, LocalDateTime.now(clock));
    }

    @Transactional
    public SseEmitter subscribeToLiveUpdates(UUID fleetId) {
        FleetDashboardDto snapshot = getFleetDashboard(fleetId);
        return liveUpdatePublisher.subscribe(fleetId, snapshot);
    }

    private FleetSummaryDto buildSummary(List<Robot> robots) {
        long enRoute = 0;
        long idle = 0;
        long paused = 0;
        long charging = 0;
        long offline = 0;

        for (Robot robot : robots) {
            if (robot.getStatus() == null) {
                continue;
            }
            switch (robot.getStatus()) {
                case EN_ROUTE -> enRoute++;
                case IDLE -> idle++;
                case PAUSED -> paused++;
                case CHARGING -> charging++;
                case OFFLINE -> offline++;
            }
        }

        return FleetSummaryDto.builder()
                .totalRobots(robots.size())
                .enRouteCount(enRoute)
                .idleCount(idle)
                .pausedCount(paused)
                .chargingCount(charging)
                .offlineCount(offline)
                .build();
    }

    private List<ActiveOrderDto> buildActiveOrders(UUID fleetId, LocalDateTime now) {
        return parcelRepository
                .findByFleetIdAndStatusInOrderByIsUrgentDescCreatedAtAsc(fleetId, ACTIVE_ORDER_STATUSES)
                .stream()
                .map(parcel -> toActiveOrderDto(parcel, now))
                .toList();
    }

    private ActiveOrderDto toActiveOrderDto(Parcel parcel, LocalDateTime now) {
        Robot robot = parcel.getRobot();
        return ActiveOrderDto.builder()
                .parcelId(parcel.getId())
                .trackingCode(parcel.getTrackingCode())
                .status(parcel.getStatus())
                .urgent(parcel.isUrgent())
                .pickupAddress(parcel.getPickupAddress())
                .deliveryAddress(parcel.getDeliveryAddress())
                .robotId(robot != null ? robot.getId() : null)
                .robotName(robot != null ? robot.getName() : null)
                .robotStatus(robot != null ? robot.getStatus() : null)
                .eta(parcel.getEta())
                .delayed(alertService.isDelayed(parcel, now))
                .createdAt(parcel.getCreatedAt())
                .build();
    }
}
