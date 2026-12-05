package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.junit.QuarkusTest;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

@QuarkusTest
class SearchRoutesTest extends RouteTest {

    private String groupId;

    @BeforeEach
    void importDemo() {
        expect(200, api.post("/api/connect", Map.of("demo", true)));
        JsonNode playlist = expect(200, api.get("/api/playlists")).body().path(0);
        JsonNode imported = expect(200, api.post("/api/import",
                importOf(playlist.path("id").asText(), playlist.path("name").asText()))).body();
        groupId = imported.path("albumGroups").path(0).path("spotifyAlbumId").asText();
    }

    static Stream<Map<String, Object>> refusedSearches() {
        return Stream.of(
                Map.of("mode", "other"),
                Map.of("mode", "song", "title", " "),
                Map.of("mode", "album", "album", 5),
                Map.of("mode", "album", "album", "x".repeat(301)),
                Map.of("mode", "song", "trackId", "unknown"));
    }

    @ParameterizedTest
    @MethodSource("refusedSearches")
    void refuses(Map<String, Object> search) {
        Map<String, Object> body = new HashMap<>(search);
        body.put("groupId", groupId);

        expect(400, api.post("/api/search-albums", body));
    }

    @Test
    void searchesAndLoadsTheSongListOfAListedReleaseOnly() {
        JsonNode group = expect(200, api.post("/api/search-albums", Map.of("groupId", groupId, "mode", "song"))).body();
        String musicbrainzId = group.path("candidates").path(0).path("musicbrainzId").asText();

        JsonNode list = expect(200,
                api.post("/api/track-list", Map.of("groupId", groupId, "musicbrainzId", musicbrainzId))).body();

        assertEquals("found", list.path("songs").path(0).path("state").asText());
        expect(400, api.post("/api/track-list", Map.of("groupId", groupId, "musicbrainzId", "unlisted")));
        expect(400, api.post("/api/track-list", Map.of("groupId", groupId)));
    }
}
