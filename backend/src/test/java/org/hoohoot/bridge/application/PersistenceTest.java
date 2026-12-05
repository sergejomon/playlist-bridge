package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.junit.QuarkusTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.hoohoot.bridge.domain.AlbumCandidate;
import org.hoohoot.bridge.domain.AlbumGroup;
import org.hoohoot.bridge.domain.PlaylistLink;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PersistenceTest extends RouteTest {

    private static final Map<String, Object> SELECT = Map.of("groupId", "alb-1", "musicbrainzId", "mb-1");

    private static PlaylistSession roadTrip() {
        AlbumCandidate candidate = new AlbumCandidate("mb-1", "Album One", "Artist", null, null, null, null, null,
                List.of(), null);
        AlbumGroup group = new AlbumGroup("alb-1", "Album One", "Artist", List.of(), List.of(candidate), null, null,
                null);
        return new PlaylistSession("pl-1", "Road Trip", List.of(), null, List.of(), new ArrayList<>(List.of(group)),
                List.of(), null, null, null, null, null, null);
    }

    private String choice() {
        return savedSession("pl-1").albumGroups().getFirst().selectedCandidateId();
    }

    @Test
    void restoresTheSessionAfterARestart() {
        seed(roadTrip());
        assertEquals("Road Trip", api.get("/api/session").body().path("playlistName").asText());
        expect(200, api.post("/api/select-album", SELECT));

        restart();

        assertEquals("mb-1", api.get("/api/session").body().path("albumGroups").path(0)
                .path("selectedCandidateId").asText());
        assertEquals(List.of(), world.musicbrainz.releaseGroupSearches);
    }

    @Test
    void keepsTheLinksWithTheSession() {
        PlaylistLink link = new PlaylistLink("fake://navidrome", "listener", "pl-1", "nav-1", List.of("s-1"), null);
        seed("uid-1", List.of(link), roadTrip());

        expect(200, api.post("/api/select-album", SELECT));
        restart();

        assertEquals("nav-1", api.get("/api/session").body().path("navidromePlaylistId").asText());
        assertEquals(List.of(link), saved().links());
    }

    @Test
    void keepsTheSpotifyTokenInMemoryOnly() {
        try (SpotifyFake spotify = new SpotifyFake(world)) {
            seed(roadTrip());
            expect(302, spotify.logIn(api));
            expect(409, api.post("/api/connect", Map.of("demo", false)));
            assertTrue(api.get("/api/status").body().path("spotifyConnected").asBoolean());
            expect(200, api.post("/api/select-album", SELECT));

            restart();

            assertFalse(api.get("/api/status").body().path("spotifyConnected").asBoolean(true));
            assertFalse(rows().toString().contains(spotify.accessToken));
            assertFalse(rows().toString().contains(spotify.refreshToken));
        }
    }

    @Test
    void keepsTheSessionAfterDemoMode() {
        seed(roadTrip());
        List<String> before = rows();
        expect(200, api.post("/api/connect", Map.of("demo", true)));
        assertTrue(api.get("/api/session").body().isNull());
        expect(200, api.post("/api/import", importOf("demo-pl-1", "Road Trip Vibes")));
        assertEquals(before, rows());

        expect(200, api.post("/api/leave-demo"));

        assertEquals("Road Trip", api.get("/api/session").body().path("playlistName").asText());
    }

    @Test
    void writesNothingInDemoMode() {
        expect(200, api.post("/api/connect", Map.of("demo", true)));
        expect(200, api.post("/api/import", importOf("demo-pl-1", "Road Trip Vibes")));

        assertEquals(List.of(), rows());
    }

    @Test
    void neverWritesOverProgressThatCannotBeRead() {
        sql("INSERT INTO playlist_session (uid, spotify_playlist_id, session) "
                + "VALUES ('uid-1', 'pl-1', '{\"spotifyPlaylistId\":\"pl-1\"}')");
        List<String> before = rows();

        Api.Reply reply = expect(500, api.get("/api/session"));
        expect(500, api.get("/api/status"));
        expect(500, api.post("/api/import", importOf("pl-1", "Road Trip")));

        assertEquals("Saved progress could not be read", reply.body().path("error").asText());
        assertEquals(before, rows());
        expect(200, api.as("uid-2", "other").get("/api/status"));
    }

    @Test
    void reportsAFailedSave() {
        seed(roadTrip());
        refuseSaves();

        expect(500, api.post("/api/select-album", SELECT));

        allowSaves();
        assertNull(choice());
        restart();
        expect(200, api.post("/api/select-album", SELECT));
        assertEquals("mb-1", choice());
    }
}
