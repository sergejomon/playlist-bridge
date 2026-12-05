package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.junit.jupiter.api.Test;

@QuarkusTest
@TestProfile(UntrustedProxyTest.OtherProxy.class)
class UntrustedProxyTest extends RouteTest {

    public static class OtherProxy implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("bridge.trusted-proxies", "10.0.0.0/8");
        }
    }

    @Inject
    Tokens tokens;

    @Test
    void acceptsATokenFromAnyAddress() {
        String token = tokens.create(new User("uid-1", "listener"), "Cadence").token();

        Api.Reply reply = expect(200, tokenClient(token).get("/api/status"));

        assertEquals("listener", reply.body().path("username").asText());
    }

    @Test
    void refusesForgedIdentityHeadersFromAnUntrustedAddress() {
        seed(new PlaylistSession("pl", "Secret list", List.of(), null, List.of(), List.of(), List.of(), null, null,
                null, null, null, null));
        List<Api.Reply> replies = List.of(
                api.get("/api/status"),
                api.get("/api/session"),
                api.get("/api/bridges"),
                api.get("/api/playlists"),
                api.get("/api/settings"),
                api.get("/api/spotify/auth-url"),
                api.get("/api/spotify/callback/nonce/oauth.html?access_token=a&expires_in=1"),
                api.with("x-forwarded-for", "10.0.0.1").get("/api/session"),
                api.post("/api/connect", Map.of("demo", true)),
                api.post("/api/bridges/remove", Map.of("playlistId", "pl")));

        for (Api.Reply reply : replies) {
            assertEquals(401, reply.status(), reply.text());
            assertFalse(reply.text().contains("Secret list"));
        }
        assertEquals(1, saved().sessions().size());
    }
}
