package com.tahelaev.tahelaev.geo;

import com.tahelaev.tahelaev.domain.Location;

import java.util.Optional;

/** Turns a postal address into coordinates. */
public interface Geocoder {

    /**
     * @return the coordinates, or empty when the address cannot be found
     * @throws GeocodingUnavailableException when the lookup service cannot be reached
     */
    Optional<Location> geocode(String address);
}
