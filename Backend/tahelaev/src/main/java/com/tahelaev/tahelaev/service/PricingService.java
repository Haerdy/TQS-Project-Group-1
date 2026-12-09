package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.dto.ItemCreateDto;
import com.tahelaev.tahelaev.dto.MonthlyRevenueReportDto;
import com.tahelaev.tahelaev.dto.PricePreviewRequestDto;
import com.tahelaev.tahelaev.dto.PricePreviewResponseDto;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import lombok.RequiredArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes delivery prices following BR7:
 * TOTAL = P + d*r + i*P + p*(P + d*r), each line rounded half-up to the cent.
 */
@Service
@RequiredArgsConstructor
public class PricingService {

    static final String PRICING_NOT_CONFIGURED = "Pricing is not configured for this hospital";
    static final String HOSPITAL_NOT_FOUND = "Hospital not found";

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final FleetRepository fleetRepository;

    @Transactional(readOnly = true)
    public PricePreviewResponseDto calculatePricePreview(PricePreviewRequestDto request) {
        Fleet fleet = fleetRepository.findById(request.getFleetId())
                .orElseThrow(() -> new ResourceNotFoundException(HOSPITAL_NOT_FOUND));

        boolean needsRefrigeration = request.getItems().stream().anyMatch(ItemCreateDto::isTempSensitive);
        BigDecimal parcelValue = request.getItems().stream()
                .map(item -> lineValue(item.getValue(), item.getQuantity() == null ? 1 : item.getQuantity()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        DeliveryCost cost = compute(fleet, request.getDistanceKm(), parcelValue, needsRefrigeration);

        return PricePreviewResponseDto.builder()
                .medicinesTotal(cost.getParcelItemsTotal())
                .distanceKm(cost.getDistanceKm())
                .transportCost(cost.getTransportCost())
                .appliedKmRate(cost.getAppliedKmRate())
                .requiresRefrigeration(needsRefrigeration)
                .hospitalFee(cost.getHospitalFeeAmount())
                .platformFee(cost.getPlatformFeeAmount())
                .total(cost.getTotalAmount())
                .build();
    }

    public DeliveryCost computeDeliveryCost(Fleet fleet, float distanceKm, List<Item> items, boolean needsRefrigeration) {
        BigDecimal parcelValue = items.stream()
                .map(item -> lineValue(item.getValue(), item.getQuantity()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return compute(fleet, distanceKm, parcelValue, needsRefrigeration);
    }

    public MonthlyRevenueReportDto generateMonthlyReport(UUID fleetId, int year, int month) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    private DeliveryCost compute(Fleet fleet, float distanceKm, BigDecimal parcelValue, boolean needsRefrigeration) {
        InstancePricePolicy hospitalPolicy = fleet.getInstancePricePolicy();
        PlatformPricePolicy platformPolicy = fleet.getPlatformManager() == null
                ? null
                : fleet.getPlatformManager().getPlatformPricePolicy();
        if (hospitalPolicy == null || platformPolicy == null) {
            throw new BusinessRuleViolationException(PRICING_NOT_CONFIGURED);
        }

        BigDecimal p = money(parcelValue);
        BigDecimal distance = decimal(distanceKm);
        BigDecimal rate = decimal(needsRefrigeration
                ? hospitalPolicy.getRefrigeratedKmFee()
                : hospitalPolicy.getBaseKmFee());
        BigDecimal hospitalPercent = decimal(hospitalPolicy.getParcelPercentFee());
        BigDecimal platformParcelPercent = decimal(platformPolicy.getParcelPercentFee());
        BigDecimal platformMileagePercent = decimal(platformPolicy.getMileagePercentFee());

        BigDecimal transport = money(distance.multiply(rate));
        BigDecimal hospitalFee = money(percentOf(p, hospitalPercent));
        BigDecimal platformFee = money(percentOf(p, platformParcelPercent)
                .add(percentOf(transport, platformMileagePercent)));
        BigDecimal total = p.add(transport).add(hospitalFee).add(platformFee);

        return DeliveryCost.builder()
                .distanceKm(distanceKm)
                .appliedKmRate(rate.floatValue())
                .parcelItemsTotal(p.floatValue())
                .transportCost(transport.floatValue())
                .hospitalPercent(hospitalPercent.floatValue())
                .hospitalFeeAmount(hospitalFee.floatValue())
                .platformPercent(platformParcelPercent.floatValue())
                .platformFeeAmount(platformFee.floatValue())
                .totalAmount(total.floatValue())
                .build();
    }

    private static BigDecimal lineValue(float unitValue, int quantity) {
        return decimal(unitValue).multiply(BigDecimal.valueOf(quantity));
    }

    private static BigDecimal percentOf(BigDecimal amount, BigDecimal percent) {
        return amount.multiply(percent).divide(HUNDRED);
    }

    private static BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    /** Converts via the float's shortest decimal form, so 0.1f becomes exactly 0.1. */
    private static BigDecimal decimal(float value) {
        return new BigDecimal(Float.toString(value));
    }
}
