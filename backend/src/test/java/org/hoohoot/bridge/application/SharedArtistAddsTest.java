package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.domain.LidarrFixtures.candidate;
import static org.hoohoot.bridge.domain.LidarrFixtures.group;
import static org.hoohoot.bridge.domain.LidarrFixtures.session;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.UnaryOperator;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.AlbumRequestStatus;
import org.hoohoot.bridge.domain.AlbumRequestStep;
import org.hoohoot.bridge.domain.LidarrException.Kind;
import org.hoohoot.bridge.domain.LidarrOptionIds;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.junit.jupiter.api.Test;

class SharedArtistAddsTest {

    private static final String UNKNOWN = "The result of adding this artist is unknown. Resume to check again.";

    private final FakeLidarr lidarr = new FakeLidarr();
    private final Lock writes = new ReentrantLock();
    private final ArtistAdds adds = new ArtistAdds();

    private Harness user(PlaylistSession session) {
        return new Harness(lidarr, writes, new MemoryStore(session), adds, UnaryOperator.identity());
    }

    private static PlaylistSession wanting(String musicbrainzId) {
        return session(List.of(group("a", candidate(musicbrainzId))));
    }

    private static PlaylistSession queued(String musicbrainzId) {
        PlaylistSession base = wanting(musicbrainzId);
        AlbumRequest request = new AlbumRequest(musicbrainzId, "Album", "Artist", "ar-1", AlbumRequestStatus.PENDING,
                AlbumRequestStep.QUEUED, new LidarrOptionIds("/music/", 2, 3), null, null, null, null, null, null,
                null, null, null, null, null, null, null);
        return new PlaylistSession(base.spotifyPlaylistId(), base.spotifyPlaylistName(), base.tracks(), null,
                base.matches(), base.albumGroups(), List.of(request), null, 1, 2, 3, null, null);
    }

    @Test
    void doesNotResendTheUnknownAddOfAnotherUser() {
        Harness first = user(wanting("rg-1"));
        Harness second = user(wanting("rg-1"));
        String planId = second.planId();
        lidarr.fail("addArtist", Kind.UNKNOWN);
        first.confirm();

        second.bridge.confirm(planId, Harness.NONE);
        second.bridge.waitForRun();
        second.resume();

        assertEquals(1, lidarr.written("addArtist").size());
        assertEquals(UNKNOWN, second.requests().getFirst().message());

        first.resume();

        assertEquals(2, lidarr.written("addArtist").size());
    }

    @Test
    void forgetsAnUnknownAddAfterTheWaitingTime() {
        Harness first = user(wanting("rg-1"));
        Harness second = user(queued("rg-1"));
        lidarr.fail("addArtist", Kind.UNKNOWN);
        first.confirm();
        second.clock.advance(Duration.ofMinutes(10));

        second.resume();

        assertEquals(2, lidarr.written("addArtist").size());
        assertEquals(AlbumRequestStatus.SEARCHING, second.requests().getFirst().status());
    }

    @Test
    void waitsForAnArtistThatAnotherUserHasJustAdded() {
        Harness first = user(wanting("rg-9"));
        Harness second = user(queued("rg-9"));
        first.confirm();

        second.resume();

        assertEquals(1, lidarr.written("addArtist").size());
        assertEquals(AlbumRequestStatus.WAITING_FOR_LIDARR, second.requests().getFirst().status());
        assertEquals(first.clock.waits.size(), second.clock.waits.size());
    }

    @Test
    void doesNotWaitForAnArtistThatWasAddedLongAgo() {
        Harness first = user(wanting("rg-9"));
        Harness second = user(queued("rg-9"));
        first.confirm();
        second.clock.advance(Duration.ofMinutes(10));

        second.resume();

        assertEquals(AlbumRequestStatus.FAILED, second.requests().getFirst().status());
        assertEquals(List.of(), second.clock.waits);
    }
}
