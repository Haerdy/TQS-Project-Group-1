package com.tahelaev.tahelaev.controller;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.service.PricingService;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.hasItem;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PricingUS12IntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private PlatformManagerRepository platformManagerRepository;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private PricingService pricingService;

    private UUID managerId;
    private UUID fleetId;
    private Fleet fleet;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString();
        PlatformManager manager = PlatformManager.builder().name("Platform Admin").email("us12-" + suffix + "@test")
                .password("secret").build();
        manager.setPlatformPricePolicy(PlatformPricePolicy.builder().robotMonthlyFee(100f).refrigMonthlyFee(100f)
                .mileagePercentFee(10f).parcelPercentFee(10f).platformManager(manager).build());
        manager = platformManagerRepository.save(manager);
        managerId = manager.getId();

        fleet = Fleet.builder().fleetName("Hospital US12 " + suffix).platformManager(manager).build();
        fleet.setInstancePricePolicy(InstancePricePolicy.builder().baseKmFee(1.5f).refrigeratedKmFee(2f)
                .parcelPercentFee(10f).fleet(fleet).build());
        fleetId = fleetRepository.save(fleet).getId();
    }

    @Test
    @Requirement("TG-19")
    void platformAdminCanChangeFees_andNewValuesAreReturned() throws Exception {
        mockMvc.perform(put("/api/pricing/platform-fees")
                        .header("X-User-Role", "PLATFORM_ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"platformManagerId\":\"%s\",\"robotMonthlyFee\":50,\"platformPercentage\":5}".formatted(managerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.robotMonthlyFee").value(50.0))
                .andExpect(jsonPath("$.refrigMonthlyFee").value(50.0))
                .andExpect(jsonPath("$.mileagePercentFee").value(5.0))
                .andExpect(jsonPath("$.parcelPercentFee").value(5.0));
    }

    @Test
    @Requirement("TG-19")
    void platformPercentageOutsideZeroToOneHundredIsRejected() throws Exception {
        for (String value : new String[]{"-0.1", "100.1"}) {
            mockMvc.perform(put("/api/pricing/platform-fees")
                            .header("X-User-Role", "PLATFORM_ADMIN")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"platformManagerId\":\"%s\",\"robotMonthlyFee\":50,\"platformPercentage\":%s}"
                                    .formatted(managerId, value)))
                    .andExpect(status().isBadRequest());
        }
        for (String value : new String[]{"0", "100"}) {
            mockMvc.perform(put("/api/pricing/platform-fees")
                            .header("X-User-Role", "PLATFORM_ADMIN")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"platformManagerId\":\"%s\",\"robotMonthlyFee\":50,\"platformPercentage\":%s}"
                                    .formatted(managerId, value)))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @Requirement("TG-19")
    void ordersConfirmedBeforeFeeChangeKeepTheirOriginalPlatformPercentage() throws Exception {
        Item item = Item.builder().name("Medicine").value(100f).quantity(1).weight(0.1f).build();
        var before = pricingService.computeDeliveryCost(fleet, 10f, java.util.List.of(item), false);

        mockMvc.perform(put("/api/pricing/platform-fees")
                        .header("X-User-Role", "PLATFORM_ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"platformManagerId\":\"%s\",\"robotMonthlyFee\":50,\"platformPercentage\":5}"
                                .formatted(managerId)))
                .andExpect(status().isOk());

        var after = pricingService.computeDeliveryCost(fleet, 10f, java.util.List.of(item), false);
        org.assertj.core.api.Assertions.assertThat(before.getPlatformPercent()).isEqualTo(10f);
        org.assertj.core.api.Assertions.assertThat(after.getPlatformPercent()).isEqualTo(5f);
        org.assertj.core.api.Assertions.assertThat(before.getPlatformFeeAmount()).isNotEqualTo(after.getPlatformFeeAmount());
    }

    @Test
    @Requirement("TG-7")
    void systemAdminCannotReadRevenue_andPlatformAdminCanCompareHospitals() throws Exception {
        mockMvc.perform(get("/api/pricing/reports/{fleetId}", fleetId)
                        .param("year", "2026").param("month", "11")
                        .header("X-User-Role", "SYSTEM_ADMIN"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/pricing/reports")
                        .param("year", "2026").param("month", "11")
                        .header("X-User-Role", "PLATFORM_ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.fleetId == '" + fleetId + "')].robotsUsed").value(hasItem(0)))
                .andExpect(jsonPath("$[?(@.fleetId == '" + fleetId + "')].deliveries").value(hasItem(0)))
                .andExpect(jsonPath("$[?(@.fleetId == '" + fleetId + "')].totalAmount").value(hasItem(0.0)));
    }
}
