package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SpotifyPlaylistTracks(
        List<SpotifyTrack> tracks,
        int skippedCount) {
}
