package com.tahelaev.e2e.steps;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.tahelaev.e2e.pages.NewOrderPage;
import com.tahelaev.e2e.pages.OrderPage;
import com.tahelaev.e2e.pages.OrdersPage;
import com.tahelaev.e2e.support.BackDoor;
import com.tahelaev.e2e.support.Br7;
import com.tahelaev.e2e.support.Euro;
import com.tahelaev.e2e.support.Medicine;
import com.tahelaev.e2e.support.Persona;
import com.tahelaev.e2e.support.World;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Glue for features/us06_place_order.feature and features/us08_my_orders.feature. */
public class OrderSteps {

    /** The patient of features/us06_place_order.feature (see its Background). */
    private static final Persona ME = Persona.MARIA_SILVA;

    private final NewOrderPage newOrder = new NewOrderPage(World.page());
    private final OrdersPage orders = new OrdersPage(World.page());
    private final OrderPage order = new OrderPage(World.page());

    private final Map<Medicine, Integer> cart = new HashMap<>();
    private double previewedTotal;
    private String destination;
    private Set<Long> openBeforeConfirming;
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

    /**
     * The page prices a destination only once the field loses focus, so the price on the confirm button may still
     * be the previous destination's for a moment: wait until it shows what the server quotes for the new one
     * (US07, BR7). Two destinations may well be the same distance away, so the route alone cannot tell them apart.
     */
    @When("the price is worked out for that destination")
    public void thePriceIsWorkedOutForThatDestination() {
        JsonObject quote = World.backDoor().priceQuote(ME, cart, destination);
        Br7 expected = Br7.assertQuoteFollowsBr7(quote, ME.hospital, cart);
        assertThat(newOrder.routeDistance()).hasText("Route from the pharmacy: " + km(quote) + " km");
        assertThat(newOrder.confirmButton()).containsText(Euro.amount(expected.total().doubleValue()));
    }

    @When("I remove {int} {string} from my cart")
    public void iRemoveFromMyCart(int quantity, String medicine) {
        Medicine m = Medicine.named(medicine);
        newOrder.remove(quantity, m);
        cart.merge(m, -quantity, Integer::sum);
        cart.values().removeIf(q -> q <= 0);
    }

    @When("I mark the order as urgent")
    public void iMarkTheOrderAsUrgent() {
        newOrder.markUrgent();
    }

    /** Remembers the patient's open orders, so that a refused order can be shown not to have been stored. */
    @When("I confirm the order")
    public void iConfirmTheOrder() {
        openBeforeConfirming = World.backDoor().openOrders(Persona.MARIA_SILVA).keySet();
        newOrder.confirm();
    }

    /** The form starts from the address the patient registered with (US06), which the session carries (US02). */
    @When("the destination is already my address {string}")
    public void theDestinationIsAlreadyMyAddress(String address) {
        assertThat(newOrder.destination()).hasValue(address);
        destination = address;
    }

    /** The hospital's pharmacy, as the hospital was set up (docker/init.sql), not merely what the server says. */
    @When("it will be collected at my hospital's pharmacy")
    public void itWillBeCollectedAt() {
        assertThat(newOrder.pickupPoint()).hasText(ME.hospital.pharmacy);
    }

    /**
     * The price on the button must be BR7's for the cart as it is now: waiting for it also keeps a price still
     * showing for an earlier cart or destination from being taken for the one confirmed (US07).
     */
    @When("I confirm the order at the price shown")
    public void iConfirmAtThePriceShown() {
        String address = destination != null ? destination : ME.address;
        Br7 expected = Br7.assertQuoteFollowsBr7(World.backDoor().priceQuote(ME, cart, address), ME.hospital, cart);
        assertThat(newOrder.confirmButton()).containsText(Euro.amount(expected.total().doubleValue()));
        previewedTotal = newOrder.previewedTotal();
        newOrder.confirm();
    }

    @When("I open my orders")
    public void iOpenMyOrders() {
        orders.open();
    }

