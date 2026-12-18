package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.PaymentFixture;
import com.tahelaev.tahelaev.auth.AuthenticatedUser;
import com.tahelaev.tahelaev.dto.ParcelCreateRequestDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.dto.ParcelStatusChangeDto;
import com.tahelaev.tahelaev.dto.ParcelStatusUpdateDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.service.DispatchService;
import com.tahelaev.tahelaev.service.ParcelService;
import com.tahelaev.tahelaev.service.ParcelStatusStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ParcelController.class)
class ParcelControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ParcelService parcelService;

    @MockitoBean
    private DispatchService dispatchService;

    @MockitoBean
    private ParcelStatusStream parcelStatusStream;

    @Test
    void createParcel_returnsCreatedParcel() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID fleetId = UUID.randomUUID();
        ParcelDto dto = ParcelDto.builder()
                .id(1L)
                .trackingCode("TRK-001")
                .size(Size.M)
                .status(ParcelStatus.CREATED)
                .endUserId(userId)
                .fleetId(fleetId)
                .build();

        when(parcelService.createParcel(any(ParcelCreateRequestDto.class))).thenReturn(dto);

        String body = """
                {
                  "endUserId": "%s",
                  "fleetId": "%s",
                  "pickupAddress": "Main Pharmacy",
                  "deliveryAddress": "Ward 3",
                  "isUrgent": false,
                  "distanceKm": 2.0,
                  "items": [
                    {
                      "name": "Paracetamol 500 mg",
                      "value": 3.5,
                      "iva": 6.0,
                      "weight": 0.1,
                      "isTempSensitive": false
                    }
                  ],
                  "payment": %s
                }
                """.formatted(userId, fleetId, PaymentFixture.APPROVED_JSON);

        mockMvc.perform(post("/api/parcels")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", is(1)))
                .andExpect(jsonPath("$.trackingCode", is("TRK-001")));
    }

    @Test
    void getEndpoints_returnParcels() throws Exception {
        UUID fleetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        ParcelDto dto = ParcelDto.builder()
                .id(1L)
                .trackingCode("TRK-001")
                .status(ParcelStatus.CREATED)
                .fleetId(fleetId)
                .endUserId(userId)
                .build();

        when(parcelService.getParcelForUser(1L, userId)).thenReturn(dto);
        when(parcelService.getParcelByTrackingCode("TRK-001")).thenReturn(dto);
        when(parcelService.getParcelsByFleet(fleetId)).thenReturn(List.of(dto));
        when(parcelService.getParcelsByEndUser(userId)).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/parcels/{id}", 1L).header(ParcelController.USER_HEADER, userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trackingCode", is("TRK-001")));

        mockMvc.perform(get("/api/parcels/track/{code}", "TRK-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(1)));

        mockMvc.perform(get("/api/parcels/fleet/{fleetId}", fleetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        mockMvc.perform(get("/api/parcels/user/{userId}", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void cancelParcel_andUpdateStatus_returnUpdatedParcel() throws Exception {
        UUID userId = UUID.randomUUID();
        ParcelDto cancelled = ParcelDto.builder().id(1L).status(ParcelStatus.CANCELLED).build();
        ParcelDto delivered = ParcelDto.builder().id(1L).status(ParcelStatus.DELIVERED).build();

        when(parcelService.cancelParcel(1L, userId)).thenReturn(cancelled);
        when(parcelService.updateStatus(eq(1L), any(ParcelStatusUpdateDto.class))).thenReturn(delivered);

        mockMvc.perform(post("/api/parcels/{id}/cancel", 1L).header(ParcelController.USER_HEADER, userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CANCELLED")));

        mockMvc.perform(patch("/api/parcels/{id}/status", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"DELIVERED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("DELIVERED")));

        verify(parcelService).cancelParcel(1L, userId);
        verify(parcelService).updateStatus(eq(1L), any(ParcelStatusUpdateDto.class));
    }

    @Test
    void streamStatus_forPlatformAdmin_startsFromTheOrderWhenItHasNoHistory() throws Exception {
        LocalDateTime created = LocalDateTime.of(2026, 12, 13, 9, 0);
        AuthenticatedUser admin = new AuthenticatedUser(UUID.randomUUID(), "Admin", "admin@test", "PLATFORM_ADMIN", null);
        when(parcelService.getParcelById(5L)).thenReturn(ParcelDto.builder()
                .id(5L).status(ParcelStatus.CREATED).createdAt(created).statusHistory(List.of()).build());

        mockMvc.perform(get("/api/parcels/5/events")
                        .requestAttr(AuthenticatedUser.SESSION_ATTRIBUTE, admin)
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isOk());

        verify(parcelStatusStream).subscribe(5L, new ParcelStatusChangeDto(ParcelStatus.CREATED, created));
    }

    @Test
    void streamStatus_forItsOwner_startsFromTheLatestStatusChange() throws Exception {
        UUID ownerId = UUID.randomUUID();
        LocalDateTime assigned = LocalDateTime.of(2026, 12, 13, 9, 5);
        AuthenticatedUser owner = new AuthenticatedUser(ownerId, "Owner", "owner@test", "END_USER", UUID.randomUUID());
        when(parcelService.getParcelForUser(6L, ownerId)).thenReturn(ParcelDto.builder()
                .id(6L).status(ParcelStatus.ASSIGNED)
                .statusHistory(List.of(
                        new ParcelStatusChangeDto(ParcelStatus.CREATED, assigned.minusMinutes(5)),
                        new ParcelStatusChangeDto(ParcelStatus.ASSIGNED, assigned)))
                .build());

        mockMvc.perform(get("/api/parcels/6/events")
                        .requestAttr(AuthenticatedUser.SESSION_ATTRIBUTE, owner)
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isOk());

        verify(parcelStatusStream).subscribe(6L, new ParcelStatusChangeDto(ParcelStatus.ASSIGNED, assigned));
    }
}
