package org.hoohoot.bridge.adapter.out.lidarr;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import jakarta.ws.rs.core.Response;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.hoohoot.bridge.domain.LidarrAlbum;
import org.hoohoot.bridge.domain.LidarrArtist;
import org.hoohoot.bridge.domain.LidarrClient;
import org.hoohoot.bridge.domain.LidarrCommand;
import org.hoohoot.bridge.domain.LidarrException;
import org.hoohoot.bridge.domain.LidarrException.Kind;
import org.hoohoot.bridge.domain.LidarrMetadataProfile;
import org.hoohoot.bridge.domain.LidarrNewArtist;
import org.hoohoot.bridge.domain.LidarrQualityProfile;
import org.hoohoot.bridge.domain.LidarrQueueItem;
import org.hoohoot.bridge.domain.LidarrRootFolder;

public class LidarrApiClient implements LidarrClient {

    static final Duration TIMEOUT = Duration.ofSeconds(30);

    private static final int QUEUE_PAGE_SIZE = 200;
    private static final int MAX_QUEUE_PAGES = 20;
    private static final List<Allowed> ALLOWED_REQUESTS = List.of(
            allowed("GET", "/api/v1/artist"),
            allowed("GET", "/api/v1/artist/\\d+"),
            allowed("POST", "/api/v1/artist"),
            allowed("GET", "/api/v1/album"),
            allowed("GET", "/api/v1/album/lookup"),
            allowed("GET", "/api/v1/album/\\d+"),
            allowed("PUT", "/api/v1/album/monitor"),
            allowed("POST", "/api/v1/command"),
            allowed("GET", "/api/v1/command/\\d+"),
            allowed("GET", "/api/v1/queue"),
            allowed("GET", "/api/v1/rootfolder"),
            allowed("GET", "/api/v1/qualityprofile"),
            allowed("GET", "/api/v1/metadataprofile"));
    private static final List<String> LOGIN_MARKERS = List.of(
            "authentik", "/outpost.goauthentik.io/", "/flows/", "/application/o/authorize");
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private record Allowed(String method, Pattern path) {
    }

    private final String baseUrl;
    private final String apiKey;
    private final LidarrApi api;

    public LidarrApiClient(String url, String apiKey) {
        this(url, apiKey, TIMEOUT);
    }

    LidarrApiClient(String url, String apiKey, Duration timeout) {
        this.baseUrl = url.replaceAll("/+$", "");
        this.apiKey = apiKey;
        this.api = QuarkusRestClientBuilder.newBuilder()
                .baseUri(URI.create(baseUrl))
                .connectTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
                .readTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
                .followRedirects(false)
                .property("microprofile.rest.client.disable.default.mapper", true)
                .build(LidarrApi.class);
    }

    @Override
    public boolean testConnection() {
        try {
            getRootFolders();
            return true;
        } catch (LidarrException e) {
            return false;
        }
    }

    @Override
    public List<LidarrRootFolder> getRootFolders() {
        return read("/api/v1/rootfolder", new TypeReference<>() {
        });
    }

    @Override
    public List<LidarrQualityProfile> getQualityProfiles() {
        return read("/api/v1/qualityprofile", new TypeReference<>() {
        });
    }

    @Override
    public List<LidarrMetadataProfile> getMetadataProfiles() {
        return read("/api/v1/metadataprofile", new TypeReference<>() {
        });
    }

    @Override
    public LidarrArtist getArtist(int artistId) {
        return read("/api/v1/artist/" + artistId, new TypeReference<>() {
        });
    }

    @Override
    public Optional<LidarrArtist> getArtistByMbId(String mbId) {
        List<LidarrArtist> artists = read("/api/v1/artist?mbId=" + encode(mbId), new TypeReference<>() {
        });
        return artists.stream().filter(artist -> Objects.equals(artist.foreignArtistId(), mbId)).findFirst();
    }

