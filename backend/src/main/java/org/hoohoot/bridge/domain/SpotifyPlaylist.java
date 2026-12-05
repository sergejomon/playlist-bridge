package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SpotifyPlaylist(
        String id,
        String name,
        int trackCount,
        String imageUrl) {
}
