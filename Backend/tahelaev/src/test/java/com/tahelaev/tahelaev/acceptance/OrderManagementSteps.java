package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.PaymentFixture;
import com.tahelaev.tahelaev.CatalogueFixture;
import com.tahelaev.tahelaev.repository.MedicineRepository;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Glue for features/us06_order_management.feature (US06, Jira TG-13).
 * Each scenario creates its own hospital with unique names, so no cleanup is needed.
 */
public class OrderManagementSteps {

    private record Medicine(double weightKg, double price, boolean tempSensitive) {
    }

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
    private RobotRepository robotRepository;

    private Fleet fleet;
    private EndUser endUser;
    private final Map<String, Medicine> catalogue = new HashMap<>();
    private final List<String> cart = new ArrayList<>();
    private String pickup = "Main Pharmacy";
    private String destination = "Rua das Flores 10, Aveiro";
    private boolean urgent;
    private ResultActions response;

    @Given("I am logged in as an End User of {string}")
    public void iAmLoggedInAsAnEndUserOf(String hospital) {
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

        endUser = endUserRepository.save(EndUser.builder()
                .name("End User").email("user-" + suffix + "@test").password("secret").fleet(fleet).build());

        catalogue.put("Insulin pen", new Medicine(0.1, 25.00, true));
    }

    @And("{string} has an active standard robot that carries {double} kg")
    public void hasAnActiveStandardRobot(String hospital, double maxWeight) {
        robotRepository.save(Standard.builder()
                .name("R-01").maxWeight((float) maxWeight).maxSpeedKm(6f).cargoSpaceLiters(20.0)
                .lifecycle(RobotLifecycle.ACTIVE).fleet(fleet).build());
    }

    @Given("the catalogue has {string} \\({double} kg, {double} €) and {string} \\({double} kg, {double} €)")
    public void theCatalogueHas(String first, double firstWeight, double firstPrice,
                                String second, double secondWeight, double secondPrice) {
        catalogue.put(first, new Medicine(firstWeight, firstPrice, false));
        catalogue.put(second, new Medicine(secondWeight, secondPrice, false));
    }

    @When("I add {int} {string} and {int} {string}")
    public void iAddTwoMedicines(int firstQuantity, String first, int secondQuantity, String second) {
        addToCart(first, firstQuantity);
        addToCart(second, secondQuantity);
    }

    @When("I add {int} {string} \\(temperature-sensitive) to my cart")
    public void iAddATemperatureSensitiveMedicine(int quantity, String name) {
        addToCart(name, quantity);
    }

