package org.hoohoot.bridge.adapter.out.spotify;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongConsumer;
import org.hoohoot.bridge.domain.SpotifyClient;
import org.hoohoot.bridge.domain.SpotifyException;
import org.hoohoot.bridge.domain.SpotifyPlaylist;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.hoohoot.bridge.domain.SpotifyTrack;

public class SpotifyRelayClient implements SpotifyClient {

    private static final URI API = URI.create("https://api.spotify.com");
    private static final String AUTHORIZE = "https://accounts.spotify.com/authorize";
    private static final String CLIENT_ID = "848082790c32436d8a0405fddca0aa18";
    private static final String RELAY = "https://spotify.lidarr.audio/auth";
    private static final String SCOPE = "playlist-read-private playlist-read-collaborative";
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final Duration MAX_TOKEN_LIFETIME = Duration.ofDays(1);
    private static final int PAGE_SIZE = 50;
    private static final int MAX_RATE_LIMIT_RETRIES = 3;
    private static final double MAX_RATE_LIMIT_WAIT_SECONDS = 30;
    private static final double DEFAULT_RATE_LIMIT_WAIT_SECONDS = 1;
    private static final String LOGIN_EXPIRED = "Spotify login expired. Connect Spotify again.";
    private static final String NOT_CONNECTED = "Not authenticated with Spotify";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private record Token(String value, Instant expires) {
    }

    private final URI base;
    private final InstantSource clock;
    private final LongConsumer wait;
    private final SpotifyApi api;
    private final AtomicReference<Token> token = new AtomicReference<>();

    public SpotifyRelayClient() {
        this(API, InstantSource.system(), SpotifyRelayClient::sleep);
    }

