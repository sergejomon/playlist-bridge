package org.hoohoot.bridge.adapter.out.demo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.hoohoot.bridge.domain.NavidromeClient;
import org.hoohoot.bridge.domain.NavidromeException;
import org.hoohoot.bridge.domain.NavidromePlaylist;
import org.hoohoot.bridge.domain.NavidromePlaylistContent;
import org.hoohoot.bridge.domain.NavidromeSong;
import org.hoohoot.bridge.domain.NavidromeTarget;

final class DemoNavidromeClient implements NavidromeClient {

    private static final NavidromeTarget TARGET = new NavidromeTarget("demo://navidrome", "demo");

    private static final List<NavidromeSong> LIBRARY = List.of(
            song("ns-1", "Bohemian Rhapsody", "Queen", "A Night at the Opera", "na-1", "mb-rec-1", "GBUM71029604", 354, 11, 1),
            song("ns-3", "Hotel California", "Eagles", "Hotel California", "na-3", "mb-rec-3", null, 391, 1, 1),
            song("ns-6", "Africa", "Toto", "Toto IV", "na-6", null, null, 262, 4, 1),
            song("ns-7", "Here Comes the Sun", "The Beatles", "Abbey Road", "na-7", null, "GBAYE0601498", 185, 7, 1));

    private static final NavidromeSong STAIRWAY = song("ns-2", "Stairway to Heaven", "Led Zeppelin",
            "Led Zeppelin IV", "na-2", null, "USAT20701447", 482, 4, 1);

    private static final Map<String, List<NavidromeSong>> DOWNLOADED = Map.of(
            "mb-album-2", List.of(STAIRWAY),
            "mb-album-2b", List.of(STAIRWAY),
            "mb-album-4", List.of(
                    song("ns-4", "Comfortably Numb", "Pink Floyd", "The Wall", "na-4", null, null, 382, 6, 2),
                    song("ns-8", "Another Brick in the Wall, Pt. 1", "Pink Floyd", "The Wall", "na-4", null, null, 230, 1, 1)),
            "mb-album-5", List.of(
                    song("ns-5", "Imagine", "John Lennon", "Imagine", "na-5", null, "GBAYE0200774", 183, 1, 1)));

    private record Stored(String name, List<String> songIds) {
    }

    private final List<NavidromeSong> songs = new ArrayList<>(LIBRARY);
    private final Map<String, Stored> playlists = new LinkedHashMap<>();
    private int nextId = 1;

    @Override
    public NavidromeTarget target() {
        return TARGET;
    }

    @Override
    public boolean testConnection() {
        return true;
    }

    synchronized void addAlbum(String releaseGroupId) {
        for (NavidromeSong song : DOWNLOADED.getOrDefault(releaseGroupId, List.of())) {
            if (songs.stream().noneMatch(known -> known.id().equals(song.id()))) {
                songs.add(song);
            }
        }
    }

    @Override
    public synchronized List<NavidromeSong> search(String query, int songCount) {
        List<String> words = Arrays.asList(query.toLowerCase(Locale.ROOT).split("\\s+"));
        return songs.stream()
                .filter(song -> {
                    String text = (song.title() + " " + song.artist()).toLowerCase(Locale.ROOT);
                    return words.stream().anyMatch(text::contains);
                })
                .toList();
    }

    @Override
    public synchronized List<NavidromeSong> getAlbumSongs(String albumId) {
        return songs.stream().filter(song -> song.albumId().equals(albumId)).toList();
    }

    @Override
    public synchronized List<NavidromePlaylist> getPlaylists() {
        return playlists.entrySet().stream()
                .map(entry -> new NavidromePlaylist(entry.getKey(), entry.getValue().name(), TARGET.username(), false))
                .toList();
    }

    @Override
    public synchronized NavidromePlaylistContent getPlaylist(String id) {
        return content(id);
    }

    @Override
    public synchronized NavidromePlaylistContent createPlaylist(String name, List<String> songIds) {
        String id = "demo-nav-pl-" + nextId++;
        playlists.put(id, new Stored(name, List.copyOf(songIds)));
        return content(id);
    }

    @Override
    public synchronized NavidromePlaylistContent replacePlaylistSongs(String id, List<String> songIds) {
        playlists.put(id, new Stored(find(id).name(), List.copyOf(songIds)));
        return content(id);
    }

    private Stored find(String id) {
        Stored playlist = playlists.get(id);
        if (playlist == null) {
            throw new NavidromeException("Navidrome getPlaylist: not found (error 70)",
                    NavidromeException.Kind.NOT_APPLIED, true);
        }
        return playlist;
    }

    private NavidromePlaylistContent content(String id) {
        Stored playlist = find(id);
        List<NavidromeSong> entries = playlist.songIds().stream()
                .map(songId -> songs.stream()
                        .filter(song -> song.id().equals(songId))
                        .findFirst()
                        .orElseGet(() -> song(songId, songId, "", "", "", null, null, 0, 0, 1)))
                .toList();
        return new NavidromePlaylistContent(id, playlist.name(), TARGET.username(), false, entries);
    }

    private static NavidromeSong song(String id, String title, String artist, String album, String albumId,
            String musicBrainzId, String isrc, int duration, int track, int discNumber) {
        return new NavidromeSong(id, title, artist, album, albumId, musicBrainzId, isrc, null, duration, track,
                discNumber);
    }
}
