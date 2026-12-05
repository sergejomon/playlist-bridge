package org.hoohoot.bridge.domain;

import static org.hoohoot.bridge.domain.Fixtures.matchOne;
import static org.hoohoot.bridge.domain.Fixtures.song;
import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class NumberedTitleTest {

    @ParameterizedTest(name = "keeps the number in \"{0}\"")
    @CsvSource(delimiter = ';', value = {
        "Song (Part 1); song part 1",
        "Song [Pt. 2]; song pt 2",
        "Song (Vol. 3); song vol 3",
        "Song (No. 2); song no 2",
        "Song (Chapter 4); song chapter 4",
        "Song (Part II); song part ii",
    })
    void keepsTheNumber(String title, String expected) {
        assertEquals(expected, Matching.normalize(title));
    }

    @Test
    void doesNotTreatPart1AndPart2AsTheSameTitle() {
        assertNotEquals(Matching.normalize("Song (Part 1)"), Matching.normalize("Song (Part 2)"));
    }

    @Test
    void stillRemovesOtherBrackets() {
        assertEquals("song", Matching.normalize("Song (Remastered 2011)"));
        assertEquals("song", Matching.normalize("Song [Deluxe Edition]"));
        assertEquals("song", Matching.normalize("Song (Live)"));
        assertEquals("song", Matching.normalize("Song (Part Civil)"));
    }

    @Test
    void doesNotMatchPart1WithPart2InASongMatch() {
        TrackMatch result = matchOne(track().name("Song (Part 1)"), song().id("p2").title("Song (Part 2)").duration(200));

        assertEquals(TrackMatch.Confidence.NONE, result.confidence());
    }
}
