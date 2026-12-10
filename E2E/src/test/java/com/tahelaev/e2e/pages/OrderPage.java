package com.tahelaev.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/** One order: status timeline, pickup code, medicines and the frozen price (US08). */
public class OrderPage {

    private final Page page;

    public OrderPage(Page page) {
        this.page = page;
    }

    public Locator heading(String trackingCode) {
        return page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Order " + trackingCode));
    }

    public Locator pickupCode(String pickupCode) {
        return page.getByText(pickupCode, new Page.GetByTextOptions().setExact(true));
    }

    public Locator medicineLine(int quantity, String medicine) {
        return page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText(quantity + "× " + medicine));
    }
}
