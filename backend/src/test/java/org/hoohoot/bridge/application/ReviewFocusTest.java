package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.application.SpotifyFake.begin;
import static org.hoohoot.bridge.application.SpotifyFake.callback;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.junit.QuarkusTest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import java.util.stream.Stream;
import org.hoohoot.bridge.adapter.out.FakeHttpServer;
import org.hoohoot.bridge.domain.LidarrFixtures;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.junit.jupiter.api.Test;

@QuarkusTest
class ReviewFocusTest extends RouteTest {

    private static PlaylistSession requested() {
        return LidarrFixtures.session(List.of(LidarrFixtures.group("a", LidarrFixtures.candidate("rg-1"))), List.of(), 1);
    }

    private Api other() {
        return api.as("uid-2", "other");
    }

    @Test
    void neverGivesOneUserThePlaylistsSessionOrSpotifyTokenOfAnother() {
        try (SpotifyFake spotify = new SpotifyFake(world)) {
            seed(requested());
            expect(200, api.get("/api/session"));
            String nonce = begin(api);
            List<String> before = rows();

            assertEquals("/spotify-failed", callback(other(), nonce, spotify.grant()).header("Location"));
            assertEquals("/", callback(api, nonce, spotify.grant()).header("Location"));

            assertTrue(other().get("/api/session").body().isNull());
            assertTrue(other().get("/api/bridges").body().isEmpty());
            JsonNode status = other().get("/api/status").body();
            assertFalse(status.path("spotifyConnected").asBoolean(true));
            assertFalse(status.path("hasSession").asBoolean(true));
            Api.Reply playlists = expect(409, other().get("/api/playlists"));
            assertEquals("Not authenticated with Spotify", playlists.body().path("error").asText());
            expect(409, other().with("X-Playlist-Id", "pl").get("/api/session"));
            expect(400, other().post("/api/bridges/open", Map.of("playlistId", "pl")));
            expect(400, other().post("/api/bridges/remove", Map.of("playlistId", "pl")));
            assertTrue(spotify.server.requests().isEmpty());
            assertEquals(before, rows());
            assertTrue(stores.forUser("uid-2").load().sessions().isEmpty());
        }
    }

    @Test
    void addsAnArtistOnceWhenTwoUsersConfirmItAtOnce() {
        seed("uid-1", List.of(), requested());
        seed("uid-2", List.of(), requested());
        String first = api.get("/api/confirm-summary").body().path("planId").asText();
        String second = other().get("/api/confirm-summary").body().path("planId").asText();
        Harness.Gate gate = new Harness.Gate();
        world.lidarr.hooks.put("addArtist", gate);
        CompletableFuture<Api.Reply> one = CompletableFuture.supplyAsync(
                () -> api.post("/api/confirm", Map.of("planId", first)));
        CompletableFuture<Api.Reply> two = CompletableFuture.supplyAsync(
                () -> other().post("/api/confirm", Map.of("planId", second)));
        expect(202, one.join());
        expect(202, two.join());
        gate.awaitEntry();
        pause();
        assertEquals(1, world.lidarr.written("addArtist").size());
        gate.release();
        idle(api);
        idle(other());

        assertEquals(1, world.lidarr.written("addArtist").size());
    }

    @Test
    void resumesAfterARestartWithoutSendingAnUnknownSearchAgain() {
        world.lidarr.artists.add(LidarrFixtures.artist(1, "ar-1"));
        world.lidarr.albums.add(LidarrFixtures.album(11, 1, "rg-1"));
        seed(requested());
        String planId = api.get("/api/confirm-summary").body().path("planId").asText();
        Harness.Gate gate = new Harness.Gate();
        world.lidarr.hooks.put("searchAlbums", gate);
        expect(202, api.post("/api/confirm", Map.of("planId", planId)));
        gate.awaitEntry();
        BridgeService interrupted = accounts.of(new User("uid-1", "listener")).current("listener").bridge();

        restart();

        JsonNode request = api.get("/api/session").body().path("requestedAlbums").path(0);
        assertEquals("search_unknown", request.path("status").asText());
        assertEquals("done", request.path("step").asText());
        expect(202, api.post("/api/resume"));
        idle(api);
        assertEquals(1, world.lidarr.written("searchAlbums").size());
        gate.release();
        interrupted.waitForRun();
    }

    @Test
    void asksToConnectSpotifyWhenTheTokenIsRefused() {
        try (SpotifyFake spotify = new SpotifyFake(world)) {
            expect(302, spotify.logIn(api));
            spotify.server.answer(request -> FakeHttpServer.Reply.status(401));

            Api.Reply refused = expect(409, api.get("/api/playlists"));

            assertEquals("Spotify login expired. Connect Spotify again.", refused.body().path("error").asText());
            assertFalse(api.get("/api/status").body().path("spotifyConnected").asBoolean(true));
            expect(409, api.post("/api/import", importOf("pl", "List")));
        }
    }

