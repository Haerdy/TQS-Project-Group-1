package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.geo.RoutePlanner;
import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.AlertDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.AlertRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AlertParcelRobotServiceUS10Test {

    @Mock
    private AlertRepository alertRepository;

    @Mock
    private FleetRepository fleetRepository;

    @Mock
    private RobotRepository robotRepository;

    @Mock
    private ParcelRepository parcelRepository;

    @Mock
    private SystemAdminRepository systemAdminRepository;

    @Mock
    private FleetLiveUpdatePublisher liveUpdatePublisher;

    @Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC);

    @InjectMocks
    private AlertService alertService;

    /** Geocoding off: the route distance comes from the request, as in the other tests. */
    @Spy
    private RoutePlanner routePlanner = RoutePlanner.withoutGeocoding();

    @InjectMocks
    private ParcelService parcelService;

    private final RobotService robotService = new RobotService(
            null, null, null, null, null, null,
            Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC),
            null);

    @Test
    @Requirement("TG-17")
    void createAlert_andToDto_persistAndMapFieldsCorrectly() {
        UUID fleetId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();
        Fleet fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();
        Standard robot = Standard.builder().id(robotId).name("R-01").fleet(fleet).build();

        when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));
        when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> {
            Alert alert = inv.getArgument(0);
            alert.setId(UUID.randomUUID());
            return alert;
        });

        Alert created = alertService.createAlert(fleetId, robotId, AlertType.ROBOT_FAILURE, "Robot failure: R-01", 0.0f);
        AlertDto dto = alertService.toDto(created);

        assertNotNull(dto.getId());
        assertEquals(AlertType.ROBOT_FAILURE, dto.getType());
        assertEquals("Robot failure: R-01", dto.getMessage());
        assertEquals(fleetId, dto.getFleetId());
        assertEquals(robotId, dto.getRobotId());
        assertFalse(dto.isAcknowledged());
    }

    @Test
    @Requirement("TG-17")
    void createAlert_whenFleetMissing_throwsResourceNotFound() {
        UUID missingFleet = UUID.randomUUID();
        when(fleetRepository.findById(missingFleet)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () ->
                alertService.createAlert(missingFleet, null, AlertType.NO_ROBOTS_AVAILABLE, "No robots", 0.0f));
    }

    @Test
    @Requirement("TG-17")
    void parcelServiceToDto_mapsAllFieldsIncludingFailureReasonAndItems() {
        UUID fleetId = UUID.randomUUID();
        UUID endUserId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();
        Fleet fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();
        EndUser endUser = EndUser.builder().id(endUserId).name("Maria").email("m@a.pt").password("pw").build();
        Standard robot = Standard.builder().id(robotId).name("R-01").fleet(fleet).build();
        Item item = Item.builder()
                .id(UUID.randomUUID())
                .name("Paracetamol 500 mg")
                .value(3.50f)
                .iva(6.0f)
                .weight(0.1f)
                .isTempSensitive(false)
                .build();

        Parcel parcel = Parcel.builder()
                .id(100L)
                .trackingCode("O-100")
                .pickupCode("4120")
                .size(Size.S)
                .weight(0.1f)
                .needsRefrigeration(false)
                .deliveryAddress("Ward 3")
                .pickupAddress("Main Pharmacy")
                .status(ParcelStatus.FAILED)
                .isUrgent(true)
                .failureReason("Robot malfunction during delivery")
                .deliveryCost(DeliveryCost.builder().distanceKm(2.0f).totalAmount(10.0f).build())
                .endUser(endUser)
                .robot(robot)
                .fleet(fleet)
                .items(List.of(item))
                .build();

        ParcelDto dto = parcelService.toDto(parcel);

        assertEquals(100L, dto.getId());
        assertEquals("Robot malfunction during delivery", dto.getFailureReason());
        assertEquals(fleetId, dto.getFleetId());
        assertEquals(endUserId, dto.getEndUserId());
        assertEquals(robotId, dto.getRobotId());
        assertEquals(2.0f, dto.getDeliveryCost().getDistanceKm());
        assertEquals(1, dto.getItems().size());
    }

    @Test
    @Requirement("TG-17")
    void robotServiceToDto_mapsStandardAndRefrigeratedRobots() {
        UUID fleetId = UUID.randomUUID();
        Fleet fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").build();

        Standard std = Standard.builder()
                .id(UUID.randomUUID())
                .name("R-01")
                .status(RobotStatus.OFFLINE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(80.0f)
                .maxWeight(10.0f)
                .location(new Location(40.63, -8.65))
                .fleet(fleet)
                .build();

        Refrigerated ref = Refrigerated.builder()
                .id(UUID.randomUUID())
                .name("R-03")
                .status(RobotStatus.IDLE)
                .lifecycle(RobotLifecycle.ACTIVE)
                .battery(95.0f)
                .maxWeight(8.0f)
                .minTempC(2.0f)
                .maxTempC(8.0f)
                .targetTempC(4.0f)
                .currentTempC(4.1f)
                .fleet(fleet)
                .build();

        RobotDto stdDto = robotService.toDto(std);
        RobotDto refDto = robotService.toDto(ref);

        assertEquals("STANDARD", stdDto.getRobotType());
        assertNull(stdDto.getMinTempC());
        assertEquals(40.63, stdDto.getLocation().getLatitude());

        assertEquals("REFRIGERATED", refDto.getRobotType());
        assertEquals(2.0f, refDto.getMinTempC());
        assertEquals(4.1f, refDto.getCurrentTempC());
    }
}