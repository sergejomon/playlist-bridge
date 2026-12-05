package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.application.Harness.refused;
import static org.hoohoot.bridge.domain.LidarrFixtures.album;
import static org.hoohoot.bridge.domain.LidarrFixtures.artist;
import static org.hoohoot.bridge.domain.LidarrFixtures.candidate;
import static org.hoohoot.bridge.domain.LidarrFixtures.group;
import static org.hoohoot.bridge.domain.LidarrFixtures.session;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.AlbumRequestStatus;
import org.hoohoot.bridge.domain.AlbumRequestStep;
import org.hoohoot.bridge.domain.BridgeOverview;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.junit.jupiter.api.Test;

class PlaylistsTest {

    private static FakeLidarr existing() {
        FakeLidarr lidarr = new FakeLidarr();
        lidarr.artists.add(artist(1, "ar-1"));
        lidarr.albums.add(album(11, 1, "rg-1"));
        lidarr.albums.add(album(12, 1, "rg-2"));
        return lidarr;
    }

    private static PlaylistSession first() {
        return session(List.of(group("a", candidate("rg-1"))));
    }

    private static PlaylistSession named(String id, String name, PlaylistSession base, List<AlbumRequest> requests) {
        return new PlaylistSession(id, name, base.tracks(), base.skippedCount(), base.matches(), base.albumGroups(),
                requests, null, 1, 2, 3, null, null);
    }

    private static PlaylistSession second() {
        return named("second", "Second", session(List.of(group("b", candidate("rg-2")))), List.of());
    }

    private static Harness setup() {
        return new Harness(existing(), first(), second());
    }

    private static Harness.Gate hold(Harness h) {
        Harness.Gate gate = new Harness.Gate();
        h.lidarr.hooks.put("searchAlbums", gate);
        return gate;
    }

    @Test
    void keepsEachPlaylistApart() {
        Harness h = setup();
        h.bridge.skipAlbumGroup("b", true);
        h.bridge.openSession("pl");

        assertEquals("a", h.session().albumGroups().getFirst().spotifyAlbumId());
        assertNull(h.session().albumGroups().getFirst().skipped());
        assertEquals(List.of(true, false), h.bridge.overview().stream().map(BridgeOverview::active).toList());
        assertEquals("pl", h.store.activePlaylistId);
        assertTrue(refused(400, () -> h.bridge.openSession("unknown")).getMessage().contains("not imported"));
    }

    @Test
    void letsAnotherPlaylistBeChangedAndImportedDuringARunAndSavesTheRunInItsOwnPlaylist() {
        Harness h = setup();
        Harness.Gate gate = hold(h);
        h.bridge.openSession("pl");
        h.bridge.confirm(h.planId(), Harness.NONE);
        gate.awaitEntry();

        h.bridge.openSession("second");
        assertFalse(h.bridge.isActiveBusy());
        assertEquals("List", h.bridge.busyPlaylist().orElseThrow());
        h.bridge.skipAlbumGroup("b", true);
        h.bridge.importAndMatch("demo-pl-1", "Third");
        assertEquals(3, h.bridge.overview().size());

        h.bridge.openSession("pl");
        assertTrue(refused(409, () -> h.bridge.skipAlbumGroup("a", true)).getMessage().contains("being requested"));
        assertTrue(refused(409, () -> h.bridge.removeSession("pl")).getMessage().contains("being requested"));
        h.bridge.openSession("second");
        gate.release();
        h.bridge.waitForRun();

        assertEquals(1, h.store.sessions.get("pl").albumRequests().size());
        assertEquals(List.of(), h.requests());
        assertTrue(h.bridge.busyPlaylist().isEmpty());
    }

    @Test
    void neverSendsTwoPlaylistsToLidarrAtOnceAndNamesTheBusyOne() {
        Harness h = setup();
        Harness.Gate gate = hold(h);
        h.bridge.openSession("pl");
        h.bridge.confirm(h.planId(), Harness.NONE);
        gate.awaitEntry();
        h.bridge.openSession("second");
        String planId = h.planId();

        assertTrue(refused(409, () -> h.bridge.confirm(planId, Harness.NONE)).getMessage().contains("List"));
        refused(409, () -> h.bridge.sync("x", Harness.NO_APPROVALS));
        gate.release();
        h.bridge.waitForRun();

        assertEquals(1, h.lidarr.written("searchAlbums").size());
    }

    @Test
    void keepsChoicesAndRequestsWhenAPlaylistIsImportedAgain() {
        AlbumRequest done = RequestDraft.change(new AlbumRequest("x", "x", "x", "x", AlbumRequestStatus.COMPLETED,
                AlbumRequestStep.DONE, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null), draft -> {
        });
        Harness h = new Harness(existing(), first(), second(),
                named("demo-pl-1", "Road", session(List.of()), List.of(done)));
        String id = h.bridge.importAndMatch("demo-pl-1", "Road").albumGroups().getFirst().spotifyAlbumId();
        h.bridge.skipAlbumGroup(id, true);

        PlaylistSession again = h.bridge.importAndMatch("demo-pl-1", "Road");

        assertTrue(again.albumGroups().stream().filter(g -> g.spotifyAlbumId().equals(id)).findFirst().orElseThrow()
                .skipped());
        assertEquals(1, again.albumRequests().size());
        assertEquals(3, h.bridge.overview().size());
    }

    @Test
    void removesOnlyTheChosenPlaylist() {
        Harness h = setup();

        h.bridge.removeSession("second");
        assertEquals("pl", h.session().spotifyPlaylistId());
        assertEquals(List.of("pl"), List.copyOf(h.store.sessions.keySet()));
        h.bridge.removeSession("pl");
        assertTrue(h.bridge.getSession().isEmpty());
        assertNull(h.store.activePlaylistId);
    }

    @Test
    void addsAnArtistOnceWhenTwoUsersConfirmItAtTheSameTime() throws InterruptedException {
        FakeLidarr lidarr = new FakeLidarr();
        ReentrantLock writes = new ReentrantLock();
        Harness one = new Harness(lidarr, writes, new MemoryStore(first()));
        Harness two = new Harness(lidarr, writes, new MemoryStore(session(List.of(group("b", candidate("rg-2"))))));
        Harness.Gate gate = new Harness.Gate();
        lidarr.hooks.put("addArtist", gate);
        String planId = two.planId();

        one.bridge.confirm(one.planId(), Harness.NONE);
        gate.awaitEntry();
        two.bridge.confirm(planId, Harness.NONE);
        for (int i = 0; i < 1000 && !writes.hasQueuedThreads(); i++) {
            Thread.sleep(10);
        }
        assertTrue(writes.hasQueuedThreads());
        gate.release();
        one.bridge.waitForRun();
        two.bridge.waitForRun();

        assertEquals(1, lidarr.written("addArtist").size());
        assertEquals(AlbumRequestStatus.SEARCHING, one.requests().getFirst().status());
        assertEquals(AlbumRequestStatus.NEEDS_APPROVAL, two.requests().getFirst().status());
        assertEquals(1, lidarr.written("searchAlbums").size());
    }
}
