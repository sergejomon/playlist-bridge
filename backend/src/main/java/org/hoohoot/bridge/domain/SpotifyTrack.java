package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SpotifyTrack(
        String id,
        String name,
        List<String> artists,
        String album,
        String albumId,
        String isrc,
        int durationMs,
        int trackNumber,
        int discNumber) {
}
