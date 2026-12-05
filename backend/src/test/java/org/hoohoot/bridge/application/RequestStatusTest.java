package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.domain.LidarrFixtures.album;
import static org.hoohoot.bridge.domain.LidarrFixtures.artist;
import static org.hoohoot.bridge.domain.LidarrFixtures.candidate;
import static org.hoohoot.bridge.domain.LidarrFixtures.group;
import static org.hoohoot.bridge.domain.LidarrFixtures.queueItem;
import static org.hoohoot.bridge.domain.LidarrFixtures.session;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.AlbumRequestStatus;
import org.hoohoot.bridge.domain.LidarrException.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class RequestStatusTest {

    private static Harness searched() {
        FakeLidarr lidarr = new FakeLidarr();
        lidarr.artists.add(artist(1, "ar-1"));
        lidarr.albums.add(album(11, 1, "rg-1"));
        Harness h = new Harness(lidarr, session(List.of(group("a", candidate("rg-1")))));
        h.confirm();
        lidarr.writes.clear();
        return h;
    }

    private static AlbumRequest poll(Harness h) {
        return h.bridge.pollAlbumStatus().getFirst();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
        "downloading,ok,DOWNLOADING",
        "importing,-,IMPORTING",
        "importPending,-,IMPORTING",
        "importBlocked,-,NEEDS_ATTENTION",
        "importFailed,-,NEEDS_ATTENTION",
        "downloadFailed,-,NEEDS_ATTENTION",
        "-,warning,NEEDS_ATTENTION",
        "-,error,NEEDS_ATTENTION"})
    void mapsTheQueueItem(String state, String status, AlbumRequestStatus expected) {
        Harness h = searched();
        h.lidarr.queue.add(queueItem(11, state, status, "bad"));

        AlbumRequest request = poll(h);

        assertEquals(expected, request.status());
        if (expected == AlbumRequestStatus.NEEDS_ATTENTION) {
            assertEquals("bad; file; why", request.message());
        }
        assertEquals(List.of(), h.lidarr.writes);
    }

    @Test
    void letsCompleteFilesWinOverTheQueue() {
        Harness h = searched();
        h.lidarr.files(0, 10);
        h.lidarr.queue.add(queueItem(11, null, "error", null));

        assertEquals(AlbumRequestStatus.COMPLETED, poll(h).status());
    }

    @ParameterizedTest
    @CsvSource({"queued,SEARCHING", "started,SEARCHING", "failed,FAILED", "aborted,FAILED", "cancelled,FAILED",
            "orphaned,FAILED"})
    void mapsTheCommandStatus(String command, AlbumRequestStatus expected) {
        Harness h = searched();
        h.lidarr.commandStatus(command);

        assertEquals(expected, poll(h).status());
    }

    @Test
    void reportsNotFoundOnlyTwoMinutesAfterACompletedCommand() {
        Harness h = searched();
        h.lidarr.commandStatus("completed");

        assertEquals(AlbumRequestStatus.SEARCHING, poll(h).status());
        h.clock.advance(Duration.ofSeconds(119));
        assertEquals(AlbumRequestStatus.SEARCHING, poll(h).status());
        h.clock.advance(Duration.ofSeconds(1));
        assertEquals(AlbumRequestStatus.NOT_FOUND, poll(h).status());
        assertEquals(List.of(), h.lidarr.writes);

        h.retry("rg-1");
        assertEquals(1, h.lidarr.written("searchAlbums").size());
    }

    @Test
    void marksAVanishedDownloadAsNeedingAttention() {
        Harness h = searched();
        h.lidarr.queue.add(queueItem(11));
        poll(h);
        h.lidarr.queue.clear();
        h.lidarr.commandStatus("completed");
        h.lidarr.files(0, 3);

        AlbumRequest request = poll(h);

        assertEquals(AlbumRequestStatus.NEEDS_ATTENTION, request.status());
        assertEquals(3, request.trackFileCount());
        assertEquals(10, request.totalTrackCount());
        h.lidarr.files(0, 10);
        assertEquals(AlbumRequestStatus.COMPLETED, poll(h).status());
    }

    @ParameterizedTest
    @ValueSource(strings = {"getQueue", "getAlbum", "getCommand"})
    void keepsTheLastStatusWhenAReadFails(String method) {
        Harness h = searched();
        h.lidarr.commandStatus("completed");
        poll(h);
        h.clock.advance(Duration.ofMinutes(10));
        h.lidarr.fail(method, Kind.UNKNOWN);

        AlbumRequest request = poll(h);

        assertEquals(AlbumRequestStatus.SEARCHING, request.status());
        assertTrue(request.readError().contains(method));
        h.lidarr.recover();
        assertNull(poll(h).readError());
    }
}
