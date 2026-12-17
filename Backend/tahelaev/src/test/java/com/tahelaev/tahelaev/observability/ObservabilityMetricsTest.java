package com.tahelaev.tahelaev.observability;

import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.event.OrderCreatedEvent;
import com.tahelaev.tahelaev.event.ParcelStatusChangedEvent;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ObservabilityMetricsTest {

    @Mock
    private FleetRepository fleetRepository;

    @Mock
    private RobotRepository robotRepository;

    @Mock
    private ParcelRepository parcelRepository;

    @Mock
    private AlertRepository alertRepository;

    private SimpleMeterRegistry meterRegistry;
    private ObservabilityMetrics observabilityMetrics;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        observabilityMetrics = new ObservabilityMetrics(
                meterRegistry,
                fleetRepository,
                robotRepository,
                parcelRepository,
                alertRepository);
    }

    @Test
    void registersLiveDomainGaugesBackedByRepositories() {
        when(fleetRepository.count()).thenReturn(2L);
        when(robotRepository.count()).thenReturn(10L);
        when(robotRepository.countByLifecycle(RobotLifecycle.ACTIVE)).thenReturn(8L);
        when(parcelRepository.count()).thenReturn(14L);
        when(alertRepository.countByAcknowledgedFalse()).thenReturn(3L);
        when(parcelRepository.countByStatus(ParcelStatus.IN_TRANSIT)).thenReturn(4L);
        when(parcelRepository.countByStatus(ParcelStatus.DELIVERED)).thenReturn(7L);

        assertGaugeValue("tahelaev.fleets", 2.0);
        assertGaugeValue("tahelaev.robots", 10.0);
        assertGaugeValue("tahelaev.robots.active", 8.0);
        assertGaugeValue("tahelaev.orders", 14.0);
        assertGaugeValue("tahelaev.alerts.unacknowledged", 3.0);

        Gauge inTransitGauge = meterRegistry.find("tahelaev.orders.by_status")
                .tag("status", ParcelStatus.IN_TRANSIT.name())
                .gauge();
        assertNotNull(inTransitGauge);
        assertEquals(4.0, inTransitGauge.value());

        Gauge deliveredGauge = meterRegistry.find("tahelaev.orders.by_status")
                .tag("status", ParcelStatus.DELIVERED.name())
                .gauge();
        assertNotNull(deliveredGauge);
        assertEquals(7.0, deliveredGauge.value());
    }

    @Test
    void incrementsOrderCreatedCounterOnOrderCreatedEvent() {
        observabilityMetrics.onOrderCreated(new OrderCreatedEvent(new Parcel()));
        observabilityMetrics.onOrderCreated(new OrderCreatedEvent(new Parcel()));
        observabilityMetrics.onOrderCreated(null);

        Counter counter = meterRegistry.find("tahelaev.orders.submissions").counter();
        assertNotNull(counter);
        assertEquals(2.0, counter.count());
    }

    @Test
    void incrementsStatusTransitionCountersPerParcelStatus() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 17, 12, 0);

        observabilityMetrics.onParcelStatusChanged(new ParcelStatusChangedEvent(1L, ParcelStatus.ASSIGNED, now));
        observabilityMetrics.onParcelStatusChanged(new ParcelStatusChangedEvent(1L, ParcelStatus.DELIVERED, now));
        observabilityMetrics.onParcelStatusChanged(new ParcelStatusChangedEvent(2L, ParcelStatus.DELIVERED, now));
        observabilityMetrics.onParcelStatusChanged(new ParcelStatusChangedEvent(3L, null, now));
        observabilityMetrics.onParcelStatusChanged(null);

        Counter assignedCounter = meterRegistry.find("tahelaev.orders.status.transitions")
                .tag("status", ParcelStatus.ASSIGNED.name())
                .counter();
        Counter deliveredCounter = meterRegistry.find("tahelaev.orders.status.transitions")
                .tag("status", ParcelStatus.DELIVERED.name())
                .counter();
        Counter cancelledCounter = meterRegistry.find("tahelaev.orders.status.transitions")
                .tag("status", ParcelStatus.CANCELLED.name())
                .counter();

        assertNotNull(assignedCounter);
        assertNotNull(deliveredCounter);
        assertNotNull(cancelledCounter);
        assertEquals(1.0, assignedCounter.count());
        assertEquals(2.0, deliveredCounter.count());
        assertEquals(0.0, cancelledCounter.count());
    }

    private void assertGaugeValue(String name, double expected) {
        Gauge gauge = meterRegistry.find(name).gauge();
        assertNotNull(gauge, "Expected gauge " + name + " to be registered");
        assertEquals(expected, gauge.value());
    }
}
