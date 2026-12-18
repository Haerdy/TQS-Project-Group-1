package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.PaymentFixture;
import com.tahelaev.tahelaev.CatalogueFixture;
import com.tahelaev.tahelaev.repository.MedicineRepository;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.jayway.jsonpath.JsonPath;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.domain.Robot;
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
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Glue for features/us08_track_and_cancel.feature (US08, Jira TG-15).
 * Each scenario creates its own hospital, so no cleanup is needed.
 */
public class TrackAndCancelSteps {

    private static final String USER_HEADER = "X-User-Id";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MedicineRepository medicineRepository;
    @Autowired
    private PlatformManagerRepository platformManagerRepository;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private EndUserRepository endUserRepository;
    @Autowired
    private ParcelRepository parcelRepository;
    @Autowired
    private RobotRepository robotRepository;

    private Fleet fleet;
    private EndUser me;
    private Parcel myOrder;
    private Parcel otherOrder;
    private Robot robot;
    private MvcResult openPage;
    private ResultActions response;

    @Given("I am an End User of {string} with an order")
    public void iAmAnEndUserWithAnOrder(String hospital) throws Exception {
        String suffix = UUID.randomUUID().toString();
        PlatformManager manager = PlatformManager.builder()
                .name("Platform Admin").email("platform-" + suffix + "@test").password("secret").build();
        manager.setPlatformPricePolicy(PlatformPricePolicy.builder()
                .robotMonthlyFee(50f).refrigMonthlyFee(70f).parcelPercentFee(5f).mileagePercentFee(5f)
                .platformManager(manager).build());
        manager = platformManagerRepository.save(manager);
        Fleet newFleet = Fleet.builder().fleetName(hospital + " " + suffix).platformManager(manager).build();
        newFleet.setInstancePricePolicy(InstancePricePolicy.builder()
                .baseKmFee(1.50f).refrigeratedKmFee(2.00f).parcelPercentFee(10f).fleet(newFleet).build());
        fleet = fleetRepository.save(newFleet);
        me = endUser();
        // Active, so the order passes BR3/BR4, but offline, so automatic dispatch (US09) leaves it CREATED
        // and each scenario can move it through the statuses it is about.
        robotRepository.save(Standard.builder()
                .name("R-01").maxWeight(10f).maxSpeedKm(6f).cargoSpaceLiters(20.0)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.OFFLINE).fleet(fleet).build());

