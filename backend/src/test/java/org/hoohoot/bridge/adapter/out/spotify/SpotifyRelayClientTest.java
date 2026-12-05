package org.hoohoot.bridge.adapter.out.spotify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.junit.QuarkusTest;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.hoohoot.bridge.adapter.out.FakeHttpServer;
import org.hoohoot.bridge.adapter.out.FakeHttpServer.Reply;
import org.hoohoot.bridge.domain.SpotifyException;
import org.hoohoot.bridge.domain.SpotifyPlaylist;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.hoohoot.bridge.domain.SpotifyTrack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
class SpotifyRelayClientTest {

    private static final String EXPIRED = "Spotify login expired. Connect Spotify again.";

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-05T10:00:00Z"));
    private final List<Long> waits = new ArrayList<>();
    private FakeHttpServer server;
    private SpotifyRelayClient spotify;

    @BeforeEach
    void start() {
        server = new FakeHttpServer();
        InstantSource clock = now::get;
        spotify = new SpotifyRelayClient(URI.create(server.url()), clock, waits::add);
        spotify.connect("access-1", Duration.ofHours(1));
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private static Reply page(String items, String next) {
        return Reply.ok("{\"items\":[" + items + "],\"next\":" + (next == null ? "null" : "\"" + next + "\"") + "}");
    }

    private static String entry(String id, String key, String extra) {
        return "{\"is_local\":false,\"" + key + "\":{\"id\":\"" + id + "\",\"type\":\"track\",\"name\":\"" + id
                + "\",\"artists\":[{\"name\":\"A\"}]" + extra + "}}";
    }

    private List<String> urls() {
        return server.requests().stream().map(r -> r.path() + "?" + r.rawQuery()).toList();
    }

    @Test
    void readsCountsFromItemsAndFallsBackToTracks() {
        server.answerInTurn(page(
                "{\"id\":\"1\",\"name\":\"New\",\"items\":{\"total\":7},\"images\":[{\"url\":\"cover\"}]},null,"
                        + "{\"id\":\"2\",\"name\":\"Old\",\"tracks\":{\"total\":4}}",
                null));

        List<SpotifyPlaylist> playlists = spotify.listPlaylists();

        assertEquals(
                List.of(new SpotifyPlaylist("1", "New", 7, "cover"), new SpotifyPlaylist("2", "Old", 4, null)),
                playlists);
        assertEquals(List.of("/v1/me/playlists?limit=50"), urls());
        assertEquals("Bearer access-1", server.last().header("Authorization"));
    }

    @Test
    void readsItemsInOrderWithDuplicatesAndCountsSkippedEntries() {
        String second = server.url() + "/v1/playlists/p/items?offset=50";
        server.answerInTurn(
                page(String.join(",",
                        entry("b", "item", ""),
                        entry("a", "track", ""),
                        "{\"is_local\":false,\"item\":{\"id\":\"episode\",\"type\":\"episode\"}}",
                        "{\"is_local\":true,\"item\":{\"id\":null,\"type\":\"track\",\"name\":\"local\"}}",
                        "{\"is_local\":false,\"item\":{\"id\":\"local-inner\",\"type\":\"track\",\"is_local\":true}}",
                        "null",
                        "{\"is_local\":false,\"item\":null}"), second),
                page(entry("b", "item", ""), null));

        SpotifyPlaylistTracks result = spotify.getPlaylistTracks("p");

        assertEquals(List.of("b", "a", "b"), result.tracks().stream().map(SpotifyTrack::id).toList());
        assertEquals(5, result.skippedCount());
        assertEquals(
                List.of("/v1/playlists/p/items?limit=50&additional_types=track,episode",
                        "/v1/playlists/p/items?offset=50"),
                urls());
    }

    @Test
    void readsEveryTrackField() {
        server.answerInTurn(page(entry("t", "item",
                ",\"album\":{\"name\":\"Album\",\"id\":\"al\"},\"external_ids\":{\"isrc\":\"GBUM71029604\"},"
                        + "\"duration_ms\":354000,\"track_number\":11,\"disc_number\":2"), null));

        assertEquals(
                new SpotifyTrack("t", "t", List.of("A"), "Album", "al", "GBUM71029604", 354000, 11, 2),
                spotify.getPlaylistTracks("p").tracks().getFirst());
    }

    @Test
    void encodesThePlaylistId() {
        server.answerInTurn(page("", null));

        spotify.getPlaylistTracks("a/b?c#d");

        assertEquals("/v1/playlists/a%2Fb%3Fc%23d/items", server.last().path());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://evil.test/next",
            "http://api.spotify.com/v1/next",
            "https://api.spotify.com.evil.test/next",
            "not an address"
    })
    void doesNotFollowNextToAnotherOrigin(String next) {
        server.answerInTurn(page("", next));

        SpotifyException error = assertThrows(SpotifyException.class, () -> spotify.listPlaylists());

        assertTrue(error.getMessage().contains("unexpected next page"));
        assertEquals(1, server.requests().size());
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 404})
    void givesAClearError(int status) {
        server.answerInTurn(Reply.status(status, "{}"));

        SpotifyException error = assertThrows(SpotifyException.class, () -> spotify.getPlaylistTracks("p"));

        assertEquals(status, error.status());
        assertTrue(error.getMessage().contains("this playlist"));
    }

    @Test
    void doesNotFollowARedirect() {
        server.answerInTurn(Reply.status(302, Map.of("Location", server.url() + "/elsewhere")));

        assertEquals(302, assertThrows(SpotifyException.class, () -> spotify.listPlaylists()).status());
        assertEquals(1, server.requests().size());
    }

    @Test
    void capsTheWaitAndLimitsRateLimitRetries() {
        server.answerInTurn(Reply.status(429, Map.of("Retry-After", "9999")));

        assertEquals(429, assertThrows(SpotifyException.class, () -> spotify.listPlaylists()).status());
        assertEquals(List.of(30000L, 30000L, 30000L), waits);
        assertEquals(4, server.requests().size());
    }

    @Test
    void waitsAsAskedAndThenReads() {
        server.answerInTurn(
                Reply.status(429, Map.of("Retry-After", "2")), Reply.status(429), page("", null));

        assertEquals(List.of(), spotify.listPlaylists());
        assertEquals(List.of(2000L, 1000L), waits);
    }

    @Test
    void forgetsARejectedToken() {
        server.answerInTurn(Reply.status(401, "{}"));

        SpotifyException error = assertThrows(SpotifyException.class, () -> spotify.listPlaylists());

        assertEquals(401, error.status());
        assertEquals(EXPIRED, error.getMessage());
        assertFalse(spotify.isConnected());
        assertEquals(401, assertThrows(SpotifyException.class, () -> spotify.listPlaylists()).status());
        assertEquals(1, server.requests().size());
    }

    @Test
    void stopsUsingATokenWhenItExpires() {
        now.set(now.get().plus(Duration.ofHours(1)).minusMillis(1));
        assertTrue(spotify.isConnected());
        now.set(now.get().plusMillis(1));

        assertFalse(spotify.isConnected());
        SpotifyException error = assertThrows(SpotifyException.class, () -> spotify.listPlaylists());
        assertEquals(401, error.status());
        assertEquals(EXPIRED, error.getMessage());
        assertTrue(server.requests().isEmpty());
    }

    @Test
    void keepsNoTokenLongerThanADay() {
        spotify.connect("access-2", Duration.ofDays(30));
        now.set(now.get().plus(Duration.ofDays(1)));

        assertFalse(spotify.isConnected());
    }

    @Test
    void asksForALoginThroughTheRelay() {
        assertEquals(
                "https://accounts.spotify.com/authorize?client_id=848082790c32436d8a0405fddca0aa18"
                        + "&response_type=code&redirect_uri=https%3A%2F%2Fspotify.lidarr.audio%2Fauth"
                        + "&scope=playlist-read-private%20playlist-read-collaborative"
                        + "&state=https%3A%2F%2Fbridge.test%2Fapi%2Fspotify%2Fcallback%2Fn%2Foauth.html"
                        + "&show_dialog=true",
                spotify.getAuthUrl("https://bridge.test/api/spotify/callback/n/oauth.html"));
    }
}
