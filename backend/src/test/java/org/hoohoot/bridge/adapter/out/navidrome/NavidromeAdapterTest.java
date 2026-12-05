package org.hoohoot.bridge.adapter.out.navidrome;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.junit.QuarkusTest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.hoohoot.bridge.adapter.out.FakeHttpServer;
import org.hoohoot.bridge.adapter.out.FakeHttpServer.Reply;
import org.hoohoot.bridge.domain.NavidromeException;
import org.hoohoot.bridge.domain.NavidromeException.Kind;
import org.hoohoot.bridge.domain.NavidromePlaylist;
import org.hoohoot.bridge.domain.NavidromePlaylistContent;
import org.hoohoot.bridge.domain.NavidromeSong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
class NavidromeAdapterTest {

    private static final String HEADER = "x-test-user";
    private static final String SECRET = "very-secret-text";

    private FakeHttpServer server;

    @BeforeEach
    void start() {
        server = new FakeHttpServer();
        server.answer(NavidromeAdapterTest::answer);
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private NavidromeSubsonicClient client() {
        return new NavidromeSubsonicClient(server.url() + "/", HEADER, "testuser");
    }

    private static Reply subsonicOk(String data) {
        return Reply.ok("{\"subsonic-response\":{\"status\":\"ok\"" + (data.isEmpty() ? "" : "," + data) + "}}");
    }

    private static Reply subsonicError(int code) {
        return Reply.ok("{\"subsonic-response\":{\"status\":\"failed\",\"error\":{\"code\":" + code
                + ",\"message\":\"<html>" + SECRET + "\"}}}");
    }

    private static Reply answer(FakeHttpServer.Request request) {
        return switch (request.path()) {
            case "/rest/ping" -> subsonicOk("");
            case "/rest/search3" -> subsonicOk("""
                    "searchResult3":{"song":[
                    {"id":"song-1","title":"Bohemian Rhapsody","artist":"Queen","album":"ANATO","albumId":"alb-1",
                     "duration":354,"track":11,"discNumber":1,"musicBrainzId":"mbid-1","isrc":"GBUM71029604"},
                    {"id":"song-2","title":"Radio Ga Ga","artist":"Queen","album":"The Works","albumId":"alb-2",
                     "duration":345,"track":1,"discNumber":1}]}""");
            case "/rest/getAlbum" -> subsonicOk("""
                    "album":{"id":"alb-1","song":[{"id":"song-1","title":"Bohemian Rhapsody"}]}""");
            case "/rest/getPlaylists" -> subsonicOk("""
                    "playlists":{"playlist":[{"id":"pl-1","name":"My Playlist","owner":"testuser","songCount":5}]}""");
            case "/rest/createPlaylist" -> {
                String id = request.form("playlistId") == null ? "new-pl-1" : request.form("playlistId");
                String entries = String.join(",", request.formAll("songId").stream()
                        .map(song -> "{\"id\":\"" + song + "\",\"title\":\"" + song + "\"}")
                        .toList());
                yield subsonicOk("\"playlist\":{\"id\":\"" + id + "\",\"name\":\"n\",\"entry\":[" + entries + "]}");
            }
            default -> Reply.status(404);
        };
    }

    @Test
    void testConnectionReturnsTrue() {
        assertTrue(client().testConnection());
    }

    @Test
    void searchReturnsSongs() {
        List<NavidromeSong> songs = client().search("Queen", 50);

        assertEquals(2, songs.size());
        assertEquals("song-1", songs.getFirst().id());
        assertEquals("Bohemian Rhapsody", songs.getFirst().title());
        assertEquals("GBUM71029604", songs.getFirst().isrc());
        assertEquals("mbid-1", songs.getFirst().musicBrainzId());
        assertNull(songs.get(1).isrc());
        assertEquals(List.of(), songs.get(1).isrcs());
    }

    @Test
    void keepsAllIsrcsThatNavidromeReturns() {
        server.answer(request -> subsonicOk(
                "\"searchResult3\":{\"song\":[{\"id\":\"1\",\"title\":\"T\",\"isrc\":[\"AAA\",\"BBB\"]}]}"));

        NavidromeSong result = client().search("T", 50).getFirst();

        assertEquals("AAA", result.isrc());
        assertEquals(List.of("AAA", "BBB"), result.isrcs());
        assertEquals(1, result.discNumber());
        assertEquals("", result.artist());
    }

    @Test
    void getAlbumSongsReturnsSongs() {
        List<NavidromeSong> songs = client().getAlbumSongs("alb-1");

        assertEquals(1, songs.size());
        assertEquals("Bohemian Rhapsody", songs.getFirst().title());
    }

    @Test
    void getPlaylistsReturnsPlaylists() {
        List<NavidromePlaylist> playlists = client().getPlaylists();

        assertEquals(1, playlists.size());
        assertEquals("My Playlist", playlists.getFirst().name());
    }

    @Test
    void replacePlaylistSongsUpdatesById() {
        NavidromePlaylistContent playlist = client().replacePlaylistSongs("pl-1", List.of("song-1", "song-2"));

        assertEquals("pl-1", playlist.id());
        assertEquals(List.of("song-1", "song-2"), server.last().formAll("songId"));
        assertNull(server.last().form("name"));
    }

    @Test
    void createPlaylistNeverLooksUpAnExistingPlaylistByName() {
        NavidromePlaylistContent playlist = client().createPlaylist("My Playlist", List.of("song-1"));

        assertEquals("new-pl-1", playlist.id());
        assertEquals(List.of("/rest/createPlaylist"),
                server.requests().stream().map(FakeHttpServer.Request::path).toList());
        assertNull(server.last().form("playlistId"));
    }

    @Test
    void sendsEveryRequestAsAFormPostWithoutAnythingInTheUrl() {
        NavidromeSubsonicClient client = client();
        client.testConnection();
        client.search("Queen & {friends} + 100% %41", 50);
        client.getPlaylists();
        client.createPlaylist("New", IntStream.range(0, 500).mapToObj(i -> "song-" + i).toList());

        assertEquals(4, server.requests().size());
        for (FakeHttpServer.Request request : server.requests()) {
            assertEquals("POST", request.method());
            assertNull(request.rawQuery());
            assertTrue(request.header("content-type").contains("application/x-www-form-urlencoded"));
        }
        assertEquals("Queen & {friends} + 100% %41", server.requests().get(1).form("query"));
        assertEquals(500, server.last().formAll("songId").size());
    }

    @Test
    void identifiesTheUserByHeaderWithoutAnyPassword() {
        client().testConnection();

        assertEquals("testuser", server.last().header(HEADER));
        assertEquals("testuser", server.last().form("u"));
        assertNull(server.last().form("p"));
        assertNull(server.last().form("t"));
        assertNull(server.last().form("s"));
        assertNull(server.last().header("authorization"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ren\u00e9", "\u00c9mile", "\u0142ukasz", "jos\u00e9 maria", "\ud83c\udfb5dj"})
    void sendsANonAsciiUserNameAsUtf8Bytes(String username) {
        new NavidromeSubsonicClient(server.url(), HEADER, username).testConnection();

        byte[] sent = server.last().header(HEADER).getBytes(StandardCharsets.ISO_8859_1);
        assertEquals(username, new String(sent, StandardCharsets.UTF_8));
        assertEquals(username, server.last().form("u"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " listener", "listener ", "list\r\nener", "\u00a0listener", "listener\u3000",
            "list\u0085ener", "list\u200bener", "list\ud800ener"})
    void refusesAUserNameThatAHeaderWouldChange(String username) {
        NavidromeSubsonicClient client = new NavidromeSubsonicClient(server.url(), HEADER, username);

        NavidromeException error = assertThrows(NavidromeException.class, client::getPlaylists);

        assertEquals(Kind.NOT_APPLIED, error.kind());
        assertTrue(server.requests().isEmpty());
    }

    private static Stream<Arguments> emptyWrites() {
        Consumer<NavidromeSubsonicClient> create = c -> c.createPlaylist("pl-1", List.of());
        Consumer<NavidromeSubsonicClient> replace = c -> c.replacePlaylistSongs("pl-1", List.of());
        return Stream.of(
                Arguments.of(Named.of("createPlaylist", create)),
                Arguments.of(Named.of("replacePlaylistSongs", replace)));
    }

    @ParameterizedTest
    @MethodSource("emptyWrites")
    void refusesAnEmptySongListWithoutARequest(Consumer<NavidromeSubsonicClient> write) {
        NavidromeException error = assertThrows(NavidromeException.class, () -> write.accept(client()));

        assertEquals(Kind.NOT_APPLIED, error.kind());
        assertTrue(server.requests().isEmpty());
    }

    private static Stream<Arguments> failures() {
        return Stream.of(
                failure("HTTP 400", Reply.status(400, "<html>no</html>"), Kind.NOT_APPLIED, false),
                failure("HTTP 404", Reply.status(404, "<html>no</html>"), Kind.NOT_APPLIED, false),
                failure("a Subsonic error", subsonicError(0), Kind.NOT_APPLIED, false),
                failure("error code 70", subsonicError(70), Kind.NOT_APPLIED, true),
                failure("HTTP 500", Reply.status(500, "<html>no</html>"), Kind.UNKNOWN, false),
                failure("a redirect", Reply.status(302, Map.of("Location", "/rest/ping")), Kind.UNKNOWN, false),
                failure("an HTML page", Reply.ok("<html>login</html>"), Kind.UNKNOWN, false),
                failure("an answer without a playlist", subsonicOk(""), Kind.UNKNOWN, false),
                failure("a dropped connection", null, Kind.UNKNOWN, false));
    }

    private static Arguments failure(String label, Reply reply, Kind kind, boolean notFound) {
        return Arguments.of(Named.of(label, new Failure(reply, kind, notFound)));
    }

    private record Failure(Reply reply, Kind kind, boolean notFound) {
    }

    @ParameterizedTest
    @MethodSource("failures")
    void classifies(Failure failure) {
        server.answer(request -> failure.reply());

        NavidromeException error = assertThrows(
                NavidromeException.class, () -> client().replacePlaylistSongs("pl-1", List.of("song-1")));

        assertEquals(failure.kind(), error.kind());
        assertEquals(failure.notFound(), error.notFound());
        assertFalse(error.getMessage().contains(SECRET));
        assertFalse(error.getMessage().contains("<html"));
        assertEquals(1, server.requests().size());
    }

    @Test
    void waits30SecondsAtMost() {
        assertEquals(Duration.ofSeconds(30), NavidromeSubsonicClient.TIMEOUT);

        server.answer(request -> subsonicOk("").after(2000));
        NavidromeSubsonicClient impatient =
                new NavidromeSubsonicClient(server.url(), HEADER, "testuser", Duration.ofMillis(200));

        NavidromeException error = assertThrows(NavidromeException.class, impatient::getPlaylists);

        assertEquals(Kind.UNKNOWN, error.kind());
    }

    @Test
    void neverReadsAFailedPlaylistListAsEmpty() {
        server.answer(request -> subsonicOk(""));

        NavidromeException error = assertThrows(NavidromeException.class, client()::getPlaylists);

        assertTrue(error.getMessage().contains("unreadable"));
    }
}
