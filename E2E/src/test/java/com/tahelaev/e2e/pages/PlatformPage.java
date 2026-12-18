package com.tahelaev.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.SelectOption;

/** The Platform Admin's pages: "Hospitals" (onboarding, US01) and "Revenue" (monthly report, US12). */
public class PlatformPage {

    private final Page page;

    public PlatformPage(Page page) {
        this.page = page;
    }

    /** Leaves the pickup coordinates out, so the server locates the pharmacy itself. */
    public void onboard(String hospital, String pharmacy, String adminName, String adminEmail, String password) {
        page.getByLabel("Hospital name").fill(hospital);
        page.getByLabel("Pickup point (pharmacy)").fill(pharmacy);
        page.getByLabel("System Admin name").fill(adminName);
        page.getByLabel("System Admin email").fill(adminEmail);
        page.getByLabel("Initial password").fill(password);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create hospital")).click();
    }

    public Locator notice(String text) {
        return page.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions().setHasText(text));
    }

    /** The hospital's entry in the "Hospitals" list. */
    public Locator hospital(String name) {
        return page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHas(
                page.getByText(name, new Page.GetByTextOptions().setExact(true))));
    }

    /** The hospital's read-only support view: its fleet and its active orders. */
    public void openSupport(String hospital) {
        hospital(hospital).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Open support")).click();
    }

    public Locator supportHeading(String hospital) {
        return page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Read-only support · " + hospital));
    }

    public void openRevenue() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Revenue").setExact(true)).click();
    }

    /** Asks for a hospital's report for a month, given as yyyy-MM. */
    public void generateReport(String hospital, String month) {
        page.getByLabel("Hospital").selectOption(new SelectOption().setLabel(hospital));
        page.getByLabel("Month").fill(month);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Generate")).click();
    }

    /**
     * A figure of the report, by its caption, e.g. "robot fees" or "total". The figures are plain boxes with no
     * role or label to find them by, so the box class is the one structural locator here.
     */
    public Locator figure(String caption) {
        return page.locator(".stat").filter(new Locator.FilterOptions().setHas(
                page.getByText(caption, new Page.GetByTextOptions().setExact(true))));
    }

    /** The figure's number alone, without its caption, so that it can be matched whole. */
    public Locator figureValue(String caption) {
        return figure(caption).locator(".stat-n");
    }
}
