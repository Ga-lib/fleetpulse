package dev.galib.fleetpulse;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Small helpers for calling the API as the two demo companies and as a device. */
public final class Api {
    private Api() {
    }

    public record Registered(String id, String token, String externalId) {
    }

    public static RequestSpecification bengal() {
        return as("bengal.ops");
    }

    public static RequestSpecification metro() {
        return as("metro.ops");
    }

    public static RequestSpecification as(String user) {
        return given().auth().preemptive().basic(user, "ops-secret").contentType(ContentType.JSON);
    }

    public static Map<String, Object> device(String externalId, boolean critical, int interval) {
        Map<String, Object> body = new HashMap<>();
        body.put("externalId", externalId);
        body.put("name", "Test device " + externalId);
        body.put("kind", "VENDING");
        body.put("location", "Test lab");
        body.put("critical", critical);
        body.put("heartbeatIntervalSec", interval);
        return body;
    }

    public static Registered register(RequestSpecification as, boolean critical, int interval) {
        String ext = "T-" + UUID.randomUUID().toString().substring(0, 8);
        var r = as.body(device(ext, critical, interval)).post("/api/v1/devices").then().statusCode(201).extract();
        return new Registered(r.path("device.id"), r.path("deviceToken"), ext);
    }

    public static ValidatableResponse heartbeat(Registered d, String errorCode) {
        Map<String, Object> body = new HashMap<>();
        body.put("errorCode", errorCode);
        body.put("temperatureC", 6.0);
        return given().contentType(ContentType.JSON).header("X-Device-Token", d.token()).body(body)
                .post("/ingest/v1/devices/" + d.id() + "/heartbeat").then();
    }

    /** All incidents (any status) of one device, as seen by the given operator. */
    public static List<Map<String, Object>> incidentsOf(RequestSpecification as, Registered d) {
        List<Map<String, Object>> all = as.get("/api/v1/incidents?active=false&limit=500")
                .then().statusCode(200).extract().jsonPath().getList("$");
        return all.stream().filter(i -> d.id().equals(i.get("deviceId"))).toList();
    }

    public static Map<String, Object> onlyIncidentOf(RequestSpecification as, Registered d) {
        List<Map<String, Object>> found = incidentsOf(as, d);
        if (found.size() != 1) {
            throw new AssertionError("Expected exactly one incident for " + d.externalId() + " but found " + found);
        }
        return found.get(0);
    }
}
