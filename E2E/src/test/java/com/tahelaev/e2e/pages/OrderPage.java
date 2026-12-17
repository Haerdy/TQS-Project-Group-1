package com.tahelaev.e2e.pages;

import com.microsoft.playwright.Dialog;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/** One order: status timeline, pickup code, medicines, the frozen price and cancellation (US08, BR5). */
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

    /** A step of the status timeline ("Created", "Assigned", "In transit", "Delivered"). */
    public Locator timelineStep(String step) {
        return page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText(step));
    }

    /** The notice shown for an order outside the normal flow, e.g. "This order is cancelled." */
    public Locator statusNotice() {
        return page.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions().setHasText("This order is"));
    }

    /**
     * What the details list says under "Robot": the start of the robot's id, or "Waiting for a robot". A
     * description list gives its values no accessible name, so the value is found next to its term.
     */
    public Locator robot() {
        return page.locator("dt:text-is('Robot') + dd");
    }

    public Locator cancelButton() {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cancel order"));
    }

    /** Clicks "Cancel order" and accepts the browser's "Cancel this order?" confirmation. */
    public void cancelAndConfirm() {
        // Without a handler Playwright dismisses dialogs, which would silently keep the order.
        page.onceDialog(Dialog::accept);
        cancelButton().click();
    }
}
