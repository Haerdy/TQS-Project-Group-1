package com.tahelaev.tahelaev.geo;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Location;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Nominatim client: parsing, caching, rate limit and failures, against a mocked server (no network). */
class NominatimGeocoderTest {

    private static final String BOAVISTA = """
            [{"place_id":1,"lat":"40.6491191","lon":"-8.6079904","name":"Rua da Boavista"}]""";

    private MockRestServiceServer server;
    private NominatimGeocoder geocoder;
    private final List<Long> sleeps = new ArrayList<>();

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://nominatim.test");
        server = MockRestServiceServer.bindTo(builder).build();
        Clock clock = Clock.fixed(Instant.parse("2026-12-11T10:00:00Z"), ZoneOffset.UTC);
        geocoder = new NominatimGeocoder(builder.build(), "pt", clock, sleeps::add);
    }

    @Test
    @Requirement("TG-14")
    void findsAnAddressInPortugal() {
        server.expect(once(), requestTo(org.hamcrest.Matchers.startsWith("http://nominatim.test/search")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("q", "Rua%20da%20Boavista%2012,%20Aveiro"))
                .andExpect(queryParam("format", "jsonv2"))
                .andExpect(queryParam("limit", "1"))
                .andExpect(queryParam("countrycodes", "pt"))
                .andRespond(withSuccess(BOAVISTA, MediaType.APPLICATION_JSON));

        Optional<Location> found = geocoder.geocode("Rua da Boavista 12, Aveiro");

        assertThat(found).contains(new Location(40.6491191, -8.6079904));
        server.verify();
    }

    @Test
    @Requirement("TG-14")
    void anUnknownAddressIsNotFound() {
        server.expect(once(), requestTo(org.hamcrest.Matchers.startsWith("http://nominatim.test/search")))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(geocoder.geocode("Farmácia Hospitalar Central Aveiro")).isEmpty();
    }

    @Test
    @Requirement("TG-14")
    void theSameAddressIsOnlyLookedUpOnce() {
        server.expect(once(), requestTo(org.hamcrest.Matchers.startsWith("http://nominatim.test/search")))
                .andRespond(withSuccess(BOAVISTA, MediaType.APPLICATION_JSON));

        geocoder.geocode("Rua da Boavista 12, Aveiro");
        Optional<Location> again = geocoder.geocode("  rua da boavista   12, AVEIRO ");

        assertThat(again).contains(new Location(40.6491191, -8.6079904));
        server.verify();
    }

    @Test
    @Requirement("TG-14")
    void waitsBetweenRequestsToRespectTheUsagePolicy() {
        server.expect(org.springframework.test.web.client.ExpectedCount.twice(),
                        requestTo(org.hamcrest.Matchers.startsWith("http://nominatim.test/search")))
                .andRespond(withSuccess(BOAVISTA, MediaType.APPLICATION_JSON));

        geocoder.geocode("Rua A, Aveiro");
        geocoder.geocode("Rua B, Aveiro");

        assertThat(sleeps).containsExactly(NominatimGeocoder.MIN_INTERVAL_MS);
    }

    @Test
    @Requirement("TG-14")
    void anUnreachableServiceIsReportedAsUnavailable() {
        server.expect(once(), requestTo(org.hamcrest.Matchers.startsWith("http://nominatim.test/search")))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> geocoder.geocode("Rua da Boavista 12, Aveiro"))
                .isInstanceOf(GeocodingUnavailableException.class)
                .hasMessage("Address lookup is unavailable, please try again shortly");
    }

    @Test
    @Requirement("TG-14")
    void aBlankAddressIsNotLookedUp() {
        assertThat(geocoder.geocode("  ")).isEmpty();
        assertThat(geocoder.geocode(null)).isEmpty();
        server.verify();
    }
}
