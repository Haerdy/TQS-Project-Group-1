package com.tahelaev.tahelaev.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Retries waiting orders every few seconds. Robots also become free by charging, resuming, being
 * reactivated or finishing a simulated route; this catches all of those without each one having to
 * remember to call dispatch (US09, BR11).
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tahelaev.dispatch.retry.enabled", havingValue = "true", matchIfMissing = true)
public class WaitingOrderDispatcher {

    private final DispatchService dispatchService;

    @Scheduled(fixedDelayString = "${tahelaev.dispatch.retry-ms:5000}")
    public void dispatchWaitingOrders() {
        dispatchService.dispatchAllWaitingOrders();
    }
}
