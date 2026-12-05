package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SyncResult(
        Status status,
        String playlistId,
        String playlistName,
        int totalTracks,
        int matchedTracks,
        List<SpotifyTrack> missingTracks,
        List<PreviewSong> droppedSongs,
        List<String> warnings) {

    public enum Status {
        @JsonProperty("synced")
        SYNCED,
        @JsonProperty("unchanged")
        UNCHANGED
    }
}
