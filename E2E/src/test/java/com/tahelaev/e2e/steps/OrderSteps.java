package com.tahelaev.e2e.steps;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.tahelaev.e2e.pages.NewOrderPage;
import com.tahelaev.e2e.pages.OrderPage;
import com.tahelaev.e2e.pages.OrdersPage;
import com.tahelaev.e2e.support.BackDoor;
import com.tahelaev.e2e.support.Medicine;
import com.tahelaev.e2e.support.Persona;
import com.tahelaev.e2e.support.World;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.HashMap;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Glue for features/us06_place_order.feature and features/us08_my_orders.feature. */
public class OrderSteps {

    private final NewOrderPage newOrder = new NewOrderPage(World.page());
    private final OrdersPage orders = new OrdersPage(World.page());
    private final OrderPage order = new OrderPage(World.page());

    private final Map<Medicine, Integer> cart = new HashMap<>();
    private double previewedTotal;
    private String destination;
    private String trackingCode;
    private String pickupCode;
    /** An order arranged through the back door, by persona name. */
    private final Map<String, JsonObject> arranged = new HashMap<>();

    // ---- Arrange (back door) ----

    @Given("{string} has an order with {int} {string}")
    public void hasAnOrderWith(String persona, int quantity, String medicine) {
        arranged.put(persona, World.backDoor().createOrder(Persona.named(persona), Map.of(Medicine.named(medicine), quantity)));
    }

    /** A tampered request: signed in as one patient, the body names another patient and her hospital (BR10). */
    @Given("{string} places an order naming {string} as the patient")
    public void placesAnOrderNaming(String caller, String named) {
        arranged.put(caller, World.backDoor().createOrderNaming(Persona.named(caller), Persona.named(named),
                Map.of(Medicine.IBUPROFENO, 1)));
    }

    // ---- Act (browser) ----

    @When("I add {int} {string} to my cart")
    public void iAddToMyCart(int quantity, String medicine) {
        Medicine m = Medicine.named(medicine);
        newOrder.add(quantity, m);
        cart.merge(m, quantity, Integer::sum);
    }

    @When("I add {int} {string} and {int} {string} to my cart")
    public void iAddTwoMedicines(int firstQuantity, String first, int secondQuantity, String second) {
        iAddToMyCart(firstQuantity, first);
        iAddToMyCart(secondQuantity, second);
    }

    @When("I have it delivered to {string}")
    public void iHaveItDeliveredTo(String address) {
        destination = address;
        newOrder.deliverTo(address);
    }

    /** The form starts from the address the patient registered with (US06), which the session carries (US02). */
    @When("the destination is already my address {string}")
    public void theDestinationIsAlreadyMyAddress(String address) {
        assertThat(newOrder.destination()).hasValue(address);
        destination = address;
    }

    @When("it will be collected at my hospital's pharmacy {string}")
    public void itWillBeCollectedAt(String pharmacy) {
        assertThat(newOrder.pickupPoint()).hasText(pharmacy);
    }

    @When("I confirm the order at the price shown")
    public void iConfirmAtThePriceShown() {
        previewedTotal = newOrder.previewedTotal();
        newOrder.confirm();
    }

    @When("I open my orders")
    public void iOpenMyOrders() {
        orders.open();
    }

    @When("I open {string}'s order from my orders")
    public void iOpenTheOrderFromMyOrders(String persona) {
        orders.open();
        orders.openOrder(arranged.get(persona).get("trackingCode").getAsString());
    }

    @When("I track {string}'s order by its tracking code")
    public void iTrackTheOrderByItsTrackingCode(String persona) {
        orders.open();
        orders.track(arranged.get(persona).get("trackingCode").getAsString());
    }

    // ---- Assert ----

    @Then("I am told {string}")
    public void iAmTold(String message) {
        assertThat(World.page().getByText(message)).isVisible();
    }

    @Then("I see the confirmation with my tracking code and pickup code")
    public void iSeeTheConfirmation() {
        String[] codes = newOrder.confirmedCodes();
        trackingCode = codes[0];
        pickupCode = codes[1];
        // After confirming, the app opens the new order.
        assertThat(order.heading(trackingCode)).isVisible();
        assertThat(order.pickupCode(pickupCode)).isVisible();
    }

