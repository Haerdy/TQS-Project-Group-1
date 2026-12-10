package com.tahelaev.tahelaev.controller;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DispatchIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private RobotRepository robotRepository;
    @Autowired
    private ParcelRepository parcelRepository;
    @Autowired
    private AlertRepository alertRepository;

    private Fleet fleet;
    private Location pickup;

    @BeforeEach
    void setUp() {
        fleet = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Alfa " + UUID.randomUUID())
                .build());
        pickup = new Location(40.6405, -8.6538);
    }

    @Test
    @Requirement("TG-16")
    void dispatchParcel_assignsClosestEligibleRobot() throws Exception {
        Standard closeRobot = robotRepository.save(Standard.builder()
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .battery(80f)
                .maxSpeedKm(15f)
                .maxWeight(10f)
                .cargoSpaceLiters(20.0)
                .location(new Location(40.6495, -8.6538))
                .fleet(fleet)
                .build());

        robotRepository.save(Standard.builder()
                .name("R-02")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .battery(90f)
                .maxSpeedKm(15f)
                .maxWeight(10f)
                .cargoSpaceLiters(20.0)
                .location(new Location(40.6675, -8.6538))
                .fleet(fleet)
                .build());

        Parcel parcel = parcelRepository.save(Parcel.builder()
                .trackingCode("TL-" + UUID.randomUUID().toString().substring(0, 8))
                .pickupCode("123456")
                .size(Size.M)
                .weight(2.0f)
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Ward 3")
                .pickupLocation(pickup)
                .status(ParcelStatus.CREATED)
                .fleet(fleet)
                .deliveryCost(DeliveryCost.builder().distanceKm(1.0f).build())
                .build());

        mockMvc.perform(post("/api/parcels/{id}/dispatch", parcel.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.robotId").value(closeRobot.getId().toString()));

        Standard updatedRobot = (Standard) robotRepository.findById(closeRobot.getId()).orElseThrow();
        assertThat(updatedRobot.getStatus()).isEqualTo(RobotStatus.EN_ROUTE);
    }

    @Test
    @Requirement("TG-16")
    void dispatchParcel_noEligibleRobotKeepsCreatedAndRaisesAlert() throws Exception {
        robotRepository.save(Standard.builder()
                .name("R-05")
                .lifecycle(RobotLifecycle.OUT_OF_SERVICE)
                .status(RobotStatus.OFFLINE)
                .battery(90f)
                .maxSpeedKm(15f)
                .maxWeight(10f)
                .cargoSpaceLiters(20.0)
                .location(pickup)
                .fleet(fleet)
                .build());

        Parcel parcel = parcelRepository.save(Parcel.builder()
                .trackingCode("TL-" + UUID.randomUUID().toString().substring(0, 8))
                .pickupCode("654321")
                .size(Size.M)
                .weight(2.0f)
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Ward 3")
                .pickupLocation(pickup)
                .status(ParcelStatus.CREATED)
                .fleet(fleet)
                .deliveryCost(DeliveryCost.builder().distanceKm(1.0f).build())
                .build());

        mockMvc.perform(post("/api/parcels/{id}/dispatch", parcel.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.statusMessage").value("Waiting for a robot"));

        List<Alert> alerts = alertRepository.findByFleetId(fleet.getId());
        assertThat(alerts).hasSize(1);
        assertThat(alerts.get(0).getType()).isEqualTo(AlertType.NO_ROBOTS_AVAILABLE);
        assertThat(alerts.get(0).getMessage()).isEqualTo("No robots available");
    }

    @Test
    @Requirement("TG-16")
    void dispatchWaitingOrders_servesUrgentBeforeOlderNormal() throws Exception {
        Parcel normalOld = parcelRepository.save(Parcel.builder()
                .trackingCode("TL-N1-" + UUID.randomUUID().toString().substring(0, 6))
                .pickupCode("111111")
                .size(Size.M)
                .weight(1.0f)
                .isUrgent(false)
                .createdAt(LocalDateTime.of(2026, 12, 8, 10, 0))
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Ward 1")
                .pickupLocation(pickup)
                .status(ParcelStatus.CREATED)
                .fleet(fleet)
                .deliveryCost(DeliveryCost.builder().distanceKm(0.5f).build())
                .build());

        Parcel urgentNewer = parcelRepository.save(Parcel.builder()
                .trackingCode("TL-U1-" + UUID.randomUUID().toString().substring(0, 6))
                .pickupCode("222222")
                .size(Size.M)
                .weight(1.0f)
                .isUrgent(true)
                .createdAt(LocalDateTime.of(2026, 12, 8, 10, 5))
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Ward 2")
                .pickupLocation(pickup)
                .status(ParcelStatus.CREATED)
                .fleet(fleet)
                .deliveryCost(DeliveryCost.builder().distanceKm(0.5f).build())
                .build());

        robotRepository.save(Standard.builder()
                .name("R-01")
                .lifecycle(RobotLifecycle.ACTIVE)
                .status(RobotStatus.IDLE)
                .battery(90f)
                .maxSpeedKm(15f)
                .maxWeight(10f)
                .cargoSpaceLiters(20.0)
                .location(pickup)
                .fleet(fleet)
                .build());

        mockMvc.perform(post("/api/parcels/fleet/{fleetId}/dispatch-waiting", fleet.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(urgentNewer.getId()))
                .andExpect(jsonPath("$[0].status").value("ASSIGNED"))
                .andExpect(jsonPath("$[1].id").value(normalOld.getId()))
                .andExpect(jsonPath("$[1].status").value("CREATED"));
    }

    @Test
    @Requirement("TG-16")
    void dispatchParcel_unknownIdReturns404() throws Exception {
        mockMvc.perform(post("/api/parcels/{id}/dispatch", 999999L))
                .andExpect(status().isNotFound());
    }
}
