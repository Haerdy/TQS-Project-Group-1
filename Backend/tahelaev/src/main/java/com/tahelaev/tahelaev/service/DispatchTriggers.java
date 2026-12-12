package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.event.OrderCreatedEvent;
import com.tahelaev.tahelaev.event.RobotReleasedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

/** Runs automatic dispatch (US09) when an order is created or a robot is freed. */
@Component
@RequiredArgsConstructor
public class DispatchTriggers {

    private final DispatchService dispatchService;

    /**
     * Same transaction as the order, so the confirmation already shows the assigned robot. When no
     * robot fits, the order waits as CREATED and a NO_ROBOTS_AVAILABLE alert is raised.
     */
    @EventListener
    public void onOrderCreated(OrderCreatedEvent event) {
        dispatchService.dispatchOrder(event.parcel());
    }

    /** After the release is committed, so the freed robot is visible as IDLE. */
    @TransactionalEventListener(fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onRobotReleased(RobotReleasedEvent event) {
        dispatchService.processWaitingOrders(event.fleetId());
    }
}
