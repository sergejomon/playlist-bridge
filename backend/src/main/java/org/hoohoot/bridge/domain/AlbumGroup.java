package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AlbumGroup(
        String spotifyAlbumId,
        String albumName,
        String artistName,
        List<TrackMatch> tracks,
        List<AlbumCandidate> candidates,
        String selectedCandidateId,
        Boolean skipped,
        LastSearch lastSearch) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LastSearch(
            SearchMode mode,
            int found) {
    }
}
