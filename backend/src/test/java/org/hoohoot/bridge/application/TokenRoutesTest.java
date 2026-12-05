package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.junit.QuarkusTest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
class TokenRoutesTest extends RouteTest {

    private static PlaylistSession playlist(String id) {
        return new PlaylistSession(id, "Name " + id, List.of(), null, List.of(), List.of(), List.of(), null, null, null,
                null, null, null);
    }

    private static List<String> fields(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String token() {
        return createToken(api, "Cadence").body().path("token").asText();
    }

    @Test
    void showsTheTokenOnceAndStoresOnlyItsHash() {
        Api.Reply reply = createToken(api, "  Cadence  ");

        JsonNode created = reply.body();
        String token = created.path("token").asText();
        assertEquals(List.of("id", "token"), fields(created));
        assertTrue(token.matches("pb_[A-Za-z0-9_-]{43}"));
        assertEquals("no-store", reply.header("Cache-Control"));
        Api.Reply listed = expect(200, api.get("/api/tokens"));
        assertFalse(listed.text().contains(token));
        assertEquals(1, listed.body().size());
        JsonNode entry = listed.body().path(0);
        assertEquals(List.of("id", "name", "createdAt"), fields(entry));
        assertEquals(created.path("id"), entry.path("id"));
        assertEquals("Cadence", entry.path("name").asText());
        Instant.parse(entry.path("createdAt").asText());
        String stored = rows().toString();
        assertTrue(stored.contains(sha256(token)));
        assertFalse(stored.contains(token));
        assertFalse(stored.contains(token.substring(3)));
        assertNotEquals(token, token());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}", "{\"name\":\"\"}", "{\"name\":\"   \"}", "{\"name\":7}", "{\"name\":\"a\\u0000b\"}",
        "{\"name\":\"1234567890123456789012345678901234567890123456789012345678901\"}"})
    void refusesANameThatIsNotOneToSixtyCharacters(String body) {
        Api.Reply reply = expect(400, api.post("/api/tokens", body));

        assertEquals("name must be 1 to 60 characters", reply.body().path("error").asText());
        assertTrue(expect(200, api.get("/api/tokens")).body().isEmpty());
    }

    @Test
    void acceptsANameOfSixtyCharacters() {
        createToken(api, "x".repeat(60));
    }

    @Test
    void identifiesTheUserAndRemembersTheLastUse() {
        seed(playlist("one"));
        Api client = tokenClient(token());

        assertEquals("listener", expect(200, client.get("/api/status")).body().path("username").asText());
        assertEquals("one", expect(200, client.get("/api/session")).body().path("playlistId").asText());

        Instant.parse(api.get("/api/tokens").body().path(0).path("lastUsedAt").asText());
    }

    @Test
    void keepsATokenOverARestart() {
        String token = token();

        restart();

        expect(200, tokenClient(token).get("/api/status"));
    }

    @Test
    void refusesAWrongOrRevokedToken() {
        JsonNode first = createToken(api, "First").body();
        String second = token();
        Api client = tokenClient(first.path("token").asText());
        expect(200, client.get("/api/status"));

        for (String wrong : List.of("pb_wrong", "", first.path("token").asText() + "x")) {
            Api.Reply refused = expect(401, tokenClient(wrong).get("/api/status"));
            assertEquals("Not signed in", refused.body().path("error").asText());
        }
        expect(200, api.delete("/api/tokens/" + first.path("id").asText()));
        expect(401, client.get("/api/status"));
        expect(404, api.delete("/api/tokens/" + first.path("id").asText()));
        expect(200, tokenClient(second).get("/api/status"));
    }

    @Test
    void letsATokenRevokeOnlyItself() {
        Api first = tokenClient(token());
        Api second = tokenClient(token());

        expect(200, first.delete("/api/tokens/current"));

        expect(401, first.get("/api/status"));
        expect(200, second.get("/api/status"));
        assertEquals(1, api.get("/api/tokens").body().size());
        expect(404, api.delete("/api/tokens/current"));
        assertEquals(1, api.get("/api/tokens").body().size());
    }

    @Test
    void keepsTheTokensOfOneUserFromAnother() {
        String id = createToken(api, "Cadence").body().path("id").asText();
        Api other = api.as("uid-2", "other");

        assertTrue(expect(200, other.get("/api/tokens")).body().isEmpty());
        expect(404, other.delete("/api/tokens/" + id));
        assertEquals(1, api.get("/api/tokens").body().size());
    }

    @Test
    void ignoresIdentityHeadersBesideAToken() {
        seed(playlist("one"));
        String token = token();
        Api forged = api.as("uid-2", "intruder").bearer(token);

        assertEquals("listener", expect(200, forged.get("/api/status")).body().path("username").asText());
        assertEquals("one", forged.get("/api/session").body().path("playlistId").asText());
        expect(401, api.bearer("pb_wrong").get("/api/status"));
        expect(401, api.with("Authorization", "bearer").get("/api/status"));
        expect(403, forged.get("/api/tokens"));
        assertEquals("listener", tokenClient(token).get("/api/status").body().path("username").asText());
    }

    @Test
    void leavesOtherAuthorizationSchemesToTheIdentityHeaders() {
        expect(200, api.with("Authorization", "Basic dXNlcjpwYXNz").get("/api/status"));
    }

    @Test
    void followsTheLatestSignInName() {
        Api client = tokenClient(token());

        expect(200, api.as("uid-1", "renamed").get("/api/status"));

        assertEquals("renamed", client.get("/api/status").body().path("username").asText());
        assertEquals("renamed", world.navidromeUsers.getLast());
    }

    @Test
    void refusesEveryForbiddenRouteToAToken() {
        JsonNode created = createToken(api, "Cadence").body();
        Api client = tokenClient(created.path("token").asText());
        List<String> before = rows().stream().filter(row -> !row.startsWith("api_token")).toList();

        List<Api.Reply> refused = List.of(
                client.get("/api/tokens"),
                client.post("/api/tokens", Map.of("name", "More")),
                client.delete("/api/tokens/" + created.path("id").asText()),
                client.get("/api/settings"),
                client.post("/api/settings", Map.of()),
                client.post("/api/connect", Map.of("demo", true)),
                client.post("/api/leave-demo"),
                client.get("/api/spotify/callback/nonce/oauth.html?access_token=a&expires_in=1"),
                client.with("Host", "bridge.test").get("/api/settings"));

        for (Api.Reply reply : refused) {
            assertEquals(403, reply.status(), reply.text());
            assertEquals("Forbidden", reply.body().path("error").asText());
            assertNull(reply.header("Location"));
        }
        assertEquals(1, api.get("/api/tokens").body().size());
        assertFalse(api.get("/api/status").body().path("demo").asBoolean(true));
        assertEquals(before, rows().stream().filter(row -> !row.startsWith("api_token")).toList());
    }
}
