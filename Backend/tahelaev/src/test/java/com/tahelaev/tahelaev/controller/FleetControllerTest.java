package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.FleetCreateRequestDto;
import com.tahelaev.tahelaev.dto.FleetDto;
import com.tahelaev.tahelaev.dto.InstancePricePolicyDto;
import com.tahelaev.tahelaev.service.FleetService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(FleetController.class)
class FleetControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FleetService fleetService;

    @Test
    void createFleet_returnsCreatedFleet() throws Exception {
        UUID fleetId = UUID.randomUUID();
        FleetDto response = FleetDto.builder()
                .id(fleetId)
                .fleetName("Hospital Alfa")
                .systemAdminEmail("admin@alfa.test")
                .build();

        when(fleetService.createFleet(any(FleetCreateRequestDto.class))).thenReturn(response);

        String body = """
                {
                  "fleetName": "Hospital Alfa",
                  "pickupAddress": "Farmácia Alfa",
                  "systemAdminName": "Admin Alfa",
                  "systemAdminEmail": "admin@alfa.test",
                  "systemAdminPassword": "secret"
                }
                """;

        mockMvc.perform(post("/api/fleets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", is(fleetId.toString())))
                .andExpect(jsonPath("$.fleetName", is("Hospital Alfa")));
    }

    @Test
    void createFleet_withoutPickupAddress_isRejected() throws Exception {
        String body = """
                {
                  "fleetName": "Hospital Alfa",
                  "systemAdminName": "Admin Alfa",
                  "systemAdminEmail": "admin@alfa.test",
                  "systemAdminPassword": "secret"
                }
                """;

        mockMvc.perform(post("/api/fleets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
        verify(fleetService, org.mockito.Mockito.never()).createFleet(any(FleetCreateRequestDto.class));
    }

    @Test
    void getAllFleets_andGetFleetById_returnFleets() throws Exception {
        UUID fleetId = UUID.randomUUID();
        FleetDto dto = FleetDto.builder()
                .id(fleetId)
                .fleetName("Hospital Alfa")
                .build();

        when(fleetService.getAllFleets()).thenReturn(List.of(dto));
        when(fleetService.getFleetById(fleetId)).thenReturn(dto);

        mockMvc.perform(get("/api/fleets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].fleetName", is("Hospital Alfa")));

        mockMvc.perform(get("/api/fleets/{id}", fleetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(fleetId.toString())));
    }

    @Test
    void updatePricingPolicy_returnsUpdatedPolicy() throws Exception {
        UUID fleetId = UUID.randomUUID();
        InstancePricePolicyDto dto = InstancePricePolicyDto.builder()
                .fleetId(fleetId)
                .baseKmFee(1.50f)
                .refrigeratedKmFee(2.00f)
                .parcelPercentFee(10.0f)
                .build();

        when(fleetService.updateInstancePricePolicy(eq(fleetId), any(InstancePricePolicyDto.class)))
                .thenReturn(dto);

        String body = """
                {
                  "baseKmFee": 1.5,
                  "refrigeratedKmFee": 2.0,
                  "parcelPercentFee": 10.0
                }
                """;

        mockMvc.perform(put("/api/fleets/{id}/pricing-policy", fleetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseKmFee", is(1.5)))
                .andExpect(jsonPath("$.refrigeratedKmFee", is(2.0)));

        verify(fleetService).updateInstancePricePolicy(eq(fleetId), any(InstancePricePolicyDto.class));
    }
}
