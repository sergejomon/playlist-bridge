package org.hoohoot.bridge.domain;

import java.util.List;

public final class Fixtures {

    private Fixtures() {
    }

    public static final class Track {
        String id = "sp-1";
        String name = "Song";
        List<String> artists = List.of("Artist");
        String album = "Album";
        String albumId = "sa-1";
        String isrc;
        int durationMs = 200000;

        public Track id(String value) {
            id = value;
            return this;
        }

        public Track name(String value) {
            name = value;
            return this;
        }

        public Track artists(String... value) {
            artists = List.of(value);
            return this;
        }

        public Track album(String value) {
            album = value;
            return this;
        }

        public Track albumId(String value) {
            albumId = value;
            return this;
        }

        public Track isrc(String value) {
            isrc = value;
            return this;
        }

        public Track durationMs(int value) {
            durationMs = value;
            return this;
        }

        public SpotifyTrack build() {
            return new SpotifyTrack(id, name, artists, album, albumId, isrc, durationMs, 1, 1);
        }
    }

    public static final class Song {
        String id = "ns-1";
        String title = "Song";
        String artist = "Artist";
        String album = "Album";
        String musicBrainzId;
        String isrc;
        List<String> isrcs;
        int duration = 200;

        public Song id(String value) {
            id = value;
            return this;
        }

        public Song title(String value) {
            title = value;
            return this;
        }

        public Song artist(String value) {
            artist = value;
            return this;
        }

        public Song album(String value) {
            album = value;
            return this;
        }

        public Song musicBrainzId(String value) {
            musicBrainzId = value;
            return this;
        }

        public Song isrc(String value) {
            isrc = value;
            return this;
        }

        public Song isrcs(String... value) {
            isrcs = List.of(value);
            return this;
        }

        public Song duration(int value) {
            duration = value;
            return this;
        }

        public NavidromeSong build() {
            return new NavidromeSong(id, title, artist, album, "na-1", musicBrainzId, isrc, isrcs, duration, 1, 1);
        }
    }

    public static Track track() {
        return new Track();
    }

    public static Song song() {
        return new Song();
    }

    public static SongSearch library(NavidromeSong... songs) {
        List<NavidromeSong> all = List.of(songs);
        return (query, songCount) -> all;
    }

    public static TrackMatch matchOne(Track track, Song... songs) {
        NavidromeSong[] built = java.util.Arrays.stream(songs).map(Song::build).toArray(NavidromeSong[]::new);
        return Matching.matchTracks(List.of(track.build()), library(built)).getFirst();
    }
}
