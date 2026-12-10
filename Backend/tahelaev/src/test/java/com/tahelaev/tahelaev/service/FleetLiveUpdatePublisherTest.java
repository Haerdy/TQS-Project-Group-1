package com.tahelaev.tahelaev.service;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class FleetLiveUpdatePublisherTest {

    @Test
    void subscribePublishAndCleanupTracksActiveSubscribers() {
        FleetLiveUpdatePublisher publisher = new FleetLiveUpdatePublisher();
        UUID fleetId = UUID.randomUUID();

        // Publishing to null or fleet with no subscribers is a safe no-op
        publisher.publishEvent(null, "test", "payload");
        publisher.publishEvent(fleetId, "test", "payload");
        assertEquals(0, publisher.getActiveSubscriberCount(fleetId));

        // Subscribe without initial snapshot and publish an event
        SseEmitter emitter = publisher.subscribe(fleetId, null);
        assertNotNull(emitter);
        assertEquals(1, publisher.getActiveSubscriberCount(fleetId));

        publisher.publishEvent(fleetId, "robot-telemetry", "data");
        assertEquals(1, publisher.getActiveSubscriberCount(fleetId));

        // Completing the emitter transitions it to completed state; publishing afterward removes dead emitter
        emitter.complete();
        publisher.publishEvent(fleetId, "robot-telemetry", "after-complete");
        assertEquals(0, publisher.getActiveSubscriberCount(fleetId));
    }
}