    @Given("{string} has an idle robot ready to deliver")
    public void hasAnIdleRobotReadyToDeliver(String hospital) {
        robotRepository.save(Standard.builder()
                .name("R-IDLE").maxWeight(10f).maxSpeedKm(6f).cargoSpaceLiters(20.0).battery(100f)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.IDLE).fleet(fleet).build());
    }

    @Then("the order has a robot on its way")
    public void theOrderHasARobotOnItsWay() throws Exception {
        response.andExpect(jsonPath("$.robotId").isNotEmpty());
    }

    @And("{string} collects its orders at {string}")
    public void collectsItsOrdersAt(String hospital, String pickupAddress) {
        fleet.setPickupAddress(pickupAddress);
        fleet = fleetRepository.save(fleet);
    }

    @And("I set destination {string} and priority {string}")
    public void iSetDestinationAndPriority(String deliveryAddress, String priority) {
        destination = deliveryAddress;
        urgent = "Urgent".equals(priority);
    }

    /** A tampered client still sends a pickupAddress; the server must ignore it. */
    @And("my request asks for pickup at {string}")
    public void myRequestAsksForPickupAt(String pickupAddress) {
        pickup = pickupAddress;
    }

    @Then("the order is picked up at {string}")
    public void theOrderIsPickedUpAt(String pickupAddress) throws Exception {
        response.andExpect(status().isCreated())
                .andExpect(jsonPath("$.pickupAddress").value(pickupAddress));
    }

    @And("I confirm the order")
    public void iConfirmTheOrder() throws Exception {
        response = mockMvc.perform(post("/api/parcels")
                .contentType(MediaType.APPLICATION_JSON)
                .content(orderJson()));
    }

    @Then("the order is saved with status {string} and total weight {double} kg")
    public void theOrderIsSavedWithStatusAndWeight(String orderStatus, double weight) throws Exception {
        response.andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(orderStatus.toUpperCase()))
                .andExpect(jsonPath("$.weight").value(weight));
    }

    @Then("the cart shows {string}")
    public void theCartShows(String message) throws Exception {
        assertThat(message).isEqualTo("Refrigerated transport required");
        mockMvc.perform(post("/api/pricing/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fleetId": "%s", "distanceKm": 2, "items": [%s]}
                                """.formatted(fleet.getId(), String.join(",", cart))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiresRefrigeration").value(true));
    }

    @Given("{string} has no active refrigerated robot")
    public void hasNoActiveRefrigeratedRobot(String hospital) {
        assertThat(activeRobots()).noneMatch(Refrigerated.class::isInstance);
    }

    @When("I try to confirm an order containing {string}")
    public void iTryToConfirmAnOrderContaining(String name) throws Exception {
        addToCart(name, 1);
        iConfirmTheOrder();
    }

    @Then("the order is rejected with {string}")
    public void theOrderIsRejectedWith(String message) throws Exception {
        response.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(message));
    }

    @Given("the largest active robot in {string} carries {double} kg")
    public void theLargestActiveRobotCarries(String hospital, double maxWeight) {
        assertThat(activeRobots().stream().mapToDouble(Robot::getMaxWeight).max().orElse(0))
                .isEqualTo(maxWeight);
    }

    @When("I confirm an order weighing {double} kg")
    public void iConfirmAnOrderWeighing(double weight) throws Exception {
        catalogue.put("Medical kit", new Medicine(weight, 10.00, false));
        addToCart("Medical kit", 1);
        iConfirmTheOrder();
    }

    @Then("the order is created")
    public void theOrderIsCreated() throws Exception {
        response.andExpect(status().isCreated());
    }

    @When("I confirm an order with an empty cart")
    public void iConfirmAnOrderWithAnEmptyCart() throws Exception {
        cart.clear();
        iConfirmTheOrder();
    }

    @When("I confirm an order with no destination")
    public void iConfirmAnOrderWithNoDestination() throws Exception {
        addToCart("Insulin pen", 1);
        destination = "";
        iConfirmTheOrder();
    }

    @When("I confirm an order with priority {string}")
    public void iConfirmAnOrderWithPriority(String priority) throws Exception {
        catalogue.put("Paracetamol 500 mg", new Medicine(0.1, 3.50, false));
        addToCart("Paracetamol 500 mg", 1);
        urgent = "Urgent".equals(priority);
        iConfirmTheOrder();
        response.andExpect(status().isCreated());
    }

    @Then("the order shows the {string} tag in my order list and in the System Admin's order list")
    public void theOrderShowsTheUrgentTag(String tag) throws Exception {
        assertThat(tag).isEqualTo("Urgent");
        mockMvc.perform(get("/api/parcels/user/{id}", endUser.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].isUrgent").value(true));
        mockMvc.perform(get("/api/parcels/fleet/{id}", fleet.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].isUrgent").value(true));
    }

    private List<Robot> activeRobots() {
        return robotRepository.findByFleetIdAndLifecycle(fleet.getId(), RobotLifecycle.ACTIVE);
    }

    private void addToCart(String name, int quantity) {
        Medicine medicine = catalogue.get(name);
        CatalogueFixture.put(medicineRepository, name, medicine.price(), medicine.weightKg(), medicine.tempSensitive());
        // Only the name and quantity matter: price and weight come from the server's catalogue.
        cart.add("""
                {"name": "%s", "quantity": %d}
                """.formatted(name, quantity));
    }

    private String orderJson() {
        return """
                {"endUserId": "%s", "fleetId": "%s", "pickupAddress": "%s", "deliveryAddress": "%s",
                 "isUrgent": %s, "distanceKm": 2, "items": [%s], "payment": %s}
                """.formatted(endUser.getId(), fleet.getId(), pickup, destination, urgent, String.join(",", cart),
                PaymentFixture.APPROVED_JSON);
    }
}
