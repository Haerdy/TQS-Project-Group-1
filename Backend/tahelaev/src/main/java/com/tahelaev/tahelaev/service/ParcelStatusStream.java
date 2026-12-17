package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.dto.ParcelStatusChangeDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.event.ParcelStatusChangedEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Pushes each status change to the order pages that are open (US08, SLO6: shown within 5 s).
 * Emitters are dropped when they complete, time out or fail, so open pages do not leak.
 */
@Component
public class ParcelStatusStream {

    static final String EVENT_NAME = "status";
    static final String TELEMETRY_EVENT_NAME = "robot-telemetry";
    private static final long TIMEOUT_MS = Duration.ofMinutes(30).toMillis();

    private final Map<Long, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    /**
     * Opens a stream and sends {@code current} as its first event, so a page knows the status it
     * starts from (and that the stream is live) without waiting for the next change.
     */
    public SseEmitter subscribe(Long parcelId, ParcelStatusChangeDto current) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        emitters.computeIfAbsent(parcelId, id -> new CopyOnWriteArrayList<>()).add(emitter);
        emitter.onCompletion(() -> remove(parcelId, emitter));
        emitter.onTimeout(() -> remove(parcelId, emitter));
        emitter.onError(error -> remove(parcelId, emitter));
        if (current != null) send(parcelId, emitter, current);
        return emitter;
    }

    /** Runs after the change is committed, so a page never shows a status that was rolled back. */
    @TransactionalEventListener(fallbackExecution = true)
    public void onStatusChanged(ParcelStatusChangedEvent event) {
        ParcelStatusChangeDto change = new ParcelStatusChangeDto(event.status(), event.changedAt());
        sendToSubscribers(event.parcelId(), EVENT_NAME, change);
    }

    /** Pushes live robot telemetry (distance, battery, GPS, ETA) to an open order page. */
    public void publishTelemetry(Long parcelId, RobotDto robot) {
        if (parcelId == null || robot == null) {
            return;
        }
        sendToSubscribers(parcelId, TELEMETRY_EVENT_NAME, robot);
    }

    /** Drops an emitter whose page has gone, instead of failing the sender. */
    private void send(Long parcelId, SseEmitter emitter, ParcelStatusChangeDto change) {
        try {
            emitter.send(SseEmitter.event().name(EVENT_NAME).data(change));
        } catch (IOException | IllegalStateException e) {
            remove(parcelId, emitter);
        }
    }

    private void sendToSubscribers(Long parcelId, String eventName, Object data) {
        for (SseEmitter emitter : emitters.getOrDefault(parcelId, List.of())) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(data));
            } catch (IOException | IllegalStateException e) {
                remove(parcelId, emitter);
            }
        }
    }

    int subscriberCount(Long parcelId) {
        return emitters.getOrDefault(parcelId, List.of()).size();
    }

    private void remove(Long parcelId, SseEmitter emitter) {
        emitters.computeIfPresent(parcelId, (id, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }
}