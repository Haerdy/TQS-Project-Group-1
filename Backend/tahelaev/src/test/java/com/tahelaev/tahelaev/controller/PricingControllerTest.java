package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.MonthlyRevenueReportDto;
import com.tahelaev.tahelaev.dto.PricePreviewRequestDto;
import com.tahelaev.tahelaev.dto.PricePreviewResponseDto;
import com.tahelaev.tahelaev.service.PricingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PricingController.class)
class PricingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PricingService pricingService;

    @Test
    void getPricePreview_returnsComputedBreakdown() throws Exception {
        UUID fleetId = UUID.randomUUID();
        PricePreviewResponseDto response = PricePreviewResponseDto.builder()
                .medicinesTotal(40.00f)
                .distanceKm(2.0f)
                .transportCost(3.00f)
                .appliedKmRate(1.50f)
                .requiresRefrigeration(false)
                .hospitalFee(4.00f)
                .platformFee(2.15f)
                .total(49.15f)
                .build();

        when(pricingService.calculatePricePreview(any(PricePreviewRequestDto.class))).thenReturn(response);

        String body = """
                {
                  "fleetId": "%s",
                  "distanceKm": 2.0,
                  "items": [
                    {
                      "name": "Paracetamol 500 mg",
                      "value": 40.0,
                      "iva": 6.0,
                      "weight": 0.2,
                      "isTempSensitive": false
                    }
                  ]
                }
                """.formatted(fleetId);

        mockMvc.perform(post("/api/pricing/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total", is(49.15)))
                .andExpect(jsonPath("$.transportCost", is(3.0)));
    }

    @Test
    void getMonthlyReport_returnsReportForFleetAndPeriod() throws Exception {
        UUID fleetId = UUID.randomUUID();
        MonthlyRevenueReportDto report = MonthlyRevenueReportDto.builder()
                .fleetId(fleetId)
                .fleetName("Hospital Alfa")
                .year(2026)
                .month(11)
                .robotsUsed(3)
                .robotFees(150.00f)
                .platformPercentageRevenue(258.00f)
                .totalAmount(408.00f)
                .build();

        when(pricingService.generateMonthlyReport(fleetId, 2026, 11)).thenReturn(report);

        mockMvc.perform(get("/api/pricing/reports/{fleetId}", fleetId)
                        .param("year", "2026")
                        .param("month", "11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.robotsUsed", is(3)))
                .andExpect(jsonPath("$.totalAmount", is(408.0)));

        verify(pricingService).generateMonthlyReport(fleetId, 2026, 11);
    }
}
