package com.tahelaev.e2e.support;

import java.math.BigDecimal;
import java.util.Arrays;

/** Part of the server's medicine catalogue (MedicineCatalogueSeeder), which prices every order (US07). */
public enum Medicine {

    PARACETAMOL("Paracetamol 500 mg (20 comp)", "3.20", false),
    IBUPROFENO("Ibuprofeno 400 mg (20 comp)", "4.50", false),
    /** The heaviest line in the catalogue: 0.52 kg. */
    SORO("Soro Fisiológico 0.9% 500ml", "1.95", false),
    /** Temperature-sensitive: only a refrigerated robot may carry it (BR4). */
    INSULINA_GLARGINA("Insulina Glargina 100 UI/ml", "35.50", true);

    public final String displayName;
    /** The catalogue's unit price in € (MedicineCatalogueSeeder). */
    public final BigDecimal unitPrice;
    public final boolean temperatureSensitive;

    Medicine(String displayName, String unitPrice, boolean temperatureSensitive) {
        this.displayName = displayName;
        this.unitPrice = new BigDecimal(unitPrice);
        this.temperatureSensitive = temperatureSensitive;
    }

    public static Medicine named(String displayName) {
        return Arrays.stream(values())
                .filter(m -> m.displayName.equals(displayName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Not in the test catalogue: " + displayName));
    }
}
