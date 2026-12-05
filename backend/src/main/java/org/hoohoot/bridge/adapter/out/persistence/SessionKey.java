package org.hoohoot.bridge.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record SessionKey(
        @Column(name = "uid") String uid,
        @Column(name = "spotify_playlist_id") String spotifyPlaylistId) {
}
