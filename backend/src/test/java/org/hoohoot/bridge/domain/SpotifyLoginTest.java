package org.hoohoot.bridge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class SpotifyLoginTest {

    private static final Duration TEN_MINUTES = Duration.ofMinutes(10);
    private static final String PREFIX = "https://bridge.test/api/spotify/callback/";
    private static final Map<String, List<String>> GRANT = Map.of(
            "access_token", List.of("access-1"),
            "expires_in", List.of("3600"),
            "refresh_token", List.of("refresh-1"));

    private static final class FakeSpotify implements SpotifyClient {

        private final List<String> connections = new ArrayList<>();

        @Override
        public String getAuthUrl(String state) {
            return "authorize:" + state;
        }

        @Override
        public void connect(String accessToken, Duration lifetime) {
            connections.add(accessToken + " " + lifetime.toSeconds());
        }

        @Override
        public boolean isConnected() {
            return !connections.isEmpty();
        }

        @Override
        public List<SpotifyPlaylist> listPlaylists() {
            return List.of();
        }

        @Override
        public SpotifyPlaylistTracks getPlaylistTracks(String playlistId) {
            return new SpotifyPlaylistTracks(List.of(), 0);
        }
    }

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-05T10:00:00Z"));
    private final InstantSource clock = now::get;
    private final FakeSpotify spotify = new FakeSpotify();
    private final SpotifyLogin login = new SpotifyLogin("https://bridge.test/", clock);

    private static String nonce(SpotifyLogin.Start start) {
        return start.state().substring(PREFIX.length(), start.state().length() - "/oauth.html".length());
    }

    @Test
    void createsAThirtyTwoByteNonceInAStateWithoutAQuery() {
        SpotifyLogin.Start start = login.begin(spotify, false);

        assertTrue(start.state().startsWith(PREFIX));
        assertTrue(start.state().endsWith("/oauth.html"));
        assertFalse(start.state().contains("?"));
        assertTrue(nonce(start).matches("[0-9a-f]{64}"));
        assertEquals("authorize:" + start.state(), start.url());
    }

    @Test
    void acceptsACorrectCallbackOnce() {
        String nonce = nonce(login.begin(spotify, false));

        assertEquals(SpotifyLogin.Outcome.CONNECTED, login.complete(nonce, GRANT));
        assertEquals(SpotifyLogin.Outcome.FAILED, login.complete(nonce, GRANT));
        assertEquals(List.of("access-1 3600"), spotify.connections);
    }

    @Test
    void usesANewNonceForEachLoginAndReplacesTheEarlierOne() {
        String first = nonce(login.begin(spotify, false));
        String second = nonce(login.begin(spotify, false));

        assertNotEquals(first, second);
        assertEquals(SpotifyLogin.Outcome.FAILED, login.complete(first, GRANT));
        assertEquals(SpotifyLogin.Outcome.CONNECTED, login.complete(second, GRANT));
        assertEquals(1, spotify.connections.size());
    }

    @Test
    void refusesACallbackWithNoPendingLogin() {
        assertEquals(SpotifyLogin.Outcome.FAILED, login.complete("anything", GRANT));
        assertTrue(spotify.connections.isEmpty());
    }

    @Test
    void keepsThePendingLoginWhenTheNonceIsMissing() {
        String nonce = nonce(login.begin(spotify, false));

        assertEquals(SpotifyLogin.Outcome.FAILED, login.complete(null, GRANT));
        assertEquals(SpotifyLogin.Outcome.CONNECTED, login.complete(nonce, GRANT));
    }

    @Test
    void keepsThePendingLoginWhenTheNonceIsWrong() {
        String nonce = nonce(login.begin(spotify, false));

        assertEquals(SpotifyLogin.Outcome.FAILED, login.complete(nonce.substring(1) + "x", GRANT));
        assertTrue(spotify.connections.isEmpty());
        assertEquals(SpotifyLogin.Outcome.CONNECTED, login.complete(nonce, GRANT));
    }

    @Test
    void clearsAnExpiredLogin() {
        Instant started = now.get();
        String nonce = nonce(login.begin(spotify, false));
        now.set(started.plus(TEN_MINUTES).plusMillis(1));

        assertEquals(SpotifyLogin.Outcome.FAILED, login.complete(nonce, GRANT));
        now.set(started);
        assertEquals(SpotifyLogin.Outcome.FAILED, login.complete(nonce, GRANT));
        assertTrue(spotify.connections.isEmpty());
    }

    @Test
    void acceptsACallbackJustBeforeTenMinutes() {
        String nonce = nonce(login.begin(spotify, false));
        now.set(now.get().plus(TEN_MINUTES).minusMillis(1));

        assertEquals(SpotifyLogin.Outcome.CONNECTED, login.complete(nonce, GRANT));
    }

    static Stream<Map<String, List<String>>> unusableAnswers() {
        List<String> token = List.of("access-1");
        List<String> seconds = List.of("3600");
        return Stream.of(
                Map.of("expires_in", seconds),
                Map.of("access_token", List.of(""), "expires_in", seconds),
                Map.of("access_token", token),
                Map.of("access_token", token, "expires_in", List.of("0")),
                Map.of("access_token", token, "expires_in", List.of("soon")),
                Map.of("access_token", List.of("a", "b"), "expires_in", seconds),
                Map.of("access_token", token, "expires_in", List.of("3600", "3600")),
                Map.of("error", List.of("access_denied"), "access_token", token, "expires_in", seconds));
    }

    @ParameterizedTest
    @MethodSource("unusableAnswers")
    void spendsTheLoginOnAnUnusableAnswer(Map<String, List<String>> query) {
        String nonce = nonce(login.begin(spotify, false));

        assertEquals(SpotifyLogin.Outcome.FAILED, login.complete(nonce, query));
        assertEquals(SpotifyLogin.Outcome.FAILED, login.complete(nonce, GRANT));
        assertTrue(spotify.connections.isEmpty());
    }

    @Test
    void tellsALoginStartedForAnAppApart() {
        String nonce = nonce(login.begin(spotify, true));

        assertEquals(SpotifyLogin.Outcome.CONNECTED_FOR_APP, login.complete(nonce, GRANT));
    }

    @Test
    void forgetsAPendingLoginWhenCleared() {
        String nonce = nonce(login.begin(spotify, false));
        login.clear();

        assertEquals(SpotifyLogin.Outcome.FAILED, login.complete(nonce, GRANT));
        assertTrue(spotify.connections.isEmpty());
    }
}
