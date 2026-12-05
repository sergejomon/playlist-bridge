package org.hoohoot.bridge.application;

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
import java.util.concurrent.atomic.AtomicBoolean;
import org.hoohoot.bridge.domain.AlbumCandidate;
import org.hoohoot.bridge.domain.MusicBrainzException;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.hoohoot.bridge.domain.SpotifyTrack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
class AlbumRoutesTest extends RouteTest {

    private static final List<SpotifyTrack> TRACKS = List.of(
            track().id("a").name("Alpha").albumId("alb-1").album("Album").isrc("USAAA0000001").build(),
            track().id("b").name("Beta").albumId("alb-1").album("Album").build());

    private static AlbumCandidate candidate(String id, String name) {
        return new AlbumCandidate(id, name, "Artist", null, null, "Album", null, null, List.of(), null);
    }

    @BeforeEach
    void importPlaylist() {
        world.sharedSpotify.tracks = id -> new SpotifyPlaylistTracks(TRACKS, 0);
        world.navidrome.search = query -> List.of();
        world.musicbrainz.releaseGroups = (artist, album) -> List.of(candidate("X", "Other"), candidate("Y", "Another"));
        expect(200, api.post("/api/import", importOf("pl", "List")));
    }

    private JsonNode search() {
        return expect(200, api.post("/api/search-albums", Map.of("groupId", "alb-1"))).body();
    }

    private Api.Reply select(String body) {
        return api.post("/api/select-album", body);
    }

    private String savedChoice() {
        return savedSession("pl").albumGroups().getFirst().selectedCandidateId();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"groupId\":5}", "{\"groupId\":\"\"}", "{\"groupId\":\"nope\"}"})
    void refusesASearch(String body) {
        assertTrue(expect(400, api.post("/api/search-albums", body)).body().hasNonNull("error"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"groupId\":\"alb-1\",\"musicbrainzId\":5}",
        "{\"groupId\":\"alb-1\"}",
        "{\"groupId\":\"nope\",\"musicbrainzId\":null}",
        "{\"groupId\":\"alb-1\",\"musicbrainzId\":\"not-listed\"}"})
    void refusesASelection(String body) {
        search();

        assertTrue(expect(400, select(body)).body().hasNonNull("error"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"groupId\":\"alb-1\",\"skipped\":\"yes\"}",
        "{\"groupId\":\"alb-1\"}",
        "{\"groupId\":\"nope\",\"skipped\":true}"})
    void refusesASkip(String body) {
        assertTrue(expect(400, api.post("/api/skip-album", body)).body().hasNonNull("error"));
    }

    @Test
    void removesTheIndexRoutes() {
        expect(404, api.post("/api/search-albums/0"));
        expect(400, select("{\"albumGroupIndex\":0,\"musicbrainzId\":\"X\"}"));
    }

    @Test
    void searchesSelectsAndClearsSavingEachStep() {
        JsonNode searched = search();
        assertEquals("alb-1", searched.path("spotifyAlbumId").asText());
        assertEquals(List.of("X", "Y"), texts(searched.path("candidates"), "musicbrainzId"));

        JsonNode selected = expect(200, select("{\"groupId\":\"alb-1\",\"musicbrainzId\":\"Y\"}")).body();
        assertEquals("Y", selected.path("selectedCandidateId").asText());
        assertEquals("Y", savedChoice());

        JsonNode cleared = expect(200, select("{\"groupId\":\"alb-1\",\"musicbrainzId\":null}")).body();
        assertFalse(cleared.has("selectedCandidateId"));
        assertNull(savedChoice());
    }

    @Test
    void skipsAGroupAndUndoesTheSkipKeepingTheChoice() {
        search();
        expect(200, select("{\"groupId\":\"alb-1\",\"musicbrainzId\":\"X\"}"));

        JsonNode skipped = expect(200, api.post("/api/skip-album", Map.of("groupId", "alb-1", "skipped", true))).body();
        assertTrue(skipped.path("skipped").asBoolean());
        assertEquals("X", skipped.path("selectedCandidateId").asText());
        assertEquals(true, savedSession("pl").albumGroups().getFirst().skipped());

        JsonNode restored = expect(200, api.post("/api/skip-album", Map.of("groupId", "alb-1", "skipped", false))).body();
        assertFalse(restored.path("skipped").asBoolean(true));
        assertEquals("X", restored.path("selectedCandidateId").asText());
        assertEquals(false, savedSession("pl").albumGroups().getFirst().skipped());
    }

    @Test
    void keepsTheOldCandidatesWhenASearchFails() {
        search();
        world.musicbrainz.releaseGroups = (artist, album) -> {
            throw new MusicBrainzException("MusicBrainz API error: 503");
        };

        Api.Reply failed = expect(500, api.post("/api/search-albums", Map.of("groupId", "alb-1")));

        assertEquals("MusicBrainz API error: 503", failed.body().path("error").asText());
        assertEquals(List.of("X", "Y"), texts(
                api.get("/api/session").body().path("albumGroups").path(0).path("candidates"), "musicbrainzId"));
    }

    @Test
    void answers409WhenASearchFinishesAfterANewImport() {
        Harness.Gate gate = new Harness.Gate();
        AtomicBoolean first = new AtomicBoolean(true);
        world.musicbrainz.releaseGroups = (artist, album) -> {
            if (first.getAndSet(false)) {
                gate.run();
            }
            return List.of(candidate("X", "Other"));
        };
        CompletableFuture<Api.Reply> pending = CompletableFuture.supplyAsync(
                () -> api.post("/api/search-albums", Map.of("groupId", "alb-1")));
        gate.awaitEntry();
        expect(200, api.post("/api/import", importOf("pl", "Second")));
        gate.release();

        expect(409, pending.join());
        JsonNode session = api.get("/api/session").body();
        assertEquals("Second", session.path("playlistName").asText());
        assertTrue(session.path("albumGroups").path(0).path("candidates").isEmpty());
    }

    @Test
    void searchesAgainAfterARestartFromSavedProgress() {
        search();
        expect(200, select("{\"groupId\":\"alb-1\",\"musicbrainzId\":\"Y\"}"));
        restart();

        JsonNode searched = search();

        assertEquals(List.of("X", "Y"), texts(searched.path("candidates"), "musicbrainzId"));
        assertEquals("Y", searched.path("selectedCandidateId").asText());
    }
}
