package com.tahelaev.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/** "My orders": the patient's own orders, newest first (US08); and the System Admin's "Orders" (US11). */
public class OrdersPage {

    private final Page page;

    public OrdersPage(Page page) {
        this.page = page;
    }

    public void open() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("My orders")).click();
    }

    /** A System Admin's "Orders": every order of the admin's hospital (US11). */
    public void openHospitalOrders() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Orders").setExact(true)).click();
    }

    /** Opens an order by typing its tracking code into the "Track" form above the list. */
    public void track(String trackingCode) {
        page.getByPlaceholder("Tracking code").fill(trackingCode);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Track").setExact(true)).click();
    }

    public Locator row(String trackingCode) {
        return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(trackingCode));
    }

    public void openOrder(String trackingCode) {
        row(trackingCode).click();
    }

    /**
     * Opens the order and returns once its page is subscribed to live status changes (US08); a change made before
     * that would never reach the page. The server registers the subscription and then answers with the order's
     * current status as the stream's first event, so once that answer arrives, any later change is sent to the page.
     */
    public void openOrderWithLiveUpdates(String trackingCode) {
        page.waitForResponse(
                response -> response.url().contains("/api/parcels/") && response.url().endsWith("/events")
                        && response.ok(),
                () -> openOrder(trackingCode));
    }
}
