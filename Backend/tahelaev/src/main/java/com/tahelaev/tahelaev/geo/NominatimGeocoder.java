package com.tahelaev.tahelaev.geo;

import com.tahelaev.tahelaev.domain.Location;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Geocodes addresses with OpenStreetMap's Nominatim. Follows its usage policy: an identifying
 * User-Agent, at most one request per second, results cached, and no lookups while the user types
 * (the New order page only asks once the destination field loses focus).
 */
@Component
@ConditionalOnProperty(name = "tahelaev.geocoding.enabled", havingValue = "true", matchIfMissing = true)
public class NominatimGeocoder implements Geocoder {

    static final long MIN_INTERVAL_MS = 1100;

    private final RestClient restClient;
    private final String countryCodes;
    private final Clock clock;
    private final Sleeper sleeper;
    private final Map<String, Optional<Location>> cache = new ConcurrentHashMap<>();
    private long lastRequestAt = Long.MIN_VALUE / 2;

    @Autowired
    public NominatimGeocoder(@Value("${tahelaev.geocoding.base-url:https://nominatim.openstreetmap.org}") String baseUrl,
                             @Value("${tahelaev.geocoding.user-agent:TaheLaev/1.0 (TQS course project, Universidade de Aveiro)}")
                             String userAgent,
                             @Value("${tahelaev.geocoding.country-codes:pt}") String countryCodes,
                             Clock clock) {
        // Built here rather than injected: Spring Boot 4 only auto-configures RestClient.Builder
        // with the separate spring-boot-restclient module, which this project does not use.
        this(RestClient.builder().baseUrl(baseUrl).defaultHeader(HttpHeaders.USER_AGENT, userAgent).build(),
                countryCodes, clock, Thread::sleep);
    }

    NominatimGeocoder(RestClient restClient, String countryCodes, Clock clock, Sleeper sleeper) {
        this.restClient = restClient;
        this.countryCodes = countryCodes;
        this.clock = clock;
        this.sleeper = sleeper;
    }

    @Override
    public Optional<Location> geocode(String address) {
        if (address == null || address.isBlank()) {
            return Optional.empty();
        }
        String key = address.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        Optional<Location> cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        Optional<Location> found = lookUp(address.trim());
        cache.put(key, found);
        return found;
    }

    private synchronized Optional<Location> lookUp(String address) {
        waitForRateLimit();
        try {
            Place[] places = restClient.get()
                    .uri(uri -> uri.path("/search")
                            .queryParam("q", address)
                            .queryParam("format", "jsonv2")
                            .queryParam("limit", 1)
                            .queryParam("countrycodes", countryCodes)
                            .build())
                    .retrieve()
                    .body(Place[].class);
            if (places == null || places.length == 0) {
                return Optional.empty();
            }
            return Optional.of(new Location(Double.valueOf(places[0].lat()), Double.valueOf(places[0].lon())));
        } catch (RestClientException | NumberFormatException ex) {
            throw new GeocodingUnavailableException("Address lookup is unavailable, please try again shortly", ex);
        }
    }

    private void waitForRateLimit() {
        long wait = lastRequestAt + MIN_INTERVAL_MS - clock.millis();
        if (wait > 0) {
            try {
                sleeper.sleep(wait);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new GeocodingUnavailableException("Address lookup was interrupted", ex);
            }
        }
        lastRequestAt = clock.millis();
    }

    /** Waits between requests; replaced in tests. */
    @FunctionalInterface
    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    /** The fields of a Nominatim search result that are used here. */
    record Place(String lat, String lon) {
    }
}
