package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PendingWrite(
        State state,
        SyncMode mode,
        String playlistId,
        String playlistName,
        List<String> songIds,
        List<String> knownPlaylistIds) {

    public enum State {
        @JsonProperty("writing")
        WRITING
    }
}
