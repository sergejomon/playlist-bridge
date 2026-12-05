package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.application.SpotifyFake.begin;
import static org.hoohoot.bridge.application.SpotifyFake.callback;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.junit.QuarkusTest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
class SpotifyLoginRoutesTest extends RouteTest {

    private SpotifyFake spotify;

    @BeforeEach
    void fakeSpotify() {
        spotify = new SpotifyFake(world);
    }

    @AfterEach
    void stopSpotify() {
        spotify.close();
    }

    private boolean connected() {
        return api.get("/api/status").body().path("spotifyConnected").asBoolean();
    }

    private static void redirects(String location, Api.Reply reply) {
        expect(302, reply);
        assertEquals(location, reply.header("Location"));
        assertEquals("", reply.text());
    }

    @Test
    void sendsTheCallbackAddressAsTheStateOfTheRelay() {
        JsonNode start = expect(200, api.get("/api/spotify/auth-url")).body();
        String state = start.path("state").asText();
        String url = start.path("url").asText();

        assertTrue(state.matches("https://bridge\\.test/api/spotify/callback/[0-9a-f]{64}/oauth\\.html"), state);
        assertTrue(url.contains("redirect_uri=" + URLEncoder.encode("https://spotify.lidarr.audio/auth",
                StandardCharsets.UTF_8)), url);
        assertTrue(url.contains("state=" + URLEncoder.encode(state, StandardCharsets.UTF_8)), url);
    }

    @Test
    void connectsOnACorrectCallbackAndRedirectsToACleanAddress() {
        assertFalse(connected());

        redirects("/", spotify.logIn(api));

        assertTrue(connected());
        expect(200, api.get("/api/playlists"));
        assertEquals("Bearer " + spotify.accessToken, spotify.server.last().header("Authorization"));
    }

    @Test
    void replacesAnEarlierPendingLogin() {
        String first = begin(api);
        String second = begin(api);

        assertNotEquals(first, second);
        redirects("/spotify-failed", callback(api, first, spotify.grant()));
        assertFalse(connected());
        redirects("/", callback(api, second, spotify.grant()));
    }

    @Test
    void refusesACallbackWithNoPendingLogin() {
        redirects("/spotify-failed", callback(api, "anything", spotify.grant()));

        assertFalse(connected());
    }

    @Test
    void keepsThePendingLoginWhenTheNonceIsWrongOrMissing() {
        String nonce = begin(api);

        expect(404, api.get("/api/spotify/callback?" + spotify.grant()));
        redirects("/spotify-failed", callback(api, nonce.substring(1) + "x", spotify.grant()));
        redirects("/", callback(api, nonce, spotify.grant()));
    }

    @Test
    void redirectsCleanlyWhenTheDatabaseFailsBeforeTheCallback() {
        String nonce = begin(api);
        sql("ALTER TABLE api_token RENAME TO api_token_away");
        sql("ALTER TABLE playlist_session RENAME TO playlist_session_away");
        try {
            redirects("/spotify-failed", callback(api, nonce, spotify.grant()));
            redirects("/spotify-failed", callback(api.bearer("pb_unknown"), nonce, spotify.grant()));
            redirects("/spotify-failed", callback(api.with("X-Playlist-Id", "pl"), nonce, spotify.grant()));
            expect(500, api.get("/api/spotify/auth-url"));
        } finally {
            sql("ALTER TABLE api_token_away RENAME TO api_token");
            sql("ALTER TABLE playlist_session_away RENAME TO playlist_session");
        }
        redirects("/", callback(api.with("X-Playlist-Id", "pl"), nonce, spotify.grant()));
    }

    @Test
    void connectsOnlyOnceWhenTheCallbackIsRepeated() {
        String nonce = begin(api);

        redirects("/", callback(api, nonce, spotify.grant()));
        redirects("/spotify-failed", callback(api, nonce, spotify.grant()));
    }

    @Test
    void spendsTheLoginWhenTheTokenIsMissing() {
        String nonce = begin(api);

        redirects("/spotify-failed", callback(api, nonce, "expires_in=3600"));
        redirects("/spotify-failed", callback(api, nonce, spotify.grant()));
        assertFalse(connected());
    }

    @Test
    void doesNotEchoAnErrorFromSpotify() {
        Api.Reply reply = callback(api, begin(api), "error=access_denied%3Cscript%3E&" + spotify.grant());

        redirects("/spotify-failed", reply);
        assertFalse(reply.headers().map().toString().contains("access_denied"));
        assertFalse(connected());
    }

    @Test
    void refusesRepeatedQueryParameters() {
        redirects("/spotify-failed", callback(api, begin(api), "access_token=other&" + spotify.grant()));

        assertFalse(connected());
    }

    @Test
    void forgetsAPendingLoginWhenTheModeChanges() {
        String first = begin(api);
        expect(200, api.post("/api/connect", Map.of("demo", true)));
        redirects("/spotify-failed", callback(api, first, spotify.grant()));

        assertEquals("demo://spotify-auth", api.get("/api/spotify/auth-url").body().path("url").asText());
        expect(200, api.post("/api/leave-demo"));

        assertFalse(connected());
    }

    @Test
    void leavesDemoModeWithTheLoginIntactAndWritesNothing() {
        redirects("/", spotify.logIn(api));
        expect(409, api.post("/api/leave-demo"));
        expect(200, api.post("/api/connect", Map.of("demo", true)));
        assertTrue(api.get("/api/status").body().path("canLeaveDemo").asBoolean());
        var before = rows();

        expect(200, api.post("/api/leave-demo"));

        JsonNode status = api.get("/api/status").body();
        assertFalse(status.path("demo").asBoolean(true));
        assertTrue(status.path("configured").asBoolean());
        assertTrue(status.path("spotifyConnected").asBoolean());
        assertFalse(status.path("canLeaveDemo").asBoolean(true));
        assertEquals(before, rows());
    }
}
