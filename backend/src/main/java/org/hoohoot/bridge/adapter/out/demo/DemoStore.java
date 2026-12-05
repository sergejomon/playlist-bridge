package org.hoohoot.bridge.adapter.out.demo;

import java.util.List;
import org.hoohoot.bridge.domain.PlaylistLink;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.ProgressStore;

final class DemoStore implements ProgressStore {

    @Override
    public Stored load() {
        return new Stored(List.of(), null, List.of());
    }

    @Override
    public void save(PlaylistSession session, List<PlaylistLink> links) {
    }

    @Override
    public void saveActivePlaylist(String spotifyPlaylistId) {
    }

    @Override
    public void removeSession(String spotifyPlaylistId) {
    }
}
