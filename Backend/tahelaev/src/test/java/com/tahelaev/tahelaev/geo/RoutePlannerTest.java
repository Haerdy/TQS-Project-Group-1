package com.tahelaev.tahelaev.geo;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;

/** BR7: the distance an order is charged for is measured by the server. */
class RoutePlannerTest {

    private static final Location PHARMACY = new Location(40.6340, -8.6560);
    /** About 1.11 km north of the pharmacy. */
    private static final Location ONE_KM_NORTH = new Location(40.6440, -8.6560);

    private final Map<String, Location> places = new HashMap<>(Map.of("Rua das Flores 10, Aveiro", ONE_KM_NORTH));
    private final Geocoder geocoder = address -> Optional.ofNullable(places.get(address));
    private final FleetRepository fleetRepository = mock(FleetRepository.class);
    private final RoutePlanner planner = new RoutePlanner(geocoder, fleetRepository, 25);

    @Test
    @Requirement("TG-14")
    void measuresTheRouteFromThePharmacyAndIgnoresTheClientsDistance() {
        Fleet fleet = Fleet.builder().fleetName("Hospital Alfa").pickupLocation(PHARMACY).build();

        RoutePlanner.Route route = planner.plan(fleet, "Rua das Flores 10, Aveiro", 0.01f);

        assertThat(route.distanceKm()).isEqualTo(1.2f); // 1.11 km, charged in steps of 100 m
        assertThat(route.pickup()).isEqualTo(PHARMACY);
        assertThat(route.destination()).isEqualTo(ONE_KM_NORTH);
    }

    @Test
    @Requirement("TG-14")
    void aVeryShortRouteIsChargedAtLeastOneStep() {
        places.put("Next door", new Location(40.6341, -8.6560));
        Fleet fleet = Fleet.builder().fleetName("Hospital Alfa").pickupLocation(PHARMACY).build();

        assertThat(planner.plan(fleet, "Next door", null).distanceKm()).isEqualTo(0.1f);
    }

    @Test
    @Requirement("TG-14")
    void anAddressThatCannotBeFoundIsRejected() {
        Fleet fleet = Fleet.builder().fleetName("Hospital Alfa").pickupLocation(PHARMACY).build();

        assertThatThrownBy(() -> planner.plan(fleet, "Rua Inventada 999", 2f))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("We could not find this address: Rua Inventada 999");
    }

    @Test
    @Requirement("TG-14")
    void anAddressOutsideTheDeliveryAreaIsRejected() {
        places.put("Lisboa", new Location(38.7223, -9.1393));
        Fleet fleet = Fleet.builder().fleetName("Hospital Alfa").pickupLocation(PHARMACY).build();

        assertThatThrownBy(() -> planner.plan(fleet, "Lisboa", 2f))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("This address is outside the delivery area");
    }

    @Test
    @Requirement("TG-14")
    void aHospitalWithoutCoordinatesIsLocatedOnceAndSaved() {
        places.put("Hospital Infante D. Pedro, Aveiro", PHARMACY);
        Fleet fleet = Fleet.builder().fleetName("Hospital Alfa").pickupAddress("Hospital Infante D. Pedro, Aveiro").build();

        planner.plan(fleet, "Rua das Flores 10, Aveiro", null);

        assertThat(fleet.getPickupLocation()).isEqualTo(PHARMACY);
        verify(fleetRepository).save(fleet);
    }

    @Test
    @Requirement("TG-14")
    void aHospitalWhosePharmacyIsNotOnTheMapFallsBackToItsName() {
        places.put("Hospital Alfa", PHARMACY);
        Fleet fleet = Fleet.builder().fleetName("Hospital Alfa").pickupAddress("Farmácia Interna").build();

        planner.plan(fleet, "Rua das Flores 10, Aveiro", null);

        assertThat(fleet.getPickupLocation()).isEqualTo(PHARMACY);
    }

    @Test
    @Requirement("TG-14")
    void aHospitalThatCannotBeLocatedCannotTakeOrders() {
        Fleet fleet = Fleet.builder().fleetName("Hospital Nenhum").pickupAddress("Farmácia Interna").build();

        assertThatThrownBy(() -> planner.plan(fleet, "Rua das Flores 10, Aveiro", 2f))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("This hospital's pickup point has no location yet");
        verify(fleetRepository, never()).save(any());
    }

    @Test
    @Requirement("TG-14")
    void withoutGeocodingTheRequestsDistanceIsUsed() {
        Fleet fleet = Fleet.builder().fleetName("Hospital Alfa").pickupLocation(PHARMACY).build();
        RoutePlanner offline = RoutePlanner.withoutGeocoding();

        RoutePlanner.Route route = offline.plan(fleet, "Anywhere", 2f);

        assertThat(route.distanceKm()).isEqualTo(2f);
        assertThat(route.pickup()).isEqualTo(PHARMACY);
        assertThat(route.destination()).isNull();
        assertThatThrownBy(() -> offline.plan(fleet, "Anywhere", null))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessage("Distance must be positive");
        assertThatThrownBy(() -> offline.plan(fleet, "Anywhere", 0f))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessage("Distance must be positive");
    }
}
