package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
class SettingsRoutesTest extends RouteTest {

    private static final String SERVER_SETTINGS = "Settings are set on the server";

    @Test
    void neverReturnsASecret() throws JsonProcessingException {
        Api.Reply reply = expect(200, api.get("/api/settings"));

        assertEquals(new ObjectMapper().readTree("""
                {"lidarr":{"url":"https://lidarr.test","authentikUsername":"","hasApiKey":true,"hasAppPassword":false},
                 "navidrome":{"url":"http://127.0.0.1:2","username":"listener","hasPassword":false},
                 "spotify":{"clientId":"848082790c32436d8a0405fddca0aa18"},
                 "environment":{"lidarrApiKey":true,"authentikAppPassword":false,"navidromePassword":false}}
                """), reply.body());
        assertFalse(reply.text().contains("lidarr-key-1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"service\":\"lidarr\",\"values\":{\"url\":\"https://other.test\",\"apiKey\":\"k\"}}",
        "{\"service\":\"navidrome\",\"values\":{\"url\":\"http://other.test\",\"username\":\"else\"}}",
        "{\"service\":\"spotify\",\"values\":{\"clientId\":\"x\"}}",
        "{\"service\":\"other\",\"values\":{}}",
        "{}"})
    void refusesToSaveSettings(String body) {
        Api.Reply reply = expect(409, api.post("/api/settings", body));

        assertEquals(SERVER_SETTINGS, reply.body().path("error").asText());
        assertEquals(List.of(), rows());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"demo\":false}",
        "{\"demo\":\"true\"}",
        "{\"demo\":false,\"lidarr\":{\"url\":\"https://lidarr.test\"}}",
        "{}"})
    void refusesARealConnection(String body) {
        Api.Reply reply = expect(409, api.post("/api/connect", body));

        assertEquals(SERVER_SETTINGS, reply.body().path("error").asText());
        assertEquals(List.of(), rows());
    }

    @Test
    void offersDemoModeWhenItIsAvailable() {
        assertTrue(api.get("/api/status").body().path("demoAvailable").asBoolean());
    }

    @Test
    void refusesDemoModeWhenItIsNotAvailable() {
        world.demoAvailable = false;

        Api.Reply reply = expect(409, api.post("/api/connect", Map.of("demo", true)));

        assertEquals("Demo mode is only available in local development", reply.body().path("error").asText());
        JsonNode status = api.get("/api/status").body();
        assertFalse(status.path("demo").asBoolean(true));
        assertFalse(status.path("demoAvailable").asBoolean(true));
    }

    @Test
    void hasNothingToLeaveWithoutDemoMode() {
        expect(409, api.post("/api/leave-demo"));
        assertFalse(api.get("/api/status").body().path("canLeaveDemo").asBoolean(true));
        expect(200, api.post("/api/connect", Map.of("demo", true)));
        expect(200, api.post("/api/leave-demo"));
        expect(409, api.post("/api/leave-demo"));
    }
}
