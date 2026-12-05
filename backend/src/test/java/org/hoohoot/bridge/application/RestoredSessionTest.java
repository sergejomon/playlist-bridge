package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.domain.Fixtures.song;
import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.hoohoot.bridge.domain.Matching;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.TrackMatch;
import org.hoohoot.bridge.domain.TrackMatch.Confidence;
import org.junit.jupiter.api.Test;

class RestoredSessionTest {

    private static TrackMatch match(int position, Confidence confidence, Boolean doubtful, Boolean accepted) {
        return new TrackMatch(position, track().build(), confidence == Confidence.NONE ? null : song().build(),
                confidence, TrackMatch.MatchMethod.TITLE_ARTIST, null, doubtful, accepted);
    }

    private static List<TrackMatch> restored(TrackMatch... matches) {
        return new Harness(new PlaylistSession("pl", "List", List.of(), null, List.of(matches), List.of(), List.of(),
                null, null, null, null, null, null)).session().matches();
    }

    @Test
    void makesALowMatchWithoutADoubtfulValueDoubtful() {
        TrackMatch result = restored(match(0, Confidence.LOW, null, null)).getFirst();

        assertTrue(result.doubtful());
        assertFalse(Matching.matchCounts(result));
    }

    @Test
    void doesNotChangeOtherMatches() {
        List<TrackMatch> result = restored(
                match(0, Confidence.HIGH, null, null),
                match(1, Confidence.EXACT, null, null),
                match(2, Confidence.LOW, false, null),
                match(3, Confidence.LOW, true, true),
                match(4, Confidence.NONE, null, null));

        assertNull(result.get(0).doubtful());
        assertNull(result.get(1).doubtful());
        assertEquals(false, result.get(2).doubtful());
        assertTrue(result.get(3).doubtful());
        assertTrue(result.get(3).userAccepted());
        assertNull(result.get(4).doubtful());
    }
}
