package com.tahelaev.tahelaev.service;

import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class FleetLiveUpdatePublisher {

    private static final long DEFAULT_TIMEOUT_MS = 30L * 60L * 1000L;

    private final Map<UUID, CopyOnWriteArrayList<SseEmitter>> emittersByFleet = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID fleetId, Object initialSnapshot) {
        SseEmitter emitter = new SseEmitter(DEFAULT_TIMEOUT_MS);
        emittersByFleet.computeIfAbsent(fleetId, k -> new CopyOnWriteArrayList<>()).add(emitter);

        Runnable cleanup = () -> removeEmitter(fleetId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        if (initialSnapshot != null) {
            try {
                emitter.send(SseEmitter.event()
                        .name("dashboard-snapshot")
                        .data(initialSnapshot));
            } catch (IOException ex) {
                removeEmitter(fleetId, emitter);
                emitter.completeWithError(ex);
            }
        }

        return emitter;
    }

    public void publishEvent(UUID fleetId, String eventName, Object payload) {
        if (fleetId == null) {
            return;
        }
        List<SseEmitter> emitters = emittersByFleet.get(fleetId);
        if (emitters == null || emitters.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name(eventName)
                        .data(payload));
            } catch (IOException | IllegalStateException ex) {
                removeEmitter(fleetId, emitter);
            }
        }
    }

    public int getActiveSubscriberCount(UUID fleetId) {
        List<SseEmitter> emitters = emittersByFleet.get(fleetId);
        return emitters == null ? 0 : emitters.size();
    }

    private void removeEmitter(UUID fleetId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> emitters = emittersByFleet.get(fleetId);
        if (emitters != null) {
            emitters.remove(emitter);
            if (emitters.isEmpty()) {
                emittersByFleet.remove(fleetId, emitters);
            }
        }
    }
}
