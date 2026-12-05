package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.junit.QuarkusTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.AlbumRequestStatus;
import org.hoohoot.bridge.domain.AlbumRequestStep;
import org.hoohoot.bridge.domain.LidarrFixtures;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
class RequestRoutesTest extends RouteTest {

    @BeforeEach
    void library() {
        world.lidarr.artists.add(LidarrFixtures.artist(1, "ar-1"));
        world.lidarr.albums.add(LidarrFixtures.album(11, 1, "rg-1"));
    }

    private void seedRequests(AlbumRequest... requests) {
        PlaylistSession state = LidarrFixtures.session(
                List.of(LidarrFixtures.group("a", LidarrFixtures.candidate("rg-1"))));
        state.albumRequests().addAll(List.of(requests));
        seed(state);
    }

    private static AlbumRequest request(AlbumRequestStatus status, AlbumRequestStep step) {
        return new AlbumRequest("rg-1", "a", "b", "ar-1", status, step, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null);
    }

    private List<AlbumRequest> savedRequests() {
        return savedSession("pl").albumRequests();
    }

    private String planId() {
        return expect(200, api.get("/api/confirm-summary")).body().path("planId").asText();
    }

    private static Map<String, Integer> options(int rootFolder, int quality, int metadata) {
        return Map.of("rootFolderId", rootFolder, "qualityProfileId", quality, "metadataProfileId", metadata);
    }

    @Test
    void readsOptionsAndSummaryAndSavesOptionsWithoutWritingToLidarr() {
        seedRequests();

        JsonNode offered = expect(200, api.get("/api/lidarr/options")).body();
        List<String> keys = new ArrayList<>();
        offered.fieldNames().forEachRemaining(keys::add);
        assertEquals(List.of("rootFolders", "qualityProfiles", "metadataProfiles"), keys);
        assertEquals(List.of("Own"), texts(offered.path("metadataProfiles"), "name"));
        expect(200, api.post("/api/lidarr/options", options(1, 2, 1)));
        expect(400, api.post("/api/lidarr/options", options(8, 2, 1)));
        expect(400, api.post("/api/lidarr/options", options(1, 2, 3)));
        expect(400, api.post("/api/lidarr/options", Map.of("rootFolderId", "1")));
        String planId = planId();
        expect(200, api.get("/api/request-status"));

        assertTrue(planId.matches("[0-9a-f]{64}"));
        assertEquals(1, savedSession("pl").lidarrMetadataProfileId());
        assertEquals(List.of(), world.lidarr.writtenMethods());
    }

