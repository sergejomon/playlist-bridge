package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.application.Harness.refused;
import static org.hoohoot.bridge.domain.Fixtures.song;
import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.hoohoot.bridge.domain.LidarrFixtures.candidate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.hoohoot.bridge.domain.AlbumGroup;
import org.hoohoot.bridge.domain.NavidromeSong;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.hoohoot.bridge.domain.SpotifyTrack;
import org.hoohoot.bridge.domain.TrackMatch;
import org.junit.jupiter.api.Test;

class MatchDecisionsTest {

    private static final List<SpotifyTrack> TRACKS = List.of(
            track().id("doubt-1").name("Alpha").albumId("shared").build(),
            track().id("missing").name("Beta").albumId("shared").build(),
            track().id("doubt-2").name("Gamma").albumId("own").album("Own").build(),
            track().id("sure").name("Delta").albumId("sure").build());

    private static final List<NavidromeSong> SONGS = List.of(
            song().id("n-alpha").title("Alpha").duration(300).build(),
            song().id("n-gamma").title("Gamma").duration(300).build(),
            song().id("n-delta").title("Delta").build());

    private static Harness imported() {
        Harness h = new Harness();
        h.spotify.tracks = id -> new SpotifyPlaylistTracks(TRACKS, 2);
        h.navidrome.search = query -> SONGS;
        h.bridge.importAndMatch("pl", "List");
        return h;
    }

    private static List<String> layout(Harness h) {
        return h.session().albumGroups().stream()
                .map(g -> g.spotifyAlbumId() + " " + g.tracks().stream().map(TrackMatch::position).toList())
                .toList();
    }

    @Test
    void keepsTheSkippedCountInTheSessionAndLeavesUndecidedMatchesOutOfGroups() {
        Harness h = imported();

        assertEquals(2, h.session().skippedCount());
        assertEquals(List.of("shared [1]"), layout(h));
    }

    @Test
    void addsARejectedMatchToGroupsAndRemovesItWhenAcceptedAgain() {
        Harness h = imported();
        h.musicbrainz.releaseGroups = (artist, album) -> List.of(candidate("mb-1"));
        h.bridge.searchAlbumCandidates("shared");
        h.bridge.selectCandidate("shared", "mb-1");
        h.bridge.skipAlbumGroup("shared", true);

        h.bridge.acceptDoubtfulMatch(0, false);
        h.bridge.acceptDoubtfulMatch(2, false);

        assertEquals(List.of("shared [0, 1]", "own [2]"), layout(h));

        h.bridge.acceptDoubtfulMatch(0, true);
        h.bridge.acceptDoubtfulMatch(2, true);

        assertEquals(List.of("shared [1]"), layout(h));
        AlbumGroup kept = h.session().albumGroups().getFirst();
        assertEquals("mb-1", kept.selectedCandidateId());
        assertTrue(kept.skipped());
        assertEquals("mb-1", kept.candidates().getFirst().musicbrainzId());
    }

    @Test
    void worksOnGroupsReloadedFromSavedProgress() {
        Harness h = imported();
        h.bridge.acceptDoubtfulMatch(0, false);
        Harness restarted = new Harness(h.store.sessions.get("pl"));

        restarted.bridge.acceptDoubtfulMatch(0, true);

        assertEquals(List.of("shared [1]"), layout(restarted));
    }

    @Test
    void refusesADecisionOnAMatchThatIsNotDoubtful() {
        Harness h = imported();

        for (int position : new int[] {3, 1}) {
            assertTrue(refused(400, () -> h.bridge.acceptDoubtfulMatch(position, false)).getMessage()
                    .contains("Only a doubtful match"));
        }
        refused(400, () -> h.bridge.acceptDoubtfulMatch(99, false));
    }

    @Test
    void savesTheDecision() {
        Harness h = imported();

        h.bridge.acceptDoubtfulMatch(0, false);

        assertEquals(false, h.store.sessions.get("pl").matches().getFirst().userAccepted());
        assertEquals(2, h.store.sessions.get("pl").skippedCount());
    }

    @Test
    void putsOnlyCertainAndAcceptedMatchesInAPlaylist() {
        Harness h = imported();

        h.sync();
        h.bridge.acceptDoubtfulMatch(0, true);
        h.bridge.acceptDoubtfulMatch(2, false);
        h.sync();

        assertEquals(List.of("create [n-delta]", "replace [n-alpha, n-delta]"),
                h.navidrome.writes.stream().map(write -> write.method() + " " + write.songIds()).toList());
        assertTrue(h.bridge.buildConfirmSummary().albums().stream()
                .anyMatch(album -> album.reason() != null && album.reason().contains("Album choice is required")));
    }

    @Test
    void keepsADecisionAfterARematchOnlyForTheSameSong() {
        Harness h = imported();
        h.bridge.acceptDoubtfulMatch(0, true);
        h.bridge.acceptDoubtfulMatch(2, false);
        h.navidrome.search = query -> List.of(
                song().id("n-alpha-new").title("Alpha").duration(300).build(), SONGS.get(1), SONGS.get(2));

        h.bridge.previewSync();

        List<TrackMatch> matches = h.session().matches();
        assertNull(matches.get(0).userAccepted());
        assertEquals(false, matches.get(2).userAccepted());
        assertEquals(List.of("shared [1]", "own [2]"), layout(h));
    }

    @Test
    void failsTheImportAndKeepsTheOldSessionWhenASearchFails() {
        Harness h = imported();
        h.navidrome.search = query -> {
            throw new IllegalStateException("Navidrome search3: 500");
        };

        assertThrows(IllegalStateException.class, () -> h.bridge.importAndMatch("pl", "Second"));

        assertEquals("List", h.session().spotifyPlaylistName());
    }
}
