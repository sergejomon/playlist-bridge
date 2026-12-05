package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.junit.QuarkusTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.hoohoot.bridge.domain.LidarrFixtures;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PlaylistAddressingTest extends RouteTest {

    private static final String MOVED = "Another playlist was opened in this app. Reload the page.";

    private static PlaylistSession playlist(String id) {
        return new PlaylistSession(id, "Name " + id, List.of(), null, List.of(),
                new ArrayList<>(List.of(LidarrFixtures.group("a", LidarrFixtures.candidate("rg-1")))), List.of(), null,
                1, 2, 3, null, null);
    }

    private Api web;
    private Api cadence;

    private void twoClients() {
        seed(playlist("one"), playlist("two"));
        cadence = tokenClient(createToken(api, "Cadence").body().path("token").asText()).with("X-Playlist-Id", "one");
        web = api.with("X-Playlist-Id", "two");
    }

    private String active() {
        return api.get("/api/session").body().path("playlistId").asText();
    }

    private static JsonNode session(Api client) {
        return expect(200, client.get("/api/session")).body();
    }

    private boolean skipped(String id) {
        return Boolean.TRUE.equals(savedSession(id).albumGroups().getFirst().skipped());
    }

    @Test
    void letsTwoClientsWorkOnTwoPlaylistsWithoutChangingTheActiveOne() {
        twoClients();

        expect(200, cadence.post("/api/skip-album", Map.of("groupId", "a", "skipped", true)));

        assertTrue(skipped("one"));
        assertFalse(skipped("two"));
        assertEquals("one", session(cadence).path("playlistId").asText());
        assertEquals("two", session(web).path("playlistId").asText());
        assertEquals("two", active());
        expect(200, web.post("/api/select-album", Map.of("groupId", "a", "musicbrainzId", "rg-1")));
        expect(200, cadence.post("/api/skip-album", Map.of("groupId", "a", "skipped", false)));
        expect(200, cadence.post("/api/lidarr/options",
                Map.of("rootFolderId", 1, "qualityProfileId", 2, "metadataProfileId", 1)));
        assertEquals(1, savedSession("one").lidarrMetadataProfileId());
        assertEquals(3, savedSession("two").lidarrMetadataProfileId());
        assertEquals("two", saved().activePlaylistId());
    }

    @Test
    void runsRequestsAndSyncPreviewsForTheAddressedPlaylist() {
        twoClients();
        expect(200, cadence.post("/api/lidarr/options",
                Map.of("rootFolderId", 1, "qualityProfileId", 2, "metadataProfileId", 1)));
        String planId = expect(200, cadence.get("/api/confirm-summary")).body().path("planId").asText();

        expect(202, cadence.post("/api/confirm", Map.of("planId", planId)));
        await(() -> !session(cadence).path("requesting").asBoolean(true));

        assertEquals(1, session(cadence).path("requestedAlbums").size());
        assertTrue(session(web).path("requestedAlbums").isEmpty());
        assertEquals(1, expect(200, cadence.get("/api/request-status")).body().size());
        assertTrue(expect(200, web.get("/api/request-status")).body().isEmpty());
        expect(200, cadence.post("/api/check-lidarr"));
        expect(200, cadence.post("/api/rematch"));
        expect(202, cadence.post("/api/resume"));
        await(() -> !session(cadence).path("requesting").asBoolean(true));
        expect(200, cadence.post("/api/sync-preview"));
        assertEquals("two", active());
    }

    @Test
    void usesTheActivePlaylistWithoutTheHeader() {
        twoClients();

        expect(200, api.post("/api/skip-album", Map.of("groupId", "a", "skipped", true)));

        assertTrue(skipped("two"));
        assertFalse(skipped("one"));
    }

    @Test
    void keepsTheActivePlaylistWhenATokenImports() {
        twoClients();

        expect(200, cadence.post("/api/import", importOf("three", "Third")));

        assertEquals("two", active());
        assertEquals("two", saved().activePlaylistId());
        assertEquals("Third", session(cadence.with("X-Playlist-Id", "three")).path("playlistName").asText());
        restart();
        assertEquals("two", active());
    }

    @Test
    void keepsTheActivePlaylistActiveWhenATokenImportsItAgain() {
        twoClients();

        expect(200, cadence.post("/api/import", importOf("two", "Renamed")));

        JsonNode open = expect(200, api.get("/api/session")).body();
        assertEquals("two", open.path("playlistId").asText());
        assertEquals("Renamed", open.path("playlistName").asText());
        assertEquals("two", saved().activePlaylistId());
    }

    @Test
    void opensNoPlaylistWhenATokenImportsTheFirstOne() {
        Api client = tokenClient(createToken(api, "Cadence").body().path("token").asText());

        expect(200, client.post("/api/import", importOf("one", "First")));

        assertTrue(session(api).isNull());
        assertNull(saved().activePlaylistId());
        assertEquals("First", session(client.with("X-Playlist-Id", "one")).path("playlistName").asText());
    }

    @Test
    void stillOpensNoPlaylistAfterARestartWhenEveryImportCameFromAToken() {
        Api client = tokenClient(createToken(api, "Cadence").body().path("token").asText());
        expect(200, client.post("/api/import", importOf("one", "First")));
        expect(200, client.post("/api/import", importOf("two", "Second")));

        restart();

        assertTrue(session(api).isNull());
        assertFalse(expect(200, api.get("/api/status")).body().path("hasSession").asBoolean(true));
        assertNull(saved().activePlaylistId());
        assertEquals("First", session(client.with("X-Playlist-Id", "one")).path("playlistName").asText());
    }

    @Test
    void opensThePlaylistImportedInTheWebApp() {
        twoClients();

        expect(200, api.post("/api/import", importOf("three", "Third")));

        assertEquals("three", active());
        assertEquals("three", saved().activePlaylistId());
    }

    @Test
    void refusesAnUnknownPlaylist() {
        twoClients();
        Api unknown = cadence.with("X-Playlist-Id", "three");

        for (Api.Reply reply : List.of(
                unknown.get("/api/session"),
                unknown.get("/api/confirm-summary"),
                unknown.post("/api/skip-album", Map.of("groupId", "a", "skipped", true)),
                unknown.post("/api/sync-preview"))) {
            assertEquals(409, reply.status(), reply.text());
            assertEquals(MOVED, reply.body().path("error").asText());
        }
        assertFalse(skipped("one"));
        assertFalse(skipped("two"));
    }

    @Test
    void givesATokenTheLidarrPageOfTheAddressedPlaylist() {
        twoClients();

        JsonNode page = expect(200, cadence.post("/api/lidarr-page", Map.of("groupId", "a"))).body();

        assertEquals("https://lidarr.test/add/search?term=lidarr:rg-1", page.path("url").asText());
        expect(409, cadence.with("X-Playlist-Id", "gone").post("/api/lidarr-page", Map.of("groupId", "a")));
        assertEquals("two", active());
    }
}
