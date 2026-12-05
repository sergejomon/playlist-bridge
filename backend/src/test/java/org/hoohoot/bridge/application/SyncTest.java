package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.application.Harness.NO_APPROVALS;
import static org.hoohoot.bridge.application.Harness.refused;
import static org.hoohoot.bridge.domain.Fixtures.song;
import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.IntPredicate;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.hoohoot.bridge.application.FakeServices.WriteFailure;
import org.hoohoot.bridge.domain.NavidromeException;
import org.hoohoot.bridge.domain.PendingWrite;
import org.hoohoot.bridge.domain.PlaylistLink;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.PreviewSong;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.hoohoot.bridge.domain.SpotifyTrack;
import org.hoohoot.bridge.domain.SyncApproval;
import org.hoohoot.bridge.domain.SyncApprovals;
import org.hoohoot.bridge.domain.SyncMode;
import org.hoohoot.bridge.domain.SyncPreview;
import org.hoohoot.bridge.domain.SyncResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SyncTest {

    private static final List<String> TITLES = List.of("Alpha", "Beta", "Gamma");
    private static final List<String> ALL = List.of("n-Alpha", "n-Beta", "n-Gamma");
    private static final Executor THREADS = task -> Thread.ofVirtual().start(task);
    private static final SyncApprovals EVERYTHING = new SyncApprovals(true, true, true, true);
    private static final SyncApprovals RECREATE = new SyncApprovals(true, null, null, null);
    private static final SyncApprovals SHRINK = new SyncApprovals(null, true, null, null);
    private static final SyncApprovals REMOVE_MANUAL = new SyncApprovals(null, null, true, null);
    private static final SyncApprovals CREATE_ANYWAY = new SyncApprovals(null, null, null, true);

    private static List<SpotifyTrack> tracks(List<String> titles) {
        return IntStream.range(0, titles.size())
                .mapToObj(i -> track().id("sp-" + i).name(titles.get(i)).build())
                .toList();
    }

    private static PlaylistSession syncSession(List<String> titles, String legacyId) {
        return new PlaylistSession("sp-list", "List", tracks(titles), null, List.of(), List.of(), List.of(), legacyId,
                null, null, null, null, null);
    }

    private static Harness harness(List<String> titles, PlaylistLink... links) {
        return harness(syncSession(titles, null), titles, links);
    }

    private static Harness harness(PlaylistSession session, List<String> titles, PlaylistLink... links) {
        MemoryStore store = new MemoryStore(session);
        store.links = List.of(links);
        Harness h = new Harness(new FakeLidarr(), new ReentrantLock(), store);
        h.navidrome.songs.clear();
        titles.stream().distinct()
                .forEach(title -> h.navidrome.songs.add(song().id("n-" + title).title(title).build()));
        h.navidrome.search = query -> h.navidrome.songs.stream()
                .filter(s -> query.contains(s.title()))
                .toList();
        h.spotify.tracks = id -> new SpotifyPlaylistTracks(tracks(titles), 0);
        return h;
    }

    private static Harness harness() {
        return harness(TITLES);
    }

    private static PlaylistLink linked(String playlistId, List<String> synced) {
        return new PlaylistLink("fake://navidrome", "listener", "sp-list", playlistId, synced, null);
    }

    private static Harness existing(List<String> songIds) {
        return existing(songIds, songIds, TITLES);
    }

    private static Harness existing(List<String> songIds, List<String> synced, List<String> titles) {
        Harness h = harness(titles, linked("pl-1", synced));
        h.navidrome.add("List", songIds);
        return h;
    }

    private static Harness prepared(String mode) {
        return mode.equals("create") ? harness() : existing(List.of("n-Alpha"));
    }

    private static PlaylistLink link(Harness h) {
        return h.bridge.getLinks().getFirst();
    }

    private static SyncPreview preview(Harness h) {
        return h.bridge.previewSync();
    }

    private static List<String> counted(List<PreviewSong> songs) {
        return songs.stream().map(s -> s.id() + " " + s.count()).toList();
    }

    private static List<String> names(List<SpotifyTrack> tracks) {
        return tracks.stream().map(SpotifyTrack::name).toList();
    }

    private static List<String> songsOf(Harness h) {
        return h.navidrome.playlists.getFirst().songIds();
    }

    private static void failSaves(Harness h, IntPredicate fails) {
        AtomicInteger attempts = new AtomicInteger();
        h.store.beforeSave = session -> {
            if (fails.test(attempts.incrementAndGet())) {
                throw new IllegalStateException("disk full");
            }
        };
    }

    private static BridgeException failed(Harness h, int status, String text) {
        return failed(h, NO_APPROVALS, status, text);
    }

    private static BridgeException failed(Harness h, SyncApprovals approvals, int status, String text) {
        BridgeException error = refused(status, () -> h.sync(approvals));
        assertTrue(error.getMessage().contains(text), error.getMessage());
        return error;
    }

    @Test
    void describesANewPlaylistAndWritesNothing() {
        Harness h = harness();

        SyncPreview preview = preview(h);

        assertEquals(SyncMode.CREATE, preview.mode());
        assertEquals("List", preview.playlistName());
        assertEquals(List.of(3, 0, 0), List.of(preview.addCount(), preview.removeCount(), preview.keepCount()));
        assertFalse(preview.orderChanged());
        assertEquals(List.of(), preview.requiredApprovals());
        assertTrue(preview.previewId().matches("[0-9a-f]{64}"));
        assertEquals(List.of(), h.navidrome.writes);
        assertEquals(List.of(), h.bridge.getLinks());
    }

    @Test
    void countsDuplicatesAndReportsAnOrderChange() {
        List<String> songIds = List.of("n-Beta", "n-Alpha", "n-Alpha", "n-Alpha");
        Harness h = existing(songIds, songIds, List.of("Alpha", "Beta", "Beta", "Alpha"));

        SyncPreview preview = preview(h);

        assertEquals(List.of("n-Beta 1"), counted(preview.toAdd()));
        assertEquals(List.of("n-Alpha 1"), counted(preview.toRemove()));
        assertEquals(List.of(1, 1, 3), List.of(preview.addCount(), preview.removeCount(), preview.keepCount()));
        assertTrue(preview.orderChanged());
    }

    @Test
    void reportsNoOrderChangeForAPureAddition() {
        assertFalse(preview(existing(List.of("n-Alpha", "n-Gamma"))).orderChanged());
    }

    @Test
    void listsMissingAndUndecidedSongs() {
        Harness h = harness();
        h.navidrome.songs.clear();
        h.navidrome.songs.add(song().id("n-Alpha").title("Alpha").build());
        h.navidrome.songs.add(song().id("n-Beta").title("Beta").duration(400).build());

        SyncPreview preview = preview(h);

        assertEquals(List.of("Beta"), names(preview.undecidedTracks()));
        assertEquals(List.of("Gamma"), names(preview.missingTracks()));
        assertEquals(1, preview.addCount());
        assertEquals(2, preview.warnings().size());
    }

    @Test
    void failsWhenThePlaylistCannotBeRead() {
        Harness h = existing(ALL);
        h.navidrome.readFailure = true;

        NavidromeException error = assertThrows(NavidromeException.class, () -> preview(h));

        assertEquals("fake unknown", error.getMessage());
        assertEquals(List.of(), h.navidrome.writes);
    }

    @Test
    void changesItsIdWhenTheCurrentSongsChange() {
        Harness h = existing(ALL);
        String first = preview(h).previewId();
        h.navidrome.setSongs("pl-1", "n-Alpha");

        assertNotEquals(first, preview(h).previewId());
    }

    @ParameterizedTest
    @CsvSource({"someone, false, another Navidrome user", "listener, true, read-only"})
    void blocksAPlaylistThatMayNotBeWritten(String owner, boolean readonly, String reason) {
        Harness h = existing(List.of("n-Alpha"));
        h.navidrome.change("pl-1", owner, readonly, List.of("n-Alpha"));

        assertTrue(preview(h).blocked().contains(reason));
        failed(h, EVERYTHING, 409, reason);
        assertEquals(List.of(), h.navidrome.writes);
    }

    @Test
    void comparesTheOwnerWithoutCase() {
        Harness h = existing(List.of("n-Alpha"));
        h.navidrome.change("pl-1", "Listener", false, List.of("n-Alpha"));

        assertNull(preview(h).blocked());
    }

    @ParameterizedTest
    @ValueSource(strings = {"create", "update"})
    void alwaysRefusesAnEmptyPlaylist(String mode) {
        Harness h = mode.equals("create") ? harness() : existing(ALL);
        h.navidrome.songs.clear();

        assertTrue(preview(h).blocked().contains("Refusing to sync an empty playlist"));
        failed(h, new SyncApprovals(null, true, true, null), 409, "Refusing to sync an empty playlist");
        assertEquals(List.of(), h.navidrome.writes);
    }

    @Test
    void needsRecreateForAPlaylistThatNoLongerExists() {
        Harness h = harness(TITLES, linked("gone", ALL));

        SyncPreview preview = preview(h);

        assertEquals(SyncMode.CREATE, preview.mode());
        assertEquals(List.of(SyncApproval.RECREATE), preview.requiredApprovals());
        failed(h, 409, "recreate");
        assertEquals(List.of(), h.navidrome.writes);

        assertEquals("pl-1", h.sync(RECREATE).playlistId());
        assertEquals("pl-1", link(h).playlistId());
    }

    @Test
    void needsShrinkAndSaysHowManySongsWouldGo() {
        Harness h = existing(List.of("n-Alpha", "n-Beta", "n-Gamma", "n-Alpha", "n-Beta"));

        SyncPreview preview = preview(h);

        assertEquals(2, preview.shrinkCount());
        assertEquals(List.of(SyncApproval.SHRINK), preview.requiredApprovals());
        failed(h, REMOVE_MANUAL, 409, "shrink");
        assertEquals(List.of(), h.navidrome.writes);

        h.sync(SHRINK);

        assertEquals(ALL, songsOf(h));
    }

    @Test
    void needsRemoveManualForSongsAddedByHandIncludingExtraCopies() {
        Harness h = existing(List.of("n-Alpha", "n-hand", "n-Alpha"), List.of("n-Alpha"), TITLES);

        SyncPreview preview = preview(h);

        assertEquals(List.of("n-Alpha 1", "n-hand 1"), counted(preview.manualRemovals()));
        assertEquals(List.of(SyncApproval.REMOVE_MANUAL), preview.requiredApprovals());
        failed(h, 409, "removeManual");
        assertEquals(List.of(), h.navidrome.writes);

        h.sync(REMOVE_MANUAL);

        assertEquals(ALL, songsOf(h));
    }

    @Test
    void doesNotCallARemovedSyncedSongOrAWantedHandAddedSongManual() {
        Harness h = existing(List.of("n-old", "n-Beta"), List.of("n-old"), TITLES);

        assertEquals(List.of(), preview(h).manualRemovals());
    }

    @Test
    void remembersTheSongsOfTheLastSync() {
        Harness h = harness();
        h.sync();
        h.navidrome.setSongs("pl-1", "n-Alpha", "n-Beta", "n-Gamma", "n-hand");

        assertEquals(List.of("n-hand 1"), counted(preview(h).manualRemovals()));
    }

    @Test
    void writesNothingForAStalePreviewAndReturnsTheNewOne() {
        Harness h = existing(List.of("n-Alpha"));
        String old = preview(h).previewId();
        h.navidrome.setSongs("pl-1", "n-Beta");

        SyncConflictException error = assertThrows(SyncConflictException.class,
                () -> h.bridge.sync(old, NO_APPROVALS));

        assertEquals(409, error.status());
        assertNotEquals(old, error.preview().previewId());
        assertEquals(List.of(), h.navidrome.writes);
    }

    @Test
    void keepsSpotifyOrderAndDuplicates() {
        Harness h = harness(List.of("Gamma", "Alpha", "Gamma", "Beta"));

        h.sync();

        assertEquals(List.of("n-Gamma", "n-Alpha", "n-Gamma", "n-Beta"), songsOf(h));
    }

    @Test
    void writesNothingToAnEqualPlaylistAndSucceeds() {
        Harness h = existing(ALL);

        SyncResult result = h.sync();

        assertEquals(SyncResult.Status.UNCHANGED, result.status());
        assertEquals("pl-1", result.playlistId());
        assertEquals(List.of(), h.navidrome.writes);
    }

    @Test
    void replacesOnceInPlaceAndSavesBeforeAndAfter() {
        Harness h = existing(List.of("n-Alpha"));
        List<List<PlaylistLink>> beforeWrite = new ArrayList<>();
        h.navidrome.beforeWrite = () -> beforeWrite.add(h.store.savedLinks.getLast());

        h.sync();

        assertEquals(List.of(new FakeServices.Write("replace", "pl-1", ALL)), h.navidrome.writes);
        PendingWrite pending = beforeWrite.getFirst().getFirst().pending();
        assertEquals(new PendingWrite(PendingWrite.State.WRITING, SyncMode.UPDATE, "pl-1", "List", ALL, null),
                pending);
        assertEquals(linked("pl-1", ALL), h.store.savedLinks.getLast().getFirst());
    }

    @ParameterizedTest
    @ValueSource(strings = {"create", "update"})
    void writesNothingWhenTheFirstSaveFails(String mode) {
        Harness h = prepared(mode);
        String previewId = preview(h).previewId();
        List<PlaylistLink> before = h.bridge.getLinks();
        failSaves(h, attempt -> true);

        BridgeException error = refused(500, () -> h.bridge.sync(previewId, NO_APPROVALS));

        assertTrue(error.getMessage().contains("Nothing was written"));
        assertEquals(List.of(), h.navidrome.writes);
        assertEquals(before, h.bridge.getLinks());
        assertFalse(h.bridge.isRunning());
    }

    @ParameterizedTest
    @ValueSource(strings = {"create", "update"})
    void reportsSongsNavidromeDroppedAndSavesWhatWasStored(String mode) {
        Harness h = prepared(mode);
        h.navidrome.dropped.add("n-Beta");

        SyncResult result = h.sync();

        assertEquals(List.of("n-Beta 1"), counted(result.droppedSongs()));
        assertTrue(result.warnings().getFirst().contains("Beta"));
        assertEquals(List.of("n-Alpha", "n-Gamma"), link(h).syncedSongIds());
    }

    @ParameterizedTest
    @ValueSource(strings = {"create", "update"})
    void clearsThePendingWriteAfterARefusedWrite(String mode) {
        Harness h = prepared(mode);
        h.navidrome.writeFailure = WriteFailure.NOT_APPLIED;

        failed(h, 502, "Nothing was changed");

        assertEquals(1, h.navidrome.writes.size());
        assertTrue(h.store.savedLinks.getLast().stream().allMatch(l -> l.pending() == null));
    }

    @Test
    void acceptsALostUpdateAnswerWhenThePlaylistIsEqual() {
        Harness h = existing(List.of("n-Alpha"));
        h.navidrome.writeFailure = WriteFailure.LOST;

        assertEquals(SyncResult.Status.SYNCED, h.sync().status());
        assertEquals(1, h.navidrome.writes.size());
        assertNull(link(h).pending());
    }

    @Test
    void reportsAnUnknownUpdateAsNotConfirmedAndNeverSendsItAgain() {
        Harness h = existing(List.of("n-Alpha"));
        h.navidrome.writeFailure = WriteFailure.UNKNOWN;

        failed(h, 502, "not confirmed");

        assertEquals(1, h.navidrome.writes.size());
        assertEquals(List.of("n-Alpha"), link(h).syncedSongIds());
        assertEquals(PendingWrite.State.WRITING, link(h).pending().state());
    }

    @Test
    void treatsALaterMatchingPlaylistAsTheUnconfirmedUpdate() {
        Harness h = existing(List.of("n-Alpha"));
        h.navidrome.writeFailure = WriteFailure.UNKNOWN;
        failed(h, 502, "not confirmed");
        h.navidrome.setSongs("pl-1", "n-Alpha", "n-Beta", "n-Gamma");

        preview(h);

        assertEquals(ALL, link(h).syncedSongIds());
        assertNull(link(h).pending());
        assertEquals(List.of(link(h)), h.store.links);
    }

    @Test
    void reportsAnUpdateThatCannotBeReadBackAsNotConfirmed() {
        Harness h = existing(List.of("n-Alpha"));
        h.navidrome.beforeWrite = () -> h.navidrome.readFailure = true;

        failed(h, 502, "not confirmed");

        assertEquals(1, h.navidrome.writes.size());
    }

    @Test
    void neverTakesOverAPlaylistWithTheSameName() {
        Harness h = harness();
        h.navidrome.add("List", ALL);

        assertEquals("List (Playlist Bridge)", preview(h).playlistName());
        h.navidrome.add("List (Playlist Bridge)", ALL);
        SyncResult result = h.sync();

        assertEquals("List (Playlist Bridge 2)", result.playlistName());
        assertEquals("pl-3", result.playlistId());
        assertEquals(List.of("create"), h.navidrome.writes.stream().map(FakeServices.Write::method).toList());
    }

    @Test
    void savesTheIdAtOnce() {
        Harness h = harness();
        String previewId = preview(h).previewId();
        h.store.savedLinks.clear();

        h.bridge.sync(previewId, NO_APPROVALS);

        PendingWrite pending = h.store.savedLinks.get(0).getFirst().pending();
        assertEquals(new PendingWrite(PendingWrite.State.WRITING, SyncMode.CREATE, null, "List", ALL, List.of()),
                pending);
        assertEquals("pl-1", h.store.savedLinks.get(1).getFirst().playlistId());
    }

    @Test
    void keepsTheIdInMemoryAndReportsItWhenSavingItFails() {
        Harness h = harness();
        String previewId = preview(h).previewId();
        failSaves(h, attempt -> attempt > 1);

        BridgeException error = refused(500, () -> h.bridge.sync(previewId, NO_APPROVALS));

        assertTrue(error.getMessage().contains("pl-1"));
        assertEquals("pl-1", link(h).playlistId());
    }

    @Test
    void adoptsTheOneNewPlaylistAfterALostAnswer() {
        Harness h = harness();
        h.navidrome.writeFailure = WriteFailure.LOST;

        SyncResult result = h.sync();

        assertEquals(SyncResult.Status.SYNCED, result.status());
        assertEquals("pl-1", result.playlistId());
        assertEquals(1, h.navidrome.writes.size());
        assertEquals(List.of(linked("pl-1", ALL)), h.store.links);
    }

    @Test
    void refusesAnotherCreateUntilCreateAnywayAfterAnUnknownResult() {
        Harness h = harness();
        h.navidrome.writeFailure = WriteFailure.UNKNOWN;
        failed(h, 502, "not confirmed");
        h.navidrome.writeFailure = null;

        assertEquals(List.of(SyncApproval.CREATE_ANYWAY), preview(h).requiredApprovals());
        failed(h, 409, "createAnyway");
        assertEquals(1, h.navidrome.writes.size());

        h.sync(CREATE_ANYWAY);

        assertEquals(2, h.navidrome.writes.size());
        assertNull(link(h).pending());
    }

    @Test
    void keepsTheUnconfirmedCreateWhenTheNextOneIsRefused() {
        Harness h = harness();
        h.navidrome.writeFailure = WriteFailure.UNKNOWN;
        failed(h, 502, "not confirmed");
        h.navidrome.writeFailure = WriteFailure.NOT_APPLIED;

        failed(h, CREATE_ANYWAY, 502, "Nothing was changed");

        assertEquals(SyncMode.CREATE, link(h).pending().mode());
    }

    private static Harness restarted() {
        return harness(TITLES, new PlaylistLink("fake://navidrome", "listener", "sp-list", null, null,
                new PendingWrite(PendingWrite.State.WRITING, SyncMode.CREATE, null, "List", ALL, List.of("pl-1"))));
    }

    @Test
    void adoptsASavedWritingCreateAfterARestart() {
        Harness h = restarted();
        h.navidrome.add("List", ALL);
        h.navidrome.add("List", ALL);
        h.navidrome.add("List", List.of("n-Alpha"));
        h.navidrome.add("List", ALL, "someone");
        h.navidrome.add("Other", ALL);

        SyncPreview preview = preview(h);

        assertEquals(SyncMode.UPDATE, preview.mode());
        assertEquals("pl-2", preview.playlistId());
        assertEquals(List.of(), h.navidrome.writes);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void adoptsNothingWithoutExactlyOneCandidate(int count) {
        Harness h = restarted();
        h.navidrome.add("List", ALL);
        for (int i = 0; i < count; i++) {
            h.navidrome.add("List", ALL);
        }

        SyncPreview preview = preview(h);

        assertEquals(SyncMode.CREATE, preview.mode());
        assertEquals(List.of(SyncApproval.CREATE_ANYWAY), preview.requiredApprovals());
        assertNull(link(h).playlistId());
        assertEquals(List.of(), h.navidrome.writes);
    }

    @Test
    void keepsThePlaylistOwnershipOverANewImport() {
        Harness h = harness();
        h.sync();

        h.bridge.importAndMatch("sp-list", "List");

        assertEquals("pl-1", preview(h).playlistId());
    }

    @ParameterizedTest
    @CsvSource({
        "http://other.test, listener, sp-list",
        "fake://navidrome, someone, sp-list",
        "fake://navidrome, listener, other-list"
    })
    void doesNotUseTheLinkOfAnotherConnectionOrPlaylist(String url, String username, String spotifyId) {
        Harness h = harness(TITLES, new PlaylistLink(url, username, spotifyId, "pl-1", null, null));
        h.navidrome.add("List", ALL);

        SyncPreview preview = preview(h);

        assertEquals(SyncMode.CREATE, preview.mode());
        assertEquals("List (Playlist Bridge)", preview.playlistName());
        assertEquals(List.of(), preview.requiredApprovals());
    }

    @Test
    void movesAPlaylistIdFromOldSessionProgress() {
        Harness h = harness(syncSession(TITLES, "old-id"), TITLES);

        assertEquals(List.of(linked("old-id", null)), h.bridge.getLinks());
        assertNull(h.session().navidromePlaylistId());
    }

    private static <T> CompletableFuture<T> background(Supplier<T> action) {
        return CompletableFuture.supplyAsync(action, THREADS);
    }

    @Test
    void refusesChangesRunsAndOtherSyncsWhileSyncing() {
        Harness h = harness();
        Harness.Gate gate = new Harness.Gate();
        h.navidrome.beforeWrite = gate;
        String previewId = preview(h).previewId();
        CompletableFuture<SyncResult> running = background(() -> h.bridge.sync(previewId, NO_APPROVALS));
        gate.awaitEntry();

        assertTrue(h.bridge.isRunning());
        assertTrue(h.bridge.isSyncing());
        assertTrue(h.bridge.isActiveBusy());
        refused(409, () -> h.bridge.sync("x", NO_APPROVALS));
        refused(409, () -> preview(h));
        refused(409, () -> h.bridge.confirm("x", Harness.NONE));
        refused(409, () -> h.bridge.resume());
        refused(409, () -> h.bridge.retrySearch("x"));
        refused(409, () -> h.bridge.importAndMatch("sp-list", "x"));
        assertTrue(refused(409, () -> h.bridge.skipAlbumGroup("x", true)).getMessage().contains("being synced"));

        gate.release();
        running.join();
        assertFalse(h.bridge.isRunning());
        assertFalse(h.bridge.isSyncing());
        assertEquals(1, h.navidrome.writes.size());
    }

    @Test
    void refusesAPreviewAndASyncDuringALidarrRun() {
        Harness h = harness();
        List<Runnable> queued = new ArrayList<>();
        h.runner = queued::add;
        h.bridge.resume();

        assertFalse(h.bridge.isSyncing());
        assertTrue(refused(409, () -> preview(h)).getMessage().contains("being requested"));
        refused(409, () -> h.bridge.sync("x", NO_APPROVALS));

        queued.forEach(Runnable::run);
        h.bridge.waitForRun();
        assertFalse(h.bridge.isRunning());
    }

    @Test
    void dropsAPreviewThatWasOvertakenByASync() {
        Harness h = harness();
        String previewId = preview(h).previewId();
        Harness.Gate gate = new Harness.Gate();
        AtomicBoolean held = new AtomicBoolean();
        var search = h.navidrome.search;
        h.navidrome.search = query -> {
            if (held.compareAndSet(false, true)) {
                gate.run();
            }
            return search.apply(query);
        };
        CompletableFuture<SyncPreview> overtaken = background(() -> preview(h));
        gate.awaitEntry();

        h.bridge.sync(previewId, NO_APPROVALS);
        gate.release();

        CompletionException error = assertThrows(CompletionException.class, overtaken::join);
        assertEquals(409, ((BridgeException) error.getCause()).status());
    }

    @Test
    void doesNothingOnItsOwn() {
        Harness h = harness(List.of("Alpha"));

        preview(h);
        h.bridge.pollAlbumStatus();

        assertEquals(List.of(), h.navidrome.writes);
    }
}
