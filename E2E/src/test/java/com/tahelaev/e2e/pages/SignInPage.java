package com.tahelaev.e2e.pages;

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
        page.navigate("/");
        page.getByLabel("Email").fill(persona.email);
        page.getByLabel("Password").fill(E2eConfig.PASSWORD);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Sign in")).click();
        // Only a signed-in user has a way out: wait for it before the scenario goes on.
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
    }
}
