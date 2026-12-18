package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Payment;
import com.tahelaev.tahelaev.domain.ParcelStatusChange;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.domain.User;
import com.tahelaev.tahelaev.dto.DeliveryCostDto;
import com.tahelaev.tahelaev.dto.ItemDto;
import com.tahelaev.tahelaev.dto.ParcelCreateRequestDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.dto.ParcelStatusChangeDto;
import com.tahelaev.tahelaev.dto.ParcelStatusUpdateDto;
import com.tahelaev.tahelaev.dto.PaymentDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.PaymentStatus;
import com.tahelaev.tahelaev.event.OrderCreatedEvent;
import com.tahelaev.tahelaev.event.ParcelStatusChangedEvent;
import com.tahelaev.tahelaev.event.RobotReleasedEvent;
import com.tahelaev.tahelaev.geo.RoutePlanner;
import com.tahelaev.tahelaev.payment.PaymentGateway;
import com.tahelaev.tahelaev.payment.PaymentReceipt;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.exception.ForbiddenOperationException;
import com.tahelaev.tahelaev.exception.InvalidStateException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ParcelService {

    static final String REFRIGERATION_UNAVAILABLE = "Refrigerated delivery is not available right now";
    static final String TOO_HEAVY = "This order is too heavy for a single robot";
    static final String WEIGHT_NOT_POSITIVE = "Order weight must be greater than zero";
    static final String END_USER_NOT_FOUND = "End user not found";
    static final String HOSPITAL_NOT_FOUND = "Hospital not found";
    static final String ORDER_NOT_FOUND = "Order not found";
    static final String ROLE_CANNOT_VIEW_ORDERS = "Only End Users and System Admins can view orders";
    static final String ALREADY_PICKED_UP = "Already picked up \u2014 contact the hospital";
    static final String ALREADY_DELIVERED = "Order already delivered";
    static final String CANNOT_CANCEL = "This order can no longer be cancelled";
    static final String USE_CANCEL = "Use the cancel action to cancel an order";

    /** Status changes made by dispatch, robots and admins; cancelling has its own rules (BR5). */
    private static final Map<ParcelStatus, Set<ParcelStatus>> ALLOWED_TRANSITIONS = Map.of(
            ParcelStatus.CREATED, EnumSet.of(ParcelStatus.ASSIGNED),
            ParcelStatus.ASSIGNED, EnumSet.of(ParcelStatus.IN_TRANSIT, ParcelStatus.CREATED, ParcelStatus.FAILED),
            ParcelStatus.IN_TRANSIT, EnumSet.of(ParcelStatus.DELIVERED, ParcelStatus.FAILED),
            ParcelStatus.FAILED, EnumSet.of(ParcelStatus.RETURNED));

    private static final SecureRandom RANDOM = new SecureRandom();
    /** BR8: below this battery a freed robot charges before taking another order. */
    static final float LOW_BATTERY_THRESHOLD = 20f;

    private final ParcelRepository parcelRepository;
    private final EndUserRepository endUserRepository;
    private final FleetRepository fleetRepository;
    private final RobotRepository robotRepository;
    private final UserRepository userRepository;
    private final PricingService pricingService;
    private final MedicineCatalogue medicineCatalogue;
    private final RoutePlanner routePlanner;
    private final ApplicationEventPublisher eventPublisher;
    private final PaymentGateway paymentGateway;

    /**
     * Creates an order (US06) after checking BR3 (weight) and BR4 (refrigeration),
     * and freezes its itemized price (US07, BR7). The frozen total is then charged to the card through the
     * payment gateway; a declined card means no order is created and nothing is dispatched.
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

        // Prices, weights and cold-chain needs come from the catalogue, never from the request (BR3, BR4, BR7).
        List<Item> items = medicineCatalogue.toItems(request.getItems());
        float totalWeight = (float) items.stream().mapToDouble(item -> item.getWeight() * item.getQuantity()).sum();
        boolean needsRefrigeration = items.stream().anyMatch(Item::isTempSensitive);

        checkRobotsCanCarry(fleet, totalWeight, needsRefrigeration);

        // BR7: the route, and so the transport price, is measured by the server, not taken from the client.
        RoutePlanner.Route route = routePlanner.plan(fleet, request.getDeliveryAddress(), request.getDistanceKm());

        DeliveryCost deliveryCost = pricingService.computeDeliveryCost(
                fleet, route.distanceKm(), items, needsRefrigeration);
        // Charged last, once every rule has passed, so a refused order never takes the patient's money.
        PaymentReceipt receipt = paymentGateway.charge(deliveryCost.getTotalAmount(), request.getPayment().toCard());
        // The order must not keep money it never got: if it is not committed, the charge is refunded.
        boolean refundedOnRollback = refundIfNotCommitted(receipt.reference());
        try {
            LocalDateTime createdAt = LocalDateTime.now();
            Parcel parcel = Parcel.builder()
                    .trackingCode(newTrackingCode())
                    .pickupCode(newPickupCode())
                    // Jackson builds the DTO through its constructor, so @Builder.Default does not apply.
                    .size(request.getSize() == null ? Size.M : request.getSize())
                    .weight(totalWeight)
                    .needsRefrigeration(needsRefrigeration)
                    // The hospital decides where its robots collect orders, never the client.
                    .pickupAddress(fleet.effectivePickupAddress())
                    .pickupLocation(route.pickup())
                    .deliveryLocation(route.destination())
                    .deliveryAddress(request.getDeliveryAddress())
                    .pickupDeadline(request.getPickupDeadline())
                    .isUrgent(request.isUrgent())
                    .status(ParcelStatus.CREATED)
                    .createdAt(createdAt)
                    .endUser(endUser)
                    .fleet(fleet)
                    .deliveryCost(deliveryCost)
                    .payment(Payment.builder()
                            .reference(receipt.reference())
                            .status(PaymentStatus.PAID)
                            .cardLast4(receipt.cardLast4())
                            .amount(receipt.amount())
                            .paidAt(receipt.paidAt())
                            .build())
                    .build();
            items.forEach(item -> item.setParcel(parcel));
            parcel.getItems().addAll(items);
            recordStatus(parcel, ParcelStatus.CREATED, createdAt);

            Parcel saved = parcelRepository.save(parcel);
            // US09: try to assign a robot right away; the response then shows ASSIGNED and the robot.
            eventPublisher.publishEvent(new OrderCreatedEvent(saved));
            return toDto(saved);
        } catch (RuntimeException failure) {
            if (!refundedOnRollback) {
                compensate(receipt.reference());
            }
            throw failure;
        }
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

    /**
     * BR5: an order can be cancelled only before pickup. Cancelling an assigned order frees its robot,
     * and the order's payment is refunded in full.
     */
    @Transactional
    public ParcelDto cancelParcel(Long parcelId, UUID callerId) {
        Parcel parcel = findVisibleParcel(parcelId, callerId);
        switch (parcel.getStatus()) {
            case CREATED -> {
                // Nothing reserved yet.
            }
            case ASSIGNED -> releaseRobot(parcel);
            case IN_TRANSIT -> throw new InvalidStateException(ALREADY_PICKED_UP);
            case DELIVERED -> throw new InvalidStateException(ALREADY_DELIVERED);
            default -> throw new InvalidStateException(CANNOT_CANCEL);
        }
        changeStatus(parcel, ParcelStatus.CANCELLED);
        refund(parcel);
        // The freed robot is offered to the next waiting order (RobotReleasedEvent, BR11).
        return toDto(parcelRepository.save(parcel));
    }

    /** Status updates from dispatch, robots and admins; only the steps in ALLOWED_TRANSITIONS are accepted. */
    @Transactional
    public ParcelDto updateStatus(Long parcelId, ParcelStatusUpdateDto request) {
        Parcel parcel = parcelRepository.findById(parcelId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND));
        ParcelStatus target = request.getStatus();
        if (target == ParcelStatus.CANCELLED) {
            throw new InvalidStateException(USE_CANCEL);
        }
        if (!ALLOWED_TRANSITIONS.getOrDefault(parcel.getStatus(), Set.of()).contains(target)) {
            throw new InvalidStateException(
                    "An order cannot go from " + parcel.getStatus() + " to " + target);
        }
        ParcelStatus previous = parcel.getStatus();
        changeStatus(parcel, target);
        if (target == ParcelStatus.DELIVERED || target == ParcelStatus.RETURNED) {
            // The trip is over: the robot is free again, but the order keeps it for history and revenue (US12).
            finishTrip(parcel);
        } else if (previous == ParcelStatus.ASSIGNED && target == ParcelStatus.CREATED) {
            // Back in the queue: the reserved robot is no longer this order's.
            releaseRobot(parcel);
        }
        return toDto(parcelRepository.save(parcel));
    }

    @Transactional(readOnly = true)
    public ParcelDto getParcelById(Long parcelId) {
        return parcelRepository.findById(parcelId)
                .map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND));
    }

    /** Order page (US08): only the End User who placed it, or a System Admin of its hospital, may see it. */
    @Transactional(readOnly = true)
    public ParcelDto getParcelForUser(Long parcelId, UUID callerId) {
        return toDto(findVisibleParcel(parcelId, callerId));
    }

    /**
     * BR10: someone else's order, or another hospital's, answers 404 so its existence is not revealed;
     * a role that never sees orders answers 403.
     */
    Parcel findVisibleParcel(Long parcelId, UUID callerId) {
        Parcel parcel = parcelRepository.findById(parcelId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND));
        User caller = userRepository.findById(callerId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND));
        boolean visible;
        if (caller instanceof EndUser) {
            visible = parcel.getEndUser() != null && parcel.getEndUser().getId().equals(caller.getId());
        } else if (caller instanceof SystemAdmin admin) {
            visible = admin.getFleet() != null && parcel.getFleet() != null
                    && admin.getFleet().getId().equals(parcel.getFleet().getId());
        } else {
            throw new ForbiddenOperationException(ROLE_CANNOT_VIEW_ORDERS);
        }
        if (!visible) {
            throw new ResourceNotFoundException(ORDER_NOT_FOUND);
        }
        return parcel;
    }

    @Transactional(readOnly = true)
    public ParcelDto getParcelByTrackingCode(String trackingCode) {
        return parcelRepository.findByTrackingCode(trackingCode)
                .map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND));
    }

    /** BR10: tracking an unrelated order answers 404 so its existence is not revealed. */
    @Transactional(readOnly = true)
    public ParcelDto getParcelByTrackingCodeForUser(String trackingCode, UUID callerId) {
        Parcel parcel = parcelRepository.findByTrackingCode(trackingCode)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND));
        User caller = userRepository.findById(callerId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND));
        boolean visible;
        if (caller instanceof EndUser) {
            visible = parcel.getEndUser() != null && parcel.getEndUser().getId().equals(caller.getId());
        } else if (caller instanceof SystemAdmin admin) {
            visible = admin.getFleet() != null && parcel.getFleet() != null
                    && admin.getFleet().getId().equals(parcel.getFleet().getId());
        } else {
            throw new ForbiddenOperationException(ROLE_CANNOT_VIEW_ORDERS);
        }
        if (!visible) throw new ResourceNotFoundException(ORDER_NOT_FOUND);
        return toDto(parcel);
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

    /**
     * Refunds the charge if the transaction creating its order does not commit: a failed save, a failed
     * dispatch in the same transaction or a failed commit all roll the order back, but not the charge.
     *
     * @return false when there is no transaction to watch, so the caller must refund on failure itself
     */
    private boolean refundIfNotCommitted(String reference) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return false;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_UNKNOWN) {
                    // The commit may have gone through after all: the refund below could leave a saved order unpaid.
                    log.error("Order commit outcome unknown for payment {}: refunding it, reconcile the order with the "
                            + "provider", reference);
                }
                if (status != STATUS_COMMITTED) {
                    compensate(reference);
                }
            }
        });
        return true;
    }

    /** Compensating refund for a charge whose order was not created. */
    private void compensate(String reference) {
        try {
            paymentGateway.refund(reference);
            log.warn("Order not created: payment {} refunded", reference);
        } catch (RuntimeException refundFailure) {
            log.error("Order not created and payment {} could not be refunded: reconcile it with the provider",
                    reference, refundFailure);
        }
    }

    /**
     * Refunds before the cancellation is saved. If the save then fails, the order is still PAID and the
     * patient can cancel again: refunds are idempotent per reference, so the retry returns the same refund
     * instead of paying out twice.
     */
    private void refund(Parcel parcel) {
        Payment payment = parcel.getPayment();
        if (payment == null || payment.getStatus() != PaymentStatus.PAID) {
            return;
        }
        String reference = payment.getReference();
        payment.setRefundedAt(paymentGateway.refund(reference));
        payment.setStatus(PaymentStatus.REFUNDED);
        logIfRefundNotSaved(parcel.getTrackingCode(), reference);
    }

    /**
     * The refund above has already happened at the provider. If the cancellation then rolls back, the order
     * stays PAID; a retried cancellation gets the same refund back, but if nobody retries (say a robot picks the
     * order up first) only this log shows the mismatch.
     */
    private static void logIfRefundNotSaved(String trackingCode, String reference) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    log.error("Payment {} refunded but the cancellation of order {} was not saved: it is still PAID, "
                            + "reconcile it with the provider", reference, trackingCode);
                }
            }
        });
    }

    private static PaymentDto toDto(Payment payment) {
        if (payment == null || payment.getReference() == null) {
            return null;
        }
        return PaymentDto.builder()
                .reference(payment.getReference())
                .status(payment.getStatus())
                .cardLast4(payment.getCardLast4())
                .amount(payment.getAmount())
                .paidAt(payment.getPaidAt())
                .refundedAt(payment.getRefundedAt())
                .build();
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
                .statusMessage(parcel.getStatus() == ParcelStatus.CREATED && parcel.getRobot() == null
                        ? "Waiting for a robot"
                        : null)
                .createdAt(parcel.getCreatedAt())
                .pickupDeadline(parcel.getPickupDeadline())
                .pickupAddress(parcel.getPickupAddress())
                .isUrgent(parcel.isUrgent())
                .failureReason(parcel.getFailureReason())
                .deliveryCost(toDto(parcel.getDeliveryCost()))
                .payment(toDto(parcel.getPayment()))
                .endUserId(parcel.getEndUser() == null ? null : parcel.getEndUser().getId())
                .robotId(parcel.getRobot() == null ? null : parcel.getRobot().getId())
                .fleetId(parcel.getFleet() == null ? null : parcel.getFleet().getId())
                .items(parcel.getItems() == null
                        ? List.of()
                        : parcel.getItems().stream().map(ParcelService::toDto).toList())
                .statusHistory(parcel.getStatusHistory().stream()
                        .map(change -> new ParcelStatusChangeDto(change.getStatus(), change.getChangedAt()))
                        .toList())
                .build();
    }

    /**
     * Frees the robot that carried an order that is now delivered or returned. A robot below the BR8
     * battery threshold goes to charge instead of taking the next order.
     */
    private void finishTrip(Parcel parcel) {
        Robot robot = parcel.getRobot();
        if (robot == null) {
            return;
        }
        Parcel carried = robot.getCurrentParcel();
        if (carried != null && !carried.getId().equals(parcel.getId())) {
            return; // Already working on another order.
        }
        robot.setCurrentParcel(null);
        robot.setCurWeight(0f);
        boolean lowBattery = robot.getBattery() != null && robot.getBattery() < LOW_BATTERY_THRESHOLD;
        robot.setStatus(lowBattery ? RobotStatus.CHARGING : RobotStatus.IDLE);
        robotRepository.save(robot);
        if (!lowBattery && robot.getFleet() != null) {
            eventPublisher.publishEvent(new RobotReleasedEvent(robot.getFleet().getId()));
        }
    }

    private void releaseRobot(Parcel parcel) {
        Robot robot = parcel.getRobot();
        if (robot == null) {
            return;
        }
        robot.setCurrentParcel(null);
        robot.setCurWeight(0f);
        robot.setStatus(RobotStatus.IDLE);
        robotRepository.save(robot);
        parcel.setRobot(null);
        if (robot.getFleet() != null) eventPublisher.publishEvent(new RobotReleasedEvent(robot.getFleet().getId()));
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
                .platformRobotMonthlyFee(cost.getPlatformRobotMonthlyFee())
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
