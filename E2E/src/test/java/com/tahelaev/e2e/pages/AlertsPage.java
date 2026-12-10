package com.tahelaev.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/** "Alerts": the hospital's open alerts, their history and acknowledging them (US11). */
public class AlertsPage {

    private final Page page;

    public AlertsPage(Page page) {
        this.page = page;
    }

    public void open() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Alerts").setExact(true)).click();
    }

    public void showOpen() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Open").setExact(true)).click();
    }

    public void showHistory() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("History").setExact(true)).click();
    }

    /** The alert whose text mentions this, e.g. a robot's name. */
    public Locator alertAbout(String text) {
        return page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText(text));
    }

    public void acknowledge(String text) {
        alertAbout(text).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Acknowledge")).click();
    }
}
