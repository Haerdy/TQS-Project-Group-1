package com.tahelaev.e2e.pages;

import com.microsoft.playwright.Dialog;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.SelectOption;

/** "Fleet": the hospital's robots, registration, lifecycle and deletion (US03, US04). */
public class FleetPage {

    private final Page page;

    public FleetPage(Page page) {
        this.page = page;
    }

    /**
     * Opens the fleet freshly loaded. An admin lands on this screen right after signing in, and clicking "Fleet"
     * again does not reload it, so a robot arranged after sign-in would not be listed: load the app again instead.
     */
    public void open() {
        page.navigate("/");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Fleet").setExact(true)).click();
    }

    /** Opens the registration form, fills it in and submits it. */
    public void register(String name, String type, String payloadKg) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("+ Register robot")).click();
        page.getByLabel("Name").fill(name);
        page.getByLabel("Type").selectOption(type);
        page.getByLabel("Payload capacity (kg)").fill(payloadKg);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register").setExact(true)).click();
    }

    /** The robot's row in the table. Robot names are unique within a hospital. */
    public Locator row(String robotName) {
        return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHas(
                page.getByText(robotName, new Page.GetByTextOptions().setExact(true))));
    }

    /** The robot's lifecycle menu: its current state, then the states it may move to (BR6). */
    public Locator lifecycleMenu(String robotName) {
        return row(robotName).getByRole(AriaRole.COMBOBOX);
    }

    public Locator lifecycleChoices(String robotName) {
        return lifecycleMenu(robotName).getByRole(AriaRole.OPTION);
    }

    public void moveTo(String robotName, String lifecycle) {
        lifecycleMenu(robotName).selectOption(new SelectOption().setLabel("→ " + lifecycle));
    }

    public Locator button(String robotName, String name) {
        return row(robotName).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    public Locator deleteButton(String robotName) {
        return row(robotName).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete"));
    }

    /** Clicks "Delete" and accepts the browser's "Delete <name>?" confirmation. */
    public void deleteAndConfirm(String robotName) {
        page.onceDialog(Dialog::accept);
        deleteButton(robotName).click();
    }
}
