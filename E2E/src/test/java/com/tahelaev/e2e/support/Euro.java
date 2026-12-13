package com.tahelaev.e2e.support;

import java.util.Locale;
import java.util.regex.Pattern;

/** Amounts as the web app writes them. */
public final class Euro {

    private Euro() {
    }

    /**
     * How the page writes an amount (pt-PT): "1234,50 €", with a no-break space before the sign. The pattern runs
     * in the browser, as a JavaScript regex: it holds only digits and a comma, so it needs no quoting.
     */
    public static Pattern amount(double amount) {
        String digits = String.format(Locale.ROOT, "%.2f", amount).replace('.', ',');
        return Pattern.compile("(^|\\D)" + digits + "[\\s\\u00A0]€");
    }
}
