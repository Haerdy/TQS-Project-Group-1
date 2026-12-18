package com.tahelaev.tahelaev.controller;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US08 through the HTTP API. Not transactional: status events are sent after commit, as in production.
 * Every test creates its own hospital and deletes it afterwards, so nothing leaks into other tests
 * that share the same database (e.g. reports that list every hospital).
 */
@SpringBootTest
@AutoConfigureMockMvc
class ParcelTrackingIntegrationTest {

    private static final String USER_HEADER = "X-User-Id";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private EndUserRepository endUserRepository;
    @Autowired
    private ParcelRepository parcelRepository;
    @Autowired
    private RobotRepository robotRepository;

    private Fleet fleet;
    private EndUser owner;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString();
        fleet = fleetRepository.save(Fleet.builder().fleetName("Hospital Alfa " + suffix).build());
        owner = endUser("owner-" + suffix);
    }

    @AfterEach
    void tearDown() {
        UUID fleetId = fleet.getId();
        List<Robot> robots = robotRepository.findByFleetId(fleetId);
        robots.forEach(robot -> robot.setCurrentParcel(null));
        robots = robotRepository.saveAll(robots);
        // Status history and items are removed with their parcel (cascade).
        parcelRepository.deleteAll(parcelRepository.findByFleetId(fleetId));
        robotRepository.deleteAll(robots);
        endUserRepository.deleteAll(endUserRepository.findByFleetId(fleetId));
        fleetRepository.deleteById(fleetId);
    }

    @Test
    @Requirement("TG-15")
    void cancel_beforePickup_cancelsTheOrderAndFreesItsRobot() throws Exception {
        Robot robot = robotRepository.save(Standard.builder()
                .name("R-01").maxWeight(10f).maxSpeedKm(6f).cargoSpaceLiters(20.0)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE).curWeight(0.3f)
                .fleet(fleet).build());
        Parcel parcel = order(ParcelStatus.ASSIGNED);
        parcel.setRobot(robot);
        parcel = parcelRepository.save(parcel);
        robot.setCurrentParcel(parcel);
        robotRepository.save(robot);

        mockMvc.perform(post("/api/parcels/{id}/cancel", parcel.getId()).header(USER_HEADER, owner.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.robotId").doesNotExist())
                .andExpect(jsonPath("$.statusHistory[-1].status").value("CANCELLED"));

        Robot freed = robotRepository.findById(robot.getId()).orElseThrow();
        assertThat(freed.getStatus()).isEqualTo(RobotStatus.IDLE);
        assertThat(freed.getCurrentParcel()).isNull();
    }

    @Test
    @Requirement("TG-15")
    void cancel_afterPickup_isRefusedWithConflict() throws Exception {
        Parcel parcel = order(ParcelStatus.IN_TRANSIT);

        mockMvc.perform(post("/api/parcels/{id}/cancel", parcel.getId()).header(USER_HEADER, owner.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Already picked up — contact the hospital"));
    }

    @Test
    @Requirement("TG-15")
    void anotherEndUserOfTheSameHospital_cannotSeeOrCancelTheOrder() throws Exception {
        Parcel parcel = order(ParcelStatus.CREATED);
        EndUser neighbour = endUser("neighbour-" + UUID.randomUUID());

        mockMvc.perform(get("/api/parcels/{id}", parcel.getId()).header(USER_HEADER, neighbour.getId()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/parcels/{id}/cancel", parcel.getId()).header(USER_HEADER, neighbour.getId()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/parcels/{id}", parcel.getId()).header(USER_HEADER, owner.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CREATED"));
    }

    @Test
    @Requirement("TG-15")
    void openOrderPage_receivesTheStatusChangeWithinFiveSeconds() throws Exception {
        Parcel parcel = order(ParcelStatus.ASSIGNED);
        MvcResult page = mockMvc.perform(get("/api/parcels/{id}/events", parcel.getId())
                        .header(USER_HEADER, owner.getId())
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();

        long start = System.nanoTime();
        mockMvc.perform(patch("/api/parcels/{id}/status", parcel.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"IN_TRANSIT\"}"))
                .andExpect(status().isOk());

        String stream = waitFor(page, "IN_TRANSIT", Duration.ofSeconds(5));
        assertThat(stream).contains("event:status").contains("\"changedAt\"");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    @Requirement("TG-15")
    void openOrderPage_receivesTheCurrentStatusAsSoonAsItSubscribes() throws Exception {
        Parcel parcel = order(ParcelStatus.ASSIGNED);
        MvcResult page = mockMvc.perform(get("/api/parcels/{id}/events", parcel.getId())
                        .header(USER_HEADER, owner.getId())
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();

        // No status change happens: the first event is the order's current status.
        String stream = page.getResponse().getContentAsString();
        assertThat(stream).contains("event:status").contains("\"status\":\"ASSIGNED\"");
    }

    private static String waitFor(MvcResult page, String text, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        String content = page.getResponse().getContentAsString();
        while (!content.contains(text) && System.nanoTime() < deadline) {
            Thread.sleep(50);
            content = page.getResponse().getContentAsString();
        }
        assertThat(content).contains(text);
        return content;
    }

    private EndUser endUser(String name) {
        return endUserRepository.save(EndUser.builder()
                .name(name).email(name + "@test").password("secret").fleet(fleet).build());
    }

    private Parcel order(ParcelStatus status) {
        return parcelRepository.save(Parcel.builder()
                .trackingCode("TL-" + UUID.randomUUID().toString().substring(0, 8))
                .pickupCode("123456")
                .size(Size.S)
                .weight(0.3f)
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Rua das Flores 10, Aveiro")
                .status(status)
                .fleet(fleet)
                .endUser(owner)
                .build());
    }
}
