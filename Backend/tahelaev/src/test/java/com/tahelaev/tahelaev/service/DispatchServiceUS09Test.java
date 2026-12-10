package com.tahelaev.tahelaev.service;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DispatchServiceUS09Test {

    @Mock
    private RobotRepository robotRepository;
    @Mock
    private ParcelRepository parcelRepository;
    @Mock
    private AlertRepository alertRepository;
    @Mock
    private ParcelService parcelService;
    @Mock
    private FleetLiveUpdatePublisher liveUpdatePublisher;

    @InjectMocks
    private DispatchService dispatchService;

    private Fleet fleet;
    private Location pickupLocation;

    @BeforeEach
    void setUp() {
        fleet = Fleet.builder().id(UUID.randomUUID()).fleetName("Hospital Alfa").build();
        // Aveiro centre
        pickupLocation = new Location(40.6405, -8.6538);
        lenient().when(robotRepository.save(any(Robot.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(parcelRepository.save(any(Parcel.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().doAnswer(inv -> {
            Parcel parcel = inv.getArgument(0);
            parcel.setStatus(inv.getArgument(1));
            return null;
        }).when(parcelService).changeStatus(any(Parcel.class), any(ParcelStatus.class));
    }

    @Test
    @Requirement("TG-16")
    void dispatchOrder_assignsClosestEligibleRobotAndMarksEnRoute() {
        Standard closeRobot = standard("R-01", 80f, 10f, new Location(40.6495, -8.6538)); // ~1 km north
        Standard farRobot = standard("R-02", 90f, 10f, new Location(40.6675, -8.6538));   // ~3 km north
        Parcel order = parcel("O-100", 2.0f, 0.5f, false, false);

        when(robotRepository.findByFleetIdAndLifecycleAndStatus(fleet.getId(), RobotLifecycle.ACTIVE, RobotStatus.IDLE))
                .thenReturn(List.of(farRobot, closeRobot));

        boolean dispatched = dispatchService.dispatchOrder(order);

        assertThat(dispatched).isTrue();
        assertThat(order.getStatus()).isEqualTo(ParcelStatus.ASSIGNED);
        assertThat(order.getRobot()).isEqualTo(closeRobot);
        assertThat(closeRobot.getStatus()).isEqualTo(RobotStatus.EN_ROUTE);
        assertThat(closeRobot.getCurrentParcel()).isEqualTo(order);
        assertThat(closeRobot.getCurWeight()).isEqualTo(2.0f);
        verify(alertRepository, never()).save(any());
    }

    @Test
    @Requirement("TG-16")
    void dispatchOrder_tieOnDistanceGoesToHigherBattery() {
        Standard lowerBattery = standard("R-01", 60f, 10f, pickupLocation);
        Standard higherBattery = standard("R-02", 85f, 10f, pickupLocation);
        Parcel order = parcel("O-100", 1.0f, 0.5f, false, false);

        when(robotRepository.findByFleetIdAndLifecycleAndStatus(fleet.getId(), RobotLifecycle.ACTIVE, RobotStatus.IDLE))
                .thenReturn(List.of(lowerBattery, higherBattery));

        boolean dispatched = dispatchService.dispatchOrder(order);

        assertThat(dispatched).isTrue();
        assertThat(order.getRobot()).isEqualTo(higherBattery);
    }

    @ParameterizedTest
    @CsvSource({
            "19.0, false",
            "20.0, true"
    })
    @Requirement("TG-16")
    void dispatchOrder_respectsMinimumBatteryAtBooking_BR1(float battery, boolean expectedAssigned) {
        Standard robot = standard("R-01", battery, 10f, pickupLocation);
        // 1 km round trip = 0.5 km one-way
        Parcel order = parcel("O-100", 1.0f, 0.5f, false, false);

        when(robotRepository.findByFleetIdAndLifecycleAndStatus(fleet.getId(), RobotLifecycle.ACTIVE, RobotStatus.IDLE))
                .thenReturn(List.of(robot));

        boolean dispatched = dispatchService.dispatchOrder(order);

        assertThat(dispatched).isEqualTo(expectedAssigned);
        if (expectedAssigned) {
            assertThat(order.getStatus()).isEqualTo(ParcelStatus.ASSIGNED);
            assertThat(robot.getStatus()).isEqualTo(RobotStatus.EN_ROUTE);
        } else {
            assertThat(order.getStatus()).isEqualTo(ParcelStatus.CREATED);
            assertThat(robot.getStatus()).isEqualTo(RobotStatus.IDLE);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "2.0, true",   // 4.0 km round trip -> 30 - 20 = 10% left (accepted)
            "2.1, false"   // 4.2 km round trip -> 30 - 21 = 9% left (refused)
    })
    @Requirement("TG-16")
    void dispatchOrder_respectsBatteryReserveAfterRoundTrip_BR2(float oneWayKm, boolean expectedAssigned) {
        Standard robot = standard("R-01", 30f, 10f, pickupLocation);
        Parcel order = parcel("O-100", 1.0f, oneWayKm, false, false);

        when(robotRepository.findByFleetIdAndLifecycleAndStatus(fleet.getId(), RobotLifecycle.ACTIVE, RobotStatus.IDLE))
                .thenReturn(List.of(robot));

        boolean dispatched = dispatchService.dispatchOrder(order);

        assertThat(dispatched).isEqualTo(expectedAssigned);
    }

    @Test
    @Requirement("TG-16")
    void dispatchOrder_payloadCapacityBeatsDistance_BR3() {
        Standard tooSmallClose = standard("R-01", 90f, 5f, new Location(40.6495, -8.6538));
        Standard largeEnoughFar = standard("R-02", 90f, 10f, new Location(40.6675, -8.6538));
        Parcel heavyOrder = parcel("O-101", 8.0f, 1.0f, false, false);

        when(robotRepository.findByFleetIdAndLifecycleAndStatus(fleet.getId(), RobotLifecycle.ACTIVE, RobotStatus.IDLE))
                .thenReturn(List.of(tooSmallClose, largeEnoughFar));

        boolean dispatched = dispatchService.dispatchOrder(heavyOrder);

        assertThat(dispatched).isTrue();
        assertThat(heavyOrder.getRobot()).isEqualTo(largeEnoughFar);
    }

    @Test
    @Requirement("TG-16")
    void dispatchOrder_refrigeratedOrdersGoToRefrigeratedRobots_BR4() {
        Standard closeStandard = standard("R-01", 90f, 10f, pickupLocation);
        Refrigerated farRefrigerated = refrigerated("R-03", 90f, 10f, new Location(40.6675, -8.6538));
        Parcel coldOrder = parcel("O-102", 2.0f, 1.0f, true, false);

        when(robotRepository.findByFleetIdAndLifecycleAndStatus(fleet.getId(), RobotLifecycle.ACTIVE, RobotStatus.IDLE))
                .thenReturn(List.of(closeStandard, farRefrigerated));

        boolean dispatched = dispatchService.dispatchOrder(coldOrder);

        assertThat(dispatched).isTrue();
        assertThat(coldOrder.getRobot()).isEqualTo(farRefrigerated);
    }

    @Test
    @Requirement("TG-16")
    void dispatchOrder_noEligibleRobotLeavesOrderCreatedAndRaisesAlert() {
        Parcel order = parcel("O-104", 2.0f, 1.0f, false, false);

        when(robotRepository.findByFleetIdAndLifecycleAndStatus(fleet.getId(), RobotLifecycle.ACTIVE, RobotStatus.IDLE))
                .thenReturn(List.of());

        boolean dispatched = dispatchService.dispatchOrder(order);

        assertThat(dispatched).isFalse();
        assertThat(order.getStatus()).isEqualTo(ParcelStatus.CREATED);
        assertThat(order.getRobot()).isNull();

        ArgumentCaptor<Alert> alertCaptor = ArgumentCaptor.forClass(Alert.class);
        verify(alertRepository).save(alertCaptor.capture());
        Alert raised = alertCaptor.getValue();
        assertThat(raised.getType()).isEqualTo(AlertType.NO_ROBOTS_AVAILABLE);
        assertThat(raised.getMessage()).isEqualTo("No robots available");
        assertThat(raised.getFleet()).isEqualTo(fleet);
    }

    @Test
    @Requirement("TG-16")
    void processWaitingOrders_servesUrgentFirstThenOldest_BR11() {
        Parcel o1NormalOld = parcel("O-1", 1.0f, 0.5f, false, false);
        o1NormalOld.setCreatedAt(LocalDateTime.of(2026, 12, 8, 10, 0));

        Parcel o2UrgentNewer = parcel("O-2", 1.0f, 0.5f, false, true);
        o2UrgentNewer.setCreatedAt(LocalDateTime.of(2026, 12, 8, 10, 5));

        Parcel o3NormalNewer = parcel("O-3", 1.0f, 0.5f, false, false);
        o3NormalNewer.setCreatedAt(LocalDateTime.of(2026, 12, 8, 10, 2));

        Standard singleRobot = standard("R-01", 90f, 10f, pickupLocation);

        when(parcelRepository.findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc(fleet.getId(), ParcelStatus.CREATED))
                .thenReturn(List.of(o2UrgentNewer, o1NormalOld, o3NormalNewer));
        // Only 1 robot available on first call, then none for the remaining 2
        when(robotRepository.findByFleetIdAndLifecycleAndStatus(fleet.getId(), RobotLifecycle.ACTIVE, RobotStatus.IDLE))
                .thenReturn(List.of(singleRobot))
                .thenReturn(List.of());

        dispatchService.processWaitingOrders(fleet.getId());

        assertThat(o2UrgentNewer.getStatus()).isEqualTo(ParcelStatus.ASSIGNED);
        assertThat(o2UrgentNewer.getRobot()).isEqualTo(singleRobot);
        assertThat(o1NormalOld.getStatus()).isEqualTo(ParcelStatus.CREATED);
        assertThat(o3NormalNewer.getStatus()).isEqualTo(ParcelStatus.CREATED);
    }

    @Test
    @Requirement("TG-16")
    void dispatchParcelById_throwsWhenNotFound() {
        when(parcelRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> dispatchService.dispatchParcelById(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private Standard standard(String name, float battery, float maxWeight, Location location) {
        return Standard.builder()
                .id(UUID.randomUUID())
                .name(name)
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .battery(battery)
                .maxSpeedKm(15f)
                .maxWeight(maxWeight)
                .curWeight(0f)
                .cargoSpaceLiters(20.0)
                .location(location)
                .fleet(fleet)
                .build();
    }

    private Refrigerated refrigerated(String name, float battery, float maxWeight, Location location) {
        return Refrigerated.builder()
                .id(UUID.randomUUID())
                .name(name)
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .battery(battery)
                .maxSpeedKm(15f)
                .maxWeight(maxWeight)
                .curWeight(0f)
                .cargoSpaceLiters(20.0)
                .location(location)
                .fleet(fleet)
                .minTempC(2.0f)
                .maxTempC(8.0f)
                .build();
    }

    private Parcel parcel(String code, float weight, float oneWayKm, boolean needsRefrig, boolean urgent) {
        return Parcel.builder()
                .trackingCode(code)
                .pickupCode("123456")
                .size(Size.M)
                .weight(weight)
                .needsRefrigeration(needsRefrig)
                .isUrgent(urgent)
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Ward 3")
                .pickupLocation(pickupLocation)
                .status(ParcelStatus.CREATED)
                .fleet(fleet)
                .deliveryCost(DeliveryCost.builder().distanceKm(oneWayKm).build())
                .build();
    }
}
