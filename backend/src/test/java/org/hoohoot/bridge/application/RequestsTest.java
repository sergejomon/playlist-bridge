package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.application.Harness.NONE;
import static org.hoohoot.bridge.application.Harness.refused;
import static org.hoohoot.bridge.domain.LidarrFixtures.album;
import static org.hoohoot.bridge.domain.LidarrFixtures.artist;
import static org.hoohoot.bridge.domain.LidarrFixtures.candidate;
import static org.hoohoot.bridge.domain.LidarrFixtures.group;
import static org.hoohoot.bridge.domain.LidarrFixtures.queueItem;
import static org.hoohoot.bridge.domain.LidarrFixtures.session;
import static org.hoohoot.bridge.domain.LidarrFixtures.with;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.AlbumRequestStatus;
import org.hoohoot.bridge.domain.AlbumRequestStep;
import org.hoohoot.bridge.domain.Approvals;
import org.hoohoot.bridge.domain.ConfirmSummary;
import org.hoohoot.bridge.domain.LidarrException.Kind;
import org.hoohoot.bridge.domain.LidarrNewArtist;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class RequestsTest {

    private static PlaylistSession newArtist() {
        return session(List.of(group("a", candidate("rg-1")), group("b", candidate("rg-2"))));
    }

    private static PlaylistSession single() {
        return session(List.of(group("a", candidate("rg-1"))));
    }

    private static FakeLidarr existing() {
        return existing(true, false);
    }

    private static FakeLidarr existing(boolean monitoredArtist, boolean monitoredAlbum) {
        FakeLidarr lidarr = new FakeLidarr();
        lidarr.artists.add(artist(1, "ar-1", "Name ar-1", monitoredArtist));
        lidarr.albums.add(album(11, 1, "rg-1", 0, monitoredAlbum));
        lidarr.albums.add(album(12, 1, "rg-2"));
        lidarr.albums.add(album(13, 1, "other"));
        return lidarr;
    }

    private static List<AlbumRequestStatus> statuses(Harness h) {
        return h.requests().stream().map(AlbumRequest::status).toList();
    }

    private static FakeLidarr.Monitor monitor(int id) {
        return new FakeLidarr.Monitor(List.of(id), true);
    }

    private static FakeLidarr.Search search(int id) {
        return new FakeLidarr.Search(List.of(id));
    }

    @Test
    void addsTheArtistOnceMonitorsAndSearchesOnlyTheApprovedAlbumsOneAtATime() {
        Harness h = new Harness(newArtist());

        h.confirm();

        int first = h.requests().get(0).lidarrAlbumId();
        int second = h.requests().get(1).lidarrAlbumId();
        assertEquals(List.of(
                new FakeLidarr.Write("addArtist", new LidarrNewArtist("ar-1", "Artist ar-1", "/music/", 2, 3)),
                new FakeLidarr.Write("setAlbumMonitored", monitor(first)),
                new FakeLidarr.Write("searchAlbums", search(first)),
                new FakeLidarr.Write("setAlbumMonitored", monitor(second)),
                new FakeLidarr.Write("searchAlbums", search(second))), h.lidarr.writes);
        assertEquals(List.of(AlbumRequestStatus.SEARCHING, AlbumRequestStatus.SEARCHING), statuses(h));
        assertTrue(h.requests().stream().allMatch(r -> r.step() == AlbumRequestStep.DONE));
        assertEquals(List.of(Duration.ofSeconds(5)), h.clock.waits);
        assertEquals("2026-05-01T00:00:00.000Z", h.session().confirmedAt());
    }

    @Test
    void savesAStepBeforeAndAfterEveryWrite() {
        Harness h = new Harness(single());
        List<String> saved = new ArrayList<>();
        h.store.beforeSave = s -> saved.add(s.albumRequests().getFirst().step() + ":" + h.lidarr.writes.size());

        h.confirm();

        assertEquals(List.of(
                "QUEUED:0",
                "ADDING_ARTIST:0",
                "WAITING_FOR_ARTIST:1",
                "WAITING_FOR_ARTIST:1",
                "MONITORING:1",
                "READY_TO_SEARCH:2",
                "SEARCHING:2",
                "DONE:3"), saved);
    }

    @Test
    void waitsAtMostTenMinutesForLidarrAndCanResume() {
        Harness h = new Harness(single());
        h.lidarr.pendingReads = 1000;

        h.confirm();

        assertEquals(AlbumRequestStatus.WAITING_FOR_LIDARR, h.requests().getFirst().status());
        assertEquals(AlbumRequestStep.WAITING_FOR_ARTIST, h.requests().getFirst().step());
        assertEquals(120, h.clock.waits.size());
        assertEquals(Set.of(Duration.ofSeconds(5)), new HashSet<>(h.clock.waits));
        assertEquals(List.of("addArtist"), h.lidarr.writtenMethods());

        h.lidarr.pendingReads = 1;
        h.resume();

        assertEquals(AlbumRequestStatus.SEARCHING, h.requests().getFirst().status());
        assertEquals(List.of("addArtist", "setAlbumMonitored", "searchAlbums"), h.lidarr.writtenMethods());
    }

    @Test
    void doesNotSearchACompleteOrQueuedAlbum() {
        FakeLidarr lidarr = new FakeLidarr();
        lidarr.artists.add(artist(1, "ar-1"));
        lidarr.albums.add(album(11, 1, "rg-1", 10));
        lidarr.albums.add(album(12, 1, "rg-2"));
        lidarr.queue.add(queueItem(12, "importing", null, null));
        Harness h = new Harness(lidarr, newArtist());

        h.confirm();

        assertEquals(List.of(AlbumRequestStatus.COMPLETED, AlbumRequestStatus.IMPORTING), statuses(h));
        assertEquals(List.of(), lidarr.writes);
    }

    @Test
    void checksCompletionAgainJustBeforeSearching() {
        FakeLidarr lidarr = existing();
        Harness h = new Harness(lidarr, single());
        String planId = h.planId();
        AtomicInteger reads = new AtomicInteger();
        lidarr.hooks.put("getQueue", () -> {
            if (reads.incrementAndGet() == 2) {
                lidarr.files(0, 10);
            }
        });

        h.bridge.confirm(planId, NONE);
        h.bridge.waitForRun();

        assertEquals(AlbumRequestStatus.COMPLETED, h.requests().getFirst().status());
        assertEquals(List.of(), lidarr.writes);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"an unmonitored artist,false,false", "a monitored incomplete album,true,true"})
    void requiresApprovalFor(String label, boolean artistMonitored, boolean albumMonitored) {
        FakeLidarr lidarr = existing(artistMonitored, albumMonitored);
        Harness h = new Harness(lidarr, single());

        h.confirm(new Approvals(List.of(999), List.of("other")));

        assertEquals(AlbumRequestStatus.NEEDS_APPROVAL, h.requests().getFirst().status());
        assertEquals(List.of(), lidarr.writes);

        h.confirm(new Approvals(List.of(1), List.of("rg-1")));

        assertEquals(List.of(AlbumRequestStatus.SEARCHING), statuses(h));
        assertEquals(List.of(search(11)), lidarr.written("searchAlbums"));
        assertEquals(albumMonitored ? List.of() : List.of(monitor(11)), lidarr.written("setAlbumMonitored"));
        assertEquals(artistMonitored, lidarr.artists.getFirst().monitored());
    }

    @Test
    void confirmsAgainOnlyForAlbumsNotAlreadyRequested() {
        FakeLidarr lidarr = existing();
        Harness h = new Harness(lidarr,
                session(List.of(group("a", candidate("rg-1")), with(group("b", candidate("rg-2")), "rg-2", true))));

        h.confirm();
        h.confirm();
        h.bridge.skipAlbumGroup("b", false);
        h.confirm();

        assertEquals(List.of(search(11), search(12)), lidarr.written("searchAlbums"));
        assertEquals(2, h.requests().size());
    }

    @Test
    void rejectsAStalePlanIdAndBlockedAlbumsWithoutWriting() {
        FakeLidarr lidarr = existing();
        Harness h = new Harness(lidarr, session(List.of(group("a", candidate("rg-1")), group("b", null))));
        ConfirmSummary first = h.bridge.buildConfirmSummary();

        PlanConflictException blocked = assertThrows(PlanConflictException.class,
                () -> h.bridge.confirm(first.planId(), NONE));
        lidarr.monitored(0, true);
        PlanConflictException stale = assertThrows(PlanConflictException.class,
                () -> h.bridge.confirm(first.planId(), NONE));

        assertTrue(blocked.getMessage().contains("blocked"));
        assertEquals(409, stale.status());
        assertNotEquals(first.planId(), stale.summary().planId());
        assertEquals(List.of(), h.requests());
        assertEquals(List.of(), lidarr.writes);
        assertFalse(h.bridge.isRunning());
    }

    @Test
    void runsOnlyOneConfirmAndRefusesChangesWhileItRuns() {
        FakeLidarr lidarr = existing();
        Harness h = new Harness(lidarr, single());
        String planId = h.planId();
        Harness.Gate gate = new Harness.Gate();
        lidarr.hooks.put("searchAlbums", gate);

        h.bridge.confirm(planId, NONE);
        gate.awaitEntry();
        refused(409, () -> h.bridge.confirm(planId, NONE));
        refused(409, () -> h.bridge.resume());
        refused(409, () -> h.bridge.retrySearch("rg-1"));
        refused(409, () -> h.bridge.importAndMatch("pl", "x"));
        refused(409, () -> h.bridge.searchAlbumCandidates("a"));
        refused(409, () -> h.bridge.setLidarrOptions(1, 2, 3));
        for (BridgeException error : List.of(
                refused(409, () -> h.bridge.selectCandidate("a", null)),
                refused(409, () -> h.bridge.skipAlbumGroup("a", true)),
                refused(409, () -> h.bridge.acceptDoubtfulMatch(0, true)))) {
            assertTrue(error.getMessage().contains("being requested"));
        }
        gate.release();
        h.bridge.waitForRun();

        assertFalse(h.bridge.isRunning());
        assertEquals(1, lidarr.written("searchAlbums").size());
    }

    @Test
    void refusesAnImportThatStartedBeforeAConfirm() {
        Harness h = new Harness(existing(), single());
        String planId = h.planId();
        Harness.Gate gate = new Harness.Gate();
        h.spotify.tracks = id -> {
            gate.run();
            return new SpotifyPlaylistTracks(List.of(), 0);
        };
        CompletableFuture<Void> pending = CompletableFuture.runAsync(
                () -> refused(409, () -> h.bridge.importAndMatch("pl", "x")));
        gate.awaitEntry();

        h.bridge.confirm(planId, NONE);
        h.bridge.waitForRun();
        gate.release();
        pending.join();

        assertEquals("List", h.session().spotifyPlaylistName());
    }

    @Test
    void writesNothingWhenThePlanCannotBeSaved() {
        FakeLidarr lidarr = existing();
        Harness h = new Harness(lidarr, single());
        String planId = h.planId();
        h.store.beforeSave = s -> {
            throw new IllegalStateException("disk full");
        };

        assertEquals("disk full",
                assertThrows(IllegalStateException.class, () -> h.bridge.confirm(planId, NONE)).getMessage());

        assertEquals(List.of(), h.requests());
        assertNull(h.session().confirmedAt());
        assertFalse(h.bridge.isRunning());
        assertEquals(List.of(), lidarr.writes);
    }

    @Test
    void goesOnAfterOneAlbumFails() {
        FakeLidarr lidarr = existing();
        lidarr.fail("setAlbumMonitored", Kind.NOT_APPLIED);
        Harness h = new Harness(lidarr, newArtist());

        h.confirm();

        assertEquals(List.of(AlbumRequestStatus.FAILED, AlbumRequestStatus.SEARCHING), statuses(h));
        assertEquals(List.of(search(12)), lidarr.written("searchAlbums"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"getArtistByMbId", "addArtist", "setAlbumMonitored", "searchAlbums"})
    void stopsEverythingOnAnAuthenticationFailureAndStaysResumable(String method) {
        FakeLidarr lidarr = method.equals("addArtist") ? new FakeLidarr() : existing();
        Harness h = new Harness(lidarr, newArtist());
        String planId = h.planId();
        lidarr.fail(method, Kind.AUTHENTICATION, false, method.equals("getArtistByMbId") ? 1 : 0);

        h.bridge.confirm(planId, NONE);
        h.bridge.waitForRun();

        assertTrue(h.bridge.getRunError().orElseThrow().contains("Stopped"));
        assertTrue(h.requests().stream()
                .allMatch(r -> r.step() != AlbumRequestStep.DONE && r.step() != AlbumRequestStep.SEARCHING));
        assertTrue(lidarr.writes.size() <= (method.equals("searchAlbums") ? 2 : 1));

        h.resume();

        assertEquals(List.of(AlbumRequestStatus.SEARCHING, AlbumRequestStatus.SEARCHING), statuses(h));
        assertEquals(2, lidarr.commands.size());
    }

    @Test
    void readsByMbidAfterAnUnknownAddThatWasApplied() {
        FakeLidarr lidarr = new FakeLidarr();
        lidarr.fail("addArtist", Kind.UNKNOWN, true, 0);
        Harness h = new Harness(lidarr, newArtist());

        h.confirm();

        assertEquals(1, lidarr.written("addArtist").size());
        assertEquals(List.of(AlbumRequestStatus.SEARCHING, AlbumRequestStatus.SEARCHING), statuses(h));
    }

    @Test
    void neverAddsTwiceInOneRunAfterAnUnknownAddAndResumeReadsFirst() {
        FakeLidarr lidarr = new FakeLidarr();
        lidarr.fail("addArtist", Kind.UNKNOWN);
        Harness h = new Harness(lidarr, newArtist());

        h.confirm();

        assertEquals(1, lidarr.written("addArtist").size());
        assertEquals(List.of(AlbumRequestStatus.ADDING_ARTIST, AlbumRequestStatus.PENDING), statuses(h));

        lidarr.calls.clear();
        h.resume();

        assertTrue(lidarr.calls.indexOf("getArtistByMbId") < lidarr.calls.indexOf("addArtist"));
        assertEquals(2, lidarr.written("addArtist").size());
        assertEquals(List.of(AlbumRequestStatus.SEARCHING, AlbumRequestStatus.SEARCHING), statuses(h));
    }

    @Test
    void marksARefusedAddAsFailed() {
        FakeLidarr lidarr = new FakeLidarr();
        lidarr.fail("addArtist", Kind.NOT_APPLIED);
        Harness h = new Harness(lidarr, single());

        h.confirm();

        assertEquals(AlbumRequestStatus.FAILED, h.requests().getFirst().status());
        assertEquals(AlbumRequestStep.DONE, h.requests().getFirst().step());
    }

    @Test
    void readsBackAfterAnUnknownMonitorResult() {
        FakeLidarr lidarr = existing();
        lidarr.fail("setAlbumMonitored", Kind.UNKNOWN, true, 0);
        Harness h = new Harness(lidarr, single());

        h.confirm();

        assertEquals(AlbumRequestStatus.SEARCHING, h.requests().getFirst().status());
        assertEquals(1, lidarr.written("setAlbumMonitored").size());
    }

    @Test
    void doesNotSearchWhenAnUnknownMonitorDidNotApplyAndResumeRetries() {
        FakeLidarr lidarr = existing();
        lidarr.fail("setAlbumMonitored", Kind.UNKNOWN);
        Harness h = new Harness(lidarr, single());

        h.confirm();

        assertEquals(AlbumRequestStatus.PENDING, h.requests().getFirst().status());
        assertEquals(AlbumRequestStep.MONITORING, h.requests().getFirst().step());
        assertEquals(List.of(), lidarr.written("searchAlbums"));

        h.resume();

        assertEquals(AlbumRequestStatus.SEARCHING, h.requests().getFirst().status());
        assertEquals(1, lidarr.written("searchAlbums").size());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void neverResendsAnUnknownSearchAutomatically(boolean applied) {
        FakeLidarr lidarr = existing();
        lidarr.fail("searchAlbums", Kind.UNKNOWN, applied, 0);
        Harness h = new Harness(lidarr, single());

        h.confirm();
        h.resume();
        h.confirm();
        h.bridge.pollAlbumStatus();

        assertEquals(AlbumRequestStatus.SEARCH_UNKNOWN, h.requests().getFirst().status());
        assertEquals(AlbumRequestStep.DONE, h.requests().getFirst().step());
        assertEquals(1, lidarr.written("searchAlbums").size());

        h.retry("rg-1");

        assertEquals(AlbumRequestStatus.SEARCHING, h.requests().getFirst().status());
        assertEquals(2, lidarr.written("searchAlbums").size());
    }

    @Test
    void checksCompletionAndQueueBeforeSearchingAgain() {
        FakeLidarr lidarr = existing();
        lidarr.fail("searchAlbums", Kind.UNKNOWN);
        Harness h = new Harness(lidarr, single());
        h.confirm();
        lidarr.queue.add(queueItem(11));

        h.retry("rg-1");

        assertEquals(AlbumRequestStatus.DOWNLOADING, h.requests().getFirst().status());
        assertEquals(1, lidarr.written("searchAlbums").size());
    }

    @Test
    void refusesARetryForOtherStatesAndUnknownAlbums() {
        Harness h = new Harness(existing(), single());
        h.confirm();

        assertTrue(refused(409, () -> h.bridge.retrySearch("rg-1")).getMessage().endsWith("searching"));
        refused(400, () -> h.bridge.retrySearch("nope"));
        assertFalse(h.bridge.isRunning());
    }

    private record Crash(FakeLidarr lidarr, List<AlbumRequest> requests, boolean reached) {
    }

    private static Crash crashAt(int point, boolean persisted) {
        FakeLidarr lidarr = new FakeLidarr();
        Harness first = new Harness(lidarr, newArtist());
        String planId = first.planId();
        AtomicReference<PlaylistSession> disk = new AtomicReference<>(first.session());
        AtomicInteger count = new AtomicInteger();
        first.store.beforeSave = s -> {
            int save = count.incrementAndGet();
            if (save < point || (save == point && persisted)) {
                disk.set(MemoryStore.reloaded(s));
            }
            if (save >= point) {
                throw new IllegalStateException("crash");
            }
        };
        try {
            first.bridge.confirm(planId, NONE);
        } catch (IllegalStateException e) {
            assertEquals("crash", e.getMessage());
        }
        first.bridge.waitForRun();
        int before = lidarr.writes.size();

        Harness second = new Harness(lidarr, disk.get());
        assertEquals(before, lidarr.writes.size());
        second.resume();
        return new Crash(lidarr, second.requests(), count.get() >= point);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void neverSendsADuplicateWriteAfterACrash(boolean persisted) {
        int point = 1;
        for (; point < 40; point++) {
            Crash crash = crashAt(point, persisted);
            if (!crash.reached()) {
                break;
            }
            assertTrue(crash.lidarr().written("addArtist").size() <= 1, "add at " + point);
            for (String method : List.of("searchAlbums", "setAlbumMonitored")) {
                List<Object> bodies = crash.lidarr().written(method);
                assertEquals(bodies.size(), new HashSet<>(bodies).size(), method + " at " + point);
            }
            for (AlbumRequest request : crash.requests()) {
                assertTrue(Set.of(AlbumRequestStatus.SEARCHING, AlbumRequestStatus.SEARCH_UNKNOWN)
                        .contains(request.status()), "status at " + point);
            }
        }
        assertTrue(point > 10);
    }

    @Test
    void sendsNothingAfterASaveFails() {
        Harness h = new Harness(newArtist());
        String planId = h.planId();
        AtomicInteger count = new AtomicInteger();
        h.store.beforeSave = s -> {
            if (count.incrementAndGet() > 1) {
                throw new IllegalStateException("disk full");
            }
        };

        h.bridge.confirm(planId, NONE);
        h.bridge.waitForRun();

        assertEquals(List.of(), h.lidarr.writes);
        assertTrue(h.bridge.getRunError().orElseThrow().contains("disk full"));
        assertEquals(List.of(AlbumRequestStep.QUEUED, AlbumRequestStep.QUEUED),
                h.requests().stream().map(AlbumRequest::step).toList());
    }

    @Test
    void turnsAnInterruptedSearchIntoSearchUnknownOnLoad() {
        PlaylistSession base = session(List.of());
        PlaylistSession interrupted = new PlaylistSession("pl", "List", base.tracks(), null, base.matches(), List.of(),
                List.of(new AlbumRequest("rg-1", "a", "b", "ar-1", AlbumRequestStatus.SEARCHING,
                        AlbumRequestStep.SEARCHING, null, null, null, null, null, null, 11, null, null, null, null,
                        null, null, null)),
                null, 1, 2, 3, null, null);
        FakeLidarr lidarr = existing();

        Harness h = new Harness(lidarr, interrupted);

        assertEquals(AlbumRequestStatus.SEARCH_UNKNOWN, h.requests().getFirst().status());
        assertEquals(AlbumRequestStep.DONE, h.requests().getFirst().step());
        assertEquals(List.of(), lidarr.calls);
    }
}
