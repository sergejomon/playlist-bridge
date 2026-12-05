package org.hoohoot.bridge.domain;

import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.hoohoot.bridge.domain.TrackMatch.Confidence;
import org.hoohoot.bridge.domain.TrackMatch.MatchMethod;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class MatchTracksTest {

    private static final List<NavidromeSong> SONGS = List.of(
            new NavidromeSong("ns-1", "Bohemian Rhapsody", "Queen", "A Night at the Opera", "na-1", "mb-rec-1", "GBUM71029604", null, 354, 11, 1),
            new NavidromeSong("ns-3", "Hotel California", "Eagles", "Hotel California", "na-3", "mb-rec-3", null, null, 391, 1, 1),
            new NavidromeSong("ns-6", "Africa", "Toto", "Toto IV", "na-6", null, null, null, 262, 4, 1),
            new NavidromeSong("ns-7", "Here Comes the Sun", "The Beatles", "Abbey Road", "na-7", null, "GBAYE0601498", null, 185, 7, 1));

    private static final SongSearch NAVIDROME = (query, songCount) -> {
        String[] words = query.toLowerCase(Locale.ROOT).split("\\s+");
        return SONGS.stream()
                .filter(s -> {
                    String text = (s.title() + " " + s.artist()).toLowerCase(Locale.ROOT);
                    return Arrays.stream(words).anyMatch(text::contains);
                })
                .toList();
    };

    private static TrackMatch match(Fixtures.Track track) {
        return Matching.matchTracks(List.of(track.build()), NAVIDROME).getFirst();
    }

    @Nested
    class Normalize {
        @Test
        void shouldLowercaseAndTrim() {
            assertEquals("hello world", Matching.normalize("  Hello World  "));
        }

        @Test
        void shouldStripParentheticalContent() {
            assertEquals("song", Matching.normalize("Song (Remastered 2011)"));
        }

        @Test
        void shouldStripBracketedContent() {
            assertEquals("song", Matching.normalize("Song [Deluxe Edition]"));
        }

        @Test
        void shouldStripRemasterSuffixesAfterDash() {
            assertEquals("song", Matching.normalize("Song - Remastered"));
        }

        @Test
        void shouldNormalizeQuotes() {
            assertEquals("rock 'n' roll", Matching.normalize("Rock 'n' Roll"));
        }

        @Test
        void shouldRemoveSpecialCharacters() {
            assertEquals("song part 2", Matching.normalize("Song: Part 2!"));
        }
    }

    @Nested
    class DurationClose {
        @Test
        void shouldMatchWithinTolerance() {
            assertTrue(Matching.durationClose(354000, 354));
            assertTrue(Matching.durationClose(354000, 356));
            assertTrue(Matching.durationClose(354000, 351));
        }

        @Test
        void shouldRejectOutsideTolerance() {
            assertFalse(Matching.durationClose(354000, 360));
            assertFalse(Matching.durationClose(354000, 340));
        }
    }

    @Nested
    class ArtistOverlap {
        @Test
        void shouldMatchExactArtist() {
            assertTrue(Matching.artistOverlap(List.of("Queen"), "Queen"));
        }

        @Test
        void shouldMatchPartialArtist() {
            assertTrue(Matching.artistOverlap(List.of("Led Zeppelin"), "Led Zeppelin"));
        }

        @Test
        void shouldMatchIfNavidromeArtistContainsSpotifyArtist() {
            assertTrue(Matching.artistOverlap(List.of("Queen"), "Queen & David Bowie"));
        }

        @Test
        void shouldNotMatchUnrelatedArtists() {
            assertFalse(Matching.artistOverlap(List.of("Beatles"), "Queen"));
        }
    }

    @Nested
    class MatchTracks {
        @Test
        void shouldFindExactIsrcMatch() {
            TrackMatch result = match(track().name("Bohemian Rhapsody").artists("Queen").album("A Night at the Opera")
                    .isrc("GBUM71029604").durationMs(354000));

            assertEquals(Confidence.EXACT, result.confidence());
            assertEquals(MatchMethod.ISRC, result.matchMethod());
            assertEquals("ns-1", result.navidromeMatch().id());
        }

        @Test
        void shouldFindAHighTitleAndArtistMatchWithoutAnIsrc() {
            TrackMatch result = match(track().name("Hotel California").artists("Eagles").album("Hotel California")
                    .durationMs(391000));

            assertEquals(Confidence.HIGH, result.confidence());
            assertEquals(MatchMethod.TITLE_ARTIST, result.matchMethod());
            assertEquals(false, result.doubtful());
            assertEquals("ns-3", result.navidromeMatch().id());
        }

        @Test
        void shouldReturnNoneForUnmatchedTracks() {
            TrackMatch result = match(track().name("Nonexistent Song").artists("Nobody").album("Nothing"));

            assertEquals(Confidence.NONE, result.confidence());
            assertNull(result.navidromeMatch());
        }

        @Test
        void shouldMarkTheMatchDoubtfulWhenDurationDiffers() {
            TrackMatch result = match(track().name("Hotel California").artists("Eagles").album("Hotel California")
                    .durationMs(420000));

            assertEquals(Confidence.LOW, result.confidence());
            assertEquals(true, result.doubtful());
        }
    }
}
