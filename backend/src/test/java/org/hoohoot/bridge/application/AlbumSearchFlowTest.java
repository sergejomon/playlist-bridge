package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.application.Harness.refused;
import static org.hoohoot.bridge.domain.Fixtures.song;
import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.hoohoot.bridge.domain.AlbumCandidate;
import org.hoohoot.bridge.domain.AlbumGroup;
import org.hoohoot.bridge.domain.Edition;
import org.hoohoot.bridge.domain.ReleaseTrack;
import org.hoohoot.bridge.domain.SearchMode;
import org.hoohoot.bridge.domain.SearchRequest;
import org.hoohoot.bridge.domain.SongState;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.hoohoot.bridge.domain.SpotifyTrack;
import org.hoohoot.bridge.domain.TrackList;
import org.junit.jupiter.api.Test;

class AlbumSearchFlowTest {

    private static final SpotifyTrack T1 = track().id("t1").name("Alpha").albumId("alb-1").isrc("USAAA0000001").build();
    private static final SpotifyTrack T2 = track().id("t2").name("Beta").albumId("alb-1").build();
    private static final SpotifyTrack T3 = track().id("t3").name("Gamma").albumId("alb-1").isrc("USAAA0000003").build();

    private static AlbumCandidate release(String id) {
        return new AlbumCandidate(id, "Other", "Artist", null, null, "Album", null, null, List.of(), null);
    }

    private static Harness with(SpotifyTrack... tracks) {
        Harness h = new Harness();
        h.spotify.tracks = id -> new SpotifyPlaylistTracks(List.of(tracks), 0);
        h.navidrome.songs.clear();
        h.bridge.importAndMatch("pl", "List");
        return h;
    }

    private static AlbumGroup first(Harness h) {
        return h.session().albumGroups().getFirst();
    }

    private static List<String> ids(AlbumGroup group) {
        return group.candidates().stream().map(AlbumCandidate::musicbrainzId).toList();
    }

    @Test
    void searchesByIsrcThenByRecordingTextOnlyForTracksTheIsrcSearchDidNotFind() {
        Harness h = with(T1, T2, T3);
        h.musicbrainz.byIsrc = isrc -> isrc.equals("USAAA0000001") ? List.of(release("rg-1")) : List.of();

        h.bridge.searchAlbumCandidates("alb-1");

        assertEquals(List.of("USAAA0000001", "USAAA0000003"), h.musicbrainz.isrcSearches);
        assertEquals(List.of("Artist|Beta", "Artist|Gamma"), h.musicbrainz.recordingSearches);
        assertEquals(List.of(), h.musicbrainz.releaseGroupSearches);
    }

    @Test
    void searchesOnlyTheChosenSongByCodeAndByName() {
        Harness h = with(T1, T2, T3);
        h.musicbrainz.byIsrc = isrc -> List.of(release("rg-1"));

        h.bridge.searchAlbumCandidates("alb-1", new SearchRequest(SearchMode.SONG, "t3", null, null, null, null));

        assertEquals(List.of("USAAA0000003"), h.musicbrainz.isrcSearches);
        assertEquals(List.of("Artist|Gamma"), h.musicbrainz.recordingSearches);
        assertEquals(List.of(), h.musicbrainz.releaseGroupSearches);
        refused(400, () -> h.bridge.searchAlbumCandidates("alb-1",
                new SearchRequest(SearchMode.SONG, "absent", null, null, null, null)));
    }

    @Test
    void usesTheEditedTextsAndNeverTheCodeOfTheOriginalSong() {
        Harness h = with(T1);
        h.musicbrainz.recordings = (artist, title) -> List.of(release("rg-1"));

        h.bridge.searchAlbumCandidates("alb-1", new SearchRequest(SearchMode.SONG, "t1", "Else", "Other", null, null));
        h.bridge.searchAlbumCandidates("alb-1", new SearchRequest(SearchMode.ALBUM, null, "", null, "Best of", null));

        assertEquals(List.of(), h.musicbrainz.isrcSearches);
        assertEquals(List.of("Else|Other"), h.musicbrainz.recordingSearches);
        assertEquals(List.of("|Best of"), h.musicbrainz.releaseGroupSearches);
    }

    @Test
    void loadsTheSongsOfAReleaseAndRecordsWhatItProves() {
        Harness h = with(T1, T2, T3);
        h.musicbrainz.releaseGroups = (artist, album) -> List.of(release("rg-1"));
        h.musicbrainz.editions = List.of(new Edition("e1", "Album", null, null, null, null, true));
        h.musicbrainz.releaseTracks = List.of(
                new ReleaseTrack(1, "1", "Other name", "X", null, List.of("USAAA0000001")),
                new ReleaseTrack(1, "2", "Beta", "Artist", null, List.of()));
        h.bridge.searchAlbumCandidates("alb-1", new SearchRequest(SearchMode.ALBUM, null, null, null, null, null));

        TrackList list = h.bridge.loadTrackList("alb-1", "rg-1", null);

        assertEquals(List.of(SongState.FOUND, SongState.PROBABLE, SongState.NOT_FOUND),
                list.songs().stream().map(TrackList.Song::state).toList());
        assertEquals(List.of(new TrackList.SongMatch("t1", SongState.FOUND)), list.tracks().getFirst().matches());
        assertEquals(List.of("t1"), first(h).candidates().getFirst().matchedTrackIds());
        assertEquals(List.of("t2"), first(h).candidates().getFirst().probableTrackIds());
        refused(400, () -> h.bridge.loadTrackList("alb-1", "unlisted", null));
        refused(400, () -> h.bridge.loadTrackList("alb-1", "rg-1", "e9"));
    }

