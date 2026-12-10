package com.tahelaev.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/** "My orders": the patient's own orders, newest first (US08). */
public class OrdersPage {

    private final Page page;

    public OrdersPage(Page page) {
        this.page = page;
    }

    public void open() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("My orders")).click();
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
     * Opens the order and returns once its page has asked for live status changes (US08). A change made before
     * that would never reach the page. The server sends nothing on that stream, headers included, until the first
     * event, so the request is the last thing a test can observe: the server registers the subscription moments
     * after it, and a back-door call made by the test arrives later than that in practice.
     */
    public void openOrderWithLiveUpdates(String trackingCode) {
        page.waitForRequest(
                request -> request.url().contains("/api/parcels/") && request.url().endsWith("/events"),
                () -> openOrder(trackingCode));
    }
}
