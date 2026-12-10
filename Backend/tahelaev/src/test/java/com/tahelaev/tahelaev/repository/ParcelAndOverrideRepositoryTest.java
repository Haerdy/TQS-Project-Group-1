package com.tahelaev.tahelaev.repository;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.DispatchOverrideLog;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest
class ParcelAndOverrideRepositoryTest {

    @Autowired
    private FleetRepository fleetRepository; //

    @Autowired
    private SystemAdminRepository systemAdminRepository;

    @Autowired
    private RobotRepository robotRepository;

    @Autowired
    private ParcelRepository parcelRepository;

    @Autowired
    private DispatchOverrideLogRepository dispatchOverrideLogRepository;

    @Test
    @Requirement("TG-17")
    void findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc_ordersUrgentFirstThenOldest() {
        Fleet fleet = fleetRepository.save(Fleet.builder().fleetName("Hospital Alfa").build());

        Parcel o1 = parcelRepository.save(Parcel.builder()
                .trackingCode("O-1")
                .pickupCode("1111")
                .size(Size.S)
                .weight(1.0f)
                .deliveryAddress("Ward 1")
                .pickupAddress("Pharmacy")
                .status(ParcelStatus.CREATED)
                .isUrgent(false)
                .createdAt(LocalDateTime.of(2026, 12, 1, 10, 0))
                .fleet(fleet)
                .build());

        Parcel o2 = parcelRepository.save(Parcel.builder()
                .trackingCode("O-2")
                .pickupCode("2222")
                .size(Size.S)
                .weight(1.0f)
                .deliveryAddress("Ward 2")
                .pickupAddress("Pharmacy")
                .status(ParcelStatus.CREATED)
                .isUrgent(true)
                .createdAt(LocalDateTime.of(2026, 12, 1, 10, 5))
                .fleet(fleet)
                .build());

        Parcel o3 = parcelRepository.save(Parcel.builder()
                .trackingCode("O-3")
                .pickupCode("3333")
                .size(Size.S)
                .weight(1.0f)
                .deliveryAddress("Ward 3")
                .pickupAddress("Pharmacy")
                .status(ParcelStatus.CREATED)
                .isUrgent(false)
                .createdAt(LocalDateTime.of(2026, 12, 1, 10, 2))
                .fleet(fleet)
                .build());

        List<Parcel> ordered = parcelRepository.findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc(
                fleet.getId(), ParcelStatus.CREATED);

        assertEquals(List.of("O-2", "O-1", "O-3"), ordered.stream().map(Parcel::getTrackingCode).toList());

        o3.setUrgent(true);
        parcelRepository.save(o3);

        List<Parcel> reordered = parcelRepository.findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc(
                fleet.getId(), ParcelStatus.CREATED);
        assertEquals(List.of("O-3", "O-2", "O-1"), reordered.stream().map(Parcel::getTrackingCode).toList());
        assertEquals(o1.getCreatedAt(), LocalDateTime.of(2026, 12, 1, 10, 0));
    }

    @Test
    @Requirement("TG-17")
    void dispatchOverrideLogRepository_persistsAndQueriesByParcelId() {
        SystemAdmin admin = systemAdminRepository.save(SystemAdmin.builder()
                .name("Admin Alfa")
                .email("admin-repo@alfa.test")
                .password("pw")
                .build());
        Fleet fleet = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Alfa Repo")
                .systemAdmin(admin)
                .build());

        Standard r1 = robotRepository.save(Standard.builder()
                .name("R-01")
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(85.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(40.0)
                .fleet(fleet)
                .build());
        Standard r2 = robotRepository.save(Standard.builder()
                .name("R-02")
                .status(RobotStatus.EN_ROUTE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(95.0f)
                .maxSpeedKm(20.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(40.0)
                .fleet(fleet)
                .build());

        Parcel parcel = parcelRepository.save(Parcel.builder()
                .trackingCode("O-100")
                .pickupCode("4120")
                .size(Size.M)
                .weight(2.0f)
                .deliveryAddress("Ward 3")
                .pickupAddress("Pharmacy")
                .status(ParcelStatus.ASSIGNED)
                .robot(r2)
                .fleet(fleet)
                .build());

        dispatchOverrideLogRepository.save(DispatchOverrideLog.builder()
                .parcel(parcel)
                .previousRobot(r1)
                .newRobot(r2)
                .performedBy(admin)
                .note("R-01 blocked in corridor")
                .createdAt(LocalDateTime.now())
                .build());

        List<DispatchOverrideLog> logs = dispatchOverrideLogRepository.findByParcelIdOrderByCreatedAtDesc(parcel.getId());
        assertEquals(1, logs.size());
        assertEquals("R-01 blocked in corridor", logs.get(0).getNote());
        assertEquals(admin.getId(), logs.get(0).getPerformedBy().getId());
    }
}
