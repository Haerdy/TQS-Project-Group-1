package com.tahelaev.tahelaev;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.ItemCreateDto;
import com.tahelaev.tahelaev.dto.ParcelCreateRequestDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.dto.SimulationStartRequestDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.MedicineRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.service.ParcelService;
import com.tahelaev.tahelaev.service.SimulationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The whole order flow with the real services: confirming an order dispatches a robot (US09), and the
 * simulation drives it to the pharmacy and then to the destination until the order is delivered and the
 * robot is free again (US05, US08).
 */
@SpringBootTest
@Transactional
class SimulatedDeliveryIntegrationTest {

    @Autowired private PlatformManagerRepository platformManagerRepository;
    @Autowired private FleetRepository fleetRepository;
    @Autowired private EndUserRepository endUserRepository;
    @Autowired private RobotRepository robotRepository;
    @Autowired private ParcelRepository parcelRepository;
    @Autowired private MedicineRepository medicineRepository;
    @Autowired private ParcelService parcelService;
    @Autowired private SimulationService simulationService;

    @AfterEach
    void stopSimulation() {
        simulationService.reset(42L, 0.0);
    }

    @Test
    @Requirement("TG-16")
    void aConfirmedOrderIsDispatchedPickedUpAndDelivered() {
        String suffix = UUID.randomUUID().toString();
        PlatformManager manager = PlatformManager.builder()
                .name("Platform Admin").email("platform-" + suffix + "@test").password("secret").build();
        manager.setPlatformPricePolicy(PlatformPricePolicy.builder()
                .robotMonthlyFee(50f).refrigMonthlyFee(70f).parcelPercentFee(5f).mileagePercentFee(5f)
                .platformManager(manager).build());
        manager = platformManagerRepository.save(manager);

        // The pharmacy is ~0.2 km north of the robot's dock.
        Fleet newFleet = Fleet.builder().fleetName("Hospital Delivery " + suffix).platformManager(manager)
                .pickupAddress("Main Pharmacy").pickupLocation(new Location(40.6402, -8.6600)).build();
        newFleet.setInstancePricePolicy(InstancePricePolicy.builder()
                .baseKmFee(1.50f).refrigeratedKmFee(2.00f).parcelPercentFee(10f).fleet(newFleet).build());
        Fleet fleet = fleetRepository.save(newFleet);
        EndUser patient = endUserRepository.save(EndUser.builder()
                .name("Patient").email("patient-" + suffix + "@test").password("secret").fleet(fleet).build());
        Robot robot = robotRepository.save(Standard.builder()
                .name("R-SIM-" + suffix).maxWeight(10f).maxSpeedKm(6f).cargoSpaceLiters(20.0).battery(100f)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE).fleet(fleet)
                .location(new Location(40.6384, -8.6600)).build());
        CatalogueFixture.put(medicineRepository, "Paracetamol " + suffix, 3.5, 0.1, false);

        ParcelDto order = parcelService.createParcel(ParcelCreateRequestDto.builder()
                .endUserId(patient.getId()).fleetId(fleet.getId())
                .deliveryAddress("Rua das Flores 10, Aveiro").distanceKm(0.5f)
                .items(List.of(ItemCreateDto.builder().name("Paracetamol " + suffix).build()))
                .payment(PaymentFixture.approved())
                .build());

        assertThat(order.getStatus()).isEqualTo(ParcelStatus.ASSIGNED);
        assertThat(order.getRobotId()).isEqualTo(robot.getId());

        simulationService.start(SimulationStartRequestDto.builder().seed(42L).malfunctionProbabilityPerTick(0.0).build());
        simulationService.tick(); // reaches the pharmacy
        Parcel pickedUp = parcelRepository.findById(order.getId()).orElseThrow();
        assertThat(pickedUp.getStatus()).isEqualTo(ParcelStatus.IN_TRANSIT);

        simulationService.advanceTicks(2); // 0.5 km to the destination
        Parcel delivered = parcelRepository.findById(order.getId()).orElseThrow();
        Robot freed = robotRepository.findById(robot.getId()).orElseThrow();

        assertThat(delivered.getStatus()).isEqualTo(ParcelStatus.DELIVERED);
        assertThat(delivered.getStatusHistory()).extracting("status").containsExactly(
                ParcelStatus.CREATED, ParcelStatus.ASSIGNED, ParcelStatus.IN_TRANSIT, ParcelStatus.DELIVERED);
        assertThat(delivered.getRobot()).isSameAs(freed);
        assertThat(freed.getStatus()).isEqualTo(RobotStatus.IDLE);
        assertThat(freed.getCurrentParcel()).isNull();
    }
}
