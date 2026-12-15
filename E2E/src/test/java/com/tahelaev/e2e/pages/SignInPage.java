package com.tahelaev.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.tahelaev.e2e.support.E2eConfig;
import com.tahelaev.e2e.support.Persona;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** The sign-in form (US02): email and password. Every scenario that needs a user signs in here. */
public class SignInPage {

    private final Page page;

    public SignInPage(Page page) {
        this.page = page;
    }

    public void signInAs(Persona persona) {
        submit(persona.email, E2eConfig.PASSWORD);
        // Only a signed-in user has a way out: wait for it before the scenario goes on.
        assertThat(logOutButton()).isVisible();
    }

    /** Fills in the form and submits it, without expecting it to succeed. */
    public void submit(String email, String password) {
        page.navigate("/");
        page.getByLabel("Email").fill(email);
        page.getByLabel("Password").fill(password);
        signInButton().click();
    }

    public Locator signInButton() {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Sign in"));
    }

    public Locator logOutButton() {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"));
    }
}
