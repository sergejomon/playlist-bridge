package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlaylistLink(
        String navidromeUrl,
        String username,
        String spotifyPlaylistId,
        String playlistId,
        List<String> syncedSongIds,
        PendingWrite pending) {
}
