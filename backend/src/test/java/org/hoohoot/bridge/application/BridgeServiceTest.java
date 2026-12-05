package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.domain.Fixtures.song;
import static org.hoohoot.bridge.domain.LidarrFixtures.candidate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.hoohoot.bridge.domain.AlbumGroup;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.SyncResult;
import org.hoohoot.bridge.domain.TrackMatch;
import org.junit.jupiter.api.Test;

class BridgeServiceTest {

    private static Harness imported() {
        Harness h = new Harness();
        h.musicbrainz.releaseGroups = (artist, album) -> List.of(candidate("rg-" + album));
        h.bridge.importAndMatch("demo-pl-1", "Road Trip Vibes");
        return h;
    }

    private static void select(Harness h, AlbumGroup group) {
        AlbumGroup searched = h.bridge.searchAlbumCandidates(group.spotifyAlbumId());
        h.bridge.selectCandidate(group.spotifyAlbumId(), searched.candidates().getFirst().musicbrainzId());
    }

    @Test
    void listsPlaylistsFromTheSpotifyAdapter() {
        assertEquals("Road Trip Vibes", new Harness().bridge.listPlaylists().getFirst().name());
    }

    @Test
    void importsAndMatchesAPlaylist() {
        PlaylistSession session = imported().session();

        assertEquals(session.tracks().size(), session.matches().size());
        assertEquals(2, session.matches().stream().filter(m -> m.confidence() != TrackMatch.Confidence.NONE).count());
        assertEquals(2, session.albumGroups().size());
    }

    @Test
    void groupsUnmatchedTracksByAlbum() {
        for (AlbumGroup group : imported().session().albumGroups()) {
            assertFalse(group.albumName().isEmpty());
            assertFalse(group.artistName().isEmpty());
            assertFalse(group.tracks().isEmpty());
        }
    }

    @Test
    void searchesAlbumCandidates() {
        Harness h = imported();

        h.bridge.searchAlbumCandidates("sa-2");

        assertEquals(1, h.session().albumGroups().getFirst().candidates().size());
    }

    @Test
    void selectsAnAlbumCandidate() {
        Harness h = imported();

        select(h, h.session().albumGroups().getFirst());

        assertEquals("rg-Led Zeppelin IV", h.session().albumGroups().getFirst().selectedCandidateId());
        assertEquals("rg-Led Zeppelin IV",
                h.store.sessions.get("demo-pl-1").albumGroups().getFirst().selectedCandidateId());
    }

    @Test
    void rejectsConfirmWhenAlbumGroupsHaveNoSelection() {
        Harness h = imported();

        BridgeException error = Harness.refused(409, () -> h.bridge.confirm(h.planId(), Harness.NONE));

        assertTrue(error.getMessage().contains("Album choice is required"));
    }

    @Test
    void rejectsConfirmWhenOnlySomeAlbumGroupsAreSelected() {
        Harness h = imported();
        select(h, h.session().albumGroups().getFirst());

        BridgeException error = Harness.refused(409, () -> h.bridge.confirm(h.planId(), Harness.NONE));

        assertTrue(error.getMessage().contains("Album choice is required"));
    }

    @Test
    void writesNothingToLidarrDuringImportSearchOrSelect() {
        Harness h = imported();

        h.session().albumGroups().forEach(group -> select(h, group));

        assertEquals(List.of(), h.lidarr.writes);
    }

    @Test
    void rematchesAndSyncsToNavidrome() {
        SyncResult result = imported().sync();

        assertEquals("Road Trip Vibes", result.playlistName());
        assertEquals(4, result.totalTracks());
        assertEquals(2, result.matchedTracks());
        assertEquals("pl-1", result.playlistId());
    }

    @Test
    void updatesTheExistingNavidromePlaylistOnASecondSync() {
        Harness h = imported();

        assertEquals(h.sync().playlistId(), h.sync().playlistId());
    }

    @Test
    void preservesTheTrackOrderInTheNavidromeSync() {
        Harness h = imported();

        h.sync();

        List<String> matched = h.session().matches().stream()
                .filter(m -> m.confidence() != TrackMatch.Confidence.NONE)
                .map(m -> m.navidromeMatch().id())
                .toList();
        assertEquals(matched, h.navidrome.writes.getFirst().songIds());
    }

    @Test
    void reusesTheStoredPlaylistIdOnLaterSyncs() {
        Harness h = imported();
        SyncResult first = h.sync();
        h.navidrome.songs.add(song().id("ns-4").title("Comfortably Numb").artist("Pink Floyd").album("The Wall").build());

        SyncResult second = h.sync();

        assertEquals(first.playlistId(), second.playlistId());
        assertEquals(List.of("create", "replace"), h.navidrome.writes.stream().map(FakeServices.Write::method).toList());
        assertEquals(first.playlistId(), h.navidrome.writes.getLast().target());
    }

    @Test
    void neverDeletesAndRecreatesAPlaylist() {
        Harness h = imported();
        h.sync();
        h.navidrome.songs.add(song().id("ns-4").title("Comfortably Numb").artist("Pink Floyd").album("The Wall").build());

        h.sync();

        assertEquals(List.of("pl-1"), h.navidrome.playlists.stream().map(FakeServices.StoredPlaylist::id).toList());
    }

    @Test
    void savesAMovedLegacyLinkTogetherWithItsSession() {
        PlaylistSession legacy = new PlaylistSession("pl", "List", List.of(), null, List.of(), List.of(), List.of(),
                "nav-1", null, null, null, null, null);
        Harness h = new Harness(legacy);

        h.bridge.pollAlbumStatus();

        assertEquals("nav-1", h.bridge.getPlaylistId().orElseThrow());
        assertEquals("nav-1", h.store.links.getFirst().playlistId());
        assertEquals(null, h.store.sessions.get("pl").navidromePlaylistId());
    }
}
