package org.hoohoot.bridge.domain;

import java.time.Duration;
import java.util.List;

public interface SpotifyClient {

    String getAuthUrl(String state);

    void connect(String accessToken, Duration lifetime);

    boolean isConnected();

    List<SpotifyPlaylist> listPlaylists();

    SpotifyPlaylistTracks getPlaylistTracks(String playlistId);
}
