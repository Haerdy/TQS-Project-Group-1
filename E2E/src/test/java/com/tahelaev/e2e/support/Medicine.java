package com.tahelaev.e2e.support;

import java.util.Arrays;

/** Part of the medicine catalogue the frontend offers (Frontend/src/seed.js). */
public enum Medicine {

    PARACETAMOL("Paracetamol 500 mg (20 comp)", 3.2, 6, 0.07, false),
    IBUPROFENO("Ibuprofeno 400 mg (20 comp)", 4.5, 6, 0.08, false),
    INSULINA_GLARGINA("Insulina Glargina 100 UI/ml", 35.5, 6, 0.15, true);

    public final String displayName;
    public final double value;
    public final double iva;
    public final double weightKg;
    public final boolean temperatureSensitive;

    Medicine(String displayName, double value, double iva, double weightKg, boolean temperatureSensitive) {
        this.displayName = displayName;
        this.value = value;
        this.iva = iva;
        this.weightKg = weightKg;
        this.temperatureSensitive = temperatureSensitive;
    }

    public static Medicine named(String displayName) {
        return Arrays.stream(values())
                .filter(m -> m.displayName.equals(displayName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Not in the test catalogue: " + displayName));
    }
}
