package com.tahelaev.e2e.steps;

import com.google.gson.JsonObject;
import com.microsoft.playwright.options.AriaRole;
import com.tahelaev.e2e.pages.AlertsPage;
import com.tahelaev.e2e.pages.FleetPage;
import com.tahelaev.e2e.support.Medicine;
import com.tahelaev.e2e.support.BackDoor;
import com.tahelaev.e2e.support.Persona;
import com.tahelaev.e2e.support.World;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.Map;
import java.util.UUID;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Glue for features/us11_live_fleet.feature. The signed-in user is the System Admin of Hospital Aveiro. */
public class LiveFleetSteps {

    private static final Persona.Hospital MY_HOSPITAL = Persona.Hospital.AVEIRO;
    private static final Persona ME = Persona.ADMIN_AVEIRO;

    private final AlertsPage alerts = new AlertsPage(World.page());
    private final FleetPage fleet = new FleetPage(World.page());

    private static final double PAUSE_WATCH_MS = 6000;

    private String robotName;
    private JsonObject order;

    @Given("an active robot of my hospital reports a battery of {int} %")
    public void anActiveRobotReportsABatteryOf(int battery) {
        // An activated robot an earlier scenario left takes no orders while out of service; reuse it if there is one.
        JsonObject robot = World.backDoor().activatedTestRobotWithoutAlerts(MY_HOSPITAL);
        if (robot == null) {
            robotName = BackDoor.TEST_ROBOT_PREFIX + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
            robot = World.backDoor().registerRobot(MY_HOSPITAL, robotName, "STANDARD", 10);
        }
        robotName = robot.get("name").getAsString();
        String id = robot.get("id").getAsString();
        if (!"ACTIVE".equals(robot.get("lifecycle").getAsString())) {
            World.backDoor().changeLifecycle(MY_HOSPITAL, id, "ACTIVE");
        }
        World.backDoor().reportBattery(MY_HOSPITAL, id, battery);
    }

    @Given("one of my hospital's robots is on its way with an order")
    public void oneOfMyRobotsIsOnItsWay() {
        order = World.backDoor().assigned(
                World.backDoor().createOrder(Persona.MARIA_SILVA, Map.of(Medicine.PARACETAMOL, 1)));
        String robotId = order.get("robotId").getAsString();
        JsonObject robot = World.backDoor().robot(MY_HOSPITAL, robotId);
        assertEquals("EN_ROUTE", robot.get("status").getAsString(), "precondition: the robot is on its way");
        robotName = robot.get("name").getAsString();
    }

    /** As the robot (or the simulator) reports it: picked up at the pharmacy, then handed over. */
    @When("it delivers the order")
    public void itDeliversTheOrder() {
        World.backDoor().advanceTo(order, "DELIVERED");
    }

    @When("I open the alerts")
    public void iOpenTheAlerts() {
        alerts.open();
    }

    @When("I acknowledge the alert about that robot")
    public void iAcknowledgeTheAlert() {
        alerts.acknowledge(robotName);
    }

    @When("I pause that robot")
    public void iPauseThatRobot() {
        fleet.open();
        fleet.button(robotName, "Pause").click();
    }

    @When("I resume it")
    public void iResumeIt() {
        fleet.button(robotName, "Resume").click();
    }

    @Then("I see an open {string} alert about that robot, at {int} %")
    public void iSeeAnOpenAlert(String type, int battery) {
        assertThat(alerts.alertAbout(robotName)).containsText(type);
        assertThat(alerts.alertAbout(robotName)).containsText(battery + " %");
        assertThat(alerts.alertAbout(robotName).getByRole(AriaRole.BUTTON))
                .hasText("Acknowledge");
    }

    @Then("the alert leaves the open alerts and is in the history as acknowledged by me")
    public void theAlertIsAcknowledged() {
        assertThat(alerts.alertAbout(robotName)).hasCount(0);
        alerts.showHistory();
        assertThat(alerts.alertAbout(robotName)).containsText("acknowledged");
        JsonObject stored = World.backDoor().alertMentioning(MY_HOSPITAL, robotName);
        assertNotNull(stored, "no stored alert mentions " + robotName);
        assertAll(
                () -> assertTrue(stored.get("acknowledged").getAsBoolean(), "acknowledged"),
                () -> assertEquals(ME.id, stored.get("acknowledgedById").getAsString(), "acknowledged by"));
    }

    @Then("the fleet shows it as paused, with a way to resume it")
    public void theFleetShowsItPaused() {
        assertThat(fleet.row(robotName)).containsText("Paused");
        assertThat(fleet.button(robotName, "Resume")).isVisible();
        assertEquals("PAUSED", World.backDoor().robotNamed(MY_HOSPITAL, robotName).get("status").getAsString());
    }

    /** US09 / BR11: a robot that delivered its order is offered to the next one. */
    @Then("the fleet shows it idle again, carrying no order")
    public void theFleetShowsItIdleAgain() {
        fleet.open();
        assertThat(fleet.row(robotName)).containsText("Idle");
        JsonObject robot = World.backDoor().robotNamed(MY_HOSPITAL, robotName);
        assertAll(
                () -> assertEquals("IDLE", robot.get("status").getAsString(), "robot status"),
                () -> assertTrue(robot.get("currentParcelId") == null || robot.get("currentParcelId").isJsonNull(),
                        "robot still carries order " + robot.get("currentParcelId")));
    }

    /**
     * US11: pausing stops the robot itself, not only its status. Checking that something does not happen needs time
     * to pass, so the robot is watched for {@link #PAUSE_WATCH_MS}: a robot that reports its position every few
     * seconds (the fleet simulator does every 2 s) would have moved by then.
     */
    @Then("while it is paused it stays where it is and its order makes no progress")
    public void whilePausedItStaysPut() {
        JsonObject robotBefore = World.backDoor().robotNamed(MY_HOSPITAL, robotName);
        String orderBefore = World.backDoor().adminRead(order).get("status").getAsString();
        World.page().waitForTimeout(PAUSE_WATCH_MS);
        JsonObject robotAfter = World.backDoor().robotNamed(MY_HOSPITAL, robotName);
        JsonObject orderAfter = World.backDoor().adminRead(order);
        assertAll(
                () -> assertEquals("PAUSED", robotAfter.get("status").getAsString(), "robot status"),
                () -> assertEquals(robotBefore.get("location"), robotAfter.get("location"), "robot position"),
                () -> assertEquals(orderBefore, orderAfter.get("status").getAsString(), "order status"),
                () -> assertTrue(BackDoor.hasRobot(orderAfter), "the order lost its robot while it was paused"));
    }

    @Then("the fleet shows it on its way again")
    public void theFleetShowsItOnItsWayAgain() {
        assertThat(fleet.row(robotName)).containsText("En route");
        assertThat(fleet.button(robotName, "Pause")).isVisible();
        assertEquals("EN_ROUTE", World.backDoor().robotNamed(MY_HOSPITAL, robotName).get("status").getAsString());
    }
}
