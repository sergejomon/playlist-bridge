package org.hoohoot.bridge.domain;

import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class AlbumCandidatesTest {

    private static final SpotifyTrack T1 = track().id("t1").name("Alpha").albumId("alb-1").isrc("USAAA0000001").build();
    private static final SpotifyTrack T2 = track().id("t2").name("Beta").albumId("alb-1").build();
    private static final SpotifyTrack T3 = track().id("t3").name("Gamma").albumId("alb-1").isrc("USAAA0000003").build();

    private static final class Candidate {
        String id;
        String name = "Other";
        String artist = "Artist";
        String artistMbId;
        Integer year;
        String type = "Album";
        List<String> secondaryTypes;

        Candidate name(String value) {
            name = value;
            return this;
        }

        Candidate artist(String value) {
            artist = value;
            return this;
        }

        Candidate artistMbId(String value) {
            artistMbId = value;
            return this;
        }

        Candidate year(int value) {
            year = value;
            return this;
        }

        Candidate type(String value) {
            type = value;
            return this;
        }

        Candidate secondary(String value) {
            secondaryTypes = List.of(value);
            return this;
        }

        AlbumCandidate build() {
            return new AlbumCandidate(id, name, artist, artistMbId, year, type, secondaryTypes, null, List.of(), null);
        }
    }

    private static Candidate candidate(String id) {
        Candidate candidate = new Candidate();
        candidate.id = id;
        return candidate;
    }

    private static AlbumGroup group(SpotifyTrack... tracks) {
        List<TrackMatch> matches = Matching.matchTracks(List.of(tracks), Fixtures.library());
        return AlbumGroups.build(matches, List.of()).getFirst();
    }

    private static AlbumGroup byCode(AlbumGroup group, AlbumCandidate... results) {
        Map<String, AlbumCandidate> found = new LinkedHashMap<>();
        for (TrackMatch match : group.tracks()) {
            AlbumCandidates.merge(found, List.of(results), match.spotifyTrack().id(), false);
        }
        return AlbumCandidates.applySearch(group, SearchMode.AUTO, found);
    }

    private static AlbumGroup byAlbum(AlbumGroup group, AlbumCandidate... results) {
        Map<String, AlbumCandidate> found = new LinkedHashMap<>();
        AlbumCandidates.merge(found, List.of(results));
        return AlbumCandidates.applySearch(group, SearchMode.ALBUM, found);
    }

    private static List<String> ids(AlbumGroup group) {
        return group.candidates().stream().map(AlbumCandidate::musicbrainzId).toList();
    }

    @Test
    void mergesCandidatesByReleaseGroupIdJoinsMatchedTracksAndFillsMissingFields() {
        Map<String, AlbumCandidate> found = new LinkedHashMap<>();
        AlbumCandidates.merge(found, List.of(candidate("rg-1").artist("").build()), "t1", false);
        AlbumCandidates.merge(found, List.of(candidate("rg-1").year(2001).artistMbId("artist-1").build()), "t2", true);

        AlbumGroup result = AlbumCandidates.applySearch(group(T1, T2), SearchMode.AUTO, found);

        assertEquals(List.of(new AlbumCandidate("rg-1", "Other", "Artist", "artist-1", 2001, "Album", null, null,
                List.of("t1"), List.of("t2"))), result.candidates());
    }

    @Test
    void sortsByMatchedTracksThenEqualTitleThenTypeThenYearThenId() {
        Map<String, AlbumCandidate> found = new LinkedHashMap<>();
        AlbumCandidates.merge(found, Stream.of(
                        candidate("A").type("Single").year(2000),
                        candidate("B").type("EP").year(2010),
                        candidate("C").name("Album").type("Single").year(2005),
                        candidate("I").year(1985),
                        candidate("D").year(1990),
                        candidate("mb-a").year(2000),
                        candidate("mb-z").year(2000),
                        candidate("E").type("EP").year(1980),
                        candidate("F").type("Single").year(1975),
                        candidate("G").secondary("Live").year(1970),
                        candidate("H").type(null).year(1960))
                .map(Candidate::build)
                .toList(), "t1", false);
        AlbumCandidates.merge(found, List.of(candidate("B").type("EP").year(2010).build()), "t2", true);

        AlbumGroup result = AlbumCandidates.applySearch(group(T1, T2), SearchMode.AUTO, found);

        assertEquals(List.of("B", "C", "I", "D", "mb-a", "mb-z", "E", "F", "A", "H", "G"), ids(result));
    }

    @Test
    void preselectsTheOnlyFullAlbumWhoseArtistMatchesTheGroup() {
        AlbumGroup result = byCode(group(T1, T3), candidate("full").build(), candidate("ep").type("EP").build());

        assertEquals("full", result.selectedCandidateId());
    }

    @Test
    void preselectsNothingWhenSeveralFullAlbumsMatchAndNoneIsTheOnlyOneWithTheAlbumTitle() {
        AlbumGroup result = byAlbum(group(T1, T2), candidate("X").build(), candidate("Y").name("Another").build());

        assertNull(result.selectedCandidateId());
    }

    @Test
    void preselectsTheOnlyFullAlbumWithTheAlbumTitleWhenOthersAlsoMatch() {
        AlbumGroup result = byCode(group(T1, T3), candidate("other").build(), candidate("title").name("album").build());

        assertEquals("title", result.selectedCandidateId());
    }

    @Test
    void preselectsNothingWhenTwoFullAlbumsHaveTheAlbumTitle() {
        AlbumGroup result = byAlbum(group(T1, T2),
                candidate("a").name("Album").build(), candidate("b").name("Album").build());

        assertNull(result.selectedCandidateId());
    }

    static Stream<Arguments> neverPreselected() {
        return Stream.of(
                Arguments.of(Named.of("EP", candidate("ep").type("EP").build())),
                Arguments.of(Named.of("single", candidate("single").type("Single").build())),
                Arguments.of(Named.of("compilation", candidate("comp").secondary("Compilation").build())),
                Arguments.of(Named.of("live", candidate("live").secondary("Live").build())),
                Arguments.of(Named.of("remix", candidate("remix").secondary("Remix").build())),
                Arguments.of(Named.of("unknown type", candidate("unknown").type(null).build())),
                Arguments.of(Named.of("other artist", candidate("other-artist").artist("Someone Else").build())));
    }

    @ParameterizedTest
    @MethodSource("neverPreselected")
    void neverPreselectsWhenThereIsAChoice(AlbumCandidate result) {
        assertNull(byCode(group(T1, T3), result, candidate("second").type("EP").build()).selectedCandidateId());
    }

    @Test
    void keepsAChoiceTheUserMadeWhenANewSearchStillListsIt() {
        AlbumCandidate x = candidate("X").build();
        AlbumCandidate y = candidate("Y").name("Another").build();
        AlbumGroup chosen = LidarrFixtures.with(byAlbum(group(T1, T2), x, y), "Y", null);

        assertEquals("Y", byAlbum(chosen, x, y).selectedCandidateId());
    }

    @Test
    void keepsAChosenReleaseInTheListWhenANewSearchDoesNotFindIt() {
        AlbumGroup chosen = LidarrFixtures.with(
                byAlbum(group(T1, T2), candidate("X").build(), candidate("Y").name("Another").build()), "Y", null);

        AlbumGroup result = byAlbum(chosen, candidate("Z").build());

        assertEquals("Y", result.selectedCandidateId());
        assertEquals(List.of("Y", "Z"), ids(result).stream().sorted().toList());
    }

    static Stream<Arguments> onlyReleases() {
        return Stream.of(
                Arguments.of(Named.of("full album", candidate("only").build())),
                Arguments.of(Named.of("EP", candidate("only").type("EP").build())),
                Arguments.of(Named.of("release of several artists", candidate("only").artist("Nujabes / fat jon").build())));
    }

    @ParameterizedTest
    @MethodSource("onlyReleases")
    void selectsTheOnlyReleaseFoundEvenWithoutProof(AlbumCandidate result) {
        assertEquals("only", byAlbum(group(T1), result).selectedCandidateId());
    }

    @Test
    void leavesTheOnlyReleaseOpenWhenItIsAVariousArtistsCompilation() {
        assertNull(byCode(group(T1), candidate("va").artist("Various Artists").build()).selectedCandidateId());
    }

    @Test
    void neverPreselectsAmongSeveralReleasesWithoutProofThatEverySongIsOnIt() {
        List<AlbumCandidate> results = List.of(candidate("full").build(), candidate("other").build());
        assertNull(byAlbum(group(T1), results.toArray(AlbumCandidate[]::new)).selectedCandidateId());
        Map<String, AlbumCandidate> byTitle = new LinkedHashMap<>();
        AlbumCandidates.merge(byTitle, results, "t1", true);
        assertNull(AlbumCandidates.applySearch(group(T1), SearchMode.AUTO, byTitle).selectedCandidateId());
    }

    @Test
    void keepsTheListWhenASearchFindsNothingAndSaysSo() {
        AlbumGroup found = byCode(group(T1), candidate("rg-1").build());

        AlbumGroup result = byAlbum(found);

        assertEquals(1, result.candidates().size());
        assertEquals(new AlbumGroup.LastSearch(SearchMode.ALBUM, 0), result.lastSearch());
    }

    @Test
    void listsTheSongsOfAReleaseAndRecordsWhatItProves() {
        AlbumGroup group = byAlbum(group(T1, T2, T3), candidate("rg-1").build());

        TrackList list = TrackLists.build(group, "rg-1", List.of(new Edition("e1", "Album", null, null, null, null, true)),
                "e1", List.of(
                        new ReleaseTrack(1, "1", "Other name", "X", null, List.of("USAAA0000001")),
                        new ReleaseTrack(1, "2", "Beta", "Artist", null, List.of())));

        assertEquals(List.of(SongState.FOUND, SongState.PROBABLE, SongState.NOT_FOUND),
                list.songs().stream().map(TrackList.Song::state).toList());
        assertEquals(List.of(new TrackList.SongMatch("t1", SongState.FOUND)), list.tracks().getFirst().matches());
        AlbumCandidate proven = AlbumCandidates.addTrackIds(group.candidates().getFirst(), List.of("t1"), List.of("t2"));
        assertEquals(List.of("t1"), proven.matchedTrackIds());
        assertEquals(List.of("t2"), proven.probableTrackIds());
    }

    @Test
    void usesAStableKeyFromArtistAndAlbumForAGroupWithoutASpotifyAlbumId() {
        SpotifyTrack unnamed = track().id("n1").name("Alpha").albumId("").build();
        AlbumGroup first = group(unnamed);

        List<AlbumGroup> again = AlbumGroups.build(first.tracks(), List.of(first));

        assertEquals("name:[\"Artist\",\"Album\"]", first.spotifyAlbumId());
        assertEquals(List.of(first.spotifyAlbumId()), again.stream().map(AlbumGroup::spotifyAlbumId).toList());
    }
}
