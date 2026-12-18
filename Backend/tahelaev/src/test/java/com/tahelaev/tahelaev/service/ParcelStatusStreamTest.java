package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.dto.ParcelStatusChangeDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.event.ParcelStatusChangedEvent;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** US08 / SLO6: open order pages get the current status, then every change, and closed pages are dropped. */
class ParcelStatusStreamTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 13, 10, 0);

    private final ParcelStatusStream stream = new ParcelStatusStream();

    @Test
    void subscribe_withOrWithoutACurrentStatus_registersThePage() {
        stream.subscribe(1L, new ParcelStatusChangeDto(ParcelStatus.ASSIGNED, NOW));
        stream.subscribe(1L, null);

        assertThat(stream.subscriberCount(1L)).isEqualTo(2);
    }

    @Test
    void statusChange_keepsOpenPagesAndDropsClosedOnes() {
        SseEmitter open = stream.subscribe(2L, null);
        SseEmitter closed = stream.subscribe(2L, null);
        closed.complete();

        stream.onStatusChanged(new ParcelStatusChangedEvent(2L, ParcelStatus.IN_TRANSIT, NOW));

        assertThat(open).isNotNull();
        assertThat(stream.subscriberCount(2L)).isEqualTo(1);
    }

    @Test
    void statusChange_whenTheLastPageHasClosed_forgetsTheOrder() {
        stream.subscribe(3L, null).complete();

        stream.onStatusChanged(new ParcelStatusChangedEvent(3L, ParcelStatus.DELIVERED, NOW));

        assertThat(stream.subscriberCount(3L)).isZero();
    }

    @Test
    void statusChange_forAnOrderNobodyWatches_isANoOp() {
        stream.onStatusChanged(new ParcelStatusChangedEvent(4L, ParcelStatus.DELIVERED, NOW));

        assertThat(stream.subscriberCount(4L)).isZero();
    }
}
