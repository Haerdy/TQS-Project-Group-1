package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.AlertDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.service.AlertService;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AlertController.class)
class AlertControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AlertService alertService;

    @Test
    void getFleetAlerts_returnsAlertList() throws Exception {
        UUID fleetId = UUID.randomUUID();
        UUID alertId = UUID.randomUUID();
        AlertDto dto = AlertDto.builder()
                .id(alertId)
                .type(AlertType.LOW_BATTERY)
                .message("Low battery: R-01 (19 %)")
                .value(19.0f)
                .time(LocalDateTime.now())
                .acknowledged(false)
                .fleetId(fleetId)
                .build();

        when(alertService.getAlertsByFleet(fleetId, true)).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/alerts/fleet/{fleetId}", fleetId)
                        .param("unacknowledgedOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id", is(alertId.toString())))
                .andExpect(jsonPath("$[0].type", is("LOW_BATTERY")));

        verify(alertService).getAlertsByFleet(fleetId, true);
    }

    @Test
    void acknowledgeAlert_returnsAcknowledgedAlert() throws Exception {
        UUID alertId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        AlertDto dto = AlertDto.builder()
                .id(alertId)
                .type(AlertType.LOW_BATTERY)
                .message("Low battery: R-01 (19 %)")
                .acknowledged(true)
                .acknowledgedById(adminId)
                .build();

        when(alertService.acknowledgeAlert(alertId, adminId)).thenReturn(dto);

        mockMvc.perform(post("/api/alerts/{id}/acknowledge", alertId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemAdminId\": \"" + adminId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledged", is(true)))
                .andExpect(jsonPath("$.acknowledgedById", is(adminId.toString())));

        verify(alertService).acknowledgeAlert(alertId, adminId);
    }
}
