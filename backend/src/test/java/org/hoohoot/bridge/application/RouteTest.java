package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.Arc;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.net.URI;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.stream.StreamSupport;
import javax.sql.DataSource;
import org.hoohoot.bridge.domain.PlaylistLink;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.ProgressStore;
import org.hoohoot.bridge.domain.ProgressStores;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

abstract class RouteTest {

    @Inject
    TestConnections connections;

    @Inject
    ProgressStores stores;

    @Inject
    DataSource database;

    @Inject
    Accounts accounts;

    @TestHTTPResource("/")
    URI base;

    World world;
    Api api;

    @BeforeEach
    void startClean() {
        allowSaves();
        sql("TRUNCATE playlist_session, active_playlist, playlist_link, api_token");
        world = connections.reset();
        restart();
        api = Api.signedIn(base);
    }

    @AfterEach
    void cleanUp() {
        allowSaves();
    }

    void restart() {
        Arc.container().instance(Accounts.class).destroy();
    }

    void sql(String statement) {
        try (Connection connection = database.getConnection(); Statement run = connection.createStatement()) {
            run.execute(statement);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    List<String> rows() {
        List<String> rows = new ArrayList<>();
        try (Connection connection = database.getConnection(); Statement run = connection.createStatement()) {
            for (String table : List.of("playlist_session", "active_playlist", "playlist_link", "api_token")) {
                try (ResultSet result = run.executeQuery(
                        "SELECT row_to_json(t)::text FROM " + table + " t ORDER BY 1")) {
                    while (result.next()) {
                        rows.add(table + " " + result.getString(1));
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return rows;
    }

    void refuseSaves() {
        sql("CREATE OR REPLACE FUNCTION refuse_write() RETURNS trigger LANGUAGE plpgsql "
                + "AS $$ BEGIN RAISE EXCEPTION 'refused'; END $$");
        sql("CREATE TRIGGER refuse BEFORE INSERT OR UPDATE ON playlist_session "
                + "FOR EACH ROW EXECUTE FUNCTION refuse_write()");
    }

    void allowSaves() {
        sql("DROP TRIGGER IF EXISTS refuse ON playlist_session");
    }

    void seed(String uid, List<PlaylistLink> links, PlaylistSession... sessions) {
        ProgressStore store = stores.forUser(uid);
        for (PlaylistSession session : sessions) {
            store.save(session, links);
            store.saveActivePlaylist(session.spotifyPlaylistId());
        }
    }

    void seed(PlaylistSession... sessions) {
        seed("uid-1", List.of(), sessions);
    }

    ProgressStore.Stored saved() {
        return stores.forUser("uid-1").load();
    }

    PlaylistSession savedSession(String id) {
        return saved().sessions().stream()
                .filter(session -> session.spotifyPlaylistId().equals(id))
                .findFirst()
                .orElseThrow();
    }

    Api tokenClient(String token) {
        return Api.anonymous(base).with("Host", "api.bridge.test").bearer(token);
    }

    static Api.Reply createToken(Api owner, String name) {
        return expect(200, owner.post("/api/tokens", Map.of("name", name)));
    }

    static Api.Reply expect(int status, Api.Reply reply) {
        assertEquals(status, reply.status(), reply.text());
        return reply;
    }

    static List<String> texts(JsonNode array, String field) {
        return StreamSupport.stream(array.spliterator(), false).map(entry -> entry.path(field).asText()).toList();
    }

    static Map<String, Object> importOf(String id, String name) {
        return Map.of("playlistId", id, "playlistName", name);
    }

    static void await(BooleanSupplier done) {
        long end = System.nanoTime() + 30_000_000_000L;
        while (!done.getAsBoolean()) {
            if (System.nanoTime() > end) {
                fail("The expected state was not reached");
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    static void idle(Api api) {
        await(() -> !api.get("/api/session").body().path("requesting").asBoolean(true));
    }

    static void searchAndSelectAll(Api api, JsonNode groups) {
        for (JsonNode group : groups) {
            String id = group.path("spotifyAlbumId").asText();
            JsonNode searched = expect(200, api.post("/api/search-albums", Map.of("groupId", id))).body();
            String choice = searched.hasNonNull("selectedCandidateId")
                    ? searched.path("selectedCandidateId").asText()
                    : searched.path("candidates").path(0).path("musicbrainzId").textValue();
            if (choice != null) {
                expect(200, api.post("/api/select-album", Map.of("groupId", id, "musicbrainzId", choice)));
            } else {
                expect(200, api.post("/api/skip-album", Map.of("groupId", id, "skipped", true)));
            }
        }
    }
}
