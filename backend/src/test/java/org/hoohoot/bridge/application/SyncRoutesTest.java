package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.domain.Fixtures.song;
import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.junit.QuarkusTest;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.AlbumRequestStatus;
import org.hoohoot.bridge.domain.AlbumRequestStep;
import org.hoohoot.bridge.domain.PendingWrite;
import org.hoohoot.bridge.domain.PlaylistLink;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.hoohoot.bridge.domain.SpotifyTrack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
class SyncRoutesTest extends RouteTest {

    private static final List<String> TITLES = List.of("Alpha", "Beta", "Gamma");
    private static final List<String> ALL = List.of("n-Alpha", "n-Beta", "n-Gamma");

    @BeforeEach
    void library() {
        world.navidrome.songs.clear();
        TITLES.forEach(title -> world.navidrome.songs.add(song().id("n-" + title).title(title).build()));
        world.navidrome.search = query -> world.navidrome.songs.stream()
                .filter(found -> query.contains(found.title()))
                .toList();
    }

    private static PlaylistSession syncSession(String legacyId, AlbumRequest... requests) {
        List<SpotifyTrack> tracks = IntStream.range(0, TITLES.size())
                .mapToObj(i -> track().id("sp-" + i).name(TITLES.get(i)).build())
                .toList();
        return new PlaylistSession("sp-list", "List", tracks, null, List.of(), List.of(), List.of(requests), legacyId,
                null, null, null, null, null);
    }

    private static PlaylistLink linked(String playlistId) {
        return new PlaylistLink("fake://navidrome", "listener", "sp-list", playlistId, ALL, null);
    }

    private JsonNode preview(Api caller) {
        return expect(200, caller.post("/api/sync-preview")).body();
    }

    private Api.Reply syncOnce() {
        return api.post("/api/sync", Map.of("previewId", preview(api).path("previewId").asText()));
    }

