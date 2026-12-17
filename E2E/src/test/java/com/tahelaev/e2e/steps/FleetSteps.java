package com.tahelaev.e2e.steps;

import com.google.gson.JsonObject;
import com.tahelaev.e2e.pages.FleetPage;
import com.tahelaev.e2e.support.BackDoor;
import com.tahelaev.e2e.support.Persona;
import com.tahelaev.e2e.support.World;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.UUID;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Glue for features/us03_us04_fleet.feature. The signed-in user is the System Admin of Hospital Aveiro. */
public class FleetSteps {

    private static final Persona.Hospital MY_HOSPITAL = Persona.Hospital.AVEIRO;

    private final FleetPage fleet = new FleetPage(World.page());

    /**
     * A fresh name for a robot the scenario registers: names are unique within a hospital and the stack keeps them.
     * A scenario that only needs a registered robot takes one an earlier scenario left instead.
     */
    private String robotName = BackDoor.TEST_ROBOT_PREFIX + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

    @Given("my hospital has a robot that was registered but never activated")
    public void myHospitalHasARegisteredRobot() {
        JsonObject robot = World.backDoor().registeredTestRobot(MY_HOSPITAL);
        if (robot == null) {
            robot = World.backDoor().registerRobot(MY_HOSPITAL, robotName, "STANDARD", 10);
        }
        robotName = robot.get("name").getAsString();
        assertEquals("REGISTERED", robot.get("lifecycle").getAsString(), "precondition");
    }

    @When("I open the fleet")
    public void iOpenTheFleet() {
        fleet.open();
    }

    @When("I register a {string} robot that carries {string} kg")
    public void iRegisterARobot(String type, String payloadKg) {
        fleet.open();
        fleet.register(robotName, type, payloadKg);
    }

    @When("I activate it")
    public void iActivateIt() {
        fleet.open();
        fleet.moveTo(robotName, "Active");
    }

    @When("I delete it")
    public void iDeleteIt() {
        fleet.open();
        fleet.deleteAndConfirm(robotName);
    }

    @Then("the fleet lists it as a {string} robot carrying {string} kg, not yet activated")
    public void theFleetListsIt(String type, String payloadKg) {
        assertThat(fleet.row(robotName)).containsText(type);
        assertThat(fleet.row(robotName)).containsText(payloadKg + " kg");
        assertThat(fleet.lifecycleMenu(robotName)).hasValue("REGISTERED");
    }

    /** What was stored is the requirement: the robot belongs to my hospital and starts out Registered (US03). */
    @Then("it is stored in my hospital as a registered {string} robot carrying {double} kg")
    public void itIsStored(String type, double payloadKg) {
        JsonObject stored = World.backDoor().robotNamed(MY_HOSPITAL, robotName);
        assertNotNull(stored, "robot " + robotName + " was not stored in " + MY_HOSPITAL);
        assertAll(
                () -> assertEquals(type, stored.get("robotType").getAsString(), "type"),
                () -> assertEquals(payloadKg, stored.get("maxWeight").getAsDouble(), 0.001, "payload"),
                () -> assertEquals("REGISTERED", stored.get("lifecycle").getAsString(), "lifecycle"));
    }

    /** BR6: the menu offers only the states an Active robot may move to. */
    @Then("it is active and can only be taken out of service or retired")
    public void itIsActive() {
        assertThat(fleet.lifecycleMenu(robotName)).hasValue("ACTIVE");
        assertThat(fleet.lifecycleChoices(robotName)).hasText(new String[] {"Active", "→ Out of service", "→ Retired"});
        assertEquals("ACTIVE", World.backDoor().robotNamed(MY_HOSPITAL, robotName).get("lifecycle").getAsString());
    }

    @Then("it can no longer be deleted")
    public void itCanNoLongerBeDeleted() {
        assertThat(fleet.deleteButton(robotName)).hasCount(0);
    }

    @Then("it is no longer in my fleet")
    public void itIsNoLongerInMyFleet() {
        assertThat(fleet.row(robotName)).hasCount(0);
        assertNull(World.backDoor().robotNamed(MY_HOSPITAL, robotName), "robot still stored");
    }

    /**
     * BR10. The list must have loaded before "not listed" means anything, so one of my own robots is awaited
     * first: otherwise the assertion would pass on an empty or still-loading page.
     */
    @Then("I see my hospital's robot {string} but not the other hospital's robot {string}")
    public void iSeeOnlyMyHospitalsRobots(String mine, String theirs) {
        assertThat(fleet.row(mine)).isVisible();
        assertThat(fleet.row(theirs)).hasCount(0);
    }
}
