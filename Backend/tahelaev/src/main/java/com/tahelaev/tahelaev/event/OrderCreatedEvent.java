package com.tahelaev.tahelaev.event;

import com.tahelaev.tahelaev.domain.Parcel;

/** Published when an End User confirms an order, so it is dispatched straight away (US06, US09). */
public record OrderCreatedEvent(Parcel parcel) {
}
