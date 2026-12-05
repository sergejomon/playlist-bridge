package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrCheck(
        String groupId,
        String musicbrainzId,
        LidarrCheckState state,
        Integer files,
        Integer total,
        String message) {
}
