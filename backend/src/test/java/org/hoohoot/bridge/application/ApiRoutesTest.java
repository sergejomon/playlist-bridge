package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.junit.QuarkusTest;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
class ApiRoutesTest extends RouteTest {

    @BeforeEach
    void demo() {
        expect(200, api.post("/api/connect", Map.of("demo", true)));
    }

    private JsonNode importDemo() {
        return expect(200, api.post("/api/import", importOf("demo-pl-1", "Road Trip Vibes"))).body();
    }

    @Test
    void returnsTheDemoStatus() {
        JsonNode status = expect(200, api.get("/api/status")).body();

        assertTrue(status.path("demo").asBoolean());
        assertFalse(status.path("configured").asBoolean(true));
        assertTrue(status.path("connected").asBoolean());
        assertEquals("listener", status.path("username").asText());
        assertFalse(status.has("playlistName"));
    }

    @Test
    void returnsTheDemoPlaylists() {
        JsonNode playlists = expect(200, api.get("/api/playlists")).body();

        assertTrue(playlists.isArray() && !playlists.isEmpty());
        assertTrue(playlists.path(0).has("name"));
        assertFalse(playlists.path(0).has("imageUrl"));
    }

    @Test
    void startsAnImport() {
        JsonNode imported = importDemo();

        assertTrue(imported.path("tracks").isArray());
        assertTrue(imported.path("albumGroups").isArray());
        assertEquals(0, imported.path("skippedCount").asInt(-1));
    }

    @Test
    void returnsTheActiveSession() {
        assertTrue(expect(200, api.get("/api/session")).body().isNull());
        importDemo();

        JsonNode session = expect(200, api.get("/api/session")).body();

        assertEquals("Road Trip Vibes", session.path("playlistName").asText());
        assertTrue(session.has("matches"));
        assertTrue(session.has("albumGroups"));
        assertFalse(session.has("lidarrOptions"));
        assertFalse(session.has("busyPlaylist"));
        assertFalse(session.has("requestError"));
    }

    @Test
    void returnsCandidatesForAGroup() {
        String groupId = importDemo().path("albumGroups").path(0).path("spotifyAlbumId").asText();

        JsonNode group = expect(200, api.post("/api/search-albums", Map.of("groupId", groupId))).body();

        assertTrue(group.has("candidates"));
        assertEquals(groupId, group.path("spotifyAlbumId").asText());
    }

    @Test
    void refusesAConfirmWithoutAPlanId() {
        assertTrue(expect(400, api.post("/api/confirm")).body().hasNonNull("error"));
    }

    @Test
    void returnsRequestStatuses() {
        importDemo();

        assertTrue(expect(200, api.get("/api/request-status")).body().isArray());
    }

    @Test
    void refusesASyncWithoutAPreviewId() {
        assertTrue(expect(400, api.post("/api/sync")).body().hasNonNull("error"));
    }

    @Test
    void previewsAndSyncsAPlaylist() {
        importDemo();
        JsonNode preview = expect(200, api.post("/api/sync-preview")).body();
        assertEquals("create", preview.path("mode").asText());

        JsonNode synced = expect(200, api.post("/api/sync", Map.of("previewId", preview.path("previewId").asText())))
                .body();

        assertEquals("synced", synced.path("status").asText());
        assertEquals(synced.path("playlistId").asText(),
                api.get("/api/session").body().path("navidromePlaylistId").asText());
    }
}
