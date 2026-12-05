package org.hoohoot.bridge.adapter.out.demo;

import java.time.Duration;
import java.util.List;
import org.hoohoot.bridge.domain.SpotifyClient;
import org.hoohoot.bridge.domain.SpotifyPlaylist;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.hoohoot.bridge.domain.SpotifyTrack;

final class DemoSpotifyClient implements SpotifyClient {

    private static final List<SpotifyPlaylist> PLAYLISTS = List.of(
            new SpotifyPlaylist("demo-pl-1", "Road Trip Vibes", 5, null),
            new SpotifyPlaylist("demo-pl-2", "Late Night Jazz", 3, null),
            new SpotifyPlaylist("demo-pl-3", "Sunday Mix", 3, null));

    private static final List<SpotifyTrack> ROAD_TRIP = List.of(
            track("dt-1", "Bohemian Rhapsody", "Queen", "A Night at the Opera", "sa-1", "GBUM71029604", 354000, 11, 1),
            track("dt-2", "Stairway to Heaven", "Led Zeppelin", "Led Zeppelin IV", "sa-2", "USAT20701447", 482000, 4, 1),
            track("dt-3", "Hotel California", "Eagles", "Hotel California", "sa-3", "USEE10401147", 390000, 1, 1),
            track("dt-4", "Comfortably Numb", "Pink Floyd", "The Wall", "sa-4", null, 382000, 6, 2),
            track("dt-5", "Imagine", "John Lennon", "Imagine", "sa-5", "GBAYE0200774", 183000, 1, 1));

    private static final List<SpotifyTrack> SUNDAY = List.of(
            track("dt-6", "Africa", "Toto", "Toto IV", "sa-6", null, 295000, 4, 1),
            track("dt-7", "Here Comes the Sun", "The Beatles", "Abbey Road", "sa-7", "GBAYE0601498", 185000, 7, 1),
            track("dt-8", "Another Brick in the Wall, Pt. 1", "Pink Floyd", "The Wall", "sa-9", null, 230000, 1, 1));

    @Override
    public String getAuthUrl(String state) {
        return "demo://spotify-auth";
    }

    @Override
    public void connect(String accessToken, Duration lifetime) {
    }

    @Override
    public boolean isConnected() {
        return true;
    }

    @Override
    public List<SpotifyPlaylist> listPlaylists() {
        return PLAYLISTS;
    }

    @Override
    public SpotifyPlaylistTracks getPlaylistTracks(String playlistId) {
        List<SpotifyTrack> tracks = switch (playlistId) {
            case "demo-pl-1" -> ROAD_TRIP;
            case "demo-pl-3" -> SUNDAY;
            default -> ROAD_TRIP.subList(0, 3);
        };
        return new SpotifyPlaylistTracks(tracks, 0);
    }

    private static SpotifyTrack track(String id, String name, String artist, String album, String albumId, String isrc,
            int durationMs, int trackNumber, int discNumber) {
        return new SpotifyTrack(id, name, List.of(artist), album, albumId, isrc, durationMs, trackNumber, discNumber);
    }
}
