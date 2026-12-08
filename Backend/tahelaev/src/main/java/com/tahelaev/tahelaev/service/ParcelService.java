package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.ParcelStatusChange;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.dto.DeliveryCostDto;
import com.tahelaev.tahelaev.dto.ItemCreateDto;
import com.tahelaev.tahelaev.dto.ItemDto;
import com.tahelaev.tahelaev.dto.ParcelCreateRequestDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.dto.ParcelStatusChangeDto;
import com.tahelaev.tahelaev.dto.ParcelStatusUpdateDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.event.ParcelStatusChangedEvent;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import lombok.RequiredArgsConstructor;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ParcelService {

    static final String REFRIGERATION_UNAVAILABLE = "Refrigerated delivery is not available right now";
    static final String TOO_HEAVY = "This order is too heavy for a single robot";
    static final String WEIGHT_NOT_POSITIVE = "Order weight must be greater than zero";
    static final String END_USER_NOT_FOUND = "End user not found";
    static final String HOSPITAL_NOT_FOUND = "Hospital not found";
    static final String ORDER_NOT_FOUND = "Order not found";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ParcelRepository parcelRepository;
    private final EndUserRepository endUserRepository;
    private final FleetRepository fleetRepository;
    private final RobotRepository robotRepository;
    private final PricingService pricingService;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Creates an order (US06) after checking BR3 (weight) and BR4 (refrigeration),
     * and freezes its itemized price (US07, BR7).
     */
    @Transactional
    public ParcelDto createParcel(ParcelCreateRequestDto request) {
        EndUser endUser = endUserRepository.findById(request.getEndUserId())
                .orElseThrow(() -> new ResourceNotFoundException(END_USER_NOT_FOUND));
        Fleet fleet = fleetRepository.findById(request.getFleetId())
                .orElseThrow(() -> new ResourceNotFoundException(HOSPITAL_NOT_FOUND));
        // BR10: an End User can only order from their own hospital.
        if (endUser.getFleet() == null || !endUser.getFleet().getId().equals(fleet.getId())) {
            throw new ResourceNotFoundException(HOSPITAL_NOT_FOUND);
        }

        List<Item> items = request.getItems().stream().map(this::toItem).toList();
        float totalWeight = (float) items.stream().mapToDouble(item -> item.getWeight() * item.getQuantity()).sum();
        boolean needsRefrigeration = items.stream().anyMatch(Item::isTempSensitive);

        checkRobotsCanCarry(fleet, totalWeight, needsRefrigeration);

        LocalDateTime createdAt = LocalDateTime.now();
        Parcel parcel = Parcel.builder()
                .trackingCode(newTrackingCode())
                .pickupCode(newPickupCode())
                // Jackson builds the DTO through its constructor, so @Builder.Default does not apply.
                .size(request.getSize() == null ? Size.M : request.getSize())
                .weight(totalWeight)
                .needsRefrigeration(needsRefrigeration)
                .pickupAddress(request.getPickupAddress())
                .deliveryAddress(request.getDeliveryAddress())
                .pickupDeadline(request.getPickupDeadline())
                .isUrgent(request.isUrgent())
                .status(ParcelStatus.CREATED)
                .createdAt(createdAt)
                .endUser(endUser)
                .fleet(fleet)
                .deliveryCost(pricingService.computeDeliveryCost(
                        fleet, request.getDistanceKm(), items, needsRefrigeration))
                .build();
        items.forEach(item -> item.setParcel(parcel));
        parcel.getItems().addAll(items);
        recordStatus(parcel, ParcelStatus.CREATED, createdAt);

        return toDto(parcelRepository.save(parcel));
    }

    /**
     * The single entry point for status changes (US08): updates the order, appends the change to its
     * history and notifies open order pages. Dispatch, reassignment and recall must use it too,
     * because SLO4 and SLO7 are measured from this history.
     */
    @Transactional
    public void changeStatus(Parcel parcel, ParcelStatus newStatus) {
        LocalDateTime changedAt = LocalDateTime.now();
        parcel.setStatus(newStatus);
        recordStatus(parcel, newStatus, changedAt);
        eventPublisher.publishEvent(new ParcelStatusChangedEvent(parcel.getId(), newStatus, changedAt));
    }

    public ParcelDto cancelParcel(Long parcelId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public ParcelDto updateStatus(Long parcelId, ParcelStatusUpdateDto request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Transactional(readOnly = true)
    public ParcelDto getParcelById(Long parcelId) {
        return parcelRepository.findById(parcelId)
                .map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public ParcelDto getParcelByTrackingCode(String trackingCode) {
        return parcelRepository.findByTrackingCode(trackingCode)
                .map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND));
    }

    /** System Admin's order list, newest first; urgent orders keep their flag (US06). */
    @Transactional(readOnly = true)
    public List<ParcelDto> getParcelsByFleet(UUID fleetId) {
        return parcelRepository.findByFleetIdOrderByCreatedAtDesc(fleetId).stream().map(this::toDto).toList();
    }

    /** End User's order list, newest first. */
    @Transactional(readOnly = true)
    public List<ParcelDto> getParcelsByEndUser(UUID endUserId) {
        return parcelRepository.findByEndUserIdOrderByCreatedAtDesc(endUserId).stream().map(this::toDto).toList();
    }

    public ParcelDto toDto(Parcel parcel) {
        return ParcelDto.builder()
                .id(parcel.getId())
                .trackingCode(parcel.getTrackingCode())
                .pickupCode(parcel.getPickupCode())
                .size(parcel.getSize())
                .weight(parcel.getWeight())
                .needsRefrigeration(parcel.isNeedsRefrigeration())
                .storageTemperature(parcel.getStorageTemperature())
                .deliveryAddress(parcel.getDeliveryAddress())
                .status(parcel.getStatus())
                .createdAt(parcel.getCreatedAt())
                .pickupDeadline(parcel.getPickupDeadline())
                .pickupAddress(parcel.getPickupAddress())
                .isUrgent(parcel.isUrgent())
                .deliveryCost(toDto(parcel.getDeliveryCost()))
                .endUserId(parcel.getEndUser() == null ? null : parcel.getEndUser().getId())
                .robotId(parcel.getRobot() == null ? null : parcel.getRobot().getId())
                .fleetId(parcel.getFleet() == null ? null : parcel.getFleet().getId())
                .items(parcel.getItems().stream().map(ParcelService::toDto).toList())
                .statusHistory(parcel.getStatusHistory().stream()
                        .map(change -> new ParcelStatusChangeDto(change.getStatus(), change.getChangedAt()))
                        .toList())
                .build();
    }

    private static void recordStatus(Parcel parcel, ParcelStatus status, LocalDateTime changedAt) {
        parcel.getStatusHistory().add(ParcelStatusChange.builder()
                .parcel(parcel)
                .status(status)
                .changedAt(changedAt)
                .build());
    }

    /** BR4 first (a refrigerated robot must exist), then BR3 (the order must fit the largest suitable robot). */
    private void checkRobotsCanCarry(Fleet fleet, float totalWeight, boolean needsRefrigeration) {
        if (totalWeight <= 0) {
            throw new BusinessRuleViolationException(WEIGHT_NOT_POSITIVE);
        }
        List<Robot> suitable = robotRepository.findByFleetIdAndLifecycle(fleet.getId(), RobotLifecycle.ACTIVE)
                .stream()
                .filter(robot -> !needsRefrigeration || robot instanceof Refrigerated)
                .toList();
        if (needsRefrigeration && suitable.isEmpty()) {
            throw new BusinessRuleViolationException(REFRIGERATION_UNAVAILABLE);
        }
        double largestCapacity = suitable.stream().mapToDouble(Robot::getMaxWeight).max().orElse(0);
        if (totalWeight > largestCapacity) {
            throw new BusinessRuleViolationException(TOO_HEAVY);
        }
    }

    private Item toItem(ItemCreateDto dto) {
        return Item.builder()
                .name(dto.getName())
                .value(dto.getValue())
                .iva(dto.getIva())
                .weight(dto.getWeight())
                .quantity(dto.getQuantity() == null ? 1 : dto.getQuantity())
                .isTempSensitive(dto.isTempSensitive())
                .temp(dto.getTemp())
                .build();
    }

    private static ItemDto toDto(Item item) {
        return ItemDto.builder()
                .id(item.getId())
                .name(item.getName())
                .value(item.getValue())
                .iva(item.getIva())
                .weight(item.getWeight())
                .quantity(item.getQuantity())
                .isTempSensitive(item.isTempSensitive())
                .temp(item.getTemp())
                .build();
    }

    private static DeliveryCostDto toDto(DeliveryCost cost) {
        if (cost == null) {
            return null;
        }
        return DeliveryCostDto.builder()
                .distanceKm(cost.getDistanceKm())
                .appliedKmRate(cost.getAppliedKmRate())
                .parcelItemsTotal(cost.getParcelItemsTotal())
                .transportCost(cost.getTransportCost())
                .hospitalPercent(cost.getHospitalPercent())
                .hospitalFeeAmount(cost.getHospitalFeeAmount())
                .platformPercent(cost.getPlatformPercent())
                .platformFeeAmount(cost.getPlatformFeeAmount())
                .totalAmount(cost.getTotalAmount())
                .build();
    }

    private static String newTrackingCode() {
        return "TL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private static String newPickupCode() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }
}
