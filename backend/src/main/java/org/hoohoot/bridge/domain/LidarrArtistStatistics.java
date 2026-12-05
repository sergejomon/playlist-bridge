package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrArtistStatistics(
        int albumCount,
        int trackFileCount,
        int trackCount,
        int totalTrackCount,
        long sizeOnDisk,
        double percentOfTracks) {
}
