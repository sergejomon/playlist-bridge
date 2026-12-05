package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SavedProgress(
        PlaylistSession session,
        List<PlaylistSession> otherSessions,
        List<PlaylistLink> playlistLinks,
        String spotifyAccessToken,
        String spotifyRefreshToken) {
}
