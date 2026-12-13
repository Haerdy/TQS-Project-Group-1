package com.tahelaev.tahelaev.geo;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Works out an order's route on the server: the hospital's pickup point, the geocoded destination and
 * the distance between them, which the price is based on (US07, BR7). A distance sent by the client is
 * only used when geocoding is switched off (tests and offline development).
 */
@Service
public class RoutePlanner {

    static final String DISTANCE_REQUIRED = "Distance must be positive";
    static final String ADDRESS_NOT_FOUND = "We could not find this address: ";
    static final String PICKUP_NOT_LOCATED = "This hospital's pickup point has no location yet";
    static final String TOO_FAR = "This address is outside the delivery area";

    private final Geocoder geocoder;
    private final FleetRepository fleetRepository;
    private final double maxDistanceKm;

    @Autowired
    public RoutePlanner(ObjectProvider<Geocoder> geocoders, FleetRepository fleetRepository,
                        @Value("${tahelaev.delivery.max-distance-km:25}") double maxDistanceKm) {
        this(geocoders.getIfAvailable(), fleetRepository, maxDistanceKm);
    }

    /** @param geocoder null when geocoding is switched off */
    public RoutePlanner(Geocoder geocoder, FleetRepository fleetRepository, double maxDistanceKm) {
        this.geocoder = geocoder;
        this.fleetRepository = fleetRepository;
        this.maxDistanceKm = maxDistanceKm;
    }

    /** A planner that trusts the request's distance, as when geocoding is switched off (unit tests). */
    public static RoutePlanner withoutGeocoding() {
        return new RoutePlanner((Geocoder) null, null, Double.MAX_VALUE);
    }

    /** The pickup and destination coordinates (either may be null) and the distance to charge. */
    public record Route(Location pickup, Location destination, float distanceKm) {
    }

    public Route plan(Fleet fleet, String deliveryAddress, Float clientDistanceKm) {
        if (geocoder == null) {
            if (clientDistanceKm == null || clientDistanceKm <= 0) {
                throw new BusinessRuleViolationException(DISTANCE_REQUIRED);
            }
            return new Route(copy(fleet.getPickupLocation()), null, clientDistanceKm);
        }
        Location pickup = pickupOf(fleet);
        Location destination = geocoder.geocode(deliveryAddress)
                .orElseThrow(() -> new BusinessRuleViolationException(ADDRESS_NOT_FOUND + deliveryAddress));
        double km = haversineKm(pickup, destination);
        if (km > maxDistanceKm) {
            throw new BusinessRuleViolationException(TOO_FAR);
        }
        // Charged in steps of 100 m, never less than one step.
        float charged = (float) Math.max(0.1, Math.ceil(km * 10.0) / 10.0);
        return new Route(copy(pickup), destination, charged);
    }

    /** The hospital's pickup coordinates; an older hospital without them is geocoded once and saved. */
    private Location pickupOf(Fleet fleet) {
        if (hasCoordinates(fleet.getPickupLocation())) {
            return fleet.getPickupLocation();
        }
        Optional<Location> found = geocoder.geocode(fleet.getPickupAddress());
        if (found.isEmpty()) {
            found = geocoder.geocode(fleet.getFleetName());
        }
        Location located = found.orElseThrow(() -> new BusinessRuleViolationException(PICKUP_NOT_LOCATED));
        fleet.setPickupLocation(located);
        fleetRepository.save(fleet);
        return located;
    }

    static double haversineKm(Location from, Location to) {
        double lat1 = Math.toRadians(from.getLatitude());
        double lat2 = Math.toRadians(to.getLatitude());
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(to.getLongitude() - from.getLongitude());
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static boolean hasCoordinates(Location location) {
        return location != null && location.getLatitude() != null && location.getLongitude() != null;
    }

    private static Location copy(Location location) {
        return hasCoordinates(location) ? new Location(location.getLatitude(), location.getLongitude()) : null;
    }
}