    SpotifyRelayClient(URI base, InstantSource clock, LongConsumer wait) {
        this.base = base;
        this.clock = clock;
        this.wait = wait;
        this.api = QuarkusRestClientBuilder.newBuilder()
                .baseUri(base)
                .connectTimeout(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
                .readTimeout(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
                .followRedirects(false)
                .property("microprofile.rest.client.disable.default.mapper", true)
                .build(SpotifyApi.class);
    }

    @Override
    public String getAuthUrl(String state) {
        return AUTHORIZE
                + "?client_id=" + CLIENT_ID
                + "&response_type=code"
                + "&redirect_uri=" + encode(RELAY)
                + "&scope=" + encode(SCOPE)
                + "&state=" + encode(state)
                + "&show_dialog=true";
    }

    @Override
    public void connect(String accessToken, Duration lifetime) {
        Duration capped = lifetime.compareTo(MAX_TOKEN_LIFETIME) > 0 ? MAX_TOKEN_LIFETIME : lifetime;
        token.set(new Token(accessToken, clock.instant().plus(capped)));
    }

    @Override
    public boolean isConnected() {
        Token current = token.get();
        return current != null && clock.instant().isBefore(current.expires());
    }

    @Override
    public List<SpotifyPlaylist> listPlaylists() {
        List<SpotifyPlaylist> playlists = new ArrayList<>();
        String url = address("/v1/me/playlists?limit=" + PAGE_SIZE);
        while (url != null) {
            JsonNode data = fetch(url, "your playlists");
            for (JsonNode playlist : data.path("items")) {
                if (playlist.isObject()) {
                    playlists.add(playlist(playlist));
                }
            }
            url = nextPage(data.path("next"));
        }
        return playlists;
    }

    @Override
    public SpotifyPlaylistTracks getPlaylistTracks(String playlistId) {
        List<SpotifyTrack> tracks = new ArrayList<>();
        int skipped = 0;
        String url = address("/v1/playlists/" + encode(playlistId) + "/items?limit=" + PAGE_SIZE
                + "&additional_types=track,episode");
        while (url != null) {
            JsonNode data = fetch(url, "this playlist");
            for (JsonNode entry : data.path("items")) {
                JsonNode track = entry.hasNonNull("item") ? entry.path("item") : entry.path("track");
                if (isSong(entry, track)) {
                    tracks.add(track(track));
                } else {
                    skipped++;
                }
            }
            url = nextPage(data.path("next"));
        }
        return new SpotifyPlaylistTracks(tracks, skipped);
    }

    private JsonNode fetch(String url, String subject) {
        for (int retries = 0; ; retries++) {
            Token current = currentToken();
            double seconds;
            try (Response response = send(url, current)) {
                int status = response.getStatus();
                if (status >= 200 && status < 300) {
                    return read(response);
                }
                if (status == 401) {
                    token.compareAndSet(current, null);
                }
                if (status != 429 || retries >= MAX_RATE_LIMIT_RETRIES) {
                    throw failure(status, subject);
                }
                seconds = waitSeconds(response.getHeaderString("Retry-After"));
            }
            wait.accept(Math.round(seconds * 1000));
        }
    }

    private Token currentToken() {
        Token current = token.get();
        if (current == null) {
            throw new SpotifyException(NOT_CONNECTED, 401);
        }
        if (!clock.instant().isBefore(current.expires())) {
            token.compareAndSet(current, null);
            throw new SpotifyException(LOGIN_EXPIRED, 401);
        }
        return current;
    }

    private Response send(String url, Token current) {
        try {
            return api.get(url, "Bearer " + current.value());
        } catch (RuntimeException e) {
            throw new SpotifyException("Spotify gave no answer", 502);
        }
    }

    private String address(String path) {
        return base.toString() + path;
    }

    private String nextPage(JsonNode next) {
        if (next.isMissingNode() || next.isNull() || next.isTextual() && next.textValue().isEmpty()) {
            return null;
        }
        if (!next.isTextual() || !sameOrigin(next.textValue())) {
            throw new SpotifyException("Spotify returned an unexpected next page address", 502);
        }
        return next.textValue();
    }

    private boolean sameOrigin(String address) {
        try {
            URI next = URI.create(address);
            return base.getScheme().equalsIgnoreCase(next.getScheme())
                    && base.getHost().equalsIgnoreCase(next.getHost())
                    && port(base) == port(next)
                    && next.getRawUserInfo() == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static int port(URI address) {
        if (address.getPort() != -1) {
            return address.getPort();
        }
        return "https".equalsIgnoreCase(address.getScheme()) ? 443 : 80;
    }

    private static JsonNode read(Response response) {
        try {
            JsonNode value = MAPPER.readTree(response.readEntity(String.class));
            if (value != null && value.isObject()) {
                return value;
            }
        } catch (JsonProcessingException | RuntimeException e) {
            throw unreadable();
        }
        throw unreadable();
    }

    private static SpotifyException unreadable() {
        return new SpotifyException("Spotify gave an unreadable answer", 502);
    }

    private static SpotifyException failure(int status, String subject) {
        String message = switch (status) {
            case 401 -> LOGIN_EXPIRED;
            case 403 -> "Spotify refused access to " + subject
                    + " (403). Only playlists you own or collaborate on can be read.";
            case 404 -> "Spotify could not find " + subject + " (404).";
            case 429 -> "Spotify rate limit reached (429). Try again later.";
            default -> "Spotify API error: " + status;
        };
        return new SpotifyException(message, status);
    }

    private static double waitSeconds(String header) {
        if (header == null || header.isBlank()) {
            return DEFAULT_RATE_LIMIT_WAIT_SECONDS;
        }
        try {
            double seconds = Double.parseDouble(header.strip());
            if (!Double.isFinite(seconds) || seconds < 0) {
                return DEFAULT_RATE_LIMIT_WAIT_SECONDS;
            }
            return Math.min(seconds, MAX_RATE_LIMIT_WAIT_SECONDS);
        } catch (NumberFormatException e) {
            return DEFAULT_RATE_LIMIT_WAIT_SECONDS;
        }
    }

    private static SpotifyPlaylist playlist(JsonNode value) {
        JsonNode total = value.path("items").hasNonNull("total")
                ? value.path("items").path("total")
                : value.path("tracks").path("total");
        return new SpotifyPlaylist(
                value.path("id").textValue(),
                value.path("name").textValue(),
                total.asInt(),
                value.path("images").path(0).path("url").textValue());
    }

    private static boolean isSong(JsonNode entry, JsonNode track) {
        String type = Objects.requireNonNullElse(track.path("type").textValue(), "");
        return track.isObject()
                && !entry.path("is_local").asBoolean()
                && !track.path("is_local").asBoolean()
                && (type.isEmpty() || type.equals("track"));
    }

    private static SpotifyTrack track(JsonNode value) {
        List<String> artists = new ArrayList<>();
        value.path("artists").forEach(artist -> artists.add(artist.path("name").textValue()));
        int disc = value.path("disc_number").asInt();
        return new SpotifyTrack(
                value.path("id").textValue(),
                value.path("name").textValue(),
                artists,
                value.path("album").path("name").asText(""),
                value.path("album").path("id").asText(""),
                value.path("external_ids").path("isrc").textValue(),
                value.path("duration_ms").asInt(),
                value.path("track_number").asInt(),
                disc == 0 ? 1 : disc);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static void sleep(long milliseconds) {
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SpotifyException("Spotify request was interrupted", 502);
        }
    }
}
