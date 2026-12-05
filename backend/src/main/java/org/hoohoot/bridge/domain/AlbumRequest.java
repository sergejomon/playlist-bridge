package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AlbumRequest(
        String musicbrainzId,
        String albumName,
        String artistName,
        String artistMbId,
        AlbumRequestStatus status,
        AlbumRequestStep step,
        LidarrOptionIds addArtist,
        Integer approvedArtistId,
        Boolean approvedExisting,
        Boolean artistAdded,
        Boolean monitorStarted,
        Integer lidarrArtistId,
        Integer lidarrAlbumId,
        Integer searchCommandId,
        String searchCompletedAt,
        Boolean seenInQueue,
        Integer trackFileCount,
        Integer totalTrackCount,
        String message,
        String readError) {
}
