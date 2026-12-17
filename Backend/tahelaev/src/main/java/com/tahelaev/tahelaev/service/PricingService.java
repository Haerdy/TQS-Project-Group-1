package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.dto.PlatformFeeUpdateDto;
import com.tahelaev.tahelaev.dto.PlatformPricePolicyDto;
import com.tahelaev.tahelaev.dto.MonthlyRevenueReportDto;
import com.tahelaev.tahelaev.dto.PricePreviewRequestDto;
import com.tahelaev.tahelaev.dto.PricePreviewResponseDto;
import com.tahelaev.tahelaev.geo.RoutePlanner;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.PlatformPricePolicyRepository;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import lombok.RequiredArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.time.LocalDateTime;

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
    private final ParcelRepository parcelRepository;
    private final PlatformPricePolicyRepository platformPricePolicyRepository;
    private final MedicineCatalogue medicineCatalogue;
    private final RoutePlanner routePlanner;

    @Transactional(readOnly = true)
    public PricePreviewResponseDto calculatePricePreview(PricePreviewRequestDto request) {
        Fleet fleet = fleetRepository.findById(request.getFleetId())
                .orElseThrow(() -> new ResourceNotFoundException(HOSPITAL_NOT_FOUND));

        // Prices and cold-chain needs come from the catalogue, never from the request (BR7).
        List<Item> items = medicineCatalogue.toItems(request.getItems());
        boolean needsRefrigeration = items.stream().anyMatch(Item::isTempSensitive);
        // BR7: the distance is measured by the server from the hospital to the geocoded destination.
        float distanceKm = routePlanner.plan(fleet, request.getDeliveryAddress(), request.getDistanceKm()).distanceKm();
        DeliveryCost cost = computeDeliveryCost(fleet, distanceKm, items, needsRefrigeration);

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

    @Transactional(readOnly = true)
    public MonthlyRevenueReportDto generateMonthlyReport(UUID fleetId, int year, int month) {
        Fleet fleet = fleetRepository.findById(fleetId)
                .orElseThrow(() -> new ResourceNotFoundException(HOSPITAL_NOT_FOUND));
        var yearMonth = java.time.YearMonth.of(year, month);
        LocalDateTime from = yearMonth.atDay(1).atStartOfDay();
        LocalDateTime to = yearMonth.plusMonths(1).atDay(1).atStartOfDay();
        List<com.tahelaev.tahelaev.domain.Parcel> delivered = parcelRepository
                .findByFleetIdAndStatus(fleetId, ParcelStatus.DELIVERED).stream()
                .filter(p -> p.getCreatedAt() != null && !p.getCreatedAt().isBefore(from) && p.getCreatedAt().isBefore(to))
                .toList();
        Set<UUID> robots = new HashSet<>();
        BigDecimal robotFees = BigDecimal.ZERO;
        for (var parcel : delivered) {
            if (parcel.getRobot() != null && robots.add(parcel.getRobot().getId())) {
                float fee = parcel.getDeliveryCost() == null ? 0 : parcel.getDeliveryCost().getPlatformRobotMonthlyFee();
                if (fee == 0) {
                    fee = currentRobotFee(fleet, parcel.getRobot() instanceof com.tahelaev.tahelaev.domain.Refrigerated);
                }
                robotFees = robotFees.add(money(decimal(fee)));
            }
        }
        BigDecimal percentageRevenue = delivered.stream()
                .map(p -> p.getDeliveryCost() == null ? BigDecimal.ZERO : money(decimal(p.getDeliveryCost().getPlatformFeeAmount())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return MonthlyRevenueReportDto.builder().fleetId(fleetId).fleetName(fleet.getFleetName())
                .year(year).month(month).robotsUsed(robots.size()).deliveries(delivered.size())
                .robotFees(robotFees.floatValue()).platformPercentageRevenue(percentageRevenue.floatValue())
                .totalAmount(robotFees.add(percentageRevenue).floatValue()).build();
    }

    @Transactional(readOnly = true)
    public List<MonthlyRevenueReportDto> getMonthlyReports(int year, int month) {
        return fleetRepository.findAll().stream().map(f -> generateMonthlyReport(f.getId(), year, month)).toList();
    }

    @Transactional
    public PlatformPricePolicyDto updatePlatformFees(PlatformFeeUpdateDto request) {
        if (request.getPlatformManagerId() == null) {
            throw new BusinessRuleViolationException("Platform manager is required");
        }
        PlatformPricePolicy policy = platformPricePolicyRepository.findByPlatformManagerId(request.getPlatformManagerId())
                .orElseThrow(() -> new ResourceNotFoundException("Platform pricing policy not found"));
        policy.setRobotMonthlyFee(request.getRobotMonthlyFee());
        policy.setRefrigMonthlyFee(request.getRobotMonthlyFee());
        policy.setMileagePercentFee(request.getPlatformPercentage());
        policy.setParcelPercentFee(request.getPlatformPercentage());
        return toDto(platformPricePolicyRepository.save(policy));
    }

    private float currentRobotFee(Fleet fleet, boolean refrigerated) {
        PlatformPricePolicy policy = fleet.getPlatformManager() == null ? null : fleet.getPlatformManager().getPlatformPricePolicy();
        return policy == null ? 0 : refrigerated ? policy.getRefrigMonthlyFee() : policy.getRobotMonthlyFee();
    }

    private static PlatformPricePolicyDto toDto(PlatformPricePolicy p) {
        return PlatformPricePolicyDto.builder().id(p.getId()).robotMonthlyFee(p.getRobotMonthlyFee())
                .refrigMonthlyFee(p.getRefrigMonthlyFee()).mileagePercentFee(p.getMileagePercentFee())
                .parcelPercentFee(p.getParcelPercentFee())
                .platformManagerId(p.getPlatformManager() == null ? null : p.getPlatformManager().getId()).build();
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
                .platformRobotMonthlyFee(needsRefrigeration ? platformPolicy.getRefrigMonthlyFee() : platformPolicy.getRobotMonthlyFee())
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
