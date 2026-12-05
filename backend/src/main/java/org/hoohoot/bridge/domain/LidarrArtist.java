package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrArtist(
        int id,
        String artistName,
        String foreignArtistId,
        boolean monitored,
        String monitorNewItems,
        int qualityProfileId,
        int metadataProfileId,
        String path,
        String rootFolderPath,
        LidarrArtistStatistics statistics,
        LidarrAddOptions addOptions) {
}