    @Test
    void savesThePreviewMatchesWithoutWritingToNavidrome() {
        seed(syncSession(null));

        preview(api);

        assertEquals(3, savedSession("sp-list").matches().size());
        assertEquals(List.of(), world.navidrome.writes);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}",
        "{\"previewId\":1}",
        "{\"previewId\":\"x\",\"approvals\":[]}",
        "{\"previewId\":\"x\",\"approvals\":{\"shrink\":\"yes\"}}"})
    void refusesASync(String body) {
        seed(syncSession(null));

        expect(400, api.post("/api/sync", body));

        assertEquals(List.of(), world.navidrome.writes);
    }

    @Test
    void answers409WithTheNewPreviewForAnOldOne() {
        seed(syncSession(null));

        Api.Reply reply = expect(409, api.post("/api/sync", Map.of("previewId", "old")));

        assertTrue(reply.body().path("preview").path("previewId").asText().matches("[0-9a-f]{64}"));
        assertEquals(List.of(), world.navidrome.writes);
    }

    @Test
    void keepsThePlaylistThroughANewImportDemoModeAndARestart() {
        world.sharedSpotify.tracks = id -> new SpotifyPlaylistTracks(List.of(track().name("Alpha").build()), 0);
        seed(syncSession(null));
        assertEquals("pl-1", expect(200, syncOnce()).body().path("playlistId").asText());

        expect(200, api.post("/api/import", importOf("sp-list", "List")));
        expect(200, api.post("/api/connect", Map.of("demo", true)));
        expect(200, api.post("/api/leave-demo"));
        JsonNode again = preview(api);
        restart();
        JsonNode restarted = preview(api);

        assertEquals("pl-1", again.path("playlistId").asText());
        assertEquals("pl-1", restarted.path("playlistId").asText());
        assertEquals(1, world.navidrome.writes.size());
    }

    @Test
    void usesTheLinkOnlyForTheSameNavidromeUser() {
        seed(syncSession(null));
        expect(200, syncOnce());

        world.navidrome.user = "someone";
        JsonNode other = preview(api.as("uid-1", "someone"));

        assertEquals("create", other.path("mode").asText());
        assertEquals("listener", saved().links().getFirst().username());
        assertEquals("pl-1", saved().links().getFirst().playlistId());
        world.navidrome.user = "listener";
        assertEquals("pl-1", preview(api).path("playlistId").asText());
        assertEquals(1, world.navidrome.writes.size());
    }

    @Test
    void movesTheOldSessionPlaylistIdIntoTheLinks() {
        world.navidrome.add("List", ALL);
        seed(syncSession("pl-1"));

        JsonNode result = preview(api);

        assertEquals("update", result.path("mode").asText());
        assertEquals("pl-1", result.path("playlistId").asText());
        assertNull(savedSession("sp-list").navidromePlaylistId());
        assertEquals("fake://navidrome", saved().links().getFirst().navidromeUrl());
        assertEquals("pl-1", saved().links().getFirst().playlistId());
    }

    @Test
    void writesNothingWhenProgressCannotBeSaved() {
        seed(syncSession(null));
        String previewId = preview(api).path("previewId").asText();
        refuseSaves();

        expect(500, api.post("/api/sync", Map.of("previewId", previewId)));

        assertEquals(List.of(), world.navidrome.writes);
    }

    @Test
    void answers502ForAnUnconfirmedWrite() {
        world.navidrome.writeFailure = FakeServices.WriteFailure.UNKNOWN;
        seed(syncSession(null));

        Api.Reply reply = expect(502, syncOnce());

        assertTrue(reply.body().path("error").asText().contains("not confirmed"), reply.text());
        assertEquals(PendingWrite.State.WRITING, saved().links().getFirst().pending().state());
    }

    @Test
    void refusesChangesWhileSyncing() {
        AlbumRequest failed = new AlbumRequest("rg-1", "a", "b", "ar-1", AlbumRequestStatus.FAILED,
                AlbumRequestStep.DONE, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null);
        seed("uid-1", List.of(linked("gone")), syncSession(null, failed));
        String previewId = preview(api).path("previewId").asText();
        Harness.Gate gate = new Harness.Gate();
        world.navidrome.beforeWrite = gate;
        CompletableFuture<Api.Reply> running = CompletableFuture.supplyAsync(
                () -> api.post("/api/sync", Map.of("previewId", previewId, "approvals", Map.of("recreate", true))));
        gate.awaitEntry();

        List<Api.Reply> refused = List.of(
                api.post("/api/sync", Map.of("previewId", previewId)),
                api.post("/api/sync-preview"),
                api.post("/api/connect", Map.of("demo", false)),
                api.post("/api/connect", Map.of("demo", true)),
                api.post("/api/import", importOf("sp-list", "x")),
                api.post("/api/match-decision", Map.of("position", 0, "accepted", true)),
                api.post("/api/search-albums", Map.of("groupId", "a")),
                api.post("/api/select-album", "{\"groupId\":\"a\",\"musicbrainzId\":null}"),
                api.post("/api/skip-album", Map.of("groupId", "a", "skipped", true)),
                api.post("/api/lidarr/options",
                        Map.of("rootFolderId", 1, "qualityProfileId", 2, "metadataProfileId", 1)),
                api.post("/api/confirm", Map.of("planId", "x")),
                api.post("/api/resume"),
                api.post("/api/retry-search", Map.of("musicbrainzId", "rg-1")));
        JsonNode session = api.get("/api/session").body();
        gate.release();

        assertEquals(refused.stream().map(reply -> 409).toList(), refused.stream().map(Api.Reply::status).toList());
        assertTrue(session.path("syncing").asBoolean());
        assertFalse(session.path("requesting").asBoolean(true));
        expect(200, running.join());
    }

    @Test
    void showsTheWholeFlowInDemoMode() {
        expect(200, api.post("/api/connect", Map.of("demo", true)));
        JsonNode imported = expect(200, api.post("/api/import", importOf("demo-pl-1", "Road Trip Vibes"))).body();
        JsonNode first = expect(200, syncOnce()).body();
        assertEquals("synced", first.path("status").asText());
        assertEquals(2, first.path("matchedTracks").asInt());
        searchAndSelectAll(api, imported.path("albumGroups"));
        expect(200, api.post("/api/lidarr/options",
                Map.of("rootFolderId", 1, "qualityProfileId", 1, "metadataProfileId", 1)));
        JsonNode summary = expect(200, api.get("/api/confirm-summary")).body();
        expect(202, api.post("/api/confirm", Map.of("planId", summary.path("planId").asText())));
        idle(api);
        for (int i = 0; i < 5; i++) {
            expect(200, api.get("/api/request-status"));
        }

        JsonNode second = expect(200, syncOnce()).body();

        assertEquals("synced", second.path("status").asText());
        assertEquals(first.path("playlistId").asText(), second.path("playlistId").asText());
        assertEquals(5, second.path("matchedTracks").asInt());
        assertTrue(second.path("missingTracks").isEmpty());
        assertEquals(List.of(), world.navidrome.writes);
        assertEquals(List.of(), world.lidarr.calls);
    }
}
