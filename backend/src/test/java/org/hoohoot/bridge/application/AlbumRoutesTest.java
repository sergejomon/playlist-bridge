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
import java.util.Optional;
import org.hoohoot.bridge.domain.LidarrFixtures;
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

    private static final String MBID = "0b1c2d3e-0000-4000-8000-00000000abcd";

    @Test
    void searchesByArtistAndByMusicBrainzId() {
        world.musicbrainz.artistGroups = artist -> List.of(candidate("A", "By artist"));
        world.musicbrainz.groups = id -> Optional.of(candidate("G", "By id"));

        JsonNode byArtist = expect(200,
                api.post("/api/search-albums", Map.of("groupId", "alb-1", "mode", "artist"))).body();
        JsonNode byId = expect(200, api.post("/api/search-albums",
                Map.of("groupId", "alb-1", "mode", "mbid", "mbid", " " + MBID + " "))).body();

        assertEquals("artist", byArtist.path("lastSearch").path("mode").asText());
        assertEquals("A", byArtist.path("selectedCandidateId").asText());
        assertEquals("mbid", byId.path("lastSearch").path("mode").asText());
        assertEquals(List.of(MBID), world.musicbrainz.groupLookups);
        assertEquals("mbid", savedSession("pl").albumGroups().getFirst().lastSearch().mode().name().toLowerCase());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"groupId\":\"alb-1\",\"mode\":\"mbid\"}",
            "{\"groupId\":\"alb-1\",\"mode\":\"mbid\",\"mbid\":5}",
            "{\"groupId\":\"alb-1\",\"mode\":\"mbid\",\"mbid\":\"Dummy\"}"})
    void refusesASearchWithoutAMusicBrainzReference(String body) {
        assertEquals("That is not a MusicBrainz release ID or link. Paste one from musicbrainz.org.",
                expect(400, api.post("/api/search-albums", body)).body().path("error").asText());
    }

    private String lidarrPage(Map<String, Object> body) {
        return expect(200, api.post("/api/lidarr-page", body)).body().path("url").asText();
    }

    @Test
    void givesTheLidarrPageOfTheChosenOrNamedReleaseWithoutWriting() {
        search();
        world.lidarr.lookups.put("X", LidarrFixtures.album(7, 3, "X"));
        world.lidarr.lookups.put("Y", LidarrFixtures.album(0, 0, "Y"));
        expect(200, select("{\"groupId\":\"alb-1\",\"musicbrainzId\":\"X\"}"));
        List<String> before = rows();

        assertEquals("https://lidarr.test/album/X", lidarrPage(Map.of("groupId", "alb-1")));
        assertEquals("https://lidarr.test/add/search?term=lidarr:Y",
                lidarrPage(Map.of("groupId", "alb-1", "musicbrainzId", "Y")));

        assertTrue(world.lidarr.writes.isEmpty());
        assertEquals(before, rows());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"groupId\":\"nope\"}",
            "{\"groupId\":\"alb-1\"}",
            "{\"groupId\":\"alb-1\",\"musicbrainzId\":\"unlisted\"}",
            "{\"groupId\":\"alb-1\",\"musicbrainzId\":null}",
            "{\"groupId\":\"alb-1\",\"musicbrainzId\":\"\"}"})
    void refusesALidarrPage(String body) {
        expect(400, api.post("/api/lidarr-page", body));

        assertTrue(world.lidarr.calls.isEmpty());
    }
}
