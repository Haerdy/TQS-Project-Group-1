package com.tahelaev.tahelaev.controller;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import com.tahelaev.tahelaev.service.PricingService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PricingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private PlatformManagerRepository platformManagerRepository;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private ParcelRepository parcelRepository;
    @Autowired
    private PricingService pricingService;
    @Autowired
    private EntityManager entityManager;

    private Fleet fleet;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString();

        PlatformManager manager = PlatformManager.builder()
                .name("Platform Admin").email("platform-" + suffix + "@test").password("secret").build();
        manager.setPlatformPricePolicy(PlatformPricePolicy.builder()
                .robotMonthlyFee(50f).refrigMonthlyFee(70f)
                .parcelPercentFee(5f).mileagePercentFee(5f)
                .platformManager(manager).build());
        manager = platformManagerRepository.save(manager);

        Fleet newFleet = Fleet.builder().fleetName("Hospital Alfa " + suffix).platformManager(manager).build();
        newFleet.setInstancePricePolicy(InstancePricePolicy.builder()
                .baseKmFee(1.50f).refrigeratedKmFee(2.00f).parcelPercentFee(10f)
                .fleet(newFleet).build());
        fleet = fleetRepository.save(newFleet);
    }

    @Test
    @Requirement("TG-14")
    void preview_baseDelivery_returnsItemizedPrice() throws Exception {
        mockMvc.perform(post("/api/pricing/preview")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(previewJson(fleet.getId(), 2,
                                item("Paracetamol 500 mg", 25, false), item("Ibuprofen 400 mg", 15, false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.medicinesTotal").value(40.00))
                .andExpect(jsonPath("$.transportCost").value(3.00))
                .andExpect(jsonPath("$.appliedKmRate").value(1.50))
                .andExpect(jsonPath("$.hospitalFee").value(4.00))
                .andExpect(jsonPath("$.platformFee").value(2.15))
                .andExpect(jsonPath("$.total").value(49.15))
                .andExpect(jsonPath("$.requiresRefrigeration").value(false));
    }

    @Test
    @Requirement("TG-14")
    void preview_refrigeratedDelivery_usesRefrigeratedRate() throws Exception {
        mockMvc.perform(post("/api/pricing/preview")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(previewJson(fleet.getId(), 3, item("Insulin pen", 50, true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appliedKmRate").value(2.00))
                .andExpect(jsonPath("$.transportCost").value(6.00))
                .andExpect(jsonPath("$.hospitalFee").value(5.00))
                .andExpect(jsonPath("$.platformFee").value(2.80))
                .andExpect(jsonPath("$.total").value(63.80))
                .andExpect(jsonPath("$.requiresRefrigeration").value(true));
    }

    @Test
    @Requirement("TG-14")
    void preview_isRecalculatedWhenTheCartChanges() throws Exception {
        String kept = item("Paracetamol 500 mg", 30, false);
        String removed = item("Ibuprofen 400 mg", 10, false);

        mockMvc.perform(post("/api/pricing/preview")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(previewJson(fleet.getId(), 2, kept, removed)))
                .andExpect(jsonPath("$.total").value(49.15));

        mockMvc.perform(post("/api/pricing/preview")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(previewJson(fleet.getId(), 2, kept)))
                .andExpect(jsonPath("$.total").value(37.65));
    }

    @Test
    @Requirement("TG-14")
    void preview_forUnknownHospital_returns404() throws Exception {
        mockMvc.perform(post("/api/pricing/preview")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(previewJson(UUID.randomUUID(), 2, item("Medicine", 10, false))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Hospital not found"));
    }

    @Test
    @Requirement("TG-14")
    void preview_withEmptyCart_returns400() throws Exception {
        mockMvc.perform(post("/api/pricing/preview")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(previewJson(fleet.getId(), 2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Add at least one medicine"));
    }

    @Test
    @Requirement("TG-14")
    void preview_withoutHospitalPricing_returns400() throws Exception {
        Fleet unpriced = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Without Pricing " + UUID.randomUUID()).build());

        mockMvc.perform(post("/api/pricing/preview")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(previewJson(unpriced.getId(), 2, item("Medicine", 10, false))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Pricing is not configured for this hospital"));
    }

    @Test
    @Requirement("TG-14")
    void confirmedPrice_staysFrozenWhenTheHospitalRateChanges() {
        Item medicines = Item.builder().name("Medicines").value(40f).weight(0.3f).build();
        Parcel parcel = Parcel.builder()
                .trackingCode("TRK-" + UUID.randomUUID())
                .pickupCode("123456")
                .size(Size.M)
                .weight(0.3f)
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Rua das Flores 10, Aveiro")
                .fleet(fleet)
                .deliveryCost(pricingService.computeDeliveryCost(fleet, 2f, List.of(medicines), false))
                .build();
        Long parcelId = parcelRepository.save(parcel).getId();
        entityManager.flush();

        InstancePricePolicy policy = fleet.getInstancePricePolicy();
        policy.setBaseKmFee(2.00f);
        entityManager.flush();
        entityManager.clear();

        Parcel reloaded = parcelRepository.findById(parcelId).orElseThrow();
        Fleet reloadedFleet = fleetRepository.findById(fleet.getId()).orElseThrow();
        assertThat(reloadedFleet.getInstancePricePolicy().getBaseKmFee()).isEqualTo(2.00f);
        assertThat(reloaded.getDeliveryCost().getTotalAmount()).isEqualTo(49.15f);
        assertThat(reloaded.getDeliveryCost().getAppliedKmRate()).isEqualTo(1.50f);
    }

    private static String previewJson(UUID fleetId, double distanceKm, String... items) {
        return """
                {"fleetId": "%s", "distanceKm": %s, "items": [%s]}
                """.formatted(fleetId, distanceKm, String.join(",", items));
    }

    private static String item(String name, double value, boolean tempSensitive) {
        return """
                {"name": "%s", "value": %s, "iva": 0, "weight": 0.1, "isTempSensitive": %s}
                """.formatted(name, value, tempSensitive);
    }
}