    @Test
    void keepsTheOldCandidatesAndChoiceWhenOneLookupFails() {
        Harness h = with(T1, T2);
        h.musicbrainz.releaseGroups = (artist, album) -> List.of(release("X"));
        h.bridge.searchAlbumCandidates("alb-1");
        h.bridge.selectCandidate("alb-1", "X");
        h.musicbrainz.releaseGroups = (artist, album) -> {
            throw new IllegalStateException("MusicBrainz API error: 503");
        };

        assertEquals("MusicBrainz API error: 503", assertThrows(IllegalStateException.class,
                () -> h.bridge.searchAlbumCandidates("alb-1")).getMessage());

        assertEquals(List.of("X"), ids(first(h)));
        assertEquals("X", first(h).selectedCandidateId());
    }

    private static CompletableFuture<BridgeException> heldSearch(Harness h, Harness.Gate gate) {
        AtomicBoolean held = new AtomicBoolean();
        h.musicbrainz.releaseGroups = (artist, album) -> {
            if (held.compareAndSet(false, true)) {
                gate.run();
            }
            return List.of(release("X"));
        };
        CompletableFuture<BridgeException> pending = CompletableFuture.supplyAsync(
                () -> refused(409, () -> h.bridge.searchAlbumCandidates("alb-1")));
        gate.awaitEntry();
        return pending;
    }

    @Test
    void changesNothingAndFailsWhenANewImportHappensDuringTheSearch() {
        Harness h = with(T1, T2);
        Harness.Gate gate = new Harness.Gate();
        CompletableFuture<BridgeException> pending = heldSearch(h, gate);

        h.bridge.importAndMatch("pl", "Another import");
        gate.release();
        pending.join();

        assertEquals(List.of(), first(h).candidates());
        assertNull(first(h).selectedCandidateId());
    }

    @Test
    void changesNothingAndFailsWhenTheGroupIsRemovedDuringTheSearch() {
        Harness h = with(T1, T2);
        Harness.Gate gate = new Harness.Gate();
        CompletableFuture<BridgeException> pending = heldSearch(h, gate);
        h.navidrome.songs.add(song().id("n1").title("Alpha").build());
        h.navidrome.songs.add(song().id("n2").title("Beta").build());

        h.bridge.rematchMissing();
        gate.release();

        assertTrue(pending.join().getMessage().contains("album group changed"));
        assertEquals(List.of(), h.session().albumGroups());
    }

    @Test
    void searchesAgainAfterARestartFromSavedProgress() {
        Harness h = with(T1, T2);
        h.musicbrainz.releaseGroups = (artist, album) -> List.of(release("X"));
        h.bridge.searchAlbumCandidates("alb-1");
        h.bridge.selectCandidate("alb-1", "X");
        Harness restarted = new Harness(h.store.sessions.get("pl"));
        restarted.musicbrainz.releaseGroups = (artist, album) -> List.of(release("X"));

        AlbumGroup group = restarted.bridge.searchAlbumCandidates("alb-1");

        assertEquals(List.of("X"), ids(group));
        assertEquals("X", group.selectedCandidateId());
    }

    @Test
    void rejectsACandidateThatIsNotListedAndClearsTheChoiceOnNull() {
        Harness h = with(T1, T2);
        h.musicbrainz.releaseGroups = (artist, album) -> List.of(release("X"));
        h.bridge.searchAlbumCandidates("alb-1");

        assertTrue(refused(400, () -> h.bridge.selectCandidate("alb-1", "nope")).getMessage()
                .contains("not in the candidate list"));

        h.bridge.selectCandidate("alb-1", "X");
        assertNull(h.bridge.selectCandidate("alb-1", null).selectedCandidateId());
    }

    @Test
    void answers400ForAnUnknownGroup() {
        Harness h = with(T1, T2);

        refused(400, () -> h.bridge.searchAlbumCandidates("missing"));
        refused(400, () -> h.bridge.selectCandidate("missing", null));
        refused(400, () -> h.bridge.skipAlbumGroup("missing", true));
    }

    @Test
    void skipsAGroupAndCanUndoTheSkipWhileKeepingTheChoice() {
        Harness h = with(T1, T2);
        h.musicbrainz.releaseGroups = (artist, album) -> List.of(release("X"));
        h.bridge.searchAlbumCandidates("alb-1");
        h.bridge.selectCandidate("alb-1", "X");

        AlbumGroup skipped = h.bridge.skipAlbumGroup("alb-1", true);
        AlbumGroup restored = h.bridge.skipAlbumGroup("alb-1", false);

        assertEquals(true, skipped.skipped());
        assertEquals("X", skipped.selectedCandidateId());
        assertEquals(false, restored.skipped());
        assertEquals("X", restored.selectedCandidateId());
    }

