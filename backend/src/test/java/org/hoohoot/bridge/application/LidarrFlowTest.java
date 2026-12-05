package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.application.Harness.refused;
import static org.hoohoot.bridge.domain.Fixtures.song;
import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.hoohoot.bridge.domain.LidarrFixtures.album;
import static org.hoohoot.bridge.domain.LidarrFixtures.artist;
import static org.hoohoot.bridge.domain.LidarrFixtures.candidate;
import static org.hoohoot.bridge.domain.LidarrFixtures.group;
import static org.hoohoot.bridge.domain.LidarrFixtures.queueItem;
import static org.hoohoot.bridge.domain.LidarrFixtures.session;
import static org.hoohoot.bridge.domain.LidarrFixtures.withArtist;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.hoohoot.bridge.domain.AlbumGroup;
import org.hoohoot.bridge.domain.LidarrRootFolder;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.hoohoot.bridge.domain.SpotifyTrack;
import org.junit.jupiter.api.Test;

class LidarrFlowTest {

    private static PlaylistSession shared() {
        return session(List.of(group("a", candidate("rg-1", null, "Nujabes / fat jon", "Album", null))));
    }

    private static FakeLidarr known(String artistMbId) {
        FakeLidarr lidarr = new FakeLidarr();
        lidarr.lookups.put("rg-1", withArtist(album(0, 0, "rg-1"), artist(0, artistMbId, "Nujabes", true)));
        return lidarr;
    }

    @Test
    void requestsTheAlbumUnderTheArtistLidarrNames() {
        FakeLidarr lidarr = known("ar-1");
        Harness h = new Harness(lidarr, shared());

        h.confirm();

        assertEquals(1, lidarr.written("addArtist").size());
        assertEquals(1, lidarr.written("searchAlbums").size());
        assertEquals("rg-1", h.requests().getFirst().musicbrainzId());
        assertEquals("ar-1", h.requests().getFirst().artistMbId());
    }

    @Test
    void usesTheArtistThatIsAlreadyInLidarr() {
        FakeLidarr lidarr = known("ar-1");
        lidarr.artists.add(artist(1, "ar-1"));
        lidarr.albums.add(album(11, 1, "rg-1"));
        Harness h = new Harness(lidarr, shared());

        h.confirm();

        assertEquals(List.of(), lidarr.written("addArtist"));
        assertEquals(List.of(new FakeLidarr.Search(List.of(11))), lidarr.written("searchAlbums"));
    }

    @Test
    void refusesTheConfirmWhenLidarrNamesAnotherArtistThanInTheSummary() {
        FakeLidarr lidarr = known("ar-1");
        Harness h = new Harness(lidarr, shared());
        String planId = h.planId();
        lidarr.lookups.put("rg-1", withArtist(album(0, 0, "rg-1"), artist(0, "ar-2")));

        refused(409, () -> h.bridge.confirm(planId, Harness.NONE));

        assertEquals(List.of(), lidarr.writes);
    }

    @Test
    void checksLidarrOptionsBeforeSavingThem() {
        FakeLidarr lidarr = new FakeLidarr();
        Harness h = new Harness(lidarr, session(List.of()));

        assertTrue(refused(400, () -> h.bridge.setLidarrOptions(9, 2, 3)).getMessage().contains("Unknown root folder"));
        assertTrue(refused(400, () -> h.bridge.setLidarrOptions(1, 9, 3)).getMessage()
                .contains("Unknown quality profile"));
        assertTrue(refused(400, () -> h.bridge.setLidarrOptions(1, 2, 9)).getMessage()
                .contains("Unknown metadata profile"));
        lidarr.rootFolders.set(0, new LidarrRootFolder(1, "Music", "/music/", false, null));
        assertTrue(refused(400, () -> h.bridge.setLidarrOptions(1, 2, 1)).getMessage().contains("not accessible"));
        assertEquals(3, h.session().lidarrMetadataProfileId());
        assertEquals(List.of(), lidarr.writes);
        lidarr.rootFolders.set(0, new LidarrRootFolder(1, "Music", "/music/", true, null));

        h.bridge.setLidarrOptions(1, 2, 1);

        assertEquals(1, h.store.sessions.get("pl").lidarrMetadataProfileId());
    }

    private static FakeLidarr library() {
        FakeLidarr lidarr = new FakeLidarr();
        lidarr.artists.add(artist(1, "ar-1"));
        lidarr.albums.add(album(11, 1, "full", 10));
        lidarr.albums.add(album(14, 1, "busy"));
        lidarr.albums.add(album(13, 1, "none"));
        lidarr.queue.add(queueItem(14));
        return lidarr;
    }

    @Test
    void waitsForNavidromeAfterACheckFindsDownloads() {
        Harness h = new Harness(library(),
                session(List.of(group("full", candidate("full")), group("busy", candidate("busy")))));
        assertFalse(h.bridge.isAwaitingNavidrome());

        h.bridge.checkLidarr();

        assertTrue(h.bridge.isAwaitingNavidrome());
        assertEquals(List.of("full", "busy"), h.store.sessions.get("pl").awaitingGroupIds());
        assertEquals(List.of(), h.lidarr.writes);
    }

    @Test
    void doesNotWaitForNavidromeWhenNothingIsOnItsWay() {
        Harness h = new Harness(library(), session(List.of(group("none", candidate("none")))));

        h.bridge.checkLidarr();

        assertFalse(h.bridge.isAwaitingNavidrome());
    }

    @Test
    void findsNewSongsAndKeepsMatchesPositionsAndAlbumChoices() {
        List<String> names = Arrays.asList("Alpha", "Beta", "Gamma");
        List<SpotifyTrack> tracks = IntStream.range(0, 3)
                .mapToObj(i -> track().id("t" + i).name(names.get(i)).albumId("al-" + i).build())
                .toList();
        Harness h = new Harness();
        h.spotify.tracks = id -> new SpotifyPlaylistTracks(tracks, 0);
        h.navidrome.songs.clear();
        h.navidrome.songs.add(song().id("n-beta").title("Beta").build());
        h.bridge.importAndMatch("pl", "List");
        h.bridge.skipAlbumGroup("al-2", true);
        h.navidrome.songs.add(song().id("n-alpha").title("Alpha").build());

        assertEquals(1, h.bridge.rematchMissing());

        List<String> matched = new ArrayList<>();
        h.session().matches().forEach(m -> matched.add(
                m.position() + " " + (m.navidromeMatch() == null ? "-" : m.navidromeMatch().id())));
        assertEquals(List.of("0 n-alpha", "1 n-beta", "2 -"), matched);
        assertEquals(List.of("al-2 true"), h.session().albumGroups().stream()
                .map((AlbumGroup g) -> g.spotifyAlbumId() + " " + g.skipped())
                .toList());
    }
}