    @Override
    public LidarrArtist addArtist(LidarrNewArtist artist) {
        ObjectNode body = MAPPER.createObjectNode()
                .put("foreignArtistId", artist.foreignArtistId())
                .put("artistName", artist.artistName())
                .put("rootFolderPath", artist.rootFolderPath())
                .put("qualityProfileId", artist.qualityProfileId())
                .put("metadataProfileId", artist.metadataProfileId())
                .put("monitored", false)
                .put("monitorNewItems", "none");
        body.putObject("addOptions")
                .put("monitor", "none")
                .put("searchForMissingAlbums", false);
        return write("/api/v1/artist", body, new TypeReference<>() {
        });
    }

    @Override
    public List<LidarrAlbum> getAlbumsByArtist(int artistId) {
        return read("/api/v1/album?artistId=" + artistId, new TypeReference<>() {
        });
    }

    @Override
    public Optional<LidarrAlbum> lookupAlbum(String mbId) {
        List<LidarrAlbum> albums = read("/api/v1/album/lookup?term=" + encode("lidarr:" + mbId), new TypeReference<>() {
        });
        return albums.stream().filter(album -> Objects.equals(album.foreignAlbumId(), mbId)).findFirst();
    }

    @Override
    public void setAlbumMonitored(List<Integer> albumIds, boolean monitored) {
        ObjectNode body = MAPPER.createObjectNode();
        body.set("albumIds", MAPPER.valueToTree(albumIds));
        body.put("monitored", monitored);
        request("PUT", "/api/v1/album/monitor", body);
    }

    @Override
    public LidarrCommand searchAlbums(List<Integer> albumIds) {
        ObjectNode body = MAPPER.createObjectNode().put("name", "AlbumSearch");
        body.set("albumIds", MAPPER.valueToTree(albumIds));
        return write("/api/v1/command", body, new TypeReference<>() {
        });
    }

    @Override
    public List<LidarrQueueItem> getQueue() {
        List<LidarrQueueItem> items = new ArrayList<>();
        for (int page = 1; page <= MAX_QUEUE_PAGES; page++) {
            JsonNode data = request("GET", "/api/v1/queue?page=" + page + "&pageSize=" + QUEUE_PAGE_SIZE, null);
            if (data == null || !data.path("records").isArray() || !data.path("totalRecords").isNumber()) {
                throw unreadableQueue();
            }
            List<LidarrQueueItem> records = convert(data.path("records"), new TypeReference<>() {
            }, LidarrApiClient::unreadableQueue);
            items.addAll(records);
            if (records.isEmpty() || items.size() >= data.path("totalRecords").asLong()) {
                return items;
            }
        }
        throw new LidarrException("The Lidarr queue is longer than " + MAX_QUEUE_PAGES + " pages", Kind.UNKNOWN);
    }

    @Override
    public LidarrCommand getCommand(int commandId) {
        return read("/api/v1/command/" + commandId, new TypeReference<>() {
        });
    }

    @Override
    public LidarrAlbum getAlbum(int albumId) {
        return read("/api/v1/album/" + albumId, new TypeReference<>() {
        });
    }

    JsonNode request(String method, String path, JsonNode body) {
        String pathOnly = pathOnly(path);
        if (ALLOWED_REQUESTS.stream()
                .noneMatch(rule -> rule.method().equals(method) && rule.path().matcher(pathOnly).matches())) {
            throw new LidarrException("Lidarr request not allowed: " + method + " " + pathOnly, Kind.NOT_APPLIED);
        }
        String subject = "Lidarr " + method + " " + pathOnly;
        try (Response response = send(method, path, body, subject)) {
            return answer(method, subject, response);
        }
    }

    private Response send(String method, String path, JsonNode body, String subject) {
        String url = baseUrl + path;
        try {
            return switch (method) {
                case "POST" -> api.post(url, apiKey, body);
                case "PUT" -> api.put(url, apiKey, body);
                default -> api.get(url, apiKey);
            };
        } catch (RuntimeException e) {
            throw noAnswer(subject);
        }
    }

