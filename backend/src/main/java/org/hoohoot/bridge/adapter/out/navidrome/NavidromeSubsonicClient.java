package org.hoohoot.bridge.adapter.out.navidrome;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import jakarta.ws.rs.client.ClientRequestFilter;
import jakarta.ws.rs.core.Form;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.hoohoot.bridge.domain.NavidromeClient;
import org.hoohoot.bridge.domain.NavidromeException;
import org.hoohoot.bridge.domain.NavidromeException.Kind;
import org.hoohoot.bridge.domain.NavidromePlaylist;
import org.hoohoot.bridge.domain.NavidromePlaylistContent;
import org.hoohoot.bridge.domain.NavidromeSong;
import org.hoohoot.bridge.domain.NavidromeTarget;

public class NavidromeSubsonicClient implements NavidromeClient {

    static final Duration TIMEOUT = Duration.ofSeconds(30);

    private static final int NOT_FOUND_CODE = 70;
    private static final Map<Integer, String> ERROR_TEXTS = Map.of(
            10, "a required parameter is missing",
            40, "wrong username or password",
            50, "the user is not allowed to do this",
            NOT_FOUND_CODE, "not found");
    private static final Pattern SENDABLE_USER = Pattern.compile("[^\\p{C}\\p{Z}](?:[ [^\\p{C}\\p{Z}]]*[^\\p{C}\\p{Z}])?");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final NavidromeTarget target;
    private final SubsonicApi api;

    public NavidromeSubsonicClient(String url, String userHeader, String username) {
        this(url, userHeader, username, TIMEOUT);
    }

