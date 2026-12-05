package org.hoohoot.bridge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class MusicBrainzReferenceTest {

    private static final String ID = "0b1c2d3e-0000-4000-8000-00000000abcd";

    @ParameterizedTest
    @CsvSource({
            "0B1C2D3E-0000-4000-8000-00000000ABCD, EITHER",
            "https://musicbrainz.org/release-group/0b1c2d3e-0000-4000-8000-00000000abcd, RELEASE_GROUP",
            "http://www.musicbrainz.org/release/0b1c2d3e-0000-4000-8000-00000000abcd/, RELEASE",
            "https://MusicBrainz.org/release/0b1c2d3e-0000-4000-8000-00000000abcd?tport=1, RELEASE"
    })
    void readsIdsAndLinks(String text, MusicBrainzReference.Kind kind) {
        assertEquals(new MusicBrainzReference(kind, ID), MusicBrainzReference.parse(text).orElseThrow());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            "",
            "Dummy",
            "not a link",
            "https://example.org/release/0b1c2d3e-0000-4000-8000-00000000abcd",
            "ftp://musicbrainz.org/release/0b1c2d3e-0000-4000-8000-00000000abcd",
            "musicbrainz.org/release/0b1c2d3e-0000-4000-8000-00000000abcd",
            "https://musicbrainz.org/artist/0b1c2d3e-0000-4000-8000-00000000abcd",
            "https://musicbrainz.org/release/short",
            "https://musicbrainz.org/release"
    })
    void refusesEverythingElse(String text) {
        assertTrue(MusicBrainzReference.parse(text).isEmpty());
    }
}
