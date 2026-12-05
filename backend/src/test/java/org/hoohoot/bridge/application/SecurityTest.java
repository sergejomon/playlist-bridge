package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.quarkus.test.junit.QuarkusTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
class SecurityTest extends RouteTest {

    @ParameterizedTest
    @ValueSource(strings = {"bridge.test", "bridge.test:443", "BRIDGE.test"})
    void acceptsThePublicHost(String host) {
        expect(200, api.with("Host", host).get("/api/status"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "evil.example", "bridge.test:444", "bridge.test.evil.example", "127.0.0.1", "localhost", "[::1]"})
    void refusesAnyOtherHost(String host) {
        Api.Reply reply = expect(403, api.with("Host", host).get("/api/status"));

        assertEquals("Forbidden", reply.body().path("error").asText());
    }

    @Test
    void refusesTheLoopbackHostOutsideDevelopment() {
        expect(403, api.with("Host", "127.0.0.1:" + base.getPort()).get("/api/status"));
        expect(403, api.with("Host", "localhost:" + base.getPort()).get("/api/status"));
    }

    @Test
    void refusesABadHostBeforeTheBodyIsParsed() {
        expect(403, api.with("Host", "evil.example").post("/api/connect", "{not json"));
        expect(400, api.post("/api/connect", "{not json"));
    }

    @Test
    void allowsARequestWithoutAnOrigin() {
        expect(200, api.get("/api/status"));
    }

    @Test
    void acceptsThePublicOrigin() {
        expect(200, api.with("Origin", "https://bridge.test").get("/api/status"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "null", "", "http://evil.example", "http://bridge.test", "https://bridge.test:444",
        "https://bridge.test.evil.example", "http://localhost:5173", "http://127.0.0.1:5173"})
    void refusesAnyOtherOrigin(String origin) {
        expect(403, api.with("Origin", origin).get("/api/status"));
    }

    @Test
    void refusesACrossSitePostToConnect() {
        expect(403, api.with("Origin", "http://evil.example").post("/api/connect", Map.of("demo", true)));
        assertEquals(false, api.get("/api/status").body().path("demo").asBoolean(true));
    }

    @Test
    void refusesARequestWithoutAnIdentity() {
        Api anonymous = Api.anonymous(base).with("Host", "bridge.test");

        Api.Reply reply = expect(401, anonymous.get("/api/status"));
        assertEquals("Not signed in", reply.body().path("error").asText());
        expect(401, anonymous.with("x-authentik-uid", "uid-1").get("/api/status"));
        expect(401, anonymous.with("x-authentik-username", "listener").get("/api/status"));
        expect(401, api.as("../uid", "listener").get("/api/status"));
        expect(401, api.as("uid-1", "").get("/api/status"));
        expect(401, api.with("X-Authentik-Uid", "uid-2").get("/api/status"));
    }
}
