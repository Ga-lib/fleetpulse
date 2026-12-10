package dev.galib.fleetpulse;

import static dev.galib.fleetpulse.Api.heartbeat;
import static dev.galib.fleetpulse.Api.kansai;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.galib.fleetpulse.common.AppClock;
import dev.galib.fleetpulse.monitor.MonitorService;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
class HeartbeatFlowTest {
    @Inject
    MonitorService monitor;
    TestClock clock;

    @BeforeEach
    void installClock() {
        clock = TestClock.fresh();
        QuarkusMock.installMockForType(clock, AppClock.class);
    }

    @Test
    void registrationReturnsTokenOnceAndDeviceStartsPending() {
        Api.Registered d = Api.register(kansai(), false, 30);
        assertTrue(d.token().startsWith("fp_"));
        kansai().get("/api/v1/devices/" + d.id()).then().statusCode(200)
                .body("status", equalTo("PENDING"))
                .body("$", not(hasKey("deviceToken")))
                .body("$", not(hasKey("tokenHash")));
    }

    @Test
    void wrongTokenAndUnknownDeviceGetTheSameAnswer() {
        Api.Registered d = Api.register(kansai(), false, 30);
        heartbeat(new Api.Registered(d.id(), "fp_wrong", d.externalId()), null)
                .statusCode(401).body("code", equalTo("INVALID_DEVICE_TOKEN"));
        heartbeat(new Api.Registered("00000000-0000-0000-0000-000000000000", d.token(), "x"), null)
                .statusCode(401).body("code", equalTo("INVALID_DEVICE_TOKEN"));
    }

    @Test
    void healthyHeartbeatBringsDeviceOnline() {
        Api.Registered d = Api.register(kansai(), false, 30);
        heartbeat(d, null).statusCode(200).body("status", equalTo("ONLINE"));
        kansai().get("/api/v1/devices/" + d.id()).then().body("status", equalTo("ONLINE"))
                .body("temperatureC", equalTo(6.0f));
    }

    @Test
    void silentDeviceGoesOfflineOpensOneIncidentAndRecoversByItself() {
        Api.Registered d = Api.register(kansai(), false, 30);
        heartbeat(d, null).statusCode(200);

        clock.advance(Duration.ofSeconds(89));
        monitor.sweep();
        kansai().get("/api/v1/devices/" + d.id()).then().body("status", equalTo("ONLINE"));

        clock.advance(Duration.ofSeconds(2)); // 91 s > 3 missed beats of 30 s
        monitor.sweep();
        kansai().get("/api/v1/devices/" + d.id()).then().body("status", equalTo("OFFLINE"));
        Map<String, Object> incident = Api.onlyIncidentOf(kansai(), d);
        assertEquals("HEARTBEAT_MISSED", incident.get("type"));
        assertEquals("P2", incident.get("severity"));
        assertEquals("OPEN", incident.get("status"));

        clock.advance(Duration.ofSeconds(30));
        monitor.sweep();
        assertEquals(1, Api.incidentsOf(kansai(), d).size(), "no duplicate incident while still silent");

        heartbeat(d, null).statusCode(200).body("status", equalTo("ONLINE"));
        Map<String, Object> resolved = Api.onlyIncidentOf(kansai(), d);
        assertEquals("RESOLVED", resolved.get("status"));
        assertEquals("system", resolved.get("resolvedBy"));
        List<String> kinds = kansai().get("/api/v1/incidents/" + resolved.get("id")).then().statusCode(200)
                .extract().jsonPath().getList("timeline.kind");
        assertEquals(List.of("OPENED", "AUTO_RESOLVED"), kinds);
    }

    @Test
    void outageOfACriticalDeviceIsP1() {
        Api.Registered d = Api.register(kansai(), true, 15);
        heartbeat(d, null).statusCode(200);
        clock.advance(Duration.ofSeconds(46));
        monitor.sweep();
        assertEquals("P1", Api.onlyIncidentOf(kansai(), d).get("severity"));
    }

    @Test
    void faultCodeOpensIncidentWithCatalogueSeverityAndClosesWhenHealthy() {
        Api.Registered d = Api.register(kansai(), false, 30);
        heartbeat(d, "TAMPER").statusCode(200).body("status", equalTo("DEGRADED"));
        heartbeat(d, "TAMPER").statusCode(200);

        Map<String, Object> incident = Api.onlyIncidentOf(kansai(), d);
        assertEquals("DEVICE_FAULT", incident.get("type"));
        assertEquals("P1", incident.get("severity"));
        assertEquals("TAMPER", incident.get("errorCode"));
        kansai().get("/api/v1/incidents/" + incident.get("id")).then()
                .body("incident.title", startsWith("Tamper alarm"))
                .body("incident.assignedTo", equalTo("L1 on-call engineer"));

        heartbeat(d, null).statusCode(200).body("status", equalTo("ONLINE"));
        assertEquals("RESOLVED", Api.onlyIncidentOf(kansai(), d).get("status"));
    }

    @Test
    void invalidHeartbeatIsRejected() {
        Api.Registered d = Api.register(kansai(), false, 30);
        given().contentType(ContentType.JSON).header("X-Device-Token", d.token())
                .body(Map.of("errorCode", "lower case!", "temperatureC", 999))
                .post("/ingest/v1/devices/" + d.id() + "/heartbeat")
                .then().statusCode(400).body("code", equalTo("VALIDATION_FAILED"))
                .body("errors", hasKey("errorCode")).body("errors", hasKey("temperatureC"));
    }
}
