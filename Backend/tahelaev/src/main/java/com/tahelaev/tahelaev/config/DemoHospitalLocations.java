package com.tahelaev.tahelaev.config;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.repository.FleetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Gives the two demo hospitals from docker/init.sql their pickup point (pharmacy and coordinates) when the
 * database was created before hospitals had one. docker/init.sql only runs on a fresh database, and Hibernate
 * adds the new columns empty, so such a hospital would otherwise hand its orders over at its own name (US06).
 * Their pharmacies are not on OpenStreetMap, so geocoding them would fail and every order would be refused.
 */
@Component
@RequiredArgsConstructor
public class DemoHospitalLocations implements ApplicationRunner {

    record DemoPickup(String pharmacy, Location location) {
    }

    static final Map<UUID, DemoPickup> DEMO_PICKUPS = Map.of(
            UUID.fromString("11111111-1111-1111-1111-111111111111"),
            new DemoPickup("Farmácia Hospitalar Central Aveiro", new Location(40.6340, -8.6560)),
            UUID.fromString("22222222-2222-2222-2222-222222222222"),
            new DemoPickup("Farmácia Geral HUC Coimbra", new Location(40.2206, -8.4126)));

    private final FleetRepository fleetRepository;

    @Override
    public void run(ApplicationArguments args) {
        DEMO_PICKUPS.forEach((id, pickup) -> fleetRepository.findById(id)
                .filter(fleet -> repair(fleet, pickup))
                .ifPresent(fleetRepository::save));
    }

    /**
     * Fills in what the hospital lacks; returns whether anything changed. Coordinates found while the hospital had
     * no pharmacy were geocoded from its name, not from its pharmacy, so they are replaced along with it.
     */
    private static boolean repair(Fleet fleet, DemoPickup pickup) {
        Location location = new Location(pickup.location().getLatitude(), pickup.location().getLongitude());
        if (fleet.getPickupAddress() == null || fleet.getPickupAddress().isBlank()) {
            fleet.setPickupAddress(pickup.pharmacy());
            fleet.setPickupLocation(location);
            return true;
        }
        if (fleet.getPickupLocation() == null || fleet.getPickupLocation().getLatitude() == null) {
            fleet.setPickupLocation(location);
            return true;
        }
        return false;
    }
}