    @When("I open my hospital's orders")
    public void iOpenMyHospitalsOrders() {
        orders.openHospitalOrders();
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

    /**
     * US07: the preview shows each part of the price the server quotes for the cart as it is now, and the parts add
     * up to the total.
     */
    @Then("the price preview itemizes what the server quotes for my cart")
    public void thePricePreviewItemizesTheQuote() {
        String address = destination != null ? destination : ME.address;
        JsonObject quote = World.backDoor().priceQuote(ME, cart, address);
        // The quote itself must follow BR7, or the page would only be checked against a wrong price.
        Br7 expected = Br7.assertQuoteFollowsBr7(quote, ME.hospital, cart);

        assertThat(newOrder.priceLine("Total")).containsText(Euro.amount(expected.total().doubleValue()));
        assertThat(newOrder.priceLine("Medicines")).containsText(Euro.amount(expected.medicines().doubleValue()));
        assertThat(newOrder.priceLine("Transport")).containsText(Euro.amount(expected.transport().doubleValue()));
        assertThat(newOrder.priceLine("Transport")).containsText(km(quote) + " km");
        assertThat(newOrder.priceLine("Transport")).containsText(Euro.amount(expected.kmRate().doubleValue()));
        assertThat(newOrder.priceLine("Hospital fee")).containsText(Euro.amount(expected.hospitalFee().doubleValue()));
        assertThat(newOrder.priceLine("Platform fee")).containsText(Euro.amount(expected.platformFee().doubleValue()));
    }

    /** BR3 is checked when the order is placed: nothing is stored for a refused order. */
    @Then("no order was placed")
    public void noOrderWasPlaced() {
        assertEquals(openBeforeConfirming, World.backDoor().openOrders(Persona.MARIA_SILVA).keySet());
    }

    @Then("the order is marked urgent on its page, in my orders and where it is stored")
    public void theOrderIsMarkedUrgent() {
        assertThat(World.page().getByText("Urgent", new Page.GetByTextOptions().setExact(true))).isVisible();
        orders.open();
        assertThat(orders.row(trackingCode).getByText("Urgent", new Locator.GetByTextOptions().setExact(true)))
                .isVisible();
        assertTrue(World.backDoor().orderByTrackingCode(Persona.MARIA_SILVA, trackingCode).get("isUrgent")
                .getAsBoolean(), "stored as urgent");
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
        Persona me = ME;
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
                        "total price frozen at confirmation"),
                () -> Br7.assertStoredCostFollowsBr7(stored.getAsJsonObject("deliveryCost"), me.hospital, cart));
    }

    /** US09: dispatch runs when the order is placed, so the confirmed order already has its robot. */
    @Then("a robot of my hospital was assigned to it as soon as I confirmed")
    public void aRobotWasAssignedAsSoonAsIConfirmed() {
        Persona me = Persona.MARIA_SILVA;
        JsonObject stored = World.backDoor().orderByTrackingCode(me, trackingCode);
        assertTrue(BackDoor.hasRobot(stored), "no robot was assigned to " + trackingCode);
        String robotId = stored.get("robotId").getAsString();
        List<String> history = new ArrayList<>();
        stored.getAsJsonArray("statusHistory").forEach(change ->
                history.add(change.getAsJsonObject().get("status").getAsString()));
        assertAll(
                // A simulated robot may already have left with it: the order went through ASSIGNED either way.
                () -> assertTrue(history.contains("ASSIGNED"), "status history " + history),
                () -> assertTrue(List.of("ASSIGNED", "IN_TRANSIT", "DELIVERED").contains(stored.get("status").getAsString()),
                        "status " + stored.get("status")),
                // Only a robot of her hospital is found through the hospital's fleet (BR10).
                () -> assertEquals(robotId, World.backDoor().robot(me.hospital, robotId).get("id").getAsString(),
                        "robot of " + me.hospital));
        // The order page names the robot (by its name and/or the start of its id), not "Waiting for a robot".
        assertThat(order.robot()).containsText(robotId.substring(0, 8));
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

    /** A distance as the page writes it, e.g. "4.4" or "12". */
    private static String km(JsonObject quote) {
        return quote.get("distanceKm").getAsBigDecimal().stripTrailingZeros().toPlainString();
    }
}
