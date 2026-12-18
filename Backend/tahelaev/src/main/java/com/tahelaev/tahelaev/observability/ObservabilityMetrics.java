package com.tahelaev.tahelaev.observability;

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
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

/**
 * Exposes domain-level operational metrics for Prometheus and Grafana (TG-232)
 * without coupling business services directly to Micrometer.
 */
@Component
public class ObservabilityMetrics {

    private final Counter ordersCreatedCounter;
    private final Map<ParcelStatus, Counter> statusTransitionCounters = new EnumMap<>(ParcelStatus.class);

    public ObservabilityMetrics(
            MeterRegistry meterRegistry,
            FleetRepository fleetRepository,
            RobotRepository robotRepository,
            ParcelRepository parcelRepository,
            AlertRepository alertRepository) {

        Gauge.builder("tahelaev.fleets", fleetRepository, FleetRepository::count)
                .description("Total number of onboarded hospitals (fleets)")
                .register(meterRegistry);

        Gauge.builder("tahelaev.robots", robotRepository, RobotRepository::count)
                .description("Total number of registered delivery robots across all fleets")
                .register(meterRegistry);

        Gauge.builder("tahelaev.robots.active", robotRepository, repo -> repo.countByLifecycle(RobotLifecycle.ACTIVE))
                .description("Number of delivery robots currently in ACTIVE lifecycle")
                .register(meterRegistry);

        Gauge.builder("tahelaev.orders", parcelRepository, ParcelRepository::count)
                .description("Total number of delivery orders in the platform")
                .register(meterRegistry);

        Gauge.builder("tahelaev.alerts.unacknowledged", alertRepository, AlertRepository::countByAcknowledgedFalse)
                .description("Number of open unacknowledged operational alerts")
                .register(meterRegistry);

        this.ordersCreatedCounter = Counter.builder("tahelaev.orders.submissions")
                .description("Total number of delivery orders submitted since backend startup")
                .register(meterRegistry);

        for (ParcelStatus status : ParcelStatus.values()) {
            Gauge.builder("tahelaev.orders.by_status", parcelRepository, repo -> repo.countByStatus(status))
                    .description("Current number of delivery orders by status")
                    .tag("status", status.name())
                    .register(meterRegistry);

            Counter counter = Counter.builder("tahelaev.orders.status.transitions")
                    .description("Total number of order status transitions since backend startup")
                    .tag("status", status.name())
                    .register(meterRegistry);
            statusTransitionCounters.put(status, counter);
        }
    }

    @EventListener
    public void onOrderCreated(OrderCreatedEvent event) {
        if (event != null) {
            ordersCreatedCounter.increment();
        }
    }

    @EventListener
    public void onParcelStatusChanged(ParcelStatusChangedEvent event) {
        if (event != null && event.status() != null) {
            Counter counter = statusTransitionCounters.get(event.status());
            if (counter != null) {
                counter.increment();
            }
        }
    }
}
