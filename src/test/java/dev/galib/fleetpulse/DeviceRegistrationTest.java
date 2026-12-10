package dev.galib.fleetpulse;

import static dev.galib.fleetpulse.Api.bengal;
import static dev.galib.fleetpulse.Api.metro;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;

import io.quarkus.test.junit.QuarkusTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

@QuarkusTest
class DeviceRegistrationTest {

    @Test
    void invalidRegistrationListsEveryBadField() {
        Map<String, Object> body = Api.device("has space", false, 0);
        body.put("name", " ");
        bengal().body(body).post("/api/v1/devices").then().statusCode(400)
                .contentType("application/problem+json")
                .body("code", equalTo("VALIDATION_FAILED"))
                .body("errors", hasKey("externalId"))
                .body("errors", hasKey("name"))
                .body("errors", hasKey("heartbeatIntervalSec"));
    }

    @Test
    void externalIdIsUniquePerCompanyNotGlobally() {
        String ext = "DUP-" + UUID.randomUUID().toString().substring(0, 6);
        bengal().body(Api.device(ext, false, 30)).post("/api/v1/devices").then().statusCode(201);
        bengal().body(Api.device(ext, false, 30)).post("/api/v1/devices").then().statusCode(409)
                .body("code", equalTo("DUPLICATE_DEVICE"));
        metro().body(Api.device(ext, false, 30)).post("/api/v1/devices").then().statusCode(201);
    }

    @Test
    void malformedJsonIsAClearError() {
        bengal().body("{ not json").post("/api/v1/devices").then().statusCode(400)
                .contentType("application/problem+json")
                .body("code", equalTo("MALFORMED_JSON"));
    }
}
