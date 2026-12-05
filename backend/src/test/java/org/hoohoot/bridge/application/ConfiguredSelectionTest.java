package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.domain.LidarrFixtures.candidate;
import static org.hoohoot.bridge.domain.LidarrFixtures.group;
import static org.hoohoot.bridge.domain.LidarrFixtures.session;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import org.hoohoot.bridge.domain.ConfirmSummary;
import org.hoohoot.bridge.domain.LidarrSelection;
import org.hoohoot.bridge.domain.PlanAction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ConfiguredSelectionTest {

    private static Harness configured(String metadataProfile) {
        return new Harness(new FakeLidarr(), new ReentrantLock(),
                new MemoryStore(session(List.of(group("a", candidate("rg-1"))))), new ArtistAdds(),
                new LidarrSelection("Music", "Lossless", metadataProfile)::narrow);
    }

    @ParameterizedTest
    @CsvSource({"Own, BLOCKED", "Chosen, ADD_ARTIST_AND_SEARCH"})
    void plansOnlyWithTheOptionsSelectedOnTheServer(String metadataProfile, PlanAction action) {
        ConfirmSummary summary = configured(metadataProfile).bridge.buildConfirmSummary();

        assertEquals(action, summary.albums().getFirst().action());
        assertEquals(action == PlanAction.BLOCKED ? 0 : 1, summary.artistsToAdd().size());
    }

    @Test
    void refusesToConfirmWithAStaleSavedOption() {
        Harness h = configured("Own");
        ConfirmSummary summary = h.bridge.buildConfirmSummary();

        PlanConflictException refused = assertThrows(PlanConflictException.class,
                () -> h.bridge.confirm(summary.planId(), Harness.NONE));

        assertEquals("Select existing Lidarr options before adding this artist",
                refused.summary().albums().getFirst().reason());
        assertEquals(List.of(), h.lidarr.writes);
    }
}