    @Test
    void asksToConnectSpotifyWhenTheTokenHasRunOut() {
        try (SpotifyFake spotify = new SpotifyFake(world)) {
            expect(302, spotify.logIn(api));
            spotify.advance(Duration.ofHours(2));

            assertFalse(api.get("/api/status").body().path("spotifyConnected").asBoolean(true));
            Api.Reply expired = expect(409, api.post("/api/import", importOf("pl", "List")));

            assertEquals("Spotify login expired. Connect Spotify again.", expired.body().path("error").asText());
            assertTrue(spotify.server.requests().isEmpty());
        }
    }

    @Test
    void passesOnASpotifyRefusalOfOnePlaylist() {
        try (SpotifyFake spotify = new SpotifyFake(world)) {
            expect(302, spotify.logIn(api));
            spotify.server.answer(request -> FakeHttpServer.Reply.status(403));

            expect(403, api.post("/api/import", importOf("pl", "List")));
            expect(500, api.get("/api/playlists"));
        }
    }

    @Test
    void neverWritesAnAccessTokenToAFileALogOrTheDatabase() {
        List<String> logged = new CopyOnWriteArrayList<>();
        Handler capture = capture(logged);
        Logger root = Logger.getLogger("");
        root.addHandler(capture);
        try {
            Logger.getLogger("org.hoohoot.bridge").warning("capture-marker");
            seed(requested());
            JsonNode created = createToken(api, "Cadence").body();
            String token = created.path("token").asText();
            Api client = tokenClient(token);
            expect(200, client.get("/api/session"));
            expect(403, client.get("/api/settings"));
            expect(403, client.with("Host", "evil.example").get("/api/session"));
            expect(401, tokenClient(token + "x").get("/api/session"));
            expect(400, client.post("/api/import", "{not json"));
            refuseSaves();
            expect(500, client.post("/api/skip-album", Map.of("groupId", "a", "skipped", true)));
            allowSaves();
            sql("ALTER TABLE api_token RENAME TO api_token_away");
            try {
                expect(500, client.get("/api/session"));
            } finally {
                sql("ALTER TABLE api_token_away RENAME TO api_token");
            }
            assertFalse(rows().toString().contains(token));
            expect(200, client.delete("/api/tokens/current"));
            expect(401, client.get("/api/session"));

            assertTrue(logged.stream().anyMatch(line -> line.contains("capture-marker")));
            assertFalse(logged.stream().anyMatch(line -> line.contains(token)));
            assertEquals(List.of(), filesContaining(token));
        } finally {
            root.removeHandler(capture);
        }
    }

    private static Handler capture(List<String> logged) {
        return new Handler() {
            @Override
            public void publish(LogRecord record) {
                StringBuilder text = new StringBuilder(new SimpleFormatter().formatMessage(record));
                for (Throwable cause = record.getThrown(); cause != null; cause = cause.getCause()) {
                    text.append(' ').append(cause);
                }
                logged.add(text.toString());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
    }

    @Test
    void neverWritesATokenToAFileALogOrTheDatabase() {
        List<String> logged = new CopyOnWriteArrayList<>();
        Handler capture = capture(logged);
        Logger root = Logger.getLogger("");
        root.addHandler(capture);
        try (SpotifyFake spotify = new SpotifyFake(world)) {
            Logger.getLogger("org.hoohoot.bridge").warning("capture-marker");
            seed(requested());
            callback(api, "wrong", spotify.grant());
            expect(302, spotify.logIn(api));
            expect(200, api.get("/api/playlists"));
            expect(200, api.post("/api/import", importOf("other", "Other")));
            refuseSaves();
            expect(500, api.post("/api/import", importOf("third", "Third")));
            allowSaves();
            spotify.server.answer(request -> FakeHttpServer.Reply.status(500));
            expect(500, api.get("/api/playlists"));
            spotify.server.answer(request -> FakeHttpServer.Reply.status(401));
            expect(409, api.get("/api/playlists"));

            assertTrue(logged.stream().anyMatch(line -> line.contains("capture-marker")));
            for (String token : List.of(spotify.accessToken, spotify.refreshToken)) {
                assertFalse(logged.stream().anyMatch(line -> line.contains(token)));
                assertFalse(rows().toString().contains(token));
                assertEquals(List.of(), filesContaining(token));
            }
        } finally {
            root.removeHandler(capture);
        }
    }

    private static List<Path> filesContaining(String token) {
        try (Stream<Path> files = Files.walk(Path.of("").toAbsolutePath())) {
            return files.filter(Files::isRegularFile)
                    .filter(file -> !isPrivate(file.getFileName().toString()))
                    .filter(file -> contains(file, token))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean isPrivate(String name) {
        return name.equals(".env") || name.equals("config.json") || name.startsWith("progress.json");
    }

    private static boolean contains(Path file, String token) {
        try {
            return new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).contains(token);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void pause() {
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
