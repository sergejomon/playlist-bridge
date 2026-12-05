package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlannedAlbum(
        String musicbrainzId,
        String albumName,
        String artistName,
        String artistMbId,
        List<String> groupIds,
        PlanAction action,
        String reason,
        boolean alreadyRequested,
        Integer lidarrArtistId,
        Integer lidarrAlbumId,
        boolean artistUnmonitored,
        boolean albumMonitoredIncomplete,
        MetadataProfile metadataProfile,
        Integer trackFileCount,
        Integer totalTrackCount,
        AlbumRequestStatus queueStatus,
        String queueMessage) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MetadataProfile(
            int id,
            String name,
            ProfileSource source) {
    }

    public enum ProfileSource {
        @JsonProperty("artist")
        ARTIST,
        @JsonProperty("selected")
        SELECTED
    }
}
