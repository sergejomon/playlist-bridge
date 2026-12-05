package org.hoohoot.bridge.domain;

import static org.hoohoot.bridge.domain.Fixtures.matchOne;
import static org.hoohoot.bridge.domain.Fixtures.song;
import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.hoohoot.bridge.domain.TrackMatch.Confidence;
import org.hoohoot.bridge.domain.TrackMatch.MatchMethod;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class MatchingRulesTest {

    private static void assertResult(Confidence confidence, boolean doubtful, TrackMatch match) {
        assertEquals(confidence, match.confidence());
        assertEquals(doubtful, match.doubtful());
    }

    @Nested
    class IsrcMatching {
        @Test
        void matchesAnyOfSeveralIsrcsIgnoringCaseAndHyphensAsCertain() {
            TrackMatch match = matchOne(track().name("One").isrc("gb-um7-10-29604"),
                    song().id("a").title("Other").artist("Nobody").isrc("XX0000000000").isrcs("XX0000000000", "GBUM71029604"));

            assertResult(Confidence.EXACT, false, match);
            assertEquals(MatchMethod.ISRC, match.matchMethod());
            assertEquals("a", match.navidromeMatch().id());
        }

        @Test
        void neverReportsAnMbidMatchForASongThatOnlyHasAnMbid() {
            TrackMatch match = matchOne(track().durationMs(400000), song().musicBrainzId("mb-1"));

            assertResult(Confidence.LOW, true, match);
            assertEquals(MatchMethod.TITLE_ARTIST, match.matchMethod());
        }
    }

    @Nested
    class TitleAndArtistMatching {
        @Test
        void isHighAndNotDoubtfulWithin3Seconds() {
            assertResult(Confidence.HIGH, false, matchOne(track().durationMs(200000), song().duration(203)));
        }

        @Test
        void isLowAndDoubtfulWithTheSameArtistAndAnotherLength() {
            assertResult(Confidence.LOW, true, matchOne(track().durationMs(200000), song().duration(204).album("Elsewhere")));
        }

        @Test
        void isLowAndDoubtfulWithACloseLengthAndAnotherArtist() {
            assertResult(Confidence.LOW, true, matchOne(track(), song().artist("Somebody Else")));
        }

        @Test
        void isNoneWithTheSameTitleOnly() {
            TrackMatch match = matchOne(track(), song().artist("Somebody Else").duration(500));

            assertEquals(Confidence.NONE, match.confidence());
            assertNull(match.navidromeMatch());
        }

        @Test
        void matchesArtistsAsWholeNamesOnly() {
            assertFalse(Matching.artistOverlap(List.of("Air"), "Airbourne"));
            assertFalse(Matching.artistOverlap(List.of("Air"), "Air Supply"));
            assertTrue(Matching.artistOverlap(List.of("Queen"), "Queen & David Bowie"));
            assertTrue(Matching.artistOverlap(List.of("Queen"), "David Bowie feat. Queen"));
            assertTrue(Matching.artistOverlap(List.of("Simon & Garfunkel"), "Simon and Garfunkel"));
            assertTrue(Matching.artistOverlap(List.of("AC/DC"), "AC/DC"));
        }

        @ParameterizedTest(name = "is doubtful for the versions \"{0}\" and \"{1}\"")
        @CsvSource(delimiter = ';', value = {
            "Song - Live; Song",
            "Song; Song (Acoustic Version)",
            "Song - Skrillex Remix; Song",
            "Song [Instrumental]; Song",
            "Song; Song (Karaoke)",
            "Song - Demo; Song",
            "Song - Live; Song (Acoustic)",
            "Song - A Remix; Song - B Remix",
        })
        void isDoubtfulForTheVersions(String spotifyName, String navidromeTitle) {
            assertResult(Confidence.LOW, true, matchOne(track().name(spotifyName), song().title(navidromeTitle)));
        }

        @ParameterizedTest(name = "is not doubtful for \"{0}\" and \"{1}\"")
        @CsvSource(delimiter = ';', value = {
            "Song - 2011 Remaster; Song",
            "Song; Song (Remastered 2009)",
            "Song - Live; Song (Live Version)",
            "Song - Live / Remastered 2011; Song (Live)",
        })
        void isNotDoubtfulFor(String spotifyName, String navidromeTitle) {
            assertResult(Confidence.HIGH, false, matchOne(track().name(spotifyName), song().title(navidromeTitle)));
        }

        @Test
        void prefersTheSameVersionOverAnotherVersion() {
            TrackMatch match = matchOne(track(), song().id("a").title("Song (Live)"), song().id("b"));

            assertEquals("b", match.navidromeMatch().id());
        }

        @Test
        void choosesTheSameAlbumFirstAmongEqualSongs() {
            TrackMatch match = matchOne(track().album("Wanted"),
                    song().id("a").album("Other"), song().id("c").album("Wanted"), song().id("b").album("Wanted"));

            assertEquals("b", match.navidromeMatch().id());
        }

        @Test
        void choosesTheLowestIdOnDifferentAlbumsWithoutAddingDoubt() {
            TrackMatch match = matchOne(track().album("Wanted"), song().id("z").album("One"), song().id("m").album("Two"));

            assertEquals("m", match.navidromeMatch().id());
            assertResult(Confidence.HIGH, false, match);
        }

        @Test
        void keepsAccentsAndNonLatinScripts() {
            assertEquals("beyoncé", Matching.normalize("Beyoncé"));
            assertEquals("beyoncé", Matching.normalize("Beyoncé"));
            assertEquals("夜に駆ける", Matching.normalize("夜に駆ける"));
            assertEquals("кино", Matching.normalize("Кино!"));
            assertTrue(Matching.artistOverlap(List.of("Кино"), "Кино"));
            assertEquals(Confidence.HIGH,
                    matchOne(track().name("हिन्दी").artists("米津玄師"), song().title("हिन्दी").artist("米津玄師")).confidence());
        }

        @Test
        void neverMatchesAnEmptyNormalizedTitleOrArtist() {
            assertEquals(Confidence.NONE, matchOne(track().name("???"), song().title("!!!")).confidence());
            assertEquals(Confidence.NONE, matchOne(track().artists("!!!"), song().artist("???")).confidence());
            assertEquals(Confidence.NONE, matchOne(track().artists(), song()).confidence());
            assertFalse(Matching.artistOverlap(List.of("!!!"), "???"));
        }
    }

    @Nested
    class NavidromeSearches {
        @Test
        void searchesAgainWithTheTitleAloneWhenTheFirstSearchFindsNoMatch() {
            List<String> queries = new ArrayList<>();
            SongSearch navidrome = (query, songCount) -> {
                queries.add(query);
                return queries.size() == 1 ? List.of() : List.of(song().build());
            };

            TrackMatch match = Matching.matchTracks(List.of(track().name("Song - 2011 Remaster").build()), navidrome).getFirst();

            assertEquals(List.of("Artist Song - 2011 Remaster", "Song"), queries);
            assertEquals(Confidence.HIGH, match.confidence());
        }

        @Test
        void doesNotSearchAgainAfterAMatch() {
            List<String> queries = new ArrayList<>();
            SongSearch navidrome = (query, songCount) -> {
                queries.add(query);
                return List.of(song().build());
            };

            Matching.matchTracks(List.of(track().build()), navidrome);

            assertEquals(1, queries.size());
        }

        @Test
        void failsWhenASearchFails() {
            List<String> queries = new ArrayList<>();
            SongSearch navidrome = (query, songCount) -> {
                queries.add(query);
                if (queries.size() > 1) {
                    throw new IllegalStateException("Navidrome search3: 500");
                }
                return List.of();
            };
            List<SpotifyTrack> tracks = List.of(track().build());

            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> Matching.matchTracks(tracks, navidrome));

            assertEquals("Navidrome search3: 500", error.getMessage());
        }
    }

    @Nested
    class MatchCounts {
        private TrackMatch match(Confidence confidence, Boolean doubtful, Boolean userAccepted) {
            return new TrackMatch(0, track().build(), song().build(), confidence, null, null, doubtful, userAccepted);
        }

        @Test
        void countsADoubtfulMatchOnlyWhenAccepted() {
            assertFalse(Matching.matchCounts(match(Confidence.LOW, true, null)));
            assertFalse(Matching.matchCounts(match(Confidence.LOW, true, false)));
            assertTrue(Matching.matchCounts(match(Confidence.LOW, true, true)));
            assertTrue(Matching.matchCounts(match(Confidence.HIGH, false, null)));
        }
    }

    @Nested
    class SoundtracksAndSmallDifferences {
        private static Fixtures.Track timeWarp() {
            return track().name("Time Warp").artists("Little Nell", "Patricia Quinn")
                    .album("The Rocky Horror Picture Show - Original Soundtrack").durationMs(199366);
        }

        private static Fixtures.Song entry() {
            return song().title("Time Warp").artist("Original Cast").album("The Rocky Horror Picture Show").duration(203);
        }

        private static Arguments variant(String label, UnaryOperator<Fixtures.Song> change) {
            return Arguments.of(Named.of(label, change));
        }

        static Stream<Arguments> matching() {
            return Stream.of(
                    variant("another artist and a slightly different length", s -> s),
                    variant("\"The\" before the title", s -> s.title("The Time Warp")),
                    variant("a longer album name", s -> s.album("Rocky Horror Picture Show (Original Motion Picture Soundtrack)")));
        }

        @ParameterizedTest(name = "matches without asking: {0}")
        @MethodSource("matching")
        void matchesWithoutAsking(UnaryOperator<Fixtures.Song> change) {
            TrackMatch match = matchOne(timeWarp(), change.apply(entry()));

            assertResult(Confidence.HIGH, false, match);
            assertEquals(MatchMethod.TITLE_ALBUM, match.matchMethod());
        }

        @Test
        void acceptsASmallLengthDifferenceForTheSameArtistAndAlbum() {
            assertResult(Confidence.HIGH, false, matchOne(track().durationMs(200000), song().duration(204)));
        }

        static Stream<Arguments> asking() {
            return Stream.of(
                    variant("a very different length", s -> s.duration(260)),
                    variant("a longer title", s -> s.title("Let's Do the Time Warp Again")),
                    variant("a reprise", s -> s.title("Time Warp (Reprise)")),
                    variant("a live version", s -> s.title("Time Warp (Live)")));
        }

        @ParameterizedTest(name = "asks about {0}")
        @MethodSource("asking")
        void asksAbout(UnaryOperator<Fixtures.Song> change) {
            assertResult(Confidence.LOW, true, matchOne(timeWarp(), change.apply(entry())));
        }

        static Stream<Arguments> never() {
            return Stream.of(
                    Arguments.of(Named.of("another album", timeWarp()), entry().album("Halloween Party Songs")),
                    Arguments.of(Named.of("a stage show with a similar name", timeWarp()), entry().album("The Rocky Horror Show")),
                    Arguments.of(Named.of("a common album name", timeWarp().album("The Very Greatest Hits")), entry().album("The Very Greatest Hits")));
        }

        @ParameterizedTest(name = "never matches another artist on {0}, but shows the closest song")
        @MethodSource("never")
        void neverMatchesAnotherArtist(Fixtures.Track wanted, Fixtures.Song found) {
            TrackMatch match = matchOne(wanted, found);

            assertEquals(Confidence.NONE, match.confidence());
            assertNull(match.navidromeMatch());
            assertEquals(found.id, match.closest().id());
        }

        @Test
        void prefersTheSureSongToARepriseOfTheSameAlbum() {
            TrackMatch match = matchOne(timeWarp(),
                    entry().id("r").title("Time Warp (Reprise)").duration(199), entry().id("ok"));

            assertEquals("ok", match.navidromeMatch().id());
        }
    }
}
