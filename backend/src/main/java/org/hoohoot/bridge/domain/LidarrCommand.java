package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrCommand(
        int id,
        String name,
        String status,
        String queued,
        String started,
        String ended) {
}
