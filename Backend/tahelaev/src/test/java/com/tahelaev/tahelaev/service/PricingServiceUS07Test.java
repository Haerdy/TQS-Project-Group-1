package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.geo.RoutePlanner;
import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.Medicine;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.dto.ItemCreateDto;
import com.tahelaev.tahelaev.dto.MonthlyRevenueReportDto;
import com.tahelaev.tahelaev.dto.PricePreviewRequestDto;
import com.tahelaev.tahelaev.dto.PricePreviewResponseDto;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PricingServiceUS07Test {

    @Mock
    private FleetRepository fleetRepository;

    @Mock
    private ParcelRepository parcelRepository;

    private final Map<String, Medicine> medicines = new HashMap<>();

    @Spy
    private MedicineCatalogue medicineCatalogue = TestCatalogues.backedBy(medicines);

    /** Geocoding off: the route distance comes from the request, as in the other tests. */
    @Spy
    private RoutePlanner routePlanner = RoutePlanner.withoutGeocoding();

    @InjectMocks
    private PricingService pricingService;

    private Fleet fleet;

    @BeforeEach
    void setUp() {
        fleet = fleetWithPolicies(1.50f, 2.00f, 10f, 5f, 5f);
    }

    @Test
    @Requirement("TG-14")
    void preview_baseDelivery_returnsItemizedLinesAndTotal() {
        when(fleetRepository.findById(fleet.getId())).thenReturn(Optional.of(fleet));

        PricePreviewResponseDto preview = pricingService.calculatePricePreview(
                request(2f, item("Paracetamol 500 mg", 25f, false), item("Ibuprofen 400 mg", 15f, false)));

        assertThat(preview.getMedicinesTotal()).isEqualTo(40.00f);
        assertThat(preview.getDistanceKm()).isEqualTo(2f);
        assertThat(preview.getAppliedKmRate()).isEqualTo(1.50f);
        assertThat(preview.getTransportCost()).isEqualTo(3.00f);
        assertThat(preview.getHospitalFee()).isEqualTo(4.00f);
        assertThat(preview.getPlatformFee()).isEqualTo(2.15f);
        assertThat(preview.getTotal()).isEqualTo(49.15f);
        assertThat(preview.isRequiresRefrigeration()).isFalse();
    }

    @Test
    @Requirement("TG-14")
    void preview_withTempSensitiveItem_appliesRefrigeratedRate() {
        when(fleetRepository.findById(fleet.getId())).thenReturn(Optional.of(fleet));

        PricePreviewResponseDto preview = pricingService.calculatePricePreview(
                request(3f, item("Insulin pen", 50f, true)));

        assertThat(preview.isRequiresRefrigeration()).isTrue();
        assertThat(preview.getAppliedKmRate()).isEqualTo(2.00f);
        assertThat(preview.getTransportCost()).isEqualTo(6.00f);
        assertThat(preview.getHospitalFee()).isEqualTo(5.00f);
        assertThat(preview.getPlatformFee()).isEqualTo(2.80f);
        assertThat(preview.getTotal()).isEqualTo(63.80f);
    }

    @Test
    @Requirement("TG-14")
    void preview_followsTheCart_whenAnItemIsRemoved() {
        when(fleetRepository.findById(fleet.getId())).thenReturn(Optional.of(fleet));
        ItemCreateDto kept = item("Paracetamol 500 mg", 30f, false);
        ItemCreateDto removed = item("Ibuprofen 400 mg", 10f, false);

        float before = pricingService.calculatePricePreview(request(2f, kept, removed)).getTotal();
        float after = pricingService.calculatePricePreview(request(2f, kept)).getTotal();

        assertThat(before).isEqualTo(49.15f);
        assertThat(after).isEqualTo(37.65f);
    }

    @Test
    @Requirement("TG-13")
    void preview_multipliesEachMedicineByItsQuantity() {
        when(fleetRepository.findById(fleet.getId())).thenReturn(Optional.of(fleet));
        ItemCreateDto paracetamol = item("Paracetamol 500 mg", 3.50f, false);
        paracetamol.setQuantity(2);

        PricePreviewResponseDto preview = pricingService.calculatePricePreview(
                request(2f, paracetamol, item("Ibuprofen 400 mg", 4.00f, false)));

        // 2 x 3.50 + 1 x 4.00 (quantity omitted = 1)
        assertThat(preview.getMedicinesTotal()).isEqualTo(11.00f);
    }

    @ParameterizedTest(name = "parcel {0} € -> hospital fee {1} €")
    @CsvSource({
            "1.25, 0.13",  // 0.125 rounds half-up
            "1.24, 0.12",  // 0.124 rounds down
            "1.35, 0.14"   // 0.135 rounds half-up
    })
    @Requirement("TG-14")
    void computeDeliveryCost_roundsEachLineHalfUpToTheCent(float parcelValue, float expectedHospitalFee) {
        DeliveryCost cost = pricingService.computeDeliveryCost(
                fleet, 0f, List.of(Item.builder().name("Medicine").value(parcelValue).build()), false);

        assertThat(cost.getHospitalFeeAmount()).isEqualTo(expectedHospitalFee);
    }

    @Test
    @Requirement("TG-14")
    void computeDeliveryCost_fromOrderItems_fillsEveryLine() {
        List<Item> items = List.of(
                Item.builder().name("Paracetamol 500 mg").value(25f).build(),
                Item.builder().name("Ibuprofen 400 mg").value(15f).build());

        DeliveryCost cost = pricingService.computeDeliveryCost(fleet, 2f, items, false);

        assertThat(cost.getDistanceKm()).isEqualTo(2f);
        assertThat(cost.getAppliedKmRate()).isEqualTo(1.50f);
        assertThat(cost.getParcelItemsTotal()).isEqualTo(40.00f);
        assertThat(cost.getTransportCost()).isEqualTo(3.00f);
        assertThat(cost.getHospitalPercent()).isEqualTo(10f);
        assertThat(cost.getHospitalFeeAmount()).isEqualTo(4.00f);
        assertThat(cost.getPlatformPercent()).isEqualTo(5f);
        assertThat(cost.getPlatformFeeAmount()).isEqualTo(2.15f);
        assertThat(cost.getTotalAmount()).isEqualTo(49.15f);
    }

    @Test
    @Requirement("TG-14")
    void computeDeliveryCost_withDifferentPlatformParcelAndMileageRates_appliesEachToItsBase() {
        Fleet custom = fleetWithPolicies(1.50f, 2.00f, 10f, 10f, 20f);

        DeliveryCost cost = pricingService.computeDeliveryCost(
                custom, 2f, List.of(Item.builder().name("Medicine").value(40f).build()), false);

        // 10 % of 40.00 + 20 % of 3.00 = 4.00 + 0.60
        assertThat(cost.getPlatformFeeAmount()).isEqualTo(4.60f);
        assertThat(cost.getTotalAmount()).isEqualTo(51.60f);
    }

    @Test
    @Requirement("TG-14")
    void preview_whenHospitalDoesNotExist_throwsNotFound() {
        UUID unknown = UUID.randomUUID();
        when(fleetRepository.findById(unknown)).thenReturn(Optional.empty());
        PricePreviewRequestDto request = PricePreviewRequestDto.builder()
                .fleetId(unknown).distanceKm(2f).items(List.of(item("Medicine", 10f, false))).build();

        assertThatThrownBy(() -> pricingService.calculatePricePreview(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Hospital not found");
    }

    @Test
    @Requirement("TG-14")
    void computeDeliveryCost_withoutHospitalPolicy_isRejected() {
        fleet.setInstancePricePolicy(null);

        assertPricingNotConfigured(fleet);
    }

    @Test
    @Requirement("TG-14")
    void computeDeliveryCost_withoutPlatformManager_isRejected() {
        fleet.setPlatformManager(null);

        assertPricingNotConfigured(fleet);
    }

    @Test
    @Requirement("TG-14")
    void computeDeliveryCost_withoutPlatformPolicy_isRejected() {
        fleet.getPlatformManager().setPlatformPricePolicy(null);

        assertPricingNotConfigured(fleet);
    }

    @Test
    @Requirement("TG-14")
    void generateMonthlyReport_returnsAnEmptyReportWhenThereAreNoDeliveredOrders() {
        UUID fleetId = fleet.getId();
        when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(parcelRepository.findByFleetIdAndStatus(fleetId, com.tahelaev.tahelaev.enums.ParcelStatus.DELIVERED))
                .thenReturn(List.of());

        MonthlyRevenueReportDto report = pricingService.generateMonthlyReport(fleetId, 2026, 11);

        assertThat(report.getRobotsUsed()).isZero();
        assertThat(report.getDeliveries()).isZero();
        assertThat(report.getTotalAmount()).isZero();
    }

    private void assertPricingNotConfigured(Fleet target) {
        List<Item> items = List.of(Item.builder().name("Medicine").value(10f).build());

        assertThatThrownBy(() -> pricingService.computeDeliveryCost(target, 1f, items, false))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("Pricing is not configured for this hospital");
    }

    private PricePreviewRequestDto request(float distanceKm, ItemCreateDto... items) {
        return PricePreviewRequestDto.builder()
                .fleetId(fleet.getId())
                .distanceKm(distanceKm)
                .items(List.of(items))
                .build();
    }

    /** Puts the medicine in the catalogue at this price and returns an order line for it. */
    private ItemCreateDto item(String name, float value, boolean tempSensitive) {
        medicines.put(name, TestCatalogues.medicine(name, value, 0.1f, tempSensitive));
        return ItemCreateDto.builder().name(name).build();
    }

    static Fleet fleetWithPolicies(float baseRate, float refrigeratedRate, float hospitalPercent,
                                   float platformParcelPercent, float platformMileagePercent) {
        PlatformManager manager = PlatformManager.builder().name("Platform Admin").build();
        manager.setPlatformPricePolicy(PlatformPricePolicy.builder()
                .robotMonthlyFee(50f)
                .refrigMonthlyFee(70f)
                .parcelPercentFee(platformParcelPercent)
                .mileagePercentFee(platformMileagePercent)
                .platformManager(manager)
                .build());

        Fleet fleet = Fleet.builder().id(UUID.randomUUID()).fleetName("Hospital Alfa").platformManager(manager).build();
        fleet.setInstancePricePolicy(InstancePricePolicy.builder()
                .baseKmFee(baseRate)
                .refrigeratedKmFee(refrigeratedRate)
                .parcelPercentFee(hospitalPercent)
                .fleet(fleet)
                .build());
        return fleet;
    }
}
