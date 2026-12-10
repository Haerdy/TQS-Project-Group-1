package com.tahelaev.e2e.pages;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.tahelaev.e2e.support.Persona;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * The demo sign-in screen: one button per seeded persona. When real authentication (US02) arrives,
 * only this class should have to change.
 */
public class SignInPage {

    private final Page page;

    public SignInPage(Page page) {
        this.page = page;
    }

    public void signInAs(Persona persona) {
        page.navigate("/");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(persona.displayName)).click();
        // Only a signed-in user has a way out: wait for it before the scenario goes on.
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
    }
}
