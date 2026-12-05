package org.hoohoot.bridge.adapter.out.navidrome;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.junit.QuarkusTest;
import java.util.List;
import org.hoohoot.bridge.adapter.out.FakeHttpServer;
import org.hoohoot.bridge.domain.NavidromeException;
import org.hoohoot.bridge.domain.NavidromePlaylistContent;
import org.hoohoot.bridge.domain.NavidromeSong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
class NavidromeSubsonicClientTest {

    private FakeHttpServer server;
    private NavidromeSubsonicClient client;

    @BeforeEach
    void start() {
        server = new FakeHttpServer();
        server.answer(new FakeNavidromeServer()::answer);
        client = new NavidromeSubsonicClient(server.url(), "x-test-user", "testuser");
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private static List<String> ids(NavidromePlaylistContent playlist) {
        return playlist.songs().stream().map(NavidromeSong::id).toList();
    }

    @Test
    void pingsSuccessfully() {
        assertTrue(client.testConnection());
    }

    @Test
    void searchesForSongs() {
        List<NavidromeSong> results = client.search("Queen", 50);

        assertEquals("Bohemian Rhapsody", results.getFirst().title());
        assertEquals("Queen", results.getFirst().artist());
    }

    @Test
    void returnsTheIsrcWhenAvailable() {
        assertEquals("GBUM71029604", client.search("Bohemian", 50).getFirst().isrc());
    }

    @Test
    void getsAlbumSongs() {
        List<NavidromeSong> songs = client.getAlbumSongs("nd-a1");

        assertEquals("A Night at the Opera", songs.getFirst().album());
    }

    @Test
    void createsAPlaylist() {
        NavidromePlaylistContent created = client.createPlaylist("Test Playlist", List.of("nd-s2", "nd-s1", "nd-s2"));

        assertFalse(created.id().isEmpty());
        assertEquals(List.of("nd-s2", "nd-s1", "nd-s2"), ids(created));
        assertTrue(client.getPlaylists().stream()
                .anyMatch(p -> p.name().equals("Test Playlist") && p.owner().equals("testuser")));
    }

    @Test
    void updatesAnExistingPlaylistInPlace() {
        NavidromePlaylistContent created = client.createPlaylist("Update Test", List.of("nd-s1"));
        int count = client.getPlaylists().size();

        NavidromePlaylistContent updated =
                client.replacePlaylistSongs(created.id(), List.of("nd-s3", "nd-s1", "nd-s2"));

        assertEquals(created.id(), updated.id());
        assertEquals(List.of("nd-s3", "nd-s1", "nd-s2"), ids(client.getPlaylist(created.id())));
        assertEquals(count, client.getPlaylists().size());
    }

    @Test
    void listsPlaylists() {
        client.createPlaylist("Listed", List.of("nd-s1"));

        assertEquals(1, client.getPlaylists().size());
    }

    @Test
    void reportsAMissingPlaylistAsNotFound() {
        NavidromeException error = assertThrows(NavidromeException.class, () -> client.getPlaylist("nope"));

        assertTrue(error.notFound());
        assertEquals(NavidromeException.Kind.NOT_APPLIED, error.kind());
    }
}
