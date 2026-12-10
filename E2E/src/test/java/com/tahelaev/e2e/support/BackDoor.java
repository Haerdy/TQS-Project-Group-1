package com.tahelaev.e2e.support;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.APIRequestContext;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.options.RequestOptions;

import java.util.Map;

/**
 * The tests' back door (Lab 4, B.2): arranges data and checks what was stored through the REST API, so that the
 * browser is used only for what the scenario is about.
 */
public final class BackDoor {

    private static final String USER_HEADER = "X-User-Id";

    private final APIRequestContext api;
    private final String baseUrl;

    BackDoor(APIRequestContext api, String baseUrl) {
        this.api = api;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    /** Places an order for the persona, with the given quantity of each medicine, and returns it as stored. */
    public JsonObject createOrder(Persona persona, Map<Medicine, Integer> cart) {
        JsonArray items = new JsonArray();
        cart.forEach((medicine, quantity) -> {
            JsonObject item = new JsonObject();
            item.addProperty("name", medicine.displayName);
            item.addProperty("value", medicine.value);
            item.addProperty("iva", medicine.iva);
            item.addProperty("weight", medicine.weightKg);
            item.addProperty("quantity", quantity);
            item.addProperty("isTempSensitive", medicine.temperatureSensitive);
            if (medicine.temperatureSensitive) {
                item.addProperty("temp", 4);
            }
            items.add(item);
        });
        JsonObject order = new JsonObject();
        order.addProperty("endUserId", persona.id);
        order.addProperty("fleetId", persona.hospital.fleetId);
        order.addProperty("pickupAddress", persona.hospital.pharmacy);
        order.addProperty("deliveryAddress", persona.address);
        order.addProperty("distanceKm", 2);
        order.addProperty("isUrgent", false);
        order.add("items", items);

        APIResponse response = api.post(baseUrl + "/api/parcels", RequestOptions.create()
                .setHeader("Content-Type", "application/json")
                .setHeader(USER_HEADER, persona.id)
                .setData(order.toString()));
        return json(response, 201);
    }

    /** The order with that tracking code, as the persona is allowed to see it. */
    public JsonObject orderByTrackingCode(Persona persona, String trackingCode) {
        JsonObject tracked = json(api.get(baseUrl + "/api/parcels/track/" + trackingCode), 200);
        long id = tracked.get("id").getAsLong();
        return json(api.get(baseUrl + "/api/parcels/" + id, RequestOptions.create().setHeader(USER_HEADER, persona.id)),
                200);
    }

    /** Runs dispatch for the order (US09), which assigns it to an available robot of its hospital. */
    public JsonObject dispatch(JsonObject order) {
        JsonObject dispatched = json(api.post(baseUrl + "/api/parcels/" + order.get("id").getAsLong() + "/dispatch"), 200);
        if (dispatched.get("robotId") == null || dispatched.get("robotId").isJsonNull()) {
            throw new IllegalStateException("No robot was available for order " + order.get("trackingCode")
                    + ": start the scenarios from a fresh stack (see README)");
        }
        return dispatched;
    }

    /** Moves the order on, as a robot or dispatch would (e.g. IN_TRANSIT when the robot picks it up). */
    public JsonObject changeStatus(JsonObject order, String status) {
        JsonObject body = new JsonObject();
        body.addProperty("status", status);
        return json(api.patch(baseUrl + "/api/parcels/" + order.get("id").getAsLong() + "/status", RequestOptions.create()
                .setHeader("Content-Type", "application/json")
                .setData(body.toString())), 200);
    }

    /** The order as its owner sees it now. */
    public JsonObject order(Persona owner, JsonObject order) {
        return json(api.get(baseUrl + "/api/parcels/" + order.get("id").getAsLong(),
                RequestOptions.create().setHeader(USER_HEADER, owner.id)), 200);
    }

    /** A robot of the hospital, read as that hospital's System Admin. */
    public JsonObject robot(Persona.Hospital hospital, String robotId) {
        return json(api.get(baseUrl + "/api/robots/fleet/" + hospital.fleetId + "/" + robotId, RequestOptions.create()
                .setHeader("X-Fleet-Id", hospital.fleetId)
                .setHeader("X-User-Role", "SYSTEM_ADMIN")), 200);
    }

    private static JsonObject json(APIResponse response, int expectedStatus) {
        if (response.status() != expectedStatus) {
            throw new IllegalStateException("Back door call to " + response.url() + " answered " + response.status()
                    + " instead of " + expectedStatus + ": " + response.text());
        }
        return JsonParser.parseString(response.text()).getAsJsonObject();
    }
}
