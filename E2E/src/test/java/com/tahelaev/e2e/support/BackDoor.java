package com.tahelaev.e2e.support;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.APIRequest;
import com.microsoft.playwright.APIRequestContext;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.RequestOptions;

import java.util.EnumMap;
import java.util.Map;

/**
 * The tests' back door (Lab 4, B.2): arranges data and checks what was stored through the REST API, so that the
 * browser is used only for what the scenario is about.
 * <p>
 * The API needs a signed-in session (US02) and checks the caller's role and hospital (BR10), so every call is made
 * as the user who may make it: a patient places and reads her own orders, her hospital's System Admin dispatches
 * them, moves them on and reads its robots. Each persona signs in once per run and keeps its session cookie.
 */
public final class BackDoor {

    private static final String JSON = "application/json";

    private final Playwright playwright;
    private final String baseUrl;
    private final Map<Persona, APIRequestContext> sessions = new EnumMap<>(Persona.class);

    BackDoor(Playwright playwright, String baseUrl) {
        this.playwright = playwright;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    /** Places an order for the patient, with the given quantity of each medicine, and returns it as stored. */
    public JsonObject createOrder(Persona patient, Map<Medicine, Integer> cart) {
        return createOrderNaming(patient, patient, cart);
    }

    /**
     * Places an order while signed in as the caller, but with another patient's id and hospital in the request
     * body, as a tampered client would (BR10). Returns the order as stored.
     */
    public JsonObject createOrderNaming(Persona caller, Persona patient, Map<Medicine, Integer> cart) {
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
        order.addProperty("endUserId", patient.id);
        order.addProperty("fleetId", patient.hospital.fleetId);
        order.addProperty("pickupAddress", patient.hospital.pharmacy);
        order.addProperty("deliveryAddress", patient.address);
        order.addProperty("distanceKm", 2);
        order.addProperty("isUrgent", false);
        order.add("items", items);

        return json(as(caller).post("/api/parcels",
                RequestOptions.create().setHeader("Content-Type", JSON).setData(order.toString())), 201);
    }

    /** The patient's order with that tracking code, as she sees it. */
    public JsonObject orderByTrackingCode(Persona patient, String trackingCode) {
        JsonObject tracked = json(as(patient).get("/api/parcels/track/" + trackingCode), 200);
        return json(as(patient).get("/api/parcels/" + tracked.get("id").getAsLong()), 200);
    }

    /** The order as its owner sees it now. */
    public JsonObject order(Persona owner, JsonObject order) {
        return json(as(owner).get("/api/parcels/" + order.get("id").getAsLong()), 200);
    }

    /** Runs dispatch for the order (US09), which assigns it to an available robot of its hospital. */
    public JsonObject dispatch(JsonObject order) {
        JsonObject dispatched = json(adminFor(order).post("/api/parcels/" + order.get("id").getAsLong() + "/dispatch"),
                200);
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
        return json(adminFor(order).patch("/api/parcels/" + order.get("id").getAsLong() + "/status",
                RequestOptions.create().setHeader("Content-Type", JSON).setData(body.toString())), 200);
    }

    /** A robot of the hospital, as its System Admin sees it. */
    public JsonObject robot(Persona.Hospital hospital, String robotId) {
        return json(as(Persona.adminOf(hospital)).get("/api/robots/fleet/" + hospital.fleetId + "/" + robotId), 200);
    }

    /** Registers a robot in the hospital, as its System Admin would (US03). It starts out REGISTERED. */
    public JsonObject registerRobot(Persona.Hospital hospital, String name, String type, double maxWeightKg) {
        JsonObject robot = new JsonObject();
        robot.addProperty("name", name);
        robot.addProperty("fleetId", hospital.fleetId);
        robot.addProperty("robotType", type);
        robot.addProperty("maxWeight", maxWeightKg);
        return json(as(Persona.adminOf(hospital)).post("/api/robots",
                RequestOptions.create().setHeader("Content-Type", JSON).setData(robot.toString())), 201);
    }

    /** The hospital's robot with that name, or null if it has none. */
    public JsonObject robotNamed(Persona.Hospital hospital, String name) {
        APIResponse response = as(Persona.adminOf(hospital)).get("/api/robots/fleet/" + hospital.fleetId);
        if (response.status() != 200) {
            throw new IllegalStateException("Listing robots answered " + response.status() + ": " + response.text());
        }
        for (var robot : JsonParser.parseString(response.text()).getAsJsonArray()) {
            if (name.equals(robot.getAsJsonObject().get("name").getAsString())) {
                return robot.getAsJsonObject();
            }
        }
        return null;
    }

    /** Moves the robot to another lifecycle state, as its System Admin would (US04). */
    public JsonObject changeLifecycle(Persona.Hospital hospital, String robotId, String lifecycle) {
        JsonObject body = new JsonObject();
        body.addProperty("lifecycle", lifecycle);
        return json(as(Persona.adminOf(hospital)).patch(
                "/api/robots/fleet/" + hospital.fleetId + "/" + robotId + "/lifecycle",
                RequestOptions.create().setHeader("Content-Type", JSON).setData(body.toString())), 200);
    }

    /** Reports the robot's battery level, as the robot (or the simulator) would (US05). */
    public JsonObject reportBattery(Persona.Hospital hospital, String robotId, double batteryPercent) {
        JsonObject body = new JsonObject();
        body.addProperty("battery", batteryPercent);
        return json(as(Persona.adminOf(hospital)).post("/api/robots/" + robotId + "/telemetry",
                RequestOptions.create().setHeader("Content-Type", JSON).setData(body.toString())), 200);
    }

    /** The hospital's alerts, open and acknowledged, whose message mentions the text; null if there is none. */
    public JsonObject alertMentioning(Persona.Hospital hospital, String text) {
        APIResponse response = as(Persona.adminOf(hospital)).get("/api/alerts/fleet/" + hospital.fleetId + "/history");
        if (response.status() != 200) {
            throw new IllegalStateException("Listing alerts answered " + response.status() + ": " + response.text());
        }
        for (var alert : JsonParser.parseString(response.text()).getAsJsonArray()) {
            if (alert.getAsJsonObject().get("message").getAsString().contains(text)) {
                return alert.getAsJsonObject();
            }
        }
        return null;
    }

    /** The hospital with that name, as the Platform Admin sees it; null if there is none. */
    public JsonObject hospitalNamed(String name) {
        APIResponse response = as(Persona.PLATFORM_ADMIN).get("/api/fleets");
        if (response.status() != 200) {
            throw new IllegalStateException("Listing hospitals answered " + response.status() + ": " + response.text());
        }
        for (var fleet : JsonParser.parseString(response.text()).getAsJsonArray()) {
            if (name.equals(fleet.getAsJsonObject().get("fleetName").getAsString())) {
                return fleet.getAsJsonObject();
            }
        }
        return null;
    }

    /** A hospital's revenue report for a month (US12), as the Platform Admin sees it. */
    public JsonObject monthlyReport(Persona.Hospital hospital, int year, int month) {
        return json(as(Persona.PLATFORM_ADMIN).get(
                "/api/pricing/reports/" + hospital.fleetId + "?year=" + year + "&month=" + month), 200);
    }

    /** Signs a visitor up as a patient of the hospital (US01): the registration endpoint needs no session. */
    public JsonObject signUp(String name, String email, String password, String address, Persona.Hospital hospital) {
        JsonObject visitor = new JsonObject();
        visitor.addProperty("name", name);
        visitor.addProperty("email", email);
        visitor.addProperty("password", password);
        visitor.addProperty("address", address);
        visitor.addProperty("fleetId", hospital.fleetId);
        APIRequestContext anonymous = playwright.request().newContext(new APIRequest.NewContextOptions().setBaseURL(baseUrl));
        try {
            return json(anonymous.post("/api/users/end-users",
                    RequestOptions.create().setHeader("Content-Type", JSON).setData(visitor.toString())), 201);
        } finally {
            anonymous.dispose();
        }
    }

    private APIRequestContext adminFor(JsonObject order) {
        return as(Persona.adminOf(Persona.Hospital.withFleetId(order.get("fleetId").getAsString())));
    }

    /** The persona's signed-in API session, opened on first use. */
    private APIRequestContext as(Persona persona) {
        return sessions.computeIfAbsent(persona, this::signIn);
    }

    private APIRequestContext signIn(Persona persona) {
        APIRequestContext session = playwright.request().newContext(new APIRequest.NewContextOptions().setBaseURL(baseUrl));
        JsonObject credentials = new JsonObject();
        credentials.addProperty("email", persona.email);
        credentials.addProperty("password", E2eConfig.PASSWORD);
        json(session.post("/api/auth/login",
                RequestOptions.create().setHeader("Content-Type", JSON).setData(credentials.toString())), 200);
        return session;
    }

    private static JsonObject json(APIResponse response, int expectedStatus) {
        if (response.status() != expectedStatus) {
            throw new IllegalStateException("Back door call to " + response.url() + " answered " + response.status()
                    + " instead of " + expectedStatus + ": " + response.text());
        }
        return JsonParser.parseString(response.text()).getAsJsonObject();
    }
}
