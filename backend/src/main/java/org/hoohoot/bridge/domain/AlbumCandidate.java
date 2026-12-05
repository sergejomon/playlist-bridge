package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AlbumCandidate(
        String musicbrainzId,
        String name,
        String artist,
        String artistMbId,
        Integer year,
        String type,
        List<String> secondaryTypes,
        Integer trackCount,
        List<String> matchedTrackIds,
        List<String> probableTrackIds) {
}
