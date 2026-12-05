package org.hoohoot.bridge.adapter.out.demo;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.hoohoot.bridge.domain.AlbumCandidate;
import org.hoohoot.bridge.domain.Edition;
import org.hoohoot.bridge.domain.MusicBrainzClient;
import org.hoohoot.bridge.domain.ReleaseTrack;

final class DemoMusicBrainzClient implements MusicBrainzClient {

    private static final Map<String, String> ARTIST_IDS = Map.of(
            "Led Zeppelin", "mb-artist-ledzep",
            "Pink Floyd", "mb-artist-pinkfloyd",
            "John Lennon", "mb-artist-lennon");

    private static final List<AlbumCandidate> ALBUMS = List.of(
            candidate("mb-album-2", "Led Zeppelin IV", "Led Zeppelin", 1971, "Album", null),
            candidate("mb-album-2b", "Led Zeppelin IV (Remaster)", "Led Zeppelin", 2014, "Album", null),
            candidate("mb-album-4", "The Wall", "Pink Floyd", 1979, "Album", null),
            candidate("mb-album-5", "Imagine", "John Lennon", 1971, "Album", null));

    private record Song(String title, String artist, int lengthMs) {
    }

    private static final List<Song> LED_ZEPPELIN = List.of(
            new Song("Black Dog", "Led Zeppelin", 296000), new Song("Stairway to Heaven", "Led Zeppelin", 482000));

    private static final Map<String, List<Song>> SONGS = Map.of(
            "mb-album-2", LED_ZEPPELIN,
            "mb-album-2b", LED_ZEPPELIN,
            "mb-album-4", List.of(
                    new Song("Hey You", "Pink Floyd", 280000), new Song("Comfortably Numb", "Pink Floyd", 382000)),
            "mb-album-5", List.of(
                    new Song("Imagine", "John Lennon", 183000), new Song("Jealous Guy", "John Lennon", 254000)));

    @Override
    public List<AlbumCandidate> searchByIsrc(String isrc) {
        return switch (isrc) {
            case "USAT20701447" -> ALBUMS.subList(0, 2);
            case "GBAYE0200774" -> List.of(
                    ALBUMS.get(3),
                    candidate("mb-album-5s", "Imagine", "John Lennon", 1971, "Single", List.of()));
            default -> List.of();
        };
    }

    @Override
    public List<AlbumCandidate> searchRecordings(String artist, String title) {
        return search(artist + " " + title);
    }

    @Override
    public List<AlbumCandidate> searchReleaseGroups(String artist, String album) {
        return search(artist + " " + album);
    }

    @Override
    public List<AlbumCandidate> getArtistReleaseGroups(String artist) {
        return ALBUMS.stream().filter(album -> album.artist().equalsIgnoreCase(artist)).toList();
    }

    @Override
    public Optional<AlbumCandidate> getReleaseGroup(String releaseGroupId) {
        return ALBUMS.stream().filter(album -> album.musicbrainzId().equals(releaseGroupId)).findFirst();
    }

    @Override
    public Optional<AlbumCandidate> getReleaseGroupOfRelease(String releaseId) {
        return getReleaseGroup(releaseId);
    }

    @Override
    public List<Edition> getEditions(String releaseGroupId) {
        return ALBUMS.stream()
                .filter(album -> album.musicbrainzId().equals(releaseGroupId))
                .map(album -> new Edition(releaseGroupId, album.name(), String.valueOf(album.year()), "GB", "CD", null,
                        true))
                .toList();
    }

    @Override
    public List<ReleaseTrack> getReleaseTracks(String editionId) {
        List<Song> songs = SONGS.getOrDefault(editionId, List.of());
        return IntStream.range(0, songs.size())
                .mapToObj(index -> new ReleaseTrack(1, String.valueOf(index + 1), songs.get(index).title(),
                        songs.get(index).artist(), songs.get(index).lengthMs(), List.of()))
                .toList();
    }

    private static List<AlbumCandidate> search(String query) {
        List<String> words = Arrays.asList(query.toLowerCase(Locale.ROOT).split("\\s+"));
        return ALBUMS.stream()
                .filter(album -> {
                    String text = (album.name() + " " + album.artist()).toLowerCase(Locale.ROOT);
                    return words.stream().anyMatch(text::contains);
                })
                .toList();
    }

    private static AlbumCandidate candidate(String id, String name, String artist, int year, String type,
            List<String> secondaryTypes) {
        return new AlbumCandidate(id, name, artist, ARTIST_IDS.get(artist), year, type, secondaryTypes, null, List.of(),
                null);
    }
}
