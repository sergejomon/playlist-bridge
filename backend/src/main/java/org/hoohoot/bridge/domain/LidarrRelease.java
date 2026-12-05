package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrRelease(
        int id,
        int albumId,
        String foreignReleaseId,
        String title,
        int trackCount,
        boolean monitored) {
}
