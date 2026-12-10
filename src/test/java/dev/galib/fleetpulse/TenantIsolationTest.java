package dev.galib.fleetpulse;

import static dev.galib.fleetpulse.Api.heartbeat;
import static dev.galib.fleetpulse.Api.kansai;
import static dev.galib.fleetpulse.Api.metro;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.junit.QuarkusTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@QuarkusTest
class TenantIsolationTest {

    @Test
    void anotherCompanyCannotSeeOrChangeYourDevicesOrIncidents() {
        Api.Registered d = Api.register(kansai(), false, 30);
        heartbeat(d, "CASH_JAM").statusCode(200);
        Object incidentId = Api.onlyIncidentOf(kansai(), d).get("id");

        metro().get("/api/v1/devices/" + d.id()).then().statusCode(404).body("code", equalTo("NOT_FOUND"));
        metro().get("/api/v1/devices").then().statusCode(200).body("id", not(hasItem(d.id())));
        metro().get("/api/v1/incidents?active=false&limit=500").then().statusCode(200)
                .body("deviceId", not(hasItem(d.id())));
        metro().get("/api/v1/incidents/" + incidentId).then().statusCode(404);
        metro().body(Map.of()).post("/api/v1/incidents/" + incidentId + "/acknowledge").then().statusCode(404);
        metro().body(Map.of()).post("/api/v1/incidents/" + incidentId + "/resolve").then().statusCode(404);

        kansai().get("/api/v1/incidents/" + incidentId).then().statusCode(200)
                .body("incident.status", equalTo("OPEN"));
    }

    @Test
    void eachCompanyListsOnlyItsOwnFleet() {
        List<String> metroLocations = metro().get("/api/v1/devices").then().statusCode(200)
                .extract().jsonPath().getList("location");
        assertTrue(metroLocations.size() >= 6);
        metro().get("/api/v1/devices").then().body("externalId", hasItem("KS-SHJ-01"))
                .body("externalId", not(hasItem("VM-OSK-001")));
        kansai().get("/api/v1/devices").then().body("externalId", hasItem("VM-OSK-001"))
                .body("externalId", not(hasItem("KS-SHJ-01")))
                .body("tenantId", everyItem(equalTo(null)));
        metro().get("/api/v1/overview").then().statusCode(200).body("devices", equalTo(metroLocations.size()));
    }

    @Test
    void operatorEndpointsNeedAValidLogin() {
        given().get("/api/v1/devices").then().statusCode(401);
        given().get("/api/v1/incidents").then().statusCode(401);
        given().get("/api/v1/overview").then().statusCode(401);
        given().auth().preemptive().basic("kansai.ops", "wrong").get("/api/v1/devices").then().statusCode(401);
    }

    @Test
    void meShowsTheOperatorsCompany() {
        kansai().get("/api/v1/me").then().statusCode(200)
                .body("tenantId", equalTo("kansai-vending")).body("tenantName", equalTo("Kansai Vending Co."));
        metro().get("/api/v1/me").then().statusCode(200).body("tenantId", equalTo("metro-kiosk"));
    }
}
