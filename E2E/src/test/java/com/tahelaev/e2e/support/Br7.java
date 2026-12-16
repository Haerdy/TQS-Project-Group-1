package com.tahelaev.e2e.support;

import com.google.gson.JsonObject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * BR7, worked out by the tests themselves rather than taken from the server, so that a wrong price fails the run:
 * TOTAL = P + d*r + i*P + p*(P + d*r), each line rounded half-up to the cent, where P is the medicines' value, d the
 * route's length, r the hospital's rate per km (refrigerated if any medicine needs it, BR4), i the hospital's share
 * and p the platform's. Only the distance comes from the server: it is measured on the map (geocoding).
 */
public record Br7(BigDecimal medicines, BigDecimal kmRate, BigDecimal transport, BigDecimal hospitalFee,
                  BigDecimal platformFee, BigDecimal total) {

    /** The platform's price policy, as seeded in docker/init.sql. */
    public static final BigDecimal PLATFORM_PARCEL_PERCENT = new BigDecimal("10");
    public static final BigDecimal PLATFORM_MILEAGE_PERCENT = new BigDecimal("10");
    public static final BigDecimal ROBOT_MONTHLY_FEE = new BigDecimal("50.00");
    public static final BigDecimal REFRIGERATED_ROBOT_MONTHLY_FEE = new BigDecimal("70.00");

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    public static Br7 price(Persona.Hospital hospital, Map<Medicine, Integer> cart, BigDecimal distanceKm) {
        assertTrue(distanceKm.signum() > 0, "the route has no length: " + distanceKm + " km");
        BigDecimal medicines = money(cart.entrySet().stream()
                .map(line -> line.getKey().unitPrice.multiply(BigDecimal.valueOf(line.getValue())))
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        boolean cold = cart.keySet().stream().anyMatch(m -> m.temperatureSensitive);
        BigDecimal rate = cold ? hospital.refrigeratedKmRate : hospital.kmRate;
        BigDecimal transport = money(distanceKm.multiply(rate));
        BigDecimal hospitalFee = money(percent(medicines, hospital.parcelPercent));
        BigDecimal platformFee = money(percent(medicines, PLATFORM_PARCEL_PERCENT)
                .add(percent(transport, PLATFORM_MILEAGE_PERCENT)));
        return new Br7(medicines, rate, transport, hospitalFee, platformFee,
                medicines.add(transport).add(hospitalFee).add(platformFee));
    }

    /** The price the server quoted (POST /api/pricing/preview) must be BR7's for that cart and route. */
    public static Br7 assertQuoteFollowsBr7(JsonObject quote, Persona.Hospital hospital, Map<Medicine, Integer> cart) {
        Br7 expected = price(hospital, cart, quote.get("distanceKm").getAsBigDecimal());
        assertAll("price quoted for " + cart + " over " + quote.get("distanceKm") + " km",
                () -> assertMoney(expected.medicines, quote, "medicinesTotal"),
                () -> assertMoney(expected.kmRate, quote, "appliedKmRate"),
                () -> assertMoney(expected.transport, quote, "transportCost"),
                () -> assertMoney(expected.hospitalFee, quote, "hospitalFee"),
                () -> assertMoney(expected.platformFee, quote, "platformFee"),
                () -> assertMoney(expected.total, quote, "total"));
        return expected;
    }

    /** The price frozen in a stored order must be BR7's for its medicines and its route. */
    public static void assertStoredCostFollowsBr7(JsonObject cost, Persona.Hospital hospital, Map<Medicine, Integer> cart) {
        Br7 expected = price(hospital, cart, cost.get("distanceKm").getAsBigDecimal());
        assertAll("price stored for " + cart + " over " + cost.get("distanceKm") + " km",
                () -> assertMoney(expected.medicines, cost, "parcelItemsTotal"),
                () -> assertMoney(expected.kmRate, cost, "appliedKmRate"),
                () -> assertMoney(expected.transport, cost, "transportCost"),
                () -> assertMoney(expected.hospitalFee, cost, "hospitalFeeAmount"),
                () -> assertMoney(expected.platformFee, cost, "platformFeeAmount"),
                () -> assertMoney(expected.total, cost, "totalAmount"));
    }

    public static void assertMoney(BigDecimal expected, JsonObject json, String field) {
        assertEquals(money(expected), money(json.get(field).getAsBigDecimal()), field);
    }

    private static BigDecimal percent(BigDecimal amount, BigDecimal percent) {
        return amount.multiply(percent).divide(HUNDRED);
    }

    /** Amounts travel as JSON floats (e.g. 12.659999847); to the cent they are exact. */
    public static BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
