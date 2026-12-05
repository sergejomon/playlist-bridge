package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrNewArtist(
        String foreignArtistId,
        String artistName,
        String rootFolderPath,
        int qualityProfileId,
        int metadataProfileId) {
}
