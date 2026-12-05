package org.hoohoot.bridge.domain;

import static org.hoohoot.bridge.domain.LidarrFixtures.album;
import static org.hoohoot.bridge.domain.LidarrFixtures.artist;
import static org.hoohoot.bridge.domain.LidarrFixtures.candidate;
import static org.hoohoot.bridge.domain.LidarrFixtures.group;
import static org.hoohoot.bridge.domain.LidarrFixtures.queueItem;
import static org.hoohoot.bridge.domain.LidarrFixtures.session;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class LidarrChecksTest {

    private static FakeLidarr library() {
        FakeLidarr lidarr = new FakeLidarr();
        lidarr.artists.add(artist(1, "ar-1"));
        lidarr.albums.addAll(List.of(album(11, 1, "full", 10), album(12, 1, "some", 4), album(13, 1, "none"),
                album(14, 1, "busy")));
        lidarr.queue.add(queueItem(14));
        return lidarr;
    }

    @Test
    void saysWhatLidarrHasForEveryChosenReleaseSkippedOnesIncludedAndWritesNothing() {
        FakeLidarr lidarr = library();
        List<AlbumGroup> groups = new ArrayList<>(Stream.of("full", "some", "none", "busy", "absent")
                .map(id -> group(id, candidate(id)))
                .toList());
        groups.set(0, LidarrFixtures.with(groups.get(0), "full", true));
        groups.add(group("unknown-artist", candidate("x", null)));
        groups.add(group("open", null));

        List<LidarrCheck> checks = LidarrChecks.check(session(groups), lidarr);

        assertEquals(List.of(
                        "full DOWNLOADED", "some PARTIAL", "none NOT_DOWNLOADED", "busy DOWNLOADING",
                        "absent NOT_DOWNLOADED", "unknown-artist UNKNOWN"),
                checks.stream().map(c -> c.groupId() + " " + c.state()).toList());
        assertEquals(List.of(), lidarr.writes);
    }

    @Test
    void reportsOneUnreadableArtistWithoutFailingTheRest() {
        FakeLidarr lidarr = library();
        lidarr.brokenArtist = "ar-broken";

        List<LidarrCheck> checks = LidarrChecks.check(
                session(List.of(group("a", candidate("x", "ar-broken")), group("b", candidate("full")))), lidarr);

        assertEquals(List.of(LidarrCheckState.UNKNOWN, LidarrCheckState.DOWNLOADED),
                checks.stream().map(LidarrCheck::state).toList());
    }
}