    private static AlbumCandidate by(String id, String artist, String type) {
        return new AlbumCandidate(id, "Title " + id, artist, null, null, type, null, null, List.of(), null);
    }

    private static SearchRequest artistSearch(String artist) {
        return new SearchRequest(SearchMode.ARTIST, null, artist, null, null, null);
    }

    private static SearchRequest reference(String text) {
        return new SearchRequest(SearchMode.MBID, null, null, null, null, text);
    }

    @Test
    void listsTheReleaseGroupsOfTheArtistWithAlbumsFirst() {
        Harness h = with(T1);
        h.musicbrainz.artistGroups = artist -> List.of(
                by("single", "Artist", "Single"), by("ep", "Artist", "EP"), by("album", "Artist", "Album"));

        AlbumGroup group = h.bridge.searchAlbumCandidates("alb-1", artistSearch(null));

        assertEquals(List.of("album", "ep", "single"), ids(group));
        assertEquals(List.of(first(h).artistName()), h.musicbrainz.artistSearches);
        assertEquals(new AlbumGroup.LastSearch(SearchMode.ARTIST, 3), group.lastSearch());
        assertNull(group.selectedCandidateId());
        assertTrue(h.musicbrainz.recordingSearches.stream().noneMatch(search -> search.startsWith("Other")));
        assertTrue(h.musicbrainz.isrcSearches.isEmpty());
        assertTrue(h.musicbrainz.releaseGroupSearches.isEmpty());
    }

    @Test
    void choosesTheOnlyReleaseOfAnArtistButNeverVariousArtists() {
        Harness h = with(T1);
        h.musicbrainz.artistGroups = artist -> List.of(by("various", "Various Artists", "Album"));
        assertNull(h.bridge.searchAlbumCandidates("alb-1", artistSearch("Compilers")).selectedCandidateId());
        h.musicbrainz.artistGroups = artist -> List.of(by("only", "Artist", "Album"));

        AlbumGroup group = h.bridge.searchAlbumCandidates("alb-1", artistSearch("Artist"));

        assertEquals("only", group.selectedCandidateId());
        assertEquals(List.of("Compilers", "Artist"), h.musicbrainz.artistSearches);
    }

    private static final String MBID = "0b1c2d3e-0000-4000-8000-00000000abcd";

    @Test
    void looksUpAReleaseGroupLinkAndAReleaseLink() {
        Harness h = with(T1);
        h.musicbrainz.groups = id -> Optional.of(by("rg-group", "Artist", "Album"));
        h.musicbrainz.groupsOfReleases = id -> Optional.of(by("rg-release", "Artist", "Album"));

        AlbumGroup group = h.bridge.searchAlbumCandidates("alb-1",
                reference("https://musicbrainz.org/release-group/" + MBID));

        assertEquals("rg-group", group.selectedCandidateId());
        assertEquals(new AlbumGroup.LastSearch(SearchMode.MBID, 1), group.lastSearch());
        assertTrue(h.musicbrainz.releaseLookups.isEmpty());

        AlbumGroup released = h.bridge.searchAlbumCandidates("alb-1",
                reference(" https://beta.musicbrainz.org/release/" + MBID.toUpperCase() + "/cover-art "));

        assertTrue(ids(released).contains("rg-release"));
        assertEquals("rg-group", released.selectedCandidateId());
        assertEquals(List.of(MBID), h.musicbrainz.releaseLookups);
        assertEquals(List.of(MBID), h.musicbrainz.groupLookups);
    }

    @Test
    void triesABareIdAsAReleaseGroupAndThenAsARelease() {
        Harness h = with(T1);
        h.musicbrainz.groupsOfReleases = id -> Optional.of(by("rg-release", "Artist", "Album"));

        AlbumGroup group = h.bridge.searchAlbumCandidates("alb-1", reference(MBID));

        assertEquals(List.of("rg-release"), ids(group));
        assertEquals(List.of(MBID), h.musicbrainz.groupLookups);
        assertEquals(List.of(MBID), h.musicbrainz.releaseLookups);
    }

    @Test
    void recordsThatAnUnknownIdFoundNothing() {
        Harness h = with(T1);

        AlbumGroup group = h.bridge.searchAlbumCandidates("alb-1", reference(MBID));

        assertEquals(new AlbumGroup.LastSearch(SearchMode.MBID, 0), group.lastSearch());
    }

    @Test
    void refusesTextThatIsNoReference() {
        Harness h = with(T1);

        refused(400, () -> h.bridge.searchAlbumCandidates("alb-1", reference("Dummy")));
        refused(400, () -> h.bridge.searchAlbumCandidates("alb-1", reference(null)));

        assertTrue(h.musicbrainz.groupLookups.isEmpty());
    }
}
