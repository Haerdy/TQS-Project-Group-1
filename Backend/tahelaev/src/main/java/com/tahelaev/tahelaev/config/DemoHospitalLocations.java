package com.tahelaev.tahelaev.config;

import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.repository.FleetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Gives the two demo hospitals from docker/init.sql their pickup coordinates when the database was
 * created before hospitals had them. Their pharmacies are not on OpenStreetMap, so geocoding their
 * names would fail and every order would be refused.
 */
@Component
@RequiredArgsConstructor
public class DemoHospitalLocations implements ApplicationRunner {

    static final Map<UUID, Location> DEMO_PICKUPS = Map.of(
            UUID.fromString("11111111-1111-1111-1111-111111111111"), new Location(40.6340, -8.6560),
            UUID.fromString("22222222-2222-2222-2222-222222222222"), new Location(40.2206, -8.4126));

    private final FleetRepository fleetRepository;

    @Override
    public void run(ApplicationArguments args) {
        DEMO_PICKUPS.forEach((id, location) -> fleetRepository.findById(id)
                .filter(fleet -> fleet.getPickupLocation() == null || fleet.getPickupLocation().getLatitude() == null)
                .ifPresent(fleet -> {
                    fleet.setPickupLocation(new Location(location.getLatitude(), location.getLongitude()));
                    fleetRepository.save(fleet);
                }));
    }
}
