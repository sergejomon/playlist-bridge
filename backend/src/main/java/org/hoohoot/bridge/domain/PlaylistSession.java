package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlaylistSession(
        String spotifyPlaylistId,
        String spotifyPlaylistName,
        List<SpotifyTrack> tracks,
        Integer skippedCount,
        List<TrackMatch> matches,
        List<AlbumGroup> albumGroups,
        List<AlbumRequest> albumRequests,
        String navidromePlaylistId,
        Integer lidarrRootFolderId,
        Integer lidarrQualityProfileId,
        Integer lidarrMetadataProfileId,
        String confirmedAt,
        List<String> awaitingGroupIds) {
}
