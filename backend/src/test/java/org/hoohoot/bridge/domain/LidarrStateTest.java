package org.hoohoot.bridge.domain;

import static org.hoohoot.bridge.domain.LidarrFixtures.queueItem;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LidarrStateTest {

    @ParameterizedTest
    @CsvSource({
            "downloading, ok, DOWNLOADING",
            "importing, , IMPORTING",
            "importPending, , IMPORTING",
            "importBlocked, , NEEDS_ATTENTION",
            "importFailed, , NEEDS_ATTENTION",
            "downloadFailed, , NEEDS_ATTENTION",
            ", warning, NEEDS_ATTENTION",
            ", error, NEEDS_ATTENTION",
    })
    void mapsTheQueueItem(String state, String status, AlbumRequestStatus expected) {
        LidarrState.QueueOutcome outcome = LidarrState
                .queueOutcome(List.of(queueItem(11, state, status, "bad")), 11)
                .orElseThrow();

        assertEquals(expected, outcome.status());
        if (expected == AlbumRequestStatus.NEEDS_ATTENTION) {
            assertEquals("bad; file; why", outcome.message());
        }
    }
}
