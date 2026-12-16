package com.tahelaev.e2e.steps;

import com.google.gson.JsonObject;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.tahelaev.e2e.pages.OrderPage;
import com.tahelaev.e2e.pages.OrdersPage;
import com.tahelaev.e2e.support.BackDoor;
import com.tahelaev.e2e.support.Medicine;
import com.tahelaev.e2e.support.Persona;
import com.tahelaev.e2e.support.World;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.Map;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Glue for features/us08_cancel_order.feature. The signed-in patient is Ana Pereira (see the Background), a patient
 * of Hospital Coimbra: its robots are not driven by the fleet simulator, so an order stays assigned until the
 * scenario reports the pickup. A simulated robot leaves the pharmacy as soon as it is assigned.
 */
public class CancelOrderSteps {

    private static final Persona ME = Persona.ANA_PEREIRA;
    /** More than the demo hospital's refrigerated robots, plus any a scenario activated. */
    private static final int MAX_ORDERS_TO_FILL_THE_FLEET = 10;
    /** How the order page shows when a step was reached, e.g. "10/12/2026, 16:05" (en-GB, short). */
    private static final Pattern TIMESTAMP = Pattern.compile("\\d{2}/\\d{2}/\\d{4}, \\d{2}:\\d{2}");

    private final OrdersPage orders = new OrdersPage(World.page());
    private final OrderPage orderPage = new OrderPage(World.page());

    private JsonObject order;
    private String robotId;

    /**
     * Orders are dispatched as soon as they are placed (US09), so an order only waits when no robot can take it.
     * Insulin needs a refrigerated robot (BR4): insulin orders are placed until the hospital's refrigerated robots
     * are all taken and one is left waiting. The others are cancelled after the scenario (see World).
     */
    @Given("I have an order waiting for a robot")
    public void iHaveAnOrderWaitingForARobot() {
        for (int placed = 0; placed < MAX_ORDERS_TO_FILL_THE_FLEET; placed++) {
            order = World.backDoor().createOrder(ME, Map.of(Medicine.INSULINA_GLARGINA, 1));
            if (!BackDoor.hasRobot(order)) {
                assertEquals("CREATED", order.get("status").getAsString(), "precondition: waiting for a robot");
                return;
            }
        }
        throw new IllegalStateException("Every insulin order found a refrigerated robot: start from a fresh stack");
    }

    @Given("I have an order assigned to a robot")
    public void iHaveAnOrderAssignedToARobot() {
        order = World.backDoor().assigned(World.backDoor().createOrder(ME, Map.of(Medicine.PARACETAMOL, 1)));
        robotId = order.get("robotId").getAsString();
        assertEquals("ASSIGNED", order.get("status").getAsString(), "precondition: a robot is assigned");
    }

    @Given("I have the order's page open")
    public void iHaveTheOrdersPageOpen() {
        orders.open();
        orders.openOrderWithLiveUpdates(trackingCode());
        assertThat(orderPage.cancelButton()).isVisible();
    }

    @When("I open the order and cancel it")
    public void iOpenTheOrderAndCancelIt() {
        orders.open();
        orders.openOrder(trackingCode());
        orderPage.cancelAndConfirm();
    }

    @When("the robot picks the order up")
    public void theRobotPicksTheOrderUp() {
        World.backDoor().advanceTo(order, "IN_TRANSIT");
    }

    @Then("the order page says the order is cancelled and offers no cancellation")
    public void thePageSaysCancelled() {
        assertThat(orderPage.statusNotice()).hasText("This order is cancelled.");
        // Checked after the notice: the page has re-rendered with the cancelled order by now.
        assertThat(orderPage.cancelButton()).hasCount(0);
    }

    @Then("the order is stored as cancelled")
    public void theOrderIsStoredAsCancelled() {
        assertEquals("CANCELLED", World.backDoor().order(ME, order).get("status").getAsString());
    }

    @Then("its robot is available again")
    public void itsRobotIsAvailableAgain() {
        JsonObject robot = World.backDoor().robot(ME.hospital, robotId);
        assertAll(
                () -> assertEquals("IDLE", robot.get("status").getAsString(), "robot status"),
                () -> assertTrue(robot.get("currentParcelId") == null || robot.get("currentParcelId").isJsonNull(),
                        "robot still carries order " + robot.get("currentParcelId")));
    }

    /** US08 / SLO6: a status change reaches an open order page within 5 seconds, without reloading. */
    @Then("within {int} seconds the page shows the order in transit, with the time it was picked up")
    public void withinSecondsThePageShowsInTransit(int seconds) {
        assertThat(orderPage.timelineStep("In transit")).containsText(TIMESTAMP,
                new LocatorAssertions.ContainsTextOptions().setTimeout(seconds * 1000.0));
    }

    /** BR5 holds on the server too, not only in the page: a cancellation sent anyway is refused and changes nothing. */
    @Then("cancelling it anyway is refused with {string}")
    public void cancellingItAnywayIsRefused(String message) {
        APIResponse answer = World.backDoor().tryToCancel(ME, order);
        assertAll(
                () -> assertFalse(answer.ok(), "the cancellation was accepted: " + answer.status()),
                () -> assertTrue(answer.text().contains(message), "answer: " + answer.text()),
                () -> assertEquals("IN_TRANSIT", World.backDoor().order(ME, order).get("status").getAsString(),
                        "status after the refused cancellation"));
    }

    @Then("the page no longer offers to cancel the order")
    public void thePageNoLongerOffersToCancel() {
        assertThat(orderPage.cancelButton()).hasCount(0);
    }

    private String trackingCode() {
        return order.get("trackingCode").getAsString();
    }
}
