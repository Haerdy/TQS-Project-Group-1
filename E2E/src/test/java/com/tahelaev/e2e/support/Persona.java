package com.tahelaev.e2e.support;

import java.math.BigDecimal;
import java.util.Arrays;

/** Demo accounts seeded by docker/init.sql. They all sign in with {@link E2eConfig#PASSWORD}. */
public enum Persona {

    MARIA_SILVA("Maria Silva", "enduser1@email.com", "eeeeeeee-eeee-eeee-eeee-eeeeeeeeeee1", Hospital.AVEIRO,
            "Rua da Boavista 12, Aveiro"),
    ANA_PEREIRA("Ana Pereira", "enduser3@email.com", "eeeeeeee-eeee-eeee-eeee-eeeeeeeeeee3", Hospital.COIMBRA,
            "Rua de São Martinho 88, Coimbra"),
    ADMIN_AVEIRO("System Admin Aveiro", "sysadmin@email.com", "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb", Hospital.AVEIRO, null),
    ADMIN_COIMBRA("System Admin Coimbra", "sysadmin2@email.com", "cccccccc-cccc-cccc-cccc-cccccccccccc", Hospital.COIMBRA,
            null),
    PLATFORM_ADMIN("Platform Admin", "plataformmanager@email.com", "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", null, null);

    public final String displayName;
    public final String email;
    public final String id;
    public final Hospital hospital;
    public final String address;

    Persona(String displayName, String email, String id, Hospital hospital, String address) {
        this.displayName = displayName;
        this.email = email;
        this.id = id;
        this.hospital = hospital;
        this.address = address;
    }

    /** The System Admin of a hospital, who dispatches its orders and manages its robots. */
    public static Persona adminOf(Hospital hospital) {
        return hospital == Hospital.AVEIRO ? ADMIN_AVEIRO : ADMIN_COIMBRA;
    }

    public static Persona named(String displayName) {
        return Arrays.stream(values())
                .filter(p -> p.displayName.equals(displayName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No seeded persona called " + displayName));
    }

    public enum Hospital {
        AVEIRO("11111111-1111-1111-1111-111111111111", "Farmácia Hospitalar Central Aveiro", "1.50", "2.00", "10"),
        COIMBRA("22222222-2222-2222-2222-222222222222", "Farmácia Geral HUC Coimbra", "1.75", "2.25", "10");

        public final String fleetId;
        /** Where the hospital hands its orders to the robots (US06), as seeded in docker/init.sql. */
        public final String pharmacy;
        /** The hospital's price policy (BR7), as seeded in docker/init.sql: € per km, and its % of the medicines. */
        public final BigDecimal kmRate;
        public final BigDecimal refrigeratedKmRate;
        public final BigDecimal parcelPercent;

        Hospital(String fleetId, String pharmacy, String kmRate, String refrigeratedKmRate, String parcelPercent) {
            this.fleetId = fleetId;
            this.pharmacy = pharmacy;
            this.kmRate = new BigDecimal(kmRate);
            this.refrigeratedKmRate = new BigDecimal(refrigeratedKmRate);
            this.parcelPercent = new BigDecimal(parcelPercent);
        }

        /** "Hospital Aveiro" or "Hospital Coimbra", as the features name them. */
        public static Hospital named(String name) {
            return Arrays.stream(values())
                    .filter(h -> name.equalsIgnoreCase("Hospital " + h.name()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("No seeded hospital called " + name));
        }

        public static Hospital withFleetId(String fleetId) {
            return Arrays.stream(values())
                    .filter(h -> h.fleetId.equals(fleetId))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("No seeded hospital with fleet " + fleetId));
        }
    }
}
