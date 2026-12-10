package com.tahelaev.tahelaev.event;

import com.tahelaev.tahelaev.enums.ParcelStatus;

import java.time.LocalDateTime;

/** Published every time an order changes status, so open order pages can be updated (US08, SLO6). */
public record ParcelStatusChangedEvent(Long parcelId, ParcelStatus status, LocalDateTime changedAt) {
}
