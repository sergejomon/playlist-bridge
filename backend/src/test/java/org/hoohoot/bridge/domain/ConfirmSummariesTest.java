package org.hoohoot.bridge.domain;

import static org.hoohoot.bridge.domain.Fixtures.song;
import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.hoohoot.bridge.domain.LidarrFixtures.album;
import static org.hoohoot.bridge.domain.LidarrFixtures.artist;
import static org.hoohoot.bridge.domain.LidarrFixtures.candidate;
import static org.hoohoot.bridge.domain.LidarrFixtures.group;
import static org.hoohoot.bridge.domain.LidarrFixtures.metadataProfile;
import static org.hoohoot.bridge.domain.LidarrFixtures.queueItem;
import static org.hoohoot.bridge.domain.LidarrFixtures.session;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ConfirmSummariesTest {

    private static FakeLidarr populated() {
        FakeLidarr lidarr = new FakeLidarr();
        lidarr.artists.add(artist(1, "ar-1", "Name ar-1", false));
        lidarr.albums.addAll(List.of(album(11, 1, "done", 10), album(12, 1, "queued"), album(13, 1, "partial", 4, true)));
        lidarr.queue.add(queueItem(12));
        return lidarr;
    }

    private static List<AlbumGroup> groups() {
        return List.of(
                group("a", candidate("done")),
                group("b", candidate("queued")),
                group("c", candidate("partial")),
                group("d", candidate("new", "ar-2")));
    }

    private static List<PlanAction> actions(ConfirmSummary summary) {
        return summary.albums().stream().map(PlannedAlbum::action).toList();
    }

    @Test
    void givesEachAlbumOneActionAndListsWhatNeedsApproval() {
        FakeLidarr lidarr = populated();

        ConfirmSummary summary = ConfirmSummaries.build(session(groups()), lidarr);

        assertEquals(List.of("done", "queued", "partial", "new"),
                summary.albums().stream().map(PlannedAlbum::musicbrainzId).toList());
        assertEquals(List.of(PlanAction.ALREADY_COMPLETE, PlanAction.ALREADY_DOWNLOADING, PlanAction.SEARCH_EXISTING,
                PlanAction.ADD_ARTIST_AND_SEARCH), actions(summary));
        assertEquals(List.of(new PlannedArtist("ar-2", "Artist ar-2", new PlannedArtist.RootFolder(1, "/music/"),
                new NamedId(2, "Lossless"), new NamedId(3, "Chosen"))), summary.artistsToAdd());
        assertEquals(List.of(new ConfirmSummary.UnmonitoredArtist(1, "Artist ar-1", List.of("partial"))),
                summary.unmonitoredArtists());
        assertEquals(List.of("partial"),
                summary.existingAlbums().stream().map(ConfirmSummary.ExistingAlbum::musicbrainzId).toList());
        PlannedAlbum partial = summary.albums().get(2);
        assertEquals(new PlannedAlbum.MetadataProfile(1, "Own", PlannedAlbum.ProfileSource.ARTIST),
                partial.metadataProfile());
        assertEquals(4, partial.trackFileCount());
        assertEquals(10, partial.totalTrackCount());
        assertTrue(String.join(" ", summary.warnings()).contains("its own metadata profile \"Own\""));
        assertEquals(List.of(), lidarr.writes);
    }

    @Test
    void treatsMissingStatisticsAsUnknownNotComplete() {
        FakeLidarr lidarr = populated();
        lidarr.albums.set(0, new LidarrAlbum(11, "done", "done", 1, false, 1, null, null, null, null));

        ConfirmSummary summary = ConfirmSummaries.build(session(List.of(group("a", candidate("done")))), lidarr);

        assertEquals(PlanAction.SEARCH_EXISTING, summary.albums().getFirst().action());
    }

    static Stream<Arguments> blockedGroups() {
        return Stream.of(
                Arguments.of(Named.of("no choice", group("a", null)), "Album choice is required"),
                Arguments.of(Named.of("no artist ID", group("a", candidate("x", null))), "Lidarr does not know this release"),
                Arguments.of(Named.of("a Various Artists release",
                        group("a", candidate("x", null, "Various Artists", "Album", null))), "Various Artists"),
                Arguments.of(Named.of("a refused type",
                        group("a", candidate("x", "ar-9", "Artist ar-9", "EP", null))), "does not allow the type EP"),
                Arguments.of(Named.of("a refused secondary type",
                        group("a", candidate("x", "ar-9", "Artist ar-9", "Album", List.of("Live")))), "secondary type Live"));
    }

    @ParameterizedTest
    @MethodSource("blockedGroups")
    void blocks(AlbumGroup entry, String reason) {
        FakeLidarr lidarr = new FakeLidarr();

        PlannedAlbum planned = ConfirmSummaries.build(session(List.of(entry)), lidarr).albums().getFirst();

        assertEquals(PlanAction.BLOCKED, planned.action());
        assertTrue(planned.reason().contains(reason), planned.reason());
        assertEquals(List.of(), lidarr.writes);
    }

    @Test
    void usesTheMetadataProfileOfAnExistingArtist() {
        FakeLidarr lidarr = populated();
        lidarr.albums.add(album(14, 1, "ep"));
        PlaylistSession state = session(List.of(group("a", candidate("ep", "ar-1", "Artist ar-1", "EP", null))));

        assertEquals(PlanAction.SEARCH_EXISTING, ConfirmSummaries.build(state, lidarr).albums().getFirst().action());

        lidarr.metadataProfiles.set(0, metadataProfile(1, "Own", "Album"));
        assertEquals(PlanAction.BLOCKED, ConfirmSummaries.build(state, lidarr).albums().getFirst().action());
    }

    @Test
    void blocksAnInaccessibleRootFolderForNewAndExistingArtists() {
        FakeLidarr lidarr = populated();
        lidarr.rootFolders.set(0, new LidarrRootFolder(1, "Music", "/music/", false, null));

        ConfirmSummary summary = ConfirmSummaries.build(session(groups()), lidarr);

        assertEquals(List.of(PlanAction.ALREADY_COMPLETE, PlanAction.ALREADY_DOWNLOADING, PlanAction.BLOCKED,
                PlanAction.BLOCKED), actions(summary));
        assertTrue(summary.albums().get(3).reason().contains("not accessible"));
    }

    @Test
    void listsAnAlbumChosenBySeveralGroupsOnce() {
        PlaylistSession state = session(List.of(group("a", candidate("rg-1")), group("b", candidate("rg-1"))));

        ConfirmSummary summary = ConfirmSummaries.build(state, new FakeLidarr());

        assertEquals(1, summary.albums().size());
        assertEquals(List.of("a", "b"), summary.albums().getFirst().groupIds());
        assertEquals(1, summary.artistsToAdd().size());
    }

    private static TrackMatch match(int position, TrackMatch.Confidence confidence, Boolean doubtful, Boolean accepted) {
        return new TrackMatch(position, track().build(), song().build(), confidence, null, null, doubtful, accepted);
    }

    @Test
    void countsMatchesAndWarnsAboutUndecidedDoubtfulOnesWithoutBlocking() {
        PlaylistSession state = session(
                List.of(group("a", candidate("rg-1")), LidarrFixtures.with(group("b", null), null, true)),
                List.of(
                        match(0, TrackMatch.Confidence.HIGH, null, null),
                        match(1, TrackMatch.Confidence.LOW, true, null),
                        match(2, TrackMatch.Confidence.LOW, true, false)),
                3);

        ConfirmSummary summary = ConfirmSummaries.build(state, new FakeLidarr());

        assertEquals(1, summary.matchedCount());
        assertEquals(1, summary.undecidedCount());
        assertEquals(1, summary.rejectedCount());
        assertEquals(1, summary.skippedGroupCount());
        assertTrue(String.join(" ", summary.warnings()).contains("undecided"));
        assertEquals(List.of(PlanAction.ADD_ARTIST_AND_SEARCH), actions(summary));
    }

    @Test
    void keepsThePlanIdStableAndChangesItForChoicesOptionsAndLidarrState() {
        FakeLidarr lidarr = populated();
        List<AlbumGroup> groups = new ArrayList<>(groups());
        int[] profile = {3};
        Supplier<String> planId = () -> ConfirmSummaries.build(session(groups, List.of(), profile[0]), lidarr).planId();
        List<String> seen = new ArrayList<>(List.of(planId.get()));
        assertEquals(seen.getFirst(), planId.get());
        lidarr.rootFolders.set(0, new LidarrRootFolder(1, "Music", "/music/", true, 1L));
        assertEquals(seen.getFirst(), planId.get());

        List<Runnable> changes = List.of(
                () -> groups.set(0, LidarrFixtures.with(groups.get(0), "done", true)),
                () -> groups.set(1, LidarrFixtures.with(groups.get(1), null, null)),
                () -> profile[0] = 1,
                () -> lidarr.artists.set(0, artist(1, "ar-1", "Name ar-1", true)),
                () -> lidarr.albums.set(2, album(13, 1, "partial", 4, false)),
                () -> lidarr.albums.set(2, album(13, 1, "partial", 5, false)),
                () -> lidarr.queue.add(queueItem(13)),
                () -> lidarr.rootFolders.set(0, new LidarrRootFolder(1, "Music", "/other/", true, 1L)),
                () -> lidarr.metadataProfiles.set(0, metadataProfile(1, "Own", "Album")),
                () -> lidarr.artists.add(artist(2, "ar-2")));
        for (Runnable change : changes) {
            change.run();
            seen.add(planId.get());
        }

        assertEquals(seen.size(), new HashSet<>(seen).size());
        assertEquals(List.of(), lidarr.writes);
    }
}