    /**
     * Checked through the back door: what was stored is the requirement (US06), and the price frozen at
     * confirmation must be the one the patient agreed to (US07).
     */
    @Then("the order is stored for me with those medicines and that destination, a total weight of {double} kg and the price I was shown")
    public void theOrderIsStored(double weightKg) {
        Persona me = Persona.MARIA_SILVA;
        JsonObject stored = World.backDoor().orderByTrackingCode(me, trackingCode);

        Map<String, Integer> storedItems = new HashMap<>();
        for (JsonElement item : stored.getAsJsonArray("items")) {
            JsonObject i = item.getAsJsonObject();
            storedItems.put(i.get("name").getAsString(), i.get("quantity").getAsInt());
        }
        Map<String, Integer> expectedItems = new HashMap<>();
        cart.forEach((medicine, quantity) -> expectedItems.put(medicine.displayName, quantity));

        assertAll(
                () -> assertEquals(me.id, stored.get("endUserId").getAsString(), "owner"),
                () -> assertEquals(pickupCode, stored.get("pickupCode").getAsString(), "pickup code"),
                () -> assertEquals(expectedItems, storedItems, "medicines"),
                () -> assertEquals(destination, stored.get("deliveryAddress").getAsString(), "destination"),
                () -> assertEquals(me.hospital.pharmacy, stored.get("pickupAddress").getAsString(), "pickup point"),
                () -> assertEquals(weightKg, stored.get("weight").getAsDouble(), 0.001, "total weight"),
                () -> assertEquals(previewedTotal,
                        stored.getAsJsonObject("deliveryCost").get("totalAmount").getAsDouble(), 0.005,
                        "total price frozen at confirmation"));
    }

    /** US09: dispatch runs when the order is placed, so the confirmed order already has its robot. */
    @Then("a robot of my hospital was assigned to it as soon as I confirmed")
    public void aRobotWasAssignedAsSoonAsIConfirmed() {
        Persona me = Persona.MARIA_SILVA;
        JsonObject stored = World.backDoor().orderByTrackingCode(me, trackingCode);
        assertTrue(BackDoor.hasRobot(stored), "no robot was assigned to " + trackingCode);
        String robotId = stored.get("robotId").getAsString();
        assertAll(
                () -> assertEquals("ASSIGNED", stored.get("status").getAsString(), "status"),
                // Only a robot of her hospital is found through the hospital's fleet (BR10).
                () -> assertEquals(robotId, World.backDoor().robot(me.hospital, robotId).get("id").getAsString(),
                        "robot of " + me.hospital));
        // The order page names the robot by the start of its id, instead of "Waiting for a robot".
        assertThat(order.robot()).hasText(robotId.substring(0, 8));
    }

    @Then("I see the order's tracking code, pickup code and medicines")
    public void iSeeTheOrder() {
        JsonObject placed = arranged.values().iterator().next();
        String code = placed.get("trackingCode").getAsString();
        JsonObject item = placed.getAsJsonArray("items").get(0).getAsJsonObject();
        assertThat(order.heading(code)).isVisible();
        assertThat(order.pickupCode(placed.get("pickupCode").getAsString())).isVisible();
        assertThat(order.medicineLine(item.get("quantity").getAsInt(), item.get("name").getAsString())).isVisible();
    }

    /** BR10: the server answers 404, so the order's existence is not revealed either. */
    @Then("I am told {string} and the order does not open")
    public void iAmToldAndTheOrderDoesNotOpen(String message) {
        String code = arranged.values().iterator().next().get("trackingCode").getAsString();
        assertThat(World.page().getByText(message)).isVisible();
        assertThat(order.heading(code)).hasCount(0);
    }

    @Then("I see that order in my list")
    public void iSeeThatOrderInMyList() {
        assertThat(orders.row(arranged.values().iterator().next().get("trackingCode").getAsString())).isVisible();
    }

    /** BR10: the server trusts the session, not the ids in the body. */
    @Then("it is stored as {string}'s order at her own hospital")
    public void itIsStoredAsTheOrderAtHerOwnHospital(String persona) {
        Persona me = Persona.named(persona);
        JsonObject stored = World.backDoor().order(me, arranged.values().iterator().next());
        assertAll(
                () -> assertEquals(me.id, stored.get("endUserId").getAsString(), "owner"),
                () -> assertEquals(me.hospital.fleetId, stored.get("fleetId").getAsString(), "hospital"));
    }

    /**
     * BR10. The list must have loaded before "not listed" means anything, so the patient's own order is awaited
     * first: otherwise the assertion would pass on an empty or still-loading page.
     */
    @Then("I see {string}'s order but not {string}'s")
    public void iSeeOneOrderButNotTheOther(String mine, String someoneElses) {
        assertThat(orders.row(arranged.get(mine).get("trackingCode").getAsString())).isVisible();
        assertThat(orders.row(arranged.get(someoneElses).get("trackingCode").getAsString())).hasCount(0);
    }
}
