package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.ActiveOrderDto;
import com.tahelaev.tahelaev.dto.AlertDto;
import com.tahelaev.tahelaev.dto.FleetDashboardDto;
import com.tahelaev.tahelaev.dto.FleetSummaryDto;
import com.tahelaev.tahelaev.dto.LocationDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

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
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FleetDashboardServiceTest {

    @Mock
    private FleetRepository fleetRepository;
    @Mock
    private RobotRepository robotRepository;
    @Mock
    private ParcelRepository parcelRepository;
    @Mock
    private AlertService alertService;
    @Mock
    private RobotService robotService;

    private FleetLiveUpdatePublisher liveUpdatePublisher;
    private Clock fixedClock;
    private FleetDashboardService dashboardService;

    private UUID fleetId;
    private Fleet fleet;

    @BeforeEach
    void setUp() {
        liveUpdatePublisher = new FleetLiveUpdatePublisher();
        fixedClock = Clock.fixed(Instant.parse("2026-11-15T10:41:00Z"), ZoneId.of("UTC"));
        dashboardService = new FleetDashboardService(
                fleetRepository,
                robotRepository,
                parcelRepository,
                alertService,
                robotService,
                liveUpdatePublisher,
                fixedClock
        );
        fleetId = UUID.randomUUID();
        fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();
    }

    @Test
    @DisplayName("US11: Dashboard returns summary counts (2 En route, 1 Idle, 1 Charging, 1 Offline, 0 Paused), live map robots, active orders, and alerts")
    void getFleetDashboardReturnsAllPanels() {
        Robot r1 = Standard.builder().id(UUID.randomUUID()).name("R-01").status(RobotStatus.EN_ROUTE)
                .lifecycle(RobotLifecycle.ACTIVE).location(new Location(40.63, -8.65)).fleet(fleet).build();
        Robot r2 = Standard.builder().id(UUID.randomUUID()).name("R-02").status(RobotStatus.EN_ROUTE)
                .lifecycle(RobotLifecycle.ACTIVE).location(new Location(40.64, -8.66)).fleet(fleet).build();
        Robot r3 = Standard.builder().id(UUID.randomUUID()).name("R-03").status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE).fleet(fleet).build();
        Robot r4 = Standard.builder().id(UUID.randomUUID()).name("R-04").status(RobotStatus.CHARGING)
                .lifecycle(RobotLifecycle.ACTIVE).fleet(fleet).build();
        Robot r5 = Standard.builder().id(UUID.randomUUID()).name("R-05").status(RobotStatus.OFFLINE)
                .lifecycle(RobotLifecycle.OUT_OF_SERVICE).fleet(fleet).build();

        Parcel p1 = Parcel.builder()
                .id(100L)
                .trackingCode("O-100")
                .status(ParcelStatus.IN_TRANSIT)
                .isUrgent(true)
                .robot(r1)
                .eta(LocalDateTime.of(2026, 11, 15, 10, 30))
                .pickupAddress("Pharmacy")
                .deliveryAddress("Ward 3")
                .fleet(fleet)
                .build();
        Parcel p2 = Parcel.builder()
                .id(101L)
                .trackingCode("O-101")
                .status(ParcelStatus.ASSIGNED)
                .isUrgent(false)
                .robot(r2)
                .eta(LocalDateTime.of(2026, 11, 15, 11, 0))
                .pickupAddress("Pharmacy")
                .deliveryAddress("Ward 5")
                .fleet(fleet)
                .build();

        AlertDto activeAlert = AlertDto.builder()
                .id(UUID.randomUUID())
                .type(AlertType.DELAYED_DELIVERY)
                .message("Delivery O-100 delayed")
                .acknowledged(false)
                .build();

        when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(alertService.getAlertsByFleet(fleetId, true)).thenReturn(List.of(activeAlert));
        when(robotRepository.findByFleetId(fleetId)).thenReturn(List.of(r1, r2, r3, r4, r5));
        when(robotService.toDto(any(Robot.class))).thenAnswer(inv -> {
            Robot r = inv.getArgument(0);
            return RobotDto.builder()
                    .id(r.getId())
                    .name(r.getName())
                    .status(r.getStatus())
                    .location(r.getLocation() != null
                            ? new LocationDto(r.getLocation().getLatitude(), r.getLocation().getLongitude())
                            : null)
                    .build();
        });
        when(parcelRepository.findByFleetIdAndStatusInOrderByIsUrgentDescCreatedAtAsc(eq(fleetId), any()))
                .thenReturn(List.of(p1, p2));
        when(alertService.isDelayed(eq(p1), any())).thenReturn(true);
        when(alertService.isDelayed(eq(p2), any())).thenReturn(false);

        FleetDashboardDto dashboard = dashboardService.getFleetDashboard(fleetId);

        assertEquals(fleetId, dashboard.getFleetId());
        assertEquals("Hospital Alfa", dashboard.getFleetName());

        FleetSummaryDto summary = dashboard.getSummary();
        assertEquals(5, summary.getTotalRobots());
        assertEquals(2, summary.getEnRouteCount());
        assertEquals(1, summary.getIdleCount());
        assertEquals(0, summary.getPausedCount());
        assertEquals(1, summary.getChargingCount());
        assertEquals(1, summary.getOfflineCount());

        assertEquals(5, dashboard.getRobots().size());

        List<ActiveOrderDto> orders = dashboard.getActiveOrders();
        assertEquals(2, orders.size());
        assertEquals("O-100", orders.get(0).getTrackingCode());
        assertEquals("R-01", orders.get(0).getRobotName());
        assertEquals(LocalDateTime.of(2026, 11, 15, 10, 30), orders.get(0).getEta());
        assertTrue(orders.get(0).isDelayed());
        assertEquals("O-101", orders.get(1).getTrackingCode());
        assertFalse(orders.get(1).isDelayed());

        assertEquals(1, dashboard.getActiveAlerts().size());
        assertEquals("Delivery O-100 delayed", dashboard.getActiveAlerts().get(0).getMessage());
    }

    @Test
    @DisplayName("US11: Subscribing to live stream creates SSE emitter and tracks active subscriber")
    void subscribeToLiveUpdatesRegistersEmitter() {
        when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(alertService.getAlertsByFleet(fleetId, true)).thenReturn(List.of());
        when(robotRepository.findByFleetId(fleetId)).thenReturn(List.of());
        when(parcelRepository.findByFleetIdAndStatusInOrderByIsUrgentDescCreatedAtAsc(eq(fleetId), any()))
                .thenReturn(List.of());

        SseEmitter emitter = dashboardService.subscribeToLiveUpdates(fleetId);

        assertNotNull(emitter);
        assertEquals(1, liveUpdatePublisher.getActiveSubscriberCount(fleetId));

        liveUpdatePublisher.publishEvent(fleetId, "robot-telemetry", "ping");
        emitter.complete();
    }

    @Test
    @DisplayName("Dashboard throws 404 when fleet does not exist")
    void dashboardNotFoundForUnknownFleet() {
        UUID unknown = UUID.randomUUID();
        when(fleetRepository.findById(unknown)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> dashboardService.getFleetDashboard(unknown));
    }
}
