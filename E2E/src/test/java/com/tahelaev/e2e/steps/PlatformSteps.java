package com.tahelaev.e2e.steps;

import com.google.gson.JsonObject;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.tahelaev.e2e.pages.PlatformPage;
import com.tahelaev.e2e.pages.SignInPage;
import com.tahelaev.e2e.support.Medicine;
import com.tahelaev.e2e.support.Persona;
import com.tahelaev.e2e.support.World;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.time.YearMonth;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Glue for features/us01_onboard_hospital.feature and features/us12_revenue_report.feature. */
public class PlatformSteps {

    private final Page page = World.page();
    private final PlatformPage platform = new PlatformPage(page);
    private final SignInPage signIn = new SignInPage(page);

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
        assertThat(platform.figure("robot fees")).containsText(euro(report.get("robotFees").getAsDouble()));
        assertThat(platform.figure("platform % revenue"))
                .containsText(euro(report.get("platformPercentageRevenue").getAsDouble()));
        assertThat(platform.figure("total")).containsText(euro(report.get("totalAmount").getAsDouble()));
    }

    /**
     * How the page writes an amount (pt-PT): "1234,50 €", with a no-break space before the sign. The pattern runs
     * in the browser, as a JavaScript regex: it holds only digits and a comma, so it needs no quoting.
     */
    private static Pattern euro(double amount) {
        String digits = String.format(Locale.ROOT, "%.2f", amount).replace('.', ',');
        return Pattern.compile("(^|\\D)" + digits + "[\\s\\u00A0]€");
    }
}
