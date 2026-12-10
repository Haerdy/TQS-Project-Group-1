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

    public Locator row(String trackingCode) {
        return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(trackingCode));
    }

    public void openOrder(String trackingCode) {
        row(trackingCode).click();
    }
}
