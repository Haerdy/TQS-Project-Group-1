package com.tahelaev.e2e.steps;

import com.microsoft.playwright.Page;
import com.tahelaev.e2e.pages.SignInPage;
import com.tahelaev.e2e.support.Persona;
import com.tahelaev.e2e.support.World;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.When;

import java.util.UUID;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Glue for features/us01_sign_up.feature. The app has no sign-up page yet, so the visitor signs up through the
 * public registration endpoint (US01) and everything after that happens in the browser.
 */
public class SignUpSteps {

    private final Page page = World.page();
    private final SignInPage signIn = new SignInPage(page);

    /** Unique per scenario, so a run never collides with an account left by an earlier one. */
    private final String suffix = UUID.randomUUID().toString().substring(0, 8);
    private final String name = "E2E Patient " + suffix;
    private final String email = "e2e-patient-" + suffix + "@example.test";
    private final String password = "e2e-" + suffix;

    @Given("a visitor signed up as a patient of {string} living at {string}")
    public void aVisitorSignedUp(String hospital, String address) {
        World.backDoor().signUp(name, email, password, address, Persona.Hospital.named(hospital));
    }

    @When("they sign in with their email and the password they chose")
    public void theySignInWithThePasswordTheyChose() {
        signIn.submit(email, password);
        assertThat(signIn.logOutButton()).isVisible();
        assertThat(page.getByText(name, new Page.GetByTextOptions().setExact(true))).isVisible();
    }

    @When("they sign in with their email and the password {string}")
    public void theySignInWithThePassword(String otherPassword) {
        signIn.submit(email, otherPassword);
    }
}
