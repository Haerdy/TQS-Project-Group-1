package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.ParcelCreateRequestDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.dto.ParcelStatusUpdateDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.service.AuthService;
import com.tahelaev.tahelaev.service.ParcelService;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParcelControllerTest {

    private static final Long PARCEL_ID = 17L;
    private static final UUID FLEET_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private ParcelService parcelService;
    @Mock
    private AuthService authService;
    @Mock
    private HttpSession session;

    private ParcelController controller;
    private ParcelDto parcel;

    @BeforeEach
    void setUp() {
        controller = new ParcelController(parcelService, authService);
        parcel = ParcelDto.builder().id(PARCEL_ID).fleetId(FLEET_ID).build();
    }

    @Test
    void createParcel_returnsCreatedParcel() {
        ParcelCreateRequestDto request = new ParcelCreateRequestDto();
        when(parcelService.createParcel(request)).thenReturn(parcel);

        var response = controller.createParcel(request);

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(response.getBody()).isSameAs(parcel);
        verify(parcelService).createParcel(request);
    }

    @Test
    void getParcelById_checksFleetPermissionAndReturnsParcel() {
        when(parcelService.getParcelById(PARCEL_ID)).thenReturn(parcel);

        var response = controller.getParcelById(PARCEL_ID, session);

        assertThat(response.getBody()).isSameAs(parcel);
        verify(authService).permittedReadFleet(FLEET_ID, session);
    }

    @Test
    void getParcelByTrackingCode_checksFleetPermissionAndReturnsParcel() {
        when(parcelService.getParcelByTrackingCode("TRACK-17")).thenReturn(parcel);

        var response = controller.getParcelByTrackingCode("TRACK-17", session);

        assertThat(response.getBody()).isSameAs(parcel);
        verify(authService).permittedReadFleet(FLEET_ID, session);
    }

    @Test
    void getParcelsByFleet_authorizesFleetBeforeReading() {
        List<ParcelDto> parcels = List.of(parcel);
        when(parcelService.getParcelsByFleet(FLEET_ID)).thenReturn(parcels);

        var response = controller.getParcelsByFleet(FLEET_ID, session);

        assertThat(response.getBody()).containsExactly(parcel);
        verify(authService).permittedFleet(FLEET_ID, session);
    }

    @Test
    void getParcelsByUser_rejectsDifferentUser() {
        UUID authenticatedUser = UUID.randomUUID();
        when(authService.requireUser(session)).thenReturn(authenticatedUser);

        assertThatThrownBy(() -> controller.getParcelsByUser(USER_ID, session))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Order not found");
    }

    @Test
    void getParcelsByUser_returnsOnlyAuthenticatedUsersParcels() {
        when(authService.requireUser(session)).thenReturn(USER_ID);
        when(parcelService.getParcelsByEndUser(USER_ID)).thenReturn(List.of(parcel));

        var response = controller.getParcelsByUser(USER_ID, session);

        assertThat(response.getBody()).containsExactly(parcel);
        verify(parcelService).getParcelsByEndUser(USER_ID);
    }

    @Test
    void cancelParcel_delegatesAndReturnsOk() {
        when(parcelService.cancelParcel(PARCEL_ID)).thenReturn(parcel);

        var response = controller.cancelParcel(PARCEL_ID);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isSameAs(parcel);
    }

    @Test
    void updateStatus_delegatesAndReturnsOk() {
        ParcelStatusUpdateDto request = ParcelStatusUpdateDto.builder().status(ParcelStatus.CANCELLED).build();
        when(parcelService.updateStatus(PARCEL_ID, request)).thenReturn(parcel);

        var response = controller.updateStatus(PARCEL_ID, request);

        assertThat(response.getBody()).isSameAs(parcel);
        verify(parcelService).updateStatus(PARCEL_ID, request);
    }
}
