package com.tahelaev.e2e.steps;

import com.google.gson.JsonObject;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.tahelaev.e2e.pages.FleetPage;
import com.tahelaev.e2e.pages.OrdersPage;
import com.tahelaev.e2e.pages.PlatformPage;
import com.tahelaev.e2e.pages.SignInPage;
import com.tahelaev.e2e.support.Euro;
import com.tahelaev.e2e.support.Medicine;
import com.tahelaev.e2e.support.Persona;
import com.tahelaev.e2e.support.World;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.time.YearMonth;
import java.util.Map;
import java.util.UUID;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Glue for features/us01_onboard_hospital.feature (onboarding and support) and features/us12_revenue_report.feature. */
public class PlatformSteps {

    private final Page page = World.page();
    private final PlatformPage platform = new PlatformPage(page);
    private final SignInPage signIn = new SignInPage(page);
    private final FleetPage fleet = new FleetPage(page);
    private final OrdersPage orders = new OrdersPage(page);
    private JsonObject arrangedOrder;

    /** Fresh names every scenario: hospital names and emails are unique, and the stack keeps them. */
    private final String suffix = UUID.randomUUID().toString().substring(0, 8);
    private final String hospital = "E2E Hospital " + suffix;
    private final String adminEmail = "e2e-admin-" + suffix + "@example.test";
    private final String adminPassword = "e2e-" + suffix;
    private final String pharmacy = "E2E Pharmacy " + suffix;
    private YearMonth month;

    @When("I onboard a new hospital with its first System Admin")
    public void iOnboardANewHospital() {
        platform.onboard(hospital, pharmacy, "E2E Admin " + suffix, adminEmail, adminPassword);
    }

    @Then("I am told the hospital was created and it is listed with its admin's email and pickup point")
    public void theHospitalIsListed() {
        assertThat(platform.notice("\"" + hospital + "\" created.")).isVisible();
        assertThat(platform.hospital(hospital)).containsText(adminEmail);
        assertThat(platform.hospital(hospital)).containsText("Pickup: " + pharmacy);
        JsonObject stored = World.backDoor().hospitalNamed(hospital);
        assertNotNull(stored, hospital + " was not stored");
        assertAll(
                () -> assertEquals(adminEmail, stored.get("systemAdminEmail").getAsString(), "first System Admin"),
                () -> assertEquals(pharmacy, stored.get("pickupAddress").getAsString(), "pickup point"));
    }

    /** The new admin's own fleet: empty, since nothing was registered in the new hospital yet. */
    @Then("its System Admin can sign in and finds an empty fleet")
    public void itsAdminCanSignIn() {
        signIn.logOutButton().click();
        signIn.submit(adminEmail, adminPassword);
        assertThat(signIn.logOutButton()).isVisible();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1))).hasText("Fleet");
        assertThat(page.getByText("No robots match.")).isVisible();
    }

    @When("I open support for {string}")
    public void iOpenSupportFor(String hospital) {
        platform.openSupport(hospital);
        assertThat(platform.supportHeading(hospital)).isVisible();
    }

    /** Support is for looking: no way to register, move through the lifecycle, pause or delete a robot. */
    @Then("I see its robot {string} without any way to change it")
    public void iSeeItsRobotWithoutAnyWayToChangeIt(String robot) {
        assertThat(fleet.row(robot)).isVisible();
        assertThat(fleet.lifecycleMenu(robot)).isDisabled();
        assertThat(fleet.row(robot).getByRole(AriaRole.BUTTON)).hasCount(0);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register robot")))
                .hasCount(0);
    }

    @Then("I see {string}'s order among its active orders")
    public void iSeeTheOrderAmongItsActiveOrders(String persona) {
        assertThat(orders.row(arrangedOrder.get("trackingCode").getAsString())).isVisible();
    }

    @Then("I do not see the other hospital's robot {string}")
    public void iDoNotSeeTheOtherHospitalsRobot(String robot) {
        assertThat(fleet.row(robot)).hasCount(0);
    }

    @Given("{string} has an order waiting to be delivered")
    public void hasAnOrderWaitingToBeDelivered(String persona) {
        arrangedOrder = World.backDoor().createOrder(Persona.named(persona), Map.of(Medicine.PARACETAMOL, 1));
    }

    /** The report counts delivered orders only, so one goes all the way through (US12). */
    @Given("Hospital Aveiro delivered an order this month")
    public void hospitalAveiroDeliveredAnOrder() {
        JsonObject order = World.backDoor().createOrder(Persona.MARIA_SILVA, Map.of(Medicine.PARACETAMOL, 2));
        order = World.backDoor().assigned(order);
        World.backDoor().changeStatus(order, "IN_TRANSIT");
        World.backDoor().changeStatus(order, "DELIVERED");
    }

    @When("I generate the revenue report of {string} for this month")
    public void iGenerateTheReport(String hospitalName) {
        month = YearMonth.now();
        platform.openRevenue();
        platform.generateReport(hospitalName, month.toString());
    }

    /** The figures must be the ones the server computed for that hospital and month (US12). */
    @Then("the report shows the robots used, robot fees, platform revenue and total of Hospital Aveiro")
    public void theReportShowsTheFigures() {
        JsonObject report = World.backDoor().monthlyReport(Persona.Hospital.AVEIRO, month.getYear(),
                month.getMonthValue());
        assertTrue(report.get("totalAmount").getAsDouble() > 0, "precondition: a report with something in it");
        assertThat(platform.figure("robots used")).containsText(String.valueOf(report.get("robotsUsed").getAsInt()));
        assertThat(platform.figure("robot fees")).containsText(Euro.amount(report.get("robotFees").getAsDouble()));
        assertThat(platform.figure("platform % revenue"))
                .containsText(Euro.amount(report.get("platformPercentageRevenue").getAsDouble()));
        assertThat(platform.figure("total")).containsText(Euro.amount(report.get("totalAmount").getAsDouble()));
    }
}
