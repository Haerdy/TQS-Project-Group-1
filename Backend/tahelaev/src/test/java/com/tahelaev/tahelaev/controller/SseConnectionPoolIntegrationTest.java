package com.tahelaev.tahelaev.controller;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Open live-update streams (order pages, fleet dashboards) must not hold a database connection
 * (US08, US11, SLO6). The pool here is smaller than the number of open streams: if a stream kept
 * its connection, the last request would wait for one and fail after the short pool timeout.
 * Uses its own in-memory database, so the small pool does not affect the shared test context.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:tahelaev_sse_pool;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;"
                + "DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.minimum-idle=1",
        "spring.datasource.hikari.connection-timeout=500"
})
class SseConnectionPoolIntegrationTest {

    private static final String USER_HEADER = "X-User-Id";
    private static final int OPEN_STREAMS = 5;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private EndUserRepository endUserRepository;
    @Autowired
    private ParcelRepository parcelRepository;

    private Fleet fleet;
    private EndUser owner;
    private Parcel parcel;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString();
        fleet = fleetRepository.save(Fleet.builder().fleetName("Hospital Pool " + suffix).build());
        owner = endUserRepository.save(EndUser.builder()
                .name("owner-" + suffix).email("owner-" + suffix + "@test").password("secret")
                .fleet(fleet).build());
        parcel = parcelRepository.save(Parcel.builder()
                .trackingCode("TL-" + suffix.substring(0, 8))
                .pickupCode("123456")
                .size(Size.S)
                .weight(0.3f)
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Rua das Flores 10, Aveiro")
                .status(ParcelStatus.CREATED)
                .fleet(fleet)
                .endUser(owner)
                .build());
    }

    @Test
    @Requirement("TG-15")
    void openOrderPages_moreThanThePoolSize_doNotBlockOtherRequests() throws Exception {
        for (int i = 0; i < OPEN_STREAMS; i++) {
            mockMvc.perform(get("/api/parcels/{id}/events", parcel.getId()).header(USER_HEADER, owner.getId()))
                    .andExpect(request().asyncStarted());
        }

        mockMvc.perform(get("/api/parcels/user/{userId}", owner.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(parcel.getId()));
    }

    @Test
    @Requirement("TG-15")
    void openFleetDashboards_moreThanThePoolSize_doNotBlockOtherRequests() throws Exception {
        for (int i = 0; i < OPEN_STREAMS; i++) {
            mockMvc.perform(get("/api/fleets/{fleetId}/dashboard/stream", fleet.getId()))
                    .andExpect(request().asyncStarted());
        }

        mockMvc.perform(get("/api/fleets/{fleetId}/dashboard/summary", fleet.getId()))
                .andExpect(status().isOk());
    }
}
