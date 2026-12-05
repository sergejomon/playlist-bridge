package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ConfirmSummary(
        String planId,
        List<PlannedAlbum> albums,
        List<PlannedArtist> artistsToAdd,
        List<UnmonitoredArtist> unmonitoredArtists,
        List<ExistingAlbum> existingAlbums,
        List<String> warnings,
        int matchedCount,
        int undecidedCount,
        int rejectedCount,
        int skippedGroupCount) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record UnmonitoredArtist(
            int lidarrArtistId,
            String artistName,
            List<String> musicbrainzIds) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ExistingAlbum(
            String musicbrainzId,
            String albumName,
            String artistName,
            int lidarrAlbumId) {
    }
}
