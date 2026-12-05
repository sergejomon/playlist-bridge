package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record NavidromeSong(
        String id,
        String title,
        String artist,
        String album,
        String albumId,
        String musicBrainzId,
        String isrc,
        List<String> isrcs,
        int duration,
        int track,
        int discNumber) {
}
