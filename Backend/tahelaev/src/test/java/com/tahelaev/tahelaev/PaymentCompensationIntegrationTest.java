package com.tahelaev.tahelaev;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.ItemCreateDto;
import com.tahelaev.tahelaev.dto.ParcelCreateRequestDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.enums.PaymentStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.payment.PaymentGateway;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.MedicineRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.service.DispatchService;
import com.tahelaev.tahelaev.service.ParcelService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

/**
 * Payment sandbox (TG-525): what happens to the money when the order's transaction does not commit. Not
 * @Transactional, so the order's own transaction really commits or rolls back, as in production.
 */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class PaymentCompensationIntegrationTest {

    @Autowired private PlatformManagerRepository platformManagerRepository;
    @Autowired private FleetRepository fleetRepository;
    @Autowired private EndUserRepository endUserRepository;
    @Autowired private RobotRepository robotRepository;
    @Autowired private MedicineRepository medicineRepository;
    @Autowired private ParcelService parcelService;

    @MockitoSpyBean private ParcelRepository parcelRepository;
    @MockitoSpyBean private PaymentGateway paymentGateway;
    @MockitoSpyBean private DispatchService dispatchService;

    @Test
    @Requirement("TG-525")
    void aChargeIsRefundedWhenItsOrderIsRolledBack() {
        ParcelCreateRequestDto request = orderInANewHospital(true);
        // The order is saved and charged, then dispatch fails in the same transaction, which rolls back.
        doThrow(new IllegalStateException("dispatch failed")).when(dispatchService).dispatchOrder(any(Parcel.class));

        assertThatThrownBy(() -> parcelService.createParcel(request)).hasMessage("dispatch failed");

        assertThat(parcelRepository.findByEndUserIdOrderByCreatedAtDesc(request.getEndUserId())).isEmpty();
        ArgumentCaptor<String> refunded = ArgumentCaptor.forClass(String.class);
        verify(paymentGateway).refund(refunded.capture());
        assertThat(refunded.getValue()).startsWith("sbx_");
    }

    /**
     * The refund happens at the provider before the cancellation is saved. If saving fails, the order is still
     * PAID in the database, so the mismatch is logged for reconciliation.
     */
    @Test
    @Requirement("TG-525")
    void aRefundWhoseCancellationIsRolledBackIsLoggedForReconciliation(CapturedOutput output) {
        ParcelCreateRequestDto request = orderInANewHospital(false);
        ParcelDto order = parcelService.createParcel(request);
        doThrow(new IllegalStateException("save failed")).when(parcelRepository).save(any(Parcel.class));

        assertThatThrownBy(() -> parcelService.cancelParcel(order.getId(), request.getEndUserId()))
                .hasMessage("save failed");

        verify(paymentGateway).refund(order.getPayment().getReference());
        Parcel stored = parcelRepository.findById(order.getId()).orElseThrow();
        assertThat(stored.getPayment().getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(output).contains("Payment " + order.getPayment().getReference()
                + " refunded but the cancellation of order " + order.getTrackingCode() + " was not saved");
    }

    /** A patient of a hospital of their own; with a free robot the order is dispatched straight away. */
    private ParcelCreateRequestDto orderInANewHospital(boolean freeRobot) {
        String suffix = UUID.randomUUID().toString();
        PlatformManager manager = PlatformManager.builder()
                .name("Platform Admin").email("platform-" + suffix + "@test").password("secret").build();
        manager.setPlatformPricePolicy(PlatformPricePolicy.builder()
                .robotMonthlyFee(50f).refrigMonthlyFee(70f).parcelPercentFee(5f).mileagePercentFee(5f)
                .platformManager(manager).build());
        manager = platformManagerRepository.save(manager);
        Fleet newFleet = Fleet.builder().fleetName("Hospital Rollback " + suffix).platformManager(manager).build();
        newFleet.setInstancePricePolicy(InstancePricePolicy.builder()
                .baseKmFee(1.50f).refrigeratedKmFee(2.00f).parcelPercentFee(10f).fleet(newFleet).build());
        Fleet fleet = fleetRepository.save(newFleet);
        EndUser patient = endUserRepository.save(EndUser.builder()
                .name("Patient").email("patient-" + suffix + "@test").password("secret").fleet(fleet).build());
        // Without a free robot the robot is still ACTIVE, so the order passes BR3/BR4, but OFFLINE, so automatic
        // dispatch (US09) leaves it CREATED.
        robotRepository.save(Standard.builder()
                .name("R-" + suffix).maxWeight(10f).maxSpeedKm(6f).cargoSpaceLiters(20.0).battery(100f)
                .lifecycle(RobotLifecycle.ACTIVE).status(freeRobot ? RobotStatus.IDLE : RobotStatus.OFFLINE)
                .fleet(fleet).build());
        CatalogueFixture.put(medicineRepository, "Paracetamol " + suffix, 3.5, 0.1, false);
        return ParcelCreateRequestDto.builder()
                .endUserId(patient.getId()).fleetId(fleet.getId())
                .deliveryAddress("Rua das Flores 10, Aveiro").distanceKm(0.5f)
                .items(List.of(ItemCreateDto.builder().name("Paracetamol " + suffix).build()))
                .payment(PaymentFixture.approved())
                .build();
    }
}
