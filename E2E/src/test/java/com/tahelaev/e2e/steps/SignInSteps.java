package com.tahelaev.e2e.steps;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.tahelaev.e2e.pages.SignInPage;
import com.tahelaev.e2e.support.Persona;
import com.tahelaev.e2e.support.World;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.Arrays;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** Signing in (US02); also the Background step of every other feature. */
public class SignInSteps {

    private final Page page = World.page();
    private final SignInPage signIn = new SignInPage(page);

    @Given("I am signed in as {string}")
    public void iAmSignedInAs(String persona) {
        signIn.signInAs(Persona.named(persona));
    }

    @When("{string} signs in with the password {string}")
    public void signsInWithThePassword(String persona, String password) {
        signIn.submit(Persona.named(persona).email, password);
    }

    @When("I sign out")
    public void iSignOut() {
        signIn.logOutButton().click();
    }

    @When("I reload the page")
    public void iReloadThePage() {
        page.reload();
    }

    @Then("I am told {string} and stay on the sign-in form")
    public void iAmToldAndStayOnTheSignInForm(String message) {
        assertThat(page.getByText(message)).isVisible();
        assertThat(signIn.signInButton()).isVisible();
        assertThat(signIn.logOutButton()).hasCount(0);
    }

    @Then("I am on the sign-in form")
    public void iAmOnTheSignInForm() {
        assertThat(signIn.signInButton()).isVisible();
        assertThat(signIn.logOutButton()).hasCount(0);
    }

    @Then("I am still signed in as {string}")
    public void iAmStillSignedInAs(String persona) {
        assertThat(signIn.logOutButton()).isVisible();
        assertThat(page.getByText(Persona.named(persona).displayName, new Page.GetByTextOptions().setExact(true)))
                .isVisible();
    }

    /** The menu is the role's whole reach in the app: exactly these entries, in this order, and the first opens. */
    @Then("I land on {string} with the menu {string}")
    public void iLandOnWithTheMenu(String home, String menu) {
        String[] entries = Arrays.stream(menu.split(",")).map(String::trim).toArray(String[]::new);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1))).hasText(home);
        assertThat(page.getByRole(AriaRole.NAVIGATION).getByRole(AriaRole.BUTTON)).hasText(entries);
    }
}
