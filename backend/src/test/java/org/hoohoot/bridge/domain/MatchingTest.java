package org.hoohoot.bridge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class MatchingTest {

    @Nested
    class Normalize {
        @Test
        void lowercases() {
            assertEquals("hello world", Matching.normalize("Hello World"));
        }

        @Test
        void stripsParentheticalTags() {
            assertEquals("song", Matching.normalize("Song (2021 Remastered)"));
        }

        @Test
        void stripsBracketTags() {
            assertEquals("song", Matching.normalize("Song [Deluxe Edition]"));
        }

        @Test
        void removesPunctuationButKeepsApostrophes() {
            assertEquals("don't stop", Matching.normalize("Don't Stop!"));
        }

        @Test
        void stripsRemasterSuffixes() {
            assertEquals("song", Matching.normalize("Song - Remastered 2020"));
        }

        @Test
        void collapsesWhitespace() {
            assertEquals("hello world", Matching.normalize("  hello   world  "));
        }
    }

    @Nested
    class DurationClose {
        @Test
        void returnsTrueWithinDefaultTolerance() {
            assertTrue(Matching.durationClose(240000, 241));
            assertTrue(Matching.durationClose(240000, 237));
        }

        @Test
        void returnsFalseOutsideDefaultTolerance() {
            assertFalse(Matching.durationClose(240000, 250));
        }

        @Test
        void respectsCustomTolerance() {
            assertTrue(Matching.durationClose(240000, 245, 5000));
            assertFalse(Matching.durationClose(240000, 246, 5000));
        }
    }

    @Nested
    class ArtistOverlap {
        @Test
        void matchesExactArtist() {
            assertTrue(Matching.artistOverlap(List.of("Queen"), "Queen"));
        }

        @Test
        void matchesPartialArtistFromMultiple() {
            assertTrue(Matching.artistOverlap(List.of("Freddie Mercury", "David Bowie"), "Freddie Mercury"));
        }

        @Test
        void matchesWhenNavidromeContainsSpotifyArtist() {
            assertTrue(Matching.artistOverlap(List.of("Alice"), "Alice & Bob"));
        }

        @Test
        void returnsFalseForNoOverlap() {
            assertFalse(Matching.artistOverlap(List.of("Queen"), "Pink Floyd"));
        }
    }
}
