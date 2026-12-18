package com.tahelaev.tahelaev;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.jayway.jsonpath.JsonPath;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.geo.Geocoder;
import com.tahelaev.tahelaev.geo.GeocodingUnavailableException;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.MedicineRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** With geocoding on, the price and the stored route come from the server, not from the request (US07, BR7). */
@SpringBootTest(properties = "tahelaev.geocoding.enabled=true")
@AutoConfigureMockMvc
@Transactional
class GeocodedOrderIntegrationTest {

    private static final String FLORES = "Rua das Flores 10, Aveiro";
    /** About 1.11 km north of the pharmacy, so 1.2 km is charged. */
    private static final Location FLORES_LOCATION = new Location(40.6440, -8.6560);

    @MockitoBean private Geocoder geocoder;
    @Autowired private MockMvc mockMvc;
    @Autowired private PlatformManagerRepository platformManagerRepository;
    @Autowired private FleetRepository fleetRepository;
    @Autowired private EndUserRepository endUserRepository;
    @Autowired private RobotRepository robotRepository;
    @Autowired private ParcelRepository parcelRepository;
    @Autowired private MedicineRepository medicineRepository;

    private Fleet fleet;
    private EndUser patient;
    private String medicine;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString();
        PlatformManager manager = PlatformManager.builder()
                .name("Platform Admin").email("platform-" + suffix + "@test").password("secret").build();
        manager.setPlatformPricePolicy(PlatformPricePolicy.builder()
                .robotMonthlyFee(50f).refrigMonthlyFee(70f).parcelPercentFee(5f).mileagePercentFee(5f)
                .platformManager(manager).build());
        manager = platformManagerRepository.save(manager);
        Fleet newFleet = Fleet.builder().fleetName("Hospital Geo " + suffix).platformManager(manager)
                .pickupAddress("Main Pharmacy").pickupLocation(new Location(40.6340, -8.6560)).build();
        newFleet.setInstancePricePolicy(InstancePricePolicy.builder()
                .baseKmFee(1.50f).refrigeratedKmFee(2.00f).parcelPercentFee(10f).fleet(newFleet).build());
        fleet = fleetRepository.save(newFleet);
        patient = endUserRepository.save(EndUser.builder()
                .name("Patient").email("patient-" + suffix + "@test").password("secret").fleet(fleet).build());
        robotRepository.save(Standard.builder().name("R-GEO-" + suffix).maxWeight(10f).maxSpeedKm(6f)
                .cargoSpaceLiters(20.0).lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.CHARGING).fleet(fleet).build());
        medicine = "Paracetamol " + suffix;
        CatalogueFixture.put(medicineRepository, medicine, 40.0, 0.1, false);
        when(geocoder.geocode(anyString())).thenReturn(Optional.empty());
        when(geocoder.geocode(FLORES)).thenReturn(Optional.of(FLORES_LOCATION));
    }

    @Test
    @Requirement("TG-14")
    void thePreviewIsPricedForTheMeasuredRouteNotTheClaimedOne() throws Exception {
        mockMvc.perform(post("/api/pricing/preview").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fleetId": "%s", "deliveryAddress": "%s", "distanceKm": 0.01, "items": [{"name": "%s"}]}
                        """.formatted(fleet.getId(), FLORES, medicine)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.distanceKm").value(1.2))
                .andExpect(jsonPath("$.transportCost").value(1.80));
    }

    @Test
    @Requirement("TG-14")
    void theOrderStoresTheMeasuredRouteAndItsCoordinates() throws Exception {
        String body = mockMvc.perform(post("/api/parcels").contentType(MediaType.APPLICATION_JSON).content("""
                        {"endUserId": "%s", "fleetId": "%s", "deliveryAddress": "%s", "distanceKm": 0.01,
                         "isUrgent": false, "items": [{"name": "%s"}], "payment": %s}
                        """.formatted(patient.getId(), fleet.getId(), FLORES, medicine, PaymentFixture.APPROVED_JSON)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.deliveryCost.distanceKm").value(1.2))
                .andReturn().getResponse().getContentAsString();

        Number id = JsonPath.read(body, "$.id");
        Parcel order = parcelRepository.findById(id.longValue()).orElseThrow();
        assertThat(order.getDeliveryLocation()).isEqualTo(FLORES_LOCATION);
        assertThat(order.getPickupLocation()).isEqualTo(new Location(40.6340, -8.6560));
    }

    @Test
    @Requirement("TG-14")
    void anAddressThatCannotBeFoundIsRefused() throws Exception {
        mockMvc.perform(post("/api/pricing/preview").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fleetId": "%s", "deliveryAddress": "Rua Inventada 999", "items": [{"name": "%s"}]}
                        """.formatted(fleet.getId(), medicine)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("We could not find this address: Rua Inventada 999"));
    }

    @Test
    @Requirement("TG-14")
    void anUnreachableLookupServiceAnswers503() throws Exception {
        when(geocoder.geocode("Rua da Praia 1, Aveiro"))
                .thenThrow(new GeocodingUnavailableException("Address lookup is unavailable, please try again shortly", null));

        mockMvc.perform(post("/api/pricing/preview").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fleetId": "%s", "deliveryAddress": "Rua da Praia 1, Aveiro", "items": [{"name": "%s"}]}
                        """.formatted(fleet.getId(), medicine)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Address lookup is unavailable, please try again shortly"));
    }
}
