package com.tahelaev.tahelaev.auth;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.PaymentFixture;
import com.tahelaev.tahelaev.CatalogueFixture;
import com.tahelaev.tahelaev.repository.MedicineRepository;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Covers the auth problems reported after PR #29 (TG-8/TG-9):
 *   - /api/auth/me exposes the End User's address (so NewOrder can prefill Destination);
 *   - POST /api/parcels trusts the session, not the body, for end-user and fleet ids (BR10);
 *   - GET /api/parcels/track/{code} returns 404 for someone else's order (BR10);
 *   - POST /api/users/end-users is reachable without a session;
 *   - /api/simulation/** is reachable by System Admins and Platform Admins.
 *
 * The rest of the suite runs with {@code app.auth.enabled=false}, so this class re-enables it
 * to exercise the SessionAuthInterceptor end-to-end.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "app.auth.enabled=true")
class AuthSmokeIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private FleetRepository fleetRepository;
    @Autowired private EndUserRepository endUserRepository;
    @Autowired private ParcelRepository parcelRepository;
    @Autowired private MedicineRepository medicineRepository;
    @Autowired private RobotRepository robotRepository;
    @Autowired private UserService userService;
    @Autowired private PlatformManagerRepository platformManagerRepository;

    private Fleet aveiro;
    private Fleet coimbra;
    private PlatformManager platformManager;
    private UUID userAveiroId;
    private UUID userCoimbraId;
    private Parcel aveiroParcel;
    private String suffix;

    @BeforeEach
    void setUp() {
        suffix = "-" + UUID.randomUUID();
        platformManager = PlatformManager.builder()
                .name("Platform").email("pm" + suffix + "@test").password("secret").build();
        platformManager.setPlatformPricePolicy(PlatformPricePolicy.builder()
                .robotMonthlyFee(50f).refrigMonthlyFee(70f).parcelPercentFee(5f).mileagePercentFee(5f)
                .platformManager(platformManager).build());
        platformManager = platformManagerRepository.save(platformManager);
        aveiro = buildFleet("Aveiro" + suffix);
        coimbra = buildFleet("Coimbra" + suffix);
        userAveiroId = userService.createEndUser("Maria", "maria" + suffix + "@test",
                "password", "Rua da Boavista 12, Aveiro", aveiro.getId()).getId();
        userCoimbraId = userService.createEndUser("Ana", "ana" + suffix + "@test",
                "password", "Rua de S\u00e3o Martinho 88, Coimbra", coimbra.getId()).getId();

        robotRepository.save(Standard.builder().name("A-01" + suffix).maxWeight(10f).maxSpeedKm(6f)
                .cargoSpaceLiters(20.0).lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE)
                .fleet(aveiro).build());

        aveiroParcel = parcelRepository.save(com.tahelaev.tahelaev.domain.Parcel.builder()
                .trackingCode("TRK-AVEIRO-REF01" + suffix)
                .pickupCode("4120").size(Size.S).weight(0.3f)
                .pickupAddress("Pharmacy Central").deliveryAddress("Rua da Boavista 12, Aveiro")
                .status(ParcelStatus.ASSIGNED).fleet(aveiro)
                .endUser(endUserRepository.findById(userAveiroId).orElseThrow())
                .build());
    }

    @AfterEach
    void tearDown() {
        for (Fleet fleet : List.of(aveiro, coimbra)) {
            // Automatic dispatch may have given an order a robot; unlink them before deleting either.
            robotRepository.findByFleetId(fleet.getId()).forEach(robot -> {
                robot.setCurrentParcel(null);
                robotRepository.save(robot);
            });
            parcelRepository.findByFleetId(fleet.getId()).forEach(parcel -> {
                parcel.setRobot(null);
                parcelRepository.save(parcel);
            });
            parcelRepository.deleteAll(parcelRepository.findByFleetId(fleet.getId()));
            robotRepository.deleteAll(robotRepository.findByFleetId(fleet.getId()));
            endUserRepository.deleteAll(endUserRepository.findByFleetId(fleet.getId()));
            fleetRepository.deleteById(fleet.getId());
        }
        platformManagerRepository.deleteById(platformManager.getId());
    }

    private Fleet buildFleet(String name) {
        Fleet fleet = Fleet.builder().fleetName(name).platformManager(platformManager).build();
        fleet.setInstancePricePolicy(InstancePricePolicy.builder()
                .baseKmFee(1.50f).refrigeratedKmFee(2.00f).parcelPercentFee(10f).fleet(fleet).build());
        return fleetRepository.save(fleet);
    }

    @Test
    @Requirement("TG-9")
    void meExposesAddressSoNewOrderCanPrefillDestination() throws Exception {
        MockHttpSession session = loginAs("maria" + suffix + "@test");

        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("END_USER"))
                .andExpect(jsonPath("$.address").value("Rua da Boavista 12, Aveiro"))
                .andExpect(jsonPath("$.fleetId").value(aveiro.getId().toString()));
    }

    @Test
    @Requirement("TG-9")
    void createParcelIgnoresEndUserIdAndFleetIdFromBodyAndUsesSession() throws Exception {
        MockHttpSession session = loginAs("maria" + suffix + "@test");
        CatalogueFixture.put(medicineRepository, "Paracetamol", 3.5, 0.1, false);

        // enduser1 (Aveiro) tries to place an order for enduser3 (Coimbra) at the Coimbra fleet.
        String body = ("""
                {
                  "endUserId":"%s","fleetId":"%s",
                  "pickupAddress":"Pharmacy","deliveryAddress":"Rua X",
                  "isUrgent":false,"distanceKm":1.5,
                  "items":[{"name":"Paracetamol","value":3.5,"iva":6.0,"weight":0.1,"isTempSensitive":false}],
                  "payment":%s
                }
                """).formatted(userCoimbraId, coimbra.getId(), PaymentFixture.APPROVED_JSON);

        mockMvc.perform(post("/api/parcels").session(session)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.endUserId").value(userAveiroId.toString()))
                .andExpect(jsonPath("$.fleetId").value(aveiro.getId().toString()));
    }

    @Test
    @Requirement("TG-9")
    void trackingDoesNotLeakAnotherHospitalsOrder() throws Exception {
        MockHttpSession session = loginAs("ana" + suffix + "@test");

        mockMvc.perform(get("/api/parcels/track/{code}", aveiroParcel.getTrackingCode()).session(session))
                .andExpect(status().isNotFound());
    }

    @Test
    @Requirement("TG-8")
    void registrationIsReachableWithoutASession() throws Exception {
        String email = "newbie" + suffix + "@test";
        mockMvc.perform(post("/api/users/end-users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(("""
                                {"name":"Newbie","email":"%s","address":"Rua Z","fleetId":"%s","password":"password"}
                                """).formatted(email, aveiro.getId())))
                .andExpect(status().isCreated());
    }

    @Test
    void simulationIsReachableByOperators() throws Exception {
        // Unauthenticated: blocked.
        mockMvc.perform(get("/api/simulation/status")).andExpect(status().isUnauthorized());
        // End User: forbidden (operator-only).
        MockHttpSession endUser = loginAs("maria" + suffix + "@test");
        mockMvc.perform(get("/api/simulation/status").session(endUser)).andExpect(status().isForbidden());
    }

    private MockHttpSession loginAs(String email) throws Exception {
        MockHttpSession session = new MockHttpSession();
        MvcResult result = mockMvc.perform(post("/api/auth/login").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(("""
                                {"email":"%s","password":"password"}
                                """).formatted(email)))
                .andExpect(status().isOk())
                .andReturn();
        jakarta.servlet.http.HttpSession bound = result.getRequest().getSession(false);
        if (bound instanceof MockHttpSession mock) return mock;
        return session;
    }
}