    @Test
    void answers409WithTheNewSummaryForAStalePlan() {
        seedRequests();

        Api.Reply reply = expect(409, api.post("/api/confirm", Map.of("planId", "old")));

        assertTrue(reply.body().path("summary").hasNonNull("planId"));
        assertEquals(List.of(), world.lidarr.writtenMethods());
        assertEquals(List.of(), savedRequests());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}",
        "{\"planId\":1}",
        "{\"planId\":\"x\",\"approvals\":[]}",
        "{\"planId\":\"x\",\"approvals\":{\"unmonitoredArtists\":[\"1\"]}}"})
    void refusesAConfirm(String body) {
        seedRequests();

        expect(400, api.post("/api/confirm", body));
    }

    @Test
    void answers202OnceSavedWorksInTheBackgroundAndRefusesChangesMeanwhile() {
        seedRequests();
        String planId = planId();
        Harness.Gate gate = new Harness.Gate();
        world.lidarr.hooks.put("searchAlbums", gate);

        JsonNode accepted = expect(202, api.post("/api/confirm", Map.of("planId", planId))).body();

        assertEquals("pending", accepted.path("requests").path(0).path("status").asText());
        gate.awaitEntry();
        assertEquals(AlbumRequestStep.SEARCHING, savedRequests().getFirst().step());
        List<Api.Reply> refused = List.of(
                api.post("/api/confirm", Map.of("planId", planId)),
                api.post("/api/connect", Map.of("demo", false)),
                api.post("/api/connect", Map.of("demo", true)),
                api.post("/api/import", importOf("pl", "x")),
                api.post("/api/match-decision", Map.of("position", 0, "accepted", true)),
                api.post("/api/search-albums", Map.of("groupId", "a")),
                api.post("/api/select-album", "{\"groupId\":\"a\",\"musicbrainzId\":null}"),
                api.post("/api/skip-album", Map.of("groupId", "a", "skipped", true)),
                api.post("/api/lidarr/options", options(1, 2, 1)),
                api.post("/api/resume"));
        assertEquals(refused.stream().map(reply -> 409).toList(), refused.stream().map(Api.Reply::status).toList());
        expect(200, api.get("/api/request-status"));

        gate.release();
        idle(api);

        assertEquals(AlbumRequestStatus.SEARCHING, savedRequests().getFirst().status());
        assertEquals(AlbumRequestStep.DONE, savedRequests().getFirst().step());
        assertEquals(1, world.lidarr.written("searchAlbums").size());
    }

    @Test
    void sendsNothingAfterARestartUntilResumeIsCalled() {
        seedRequests(request(AlbumRequestStatus.PENDING, AlbumRequestStep.QUEUED));
        expect(200, api.get("/api/session"));
        expect(200, api.get("/api/request-status"));
        expect(200, api.get("/api/confirm-summary"));
        assertEquals(List.of(), world.lidarr.writtenMethods());

        expect(202, api.post("/api/resume"));
        idle(api);

        assertEquals(List.of("setAlbumMonitored", "searchAlbums"), world.lidarr.writtenMethods());
    }

    @Test
    void retriesASearchOnlyThroughRetrySearch() {
        seedRequests(request(AlbumRequestStatus.SEARCHING, AlbumRequestStep.SEARCHING));
        expect(202, api.post("/api/resume"));
        idle(api);
        assertEquals(List.of(), world.lidarr.writtenMethods());
        expect(400, api.post("/api/retry-search", Map.of()));

        expect(202, api.post("/api/retry-search", Map.of("musicbrainzId", "rg-1")));
        idle(api);

        assertEquals(List.of(new FakeLidarr.Search(List.of(11))), world.lidarr.written("searchAlbums"));
    }

    @Test
    void sendsNothingWhenTheRunCannotBeSaved() {
        seedRequests();
        String planId = planId();
        refuseSaves();

        expect(500, api.post("/api/confirm", Map.of("planId", planId)));
        idle(api);

        assertEquals(List.of(), world.lidarr.writtenMethods());
        assertTrue(api.get("/api/session").body().path("requestedAlbums").isEmpty());
        allowSaves();
        assertEquals(List.of(), savedRequests());
    }

    @Test
    void runsTheWholeFlowInDemoMode() {
        expect(200, api.post("/api/connect", Map.of("demo", true)));
        JsonNode imported = expect(200, api.post("/api/import", importOf("demo-pl-1", "Road Trip Vibes"))).body();
        searchAndSelectAll(api, imported.path("albumGroups"));
        expect(200, api.post("/api/lidarr/options", options(1, 1, 1)));
        JsonNode summary = expect(200, api.get("/api/confirm-summary")).body();
        assertTrue(!summary.path("albums").isEmpty());

        expect(202, api.post("/api/confirm", Map.of("planId", summary.path("planId").asText())));
        idle(api);
        JsonNode statuses = null;
        for (int i = 0; i < 5; i++) {
            statuses = expect(200, api.get("/api/request-status")).body();
        }

        assertTrue(!statuses.isEmpty());
        assertTrue(StreamSupport.stream(statuses.spliterator(), false)
                .allMatch(status -> status.path("status").asText().equals("completed")), statuses.toString());
        assertEquals(List.of(), world.lidarr.calls);
        assertEquals(List.of(), world.musicbrainz.releaseGroupSearches);
        assertEquals(List.of(), rows());
    }
}
