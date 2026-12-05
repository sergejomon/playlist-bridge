package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.quarkus.test.junit.QuarkusTest;
import java.util.List;
import java.util.Map;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PlaylistRoutesTest extends RouteTest {

    private static PlaylistSession playlist(String id) {
        return new PlaylistSession(id, "Name " + id, List.of(), null, List.of(), List.of(), List.of(), null, null, null,
                null, null, null);
    }

    private String active() {
        return api.get("/api/session").body().path("playlistId").asText();
    }

    @Test
    void keepsEveryPlaylistOverARestartAndAddressesAPlaylistByItsId() {
        seed(playlist("one"));
        assertEquals(List.of("one"), texts(api.get("/api/bridges").body(), "playlistId"));

        restart();
        seed(playlist("two"));
        stores.forUser("uid-1").saveActivePlaylist("one");
        assertEquals("one", active());
        expect(200, api.post("/api/bridges/open", Map.of("playlistId", "two")));
        assertEquals("two", active());
        restart();
        assertEquals("two", active());
        assertEquals(List.of("one", "two"), texts(api.get("/api/bridges").body(), "playlistId"));

        Api.Reply addressed = expect(400, api.with("X-Playlist-Id", "one")
                .post("/api/skip-album", Map.of("groupId", "a", "skipped", true)));
        assertEquals("Unknown album group", addressed.body().path("error").asText());
        Api.Reply unknown = expect(409, api.with("X-Playlist-Id", "nope")
                .post("/api/skip-album", Map.of("groupId", "a", "skipped", true)));
        assertEquals("Another playlist was opened in this app. Reload the page.", unknown.body().path("error").asText());
        expect(200, api.with("X-Playlist-Id", "two").get("/api/session"));
        assertEquals("two", active());
        expect(400, api.post("/api/bridges/open", Map.of("playlistId", "nope")));
        expect(400, api.post("/api/bridges/remove"));
        expect(200, api.post("/api/bridges/remove", Map.of("playlistId", "two")));
        assertEquals(1, api.get("/api/bridges").body().size());
        restart();
        assertEquals("one", active());
    }
}
