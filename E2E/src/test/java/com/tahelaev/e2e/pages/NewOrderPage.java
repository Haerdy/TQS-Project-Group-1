package com.tahelaev.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.tahelaev.e2e.support.Medicine;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** "New order": the medicine catalogue, the delivery details and the summary with the price preview (US06, US07). */
public class NewOrderPage {

    /**
     * The confirm button carries the previewed total once the price is known, e.g. "Confirm order · 10,90 €".
     * pt-PT puts a no-break space before the euro sign, which Java's \s does not match.
     */
    private static final Pattern PRICED_CONFIRM = Pattern.compile("Confirm order · (\\d+(?:\\.\\d{3})*,\\d{2})[\\s\\u00A0]€");
    private static final Pattern CONFIRMATION = Pattern.compile("Order (\\S+) confirmed\\. Pickup code: (\\S+)");

    private final Page page;

    public NewOrderPage(Page page) {
        this.page = page;
    }

    public void add(int quantity, Medicine medicine) {
        Locator add = page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Add " + medicine.displayName).setExact(true));
        for (int i = 0; i < quantity; i++) {
            add.click();
        }
    }

    public void remove(int quantity, Medicine medicine) {
        Locator remove = page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Remove " + medicine.displayName).setExact(true));
        for (int i = 0; i < quantity; i++) {
            remove.click();
        }
    }

    /** Shown under the destination once it is priced, e.g. "Route from the pharmacy: 1.9 km". */
    public Locator routeDistance() {
        return page.getByText("Route from the pharmacy:");
    }

    /**
     * A line of the price preview: "Medicines", "Transport", "Hospital fee", "Platform fee" or "Total". Matched at
     * the start of the line, so a medicine whose name contains one of these words is not taken for it.
     */
    public Locator priceLine(String label) {
        return page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions()
                .setHasText(Pattern.compile("^" + label)));
    }

    public void markUrgent() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Urgent").setExact(true)).click();
    }

    public Locator destination() {
        return page.getByLabel("Destination");
    }

    /**
     * Types the destination and leaves the field: the page only prices a destination once the field loses focus,
     * since the server geocodes it (BR7) and Nominatim's policy forbids a lookup per keystroke.
     */
    public void deliverTo(String destination) {
        destination().fill(destination);
        destination().blur();
    }

    /** The hospital's pickup point, shown read-only: the patient cannot choose it (US06). */
    public Locator pickupPoint() {
        return page.getByTestId("pickup-point");
    }

    public Locator confirmButton() {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Confirm order"));
    }

    /** Waits for the price preview to reach the confirm button, and returns the total it shows. */
    public double previewedTotal() {
        assertThat(confirmButton()).hasText(PRICED_CONFIRM);
        Matcher matcher = PRICED_CONFIRM.matcher(confirmButton().innerText());
        if (!matcher.find()) {
            throw new AssertionError("No price on the confirm button: " + confirmButton().innerText());
        }
        return Double.parseDouble(matcher.group(1).replace(".", "").replace(',', '.'));
    }

    public void confirm() {
        confirmButton().click();
    }

    public Locator confirmation() {
        return page.getByText(CONFIRMATION);
    }

    /** The tracking code and the pickup code announced after confirming, in that order. */
    public String[] confirmedCodes() {
        assertThat(confirmation()).isVisible();
        Matcher matcher = CONFIRMATION.matcher(confirmation().innerText());
        if (!matcher.find()) {
            throw new AssertionError("Unexpected confirmation: " + confirmation().innerText());
        }
        return new String[] {matcher.group(1), matcher.group(2)};
    }
}
