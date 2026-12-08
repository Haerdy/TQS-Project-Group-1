package com.tahelaev.tahelaev.service;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.dto.ParcelStatusChangeDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.event.ParcelStatusChangedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ParcelServiceUS08Test {

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private ParcelService parcelService;

    private Parcel parcel;

    @BeforeEach
    void setUp() {
        Fleet fleet = Fleet.builder().id(UUID.randomUUID()).fleetName("Hospital Alfa").build();
        EndUser owner = EndUser.builder().id(UUID.randomUUID()).name("Ana").fleet(fleet).build();
        parcel = Parcel.builder().id(7L).status(ParcelStatus.CREATED).fleet(fleet).endUser(owner).build();
    }

    @Test
    @Requirement("TG-15")
    void changeStatus_recordsEveryStepWithItsTimestampAndNotifiesOpenPages() {
        parcelService.changeStatus(parcel, ParcelStatus.ASSIGNED);
        parcelService.changeStatus(parcel, ParcelStatus.IN_TRANSIT);
        parcelService.changeStatus(parcel, ParcelStatus.DELIVERED);

        List<ParcelStatusChangeDto> history = parcelService.toDto(parcel).getStatusHistory();
        assertThat(history).extracting(ParcelStatusChangeDto::getStatus)
                .containsExactly(ParcelStatus.ASSIGNED, ParcelStatus.IN_TRANSIT, ParcelStatus.DELIVERED);
        assertThat(history).extracting(ParcelStatusChangeDto::getChangedAt).isSorted().doesNotContainNull();
        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.DELIVERED);

        ArgumentCaptor<ParcelStatusChangedEvent> events = ArgumentCaptor.forClass(ParcelStatusChangedEvent.class);
        verify(eventPublisher, times(3)).publishEvent(events.capture());
        assertThat(events.getValue().parcelId()).isEqualTo(7L);
        assertThat(events.getValue().status()).isEqualTo(ParcelStatus.DELIVERED);
        assertThat(events.getValue().changedAt()).isEqualTo(history.get(2).getChangedAt());
    }
}
