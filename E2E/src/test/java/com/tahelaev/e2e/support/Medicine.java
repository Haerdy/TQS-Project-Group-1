package com.tahelaev.e2e.support;

import java.util.Arrays;

/** Part of the server's medicine catalogue (MedicineCatalogueSeeder), which prices every order (US07). */
public enum Medicine {

    PARACETAMOL("Paracetamol 500 mg (20 comp)"),
    IBUPROFENO("Ibuprofeno 400 mg (20 comp)"),
    /** The heaviest line in the catalogue: 0.52 kg. */
    SORO("Soro Fisiológico 0.9% 500ml"),
    /** Temperature-sensitive: only a refrigerated robot may carry it (BR4). */
    INSULINA_GLARGINA("Insulina Glargina 100 UI/ml");

    public final String displayName;

    Medicine(String displayName) {
        this.displayName = displayName;
    }

    public static Medicine named(String displayName) {
        return Arrays.stream(values())
                .filter(m -> m.displayName.equals(displayName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Not in the test catalogue: " + displayName));
    }
}
