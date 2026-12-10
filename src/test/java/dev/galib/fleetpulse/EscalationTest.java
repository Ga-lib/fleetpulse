package dev.galib.fleetpulse;

import static dev.galib.fleetpulse.Api.heartbeat;
import static dev.galib.fleetpulse.Api.kansai;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.galib.fleetpulse.common.AppClock;
import dev.galib.fleetpulse.monitor.MonitorService;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
class EscalationTest {
    @Inject
    MonitorService monitor;
    TestClock clock;

    @BeforeEach
    void installClock() {
        clock = TestClock.fresh();
        QuarkusMock.installMockForType(clock, AppClock.class);
    }

    private Object openFault(String code) {
        Api.Registered d = Api.register(kansai(), false, 30);
        heartbeat(d, code).statusCode(200);
        return Api.onlyIncidentOf(kansai(), d).get("id");
    }

    @Test
    void unacknowledgedIncidentClimbsTheEscalationLadder() {
        Object id = openFault("DOOR_OPEN"); // P2: 5 minutes per level
        String url = "/api/v1/incidents/" + id;

        clock.advance(Duration.ofMinutes(4));
        monitor.sweep();
        kansai().get(url).then().body("incident.escalationLevel", equalTo(1));

        clock.advance(Duration.ofSeconds(61));
        monitor.sweep();
        kansai().get(url).then().body("incident.escalationLevel", equalTo(2))
                .body("incident.assignedTo", equalTo("L2 shift supervisor"));

        clock.advance(Duration.ofMinutes(5));
        monitor.sweep();
        kansai().get(url).then().body("incident.escalationLevel", equalTo(3))
                .body("incident.assignedTo", equalTo("L3 operations manager"))
                .body("incident.nextEscalationAt", notNullValue());

        clock.advance(Duration.ofMinutes(5));
        monitor.sweep();
        kansai().get(url).then().body("incident.escalationLevel", equalTo(3))
                .body("incident.nextEscalationAt", nullValue())
                .body("timeline.kind", hasItem("ESCALATION_EXHAUSTED"));
    }

    @Test
    void acknowledgingStopsEscalationAndResolvingClosesTheIncident() {
        Object id = openFault("PRINTER"); // P3: 15 minutes
        String url = "/api/v1/incidents/" + id;

        clock.advance(Duration.ofSeconds(90));
        kansai().body(Map.of("note", "Technician dispatched")).post(url + "/acknowledge").then().statusCode(200)
                .body("incident.status", equalTo("ACKNOWLEDGED"))
                .body("incident.acknowledgedBy", equalTo("kansai.ops"))
                .body("incident.nextEscalationAt", nullValue());

        clock.advance(Duration.ofMinutes(20));
        monitor.sweep();
        kansai().get(url).then().body("incident.escalationLevel", equalTo(1));

        kansai().body(Map.of()).post(url + "/acknowledge").then().statusCode(409)
                .body("code", equalTo("INVALID_TRANSITION"));

        kansai().body(Map.of("note", "Printer roll replaced")).post(url + "/resolve").then().statusCode(200)
                .body("incident.status", equalTo("RESOLVED"))
                .body("incident.resolvedBy", equalTo("kansai.ops"));
        kansai().body(Map.of()).post(url + "/resolve").then().statusCode(409)
                .body("code", equalTo("INVALID_TRANSITION"));

        List<String> kinds = kansai().get(url).then().extract().jsonPath().getList("timeline.kind");
        assertEquals(List.of("OPENED", "ACKNOWLEDGED", "RESOLVED"), kinds);
        kansai().get(url).then().body("timeline[1].message", containsString("Technician dispatched"))
                .body("timeline[1].actor", equalTo("kansai.ops"));
    }

    @Test
    void overviewReportsResponseTimes() {
        Object id = openFault("STOCK_LOW");
        String url = "/api/v1/incidents/" + id;
        clock.advance(Duration.ofSeconds(90));
        kansai().body(Map.of()).post(url + "/acknowledge").then().statusCode(200);
        clock.advance(Duration.ofSeconds(210));
        kansai().body(Map.of()).post(url + "/resolve").then().statusCode(200);

        kansai().get("/api/v1/overview").then().statusCode(200)
                .body("mttaSeconds", notNullValue())
                .body("mttrSeconds", notNullValue())
                .body("devicesByStatus.DEGRADED", notNullValue());
    }
}
