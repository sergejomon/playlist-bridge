package org.hoohoot.bridge.adapter.out.lidarr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.hoohoot.bridge.adapter.out.FakeHttpServer;
import org.hoohoot.bridge.adapter.out.FakeHttpServer.Reply;
import org.hoohoot.bridge.domain.LidarrException;
import org.hoohoot.bridge.domain.LidarrException.Kind;
import org.hoohoot.bridge.domain.LidarrNewArtist;
import org.hoohoot.bridge.domain.LidarrQueueItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

@QuarkusTest
class LidarrApiClientTest {

    private static final String KEY = "secret-api-key";
    private static final String HTML = "<html>" + KEY + "</html>";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private FakeHttpServer server;

    @BeforeEach
    void start() {
        server = new FakeHttpServer();
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private LidarrApiClient client() {
        return new LidarrApiClient(server.url() + "/", KEY);
    }

    private static JsonNode tree(String json) {
        try {
            return MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void sendsExactBodiesForEveryWrite() {
        server.answerInTurn(
                Reply.status(201, "{\"id\":1}"), Reply.status(202, "[]"), Reply.status(201, "{\"id\":2}"));
        LidarrApiClient lidarr = client();

        assertEquals(1, lidarr.addArtist(new LidarrNewArtist("mb", "Name", "/music/", 2, 3)).id());
        lidarr.setAlbumMonitored(List.of(5), true);
        assertEquals(2, lidarr.searchAlbums(List.of(5)).id());

        assertEquals(
                List.of("POST /api/v1/artist", "PUT /api/v1/album/monitor", "POST /api/v1/command"),
                server.requests().stream().map(r -> r.method() + " " + r.path()).toList());
        assertEquals(
                List.of(
                        tree("""
                                {"foreignArtistId":"mb","artistName":"Name","rootFolderPath":"/music/",
                                 "qualityProfileId":2,"metadataProfileId":3,"monitored":false,"monitorNewItems":"none",
                                 "addOptions":{"monitor":"none","searchForMissingAlbums":false}}"""),
                        tree("{\"albumIds\":[5],\"monitored\":true}"),
                        tree("{\"name\":\"AlbumSearch\",\"albumIds\":[5]}")),
                server.requests().stream().map(r -> tree(r.body())).toList());
        server.requests().forEach(request -> {
            assertEquals(KEY, request.header("X-Api-Key"));
            assertTrue(request.header("Content-Type").startsWith("application/json"));
            assertNull(request.header("Authorization"));
        });
    }

    @Test
    void givesEveryCallAThirtySecondTimeout() {
        assertEquals(Duration.ofSeconds(30), LidarrApiClient.TIMEOUT);
        server.answerInTurn(Reply.ok("{\"id\":4}"));

        assertEquals(4, client().getArtist(4).id());
        assertEquals("/api/v1/artist/4", server.last().path());
    }

    @Test
    void findsAnArtistOnlyByMbid() {
        server.answerInTurn(Reply.ok("[{\"id\":1,\"foreignArtistId\":\"mb\",\"unknown\":true}]"), Reply.ok("[]"));

        assertEquals(1, client().getArtistByMbId("mb").orElseThrow().id());
        assertTrue(client().getArtistByMbId("none").isEmpty());
        assertEquals("/api/v1/artist", server.requests().getFirst().path());
        assertEquals("mbId=mb", server.requests().getFirst().rawQuery());
    }

    @Test
    void looksUpAnAlbumByItsMbid() {
        server.answerInTurn(Reply.ok("[{\"id\":0,\"foreignAlbumId\":\"other\"},{\"id\":7,\"foreignAlbumId\":\"a b\"}]"));

        assertEquals(7, client().lookupAlbum("a b").orElseThrow().id());
        assertEquals("/api/v1/album/lookup", server.last().path());
        assertEquals("term=lidarr%3Aa%20b", server.last().rawQuery());
    }

    @Test
    void readsEveryQueuePage() {
        server.answerInTurn(
                Reply.ok("{\"records\":[{\"id\":1}],\"totalRecords\":2}"),
                Reply.ok("{\"records\":[{\"id\":2}],\"totalRecords\":2}"));

        assertEquals(List.of(1, 2), client().getQueue().stream().map(LidarrQueueItem::id).toList());
        assertEquals(
                List.of("/api/v1/queue?page=1&pageSize=200", "/api/v1/queue?page=2&pageSize=200"),
                server.requests().stream().map(r -> r.path() + "?" + r.rawQuery()).toList());
    }

    @Test
    void stopsAfterTwentyQueuePagesAndReportsIt() {
        server.answerInTurn(Reply.ok("{\"records\":[{\"id\":1}],\"totalRecords\":100}"));

        assertEquals(Kind.UNKNOWN, assertThrows(LidarrException.class, () -> client().getQueue()).kind());
        assertEquals(20, server.requests().size());
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                failure("400", Reply.status(400, HTML), Kind.NOT_APPLIED),
                failure("404", Reply.status(404, "{\"message\":\"" + KEY + "\"}"), Kind.NOT_APPLIED),
                failure("500", Reply.status(500, HTML), Kind.UNKNOWN),
                failure("502", Reply.status(502), Kind.UNKNOWN),
                failure("401", Reply.status(401, HTML), Kind.AUTHENTICATION),
                failure("403", Reply.status(403, "authentik"), Kind.AUTHENTICATION),
                failure("login redirect", Reply.status(302, Map.of("Location", "https://sso/flows/x")),
                        Kind.AUTHENTICATION),
                failure("other redirect", Reply.status(302, Map.of("Location", "https://x/?k=" + KEY)), Kind.UNKNOWN),
                failure("HTML page", new Reply(200, HTML, Map.of("Content-Type", "text/html"), 0),
                        Kind.AUTHENTICATION),
                failure("broken JSON", Reply.ok("{"), Kind.UNKNOWN));
    }

    private static Arguments failure(String label, Reply reply, Kind kind) {
        return Arguments.of(Named.of(label, reply), kind);
    }

    @ParameterizedTest
    @MethodSource("failures")
    void typesAFailedAnswerWithoutLeakingSecrets(Reply reply, Kind kind) {
        server.answerInTurn(reply);

        LidarrException error = assertThrows(LidarrException.class, () -> client().searchAlbums(List.of(1)));

        assertEquals(kind, error.kind());
        assertFalse(error.getMessage().contains(KEY));
        assertFalse(error.getMessage().contains("<html"));
        assertEquals(1, server.requests().size());
    }

    @Test
    void typesATimeoutAsUnknown() {
        server.answerInTurn(Reply.ok("{}").after(2000));
        LidarrApiClient lidarr = new LidarrApiClient(server.url(), KEY, Duration.ofMillis(200));

        LidarrException error =
                assertThrows(LidarrException.class, () -> lidarr.setAlbumMonitored(List.of(1), true));

        assertEquals(Kind.UNKNOWN, error.kind());
        assertFalse(error.getMessage().contains(KEY));
    }

    @Test
    void typesADroppedConnectionAsUnknown() {
        server.answer(request -> null);

        LidarrException error =
                assertThrows(LidarrException.class, () -> client().setAlbumMonitored(List.of(1), true));

        assertEquals(Kind.UNKNOWN, error.kind());
        assertFalse(error.getMessage().contains(KEY));
    }

    @ParameterizedTest
    @CsvSource({
            "DELETE, /api/v1/artist/1",
            "PUT, /api/v1/artist/1",
            "PUT, /api/v1/artist",
            "POST, /api/v1/album",
            "DELETE, /api/v1/album/1"
    })
    void refusesARequestBeforeSendingIt(String method, String path) {
        LidarrException error = assertThrows(LidarrException.class, () -> client().request(method, path, null));

        assertEquals(Kind.NOT_APPLIED, error.kind());
        assertTrue(server.requests().isEmpty());
    }
}
