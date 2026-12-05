package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
@TestProfile(ScreensTest.BuiltClient.class)
class ScreensTest extends RouteTest {

    private static final String PAGE = "<div id=\"app\">";

    public static class BuiltClient implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.quinoa", "true");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/playlists", "/tokens", "/spotify-connected", "/spotify-failed"})
    void servesTheClientOnItsRoutes(String path) {
        Api.Reply reply = expect(200, api.get(path));

        assertTrue(reply.text().contains(PAGE), reply.text());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api", "/api/unknown", "/api/spotify/callback"})
    void leavesTheApiAlone(String path) {
        Api.Reply reply = expect(404, api.get(path));

        assertFalse(reply.text().contains(PAGE), reply.text());
    }

    @Test
    void doesNotServeTheClientOnTheApiAddress() {
        expect(403, api.with("Host", "api.bridge.test").get("/tokens"));
    }
}
