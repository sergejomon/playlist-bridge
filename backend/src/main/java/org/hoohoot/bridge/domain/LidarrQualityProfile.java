package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrQualityProfile(
        int id,
        String name) {
}
