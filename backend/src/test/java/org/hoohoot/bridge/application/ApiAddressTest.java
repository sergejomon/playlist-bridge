package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.quarkus.test.junit.QuarkusTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
class ApiAddressTest extends RouteTest {

    private static final String FOREIGN = "https://cadence.example";

    private String token() {
        return createToken(api, "Cadence").body().path("token").asText();
    }

    private Api anonymous(String host) {
        return Api.anonymous(base).with("Host", host);
    }

    @ParameterizedTest
    @ValueSource(strings = {"api.bridge.test", "api.bridge.test:443", "API.bridge.test", "bridge.test"})
    void acceptsATokenOnBothAddresses(String host) {
        expect(200, anonymous(host).bearer(token()).get("/api/status"));
    }

    @Test
    void tellsABrowserSignInTheApiAddress() {
        Api.Reply reply = expect(200, api.get("/api/status"));

        assertEquals("https://api.bridge.test", reply.body().path("apiUrl").asText());
    }

    @Test
    void leavesTheApiAddressOutForATokenOnBothAddresses() {
        String token = token();

        for (String host : List.of("api.bridge.test", "bridge.test")) {
            Api.Reply reply = expect(200, anonymous(host).bearer(token).get("/api/status"));
            assertFalse(reply.body().has("apiUrl"));
        }
    }

    @Test
    void refusesATokenOnAnyOtherHost() {
        String token = token();

        for (String host : List.of("evil.example", "api.bridge.test:444", "api.bridge.test.evil.example")) {
            expect(403, anonymous(host).bearer(token).get("/api/status"));
        }
    }

    @Test
    void servesTheApiAddressOnlyToTokens() {
        expect(403, api.with("Host", "api.bridge.test").get("/api/status"));
        expect(403, api.with("Host", "api.bridge.test").get("/api/tokens"));
        expect(403, anonymous("api.bridge.test").get("/api/status"));
        expect(403, anonymous("api.bridge.test").with("Authorization", "Basic dXNlcjpwYXNz").get("/api/status"));
    }

    @Test
    void servesOnlyTheApiOnTheApiAddress() {
        Api client = anonymous("api.bridge.test").bearer(token());

        for (String path : List.of("/", "/index.html", "/api/../index.html", "/q/health")) {
            expect(403, client.get(path));
        }
    }

    @Test
    void letsATokenComeFromAnyOriginWithoutCredentials() {
        Api client = tokenClient(token()).with("Origin", FOREIGN);

        Api.Reply reply = expect(200, client.get("/api/status"));

        assertEquals("*", reply.header("Access-Control-Allow-Origin"));
        assertNull(reply.header("Access-Control-Allow-Credentials"));
        Api.Reply refused = expect(401, tokenClient("pb_wrong").with("Origin", FOREIGN).get("/api/status"));
        assertEquals("*", refused.header("Access-Control-Allow-Origin"));
    }

    @Test
    void keepsTheOriginCheckForTheBrowserSession() {
        Api.Reply reply = expect(403, api.with("Origin", FOREIGN).get("/api/status"));

        assertNull(reply.header("Access-Control-Allow-Origin"));
        assertNull(api.get("/api/status").header("Access-Control-Allow-Origin"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"api.bridge.test", "bridge.test"})
    void answersAPreflightWithoutAuthentication(String host) {
        Api.Reply reply = expect(204, anonymous(host)
                .with("Origin", FOREIGN)
                .with("Access-Control-Request-Method", "DELETE")
                .with("Access-Control-Request-Headers", "authorization,x-playlist-id")
                .options("/api/tokens/current"));

        assertEquals("*", reply.header("Access-Control-Allow-Origin"));
        assertEquals("Authorization, Content-Type, X-Playlist-Id", reply.header("Access-Control-Allow-Headers"));
        assertEquals("GET, POST, DELETE", reply.header("Access-Control-Allow-Methods"));
        assertNull(reply.header("Access-Control-Allow-Credentials"));
    }

    @Test
    void refusesAPreflightForAnotherHostOrOutsideTheApi() {
        expect(403, anonymous("evil.example")
                .with("Origin", FOREIGN)
                .with("Access-Control-Request-Method", "GET")
                .options("/api/status"));
        expect(403, anonymous("api.bridge.test")
                .with("Origin", FOREIGN)
                .with("Access-Control-Request-Method", "GET")
                .options("/"));
        expect(403, anonymous("api.bridge.test").with("Origin", FOREIGN).options("/api/status"));
    }
}