    NavidromeSubsonicClient(String url, String userHeader, String username, Duration timeout) {
        this.target = new NavidromeTarget(url.replaceAll("/+$", ""), username);
        String wireName = new String(username.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
        ClientRequestFilter identity = request -> request.getHeaders().putSingle(userHeader, wireName);
        this.api = QuarkusRestClientBuilder.newBuilder()
                .baseUri(URI.create(target.url()))
                .connectTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
                .readTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
                .followRedirects(false)
                .property("microprofile.rest.client.disable.default.mapper", true)
                .register(identity)
                .build(SubsonicApi.class);
    }

    @Override
    public NavidromeTarget target() {
        return target;
    }

    @Override
    public boolean testConnection() {
        try {
            request("ping", new Form());
            return true;
        } catch (NavidromeException e) {
            return false;
        }
    }

    @Override
    public List<NavidromeSong> search(String query, int songCount) {
        JsonNode root = request("search3", new Form()
                .param("query", query)
                .param("songCount", String.valueOf(songCount)));
        return songs(root.path("searchResult3").path("song"), "search3");
    }

    @Override
    public List<NavidromeSong> getAlbumSongs(String albumId) {
        JsonNode root = request("getAlbum", new Form().param("id", albumId));
        return songs(root.path("album").path("song"), "getAlbum");
    }

    @Override
    public List<NavidromePlaylist> getPlaylists() {
        JsonNode playlists = request("getPlaylists", new Form()).path("playlists");
        JsonNode list = playlists.path("playlist");
        if (!playlists.isObject() || !(isAbsent(list) || list.isArray())) {
            throw unreadable("getPlaylists");
        }
        List<NavidromePlaylist> result = new ArrayList<>();
        list.forEach(entry -> result.add(playlist(entry, "getPlaylists")));
        return result;
    }

    @Override
    public NavidromePlaylistContent getPlaylist(String id) {
        JsonNode root = request("getPlaylist", new Form().param("id", id));
        return content(root.path("playlist"), "getPlaylist");
    }

    @Override
    public NavidromePlaylistContent createPlaylist(String name, List<String> songIds) {
        requireSongs(songIds);
        return write(new Form().param("name", name), songIds);
    }

    @Override
    public NavidromePlaylistContent replacePlaylistSongs(String id, List<String> songIds) {
        requireSongs(songIds);
        if (id == null || id.isEmpty()) {
            throw new NavidromeException("A playlist ID is required", Kind.NOT_APPLIED);
        }
        return write(new Form().param("playlistId", id), songIds);
    }

    private NavidromePlaylistContent write(Form form, List<String> songIds) {
        songIds.forEach(songId -> form.param("songId", songId));
        return content(request("createPlaylist", form).path("playlist"), "createPlaylist");
    }

    private JsonNode request(String endpoint, Form form) {
        if (!SENDABLE_USER.matcher(target.username()).matches()) {
            throw new NavidromeException(
                    "Navidrome " + endpoint + " cannot be sent for this user name", Kind.NOT_APPLIED);
        }
        form.param("u", target.username())
                .param("v", "1.16.1")
                .param("c", "playlist-bridge")
                .param("f", "json");
        JsonNode root = parse(endpoint, send(endpoint, form)).path("subsonic-response");
        String status = root.path("status").asText();
        if (status.equals("failed")) {
            JsonNode value = root.path("error").path("code");
            int code = value.isIntegralNumber() ? value.intValue() : 0;
            throw new NavidromeException(
                    "Navidrome " + endpoint + ": " + ERROR_TEXTS.getOrDefault(code, "the request failed")
                            + " (error " + code + ")",
                    Kind.NOT_APPLIED,
                    code == NOT_FOUND_CODE);
        }
        if (!status.equals("ok")) {
            throw unreadable(endpoint);
        }
        return root;
    }

    private String send(String endpoint, Form form) {
        try (Response response = api.call(endpoint, form)) {
            int status = response.getStatus();
            if (status >= 300 && status < 400) {
                throw new NavidromeException(
                        "Navidrome " + endpoint + " answered with a redirect, which is refused", Kind.UNKNOWN);
            }
            if (status < 200 || status >= 300) {
                Kind kind = status >= 400 && status < 500 ? Kind.NOT_APPLIED : Kind.UNKNOWN;
                throw new NavidromeException("Navidrome " + endpoint + " answered " + status, kind);
            }
            return response.readEntity(String.class);
        } catch (NavidromeException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new NavidromeException("Navidrome " + endpoint + " got no answer", Kind.UNKNOWN);
        }
    }

    private static JsonNode parse(String endpoint, String body) {
        if (body == null) {
            throw unreadable(endpoint);
        }
        try {
            return MAPPER.readTree(body);
        } catch (JsonProcessingException e) {
            throw unreadable(endpoint);
        }
    }

    private static NavidromeException unreadable(String endpoint) {
        return new NavidromeException("Navidrome " + endpoint + " gave an unreadable answer", Kind.UNKNOWN);
    }

    private static void requireSongs(List<String> songIds) {
        if (songIds.isEmpty()) {
            throw new NavidromeException("Refusing to write a playlist without songs", Kind.NOT_APPLIED);
        }
    }

    private static boolean isAbsent(JsonNode node) {
        return node.isMissingNode() || node.isNull();
    }

    private static NavidromePlaylist playlist(JsonNode value, String endpoint) {
        JsonNode id = value.path("id");
        JsonNode name = value.path("name");
        if (!id.isTextual() || id.textValue().isEmpty() || !name.isTextual()) {
            throw unreadable(endpoint);
        }
        JsonNode owner = value.path("owner");
        return new NavidromePlaylist(
                id.textValue(),
                name.textValue(),
                owner.isTextual() ? owner.textValue() : "",
                value.path("readonly").isBoolean() && value.path("readonly").booleanValue());
    }

    private static NavidromePlaylistContent content(JsonNode value, String endpoint) {
        NavidromePlaylist playlist = playlist(value, endpoint);
        JsonNode entries = value.path("entry");
        if (!isAbsent(entries) && !entries.isArray()) {
            throw unreadable(endpoint);
        }
        for (JsonNode entry : entries) {
            if (!entry.path("id").isTextual()) {
                throw unreadable(endpoint);
            }
        }
        return new NavidromePlaylistContent(
                playlist.id(), playlist.name(), playlist.owner(), playlist.readonly(), songs(entries, endpoint));
    }

    private static List<NavidromeSong> songs(JsonNode values, String endpoint) {
        if (!isAbsent(values) && !values.isArray()) {
            throw unreadable(endpoint);
        }
        List<NavidromeSong> result = new ArrayList<>();
        values.forEach(value -> result.add(song(value)));
        return result;
    }

    private static NavidromeSong song(JsonNode value) {
        List<String> isrcs = isrcs(value.path("isrc"));
        int disc = value.path("discNumber").asInt();
        return new NavidromeSong(
                value.path("id").asText(),
                value.path("title").asText(),
                value.path("artist").asText(""),
                value.path("album").asText(""),
                value.path("albumId").asText(""),
                value.path("musicBrainzId").textValue(),
                isrcs.isEmpty() ? null : isrcs.getFirst(),
                isrcs,
                value.path("duration").asInt(),
                value.path("track").asInt(),
                disc == 0 ? 1 : disc);
    }

    private static List<String> isrcs(JsonNode value) {
        List<JsonNode> values = new ArrayList<>();
        if (value.isArray()) {
            value.forEach(values::add);
        } else {
            values.add(value);
        }
        return values.stream()
                .filter(JsonNode::isTextual)
                .map(JsonNode::textValue)
                .filter(isrc -> !isrc.isEmpty())
                .toList();
    }
}