        CatalogueFixture.put(medicineRepository, "Paracetamol 500 mg", 3.5, 0.1, false);
        // Placed through the API, so its history starts with CREATED exactly as in production.
        String created = mockMvc.perform(post("/api/parcels")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"endUserId": "%s", "fleetId": "%s", "pickupAddress": "Main Pharmacy",
                                 "deliveryAddress": "Rua das Flores 10, Aveiro", "distanceKm": 2, "isUrgent": false,
                                 "items": [{"name": "Paracetamol 500 mg", "value": 3.5, "iva": 6, "weight": 0.1,
                                            "quantity": 1, "isTempSensitive": false}],
                                 "payment": %s}
                                """.formatted(me.getId(), fleet.getId(), PaymentFixture.APPROVED_JSON)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(created, "$.id");
        myOrder = parcelRepository.findById(id.longValue()).orElseThrow();
    }

    @When("my order goes through {string}, {string} and {string}")
    public void myOrderGoesThrough(String first, String second, String third) throws Exception {
        for (String step : List.of(first, second, third)) {
            mockMvc.perform(patch("/api/parcels/{id}/status", myOrder.getId())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\": \"%s\"}".formatted(parcelStatus(step))))
                    .andExpect(status().isOk());
        }
    }

    @When("my order goes through {string} and {string}")
    public void myOrderGoesThroughTwoSteps(String first, String second) throws Exception {
        for (String step : List.of(first, second)) {
            mockMvc.perform(patch("/api/parcels/{id}/status", myOrder.getId())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\": \"%s\"}".formatted(parcelStatus(step))))
                    .andExpect(status().isOk());
        }
    }

    @Then("the robot that carried it is free for the next order")
    public void theRobotThatCarriedItIsFree() {
        Robot freed = robotRepository.findById(robot.getId()).orElseThrow();
        assertThat(freed.getStatus()).isEqualTo(RobotStatus.IDLE);
        assertThat(freed.getCurrentParcel()).isNull();
        assertThat(freed.getCurWeight()).isZero();
    }

    @And("my order still shows the robot that delivered it")
    public void myOrderStillShowsTheRobot() throws Exception {
        mockMvc.perform(get("/api/parcels/{id}", myOrder.getId()).header(USER_HEADER, me.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.robotId").value(robot.getId().toString()));
    }

    @Then("my order page shows {string}, {string}, {string} and {string}, each with a timestamp")
    public void myOrderPageShows(String first, String second, String third, String fourth) throws Exception {
        mockMvc.perform(get("/api/parcels/{id}", myOrder.getId()).header(USER_HEADER, me.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusHistory[*].status").value(org.hamcrest.Matchers.contains(
                        parcelStatus(first).name(), parcelStatus(second).name(), parcelStatus(third).name(), parcelStatus(fourth).name())))
                .andExpect(jsonPath("$.statusHistory[*].changedAt").value(everyItem(notNullValue())));
    }

    @Given("my order is {string} and its page is open")
    public void myOrderIsAndItsPageIsOpen(String orderStatus) throws Exception {
        myOrderIs(orderStatus);
        openPage = mockMvc.perform(get("/api/parcels/{id}/events", myOrder.getId())
                        .header(USER_HEADER, me.getId())
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();
    }

    @When("the robot picks the order up")
    public void theRobotPicksTheOrderUp() throws Exception {
        mockMvc.perform(patch("/api/parcels/{id}/status", myOrder.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"IN_TRANSIT\"}"))
                .andExpect(status().isOk());
    }

    @Then("the page shows {string} within {int} seconds")
    public void thePageShowsWithin(String orderStatus, int seconds) throws Exception {
        String expected = parcelStatus(orderStatus).name();
        long deadline = System.nanoTime() + seconds * 1_000_000_000L;
        String stream = openPage.getResponse().getContentAsString();
        while (!stream.contains(expected) && System.nanoTime() < deadline) {
            Thread.sleep(50);
            stream = openPage.getResponse().getContentAsString();
        }
        assertThat(stream).contains(expected);
    }

    @Given("my order is {string}")
    public void myOrderIs(String orderStatus) {
        ParcelStatus target = parcelStatus(orderStatus);
        myOrder.setStatus(target);
        if (target == ParcelStatus.ASSIGNED) {
            if (myOrder.getRobot() != null) {
                robot = myOrder.getRobot();
                robot.setStatus(RobotStatus.EN_ROUTE);
            } else {
                robot = robotRepository.save(Standard.builder()
                        .name("R-02").maxWeight(10f).maxSpeedKm(6f).cargoSpaceLiters(20.0)
                        .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.EN_ROUTE).fleet(fleet).build());
                myOrder.setRobot(robot);
            }
        } else if (myOrder.getRobot() != null) {
            Robot previous = myOrder.getRobot();
            previous.setCurrentParcel(null);
            previous.setCurWeight(0f);
            robotRepository.saveAndFlush(previous);
        }
        myOrder = parcelRepository.saveAndFlush(myOrder);
        if (robot != null) {
            robot.setCurrentParcel(myOrder);
            robot = robotRepository.saveAndFlush(robot);
        }
    }

    @When("I cancel my order")
    public void iCancelMyOrder() throws Exception {
        response = mockMvc.perform(post("/api/parcels/{id}/cancel", myOrder.getId()).header(USER_HEADER, me.getId()));
    }

    @Then("my order is cancelled")
    public void myOrderIsCancelled() throws Exception {
        response.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Then("my order is cancelled and its robot is available again")
    public void myOrderIsCancelledAndItsRobotIsAvailableAgain() throws Exception {
        myOrderIsCancelled();
        Robot freed = robotRepository.findById(robot.getId()).orElseThrow();
        assertThat(freed.getStatus()).isEqualTo(RobotStatus.IDLE);
        assertThat(freed.getCurrentParcel()).isNull();
    }

    @Then("the cancellation is refused with {string}")
    public void theCancellationIsRefusedWith(String message) throws Exception {
        response.andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(message));
    }

    @Given("another End User of {string} has an order")
    public void anotherEndUserHasAnOrder(String hospital) {
        otherOrder = parcelRepository.save(Parcel.builder()
                .trackingCode("TL-" + UUID.randomUUID().toString().substring(0, 8))
                .pickupCode("654321").size(Size.S).weight(0.1f)
                .pickupAddress("Main Pharmacy").deliveryAddress("Rua do Sol 5, Aveiro")
                .status(ParcelStatus.CREATED).fleet(fleet).endUser(endUser()).build());
    }

    @When("I open that order")
    public void iOpenThatOrder() throws Exception {
        response = mockMvc.perform(get("/api/parcels/{id}", otherOrder.getId()).header(USER_HEADER, me.getId()));
    }

    @Then("I am told {string}")
    public void iAmTold(String message) throws Exception {
        response.andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value(message));
    }

    private EndUser endUser() {
        String suffix = UUID.randomUUID().toString();
        return endUserRepository.save(EndUser.builder()
                .name("End User").email("user-" + suffix + "@test").password("secret").fleet(fleet).build());
    }

    private static ParcelStatus parcelStatus(String label) {
        return ParcelStatus.valueOf(label.trim().toUpperCase().replace(' ', '_'));
    }
}