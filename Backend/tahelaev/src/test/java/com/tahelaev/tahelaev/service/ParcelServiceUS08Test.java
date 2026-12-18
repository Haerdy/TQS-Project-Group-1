package com.tahelaev.tahelaev.service;

import java.time.LocalDateTime;
import org.junit.jupiter.params.provider.EnumSource;
import com.tahelaev.tahelaev.enums.PaymentStatus;
import com.tahelaev.tahelaev.dto.PaymentDto;
import com.tahelaev.tahelaev.domain.Payment;
import com.tahelaev.tahelaev.payment.PaymentGateway;
import org.mockito.Spy;
import com.tahelaev.tahelaev.geo.RoutePlanner;
import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.domain.User;
import com.tahelaev.tahelaev.dto.ParcelStatusChangeDto;
import com.tahelaev.tahelaev.dto.ParcelStatusUpdateDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.event.ParcelStatusChangedEvent;
import com.tahelaev.tahelaev.event.RobotReleasedEvent;
import com.tahelaev.tahelaev.exception.ForbiddenOperationException;
import com.tahelaev.tahelaev.exception.InvalidStateException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParcelServiceUS08Test {

    @Mock
    private ParcelRepository parcelRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private RobotRepository robotRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private PaymentGateway paymentGateway;

    /** Geocoding off: the route distance comes from the request, as in the other tests. */
    @Spy
    private RoutePlanner routePlanner = RoutePlanner.withoutGeocoding();

    @InjectMocks
    private ParcelService parcelService;

    private Fleet fleet;
    private EndUser owner;
    private Parcel parcel;

    @BeforeEach
    void setUp() {
        fleet = Fleet.builder().id(UUID.randomUUID()).fleetName("Hospital Alfa").build();
        owner = EndUser.builder().id(UUID.randomUUID()).name("Ana").fleet(fleet).build();
        parcel = Parcel.builder().id(7L).status(ParcelStatus.CREATED).fleet(fleet).endUser(owner).build();
        lenient().when(parcelRepository.save(any(Parcel.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    @Requirement("TG-15")
    void changeStatus_recordsEveryStepWithItsTimestampAndNotifiesOpenPages() {
        parcelService.changeStatus(parcel, ParcelStatus.ASSIGNED);
        parcelService.changeStatus(parcel, ParcelStatus.IN_TRANSIT);
        parcelService.changeStatus(parcel, ParcelStatus.DELIVERED);

        List<ParcelStatusChangeDto> history = parcelService.toDto(parcel).getStatusHistory();
        assertThat(history).extracting(ParcelStatusChangeDto::getStatus)
                .containsExactly(ParcelStatus.ASSIGNED, ParcelStatus.IN_TRANSIT, ParcelStatus.DELIVERED);
        assertThat(history).extracting(ParcelStatusChangeDto::getChangedAt).isSorted().doesNotContainNull();
        assertThat(parcel.getStatus()).isEqualTo(ParcelStatus.DELIVERED);

        ArgumentCaptor<ParcelStatusChangedEvent> events = ArgumentCaptor.forClass(ParcelStatusChangedEvent.class);
        verify(eventPublisher, times(3)).publishEvent(events.capture());
        assertThat(events.getValue().parcelId()).isEqualTo(7L);
        assertThat(events.getValue().status()).isEqualTo(ParcelStatus.DELIVERED);
        assertThat(events.getValue().changedAt()).isEqualTo(history.get(2).getChangedAt());
    }

    @Test
    @Requirement("TG-15")
    void getParcelForUser_showsTheOrderToItsOwnerAndToTheSystemAdminOfItsHospital() {
        SystemAdmin admin = SystemAdmin.builder().id(UUID.randomUUID()).fleet(fleet).build();
        whenLookingUp(owner);
        whenLookingUp(admin);

        assertThat(parcelService.getParcelForUser(7L, owner.getId()).getId()).isEqualTo(7L);
        assertThat(parcelService.getParcelForUser(7L, admin.getId()).getId()).isEqualTo(7L);
    }

    @Test
    @Requirement("TG-15")
    void getParcelForUser_hidesTheOrderFromAnotherEndUserOfTheSameHospital() {
        EndUser neighbour = EndUser.builder().id(UUID.randomUUID()).name("Rui").fleet(fleet).build();
        whenLookingUp(neighbour);

        assertThatThrownBy(() -> parcelService.getParcelForUser(7L, neighbour.getId()))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Order not found");
    }

    @Test
    @Requirement("TG-15")
    void getParcelForUser_hidesTheOrderFromTheSystemAdminOfAnotherHospital() {
        Fleet otherFleet = Fleet.builder().id(UUID.randomUUID()).fleetName("Hospital Beta").build();
        SystemAdmin otherAdmin = SystemAdmin.builder().id(UUID.randomUUID()).fleet(otherFleet).build();
        whenLookingUp(otherAdmin);

        assertThatThrownBy(() -> parcelService.getParcelForUser(7L, otherAdmin.getId()))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Order not found");
    }

    @Test
    @Requirement("TG-15")
    void getParcelForUser_refusesThePlatformManagerRole() {
        PlatformManager manager = PlatformManager.builder().id(UUID.randomUUID()).build();
        whenLookingUp(manager);

        assertThatThrownBy(() -> parcelService.getParcelForUser(7L, manager.getId()))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    @Requirement("TG-15")
    void getParcelByTrackingCodeForUser_allowsTheOwningEndUserAndMatchingHospitalAdmin() {
        parcel.setTrackingCode("TL-OWNER");
        SystemAdmin admin = SystemAdmin.builder().id(UUID.randomUUID()).fleet(fleet).build();
        when(parcelRepository.findByTrackingCode("TL-OWNER")).thenReturn(Optional.of(parcel));
        when(userRepository.findById(owner.getId())).thenReturn(Optional.of(owner));
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));

        assertThat(parcelService.getParcelByTrackingCodeForUser("TL-OWNER", owner.getId()).getId()).isEqualTo(7L);
        assertThat(parcelService.getParcelByTrackingCodeForUser("TL-OWNER", admin.getId()).getId()).isEqualTo(7L);
    }

    @Test
    @Requirement("TG-15")
    void getParcelByTrackingCodeForUser_hidesUnrelatedOrUnassignedOrdersFromEndUsers() {
        EndUser neighbour = EndUser.builder().id(UUID.randomUUID()).name("Rui").fleet(fleet).build();
        Parcel unassigned = Parcel.builder().id(8L).trackingCode("TL-UNASSIGNED").fleet(fleet).build();
        when(parcelRepository.findByTrackingCode("TL-OTHER")).thenReturn(Optional.of(parcel));
        when(parcelRepository.findByTrackingCode("TL-UNASSIGNED")).thenReturn(Optional.of(unassigned));
        when(userRepository.findById(neighbour.getId())).thenReturn(Optional.of(neighbour));
        when(userRepository.findById(owner.getId())).thenReturn(Optional.of(owner));

        assertThatThrownBy(() -> parcelService.getParcelByTrackingCodeForUser("TL-OTHER", neighbour.getId()))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Order not found");
        assertThatThrownBy(() -> parcelService.getParcelByTrackingCodeForUser("TL-UNASSIGNED", owner.getId()))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Order not found");
    }

    @Test
    @Requirement("TG-15")
    void getParcelByTrackingCodeForUser_hidesOrdersWhenAdminOrParcelHasNoMatchingFleet() {
        Fleet otherFleet = Fleet.builder().id(UUID.randomUUID()).fleetName("Hospital Beta").build();
        SystemAdmin otherAdmin = SystemAdmin.builder().id(UUID.randomUUID()).fleet(otherFleet).build();
        SystemAdmin unassignedAdmin = SystemAdmin.builder().id(UUID.randomUUID()).build();
        Parcel unassigned = Parcel.builder().id(8L).trackingCode("TL-NO-FLEET").endUser(owner).build();
        when(parcelRepository.findByTrackingCode("TL-MISMATCH")).thenReturn(Optional.of(parcel));
        when(parcelRepository.findByTrackingCode("TL-NO-FLEET")).thenReturn(Optional.of(unassigned));
        when(userRepository.findById(otherAdmin.getId())).thenReturn(Optional.of(otherAdmin));
        when(userRepository.findById(unassignedAdmin.getId())).thenReturn(Optional.of(unassignedAdmin));

        assertThatThrownBy(() -> parcelService.getParcelByTrackingCodeForUser("TL-MISMATCH", otherAdmin.getId()))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Order not found");
        assertThatThrownBy(() -> parcelService.getParcelByTrackingCodeForUser("TL-NO-FLEET", otherAdmin.getId()))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Order not found");
        assertThatThrownBy(() -> parcelService.getParcelByTrackingCodeForUser("TL-MISMATCH", unassignedAdmin.getId()))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Order not found");
    }

    @Test
    @Requirement("TG-15")
    void getParcelByTrackingCodeForUser_returnsNotFoundForMissingParcelOrCallerAndForbidsOtherRoles() {
        PlatformManager manager = PlatformManager.builder().id(UUID.randomUUID()).build();
        when(parcelRepository.findByTrackingCode("TL-MISSING")).thenReturn(Optional.empty());
        when(parcelRepository.findByTrackingCode("TL-EXISTS")).thenReturn(Optional.of(parcel));
        when(userRepository.findById(manager.getId())).thenReturn(Optional.of(manager));

        assertThatThrownBy(() -> parcelService.getParcelByTrackingCodeForUser("TL-MISSING", manager.getId()))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Order not found");
        UUID missingCallerId = UUID.randomUUID();
        when(userRepository.findById(missingCallerId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> parcelService.getParcelByTrackingCodeForUser("TL-EXISTS", missingCallerId))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Order not found");
        assertThatThrownBy(() -> parcelService.getParcelByTrackingCodeForUser("TL-EXISTS", manager.getId()))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
            "CREATED    | ",
            "ASSIGNED   | ",
            "IN_TRANSIT | Already picked up — contact the hospital",
            "DELIVERED  | Order already delivered",
            "CANCELLED  | This order can no longer be cancelled",
            "FAILED     | This order can no longer be cancelled",
            "RETURNED   | This order can no longer be cancelled"
    })
    @Requirement("TG-15")
    void cancelParcel_isOnlyAllowedBeforePickup(ParcelStatus status, String refusal) {
        parcel.setStatus(status);
        whenLookingUp(owner);

        if (refusal == null) {
            assertThat(parcelService.cancelParcel(7L, owner.getId()).getStatus()).isEqualTo(ParcelStatus.CANCELLED);
        } else {
            assertThatThrownBy(() -> parcelService.cancelParcel(7L, owner.getId()))
                    .isInstanceOf(InvalidStateException.class)
                    .hasMessage(refusal);
            assertThat(parcel.getStatus()).isEqualTo(status);
            verify(parcelRepository, never()).save(any());
        }
    }

    @Test
    @Requirement("TG-15")
    void cancelParcel_whenAssigned_makesTheRobotAvailableAgain() {
        Robot robot = Standard.builder().id(UUID.randomUUID()).name("R-01").maxWeight(10f)
                .status(RobotStatus.EN_ROUTE).curWeight(0.3f).currentParcel(parcel).fleet(fleet).build();
        parcel.setStatus(ParcelStatus.ASSIGNED);
        parcel.setRobot(robot);
        whenLookingUp(owner);

        parcelService.cancelParcel(7L, owner.getId());

        assertThat(robot.getStatus()).isEqualTo(RobotStatus.IDLE);
        assertThat(robot.getCurrentParcel()).isNull();
        assertThat(robot.getCurWeight()).isZero();
        assertThat(parcel.getRobot()).isNull();
        verify(robotRepository).save(robot);
        // BR11: the freed robot is offered to the hospital's next waiting order.
        verify(eventPublisher).publishEvent(new RobotReleasedEvent(fleet.getId()));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"IN_TRANSIT, DELIVERED", "FAILED, RETURNED"})
    @Requirement("TG-15")
    void updateStatus_whenTheTripIsOver_freesTheRobotButKeepsItOnTheOrder(ParcelStatus from, ParcelStatus to) {
        Robot robot = carrying(80f);
        parcel.setStatus(from);
        when(parcelRepository.findById(7L)).thenReturn(Optional.of(parcel));

        parcelService.updateStatus(7L, new ParcelStatusUpdateDto(to));

        assertThat(robot.getStatus()).isEqualTo(RobotStatus.IDLE);
        assertThat(robot.getCurrentParcel()).isNull();
        assertThat(robot.getCurWeight()).isZero();
        assertThat(parcel.getRobot()).isSameAs(robot);
        verify(robotRepository).save(robot);
        verify(eventPublisher).publishEvent(new RobotReleasedEvent(fleet.getId()));
    }

    @Test
    @Requirement("TG-15")
    void updateStatus_deliveredWithLowBattery_sendsTheRobotToCharge() {
        Robot robot = carrying(15f);
        parcel.setStatus(ParcelStatus.IN_TRANSIT);
        when(parcelRepository.findById(7L)).thenReturn(Optional.of(parcel));

        parcelService.updateStatus(7L, new ParcelStatusUpdateDto(ParcelStatus.DELIVERED));

        assertThat(robot.getStatus()).isEqualTo(RobotStatus.CHARGING);
        assertThat(robot.getCurrentParcel()).isNull();
        verify(eventPublisher, never()).publishEvent(any(RobotReleasedEvent.class));
    }

    @Test
    @Requirement("TG-15")
    void updateStatus_deliveredWhileTheRobotAlreadyCarriesAnotherOrder_leavesTheRobotAlone() {
        Robot robot = carrying(80f);
        Parcel next = Parcel.builder().id(8L).build();
        robot.setCurrentParcel(next);
        parcel.setStatus(ParcelStatus.IN_TRANSIT);
        when(parcelRepository.findById(7L)).thenReturn(Optional.of(parcel));

        parcelService.updateStatus(7L, new ParcelStatusUpdateDto(ParcelStatus.DELIVERED));

        assertThat(robot.getStatus()).isEqualTo(RobotStatus.EN_ROUTE);
        assertThat(robot.getCurrentParcel()).isSameAs(next);
        verify(robotRepository, never()).save(robot);
    }

    @Test
    @Requirement("TG-15")
    void updateStatus_backToTheQueue_releasesTheReservedRobot() {
        Robot robot = carrying(80f);
        parcel.setStatus(ParcelStatus.ASSIGNED);
        when(parcelRepository.findById(7L)).thenReturn(Optional.of(parcel));

        parcelService.updateStatus(7L, new ParcelStatusUpdateDto(ParcelStatus.CREATED));

        assertThat(robot.getStatus()).isEqualTo(RobotStatus.IDLE);
        assertThat(parcel.getRobot()).isNull();
    }

    @Test
    @Requirement("TG-15")
    void updateStatus_toInTransit_keepsTheRobotBusy() {
        Robot robot = carrying(80f);
        parcel.setStatus(ParcelStatus.ASSIGNED);
        when(parcelRepository.findById(7L)).thenReturn(Optional.of(parcel));

        parcelService.updateStatus(7L, new ParcelStatusUpdateDto(ParcelStatus.IN_TRANSIT));

        assertThat(robot.getStatus()).isEqualTo(RobotStatus.EN_ROUTE);
        assertThat(robot.getCurrentParcel()).isSameAs(parcel);
    }

    @Test
    @Requirement("TG-15")
    void updateStatus_deliveredWithoutARobot_isStillAccepted() {
        parcel.setStatus(ParcelStatus.IN_TRANSIT);
        when(parcelRepository.findById(7L)).thenReturn(Optional.of(parcel));

        assertThat(parcelService.updateStatus(7L, new ParcelStatusUpdateDto(ParcelStatus.DELIVERED)).getStatus())
                .isEqualTo(ParcelStatus.DELIVERED);
        verify(robotRepository, never()).save(any());
    }

    private Robot carrying(float battery) {
        Robot robot = Standard.builder().id(UUID.randomUUID()).name("R-01").maxWeight(10f).battery(battery)
                .status(RobotStatus.EN_ROUTE).curWeight(0.3f).currentParcel(parcel).fleet(fleet).build();
        parcel.setRobot(robot);
        return robot;
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"CREATED, IN_TRANSIT", "DELIVERED, CREATED", "CREATED, CANCELLED"})
    @Requirement("TG-15")
    void updateStatus_refusesStepsOutsideTheOrderFlow(ParcelStatus from, ParcelStatus to) {
        parcel.setStatus(from);
        when(parcelRepository.findById(7L)).thenReturn(Optional.of(parcel));

        assertThatThrownBy(() -> parcelService.updateStatus(7L, new ParcelStatusUpdateDto(to)))
                .isInstanceOf(InvalidStateException.class);
        assertThat(parcel.getStatus()).isEqualTo(from);
    }

    @Requirement("TG-525")
    @ParameterizedTest
    @EnumSource(value = ParcelStatus.class, names = {"CREATED", "ASSIGNED"})
    void cancelParcel_refundsThePaymentInFull(ParcelStatus status) {
        LocalDateTime refundedAt = LocalDateTime.of(2026, 12, 17, 11, 0);
        parcel.setStatus(status);
        parcel.setPayment(paid());
        whenLookingUp(owner);
        when(paymentGateway.refund("sbx_1")).thenReturn(refundedAt);

        PaymentDto payment = parcelService.cancelParcel(7L, owner.getId()).getPayment();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.getRefundedAt()).isEqualTo(refundedAt);
        assertThat(payment.getAmount()).isEqualTo(12.5f);
    }

    @Requirement("TG-525")
    @Test
    void cancelParcel_afterPickup_keepsThePayment() {
        parcel.setStatus(ParcelStatus.IN_TRANSIT);
        parcel.setPayment(paid());
        whenLookingUp(owner);

        assertThatThrownBy(() -> parcelService.cancelParcel(7L, owner.getId())).isInstanceOf(InvalidStateException.class);
        assertThat(parcel.getPayment().getStatus()).isEqualTo(PaymentStatus.PAID);
        verify(paymentGateway, never()).refund(any());
    }

    @Requirement("TG-525")
    @Test
    void cancelParcel_ofAnOrderWithoutPayment_refundsNothing() {
        whenLookingUp(owner);

        assertThat(parcelService.cancelParcel(7L, owner.getId()).getPayment()).isNull();
        verify(paymentGateway, never()).refund(any());
    }

    private static Payment paid() {
        return Payment.builder().reference("sbx_1").status(PaymentStatus.PAID).cardLast4("4242").amount(12.5f)
                .paidAt(LocalDateTime.of(2026, 12, 17, 10, 0)).build();
    }

    private void whenLookingUp(User caller) {
        when(parcelRepository.findById(7L)).thenReturn(Optional.of(parcel));
        when(userRepository.findById(caller.getId())).thenReturn(Optional.of(caller));
    }
}
