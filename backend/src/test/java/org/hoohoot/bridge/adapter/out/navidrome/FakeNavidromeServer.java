package org.hoohoot.bridge.adapter.out.navidrome;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.hoohoot.bridge.adapter.out.FakeHttpServer;

final class FakeNavidromeServer {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private record Playlist(String id, String name, List<String> songIds) {
    }

    private final List<Map<String, Object>> songs = List.of(
            song("nd-s1", "Bohemian Rhapsody", "Queen", "A Night at the Opera", "nd-a1", "GBUM71029604"),
            song("nd-s2", "Hotel California", "Eagles", "Hotel California", "nd-a3", null),
            song("nd-s3", "Stairway to Heaven", "Led Zeppelin", "Led Zeppelin IV", "nd-a2", null));
    private final Map<String, Playlist> playlists = new LinkedHashMap<>();

    FakeHttpServer.Reply answer(FakeHttpServer.Request request) {
        String user = request.header("x-test-user");
        if (user == null || !user.equals(request.form("u"))) {
            return failed(10);
        }
        return switch (request.path().substring("/rest/".length())) {
            case "ping" -> ok(Map.of());
            case "search3" -> search(request.form("query").toLowerCase(Locale.ROOT));
            case "getAlbum" -> ok(Map.of("album", Map.of(
                    "id", request.form("id"),
                    "song", songs.stream().filter(s -> s.get("albumId").equals(request.form("id"))).toList())));
            case "getPlaylists" -> ok(Map.of("playlists", Map.of(
                    "playlist", playlists.values().stream().map(FakeNavidromeServer::describe).toList())));
            case "getPlaylist" -> playlists.containsKey(request.form("id"))
                    ? ok(Map.of("playlist", content(playlists.get(request.form("id")))))
                    : failed(70);
            case "createPlaylist" -> create(request);
            default -> FakeHttpServer.Reply.status(404);
        };
    }

    private FakeHttpServer.Reply search(String query) {
        return ok(Map.of("searchResult3", Map.of("song", songs.stream()
                .filter(s -> lower(s.get("title")).contains(query) || lower(s.get("artist")).contains(query))
                .toList())));
    }

    private FakeHttpServer.Reply create(FakeHttpServer.Request request) {
        String id = request.form("playlistId");
        if (id != null && !playlists.containsKey(id)) {
            return failed(70);
        }
        Playlist target = id != null
                ? new Playlist(id, playlists.get(id).name(), request.formAll("songId"))
                : new Playlist("pl-" + (playlists.size() + 1), request.form("name"), request.formAll("songId"));
        playlists.put(target.id(), target);
        return ok(Map.of("playlist", content(target)));
    }

    private static Map<String, Object> describe(Playlist playlist) {
        return Map.of("id", playlist.id(), "name", playlist.name(), "owner", "testuser", "readonly", false);
    }

    private Map<String, Object> content(Playlist playlist) {
        Map<String, Object> result = new LinkedHashMap<>(describe(playlist));
        List<Map<String, Object>> entries = new ArrayList<>();
        playlist.songIds().forEach(id -> songs.stream().filter(s -> s.get("id").equals(id)).forEach(entries::add));
        result.put("entry", entries);
        return result;
    }

    private static Map<String, Object> song(
            String id, String title, String artist, String album, String albumId, String isrc) {
        Map<String, Object> song = new LinkedHashMap<>();
        song.put("id", id);
        song.put("title", title);
        song.put("artist", artist);
        song.put("album", album);
        song.put("albumId", albumId);
        if (isrc != null) {
            song.put("isrc", isrc);
        }
        return song;
    }

    private static String lower(Object value) {
        return value.toString().toLowerCase(Locale.ROOT);
    }

    private static FakeHttpServer.Reply ok(Map<String, Object> data) {
        Map<String, Object> root = new LinkedHashMap<>(data);
        root.put("status", "ok");
        return reply(root);
    }

    private static FakeHttpServer.Reply failed(int code) {
        return reply(Map.of("status", "failed", "error", Map.of("code", code)));
    }

    private static FakeHttpServer.Reply reply(Map<String, Object> root) {
        try {
            return FakeHttpServer.Reply.ok(MAPPER.writeValueAsString(Map.of("subsonic-response", root)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
