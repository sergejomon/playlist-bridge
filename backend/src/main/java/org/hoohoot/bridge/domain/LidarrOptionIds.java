package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrOptionIds(
        String rootFolderPath,
        int qualityProfileId,
        int metadataProfileId) {
}
