package org.hoohoot.bridge.domain;

import java.util.List;

public interface ProgressStore {

    record Stored(List<PlaylistSession> sessions, String activePlaylistId, List<PlaylistLink> links) {
    }

    Stored load();

    void save(PlaylistSession session, List<PlaylistLink> links);

    void saveActivePlaylist(String spotifyPlaylistId);

    void removeSession(String spotifyPlaylistId);
}
