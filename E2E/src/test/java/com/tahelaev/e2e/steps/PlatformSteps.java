package com.tahelaev.e2e.steps;

import com.google.gson.JsonObject;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.tahelaev.e2e.pages.FleetPage;
import com.tahelaev.e2e.pages.OrdersPage;
import com.tahelaev.e2e.pages.PlatformPage;
import com.tahelaev.e2e.pages.SignInPage;
import com.tahelaev.e2e.support.Br7;
import com.tahelaev.e2e.support.Euro;
import com.tahelaev.e2e.support.Medicine;
import com.tahelaev.e2e.support.Persona;
import com.tahelaev.e2e.support.World;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import java.util.Set;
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
    private JsonObject reportBefore;
    private JsonObject deliveredOrder;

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

    /** The name comes from the server: a hospital onboarded through US01 is not in any list the web app ships with. */
    @Then("its System Admin sees the new hospital's name in the menu and on its orders")
    public void itsAdminSeesTheHospitalName() {
        assertThat(page.getByRole(AriaRole.COMPLEMENTARY)).containsText(hospital);
        assertThat(page.getByRole(AriaRole.COMPLEMENTARY)).not().containsText("Unknown hospital");
        orders.openHospitalOrders();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Orders · " + hospital)))
                .isVisible();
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

    /**
     * The report counts delivered orders only, so one goes all the way through (US12). The month's report is read
     * before and after, so that what this delivery adds to it can be checked whatever the month already held.
     */
    @Given("Hospital Aveiro delivered an order this month")
    public void hospitalAveiroDeliveredAnOrder() {
        month = YearMonth.now();
        reportBefore = World.backDoor().monthlyReport(Persona.Hospital.AVEIRO, month.getYear(), month.getMonthValue());
        JsonObject order = World.backDoor().createOrder(Persona.MARIA_SILVA, Map.of(Medicine.PARACETAMOL, 2));
        order = World.backDoor().assigned(order);
        deliveredOrder = World.backDoor().advanceTo(order, "DELIVERED");
        assertEquals("DELIVERED", deliveredOrder.get("status").getAsString(), "precondition: the order was delivered");
    }

    @When("I generate the revenue report of {string} for this month")
    public void iGenerateTheReport(String hospitalName) {
        platform.openRevenue();
        platform.generateReport(hospitalName, month.toString());
    }

    @When("I generate the revenue report of the new hospital for this month")
    public void iGenerateTheReportOfTheNewHospital() {
        assertThat(platform.notice("\"" + hospital + "\" created.")).isVisible();
        month = YearMonth.now();
        platform.openRevenue();
        platform.generateReport(hospital, month.toString());
    }

    /** Nothing was delivered by the new hospital, so the report holds zeros rather than an error. */
    @Then("the report shows that the new hospital used no robots and owes nothing yet")
    public void theNewHospitalsReportIsEmpty() {
        assertThat(platform.figureValue("robots used")).hasText("0");
        assertThat(platform.figureValue("robot fees")).hasText(Euro.amount(0));
        assertThat(platform.figureValue("platform % revenue")).hasText(Euro.amount(0));
        assertThat(platform.figureValue("total")).hasText(Euro.amount(0));
    }

    /**
     * US12: the delivery adds one delivery and its platform fee to the month; its robot's monthly fee is charged once
     * a month, so it is added only if that robot had not been used yet; the total is robot fees plus platform
     * revenue. The page must show exactly that report.
     */
    @Then("the report shows the robots used, robot fees, platform revenue and total of Hospital Aveiro")
    public void theReportShowsTheFigures() {
        JsonObject report = World.backDoor().monthlyReport(Persona.Hospital.AVEIRO, month.getYear(),
                month.getMonthValue());
        JsonObject cost = deliveredOrder.getAsJsonObject("deliveryCost");
        int newRobots = report.get("robotsUsed").getAsInt() - reportBefore.get("robotsUsed").getAsInt();
        BigDecimal robotFee = Br7.money(cost.get("platformRobotMonthlyFee").getAsBigDecimal());
        assertAll("report of " + month,
                () -> assertEquals(reportBefore.get("deliveries").getAsInt() + 1, report.get("deliveries").getAsInt(),
                        "deliveries"),
                () -> assertTrue(newRobots == 0 || newRobots == 1, "robots used grew by " + newRobots),
                () -> assertTrue(Set.of(Br7.ROBOT_MONTHLY_FEE, Br7.REFRIGERATED_ROBOT_MONTHLY_FEE).contains(robotFee),
                        "robot monthly fee frozen in the order: " + robotFee),
                () -> assertEquals(money(reportBefore, "robotFees").add(robotFee.multiply(BigDecimal.valueOf(newRobots))),
                        money(report, "robotFees"), "robot fees"),
                () -> assertEquals(money(reportBefore, "platformPercentageRevenue").add(Br7.money(
                        cost.get("platformFeeAmount").getAsBigDecimal())),
                        money(report, "platformPercentageRevenue"), "platform % revenue"),
                () -> assertEquals(money(report, "robotFees").add(money(report, "platformPercentageRevenue")),
                        money(report, "totalAmount"), "total"));

        assertThat(platform.figureValue("robots used")).hasText(String.valueOf(report.get("robotsUsed").getAsInt()));
        assertThat(platform.figureValue("robot fees")).hasText(Euro.amount(report.get("robotFees").getAsDouble()));
        assertThat(platform.figureValue("platform % revenue"))
                .hasText(Euro.amount(report.get("platformPercentageRevenue").getAsDouble()));
        assertThat(platform.figureValue("total")).hasText(Euro.amount(report.get("totalAmount").getAsDouble()));
    }

    private static BigDecimal money(JsonObject report, String field) {
        return Br7.money(report.get(field).getAsBigDecimal());
    }
}
