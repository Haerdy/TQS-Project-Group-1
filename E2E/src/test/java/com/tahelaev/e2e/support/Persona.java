package com.tahelaev.e2e.support;

import java.util.Arrays;

/**
 * Demo accounts seeded by docker/init.sql and offered on the frontend's sign-in screen (Frontend/src/seed.js).
 * There is no login endpoint yet (US02), so choosing a persona is how a user signs in.
 */
public enum Persona {

    MARIA_SILVA("Maria Silva", "eeeeeeee-eeee-eeee-eeee-eeeeeeeeeee1", Hospital.AVEIRO, "Rua da Boavista 12, Aveiro"),
    ANA_PEREIRA("Ana Pereira", "eeeeeeee-eeee-eeee-eeee-eeeeeeeeeee3", Hospital.COIMBRA, "Rua de São Martinho 88, Coimbra"),
    ADMIN_AVEIRO("System Admin Aveiro", "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb", Hospital.AVEIRO, null),
    ADMIN_COIMBRA("System Admin Coimbra", "cccccccc-cccc-cccc-cccc-cccccccccccc", Hospital.COIMBRA, null),
    PLATFORM_ADMIN("Platform Admin", "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", null, null);

    public final String displayName;
    public final String id;
    public final Hospital hospital;
    public final String address;

    Persona(String displayName, String id, Hospital hospital, String address) {
        this.displayName = displayName;
        this.id = id;
        this.hospital = hospital;
        this.address = address;
    }

    public static Persona named(String displayName) {
        return Arrays.stream(values())
                .filter(p -> p.displayName.equals(displayName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No seeded persona called " + displayName));
    }

    public enum Hospital {
        AVEIRO("11111111-1111-1111-1111-111111111111", "Farmácia Hospitalar Central Aveiro"),
        COIMBRA("22222222-2222-2222-2222-222222222222", "Farmácia Geral HUC Coimbra");

        public final String fleetId;
        public final String pharmacy;

        Hospital(String fleetId, String pharmacy) {
            this.fleetId = fleetId;
            this.pharmacy = pharmacy;
        }
    }
}
