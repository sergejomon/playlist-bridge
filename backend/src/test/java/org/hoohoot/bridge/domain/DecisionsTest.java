package org.hoohoot.bridge.domain;

import static org.hoohoot.bridge.domain.Fixtures.song;
import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class DecisionsTest {

    private static final List<SpotifyTrack> TRACKS = List.of(
            track().id("doubt-1").name("Alpha").albumId("shared").build(),
            track().id("missing").name("Beta").albumId("shared").build(),
            track().id("doubt-2").name("Gamma").albumId("own").album("Own").build(),
            track().id("sure").name("Delta").albumId("sure").build());

    private static final NavidromeSong ALPHA = song().id("n-alpha").title("Alpha").duration(300).build();
    private static final NavidromeSong GAMMA = song().id("n-gamma").title("Gamma").duration(300).build();
    private static final NavidromeSong DELTA = song().id("n-delta").title("Delta").build();

    private record State(List<TrackMatch> matches, List<AlbumGroup> groups) {

        State decide(int position, boolean accepted) {
            List<TrackMatch> decided = Decisions.decide(matches, position, accepted);
            return new State(decided, AlbumGroups.build(decided, groups));
        }

        List<String> layout() {
            return groups.stream()
                    .map(g -> g.spotifyAlbumId() + " " + g.tracks().stream().map(TrackMatch::position).toList())
                    .toList();
        }
    }

    private static State imported() {
        List<TrackMatch> matches = Matching.matchTracks(TRACKS, Fixtures.library(ALPHA, GAMMA, DELTA));
        return new State(matches, AlbumGroups.build(matches, List.of()));
    }

    @Test
    void leavesUndecidedMatchesOutOfGroups() {
        assertEquals(List.of("shared [1]"), imported().layout());
    }

    @Test
    void addsARejectedMatchToGroupsAndRemovesItWhenAcceptedAgain() {
        State state = imported();
        AlbumGroup shared = state.groups().getFirst();
        AlbumCandidate candidate = new AlbumCandidate("mb-1", "A", "B", null, null, null, null, null, List.of(), null);
        state = new State(state.matches(), List.of(new AlbumGroup(shared.spotifyAlbumId(), shared.albumName(),
                shared.artistName(), shared.tracks(), List.of(candidate), "mb-1", true, null)));

        state = state.decide(0, false).decide(2, false);

        assertEquals(List.of("shared [0, 1]", "own [2]"), state.layout());

        state = state.decide(0, true).decide(2, true);

        assertEquals(List.of("shared [1]"), state.layout());
        AlbumGroup kept = state.groups().getFirst();
        assertEquals("mb-1", kept.selectedCandidateId());
        assertTrue(kept.skipped());
        assertEquals(List.of(candidate), kept.candidates());
    }

    @Test
    void worksOnGroupsReloadedFromSavedProgress() throws JsonProcessingException {
        State state = imported().decide(0, false);
        ObjectMapper mapper = new ObjectMapper();
        PlaylistSession saved = mapper.readValue(mapper.writeValueAsString(new PlaylistSession("pl", "List", TRACKS, 2,
                state.matches(), state.groups(), List.of(), null, null, null, null, null, null)), PlaylistSession.class);

        State reloaded = new State(saved.matches(), saved.albumGroups()).decide(0, true);

        assertEquals(List.of("shared [1]"), reloaded.layout());
    }

    @Test
    void refusesADecisionOnAMatchThatIsNotDoubtful() {
        State state = imported();

        for (int position : new int[] {3, 1}) {
            IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                    () -> state.decide(position, false));
            assertTrue(refused.getMessage().contains("Only a doubtful match"));
        }
    }

    @Test
    void keepsADecisionAfterARematchOnlyForTheSameSong() {
        State state = imported().decide(0, true).decide(2, false);
        NavidromeSong renewed = song().id("n-alpha-new").title("Alpha").duration(300).build();

        List<TrackMatch> fresh = Decisions.keep(
                Matching.matchTracks(TRACKS, Fixtures.library(renewed, GAMMA, DELTA)), state.matches());

        assertNull(fresh.get(0).userAccepted());
        assertEquals(false, fresh.get(2).userAccepted());
        assertEquals(List.of("shared [1]", "own [2]"), new State(fresh, AlbumGroups.build(fresh, state.groups())).layout());
    }
}