    private static JsonNode answer(String method, String subject, Response response) {
        int status = response.getStatus();
        if (status >= 300 && status < 400) {
            String location = Objects.requireNonNullElse(response.getHeaderString("Location"), "");
            if (LOGIN_MARKERS.stream().anyMatch(location::contains)) {
                throw new LidarrException(
                        "Lidarr asked for a login. "
                                + "LIDARR_URL in the server settings must reach Lidarr without a login page.",
                        Kind.AUTHENTICATION);
            }
            throw new LidarrException(
                    "Lidarr returned a redirect. Credentials were not sent to avoid leaking them.", Kind.UNKNOWN);
        }
        if (status == 401 || status == 403) {
            if (textOrEmpty(response).contains("authentik")) {
                throw new LidarrException(
                        "A login page refused the request. Check LIDARR_URL and LIDARR_API_KEY in the server settings.",
                        Kind.AUTHENTICATION);
            }
            throw new LidarrException("Lidarr API key is invalid or unauthorized.", Kind.AUTHENTICATION);
        }
        if (status < 200 || status >= 300) {
            Kind kind = status >= 400 && status < 500 ? Kind.NOT_APPLIED : Kind.UNKNOWN;
            throw new LidarrException(subject + " answered " + status, kind);
        }
        String contentType = Objects.requireNonNullElse(response.getHeaderString("Content-Type"), "")
                .toLowerCase(Locale.ROOT);
        if (contentType.contains("text/html")) {
            throw new LidarrException(
                    "Lidarr returned an HTML page instead of JSON. This usually means a login page answered. "
                            + "Check LIDARR_URL in the server settings.",
                    Kind.AUTHENTICATION);
        }
        if (contentType.contains("application/json")) {
            return json(subject, response);
        }
        if (method.equals("PUT")) {
            return null;
        }
        throw new LidarrException(subject + " did not answer with JSON", Kind.UNKNOWN);
    }

    private static JsonNode json(String subject, Response response) {
        try {
            JsonNode value = MAPPER.reader()
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(response.readEntity(String.class));
            if (value != null && !value.isMissingNode()) {
                return value;
            }
        } catch (JsonProcessingException | RuntimeException e) {
            throw unreadable(subject);
        }
        throw unreadable(subject);
    }

    private static String textOrEmpty(Response response) {
        try {
            return Objects.requireNonNullElse(response.readEntity(String.class), "");
        } catch (RuntimeException e) {
            return "";
        }
    }

    private <T> T read(String path, TypeReference<T> type) {
        return convert(request("GET", path, null), type, () -> unreadable("Lidarr GET " + pathOnly(path)));
    }

    private <T> T write(String path, JsonNode body, TypeReference<T> type) {
        return convert(request("POST", path, body), type, () -> unreadable("Lidarr POST " + pathOnly(path)));
    }

    private static <T> T convert(JsonNode node, TypeReference<T> type, Supplier<LidarrException> failure) {
        if (node == null || node.isNull()) {
            throw failure.get();
        }
        try {
            return MAPPER.readerFor(type).readValue(node);
        } catch (IOException e) {
            throw failure.get();
        }
    }

    private static Allowed allowed(String method, String path) {
        return new Allowed(method, Pattern.compile(path));
    }

    private static String pathOnly(String path) {
        int query = path.indexOf('?');
        return query < 0 ? path : path.substring(0, query);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static LidarrException noAnswer(String subject) {
        return new LidarrException(subject + " got no answer. Check the URL and network connectivity.", Kind.UNKNOWN);
    }

    private static LidarrException unreadable(String subject) {
        return new LidarrException(subject + " sent an unreadable answer", Kind.UNKNOWN);
    }

    private static LidarrException unreadableQueue() {
        return new LidarrException("Lidarr sent an unreadable queue", Kind.UNKNOWN);
    }
}
