package com.tahelaev.tahelaev.service;

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.anyString;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.tahelaev.tahelaev.enums.PaymentStatus;
import com.tahelaev.tahelaev.payment.PaymentDeclinedException;
import com.tahelaev.tahelaev.PaymentFixture;
import com.tahelaev.tahelaev.payment.PaymentGateway;
import com.tahelaev.tahelaev.payment.SandboxPaymentGateway;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import com.tahelaev.tahelaev.geo.RoutePlanner;
import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Medicine;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.ItemCreateDto;
import com.tahelaev.tahelaev.dto.ParcelCreateRequestDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.event.OrderCreatedEvent;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParcelServiceUS06Test {

    @Mock
    private ParcelRepository parcelRepository;
    @Mock
    private EndUserRepository endUserRepository;
    @Mock
    private FleetRepository fleetRepository;
    @Mock
    private RobotRepository robotRepository;
    @Mock
    private PricingService pricingService;

    private final Map<String, Medicine> medicines = new HashMap<>();

    @Spy
    private MedicineCatalogue medicineCatalogue = TestCatalogues.backedBy(medicines);

    @Mock
    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    /** Geocoding off: the route distance comes from the request, as in the other tests. */
    @Spy
    private RoutePlanner routePlanner = RoutePlanner.withoutGeocoding();

    @Spy
    private PaymentGateway paymentGateway = new SandboxPaymentGateway(
            Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC));

    @InjectMocks
    private ParcelService parcelService;

    private Fleet fleet;
    private EndUser endUser;

    @BeforeEach
    void setUp() {
        fleet = Fleet.builder().id(UUID.randomUUID()).fleetName("Hospital Alfa").pickupAddress("Main Pharmacy").build();
        endUser = EndUser.builder().id(UUID.randomUUID()).name("Ana").fleet(fleet).build();
        lenient().when(endUserRepository.findById(endUser.getId())).thenReturn(Optional.of(endUser));
        lenient().when(fleetRepository.findById(fleet.getId())).thenReturn(Optional.of(fleet));
        lenient().when(pricingService.computeDeliveryCost(any(), anyFloat(), anyList(), anyBoolean()))
                .thenReturn(DeliveryCost.builder().totalAmount(49.15f).build());
        lenient().when(parcelRepository.save(any(Parcel.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    @Requirement("TG-13")
    void createParcel_withSeveralMedicines_isSavedAsCreatedWithTotalWeightAndFrozenPrice() {
        activeRobots(standard(10f));
        ItemCreateDto paracetamol = item("Paracetamol 500 mg", 0.1f, false);
        paracetamol.setQuantity(2);

        ParcelDto order = parcelService.createParcel(request(paracetamol, item("Ibuprofen 400 mg", 0.1f, false)));

        assertThat(order.getStatus()).isEqualTo(ParcelStatus.CREATED);
        assertThat(order.getWeight()).isEqualTo(0.3f);
        assertThat(order.isNeedsRefrigeration()).isFalse();
        assertThat(order.getItems()).hasSize(2);
        assertThat(order.getDeliveryCost().getTotalAmount()).isEqualTo(49.15f);
        assertThat(order.getTrackingCode()).isNotBlank();
        assertThat(order.getPickupCode()).hasSize(6);
    }

    @Test
    @Requirement("TG-13")
    void createParcel_isPickedUpAtTheHospitalsPickupPoint() {
        activeRobots(standard(10f));

        ParcelDto order = parcelService.createParcel(request(item("Paracetamol 500 mg", 0.1f, false)));

        assertThat(order.getPickupAddress()).isEqualTo("Main Pharmacy");
    }

    @Test
    @Requirement("TG-13")
    void createParcel_asksForAutomaticDispatchAndUsesTheHospitalsPickupCoordinates() {
        fleet.setPickupLocation(new com.tahelaev.tahelaev.domain.Location(40.634, -8.656));
        activeRobots(standard(10f));

        ParcelDto order = parcelService.createParcel(request(item("Paracetamol 500 mg", 0.1f, false)));

        ArgumentCaptor<Object> events = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, atLeastOnce()).publishEvent(events.capture());
        assertThat(events.getAllValues()).anySatisfy(event -> {
            assertThat(event).isInstanceOf(OrderCreatedEvent.class);
            Parcel created = ((OrderCreatedEvent) event).parcel();
            assertThat(created.getPickupLocation().getLatitude()).isEqualTo(40.634);
            assertThat(created.getPickupLocation().getLongitude()).isEqualTo(-8.656);
        });
        assertThat(order.getStatus()).isEqualTo(ParcelStatus.CREATED);
    }

    @Test
    @Requirement("TG-13")
    void createParcel_forHospitalWithoutPickupPoint_fallsBackToHospitalName() {
        fleet.setPickupAddress(null);
        activeRobots(standard(10f));

        ParcelDto order = parcelService.createParcel(request(item("Paracetamol 500 mg", 0.1f, false)));

        assertThat(order.getPickupAddress()).isEqualTo("Hospital Alfa");
    }

    @Test
    @Requirement("TG-13")
    void createParcel_withTempSensitiveItemAndNoRefrigeratedRobot_isRejected() {
        activeRobots(standard(10f));

        assertThatThrownBy(() -> parcelService.createParcel(request(item("Insulin pen", 0.1f, true))))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("Refrigerated delivery is not available right now");
        verify(parcelRepository, never()).save(any());
    }

    @ParameterizedTest(name = "{0} kg")
    @ValueSource(floats = {10.1f, 0f})
    @Requirement("TG-13")
    void createParcel_whenWeightDoesNotFitAnyRobot_isRejected(float weight) {
        lenient().when(robotRepository.findByFleetIdAndLifecycle(fleet.getId(), RobotLifecycle.ACTIVE))
                .thenReturn(List.of(standard(10f)));

        assertThatThrownBy(() -> parcelService.createParcel(request(item("Box", weight, false))))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage(weight > 0
                        ? "This order is too heavy for a single robot"
                        : "Order weight must be greater than zero");
    }

    @Test
    @Requirement("TG-13")
    void createParcel_atMaximumWeightOnARefrigeratedRobot_isCreated() {
        activeRobots(standard(20f), refrigerated(10f));

        ParcelDto order = parcelService.createParcel(request(item("Insulin pen", 10.0f, true)));

        assertThat(order.getWeight()).isEqualTo(10.0f);
        assertThat(order.isNeedsRefrigeration()).isTrue();
    }

    @Test
    @Requirement("TG-13")
    void createParcel_forAnotherHospital_returnsNotFound() {
        Fleet otherFleet = Fleet.builder().id(UUID.randomUUID()).fleetName("Hospital Beta").build();
        when(fleetRepository.findById(otherFleet.getId())).thenReturn(Optional.of(otherFleet));
        ParcelCreateRequestDto request = request(item("Paracetamol 500 mg", 0.1f, false));
        request.setFleetId(otherFleet.getId());

        assertThatThrownBy(() -> parcelService.createParcel(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Hospital not found");
    }

    @Test
    @Requirement("TG-13")
    void getParcelById_whenOrderDoesNotExist_returnsNotFound() {
        when(parcelRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> parcelService.getParcelById(404L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Order not found");
    }

    @Test
    @Requirement("TG-13")
    void orderLists_showTheUrgentTagToTheEndUserAndTheSystemAdmin() {
        Parcel urgent = Parcel.builder().id(1L).isUrgent(true).fleet(fleet).endUser(endUser).build();
        when(parcelRepository.findByEndUserIdOrderByCreatedAtDesc(endUser.getId())).thenReturn(List.of(urgent));
        when(parcelRepository.findByFleetIdOrderByCreatedAtDesc(fleet.getId())).thenReturn(List.of(urgent));

        assertThat(parcelService.getParcelsByEndUser(endUser.getId())).singleElement()
                .satisfies(order -> assertThat(order.isUrgent()).isTrue());
        assertThat(parcelService.getParcelsByFleet(fleet.getId())).singleElement()
                .satisfies(order -> assertThat(order.isUrgent()).isTrue());
    }

    @Requirement("TG-525")
    @Test
    void createParcel_chargesTheFrozenTotalToTheCardAndKeepsOnlyItsLastFourDigits() {
        activeRobots(standard(10f));

        ParcelDto order = parcelService.createParcel(request(item("Paracetamol 500 mg", 0.1f, false)));

        assertThat(order.getPayment().getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(order.getPayment().getAmount()).isEqualTo(49.15f);
        assertThat(order.getPayment().getCardLast4()).isEqualTo("4242");
        assertThat(order.getPayment().getReference()).startsWith("sbx_");
        assertThat(order.getPayment().getRefundedAt()).isNull();
    }

    @Requirement("TG-525")
    @Test
    void createParcel_withADeclinedCard_createsNoOrderAndDispatchesNothing() {
        activeRobots(standard(10f));
        ParcelCreateRequestDto request = request(item("Paracetamol 500 mg", 0.1f, false));
        request.getPayment().setCardNumber(SandboxPaymentGateway.DECLINED_CARD);

        assertThatThrownBy(() -> parcelService.createParcel(request))
                .isInstanceOf(PaymentDeclinedException.class)
                .hasMessage("Payment declined: the card was refused");
        verify(parcelRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Requirement("TG-525")
    @Test
    void createParcel_refusedByABusinessRule_neverChargesTheCard() {
        activeRobots(standard(0.05f));

        assertThatThrownBy(() -> parcelService.createParcel(request(item("Paracetamol 500 mg", 0.1f, false))))
                .isInstanceOf(BusinessRuleViolationException.class);
        verify(paymentGateway, never()).charge(anyFloat(), any());
    }

    @Test
    @Requirement("TG-525")
    void createParcel_whenSavingFailsAfterTheCharge_refundsItAndRethrows() {
        activeRobots(standard(10f));
        RuntimeException saveFailure = new IllegalStateException("database down");
        when(parcelRepository.save(any(Parcel.class))).thenThrow(saveFailure);

        assertThatThrownBy(() -> parcelService.createParcel(request(item("Paracetamol 500 mg", 0.1f, false))))
                .isSameAs(saveFailure);
        ArgumentCaptor<String> refunded = ArgumentCaptor.forClass(String.class);
        verify(paymentGateway).refund(refunded.capture());
        assertThat(refunded.getValue()).startsWith("sbx_");
    }

    @Test
    @Requirement("TG-525")
    void createParcel_whenTheCompensatingRefundAlsoFails_stillReportsTheOriginalFailure() {
        activeRobots(standard(10f));
        RuntimeException saveFailure = new IllegalStateException("database down");
        when(parcelRepository.save(any(Parcel.class))).thenThrow(saveFailure);
        doThrow(new IllegalStateException("gateway down")).when(paymentGateway).refund(anyString());

        assertThatThrownBy(() -> parcelService.createParcel(request(item("Paracetamol 500 mg", 0.1f, false))))
                .isSameAs(saveFailure);
    }

    @ParameterizedTest(name = "transaction status {0} -> refunded: {1}")
    @CsvSource({"0, false", "1, true", "2, true"})
    @Requirement("TG-525")
    void createParcel_inATransaction_refundsTheChargeOnlyIfTheOrderIsNotCommitted(int status, boolean refunded) {
        activeRobots(standard(10f));
        TransactionSynchronizationManager.initSynchronization();
        try {
            parcelService.createParcel(request(item("Paracetamol 500 mg", 0.1f, false)));
            // Nothing is refunded while the transaction is still open.
            verify(paymentGateway, never()).refund(anyString());

            TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCompletion(status));

            verify(paymentGateway, times(refunded ? 1 : 0)).refund(anyString());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private void activeRobots(Robot... robots) {
        when(robotRepository.findByFleetIdAndLifecycle(fleet.getId(), RobotLifecycle.ACTIVE))
                .thenReturn(List.of(robots));
    }

    private ParcelCreateRequestDto request(ItemCreateDto... items) {
        return ParcelCreateRequestDto.builder()
                .endUserId(endUser.getId())
                .fleetId(fleet.getId())
                .deliveryAddress("Rua das Flores 10, Aveiro")
                .distanceKm(2f)
                .items(List.of(items))
                .payment(PaymentFixture.approved())
                .build();
    }

    /** Puts the medicine in the catalogue with this weight and returns an order line for it. */
    private ItemCreateDto item(String name, float weight, boolean tempSensitive) {
        medicines.put(name, TestCatalogues.medicine(name, 3.50f, weight, tempSensitive));
        return ItemCreateDto.builder().name(name).build();
    }

    private static Robot standard(float maxWeight) {
        return Standard.builder().name("R-S").maxWeight(maxWeight).lifecycle(RobotLifecycle.ACTIVE).build();
    }

    private static Robot refrigerated(float maxWeight) {
        return Refrigerated.builder().name("R-F").maxWeight(maxWeight).lifecycle(RobotLifecycle.ACTIVE).build();
    }
}
