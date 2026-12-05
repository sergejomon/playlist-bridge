package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.UnaryOperator;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.Approvals;
import org.hoohoot.bridge.domain.LidarrOptions;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.SyncApprovals;
import org.hoohoot.bridge.domain.SyncResult;
import org.junit.jupiter.api.function.Executable;

final class Harness {

    static final Approvals NONE = new Approvals(List.of(), List.of());

    static final SyncApprovals NO_APPROVALS = new SyncApprovals(null, null, null, null);

    static final class Clock implements RunClock {
        private Instant time = Instant.parse("2026-05-01T00:00:00Z");
        final List<Duration> waits = Collections.synchronizedList(new ArrayList<>());

        @Override
        public synchronized Instant now() {
            return time;
        }

        @Override
        public void pause(Duration duration) {
            waits.add(duration);
            advance(duration);
        }

        synchronized void advance(Duration duration) {
            time = time.plus(duration);
        }
    }

    static final class Gate implements Runnable {
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch released = new CountDownLatch(1);

        @Override
        public void run() {
            entered.countDown();
            await(released);
        }

        void awaitEntry() {
            await(entered);
        }

        void release() {
            released.countDown();
        }

        private static void await(CountDownLatch latch) {
            try {
                assertTrue(latch.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    final FakeLidarr lidarr;
    final MemoryStore store;
    final FakeServices.Spotify spotify = new FakeServices.Spotify();
    final FakeServices.Navidrome navidrome = new FakeServices.Navidrome();
    final FakeServices.MusicBrainz musicbrainz = new FakeServices.MusicBrainz();
    final Clock clock = new Clock();
    final BridgeService bridge;
    volatile Executor runner = task -> Thread.ofVirtual().start(task);

    Harness(PlaylistSession... sessions) {
        this(new FakeLidarr(), sessions);
    }

    Harness(FakeLidarr lidarr, PlaylistSession... sessions) {
        this(lidarr, new ReentrantLock(), new MemoryStore(sessions));
    }

    Harness(FakeLidarr lidarr, Lock lidarrWrites, MemoryStore store) {
        this(lidarr, lidarrWrites, store, new ArtistAdds(), UnaryOperator.identity());
    }

    Harness(FakeLidarr lidarr, Lock lidarrWrites, MemoryStore store, ArtistAdds artistAdds,
            UnaryOperator<LidarrOptions> offered) {
        this.lidarr = lidarr;
        this.store = store;
        this.bridge = new BridgeService(spotify, navidrome, lidarr, musicbrainz, store, lidarrWrites, clock,
                task -> runner.execute(task), offered, artistAdds);
    }

    SyncResult sync() {
        return sync(NO_APPROVALS);
    }

    SyncResult sync(SyncApprovals approvals) {
        return bridge.sync(bridge.previewSync().previewId(), approvals);
    }

    PlaylistSession session() {
        return bridge.getSession().orElseThrow();
    }

    List<AlbumRequest> requests() {
        return session().albumRequests();
    }

    void confirm() {
        confirm(NONE);
    }

    void confirm(Approvals approvals) {
        bridge.confirm(planId(), approvals);
        bridge.waitForRun();
    }

    String planId() {
        return bridge.buildConfirmSummary().planId();
    }

    void resume() {
        bridge.resume();
        bridge.waitForRun();
    }

    void retry(String musicbrainzId) {
        bridge.retrySearch(musicbrainzId);
        bridge.waitForRun();
    }

    static BridgeException refused(int status, Executable action) {
        BridgeException error = assertThrows(BridgeException.class, action);
        assertEquals(status, error.status(), error.getMessage());
        return error;
    }
}
