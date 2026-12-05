package org.hoohoot.bridge.domain;

import static org.hoohoot.bridge.domain.LidarrFixtures.album;
import static org.hoohoot.bridge.domain.LidarrFixtures.artist;
import static org.hoohoot.bridge.domain.LidarrFixtures.candidate;
import static org.hoohoot.bridge.domain.LidarrFixtures.group;
import static org.hoohoot.bridge.domain.LidarrFixtures.session;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class AlbumOwnerTest {

    private static PlaylistSession shared() {
        return session(List.of(group("a", candidate("rg-1", null, "Nujabes / fat jon", "Album", null))));
    }

    private static FakeLidarr known(String artistMbId) {
        FakeLidarr lidarr = new FakeLidarr();
        lidarr.lookups.put("rg-1",
                LidarrFixtures.withArtist(album(0, 0, "rg-1"), artist(0, artistMbId, "Nujabes", true)));
        return lidarr;
    }

    @Test
    void plansTheAlbumUnderTheArtistLidarrNames() {
        FakeLidarr lidarr = known("ar-1");

        ConfirmSummary summary = ConfirmSummaries.build(shared(), lidarr);

        PlannedAlbum planned = summary.albums().getFirst();
        assertEquals(PlanAction.ADD_ARTIST_AND_SEARCH, planned.action());
        assertEquals("ar-1", planned.artistMbId());
        assertEquals("Nujabes", planned.artistName());
        assertEquals(List.of("Nujabes"), summary.artistsToAdd().stream().map(PlannedArtist::artistName).toList());
        assertEquals(List.of(), lidarr.writes);
    }

    @Test
    void usesTheArtistThatIsAlreadyInLidarr() {
        FakeLidarr lidarr = known("ar-1");
        lidarr.artists.add(artist(1, "ar-1"));
        lidarr.albums.add(album(11, 1, "rg-1"));

        PlannedAlbum planned = ConfirmSummaries.build(shared(), lidarr).albums().getFirst();

        assertEquals(PlanAction.SEARCH_EXISTING, planned.action());
        assertEquals(11, planned.lidarrAlbumId());
    }

    @Test
    void neverAddsVariousArtists() {
        PlannedAlbum planned = ConfirmSummaries.build(shared(), known(AlbumOwner.VARIOUS_ARTISTS_MBID)).albums().getFirst();

        assertEquals(PlanAction.BLOCKED, planned.action());
        assertTrue(planned.reason().contains("Various Artists"));
    }

    @Test
    void blocksWhenTheLookupFailsStopsOnALoginErrorAndDoesNotLookUpAKnownArtist() {
        FakeLidarr lidarr = known("ar-1");
        lidarr.failures.put("lookupAlbum", LidarrException.Kind.UNKNOWN);
        assertTrue(ConfirmSummaries.build(shared(), lidarr).albums().getFirst().reason().contains("could not look up"));
        lidarr.failures.put("lookupAlbum", LidarrException.Kind.AUTHENTICATION);
        assertThrows(LidarrException.class, () -> ConfirmSummaries.build(shared(), lidarr));

        FakeLidarr single = new FakeLidarr();
        ConfirmSummaries.build(session(List.of(group("a", candidate("rg-1")))), single);
        assertFalse(single.calls.contains("lookupAlbum"));
    }

    @Test
    void changesThePlanIdWhenLidarrNamesAnotherArtist() {
        FakeLidarr lidarr = known("ar-1");
        String before = ConfirmSummaries.build(shared(), lidarr).planId();
        lidarr.lookups.put("rg-1", LidarrFixtures.withArtist(album(0, 0, "rg-1"), artist(0, "ar-2")));

        assertNotEquals(before, ConfirmSummaries.build(shared(), lidarr).planId());
    }
}
