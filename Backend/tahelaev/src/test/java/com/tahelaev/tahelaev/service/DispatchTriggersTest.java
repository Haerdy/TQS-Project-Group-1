package com.tahelaev.tahelaev.service;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.event.OrderCreatedEvent;
import com.tahelaev.tahelaev.event.RobotReleasedEvent;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

/** US09: orders are dispatched without anyone pressing a button. */
class DispatchTriggersTest {

    private final DispatchService dispatchService = mock(DispatchService.class);

    @Test
    @Requirement("TG-16")
    void aNewOrderIsDispatchedStraightAway() {
        Parcel order = Parcel.builder().id(1L).build();

        new DispatchTriggers(dispatchService).onOrderCreated(new OrderCreatedEvent(order));

        verify(dispatchService).dispatchOrder(order);
    }

    @Test
    @Requirement("TG-16")
    void aFreedRobotIsOfferedToTheHospitalsWaitingOrders() {
        UUID fleetId = UUID.randomUUID();

        new DispatchTriggers(dispatchService).onRobotReleased(new RobotReleasedEvent(fleetId));

        verify(dispatchService).processWaitingOrders(fleetId);
    }

    @Test
    @Requirement("TG-16")
    void theBackgroundRetryDispatchesWaitingOrders() {
        new WaitingOrderDispatcher(dispatchService).dispatchWaitingOrders();

        verify(dispatchService).dispatchAllWaitingOrders();
    }

    @Test
    @Requirement("TG-16")
    void dispatchAllWaitingOrders_processesEveryHospitalWithWaitingOrders() {
        ParcelRepository parcels = mock(ParcelRepository.class);
        UUID aveiro = UUID.randomUUID();
        UUID coimbra = UUID.randomUUID();
        when(parcels.findFleetIdsWithStatus(ParcelStatus.CREATED)).thenReturn(List.of(aveiro, coimbra));
        DispatchService service = spy(new DispatchService(
                null, parcels, null, null, null, null, null, null, null, null));
        doReturn(List.of()).when(service).processWaitingOrders(any());

        service.dispatchAllWaitingOrders();

        verify(service).processWaitingOrders(aveiro);
        verify(service).processWaitingOrders(coimbra);
    }
}